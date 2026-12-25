package com.originhooks.app.xposed.handlers

import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Outline
import android.graphics.drawable.BitmapDrawable
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.ImageView
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap

/**
 * Based on Z10-Vip MusicPlayPanelHook (GPL-3.0, Copyright (C) 2026 minhkhoi1516).
 * Modified for OriginHooks: FeatureRegistry toggle, libxposed API 102 hooks, shared media helpers.
 *
 * Feeds the expanded Music Play Panel (`MusicPlayPanel` in `com.vivo.musicwidgetmix`) with
 * active third-party player info: title, artist, rounded album art, transport controls and
 * live seekbar progress. Event-driven via MediaSessionManager + MediaController.Callback.
 */
class MusicPlayPanelHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey =
        HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_MUSIC_PLAY_PANEL)

    @Volatile
    private var enabled: Boolean = false

    private val hookedClasses: MutableSet<Class<*>> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val panelKeys: MutableMap<Any, String> =
        Collections.synchronizedMap(WeakHashMap())
    private val panels: MutableSet<Any> =
        Collections.newSetFromMap(WeakHashMap())
    private val applying = ThreadLocal<Boolean>()
    private val handler = Handler(Looper.getMainLooper())

    @Volatile private var listenerRegistered = false
    @Volatile private var appCtxRef = WeakReference<Context?>(null)
    @Volatile private var sessionManager: MediaSessionManager? = null
    @Volatile private var activeController: MediaController? = null

    @Volatile private var title = ""
    @Volatile private var artist = ""
    @Volatile private var pkg = ""
    @Volatile private var trackKey = ""
    @Volatile private var playing = false
    @Volatile private var durationMs = 0L
    @Volatile private var positionMs = 0L
    @Volatile private var positionAt = 0L
    @Volatile private var speed = 1.0f
    @Volatile private var seekScheduled = false

    private val seekTick = Runnable { tickVisibleSeekBars() }
    private val mcCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            onSessionUpdated()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            onSessionUpdated()
        }

        override fun onSessionDestroyed() {
            rebindSession(null)
        }
    }
    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            rebindSession(controllers)
        }

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        val panelCls = findClass(classLoader, CLASS_PLAY_PANEL)
        if (panelCls == null) {
            module.log(Log.WARN, TAG, "MusicPlayPanel not found")
            return
        }
        if (!hookedClasses.add(panelCls)) return
        hookAllConstructors(panelCls) { panel -> if (enabled) registerPanel(panel) }
        hookAll(panelCls, "initState") { chain ->
            if (enabled) {
                registerPanel(chain.thisObject)
                applyToPanel(chain.thisObject, true)
            }
        }
        hookAll(panelCls, "panelVisibilityChanged") { chain ->
            if (!enabled) return@hookAll
            if (chain.getArg(0) as? Boolean == true) {
                registerPanel(chain.thisObject)
                rebindSession(null)
                applyToPanel(chain.thisObject, true)
            }
        }
        hookAll(panelCls, "onMusicCardStateChanged") { chain ->
            if (!enabled) return@hookAll
            if (chain.getArg(0) as? Boolean == true) {
                registerPanel(chain.thisObject)
                rebindSession(null)
                applyToPanel(chain.thisObject, true)
            }
        }
        hookAll(panelCls, "releaseView") { chain ->
            unregisterPanel(chain.thisObject)
        }
        interceptAll(panelCls, "onMusicInfoChanged") { chain ->
            if (!enabled) return@interceptAll chain.proceed()
            val args = chain.args.toTypedArray()
            if (activeController != null && title.isNotEmpty() && args.size >= 3) {
                val incoming = args[1] as? String ?: ""
                if (incoming.isEmpty() || incoming == title) {
                    args[0] = trackKey
                    args[1] = title
                    args[2] = artist
                }
            }
            val res = chain.proceed(args)
            if (enabled) runCatching { applyCoverAndSeek(chain.thisObject) }
            res
        }
        hookAll(panelCls, "refreshMusicInfo") { chain ->
            if (enabled && applying.get() != true &&
                activeController != null && title.isNotEmpty()
            ) {
                applyToPanel(chain.thisObject, false)
            }
        }
        hookAll(panelCls, "updateDefaltImage") { chain ->
            if (enabled) applyCoverToPanel(chain.thisObject)
        }
        hookAll(panelCls, "updateImage") { chain ->
            if (!enabled) return@hookAll
            val path = chain.getArg(0) as? String ?: ""
            if (path.isEmpty()) applyCoverToPanel(chain.thisObject)
        }
        interceptAll(panelCls, "onPlayStateChanged") { chain ->
            if (!enabled || activeController == null) return@interceptAll chain.proceed()
            val args = chain.args.toTypedArray()
            if (args.isNotEmpty()) {
                args[0] = if (playing) 3 else 0
                return@interceptAll chain.proceed(args)
            }
            chain.proceed()
        }
        hookBeforeSkip(panelCls, "onPlayPauseClicked") { panel -> dispatchTransport(panel, 0) }
        hookBeforeSkip(panelCls, "onPlayNextClicked") { panel -> dispatchTransport(panel, 1) }
        hookBeforeSkip(panelCls, "onPlayPrevClicked") { panel -> dispatchTransport(panel, -1) }

        val sbCls = findClass(classLoader, CLASS_SEEKBAR)
        if (sbCls != null) {
            hookAll(sbCls, "musicInfoChanged") { chain ->
                if (enabled) applySeekBar(chain.thisObject)
            }
        }
        module.log(
            Log.INFO,
            TAG,
            "Installed MusicPlayPanelHook (enabled=$enabled, panel=true, seekbar=${sbCls != null})",
        )
    }

    fun cleanupForHotReload() {
        enabled = false
        handler.removeCallbacksAndMessages(null)
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        val previous = enabled
        reloadConfig()
        if (previous != enabled) {
            module.log(Log.INFO, TAG, "MusicPlayPanel enabled=$enabled")
            if (!enabled) {
                synchronized(panels) { panels.clear() }
                panelKeys.clear()
            }
        }
    }

    private fun reloadConfig() {
        enabled = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
    }

    private fun findClass(classLoader: ClassLoader, name: String): Class<*>? =
        runCatching { Class.forName(name, false, classLoader) }.getOrNull()

    private fun hookAll(cls: Class<*>, name: String, after: (XposedInterface.Chain) -> Unit) {
        cls.declaredMethods.filter { it.name == name }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        runCatching { after(chain) }
                        res
                    }
            }
        }
    }

    private fun hookAllConstructors(cls: Class<*>, after: (Any) -> Unit) {
        cls.declaredConstructors.forEach { ctor ->
            runCatching {
                ctor.isAccessible = true
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        runCatching { after(chain.thisObject) }
                        res
                    }
            }
        }
    }

    private fun interceptAll(
        cls: Class<*>,
        name: String,
        interceptor: (XposedInterface.Chain) -> Any?,
    ) {
        cls.declaredMethods.filter { it.name == name }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain -> interceptor(chain) }
            }
        }
    }

    private fun hookBeforeSkip(cls: Class<*>, name: String, shouldSkip: (Any) -> Boolean) {
        interceptAll(cls, name) { chain ->
            if (!enabled) return@interceptAll chain.proceed()
            val skip = runCatching { shouldSkip(chain.thisObject) }.getOrDefault(false)
            if (skip) null else chain.proceed()
        }
    }

    // ── Registration & MediaSession tracking ──

    private fun registerPanel(panel: Any?) {
        if (panel !is View) return
        val ctx = panel.context ?: return
        val target = ctx.applicationContext ?: ctx
        appCtxRef = WeakReference<Context?>(target)
        ensureSessionListener(target)
        synchronized(panels) { panels.add(panel) }
    }

    private fun unregisterPanel(panel: Any?) {
        if (panel == null) return
        synchronized(panels) { panels.remove(panel) }
        panelKeys.remove(panel)
    }

    @Synchronized
    private fun ensureSessionListener(ctx: Context?) {
        if (listenerRegistered || ctx == null) return
        try {
            val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
            sessionManager = msm
            var ok = false
            try {
                msm.addOnActiveSessionsChangedListener(
                    sessionsListener,
                    ComponentName(ctx, NotificationListenerService::class.java),
                    handler,
                )
                ok = true
            } catch (_: Throwable) {
            }
            if (!ok) {
                try {
                    msm.addOnActiveSessionsChangedListener(sessionsListener, null, handler)
                    ok = true
                } catch (_: Throwable) {
                }
            }
            listenerRegistered = ok
            rebindSession(null)
        } catch (_: Throwable) {
        }
    }

    private fun rebindSession(supplied: List<MediaController>?) {
        if (!enabled) return
        var sessions = supplied
        if (sessions == null) {
            val ctx = appCtxRef.get()
            if (ctx != null) sessions = querySessions(ctx)
        }
        val picked = pickThirdParty(sessions)
        val prev = activeController
        if (prev !== picked) {
            if (prev != null) runCatching { prev.unregisterCallback(mcCallback) }
            activeController = picked
            if (picked != null) runCatching { picked.registerCallback(mcCallback, handler) }
        }
        onSessionUpdated()
    }

    private fun onSessionUpdated() {
        if (!enabled) return
        val mc = activeController
        if (mc == null) {
            title = ""
            artist = ""
            pkg = ""
            trackKey = ""
            playing = false
            durationMs = 0L
            positionMs = 0L
            return
        }
        snapshot(mc)
        val snap = synchronized(panels) { panels.toList() }
        for (p in snap) {
            if (p is View && p.isShown) applyToPanel(p, false)
        }
    }

    // ── Binding UI onto MusicPlayPanel ──

    private fun applyToPanel(panel: Any?, force: Boolean) {
        if (!enabled || panel !is View) return
        if (activeController == null) {
            val ctx = panel.context
            if (ctx != null) {
                appCtxRef = WeakReference<Context?>(ctx.applicationContext ?: ctx)
                rebindSession(null)
            }
        }
        val mc = activeController
        if (mc == null || pkg.isEmpty()) return
        if (applying.get() == true) return
        applying.set(true)
        try {
            val key = "$trackKey|$playing"
            val prev = panelKeys[panel]
            if (force || key != prev) {
                panelKeys[panel] = key
                runCatching {
                    setField(panel, "mTrackName", title)
                    setField(panel, "mArtistName", artist)
                    setField(panel, "playPackageName", pkg)
                    setField(panel, "isPlaying", playing)
                    setField(panel, "currentPlayState", if (playing) 3 else 0)
                    setField(panel, "isNotAuth", false)
                }
                runCatching {
                    val titleTv = field(panel, "mTrackNameTv")
                    if (titleTv != null && title.isNotEmpty()) {
                        invokeMethod(titleTv, "setText", title)
                    }
                }
                runCatching {
                    val artistTv = field(panel, "mArtistNameTv")
                    if (artistTv != null) {
                        invokeMethod(artistTv, "setText", artist)
                        (artistTv as? View)?.visibility =
                            if (artist.isEmpty()) View.INVISIBLE else View.VISIBLE
                    }
                }
                runCatching {
                    val ctrl = field(panel, "musicControlPanelView")
                    if (ctrl != null) {
                        invokeMethod(ctrl, "setPackageName", pkg)
                        invokeMethod(ctrl, "setMusicAppInfo", pkg)
                        invokeMethod(ctrl, "setIsPlaying", playing)
                    }
                }
            }
            applyCoverAndSeek(panel)
            if (playing && panel.isShown && !seekScheduled) {
                seekScheduled = true
                handler.postDelayed(seekTick, 1000L)
            }
        } finally {
            applying.remove()
        }
    }

    private fun applyCoverAndSeek(panel: Any?) {
        if (panel == null) return
        applyCoverToPanel(panel)
        runCatching {
            val sb = field(panel, "mSeekbarLayout")
            if (sb != null) applySeekBar(sb)
        }
    }

    private fun applyCoverToPanel(panel: Any?) {
        if (!enabled || panel !is View) return
        val curPkg = pkg
        if (curPkg.isEmpty() || IslandMediaArt.isRomPackage(curPkg)) return
        val ctx = panel.context
        val art = IslandMediaArt.getMediaArt(ctx, curPkg) ?: return
        if (art.isRecycled) return
        try {
            val cover = field(panel, "mIvSongCover") as? ImageView ?: return
            val cur = cover.drawable
            if (cur is BitmapDrawable && cur.bitmap === art) return
            cover.scaleType = ImageView.ScaleType.CENTER_CROP
            cover.setImageBitmap(art)
            val radiusPx = (ctx?.resources?.displayMetrics?.density ?: 3.0f) * 18.0f
            cover.clipToOutline = true
            cover.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun tickVisibleSeekBars() {
        seekScheduled = false
        if (!enabled || !playing || durationMs <= 0L) return
        val snap = synchronized(panels) { panels.toList() }
        var anyVisible = false
        for (panel in snap) {
            if (panel is View && panel.isAttachedToWindow && panel.isShown) {
                anyVisible = true
                runCatching {
                    val sb = field(panel, "mSeekbarLayout")
                    if (sb != null) applySeekBar(sb)
                }
            }
        }
        if (anyVisible && !seekScheduled) {
            seekScheduled = true
            handler.postDelayed(seekTick, 1000L)
        }
    }

    private fun applySeekBar(seekLayout: Any?) {
        if (!enabled || seekLayout == null || durationMs <= 0L) return
        try {
            val pos = estimatePosMs()
            setField(seekLayout, "mDuration", durationMs)
            setField(seekLayout, "isSupportTimeInfo", true)
            setField(seekLayout, "isSupportSeek", true)
            setField(seekLayout, "currentPkgName", pkg)
            val progress = ((pos * 10000L) / durationMs).coerceIn(0L, 10000L).toInt()
            val sb = field(seekLayout, "mSeekbar")
            if (sb != null) invokeMethod(sb, "setProgress", progress)
            val curTv = field(seekLayout, "mCurTv")
            if (curTv is TextView) curTv.text = formatTime(pos)
            val durTv = field(seekLayout, "mDurationTv")
            if (durTv is TextView) durTv.text = formatTime(durationMs)
        } catch (_: Throwable) {
        }
    }

    private fun dispatchTransport(panel: Any?, action: Int): Boolean {
        if (activeController == null && panel is View) {
            val ctx = panel.context
            if (ctx != null) {
                appCtxRef = WeakReference<Context?>(ctx.applicationContext ?: ctx)
                rebindSession(null)
            }
        }
        val mc = activeController ?: return false
        return try {
            val tc = mc.transportControls ?: return false
            when {
                action > 0 -> tc.skipToNext()
                action < 0 -> tc.skipToPrevious()
                IslandMediaArt.isPlaying(mc) -> tc.pause()
                else -> tc.play()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun snapshot(mc: MediaController) {
        try {
            val md = mc.metadata
            var t = pick(md, MediaMetadata.METADATA_KEY_TITLE, MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            var a = pick(
                md,
                MediaMetadata.METADATA_KEY_ARTIST,
                MediaMetadata.METADATA_KEY_ALBUM_ARTIST,
                MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE,
            )
            if (t.isNullOrEmpty() && md != null) {
                val d: MediaDescription? = md.description
                if (d != null) {
                    if (t.isNullOrEmpty()) t = d.title?.toString() ?: ""
                    if (a.isNullOrEmpty()) a = d.subtitle?.toString() ?: ""
                }
            }
            title = t ?: ""
            artist = a ?: ""
            pkg = mc.packageName ?: ""
            var dur = 0L
            if (md != null) {
                dur = runCatching { md.getLong(MediaMetadata.METADATA_KEY_DURATION) }.getOrDefault(0L)
            }
            durationMs = dur.coerceAtLeast(0L)
            val ps = mc.playbackState
            if (ps != null) {
                val st = ps.state
                playing = st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING
                positionMs = ps.position.coerceAtLeast(0L)
                positionAt = ps.lastPositionUpdateTime
                speed = if (ps.playbackSpeed > 0f) ps.playbackSpeed else 1.0f
            } else {
                playing = false
                positionMs = 0L
                positionAt = 0L
            }
            trackKey = "$pkg|$title|$artist|$durationMs"
        } catch (_: Throwable) {
        }
    }

    private fun estimatePosMs(): Long {
        var pos = positionMs
        if (playing && positionAt > 0L) {
            val elapsed = SystemClock.elapsedRealtime() - positionAt
            if (elapsed > 0L) pos += (elapsed * speed.coerceAtLeast(0.5f)).toLong()
        }
        if (durationMs > 0L) pos = pos.coerceIn(0L, durationMs)
        return pos
    }

    private fun formatTime(ms: Long): String {
        val sec = ms.coerceAtLeast(0L) / 1000L
        return String.format(Locale.US, "%02d:%02d", sec / 60L, sec % 60L)
    }

    private fun querySessions(ctx: Context?): List<MediaController>? {
        var msm = sessionManager
        if (msm == null && ctx != null) {
            msm = runCatching {
                ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            }.getOrNull()
            sessionManager = msm
        }
        msm ?: return null
        var list: List<MediaController>? = null
        if (ctx != null) {
            runCatching {
                list = msm.getActiveSessions(ComponentName(ctx, NotificationListenerService::class.java))
            }
        }
        if (list.isNullOrEmpty()) {
            runCatching { list = msm.getActiveSessions(null) }
        }
        return list
    }

    fun forceRebindFromPin() {
        if (!enabled) return
        handler.post {
            rebindSession(null)
            val snap = synchronized(panels) { panels.toList() }
            for (p in snap) {
                if (p is View && p.isShown) applyToPanel(p, true)
            }
        }
    }

    private fun pickThirdParty(sessions: List<MediaController>?): MediaController? {
        if (sessions.isNullOrEmpty()) return null
        val pinned = MusicIslandHook.pinnedMediaPkg?.takeIf { it.isNotEmpty() }
        if (pinned != null) {
            val pinnedMc = sessions.firstOrNull { mc ->
                mc != null && mc.packageName.substringBefore(':').equals(pinned, ignoreCase = true)
            }
            if (pinnedMc != null) {
                return if (IslandMediaArt.isRomPackage(pinnedMc.packageName)) null else pinnedMc
            }
        }
        for (mc in sessions) {
            if (mc != null && IslandMediaArt.isRomPackage(mc.packageName) && IslandMediaArt.isPlaying(mc)) {
                return null
            }
        }
        var fallback: MediaController? = null
        for (mc in sessions) {
            if (mc == null || IslandMediaArt.isRomPackage(mc.packageName)) continue
            if (IslandMediaArt.isPlaying(mc)) return mc
            if (fallback == null && mc.metadata != null) fallback = mc
        }
        return fallback
    }

    private fun pick(md: MediaMetadata?, vararg keys: String): String? {
        if (md == null) return null
        for (key in keys) {
            val cs = runCatching { md.getText(key) }.getOrNull()
            if (!cs.isNullOrEmpty()) return cs.toString()
        }
        return null
    }

    // ── Reflection helpers ──

    private fun field(obj: Any?, name: String): Any? {
        var c = obj?.javaClass ?: return null
        while (c != null && c != Any::class.java) {
            try {
                val f = c.getDeclaredField(name)
                f.isAccessible = true
                return f.get(obj)
            } catch (_: Throwable) {
            }
            c = c.superclass
        }
        return null
    }

    private fun setField(obj: Any?, name: String, value: Any?) {
        var c = obj?.javaClass ?: return
        while (c != null && c != Any::class.java) {
            try {
                val f = c.getDeclaredField(name)
                f.isAccessible = true
                when {
                    value is Boolean && f.type == Boolean::class.javaPrimitiveType -> f.setBoolean(obj, value)
                    value is Int && f.type == Int::class.javaPrimitiveType -> f.setInt(obj, value)
                    value is Long && f.type == Long::class.javaPrimitiveType -> f.setLong(obj, value)
                    else -> f.set(obj, value)
                }
                return
            } catch (_: Throwable) {
            }
            c = c.superclass
        }
    }

    private fun invokeMethod(target: Any, name: String, vararg args: Any?): Any? {
        var c: Class<*>? = target.javaClass
        while (c != null && c != Any::class.java) {
            for (m in c.declaredMethods) {
                if (m.name != name || m.parameterCount != args.size) continue
                val ok = m.parameterTypes.withIndex().all { (i, t) -> matchesArg(t, args[i]) }
                if (!ok) continue
                return runCatching {
                    m.isAccessible = true
                    m.invoke(target, *args)
                }.getOrNull()
            }
            c = c.superclass
        }
        return null
    }

    private fun matchesArg(type: Class<*>, arg: Any?): Boolean {
        if (arg == null) return !type.isPrimitive
        if (type.isInstance(arg)) return true
        return when (type) {
            Boolean::class.javaPrimitiveType -> arg is Boolean
            Int::class.javaPrimitiveType -> arg is Int
            Long::class.javaPrimitiveType -> arg is Long
            Float::class.javaPrimitiveType -> arg is Float
            Double::class.javaPrimitiveType -> arg is Double
            else -> false
        }
    }

    companion object {
        private const val TAG = "OriginHooks.MusicPlayPanel"
        private const val CLASS_PLAY_PANEL =
            "com.vivo.musicwidgetmix.view.steep.cardview.MusicPlayPanel"
        private const val CLASS_SEEKBAR =
            "com.vivo.musicwidgetmix.view.SeekBarLayout"
    }
}
