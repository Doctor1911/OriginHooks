package com.originhooks.app.xposed.handlers.launcher

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BlendMode
import android.graphics.BlendModeColorFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.provider.Settings
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Generates an alpha-channel monochrome glyph mask from any [AdaptiveIconDrawable] that does not
 * ship a native Android 13 `<monochrome>` layer, using 5-cluster k-means background plate separation
 * with luminance-threshold fallback.
 *
 * Ported from OriginCeiler (@unvoid).
 */
internal class AospMonochromeDrawable(
    icon: AdaptiveIconDrawable,
    iconBitmapSize: Int,
) : Drawable() {

    private val drawPaint = Paint(Paint.FILTER_BITMAP_FLAG).apply { color = Color.WHITE }
    private val source = Rect()
    private val bitmapSize: Int
    private val edgePixelLength: Int
    private val pixels: ByteArray
    private val alphaBitmap: Bitmap

    init {
        val extra = AdaptiveIconDrawable.getExtraInsetFraction()
        bitmapSize = (iconBitmapSize * 2f * (1f / (extra * 2f + 1f))).roundToInt().coerceAtLeast(1)
        pixels = ByteArray(bitmapSize * bitmapSize)
        edgePixelLength = ((bitmapSize - iconBitmapSize) * bitmapSize) / 2

        val flat = Bitmap.createBitmap(bitmapSize, bitmapSize, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flat)
        icon.background?.let {
            it.setBounds(0, 0, bitmapSize, bitmapSize)
            it.draw(canvas)
        }
        icon.foreground?.let {
            it.setBounds(0, 0, bitmapSize, bitmapSize)
            it.draw(canvas)
        }

        alphaBitmap = Bitmap.createBitmap(bitmapSize, bitmapSize, Bitmap.Config.ALPHA_8)
        val argb = IntArray(bitmapSize * bitmapSize)
        flat.getPixels(argb, 0, bitmapSize, 0, 0, bitmapSize, bitmapSize)
        val glyph = glyphMask(argb)
        if (glyph != null) {
            System.arraycopy(glyph, 0, pixels, 0, pixels.size)
            alphaBitmap.copyPixelsFromBuffer(ByteBuffer.wrap(pixels))
        } else {
            luminanceMask(flat)
        }
        flat.recycle()
        source.set(0, 0, bitmapSize, bitmapSize)
    }

    fun recycle() {
        if (!alphaBitmap.isRecycled) {
            alphaBitmap.recycle()
        }
    }

    private fun glyphMask(argb: IntArray): ByteArray? {
        val s = bitmapSize
        val visible = visibleArea()
        val shape = BooleanArray(argb.size) { i -> visible[i] && Color.alpha(argb[i]) > 128 }
        var minX = s
        var minY = s
        var maxX = -1
        var maxY = -1
        var count = 0
        for (i in shape.indices) {
            if (shape[i]) {
                count++
                val x = i % s
                val y = i / s
                if (x < minX) minX = x
                if (y < minY) minY = y
                if (x > maxX) maxX = x
                if (y > maxY) maxY = y
            }
        }
        if (count < argb.size * 0.01f) return null
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (count < bw * bh * 0.78f || min(bw, bh) < s * 0.4f) {
            return ByteArray(argb.size) { i -> Color.alpha(argb[i]).toByte() }
        }
        return plateGlyph(argb, shape, count)
    }

    private fun visibleArea(): BooleanArray {
        val s = bitmapSize
        val f = s.toFloat()
        val inset = f / 6f + 0.02f * f
        val half = f / 2f
        val r = half - inset
        val corner = 0.45f * r
        val inner = r - corner
        return BooleanArray(s * s) { i ->
            val dx = (abs((i % s + 0.5f) - half) - inner).coerceAtLeast(0f)
            val dy = (abs((i / s + 0.5f) - half) - inner).coerceAtLeast(0f)
            dx <= r && dy <= r && (dx * dx + dy * dy) <= corner * corner
        }
    }

    private fun plateGlyph(argb: IntArray, shape: BooleanArray, shapeCount: Int): ByteArray? {
        val band = edgeBand(shape, (bitmapSize / 32).coerceAtLeast(2))
        val centers = clusterColors(argb, shape) ?: return null
        val counts = IntArray(centers.size)
        var totalBand = 0
        for (i in band.indices) {
            if (band[i]) {
                counts[nearest(argb[i], centers)]++
                totalBand++
            }
        }
        if (totalBand == 0) return null
        val isPlate = BooleanArray(centers.size) { i -> counts[i] >= totalBand * PLATE_SHARE }
        if (isPlate.all { it } || isPlate.none { it }) return null

        val out = ByteArray(argb.size)
        var glyphPixels = 0
        for (i in argb.indices) {
            if (!shape[i]) continue
            var minPlate = Float.MAX_VALUE
            var minFg = Float.MAX_VALUE
            for (c in centers.indices) {
                val d = distance(argb[i], centers[c])
                if (isPlate[c]) minPlate = min(minPlate, d) else minFg = min(minFg, d)
            }
            val score = (((minPlate / (minFg + minPlate + 0.001f)) - 0.38f) / 0.24f).coerceIn(0f, 1f)
            if (score > 0.5f) glyphPixels++
            out[i] = (score * 255f).roundToInt().toByte()
        }
        val ratio = glyphPixels.toFloat() / shapeCount.coerceAtLeast(1)
        return if (ratio in 0.05f..0.62f) out else null
    }

    private fun edgeBand(shape: BooleanArray, radius: Int): BooleanArray {
        val s = bitmapSize
        val horiz = BooleanArray(shape.size)
        for (y in 0 until s) {
            var run = 0
            for (x in 0 until s) {
                val idx = y * s + x
                run = if (shape[idx]) run + 1 else 0
                horiz[idx] = run > radius
            }
            run = 0
            for (x in s - 1 downTo 0) {
                val idx = y * s + x
                run = if (shape[idx]) run + 1 else 0
                if (run <= radius) horiz[idx] = false
            }
        }
        val interior = BooleanArray(shape.size)
        for (x in 0 until s) {
            var run = 0
            for (y in 0 until s) {
                val idx = y * s + x
                run = if (horiz[idx]) run + 1 else 0
                interior[idx] = run > radius
            }
            run = 0
            for (y in s - 1 downTo 0) {
                val idx = y * s + x
                run = if (horiz[idx]) run + 1 else 0
                if (run <= radius) interior[idx] = false
            }
        }
        return BooleanArray(shape.size) { i -> shape[i] && !interior[i] }
    }

    private fun clusterColors(argb: IntArray, shape: BooleanArray): IntArray? {
        val samples = ArrayList<Int>(argb.size / 3)
        var i = 0
        while (i < argb.size) {
            if (shape[i]) samples.add(argb[i])
            i += 3
        }
        if (samples.size < 40) return null

        val centers = IntArray(CLUSTERS)
        centers[0] = samples[samples.size / 2]
        for (k in 1 until CLUSTERS) {
            var bestPixel = samples[0]
            var bestDist = -1f
            for (px in samples) {
                var minD = Float.MAX_VALUE
                for (c in 0 until k) {
                    val d = distance(px, centers[c])
                    if (d < minD) minD = d
                }
                if (minD > bestDist) {
                    bestDist = minD
                    bestPixel = px
                }
            }
            centers[k] = bestPixel
        }

        val sums = Array(CLUSTERS) { LongArray(4) }
        repeat(8) {
            for (arr in sums) arr.fill(0L)
            for (px in samples) {
                val c = nearest(px, centers)
                sums[c][0]++
                sums[c][1] += Color.red(px).toLong()
                sums[c][2] += Color.green(px).toLong()
                sums[c][3] += Color.blue(px).toLong()
            }
            for (c in 0 until CLUSTERS) {
                val cnt = sums[c][0]
                if (cnt > 0L) {
                    centers[c] = Color.rgb(
                        (sums[c][1] / cnt).toInt(),
                        (sums[c][2] / cnt).toInt(),
                        (sums[c][3] / cnt).toInt(),
                    )
                }
            }
        }
        return centers
    }

    private fun nearest(pixel: Int, centers: IntArray): Int {
        var bestIdx = 0
        var bestD = Float.MAX_VALUE
        for (i in centers.indices) {
            val d = distance(pixel, centers[i])
            if (d < bestD) {
                bestD = d
                bestIdx = i
            }
        }
        return bestIdx
    }

    private fun distance(a: Int, b: Int): Float {
        val dr = Color.red(a) - Color.red(b)
        val dg = Color.green(a) - Color.green(b)
        val db = Color.blue(a) - Color.blue(b)
        return sqrt((dr * dr + dg * dg + db * db).toFloat())
    }

    private fun luminanceMask(flat: Bitmap) {
        val tmp = Bitmap.createBitmap(bitmapSize, bitmapSize, Bitmap.Config.ARGB_8888)
        val c = Canvas(tmp)
        c.drawColor(Color.BLACK)
        c.drawBitmap(flat, 0f, 0f, null)

        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            paint.blendMode = BlendMode.SRC
        }
        val cm = ColorMatrix().apply { setSaturation(0f) }
        val arr = cm.array
        arr[15] = 0.3333f
        arr[16] = 0.3333f
        arr[17] = 0.3333f
        arr[18] = 0f
        arr[19] = 0f
        paint.colorFilter = ColorMatrixColorFilter(arr)
        Canvas(alphaBitmap).drawBitmap(tmp, 0f, 0f, paint)
        tmp.recycle()
        normalizeMono()
    }

    private fun normalizeMono() {
        val buf = ByteBuffer.wrap(pixels)
        alphaBitmap.copyPixelsToBuffer(buf)
        var minV = 255
        var maxV = 0
        for (b in pixels) {
            val v = b.toInt() and 0xFF
            if (v < minV) minV = v
            if (v > maxV) maxV = v
        }
        if (minV >= maxV) return
        val span = (maxV - minV).toFloat()
        val edgeCount = edgePixelLength.coerceIn(0, pixels.size / 2)
        var edgeSum = 0
        for (i in 0 until edgeCount) {
            edgeSum += (pixels[i].toInt() and 0xFF) + (pixels[pixels.lastIndex - i].toInt() and 0xFF)
        }
        val avgEdge = if (edgeCount == 0) minV.toFloat() else edgeSum / (edgeCount * 2f)
        val invert = ((avgEdge - minV) / span) > 0.5f
        for (i in pixels.indices) {
            var v = (((pixels[i].toInt() and 0xFF) - minV) * 255f / span).roundToInt().coerceIn(0, 255)
            if (invert) v = 255 - v
            pixels[i] = v.toByte()
        }
        buf.rewind()
        alphaBitmap.copyPixelsFromBuffer(buf)
    }

    override fun draw(canvas: Canvas) {
        canvas.drawBitmap(alphaBitmap, source, bounds, drawPaint)
    }

    override fun setAlpha(alpha: Int) {
        drawPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        drawPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        private const val CLUSTERS = 5
        private const val PLATE_SHARE = 0.1f
    }
}

