package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.os.Binder
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method

/**
 * Feature #3: Disables Vivo/iQOO OriginOS screen-off background network restriction
 * directly inside system_server (NetworkPolicyManagerService + VivoNetworkPolicyManagerServiceImpl),
 * replacing the old overlayfs ZIP module with instant live ON/OFF toggling.
 */
class DisableBgNetRestrictHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_DISABLE_BG_NET_RESTRICT,
    )

    @Volatile private var npmsInstance: Any? = null
    @Volatile private var setBgRestrictMethod: Method? = null
    @Volatile private var enableFirewallChainMethod: Method? = null
    @Volatile private var backgroundFirewallChainId: Int = DEFAULT_FIREWALL_CHAIN_BACKGROUND
    private val mainHandler = Handler(Looper.getMainLooper())

    fun install(classLoader: ClassLoader) {
        hookNetworkPolicyManagerService(classLoader)
        hookVivoNpmsImpl(classLoader)
    }

    fun exportState(out: MutableMap<String, Any>) {
        npmsInstance?.let { out["bgnet_npms"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        npmsInstance = saved["bgnet_npms"]
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        if (!isEnabled()) return
        mainHandler.post {
            liftRestrictionNow()
        }
    }

    private fun hookNetworkPolicyManagerService(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.net.NetworkPolicyManagerService", false, cl)

            // Capture instance early when systemReady runs
            for (method in cls.declaredMethods) {
                if (method.name == "systemReady") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            npmsInstance = chain.thisObject
                            chain.proceed()
                        }
                }
            }

            // Resolve FIREWALL_CHAIN_BACKGROUND constant (6 on Android 15/16)
            backgroundFirewallChainId = runCatching {
                val npmCls = Class.forName("android.net.NetworkPolicyManager", false, cl)
                npmCls.getField("FIREWALL_CHAIN_BACKGROUND").getInt(null)
            }.getOrDefault(DEFAULT_FIREWALL_CHAIN_BACKGROUND)

            val hookedOs6 = runCatching {
                val setState = cls.getDeclaredMethod(
                    "setBackgroundNetworkRestrictState",
                    Boolean::class.javaPrimitiveType,
                )
                setBgRestrictMethod = setState

                module.hook(setState)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        npmsInstance = chain.thisObject
                        val isRestricted = chain.getArg(0) as? Boolean ?: false
                        if (isRestricted && isEnabled()) {
                            module.log(Log.INFO, TAG, "Blocked NPMS.setBackgroundNetworkRestrictState(true)")
                            return@intercept true
                        }
                        chain.proceed()
                    }
                module.log(Log.INFO, TAG, "Hooked NetworkPolicyManagerService.setBackgroundNetworkRestrictState (OS 6)")
                true
            }.getOrDefault(false)

            // OriginOS 5 (Android 15) fallback: hook FIREWALL_CHAIN_BACKGROUND & exemption check
            if (!hookedOs6) {
                runCatching {
                    val enableChain = cls.getDeclaredMethod(
                        "enableFirewallChainUL",
                        Int::class.javaPrimitiveType,
                        Boolean::class.javaPrimitiveType,
                    ).apply { isAccessible = true }
                    enableFirewallChainMethod = enableChain

                    module.hook(enableChain)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            npmsInstance = chain.thisObject
                            val chainId = chain.getArg(0) as? Int ?: -1
                            val enable = chain.getArg(1) as? Boolean ?: false
                            if (chainId == backgroundFirewallChainId && enable && isEnabled()) {
                                module.log(Log.INFO, TAG, "Blocked NPMS.enableFirewallChainUL(BACKGROUND, true) (OS 5)")
                                return@intercept chain.proceed(arrayOf<Any>(chainId, false))
                            }
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked NPMS.enableFirewallChainUL(BACKGROUND) (OS 5)")
                }
                runCatching {
                    val isExempt = cls.getDeclaredMethod(
                        "isUidExemptFromBackgroundRestrictions",
                        Int::class.javaPrimitiveType,
                    ).apply { isAccessible = true }
                    module.hook(isExempt)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            npmsInstance = chain.thisObject
                            if (isEnabled()) {
                                return@intercept true
                            }
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked NPMS.isUidExemptFromBackgroundRestrictions (OS 5)")
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "NPMS hook skipped (non-Vivo ROM or method changed)", err)
        }
    }

    private fun hookVivoNpmsImpl(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.net.VivoNetworkPolicyManagerServiceImpl", false, cl)

            runCatching {
                val setState = cls.getDeclaredMethod(
                    "setBackgroundNetworkRestrictState",
                    Boolean::class.javaPrimitiveType,
                )
                module.hook(setState)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val isRestrict = chain.getArg(0) as? Boolean ?: false
                        if (isRestrict && isEnabled()) {
                            return@intercept chain.proceed(arrayOf(false))
                        }
                        chain.proceed()
                    }
            }

            runCatching {
                val isExempt = cls.getDeclaredMethod(
                    "isExemptBackgroundNetworkUid",
                    Int::class.javaPrimitiveType,
                )
                module.hook(isExempt)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isEnabled()) {
                            return@intercept true
                        }
                        chain.proceed()
                    }
            }

            module.log(Log.INFO, TAG, "Hooked VivoNetworkPolicyManagerServiceImpl")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoNetworkPolicyManagerServiceImpl hook skipped", err)
        }
    }

    private fun liftRestrictionNow() {
        val instance = npmsInstance ?: return
        val method = setBgRestrictMethod
        val chainMethod = enableFirewallChainMethod
        if (method == null && chainMethod == null) return
        val token = Binder.clearCallingIdentity()
        try {
            if (method != null) {
                method.invoke(instance, false)
            } else if (chainMethod != null) {
                chainMethod.invoke(instance, backgroundFirewallChainId, false)
            }
            module.log(Log.INFO, TAG, "Lifted active background network restriction live")
        } catch (err: Throwable) {
            module.log(Log.WARN, TAG, "Failed to lift active background network restriction", err)
        } finally {
            Binder.restoreCallingIdentity(token)
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/BgNetRestrict"
        private const val DEFAULT_FIREWALL_CHAIN_BACKGROUND = 6
    }
}
