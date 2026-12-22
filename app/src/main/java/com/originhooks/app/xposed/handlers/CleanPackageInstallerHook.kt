package com.originhooks.app.xposed.handlers

import android.app.Activity
import android.content.SharedPreferences
import android.os.Bundle
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier

/**
 * Feature #38 (com.android.packageinstaller, Dual OriginOS 5 + OriginOS 6):
 * Clean Stock PackageInstaller.
 *
 * Vivo's stock `com.android.packageinstaller` embeds the full native AOSP/Google installer
 * (`com.google.packageinstaller.InstallStaging` & `com.google.packageinstaller.androidq.PackageInstallerActivity`)
 * alongside Vivo's bloated deep-scan / unregistered-app warning / Super Guard / V-Appstore upsell flow.
 *
 * When enabled:
 * 1. Routes `InstallStart` directly to the built-in native AOSP installer flow
 *    (zero 15s deep scan, zero unregistered-app risk warning, zero sandbox checkbox,
 *    zero "Find similar app" / V-Appstore upsell).
 * 2. Blocks `SuperGuardActivity` popup if anything invokes it directly.
 */
class CleanPackageInstallerHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER)

    @Volatile private var enabled: Boolean = false
    @Volatile private var useAospFlow: Boolean = true
    @Volatile private var blockSuperGuard: Boolean = true

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        val hasBuiltInAosp = hasBuiltInAospInstaller(classLoader)
        if (hasBuiltInAosp) {
            hookInstallUtilSpecialSource(classLoader)
            hookInstallStartRouting(classLoader)
        } else {
            module.log(Log.WARN, TAG, "Built-in com.google.packageinstaller flow not found; keeping SuperGuard guard only")
        }
        hookSuperGuardActivity(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_PKG_INST_USE_AOSP ||
            key == HookPreferences.KEY_PKG_INST_BLOCK_SUPER_GUARD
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
        useAospFlow = runCatching {
            prefs.getBoolean(HookPreferences.KEY_PKG_INST_USE_AOSP, true)
        }.getOrDefault(true)
        blockSuperGuard = runCatching {
            prefs.getBoolean(HookPreferences.KEY_PKG_INST_BLOCK_SUPER_GUARD, true)
        }.getOrDefault(true)
    }

    private fun hasBuiltInAospInstaller(cl: ClassLoader): Boolean {
        val staging = runCatching {
            Class.forName("com.google.packageinstaller.InstallStaging", false, cl)
        }.getOrNull()
        val activity = runCatching {
            Class.forName("com.google.packageinstaller.androidq.PackageInstallerActivity", false, cl)
        }.getOrNull() ?: runCatching {
            Class.forName("com.google.packageinstaller.androido.PackageInstallerActivity", false, cl)
        }.getOrNull()
        return staging != null && activity != null
    }

    private fun hookInstallUtilSpecialSource(cl: ClassLoader) {
        runCatching {
            val utilCls = Class.forName("com.google.packageinstaller.InstallUtil", false, cl)
            var hooked = 0
            for (m in utilCls.declaredMethods) {
                if (m.name == "isSpecialSourceAndUpdateOwnership" && m.returnType == Boolean::class.javaPrimitiveType) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && useAospFlow) {
                                return@intercept true
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked InstallUtil.isSpecialSourceAndUpdateOwnership ($hooked)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "InstallUtil hook skipped: ${err.message}")
        }
    }

    private fun hookInstallStartRouting(cl: ClassLoader) {
        runCatching {
            val startCls = Class.forName("com.android.packageinstaller.InstallStart", false, cl)
            var hooked = 0
            for (m in startCls.declaredMethods) {
                if (!Modifier.isStatic(m.modifiers)) continue
                if (m.returnType != Class::class.java) continue
                val p = m.parameterTypes
                if (p.size == 2 &&
                    p[0] == Boolean::class.javaPrimitiveType &&
                    p[1] == Boolean::class.javaPrimitiveType
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && useAospFlow) {
                                val arg1 = chain.getArg(1)
                                return@intercept chain.proceed(arrayOf(true, arg1))
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked InstallStart AOSP routing ($hooked methods)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "InstallStart routing hook failed: ${err.message}")
        }
    }

    private fun hookSuperGuardActivity(cl: ClassLoader) {
        runCatching {
            val guardCls = Class.forName(
                "com.android.packageinstaller.vivo.activity.SuperGuardActivity",
                false,
                cl,
            )
            val onCreate = runCatching {
                guardCls.getDeclaredMethod("onCreate", Bundle::class.java)
            }.getOrNull() ?: return
            onCreate.isAccessible = true
            module.hook(onCreate)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (enabled && blockSuperGuard) {
                        val act = chain.thisObject as? Activity
                        if (act != null && !act.isFinishing) {
                            act.finish()
                        }
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked SuperGuardActivity.onCreate")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SuperGuardActivity hook skipped: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "OriginHooks/CleanPkgInst"
    }
}
