package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedModule
import kotlin.math.abs

/**
 * Shared target definitions for Feature #20 (Vivo Privacy & Telemetry Control, ported from Mooga
 * BloatControl, upgraded to run 100% pure-LSPosed inside system_server with ZERO root required).
 */
object VivoPrivacyGroups {
    data class Target(val pkg: String, val cls: String? = null)

    const val GROUP_ANTIFRAUD = "antifraud"
    const val GROUP_LOGSYSTEM = "logsystem"
    const val GROUP_FEEDBACK = "feedback"
    const val GROUP_EPM = "epm"
    const val GROUP_ABE = "abe"
    const val GROUP_DEVICEREG = "devicereg"
    const val ACTION_RESTORE_ALL = "restore_all"

    val groups: LinkedHashMap<String, List<Target>> = linkedMapOf(
        GROUP_ANTIFRAUD to listOf(
            Target("com.iqoo.secure", "com.iqoo.secure.vaf.service.AntiFraudDetectService"),
            Target("com.iqoo.secure", "com.iqoo.secure.provider.AntiFraudProvider"),
            Target("com.iqoo.secure", "com.iqoo.secure.ui.antifraud.activity.AntiFraudActivity"),
            Target("com.vivo.safecenter", "com.vivo.safecenter.antiphonefraud.AntiPhoneFraudService"),
            Target("com.vivo.safecenter", "com.vivo.safecenter.provider.AntiFraudProvider"),
            Target("com.vivo.safecenter", "com.vivo.safecenter.ui.activity.AntiFraudActivity"),
        ),
        GROUP_LOGSYSTEM to listOf(Target("com.bbk.iqoo.logsystem")),
        GROUP_FEEDBACK to listOf(Target("com.bbk.iqoo.feedback")),
        GROUP_EPM to listOf(Target("com.vivo.epm")),
        GROUP_ABE to listOf(Target("com.vivo.abe")),
        GROUP_DEVICEREG to listOf(Target("com.vivo.devicereg")),
    )

    enum class GroupState { DISABLED, ENABLED, NOT_INSTALLED }

    fun queryGroupState(pm: PackageManager, groupId: String): GroupState {
        val targets = groups[groupId] ?: return GroupState.NOT_INSTALLED
        var foundAny = false
        var allDisabled = true
        for (t in targets) {
            val installed = runCatching {
                pm.getPackageInfo(t.pkg, PackageManager.MATCH_DISABLED_COMPONENTS or PackageManager.MATCH_UNINSTALLED_PACKAGES)
                true
            }.getOrDefault(false)
            if (!installed) continue
            foundAny = true
            val isDisabled = if (t.cls == null) {
                val st = runCatching { pm.getApplicationEnabledSetting(t.pkg) }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER ||
                    st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_UNTIL_USED
            } else {
                val st = runCatching {
                    pm.getComponentEnabledSetting(ComponentName(t.pkg, t.cls))
                }.getOrDefault(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
                st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED ||
                    st == PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
            }
            if (!isDisabled) allDisabled = false
        }
        return when {
            !foundAny -> GroupState.NOT_INSTALLED
            allDisabled -> GroupState.DISABLED
            else -> GroupState.ENABLED
        }
    }
}

/**
 * Feature #20 (system_server): Pure-LSPosed PackageManager bridge to disable/restore Vivo's
 * domestic telemetry, logging, feedback, and anti-fraud components without requiring root (`su`).
 */
class VivoPrivacyControlHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL)

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var lastToken: String? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        module.log(Log.INFO, TAG, "Installed VivoPrivacyControlHook (pure-LSPosed system_server bridge)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != HookPreferences.KEY_PRIVACY_ACTION_REQUEST) return
        val raw = runCatching {
            prefsProvider()?.getString(HookPreferences.KEY_PRIVACY_ACTION_REQUEST, null)
        }.getOrNull() ?: return
        if (raw == lastToken) return
        lastToken = raw

        val parts = raw.split('|')
        if (parts.size < 3) return
        val groupId = parts[0]
        val disable = parts[1] == "1"
        val ts = parts[2].toLongOrNull() ?: return
        if (abs(System.currentTimeMillis() - ts) > 30_000L) return

        mainHandler.post {
            executeAction(groupId, disable)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveSystemContext(): Context? = runCatching {
        val atCls = Class.forName("android.app.ActivityThread", false, systemClassLoader)
        (atCls.getMethod("currentApplication").invoke(null) as? Context)
            ?: run {
                val at = atCls.getMethod("currentActivityThread").invoke(null)
                at?.javaClass?.getMethod("getSystemContext")?.invoke(at) as? Context
            }
    }.getOrNull()

    private fun executeAction(groupId: String, disable: Boolean) {
        val isFeatureOn = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
        // Always allow restore_all or re-enabling even if master toggle was just switched off
        if (disable && !isFeatureOn) return

        val ctx = resolveSystemContext()
        if (ctx == null) {
            module.log(Log.WARN, TAG, "System context unavailable for privacy action $groupId")
            return
        }
        val pm = ctx.packageManager
        val token = Binder.clearCallingIdentity()
        try {
            if (groupId == VivoPrivacyGroups.ACTION_RESTORE_ALL) {
                for (targets in VivoPrivacyGroups.groups.values) {
                    applyTargets(pm, targets, disable = false)
                }
                module.log(Log.INFO, TAG, "Restored all Vivo privacy/telemetry groups to default")
            } else {
                val targets = VivoPrivacyGroups.groups[groupId] ?: return
                applyTargets(pm, targets, disable)
                module.log(Log.INFO, TAG, "Applied privacy group=$groupId disable=$disable")
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun applyTargets(
        pm: PackageManager,
        targets: List<VivoPrivacyGroups.Target>,
        disable: Boolean,
    ) {
        for (t in targets) {
            runCatching {
                if (t.cls == null) {
                    val newState = if (disable) {
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER
                    } else {
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    }
                    pm.setApplicationEnabledSetting(t.pkg, newState, 0)
                } else {
                    val newState = if (disable) {
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED
                    } else {
                        PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                    }
                    pm.setComponentEnabledSetting(
                        ComponentName(t.pkg, t.cls),
                        newState,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Skip ${t.pkg}/${t.cls ?: "*"}: ${err.message}")
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/PrivacyControl"
    }
}
