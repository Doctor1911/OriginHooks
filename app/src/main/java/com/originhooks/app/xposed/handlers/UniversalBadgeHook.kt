package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.service.notification.StatusBarNotification
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.concurrent.ConcurrentHashMap

/**
 * Feature #25 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Universal Accurate App Icon Notification Badges (All Apps).
 *
 * On OriginOS CN, `BBKLauncher2` (`NotificationBadgeManager`) only shows accurate counts for apps
 * that integrate Vivo's proprietary badge SDK or pass through `com.vivo.abe`; many global apps
 * (Messenger, Telegram, Discord, Gmail, etc.) either show no count or get stuck at `1`.
 *
 * Verified identical across OriginOS 5 & OriginOS 6:
 * - `BBKLauncher2`'s `NotificationBadgeManager.onReceive` listens for
 *   `"abe.action.CHANGE_APPLICATION_NOTIFICATION_NUM"` with extras `"package"`, `"class"`,
 *   `"badgenumber"`, `"userId"`.
 * - Running inside `system_server` (UID 1000 automatically satisfies `com.vivo.abe.permission.launcher.notification.num`),
 *   we observe `NotificationManagerService` notification posts/removals, compute the exact live
 *   active notification count from `mNotificationList` (summing `max(1, notification.number)` for
 *   non-summary, non-ongoing notifications), and push the exact badge count directly to
 *   `com.bbk.launcher2` — even if `com.vivo.abe` is disabled!
 */
class UniversalBadgeHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_UNIVERSAL_BADGE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var selectedPackages: Set<String> = emptySet()

    @Volatile private var nmsInstance: Any? = null
    @Volatile private var nmsContextField: Field? = null
    @Volatile private var nmsNotifListField: Field? = null
    @Volatile private var nmsGetContextMethod: Method? = null
    @Volatile private var recordGetSbnMethod: Method? = null
    @Volatile private var recordSbnField: Field? = null

    private val launchClassesCache = ConcurrentHashMap<String, List<String>>()
    private val lastSentCount = ConcurrentHashMap<String, Int>()
    private val syncedBadgeStateKeys = ConcurrentHashMap.newKeySet<String>()
    private val pendingUpdates = ConcurrentHashMap<String, Runnable>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookNotificationManagerService(classLoader)
        hookSupportBadgeWhitelist(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BADGE_ALL_APPS ||
            key == HookPreferences.KEY_BADGE_APP_LIST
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
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BADGE_ALL_APPS, true)
        }.getOrDefault(true)
        selectedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_BADGE_APP_LIST, "") }.getOrNull(),
        )
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookNotificationManagerService(cl: ClassLoader) {
        runCatching {
            val nmsCls = Class.forName("com.android.server.notification.NotificationManagerService", false, cl)
            nmsNotifListField = findFieldInHierarchy(nmsCls, "mNotificationList")
            nmsContextField = findFieldInHierarchy(nmsCls, "mContext")
            nmsGetContextMethod = runCatching { nmsCls.getMethod("getContext") }.getOrNull()

            var hooked = 0
            // 1. Hook NotificationManagerService.notifyListenersPostedAndLogLocked (PRIMARY path for
            //    ALL normal posted notifications on BOTH OS 5 & OS 6! Previously we only hooked
            //    NotificationListeners.notifyPostedLocked which normal posts NEVER call!)
            for (method in nmsCls.declaredMethods) {
                if (method.name == "notifyListenersPostedAndLogLocked" && method.parameterCount >= 1) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (nmsInstance == null) nmsInstance = chain.thisObject
                            val res = chain.proceed()
                            if (enabled) {
                                val sbn = extractSbn(chain.getArg(0))
                                if (sbn != null) {
                                    val pkg = sbn.packageName
                                    if (!pkg.isNullOrEmpty()) {
                                        scheduleBadgeSync(pkg, extractUserId(sbn))
                                    }
                                }
                            }
                            res
                        }
                    hooked++
                }
            }

            // 2. Hook NotificationListeners.prepareNotifyPostedLocked & notifyRemovedLocked
            //    (covers removals, unsnoozes, and any non-PostNotificationRunnable posts on OS 5 & OS 6)
            val listenersCls = Class.forName(
                "com.android.server.notification.NotificationManagerService\$NotificationListeners",
                false,
                cl,
            )
            val outerField = listenersCls.declaredFields.firstOrNull { it.name.startsWith("this$") }
                ?.apply { isAccessible = true }

            for (method in listenersCls.declaredMethods) {
                if (method.name != "prepareNotifyPostedLocked" &&
                    method.name != "notifyPostedLocked" &&
                    method.name != "notifyRemovedLocked"
                ) {
                    continue
                }
                if (method.parameterCount < 1) continue
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (enabled) {
                            if (nmsInstance == null && outerField != null) {
                                nmsInstance = runCatching { outerField.get(chain.thisObject) }.getOrNull()
                            }
                            val rec = chain.getArg(0)
                            val sbn = extractSbn(rec)
                            if (sbn != null) {
                                val pkg = sbn.packageName
                                val uid = extractUserId(sbn)
                                if (!pkg.isNullOrEmpty()) {
                                    scheduleBadgeSync(pkg, uid)
                                }
                            }
                        }
                        res
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked NMS badge sync ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "UniversalBadgeHook skipped: ${err.message}")
        }
    }

    /**
     * OriginOS 6 (`VivoPreferencesHelperImpl.supportBadge` & `PreferencesHelper.supportBadge`):
     * On OriginOS CN (`IS_VOS == false`), `supportBadge(pkg)` returns `false` unless `pkg` is in
     * Vivo's hardcoded CN whitelist or holds `com.vivo.notification.permission.BADGE_ICON`.
     * When `supportBadge(pkg)` is `false`, `BBKLauncher2` (`o1.g`) caches `FALSE` and hides ALL
     * badges for global apps like Telegram, Discord, Gmail, etc. AND omits them from Settings -> Huy hiệu!
     * Gracefully skipped on OriginOS 5 where `supportBadge` does not exist.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSupportBadgeWhitelist(cl: ClassLoader) {
        val targetClasses = listOf(
            "com.android.server.notification.VivoPreferencesHelperImpl",
            "com.android.server.notification.PreferencesHelper",
        )
        var totalHooked = 0
        for (clsName in targetClasses) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                val ctxField = findFieldInHierarchy(cls, "mContext")
                for (method in cls.declaredMethods) {
                    if (method.name == "supportBadge" &&
                        method.parameterCount == 1 &&
                        method.parameterTypes[0] == String::class.java
                    ) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val pkg = chain.getArg(0) as? String
                                if (enabled && !pkg.isNullOrEmpty() && pkg !in EXCLUDED_PACKAGES) {
                                    val ctx = runCatching { ctxField?.get(chain.thisObject) as? Context }.getOrNull()
                                        ?: nmsInstance?.let { resolveNmsContext(it) }
                                    val targeted = if (allAppsMode) {
                                        pkg in selectedPackages || (ctx == null) || isUserOrLaunchableApp(ctx, pkg)
                                    } else {
                                        pkg in selectedPackages
                                    }
                                    if (targeted) {
                                        return@intercept true
                                    }
                                }
                                chain.proceed()
                            }
                        totalHooked++
                    }
                }
            }
        }
        if (totalHooked > 0) {
            module.log(Log.INFO, TAG, "Hooked supportBadge whitelist bypass ($totalHooked methods)")
        } else {
            module.log(Log.DEBUG, TAG, "supportBadge method not present on this OS build (OS 5 path)")
        }
    }

    private fun scheduleBadgeSync(pkg: String, userId: Int) {
        if (pkg in EXCLUDED_PACKAGES) return
        val cacheKey = "$pkg|$userId"
        pendingUpdates.remove(cacheKey)?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            pendingUpdates.remove(cacheKey)
            syncBadgeForPackage(pkg, userId)
        }
        pendingUpdates[cacheKey] = r
        // 300ms debounce so our accurate count runs AFTER any stale com.vivo.abe 0/1 broadcast
        mainHandler.postDelayed(r, 300L)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun syncBadgeForPackage(pkg: String, userId: Int) {
        if (!enabled) return
        val nms = nmsInstance ?: return
        val ctx = resolveNmsContext(nms) ?: return

        val targeted = if (allAppsMode) {
            pkg in selectedPackages || isUserOrLaunchableApp(ctx, pkg)
        } else {
            pkg in selectedPackages
        }
        if (!targeted) return

        val launchClasses = resolveLaunchClassNames(ctx, pkg)
        if (launchClasses.isEmpty()) return
        val count = computeActiveBadgeCount(nms, pkg, userId)
        val cacheKey = "$pkg|$userId"
        val prev = lastSentCount[cacheKey]
        if (prev == count && count == 0) return
        lastSentCount[cacheKey] = count

        val token = Binder.clearCallingIdentity()
        try {
            val userAll = runCatching {
                UserHandle::class.java.getField("ALL").get(null) as? UserHandle
            }.getOrNull()
            val sendAsUser = if (userAll != null) {
                runCatching {
                    Context::class.java.getMethod(
                        "sendBroadcastAsUser",
                        Intent::class.java,
                        UserHandle::class.java,
                    )
                }.getOrNull()
            } else {
                null
            }
            val targetUserHandle = runCatching {
                UserHandle::class.java.getMethod("of", Int::class.javaPrimitiveType).invoke(null, userId) as? UserHandle
            }.getOrNull()

            // On OriginOS 6+ (API 36), notify BBKLauncher2's NotificationBadgeSwitchManager via
            // APP_BADGE_STATE_CHANGE broadcast so it shows badges immediately without restart.
            // On OriginOS 5 (API 35), BBKLauncher2 reads `content://com.android.systemui.desktopiconprovider/desktopIcon`
            // via ContentObserver — inserting (uid, pkg, isOn="true") enables the app's badge switch live!
            val firstSyncForPkg = count > 0 && syncedBadgeStateKeys.add(cacheKey)
            val needOs6EnableBroadcast = Build.VERSION.SDK_INT >= 36 && firstSyncForPkg
            if (Build.VERSION.SDK_INT <= 35 && firstSyncForPkg) {
                ensureOs5DesktopIconBadgeEnabled(ctx, pkg, userId)
            }

            for (launchCls in launchClasses) {
                if (needOs6EnableBroadcast) {
                    val stateIntent = Intent(ACTION_APP_BADGE_STATE_CHANGE).apply {
                        setPackage(FeatureRegistry.PKG_BBK_LAUNCHER)
                        putExtra("APP_BADGE_ENABLE_PKG", pkg)
                        putExtra("APP_BADGE_ENABLE_CLASS", launchCls)
                        putExtra("APP_BADGE_ENABLE_STATE", 1)
                        if (targetUserHandle != null) {
                            putExtra("APP_BADGE_ENABLE_UID", targetUserHandle)
                        }
                    }
                    if (sendAsUser != null && userAll != null) {
                        runCatching { sendAsUser.invoke(ctx, stateIntent, userAll) }
                    } else {
                        runCatching { ctx.sendBroadcast(stateIntent) }
                    }
                }

                val intent = Intent(ACTION_CHANGE_NOTIFICATION_NUM).apply {
                    setPackage(FeatureRegistry.PKG_BBK_LAUNCHER)
                    putExtra("package", pkg)
                    putExtra("class", launchCls)
                    putExtra("badgenumber", count)
                    putExtra("userId", userId)
                }
                if (sendAsUser != null && userAll != null) {
                    sendAsUser.invoke(ctx, intent, userAll)
                } else {
                    ctx.sendBroadcast(intent)
                }
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "Badge broadcast failed for $pkg: ${err.message}")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    @SuppressLint("PrivateApi")
    private fun ensureOs5DesktopIconBadgeEnabled(ctx: Context, pkg: String, userId: Int) {
        runCatching {
            val uid = resolvePackageUid(ctx, pkg, userId)
            if (uid <= 0) return
            val cv = ContentValues().apply {
                put("uid", uid)
                put("pkg", pkg)
                put("isOn", "true")
            }
            ctx.contentResolver.insert(OS5_DESKTOP_ICON_URI, cv)
        }
    }

    @SuppressLint("PrivateApi")
    private fun resolvePackageUid(ctx: Context, pkg: String, userId: Int): Int {
        val pm = ctx.packageManager
        val asUser = runCatching {
            val m = pm.javaClass.getMethod(
                "getPackageUidAsUser",
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            (m.invoke(pm, pkg, userId) as? Int) ?: -1
        }.getOrDefault(-1)
        if (asUser > 0) return asUser
        return runCatching {
            val baseUid = pm.getApplicationInfo(pkg, 0).uid
            if (userId > 0) userId * 100000 + (baseUid % 100000) else baseUid
        }.getOrDefault(-1)
    }

    private fun computeActiveBadgeCount(nms: Any, pkg: String, userId: Int): Int {
        val listObj = runCatching { nmsNotifListField?.get(nms) }.getOrNull() as? List<*> ?: return 0
        // Snapshot safely to avoid ConcurrentModificationException
        val snapshot = runCatching { ArrayList<Any?>(listObj) }.getOrNull() ?: return 0
        var total = 0
        var summaryFallback = 0
        for (rec in snapshot) {
            val sbn = extractSbn(rec) ?: continue
            if (sbn.packageName != pkg) continue
            if (extractUserId(sbn) != userId) continue
            val n = sbn.notification ?: continue
            // Skip persistent foreground/ongoing service notifications
            if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) continue
            if ((n.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) continue
            val num = if (n.number > 1) n.number else 1
            if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) {
                summaryFallback += num
            } else {
                total += num
            }
        }
        val finalCount = if (total > 0) total else summaryFallback
        return finalCount.coerceIn(0, 999)
    }

    /**
     * Resolves ALL enabled `ACTION_MAIN` + `CATEGORY_LAUNCHER` activity/alias class names for `pkg`.
     * Crucial for apps like Telegram (`org.telegram.messenger`) that use `<activity-alias>` icons
     * (e.g. `DefaultIcon`) where `getLaunchIntentForPackage` alone can miss the icon on the desktop.
     */
    private fun resolveLaunchClassNames(ctx: Context, pkg: String): List<String> {
        launchClassesCache[pkg]?.let { return it }
        val result = LinkedHashSet<String>()
        runCatching {
            val query = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(pkg)
            }
            val infos = ctx.packageManager.queryIntentActivities(query, 0)
            for (ri in infos) {
                val name = ri.activityInfo?.name
                if (!name.isNullOrEmpty()) result.add(name)
            }
        }
        runCatching {
            ctx.packageManager.getLaunchIntentForPackage(pkg)?.component?.className
                ?.takeIf { it.isNotEmpty() }
                ?.let { result.add(it) }
        }
        val list = result.toList()
        launchClassesCache[pkg] = list
        return list
    }

    private fun isUserOrLaunchableApp(ctx: Context, pkg: String): Boolean = runCatching {
        val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
        val isUser = (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        isUser || resolveLaunchClassNames(ctx, pkg).isNotEmpty()
    }.getOrDefault(false)

    private fun resolveNmsContext(nms: Any): Context? = runCatching {
        (nmsGetContextMethod?.invoke(nms) as? Context)
            ?: (nmsContextField?.get(nms) as? Context)
    }.getOrNull()

    private fun extractSbn(rec: Any?): StatusBarNotification? {
        if (rec == null) return null
        if (rec is StatusBarNotification) return rec
        return runCatching {
            val m = recordGetSbnMethod ?: runCatching {
                rec.javaClass.getMethod("getSbn")
            }.getOrNull()?.also { recordGetSbnMethod = it }
            (m?.invoke(rec) as? StatusBarNotification) ?: run {
                val f = recordSbnField ?: findFieldInHierarchy(rec.javaClass, "sbn")?.also { recordSbnField = it }
                f?.get(rec) as? StatusBarNotification
            }
        }.getOrNull()
    }

    private fun extractUserId(sbn: StatusBarNotification): Int = runCatching {
        val getIdentifier = UserHandle::class.java.getMethod("getIdentifier")
        (getIdentifier.invoke(sbn.user) as? Int) ?: 0
    }.getOrDefault(0)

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
        private const val TAG = "OriginHooks/UniversalBadge"
        private const val ACTION_CHANGE_NOTIFICATION_NUM = "abe.action.CHANGE_APPLICATION_NOTIFICATION_NUM"
        private const val ACTION_APP_BADGE_STATE_CHANGE = "android.app.action.APP_BADGE_STATE_CHANGE"
        private val OS5_DESKTOP_ICON_URI: Uri =
            Uri.parse("content://com.android.systemui.desktopiconprovider/desktopIcon")

        private val EXCLUDED_PACKAGES = setOf(
            "android",
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            FeatureRegistry.PKG_BBK_LAUNCHER,
            "com.android.providers.downloads",
            "com.vivo.abe",
        )
    }
}

