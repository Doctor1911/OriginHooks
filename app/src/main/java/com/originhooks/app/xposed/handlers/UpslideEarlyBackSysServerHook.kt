package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.InputEvent
import android.view.KeyEvent
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/**
 * system_server layer of the OriginOS 5 early-back workaround.
 *
 * A hardware KEYCODE_BACK pressed while the recents (launcher open/close)
 * transition is still running hits the same override as the predictive gesture
 * path: the focused window is being animated by recents, so the key is consumed
 * by the recents controller and the app is sent to the launcher instead of
 * receiving the back press.
 *
 * This hook runs in system_server: it tracks the recents animation state from
 * `WindowManagerService.updateInterceptKeyAndAnimationState` and, for a back
 * key-down arriving during that window, consumes the event and re-injects a
 * synthetic back down/up pair once the transition has finished (with a hard
 * timeout fallback). The re-injected pair then flows through the normal path
 * to the foreground app. Any failure (missing classes/fields, injection error)
 * falls back to the stock dispatch.
 *
 * Only Android 15 (OriginOS 5) is targeted.
 */
class UpslideEarlyBackSysServerHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val pollRunnable = Runnable { onPoll() }

    @Volatile private var cleanedUp = false
    @Volatile private var cachedEnabled: Boolean? = null
    @Volatile private var recentAnimationState = RECENT_ANIMATION_DEFAULT
    @Volatile private var recentAnimationStateAt = 0L
    @Volatile private var lastLoggedAnimationState = -1
    @Volatile private var stableDefaultSinceUptime = 0L

    // Guarded by lock: a consumed back key-down waiting for the transition end.
    private var pendingDownTime = 0L
    private var pendingSinceUptime = 0L
    private var pendingMetaState = 0
    private var pendingDeviceId = 0
    private var pendingScanCode = 0
    private var pendingSource = 0
    private var pendingDisplayId = 0
    private var pendingDownConsumed = false

    @Volatile private var suppressDeferUntilUptime = 0L

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT != 35) {
            module.log(
                Log.INFO,
                TAG,
                "Skipping system_server early-back layer on unsupported SDK ${Build.VERSION.SDK_INT}",
            )
            return
        }
        cachedEnabled = readEnabledFromPrefs()
        val stateOk = hookAnimationState(classLoader)
        val keyOk = hookPhoneWindowManager(classLoader)
        module.log(Log.DEBUG, TAG, "Install summary state=$stateOk key=$keyOk")
        if (!stateOk || !keyOk) {
            module.log(
                Log.WARN,
                TAG,
                "system_server early-back layer incomplete (state=$stateOk, key=$keyOk); " +
                    "key deferral inactive",
            )
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey) {
            val latest = readEnabledFromPrefs()
            cachedEnabled = latest
            if (latest == false) {
                clearPendingState()
                mainHandler.removeCallbacks(pollRunnable)
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        cachedEnabled = false
        mainHandler.removeCallbacksAndMessages(null)
        clearPendingState()
        recentAnimationState = RECENT_ANIMATION_DEFAULT
        recentAnimationStateAt = 0L
        suppressDeferUntilUptime = 0L
    }

    private fun clearPendingState() {
        synchronized(lock) {
            pendingDownTime = 0L
            pendingSinceUptime = 0L
            pendingDownConsumed = false
        }
        stableDefaultSinceUptime = 0L
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAnimationState(cl: ClassLoader): Boolean {
        var ok = true
        runCatching {
            val cls = Class.forName(
                "com.android.server.wm.WindowManagerService",
                false,
                cl,
            )
            val method = cls.declaredMethods.firstOrNull {
                it.name == "updateInterceptKeyAndAnimationState" && it.parameterTypes.size == 5
            } ?: error("updateInterceptKeyAndAnimationState not found")
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (!cleanedUp) {
                        val state = chain.getArg(2) as? Int ?: RECENT_ANIMATION_DEFAULT
                        recentAnimationState = state
                        recentAnimationStateAt = SystemClock.uptimeMillis()
                        if (state != lastLoggedAnimationState) {
                            lastLoggedAnimationState = state
                            module.log(Log.DEBUG, TAG, "recentAnimationState=$state")
                        }
                    }
                    result
                }
            module.log(Log.INFO, TAG, "Installed recents animation state hook")
        }.onFailure { err ->
            ok = false
            module.log(Log.ERROR, TAG, "Failed to install recents animation state hook", err)
        }
        return ok
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPhoneWindowManager(cl: ClassLoader): Boolean {
        var ok = true
        runCatching {
            val cls = Class.forName(
                "com.android.server.policy.PhoneWindowManager",
                false,
                cl,
            )
            val method = cls.declaredMethods.firstOrNull {
                it.name == "interceptKeyBeforeQueueing" && it.parameterTypes.size == 2
            } ?: error("interceptKeyBeforeQueueing not found")
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !isEnabled()) {
                        return@intercept chain.proceed()
                    }
                    val event = chain.getArg(0) as? KeyEvent ?: return@intercept chain.proceed()
                    if (event.keyCode != KeyEvent.KEYCODE_BACK) {
                        return@intercept chain.proceed()
                    }
                    handleBackKey(event)?.let { return@intercept it }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Installed PhoneWindowManager back-key deferral hook")
        }.onFailure { err ->
            ok = false
            module.log(Log.ERROR, TAG, "Failed to install PhoneWindowManager hook", err)
        }
        return ok
    }

    // Returns a consume result (0 = do not dispatch to focused window) when the
    // event is deferred, or null to let the stock path handle it.
    private fun handleBackKey(event: KeyEvent): Int? {
        val now = SystemClock.uptimeMillis()
        return when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount != 0) return null
                if (now < suppressDeferUntilUptime) return null
                if (!isRecentsAnimating(now)) return null
                synchronized(lock) {
                    pendingDownTime = event.downTime
                    pendingSinceUptime = now
                    pendingMetaState = event.metaState
                    pendingDeviceId = event.deviceId
                    pendingScanCode = event.scanCode
                    pendingSource = event.source
                    pendingDisplayId = displayIdOf(event)
                    pendingDownConsumed = true
                }
                mainHandler.removeCallbacks(pollRunnable)
                mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
                module.log(Log.DEBUG, TAG, "Deferred early KEYCODE_BACK during recents animation")
                CONSUME
            }
            KeyEvent.ACTION_UP -> {
                val consumed = synchronized(lock) {
                    if (pendingDownConsumed) {
                        pendingDownConsumed = false
                        true
                    } else {
                        false
                    }
                }
                // Pair with the consumed DOWN; the delayed re-inject still fires.
                if (consumed) CONSUME else null
            }
            else -> null
        }
    }

    private fun onPoll() {
        if (cleanedUp) return
        // A transient remote-prefs read failure in system_server must not drop
        // the pending deferral: retry the poll instead of abandoning it.
        when (enabledState()) {
            null -> {
                mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
                return
            }
            false -> {
                synchronized(lock) {
                    pendingDownTime = 0L
                    pendingSinceUptime = 0L
                    pendingDownConsumed = false
                }
                return
            }
            true -> Unit
        }
        val now = SystemClock.uptimeMillis()
        val since = synchronized(lock) {
            if (pendingDownTime > 0L) pendingSinceUptime else 0L
        }
        if (since <= 0L) return
        // Check the hard timeout BEFORE isRecentsAnimating() so a stuck recents
        // animation state still flushes at POLL_TIMEOUT_MS instead of waiting until
        // STALE_STATE_MS.
        if (now - since >= POLL_TIMEOUT_MS) {
            reinjectPendingBack()
            return
        }
        if (isRecentsAnimating(now)) {
            stableDefaultSinceUptime = 0L
            mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
            return
        }
        // The state can flicker to DEFAULT briefly mid-transition; require it
        // to stay DEFAULT across polls before re-injecting.
        if (stableDefaultSinceUptime == 0L) stableDefaultSinceUptime = now
        if (now - stableDefaultSinceUptime >= STABLE_DEFAULT_MS) {
            reinjectPendingBack()
        } else {
            mainHandler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
        }
    }

    private fun reinjectPendingBack() {
        val downTime: Long
        val metaState: Int
        val deviceId: Int
        val scanCode: Int
        val source: Int
        val displayId: Int
        synchronized(lock) {
            downTime = pendingDownTime
            metaState = pendingMetaState
            deviceId = pendingDeviceId
            scanCode = pendingScanCode
            source = pendingSource
            displayId = pendingDisplayId
            pendingDownTime = 0L
            pendingSinceUptime = 0L
            pendingDownConsumed = false
        }
        stableDefaultSinceUptime = 0L
        if (downTime <= 0L) return
        suppressDeferUntilUptime = SystemClock.uptimeMillis() + REINJECT_SUPPRESS_MS
        val injected = runCatching {
            injectBackKey(downTime, metaState, deviceId, scanCode, source, displayId)
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to re-inject deferred back key", err)
        }
        module.log(
            if (injected.isSuccess) Log.DEBUG else Log.WARN,
            TAG,
            "Re-injected deferred KEYCODE_BACK success=${injected.isSuccess}",
        )
    }

    private fun injectBackKey(
        downTime: Long,
        metaState: Int,
        deviceId: Int,
        scanCode: Int,
        source: Int,
        displayId: Int,
    ) {
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(
            downTime, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK,
            0, metaState, deviceId, scanCode, 0, source,
        )
        val up = KeyEvent(
            downTime, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK,
            0, metaState, deviceId, scanCode, 0, source,
        )
        if (displayId > 0) {
            runCatching { down.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType).invoke(down, displayId) }
                .getOrNull()
            runCatching { up.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType).invoke(up, displayId) }
                .getOrNull()
        }
        val inputManager = inputManager()
        injectInputEvent(inputManager, down)
        injectInputEvent(inputManager, up)
    }

    private fun inputManager(): Any {
        val serviceManager = Class.forName("android.os.ServiceManager")
        val binder = serviceManager.getMethod("getService", String::class.java)
            .invoke(null, "input") as IBinder
        val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
        val asInterface = stub.getMethod("asInterface", IBinder::class.java)
        return asInterface.invoke(null, binder) ?: error("IInputManager unavailable")
    }

    private fun injectInputEvent(inputManager: Any, event: KeyEvent) {
        val method: Method = inputManager.javaClass.getMethod(
            "injectInputEvent",
            InputEvent::class.java,
            Int::class.javaPrimitiveType,
        )
        method.invoke(inputManager, event, INJECT_ASYNC)
    }

    private fun displayIdOf(event: KeyEvent): Int = runCatching {
        event.javaClass.getMethod("getDisplayId").invoke(event) as? Int
    }.getOrNull() ?: 0

    private fun isRecentsAnimating(now: Long): Boolean {
        val state = recentAnimationState
        if (state != RECENT_ANIMATION_OPEN &&
            state != RECENT_ANIMATION_OPEN_NEAR_FULL &&
            state != RECENT_ANIMATION_LEGACY_NEAR_FULL
        ) {
            return false
        }
        // Stale-state guard: the state is refreshed on every transition phase
        // change; ignore it if it has not been updated for a long while.
        return now - recentAnimationStateAt < STALE_STATE_MS
    }

    private fun isEnabled(): Boolean = enabledState() == true

    // null = prefs currently unavailable (transient read failure), distinct
    // from an explicit false (feature toggled off). Uses cached value on the
    // hot input path and refreshes lazily if still null.
    private fun enabledState(): Boolean? {
        cachedEnabled?.let { return it }
        return readEnabledFromPrefs()?.also { cachedEnabled = it }
    }

    private fun readEnabledFromPrefs(): Boolean? = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false)
    }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/UpslideEarlyBackSysServer"
        // WindowManagerService recentAnimationState values (verified live against
        // launcher updateInterceptKeyAndAnimationState calls and WMS log strings).
        private const val RECENT_ANIMATION_DEFAULT = -1
        private const val RECENT_ANIMATION_OPEN = 1
        private const val RECENT_ANIMATION_OPEN_NEAR_FULL = 3
        private const val RECENT_ANIMATION_LEGACY_NEAR_FULL = 2
        private const val CONSUME = 0
        private const val INJECT_ASYNC = 0
        private const val POLL_INTERVAL_MS = 40L
        private const val POLL_TIMEOUT_MS = 1500L
        private const val STABLE_DEFAULT_MS = 80L
        private const val STALE_STATE_MS = 3000L
        private const val REINJECT_SUPPRESS_MS = 500L
    }
}