/**
 * Material You Monet Themed Icons factory for OriginOS Launcher (`com.bbk.launcher2`).
 *
 * Ported from OriginCeiler (@unvoid) to OriginHooks RemotePreferences.
 */
internal object LauncherMonetFactory {

    const val VIVO_DIALER_CLASS = "com.android.dialer.TwelveKeyDialer"

    data class MoodCubeStyle(
        val themed: Boolean,
        val tint: Int,
    )

    fun moodCubeStyle(context: Context): MoodCubeStyle {
        val reflected = runCatching {
            val cls = Class.forName("com.vivo.framework.themeicon.ThemeIconManager")
            val inst = cls.getMethod("getInstance").invoke(null)
            val mode = cls.getMethod("getIconColorMode").invoke(inst) as Int
            if (mode == 0) {
                MoodCubeStyle(false, 0)
            } else {
                val colorMethod = if (mode == 2) "getIconMainColor" else "getSystemPrimaryColor"
                val tint = cls.getMethod(colorMethod).invoke(inst) as Int
                MoodCubeStyle(true, opaqueColor(tint))
            }
        }.getOrNull()
        if (reflected != null) return reflected

        val cr = context.contentResolver
        val mode = runCatching { Settings.System.getInt(cr, "theme_custom_icon_color_mode", 0) }.getOrDefault(0)
        if (mode == 0) return MoodCubeStyle(false, 0)
        val key = if (mode == 2) "theme_custom_main_color" else "theme_custom_primary_color"
        val tint = runCatching { Settings.System.getInt(cr, key, Color.GRAY) }.getOrDefault(Color.GRAY)
        return MoodCubeStyle(true, opaqueColor(tint))
    }

