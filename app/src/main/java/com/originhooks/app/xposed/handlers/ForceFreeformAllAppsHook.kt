package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

/**
 * Feature #22 (system_server, Dual OriginOS 5 + OriginOS 6):
 * Force Small Window (Vivo Freeform) for Unsupported Apps & Games.
 *
 * Verified identical across both OriginOS 5 (API 35) and OriginOS 6 (API 36) `vivo-services.jar`:
 * 1. `com.android.server.wm.VivoFreeformActivityManager`:
 *    - `isVivoFreeFormSupportsApp(String)` -> returns `true` for target apps/games (bypassing
 *      blacklist, high-load game list, and non-resizeable manifest gates).
 *    - `isInWhiteListFreeForm(String)` -> returns `true`.
 *    - `isInHighLoadGameAppList(String)` -> returns `false`.
 *    - `isSettingResizeable(RunningTaskInfo)` -> returns `true`.
 * 2. `com.android.server.wm.VivoFreeformMultiWindowConfig`:
 *    - `getMultiWindowConfig(int type)`: strips target packages from `type == 16`
 *      (`mFreeFormUnEnabledApp`) and `type == 32` (`mFreeformHighLoadGameApp`).
 */
class ForceFreeformAllAppsHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FORCE_FREEFORM_ALL)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var selectedPackages: Set<String> = emptySet()

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookVivoFreeformActivityManager(classLoader)
        hookVivoFreeformMultiWindowConfig(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_FORCE_FREEFORM_ALL_APPS ||
            key == HookPreferences.KEY_FORCE_FREEFORM_PACKAGES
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
            prefs.getBoolean(HookPreferences.KEY_FORCE_FREEFORM_ALL_APPS, true)
        }.getOrDefault(true)
        selectedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_FORCE_FREEFORM_PACKAGES, "") }.getOrNull(),
        )
    }

    private fun shouldUnlockPackage(pkg: String?): Boolean {
        if (!enabled || pkg.isNullOrEmpty()) return false
        if (pkg in SYSTEM_PROTECTED_SHELLS) return false
        return allAppsMode || pkg in selectedPackages
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoFreeformActivityManager(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.wm.VivoFreeformActivityManager", false, cl)
            var hooked = 0
            for (method in cls.declaredMethods) {
                when (method.name) {
                    "isVivoFreeFormSupportsApp",
                    "isInWhiteListFreeForm",
                    -> {
                        if (method.parameterCount == 1 && method.parameterTypes[0] == String::class.java) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val pkg = chain.getArg(0) as? String
                                    if (shouldUnlockPackage(pkg)) {
                                        return@intercept true
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }

                    "isInHighLoadGameAppList",
                    "isInUnEnabledListFreeForm",
                    -> {
                        if (method.parameterCount == 1 && method.parameterTypes[0] == String::class.java) {
                            method.isAccessible = true
                            module.hook(method)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val pkg = chain.getArg(0) as? String
                                    if (shouldUnlockPackage(pkg)) {
                                        return@intercept false
                                    }
                                    chain.proceed()
                                }
                            hooked++
                        }
                    }

                    "isSettingResizeable" -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled && allAppsMode) {
                                    return@intercept true
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked VivoFreeformActivityManager ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoFreeformActivityManager hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoFreeformMultiWindowConfig(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.wm.VivoFreeformMultiWindowConfig", false, cl)
            val getConfig = cls.getDeclaredMethod("getMultiWindowConfig", Int::class.javaPrimitiveType)
            getConfig.isAccessible = true
            module.hook(getConfig)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!enabled) return@intercept res
                    val type = chain.getArg(0) as? Int ?: return@intercept res
                    if (type == TYPE_UNENABLED_APP || type == TYPE_HIGH_LOAD_GAME_APP) {
                        val list = res as? ArrayList<*> ?: return@intercept res
                        if (allAppsMode) {
                            return@intercept ArrayList<String>()
                        }
                        if (selectedPackages.isNotEmpty()) {
                            val filtered = ArrayList<String>(list.size)
                            for (item in list) {
                                val pkg = item as? String ?: continue
                                if (pkg !in selectedPackages) {
                                    filtered.add(pkg)
                                }
                            }
                            return@intercept filtered
                        }
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked VivoFreeformMultiWindowConfig.getMultiWindowConfig")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoFreeformMultiWindowConfig hook skipped: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "OriginHooks/ForceFreeform"
        private const val TYPE_UNENABLED_APP = 16
        private const val TYPE_HIGH_LOAD_GAME_APP = 32

        private val SYSTEM_PROTECTED_SHELLS = setOf(
            "android",
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_BBK_LAUNCHER,
            FeatureRegistry.PKG_AOSP_LAUNCHER,
            FeatureRegistry.PKG_VIVO_UPSLIDE,
            FeatureRegistry.PKG_VIVO_RECENTS,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
        )
    }
}
