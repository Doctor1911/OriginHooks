package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Field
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
    @Volatile private var activeCutoffMode: String? = null
    @Volatile private var lastObservedLevel: Int = -1
    @Volatile private var lastObservedPlugged: Boolean = false
    @Volatile private var healthInfoField: Field? = null
    @Volatile private var batteryServiceRef: Any? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookBatteryService(classLoader)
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
        mainHandler.post { evaluateFromSystemSnapshot() }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BYPASS_TARGET_PERCENT ||
            key == HookPreferences.KEY_BYPASS_RESUME_DELTA ||
            key == HookPreferences.KEY_BYPASS_CUTOFF_MODE
        ) {
            reloadConfig()
            mainHandler.post { evaluateFromSystemSnapshot() }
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

    @SuppressLint("PrivateApi")
    private fun evaluateFromSystemSnapshot() {
        val bs = batteryServiceRef
        if (bs != null) {
            evaluateFromBatteryService(bs)
            return
        }
        val ctx = runCatching {
            val atCls = Class.forName("android.app.ActivityThread")
            val cur = atCls.getDeclaredMethod("currentActivityThread").invoke(null)
            atCls.getDeclaredMethod("getSystemContext").invoke(cur) as? Context
        }.getOrNull()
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

        val target = targetPercent.coerceIn(20, 100)
        val resumeAt = (target - resumeDelta.coerceIn(1, 10)).coerceAtLeast(15)
        val isInputSuspendActive = activeCutoffMode == HookPreferences.BYPASS_MODE_INPUT_SUSPEND

        // Always restore normal charging if disabled or at critical battery floor (<= 15%)
        if (!enabled || level <= 15) {
            if (activeCutoffMode != null || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(Log.INFO, TAG, "Cutoff OFF (enabled=$enabled level=$level%)")
            }
            return
        }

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
            val desired = cutoffMode
            val needsReapply = activeCutoffMode != desired ||
                (desired == HookPreferences.BYPASS_MODE_DIRECT_DRIVE && readNodeInt(NODE_DISABLE_CHARGE) != 1) ||
                (desired == HookPreferences.BYPASS_MODE_INPUT_SUSPEND && !isInputSuspendNodeActive())
            if (needsReapply) {
                if (desired == HookPreferences.BYPASS_MODE_INPUT_SUSPEND) {
                    writeNode(NODE_DISABLE_CHARGE, "0")
                    if (writeInputSuspendNode(true)) {
                        activeCutoffMode = desired
                        module.log(Log.INFO, TAG, "Input Suspend ON at $level% (target=$target%, node=${activeInputSuspendNodeDesc()})")
                    }
                } else {
                    writeInputSuspendNode(false)
                    if (writeNode(NODE_DISABLE_CHARGE, "1")) {
                        activeCutoffMode = desired
                        module.log(Log.INFO, TAG, "Direct Drive ON at $level% (target=$target%)")
                    }
                }
            }
        } else if (level <= resumeAt) {
            if (activeCutoffMode != null || readNodeInt(NODE_DISABLE_CHARGE) == 1 || isInputSuspendNodeActive()) {
                clearAllCutoffNodes()
                activeCutoffMode = null
                module.log(Log.INFO, TAG, "Cutoff OFF — resuming charge at $level% (resumeAt=$resumeAt%)")
            }
        } else if (activeCutoffMode != null && activeCutoffMode != cutoffMode) {
            // User switched mode live while cutoff was already active
            val desired = cutoffMode
            if (desired == HookPreferences.BYPASS_MODE_INPUT_SUSPEND) {
                writeNode(NODE_DISABLE_CHARGE, "0")
                if (writeInputSuspendNode(true)) {
                    activeCutoffMode = desired
                    module.log(Log.INFO, TAG, "Switched live to Input Suspend at $level% (node=${activeInputSuspendNodeDesc()})")
                }
            } else {
                writeInputSuspendNode(false)
                if (writeNode(NODE_DISABLE_CHARGE, "1")) {
                    activeCutoffMode = desired
                    module.log(Log.INFO, TAG, "Switched live to Direct Drive at $level%")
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
        const val NODE_DISABLE_CHARGE = "/sys/class/cms_class/disable_charge"
        const val NODE_KEEP_CHG_SOC = "/sys/class/cms_class/keep_chg_soc"
        val INPUT_SUSPEND_NODES = listOf(
            "/sys/class/qcom-battery/input_suspend",
            "/sys/class/power_supply/battery/input_suspend",
            "/sys/class/cms_class/input_suspend",
            "/sys/class/power_supply/usb/input_suspend",
        )
    }
}
