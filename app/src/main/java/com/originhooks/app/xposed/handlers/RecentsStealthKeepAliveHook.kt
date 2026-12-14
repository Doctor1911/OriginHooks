package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Binder
import android.os.Process
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Feature #23 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Hide Selected Apps from Recents & Protect from Recents "Kill All / Clear All".
 *
 * Verified across OriginOS 5 (API 35) and OriginOS 6 (API 36) `services.jar` + `vivo-services.jar`:
 * 1. `RecentTasks.getRecentTasksImpl`: filters stealth-listed apps out of the list returned to
 *    Recents/Launcher/SystemUI so the app does NOT appear in Recents while continuing to run alive.
 * 2. `RecentTasks.removeAllVisibleTasks` & `removeTasksByPackageName`: rescues/skips protected packages.
 * 3. `ActivityTaskManagerService.removeTask`: refuses task removal for protected packages when
 *    invoked by Recents/Launcher/UpSlide/SpeedUp.
 * 4. `VivoAmsImpl.killProcessByRms` & `VivoAmsImpl.forceStopPackageByRms` & `RMAms.stopPackage`:
 *    OriginOS Recents "Đóng tất cả" routes through `UpSlide -> SpsSpeedUpHelper -> com.vivo.sps ->
 *    RMServer -> RMAms -> VivoAmsImpl.killProcessByRms / forceStopPackageByRms`. We filter protected
 *    PIDs out of `killProcessByRms` and block `forceStopPackageByRms` / `RMAms.stopPackage` for
 *    protected packages!
 * 5. `ActivityManagerService.killBackgroundProcesses` & `forceStopPackage`: resolves the EXACT
 *    caller process via `Binder.getCallingPid()` in `mPidsSelfLocked` (avoiding UID 1000 collision
 *    where `com.android.settings` shares UID 1000 with `com.vivo.upslide`/`com.vivo.sps`/`com.vivo.abe`),
 *    blocking Recents/SpeedUp/Cleaner kills while STILL allowing manual Force Stop from Settings!
 */
class RecentsStealthKeepAliveHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_RECENTS_STEALTH)

    @Volatile private var enabled: Boolean = false
    @Volatile private var hiddenPackages: Set<String> = emptySet()
    @Volatile private var protectFromKillAll: Boolean = true

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var systemContext: Context? = null
    @Volatile private var amsInstance: Any? = null
    @Volatile private var amsPidsField: Field? = null
    @Volatile private var pidMapGetMethod: Method? = null
    @Volatile private var procInfoField: Field? = null
    @Volatile private var procNameField: Field? = null
    @Volatile private var recentTasksFieldOnAtms: Field? = null
    @Volatile private var recentTasksGetTaskMethod: Method? = null
    @Volatile private var recentTasksListField: Field? = null
    @Volatile private var taskGetBasePkgMethod: Method? = null
    @Volatile private var taskBaseIntentField: Field? = null
    @Volatile private var taskRealActivityField: Field? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        reloadConfig()
        hookRecentTasks(classLoader)
        hookAtmsRemoveTask(classLoader)
        hookAmsKillProtection(classLoader)
        hookVivoRmsKillProtection(classLoader)
    }

    /**
     * UpSlide-side hook (`com.vivo.upslide`, Dual OriginOS 5 + OriginOS 6):
     * Injects stealth-hidden packages into `KillBgAppsService`'s `"reserve_pkgs"` Intent extra on
     * `onStartCommand` so OriginOS SpeedUp / Recents "Đóng tất cả" treats them identically to apps
     * that were swiped-down and locked in Recents!
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun installUpSlide(classLoader: ClassLoader) {
        reloadConfig()
        runCatching {
            val svcCls = Class.forName(
                "com.vivo.upslide.speedup.service.KillBgAppsService",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in svcCls.declaredMethods) {
                if (method.name == "onStartCommand" &&
                    method.parameterCount >= 1 &&
                    method.parameterTypes[0] == Intent::class.java
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                val intent = chain.getArg(0) as? Intent
                                if (intent != null) {
                                    val existing = runCatching {
                                        intent.getStringArrayListExtra("reserve_pkgs")
                                    }.getOrNull()
                                    val merged = ArrayList<String>(
                                        (existing?.size ?: 0) + hiddenPackages.size,
                                    )
                                    if (existing != null) merged.addAll(existing)
                                    var added = 0
                                    for (pkg in hiddenPackages) {
                                        if (pkg !in merged) {
                                            merged.add(pkg)
                                            added++
                                        }
                                    }
                                    if (added > 0) {
                                        intent.putStringArrayListExtra("reserve_pkgs", merged)
                                        module.log(
                                            Log.INFO,
                                            TAG,
                                            "Injected $added stealth app(s) into KillBgAppsService reserve_pkgs",
                                        )
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked UpSlide KillBgAppsService reserve_pkgs ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "UpSlide KillBgAppsService hook skipped: ${err.message}")
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_RECENTS_STEALTH_HIDE_LIST ||
            key == HookPreferences.KEY_RECENTS_STEALTH_PROTECT_KILL
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            hiddenPackages = emptySet()
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        hiddenPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_RECENTS_STEALTH_HIDE_LIST, "") }.getOrNull(),
        )
        protectFromKillAll = runCatching {
            prefs.getBoolean(HookPreferences.KEY_RECENTS_STEALTH_PROTECT_KILL, true)
        }.getOrDefault(true)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookRecentTasks(cl: ClassLoader) {
        runCatching {
            val rtCls = Class.forName("com.android.server.wm.RecentTasks", false, cl)
            recentTasksGetTaskMethod = runCatching {
                rtCls.getDeclaredMethod("getTask", Int::class.javaPrimitiveType).apply { isAccessible = true }
            }.getOrNull()
            recentTasksListField = runCatching {
                rtCls.getDeclaredField("mTasks").apply { isAccessible = true }
            }.getOrNull()

            var hooked = 0
            for (method in rtCls.declaredMethods) {
                when (method.name) {
                    "getRecentTasksImpl" -> {
                        val params = method.parameterTypes
                        // (int maxNum, int flags, boolean getTasksAllowed, int userId, int callingUid)
                        if (params.size >= 5) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (!enabled || hiddenPackages.isEmpty()) return@intercept res
                                    val callingUid = chain.getArg(4) as? Int ?: Binder.getCallingUid()
                                    val flags = chain.getArg(1) as? Int ?: 0
                                    val withAllRecent = (flags and 32768) != 0
                                    // Hide from Recents/Launcher/SystemUI queries; keep intact for internal system dump
                                    if (callingUid != 1000 || !withAllRecent) {
                                        val list = res as? ArrayList<*> ?: return@intercept res
                                        val filtered = ArrayList<Any?>(list.size)
                                        for (item in list) {
                                            val info = item as? ActivityManager.RecentTaskInfo
                                            val pkg = info?.let { extractPkgFromRecentTaskInfo(it) }
                                            if (pkg == null || pkg !in hiddenPackages) {
                                                filtered.add(item)
                                            }
                                        }
                                        return@intercept filtered
                                    }
                                    res
                                }
                            hooked++
                        }
                    }

                    "removeAllVisibleTasks" -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                    val rtObj = chain.thisObject
                                    val tasksList = runCatching {
                                        @Suppress("UNCHECKED_CAST")
                                        recentTasksListField?.get(rtObj) as? ArrayList<Any>
                                    }.getOrNull()
                                    if (tasksList != null) {
                                        // Temporarily rescue protected tasks from mTasks before super runs, then re-insert
                                        val rescued = ArrayList<Any>()
                                        val it = tasksList.iterator()
                                        while (it.hasNext()) {
                                            val t = it.next()
                                            val pkg = extractPkgFromTask(t)
                                            if (pkg != null && pkg in hiddenPackages) {
                                                rescued.add(t)
                                                it.remove()
                                            }
                                        }
                                        try {
                                            return@intercept chain.proceed()
                                        } finally {
                                            if (rescued.isNotEmpty()) {
                                                tasksList.addAll(rescued)
                                            }
                                        }
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    "removeTasksByPackageName" -> {
                        if (method.parameterCount >= 1 && method.parameterTypes[0] == String::class.java) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                        val pkg = chain.getArg(0) as? String
                                        if (pkg != null && pkg in hiddenPackages && isRecentsOrCleanerCaller()) {
                                            module.log(Log.INFO, TAG, "Blocked removeTasksByPackageName for $pkg")
                                            return@intercept null
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked RecentTasks ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "RecentTasks hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAtmsRemoveTask(cl: ClassLoader) {
        runCatching {
            val atmsCls = Class.forName("com.android.server.wm.ActivityTaskManagerService", false, cl)
            recentTasksFieldOnAtms = runCatching {
                atmsCls.getDeclaredField("mRecentTasks").apply { isAccessible = true }
            }.getOrNull()

            var hooked = 0
            for (method in atmsCls.declaredMethods) {
                if (method.name != "removeTask" || method.parameterCount != 1 ||
                    method.parameterTypes[0] != Int::class.javaPrimitiveType
                ) {
                    continue
                }
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                            val taskId = chain.getArg(0) as? Int ?: -1
                            val rt = runCatching { recentTasksFieldOnAtms?.get(chain.thisObject) }.getOrNull()
                            val task = runCatching { recentTasksGetTaskMethod?.invoke(rt, taskId) }.getOrNull()
                            val pkg = task?.let { extractPkgFromTask(it) }
                            if (pkg != null && pkg in hiddenPackages && isRecentsOrCleanerCaller()) {
                                module.log(Log.INFO, TAG, "Protected taskId=$taskId ($pkg) from Recents removeTask")
                                return@intercept false
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked ActivityTaskManagerService.removeTask ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ATMS removeTask hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookAmsKillProtection(cl: ClassLoader) {
        runCatching {
            val amsCls = Class.forName("com.android.server.am.ActivityManagerService", false, cl)
            amsPidsField = findFieldInHierarchy(amsCls, "mPidsSelfLocked")
            var hooked = 0
            for (method in amsCls.declaredMethods) {
                when (method.name) {
                    "killBackgroundProcesses" -> {
                        val pkgIdx = method.parameterTypes.indexOfFirst { it == String::class.java }
                        if (pkgIdx < 0) continue
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (amsInstance == null) amsInstance = chain.thisObject
                                if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                    val pkg = chain.getArg(pkgIdx) as? String
                                    if (pkg != null && pkg in hiddenPackages && isRecentsOrCleanerCaller(reason = null)) {
                                        module.log(Log.INFO, TAG, "Protected $pkg from killBackgroundProcesses")
                                        return@intercept null
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    "forceStopPackage", "forceStopPackageWithMode" -> {
                        val pkgIdx = method.parameterTypes.indexOfFirst { it == String::class.java }
                        if (pkgIdx < 0) continue
                        // Find optional String `reason` arg (e.g. AMS.forceStopPackage(pkg, userId, flags, reason, ...))
                        val reasonIdx = method.parameterTypes.indices.firstOrNull { idx ->
                            idx > pkgIdx && method.parameterTypes[idx] == String::class.java
                        } ?: -1
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (amsInstance == null) amsInstance = chain.thisObject
                                if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                    val pkg = chain.getArg(pkgIdx) as? String
                                    val reason = if (reasonIdx >= 0) chain.getArg(reasonIdx) as? String else null
                                    if (pkg != null && pkg in hiddenPackages && isRecentsOrCleanerCaller(reason = reason)) {
                                        module.log(
                                            Log.INFO,
                                            TAG,
                                            "Protected $pkg from ${method.name} (caller=${resolveCallerProcessName()}, reason=$reason)",
                                        )
                                        return@intercept null
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    // OriginOS 5 & 6 `com.vivo.sps` (`SpKillPackageHelper.doKillPackageInSP`) kills
                    // Recents apps directly via these Vivo-added AMS methods (never called by Settings Force Stop!).
                    "killPackage",
                    "killPackageInternal",
                    "forceStopPackageWithoutCancelNotification",
                    "removeRecentTasksDontKillApp",
                    -> {
                        val pkgIdx = method.parameterTypes.indexOfFirst { it == String::class.java }
                        if (pkgIdx < 0) continue
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (amsInstance == null) amsInstance = chain.thisObject
                                if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                    val pkg = chain.getArg(pkgIdx) as? String
                                    if (pkg != null && pkg in hiddenPackages) {
                                        module.log(
                                            Log.INFO,
                                            TAG,
                                            "Protected $pkg from AMS.${method.name} (caller=${resolveCallerProcessName()})",
                                        )
                                        return@intercept null
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    "stopAppForUser" -> {
                        val pkgIdx = method.parameterTypes.indexOfFirst { it == String::class.java }
                        if (pkgIdx < 0) continue
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (amsInstance == null) amsInstance = chain.thisObject
                                if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                    val pkg = chain.getArg(pkgIdx) as? String
                                    if (pkg != null && pkg in hiddenPackages && isRecentsOrCleanerCaller(reason = "stopAppForUser")) {
                                        module.log(
                                            Log.INFO,
                                            TAG,
                                            "Protected $pkg from AMS.stopAppForUser (caller=${resolveCallerProcessName()})",
                                        )
                                        return@intercept null
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked ActivityManagerService kill-all protection ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "AMS kill-all hook skipped: ${err.message}")
        }
    }

    /**
     * OriginOS 5 & 6 Recents Clear All ("Đóng tất cả" / SpeedUp / One-key Clean) routes through
     * `UpSlide -> SpsSpeedUpHelper -> com.vivo.sps (sps_rms) -> RMServer -> RMAms ->
     * VivoAmsImpl.killProcessByRms / forceStopPackageByRms`.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoRmsKillProtection(cl: ClassLoader) {
        // 1. VivoAmsImpl.killProcessByRms & forceStopPackageByRms (OS 5 & OS 6)
        runCatching {
            val vivoAmsCls = Class.forName("com.android.server.am.VivoAmsImpl", false, cl)
            val mAmsField = findFieldInHierarchy(vivoAmsCls, "mAms")
            var hooked = 0

            for (method in vivoAmsCls.declaredMethods) {
                when (method.name) {
                    "killProcessByRms" -> {
                        // (int[] pids, int[] curAdjs, String reason, boolean secure)
                        if (method.parameterCount >= 2 &&
                            method.parameterTypes[0] == IntArray::class.java &&
                            method.parameterTypes[1] == IntArray::class.java
                        ) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (amsInstance == null) {
                                        amsInstance = runCatching { mAmsField?.get(chain.thisObject) }.getOrNull()
                                    }
                                    if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                        val pids = chain.getArg(0) as? IntArray
                                        val adjs = chain.getArg(1) as? IntArray
                                        if (pids != null && adjs != null && pids.size == adjs.size && pids.isNotEmpty()) {
                                            val ams = amsInstance ?: runCatching { mAmsField?.get(chain.thisObject) }.getOrNull()
                                            val keptPids = ArrayList<Int>(pids.size)
                                            val keptAdjs = ArrayList<Int>(adjs.size)
                                            var stripped = 0
                                            for (i in pids.indices) {
                                                val procPkg = resolvePackageForPid(ams, pids[i])
                                                if (procPkg != null && procPkg in hiddenPackages) {
                                                    stripped++
                                                } else {
                                                    keptPids.add(pids[i])
                                                    keptAdjs.add(adjs[i])
                                                }
                                            }
                                            if (stripped > 0) {
                                                module.log(
                                                    Log.INFO,
                                                    TAG,
                                                    "Protected $stripped process(es) from VivoAmsImpl.killProcessByRms (reason=${chain.args.getOrNull(2)})",
                                                )
                                                if (keptPids.isEmpty()) {
                                                    return@intercept false
                                                }
                                                val newArgs = chain.args.toTypedArray()
                                                newArgs[0] = keptPids.toIntArray()
                                                newArgs[1] = keptAdjs.toIntArray()
                                                return@intercept chain.proceed(newArgs)
                                            }
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }

                    "forceStopPackageByRms" -> {
                        // OS 5: (String pkg, int userId, String reason)
                        // OS 6: (String pkg, int userId, String reason, boolean secure)
                        if (method.parameterCount >= 1 && method.parameterTypes[0] == String::class.java) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                        val pkg = chain.getArg(0) as? String
                                        if (pkg != null && pkg in hiddenPackages) {
                                            module.log(
                                                Log.INFO,
                                                TAG,
                                                "Protected $pkg from VivoAmsImpl.forceStopPackageByRms (reason=${chain.args.getOrNull(2)})",
                                            )
                                            return@intercept null
                                        }
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked VivoAmsImpl RMS kill-all protection ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoAmsImpl RMS hook skipped: ${err.message}")
        }

        // 2. RMAms.stopPackage belt-and-suspenders (OS 5 & OS 6)
        runCatching {
            val rmAmsCls = Class.forName("com.vivo.services.rms.RMAms", false, cl)
            var hooked = 0
            for (method in rmAmsCls.declaredMethods) {
                if (method.name == "stopPackage" &&
                    method.parameterCount >= 1 &&
                    method.parameterTypes[0] == String::class.java
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && protectFromKillAll && hiddenPackages.isNotEmpty()) {
                                val pkg = chain.getArg(0) as? String
                                if (pkg != null && pkg in hiddenPackages) {
                                    module.log(
                                        Log.INFO,
                                        TAG,
                                        "Protected $pkg from RMAms.stopPackage (reason=${chain.args.getOrNull(2)})",
                                    )
                                    return@intercept null
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked RMAms.stopPackage ($hooked)")
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "RMAms hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveSystemContext(): Context? {
        systemContext?.let { return it }
        return runCatching {
            val atCls = Class.forName("android.app.ActivityThread", false, systemClassLoader)
            val app = atCls.getMethod("currentApplication").invoke(null) as? Context
            if (app != null) {
                systemContext = app
                return@runCatching app
            }
            val at = atCls.getMethod("currentActivityThread").invoke(null)
            (at?.javaClass?.getMethod("getSystemContext")?.invoke(at) as? Context)?.also {
                systemContext = it
            }
        }.getOrNull()
    }

    /**
     * Resolves the EXACT package name of a PID via `ActivityManagerService.mPidsSelfLocked`.
     * Crucial on OriginOS because `com.vivo.upslide`, `com.vivo.sps`, `com.vivo.abe`,
     * `com.iqoo.secure`, and `com.android.settings` ALL share UID 1000 (`android.uid.system`).
     */
    private fun resolvePackageForPid(ams: Any?, pid: Int): String? {
        if (ams == null || pid <= 0) return null
        return runCatching {
            val pidsField = amsPidsField ?: findFieldInHierarchy(ams.javaClass, "mPidsSelfLocked")
                ?.also { amsPidsField = it } ?: return@runCatching null
            val pidMap = pidsField.get(ams) ?: return@runCatching null
            val getM = pidMapGetMethod ?: runCatching {
                pidMap.javaClass.getMethod("get", Int::class.javaPrimitiveType)
            }.getOrNull()?.also { pidMapGetMethod = it } ?: return@runCatching null
            val proc = synchronized(pidMap) { getM.invoke(pidMap, pid) } ?: return@runCatching null
            val infoF = procInfoField ?: findFieldInHierarchy(proc.javaClass, "info")
                ?.also { procInfoField = it }
            val ai = infoF?.get(proc) as? ApplicationInfo
            if (!ai?.packageName.isNullOrEmpty()) return@runCatching ai?.packageName
            val nameF = procNameField ?: findFieldInHierarchy(proc.javaClass, "processName")
                ?.also { procNameField = it }
            (nameF?.get(proc) as? String)?.substringBefore(':')
        }.getOrNull()
    }

    private fun resolveCallerProcessName(): String? {
        val callingPid = Binder.getCallingPid()
        if (callingPid == Process.myPid()) return "system_server"
        return resolvePackageForPid(amsInstance, callingPid)
    }

    private fun isRecentsOrCleanerCaller(reason: String? = null): Boolean {
        val callingPid = Binder.getCallingPid()
        val callingUid = Binder.getCallingUid()

        // 1. Always allow manual Force Stop from OriginHooks bridge or adb shell
        if (callingUid == 2000 || callingUid == 0) return false

        // 2. Check exact calling process by PID first (fixes shared UID 1000 collision with Settings!)
        if (callingPid == Process.myPid()) {
            // In-process system_server call (e.g. rms_ams thread or SpeedUp/OneKeyClean)
            val threadName = Thread.currentThread().name.lowercase()
            if (threadName.contains("rms")) return true
            val r = reason?.lowercase().orEmpty()
            if (r.isNotEmpty() && CLEANER_REASON_KEYWORDS.any { r.contains(it) }) return true
            return false
        }

        val callerPkg = resolvePackageForPid(amsInstance, callingPid)
        if (callerPkg != null) {
            if (callerPkg == FeatureRegistry.PKG_SETTINGS || callerPkg == com.originhooks.app.BuildConfig.APPLICATION_ID) {
                return false
            }
            if (callerPkg in RECENTS_AND_CLEANER_PACKAGES) {
                return true
            }
        }

        // 3. Fallback by reason keyword (catches Vivo SpeedUp / One-key clean calls)
        val r = reason?.lowercase().orEmpty()
        if (r.isNotEmpty() && CLEANER_REASON_KEYWORDS.any { r.contains(it) }) {
            return true
        }

        // 4. Fallback by UID (only for non-1000 UIDs so shared UID 1000 never misclassifies Settings)
        if (callingUid != 1000) {
            val ctx = resolveSystemContext() ?: return false
            val pkgs = runCatching { ctx.packageManager.getPackagesForUid(callingUid) }.getOrNull()
                ?: return false
            return pkgs.any { it in RECENTS_AND_CLEANER_PACKAGES }
        }
        return false
    }

    private fun extractPkgFromRecentTaskInfo(info: ActivityManager.RecentTaskInfo): String? {
        info.baseIntent?.component?.packageName?.takeIf { it.isNotEmpty() }?.let { return it }
        info.baseIntent?.`package`?.takeIf { it.isNotEmpty() }?.let { return it }
        info.baseActivity?.packageName?.takeIf { it.isNotEmpty() }?.let { return it }
        info.topActivity?.packageName?.takeIf { it.isNotEmpty() }?.let { return it }
        info.origActivity?.packageName?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    private fun extractPkgFromTask(task: Any): String? = runCatching {
        val getBase = taskGetBasePkgMethod ?: runCatching {
            task.javaClass.getMethod("getBasePackageName")
        }.getOrNull()?.also { taskGetBasePkgMethod = it }
        (getBase?.invoke(task) as? String)?.takeIf { it.isNotEmpty() }?.let { return@runCatching it }

        val intentField = taskBaseIntentField ?: findFieldInHierarchy(task.javaClass, "intent")
            ?.also { taskBaseIntentField = it }
        val intent = intentField?.get(task) as? Intent
        intent?.component?.packageName?.takeIf { it.isNotEmpty() }?.let { return@runCatching it }

        val realActField = taskRealActivityField ?: findFieldInHierarchy(task.javaClass, "realActivity")
            ?.also { taskRealActivityField = it }
        val cn = realActField?.get(task) as? android.content.ComponentName
        cn?.packageName
    }.getOrNull()

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/RecentsStealth"

        private val RECENTS_AND_CLEANER_PACKAGES = setOf(
            FeatureRegistry.PKG_BBK_LAUNCHER,
            FeatureRegistry.PKG_AOSP_LAUNCHER,
            FeatureRegistry.PKG_VIVO_RECENTS,
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_VIVO_UPSLIDE,
            "com.iqoo.secure",
            "com.vivo.safecenter",
            "com.vivo.abe",
            "com.vivo.pem",
            "com.vivo.sps",
        )

        private val CLEANER_REASON_KEYWORDS = listOf(
            "speedup",
            "onekey",
            "rms",
            "clean",
            "recents",
            "upslide",
            "clear",
            "mem",
        )
    }
}
