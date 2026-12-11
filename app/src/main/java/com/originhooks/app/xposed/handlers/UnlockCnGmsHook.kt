package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.SharedPreferences
import android.util.ArrayMap
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

/**
 * Feature #4: Removes China-region GMS restriction system features
 * ("cn.google.services" and "com.google.android.feature.services_updater")
 * directly in SystemConfig during system_server boot, replacing bind-mount ZIP modules.
 */
class UnlockCnGmsHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_UNLOCK_CN_GMS,
    )

    @SuppressLint("BlockedPrivateApi", "PrivateApi")
    fun install(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.server.SystemConfig", false, classLoader)

            runCatching {
                val addFeature = cls.getDeclaredMethod(
                    "addFeature",
                    String::class.java,
                    Int::class.javaPrimitiveType,
                )
                module.hook(addFeature)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val name = chain.getArg(0) as? String
                        if (name != null && name in BLOCKED_FEATURES && isEnabled()) {
                            module.log(Log.INFO, TAG, "Blocked SystemConfig.addFeature($name)")
                            return@intercept null
                        }
                        chain.proceed()
                    }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "SystemConfig.addFeature hook skipped", err)
            }

            runCatching {
                val getFeatures = cls.getDeclaredMethod("getAvailableFeatures")
                module.hook(getFeatures)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val result = chain.proceed()
                        if (result is ArrayMap<*, *> && isEnabled()) {
                            for (feat in BLOCKED_FEATURES) {
                                if (result.remove(feat) != null) {
                                    module.log(Log.INFO, TAG, "Removed $feat from SystemConfig.getAvailableFeatures()")
                                }
                            }
                        }
                        result
                    }
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "SystemConfig.getAvailableFeatures hook skipped", err)
            }

            module.log(Log.INFO, TAG, "Hooked com.android.server.SystemConfig for CN GMS unlock")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook SystemConfig", err)
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/UnlockCnGms"
        const val FEATURE_CN_GOOGLE_SERVICES = "cn.google.services"
        const val FEATURE_SERVICES_UPDATER = "com.google.android.feature.services_updater"

        val BLOCKED_FEATURES: Set<String> = setOf(
            FEATURE_CN_GOOGLE_SERVICES,
            FEATURE_SERVICES_UPDATER,
        )
    }
}
