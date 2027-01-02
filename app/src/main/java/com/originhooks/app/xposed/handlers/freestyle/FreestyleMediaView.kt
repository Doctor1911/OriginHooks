package com.originhooks.app.xposed.handlers.freestyle

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Adaptive iOS-style media player overlay for resized Freestyle media tiles (4x1, 4x2, 4x4).
 */
@SuppressLint("ViewConstructor")
internal class FreestyleMediaView(
    context: Context,
    private val engine: FreestyleControlCenterHook,
) : View(context) {

    var sizeClass: FsSize = FsSize.S4x2
        set(value) {
            if (field != value) {
                field = value
                invalidate()
            }
        }

    var metrics: FreestyleControlCenterHook.Metrics? = null

    // Native media-output corner button (top-right), kept visible+scaled by
    // MediaDecor under this overlay. Taps landing on its (scaled) bounds are
    // forwarded to it instead of the generic tile tap.
    var cornerClickTarget: View? = null
    var cornerSizePx = 0f

    private val sessions: MediaSessionManager? = runCatching {
        context.getSystemService(MediaSessionManager::class.java)
    }.getOrNull()

    private var controller: MediaController? = null
    private var art: Bitmap? = null
    private var cachedArtBitmap: Bitmap? = null
    private var cachedArtShader: BitmapShader? = null
    private var artIcon: Drawable? = null

    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = if (Build.VERSION.SDK_INT >= 28) {
            Typeface.create(Typeface.DEFAULT, 650, false)
        } else {
            Typeface.DEFAULT_BOLD
        }
    }
    private val subtitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 160
    }
    private val smallPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 140
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glyphPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val artPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val artMatrix = Matrix()
    private val path = Path()
    private val rect = RectF()
    private val artRect = RectF()
    private val textRect = RectF()
    private val trackRect = RectF()
    private val volumeRect = RectF()
    private val cornerRect = RectF()

    private val prev = MediaBtn(KIND_PREV)
    private val play = MediaBtn(KIND_PLAY)
    private val next = MediaBtn(KIND_NEXT)
    private var buttons: List<MediaBtn> = listOf(play, next)

    private var downX = 0f
    private var downY = 0f
    private var downTimeMs = 0L
    private var pressedButton: MediaBtn? = null
    private var seeking = false
    private var seekFraction = 0f
    private var adjustingVolume = false
    private var volumeFraction = 0f
    private var tapCandidate = false
    private var cornerPressed = false
    private var cornerDownSent = false
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) = refreshArt()
        override fun onPlaybackStateChanged(state: PlaybackState?) = invalidate()
        override fun onSessionDestroyed() = pick()
    }

    private val sessionsListener = MediaSessionManager.OnActiveSessionsChangedListener { pick() }

    private class MediaBtn(val kind: Int) {
        var x = 0f
        var y = 0f
        var r = 0f
        var press = 0f
        var pressed = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching {
            sessions?.addOnActiveSessionsChangedListener(sessionsListener, null, engine.mainHandler)
        }
        pick()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        runCatching { sessions?.removeOnActiveSessionsChangedListener(sessionsListener) }
        runCatching { controller?.unregisterCallback(callback) }
        controller = null
        art = null
        artIcon = null
        cachedArtBitmap = null
        cachedArtShader = null
        artPaint.shader = null
    }

    private fun pick() {
        val list = runCatching { sessions?.getActiveSessions(null) }.getOrNull().orEmpty()
        val chosen = list.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: list.firstOrNull()
        if (chosen?.sessionToken != controller?.sessionToken) {
            runCatching { controller?.unregisterCallback(callback) }
            controller = chosen
            if (chosen != null) {
                runCatching { chosen.registerCallback(callback, engine.mainHandler) }
            }
            refreshArt()
        }
        invalidate()
    }

    private fun refreshArt() {
        val md = controller?.metadata
        val bmp = md?.getBitmap(MediaMetadata.METADATA_KEY_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
            ?: md?.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
        art = bmp
        artIcon = if (bmp == null) {
            controller?.packageName?.let { pkg ->
                runCatching { context.packageManager.getApplicationIcon(pkg) }.getOrNull()
            }
        } else {
            null
        }
        invalidate()
    }

    private fun isPlaying(): Boolean {
        val s = controller?.playbackState?.state
        return s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
    }

    private fun position(): Pair<Long, Long> {
        val ctrl = controller ?: return 0L to 0L
        val dur = ctrl.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
        val ps = ctrl.playbackState ?: return 0L to dur
        var pos = ps.position
        if (ps.state == PlaybackState.STATE_PLAYING && ps.lastPositionUpdateTime > 0L) {
            pos += ((SystemClock.elapsedRealtime() - ps.lastPositionUpdateTime) * ps.playbackSpeed).toLong()
        }
        if (dur > 0L) pos = pos.coerceIn(0L, dur)
        return pos to dur
    }

    private fun layoutParts() {
        val w = width.toFloat()
        val h = height.toFloat()
        val cell = (metrics?.cell?.toFloat() ?: (h / max(1, sizeClass.h))).coerceAtLeast(1f)
        // Scale elements with the actual tile size so enlarged tiles do not keep
        // normal-size art/text/buttons floating in a large card.
        val u = max(cell, min(w / max(1, sizeClass.w), h / max(1, sizeClass.h)))
        val pad = 0.21f * u
        // Keep title/artist clear of the scaled native corner button at
        // the top-right (it overlaps the text block in enlarged tiles).
        // Inset is a fraction of the corner zone: the visible glyph
        // circle occupies only its right portion, and a full-zone inset
        // would squeeze the title out entirely in 4x4 tiles.
        val cornerInset = if (cornerClickTarget != null) {
            val side = if (cornerSizePx > 0f) cornerSizePx else 0.62f * u
            side * 0.45f
        } else {
            0f
        }
        trackRect.setEmpty()
        volumeRect.setEmpty()

        when {
            sizeClass.h <= 1 -> {
                val artSide = h - 1.5f * pad
                val artL = 0.75f * pad
                artRect.set(artL, (h - artSide) / 2f, artL + artSide, (h + artSide) / 2f)
                val br = 0.19f * u
                val cy = h / 2f
                next.r = br; next.x = w - pad - br; next.y = cy
                play.r = br; play.x = next.x - 2.6f * br; play.y = cy
                buttons = listOf(play, next)
                textRect.set(artRect.right + 0.6f * pad, 0f, play.x - 1.4f * br, h)
                titlePaint.textSize = 0.145f * u
                subtitlePaint.textSize = 0.125f * u
            }
            sizeClass.h <= 2 -> {
                val artEnd = pad + 0.88f * u
                artRect.set(pad, pad, artEnd, artEnd)
                val right = w - pad
                textRect.set(artRect.right + 0.75f * pad, artRect.top, right - cornerInset, artRect.bottom)
                val trackTop = artRect.bottom + 0.55f * pad
                trackRect.set(pad, trackTop, right, trackTop + 0.045f * u)
                val br = 0.2f * u
                // Buttons sit lower (play bottom near the tile edge) so the seekbar
                // and its time labels stay clear of the transport glyphs.
                val btnY = h - pad * 0.55f - 1.15f * br
                val cx = w / 2f
                play.r = 1.15f * br; play.x = cx; play.y = btnY
                prev.r = br; prev.x = cx - 3.6f * br; prev.y = btnY
                next.r = br; next.x = cx + 3.6f * br; next.y = btnY
                buttons = listOf(prev, play, next)
                titlePaint.textSize = 0.15f * u
                subtitlePaint.textSize = 0.13f * u
            }
            else -> {
                val pad4 = 1.2f * pad
                val artEnd = pad4 + min(1.75f * u, 0.42f * h)
                artRect.set(pad4, pad4, artEnd, artEnd)
                val right = w - pad4
                textRect.set(artRect.right + pad, artRect.top, right - cornerInset, artRect.bottom)
                val volY = h - 1.6f * pad
                val volInset = 0.32f * u
                val volHalfH = 0.03f * u
                volumeRect.set(pad4 + volInset, volY - volHalfH, right - volInset, volY + volHalfH)
                val br = 0.27f * u
                val btnY = (artRect.bottom + volY) / 2f + 0.18f * cell
                val trackTop = btnY - 2.9f * br
                trackRect.set(pad4, trackTop, right, trackTop + 0.05f * u)
                val cx = w / 2f
                play.r = 1.15f * br; play.x = cx; play.y = btnY
                prev.r = br; prev.x = cx - 3.8f * br; prev.y = btnY
                next.r = br; next.x = cx + 3.8f * br; next.y = btnY
                buttons = listOf(prev, play, next)
                titlePaint.textSize = 0.19f * u
                subtitlePaint.textSize = 0.155f * u
            }
        }
        smallPaint.textSize = 0.1f * u
        // Scaled native corner button sits in the top-right corner; its bounds
        // (growing inward from that corner) define the tap-forwarding zone.
        val cornerSide = if (cornerSizePx > 0f) cornerSizePx else 0.62f * u
        cornerRect.set(w - cornerSide, 0f, w, cornerSide)
    }

    override fun onDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) return
        layoutParts()
        val ctrl = controller
        val md = ctrl?.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: FsText.notPlaying
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: md?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ctrl?.packageName?.let { pkg ->
                runCatching {
                    val pm = context.packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrNull()
            }
            ?: ""

        drawArt(canvas)
        drawTexts(canvas, title, artist)

        val (pos, dur) = position()
        if (!trackRect.isEmpty) {
            val frac = when {
                seeking -> seekFraction
                dur > 0L -> pos.toFloat() / dur.toFloat()
                else -> 0f
            }
            drawTrack(canvas, frac, pos, dur)
        }
        if (!volumeRect.isEmpty) drawVolume(canvas)

        val enabled = ctrl != null
        var needAnim = false
        for (b in buttons) {
            drawButton(canvas, b, enabled)
            val target = if (b.pressed) 1f else 0f
            if (abs(b.press - target) > 0.01f) {
                b.press += (target - b.press) * 0.32f
                needAnim = true
            } else {
                b.press = target
            }
        }
        if (needAnim) {
            postInvalidateOnAnimation()
        } else if (isPlaying() && !trackRect.isEmpty && engine.effectiveAlpha(this, null) > 0.01f) {
            postInvalidateDelayed(500L)
        }
    }

    private fun drawArt(canvas: Canvas) {
        val radius = artRect.width() * 0.18f
        val bmp = art
        if (bmp != null && !bmp.isRecycled) {
            val shader = if (cachedArtBitmap === bmp && cachedArtShader != null) {
                cachedArtShader!!
            } else {
                BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also {
                    cachedArtBitmap = bmp
                    cachedArtShader = it
                }
            }
            val scale = max(artRect.width() / bmp.width, artRect.height() / bmp.height)
            artMatrix.setScale(scale, scale)
            artMatrix.postTranslate(
                artRect.centerX() - bmp.width * scale / 2f,
                artRect.centerY() - bmp.height * scale / 2f,
            )
            shader.setLocalMatrix(artMatrix)
            artPaint.shader = shader
            canvas.drawRoundRect(artRect, radius, radius, artPaint)
            return
        }
        fillPaint.shader = null
        fillPaint.color = 0x33FFFFFF
        canvas.drawRoundRect(artRect, radius, radius, fillPaint)
        val icon = artIcon
        if (icon != null) {
            val half = artRect.width() * 0.28f
            icon.setBounds(
                (artRect.centerX() - half).toInt(),
                (artRect.centerY() - half).toInt(),
                (artRect.centerX() + half).toInt(),
                (artRect.centerY() + half).toInt(),
            )
            icon.draw(canvas)
        } else {
            FsVectorGlyphs.draw(canvas, "music_note", artRect.centerX(), artRect.centerY(), artRect.width() * 0.5f, 0xCCFFFFFF.toInt())
        }
    }

    private fun drawTexts(canvas: Canvas, name: String, artist: String) {
        val maxW = textRect.width()
        if (maxW <= 4f) return
        val tStr = TextUtils.ellipsize(name, titlePaint, maxW, TextUtils.TruncateAt.END).toString()
        val aStr = TextUtils.ellipsize(artist, subtitlePaint, maxW, TextUtils.TruncateAt.END).toString()
        val gap = titlePaint.textSize * 0.22f
        val blockH = titlePaint.textSize + if (aStr.isNotEmpty()) subtitlePaint.textSize + gap else 0f
        val topY = textRect.centerY() - blockH / 2f
        canvas.drawText(tStr, textRect.left, topY + titlePaint.textSize * 0.9f, titlePaint)
        if (aStr.isNotEmpty()) {
            canvas.drawText(aStr, textRect.left, topY + titlePaint.textSize + gap + subtitlePaint.textSize * 0.9f, subtitlePaint)
        }
    }

    private fun drawTrack(canvas: Canvas, fraction: Float, rawPos: Long, duration: Long) {
        val halfH = (trackRect.height() / 2f) * if (seeking) 1.7f else 1f
        rect.set(trackRect.left, trackRect.centerY() - halfH, trackRect.right, trackRect.centerY() + halfH)
        fillPaint.color = 0x40FFFFFF
        canvas.drawRoundRect(rect, halfH, halfH, fillPaint)
        rect.right = trackRect.left + trackRect.width() * fraction.coerceIn(0f, 1f)
        fillPaint.color = 0xE6FFFFFF.toInt()
        if (rect.width() > 0f) canvas.drawRoundRect(rect, halfH, halfH, fillPaint)

        val textY = trackRect.bottom + smallPaint.textSize * 1.35f
        val pos = if (seeking && duration > 0L) (duration * seekFraction).toLong() else rawPos
        canvas.drawText(formatMs(pos), trackRect.left, textY, smallPaint)
        if (duration > 0L) {
            val rem = "-${formatMs(duration - pos)}"
            canvas.drawText(rem, trackRect.right - smallPaint.measureText(rem), textY, smallPaint)
        }
    }

    private fun drawVolume(canvas: Canvas) {
        val info = controller?.playbackInfo
        val frac = if (adjustingVolume) {
            volumeFraction
        } else if (info != null && info.maxVolume > 0) {
            info.currentVolume.toFloat() / info.maxVolume.toFloat()
        } else {
            0f
        }
        val r = volumeRect.height() / 2f
        fillPaint.color = 0x40FFFFFF
        canvas.drawRoundRect(volumeRect, r, r, fillPaint)
        rect.set(volumeRect.left, volumeRect.top, volumeRect.left + volumeRect.width() * frac.coerceIn(0f, 1f), volumeRect.bottom)
        fillPaint.color = 0xE6FFFFFF.toInt()
        if (rect.width() > 0f) canvas.drawRoundRect(rect, r, r, fillPaint)

        val iconSize = volumeRect.height() * 7f
        val off = iconSize * 0.75f
        FsVectorGlyphs.draw(canvas, "volume_mute", volumeRect.left - off, volumeRect.centerY(), iconSize, 0x99FFFFFF.toInt())
        FsVectorGlyphs.draw(canvas, "volume_up", volumeRect.right + off, volumeRect.centerY(), iconSize, 0x99FFFFFF.toInt())
    }

    private fun drawButton(canvas: Canvas, b: MediaBtn, enabled: Boolean) {
        if (b.press > 0.01f) {
            fillPaint.color = Color.argb((b.press * 46f).toInt(), 255, 255, 255)
            canvas.drawCircle(b.x, b.y, b.r * (1.25f + b.press * 0.25f), fillPaint)
        }
        val r = b.r * (1f - b.press * 0.12f)
        glyphPaint.alpha = if (enabled) 255 else 110
        path.rewind()
        when (b.kind) {
            KIND_PLAY -> {
                if (isPlaying()) {
                    val bw = 0.36f * r
                    val off = 0.62f * r
                    val hh = 0.8f * r
                    val cr = bw * 0.3f
                    rect.set(b.x - off, b.y - hh, b.x - off + bw, b.y + hh)
                    canvas.drawRoundRect(rect, cr, cr, glyphPaint)
                    rect.offset(0.88f * r, 0f)
                    canvas.drawRoundRect(rect, cr, cr, glyphPaint)
                } else {
                    triangle(b.x - 0.55f * r, b.y, 1.45f * r, 0.86f * r, 1f)
                    canvas.drawPath(path, glyphPaint)
                }
            }
            KIND_PREV, KIND_NEXT -> {
                val dir = if (b.kind == KIND_NEXT) 1f else -1f
                val tw = 0.82f * r
                val hh = 0.6f * r
                triangle(b.x - 0.95f * dir * tw, b.y, tw, hh, dir)
                triangle(b.x - 0.05f * dir * tw, b.y, tw, hh, dir)
                canvas.drawPath(path, glyphPaint)
            }
        }
    }

    private fun triangle(start: Float, cy: Float, w: Float, halfH: Float, dir: Float) {
        path.moveTo(start, cy - halfH)
        path.lineTo(start + dir * w, cy)
        path.lineTo(start, cy + halfH)
        path.close()
    }

    private fun formatMs(ms: Long): String {
        val sec = (ms / 1000L).coerceAtLeast(0L)
        val h = sec / 3600L
        val m = (sec % 3600L) / 60L
        val s = sec % 60L
        return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (visibility != VISIBLE || alpha < 0.5f) return false
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                layoutParts()
                downX = x; downY = y; downTimeMs = event.downTime
                tapCandidate = true
                val cell = metrics?.cell?.toFloat() ?: 168f
                // Corner (media-output) zone wins first: it is the scaled native
                // button sitting under this overlay at the top-right.
                cornerPressed = cornerClickTarget != null && cornerRect.contains(x, y)
                if (cornerPressed) {
                    // Forward DOWN immediately (with screen/raw coords) so
                    // the native long-press timer for the media-output
                    // sheet can fire while held; UP is forwarded on release.
                    cornerDownSent = engine.dispatchMediaDownToNative(this, event.downTime, x, y)
                }
                // The seek band wins over the (generous) button hit radius: with
                // play sitting just below the track, a tap meant for the seekbar
                // near the center must not toggle playback instead.
                val inSeekBand = !cornerPressed && !trackRect.isEmpty && abs(y - trackRect.centerY()) < cell * 0.17f &&
                    x in (trackRect.left - 20f)..(trackRect.right + 20f) && position().second > 0L
                val hit = if (cornerPressed || inSeekBand) {
                    null
                } else {
                    buttons.firstOrNull { hypot((x - it.x).toDouble(), (y - it.y).toDouble()) <= it.r * 2.3 }
                }
                hit?.pressed = true
                pressedButton = hit
                if (inSeekBand) {
                    if (position().second > 0L) {
                        seeking = true
                        seekFraction = ((x - trackRect.left) / trackRect.width()).coerceIn(0f, 1f)
                        parent?.requestDisallowInterceptTouchEvent(true)
                    }
                }
                if (!cornerPressed && pressedButton == null && !seeking && !volumeRect.isEmpty &&
                    abs(y - volumeRect.centerY()) < cell * 0.2f && controller != null
                ) {
                    adjustingVolume = true
                    volumeFraction = ((x - volumeRect.left) / volumeRect.width()).coerceIn(0f, 1f)
                    parent?.requestDisallowInterceptTouchEvent(true)
                    applyVolume()
                }
                if (pressedButton != null) performHapticFeedback(1)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (seeking) {
                    seekFraction = ((x - trackRect.left) / trackRect.width()).coerceIn(0f, 1f)
                    invalidate()
                    return true
                }
                if (adjustingVolume) {
                    volumeFraction = ((x - volumeRect.left) / volumeRect.width()).coerceIn(0f, 1f)
                    applyVolume()
                    invalidate()
                    return true
                }
                if (hypot((x - downX).toDouble(), (y - downY).toDouble()) > slop) {
                    tapCandidate = false
                    if (cornerDownSent) {
                        engine.dispatchMediaCancelToNative(this, downTimeMs, downX, downY)
                        cornerDownSent = false
                    }
                    cornerPressed = false
                    pressedButton?.pressed = false
                    pressedButton = null
                    invalidate()
                    return false
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val btn = pressedButton
                pressedButton = null
                btn?.pressed = false
                val cornerTap = cornerPressed && tapCandidate
                cornerPressed = false
                when {
                    seeking -> {
                        seeking = false
                        val dur = position().second
                        if (dur > 0L) controller?.transportControls?.seekTo((dur * seekFraction).toLong())
                    }
                    adjustingVolume -> adjustingVolume = false
                    cornerTap -> {
                        val handled = if (cornerDownSent) {
                            cornerDownSent = false
                            engine.dispatchMediaUpToNative(this, downTimeMs, event.eventTime, x, y)
                        } else {
                            engine.dispatchMediaTapToNative(this, downTimeMs, event.eventTime, x, y)
                        }
                        if (!handled) cornerClickTarget?.performClick()
                    }
                    btn != null && tapCandidate -> pressButton(btn)
                    tapCandidate -> engine.onMediaOverlayTap(this, downTimeMs, event.eventTime, x, y)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedButton?.pressed = false
                pressedButton = null
                if (cornerDownSent) {
                    engine.dispatchMediaCancelToNative(this, downTimeMs, downX, downY)
                    cornerDownSent = false
                }
                cornerPressed = false
                seeking = false
                adjustingVolume = false
                invalidate()
                return true
            }
        }
        return true
    }

    private fun applyVolume() {
        val info = controller?.playbackInfo ?: return
        if (info.maxVolume <= 0) return
        runCatching { controller?.setVolumeTo((volumeFraction * info.maxVolume).toInt(), 0) }
    }

    private fun pressButton(b: MediaBtn) {
        val tc = controller?.transportControls ?: return
        when (b.kind) {
            KIND_PREV -> tc.skipToPrevious()
            KIND_NEXT -> tc.skipToNext()
            KIND_PLAY -> if (isPlaying()) tc.pause() else tc.play()
        }
    }

    internal fun openApp() {
        val ctrl = controller ?: return
        // Prefer a plain launch intent over the sessionActivity PendingIntent: on
        // Android 15 a PendingIntent whose creator did not opt in to background
        // launches by other apps is silently BAL-blocked when sent from SystemUI
        // (abort due to BAL_BLOCK in logcat), while a direct startActivity from
        // this visible SystemUI window is allowed — the same path the native
        // tile click takes. The PendingIntent is only a fallback (send() does
        // not report BAL aborts, so it cannot be tried first reliably).
        var launched = false
        runCatching {
            val intent = context.packageManager.getLaunchIntentForPackage(ctrl.packageName)
            if (intent != null) {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                launched = true
            }
        }
        if (!launched) {
            runCatching { ctrl.sessionActivity?.send() }
        }
        runCatching {
            val svc = context.getSystemService("statusbar") ?: return
            svc.javaClass.getMethod("collapsePanels").invoke(svc)
        }
    }

    companion object {
        private const val KIND_PREV = 0
        private const val KIND_PLAY = 1
        private const val KIND_NEXT = 2
    }
}
