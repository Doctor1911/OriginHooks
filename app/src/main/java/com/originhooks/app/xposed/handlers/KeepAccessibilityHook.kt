package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.util.concurrent.ConcurrentHashMap

/**
 * Feature #34 (system_server, Dual OriginOS 5 + OriginOS 6, zero su):
 * Keep Accessibility Services Permanently Enabled.
 *
 * On OriginOS, swiping an app away from Recents or background cleaning calls `forceStopPackage()`,
 * which triggers `AccessibilityManagerService.onPackagesForceStoppedLocked()` and strips the app
 * from `Settings.Secure.enabled_accessibility_services` (permanently disabling its Accessibility
 * permission).
 *
 * This hook:
 * 1. Filters protected packages out of `onPackagesForceStoppedLocked()` so their enabled state is
 *    never wiped on swipe-away / force-stop (while still allowing manual toggle-off in Settings
 *    and app uninstall via `onPackageRemovedLocked()`).
 * 2. Optionally auto-recovers & rebinds killed protected services after ~1.5s (clearing
 *    `mCrashedServices`, resetting `AccessibilityServiceInfo.crashed`, clearing `FLAG_STOPPED`,
 *    and calling `onUserStateChangedLocked`) with loop protection so services stay live.
 */
class KeepAccessibilityHook(
    private val module: XposedModule,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = true
    @Volatile private var autoRebind: Boolean = true
    @Volatile private var targetPackages: Set<String> = emptySet()

    @Volatile private var amsInstanceRef: WeakReference<Any>? = null

    // Per-package rebind throttle: pkg -> (windowStartMs, attemptCount)
    private val rebindThrottle = ConcurrentHashMap<String, Pair<Long, Int>>()
    private val pendingRebindKeys = ConcurrentHashMap.newKeySet<String>()

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        reloadConfig()
        val amsCls = runCatching { Class.forName(CLS_AMS, false, classLoader) }.getOrNull()
        val connCls = runCatching { Class.forName(CLS_CONN, false, classLoader) }.getOrNull()

        if (amsCls != null) {
            hookAmsConstructors(amsCls)
            hookOnPackagesForceStopped(amsCls)
        } else {
            module.log(Log.WARN, TAG, "AccessibilityManagerService not found")
        }

        if (connCls != null) {
            hookServiceBinderDied(connCls)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_KEEP_A11Y_ALL_APPS ||
            key == HookPreferences.KEY_KEEP_A11Y_PACKAGES ||
            key == HookPreferences.KEY_KEEP_A11Y_AUTO_REBIND
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_KEEP_A11Y_ALL_APPS, true)
        }.getOrDefault(true)
        autoRebind = runCatching {
            prefs.getBoolean(HookPreferences.KEY_KEEP_A11Y_AUTO_REBIND, true)
        }.getOrDefault(true)
        val raw = runCatching { prefs.getString(HookPreferences.KEY_KEEP_A11Y_PACKAGES, "") }.getOrNull()
        targetPackages = raw.orEmpty()
            .split(',', ';', '\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun shouldProtect(packageName: String?): Boolean {
        if (!enabled || packageName.isNullOrEmpty()) return false
        return allAppsMode || targetPackages.contains(packageName)
    }

    private fun hookAmsConstructors(amsCls: Class<*>) {
        for (ctor in amsCls.declaredConstructors) {
            runCatching {
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        chain.thisObject?.let { amsInstanceRef = WeakReference(it) }
                        res
                    }
            }
        }
    }

    private fun hookOnPackagesForceStopped(amsCls: Class<*>) {
        var count = 0
        for (m in amsCls.declaredMethods) {
            if (m.name != "onPackagesForceStoppedLocked") continue
            if (m.parameterCount < 2) continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val ams = chain.thisObject
                        if (ams != null) amsInstanceRef = WeakReference(ams)
                        if (!enabled) return@intercept chain.proceed()

                        @Suppress("UNCHECKED_CAST")
                        val packages = chain.args.getOrNull(0) as? Array<String>
                            ?: return@intercept chain.proceed()
                        val userState = chain.args.getOrNull(1)
                            ?: return@intercept chain.proceed()

                        val protectedPkgs = ArrayList<String>()
                        val unprotectedPkgs = ArrayList<String>()
                        for (pkg in packages) {
                            if (shouldProtect(pkg)) {
                                protectedPkgs.add(pkg)
                            } else {
                                unprotectedPkgs.add(pkg)
                            }
                        }

                        if (protectedPkgs.isEmpty()) {
                            return@intercept chain.proceed()
                        }

                        // Find any actually-enabled services belonging to the protected packages
                        val enabledCompsToRebind = findEnabledComponentsForPackages(userState, protectedPkgs.toSet())
                        if (enabledCompsToRebind.isNotEmpty()) {
                            module.log(
                                Log.INFO,
                                TAG,
                                "Preserved accessibility permission on force-stop for ${enabledCompsToRebind.map { it.packageName }.distinct()}",
                            )
                            if (autoRebind && ams != null) {
                                scheduleRebind(ams, userState, enabledCompsToRebind)
                            }
                        }

                        if (unprotectedPkgs.isEmpty()) {
                            return@intercept false
                        }

                        val patchedArgs = chain.args.toTypedArray()
                        patchedArgs[0] = unprotectedPkgs.toTypedArray()
                        chain.proceed(patchedArgs)
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked AccessibilityManagerService.onPackagesForceStoppedLocked ($count)")
        }
    }

    private fun hookServiceBinderDied(connCls: Class<*>) {
        val binderDied = runCatching { connCls.getDeclaredMethod("binderDied") }.getOrNull() ?: return
        runCatching {
            module.hook(binderDied)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    if (!enabled || !autoRebind) return@intercept res

                    val conn = chain.thisObject ?: return@intercept res
                    val comp = readField(conn, "mComponentName") as? ComponentName ?: return@intercept res
                    if (!shouldProtect(comp.packageName)) return@intercept res

                    val userStateRef = readField(conn, "mUserStateWeakReference") as? WeakReference<*>
                    val userState = userStateRef?.get() ?: return@intercept res
                    val ams = amsInstanceRef?.get() ?: findAmsFromSystemSupport(conn) ?: return@intercept res

                    val enabledSet = readField(userState, "mEnabledServices") as? Set<*>
                    if (enabledSet?.contains(comp) == true) {
                        scheduleRebind(ams, userState, listOf(comp))
                    }
                    res
                }
            module.log(Log.INFO, TAG, "Hooked AccessibilityServiceConnection.binderDied (auto-rebind)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Skip binderDied hook: ${err.message}")
        }
    }

    private fun findAmsFromSystemSupport(conn: Any): Any? {
        val support = readField(conn, "mSystemSupport") ?: return null
        return if (support.javaClass.name == CLS_AMS) {
            amsInstanceRef = WeakReference(support)
            support
        } else {
            null
        }
    }

    private fun findEnabledComponentsForPackages(userState: Any, pkgSet: Set<String>): List<ComponentName> {
        val result = ArrayList<ComponentName>()
        val enabledSet = readField(userState, "mEnabledServices") as? Iterable<*> ?: return result
        for (item in enabledSet) {
            val comp = item as? ComponentName ?: continue
            if (pkgSet.contains(comp.packageName)) {
                result.add(comp)
            }
        }
        return result
    }

    private fun scheduleRebind(ams: Any, userState: Any, comps: List<ComponentName>) {
        val handler = (readField(ams, "mMainHandler") as? Handler) ?: Handler(Looper.getMainLooper())
        val userId = (readField(userState, "mUserId") as? Int) ?: 0

        for (comp in comps) {
            val pkg = comp.packageName
            if (!allowRebindNow(pkg)) {
                module.log(Log.WARN, TAG, "Rebind throttled for $pkg (too many recent deaths)")
                continue
            }
            val key = "$userId:${comp.flattenToShortString()}"
            if (!pendingRebindKeys.add(key)) continue

            handler.postDelayed({
                pendingRebindKeys.remove(key)
                if (!enabled || !autoRebind || !shouldProtect(pkg)) return@postDelayed
                performRebind(ams, userState, comp, userId)
            }, REBIND_DELAY_MS)
        }
    }

    private fun allowRebindNow(pkg: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        val prev = rebindThrottle[pkg]
        if (prev == null || now - prev.first > THROTTLE_WINDOW_MS) {
            rebindThrottle[pkg] = now to 1
            return true
        }
        if (prev.second >= MAX_REBINDS_PER_WINDOW) {
            return false
        }
        rebindThrottle[pkg] = prev.first to (prev.second + 1)
        return true
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun performRebind(ams: Any, userState: Any, comp: ComponentName, userId: Int) {
        runCatching {
            val lock = readField(ams, "mLock") ?: ams
            synchronized(lock) {
                val enabledSet = readField(userState, "mEnabledServices") as? Set<*>
                // Respect manual toggle-off by user in Settings
                if (enabledSet == null || !enabledSet.contains(comp)) {
                    return@synchronized
                }

                // Skip if already connected/bound
                val boundServices = readField(userState, "mBoundServices") as? Iterable<*>
                val alreadyBound = boundServices?.any { svc ->
                    svc != null && readField(svc, "mComponentName") == comp
                } == true
                if (alreadyBound) return@synchronized

                // Clear crashed & binding flags so updateServicesLocked() can bind freshly
                (readField(userState, "mCrashedServices") as? MutableCollection<*>)?.remove(comp)
                (readField(userState, "mBindingServices") as? MutableCollection<*>)?.remove(comp)

                val installed = readField(userState, "mInstalledServices") as? Iterable<*>
                installed?.forEach { info ->
                    if (info != null) {
                        val infoComp = runCatching {
                            info.javaClass.getMethod("getComponentName").invoke(info) as? ComponentName
                        }.getOrNull()
                        if (infoComp == comp) {
                            runCatching {
                                info.javaClass.getField("crashed").setBoolean(info, false)
                            }
                        }
                    }
                }

                // Clear FLAG_STOPPED if forceStopPackage marked the package stopped so bindService succeeds
                runCatching {
                    val appGlobals = Class.forName("android.app.AppGlobals")
                    val ipm = appGlobals.getMethod("getPackageManager").invoke(null)
                    ipm?.javaClass?.getMethod(
                        "setPackageStoppedState",
                        String::class.java,
                        Boolean::class.javaPrimitiveType,
                        Int::class.javaPrimitiveType,
                    )?.invoke(ipm, comp.packageName, false, userId)
                }

                // Trigger standard AccessibilityManagerService rebind
                val onChanged = ams.javaClass.declaredMethods.firstOrNull {
                    it.name == "onUserStateChangedLocked" && it.parameterCount == 1
                }?.apply { isAccessible = true }
                if (onChanged != null) {
                    onChanged.invoke(ams, userState)
                    module.log(Log.INFO, TAG, "Auto-rebound accessibility service: ${comp.flattenToShortString()}")
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Auto-rebind failed for ${comp.flattenToShortString()}: ${err.message}")
        }
    }

    private fun readField(obj: Any?, name: String): Any? {
        if (obj == null) return null
        var c: Class<*>? = obj.javaClass
        while (c != null) {
            runCatching {
                return c.getDeclaredField(name).apply { isAccessible = true }.get(obj)
            }
            c = c.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/KeepA11y"
        private const val CLS_AMS = "com.android.server.accessibility.AccessibilityManagerService"
        private const val CLS_CONN = "com.android.server.accessibility.AccessibilityServiceConnection"
        private const val REBIND_DELAY_MS = 1500L
        private const val THROTTLE_WINDOW_MS = 60_000L
        private const val MAX_REBINDS_PER_WINDOW = 5
    }
}
