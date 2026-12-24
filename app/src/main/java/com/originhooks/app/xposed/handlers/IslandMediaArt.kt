package com.originhooks.app.xposed.handlers

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.service.notification.NotificationListenerService
import java.util.Locale

/**
 * Shared helpers for third-party MediaSession lookup, artwork extraction and package filtering.
 * Used by MusicCoverFlipHook and MusicPlayPanelHook.
 */
internal object IslandMediaArt {
    fun isRomPackage(pkg: String?): Boolean {
        if (pkg.isNullOrEmpty()) return true
        val p = pkg.lowercase(Locale.ROOT)
        return p.startsWith("com.android.bbkmusic") ||
            p.startsWith("com.vivo.") ||
            p.startsWith("com.android.systemui")
    }

    fun isPlaying(mc: MediaController?): Boolean {
        if (mc == null) return false
        return try {
            when (mc.playbackState?.state) {
                PlaybackState.STATE_PLAYING,
                PlaybackState.STATE_BUFFERING,
                PlaybackState.STATE_FAST_FORWARDING,
                PlaybackState.STATE_REWINDING,
                -> true
                else -> false
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun currentApplication(): Context? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        (at.getMethod("currentApplication").invoke(null) as? Context)?.applicationContext
    }.getOrNull()

    fun findMediaControllerForPackage(ctx: Context?, pkg: String?): MediaController? {
        if (pkg.isNullOrEmpty()) return null
        val appCtx = ctx?.applicationContext ?: ctx ?: currentApplication() ?: return null
        val msm = appCtx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
            ?: return null
        var sessions = runCatching { msm.getActiveSessions(null) }.getOrNull()
        if (sessions.isNullOrEmpty()) {
            sessions = runCatching {
                msm.getActiveSessions(ComponentName(appCtx, NotificationListenerService::class.java))
            }.getOrNull()
        }
        if (sessions.isNullOrEmpty()) return null
        val basePkg = pkg.substringBefore(':').lowercase(Locale.ROOT)
        for (mc in sessions) {
            val mcPkg = mc?.packageName?.lowercase(Locale.ROOT) ?: continue
            if (mcPkg == basePkg || mcPkg.startsWith("$basePkg:")) return mc
        }
        return null
    }

    fun getMediaArt(ctx: Context?, pkg: String?): Bitmap? {
        return try {
            if (pkg.isNullOrEmpty()) return null
            val mc = findMediaControllerForPackage(ctx, pkg) ?: return null
            val md = mc.metadata ?: return null
            extractArt(md, ctx)
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractArt(md: MediaMetadata, context: Context?): Bitmap? {
        val keys = arrayOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART,
            MediaMetadata.METADATA_KEY_ART,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON,
        )
        for (k in keys) {
            val b = runCatching { md.getBitmap(k) }.getOrNull()
            if (b != null && !b.isRecycled && b.width > 8) return b
        }
        val ctx = context?.applicationContext ?: context ?: currentApplication() ?: return null
        val uriKeys = arrayOf(
            MediaMetadata.METADATA_KEY_ALBUM_ART_URI,
            MediaMetadata.METADATA_KEY_ART_URI,
            MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI,
        )
        for (k in uriKeys) {
            val u = runCatching { md.getString(k) }.getOrNull()
            if (u.isNullOrEmpty()) continue
            val uri = Uri.parse(u)
            val sch = uri.scheme
            if (sch == null || (sch != "content" && sch != "file" && sch != "android.resource")) continue
            try {
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                    val b = BitmapFactory.decodeStream(input, null, opts)
                    if (b != null) return b
                }
            } catch (_: Throwable) {
            }
        }
        return null
    }

    fun bitmapFingerprint(b: Bitmap?): Long {
        if (b == null || b.isRecycled) return 0L
        val w = b.width
        val h = b.height
        if (w <= 0 || h <= 0) return 0L
        var hash = -0x61c8864680b583ebL xor ((w.toLong() shl 32) or (h.toLong() and 0xFFFFFFFFL))
        return try {
            val xs = intArrayOf((w - 1).coerceAtMost(w / 5), w / 2, ((w * 4) / 5).coerceAtLeast(0))
            val ys = intArrayOf((h - 1).coerceAtMost(h / 5), h / 2, ((h * 4) / 5).coerceAtLeast(0))
            for (y in ys) {
                for (x in xs) {
                    hash = (hash * 0x100000001B3L) xor (b.getPixel(x, y).toLong() and 0xFFFFFFFFL)
                }
            }
            if (hash == 0L) 1L else hash
        } catch (_: Throwable) {
            ((w.toLong() shl 32) or (h.toLong() and 0xFFFFFFFFL)) xor System.identityHashCode(b).toLong()
        }
    }
}
