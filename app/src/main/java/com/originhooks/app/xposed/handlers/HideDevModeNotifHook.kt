package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.content.SharedPreferences
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

/**
 * Feature #8 (system_server side): Blocks OriginOS's un-disableable "Developer options enabled"
 * notification posted by com.vivo.daemonService (ID 10100, channel "DEVELOPMENT_MODE") directly
 * inside NotificationManagerService.
 */
class HideDevModeNotifSystemHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF,
    )

    @Volatile private var nmsInstance: Any? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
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
                        if (isEnabled() && isDevModeNotification(pkg, id, notif)) {
                            module.log(
                                Log.INFO,
                                TAG,
                                "Blocked Developer Options notification (pkg=$pkg id=$id channel=${notif?.channelId})",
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

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        if (!isEnabled()) return
        mainHandler.post { cancelExistingNow() }
    }

    fun exportState(out: MutableMap<String, Any>) {
        nmsInstance?.let { out["devnotif_nms"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        nmsInstance = saved["devnotif_nms"]
    }

    private fun cancelExistingNow() {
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
                val args = arrayOfNulls<Any?>(cancelMethod.parameterTypes.size)
                val types = cancelMethod.parameterTypes
                // Standard AOSP cancelNotification(int callingUid, int callingPid, String pkg, String tag, int id, int mustHaveFlags, int mustNotHaveFlags, boolean sendDelete, int userId, int reason, ManagedServiceInfo listener)
                args[0] = 1000 // callingUid = system
                args[1] = android.os.Process.myPid()
                args[2] = TARGET_PKG
                args[3] = null // tag
                args[4] = TARGET_NOTIF_ID
                for (i in 5 until types.size) {
                    args[i] = when (types[i]) {
                        Int::class.javaPrimitiveType -> if (i == 8) -1 else 0 // userId = USER_ALL (-1)
                        Boolean::class.javaPrimitiveType -> false
                        Long::class.javaPrimitiveType -> 0L
                        else -> null
                    }
                }
                cancelMethod.invoke(nms, *args)
                module.log(Log.INFO, TAG, "Canceled existing Developer Options notification")
            }
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "cancelExistingNow skipped", err)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun isDevModeNotification(pkg: String?, id: Int, notif: Notification?): Boolean {
        if (pkg != TARGET_PKG) return false
        if (id == TARGET_NOTIF_ID) return true
        val ch = notif?.channelId
        return ch == TARGET_CHANNEL_ID
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/HideDevNotif"
        const val TARGET_PKG = "com.vivo.daemonService"
        const val TARGET_NOTIF_ID = 10100
        const val TARGET_CHANNEL_ID = "DEVELOPMENT_MODE"
    }
}

/**
 * Feature #8 (optional SystemUI companion): Also hides OriginOS's status-bar developer-mode
 * hood pill (DevelopModeHoodData) whenever Feature #8 is enabled and SystemUI is scoped.
 */
class HideDevModeHoodSystemUiHook(
    private val module: XposedModule,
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
                    if (isEnabled()) {
                        return@intercept false
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked DevelopModeHoodData.checkVisibility()")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "DevelopModeHoodData hook skipped", err)
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/HideDevHood"
    }
}
