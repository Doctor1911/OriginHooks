package com.originhooks.app.xposed.handlers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.app.KeyguardManager
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.Surface
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * "Lock in the island" (ported from ZeroXWare LockIslandHook + LockIslandView).
 *
 * While the phone is locked, draws a black capsule at the camera cutout through an overlay
 * window (same no-touch TYPE_NAVIGATION_BAR_PANEL window ZeroXWare uses):
 * - a padlock while the lock screen is shown,
 * - a rotating scan ring while face unlock is scanning,
 * - a shake when face unlock fails,
 * - an open/unlock animation when unlocking.
 * vivo's face unlock icon and tips are hidden (clip bounds set to empty) while the feature is
 * enabled.
 *
 * Hooks SystemUI `KeyguardStateControllerImpl.notifyKeyguardState/notifyKeyguardGoingAway` and
 * SystemUIPlugin `VivoFaceUnlockView`/`updateFaceIcon(int, ...)`.
 */
class LockIslandHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_LOCK)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    // Only the SystemUI process instance owns the overlay window; the SystemUIPlugin
    // process instance only hides vivo's face icon and reports face state.
    @Volatile private var ownsWindow: Boolean = false
    @Volatile private var app: Context? = null
    @Volatile private var power: PowerManager? = null
    @Volatile private var showing: Boolean = false
    @Volatile private var occluded: Boolean = false
    @Volatile private var unlocking: Boolean = false
    @Volatile private var holdingUnlocked: Boolean = false
    @Volatile private var failedUntil: Long = 0L
    @Volatile private var unlockedSinceMs: Long = 0L
    @Volatile private var unlockAutoHidden: Boolean = false
    @Volatile private var idleAutoHidden: Boolean = false
    @Volatile private var idleTimerScheduled: Boolean = false
    @Volatile private var face: Int = FACE_IDLE
    @Volatile private var view: LockIslandView? = null
    @Volatile private var windowParams: WindowManager.LayoutParams? = null
    @Volatile private var currentConfig: LockIslandView.Config = LockIslandView.Config()
    @Volatile private var currentOffsetY: Int = 0
    @Volatile private var autoHideUnlockedEnabled: Boolean = true
    @Volatile private var autoHideUnlockedMs: Long = DEFAULT_UNLOCKED_HOLD_MS
    @Volatile private var autoHideIdleEnabled: Boolean = true
    @Volatile private var autoHideIdleMs: Long = DEFAULT_IDLE_HIDE_MS
    @Volatile private var unlockHoldMs: Long = DEFAULT_UNLOCK_HOLD_MS
    @Volatile private var windowShown: Boolean = false
    @Volatile private var registeredReceiver: BroadcastReceiver? = null
    @Volatile private var registeredFaceReceiver: BroadcastReceiver? = null
    private val faceReceiverRegistered = AtomicBoolean(false)
    @Volatile private var nativeIslandReapply: (() -> Unit)? = null
    private val started = AtomicBoolean(false)
    private var startRetryAttempts = 0
    private val receiverRegistered = AtomicBoolean(false)
    private val installedSystemUi = AtomicBoolean(false)
    private val installedPluginLoaders = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )
    private val hookedFaceTypes = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<Class<*>, Boolean>()),
    )
    private val hookedNativeIslandTypes = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<Class<*>, Boolean>()),
    )
    private val faceViews = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<View, Boolean>()),
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val emptyRect = Rect()

    private val finishUnlock = Runnable {
        unlocking = false
        mainHandler.removeCallbacks(hardHide)
        if (unlockHoldMs > 0L) {
            holdingUnlocked = true
            mainHandler.removeCallbacks(hideAfterUnlockHold)
            mainHandler.postDelayed(hideAfterUnlockHold, unlockHoldMs)
            module.log(Log.INFO, TAG, "holding unlocked island for ${unlockHoldMs}ms")
        } else {
            view?.show(LockIslandView.Mode.HIDDEN)
            mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
        }
    }

    private val hideAfterUnlockHold = Runnable {
        if (cleanedUp || !enabled) {
            hideNow()
            return@Runnable
        }
        holdingUnlocked = false
        view?.show(LockIslandView.Mode.HIDDEN)
        mainHandler.removeCallbacks(hardHide)
        mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
    }

    private val hardHide = Runnable {
        if (!enabled) {
            hideNow()
            return@Runnable
        }
        if (holdingUnlocked) return@Runnable
        if (unlockAutoHidden || idleAutoHidden) {
            unlocking = false
            view?.reset()
            setWindowShown(false)
            return@Runnable
        }
        when (isKeyguardLocked(app)) {
            false -> hideNow()
            null -> if (!showing) hideNow()
            true -> {
                unlocking = false
                update()
            }
        }
    }

    private val faceFailUpdate = Runnable { update() }

    private val autoHideUnlocked = Runnable {
        if (cleanedUp || !enabled) return@Runnable
        if (holdingUnlocked) return@Runnable
        if (face == FACE_UNLOCKED && !unlocking) {
            unlockAutoHidden = true
            view?.show(LockIslandView.Mode.HIDDEN)
            mainHandler.removeCallbacks(hardHide)
            mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
        }
    }

    private val autoHideIdle = Runnable {
        idleTimerScheduled = false
        if (cleanedUp || !enabled || !autoHideIdleEnabled) return@Runnable
        if (unlocking || holdingUnlocked) return@Runnable
        if (!showing || occluded) return@Runnable
        val failActive = (face == FACE_FAILED || face == FACE_FAIL_ANIM) &&
            SystemClock.uptimeMillis() < failedUntil
        if (face != FACE_SCANNING && face != FACE_UNLOCKED && !failActive) {
            idleAutoHidden = true
            view?.show(LockIslandView.Mode.HIDDEN)
            mainHandler.removeCallbacks(hardHide)
            mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
        }
    }

    private val screenOnRefresh = Runnable { refreshAfterScreenOn() }

    private fun refreshAfterScreenOn() {
        if (cleanedUp || !enabled) return
        if (!started.get() || power == null) {
            ensureStartedWithRetry()
            return
        }
        // PowerManager.isInteractive can still be false shortly after ACTION_SCREEN_ON.
        val pm = power ?: return
        if (!pm.isInteractive) {
            mainHandler.removeCallbacks(screenOnRefresh)
            mainHandler.postDelayed(screenOnRefresh, 250L)
            return
        }
        syncShowingFromKeyguard(app)
        update()
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (cleanedUp) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    face = FACE_IDLE
                    hideNow()
                }
                Intent.ACTION_SCREEN_ON -> {
                    mainHandler.removeCallbacks(screenOnRefresh)
                    mainHandler.postDelayed(screenOnRefresh, 250L)
                }
                Intent.ACTION_USER_PRESENT -> onUserPresent(context)
                else -> update()
            }
        }
    }

    // On OS5 VivoFaceUnlockView lives in the separate com.vivo.systemuiplugin:island
    // process while the overlay window lives in com.android.systemui. The plugin
    // instance forwards scan/fail/unlock states over this broadcast so the primary
    // instance can drive its overlay animation.
    private val faceStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (cleanedUp || !enabled) return
            if (intent?.action != ACTION_FACE_STATE) return
            val state = intent.getIntExtra(EXTRA_FACE_STATE, -1)
            if (state < 0) return
            postMain { onFace(state, app) }
        }
    }

    fun installSystemUi(classLoader: ClassLoader) {
        if (!installedSystemUi.compareAndSet(false, true)) return
        val cls = runCatching {
            Class.forName(STATE_CONTROLLER, false, classLoader)
        }.getOrNull()
        if (cls == null) {
            module.log(Log.WARN, TAG, "INSTALL_MISSING $STATE_CONTROLLER")
            installedSystemUi.set(false)
            return
        }
        var hooked = 0
        runCatching {
            for (method in cls.declaredMethods) {
                val params = method.parameterTypes
                when {
                    method.name == "notifyKeyguardState" && params.size == 2 &&
                        params[0] == Boolean::class.javaPrimitiveType &&
                        params[1] == Boolean::class.javaPrimitiveType -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                val nowShowing = chain.getArg(0) as? Boolean ?: false
                                val nowOccluded = chain.getArg(1) as? Boolean ?: false
                                val ctx = contextFrom(chain.thisObject)
                                postMain { onKeyguard(nowShowing, nowOccluded, ctx) }
                                res
                            }
                        hooked++
                    }
                    method.name == "notifyKeyguardGoingAway" && params.size == 1 &&
                        params[0] == Boolean::class.javaPrimitiveType -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (cleanedUp) return@intercept chain.proceed()
                                val res = chain.proceed()
                                if (chain.getArg(0) == true) {
                                    val ctx = contextFrom(chain.thisObject)
                                    postMain {
                                        if (start(ctx)) unlock()
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                }
            }
        }.onFailure { module.log(Log.WARN, TAG, "SYSTEMUI_HOOK_ERROR ${it.message}") }
        if (hooked > 0) {
            ownsWindow = true
            module.log(Log.INFO, TAG, "LockIsland SystemUI hook installed ($hooked hooks)")
            val ctx = resolveCurrentApp()
            postMain { ensureStartedWithRetry(ctx) }
        } else {
            installedSystemUi.set(false)
        }
    }

    fun installPlugin(classLoader: ClassLoader) {
        if (!installedPluginLoaders.add(classLoader)) return
        val cls = runCatching {
            Class.forName(FACE_VIEW, false, classLoader)
        }.getOrNull()
        if (cls == null) {
            installedPluginLoaders.remove(classLoader)
            return
        }
        if (!hookedFaceTypes.add(cls)) return
        var hooked = 0
        for (name in listOf("onFinishInflate", "onAttachedToWindow", "updateViewVisibility")) {
            val method = runCatching { cls.getDeclaredMethod(name) }.getOrNull() ?: continue
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp) return@intercept chain.proceed()
                        val res = chain.proceed()
                        val faceView = chain.thisObject as? View
                        if (faceView != null) {
                            faceViews.add(faceView)
                            start(faceView.context)
                            conceal(faceView)
                        }
                        res
                    }
                hooked++
            }.onFailure { module.log(Log.WARN, TAG, "FACE_HOOK_ERROR $name ${it.message}") }
        }
        val tipsMethods = runCatching {
            cls.declaredMethods.filter { it.name == "setFaceTipsText" }
        }.getOrDefault(emptyList())
        for (method in tipsMethods) {
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp) return@intercept chain.proceed()
                        val res = chain.proceed()
                        val faceView = chain.thisObject as? View
                        if (faceView != null) {
                            faceViews.add(faceView)
                            start(faceView.context)
                            conceal(faceView)
                        }
                        res
                    }
                hooked++
            }.onFailure { module.log(Log.WARN, TAG, "FACE_TIPS_HOOK_ERROR ${it.message}") }
        }
        val updateMethods = runCatching {
            cls.declaredMethods.filter {
                it.name == "updateFaceIcon" &&
                    it.parameterTypes.isNotEmpty() &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }
        }.getOrDefault(emptyList())
        for (method in updateMethods) {
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp) return@intercept chain.proceed()
                        val res = chain.proceed()
                        val faceView = chain.thisObject as? View
                        if (faceView != null) {
                            faceViews.add(faceView)
                            start(faceView.context)
                            conceal(faceView)
                        }
                        val state = chain.getArg(0) as? Int
                        if (state != null) {
                            val ctx = faceView?.context
                            if (ownsWindow) {
                                postMain { onFace(state, ctx) }
                            } else {
                                broadcastFaceState(ctx, state)
                            }
                        }
                        res
                    }
                hooked++
            }.onFailure { module.log(Log.WARN, TAG, "FACE_STATE_HOOK_ERROR ${it.message}") }
        }
        if (hooked > 0) {
            module.log(
                Log.INFO,
                TAG,
                "LockIsland face view hook installed ($hooked hooks; tips=${tipsMethods.size} update=${updateMethods.size})",
            )
            postMain { discoverExistingFaceViews(cls) }
        } else {
            hookedFaceTypes.remove(cls)
        }
        installNativeIslandHooks(classLoader)
    }

    /**
     * vivo's native SmartIsland capsule is wider (130dp) than the compact lock capsule and
     * keeps showing its face-scan glyph behind our overlay on OriginOS 5. Hide the native
     * island window while the lock-screen overlay is active, then let it return on unlock.
     */
    private fun installNativeIslandHooks(classLoader: ClassLoader) {
        val controllerCls = runCatching {
            Class.forName(NATIVE_ISLAND_CONTROLLER, false, classLoader)
        }.getOrNull() ?: return
        if (!hookedNativeIslandTypes.add(controllerCls)) return
        val stateCls = runCatching {
            Class.forName(NATIVE_ISLAND_STATE, false, classLoader)
        }.getOrNull() ?: run {
            hookedNativeIslandTypes.remove(controllerCls)
            return
        }
        val keyguardField = runCatching {
            stateCls.getDeclaredField("mKeyguardShowing").apply { isAccessible = true }
        }.getOrNull() ?: run {
            hookedNativeIslandTypes.remove(controllerCls)
            return
        }
        val contextField = runCatching {
            controllerCls.getDeclaredField("mContext").apply { isAccessible = true }
        }.getOrNull() ?: run {
            hookedNativeIslandTypes.remove(controllerCls)
            return
        }
        val islandField = runCatching {
            controllerCls.getDeclaredField("mIslandView").apply { isAccessible = true }
        }.getOrNull() ?: run {
            hookedNativeIslandTypes.remove(controllerCls)
            return
        }
        val visibleField = runCatching {
            controllerCls.getDeclaredField("mVisible").apply { isAccessible = true }
        }.getOrNull()
        val currentStateField = runCatching {
            controllerCls.getDeclaredField("mCurrentState").apply { isAccessible = true }
        }.getOrNull()
        val applyMethod = runCatching {
            controllerCls.getDeclaredMethod("apply", stateCls).apply { isAccessible = true }
        }.getOrNull()
        val methods = runCatching {
            controllerCls.declaredMethods.filter { it.name == "applyVisible" && it.parameterCount == 1 }
        }.getOrDefault(emptyList())
        var hooked = 0
        for (method in methods) {
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (cleanedUp) return@intercept res
                        val controller = chain.thisObject ?: return@intercept res
                        val ctx = runCatching { contextField.get(controller) as? Context }.getOrNull()
                        if (ctx != null) start(ctx)
                        val island = runCatching { islandField.get(controller) as? View }.getOrNull()
                            ?: return@intercept res
                        if (applyMethod != null && currentStateField != null) {
                            val controllerRef = WeakReference(controller)
                            nativeIslandReapply = {
                                val ctrl = controllerRef.get()
                                if (ctrl != null) {
                                    val freshState = runCatching { currentStateField.get(ctrl) }.getOrNull()
                                    if (freshState != null) {
                                        runCatching { applyMethod.invoke(ctrl, freshState) }
                                    }
                                }
                            }
                        }
                        val locked = runCatching { keyguardField.getBoolean(null) }.getOrDefault(false)
                        if (enabled && locked) {
                            if (island.visibility != View.GONE) {
                                island.visibility = View.GONE
                            }
                            if (visibleField != null) {
                                runCatching { visibleField.setBoolean(controller, false) }
                            }
                        }
                        res
                    }
                hooked++
            }.onFailure {
                module.log(Log.WARN, TAG, "NATIVE_ISLAND_HOOK_ERROR ${it.message}")
            }
        }
        if (hooked > 0) {
            module.log(Log.INFO, TAG, "LockIsland native island hide hook installed ($hooked hooks)")
        } else {
            hookedNativeIslandTypes.remove(controllerCls)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        val isToggle = key == null || key == enabledKey
        val isConfig = key == null ||
            key == HookPreferences.KEY_ISLAND_LOCK_STYLE ||
            key == HookPreferences.KEY_ISLAND_LOCK_SHOW_SCAN_BAR ||
            key == HookPreferences.KEY_ISLAND_LOCK_ALWAYS_EXPAND ||
            key == HookPreferences.KEY_ISLAND_LOCK_EXPAND_MODE ||
            key == HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_UNLOCKED ||
            key == HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_SEC ||
            key == HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_IDLE ||
            key == HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_IDLE_SEC ||
            key == HookPreferences.KEY_ISLAND_LOCK_UNLOCK_HOLD_SEC ||
            key == HookPreferences.KEY_ISLAND_LOCK_OFFSET_Y
        if (!isToggle && !isConfig) return

        val value = readEnabled()
        val newConfig = readConfig()
        val newOffsetY = readOffsetY(app)
        val newAutoHideEnabled = readAutoHideUnlockedEnabled()
        val newAutoHideMs = readAutoHideUnlockedMs()
        val newAutoHideIdleEnabled = readAutoHideIdleEnabled()
        val newAutoHideIdleMs = readAutoHideIdleMs()
        val newUnlockHoldMs = readUnlockHoldMs()
        postMain {
            currentConfig = newConfig
            currentOffsetY = newOffsetY
            autoHideUnlockedEnabled = newAutoHideEnabled
            autoHideUnlockedMs = newAutoHideMs
            autoHideIdleEnabled = newAutoHideIdleEnabled
            autoHideIdleMs = newAutoHideIdleMs
            unlockHoldMs = newUnlockHoldMs
            if (!newAutoHideEnabled) {
                mainHandler.removeCallbacks(autoHideUnlocked)
                unlockAutoHidden = false
            }
            if (key == null ||
                key == HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_IDLE ||
                key == HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_IDLE_SEC
            ) {
                mainHandler.removeCallbacks(autoHideIdle)
                idleTimerScheduled = false
                idleAutoHidden = false
            }
            if (newUnlockHoldMs <= 0L && holdingUnlocked) {
                holdingUnlocked = false
                mainHandler.removeCallbacks(hideAfterUnlockHold)
                view?.show(LockIslandView.Mode.HIDDEN)
                mainHandler.removeCallbacks(hardHide)
                mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
            }
            view?.applyConfig(newConfig)
            applyWindowOffset(newOffsetY)
            if (isToggle) {
                enabled = value
                val types = synchronized(hookedFaceTypes) { hookedFaceTypes.toList() }
                for (cls in types) {
                    discoverExistingFaceViews(cls)
                }
                val snapshot = synchronized(faceViews) { faceViews.toList() }
                for (faceView in snapshot) {
                    conceal(faceView)
                }
                if (!value) {
                    hideNow()
                } else {
                    ensureStartedWithRetry()
                }
                runCatching { nativeIslandReapply?.invoke() }
            } else if (enabled) {
                update()
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        val cleanup = Runnable {
            showing = false
            occluded = false
            unlocking = false
            holdingUnlocked = false
            failedUntil = 0L
            unlockedSinceMs = 0L
            unlockAutoHidden = false
            idleAutoHidden = false
            idleTimerScheduled = false
            face = FACE_IDLE
            mainHandler.removeCallbacksAndMessages(null)
            val views = synchronized(faceViews) { faceViews.toList() }
            for (faceView in views) {
                runCatching { faceView.clipBounds = null }
            }
            faceViews.clear()
            val oldView = view
            view = null
            windowParams = null
            windowShown = false
            if (oldView != null) {
                runCatching {
                    val wm = (oldView.context ?: app)?.getSystemService(WindowManager::class.java)
                    wm?.removeViewImmediate(oldView)
                }.onFailure {
                    module.log(Log.WARN, TAG, "CLEANUP_VIEW_ERROR ${it.message}")
                }
            }
            val oldReceiver = registeredReceiver
            registeredReceiver = null
            receiverRegistered.set(false)
            if (oldReceiver != null) {
                runCatching { app?.unregisterReceiver(oldReceiver) }
            }
            val oldFaceReceiver = registeredFaceReceiver
            registeredFaceReceiver = null
            faceReceiverRegistered.set(false)
            if (oldFaceReceiver != null) {
                runCatching { app?.unregisterReceiver(oldFaceReceiver) }
            }
            val reapplyNative = nativeIslandReapply
            nativeIslandReapply = null
            runCatching { reapplyNative?.invoke() }
            started.set(false)
            startRetryAttempts = 0
            installedSystemUi.set(false)
            installedPluginLoaders.clear()
            hookedFaceTypes.clear()
            hookedNativeIslandTypes.clear()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            cleanup.run()
        } else {
            mainHandler.post(cleanup)
        }
    }

    private fun readEnabled(): Boolean {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return false
        return runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
    }

    private fun readConfig(): LockIslandView.Config {
        val prefs = runCatching { prefsProvider() }.getOrNull()
        val styleKey = runCatching {
            prefs?.getString(
                HookPreferences.KEY_ISLAND_LOCK_STYLE,
                HookPreferences.ISLAND_LOCK_STYLE_EXPANDED,
            )
        }.getOrNull()
        val style = if (styleKey == HookPreferences.ISLAND_LOCK_STYLE_COMPACT) {
            LockIslandView.Style.COMPACT
        } else {
            LockIslandView.Style.EXPANDED
        }
        val showScanBar = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_ISLAND_LOCK_SHOW_SCAN_BAR, true)
        }.getOrNull() ?: true
        val expandModeKey = runCatching {
            prefs?.getString(HookPreferences.KEY_ISLAND_LOCK_EXPAND_MODE, "")
        }.getOrNull().orEmpty()
        val expandMode = when (expandModeKey) {
            HookPreferences.ISLAND_LOCK_EXPAND_NEVER -> LockIslandView.ExpandMode.NEVER
            HookPreferences.ISLAND_LOCK_EXPAND_ON_SCAN -> LockIslandView.ExpandMode.ON_SCAN
            HookPreferences.ISLAND_LOCK_EXPAND_ALWAYS -> LockIslandView.ExpandMode.ALWAYS
            else -> {
                val legacyAlways = runCatching {
                    prefs?.getBoolean(HookPreferences.KEY_ISLAND_LOCK_ALWAYS_EXPAND, false)
                }.getOrNull() ?: false
                if (legacyAlways) LockIslandView.ExpandMode.ALWAYS else LockIslandView.ExpandMode.ON_SCAN
            }
        }
        return LockIslandView.Config(
            style = style,
            showScanBar = showScanBar,
            expandMode = expandMode,
        )
    }

    private fun readOffsetY(context: Context?): Int {
        val prefs = runCatching { prefsProvider() }.getOrNull()
        if (prefs != null && runCatching { prefs.contains(HookPreferences.KEY_ISLAND_LOCK_OFFSET_Y) }.getOrDefault(false)) {
            return runCatching {
                prefs.getInt(HookPreferences.KEY_ISLAND_LOCK_OFFSET_Y, 0)
            }.getOrDefault(0).coerceIn(MIN_OFFSET, MAX_OFFSET)
        }
        return if (context != null) readIslandOffset(context) else 0
    }

    private fun applyWindowOffset(px: Int) {
        val islandView = view ?: return
        val params = windowParams ?: return
        if (!placeOffset(params, px)) return
        runCatching {
            val wm = (islandView.context ?: app)?.getSystemService(WindowManager::class.java)
            wm?.updateViewLayout(islandView, params)
        }
    }

    private fun readAutoHideUnlockedEnabled(): Boolean {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return true
        return runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_UNLOCKED, true)
        }.getOrDefault(true)
    }

    private fun readAutoHideUnlockedMs(): Long {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return DEFAULT_UNLOCKED_HOLD_MS
        val sec = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_SEC, 3)
        }.getOrDefault(3).coerceIn(1, 10)
        return sec * 1000L
    }

    private fun readAutoHideIdleEnabled(): Boolean {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return true
        return runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_IDLE, true)
        }.getOrDefault(true)
    }

    private fun readAutoHideIdleMs(): Long {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return DEFAULT_IDLE_HIDE_MS
        val sec = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_LOCK_AUTO_HIDE_IDLE_SEC, 3)
        }.getOrDefault(3).coerceIn(1, 15)
        return sec * 1000L
    }

    private fun readUnlockHoldMs(): Long {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return DEFAULT_UNLOCK_HOLD_MS
        val sec = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_LOCK_UNLOCK_HOLD_SEC, 0)
        }.getOrDefault(0).coerceIn(0, 30)
        return sec * 1000L
    }

    private fun start(context: Context?): Boolean {
        if (cleanedUp) return false
        if (started.get()) return enabled
        val ctx = (context ?: resolveCurrentApp() ?: return false).applicationContext ?: context ?: return false
        if (!started.compareAndSet(false, true)) return enabled
        app = ctx
        power = runCatching { ctx.getSystemService(PowerManager::class.java) }.getOrNull()
        enabled = readEnabled()
        currentConfig = readConfig()
        currentOffsetY = readOffsetY(ctx)
        autoHideUnlockedEnabled = readAutoHideUnlockedEnabled()
        autoHideUnlockedMs = readAutoHideUnlockedMs()
        autoHideIdleEnabled = readAutoHideIdleEnabled()
        autoHideIdleMs = readAutoHideIdleMs()
        unlockHoldMs = readUnlockHoldMs()
        registerReceiver(ctx)
        return enabled
    }

    private fun tryStart(context: Context?): Boolean {
        if (cleanedUp) return false
        if (started.get()) return true
        val ctx = context ?: resolveCurrentApp() ?: return false
        start(ctx)
        return started.get()
    }

    private val startRetry: Runnable = Runnable {
        if (cleanedUp || started.get()) {
            startRetryAttempts = 0
            return@Runnable
        }
        if (tryStart(resolveCurrentApp())) {
            startRetryAttempts = 0
            if (enabled) {
                syncShowingFromKeyguard(app)
                update()
            }
            return@Runnable
        }
        startRetryAttempts++
        if (startRetryAttempts < MAX_START_RETRIES) {
            mainHandler.postDelayed(startRetry, START_RETRY_MS)
        } else {
            module.log(Log.WARN, TAG, "START_RETRY_EXHAUSTED attempts=$startRetryAttempts")
            startRetryAttempts = 0
        }
    }

    private fun ensureStartedWithRetry(context: Context? = null) {
        if (cleanedUp) return
        if (started.get()) {
            if (enabled) {
                syncShowingFromKeyguard(app)
                update()
            }
            return
        }
        if (tryStart(context)) {
            startRetryAttempts = 0
            mainHandler.removeCallbacks(startRetry)
            if (enabled) {
                syncShowingFromKeyguard(app)
                update()
            }
            return
        }
        startRetryAttempts = 0
        mainHandler.removeCallbacks(startRetry)
        mainHandler.postDelayed(startRetry, START_RETRY_MS)
    }

    private fun registerReceiver(context: Context) {
        if (!receiverRegistered.compareAndSet(false, true)) return
        runCatching {
            val filter = IntentFilter(Intent.ACTION_SCREEN_ON).apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            @Suppress("DEPRECATION")
            context.registerReceiver(screenReceiver, filter, null, mainHandler, Context.RECEIVER_EXPORTED)
            registeredReceiver = screenReceiver
        }.onFailure {
            receiverRegistered.set(false)
            registeredReceiver = null
            module.log(Log.WARN, TAG, "RECEIVER_ERROR ${it.message}")
        }
        if (ownsWindow && faceReceiverRegistered.compareAndSet(false, true)) {
            runCatching {
                val faceFilter = IntentFilter(ACTION_FACE_STATE)
                if (Build.VERSION.SDK_INT >= 33) {
                    context.registerReceiver(
                        faceStateReceiver,
                        faceFilter,
                        FACE_STATE_PERMISSION,
                        mainHandler,
                        Context.RECEIVER_EXPORTED,
                    )
                } else {
                    @Suppress("DEPRECATION")
                    context.registerReceiver(
                        faceStateReceiver,
                        faceFilter,
                        FACE_STATE_PERMISSION,
                        mainHandler,
                    )
                }
                registeredFaceReceiver = faceStateReceiver
            }.onFailure {
                faceReceiverRegistered.set(false)
                registeredFaceReceiver = null
                module.log(Log.WARN, TAG, "FACE_RECEIVER_ERROR ${it.message}")
            }
        }
    }

    private fun broadcastFaceState(context: Context?, state: Int) {
        if (cleanedUp || !enabled) return
        runCatching {
            val intent = Intent(ACTION_FACE_STATE).apply {
                setPackage(FeatureRegistry.PKG_SYSTEMUI)
                putExtra(EXTRA_FACE_STATE, state)
            }
            (context ?: app ?: resolveCurrentApp())?.applicationContext?.sendBroadcast(intent)
            module.log(Log.INFO, TAG, "forward face state=$state to SystemUI")
        }.onFailure {
            module.log(Log.WARN, TAG, "FACE_BROADCAST_ERROR ${it.message}")
        }
    }

    private fun resolveCurrentApp(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        (at.getMethod("currentApplication").invoke(null) as? Context)?.applicationContext
    }.getOrNull()

    private fun contextFrom(controller: Any?): Context? {
        if (controller != null) {
            runCatching {
                val field = controller.javaClass.getDeclaredField("mContext")
                field.isAccessible = true
                (field.get(controller) as? Context)?.let { return it.applicationContext ?: it }
            }
        }
        return resolveCurrentApp()
    }

    private fun discoverExistingFaceViews(faceCls: Class<*>) {
        if (cleanedUp) return
        runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val wmg = wmgCls.getMethod("getInstance").invoke(null) ?: return
            val viewsField = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            val roots = (viewsField.get(wmg) as? List<*>)?.toList().orEmpty()
            for (root in roots) {
                val rootView = root as? View ?: continue
                collectFaceViews(rootView, faceCls)
            }
        }
    }

    private fun collectFaceViews(view: View, faceCls: Class<*>) {
        if (faceCls.isInstance(view)) {
            faceViews.add(view)
            start(view.context)
            conceal(view)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i) ?: continue
                collectFaceViews(child, faceCls)
            }
        }
    }

    private fun conceal(faceView: View) {
        if (enabled) {
            val clip = faceView.clipBounds
            if (clip == emptyRect) return
            faceView.clipBounds = Rect(emptyRect)
        } else {
            if (faceView.clipBounds == emptyRect) {
                faceView.clipBounds = null
            }
        }
    }

    private fun onKeyguard(nowShowing: Boolean, nowOccluded: Boolean, context: Context?) {
        if (cleanedUp) return
        val wasShowing = showing
        val wasOccluded = occluded
        val locked = isKeyguardLocked(context)
        val effectiveShowing = if (nowShowing) locked != false else false
        if (nowShowing != effectiveShowing) {
            module.log(Log.INFO, TAG, "Ignoring stale keyguard showing=true (locked=$locked)")
        }
        if (unlocking && effectiveShowing) {
            module.log(Log.INFO, TAG, "Ignoring keyguard showing=true while unlock is finishing")
            occluded = nowOccluded
            return
        }
        showing = effectiveShowing
        occluded = nowOccluded
        module.log(
            Log.INFO,
            TAG,
            "onKeyguard showing=$nowShowing occluded=$nowOccluded -> effective=$effectiveShowing " +
                "wasShowing=$wasShowing unlocking=$unlocking windowShown=$windowShown",
        )
        if (start(context)) {
            if (!effectiveShowing) {
                when {
                    unlocking -> {
                        module.log(Log.INFO, TAG, "Keyguard hidden while unlocking; keeping hide fallback")
                        mainHandler.removeCallbacks(hardHide)
                        mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
                    }
                    holdingUnlocked -> Unit
                    windowShown || wasShowing -> unlock()
                    else -> hideNow()
                }
            } else {
                if (unlocking || holdingUnlocked) {
                    unlocking = false
                    holdingUnlocked = false
                    mainHandler.removeCallbacks(finishUnlock)
                    mainHandler.removeCallbacks(hardHide)
                    mainHandler.removeCallbacks(hideAfterUnlockHold)
                }
                if ((!wasShowing || wasOccluded) && !nowOccluded) {
                    idleAutoHidden = false
                    idleTimerScheduled = false
                    mainHandler.removeCallbacks(autoHideIdle)
                }
                update()
            }
        }
    }

    private fun onUserPresent(context: Context?) {
        if (cleanedUp) return
        val locked = isKeyguardLocked(context)
        module.log(
            Log.INFO,
            TAG,
            "onUserPresent locked=$locked wasShowing=$showing unlocking=$unlocking windowShown=$windowShown",
        )
        if (locked == true) return
        showing = false
        occluded = false
        if (!enabled) {
            hideNow()
            return
        }
        when {
            unlocking -> {
                mainHandler.removeCallbacks(hardHide)
                mainHandler.postDelayed(hardHide, HARD_HIDE_FALLBACK_MS)
            }
            holdingUnlocked -> Unit
            windowShown -> unlock()
            else -> hideNow()
        }
    }

    private fun syncShowingFromKeyguard(context: Context?) {
        if (cleanedUp || !enabled || unlocking || holdingUnlocked || showing) return
        if (power?.isInteractive != true) return
        if (isKeyguardLocked(context ?: app) == true) showing = true
    }

    private fun onFace(state: Int, context: Context?) {
        if (cleanedUp) return
        val previous = face
        if (state != previous) {
            module.log(Log.INFO, TAG, "face state=$state (prev=$previous) ownsWindow=$ownsWindow")
        }
        face = state
        if (state == FACE_UNLOCKED) {
            if (unlockedSinceMs == 0L) {
                unlockedSinceMs = SystemClock.uptimeMillis()
                unlockAutoHidden = false
                mainHandler.removeCallbacks(autoHideUnlocked)
                if (autoHideUnlockedEnabled) {
                    mainHandler.postDelayed(autoHideUnlocked, autoHideUnlockedMs)
                }
            }
        } else {
            unlockedSinceMs = 0L
            unlockAutoHidden = false
            mainHandler.removeCallbacks(autoHideUnlocked)
        }
        if (start(context)) {
            syncShowingFromKeyguard(context)
            if ((state == FACE_FAILED || state == FACE_FAIL_ANIM) &&
                previous == FACE_SCANNING && windowShown
            ) {
                failedUntil = SystemClock.uptimeMillis() + FAIL_HOLD_MS
                mainHandler.removeCallbacks(faceFailUpdate)
                mainHandler.postDelayed(faceFailUpdate, FAIL_HOLD_MS)
            }
            update()
        }
    }

    private fun update() {
        if (cleanedUp || !enabled || unlocking || holdingUnlocked || !ownsWindow) return
        val pm = power
        if (pm == null || !pm.isInteractive || !portrait()) {
            hideNow()
            return
        }
        if (isKeyguardLocked(app) == false) {
            showing = false
            if (windowShown) unlock() else hideNow()
            return
        }
        if (showing && !occluded) {
            if (face == FACE_UNLOCKED && unlockAutoHidden) {
                if (windowShown && view?.mode != LockIslandView.Mode.HIDDEN) {
                    view?.show(LockIslandView.Mode.HIDDEN)
                }
                return
            }
            val mode = when {
                (face == FACE_FAILED || face == FACE_FAIL_ANIM) &&
                    SystemClock.uptimeMillis() < failedUntil -> LockIslandView.Mode.FAILED
                face == FACE_SCANNING -> LockIslandView.Mode.SCANNING
                face == FACE_UNLOCKED -> LockIslandView.Mode.UNLOCKED
                else -> LockIslandView.Mode.LOCKED
            }
            if (mode == LockIslandView.Mode.LOCKED) {
                if (autoHideIdleEnabled && idleAutoHidden) {
                    if (windowShown && view?.mode != LockIslandView.Mode.HIDDEN) {
                        view?.show(LockIslandView.Mode.HIDDEN)
                    }
                    return
                }
                ensureWindow()?.show(mode)
                if (autoHideIdleEnabled && !idleTimerScheduled) {
                    idleTimerScheduled = true
                    mainHandler.removeCallbacks(autoHideIdle)
                    mainHandler.postDelayed(autoHideIdle, autoHideIdleMs)
                }
                return
            }
            idleAutoHidden = false
            idleTimerScheduled = false
            mainHandler.removeCallbacks(autoHideIdle)
            if (mode == LockIslandView.Mode.UNLOCKED && unlockedSinceMs == 0L) {
                unlockedSinceMs = SystemClock.uptimeMillis()
                mainHandler.removeCallbacks(autoHideUnlocked)
                if (autoHideUnlockedEnabled) {
                    mainHandler.postDelayed(autoHideUnlocked, autoHideUnlockedMs)
                }
            }
            ensureWindow()?.show(mode)
            return
        }
        idleTimerScheduled = false
        mainHandler.removeCallbacks(autoHideIdle)
        if (!windowShown) return
        view?.show(LockIslandView.Mode.HIDDEN)
    }

    private fun unlock() {
        if (cleanedUp || !enabled || unlocking || holdingUnlocked || !ownsWindow) return
        val pm = power
        if (pm == null || !pm.isInteractive || !portrait()) {
            hideNow()
            return
        }
        mainHandler.removeCallbacks(autoHideUnlocked)
        mainHandler.removeCallbacks(autoHideIdle)
        idleTimerScheduled = false
        if (unlockAutoHidden || idleAutoHidden) {
            hideNow()
            return
        }
        val islandView = ensureWindow() ?: return
        val alreadyUnlocked = islandView.mode == LockIslandView.Mode.UNLOCKED
        val alreadyShownLongEnough = alreadyUnlocked &&
            unlockedSinceMs > 0L &&
            (SystemClock.uptimeMillis() - unlockedSinceMs) >= 550L
        unlocking = true
        module.log(
            Log.INFO,
            TAG,
            "unlock animation started (alreadyUnlocked=$alreadyUnlocked shownLong=$alreadyShownLongEnough)",
        )
        islandView.applyConfig(currentConfig)
        mainHandler.removeCallbacks(finishUnlock)
        mainHandler.removeCallbacks(hardHide)
        mainHandler.removeCallbacks(hideAfterUnlockHold)
        if (alreadyShownLongEnough) {
            // User already saw the unlocked badge on lockscreen before swiping up;
            // collapse immediately so it never overlaps the homescreen's Atomic Island.
            finishUnlock.run()
            return
        }
        islandView.show(LockIslandView.Mode.UNLOCKED)
        val isExpanded = currentConfig.style == LockIslandView.Style.EXPANDED
        val finishDelay = when {
            isExpanded && alreadyUnlocked -> 320L
            isExpanded -> 680L
            alreadyUnlocked -> 260L
            else -> 560L
        }
        mainHandler.postDelayed(finishUnlock, finishDelay)
        if (unlockHoldMs <= 0L) {
            mainHandler.postDelayed(hardHide, finishDelay + 800L)
        }
    }

    private fun hideNow() {
        mainHandler.removeCallbacks(screenOnRefresh)
        mainHandler.removeCallbacks(finishUnlock)
        mainHandler.removeCallbacks(hideAfterUnlockHold)
        mainHandler.removeCallbacks(hardHide)
        mainHandler.removeCallbacks(faceFailUpdate)
        mainHandler.removeCallbacks(autoHideUnlocked)
        mainHandler.removeCallbacks(autoHideIdle)
        if (unlocking || windowShown || (view != null && view?.mode != LockIslandView.Mode.HIDDEN)) {
            module.log(Log.INFO, TAG, "hideNow (unlocking=$unlocking windowShown=$windowShown)")
        }
        unlocking = false
        holdingUnlocked = false
        unlockedSinceMs = 0L
        unlockAutoHidden = false
        idleAutoHidden = false
        idleTimerScheduled = false
        view?.reset()
        setWindowShown(false)
    }

    private fun isKeyguardLocked(context: Context?): Boolean? = runCatching {
        (context ?: app)?.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked
    }.getOrNull()

    private fun portrait(): Boolean = runCatching {
        val manager = app?.getSystemService(DisplayManager::class.java)
        val display = manager?.getDisplay(Display.DEFAULT_DISPLAY)
        display == null || display.rotation == Surface.ROTATION_0
    }.getOrDefault(true)

    private fun ensureWindow(): LockIslandView? {
        if (!ownsWindow) return null
        view?.let {
            setWindowShown(true)
            return it
        }
        val ctx = app ?: return null
        return runCatching {
            val wm = ctx.getSystemService(WindowManager::class.java)
                ?: return@runCatching null
            val metrics = wm.currentWindowMetrics
            val bounds = metrics.bounds
            val density = runCatching {
                val raw = DisplayMetrics::class.java
                    .getField("DENSITY_DEVICE_STABLE")
                    .getInt(null)
                raw / 160f
            }.getOrNull() ?: ctx.resources.displayMetrics.density
            val cutoutTop = metrics.windowInsets.displayCutout
                ?.boundingRectTop
                ?.takeIf { !it.isEmpty }
            val anchor = if (cutoutTop != null) {
                LockIslandView.Anchor(
                    cutoutTop.exactCenterX(),
                    cutoutTop.bottom - (cutoutTop.width() / 2f),
                    20f * density,
                    density,
                )
            } else {
                LockIslandView.Anchor(
                    bounds.width() / 2f,
                    22f * density,
                    20f * density,
                    density,
                )
            }
            val islandView = LockIslandView(ctx, anchor, currentConfig)
            islandView.onHidden = {
                unlocking = false
                holdingUnlocked = false
                setWindowShown(false)
                mainHandler.removeCallbacks(hardHide)
            }
            @Suppress("DEPRECATION")
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                (anchor.cy + (130f * density)).toInt(),
                TYPE_NAVIGATION_BAR_PANEL,
                16777496,
                PixelFormat.TRANSLUCENT,
            )
            params.gravity = Gravity.TOP or Gravity.START
            params.layoutInDisplayCutoutMode = LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            if (Build.VERSION.SDK_INT >= 30) {
                params.fitInsetsTypes = 0
            }
            params.windowAnimations = 0
            runCatching {
                val titleField = WindowManager.LayoutParams::class.java.getField("title")
                titleField.set(params, "OriginHooksLockIsland")
            }
            runCatching {
                val field = WindowManager.LayoutParams::class.java.getDeclaredField("privateFlags")
                field.isAccessible = true
                field.setInt(params, field.getInt(params) or 0x50)
            }
            placeOffset(params, currentOffsetY)
            islandView.visibility = View.GONE
            wm.addView(islandView, params)
            view = islandView
            windowParams = params
            setWindowShown(true)
            islandView
        }.onFailure {
            module.log(Log.WARN, TAG, "WINDOW_ERROR ${it.message}")
        }.getOrNull()
    }

    private fun readIslandOffset(context: Context): Int = runCatching {
        Settings.Global.getInt(context.contentResolver, SETTING_OFFSET, 0)
            .coerceIn(MIN_OFFSET, MAX_OFFSET)
    }.getOrDefault(0)

    private fun placeOffset(params: WindowManager.LayoutParams, px: Int): Boolean {
        var flags = params.flags
        flags = if (px < 0) flags or FLAG_LAYOUT_NO_LIMITS else flags and FLAG_LAYOUT_NO_LIMITS.inv()
        if (params.y == px && params.flags == flags) return false
        params.y = px
        params.flags = flags
        return true
    }

    private fun setWindowShown(shown: Boolean) {
        if (windowShown == shown) return
        windowShown = shown
        view?.visibility = if (shown) View.VISIBLE else View.GONE
    }

    private fun postMain(action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post(action)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/LockIsland"
        private const val ACTION_FACE_STATE = "com.originhooks.action.LOCK_ISLAND_FACE_STATE"
        private const val EXTRA_FACE_STATE = "face_state"
        private const val FACE_STATE_PERMISSION = "android.permission.STATUS_BAR_SERVICE"
        private const val STATE_CONTROLLER =
            "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl"
        private const val FACE_VIEW =
            "com.vivo.systemuiplugin.keyguard.theme.view.VivoFaceUnlockView"
        private const val NATIVE_ISLAND_CONTROLLER =
            "com.vivo.island.controller.IslandWindowControllerImpl"
        private const val NATIVE_ISLAND_STATE =
            "com.vivo.island.controller.IslandWindowState"
        private const val TYPE_NAVIGATION_BAR_PANEL = 2024
        private const val LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS = 3
        private const val FLAG_LAYOUT_NO_LIMITS = 512
        private const val SETTING_OFFSET = "zeroxware_island_offset"
        private const val MIN_OFFSET = -120
        private const val MAX_OFFSET = 300
        private const val FACE_IDLE = 1
        private const val FACE_FAILED = 2
        private const val FACE_UNLOCKED = 3
        private const val FACE_SCANNING = 4
        private const val FACE_FAIL_ANIM = 5
        private const val FAIL_HOLD_MS = 650L
        private const val DEFAULT_UNLOCKED_HOLD_MS = 3000L
        private const val DEFAULT_IDLE_HIDE_MS = 3000L
        private const val DEFAULT_UNLOCK_HOLD_MS = 0L
        private const val HARD_HIDE_FALLBACK_MS = 950L
        private const val START_RETRY_MS = 500L
        private const val MAX_START_RETRIES = 20
    }
}
