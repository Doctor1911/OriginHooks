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
import io.github.libxposed.api.XposedInterface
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
 * Feature #20 (system_server, Dual OS 5 + OS 6):
 * 1. Pure-LSPosed PackageManager bridge to disable/restore Vivo's domestic telemetry, logging,
 *    feedback, ABE, and anti-fraud components without requiring root (`su`).
 * 2. Persistent Guard: hooks PackageManagerService.setApplicationEnabledSetting &
 *    setComponentEnabledSetting to BLOCK Vivo system watchdogs (which periodically re-enable
 *    `com.vivo.abe`, `com.vivo.epm`, etc.) whenever the user has disabled a group!
 * 3. Re-enforces user-disabled groups once after boot so disabled state persists across restarts.
 */
class VivoPrivacyControlHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL)

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var lastToken: String? = null
    @Volatile private var featureEnabled: Boolean = false
    @Volatile private var disabledGroups: Set<String> = emptySet()
    @Volatile private var guardedPackages: Set<String> = emptySet()
    @Volatile private var guardedComponents: Set<String> = emptySet()

    private val internalApplying = ThreadLocal<Boolean>()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        reloadConfig()
        installReEnableGuardHooks(classLoader)
        // Re-enforce persisted disabled groups after system_server finishes booting
        mainHandler.postDelayed({ enforceSavedDisabledGroups() }, 18_000L)
        module.log(Log.INFO, TAG, "Installed VivoPrivacyControlHook with persistent anti-re-enable guard")
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            featureEnabled = false
            disabledGroups = emptySet()
            guardedPackages = emptySet()
            guardedComponents = emptySet()
            return
        }
        featureEnabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        val raw = runCatching {
            prefs.getString(HookPreferences.KEY_PRIVACY_DISABLED_GROUPS, "")
        }.getOrNull().orEmpty()
        val groups = HookPreferences.parsePackageSet(raw)
        disabledGroups = groups
        val pkgs = HashSet<String>()
        val comps = HashSet<String>()
        if (featureEnabled) {
            for (gid in groups) {
                val targets = VivoPrivacyGroups.groups[gid] ?: continue
                for (t in targets) {
                    if (t.cls == null) {
                        pkgs.add(t.pkg)
                    } else {
                        comps.add("${t.pkg}/${t.cls}")
                    }
                }
            }
        }
        guardedPackages = pkgs
        guardedComponents = comps
    }

    /**
     * Blocks Vivo's internal watchdog / SPS / Daemon services from silently re-enabling packages
     * like `com.vivo.abe` after the user explicitly disabled them in OriginHooks (OS 5 & OS 6).
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installReEnableGuardHooks(cl: ClassLoader) {
        var hooked = 0
        val candidateClasses = arrayOf(
            "com.android.server.pm.PackageManagerService\$IPackageManagerImpl",
            "com.android.server.pm.PackageManagerService",
            "com.android.server.pm.PackageManagerInternalBase",
        )
        for (clsName in candidateClasses) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                for (method in cls.declaredMethods) {
                    when (method.name) {
                        "setApplicationEnabledSetting" -> {
                            val params = method.parameterTypes
                            val pkgIdx = params.indexOfFirst { it == String::class.java }
                            val stateIdx = if (pkgIdx >= 0 && pkgIdx + 1 < params.size &&
                                params[pkgIdx + 1] == Int::class.javaPrimitiveType
                            ) pkgIdx + 1 else -1
                            if (pkgIdx < 0 || stateIdx < 0) continue

                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (featureEnabled && internalApplying.get() != true) {
                                        val pkg = chain.getArg(pkgIdx) as? String
                                        val newState = chain.getArg(stateIdx) as? Int ?: -1
                                        if (pkg != null && pkg in guardedPackages && isEnableState(newState)) {
                                            module.log(
                                                Log.INFO,
                                                TAG,
                                                "Blocked Vivo system from re-enabling $pkg (state=$newState, uid=${Binder.getCallingUid()})",
                                            )
                                            return@intercept null
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }

                        "setComponentEnabledSetting", "setEnabledSetting" -> {
                            val params = method.parameterTypes
                            val cnIdx = params.indexOfFirst { it == ComponentName::class.java }
                            val stateIdx = if (cnIdx >= 0 && cnIdx + 1 < params.size &&
                                params[cnIdx + 1] == Int::class.javaPrimitiveType
                            ) cnIdx + 1 else -1
                            if (cnIdx >= 0 && stateIdx >= 0) {
                                module.hook(method)
                                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                    .intercept { chain ->
                                        if (featureEnabled && internalApplying.get() != true) {
                                            val cn = chain.getArg(cnIdx) as? ComponentName
                                            val newState = chain.getArg(stateIdx) as? Int ?: -1
                                            if (cn != null && isEnableState(newState)) {
                                                val key = "${cn.packageName}/${cn.className}"
                                                if (cn.packageName in guardedPackages || key in guardedComponents) {
                                                    module.log(
                                                        Log.INFO,
                                                        TAG,
                                                        "Blocked system from re-enabling component $key (state=$newState)",
                                                    )
                                                    return@intercept null
                                                }
                                            }
                                        }
                                        chain.proceed()
                                    }
                                hooked++
                            } else if (method.name == "setEnabledSetting" && params.size >= 3 &&
                                params[0] == String::class.java &&
                                params[1] == String::class.java &&
                                params[2] == Int::class.javaPrimitiveType
                            ) {
                                module.hook(method)
                                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                    .intercept { chain ->
                                        if (featureEnabled && internalApplying.get() != true) {
                                            val pkg = chain.getArg(0) as? String
                                            val clsArg = chain.getArg(1) as? String
                                            val newState = chain.getArg(2) as? Int ?: -1
                                            if (pkg != null && isEnableState(newState)) {
                                                val blocked = (clsArg == null && pkg in guardedPackages) ||
                                                    (clsArg != null && "$pkg/$clsArg" in guardedComponents) ||
                                                    (pkg in guardedPackages)
                                                if (blocked) {
                                                    module.log(
                                                        Log.INFO,
                                                        TAG,
                                                        "Blocked setEnabledSetting re-enable for $pkg/${clsArg ?: "*"} (state=$newState)",
                                                    )
                                                    return@intercept null
                                                }
                                            }
                                        }
                                        chain.proceed()
                                    }
                                hooked++
                            }
                        }
                    }
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Skip PM guard on $clsName: ${err.message}")
            }
        }
        module.log(Log.INFO, TAG, "Installed PackageManager re-enable guard ($hooked hooks)")
    }

    private fun isEnableState(state: Int): Boolean =
        state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT ||
            state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey || key == HookPreferences.KEY_PRIVACY_DISABLED_GROUPS) {
            reloadConfig()
        }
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
            reloadConfig()
            executeAction(groupId, disable)
        }
    }

    private fun enforceSavedDisabledGroups() {
        reloadConfig()
        if (!featureEnabled || disabledGroups.isEmpty()) return
        val ctx = resolveSystemContext() ?: return
        val pm = ctx.packageManager
        val token = Binder.clearCallingIdentity()
        internalApplying.set(true)
        try {
            for (gid in disabledGroups) {
                val targets = VivoPrivacyGroups.groups[gid] ?: continue
                applyTargets(pm, targets, disable = true)
            }
            module.log(Log.INFO, TAG, "Re-enforced saved disabled privacy groups on boot: $disabledGroups")
        } finally {
            internalApplying.set(false)
            Binder.restoreCallingIdentity(token)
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
        internalApplying.set(true)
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
            internalApplying.set(false)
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
