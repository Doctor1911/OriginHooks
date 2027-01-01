package com.originhooks.app.xposed.handlers.clocktemplates

import io.github.libxposed.api.XposedInterface

/**
 * Internal facade bridging [com.originhooks.app.xposed.handlers.LockscreenClockTemplatesHook]
 * with the package-private ClockTemplates renderer/editor classes.
 */
internal object ClockTemplatesBridge {
    fun attach(module: XposedInterface, isEditorProcess: Boolean) {
        ClockXposedCompat.attach(module)
        TemplateConfig.setEditorProcess(isEditorProcess)
    }

    fun updateRemoteFlags(enabled: Boolean, showTab: Boolean) {
        TemplateConfig.updateRemoteFlags(enabled, showTab)
    }

    fun installPluginHooks(classLoader: ClassLoader) {
        OriginGlassHelper.initPluginSupport(classLoader)
        TemplateRendererHook.installHooks(classLoader)
        TemplateEditorHook.installHooks(classLoader)
    }

    fun refreshAll() {
        TemplateRendererHook.refreshAll(null)
    }

    fun exportHotReloadComponents(): List<Any> =
        TemplateRendererHook.exportHotReloadComponents()

    fun exportHotReloadBoxBounds(): Map<Any, FloatArray> =
        TemplateRendererHook.exportHotReloadBoxBounds()

    fun restoreHotReloadState(components: List<*>?, boxBounds: Map<*, *>?) {
        TemplateRendererHook.restoreHotReloadState(components, boxBounds)
    }

    fun cleanupForHotReload() {
        TemplateConfig.cleanupForHotReload()
        TemplateEditorHook.cleanupForHotReload()
        TemplateRendererHook.cleanupForHotReload()
        OriginGlassHelper.cleanupForHotReload()
        FontBank.cleanupForHotReload()
        ClockXposedCompat.detach()
    }
}
