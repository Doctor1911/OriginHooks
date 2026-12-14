package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.content.Context
import android.content.SharedPreferences
import android.os.Binder
import android.os.UserHandle
import android.provider.Settings
import android.service.notification.StatusBarNotification
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Feature #26 (system_server side, Dual OriginOS 5 + OriginOS 6):
 * Chat Bubbles Master Control & Anti-Phantom-Bubble / Heads-Up / StatusBar Icon Fix.
 *
 * Verified directly on OriginOS 5 (`services.jar`, API 35) and OriginOS 6 (`services.jar`, API 36):
 * - OriginOS CN hides AOSP's global Bubbles toggle (`Settings.Secure.notification_bubbles`).
 * - Tapping the notification Bubble icon once permanently marks that app/conversation as bubble-allowed
 *   in `PreferencesHelper`, causing `BubbleExtractor.process` to re-attach `Notification.FLAG_BUBBLE`
 *   (0x1000) on future messages even after the user dismissed the bubble.
 * - Whenever `FLAG_BUBBLE` or `BubbleMetadata.FLAG_SUPPRESS_NOTIFICATION` (0x2) is attached,
 *   SystemUI suppresses Heads-Up banners (`NotificationInterruptStateProviderImpl.checkHeadsUp`)
 *   and hides status bar notification icons.
 */
class ChatBubblesSystemHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CHAT_BUBBLES)

    @Volatile private var enabled: Boolean = false
    @Volatile private var mode: String = HookPreferences.BUBBLE_MODE_OFF
    @Volatile private var allowedPackages: Set<String> = emptySet()
    @Volatile private var noAutoPopup: Boolean = true
    @Volatile private var keepHunAndIcon: Boolean = true

    @Volatile private var prefsHelperInstance: Any? = null
    @Volatile private var prefsHelperContextField: Field? = null
    @Volatile private var updateBubblesEnabledMethod: Method? = null
    @Volatile private var supportsBubbleField: Field? = null
    @Volatile private var metadataFlagsField: Field? = null
    @Volatile private var recordGetSbnMethod: Method? = null
    @Volatile private var recordGetNotifMethod: Method? = null
    @Volatile private var recordSetAllowBubbleMethod: Method? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        metadataFlagsField = runCatching {
            Notification.BubbleMetadata::class.java.getDeclaredField("mFlags").apply {
                isAccessible = true
            }
        }.getOrNull()

        hookPreferencesHelper(classLoader)
        hookBubbleExtractor(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BUBBLE_MODE ||
            key == HookPreferences.KEY_BUBBLE_APP_LIST ||
            key == HookPreferences.KEY_BUBBLE_NO_AUTO_POPUP ||
            key == HookPreferences.KEY_BUBBLE_KEEP_HUN_ICON
        ) {
            reloadConfig()
            syncGlobalBubbleSetting()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        mode = runCatching {
            prefs.getString(HookPreferences.KEY_BUBBLE_MODE, HookPreferences.BUBBLE_MODE_OFF)
        }.getOrNull().takeIf {
            it == HookPreferences.BUBBLE_MODE_OFF ||
                it == HookPreferences.BUBBLE_MODE_ON ||
                it == HookPreferences.BUBBLE_MODE_PER_APP
        } ?: HookPreferences.BUBBLE_MODE_OFF
        allowedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_BUBBLE_APP_LIST, "") }.getOrNull(),
        )
        noAutoPopup = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BUBBLE_NO_AUTO_POPUP, true)
        }.getOrDefault(true)
        keepHunAndIcon = runCatching {
            prefs.getBoolean(HookPreferences.KEY_BUBBLE_KEEP_HUN_ICON, true)
        }.getOrDefault(true)
    }

    private fun isPackageBlocked(pkg: String?): Boolean {
        if (!enabled) return false
        return when (mode) {
            HookPreferences.BUBBLE_MODE_OFF -> true
            HookPreferences.BUBBLE_MODE_PER_APP -> pkg.isNullOrEmpty() || pkg !in allowedPackages
            else -> false
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPreferencesHelper(cl: ClassLoader) {
        runCatching {
            val phCls = Class.forName("com.android.server.notification.PreferencesHelper", false, cl)
            prefsHelperContextField = findFieldInHierarchy(phCls, "mContext")
            updateBubblesEnabledMethod = runCatching {
                phCls.getDeclaredMethod("updateBubblesEnabled").apply { isAccessible = true }
            }.getOrNull()

            var hooked = 0
            for (m in phCls.declaredMethods) {
                when {
                    m.name == "bubblesEnabled" &&
                        m.parameterCount == 1 &&
                        m.parameterTypes[0] == UserHandle::class.java -> {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (prefsHelperInstance == null) prefsHelperInstance = chain.thisObject
                                if (enabled) {
                                    return@intercept (mode != HookPreferences.BUBBLE_MODE_OFF)
                                }
                                chain.proceed()
                            }
                        hooked++
                    }

                    m.name == "getBubblePreference" &&
                        m.parameterCount == 2 &&
                        m.parameterTypes[0] == String::class.java &&
                        m.parameterTypes[1] == Int::class.javaPrimitiveType -> {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (prefsHelperInstance == null) prefsHelperInstance = chain.thisObject
                                if (enabled) {
                                    val pkg = chain.getArg(0) as? String
                                    if (isPackageBlocked(pkg)) {
                                        return@intercept BUBBLE_PREFERENCE_NONE
                                    }
                                    val orig = (chain.proceed() as? Int) ?: BUBBLE_PREFERENCE_NONE
                                    if (orig == BUBBLE_PREFERENCE_NONE) {
                                        return@intercept BUBBLE_PREFERENCE_SELECTED
                                    }
                                    return@intercept orig
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked PreferencesHelper ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook PreferencesHelper: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookBubbleExtractor(cl: ClassLoader) {
        runCatching {
            val beCls = Class.forName("com.android.server.notification.BubbleExtractor", false, cl)
            val nrCls = Class.forName("com.android.server.notification.NotificationRecord", false, cl)

            supportsBubbleField = findFieldInHierarchy(beCls, "mSupportsBubble")
            recordGetSbnMethod = runCatching { nrCls.getMethod("getSbn") }.getOrNull()
            recordGetNotifMethod = runCatching { nrCls.getMethod("getNotification") }.getOrNull()
            recordSetAllowBubbleMethod = runCatching {
                nrCls.getDeclaredMethod("setAllowBubble", Boolean::class.javaPrimitiveType).apply {
                    isAccessible = true
                }
            }.getOrNull() ?: runCatching {
                nrCls.getMethod("setAllowBubble", Boolean::class.javaPrimitiveType)
            }.getOrNull()

            var hooked = 0
            for (m in beCls.declaredMethods) {
                if (m.name == "process" && m.parameterCount == 1 && m.parameterTypes[0].isAssignableFrom(nrCls)) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val record = chain.getArg(0)
                            val notif = runCatching {
                                record?.let { recordGetNotifMethod?.invoke(it) as? Notification }
                            }.getOrNull()
                            val hadBubbleFlag = notif != null && (notif.flags and FLAG_BUBBLE) != 0

                            if (enabled && mode != HookPreferences.BUBBLE_MODE_OFF) {
                                runCatching { supportsBubbleField?.setBoolean(chain.thisObject, true) }
                            }

                            val res = chain.proceed()
                            if (!enabled || record == null || notif == null) return@intercept res

                            val sbn = runCatching {
                                recordGetSbnMethod?.invoke(record) as? StatusBarNotification
                            }.getOrNull()
                            val pkg = sbn?.packageName

                            if (isPackageBlocked(pkg)) {
                                runCatching { recordSetAllowBubbleMethod?.invoke(record, false) }
                                notif.flags = notif.flags and FLAG_BUBBLE.inv()
                                stripMetadataFlags(notif, FLAG_AUTO_EXPAND_BUBBLE or FLAG_SUPPRESS_NOTIFICATION)
                            } else {
                                // Prevent dismissed/previous chat bubbles from auto-popping on new messages
                                // while keeping `allowBubble = true` so the manual Bubble button still works!
                                if (noAutoPopup && !hadBubbleFlag) {
                                    notif.flags = notif.flags and FLAG_BUBBLE.inv()
                                    stripMetadataFlags(notif, FLAG_AUTO_EXPAND_BUBBLE)
                                }
                                // Keep status bar notification icon & shade entry visible
                                if (keepHunAndIcon) {
                                    stripMetadataFlags(notif, FLAG_SUPPRESS_NOTIFICATION)
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked BubbleExtractor ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook BubbleExtractor: ${err.message}")
        }
    }

    private fun stripMetadataFlags(notif: Notification, maskToClear: Int) {
        val meta = runCatching { notif.bubbleMetadata }.getOrNull() ?: return
        val field = metadataFlagsField ?: return
        runCatching {
            val cur = field.getInt(meta)
            val updated = cur and maskToClear.inv()
            if (updated != cur) {
                field.setInt(meta, updated)
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun syncGlobalBubbleSetting() {
        if (!enabled) return
        val ph = prefsHelperInstance
        val ctx = runCatching {
            (ph?.let { prefsHelperContextField?.get(it) as? Context }) ?: run {
                val at = Class.forName("android.app.ActivityThread")
                at.getMethod("currentApplication").invoke(null) as? Context
            }
        }.getOrNull() ?: return

        val desired = if (mode == HookPreferences.BUBBLE_MODE_OFF) 0 else 1
        val token = Binder.clearCallingIdentity()
        try {
            Settings.Secure.putInt(ctx.contentResolver, "notification_bubbles", desired)
            if (ph != null) {
                runCatching { updateBubblesEnabledMethod?.invoke(ph) }
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "Failed to sync notification_bubbles=$desired: ${err.message}")
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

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
        private const val TAG = "OriginHooks/ChatBubbles"
        private const val BUBBLE_PREFERENCE_NONE = 0
        private const val BUBBLE_PREFERENCE_SELECTED = 2
        private const val FLAG_BUBBLE = 0x00001000
        private const val FLAG_AUTO_EXPAND_BUBBLE = 0x00000001
        private const val FLAG_SUPPRESS_NOTIFICATION = 0x00000002
    }
}

/**
 * Feature #26 (com.android.systemui side, Dual OriginOS 5 + OriginOS 6):
 * Mirrors Chat Bubbles policy inside SystemUI's interruption pipeline (`shouldBubbleUp` and
 * `VisualInterruptionDecisionProviderImpl` bubble decisions) so disabled apps never pop bubbles.
 */
class ChatBubblesSystemUiHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CHAT_BUBBLES)

    @Volatile private var enabled: Boolean = false
    @Volatile private var mode: String = HookPreferences.BUBBLE_MODE_OFF
    @Volatile private var allowedPackages: Set<String> = emptySet()

    @Volatile private var entrySbnField: Field? = null
    @Volatile private var decisionImplCtor: Constructor<*>? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        val entryCls = runCatching {
            Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                false,
                classLoader,
            )
        }.getOrNull() ?: return

        entrySbnField = runCatching {
            entryCls.getDeclaredField("mSbn").apply { isAccessible = true }
        }.getOrNull()

        var hooked = 0

        // Layer 1: NotificationInterruptStateProviderImpl.shouldBubbleUp (OS 5 & OS 6)
        runCatching {
            val provCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.NotificationInterruptStateProviderImpl",
                false,
                classLoader,
            )
            for (m in provCls.declaredMethods) {
                if (m.name == "shouldBubbleUp" &&
                    m.returnType == Boolean::class.javaPrimitiveType &&
                    m.parameterCount >= 1 &&
                    m.parameterTypes[0].isAssignableFrom(entryCls)
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (shouldBlockEntry(chain.getArg(0))) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
        }

        // Layer 2: VisualInterruptionDecisionProviderImpl bubble decisions (Android 15/16)
        runCatching {
            val vidpCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProviderImpl",
                false,
                classLoader,
            )
            val decCls = runCatching {
                Class.forName(
                    "com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProviderImpl\$DecisionImpl",
                    false,
                    classLoader,
                )
            }.getOrNull()
            decisionImplCtor = decCls?.declaredConstructors?.firstOrNull { c ->
                c.parameterCount == 2 &&
                    c.parameterTypes[0] == Boolean::class.javaPrimitiveType &&
                    c.parameterTypes[1] == String::class.java
            }?.apply { isAccessible = true }

            for (m in vidpCls.declaredMethods) {
                if ((m.name == "makeAndLogBubbleDecision" || m.name == "makeUnloggedBubbleDecision") &&
                    m.parameterCount >= 1 &&
                    m.parameterTypes[0].isAssignableFrom(entryCls)
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (shouldBlockEntry(chain.getArg(0))) {
                                val ctor = decisionImplCtor
                                if (ctor != null) {
                                    val blocked = runCatching {
                                        ctor.newInstance(false, "originhooks_bubble_blocked")
                                    }.getOrNull()
                                    if (blocked != null) return@intercept blocked
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
        }

        module.log(Log.INFO, TAG, "Installed ChatBubblesSystemUiHook ($hooked hooks)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_BUBBLE_MODE ||
            key == HookPreferences.KEY_BUBBLE_APP_LIST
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
        mode = runCatching {
            prefs.getString(HookPreferences.KEY_BUBBLE_MODE, HookPreferences.BUBBLE_MODE_OFF)
        }.getOrNull().takeIf {
            it == HookPreferences.BUBBLE_MODE_OFF ||
                it == HookPreferences.BUBBLE_MODE_ON ||
                it == HookPreferences.BUBBLE_MODE_PER_APP
        } ?: HookPreferences.BUBBLE_MODE_OFF
        allowedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_BUBBLE_APP_LIST, "") }.getOrNull(),
        )
    }

    private fun shouldBlockEntry(entry: Any?): Boolean {
        if (!enabled || entry == null) return false
        return when (mode) {
            HookPreferences.BUBBLE_MODE_OFF -> true
            HookPreferences.BUBBLE_MODE_PER_APP -> {
                val pkg = extractSbn(entry)?.packageName
                pkg.isNullOrEmpty() || pkg !in allowedPackages
            }
            else -> false
        }
    }

    private fun extractSbn(entry: Any): StatusBarNotification? = runCatching {
        (entrySbnField?.get(entry) as? StatusBarNotification)
            ?: (entry.javaClass.getMethod("getSbn").invoke(entry) as? StatusBarNotification)
    }.getOrNull()

    companion object {
        private const val TAG = "OriginHooks/ChatBubblesUI"
    }
}
