package com.originhooks.app.xposed.workbench

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Rect
import android.os.Bundle
import android.util.Log
import android.view.MotionEvent
import com.originhooks.app.BuildConfig
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method

/**
 * Per-app filter for Origin Workbench (`All Apps` / `Blacklist` / `Whitelist`, OriginOS 6 / 7).
 *
 * Enforces the configured filter at BOTH layers so excluded games/apps never experience
 * accidental corner-swipe shrinkage, touch-stealing, or unexpected Workbench entry:
 * 1. **SystemUI (`VivoMultiTaskGestureHelper`)**: intercepts `onSlideEnterDown(int, int, MotionEvent)`
 *    only when the finger lands inside `mSwipeEnterToMultiTaskStartPosition`, silently ignoring
 *    the gesture when the foreground app is blocked. Also consulted by
 *    [WorkbenchGestureEnterFallback].
 * 2. **`system_server` (`VivoMultiTaskManagerService`)**: intercepts `enterVivoMultiTask(int, Bundle)`
 *    (OS 6 & OS 7) and `isPkgSupportEnterMultitask(String, String)` (OS 7+) as an ironclad fallback.
 *
 * Changes to filter mode or package lists apply live via `onRemotePrefsChanged()` without reboot.
 */
class WorkbenchAppFilterHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val masterKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ATOM_WORKBENCH)

    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var enabled: Boolean = false
    @Volatile private var filterMode: String = HookPreferences.WB_FILTER_ALL
    @Volatile private var blacklist: Set<String> = emptySet()
    @Volatile private var whitelist: Set<String> = emptySet()

    @Volatile private var getTopFullScreenTaskMethod: Method? = null
    @Volatile private var gestureStartRectField: Field? = null
    @Volatile private var gestureContextField: Field? = null

    fun installSystemServer(classLoader: ClassLoader) {
        if (!WorkbenchGates.isSupported()) return
        cleanedUp = false
        reloadConfig()

        var hooked = 0
        runCatching {
            val cls = Class.forName(
                "com.android.server.wm.VivoMultiTaskManagerService",
                false,
                classLoader,
            )
            getTopFullScreenTaskMethod = runCatching {
                cls.getDeclaredMethod("getTopFullScreenTask").apply { isAccessible = true }
            }.getOrNull()

            // 1. OS 6 & OS 7: enterVivoMultiTask(int fromType, Bundle bundle) -> boolean
            cls.declaredMethods
                .filter {
                    it.name == "enterVivoMultiTask" &&
                        it.parameterCount == 2 &&
                        it.parameterTypes[0] == Integer.TYPE &&
                        it.parameterTypes[1] == Bundle::class.java
                }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && enabled && filterMode != HookPreferences.WB_FILTER_ALL) {
                                val fromType = (chain.getArg(0) as? Number)?.toInt() ?: -1
                                val topTask = runCatching {
                                    getTopFullScreenTaskMethod?.invoke(chain.thisObject)
                                }.getOrNull()
                                val topPkg = extractPackageFromTask(topTask)
                                val isExplicitLauncher = fromType == ENTER_FROM_LAUNCHER
                                if (!isPackageAllowed(topPkg, isExplicitLauncherEntry = isExplicitLauncher)) {
                                    module.log(
                                        Log.INFO,
                                        TAG,
                                        "Blocked enterVivoMultiTask(fromType=$fromType) for pkg=$topPkg (mode=$filterMode)",
                                    )
                                    return@intercept false
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }

            // 2. OS 7+: isPkgSupportEnterMultitask(String packageName, String activityName) -> boolean
            cls.declaredMethods
                .filter {
                    it.name == "isPkgSupportEnterMultitask" &&
                        it.parameterCount == 2 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == String::class.java
                }
                .forEach { method ->
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp && enabled && filterMode != HookPreferences.WB_FILTER_ALL) {
                                val pkg = chain.getArg(0) as? String
                                if (!isPackageAllowed(pkg, isExplicitLauncherEntry = false)) {
                                    return@intercept false
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "system_server Workbench filter hook skipped: ${err.message}")
        }

        module.log(
            Log.INFO,
            TAG,
            "Installed system_server filter (enabled=$enabled mode=$filterMode hooked=$hooked)",
        )
    }

    fun installUi(classLoader: ClassLoader) {
        if (!WorkbenchGates.isSupported()) return
        cleanedUp = false
        reloadConfig()
        activeUiHook = this

        WorkbenchClassWatch.watch(module, classLoader, GESTURE_HELPER_CLASS) { m, cls ->
            hookGestureHelper(m, cls)
        }
    }

    private fun hookGestureHelper(m: XposedInterface, cls: Class<*>) {
        runCatching {
            gestureStartRectField = runCatching {
                cls.getDeclaredField("mSwipeEnterToMultiTaskStartPosition").apply { isAccessible = true }
            }.getOrNull()
            gestureContextField = runCatching {
                cls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull()

            val downMethod = cls.declaredMethods.firstOrNull {
                it.name == "onSlideEnterDown" &&
                    it.parameterCount == 3 &&
                    it.parameterTypes[0] == Integer.TYPE &&
                    it.parameterTypes[1] == Integer.TYPE &&
                    it.parameterTypes[2] == MotionEvent::class.java
            } ?: return@runCatching

            downMethod.isAccessible = true
            m.hook(downMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!cleanedUp && enabled && filterMode != HookPreferences.WB_FILTER_ALL) {
                        val self = chain.thisObject
                        val x = (chain.getArg(0) as? Number)?.toInt() ?: 0
                        val y = (chain.getArg(1) as? Number)?.toInt() ?: 0
                        // Fast path: ignore touches outside the Workbench corner trigger zone
                        val startRect = runCatching {
                            if (self != null) gestureStartRectField?.get(self) as? Rect else null
                        }.getOrNull()
                        if (startRect != null && !startRect.contains(x, y)) {
                            return@intercept chain.proceed()
                        }
                        val ctx = runCatching {
                            if (self != null) gestureContextField?.get(self) as? Context else null
                        }.getOrNull()
                        if (!isForegroundAllowedInUi(ctx)) {
                            return@intercept null
                        }
                    }
                    chain.proceed()
                }
            m.log(Log.INFO, TAG, "Hooked VivoMultiTaskGestureHelper.onSlideEnterDown (mode=$filterMode)")
        }.onFailure { err ->
            m.log(Log.WARN, TAG, "UI Workbench gesture filter hook skipped: ${err.message}")
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        filterMode = HookPreferences.WB_FILTER_ALL
        blacklist = emptySet()
        whitelist = emptySet()
        getTopFullScreenTaskMethod = null
        gestureStartRectField = null
        gestureContextField = null
        if (activeUiHook === this) {
            activeUiHook = null
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != masterKey &&
            key != HookPreferences.KEY_WB_APP_FILTER_MODE &&
            key != HookPreferences.KEY_WB_BLACKLIST_PACKAGES &&
            key != HookPreferences.KEY_WB_WHITELIST_PACKAGES
        ) {
            return
        }
        reloadConfig()
        module.log(
            Log.INFO,
            TAG,
            "Prefs updated (enabled=$enabled mode=$filterMode black=${blacklist.size} white=${whitelist.size})",
        )
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        enabled = WorkbenchGates.isSupported() &&
            runCatching { prefs?.getBoolean(masterKey, false) == true }.getOrDefault(false)
        val rawMode = runCatching {
            prefs?.getString(HookPreferences.KEY_WB_APP_FILTER_MODE, HookPreferences.WB_FILTER_ALL)
        }.getOrNull()
        filterMode = when (rawMode) {
            HookPreferences.WB_FILTER_BLACKLIST,
            HookPreferences.WB_FILTER_WHITELIST,
            -> rawMode
            else -> HookPreferences.WB_FILTER_ALL
        }
        blacklist = HookPreferences.parsePackageSet(
            runCatching { prefs?.getString(HookPreferences.KEY_WB_BLACKLIST_PACKAGES, "") }.getOrNull(),
        )
        whitelist = HookPreferences.parsePackageSet(
            runCatching { prefs?.getString(HookPreferences.KEY_WB_WHITELIST_PACKAGES, "") }.getOrNull(),
        )
    }

    fun isPackageAllowed(pkg: String?, isExplicitLauncherEntry: Boolean = false): Boolean {
        if (cleanedUp || !enabled) return true
        return when (filterMode) {
            HookPreferences.WB_FILTER_ALL -> true
            HookPreferences.WB_FILTER_BLACKLIST -> {
                if (isExplicitLauncherEntry && (pkg.isNullOrEmpty() || isLauncherOrSelf(pkg))) {
                    true
                } else if (pkg.isNullOrEmpty()) {
                    true
                } else {
                    pkg !in blacklist
                }
            }
            HookPreferences.WB_FILTER_WHITELIST -> {
                if (isExplicitLauncherEntry && (pkg.isNullOrEmpty() || isLauncherOrSelf(pkg))) {
                    true
                } else if (pkg.isNullOrEmpty()) {
                    false
                } else {
                    pkg in whitelist
                }
            }
            else -> true
        }
    }

    fun isForegroundAllowedInUi(context: Context?): Boolean {
        if (cleanedUp || !enabled || filterMode == HookPreferences.WB_FILTER_ALL) return true
        val topPkg = resolveTopForegroundPackage(context)
        return isPackageAllowed(topPkg, isExplicitLauncherEntry = false)
    }

    private fun isLauncherOrSelf(pkg: String): Boolean =
        pkg == FeatureRegistry.PKG_BBK_LAUNCHER ||
            pkg == FeatureRegistry.PKG_AOSP_LAUNCHER ||
            pkg == BuildConfig.APPLICATION_ID

    @Suppress("DEPRECATION")
    private fun resolveTopForegroundPackage(context: Context?): String? {
        if (context == null) return null
        return runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                ?: return@runCatching null
            val tasks = am.getRunningTasks(4) ?: return@runCatching null
            for (info in tasks) {
                val pkg = info.topActivity?.packageName ?: info.baseActivity?.packageName
                if (!pkg.isNullOrEmpty() && pkg != FeatureRegistry.PKG_SYSTEMUI) {
                    return@runCatching pkg
                }
            }
            null
        }.getOrNull()
    }

    private fun extractPackageFromTask(task: Any?): String? {
        if (task == null) return null
        val realPkg = runCatching {
            val f = findField(task.javaClass, "realActivity")
            (f?.get(task) as? ComponentName)?.packageName
        }.getOrNull()
        if (!realPkg.isNullOrEmpty()) return realPkg

        val topActPkg = runCatching {
            val m = task.javaClass.getMethod("topRunningActivity")
            val ar = m.invoke(task) ?: return@runCatching null
            val pkgField = findField(ar.javaClass, "packageName")
            pkgField?.get(ar) as? String
        }.getOrNull()
        if (!topActPkg.isNullOrEmpty()) return topActPkg

        return runCatching {
            val intentField = findField(task.javaClass, "intent")
            val intent = intentField?.get(task) as? Intent
            intent?.component?.packageName ?: intent?.`package`
        }.getOrNull()
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            runCatching {
                return cur.getDeclaredField(name).apply { isAccessible = true }
            }
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks.WB.Filter"
        private const val GESTURE_HELPER_CLASS =
            "com.android.wm.shell.vivomultitask.VivoMultiTaskGestureHelper"
        private const val ENTER_FROM_LAUNCHER = 8

        @Volatile
        private var activeUiHook: WorkbenchAppFilterHook? = null

        /** Called by [WorkbenchGestureEnterFallback] before triggering fallback gesture entry. */
        fun isUiForegroundAllowed(context: Context?): Boolean =
            activeUiHook?.isForegroundAllowedInUi(context) ?: true
    }
}
