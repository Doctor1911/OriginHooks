package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.BypassScheduleRule
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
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
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var targetPercent: Int = 90
    @Volatile private var resumeDelta: Int = 3
    @Volatile private var cutoffMode: String = HookPreferences.BYPASS_MODE_DIRECT_DRIVE
    @Volatile private var normalFullAction: String = HookPreferences.NORMAL_FULL_KEEP
    @Volatile private var scheduleRules: List<BypassScheduleRule> = emptyList()
    @Volatile private var activeCutoffMode: String? = null
    @Volatile private var lastAppliedRuleKey: String? = null
    @Volatile private var lastAppliedTarget: Int = -1
    @Volatile private var lastObservedLevel: Int = -1
    @Volatile private var lastObservedPlugged: Boolean = false
    @Volatile private var healthInfoField: Field? = null
    @Volatile private var batteryServiceRef: Any? = null
    @Volatile private var scheduleReceiverRegistered: Boolean = false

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

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookBatteryService(classLoader)
        mainHandler.postDelayed({
            publishNodeAccessState()
            syncScheduleAlarm()
        }, 15_000L)
    }

    fun exportState(out: MutableMap<String, Any>) {
        activeCutoffMode?.let { out["bypass_active_mode"] = it }
        out["bypass_last_level"] = lastObservedLevel
        out["bypass_last_plugged"] = lastObservedPlugged
    }

    fun restoreState(saved: Map<*, *>) {
        activeCutoffMode = saved["bypass_active_mode"] as? String
        lastObservedLevel = (saved["bypass_last_level"] as? Int) ?: -1
        lastObservedPlugged = (saved["bypass_last_plugged"] as? Boolean) ?: false
        reloadConfig()
        mainHandler.post {
            publishNodeAccessState()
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
            key == HookPreferences.KEY_BYPASS_NODE_RECHECK_TS
        ) {
            reloadConfig()
            mainHandler.post {
                publishNodeAccessState()
                evaluateFromSystemSnapshot()
                syncScheduleAlarm()
            }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        targetPercent = runCatching {
            prefs.getInt(HookPreferences.KEY_BYPASS_TARGET_PERCENT, 90)
        }.getOrDefault(90).coerceIn(20, 100)
        resumeDelta = runCatching {
            prefs.getInt(HookPreferences.KEY_BYPASS_RESUME_DELTA, 3)
        }.getOrDefault(3).coerceIn(1, 10)
        cutoffMode = runCatching {
            prefs.getString(HookPreferences.KEY_BYPASS_CUTOFF_MODE, HookPreferences.BYPASS_MODE_DIRECT_DRIVE)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.BYPASS_MODE_DIRECT_DRIVE }
        normalFullAction = runCatching {
            prefs.getString(HookPreferences.KEY_BYPASS_NORMAL_FULL_ACTION, HookPreferences.NORMAL_FULL_KEEP)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.NORMAL_FULL_KEEP }

        val rawRules = runCatching {
            prefs.getString(HookPreferences.KEY_BYPASS_SCHEDULE_RULES, "")
        }.getOrNull().orEmpty()
        scheduleRules = if (rawRules.isNotBlank()) {
            HookPreferences.parseBypassScheduleRules(rawRules)
        } else {
            val legacyEnabled = runCatching {
                prefs.getBoolean(HookPreferences.KEY_BYPASS_SCHEDULE_ENABLED, false)
            }.getOrDefault(false)
            if (legacyEnabled) {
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

    private fun publishNodeAccessState() {
        val ctx = getSystemContext() ?: return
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
        if (state == lastPublishedNodeState) return
        val token = Binder.clearCallingIdentity()
        try {
            Settings.Global.putString(ctx.contentResolver, SETTING_NODE_STATE, state)
            lastPublishedNodeState = state
        } catch (_: Throwable) {
            // ignore during early boot before SettingsProvider is ready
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
        val delta = rawResumeDelta.coerceIn(1, 10)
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
    private fun syncScheduleAlarm() {
        val ctx = getSystemContext() ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            ctx,
            SCHEDULE_ALARM_REQ_CODE,
            Intent(ACTION_SCHEDULE_TICK).setPackage(ctx.packageName),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val boundaryMinutes = scheduleRules
            .asSequence()
            .filter { it.enabled && it.startMinute != it.endMinute }
            .flatMap { sequenceOf(it.startMinute, it.endMinute) }
            .distinct()
            .toList()

        if (!enabled || boundaryMinutes.isEmpty()) {
            runCatching { am.cancel(pi) }
            return
        }

        if (!scheduleReceiverRegistered) {
            runCatching {
                val filter = IntentFilter().apply {
                    addAction(ACTION_SCHEDULE_TICK)
                    addAction(Intent.ACTION_TIME_CHANGED)
                    addAction(Intent.ACTION_TIMEZONE_CHANGED)
                }
                ctx.registerReceiver(scheduleReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
                scheduleReceiverRegistered = true
            }
        }

        val now = System.currentTimeMillis()
        val nextTrigger = computeNextBoundaryMillis(now, boundaryMinutes) ?: return
        runCatching {
            am.cancel(pi)
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger, pi)
            module.log(
                Log.INFO,
                TAG,
                "Scheduled bypass alarm (${boundaryMinutes.size} boundaries) in ${(nextTrigger - now) / 1000L}s",
            )
        }.onFailure { err ->
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextTrigger, pi) }
            module.log(Log.WARN, TAG, "Exact alarm fallback: ${err.message}")
        }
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
        lastObservedLevel = level
        lastObservedPlugged = plugged
        publishNodeAccessState()

        val policy = resolveActivePolicy()
        val target = policy.targetPercent.coerceIn(20, 100)
        val resumeAt = (target - policy.resumeDelta.coerceIn(1, 10)).coerceAtLeast(15)
        val desired = policy.mode
        val currentRuleKey = policy.matchedRule ?: "default"
        val isInputSuspendActive = activeCutoffMode == HookPreferences.BYPASS_MODE_INPUT_SUSPEND

        // Always restore normal charging if disabled, at critical battery floor (<= 15%),
        // or if the active policy is Normal Charging (no limit).
        if (!enabled || level <= 15 || desired == HookPreferences.BYPASS_MODE_NORMAL) {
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
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Cannot write $path (grant su permission in OriginHooks UI): ${err.message}")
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
        const val SETTING_NODE_STATE = "originhooks_bypass_node_state"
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
