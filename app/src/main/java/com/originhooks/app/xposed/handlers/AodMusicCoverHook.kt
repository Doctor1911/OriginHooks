package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.service.notification.NotificationListenerService
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.min

/**
 * Third-party Music Cover & Info on Always-On Display (`com.vivo.aod`) AND Lockscreen
 * (`KeyguardMusicWidgetManager` in `com.vivo.systemuiplugin` / `com.android.systemui`,
 * Dual OriginOS 5 + OriginOS 6).
 *
 * Adapted from NeOrigin's `AodMusicCoverHook` (https://github.com/NeFaniZzz/NeOrigin,
 * Copyright (c) 2026 NeFaniZzz — NeOrigin Non-Commercial License).
 */
class AodMusicCoverHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val aodEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC)
    private val islandEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_ALL_APPS)

    @Volatile private var aodEnabled: Boolean = false
    @Volatile private var islandEnabled: Boolean = false
    @Volatile private var musicEnabled: Boolean = true
    @Volatile private var lockscreenEnabled: Boolean = true

    @Volatile private var lastAlbumArt: Bitmap? = null
    @Volatile private var lastDominantColor: Int = 0
    @Volatile private var lastTitle: String? = null
    @Volatile private var lastArtist: String? = null
    @Volatile private var lastPlayingPackage: String? = null

    fun installAod(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        hookMediaSessionManager()
        runCatching { Class.forName("com.vivo.aod.manager.AodMediaManager", false, cl) }
            .getOrNull()
            ?.let { hookAodMediaManager(it) }
        runCatching { Class.forName("com.vivo.aod.widget.AodMusicView", false, cl) }
            .getOrNull()
            ?.let { hookAodMusicView(it) }
    }

    fun installKeyguardPlugin(cl: ClassLoader) {
        activeInstance = this
        reloadConfig()
        hookMediaSessionManager()
        val kgCls = runCatching {
            Class.forName(
                "com.vivo.systemuiplugin.keyguard.legacy.keyguard.presenter.remotewidget.KeyguardMusicWidgetManager",
                false,
                cl,
            )
        }.getOrNull() ?: return
        if (!hookedClasses.add(kgCls)) return
        kgCls.declaredMethods.filter { it.name == "isMusicActive" }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && inst.isLockscreenActive() && res == false && inst.isAnyMediaPlaying()) {
                            return@intercept true
                        }
                        res
                    }
            }
        }
        kgCls.declaredMethods.filter { it.name == "getPlayingPackage" }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val inst = activeInstance
                        if (inst != null && inst.isLockscreenActive() && res == null && inst.lastPlayingPackage != null) {
                            return@intercept inst.lastPlayingPackage
                        }
                        res
                    }
            }
        }
        module.log(Log.INFO, TAG, "Hooked KeyguardMusicWidgetManager for Lockscreen third-party music")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != aodEnabledKey &&
            key != islandEnabledKey &&
            key != HookPreferences.KEY_ISLAND_MUSIC_ENABLED &&
            key != HookPreferences.KEY_ISLAND_MUSIC_LOCKSCREEN
        ) {
            return
        }
        reloadConfig()
    }

    fun cleanupForHotReload() {
        aodEnabled = false
        islandEnabled = false
        lastAlbumArt = null
        if (activeInstance === this) {
            activeInstance = null
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        aodEnabled = runCatching { prefs.getBoolean(aodEnabledKey, false) }.getOrDefault(false)
        islandEnabled = runCatching { prefs.getBoolean(islandEnabledKey, false) }.getOrDefault(false)
        musicEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_MUSIC_ENABLED, true) }.getOrDefault(true)
        lockscreenEnabled = runCatching { prefs.getBoolean(HookPreferences.KEY_ISLAND_MUSIC_LOCKSCREEN, true) }.getOrDefault(true)
    }

    private fun isLockscreenActive(): Boolean = islandEnabled && musicEnabled && lockscreenEnabled

    private fun hookMediaSessionManager() {
        if (!hookedClasses.add(MediaSessionManager::class.java)) return
        runCatching {
            val mAdd = MediaSessionManager::class.java.getDeclaredMethod(
                "addOnActiveSessionsChangedListener",
                MediaSessionManager.OnActiveSessionsChangedListener::class.java,
                ComponentName::class.java,
            ).apply { isAccessible = true }
            module.hook(mAdd)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && (inst.aodEnabled || inst.isLockscreenActive())) {
                        val args = chain.args.toTypedArray()
                        if (args.size >= 2) args[1] = null
                        return@intercept chain.proceed(args)
                    }
                    chain.proceed()
                }
        }
        runCatching {
            val mGet = MediaSessionManager::class.java.getDeclaredMethod(
                "getActiveSessions",
                ComponentName::class.java,
            ).apply { isAccessible = true }
            module.hook(mGet)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val inst = activeInstance
                    if (inst != null && (inst.aodEnabled || inst.isLockscreenActive())) {
                        val args = chain.args.toTypedArray()
                        if (args.isNotEmpty()) args[0] = null
                        return@intercept chain.proceed(args)
                    }
                    chain.proceed()
                }
        }
    }

    private fun hookAodMediaManager(cls: Class<*>) {
        if (!hookedClasses.add(cls)) return
        for (mName in SUPPORT_METHOD_NAMES) {
            cls.declaredMethods.filter { it.name == mName }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (activeInstance?.aodEnabled == true) return@intercept true
                            chain.proceed()
                        }
                }
            }
        }
        for (mName in arrayOf("updateMediaMetadata", "setMediaMetadata", "onMetadataChanged")) {
            cls.declaredMethods.filter { it.name == mName && it.parameterCount >= 1 }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            activeInstance?.extractAndCacheMetadata(chain.getArg(0))
                            val res = chain.proceed()
                            activeInstance?.extractAndCacheMetadata(chain.getArg(0))
                            res
                        }
                }
            }
        }
        cls.declaredMethods.filter { it.name == "onActiveSessionsChanged" && it.parameterCount >= 1 }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        val list = chain.getArg(0) as? List<*>
                        if (inst != null && list != null) {
                            for (item in list) {
                                val mc = item as? MediaController ?: continue
                                val st = mc.playbackState?.state
                                if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                                    inst.lastPlayingPackage = mc.packageName
                                    mc.metadata?.let { inst.extractAndCacheMetadata(it) }
                                    break
                                }
                            }
                        }
                        chain.proceed()
                    }
            }
        }
        module.log(Log.INFO, TAG, "Hooked AodMediaManager")
    }

    private fun hookAodMusicView(cls: Class<*>) {
        if (!hookedClasses.add(cls)) return
        cls.declaredMethods.filter { it.name == "setMediaArtwork" && it.parameterCount >= 1 }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        val art = inst?.lastAlbumArt
                        if (inst != null && inst.aodEnabled && art != null && !art.isRecycled && chain.args.isNotEmpty()) {
                            val args = chain.args.toTypedArray()
                            args[0] = art
                            return@intercept chain.proceed(args)
                        }
                        chain.proceed()
                    }
            }
        }
        for (mName in VIEW_UPDATE_METHODS) {
            cls.declaredMethods.filter { it.name == mName }.forEach { m ->
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val inst = activeInstance
                            if (inst != null && inst.aodEnabled) {
                                (chain.thisObject as? View)?.let { inst.applyTrackInfoToView(it) }
                            }
                            res
                        }
                }
            }
        }
        cls.declaredMethods.filter { it.name == "setVisibility" && it.parameterCount == 1 }.forEach { m ->
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val inst = activeInstance
                        if (inst != null && inst.aodEnabled && (inst.lastTitle != null || inst.lastAlbumArt != null)) {
                            val args = chain.args.toTypedArray()
                            args[0] = View.VISIBLE
                            return@intercept chain.proceed(args)
                        }
                        chain.proceed()
                    }
            }
        }
        module.log(Log.INFO, TAG, "Hooked AodMusicView")
    }

    private fun extractAndCacheMetadata(metaObj: Any?) {
        val meta = metaObj as? MediaMetadata ?: return
        val title = meta.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        val artist = meta.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: meta.getString(MediaMetadata.METADATA_KEY_AUTHOR)
        if (!title.isNullOrEmpty()) lastTitle = title
        if (!artist.isNullOrEmpty()) lastArtist = artist
        val art = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: meta.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (art != null && !art.isRecycled) {
            val rounded = getRoundedBitmap(art, 24f)
            lastAlbumArt = rounded
            val dom = calculateDominantColor(rounded)
            if (dom != 0) {
                lastDominantColor = dom
                IslandLiveBridge.updateAccent(dom, dom)
            }
        }
    }

    private fun applyTrackInfoToView(view: View) {
        val title = lastTitle ?: return
        var setTitle = false
        runCatching {
            for (f in view.javaClass.declaredFields) {
                when {
                    TextView::class.java.isAssignableFrom(f.type) -> {
                        f.isAccessible = true
                        val tv = f.get(view) as? TextView ?: continue
                        val n = f.name.lowercase()
                        if (n.contains("title") || n.contains("name") || n.contains("song")) {
                            tv.text = title
                            tv.visibility = View.VISIBLE
                            setTitle = true
                        } else if ((n.contains("artist") || n.contains("singer") || n.contains("author")) && lastArtist != null) {
                            tv.text = lastArtist
                            tv.visibility = View.VISIBLE
                        }
                    }
                    ImageView::class.java.isAssignableFrom(f.type) && lastAlbumArt != null -> {
                        f.isAccessible = true
                        val iv = f.get(view) as? ImageView ?: continue
                        val n = f.name.lowercase()
                        if (n.contains("cover") || n.contains("art") || n.contains("album") || n.contains("icon")) {
                            iv.setImageBitmap(lastAlbumArt)
                            iv.visibility = View.VISIBLE
                        }
                    }
                }
            }
        }
        if (!setTitle && view is ViewGroup) {
            runCatching { findAndSetViews(view, intArrayOf(0)) }
        }
    }

    private fun findAndSetViews(vg: ViewGroup, idx: IntArray) {
        for (i in 0 until vg.childCount) {
            when (val child = vg.getChildAt(i)) {
                is TextView -> {
                    if (idx[0] == 0 && lastTitle != null) {
                        child.text = lastTitle
                        child.visibility = View.VISIBLE
                        idx[0]++
                    } else if (idx[0] == 1 && lastArtist != null) {
                        child.text = lastArtist
                        child.visibility = View.VISIBLE
                        idx[0]++
                    }
                }
                is ImageView -> {
                    lastAlbumArt?.let {
                        child.setImageBitmap(it)
                        child.visibility = View.VISIBLE
                    }
                }
                is ViewGroup -> findAndSetViews(child, idx)
            }
        }
    }

    private fun isAnyMediaPlaying(): Boolean {
        val ctx = currentApplicationContext()
            ?: return lastTitle != null
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return lastTitle != null
        val sessions = runCatching { msm.getActiveSessions(null) }.getOrNull()
            ?: runCatching { msm.getActiveSessions(ComponentName(ctx, NotificationListenerService::class.java)) }.getOrNull()
            ?: return lastTitle != null
        for (mc in sessions) {
            val st = mc?.playbackState?.state ?: continue
            if (st == PlaybackState.STATE_PLAYING || st == PlaybackState.STATE_BUFFERING) {
                lastPlayingPackage = mc.packageName
                mc.metadata?.let { extractAndCacheMetadata(it) }
                return true
            }
        }
        return lastTitle != null
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun currentApplicationContext(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        (at.getMethod("currentApplication").invoke(null) as? Application)?.applicationContext
    }.getOrNull()

    private fun getRoundedBitmap(src: Bitmap, radius: Float): Bitmap = runCatching {
        val w = min(src.width, 256).coerceAtLeast(1)
        val h = min(src.height, 256).coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(src, w, h, true)
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val rect = Rect(0, 0, w, h)
        canvas.drawRoundRect(RectF(rect), radius, radius, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(scaled, rect, rect, paint)
        if (scaled !== src) scaled.recycle()
        out
    }.getOrDefault(src)

    private fun calculateDominantColor(bmp: Bitmap): Int = runCatching {
        val w = bmp.width
        val h = bmp.height
        val stepX = (w / 16).coerceAtLeast(1)
        val stepY = (h / 16).coerceAtLeast(1)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) >= 128) {
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
                    if (!(r < 25 && g < 25 && b < 25) && !(r > 235 && g > 235 && b > 235)) {
                        rSum += r; gSum += g; bSum += b; count++
                    }
                }
                x += stepX
            }
            y += stepY
        }
        if (count > 0) Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt()) else 0
    }.getOrDefault(0)

    companion object {
        private const val TAG = "OriginHooks/AodMusic"
        private val SUPPORT_METHOD_NAMES = arrayOf(
            "isSupport", "isSupportMusic", "isVivoMusic", "isOfficialMusic",
            "checkPackage", "isMusicApp", "isAllowedPackage",
        )
        private val VIEW_UPDATE_METHODS = arrayOf(
            "updateMusicInfo", "updateMediaMetadata", "setMediaMetadata", "setMediaTitle",
            "setTitle", "setArtist", "setTrackTitle", "onAttachedToWindow", "updateView", "updateUi",
        )

        @Volatile private var activeInstance: AodMusicCoverHook? = null
        private val hookedClasses: MutableSet<Class<*>> =
            Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    }
}
