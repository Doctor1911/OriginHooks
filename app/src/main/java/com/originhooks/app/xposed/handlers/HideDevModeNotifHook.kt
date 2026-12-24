package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.content.SharedPreferences
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.Locale

/**
 * Feature #8 (system_server side): Full System Notification Control & Blocker (OriginOS 5 & 6).
 *
 * Capabilities:
 * 1. Unlocks non-blockable system apps & channels in Android Settings (PreferencesHelper hooks:
 *    isImportanceLocked, getNotificationChannel, getNotificationChannels, getNotificationChannelGroups).
 * 2. Quick-toggle presets for annoying system notifications (Developer options warning, USB/ADB,
 *    background/overlay alerts, VPN/CA certificate alerts, Vivo/iQOO system nudges).
 * 3. Custom rules: per-package blocking, per-channel blocking (pkg::channelId), and keyword matching
 *    across notification title/text/subText/bigText — with optional Calls & Alarms safety guard.
 * 4. Zero-root Recent System Notifications ring buffer exposed to OriginHooks via a synthetic
 *    NotificationChannel query so users can 1-tap block any recent system notification by channel or title.
 */
class HideDevModeNotifSystemHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    data class RecentSysNotif(
        val pkg: String,
        val channelId: String,
        val title: String,
        val text: String,
        val blocked: Boolean,
        val timestampMs: Long,
    )

    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF,
    )

    @Volatile private var enabled: Boolean = false
    @Volatile private var unlockSettingsEnabled: Boolean = true
    @Volatile private var blockDevMode: Boolean = true
    @Volatile private var blockUsb: Boolean = false
    @Volatile private var blockBgOverlay: Boolean = false
    @Volatile private var blockVpnNetwork: Boolean = false
    @Volatile private var blockVivoAlerts: Boolean = false
    @Volatile private var protectCritical: Boolean = true
    @Volatile private var blockedPackages: Set<String> = emptySet()
    @Volatile private var blockedChannels: Set<String> = emptySet()
    @Volatile private var blockedKeywordsLower: List<String> = emptyList()

    @Volatile private var nmsInstance: Any? = null
    @Volatile private var setBlockableMethod: Method? = null
    @Volatile private var setOemLockedMethod: Method? = null
    @Volatile private var setCriticalLockedMethod: Method? = null
    @Volatile private var lockFieldsMethod: Method? = null
    @Volatile private var channelUnlockMethodsResolved: Boolean = false
    @Volatile private var nmsAreNotifsEnabledMethod: Method? = null
    @Volatile private var recordGetSbnMethod: Method? = null
    @Volatile private var recordGetChannelMethod: Method? = null
    @Volatile private var prefGetChannel4Method: Method? = null
    @Volatile private var prefGetChannel3Method: Method? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val recentLock = Any()
    private val recentBuffer = ArrayDeque<RecentSysNotif>(MAX_RECENT_ENTRIES + 4)

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookEnqueueNotification(classLoader)
        hookIsRecordBlocked(classLoader)
        hookPreferencesHelper(classLoader)
        hookVivoPreferencesHelper(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey && !key.startsWith("sysnotif_")) return
        val prevBlockedPkgs = blockedPackages
        reloadConfig()
        if (!enabled) return

        mainHandler.post {
            if (blockDevMode && (key == null || key == enabledKey || key == HookPreferences.KEY_SYSNOTIF_BLOCK_DEV_MODE)) {
                cancelExistingDevModeNow()
            }
            val newlyBlocked = blockedPackages - prevBlockedPkgs
            for (pkg in newlyBlocked) {
                cancelAllForPackage(pkg)
            }
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        nmsInstance?.let { out["devnotif_nms"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        nmsInstance = saved["devnotif_nms"]
        reloadConfig()
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        unlockSettingsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_UNLOCK_SETTINGS, true)
        }.getOrDefault(true)
        blockDevMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_BLOCK_DEV_MODE, true)
        }.getOrDefault(true)
        blockUsb = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_BLOCK_USB, false)
        }.getOrDefault(false)
        blockBgOverlay = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_BLOCK_BG_OVERLAY, false)
        }.getOrDefault(false)
        blockVpnNetwork = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_BLOCK_VPN_NETWORK, false)
        }.getOrDefault(false)
        blockVivoAlerts = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_BLOCK_VIVO_ALERTS, false)
        }.getOrDefault(false)
        protectCritical = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_PROTECT_CRITICAL, true)
        }.getOrDefault(true)

        blockedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_SYSNOTIF_BLOCKED_PACKAGES, "") }.getOrNull(),
        )
        blockedChannels = HookPreferences.parseLineSet(
            runCatching { prefs.getString(HookPreferences.KEY_SYSNOTIF_BLOCKED_CHANNELS, "") }.getOrNull(),
        )
        blockedKeywordsLower = HookPreferences.parseLineSet(
            runCatching { prefs.getString(HookPreferences.KEY_SYSNOTIF_BLOCKED_KEYWORDS, "") }.getOrNull(),
        ).map { it.lowercase(Locale.ROOT) }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookEnqueueNotification(classLoader: ClassLoader) {
        runCatching {
            val nmsCls = Class.forName(
                "com.android.server.notification.NotificationManagerService",
                false,
                classLoader,
            )

            var hookedCount = 0
            for (method in nmsCls.declaredMethods) {
                if (method.name != "enqueueNotificationInternal") continue
                val params = method.parameterTypes
                if (params.size < 8) continue
                if (params[0] != String::class.java ||
                    params[5] != Int::class.javaPrimitiveType ||
                    !Notification::class.java.isAssignableFrom(params[6])
                ) {
                    continue
                }

                val isBooleanReturn = method.returnType == Boolean::class.javaPrimitiveType
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        nmsInstance = chain.thisObject
                        val pkg = chain.getArg(0) as? String
                        val id = chain.getArg(5) as? Int ?: -1
                        val notif = chain.getArg(6) as? Notification

                        val shouldBlock = if (enabled && pkg != null && pkg != SELF_PKG) {
                            evaluateShouldBlock(pkg, id, notif)
                        } else {
                            false
                        }

                        if (pkg != null && notif != null && isSystemLikePackage(pkg)) {
                            recordRecentNotification(pkg, notif, shouldBlock)
                        }

                        if (shouldBlock) {
                            module.log(
                                Log.INFO,
                                TAG,
                                "Blocked system notification (pkg=$pkg id=$id channel=${notif?.channelId})",
                            )
                            return@intercept if (isBooleanReturn) false else null
                        }
                        chain.proceed()
                    }
                hookedCount++
            }

            module.log(Log.INFO, TAG, "Hooked NotificationManagerService.enqueueNotificationInternal ($hookedCount overloads)")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook NotificationManagerService", err)
        }
    }

    /**
     * Enforces user-disabled master switches & channels even for core/system UIDs (e.g. `android`
     * UID 1000, `com.android.systemui`) where `PermissionHelper.hasPermission(uid)` always returns
     * true despite `setNotificationsEnabledForPackageLegacy` setting `p.importance = 0`.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookIsRecordBlocked(classLoader: ClassLoader) {
        runCatching {
            val nmsCls = Class.forName(
                "com.android.server.notification.NotificationManagerService",
                false,
                classLoader,
            )
            nmsAreNotifsEnabledMethod = runCatching {
                nmsCls.getDeclaredMethod(
                    "areNotificationsEnabledForPackageInt",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()

            var hooked = 0
            for (m in nmsCls.declaredMethods) {
                if (m.name == "isRecordBlockedLocked" &&
                    m.parameterCount == 1 &&
                    m.returnType == Boolean::class.javaPrimitiveType
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val alreadyBlocked = chain.proceed() as? Boolean ?: false
                            if (alreadyBlocked || !enabled || !unlockSettingsEnabled) {
                                return@intercept alreadyBlocked
                            }
                            val rec = chain.getArg(0) ?: return@intercept false
                            val ch = runCatching {
                                val getCh = recordGetChannelMethod ?: rec.javaClass.getMethod("getChannel")
                                    .also { recordGetChannelMethod = it }
                                getCh.invoke(rec) as? NotificationChannel
                            }.getOrNull()
                            if (ch != null && ch.importance == NotificationManager.IMPORTANCE_NONE) {
                                return@intercept true
                            }
                            val sbn = runCatching {
                                val getSbn = recordGetSbnMethod ?: rec.javaClass.getMethod("getSbn")
                                    .also { recordGetSbnMethod = it }
                                getSbn.invoke(rec) as? android.service.notification.StatusBarNotification
                            }.getOrNull()
                            if (sbn != null && sbn.packageName != SELF_PKG) {
                                val pkgEnabled = runCatching {
                                    nmsAreNotifsEnabledMethod?.invoke(
                                        chain.thisObject,
                                        sbn.packageName,
                                        sbn.uid,
                                    ) as? Boolean
                                }.getOrNull()
                                if (pkgEnabled == false) {
                                    return@intercept true
                                }
                            }
                            false
                        }
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked NMS.isRecordBlockedLocked ($hooked)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NMS.isRecordBlockedLocked hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPreferencesHelper(classLoader: ClassLoader) {
        runCatching {
            val prefCls = Class.forName(
                "com.android.server.notification.PreferencesHelper",
                false,
                classLoader,
            )
            var hooked = 0

            // 1. Unlock master notification toggle for locked system apps in Android Settings
            for (m in prefCls.declaredMethods) {
                if (m.name == "isImportanceLocked" &&
                    m.returnType == Boolean::class.javaPrimitiveType &&
                    m.parameterTypes.size == 2 &&
                    m.parameterTypes[0] == String::class.java
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && unlockSettingsEnabled) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }

            // 2. Single channel lookup: serves zero-root recent-notif bridge + unlocks blockable flag
            for (m in prefCls.declaredMethods) {
                if (m.name == "getNotificationChannel" &&
                    m.returnType == NotificationChannel::class.java &&
                    m.parameterTypes.size >= 3 &&
                    m.parameterTypes[0] == String::class.java &&
                    m.parameterTypes[2] == String::class.java
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val pkg = chain.getArg(0) as? String
                            val channelId = chain.getArg(2) as? String
                            if (pkg == SELF_PKG && channelId == MAGIC_RECENT_CHANNEL_ID) {
                                return@intercept buildRecentNotifsBridgeChannel()
                            }
                            val res = chain.proceed()
                            if (enabled && unlockSettingsEnabled && res is NotificationChannel) {
                                unlockChannelObject(res)
                            }
                            res
                        }
                    hooked++
                }
            }

            // 3. List of channels (ParceledListSlice<NotificationChannel>)
            for (m in prefCls.declaredMethods) {
                if (m.name == "getNotificationChannels" &&
                    m.parameterTypes.size >= 3 &&
                    m.parameterTypes[0] == String::class.java
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (enabled && unlockSettingsEnabled && res != null) {
                                unlockChannelsFromSliceOrCollection(res)
                            }
                            res
                        }
                    hooked++
                }
            }

            // 4. Channel groups (ParceledListSlice<NotificationChannelGroup> or Collection)
            for (m in prefCls.declaredMethods) {
                if (m.name == "getNotificationChannelGroups" &&
                    m.parameterTypes.size >= 2 &&
                    m.parameterTypes[0] == String::class.java
                ) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (enabled && unlockSettingsEnabled && res != null) {
                                unlockChannelGroupsFromSliceOrCollection(res)
                            }
                            res
                        }
                    hooked++
                }
            }

            // Resolve getNotificationChannel helper for internal lookup during create/update
            prefGetChannel4Method = runCatching {
                prefCls.getDeclaredMethod(
                    "getNotificationChannel",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                    Boolean::class.javaPrimitiveType,
                ).apply { isAccessible = true }
            }.getOrNull()
            prefGetChannel3Method = runCatching {
                prefCls.getDeclaredMethod(
                    "getNotificationChannel",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                    String::class.java,
                ).apply { isAccessible = true }
            }.getOrNull()

            // 5. updateNotificationChannel: unlock stored channel BEFORE proceeding so
            //    `if (channel.isImportanceLockedByCriticalDeviceFunction() && !channel.isBlockable())`
            //    NEVER silently reverts the user's IMPORTANCE_NONE (0) back to non-zero!
            for (m in prefCls.declaredMethods) {
                if (m.name == "updateNotificationChannel" &&
                    m.parameterTypes.size >= 4 &&
                    m.parameterTypes[0] == String::class.java &&
                    m.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[2] == NotificationChannel::class.java
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!enabled || !unlockSettingsEnabled) {
                                return@intercept chain.proceed()
                            }
                            val pkg = chain.getArg(0) as? String
                            val uid = chain.getArg(1) as? Int ?: -1
                            val updatedCh = chain.getArg(2) as? NotificationChannel
                            val fromUser = chain.getArg(3) as? Boolean ?: false
                            val wantDisabled = fromUser && updatedCh != null &&
                                updatedCh.importance == NotificationManager.IMPORTANCE_NONE

                            if (updatedCh != null) {
                                unlockChannelObject(updatedCh)
                                if (wantDisabled) {
                                    lockImportanceField(updatedCh)
                                }
                                if (pkg != null && uid >= 0) {
                                    val existing = lookupStoredChannel(chain.thisObject, pkg, uid, updatedCh.id)
                                    if (existing != null) {
                                        unlockChannelObject(existing)
                                    }
                                }
                            }
                            val res = chain.proceed()
                            if (wantDisabled && pkg != null && uid >= 0 && updatedCh != null) {
                                val saved = lookupStoredChannel(chain.thisObject, pkg, uid, updatedCh.id)
                                if (saved != null && saved.importance != NotificationManager.IMPORTANCE_NONE) {
                                    saved.importance = NotificationManager.IMPORTANCE_NONE
                                    lockImportanceField(saved)
                                }
                            }
                            res
                        }
                    hooked++
                }
            }

            // 6. createNotificationChannel: when system services (e.g. Do Not Disturb / ZenMode)
            //    re-create or re-register a channel on toggle off -> on, NEVER re-enable a channel
            //    that the user has disabled (importance == IMPORTANCE_NONE) and keep it blockable!
            for (m in prefCls.declaredMethods) {
                if (m.name == "createNotificationChannel" &&
                    m.parameterTypes.size >= 3 &&
                    m.parameterTypes[0] == String::class.java &&
                    m.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[2] == NotificationChannel::class.java
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!enabled || !unlockSettingsEnabled) {
                                return@intercept chain.proceed()
                            }
                            val pkg = chain.getArg(0) as? String
                            val uid = chain.getArg(1) as? Int ?: -1
                            val incoming = chain.getArg(2) as? NotificationChannel
                            val existingBefore = if (pkg != null && uid >= 0 && incoming != null) {
                                lookupStoredChannel(chain.thisObject, pkg, uid, incoming.id)
                            } else {
                                null
                            }
                            val wasDisabled = existingBefore != null &&
                                !isChannelDeleted(existingBefore) &&
                                existingBefore.importance == NotificationManager.IMPORTANCE_NONE

                            if (incoming != null) {
                                unlockChannelObject(incoming)
                                if (wasDisabled) {
                                    incoming.importance = NotificationManager.IMPORTANCE_NONE
                                    lockImportanceField(incoming)
                                }
                            }
                            val res = chain.proceed()
                            if (pkg != null && uid >= 0 && incoming != null) {
                                val storedAfter = lookupStoredChannel(chain.thisObject, pkg, uid, incoming.id)
                                if (storedAfter != null) {
                                    unlockChannelObject(storedAfter)
                                    if (wasDisabled && storedAfter.importance != NotificationManager.IMPORTANCE_NONE) {
                                        storedAfter.importance = NotificationManager.IMPORTANCE_NONE
                                        lockImportanceField(storedAfter)
                                    }
                                }
                            }
                            res
                        }
                    hooked++
                }
            }

            module.log(Log.INFO, TAG, "Hooked PreferencesHelper ($hooked hooks for OS 5 & OS 6)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "PreferencesHelper hooks skipped: ${err.message}")
        }
    }

    /**
     * OriginOS 5 & 6 (`VivoPreferencesHelperImpl.setSpecialImportance`):
     * Vivo hardcodes `ZEN_MODE_CHANNEL_UNLOCK` -> importance 1 and `ZEN_MODE_CHANNEL_LOCK` ->
     * importance 1/3 inside `setSpecialImportance()`, which runs on BOTH `updateNotificationChannel`
     * and `createNotificationChannel` — immediately reverting user-disabled Do Not Disturb
     * notifications back ON whenever DND is toggled!
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoPreferencesHelper(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.notification.VivoPreferencesHelperImpl",
                false,
                classLoader,
            )
            var hooked = 0
            for (m in cls.declaredMethods) {
                if (m.name == "setSpecialImportance" &&
                    m.parameterTypes.size >= 2 &&
                    m.parameterTypes[0] == NotificationChannel::class.java
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && unlockSettingsEnabled) {
                                val existing = chain.getArg(0) as? NotificationChannel
                                val id = existing?.id
                                if (id == "ZEN_MODE_CHANNEL_UNLOCK" || id == "ZEN_MODE_CHANNEL_LOCK") {
                                    unlockChannelObject(existing)
                                    return@intercept null
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked VivoPreferencesHelperImpl.setSpecialImportance ($hooked)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoPreferencesHelperImpl hook skipped: ${err.message}")
        }
    }

    private fun lookupStoredChannel(
        prefHelper: Any?,
        pkg: String,
        uid: Int,
        channelId: String?,
    ): NotificationChannel? {
        if (prefHelper == null || channelId.isNullOrEmpty()) return null
        return runCatching {
            (prefGetChannel4Method?.invoke(prefHelper, pkg, uid, channelId, true) as? NotificationChannel)
                ?: (prefGetChannel3Method?.invoke(prefHelper, pkg, uid, channelId) as? NotificationChannel)
        }.getOrNull()
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun ensureChannelUnlockMethods() {
        if (channelUnlockMethodsResolved) return
        channelUnlockMethodsResolved = true
        val cls = NotificationChannel::class.java
        setBlockableMethod = runCatching {
            cls.getMethod("setBlockable", Boolean::class.javaPrimitiveType)
        }.getOrNull()
        setOemLockedMethod = runCatching {
            cls.getMethod("setImportanceLockedByOEM", Boolean::class.javaPrimitiveType)
        }.getOrNull()
        setCriticalLockedMethod = runCatching {
            cls.getMethod("setImportanceLockedByCriticalDeviceFunction", Boolean::class.javaPrimitiveType)
        }.getOrNull()
        lockFieldsMethod = runCatching {
            cls.getMethod("lockFields", Int::class.javaPrimitiveType)
        }.getOrNull()
    }

    private fun lockImportanceField(channel: NotificationChannel) {
        ensureChannelUnlockMethods()
        // NotificationChannel.USER_LOCKED_IMPORTANCE = 4
        runCatching { lockFieldsMethod?.invoke(channel, 4) }
    }

    private fun isChannelDeleted(channel: NotificationChannel): Boolean = runCatching {
        channel.javaClass.getMethod("isDeleted").invoke(channel) as? Boolean ?: false
    }.getOrDefault(false)

    private fun unlockChannelObject(channel: NotificationChannel) {
        ensureChannelUnlockMethods()
        runCatching { setBlockableMethod?.invoke(channel, true) }
        runCatching { setOemLockedMethod?.invoke(channel, false) }
        runCatching { setCriticalLockedMethod?.invoke(channel, false) }
    }

    private fun unlockChannelsFromSliceOrCollection(container: Any) {
        val list = extractList(container) ?: return
        for (item in list) {
            if (item is NotificationChannel) {
                unlockChannelObject(item)
            }
        }
    }

    private fun unlockChannelGroupsFromSliceOrCollection(container: Any) {
        val list = extractList(container) ?: return
        for (item in list) {
            if (item is NotificationChannelGroup) {
                for (ch in item.channels) {
                    unlockChannelObject(ch)
                }
            }
        }
    }

    private fun extractList(container: Any): Iterable<*>? {
        if (container is Iterable<*>) return container
        return runCatching {
            container.javaClass.getMethod("getList").invoke(container) as? Iterable<*>
        }.getOrNull()
    }

    private fun evaluateShouldBlock(pkg: String, id: Int, notif: Notification?): Boolean {
        val channelId = notif?.channelId.orEmpty()

        // 1. Explicit per-channel rule (pkg::channelId)
        if (channelId.isNotEmpty() && blockedChannels.isNotEmpty()) {
            if ("$pkg::$channelId" in blockedChannels) return true
        }

        // 2. Explicit per-package rule
        if (pkg in blockedPackages) return true

        // 3. Safety guard for incoming calls & alarms (only applies to presets & keywords)
        if (protectCritical && isCriticalCallOrAlarm(notif)) {
            return false
        }

        // 4. Preset: Developer Options warning
        if (blockDevMode && isDevModeNotification(pkg, id, channelId)) {
            return true
        }

        val isSysPkg = isSystemLikePackage(pkg)
        val combinedTextLower = lazyCombinedLower(notif)

        // 5. Preset: USB / ADB debugging & USB connection alerts
        if (blockUsb && isSysPkg && isUsbSystemNotification(pkg, channelId, combinedTextLower)) {
            return true
        }

        // 6. Preset: Background running & Overlay ("displaying over other apps") alerts
        if (blockBgOverlay && (pkg == "android" || pkg == FeatureRegistry.PKG_SYSTEMUI) &&
            isBgOrOverlayNotification(channelId, combinedTextLower)
        ) {
            return true
        }

        // 7. Preset: VPN & Network / CA certificate monitoring alerts
        if (blockVpnNetwork && (pkg == "android" || pkg == FeatureRegistry.PKG_SYSTEMUI) &&
            isVpnOrNetworkAlert(channelId, combinedTextLower)
        ) {
            return true
        }

        // 8. Preset: Vivo / iQOO security, battery, high-volume & system nudges
        if (blockVivoAlerts && isVivoSystemAlert(pkg, channelId, combinedTextLower)) {
            return true
        }

        // 9. Custom keywords (case-insensitive substring match against title + text + bigText)
        val keywords = blockedKeywordsLower
        if (keywords.isNotEmpty()) {
            val text = combinedTextLower.value
            if (text.isNotEmpty()) {
                for (kw in keywords) {
                    if (kw.isNotEmpty() && text.contains(kw)) {
                        return true
                    }
                }
            }
        }

        return false
    }

    private fun isCriticalCallOrAlarm(notif: Notification?): Boolean {
        if (notif == null) return false
        val cat = notif.category
        if (cat == Notification.CATEGORY_CALL || cat == Notification.CATEGORY_ALARM) return true
        val template = runCatching { notif.extras?.getString(Notification.EXTRA_TEMPLATE) }.getOrNull()
        return template == Notification.CallStyle::class.java.name
    }

    private fun isDevModeNotification(pkg: String, id: Int, channelId: String): Boolean {
        if (pkg != TARGET_PKG) return false
        return id == TARGET_NOTIF_ID || channelId == TARGET_CHANNEL_ID
    }

    private fun isUsbSystemNotification(pkg: String, channelId: String, textLower: Lazy<String>): Boolean {
        if (pkg != "android" && pkg != FeatureRegistry.PKG_SYSTEMUI && !pkg.startsWith("com.vivo.")) {
            return false
        }
        val chLower = channelId.lowercase(Locale.ROOT)
        if (chLower == "usb" || chLower == "adb" || chLower == "developer_important" ||
            chLower.contains("usb_debug") || chLower.contains("usb_connect")
        ) {
            return true
        }
        val text = textLower.value
        return text.isNotEmpty() && USB_KEYWORDS.any { text.contains(it) }
    }

    private fun isBgOrOverlayNotification(channelId: String, textLower: Lazy<String>): Boolean {
        val chUpper = channelId.uppercase(Locale.ROOT)
        if (chUpper == "FOREGROUND_SERVICE" || chUpper == "SYSTEM_ALERT_WINDOW") {
            return true
        }
        val text = textLower.value
        return text.isNotEmpty() && BG_OVERLAY_KEYWORDS.any { text.contains(it) }
    }

    private fun isVpnOrNetworkAlert(channelId: String, textLower: Lazy<String>): Boolean {
        val chUpper = channelId.uppercase(Locale.ROOT)
        if (chUpper == "VPN" || chUpper == "NETWORK_ALERTS" || chUpper == "DEVICE_ADMIN") {
            return true
        }
        val text = textLower.value
        return text.isNotEmpty() && VPN_NETWORK_KEYWORDS.any { text.contains(it) }
    }

    private fun isVivoSystemAlert(pkg: String, channelId: String, textLower: Lazy<String>): Boolean {
        if (pkg in VIVO_ALERT_PACKAGES) {
            return true
        }
        if (pkg == "android" || pkg == FeatureRegistry.PKG_SYSTEMUI || pkg.startsWith("com.vivo.")) {
            val chLower = channelId.lowercase(Locale.ROOT)
            if (chLower.contains("high_volume") || chLower.contains("safe_volume") ||
                chLower.contains("battery_warning") || chLower.contains("power_consumption")
            ) {
                return true
            }
            val text = textLower.value
            if (text.isNotEmpty() && VIVO_ALERT_KEYWORDS.any { text.contains(it) }) {
                return true
            }
        }
        return false
    }

    private fun lazyCombinedLower(notif: Notification?): Lazy<String> = lazy(LazyThreadSafetyMode.NONE) {
        if (notif == null) return@lazy ""
        val extras = notif.extras ?: return@lazy ""
        val parts = ArrayList<String>(4)
        extractCharSeq(extras, Notification.EXTRA_TITLE)?.let { parts.add(it) }
        extractCharSeq(extras, Notification.EXTRA_TITLE_BIG)?.let { parts.add(it) }
        extractCharSeq(extras, Notification.EXTRA_TEXT)?.let { parts.add(it) }
        extractCharSeq(extras, Notification.EXTRA_BIG_TEXT)?.let { parts.add(it) }
        extractCharSeq(extras, Notification.EXTRA_SUB_TEXT)?.let { parts.add(it) }
        parts.joinToString(" ").lowercase(Locale.ROOT)
    }

    private fun extractCharSeq(extras: android.os.Bundle, key: String): String? = runCatching {
        extras.getCharSequence(key)?.toString()?.trim()?.takeIf { it.isNotEmpty() }
    }.getOrNull()

    private fun isSystemLikePackage(pkg: String): Boolean {
        if (pkg == SELF_PKG) return false
        return pkg == "android" ||
            pkg == FeatureRegistry.PKG_SYSTEMUI ||
            pkg == FeatureRegistry.PKG_GMS ||
            pkg.startsWith("com.android.") ||
            pkg.startsWith("com.vivo.") ||
            pkg.startsWith("com.iqoo.") ||
            pkg.startsWith("com.bbk.") ||
            pkg.startsWith("com.qualcomm.")
    }

    private fun recordRecentNotification(pkg: String, notif: Notification, blocked: Boolean) {
        val extras = notif.extras
        val title = (extras?.let { extractCharSeq(it, Notification.EXTRA_TITLE) }
            ?: extras?.let { extractCharSeq(it, Notification.EXTRA_TITLE_BIG) }
            ?: "").take(72)
        val text = (extras?.let { extractCharSeq(it, Notification.EXTRA_TEXT) }
            ?: extras?.let { extractCharSeq(it, Notification.EXTRA_BIG_TEXT) }
            ?: "").take(96)
        val channelId = notif.channelId.orEmpty().take(64)
        if (title.isEmpty() && text.isEmpty() && channelId.isEmpty()) return

        val entry = RecentSysNotif(
            pkg = sanitizeField(pkg),
            channelId = sanitizeField(channelId),
            title = sanitizeField(title),
            text = sanitizeField(text),
            blocked = blocked,
            timestampMs = System.currentTimeMillis(),
        )
        synchronized(recentLock) {
            recentBuffer.removeAll {
                it.pkg == entry.pkg && it.channelId == entry.channelId && it.title == entry.title
            }
            recentBuffer.addFirst(entry)
            while (recentBuffer.size > MAX_RECENT_ENTRIES) {
                recentBuffer.removeLast()
            }
        }
    }

    private fun buildRecentNotifsBridgeChannel(): NotificationChannel {
        val serialized = synchronized(recentLock) {
            recentBuffer.joinToString("\n") { e ->
                "${e.pkg}\t${e.channelId}\t${e.title}\t${e.text}\t${if (e.blocked) 1 else 0}\t${e.timestampMs}"
            }
        }
        return NotificationChannel(
            MAGIC_RECENT_CHANNEL_ID,
            "OriginHooks Recent System Notifications",
            NotificationManager.IMPORTANCE_NONE,
        ).apply {
            description = serialized
        }
    }

    private fun sanitizeField(s: String): String =
        s.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    private fun cancelExistingDevModeNow() {
        val nms = nmsInstance ?: return
        val token = Binder.clearCallingIdentity()
        try {
            val cancelMethod = nms.javaClass.declaredMethods.firstOrNull { m ->
                m.name == "cancelNotification" &&
                    m.parameterTypes.size >= 8 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[2] == String::class.java &&
                    m.parameterTypes[4] == Int::class.javaPrimitiveType
            }
            if (cancelMethod != null) {
                cancelMethod.isAccessible = true
                val types = cancelMethod.parameterTypes
                val args = arrayOfNulls<Any?>(types.size)
                args[0] = 1000
                args[1] = android.os.Process.myPid()
                args[2] = TARGET_PKG
                args[3] = null
                args[4] = TARGET_NOTIF_ID
                for (i in 5 until types.size) {
                    args[i] = when (types[i]) {
                        Int::class.javaPrimitiveType -> if (i == 8) -1 else 0
                        Boolean::class.javaPrimitiveType -> false
                        Long::class.javaPrimitiveType -> 0L
                        else -> null
                    }
                }
                cancelMethod.invoke(nms, *args)
                module.log(Log.INFO, TAG, "Canceled existing Developer Options notification")
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "cancelExistingDevModeNow skipped", err)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun cancelAllForPackage(pkg: String) {
        val nms = nmsInstance ?: return
        val token = Binder.clearCallingIdentity()
        try {
            val cancelAll = nms.javaClass.declaredMethods.firstOrNull { m ->
                m.name == "cancelAllNotificationsInt" &&
                    m.parameterTypes.size >= 8 &&
                    m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    m.parameterTypes[2] == String::class.java
            } ?: return
            cancelAll.isAccessible = true
            val types = cancelAll.parameterTypes
            val args = arrayOfNulls<Any?>(types.size)
            args[0] = 1000
            args[1] = android.os.Process.myPid()
            args[2] = pkg
            for (i in 3 until types.size) {
                args[i] = when (types[i]) {
                    Int::class.javaPrimitiveType -> if (i == 6) -1 else 0
                    Boolean::class.javaPrimitiveType -> false
                    Long::class.javaPrimitiveType -> 0L
                    else -> null
                }
            }
            cancelAll.invoke(nms, *args)
        } catch (_: Throwable) {
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/SysNotifControl"
        private const val SELF_PKG = com.originhooks.app.BuildConfig.APPLICATION_ID
        private const val MAX_RECENT_ENTRIES = 30
        const val TARGET_PKG = "com.vivo.daemonService"
        const val TARGET_NOTIF_ID = 10100
        const val TARGET_CHANNEL_ID = "DEVELOPMENT_MODE"
        const val MAGIC_RECENT_CHANNEL_ID = "originhooks_recent_sys_notifs"

        private val USB_KEYWORDS = arrayOf(
            "usb debugging", "wireless debugging", "charging this device via usb",
            "transferring files via usb", "android system usb",
            "gỡ lỗi usb", "gỡ lỗi không dây", "đang sạc thiết bị này qua usb", "qua usb",
            "usb 调试", "无线调试", "正在通过 usb",
            "отладка по usb", "беспроводная отладка", "зарядка по usb",
        )

        private val BG_OVERLAY_KEYWORDS = arrayOf(
            "displaying over other apps", "running in the background", "using battery",
            "hiển thị trên ứng dụng khác", "đang chạy nền", "đang chạy trong nền",
            "在其他应用上层显示", "正在后台运行", "正在耗电",
            "поверх других приложений", "в фоновом режиме",
        )

        private val VPN_NETWORK_KEYWORDS = arrayOf(
            "network may be monitored", "device is connected to", "vpn is activated",
            "mạng có thể bị giám sát", "đã kết nối với vpn", "chứng chỉ ca",
            "网络可能受到监控", "已连接到 vpn", "ca 证书",
            "сеть может отслеживаться", "vpn подключён",
        )

        private val VIVO_ALERT_PACKAGES = setOf(
            "com.iqoo.secure",
            "com.vivo.safecenter",
            "com.vivo.pem",
            "com.vivo.abe",
            "com.bbk.iqoo.feedback",
        )

        private val VIVO_ALERT_KEYWORDS = arrayOf(
            "high volume", "listening at high volume", "power consumption", "abnormal power",
            "âm lượng cao", "tiêu thụ điện bất thường", "pin yếu", "bảo mật hệ thống",
            "高音量", "异常耗电", "耗电异常", "安全检测",
            "высокая громкость", "высокое энергопотребление",
        )
    }
}

/**
 * Feature #8 (optional SystemUI companion): Also hides OriginOS's status-bar developer-mode
 * hood pill (DevelopModeHoodData) whenever Feature #8 AND its Dev Mode preset are enabled.
 */
class HideDevModeHoodSystemUiHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF,
    )

    fun install(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.systemui.statusbar.hood.DevelopModeHoodData",
                false,
                classLoader,
            )
            val checkVis = cls.getDeclaredMethod("checkVisibility")
            module.hook(checkVis)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isDevHoodBlocked()) {
                        return@intercept false
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked DevelopModeHoodData.checkVisibility()")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "DevelopModeHoodData hook skipped", err)
        }
    }

    private fun isDevHoodBlocked(): Boolean = runCatching {
        val prefs = prefsProvider() ?: return false
        prefs.getBoolean(enabledKey, false) &&
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_BLOCK_DEV_MODE, true)
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/HideDevHood"
    }
}

/**
 * Feature #8 (com.vivo.systemuiplugin & com.android.settings companion):
 * Unlocks the hidden "Allow notifications" switch for system apps (e.g. Android System) and all
 * of their sub-channels inside OriginOS's Notification Settings UI on BOTH OriginOS 5 & OriginOS 6.
 *
 * On OriginOS CN ROMs, SystemUIPlugin's NotificationOpsManagerPlugin.isUnBlockable() checks a
 * local hardcoded list instead of system_server's isImportanceLocked(), hiding both
 * AppBlockPrefController and ChannelBlockPrefController.
 */
class SysNotifUnlockUiHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF,
    )
    private val hookedLoaders = java.util.Collections.synchronizedSet(
        java.util.Collections.newSetFromMap(java.util.WeakHashMap<ClassLoader, Boolean>()),
    )

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun installSystemUiPlugin(classLoader: ClassLoader?) {
        if (classLoader == null) return
        if (!hookedLoaders.add(classLoader)) return
        var hooks = 0

        // 1. NotificationOpsManagerPlugin.isUnBlockable(String) -> false (OS 5 & OS 6)
        runCatching {
            val cls = Class.forName(
                "com.vivo.systemuiplugin.systemui.statusbar.notification.NotificationOpsManagerPlugin",
                false,
                classLoader,
            )
            for (m in cls.declaredMethods) {
                if (m.name == "isUnBlockable" && m.returnType == Boolean::class.javaPrimitiveType) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isUnlockActive()) return@intercept false
                            chain.proceed()
                        }
                    hooks++
                }
            }
        }

        // 2. NotificationBackend.isUnBlockable(String) -> false & skip markAppRowWithBlockables (OS 5 & OS 6)
        runCatching {
            val cls = Class.forName(
                "com.vivo.systemui.statusbar.notification.settings.channels.NotificationBackend",
                false,
                classLoader,
            )
            for (m in cls.declaredMethods) {
                if (m.name == "isUnBlockable" && m.returnType == Boolean::class.javaPrimitiveType) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isUnlockActive()) return@intercept false
                            chain.proceed()
                        }
                    hooks++
                } else if (m.name == "markAppRowWithBlockables") {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isUnlockActive()) return@intercept null
                            chain.proceed()
                        }
                    hooks++
                }
            }
        }

        // 3. isChannelConfigurable -> true (OS 5 & OS 6: BasePrefFragment; OS 7: NotificationPreferenceController)
        val configurableClasses = arrayOf(
            "com.vivo.systemui.statusbar.notification.settings.channels.BasePrefFragment",
            "com.vivo.systemui.statusbar.notification.settings.channels.controllers.NotificationPreferenceController",
        )
        for (name in configurableClasses) {
            runCatching {
                val cls = Class.forName(name, false, classLoader)
                for (m in cls.declaredMethods) {
                    if (m.name == "isChannelConfigurable" && m.returnType == Boolean::class.javaPrimitiveType) {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (isUnlockActive()) return@intercept true
                                chain.proceed()
                            }
                        hooks++
                    }
                }
            }
        }

        // 4. AppBlockPrefController & ChannelBlockPrefController.isAvailable() -> true (OS 6)
        val controllerNames = arrayOf(
            "com.vivo.systemui.statusbar.notification.settings.channels.controllers.AppBlockPrefController",
            "com.vivo.systemui.statusbar.notification.settings.channels.channelcontrollers.ChannelBlockPrefController",
        )
        for (name in controllerNames) {
            runCatching {
                val cls = Class.forName(name, false, classLoader)
                val m = cls.getDeclaredMethod("isAvailable")
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isUnlockActive()) return@intercept true
                        chain.proceed()
                    }
                hooks++
            }
        }

        if (hooks > 0) {
            module.log(Log.INFO, TAG, "Installed SystemUIPlugin notification-unlock hooks ($hooks)")
        } else {
            hookedLoaders.remove(classLoader)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun installSettingsApp(classLoader: ClassLoader) {
        runCatching {
            val backendCls = Class.forName(
                "com.android.settings.notification.NotificationBackend",
                false,
                classLoader,
            )
            var hooks = 0
            for (m in backendCls.declaredMethods) {
                if (m.name == "recordCanBeBlocked" && m.parameterTypes.size >= 2) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isUnlockActive()) {
                                val row = chain.getArg(1)
                                if (row != null) {
                                    runCatching {
                                        row.javaClass.getField("lockedImportance").setBoolean(row, false)
                                    }
                                    runCatching {
                                        row.javaClass.getField("systemApp").setBoolean(row, false)
                                    }
                                    runCatching {
                                        row.javaClass.getField("permissionStateLocked").setBoolean(row, false)
                                    }
                                }
                            }
                            res
                        }
                    hooks++
                }
            }
            if (hooks > 0) {
                module.log(Log.INFO, TAG, "Installed Settings NotificationBackend unlock hooks ($hooks)")
            }
        }
    }

    private fun isUnlockActive(): Boolean = runCatching {
        val prefs = prefsProvider() ?: return false
        prefs.getBoolean(enabledKey, false) &&
            prefs.getBoolean(HookPreferences.KEY_SYSNOTIF_UNLOCK_SETTINGS, true)
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/SysNotifUnlockUI"
    }
}
