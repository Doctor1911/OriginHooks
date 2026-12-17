package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.function.Consumer

/**
 * Feature #28 (com.android.systemui, Dual OriginOS 5 + OriginOS 6):
 * Keep Notifications on Lockscreen after Unlocking (Giữ thông báo trên màn hình khoá).
 *
 * Verified against both OriginOS 5 (API 35) and OriginOS 6 (API 36) `SystemUI.apk`:
 * 1. `VivoKeyguardNotificationVisibilityProviderImpl.vivoKeyguardNotificationFilter(entry)`:
 *    On CN OriginOS, Vivo clears `NotificationEntry.mBelongToKeyguard` on unlock (and never sets
 *    it for notifications arriving while unlocked), then hides any entry with `!mBelongToKeyguard`
 *    on the lockscreen. Temporarily forcing `mBelongToKeyguard = true` during
 *    `vivoKeyguardNotificationFilter` keeps all eligible notifications visible on the lockscreen
 *    until opened or swiped away — while preserving Vivo's per-app lockscreen switch, ongoing
 *    notification filter, Focus Mode, Car Mode, and Child Mode rules.
 * 2. AOSP Unseen filter (`OriginalUnseenKeyguardCoordinator$unseenNotifFilter$1` on OS 6,
 *    `KeyguardCoordinator$unseenNotifFilter$1` on OS 5):
 *    Returns `false` when enabled so seen notifications are never filtered out on the lockscreen.
 * 3. Optional Fold into Vivo's native "N notifications" bubble (`VivoKeyguardNotifiNumberView`,
 *    OriginOS 6 only; gracefully skipped on OriginOS 5):
 *    Temporarily overrides `VivoKeyguardNotificationController.mKeyguardNotifSettingsValue = 0`
 *    during `restoreDefaultStyle`, `startAppearAnim`, and `setEnableFullShade` so lockscreen
 *    notifications fold neatly into Vivo's own "N notifications" pill (tap to expand), without
 *    permanently altering Settings.Secure.
 */
class KeepLockscreenNotifHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_KEEP_LOCKSCREEN_NOTIF)

    @Volatile private var enabled: Boolean = false
    @Volatile private var foldIntoBubble: Boolean = true

    @Volatile private var belongToKeyguardField: Field? = null
    @Volatile private var visibilityProviderInstance: Any? = null
    @Volatile private var listenersField: Field? = null
    @Volatile private var styleSettingsValueField: Field? = null
    @Volatile private var keyguardNotifControllerInstance: Any? = null
    @Volatile private var restoreDefaultStyleMethod: Method? = null
    private val hookedUnseenFilterClasses: MutableSet<Class<*>> =
        java.util.Collections.synchronizedSet(java.util.Collections.newSetFromMap(java.util.WeakHashMap()))

    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookVivoVisibilityProvider(classLoader)
        hookUnseenNotifFilters(classLoader)
        hookOs6BubbleFoldStyle(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_LOCK_NOTIF_FOLD_BUBBLE
        ) {
            reloadConfig()
            refreshLockscreenListLive()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        foldIntoBubble = runCatching {
            prefs.getBoolean(HookPreferences.KEY_LOCK_NOTIF_FOLD_BUBBLE, true)
        }.getOrDefault(true)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoVisibilityProvider(cl: ClassLoader) {
        runCatching {
            val entryCls = Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotificationEntry",
                false,
                cl,
            )
            belongToKeyguardField = findField(entryCls, "mBelongToKeyguard")

            val providerCls = Class.forName(
                "com.android.systemui.statusbar.notification.interruption.VivoKeyguardNotificationVisibilityProviderImpl",
                false,
                cl,
            )
            listenersField = findField(providerCls, "onStateChangedListeners")

            var hooked = 0
            for (method in providerCls.declaredMethods) {
                if (method.name == "vivoKeyguardNotificationFilter" && method.parameterCount == 1) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (visibilityProviderInstance == null) {
                                visibilityProviderInstance = chain.thisObject
                            }
                            if (!enabled) return@intercept chain.proceed()

                            val entry = chain.getArg(0)
                            val field = belongToKeyguardField
                            if (entry != null && field != null && entryCls.isInstance(entry)) {
                                val oldVal = runCatching { field.getBoolean(entry) }.getOrDefault(true)
                                if (!oldVal) {
                                    runCatching { field.setBoolean(entry, true) }
                                    return@intercept try {
                                        chain.proceed()
                                    } finally {
                                        runCatching { field.setBoolean(entry, false) }
                                    }
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked VivoKeyguardNotificationVisibilityProviderImpl ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoKeyguardNotificationVisibilityProviderImpl hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookUnseenNotifFilters(cl: ClassLoader) {
        // 1. Direct class-name attempts (unobfuscated OS 5 / AOSP builds)
        val directClasses = listOf(
            "com.android.systemui.statusbar.notification.collection.coordinator.OriginalUnseenKeyguardCoordinator\$unseenNotifFilter\$1",
            "com.android.systemui.statusbar.notification.collection.coordinator.KeyguardCoordinator\$unseenNotifFilter\$1",
        )
        for (clsName in directClasses) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                hookUnseenFilterClass(cls)
            }
        }

        // 2. Dynamic discovery on OS 6 (where R8 merges/renames the anonymous unseenNotifFilter class)
        //    AND OS 5: hook Coordinator.attach(NotifPipeline) and NotifPipeline.addFinalizeFilter(NotifFilter)
        //    to read the actual runtime class of `unseenNotifFilter` and hook its `shouldFilterOut`.
        val coordinatorClasses = listOf(
            "com.android.systemui.statusbar.notification.collection.coordinator.OriginalUnseenKeyguardCoordinator",
            "com.android.systemui.statusbar.notification.collection.coordinator.KeyguardCoordinator",
        )
        for (coordName in coordinatorClasses) {
            runCatching {
                val coordCls = Class.forName(coordName, false, cl)
                val filterField = findField(coordCls, "unseenNotifFilter")
                // Also inspect the field's declared type immediately (works even on Hot Reload!)
                if (filterField != null && filterField.type.name != "com.android.systemui.statusbar.notification.collection.listbuilder.pluggable.NotifFilter") {
                    hookUnseenFilterClass(filterField.type)
                }
                for (method in coordCls.declaredMethods) {
                    if (method.name == "attach" && method.parameterCount == 1) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val self = chain.thisObject
                                if (self != null && filterField != null) {
                                    runCatching { filterField.get(self) }
                                        .getOrNull()
                                        ?.let { hookUnseenFilterClass(it.javaClass) }
                                }
                                chain.proceed()
                            }
                    }
                }
            }
        }

        // 3. Fallback: catch any NotifFilter registered in NotifPipeline whose name contains "unseen"
        runCatching {
            val pipelineCls = Class.forName(
                "com.android.systemui.statusbar.notification.collection.NotifPipeline",
                false,
                cl,
            )
            for (method in pipelineCls.declaredMethods) {
                if (method.name == "addFinalizeFilter" && method.parameterCount == 1) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val filter = chain.getArg(0)
                            if (filter != null) {
                                val filterName = runCatching {
                                    findField(filter.javaClass, "mName")?.get(filter) as? String
                                }.getOrNull().orEmpty()
                                if (filterName.contains("unseen", ignoreCase = true)) {
                                    hookUnseenFilterClass(filter.javaClass)
                                }
                            }
                            chain.proceed()
                        }
                }
            }
        }
    }

    private fun hookUnseenFilterClass(cls: Class<*>) {
        if (!hookedUnseenFilterClasses.add(cls)) return
        var hooked = 0
        for (method in cls.declaredMethods) {
            if (method.name == "shouldFilterOut" && method.parameterCount == 2) {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled) return@intercept false
                        chain.proceed()
                    }
                hooked++
            }
        }
        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Hooked unseen lockscreen notification filter ${cls.name} ($hooked methods)")
        }
    }

    /**
     * OriginOS 6 native "N notifications" bubble fold (`VivoKeyguardNotifiNumberView`, state = 0).
     * Gracefully skipped on OriginOS 5 where `VivoKeyguardNotificationController` does not exist.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookOs6BubbleFoldStyle(cl: ClassLoader) {
        runCatching {
            val ctrlCls = Class.forName(
                "com.vivo.systemui.statusbar.notification.keyguard.VivoKeyguardNotificationController",
                false,
                cl,
            )
            val valField = findField(ctrlCls, "mKeyguardNotifSettingsValue") ?: return
            styleSettingsValueField = valField

            var hooked = 0
            for (ctor in ctrlCls.declaredConstructors) {
                ctor.isAccessible = true
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        chain.thisObject?.let { keyguardNotifControllerInstance = it }
                        res
                    }
            }
            // 1. Capture controller instance & override during restoreDefaultStyle(String)
            for (method in ctrlCls.declaredMethods) {
                if (method.name == "restoreDefaultStyle" && method.parameterCount == 1) {
                    method.isAccessible = true
                    restoreDefaultStyleMethod = method
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val ctrl = chain.thisObject
                            if (ctrl != null) keyguardNotifControllerInstance = ctrl
                            if (enabled && foldIntoBubble && ctrl != null) {
                                return@intercept withForcedBubbleStyle(ctrl, valField) { chain.proceed() }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }

            // 2. Override during VivoKeyguardNotificationStyleManagement.startAppearAnim(boolean)
            runCatching {
                val styleCls = Class.forName(
                    "com.vivo.systemui.statusbar.notification.VivoKeyguardNotificationStyleManagement",
                    false,
                    cl,
                )
                for (method in styleCls.declaredMethods) {
                    if (method.name == "startAppearAnim" && method.parameterCount == 1) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val ctrl = keyguardNotifControllerInstance
                                if (enabled && foldIntoBubble && ctrl != null) {
                                    return@intercept withForcedBubbleStyle(ctrl, valField) { chain.proceed() }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }

            // 3. Override during VivoKeyguardNotificationStateManage.setEnableFullShade(...)
            runCatching {
                val stateCls = Class.forName(
                    "com.vivo.systemui.statusbar.notification.VivoKeyguardNotificationStateManage",
                    false,
                    cl,
                )
                for (method in stateCls.declaredMethods) {
                    if (method.name == "setEnableFullShade" && method.parameterCount == 3) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val ctrl = keyguardNotifControllerInstance
                                if (enabled && foldIntoBubble && ctrl != null) {
                                    return@intercept withForcedBubbleStyle(ctrl, valField) { chain.proceed() }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }

            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked OS 6 lockscreen bubble fold style ($hooked methods)")
            }
        }.onFailure {
            module.log(Log.DEBUG, TAG, "OS 6 lockscreen bubble fold skipped (OS 5 path)")
        }
    }

    private inline fun withForcedBubbleStyle(ctrl: Any, valField: Field, block: () -> Any?): Any? {
        val oldStyle = runCatching { valField.getInt(ctrl) }.getOrDefault(0)
        if (oldStyle == 0) return block()
        runCatching { valField.setInt(ctrl, 0) }
        return try {
            block()
        } finally {
            runCatching { valField.setInt(ctrl, oldStyle) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun refreshLockscreenListLive() {
        mainHandler.post {
            runCatching {
                val provider = visibilityProviderInstance
                val lField = listenersField
                if (provider != null && lField != null) {
                    val listenerSet = lField.get(provider)
                    if (listenerSet is Iterable<*>) {
                        for (item in listenerSet) {
                            (item as? Consumer<String>)?.accept("originhooks_keep_lockscreen_notif")
                        }
                    } else if (listenerSet != null) {
                        val inner = findField(listenerSet.javaClass, "listeners")?.get(listenerSet) as? Iterable<*>
                        inner?.forEach { item ->
                            (item as? Consumer<String>)?.accept("originhooks_keep_lockscreen_notif")
                        }
                    }
                }
            }
            runCatching {
                val ctrl = keyguardNotifControllerInstance
                val restore = restoreDefaultStyleMethod
                if (ctrl != null && restore != null) {
                    restore.invoke(ctrl, "originhooks_pref_change")
                }
            }
        }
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
        private const val TAG = "OriginHooks/KeepLockNotif"
    }
}
