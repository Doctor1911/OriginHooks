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
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import kotlin.math.abs

/**
 * Feature #10 (system_server side): FCMFix optimized specifically for Vivo OriginOS (Android 16).
 *
 * Combines core AOSP FCM wake-up fixes with 3 OriginOS-specific bypasses discovered directly in
 * /system/framework/vivo-services.jar:
 *  1. BroadcastController.broadcastIntentLocked:
 *     Adds FLAG_INCLUDE_STOPPED_PACKAGES and sets appOp = OP_POST_NOTIFICATION (11) for allow-listed
 *     apps receiving FCM actions.
 *  2. VivoBroadcastQueueModernImpl.filterBroadcastIfNeed:
 *     Bypasses OriginOS CN autostart filter (which Vivo only exempted for TW ROMs) for FCM broadcasts.
 *  3. VivoBringupController.shouldPreventStartProcess:
 *     Bypasses VivoFirewall preventing GMS / self-receiver from bringing up allow-listed apps'
 *     FCM messaging services.
 *  4. FreezeStateHelperImpl.isKeepFrozenBroadcast:
 *     Forces forceUnfreeze = true when an FCM broadcast targets a frozen allow-listed app so
 *     OriginOS QuickFrozen immediately thaws the process and delivers the push on time.
 *  5. NotificationManagerService.cancelAllNotificationsInt (optional):
 *     Keeps notifications of allow-listed apps when swiped away from Recents.
 *  6. Live manual GCM_RECONNECT broadcaster triggered via RemotePreferences.
 */
class FcmFixSystemHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FCM_FIX)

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

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        systemClassLoader = classLoader
        reloadConfig()
        hookActivityManagerContext(classLoader)
        hookPackageStoppedState(classLoader)
        hookBroadcastController(classLoader)
        hookVivoBroadcastQueue(classLoader)
        hookVivoBringupController(classLoader)
        hookFreezeStateHelper(classLoader)
        hookNotificationManager(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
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
        if (!enabled || !allowForceStopWakeEnabled) return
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
        pendingStandbyRunnables.remove(pkg)?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingStandbyRunnables.remove(pkg)
            if (!enabled || !lowBatteryStandbyEnabled || pkg !in allowList) return@Runnable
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
                if (params.size != 6) continue
                if (params[0] != String::class.java ||
                    !ComponentInfo::class.java.isAssignableFrom(params[1]) ||
                    params[2] != String::class.java
                ) {
                    continue
                }

                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!enabled || !vivoBypassEnabled || allowList.isEmpty()) {
                            return@intercept chain.proceed()
                        }
                        val callerPkg = chain.getArg(0) as? String
                        val bringupSide = chain.getArg(1) as? ComponentInfo
                        val type = chain.getArg(2) as? String
                        val targetPkg = bringupSide?.applicationInfo?.packageName
                        if (targetPkg != null && targetPkg in allowList) {
                            val allowBringup = callerPkg == FeatureRegistry.PKG_GMS ||
                                callerPkg == targetPkg ||
                                (callerPkg == "android" && (type == "broadcast" || type == "service"))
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
            var hooked = 0
            for (method in freezeCls.declaredMethods) {
                if (method.name != "isKeepFrozenBroadcast") continue
                val params = method.parameterTypes
                if (params.size != 4 || params[2] != Boolean::class.javaPrimitiveType) continue

                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!enabled || !unfreezeEnabled || allowList.isEmpty()) {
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
            module.log(Log.INFO, TAG, "Hooked FreezeStateHelperImpl.isKeepFrozenBroadcast ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FreezeStateHelperImpl hook skipped: ${err.message}")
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

    private fun resolveTargetPackage(intent: Intent): String? {
        intent.`package`?.takeIf { it.isNotEmpty() }?.let { return it }
        intent.component?.packageName?.takeIf { it.isNotEmpty() }?.let { return it }
        return null
    }

    private fun isFcmIntent(intent: Intent?): Boolean {
        val action = intent?.action ?: return false
        return action.endsWith(ACTION_C2DM_RECEIVE_SUFFIX) ||
            action == ACTION_FIREBASE_MESSAGING ||
            action == ACTION_FIREBASE_INSTANCE_ID
    }

    companion object {
        private const val TAG = "OriginHooks/FcmSystem"
        private const val OP_POST_NOTIFICATION = 11
        private const val ACTION_C2DM_RECEIVE_SUFFIX = ".android.c2dm.intent.RECEIVE"
        private const val ACTION_FIREBASE_MESSAGING = "com.google.firebase.MESSAGING_EVENT"
        private const val ACTION_FIREBASE_INSTANCE_ID = "com.google.firebase.INSTANCE_ID_EVENT"
        const val ACTION_GCM_RECONNECT = "com.google.android.intent.action.GCM_RECONNECT"

        private val SWIPE_CANCEL_REASONS = setOf(5, 10020, 10021)
        // User 0 (primary) and User 999 (Vivo App Clone / Dual App)
        private val TARGET_USER_IDS = intArrayOf(0, 999)
    }
}
