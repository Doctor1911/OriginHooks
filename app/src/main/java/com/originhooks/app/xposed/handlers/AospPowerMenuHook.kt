package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap

/**
 * Android (AOSP) power menu (OriginOS 5 / 6 / 7, live toggle without restarting SystemUI).
 *
 * Vivo's SystemUI loads `VivoGlobalActionImp` via plugin into `GlobalActionsComponent.mExtension`,
 * while still injecting Android's stock `GlobalActionsImpl` factory in `mGlobalActionsProvider`.
 * On OriginOS 6+, `PluginActionManager` no longer calls `VivoPluginCrashHelper.isDisable()`,
 * and even on OriginOS 5 that check only ran once at boot.
 *
 * Intercepting `GlobalActionsComponent.handleShowGlobalActionsMenu()` directly lets us invoke
 * stock `GlobalActionsImpl.showGlobalActions(this)` when enabled and fall back cleanly to Vivo's
 * power menu (including Power Menu+) when disabled or if any reflection error occurs — with zero
 * SystemUI restart and zero bootloop risk.
 */
class AospPowerMenuHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_POWER_MENU_PLUS)
    private val installed = Collections.synchronizedSet(
        Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()),
    )
    private val mainHandler = Handler(Looper.getMainLooper())
    private val aospInstances = WeakHashMap<Any, Any>()

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    fun install(classLoader: ClassLoader) {
        if (cleanedUp) return
        reloadConfig()
        if (!installed.add(classLoader)) return

        val cls = runCatching { Class.forName(GLOBAL_ACTIONS_COMPONENT, false, classLoader) }.getOrNull()
        if (cls == null) {
            module.log(Log.WARN, TAG, "CLASS_MISSING $GLOBAL_ACTIONS_COMPONENT")
            return
        }

        val methods = cls.declaredMethods.filter { it.name == "handleShowGlobalActionsMenu" }
        if (methods.isEmpty()) {
            module.log(Log.WARN, TAG, "UNSUPPORTED_SIGNATURE $GLOBAL_ACTIONS_COMPONENT#handleShowGlobalActionsMenu")
            return
        }

        var hooked = 0
        for (method in methods) {
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (cleanedUp || !enabled) return@intercept chain.proceed()
                        val component = chain.thisObject ?: return@intercept chain.proceed()
                        if (showAospGlobalActions(component)) {
                            null
                        } else {
                            chain.proceed()
                        }
                    }
                hooked++
            }.onFailure {
                module.log(Log.WARN, TAG, "HOOK_ERROR ${method.name}: ${it.message}")
            }
        }
        module.log(Log.INFO, TAG, "AOSP power menu live hook installed (hooks=$hooked, enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey || key == HookPreferences.KEY_POWER_MENU_STYLE) {
            val wasEnabled = enabled
            reloadConfig()
            if (wasEnabled && !enabled) {
                destroyCachedAospInstances()
            }
            module.log(Log.INFO, TAG, "AOSP power menu config updated (enabled=$enabled)")
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        destroyCachedAospInstances()
        installed.clear()
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            enabled = false
            return
        }
        val prefs = runCatching { prefsProvider() }.getOrNull()
        enabled = HookPreferences.isPowerMenuFeatureEnabled(prefs) &&
            HookPreferences.resolvePowerMenuStyle(prefs) == HookPreferences.POWER_MENU_STYLE_AOSP
    }

    private fun showAospGlobalActions(component: Any): Boolean {
        val impl = getOrCreateAospImpl(component) ?: return false
        return runCatching {
            val showMethod = findShowMethod(impl.javaClass)
                ?: error("showGlobalActions(GlobalActionsManager) not found on ${impl.javaClass.name}")
            showMethod.invoke(impl, component)
            module.log(Log.INFO, TAG, "Opened stock AOSP power menu (${impl.javaClass.simpleName})")
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "AOSP showGlobalActions failed, falling back to Vivo: ${err.message}")
            evictAndDestroy(component, impl)
        }.getOrDefault(false)
    }

    private fun getOrCreateAospImpl(component: Any): Any? {
        synchronized(aospInstances) {
            aospInstances[component]?.let { return it }
        }
        val created = runCatching {
            val providerField = findProviderField(component.javaClass)
                ?: error("mGlobalActionsProvider field not found on ${component.javaClass.name}")
            val provider = providerField.get(component)
                ?: error("mGlobalActionsProvider is null")
            val getMethod = provider.javaClass.getMethod("get")
            val instance = getMethod.invoke(provider)
                ?: error("mGlobalActionsProvider.get() returned null")
            if (instance.javaClass.name.contains("Vivo", ignoreCase = true)) {
                error("Provider returned Vivo implementation (${instance.javaClass.name})")
            }
            instance
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed to create AOSP GlobalActionsImpl: ${err.message}")
        }.getOrNull() ?: return null

        synchronized(aospInstances) {
            if (cleanedUp || !enabled) {
                destroyOnMain(created)
                return null
            }
            val existing = aospInstances[component]
            if (existing != null) {
                destroyOnMain(created)
                return existing
            }
            aospInstances[component] = created
        }
        return created
    }

    private fun evictAndDestroy(component: Any, impl: Any) {
        synchronized(aospInstances) {
            if (aospInstances[component] === impl) {
                aospInstances.remove(component)
            }
        }
        destroyOnMain(impl)
    }

    private fun destroyCachedAospInstances() {
        val snapshot: List<Any> = synchronized(aospInstances) {
            val list = aospInstances.values.toList()
            aospInstances.clear()
            list
        }
        for (impl in snapshot) {
            destroyOnMain(impl)
        }
    }

    private fun destroyOnMain(impl: Any) {
        val task = Runnable {
            runCatching {
                impl.javaClass.getMethod("destroy").invoke(impl)
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
        }
    }

    private fun findProviderField(cls: Class<*>): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            runCatching { cur.getDeclaredField("mGlobalActionsProvider") }.getOrNull()?.let { f ->
                f.isAccessible = true
                return f
            }
            cur = cur.superclass
        }
        // Fallback: look for any Dagger Provider/Factory field for GlobalActionsImpl
        cur = cls
        while (cur != null && cur != Any::class.java) {
            for (f in cur.declaredFields) {
                val typeName = f.type.name
                if (typeName.contains("GlobalActionsImpl", ignoreCase = true) ||
                    (f.name.contains("GlobalActions", ignoreCase = true) &&
                        runCatching { f.type.getMethod("get") }.isSuccess)
                ) {
                    f.isAccessible = true
                    return f
                }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun findShowMethod(cls: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            for (m in cur.declaredMethods) {
                if (m.name == "showGlobalActions" && m.parameterTypes.size == 1) {
                    m.isAccessible = true
                    return m
                }
            }
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/AospPowerMenu"
        private const val GLOBAL_ACTIONS_COMPONENT =
            "com.android.systemui.globalactions.GlobalActionsComponent"
    }
}