    fun renderMonetLive(
        context: Context,
        drawable: Drawable,
        packageName: String?,
        targetSize: Int,
        scale: Float,
        customColor: Int,
        inverted: Boolean,
        originalBitmap: Bitmap? = null,
    ): Bitmap? = runCatching {
        val size = if (targetSize <= 0) 192 else targetSize
        val resolvedDrawable = googleSystemIcon(context, packageName) ?: drawable
        val adaptive = resolvedDrawable as? AdaptiveIconDrawable
            ?: AdaptiveIconDrawable(ColorDrawable(0), InsetDrawable(resolvedDrawable, 0.18f))
        adaptive.setBounds(0, 0, size, size)

        val nativeMono = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) adaptive.monochrome else null
        val synthesizedMono = if (nativeMono == null) AospMonochromeDrawable(adaptive, size) else null
        val mono: Drawable = nativeMono ?: synthesizedMono!!
        val glyphFit = if (nativeMono != null) 1.0f else 0.92f
        try {
            val fg = getMonetForegroundColor(context, customColor, inverted)
            val bg = getMonetBackgroundColor(context, customColor, inverted)

            mono.colorFilter = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                BlendModeColorFilter(fg, BlendMode.SRC_IN)
            } else {
                @Suppress("DEPRECATION")
                PorterDuffColorFilter(fg, PorterDuff.Mode.SRC_IN)
            }

