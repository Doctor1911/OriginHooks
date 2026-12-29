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
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/**
 * GameCube Adreno / MTK GPU Settings Panel Unlock (`com.vivo.gamecube`, OriginOS 5 / 6 / 7).
 *
 * Unlocks the GPU settings panel (`GpuPanelView`: MSAA, Anisotropic Filtering, Texture Filtering,
 * Mip LOD Bias, AutoVRS / AIVRS) for all games and regions:
 * 1. Bypasses `DISPLAY_SETTINGS` panel entry gates (overseas check, tablet check, OS 7 Genshin/
 *    DreamStar package blacklist) on OS 5 (`z0.V0`), OS 6 (`e0.R0`), and OS 7 (`i0.c1(String)`).
 * 2. Unlocks AutoVRS (Qualcomm) and AIVRS (MediaTek) device support (`com.vivo.common.a`) and
 *    per-game GameWatch allowlists (`getAutoVrsSupportGameList` / `getAIVrsSupportGameList`).
 * 3. Guards `GpuPanelView` click handlers and `ProfileManager.b()` against empty/short list
 *    `IndexOutOfBoundsException` crashes.
 */
class GameCubeGpuPanelHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var masterEnabled: Boolean = false
    @Volatile private var gpuPanelEnabled: Boolean = true

    private val isActive: Boolean
        get() = !cleanedUp && masterEnabled && gpuPanelEnabled

    fun install(classLoader: ClassLoader, dexKit: DexKitBridge?) {
        cleanedUp = false
        reloadConfig()
        val hookedGates = hookDisplaySettingsEntryGate(classLoader, dexKit)
        val hookedVrsDevice = hookVrsDeviceSupport(classLoader, dexKit)
        val hookedVrsGames = hookVrsGameAllowlist(classLoader, dexKit)
        val hookedGuards = hookGpuPanelCrashGuards(classLoader)
        module.log(
            Log.INFO,
            TAG,
            "Installed (active=$isActive gates=$hookedGates vrsDev=$hookedVrsDevice " +
                "vrsGame=$hookedVrsGames guards=$hookedGuards)",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        masterEnabled = false
        gpuPanelEnabled = false
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_GAMECUBE_UNLOCK_GPU_PANEL
        ) {
            return
        }
        reloadConfig()
        module.log(Log.INFO, TAG, "Prefs updated (active=$isActive)")
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        masterEnabled = runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        gpuPanelEnabled = runCatching {
            prefs?.getBoolean(HookPreferences.KEY_GAMECUBE_UNLOCK_GPU_PANEL, true) ?: true
        }.getOrDefault(true)
    }

    private fun hookDisplaySettingsEntryGate(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        val hooked = HashSet<String>()

        fun hookMethod(m: Method, label: String): Boolean {
            val sig = "${m.declaringClass.name}#${m.name}(${m.parameterCount})"
            if (!hooked.add(sig)) return false
            m.isAccessible = true
            val expectsPkg = m.parameterCount == 1 && m.parameterTypes[0] == String::class.java
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isActive) {
                        if (!expectsPkg) return@intercept true
                        val pkg = chain.getArg(0) as? String
                        if (!pkg.isNullOrEmpty()) return@intercept true
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked GPU entry gate $sig ($label)")
            return true
        }

        // Fast path: verified OS 5 / OS 6 / OS 7 utility methods
        val known = listOf(
            Triple("com.vivo.gameassistant.utils.z0", "V0", 0), // OS 5
            Triple("com.vivo.gameassistant.utils.e0", "R0", 0), // OS 6
            Triple("com.vivo.gameassistant.utils.i0", "c1", 1), // OS 7 (String pkg)
        )
        for ((clsName, methodName, paramCount) in known) {
            runCatching {
                val cls = Class.forName(clsName, false, classLoader)
                val target = cls.declaredMethods.firstOrNull { m ->
                    Modifier.isStatic(m.modifiers) &&
                        m.name == methodName &&
                        m.returnType == java.lang.Boolean.TYPE &&
                        m.parameterCount == paramCount &&
                        (paramCount == 0 || m.parameterTypes[0] == String::class.java)
                }
                if (target != null) hookMethod(target, "known")
            }
        }

        // DexKit fallback for future OS 7+ builds where utils class/method name shifts
        if (hooked.isEmpty() && dexKit != null) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create()
                        .searchPackages("com.vivo.gameassistant.utils")
                        .matcher(
                            MethodMatcher.create()
                                .modifiers(Modifier.STATIC)
                                .returnType(java.lang.Boolean.TYPE)
                                .usingStrings("com.tencent.letsgo", "com.miHoYo.Yuanshen"),
                        ),
                )
                for (md in matches) {
                    runCatching {
                        val m = md.getMethodInstance(classLoader)
                        if (m.parameterCount == 0 ||
                            (m.parameterCount == 1 && m.parameterTypes[0] == String::class.java)
                        ) {
                            hookMethod(m, "dexkit")
                        }
                    }
                }
            }.onFailure { err ->
                module.log(Log.DEBUG, TAG, "DexKit GPU entry scan skipped: ${err.message}")
            }
        }
        return hooked.size
    }

    private fun hookVrsDeviceSupport(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        val hooked = HashSet<String>()
        if (dexKit == null) return 0

        for (anchor in listOf("autovrs_support", "aivrs_support")) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create()
                        .searchPackages("com.vivo.common")
                        .matcher(
                            MethodMatcher.create()
                                .declaredClass("com.vivo.common.a")
                                .returnType(java.lang.Boolean.TYPE)
                                .paramTypes(Context::class.java)
                                .usingStrings(anchor),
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
                                if (isActive) return@intercept true
                                chain.proceed()
                            }
                        module.log(Log.INFO, TAG, "Hooked VRS device support $key ($anchor)")
                    }
                }
            }
        }
        return hooked.size
    }

    private fun hookVrsGameAllowlist(classLoader: ClassLoader, dexKit: DexKitBridge?): Int {
        val hooked = HashSet<String>()
        if (dexKit == null) return 0

        val anchors = listOf(
            "getAutoVrsSupportGameList==null",
            "getAIVrsSupportGameList==null",
        )
        for (anchor in anchors) {
            runCatching {
                val matches = dexKit.findMethod(
                    FindMethod.create()
                        .searchPackages("com.vivo.gameassistant.utils")
                        .matcher(
                            MethodMatcher.create()
                                .modifiers(Modifier.STATIC)
                                .returnType(java.lang.Boolean.TYPE)
                                .paramTypes(String::class.java)
                                .usingStrings(anchor),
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
                                if (isActive) {
                                    val pkg = chain.getArg(0) as? String
                                    if (!pkg.isNullOrEmpty()) return@intercept true
                                }
                                chain.proceed()
                            }
                        module.log(Log.INFO, TAG, "Hooked VRS game allowlist $key")
                    }
                }
            }
        }
        return hooked.size
    }

    private fun hookGpuPanelCrashGuards(classLoader: ClassLoader): Int {
        var count = 0

        // 1. Guard GpuPanelView complete-button handler against short/empty lists
        //    OS 5/6: instance `(List, View) -> void`; OS 7: static `(GpuPanelView, List, View) -> void`
        runCatching {
            val gpuPanelCls = Class.forName(
                "com.vivo.gameassistant.controlpanel.GpuPanelView",
                false,
                classLoader,
            )
            for (m in gpuPanelCls.declaredMethods) {
                val p = m.parameterTypes
                if (m.returnType != Void.TYPE) continue
                val listArgIdx = when {
                    p.size == 2 && p[0] == List::class.java && p[1].name == "android.view.View" -> 0
                    p.size == 3 && p[0] == gpuPanelCls && p[1] == List::class.java && p[2].name == "android.view.View" -> 1
                    else -> -1
                }
                if (listArgIdx < 0) continue
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (isActive) {
                            val rawList = chain.getArg(listArgIdx) as? List<*>
                            if (rawList == null || rawList.size < MIN_SEEKBAR_LIST_SIZE) {
                                val safeList = ArrayList<Int>(MIN_SEEKBAR_LIST_SIZE)
                                if (rawList != null) {
                                    for (item in rawList) {
                                        safeList.add((item as? Number)?.toInt() ?: 0)
                                    }
                                }
                                while (safeList.size < MIN_SEEKBAR_LIST_SIZE) {
                                    safeList.add(0)
                                }
                                val newArgs = if (listArgIdx == 0) {
                                    arrayOf<Any?>(safeList, chain.getArg(1))
                                } else {
                                    arrayOf<Any?>(chain.getArg(0), safeList, chain.getArg(2))
                                }
                                return@intercept chain.proceed(newArgs)
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }

        // 2. Guard ProfileManager.b(Context, String) against native/IO exceptions returning empty list
        runCatching {
            val pmCls = Class.forName(
                "com.qti.acg.gpuprofile_manager.ProfileManager",
                false,
                classLoader,
            )
            for (m in pmCls.declaredMethods) {
                val p = m.parameterTypes
                if (!Modifier.isStatic(m.modifiers)) continue
                if (m.returnType != List::class.java) continue
                if (p.size != 2 || p[0] != Context::class.java || p[1] != String::class.java) continue
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!isActive) return@intercept chain.proceed()
                        runCatching { chain.proceed() }.getOrElse { err ->
                            module.log(Log.DEBUG, TAG, "ProfileManager read guarded: ${err.message}")
                            emptyList<HashMap<String, String>>()
                        }
                    }
                count++
            }
        }

        return count
    }

    companion object {
        private const val TAG = "OriginHooks/GpuPanel"
        private const val MIN_SEEKBAR_LIST_SIZE = 5
    }
}
