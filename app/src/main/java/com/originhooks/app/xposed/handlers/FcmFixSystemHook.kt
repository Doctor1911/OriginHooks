package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.content.pm.ComponentInfo
import android.content.pm.ResolveInfo
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import kotlin.math.abs

/**
 * Feature #10 (system_server side): FCMFix optimized specifically for Vivo OriginOS (OS 5 / 6 / 7).
 *
 * Combines core AOSP FCM wake-up fixes with OriginOS-specific bypasses verified across
 * OriginOS 5 (API 35), OriginOS 6 (API 36), and OriginOS 7 (API 37):
 *  1. BroadcastController / ActivityManagerService.broadcastIntentLocked:
 *     Adds FLAG_INCLUDE_STOPPED_PACKAGES and sets appOp = OP_POST_NOTIFICATION (11) for allow-listed
 *     apps receiving FCM / GCM task / registration intents.
 *  2. VivoBroadcastQueueModernImpl.filterBroadcastIfNeed:
 *     Bypasses OriginOS CN autostart filter (which Vivo only exempted for TW ROMs) for FCM broadcasts.
 *  3. VivoBringupController.shouldPreventStartProcess (6-param OS 5/6 & 7-param OS 7):
 *     Bypasses VivoFirewall preventing GMS / GSF / self / Android system (SyncAdapter, JobService,
 *     AccountAuthenticator, Provider) from bringing up allow-listed apps (critical for Gmail).
 *  4. FreezeStateHelperImpl (broadcast + active-broadcast + service + starting-service + Sync):
 *     Thaws frozen allow-listed apps on FCM broadcasts, active-broadcast freeze races, service
 *     bring-up, and SyncManager sync dispatches (prevents silent permanent Gmail sync drops).
 *  5. VivoJobSchedulerServiceImpl.onFrozenPackage:
 *     Prevents OriginOS 5 (and non-pre-release freeze path on OS 6/7) from permanently canceling
 *     pending WorkManager / JobScheduler / Sync jobs of allow-listed apps when frozen.
 *  6. VivoFcmGoldPassSupervisor.allowDeliverFcmBroadcast (OriginOS 5):
 *     Integrates allow-listed apps with OS 5's native FCM Gold Pass path.
 *  7. NotificationManagerService.cancelAllNotificationsInt (optional):
 *     Keeps notifications of allow-listed apps when swiped away from Recents.
 *  8. Live manual GCM_RECONNECT broadcaster triggered via RemotePreferences.
 */
class FcmFixSystemHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FCM_FIX)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var enabled: Boolean = false
    @Volatile private var allowList: Set<String> = emptySet()
    @Volatile private var vivoBypassEnabled: Boolean = true
    @Volatile private var unfreezeEnabled: Boolean = true
    @Volatile private var keepNotifEnabled: Boolean = false
    @Volatile private var allowForceStopWakeEnabled: Boolean = true
    @Volatile private var lowBatteryStandbyEnabled: Boolean = false

    @Volatile private var systemClassLoader: ClassLoader? = null
    @Volatile private var systemContext: Context? = null
    @Volatile private var lastReconnectToken: String? = null
    @Volatile private var pmInternalInstance: Any? = null
    @Volatile private var pmIsStoppedMethod: Method? = null
    @Volatile private var pmSetStoppedMethod: Method? = null

    @Volatile private var broadcastRecordIntentField: Field? = null
    @Volatile private var processRecordInfoField: Field? = null
    @Volatile private var processRecordUidField: Field? = null
    @Volatile private var serviceRecordPackageField: Field? = null
    @Volatile private var serviceRecordAppInfoField: Field? = null
    @Volatile private var syncOpOwningPackageField: Field? = null
    @Volatile private var syncOpOwningUidField: Field? = null
    @Volatile private var freezeDoUnfreezeMethod: Method? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        systemClassLoader = classLoader
        reloadConfig()
        hookActivityManagerContext(classLoader)
        hookPackageStoppedState(classLoader)
        hookBroadcastController(classLoader)
        hookVivoBroadcastQueue(classLoader)
        hookVivoBringupController(classLoader)
        hookFreezeStateHelper(classLoader)
        hookVivoJobScheduler(classLoader)
        hookVivoFcmGoldPass(classLoader)
        hookNotificationManager(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == HookPreferences.KEY_FCM_RECONNECT_REQUEST) {
            handleManualReconnectRequest()
            return
        }
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_FCM_ALLOW_LIST ||
            key == HookPreferences.KEY_FCM_VIVO_BYPASS ||
            key == HookPreferences.KEY_FCM_UNFREEZE ||
            key == HookPreferences.KEY_FCM_KEEP_NOTIF ||
            key == HookPreferences.KEY_FCM_ALLOW_FORCE_STOP_WAKE ||
            key == HookPreferences.KEY_FCM_LOW_BATTERY_STANDBY
        ) {
            reloadConfig()
            if (enabled && allowForceStopWakeEnabled && allowList.isNotEmpty() &&
                (key == null || key == enabledKey || key == HookPreferences.KEY_FCM_ALLOW_LIST || key == HookPreferences.KEY_FCM_ALLOW_FORCE_STOP_WAKE)
            ) {
                mainHandler.post { clearStoppedStateForAllowList() }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        pendingStandbyRunnables.clear()
    }

    fun exportState(out: MutableMap<String, Any>) {
        systemContext?.let { out["fcm_sys_ctx"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        systemContext = saved["fcm_sys_ctx"] as? Context
        reloadConfig()
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        vivoBypassEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FCM_VIVO_BYPASS, true)
        }.getOrDefault(true)
        unfreezeEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FCM_UNFREEZE, true)
        }.getOrDefault(true)
        keepNotifEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FCM_KEEP_NOTIF, false)
        }.getOrDefault(false)
        allowForceStopWakeEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FCM_ALLOW_FORCE_STOP_WAKE, true)
        }.getOrDefault(true)
        lowBatteryStandbyEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_FCM_LOW_BATTERY_STANDBY, false)
        }.getOrDefault(false)

        val rawList = runCatching {
            prefs.getString(HookPreferences.KEY_FCM_ALLOW_LIST, "")
        }.getOrNull().orEmpty()
        allowList = HookPreferences.parsePackageSet(rawList)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookActivityManagerContext(classLoader: ClassLoader) {
        runCatching {
            val amsCls = Class.forName(
                "com.android.server.am.ActivityManagerService",
                false,
                classLoader,
            )
            val mContextField = runCatching {
                amsCls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull() ?: return

            for (method in amsCls.declaredMethods) {
                if (method.name != "systemReady") continue
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (systemContext == null) {
                            systemContext = runCatching {
                                mContextField.get(chain.thisObject) as? Context
                            }.getOrNull()
                            if (enabled && allowForceStopWakeEnabled && allowList.isNotEmpty()) {
                                mainHandler.postDelayed({ clearStoppedStateForAllowList() }, 3_000L)
                            }
                        }
                        chain.proceed()
                    }
            }
        }
    }

    /**
     * Prevents Android 15/16 (OriginOS 5 & 6) from setting FLAG_STOPPED=true when the user
     * force-stops an FCMFix allow-listed app (e.g., Messenger, Zalo).
     *
     * The process is still killed cleanly and RAM is freed, but keeping FLAG_STOPPED=false
     * leaves the package in the same wakeable state as after a reboot so GMS delivers FCM
     * pushes & incoming VoIP calls instead of dropping them.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPackageStoppedState(classLoader: ClassLoader) {
        var hooked = 0
        val candidateClasses = arrayOf(
            "com.android.server.pm.PackageManagerService",
            "com.android.server.pm.PackageManagerInternalBase",
        )
        for (clsName in candidateClasses) {
            runCatching {
                val cls = Class.forName(clsName, false, classLoader)
                for (method in cls.declaredMethods) {
                    if (method.name != "setPackageStoppedState") continue
                    val params = method.parameterTypes
                    val strIdx = params.indexOfFirst { it == String::class.java }
                    if (strIdx < 0 || strIdx + 1 >= params.size) continue
                    if (params[strIdx + 1] != Boolean::class.javaPrimitiveType) continue

                    val pkgIdx = strIdx
                    val stoppedIdx = strIdx + 1
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && allowForceStopWakeEnabled && allowList.isNotEmpty()) {
                                val stopped = chain.getArg(stoppedIdx) as? Boolean
                                if (stopped == true) {
                                    val pkg = chain.getArg(pkgIdx) as? String
                                    if (pkg != null && pkg in allowList) {
                                        module.log(Log.INFO, TAG, "Preserved FLAG_STOPPED=false on force-stop for $pkg")
                                        return@intercept null
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "Skip setPackageStoppedState on $clsName: ${err.message}")
            }
        }
        module.log(Log.INFO, TAG, "Hooked setPackageStoppedState ($hooked overloads)")
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolvePmInternal(): Any? {
        pmInternalInstance?.let { return it }
        val cl = systemClassLoader ?: return null
        return runCatching {
            val localServicesCls = Class.forName("com.android.server.LocalServices", false, cl)
            val pmIntCls = Class.forName("android.content.pm.PackageManagerInternal", false, cl)
            val inst = localServicesCls.getMethod("getService", Class::class.java).invoke(null, pmIntCls)
                ?: return@runCatching null
            pmIsStoppedMethod = pmIntCls.getMethod(
                "isPackageStopped",
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            pmSetStoppedMethod = pmIntCls.getMethod(
                "setPackageStoppedState",
                String::class.java,
                Boolean::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            pmInternalInstance = inst
            inst
        }.getOrNull()
    }

    private fun clearStoppedStateIfNeeded(pkg: String) {
        val pmInt = resolvePmInternal() ?: return
        val isStoppedM = pmIsStoppedMethod ?: return
        val setStoppedM = pmSetStoppedMethod ?: return
        val token = Binder.clearCallingIdentity()
        try {
            for (uid in TARGET_USER_IDS) {
                val stopped = runCatching {
                    isStoppedM.invoke(pmInt, pkg, uid) as? Boolean
                }.getOrNull() ?: continue
                if (stopped) {
                    runCatching {
                        setStoppedM.invoke(pmInt, pkg, false, uid)
                        module.log(Log.INFO, TAG, "Cleared FLAG_STOPPED for $pkg (user=$uid)")
                    }
                }
            }
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun clearStoppedStateForAllowList() {
        if (cleanedUp || !enabled || !allowForceStopWakeEnabled) return
        val pkgs = allowList
        if (pkgs.isEmpty()) return
        for (pkg in pkgs) {
            clearStoppedStateIfNeeded(pkg)
        }
    }

    private val pendingStandbyRunnables = java.util.concurrent.ConcurrentHashMap<String, Runnable>()

    /**
     * Low-Battery Standby mode for FCM apps:
     * 20s after an FCM push wakes up an allow-listed app, if the app is NOT in the foreground
     * (no visible activity / active call foreground service), gently move it to STANDBY_BUCKET_RARE
     * and trim its background processes while keeping FLAG_STOPPED=false so the next FCM push
     * still arrives instantaneously.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun schedulePostFcmStandby(pkg: String) {
        if (cleanedUp) return
        pendingStandbyRunnables.remove(pkg)?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingStandbyRunnables.remove(pkg)
            if (cleanedUp || !enabled || !lowBatteryStandbyEnabled || pkg !in allowList) return@Runnable
            val ctx = systemContext ?: return@Runnable
            val token = Binder.clearCallingIdentity()
            try {
                val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                    ?: return@Runnable
                val running = runCatching { am.runningAppProcesses }.getOrNull().orEmpty()
                val isForegroundOrActive = running.any { p ->
                    (p.processName == pkg || p.pkgList?.contains(pkg) == true) &&
                        p.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE
                }
                if (isForegroundOrActive) {
                    // User opened the app or has an active call/foreground service — do not touch!
                    return@Runnable
                }
                // Put package into RARE standby bucket (40) and kill idle background processes
                runCatching {
                    val usm = ctx.getSystemService(Context.USAGE_STATS_SERVICE)
                    if (usm != null) {
                        val setBucket = usm.javaClass.getMethod(
                            "setAppStandbyBucket",
                            String::class.java,
                            Int::class.javaPrimitiveType,
                        )
                        setBucket.invoke(usm, pkg, 40) // STANDBY_BUCKET_RARE
                    }
                }
                runCatching {
                    am.killBackgroundProcesses(pkg)
                }
                module.log(Log.INFO, TAG, "Low-Battery Standby: trimmed idle background process for $pkg (FLAG_STOPPED remains false)")
            } catch (err: Throwable) {
                module.log(Log.WARN, TAG, "schedulePostFcmStandby($pkg) skipped: ${err.message}")
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }
        pendingStandbyRunnables[pkg] = task
        mainHandler.postDelayed(task, 20_000L)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookBroadcastController(classLoader: ClassLoader) {
        runCatching {
            val bcCls = runCatching {
                Class.forName("com.android.server.am.BroadcastController", false, classLoader)
            }.getOrElse {
                Class.forName("com.android.server.am.ActivityManagerService", false, classLoader)
            }

            var targetMethod: Method? = null
            var maxParams = -1
            for (method in bcCls.declaredMethods) {
                if (method.name != "broadcastIntentLocked") continue
                val count = method.parameterTypes.size
                if (count > maxParams) {
                    maxParams = count
                    targetMethod = method
                }
            }
            val method = targetMethod ?: run {
                module.log(Log.WARN, TAG, "broadcastIntentLocked not found in ${bcCls.name}")
                return
            }

            val params = method.parameterTypes
            val intentIdx = params.indexOfFirst { it == Intent::class.java }
            val appOpIdx = findAppOpParamIndex(params, intentIdx)
            if (intentIdx < 0) {
                module.log(Log.WARN, TAG, "Intent param not found in broadcastIntentLocked")
                return
            }

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!enabled || allowList.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val intent = chain.getArg(intentIdx) as? Intent
                        ?: return@intercept chain.proceed()
                    if (!isFcmIntent(intent)) {
                        return@intercept chain.proceed()
                    }
                    val targetPkg = resolveTargetPackage(intent)
                    if (targetPkg == null || targetPkg !in allowList) {
                        return@intercept chain.proceed()
                    }

                    // Ensure stopped packages can wake up on FCM push (OS 5 & OS 6)
                    if (allowForceStopWakeEnabled) {
                        clearStoppedStateIfNeeded(targetPkg)
                    }
                    // Low-Battery Standby mode: after delivering the FCM push, put background-only
                    // app back to sleep so it consumes ~0% background battery while staying wakeable.
                    if (lowBatteryStandbyEnabled) {
                        schedulePostFcmStandby(targetPkg)
                    }
                    val newFlags = (intent.flags and Intent.FLAG_EXCLUDE_STOPPED_PACKAGES.inv()) or
                        Intent.FLAG_INCLUDE_STOPPED_PACKAGES
                    intent.flags = newFlags
                    HookImpactReporter.record(
                        metricKey = ImpactMetric.FCM_WAKES.key,
                        cooldownMs = 2_000L,
                        cooldownKey = "fcm_$targetPkg",
                    )

                    if (appOpIdx >= 0) {
                        val currentAppOp = chain.getArg(appOpIdx) as? Int
                        if (currentAppOp == -1) {
                            val args = Array<Any?>(params.size) { i -> chain.getArg(i) }
                            args[appOpIdx] = OP_POST_NOTIFICATION
                            return@intercept chain.proceed(args)
                        }
                    }
                    chain.proceed()
                }

            module.log(
                Log.INFO,
                TAG,
                "Hooked ${bcCls.simpleName}.broadcastIntentLocked (params=${params.size}, intentIdx=$intentIdx, appOpIdx=$appOpIdx)",
            )
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook BroadcastController", err)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoBroadcastQueue(classLoader: ClassLoader) {
        runCatching {
            val vivoBqCls = Class.forName(
                "com.android.server.am.VivoBroadcastQueueModernImpl",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in vivoBqCls.declaredMethods) {
                if (method.name != "filterBroadcastIfNeed") continue
                val params = method.parameterTypes
                if (params.size != 2 || params[1] != ResolveInfo::class.java) continue

                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!enabled || !vivoBypassEnabled || allowList.isEmpty()) {
                            return@intercept chain.proceed()
                        }
                        val info = chain.getArg(1) as? ResolveInfo
                        val targetPkg = info?.activityInfo?.applicationInfo?.packageName
                        if (targetPkg != null && targetPkg in allowList) {
                            val record = chain.getArg(0)
                            val intent = extractIntentFromBroadcastRecord(record)
                            if (isFcmIntent(intent)) {
                                return@intercept false
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked VivoBroadcastQueueModernImpl.filterBroadcastIfNeed ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoBroadcastQueueModernImpl hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoBringupController(classLoader: ClassLoader) {
        runCatching {
            val ctrlCls = Class.forName(
                "com.android.server.am.firewall.VivoBringupController",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in ctrlCls.declaredMethods) {
                if (method.name != "shouldPreventStartProcess") continue
                val params = method.parameterTypes
                // OS 5/6: 6 params (..., int realCallerUid); OS 7: 7 params (..., int realCallerUid, Intent)
                if (params.size < 6) continue
                if (params[0] != String::class.java ||
                    !ComponentInfo::class.java.isAssignableFrom(params[1]) ||
                    params[2] != String::class.java
                ) {
                    continue
                }

                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp || !enabled || !vivoBypassEnabled || allowList.isEmpty()) {
                            return@intercept chain.proceed()
                        }
                        val callerPkg = chain.getArg(0) as? String
                        val bringupSide = chain.getArg(1) as? ComponentInfo
                        val type = chain.getArg(2) as? String
                        val targetPkg = bringupSide?.applicationInfo?.packageName
                            ?: bringupSide?.packageName
                        if (targetPkg != null && targetPkg in allowList) {
                            val allowBringup = callerPkg == FeatureRegistry.PKG_GMS ||
                                callerPkg == PKG_GSF ||
                                callerPkg == targetPkg ||
                                ((callerPkg == "android" || callerPkg == null) &&
                                    type in ALLOWED_SYSTEM_BRINGUP_TYPES)
                            if (allowBringup) {
                                return@intercept false
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked VivoBringupController.shouldPreventStartProcess ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoBringupController hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookFreezeStateHelper(classLoader: ClassLoader) {
        runCatching {
            val freezeCls = Class.forName(
                "com.android.server.am.FreezeStateHelperImpl",
                false,
                classLoader,
            )
            freezeDoUnfreezeMethod = runCatching {
                freezeCls.getDeclaredMethod(
                    "doUnfreezeBySupervisor",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()

            val brCount = hookKeepFrozenBroadcast(freezeCls)
            val unfreezeBrCount = hookUnfrozenByBroadcast(freezeCls)
            val svcCount = hookKeepFrozenService(freezeCls)
            val startSvcCount = hookKeepFrozenStartingService(freezeCls)
            val syncCount = hookFrozenPackageSync(freezeCls)
            module.log(
                Log.INFO,
                TAG,
                "Hooked FreezeStateHelperImpl (broadcast=$brCount, activeBr=$unfreezeBrCount, " +
                    "service=$svcCount, startService=$startSvcCount, sync=$syncCount)",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FreezeStateHelperImpl hook skipped: ${err.message}")
        }
    }

    private fun hookKeepFrozenBroadcast(freezeCls: Class<*>): Int {
        var hooked = 0
        for (method in freezeCls.declaredMethods) {
            if (method.name != "isKeepFrozenBroadcast") continue
            val params = method.parameterTypes
            if (params.size != 4 || params[2] != Boolean::class.javaPrimitiveType) continue

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled || !unfreezeEnabled || allowList.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val alreadyForce = chain.getArg(2) as? Boolean ?: false
                    if (!alreadyForce) {
                        val app = chain.getArg(1)
                        val targetPkg = extractPackageFromProcessRecord(app)
                        if (targetPkg != null && targetPkg in allowList) {
                            val bro = chain.getArg(0)
                            val intent = extractIntentFromBroadcastRecord(bro)
                            if (isFcmIntent(intent)) {
                                val args = arrayOf(
                                    bro,
                                    app,
                                    true, // forceUnfreeze = true -> unfreezes app immediately
                                    chain.getArg(3),
                                )
                                return@intercept chain.proceed(args)
                            }
                        }
                    }
                    chain.proceed()
                }
            hooked++
        }
        return hooked
    }

    private fun hookUnfrozenByBroadcast(freezeCls: Class<*>): Int {
        var hooked = 0
        for (method in freezeCls.declaredMethods) {
            if (method.name != "unFrozenByBroadcast") continue
            val params = method.parameterTypes
            // OS 5: (Object, ProcessRecord, String); OS 6/7: (Object, ProcessRecord, boolean, String)
            if (params.size !in 3..4 || params.last() != String::class.java) continue
            val hasMaxPendingBool = params.size == 4 && params[2] == Boolean::class.javaPrimitiveType

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled || !unfreezeEnabled || allowList.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val app = chain.getArg(1)
                    val targetPkg = extractPackageFromProcessRecord(app)
                    if (targetPkg != null && targetPkg in allowList) {
                        val bro = chain.getArg(0)
                        val intent = extractIntentFromBroadcastRecord(bro)
                        if (isFcmIntent(intent)) {
                            if (hasMaxPendingBool) {
                                if (chain.getArg(2) != true) {
                                    val args = arrayOf(bro, app, true, chain.getArg(3))
                                    return@intercept chain.proceed(args)
                                }
                            } else {
                                val original = chain.proceed() as? Boolean ?: false
                                if (original) return@intercept true
                                val uid = extractUidFromProcessRecord(app)
                                val reason = (chain.getArg(2) as? String) ?: "deliver Broadcast"
                                if (uid >= 0) {
                                    invokeDoUnfreezeBySupervisor(chain.thisObject, targetPkg, uid, 3, reason)
                                    return@intercept true
                                }
                                return@intercept false
                            }
                        }
                    }
                    chain.proceed()
                }
            hooked++
        }
        return hooked
    }

    private fun hookKeepFrozenService(freezeCls: Class<*>): Int {
        var hooked = 0
        for (method in freezeCls.declaredMethods) {
            if (method.name != "isKeepFrozenService") continue
            val params = method.parameterTypes
            if (params.size != 3 ||
                params[1] != Boolean::class.javaPrimitiveType ||
                params[2] != String::class.java
            ) {
                continue
            }

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled || !unfreezeEnabled || allowList.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val alreadyForce = chain.getArg(1) as? Boolean ?: false
                    val reason = chain.getArg(2) as? String
                    if (!alreadyForce && reason.equals("bring up service", ignoreCase = true)) {
                        val sr = chain.getArg(0)
                        val targetPkg = extractPackageFromServiceRecord(sr)
                        if (targetPkg != null && targetPkg in allowList) {
                            return@intercept chain.proceed(arrayOf(sr, true, reason))
                        }
                    }
                    chain.proceed()
                }
            hooked++
        }
        return hooked
    }

    private fun hookKeepFrozenStartingService(freezeCls: Class<*>): Int {
        var hooked = 0
        for (method in freezeCls.declaredMethods) {
            if (method.name != "isKeepFrozenStartingService") continue
            val params = method.parameterTypes
            if (params.size != 7 ||
                params[1] != Intent::class.java ||
                params[5] != Boolean::class.javaPrimitiveType
            ) {
                continue
            }

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled || !unfreezeEnabled || allowList.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val alreadyForce = chain.getArg(5) as? Boolean ?: false
                    if (!alreadyForce) {
                        val targetPkg = extractPackageFromServiceRecord(chain.getArg(0))
                        if (targetPkg != null && targetPkg in allowList) {
                            val intent = chain.getArg(1) as? Intent
                            val callingPkg = (chain.getArg(3) as? String)
                                ?: extractPackageFromProcessRecord(chain.getArg(2))
                            val allowUnfreeze = isFcmOrSyncServiceIntent(intent) ||
                                callingPkg == FeatureRegistry.PKG_GMS ||
                                callingPkg == PKG_GSF ||
                                callingPkg == "android" ||
                                callingPkg == targetPkg
                            if (allowUnfreeze) {
                                val args = Array<Any?>(7) { i -> chain.getArg(i) }
                                args[5] = true
                                return@intercept chain.proceed(args)
                            }
                        }
                    }
                    chain.proceed()
                }
            hooked++
        }
        return hooked
    }

    private fun hookFrozenPackageSync(freezeCls: Class<*>): Int {
        var hooked = 0
        for (method in freezeCls.declaredMethods) {
            if (method.name != "isFrozenPackageSync") continue
            if (method.parameterTypes.size != 1) continue

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (cleanedUp || !enabled || !unfreezeEnabled || allowList.isEmpty()) {
                        return@intercept chain.proceed()
                    }
                    val op = chain.getArg(0) ?: return@intercept chain.proceed()
                    val owningPkg = extractOwningPackageFromSyncOp(op)
                    if (owningPkg == null || owningPkg !in allowList) {
                        return@intercept chain.proceed()
                    }
                    val isFrozen = chain.proceed() as? Boolean ?: false
                    if (!isFrozen) {
                        return@intercept false
                    }
                    val owningUid = extractOwningUidFromSyncOp(op)
                    if (owningUid < 0) {
                        return@intercept true
                    }
                    invokeDoUnfreezeBySupervisor(chain.thisObject, owningPkg, owningUid, 100, "fcmfix_sync")
                    if (allowForceStopWakeEnabled) {
                        clearStoppedStateIfNeeded(owningPkg)
                    }
                    if (lowBatteryStandbyEnabled) {
                        schedulePostFcmStandby(owningPkg)
                    }
                    HookImpactReporter.record(
                        metricKey = ImpactMetric.FCM_WAKES.key,
                        cooldownMs = 2_000L,
                        cooldownKey = "fcm_sync_$owningPkg",
                    )
                    false
                }
            hooked++
        }
        return hooked
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoJobScheduler(classLoader: ClassLoader) {
        runCatching {
            val jobCls = Class.forName(
                "com.android.server.job.VivoJobSchedulerServiceImpl",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in jobCls.declaredMethods) {
                if (method.name != "onFrozenPackage") continue
                val params = method.parameterTypes
                // OS 5: (String, int, boolean); OS 6: (..., boolean enablePreReleaseRes); OS 7: (..., boolean isSystemApp)
                if (params.size !in 3..5 ||
                    params[0] != String::class.java ||
                    params[2] != Boolean::class.javaPrimitiveType
                ) {
                    continue
                }
                val hasPreReleaseFlag = params.size >= 4 && params[3] == Boolean::class.javaPrimitiveType

                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp || !enabled || !unfreezeEnabled || allowList.isEmpty()) {
                            return@intercept chain.proceed()
                        }
                        val isFrozen = chain.getArg(2) as? Boolean ?: false
                        if (!isFrozen) return@intercept chain.proceed()
                        // On OS 6/7 when enablePreReleaseRes == true, jobs are paused & restored rather than permanently canceled
                        if (hasPreReleaseFlag && (chain.getArg(3) as? Boolean == true)) {
                            return@intercept chain.proceed()
                        }
                        val pkg = chain.getArg(0) as? String
                        if (pkg != null && pkg in allowList) {
                            return@intercept 0
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked VivoJobSchedulerServiceImpl.onFrozenPackage ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoJobSchedulerServiceImpl hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoFcmGoldPass(classLoader: ClassLoader) {
        val goldPassCls = runCatching {
            Class.forName("com.android.server.am.VivoFcmGoldPassSupervisor", false, classLoader)
        }.getOrNull() ?: return // OriginOS 5 only; removed in OriginOS 6/7

        runCatching {
            var hooked = 0
            for (method in goldPassCls.declaredMethods) {
                if (method.name != "allowDeliverFcmBroadcast") continue
                val params = method.parameterTypes
                if (params.size != 2 ||
                    params[0] != Intent::class.java ||
                    params[1] != String::class.java
                ) {
                    continue
                }
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp || !enabled || !vivoBypassEnabled || !unfreezeEnabled || allowList.isEmpty()) {
                            return@intercept chain.proceed()
                        }
                        val targetPkg = chain.getArg(1) as? String
                        val intent = chain.getArg(0) as? Intent
                        if (targetPkg != null && targetPkg in allowList && isFcmIntent(intent)) {
                            return@intercept true
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked VivoFcmGoldPassSupervisor.allowDeliverFcmBroadcast ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoFcmGoldPassSupervisor hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookNotificationManager(classLoader: ClassLoader) {
        runCatching {
            val nmsCls = Class.forName(
                "com.android.server.notification.NotificationManagerService",
                false,
                classLoader,
            )
            // Prefer the 9-param OriginOS Android 16 method (8-param delegates to it)
            val candidates = nmsCls.declaredMethods.filter { m ->
                m.name == "cancelAllNotificationsInt" &&
                    m.parameterTypes.size >= 8 &&
                    m.parameterTypes[2] == String::class.java &&
                    m.parameterTypes[7] == Int::class.javaPrimitiveType
            }
            val target = candidates.maxByOrNull { it.parameterTypes.size } ?: return

            module.hook(target)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (enabled && keepNotifEnabled && allowList.isNotEmpty()) {
                        val pkg = chain.getArg(2) as? String
                        val reason = chain.getArg(7) as? Int ?: -1
                        if (pkg != null && pkg in allowList && reason in SWIPE_CANCEL_REASONS) {
                            return@intercept null
                        }
                    }
                    chain.proceed()
                }

            module.log(
                Log.INFO,
                TAG,
                "Hooked NotificationManagerService.cancelAllNotificationsInt (params=${target.parameterTypes.size})",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NotificationManagerService keep-notif hook skipped: ${err.message}")
        }
    }

    private fun handleManualReconnectRequest() {
        val raw = runCatching {
            prefsProvider()?.getString(HookPreferences.KEY_FCM_RECONNECT_REQUEST, null)
        }.getOrNull() ?: return

        if (raw == lastReconnectToken) return
        lastReconnectToken = raw

        val ts = raw.toLongOrNull() ?: return
        if (abs(System.currentTimeMillis() - ts) > 30_000L) return

        mainHandler.post {
            if (cleanedUp) return@post
            val ctx = systemContext ?: return@post
            val token = Binder.clearCallingIdentity()
            try {
                val intent = Intent(ACTION_GCM_RECONNECT).apply {
                    setPackage(FeatureRegistry.PKG_GMS)
                }
                val userAll = runCatching {
                    UserHandle::class.java.getField("ALL").get(null) as? UserHandle
                }.getOrNull()
                if (userAll != null) {
                    val sendAsUser = Context::class.java.getMethod(
                        "sendBroadcastAsUser",
                        Intent::class.java,
                        UserHandle::class.java,
                    )
                    sendAsUser.invoke(ctx, intent, userAll)
                } else {
                    ctx.sendBroadcast(intent)
                }
                module.log(Log.INFO, TAG, "Dispatched manual GCM_RECONNECT broadcast to GMS")
            } catch (err: Throwable) {
                module.log(Log.WARN, TAG, "Failed to dispatch GCM_RECONNECT", err)
            } finally {
                Binder.restoreCallingIdentity(token)
            }
        }
    }

    private fun findAppOpParamIndex(params: Array<Class<*>>, intentIdx: Int): Int {
        // In Android 14-16 BroadcastController.broadcastIntentLocked:
        // ... String[] requiredPermissions, String[] excludedPermissions, String[] excludedPackages, int appOp ...
        val strArrayCls = Array<String>::class.java
        var lastStrArrayIdx = -1
        for (i in (intentIdx + 1) until params.size) {
            if (params[i] == strArrayCls) {
                lastStrArrayIdx = i
            } else if (lastStrArrayIdx >= 0 && params[i] == Int::class.javaPrimitiveType) {
                return i
            }
        }
        return -1
    }

    private fun extractIntentFromBroadcastRecord(record: Any?): Intent? {
        if (record == null) return null
        val field = broadcastRecordIntentField ?: runCatching {
            record.javaClass.getDeclaredField("intent").apply { isAccessible = true }
        }.getOrNull()?.also { broadcastRecordIntentField = it } ?: return null
        return runCatching { field.get(record) as? Intent }.getOrNull()
    }

    private fun extractPackageFromProcessRecord(app: Any?): String? {
        if (app == null) return null
        val field = processRecordInfoField ?: runCatching {
            app.javaClass.getDeclaredField("info").apply { isAccessible = true }
        }.getOrNull()?.also { processRecordInfoField = it } ?: return null
        val appInfo = runCatching { field.get(app) as? ApplicationInfo }.getOrNull()
        return appInfo?.packageName
    }

    private fun extractUidFromProcessRecord(app: Any?): Int {
        if (app == null) return -1
        val uidField = processRecordUidField ?: runCatching {
            app.javaClass.getDeclaredField("uid").apply { isAccessible = true }
        }.getOrNull()?.also { processRecordUidField = it }
        val uid = runCatching { uidField?.getInt(app) }.getOrNull()
        if (uid != null && uid >= 0) return uid
        val infoField = processRecordInfoField ?: runCatching {
            app.javaClass.getDeclaredField("info").apply { isAccessible = true }
        }.getOrNull()?.also { processRecordInfoField = it }
        return runCatching { (infoField?.get(app) as? ApplicationInfo)?.uid }.getOrNull() ?: -1
    }

    private fun extractPackageFromServiceRecord(sr: Any?): String? {
        if (sr == null) return null
        val pkgField = serviceRecordPackageField ?: runCatching {
            sr.javaClass.getDeclaredField("packageName").apply { isAccessible = true }
        }.getOrNull()?.also { serviceRecordPackageField = it }
        val pkg = runCatching { pkgField?.get(sr) as? String }.getOrNull()
        if (!pkg.isNullOrEmpty()) return pkg
        val appInfoField = serviceRecordAppInfoField ?: runCatching {
            sr.javaClass.getDeclaredField("appInfo").apply { isAccessible = true }
        }.getOrNull()?.also { serviceRecordAppInfoField = it }
        return runCatching { (appInfoField?.get(sr) as? ApplicationInfo)?.packageName }.getOrNull()
    }

    private fun extractOwningPackageFromSyncOp(op: Any?): String? {
        if (op == null) return null
        val field = syncOpOwningPackageField ?: runCatching {
            op.javaClass.getDeclaredField("owningPackage").apply { isAccessible = true }
        }.getOrNull()?.also { syncOpOwningPackageField = it } ?: return null
        return runCatching { field.get(op) as? String }.getOrNull()
    }

    private fun extractOwningUidFromSyncOp(op: Any?): Int {
        if (op == null) return -1
        val field = syncOpOwningUidField ?: runCatching {
            op.javaClass.getDeclaredField("owningUid").apply { isAccessible = true }
        }.getOrNull()?.also { syncOpOwningUidField = it } ?: return -1
        return runCatching { field.getInt(op) }.getOrNull() ?: -1
    }

    private fun invokeDoUnfreezeBySupervisor(
        helper: Any?,
        pkg: String,
        uid: Int,
        reasonCode: Int,
        reason: String,
    ) {
        val target = helper ?: return
        val method = freezeDoUnfreezeMethod ?: return
        runCatching {
            method.invoke(target, pkg, uid, reasonCode, reason)
        }
    }

    private fun resolveTargetPackage(intent: Intent): String? {
        intent.`package`?.takeIf { it.isNotEmpty() }?.let { return it }
        intent.component?.packageName?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    private fun isFcmIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action.endsWith(ACTION_C2DM_RECEIVE_SUFFIX) ||
            action.endsWith(ACTION_C2DM_REGISTRATION_SUFFIX) ||
            action == ACTION_FIREBASE_MESSAGING ||
            action == ACTION_FIREBASE_INSTANCE_ID ||
            action == ACTION_GCM_TASK_READY ||
            action == ACTION_GCM_SERVICE_INIT
    }

    private fun isFcmOrSyncServiceIntent(intent: Intent?): Boolean {
        if (isFcmIntent(intent)) return true
        val action = intent?.action ?: return false
        return action == ACTION_SYNC_ADAPTER ||
            action == ACTION_VIVO_JOB_SERVICE ||
            action == ACTION_ACCOUNT_AUTHENTICATOR
    }

    companion object {
        private const val TAG = "OriginHooks/FcmSystem"
        private const val OP_POST_NOTIFICATION = 11
        private const val PKG_GSF = "com.google.android.gsf"
        private const val ACTION_C2DM_RECEIVE_SUFFIX = ".android.c2dm.intent.RECEIVE"
        private const val ACTION_C2DM_REGISTRATION_SUFFIX = ".android.c2dm.intent.REGISTRATION"
        private const val ACTION_FIREBASE_MESSAGING = "com.google.firebase.MESSAGING_EVENT"
        private const val ACTION_FIREBASE_INSTANCE_ID = "com.google.firebase.INSTANCE_ID_EVENT"
        private const val ACTION_GCM_TASK_READY = "com.google.android.gms.gcm.ACTION_TASK_READY"
        private const val ACTION_GCM_SERVICE_INIT = "com.google.android.gms.gcm.SERVICE_ACTION_INITIALIZE"
        private const val ACTION_SYNC_ADAPTER = "android.content.SyncAdapter"
        private const val ACTION_VIVO_JOB_SERVICE = "android.vivo.JobService"
        private const val ACTION_ACCOUNT_AUTHENTICATOR = "android.accounts.AccountAuthenticator"
        const val ACTION_GCM_RECONNECT = "com.google.android.intent.action.GCM_RECONNECT"

        private val ALLOWED_SYSTEM_BRINGUP_TYPES = setOf(
            "broadcast",
            "service",
            "syncservice",
            "jobservice",
            "accountservice",
            "provider",
        )
        private val SWIPE_CANCEL_REASONS = setOf(5, 10020, 10021)
        // User 0 (primary) and User 999 (Vivo App Clone / Dual App)
        private val TARGET_USER_IDS = intArrayOf(0, 999)
    }
}
