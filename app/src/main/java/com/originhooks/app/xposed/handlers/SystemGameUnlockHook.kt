package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * `system_server` Companion for GameCube Unlock (`vivo-services.jar`, OriginOS 5 / 6 / 7).
 *
 * All target classes are unobfuscated across OriginOS 5, 6, and 7 (no DexKit required):
 * 1. **Real Hardware VAA (`VAAController`)**: unlocks `isVAAGlesWhitelistApp(String)` and
 *    `isVAAVulkanWhitelistApp(String)` for any non-empty game package when the device hardware
 *    actually reports `SUPPORT_VAA_GLES` / `SUPPORT_VAA_VULKAN`, so `dispatchVAAEnabled()` fires
 *    for non-whitelisted games.
 * 2. **System MEMC / VSR Thermal Clamp (opt-in, default OFF)**: clamps temperatures passed to
 *    `MEMCController.onTemperatureChanged(String, double)` and
 *    `VSRController.onTemperatureChanged(String, double)` to `35.0°C`, keeping high FPS/SR tiers
 *    active and clearing `mOverheatForICMEMC` cleanly.
 * 3. **TouchScreen High-Rate Series Unlock (`TouchScreenService`)**: on `Y`/`T`/`V`-series devices
 *    where stock zeroes out `touchScreenSupportHighRateMode()` despite HAL support, returns the
 *    real VTS HAL `vts-high-rate-support` value without spoofing unsupported hardware.
 */
class SystemGameUnlockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var vaaEnabled: Boolean = true
    @Volatile private var noThermalCapEnabled: Boolean = false
    @Volatile private var maxTouchRateEnabled: Boolean = true

    @Volatile private var halGetDevicesInfoMethod: Method? = null
    @Volatile private var touchSupportField: Field? = null

    private val isVaaActive: Boolean
        get() = !cleanedUp && masterEnabled && vaaEnabled

    private val isNoThermalCapActive: Boolean
        get() = !cleanedUp && masterEnabled && noThermalCapEnabled

    private val isMaxTouchRateActive: Boolean
        get() = !cleanedUp && masterEnabled && maxTouchRateEnabled

    fun install(classLoader: ClassLoader) {
        cleanedUp = false
        reloadConfig()
        val hookedVaa = hookVaaController(classLoader)
        val hookedThermal = hookSystemThermalControllers(classLoader)
        val hookedTouch = hookTouchScreenSeriesGate(classLoader)
        module.log(
            Log.INFO,
            TAG,
            "Installed (vaa=$hookedVaa thermal=$hookedThermal touch=$hookedTouch)",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        vaaEnabled = false
        noThermalCapEnabled = false
        maxTouchRateEnabled = false
        halGetDevicesInfoMethod = null
        touchSupportField = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_VAA &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE
        ) {
            return
        }
        reloadConfig()
        module.log(
            Log.INFO,
            TAG,
            "Prefs updated (vaa=$isVaaActive noThermal=$isNoThermalCapActive touch=$isMaxTouchRateActive)",
        )
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        vaaEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_VAA, true) ?: true
        }.getOrDefault(true)
        noThermalCapEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP, false) == true
        }.getOrDefault(false)
        maxTouchRateEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE, true) ?: true
        }.getOrDefault(true)
    }

    private fun hookVaaController(classLoader: ClassLoader): Int {
        var count = 0
        runCatching {
            val cls = Class.forName("com.vivo.services.game.vaa.VAAController", false, classLoader)
            val supportGlesField = runCatching {
                cls.getDeclaredField("SUPPORT_VAA_GLES").apply { isAccessible = true }
            }.getOrNull()
            val supportVulkanField = runCatching {
                cls.getDeclaredField("SUPPORT_VAA_VULKAN").apply { isAccessible = true }
            }.getOrNull()

            val pairs = listOf(
                "isVAAGlesWhitelistApp" to supportGlesField,
                "isVAAVulkanWhitelistApp" to supportVulkanField,
            )
            for ((methodName, supportField) in pairs) {
                runCatching {
                    val m = cls.getDeclaredMethod(methodName, String::class.java).apply {
                        isAccessible = true
                    }
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isVaaActive) {
                                val pkg = chain.getArg(0) as? String
                                val hwSupported = runCatching {
                                    supportField?.getBoolean(null) ?: true
                                }.getOrDefault(false)
                                if (hwSupported && !pkg.isNullOrEmpty()) {
                                    return@intercept true
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "VAAController hook skipped: ${err.message}")
        }
        return count
    }

    private fun hookSystemThermalControllers(classLoader: ClassLoader): Int {
        var count = 0
        val targets = listOf(
            "com.vivo.services.game.memc.MEMCController",
            "com.vivo.services.game.sr.VSRController",
        )
        for (clsName in targets) {
            runCatching {
                val cls = Class.forName(clsName, false, classLoader)
                val m = cls.getDeclaredMethod(
                    "onTemperatureChanged",
                    String::class.java,
                    java.lang.Double.TYPE,
                ).apply { isAccessible = true }
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isNoThermalCapActive) {
                            val temp = (chain.getArg(1) as? Number)?.toDouble() ?: 0.0
                            if (temp > COOL_CLAMP_TEMP_C) {
                                return@intercept chain.proceed(arrayOf(chain.getArg(0), COOL_CLAMP_TEMP_C))
                            }
                        }
                        chain.proceed()
                    }
                count++
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "$clsName thermal hook skipped: ${err.message}")
            }
        }
        return count
    }

    private fun hookTouchScreenSeriesGate(classLoader: ClassLoader): Int {
        return runCatching {
            val svcCls = Class.forName(
                "com.vivo.services.touchscreen.TouchScreenService",
                false,
                classLoader,
            )
            val halCls = Class.forName(
                "com.vivo.services.touchscreen.TouchScreenHalInterface",
                false,
                classLoader,
            )
            halGetDevicesInfoMethod = halCls.getDeclaredMethod(
                "touchScreenGetDevicesInfo",
                Integer.TYPE,
                String::class.java,
            ).apply { isAccessible = true }
            touchSupportField = runCatching {
                svcCls.getDeclaredField("isSupportMutiRate").apply { isAccessible = true }
            }.getOrNull()

            val m = svcCls.getDeclaredMethod("touchScreenSupportHighRateMode").apply {
                isAccessible = true
            }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val orig = (chain.proceed() as? Number)?.toInt() ?: 0
                    if (orig > 0 || !isMaxTouchRateActive) return@intercept orig
                    val rawHal = runCatching {
                        val s = halGetDevicesInfoMethod?.invoke(null, 0, "vts-high-rate-support") as? String
                        s?.trim()?.toIntOrNull() ?: 0
                    }.getOrDefault(0)
                    if (rawHal > 0) {
                        runCatching {
                            val self = chain.thisObject
                            if (self != null) touchSupportField?.setInt(self, rawHal)
                        }
                        return@intercept rawHal
                    }
                    orig
                }
            1
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "TouchScreenService hook skipped: ${err.message}")
        }.getOrDefault(0)
    }

    companion object {
        private const val TAG = "OriginHooks/SystemGameUnlock"
        private const val COOL_CLAMP_TEMP_C = 35.0
    }
}
