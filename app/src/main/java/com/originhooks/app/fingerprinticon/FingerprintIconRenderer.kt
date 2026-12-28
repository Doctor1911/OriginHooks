package com.originhooks.app.fingerprinticon

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import com.originhooks.app.touchdot.TouchDotBgRemover
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object FingerprintIconRenderer {

    fun createPresetBitmap(presetId: Int, sizePx: Int, color: Int): Bitmap? = when (presetId) {
        FingerprintIconConfig.PRESET_CYBER_RING -> createCyberRing(sizePx, color)
        FingerprintIconConfig.PRESET_BIOMETRIC_CORE -> createBiometricCore(sizePx, color)
        FingerprintIconConfig.PRESET_ENERGY_ORB -> createEnergyOrb(sizePx, color)
        FingerprintIconConfig.PRESET_STAR_HALO -> createStarHalo(sizePx, color)
        FingerprintIconConfig.PRESET_HEART_GLOW -> createHeartGlow(sizePx, color)
        FingerprintIconConfig.PRESET_HEX_SHIELD -> createHexShield(sizePx, color)
        else -> null
    }

    fun encodePng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    private fun createCyberRing(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF
        val solid = (0xFF shl 24) or rgb

        val halo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, half,
                intArrayOf(rgb, (0x66 shl 24) or rgb, rgb),
                floatArrayOf(0.42f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(half, half, half, halo)

        val outerArc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.055f
            strokeCap = Paint.Cap.ROUND
            this.color = solid
        }
        val outerBounds = RectF(f * 0.12f, f * 0.12f, f * 0.88f, f * 0.88f)
        for (deg in 0 until 360 step 90) {
            canvas.drawArc(outerBounds, deg + 14f, 62f, false, outerArc)
        }

        val innerRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.035f
            this.color = (0xCC shl 24) or 0xFFFFFF
        }
        canvas.drawCircle(half, half, f * 0.27f, innerRing)

        val core = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, f * 0.17f,
                intArrayOf(0xFFFFFFFF.toInt(), solid, rgb),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(half, half, f * 0.17f, core)
        return bmp
    }

    private fun createBiometricCore(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF
        val solid = (0xFF shl 24) or rgb

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeWidth = f * 0.048f
            this.color = solid
        }

        val radii = floatArrayOf(0.41f, 0.31f, 0.21f, 0.11f)
        val arcs = arrayOf(
            floatArrayOf(-145f, 110f, 15f, 125f),
            floatArrayOf(-170f, 155f, 25f, 110f),
            floatArrayOf(-120f, 210f, 115f, 70f),
            floatArrayOf(-90f, 270f),
        )
        for (i in radii.indices) {
            val r = f * radii[i]
            val rect = RectF(half - r, half - r, half + r, half + r)
            val spec = arcs[i]
            paint.alpha = if (i == 0) 215 else 255
            var k = 0
            while (k + 1 < spec.size) {
                canvas.drawArc(rect, spec[k], spec[k + 1], false, paint)
                k += 2
            }
        }
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFFFFFFF.toInt() }
        canvas.drawCircle(half, half, f * 0.036f, dot)
        return bmp
    }

    private fun createEnergyOrb(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF
        val solid = (0xFF shl 24) or rgb

        val orb = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, f * 0.44f,
                intArrayOf(0xFFFFFFFF.toInt(), solid, (0x55 shl 24) or rgb, rgb),
                floatArrayOf(0f, 0.32f, 0.68f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(half, half, f * 0.44f, orb)

        val orbit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.034f
            this.color = 0xE6FFFFFF.toInt()
        }
        val oval = RectF(f * 0.08f, f * 0.31f, f * 0.92f, f * 0.69f)
        canvas.save()
        canvas.rotate(32f, half, half)
        canvas.drawOval(oval, orbit)
        canvas.restore()
        canvas.save()
        canvas.rotate(-32f, half, half)
        canvas.drawOval(oval, orbit)
        canvas.restore()
        return bmp
    }

    private fun createStarHalo(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF
        val solid = (0xFF shl 24) or rgb

        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.035f
            this.color = (0xBB shl 24) or rgb
        }
        canvas.drawCircle(half, half, f * 0.40f, ring)

        val outerR = f * 0.43f
        val innerR = f * 0.13f
        val path = Path()
        for (i in 0 until 8) {
            val rad = Math.toRadians((i * 45 - 90).toDouble())
            val r = if (i % 2 == 0) outerR else innerR
            val x = (half + cos(rad) * r).toFloat()
            val y = (half + sin(rad) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, outerR,
                intArrayOf(0xFFFFFFFF.toInt(), solid),
                floatArrayOf(0.15f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(path, fill)
        return bmp
    }

    private fun createHeartGlow(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f * 0.5f
        val rgb = color and 0x00FFFFFF
        val solid = (0xFF shl 24) or rgb

        val path = Path().apply {
            moveTo(half, f * 0.85f)
            cubicTo(f * 0.12f, f * 0.58f, f * 0.07f, f * 0.26f, f * 0.29f, f * 0.17f)
            cubicTo(f * 0.41f, f * 0.13f, half, f * 0.23f, half, f * 0.33f)
            cubicTo(half, f * 0.23f, f * 0.59f, f * 0.13f, f * 0.71f, f * 0.17f)
            cubicTo(f * 0.93f, f * 0.26f, f * 0.88f, f * 0.58f, half, f * 0.85f)
            close()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, f * 0.42f, f * 0.44f,
                intArrayOf(0xFFFFFFFF.toInt(), solid, (0xCC shl 24) or rgb),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(path, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.04f
            this.color = 0xE6FFFFFF.toInt()
        }
        canvas.drawPath(path, stroke)
        return bmp
    }

    private fun createHexShield(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF
        val solid = (0xFF shl 24) or rgb

        val outerHex = buildPolygonPath(half, half, f * 0.43f, 6, -90f)
        val innerHex = buildPolygonPath(half, half, f * 0.27f, 6, -90f)

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = (0x33 shl 24) or rgb
        }
        canvas.drawPath(outerHex, fill)

        val strokeOuter = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.052f
            strokeJoin = Paint.Join.ROUND
            this.color = solid
        }
        canvas.drawPath(outerHex, strokeOuter)

        val strokeInner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.032f
            strokeJoin = Paint.Join.ROUND
            this.color = 0xE6FFFFFF.toInt()
        }
        canvas.drawPath(innerHex, strokeInner)

        val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFFFFFFF.toInt() }
        canvas.drawCircle(half, half, f * 0.075f, core)
        return bmp
    }

    private fun buildPolygonPath(
        cx: Float,
        cy: Float,
        radius: Float,
        sides: Int,
        startAngleDeg: Float,
    ): Path {
        val path = Path()
        for (i in 0 until sides) {
            val rad = Math.toRadians((startAngleDeg + i * (360f / sides)).toDouble())
            val x = (cx + cos(rad) * radius).toFloat()
            val y = (cy + sin(rad) * radius).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        return path
    }

    private fun buildShapePath(shapeMode: Int, left: Float, top: Float, size: Float): Path? {
        val cx = left + size / 2f
        val cy = top + size / 2f
        val r = size / 2f
        return when (shapeMode) {
            FingerprintIconConfig.SHAPE_CIRCLE -> Path().apply {
                addCircle(cx, cy, r, Path.Direction.CW)
            }
            FingerprintIconConfig.SHAPE_SQUIRCLE -> Path().apply {
                val corner = size * 0.27f
                addRoundRect(RectF(left, top, left + size, top + size), corner, corner, Path.Direction.CW)
            }
            FingerprintIconConfig.SHAPE_HEXAGON -> buildPolygonPath(cx, cy, r, 6, -90f)
            FingerprintIconConfig.SHAPE_DIAMOND -> buildPolygonPath(cx, cy, r, 4, -90f)
            else -> null
        }
    }

    /**
     * Renders the final ARGB_8888 icon bitmap with optional background removal, shape clipping,
     * zoom/pan/rotation/flip, color tint, border, outer halo glow, dark glass backdrop,
     * and separate Lockscreen / AOD brightness & monochrome modes.
     */
    fun applyEffects(
        source: Bitmap?,
        iconSizePx: Int,
        density: Float,
        config: FingerprintIconConfig,
        forAod: Boolean = false,
    ): Bitmap? {
        if (source == null || source.isRecycled || iconSizePx <= 0) return null

        val cleaned = if (config.isCustomMedia && config.removeBg) {
            TouchDotBgRemover.removeBackground(source, config.bgTolerance, config.bgExtraSeeds) ?: source
        } else {
            source
        }
        val srcW = cleaned.width
        val srcH = cleaned.height
        if (srcW <= 0 || srcH <= 0) return null

        val borderPx = if (config.borderEnabled) {
            (config.borderWidthDp.coerceIn(1, 8) * density).coerceAtMost(iconSizePx * 0.14f)
        } else {
            0f
        }
        val glowPad = if (config.glowEnabled) {
            (iconSizePx * 0.22f).roundToInt().coerceAtLeast(8)
        } else {
            0
        }
        val borderPad = if (config.borderEnabled) {
            (borderPx / 2f).roundToInt().coerceAtLeast(2)
        } else {
            0
        }
        val pad = maxOf(glowPad, borderPad)
        val rawCanvasSize = iconSizePx + pad * 2
        val canvasSize = if (rawCanvasSize % 2 == 0) rawCanvasSize else rawCanvasSize + 1
        val iconLeft = (canvasSize - iconSizePx) / 2f
        val iconTop = (canvasSize - iconSizePx) / 2f
        val iconF = iconSizePx.toFloat()
        val cx = canvasSize / 2f
        val cy = canvasSize / 2f

        val layerBmp = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(layerBmp)

        // 1. Outer Glow Halo
        if (config.glowEnabled) {
            val intensity = config.glowIntensity.coerceIn(10, 100) / 100f
            val glowColor = if (forAod && config.aodMode == FingerprintIconConfig.AOD_GRAYSCALE) {
                0xFFFFFFFF.toInt()
            } else if (forAod && config.aodTintEnabled) {
                config.aodTintColor
            } else {
                config.glowColor
            }
            val rgb = glowColor and 0x00FFFFFF
            val peakAlpha = (intensity * 210f).roundToInt().coerceIn(0, 255)
            val midAlpha = (intensity * 100f).roundToInt().coerceIn(0, 255)
            val glowRadius = canvasSize / 2f
            val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    cx, cy, glowRadius,
                    intArrayOf(
                        (peakAlpha shl 24) or rgb,
                        (midAlpha shl 24) or rgb,
                        rgb,
                    ),
                    floatArrayOf(0.45f, 0.74f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawCircle(cx, cy, glowRadius, glowPaint)
        }

        val clipPath = buildShapePath(config.shapeMode, iconLeft, iconTop, iconF)

        // 2. Dark Glass Backdrop (helps icon pop over bright/busy wallpapers)
        if (config.backdropEnabled) {
            val bgAlpha = ((config.backdropAlpha.coerceIn(10, 90) * 255) / 100).coerceIn(0, 255)
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = (bgAlpha shl 24)
            }
            if (clipPath != null) {
                canvas.drawPath(clipPath, bgPaint)
            } else {
                canvas.drawCircle(cx, cy, iconF / 2f, bgPaint)
            }
        }

        // 3. Main Image / Preset Content
        canvas.save()
        if (clipPath != null) {
            canvas.clipPath(clipPath)
        }
        val fitScale = min(iconF / srcW, iconF / srcH) * config.cropScale.coerceIn(0.4f, 3.0f)
        val matrix = Matrix().apply {
            postTranslate(-srcW / 2f, -srcH / 2f)
            if (config.flipHorizontal) {
                postScale(-1f, 1f)
            }
            if (config.rotationDeg != 0) {
                postRotate(config.rotationDeg.toFloat())
            }
            postScale(fitScale, fitScale)
            postTranslate(
                cx + config.cropOffsetX.coerceIn(-0.5f, 0.5f) * iconF,
                cy + config.cropOffsetY.coerceIn(-0.5f, 0.5f) * iconF,
            )
        }

        val imgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        when {
            forAod && config.aodMode == FingerprintIconConfig.AOD_GRAYSCALE -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                if (config.aodTintEnabled) {
                    val r = Color.red(config.aodTintColor) / 255f
                    val g = Color.green(config.aodTintColor) / 255f
                    val b = Color.blue(config.aodTintColor) / 255f
                    val tintMat = ColorMatrix(
                        floatArrayOf(
                            r, 0f, 0f, 0f, 0f,
                            0f, g, 0f, 0f, 0f,
                            0f, 0f, b, 0f, 0f,
                            0f, 0f, 0f, 1f, 0f,
                        ),
                    )
                    cm.postConcat(tintMat)
                }
                imgPaint.colorFilter = ColorMatrixColorFilter(cm)
            }
            forAod && config.aodTintEnabled -> {
                imgPaint.colorFilter = PorterDuffColorFilter(
                    (config.aodTintColor and 0x00FFFFFF) or (0xFF shl 24),
                    PorterDuff.Mode.SRC_ATOP,
                )
            }
            config.tintEnabled && config.isCustomMedia -> {
                imgPaint.colorFilter = PorterDuffColorFilter(
                    (config.accentColor and 0x00FFFFFF) or (0xFF shl 24),
                    PorterDuff.Mode.SRC_ATOP,
                )
            }
        }
        canvas.drawBitmap(cleaned, matrix, imgPaint)
        canvas.restore()

        if (cleaned !== source && !cleaned.isRecycled) {
            cleaned.recycle()
        }

        // 4. Optional Frame Border
        if (config.borderEnabled && borderPx > 0f) {
            val borderColor = when {
                forAod && config.aodMode == FingerprintIconConfig.AOD_GRAYSCALE ->
                    if (config.aodTintEnabled) config.aodTintColor else 0xFFFFFFFF.toInt()
                forAod && config.aodTintEnabled -> config.aodTintColor
                else -> config.borderColor
            }
            val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderPx
                strokeJoin = Paint.Join.ROUND
                color = (0xFF shl 24) or (borderColor and 0x00FFFFFF)
            }
            val inset = borderPx / 2f
            val borderPath = buildShapePath(
                if (config.shapeMode == FingerprintIconConfig.SHAPE_ORIGINAL) {
                    FingerprintIconConfig.SHAPE_CIRCLE
                } else {
                    config.shapeMode
                },
                iconLeft + inset,
                iconTop + inset,
                (iconF - borderPx).coerceAtLeast(4f),
            )
            if (borderPath != null) {
                canvas.drawPath(borderPath, strokePaint)
            }
        }

        // 5. Uniform Overall Opacity (Lockscreen vs AOD)
        val alphaPct = if (forAod && config.aodMode != FingerprintIconConfig.AOD_SAME) {
            config.aodAlpha.coerceIn(10, 100)
        } else {
            config.lockscreenAlpha.coerceIn(15, 100)
        }
        if (alphaPct >= 100) {
            return layerBmp
        }

        val finalBmp = Bitmap.createBitmap(canvasSize, canvasSize, Bitmap.Config.ARGB_8888)
        val outCanvas = Canvas(finalBmp)
        val alphaPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = ((alphaPct * 255) / 100).coerceIn(0, 255)
        }
        outCanvas.drawBitmap(layerBmp, 0f, 0f, alphaPaint)
        layerBmp.recycle()
        return finalBmp
    }
}
