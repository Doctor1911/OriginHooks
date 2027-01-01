package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Intent
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Feature #13 (system_server): Blocks Vivo CN domestic redirects and repetitive prompts:
 *  1. V-Appstore market:// hijack in VivoPmsImpl.setDetailPackageForResolveIntent (optionally
 *     routes market:// directly to Google Play Store com.android.vending when installed).
 *  2. V-Appstore download guide redirect in VivoActivityStarterImpl.guideToVivoAppStoreIfNeeded.
 *  3. Repetitive ADB install confirmation prompt in VivoPmsImpl.isNeedVerifyAdbInstall.
 *  4. Optional suppression of repetitive GET_INSTALLED_APPS warning popups in
 *     VivoPmsDatabaseUtils.showGetInstallPackageWarnDialog.
 */
class BlockDomesticPromptsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS,
    )

    @Volatile private var enabled: Boolean = false
    @Volatile private var blockAppStoreRedirect: Boolean = true
    @Volatile private var preferPlayStore: Boolean = true
    @Volatile private var skipAdbInstallVerify: Boolean = true
    @Volatile private var skipAppListWarnDialog: Boolean = false

    @Volatile private var pmsField: Field? = null
    @Volatile private var iPmField: Field? = null
    @Volatile private var getPkgInfoMethod: Method? = null

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookVivoPmsImpl(classLoader)
        hookVivoActivityStarter(classLoader)
        hookVivoPmsDatabaseUtils(classLoader)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_DOMESTIC_BLOCK_APPSTORE ||
            key == HookPreferences.KEY_DOMESTIC_PREFER_PLAY_STORE ||
            key == HookPreferences.KEY_DOMESTIC_SKIP_ADB_VERIFY ||
            key == HookPreferences.KEY_DOMESTIC_SKIP_APP_LIST_WARN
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
        blockAppStoreRedirect = runCatching {
            prefs.getBoolean(HookPreferences.KEY_DOMESTIC_BLOCK_APPSTORE, true)
        }.getOrDefault(true)
        preferPlayStore = runCatching {
            prefs.getBoolean(HookPreferences.KEY_DOMESTIC_PREFER_PLAY_STORE, true)
        }.getOrDefault(true)
        skipAdbInstallVerify = runCatching {
            prefs.getBoolean(HookPreferences.KEY_DOMESTIC_SKIP_ADB_VERIFY, true)
        }.getOrDefault(true)
        skipAppListWarnDialog = runCatching {
            prefs.getBoolean(HookPreferences.KEY_DOMESTIC_SKIP_APP_LIST_WARN, false)
        }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoPmsImpl(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.pm.VivoPmsImpl",
                false,
                classLoader,
            )
            pmsField = runCatching {
                cls.getDeclaredField("mPms").apply { isAccessible = true }
            }.getOrNull()

            var marketHooks = 0
            var adbHooks = 0

            for (method in cls.declaredMethods) {
                if (method.name == "setDetailPackageForResolveIntent") {
                    val params = method.parameterTypes
                    if (params.size >= 2 && params[0] == Intent::class.java) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!enabled || !blockAppStoreRedirect) {
                                    return@intercept chain.proceed()
                                }
                                val intent = chain.getArg(0) as? Intent
                                if (intent != null &&
                                    Intent.ACTION_VIEW == intent.action &&
                                    "market" == intent.scheme &&
                                    intent.`package` == null &&
                                    intent.component == null
                                ) {
                                    val userId = (chain.getArg(1) as? Int) ?: 0
                                    if (preferPlayStore && isPlayStoreInstalled(chain.thisObject, userId)) {
                                        intent.setPackage(PKG_PLAY_STORE)
                                    }
                                    // Skip Vivo's market:// -> com.bbk.appstore hijack completely
                                    HookImpactReporter.record(
                                        metricKey = ImpactMetric.CN_PROMPTS_BLOCKED.key,
                                        cooldownMs = 3_000L,
                                        cooldownKey = "cn_market",
                                    )
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        marketHooks++
                    }
                } else if (method.name == "isNeedVerifyAdbInstall") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled && skipAdbInstallVerify) {
                                HookImpactReporter.record(
                                    metricKey = ImpactMetric.CN_PROMPTS_BLOCKED.key,
                                    cooldownMs = 3_000L,
                                    cooldownKey = "cn_adb",
                                )
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    adbHooks++
                }
            }

            module.log(
                Log.INFO,
                TAG,
                "Hooked VivoPmsImpl (marketHooks=$marketHooks, adbHooks=$adbHooks)",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoPmsImpl domestic hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookVivoActivityStarter(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.android.server.wm.VivoActivityStarterImpl",
                false,
                classLoader,
            )
            var hooked = 0
            for (method in cls.declaredMethods) {
                if (method.name != "guideToVivoAppStoreIfNeeded") continue
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled && blockAppStoreRedirect) {
                            HookImpactReporter.record(
                                metricKey = ImpactMetric.CN_PROMPTS_BLOCKED.key,
                                cooldownMs = 3_000L,
                                cooldownKey = "cn_guide",
                            )
                            return@intercept false
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked VivoActivityStarterImpl.guideToVivoAppStoreIfNeeded ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoActivityStarterImpl hook skipped: ${err.message}")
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
            val method = cls.declaredMethods.firstOrNull {
                it.name == "showGetInstallPackageWarnDialog"
            } ?: return

            val returnCls = method.returnType
            val ctorStatic: Constructor<*>? = returnCls.declaredConstructors.firstOrNull { c ->
                val p = c.parameterTypes
                p.size == 2 &&
                    p[0] == Int::class.javaPrimitiveType &&
                    p[1] == Boolean::class.javaPrimitiveType
            }?.apply { isAccessible = true }

            val ctorInner: Constructor<*>? = returnCls.declaredConstructors.firstOrNull { c ->
                val p = c.parameterTypes
                p.size == 3 &&
                    p[1] == Int::class.javaPrimitiveType &&
                    p[2] == Boolean::class.javaPrimitiveType
            }?.apply { isAccessible = true }

            if (ctorStatic == null && ctorInner == null) return

            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (enabled && skipAppListWarnDialog) {
                        val allowResult = runCatching {
                            when {
                                ctorStatic != null -> ctorStatic.newInstance(0, true)
                                ctorInner != null -> ctorInner.newInstance(chain.thisObject, 0, true)
                                else -> null
                            }
                        }.getOrNull()
                        if (allowResult != null) {
                            HookImpactReporter.record(
                                metricKey = ImpactMetric.CN_PROMPTS_BLOCKED.key,
                                cooldownMs = 3_000L,
                                cooldownKey = "cn_applist",
                            )
                            return@intercept allowResult
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked VivoPmsDatabaseUtils.showGetInstallPackageWarnDialog")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoPmsDatabaseUtils app-list dialog hook skipped: ${err.message}")
        }
    }

    private fun isPlayStoreInstalled(vivoPmsImpl: Any?, userId: Int): Boolean {
        if (vivoPmsImpl == null) return false
        return runCatching {
            val pms = pmsField?.get(vivoPmsImpl) ?: return false
            val ipmF = iPmField ?: pms.javaClass.getDeclaredField("mIPackageManager")
                .apply { isAccessible = true }
                .also { iPmField = it }
            val ipm = ipmF.get(pms) ?: return false
            val m = getPkgInfoMethod ?: ipm.javaClass.getMethod(
                "getPackageInfo",
                String::class.java,
                Long::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).also { getPkgInfoMethod = it }
            m.invoke(ipm, PKG_PLAY_STORE, 0L, userId) != null
        }.getOrDefault(false)
    }

    fun cleanupForHotReload() {
        enabled = false
        pmsField = null
        iPmField = null
        getPkgInfoMethod = null
    }

    companion object {
        private const val TAG = "OriginHooks/DomesticBlock"
        private const val PKG_PLAY_STORE = "com.android.vending"
    }
}
