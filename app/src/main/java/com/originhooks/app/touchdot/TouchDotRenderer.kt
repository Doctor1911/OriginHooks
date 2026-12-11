package com.originhooks.app.touchdot

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import java.io.ByteArrayOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

object TouchDotRenderer {

    fun createPresetBitmap(presetId: Int, sizePx: Int, color: Int): Bitmap? = when (presetId) {
        TouchDotConfig.PRESET_NEON -> createNeonRing(sizePx, color)
        TouchDotConfig.PRESET_ORB -> createGlowOrb(sizePx, color)
        TouchDotConfig.PRESET_STAR -> createStar(sizePx, color)
        TouchDotConfig.PRESET_HEART -> createHeart(sizePx, color)
        TouchDotConfig.PRESET_CROSSHAIR -> createCrosshair(sizePx, color)
        else -> null
    }

    fun encodePng(bitmap: Bitmap): ByteArray {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        return out.toByteArray()
    }

    fun createNeonRing(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF

        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, half,
                intArrayOf(rgb, (0x99 shl 24) or rgb, rgb),
                floatArrayOf(0.4f, 0.76f, 1.0f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(half, half, half, glowPaint)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.11f
            this.color = (0xFF shl 24) or rgb
        }
        canvas.drawCircle(half, half, f * 0.42f * 0.84f, ringPaint)

        val centerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFFFFFFFF.toInt()
        }
        canvas.drawCircle(half, half, f * 0.11f, centerPaint)
        return bmp
    }

    fun createGlowOrb(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val rgb = color and 0x00FFFFFF
        val radius = f * 0.48f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                half, half, radius,
                intArrayOf(0xFFFFFFFF.toInt(), (0xFF shl 24) or rgb, (0x66 shl 24) or rgb, rgb),
                floatArrayOf(0f, 0.35f, 0.7f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(half, half, radius, paint)
        return bmp
    }

    fun createStar(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val outerR = f * 0.46f
        val innerR = f * 0.21f
        val path = Path()
        for (i in 0 until 10) {
            val rad = Math.toRadians((i * 36 - 90).toDouble())
            val r = if (i % 2 == 0) outerR else innerR
            val x = (half + cos(rad) * r).toFloat()
            val y = (half + sin(rad) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = (0xFF shl 24) or (color and 0x00FFFFFF)
        }
        canvas.drawPath(path, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.045f
            this.color = 0xFFFFFFFF.toInt()
        }
        canvas.drawPath(path, stroke)
        return bmp
    }

    fun createHeart(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f * 0.5f
        val path = Path().apply {
            moveTo(half, f * 0.86f)
            cubicTo(f * 0.1f, f * 0.58f, f * 0.05f, f * 0.24f, f * 0.28f, f * 0.16f)
            cubicTo(f * 0.4f, f * 0.12f, half, f * 0.22f, half, f * 0.32f)
            cubicTo(half, f * 0.22f, f * 0.6f, f * 0.12f, f * 0.72f, f * 0.16f)
            cubicTo(f * 0.95f, f * 0.24f, f * 0.9f, f * 0.58f, half, f * 0.86f)
            close()
        }
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = (0xFF shl 24) or (color and 0x00FFFFFF)
        }
        canvas.drawPath(path, fill)
        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = f * 0.045f
            this.color = 0xFFFFFFFF.toInt()
        }
        canvas.drawPath(path, stroke)
        return bmp
    }

    fun createCrosshair(size: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val f = size.toFloat()
        val half = f / 2f
        val r = f * 0.33f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = (0xFF shl 24) or (color and 0x00FFFFFF)
            style = Paint.Style.STROKE
            strokeWidth = f * 0.065f
            strokeCap = Paint.Cap.ROUND
        }
        canvas.drawCircle(half, half, r, paint)
        val edge = f * 0.06f
        val gap = r * 0.52f
        canvas.drawLine(half, edge, half, half - gap, paint)
        canvas.drawLine(half, half + gap, half, f - edge, paint)
        canvas.drawLine(edge, half, half - gap, half, paint)
        canvas.drawLine(half + gap, half, f - edge, half, paint)
        val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0xFFFFFFFF.toInt()
        }
        canvas.drawCircle(half, half, f * 0.075f, dot)
        return bmp
    }

    fun applyEffects(
        source: Bitmap?,
        targetSizePx: Int,
        config: TouchDotConfig,
    ): Bitmap? {
        if (source == null || source.isRecycled || targetSizePx <= 0) return null
        val cleaned = if (config.removeBg) {
            TouchDotBgRemover.removeBackground(source, config.bgTolerance, config.bgExtraSeeds) ?: source
        } else {
            source
        }
        val w = cleaned.width
        val h = cleaned.height
        if (w <= 0 || h <= 0) return null

        val f = targetSizePx.toFloat()
        val scale = min(f / w, f / h) * config.cropScale.coerceIn(0.25f, 5.0f)
        val out = Bitmap.createBitmap(targetSizePx, targetSizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)

        if (config.circleCrop) {
            val clip = Path().apply { addCircle(f / 2f, f / 2f, f / 2f, Path.Direction.CW) }
            canvas.clipPath(clip)
        }

        val matrix = Matrix().apply {
            postTranslate(-w / 2f, -h / 2f)
            postScale(scale, scale)
            postTranslate(f / 2f + config.cropOffsetX * f, f / 2f + config.cropOffsetY * f)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            alpha = ((config.alpha * 255) / 100).coerceIn(0, 255)
            if (config.tintEnabled && config.isCustomMedia) {
                colorFilter = PorterDuffColorFilter(
                    (config.dotColor and 0x00FFFFFF) or (0xFF shl 24),
                    PorterDuff.Mode.SRC_ATOP,
                )
            }
        }
        canvas.drawBitmap(cleaned, matrix, paint)
        if (cleaned !== source && !cleaned.isRecycled) {
            cleaned.recycle()
        }
        return out
    }
}
