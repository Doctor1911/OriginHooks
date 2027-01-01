package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.json.JSONObject
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Method

/**
 * GameWatch MEMC / SR / Native FPS Thermal Downgrade Prevention Hook (`com.vivo.gamewatch`, OS 5 / 6 / 7).
 *
 * Opt-in (default OFF) protection that prevents Vivo's `GameWatch` daemon from stepping down
 * native game FPS, MEMC interpolated FPS, shutting off SR / MFRC, or leaking thermal warnings
 * (`mFpsLimitWarn` / `mTempLevel` / VAPT shared memory / GameSDK JSON) into games (e.g. Wild Rift
 * TGPA) under non-critical thermal thresholds (`< 52°C` board/shell, level `< 3`):
 * 1. `InterpolatedFpsAdjuster` (Q1 / Q2 / SoC MEMC): `(double, boolean) -> boolean` thermal FPS step-down.
 * 2. `SrAndMemcManagerQ3` (Q3 display chip): `updateFpsByTemperature` and `updateSrTypeByTemperature`.
 * 3. `MTKMFRCAdjusterByGameCube` (MediaTek MFRC): 47°C thermal shutoff callback.
 * 4. `ThermalFpsAdjuster`: blocks `applyLocked` (`Thermal:<pkg>/<temp>`), zeroes `getFpsLimitWarn(pid)`
 *    and `getCurrentLimitFps()`, and clamps its temperature source to `35.0°C` so `ResourceController`
 *    and `ThermalMonitor` never receive a 90 FPS thermal cap or warning.
 * 5. `ThermalMonitor`: clamps board temp polled for VAPT `MemoryShareHelper.writeThermalDataSimple`
 *    and `RunningGameBean.notifyThermalInfo` JSON (`{"100": ...}`) while leaving GameCube's sidebar
 *    `InfoProvideExecutor` / `GameSpaceExecutor` displaying real temperatures.
 * 6. `TemperatureManager`: clamps shell temps (`tshell_game` / `tzCommonTemp`) and thermal level (`< 3`)
 *    for `ResourceController` / `MonsterPlusSched` / `SysPollingManager`.
 * 7. `MtManager` & `MtCallbackProxyManager`: clamps synchronous and async GameSDK thermal queries/pushes
 *    (`type=1/4` pull, `type=2/4/8` callback) below critical safety threshold (`52°C` / level `3`).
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
                hookedCount += hookMtkMfrcThermal(bridge, classLoader, hookedKeys)

                // 5. ThermalFpsAdjuster: applyLocked + getFpsLimitWarn + getCurrentLimitFps + tempSource
                hookedCount += hookThermalFpsAdjuster(bridge, classLoader, hookedKeys)

                // 6. ThermalMonitor: board temp polled for VAPT shared memory & notifyThermalInfo JSON
                hookedCount += hookThermalMonitor(bridge, classLoader, hookedKeys)

                // 7. TemperatureManager: shell temps (tshell_game / tzCommonTemp) & thermal level
                hookedCount += hookTemperatureManager(bridge, classLoader, hookedKeys)

                // 8. MtManager & MtCallbackProxyManager: GameSDK pull & push thermal reports
                hookedCount += hookMtGameSdkThermal(bridge, classLoader, hookedKeys)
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

    private fun hookMtkMfrcThermal(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        hookedKeys: MutableSet<String>,
    ): Int {
        var count = 0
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
                    count++
                    module.log(Log.INFO, TAG, "Hooked MTKMFRC thermal callback $key")
                }
            }
        }
        return count
    }

    private fun hookThermalFpsAdjuster(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        hookedKeys: MutableSet<String>,
    ): Int {
        var count = 0
        var adjusterClass: Class<*>? = null

        // 5a. applyLocked(Requester) -> void
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(Void.TYPE)
                        .paramCount(1)
                        .usingStrings("ThermalFpsAdjuster", "Thermal:%s/%f"),
                ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    adjusterClass = m.declaringClass
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hookedKeys.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isActive) return@intercept null
                            chain.proceed()
                        }
                    count++
                    module.log(Log.INFO, TAG, "Hooked ThermalFpsAdjuster.apply $key")
                }
            }
        }

        // 5b. getFpsLimitWarn(int pid) -> int (returns 0/1/2 to ThermalMonitor -> GameSDK JSON "4")
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(Integer.TYPE)
                        .paramTypes(Integer.TYPE)
                        .usingStrings("ThermalFpsAdjuster", "requester.appFps = "),
                ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    if (adjusterClass == null) adjusterClass = m.declaringClass
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hookedKeys.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isActive) return@intercept 0
                            chain.proceed()
                        }
                    count++
                    module.log(Log.INFO, TAG, "Hooked ThermalFpsAdjuster.warn $key")
                }
            }
        }

        // 5c. getCurrentLimitFps() -> int (unique 0-arg int method on ThermalFpsAdjuster; read by ResourceController)
        adjusterClass?.let { cls ->
            runCatching {
                val candidates = cls.declaredMethods.filter { m ->
                    m.parameterCount == 0 && m.returnType == Integer.TYPE
                }
                if (candidates.size == 1) {
                    val m = candidates[0]
                    val key = "${cls.name}#${m.name}"
                    if (hookedKeys.add(key)) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (isActive) return@intercept 0
                                chain.proceed()
                            }
                        count++
                        module.log(Log.INFO, TAG, "Hooked ThermalFpsAdjuster.limitFps $key")
                    }
                }
            }
        }

        // 5d. ThermalFpsAdjuster temperature config holder: unique `(int) -> double` reader
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .usingStrings("ThermalFpsAdjuster", "Device boardTemp "),
                ),
            )
            val holderClass = matches.firstOrNull()?.getMethodInstance(classLoader)?.declaringClass
            if (holderClass != null) {
                val candidates = holderClass.declaredMethods.filter { m ->
                    m.parameterCount == 1 &&
                        m.parameterTypes[0] == Integer.TYPE &&
                        m.returnType == java.lang.Double.TYPE
                }
                if (candidates.size == 1) {
                    count += hookDoubleTempClamp(candidates[0], hookedKeys, "ThermalFpsAdjuster.temp")
                }
            }
        }
        return count
    }

    private fun hookThermalMonitor(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        hookedKeys: MutableSet<String>,
    ): Int {
        var count = 0
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .usingStrings("ThermalMonitor", "updateTemp temp "),
                ),
            )
            val monitorClass = matches.firstOrNull()?.getMethodInstance(classLoader)?.declaringClass
            if (monitorClass != null) {
                val candidates = monitorClass.declaredMethods.filter { m ->
                    m.parameterCount == 0 && m.returnType == java.lang.Double.TYPE
                }
                if (candidates.size == 1) {
                    count += hookDoubleTempClamp(candidates[0], hookedKeys, "ThermalMonitor.temp")
                }
            }
        }
        return count
    }

    private fun hookTemperatureManager(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        hookedKeys: MutableSet<String>,
    ): Int {
        var count = 0
        var tempMgrClass: Class<*>? = null

        // Game shell temp (`tshell_game` / `tz_game_shell`): never used by GameCube sidebar UI
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(java.lang.Double.TYPE)
                        .paramCount(0)
                        .usingStrings("TemperatureManager", "/sys/class/tshell/tshell_game"),
                ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    tempMgrClass = m.declaringClass
                    count += hookDoubleTempClamp(m, hookedKeys, "TemperatureManager.gameShell")
                }
            }
        }

        // Common shell temp (`tz_shell`, OS 6 / 7)
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(java.lang.Double.TYPE)
                        .paramCount(0)
                        .usingStrings("TemperatureManager", "read tzCommonTemp null"),
                ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    if (tempMgrClass == null) tempMgrClass = m.declaringClass
                    count += hookDoubleTempClamp(m, hookedKeys, "TemperatureManager.commonShell")
                }
            }
        }

        // Thermal level `0..4` (`<37->0, <43->1, <49->2, <58->3`): unique 0-arg int method
        tempMgrClass?.let { cls ->
            runCatching {
                val candidates = cls.declaredMethods.filter { m ->
                    m.parameterCount == 0 && m.returnType == Integer.TYPE
                }
                if (candidates.size == 1) {
                    val m = candidates[0]
                    val key = "${cls.name}#${m.name}"
                    if (hookedKeys.add(key)) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val orig = (chain.proceed() as? Number)?.toInt() ?: 0
                                if (isActive && orig in 1 until THERMAL_LEVEL_CRITICAL_MIN) {
                                    return@intercept 0
                                }
                                orig
                            }
                        count++
                        module.log(Log.INFO, TAG, "Hooked TemperatureManager.level $key")
                    }
                }
            }
        }
        return count
    }

    private fun hookMtGameSdkThermal(
        bridge: DexKitBridge,
        classLoader: ClassLoader,
        hookedKeys: MutableSet<String>,
    ): Int {
        var count = 0

        // 8a. Synchronous GameSDK pull (`MtManager` `(int, int, int, String) -> Object`)
        runCatching {
            val matches = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .usingStrings("MtManager", "MtManager turboAction from:"),
                ),
            )
            val mtClass = matches.firstOrNull()?.getMethodInstance(classLoader)?.declaringClass
            if (mtClass != null) {
                val candidates = mtClass.declaredMethods.filter { m ->
                    val p = m.parameterTypes
                    m.returnType == Any::class.java &&
                        p.size == 4 &&
                        p[0] == Integer.TYPE &&
                        p[1] == Integer.TYPE &&
                        p[2] == Integer.TYPE &&
                        p[3] == String::class.java
                }
                if (candidates.size == 1) {
                    val m = candidates[0]
                    val key = "${mtClass.name}#${m.name}"
                    if (hookedKeys.add(key)) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val queryType = (chain.getArg(0) as? Number)?.toInt() ?: -1
                                val orig = chain.proceed()
                                if (!isActive || orig !is String) return@intercept orig
                                clampMtQueryResult(queryType, orig)
                            }
                        count++
                        module.log(Log.INFO, TAG, "Hooked MtManager.queryThermal $key")
                    }
                }
            }
        }

        // 8b. Async GameSDK push (`MtCallbackProxyManager` `(int, int, Bundle) -> void`)
        runCatching {
            val proxyClass = runCatching {
                Class.forName(CLS_MT_CALLBACK_PROXY, false, classLoader)
            }.getOrNull() ?: bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .usingStrings("MtCallbackProxyManager", "Proxy is already added"),
                ),
            ).firstOrNull()?.getMethodInstance(classLoader)?.declaringClass

            if (proxyClass != null) {
                val candidates = proxyClass.declaredMethods.filter { m ->
                    val p = m.parameterTypes
                    m.returnType == Void.TYPE &&
                        p.size == 3 &&
                        p[0] == Integer.TYPE &&
                        p[1] == Integer.TYPE &&
                        p[2] == Bundle::class.java
                }
                if (candidates.size == 1) {
                    val m = candidates[0]
                    val key = "${proxyClass.name}#${m.name}"
                    if (hookedKeys.add(key)) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (isActive) {
                                    val cbType = (chain.getArg(1) as? Number)?.toInt() ?: 0
                                    val bundle = chain.getArg(2) as? Bundle
                                    val sanitized = sanitizeMtCallbackBundle(cbType, bundle)
                                    if (sanitized != null) {
                                        return@intercept chain.proceed(
                                            arrayOf(chain.getArg(0), chain.getArg(1), sanitized),
                                        )
                                    }
                                }
                                chain.proceed()
                            }
                        count++
                        module.log(Log.INFO, TAG, "Hooked MtCallbackProxyManager.notify $key")
                    }
                }
            }
        }
        return count
    }

    private fun hookDoubleTempClamp(
        method: Method,
        hookedKeys: MutableSet<String>,
        label: String,
    ): Int {
        val key = "${method.declaringClass.name}#${method.name}"
        if (!hookedKeys.add(key)) return 0
        method.isAccessible = true
        module.hook(method)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val orig = (chain.proceed() as? Number)?.toDouble() ?: return@intercept 0.0
                if (isActive && orig > COOL_CLAMP_TEMP_C && orig < SAFETY_PASSTHROUGH_TEMP_C) {
                    return@intercept COOL_CLAMP_TEMP_C
                }
                orig
            }
        module.log(Log.INFO, TAG, "Hooked $label $key")
        return 1
    }

    private fun clampMtQueryResult(queryType: Int, orig: String): String {
        val parsed = orig.trim().toIntOrNull() ?: return orig
        return when (queryType) {
            MT_QUERY_BOARD_TEMP -> {
                if (parsed in (COOL_CLAMP_TEMP_INT + 1) until SAFETY_PASSTHROUGH_TEMP_INT) {
                    COOL_CLAMP_TEMP_INT.toString()
                } else {
                    orig
                }
            }
            MT_QUERY_THERMAL_LEVEL -> {
                if (parsed in 1 until THERMAL_LEVEL_CRITICAL_MIN) "0" else orig
            }
            else -> orig
        }
    }

    private fun sanitizeMtCallbackBundle(cbType: Int, bundle: Bundle?): Bundle? {
        if (bundle == null) return null
        if (cbType != MT_CALLBACK_TEMP_BATTERY &&
            cbType != MT_CALLBACK_THERMAL_LEVEL &&
            cbType != MT_CALLBACK_VAPT_JSON
        ) {
            return null
        }
        val raw = bundle.getString(BUNDLE_KEY_VALUE) ?: return null
        return runCatching {
            val json = JSONObject(raw)
            var modified = false
            when (cbType) {
                MT_CALLBACK_TEMP_BATTERY -> {
                    val temp = json.optInt("1", -1)
                    if (temp in (COOL_CLAMP_TEMP_INT + 1) until SAFETY_PASSTHROUGH_TEMP_INT) {
                        json.put("1", COOL_CLAMP_TEMP_INT)
                        modified = true
                    }
                }
                MT_CALLBACK_THERMAL_LEVEL -> {
                    val level = json.optInt("4", -1)
                    if (level in 1 until THERMAL_LEVEL_CRITICAL_MIN) {
                        json.put("4", 0)
                        modified = true
                    }
                }
                MT_CALLBACK_VAPT_JSON -> {
                    val thermalObj = json.optJSONObject("100")
                    if (thermalObj != null) {
                        val temp = thermalObj.optString("2", "").toDoubleOrNull() ?: 0.0
                        val level = thermalObj.optString("3", "0").toIntOrNull() ?: 0
                        val warn = thermalObj.optString("4", "0").toIntOrNull() ?: 0
                        if (temp < SAFETY_PASSTHROUGH_TEMP_C &&
                            level < THERMAL_LEVEL_CRITICAL_MIN &&
                            (temp > COOL_CLAMP_TEMP_C || level > 0 || warn > 0)
                        ) {
                            if (temp > COOL_CLAMP_TEMP_C) thermalObj.put("2", COOL_CLAMP_TEMP_STR)
                            if (level > 0) thermalObj.put("3", "0")
                            if (warn > 0) thermalObj.put("4", "0")
                            modified = true
                        }
                    }
                }
            }
            if (!modified) return@runCatching null
            Bundle(bundle).apply { putString(BUNDLE_KEY_VALUE, json.toString()) }
        }.getOrNull()
    }

    companion object {
        private const val TAG = "OriginHooks/GameWatchMemc"
        private const val CLS_MT_CALLBACK_PROXY =
            "com.vivo.gamewatch.gamesdk.mtservice.MtCallbackProxyManager"
        private const val BUNDLE_KEY_VALUE = "value"
        private const val COOL_CLAMP_TEMP_C = 35.0
        private const val COOL_CLAMP_TEMP_STR = "35.0"
        private const val COOL_CLAMP_TEMP_INT = 35
        private const val SAFETY_PASSTHROUGH_TEMP_C = 52.0
        private const val SAFETY_PASSTHROUGH_TEMP_INT = 52
        private const val THERMAL_LEVEL_CRITICAL_MIN = 3
        private const val MT_QUERY_BOARD_TEMP = 1
        private const val MT_QUERY_THERMAL_LEVEL = 4
        private const val MT_CALLBACK_TEMP_BATTERY = 2
        private const val MT_CALLBACK_THERMAL_LEVEL = 4
        private const val MT_CALLBACK_VAPT_JSON = 8
    }
}
