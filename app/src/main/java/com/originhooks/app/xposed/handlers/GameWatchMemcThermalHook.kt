package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher

/**
 * GameWatch MEMC / SR Thermal Downgrade Prevention Hook (`com.vivo.gamewatch`, OS 5 / 6 / 7).
 *
 * Opt-in (default OFF) protection that prevents Vivo's `GameWatch` daemon from stepping down
 * MEMC interpolated FPS or shutting off SR / MFRC under thermal thresholds:
 * 1. `InterpolatedFpsAdjuster` (Q1 / Q2 / SoC MEMC): `(double, boolean) -> boolean` thermal FPS step-down.
 * 2. `SrAndMemcManagerQ3` (Q3 display chip): `updateFpsByTemperature` and `updateSrTypeByTemperature`.
 * 3. `MTKMFRCAdjusterByGameCube` (MediaTek MFRC): 47°C thermal shutoff callback.
 *
 * Uses DexKit with verified 1-to-1 log string anchors so obfuscated names across OS 5 / 6 / 7
 * resolve automatically without hardcoded ProGuard identifiers.
 */
class GameWatchMemcThermalHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var noThermalCapEnabled: Boolean = false

    private val isActive: Boolean
        get() = !cleanedUp && masterEnabled && noThermalCapEnabled

    fun install(classLoader: ClassLoader, appInfo: ApplicationInfo?) {
        cleanedUp = false
        reloadConfig()
        val apkPath = appInfo?.sourceDir
        if (apkPath.isNullOrEmpty()) {
            module.log(Log.WARN, TAG, "Missing GameWatch sourceDir; skipping DexKit scan")
            return
        }
        var hookedCount = 0
        val hookedKeys = HashSet<String>()

        runCatching {
            System.loadLibrary("dexkit")
            DexKitBridge.create(apkPath).use { bridge ->
                // 1. InterpolatedFpsAdjuster thermal FPS downgrade `(double, boolean) -> boolean`
                hookedCount += hookBooleanSkip(
                    bridge,
                    classLoader,
                    hookedKeys,
                    label = "InterpolatedFpsAdjuster",
                    strings = arrayOf("InterpolatedFpsAdjuster", "onTemperatureChanged temperature= "),
                )

                // 2. SrAndMemcManagerQ3 thermal FPS downgrade `(double, boolean) -> boolean`
                hookedCount += hookBooleanSkip(
                    bridge,
                    classLoader,
                    hookedKeys,
                    label = "SrAndMemcManagerQ3.fps",
                    strings = arrayOf("SrAndMemcManagerQ3", "updateFpsByTemperature: "),
                )

                // 3. SrAndMemcManagerQ3 thermal SR tier downgrade `(double, boolean) -> boolean`
                hookedCount += hookBooleanSkip(
                    bridge,
                    classLoader,
                    hookedKeys,
                    label = "SrAndMemcManagerQ3.sr",
                    strings = arrayOf("SrAndMemcManagerQ3", "updateSrTypeByTemperature: "),
                )

                // 4. MTKMFRCAdjusterByGameCube thermal shutoff callback `(TempEvent) -> void`
                runCatching {
                    val matches = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .returnType(Void.TYPE)
                                .paramCount(1)
                                .usingStrings(
                                    "MTKMFRCAdjusterByGameCube",
                                    "overheat turn off func, temperature = ",
                                ),
                        ),
                    )
                    for (md in matches) {
                        runCatching {
                            val m = md.getMethodInstance(classLoader)
                            val key = "${m.declaringClass.name}#${m.name}"
                            if (!hookedKeys.add(key)) return@runCatching
                            m.isAccessible = true
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    if (isActive) return@intercept null
                                    chain.proceed()
                                }
                            hookedCount++
                            module.log(Log.INFO, TAG, "Hooked MTKMFRC thermal callback $key")
                        }
                    }
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "GameWatch DexKit scan failed: ${err.message}")
        }

        module.log(Log.INFO, TAG, "Installed (active=$isActive hooks=$hookedCount)")
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        noThermalCapEnabled = false
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP
        ) {
            return
        }
        reloadConfig()
        module.log(Log.INFO, TAG, "Prefs updated (active=$isActive)")
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        noThermalCapEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP, false) == true
        }.getOrDefault(false)
    }

    private fun hookBooleanSkip(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        hookedKeys: MutableSet<String>,
        label: String,
        strings: Array<String>,
    ): Int {
        var count = 0
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(java.lang.Boolean.TYPE)
                        .paramTypes(java.lang.Double.TYPE, java.lang.Boolean.TYPE)
                        .usingStrings(*strings),
                ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hookedKeys.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isActive) return@intercept false
                            chain.proceed()
                        }
                    count++
                    module.log(Log.INFO, TAG, "Hooked $label $key")
                }
            }
        }
        return count
    }

    companion object {
        private const val TAG = "OriginHooks/GameWatchMemc"
    }
}
