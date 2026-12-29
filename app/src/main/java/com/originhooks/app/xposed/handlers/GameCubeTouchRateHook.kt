package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * GameCube Max Touch Sampling Rate Unlock (`com.vivo.gamecube`, OriginOS 5 / 6 / 7).
 *
 * Bypasses all 4 GameCube touch-rate caps (top-4 CN game whitelist, per-game caps like Genshin,
 * SuperTouch high/recommend lists, and the non-SDK `canGetBattleState -> 0` trap) without root:
 * 1. Hooks `SamplingRateHelper.shiftMode(String, SamplingRateType)` to track the requested mode
 *    in a `ThreadLocal` (`HIGH`, `RECOMMEND`, `LOW`).
 * 2. Hooks `TouchScreenManagerHelper.setHighSamplingRateMode(int)` and elevates `RECOMMEND` (Smart)
 *    and `HIGH` requests to the device's real VTS hardware maximum (`getSupportHighestRateMode()`),
 *    while leaving `LOW` (`0` = 120 Hz) and game-background exits (`ThreadLocal == null`, `0`)
 *    completely untouched.
 * 3. Live toggles in `onRemotePrefsChanged()` immediately re-invoke `shiftMode` when a game is
 *    in the foreground so VTS HAL updates without restarting the game.
 */
class GameCubeTouchRateHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val activeShiftModeTl = ThreadLocal<String?>()

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var maxTouchRateEnabled: Boolean = true
    @Volatile private var cachedHardwareMaxLevel: Int = -1

    @Volatile private var shiftModeMethod: Method? = null
    @Volatile private var helperSingletonMethod: Method? = null
    @Volatile private var getCachedModeMethod: Method? = null
    @Volatile private var commonSingletonMethod: Method? = null
    @Volatile private var getHighestRateMethod: Method? = null
    @Volatile private var lastHelperRef: WeakReference<Any>? = null
    @Volatile private var lastGamePkg: String? = null
    @Volatile private var hostClassLoader: ClassLoader? = null

    private val isActive: Boolean
        get() = !cleanedUp && masterEnabled && maxTouchRateEnabled

    fun install(classLoader: ClassLoader, dexKit: DexKitBridge?) {
        cleanedUp = false
        hostClassLoader = classLoader
        reloadConfig()
        discoverHardwareMaxAccessor(classLoader, dexKit)
        val hookedShift = hookShiftMode(classLoader, dexKit)
        val hookedSet = hookSetHighSamplingRateMode(classLoader, dexKit)
        module.log(
            Log.INFO,
            TAG,
            "Installed (active=$isActive shiftMode=$hookedShift setRate=$hookedSet)",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        maxTouchRateEnabled = false
        mainHandler.removeCallbacksAndMessages(null)
        activeShiftModeTl.remove()
        shiftModeMethod = null
        helperSingletonMethod = null
        getCachedModeMethod = null
        commonSingletonMethod = null
        getHighestRateMethod = null
        lastHelperRef = null
        lastGamePkg = null
        hostClassLoader = null
        cachedHardwareMaxLevel = -1
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE
        ) {
            return
        }
        val wasActive = isActive
        reloadConfig()
        if (wasActive != isActive) {
            reapplyIfGameForeground()
        }
        module.log(Log.INFO, TAG, "Prefs updated (active=$isActive)")
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        maxTouchRateEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE, true) ?: true
        }.getOrDefault(true)
    }

    private fun discoverHardwareMaxAccessor(classLoader: ClassLoader, dexKit: DexKitBridge?) {
        if (dexKit != null) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create()
                        .searchPackages("com.vivo.common")
                        .matcher(
                            MethodMatcher.create()
                                .declaredClass("com.vivo.common.a")
                                .returnType(Integer.TYPE)
                                .paramCount(0)
                                .usingStrings("touchScreenSupportHighRateMode"),
                        ),
                )
                val m = matches.firstOrNull()?.getMethodInstance(classLoader)
                if (m != null) {
                    m.isAccessible = true
                    getHighestRateMethod = m
                    val commonCls = m.declaringClass
                    commonSingletonMethod = commonCls.declaredMethods.firstOrNull {
                        Modifier.isStatic(it.modifiers) &&
                            it.parameterCount == 0 &&
                            it.returnType == commonCls
                    }?.apply { isAccessible = true }
                }
            }
        }
    }

    private fun queryHardwareMaxLevel(): Int {
        val cached = cachedHardwareMaxLevel
        if (cached >= 1) return cached

        val fromCommon = runCatching {
            val getter = getHighestRateMethod ?: return@runCatching -1
            val singleton = commonSingletonMethod?.invoke(null) ?: return@runCatching -1
            (getter.invoke(singleton) as? Number)?.toInt() ?: -1
        }.getOrDefault(-1)
        if (fromCommon >= 1) {
            cachedHardwareMaxLevel = fromCommon
            return fromCommon
        }

        // Direct framework fallback: TouchScreenManager.getInstance().touchScreenSupportHighRateMode()
        val fromFramework = runCatching {
            val cl = hostClassLoader ?: return@runCatching -1
            val mgrCls = Class.forName("com.vivo.framework.touchscreen.TouchScreenManager", false, cl)
            val inst = mgrCls.getMethod("getInstance").invoke(null) ?: return@runCatching -1
            (mgrCls.getMethod("touchScreenSupportHighRateMode").invoke(inst) as? Number)?.toInt() ?: -1
        }.getOrDefault(-1)
        if (fromFramework >= 1) {
            cachedHardwareMaxLevel = fromFramework
        }
        return fromFramework
    }

    private fun hookShiftMode(classLoader: ClassLoader, dexKit: DexKitBridge?): Boolean {
        val samplingTypeCls = runCatching {
            Class.forName(SAMPLING_RATE_TYPE_CLASS, false, classLoader)
        }.getOrNull() ?: return false

        var target: Method? = null
        if (dexKit != null) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .returnType(Void.TYPE)
                            .paramTypes(String::class.java.name, SAMPLING_RATE_TYPE_CLASS)
                            .usingStrings("shiftMode: targetMode="),
                    ),
                )
                target = matches.firstOrNull()?.getMethodInstance(classLoader)
            }
        }

        // Known OS 5 / OS 6 / OS 7 fallback
        if (target == null) {
            val candidates = listOf(
                "$SAMPLING_PKG.b" to "j", // OS 6
                "$SAMPLING_PKG.c" to "l", // OS 7
                "n9.b" to "j",            // OS 5
            )
            for ((clsName, methodName) in candidates) {
                target = runCatching {
                    Class.forName(clsName, false, classLoader)
                        .getDeclaredMethod(methodName, String::class.java, samplingTypeCls)
                }.getOrNull()
                if (target != null) break
            }
        }

        val m = target ?: return false
        m.isAccessible = true
        shiftModeMethod = m
        val helperCls = m.declaringClass
        helperSingletonMethod = helperCls.declaredMethods.firstOrNull {
            Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == helperCls
        }?.apply { isAccessible = true }
        getCachedModeMethod = helperCls.declaredMethods.firstOrNull {
            !Modifier.isStatic(it.modifiers) &&
                !it.isSynthetic &&
                it.parameterCount == 0 &&
                it.returnType == samplingTypeCls
        }?.apply { isAccessible = true }

        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val helper = chain.thisObject
                if (helper != null) lastHelperRef = WeakReference(helper)
                val pkg = chain.getArg(0) as? String
                if (!pkg.isNullOrEmpty()) lastGamePkg = pkg
                val modeName = (chain.getArg(1) as? Enum<*>)?.name
                if (cleanedUp) return@intercept chain.proceed()
                val prev = activeShiftModeTl.get()
                activeShiftModeTl.set(modeName)
                try {
                    chain.proceed()
                } finally {
                    if (prev == null) {
                        activeShiftModeTl.remove()
                    } else {
                        activeShiftModeTl.set(prev)
                    }
                }
            }
        module.log(Log.INFO, TAG, "Hooked shiftMode ${helperCls.name}#${m.name}")
        return true
    }

    private fun hookSetHighSamplingRateMode(classLoader: ClassLoader, dexKit: DexKitBridge?): Boolean {
        var target: Method? = null
        if (dexKit != null) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create().matcher(
                        MethodMatcher.create()
                            .returnType(Void.TYPE)
                            .paramTypes(Integer.TYPE)
                            .usingStrings("touchScreenEnterHighRate"),
                    ),
                )
                target = matches.firstOrNull()?.getMethodInstance(classLoader)
            }
        }

        // Known OS 5 / OS 6 / OS 7 fallback
        if (target == null) {
            val candidates = listOf(
                "$SAMPLING_PKG.e" to "k", // OS 6
                "$SAMPLING_PKG.i" to "r", // OS 7
                "n9.e" to "f",            // OS 5
            )
            for ((clsName, methodName) in candidates) {
                target = runCatching {
                    Class.forName(clsName, false, classLoader)
                        .getDeclaredMethod(methodName, Integer.TYPE)
                }.getOrNull()
                if (target != null) break
            }
        }

        val m = target ?: return false
        m.isAccessible = true
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (isActive) {
                    val modeName = activeShiftModeTl.get()
                    if (modeName == MODE_HIGH || modeName == MODE_RECOMMEND) {
                        val requested = (chain.getArg(0) as? Number)?.toInt() ?: 0
                        val maxLevel = queryHardwareMaxLevel()
                        if (maxLevel >= 1 && requested < maxLevel) {
                            return@intercept chain.proceed(arrayOf(maxLevel))
                        }
                    }
                }
                chain.proceed()
            }
        module.log(Log.INFO, TAG, "Hooked setHighSamplingRateMode ${m.declaringClass.name}#${m.name}")
        return true
    }

    private fun reapplyIfGameForeground() {
        val shift = shiftModeMethod ?: return
        val cachedGetter = getCachedModeMethod ?: return
        mainHandler.post {
            if (cleanedUp) return@post
            runCatching {
                val helper = lastHelperRef?.get()
                    ?: helperSingletonMethod?.invoke(null)
                    ?: return@runCatching
                val cachedMode = cachedGetter.invoke(helper) ?: return@runCatching
                val pkg = lastGamePkg?.takeIf { it.isNotEmpty() }
                    ?: discoverCurrentGamePackage()
                    ?: return@runCatching
                shift.invoke(helper, pkg, cachedMode)
                module.log(Log.INFO, TAG, "Re-applied touch sampling rate for $pkg ($cachedMode, active=$isActive)")
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "Touch rate live re-apply skipped: ${err.message}")
            }
        }
    }

    private fun discoverCurrentGamePackage(): String? {
        val cl = hostClassLoader ?: return null
        val candidates = listOf(
            Triple("com.vivo.gameassistant.p", "V", "O0"), // OS 6
            Triple("b7.v", "m0", "Y0"),                    // OS 5 (PD2463)
            Triple("b7.u", "l0", "X0"),                    // OS 5 (alt)
            Triple("com.vivo.gameassistant.r", "V", "U0"), // OS 7
        )
        for ((clsName, factory, getter) in candidates) {
            val pkg = runCatching {
                val cls = Class.forName(clsName, false, cl)
                val inst = cls.getMethod(factory).invoke(null) ?: return@runCatching null
                inst.javaClass.methods
                    .firstOrNull { it.name == getter && it.parameterCount == 0 && it.returnType == String::class.java }
                    ?.invoke(inst) as? String
            }.getOrNull()
            if (!pkg.isNullOrEmpty()) return pkg
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/TouchRate"
        private const val SAMPLING_PKG =
            "com.vivo.gameassistant.homegui.sideslide.panels.performance.samplingrate"
        private const val SAMPLING_RATE_TYPE_CLASS = "$SAMPLING_PKG.SamplingRateType"
        private const val MODE_HIGH = "HIGH"
        private const val MODE_RECOMMEND = "RECOMMEND"
    }
}
