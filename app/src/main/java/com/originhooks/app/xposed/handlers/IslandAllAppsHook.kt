package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Icon
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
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
    private val yandexEnabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_YANDEX_MAPS_ISLAND)

    @Volatile private var yandexEnabled: Boolean = false

    @Volatile private var enabled: Boolean = false
    @Volatile private var allAppsMode: Boolean = false
    @Volatile private var systemAppsEnabled: Boolean = true
    @Volatile private var liveEventsEnabled: Boolean = true
    @Volatile private var musicEnabled: Boolean = true
    @Volatile private var musicBlacklist: Set<String> = emptySet()
    @Volatile private var downloadsEnabled: Boolean = true
    @Volatile private var downloadExitAnimEnabled: Boolean = true
    @Volatile private var downloadBlacklist: Set<String> = emptySet()
    @Volatile private var timersEnabled: Boolean = true
    @Volatile private var recordingEnabled: Boolean = true
    @Volatile private var callsEnabled: Boolean = true
    @Volatile private var taxiEnabled: Boolean = true
    @Volatile private var otpEnabled: Boolean = true
    @Volatile private var expandAllApps: Boolean = false
    @Volatile private var expandApps: Set<String> = emptySet()
    @Volatile private var allowedPackages: Set<String> = emptySet()
    @Volatile private var durationSec: Int = 6
    @Volatile private var swipeSensitivityPct: Int = 100
    @Volatile private var swipeSwitchEnabled: Boolean = true
    @Volatile private var tapSideSwitchEnabled: Boolean = false
    @Volatile private var pluginContext: Context? = null
    @Volatile private var pluginClassLoader: ClassLoader? = null
    @Volatile private var registeredOtpReceiver: BroadcastReceiver? = null
    @Volatile private var otpReceiverCtx: Context? = null
    @Volatile private var smartShotBridgeReceiver: BroadcastReceiver? = null
    @Volatile private var smartShotBridgeCtx: Context? = null
    @Volatile private var smartShotServiceRef: WeakReference<android.app.Service>? = null
    @Volatile private var smartShotForegroundNotif: Notification? = null
    @Volatile private var smartShotForegroundId: Int = 10001
    @Volatile private var smartShotIsPaused: Boolean = false
    @Volatile private var smartShotAccumulatedMs: Long = 0L
    @Volatile private var smartShotResumeAtElapsedMs: Long = 0L
    @Volatile private var smartShotStatusHookActive: Boolean = false
    private val smartShotHooksInstalled = AtomicBoolean(false)
    @Volatile private var mediaSwapReceiver: BroadcastReceiver? = null
    @Volatile private var mediaSwapCtx: Context? = null
    @Volatile private var trackedMediaSessionManager: MediaSessionManager? = null
    @Volatile private var mediaSessionListener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private val trackedMediaCallbacks: ConcurrentHashMap<MediaController, MediaController.Callback> = ConcurrentHashMap()
    private val islandQueueLock = Any()
    private val islandQueue = ArrayList<String>()
    private val demotedUrgentIds = HashSet<String>()
    @Volatile private var islandUsesHigherIntPriority: Boolean? = null
    private val mediaQueueLock = Any()
    private val mediaQueue = ArrayList<String>()
    private val mediaPausedAtMs: ConcurrentHashMap<String, Long> = ConcurrentHashMap()
    @Volatile private var pausedMediaExpiryRunnable: Runnable? = null
    @Volatile private var userManualPinPkg: String? = null
    @Volatile private var vivoMainMusicPkg: String? = null
    @Volatile private var pinnedMediaPkg: String? = null
    @Volatile private var pendingMediaSwapPkg: String? = null
    @Volatile private var pendingMediaSwapUntilMs: Long = 0L
    @Volatile private var lastSideMediaSignature: String? = null
    @Volatile private var sideBubbleNeedsCancel: Boolean = true
    @Volatile private var hadActiveMediaSession: Boolean = false
    @Volatile private var wasAnyMediaPlaying: Boolean = false

    private val hookedListenerClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedCapsuleClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedIslandTextViewClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedDataControllerClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedSwipeHelperClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedAnimatorClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val hookedSuperXPolicyClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val stockSwipeSlopsByHelper: MutableMap<Any, IntArray> =
        Collections.synchronizedMap(WeakHashMap())
    @Volatile private var swipeTouchSlopField: java.lang.reflect.Field? = null
    @Volatile private var swipeSlideAwaySlopField: java.lang.reflect.Field? = null
    @Volatile private var swipeUpwardsSlopField: java.lang.reflect.Field? = null
    private val ongoingLiveTrackers: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val syntheticKeys: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val activeDownloadKeyByPkg: ConcurrentHashMap<String, String> = ConcurrentHashMap()
    private val callRecords: ConcurrentHashMap<String, CallRecord> = ConcurrentHashMap()
    private val recordingStartByKey: ConcurrentHashMap<String, Long> = ConcurrentHashMap()
    private val activeMediaNotifKeys: ConcurrentHashMap<String, MutableSet<String>> = ConcurrentHashMap()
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
        hookLiveSuperXNotificationPolicy(classLoader)
        installMediaDedupeHook(classLoader)
        installNotificationListenerWithPluginsHook(classLoader)
        runCatching {
            val at = Class.forName("android.app.ActivityThread")
            val app = at.getMethod("currentApplication").invoke(null) as? Context
            if (app != null) {
                when (app.packageName) {
                    FeatureRegistry.PKG_SYSTEMUI -> {
                        ensureDualMediaTracker(app)
                        mainHandler.post { refreshDualMediaState(app) }
                    }
                    FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN -> {
                        // Dual-media tracker must run ONLY in com.android.systemui — never in
                        // com.vivo.systemuiplugin:island (which would post a duplicate rogue 9811
                        // notification under com.vivo.systemuiplugin!). Clear any leftover 9811 once.
                        clearSecondaryMediaBubble(app)
                    }
                }
            }
        }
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
            key == yandexEnabledKey ||
            key == HookPreferences.KEY_ISLAND_ALL_MODE ||
            key == HookPreferences.KEY_ISLAND_SYSTEM_APPS ||
            key == HookPreferences.KEY_ISLAND_APP_LIST ||
            key == HookPreferences.KEY_ISLAND_DURATION_SEC ||
            key == HookPreferences.KEY_ISLAND_LIVE_EVENTS ||
            key == HookPreferences.KEY_ISLAND_DOWNLOADS_ENABLED ||
            key == HookPreferences.KEY_ISLAND_DOWNLOAD_EXIT_ANIM ||
            key == HookPreferences.KEY_ISLAND_DOWNLOAD_BLACKLIST ||
            key == HookPreferences.KEY_ISLAND_TIMERS_ENABLED ||
            key == HookPreferences.KEY_ISLAND_RECORDING_ENABLED ||
            key == HookPreferences.KEY_ISLAND_CALLS_ENABLED ||
            key == HookPreferences.KEY_ISLAND_TAXI_ENABLED ||
            key == HookPreferences.KEY_ISLAND_MUSIC_ENABLED ||
            key == HookPreferences.KEY_ISLAND_MUSIC_BLACKLIST ||
            key == HookPreferences.KEY_ISLAND_OTP_ENABLED ||
            key == HookPreferences.KEY_ISLAND_EXPAND_ALL_APPS ||
            key == HookPreferences.KEY_ISLAND_EXPAND_APPS ||
            key == HookPreferences.KEY_ISLAND_SWIPE_SENSITIVITY ||
            key == HookPreferences.KEY_ISLAND_SWIPE_SWITCH ||
            key == HookPreferences.KEY_ISLAND_TAP_SIDE_SWITCH
        ) {
            reloadConfig()
            if (!enabled || (!swipeSwitchEnabled && !tapSideSwitchEnabled)) {
                synchronized(islandQueueLock) {
                    islandQueue.clear()
                    demotedUrgentIds.clear()
                }
            }
            if (!enabled) {
                restoreAllStockSwipeSlops()
            }
            mainHandler.post {
                invalidateMediaFilter("originhooks_prefs_changed")
                mediaSwapCtx?.let { refreshDualMediaState(it) }
            }
        }
    }

    fun cleanupForHotReload() {
        enabled = false
        yandexEnabled = false
        tapSideSwitchEnabled = false
        activeDownloadKeyByPkg.clear()
        recordingStartByKey.clear()
        activeMediaNotifKeys.clear()
        ongoingLiveTrackers.clear()
        syntheticKeys.clear()
        mainHandler.removeCallbacksAndMessages(null)
        registeredOtpReceiver?.let { r ->
            runCatching { otpReceiverCtx?.unregisterReceiver(r) }
        }
        registeredOtpReceiver = null
        otpReceiverCtx = null
        otpReceiverRegistered.set(false)
        smartShotBridgeReceiver?.let { r ->
            runCatching { smartShotBridgeCtx?.unregisterReceiver(r) }
        }
        smartShotBridgeReceiver = null
        smartShotBridgeCtx = null
        smartShotServiceRef = null
        smartShotForegroundNotif = null
        smartShotForegroundId = 10001
        smartShotIsPaused = false
        smartShotAccumulatedMs = 0L
        smartShotResumeAtElapsedMs = 0L
        smartShotStatusHookActive = false
        mediaSwapCtx?.let { ctx ->
            clearSecondaryMediaBubble(ctx)
        }
        mediaSwapReceiver?.let { r ->
            runCatching { mediaSwapCtx?.unregisterReceiver(r) }
        }
        mediaSwapReceiver = null
        mediaSwapCtx = null
        mediaSessionListener?.let { l ->
            runCatching { trackedMediaSessionManager?.removeOnActiveSessionsChangedListener(l) }
        }
        mediaSessionListener = null
        trackedMediaSessionManager = null
        for ((mc, cb) in trackedMediaCallbacks) {
            runCatching { mc.unregisterCallback(cb) }
        }
        trackedMediaCallbacks.clear()
        synchronized(islandQueueLock) {
            islandQueue.clear()
            demotedUrgentIds.clear()
        }
        islandUsesHigherIntPriority = null
        synchronized(mediaQueueLock) { mediaQueue.clear() }
        restoreAllStockSwipeSlops()
        stockSwipeSlopsByHelper.clear()
        swipeTouchSlopField = null
        swipeSlideAwaySlopField = null
        swipeUpwardsSlopField = null
        mediaPausedAtMs.clear()
        pausedMediaExpiryRunnable = null
        userManualPinPkg = null
        vivoMainMusicPkg = null
        pinnedMediaPkg = null
        pendingMediaSwapPkg = null
        pendingMediaSwapUntilMs = 0L
        lastSideMediaSignature = null
        sideBubbleNeedsCancel = true
        hadActiveMediaSession = false
        wasAnyMediaPlaying = false
    }

    /**
     * Installed inside `com.vivo.smartshot` so the expanded Screen Recording Island card
     * can trigger real Pause / Resume / Stop directly on `FullScreenRecorderService`
     * (which is `exported="false"` in SmartShot's manifest), AND synchronize live
     * Pause / Resume / elapsed timer state back to SystemUI's Dynamic Island notification
     * (since SmartShot only calls `startForeground(10001, ...)` once and never updates it on pause).
     */
    @SuppressLint("PrivateApi", "UnspecifiedRegisterReceiverFlag")
    fun installSmartShotBridge(classLoader: ClassLoader? = null) {
        installSmartShotServiceHooks(classLoader)
        val app = runCatching {
            val at = Class.forName("android.app.ActivityThread")
            at.getMethod("currentApplication").invoke(null) as? Context
        }.getOrNull()?.applicationContext
        if (app != null) {
            if (classLoader == null) installSmartShotServiceHooks(app.classLoader)
            registerSmartShotBridgeReceiver(app)
            return
        }
        runCatching {
            val m = android.app.Application::class.java.getDeclaredMethod("onCreate").apply { isAccessible = true }
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    (chain.thisObject as? Context)?.applicationContext?.let { appCtx ->
                        installSmartShotServiceHooks(appCtx.classLoader)
                        registerSmartShotBridgeReceiver(appCtx)
                    }
                    res
                }
        }
    }

    @SuppressLint("PrivateApi")
    private fun installSmartShotServiceHooks(cl: ClassLoader?) {
        if (cl == null) return
        if (!smartShotHooksInstalled.compareAndSet(false, true)) return

        // 1. Capture SmartShot's foreground notification (id=10001) on Service.startForeground
        for (m in android.app.Service::class.java.declaredMethods) {
            if (m.name != "startForeground") continue
            val params = m.parameterTypes
            if (params.size !in 2..3 || params[0] != Int::class.javaPrimitiveType || params[1] != Notification::class.java) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val svc = chain.thisObject as? android.app.Service
                        if (svc?.javaClass?.name == CLASS_SMARTSHOT_RECORDER_SERVICE) {
                            val id = chain.getArg(0) as? Int ?: 10001
                            val notif = chain.getArg(1) as? Notification
                            smartShotServiceRef = WeakReference(svc)
                            smartShotForegroundId = id
                            if (notif != null) {
                                smartShotForegroundNotif = notif.clone()
                            }
                            if (smartShotResumeAtElapsedMs == 0L && !smartShotIsPaused) {
                                smartShotResumeAtElapsedMs = SystemClock.elapsedRealtime()
                            }
                        }
                        chain.proceed()
                    }
            }
        }

        val svcCls = runCatching { Class.forName(CLASS_SMARTSHOT_RECORDER_SERVICE, false, cl) }.getOrNull() ?: return

        // 2. Primary state hook: FullScreenRecorderService.updateRecordingStatus(RecordInfoEvent)
        // Public @Subscribe EventBus handler (unobfuscated across OS 5 & OS 6); fires for BOTH
        // Island button clicks and SmartShot's own floating ball / screen-lock auto-pause!
        for (m in svcCls.declaredMethods) {
            if (m.name == "updateRecordingStatus" && m.parameterCount == 1) {
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val svc = chain.thisObject as? android.app.Service
                            if (svc != null) {
                                smartShotServiceRef = WeakReference(svc)
                                val stateName = extractSmartShotRecordingStateName(chain.getArg(0))
                                    ?: readLiveSmartShotStateName(svc)
                                if (stateName != null) {
                                    smartShotStatusHookActive = true
                                    onSmartShotRecordingStateChanged(svc, stateName)
                                }
                            }
                            res
                        }
                }
            }
        }

        // 3. Fallback hook on onStartCommand + onDestroy (in case an OS 5 build renames updateRecordingStatus)
        runCatching {
            val startCmd = svcCls.getDeclaredMethod(
                "onStartCommand",
                Intent::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            ).apply { isAccessible = true }
            module.hook(startCmd)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val svc = chain.thisObject as? android.app.Service
                    val intent = chain.getArg(0) as? Intent
                    if (svc != null) {
                        smartShotServiceRef = WeakReference(svc)
                        if (!smartShotStatusHookActive) {
                            when (intent?.action) {
                                "com.vivo.smartshot.fullscreenrecorder.START" ->
                                    onSmartShotRecordingStateChanged(svc, "RECORDING_STARTED")
                                "com.vivo.smartshot.fullscreenrecorder.PAUSE" ->
                                    onSmartShotRecordingStateChanged(svc, "RECORDING_PAUSED")
                                "com.vivo.smartshot.fullscreenrecorder.RESUME" ->
                                    onSmartShotRecordingStateChanged(svc, "RECORDING_RESUMED")
                                "com.vivo.smartshot.fullscreenrecorder.STOP" ->
                                    onSmartShotRecordingStateChanged(svc, "RECORDING_STOPPED")
                            }
                        }
                    }
                    res
                }
        }
        runCatching {
            val onDestroy = svcCls.getDeclaredMethod("onDestroy").apply { isAccessible = true }
            module.hook(onDestroy)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    resetSmartShotRecordingState()
                    chain.proceed()
                }
        }
    }

    private fun extractSmartShotRecordingStateName(eventObj: Any?): String? {
        if (eventObj == null) return null
        if (eventObj is Enum<*> && eventObj.name.startsWith("RECORDING_")) return eventObj.name
        // Inspect fields first (fast, avoids side effects)
        var cur: Class<*>? = eventObj.javaClass
        while (cur != null && cur != Any::class.java) {
            for (f in cur.declaredFields) {
                if (Enum::class.java.isAssignableFrom(f.type)) {
                    val v = runCatching { f.isAccessible = true; f.get(eventObj) as? Enum<*> }.getOrNull()
                    if (v != null && v.name.startsWith("RECORDING_")) return v.name
                }
            }
            cur = cur.superclass
        }
        // Fallback: zero-arg getter returning RecordingState enum
        for (m in eventObj.javaClass.declaredMethods) {
            if (m.parameterCount == 0 && Enum::class.java.isAssignableFrom(m.returnType)) {
                val v = runCatching { m.isAccessible = true; m.invoke(eventObj) as? Enum<*> }.getOrNull()
                if (v != null && v.name.startsWith("RECORDING_")) return v.name
            }
        }
        return null
    }

    private fun readLiveSmartShotStateName(svc: android.app.Service?): String? {
        if (svc == null) return null
        var cur: Class<*>? = svc.javaClass
        while (cur != null && cur != Any::class.java) {
            for (f in cur.declaredFields) {
                if (Enum::class.java.isAssignableFrom(f.type)) {
                    val v = runCatching { f.isAccessible = true; f.get(svc) as? Enum<*> }.getOrNull()
                    if (v != null && v.name.startsWith("RECORDING_")) return v.name
                }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun resetSmartShotRecordingState() {
        smartShotIsPaused = false
        smartShotAccumulatedMs = 0L
        smartShotResumeAtElapsedMs = 0L
        smartShotForegroundNotif = null
        smartShotServiceRef = null
    }

    private fun onSmartShotRecordingStateChanged(svc: android.app.Service, stateName: String) {
        val now = SystemClock.elapsedRealtime()
        when (stateName) {
            "RECORDING_STARTED" -> {
                smartShotIsPaused = false
                smartShotAccumulatedMs = 0L
                smartShotResumeAtElapsedMs = now
                repostSmartShotNotification(svc, paused = false, baseElapsedMs = now, pausedElapsedMs = 0L)
            }
            "RECORDING_PAUSED" -> {
                if (!smartShotIsPaused) {
                    if (smartShotResumeAtElapsedMs > 0L) {
                        smartShotAccumulatedMs += (now - smartShotResumeAtElapsedMs).coerceAtLeast(0L)
                    }
                    smartShotIsPaused = true
                }
                repostSmartShotNotification(svc, paused = true, baseElapsedMs = 0L, pausedElapsedMs = smartShotAccumulatedMs)
            }
            "RECORDING_RESUMED" -> {
                smartShotResumeAtElapsedMs = now
                smartShotIsPaused = false
                val adjustedBase = (now - smartShotAccumulatedMs).coerceAtLeast(1L)
                repostSmartShotNotification(svc, paused = false, baseElapsedMs = adjustedBase, pausedElapsedMs = smartShotAccumulatedMs)
            }
            "RECORDING_STOPPED", "RECORDING_FINISHED" -> {
                resetSmartShotRecordingState()
            }
        }
    }

    private fun repostSmartShotNotification(
        svc: android.app.Service,
        paused: Boolean,
        baseElapsedMs: Long,
        pausedElapsedMs: Long,
    ) {
        runCatching {
            val nm = svc.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            val baseNotif = smartShotForegroundNotif
                ?: nm.activeNotifications.firstOrNull { it.id == smartShotForegroundId }?.notification
                ?: return
            val updated = baseNotif.clone()
            val clonedExtras = if (baseNotif.extras != null) Bundle(baseNotif.extras) else Bundle()
            clonedExtras.putBoolean(EXTRA_SMARTSHOT_STATE_PAUSED, paused)
            clonedExtras.putLong(EXTRA_SMARTSHOT_STATE_BASE_ELAPSED, baseElapsedMs)
            clonedExtras.putLong(EXTRA_SMARTSHOT_STATE_PAUSED_ELAPSED, pausedElapsedMs)
            updated.extras = clonedExtras
            nm.notify(smartShotForegroundId, updated)
        }
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerSmartShotBridgeReceiver(appCtx: Context) {
        if (smartShotBridgeReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val targetCtx = context ?: appCtx
                when (intent?.action) {
                    ACTION_SMARTSHOT_TOGGLE_PAUSE -> {
                        // Always read live pause state (live RecordingState field first, then tracked flag)
                        // instead of trusting a stale PendingIntent boolean extra!
                        val liveState = readLiveSmartShotStateName(smartShotServiceRef?.get())
                        val currentlyPaused = when (liveState) {
                            "RECORDING_PAUSED" -> true
                            "RECORDING_STARTED", "RECORDING_RESUMED" -> false
                            else -> smartShotIsPaused
                        }
                        val shouldPause = !currentlyPaused
                        val svcIntent = Intent().apply {
                            component = ComponentName(
                                FeatureRegistry.PKG_VIVO_SMARTSHOT,
                                CLASS_SMARTSHOT_RECORDER_SERVICE,
                            )
                            action = if (shouldPause) {
                                "com.vivo.smartshot.fullscreenrecorder.PAUSE"
                            } else {
                                "com.vivo.smartshot.fullscreenrecorder.RESUME"
                            }
                            if (shouldPause) {
                                putExtra("extra_resultCode", 0)
                                putExtra("extra_pause_manually", true)
                            }
                            putExtra("type", "3")
                        }
                        runCatching { targetCtx.startService(svcIntent) }
                    }
                    ACTION_SMARTSHOT_STOP -> {
                        val svcIntent = Intent().apply {
                            component = ComponentName(
                                FeatureRegistry.PKG_VIVO_SMARTSHOT,
                                CLASS_SMARTSHOT_RECORDER_SERVICE,
                            )
                            action = "com.vivo.smartshot.fullscreenrecorder.STOP"
                            putExtra("extra_resultCode", -1)
                            putExtra("stop_record_from", 0)
                            putExtra("type", "3")
                        }
                        runCatching { targetCtx.startService(svcIntent) }
                    }
                }
            }
        }
        val filter = IntentFilter().apply {
            addAction(ACTION_SMARTSHOT_TOGGLE_PAUSE)
            addAction(ACTION_SMARTSHOT_STOP)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                appCtx.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                appCtx.registerReceiver(receiver, filter)
            }
            smartShotBridgeReceiver = receiver
            smartShotBridgeCtx = appCtx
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
            yandexEnabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        yandexEnabled = runCatching { prefs.getBoolean(yandexEnabledKey, false) }.getOrDefault(false)
        allAppsMode = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_ALL_MODE, false)
        }.getOrDefault(false)
        systemAppsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_SYSTEM_APPS, true)
        }.getOrDefault(true)
        liveEventsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_LIVE_EVENTS, true)
        }.getOrDefault(true)
        downloadsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_DOWNLOADS_ENABLED, true)
        }.getOrDefault(true)
        downloadExitAnimEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_DOWNLOAD_EXIT_ANIM, true)
        }.getOrDefault(true)
        downloadBlacklist = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_DOWNLOAD_BLACKLIST, "") }.getOrNull(),
        )
        timersEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_TIMERS_ENABLED, true)
        }.getOrDefault(true)
        recordingEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_RECORDING_ENABLED, true)
        }.getOrDefault(true)
        callsEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_CALLS_ENABLED, true)
        }.getOrDefault(true)
        taxiEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_TAXI_ENABLED, true)
        }.getOrDefault(true)
        musicEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_MUSIC_ENABLED, true)
        }.getOrDefault(true)
        musicBlacklist = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_MUSIC_BLACKLIST, "") }.getOrNull(),
        )
        otpEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_OTP_ENABLED, true)
        }.getOrDefault(true)
        expandAllApps = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_EXPAND_ALL_APPS, false)
        }.getOrDefault(false)
        expandApps = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_EXPAND_APPS, "") }.getOrNull(),
        )
        allowedPackages = HookPreferences.parsePackageSet(
            runCatching { prefs.getString(HookPreferences.KEY_ISLAND_APP_LIST, "") }.getOrNull(),
        )
        durationSec = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_DURATION_SEC, 6)
        }.getOrDefault(6).coerceIn(3, 30)
        swipeSensitivityPct = runCatching {
            prefs.getInt(HookPreferences.KEY_ISLAND_SWIPE_SENSITIVITY, 100)
        }.getOrDefault(100).coerceIn(50, 200)
        swipeSwitchEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_SWIPE_SWITCH, true)
        }.getOrDefault(true)
        tapSideSwitchEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_ISLAND_TAP_SIDE_SWITCH, false)
        }.getOrDefault(false)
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
        runCatching {
            val dataCtrlCls = Class.forName(CLASS_ISLAND_DATA_CONTROLLER, false, cl)
            hookPausedTimerCollapseGrace(dataCtrlCls)
        }
        runCatching {
            val swipeCls = Class.forName(CLASS_CAPSULE_SWIPE_HELPER, false, cl)
            hookCapsuleSwipeHelper(swipeCls)
        }
        runCatching {
            val animCls = Class.forName(CLASS_CONTAINER_ANIMATOR_COMMON, false, cl)
            hookContainerAnimatorSwipeFeel(animCls)
        }
        runCatching {
            val policyCls = Class.forName(CLASS_SUPERX_NOTIFICATION_POLICY, false, cl)
            hookSuperXNotificationPolicy(policyCls)
        }
    }

    /**
     * Also discovers the live `VivoSuperXNotificationPolicy` instance attached to
     * `NotifCollection.mVivoNotificationPolicy` inside `com.android.systemui` (OS 5, 6 & 7)
     * so Hot Reload always attaches the `shouldFilterOut` guard even if the plugin ClassLoader
     * was already loaded prior to module activation.
     */
    @SuppressLint("PrivateApi")
    private fun hookLiveSuperXNotificationPolicy(cl: ClassLoader) {
        val notifCollectionCls = runCatching {
            Class.forName(CLASS_NOTIF_COLLECTION, false, cl)
        }.getOrNull() ?: return
        val policy = runCatching {
            notifCollectionCls.getDeclaredField("mVivoNotificationPolicy")
                .apply { isAccessible = true }
                .get(null)
        }.getOrNull() ?: return
        hookSuperXNotificationPolicy(policy.javaClass)
    }

    /**
     * Prevents Vivo's `VivoSuperXNotificationPolicy.shouldFilterOut(StatusBarNotification)`
     * (identical across OriginOS 5, 6 & 7) from hiding real third-party app notifications from
     * the Status Bar and Notification Shade when `applyExpandableCardExtras()` sets
     * `notification.superx.islandNotify = true` + `notification.superx.operation = 0` for
     * expandable Atomic Island Big Cards.
     *
     * Native Vivo Island-only notifications (e.g. LowPowerIsland, MediaProjection) and our own
     * synthetic Island-only pills (e.g. secondary media side bubble, Flashlight/Charging events)
     * do NOT match `shouldKeepSyntheticNotifInShade`, so they remain cleanly hidden from shade.
     */
    @SuppressLint("PrivateApi")
    private fun hookSuperXNotificationPolicy(policyCls: Class<*>) {
        if (!hookedSuperXPolicyClasses.add(policyCls)) return
        var hooked = 0
        for (m in policyCls.declaredMethods) {
            if (m.name == "shouldFilterOut" &&
                m.parameterCount == 1 &&
                StatusBarNotification::class.java.isAssignableFrom(m.parameterTypes[0]) &&
                m.returnType == Boolean::class.javaPrimitiveType
            ) {
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val sbn = chain.getArg(0) as? StatusBarNotification
                            if (shouldKeepSyntheticNotifInShade(sbn)) {
                                return@intercept false
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
        }
        if (hooked > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Hooked VivoSuperXNotificationPolicy.shouldFilterOut ($hooked) to keep expandable Island notifs in StatusBar/Shade",
            )
        }
    }

    private fun shouldKeepSyntheticNotifInShade(sbn: StatusBarNotification?): Boolean {
        val extras = sbn?.notification?.extras ?: return false
        if (extras.getBoolean(KEY_KEEP_IN_SHADE, false)) return true
        // Also protect real app notifications that already received synthetic island extras
        // before Hot Reload (excluding our synthetic Island-only secondary media bubble).
        val pkg = sbn.packageName
        val isSecondaryMedia = (pkg == FeatureRegistry.PKG_SYSTEMUI || pkg == FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN) &&
            sbn.id == NOTIF_ID_SECONDARY_MEDIA
        return extras.getBoolean(KEY_SYNTHETIC_ISLAND, false) &&
            !isSecondaryMedia &&
            !isSecondaryMediaIslandId(sbn.key)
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
                            if (!pkg.isNullOrEmpty() &&
                                pkg != FeatureRegistry.PKG_VIVO_MUSIC_WIDGET &&
                                !isMusicBlacklisted(pkg)
                            ) {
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
                        val entry = chain.getArg(0)
                        val sbn = runCatching {
                            (entry?.let { entrySbnField?.get(it) as? StatusBarNotification })
                                ?: (entry?.let { entryGetSbnMethod?.invoke(it) as? StatusBarNotification })
                        }.getOrNull()
                        // Always keep our synthetic Side-Bubble secondary media carrier hidden from the shade
                        if (sbn != null &&
                            (sbn.tag == NOTIF_TAG_MEDIA_SIDE ||
                                (sbn.id == NOTIF_ID_SECONDARY_MEDIA &&
                                    (sbn.packageName == FeatureRegistry.PKG_SYSTEMUI ||
                                        sbn.packageName == FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)))
                        ) {
                            return@intercept true
                        }
                        if (enabled && musicEnabled) {
                            val entryIsMedia = runCatching {
                                entry != null && entryIsMediaField?.getBoolean(entry) == true
                            }.getOrDefault(false)
                            val pkg = sbn?.packageName
                            val notif = sbn?.notification
                            if (!pkg.isNullOrEmpty() &&
                                pkg != FeatureRegistry.PKG_VIVO_MUSIC_WIDGET &&
                                !isMusicBlacklisted(pkg) &&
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
                            } else if (!pkg.isNullOrEmpty() && isMusicBlacklisted(pkg)) {
                                // Ensure blacklisted media players stay visible in the shade
                                // even if they were previously added to VivoMixMusicPluginManager.supportPkgList!
                                if (mixMgrCls != null && depStaticField != null && depGetInnerMethod != null && supportPkgListField != null) {
                                    runCatching {
                                        val depInst = depStaticField.get(null) ?: return@runCatching
                                        val mgr = depGetInnerMethod.invoke(depInst, mixMgrCls) ?: return@runCatching
                                        val list = supportPkgListField.get(mgr) as? MutableList<*> ?: return@runCatching
                                        list.remove(pkg)
                                    }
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
                                if (enabled || yandexEnabled) {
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
                            if (enabled || yandexEnabled) {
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
                            if (enabled || yandexEnabled) {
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

    /**
     * YouTube Music-style grace linger when collapsing a paused Stopwatch/Timer card:
     * when the user collapses an expanded paused TIMER card back to the capsule pill,
     * refresh its auto-hide deadline to `PAUSED_TIMER_COLLAPSE_GRACE_MS` (~8s) so it stays
     * visible briefly as a pill before smoothly fading away.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPausedTimerCollapseGrace(dataCtrlCls: Class<*>) {
        if (!hookedDataControllerClasses.add(dataCtrlCls)) return
        val cl = dataCtrlCls.classLoader ?: return
        val method = dataCtrlCls.declaredMethods.firstOrNull {
            it.name == "handleReasonToDefault" &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType
        }
        if (method != null) {
            runCatching {
                method.isAccessible = true
                module.hook(method)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled && liveEventsEnabled && (timersEnabled || recordingEnabled)) {
                            runCatching {
                                val displayCls = Class.forName(CLASS_ISLAND_DISPLAY_CONTROLLER, false, cl)
                                val displayInst = displayCls.getMethod("getInstance").invoke(null)
                                val cardBean = displayInst?.let { displayCls.getMethod("getCardIsland").invoke(it) }
                                if (cardBean != null) {
                                    val beanCls = cardBean.javaClass
                                    val scene = beanCls.getMethod("getScene").invoke(cardBean) as? String
                                    val isPermanent = beanCls.getMethod("isPermanent").invoke(cardBean) as? Boolean ?: true
                                    if ((scene == "TIMER" || scene == "RECORDING") && !isPermanent) {
                                        val now = System.currentTimeMillis()
                                        beanCls.getMethod("setTimeout", Long::class.javaPrimitiveType)
                                            .invoke(cardBean, now + PAUSED_TIMER_COLLAPSE_GRACE_MS)
                                        val receiverCls = Class.forName(CLASS_ISLAND_DATA_RECEIVER, false, cl)
                                        val receiverInst = receiverCls.getMethod("getInstance").invoke(null)
                                        if (receiverInst != null) {
                                            receiverCls.getMethod("removeAnimationMessage", beanCls)
                                                .invoke(receiverInst, cardBean)
                                            receiverCls.getDeclaredMethod(
                                                "sendAnimationMessage",
                                                beanCls,
                                                Long::class.javaPrimitiveType,
                                            ).apply { isAccessible = true }
                                                .invoke(receiverInst, cardBean, now)
                                        }
                                    }
                                }
                            }
                        }
                        chain.proceed()
                    }
            }
        }

        // CRITICAL: Prevent AtomIslandsDataController's permanent-bean swap (line 172:
        // `if (i3 == 0 && !BUSINESS_WALKMAN.equals(get(1)))`) from demoting BUSINESS_WALKMAN
        // to the circular Side Bubble and promoting our `oh_media_side` bubble to Main Pill!
        // Also strip `oh_media_side` whenever BUSINESS_WALKMAN is absent or >=2 real islands
        // (e.g. Screen Recording + Music) already occupy Main+Side, and enforce `pinnedMainIslandId`
        // so tapping ANY circular Side Island swaps & pins it to Main Pill instead of expanding!
        val handleDataMethod = dataCtrlCls.declaredMethods.firstOrNull {
            it.name == "handleAtomIslandReceiversData" && it.parameterCount == 1
        }
        val updateViewMethod = dataCtrlCls.declaredMethods.firstOrNull {
            it.name == "updateIslandView" && it.parameterCount == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType
        }?.apply { isAccessible = true }
        val receiversField = runCatching {
            dataCtrlCls.getDeclaredField("mAtomIslandReceivers").apply { isAccessible = true }
        }.getOrNull()
        val sortedField = runCatching {
            dataCtrlCls.getDeclaredField("mSortedReceivers").apply { isAccessible = true }
        }.getOrNull()
        val toShowField = runCatching {
            dataCtrlCls.getDeclaredField("mToShow").apply { isAccessible = true }
        }.getOrNull()
        if (handleDataMethod != null && (sortedField != null || toShowField != null)) {
            runCatching {
                handleDataMethod.isAccessible = true
                module.hook(handleDataMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val self = chain.thisObject
                        if (enabled && self != null) {
                            runCatching {
                                @Suppress("UNCHECKED_CAST")
                                val sorted = sortedField?.get(self) as? MutableList<Any>
                                fixDualMediaOrderingInList(sorted, isSortedList = true)
                                @Suppress("UNCHECKED_CAST")
                                val toShow = toShowField?.get(self) as? MutableList<Any>
                                fixDualMediaOrderingInList(toShow, isSortedList = false)
                            }
                        }
                        res
                    }
            }
        }

        // Universal Side-Circle Tap-to-Swap & Pin:
        // When 2 real islands are shown in Dual-Cap mode (e.g. Screen Recording on Main Pill +
        // Music on Side Circle), tapping the Side Circle swaps it into the Main Pill and moves
        // the previous Main Pill into the Side Circle (without expanding the Big Card!), and pins
        // it until the user taps the Side Circle again or the pinned island closes.
        val clickEventMethod = dataCtrlCls.declaredMethods.firstOrNull {
            it.name == "handleIslandClickEvent" &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == Int::class.javaPrimitiveType
        }
        if (clickEventMethod != null && handleDataMethod != null && updateViewMethod != null && receiversField != null) {
            runCatching {
                clickEventMethod.isAccessible = true
                module.hook(clickEventMethod)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val clickType = chain.getArg(0) as? Int ?: -1
                        val self = chain.thisObject
                        if (enabled && tapSideSwitchEnabled && clickType == 5 && self != null) {
                            val swapped = runCatching {
                                val displayCls = Class.forName(CLASS_ISLAND_DISPLAY_CONTROLLER, false, cl)
                                val displayInst = displayCls.getMethod("getInstance").invoke(null)
                                    ?: return@runCatching false
                                val sideBean = displayCls.getMethod("getSideIsland").invoke(displayInst)
                                val mainBean = displayCls.getMethod("getMainIsland").invoke(displayInst)
                                if (sideBean == null || mainBean == null) return@runCatching false
                                val sideId = sideBean.javaClass.getMethod("getId").invoke(sideBean) as? String
                                    ?: return@runCatching false
                                val mainId = mainBean.javaClass.getMethod("getId").invoke(mainBean) as? String
                                if (isSecondaryMediaIslandId(sideId)) return@runCatching false
                                if (isNonDemotableSystemIslandBean(mainBean)) return@runCatching false
                                // Round-robin rotate: promote tapped Side Island to index 0 (Main Pill)
                                // and move previous Main Island to the BACK of the queue so 3+ events
                                // cycle cleanly (A -> B -> C -> A) without ever losing App 1!
                                // Also demote Main Island if it was a transient urgent notification
                                // (e.g. AntiGem / Telegram marquee with priority <= 2) so our tap swap
                                // is not immediately overwritten back by isUrgentIslandBean().
                                synchronized(islandQueueLock) {
                                    demotedUrgentIds.remove(sideId)
                                    if (mainId != null && mainId != sideId) {
                                        demotedUrgentIds.add(mainId)
                                    }
                                    islandQueue.remove(sideId)
                                    if (mainId != null && mainId != sideId) {
                                        islandQueue.remove(mainId)
                                    }
                                    islandQueue.add(0, sideId)
                                    if (mainId != null && mainId != sideId) {
                                        islandQueue.add(mainId)
                                    }
                                }
                                val receivers = receiversField.get(self) ?: return@runCatching false
                                handleDataMethod.invoke(self, receivers)
                                updateViewMethod.invoke(self, 32)
                                true
                            }.getOrDefault(false)
                            if (swapped) {
                                return@intercept null
                            }
                        }
                        chain.proceed()
                    }
            }
        }
    }

    /**
     * Hooks `com.vivo.island.view.CapsuleSwipeHelper.handleSwipe(MotionEvent)` to:
     * 1. Apply live user-configurable swipe sensitivity (`mTouchSlop`, `mSlideAwaySlop`,
     *    `mUpwardsSlop`, and wider horizontal `sSwipeAngle` beyond Vivo's rigid 15°/10°).
     * 2. Optionally allow horizontal swipe left/right directly on the Main Pill (or Side Circle)
     *    to rotate between active media apps or multi-island events without needing to aim for
     *    the small circular Side Bubble!
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookCapsuleSwipeHelper(swipeCls: Class<*>) {
        if (!hookedSwipeHelperClasses.add(swipeCls)) return
        val cl = swipeCls.classLoader ?: return
        val handleSwipeMethod = swipeCls.declaredMethods.firstOrNull {
            it.name == "handleSwipe" &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == android.view.MotionEvent::class.java
        } ?: return

        val fTouchSlop = runCatching { swipeCls.getDeclaredField("mTouchSlop").apply { isAccessible = true } }.getOrNull()
        val fSlideAwaySlop = runCatching { swipeCls.getDeclaredField("mSlideAwaySlop").apply { isAccessible = true } }.getOrNull()
        val fUpwardsSlop = runCatching { swipeCls.getDeclaredField("mUpwardsSlop").apply { isAccessible = true } }.getOrNull()
        val fSwipeAngle = runCatching { swipeCls.getDeclaredField("sSwipeAngle").apply { isAccessible = true } }.getOrNull()
        val fIsDragging = runCatching { swipeCls.getDeclaredField("mIsDragging").apply { isAccessible = true } }.getOrNull()
        val fRealDownX = runCatching { swipeCls.getDeclaredField("mRealDownX").apply { isAccessible = true } }.getOrNull()
        val fRealDownY = runCatching { swipeCls.getDeclaredField("mRealDownY").apply { isAccessible = true } }.getOrNull()
        val fRealDistX = runCatching { swipeCls.getDeclaredField("mRealDistanceX").apply { isAccessible = true } }.getOrNull()
        val fRealDistY = runCatching { swipeCls.getDeclaredField("mRealDistanceY").apply { isAccessible = true } }.getOrNull()
        val fAnimator = runCatching { swipeCls.getDeclaredField("mContainerAnimator").apply { isAccessible = true } }.getOrNull()
        swipeTouchSlopField = fTouchSlop
        swipeSlideAwaySlopField = fSlideAwaySlop
        swipeUpwardsSlopField = fUpwardsSlop

        runCatching {
            handleSwipeMethod.isAccessible = true
            module.hook(handleSwipeMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val self = chain.thisObject
                    val ev = chain.getArg(0) as? android.view.MotionEvent
                    if (self == null || ev == null) {
                        return@intercept chain.proceed()
                    }
                    if (!enabled) {
                        if (ev.actionMasked == android.view.MotionEvent.ACTION_DOWN) {
                            restoreStockSwipeSlops(self)
                        }
                        return@intercept chain.proceed()
                    }
                    val action = ev.actionMasked

                    // On ACTION_DOWN: let Vivo reset state & detect orientation, then apply live sensitivity
                    if (action == android.view.MotionEvent.ACTION_DOWN) {
                        val res = chain.proceed()
                        applyLiveSwipeSensitivity(self, fTouchSlop, fSlideAwaySlop, fUpwardsSlop, fSwipeAngle)
                        return@intercept res
                    }

                    // On ACTION_UP: if horizontal swipe on Main/Side Pill while Dual-Cap (2+ items) is
                    // active, rotate between active apps/events instead of bouncing back or dismissing!
                    if (action == android.view.MotionEvent.ACTION_UP && swipeSwitchEnabled) {
                        val dragMode = runCatching { fIsDragging?.getInt(self) ?: 0 }.getOrDefault(0)
                        if (dragMode == 1 || dragMode == 2) {
                            val distX = runCatching {
                                if (fRealDownX != null) ev.rawX - fRealDownX.getFloat(self)
                                else fRealDistX?.getFloat(self) ?: 0f
                            }.getOrDefault(0f)
                            val distY = runCatching {
                                if (fRealDownY != null) ev.rawY - fRealDownY.getFloat(self)
                                else fRealDistY?.getFloat(self) ?: 0f
                            }.getOrDefault(0f)
                            val absX = kotlin.math.abs(distX)
                            val absY = kotlin.math.abs(distY)
                            val curSlideSlop = runCatching { fSlideAwaySlop?.getInt(self) ?: 90 }.getOrDefault(90)
                            val curTouchSlop = runCatching { fTouchSlop?.getInt(self) ?: 24 }.getOrDefault(24)
                            val curAngle = runCatching { fSwipeAngle?.getInt(self) ?: 15 }.getOrDefault(15)
                            val angle = Math.toDegrees(kotlin.math.atan2(absY.toDouble(), absX.toDouble()))
                            val threshold = maxOf(curSlideSlop * 0.72f, curTouchSlop * 1.4f, 28f)
                            if (absX >= threshold && angle <= curAngle.toDouble()) {
                                val swipeLeft = distX < 0f
                                if (trySwipeRotateActiveIslands(cl, swipeLeft)) {
                                    runCatching {
                                        val anim = fAnimator?.get(self)
                                        anim?.javaClass?.getMethod("handleSwipeOver")?.invoke(anim)
                                    }
                                    runCatching { fIsDragging?.setInt(self, 0) }
                                    return@intercept true
                                }
                            }
                        }
                    }

                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked CapsuleSwipeHelper.handleSwipe (sensitivity & swipe-to-switch)")
        }
    }

    /**
     * Scales `ContainerAnimatorCommon.calculateSwipe(float)` (stock `sqrt(|dx|)`) according to
     * `swipeSensitivityPct` so dragging the Island capsule visibly follows the user's finger
     * much more smoothly/lightly at high sensitivity (e.g. 150–200%) instead of feeling glued!
     */
    @SuppressLint("PrivateApi")
    private fun hookContainerAnimatorSwipeFeel(animCls: Class<*>) {
        if (!hookedAnimatorClasses.add(animCls)) return
        val m = animCls.declaredMethods.firstOrNull {
            it.name == "calculateSwipe" &&
                it.parameterCount == 1 &&
                it.parameterTypes[0] == Float::class.javaPrimitiveType &&
                it.returnType == Float::class.javaPrimitiveType
        } ?: return
        runCatching {
            m.isAccessible = true
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val orig = (chain.proceed() as? Float) ?: return@intercept 0f
                    if (!enabled || swipeSensitivityPct == 100) return@intercept orig
                    val mult = (swipeSensitivityPct / 100f).coerceIn(0.50f, 2.00f)
                    // Amplify visual glide slightly non-linearly so 200% feels effortlessly responsive
                    val visualScale = if (mult >= 1.0f) {
                        1.0f + (mult - 1.0f) * 1.45f
                    } else {
                        0.55f + (mult - 0.5f) * 0.90f
                    }
                    orig * visualScale
                }
            module.log(Log.INFO, TAG, "Hooked ContainerAnimatorCommon.calculateSwipe (live drag glide)")
        }
    }

    private fun restoreStockSwipeSlops(helper: Any) {
        val orig = stockSwipeSlopsByHelper[helper] ?: return
        runCatching {
            swipeTouchSlopField?.setInt(helper, orig[0])
            swipeSlideAwaySlopField?.setInt(helper, orig[1])
            swipeUpwardsSlopField?.setInt(helper, orig[2])
        }
    }

    private fun restoreAllStockSwipeSlops() {
        val snapshot = synchronized(stockSwipeSlopsByHelper) { stockSwipeSlopsByHelper.entries.toList() }
        for ((helper, orig) in snapshot) {
            runCatching {
                swipeTouchSlopField?.setInt(helper, orig[0])
                swipeSlideAwaySlopField?.setInt(helper, orig[1])
                swipeUpwardsSlopField?.setInt(helper, orig[2])
            }
        }
    }

    private fun applyLiveSwipeSensitivity(
        helper: Any,
        fTouchSlop: java.lang.reflect.Field?,
        fSlideAwaySlop: java.lang.reflect.Field?,
        fUpwardsSlop: java.lang.reflect.Field?,
        fSwipeAngle: java.lang.reflect.Field?,
    ) {
        val sens = swipeSensitivityPct.coerceIn(50, 200)
        val orig = stockSwipeSlopsByHelper.getOrPut(helper) {
            intArrayOf(
                runCatching { fTouchSlop?.getInt(helper) ?: 24 }.getOrDefault(24),
                runCatching { fSlideAwaySlop?.getInt(helper) ?: 96 }.getOrDefault(96),
                runCatching { fUpwardsSlop?.getInt(helper) ?: 72 }.getOrDefault(72),
            )
        }
        val slopFactor = (100f / sens.toFloat()).coerceIn(0.45f, 2.0f)
        runCatching {
            fTouchSlop?.setInt(helper, (orig[0] * slopFactor).toInt().coerceAtLeast(8))
            fSlideAwaySlop?.setInt(helper, (orig[1] * slopFactor).toInt().coerceAtLeast(24))
            fUpwardsSlop?.setInt(helper, (orig[2] * slopFactor).toInt().coerceAtLeast(20))
            if (fSwipeAngle != null) {
                val stockAngle = fSwipeAngle.getInt(null)
                val isPortrait = stockAngle >= 13
                val tunedAngle = if (isPortrait) {
                    (15f + (sens - 100) * 0.20f).toInt().coerceIn(10, 38)
                } else {
                    (10f + (sens - 100) * 0.18f).toInt().coerceIn(8, 30)
                }
                fSwipeAngle.setInt(null, tunedAngle)
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun trySwipeRotateActiveIslands(cl: ClassLoader, forward: Boolean): Boolean {
        return runCatching {
            val displayCls = Class.forName(CLASS_ISLAND_DISPLAY_CONTROLLER, false, cl)
            val displayInst = displayCls.getMethod("getInstance").invoke(null) ?: return@runCatching false
            val sideBean = displayCls.getMethod("getSideIsland").invoke(displayInst)
            val mainBean = displayCls.getMethod("getMainIsland").invoke(displayInst)
            if (sideBean == null || mainBean == null) return@runCatching false
            val sideId = sideBean.javaClass.getMethod("getId").invoke(sideBean) as? String
                ?: return@runCatching false
            val mainId = mainBean.javaClass.getMethod("getId").invoke(mainBean) as? String

            // Case 1: Dual/Multi-Media Side Bubble -> fire swap PendingIntent owned by SystemUI
            if (isSecondaryMediaIslandId(sideId)) {
                val pi = runCatching {
                    sideBean.javaClass.getMethod("getClickIslandResp").invoke(sideBean) as? PendingIntent
                }.getOrNull() ?: runCatching {
                    sideBean.javaClass.getMethod("getRightButtonPendingIntent").invoke(sideBean) as? PendingIntent
                }.getOrNull() ?: return@runCatching false
                pi.send()
                return@runCatching true
            }

            // Case 2: Multi-Event (e.g. Screen Recording + Music + Stopwatch) -> rotate islandQueue
            if (isNonDemotableSystemIslandBean(mainBean)) return@runCatching false
            synchronized(islandQueueLock) {
                if (!forward && islandQueue.size >= 3) {
                    val lastId = islandQueue.removeAt(islandQueue.lastIndex)
                    demotedUrgentIds.remove(lastId)
                    if (mainId != null && mainId != lastId) {
                        demotedUrgentIds.add(mainId)
                    }
                    islandQueue.add(0, lastId)
                } else {
                    demotedUrgentIds.remove(sideId)
                    if (mainId != null && mainId != sideId) {
                        demotedUrgentIds.add(mainId)
                    }
                    islandQueue.remove(sideId)
                    if (mainId != null && mainId != sideId) {
                        islandQueue.remove(mainId)
                    }
                    islandQueue.add(0, sideId)
                    if (mainId != null && mainId != sideId) {
                        islandQueue.add(mainId)
                    }
                }
            }
            val dataCtrlCls = Class.forName(CLASS_ISLAND_DATA_CONTROLLER, false, cl)
            val dataCtrlInst = dataCtrlCls.getMethod("getInstance").invoke(null) ?: return@runCatching false
            val receiversField = dataCtrlCls.getDeclaredField("mAtomIslandReceivers").apply { isAccessible = true }
            val receivers = receiversField.get(dataCtrlInst) ?: return@runCatching false
            val handleDataMethod = dataCtrlCls.declaredMethods.firstOrNull {
                it.name == "handleAtomIslandReceiversData" && it.parameterCount == 1
            }?.apply { isAccessible = true } ?: return@runCatching false
            val updateViewMethod = dataCtrlCls.declaredMethods.firstOrNull {
                it.name == "updateIslandView" && it.parameterCount == 1 &&
                    it.parameterTypes[0] == Int::class.javaPrimitiveType
            }?.apply { isAccessible = true } ?: return@runCatching false
            handleDataMethod.invoke(dataCtrlInst, receivers)
            updateViewMethod.invoke(dataCtrlInst, 32)
            true
        }.getOrDefault(false)
    }

    private fun isSecondaryMediaIslandId(id: String?): Boolean {
        if (id.isNullOrEmpty()) return false
        return id.contains(NOTIF_TAG_MEDIA_SIDE) ||
            id.contains("|com.android.systemui|$NOTIF_ID_SECONDARY_MEDIA|") ||
            id.contains("|com.vivo.systemuiplugin|$NOTIF_ID_SECONDARY_MEDIA|")
    }

    /**
     * Detects whether this ROM's `AtomIslandsBean` uses OriginOS 5's descending priority scale
     * (`PRIORITY_TRANSPORT=6`, `PRIORITY_SYSTEM_ICON=5`, `PRIORITY_SUGGESTION_ACTIVE=4`,
     * `PRIORITY_SUGGESTION_PASSIVE=3`, `PRIORITY_SUPER_X=2`, `PRIORITY_WALKMAN=1`; higher int =
     * higher priority, no `getTempPriority()`) vs OriginOS 6/7's ascending scale
     * (`PRIORITY_LEVEL_ONE=1` .. `PRIORITY_LEVEL_FIVE=5` + `getTempPriority()`; lower int =
     * higher priority).
     */
    private fun usesHigherIntPriority(beanClass: Class<*>): Boolean {
        islandUsesHigherIntPriority?.let { return it }
        val detected = runCatching {
            val hasTempPriority = runCatching { beanClass.getMethod("getTempPriority") }.isSuccess
            if (hasTempPriority) {
                false
            } else {
                val sysIconPrio = runCatching {
                    beanClass.getField("PRIORITY_SYSTEM_ICON").getInt(null)
                }.getOrNull()
                val superXPrio = runCatching {
                    beanClass.getField("PRIORITY_SUPER_X").getInt(null)
                }.getOrNull()
                if (sysIconPrio != null && superXPrio != null) {
                    sysIconPrio > superXPrio
                } else {
                    Build.VERSION.SDK_INT <= 35
                }
            }
        }.getOrDefault(Build.VERSION.SDK_INT <= 35)
        islandUsesHigherIntPriority = detected
        return detected
    }

    /**
     * Exclusive single-capsule and system-icon islands (`atomIslandsType == 1`, e.g.
     * `battery_charging`, `battery_low`, `mute`, `ringing`, `vibrate`, `BUSINESS_SYSTEM_ICON`,
     * `BUSINESS_TRANSPORT`, `BUSINESS_EMERGENCY_EVENT`) MUST stay ahead of regular capsules in
     * stock comparator order and MUST NEVER be demoted to index 1 (Side Bubble). On OriginOS 5,
     * `AtomIslandsInfo` only checks `mMainIsland.getAtomIslandsType() == 1`, so placing a type-1
     * bean at index 1 renders a broken secondary black circle beside the active capsule.
     */
    private fun isNonDemotableSystemIslandBean(bean: Any): Boolean {
        val cls = bean.javaClass
        val islandType = runCatching {
            cls.getMethod("getAtomIslandsType").invoke(bean) as? Int
        }.getOrDefault(2)
        if (islandType == 1) return true
        val biz = runCatching { cls.getMethod("getBusinessKey").invoke(bean) as? String }.getOrNull()
        return biz == "BUSINESS_SYSTEM_ICON" ||
            biz == "BUSINESS_TRANSPORT" ||
            biz == "BUSINESS_EMERGENCY_EVENT"
    }

    private fun isUrgentIslandBean(bean: Any): Boolean {
        if (isNonDemotableSystemIslandBean(bean)) return true
        val cls = bean.javaClass
        val scene = runCatching { cls.getMethod("getScene").invoke(bean) as? String }.getOrNull()
        val forceCard = runCatching {
            (cls.getMethod("forceShowCard").invoke(bean) as? Boolean) == true
        }.getOrDefault(false)
        if (forceCard || scene == "INCALLING" || scene == "CONTACTS" || scene == "MMS") return true
        val permanent = runCatching {
            (cls.getMethod("isPermanent").invoke(bean) as? Boolean) == true
        }.getOrDefault(false)
        if (permanent) return false
        val priority = runCatching {
            cls.getMethod("getPriority").invoke(bean) as? Int
        }.getOrNull() ?: return false
        // Transient short alerts (e.g. 1-tap OTP, Charging flash, Bluetooth connect) temporarily
        // surface at index 0 and auto-return to App 1 once they expire.
        return if (usesHigherIntPriority(cls)) {
            // OriginOS 5: 6=TRANSPORT, 5=SYSTEM_ICON, 4=SUGGESTION_ACTIVE, 3=PASSIVE, 2=SUPER_X, 1=WALKMAN
            priority >= 4
        } else {
            // OriginOS 6/7: 1=highest .. 5=lowest (respect getTempPriority() when != -1)
            val tempPriority = runCatching {
                cls.getMethod("getTempPriority").invoke(bean) as? Int
            }.getOrNull()
            val effPriority = if (tempPriority != null && tempPriority != -1) tempPriority else priority
            effPriority <= 2
        }
    }

    private fun fixDualMediaOrderingInList(list: MutableList<Any>?, isSortedList: Boolean) {
        if (list.isNullOrEmpty()) {
            if (isSortedList) {
                synchronized(islandQueueLock) {
                    islandQueue.clear()
                    demotedUrgentIds.clear()
                }
            }
            return
        }
        var sideBean: Any? = null
        val realBeans = ArrayList<Any>(list.size)
        val realIds = ArrayList<String>(list.size)
        var hasWalkman = false
        for (bean in list) {
            val id = runCatching { bean.javaClass.getMethod("getId").invoke(bean) as? String }.getOrNull()
            val biz = runCatching { bean.javaClass.getMethod("getBusinessKey").invoke(bean) as? String }.getOrNull()
            if (isSecondaryMediaIslandId(id)) {
                sideBean = bean
            } else {
                realBeans.add(bean)
                realIds.add(id ?: "")
                if (biz == "BUSINESS_WALKMAN") {
                    hasWalkman = true
                }
            }
        }

        // When both Swipe-to-Switch and Tap-Side-to-Switch are OFF, keep real islands in 100%
        // stock AtomIslandsComparator order and only guard synthetic `oh_media_side` placement.
        if (!swipeSwitchEnabled && !tapSideSwitchEnabled) {
            if (isSortedList) {
                synchronized(islandQueueLock) {
                    islandQueue.clear()
                    demotedUrgentIds.clear()
                }
            }
            if (sideBean == null) return
            val rebuilt = ArrayList<Any>(realBeans.size + 1)
            rebuilt.addAll(realBeans)
            val hasExclusive = realBeans.any { isNonDemotableSystemIslandBean(it) }
            if (hasWalkman && realBeans.size == 1 && !hasExclusive) {
                rebuilt.add(sideBean)
            }
            list.clear()
            list.addAll(rebuilt)
            return
        }

        // Sync round-robin queue of non-urgent (or user-demoted urgent) real islands:
        // App 1 stays at queue[0] (Main Pill); App 2, App 3... append to the back so opening
        // new events never overwrites App 1 unless the user taps the Side Circle to rotate!
        val orderedIds: List<String>
        val demotedSnapshot: Set<String>
        synchronized(islandQueueLock) {
            if (isSortedList) {
                val presentSet = realIds.filterTo(HashSet()) { it.isNotEmpty() }
                islandQueue.retainAll(presentSet)
                demotedUrgentIds.retainAll(presentSet)
                for (i in realBeans.indices) {
                    val bean = realBeans[i]
                    val id = realIds[i]
                    val nonDemotable = isNonDemotableSystemIslandBean(bean)
                    if (nonDemotable && id.isNotEmpty()) {
                        demotedUrgentIds.remove(id)
                        islandQueue.remove(id)
                        continue
                    }
                    val treatAsUrgent = isUrgentIslandBean(bean) && id !in demotedUrgentIds
                    if (id.isNotEmpty() && id !in islandQueue && !treatAsUrgent) {
                        islandQueue.add(id)
                    }
                }
            }
            orderedIds = ArrayList(islandQueue)
            demotedSnapshot = HashSet(demotedUrgentIds)
        }

        val exclusiveBeans = ArrayList<Any>()
        val urgentBeans = ArrayList<Any>()
        val queuedById = HashMap<String, Any>()
        val unqueuedBeans = ArrayList<Any>()
        for (i in realBeans.indices) {
            val bean = realBeans[i]
            val id = realIds[i]
            if (isNonDemotableSystemIslandBean(bean)) {
                exclusiveBeans.add(bean)
            } else if (isUrgentIslandBean(bean) && id !in demotedSnapshot) {
                urgentBeans.add(bean)
            } else if (id.isNotEmpty()) {
                queuedById[id] = bean
            } else {
                unqueuedBeans.add(bean)
            }
        }

        val rebuilt = ArrayList<Any>(list.size)
        rebuilt.addAll(exclusiveBeans)
        rebuilt.addAll(urgentBeans)
        for (qid in orderedIds) {
            queuedById.remove(qid)?.let { rebuilt.add(it) }
        }
        rebuilt.addAll(queuedById.values)
        rebuilt.addAll(unqueuedBeans)

        // Include our synthetic 2nd-media Side Bubble ONLY when Music is the sole real island
        // (realBeans.size == 1 && hasWalkman && exclusiveBeans.isEmpty()). When >=2 real islands
        // exist (e.g. Recording + Music), those real islands occupy Main + Side cleanly without flicker!
        if (sideBean != null && hasWalkman && realBeans.size == 1 && exclusiveBeans.isEmpty()) {
            rebuilt.add(sideBean)
        }

        list.clear()
        list.addAll(rebuilt)
    }

    private fun handleNotificationPosted(sbn: StatusBarNotification, cl: ClassLoader?) {
        val pkg = sbn.packageName ?: return
        if (pkg.isEmpty()) return
        val notif = sbn.notification ?: return
        val extras = notif.extras ?: Bundle().also { notif.extras = it }

        // Already processed by us in this delivery pass (onNotificationPosted -> addAtomIslandElementToShow)
        if (extras.getBoolean(KEY_SYNTHETIC_PROCESSED, false)) return

        // Track which player Vivo's native MusicWidgetMix is currently displaying on Main Island
        // by reading its `island.superx.landingInfo` JSON (`"mPkgName":"..."`) so Side Bubble
        // never duplicates the Main Island player!
        if (pkg == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET) {
            val island = extras.getBundle(KEY_SUPERX_ISLAND)
            val landing = island?.getString("island.superx.landingInfo")
            val parsedPkg = landing?.let { extractJsonStringField(it, "mPkgName") }
                ?.substringBefore(':')
                ?.takeIf { it.isNotEmpty() }
            if (parsedPkg != null && parsedPkg != vivoMainMusicPkg) {
                vivoMainMusicPkg = parsedPkg
                if (parsedPkg.equals(pendingMediaSwapPkg, ignoreCase = true)) {
                    pendingMediaSwapPkg = null
                    pendingMediaSwapUntilMs = 0L
                }
                val mediaCtx = resolveContext(cl ?: pluginClassLoader)
                if (mediaCtx != null && enabled && musicEnabled) {
                    ensureDualMediaTracker(mediaCtx)
                    mainHandler.post { refreshDualMediaState(mediaCtx) }
                }
            }
        }

        // Never overwrite a real first-party Vivo SuperX / Atomic Island notification
        if (extras.containsKey(KEY_SUPERX_ISLAND) && !extras.getBoolean(KEY_SYNTHETIC_ISLAND, false)) {
            return
        }

        val key = sbn.key

        // Yandex Maps / Navigator turn-by-turn hints (dedicated feature, independent of Island All Apps)
        if (yandexEnabled && pkg in YANDEX_NAV_PACKAGES) {
            if (handleYandexNavigation(sbn, notif, extras, key)) {
                extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                return
            }
        }
        if (!enabled) return

        // Never clash with native Music Atomic Island (handled by MusicIslandHook in com.vivo.musicwidgetmix),
        // but kick off our dual-media Side-Bubble tracker so 2 simultaneous players show a tappable
        // circular side switcher bubble!
        if (isMediaNotification(pkg, notif, extras)) {
            if (key != null && pkg != FeatureRegistry.PKG_VIVO_MUSIC_WIDGET) {
                activeMediaNotifKeys.computeIfAbsent(pkg.substringBefore(':')) {
                    ConcurrentHashMap.newKeySet()
                }.add(key)
            }
            val mediaCtx = resolveContext(cl ?: pluginClassLoader)
            if (mediaCtx != null && enabled && musicEnabled) {
                ensureDualMediaTracker(mediaCtx)
                mainHandler.post { refreshDualMediaState(mediaCtx) }
            }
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

        // 1. Live Events (Downloads / Ongoing VoIP Calls / Timers / Taxi & Delivery)
        if (liveEventsEnabled) {
            if (downloadsEnabled && (isTargeted || pkg == PKG_DOWNLOAD_PROVIDER) && !isDownloadBlacklisted(pkg)) {
                if (handleDownload(ctx, sbn, notif, extras, key)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
            }
            if (callsEnabled && (isTargeted || pkg in VOIP_CALL_PACKAGES)) {
                if (handleCall(ctx, sbn, notif, extras, key)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
            }
            if (timersEnabled && (isTargeted || pkg.contains("clock", ignoreCase = true) || pkg.contains("timer", ignoreCase = true))) {
                if (handleTimer(ctx, sbn, notif, extras, key, cl)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
            }
            if (recordingEnabled && isRecordingCandidate(pkg, sbn, notif, extras)) {
                if (handleRecording(ctx, sbn, notif, extras, key)) {
                    extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
                    return
                }
            }
            if (taxiEnabled && (pkg in TAXI_PACKAGES || pkg in DELIVERY_PACKAGES)) {
                if (handleTaxiDelivery(ctx, sbn, notif, extras, key)) {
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
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val summary = formatCompactIslandSummary(ctx, pkg, title, text) ?: return

        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return
        val clickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val expand = shouldExpandCard(pkg)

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
            if (expand) {
                val cardTitle = title.ifEmpty { resolveAppLabel(ctx, pkg) }
                val cardBody = bigText.ifEmpty { text }.ifEmpty { summary }
                val baseInfos = buildCardBaseInfos(icon, cardTitle, cardBody, notif)
                applyExpandableCardExtras(extras, this, baseInfos, clickPi, scene = "MSG", priority = null)
            } else if (clickPi != null) {
                putParcelable("island.superx.clickResp", clickPi)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", durationSec)
            // islandType = 1 (TypeInfo.ACTIVE_SUGGESTION) + islandShowType = 2 (ATOM_ISLAND_COMBINATION):
            // - Beats Music (priority 4) & Live (priority 3) with priority 2 and auto-dismisses after showTime.
            // - Moves active Music / Live capsule into the small circular side bubble (mSideIsland) instead
            //   of covering/hiding it, then smoothly expands Music back when this notification expires!
            putInt("island.superx.islandType", 1)
            putInt("island.superx.islandShowType", 2)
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

    private fun handleYandexNavigation(
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val pkg = sbn.packageName ?: return false
        // Navigation hints are ongoing/foreground notifications; skip transient Yandex promos.
        if ((notif.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) == 0) {
            return false
        }
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val ctx = resolveContext(pluginClassLoader)
        val rv = extractYandexNavRemoteViews(ctx, pkg, notif)

        val extrasManeuver = text.ifEmpty { bigText }
        val extrasPrimary = title
        // Yandex custom nav view fields: titleView = distance to maneuver ("200 м"),
        // descriptionView = maneuver action ("Направо"); standard notification extras carry the same pair.
        val maneuver = extrasManeuver.takeIf { it.isNotEmpty() && !isNavDistance(it) }
            ?: rv.description.takeIf { it.isNotEmpty() && !isNavDistance(it) }
            ?: rv.title.takeIf { it.isNotEmpty() && !isNavDistance(it) }
            ?: extrasPrimary
        val distanceToTurn = listOf(rv.title, rv.top, extrasPrimary, extrasManeuver)
            .firstOrNull {
                it.isNotEmpty() && isNavDistance(it) &&
                    !it.equals(maneuver, ignoreCase = true) &&
                    !it.equals(rv.remainingDistance, ignoreCase = true)
            }
            ?: extrasPrimary.takeIf {
                it.isNotEmpty() && !it.equals(maneuver, ignoreCase = true) &&
                    !it.equals(rv.remainingDistance, ignoreCase = true)
            }.orEmpty()
        val road = listOf(rv.description, rv.title, rv.top, extrasManeuver)
            .firstOrNull {
                it.isNotEmpty() && !isNavDistance(it) &&
                    !it.equals(maneuver, ignoreCase = true) &&
                    !it.equals(distanceToTurn, ignoreCase = true) &&
                    !it.equals(extrasPrimary, ignoreCase = true)
            }.orEmpty()
        val etaFallback = subText.takeIf {
            it.isNotEmpty() && !it.equals(maneuver, ignoreCase = true) && !it.equals(road, ignoreCase = true)
        }.orEmpty()
        val remainingDistance = rv.remainingDistance
        val remainingTime = rv.remainingTime
        val arrivalTime = rv.arrivalTime
        val trafficLight = rv.trafficLight
        val warning = rv.locationWarning

        val extraHints = LinkedHashSet<String>()
        for (k in extras.keySet()) {
            val lk = k.lowercase(Locale.ROOT)
            if (!lk.contains("lane") && !lk.contains("traffic") && !lk.contains("light") && !lk.contains("signal")) continue
            val v = extras.get(k)?.toString()?.trim().orEmpty()
            if (v.isNotEmpty() && v.length <= 24 && v != maneuver && v != road && v != etaFallback) extraHints.add(v)
        }
        if (maneuver.isEmpty() && road.isEmpty() && etaFallback.isEmpty() && distanceToTurn.isEmpty() &&
            remainingDistance.isEmpty() && remainingTime.isEmpty() && arrivalTime.isEmpty() &&
            trafficLight.isEmpty() && warning.isEmpty() && extraHints.isEmpty()
        ) return false

        Log.d(TAG, "Yandex RV fields: top='${rv.top}', title='${rv.title}', desc='${rv.description}', " +
            "remainDist='${rv.remainingDistance}', arrival='${rv.arrivalTime}', remainTime='${rv.remainingTime}', " +
            "traffic='${rv.trafficLight}', warning='${rv.locationWarning}', icon=${rv.icon != null}, raw=${rv.debug}")

        // Compact pill (one-line marquee): maneuver · distance · remaining time · road.
        val summaryParts = ArrayList<String>()
        fun addSummaryPart(raw: String, maxLen: Int = 20) {
            val part = raw.trim()
            if (part.isEmpty() || part.length > 80) return
            if (summaryParts.any { it.equals(part, ignoreCase = true) }) return
            val capped = if (part.length > maxLen) part.take((maxLen - 1).coerceAtLeast(1)) + "…" else part
            if (summaryParts.none { it.equals(capped, ignoreCase = true) }) summaryParts.add(capped)
        }
        addSummaryPart(maneuver, 18)
        addSummaryPart(distanceToTurn, 10)
        addSummaryPart(remainingTime, 10)
        addSummaryPart(road, 20)
        addSummaryPart(remainingDistance, 10)
        addSummaryPart(trafficLight, 14)
        addSummaryPart(etaFallback, 18)
        if (summaryParts.isEmpty() && extraHints.isNotEmpty()) addSummaryPart(extraHints.first(), 24)
        var summary = summaryParts.joinToString(" · ")
        if (summary.length > 48) summary = summary.take(47) + "…"

        val icon = rv.icon?.takeIf { !it.isRecycled }?.let { Icon.createWithBitmap(it) }
            ?: resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false
        val clickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val expand = shouldExpandCard(pkg)

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon) // Yandex maneuver arrow when available
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", summary)
        }
        val islandBundle = Bundle().apply {
            // Universal cross-version templates: left 1(icon)->3, right 4(text)->7 on OS5 (and 101/102 on OS6 per hook notes).
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (expand) {
                val cardTitle = buildString {
                    val main = maneuver.ifEmpty { road.ifEmpty { distanceToTurn.ifEmpty { etaFallback.ifEmpty { resolveAppLabel(ctx, pkg) ?: "" } } } }
                    append(main)
                    if (distanceToTurn.isNotEmpty() && !distanceToTurn.equals(main, ignoreCase = true) &&
                        !distanceToTurn.equals(maneuver, ignoreCase = true)
                    ) {
                        append(" · ").append(distanceToTurn)
                    }
                }
                val cardBodyParts = ArrayList<String>()
                fun addBodyPart(raw: String, maxLen: Int = 28) {
                    val part = raw.trim()
                    if (part.isEmpty() || part.length > 90) return
                    if (part.equals(cardTitle, ignoreCase = true)) return
                    if (cardBodyParts.any { it.equals(part, ignoreCase = true) }) return
                    val capped = if (part.length > maxLen) part.take((maxLen - 1).coerceAtLeast(1)) + "…" else part
                    cardBodyParts.add(capped)
                }
                addBodyPart(road, 34)
                addBodyPart(remainingDistance, 12)
                addBodyPart(remainingTime, 12)
                if (arrivalTime.isNotEmpty()) {
                    val arrivalLabel = if (Locale.getDefault().language.lowercase(Locale.ROOT) == "ru") {
                        "прибытие $arrivalTime"
                    } else {
                        "ETA $arrivalTime"
                    }
                    addBodyPart(arrivalLabel, 20)
                }
                addBodyPart(trafficLight, 20)
                addBodyPart(warning, 28)
                for (hint in extraHints) addBodyPart(hint, 24)
                if (cardBodyParts.isEmpty()) addBodyPart(etaFallback, 36)
                if (cardBodyParts.isEmpty()) addBodyPart(summary, 48)
                val cardBody = cardBodyParts.joinToString(" · ").ifEmpty { summary }
                Log.d(TAG, "Yandex island: compact='$summary' card='$cardTitle' / '$cardBody'")
                val baseInfos = buildCardBaseInfos(icon, cardTitle.ifEmpty { summary }, cardBody, notif)
                applyExpandableCardExtras(extras, this, baseInfos, clickPi, scene = "NAVIGATION", priority = 3)
            } else if (clickPi != null) {
                putParcelable("island.superx.clickResp", clickPi)
                putInt("island.superx.islandClick", 1)
            }
            // Keep the navigation hint visible while the notification is ongoing.
            putBoolean("island.superx.permanent", true)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.showTime", 30)
            // Type 1 (ACTIVE_SUGGESTION) + showType 2: coexists with music/live side bubble.
            putInt("island.superx.islandType", 1)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "ORIGINHOOKS_YANDEX_NAV")
            putString("island.superx.scene", "NAVIGATION") // triggerScene for controller
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putString("notification.superx.scene", "NAVIGATION")
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        if (key != null) {
            ongoingLiveTrackers.add(key)
            syntheticKeys.add(key)
        }
        return true
    }

    private data class YandexNavRemoteViews(
        val top: String = "",
        val title: String = "",
        val description: String = "",
        val remainingDistance: String = "",
        val arrivalTime: String = "",
        val remainingTime: String = "",
        val trafficLight: String = "",
        val locationWarning: String = "",
        val icon: Bitmap? = null,
        val debug: String = "",
    )

    private fun isNavDistance(value: String): Boolean {
        val s = value.trim().lowercase(Locale.ROOT)
        if (s.isEmpty()) return false
        if (s.startsWith("через ") || s.startsWith("in ")) return true
        return Regex("^\\d+(?:[.,]\\d+)?\\s*(?:м|км|m|km|mi|ft|yd)\\b.*").matches(s)
    }

    private fun rvField(obj: Any, vararg names: String): Any? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null) {
            for (name in names) {
                val field = runCatching { cls!!.getDeclaredField(name) }.getOrNull() ?: continue
                runCatching { field.isAccessible = true }.onFailure {
                    Log.w(TAG, "RV field access failed: ${field.name}: $it")
                }
                return runCatching { field.get(obj) }.getOrNull()
            }
            cls = cls.superclass
        }
        return null
    }

    /**
     * Yandex Maps navigation notification exposes only distance/maneuver via standard extras;
     * the road, remaining route time/distance and arrival time live in its custom bigContentView
     * RemoteViews (layout redesign_bg_guidance_notification_flat). Read the RemoteViews action list
     * directly (no inflation) so the island can mirror those fields.
     */
    private fun extractYandexNavRemoteViews(ctx: Context?, pkg: String, notif: Notification): YandexNavRemoteViews {
        val rv: RemoteViews = notif.bigContentView ?: notif.contentView ?: return YandexNavRemoteViews()
        val actions = rvField(rv, "mActions", "actions") as? List<*> ?: return YandexNavRemoteViews()
        val texts = LinkedHashMap<Int, String>()
        val hidden = HashSet<Int>()
        val bitmaps = HashMap<Int, Bitmap>()
        val debug = ArrayList<String>()
        for (a in actions) {
            if (a == null) continue
            val cls = a.javaClass.simpleName
            val viewId = (rvField(a, "mViewId", "viewId", "mBitmapId", "bitmapId") as? Int) ?: -1
            val method = rvField(a, "mMethodName", "methodName") as? String
            if (viewId > 0 && method != null) debug.add("$cls:${Integer.toHexString(viewId)}:$method")
            when {
                method == "setVisibility" -> {
                    val v = rvField(a, "mValue", "value") as? Int
                    if (viewId > 0 && v != null) {
                        if (v == View.VISIBLE) hidden.remove(viewId) else hidden.add(viewId)
                    }
                }
                method == "setText" -> {
                    val v = rvField(a, "mValue", "value")
                    val s = (v as? CharSequence)?.toString()?.trim().orEmpty()
                    if (viewId > 0 && s.isNotEmpty()) texts[viewId] = s
                }
                method != null && method.startsWith("setImage") -> {
                    val bmp = (rvField(a, "mBitmap", "bitmap") as? Bitmap) ?: (rvField(a, "mValue", "value") as? Bitmap)
                    if (viewId > 0 && bmp != null && !bmp.isRecycled) {
                        bitmaps[viewId] = bmp
                    } else if (viewId > 0 && method == "setImageResource") {
                        val resId = rvField(a, "mValue", "value") as? Int
                        if (resId != null && resId != 0 && ctx != null) {
                            runCatching {
                                val res = ctx.packageManager.getResourcesForApplication(pkg)
                                val d = res.getDrawable(resId, null) ?: return@runCatching
                                bitmaps[viewId] = drawableToSquareBitmap(d, ICON_BITMAP_SIZE_PX)
                            }
                        }
                    } else if (viewId > 0 && method == "setImageIcon" && ctx != null) {
                        val icon = rvField(a, "mValue", "value") as? Icon
                        if (icon != null) {
                            runCatching {
                                val d = icon.loadDrawable(ctx) ?: return@runCatching
                                bitmaps[viewId] = drawableToSquareBitmap(d, ICON_BITMAP_SIZE_PX)
                            }
                        }
                    }
                }
            }
        }
        val visibleTexts = texts.filterKeys { it !in hidden }
        // Resolve Yandex Maps notification view IDs by entry name first so APK updates that
        // renumber resources keep working; legacy hardcoded IDs remain as fallbacks.
        val res = ctx?.let { runCatching { it.packageManager.getResourcesForApplication(pkg) }.getOrNull() }
        val idByName = HashMap<String, Int>()
        fun registerId(id: Int) {
            if (id <= 0 || res == null || idByName.size > 64) return
            val name = runCatching { res.getResourceEntryName(id) }.getOrNull() ?: return
            idByName.putIfAbsent(name, id)
        }
        (visibleTexts.keys + bitmaps.keys).forEach { registerId(it) }
        listOf(
            0x7f0b2088, 0x7f0b203e, 0x7f0b07cb, 0x7f0b192f, 0x7f0b201b, 0x7f0b1930,
            0x7f0b20c4, 0x7f0b20ca, 0x7f0b0f8e, 0x7f0b1801, 0x7f0b1802, 0x7f0b1bf2, 0x7f0b1bf3,
        ).forEach { registerId(it) }
        fun textValue(name: String, fallbackId: Int): String =
            idByName[name]?.let { visibleTexts[it] }?.takeIf { it.isNotEmpty() }
                ?: visibleTexts[fallbackId].orEmpty()
        fun bitmapValue(name: String, fallbackId: Int): Bitmap? =
            idByName[name]?.let { bitmaps[it] } ?: bitmaps[fallbackId]
        val top = textValue("topDescriptionView", 0x7f0b2088)
        val title = textValue("titleView", 0x7f0b203e)
        val description = textValue("descriptionView", 0x7f0b07cb)
        val remainingDistance = textValue("remainingDistanceView", 0x7f0b192f)
        val arrivalTime = textValue("timeOfArrivalView", 0x7f0b201b)
        val remainingTime = textValue("remainingTimeView", 0x7f0b1930)
        val trafficLight = textValue("traffic_light_data", 0x7f0b20c4)
            .ifEmpty { textValue("traffic_light_data_expanded", 0x7f0b20ca) }
        val locationWarning = textValue("location_quality_warning", 0x7f0b0f8e)
        val icon = bitmapValue("primaryIcon", 0x7f0b1801)
            ?: bitmapValue("primaryIconTinted", 0x7f0b1802)
            ?: bitmapValue("secondaryIcon", 0x7f0b1bf2)
            ?: bitmapValue("secondaryIconTinted", 0x7f0b1bf3)
        val textDebug = visibleTexts.entries.joinToString(",") { "${Integer.toHexString(it.key)}=${it.value}" }
        val bmpDebug = bitmaps.keys.joinToString(",") { Integer.toHexString(it) }
        return YandexNavRemoteViews(
            top = top,
            title = title,
            description = description,
            remainingDistance = remainingDistance,
            arrivalTime = arrivalTime,
            remainingTime = remainingTime,
            trafficLight = trafficLight,
            locationWarning = locationWarning,
            icon = icon,
            debug = "texts={$textDebug} bitmaps={$bmpDebug} actions={${debug.take(30).joinToString(",")}}",
        )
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
            putCharSequence("island.superx.rightInfo.content", "OTP $code")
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
            putInt("island.superx.islandShowType", 2)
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
            registeredOtpReceiver = receiver
            otpReceiverCtx = appCtx
        }.onFailure {
            otpReceiverRegistered.set(false)
        }
    }

    private fun extractOtpCode(rawText: String): String? {
        val lower = rawText.lowercase(Locale.ROOT)
        var keywordPos = -1
        for (kw in OTP_KEYWORDS) {
            val idx = lower.indexOf(kw)
            if (idx >= 0 && (keywordPos < 0 || idx < keywordPos)) {
                keywordPos = idx
            }
        }
        if (keywordPos < 0) return null

        // Strip URLs, phone numbers, masked cards/accounts, order refs, dates/times, and currency amounts
        val cleaned = rawText
            .replace(URL_STRIP_REGEX, " ")
            .replace(PHONE_STRIP_REGEX, " ")
            .replace(CARD_ACCOUNT_STRIP_REGEX, " ")
            .replace(ORDER_ID_STRIP_REGEX, " ")
            .replace(DATE_TIME_STRIP_REGEX, " ")
            .replace(CURRENCY_STRIP_REGEX, " ")

        // 0. Google / Apple / standard prefixed OTP formats: "G-123456", "G 123456"
        val prefixed = OTP_PREFIXED_PATTERN.matcher(cleaned)
        if (prefixed.find()) {
            val digits = prefixed.group(1).orEmpty()
            if (digits.length in 5..8 && !isLikelyYear(digits)) return digits
        }

        // 1. Grouped 6-digit codes like "123-456" or "123 456"
        val groupedMatcher = OTP_GROUPED_PATTERN.matcher(cleaned)
        if (groupedMatcher.find()) {
            val digits = groupedMatcher.group(1).orEmpty() + groupedMatcher.group(2).orEmpty()
            if (digits.length == 6 && !isLikelyYear(digits)) return digits
        }

        // 2. Score standalone 4..8 digit candidates by length (6 preferred) & proximity to OTP keyword
        val matcher = OTP_DIGITS_PATTERN.matcher(cleaned)
        var bestCode: String? = null
        var bestScore = Int.MIN_VALUE
        while (matcher.find()) {
            val candidate = matcher.group(1) ?: continue
            if (isLikelyYear(candidate)) continue
            if (candidate.all { it == candidate[0] } && candidate.length <= 4) continue
            val pos = matcher.start(1)
            val dist = kotlin.math.abs(pos - keywordPos)
            var score = 0
            score += when (candidate.length) {
                6 -> 60
                5 -> 45
                4 -> 35
                8 -> 30
                7 -> 25
                else -> 10
            }
            if (pos >= keywordPos) score += 15 // Code usually follows keyword ("Mã OTP là 123456")
            score -= (dist / 8).coerceAtMost(40)
            if (score > bestScore) {
                bestScore = score
                bestCode = candidate
            }
        }
        return bestCode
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
        // Never inject group-summary progress notifications (e.g. Play Store posts a summary
        // alongside individual app downloads, which would create 2 Play Store capsules & push Music out!)
        if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return false

        val max = extras.getInt(Notification.EXTRA_PROGRESS_MAX, -1)
        val progress = extras.getInt(Notification.EXTRA_PROGRESS, -1)
        val indeterminate = extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE, false)
        if (max <= 0 && !indeterminate) return false

        val pkg = sbn.packageName ?: return false
        val existingKey = activeDownloadKeyByPkg[pkg]
        if (key != null && existingKey != null && existingKey != key) {
            if (max <= 0 && indeterminate && ongoingLiveTrackers.contains(existingKey)) {
                // Skip secondary indeterminate "Installing..." child while determinate download is active
                return false
            }
            // Replace previous download capsule from the same package so we never show 2 icons of the same app
            ongoingLiveTrackers.remove(existingKey)
            if (syntheticKeys.remove(existingKey)) {
                postIslandRemoval(pluginClassLoader, existingKey)
            }
        }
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
        val clickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val expand = shouldExpandCard(pkg) && percent < 100
        val rightInfo = Bundle().apply {
            putInt("island.superx.rightInfo.progressValue", percent)
            putString("island.superx.rightInfo.progressContent", if (indeterminate) "..." else "$percent%")
            putInt("island.superx.rightInfo.progressColor", progressColor)
            putInt("island.superx.rightInfo.progressBgColor", COLOR_PROGRESS_BG)
            putInt("island.superx.rightInfo.progressState", if (paused) 2 else 1)
            if (!expand && clickPi != null) {
                putParcelable("island.superx.rightInfo.clickResp", clickPi)
            }
        }

        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 2)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (expand) {
                val dlTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                    .ifEmpty { resolveAppLabel(ctx, pkg) }
                val dlText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                    .ifEmpty { if (indeterminate) "..." else "$percent%" }
                val baseInfos = buildCardBaseInfos(icon, dlTitle, dlText, notif)
                applyExpandableCardExtras(extras, this, baseInfos, clickPi, scene = "DOWNLOAD", priority = 3)
            } else if (clickPi != null) {
                putParcelable("island.superx.clickResp", clickPi)
                putInt("island.superx.islandClick", 1)
            }
            putString("island.superx.business", "DOWNLOAD_PROGRESS")
            putInt("island.superx.islandShowType", 2)
            if (percent < 100) {
                putBoolean("island.superx.permanent", true)
                putBoolean("island.superx.forceShow", true)
                if (key != null) {
                    ongoingLiveTrackers.add(key)
                    syntheticKeys.add(key)
                    activeDownloadKeyByPkg[pkg] = key
                }
                broadcastDownloadState(ctx, pkg, true)
            } else {
                rightInfo.putInt("island.superx.rightCommonIconValue", 1)
                putBoolean("island.superx.permanent", false)
                putInt("island.superx.showTime", 3)
                if (key != null) {
                    ongoingLiveTrackers.remove(key)
                    syntheticKeys.add(key)
                    activeDownloadKeyByPkg.remove(pkg, key)
                }
                broadcastDownloadState(ctx, pkg, false)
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
        val isKnownVoip = pkg in VOIP_CALL_PACKAGES
        if ((!isCallCat && !isCallStyle && !isKnownVoip) || !sbn.isOngoing) return false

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
        val callClickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val expand = shouldExpandCard(pkg)
        val islandBundle = Bundle().apply {
            // Verified in both OS 5 (15.0.5.230) & OS 6 SystemUIPlugin:
            // rightTemplate = 1 -> IslandMusicWaveView (animated waveform consuming waveColor + waveState).
            // (rightTemplate = 5 is Image+Text and does NOT show a waveform, causing stale text bleed-through.)
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 1)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (expand) {
                val caller = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                    .ifEmpty { resolveAppLabel(ctx, pkg) }
                val callStartElapsed = SystemClock.elapsedRealtime() - (now - callStart).coerceAtLeast(0L)
                val callTimerJson = buildNativeTimerJson(callStartElapsed, isCountDown = false)
                val baseInfos = buildCardBaseInfos(icon, callTimerJson, caller, notif)
                applyExpandableCardExtras(extras, this, baseInfos, callClickPi, scene = "VOIPCALL", priority = 3)
            } else if (callClickPi != null) {
                putParcelable("island.superx.clickResp", callClickPi)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", true)
            putBoolean("island.superx.forceShow", true)
            putInt("island.superx.islandType", 0)
            putInt("island.superx.islandShowType", 2)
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
        cl: ClassLoader?,
    ): Boolean {
        val pkg = sbn.packageName ?: return false
        val isClockPkg = pkg.contains("clock", ignoreCase = true) || pkg.contains("timer", ignoreCase = true)
        val isStopwatchCat = Notification.CATEGORY_STOPWATCH == notif.category
        val isAlarmCat = Notification.CATEGORY_ALARM == notif.category
        val hasChrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        if (!isClockPkg && !isStopwatchCat && !isAlarmCat && !hasChrono) return false

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val combinedLower = "$title $text".lowercase(Locale.ROOT)
        val isStopwatchOrTimerKeyword =
            combinedLower.contains("bấm giờ") ||
                combinedLower.contains("bam gio") ||
                combinedLower.contains("hẹn giờ") ||
                combinedLower.contains("hen gio") ||
                combinedLower.contains("đếm ngược") ||
                combinedLower.contains("stopwatch") ||
                combinedLower.contains("timer") ||
                combinedLower.contains("таймер") ||
                combinedLower.contains("секундомер") ||
                combinedLower.contains("秒表") ||
                combinedLower.contains("计时")

        // Reject plain non-ongoing alarm reminders ("Báo thức sắp tới" / "Upcoming alarm")
        val isAlarmReminder = !sbn.isOngoing && !hasChrono && !isStopwatchOrTimerKeyword &&
            (isAlarmCat || combinedLower.contains("báo thức") || combinedLower.contains("alarm"))
        if (isAlarmReminder) return false

        val isPaused = isTimerPaused(notif, combinedLower)

        // Inspect RemoteViews (Vivo BBKClock & Google Clock put live Chronometer/TextView inside contentView)
        val rvInfo = extractTimerFromRemoteViews(ctx, pkg, notif)
        val raw = text.ifEmpty { title }
        val textMatcher = TIME_PATTERN.matcher(raw)
        val explicitTextTime = if (textMatcher.find()) textMatcher.group(1) else null

        val qualified = sbn.isOngoing || hasChrono || isStopwatchCat || isStopwatchOrTimerKeyword ||
            explicitTextTime != null || rvInfo != null
        if (!qualified) return false

        val isCountDown = rvInfo?.isCountDown ?: extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN, false)
        // Never tick while paused — freeze at the exact paused timestamp
        val baseElapsedMs: Long? = if (isPaused) {
            null
        } else {
            when {
                rvInfo?.baseElapsedMs != null -> rvInfo.baseElapsedMs
                hasChrono && notif.`when` > 0L -> {
                    val nowWall = System.currentTimeMillis()
                    val nowElapsed = SystemClock.elapsedRealtime()
                    nowElapsed + (notif.`when` - nowWall)
                }
                isStopwatchOrTimerKeyword && notif.`when` > 0L && rvInfo?.textTime == null && explicitTextTime == null -> {
                    val nowWall = System.currentTimeMillis()
                    val nowElapsed = SystemClock.elapsedRealtime()
                    nowElapsed + (notif.`when` - nowWall)
                }
                else -> null
            }
        }

        // Use Vivo's native SuperXChronometer JSON format when running (verified in both OS 5 & OS 6
        // SystemUIPlugin and BBKClock's own StopwatchNotificationUtils / TimerNotificationUtils).
        // When paused, render the static frozen timestamp cleanly so it stops ticking while lingering.
        val rightContent: CharSequence = when {
            baseElapsedMs != null -> buildNativeTimerJson(baseElapsedMs, isCountDown)
            rvInfo?.textTime != null -> rvInfo.textTime
            explicitTextTime != null -> explicitTextTime
            isPaused -> "00:00"
            else -> raw.ifEmpty { "00:00" }.take(10)
        }

        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false
        val clickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val cardSubtitle = title.ifEmpty {
            if (isCountDown) "Timer" else "Stopwatch"
        }

        // Build native OriginOS Template 4 expandable Big Card (`island.superx.baseInfos`)
        // using real notification actions (Lap / Pause while running; Reset / Resume when paused)
        // so tapping the pill expands the Island card directly, and tapping the card opens Clock!
        val baseInfos = buildCardBaseInfos(icon, rightContent, cardSubtitle, notif)

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", rightContent)
        }
        val wasAlreadyTracked = key != null && ongoingLiveTrackers.contains(key)
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            applyExpandableCardExtras(extras, this, baseInfos, clickPi, scene = "TIMER", priority = 3)
            // Hide Stopwatch/Timer capsule while inside the Clock app itself (matching native BBKClock)
            putString("island.superx.landingInfo", """{"mType":"app","mPkgName":"$pkg"}""")
            putString("island.superx.landingPkg", pkg)
            if (isPaused) {
                // YouTube Music-style pause behavior: keep expanded card open (forceShow = false)
                // with Resume/Reset buttons and stay visible briefly (~15s, or ~8s after collapsing)
                // before smoothly auto-hiding.
                putBoolean("island.superx.permanent", false)
                putBoolean("island.superx.forceShow", false)
                putInt("island.superx.showTime", PAUSED_TIMER_SHOW_SEC)
            } else {
                // Only forceShow on initial start so Resume/Lap inside an expanded card keeps it open
                putBoolean("island.superx.permanent", true)
                putBoolean("island.superx.forceShow", !wasAlreadyTracked)
                putInt("island.superx.showTime", -1)
            }
            putInt("island.superx.islandType", 0)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "TIMER")
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putString("notification.superx.scene", "TIMER")
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        if (key != null) {
            ongoingLiveTrackers.add(key)
            syntheticKeys.add(key)
        }
        return true
    }

    private fun shouldExpandCard(pkg: String): Boolean {
        if (expandAllApps) return true
        val base = pkg.substringBefore(':')
        return pkg in expandApps || base in expandApps
    }

    private fun buildCardBaseInfos(
        icon: Icon,
        cardTitle: CharSequence,
        cardSubtitle: CharSequence,
        notif: Notification,
        extraActions: List<Pair<String, PendingIntent>> = emptyList(),
    ): Bundle {
        val actionIcons = ArrayList<Icon>(2)
        val actionIntents = ArrayList<PendingIntent>(2)
        notif.actions?.forEach { action ->
            if (actionIcons.size >= 2) return@forEach
            // Skip RemoteInput-only inline reply actions (cannot fire meaningfully without keyboard text)
            if (!action?.remoteInputs.isNullOrEmpty()) return@forEach
            val pi = action?.actionIntent ?: return@forEach
            val label = action.title?.toString().orEmpty()
            actionIcons.add(createCardActionIcon(label))
            actionIntents.add(pi)
        }
        if (actionIcons.isEmpty()) {
            for ((label, pi) in extraActions) {
                if (actionIcons.size >= 2) break
                actionIcons.add(createCardActionIcon(label))
                actionIntents.add(pi)
            }
        }
        return Bundle().apply {
            putParcelable("notification.superx.baseInfos.icon", icon)
            putCharSequence("notification.superx.baseInfos.title", cardTitle)
            putCharSequence("notification.superx.baseInfos.content", cardSubtitle)
            if (actionIcons.isNotEmpty()) {
                putInt("notification.superx.baseInfos.subInfo", 4)
                putParcelableArrayList("notification.superx.baseInfos.subImageList", actionIcons)
                putParcelableArrayList("notification.superx.baseInfos.subInfoClickRespList", actionIntents)
            }
        }
    }

    private fun applyExpandableCardExtras(
        extras: Bundle,
        islandBundle: Bundle,
        baseInfos: Bundle,
        clickPi: PendingIntent?,
        scene: String,
        priority: Int?,
    ) {
        // Island-only unique SuperX message (`operation = 0` + `islandNotify = true` + `island.superx.template = 4`):
        // Passes `SuperXUtils.canShowAtomIslandBigCard` cleanly on both OS 5 & OS 6 while keeping
        // the notification shade untouched (`SuperXUtils.isSuperXNotification` stays false).
        islandBundle.putInt("island.superx.template", 4)
        islandBundle.putString("island.superx.scene", scene)
        islandBundle.putBundle("island.superx.baseInfos", baseInfos)
        // islandClick = 0: tapping the capsule expands the native Big Card;
        // clickResp is read by SuperXTemplateBase when tapping the expanded card body to open the app.
        islandBundle.putInt("island.superx.islandClick", 0)
        if (clickPi != null) {
            islandBundle.putParcelable("island.superx.clickResp", clickPi)
        }
        if (priority != null) {
            islandBundle.putInt("island.superx.priority", priority)
        }
        extras.putInt("notification.superx.operation", 0)
        extras.putBoolean("notification.superx.islandNotify", true)
        extras.putBoolean(KEY_KEEP_IN_SHADE, true)
    }

    private fun createCardActionIcon(actionLabel: String): Icon {
        val size = 112
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val lower = actionLabel.lowercase(Locale.ROOT)

        val isPause = lower.contains("pause") || lower.contains("tạm dừng") || lower.contains("tam dung") ||
            lower.contains("пауз") || lower.contains("暂停")
        val isResume = lower.contains("resume") || lower.contains("start") || lower.contains("tiếp tục") ||
            lower.contains("tiep tuc") || lower.contains("bắt đầu") || lower.contains("продолж") || lower.contains("继续")
        val isHangUp = lower.contains("hang up") || lower.contains("end call") || lower.contains("decline") ||
            lower.contains("cúp máy") || lower.contains("kết thúc") || lower.contains("từ chối") ||
            lower.contains("отклон") || lower.contains("заверш") || lower.contains("挂断")
        val isAnswer = lower.contains("answer") || lower.contains("accept") || lower.contains("trả lời") ||
            lower.contains("nghe") || lower.contains("chấp nhận") || lower.contains("ответить") || lower.contains("接听")
        val isMarkRead = lower.contains("mark") || lower.contains("read") || lower.contains("done") ||
            lower.contains("đã đọc") || lower.contains("đánh dấu") || lower.contains("xong") ||
            lower.contains("прочит") || lower.contains("已读")
        val isMute = lower.contains("mute") || lower.contains("mic") || lower.contains("tắt tiếng") ||
            lower.contains("tắt mic") || lower.contains("im lặng") || lower.contains("без звука") || lower.contains("静音")
        val isLap = lower.contains("lap") || lower.contains("count") || lower.contains("vòng") ||
            lower.contains("vong") || lower.contains("đếm") || lower.contains("круг") || lower.contains("计次")
        val isStop = lower.contains("stop") || lower.contains("dừng ghi") || lower.contains("dừng quay") ||
            lower.contains("ngừng") || lower.contains("finish") || lower.contains("стоп") || lower.contains("停止")
        val isCancelOrReset = lower.contains("cancel") || lower.contains("reset") ||
            lower.contains("delete") || lower.contains("dismiss") || lower.contains("hủy") || lower.contains("huỷ") ||
            lower.contains("đặt lại") || lower.contains("xóa") || lower.contains("xoá") ||
            lower.contains("dừng") || lower.contains("сброс") || lower.contains("отмен") ||
            lower.contains("удал") || lower.contains("取消") || lower.contains("重置") || lower.contains("删除")

        val bgColor = when {
            isHangUp || isStop -> 0xFFFF3B30.toInt()
            isPause -> 0xFFFF9143.toInt() // Native OriginOS amber-orange pause button
            isResume || isAnswer -> 0xFF34C759.toInt()
            isMarkRead -> 0xFF0A84FF.toInt()
            else -> 0xFF3A3A3C.toInt() // Clean dark circular action button
        }
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bgColor
            style = Paint.Style.FILL
        }
        val cx = size / 2f
        val cy = size / 2f
        canvas.drawCircle(cx, cy, size * 0.46f, bgPaint)

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
            strokeWidth = 7.5f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        when {
            isPause -> {
                val barW = 10f
                val barH = 34f
                val gap = 11f
                canvas.drawRoundRect(cx - gap / 2f - barW, cy - barH / 2f, cx - gap / 2f, cy + barH / 2f, 4f, 4f, fgPaint)
                canvas.drawRoundRect(cx + gap / 2f, cy - barH / 2f, cx + gap / 2f + barW, cy + barH / 2f, 4f, 4f, fgPaint)
            }
            isResume -> {
                val p = Path().apply {
                    moveTo(cx - 12f, cy - 18f)
                    lineTo(cx + 18f, cy)
                    lineTo(cx - 12f, cy + 18f)
                    close()
                }
                canvas.drawPath(p, fgPaint)
            }
            isMarkRead || isAnswer -> {
                // Crisp checkmark
                fgPaint.style = Paint.Style.STROKE
                val p = Path().apply {
                    moveTo(cx - 17f, cy + 1f)
                    lineTo(cx - 5f, cy + 14f)
                    lineTo(cx + 18f, cy - 13f)
                }
                canvas.drawPath(p, fgPaint)
            }
            isMute -> {
                // Circle with diagonal slash
                fgPaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, 16f, fgPaint)
                canvas.drawLine(cx - 13f, cy - 13f, cx + 13f, cy + 13f, fgPaint)
            }
            isLap -> {
                // Crisp flag icon for Lap / Count
                fgPaint.style = Paint.Style.STROKE
                canvas.drawLine(cx - 12f, cy - 18f, cx - 12f, cy + 19f, fgPaint)
                fgPaint.style = Paint.Style.FILL
                val flag = Path().apply {
                    moveTo(cx - 12f, cy - 18f)
                    lineTo(cx + 18f, cy - 9f)
                    lineTo(cx - 12f, cy + 2f)
                    close()
                }
                canvas.drawPath(flag, fgPaint)
            }
            isStop -> {
                // Crisp rounded square icon for Stop Recording
                val half = 14f
                canvas.drawRoundRect(cx - half, cy - half, cx + half, cy + half, 6f, 6f, fgPaint)
            }
            isCancelOrReset || isHangUp -> {
                // Crisp X icon for Cancel / Reset / End Call
                fgPaint.style = Paint.Style.STROKE
                val d = 14f
                canvas.drawLine(cx - d, cy - d, cx + d, cy + d, fgPaint)
                canvas.drawLine(cx + d, cy - d, cx - d, cy + d, fgPaint)
            }
            else -> {
                // Clean chevron-right fallback
                fgPaint.style = Paint.Style.STROKE
                val p = Path().apply {
                    moveTo(cx - 7f, cy - 15f)
                    lineTo(cx + 10f, cy)
                    lineTo(cx - 7f, cy + 15f)
                }
                canvas.drawPath(p, fgPaint)
            }
        }
        return Icon.createWithBitmap(bmp)
    }

    private fun buildNativeTimerJson(baseElapsedMs: Long, isCountDown: Boolean): String =
        """{"base":$baseElapsedMs,"countDown":$isCountDown,"started":true,"elapsedFormatS":"%1${'$'}d","elapsedFormatMS":"%1${'$'}02d:%2${'$'}02d","elapsedFormatHMS":"%1${'$'}02d:%2${'$'}02d:%3${'$'}02d","minUnit":"M","contentFormat":"%s"}"""

    private fun buildLaunchPendingIntent(ctx: Context?, pkg: String): PendingIntent? {
        if (ctx == null) return null
        return runCatching {
            val launchIntent = ctx.packageManager.getLaunchIntentForPackage(pkg) ?: return null
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            PendingIntent.getActivity(
                ctx,
                pkg.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }.getOrNull()
    }

    private data class RemoteTimerInfo(
        val baseElapsedMs: Long?,
        val isCountDown: Boolean,
        val textTime: String?,
    )

    private fun extractTimerFromRemoteViews(ctx: Context?, pkg: String, notif: Notification): RemoteTimerInfo? {
        if (ctx == null) return null
        val rv = notif.contentView ?: notif.bigContentView ?: return null
        return runCatching {
            val remoteCtx = runCatching { ctx.createPackageContext(pkg, 0) }.getOrDefault(ctx)
            val container = FrameLayout(remoteCtx)
            val root = rv.apply(remoteCtx, container)
            var foundBase: Long? = null
            var foundCountDown = false
            var foundTextTime: String? = null

            fun walk(v: View) {
                if (v is Chronometer) {
                    if (foundBase == null && v.base > 0L) {
                        foundBase = v.base
                        foundCountDown = v.isCountDown
                    }
                    val t = v.text?.toString()?.trim().orEmpty()
                    val m = TIME_PATTERN.matcher(t)
                    if (foundTextTime == null && m.find()) {
                        foundTextTime = m.group(1)
                    }
                } else if (v is TextView) {
                    val t = v.text?.toString()?.trim().orEmpty()
                    val m = TIME_PATTERN.matcher(t)
                    if (foundTextTime == null && m.find()) {
                        foundTextTime = m.group(1)
                    }
                }
                if (v is ViewGroup) {
                    for (i in 0 until v.childCount) {
                        walk(v.getChildAt(i))
                    }
                }
            }
            walk(root)
            if (foundBase != null || foundTextTime != null) {
                RemoteTimerInfo(foundBase, foundCountDown, foundTextTime)
            } else {
                null
            }
        }.getOrNull()
    }

    private fun isTimerPaused(notif: Notification, combinedLower: String): Boolean {
        if (combinedLower.contains("tạm dừng") ||
            combinedLower.contains("tam dung") ||
            combinedLower.contains("paused") ||
            combinedLower.contains("пауз") ||
            combinedLower.contains("暂停")
        ) {
            return true
        }
        notif.actions?.forEach { action ->
            val label = action?.title?.toString()?.lowercase(Locale.ROOT) ?: return@forEach
            if (label.contains("tiếp tục") || label.contains("tiep tuc") || label.contains("resume") || label.contains("продолж") || label.contains("继续")) {
                return true
            }
        }
        return false
    }

    private fun isRecordingCandidate(
        pkg: String,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
    ): Boolean {
        if (pkg in RECORDING_PACKAGES) return true
        val lowerPkg = pkg.lowercase(Locale.ROOT)
        if (lowerPkg.contains("screenrecord") ||
            lowerPkg.contains("soundrecord") ||
            lowerPkg.contains("voicerecord") ||
            lowerPkg.contains("xrecorder") ||
            lowerPkg.contains("azscreenrecorder") ||
            lowerPkg.contains("mobizen") ||
            lowerPkg.contains("vidma")
        ) {
            return true
        }
        val hasChrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        if (!sbn.isOngoing && !hasChrono) return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.lowercase(Locale.ROOT).orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.lowercase(Locale.ROOT).orEmpty()
        val combined = "$title $text"
        return combined.contains("ghi màn hình") ||
            combined.contains("quay màn hình") ||
            combined.contains("ghi âm") ||
            combined.contains("screen record") ||
            combined.contains("voice record") ||
            combined.contains("запись экрана") ||
            combined.contains("диктофон") ||
            combined.contains("录屏") ||
            combined.contains("正在录音") ||
            combined.contains("正在录制")
    }

    private fun handleRecording(
        ctx: Context?,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val pkg = sbn.packageName ?: return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val combinedLower = "$title $text".lowercase(Locale.ROOT)

        // Never hijack completed "Screenshot / Recording saved" notifications — let them fall through
        // to General App Notifications as brief dismissible pills!
        val isSavedOrFinished =
            combinedLower.contains("đã lưu") ||
                combinedLower.contains("da luu") ||
                combinedLower.contains("saved") ||
                combinedLower.contains("ảnh chụp") ||
                combinedLower.contains("screenshot") ||
                combinedLower.contains("chụp màn hình") ||
                combinedLower.contains("сохранен") ||
                combinedLower.contains("скриншот") ||
                combinedLower.contains("已保存") ||
                combinedLower.contains("截屏")
        if (isSavedOrFinished && !sbn.isOngoing) return false

        val hasChrono = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER, false)
        val rvInfo = extractTimerFromRemoteViews(ctx, pkg, notif)
        val raw = text.ifEmpty { title }
        val textMatcher = TIME_PATTERN.matcher(raw)
        val explicitTextTime = if (textMatcher.find()) textMatcher.group(1) else null
        val hasSmartShotState = pkg == FeatureRegistry.PKG_VIVO_SMARTSHOT &&
            extras.containsKey(EXTRA_SMARTSHOT_STATE_PAUSED)
        val isPaused = if (hasSmartShotState) {
            extras.getBoolean(EXTRA_SMARTSHOT_STATE_PAUSED, false)
        } else {
            isTimerPaused(notif, combinedLower)
        }
        val smartShotPausedElapsedMs = if (hasSmartShotState && isPaused) {
            extras.getLong(EXTRA_SMARTSHOT_STATE_PAUSED_ELAPSED, 0L).coerceAtLeast(0L)
        } else {
            -1L
        }
        val smartShotSyncedBaseMs = if (hasSmartShotState && !isPaused) {
            extras.getLong(EXTRA_SMARTSHOT_STATE_BASE_ELAPSED, 0L)
        } else {
            0L
        }

        val isActiveRecordingKeyword =
            combinedLower.contains("ghi màn hình") ||
                combinedLower.contains("quay màn hình") ||
                combinedLower.contains("đang ghi") ||
                combinedLower.contains("đang quay") ||
                combinedLower.contains("ghi âm") ||
                combinedLower.contains("record") ||
                combinedLower.contains("запис") ||
                combinedLower.contains("录")

        val qualified = sbn.isOngoing ||
            (notif.flags and Notification.FLAG_FOREGROUND_SERVICE) != 0 ||
            hasChrono ||
            rvInfo?.baseElapsedMs != null ||
            (isActiveRecordingKeyword && (explicitTextTime != null || isPaused))
        if (!qualified) return false

        val baseElapsedMs: Long? = if (isPaused) {
            null
        } else {
            when {
                smartShotSyncedBaseMs > 0L -> {
                    if (key != null) recordingStartByKey[key] = smartShotSyncedBaseMs
                    smartShotSyncedBaseMs
                }
                rvInfo?.baseElapsedMs != null -> rvInfo.baseElapsedMs
                hasChrono && notif.`when` > 0L -> {
                    val nowWall = System.currentTimeMillis()
                    val nowElapsed = SystemClock.elapsedRealtime()
                    nowElapsed + (notif.`when` - nowWall)
                }
                explicitTextTime == null && rvInfo?.textTime == null -> {
                    val nowElapsed = SystemClock.elapsedRealtime()
                    val nowWall = System.currentTimeMillis()
                    val fallbackBase = if (notif.`when` > 0L && kotlin.math.abs(nowWall - notif.`when`) < 86_400_000L) {
                        nowElapsed + (notif.`when` - nowWall)
                    } else {
                        nowElapsed
                    }
                    if (key != null) {
                        recordingStartByKey.putIfAbsent(key, fallbackBase) ?: fallbackBase
                    } else {
                        fallbackBase
                    }
                }
                else -> null
            }
        }

        val rightContent: CharSequence = when {
            baseElapsedMs != null -> buildNativeTimerJson(baseElapsedMs, isCountDown = false)
            smartShotPausedElapsedMs >= 0L -> formatElapsedDuration(smartShotPausedElapsedMs)
            rvInfo?.textTime != null -> rvInfo.textTime
            explicitTextTime != null -> explicitTextTime
            isPaused -> "00:00"
            else -> raw.ifEmpty { "REC" }.take(10)
        }

        val isVoice = pkg.contains("sound", ignoreCase = true) ||
            pkg.contains("voice", ignoreCase = true) ||
            combinedLower.contains("ghi âm") ||
            combinedLower.contains("voice")
        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: createRecordingDotIcon(isVoice)
        val clickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val cardSubtitle = title.ifEmpty {
            text.ifEmpty { resolveAppLabel(ctx, pkg).ifEmpty { if (isVoice) "Voice Recorder" else "Screen Recording" } }
        }
        val extraActions = if (notif.actions.isNullOrEmpty()) {
            extractRecordingFallbackActions(ctx, pkg, notif, extras, isPaused)
        } else {
            emptyList()
        }
        val baseInfos = buildCardBaseInfos(icon, rightContent, cardSubtitle, notif, extraActions)

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", rightContent)
        }
        val wasAlreadyTracked = key != null && ongoingLiveTrackers.contains(key)
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            applyExpandableCardExtras(extras, this, baseInfos, clickPi, scene = "RECORDING", priority = 3)
            // Keep an ongoing paused Screen Recording visible permanently on the Island so the user
            // can still tap Resume (▶) or Stop (■) even if paused for longer than 15 seconds.
            if (isPaused && !sbn.isOngoing && pkg != FeatureRegistry.PKG_VIVO_SMARTSHOT) {
                putBoolean("island.superx.permanent", false)
                putBoolean("island.superx.forceShow", false)
                putInt("island.superx.showTime", PAUSED_TIMER_SHOW_SEC)
            } else {
                putBoolean("island.superx.permanent", true)
                putBoolean("island.superx.forceShow", !wasAlreadyTracked)
                putInt("island.superx.showTime", -1)
            }
            putInt("island.superx.islandType", 0)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", "RECORDING")
        }

        extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
        extras.putInt(KEY_SUPERX_DISPLAYS, DISPLAYS_ISLAND_AND_STATUSBAR)
        extras.putString("notification.superx.scene", "RECORDING")
        extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
        extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
        if (key != null) {
            ongoingLiveTrackers.add(key)
            syntheticKeys.add(key)
        }
        return true
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun extractRecordingFallbackActions(
        ctx: Context?,
        pkg: String,
        notif: Notification,
        extras: Bundle,
        isPaused: Boolean,
    ): List<Pair<String, PendingIntent>> {
        val found = ArrayList<Pair<String, PendingIntent>>(2)
        if (ctx != null) {
            val rvCandidates = listOfNotNull(
                @Suppress("DEPRECATION") notif.contentView,
                @Suppress("DEPRECATION") notif.bigContentView,
                runCatching {
                    if (Build.VERSION.SDK_INT >= 33) {
                        extras.getParcelable("notification.superx.customTemplate", android.widget.RemoteViews::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        extras.getParcelable("notification.superx.customTemplate")
                    }
                }.getOrNull(),
            )
            val remoteRes = runCatching { ctx.createPackageContext(pkg, 0).resources }.getOrNull()
            for (rv in rvCandidates) {
                if (found.size >= 2) break
                runCatching {
                    val mActionsField = android.widget.RemoteViews::class.java.getDeclaredField("mActions").apply {
                        isAccessible = true
                    }
                    val actions = mActionsField.get(rv) as? List<*> ?: return@runCatching
                    var pausePi: PendingIntent? = null
                    var stopPi: PendingIntent? = null
                    for (act in actions) {
                        if (act == null) continue
                        val clsName = act.javaClass.name
                        if (!clsName.contains("OnClick", ignoreCase = true)) continue
                        val viewId = runCatching {
                            var c: Class<*>? = act.javaClass
                            var id = 0
                            while (c != null && id == 0) {
                                runCatching {
                                    id = c.getDeclaredField("viewId").apply { isAccessible = true }.getInt(act)
                                }
                                c = c.superclass
                            }
                            id
                        }.getOrDefault(0)
                        val pi = extractPendingIntentFromAction(act) ?: continue
                        val entryName = if (viewId != 0 && remoteRes != null) {
                            runCatching { remoteRes.getResourceEntryName(viewId) }.getOrNull()?.lowercase(Locale.ROOT).orEmpty()
                        } else {
                            ""
                        }
                        when {
                            entryName.contains("pause") || entryName.contains("resume") || entryName.contains("play") -> {
                                if (pausePi == null) pausePi = pi
                            }
                            entryName.contains("stop") || entryName.contains("finish") || entryName.contains("close") -> {
                                if (stopPi == null) stopPi = pi
                            }
                        }
                    }
                    pausePi?.let { found.add((if (isPaused) "resume" else "pause") to it) }
                    stopPi?.let { found.add("stop" to it) }
                }
            }
        }
        // Built-in Vivo SmartShot fallback: use OriginHooks bridge receiver inside com.vivo.smartshot
        // to invoke Pause / Resume / Stop directly on FullScreenRecorderService!
        if (found.isEmpty() && pkg == FeatureRegistry.PKG_VIVO_SMARTSHOT && ctx != null) {
            runCatching {
                val pauseIntent = Intent(ACTION_SMARTSHOT_TOGGLE_PAUSE).apply {
                    setPackage(FeatureRegistry.PKG_VIVO_SMARTSHOT)
                    putExtra(EXTRA_SMARTSHOT_PAUSE, !isPaused)
                }
                val pausePi = PendingIntent.getBroadcast(
                    ctx,
                    otpReqCounter.incrementAndGet(),
                    pauseIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                val stopIntent = Intent(ACTION_SMARTSHOT_STOP).apply {
                    setPackage(FeatureRegistry.PKG_VIVO_SMARTSHOT)
                }
                val stopPi = PendingIntent.getBroadcast(
                    ctx,
                    otpReqCounter.incrementAndGet(),
                    stopIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
                found.add((if (isPaused) "resume" else "pause") to pausePi)
                found.add("stop" to stopPi)
            }
        }
        return found
    }

    private fun formatElapsedDuration(elapsedMs: Long): String {
        val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    private fun extractPendingIntentFromAction(act: Any): PendingIntent? {
        var cur: Class<*>? = act.javaClass
        while (cur != null) {
            for (f in cur.declaredFields) {
                runCatching {
                    f.isAccessible = true
                    val v = f.get(act)
                    if (v is PendingIntent) return v
                    if (v != null && v.javaClass.name.contains("RemoteResponse")) {
                        var rc: Class<*>? = v.javaClass
                        while (rc != null) {
                            for (rf in rc.declaredFields) {
                                runCatching {
                                    rf.isAccessible = true
                                    val rv = rf.get(v)
                                    if (rv is PendingIntent) return rv
                                }
                            }
                            rc = rc.superclass
                        }
                    }
                }
            }
            cur = cur.superclass
        }
        return null
    }

    private fun createRecordingDotIcon(isVoice: Boolean): Icon {
        val size = 96
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isVoice) 0xFFFF9143.toInt() else 0xFFFF3B30.toInt()
            style = Paint.Style.FILL
        }
        val cx = size / 2f
        val cy = size / 2f
        canvas.drawCircle(cx, cy, size * 0.44f, bg)
        val fg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        canvas.drawCircle(cx, cy, size * 0.19f, fg)
        return Icon.createWithBitmap(bmp)
    }

    private fun handleTaxiDelivery(
        ctx: Context?,
        sbn: StatusBarNotification,
        notif: Notification,
        extras: Bundle,
        key: String?,
    ): Boolean {
        val pkg = sbn.packageName ?: return false
        val isTaxi = pkg in TAXI_PACKAGES
        val isDelivery = pkg in DELIVERY_PACKAGES
        if (!isTaxi && !isDelivery) return false
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val raw = text.ifEmpty { title }.ifEmpty { return false }
        val display = if (raw.length > 22) raw.take(20) + "…" else raw
        val icon = resolveNotificationIcon(ctx, pkg, notif, extras) ?: return false
        val clickPi = notif.contentIntent ?: buildLaunchPendingIntent(ctx, pkg)
        val expand = shouldExpandCard(pkg)

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", display)
            if (!expand && clickPi != null) {
                putParcelable("island.superx.rightInfo.clickResp", clickPi)
            }
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            if (expand) {
                val cardTitle = title.ifEmpty { resolveAppLabel(ctx, pkg) }
                val cardBody = bigText.ifEmpty { text }.ifEmpty { display }
                val baseInfos = buildCardBaseInfos(icon, cardTitle, cardBody, notif)
                applyExpandableCardExtras(
                    extras,
                    this,
                    baseInfos,
                    clickPi,
                    scene = if (isTaxi) "TAXI" else "EXPRESS",
                    priority = 3,
                )
            } else if (clickPi != null) {
                putParcelable("island.superx.clickResp", clickPi)
                putInt("island.superx.islandClick", 1)
            }
            putBoolean("island.superx.permanent", true)
            putInt("island.superx.islandType", 0)
            putInt("island.superx.islandShowType", 2)
            putString("island.superx.business", if (isTaxi) "BUSINESS_TAXI" else "BUSINESS_EXPRESS")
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

    private fun isMusicBlacklisted(pkg: String): Boolean {
        val base = pkg.substringBefore(':')
        return base in musicBlacklist || pkg in musicBlacklist
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun ensureDualMediaTracker(ctx: Context) {
        val appCtx = ctx.applicationContext ?: ctx
        // Strictly run dual-media tracking inside com.android.systemui only (never in :island plugin process)
        if (appCtx.packageName != FeatureRegistry.PKG_SYSTEMUI) return
        if (mediaSwapReceiver == null) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    if (intent?.action != ACTION_SWAP_PINNED_MEDIA) return
                    if (intent.getStringExtra(EXTRA_OTP_NONCE) != otpSessionNonce) return
                    val targetPkg = intent.getStringExtra(EXTRA_SWAP_PKG)?.trim()?.takeIf { it.isNotEmpty() }
                        ?: return
                    // Round-robin rotate mediaQueue: promote tapped Side player to index 0 (Main Pill)
                    // and move previous Main player to the BACK so 3+ media apps cycle cleanly
                    // (App 1 -> App 2 -> App 3 -> App 1) without losing App 1!
                    synchronized(mediaQueueLock) {
                        val oldMain = mediaQueue.firstOrNull()
                        mediaQueue.removeAll { it.equals(targetPkg, ignoreCase = true) }
                        if (oldMain != null && !oldMain.equals(targetPkg, ignoreCase = true)) {
                            mediaQueue.removeAll { it.equals(oldMain, ignoreCase = true) }
                        }
                        mediaQueue.add(0, targetPkg)
                        if (oldMain != null && !oldMain.equals(targetPkg, ignoreCase = true)) {
                            mediaQueue.add(oldMain)
                        }
                    }
                    val targetBase = targetPkg.substringBefore(':')
                    val tapNow = SystemClock.elapsedRealtime()
                    // Refresh pause grace window if user intentionally swapped to a recently-paused player
                    if (mediaPausedAtMs.containsKey(targetBase)) {
                        mediaPausedAtMs[targetBase] = tapNow
                    }
                    userManualPinPkg = targetBase
                    pinnedMediaPkg = targetPkg
                    pendingMediaSwapPkg = targetPkg
                    pendingMediaSwapUntilMs = tapNow + 1800L
                    broadcastPinnedMediaPkg(appCtx, targetPkg)
                    mainHandler.post { refreshDualMediaState(appCtx) }
                    mainHandler.postDelayed({ refreshDualMediaState(appCtx) }, 1900L)
                }
            }
            val filter = IntentFilter(ACTION_SWAP_PINNED_MEDIA)
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    appCtx.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
                } else {
                    appCtx.registerReceiver(receiver, filter)
                }
                mediaSwapReceiver = receiver
                mediaSwapCtx = appCtx
            }
        }
        if (mediaSessionListener != null) return
        val msm = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            mainHandler.post { refreshDualMediaState(appCtx, controllers) }
        }
        val registered = runCatching {
            msm.addOnActiveSessionsChangedListener(listener, null, mainHandler)
            true
        }.getOrDefault(false) || runCatching {
            msm.addOnActiveSessionsChangedListener(
                listener,
                ComponentName(appCtx, NotificationListenerService::class.java),
                mainHandler,
            )
            true
        }.getOrDefault(false)
        if (registered) {
            trackedMediaSessionManager = msm
            mediaSessionListener = listener
        }
    }

    private fun refreshDualMediaState(ctx: Context, supplied: List<MediaController>? = null) {
        val appCtx = ctx.applicationContext ?: ctx
        if (appCtx.packageName != FeatureRegistry.PKG_SYSTEMUI) return
        if (!enabled || !musicEnabled) {
            clearSecondaryMediaBubble(appCtx)
            return
        }
        val msm = trackedMediaSessionManager
            ?: (ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager)
        val raw = supplied ?: runCatching { msm?.getActiveSessions(null) }.getOrNull()
            ?: runCatching {
                msm?.getActiveSessions(ComponentName(ctx, NotificationListenerService::class.java))
            }.getOrNull()
            ?: emptyList()

        // Keep MediaController callbacks attached to detect playback state / track switches immediately
        val currentSet = raw.toSet()
        for ((mc, cb) in trackedMediaCallbacks.entries.toList()) {
            if (mc !in currentSet) {
                runCatching { mc.unregisterCallback(cb) }
                trackedMediaCallbacks.remove(mc)
            }
        }
        for (mc in raw) {
            if (!trackedMediaCallbacks.containsKey(mc)) {
                val cb = object : MediaController.Callback() {
                    override fun onPlaybackStateChanged(state: PlaybackState?) {
                        mainHandler.post { refreshDualMediaState(ctx) }
                    }

                    override fun onMetadataChanged(metadata: MediaMetadata?) {
                        mainHandler.post { refreshDualMediaState(ctx) }
                    }

                    override fun onSessionDestroyed() {
                        mainHandler.post { refreshDualMediaState(ctx) }
                    }
                }
                if (runCatching { mc.registerCallback(cb, mainHandler); true }.getOrDefault(false)) {
                    trackedMediaCallbacks[mc] = cb
                }
            }
        }

        pausedMediaExpiryRunnable?.let { mainHandler.removeCallbacks(it) }
        pausedMediaExpiryRunnable = null

        val now = SystemClock.elapsedRealtime()
        val hasAnyPlayingInRaw = raw.any { mc ->
            val p = mc.packageName
            p.isNotEmpty() &&
                p !in EXCLUDED_SYSTEM_PACKAGES &&
                !isMusicBlacklisted(p) &&
                isControllerPlaying(mc)
        }
        val hasAnyLiveRawSession = raw.any { mc ->
            val p = mc.packageName
            val state = mc.playbackState?.state ?: PlaybackState.STATE_NONE
            p.isNotEmpty() &&
                p !in EXCLUDED_SYSTEM_PACKAGES &&
                !isMusicBlacklisted(p) &&
                (isControllerPlaying(mc) || (state == PlaybackState.STATE_PAUSED && mc.metadata != null))
        }

        // Track when each media session entered STATE_PAUSED (using PlaybackState.lastPositionUpdateTime
        // when available so sessions paused minutes ago before Hot Reload are expired immediately).
        val activeBasePkgs = HashSet<String>(raw.size)
        for (mc in raw) {
            val p = mc.packageName
            if (p.isEmpty() || p in EXCLUDED_SYSTEM_PACKAGES || isMusicBlacklisted(p)) continue
            val base = p.substringBefore(':')
            activeBasePkgs.add(base)
            if (isControllerPlaying(mc)) {
                mediaPausedAtMs.remove(base)
            } else if (mc.playbackState?.state == PlaybackState.STATE_PAUSED) {
                if (!mediaPausedAtMs.containsKey(base)) {
                    val lastUpd = mc.playbackState?.lastPositionUpdateTime ?: 0L
                    mediaPausedAtMs[base] = if (lastUpd in 1L..now) lastUpd else now
                }
            } else {
                mediaPausedAtMs.remove(base)
            }
        }
        mediaPausedAtMs.keys.retainAll(activeBasePkgs)

        // Keep actively playing players indefinitely; keep paused players ONLY for a short grace
        // window (PAUSED_MEDIA_GRACE_MS = 8s) while another player is actively playing so stale
        // paused apps auto-hide from the circular Side Bubble instead of sticking forever!
        var soonestExpiryDelayMs = Long.MAX_VALUE
        val valid = raw
            .filter { mc ->
                val p = mc.packageName
                val base = p.substringBefore(':')
                val state = mc.playbackState?.state ?: PlaybackState.STATE_NONE
                if (p.isEmpty() || p in EXCLUDED_SYSTEM_PACKAGES || isMusicBlacklisted(p)) return@filter false
                if (isControllerPlaying(mc)) return@filter true
                if (state == PlaybackState.STATE_PAUSED && mc.metadata != null && hasAnyPlayingInRaw) {
                    val pausedAt = mediaPausedAtMs[base] ?: now
                    val elapsed = (now - pausedAt).coerceAtLeast(0L)
                    if (elapsed < PAUSED_MEDIA_GRACE_MS) {
                        val remaining = PAUSED_MEDIA_GRACE_MS - elapsed
                        if (remaining < soonestExpiryDelayMs) soonestExpiryDelayMs = remaining
                        return@filter true
                    }
                }
                false
            }
            .distinctBy { it.packageName.substringBefore(':') }

        if (hasAnyLiveRawSession) {
            hadActiveMediaSession = true
        } else if (hadActiveMediaSession || vivoMainMusicPkg != null) {
            // All media apps were closed / dismissed -> tell com.vivo.musicwidgetmix to cancel
            // any frozen VIVO_SUPERX_TAG music island immediately!
            hadActiveMediaSession = false
            wasAnyMediaPlaying = false
            vivoMainMusicPkg = null
            pinnedMediaPkg = null
            userManualPinPkg = null
            pendingMediaSwapPkg = null
            pendingMediaSwapUntilMs = 0L
            synchronized(mediaQueueLock) { mediaQueue.clear() }
            mediaPausedAtMs.clear()
            clearSecondaryMediaBubble(ctx)
            broadcastPinnedMediaPkg(ctx, "", clearIfIdle = true)
            return
        }

        if (valid.isEmpty()) {
            // All sessions are currently paused (none playing) -> immediately clear Side Bubble
            // and release pin so Vivo's native single-player pause grace handles Main Island cleanly.
            wasAnyMediaPlaying = false
            userManualPinPkg = null
            synchronized(mediaQueueLock) { mediaQueue.clear() }
            clearSecondaryMediaBubble(ctx)
            if (pinnedMediaPkg != null) {
                pinnedMediaPkg = null
                pendingMediaSwapPkg = null
                pendingMediaSwapUntilMs = 0L
                broadcastPinnedMediaPkg(ctx, "")
            }
            return
        }

        val validByPkg = LinkedHashMap<String, MediaController>()
        for (mc in valid) {
            validByPkg[mc.packageName.substringBefore(':')] = mc
        }

        val resumedFromAllPaused = hasAnyPlayingInRaw && !wasAnyMediaPlaying
        wasAnyMediaPlaying = hasAnyPlayingInRaw

        val vivoMain = vivoMainMusicPkg
        // Sync round-robin mediaQueue:
        // - If both App 1 & App 2 are PLAYING: App 1 stays pinned at queue[0] (Main Pill) and
        //   App 2/App 3 append to the back so starting App 2 never overwrites playing App 1.
        // - If App 1 was paused (e.g. by AudioFocus) and NOT manually pinned by a Side tap while
        //   App 2 is PLAYING: promote playing App 2 to queue[0] and move recently-paused App 1 to
        //   the Side Circle for its 8s grace window before auto-hiding.
        // - If user manually tapped Side Circle to pin a paused app onto Main: keep it at queue[0]
        //   for its 8s grace window so they can expand/tap Play.
        val orderedPkgs: List<String> = synchronized(mediaQueueLock) {
            mediaQueue.retainAll { pkg -> validByPkg.containsKey(pkg) }
            if (resumedFromAllPaused) {
                val newlyPlaying = validByPkg.entries.firstOrNull { isControllerPlaying(it.value) }?.key
                if (newlyPlaying != null) {
                    mediaQueue.removeAll { it.equals(newlyPlaying, ignoreCase = true) }
                    mediaQueue.add(0, newlyPlaying)
                }
            }
            if (mediaQueue.isEmpty() && vivoMain != null && validByPkg.containsKey(vivoMain)) {
                mediaQueue.add(vivoMain)
            }
            // Add playing sessions first if queue was empty, otherwise preserve existing front
            if (mediaQueue.isEmpty()) {
                for ((pkg, mc) in validByPkg) {
                    if (isControllerPlaying(mc) && pkg !in mediaQueue) {
                        mediaQueue.add(pkg)
                    }
                }
            }
            for (pkg in validByPkg.keys) {
                if (pkg !in mediaQueue) {
                    mediaQueue.add(pkg)
                }
            }
            val frontPkg = mediaQueue.firstOrNull()
            val frontMc = frontPkg?.let { validByPkg[it] }
            val frontManuallyPinned = frontPkg != null && frontPkg.equals(userManualPinPkg, ignoreCase = true)
            if (frontMc != null && !isControllerPlaying(frontMc) && !frontManuallyPinned) {
                val playingPkg = mediaQueue.firstOrNull { pkg ->
                    val mc = validByPkg[pkg]
                    mc != null && isControllerPlaying(mc)
                }
                if (playingPkg != null) {
                    mediaQueue.removeAll { it.equals(playingPkg, ignoreCase = true) }
                    mediaQueue.add(0, playingPkg)
                }
            }
            ArrayList(mediaQueue)
        }

        val wasPinned = pinnedMediaPkg
        if (orderedPkgs.size <= 1 || !hasAnyPlayingInRaw) {
            userManualPinPkg = null
            val soloPlaying = if (orderedPkgs.size == 1 && hasAnyPlayingInRaw) orderedPkgs[0] else null
            val needSwitchToSolo = soloPlaying != null &&
                (vivoMain == null ||
                    !vivoMain.equals(soloPlaying, ignoreCase = true) ||
                    (wasPinned != null && !wasPinned.equals(soloPlaying, ignoreCase = true)))
            if (wasPinned != null) {
                pinnedMediaPkg = null
                pendingMediaSwapPkg = null
                pendingMediaSwapUntilMs = 0L
                if (!needSwitchToSolo) {
                    broadcastPinnedMediaPkg(ctx, "")
                }
            }
            // Recovery / expiry handoff: if 1 player is actively playing (e.g. after a paused pinned
            // app expired from grace window, or the other app closed, or VIVO_SUPERX_TAG was cancelled)
            // yet Vivo's Main Music Island is absent or still showing the expired paused app, switch
            // MusicWidgetMix directly to the actively playing app without pinning it!
            if (needSwitchToSolo && soloPlaying != null && (wasPinned != null || now >= pendingMediaSwapUntilMs)) {
                pendingMediaSwapPkg = soloPlaying
                pendingMediaSwapUntilMs = now + 2500L
                broadcastPinnedMediaPkg(ctx, soloPlaying, switchOnly = true)
            }
        } else {
            // Auto-pin queue[0] (App 1, or user's rotated choice) as soon as 2+ active players run
            // while audio is playing, so App 2 / App 3 cannot steal Main Pill away from App 1!
            val desiredMain = orderedPkgs[0]
            if (!desiredMain.equals(pinnedMediaPkg, ignoreCase = true)) {
                pinnedMediaPkg = desiredMain
                pendingMediaSwapPkg = desiredMain
                pendingMediaSwapUntilMs = now + 1800L
                broadcastPinnedMediaPkg(ctx, desiredMain)
                mainHandler.postDelayed({ refreshDualMediaState(ctx) }, 1900L)
            }
        }

        val swapTarget = pendingMediaSwapPkg?.takeIf { now < pendingMediaSwapUntilMs }
        if (swapTarget == null && pendingMediaSwapPkg != null) {
            pendingMediaSwapPkg = null
            pendingMediaSwapUntilMs = 0L
        }

        val primaryPkg = orderedPkgs.firstOrNull()
        val primary = primaryPkg?.let { validByPkg[it] }

        // Pick next player in round-robin queue for the circular Side Bubble, while ensuring
        // outside the swap handoff window we never duplicate the artwork currently shown by Vivo!
        val secondaryPkg: String? = if (primary != null && primaryPkg != null && orderedPkgs.size >= 2 && hasAnyPlayingInRaw) {
            val candidates = orderedPkgs.drop(1)
            if (swapTarget == null && vivoMain != null && candidates.size > 1 && candidates[0].equals(vivoMain, ignoreCase = true)) {
                candidates.firstOrNull { !it.equals(vivoMain, ignoreCase = true) } ?: candidates[0]
            } else if (swapTarget == null && vivoMain != null && candidates[0].equals(vivoMain, ignoreCase = true)) {
                null
            } else {
                candidates[0]
            }
        } else {
            null
        }
        val secondary = secondaryPkg?.let { validByPkg[it] }

        if (secondary != null && secondaryPkg != null) {
            postSecondaryMediaBubble(ctx, secondary, secondaryPkg)
        } else {
            clearSecondaryMediaBubble(ctx)
        }

        // Schedule auto-hide refresh when the soonest paused player's grace window expires
        if (soonestExpiryDelayMs < Long.MAX_VALUE) {
            val expiryTask = Runnable { refreshDualMediaState(appCtx) }
            pausedMediaExpiryRunnable = expiryTask
            mainHandler.postDelayed(expiryTask, soonestExpiryDelayMs + 150L)
        }
    }

    private fun isControllerPlaying(mc: MediaController): Boolean {
        val st = mc.playbackState?.state ?: return false
        return st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
    }

    private fun postSecondaryMediaBubble(ctx: Context, secondary: MediaController, secondaryPkg: String) {
        val appCtx = ctx.applicationContext ?: ctx
        if (appCtx.packageName != FeatureRegistry.PKG_SYSTEMUI) return
        val nm = appCtx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        runCatching {
            val ch = NotificationChannel(
                CHANNEL_MEDIA_SIDE,
                "OriginHooks Dual Media",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                enableVibration(false)
                setSound(null, null)
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        val md = secondary.metadata
        val trackTitle = md?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: resolveAppLabel(ctx, secondaryPkg).ifEmpty { secondaryPkg }
        val sig = "$secondaryPkg|$trackTitle|${isControllerPlaying(secondary)}"
        if (sig == lastSideMediaSignature) return
        lastSideMediaSignature = sig

        val artBmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val icon = if (artBmp != null && !artBmp.isRecycled) {
            Icon.createWithBitmap(centerCropSquare(artBmp, ICON_BITMAP_SIZE_PX))
        } else {
            resolveAppBitmapIcon(ctx, secondaryPkg)
                ?: Icon.createWithResource(ctx, android.R.drawable.ic_media_play)
        }

        val swapIntent = Intent(ACTION_SWAP_PINNED_MEDIA).apply {
            setPackage(appCtx.packageName)
            putExtra(EXTRA_SWAP_PKG, secondaryPkg)
            putExtra(EXTRA_OTP_NONCE, otpSessionNonce)
        }
        val swapPi = PendingIntent.getBroadcast(
            appCtx,
            otpReqCounter.incrementAndGet(),
            swapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val leftInfo = Bundle().apply {
            putParcelable("island.superx.leftInfo.icon", icon)
        }
        val rightInfo = Bundle().apply {
            putCharSequence("island.superx.rightInfo.content", trackTitle.take(18))
            putParcelable("island.superx.rightInfo.clickResp", swapPi)
        }
        val islandBundle = Bundle().apply {
            putInt("island.superx.leftTemplate", 1)
            putInt("island.superx.rightTemplate", 4)
            putParcelable("island.superx.leftInfo", leftInfo)
            putParcelable("island.superx.rightInfo", rightInfo)
            putParcelable("island.superx.clickResp", swapPi)
            putInt("island.superx.islandClick", 1)
            // priority = 5 (PRIORITY_LEVEL_FIVE): strictly below BUSINESS_WALKMAN (4) so the primary
            // player stays on Main Island while this 2nd player sits cleanly in the circular Side Bubble!
            // On OriginOS 5 (API <= 35), `islandType = 1` forces BUSINESS_SUGGESTION -> ATOM_ISLAND_SINGLE (1),
            // so pass 0 (`BUSINESS_NEW_SUPER_X` -> ATOM_ISLAND_COMBINATION = 2) on OS 5.
            putInt("island.superx.priority", 5)
            putInt("island.superx.islandType", if (Build.VERSION.SDK_INT <= 35) 0 else 1)
            putInt("island.superx.islandShowType", 2)
            putBoolean("island.superx.permanent", false)
            putBoolean("island.superx.forceShow", false)
            putInt("island.superx.showTime", -1)
            putString("island.superx.business", "ORIGINHOOKS_MEDIA_SIDE")
        }

        val notif = Notification.Builder(appCtx, CHANNEL_MEDIA_SIDE)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(resolveAppLabel(appCtx, secondaryPkg))
            .setContentText(trackTitle)
            .setContentIntent(swapPi)
            .build().apply {
                extras.putInt("notification.superx.operation", 0)
                extras.putBoolean("notification.superx.islandNotify", true)
                extras.putParcelable(KEY_SUPERX_ISLAND, islandBundle)
                extras.putInt(KEY_SUPERX_DISPLAYS, 256) // Island-only (no statusbar icon clutter)
                extras.putInt("notification.superx.newNode", nodeSeq.incrementAndGet())
                extras.putBoolean(KEY_SYNTHETIC_ISLAND, true)
                extras.putBoolean(KEY_SYNTHETIC_PROCESSED, true)
            }
        runCatching {
            nm.notify(NOTIF_TAG_MEDIA_SIDE, NOTIF_ID_SECONDARY_MEDIA, notif)
            sideBubbleNeedsCancel = true
        }
    }

    private fun clearSecondaryMediaBubble(ctx: Context) {
        if (lastSideMediaSignature == null && !sideBubbleNeedsCancel) return
        lastSideMediaSignature = null
        sideBubbleNeedsCancel = false
        runCatching {
            val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            // Vivo NMS rewrites the tag of `islandNotify = true` notifications to "VIVO_SUPERX_TAG"!
            // Cancel under BOTH tags + untagged so it is always cleared cleanly on OS 5 & OS 6.
            nm?.cancel("VIVO_SUPERX_TAG", NOTIF_ID_SECONDARY_MEDIA)
            nm?.cancel(NOTIF_TAG_MEDIA_SIDE, NOTIF_ID_SECONDARY_MEDIA)
            nm?.cancel(NOTIF_ID_SECONDARY_MEDIA)
        }
    }

    private fun broadcastPinnedMediaPkg(
        ctx: Context,
        pkg: String,
        clearIfIdle: Boolean = false,
        switchOnly: Boolean = false,
    ) {
        for (target in arrayOf(FeatureRegistry.PKG_VIVO_MUSIC_WIDGET, FeatureRegistry.PKG_VIVO_SPS)) {
            runCatching {
                val intent = Intent(MusicIslandHook.ACTION_PIN_MEDIA_PKG).apply {
                    setPackage(target)
                    putExtra(MusicIslandHook.EXTRA_PIN_PKG, pkg)
                    if (clearIfIdle) {
                        putExtra(MusicIslandHook.EXTRA_CLEAR_IF_IDLE, true)
                    }
                    if (switchOnly) {
                        putExtra(MusicIslandHook.EXTRA_SWITCH_ONLY, true)
                    }
                }
                ctx.sendBroadcast(intent)
            }
        }
    }

    private fun extractJsonStringField(json: String, field: String): String? {
        val marker = "\"$field\":\""
        val start = json.indexOf(marker)
        if (start < 0) return null
        val valStart = start + marker.length
        val end = json.indexOf('"', valStart)
        if (end <= valStart) return null
        return json.substring(valStart, end)
    }

    private fun centerCropSquare(src: Bitmap, size: Int): Bitmap {
        val w = src.width.coerceAtLeast(1)
        val h = src.height.coerceAtLeast(1)
        val side = minOf(w, h)
        val x = (w - side) / 2
        val y = (h - side) / 2
        val cropped = Bitmap.createBitmap(src, x, y, side, side)
        val scaled = Bitmap.createScaledBitmap(cropped, size, size, true)
        if (cropped !== src && cropped !== scaled) cropped.recycle()
        return scaled
    }

    private fun isDownloadBlacklisted(pkg: String): Boolean {
        val base = pkg.substringBefore(':')
        return base in downloadBlacklist || pkg in downloadBlacklist
    }

    private fun broadcastDownloadState(ctx: Context?, pkg: String, active: Boolean) {
        if (!downloadExitAnimEnabled || ctx == null) return
        runCatching {
            val intent = Intent(IslandLauncherHook.ACTION_DOWNLOAD_STATE).apply {
                setPackage(FeatureRegistry.PKG_BBK_LAUNCHER)
                putExtra(IslandLauncherHook.EXTRA_PACKAGE, pkg)
                putExtra(IslandLauncherHook.EXTRA_ACTIVE, active)
            }
            ctx.applicationContext.sendBroadcast(intent)
        }
    }

    private fun handleNotificationRemoved(sbn: StatusBarNotification, cl: ClassLoader?) {
        val key = sbn.key ?: return
        val pkg = sbn.packageName
        if (pkg != null) {
            callRecords[pkg]?.lastSeen = System.currentTimeMillis()
            activeDownloadKeyByPkg.remove(pkg, key)
            broadcastDownloadState(resolveContext(cl ?: pluginClassLoader), pkg, false)
            if (pkg == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET) {
                vivoMainMusicPkg = null
                resolveContext(cl ?: pluginClassLoader)?.let { mediaCtx ->
                    if (pinnedMediaPkg != null) {
                        pinnedMediaPkg = null
                        broadcastPinnedMediaPkg(mediaCtx, "")
                    }
                    clearSecondaryMediaBubble(mediaCtx)
                    // If another player is still actively playing (e.g., pinned app closed while
                    // App 2 keeps playing), re-evaluate after 350ms so App 2 surfaces on Main Island!
                    mainHandler.postDelayed({ refreshDualMediaState(mediaCtx) }, 350L)
                }
            }
            val base = pkg.substringBefore(':')
            val mediaKeys = activeMediaNotifKeys[base]
            if (mediaKeys != null && mediaKeys.remove(key)) {
                if (mediaKeys.isEmpty()) activeMediaNotifKeys.remove(base, mediaKeys)
                resolveContext(cl ?: pluginClassLoader)?.let { mediaCtx ->
                    mainHandler.post { refreshDualMediaState(mediaCtx) }
                }
            }
        }
        ongoingLiveTrackers.remove(key)
        recordingStartByKey.remove(key)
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
        if (isUserApp(ctx, pkg)) return true
        if (!systemAppsEnabled) return false
        if (pkg in EXCLUDED_SYSTEM_PACKAGES) return false
        if (pkg in SYSTEM_APP_NOTIFICATION_ALLOWLIST) return true
        return hasLauncherActivity(ctx, pkg)
    }

    private fun hasLauncherActivity(ctx: Context?, pkg: String): Boolean {
        if (ctx == null) return false
        return runCatching {
            ctx.packageManager.getLaunchIntentForPackage(pkg) != null
        }.getOrDefault(false)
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

        private const val CLASS_ISLAND_DATA_CONTROLLER =
            "com.vivo.island.data.AtomIslandsDataController"
        private const val CLASS_ISLAND_DISPLAY_CONTROLLER =
            "com.vivo.island.data.AtomIslandDisplayController"
        private const val CLASS_ISLAND_DATA_RECEIVER =
            "com.vivo.island.data.AtomIslandsDataReceiver"
        private const val CLASS_CAPSULE_SWIPE_HELPER =
            "com.vivo.island.view.CapsuleSwipeHelper"
        private const val CLASS_CONTAINER_ANIMATOR_COMMON =
            "com.vivo.island.animation.ContainerAnimatorCommon"
        private const val CLASS_SUPERX_NOTIFICATION_POLICY =
            "com.vivo.systemuiplugin.notification.superx.policy.VivoSuperXNotificationPolicy"
        private const val CLASS_NOTIF_COLLECTION =
            "com.android.systemui.statusbar.notification.collection.NotifCollection"
        private const val PAUSED_TIMER_SHOW_SEC = 15
        private const val PAUSED_TIMER_COLLAPSE_GRACE_MS = 8_000L
        private const val PAUSED_MEDIA_GRACE_MS = 8_000L
        private const val KEY_SUPERX_ISLAND = "notification.superx.island"
        private const val KEY_SUPERX_DISPLAYS = "notification.superx.displays"
        private const val KEY_SYNTHETIC_ISLAND = "originhooks.synthetic.island"
        private const val KEY_KEEP_IN_SHADE = "originhooks.keep_in_shade"
        private const val KEY_SYNTHETIC_PROCESSED = "originhooks.synthetic.processed"
        private const val ACTION_COPY_OTP = "com.originhooks.action.COPY_OTP"
        private const val ACTION_SWAP_PINNED_MEDIA = "com.originhooks.action.SWAP_PINNED_MEDIA"
        private const val EXTRA_SWAP_PKG = "swap_pkg"
        private const val CHANNEL_MEDIA_SIDE = "originhooks_dual_media_side"
        private const val NOTIF_TAG_MEDIA_SIDE = "originhooks_dual_media"
        private const val NOTIF_ID_SECONDARY_MEDIA = 9811
        private const val CLASS_SMARTSHOT_RECORDER_SERVICE =
            "com.vivo.smartshot.fullscreenrecorder.FullScreenRecorderService"
        private const val ACTION_SMARTSHOT_TOGGLE_PAUSE = "com.originhooks.action.SMARTSHOT_TOGGLE_PAUSE"
        private const val ACTION_SMARTSHOT_STOP = "com.originhooks.action.SMARTSHOT_STOP"
        private const val EXTRA_SMARTSHOT_PAUSE = "pause"
        private const val EXTRA_SMARTSHOT_STATE_PAUSED = "originhooks.smartshot.paused"
        private const val EXTRA_SMARTSHOT_STATE_BASE_ELAPSED = "originhooks.smartshot.base_elapsed_ms"
        private const val EXTRA_SMARTSHOT_STATE_PAUSED_ELAPSED = "originhooks.smartshot.paused_elapsed_ms"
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
        private val OTP_PREFIXED_PATTERN = Pattern.compile("(?<![A-Za-z0-9])[Gg][-\\s]?(\\d{5,8})(?![\\dA-Za-z])")
        private val OTP_GROUPED_PATTERN = Pattern.compile("(?<![\\dA-Za-z])(\\d{3})[-\\s](\\d{3})(?![\\dA-Za-z])")
        private val OTP_DIGITS_PATTERN = Pattern.compile("(?<![\\dA-Za-z.,])(\\d{4,8})(?![\\dA-Za-z.,])")
        private val URL_STRIP_REGEX = Regex("https?://\\S+", RegexOption.IGNORE_CASE)
        private val PHONE_STRIP_REGEX = Regex("(?:\\+\\d{1,3}[-\\s]?)?\\b0?\\d{9,11}\\b")
        private val CARD_ACCOUNT_STRIP_REGEX = Regex("(?:\\*{2,}|x{2,}|tk\\s*|stk\\s*|card\\s*)\\d{4,}", RegexOption.IGNORE_CASE)
        private val ORDER_ID_STRIP_REGEX = Regex("(?:#|id[:\\s]?|ref[:\\s]?|gd)\\d{4,}", RegexOption.IGNORE_CASE)
        private val DATE_TIME_STRIP_REGEX = Regex("\\b\\d{1,4}[/:.-]\\d{1,2}(?:[/:.-]\\d{1,4})?\\b")
        private val CURRENCY_STRIP_REGEX = Regex("\\b\\d[\\d.,]*\\s*(?:vnd|vnđ|đ|usd|eur|rub|cny|¥|\\$|€|₽)\\b", RegexOption.IGNORE_CASE)

        private val OTP_KEYWORDS = listOf(
            "otp",
            "mã xác",
            "ma xac",
            "mã bảo mật",
            "ma bao mat",
            "mã số bí mật",
            "ma so bi mat",
            "mã giao dịch",
            "ma giao dich",
            "mã truy cập",
            "ma truy cap",
            "mã pin",
            "ma pin",
            "xác thực",
            "xac thuc",
            "xác nhận",
            "xac nhan",
            "xác minh",
            "xac minh",
            "mã đăng nhập",
            "ma dang nhap",
            "mã kích hoạt",
            "ma kich hoat",
            "mã đặt lại",
            "ma dat lai",
            "verification",
            "verify",
            "passcode",
            "security code",
            "auth code",
            "login code",
            "sign-in code",
            "signin code",
            "one-time",
            "one time",
            "2fa",
            "pin code",
            "confirm code",
            "confirmation code",
            "secret code",
            "код",
            "подтверж",
            "验证码",
            "校验码",
            "动态码",
            "确认码",
            "認証コード",
            "인증번호",
            "รหัสยืนยัน",
        )

        private val RECORDING_PACKAGES = setOf(
            "com.vivo.smartshot",
            "com.android.bbksoundrecorder",
            "com.vivo.soundrecorder",
            "com.google.android.apps.recorder",
            "com.sec.android.app.voicenote",
            "com.hecorat.screenrecorder.free",
            "videoeditor.videorecorder.screenrecorder",
            "com.kimcy929.screenrecorder",
        )

        private val SYSTEM_APP_NOTIFICATION_ALLOWLIST = setOf(
            "com.vivo.smartshot",
            "com.android.bbksoundrecorder",
            "com.vivo.soundrecorder",
            "com.android.mms",
            "com.android.mms.service",
            "com.bbk.calendar",
            "com.android.calendar",
            "com.android.notes",
            "com.vivo.email",
            "com.android.email",
            "com.vivo.weather",
            "com.vivo.gallery",
            "com.android.filemanager",
            "com.vivo.easyshare",
            "com.vivo.health",
            "com.iqoo.secure",
            "com.vivo.space",
            "com.bbk.theme",
            "com.bbk.appstore",
            "com.android.contacts",
            "com.android.settings",
            "com.android.bluetooth",
            "com.android.providers.downloads",
            "com.android.BBKClock",
            "com.vivo.browser",
        )

        private val EXCLUDED_SYSTEM_PACKAGES = setOf(
            "android",
            FeatureRegistry.PKG_SYSTEMUI,
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
            FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
            "com.vivo.abe",
            "com.vivo.pem",
        )

        private val VOIP_CALL_PACKAGES = setOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.discord",
            "com.viber.voip",
            "com.zing.zalo",
            "com.facebook.orca",
            "com.google.android.dialer",
            "com.android.incallui",
            "com.android.server.telecom",
        )

        private val YANDEX_NAV_PACKAGES = setOf(
            "ru.yandex.yandexmaps",
            "ru.yandex.yandexnavi",
            "com.yandex.maps",
            "com.yandex.navigator",
        )

        private val TAXI_PACKAGES = setOf(
            "com.grabtaxi.passenger",
            "xyz.be.customer",
            "com.gsm.customer",
            "com.gojek.app",
            "com.ubercab",
            "ru.yandex.taxi",
            "com.didi.global",
            "ru.citymobile.citystar",
            "ee.mtakso.client",
        )

        private val DELIVERY_PACKAGES = setOf(
            "com.deliverynow",
            "com.shopee.vn",
            "ru.yandex.eda",
            "ru.samokat",
            "com.instamart",
            "ru.deliveryclub",
            "ru.cdek.client",
            "ru.ozon.app.android",
        )
    }
}
