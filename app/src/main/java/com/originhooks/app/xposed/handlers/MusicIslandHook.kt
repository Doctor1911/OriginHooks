package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindClass
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.ClassMatcher
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.result.MethodData
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Feature #24 (com.vivo.musicwidgetmix side, OriginOS 5 + OriginOS 6 + OriginOS 7):
 * Unlocks third-party music & media players on Vivo's native Music Atomic Island
 * (inspired by NeOrigin's MusicIslandHook, upgraded with DexKit obfuscation-proof discovery
 * and OriginOS 7 AppDetailSettingsManager support so it survives ProGuard shifts across OS 5/6/7).
 */
class MusicIslandHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var musicEnabled: Boolean = true
    @Volatile private var lockscreenEnabled: Boolean = true
    @Volatile private var allAppsMode: Boolean = false
    @Volatile private var userSelectedPackages: Set<String> = emptySet()
    @Volatile private var musicBlacklist: Set<String> = emptySet()

    private val dynamicDiscoveredPackages: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val hookedClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    @Volatile private var mainAppClass: Class<*>? = null
    @Volatile private var whitelistSingletonClass: Class<*>? = null
    @Volatile private var corpControllerClass: Class<*>? = null
    @Volatile private var mainAppInstance: Any? = null

    /**
     * Vivo Tool-style dynamic whitelist wrapper: preserves all original items for UI iteration
     * while reporting `contains(pkg) == true` for every non-ignored app whenever Music Island is
     * enabled (and falling back cleanly to `super.contains` if disabled via Hot Reload).
     */
    private inner class AcceptAllMusicList(
        backing: List<String>,
    ) : ArrayList<String>(backing) {
        override fun contains(element: String): Boolean {
            if (isActive()) {
                return element.isNotEmpty() && !isIgnoredPackage(element) && !isBlockedByPin(element)
            }
            return super.contains(element)
        }
    }

    private val hookedMethods: MutableSet<Method> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val deoptimizedMethods: MutableSet<Method> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val listenerWrappers: MutableMap<MediaSessionManager.OnActiveSessionsChangedListener, MediaSessionManager.OnActiveSessionsChangedListener> =
        Collections.synchronizedMap(WeakHashMap())
    private val capturedSessionListeners: MutableList<WeakReference<MediaSessionManager.OnActiveSessionsChangedListener>> =
        Collections.synchronizedList(ArrayList())
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var pinReceiver: BroadcastReceiver? = null
    @Volatile private var pinReceiverCtx: Context? = null
    @Volatile private var capturedListenerComponent: ComponentName? = null
    @Volatile private var musicWidgetMixServiceRef: WeakReference<Any>? = null
    @Volatile private var switchMusicControllerMethod: java.lang.reflect.Method? = null
    @Volatile private var sourceChangeEventClass: Class<*>? = null
    @Volatile private var eventBusGetDefaultMethod: java.lang.reflect.Method? = null
    @Volatile private var eventBusPostMethod: java.lang.reflect.Method? = null
    @Volatile private var islandNotifMgrClass: Class<*>? = null
    @Volatile private var islandNotifMgrRef: WeakReference<Any>? = null
    @Volatile private var islandNotifMgrCancelMethod: java.lang.reflect.Method? = null
    @Volatile private var cancellingIdle: Boolean = false
    @Volatile private var forcePlayStateForSwitchPkg: String? = null
    @Volatile private var forcePlayStateUntilMs: Long = 0L
    @Volatile private var pinSwapInFlightPkg: String? = null
    @Volatile private var pendingIdleCancelRunnable: Runnable? = null
    private val bypassSessionPinFilter = ThreadLocal<Boolean>()
    @Volatile var onPinChanged: (() -> Unit)? = null

    fun install(classLoader: ClassLoader, appInfo: ApplicationInfo?) {
        if (!hookedClassLoaders.add(classLoader)) return
        reloadConfig()
        hookMediaSessionManager()
        ensurePinReceiverRegistered()
        hookMusicListUtils(classLoader)
        hookMainApplication(classLoader)
        installViaDexKit(classLoader, appInfo?.sourceDir, spsMode = false)
    }

    /**
     * Lightweight hook for `com.vivo.sps` when it dynamically loads `com.vivo.musicwidgetmix`
     * (`ResidentManager`), so killed `musicwidgetmix` still wakes up for third-party players.
     */
    fun installSpsPlugin(classLoader: ClassLoader, dexPath: String?) {
        if (!hookedClassLoaders.add(classLoader)) return
        reloadConfig()
        ensurePinReceiverRegistered()
        hookMusicListUtils(classLoader)
        installViaDexKit(classLoader, dexPath, spsMode = true)
    }

    fun cleanupForHotReload() {
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        pinReceiver?.let { r ->
            runCatching { pinReceiverCtx?.unregisterReceiver(r) }
        }
        pinReceiver = null
        pinReceiverCtx = null
        capturedListenerComponent = null
        musicWidgetMixServiceRef = null
        switchMusicControllerMethod = null
        sourceChangeEventClass = null
        eventBusGetDefaultMethod = null
        eventBusPostMethod = null
        islandNotifMgrClass = null
        islandNotifMgrRef = null
        islandNotifMgrCancelMethod = null
        cancellingIdle = false
        forcePlayStateForSwitchPkg = null
        forcePlayStateUntilMs = 0L
        pinSwapInFlightPkg = null
        pendingIdleCancelRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingIdleCancelRunnable = null
        pinnedMediaPkg = null
        capturedSessionListeners.clear()
        listenerWrappers.clear()
        onPinChanged = null
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_ISLAND_ALL_MODE ||
            key == HookPreferences.KEY_ISLAND_APP_LIST ||
            key == HookPreferences.KEY_ISLAND_MUSIC_ENABLED ||
            key == HookPreferences.KEY_ISLAND_MUSIC_LOCKSCREEN ||
            key == HookPreferences.KEY_ISLAND_MUSIC_BLACKLIST
        ) {
            reloadConfig()
            mainAppClass?.let { injectIntoMainApplicationLists(it) }
            whitelistSingletonClass?.let { injectIntoSingleton(it) }
            mainAppInstance?.let { clearNegativeUidCache(it, null) }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        musicEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_MUSIC_ENABLED, true)
        }.getOrDefault(true)
        lockscreenEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_MUSIC_LOCKSCREEN, true)
        }.getOrDefault(true)
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_ALL_MODE, false)
        }.getOrDefault(false)
        userSelectedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_APP_LIST, "") }.getOrNull(),
        )
        musicBlacklist = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_MUSIC_BLACKLIST, "") }.getOrNull(),
        )
    }

    private fun isActive(): Boolean = enabled && musicEnabled

    private fun currentInjectPackages(): Set<String> {
        val out = LinkedHashSet<String>()
        out.addAll(DEFAULT_MUSIC_PLAYERS)
        out.addAll(userSelectedPackages)
        out.addAll(dynamicDiscoveredPackages)
        out.removeAll { isIgnoredPackage(it) }
        return out
    }

    private fun isIgnoredPackage(pkg: String): Boolean {
        val basePkg = pkg.substringBefore(':')
        return basePkg in EXCLUDED_PACKAGES ||
            basePkg in musicBlacklist ||
            basePkg.startsWith("com.android.internal")
    }

    private fun isBlockedByPin(pkg: String?): Boolean {
        val pinned = pinnedMediaPkg?.takeIf { it.isNotEmpty() } ?: return false
        if (pkg.isNullOrBlank()) return false
        val basePkg = pkg.substringBefore(':')
        if (basePkg == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET) return false
        return !basePkg.equals(pinned, ignoreCase = true)
    }

    private fun isAllowedMusicPackage(ctx: Context?, pkg: String?): Boolean {
        if (!isActive() || pkg.isNullOrBlank()) return false
        val basePkg = pkg.substringBefore(':')
        if (isIgnoredPackage(basePkg)) return false
        if (isBlockedByPin(basePkg)) return false
        // Vivo Tool strategy: allow all non-ignored media/audio apps on Origin Island
        // (system/call/internal packages are excluded by isIgnoredPackage).
        if (basePkg !in FIRST_PARTY_ALREADY_SUPPORTED) {
            dynamicDiscoveredPackages.add(basePkg)
        }
        return true
    }

    private fun openDexKitBridge(cl: ClassLoader, apkPath: String?): DexKitBridge? {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            if (baseDexCls.isInstance(cl)) {
                return DexKitBridge.create(cl, true)
            }
        }
        if (!apkPath.isNullOrBlank()) {
            return runCatching { DexKitBridge.create(apkPath) }.getOrNull()
        }
        return null
    }

    private fun deoptimizeCallers(cl: ClassLoader, targetMethods: Collection<MethodData>) {
        val targetDescs = targetMethods.mapTo(HashSet()) { it.descriptor }
        val seenCallerDescs = HashSet<String>()
        var count = 0
        for (target in targetMethods) {
            val callers = runCatching { target.callers }.getOrNull() ?: continue
            for (caller in callers) {
                val desc = caller.descriptor
                if (desc in targetDescs || !seenCallerDescs.add(desc)) continue
                val name = caller.name
                if (name == "<init>" || name == "<clinit>") continue
                val mods = caller.modifiers
                if (Modifier.isAbstract(mods) || Modifier.isNative(mods)) continue
                runCatching {
                    val m = caller.getMethodInstance(cl)
                    if (deoptimizedMethods.add(m)) {
                        module.deoptimize(m)
                        count++
                    }
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Deoptimized $count ART caller methods for Music Island hooks")
        }
    }

    /**
     * Vivo Tool 1.1.0 graph-based DexKit discovery for Origin Player (dual OriginOS 5 & 6):
     * 1. Finds the 2 static `boolean(Context, String)` admission predicates (`resident_music_app_white_list`
     *    and its sibling calling `defaultAudioList`).
     * 2. Finds the 5 `List<String>` whitelist getters (`defaultAudioList`, `defaultIslandList` via
     *    `IslandNotificationManager`, `defaultWidgetList`, `cooperatingPlayersList`, `lock_music_app_white_list`).
     * 3. Wraps every returned `List` in `AcceptAllMusicList` (so `.contains(anyApp)` is `true` for all
     *    non-ignored players) and calls `module.deoptimize()` on EVERY caller so ART cannot inline away
     *    1-line getters like `t3.v.c()` / `t3.v.d()` / `t3.v.b()`!
     */
    private fun installVivoToolWhitelistGraph(bridge: DexKitBridge, cl: ClassLoader): List<MethodData> {
        val allHookedData = ArrayList<MethodData>()

        // 1. resident audio whitelist: static boolean (Context, String) using "resident_music_app_white_list"
        val residentPred = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .returnType(Boolean::class.javaPrimitiveType!!)
                    .paramTypes(Context::class.java, String::class.java)
                    .usingStrings(listOf("resident_music_app_white_list")),
            ),
        ).firstOrNull { Modifier.isStatic(it.modifiers) } ?: return allHookedData

        fun findZeroArgListInvoke(parent: MethodData, ownerClass: String?): MethodData? {
            return runCatching { parent.invokes }.getOrNull()?.firstOrNull { inv ->
                inv.name != "<init>" &&
                    inv.name != "<clinit>" &&
                    !Modifier.isStatic(inv.modifiers) &&
                    inv.paramCount == 0 &&
                    inv.returnTypeName == "java.util.List" &&
                    (ownerClass == null || inv.declaredClassName == ownerClass)
            }
        }

        // 2. default audio list (OS 5/6: instance 0-arg t3.v.d() / t4.m0.d(); OS 7: static MusicListUtils.s())
        val defaultAudioList = findZeroArgListInvoke(residentPred, null)
        val staticDefaultAudioList = if (defaultAudioList == null) {
            runCatching { residentPred.invokes }.getOrNull()?.firstOrNull { inv ->
                Modifier.isStatic(inv.modifiers) &&
                    inv.paramCount == 0 &&
                    inv.returnTypeName == "java.util.List" &&
                    inv.declaredClassName == "com.vivo.musicwidgetmix.utils.MusicListUtils"
            }
        } else {
            null
        }
        val wlClassName = defaultAudioList?.declaredClassName
        if (wlClassName != null) {
            runCatching { whitelistSingletonClass = Class.forName(wlClassName, false, cl) }
        }

        // 3. audio stream admission predicate: sibling static boolean(Context, String) in same class invoking
        //    defaultAudioList (OS 5/6) or MusicListUtils.s() (OS 7 AppUtils.d0)
        val audioListRef = defaultAudioList ?: staticDefaultAudioList
        val audioStreamPred = if (audioListRef != null) {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(residentPred.declaredClassName)
                        .returnType(Boolean::class.javaPrimitiveType!!)
                        .paramTypes(Context::class.java, String::class.java),
                ),
            ).firstOrNull { md ->
                md.descriptor != residentPred.descriptor &&
                    Modifier.isStatic(md.modifiers) &&
                    runCatching { md.invokes }.getOrNull()?.any { it.descriptor == audioListRef.descriptor } == true
            }
        } else {
            null
        }

        // 4. default island list (OS 5/6: t3.v.c() / t4.m0.c() via IslandNotificationManager.updatePackageName;
        //    OS 7 uses AppDetailSettingsManager.isIslandOn() instead, handled separately below)
        val islandPkgUpdate = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .returnType(Void.TYPE)
                    .paramTypes(String::class.java)
                    .usingStrings(listOf("IslandNotificationManager", "updatePackageName not in whitelist")),
            ),
        ).firstOrNull() ?: bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .returnType(Void.TYPE)
                    .paramTypes(String::class.java)
                    .usingStrings(listOf("updatePackageName not in whitelist")),
            ),
        ).firstOrNull() ?: bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .returnType(Void.TYPE)
                    .paramTypes(String::class.java)
                    .usingStrings(listOf("IslandNotificationManager", "updatePackageName pkgName = ")),
            ),
        ).firstOrNull()
        val defaultIslandList = islandPkgUpdate?.let { findZeroArgListInvoke(it, wlClassName) }

        // 5. cooperating players list (List(Context) in AppUtils invoking any 0-arg List getter on wlClassName)
        val cooperatingPlayersList = if (wlClassName != null) {
            bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .declaredClass(residentPred.declaredClassName)
                        .returnType("java.util.List")
                        .paramTypes(Context::class.java),
                ),
            ).firstOrNull { md ->
                findZeroArgListInvoke(md, wlClassName) != null
            }
        } else {
            null
        }
        val defaultWidgetList = cooperatingPlayersList?.let { findZeroArgListInvoke(it, wlClassName) }

        // 6. lock-screen players list (List(Context) in AppUtils using "lock_music_app_white_list")
        val lockScreenPlayersList = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .declaredClass(residentPred.declaredClassName)
                    .returnType("java.util.List")
                    .paramTypes(Context::class.java)
                    .usingStrings(listOf("lock_music_app_white_list")),
            ),
        ).firstOrNull()

        val predicates = listOfNotNull(residentPred, audioStreamPred)
        val listGetters = listOfNotNull(
            defaultAudioList,
            staticDefaultAudioList,
            defaultIslandList,
            defaultWidgetList,
            cooperatingPlayersList,
            lockScreenPlayersList,
        ).distinctBy { it.descriptor }

        for (md in predicates) {
            runCatching {
                hookWhitelistCheckMethod(md.getMethodInstance(cl))
                allHookedData.add(md)
            }
        }
        for (md in listGetters) {
            runCatching {
                val isLockList = lockScreenPlayersList != null && md.descriptor == lockScreenPlayersList.descriptor
                val isStaticMusicList = staticDefaultAudioList != null && md.descriptor == staticDefaultAudioList.descriptor
                hookAcceptAllListGetter(
                    md.getMethodInstance(cl),
                    requireLockscreen = isLockList,
                    injectPackages = isStaticMusicList,
                )
                allHookedData.add(md)
            }
        }
        module.log(
            Log.INFO,
            TAG,
            "VivoTool graph hooked ${predicates.size} predicates + ${listGetters.size} list getters (wl=$wlClassName)",
        )
        return allHookedData
    }

    /**
     * OriginOS 7 (`VivoMusicWidgetMix v17.x`): Vivo replaced static whitelist checks in
     * `IslandNotificationManager`, `MainApplication`, `ResidentManager`, `KeyguardMusicRemoteManager`,
     * and `MusicPlayPanel` with `com.vivo.musicwidgetmix.utils.AppDetailSettingsManager`.
     *
     * For untouched 3rd-party apps (DB row absent / `-1`), `isIslandOn()` and `getShowInPlayer()`
     * fall back to `g(String)` (default island whitelist) and `h(Context, String)` (default
     * show-in-player whitelist). Hooking both default predicates (and honoring `lockscreenEnabled`
     * in `isLockScreenOn()`) unlocks all allowed 3rd-party players while still respecting Vivo's
     * global switches and explicit per-app user overrides.
     */
    private fun hookAppDetailSettingsManager(bridge: DexKitBridge, cl: ClassLoader): List<MethodData> {
        val mgrClsName = "com.vivo.musicwidgetmix.utils.AppDetailSettingsManager"
        val mgrCls = runCatching { Class.forName(mgrClsName, false, cl) }.getOrNull() ?: return emptyList()
        val hookedData = ArrayList<MethodData>()
        var hookedCount = 0

        // 1. Default island predicate: non-static boolean(String) (e.g. g(String) calling v0.c().d().contains(pkg))
        val defaultIslandData = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .declaredClass(mgrClsName)
                    .returnType(Boolean::class.javaPrimitiveType!!)
                    .paramTypes(String::class.java),
            ),
        ).filter { !Modifier.isStatic(it.modifiers) }
        for (md in defaultIslandData) {
            runCatching {
                val m = md.getMethodInstance(cl)
                if (!hookedMethods.add(m)) return@runCatching
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val pkg = chain.getArg(0) as? String
                        if (isAllowedMusicPackage(null, pkg)) {
                            return@intercept true
                        }
                        chain.proceed()
                    }
                hookedData.add(md)
                hookedCount++
            }
        }

        // 2. Default show_in_player predicate: non-static boolean(Context, String) invoked by getShowInPlayer()
        val getShowInPlayerData = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .declaredClass(mgrClsName)
                    .returnType(Boolean::class.javaPrimitiveType!!)
                    .paramTypes(Context::class.java, String::class.java)
                    .usingStrings(listOf("getShowInPlayer pkg=")),
            ),
        ).firstOrNull()
        val defaultShowInPlayerData = getShowInPlayerData?.let { parent ->
            runCatching { parent.invokes }.getOrNull()?.firstOrNull { inv ->
                inv.declaredClassName == mgrClsName &&
                    inv.descriptor != parent.descriptor &&
                    !Modifier.isStatic(inv.modifiers) &&
                    inv.returnTypeName == "boolean" &&
                    inv.paramTypeNames == listOf(Context::class.java.name, String::class.java.name)
            }
        } ?: bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .declaredClass(mgrClsName)
                    .returnType(Boolean::class.javaPrimitiveType!!)
                    .paramTypes(Context::class.java, String::class.java),
            ),
        ).firstOrNull { md ->
            !Modifier.isStatic(md.modifiers) &&
                runCatching { md.invokes }.getOrNull()?.any { inv ->
                    Modifier.isStatic(inv.modifiers) &&
                        inv.declaredClassName.startsWith("com.vivo.musicwidgetmix.utils.") &&
                        inv.declaredClassName != mgrClsName &&
                        inv.returnTypeName == "boolean" &&
                        inv.paramTypeNames == listOf(Context::class.java.name, String::class.java.name)
                } == true
        }
        if (defaultShowInPlayerData != null) {
            runCatching {
                val m = defaultShowInPlayerData.getMethodInstance(cl)
                if (hookedMethods.add(m)) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val ctx = chain.getArg(0) as? Context
                            val pkg = chain.getArg(1) as? String
                            if (isAllowedMusicPackage(ctx, pkg)) {
                                return@intercept true
                            }
                            chain.proceed()
                        }
                    hookedData.add(defaultShowInPlayerData)
                    hookedCount++
                }
            }
        }

        // 3. Respect OriginHooks lockscreenEnabled toggle inside isLockScreenOn(Context, String)
        val isLockScreenOnData = bridge.findMethod(
            FindMethod.create().matcher(
                MethodMatcher.create()
                    .declaredClass(mgrClsName)
                    .returnType(Boolean::class.javaPrimitiveType!!)
                    .paramTypes(Context::class.java, String::class.java)
                    .usingStrings(listOf("isLockScreenOn pkg=")),
            ),
        ).firstOrNull()
        if (isLockScreenOnData != null) {
            runCatching {
                val m = isLockScreenOnData.getMethodInstance(cl)
                if (hookedMethods.add(m)) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val ctx = chain.getArg(0) as? Context
                            val pkg = chain.getArg(1) as? String
                            if (isActive() &&
                                !lockscreenEnabled &&
                                !pkg.isNullOrEmpty() &&
                                pkg.substringBefore(':') !in FIRST_PARTY_ALREADY_SUPPORTED &&
                                isAllowedMusicPackage(ctx, pkg)
                            ) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    hookedData.add(isLockScreenOnData)
                    hookedCount++
                }
            }
        }

        if (hookedCount > 0) {
            module.log(Log.INFO, TAG, "Hooked OS7 ${mgrCls.simpleName} ($hookedCount methods)")
        }
        return hookedData
    }

    private fun hookAcceptAllListGetter(
        m: Method,
        requireLockscreen: Boolean = false,
        injectPackages: Boolean = false,
    ) {
        if (!hookedMethods.add(m)) return
        m.isAccessible = true
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val res = chain.proceed()
                if (isActive() && (!requireLockscreen || lockscreenEnabled) && res is List<*> && res !is AcceptAllMusicList) {
                    @Suppress("UNCHECKED_CAST")
                    val wrapped = AcceptAllMusicList(res as List<String>)
                    if (injectPackages) {
                        ensurePackagesInList(wrapped)
                    }
                    return@intercept wrapped
                }
                res
            }
        module.log(Log.INFO, TAG, "Hooked AcceptAll list getter ${m.declaringClass.name}.${m.name}")
    }

    private fun installViaDexKit(cl: ClassLoader, apkPath: String?, spsMode: Boolean) {
        val libLoaded = runCatching { System.loadLibrary("dexkit") }.isSuccess
        if (!libLoaded) {
            module.log(Log.WARN, TAG, "DexKit native library unavailable; falling back to known names")
            installFallbackByKnownNames(cl)
            return
        }

        runCatching {
            val bridge = openDexKitBridge(cl, apkPath)
            if (bridge == null) {
                installFallbackByKnownNames(cl)
                return
            }
            bridge.use { bridge ->
                val toDeoptimize = ArrayList<MethodData>()

                // 0. Vivo Tool 1.1.0 exact graph discovery (predicates + AcceptAllMusicList + caller deoptimize)
                toDeoptimize.addAll(installVivoToolWhitelistGraph(bridge, cl))

                // 0b. OriginOS 7 AppDetailSettingsManager (per-app island & show_in_player defaults)
                toDeoptimize.addAll(hookAppDetailSettingsManager(bridge, cl))

                // 1. Whitelist Singleton (t3.v on OS 5 / t4.m0 on OS 6)
                val singletonCandidates = (
                    bridge.findClass(
                        FindClass.create().matcher(
                            ClassMatcher.create().usingStrings(
                                listOf("com.android.bbkmusic", "com.tencent.qqmusic", "com.netease.cloudmusic", "com.vivo.carlauncher"),
                            ),
                        ),
                    ) + bridge.findClass(
                        FindClass.create().matcher(
                            ClassMatcher.create().usingStrings(
                                listOf("com.android.bbkmusic", "com.tencent.qqmusic", "com.netease.cloudmusic"),
                            ),
                        ),
                    )
                    ).distinctBy { it.name }
                // Prefer the candidate whose singleton instance actually holds a music whitelist
                // list; DexKit string matches alone can pick an unrelated View class referencing the same strings.
                val singletonClsData = singletonCandidates.firstOrNull { cd ->
                    runCatching {
                        val candCls = Class.forName(cd.name, false, cl)
                        val getter = candCls.declaredMethods.firstOrNull {
                            Modifier.isStatic(it.modifiers) &&
                                it.parameterCount == 0 &&
                                it.returnType == candCls
                        } ?: return@runCatching false
                        getter.isAccessible = true
                        val inst = getter.invoke(null) ?: return@runCatching false
                        collectAllFields(candCls).any { f ->
                            !Modifier.isStatic(f.modifiers) &&
                                List::class.java.isAssignableFrom(f.type) &&
                                runCatching {
                                    f.isAccessible = true
                                    (f.get(inst) as? List<*>)?.let { isMusicWhitelist(it) } == true
                                }.getOrDefault(false)
                        }
                    }.getOrDefault(false)
                } ?: singletonCandidates.firstOrNull { cd ->
                    !cd.name.startsWith("com.vivo.musicwidgetmix.") &&
                        !cd.name.contains("MainApplication") &&
                        !cd.name.contains("Service")
                } ?: singletonCandidates.firstOrNull()
                if (singletonClsData != null) {
                    runCatching {
                        val cls = Class.forName(singletonClsData.name, false, cl)
                        whitelistSingletonClass = cls
                        hookWhitelistSingleton(cls)
                        singletonClsData.methods
                            .filter { it.returnTypeName == "java.util.List" && it.paramCount == 0 }
                            .forEach { toDeoptimize.add(it) }
                    }
                }

                // 1b. IslandNotificationManager (OS 5 t3.a / OS 6 t4.e / OS 7 x7.t subclass of x7.a)
                val islandNotifMgrData = bridge.findClass(
                    FindClass.create().matcher(
                        ClassMatcher.create().usingStrings(
                            listOf("IslandNotificationManager", "updatePackageName not in whitelist"),
                        ),
                    ),
                ).firstOrNull { !it.name.contains('$') } ?: bridge.findClass(
                    FindClass.create().matcher(
                        ClassMatcher.create().usingStrings(
                            listOf("IslandNotificationManager", "updatePackageName pkgName = "),
                        ),
                    ),
                ).firstOrNull { !it.name.contains('$') } ?: bridge.findClass(
                    FindClass.create().matcher(
                        ClassMatcher.create().usingStrings(
                            listOf("IslandNotificationManager", "updatePackageName show in island off"),
                        ),
                    ),
                ).firstOrNull { !it.name.contains('$') }
                if (islandNotifMgrData != null) {
                    runCatching {
                        val cls = Class.forName(islandNotifMgrData.name, false, cl)
                        hookIslandNotificationManager(cls)
                    }
                }

                // 1c. CommonUtils (utils.u — MediaController & playState lookup via MediaSessionManager)
                val commonUtilsData = bridge.findClass(
                    FindClass.create()
                        .matcher(
                            ClassMatcher.create().usingStrings(
                                listOf("CommonUtils", "getMediaSessionPlayState"),
                            ),
                        ),
                ).firstOrNull { !it.name.contains('$') }
                if (commonUtilsData != null) {
                    runCatching {
                        val cls = Class.forName(commonUtilsData.name, false, cl)
                        hookCommonUtils(cls)
                    }
                }

                // 2. MainApplication whitelist & framework_support_list init methods
                if (!spsMode) {
                    val initWhiteListMethods = bridge.findMethod(
                        FindMethod.create()
                            .searchPackages(listOf("com.vivo.musicwidgetmix"))
                            .matcher(
                                MethodMatcher.create()
                                    .declaredClass("com.vivo.musicwidgetmix.MainApplication")
                                    .usingStrings(listOf("initWhiteList size:")),
                            ),
                    )
                    val frameworkSupportMethods = bridge.findMethod(
                        FindMethod.create()
                            .searchPackages(listOf("com.vivo.musicwidgetmix"))
                            .matcher(
                                MethodMatcher.create()
                                    .declaredClass("com.vivo.musicwidgetmix.MainApplication")
                                    .usingStrings(listOf("frameworkSupporWhitetList:")),
                            ),
                    )
                    (initWhiteListMethods + frameworkSupportMethods)
                        .distinctBy { "${it.declaredClassName}.${it.name}:${it.paramTypeNames.joinToString(",")}" }
                        .forEach { md ->
                            runCatching {
                                val m = md.getMethodInstance(cl)
                                m.isAccessible = true
                                module.hook(m)
                                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                    .intercept { chain ->
                                        val res = chain.proceed()
                                        if (isActive()) {
                                            mainAppClass?.let { injectIntoMainApplicationLists(it) }
                                        }
                                        res
                                    }
                                module.log(Log.INFO, TAG, "Hooked MainApplication list init: ${m.name}")
                            }
                        }
                }

                // 3. Utils whitelist checks: boolean (Context, String) using "resident_music_app_white_list"
                val utilCheckMethods = bridge.findMethod(
                    FindMethod.create()
                        .matcher(
                            MethodMatcher.create()
                                .returnType(Boolean::class.javaPrimitiveType!!)
                                .paramTypes(Context::class.java, String::class.java)
                                .usingStrings(listOf("resident_music_app_white_list")),
                        ),
                )
                utilCheckMethods.forEach { md ->
                    runCatching {
                        val m = md.getMethodInstance(cl)
                        hookWhitelistCheckMethod(m)
                        toDeoptimize.add(md)
                        // Also hook sibling static boolean(Context, String) whitelist checks in same class
                        // that read MainApplication whitelist / singleton (e.g. Z(Context, String))
                        val declCls = m.declaringClass
                        bridge.findMethod(
                            FindMethod.create()
                                .matcher(
                                    MethodMatcher.create()
                                        .declaredClass(declCls.name)
                                        .returnType(Boolean::class.javaPrimitiveType!!)
                                        .paramTypes(Context::class.java, String::class.java),
                                ),
                        ).forEach { sibling ->
                            if (sibling.name != m.name && singletonClsData != null) {
                                val callsSingleton = sibling.invokes.any { it.declaredClassName == singletonClsData.name }
                                if (callsSingleton) {
                                    runCatching {
                                        hookWhitelistCheckMethod(sibling.getMethodInstance(cl))
                                        toDeoptimize.add(sibling)
                                    }
                                }
                            }
                        }
                        // Also hook static List(Context) whitelist getters in same class (e.g. t(Context), s(Context), H(Context))
                        declCls.declaredMethods
                            .filter {
                                Modifier.isStatic(it.modifiers) &&
                                    it.parameterCount == 1 &&
                                    it.parameterTypes[0] == Context::class.java &&
                                    List::class.java.isAssignableFrom(it.returnType)
                            }
                            .forEach { listMethod ->
                                if (!hookedMethods.add(listMethod)) return@forEach
                                runCatching {
                                    listMethod.isAccessible = true
                                    module.hook(listMethod)
                                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                        .intercept { chain ->
                                            val res = chain.proceed()
                                            if (isActive() && res is List<*> && res !is AcceptAllMusicList && isMusicWhitelist(res)) {
                                                @Suppress("UNCHECKED_CAST")
                                                return@intercept AcceptAllMusicList(res as List<String>)
                                            }
                                            res
                                        }
                                }
                            }
                    }
                }

                // 3b. CRITICAL: AppUtils version/support check (utils.d.e(Context, String))!
                // Without this, utils.d.b(Context) puts pkg -> false into MainApplication.f9355d0,
                // causing MusicWidgetMixService.l0(pkg) to abort controller creation!
                val versionSupportMethods = bridge.findMethod(
                    FindMethod.create()
                        .matcher(
                            MethodMatcher.create()
                                .returnType(Boolean::class.javaPrimitiveType!!)
                                .paramTypes(Context::class.java, String::class.java)
                                .usingStrings(listOf("9.3.7.0", "com.spotify.music")),
                        ),
                ).ifEmpty {
                    bridge.findMethod(
                        FindMethod.create()
                            .matcher(
                                MethodMatcher.create()
                                    .returnType(Boolean::class.javaPrimitiveType!!)
                                    .paramTypes(Context::class.java, String::class.java)
                                    .usingStrings(listOf("9.3.7.0")),
                            ),
                    )
                }
                versionSupportMethods.forEach { md ->
                    runCatching {
                        val m = md.getMethodInstance(cl)
                        hookWhitelistCheckMethod(m)
                        toDeoptimize.add(md)
                    }
                }

                // 3c. CRITICAL: AppUtils supportMap builder (utils.d.b(Context) -> HashMap<String, Boolean>)
                val supportMapMethods = bridge.findMethod(
                    FindMethod.create()
                        .matcher(
                            MethodMatcher.create()
                                .paramTypes(Context::class.java)
                                .usingStrings(listOf("supportMapList:")),
                        ),
                )
                supportMapMethods.forEach { md ->
                    runCatching {
                        val m = md.getMethodInstance(cl)
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (isActive() && res is MutableMap<*, *>) {
                                    @Suppress("UNCHECKED_CAST")
                                    val map = res as MutableMap<String, Any>
                                    for (pkg in currentInjectPackages()) {
                                        map[pkg] = java.lang.Boolean.TRUE
                                    }
                                    // The builder may return a copy while callers read
                                    // MainApplication's static map directly — inject there too.
                                    mainAppClass?.let { injectIntoMainApplicationLists(it) }
                                }
                                res
                            }
                        module.log(Log.INFO, TAG, "Hooked support map builder ${m.declaringClass.name}.${m.name}")
                    }
                }

                // 3d. CRITICAL: AudioFeatureCallback.onCallback (MainApplication & ResidentManager)
                // Prevents negative UID cache (f9374i / mUidList) from permanently ignoring allowed apps!
                // Note: OS 7 changed log string to ", isWhiteList:", so match on "TrackState:" directly.
                val audioCbMethods = bridge.findMethod(
                    FindMethod.create()
                        .searchPackages(listOf("com.vivo.musicwidgetmix"))
                        .matcher(
                            MethodMatcher.create()
                                .name("onCallback")
                                .paramTypes(String::class.java, Any::class.java)
                                .usingStrings(listOf("TrackState:")),
                        ),
                )
                audioCbMethods.forEach { md ->
                    runCatching {
                        val m = md.getMethodInstance(cl)
                        hookAudioFeatureCallback(m)
                    }
                }

                if (spsMode) {
                    deoptimizeCallers(cl, toDeoptimize)
                    return@use
                }

                // 4. CorporationMsController (com.vivo.musicwidgetmix.controller.o0 on OS 6,
                //    R8-flattened p3.d0 on OS 5 Origin Player 5.2.0.6 — NEVER restrict searchPackages!)
                val corpClsData = bridge.findClass(
                    FindClass.create()
                        .matcher(
                            ClassMatcher.create().usingStrings(listOf("CorporationMsController")),
                        ),
                ).firstOrNull { !it.name.contains('$') }
                if (corpClsData != null) {
                    runCatching {
                        val cls = Class.forName(corpClsData.name, false, cl)
                        corpControllerClass = cls
                        hookCorporationMsController(cls)
                    }
                }

                // 5. Controller Factory (com.vivo.musicwidgetmix.controller.c3.a on OS 6,
                //    R8-flattened p3.j2.a on OS 5 Origin Player 5.2.0.6)
                val factoryMethodData = bridge.findMethod(
                    FindMethod.create()
                        .matcher(
                            MethodMatcher.create()
                                .usingStrings(listOf("tv.danmaku.bili"))
                                .paramCount(4),
                        ),
                ).firstOrNull { md ->
                    val params = md.paramTypeNames
                    params.size == 4 &&
                        params[0] == Context::class.java.name &&
                        params[1] == "int" &&
                        params[2] == String::class.java.name
                }
                if (factoryMethodData != null) {
                    runCatching {
                        val factoryMethod = factoryMethodData.getMethodInstance(cl)
                        hookControllerFactory(factoryMethod)
                        toDeoptimize.add(factoryMethodData)
                    }
                }

                // 6. MusicWidgetMixService thirdPlayState fix + pin-switch hook
                val serviceStateMethods = bridge.findMethod(
                    FindMethod.create()
                        .matcher(
                            MethodMatcher.create()
                                .declaredClass("com.vivo.musicwidgetmix.service.MusicWidgetMixService")
                                .paramTypes(
                                    Int::class.javaPrimitiveType!!,
                                    String::class.java,
                                    Int::class.javaPrimitiveType!!,
                                    String::class.java,
                                ),
                        ),
                )
                serviceStateMethods.forEach { md ->
                    runCatching {
                        val m = md.getMethodInstance(cl)
                        if (switchMusicControllerMethod == null ||
                            runCatching { md.usingStrings.any { it.contains("switchMusicController") } }.getOrDefault(false)
                        ) {
                            switchMusicControllerMethod = m
                        }
                        hookServicePlayStateMethod(m)
                    }
                }

                // 6b. Hook MusicWidgetMixService.onEvent(SourceChangeEvent) + discover EventBus
                //     so Side-Bubble 1-tap swap switches Main Island immediately (even after Hot Reload!)
                //     and blocks non-pinned apps from stealing Main Island back.
                hookSourceChangeAndEventBus(bridge, cl)

                // 7. Deoptimize ALL ART callers so inlined 1-line whitelist getters & predicates
                //    (like t3.v.c() / t3.v.d() / AppUtils.P/Q) ALWAYS hit our hooks!
                deoptimizeCallers(cl, toDeoptimize)
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "DexKit scan failed (${err.message}), trying fallback")
            installFallbackByKnownNames(cl)
        }
    }

    private fun installFallbackByKnownNames(cl: ClassLoader) {
        // OS 6 (t4.m0) & OS 5 Origin Player 5.2.0.6 (t3.v) whitelist singleton
        for (wlName in listOf("t4.m0", "t3.v")) {
            runCatching {
                val wlCls = Class.forName(wlName, false, cl)
                if (wlCls.declaredFields.any { it.type.name == "android.util.Singleton" }) {
                    whitelistSingletonClass = wlCls
                    hookWhitelistSingleton(wlCls)
                }
            }
        }
        // OS 6 (t4.e) & OS 5 (t3.a) IslandNotificationManager
        for (islMgrName in listOf("t4.e", "t3.a")) {
            runCatching {
                val cls = Class.forName(islMgrName, false, cl)
                if (cls.declaredFields.any { it.type == android.app.NotificationManager::class.java }) {
                    hookIslandNotificationManager(cls)
                }
            }
        }
        // OS 6 (utils.u) & OS 5 (utils.s) CommonUtils
        for (cuName in listOf("com.vivo.musicwidgetmix.utils.u", "com.vivo.musicwidgetmix.utils.s")) {
            runCatching {
                val cls = Class.forName(cuName, false, cl)
                if (cls.declaredMethods.any { it.returnType == MediaController::class.java && it.parameterCount == 2 }) {
                    hookCommonUtils(cls)
                }
            }
        }
        // OS 6 (controller.o0 / n0) & OS 5 (p3.d0) CorporationMsController
        for (corpName in listOf("com.vivo.musicwidgetmix.controller.o0", "com.vivo.musicwidgetmix.controller.n0", "p3.d0")) {
            runCatching {
                val cls = Class.forName(corpName, false, cl)
                if (cls.declaredFields.any { it.type == MediaController::class.java }) {
                    corpControllerClass = cls
                    hookCorporationMsController(cls)
                }
            }
        }
        // OS 6 (controller.c3 / b3) & OS 5 (p3.j2) ControllerFactory
        for (factoryName in listOf("com.vivo.musicwidgetmix.controller.c3", "com.vivo.musicwidgetmix.controller.b3", "p3.j2")) {
            runCatching {
                val cls = Class.forName(factoryName, false, cl)
                cls.declaredMethods
                    .firstOrNull {
                        it.name == "a" &&
                            Modifier.isStatic(it.modifiers) &&
                            it.parameterCount == 4 &&
                            it.parameterTypes[0] == Context::class.java &&
                            it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                            it.parameterTypes[2] == String::class.java
                    }
                    ?.let { hookControllerFactory(it) }
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookMainApplication(cl: ClassLoader) {
        runCatching {
            val appCls = Class.forName("com.vivo.musicwidgetmix.MainApplication", false, cl)
            mainAppClass = appCls
            appCls.declaredMethods
                .filter { it.name == "onCreate" || it.name == "initWhiteList" }
                .forEach { m ->
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (m.name == "onCreate") {
                                    chain.thisObject?.let { mainAppInstance = it }
                                }
                                val res = chain.proceed()
                                if (isActive()) {
                                    injectIntoMainApplicationLists(appCls)
                                }
                                res
                            }
                    }
                }
            module.log(Log.INFO, TAG, "Hooked MainApplication")
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookMusicListUtils(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.vivo.musicwidgetmix.utils.MusicListUtils", false, cl)
            cls.declaredMethods
                .filter {
                    Modifier.isStatic(it.modifiers) &&
                        List::class.java.isAssignableFrom(it.returnType) &&
                        it.parameterCount == 2 &&
                        it.parameterTypes[0] == Context::class.java &&
                        it.parameterTypes[1] == String::class.java
                }
                .forEach { m ->
                    runCatching {
                        if (!hookedMethods.add(m)) return@runCatching
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val keyArg = chain.getArg(1) as? String
                                if (isActive() &&
                                    res is List<*> &&
                                    res !is AcceptAllMusicList &&
                                    keyArg != null &&
                                    keyArg.contains("white_list")
                                ) {
                                    @Suppress("UNCHECKED_CAST")
                                    return@intercept AcceptAllMusicList(res as List<String>)
                                }
                                res
                            }
                    }
                }
            // OriginOS 7: static 0-arg MusicListUtils.s() returns online/default music whitelist
            // (iterated via for-each by AppUtils.d0 / d.e0, so both wrap AND inject packages).
            cls.declaredMethods
                .filter {
                    Modifier.isStatic(it.modifiers) &&
                        List::class.java.isAssignableFrom(it.returnType) &&
                        it.parameterCount == 0
                }
                .forEach { m ->
                    runCatching {
                        if (!hookedMethods.add(m)) return@runCatching
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (isActive() && res is List<*> && res !is AcceptAllMusicList && isMusicWhitelist(res)) {
                                    @Suppress("UNCHECKED_CAST")
                                    val wrapped = AcceptAllMusicList(res as List<String>)
                                    ensurePackagesInList(wrapped)
                                    return@intercept wrapped
                                }
                                res
                            }
                    }
                }
        }
    }

    private fun hookWhitelistSingleton(cls: Class<*>) {
        cls.declaredConstructors.forEach { ctor ->
            runCatching {
                ctor.isAccessible = true
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (isActive()) {
                            chain.thisObject?.let { injectIntoSingletonInstance(it) }
                        }
                        res
                    }
            }
        }
        cls.declaredMethods
            .filter {
                !Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 &&
                    List::class.java.isAssignableFrom(it.returnType)
            }
            .forEach { m ->
                runCatching {
                    if (!hookedMethods.add(m)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive() && res is List<*> && res !is AcceptAllMusicList && isMusicWhitelist(res)) {
                                @Suppress("UNCHECKED_CAST")
                                return@intercept AcceptAllMusicList(res as List<String>)
                            }
                            res
                        }
                }
            }
        module.log(Log.INFO, TAG, "Hooked whitelist singleton ${cls.name}")
    }

    private fun hookIslandNotificationManager(cls: Class<*>) {
        islandNotifMgrClass = cls
        // Hook updatePackageName(String) -> ensure pkg is in whitelist singleton before whitelist check
        cls.declaredMethods
            .filter {
                !Modifier.isStatic(it.modifiers) &&
                    !Modifier.isAbstract(it.modifiers) &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.returnType == Void.TYPE
            }
            .forEach { m ->
                runCatching {
                    if (!hookedMethods.add(m)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            chain.thisObject?.let { islandNotifMgrRef = WeakReference(it) }
                            val pkg = chain.getArg(0) as? String
                            if (isAllowedMusicPackage(null, pkg) && pkg != null) {
                                dynamicDiscoveredPackages.add(pkg.substringBefore(':'))
                                whitelistSingletonClass?.let { injectIntoSingleton(it) }
                            }
                            chain.proceed()
                        }
                }
            }
        // Hook sendNotification(int, int) -> ensure current mPackageName is in whitelist singleton
        // Note: on OS 7, mPackageName is declared in abstract superclass x7.a, so use collectAllFields().
        cls.declaredMethods
            .filter {
                !Modifier.isStatic(it.modifiers) &&
                    !Modifier.isAbstract(it.modifiers) &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Int::class.javaPrimitiveType &&
                    it.returnType == Void.TYPE
            }
            .forEach { m ->
                runCatching {
                    if (!hookedMethods.add(m)) return@runCatching
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val inst = chain.thisObject
                            if (inst != null) {
                                islandNotifMgrRef = WeakReference(inst)
                            }
                            if (inst != null && isActive()) {
                                val candidatePkgs = collectAllFields(cls)
                                    .filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
                                    .mapNotNull { f ->
                                        runCatching {
                                            f.isAccessible = true
                                            f.get(inst) as? String
                                        }.getOrNull()
                                    }
                                    .filter {
                                        it.contains('.') &&
                                            !it.contains(' ') &&
                                            !it.contains('/') &&
                                            !it.contains(':')
                                    }
                                val matchedPkg = candidatePkgs.firstOrNull { isAllowedMusicPackage(null, it) }
                                if (matchedPkg != null) {
                                    dynamicDiscoveredPackages.add(matchedPkg.substringBefore(':'))
                                    whitelistSingletonClass?.let { injectIntoSingleton(it) }
                                    mainAppClass?.let { injectIntoMainApplicationLists(it) }
                                }
                            }
                            chain.proceed()
                        }
                }
            }
        module.log(Log.INFO, TAG, "Hooked IslandNotificationManager ${cls.name}")
    }

    private fun hookCommonUtils(cls: Class<*>) {
        // Hook static MediaController (Context, String) -> fallback MediaController lookup
        cls.declaredMethods
            .filter {
                Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == Context::class.java &&
                    it.parameterTypes[1] == String::class.java &&
                    it.returnType == MediaController::class.java
            }
            .forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                val ctx = chain.getArg(0) as? Context
                                val pkg = chain.getArg(1) as? String
                                if (pkg != null && (res == null || isAllowedMusicPackage(ctx, pkg))) {
                                    val mc = findMediaControllerForPackage(ctx, pkg)
                                    if (mc != null) return@intercept mc
                                }
                            }
                            res
                        }
                }
            }
        // Hook static int (Context, String) -> fallback playback state (STATE_PLAYING=3)
        cls.declaredMethods
            .filter {
                Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == Context::class.java &&
                    it.parameterTypes[1] == String::class.java &&
                    it.returnType == Int::class.javaPrimitiveType
            }
            .forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val ctx = chain.getArg(0) as? Context
                            val pkg = chain.getArg(1) as? String
                            val state = res as? Int ?: 0
                            if (state == 0 && pkg != null && isAllowedMusicPackage(ctx, pkg)) {
                                val forcedPkg = forcePlayStateForSwitchPkg
                                if (forcedPkg != null &&
                                    android.os.SystemClock.elapsedRealtime() < forcePlayStateUntilMs &&
                                    pkg.substringBefore(':').equals(forcedPkg, ignoreCase = true)
                                ) {
                                    return@intercept PlaybackState.STATE_PLAYING
                                }
                                val mc = findMediaControllerForPackage(ctx, pkg)
                                val s = mc?.playbackState?.state ?: PlaybackState.STATE_NONE
                                if (s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING) {
                                    return@intercept PlaybackState.STATE_PLAYING
                                }
                            }
                            res
                        }
                }
            }
        module.log(Log.INFO, TAG, "Hooked CommonUtils ${cls.name}")
    }

    private fun hookWhitelistCheckMethod(m: java.lang.reflect.Method) {
        if (!hookedMethods.add(m)) return
        m.isAccessible = true
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val ctx = chain.getArg(0) as? Context
                val pkg = chain.getArg(1) as? String
                if (isAllowedMusicPackage(ctx, pkg)) {
                    return@intercept true
                }
                chain.proceed()
            }
        module.log(Log.INFO, TAG, "Hooked whitelist check ${m.declaringClass.name}.${m.name}")
    }

    private fun hookControllerFactory(factoryMethod: java.lang.reflect.Method) {
        factoryMethod.isAccessible = true
        module.hook(factoryMethod)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val ctx = chain.getArg(0) as? Context
                val pkg = chain.getArg(2) as? String
                val allowed = isAllowedMusicPackage(ctx, pkg)
                if (allowed && pkg != null) {
                    dynamicDiscoveredPackages.add(pkg.substringBefore(':'))
                    mainAppClass?.let { injectIntoMainApplicationLists(it) }
                    whitelistSingletonClass?.let { injectIntoSingleton(it) }
                }
                val result = chain.proceed()
                if (allowed && ctx != null && pkg != null) {
                    val corpCls = corpControllerClass
                    if (corpCls != null && (result == null || isGenericFallbackController(result, corpCls))) {
                        val listener = chain.getArg(3)
                        val created = instantiateCorpController(corpCls, ctx, pkg, listener)
                        if (created != null) {
                            module.log(Log.INFO, TAG, "Created CorporationMsController for $pkg")
                            return@intercept created
                        }
                    }
                }
                result
            }
        module.log(Log.INFO, TAG, "Hooked controller factory ${factoryMethod.declaringClass.name}.${factoryMethod.name}")
    }

    private fun isGenericFallbackController(instance: Any, corpCls: Class<*>): Boolean {
        val cls = instance.javaClass
        if (corpCls.isAssignableFrom(cls)) return false
        val simple = cls.simpleName
        // Keep dedicated first-party controllers untouched (QQMusicController, IMusicController, etc.)
        if (simple.contains("Controller", ignoreCase = true)) return false
        // Generic fallback (x2 / y2) has a 3-arg constructor (Context, String, listener) and no MediaSessionManager field
        val hasMediaSessionField = cls.declaredFields.any { it.type == MediaSessionManager::class.java }
        val has3ArgPkgCtor = cls.declaredConstructors.any {
            it.parameterCount == 3 &&
                it.parameterTypes[0] == Context::class.java &&
                it.parameterTypes[1] == String::class.java
        }
        return !hasMediaSessionField && has3ArgPkgCtor
    }

    private fun instantiateCorpController(
        corpCls: Class<*>,
        ctx: Context,
        pkg: String,
        listener: Any?,
    ): Any? {
        return runCatching {
            val ctor: Constructor<*> = corpCls.declaredConstructors.firstOrNull {
                it.parameterCount == 3 &&
                    it.parameterTypes[0] == Context::class.java &&
                    it.parameterTypes[1] == String::class.java
            } ?: return null
            ctor.isAccessible = true
            ctor.newInstance(ctx, pkg, listener)
        }.getOrNull()
    }

    private fun hookCorporationMsController(corpCls: Class<*>) {
        // Hook 0-arg init method(s) (typically `a()`) that resolve MediaController
        corpCls.declaredMethods
            .filter {
                !Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 &&
                    it.returnType == Void.TYPE &&
                    (it.name == "a" || it.name == "init")
            }
            .forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (isActive()) {
                                injectFallbackMediaController(corpCls, chain.thisObject)
                            }
                            res
                        }
                }
            }
        // Hook MediaController.Callback.onSessionDestroyed() inside CorporationMsController so
        // closing/swiping away a music app cancels Vivo's frozen `VIVO_SUPERX_TAG` Island instead
        // of leaving it stuck forever!
        runCatching {
            for (nested in corpCls.declaredClasses) {
                if (MediaController.Callback::class.java.isAssignableFrom(nested)) {
                    val m = nested.declaredMethods.firstOrNull {
                        it.name == "onSessionDestroyed" && it.parameterCount == 0
                    } ?: continue
                    if (hookedMethods.add(m)) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (isActive()) {
                                    val ctx = resolveAppContext(resolveOuterInstance(chain.thisObject))
                                    mainHandler.postDelayed({
                                        cancelMusicIslandIfIdle(ctx)
                                    }, 300L)
                                }
                                res
                            }
                    }
                }
            }
        }
        module.log(Log.INFO, TAG, "Hooked CorporationMsController ${corpCls.name}")
    }

    private fun injectFallbackMediaController(corpCls: Class<*>, instance: Any?) {
        if (instance == null) return
        runCatching {
            val allFields = collectAllFields(corpCls)
            val mcField = allFields.firstOrNull { it.type == MediaController::class.java } ?: return
            mcField.isAccessible = true
            if (mcField.get(instance) != null) return

            val ctx = allFields
                .filter { Context::class.java.isAssignableFrom(it.type) }
                .firstNotNullOfOrNull { f ->
                    f.isAccessible = true
                    f.get(instance) as? Context
                }

            val pkg = allFields
                .filter { it.type == String::class.java }
                .mapNotNull { f ->
                    f.isAccessible = true
                    f.get(instance) as? String
                }
                .firstOrNull { s -> s.contains('.') && !s.contains(' ') && s.length in 5..128 }
                ?: return

            val fallback = findMediaControllerForPackage(ctx, pkg) ?: return
            mcField.set(instance, fallback)

            val cbField = allFields.firstOrNull { MediaController.Callback::class.java.isAssignableFrom(it.type) }
            if (cbField != null) {
                cbField.isAccessible = true
                val cb = cbField.get(instance) as? MediaController.Callback
                if (cb != null) {
                    runCatching { fallback.registerCallback(cb) }
                }
            }
            module.log(Log.INFO, TAG, "Injected fallback MediaController for $pkg")
        }
    }

    private fun hookAudioFeatureCallback(m: java.lang.reflect.Method) {
        if (!hookedMethods.add(m)) return
        m.isAccessible = true
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (isActive()) {
                    val arg0 = chain.getArg(0) as? String
                    if (arg0 != null && arg0.startsWith("TrackState:")) {
                        val uidStr = extractUidFromTrackState(arg0)
                        val uidInt = uidStr?.toIntOrNull()
                        if (uidStr != null && uidInt != null && uidInt > 1000) {
                            val outer = resolveOuterInstance(chain.thisObject)
                            val ctx = resolveAppContext(outer)
                            val pkgs = runCatching { ctx?.packageManager?.getPackagesForUid(uidInt) }.getOrNull()
                            val matched = pkgs?.firstOrNull { isAllowedMusicPackage(ctx, it) }
                            if (matched != null) {
                                dynamicDiscoveredPackages.add(matched.substringBefore(':'))
                                if (outer != null) {
                                    clearNegativeUidCache(outer, uidStr)
                                }
                                mainAppClass?.let { injectIntoMainApplicationLists(it) }
                                whitelistSingletonClass?.let { injectIntoSingleton(it) }
                            }
                        }
                    }
                }
                chain.proceed()
            }
        module.log(Log.INFO, TAG, "Hooked AudioFeatureCallback ${m.declaringClass.name}.${m.name}")
    }

    private fun extractUidFromTrackState(trackState: String): String? {
        val parts = trackState.substring(11).split(';')
        for (part in parts) {
            val idx = part.indexOf('=')
            if (idx > 0) {
                val k = part.substring(0, idx).trim()
                if (k.equals("uid", ignoreCase = true)) {
                    return part.substring(idx + 1).trim()
                }
            }
        }
        return if (parts.size > 3) parts[3].substringAfter('=', "").trim().ifEmpty { null } else null
    }

    private fun resolveOuterInstance(cbInstance: Any?): Any? {
        if (cbInstance == null) return null
        return cbInstance.javaClass.declaredFields
            .firstOrNull { it.name.startsWith("this$") }
            ?.let { f ->
                runCatching {
                    f.isAccessible = true
                    f.get(cbInstance)
                }.getOrNull()
            }
    }

    @SuppressLint("PrivateApi")
    private fun resolveAppContext(outer: Any?): Context? {
        if (outer is Context) return outer
        if (outer != null) {
            val ctxField = outer.javaClass.declaredFields
                .firstOrNull { Context::class.java.isAssignableFrom(it.type) }
            val fromOuter = ctxField?.let { f ->
                runCatching {
                    f.isAccessible = true
                    f.get(outer) as? Context
                }.getOrNull()
            }
            if (fromOuter != null) return fromOuter
        }
        return runCatching {
            val at = Class.forName("android.app.ActivityThread")
            (at.getMethod("currentApplication").invoke(null) as? Context)?.applicationContext
        }.getOrNull()
    }

    private fun clearNegativeUidCache(owner: Any, targetUid: String?) {
        owner.javaClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && List::class.java.isAssignableFrom(it.type) }
            .forEach { f ->
                runCatching {
                    f.isAccessible = true
                    val list = f.get(owner) as? MutableList<*> ?: return@runCatching
                    if (list.isEmpty()) return@runCatching
                    if (targetUid != null) {
                        if (list.contains(targetUid)) {
                            list.remove(targetUid)
                        }
                    } else if (list.all { it is String && it.isNotEmpty() && it.all(Char::isDigit) }) {
                        list.clear()
                    }
                }
            }
    }

    private fun hookServicePlayStateMethod(m: java.lang.reflect.Method) {
        m.isAccessible = true
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                chain.thisObject?.let { musicWidgetMixServiceRef = WeakReference(it) }
                val pkg = chain.getArg(1) as? String
                val state = chain.getArg(2) as? Int ?: 0
                val from = chain.getArg(3) as? String
                if (isActive() && from != "originhooks->pin" && isBlockedByPin(pkg)) {
                    return@intercept null
                }
                val isPinSwitch = isActive() && from == "originhooks->pin" && !pkg.isNullOrEmpty()
                if (isAllowedMusicPackage(null, pkg) && pkg != null) {
                    dynamicDiscoveredPackages.add(pkg.substringBefore(':'))
                    mainAppClass?.let { injectIntoMainApplicationLists(it) }
                    whitelistSingletonClass?.let { injectIntoSingleton(it) }
                    if (state < 2 && !isPinSwitch) {
                        val mc = findMediaControllerForPackage(null, pkg)
                        val s = mc?.playbackState?.state ?: PlaybackState.STATE_NONE
                        if (s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING) {
                            val args = chain.args.toTypedArray()
                            args[2] = PlaybackState.STATE_PLAYING
                            return@intercept chain.proceed(args)
                        }
                    }
                }
                if (isPinSwitch) {
                    // During a pin-switch to a paused app:
                    // 1) t=0ms: MusicWidgetMixService.k1() synchronously calls AppUtils.Q -> CommonUtils.d
                    //    and resets `this.D = 0`, causing runnable `j` (`E == 0 && D < 2`) to abort controller
                    //    creation and show blank metadata ("YouTube Morphe", --:--).
                    // 2) t=100-300ms: d1(2/4/5, 100) invokes IslandNotificationManager.updatePackageName/SongName,
                    //    which also calls CommonUtils.d() == 3 to decide whether to push metadata to the Island.
                    // 3) t=500ms: CorporationMsController.d0() posts StateChangeEvent (500ms delay).
                    // Keeping the temporary override for 450ms lets (1) & (2) load full title/artist/cover/seekbar,
                    // then expires right before (3) so the card reflects the real paused state (▶ button) cleanly!
                    forcePlayStateForSwitchPkg = pkg!!.substringBefore(':')
                    forcePlayStateUntilMs = android.os.SystemClock.elapsedRealtime() + 450L
                    return@intercept chain.proceed()
                }
                chain.proceed()
            }
        module.log(Log.INFO, TAG, "Hooked MusicWidgetMixService.${m.name}")
    }

    private fun hookSourceChangeAndEventBus(bridge: DexKitBridge, cl: ClassLoader) {
        val eventCls = runCatching {
            Class.forName("com.vivo.musicwidgetmix.event.SourceChangeEvent", false, cl)
        }.getOrNull() ?: return
        sourceChangeEventClass = eventCls

        // Hook MusicWidgetMixService.onEvent(SourceChangeEvent) to enforce pin lock & capture live service
        runCatching {
            val svcCls = Class.forName("com.vivo.musicwidgetmix.service.MusicWidgetMixService", false, cl)
            val onEventMethod = svcCls.getDeclaredMethod("onEvent", eventCls)
            if (hookedMethods.add(onEventMethod)) {
                onEventMethod.isAccessible = true
                val getPkgMethod = runCatching { eventCls.getMethod("getPackageName") }.getOrNull()
                module.hook(onEventMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        self?.let { musicWidgetMixServiceRef = WeakReference(it) }
                        if (isActive()) {
                            val ev = chain.getArg(0)
                            val evPkg = runCatching { getPkgMethod?.invoke(ev) as? String }.getOrNull()
                            if (isBlockedByPin(evPkg)) {
                                return@intercept null
                            }
                            if (self != null && !evPkg.isNullOrEmpty() &&
                                evPkg.equals(pinSwapInFlightPkg, ignoreCase = true)
                            ) {
                                pinSwapInFlightPkg = null
                                val sw = switchMusicControllerMethod
                                if (sw != null) {
                                    val switched = runCatching {
                                        sw.invoke(self, -1, evPkg, PlaybackState.STATE_PLAYING, "originhooks->pin")
                                        true
                                    }.getOrDefault(false)
                                    if (switched) {
                                        return@intercept null
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
                module.log(Log.INFO, TAG, "Hooked MusicWidgetMixService.onEvent(SourceChangeEvent)")
            }
        }

        // Hook MusicWidgetMixService.onEvent(ProcessDiedEvent) so closing/swiping away a music app
        // cleanly cancels Vivo's `VIVO_SUPERX_TAG` Island when no other player is actively playing!
        runCatching {
            val diedCls = Class.forName("com.vivo.musicwidgetmix.event.ProcessDiedEvent", false, cl)
            val svcCls = Class.forName("com.vivo.musicwidgetmix.service.MusicWidgetMixService", false, cl)
            val onDiedMethod = svcCls.getDeclaredMethod("onEvent", diedCls)
            if (hookedMethods.add(onDiedMethod)) {
                onDiedMethod.isAccessible = true
                val getPkgMethod = runCatching { diedCls.getMethod("getPkgName") }.getOrNull()
                module.hook(onDiedMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val self = chain.thisObject
                        self?.let { musicWidgetMixServiceRef = WeakReference(it) }
                        val ev = chain.getArg(0)
                        val diedPkg = runCatching { getPkgMethod?.invoke(ev) as? String }.getOrNull()
                        if (!diedPkg.isNullOrEmpty() &&
                            diedPkg.substringBefore(':').equals(pinnedMediaPkg, ignoreCase = true)
                        ) {
                            pinnedMediaPkg = null
                            pinSwapInFlightPkg = null
                        }
                        val res = chain.proceed()
                        if (isActive()) {
                            val ctx = resolveAppContext(self)
                            mainHandler.postDelayed({
                                cancelMusicIslandIfIdle(ctx)
                            }, 250L)
                        }
                        res
                    }
                module.log(Log.INFO, TAG, "Hooked MusicWidgetMixService.onEvent(ProcessDiedEvent)")
            }
        }

        // Discover IslandNotificationManager.cancelNotification(int) (`t4.e.l(int)` on OS 6 / `t3.a` on OS 5)
        runCatching {
            val cancelMethodData = bridge.findMethod(
                FindMethod.create().matcher(
                    MethodMatcher.create()
                        .returnType(Void.TYPE)
                        .paramTypes(Int::class.javaPrimitiveType!!)
                        .usingStrings(listOf("cancelNotification", "VIVO_SUPERX_TAG")),
                ),
            ).firstOrNull()
            if (cancelMethodData != null) {
                val cancelM = cancelMethodData.getMethodInstance(cl).apply { isAccessible = true }
                islandNotifMgrCancelMethod = cancelM
                if (islandNotifMgrClass == null) {
                    islandNotifMgrClass = cancelM.declaringClass
                }
                // Hook cancelNotification(int reason) so when user rotates a paused App 1 onto Main Pill
                // while App 2/App 3 is still playing in background, Vivo's 5s pause timer (reason=204)
                // does not hide the entire Music Island!
                if (hookedMethods.add(cancelM)) {
                    module.hook(cancelM)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            chain.thisObject?.let { islandNotifMgrRef = WeakReference(it) }
                            val reason = chain.getArg(0) as? Int ?: 0
                            if (isActive() && !cancellingIdle && reason == 204 && !pinnedMediaPkg.isNullOrEmpty()) {
                                val appCtx = resolveAppContext(mainAppInstance)
                                if (hasAnyPlayingMediaSession(appCtx)) {
                                    return@intercept null
                                }
                            }
                            chain.proceed()
                        }
                }
                module.log(
                    Log.INFO,
                    TAG,
                    "Discovered & hooked IslandNotificationManager cancel: ${cancelMethodData.declaredClassName}.${cancelMethodData.name}(int)",
                )
            }
        }

        // Discover obfuscated EventBus getDefault() & post(Object) from MainApplication's SourceChangeEvent posters
        runCatching {
            val posters = bridge.findMethod(
                FindMethod.create()
                    .searchPackages(listOf("com.vivo.musicwidgetmix"))
                    .matcher(
                        MethodMatcher.create()
                            .declaredClass("com.vivo.musicwidgetmix.MainApplication")
                            .paramTypes(eventCls.name),
                    ),
            )
            for (poster in posters) {
                val invokes = runCatching { poster.invokes }.getOrNull() ?: continue
                val getDefData = invokes.firstOrNull { inv ->
                    Modifier.isStatic(inv.modifiers) &&
                        inv.paramCount == 0 &&
                        inv.returnTypeName == inv.declaredClassName
                } ?: continue
                val ebClsName = getDefData.declaredClassName
                val postData = invokes.firstOrNull { inv ->
                    !Modifier.isStatic(inv.modifiers) &&
                        inv.declaredClassName == ebClsName &&
                        inv.paramCount == 1 &&
                        inv.paramTypeNames[0] == Any::class.java.name
                } ?: continue
                eventBusGetDefaultMethod = getDefData.getMethodInstance(cl).apply { isAccessible = true }
                eventBusPostMethod = postData.getMethodInstance(cl).apply { isAccessible = true }
                module.log(
                    Log.INFO,
                    TAG,
                    "Discovered EventBus ${ebClsName}.${getDefData.name}() / ${postData.name}(Object)",
                )
                break
            }
            // Fallback for R8-inlined OS 5 builds: locate greenrobot EventBus directly by its log string
            if (eventBusGetDefaultMethod == null || eventBusPostMethod == null) {
                val ebClsData = bridge.findClass(
                    FindClass.create().matcher(
                        ClassMatcher.create().usingStrings(listOf("No subscribers registered for event")),
                    ),
                ).firstOrNull()
                if (ebClsData != null) {
                    val ebCls = Class.forName(ebClsData.name, false, cl)
                    val getDef = ebCls.declaredMethods.firstOrNull {
                        Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == ebCls
                    }
                    val post = ebCls.declaredMethods.firstOrNull {
                        !Modifier.isStatic(it.modifiers) &&
                            it.parameterCount == 1 &&
                            it.parameterTypes[0] == Any::class.java &&
                            it.returnType == Void.TYPE
                    }
                    if (getDef != null && post != null) {
                        eventBusGetDefaultMethod = getDef.apply { isAccessible = true }
                        eventBusPostMethod = post.apply { isAccessible = true }
                        module.log(
                            Log.INFO,
                            TAG,
                            "Discovered EventBus (fallback) ${ebCls.name}.${getDef.name}() / ${post.name}(Object)",
                        )
                    }
                }
            }
        }
    }

    private fun switchActivePlayerToPinned(targetPkg: String) {
        dynamicDiscoveredPackages.add(targetPkg.substringBefore(':'))
        mainAppClass?.let { injectIntoMainApplicationLists(it) }
        whitelistSingletonClass?.let { injectIntoSingleton(it) }
        mainAppInstance?.let { clearNegativeUidCache(it, null) }

        // 1. Direct call to MusicWidgetMixService.switchMusicController(-1, pkg, 3, "originhooks->pin")
        //    bypasses Vivo's 500ms / 3000ms switch cooldowns for instant swaps!
        val svc = musicWidgetMixServiceRef?.get()
        val switchMethod = switchMusicControllerMethod
        if (svc != null && switchMethod != null) {
            val ok = runCatching {
                switchMethod.invoke(svc, -1, targetPkg, PlaybackState.STATE_PLAYING, "originhooks->pin")
                true
            }.getOrDefault(false)
            if (ok) {
                module.log(Log.INFO, TAG, "Direct switched MusicWidgetMixService -> $targetPkg")
                return
            }
        }

        // 2. Fallback via EventBus.getDefault().post(SourceChangeEvent) — works immediately even
        //    on the first tap right after LSPosed Hot Reload before service ref is captured!
        val evCls = sourceChangeEventClass
        val getDef = eventBusGetDefaultMethod
        val post = eventBusPostMethod
        if (evCls != null && getDef != null && post != null) {
            runCatching {
                val ev = evCls.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
                evCls.getMethod("setPackageName", String::class.java).invoke(ev, targetPkg)
                evCls.getMethod("setPlayState", Int::class.javaPrimitiveType).invoke(ev, PlaybackState.STATE_PLAYING)
                evCls.getMethod("setLast", Boolean::class.javaPrimitiveType).invoke(ev, false)
                val bus = getDef.invoke(null)
                if (bus != null) {
                    pinSwapInFlightPkg = targetPkg
                    post.invoke(bus, ev)
                    module.log(Log.INFO, TAG, "Posted SourceChangeEvent via EventBus -> $targetPkg")
                }
            }.onFailure { e ->
                module.log(Log.WARN, TAG, "EventBus SourceChangeEvent post failed: ${e.message}")
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookMediaSessionManager() {
        MediaSessionManager::class.java.declaredMethods
            .filter {
                it.name == "addOnActiveSessionsChangedListener" &&
                    it.parameterCount >= 2 &&
                    it.parameterTypes[1] == ComponentName::class.java
            }
            .forEach { m ->
                if (!hookedMethods.add(m)) return@forEach
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isActive()) {
                                val args = chain.args.toTypedArray()
                                (args.getOrNull(1) as? ComponentName)?.let { capturedListenerComponent = it }
                                args[1] = null
                                val orig = args.getOrNull(0) as? MediaSessionManager.OnActiveSessionsChangedListener
                                if (orig != null) {
                                    val wrapped = listenerWrappers.getOrPut(orig) {
                                        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
                                            val filtered = filterControllersForPin(controllers)
                                            orig.onActiveSessionsChanged(filtered)
                                        }
                                    }
                                    synchronized(capturedSessionListeners) {
                                        capturedSessionListeners.removeAll { it.get() == null || it.get() === orig }
                                        capturedSessionListeners.add(WeakReference(orig))
                                    }
                                    args[0] = wrapped
                                }
                                return@intercept chain.proceed(args)
                            }
                            chain.proceed()
                        }
                }
            }

        MediaSessionManager::class.java.declaredMethods
            .filter {
                it.name == "removeOnActiveSessionsChangedListener" &&
                    it.parameterCount == 1
            }
            .forEach { m ->
                if (!hookedMethods.add(m)) return@forEach
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val orig = chain.getArg(0) as? MediaSessionManager.OnActiveSessionsChangedListener
                            if (orig != null) {
                                val wrapped = listenerWrappers.remove(orig)
                                synchronized(capturedSessionListeners) {
                                    capturedSessionListeners.removeAll { it.get() == null || it.get() === orig }
                                }
                                if (wrapped != null) {
                                    val args = chain.args.toTypedArray()
                                    args[0] = wrapped
                                    return@intercept chain.proceed(args)
                                }
                            }
                            chain.proceed()
                        }
                }
            }

        MediaSessionManager::class.java.declaredMethods
            .filter { it.name == "getActiveSessions" && it.parameterCount == 1 }
            .forEach { m ->
                if (!hookedMethods.add(m)) return@forEach
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!isActive() || bypassSessionPinFilter.get() == true || res !is List<*>) {
                                return@intercept res
                            }
                            @Suppress("UNCHECKED_CAST")
                            filterControllersForPin(res as List<MediaController>)
                        }
                }
            }
    }

    private fun filterControllersForPin(controllers: List<MediaController>?): List<MediaController> {
        if (controllers.isNullOrEmpty()) return emptyList()
        val nonIgnored = controllers.filter { mc ->
            !isIgnoredPackage(mc.packageName)
        }
        val pinned = pinnedMediaPkg?.takeIf { it.isNotEmpty() } ?: return nonIgnored
        val matched = nonIgnored.filter { mc ->
            mc.packageName.substringBefore(':').equals(pinned, ignoreCase = true)
        }
        if (matched.isNotEmpty()) {
            return matched
        }
        // Pinned player exited — release pin so remaining sessions resume normally
        pinnedMediaPkg = null
        return nonIgnored
    }

    @SuppressLint("PrivateApi", "UnspecifiedRegisterReceiverFlag")
    private fun ensurePinReceiverRegistered() {
        if (pinReceiver != null) return
        val app = runCatching {
            val at = Class.forName("android.app.ActivityThread")
            at.getMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()?.applicationContext
        if (app != null) {
            registerPinReceiver(app)
            return
        }
        runCatching {
            val m = android.app.Application::class.java.getDeclaredMethod("onCreate").apply { isAccessible = true }
            if (hookedMethods.add(m)) {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        (chain.thisObject as? Context)?.applicationContext?.let { registerPinReceiver(it) }
                        res
                    }
            }
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerPinReceiver(appCtx: Context) {
        if (pinReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != ACTION_PIN_MEDIA_PKG) return
                val clearIfIdle = intent.getBooleanExtra(EXTRA_CLEAR_IF_IDLE, false)
                val switchOnly = intent.getBooleanExtra(EXTRA_SWITCH_ONLY, false)
                val newPkg = intent.getStringExtra(EXTRA_PIN_PKG)?.trim()?.takeIf { it.isNotEmpty() }
                pinnedMediaPkg = if (switchOnly) null else newPkg
                if (newPkg == null || switchOnly) {
                    pinSwapInFlightPkg = null
                }
                module.log(
                    Log.INFO,
                    TAG,
                    "Pinned media package updated -> ${newPkg ?: "<none>"} (clearIfIdle=$clearIfIdle switchOnly=$switchOnly)",
                )
                mainAppInstance?.let { clearNegativeUidCache(it, null) }
                if (newPkg != null) {
                    // A real player is active/pinned again (e.g. transient rebound right after a
                    // next/prev track skip) — cancel any pending idle island dismissal.
                    pendingIdleCancelRunnable?.let { mainHandler.removeCallbacks(it) }
                    pendingIdleCancelRunnable = null
                }
                mainHandler.post {
                    if (newPkg != null) {
                        switchActivePlayerToPinned(newPkg)
                    } else if (clearIfIdle) {
                        cancelMusicIslandIfIdle(context ?: appCtx)
                    }
                    triggerSessionRebind(context ?: appCtx)
                    onPinChanged?.invoke()
                }
            }
        }
        val filter = IntentFilter(ACTION_PIN_MEDIA_PKG)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
            pinReceiver = receiver
            pinReceiverCtx = appCtx
        }
    }

    private fun hasAnyPlayingMediaSession(ctx: Context?): Boolean {
        val appCtx = ctx?.applicationContext ?: ctx ?: resolveAppContext(mainAppInstance) ?: return false
        val msm = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return false
        bypassSessionPinFilter.set(true)
        val raw = try {
            runCatching { msm.getActiveSessions(null) }.getOrNull()
                ?: capturedListenerComponent?.let { comp ->
                    runCatching { msm.getActiveSessions(comp) }.getOrNull()
                }
                ?: runCatching {
                    msm.getActiveSessions(ComponentName(appCtx, NotificationListenerService::class.java))
                }.getOrNull()
                ?: emptyList()
        } finally {
            bypassSessionPinFilter.set(false)
        }
        return raw.any { mc ->
            val p = mc.packageName
            val st = mc.playbackState?.state ?: PlaybackState.STATE_NONE
            !isIgnoredPackage(p) && (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING)
        }
    }

    private fun cancelMusicIslandIfIdle(ctx: Context?) {
        val appCtx = ctx?.applicationContext ?: ctx ?: resolveAppContext(mainAppInstance) ?: return
        if (hasAnyPlayingMediaSession(appCtx)) return

        // Track skips (next/prev) briefly tear down and recreate the player's media session.
        // Debounce idle cancellation so a transient gap doesn't dismiss the expanded island;
        // only cancel if no playing session exists after the short grace window.
        pendingIdleCancelRunnable?.let { mainHandler.removeCallbacks(it) }
        val task = Runnable {
            pendingIdleCancelRunnable = null
            if (!isActive()) return@Runnable
            if (hasAnyPlayingMediaSession(appCtx)) return@Runnable
            performCancelMusicIslandIfIdle(appCtx)
        }
        pendingIdleCancelRunnable = task
        mainHandler.postDelayed(task, 1000L)
    }

    private fun performCancelMusicIslandIfIdle(appCtx: Context) {
        pinnedMediaPkg = null
        pinSwapInFlightPkg = null

        // 1. Invoke IslandNotificationManager.cancelNotification(204) so Vivo resets `mIsPlaying = false`
        //    and emits operation=2 removal to the Island cleanly!
        val cancelMethod = islandNotifMgrCancelMethod
        if (cancelMethod != null) {
            cancellingIdle = true
            try {
                runCatching {
                    val mgrCls = islandNotifMgrClass ?: cancelMethod.declaringClass
                    val mgrInst = islandNotifMgrRef?.get() ?: mgrCls.declaredMethods.firstOrNull {
                        Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == mgrCls
                    }?.apply { isAccessible = true }?.invoke(null)
                    if (mgrInst != null) {
                        cancelMethod.invoke(mgrInst, 204)
                    }
                }
            } finally {
                cancellingIdle = false
            }
        }
        // 2. Belt-and-suspenders direct NotificationManager.cancel("VIVO_SUPERX_TAG", 10001)
        runCatching {
            val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm?.cancel("VIVO_SUPERX_TAG", 10001)
        }
        module.log(Log.INFO, TAG, "Cancelled idle VIVO_SUPERX_TAG music island (no active playing sessions)")
    }

    private fun triggerSessionRebind(ctx: Context) {
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        val raw = runCatching { msm.getActiveSessions(null) }.getOrNull()
            ?: capturedListenerComponent?.let { comp ->
                runCatching { msm.getActiveSessions(comp) }.getOrNull()
            }
            ?: runCatching {
                msm.getActiveSessions(ComponentName(ctx, NotificationListenerService::class.java))
            }.getOrNull()
            ?: return
        val filtered = filterControllersForPin(raw)
        val snap = synchronized(capturedSessionListeners) {
            capturedSessionListeners.mapNotNull { it.get() }
        }
        for (listener in snap) {
            runCatching { listener.onActiveSessionsChanged(filtered) }
        }
    }

    private fun injectIntoMainApplicationLists(appCls: Class<*>) {
        val toAdd = currentInjectPackages()
        if (toAdd.isEmpty()) return
        appCls.declaredFields
            .filter { Modifier.isStatic(it.modifiers) }
            .forEach { f ->
                runCatching {
                    f.isAccessible = true
                    when {
                        List::class.java.isAssignableFrom(f.type) -> {
                            val list = f.get(null) as? MutableList<*> ?: return@runCatching
                            if (isMusicWhitelist(list)) {
                                @Suppress("UNCHECKED_CAST")
                                ensurePackagesInList(list as MutableList<String>, toAdd)
                            }
                        }
                        Map::class.java.isAssignableFrom(f.type) -> {
                            val map = f.get(null) as? MutableMap<*, *> ?: return@runCatching
                            if (map.isEmpty() || isSupportBooleanMap(map)) {
                                @Suppress("UNCHECKED_CAST")
                                val strBoolMap = map as MutableMap<String, Any>
                                for (pkg in toAdd) {
                                    strBoolMap[pkg] = java.lang.Boolean.TRUE
                                }
                            }
                        }
                    }
                }
            }
    }

    private fun isSupportBooleanMap(map: Map<*, *>): Boolean {
        if (map.isEmpty()) return false
        var hasKnownMusicKey = false
        for ((k, v) in map) {
            if (k !is String || v !is Boolean) return false
            if (k == "com.android.bbkmusic" ||
                k == "com.tencent.qqmusic" ||
                k == "com.spotify.music" ||
                k == "com.netease.cloudmusic"
            ) {
                hasKnownMusicKey = true
            }
        }
        return hasKnownMusicKey
    }

    private fun injectIntoSingleton(cls: Class<*>) {
        runCatching {
            val getter = cls.declaredMethods.firstOrNull {
                Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType == cls
            } ?: return
            getter.isAccessible = true
            val inst = getter.invoke(null) ?: return
            injectIntoSingletonInstance(inst)
        }
    }

    private fun injectIntoSingletonInstance(inst: Any) {
        val toAdd = currentInjectPackages()
        if (toAdd.isEmpty()) return
        inst.javaClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && List::class.java.isAssignableFrom(it.type) }
            .forEach { f ->
                runCatching {
                    f.isAccessible = true
                    val list = f.get(inst) as? MutableList<*> ?: return@runCatching
                    if (isMusicWhitelist(list)) {
                        @Suppress("UNCHECKED_CAST")
                        ensurePackagesInList(list as MutableList<String>, toAdd)
                    }
                }
            }
    }

    private fun isMusicWhitelist(list: List<*>): Boolean {
        if (list.isEmpty()) return false
        // Skip small exclusion / special lists like [com.qiyi.video, com.ss.android.ugc.aweme, com.vivo.carlauncher]
        if (list.any { it == "com.vivo.carlauncher" }) return false
        return list.any {
            it == "com.android.bbkmusic" ||
                it == "com.tencent.qqmusic" ||
                it == "com.netease.cloudmusic" ||
                it == "com.kugou.android" ||
                it == "com.spotify.music" ||
                it == "com.apple.android.music" ||
                it == "fm.qingting.qtradio" ||
                it == "com.hiby.music" ||
                it == "cn.kuwo.player" ||
                it == "com.ximalaya.ting.android"
        }
    }

    private fun ensurePackagesInList(
        list: MutableList<String>,
        packages: Set<String> = currentInjectPackages(),
    ) {
        for (pkg in packages) {
            if (!list.contains(pkg)) {
                runCatching { list.add(pkg) }
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun findMediaControllerForPackage(ctx: Context?, pkg: String): MediaController? {
        val appCtx = ctx ?: runCatching {
            val at = Class.forName("android.app.ActivityThread")
            (at.getMethod("currentApplication").invoke(null) as? Context)?.applicationContext
        }.getOrNull() ?: return null

        val msm = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return null

        val sessions = runCatching { msm.getActiveSessions(null) }.getOrNull()
            ?: runCatching {
                msm.getActiveSessions(ComponentName(appCtx, NotificationListenerService::class.java))
            }.getOrNull()
            ?: return null

        val basePkg = pkg.substringBefore(':').lowercase(Locale.ROOT)
        for (mc in sessions) {
            val mcPkg = mc?.packageName?.lowercase(Locale.ROOT) ?: continue
            if (mcPkg == basePkg || mcPkg.startsWith("$basePkg:")) return mc
        }
        return null
    }

    private fun collectAllFields(cls: Class<*>): List<java.lang.reflect.Field> {
        val result = ArrayList<java.lang.reflect.Field>()
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            result.addAll(cur.declaredFields)
            cur = cur.superclass
        }
        return result
    }

    companion object {
        private const val TAG = "OriginHooks/MusicIsland"
        const val ACTION_PIN_MEDIA_PKG = "com.originhooks.action.PIN_MEDIA_PKG"
        const val EXTRA_PIN_PKG = "pkg"
        const val EXTRA_CLEAR_IF_IDLE = "clear_if_idle"
        const val EXTRA_SWITCH_ONLY = "switch_only"
        @Volatile var pinnedMediaPkg: String? = null

        private val EXCLUDED_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.vivo.musicwidgetmix",
            "com.vivo.upslide",
            "com.android.server.telecom",
            "com.android.phone",
            "com.vivo.incallui",
            "com.android.incallui",
            "com.google.android.dialer",
            "com.vivo.systemuiplugin",
        )

        private val FIRST_PARTY_ALREADY_SUPPORTED = setOf(
            "com.android.bbkmusic",
            "com.android.bbkmusic.local",
            "com.tencent.qqmusic",
            "com.netease.cloudmusic",
            "com.kugou.android",
            "com.ximalaya.ting.android",
            "bubei.tingshu",
            "com.vivo.newsreader",
            "com.vivo.carlauncher",
            "com.qiyi.video",
            "tv.danmaku.bili",
        )

        private val MUSIC_PACKAGE_KEYWORDS = listOf(
            "youtube",
            "spotify",
            "zing",
            "soundcloud",
            "apple.android.music",
            "musicolet",
            "poweramp",
            "neutron",
            "aimp",
            "videolan.vlc",
            "deezer",
            "tidal",
            "yandex.music",
            "revanced",
            "morphe",
            "mornye",
            "zarz",
            "newpipe",
            "metrolist",
            "innertune",
            "rimusic",
            "outertune",
            "simpmusic",
            "spotube",
            "plexamp",
            "symfonium",
            "bandcamp",
            "foobar",
        )

        private val DEFAULT_MUSIC_PLAYERS = setOf(
            "com.spotify.music",
            "com.google.android.apps.youtube.music",
            "com.apple.android.music",
            "com.soundcloud.android",
            "com.maxmpz.audioplayer",
            "com.aimp.player",
            "deezer.android.app",
            "org.videolan.vlc",
            "com.zing.mp3",
            "ht.nct",
            "com.aspiro.tidal",
            "ru.yandex.music",
            "com.vkontakte.android",
            "org.telegram.messenger",
            "com.neutroncode.mp",
            "in.krosbits.musicolet",
            "code.name.monkey.retromusic",
            "com.google.android.youtube",
            "app.morphe.android.youtube",
            "app.morphe.android.apps.youtube.music",
            "app.revanced.android.youtube",
            "app.revanced.android.apps.youtube.music",
            "app.rvx.android.youtube",
            "app.rvx.android.apps.youtube.music",
            "com.zarz.mornye",
        )
    }
}
