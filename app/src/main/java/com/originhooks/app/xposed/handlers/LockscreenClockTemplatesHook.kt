package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.handlers.clocktemplates.ClockTemplatesBridge
import io.github.libxposed.api.XposedInterface
import java.util.Collections
import java.util.WeakHashMap

/**
 * Lockscreen Clock Templates — Monet Bubbles & Liquid Glass (OriginOS 6 & 7).
 * Ported & modernized from ClockTemplates v1.4.0 (by Endge) onto `libxposed` API 102 with
 * `ExceptionMode.PROTECTIVE`, live `RemotePreferences`, multi-language Lockscreen Editor UI,
 * and full LSPosed Hot Reload safety.
 *
 * Scopes:
 * - `com.android.systemui` + `com.vivo.systemuiplugin` (Lockscreen & AOD clock rendering)
 * - `com.bbk.theme` (injects the 3rd "More" tab inside OriginOS's native Lockscreen Editor)
 */
class LockscreenClockTemplatesHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var isEditorProcess: Boolean = false
    @Volatile private var watchersInstalled: Boolean = false

    private val hookedPluginLoaders: MutableSet<ClassLoader> =
        Collections.newSetFromMap(Collections.synchronizedMap(WeakHashMap()))
    @Volatile private var pendingRestoredComponents: List<*>? = null
    @Volatile private var pendingRestoredBounds: Map<*, *>? = null

    fun installSystemUi(classLoader: ClassLoader, savedState: Map<*, *>? = null) {
        cleanedUp = false
        isEditorProcess = false
        pendingRestoredComponents = savedState?.get(STATE_KEY_ACTIVE_COMPONENTS) as? List<*>
        pendingRestoredBounds = savedState?.get(STATE_KEY_BOX_BOUNDS) as? Map<*, *>
        ClockTemplatesBridge.attach(module, isEditorProcess = false)
        reloadConfigAndRefresh(refresh = false)
        tryHookPluginClassLoader(classLoader)
    }

    fun installSystemUiPlugin(pluginClassLoader: ClassLoader) {
        if (cleanedUp) return
        ClockTemplatesBridge.attach(module, isEditorProcess = isEditorProcess)
        reloadConfigAndRefresh(refresh = false)
        tryHookPluginClassLoader(pluginClassLoader)
    }

    fun installThemeEditor(classLoader: ClassLoader, savedState: Map<*, *>?) {
        cleanedUp = false
        isEditorProcess = true
        ClockTemplatesBridge.attach(module, isEditorProcess = true)
        reloadConfigAndRefresh(refresh = false)
        tryHookPluginClassLoader(classLoader)
        installEditorClassLoaderWatchers()
        (savedState?.get(STATE_KEY_THEME_PLUGIN_CLS) as? List<*>)?.forEach { item ->
            val pluginCl = item as? ClassLoader ?: return@forEach
            tryHookPluginClassLoader(pluginCl)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey || key == HookPreferences.KEY_CLOCK_TPL_SHOW_TAB) {
            reloadConfigAndRefresh(refresh = true)
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        if (isEditorProcess) {
            val snapshot = synchronized(hookedPluginLoaders) { hookedPluginLoaders.toList() }
            if (snapshot.isNotEmpty()) {
                out[STATE_KEY_THEME_PLUGIN_CLS] = snapshot
            }
            return
        }
        val comps = ClockTemplatesBridge.exportHotReloadComponents()
        if (comps.isNotEmpty()) {
            out[STATE_KEY_ACTIVE_COMPONENTS] = comps
        }
        val bounds = ClockTemplatesBridge.exportHotReloadBoxBounds()
        if (bounds.isNotEmpty()) {
            out[STATE_KEY_BOX_BOUNDS] = bounds
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        watchersInstalled = false
        pendingRestoredComponents = null
        pendingRestoredBounds = null
        ClockTemplatesBridge.cleanupForHotReload()
    }

    private fun reloadConfigAndRefresh(refresh: Boolean) {
        val prefs = prefsProvider()
        val enabled = if (prefs != null) {
            runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        } else {
            false
        }
        val showTab = if (prefs != null) {
            runCatching { prefs.getBoolean(HookPreferences.KEY_CLOCK_TPL_SHOW_TAB, true) }.getOrDefault(true)
        } else {
            true
        }
        ClockTemplatesBridge.updateRemoteFlags(enabled = enabled, showTab = showTab)
        if (refresh && !cleanedUp) {
            ClockTemplatesBridge.refreshAll()
        }
    }

    private fun tryHookPluginClassLoader(cl: ClassLoader?) {
        if (cl == null || cleanedUp) return
        synchronized(hookedPluginLoaders) {
            if (hookedPluginLoaders.contains(cl)) return
            val hasTimeComponent = runCatching { cl.loadClass(CLS_TIME_COMPONENT) }.isSuccess
            if (!hasTimeComponent) return
            hookedPluginLoaders.add(cl)
        }
        ClockTemplatesBridge.installPluginHooks(cl)
        val restoredComps = pendingRestoredComponents
        val restoredBounds = pendingRestoredBounds
        pendingRestoredComponents = null
        pendingRestoredBounds = null
        if (!restoredComps.isNullOrEmpty() || !restoredBounds.isNullOrEmpty()) {
            ClockTemplatesBridge.restoreHotReloadState(restoredComps, restoredBounds)
        }
        module.log(Log.INFO, TAG, "Attached Lockscreen Clock Templates hooks (editor=$isEditorProcess)")
    }

    @SuppressLint("PrivateApi")
    private fun installEditorClassLoaderWatchers() {
        if (watchersInstalled || cleanedUp) return
        watchersInstalled = true

        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            for (ctor in baseDexCls.declaredConstructors) {
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            val cl = chain.thisObject as? ClassLoader
                            val s = cl?.toString().orEmpty()
                            if (cl != null && s.contains("SystemUIPlugin", ignoreCase = true)) {
                                tryHookPluginClassLoader(cl)
                            }
                        }
                        res
                    }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "BaseDexClassLoader watcher failed: ${err.message}")
        }

        runCatching {
            val loadedApkCls = Class.forName("android.app.LoadedApk")
            val getCl = loadedApkCls.getDeclaredMethod("getClassLoader")
            val pkgField = runCatching {
                loadedApkCls.getDeclaredField("mPackageName").apply { isAccessible = true }
            }.getOrNull()
            module.hook(getCl)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp && res is ClassLoader) {
                        val pkg = runCatching { pkgField?.get(chain.thisObject) as? String }.getOrNull()
                        if (pkg == FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN ||
                            res.toString().contains("SystemUIPlugin", ignoreCase = true)
                        ) {
                            tryHookPluginClassLoader(res)
                        }
                    }
                    res
                }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "LoadedApk.getClassLoader watcher failed: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "OriginHooks/ClockTemplates"
        private const val CLS_TIME_COMPONENT = "com.vivo.systemuiplugin.keyguard.time.style.TimeComponent"
        private const val STATE_KEY_THEME_PLUGIN_CLS = "clock_tpl_theme_plugin_cls"
        private const val STATE_KEY_ACTIVE_COMPONENTS = "clock_tpl_active_components"
        private const val STATE_KEY_BOX_BOUNDS = "clock_tpl_box_bounds"
    }
}
