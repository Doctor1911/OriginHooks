package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/**
 * SystemUI-side layer of the OriginOS 5 early side-back workaround.
 *
 * On Android 15 UpSlide forwards back-gesture motion events to SystemUI
 * (`BackAnimation.onBackMotion`) and toggles `setTriggerBack`. While a recents
 * (launcher open/close) transition is running, system_server overrides the
 * foreground app's back callback with the recents controller and reports a null
 * BackNavigationInfo, so Shell intercepts the gesture to the launcher instead of
 * dispatching it to the app.
 *
 * This hook runs in the SystemUI process, which observes both the back gesture
 * (BackAnimationController's BackAnimationImpl) and the exact recents transition
 * finish (RecentsTransitionHandler). While a recents transition is active, the
 * primitive motion/trigger calls are buffered in arrival order and replayed right
 * after the transition finishes — when the app's real back callback is visible
 * again. That makes the UpSlide-side hook defer to this layer (see its
 * ready-setting check) and applies the gesture ~as early as safely possible.
 *
 * Only Android 15 (OriginOS 5) is targeted. On any failure (missing classes,
 * hooks or marker write) the hook stays inert and the UpSlide-side buffering
 * remains the fallback.
 */
class UpslideEarlyBackSysUiHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX,
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private val lock = Any()
    private val replaying = ThreadLocal.withInitial { false }
    private val fallbackFlushRunnable = Runnable { flushBuffered("timeout") }

    @Volatile private var cleanedUp = false
    @Volatile private var readySettingWritten = false
    private var recentsActiveCount = 0

    private var bufferedImpl: Any? = null
    private val bufferedCalls = ArrayList<QueuedCall>()
    private var motionMethod: Method? = null
    private var triggerMethod: Method? = null
    private var thresholdMethod: Method? = null
    private var motionInvoker: XposedInterface.Invoker<*, Method>? = null
    private var triggerInvoker: XposedInterface.Invoker<*, Method>? = null
    private var thresholdInvoker: XposedInterface.Invoker<*, Method>? = null

    private sealed interface QueuedCall {
        data class Motion(
            val x: Float,
            val y: Float,
            val vx: Float,
            val vy: Float,
            val action: Int,
            val edge: Int,
        ) : QueuedCall

        data class Trigger(val value: Boolean) : QueuedCall

        data object Threshold : QueuedCall
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT != 35) {
            module.log(
                Log.INFO,
                TAG,
                "Skipping SystemUI early-back layer on unsupported SDK ${Build.VERSION.SDK_INT}",
            )
            return
        }
        val recentsOk = hookRecentsTransitions(classLoader)
        val backOk = hookBackAnimation(classLoader)
        module.log(Log.DEBUG, TAG, "Install summary recents=$recentsOk back=$backOk")
        if (recentsOk && backOk) {
            if (isEnabled()) {
                writeReadySetting()
            }
        } else {
            module.log(
                Log.WARN,
                TAG,
                "SystemUI early-back layer incomplete (recents=$recentsOk, back=$backOk); " +
                    "UpSlide-side buffering stays in charge",
            )
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey) {
            if (isEnabled()) {
                ensureReadySetting()
            } else {
                clearReadySetting()
                synchronized(lock) { recentsActiveCount = 0 }
                mainHandler.post { if (!cleanedUp) flushBuffered("disabled") }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        synchronized(lock) {
            bufferedImpl = null
            bufferedCalls.clear()
            recentsActiveCount = 0
        }
        motionMethod = null
        triggerMethod = null
        thresholdMethod = null
        motionInvoker = null
        triggerInvoker = null
        thresholdInvoker = null
        clearReadySetting()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookRecentsTransitions(cl: ClassLoader): Boolean {
        var ok = true
        runCatching {
            val cls = Class.forName(
                "com.android.wm.shell.recents.RecentsTransitionHandler",
                false,
                cl,
            )
            val method = cls.declaredMethods.firstOrNull {
                it.name == "startAnimation" && it.parameterTypes.size == 5
            } ?: error("startAnimation not found")
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    if (!cleanedUp && isEnabled() && result == true) {
                        ensureReadySetting()
                        synchronized(lock) { recentsActiveCount++ }
                        module.log(Log.DEBUG, TAG, "Recents transition started")
                    }
                    result
                }
            module.log(Log.INFO, TAG, "Installed recents start hook")
        }.onFailure { err ->
            ok = false
            module.log(Log.ERROR, TAG, "Failed to install recents start hook", err)
        }
        if (!hookRecentsFinish(cl)) ok = false
        return ok
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookRecentsFinish(cl: ClassLoader): Boolean {
        var ok = true
        runCatching {
            val cls = Class.forName(
                "com.android.wm.shell.recents.RecentsTransitionHandler\$RecentsController",
                false,
                cl,
            )
            // finishInner runs inline on the shell executor (posted by finish());
            // hooking it directly flushes strictly after the transition teardown.
            val finishInner = cls.declaredMethods.firstOrNull {
                it.name != "finish" &&
                    it.name.contains("finish") &&
                    it.parameterTypes.size == 3 &&
                    it.parameterTypes[0] == Boolean::class.javaPrimitiveType
            }
            if (finishInner != null) {
                module.hook(finishInner)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        if (!cleanedUp) onRecentsFinished()
                        result
                    }
                module.log(Log.INFO, TAG, "Installed recents finishInner hook")
            } else {
                val finish = cls.declaredMethods.firstOrNull {
                    it.name == "finish" && it.parameterTypes.size == 3
                } ?: error("finish/finishInner not found")
                module.hook(finish)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        if (!cleanedUp && isRecentsActive()) {
                            // finish() only queues finishInner on the handler executor;
                            // queue our flush behind it on the same executor.
                            postAfterFinishInner(chain.thisObject)
                        }
                        result
                    }
                module.log(Log.INFO, TAG, "Installed recents finish hook (fallback)")
            }
        }.onFailure { err ->
            ok = false
            module.log(Log.ERROR, TAG, "Failed to install recents finish hook", err)
        }
        return ok
    }

    // Reflectively posts onRecentsFinished() to the RecentsTransitionHandler's own
    // executor, behind the already-queued finishInner runnable. Falls back to a
    // short delayed post on the main handler.
    private fun postAfterFinishInner(controller: Any?) {
        val posted = runCatching {
            val outerField = controller!!.javaClass.getDeclaredField("this\$0")
            outerField.isAccessible = true
            val outer = outerField.get(controller)
            val executorField = outer.javaClass.getDeclaredField("mExecutor")
            executorField.isAccessible = true
            val executor = executorField.get(outer)
            val execute = executor.javaClass.getMethod("execute", Runnable::class.java)
            execute.invoke(executor, Runnable { onRecentsFinished() })
            true
        }.getOrDefault(false)
        if (!posted) {
            mainHandler.postDelayed({ onRecentsFinished() }, FALLBACK_FINISH_DELAY_MS)
        }
    }

    private fun onRecentsFinished() {
        if (cleanedUp) return
        val becameIdle = synchronized(lock) {
            if (recentsActiveCount > 0) recentsActiveCount--
            recentsActiveCount == 0
        }
        if (becameIdle) {
            flushBuffered("recentsFinish")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookBackAnimation(cl: ClassLoader): Boolean {
        var ok = true
        runCatching {
            val cls = Class.forName(
                "com.android.wm.shell.back.BackAnimationController\$BackAnimationImpl",
                false,
                cl,
            )
            val motion = cls.declaredMethods.firstOrNull {
                it.name == "onBackMotion" && it.parameterTypes.size == 6
            } ?: error("onBackMotion not found")
            val trigger = cls.declaredMethods.firstOrNull {
                it.name == "setTriggerBack" && it.parameterTypes.size == 1
            } ?: error("setTriggerBack not found")
            val threshold = cls.declaredMethods.firstOrNull {
                it.name == "onThresholdCrossed" && it.parameterTypes.isEmpty()
            }
            motionMethod = motion
            triggerMethod = trigger
            thresholdMethod = threshold
            motionInvoker = runCatching {
                module.getInvoker(motion).setType(XposedInterface.Invoker.Type.ORIGIN)
            }.getOrNull()
            triggerInvoker = runCatching {
                module.getInvoker(trigger).setType(XposedInterface.Invoker.Type.ORIGIN)
            }.getOrNull()
            thresholdInvoker = threshold?.let { method ->
                runCatching {
                    module.getInvoker(method).setType(XposedInterface.Invoker.Type.ORIGIN)
                }.getOrNull()
            }

            module.hook(motion)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || replaying.get() == true || !isEnabled() || !isRecentsActive()) {
                        return@intercept chain.proceed()
                    }
                    val call = QueuedCall.Motion(
                        x = chain.getArg(0) as? Float ?: 0f,
                        y = chain.getArg(1) as? Float ?: 0f,
                        vx = chain.getArg(2) as? Float ?: 0f,
                        vy = chain.getArg(3) as? Float ?: 0f,
                        action = chain.getArg(4) as? Int ?: 0,
                        edge = chain.getArg(5) as? Int ?: 0,
                    )
                    bufferCall(chain.thisObject, call)
                    null
                }
            module.hook(trigger)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || replaying.get() == true || !isEnabled() || !isRecentsActive()) {
                        return@intercept chain.proceed()
                    }
                    val value = chain.getArg(0) as? Boolean ?: false
                    bufferCall(chain.thisObject, QueuedCall.Trigger(value))
                    null
                }
            if (threshold != null) {
                module.hook(threshold)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp || replaying.get() == true || !isEnabled() || !isRecentsActive()) {
                            return@intercept chain.proceed()
                        }
                        bufferCall(chain.thisObject, QueuedCall.Threshold)
                        null
                    }
            }
            module.log(Log.INFO, TAG, "Installed SystemUI back animation deferral hook")
        }.onFailure { err ->
            ok = false
            module.log(Log.ERROR, TAG, "Failed to install back animation hook", err)
        }
        return ok
    }

    private fun isRecentsActive(): Boolean = synchronized(lock) { recentsActiveCount > 0 }

    private fun bufferCall(impl: Any?, call: QueuedCall) {
        val first = synchronized(lock) {
            if (bufferedImpl == null) bufferedImpl = impl
            val wasEmpty = bufferedCalls.isEmpty()
            bufferedCalls.add(call)
            wasEmpty
        }
        if (first) {
            mainHandler.removeCallbacks(fallbackFlushRunnable)
            mainHandler.postDelayed(fallbackFlushRunnable, FALLBACK_FLUSH_MS)
            module.log(
                Log.DEBUG,
                TAG,
                "Buffering back gesture calls during recents transition (fallback in ${FALLBACK_FLUSH_MS} ms)",
            )
        }
    }

    private fun flushBuffered(reason: String) {
        val impl: Any
        val calls: List<QueuedCall>
        synchronized(lock) {
            // Reset recentsActiveCount on timeout/disable so an aborted or merged
            // recents transition that never triggers finishInner cannot permanently
            // wedge recentsActiveCount > 0 and delay all future back swipes.
            if (reason == "timeout" || reason == "disabled") {
                recentsActiveCount = 0
            }
            impl = bufferedImpl ?: return
            calls = ArrayList(bufferedCalls)
            bufferedImpl = null
            bufferedCalls.clear()
        }
        mainHandler.removeCallbacks(fallbackFlushRunnable)
        if (calls.isEmpty()) return
        val path = if (motionInvoker != null) "invoker" else "reflection"
        module.log(Log.DEBUG, TAG, "Flushing ${calls.size} buffered call(s) via $path ($reason)")
        replaying.set(true)
        try {
            for (call in calls) {
                when (call) {
                    is QueuedCall.Motion -> invokeMotion(impl, call)
                    is QueuedCall.Trigger -> invokeTrigger(impl, call.value)
                    QueuedCall.Threshold -> invokeThreshold(impl)
                }
            }
        } finally {
            replaying.set(false)
        }
    }

    private fun invokeMotion(impl: Any, call: QueuedCall.Motion) {
        val args = arrayOf<Any?>(call.x, call.y, call.vx, call.vy, call.action, call.edge)
        val invoker = motionInvoker
        val method = motionMethod
        if (invoker != null) {
            runCatching { invoker.invoke(impl, *args) }
                .onFailure { err ->
                    module.log(Log.ERROR, TAG, "Invoker onBackMotion replay failed", err)
                }
        } else if (method != null) {
            runCatching { method.invoke(impl, *args) }
                .onFailure { err ->
                    module.log(Log.ERROR, TAG, "Reflection onBackMotion replay failed", err)
                }
        }
    }

    private fun invokeTrigger(impl: Any, value: Boolean) {
        val invoker = triggerInvoker
        val method = triggerMethod
        if (invoker != null) {
            runCatching { invoker.invoke(impl, value) }
                .onFailure { err ->
                    module.log(Log.ERROR, TAG, "Invoker setTriggerBack replay failed", err)
                }
        } else if (method != null) {
            runCatching { method.invoke(impl, value) }
                .onFailure { err ->
                    module.log(Log.ERROR, TAG, "Reflection setTriggerBack replay failed", err)
                }
        }
    }

    private fun invokeThreshold(impl: Any) {
        val invoker = thresholdInvoker
        val method = thresholdMethod
        if (invoker != null) {
            runCatching { invoker.invoke(impl) }
                .onFailure { err ->
                    module.log(Log.ERROR, TAG, "Invoker onThresholdCrossed replay failed", err)
                }
        } else if (method != null) {
            runCatching { method.invoke(impl) }
                .onFailure { err ->
                    module.log(Log.ERROR, TAG, "Reflection onThresholdCrossed replay failed", err)
                }
        }
    }

    // Readiness signal for the UpSlide-side hook (both processes run as the
    // system uid): this process's pid in a global setting, validated against
    // /proc/<pid>/cmdline by the reader. Writing a file under /data/system
    // turned out unreliable from the SystemUI process, and the upslide app
    // cannot read secure settings, hence the global table.
    // At install time the Application may not exist yet (hooks install during
    // package loading), so the setting write is retried from the first recents
    // transition start, when a context is certainly available.
    private fun ensureReadySetting() {
        if (!readySettingWritten) writeReadySetting()
    }

    private fun writeReadySetting() {
        val ctx = currentApplicationContext()
        if (ctx == null) {
            module.log(Log.DEBUG, TAG, "Deferring SystemUI ready setting until Application is available")
            return
        }
        val result = runCatching {
            Settings.Global.putInt(
                ctx.contentResolver,
                UpslideEarlyBackFixHook.SYSUI_READY_SETTING_KEY,
                Process.myPid(),
            )
        }
        if (result.isSuccess) {
            readySettingWritten = true
            module.log(Log.DEBUG, TAG, "Wrote SystemUI early-back ready setting")
        } else {
            module.log(Log.WARN, TAG, "Failed to write SystemUI ready setting", result.exceptionOrNull())
        }
    }

    private fun clearReadySetting() {
        val cleared = runCatching {
            val ctx = currentApplicationContext() ?: return
            Settings.Global.putInt(
                ctx.contentResolver,
                UpslideEarlyBackFixHook.SYSUI_READY_SETTING_KEY,
                0,
            )
        }.getOrNull()
        if (cleared == true) readySettingWritten = false
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun currentApplicationContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        (at.getMethod("currentApplication").invoke(null) as? Application)?.applicationContext
    }.getOrNull()

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/UpslideEarlyBackSysUi"
        private const val FALLBACK_FLUSH_MS = 1500L
        private const val FALLBACK_FINISH_DELAY_MS = 80L
    }
}
