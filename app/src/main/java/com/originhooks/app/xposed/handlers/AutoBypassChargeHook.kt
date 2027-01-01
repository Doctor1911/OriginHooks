package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.database.ContentObserver
import android.os.BatteryManager
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.BypassScheduleRule
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Field
import java.util.Calendar
import kotlin.math.roundToInt

/**
 * Feature #31 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Auto Direct-Drive / Hardware Bypass Charging at Target Battery Level.
 *
 * Hooks `com.android.server.BatteryService.processValuesLocked(boolean)` inside `system_server`
 * so charging control is 100% automatic even when OriginHooks is closed or force-stopped, with
 * zero polling and zero foreground-service notifications.
 *
 * Hardware node on vivo / iQOO devices:
 * - `/sys/class/cms_class/disable_charge` (`1` = true hardware bypass / 0mA into battery,
 *   `0` = resume normal charging).
 * - Requires one-time DAC permission grant (`chown system:system` + `chmod 0664`, persisted via
 *   `/data/adb/service.d/originhooks_direct_drive.sh` from OriginHooks Settings UI).
 */
class AutoBypassChargeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var targetPercent: Int = 90
    @Volatile private var resumeDelta: Int = 3
    @Volatile private var cutoffMode: String = HookPreferences.BYPASS_MODE_DIRECT_DRIVE
    @Volatile private var normalFullAction: String = HookPreferences.NORMAL_FULL_KEEP
    @Volatile private var scheduleRules: List<BypassScheduleRule> = emptyList()
    @Volatile private var linkNativeSwitch: Boolean = true
    @Volatile private var linkNativeImmediate: Boolean = false
    @Volatile private var nativeSwitchTargetPercent: Int = 60
    @Volatile private var lastNativeTarget: Int = -1
    @Volatile private var lastNativeImmediate: Boolean? = null
    @Volatile private var activeFromNativeSwitch: Boolean = false
    @Volatile private var nativeSwitchObserverRegistered: Boolean = false
    @Volatile private var activeCutoffMode: String? = null
    @Volatile private var lastAppliedRuleKey: String? = null
    @Volatile private var lastAppliedTarget: Int = -1
    @Volatile private var lastObservedLevel: Int = -1
    @Volatile private var lastObservedPlugged: Boolean = false
    @Volatile private var healthInfoField: Field? = null
    @Volatile private var batteryServiceRef: Any? = null
    @Volatile private var scheduleReceiverRegistered: Boolean = false
    @Volatile private var configLoaded: Boolean = false
    @Volatile private var alarmSyncedOnce: Boolean = false
    @Volatile private var lastRawScheduleRules: String? = null
    @Volatile private var bypassSessionStartedElapsedMs: Long = 0L
    @Volatile private var lastPublishedBypassActive: Boolean? = null
    @Volatile private var tornDown: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())

    private data class ActivePolicy(
        val targetPercent: Int,
        val resumeDelta: Int,
        val mode: String,
        val matchedRule: String?,
    )

    private val scheduleReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            mainHandler.post {
                reloadConfig()
                evaluateFromSystemSnapshot()
                syncScheduleAlarm()
            }
        }
    }

    private val nativeSwitchObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (tornDown) return
            mainHandler.post {
                if (tornDown) return@post
                evaluateFromSystemSnapshot()
                // Follow-up re-assert in case iqoo.powersaving writes charger nodes asynchronously
                if (enabled && linkNativeSwitch && isNativeDirectChargeSwitchOn()) {
                    mainHandler.postDelayed({
                        if (!tornDown) evaluateFromSystemSnapshot()
                    }, 1_500L)
                }
            }
        }
    }

    fun install(classLoader: ClassLoader) {
        tornDown = false
        reloadConfig()
        hookBatteryService(classLoader)
        scheduleBootstrapRetry(attempt = 0, delayMs = 15_000L)
    }

    fun cleanupForHotReload() {
        tornDown = true
        lastNativeImmediate = null
        mainHandler.removeCallbacksAndMessages(null)
        lastWriteFailLogMs.clear()
        if (scheduleReceiverRegistered) {
            runCatching { getSystemContext()?.unregisterReceiver(scheduleReceiver) }
            scheduleReceiverRegistered = false
        }
        if (nativeSwitchObserverRegistered) {
            runCatching { getSystemContext()?.contentResolver?.unregisterContentObserver(nativeSwitchObserver) }
            nativeSwitchObserverRegistered = false
        }
    }

    private fun ensureNativeSwitchObserver(): Boolean {
        if (nativeSwitchObserverRegistered) return true
        val ctx = getSystemContext() ?: return false
        val ok = runCatching {
            val uri = Settings.Secure.getUriFor(SETTING_VIVO_DIRECT_CHARGE)
            ctx.contentResolver.registerContentObserver(uri, false, nativeSwitchObserver)
            true
        }.getOrDefault(false)
        if (ok) {
            nativeSwitchObserverRegistered = true
            module.log(Log.INFO, TAG, "Observing native Sạc nhánh switch ($SETTING_VIVO_DIRECT_CHARGE)")
        }
        return ok
    }

    @SuppressLint("PrivateApi")
    private fun isNativeDirectChargeSwitchOn(): Boolean {
        val ctx = getSystemContext()
        if (ctx != null) {
            val token = Binder.clearCallingIdentity()
            try {
                if (Settings.Secure.getInt(ctx.contentResolver, SETTING_VIVO_DIRECT_CHARGE, 0) == 1) {
                    return true
                }
            } catch (_: Throwable) {
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }
        // Legacy OriginOS 5 / game-only direct charge fallback
        return runCatching {
            val spCls = Class.forName("android.os.SystemProperties")
            val getM = spCls.getMethod("get", String::class.java, String::class.java)
            (getM.invoke(null, PROP_VIVO_GAME_BYPASS_FLAG, "0") as? String) == "1"
        }.getOrDefault(false)
    }

    private fun scheduleBootstrapRetry(attempt: Int, delayMs: Long) {
        mainHandler.postDelayed({
            if (tornDown) return@postDelayed
            reloadConfig()
            val nodePublished = publishNodeAccessState()
            val observerReady = ensureNativeSwitchObserver()
            val alarmSynced = syncScheduleAlarm()
            if (enabled) {
                evaluateFromSystemSnapshot()
            }
            val needsMoreRetry = !configLoaded || !nodePublished || !observerReady || (enabled && !alarmSynced)
            if (needsMoreRetry && attempt < BOOTSTRAP_RETRY_DELAYS_MS.size) {
                scheduleBootstrapRetry(attempt + 1, BOOTSTRAP_RETRY_DELAYS_MS[attempt])
            }
        }, delayMs)
    }

    fun exportState(out: MutableMap<String, Any>) {
        activeCutoffMode?.let { out["bypass_active_mode"] = it }
        out["bypass_last_level"] = lastObservedLevel
        out["bypass_last_plugged"] = lastObservedPlugged
        if (bypassSessionStartedElapsedMs > 0L) {
            out["bypass_session_started_ms"] = bypassSessionStartedElapsedMs
        }
    }

    fun restoreState(saved: Map<*, *>) {
        activeCutoffMode = saved["bypass_active_mode"] as? String
        lastObservedLevel = (saved["bypass_last_level"] as? Int) ?: -1
        lastObservedPlugged = (saved["bypass_last_plugged"] as? Boolean) ?: false
        bypassSessionStartedElapsedMs = (saved["bypass_session_started_ms"] as? Long) ?: 0L
        reloadConfig()
        mainHandler.post {
            publishNodeAccessState()
            ensureNativeSwitchObserver()
            evaluateFromSystemSnapshot()
            syncScheduleAlarm()
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BYPASS_TARGET_PERCENT ||
            key == HookPreferences.KEY_BYPASS_RESUME_DELTA ||
            key == HookPreferences.KEY_BYPASS_CUTOFF_MODE ||
            key == HookPreferences.KEY_BYPASS_NORMAL_FULL_ACTION ||
            key == HookPreferences.KEY_BYPASS_SCHEDULE_RULES ||
            key == HookPreferences.KEY_BYPASS_SCHEDULE_ENABLED ||
            key == HookPreferences.KEY_BYPASS_SCHEDULE_START_HOUR ||
            key == HookPreferences.KEY_BYPASS_SCHEDULE_END_HOUR ||
            key == HookPreferences.KEY_BYPASS_SCHEDULE_TARGET_PERCENT ||
            key == HookPreferences.KEY_BYPASS_SCHEDULE_MODE ||
            key == HookPreferences.KEY_BYPASS_NODE_RECHECK_TS ||
            key == HookPreferences.KEY_BYPASS_LINK_NATIVE_SWITCH ||
            key == HookPreferences.KEY_BYPASS_LINK_NATIVE_IMMEDIATE ||
            key == HookPreferences.KEY_BYPASS_LINK_NATIVE_TARGET
        ) {
            reloadConfig()
            mainHandler.post {
                publishNodeAccessState()
                ensureNativeSwitchObserver()
                evaluateFromSystemSnapshot()
                syncScheduleAlarm()
            }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            configLoaded = false
            enabled = false
            return
        }
        val allSize = runCatching { prefs.all.size }.getOrDefault(-1)
        val hasEnabledKey = runCatching { prefs.contains(enabledKey) }.getOrDefault(false)
        if (allSize > 0 || hasEnabledKey) {
            configLoaded = true
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        targetPercent = runCatching {
            prefs.getInt(HookPreferences.KEY_BYPASS_TARGET_PERCENT, 90)
        }.getOrDefault(90).coerceIn(20, 100)
        resumeDelta = runCatching {
            prefs.getInt(HookPreferences.KEY_BYPASS_RESUME_DELTA, 3)
        }.getOrDefault(3).coerceIn(1, 30)
        cutoffMode = runCatching {
            prefs.getString(HookPreferences.KEY_BYPASS_CUTOFF_MODE, HookPreferences.BYPASS_MODE_DIRECT_DRIVE)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.BYPASS_MODE_DIRECT_DRIVE }
        normalFullAction = runCatching {
            prefs.getString(HookPreferences.KEY_BYPASS_NORMAL_FULL_ACTION, HookPreferences.NORMAL_FULL_KEEP)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.NORMAL_FULL_KEEP }
        linkNativeSwitch = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BYPASS_LINK_NATIVE_SWITCH, true)
        }.getOrDefault(true)
        linkNativeImmediate = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BYPASS_LINK_NATIVE_IMMEDIATE, false)
        }.getOrDefault(false)
        nativeSwitchTargetPercent = runCatching {
            prefs.getInt(HookPreferences.KEY_BYPASS_LINK_NATIVE_TARGET, 60)
        }.getOrDefault(60).coerceIn(50, 70)

        val rawRules = runCatching {
            prefs.getString(HookPreferences.KEY_BYPASS_SCHEDULE_RULES, "")
        }.getOrNull().orEmpty()
        if (rawRules.isNotBlank()) {
            if (rawRules != lastRawScheduleRules) {
                scheduleRules = HookPreferences.parseBypassScheduleRules(rawRules)
                lastRawScheduleRules = rawRules
            }
        } else {
            lastRawScheduleRules = ""
            val legacyEnabled = runCatching {
                prefs.getBoolean(HookPreferences.KEY_BYPASS_SCHEDULE_ENABLED, false)
            }.getOrDefault(false)
            scheduleRules = if (legacyEnabled) {
                listOf(
                    BypassScheduleRule(
                        id = "legacy_1",
                        enabled = true,
                        startMinute = runCatching {
                            prefs.getInt(HookPreferences.KEY_BYPASS_SCHEDULE_START_HOUR, 0)
                        }.getOrDefault(0).coerceIn(0, 23) * 60,
                        endMinute = runCatching {
                            prefs.getInt(HookPreferences.KEY_BYPASS_SCHEDULE_END_HOUR, 6)
                        }.getOrDefault(6).coerceIn(0, 23) * 60,
                        targetPercent = runCatching {
                            prefs.getInt(HookPreferences.KEY_BYPASS_SCHEDULE_TARGET_PERCENT, 80)
                        }.getOrDefault(80).coerceIn(20, 100),
                        resumeDelta = resumeDelta,
                        mode = runCatching {
                            prefs.getString(HookPreferences.KEY_BYPASS_SCHEDULE_MODE, HookPreferences.BYPASS_MODE_INPUT_SUSPEND)
                        }.getOrNull().orEmpty().ifEmpty { HookPreferences.BYPASS_MODE_INPUT_SUSPEND },
                        normalFullAction = HookPreferences.NORMAL_FULL_KEEP,
                    ),
                )
            } else {
                emptyList()
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookBatteryService(cl: ClassLoader) {
        runCatching {
            val bsCls = Class.forName("com.android.server.BatteryService", false, cl)
            healthInfoField = findField(bsCls, "mHealthInfo")
            var hooked = 0
            for (m in bsCls.declaredMethods) {
                if (m.name == "processValuesLocked" && m.parameterCount == 1) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val bs = chain.thisObject
                            if (bs != null) {
                                batteryServiceRef = bs
                                evaluateFromBatteryService(bs)
                            }
                            res
                        }
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked BatteryService.processValuesLocked ($hooked methods)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "BatteryService hook failed: ${err.message}")
        }
    }

    private fun evaluateFromBatteryService(bs: Any) {
        val hi = runCatching { healthInfoField?.get(bs) }.getOrNull() ?: return
        val hiCls = hi.javaClass
        val level = runCatching { findField(hiCls, "batteryLevel")?.getInt(hi) }.getOrNull() ?: return
        val ac = runCatching { findField(hiCls, "chargerAcOnline")?.getBoolean(hi) }.getOrNull() == true
        val usb = runCatching { findField(hiCls, "chargerUsbOnline")?.getBoolean(hi) }.getOrNull() == true
        val wireless = runCatching { findField(hiCls, "chargerWirelessOnline")?.getBoolean(hi) }.getOrNull() == true
        val dock = runCatching { findField(hiCls, "chargerDockOnline")?.getBoolean(hi) }.getOrNull() == true
        val plugged = ac || usb || wireless || dock
        evaluateBypassState(level, plugged)
    }

    @Volatile private var lastPublishedNodeState: String? = null
    private val lastWriteFailLogMs = java.util.concurrent.ConcurrentHashMap<String, Long>()

    private fun publishNodeAccessState(): Boolean {
        val ctx = getSystemContext() ?: return false
        val dcFile = File(NODE_DISABLE_CHARGE)
        val dcExists = dcFile.exists()
        val dcWritable = dcExists && dcFile.canWrite()

        val suspendPath = findInputSuspendPath() ?: if (File(NODE_KEEP_CHG_SOC).exists()) NODE_KEEP_CHG_SOC else null
        val suspExists = suspendPath != null
        val suspWritable = suspendPath != null && File(suspendPath).canWrite()

        val state = when {
            !dcExists && !suspExists -> STATE_UNSUPPORTED
            (!dcExists || dcWritable) && (!suspExists || suspWritable) -> STATE_READY
            dcWritable || suspWritable -> STATE_PARTIAL
            else -> STATE_DENIED
        }
        if (state == lastPublishedNodeState) return true
        val token = Binder.clearCallingIdentity()
        return try {
            Settings.Global.putString(ctx.contentResolver, SETTING_NODE_STATE, state)
            lastPublishedNodeState = state
            true
        } catch (_: Throwable) {
            // ignore during early boot before SettingsProvider is ready
            false
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    @SuppressLint("PrivateApi")
    private fun getSystemContext(): Context? = runCatching {
        val atCls = Class.forName("android.app.ActivityThread")
        val cur = atCls.getDeclaredMethod("currentActivityThread").invoke(null)
        atCls.getDeclaredMethod("getSystemContext").invoke(cur) as? Context
    }.getOrNull()

    private fun resolveEffectivePolicy(
        rawTarget: Int,
        rawResumeDelta: Int,
        rawMode: String,
        rawNormalFullAction: String,
        matchedRule: String?,
    ): ActivePolicy {
        val delta = rawResumeDelta.coerceIn(1, 30)
        if (rawMode == HookPreferences.BYPASS_MODE_NORMAL) {
            return when (rawNormalFullAction) {
                HookPreferences.NORMAL_FULL_DIRECT -> ActivePolicy(
                    targetPercent = 100,
                    resumeDelta = delta,
                    mode = HookPreferences.BYPASS_MODE_DIRECT_DRIVE,
                    matchedRule = matchedRule,
                )
                HookPreferences.NORMAL_FULL_SUSPEND -> ActivePolicy(
                    targetPercent = 100,
                    resumeDelta = delta,
                    mode = HookPreferences.BYPASS_MODE_INPUT_SUSPEND,
                    matchedRule = matchedRule,
                )
                else -> ActivePolicy(
                    targetPercent = 100,
                    resumeDelta = delta,
                    mode = HookPreferences.BYPASS_MODE_NORMAL,
                    matchedRule = matchedRule,
                )
            }
        }
        return ActivePolicy(
            targetPercent = rawTarget.coerceIn(20, 100),
            resumeDelta = delta,
            mode = rawMode,
            matchedRule = matchedRule,
        )
    }

    private fun resolveActivePolicy(): ActivePolicy {
        val cal = Calendar.getInstance()
        val nowMinute = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val matched = findMatchingRule(scheduleRules, nowMinute)
        if (matched != null) {
            return resolveEffectivePolicy(
                rawTarget = matched.targetPercent,
                rawResumeDelta = matched.resumeDelta,
                rawMode = matched.mode,
                rawNormalFullAction = matched.normalFullAction,
                matchedRule = "${formatMinute(matched.startMinute)}-${formatMinute(matched.endMinute)}",
            )
        }
        return resolveEffectivePolicy(
            rawTarget = targetPercent,
            rawResumeDelta = resumeDelta,
            rawMode = cutoffMode,
            rawNormalFullAction = normalFullAction,
            matchedRule = null,
        )
    }

    /**
     * Schedules a single exact RTC_WAKEUP alarm at the soonest minute boundary across all enabled
     * schedule rules inside `system_server` so mode/target transitions fire on time even while
     * the device is in deep Doze sleep and OriginHooks app is completely closed.
     */
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun syncScheduleAlarm(): Boolean {
        val ctx = getSystemContext() ?: return false
        val am = runCatching {
            ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
        }.getOrNull() ?: return false
        val pi = runCatching {
            PendingIntent.getBroadcast(
                ctx,
                SCHEDULE_ALARM_REQ_CODE,
                Intent(ACTION_SCHEDULE_TICK).setPackage(ctx.packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }.getOrNull() ?: return false

        val boundaryMinutes = scheduleRules
            .asSequence()
            .filter { it.enabled && it.startMinute != it.endMinute }
            .flatMap { sequenceOf(it.startMinute, it.endMinute) }
            .distinct()
            .toList()

        if (!enabled || boundaryMinutes.isEmpty()) {
            runCatching { am.cancel(pi) }
            if (configLoaded) alarmSyncedOnce = true
            return configLoaded
        }

        if (!scheduleReceiverRegistered) {
            val registered = runCatching {
                val filter = IntentFilter().apply {
                    addAction(ACTION_SCHEDULE_TICK)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
                ctx.registerReceiver(scheduleReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                true
            }.getOrDefault(false)
            if (registered) {
                scheduleReceiverRegistered = true
            }
        }

        val now = System.currentTimeMillis()
        val nextTrigger = computeNextBoundaryMillis(now, boundaryMinutes) ?: return false
        return runCatching {
            am.cancel(pi)
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger, pi)
            alarmSyncedOnce = true
            module.log(
                Log.INFO,
                TAG,
                "Scheduled bypass alarm (${boundaryMinutes.size} boundaries) in ${(nextTrigger - now) / 1000L}s",
            )
            true
        }.onFailure { err ->
            val fallbackOk = runCatching {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger, pi)
                alarmSyncedOnce = true
                true
            }.getOrDefault(false)
            module.log(Log.WARN, TAG, "Exact alarm fallback (ok=$fallbackOk): ${err.message}")
        }.getOrDefault(alarmSyncedOnce)
    }

    @SuppressLint("PrivateApi")
    private fun evaluateFromSystemSnapshot() {
        val bs = batteryServiceRef
        if (bs != null) {
            evaluateFromBatteryService(bs)
            return
        }
        val ctx = getSystemContext()
        if (ctx != null) {
            val sticky = runCatching {
                ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            }.getOrNull()
            if (sticky != null) {
                val rawLevel = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val rawScale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                val plugged = sticky.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
                if (rawLevel >= 0) {
                    val pct = ((rawLevel * 100f) / rawScale).roundToInt().coerceIn(0, 100)
                    evaluateBypassState(pct, plugged)
                    return
                }
            }
        }
        if (lastObservedLevel >= 0) {
            evaluateBypassState(lastObservedLevel, lastObservedPlugged)
        }
    }

    private fun evaluateBypassState(level: Int, plugged: Boolean) {
        val wasActive = activeCutoffMode != null
        try {
            evaluateBypassStateInternal(level, plugged)
        } finally {
            syncBypassImpactAndFlag(wasActive)
        }
    }

    private fun syncBypassImpactAndFlag(wasActive: Boolean) {
        val nowActive = activeCutoffMode != null
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (!wasActive && nowActive) {
            bypassSessionStartedElapsedMs = nowElapsed
            HookImpactReporter.record(
                metricKey = ImpactMetric.BYPASS_SESSIONS.key,
                urgent = true,
            )
        } else if (wasActive && nowActive) {
            val started = bypassSessionStartedElapsedMs
            if (started <= 0L) {
                bypassSessionStartedElapsedMs = nowElapsed
            } else {
                val elapsedMs = nowElapsed - started
                if (elapsedMs >= 60_000L) {
                    val wholeMins = (elapsedMs / 60_000L).coerceAtMost(240L)
                    bypassSessionStartedElapsedMs = started + wholeMins * 60_000L
                    HookImpactReporter.record(
                        metricKey = ImpactMetric.BYPASS_MINUTES.key,
                        delta = wholeMins,
                    )
                }
            }
        } else if (wasActive && !nowActive) {
            val started = bypassSessionStartedElapsedMs
            if (started > 0L) {
                val elapsedMs = nowElapsed - started
                val wholeMins = (elapsedMs / 60_000L).coerceAtMost(240L)
                if (wholeMins > 0L) {
                    HookImpactReporter.record(
                        metricKey = ImpactMetric.BYPASS_MINUTES.key,
                        delta = wholeMins,
                        urgent = true,
                    )
                }
            }
            bypassSessionStartedElapsedMs = 0L
        }
        publishBypassActiveFlag(nowActive)
    }

    private fun publishBypassActiveFlag(active: Boolean) {
        if (lastPublishedBypassActive == active) return
        val ctx = getSystemContext() ?: return
        val token = Binder.clearCallingIdentity()
        try {
            Settings.Global.putString(ctx.contentResolver, SETTING_BYPASS_ACTIVE, if (active) "1" else "0")
            lastPublishedBypassActive = active
        } catch (_: Throwable) {
            // ignore during early boot
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun evaluateBypassStateInternal(level: Int, plugged: Boolean) {
        // Always refresh from RemotePreferences (in-memory map) so targetPercent / rules
        // can never stay stale if an IPC preference-change callback is missed after Hot Reload.
        reloadConfig()
        if (enabled && !alarmSyncedOnce && scheduleRules.any { it.enabled && it.startMinute != it.endMinute }) {
            mainHandler.post { if (!tornDown && !alarmSyncedOnce) syncScheduleAlarm() }
        }
        lastObservedLevel = level
        lastObservedPlugged = plugged
        publishNodeAccessState()
        if (!nativeSwitchObserverRegistered) {
            ensureNativeSwitchObserver()
        }

        val policy = resolveActivePolicy()
        val target = policy.targetPercent.coerceIn(20, 100)
        val resumeAt = (target - policy.resumeDelta.coerceIn(1, 30)).coerceAtLeast(15)
        val desired = policy.mode
        val currentRuleKey = policy.matchedRule ?: "default"
        val isInputSuspendActive = activeCutoffMode == HookPreferences.BYPASS_MODE_INPUT_SUSPEND

        // Always restore normal charging if disabled or at critical battery floor (<= 15%).
        if (!enabled || level <= 15) {
            if (activeCutoffMode != null || activeFromNativeSwitch || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                activeFromNativeSwitch = false
                lastNativeTarget = -1
                lastNativeImmediate = null
                module.log(
                    Log.INFO,
                    TAG,
                    "Cutoff OFF (enabled=$enabled level=$level% mode=$desired rule=$currentRuleKey)",
                )
            }
            lastAppliedRuleKey = currentRuleKey
            lastAppliedTarget = target
            return
        }

        // Native OriginOS "Sạc nhánh" switch hook (Quick Settings tile & GameCube sidebar):
        // - Immediate mode: cut charging immediately via hardware Direct Drive (disable_charge=1)
        //   at any battery level > 15%.
        // - Threshold mode: charge up to nativeSwitchTargetPercent (50-70%) then hold via Direct Drive,
        //   overriding stock iqoo.powersaving and auto-pausing Charge Boost.
        val nativeSwitchOn = linkNativeSwitch && isNativeDirectChargeSwitchOn()
        if (nativeSwitchOn && plugged) {
            val immediate = linkNativeImmediate
            val nativeTarget = nativeSwitchTargetPercent.coerceIn(50, 70)
            val nativeResumeAt = (nativeTarget - policy.resumeDelta.coerceIn(1, 30)).coerceAtLeast(15)

            if (immediate) {
                lastNativeImmediate = true
                lastNativeTarget = nativeTarget
                val needsReapply = activeCutoffMode != HookPreferences.BYPASS_MODE_DIRECT_DRIVE ||
                    !activeFromNativeSwitch ||
                    readNodeInt(NODE_DISABLE_CHARGE) != 1 ||
                    isInputSuspendNodeActive()
                if (needsReapply) {
                    writeInputSuspendNode(false)
                    if (writeNode(NODE_DISABLE_CHARGE, "1")) {
                        activeCutoffMode = HookPreferences.BYPASS_MODE_DIRECT_DRIVE
                        activeFromNativeSwitch = true
                        module.log(
                            Log.INFO,
                            TAG,
                            "Direct Drive ON immediately via native Sạc nhánh switch at $level%",
                        )
                    }
                }
                lastAppliedRuleKey = currentRuleKey
                lastAppliedTarget = target
                return
            }

            // If user switched live from Immediate -> Threshold mode (or raised nativeTarget above level),
            // release bypass so battery can charge up to nativeTarget.
            if (activeFromNativeSwitch && level < nativeTarget &&
                (lastNativeImmediate == true || (lastNativeTarget in 50..70 && nativeTarget > lastNativeTarget))
            ) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                activeFromNativeSwitch = false
                module.log(
                    Log.INFO,
                    TAG,
                    "Native Sạc nhánh threshold mode ($lastNativeTarget% -> $nativeTarget%) at $level% -> resuming charge",
                )
            }
            lastNativeImmediate = false
            lastNativeTarget = nativeTarget

            if (level >= nativeTarget) {
                val needsReapply = activeCutoffMode != HookPreferences.BYPASS_MODE_DIRECT_DRIVE ||
                    !activeFromNativeSwitch ||
                    readNodeInt(NODE_DISABLE_CHARGE) != 1 ||
                    isInputSuspendNodeActive()
                if (needsReapply) {
                    writeInputSuspendNode(false)
                    if (writeNode(NODE_DISABLE_CHARGE, "1")) {
                        activeCutoffMode = HookPreferences.BYPASS_MODE_DIRECT_DRIVE
                        activeFromNativeSwitch = true
                        module.log(
                            Log.INFO,
                            TAG,
                            "Direct Drive ON via native Sạc nhánh switch at $level% (target=$nativeTarget%)",
                        )
                    }
                }
            } else if (!activeFromNativeSwitch || level <= nativeResumeAt) {
                // Below target: keep charging enabled until reaching nativeTarget (overrides stock iqoo.powersaving)
                if (activeCutoffMode != null || activeFromNativeSwitch || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                    clearAllCutoffNodes()
                    activeCutoffMode = null
                    activeFromNativeSwitch = false
                    module.log(
                        Log.INFO,
                        TAG,
                        "Native Sạc nhánh charging $level% -> $nativeTarget% (resumeAt=$nativeResumeAt%)",
                    )
                }
            } else {
                // Hysteresis band (nativeResumeAt < level < nativeTarget): maintain Direct Drive
                if (readNodeInt(NODE_DISABLE_CHARGE) != 1 || isInputSuspendNodeActive()) {
                    writeInputSuspendNode(false)
                    writeNode(NODE_DISABLE_CHARGE, "1")
                }
            }
            lastAppliedRuleKey = currentRuleKey
            lastAppliedTarget = target
            return
        } else if (activeFromNativeSwitch || lastNativeTarget != -1 || lastNativeImmediate != null) {
            // Native switch was just turned OFF (or unplugged) -> release manual override immediately
            // if current battery is below the auto-bypass target or in Normal Charging mode.
            val wasNativeActive = activeFromNativeSwitch
            activeFromNativeSwitch = false
            lastNativeTarget = -1
            lastNativeImmediate = null
            if (wasNativeActive && (!plugged || desired == HookPreferences.BYPASS_MODE_NORMAL || level < target)) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(
                    Log.INFO,
                    TAG,
                    "Native Sạc nhánh OFF at $level% (plugged=$plugged target=$target%) -> released",
                )
            }
        }

        if (desired == HookPreferences.BYPASS_MODE_NORMAL) {
            if (activeCutoffMode != null || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(
                    Log.INFO,
                    TAG,
                    "Cutoff OFF (enabled=$enabled level=$level% mode=$desired rule=$currentRuleKey)",
                )
            }
            lastAppliedRuleKey = currentRuleKey
            lastAppliedTarget = target
            return
        }

        // If we just transitioned to a different rule whose target is higher than both the previous
        // rule's target and current battery level, release any active cutoff so battery can charge up.
        if (lastAppliedRuleKey != null && currentRuleKey != lastAppliedRuleKey) {
            if (activeCutoffMode != null && level < target && target > lastAppliedTarget) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(
                    Log.INFO,
                    TAG,
                    "Rule switched ($lastAppliedRuleKey -> $currentRuleKey): releasing cutoff to charge $level% -> $target%",
                )
            }
        }
        lastAppliedRuleKey = currentRuleKey
        lastAppliedTarget = target

        // In input_suspend mode, charger input is cut so Android reports plugged=false while active;
        // keep input_suspend active until level drops to resumeAt (or user switches mode / disables).
        if (!plugged && !isInputSuspendActive) {
            if (activeCutoffMode != null || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(Log.INFO, TAG, "Cutoff OFF (unplugged at $level%)")
            }
            return
        }

        if (level >= target) {
            val needsReapply = activeCutoffMode != desired ||
                (desired == HookPreferences.BYPASS_MODE_DIRECT_DRIVE && readNodeInt(NODE_DISABLE_CHARGE) != 1) ||
                (desired == HookPreferences.BYPASS_MODE_INPUT_SUSPEND && !isInputSuspendNodeActive())
            if (needsReapply) {
                if (desired == HookPreferences.BYPASS_MODE_INPUT_SUSPEND) {
                    writeNode(NODE_DISABLE_CHARGE, "0")
                    if (writeInputSuspendNode(true)) {
                        activeCutoffMode = desired
                        module.log(
                            Log.INFO,
                            TAG,
                            "Input Suspend ON at $level% (target=$target%, rule=${policy.matchedRule ?: "default"}, node=${activeInputSuspendNodeDesc()})",
                        )
                    }
                } else {
                    writeInputSuspendNode(false)
                    if (writeNode(NODE_DISABLE_CHARGE, "1")) {
                        activeCutoffMode = desired
                        module.log(
                            Log.INFO,
                            TAG,
                            "Direct Drive ON at $level% (target=$target%, rule=${policy.matchedRule ?: "default"})",
                        )
                    }
                }
            }
        } else if (level <= resumeAt) {
            if (activeCutoffMode != null || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(
                    Log.INFO,
                    TAG,
                    "Cutoff OFF — resuming charge at $level% (resumeAt=$resumeAt%, rule=${policy.matchedRule ?: "default"})",
                )
            }
        } else if (activeCutoffMode != null && activeCutoffMode != desired) {
            // Mode changed live (by user or schedule boundary) while cutoff was already active
            if (desired == HookPreferences.BYPASS_MODE_INPUT_SUSPEND) {
                writeNode(NODE_DISABLE_CHARGE, "0")
                if (writeInputSuspendNode(true)) {
                    activeCutoffMode = desired
                    module.log(
                        Log.INFO,
                        TAG,
                        "Switched live to Input Suspend at $level% (rule=${policy.matchedRule ?: "default"}, node=${activeInputSuspendNodeDesc()})",
                    )
                }
            } else {
                writeInputSuspendNode(false)
                if (writeNode(NODE_DISABLE_CHARGE, "1")) {
                    activeCutoffMode = desired
                    module.log(Log.INFO, TAG, "Switched live to Direct Drive at $level% (rule=${policy.matchedRule ?: "default"})")
                }
            }
        }
    }

    private fun clearAllCutoffNodes() {
        writeNode(NODE_DISABLE_CHARGE, "0")
        writeInputSuspendNode(false)
    }

    private fun findInputSuspendPath(): String? =
        INPUT_SUSPEND_NODES.firstOrNull { File(it).exists() }

    private fun activeInputSuspendNodeDesc(): String =
        findInputSuspendPath() ?: if (File(NODE_KEEP_CHG_SOC).exists()) NODE_KEEP_CHG_SOC else "none"

    private fun isInputSuspendNodeActive(): Boolean {
        val stdPath = findInputSuspendPath()
        if (stdPath != null && readNodeInt(stdPath) == 1) return true
        val keepSoc = readNodeInt(NODE_KEEP_CHG_SOC)
        return keepSoc in 1..99
    }

    private fun writeInputSuspendNode(suspend: Boolean): Boolean {
        val stdPath = findInputSuspendPath()
        if (stdPath != null) {
            return writeNode(stdPath, if (suspend) "1" else "0")
        }
        // vivo/iQOO cms_v5 (OriginOS 5 & 6): /sys/class/cms_class/keep_chg_soc triggers
        // vfcs_cms_usbin_cutoff(chip, 1) (ibus_suspend=1) whenever current_soc > keep_chg_soc,
        // and clears voter 0 (resuming charging) when written with 100.
        if (File(NODE_KEEP_CHG_SOC).exists()) {
            return writeNode(NODE_KEEP_CHG_SOC, if (suspend) "15" else "100")
        }
        if (suspend) {
            module.log(Log.WARN, TAG, "No input_suspend or keep_chg_soc node found on this device")
        }
        return false
    }

    private fun readNodeInt(path: String): Int {
        return runCatching {
            val f = File(path)
            if (!f.exists()) return -1
            f.readText().trim().toIntOrNull() ?: -1
        }.getOrDefault(-1)
    }

    private fun writeNode(path: String, value: String): Boolean {
        val f = File(path)
        if (!f.exists()) return false
        return runCatching {
            FileOutputStream(f).use { out ->
                out.write(value.toByteArray())
                out.flush()
            }
            lastWriteFailLogMs.remove(path)
            true
        }.onFailure { err ->
            val now = android.os.SystemClock.elapsedRealtime()
            val prevLog = lastWriteFailLogMs[path] ?: 0L
            if (prevLog == 0L || now - prevLog >= WRITE_FAIL_LOG_COOLDOWN_MS) {
                lastWriteFailLogMs[path] = now
                lastPublishedNodeState = null
                publishNodeAccessState()
                module.log(Log.WARN, TAG, "Cannot write $path (grant su permission in OriginHooks UI): ${err.message}")
            }
        }.getOrDefault(false)
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/AutoBypass"
        private const val ACTION_SCHEDULE_TICK = "io.github.doctor1911.originhooks.ACTION_BYPASS_SCHEDULE_TICK"
        private const val SCHEDULE_ALARM_REQ_CODE = 3106
        private const val WRITE_FAIL_LOG_COOLDOWN_MS = 15 * 60 * 1000L
        private const val SETTING_VIVO_DIRECT_CHARGE = "settings_battery_charge_director"
        private const val PROP_VIVO_GAME_BYPASS_FLAG = "persist.vivo.game_bypass_charge_flag"
        private val BOOTSTRAP_RETRY_DELAYS_MS = longArrayOf(20_000L, 40_000L, 60_000L)
        const val SETTING_NODE_STATE = "originhooks_bypass_node_state"
        const val SETTING_BYPASS_ACTIVE = "originhooks_bypass_active"
        const val STATE_READY = "ready"
        const val STATE_PARTIAL = "partial"
        const val STATE_DENIED = "denied"
        const val STATE_UNSUPPORTED = "unsupported"
        const val NODE_DISABLE_CHARGE = "/sys/class/cms_class/disable_charge"
        const val NODE_KEEP_CHG_SOC = "/sys/class/cms_class/keep_chg_soc"
        val INPUT_SUSPEND_NODES = listOf(
            "/sys/class/qcom-battery/input_suspend",
            "/sys/class/power_supply/battery/input_suspend",
            "/sys/class/cms_class/input_suspend",
            "/sys/class/power_supply/usb/input_suspend",
        )

        fun formatMinute(minuteOfDay: Int): String {
            val m = minuteOfDay.coerceIn(0, 1439)
            val hh = (m / 60).toString().padStart(2, '0')
            val mm = (m % 60).toString().padStart(2, '0')
            return "$hh:$mm"
        }

        fun isMinuteInWindow(currentMinute: Int, startMinute: Int, endMinute: Int): Boolean {
            val cur = currentMinute.coerceIn(0, 1439)
            val s = startMinute.coerceIn(0, 1439)
            val e = endMinute.coerceIn(0, 1439)
            return when {
                s == e -> true
                s < e -> cur in s until e
                else -> cur >= s || cur < e
            }
        }

        private fun toIntervals(startMinute: Int, endMinute: Int): List<IntRange> {
            val s = startMinute.coerceIn(0, 1439)
            val e = endMinute.coerceIn(0, 1439)
            return when {
                s == e -> listOf(0 until 1440)
                s < e -> listOf(s until e)
                else -> listOf(s until 1440, 0 until e)
            }
        }

        fun windowsOverlap(startA: Int, endA: Int, startB: Int, endB: Int): Boolean {
            val a = toIntervals(startA, endA)
            val b = toIntervals(startB, endB)
            return a.any { ra -> b.any { rb -> ra.first <= rb.last && rb.first <= ra.last } }
        }

        fun findMatchingRule(rules: List<BypassScheduleRule>, currentMinute: Int): BypassScheduleRule? =
            rules.firstOrNull { it.enabled && isMinuteInWindow(currentMinute, it.startMinute, it.endMinute) }

        internal fun computeNextBoundaryMillis(nowMillis: Long, minutesOfDay: List<Int>): Long? {
            if (minutesOfDay.isEmpty()) return null
            var best = Long.MAX_VALUE
            for (minuteOfDay in minutesOfDay) {
                val m = minuteOfDay.coerceIn(0, 1439)
                val cal = Calendar.getInstance().apply {
                    timeInMillis = nowMillis
                    set(Calendar.HOUR_OF_DAY, m / 60)
                    set(Calendar.MINUTE, m % 60)
                    set(Calendar.SECOND, 2)
                    set(Calendar.MILLISECOND, 0)
                }
                if (cal.timeInMillis <= nowMillis + 1_000L) {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                }
                if (cal.timeInMillis < best) {
                    best = cal.timeInMillis
                }
            }
            return if (best == Long.MAX_VALUE) null else best
        }
    }
}
