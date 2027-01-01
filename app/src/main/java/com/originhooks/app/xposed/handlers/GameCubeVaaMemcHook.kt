package com.originhooks.app.xposed.handlers

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher

/**
 * GameCube VAA, MEMC+VSR Coexistence, and Overheat Override Hook (`com.vivo.gamecube`, OS 5 / 6 / 7).
 *
 * 1. **VAA (Hardware Anti-Aliasing)** — paired with `SystemGameUnlockHook`'s `VAAController` hook:
 *    - Unlocks `GameSuperResolutionUtils.isSupportVaa(Context, String)` (`vaa_whitelist_apps`).
 *    - Supplies `"1"` fallback in `FrameInterpolationHelper.getGameAntiAliasingFromSp(Context, String)`
 *      so non-SDK games do not trigger the `vaa_anti_flicker_open_fail` toast.
 *    - Bypasses `AlgorithmHelper.isFuncControlled(Context, String, "vaa_controlled")` so `handleVaa`
 *      always writes `Settings.Global.vaa_value_from_gamecube`.
 * 2. **MEMC + VSR Coexistence**:
 *    - Bypasses `FrameInterpolationHelper.isResolutionFrameConflict(Context, String)`
 *      (`game_memc_vsr_mutex_apps`) so Frame Interpolation and Super Resolution do not auto-disable
 *      each other or pop conflict dialogs.
 * 3. **Overheat Auto-Shutdown Override (opt-in, default OFF)**:
 *    - Prevents `FrameInterpolationController.isOverheat(double)` and
 *      `SuperResolutionController.isNeedCheckTemperature()` from automatically closing FI/SR on heat.
 */
class GameCubeVaaMemcHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var vaaEnabled: Boolean = true
    @Volatile private var coexistEnabled: Boolean = true
    @Volatile private var noThermalCapEnabled: Boolean = false

    private val isVaaActive: Boolean
        get() = !cleanedUp && masterEnabled && vaaEnabled

    private val isCoexistActive: Boolean
        get() = !cleanedUp && masterEnabled && coexistEnabled

    private val isNoThermalCapActive: Boolean
        get() = !cleanedUp && masterEnabled && noThermalCapEnabled

    fun install(classLoader: ClassLoader, dexKit: DexKitBridge?) {
        cleanedUp = false
        reloadConfig()
        val hookedVaa = hookVaaGates(classLoader, dexKit)
        val hookedMutex = hookMemcVsrMutex(classLoader, dexKit)
        val hookedThermal = hookGameCubeThermalCutoff(classLoader, dexKit)
        module.log(
            Log.INFO,
            TAG,
            "Installed (vaa=$isVaaActive coexist=$isCoexistActive noThermal=$isNoThermalCapActive " +
                "hooks: vaa=$hookedVaa mutex=$hookedMutex thermal=$hookedThermal)",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        vaaEnabled = false
        coexistEnabled = false
        noThermalCapEnabled = false
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_VAA &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP
        ) {
            return
        }
        reloadConfig()
        module.log(
            Log.INFO,
            TAG,
            "Prefs updated (vaa=$isVaaActive coexist=$isCoexistActive noThermal=$isNoThermalCapActive)",
        )
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        vaaEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_VAA, true) ?: true
        }.getOrDefault(true)
        coexistEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST, true) ?: true
        }.getOrDefault(true)
        noThermalCapEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP, false) == true
        }.getOrDefault(false)
    }

    private fun hookVaaGates(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        if (dexKit == null) return 0
        val hooked = HashSet<String>()

        // 1. GameSuperResolutionUtils.isSupportVaa(Context, String) -> boolean ("vaa_whitelist_apps")
        runCatching {
            val matches = dexKit.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(java.lang.Boolean.TYPE)
                        .paramTypes(Context::class.java, String::class.java)
                        .usingStrings("vaa_whitelist_apps"),
                ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hooked.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isVaaActive) {
                                val pkg = chain.getArg(1) as? String
                                if (!pkg.isNullOrEmpty()) return@intercept true
                            }
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked VAA whitelist gate $key")
                }
            }
        }

        // 2. FrameInterpolationHelper.getGameAntiAliasingFromSp(Context, String) -> String
        runCatching {
            val matches = dexKit.findMethod(
                FindMethod.create()
                    .searchPackages("com.vivo.gameassistant.frameinterpolation")
                    .matcher(
                        MethodMatcher.create()
                            .returnType(String::class.java)
                            .paramTypes(Context::class.java, String::class.java)
                            .usingStrings("getGameAntiAliasingFromSp", "key_anti_aliasing"),
                    ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hooked.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val orig = chain.proceed() as? String
                            if (isVaaActive && orig.isNullOrEmpty()) {
                                val pkg = chain.getArg(1) as? String
                                if (!pkg.isNullOrEmpty()) return@intercept "1"
                            }
                            orig
                        }
                    module.log(Log.INFO, TAG, "Hooked VAA GameSDK fallback $key")
                }
            }
        }

        // 3. AlgorithmHelper.f/g(Context, String, String) -> boolean ("vaa_controlled")
        //    Both the direct whitelist check (`g`, contains "vaa_controlled") and its wrapper (`f`,
        //    called by `handleVaa`) share the `(Context, String, String) -> boolean` signature on the
        //    same `AlgorithmHelper` class; hook every matching method so neither blocks VAA.
        runCatching {
            val matches = dexKit.findMethod(
                FindMethod.create()
                    .searchPackages("com.vivo.common.algorithem")
                    .matcher(
                        MethodMatcher.create()
                            .returnType(java.lang.Boolean.TYPE)
                            .paramTypes(Context::class.java, String::class.java, String::class.java)
                            .usingStrings("vaa_controlled", "is not controlled"),
                    ),
            )
            val helperClasses = HashSet<Class<*>>()
            for (md in matches) {
                runCatching { helperClasses.add(md.getClassInstance(classLoader)) }
            }
            for (helperCls in helperClasses) {
                for (m in helperCls.declaredMethods) {
                    val p = m.parameterTypes
                    if (m.returnType != java.lang.Boolean.TYPE || p.size != 3) continue
                    if (p[0] != Context::class.java || p[1] != String::class.java || p[2] != String::class.java) {
                        continue
                    }
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hooked.add(key)) continue
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isVaaActive && chain.getArg(2) == "vaa_controlled") {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked VAA controlled-state gate $key")
                }
            }
        }

        return hooked.size
    }

    private fun hookMemcVsrMutex(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        if (dexKit == null) return 0
        val hooked = HashSet<String>()

        runCatching {
            val matches = dexKit.findMethod(
                FindMethod.create()
                    .searchPackages("com.vivo.gameassistant.frameinterpolation")
                    .matcher(
                        MethodMatcher.create()
                            .returnType(java.lang.Boolean.TYPE)
                            .paramTypes(Context::class.java, String::class.java)
                            .usingStrings("game_memc_vsr_mutex_apps"),
                    ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hooked.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isCoexistActive) return@intercept false
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked MEMC+VSR mutex gate $key")
                }
            }
        }

        return hooked.size
    }

    private fun hookGameCubeThermalCutoff(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        if (dexKit == null) return 0
        val hooked = HashSet<String>()

        // 1. FrameInterpolationController.isOverheat(double) -> boolean
        runCatching {
            val matches = dexKit.findMethod(
                FindMethod.create()
                    .searchPackages("com.vivo.gameassistant.frameinterpolation")
                    .matcher(
                        MethodMatcher.create()
                            .returnType(java.lang.Boolean.TYPE)
                            .paramTypes(java.lang.Double.TYPE)
                            .usingStrings("isOverheat: no need to check temperature!"),
                    ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hooked.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isNoThermalCapActive) return@intercept false
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked FI overheat cutoff $key")
                }
            }
        }

        // 2. SuperResolutionController.isNeedCheckTemperature() -> boolean
        runCatching {
            val matches = dexKit.findMethod(
                FindMethod.create()
                    .searchPackages("com.vivo.gameassistant.superresolution")
                    .matcher(
                        MethodMatcher.create()
                            .returnType(java.lang.Boolean.TYPE)
                            .paramCount(0)
                            .usingStrings("PD2304", "com.tencent.tmgp.sgame"),
                    ),
            )
            for (md in matches) {
                runCatching {
                    val m = md.getMethodInstance(classLoader)
                    val key = "${m.declaringClass.name}#${m.name}"
                    if (!hooked.add(key)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isNoThermalCapActive) return@intercept false
                            chain.proceed()
                        }
                    module.log(Log.INFO, TAG, "Hooked SR overheat check $key")
                }
            }
        }

        return hooked.size
    }

    companion object {
        private const val TAG = "OriginHooks/VaaMemc"
    }
}
