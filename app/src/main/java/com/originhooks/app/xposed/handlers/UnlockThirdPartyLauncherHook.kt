package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.ResolveInfo
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Field

/**
 * Feature #12 (system_server): Unlocks 3rd-party launchers (Nova, Lawnchair, Niagara, etc.)
 * on OriginOS CN so they are never blocked or auto-reset back to com.bbk.launcher2.
 *
 * Mirrors Global ROM (mIsOverseas == true) behavior directly in VivoPmsImpl & VivoPmsDatabaseUtils:
 *  - VivoPmsImpl.isHomeRestriction(Intent) -> false
 *  - VivoPmsImpl.getHomeRestrictionEnabled() -> false
 *  - VivoPmsImpl.goBackBbkHome(Intent, long, int, ResolveInfo) -> returns existing ResolveInfo
 *  - VivoPmsDatabaseUtils.getHomeRestrictionEnabled() -> false
 *  - VivoPmsDatabaseUtils.updatemLockSystemHomeState(Context) -> forces persist.home.restr.enable=false
 */
class UnlockThirdPartyLauncherHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER,
    )

    @Volatile private var enabled: Boolean = false
    @Volatile private var dbUtilsInstance: Any? = null
    @Volatile private var homeRestrField: Field? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookVivoPmsDatabaseUtils(classLoader)
        hookVivoPmsImpl(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        reloadConfig()
        syncPropertyState()
    }

    fun exportState(out: MutableMap<String, Any>) {
        dbUtilsInstance?.let { out["launcher_db_utils"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        dbUtilsInstance = saved["launcher_db_utils"]
        reloadConfig()
        syncPropertyState()
    }

    private fun reloadConfig() {
        enabled = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun syncPropertyState() {
        if (!enabled) return
        runCatching {
            dbUtilsInstance?.let { inst ->
                homeRestrField?.setBoolean(inst, false)
            }
            val spCls = Class.forName("android.os.SystemProperties")
            val setMethod = spCls.getMethod("set", String::class.java, String::class.java)
            setMethod.invoke(null, "persist.home.restr.enable", "false")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoPmsDatabaseUtils(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.pm.VivoPmsDatabaseUtils",
                false,
                classLoader,
            )
            homeRestrField = runCatching {
                cls.getDeclaredField("mHomeRestrictionEnabled").apply { isAccessible = true }
            }.getOrNull()

            runCatching {
                val getMethod = cls.getDeclaredMethod("getHomeRestrictionEnabled")
                module.hook(getMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        dbUtilsInstance = chain.thisObject
                        if (enabled) return@intercept false
                        chain.proceed()
                    }
            }

            for (method in cls.declaredMethods) {
                if (method.name != "updatemLockSystemHomeState") continue
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        dbUtilsInstance = chain.thisObject
                        val res = chain.proceed()
                        if (enabled) {
                            syncPropertyState()
                        }
                        res
                    }
            }

            module.log(Log.INFO, TAG, "Hooked VivoPmsDatabaseUtils home restriction")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoPmsDatabaseUtils hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoPmsImpl(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.pm.VivoPmsImpl",
                false,
                classLoader,
            )
            var hooked = 0

            for (method in cls.declaredMethods) {
                when (method.name) {
                    "isHomeRestriction" -> {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled) return@intercept false
                                chain.proceed()
                            }
                        hooked++
                    }
                    "getHomeRestrictionEnabled" -> {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled) return@intercept false
                                chain.proceed()
                            }
                        hooked++
                    }
                    "goBackBbkHome" -> {
                        val params = method.parameterTypes
                        if (params.size == 4 &&
                            params[0] == Intent::class.java &&
                            params[3] == ResolveInfo::class.java
                        ) {
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val existingRi = chain.getArg(3) as? ResolveInfo
                                    if (enabled && existingRi != null) {
                                        return@intercept existingRi
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }
                }
            }

            module.log(Log.INFO, TAG, "Hooked VivoPmsImpl launcher protection ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoPmsImpl hook skipped: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "OriginHooks/LauncherUnlock"
    }
}
