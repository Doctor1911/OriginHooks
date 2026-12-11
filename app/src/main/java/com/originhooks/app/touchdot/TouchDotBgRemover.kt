package com.originhooks.app.touchdot

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Flood-fill background remover supporting dominant border color detection,
 * user-tapped interior seeds (normalized x,y pairs separated by ';'), and edge feathering.
 */
object TouchDotBgRemover {

    fun removeBackground(src: Bitmap?, tolerance: Int, extraSeeds: String?): Bitmap? {
        if (src == null || src.isRecycled) return null
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return null

        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)

        // 1. Sample dominant border color using 4-bit RGB histogram buckets
        val counts = HashMap<Int, Int>()
        val sums = HashMap<Int, LongArray>()
        fun sample(px: Int) {
            if (Color.alpha(px) < 24) return
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val bucket = ((r shr 4) shl 8) or ((g shr 4) shl 4) or (b shr 4)
            counts[bucket] = (counts[bucket] ?: 0) + 1
            val s = sums.getOrPut(bucket) { LongArray(3) }
            s[0] += r.toLong()
            s[1] += g.toLong()
            s[2] += b.toLong()
        }
        for (x in 0 until w) {
            sample(pixels[x])
            sample(pixels[(h - 1) * w + x])
        }
        for (y in 1 until h - 1) {
            sample(pixels[y * w])
            sample(pixels[y * w + (w - 1)])
        }

        var bgR = 255
        var bgG = 255
        var bgB = 255
        var bestCount = 0
        for ((bucket, cnt) in counts) {
            if (cnt > bestCount) {
                bestCount = cnt
                val s = sums[bucket]!!
                bgR = clampByte((s[0] / cnt).toInt())
                bgG = clampByte((s[1] / cnt).toInt())
                bgB = clampByte((s[2] / cnt).toInt())
            }
        }

        val tol = max(5, min(110, tolerance)).toFloat()
        val visited = BooleanArray(w * h)
        val queue = IntArray(w * h)
        var tail = 0

        fun tryEnqueue(idx: Int, refR: Int, refG: Int, refB: Int): Boolean {
            if (visited[idx]) return false
            val px = pixels[idx]
            val a = Color.alpha(px)
            if (a < 24 || colorDist(Color.red(px), Color.green(px), Color.blue(px), refR, refG, refB) <= tol) {
                visited[idx] = true
                queue[tail++] = idx
                return true
            }
            return false
        }

        // 2. Seed from all 4 borders
        if (bestCount > 0) {
            for (x in 0 until w) {
                tryEnqueue(x, bgR, bgG, bgB)
                tryEnqueue((h - 1) * w + x, bgR, bgG, bgB)
            }
            for (y in 1 until h - 1) {
                tryEnqueue(y * w, bgR, bgG, bgB)
                tryEnqueue(y * w + (w - 1), bgR, bgG, bgB)
            }
            runBfs(pixels, visited, queue, 0, tail, w, h, bgR, bgG, bgB, tol)
        }

        // 3. Seed from user-tapped interior regions (format: "0.25,0.40;0.75,0.50")
        val seeds = parseSeeds(extraSeeds)
        var sIdx = 0
        while (sIdx + 1 < seeds.size) {
            val sx = clamp((seeds[sIdx] * (w - 1)).roundToInt(), 0, w - 1)
            val sy = clamp((seeds[sIdx + 1] * (h - 1)).roundToInt(), 0, h - 1)
            val idx = sy * w + sx
            if (!visited[idx]) {
                val px = pixels[idx]
                val sr = Color.red(px)
                val sg = Color.green(px)
                val sb = Color.blue(px)
                visited[idx] = true
                queue[0] = idx
                runBfs(pixels, visited, queue, 0, 1, w, h, sr, sg, sb, tol)
            }
            sIdx += 2
        }

        // 4. Clear background pixels & apply soft 1px anti-alias feathering on foreground edges
        val softLimit = tol * 1.45f
        for (i in pixels.indices) {
            if (visited[i]) {
                pixels[i] = 0
            }
        }
        if (bestCount > 0) {
            for (y in 1 until h - 1) {
                val row = y * w
                for (x in 1 until w - 1) {
                    val i = row + x
                    if (visited[i]) continue
                    if (visited[i - 1] || visited[i + 1] || visited[i - w] || visited[i + w]) {
                        val px = pixels[i]
                        val a = Color.alpha(px)
                        if (a > 0) {
                            val d = colorDist(Color.red(px), Color.green(px), Color.blue(px), bgR, bgG, bgB)
                            if (d < softLimit) {
                                val factor = ((d - tol * 0.6f) / (softLimit - tol * 0.6f)).coerceIn(0f, 1f)
                                val newA = (a * factor).roundToInt().coerceIn(0, 255)
                                pixels[i] = (newA shl 24) or (px and 0x00FFFFFF)
                            }
                        }
                    }
                }
            }
        }

        return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    }

    private fun runBfs(
        pixels: IntArray,
        visited: BooleanArray,
        queue: IntArray,
        startHead: Int,
        startTail: Int,
        w: Int,
        h: Int,
        refR: Int,
        refG: Int,
        refB: Int,
        tol: Float,
    ) {
        var head = startHead
        var tail = startTail
        while (head < tail) {
            val idx = queue[head++]
            val x = idx % w
            val y = idx / w
            if (x > 0) tail = visit(pixels, visited, queue, tail, idx - 1, refR, refG, refB, tol)
            if (x + 1 < w) tail = visit(pixels, visited, queue, tail, idx + 1, refR, refG, refB, tol)
            if (y > 0) tail = visit(pixels, visited, queue, tail, idx - w, refR, refG, refB, tol)
            if (y + 1 < h) tail = visit(pixels, visited, queue, tail, idx + w, refR, refG, refB, tol)
        }
    }

    private fun visit(
        pixels: IntArray,
        visited: BooleanArray,
        queue: IntArray,
        tail: Int,
        idx: Int,
        refR: Int,
        refG: Int,
        refB: Int,
        tol: Float,
    ): Int {
        if (visited[idx]) return tail
        val px = pixels[idx]
        if (Color.alpha(px) < 24 || colorDist(Color.red(px), Color.green(px), Color.blue(px), refR, refG, refB) <= tol) {
            visited[idx] = true
            queue[tail] = idx
            return tail + 1
        }
        return tail
    }

    private fun colorDist(r1: Int, g1: Int, b1: Int, r2: Int, g2: Int, b2: Int): Float {
        val dr = (r1 - r2).toFloat()
        val dg = (g1 - g2).toFloat()
        val db = (b1 - b2).toFloat()
        return sqrt(0.30f * dr * dr + 0.59f * dg * dg + 0.11f * db * db)
    }

    private fun clampByte(v: Int): Int = v.coerceIn(0, 255)
    private fun clamp(v: Int, lo: Int, hi: Int): Int = v.coerceIn(lo, hi)

    fun parseSeeds(raw: String?): FloatArray {
        if (raw.isNullOrBlank()) return FloatArray(0)
        val parts = raw.split(';')
        val out = FloatArray(parts.size * 2)
        var count = 0
        for (part in parts) {
            val xy = part.split(',')
            if (xy.size == 2) {
                val x = xy[0].trim().toFloatOrNull()
                val y = xy[1].trim().toFloatOrNull()
                if (x != null && y != null) {
                    out[count++] = x
                    out[count++] = y
                }
            }
        }
        return out.copyOf(count)
    }
}
