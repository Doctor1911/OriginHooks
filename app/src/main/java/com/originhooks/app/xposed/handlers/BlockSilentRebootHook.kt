package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface

/**
 * Feature #17 (system + optional com.vivo.sps):
 * Prevents Vivo OriginOS RMS Silent Reboot (7-day periodic / overnight / VoLTE / online silent
 * reboots that wipe temp root) and optionally blocks Android's 72h inactivity auto-reboot.
 *
 * Layer 1 (com.vivo.sps): Hooks SystemProperties.getBoolean("persist.rms.disable_silent", ...) -> true
 * so NRMS-SilentRebootService never schedules alarms, wakelocks, or silent reboots.
 *
 * Layer 2 (system): Hooks PowerManagerService$BinderService.reboot() & ShutdownThread.reboot()
 * to reject silent/unattended (and optionally inactivity) reboot reasons while leaving normal
 * manual user reboots, recovery, and bootloader 100% untouched.
 */
class BlockSilentRebootHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT)

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var blockInactivity: Boolean = true

    fun installSystemServer(classLoader: ClassLoader) {
        reloadConfig()
        hookPowerManagerBinderReboot(classLoader)
        hookShutdownThreadReboot(classLoader)
    }

    fun installVivoSps(classLoader: ClassLoader) {
        reloadConfig()
        hookSpsDisableSilentProp(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_SILENT_REBOOT_BLOCK_INACTIVITY
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        blockInactivity = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SILENT_REBOOT_BLOCK_INACTIVITY, true)
        }.getOrDefault(true)
    }

    private fun shouldBlockReason(reason: String?): Boolean {
        if (!enabled || reason.isNullOrBlank()) return false
        val r = reason.trim().lowercase()
        // Never interfere with user-initiated, recovery, bootloader, or thermal emergency reboots
        if (r == "userrequested" || r == "recovery" || r == "bootloader" || r == "fastboot" || r == "thermal") {
            return false
        }
        if (r == "silent" || r.contains("silent") || r.contains("unattended")) {
            return true
        }
        if (blockInactivity && r.contains("inactivity")) {
            return true
        }
        return false
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPowerManagerBinderReboot(classLoader: ClassLoader) {
        runCatching {
            val binderCls = Class.forName(
                "com.android.server.power.PowerManagerService\$BinderService",
                false,
                classLoader,
            )
            val method = binderCls.getDeclaredMethod(
                "reboot",
                Boolean::class.javaPrimitiveType,
                String::class.java,
                Boolean::class.javaPrimitiveType,
            )
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val reason = chain.args.getOrNull(1) as? String
                    if (shouldBlockReason(reason)) {
                        module.log(Log.WARN, TAG, "Blocked PowerManagerService.reboot(reason=$reason)")
                        HookImpactReporter.record(
                            metricKey = ImpactMetric.SILENT_REBOOT_BLOCKED.key,
                            cooldownMs = 5_000L,
                            cooldownKey = "sr_reboot",
                            urgent = true,
                        )
                        return@intercept null
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked PowerManagerService\$BinderService.reboot()")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed hooking PowerManagerService\$BinderService.reboot()", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookShutdownThreadReboot(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.power.ShutdownThread",
                false,
                classLoader,
            )
            val method = cls.getDeclaredMethod(
                "reboot",
                Context::class.java,
                String::class.java,
                Boolean::class.javaPrimitiveType,
            )
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val reason = chain.args.getOrNull(1) as? String
                    if (shouldBlockReason(reason)) {
                        module.log(Log.WARN, TAG, "Blocked ShutdownThread.reboot(reason=$reason)")
                        HookImpactReporter.record(
                            metricKey = ImpactMetric.SILENT_REBOOT_BLOCKED.key,
                            cooldownMs = 5_000L,
                            cooldownKey = "sr_reboot",
                            urgent = true,
                        )
                        return@intercept null
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked ShutdownThread.reboot()")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ShutdownThread.reboot hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSpsDisableSilentProp(classLoader: ClassLoader) {
        runCatching {
            val spCls = Class.forName("android.os.SystemProperties", false, classLoader)
            val getBool = spCls.getDeclaredMethod(
                "getBoolean",
                String::class.java,
                Boolean::class.javaPrimitiveType,
            )
            getBool.isAccessible = true
            module.hook(getBool)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val key = chain.args.getOrNull(0) as? String
                    if (enabled && key == PROP_DISABLE_SILENT) {
                        return@intercept true
                    }
                    chain.proceed()
                }

            val getStr2 = spCls.getDeclaredMethod("get", String::class.java, String::class.java)
            getStr2.isAccessible = true
            module.hook(getStr2)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val key = chain.args.getOrNull(0) as? String
                    if (enabled && key == PROP_DISABLE_SILENT) {
                        return@intercept "true"
                    }
                    chain.proceed()
                }

            module.log(Log.INFO, TAG, "Hooked SystemProperties for $PROP_DISABLE_SILENT in com.vivo.sps")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed hooking SystemProperties in com.vivo.sps", err)
        }
    }

    fun cleanupForHotReload() {
        enabled = false
    }

    companion object {
        private const val TAG = "OriginHooks/SilentReboot"
        const val PROP_DISABLE_SILENT = "persist.rms.disable_silent"
    }
}
