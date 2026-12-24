package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import android.view.View
import android.widget.TextView
import android.widget.Toast
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.Collections
import java.util.Locale
import java.util.UUID
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.regex.Pattern

/**
 * Feature #24 (com.android.systemui & com.vivo.systemuiplugin, Dual OriginOS 5 + OriginOS 6):
 * Atomic Island Universal App Support (inspired by NeOrigin's SuperXNotificationHook & DownloadIslandHook).
 *
 * Verified directly in OriginOS 5 (`SystemUIPlugin 15.0.5.230`, API 35) and OriginOS 6 (`SystemUIPlugin`, API 36):
 * - Injects native `notification.superx.island` + `notification.superx.displays = 272` into
 *   `sbn.notification.extras` BEFORE `PluginNotificationListenerImpl.onNotificationPosted` and
 *   BEFORE `SuperXCapsuleDataController.addAtomIslandElementToShow`.
 * - Vivo's own `SuperXCapsuleDataController.addAtomIslandElementToShow` then populates all internal
 *   `IslandDataBean` fields (`sbn`, `businessKey`, `priority`, `businessFeature`, `islandType`,
 *   `showTime`, `EffectLight`, etc.) and posts via `IslandServiceProxy.INSTANCE.postIslandDataBean`.
 * - Uses Vivo's official cross-version template IDs that auto-adapt on BOTH OS 5 and OS 6:
 *   - `leftTemplate = 1` (icon-only -> auto-maps to `3` on OS 5 and `101` on OS 6)
 *   - `rightTemplate = 4` (text-only -> auto-maps to `7` on OS 5 and `102` on OS 6)
 *   - `rightTemplate = 2` (native circular download progress ring on BOTH OS 5 and OS 6)
 *   - `rightTemplate = 1` (native animated waveform `IslandMusicWaveView` on BOTH OS 5 and OS 6;
 *     note: `rightTemplate = 5` is Image+Text, NOT waveform!)
 */
class IslandAllAppsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = false
    @Volatile private var liveEventsEnabled: Boolean = true
    @Volatile private var musicEnabled: Boolean = true
    @Volatile private var otpEnabled: Boolean = true
    @Volatile private var allowedPackages: Set<String> = emptySet()
    @Volatile private var durationSec: Int = 6
    @Volatile private var pluginContext: Context? = null
    @Volatile private var pluginClassLoader: ClassLoader? = null

    private val hookedListenerClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedCapsuleClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedIslandTextViewClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val ongoingLiveTrackers: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val syntheticKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val callRecords: ConcurrentHashMap<String, CallRecord> = ConcurrentHashMap()
    private val appIconBitmapCache: ConcurrentHashMap<String, Bitmap> = ConcurrentHashMap()
    private val appLabelCache: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    private val loadClassHookInstalled = AtomicBoolean(false)
    private val mediaDedupeHookInstalled = AtomicBoolean(false)
    private val os5MixWhitelistHookInstalled = AtomicBoolean(false)
    private val notifListenerWithPluginsHookInstalled = AtomicBoolean(false)
    private val otpReceiverRegistered = AtomicBoolean(false)
    private val otpReqCounter = AtomicInteger(9100)
    private val nodeSeq = AtomicInteger(1)
    private val otpSessionNonce = UUID.randomUUID().toString()
    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var mediaFilterRef: WeakReference<Any>? = null
    @Volatile private var invalidateListMethod: Method? = null
    @Volatile var onPluginClassLoaderDiscovered: ((ClassLoader) -> Unit)? = null

    private class CallRecord(val startTime: Long, @Volatile var lastSeen: Long)

    fun installPlugin(classLoader: ClassLoader) {
        reloadConfig()
        tryHookClassesIn(classLoader)
        installMediaDedupeHook(classLoader)
        installNotificationListenerWithPluginsHook(classLoader)
    }

    fun exportState(out: MutableMap<String, Any>) {
        mediaFilterRef?.get()?.let { out["island_media_filter"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        saved["island_media_filter"]?.let { filter ->
            mediaFilterRef = WeakReference(filter)
            if (invalidateListMethod == null) {
                invalidateListMethod = findInvalidateListMethod(filter.javaClass)
            }
            mainHandler.post { invalidateMediaFilter("originhooks_hot_reload") }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_ISLAND_ALL_MODE ||
            key == HookPreferences.KEY_ISLAND_APP_LIST ||
            key == HookPreferences.KEY_ISLAND_DURATION_SEC ||
            key == HookPreferences.KEY_ISLAND_LIVE_EVENTS ||
            key == HookPreferences.KEY_ISLAND_MUSIC_ENABLED ||
            key == HookPreferences.KEY_ISLAND_OTP_ENABLED
        ) {
            reloadConfig()
            mainHandler.post { invalidateMediaFilter("originhooks_prefs_changed") }
        }
    }

    private fun findInvalidateListMethod(cls: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val m = runCatching {
                cur.getDeclaredMethod("invalidateList", String::class.java).apply { isAccessible = true }
            }.getOrNull()
            if (m != null) return m
            cur = cur.superclass
        }
        return null
    }

    private fun invalidateMediaFilter(reason: String) {
        val filter = mediaFilterRef?.get() ?: return
        val inv = invalidateListMethod ?: findInvalidateListMethod(filter.javaClass)?.also {
            invalidateListMethod = it
        } ?: return
        runCatching { inv.invoke(filter, reason) }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_ALL_MODE, false)
        }.getOrDefault(false)
        liveEventsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_LIVE_EVENTS, true)
        }.getOrDefault(true)
        musicEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_MUSIC_ENABLED, true)
        }.getOrDefault(true)
        otpEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_OTP_ENABLED, true)
        }.getOrDefault(true)
        allowedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_APP_LIST, "") }.getOrNull(),
        )
        durationSec = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_DURATION_SEC, 6)
        }.getOrDefault(6).coerceIn(3, 30)
    }

    private fun tryHookClassesIn(cl: ClassLoader) {
        runCatching {
            val listenerCls = Class.forName(CLASS_PLUGIN_NOTIFICATION_LISTENER, false, cl)
            hookPluginNotificationListener(listenerCls)
        }
        runCatching {
            val capsuleCls = Class.forName(CLASS_SUPERX_CAPSULE_CONTROLLER, false, cl)
            hookSuperXCapsuleController(capsuleCls)
        }
        runCatching {
            val islandTvCls = Class.forName(CLASS_ISLAND_TEXT_VIEW, false, cl)
            hookIslandTextViewMarquee(islandTvCls)
        }
    }

    /**
     * Prevents duplicate MediaStyle notifications below OriginOS's top native Music Widget card
     * when third-party music players (e.g. Metrolist, YouTube Morphe, Spotify, YT Music) are playing.
     *
     * Verified on BOTH OriginOS 5 and OriginOS 6:
     * - OS 6: `MediaCoordinator$1.shouldFilterOut` checks `VivoMixMusicPluginManager.supportPkgList`
     *   obtained via `Dependency.sDependency.getDependencyInner(Object)` (parameter type is `Object`,
     *   NOT `Class`!). Injecting the active media package into `supportPkgList` before `proceed()`
     *   lets Vivo's native filter hide the duplicate notification cleanly while preserving statusbar
     *   icons and respecting Vivo's `mEnableDisplayMusic` switch.
     * - OS 5: R8 merges `MediaCoordinator$1` with other `NotifFilter`s (`this$0` is `MediaCoordinator`
     *   only for `$r8$classId == 0`) and checks `VivoNotiMixMusicController.inMixMusicWhitelist(int, String)`.
     *   We both guard `this$0` on `MediaCoordinator$1` and hook `inMixMusicWhitelist` directly.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun installMediaDedupeHook(cl: ClassLoader) {
        // OS 5 native whitelist hook: VivoNotiMixMusicController.inMixMusicWhitelist(int, String)
        val os5MixCtrlCls = runCatching {
            Class.forName(CLASS_VIVO_NOTI_MIX_MUSIC_CTRL, false, cl)
        }.getOrNull()
        if (os5MixCtrlCls != null && os5MixWhitelistHookInstalled.compareAndSet(false, true)) {
            var os5Hooked = 0
            for (m in os5MixCtrlCls.declaredMethods) {
                if (m.name == "inMixMusicWhitelist" &&
                    m.returnType == Boolean::class.javaPrimitiveType &&
                    m.parameterTypes.any { it == String::class.java }
                ) {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val orig = (chain.proceed() as? Boolean) ?: false
                            if (orig || !enabled || !musicEnabled) return@intercept orig
                            val pkg = chain.args.firstOrNull { it is String } as? String
                            if (!pkg.isNullOrEmpty() && pkg != FeatureRegistry.PKG_VIVO_MUSIC_WIDGET) {
                                return@intercept true
                            }
                            false
                        }
                    os5Hooked++
                }
            }
            if (os5Hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked VivoNotiMixMusicController.inMixMusicWhitelist ($os5Hooked hooks, OS 5)")
            }
        }

        val filterCls = runCatching {
            Class.forName(CLASS_MEDIA_COORDINATOR_FILTER, false, cl)
        }.getOrNull() ?: return
        if (!mediaDedupeHookInstalled.compareAndSet(false, true)) return

        val mediaCoordCls = runCatching {
            Class.forName(CLASS_MEDIA_COORDINATOR, false, cl)
        }.getOrNull()
        val filterThis0Field = runCatching {
            filterCls.getDeclaredField("this\$0").apply { isAccessible = true }
        }.getOrNull()
        invalidateListMethod = findInvalidateListMethod(filterCls)

        val entryCls = runCatching {
            Class.forName("com.android.systemui.statusbar.notification.collection.NotificationEntry", false, cl)
        }.getOrNull()
        val entrySbnField = entryCls?.let { cls ->
            runCatching { cls.getDeclaredField("mSbn").apply { isAccessible = true } }.getOrNull()
        }
        val entryIsMediaField = entryCls?.let { cls ->
            runCatching { cls.getDeclaredField("mIsMedia").apply { isAccessible = true } }.getOrNull()
        }
        val entryGetSbnMethod = entryCls?.let { cls ->
            runCatching { cls.getMethod("getSbn") }.getOrNull()
        }

        // OS 6 VivoMixMusicPluginManager lookup (gracefully null on OS 5)
        val mixMgrCls = runCatching {
            Class.forName(CLASS_VIVO_MIX_MUSIC_PLUGIN_MGR, false, cl)
        }.getOrNull()
        val depCls = if (mixMgrCls != null) {
            runCatching { Class.forName("com.android.systemui.Dependency", false, cl) }.getOrNull()
        } else {
            null
        }
        val depStaticField = depCls?.let { cls ->
            runCatching { cls.getDeclaredField("sDependency").apply { isAccessible = true } }.getOrNull()
        }
        // CRITICAL: AOSP/OriginOS Dependency.getDependencyInner takes java.lang.Object, NOT Class!
        val depGetInnerMethod = depCls?.let { cls ->
            runCatching { cls.getMethod("getDependencyInner", Any::class.java) }.getOrNull()
                ?: runCatching { cls.getDeclaredMethod("getDependencyInner", Any::class.java).apply { isAccessible = true } }.getOrNull()
                ?: runCatching { cls.getMethod("getDependencyInner", Class::class.java) }.getOrNull()
                ?: runCatching { cls.getDeclaredMethod("getDependencyInner", Class::class.java).apply { isAccessible = true } }.getOrNull()
        }
        val supportPkgListField = mixMgrCls?.let { cls ->
            runCatching { cls.getDeclaredField("supportPkgList").apply { isAccessible = true } }.getOrNull()
                ?: runCatching { cls.getField("supportPkgList").apply { isAccessible = true } }.getOrNull()
        }

        var hooked = 0
        for (m in filterCls.declaredMethods) {
            if (m.name == "shouldFilterOut" && m.parameterCount == 2 && m.returnType == Boolean::class.javaPrimitiveType) {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val thisObj = chain.thisObject
                        // On OS 5 R8 merges MediaCoordinator$1 with other NotifFilters; skip non-MediaCoordinator owners
                        val owner = runCatching { thisObj?.let { filterThis0Field?.get(it) } }.getOrNull()
                        if (mediaCoordCls != null && owner != null && !mediaCoordCls.isInstance(owner)) {
                            return@intercept chain.proceed()
                        }
                        if (thisObj != null) {
                            mediaFilterRef = WeakReference(thisObj)
                        }

                        var isThirdPartyMedia = false
                        var injectedSupportList = false
                        if (enabled && musicEnabled) {
                            val entry = chain.getArg(0)
                            val sbn = runCatching {
                                (entry?.let { entrySbnField?.get(it) as? StatusBarNotification })
                                    ?: (entry?.let { entryGetSbnMethod?.invoke(it) as? StatusBarNotification })
                            }.getOrNull()
                            val entryIsMedia = runCatching {
                                entry != null && entryIsMediaField?.getBoolean(entry) == true
                            }.getOrDefault(false)
                            val pkg = sbn?.packageName
                            val notif = sbn?.notification
                            if (!pkg.isNullOrEmpty() &&
                                pkg != FeatureRegistry.PKG_VIVO_MUSIC_WIDGET &&
                                (entryIsMedia || (notif != null && isMediaNotification(pkg, notif, notif.extras ?: Bundle.EMPTY)))
                            ) {
                                isThirdPartyMedia = true
                                // On OS 6, inject pkg into VivoMixMusicPluginManager.supportPkgList
                                // so MediaCoordinator's native code path filters it cleanly and keeps statusbar icons!
                                if (mixMgrCls != null && depStaticField != null && depGetInnerMethod != null && supportPkgListField != null) {
                                    injectedSupportList = runCatching {
                                        val depInst = depStaticField.get(null) ?: return@runCatching false
                                        val mgr = depGetInnerMethod.invoke(depInst, mixMgrCls) ?: return@runCatching false
                                        val list = supportPkgListField.get(mgr) as? MutableList<*> ?: return@runCatching false
                                        if (!list.contains(pkg)) {
                                            @Suppress("UNCHECKED_CAST")
                                            (list as MutableList<String>).add(pkg)
                                        }
                                        true
                                    }.getOrDefault(false)
                                }
                            }
                        }
                        val filtered = (chain.proceed() as? Boolean) ?: false
                        if (!filtered && isThirdPartyMedia && !injectedSupportList && os5MixCtrlCls == null) {
                            return@intercept true
                        }
                        filtered
                    }
                hooked++
            }
        }
        if (hooked > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Hooked MediaCoordinator duplicate music filter ($hooked hooks, os6Mgr=${mixMgrCls != null}, depGet=${depGetInnerMethod != null})",
            )
        }
    }

    /**
     * Direct `com.android.systemui` hook on `NotificationListenerWithPlugins` (verified identical on
     * OriginOS 5 `15.0.5.230` and OriginOS 6):
     * - `onPluginConnected(NotificationListenerController, Context)` gives us the live
     *   `PluginNotificationListenerImpl` ClassLoader & Context reliably without depending on
     *   `BaseDexClassLoader` / `ClassLoader.loadClass` interception!
     * - `onPluginNotificationPosted(StatusBarNotification, RankingMap)` injects `notification.superx.island`
     *   right BEFORE `PluginNotificationListenerImpl.onNotificationPosted` runs!
     * - `onPluginNotificationRemoved` cleans up synthetic island capsules.
     */
    @SuppressLint("PrivateApi")
    private fun installNotificationListenerWithPluginsHook(cl: ClassLoader) {
        val nlpCls = runCatching {
            Class.forName(CLASS_NOTIFICATION_LISTENER_WITH_PLUGINS, false, cl)
        }.getOrNull() ?: return
        if (!notifListenerWithPluginsHookInstalled.compareAndSet(false, true)) return

        var hooked = 0
        for (m in nlpCls.declaredMethods) {
            when (m.name) {
                "onPluginConnected" -> if (m.parameterCount == 2) {
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val ctrl = chain.getArg(0)
                                val ctx = chain.getArg(1) as? Context
                                if (ctx != null && pluginContext == null) pluginContext = ctx
                                val pluginCl = ctrl?.javaClass?.classLoader
                                if (pluginCl != null && pluginCl !== cl) {
                                    pluginClassLoader = pluginCl
                                    tryHookClassesIn(pluginCl)
                                    onPluginClassLoaderDiscovered?.invoke(pluginCl)
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
                "onPluginNotificationPosted" -> if (m.parameterCount >= 1 &&
                    StatusBarNotification::class.java.isAssignableFrom(m.parameterTypes[0])
                ) {
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (enabled) {
                                    val sbn = chain.getArg(0) as? StatusBarNotification
                                    if (sbn != null) {
                                        handleNotificationPosted(sbn, pluginClassLoader)
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
                "onPluginNotificationRemoved" -> if (m.parameterCount >= 1 &&
                    StatusBarNotification::class.java.isAssignableFrom(m.parameterTypes[0])
                ) {
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val sbn = chain.getArg(0) as? StatusBarNotification
                                if (sbn != null) {
                                    handleNotificationRemoved(sbn, pluginClassLoader)
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
        }
        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Hooked NotificationListenerWithPlugins ($hooked hooks) for dual OS5/OS6 Island")
        }
    }

    // Dynamic SystemUIPlugin ClassLoader discovery is handled centrally by
    // OriginHooksModule.listenForSystemUiPluginClassLoader() via BaseDexClassLoader,
    // avoiding global ClassLoader.loadClass interception overhead on SystemUI startup.

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPluginNotificationListener(listenerCls: Class<*>) {
        if (!hookedListenerClasses.add(listenerCls)) return
        pluginClassLoader = listenerCls.classLoader

        // Capture Context in onCreate(Context, Context)
        listenerCls.declaredMethods
            .filter { it.name == "onCreate" }
            .forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val args = chain.args
                            val ctx = (args.getOrNull(1) as? Context) ?: (args.getOrNull(0) as? Context)
                            if (ctx != null) pluginContext = ctx
                            res
                        }
                }
            }

        // BEFORE onNotificationPosted(StatusBarNotification, RankingMap):
        // Inject `notification.superx.island` + `notification.superx.displays = 272` so
        // Vivo's SuperXListener -> SuperXCapsuleDataController picks it up natively!
        listenerCls.declaredMethods
            .filter { it.name == "onNotificationPosted" && it.parameterCount >= 1 }
            .forEach { method ->
                runCatching {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (enabled) {
                                val sbn = chain.getArg(0) as? StatusBarNotification
                                if (sbn != null) {
                                    handleNotificationPosted(sbn, listenerCls.classLoader)
                                }
                            }
                            chain.proceed()
                        }
                }
            }

        // BEFORE onNotificationRemoved(StatusBarNotification, RankingMap, int):
        // Clean up tracked synthetic capsules explicitly
        listenerCls.declaredMethods
            .filter { it.name == "onNotificationRemoved" && it.parameterCount >= 1 }
            .forEach { method ->
                runCatching {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val sbn = chain.getArg(0) as? StatusBarNotification
                            if (sbn != null) {
                                handleNotificationRemoved(sbn, listenerCls.classLoader)
                            }
                            chain.proceed()
                        }
                }
            }

        module.log(Log.INFO, TAG, "Hooked PluginNotificationListenerImpl (native SuperX injection)")
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSuperXCapsuleController(capsuleCls: Class<*>) {
        if (!hookedCapsuleClasses.add(capsuleCls)) return
        pluginClassLoader = capsuleCls.classLoader

        capsuleCls.declaredMethods
            .filter {
                it.name == "addAtomIslandElementToShow" &&
                    it.parameterCount == 1 &&
                    StatusBarNotification::class.java.isAssignableFrom(it.parameterTypes[0])
            }
            .forEach { method ->
                runCatching {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (pluginContext == null) {
                                runCatching {
                                    val f = capsuleCls.getDeclaredField("mContext")
                                    f.isAccessible = true
                                    (f.get(chain.thisObject) as? Context)?.let { pluginContext = it }
                                }
                            }
                            if (enabled) {
                                val sbn = chain.getArg(0) as? StatusBarNotification
                                if (sbn != null) {
                                    handleNotificationPosted(sbn, capsuleCls.classLoader)
                                }
                            }
                            chain.proceed()
                        }
                }
            }

        module.log(Log.INFO, TAG, "Hooked SuperXCapsuleDataController.addAtomIslandElementToShow")
    }

    /**
     * Enables continuous smooth marquee scrolling on `com.vivo.island.widget.IslandTextView`
     * (verified identical class & `marqueeIfNecessary(int)` signature on both OriginOS 5 & OriginOS 6).
     *
     * Vivo's stock `marqueeIfNecessary` sets `marqueeRepeatLimit = 1` and (on OS 6) locks
     * `mMarqueeCount = 1` after 1000ms, causing long notifications to stop scrolling with a hard
     * faded cutoff (`OriginHo`). This hook keeps marquee scrolling cleanly while visible without
     * affecting short text or live ticking chronometers.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookIslandTextViewMarquee(islandTvCls: Class<*>) {
        if (!hookedIslandTextViewClasses.add(islandTvCls)) return

        val enableMarqueeField = runCatching {
            islandTvCls.getDeclaredField("mEnableMarquee").apply { isAccessible = true }
        }.getOrNull()
        val marqueeCountField = runCatching {
            islandTvCls.getDeclaredField("mMarqueeCount").apply { isAccessible = true }
        }.getOrNull()
        val isLeftIslandField = runCatching {
            islandTvCls.getDeclaredField("mIsLeftIsland").apply { isAccessible = true }
        }.getOrNull()
        val chronoRunningField = runCatching {
            var c: Class<*>? = islandTvCls.superclass
            var found: java.lang.reflect.Field? = null
            while (c != null && found == null) {
                found = runCatching { c.getDeclaredField("mRunning").apply { isAccessible = true } }.getOrNull()
                c = c.superclass
            }
            found
        }.getOrNull()

        var hooked = 0
        for (method in islandTvCls.declaredMethods) {
            if (method.name == "marqueeIfNecessary" &&
                method.parameterCount == 1 &&
                method.parameterTypes[0] == Int::class.javaPrimitiveType
            ) {
                runCatching {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val visibility = (chain.getArg(0) as? Int) ?: View.GONE
                            val tv = chain.thisObject as? TextView
                            if (enabled && tv != null && visibility == View.VISIBLE) {
                                // Reset OS 6 one-shot counter before stock marqueeIfNecessary runs
                                runCatching { marqueeCountField?.setInt(tv, 0) }
                            }
                            val res = chain.proceed()
                            if (enabled && tv != null && visibility == View.VISIBLE) {
                                val text = tv.text
                                val isChronoRunning = runCatching {
                                    chronoRunningField?.getBoolean(tv) == true
                                }.getOrDefault(false)
                                val isLeft = runCatching {
                                    isLeftIslandField?.getBoolean(tv) == true
                                }.getOrDefault(false)
                                val enableFlag = runCatching {
                                    enableMarqueeField?.getBoolean(tv) == true
                                }.getOrDefault(false)
                                if (!isChronoRunning && !text.isNullOrEmpty() && (enableFlag || (!isLeft && text.length > 8))) {
                                    runCatching { marqueeCountField?.setInt(tv, 0) }
                                    if (tv.ellipsize != TextUtils.TruncateAt.MARQUEE) {
                                        tv.ellipsize = TextUtils.TruncateAt.MARQUEE
                                    }
                                    if (tv.marqueeRepeatLimit != -1) {
                                        tv.marqueeRepeatLimit = -1
                                    }
                                    tv.isHorizontalFadingEdgeEnabled = true
                                    tv.setFadingEdgeLength(18)
                                    if (!tv.isSelected) {
                                        tv.isSelected = true
                                    }
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
        }
        if (hooked > 0) {
            module.log(Log.INFO, TAG, "Hooked IslandTextView.marqueeIfNecessary ($hooked hooks) for continuous marquee")
        }
    }

    private fun handleNotificationPosted(sbn: StatusBarNotification, cl: ClassLoader?) {
        val pkg = sbn.packageName ?: return
        if (pkg.isEmpty()) return
        val notif = sbn.notification ?: return
        val extras = notif.extras ?: Bundle().also { notif.extras = it }

        // Already processed by us in this delivery pass (onNotificationPosted -> addAtomIslandElementToShow)
        if (extras.getBoolean(KEY_SYNTHETIC_PROCESSED, false)) return

        // Never overwrite a real first-party Vivo SuperX / Atomic Island notification
        if (extras.containsKey(KEY_SUPERX_ISLAND) && !extras.getBoolean(KEY_SYNTHETIC_ISLAND, false)) {
            return
        }

        val key = sbn.key

        // Never clash with native Music Atomic Island (handled by MusicIslandHook in com.vivo.musicwidgetmix)
        if (isMediaNotification(pkg, notif, extras)) {
            if (key != null) {
                ongoingLiveTrackers.remove(key)
                if (syntheticKeys.remove(key)) {
                    postIslandRemoval(cl ?: pluginClassLoader, key)
                }
            }
            return
        }

        val ctx = resolveContext(cl ?: pluginClassLoader)
        val isTargeted = isPackageTargeted(ctx, pkg)

        // 0. Smart 1-Tap Copy OTP Detector (works across SMS, Banking, Zalo, Telegram, Mail, Auth apps)
        if (otpEnabled &&
            pkg !in EXCLUDED_SYSTEM_PACKAGES &&
            (notif.flags and Notification.FLAG_GROUP_SUMMARY) == 0 &&
            (notif.flags and Notification.FLAG_FOREGROUND_SERVICE) == 0 &&
            (notif.flags and Notification.FLAG_ONGOING_EVENT) == 0
        ) {
            if (handleOtp(ctx, sbn, notif, extras, key)) {
                extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                return
            }
        }

        // 1. Live Events (Downloads / Ongoing VoIP Calls / Timers) — works for targeted apps
        //    (plus system Download Manager when liveEventsEnabled is on)
        if (liveEventsEnabled) {
            if (isTargeted || pkg == PKG_DOWNLOAD_PROVIDER) {
                if (handleDownload(ctx, sbn, notif, extras, key)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
            }
            if (isTargeted) {
                if (handleCall(ctx, sbn, notif, extras, key)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
                if (handleTimer(ctx, sbn, notif, extras, key)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
            }
        }

        // If this key previously showed an ongoing live tracker (e.g. finished download / ended call)
        // and no longer qualifies as a live event, remove it cleanly.
        // IMPORTANT: Never include general/OTP notifications in ongoingLiveTrackers, otherwise chat apps
        // that reuse the same sbn.key (Telegram, Messenger, Zalo) would drop every 2nd message!
        if (key != null && ongoingLiveTrackers.remove(key)) {
            syntheticKeys.remove(key)
            extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
            extras.putInt(KEY_SUPERX_DISPLAYS, 0)
            extras.putParcelable(KEY_SUPERX_ISLAND, Bundle())
            postIslandRemoval(cl ?: pluginClassLoader, key)
            return
        }

        // 2. General App Notifications (Telegram, Messenger, Zalo, WhatsApp, Banking, etc.)
        if (!isTargeted) return
        if (pkg in EXCLUDED_SYSTEM_PACKAGES) return
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if ((notif.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0) return
        if ((notif.flags and Notification.FLAG_ONGOING_EVENT) != 0) return

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val summary = formatCompactIslandSummary(ctx, pkg, title, text) ?: return

        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", summary)
        }
        val islandBundle = Bundle().apply {
            // Universal cross-version templates verified in both OS 5 & OS 6 SuperXCapsuleDataController:
            // leftTemplate = 1 + icon-only -> OS 5 maps to 3, OS 6 maps to 101
            // rightTemplate = 4 + content-only -> OS 5 maps to 7, OS 6 maps to 102
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (notif.contentIntent != null) {
                putParcelable("island.superx.clickResp", notif.contentIntent)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", durationSec)
            // islandType = 1 (TypeInfo.ACTIVE_SUGGESTION) maps natively on BOTH OS 5 & OS 6 to:
            // - OS 6: BUSINESS_SUGGESTION, priority = 2 (beats Music=4 & Live=3), BUSINESS_SHORT_REMIND,
            //         atomIslandsType = 1 (single pop-over pill that automatically restores Music after showTime)
            // - OS 5: BUSINESS_SUGGESTION, priority = 5 (beats Music=1 & Live=2), atomIslandsType = 1
            putInt("island.superx.islandType", 1)
            putString("island.superx.business", "ORIGINHOOKS_APP")
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        // Monotonic newNode ensures repeated messages sharing the same sbn.key always bypass
        // newNode <= newNodeAfterSlide and update newNodeUpdateTime on both OS 5 & OS 6
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
        if (key != null) syntheticKeys.add(key)
    }

    private fun handleOtp(
        ctx: Context?,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val combined = buildString {
            if (title.isNotEmpty()) append(title).append(' ')
            if (text.isNotEmpty()) append(text).append(' ')
            if (bigText.isNotEmpty() && bigText != text) append(bigText)
        }.trim()
        if (combined.length < 6) return false

        val code = extractOtpCode(combined) ?: return false
        val pkg = sbn.packageName ?: return false
        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false

        val copyPendingIntent = if (ctx != null) {
            ensureOtpReceiverRegistered(ctx)
            val copyIntent = Intent(ACTION_COPY_OTP).apply {
                setPackage(ctx.packageName)
                putExtra(EXTRA_OTP_CODE, code)
                putExtra(EXTRA_OTP_KEY, key.orEmpty())
                putExtra(EXTRA_OTP_NONCE, otpSessionNonce)
            }
            val reqCode = otpReqCounter.incrementAndGet()
            runCatching {
                PendingIntent.getBroadcast(
                    ctx,
                    reqCode,
                    copyIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }.getOrNull()
        } else {
            null
        }

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", "OTP: $code")
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            val clickPi = copyPendingIntent ?: notif.contentIntent
            if (clickPi != null) {
                putParcelable("island.superx.clickResp", clickPi)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", durationSec.coerceAtLeast(12))
            putInt("island.superx.islandType", 1)
            putString("island.superx.business", "ORIGINHOOKS_OTP")
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        if (key != null) syntheticKeys.add(key)
        return true
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun ensureOtpReceiverRegistered(ctx: Context) {
        if (!otpReceiverRegistered.compareAndSet(false, true)) return
        val appCtx = ctx.applicationContext ?: ctx
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != ACTION_COPY_OTP) return
                if (intent.getStringExtra(EXTRA_OTP_NONCE) != otpSessionNonce) return
                val code = intent.getStringExtra(EXTRA_OTP_CODE)?.takeIf { it.isNotEmpty() } ?: return
                val notifKey = intent.getStringExtra(EXTRA_OTP_KEY)
                val targetCtx = context ?: appCtx
                mainHandler.post {
                    runCatching {
                        val cm = targetCtx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("OTP", code))
                        val toastMsg = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
                            "vi" -> "Đã sao chép mã OTP: $code"
                            "ru" -> "OTP скопирован: $code"
                            "zh" -> "已复制验证码：$code"
                            else -> "Copied OTP: $code"
                        }
                        Toast.makeText(targetCtx, toastMsg, Toast.LENGTH_SHORT).show()
                    }
                    if (!notifKey.isNullOrEmpty()) {
                        ongoingLiveTrackers.remove(notifKey)
                        syntheticKeys.remove(notifKey)
                        postIslandRemoval(pluginClassLoader, notifKey)
                    }
                }
            }
        }
        val filter = IntentFilter(ACTION_COPY_OTP)
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
        }.onFailure {
            otpReceiverRegistered.set(false)
        }
    }

    private fun extractOtpCode(rawText: String): String? {
        val lower = rawText.lowercase(Locale.ROOT)
        if (OTP_KEYWORDS.none { lower.contains(it) }) return null

        // Strip URLs, dates (dd/mm/yyyy, yyyy-mm-dd), times (HH:mm), and currency amounts before matching
        val cleaned = rawText
            .replace(URL_STRIP_REGEX, " ")
            .replace(DATE_TIME_STRIP_REGEX, " ")
            .replace(CURRENCY_STRIP_REGEX, " ")

        // 1. Prefer grouped 6-digit codes like "123-456" or "123 456" near keywords
        val groupedMatcher = OTP_GROUPED_PATTERN.matcher(cleaned)
        if (groupedMatcher.find()) {
            val digits = groupedMatcher.group(1).orEmpty() + groupedMatcher.group(2).orEmpty()
            if (digits.length == 6 && !isLikelyYear(digits)) return digits
        }

        // 2. Match standalone 4..8 digit codes, preferring 6-digit codes
        val matcher = OTP_DIGITS_PATTERN.matcher(cleaned)
        var best: String? = null
        while (matcher.find()) {
            val candidate = matcher.group(1) ?: continue
            if (isLikelyYear(candidate)) continue
            if (candidate.length == 6) return candidate
            if (best == null || (candidate.length in 5..6 && best.length < 5)) {
                best = candidate
            }
        }
        return best
    }

    private fun isLikelyYear(digits: String): Boolean {
        if (digits.length != 4) return false
        val v = digits.toIntOrNull() ?: return false
        return v in 1990..2035
    }

    private fun handleDownload(
        ctx: Context?,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, -1)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        if (max <= 0 && !indeterminate) return false

        val pkg = sbn.packageName ?: return false
        var percent = extractPercentFromText(extras)
        if (percent < 0) {
            percent = if (max > 0) {
                ((progress.toDouble() * 100.0) / max.toDouble()).toInt().coerceIn(0, 100)
            } else {
                0
            }
        }

        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false
        val progressColor = resolveDownloadColor(pkg, notif.color)
        val paused = isDownloadPaused(notif, extras)

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
            putInt("island.superx.leftInfo.generatingStatus", 0)
        }
        val rightInfo = Bundle().apply {
            putInt("island.superx.rightInfo.progressValue", percent)
            putString("island.superx.rightInfo.progressContent", if (indeterminate) "..." else "$percent%")
            putInt("island.superx.rightInfo.progressColor", progressColor)
            putInt("island.superx.rightInfo.progressBgColor", COLOR_PROGRESS_BG)
            putInt("island.superx.rightInfo.progressState", if (paused) 2 else 1)
            if (notif.contentIntent != null) {
                putParcelable("island.superx.rightInfo.clickResp", notif.contentIntent)
            }
        }

        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 2)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (notif.contentIntent != null) {
                putParcelable("island.superx.clickResp", notif.contentIntent)
                putInt("island.superx.islandClick", 1)
            }
            putString("island.superx.business", "DOWNLOAD_PROGRESS")
            if (percent < 100) {
                putBoolean("island.superx.permanent", true)
                putBoolean("island.superx.forceShow", true)
                if (key != null) {
                    ongoingLiveTrackers.add(key)
                    syntheticKeys.add(key)
                }
            } else {
                rightInfo.putInt("island.superx.rightCommonIconValue", 1)
                putBoolean("island.superx.permanent", false)
                putInt("island.superx.showTime", 3)
                if (key != null) {
                    ongoingLiveTrackers.remove(key)
                    syntheticKeys.add(key)
                }
            }
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putString("notification.superx.scene", "DOWNLOAD")
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        return true
    }

    private fun handleCall(
        ctx: Context?,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val pkg = sbn.packageName ?: return false
        val isCallCat = Notification.CATEGORY_CALL == notif.category
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        val isCallStyle = template != null && template.contains("CallStyle", ignoreCase = true)
        if ((!isCallCat && !isCallStyle) || !sbn.isOngoing) return false

        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false
        val now = System.currentTimeMillis()
        val rec = callRecords[pkg]
        val callStart = if (rec == null || now - rec.lastSeen >= 180_000L || now - rec.startTime >= 43_200_000L) {
            (if (notif.`when` > 0L) notif.`when` else now).also {
                callRecords[pkg] = CallRecord(it, now)
            }
        } else {
            rec.lastSeen = now
            rec.startTime
        }
        notif.`when` = callStart

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putIntegerArrayList("island.superx.rightInfo.waveColor", arrayListOf(0xFF00E676.toInt(), 0xFF00B0FF.toInt()))
            putInt("island.superx.rightInfo.waveState", 1)
        }
        val islandBundle = Bundle().apply {
            // Verified in both OS 5 (15.0.5.230) & OS 6 SystemUIPlugin:
            // rightTemplate = 1 -> IslandMusicWaveView (animated waveform consuming waveColor + waveState).
            // (rightTemplate = 5 is Image+Text and does NOT show a waveform, causing stale text bleed-through.)
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 1)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (notif.contentIntent != null) {
                putParcelable("island.superx.clickResp", notif.contentIntent)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", true)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.islandType", 0)
            putString("island.superx.business", "VOIP_CALL")
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        if (key != null) {
            ongoingLiveTrackers.add(key)
            syntheticKeys.add(key)
        }
        return true
    }

    private fun handleTimer(
        ctx: Context?,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val pkg = sbn.packageName ?: return false
        val isClockPkg = pkg.contains("clock") || pkg.contains("timer")
        val isStopwatchCat = Notification.CATEGORY_STOPWATCH == notif.category
        val isAlarmCat = Notification.CATEGORY_ALARM == notif.category
        val hasChrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        if (!isClockPkg && !isStopwatchCat && !isAlarmCat && !hasChrono) return false

        // Non-ongoing alarm reminders (e.g. "Upcoming alarm" / "Báo thức") without a live
        // chronometer or countdown time should NOT become permanent live TIMER islands;
        // let them fall through to short pop-over general notifications instead.
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val raw = text.ifEmpty { title }.ifEmpty { return false }
        val matcher = TIME_PATTERN.matcher(raw)
        val hasExplicitTime = matcher.find()
        if (!sbn.isOngoing && !hasChrono) return false
        if (!hasChrono && !hasExplicitTime) return false
        val displayTime = (if (hasExplicitTime) matcher.group(1) ?: raw else raw).take(10)

        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false
        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", displayTime)
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (notif.contentIntent != null) {
                putParcelable("island.superx.clickResp", notif.contentIntent)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", true)
            putInt("island.superx.islandType", 0)
            putString("island.superx.business", "TIMER")
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        if (key != null) {
            ongoingLiveTrackers.add(key)
            syntheticKeys.add(key)
        }
        return true
    }

    private fun handleNotificationRemoved(sbn: StatusBarNotification, cl: ClassLoader?) {
        val key = sbn.key ?: return
        val pkg = sbn.packageName
        if (pkg != null) {
            callRecords[pkg]?.lastSeen = System.currentTimeMillis()
        }
        ongoingLiveTrackers.remove(key)
        if (syntheticKeys.remove(key)) {
            postIslandRemoval(cl ?: pluginClassLoader, key)
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun postIslandRemoval(cl: ClassLoader?, key: String) {
        if (cl == null) return
        runCatching {
            val proxyCls = Class.forName(CLASS_ISLAND_SERVICE_PROXY, false, cl)
            val proxyInst = proxyCls.getField("INSTANCE").get(null) ?: return
            val beanCls = Class.forName(CLASS_ISLAND_DATA_BEAN, false, cl)
            val bean = beanCls.getMethod("createDefaultModel").invoke(null) ?: return
            beanCls.getMethod("setOperation", Int::class.javaPrimitiveType).invoke(bean, 2)
            beanCls.getMethod("setId", String::class.java).invoke(bean, key)
            proxyCls.getMethod("postIslandDataBean", beanCls).invoke(proxyInst, bean)
        }
    }

    private fun isPackageTargeted(ctx: Context?, pkg: String): Boolean {
        if (pkg in allowedPackages) return true
        if (!allAppsMode) return false
        return isUserApp(ctx, pkg)
    }

    private fun isMediaNotification(pkg: String, notif: Notification, extras: Bundle): Boolean {
        if (Notification.CATEGORY_TRANSPORT == notif.category) return true
        if (extras.containsKey(Notification.EXTRA_MEDIA_SESSION)) return true
        val template = extras.getString(Notification.EXTRA_TEMPLATE)
        if (template != null && template.contains("MediaStyle", ignoreCase = true)) return true
        val lower = pkg.lowercase(Locale.ROOT)
        if (lower == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET || lower.contains("musicwidgetmix")) {
            return true
        }
        return false
    }

    private fun extractPercentFromText(extras: Bundle): Int {
        val candidates = arrayOf(
            extras.getCharSequence(Notification.EXTRA_TEXT),
            extras.getCharSequence(Notification.EXTRA_SUB_TEXT),
            extras.getCharSequence(Notification.EXTRA_TITLE),
        )
        for (cs in candidates) {
            if (cs == null) continue
            val m = PERCENT_PATTERN.matcher(cs)
            if (m.find()) {
                val parsed = m.group(1)?.toIntOrNull()
                if (parsed != null && parsed in 0..100) return parsed
            }
        }
        return -1
    }

    private fun isDownloadPaused(notif: Notification, extras: Bundle): Boolean {
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.lowercase(Locale.ROOT).orEmpty()
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.lowercase(Locale.ROOT).orEmpty()
        if (text.contains("pause") || text.contains("tạm dừng") || text.contains("пауз") ||
            title.contains("pause") || title.contains("tạm dừng") || title.contains("пауз")
        ) {
            return true
        }
        notif.actions?.forEach { act ->
            val actTitle = act?.title?.toString()?.lowercase(Locale.ROOT).orEmpty()
            if (actTitle.contains("resume") || actTitle.contains("tiếp tục") || actTitle.contains("возобнов")) {
                return true
            }
        }
        return false
    }

    private fun resolveDownloadColor(pkg: String, notifColor: Int): Int {
        if (notifColor != 0) return notifColor
        return when {
            pkg == "com.android.vending" -> Color.parseColor("#01875F")
            pkg.contains("chrome") -> Color.parseColor("#1A73E8")
            pkg.contains("firefox") -> Color.parseColor("#FF7139")
            pkg.contains("telegram") -> Color.parseColor("#24A1DE")
            else -> Color.parseColor("#2979FF")
        }
    }

    @SuppressLint("PrivateApi")
    private fun resolveContext(cl: ClassLoader?): Context? {
        pluginContext?.let { return it }
        if (cl != null) {
            runCatching {
                val cuCls = Class.forName("com.vivo.systemuiplugin.common.utils.ContextUtils", false, cl)
                val inst = cuCls.getMethod("getInstance").invoke(null)
                (cuCls.getMethod("getSystemUIContext").invoke(inst) as? Context)?.also {
                    pluginContext = it
                    return it
                }
            }
        }
        return runCatching {
            val at = Class.forName("android.app.ActivityThread")
            val app = at.getMethod("currentApplication").invoke(null) as? Context
            app?.applicationContext?.also { pluginContext = it }
        }.getOrNull()
    }

    private fun isUserApp(ctx: Context?, pkg: String): Boolean {
        if (ctx == null) return false
        return runCatching {
            val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
            (ai.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
                (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        }.getOrDefault(false)
    }

    /**
     * Formats notification text for Atomic Island's right marquee `IslandTextView`:
     * - Strips redundant app-name prefix (since the app icon is already displayed on the left).
     * - Preserves full title & content (up to 64 chars, trimmed cleanly at word boundaries) so
     *   continuous marquee scrolling lets the user read the entire notification smoothly.
     */
    private fun formatCompactIslandSummary(
        ctx: Context?,
        pkg: String,
        rawTitle: String,
        rawText: String,
    ): String? {
        val title = rawTitle.replace(WHITESPACE_REGEX, " ").trim()
        val text = rawText.replace(WHITESPACE_REGEX, " ").trim()
        if (title.isEmpty() && text.isEmpty()) return null

        val appLabel = resolveAppLabel(ctx, pkg)
        val titleIsAppName = appLabel.isNotEmpty() && title.equals(appLabel, ignoreCase = true)

        val chosen = when {
            titleIsAppName && text.isNotEmpty() -> text
            title.isNotEmpty() && text.isNotEmpty() -> "$title: $text"
            title.isNotEmpty() -> title
            else -> text
        }
        return truncateAtWordBoundary(chosen, MAX_RIGHT_SUMMARY_CHARS)
    }

    private fun truncateAtWordBoundary(input: String, maxChars: Int): String {
        if (input.length <= maxChars) return input
        val limit = (maxChars - 1).coerceAtLeast(1)
        val rawSlice = input.substring(0, limit)
        val lastSpace = rawSlice.lastIndexOf(' ')
        val cut = if (lastSpace >= limit / 2) rawSlice.substring(0, lastSpace) else rawSlice
        val cleaned = cut.trimEnd(' ', ':', '-', '·', ',', '.')
        return if (cleaned.isEmpty()) "$rawSlice…" else "$cleaned…"
    }

    private fun resolveAppLabel(ctx: Context?, pkg: String): String {
        appLabelCache[pkg]?.let { return it }
        if (ctx == null) return ""
        val label = runCatching {
            val pm = ctx.packageManager
            val ai = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(ai).toString().trim()
        }.getOrDefault("")
        if (label.isNotEmpty()) {
            if (appLabelCache.size > 96) appLabelCache.clear()
            appLabelCache[pkg] = label
        }
        return label
    }

    @Suppress("DEPRECATION")
    private fun resolveNotificationIcon(
        ctx: Context?,
        pkg: String,
        notif: Notification,
        extras: Bundle,
    ): Icon? {
        notif.getLargeIcon()?.let { icon ->
            normalizeIconToBitmap(ctx, icon)?.let { return it }
            return icon
        }
        val extraLarge = extras.get(Notification.EXTRA_LARGE_ICON)
        if (extraLarge is Icon) {
            normalizeIconToBitmap(ctx, extraLarge)?.let { return it }
            return extraLarge
        }
        if (extraLarge is Bitmap) {
            runCatching { return Icon.createWithBitmap(extraLarge) }
        }
        if (ctx != null) {
            resolveAppBitmapIcon(ctx, pkg)?.let { return it }
            runCatching {
                val ai = ctx.packageManager.getApplicationInfo(pkg, 0)
                if (ai.icon != 0) {
                    return Icon.createWithResource(pkg, ai.icon)
                }
            }
        }
        return notif.smallIcon
    }

    private fun normalizeIconToBitmap(ctx: Context?, icon: Icon): Icon? {
        val type = runCatching { icon.type }.getOrDefault(-1)
        if (type == Icon.TYPE_BITMAP || type == Icon.TYPE_ADAPTIVE_BITMAP) return icon
        if (ctx == null) return null
        return runCatching {
            val drawable = icon.loadDrawable(ctx) ?: return@runCatching null
            val bmp = drawableToSquareBitmap(drawable, ICON_BITMAP_SIZE_PX)
            Icon.createWithBitmap(bmp)
        }.getOrNull()
    }

    private fun resolveAppBitmapIcon(ctx: Context, pkg: String): Icon? {
        appIconBitmapCache[pkg]?.let { cached ->
            if (!cached.isRecycled) return Icon.createWithBitmap(cached)
            appIconBitmapCache.remove(pkg)
        }
        return runCatching {
            val drawable = ctx.packageManager.getApplicationIcon(pkg)
            val bmp = drawableToSquareBitmap(drawable, ICON_BITMAP_SIZE_PX)
            if (appIconBitmapCache.size >= 64) {
                appIconBitmapCache.clear()
            }
            appIconBitmapCache[pkg] = bmp
            Icon.createWithBitmap(bmp)
        }.getOrNull()
    }

    private fun drawableToSquareBitmap(drawable: android.graphics.drawable.Drawable, sizePx: Int): Bitmap {
        if (drawable is BitmapDrawable) {
            val src = drawable.bitmap
            if (src != null && !src.isRecycled && src.width == sizePx && src.height == sizePx) {
                return src
            }
        }
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)
        return bmp
    }

    companion object {
        private const val TAG = "OriginHooks/IslandAllApps"
        private const val CLASS_PLUGIN_NOTIFICATION_LISTENER =
            "com.vivo.systemuiplugin.systemui.statusbar.notification.PluginNotificationListenerImpl"
        private const val CLASS_SUPERX_CAPSULE_CONTROLLER =
            "com.vivo.systemuiplugin.superx.statusbar.SuperXCapsuleDataController"
        private const val CLASS_ISLAND_SERVICE_PROXY =
            "com.vivo.systemuiplugin.systemui.islands.IslandServiceProxy"
        private const val CLASS_ISLAND_DATA_BEAN =
            "com.vivo.island.bean.IslandDataBean"
        private const val CLASS_ISLAND_TEXT_VIEW =
            "com.vivo.island.widget.IslandTextView"
        private const val CLASS_NOTIFICATION_LISTENER_WITH_PLUGINS =
            "com.android.systemui.statusbar.phone.NotificationListenerWithPlugins"
        private const val CLASS_MEDIA_COORDINATOR =
            "com.android.systemui.statusbar.notification.collection.coordinator.MediaCoordinator"
        private const val CLASS_MEDIA_COORDINATOR_FILTER =
            "com.android.systemui.statusbar.notification.collection.coordinator.MediaCoordinator\$1"
        private const val CLASS_VIVO_MIX_MUSIC_PLUGIN_MGR =
            "com.vivo.systemui.plugin.VivoMixMusicPluginManager"
        private const val CLASS_VIVO_NOTI_MIX_MUSIC_CTRL =
            "com.vivo.systemui.plugin.notification.VivoNotiMixMusicController"

        private const val KEY_SUPERX_ISLAND = "notification.superx.island"
        private const val KEY_SUPERX_DISPLAYS = "notification.superx.displays"
        private const val KEY_SYNTHETIC_ISLAND = "originhooks.synthetic.island"
        private const val KEY_SYNTHETIC_PROCESSED = "originhooks.synthetic.processed"
        private const val ACTION_COPY_OTP = "com.originhooks.action.COPY_OTP"
        private const val EXTRA_OTP_CODE = "otp_code"
        private const val EXTRA_OTP_KEY = "otp_key"
        private const val EXTRA_OTP_NONCE = "otp_nonce"
        private const val DISPLAYS_ISLAND_AND_STATUSBAR = 272 // 0x110 = Island (256) | StatusBar (16)
        private const val COLOR_PROGRESS_BG = 0x33FFFFFF
        private const val PKG_DOWNLOAD_PROVIDER = "com.android.providers.downloads"
        private const val ICON_BITMAP_SIZE_PX = 96
        private const val MAX_RIGHT_SUMMARY_CHARS = 64

        private val WHITESPACE_REGEX = Regex("\\s+")
        private val PERCENT_PATTERN = Pattern.compile("(\\d{1,3})\\s*[%％]")
        private val TIME_PATTERN = Pattern.compile("(\\d{1,2}:\\d{2}(?::\\d{2})?)")
        private val OTP_GROUPED_PATTERN = Pattern.compile("(?<![\\dA-Za-z])(\\d{3})[-\\s](\\d{3})(?![\\dA-Za-z])")
        private val OTP_DIGITS_PATTERN = Pattern.compile("(?<![\\dA-Za-z.,])(\\d{4,8})(?![\\dA-Za-z.,])")
        private val URL_STRIP_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        private val DATE_TIME_STRIP_REGEX = Regex("\\b\\d{1,4}[/:.-]\\d{1,2}(?:[/:.-]\\d{1,4})?\\b")
        private val CURRENCY_STRIP_REGEX = Regex("\\b\\d[\\d.,]*\\s*(?:vnd|vnđ|đ|usd|eur|rub|cny|¥|\\$|€|₽)\\b", RegexOption.IGNORE_CASE)

        private val OTP_KEYWORDS = listOf(
            "otp",
            "mã xác",
            "ma xac",
            "mã bảo mật",
            "ma bao mat",
            "xác thực",
            "xac thuc",
            "xác nhận",
            "xac nhan",
            "mã đăng nhập",
            "ma dang nhap",
            "mã kích hoạt",
            "ma kich hoat",
            "verification",
            "verify",
            "passcode",
            "security code",
            "auth code",
            "login code",
            "one-time",
            "2fa",
            "pin code",
            "код",
            "подтверж",
            "验证码",
            "校验码",
            "动态码",
            "确认码",
        )

        private val EXCLUDED_SYSTEM_PACKAGES = setOf(
            "android",
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
            "com.vivo.abe",
            "com.vivo.pem",
        )
    }
}
