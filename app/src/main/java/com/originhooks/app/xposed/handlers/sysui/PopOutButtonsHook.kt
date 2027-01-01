package com.originhooks.app.xposed.handlers.sysui

import android.app.Application
import android.app.Instrumentation
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.os.UserHandle
import android.util.Log
import android.view.Choreographer
import android.view.KeyEvent
import android.view.Surface
import android.view.View
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * iOS-style Screen Edge Indent ("Pop Out Buttons") when pressing Volume Up, Volume Down,
 * or Power hardware buttons.
 *
 * - **system_server role** (`installSystemServer`): intercepts hardware key down/up in
 *   `InputManagerService` / `InputManagerCallback` / `PhoneWindowManager` and sends a
 *   protected broadcast (`android.permission.INJECT_EVENTS`) to `com.android.systemui`.
 * - **SystemUI role** (`installSystemUi`): displays a spring-physics `BulgeView` edge
 *   indent overlay (`TYPE_SECURE_SYSTEM_OVERLAY = 2015`) that automatically rotates with
 *   screen orientation and supports live preview/calibration from OriginHooks settings.
 *
 * Ported from OriginCeiler (@unvoid) to libxposed API 102 + RemotePreferences with
 * strict HandlerThread / BroadcastReceiver / WindowManager / Choreographer Hot Reload cleanup.
 */
class PopOutButtonsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_POP_OUT_BUTTONS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var depthDp: Float = HookPreferences.POP_OUT_DEPTH_DEFAULT.toFloat()
    @Volatile private var volUpY: Float = HookPreferences.POP_OUT_VOL_UP_DEFAULT.toFloat()
    @Volatile private var volDownY: Float = HookPreferences.POP_OUT_VOL_DOWN_DEFAULT.toFloat()
    @Volatile private var powerY: Float = HookPreferences.POP_OUT_POWER_DEFAULT.toFloat()
    @Volatile private var leftSide: Boolean = false
    @Volatile private var editOverlay: Boolean = false

    @Volatile private var isSystemServerRole: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    // System server state
    private var keyThread: HandlerThread? = null
    private var keyHandler: Handler? = null
    private val lastDown = BooleanArray(3)

    // SystemUI state
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var sysUiContext: Context? = null
    @Volatile private var keyReceiver: BroadcastReceiver? = null
    @Volatile private var windowManager: WindowManager? = null
    @Volatile private var bulgeView: BulgeView? = null
    private var attachRetryAttempts = 0
    private val attachRetry: Runnable = Runnable {
        if (cleanedUp || isSystemServerRole || keyReceiver != null) {
            attachRetryAttempts = 0
            return@Runnable
        }
        val app = currentApplication()
        if (app != null && isPrimarySystemUiProcess(app)) {
            attachSystemUi(app)
            if (keyReceiver != null) {
                attachRetryAttempts = 0
                return@Runnable
            }
        }
        attachRetryAttempts++
        if (attachRetryAttempts < MAX_ATTACH_RETRIES) {
            mainHandler.postDelayed(attachRetry, ATTACH_RETRY_MS)
        } else {
            module.log(Log.WARN, TAG, "ATTACH_RETRY_EXHAUSTED attempts=$attachRetryAttempts")
            attachRetryAttempts = 0
        }
    }
    private val editTimeoutRunnable = Runnable {
        editOverlay = false
        bulgeView?.setEditing(false)
    }

    fun installSystemServer(classLoader: ClassLoader) {
        isSystemServerRole = true
        refreshPrefs()

        val ht = HandlerThread("OriginHooksPopOutKeys").apply { start() }
        keyThread = ht
        val handler = Handler(ht.looper)
        keyHandler = handler

        val targets = listOf(
            "com.android.server.input.InputManagerService",
            "com.android.server.input.InputManagerCallback",
            "com.android.server.wm.InputManagerCallback",
            "com.android.server.policy.PhoneWindowManager",
        )
        val seenClasses = HashSet<Class<*>>()
        val hookedMethods = HashSet<java.lang.reflect.Method>()
        var hookCount = 0
        // Prefer interceptKeyBeforeQueueing only. Hooking dispatch as well on the same build
        // delivers every key twice and can race ACTION_UP/ACTION_DOWN ordering on rapid taps;
        // interceptKeyBeforeDispatching is used only as a fallback when no queueing method exists.
        for (methodName in KEY_INTERCEPT_METHODS) {
            if (hookCount > 0) break
            seenClasses.clear()
            for (clsName in targets) {
                val cls = runCatching { Class.forName(clsName, false, classLoader) }.getOrNull() ?: continue
                val candidates = ArrayList<Class<*>>().apply {
                    add(cls)
                    addAll(runCatching { cls.declaredClasses.toList() }.getOrDefault(emptyList()))
                }
                for (candidate in candidates) {
                    if (!seenClasses.add(candidate)) continue
                    for (m in candidate.declaredMethods) {
                        if (m.name != methodName || Modifier.isAbstract(m.modifiers)) continue
                        if (!hookedMethods.add(m)) continue
                        val keyArgIdx = m.parameterTypes.indexOfFirst { it == KeyEvent::class.java }
                        if (keyArgIdx < 0) continue
                        runCatching {
                            m.isAccessible = true
                            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                                if (!cleanedUp && enabled) {
                                    val event = chain.args.getOrNull(keyArgIdx) as? KeyEvent
                                    if (event != null) {
                                        val idx = when (event.keyCode) {
                                            KeyEvent.KEYCODE_VOLUME_UP -> KEY_VOL_UP
                                            KeyEvent.KEYCODE_VOLUME_DOWN -> KEY_VOL_DOWN
                                            KeyEvent.KEYCODE_POWER -> KEY_POWER
                                            else -> -1
                                        }
                                        if (idx >= 0) {
                                            val down = when (event.action) {
                                                KeyEvent.ACTION_DOWN -> true
                                                KeyEvent.ACTION_UP -> false
                                                else -> null
                                            }
                                            if (down != null && (!down || event.repeatCount == 0)) {
                                                handler.post { dispatchKeyBroadcast(idx, down) }
                                            }
                                        }
                                    }
                                }
                                chain.proceed()
                            }
                            hookCount++
                        }.onFailure {
                            module.log(Log.WARN, TAG, "KEY_HOOK_ERROR ${candidate.name}#${m.name}: ${it.message}")
                        }
                    }
                }
            }
        }
        module.log(Log.INFO, TAG, "Installed system_server PopOut hooks ($hookCount hooks, enabled=$enabled)")
    }

    fun installSystemUi() {
        isSystemServerRole = false
        refreshPrefs()

        val app = currentApplication()
        if (app != null && isPrimarySystemUiProcess(app)) {
            mainHandler.post { if (!cleanedUp) attachSystemUi(app) }
        }
        scheduleAttachRetry()

        runCatching {
            val m = Instrumentation::class.java.getDeclaredMethod("callApplicationOnCreate", Application::class.java)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (!cleanedUp) {
                    val created = chain.args.firstOrNull() as? Application
                    if (created != null && isPrimarySystemUiProcess(created)) {
                        mainHandler.post {
                            if (!cleanedUp) {
                                attachSystemUi(created)
                                if (keyReceiver == null) scheduleAttachRetry()
                            }
                        }
                    }
                }
                res
            }
        }
        module.log(Log.INFO, TAG, "Installed SystemUI PopOut overlay hook (enabled=$enabled)")
    }

    private fun isPrimarySystemUiProcess(app: Application): Boolean {
        if (app.packageName != FeatureRegistry.PKG_SYSTEMUI) return false
        val proc = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) Application.getProcessName() else app.packageName
        }.getOrNull() ?: app.packageName
        return proc == FeatureRegistry.PKG_SYSTEMUI
    }

    private fun scheduleAttachRetry() {
        if (cleanedUp || isSystemServerRole || keyReceiver != null) return
        mainHandler.removeCallbacks(attachRetry)
        attachRetryAttempts = 0
        mainHandler.postDelayed(attachRetry, ATTACH_RETRY_MS)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key.startsWith("pop_out_")
        ) {
            refreshPrefs()
            if (isSystemServerRole) {
                if (!enabled) {
                    keyHandler?.post { lastDown.fill(false) }
                }
            } else {
                mainHandler.post {
                    if (!cleanedUp) {
                        applySystemUiConfigUpdate(key)
                        if (enabled && keyReceiver == null) scheduleAttachRetry()
                    }
                }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        if (isSystemServerRole) {
            enabled = false
            keyHandler?.removeCallbacksAndMessages(null)
            keyThread?.quitSafely()
            keyThread = null
            keyHandler = null
            lastDown.fill(false)
        } else {
            enabled = false
            editOverlay = false
            attachRetryAttempts = 0
            mainHandler.removeCallbacksAndMessages(null)
            val ctx = sysUiContext
            val recv = keyReceiver
            if (ctx != null && recv != null) {
                runCatching { ctx.unregisterReceiver(recv) }
            }
            keyReceiver = null
            val v = bulgeView
            val wm = windowManager
            bulgeView = null
            windowManager = null
            sysUiContext = null
            if (v != null) {
                val detach = {
                    v.reset()
                    runCatching { wm?.removeViewImmediate(v) }
                    Unit
                }
                if (Looper.myLooper() == Looper.getMainLooper()) {
                    detach()
                } else {
                    mainHandler.post(detach)
                }
            }
        }
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        depthDp = (prefs?.getInt(HookPreferences.KEY_POP_OUT_DEPTH, HookPreferences.POP_OUT_DEPTH_DEFAULT)
            ?: HookPreferences.POP_OUT_DEPTH_DEFAULT)
            .coerceIn(HookPreferences.POP_OUT_DEPTH_MIN, HookPreferences.POP_OUT_DEPTH_MAX).toFloat()
        volUpY = (prefs?.getInt(HookPreferences.KEY_POP_OUT_VOL_UP_Y, HookPreferences.POP_OUT_VOL_UP_DEFAULT)
            ?: HookPreferences.POP_OUT_VOL_UP_DEFAULT).coerceIn(5, 95).toFloat()
        volDownY = (prefs?.getInt(HookPreferences.KEY_POP_OUT_VOL_DOWN_Y, HookPreferences.POP_OUT_VOL_DOWN_DEFAULT)
            ?: HookPreferences.POP_OUT_VOL_DOWN_DEFAULT).coerceIn(5, 95).toFloat()
        powerY = (prefs?.getInt(HookPreferences.KEY_POP_OUT_POWER_Y, HookPreferences.POP_OUT_POWER_DEFAULT)
            ?: HookPreferences.POP_OUT_POWER_DEFAULT).coerceIn(5, 95).toFloat()
        leftSide = prefs?.getBoolean(HookPreferences.KEY_POP_OUT_LEFT_SIDE, false) == true
        editOverlay = prefs?.getBoolean(HookPreferences.KEY_POP_OUT_EDIT_PREVIEW, false) == true
    }

    private fun dispatchKeyBroadcast(keyIdx: Int, down: Boolean) {
        if (lastDown[keyIdx] == down) return
        lastDown[keyIdx] = down
        if (!enabled) return
        val ctx = systemContext() ?: return
        runCatching {
            val intent = Intent(ACTION_KEY)
                .setPackage(FeatureRegistry.PKG_SYSTEMUI)
                .addFlags(Intent.FLAG_RECEIVER_REGISTERED_ONLY or Intent.FLAG_RECEIVER_FOREGROUND)
                .putExtra(EXTRA_KEY, keyIdx)
                .putExtra(EXTRA_DOWN, down)
            val userAll = UserHandle::class.java.getField("ALL").get(null) as UserHandle
            val sendAsUser = Context::class.java.getMethod(
                "sendBroadcastAsUser",
                Intent::class.java,
                UserHandle::class.java,
                String::class.java,
            )
            sendAsUser.invoke(ctx, intent, userAll, SENDER_PERMISSION)
        }
    }

    private fun attachSystemUi(context: Context) {
        if (cleanedUp || keyReceiver != null) return
        val ctx = context.applicationContext ?: context
        val wm = ctx.getSystemService(WindowManager::class.java) ?: return
        val recv = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                if (cleanedUp || !enabled) return
                val key = intent.getIntExtra(EXTRA_KEY, -1)
                if (key in 0..2) {
                    ensureBulgeView()?.onKey(key, intent.getBooleanExtra(EXTRA_DOWN, false))
                }
            }
        }
        val registered = runCatching {
            val filter = IntentFilter(ACTION_KEY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ctx.registerReceiver(recv, filter, SENDER_PERMISSION, mainHandler, Context.RECEIVER_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                ctx.registerReceiver(recv, filter, SENDER_PERMISSION, mainHandler)
            }
            true
        }.onFailure {
            module.log(Log.WARN, TAG, "RECEIVER_ERROR ${it.message}")
        }.getOrDefault(false)
        if (!registered) {
            scheduleAttachRetry()
            return
        }
        sysUiContext = ctx
        windowManager = wm
        keyReceiver = recv
        attachRetryAttempts = 0
        module.log(Log.INFO, TAG, "Attached PopOut overlay receiver in SystemUI")
    }

    private fun applySystemUiConfigUpdate(changedKey: String?) {
        if (!enabled) {
            mainHandler.removeCallbacks(editTimeoutRunnable)
            bulgeView?.reset()
            return
        }
        val view = ensureBulgeView()
        if (view == null) {
            if (keyReceiver == null) scheduleAttachRetry()
            return
        }
        view.applyConfig(depthDp, volUpY, volDownY, powerY, leftSide)

        if (editOverlay != view.isEditing) {
            view.setEditing(editOverlay)
        }
        mainHandler.removeCallbacks(editTimeoutRunnable)
        if (editOverlay) {
            mainHandler.postDelayed(editTimeoutRunnable, EDIT_TIMEOUT_MS)
            return
        }

        when (changedKey) {
            HookPreferences.KEY_POP_OUT_VOL_UP_Y -> view.preview(KEY_VOL_UP)
            HookPreferences.KEY_POP_OUT_VOL_DOWN_Y -> view.preview(KEY_VOL_DOWN)
            HookPreferences.KEY_POP_OUT_POWER_Y -> view.preview(KEY_POWER)
            HookPreferences.KEY_POP_OUT_DEPTH,
            HookPreferences.KEY_POP_OUT_LEFT_SIDE -> {
                view.preview(KEY_VOL_UP)
                view.preview(KEY_VOL_DOWN)
                view.preview(KEY_POWER)
            }
        }
    }

    private fun ensureBulgeView(): BulgeView? {
        bulgeView?.let { return it }
        val ctx = sysUiContext ?: return null
        val wm = windowManager ?: return null
        val view = BulgeView(ctx).apply {
            visibility = View.GONE
            applyConfig(depthDp, volUpY, volDownY, powerY, leftSide)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            TYPE_SECURE_SYSTEM_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT,
        ).apply {
            title = "OriginHooksPopOutButtons"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alpha = 1f
            }
        }
        return runCatching {
            wm.addView(view, lp)
            bulgeView = view
            view
        }.getOrNull()
    }

    private fun systemContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val thread = at.getMethod("currentActivityThread").invoke(null)
        at.getMethod("getSystemContext").invoke(thread) as? Context
    }.getOrNull()

    private fun currentApplication(): Application? = runCatching {
        Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Application
    }.getOrNull()

    private class KeySpring {
        var value = 0f
        var velocity = 0f
        var target = 0f
        var pressedAt = 0L
        var releasePending = false

        val isResting: Boolean
            get() = abs(value - target) < 0.01f && abs(velocity) < 0.2f
    }

    private class BulgeView(context: Context) : View(context) {
        private val density = resources.displayMetrics.density
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }
        private val path = Path()
        private val springs = Array(3) { KeySpring() }
        private val centers = floatArrayOf(0.27f, 0.35f, 0.45f)

        private var depthDp = 9f
        private var leftSide = false
        private var lastFrameNanos = 0L
        private var running = false
        var isEditing = false
            private set

        private val frameCallback = Choreographer.FrameCallback { now -> onFrame(now) }
        private val previewReleaseRunnables = Array(3) { idx ->
            Runnable { onKey(idx, false) }
        }

        init {
            setLayerType(LAYER_TYPE_HARDWARE, null)
        }

        fun applyConfig(depth: Float, volUpPct: Float, volDownPct: Float, powerPct: Float, left: Boolean) {
            depthDp = depth.coerceIn(2f, 30f)
            centers[KEY_VOL_UP] = (volUpPct / 100f).coerceIn(0f, 1f)
            centers[KEY_VOL_DOWN] = (volDownPct / 100f).coerceIn(0f, 1f)
            centers[KEY_POWER] = (powerPct / 100f).coerceIn(0f, 1f)
            leftSide = left
            invalidate()
        }

        fun setEditing(on: Boolean) {
            isEditing = on
            for (s in springs) {
                s.releasePending = false
                s.target = if (on) 1f else 0f
                if (on) s.velocity += 4f
            }
            kick()
        }

        fun onKey(key: Int, down: Boolean) {
            if (isEditing) return
            val s = springs[key]
            val now = SystemClock.uptimeMillis()
            if (down) {
                s.target = 1f
                s.pressedAt = now
                s.releasePending = false
                s.velocity += 4f
            } else if (now - s.pressedAt < MIN_PRESS_MS) {
                s.releasePending = true
            } else {
                s.target = 0f
            }
            kick()
        }

        fun preview(key: Int) {
            if (isEditing) return
            removeCallbacks(previewReleaseRunnables[key])
            onKey(key, true)
            postDelayed(previewReleaseRunnables[key], 260L)
        }

        fun reset() {
            isEditing = false
            for (r in previewReleaseRunnables) {
                removeCallbacks(r)
            }
            for (s in springs) {
                s.value = 0f
                s.velocity = 0f
                s.target = 0f
                s.releasePending = false
            }
            running = false
            Choreographer.getInstance().removeFrameCallback(frameCallback)
            visibility = GONE
        }

        private fun kick() {
            if (visibility != VISIBLE) visibility = VISIBLE
            if (running) return
            running = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }

        private fun onFrame(nowNanos: Long) {
            val dt = if (lastFrameNanos == 0L) {
                1f / 120f
            } else {
                ((nowNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0.001f, 0.034f)
            }
            lastFrameNanos = nowNanos
            val nowMs = SystemClock.uptimeMillis()

            var allResting = true
            for (s in springs) {
                if (s.releasePending && nowMs - s.pressedAt >= MIN_PRESS_MS) {
                    s.releasePending = false
                    s.target = 0f
                }
                val pressing = s.target > 0f
                val stiffness = if (pressing) 900f else 520f
                val damping = (if (pressing) 0.62f else 0.38f) * 2f * sqrt(stiffness)
                val subDt = dt / 4f
                repeat(4) {
                    val accel = (-stiffness * (s.value - s.target)) - (s.velocity * damping)
                    s.velocity += accel * subDt
                    s.value += s.velocity * subDt
                }
                if (s.isResting) {
                    s.value = s.target
                    s.velocity = 0f
                } else {
                    allResting = false
                }
            }
            invalidate()
            if (allResting) {
                running = false
                if (!isEditing && springs.all { it.value <= 0.01f }) {
                    visibility = GONE
                }
            } else {
                Choreographer.getInstance().postFrameCallback(frameCallback)
            }
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val rotation = display?.rotation ?: Surface.ROTATION_0
            val edgeLen = if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) w else h
            val maxDepth = depthDp * density

            for (i in 0 until 3) {
                val v = springs[i].value
                if (v <= 0.01f) continue
                val halfLen = (min(v, 1.2f) * 0.15f + 0.85f) * (if (i == KEY_POWER) 24f else 20f) * density
                val softness = (v.coerceIn(0f, 1f) * 4f + 6f) * density
                buildBulge(centers[i] * edgeLen, halfLen, maxDepth * v, softness, edgeLen)
                canvas.save()
                mapToRotation(canvas, rotation, w, h)
                canvas.drawPath(path, paint)
                canvas.restore()
            }
        }

        private fun buildBulge(center: Float, halfLen: Float, depth: Float, softness: Float, length: Float) {
            path.rewind()
            val y1 = center - halfLen
            val y2 = center + halfLen
            val margin = 3.2f * softness
            val startY = max(y1 - margin, 0f)
            val endY = min(y2 + margin, length)
            path.moveTo(-1f, startY)
            for (i in 0..48) {
                val y = startY + (endY - startY) * i / 48f
                val step = max((tanh(((y - y1) / softness).toDouble()) - tanh(((y - y2) / softness).toDouble())).toFloat() * 0.5f, 0f)
                val t = (y - center) / (halfLen + softness)
                val crown = max(1f - t * t * 0.12f, 0f)
                path.lineTo(step * depth * crown, y)
            }
            path.lineTo(-1f, endY)
            path.close()
        }

        private fun mapToRotation(canvas: Canvas, rotation: Int, w: Float, h: Float) {
            when (rotation) {
                Surface.ROTATION_90 -> {
                    canvas.translate(0f, h)
                    canvas.rotate(-90f)
                }
                Surface.ROTATION_180 -> {
                    canvas.translate(w, h)
                    canvas.rotate(180f)
                }
                Surface.ROTATION_270 -> {
                    canvas.translate(w, 0f)
                    canvas.rotate(90f)
                }
            }
            val effW = if (rotation == Surface.ROTATION_90 || rotation == Surface.ROTATION_270) h else w
            if (!leftSide) {
                canvas.translate(effW, 0f)
                canvas.scale(-1f, 1f)
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/PopOutButtons"
        private const val ACTION_KEY = "com.originhooks.action.POP_OUT_KEY"
        private const val EXTRA_KEY = "key"
        private const val EXTRA_DOWN = "down"
        private const val SENDER_PERMISSION = "android.permission.INJECT_EVENTS"
        private const val TYPE_SECURE_SYSTEM_OVERLAY = 2015
        private const val KEY_VOL_UP = 0
        private const val KEY_VOL_DOWN = 1
        private const val KEY_POWER = 2
        private const val MIN_PRESS_MS = 110L
        private const val EDIT_TIMEOUT_MS = 300_000L
        private const val ATTACH_RETRY_MS = 500L
        private const val MAX_ATTACH_RETRIES = 20
        private val KEY_INTERCEPT_METHODS = listOf(
            "interceptKeyBeforeQueueing",
            "interceptKeyBeforeDispatching",
        )
    }
}
