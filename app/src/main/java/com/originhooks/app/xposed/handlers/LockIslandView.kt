package com.originhooks.app.xposed.handlers

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lock screen island overlay, ported from ZeroXWare LockIslandView.kt.
 *
 * Draws a morphing black capsule at the camera cutout with spring animations:
 * - LOCKED: compact capsule with a lock glyph,
 * - SCANNING: wider capsule with lock + rotating face-scan ring,
 * - FAILED: shakes the lock for a moment,
 * - UNLOCKED: ring settles and the capsule opens/collapses away,
 * - HIDDEN: shrinks and notifies onHidden when settled.
 */
class LockIslandView(context: Context, private val anchor: Anchor) : View(context) {
    enum class Mode { HIDDEN, LOCKED, SCANNING, FAILED, UNLOCKED }

    data class Anchor(val cx: Float, val cy: Float, val hole: Float, val unit: Float)

    private val u: Float = anchor.unit
    private val restWidth = 112f * u
    private val restHeight = 32f * u
    private val bigWidth = 156f * u
    private val bigHeight = 42f * u
    private val topY = anchor.cy - (restHeight / 2f)

    private val widthSpring = Spring(anchor.hole, 320f, 0.74f)
    private val heightSpring = Spring(anchor.hole, 320f, 0.74f)
    private val growSpring = Spring(0f, 320f, 0.74f)
    private val contentSpring = Spring(0f, 520f, 1.0f)
    private val ringSpring = Spring(0f, 420f, 1.0f)
    private val settleSpring = Spring(0f, 260f, 0.9f)
    private val openSpring = Spring(0f, 300f, 0.78f)
    private val springs = arrayOf(
        widthSpring,
        heightSpring,
        growSpring,
        contentSpring,
        ringSpring,
        settleSpring,
        openSpring,
    )
    private val started = System.nanoTime()

    private val blob = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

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

    fun show(newMode: Mode) {
        if (mode == Mode.HIDDEN && newMode != Mode.HIDDEN &&
            widthSpring.value <= anchor.hole + 1f
        ) {
            reset()
        }
        val previous = mode
        mode = newMode
        val now = System.nanoTime()
        if (newMode == Mode.FAILED && previous != Mode.FAILED) {
            shakeStart = now
        }
        if (newMode == Mode.HIDDEN && previous != Mode.HIDDEN) {
            hideAt = HIDE_DELAY_NS + now
        }
        if (newMode == Mode.UNLOCKED && previous != Mode.UNLOCKED) {
            val start = now +
                if (ringSpring.value <= 0.3f || settleSpring.value >= 0.9f) 0L else OPEN_DELAY_NS
            openAt = start
            restAt = start + REST_AFTER_OPEN_NS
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
        shakeStart = 0L
        openAt = 0L
        hideAt = 0L
        restAt = 0L
        lastFrame = 0L
        running = false
        invalidate()
    }

    private fun retarget() {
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
        kick()
    }

    private fun kick() {
        if (running) return
        running = true
        lastFrame = 0L
        postInvalidateOnAnimation()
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
        if (mode == Mode.UNLOCKED && now >= restAt && growSpring.target != 0f) {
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
        val ringActive = ringSpring.value > 0.01f && settleSpring.value < 0.999f
        val holding = (mode == Mode.UNLOCKED &&
            (openSpring.target < 1f || growSpring.target != 0f)) ||
            (mode == Mode.HIDDEN && now < hideAt)
        var animating = shaking || ringActive || holding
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
        val cx = anchor.cx - (w / 2f)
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
            val shake = if (shaking) {
                val t = (now - shakeStart) / 1.0e9f
                (4f * u) * sin(t * 31.41592653589793).toFloat() * exp(-t / 0.25).toFloat()
            } else 0f
            val lockX = cx + offset + shake
            drawLock(canvas, lockX, centerY, ((7f * grow) + 10f) * u * scale, contentAlpha)

            val ringValue = ringSpring.value.coerceIn(0f, 1f)
            val ringAlpha = contentAlpha * ringValue
            if (ringAlpha > 0.01f) {
                drawRing(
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
        if (animating) {
            postInvalidateOnAnimation()
        }
    }

    private fun drawLock(canvas: Canvas, x: Float, y: Float, size: Float, alpha: Float) {
        val bodyWidth = 0.91f * size
        val centerY = y + (size / 2f)
        val bodyTop = centerY - (0.55f * size)
        val shackleRadius = 0.24f * size
        val openValue = openSpring.value
        val cosOpen = cos(openValue.coerceIn(0f, 1.08f).toDouble() * Math.PI).toFloat()
        val left = x + shackleRadius
        val shackleTop = (bodyTop - (0.15f * size)) - ((0.16f * size) * openValue)
        val lineEndY = (0.08f * size) + bodyTop

        stroke.color = GLYPH
        val a = (255f * alpha).toInt()
        stroke.alpha = a
        stroke.strokeWidth = 0.145f * size
        path.reset()
        path.moveTo(left, lineEndY)
        path.lineTo(left, shackleTop)
        for (i in 1 until 15) {
            val angle = (i * Math.PI.toFloat()) / 14f
            path.lineTo(
                (((x + (cos(angle) * shackleRadius)) - left) * cosOpen) + left,
                shackleTop - (sin(angle) * shackleRadius),
            )
        }
        val rightEnd = left + (((x - shackleRadius) - left) * cosOpen)
        val corner = 0.12f * size
        path.lineTo(
            rightEnd,
            lineEndY + (((shackleTop + corner) - lineEndY) * openValue.coerceIn(0f, 1f)),
        )
        canvas.drawPath(path, stroke)

        fill.color = GLYPH
        fill.alpha = a
        val halfWidth = bodyWidth / 2f
        canvas.drawRoundRect(x - halfWidth, bodyTop, x + halfWidth, centerY, corner, corner, fill)
    }

    private fun drawRing(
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
        private const val SHAKE_NS = 650_000_000L
        private val GLYPH = Color.rgb(240, 240, 240)
        private val RING_GLOW = Color.rgb(40, 180, 210)
        private val RING_CORE = Color.rgb(120, 228, 245)
    }
}
