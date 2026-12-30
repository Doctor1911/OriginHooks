package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.telephony.TelephonyManager
import android.util.Log
import android.view.KeyEvent
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Extinguish — True Screen-Off Background Run inside `system_server` (Dual OriginOS 5/6/7).
 *
 * Cuts display panel power (`SurfaceControl.setDisplayPowerMode(token, 0)`) or OLED backlight
 * (`SurfaceControl.setDisplayBrightness(token, -1f)`) directly in `system_server` without requiring
 * Shizuku, Accessibility, or root shell commands.
 *
 * Safety guarantees:
 *  - Power key (`KEYCODE_POWER`) ALWAYS wakes the panel immediately and is consumed so the device
 *    never locks into a stuck black screen.
 *  - Volume Up/Down optionally wakes the panel immediately.
 *  - Incoming phone call (`RINGING`), shutdown, feature disable, or LSPosed Hot Reload ALWAYS
 *    restores the display immediately.
 *  - Holds a `PARTIAL_WAKE_LOCK` + periodic `PowerManager.userActivity` keep-alive so games,
 *    auto-farm scripts, and media continue running at full speed while the OLED panel is off.
 */
class ExtinguishSystemHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var enabled: Boolean = false
    @Volatile private var mode: String = HookPreferences.EXTINGUISH_MODE_POWER_OFF
    @Volatile private var wakeOnVolume: Boolean = true
    @Volatile private var timerMinutes: Int = 0
    @Volatile private var lastActionToken: String = ""

    @Volatile private var extinguished: Boolean = false
    @Volatile private var activeMode: String = HookPreferences.EXTINGUISH_MODE_POWER_OFF
    @Volatile private var timerEndMs: Long = 0L
    @Volatile private var systemContext: Context? = null
    @Volatile private var systemClassLoader: ClassLoader? = null

    private val selfModifying = ThreadLocal<Boolean>()
    private val receiverRegistered = AtomicBoolean(false)

    // Saved brightness values captured while active so wake restores OLED backlight losslessly
    @Volatile private var savedSingleBrightness: Float = Float.NaN
    @Volatile private var hasSavedSingleBrightness: Boolean = false
    @Volatile private var savedQuadBrightness: FloatArray? = null
    @Volatile private var savedDisplayFloatBrightness: Float = Float.NaN
    @Volatile private var primaryBacklightAdapter: Any? = null
    @Volatile private var setBacklightMethod: Method? = null
    @Volatile private var savedBacklightAdapterArgs: FloatArray? = null

    // Suppress matching ACTION_UP of the wake key so releasing Power/Volume never sleeps or changes vol
    @Volatile private var lastWakeSuppressKeyCode: Int = -1
    @Volatile private var lastWakeSuppressUntilMs: Long = 0L

    private var displayPowerModeMethod: Method? = null
    private var displayBrightness1Method: Method? = null
    private var displayBrightness4Method: Method? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var userActivityMethod: Method? = null

    private val keepAwakeRunnable = object : Runnable {
        override fun run() {
            if (!extinguished) return
            pokeUserActivity()
            mainHandler.postDelayed(this, KEEP_AWAKE_INTERVAL_MS)
        }
    }

    private val autoWakeRunnable = Runnable {
        if (extinguished) {
            module.log(Log.INFO, TAG, "Auto-wake timer expired -> waking display")
            wakeDisplay("timer")
        }
    }

    private val pendingExtinguishRunnable = Runnable {
        if (enabled && !extinguished) {
            extinguishDisplay("delayed")
        }
    }

    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                ACTION_CONTROL -> {
                    val cmd = intent.getStringExtra(EXTRA_CMD) ?: "toggle"
                    val delayMs = intent.getLongExtra(EXTRA_DELAY_MS, 0L).coerceIn(0L, 5000L)
                    val overrideMode = intent.getStringExtra(EXTRA_MODE)
                    if (overrideMode == HookPreferences.EXTINGUISH_MODE_POWER_OFF ||
                        overrideMode == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1
                    ) {
                        mode = overrideMode
                    }
                    if (intent.hasExtra(EXTRA_WAKE_VOLUME)) {
                        wakeOnVolume = intent.getBooleanExtra(EXTRA_WAKE_VOLUME, wakeOnVolume)
                    }
                    val overrideTimer = intent.getIntExtra(EXTRA_TIMER_MIN, -1)
                    if (overrideTimer >= 0) {
                        timerMinutes = overrideTimer.coerceIn(0, 240)
                    }
                    if (cmd != "config") {
                        handleControlCommand(cmd, delayMs)
                    }
                }
                Intent.ACTION_SCREEN_OFF -> {
                    // System legitimately entered sleep — clear our flag so next wake is normal
                    if (extinguished) {
                        wakeDisplay("screen_off_event")
                    }
                }
                Intent.ACTION_SHUTDOWN -> {
                    if (extinguished) wakeDisplay("shutdown")
                }
                TelephonyManager.ACTION_PHONE_STATE_CHANGED -> {
                    val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE)
                    if (extinguished && state == TelephonyManager.EXTRA_STATE_RINGING) {
                        wakeDisplay("incoming_call")
                    }
                }
            }
        }
    }

    fun install(cl: ClassLoader) {
        systemClassLoader = cl
        reloadConfig(consumeAction = false)
        resolveSurfaceControlMethods(cl)
        hookSurfaceControlGuards(cl)
        hookBacklightAdapter(cl)
        hookPhoneWindowManager(cl)
        hookSystemContext(cl)
        module.log(Log.INFO, TAG, "Installed Extinguish system_server hooks (enabled=$enabled mode=$mode)")
    }

    fun cleanupForHotReload() {
        mainHandler.removeCallbacksAndMessages(null)
        if (extinguished) {
            wakeDisplay("hot_reload")
        }
        releaseWakeLock()
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { systemContext?.unregisterReceiver(controlReceiver) }
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        primaryBacklightAdapter?.let { out["extinguish_ba"] = it }
        savedBacklightAdapterArgs?.let { out["extinguish_ba_args"] = it.copyOf() }
        savedQuadBrightness?.let { out["extinguish_quad"] = it.copyOf() }
        if (hasSavedSingleBrightness && !savedSingleBrightness.isNaN()) {
            out["extinguish_single"] = savedSingleBrightness
        }
    }

    fun restoreState(saved: Map<*, *>) {
        saved["extinguish_ba"]?.let { primaryBacklightAdapter = it }
        (saved["extinguish_ba_args"] as? FloatArray)?.let { savedBacklightAdapterArgs = it.copyOf() }
        (saved["extinguish_quad"] as? FloatArray)?.let { savedQuadBrightness = it.copyOf() }
        (saved["extinguish_single"] as? Float)?.let { b ->
            if (!b.isNaN() && b >= 0f) {
                savedSingleBrightness = b
                hasSavedSingleBrightness = true
            }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_EXTINGUISH_MODE &&
            key != HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME &&
            key != HookPreferences.KEY_EXTINGUISH_TIMER_MIN &&
            key != HookPreferences.KEY_EXTINGUISH_ACTION_REQUEST
        ) {
            return
        }
        val wasEnabled = enabled
        reloadConfig(consumeAction = key == HookPreferences.KEY_EXTINGUISH_ACTION_REQUEST)
        if (!enabled && wasEnabled && extinguished) {
            wakeDisplay("feature_disabled")
        }
    }

    private fun reloadConfig(consumeAction: Boolean) {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        mode = runCatching {
            prefs.getString(HookPreferences.KEY_EXTINGUISH_MODE, HookPreferences.EXTINGUISH_MODE_POWER_OFF)
        }.getOrNull().takeIf {
            it == HookPreferences.EXTINGUISH_MODE_POWER_OFF ||
                it == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1
        } ?: HookPreferences.EXTINGUISH_MODE_POWER_OFF
        wakeOnVolume = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_WAKE_VOLUME, true)
        }.getOrDefault(true)
        timerMinutes = runCatching {
            prefs.getInt(HookPreferences.KEY_EXTINGUISH_TIMER_MIN, 0)
        }.getOrDefault(0).coerceIn(0, 240)

        val rawAction = runCatching {
            prefs.getString(HookPreferences.KEY_EXTINGUISH_ACTION_REQUEST, "")
        }.getOrNull().orEmpty()
        if (rawAction.isNotEmpty() && rawAction != lastActionToken) {
            lastActionToken = rawAction
            if (consumeAction && enabled) {
                val parts = rawAction.split(':')
                val cmd = parts.getOrNull(0).orEmpty()
                val delayMs = parts.getOrNull(1)?.toLongOrNull()?.coerceIn(0L, 5000L) ?: 0L
                mainHandler.post { handleControlCommand(cmd, delayMs) }
            }
        }
    }

    private fun handleControlCommand(cmd: String, delayMs: Long) {
        if (!enabled && cmd != "wake" && cmd != "on") return
        when (cmd) {
            "toggle" -> {
                if (extinguished) {
                    wakeDisplay("toggle")
                } else {
                    scheduleExtinguish(delayMs)
                }
            }
            "off", "extinguish" -> {
                if (!extinguished) scheduleExtinguish(delayMs)
            }
            "on", "wake" -> {
                mainHandler.removeCallbacks(pendingExtinguishRunnable)
                if (extinguished) wakeDisplay("explicit_wake")
            }
            "query" -> broadcastState()
        }
    }

    private fun scheduleExtinguish(delayMs: Long) {
        mainHandler.removeCallbacks(pendingExtinguishRunnable)
        if (delayMs <= 0L) {
            extinguishDisplay("direct")
        } else {
            mainHandler.postDelayed(pendingExtinguishRunnable, delayMs)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveSurfaceControlMethods(cl: ClassLoader) {
        runCatching {
            val scCls = Class.forName("android.view.SurfaceControl", false, cl)
            displayPowerModeMethod = runCatching {
                scCls.getDeclaredMethod(
                    "setDisplayPowerMode",
                    IBinder::class.java,
                    Int::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()
            displayBrightness1Method = runCatching {
                scCls.getDeclaredMethod(
                    "setDisplayBrightness",
                    IBinder::class.java,
                    Float::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()
            displayBrightness4Method = runCatching {
                scCls.getDeclaredMethod(
                    "setDisplayBrightness",
                    IBinder::class.java,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookSurfaceControlGuards(cl: ClassLoader) {
        // Keep panel off while Extinguish is active so auto-brightness / refresh updates don't flicker it on
        displayPowerModeMethod?.let { m ->
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (extinguished &&
                            activeMode == HookPreferences.EXTINGUISH_MODE_POWER_OFF &&
                            selfModifying.get() != true
                        ) {
                            val reqMode = (chain.getArg(1) as? Int) ?: 2
                            if (reqMode != 0) {
                                return@intercept null
                            }
                        }
                        chain.proceed()
                    }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Failed to hook setDisplayPowerMode guard: ${err.message}")
            }
        }

        displayBrightness1Method?.let { m ->
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val b = (chain.getArg(1) as? Float) ?: return@intercept chain.proceed()
                        if (selfModifying.get() != true) {
                            if (b >= 0f) {
                                savedSingleBrightness = b
                                hasSavedSingleBrightness = true
                            }
                            if (extinguished && activeMode == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1) {
                                return@intercept chain.proceed(arrayOf(chain.getArg(0), -1.0f))
                            }
                        }
                        chain.proceed()
                    }
            }
        }

        displayBrightness4Method?.let { m ->
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val f0 = (chain.getArg(1) as? Float) ?: return@intercept chain.proceed()
                        val f1 = (chain.getArg(2) as? Float) ?: return@intercept chain.proceed()
                        val f2 = (chain.getArg(3) as? Float) ?: return@intercept chain.proceed()
                        val f3 = (chain.getArg(4) as? Float) ?: return@intercept chain.proceed()
                        if (selfModifying.get() != true) {
                            if (f0 >= 0f || f2 >= 0f) {
                                savedQuadBrightness = floatArrayOf(f0, f1, f2, f3)
                            }
                            if (extinguished && activeMode == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1) {
                                return@intercept chain.proceed(arrayOf(chain.getArg(0), -1.0f, -1.0f, -1.0f, -1.0f))
                            }
                        }
                        chain.proceed()
                    }
            }
        }
    }

    private fun hookBacklightAdapter(cl: ClassLoader) {
        runCatching {
            val baCls = Class.forName(
                "com.android.server.display.LocalDisplayAdapter\$BacklightAdapter",
                false,
                cl,
            )
            val isFirstField = runCatching {
                baCls.getDeclaredField("mIsFirstDisplay").apply { isAccessible = true }
            }.getOrNull()
            val m = baCls.declaredMethods.firstOrNull {
                it.name == "setBacklight" &&
                    it.parameterCount == 4 &&
                    it.parameterTypes.all { p -> p == Float::class.javaPrimitiveType }
            } ?: return
            m.isAccessible = true
            setBacklightMethod = m
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val adapter = chain.thisObject
                    val isFirst = if (adapter != null && isFirstField != null) {
                        runCatching { isFirstField.getBoolean(adapter) }.getOrDefault(true)
                    } else {
                        true
                    }
                    if (isFirst && adapter != null) {
                        primaryBacklightAdapter = adapter
                        val f0 = (chain.getArg(0) as? Float) ?: Float.NaN
                        val f1 = (chain.getArg(1) as? Float) ?: Float.NaN
                        val f2 = (chain.getArg(2) as? Float) ?: Float.NaN
                        val f3 = (chain.getArg(3) as? Float) ?: Float.NaN
                        if (selfModifying.get() != true) {
                            if (f2 > 0f) {
                                savedBacklightAdapterArgs = floatArrayOf(f0, f1, f2, f3)
                            }
                            if (extinguished && activeMode == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1) {
                                return@intercept chain.proceed(arrayOf<Any?>(0.0f, -1.0f, 0.0f, -1.0f))
                            }
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked LocalDisplayAdapter.BacklightAdapter.setBacklight for OLED restore")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "BacklightAdapter hook skipped: ${err.message}")
        }
    }

    private fun hookPhoneWindowManager(cl: ClassLoader) {
        runCatching {
            val pwmCls = Class.forName("com.android.server.policy.PhoneWindowManager", false, cl)
            val m = pwmCls.declaredMethods.firstOrNull {
                it.name == "interceptKeyBeforeQueueing" &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == KeyEvent::class.java
            }
            if (m == null) {
                module.log(Log.WARN, TAG, "PhoneWindowManager.interceptKeyBeforeQueueing not found")
                return
            }
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val event = chain.getArg(0) as? KeyEvent
                    if (event != null) {
                        val code = event.keyCode
                        val now = SystemClock.uptimeMillis()
                        if (extinguished) {
                            val isPower = code == KeyEvent.KEYCODE_POWER
                            val isVolume = wakeOnVolume &&
                                (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN)
                            if (isPower || isVolume) {
                                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                                    lastWakeSuppressKeyCode = code
                                    lastWakeSuppressUntilMs = now + 650L
                                    mainHandler.post {
                                        wakeDisplay(if (isPower) "power_key" else "volume_key")
                                    }
                                }
                                // Consume key event so Power doesn't sleep/lock the device and Volume doesn't jump
                                return@intercept 0
                            }
                        } else if (code == lastWakeSuppressKeyCode && now <= lastWakeSuppressUntilMs) {
                            if (event.action == KeyEvent.ACTION_UP) {
                                lastWakeSuppressKeyCode = -1
                                lastWakeSuppressUntilMs = 0L
                            }
                            return@intercept 0
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked PhoneWindowManager.interceptKeyBeforeQueueing for Extinguish wake")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "PhoneWindowManager hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookSystemContext(cl: ClassLoader) {
        // Grab system Context via ActivityThread.currentActivityThread().getSystemContext() or AMS
        mainHandler.postDelayed({ ensureSystemContextAndReceiver() }, 2500L)
        runCatching {
            val amsCls = Class.forName("com.android.server.am.ActivityManagerService", false, cl)
            val sysReady = amsCls.declaredMethods.firstOrNull { it.name == "systemReady" }
            if (sysReady != null) {
                sysReady.isAccessible = true
                module.hook(sysReady)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        mainHandler.post { ensureSystemContextAndReceiver() }
                        res
                    }
            }
        }
    }

    @SuppressLint("PrivateApi", "UnspecifiedRegisterReceiverFlag")
    private fun ensureSystemContextAndReceiver(): Context? {
        systemContext?.let {
            registerControlReceiver(it)
            return it
        }
        val ctx = runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            val cur = atCls.getMethod("currentActivityThread").invoke(null)
            (atCls.getMethod("getSystemContext").invoke(cur) as? Context)
        }.getOrNull() ?: return null
        systemContext = ctx
        registerControlReceiver(ctx)
        return ctx
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerControlReceiver(ctx: Context) {
        if (!receiverRegistered.compareAndSet(false, true)) return
        val filter = IntentFilter().apply {
            addAction(ACTION_CONTROL)
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SHUTDOWN)
            addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(controlReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                ctx.registerReceiver(controlReceiver, filter)
            }
        }.onFailure {
            receiverRegistered.set(false)
        }
    }

    private fun resolvePrimaryDisplayToken(): IBinder? {
        val cl = systemClassLoader ?: ClassLoader.getSystemClassLoader()
        // 1. Android 14/15/16/17 standard: com.android.server.display.DisplayControl
        runCatching {
            val dcCls = Class.forName("com.android.server.display.DisplayControl", false, cl)
            val getIds = dcCls.getDeclaredMethod("getPhysicalDisplayIds").apply { isAccessible = true }
            val getToken = dcCls.getDeclaredMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
                .apply { isAccessible = true }
            val ids = getIds.invoke(null) as? LongArray
            if (ids != null && ids.isNotEmpty()) {
                val token = getToken.invoke(null, ids[0]) as? IBinder
                if (token != null) return token
            }
        }
        // 2. Fallback: SurfaceControl.getPhysicalDisplayIds / getInternalDisplayToken
        runCatching {
            val scCls = Class.forName("android.view.SurfaceControl", false, cl)
            val getInternal = scCls.declaredMethods.firstOrNull {
                it.name == "getInternalDisplayToken" && it.parameterCount == 0
            }
            if (getInternal != null) {
                getInternal.isAccessible = true
                (getInternal.invoke(null) as? IBinder)?.let { return it }
            }
        }
        return null
    }

    private fun extinguishDisplay(reason: String) {
        if (!enabled) return
        val token = resolvePrimaryDisplayToken()
        if (token == null) {
            module.log(Log.WARN, TAG, "Cannot extinguish ($reason): primary display token unavailable")
            return
        }
        val chosenMode = mode
        activeMode = chosenMode
        // Snapshot exact normalized 0.0..1.0 brightness BEFORE turning off the panel so wake
        // always restores the exact pre-off brightness (even right after LSPosed Hot Reload).
        savedDisplayFloatBrightness = readCurrentNormalizedBrightness()
        extinguished = true
        acquireWakeLock()
        pokeUserActivity()
        mainHandler.removeCallbacks(keepAwakeRunnable)
        mainHandler.postDelayed(keepAwakeRunnable, KEEP_AWAKE_INTERVAL_MS)

        mainHandler.removeCallbacks(autoWakeRunnable)
        if (timerMinutes > 0) {
            val delayMs = timerMinutes * 60_000L
            timerEndMs = System.currentTimeMillis() + delayMs
            mainHandler.postDelayed(autoWakeRunnable, delayMs)
        } else {
            timerEndMs = 0L
        }

        val ok = applyHardwareDisplayOff(token, chosenMode)
        if (!ok) {
            // Fallback to alternate mode if primary call failed
            val alt = if (chosenMode == HookPreferences.EXTINGUISH_MODE_POWER_OFF) {
                HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1
            } else {
                HookPreferences.EXTINGUISH_MODE_POWER_OFF
            }
            if (applyHardwareDisplayOff(token, alt)) {
                activeMode = alt
            } else {
                extinguished = false
                timerEndMs = 0L
                mainHandler.removeCallbacks(keepAwakeRunnable)
                mainHandler.removeCallbacks(autoWakeRunnable)
                releaseWakeLock()
                module.log(Log.WARN, TAG, "Both Extinguish hardware paths failed")
                return
            }
        }
        broadcastState()
        module.log(Log.INFO, TAG, "Display extinguished (reason=$reason mode=$activeMode timerMin=$timerMinutes)")
    }

    private fun wakeDisplay(reason: String) {
        mainHandler.removeCallbacks(pendingExtinguishRunnable)
        mainHandler.removeCallbacks(keepAwakeRunnable)
        mainHandler.removeCallbacks(autoWakeRunnable)
        val wasExtinguished = extinguished
        val usedMode = activeMode
        extinguished = false
        timerEndMs = 0L
        releaseWakeLock()

        val token = resolvePrimaryDisplayToken()
        if (token != null) {
            applyHardwareDisplayOn(token, usedMode)
        }
        pokeUserActivity()
        if (wasExtinguished) {
            broadcastState()
            module.log(Log.INFO, TAG, "Display restored (reason=$reason prevMode=$usedMode)")
        }
    }

    private fun applyHardwareDisplayOff(token: IBinder, targetMode: String): Boolean {
        selfModifying.set(true)
        return try {
            if (targetMode == HookPreferences.EXTINGUISH_MODE_BRIGHTNESS_NEG1) {
                val adapter = primaryBacklightAdapter
                val baMethod = setBacklightMethod
                if (adapter != null && baMethod != null) {
                    runCatching { baMethod.invoke(adapter, 0.0f, -1.0f, 0.0f, -1.0f) }
                }
                val m4 = displayBrightness4Method
                val m1 = displayBrightness1Method
                when {
                    m4 != null -> {
                        m4.invoke(null, token, -1.0f, -1.0f, -1.0f, -1.0f)
                        true
                    }
                    m1 != null -> {
                        m1.invoke(null, token, -1.0f)
                        true
                    }
                    adapter != null && baMethod != null -> true
                    else -> false
                }
            } else {
                val m = displayPowerModeMethod ?: return false
                m.invoke(null, token, POWER_MODE_OFF)
                true
            }
        } catch (t: Throwable) {
            module.log(Log.WARN, TAG, "applyHardwareDisplayOff($targetMode) failed: ${t.message}")
            false
        } finally {
            selfModifying.set(false)
        }
    }

    private fun applyHardwareDisplayOn(token: IBinder, usedMode: String) {
        selfModifying.set(true)
        try {
            // 1. Always restore hardware power mode NORMAL first
            displayPowerModeMethod?.let { m ->
                runCatching { m.invoke(null, token, POWER_MODE_NORMAL) }
            }

            // 2. Vivo/iQOO OLED panels zero their hardware backlight register on POWER_MODE_OFF!
            //    Force a tiny ±0.004f brightness nudge followed by exact restore so DRM/HWC/LCM
            //    immediately re-lights the OLED panel on the VERY FIRST key press at the exact
            //    pre-extinguish brightness (matches Vivo LocalDisplayDevice.resetPowerModeAndBrightness).
            val adapter = primaryBacklightAdapter
            val baMethod = setBacklightMethod
            val baArgs = savedBacklightAdapterArgs
            if (adapter != null && baMethod != null && baArgs != null && baArgs.size == 4) {
                val nudgedBl = if (baArgs[2] <= 0.98f) baArgs[2] + 0.004f else baArgs[2] - 0.004f
                val nudgedSdr = if (!baArgs[0].isNaN() && baArgs[0] > 0f) {
                    if (baArgs[0] <= 0.98f) baArgs[0] + 0.004f else baArgs[0] - 0.004f
                } else {
                    baArgs[0]
                }
                runCatching { baMethod.invoke(adapter, nudgedSdr, baArgs[1], nudgedBl, baArgs[3]) }
                mainHandler.postDelayed({
                    if (extinguished) return@postDelayed
                    selfModifying.set(true)
                    try {
                        runCatching { baMethod.invoke(adapter, baArgs[0], baArgs[1], baArgs[2], baArgs[3]) }
                    } finally {
                        selfModifying.set(false)
                    }
                }, 80L)
            } else {
                // Fallback if BacklightAdapter wasn't captured yet (e.g. right after LSPosed Hot Reload):
                // nudge SurfaceControl brightness (only if we captured real values) AND DisplayManager
                // temporary brightness around the EXACT normalized 0..1 pre-off brightness!
                val quad = savedQuadBrightness
                val m4 = displayBrightness4Method
                val m1 = displayBrightness1Method
                if (m4 != null && quad != null && quad.size == 4) {
                    val n = if (quad[2] <= 0.98f) quad[2] + 0.004f else quad[2] - 0.004f
                    val ns = if (!quad[0].isNaN() && quad[0] > 0f) {
                        if (quad[0] <= 0.98f) quad[0] + 0.004f else quad[0] - 0.004f
                    } else {
                        quad[0]
                    }
                    runCatching { m4.invoke(null, token, ns, quad[1], n, quad[3]) }
                    mainHandler.postDelayed({
                        if (extinguished) return@postDelayed
                        selfModifying.set(true)
                        try {
                            runCatching { m4.invoke(null, token, quad[0], quad[1], quad[2], quad[3]) }
                        } finally {
                            selfModifying.set(false)
                        }
                    }, 80L)
                } else if (m1 != null && hasSavedSingleBrightness && !savedSingleBrightness.isNaN()) {
                    val restore = savedSingleBrightness.coerceIn(0.01f, 1.0f)
                    val n = if (restore <= 0.98f) restore + 0.004f else restore - 0.004f
                    runCatching { m1.invoke(null, token, n) }
                    mainHandler.postDelayed({
                        if (extinguished) return@postDelayed
                        selfModifying.set(true)
                        try {
                            runCatching { m1.invoke(null, token, restore) }
                        } finally {
                            selfModifying.set(false)
                        }
                    }, 80L)
                } else {
                    nudgeViaDisplayManager()
                }
            }
        } finally {
            selfModifying.set(false)
        }
    }

    @SuppressLint("PrivateApi")
    private fun readCurrentNormalizedBrightness(): Float {
        val ctx = ensureSystemContextAndReceiver() ?: return Float.NaN
        // 1. DisplayManager.getBrightness(0) returns exact normalized 0.0f..1.0f on Android 12-16 (OS 5 & OS 6)
        runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return@runCatching
            val getBr = DisplayManager::class.java.declaredMethods.firstOrNull {
                it.name == "getBrightness" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true }
            val v = (getBr?.invoke(dm, 0) as? Float) ?: Float.NaN
            if (!v.isNaN() && v in 0.0f..1.0f) return v
        }
        // 2. Settings.System "screen_brightness_float" (0.0f..1.0f)
        runCatching {
            val f = Settings.System.getFloat(ctx.contentResolver, "screen_brightness_float", Float.NaN)
            if (!f.isNaN() && f in 0.0f..1.0f) return f
        }
        // 3. Fallback: Vivo integer SCREEN_BRIGHTNESS (can be 0..255, 0..2047, 0..4095, or 0..16383 — NEVER blindly /255!)
        return runCatching {
            val curInt = Settings.System.getInt(ctx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
            if (curInt <= 0) return@runCatching Float.NaN
            val maxScale = when {
                curInt <= 255 -> 255f
                curInt <= 2047 -> 2047f
                curInt <= 4095 -> 4095f
                curInt <= 16383 -> 16383f
                else -> 65535f
            }
            (curInt / maxScale).coerceIn(0.01f, 1.0f)
        }.getOrDefault(Float.NaN)
    }

    @SuppressLint("PrivateApi")
    private fun nudgeViaDisplayManager() {
        val ctx = ensureSystemContextAndReceiver() ?: return
        runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
            val curFloat = savedDisplayFloatBrightness.takeIf { !it.isNaN() && it in 0.0f..1.0f }
                ?: readCurrentNormalizedBrightness().takeIf { !it.isNaN() && it in 0.0f..1.0f }
                ?: return
            val nudgeFloat = if (curFloat <= 0.98f) {
                (curFloat + 0.005f).coerceAtMost(1.0f)
            } else {
                (curFloat - 0.005f).coerceAtLeast(0.01f)
            }
            val setTemp = DisplayManager::class.java.declaredMethods.firstOrNull {
                it.name == "setTemporaryBrightness" &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Float::class.javaPrimitiveType
            }?.apply { isAccessible = true }
            if (setTemp != null) {
                setTemp.invoke(dm, 0, nudgeFloat)
                mainHandler.postDelayed({
                    if (!extinguished) {
                        runCatching { setTemp.invoke(dm, 0, Float.NaN) }
                    }
                }, 100L)
            }
        }
    }

    @SuppressLint("WakelockTimeout")
    private fun acquireWakeLock() {
        val ctx = ensureSystemContextAndReceiver() ?: return
        runCatching {
            if (wakeLock == null) {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
                wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OriginHooks:Extinguish")
                    .apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld != true) {
                wakeLock?.acquire(4 * 60 * 60 * 1000L) // 4h hard safety cap
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
        }
    }

    @SuppressLint("DiscouragedPrivateApi")
    private fun pokeUserActivity() {
        val ctx = ensureSystemContextAndReceiver() ?: return
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val m = userActivityMethod ?: PowerManager::class.java.getDeclaredMethod(
                "userActivity",
                Long::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,
            ).apply {
                isAccessible = true
                userActivityMethod = this
            }
            m.invoke(pm, SystemClock.uptimeMillis(), false)
        }
    }

    private fun broadcastState() {
        val ctx = ensureSystemContextAndReceiver() ?: return
        runCatching {
            val intent = Intent(ACTION_STATE).apply {
                putExtra(EXTRA_ACTIVE, extinguished)
                putExtra(EXTRA_MODE, activeMode)
                putExtra(EXTRA_TIMER_END_MS, timerEndMs)
            }
            ctx.sendBroadcast(intent)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/Extinguish"
        private const val POWER_MODE_OFF = 0
        private const val POWER_MODE_NORMAL = 2
        private const val KEEP_AWAKE_INTERVAL_MS = 25_000L

        const val ACTION_CONTROL = "com.originhooks.action.EXTINGUISH_CONTROL"
        const val ACTION_STATE = "com.originhooks.action.EXTINGUISH_STATE"
        const val EXTRA_CMD = "cmd"
        const val EXTRA_DELAY_MS = "delay_ms"
        const val EXTRA_TIMER_MIN = "timer_min"
        const val EXTRA_ACTIVE = "active"
        const val EXTRA_MODE = "mode"
        const val EXTRA_TIMER_END_MS = "timer_end_ms"
        const val EXTRA_WAKE_VOLUME = "wake_volume"
        const val EXTRA_TOUCH_LOCK = "touch_lock"
        const val EXTRA_FLOATING_BTN = "floating_btn"
    }
}
