package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.hypot
import kotlin.math.max

/**
 * OriginOS 7-style Lockscreen Liquid Theme ("液态主题" — Squishy/Jelly Q弹 & Water Ripple)
 * for OriginOS 5 (API 35) and OriginOS 6 (API 36).
 *
 * Intentionally disabled on OriginOS 7 (API 37+) where Vivo includes Liquid Theme natively,
 * avoiding redundant hooks or conflicts with the stock OS 7 lockscreen pipeline.
 *
 * Hooks `com.android.systemui` + `SystemUIPlugin` to apply a synchronized 1-pass GPU AGSL
 * `RenderEffect` onto `KeyguardWallpaperContainer`, `TemplateWallpaperView` (if outside the
 * container), and `StaticWallpaperDOFView` (Depth-of-Field foreground cutout above the clock).
 *
 * Power & Hot-Reload discipline:
 * - Zero GPU/CPU cost when idle (`RenderEffect` cleared + `Choreographer` stopped at rest).
 * - Sensor registered ONLY while screen is on AND Keyguard is interactive (bouncer & shade closed).
 * - Immediately clears `RenderEffect` when bouncer/shade opens or screen turns off so Vivo's own
 *   Material blur and AOD transitions are never disturbed.
 * - Full `cleanupForHotReload()` tears down Choreographer, Sensor, BroadcastReceiver, Handler,
 *   and restores `setRenderEffect(null)` on every tracked view.
 */
class LockscreenLiquidHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val physics = LockscreenLiquidPhysics()
    private val shader = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        LockscreenLiquidShader()
    } else {
        null
    }

    @Volatile private var cleanedUp = false
    @Volatile private var installedSystemUi = false
    @Volatile private var config = LockscreenLiquidConfig.Settings()

    // Lockscreen visibility state (mirrors WindowStyleLockscreenHook)
    @Volatile private var statusBarState = -1
    @Volatile private var keyguardShowing = false
    @Volatile private var keyguardOccluded = false
    @Volatile private var bouncerShowing = false
    @Volatile private var keyguardFadingAway = false
    @Volatile private var isDozing = false
    @Volatile private var shadeExpanded = false
    @Volatile private var shadeExpansionFraction = 0f
    @Volatile private var isScreenOn = true

    private val hookedPluginClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private var appContextRef: WeakReference<Context>? = null
    private var shadeWindowRef: WeakReference<ViewGroup>? = null
    private var wallpaperContainerRef: WeakReference<View>? = null
    private var templateViewRef: WeakReference<View>? = null
    private var dofViewRef: WeakReference<View>? = null
    private var qsCenterViewRef: WeakReference<View>? = null

    private val effectAppliedViews: MutableSet<View> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private val screenLocScratch = IntArray(2)

    // Render loop state (main thread only)
    private var choreographerRunning = false
    private var lastFrameNs = 0L

    // Auto-bounce scheduler state (main thread only)
    private var wasKeyguardInteractive = false
    private var autoBounceScheduled = false
    private var autoBouncePulseIndex = 0

    private val autoBounceRunnable = object : Runnable {
        override fun run() {
            autoBounceScheduled = false
            if (cleanedUp || !config.enabled || !config.autoBounceEnabled || !isKeyguardInteractive()) {
                return
            }
            if (!capturingTouch && !trackingTouch && collectActiveWallpaperTargets().isNotEmpty()) {
                syncPhysicsSurfaceSize()
                if (physics.triggerAutoBounce(autoBouncePulseIndex++, SystemClock.uptimeMillis())) {
                    ensureChoreographerRunning()
                }
            }
            scheduleAutoBounceOnMain(config.autoBounceIntervalDs * 100L)
        }
    }

    // Touch capture state (main thread only, for optional interactive drag inside hotspot zones)
    private var trackingTouch = false
    private var capturingTouch = false
    private var capturedPointerId = MotionEvent.INVALID_POINTER_ID
    private var capturedZoneIdx = -1
    private var capturedDownX = 0f
    private var capturedDownY = 0f

    // Accelerometer sensor state
    private var sensorManager: SensorManager? = null
    private var sensorRegistered = false
    private var usingRawAccelFallback = false
    private val gravity = FloatArray(3)
    private var gravityInit = false

    // Screen on/off receiver
    private var screenReceiver: BroadcastReceiver? = null
    private var screenReceiverContextRef: WeakReference<Context>? = null

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (cleanedUp || !choreographerRunning) return
            val dtSec = if (lastFrameNs > 0L) {
                ((frameTimeNanos - lastFrameNs) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
            } else {
                1f / 120f
            }
            lastFrameNs = frameTimeNanos

            if (!config.enabled || !isKeyguardInteractive()) {
                stopAndClearOnMain()
                return
            }

            val stillActive = physics.step(dtSec)
            if (stillActive) {
                applyShaderFrameOnMain()
                if (choreographerRunning && !cleanedUp) {
                    Choreographer.getInstance().postFrameCallback(this)
                }
            } else {
                choreographerRunning = false
                lastFrameNs = 0L
                clearAllRenderEffectsOnMain()
            }
        }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (cleanedUp || !config.enabled || !config.shakeEnabled || !isKeyguardInteractive()) {
                return
            }
            val ax: Float
            val ay: Float
            val az: Float
            if (usingRawAccelFallback) {
                val alpha = 0.82f
                if (!gravityInit) {
                    gravity[0] = event.values[0]
                    gravity[1] = event.values[1]
                    gravity[2] = event.values[2]
                    gravityInit = true
                    return
                }
                gravity[0] = alpha * gravity[0] + (1f - alpha) * event.values[0]
                gravity[1] = alpha * gravity[1] + (1f - alpha) * event.values[1]
                gravity[2] = alpha * gravity[2] + (1f - alpha) * event.values[2]
                ax = event.values[0] - gravity[0]
                ay = event.values[1] - gravity[1]
                az = event.values[2] - gravity[2]
            } else {
                ax = event.values[0]
                ay = event.values[1]
                az = event.values[2]
            }

            val now = SystemClock.uptimeMillis()
            if (physics.onLinearAcceleration(ax, ay, az, now)) {
                ensureChoreographerRunning()
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    fun installSystemUi(cl: ClassLoader) {
        if (cleanedUp || installedSystemUi) return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || Build.VERSION.SDK_INT >= 37) return
        installedSystemUi = true
        reloadConfig()

        hookNotificationShadeWindowView(cl)
        hookStatusBarStateController(cl)
        hookKeyguardStateController(cl)
        hookShadeExpansionStateManager(cl)

        // Immediate discovery for LSPosed Hot Reload without needing lock/unlock
        mainHandler.post {
            if (cleanedUp) return@post
            discoverLiveShadeWindow()
            syncSensorStateOnMain()
        }
    }

    fun installSystemUiPlugin(pluginCl: ClassLoader) {
        if (cleanedUp || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || Build.VERSION.SDK_INT >= 37) return
        if (!hookedPluginClassLoaders.add(pluginCl)) return

        hookPluginWallpaperView(
            pluginCl,
            "com.vivo.systemuiplugin.keyguard.wallpaper.KeyguardWallpaperContainer",
            TargetKind.WALLPAPER_CONTAINER,
        )
        hookPluginWallpaperView(
            pluginCl,
            "com.vivo.systemuiplugin.keyguard.wallpaper.template.TemplateWallpaperView",
            TargetKind.TEMPLATE_VIEW,
        )
        hookPluginWallpaperView(
            pluginCl,
            "com.vivo.systemuiplugin.keyguard.wallpaper.template.StaticWallpaperDOFView",
            TargetKind.DOF_VIEW,
        )
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp || Build.VERSION.SDK_INT >= 37) return
        if (key != null &&
            key != HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME) &&
            !key.startsWith("lockscreen_liquid_")
        ) {
            return
        }
        reloadConfig()
        runOnMain {
            if (cleanedUp) return@runOnMain
            if (!config.enabled) {
                wasKeyguardInteractive = false
                cancelAutoBounceOnMain()
                stopAndClearOnMain()
                unregisterSensorOnMain()
            } else {
                discoverLiveShadeWindow()
                syncPhysicsSurfaceSize()
                syncSensorStateOnMain()
                syncAutoBounceStateOnMain(justBecameInteractive = false)
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        val teardown = Runnable {
            choreographerRunning = false
            lastFrameNs = 0L
            wasKeyguardInteractive = false
            autoBounceScheduled = false
            runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
            unregisterSensorOnMain()
            unregisterScreenReceiverOnMain()
            clearAllRenderEffectsOnMain()
            physics.reset()
            shader?.release()
            trackingTouch = false
            capturingTouch = false
            capturedPointerId = MotionEvent.INVALID_POINTER_ID
            capturedZoneIdx = -1
            shadeWindowRef = null
            wallpaperContainerRef = null
            templateViewRef = null
            dofViewRef = null
            qsCenterViewRef = null
            appContextRef = null
        }
        mainHandler.removeCallbacksAndMessages(null)
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown.run()
        } else {
            mainHandler.post(teardown)
        }
    }

    private enum class TargetKind { WALLPAPER_CONTAINER, TEMPLATE_VIEW, DOF_VIEW }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        val enabled = prefs?.getBoolean(
            HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME),
            false,
        ) ?: false
        val mode = prefs?.getString(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_MODE,
            LockscreenLiquidConfig.MODE_SQUISHY,
        )?.takeIf { it in LockscreenLiquidConfig.VALID_MODES }
            ?: LockscreenLiquidConfig.MODE_SQUISHY
        val area = prefs?.getString(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_AREA,
            LockscreenLiquidConfig.AREA_FULL,
        )?.takeIf { it in LockscreenLiquidConfig.VALID_AREAS }
            ?: LockscreenLiquidConfig.AREA_FULL
        val zones = LockscreenLiquidConfig.parseZones(
            prefs?.getString(
                HookPreferences.KEY_LOCKSCREEN_LIQUID_ZONES,
                LockscreenLiquidConfig.DEFAULT_ZONES_SPEC,
            ),
        )
        val strength = (prefs?.getInt(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_STRENGTH,
            LockscreenLiquidConfig.STRENGTH_DEFAULT,
        ) ?: LockscreenLiquidConfig.STRENGTH_DEFAULT)
            .coerceIn(LockscreenLiquidConfig.STRENGTH_MIN, LockscreenLiquidConfig.STRENGTH_MAX)
        val bounce = (prefs?.getInt(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_BOUNCE,
            LockscreenLiquidConfig.BOUNCE_DEFAULT,
        ) ?: LockscreenLiquidConfig.BOUNCE_DEFAULT)
            .coerceIn(LockscreenLiquidConfig.BOUNCE_MIN, LockscreenLiquidConfig.BOUNCE_MAX)
        val radius = (prefs?.getInt(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_RADIUS,
            LockscreenLiquidConfig.RADIUS_DEFAULT,
        ) ?: LockscreenLiquidConfig.RADIUS_DEFAULT)
            .coerceIn(LockscreenLiquidConfig.RADIUS_MIN, LockscreenLiquidConfig.RADIUS_MAX)
        val shake = prefs?.getBoolean(HookPreferences.KEY_LOCKSCREEN_LIQUID_SHAKE, true) ?: true
        val shakeSens = (prefs?.getInt(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_SHAKE_SENS,
            LockscreenLiquidConfig.SHAKE_SENS_DEFAULT,
        ) ?: LockscreenLiquidConfig.SHAKE_SENS_DEFAULT)
            .coerceIn(LockscreenLiquidConfig.SHAKE_SENS_MIN, LockscreenLiquidConfig.SHAKE_SENS_MAX)
        val capture = prefs?.getBoolean(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_TOUCH_CAPTURE,
            true,
        ) ?: true
        val autoBounce = prefs?.getBoolean(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE,
            false,
        ) ?: false
        val autoInterval = (prefs?.getInt(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_INTERVAL,
            LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_DEFAULT,
        ) ?: LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_DEFAULT).coerceIn(
            LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MIN,
            LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MAX,
        )
        val autoPower = (prefs?.getInt(
            HookPreferences.KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_POWER,
            LockscreenLiquidConfig.AUTO_BOUNCE_POWER_DEFAULT,
        ) ?: LockscreenLiquidConfig.AUTO_BOUNCE_POWER_DEFAULT).coerceIn(
            LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MIN,
            LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MAX,
        )

        val next = LockscreenLiquidConfig.Settings(
            enabled = enabled,
            mode = mode,
            areaMode = area,
            zones = zones,
            strengthPct = strength,
            bouncePct = bounce,
            fullRadiusPct = radius,
            shakeEnabled = shake,
            shakeSensPct = shakeSens,
            touchCaptureInZones = capture,
            autoBounceEnabled = autoBounce,
            autoBounceIntervalDs = autoInterval,
            autoBouncePowerPct = autoPower,
        )
        config = next
        runOnMain {
            if (cleanedUp) return@runOnMain
            val dm = resolveDisplaySize()
            physics.configure(next, dm.first, dm.second)
        }
    }

    private fun hookNotificationShadeWindowView(cl: ClassLoader) {
        val cls = runCatching {
            Class.forName("com.android.systemui.shade.NotificationShadeWindowView", false, cl)
        }.getOrNull() ?: return

        runCatching {
            val onAttached = cls.getDeclaredMethod("onAttachedToWindow")
            module.hook(onAttached)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    val res = chain.proceed()
                    (chain.thisObject as? ViewGroup)?.let { onShadeWindowReady(it) }
                    res
                }
        }

        runCatching {
            val onDetached = cls.getDeclaredMethod("onDetachedFromWindow")
            module.hook(onDetached)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp) return@intercept chain.proceed()
                    if (chain.thisObject === shadeWindowRef?.get()) {
                        stopAndClearOnMain()
                        unregisterSensorOnMain()
                    }
                    chain.proceed()
                }
        }

        runCatching {
            val dispatchTouch = cls.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
            module.hook(dispatchTouch)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !config.enabled) return@intercept chain.proceed()
                    val self = chain.thisObject as? ViewGroup
                    if (self != null && shadeWindowRef?.get() !== self) {
                        onShadeWindowReady(self)
                    }
                    val ev = chain.getArg(0) as? MotionEvent ?: return@intercept chain.proceed()
                    val consumed = handleShadeTouchEvent(self, ev)
                    if (consumed) true else chain.proceed()
                }
        }
    }

    private fun hookStatusBarStateController(cl: ClassLoader) {
        val cls = runCatching {
            Class.forName("com.android.systemui.statusbar.StatusBarStateControllerImpl", false, cl)
        }.getOrNull() ?: return

        for (m in cls.declaredMethods) {
            val params = m.parameterTypes
            when {
                m.name == "setState" && params.size == 2 &&
                    params[0] == Int::class.javaPrimitiveType &&
                    params[1] == Boolean::class.javaPrimitiveType -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                val newState = chain.getArg(0) as? Int ?: return@intercept res
                                statusBarState = newState
                                if (newState == STATE_KEYGUARD) {
                                    keyguardShowing = true
                                    keyguardFadingAway = false
                                } else if (newState == STATE_SHADE) {
                                    keyguardShowing = false
                                    keyguardFadingAway = false
                                    bouncerShowing = false
                                    shadeExpansionFraction = 0f
                                }
                                onStateChanged()
                                res
                            }
                    }
                }
                m.name == "setIsDozing" && params.size == 1 &&
                    params[0] == Boolean::class.javaPrimitiveType -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                (chain.getArg(0) as? Boolean)?.let {
                                    isDozing = it
                                    onStateChanged()
                                }
                                res
                            }
                    }
                }
                m.name == "onShadeOrQsExpanded" && params.size == 1 -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                (chain.getArg(0) as? Boolean)?.let {
                                    shadeExpanded = it
                                    onStateChanged()
                                }
                                res
                            }
                    }
                }
            }
        }
    }

    private fun hookKeyguardStateController(cl: ClassLoader) {
        val cls = runCatching {
            Class.forName("com.android.systemui.statusbar.policy.KeyguardStateControllerImpl", false, cl)
        }.getOrNull() ?: return

        for (m in cls.declaredMethods) {
            val params = m.parameterTypes
            when {
                m.name == "notifyKeyguardState" && params.size == 2 &&
                    params[0] == Boolean::class.javaPrimitiveType &&
                    params[1] == Boolean::class.javaPrimitiveType -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                val showing = chain.getArg(0) as? Boolean ?: return@intercept res
                                val occluded = chain.getArg(1) as? Boolean ?: return@intercept res
                                keyguardShowing = showing
                                keyguardOccluded = occluded
                                if (showing) {
                                    keyguardFadingAway = false
                                } else {
                                    keyguardFadingAway = false
                                    bouncerShowing = false
                                }
                                onStateChanged()
                                res
                            }
                    }
                }
                m.name == "notifyPrimaryBouncerShowing" && params.size == 1 &&
                    params[0] == Boolean::class.javaPrimitiveType -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                (chain.getArg(0) as? Boolean)?.let {
                                    bouncerShowing = it
                                    onStateChanged()
                                }
                                res
                            }
                    }
                }
                m.name == "notifyKeyguardFadingAway" && params.size == 2 -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                keyguardFadingAway = true
                                onStateChanged()
                                chain.proceed()
                            }
                    }
                }
                m.name == "notifyKeyguardDoneFading" && params.isEmpty() -> {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                keyguardFadingAway = false
                                onStateChanged()
                                res
                            }
                    }
                }
            }
        }
    }

    private fun hookShadeExpansionStateManager(cl: ClassLoader) {
        val cls = runCatching {
            Class.forName("com.android.systemui.shade.ShadeExpansionStateManager", false, cl)
        }.getOrNull() ?: return

        for (m in cls.declaredMethods) {
            val params = m.parameterTypes
            if (m.name == "onPanelExpansionChanged" && params.isNotEmpty() &&
                params[0] == Float::class.javaPrimitiveType
            ) {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (cleanedUp) return@intercept chain.proceed()
                            val res = chain.proceed()
                            val fraction = chain.getArg(0) as? Float ?: return@intercept res
                            if (statusBarState == STATE_KEYGUARD || statusBarState == STATE_SHADE_LOCKED) {
                                // On keyguard, fraction == 1f is normal resting lockscreen on AOSP/OriginOS;
                                // only treat shade as pulling down when statusBarState == STATE_SHADE_LOCKED.
                                shadeExpansionFraction = if (statusBarState == STATE_SHADE_LOCKED) {
                                    fraction
                                } else {
                                    0f
                                }
                            } else {
                                shadeExpansionFraction = fraction
                            }
                            if (shadeExpansionFraction > 0.02f) {
                                onStateChanged()
                            }
                            res
                        }
                }
            }
        }
    }

    private fun hookPluginWallpaperView(pluginCl: ClassLoader, className: String, kind: TargetKind) {
        val cls = runCatching { Class.forName(className, false, pluginCl) }.getOrNull() ?: return
        val onAttached = runCatching { cls.getDeclaredMethod("onAttachedToWindow") }.getOrNull()
        if (onAttached != null) {
            runCatching {
                module.hook(onAttached)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp) return@intercept chain.proceed()
                        val res = chain.proceed()
                        (chain.thisObject as? View)?.let { registerTargetView(it, kind) }
                        res
                    }
            }
        } else {
            // StaticWallpaperDOFView / TemplateWallpaperView do not override onAttachedToWindow;
            // hook their constructors so new instances are registered immediately.
            for (ctor in cls.declaredConstructors) {
                runCatching {
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (cleanedUp) return@intercept chain.proceed()
                            val res = chain.proceed()
                            (chain.thisObject as? View)?.let { registerTargetView(it, kind) }
                            res
                        }
                }
            }
        }
    }

    private fun registerTargetView(view: View, kind: TargetKind) {
        when (kind) {
            TargetKind.WALLPAPER_CONTAINER -> wallpaperContainerRef = WeakReference(view)
            TargetKind.TEMPLATE_VIEW -> templateViewRef = WeakReference(view)
            TargetKind.DOF_VIEW -> dofViewRef = WeakReference(view)
        }
        val appCtx = view.context?.applicationContext ?: view.context
        if (appCtx != null && appContextRef?.get() == null) {
            appContextRef = WeakReference(appCtx)
        }
    }

    private fun onShadeWindowReady(shade: ViewGroup) {
        if (cleanedUp) return
        shadeWindowRef = WeakReference(shade)
        val appCtx = shade.context?.applicationContext ?: shade.context
        if (appCtx != null) {
            appContextRef = WeakReference(appCtx)
            if (statusBarState < 0) {
                runCatching {
                    val km = appCtx.getSystemService(Context.KEYGUARD_SERVICE) as? android.app.KeyguardManager
                    if (km != null) {
                        keyguardShowing = km.isKeyguardLocked
                        if (keyguardShowing) statusBarState = STATE_KEYGUARD
                    }
                    val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                    if (pm != null) {
                        isScreenOn = pm.isInteractive
                    }
                }
            }
            ensureScreenReceiverRegistered(appCtx)
        }
        scanWallpaperViewsFromShade(shade)
        syncPhysicsSurfaceSize()
        syncSensorStateOnMain()
        syncAutoBounceStateOnMain(justBecameInteractive = false)
    }

    @SuppressLint("PrivateApi")
    private fun discoverLiveShadeWindow() {
        if (cleanedUp) return
        val existing = shadeWindowRef?.get()
        if (existing != null && existing.isAttachedToWindow) {
            scanWallpaperViewsFromShade(existing)
            return
        }
        runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val wmg = wmgCls.getMethod("getInstance").invoke(null) ?: return@runCatching
            val viewsField = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            val views = viewsField.get(wmg) as? List<*> ?: return@runCatching
            for (v in views) {
                if (v is ViewGroup && v.javaClass.simpleName == "NotificationShadeWindowView") {
                    onShadeWindowReady(v)
                    break
                }
            }
        }
    }

    private fun scanWallpaperViewsFromShade(root: ViewGroup) {
        scanTree(root, 0)
    }

    private fun scanTree(group: ViewGroup, depth: Int) {
        if (depth > 14) return
        val count = group.childCount
        for (i in 0 until count) {
            val child = group.getChildAt(i) ?: continue
            when (child.javaClass.simpleName) {
                "KeyguardWallpaperContainer" -> wallpaperContainerRef = WeakReference(child)
                "TemplateWallpaperView" -> templateViewRef = WeakReference(child)
                "StaticWallpaperDOFView" -> dofViewRef = WeakReference(child)
                "QSCenterWindowView" -> qsCenterViewRef = WeakReference(child)
            }
            if (child is ViewGroup) {
                scanTree(child, depth + 1)
            }
        }
    }

    private fun isQsCenterVisible(): Boolean {
        val qs = qsCenterViewRef?.get() ?: return false
        return qs.isAttachedToWindow && qs.visibility == View.VISIBLE && qs.alpha > 0.05f
    }

    private fun isKeyguardInteractive(): Boolean {
        if (!isScreenOn || isDozing || bouncerShowing || keyguardFadingAway) return false
        if (keyguardOccluded || isQsCenterVisible()) return false
        if (statusBarState == STATE_SHADE || statusBarState == STATE_SHADE_LOCKED) return false
        if (shadeExpanded && statusBarState != STATE_KEYGUARD) return false
        if (shadeExpansionFraction > 0.02f) return false
        return keyguardShowing || statusBarState == STATE_KEYGUARD
    }

    private fun onStateChanged() {
        runOnMain {
            if (cleanedUp) return@runOnMain
            val interactive = config.enabled && isKeyguardInteractive()
            if (!interactive) {
                wasKeyguardInteractive = false
                cancelAutoBounceOnMain()
                resetTouchCapture()
                stopAndClearOnMain()
                unregisterSensorOnMain()
            } else {
                val justWoke = !wasKeyguardInteractive
                wasKeyguardInteractive = true
                shadeWindowRef?.get()?.let { scanWallpaperViewsFromShade(it) }
                syncPhysicsSurfaceSize()
                syncSensorStateOnMain()
                syncAutoBounceStateOnMain(justBecameInteractive = justWoke)
            }
        }
    }

    private fun syncAutoBounceStateOnMain(justBecameInteractive: Boolean) {
        if (cleanedUp || !config.enabled || !config.autoBounceEnabled || !isKeyguardInteractive()) {
            cancelAutoBounceOnMain()
            return
        }
        val intervalMs = config.autoBounceIntervalDs * 100L
        if (justBecameInteractive) {
            scheduleAutoBounceOnMain(WAKE_BOUNCE_DELAY_MS)
        } else if (!autoBounceScheduled) {
            scheduleAutoBounceOnMain(intervalMs)
        }
    }

    private fun scheduleAutoBounceOnMain(delayMs: Long) {
        mainHandler.removeCallbacks(autoBounceRunnable)
        if (cleanedUp || !config.enabled || !config.autoBounceEnabled || !isKeyguardInteractive()) {
            autoBounceScheduled = false
            return
        }
        autoBounceScheduled = true
        mainHandler.postDelayed(autoBounceRunnable, delayMs.coerceAtLeast(150L))
    }

    private fun cancelAutoBounceOnMain() {
        mainHandler.removeCallbacks(autoBounceRunnable)
        autoBounceScheduled = false
    }

    private fun handleShadeTouchEvent(shade: ViewGroup?, ev: MotionEvent): Boolean {
        if (!isKeyguardInteractive()) {
            resetTouchCapture()
            return false
        }
        val activeTargets = collectActiveWallpaperTargets()
        if (activeTargets.isEmpty()) {
            resetTouchCapture()
            return false
        }
        syncPhysicsSurfaceSize()

        val now = SystemClock.uptimeMillis()
        val rx = ev.rawX
        val ry = ev.rawY

        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetTouchCapture()
                val dm = resolveDisplaySize()
                // Ignore top status bar pull-down strip and bottom fingerprint/shortcut strip
                if (ry < dm.second * 0.09f || ry > dm.second * 0.87f) {
                    return false
                }
                // Never intercept touches on lockscreen notifications, media controls, or buttons
                if (shade != null && isTouchingInteractiveChild(shade, rx, ry, dm.first, dm.second)) {
                    return false
                }

                val woke = physics.onTouchDown(rx, ry, now)
                if (woke) {
                    trackingTouch = true
                    if (config.autoBounceEnabled) {
                        scheduleAutoBounceOnMain(config.autoBounceIntervalDs * 100L)
                    }
                    ensureChoreographerRunning()
                }

                if (woke &&
                    config.areaMode == LockscreenLiquidConfig.AREA_ZONES &&
                    config.touchCaptureInZones &&
                    config.mode == LockscreenLiquidConfig.MODE_SQUISHY
                ) {
                    val hitIdx = physics.hitTestZone(rx, ry)
                    if (hitIdx >= 0) {
                        capturingTouch = true
                        capturedPointerId = ev.getPointerId(0)
                        capturedZoneIdx = hitIdx
                        capturedDownX = rx
                        capturedDownY = ry
                        return true
                    }
                }
                return false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch cancels single-zone capture so pinch-to-edit / system gestures stay intact
                if (capturingTouch) {
                    physics.onTouchUp(now)
                    resetTouchCapture()
                }
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!trackingTouch) return false
                if (capturingTouch) {
                    val pIdx = ev.findPointerIndex(capturedPointerId)
                    if (pIdx < 0) {
                        physics.onTouchUp(now)
                        resetTouchCapture()
                        return false
                    }
                    // Fail-safe release if user drags very far away from the hotspot
                    if (capturedZoneIdx in 0 until physics.activeZoneCount()) {
                        val z = physics.zoneAt(capturedZoneIdx)
                        val maxSpan = max(z.rx, z.ry) * 3.2f
                        if (hypot(rx - capturedDownX, ry - capturedDownY) > maxSpan) {
                            physics.onTouchUp(now)
                            resetTouchCapture()
                            return false
                        }
                    }
                    if (physics.onTouchMove(rx, ry, now)) {
                        ensureChoreographerRunning()
                    }
                    return true
                }
                if (physics.onTouchMove(rx, ry, now)) {
                    ensureChoreographerRunning()
                }
                return false
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val wasCapturing = capturingTouch
                if (trackingTouch && physics.onTouchUp(now)) {
                    ensureChoreographerRunning()
                }
                if (trackingTouch && config.autoBounceEnabled) {
                    scheduleAutoBounceOnMain(config.autoBounceIntervalDs * 100L)
                }
                resetTouchCapture()
                return wasCapturing
            }
        }
        return false
    }

    private fun resetTouchCapture() {
        trackingTouch = false
        capturingTouch = false
        capturedPointerId = MotionEvent.INVALID_POINTER_ID
        capturedZoneIdx = -1
    }

    /**
     * Checks if `(rawX, rawY)` lands on a visible interactive lockscreen element such as a
     * notification card, media widget, fingerprint icon, or bottom shortcut button.
     */
    private fun isTouchingInteractiveChild(
        root: ViewGroup,
        rawX: Float,
        rawY: Float,
        screenW: Float,
        screenH: Float,
    ): Boolean {
        return checkInteractiveChild(root, rawX, rawY, screenW, screenH, 0)
    }

    private fun checkInteractiveChild(
        group: ViewGroup,
        rawX: Float,
        rawY: Float,
        screenW: Float,
        screenH: Float,
        depth: Int,
    ): Boolean {
        if (depth > 10) return false
        for (i in group.childCount - 1 downTo 0) {
            val child = group.getChildAt(i) ?: continue
            if (!child.isShown || child.alpha <= 0.02f) continue
            val name = child.javaClass.simpleName
            // Skip our own wallpaper containers & full-screen transparent wrappers
            if (name == "KeyguardWallpaperContainer" ||
                name == "TemplateWallpaperView" ||
                name == "StaticWallpaperDOFView" ||
                name == "BackingWallpaperSurfaceView" ||
                name == "WindowStyleEffectView"
            ) {
                continue
            }
            child.getLocationOnScreen(screenLocScratch)
            val left = screenLocScratch[0].toFloat()
            val top = screenLocScratch[1].toFloat()
            val right = left + child.width
            val bottom = top + child.height
            if (rawX < left || rawX > right || rawY < top || rawY > bottom) continue

            // Only treat bounded controls (not full-screen containers) as interactive blockers
            val isBoundedControl = child.width < screenW * 0.96f || child.height < screenH * 0.45f
            if (isBoundedControl && (
                    name.contains("NotificationRow", ignoreCase = true) ||
                        name.contains("ActivatableNotification", ignoreCase = true) ||
                        name.contains("Media", ignoreCase = true) ||
                        name.contains("Finger", ignoreCase = true) ||
                        name.contains("Shortcut", ignoreCase = true) ||
                        name.contains("Button", ignoreCase = true) ||
                        name.contains("Music", ignoreCase = true)
                    )
            ) {
                return true
            }
            if (child is ViewGroup && checkInteractiveChild(child, rawX, rawY, screenW, screenH, depth + 1)) {
                return true
            }
        }
        return false
    }

    private data class TargetEntry(val view: View, val clampEdges: Boolean)

    private fun collectActiveWallpaperTargets(): List<TargetEntry> {
        val shade = shadeWindowRef?.get()
        var container = wallpaperContainerRef?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
        var template = templateViewRef?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
        var dof = dofViewRef?.get()?.takeIf { it.isAttachedToWindow && it.isShown }

        if (container == null && template == null && shade != null && shade.isAttachedToWindow) {
            scanWallpaperViewsFromShade(shade)
            container = wallpaperContainerRef?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
            template = templateViewRef?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
            dof = dofViewRef?.get()?.takeIf { it.isAttachedToWindow && it.isShown }
        }

        val out = ArrayList<TargetEntry>(3)
        // Only treat KeyguardWallpaperContainer as an active static wallpaper layer when it
        // has at least one visible child (Vivo hides systemWallpaper when Live Wallpaper is active).
        val containerHasVisibleWallpaper = (container as? ViewGroup)?.let { vg ->
            hasVisibleWallpaperChild(vg)
        } ?: false

        if (container != null && containerHasVisibleWallpaper) {
            out.add(TargetEntry(container, clampEdges = true))
        }
        if (template != null && (container == null || !isDescendantOf(template, container))) {
            out.add(TargetEntry(template, clampEdges = true))
        }
        // Only apply to DOF foreground cutout if we also have a visible static/template background
        // so live-wallpaper DOF cutouts never separate awkwardly from an external live Surface.
        if (dof != null && out.isNotEmpty()) {
            out.add(TargetEntry(dof, clampEdges = true))
        }
        return out
    }

    private fun hasVisibleWallpaperChild(vg: ViewGroup): Boolean {
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i) ?: continue
            if (c.visibility == View.VISIBLE && c.width > 0 && c.height > 0 && c.alpha > 0.01f) {
                if (c is android.widget.ImageView) {
                    if (c.drawable != null) return true
                } else {
                    return true
                }
            }
        }
        return false
    }

    private fun isDescendantOf(view: View, ancestor: View): Boolean {
        var p = view.parent
        var hops = 0
        while (p is View && hops < 12) {
            if (p === ancestor) return true
            p = p.parent
            hops++
        }
        return false
    }

    private fun ensureChoreographerRunning() {
        runOnMain {
            if (cleanedUp || !config.enabled || !isKeyguardInteractive()) return@runOnMain
            if (choreographerRunning) return@runOnMain
            choreographerRunning = true
            lastFrameNs = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }
    }

    private fun applyShaderFrameOnMain() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val s = shader ?: return
        val targets = collectActiveWallpaperTargets()
        if (targets.isEmpty()) {
            clearAllRenderEffectsOnMain()
            return
        }

        val activeSet = HashSet<View>(targets.size)
        for (entry in targets) {
            val v = entry.view
            if (v.width < 2 || v.height < 2) continue
            v.getLocationOnScreen(screenLocScratch)
            val effect = runCatching {
                s.buildRenderEffect(
                    physics = physics,
                    mode = config.mode,
                    viewWidth = v.width.toFloat(),
                    viewHeight = v.height.toFloat(),
                    viewOriginX = screenLocScratch[0].toFloat(),
                    viewOriginY = screenLocScratch[1].toFloat(),
                    clampEdges = entry.clampEdges,
                )
            }.getOrNull()
            if (effect != null) {
                runCatching {
                    v.setRenderEffect(effect)
                    effectAppliedViews.add(v)
                    activeSet.add(v)
                }
            }
        }

        // Clear any stale view that is no longer in the active target set
        synchronized(effectAppliedViews) {
            val it = effectAppliedViews.iterator()
            while (it.hasNext()) {
                val v = it.next()
                if (v !in activeSet) {
                    runCatching { v.setRenderEffect(null) }
                    it.remove()
                }
            }
        }
    }

    private fun stopAndClearOnMain() {
        choreographerRunning = false
        lastFrameNs = 0L
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
        physics.reset()
        clearAllRenderEffectsOnMain()
    }

    private fun clearAllRenderEffectsOnMain() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        synchronized(effectAppliedViews) {
            for (v in effectAppliedViews) {
                runCatching { v.setRenderEffect(null) }
            }
            effectAppliedViews.clear()
        }
    }

    private fun syncPhysicsSurfaceSize() {
        val dm = resolveDisplaySize()
        physics.updateSurfaceSize(dm.first, dm.second)
    }

    private fun resolveDisplaySize(): Pair<Float, Float> {
        val shade = shadeWindowRef?.get()
        if (shade != null && shade.width >= 100 && shade.height >= 100) {
            return shade.width.toFloat() to shade.height.toFloat()
        }
        val ctx = appContextRef?.get()
        val dm = ctx?.resources?.displayMetrics
        if (dm != null && dm.widthPixels >= 100 && dm.heightPixels >= 100) {
            return dm.widthPixels.toFloat() to dm.heightPixels.toFloat()
        }
        return 1080f to 2400f
    }

    private fun syncSensorStateOnMain() {
        val shouldListen = !cleanedUp && config.enabled && config.shakeEnabled && isKeyguardInteractive()
        if (shouldListen) {
            registerSensorOnMain()
        } else {
            unregisterSensorOnMain()
        }
    }

    private fun registerSensorOnMain() {
        if (sensorRegistered || cleanedUp) return
        val ctx = appContextRef?.get() ?: return
        val sm = sensorManager ?: (ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager)
            ?.also { sensorManager = it } ?: return
        val linear = sm.getDefaultSensor(Sensor.TYPE_LINEAR_ACCELERATION)
        val sensor = if (linear != null) {
            usingRawAccelFallback = false
            linear
        } else {
            usingRawAccelFallback = true
            gravityInit = false
            sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        } ?: return

        runCatching {
            if (sm.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_GAME)) {
                sensorRegistered = true
            }
        }
    }

    private fun unregisterSensorOnMain() {
        if (!sensorRegistered) return
        sensorRegistered = false
        gravityInit = false
        runCatching { sensorManager?.unregisterListener(sensorListener) }
    }

    private fun ensureScreenReceiverRegistered(appCtx: Context) {
        if (screenReceiver != null || cleanedUp) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (cleanedUp) return
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        isScreenOn = false
                        onStateChanged()
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        isScreenOn = true
                        onStateChanged()
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        runCatching {
            appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            screenReceiver = receiver
            screenReceiverContextRef = WeakReference(appCtx)
        }.onFailure {
            module.log(Log.WARN, LockscreenLiquidConfig.TAG, "Failed registering screen receiver", it)
        }
    }

    private fun unregisterScreenReceiverOnMain() {
        val receiver = screenReceiver ?: return
        screenReceiver = null
        val ctx = screenReceiverContextRef?.get()
        screenReceiverContextRef = null
        if (ctx != null) {
            runCatching { ctx.unregisterReceiver(receiver) }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        private const val STATE_SHADE = 0
        private const val STATE_KEYGUARD = 1
        private const val STATE_SHADE_LOCKED = 2
        private const val WAKE_BOUNCE_DELAY_MS = 280L
    }
}
