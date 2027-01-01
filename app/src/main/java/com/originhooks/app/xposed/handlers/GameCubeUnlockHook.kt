package com.originhooks.app.xposed.handlers

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.util.concurrent.ConcurrentHashMap

/**
 * GameCube Feature Unlock (`com.vivo.gamecube`, OriginOS 5 / 6 / 7).
 *
 * Unlocks Frame Interpolation (FI), Super Resolution (SR), and per-game GameCube capabilities
 * for any game added to Ultra Game Mode while leaving hardware capability checks untouched:
 * 1. Dynamically hooks `ConfiguredFunction` support gates & FI/SR package checks on
 *    `com.vivo.gameassistant.utils.z0` (OS 5), `e0` (OS 6 — both `L0`/`N0`/`h0`/`j0`/`Y0`/`o0`/`p0`),
 *    and `i0` (OS 7).
 * 2. Skips the Super Resolution warning popup (`sp_super_resolution_tipview_checkbox`) across
 *    `a7.y` (OS 5), `w0`/`x0` (OS 6), and `e1` (OS 7).
 * 3. Synthesizes a valid Frame Interpolation profile for non-whitelisted games by discovering the
 *    profile provider across known names (`w7.j.s`, `nb.j.t`, `e9.j.s`, `jf.j.y`) PLUS DexKit
 *    fallback (`(String) -> com.vivo.common.frameintersupportlist.entity.*`) and dynamically
 *    reflecting the entity constructor & generic `List<T>` item class (works on 12/13/17-arg entities).
 */
class GameCubeUnlockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var enabled: Boolean = false
    @Volatile private var monsterPlusEnabled: Boolean = true
    @Volatile private var fiCustomEnabled: Boolean = false
    @Volatile private var fiCustomSource: Int = 60
    @Volatile private var fiCustomTarget: Int = 120

    private val syntheticFiProfiles = ConcurrentHashMap<String, Any>()

    fun install(
        classLoader: ClassLoader,
        appInfo: ApplicationInfo? = null,
        sharedDexKit: DexKitBridge? = null,
    ) {
        cleanedUp = false
        reloadConfig()
        hookGateClasses(classLoader, appInfo, sharedDexKit)
        hookSuperResolutionTipFlag(classLoader)
        hookFrameInterProfile(classLoader, appInfo, sharedDexKit)
        module.log(Log.INFO, TAG, "GameCube unlock installed (enabled=$enabled)")
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        monsterPlusEnabled = false
        fiCustomEnabled = false
        syntheticFiProfiles.clear()
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_MONSTER_PLUS &&
            key != HookPreferences.KEY_FI_CUSTOM_ENABLED &&
            key != HookPreferences.KEY_FI_CUSTOM_SOURCE &&
            key != HookPreferences.KEY_FI_CUSTOM_TARGET
        ) {
            return
        }
        reloadConfig()
        module.log(Log.INFO, TAG, "GameCube unlock enabled=$enabled custom=$fiCustomEnabled $fiCustomSource->$fiCustomTarget")
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        enabled = runCatching { prefs?.getBoolean(enabledKey, false) == true }.getOrDefault(false)
        monsterPlusEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_MONSTER_PLUS, true) ?: true
        }.getOrDefault(true)
        fiCustomEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_FI_CUSTOM_ENABLED, false) == true
        }.getOrDefault(false)
        fiCustomSource = runCatching {
            prefs?.getInt(HookPreferences.KEY_FI_CUSTOM_SOURCE, 60) ?: 60
        }.getOrDefault(60).coerceIn(30, 120)
        fiCustomTarget = runCatching {
            prefs?.getInt(HookPreferences.KEY_FI_CUSTOM_TARGET, 120) ?: 120
        }.getOrDefault(120).coerceIn(60, 144)
    }

    private fun hookGateClasses(
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?,
        sharedDexKit: DexKitBridge?,
    ) {
        val hookedMethods = HashSet<String>()

        fun hookGateMethod(method: java.lang.reflect.Method): Boolean {
            val sig = "${method.declaringClass.name}#${method.name}(${method.parameterTypes.joinToString(",") { it.name }})"
            if (!hookedMethods.add(sig)) return false
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && enabled) return@intercept true
                    chain.proceed()
                }
            return true
        }

        // 1. Fast path: known OS 5 / OS 6 / OS 7 gate utility classes
        val candidates = listOf(
            "com.vivo.gameassistant.utils.z0", // OS 5
            "com.vivo.gameassistant.utils.e0", // OS 6
            "com.vivo.gameassistant.utils.i0", // OS 7 (v15.0.08+)
        )
        var hookedAny = false
        for (className in candidates) {
            runCatching {
                val cls = Class.forName(className, false, classLoader)
                var hooked = 0
                for (method in cls.declaredMethods) {
                    if (!isGateMethod(method)) continue
                    if (hookGateMethod(method)) hooked++
                }
                if (hooked > 0) {
                    module.log(Log.INFO, TAG, "Hooked gate class $className ($hooked methods)")
                    hookedAny = true
                }
            }
        }

        // 2. DexKit fallback: version-proof discovery for OS 5/6/7 builds where ProGuard
        //    renames z0 / e0 / i0 (e.g. GameCube v15.0.02.00_de on OriginOS 7).
        if (!hookedAny) {
            fun scanGateWithBridge(bridge: DexKitBridge) {
                val cfType = "com.vivo.common.supportlist.pojo.ConfiguredFunction"
                val cfDescriptors = ArrayList<String>()
                val discoveredClasses = LinkedHashSet<String>()

                fun scanPackage(pkgFilter: String?) {
                    val queries = listOf(
                        MethodMatcher.create()
                            .modifiers(Modifier.STATIC)
                            .returnType(java.lang.Boolean.TYPE)
                            .paramTypes(cfType),
                        MethodMatcher.create()
                            .modifiers(Modifier.STATIC)
                            .returnType(java.lang.Boolean.TYPE)
                            .paramTypes(cfType, String::class.java.name),
                    )
                    for (matcher in queries) {
                        val finder = FindMethod.create().matcher(matcher)
                        if (pkgFilter != null) finder.searchPackages(pkgFilter)
                        val found = bridge.findMethod(finder)
                        for (md in found) {
                            runCatching {
                                val m = md.getMethodInstance(classLoader)
                                if (hookGateMethod(m)) {
                                    discoveredClasses.add(m.declaringClass.name)
                                    if (m.parameterCount == 2) {
                                        cfDescriptors.add(md.descriptor)
                                    }
                                }
                            }
                        }
                    }
                }

                scanPackage("com.vivo.gameassistant.utils")
                if (discoveredClasses.isEmpty()) {
                    scanPackage(null)
                }

                // Also discover the static boolean(Context, String) SR-support helper on the
                // same gate class (e1 on OS5 / a1,Y0 on OS6 / k1 on OS7) which invokes the
                // (ConfiguredFunction, String) gate method.
                for (clsName in discoveredClasses) {
                    for (cfDesc in cfDescriptors) {
                        runCatching {
                            val srHelpers = bridge.findMethod(
                                FindMethod.create().matcher(
                                    MethodMatcher.create()
                                        .declaredClass(clsName)
                                        .modifiers(Modifier.STATIC)
                                        .returnType(java.lang.Boolean.TYPE)
                                        .paramTypes(Context::class.java, String::class.java)
                                        .addInvoke(cfDesc),
                                ),
                            )
                            for (md in srHelpers) {
                                runCatching {
                                    hookGateMethod(md.getMethodInstance(classLoader))
                                }
                            }
                        }
                    }
                }

                if (hookedMethods.isNotEmpty()) {
                    hookedAny = true
                    module.log(
                        Log.INFO,
                        TAG,
                        "Hooked gate classes via DexKit ${discoveredClasses.joinToString(",")} (${hookedMethods.size} methods)",
                    )
                }
            }

            if (sharedDexKit != null) {
                runCatching { scanGateWithBridge(sharedDexKit) }.onFailure { err ->
                    module.log(Log.INFO, TAG, "DexKit gate scan skipped: ${err.message}")
                }
            } else if (appInfo != null && !appInfo.sourceDir.isNullOrEmpty()) {
                runCatching {
                    System.loadLibrary("dexkit")
                    DexKitBridge.create(appInfo.sourceDir).use { bridge -> scanGateWithBridge(bridge) }
                }.onFailure { err ->
                    module.log(Log.INFO, TAG, "DexKit gate scan skipped: ${err.message}")
                }
            }
        }

        if (!hookedAny) {
            module.log(Log.WARN, TAG, "No GameCube gate class hooked (OS5 z0 / OS6 e0 / OS7 i0 + DexKit not found)")
        }
    }

    private fun isGateMethod(method: java.lang.reflect.Method): Boolean {
        if (!Modifier.isStatic(method.modifiers)) return false
        if (method.returnType != java.lang.Boolean.TYPE) return false
        val p = method.parameterTypes
        val n = method.name
        val p0 = p.getOrNull(0)?.name ?: ""
        val p1 = p.getOrNull(1)?.name ?: ""
        val isCF = p0.endsWith("ConfiguredFunction")
        val isCtx = p0 == "android.content.Context"
        val isStr = p0 == "java.lang.String"
        val isStr2 = p1 == "java.lang.String"

        // Version-proof: ANY static boolean gate method taking (ConfiguredFunction) or (ConfiguredFunction, String)
        if (isCF && (p.size == 1 || (p.size == 2 && isStr2))) return true

        return when {
            // OS 5 (z0)
            n == "e1" && p.size == 2 && isCtx && isStr2 -> true
            (n == "v0" || n == "x0" || n == "w0") && p.size == 1 && isStr -> true
            // OS 6 (e0 — covers both earlier builds a1 and live OS 6 Y0/o0/p0)
            (n == "a1" || n == "Y0") && p.size == 2 && isCtx && isStr2 -> true
            (n == "o0" || n == "p0") && p.size == 1 && isStr -> true
            // OS 7 (i0)
            n == "k1" && p.size == 2 && isCtx && isStr2 -> true
            else -> false
        }
    }

    private fun hookSuperResolutionTipFlag(classLoader: ClassLoader) {
        val candidates = listOf(
            "a7.y",                     // OS 5
            "com.vivo.common.utils.x0", // OS 6 (live OriginOS 6)
            "com.vivo.common.utils.w0", // OS 6 (earlier builds)
            "com.vivo.common.utils.e1", // OS 7
        )
        var hookedAny = false
        for (className in candidates) {
            runCatching {
                val cls = Class.forName(className, false, classLoader)
                var hooked = 0
                for (method in cls.declaredMethods) {
                    if (method.name != "c") continue
                    val params = method.parameterTypes
                    if (params.size != 4 ||
                        params[0] != Context::class.java ||
                        params[1] != String::class.java ||
                        params[2] != String::class.java
                    ) continue
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && enabled && chain.getArg(1) == PREF_SR_FILE) {
                                val prefKey = chain.getArg(2)
                                if (prefKey == PREF_SR_TIP_ACK ||
                                    (monsterPlusEnabled && prefKey == PREF_PLUS_MODE_TIP_ACK)
                                ) {
                                    return@intercept PREF_SR_TIP_ACK_VALUE
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
                if (hooked > 0) {
                    module.log(Log.INFO, TAG, "Hooked SR tip flag reader $className.c ($hooked methods)")
                    hookedAny = true
                }
            }
        }
        if (!hookedAny) {
            module.log(Log.WARN, TAG, "SR tip flag hook not installed (no candidate class matched)")
        }
    }

    private fun hookFrameInterProfile(
        classLoader: ClassLoader,
        appInfo: ApplicationInfo?,
        sharedDexKit: DexKitBridge? = null,
    ) {
        val hookedMethods = HashSet<String>()

        fun hookProfileMethod(method: java.lang.reflect.Method, label: String): Boolean {
            val key = "${method.declaringClass.name}#${method.name}"
            if (!hookedMethods.add(key)) return false
            val entityCls = method.returnType
            if (entityCls == Void.TYPE || entityCls == Any::class.java || entityCls == String::class.java) return false
            method.isAccessible = true
            module.hook(method)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (cleanedUp || !enabled || res != null) return@intercept res
                    val pkgArg = chain.getArg(0) as? String
                    val pkg = pkgArg?.takeIf { it.isNotEmpty() } ?: currentGamePackage(classLoader) ?: return@intercept res
                    val custEnabled = FiCustomState.enabled
                    val custSource = FiCustomState.source.coerceIn(30, 120)
                    val custTarget = FiCustomState.target.coerceIn(60, 144)
                    val cacheKey = if (custEnabled) {
                        "${entityCls.name}|$pkg|custom|$custSource>$custTarget"
                    } else {
                        "${entityCls.name}|$pkg|std"
                    }
                    synchronized(syntheticFiProfiles) {
                        syntheticFiProfiles.getOrPut(cacheKey) {
                            buildSyntheticFiProfile(entityCls, pkg, custEnabled, custSource, custTarget)
                                ?: return@intercept res
                        }
                    }
                }
            module.log(Log.INFO, TAG, "Hooked FI profile provider $key -> ${entityCls.name} ($label)")
            return true
        }

        // 1. Fast path: known OS 5 / OS 6 / OS 7 provider classes
        val candidates = listOf(
            Triple("e9.j", "s", "os6-live"),
            Triple("nb.j", "t", "os6"),
            Triple("w7.j", "s", "os5"),
            Triple("jf.j", "y", "os7"),
        )
        var hookedCount = 0
        for ((className, methodName, label) in candidates) {
            runCatching {
                val cls = Class.forName(className, false, classLoader)
                for (method in cls.declaredMethods) {
                    if (method.name != methodName) continue
                    if (method.parameterTypes.size != 1 || method.parameterTypes[0] != String::class.java) continue
                    if (hookProfileMethod(method, label)) hookedCount++
                }
            }
        }

        // 2. DexKit fallback: discover ANY `(String) -> frameintersupportlist.entity.*` method dynamically
        if (hookedCount == 0) {
            fun scanWithBridge(bridge: DexKitBridge) {
                for (retType in listOf(
                    "com.vivo.common.frameintersupportlist.entity.a",
                    "com.vivo.common.frameintersupportlist.entity.b",
                    "h6.a",
                )) {
                    val found = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .returnType(retType)
                                .paramTypes(String::class.java),
                        ),
                    )
                    for (md in found) {
                        runCatching {
                            val m = md.getMethodInstance(classLoader)
                            if (hookProfileMethod(m, "dexkit")) hookedCount++
                        }
                    }
                }
            }
            if (sharedDexKit != null) {
                runCatching { scanWithBridge(sharedDexKit) }.onFailure { err ->
                    module.log(Log.INFO, TAG, "DexKit FI profile scan skipped: ${err.message}")
                }
            } else if (appInfo != null && !appInfo.sourceDir.isNullOrEmpty()) {
                runCatching {
                    System.loadLibrary("dexkit")
                    DexKitBridge.create(appInfo.sourceDir).use { bridge -> scanWithBridge(bridge) }
                }.onFailure { err ->
                    module.log(Log.INFO, TAG, "DexKit FI profile scan skipped: ${err.message}")
                }
            }
        }

        if (hookedCount == 0) {
            module.log(Log.WARN, TAG, "FI profile hook not installed (no candidate matched)")
        }
    }

    private fun currentGamePackage(classLoader: ClassLoader): String? {
        val candidates = listOf(
            Triple("com.vivo.gameassistant.p", "V", "O0"), // OS 6
            Triple("b7.u", "l0", "X0"),                    // OS 5
            Triple("com.vivo.gameassistant.r", "V", "U0"), // OS 7
        )
        for ((clsName, factory, getter) in candidates) {
            val pkg = runCatching {
                val cls = Class.forName(clsName, false, classLoader)
                val instance = cls.getMethod(factory).invoke(null) ?: return@runCatching null
                instance.javaClass.methods
                    .firstOrNull { it.name == getter && it.parameterCount == 0 && it.returnType == String::class.java }
                    ?.invoke(instance) as? String
            }.getOrNull()
            if (!pkg.isNullOrEmpty()) return pkg
        }
        return null
    }

    /**
     * Dynamically constructs a synthetic FrameInterSupportGame entity matching whatever constructor
     * signature (`12`, `13`, `17`, etc. args) and generic `List<Values>` item class (`e7.b`, `m9.b`,
     * `f6.b`, `tb.b`) this GameCube APK defines.
     */
    private fun buildSyntheticFiProfile(
        entityCls: Class<*>,
        pkg: String,
        custEnabled: Boolean,
        custSource: Int,
        custTarget: Int,
    ): Any? = runCatching {
        val ctor = entityCls.declaredConstructors
            .filter { c ->
                val p = c.parameterTypes
                p.size >= 10 &&
                    p[0] == String::class.java &&
                    p.count { List::class.java.isAssignableFrom(it) } >= 2
            }
            .maxByOrNull { it.parameterCount }
            ?: return@runCatching null
        ctor.isAccessible = true

        // Extract the generic List<T> element class (e.g. e7.b, m9.b, f6.b, tb.b) dynamically
        val pTypes = ctor.parameterTypes
        val gTypes = ctor.genericParameterTypes
        var valuesCls: Class<*>? = null
        for (i in pTypes.indices) {
            if (List::class.java.isAssignableFrom(pTypes[i])) {
                val gt = gTypes.getOrNull(i)
                if (gt is ParameterizedType) {
                    val arg = gt.actualTypeArguments.firstOrNull()
                    if (arg is Class<*>) {
                        valuesCls = arg
                        break
                    }
                }
            }
        }
        if (valuesCls == null) {
            val cl = entityCls.classLoader
            for (fallback in listOf("e7.b", "m9.b", "f6.b", "tb.b")) {
                valuesCls = runCatching { Class.forName(fallback, false, cl) }.getOrNull()
                if (valuesCls != null) break
            }
        }
        val vCls = valuesCls ?: return@runCatching null
        val vCtor = vCls.getConstructor(Integer.TYPE, Integer.TYPE, Integer.TYPE).apply { isAccessible = true }

        fun fiValues(gameFps: Int, depress: Int, inter: Int): Any = vCtor.newInstance(gameFps, depress, inter)

        val boostList = if (custEnabled) {
            val source = custSource
            var target = custTarget
            if (target <= source) target = listOf(60, 90, 120, 144).firstOrNull { it > source } ?: 144
            arrayListOf(fiValues(source, depressFor(source, target), target))
        } else {
            arrayListOf(fiValues(60, 48, 144))
        }
        val optiList = arrayListOf(fiValues(120, 60, 120))

        var stringIdx = 0
        var intIdx = 0
        var listIdx = 0
        val args = Array<Any?>(pTypes.size) { idx ->
            when (val t = pTypes[idx]) {
                String::class.java -> {
                    val v = if (stringIdx == 0) pkg else ""
                    stringIdx++
                    v
                }
                java.lang.Boolean.TYPE, java.lang.Boolean::class.java -> false
                Integer.TYPE, java.lang.Integer::class.java -> {
                    val v = if (intIdx == 0) 1 else 0 // first int = game index (1), rest = 0
                    intIdx++
                    v
                }
                java.lang.Double.TYPE, java.lang.Double::class.java -> -1.0
                java.lang.Float.TYPE, java.lang.Float::class.java -> -1.0f
                java.lang.Long.TYPE, java.lang.Long::class.java -> 0L
                else -> when {
                    List::class.java.isAssignableFrom(t) -> {
                        val v = if (listIdx == 0) boostList else optiList
                        listIdx++
                        v
                    }
                    Map::class.java.isAssignableFrom(t) -> HashMap<Int, Map<String, String>>()
                    else -> null
                }
            }
        }
        ctor.newInstance(*args)
    }.onFailure { err ->
        module.log(Log.WARN, TAG, "buildSyntheticFiProfile(${entityCls.name}) failed: ${err.message}")
    }.getOrNull()

    private fun depressFor(source: Int, target: Int): Int {
        val preferThird = target >= source * 24 / 10
        return when (target) {
            90 -> 45
            120 -> if (preferThird) 40 else 60
            144 -> if (preferThird) 48 else 72
            else -> if (preferThird) target / 3 else target / 2
        }
    }

    companion object {
        private const val TAG = "OriginHooks/GameCubeUnlock"
        private const val PREF_SR_FILE = "game_cube_assistantui"
        private const val PREF_SR_TIP_ACK = "sp_super_resolution_tipview_checkbox"
        private const val PREF_PLUS_MODE_TIP_ACK = "sp_plus_mode_tipview_checkbox"
        private const val PREF_SR_TIP_ACK_VALUE = "true"
    }
}
