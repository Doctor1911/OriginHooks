package com.originhooks.app.ui.perf

import android.graphics.Paint as AndroidPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.originhooks.app.perf.FrameTimeSpike
import kotlin.math.max
import kotlin.math.roundToInt

data class SceneChartSeries(
    val label: String,
    val color: Color,
    val values: List<Float>,
    val useRightAxis: Boolean = false,
    val fillArea: Boolean = false,
)

/**
 * Scene-inspired multi-series dual-Y-axis Compose Canvas chart with crisp gridlines,
 * numeric left/right Y ticks, elapsed-second X ticks, and anti-aliased strokes.
 */
@Composable
fun SceneMultiLineChart(
    series: List<SceneChartSeries>,
    elapsedSeconds: List<Int>,
    leftMin: Float,
    leftMax: Float,
    leftTicks: List<Float>,
    rightMin: Float = 0f,
    rightMax: Float = 100f,
    rightTicks: List<Float> = emptyList(),
    axisTextColor: Color,
    gridColor: Color,
    height: Dp = 176.dp,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val density = this.density
        val padLeft = 34f * density
        val padRight = if (rightTicks.isNotEmpty()) 30f * density else 10f * density
        val padTop = 10f * density
        val padBottom = 22f * density
        val chartW = (size.width - padLeft - padRight).coerceAtLeast(1f)
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = axisTextColor.toArgb()
            textSize = 9.5f * density
            textAlign = AndroidPaint.Align.RIGHT
        }
        val rightPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = axisTextColor.toArgb()
            textSize = 9.5f * density
            textAlign = AndroidPaint.Align.LEFT
        }
        val xPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = axisTextColor.toArgb()
            textSize = 9.5f * density
            textAlign = AndroidPaint.Align.CENTER
        }

        val leftSpan = (leftMax - leftMin).coerceAtLeast(0.01f)
        val rightSpan = (rightMax - rightMin).coerceAtLeast(0.01f)

        // Horizontal gridlines & Left Y ticks
        for (tick in leftTicks) {
            val frac = ((tick - leftMin) / leftSpan).coerceIn(0f, 1f)
            val y = padTop + chartH * (1f - frac)
            drawLine(
                color = gridColor,
                start = Offset(padLeft, y),
                end = Offset(padLeft + chartW, y),
                strokeWidth = 0.75f * density,
            )
            val lbl = if (tick == tick.roundToInt().toFloat()) "${tick.roundToInt()}" else String.format("%.1f", tick)
            drawContext.canvas.nativeCanvas.drawText(
                lbl,
                padLeft - 5f * density,
                y + 3.2f * density,
                textPaint,
            )
        }

        // Right Y ticks (dual-axis charts like FPS+Temp or Power+Capacity)
        for (tick in rightTicks) {
            val frac = ((tick - rightMin) / rightSpan).coerceIn(0f, 1f)
            val y = padTop + chartH * (1f - frac)
            val lbl = "${tick.roundToInt()}"
            drawContext.canvas.nativeCanvas.drawText(
                lbl,
                padLeft + chartW + 5f * density,
                y + 3.2f * density,
                rightPaint,
            )
        }

        // X-axis time labels (up to 6 evenly spaced ticks)
        val count = elapsedSeconds.size
        if (count >= 1) {
            val xTickCount = minOf(6, max(2, count))
            for (k in 0 until xTickCount) {
                val frac = if (xTickCount <= 1) 0f else k.toFloat() / (xTickCount - 1)
                val idx = (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                val sec = elapsedSeconds[idx]
                val x = padLeft + chartW * frac
                val label = if (sec == 0) "0" else if (sec >= 60) "${sec / 60}m${sec % 60}s" else "${sec}s"
                drawContext.canvas.nativeCanvas.drawText(
                    label,
                    x,
                    padTop + chartH + 15f * density,
                    xPaint,
                )
            }
        }

        // Draw each series trace
        for (s in series) {
            if (s.values.isEmpty()) continue
            val minV = if (s.useRightAxis) rightMin else leftMin
            val span = if (s.useRightAxis) rightSpan else leftSpan
            val path = Path()
            val fillPath = Path()
            val n = s.values.size
            var started = false
            var firstX = padLeft
            var lastX = padLeft

            for (i in 0 until n) {
                val raw = s.values[i]
                if (raw < 0f) continue
                val x = if (n == 1) padLeft + chartW * 0.5f else padLeft + chartW * (i.toFloat() / (n - 1))
                val norm = ((raw - minV) / span).coerceIn(0f, 1f)
                val y = padTop + chartH * (1f - norm)
                if (!started) {
                    path.moveTo(x, y)
                    if (s.fillArea) {
                        fillPath.moveTo(x, padTop + chartH)
                        fillPath.lineTo(x, y)
                    }
                    firstX = x
                    started = true
                } else {
                    path.lineTo(x, y)
                    if (s.fillArea) fillPath.lineTo(x, y)
                }
                lastX = x
            }
            if (!started) continue

            if (s.fillArea && n >= 2) {
                fillPath.lineTo(lastX, padTop + chartH)
                fillPath.lineTo(firstX, padTop + chartH)
                fillPath.close()
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(s.color.copy(alpha = 0.24f), Color.Transparent),
                        startY = padTop,
                        endY = padTop + chartH,
                    ),
                )
            }

            if (n == 1) {
                val raw = s.values[0].coerceAtLeast(0f)
                val norm = ((raw - minV) / span).coerceIn(0f, 1f)
                val y = padTop + chartH * (1f - norm)
                drawCircle(color = s.color, radius = 3.5f * density, center = Offset(firstX, y))
            } else {
                drawPath(
                    path = path,
                    color = s.color,
                    style = Stroke(
                        width = 1.9f * density,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * Scene-style `Frame Time(ms)` vertical spike chart with 120Hz frame interval Y ticks
 * (`8, 16, 25, 33, 41, 50, 58, 66, 75, 83, 91, 100` ms).
 */
@Composable
fun SceneFrameTimeChart(
    spikes: List<FrameTimeSpike>,
    elapsedSeconds: List<Int>,
    axisTextColor: Color,
    gridColor: Color,
    spikeColor: Color = Color(0xFF3B82F6),
    jankColor: Color = Color(0xFFF59E0B),
    height: Dp = 186.dp,
    modifier: Modifier = Modifier,
) {
    val ticks = listOf(8f, 16f, 25f, 33f, 41f, 50f, 58f, 66f, 75f, 83f, 91f, 100f)
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
    ) {
        val density = this.density
        val padLeft = 32f * density
        val padRight = 10f * density
        val padTop = 8f * density
        val padBottom = 22f * density
        val chartW = (size.width - padLeft - padRight).coerceAtLeast(1f)
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        val textPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = axisTextColor.toArgb()
            textSize = 8.8f * density
            textAlign = AndroidPaint.Align.RIGHT
        }
        val xPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
            color = axisTextColor.toArgb()
            textSize = 9.5f * density
            textAlign = AndroidPaint.Align.CENTER
        }

        // 120Hz interval gridlines
        for (tick in ticks) {
            val frac = (tick / 100f).coerceIn(0f, 1f)
            val y = padTop + chartH * (1f - frac)
            drawLine(
                color = if (tick == 16f || tick == 33f) gridColor.copy(alpha = 0.9f) else gridColor,
                start = Offset(padLeft, y),
                end = Offset(padLeft + chartW, y),
                strokeWidth = 0.7f * density,
            )
            drawContext.canvas.nativeCanvas.drawText(
                "${tick.roundToInt()}",
                padLeft - 5f * density,
                y + 3f * density,
                textPaint,
            )
        }

        // X-axis labels aligned 1:1 with SceneMultiLineChart elapsedSeconds
        val count = elapsedSeconds.size
        if (count >= 1) {
            val xTickCount = minOf(6, max(2, count))
            for (k in 0 until xTickCount) {
                val frac = if (xTickCount <= 1) 0f else k.toFloat() / (xTickCount - 1)
                val idx = (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
                val sec = elapsedSeconds[idx]
                val x = padLeft + chartW * frac
                val lbl = if (sec == 0) "0" else if (sec >= 60) "${sec / 60}m${sec % 60}s" else "${sec}s"
                drawContext.canvas.nativeCanvas.drawText(
                    lbl,
                    x,
                    padTop + chartH + 15f * density,
                    xPaint,
                )
            }
        }

        // Draw time-aligned vertical spike lines
        val n = spikes.size
        if (n > 0) {
            val strokeW = (chartW / max(n, 24)).coerceIn(1.2f * density, 3.2f * density)
            for (i in 0 until n) {
                val sp = spikes[i]
                val ms = sp.ms.coerceIn(0f, 100f)
                val x = padLeft + chartW * sp.xFrac.coerceIn(0f, 1f)
                val yTop = padTop + chartH * (1f - ms / 100f)
                val col = if (sp.ms > 33.5f) jankColor else spikeColor
                drawLine(
                    color = col,
                    start = Offset(x, padTop + chartH),
                    end = Offset(x, yTop),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
