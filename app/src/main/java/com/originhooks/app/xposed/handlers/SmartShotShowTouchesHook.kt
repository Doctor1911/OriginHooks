package com.originhooks.app.xposed.handlers

import android.content.ContentResolver
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule

/**
 * Feature #1: Blocks com.vivo.smartshot from resetting Settings.System.show_touches to 0.
 * Fixes both SmartShotApp.onCreate() -> h2.n() unconditional reset and
 * FullScreenRecorderService.onDestroy() unconditional reset.
 */
class SmartShotShowTouchesHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES,
    )

    fun install() {
        val hooker = XposedInterface.Hooker { chain ->
            val name = chain.getArg(1) as? String
            val value = chain.getArg(2) as? Int
            if (name == "show_touches" && value == 0 && isEnabled()) {
                module.log(Log.INFO, TAG, "Blocked com.vivo.smartshot from setting show_touches=0")
                return@Hooker true
            }
            chain.proceed()
        }

        runCatching {
            val putInt = Settings.System::class.java.getDeclaredMethod(
                "putInt",
                ContentResolver::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
            )
            module.hook(putInt)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker)
            module.log(Log.INFO, TAG, "Hooked Settings.System.putInt in com.vivo.smartshot")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to hook Settings.System.putInt", err)
        }

        runCatching {
            val putIntForUser = Settings.System::class.java.getDeclaredMethod(
                "putIntForUser",
                ContentResolver::class.java,
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            module.hook(putIntForUser)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(hooker)
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    companion object {
        private const val TAG = "OriginHooks/SmartShot"
    }
}