/**
 * OriginOS 5 (`com.android.systemui`) companion for `UniversalBadgeHook`:
 * On OriginOS 5 (`SystemUI 15.0.5.230`), Vivo's badge whitelist lives in
 * `com.vivo.systemui.statusbar.notification.NotificationOpsManager` (`isShowVivoBadgeEnable`,
 * `isDesktopAppIconBadgeEnable`, `shouldOpenBadgeSwitch`, `isSupportBadge`, `isBadgeIconDefaultOn`)
 * instead of `system_server`'s `VivoPreferencesHelperImpl.supportBadge` (OS 6).
 * Gracefully skipped on OriginOS 6 where `NotificationOpsManager` is absent.
 */
class UniversalBadgeSystemUiHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_UNIVERSAL_BADGE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var selectedPackages: Set<String> = emptySet()

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(cl: ClassLoader) {
        reloadConfig()
        runCatching {
            val cls = Class.forName(
                "com.vivo.systemui.statusbar.notification.NotificationOpsManager",
                false,
                cl,
            )
            val ctxField = runCatching {
                cls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull()
            val targetMethods = setOf(
                "isShowVivoBadgeEnable",
                "isDesktopAppIconBadgeEnable",
                "isDesktopAppIconBadgeEnableForLocal",
                "shouldOpenBadgeSwitch",
                "isSupportBadge",
                "isBadgeIconDefaultOn",
            )
            var hooked = 0
            for (method in cls.declaredMethods) {
                if (method.name !in targetMethods) continue
                if (method.returnType != Boolean::class.javaPrimitiveType) continue
                if (method.parameterCount < 1 || method.parameterTypes[0] != String::class.java) continue
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val pkg = chain.getArg(0) as? String
                        if (enabled && !pkg.isNullOrEmpty() && pkg !in EXCLUDED_PACKAGES) {
                            val ctx = runCatching { ctxField?.get(chain.thisObject) as? Context }.getOrNull()
                            val targeted = if (allAppsMode) {
                                pkg in selectedPackages || ctx == null || isUserApp(ctx, pkg)
                            } else {
                                pkg in selectedPackages
                            }
                            if (targeted) {
                                return@intercept true
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked OS5 NotificationOpsManager badge whitelist ($hooked methods)")
            }
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "OS5 NotificationOpsManager not present (expected on OS6): ${err.message}")
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BADGE_ALL_APPS ||
            key == HookPreferences.KEY_BADGE_APP_LIST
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
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BADGE_ALL_APPS, true)
        }.getOrDefault(true)
        selectedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_BADGE_APP_LIST, "") }.getOrNull(),
        )
    }

    private fun isUserApp(ctx: Context, pkg: String): Boolean = runCatching {
        val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
        (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/UniversalBadgeSysUI"
        private val EXCLUDED_PACKAGES = setOf(
            "android",
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            FeatureRegistry.PKG_BBK_LAUNCHER,
            "com.android.providers.downloads",
            "com.vivo.abe",
        )
    }
}
