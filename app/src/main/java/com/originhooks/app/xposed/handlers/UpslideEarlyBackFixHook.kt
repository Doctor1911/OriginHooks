package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import android.content.Context
import android.provider.Settings
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/**
 * Opt-in OriginOS 5 workaround for the UpSlide early side-back bug.
 *
 * Right after an app transition, a left/right edge swipe can reach UpSlide/SystemUI before
 * the foreground app has registered its predictive-back callback, so Android falls back to
 * sending the task to the launcher. When enabled, side-bar touch gestures that start within
 * [EARLY_BACK_DELAY_MS] after `BaseSideSlideGestureBarController.appTransition` are buffered
 * and replayed (with their original relative timestamps). The buffer is flushed when both
 * conditions hold: the launcher open animation reported its end state via
 * `onLauncherOpenCloseAnimaState` ([ANIM_STATE_END]) at least [ANIM_END_GRACE_MS] ago, and
 * at least [ANIM_END_MIN_TRANSITION_MS] elapsed since the transition — the framework recents
 * transition itself lasts ~700ms from animation start regardless of when the launcher spring
 * ends. The fixed [EARLY_BACK_DELAY_MS] deadline is kept as a fallback for cases where the
 * animation state never arrives.
 *
 * Only Android 15 (OriginOS 5) is targeted; OriginOS 6/7 use different/obfuscated UpSlide
 * classes and are already unaffected. Bottom-bar gestures are never delayed, and any missing
 * class/method or runtime failure falls back to the stock path.
 *
 * A second layer in SystemUI (`UpslideEarlyBackSysUiHook`) defers the gesture at the exact
 * recents-transition finish. When that layer reports ready via [SYSUI_READY_SETTING_KEY]
 * (its pid, validated against the running-process list), this hook passes touches through
 * untouched and lets
 * SystemUI flush at the precise finish moment; otherwise the buffering described above
 * remains the fallback.
 */
class UpslideEarlyBackFixHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val replaying = ThreadLocal.withInitial { false }
    private val flushRunnable = Runnable { onFlushTimer() }
    private val animEndFlushRunnable = Runnable { maybeFlushOnAnimEnd() }

    @Volatile private var lastTransitionUptime = 0L
    @Volatile private var lastTransitionKey: String? = null
    @Volatile private var launcherAnimEndedUptime = 0L
    @Volatile private var cleanedUp = false
    @Volatile private var sysUiReadyCache = false
    @Volatile private var sysUiReadyCheckedAt = 0L
    private var touchMethod: Method? = null
    private var touchInvoker: XposedInterface.Invoker<*, Method>? = null

    private var bufferedView: View? = null
    private var bufferedEvents = ArrayList<MotionEvent>()
    private var bufferComplete = false
    private var deadlineReached = false
    private var bufferTransitionAt = 0L

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT != 35) {
            module.log(
                Log.INFO,
                TAG,
                "Skipping UpSlide early-back fix on unsupported SDK ${Build.VERSION.SDK_INT}",
            )
            return
        }
        hookAppTransition(classLoader)
        hookLauncherAnimState(classLoader)
        hookSideSlideGestureBar(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey) {
            if (!isEnabled()) {
                mainHandler.post { if (!cleanedUp) flushBuffered() }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(lock) {
            bufferedView = null
            bufferedEvents.forEach { runCatching { it.recycle() }.getOrNull() }
            bufferedEvents = ArrayList()
            bufferComplete = false
            deadlineReached = false
            bufferTransitionAt = 0L
        }
        lastTransitionUptime = 0L
        lastTransitionKey = null
        launcherAnimEndedUptime = 0L
        sysUiReadyCache = false
        sysUiReadyCheckedAt = 0L
        touchMethod = null
        touchInvoker = null
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAppTransition(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.upslide.navigation.sideslide.controller.BaseSideSlideGestureBarController",
                false,
                cl,
            )
            val method = cls.getDeclaredMethod(
                "appTransition",
                String::class.java,
                String::class.java,
            )
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (!cleanedUp && isEnabled()) {
                        val pkg = chain.getArg(0) as? String
                        val activity = chain.getArg(1) as? String
                        if (pkg.isNullOrEmpty() || pkg in LAUNCHER_PACKAGES) {
                            lastTransitionUptime = 0L
                            lastTransitionKey = null
                            launcherAnimEndedUptime = 0L
                        } else {
                            // appTransition can fire several times for one open (window focus
                            // updates during the animation). Anchor the window at the first
                            // call for a given target instead of extending it on repeats.
                            val key = "$pkg/$activity"
                            if (key != lastTransitionKey) {
                                lastTransitionKey = key
                                lastTransitionUptime = SystemClock.uptimeMillis()
                                launcherAnimEndedUptime = 0L
                            }
                        }
                    }
                    result
                }
            module.log(Log.INFO, TAG, "Installed UpSlide appTransition hook")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install UpSlide appTransition hook", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookLauncherAnimState(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.upslide.navigation.sideslide.controller.BaseSideSlideGestureBarController",
                false,
                cl,
            )
            val method = cls.getDeclaredMethod("onLauncherOpenCloseAnimaState", Int::class.java)
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (!cleanedUp && isEnabled()) {
                        val state = chain.getArg(0) as? Int
                        val now = SystemClock.uptimeMillis()
                        module.log(Log.DEBUG, TAG, "Launcher anim state=$state at $now")
                        when (state) {
                            ANIM_STATE_END -> {
                                launcherAnimEndedUptime = now
                                mainHandler.postDelayed(animEndFlushRunnable, ANIM_END_GRACE_MS)
                            }
                            else -> launcherAnimEndedUptime = 0L
                        }
                    }
                    result
                }
            module.log(Log.INFO, TAG, "Installed UpSlide launcher anim state hook")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install UpSlide launcher anim state hook", err)
        }
    }

    private fun maybeFlushOnAnimEnd() {
        if (cleanedUp || !isEnabled()) return
        var retryDelayMs = 0L
        val shouldFlush = synchronized(lock) {
            if (!bufferComplete || bufferTransitionAt <= 0L) {
                return@synchronized false
            }
            if (isAnimEndReadyLocked()) {
                return@synchronized true
            }
            val endedAt = launcherAnimEndedUptime
            if (endedAt >= bufferTransitionAt &&
                endedAt - bufferTransitionAt >= ANIM_END_MIN_MS
            ) {
                val readyAt = maxOf(
                    endedAt + ANIM_END_GRACE_MS,
                    bufferTransitionAt + ANIM_END_MIN_TRANSITION_MS,
                )
                val wait = readyAt - SystemClock.uptimeMillis()
                if (wait > 0L) retryDelayMs = wait
            }
            false
        }
        if (shouldFlush) {
            module.log(Log.DEBUG, TAG, "Flushing buffered gesture on launcher anim end")
            flushBuffered()
        } else if (retryDelayMs > 0L) {
            mainHandler.postDelayed(animEndFlushRunnable, retryDelayMs)
        }
    }

    // Caller must hold lock. Guards against an end signal arriving implausibly early
    // (e.g. state meaning ever turns out to be inverted on some build): the fixed
    // deadline timer stays as the fallback in that case.
    private fun isAnimEndReadyLocked(): Boolean =
        animEndReadyAt(bufferTransitionAt, SystemClock.uptimeMillis())

    private fun animEndReadyAt(transitionAt: Long, now: Long): Boolean {
        val endedAt = launcherAnimEndedUptime
        return transitionAt > 0L &&
            endedAt >= transitionAt &&
            endedAt - transitionAt >= ANIM_END_MIN_MS &&
            now - endedAt >= ANIM_END_GRACE_MS &&
            now - transitionAt >= ANIM_END_MIN_TRANSITION_MS
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSideSlideGestureBar(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.upslide.navigation.sideslide.view.SideSlideGestureBar",
                false,
                cl,
            )
            val method = cls.getDeclaredMethod("onTouchEvent", MotionEvent::class.java)
            touchMethod = method
            touchInvoker = runCatching {
                module.getInvoker(method).setType(XposedInterface.Invoker.Type.ORIGIN)
            }.getOrNull()
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || replaying.get() == true || !isEnabled()) {
                        return@intercept chain.proceed()
                    }
                    val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                    val event = chain.getArg(0) as? MotionEvent
                        ?: return@intercept chain.proceed()
                    if (!isSideBar(view)) {
                        return@intercept chain.proceed()
                    }
                    if (handleTouch(view, event)) {
                        return@intercept true
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Installed UpSlide early-back gesture hook")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install UpSlide early-back gesture hook", err)
        }
    }

    private fun handleTouch(view: View, event: MotionEvent): Boolean {
        return when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> startOrPassThrough(view, event)
            else -> appendToBuffer(view, event)
        }
    }

    private fun startOrPassThrough(view: View, event: MotionEvent): Boolean {
        // A new DOWN always starts a fresh gesture. Flush any stale incomplete buffer first.
        flushBuffered()

        // The SystemUI layer defers at the exact recents finish; let it own the gesture.
        if (isSystemUiHookReady(view.context)) return false

        val now = SystemClock.uptimeMillis()
        val transitionAt = lastTransitionUptime
        if (transitionAt <= 0L) return false
        val deadline = transitionAt + EARLY_BACK_DELAY_MS
        if (now >= deadline) return false
        // Launcher animation (plus recents-finish grace) already elapsed after this
        // transition: the foreground app's back callback is registered by now.
        if (animEndReadyAt(transitionAt, now)) return false

        val copy = MotionEvent.obtain(event)
        synchronized(lock) {
            bufferedView = view
            bufferedEvents.add(copy)
            bufferComplete = false
            deadlineReached = false
            bufferTransitionAt = transitionAt
        }
        mainHandler.removeCallbacks(flushRunnable)
        mainHandler.postDelayed(flushRunnable, (deadline - now).coerceAtLeast(0L))
        module.log(
            Log.DEBUG,
            TAG,
            "Buffered early side-bar gesture for ${deadline - now} ms",
        )
        return true
    }

    private fun appendToBuffer(view: View, event: MotionEvent): Boolean {
        val action = event.actionMasked
        var flushNow = false
        synchronized(lock) {
            if (bufferedView !== view) return false
            bufferedEvents.add(MotionEvent.obtain(event))
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                bufferComplete = true
                flushNow = deadlineReached || isAnimEndReadyLocked()
            }
        }
        if (flushNow) {
            mainHandler.removeCallbacks(flushRunnable)
            mainHandler.removeCallbacks(animEndFlushRunnable)
            mainHandler.post(flushRunnable)
        }
        return true
    }

    private fun onFlushTimer() {
        val shouldFlush = synchronized(lock) {
            deadlineReached = true
            bufferComplete
        }
        if (shouldFlush) {
            flushBuffered()
        }
    }

    private fun flushBuffered() {
        val view: View
        val events: List<MotionEvent>
        synchronized(lock) {
            view = bufferedView ?: return
            events = bufferedEvents
            bufferedView = null
            bufferedEvents = ArrayList()
            bufferComplete = false
            deadlineReached = false
            bufferTransitionAt = 0L
        }
        mainHandler.removeCallbacks(flushRunnable)
        mainHandler.removeCallbacks(animEndFlushRunnable)

        val invoker = touchInvoker
        val method = touchMethod
        val path = if (invoker != null) "invoker" else if (method != null) "reflection" else "none"
        module.log(Log.DEBUG, TAG, "Flushing ${events.size} buffered event(s) via $path")
        if (invoker != null) {
            for (evt in events) {
                runCatching { invoker.invoke(view, evt) }
                    .onFailure { err ->
                        module.log(Log.ERROR, TAG, "Invoker replay failed for action=${evt.actionMasked}", err)
                    }
            }
        } else if (method != null) {
            replaying.set(true)
            try {
                for (evt in events) {
                    runCatching { method.invoke(view, evt) }
                        .onFailure { err ->
                            module.log(Log.ERROR, TAG, "Reflection replay failed for action=${evt.actionMasked}", err)
                        }
                }
            } finally {
                replaying.set(false)
            }
        }
        events.forEach { runCatching { it.recycle() }.getOrNull() }
    }

    // True when the SystemUI-side layer is installed and its process is alive.
    // That hook publishes its pid in a global setting on install; stale pids
    // (dead process) are ignored, keeping this layer's own buffering as the
    // fallback.
    private fun isSystemUiHookReady(context: Context?): Boolean {
        val now = SystemClock.uptimeMillis()
        val checkedAt = sysUiReadyCheckedAt
        if (checkedAt > 0L && now - checkedAt < SYSUI_READY_CACHE_MS) {
            return sysUiReadyCache
        }
        var seenPid = -1
        val ready = runCatching {
            if (context == null) return@runCatching false
            val pid = Settings.Global.getInt(
                context.contentResolver,
                SYSUI_READY_SETTING_KEY,
                0,
            )
            seenPid = pid
            if (pid <= 0) return@runCatching false
            // /proc/<pid>/cmdline is not readable cross-process here (hidepid/SELinux);
            // both apps run as the system uid, so the running-process list is visible.
            val am = context.getSystemService(ActivityManager::class.java)
                ?: return@runCatching false
            am.runningAppProcesses?.any {
                it.pid == pid && it.processName == SYSUI_PROCESS_NAME
            } == true
        }.getOrDefault(false)
        module.log(Log.DEBUG, TAG, "SystemUI ready check pid=$seenPid ready=$ready")
        if (ready != sysUiReadyCache) {
            module.log(
                Log.DEBUG,
                TAG,
                "SystemUI early-back layer ready=$ready",
            )
        }
        sysUiReadyCache = ready
        sysUiReadyCheckedAt = now
        return ready
    }

    private fun isSideBar(view: View): Boolean {
        val title = (view.layoutParams as? WindowManager.LayoutParams)?.title?.toString()
            ?: return false
        return title.startsWith(BAR_TITLE_LEFT) || title.startsWith(BAR_TITLE_RIGHT)
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        // Written by UpslideEarlyBackSysUiHook (SystemUI process, system uid)
        // on successful install; read by this hook running in UpSlide.
        const val SYSUI_READY_SETTING_KEY = "originhooks_earlyback_sysui_ready_pid"
        private const val SYSUI_PROCESS_NAME = "com.android.systemui"
        private const val SYSUI_READY_CACHE_MS = 5000L
        private const val TAG = "OriginHooks/UpslideEarlyBack"
        private const val EARLY_BACK_DELAY_MS = 1100L
        private const val ANIM_END_GRACE_MS = 300L
        // BaseSideSlideGestureBarController.onLauncherOpenCloseAnimaState values (verified
        // live against launcher OpenAppAnim Start/End logs): ANIM_STATE_START(5) is reported
        // at animation start, ANIM_STATE_END(6) at animation end.
        private const val ANIM_STATE_END = 6
        private const val ANIM_END_MIN_MS = 200L
        private const val ANIM_END_MIN_TRANSITION_MS = 900L
        private const val BAR_TITLE_LEFT = "SideSlideGestureBar-Left"
        private const val BAR_TITLE_RIGHT = "SideSlideGestureBar-Right"
        private val LAUNCHER_PACKAGES = setOf(
            FeatureRegistry.PKG_BBK_LAUNCHER,
            FeatureRegistry.PKG_AOSP_LAUNCHER,
        )
    }
}
