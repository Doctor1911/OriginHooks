package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.ViewGroup
import android.view.Window
import android.widget.Button
import android.widget.LinearLayout
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Feature #10 (com.google.android.gms side): Clean Kotlin port of FCMFix's ReconnectManagerFix.
 *
 * Dynamically discovers the GMS HeartbeatChimeraAlarm timer class at runtime without writing
 * brittle config files into GMS storage:
 *  - Locks GCM_HB_ALARM (heartbeat) and GCM_CONN_ALARM (reconnect) intervals when configured.
 *  - Schedules a lightweight watchdog (single daemon executor thread) to broadcast GCM_RECONNECT
 *    if the alarm timestamp drifts more than 60s overdue.
 *  - Marks timer.toString() with "[OriginHooks locked]" for easy verification in *#*#426#*#*.
 *  - Adds a RECONNECT button to GcmChimeraDiagnostics.
 */
class FcmFixGmsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FCM_FIX)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var gmsContext: Context? = null
    @Volatile private var alarmOuterField: Field? = null
    @Volatile private var alarmTypeStringField: Field? = null
    @Volatile private var timerHookInstalled: Boolean = false
    @Volatile private var watchdogExecutor: ScheduledExecutorService? = null

    private fun getOrCreateWatchdogExecutor(): ScheduledExecutorService? {
        if (cleanedUp) return null
        watchdogExecutor?.takeIf { !it.isShutdown }?.let { return it }
        return synchronized(this) {
            if (cleanedUp) return@synchronized null
            watchdogExecutor?.takeIf { !it.isShutdown } ?: Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "OriginHooks-FcmWatchdog").apply { isDaemon = true }
            }.also { watchdogExecutor = it }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader, processName: String) {
        cleanedUp = false
        hookGcmDiagnosticsButton(classLoader)
        hookGcmServiceAndTimer(classLoader, processName)
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        gmsContext = null
        synchronized(this) {
            runCatching { watchdogExecutor?.shutdownNow() }
            watchdogExecutor = null
        }
    }

    private fun isGmsFixActive(): Boolean = runCatching {
        if (cleanedUp) return false
        val prefs = prefsProvider() ?: return false
        prefs.getBoolean(enabledKey, false) &&
            prefs.getBoolean(HookPreferences.KEY_FCM_GMS_FIX, false)
    }.getOrDefault(false)

    private fun getHeartbeatMs(): Long = runCatching {
        val sec = prefsProvider()?.getInt(HookPreferences.KEY_FCM_HEARTBEAT_SEC, 0) ?: 0
        if (sec > 0) sec * 1000L else 0L
    }.getOrDefault(0L)

    private fun getReconnectMs(): Long = runCatching {
        val sec = prefsProvider()?.getInt(HookPreferences.KEY_FCM_RECONNECT_SEC, 0) ?: 0
        if (sec > 0) sec * 1000L else 0L
    }.getOrDefault(0L)

    private fun hookGcmServiceAndTimer(classLoader: ClassLoader, processName: String) {
        runCatching {
            val gcmServiceCls = runCatching {
                Class.forName("com.google.android.gms.gcm.GcmChimeraService", false, classLoader)
            }.getOrNull()

            if (gcmServiceCls != null) {
                val onCreate = gcmServiceCls.getDeclaredMethod("onCreate")
                module.hook(onCreate)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (cleanedUp) return@intercept res
                        val ctx = (chain.thisObject as? Context)?.applicationContext
                            ?: (chain.thisObject as? Context)
                        if (ctx != null) {
                            gmsContext = ctx
                        }
                        if (!timerHookInstalled) {
                            discoverAndHookTimer(classLoader)
                        }
                        res
                    }
                module.log(Log.INFO, TAG, "Hooked GcmChimeraService.onCreate in $processName")
            }

            // Also attempt discovery immediately if HeartbeatChimeraAlarm is already present
            if (!timerHookInstalled) {
                discoverAndHookTimer(classLoader)
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "GcmChimeraService hook skipped in $processName: ${err.message}")
        }
    }

    @Synchronized
    private fun discoverAndHookTimer(classLoader: ClassLoader) {
        if (timerHookInstalled) return
        val hbAlarmCls = runCatching {
            Class.forName(
                "com.google.android.gms.gcm.connection.HeartbeatChimeraAlarm",
                false,
                classLoader,
            )
        }.getOrNull() ?: return

        val ctor = hbAlarmCls.constructors.firstOrNull { it.parameterTypes.size >= 4 } ?: return
        var timerCls: Class<*> = ctor.parameterTypes[3]
        if (timerCls.declaredMethods.isEmpty() && timerCls.superclass != null) {
            timerCls = timerCls.superclass!!
        }

        val setTimeoutMethod: Method = timerCls.declaredMethods.firstOrNull { m ->
            m.parameterTypes.size == 1 &&
                m.parameterTypes[0] == Long::class.javaPrimitiveType &&
                Modifier.isPublic(m.modifiers) &&
                Modifier.isFinal(m.modifiers)
        } ?: run {
            module.log(Log.WARN, TAG, "Timer setTimeout(long) method not found on ${timerCls.name}")
            return
        }

        // Find the public final wrapper field holding the alarm tag string ("GCM_HB_ALARM" / "GCM_CONN_ALARM")
        val outerField: Field? = timerCls.declaredFields.firstOrNull { f ->
            Modifier.isPublic(f.modifiers) &&
                Modifier.isFinal(f.modifiers) &&
                findAlarmWrapperCtor(f.type) != null
        }?.apply { isAccessible = true }

        alarmOuterField = outerField

        // Hook wrapper constructor to identify the exact private final String tag field cleanly
        if (outerField != null) {
            val wrapperType = outerField.type
            val wrapperCtor = findAlarmWrapperCtor(wrapperType)
            if (wrapperCtor != null) {
                module.hook(wrapperCtor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (alarmTypeStringField == null) {
                            val tagArg = chain.getArg(2) as? String
                            if (tagArg != null) {
                                val targetObj = chain.thisObject
                                val match = wrapperType.declaredFields.firstOrNull { sf ->
                                    sf.type == String::class.java &&
                                        Modifier.isFinal(sf.modifiers) &&
                                        runCatching {
                                            sf.isAccessible = true
                                            sf.get(targetObj) == tagArg
                                        }.getOrDefault(false)
                                }
                                if (match != null) {
                                    alarmTypeStringField = match
                                    module.log(
                                        Log.INFO,
                                        TAG,
                                        "Resolved GMS alarm tag field: ${outerField.name}.${match.name}",
                                    )
                                }
                            }
                        }
                        res
                    }
            }
        }

        // Hook toString() so *#*#426#*#* diagnostics confirms active lock
        runCatching {
            val toStringMethod = timerCls.getDeclaredMethod("toString")
            module.hook(toStringMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val original = chain.proceed()
                    if (!isGmsFixActive()) return@intercept original
                    val alarmType = resolveAlarmType(chain.thisObject)
                    if (alarmType == ALARM_HEARTBEAT || alarmType == ALARM_RECONNECT) {
                        if (getHeartbeatMs() > 1000L || getReconnectMs() > 1000L) {
                            return@intercept "${original ?: ""} [OriginHooks locked]"
                        }
                    }
                    original
                }
        }

        val longFields = timerCls.declaredFields
            .filter { it.type == Long::class.javaPrimitiveType }
            .onEach { it.isAccessible = true }

        // Hook setTimeout(long)
        module.hook(setTimeoutMethod)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (!isGmsFixActive()) {
                    return@intercept chain.proceed()
                }
                val alarmType = resolveAlarmType(chain.thisObject)
                var timeoutMs = (chain.getArg(0) as? Long) ?: 0L
                var overrideTimeout = false

                if (alarmType == ALARM_HEARTBEAT) {
                    val hbMs = getHeartbeatMs()
                    if (hbMs > 1000L) {
                        timeoutMs = hbMs
                        overrideTimeout = true
                    }
                } else if (alarmType == ALARM_RECONNECT) {
                    val reconnMs = getReconnectMs()
                    if (reconnMs > 1000L) {
                        timeoutMs = reconnMs
                        overrideTimeout = true
                    }
                }

                val result = if (overrideTimeout) {
                    chain.proceed(arrayOf(timeoutMs))
                } else {
                    chain.proceed()
                }

                // Schedule stale-alarm watchdog for heartbeat / reconnect timers
                if ((alarmType == ALARM_HEARTBEAT || alarmType == ALARM_RECONNECT) && timeoutMs > 0L) {
                    val timerObj = chain.thisObject
                    val triggerField = pickLatestTimestampField(timerObj, longFields)
                    if (triggerField != null) {
                        val delayMs = (timeoutMs + 5_000L).coerceAtMost(30 * 60_000L)
                        runCatching {
                            getOrCreateWatchdogExecutor()?.schedule(
                                {
                                    runCatching {
                                        if (cleanedUp || !isGmsFixActive()) return@runCatching
                                        val triggerAt = triggerField.getLong(timerObj)
                                        if (triggerAt != 0L && triggerAt - SystemClock.elapsedRealtime() < -60_000L) {
                                            gmsContext?.sendBroadcast(
                                                Intent(FcmFixSystemHook.ACTION_GCM_RECONNECT),
                                            )
                                            module.log(
                                                Log.INFO,
                                                TAG,
                                                "Stale $alarmType detected; sent GCM_RECONNECT",
                                            )
                                        }
                                    }
                                },
                                delayMs,
                                TimeUnit.MILLISECONDS,
                            )
                        }
                    }
                }

                result
            }

        timerHookInstalled = true
        module.log(
            Log.INFO,
            TAG,
            "Installed GMS ReconnectManagerFix on ${timerCls.name}.${setTimeoutMethod.name}(long)",
        )
    }

    private fun findAlarmWrapperCtor(cls: Class<*>): Constructor<*>? {
        var best: Constructor<*>? = null
        for (c in cls.constructors) {
            val p = c.parameterTypes
            if (p.size >= 3 &&
                p[0] == Context::class.java &&
                p[1] == Int::class.javaPrimitiveType &&
                p[2] == String::class.java
            ) {
                if (best == null || p.size > best.parameterTypes.size) {
                    best = c
                }
            }
        }
        return best
    }

    private fun resolveAlarmType(timerObj: Any?): String? {
        if (timerObj == null) return null
        val outer = alarmOuterField ?: return null
        val wrapperObj = runCatching { outer.get(timerObj) }.getOrNull() ?: return null

        val cachedInner = alarmTypeStringField
        if (cachedInner != null) {
            return runCatching { cachedInner.get(wrapperObj) as? String }.getOrNull()
        }

        // Dynamic fallback if wrapper was constructed before our hook attached
        for (field in wrapperObj.javaClass.declaredFields) {
            if (field.type != String::class.java) continue
            runCatching {
                field.isAccessible = true
                val value = field.get(wrapperObj) as? String
                if (value == ALARM_HEARTBEAT || value == ALARM_RECONNECT || value?.startsWith("GCM_") == true) {
                    alarmTypeStringField = field
                    return value
                }
            }
        }
        return null
    }

    private fun pickLatestTimestampField(timerObj: Any?, fields: List<Field>): Field? {
        if (timerObj == null || fields.isEmpty()) return null
        var best: Field? = null
        var bestVal = Long.MIN_VALUE
        for (field in fields) {
            val v = runCatching { field.getLong(timerObj) }.getOrNull() ?: continue
            if (best == null || v > bestVal) {
                best = field
                bestVal = v
            }
        }
        return best
    }

    private fun hookGcmDiagnosticsButton(classLoader: ClassLoader) {
        runCatching {
            val diagCls = Class.forName(
                "com.google.android.gms.gcm.GcmChimeraDiagnostics",
                false,
                classLoader,
            )
            val onCreate = diagCls.getDeclaredMethod("onCreate", Bundle::class.java)
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!isGmsFixActive()) return@intercept res
                    runCatching {
                        val activity = chain.thisObject ?: return@runCatching
                        val getWindow = activity.javaClass.getMethod("getWindow")
                        val window = getWindow.invoke(activity) as? Window ?: return@runCatching
                        val content = window.decorView.findViewById<ViewGroup>(android.R.id.content)
                        val root = (content?.getChildAt(0) as? ViewGroup)?.getChildAt(0) as? LinearLayout
                            ?: return@runCatching
                        val ctx = activity as? Context ?: return@runCatching
                        val reconnectBtn = Button(ctx).apply {
                            text = "RECONNECT (OriginHooks)"
                            setOnClickListener {
                                ctx.sendBroadcast(Intent(FcmFixSystemHook.ACTION_GCM_RECONNECT))
                            }
                        }
                        root.addView(reconnectBtn)
                    }
                    res
                }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/FcmGms"
        private const val ALARM_HEARTBEAT = "GCM_HB_ALARM"
        private const val ALARM_RECONNECT = "GCM_CONN_ALARM"
    }
}
