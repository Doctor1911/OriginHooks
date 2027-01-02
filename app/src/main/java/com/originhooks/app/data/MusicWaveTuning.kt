package com.originhooks.app.data

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Shared configuration helpers for the Origin Island music visualizer.
 *
 * The bar count and per-bar center frequencies are stored as user preferences and read in
 * com.vivo.systemuiplugin, so the pure maths lives here instead of inside the Xposed handler.
 */
object MusicWaveTuning {
    const val MIN_BARS = 1
    const val MAX_BARS = 12
    const val DEFAULT_BARS = 5
    const val MIN_FREQ_HZ = 40
    const val MAX_FREQ_HZ = 16000

    // Visualizer shape styles (persisted as an int preference).
    const val STYLE_BARS = 0
    const val STYLE_LINE = 1
    const val STYLE_CIRCLE = 2
    const val STYLE_DOTS = 3
    const val STYLE_COUNT = 4

    fun sanitizeStyle(style: Int): Int = style.coerceIn(0, STYLE_COUNT - 1)

    // Sensitivity is stored as a percentage and scales the displayed levels.
    const val MIN_SENSITIVITY_PCT = 10
    const val MAX_SENSITIVITY_PCT = 300
    const val DEFAULT_SENSITIVITY_PCT = 100

    fun sanitizeSensitivity(percent: Int): Int =
        percent.coerceIn(MIN_SENSITIVITY_PCT, MAX_SENSITIVITY_PCT)

    // Bar response delay in ms: 0 = bars follow the sound instantly (both attack and
    // release), larger values smooth both with an exponential time constant of that size.
    const val MIN_DELAY_MS = 0
    const val MAX_DELAY_MS = 1000
    const val DEFAULT_DELAY_MS = 0

    fun sanitizeDelayMs(ms: Int): Int = ms.coerceIn(MIN_DELAY_MS, MAX_DELAY_MS)

    // Minimum HSL lightness (percent) enforced for Auto bar colors: dark album art
    // otherwise yields near-black bars that vanish on the black island. 0 disables.
    const val MIN_BRIGHTNESS_PCT = 0
    const val MAX_BRIGHTNESS_PCT = 80
    const val DEFAULT_BRIGHTNESS_PCT = 45

    fun sanitizeMinBrightnessPct(percent: Int): Int =
        percent.coerceIn(MIN_BRIGHTNESS_PCT, MAX_BRIGHTNESS_PCT)

    /** Default spectrum bounds (same as the original 5-band visualizer). */
    const val DEFAULT_MIN_HZ = 45f
    const val DEFAULT_MAX_HZ = 14000f

    fun sanitizeBarCount(count: Int): Int = count.coerceIn(MIN_BARS, MAX_BARS)

    fun sanitizeFrequency(hz: Int): Int = hz.coerceIn(MIN_FREQ_HZ, MAX_FREQ_HZ)

    /**
     * Geometric centers of [count] equal log-frequency bands spanning the original 45–14000 Hz
     * range. With the default count of 5 these reproduce the previous 5-band response.
     */
    fun defaultFrequencies(count: Int): IntArray {
        val n = sanitizeBarCount(count)
        val ratio = DEFAULT_MAX_HZ / DEFAULT_MIN_HZ
        return IntArray(n) { i ->
            val center = DEFAULT_MIN_HZ * ratio.toDouble().pow((i + 0.5) / n)
            sanitizeFrequency(center.roundToInt())
        }
    }

    fun encodeFrequencies(frequencies: IntArray): String =
        frequencies.joinToString(",") { sanitizeFrequency(it).toString() }

    fun parseFrequencies(raw: String?, count: Int): IntArray {
        val n = sanitizeBarCount(count)
        val defaults = defaultFrequencies(n)
        val parsed = raw
            ?.split(',', ';', ' ', '\n')
            ?.mapNotNull { it.trim().toIntOrNull() }
            .orEmpty()
        return IntArray(n) { i ->
            parsed.getOrNull(i)?.let { sanitizeFrequency(it) } ?: defaults[i]
        }
    }

    /**
     * Computes [lowHz, highHz] for every bar. Bars are ordered by their center frequency and the
     * boundary between two neighbors is their geometric mean, so the configured bands tile the
     * spectrum without gaps. The returned array keeps the original bar order.
     */
    fun bandEdges(frequencies: IntArray): Array<FloatArray> {
        val n = frequencies.size
        if (n == 0) return emptyArray()
        val safe = IntArray(n) { sanitizeFrequency(frequencies[it]) }
        val order = (0 until n).sortedBy { safe[it] }
        val out = Array(n) { FloatArray(2) }
        for (pos in 0 until n) {
            val index = order[pos]
            val center = safe[index].toFloat()
            val prev = if (pos > 0) safe[order[pos - 1]].toFloat() else null
            val next = if (pos + 1 < n) safe[order[pos + 1]].toFloat() else null
            var low = if (prev != null) sqrt(prev * center) else min(DEFAULT_MIN_HZ, center)
            var high = if (next != null) sqrt(center * next) else max(DEFAULT_MAX_HZ, center)
            if (high <= low) {
                low = max(MIN_FREQ_HZ.toFloat(), center * 0.97f)
                high = min(MAX_FREQ_HZ.toFloat(), center * 1.03f)
            }
            out[index][0] = low.coerceAtLeast(20f)
            out[index][1] = high.coerceAtMost(20000f)
        }
        return out
    }

    /**
     * Narrow band around every configured center frequency: each bar reacts only to
     * [halfWidthPercent]% around its own Hz value instead of the wide spectrum slice between
     * neighboring bars. 0% collapses the band to the single closest FFT bin.
     */
    fun narrowBandEdges(frequencies: IntArray, halfWidthPercent: Int): Array<FloatArray> {
        val n = frequencies.size
        if (n == 0) return emptyArray()
        val ratio = halfWidthPercent.coerceIn(0, 50) / 100f
        return Array(n) { i ->
            val center = sanitizeFrequency(frequencies[i]).toFloat()
            if (ratio <= 0f) {
                floatArrayOf(center, center)
            } else {
                floatArrayOf(
                    (center * (1f - ratio)).coerceAtLeast(20f),
                    (center * (1f + ratio)).coerceAtMost(20000f),
                )
            }
        }
    }

    /**
     * Exact log-band edges for the default frequencies. Keeps the default 5-bar response
     * identical to the original implementation without integer-rounding drift.
     */
    fun defaultBandEdges(count: Int): Array<FloatArray> {
        val n = sanitizeBarCount(count)
        val ratio = DEFAULT_MAX_HZ / DEFAULT_MIN_HZ
        return Array(n) { i ->
            floatArrayOf(
                (DEFAULT_MIN_HZ * ratio.toDouble().pow(i.toDouble() / n)).toFloat(),
                (DEFAULT_MIN_HZ * ratio.toDouble().pow((i + 1.0) / n)).toFloat(),
            )
        }
    }

    fun isDefaultFrequencies(frequencies: IntArray): Boolean {
        val n = sanitizeBarCount(frequencies.size)
        return frequencies.size == n && frequencies.contentEquals(defaultFrequencies(n))
    }

    /** Keeps the original 5-band tilt curve while supporting any bar count. */
    fun tilt(index: Int, count: Int): Float =
        if (count <= 1) 0.7f + 1.1f / 2f
        else 0.7f + (index * 1.1f) / (count - 1f)
}
