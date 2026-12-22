package com.originhooks.app.xposed.handlers

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method

/**
 * Extras Hook (Universal KernelSU-family Managers):
 * Pure cosmetic UI spoof for Temp Root / Late-load mode across KernelSU, KernelSU-Next,
 * FinaSU, SukiSU-Ultra, ReSukiSU, BakaSU, YukiSU, RKSU, MKSU, KOWSU, WildKSU, and
 * custom-renamed manager builds.
 *
 * - Natives.isLkmBundled() -> true (hides "Custom" / "Tuỳ chỉnh" badge).
 * - Natives.isLateLoadMode() -> false ONLY inside the HomeUiState builder method
 *   (identified dynamically via isLkmBundled(), or isLkmMode() + isSafeMode() on forks
 *   like MKSU that omit isLkmBundled()), so Soft Reboot & AVB flash warnings stay 100% real.
 * - YukiSU Natives.getLoadMode() -> converts LOAD_MODE_LATE (3) to LOAD_MODE_RAMDISK (1).
 */
class KsuHideJailbreakHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    @Volatile private var homeCallerClass: String? = null
    @Volatile private var homeCallerMethod: String? = null
    @Volatile private var lastHomeThreadId: Long = -1L
    @Volatile private var lastHomeCallMs: Long = 0L

    @Volatile private var lkmCallerClass: String? = null
    @Volatile private var lkmCallerMethod: String? = null
    @Volatile private var lastLkmThreadId: Long = -1L
    @Volatile private var lastLkmCallMs: Long = 0L

    fun install(
        classLoader: ClassLoader,
        packageName: String,
        appInfo: ApplicationInfo?,
    ): Boolean {
        val nativesCls = findNativesClass(classLoader, packageName, appInfo) ?: return false
        val nativesName = nativesCls.name
        var hookedCount = 0

        val isLkmBundledMethod = findZeroArgMethod(nativesCls, "isLkmBundled")
        if (isLkmBundledMethod != null) {
            runCatching {
                module.hook(isLkmBundledMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!isEnabled()) return@intercept chain.proceed()
                        markHomeCaller(findFirstAppCaller(nativesName, chain.javaClass.name))
                        true
                    }
                hookedCount++
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "hook isLkmBundled failed in $packageName: ${err.message}")
            }
        } else {
            // Forks without isLkmBundled() (e.g. MKSU): detect HomeUiState builder via isLkmMode() + isSafeMode()
            findZeroArgMethod(nativesCls, "isLkmMode")?.let { m ->
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isEnabled()) {
                                val caller = findFirstAppCaller(nativesName, chain.javaClass.name)
                                if (caller != null) {
                                    lkmCallerClass = caller.className
                                    lkmCallerMethod = caller.methodName
                                }
                                lastLkmThreadId = Thread.currentThread().id
                                lastLkmCallMs = SystemClock.elapsedRealtime()
                            }
                            chain.proceed()
                        }
                }.onFailure { err ->
                    module.log(Log.WARN, TAG, "hook isLkmMode failed in $packageName: ${err.message}")
                }
            }
            findZeroArgMethod(nativesCls, "isSafeMode")?.let { m ->
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isEnabled()) {
                                val caller = findFirstAppCaller(nativesName, chain.javaClass.name)
                                if (caller != null &&
                                    caller.className == lkmCallerClass &&
                                    caller.methodName == lkmCallerMethod &&
                                    Thread.currentThread().id == lastLkmThreadId &&
                                    (SystemClock.elapsedRealtime() - lastLkmCallMs) <= 500L
                                ) {
                                    markHomeCaller(caller)
                                }
                            }
                            chain.proceed()
                        }
                }.onFailure { err ->
                    module.log(Log.WARN, TAG, "hook isSafeMode failed in $packageName: ${err.message}")
                }
            }
        }

        findZeroArgMethod(nativesCls, "isLateLoadMode")?.let { m ->
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!isEnabled()) return@intercept chain.proceed()
                        val caller = findFirstAppCaller(nativesName, chain.javaClass.name)
                        val capturedCls = homeCallerClass
                        val capturedMethod = homeCallerMethod
                        val matchedCaller = caller != null &&
                            capturedCls != null &&
                            capturedMethod != null &&
                            capturedCls == caller.className &&
                            capturedMethod == caller.methodName
                        val matchedRecentSameThread = Thread.currentThread().id == lastHomeThreadId &&
                            (SystemClock.elapsedRealtime() - lastHomeCallMs) <= 300L &&
                            (caller == null || capturedCls == null || capturedCls == caller.className)

                        if (matchedCaller || matchedRecentSameThread) {
                            false
                        } else {
                            chain.proceed()
                        }
                    }
                hookedCount++
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "hook isLateLoadMode failed in $packageName: ${err.message}")
            }
        }

        // YukiSU: LOAD_MODE_LATE (3) -> LOAD_MODE_RAMDISK (1)
        findZeroArgMethod(nativesCls, "getLoadMode")?.let { m ->
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (isEnabled() && res is Int && res == 3) {
                            1
                        } else {
                            res
                        }
                    }
                hookedCount++
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "hook getLoadMode failed in $packageName: ${err.message}")
            }
        }

        if (hookedCount > 0) {
            module.log(Log.INFO, TAG, "Hooked $nativesName ($hookedCount hooks) in $packageName")
            return true
        }
        return false
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_EXTRA_KSU_HIDE_JAILBREAK, false) == true
    }.getOrDefault(false)

    private fun markHomeCaller(caller: StackTraceElement?) {
        if (caller != null) {
            homeCallerClass = caller.className
            homeCallerMethod = caller.methodName
        }
        lastHomeThreadId = Thread.currentThread().id
        lastHomeCallMs = SystemClock.elapsedRealtime()
    }

    private fun findNativesClass(
        cl: ClassLoader,
        packageName: String,
        appInfo: ApplicationInfo?,
    ): Class<*>? {
        val candidates = LinkedHashSet<String>()
        candidates.addAll(KNOWN_NATIVES_CLASSES)
        if (packageName.isNotEmpty()) {
            candidates.add("$packageName.Natives")
        }
        val appCls = appInfo?.className.orEmpty()
        val dot = appCls.lastIndexOf('.')
        if (dot > 0) {
            candidates.add("${appCls.substring(0, dot)}.Natives")
        }
        for (name in candidates) {
            val cls = runCatching { Class.forName(name, false, cl) }.getOrNull() ?: continue
            if (findZeroArgMethod(cls, "isLateLoadMode") != null ||
                findZeroArgMethod(cls, "isLkmBundled") != null ||
                findZeroArgMethod(cls, "getLoadMode") != null
            ) {
                return cls
            }
        }
        return null
    }

    private fun findZeroArgMethod(cls: Class<*>, name: String): Method? =
        cls.declaredMethods.firstOrNull { it.name == name && it.parameterCount == 0 }

    private fun findFirstAppCaller(nativesName: String, chainClassName: String): StackTraceElement? {
        val chainPkg = chainClassName.lastIndexOf('.').let { idx ->
            if (idx > 0) chainClassName.substring(0, idx + 1) else ""
        }
        val trace = Thread.currentThread().stackTrace
        for (el in trace) {
            val cls = el.className ?: continue
            if (cls == "java.lang.Thread" ||
                cls.startsWith("dalvik.system.") ||
                cls.startsWith("java.lang.reflect.") ||
                cls.startsWith("de.robv.android.xposed.") ||
                cls.startsWith("org.lsposed.") ||
                cls.startsWith("io.github.libxposed.") ||
                (chainPkg.isNotEmpty() && cls.startsWith(chainPkg)) ||
                cls.startsWith("LSPHooker_") ||
                cls.startsWith("EdHooker_") ||
                cls.contains("LSPHooker") ||
                cls.startsWith("com.originhooks.") ||
                cls == nativesName
            ) {
                continue
            }
            return el
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/KsuHideJailbreak"

        val KNOWN_MANAGER_PACKAGES: List<String> = listOf(
            "me.yuki.fina",
            "me.weishu.kernelsu",
            "com.rifsxd.ksunext",
            "com.sukisu.nova",
            "com.shirkneko.sukisu",
            "com.resukisu.resukisu",
            "org.bakasu.bakasu",
            "org.rouyashiki.yukisu",
            "com.twj.wksu",
        )

        private val KNOWN_NATIVES_CLASSES: List<String> = listOf(
            "me.weishu.kernelsu.Natives",       // KernelSU, FinaSU, RKSU, MKSU, KOWSU
            "com.rifsxd.ksunext.Natives",       // KernelSU-Next
            "com.sukisu.nova.Natives",          // SukiSU-Ultra (Nova / v3+)
            "com.shirkneko.sukisu.Natives",     // SukiSU-Ultra (legacy)
            "com.sukisu.ultra.Natives",         // SukiSU-Ultra (alt)
            "org.bakasu.bakasu.Natives",        // BakaSU / ReSukiSU
            "com.resukisu.resukisu.Natives",    // ReSukiSU (legacy)
            "com.zako.resukisu.Natives",        // ReSukiSU (alt)
            "org.rouyashiki.yukisu.Natives",    // YukiSU
            "com.twj.wksu.Natives",             // WildKSU
        )
    }
}
