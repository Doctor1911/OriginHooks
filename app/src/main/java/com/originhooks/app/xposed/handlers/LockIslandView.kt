package com.originhooks.app.xposed.handlers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lock screen island overlay supporting two live-switchable styles:
 * - [Style.COMPACT]: minimalist iOS-style capsule tight around the camera cutout
 *   (padlock on left, 3D dual-ellipse scan ring on right, shackle-open unlock).
 * - [Style.EXPANDED]: Preview-style dynamic island card with circular scan ring around
 *   the padlock, localized status title & accent subtitle positioned cleanly below the
 *   camera punch-hole, green checkmark badge on unlock, and optional sweeping scan bar.
 */
class LockIslandView(
    context: Context,
    private val anchor: Anchor,
    initialConfig: Config = Config(),
) : View(context) {
    enum class Mode { HIDDEN, LOCKED, SCANNING, FAILED, UNLOCKED }

    enum class Style { COMPACT, EXPANDED }

    enum class ExpandMode { NEVER, ON_SCAN, ALWAYS }

    data class Anchor(val cx: Float, val cy: Float, val hole: Float, val unit: Float)

    data class Config(
        val style: Style = Style.EXPANDED,
        val showScanBar: Boolean = true,
        val expandMode: ExpandMode = ExpandMode.ON_SCAN,
    )

    private val u: Float = anchor.unit
    private val restWidth = 104f * u
    private val restHeight = 32f * u
    private val bigWidth = 156f * u
    private val bigHeight = 42f * u

    private val expRestWidth = 116f * u
    private val expRestHeight = 34f * u
    private val expBigWidth = 234f * u
    private val expBigHeightNoBar = 66f * u
    private val expBigHeightWithBar = 74f * u

    // Keep the pill fully inside the overlay window: on some cutouts anchor.cy is
    // close to the status-bar top edge, which makes (cy - restHeight/2) negative
    // and clips the top of the lock capsule (including the compact lock shackle).
    private val topY = max(anchor.cy - (restHeight / 2f), 8f * u)
    private val expTopY = max(anchor.cy - (expRestHeight / 2f), 8f * u)

    private val widthSpring = Spring(anchor.hole, 320f, 0.74f)
    private val heightSpring = Spring(anchor.hole, 320f, 0.74f)
    private val growSpring = Spring(0f, 320f, 0.74f)
    private val contentSpring = Spring(0f, 520f, 1.0f)
    private val ringSpring = Spring(0f, 420f, 1.0f)
    private val settleSpring = Spring(0f, 260f, 0.9f)
    private val openSpring = Spring(0f, 300f, 0.78f)
    private val expandCardSpring = Spring(0f, 300f, 0.78f)
    private val unlockBadgeSpring = Spring(0f, 360f, 0.76f)
    private val springs = arrayOf(
        widthSpring,
        heightSpring,
        growSpring,
        contentSpring,
        ringSpring,
        settleSpring,
        openSpring,
        expandCardSpring,
        unlockBadgeSpring,
    )
    private val started = System.nanoTime()

    private val blob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val rimStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.1f * u
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13.5f * u
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 11f * u
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    }
    private val arcRect = RectF()
    private val clipRect = RectF()
    private val clipPath = Path()
    private val scanBarMatrix = Matrix()
    private val scanBarShader = LinearGradient(
        0f,
        0f,
        1f,
        0f,
        intArrayOf(COLOR_TEAL_DIM, COLOR_TEAL, COLOR_TEAL_BRIGHT, COLOR_TEAL, COLOR_TEAL_DIM),
        floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
        Shader.TileMode.CLAMP,
    )

    var config: Config = initialConfig
        private set

    var mode: Mode = Mode.HIDDEN
        private set
    var onHidden: (() -> Unit)? = null

    private var shakeStart = 0L
    private var openAt = 0L
    private var hideAt = 0L
    private var restAt = 0L
    private var lastFrame = 0L
    private var running = false

    init {
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun applyConfig(newConfig: Config) {
        if (config == newConfig) return
        config = newConfig
        if (mode != Mode.HIDDEN) {
            retarget()
        } else {
            invalidate()
        }
    }

    fun show(newMode: Mode, forceReplay: Boolean = false) {
        if (mode == Mode.HIDDEN && newMode != Mode.HIDDEN &&
            widthSpring.value <= anchor.hole + 1f
        ) {
            reset()
        }
        val previous = mode
        mode = newMode
        val now = System.nanoTime()
        if (newMode == Mode.FAILED && (previous != Mode.FAILED || forceReplay)) {
            shakeStart = now
        }
        if (newMode == Mode.HIDDEN && previous != Mode.HIDDEN) {
            hideAt = HIDE_DELAY_NS + now
        }
        if (newMode == Mode.UNLOCKED && (previous != Mode.UNLOCKED || forceReplay)) {
            if (forceReplay) {
                openSpring.snap(0f)
                unlockBadgeSpring.snap(0f)
            }
            val delay = if (config.style == Style.EXPANDED) {
                0L
            } else if (ringSpring.value <= 0.3f || settleSpring.value >= 0.9f) {
                0L
            } else {
                OPEN_DELAY_NS
            }
            val start = now + delay
            openAt = start
            restAt = start + if (config.style == Style.EXPANDED) EXPANDED_REST_AFTER_OPEN_NS else REST_AFTER_OPEN_NS
        }
        retarget()
    }

    fun reset() {
        mode = Mode.HIDDEN
        widthSpring.snap(anchor.hole)
        heightSpring.snap(anchor.hole)
        growSpring.snap(0f)
        contentSpring.snap(0f)
        ringSpring.snap(0f)
        settleSpring.snap(0f)
        openSpring.snap(0f)
        expandCardSpring.snap(0f)
        unlockBadgeSpring.snap(0f)
        shakeStart = 0L
        openAt = 0L
        hideAt = 0L
        restAt = 0L
        lastFrame = 0L
        running = false
        invalidate()
    }

    private fun centerX(): Float = if (anchor.cx > 0f) anchor.cx else width / 2f

    private fun effectiveExpandedWidth(): Float {
        val maxAllowed = if (width > 0) (width - 28f * u).coerceAtLeast(180f * u) else expBigWidth
        return min(expBigWidth, maxAllowed)
    }

    private fun effectiveExpandedHeight(): Float =
        if (config.showScanBar) expBigHeightWithBar else expBigHeightNoBar

    private fun retarget() {
        if (config.style == Style.EXPANDED) {
            retargetExpanded()
        } else {
            retargetCompact()
        }
        kick()
    }

    private fun retargetCompact() {
        expandCardSpring.target = 0f
        unlockBadgeSpring.target = 0f
        when (mode) {
            Mode.HIDDEN -> contentSpring.target = 0f
            Mode.LOCKED -> {
                widthSpring.target = restWidth
                heightSpring.target = restHeight
                growSpring.target = 0f
                contentSpring.target = 1f
                ringSpring.target = 0f
                settleSpring.target = 0f
                openSpring.target = 0f
            }
            Mode.SCANNING -> {
                widthSpring.target = bigWidth
                heightSpring.target = bigHeight
                growSpring.target = 1f
                contentSpring.target = 1f
                ringSpring.target = 1f
                settleSpring.target = 0f
                openSpring.target = 0f
            }
            Mode.FAILED -> {
                widthSpring.target = bigWidth
                heightSpring.target = bigHeight
                growSpring.target = 1f
                contentSpring.target = 1f
                ringSpring.target = 0f
                settleSpring.target = 0f
                openSpring.target = 0f
            }
            Mode.UNLOCKED -> {
                contentSpring.target = 1f
                settleSpring.target = 1f
                if (System.nanoTime() >= restAt) {
                    widthSpring.target = restWidth
                    heightSpring.target = restHeight
                    growSpring.target = 0f
                    ringSpring.target = 0f
                } else {
                    widthSpring.target = bigWidth
                    heightSpring.target = bigHeight
                    growSpring.target = 1f
                    ringSpring.target = if (ringSpring.value > 0.3f) 1f else 0f
                }
            }
        }
    }

    private fun retargetExpanded() {
        val ew = effectiveExpandedWidth()
        val eh = effectiveExpandedHeight()
        val neverExpand = config.expandMode == ExpandMode.NEVER
        when (mode) {
            Mode.HIDDEN -> {
                contentSpring.target = 0f
                expandCardSpring.target = 0f
            }
            Mode.LOCKED -> {
                contentSpring.target = 1f
                ringSpring.target = 0f
                settleSpring.target = 0f
                openSpring.target = 0f
                unlockBadgeSpring.target = 0f
                if (config.expandMode == ExpandMode.ALWAYS) {
                    widthSpring.target = ew
                    heightSpring.target = eh
                    growSpring.target = 1f
                    expandCardSpring.target = 1f
                } else {
                    widthSpring.target = expRestWidth
                    heightSpring.target = expRestHeight
                    growSpring.target = 0f
                    expandCardSpring.target = 0f
                }
            }
            Mode.SCANNING -> {
                widthSpring.target = if (neverExpand) expRestWidth else ew
                heightSpring.target = if (neverExpand) expRestHeight else eh
                growSpring.target = if (neverExpand) 0f else 1f
                contentSpring.target = 1f
                ringSpring.target = 1f
                settleSpring.target = 0f
                openSpring.target = 0f
                expandCardSpring.target = if (neverExpand) 0f else 1f
                unlockBadgeSpring.target = 0f
            }
            Mode.FAILED -> {
                widthSpring.target = if (neverExpand) expRestWidth else ew
                heightSpring.target = if (neverExpand) expRestHeight else eh
                growSpring.target = if (neverExpand) 0f else 1f
                contentSpring.target = 1f
                ringSpring.target = 0f
                settleSpring.target = 0f
                openSpring.target = 0f
                expandCardSpring.target = if (neverExpand) 0f else 1f
                unlockBadgeSpring.target = 0f
            }
            Mode.UNLOCKED -> {
                widthSpring.target = if (neverExpand) expRestWidth else ew
                heightSpring.target = if (neverExpand) expRestHeight else eh
                growSpring.target = if (neverExpand) 0f else 1f
                contentSpring.target = 1f
                ringSpring.target = 0f
                settleSpring.target = 1f
                expandCardSpring.target = if (neverExpand) 0f else 1f
                unlockBadgeSpring.target = 1f
            }
        }
    }

    private fun kick() {
        if (running) return
        running = true
        lastFrame = 0L
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && w != oldw && mode != Mode.HIDDEN) {
            retarget()
        }
    }

    override fun onDetachedFromWindow() {
        running = false
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) {
            0f
        } else {
            ((now - lastFrame) / 1.0e9f).coerceIn(0f, 0.034f)
        }
        lastFrame = now

        if (mode == Mode.UNLOCKED && now >= openAt) {
            openSpring.target = 1f
        }
        if (config.style == Style.COMPACT &&
            mode == Mode.UNLOCKED && now >= restAt && growSpring.target != 0f
        ) {
            widthSpring.target = restWidth
            heightSpring.target = restHeight
            growSpring.target = 0f
            ringSpring.target = 0f
        }
        if (mode == Mode.HIDDEN && now >= hideAt) {
            widthSpring.target = anchor.hole * 0.7f
            heightSpring.target = anchor.hole * 0.7f
        }
        for (spring in springs) {
            spring.step(dt)
        }

        val start = shakeStart
        val shaking = start != 0L && now - start < SHAKE_NS
        if (!shaking) {
            shakeStart = 0L
        }
        val compactRingActive = config.style == Style.COMPACT &&
            ringSpring.value > 0.01f && settleSpring.value < 0.999f
        val expandedScanningActive = config.style == Style.EXPANDED &&
            (mode == Mode.SCANNING || ringSpring.value > 0.01f)
        val holding = (mode == Mode.UNLOCKED &&
            (openSpring.target < 1f ||
                (config.style == Style.COMPACT && growSpring.target != 0f))) ||
            (mode == Mode.HIDDEN && now < hideAt)
        var animating = shaking || compactRingActive || expandedScanningActive || holding
        if (!animating) {
            for (spring in springs) {
                if (!spring.settled()) {
                    animating = true
                    break
                }
            }
        }
        running = animating

        val w = widthSpring.value
        val h = heightSpring.value
        if (mode == Mode.HIDDEN && !animating) {
            lastFrame = 0L
            onHidden?.invoke()
            return
        }

        val hiddenAlpha = if (mode == Mode.HIDDEN) {
            ((w - (anchor.hole * 0.7f)) / (anchor.hole * 0.3f)).coerceIn(0f, 1f)
        } else 1f
        val shake = if (shaking) {
            val t = (now - shakeStart) / 1.0e9f
            (4.5f * u) * sin(t * 31.41592653589793).toFloat() * exp(-t / 0.25).toFloat()
        } else 0f

        if (config.style == Style.EXPANDED) {
            drawExpandedStyle(canvas, w, h, hiddenAlpha, shake, now)
        } else {
            drawCompactStyle(canvas, w, h, hiddenAlpha, shake, now)
        }

        if (animating) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawCompactStyle(
        canvas: Canvas,
        w: Float,
        h: Float,
        hiddenAlpha: Float,
        shake: Float,
        now: Long,
    ) {
        val cx = centerX() - (w / 2f)
        val cy = if (h < restHeight) anchor.cy - (h / 2f) else topY
        val radius = min(w, h) / 2f
        blob.alpha = (255f * hiddenAlpha).toInt()
        val right = cx + w
        val bottom = cy + h
        canvas.drawRoundRect(cx, cy, right, bottom, radius, radius, blob)

        val contentAlpha = contentSpring.value.coerceIn(0f, 1f) * hiddenAlpha
        if (contentAlpha > 0.01f) {
            canvas.save()
            canvas.clipRect(cx, cy, right, bottom)
            val grow = growSpring.value
            val centerY = cy + (h / 2f)
            val scale = (0.18f * contentAlpha) + 0.82f
            val offset = 0.6f * h
            val lockX = cx + offset + shake
            drawLock(canvas, lockX, centerY, ((7f * grow) + 11f) * u * scale, contentAlpha, GLYPH)

            val ringValue = ringSpring.value.coerceIn(0f, 1f)
            val ringAlpha = contentAlpha * ringValue
            if (ringAlpha > 0.01f) {
                drawCompactRing(
                    canvas,
                    right - offset,
                    centerY,
                    10f * u * scale * ((ringValue * 0.3f) + 0.7f),
                    ringAlpha,
                    settleSpring.value.coerceIn(0f, 1f),
                    ((now - started) / 1.0e9f).toDouble(),
                )
            }
            canvas.restore()
        }
    }

    private fun drawExpandedStyle(
        canvas: Canvas,
        w: Float,
        h: Float,
        hiddenAlpha: Float,
        shake: Float,
        now: Long,
    ) {
        val expandFrac = expandCardSpring.value.coerceIn(0f, 1f)
        val unlockFrac = unlockBadgeSpring.value.coerceIn(0f, 1f)
        val left = centerX() - (w / 2f)
        val top = if (h < expRestHeight) anchor.cy - (h / 2f) else expTopY
        val right = left + w
        val bottom = top + h
        // Smoothly morph corner radius from full pill (h/2) to card corner (24dp) when expanded.
        val pillRadius = min(w, h) / 2f
        val radius = pillRadius + (min(pillRadius, 24f * u) - pillRadius) * expandFrac

        val accentColor = when {
            unlockFrac > 0.5f || mode == Mode.UNLOCKED -> COLOR_GREEN
            mode == Mode.FAILED -> COLOR_RED
            else -> COLOR_TEAL
        }

        // Pure OLED black island body + subtle rim border tinted softly by state.
        blob.alpha = (252f * hiddenAlpha).toInt()
        canvas.drawRoundRect(left, top, right, bottom, radius, radius, blob)

        val rimColor = when {
            unlockFrac > 0.35f || mode == Mode.UNLOCKED -> COLOR_GREEN
            mode == Mode.FAILED -> COLOR_RED
            mode == Mode.SCANNING -> COLOR_TEAL
            else -> Color.WHITE
        }
        val rimAlpha = when {
            mode == Mode.SCANNING || mode == Mode.FAILED || mode == Mode.UNLOCKED -> 96f
            else -> 56f
        }
        rimStroke.color = rimColor
        rimStroke.alpha = (rimAlpha * hiddenAlpha).toInt()
        canvas.drawRoundRect(
            left + 0.6f * u,
            top + 0.6f * u,
            right - 0.6f * u,
            bottom - 0.6f * u,
            radius,
            radius,
            rimStroke,
        )

        val contentAlpha = contentSpring.value.coerceIn(0f, 1f) * hiddenAlpha
        if (contentAlpha <= 0.01f) return

        canvas.save()
        clipRect.set(left, top, right, bottom)
        clipPath.reset()
        clipPath.addRoundRect(clipRect, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        val elapsedSec = (now - started) / 1.0e9f

        // Badge geometry smoothly transitions from compact left-of-camera pill to
        // expanded unobstructed band below the camera punch-hole.
        val compactBadgeX = left + (expRestHeight * 0.52f)
        val compactBadgeY = top + (expRestHeight * 0.5f)
        val compactOuterR = 11.2f * u

        val contentBandTop = top + 22f * u
        val barReserve = if (config.showScanBar) 11f * u else 4f * u
        val expandedBadgeX = left + 27f * u
        val expandedBadgeY = contentBandTop + ((bottom - barReserve - contentBandTop) / 2f)
        val expandedOuterR = 15f * u

        val badgeX = compactBadgeX + (expandedBadgeX - compactBadgeX) * expandFrac + shake
        val badgeY = compactBadgeY + (expandedBadgeY - compactBadgeY) * expandFrac
        val outerR = compactOuterR + (expandedOuterR - compactOuterR) * expandFrac
        val innerR = outerR * 0.78f

        // 1. Outer circular ring track
        stroke.color = accentColor
        stroke.alpha = ((if (mode == Mode.LOCKED && expandFrac < 0.2f) 88f else 72f) * contentAlpha).toInt()
        stroke.strokeWidth = (2.1f + 0.7f * expandFrac) * u
        canvas.drawCircle(badgeX, badgeY, outerR, stroke)

        // 2. Inner dark badge + lock OR animated green checkmark circle
        if (unlockFrac < 0.99f) {
            val lockAlpha = contentAlpha * (1f - unlockFrac)
            fill.color = COLOR_BADGE_BG
            fill.alpha = (255f * lockAlpha).toInt()
            canvas.drawCircle(badgeX, badgeY, innerR, fill)

            // Rotating scan arc when scanning
            val scanAlpha = contentAlpha * ringSpring.value.coerceIn(0f, 1f) * (1f - unlockFrac)
            if (scanAlpha > 0.01f) {
                stroke.color = COLOR_TEAL
                stroke.alpha = (255f * scanAlpha).toInt()
                stroke.strokeWidth = (2.4f + 0.5f * expandFrac) * u
                arcRect.set(badgeX - outerR, badgeY - outerR, badgeX + outerR, badgeY + outerR)
                val sweep = 105f + 35f * sin(elapsedSec * 4.2f)
                val startDeg = -90f + ((elapsedSec * 310f) % 360f)
                canvas.drawArc(arcRect, startDeg, sweep, false, stroke)
            } else if (mode == Mode.FAILED) {
                stroke.color = COLOR_RED
                stroke.alpha = (230f * lockAlpha).toInt()
                stroke.strokeWidth = (2.4f + 0.5f * expandFrac) * u
                canvas.drawCircle(badgeX, badgeY, outerR, stroke)
            }

            val lockTint = when {
                mode == Mode.FAILED -> COLOR_RED
                mode == Mode.SCANNING -> COLOR_TEAL
                else -> GLYPH
            }
            drawLock(canvas, badgeX, badgeY + 0.5f * u, innerR * 1.16f, lockAlpha, lockTint)
        }

        if (unlockFrac > 0.01f) {
            val greenScale = 0.72f + 0.28f * unlockFrac
            val gr = (outerR - 1.5f * u) * greenScale
            fill.color = COLOR_GREEN
            fill.alpha = (250f * contentAlpha * unlockFrac).toInt()
            canvas.drawCircle(badgeX, badgeY, gr, fill)

            drawCheckmark(
                canvas,
                badgeX,
                badgeY,
                gr * 0.54f,
                contentAlpha * unlockFrac,
                unlockFrac,
                (1.85f + 0.75f * expandFrac) * u,
            )
        }

        // 3. Expanded status title & accent subtitle (unobstructed below camera hole)
        val textAlpha = ((expandFrac - 0.35f) / 0.65f).coerceIn(0f, 1f) * contentAlpha
        if (textAlpha > 0.01f) {
            val textX = left + 51f * u
            val maxTextW = (right - textX - 14f * u).coerceAtLeast(40f * u)
            val (rawTitle, rawSub) = localizedLabels()
            val title = TextUtils.ellipsize(rawTitle, titlePaint, maxTextW, TextUtils.TruncateAt.END).toString()
            val hasSub = rawSub.isNotBlank()
            val sub = if (hasSub) {
                TextUtils.ellipsize(rawSub, subPaint, maxTextW, TextUtils.TruncateAt.END).toString()
            } else {
                ""
            }

            titlePaint.color = Color.WHITE
            titlePaint.alpha = (250f * textAlpha).toInt()
            canvas.drawText(title, textX, if (hasSub) badgeY - 2f * u else badgeY + 4.5f * u, titlePaint)

            if (hasSub) {
                subPaint.color = accentColor
                subPaint.alpha = (235f * textAlpha).toInt()
                canvas.drawText(sub, textX, badgeY + 12f * u, subPaint)
            }
        }

        // 4. Optional sweeping scan progress bar along the bottom edge
        if (config.showScanBar && textAlpha > 0.01f) {
            val barPad = 18f * u
            val barW = (w - barPad * 2f).coerceAtLeast(24f * u)
            val barH = 3f * u
            val barLeft = left + barPad
            val barTop = bottom - 8.5f * u
            val barR = barH / 2f

            fill.shader = null
            fill.color = COLOR_BAR_TRACK
            fill.alpha = (210f * textAlpha).toInt()
            canvas.drawRoundRect(barLeft, barTop, barLeft + barW, barTop + barH, barR, barR, fill)

            when {
                unlockFrac > 0.35f || mode == Mode.UNLOCKED -> {
                    fill.color = COLOR_GREEN
                    fill.alpha = (245f * textAlpha).toInt()
                    val fillW = barW * unlockFrac.coerceIn(0.25f, 1f)
                    canvas.drawRoundRect(barLeft, barTop, barLeft + fillW, barTop + barH, barR, barR, fill)
                }
                mode == Mode.FAILED -> {
                    fill.color = COLOR_RED
                    fill.alpha = (235f * textAlpha).toInt()
                    canvas.drawRoundRect(barLeft, barTop, barLeft + barW, barTop + barH, barR, barR, fill)
                }
                mode == Mode.SCANNING -> {
                    val segW = barW * 0.42f
                    val travel = barW - segW
                    val pos = 0.5f - 0.5f * cos(elapsedSec * 4.4f)
                    val sx = barLeft + travel * pos
                    scanBarMatrix.setScale(segW, 1f)
                    scanBarMatrix.postTranslate(sx, barTop)
                    scanBarShader.setLocalMatrix(scanBarMatrix)
                    fill.shader = scanBarShader
                    fill.alpha = (255f * textAlpha).toInt()
                    canvas.drawRoundRect(sx, barTop, sx + segW, barTop + barH, barR, barR, fill)
                    fill.shader = null
                }
            }
        }

        canvas.restore()
    }

    private fun localizedLabels(): Pair<String, String> {
        val locale = Locale.getDefault()
        val lang = locale.language.lowercase(Locale.ROOT)
        val country = locale.country.uppercase(Locale.ROOT)
        val script = locale.script.lowercase(Locale.ROOT)
        val zhTw = lang == "zh" &&
            (country == "TW" || country == "HK" || country == "MO" || script == "hant")
        return when (mode) {
            Mode.UNLOCKED -> when {
                lang == "ru" -> "Разблокировано" to ""
                lang == "uk" -> "Розблоковано" to ""
                lang == "vi" -> "Đã mở khóa" to ""
                zhTw -> "已解鎖" to ""
                lang == "zh" -> "已解锁" to ""
                lang == "ja" -> "ロック解除済み" to ""
                lang == "ko" -> "잠금 해제됨" to ""
                lang == "es" -> "Desbloqueado" to ""
                lang == "pt" -> "Desbloqueado" to ""
                lang == "id" -> "Terbuka" to ""
                lang == "th" -> "ปลดล็อกแล้ว" to ""
                else -> "Unlocked" to ""
            }
            Mode.FAILED -> when {
                lang == "ru" -> "Лицо не распознано" to "Повторите попытку"
                lang == "uk" -> "Обличчя не розпізнано" to "Спробуйте ще раз"
                lang == "vi" -> "Không nhận diện được" to "Thử lại hoặc dùng vân tay"
                zhTw -> "臉部辨識失敗" to "請重試或使用指紋"
                lang == "zh" -> "面部识别失败" to "请重试或使用指纹"
                lang == "ja" -> "顔が認識されません" to "もう一度お試しください"
                lang == "ko" -> "얼굴을 인식하지 못했습니다" to "다시 시도하세요"
                lang == "es" -> "Rostro no reconocido" to "Inténtalo de nuevo"
                lang == "pt" -> "Rosto não reconhecido" to "Tente novamente"
                lang == "id" -> "Wajah tidak dikenali" to "Coba lagi"
                lang == "th" -> "จดจำใบหน้าไม่สำเร็จ" to "ลองอีกครั้ง"
                else -> "Face not recognized" to "Try again"
            }
            Mode.SCANNING -> when {
                lang == "ru" -> "Сканирование лица" to ""
                lang == "uk" -> "Сканування обличчя" to ""
                lang == "vi" -> "Đang quét khuôn mặt" to ""
                zhTw -> "正在掃描臉部" to ""
                lang == "zh" -> "正在扫描面部" to ""
                lang == "ja" -> "顔をスキャン中" to ""
                lang == "ko" -> "얼굴 스캔 중" to ""
                lang == "es" -> "Escaneando rostro" to ""
                lang == "pt" -> "Escaneando rosto" to ""
                lang == "id" -> "Memindai wajah" to ""
                lang == "th" -> "กำลังสแกนใบหน้า" to ""
                else -> "Scanning face" to ""
            }
            else -> when {
                lang == "ru" -> "Разблокировка по лицу" to ""
                lang == "uk" -> "Розблокування за обличчям" to ""
                lang == "vi" -> "Mở khóa khuôn mặt" to ""
                zhTw -> "臉部解鎖" to ""
                lang == "zh" -> "人脸解锁" to ""
                lang == "ja" -> "顔認証でロック解除" to ""
                lang == "ko" -> "얼굴 잠금 해제" to ""
                lang == "es" -> "Desbloqueo facial" to ""
                lang == "pt" -> "Desbloqueio facial" to ""
                lang == "id" -> "Buka kunci wajah" to ""
                lang == "th" -> "ปลดล็อกด้วยใบหน้า" to ""
                else -> "Face Unlock" to ""
            }
        }
    }

    // Draws a round-capped line segment as a filled rounded rect. Some OEM dark-mode
    // pipelines darken near-white drawPath/drawOval/drawCircle output while leaving
    // drawRoundRect fills untouched, so glyphs are composed from capsules instead.
    private fun drawCapsule(
        canvas: Canvas,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        thickness: Float,
        paint: Paint,
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val len = kotlin.math.hypot(dx.toDouble(), dy.toDouble()).toFloat()
        val halfT = thickness / 2f
        val halfLen = max(len / 2f, halfT)
        canvas.save()
        canvas.translate((x0 + x1) / 2f, (y0 + y1) / 2f)
        canvas.rotate((Math.atan2(dy.toDouble(), dx.toDouble()) * 180.0 / Math.PI).toFloat())
        canvas.drawRoundRect(-halfLen, -halfT, halfLen, halfT, halfT, halfT, paint)
        canvas.restore()
    }

    private fun drawCheckmark(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        size: Float,
        alpha: Float,
        progress: Float,
        strokeWidthPx: Float,
    ) {
        val p = progress.coerceIn(0f, 1f)
        val x0 = cx - size * 0.62f
        val y0 = cy + size * 0.04f
        val x1 = cx - size * 0.14f
        val y1 = cy + size * 0.52f
        val x2 = cx + size * 0.68f
        val y2 = cy - size * 0.44f

        fill.shader = null
        fill.color = Color.WHITE
        fill.alpha = (255f * alpha).toInt()
        val firstSeg = (p / 0.42f).coerceIn(0f, 1f)
        if (firstSeg > 0f) {
            val ex = x0 + (x1 - x0) * firstSeg
            val ey = y0 + (y1 - y0) * firstSeg
            drawCapsule(canvas, x0, y0, ex, ey, strokeWidthPx, fill)
        }
        if (p > 0.42f) {
            val secondSeg = ((p - 0.42f) / 0.58f).coerceIn(0f, 1f)
            val ex = x1 + (x2 - x1) * secondSeg
            val ey = y1 + (y2 - y1) * secondSeg
            drawCapsule(canvas, x1, y1, ex, ey, strokeWidthPx, fill)
        }
    }

    private fun drawLock(
        canvas: Canvas,
        x: Float,
        y: Float,
        size: Float,
        alpha: Float,
        color: Int,
    ) {
        val bodyWidth = 0.91f * size
        val centerY = y + (size / 2f)
        val bodyTop = centerY - (0.55f * size)
        val shackleRadius = 0.24f * size
        val openValue = if (config.style == Style.COMPACT) openSpring.value else 0f
        val cosOpen = cos(openValue.coerceIn(0f, 1.08f).toDouble() * Math.PI).toFloat()
        val left = x + shackleRadius
        val shackleTop = (bodyTop - (0.15f * size)) - ((0.16f * size) * openValue)
        val lineEndY = (0.08f * size) + bodyTop
        val corner = 0.12f * size

        fill.shader = null
        fill.color = color
        fill.alpha = (255f * alpha).toInt()
        val thick = 0.145f * size
        drawCapsule(canvas, left, lineEndY, left, shackleTop, thick, fill)
        var px = left
        var py = shackleTop
        for (i in 1 until 15) {
            val angle = (i * Math.PI.toFloat()) / 14f
            val nx = (((x + (cos(angle) * shackleRadius)) - left) * cosOpen) + left
            val ny = shackleTop - (sin(angle) * shackleRadius)
            drawCapsule(canvas, px, py, nx, ny, thick, fill)
            px = nx
            py = ny
        }
        val rightEnd = left + (((x - shackleRadius) - left) * cosOpen)
        val rightEndY = lineEndY +
            (((shackleTop + corner) - lineEndY) * openValue.coerceIn(0f, 1f))
        drawCapsule(canvas, px, py, rightEnd, rightEndY, thick, fill)

        val halfWidth = bodyWidth / 2f
        canvas.drawRoundRect(x - halfWidth, bodyTop, x + halfWidth, centerY, corner, corner, fill)
    }

    private fun drawCompactRing(
        canvas: Canvas,
        x: Float,
        y: Float,
        radius: Float,
        alpha: Float,
        settled: Float,
        time: Double,
    ) {
        for (i in 0 until 2) {
            val f = i.toFloat()
            val pulse = abs(
                sin((2.0 * time * Math.PI * 0.65) + (1.9f * f).toDouble()).toFloat(),
            ) * 0.6f + 0.28f
            canvas.save()
            canvas.rotate(
                ((((300.0 * time) + (f * 70.0)) % 360.0) * (1.0 - settled)).toFloat(),
                x,
                y,
            )
            val ry = (pulse + ((1f - pulse) * settled)) * radius
            val l = x - radius
            val t = y - ry
            val r = x + radius
            val b = y + ry

            stroke.color = RING_GLOW
            stroke.alpha = (80f * alpha).toInt()
            stroke.strokeWidth = u * 4.2f
            canvas.drawOval(l, t, r, b, stroke)

            stroke.color = RING_CORE
            stroke.alpha = (255f * alpha * (if (i == 0) 1f else (0.25f * settled) + 0.75f))
                .toInt()
            stroke.strokeWidth = u * 1.8f
            canvas.drawOval(l, t, r, b, stroke)
            canvas.restore()
        }
    }

    private class Spring(start: Float, private val stiffness: Float, damping: Float) {
        var value: Float = start
        var target: Float = start
        private var velocity = 0f
        private val friction = damping * 2f * sqrt(stiffness)

        fun snap(to: Float) {
            value = to
            target = to
            velocity = 0f
        }

        fun step(dt0: Float) {
            var dt = dt0
            while (dt > 0f) {
                val step = min(dt, 0.004f)
                val v = velocity + (
                    (-stiffness * (value - target) - (friction * velocity)) * step
                    )
                velocity = v
                value += v * step
                dt -= step
            }
        }

        fun settled(): Boolean {
            val limit = max(1f, abs(target))
            val done = abs(value - target) < 0.002f * limit &&
                abs(velocity) < limit * 0.02f
            if (done) {
                snap(target)
            }
            return done
        }
    }

    companion object {
        private const val HIDE_DELAY_NS = 140_000_000L
        private const val OPEN_DELAY_NS = 160_000_000L
        private const val REST_AFTER_OPEN_NS = 450_000_000L
        private const val EXPANDED_REST_AFTER_OPEN_NS = 650_000_000L
        private const val SHAKE_NS = 650_000_000L
        private val GLYPH = Color.rgb(240, 240, 240)
        private val RING_GLOW = Color.rgb(40, 180, 210)
        private val RING_CORE = Color.rgb(120, 228, 245)
        private val COLOR_BADGE_BG = Color.rgb(22, 23, 27)
        private val COLOR_TEAL = Color.rgb(56, 189, 248)
        private val COLOR_TEAL_BRIGHT = Color.rgb(165, 243, 252)
        private val COLOR_TEAL_DIM = Color.argb(60, 56, 189, 248)
        private val COLOR_GREEN = Color.rgb(48, 209, 88)
        private val COLOR_RED = Color.rgb(255, 69, 58)
        private val COLOR_BAR_TRACK = Color.rgb(44, 44, 48)
    }
}
