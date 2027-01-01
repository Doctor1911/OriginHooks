package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.util.LruCache
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import io.github.libxposed.api.XposedInterface
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Karaoke Live Lyrics Strip below Atomic Island (`com.android.systemui`, Dual OriginOS 5/6/7).
 *
 * Monitors active MediaSessions (Spotify, YouTube Music, Apple Music, Zing MP3, NCT, QQ Music, etc.),
 * fetches synced LRC lyrics asynchronously from LRCLIB (with in-memory LRU cache), and renders a
 * sleek frosted glass pill directly below the Atomic Island with:
 *  - Smooth karaoke highlight fill tinted by album art color
 *  - Animated 3-dot interlude indicator during instrumental breaks
 *  - Optional 2nd-line next-lyric preview
 *  - Auto-hide on lockscreen, AOD, fullscreen/landscape, or when Atomic Island expands into a card
 */
class IslandLyricStripHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val receiverRegistered = AtomicBoolean(false)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var dualLine: Boolean = false
    @Volatile private var opacityPct: Int = 68
    @Volatile private var fontSp: Int = 12
    @Volatile private var offsetYDp: Int = 4
    @Volatile private var hideLandscape: Boolean = true
    @Volatile private var syncOffsetMs: Int = 0
    @Volatile private var onlineFetch: Boolean = true

    @Volatile private var hostContext: Context? = null
    private var windowManager: WindowManager? = null
    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var stripView: KaraokeLyricPillView? = null
    private var stripLp: WindowManager.LayoutParams? = null

    private val lrcCache = LruCache<String, List<TimedLyricLine>>(48)
    @Volatile private var currentTrackKey: String = ""
    @Volatile private var currentLyrics: List<TimedLyricLine> = emptyList()
    @Volatile private var currentAccentColor: Int = Color.parseColor("#38BDF8")
    @Volatile private var isPlayingNow: Boolean = false
    @Volatile private var basePosMs: Long = 0L
    @Volatile private var basePosUpdateTime: Long = 0L
    @Volatile private var playbackSpeed: Float = 1f
    @Volatile private var cachedScreenInteractive: Boolean = true
    @Volatile private var cachedKeyguardLocked: Boolean = false
    @Volatile private var cachedStatusBarHeightPx: Int = 0

    private var frameScheduled = false
    private var lastFrameDrawMs = 0L

    private val sessionListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        mainHandler.post { bindBestController(controllers) }
    }

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            mainHandler.post { updatePlaybackState(state) }
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            mainHandler.post { updateMetadata(metadata) }
        }

        override fun onSessionDestroyed() {
            mainHandler.post { pollActiveSessions() }
        }
    }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (cleanedUp) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    cachedScreenInteractive = false
                    cachedKeyguardLocked = true
                }
                Intent.ACTION_SCREEN_ON -> {
                    cachedScreenInteractive = true
                    refreshPowerAndKeyguardState()
                }
                Intent.ACTION_USER_PRESENT -> {
                    cachedScreenInteractive = true
                    cachedKeyguardLocked = false
                }
                Intent.ACTION_CONFIGURATION_CHANGED -> {
                    cachedStatusBarHeightPx = 0
                }
                IslandGlowHook.ACTION_ISLAND_GEOMETRY_SYNC -> {
                    val state = intent.getIntExtra(IslandGlowHook.EXTRA_ISLAND_STATE, 0)
                    val bottomPx = intent.getIntExtra(IslandGlowHook.EXTRA_ISLAND_BOTTOM_PX, 0)
                    val accent = intent.getIntExtra(IslandGlowHook.EXTRA_ISLAND_COLOR, 0)
                    IslandLiveBridge.updateIslandGeometry(state, bottomPx)
                    if (accent != 0) IslandLiveBridge.updateAccent(accent, accent)
                    mainHandler.post { updateWindowPosition() }
                }
            }
            mainHandler.post { updateOverlayVisibility() }
        }
    }

    // Only poll lazily (every 20s) when no active controller is attached — zero Binder IPC during playback!
    private val sessionPollRunnable = object : Runnable {
        override fun run() {
            if (!enabled) return
            if (activeController == null) {
                pollActiveSessions()
                mainHandler.postDelayed(this, 20_000L)
            }
        }
    }

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameScheduled = false
            if (!enabled || !isPlayingNow || currentLyrics.isEmpty() || !cachedScreenInteractive || cachedKeyguardLocked) return
            val view = stripView ?: return
            if (view.visibility != View.VISIBLE) return
            val now = SystemClock.uptimeMillis()
            if (now - lastFrameDrawMs >= 33L) { // ~30fps pure draw invalidation — zero Binder IPC!
                lastFrameDrawMs = now
                // Pick up IslandLiveBridge geometry changes even when no broadcast arrives.
                updateWindowPosition()
                view.invalidate()
            }
            scheduleNextFrame()
        }
    }

    fun install(cl: ClassLoader) {
        if (cleanedUp) return
        reloadConfig()
        module.log(Log.INFO, TAG, "install enabled=$enabled onlineFetch=$onlineFetch")
        hookContextBootstrap(cl)
        scheduleInitRetry()
    }

    private val initRetryRunnable = object : Runnable {
        private var attempts = 0
        override fun run() {
            if (!enabled || cleanedUp) return
            if (hostContext == null) {
                attempts++
                tryInitFromCurrentApp()
                if (hostContext == null && attempts <= 20) {
                    mainHandler.postDelayed(this, 2000L)
                } else if (hostContext == null) {
                    module.log(Log.WARN, TAG, "Context init failed after $attempts attempts")
                }
            }
        }
    }

    private fun scheduleInitRetry() {
        mainHandler.removeCallbacks(initRetryRunnable)
        mainHandler.postDelayed(initRetryRunnable, 1500L)
    }

    fun exportState(out: MutableMap<String, Any>) {
        if (IslandLiveBridge.islandBottomPx > 0) {
            out["lyric_strip_island_bottom_px"] = IslandLiveBridge.islandBottomPx
            out["lyric_strip_island_state"] = IslandLiveBridge.islandState
        }
    }

    fun restoreState(saved: Map<*, *>) {
        if (cleanedUp) return
        val bottomPx = (saved["lyric_strip_island_bottom_px"] as? Int) ?: 0
        val state = (saved["lyric_strip_island_state"] as? Int) ?: 0
        if (bottomPx > 0) {
            IslandLiveBridge.updateIslandGeometry(state, bottomPx)
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        stopAnimation()
        detachController()
        runCatching { mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionListener) }
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { hostContext?.unregisterReceiver(systemReceiver) }
        }
        runCatching { ioExecutor.shutdownNow() }
        mainHandler.post { removeStripView() }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_LYRIC_STRIP_SHOW_STRIP &&
            key != HookPreferences.KEY_LYRIC_STRIP_DUAL_LINE &&
            key != HookPreferences.KEY_LYRIC_STRIP_OPACITY &&
            key != HookPreferences.KEY_LYRIC_STRIP_FONT_SP &&
            key != HookPreferences.KEY_LYRIC_STRIP_OFFSET_Y_DP &&
            key != HookPreferences.KEY_LYRIC_STRIP_HIDE_LANDSCAPE &&
            key != HookPreferences.KEY_LYRIC_STRIP_SYNC_OFFSET_MS &&
            key != HookPreferences.KEY_LYRIC_STRIP_ONLINE_FETCH
        ) {
            return
        }
        val wasEnabled = enabled
        reloadConfig()
        mainHandler.post {
            if (enabled) {
                if (hostContext == null) tryInitFromCurrentApp()
                if (!wasEnabled) {
                    startSessionMonitoring()
                    requestIslandGeometrySync()
                }
                stripView?.refreshStyle()
                updateWindowPosition()
                updateOverlayVisibility()
            } else {
                stopAnimation()
                mainHandler.removeCallbacks(sessionPollRunnable)
                detachController()
                removeStripView()
            }
        }
    }

    private fun reloadConfig() {
        if (cleanedUp) {
            enabled = false
            return
        }
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        val master = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        val showStrip = runCatching {
            prefs.getBoolean(HookPreferences.KEY_LYRIC_STRIP_SHOW_STRIP, true)
        }.getOrDefault(true)
        enabled = master && showStrip
        dualLine = runCatching {
            prefs.getBoolean(HookPreferences.KEY_LYRIC_STRIP_DUAL_LINE, false)
        }.getOrDefault(false)
        opacityPct = runCatching {
            prefs.getInt(HookPreferences.KEY_LYRIC_STRIP_OPACITY, 68)
        }.getOrDefault(68).coerceIn(20, 95)
        fontSp = runCatching {
            prefs.getInt(HookPreferences.KEY_LYRIC_STRIP_FONT_SP, 12)
        }.getOrDefault(12).coerceIn(10, 16)
        offsetYDp = runCatching {
            prefs.getInt(HookPreferences.KEY_LYRIC_STRIP_OFFSET_Y_DP, 4)
        }.getOrDefault(4).coerceIn(-12, 36)
        hideLandscape = runCatching {
            prefs.getBoolean(HookPreferences.KEY_LYRIC_STRIP_HIDE_LANDSCAPE, true)
        }.getOrDefault(true)
        syncOffsetMs = runCatching {
            prefs.getInt(HookPreferences.KEY_LYRIC_STRIP_SYNC_OFFSET_MS, 0)
        }.getOrDefault(0).coerceIn(-2000, 2000)
        onlineFetch = runCatching {
            prefs.getBoolean(HookPreferences.KEY_LYRIC_STRIP_ONLINE_FETCH, true)
        }.getOrDefault(true)
    }

    private fun hookContextBootstrap(cl: ClassLoader) {
        runCatching {
            val psbvCls = Class.forName(
                "com.android.systemui.statusbar.phone.PhoneStatusBarView",
                false,
                cl,
            )
            val attach = runCatching { psbvCls.getDeclaredMethod("onAttachedToWindow") }.getOrNull()
                ?: psbvCls.getMethod("onAttachedToWindow")
            attach.isAccessible = true
            module.hook(attach)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val v = chain.thisObject as? View
                    if (!cleanedUp && v != null && hostContext == null) {
                        val ctx = v.context.applicationContext ?: v.context
                        mainHandler.post { initWithContext(ctx) }
                    }
                    res
                }
        }
    }

    private fun tryInitFromCurrentApp() {
        if (cleanedUp) return
        if (hostContext != null) {
            if (enabled) startSessionMonitoring()
            return
        }
        val ctx = IslandMediaArt.currentApplication() ?: return
        initWithContext(ctx)
    }

    private fun refreshPowerAndKeyguardState() {
        val ctx = hostContext ?: return
        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        cachedScreenInteractive = pm?.isInteractive != false
        cachedKeyguardLocked = km?.isKeyguardLocked == true
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun initWithContext(ctx: Context) {
        if (cleanedUp || hostContext != null) return
        hostContext = ctx
        windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        mediaSessionManager = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        refreshPowerAndKeyguardState()
        module.log(Log.INFO, TAG, "initWithContext pkg=${ctx.packageName} enabled=$enabled wm=${windowManager != null} msm=${mediaSessionManager != null}")
        if (receiverRegistered.compareAndSet(false, true)) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                addAction(IslandGlowHook.ACTION_ISLAND_GEOMETRY_SYNC)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    ctx.registerReceiver(systemReceiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    ctx.registerReceiver(systemReceiver, filter)
                }
            }.onFailure { receiverRegistered.set(false) }
        }
        if (enabled) {
            startSessionMonitoring()
            requestIslandGeometrySync()
        }
    }

    private fun requestIslandGeometrySync() {
        val ctx = hostContext ?: return
        runCatching {
            val intent = Intent(IslandGlowHook.ACTION_ISLAND_GEOMETRY_REQUEST).apply {
                setPackage(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)
            }
            ctx.sendBroadcast(intent)
        }
    }

    private fun startSessionMonitoring() {
        val msm = mediaSessionManager ?: return
        val ctx = hostContext ?: return
        var listenerRegistered = runCatching {
            msm.addOnActiveSessionsChangedListener(sessionListener, null)
            true
        }.getOrDefault(false)
        if (!listenerRegistered) {
            val listeners = listOf(
                ComponentName(ctx, NotificationListenerService::class.java),
                ComponentName(FeatureRegistry.PKG_SYSTEMUI, "com.android.systemui.statusbar.NotificationListener"),
                ComponentName(FeatureRegistry.PKG_SYSTEMUI, "com.android.systemui.statusbar.phone.NotificationListener"),
            )
            for (component in listeners) {
                listenerRegistered = runCatching {
                    msm.addOnActiveSessionsChangedListener(sessionListener, component)
                    true
                }.getOrDefault(false)
                if (listenerRegistered) break
            }
        }
        module.log(Log.INFO, TAG, "startSessionMonitoring listenerRegistered=$listenerRegistered")
        pollActiveSessions()
        mainHandler.removeCallbacks(sessionPollRunnable)
        if (activeController == null) {
            mainHandler.postDelayed(sessionPollRunnable, 20_000L)
        }
    }

    private fun pollActiveSessions() {
        if (!enabled) return
        val msm = mediaSessionManager ?: return
        val ctx = hostContext ?: return
        var sessions = runCatching { msm.getActiveSessions(null) }.getOrNull()
        if (sessions.isNullOrEmpty()) {
            val candidates = listOf(
                ComponentName(ctx, NotificationListenerService::class.java),
                ComponentName(FeatureRegistry.PKG_SYSTEMUI, "com.android.systemui.statusbar.NotificationListener"),
                ComponentName(FeatureRegistry.PKG_SYSTEMUI, "com.android.systemui.statusbar.phone.NotificationListener"),
            )
            for (component in candidates) {
                sessions = runCatching { msm.getActiveSessions(component) }.getOrNull()
                if (!sessions.isNullOrEmpty()) break
            }
        }
        module.log(Log.DEBUG, TAG, "pollActiveSessions count=${sessions?.size ?: -1}")
        bindBestController(sessions)
    }

    private fun bindBestController(controllers: List<MediaController>?) {
        if (controllers.isNullOrEmpty()) {
            detachController()
            isPlayingNow = false
            updateOverlayVisibility()
            return
        }
        val best = controllers.firstOrNull { IslandMediaArt.isPlaying(it) } ?: controllers.firstOrNull()
        module.log(Log.DEBUG, TAG, "bindBestController count=${controllers.size} best=${best?.packageName}")
        if (best == null) {
            detachController()
            isPlayingNow = false
            updateOverlayVisibility()
            return
        }
        if (activeController?.sessionToken == best.sessionToken) {
            updatePlaybackState(best.playbackState)
            updateMetadata(best.metadata)
            return
        }
        detachController()
        activeController = best
        runCatching { best.registerCallback(controllerCallback, mainHandler) }
        updatePlaybackState(best.playbackState)
        updateMetadata(best.metadata)
    }

    private fun detachController() {
        val prev = activeController ?: return
        activeController = null
        runCatching { prev.unregisterCallback(controllerCallback) }
    }

    private fun updatePlaybackState(state: PlaybackState?) {
        if (state == null) {
            isPlayingNow = false
            updateOverlayVisibility()
            return
        }
        val playing = state.state == PlaybackState.STATE_PLAYING
        isPlayingNow = playing
        basePosMs = state.position.coerceAtLeast(0L)
        basePosUpdateTime = if (state.lastPositionUpdateTime > 0L) {
            state.lastPositionUpdateTime
        } else {
            SystemClock.elapsedRealtime()
        }
        playbackSpeed = if (state.playbackSpeed > 0.1f) state.playbackSpeed else 1f
        updateOverlayVisibility()
    }

    private fun updateMetadata(md: MediaMetadata?) {
        if (md == null) return
        val title = md.getString(MediaMetadata.METADATA_KEY_TITLE)?.trim().orEmpty()
        val artist = (md.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: "").trim()
        val album = md.getString(MediaMetadata.METADATA_KEY_ALBUM)?.trim().orEmpty()
        val durationSec = (md.getLong(MediaMetadata.METADATA_KEY_DURATION) / 1000L).toInt()
        if (title.isEmpty()) return

        // Mornye karaoke mode rewrites METADATA_KEY_ARTIST with the current lyric line on
        // every line while title/album stay stable. Only for Mornye, key the track by
        // title+album so those transient artist updates do not clear/reload the lyrics;
        // other players keep title+artist so same-title tracks stay distinct.
        val isMornye = activeController?.packageName == "com.zarz.mornye"
        val key = if (isMornye) {
            if (album.isNotEmpty()) "$title||$album" else title
        } else {
            "$title||$artist"
        }
        if (key == currentTrackKey) return
        currentTrackKey = key
        currentLyrics = emptyList()
        HookImpactReporter.record(
            metricKey = ImpactMetric.ISLAND_TRACKS.key,
            cooldownMs = 5_000L,
            cooldownKey = "island_track",
        )
        module.log(Log.INFO, TAG, "updateMetadata title='$title' artist='$artist' album='$album' duration=$durationSec")

        val art = runCatching {
            md.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: md.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        }.getOrNull()

        val cached = lrcCache.get(key)
        if (cached != null) {
            currentLyrics = cached
            if (art != null) {
                ioExecutor.execute {
                    extractDominantAccent(art)?.let { currentAccentColor = it }
                }
            }
            updateOverlayVisibility()
            return
        }

        ioExecutor.execute {
            if (art != null) {
                extractDominantAccent(art)?.let { currentAccentColor = it }
            }
            var fetched: List<TimedLyricLine> = emptyList()
            var source = "none"
            val local = runCatching { LocalMlrc.findRaw(title, artist) }.getOrNull()
            if (local != null) {
                val parsed = runCatching { LocalMlrc.parse(local.second) }.getOrDefault(emptyList())
                if (parsed.isNotEmpty()) {
                    fetched = parsed
                    source = "local:" + local.first
                }
            }
            if (fetched.isEmpty() && onlineFetch) {
                val online = runCatching { fetchSyncedLyricsFromLrclib(title, artist, durationSec) }
                    .getOrDefault(emptyList())
                if (online.isNotEmpty()) {
                    fetched = online
                    source = "lrclib"
                }
            }
            lrcCache.put(key, fetched)
            module.log(Log.INFO, TAG, "Lyrics ${fetched.size} lines source=$source onlineFetch=$onlineFetch track='$title' artist='$artist'")
            mainHandler.post {
                if (currentTrackKey == key) {
                    currentLyrics = fetched
                    activeController?.playbackState?.let { updatePlaybackState(it) }
                    updateOverlayVisibility()
                }
            }
        }
    }

    private fun currentPlaybackPosMs(): Long {
        if (!isPlayingNow) return basePosMs + syncOffsetMs
        val delta = ((SystemClock.elapsedRealtime() - basePosUpdateTime) * playbackSpeed).toLong()
        return (basePosMs + delta + syncOffsetMs).coerceAtLeast(0L)
    }

    private fun updateOverlayVisibility() {
        val ctx = hostContext ?: return
        val isLand = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val expanded = IslandLiveBridge.isIslandExpanded()

        val shouldShow = enabled &&
            isPlayingNow &&
            currentLyrics.isNotEmpty() &&
            cachedScreenInteractive &&
            !cachedKeyguardLocked &&
            !(hideLandscape && isLand) &&
            !expanded

        if (!shouldShow) {
            stripView?.visibility = View.GONE
            stopAnimation()
            return
        }
        ensureStripView()
        updateWindowPosition()
        stripView?.visibility = View.VISIBLE
        stripView?.invalidate()
        scheduleNextFrame()
    }

    @SuppressLint("InlinedApi")
    private fun ensureStripView() {
        if (stripView != null) return
        val ctx = hostContext ?: return
        val wm = windowManager ?: return
        val view = KaraokeLyricPillView(ctx)
        val dp = ctx.resources.displayMetrics.density
        val maxW = (ctx.resources.displayMetrics.widthPixels * 0.88f).toInt()
        val heightPx = computePillHeightPx(ctx)

        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        for (type in OVERLAY_TYPES) {
            val lp = WindowManager.LayoutParams(
                maxW,
                heightPx,
                type,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                x = 0
                y = computeAnchorYPx(ctx)
                title = "OriginHooksLyricStrip"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            val addError = runCatching { wm.addView(view, lp) }.exceptionOrNull()
            if (addError == null) {
                stripView = view
                stripLp = lp
                module.log(Log.INFO, TAG, "Attached Karaoke Lyric Strip overlay (type=$type y=${lp.y} w=$maxW h=$heightPx)")
                return
            } else {
                module.log(Log.WARN, TAG, "addView failed type=$type error=${addError.javaClass.simpleName}:${addError.message}")
            }
        }
    }

    private fun updateWindowPosition() {
        val ctx = hostContext ?: return
        val wm = windowManager ?: return
        val v = stripView ?: return
        val lp = stripLp ?: return
        val targetY = computeAnchorYPx(ctx)
        val targetH = computePillHeightPx(ctx)
        val targetW = (ctx.resources.displayMetrics.widthPixels * 0.88f).toInt()
        if (lp.y != targetY || lp.height != targetH || lp.width != targetW) {
            lp.y = targetY
            lp.height = targetH
            lp.width = targetW
            runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    private fun removeStripView() {
        val v = stripView ?: return
        stripView = null
        stripLp = null
        runCatching { windowManager?.removeViewImmediate(v) }
    }

    private fun computeAnchorYPx(ctx: Context): Int {
        val dp = ctx.resources.displayMetrics.density
        var sbHeight = cachedStatusBarHeightPx
        if (sbHeight <= 0) {
            val resId = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
            sbHeight = if (resId > 0) ctx.resources.getDimensionPixelSize(resId) else (36f * dp).toInt()
            cachedStatusBarHeightPx = sbHeight
        }
        val islandBottom = IslandLiveBridge.islandBottomPx
        val base = if (islandBottom in (sbHeight / 2)..(sbHeight * 2)) {
            islandBottom
        } else {
            // Collapsed Atomic Island pill sits inside the status bar area around the cutout;
            // anchor just beneath the status bar until IslandGlowHook syncs the exact pill bottom.
            sbHeight + (4f * dp).toInt()
        }
        val maxY = (ctx.resources.displayMetrics.heightPixels * 0.45f).toInt()
        return (base + (offsetYDp * dp).toInt()).coerceIn((24f * dp).toInt(), maxY.coerceAtLeast((24f * dp).toInt()))
    }

    private fun computePillHeightPx(ctx: Context): Int {
        val dp = ctx.resources.displayMetrics.density
        return if (dualLine) {
            ((fontSp * 2.55f + 16f) * dp).toInt()
        } else {
            ((fontSp * 1.55f + 14f) * dp).toInt()
        }
    }

    private fun scheduleNextFrame() {
        if (frameScheduled) return
        frameScheduled = true
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopAnimation() {
        frameScheduled = false
        runCatching { Choreographer.getInstance().removeFrameCallback(frameCallback) }
    }

    private inner class KaraokeLyricPillView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val baseTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val activeTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val nextTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val pillRect = RectF()

        init {
            refreshStyle()
        }

        fun refreshStyle() {
            val sp = resources.displayMetrics.scaledDensity
            val dp = resources.displayMetrics.density
            baseTextPaint.apply {
                textSize = fontSp * sp
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                color = 0xAAFFFFFF.toInt()
            }
            activeTextPaint.apply {
                textSize = fontSp * sp
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                color = Color.WHITE
            }
            nextTextPaint.apply {
                textSize = (fontSp - 2).coerceAtLeast(9) * sp
                typeface = Typeface.DEFAULT
                color = 0x77FFFFFF
            }
            borderPaint.strokeWidth = 1f * dp
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val lyrics = currentLyrics
            if (lyrics.isEmpty()) return
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val posMs = currentPlaybackPosMs()
            val idx = findCurrentLineIndex(lyrics, posMs)
            val dp = resources.displayMetrics.density

            // Determine interlude (before first line or empty lyric cue)
            val isInterlude = idx < 0 || (lyrics[idx].text.isEmpty())
            val activeText: String
            val nextText: String
            val progress: Float

            if (isInterlude) {
                activeText = ""
                nextText = lyrics.getOrNull(idx + 1)?.text.orEmpty()
                progress = 0f
            } else {
                val cur = lyrics[idx]
                val next = lyrics.getOrNull(idx + 1)
                activeText = cur.text
                nextText = next?.text.orEmpty()
                val endMs = next?.timeMs ?: (cur.timeMs + 4500L)
                val span = max(600L, endMs - cur.timeMs)
                progress = ((posMs - cur.timeMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
            }
            val activeLine = if (!isInterlude) lyrics[idx] else null

            val padH = 14f * dp
            val maxTextW = (w - padH * 2 - 4f * dp).coerceAtLeast(60f * dp)

            val fullMainW = if (activeText.isNotEmpty()) baseTextPaint.measureText(activeText) else (38f * dp)
            val ellipsizedNext = if (dualLine && nextText.isNotEmpty()) {
                TextUtils.ellipsize(nextText, nextTextPaint, maxTextW, TextUtils.TruncateAt.END).toString()
            } else {
                ""
            }

            val visibleMainW = min(fullMainW, maxTextW)
            val nextW = if (ellipsizedNext.isNotEmpty()) nextTextPaint.measureText(ellipsizedNext) else 0f
            val contentW = max(visibleMainW, nextW)
            val pillW = (contentW + padH * 2).coerceIn(58f * dp, w - 4f * dp)
            val left = (w - pillW) * 0.5f
            pillRect.set(left, 1f * dp, left + pillW, h - 1f * dp)

            val accent = if (IslandLiveBridge.hasCustomAccent) IslandLiveBridge.primaryColor else currentAccentColor
            val bgAlpha = ((opacityPct / 100f) * 255f).toInt().coerceIn(30, 245)
            bgPaint.color = (bgAlpha shl 24) or 0x0F121A
            borderPaint.color = (accent and 0x00FFFFFF) or 0x55000000
            val cornerR = pillRect.height() * 0.5f

            canvas.drawRoundRect(pillRect, cornerR, cornerR, bgPaint)
            canvas.drawRoundRect(pillRect, cornerR, cornerR, borderPaint)

            if (isInterlude) {
                // 3-dot animated interlude indicator
                val t = (SystemClock.uptimeMillis() % 1200L) / 1200f
                val cy = pillRect.centerY()
                val spacing = 9f * dp
                val baseCx = pillRect.centerX() - spacing
                for (i in 0..2) {
                    val wave = ((sin((t * 2f * Math.PI - i * 0.9).toDouble()).toFloat() + 1f) * 0.5f)
                    dotPaint.color = accent
                    dotPaint.alpha = (95 + wave * 160).toInt().coerceIn(60, 255)
                    canvas.drawCircle(baseCx + i * spacing, cy, (2.2f + wave * 1.1f) * dp, dotPaint)
                }
                return
            }

            val mainFm = baseTextPaint.fontMetrics
            val mainBaseline = if (dualLine && ellipsizedNext.isNotEmpty()) {
                pillRect.top + pillRect.height() * 0.40f - (mainFm.ascent + mainFm.descent) * 0.5f
            } else {
                pillRect.centerY() - (mainFm.ascent + mainFm.descent) * 0.5f
            }

            val clipLeft = pillRect.left + padH
            val clipRight = pillRect.right - padH
            val viewportW = (clipRight - clipLeft).coerceAtLeast(1f)
            var headOffset = fullMainW * progress
            val words = activeLine?.words.orEmpty()
            val hasWordTiming = !isInterlude && words.isNotEmpty()
            if (hasWordTiming) {
                var activeWord = -1
                for (i in words.indices) {
                    if (words[i].timeMs <= posMs) activeWord = i else break
                }
                if (activeWord >= 0) {
                    val prefix = buildString {
                        for (i in 0 until activeWord) append(words[i].text)
                    }
                    val prefixW = baseTextPaint.measureText(prefix)
                    val wordW = baseTextPaint.measureText(words[activeWord].text)
                    val wordStart = words[activeWord].timeMs
                    val lineEnd = if (idx + 1 < lyrics.size) lyrics[idx + 1].timeMs else ((activeLine?.timeMs ?: 0L) + 4500L)
                    val wordEnd = words.getOrNull(activeWord + 1)?.timeMs ?: lineEnd
                    val wordSpan = max(120L, wordEnd - wordStart)
                    val wordFrac = ((posMs - wordStart).toFloat() / wordSpan.toFloat()).coerceIn(0f, 1f)
                    headOffset = prefixW + wordW * wordFrac
                } else {
                    headOffset = 0f
                }
            }

            // If line fits inside the pill, center it; if longer than viewport, smoothly pan
            // horizontally synced to karaoke progress so the actively sung words stay visible
            // with zero "..." truncation!
            val textX = if (fullMainW <= viewportW) {
                pillRect.centerX() - fullMainW * 0.5f
            } else {
                val overflow = fullMainW - viewportW
                val scrollX = (headOffset - viewportW * 0.42f).coerceIn(0f, overflow)
                clipLeft - scrollX
            }

            // Base unhighlighted text (clipped neatly inside pill padding)
            canvas.save()
            canvas.clipRect(clipLeft, pillRect.top, clipRight, pillRect.bottom)
            canvas.drawText(activeText, textX, mainBaseline, baseTextPaint)

            // Karaoke highlighted fill: exact per-word timing for .mlrc sources,
            // smooth line-duration sweep for standard line-timed LRC / LRCLIB.
            activeTextPaint.color = blendWithWhite(accent, 0.35f)
            val fillRight = min(clipRight, textX + headOffset)
            if (fillRight > clipLeft) {
                canvas.save()
                canvas.clipRect(clipLeft, pillRect.top, fillRight, pillRect.bottom)
                canvas.drawText(activeText, textX, mainBaseline, activeTextPaint)
                canvas.restore()
            }
            canvas.restore()

            // Optional 2nd line preview
            if (dualLine && ellipsizedNext.isNotEmpty()) {
                val nFm = nextTextPaint.fontMetrics
                val nextBaseline = pillRect.top + pillRect.height() * 0.74f - (nFm.ascent + nFm.descent) * 0.5f
                val nextX = pillRect.centerX() - nextW * 0.5f
                canvas.drawText(ellipsizedNext, nextX, nextBaseline, nextTextPaint)
            }
        }
    }

    private fun findCurrentLineIndex(lyrics: List<TimedLyricLine>, posMs: Long): Int {
        var lo = 0
        var hi = lyrics.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lyrics[mid].timeMs <= posMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    private fun fetchSyncedLyricsFromLrclib(title: String, artist: String, durationSec: Int): List<TimedLyricLine> {
        val cleanTitle = cleanTrackName(title)
        val cleanArtist = artist.substringBefore(",").substringBefore("feat.").trim()
        // 1. Exact /api/get
        val getUrl = buildString {
            append("https://lrclib.net/api/get?track_name=")
            append(URLEncoder.encode(cleanTitle, "UTF-8"))
            if (cleanArtist.isNotEmpty()) {
                append("&artist_name=")
                append(URLEncoder.encode(cleanArtist, "UTF-8"))
            }
            if (durationSec > 10) {
                append("&duration=")
                append(durationSec)
            }
        }
        httpGetText(getUrl)?.let { body ->
            runCatching {
                val obj = JSONObject(body)
                val synced = obj.optString("syncedLyrics", "")
                if (synced.isNotBlank()) {
                    val parsed = LocalMlrc.parse(synced)
                    if (parsed.isNotEmpty()) return parsed
                }
            }
        }

        // 2. Fuzzy /api/search fallback
        val q = if (cleanArtist.isNotEmpty()) "$cleanTitle $cleanArtist" else cleanTitle
        val searchUrl = "https://lrclib.net/api/search?q=${URLEncoder.encode(q, "UTF-8")}"
        httpGetText(searchUrl)?.let { body ->
            runCatching {
                val arr = JSONArray(body)
                var bestLrc: String? = null
                var bestDiff = Int.MAX_VALUE
                for (i in 0 until min(arr.length(), 8)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val synced = obj.optString("syncedLyrics", "")
                    if (synced.isBlank()) continue
                    val d = obj.optInt("duration", 0)
                    val diff = if (durationSec > 10 && d > 0) abs(d - durationSec) else 0
                    if (diff < bestDiff) {
                        bestDiff = diff
                        bestLrc = synced
                    }
                }
                if (!bestLrc.isNullOrBlank()) {
                    return LocalMlrc.parse(bestLrc)
                }
            }
        }
        return emptyList()
    }

    private fun httpGetText(urlStr: String): String? = runCatching {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            useCaches = false
            setRequestProperty("User-Agent", "OriginHooks/3.5 (Android)")
            setRequestProperty("Accept", "application/json")
            // LRCLIB/Cloudflare may leave keep-alive chunked responses without the
            // terminating chunk; force connection close so readText() returns promptly.
            setRequestProperty("Connection", "close")
        }
        try {
            if (conn.responseCode != 200) return@runCatching null
            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }.getOrNull()

    private fun cleanTrackName(raw: String): String =
        raw.replace(TRACK_NOISE_REGEX, "").trim().ifEmpty { raw }

    private fun extractDominantAccent(bmp: Bitmap?): Int? {
        if (bmp == null || bmp.isRecycled || bmp.width < 4 || bmp.height < 4) return null
        return runCatching {
            val w = bmp.width
            val h = bmp.height
            var rSum = 0L
            var gSum = 0L
            var bSum = 0L
            var count = 0
            for (yi in 1..4) {
                for (xi in 1..4) {
                    val c = bmp.getPixel((w * xi) / 5, (h * yi) / 5)
                    rSum += Color.red(c)
                    gSum += Color.green(c)
                    bSum += Color.blue(c)
                    count++
                }
            }
            if (count == 0) return@runCatching null
            val avg = Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt())
            IslandLiveBridge.brightenIfDark(avg)
        }.getOrNull()
    }

    private fun blendWithWhite(color: Int, whiteRatio: Float): Int {
        val inv = 1f - whiteRatio
        val r = (Color.red(color) * inv + 255f * whiteRatio).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * inv + 255f * whiteRatio).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * inv + 255f * whiteRatio).toInt().coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    companion object {
        private const val TAG = "OriginHooks/LyricStrip"
        private val TRACK_NOISE_REGEX = Regex(
            "\\s*[\\[(](?:official\\s+video|official\\s+audio|lyrics?|mv|hd|4k|remastered|feat\\..*?)[\\])]",
            RegexOption.IGNORE_CASE,
        )
        private val OVERLAY_TYPES = intArrayOf(
            2024, // TYPE_NAVIGATION_BAR_PANEL
            2017, // TYPE_STATUS_BAR_SUB_PANEL
            2015, // TYPE_SECURE_SYSTEM_OVERLAY
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        )
    }
}