            // Preserve Vivo's pre-masked icon shape & padding (e.g. Hotseat MorphItemIcon / rounded icons)
            // so we never expand a padded rounded icon into a full-bleed square.
            val shapedOriginal = originalBitmap?.takeIf {
                !it.isRecycled && it.width == size && it.height == size && hasTransparentCorners(it)
            }
            val contentBounds = shapedOriginal?.let { computeOpaqueBounds(it) }

            val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val save = canvas.save()

            val clampedScale = scale.coerceIn(0.65f, 1.18f) * glyphFit
            if (shapedOriginal != null && contentBounds != null) {
                val bw = contentBounds.width().toFloat()
                val bh = contentBounds.height().toFloat()
                val boxSize = min(bw, bh)
                val cx = contentBounds.exactCenterX()
                val cy = contentBounds.exactCenterY()
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
                canvas.drawRect(contentBounds, bgPaint)

                val extra = ((AdaptiveIconDrawable.getExtraInsetFraction() * boxSize * 2f) + boxSize) * clampedScale
                val left = (cx - extra / 2f).roundToInt()
                val top = (cy - extra / 2f).roundToInt()
                val right = (left + extra).roundToInt()
                val bottom = (top + extra).roundToInt()
                mono.setBounds(left, top, right, bottom)
                mono.draw(canvas)
                canvas.restoreToCount(save)

                val maskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                }
                canvas.drawBitmap(shapedOriginal, 0f, 0f, maskPaint)
            } else {
                // OriginOS ships a full-bleed square system config_icon_mask; never draw a sharp
                // edge-to-edge square that overflows over app labels. Match stock OriginOS icon
                // inset (~8.5% each side) and rounded-squircle corner radius (~24%).
                val f = size.toFloat()
                val pad = f * 0.085f
                val iconRect = RectF(pad, pad, f - pad, f - pad)
                val boxSize = iconRect.width()
                val corner = boxSize * 0.24f
                val clipPath = Path().apply {
                    addRoundRect(iconRect, corner, corner, Path.Direction.CW)
                }
                val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
                canvas.drawRoundRect(iconRect, corner, corner, bgPaint)
                canvas.clipPath(clipPath)

                val extra = ((AdaptiveIconDrawable.getExtraInsetFraction() * boxSize * 2f) + boxSize) * clampedScale
                val cx = iconRect.centerX()
                val cy = iconRect.centerY()
                val left = (cx - extra / 2f).roundToInt()
                val top = (cy - extra / 2f).roundToInt()
                val right = (left + extra).roundToInt()
                val bottom = (top + extra).roundToInt()
                mono.setBounds(left, top, right, bottom)
                mono.draw(canvas)
                canvas.restoreToCount(save)
            }
            if (originalBitmap != null && !originalBitmap.isRecycled) {
                out.density = originalBitmap.density
            }
            out
        } finally {
            synthesizedMono?.recycle()
        }
    }.getOrNull()

    private fun hasTransparentCorners(bmp: Bitmap): Boolean {
        val w = bmp.width
        val h = bmp.height
        if (w < 8 || h < 8) return false
        return Color.alpha(bmp.getPixel(0, 0)) < 32 &&
            Color.alpha(bmp.getPixel(w - 1, 0)) < 32 &&
            Color.alpha(bmp.getPixel(0, h - 1)) < 32 &&
            Color.alpha(bmp.getPixel(w - 1, h - 1)) < 32
    }

    private fun computeOpaqueBounds(bmp: Bitmap): Rect? {
        val w = bmp.width
        val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOff = y * w
            for (x in 0 until w) {
                if (Color.alpha(px[rowOff + x]) >= 32) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return null
        val bw = maxX - minX + 1
        val bh = maxY - minY + 1
        if (bw < w / 4 || bh < h / 4) return null
        return Rect(minX, minY, maxX + 1, maxY + 1)
    }

    fun recolorVivoThemeIcon(
        context: Context,
        original: Bitmap,
        customColor: Int,
        inverted: Boolean,
    ): Bitmap? = runCatching {
        if (original.isRecycled || original.width <= 0 || original.height <= 0) return null
        val w = original.width
        val h = original.height
        val total = w * h
        val px = IntArray(total)
        original.getPixels(px, 0, w, 0, 0, w, h)

        val buckets = IntArray(4096)
        var opaqueCount = 0
        for (i in 0 until total) {
            val c = px[i]
            if (Color.alpha(c) >= 224) {
                opaqueCount++
                buckets[colorBucket(c)]++
            }
        }
        if (opaqueCount == 0) return null

        var topBucket = 0
        for (b in 1 until 4096) {
            if (buckets[b] > buckets[topBucket]) topBucket = b
        }
        if (buckets[topBucket].toDouble() / opaqueCount < 0.35) return null

        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var cnt = 0
        for (i in 0 until total) {
            val c = px[i]
            if (Color.alpha(c) >= 224 && colorBucket(c) == topBucket) {
                rSum += Color.red(c)
                gSum += Color.green(c)
                bSum += Color.blue(c)
                cnt++
            }
        }
        if (cnt == 0) return null

        val br = (rSum / cnt).toInt()
        val bgC = (gSum / cnt).toInt()
        val bb = (bSum / cnt).toInt()
        val monetBg = getMonetBackgroundColor(context, customColor, inverted)
        val monetFg = getMonetForegroundColor(context, customColor, inverted)

        for (i in 0 until total) {
            val c = px[i]
            val a = Color.alpha(c)
            if (a == 0) continue
            val dr = Color.red(c) - br
            val dg = Color.green(c) - bgC
            val db = Color.blue(c) - bb
            val t = ((sqrt((dr * dr + dg * dg + db * db).toDouble()) - 10.0) / 42.0).coerceIn(0.0, 1.0)
            px[i] = Color.argb(
                a,
                mixChannel(Color.red(monetBg), Color.red(monetFg), t),
                mixChannel(Color.green(monetBg), Color.green(monetFg), t),
                mixChannel(Color.blue(monetBg), Color.blue(monetFg), t),
            )
        }
        Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).apply {
            density = original.density
        }
    }.getOrNull()

    fun applyMoodTintIfNeeded(
        icon: Bitmap,
        style: MoodCubeStyle,
        customColor: Int,
    ): Bitmap {
        if (!style.themed || customColor != 0) return icon
        return applyMoodTint(icon, style.tint, 0.18f) ?: icon
    }

    private fun applyMoodTint(original: Bitmap, tint: Int, amount: Float): Bitmap? = runCatching {
        if (original.isRecycled || original.width <= 0 || original.height <= 0) return null
        val out = Bitmap.createBitmap(original.width, original.height, Bitmap.Config.ARGB_8888).apply {
            density = original.density
        }
        val canvas = Canvas(out)
        canvas.drawBitmap(original, 0f, 0f, null)
        val overlay = Color.argb(
            (amount.coerceIn(0f, 1f) * 255f).roundToInt(),
            Color.red(tint),
            Color.green(tint),
            Color.blue(tint),
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            canvas.drawColor(overlay, BlendMode.SRC_ATOP)
        } else {
            @Suppress("DEPRECATION")
            canvas.drawColor(overlay, PorterDuff.Mode.SRC_ATOP)
        }
        out
    }.getOrNull()

    fun getMonetBackgroundColor(context: Context, customColor: Int, inverted: Boolean): Int =
        if (inverted) baseForegroundColor(context, customColor) else baseBackgroundColor(context, customColor)

    fun getMonetForegroundColor(context: Context, customColor: Int, inverted: Boolean): Int =
        if (inverted) baseBackgroundColor(context, customColor) else baseForegroundColor(context, customColor)

    private fun baseBackgroundColor(context: Context, customColor: Int): Int {
        val dark = isDarkMode(context)
        if (customColor != 0) {
            val c = opaqueColor(customColor)
            return if (dark) blend(0xFF1C1B1F.toInt(), c, 0.30f) else blend(Color.WHITE, c, 0.24f)
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getColor(
                    if (dark) android.R.color.system_neutral1_900 else android.R.color.system_accent1_100,
                )
            } else {
                if (dark) 0xFF1C1B1F.toInt() else 0xFFE1E2EC.toInt()
            }
        }.getOrDefault(if (dark) 0xFF1C1B1F.toInt() else 0xFFE1E2EC.toInt())
    }

    private fun baseForegroundColor(context: Context, customColor: Int): Int {
        val dark = isDarkMode(context)
        if (customColor != 0) {
            val c = opaqueColor(customColor)
            return if (dark) blend(Color.WHITE, c, 0.38f) else blend(c, Color.BLACK, 0.50f)
        }
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getColor(
                    if (dark) android.R.color.system_accent1_100 else android.R.color.system_neutral2_800,
                )
            } else {
                if (dark) 0xFFE1E2EC.toInt() else 0xFF1C1B1F.toInt()
            }
        }.getOrDefault(if (dark) 0xFFE1E2EC.toInt() else 0xFF1C1B1F.toInt())
    }

    private fun googleSystemIcon(context: Context, packageName: String?): Drawable? {
        val googlePkg = GOOGLE_SYSTEM_MAP[packageName] ?: return null
        return runCatching { context.packageManager.getApplicationIcon(googlePkg) }.getOrNull()
    }

    private fun isDarkMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private fun opaqueColor(color: Int): Int =
        if (Color.alpha(color) == 0) color or (0xFF shl 24) else color

    private fun colorBucket(color: Int): Int =
        ((Color.red(color) / 16) shl 8) or ((Color.green(color) / 16) shl 4) or (Color.blue(color) / 16)

    private fun mixChannel(bg: Int, fg: Int, t: Double): Int =
        (bg + (fg - bg) * t).roundToInt().coerceIn(0, 255)

    private fun blend(a: Int, b: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        val inv = 1f - t
        return Color.rgb(
            (Color.red(a) * inv + Color.red(b) * t).roundToInt(),
            (Color.green(a) * inv + Color.green(b) * t).roundToInt(),
            (Color.blue(a) * inv + Color.blue(b) * t).roundToInt(),
        )
    }

    private val GOOGLE_SYSTEM_MAP = mapOf(
        "com.android.bbkcalculator" to "com.google.android.calculator",
        "com.android.contacts" to "com.google.android.contacts",
        "com.android.mms" to "com.google.android.apps.messaging",
        "com.bbk.calendar" to "com.google.android.calendar",
        "com.android.BBKClock" to "com.google.android.deskclock",
        "com.vivo.health" to "com.fitbit.FitbitMobile",
        "com.android.camera" to "com.google.android.GoogleCamera",
        "com.bbk.appstore" to "com.android.vending",
        VIVO_DIALER_CLASS to "com.google.android.dialer",
        "com.vivo.gallery" to "com.google.android.apps.photos",
        "com.vivo.email" to "com.google.android.gm",
        "com.android.bbksoundrecorder" to "com.google.android.apps.recorder",
    )
}
