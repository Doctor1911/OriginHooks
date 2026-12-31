package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * GameCube MONSTER+ Mode (No Cooler) & KPL Turbo Badge Hook (`com.vivo.gamecube`, OS 5 / 6 / 7).
 *
 * 1. Unlocks MONSTER+ mode in `ModeShiftBar` without requiring a Bluetooth cooling back-clip:
 *    - Hooks `com.vivo.common.a` `ro.vivo.support_monster_plus` (uncached + cached getter) and
 *      `ro.vivo.support_monster_plus_combine` (also enabled when MEMC+VSR coexist is on).
 *    - Hooks `BackClipState` (`i9.a` OS5 / `...modeshift.a` OS6 & OS7) `() -> boolean` and
 *      `() -> ModeType` getters while preserving `(boolean) -> void` exit cleanup so exiting a
 *      game cleanly resets `Settings.System.game_plus_mode_key` back to `0`.
 *    - When the user explicitly disables MONSTER+ mid-game (without a real BT cooler connected),
 *      cleanly calls `ModeShiftHelper.setPlusModeSettings(false)`.
 * 2. Optional KPL official match certification badge on GameCube's Turbo startup banner (`TurboView`),
 *    supporting both OS 5's `"perist.vivo.gamecube.kpl.support"` typo and OS 6/7's
 *    `"persist.vivo.gamecube.kpl.support"`.
 */
class GameCubeMonsterPlusHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var monsterPlusEnabled: Boolean = true
    @Volatile private var memcVsrCoexistEnabled: Boolean = true
    @Volatile private var kplBadgeEnabled: Boolean = false

    @Volatile private var backClipSingletonMethod: Method? = null
    @Volatile private var backClipStateField: Field? = null
    @Volatile private var modeShiftHelperSingletonMethod: Method? = null
    @Volatile private var isPlusModeMethod: Method? = null
    @Volatile private var setPlusModeSettingsMethod: Method? = null

    private val isMonsterPlusActive: Boolean
        get() = !cleanedUp && masterEnabled && monsterPlusEnabled

    private val isCombineActive: Boolean
        get() = !cleanedUp && masterEnabled && (monsterPlusEnabled || memcVsrCoexistEnabled)

    private val isKplBadgeActive: Boolean
        get() = !cleanedUp && masterEnabled && kplBadgeEnabled

    fun install(classLoader: ClassLoader, dexKit: DexKitBridge?) {
        cleanedUp = false
        reloadConfig()
        val hookedProps = hookCommonMonsterProps(classLoader, dexKit)
        val hookedClip = hookBackClipState(classLoader, dexKit)
        discoverModeShiftHelper(classLoader, dexKit)
        val hookedKpl = hookKplTurboBadge(classLoader, dexKit)
        module.log(
            Log.INFO,
            TAG,
            "Installed (monsterPlus=$isMonsterPlusActive kpl=$isKplBadgeActive " +
                "props=$hookedProps backClip=$hookedClip kplHooks=$hookedKpl)",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        monsterPlusEnabled = false
        memcVsrCoexistEnabled = false
        kplBadgeEnabled = false
        mainHandler.removeCallbacksAndMessages(null)
        backClipSingletonMethod = null
        backClipStateField = null
        modeShiftHelperSingletonMethod = null
        isPlusModeMethod = null
        setPlusModeSettingsMethod = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MONSTER_PLUS &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_KPL_BADGE
        ) {
            return
        }
        val wasMonsterActive = isMonsterPlusActive
        reloadConfig()
        if (wasMonsterActive && !isMonsterPlusActive) {
            restorePlusModeIfNoRealCooler()
        }
        module.log(
            Log.INFO,
            TAG,
            "Prefs updated (monsterPlus=$isMonsterPlusActive combine=$isCombineActive kpl=$isKplBadgeActive)",
        )
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        monsterPlusEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MONSTER_PLUS, true) ?: true
        }.getOrDefault(true)
        memcVsrCoexistEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST, true) ?: true
        }.getOrDefault(true)
        kplBadgeEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_KPL_BADGE, false) == true
        }.getOrDefault(false)
    }

    private fun hookCommonMonsterProps(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        if (dexKit == null) return 0
        val hooked = HashSet<String>()

        fun hookBoolZeroArg(m: Method, condition: () -> Boolean, label: String) {
            val key = "${m.declaringClass.name}#${m.name}"
            if (!hooked.add(key)) return
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (condition()) return@intercept true
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked $key ($label)")
        }

        fun hookPropAndCachedWrapper(propName: String, condition: () -> Boolean, label: String) {
            runCatching {
                val direct = dexKit.findMethod(
                    FindMethod.create()
                        .searchPackages("com.vivo.common")
                        .matcher(
                            MethodMatcher.create()
                                .declaredClass("com.vivo.common.a")
                                .returnType(java.lang.Boolean.TYPE)
                                .paramCount(0)
                                .usingStrings(propName),
                        ),
                )
                for (md in direct) {
                    runCatching {
                        hookBoolZeroArg(md.getMethodInstance(classLoader), condition, "$label:direct")
                    }
                    // Also hook any cached `() -> boolean` wrapper inside `com.vivo.common.a` calling it
                    for (caller in md.callers) {
                        if (!caller.isMethod) continue
                        runCatching {
                            val m = caller.getMethodInstance(classLoader)
                            if (m.declaringClass.name == "com.vivo.common.a" &&
                                m.parameterCount == 0 &&
                                m.returnType == java.lang.Boolean.TYPE
                            ) {
                                hookBoolZeroArg(m, condition, "$label:cached")
                            }
                        }
                    }
                }
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "DexKit prop scan ($label) failed: ${err.message}")
            }
        }

        hookPropAndCachedWrapper("ro.vivo.support_monster_plus", { isMonsterPlusActive }, "monster_plus")
        hookPropAndCachedWrapper("ro.vivo.support_monster_plus_combine", { isCombineActive }, "monster_combine")
        return hooked.size
    }

    private fun hookBackClipState(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        val modeTypeCls = runCatching {
            Class.forName(MODE_TYPE_CLASS, false, classLoader)
        }.getOrNull() ?: return 0

        val monsterPlusEnum = runCatching {
            @Suppress("UNCHECKED_CAST")
            java.lang.Enum.valueOf(modeTypeCls as Class<out Enum<*>>, "MONSTER_PLUS")
        }.getOrNull()

        var targetCls: Class<*>? = null
        if (dexKit != null) {
            runCatching {
                val classes = dexKit.findClass(
                    FindClass.create().matcher(
                        ClassMatcher.create()
                            .usingStrings("vivo.software.boostmode")
                            .addMethod(
                                MethodMatcher.create()
                                    .returnType(MODE_TYPE_CLASS)
                                    .paramCount(0),
                            ),
                    ),
                )
                for (cd in classes) {
                    val cls = runCatching { cd.getInstance(classLoader) }.getOrNull() ?: continue
                    val hasBoolGetter = cls.declaredMethods.any {
                        !Modifier.isStatic(it.modifiers) &&
                            it.parameterCount == 0 &&
                            it.returnType == java.lang.Boolean.TYPE
                    }
                    val hasBoolSetter = cls.declaredMethods.any {
                        !Modifier.isStatic(it.modifiers) &&
                            it.parameterCount == 1 &&
                            it.parameterTypes[0] == java.lang.Boolean.TYPE &&
                            it.returnType == Void.TYPE
                    }
                    if (hasBoolGetter && hasBoolSetter) {
                        targetCls = cls
                        break
                    }
                }
            }
        }

        // Known class-name fallback across OS 5 / OS 6 / OS 7
        if (targetCls == null) {
            for (name in listOf(
                "com.vivo.gameassistant.homegui.sideslide.panels.performance.modeshift.a", // OS 6 / OS 7
                "i9.a", // OS 5
            )) {
                val cls = runCatching { Class.forName(name, false, classLoader) }.getOrNull() ?: continue
                if (cls.declaredMethods.any { it.returnType == modeTypeCls && it.parameterCount == 0 }) {
                    targetCls = cls
                    break
                }
            }
        }

        val cls = targetCls ?: return 0
        var hookedCount = 0

        // Cache static singleton getter and raw boolean state field for clean disable check
        backClipSingletonMethod = cls.declaredMethods.firstOrNull {
            Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == cls
        }?.apply { isAccessible = true }
        backClipStateField = cls.declaredFields.firstOrNull {
            !Modifier.isStatic(it.modifiers) && it.type == java.lang.Boolean.TYPE
        }?.apply { isAccessible = true }

        // Hook `() -> boolean` connected getter (skipping synthetic/bridge methods)
        for (m in cls.declaredMethods) {
            if (Modifier.isStatic(m.modifiers) || m.isSynthetic || m.isBridge) continue
            if (m.parameterCount == 0 && m.returnType == java.lang.Boolean.TYPE) {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isMonsterPlusActive) return@intercept true
                        chain.proceed()
                    }
                hookedCount++
                module.log(Log.INFO, TAG, "Hooked BackClipState bool getter ${cls.name}#${m.name}")
            } else if (m.parameterCount == 0 && m.returnType == modeTypeCls && monsterPlusEnum != null) {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (res == null && isMonsterPlusActive) return@intercept monsterPlusEnum
                        res
                    }
                hookedCount++
                module.log(Log.INFO, TAG, "Hooked BackClipState ModeType getter ${cls.name}#${m.name}")
            }
        }

        return hookedCount
    }

    private fun discoverModeShiftHelper(classLoader: ClassLoader, dexKit: DexKitBridge?) {
        if (dexKit == null) return
        runCatching {
            val setters = dexKit.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .paramTypes(java.lang.Boolean.TYPE)
                        .returnType(Void.TYPE)
                        .usingStrings("setPlusModeSettings", "game_plus_mode_key"),
                ),
            )
            val setterMd = setters.firstOrNull() ?: return
            val setter = setterMd.getMethodInstance(classLoader).apply { isAccessible = true }
            val helperCls = setter.declaringClass
            setPlusModeSettingsMethod = setter
            modeShiftHelperSingletonMethod = helperCls.declaredMethods.firstOrNull {
                Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == helperCls
            }?.apply { isAccessible = true }
            // `isPlusMode()`: 0-arg boolean reading `game_plus_mode_key`
            val getters = dexKit.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(helperCls.name)
                        .paramCount(0)
                        .returnType(java.lang.Boolean.TYPE)
                        .usingStrings("game_plus_mode_key"),
                ),
            )
            isPlusModeMethod = getters.firstOrNull()?.getMethodInstance(classLoader)?.apply {
                isAccessible = true
            }
        }.onFailure { err ->
            module.log(Log.DEBUG, TAG, "ModeShiftHelper discovery skipped: ${err.message}")
        }
    }

    private fun restorePlusModeIfNoRealCooler() {
        val setter = setPlusModeSettingsMethod ?: return
        val helperGetter = modeShiftHelperSingletonMethod ?: return
        mainHandler.post {
            if (cleanedUp || isMonsterPlusActive) return@post
            runCatching {
                val realConnected = runCatching {
                    val clip = backClipSingletonMethod?.invoke(null)
                    if (clip != null) backClipStateField?.getBoolean(clip) == true else false
                }.getOrDefault(false)
                if (realConnected) return@runCatching
                val helper = helperGetter.invoke(null) ?: return@runCatching
                val currentlyPlus = isPlusModeMethod?.invoke(helper) as? Boolean ?: true
                if (currentlyPlus) {
                    setter.invoke(helper, false)
                    module.log(Log.INFO, TAG, "Restored game_plus_mode_key=0 after MONSTER+ disabled")
                }
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "Restore MONSTER+ skipped: ${err.message}")
            }
        }
    }

    private fun hookKplTurboBadge(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        if (dexKit == null) return 0
        val hooked = HashSet<String>()
        val anchors = listOf(
            "persist.vivo.gamecube.kpl.support", // OS 6 / OS 7
            "perist.vivo.gamecube.kpl.support",  // OS 5 (stock Vivo typo)
        )
        for (prop in anchors) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .modifiers(Modifier.STATIC)
                            .paramCount(0)
                            .returnType(String::class.java)
                            .usingStrings(prop),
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
                                if (isKplBadgeActive && (orig.isNullOrEmpty() || orig == "0")) {
                                    return@intercept "1"
                                }
                                orig
                            }
                        module.log(Log.INFO, TAG, "Hooked KPL Turbo badge $key ($prop)")
                    }
                }
            }
        }
        return hooked.size
    }

    companion object {
        private const val TAG = "OriginHooks/MonsterPlus"
        private const val MODE_TYPE_CLASS =
            "com.vivo.gameassistant.homegui.sideslide.panels.performance.modeshift.ModeType"
    }
}
