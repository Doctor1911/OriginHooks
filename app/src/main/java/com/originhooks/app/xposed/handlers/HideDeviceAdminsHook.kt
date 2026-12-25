package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Binder
import android.os.Process
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.concurrent.ConcurrentHashMap

/**
 * Per-App Hide Active Device Admins & Profile/Device Owner (`system_server`, Dual OriginOS 5 & 6).
 *
 * Hooks `com.android.server.devicepolicy.DevicePolicyManagerService` directly inside `system_server`
 * so selected apps receive an empty/inactive Device Admin & Profile/Device Owner response without
 * requiring those apps to be added to LSPosed's scope, and without affecting Settings, SystemUI,
 * or Work Profile managers (such as Shelter).
 */
class HideDeviceAdminsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_HIDE_DEVICE_ADMINS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var targetPackages: Set<String> = emptySet()
    @Volatile private var dpmsContextField: Field? = null
    @Volatile private var cachedContext: Context? = null
    private val uidMatchCache: ConcurrentHashMap<Int, Boolean> = ConcurrentHashMap()

    @SuppressLint("PrivateApi")
    fun install(cl: ClassLoader) {
        reloadConfig()
        runCatching {
            val dpmsCls = Class.forName(CLASS_DPMS, false, cl)
            dpmsContextField = findFieldInHierarchy(dpmsCls, "mContext")

            var hooked = 0
            for (m in dpmsCls.declaredMethods) {
                val returnNull = when (m.name) {
                    "getActiveAdmins" -> m.parameterCount == 1 && m.parameterTypes[0] == Int::class.javaPrimitiveType
                    "getProfileOwnerAsUser" -> m.parameterCount == 1 && m.parameterTypes[0] == Int::class.javaPrimitiveType
                    "getProfileOwnerName" -> m.parameterCount == 1 && m.parameterTypes[0] == Int::class.javaPrimitiveType
                    "getProfileOwnerOrDeviceOwnerSupervisionComponent" -> m.parameterCount == 1
                    "getDeviceOwnerComponent" -> m.parameterCount == 1 && m.parameterTypes[0] == Boolean::class.javaPrimitiveType
                    "getDeviceOwnerComponentOnUser" -> m.parameterCount == 1 && m.parameterTypes[0] == Int::class.javaPrimitiveType
                    "getDeviceOwnerName" -> m.parameterCount == 0
                    "getDeviceOwnerOrganizationName" -> m.parameterCount == 0
                    else -> false
                }
                val returnFalse = when (m.name) {
                    "isAdminActive",
                    "packageHasActiveAdmins",
                    "isDeviceOwner",
                    "isProfileOwner",
                    "isProfileOwnerOfOrganizationOwnedDevice",
                    "isOrganizationOwnedDeviceWithManagedProfile",
                    -> m.returnType == Boolean::class.javaPrimitiveType
                    else -> false
                }
                val returnUserNull = m.name == "getDeviceOwnerUserId" &&
                    m.parameterCount == 0 &&
                    m.returnType == Int::class.javaPrimitiveType

                if (!returnNull && !returnFalse && !returnUserNull) continue

                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (shouldSpoofCaller(chain.thisObject)) {
                            return@intercept when {
                                returnFalse -> false
                                returnUserNull -> USER_NULL
                                else -> null
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(
                Log.INFO,
                TAG,
                "Hooked DevicePolicyManagerService ($hooked methods, enabled=$enabled targets=${targetPackages.size})",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to hook DevicePolicyManagerService: ${err.message}")
        }
    }

    fun cleanupForHotReload() {
        enabled = false
        targetPackages = emptySet()
        uidMatchCache.clear()
        dpmsContextField = null
        cachedContext = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_HIDE_DEVICE_ADMINS_APP_LIST
        ) {
            return
        }
        reloadConfig()
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        targetPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_HIDE_DEVICE_ADMINS_APP_LIST, "") }.getOrNull(),
        )
        uidMatchCache.clear()
    }

    private fun shouldSpoofCaller(dpmsInstance: Any?): Boolean {
        if (!enabled) return false
        val targets = targetPackages
        if (targets.isEmpty()) return false
        val uid = Binder.getCallingUid()
        val appId = uid % PER_USER_RANGE
        // Never spoof for system_server, root, phone, Settings, or other core UIDs (< 10000)
        if (appId < Process.FIRST_APPLICATION_UID) return false

        uidMatchCache[uid]?.let { return it }

        val ctx = resolveContext(dpmsInstance) ?: return false
        val pkgs = resolvePackagesForUid(ctx, uid)
        val matched = pkgs != null && pkgs.any { it in targets }
        if (uidMatchCache.size > 512) {
            uidMatchCache.clear()
        }
        uidMatchCache[uid] = matched
        return matched
    }

    @SuppressLint("PrivateApi")
    private fun resolveContext(dpmsInstance: Any?): Context? {
        cachedContext?.let { return it }
        val ctx = runCatching {
            (dpmsInstance?.let { dpmsContextField?.get(it) as? Context }) ?: run {
                val at = Class.forName("android.app.ActivityThread")
                val cur = at.getMethod("currentActivityThread").invoke(null)
                at.getMethod("getSystemContext").invoke(cur) as? Context
            }
        }.getOrNull()
        if (ctx != null) cachedContext = ctx
        return ctx
    }

    private fun resolvePackagesForUid(ctx: Context, uid: Int): Array<String>? {
        val token = Binder.clearCallingIdentity()
        return try {
            ctx.packageManager?.getPackagesForUid(uid)
        } catch (_: Throwable) {
            null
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
        private const val TAG = "OriginHooks/HideDevAdmins"
        private const val CLASS_DPMS = "com.android.server.devicepolicy.DevicePolicyManagerService"
        private const val PER_USER_RANGE = 100_000
        private const val USER_NULL = -10_000
    }
}
