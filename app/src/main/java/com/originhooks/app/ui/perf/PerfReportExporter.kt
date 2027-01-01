package com.originhooks.app.ui.perf

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.FileProvider
import com.originhooks.app.BuildConfig
import com.originhooks.app.perf.FrameTimeSpike
import com.originhooks.app.perf.PerfSample
import com.originhooks.app.perf.PerfSession
import com.originhooks.app.perf.PerfSessionCodec
import com.originhooks.app.perf.buildTimeAlignedFrameSpikes
import com.originhooks.app.perf.computePerfKpis
import com.originhooks.app.perf.computeSamplesSpanSec
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

/**
 * Exports a Scene-style vertical long-report PNG (1080px wide) summarizing the recorded
 * session's device metadata, 8 KPIs, and multi-chart telemetry graphs.
 */
fun renderPerfReportBitmap(
    session: PerfSession,
    samples: List<PerfSample>,
    isDark: Boolean = true,
): Bitmap {
    val kpi = computePerfKpis(samples)
    val w = 1080
    val hasNote = session.note.isNotBlank()
    val h = 2360 + if (hasNote) 110 else 0
    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)

    val bg = if (isDark) Color.parseColor("#0D1117") else Color.parseColor("#F4F6FA")
    val cardBg = if (isDark) Color.parseColor("#161C26") else Color.WHITE
    val borderCol = if (isDark) Color.argb(42, 255, 255, 255) else Color.argb(26, 15, 23, 42)
    val titleCol = if (isDark) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
    val subCol = if (isDark) Color.parseColor("#94A3B8") else Color.parseColor("#64748B")
    val gridCol = if (isDark) Color.argb(28, 255, 255, 255) else Color.argb(28, 15, 23, 42)

    c.drawColor(bg)

    val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cardBg }
    val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = borderCol
        style = Paint.Style.STROKE
        strokeWidth = 2f
    }
    val boldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = titleCol
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val regPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = subCol }

    val pad = 40f
    var y = 44f

    // 1. Device 4-column card
    val devRect = RectF(pad, y, w - pad, y + 122f)
    c.drawRoundRect(devRect, 26f, 26f, cardPaint)
    c.drawRoundRect(devRect, 26f, 26f, borderPaint)
    val devItems = listOf(
        "Platform" to session.platform.ifBlank { "SoC" },
        "Model" to session.model.ifBlank { Build.MODEL },
        "OS" to session.osVersion.ifBlank { "Android ${Build.VERSION.RELEASE}" },
        "Profile" to session.profileTag.ifBlank { "OriginHooks" },
    )
    val colW = devRect.width() / 4f
    devItems.forEachIndexed { idx, (lbl, value) ->
        val cx = devRect.left + colW * idx + colW / 2f
        regPaint.textSize = 22f
        regPaint.textAlign = Paint.Align.CENTER
        boldPaint.textSize = 26f
        boldPaint.textAlign = Paint.Align.CENTER
        boldPaint.color = titleCol
        c.drawText(lbl, cx, devRect.top + 48f, regPaint)
        val el = TextUtils.ellipsize(value, boldPaint, colW - 24f, TextUtils.TruncateAt.END).toString()
        c.drawText(el, cx, devRect.top + 92f, boldPaint)
    }
    regPaint.textAlign = Paint.Align.LEFT
    boldPaint.textAlign = Paint.Align.LEFT
    y = devRect.bottom + 20f

    // Optional Note Card
    if (hasNote) {
        val noteRect = RectF(pad, y, w - pad, y + 90f)
        c.drawRoundRect(noteRect, 24f, 24f, cardPaint)
        c.drawRoundRect(noteRect, 24f, 24f, borderPaint)
        boldPaint.textSize = 26f
        val elNote = TextUtils.ellipsize(session.note, boldPaint, noteRect.width() - 56f, TextUtils.TruncateAt.END).toString()
        c.drawText(elNote, noteRect.left + 28f, noteRect.centerY() + 9f, boldPaint)
        y = noteRect.bottom + 20f
    }

    // 2. App Summary + 2x4 KPI Grid Card
    val kpiRect = RectF(pad, y, w - pad, y + 360f)
    c.drawRoundRect(kpiRect, 28f, 28f, cardPaint)
    c.drawRoundRect(kpiRect, 28f, 28f, borderPaint)

    boldPaint.textSize = 34f
    boldPaint.color = titleCol
    val headerTitle = if (session.appVersion.isNotBlank()) "${session.appName} (${session.appVersion})" else session.appName
    val elTitle = TextUtils.ellipsize(headerTitle, boldPaint, kpiRect.width() - 260f, TextUtils.TruncateAt.END).toString()
    c.drawText(elTitle, kpiRect.left + 32f, kpiRect.top + 56f, boldPaint)

    regPaint.textSize = 23f
    val subLine = buildString {
        if (session.layerCrop.isNotBlank()) append("crop: ${session.layerCrop}  ·  ")
        append("${computeSamplesSpanSec(samples, session.durationSec)}s")
    }
    c.drawText(subLine, kpiRect.left + 32f, kpiRect.top + 92f, regPaint)

    val dateStr = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(session.startedAtMs))
    val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(session.startedAtMs))
    regPaint.textAlign = Paint.Align.RIGHT
    c.drawText(dateStr, kpiRect.right - 32f, kpiRect.top + 52f, regPaint)
    c.drawText(timeStr, kpiRect.right - 32f, kpiRect.top + 86f, regPaint)
    regPaint.textAlign = Paint.Align.LEFT

    val kpis = listOf(
        Triple("MAX", PerfSessionCodec.formatDecimal(kpi.maxFps, 1), "FPS"),
        Triple("MIN", PerfSessionCodec.formatDecimal(kpi.minFps, 1), "FPS"),
        Triple("AVG", PerfSessionCodec.formatDecimal(kpi.avgFps, 1), "FPS"),
        Triple("JITTER", "${PerfSessionCodec.formatDecimal(kpi.jitterPct, 1)}%", "FPS"),
        Triple("5% LOW", kpi.fivePercentLowFps?.let { PerfSessionCodec.formatDecimal(it, 1) } ?: "--", "FPS"),
        Triple("AVG", if (kpi.avgSocTempC > 0f) PerfSessionCodec.formatDecimal(kpi.avgSocTempC, 1) else "--", "SOC(°C)"),
        Triple("MAX", if (kpi.maxBatTempC > 0f) PerfSessionCodec.formatDecimal(kpi.maxBatTempC, 1) else "--", "Battery(°C)"),
        Triple("AVG", if (kpi.avgPowerW > 0f) PerfSessionCodec.formatDecimal(kpi.avgPowerW, 2) else "--", "Power(W)"),
    )
    val cellW = (kpiRect.width() - 40f) / 4f
    for (idx in kpis.indices) {
        val row = idx / 4
        val col = idx % 4
        val cx = kpiRect.left + 20f + cellW * col + cellW / 2f
        val topY = kpiRect.top + 148f + row * 102f
        val (topLbl, valStr, unitLbl) = kpis[idx]
        regPaint.textAlign = Paint.Align.CENTER
        regPaint.textSize = 20f
        c.drawText(topLbl, cx, topY, regPaint)
        boldPaint.textAlign = Paint.Align.CENTER
        boldPaint.textSize = 38f
        boldPaint.color = if (idx == 2) Color.parseColor("#34D399") else titleCol
        c.drawText(valStr, cx, topY + 42f, boldPaint)
        regPaint.textSize = 19f
        c.drawText(unitLbl, cx, topY + 70f, regPaint)
    }
    regPaint.textAlign = Paint.Align.LEFT
    boldPaint.textAlign = Paint.Align.LEFT
    y = kpiRect.bottom + 20f

    // 3. Chart 1: FPS + Temp
    val maxFpsAxis = ceil(max(60f, kpi.maxFps) / 15f) * 15f
    y = drawChartCardOnCanvas(
        c = c,
        left = pad,
        top = y,
        width = w - pad * 2f,
        height = 310f,
        titleLeft = "FPS",
        titleRight = "Temperature(°C)",
        footer = "AVG ${PerfSessionCodec.formatDecimal(kpi.avgFps, 1)} FPS · 5% LOW ${kpi.fivePercentLowFps?.let { PerfSessionCodec.formatDecimal(it, 1) } ?: "--"}",
        series = listOf(
            Triple(Color.parseColor("#34D399"), samples.map { it.fps }, maxFpsAxis),
            Triple(Color.parseColor("#F59E0B"), samples.map { it.batteryTempC }, 60f),
        ),
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        titleCol = titleCol,
        subCol = subCol,
        gridCol = gridCol,
    ) + 20f

    // 4. Chart 2: Frame Time(ms)
    val frameSpikes = buildTimeAlignedFrameSpikes(samples)
    y = drawFrameTimeCardOnCanvas(
        c = c,
        left = pad,
        top = y,
        width = w - pad * 2f,
        height = 300f,
        spikes = frameSpikes,
        footer = "MAX: ${kpi.maxFrameTimeMs.toInt()}ms  ·  AVG: ${PerfSessionCodec.formatDecimal(kpi.avgFrameTimeMs, 1)}ms",
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        titleCol = titleCol,
        subCol = subCol,
        gridCol = gridCol,
    ) + 20f

    // 5. Chart 3: CPU Usage(%)
    val clusterColors = listOf(Color.parseColor("#14B8A6"), Color.parseColor("#F97316"), Color.parseColor("#EC4899"))
    val cpuSeries = buildList {
        add(Triple(Color.parseColor("#3B82F6"), samples.map { it.cpuTotalPct }, 100f))
        session.clusters.forEachIndexed { idx, _ ->
            add(
                Triple(
                    clusterColors[idx % clusterColors.size],
                    samples.map { s -> s.clusterUsagePct.getOrElse(idx) { s.cpuTotalPct } },
                    100f,
                ),
            )
        }
    }
    y = drawChartCardOnCanvas(
        c = c,
        left = pad,
        top = y,
        width = w - pad * 2f,
        height = 290f,
        titleLeft = "CPU Usage(%)",
        titleRight = session.clusters.joinToString(" · ") { it.label },
        footer = "Total AVG: ${PerfSessionCodec.formatDecimal(if (samples.isEmpty()) 0f else samples.map { it.cpuTotalPct }.average().toFloat(), 1)}%",
        series = cpuSeries,
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        titleCol = titleCol,
        subCol = subCol,
        gridCol = gridCol,
    ) + 20f

    // 6. Chart 4: CPU Frequency(MHz)
    val maxFreqAxis = max(2400f, (session.clusters.maxOfOrNull { it.maxFreqMhz } ?: 2400).toFloat())
    val freqSeries = session.clusters.mapIndexed { idx, _ ->
        Triple(
            clusterColors[idx % clusterColors.size],
            samples.map { it.clusterFreqMhz.getOrElse(idx) { 0 }.toFloat() },
            maxFreqAxis,
        )
    }
    y = drawChartCardOnCanvas(
        c = c,
        left = pad,
        top = y,
        width = w - pad * 2f,
        height = 280f,
        titleLeft = "CPU Frequency(MHz)",
        titleRight = "0–${maxFreqAxis.toInt()} MHz",
        footer = session.clusters.mapIndexed { idx, cl ->
            val avgMhz = if (samples.isEmpty()) 0 else samples.map { it.clusterFreqMhz.getOrElse(idx) { 0 } }.average().toInt()
            "${cl.label}: ${avgMhz}MHz"
        }.joinToString("  ·  "),
        series = freqSeries,
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        titleCol = titleCol,
        subCol = subCol,
        gridCol = gridCol,
    ) + 20f

    // 7. Chart 5: Power(W) & Capacity(%)
    val maxWAxis = max(5f, ceil(kpi.maxPowerW + 1f))
    y = drawChartCardOnCanvas(
        c = c,
        left = pad,
        top = y,
        width = w - pad * 2f,
        height = 280f,
        titleLeft = "Power(W)",
        titleRight = "Capacity(%)",
        footer = "MAX: ${PerfSessionCodec.formatDecimal(kpi.maxPowerW, 2)}W  ·  MIN: ${PerfSessionCodec.formatDecimal(kpi.minPowerW, 2)}W  ·  AVG: ${PerfSessionCodec.formatDecimal(kpi.avgPowerW, 2)}W",
        series = listOf(
            Triple(Color.parseColor("#3B82F6"), samples.map { it.powerWatts }, maxWAxis),
            Triple(Color.parseColor("#38BDF8"), samples.map { it.batteryPct.toFloat() }, 100f),
        ),
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        titleCol = titleCol,
        subCol = subCol,
        gridCol = gridCol,
    ) + 20f

    // 8. Chart 6: CPU Temperature(°C)
    y = drawChartCardOnCanvas(
        c = c,
        left = pad,
        top = y,
        width = w - pad * 2f,
        height = 270f,
        titleLeft = "CPU Temperature(°C)",
        titleRight = "0–100°C",
        footer = "MAX: ${PerfSessionCodec.formatDecimal(kpi.maxSocTempC, 1)}°C  ·  MIN: ${PerfSessionCodec.formatDecimal(kpi.minSocTempC, 1)}°C  ·  AVG: ${PerfSessionCodec.formatDecimal(kpi.avgSocTempC, 1)}°C",
        series = listOf(
            Triple(Color.parseColor("#FB923C"), samples.map { it.socTempC }, 100f),
        ),
        cardPaint = cardPaint,
        borderPaint = borderPaint,
        titleCol = titleCol,
        subCol = subCol,
        gridCol = gridCol,
    ) + 26f

    // Footer watermark
    regPaint.textSize = 22f
    regPaint.color = subCol
    c.drawText("OriginHooks v${BuildConfig.VERSION_NAME}  ·  Scene-style Performance Report", pad, y + 20f, regPaint)
    return bmp
}

private fun drawChartCardOnCanvas(
    c: Canvas,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    titleLeft: String,
    titleRight: String,
    footer: String,
    series: List<Triple<Int, List<Float>, Float>>,
    cardPaint: Paint,
    borderPaint: Paint,
    titleCol: Int,
    subCol: Int,
    gridCol: Int,
): Float {
    val rect = RectF(left, top, left + width, top + height)
    c.drawRoundRect(rect, 26f, 26f, cardPaint)
    c.drawRoundRect(rect, 26f, 26f, borderPaint)

    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = titleCol
        textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = subCol
        textSize = 21f
    }
    c.drawText(titleLeft, rect.left + 28f, rect.top + 44f, tp)
    sp.textAlign = Paint.Align.RIGHT
    c.drawText(titleRight, rect.right - 28f, rect.top + 44f, sp)
    sp.textAlign = Paint.Align.LEFT

    val chartL = rect.left + 32f
    val chartR = rect.right - 32f
    val chartT = rect.top + 68f
    val chartB = rect.bottom - 52f
    val chartW = chartR - chartL
    val chartH = chartB - chartT

    val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gridCol; strokeWidth = 1.4f }
    for (g in 0..4) {
        val gy = chartT + chartH * (g / 4f)
        c.drawLine(chartL, gy, chartR, gy, gp)
    }

    val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    for ((color, values, maxV) in series) {
        if (values.size < 2) continue
        val safeMax = maxV.coerceAtLeast(1f)
        val path = Path()
        for (i in values.indices) {
            val x = chartL + chartW * (i.toFloat() / (values.size - 1))
            val norm = (values[i] / safeMax).coerceIn(0f, 1f)
            val py = chartB - chartH * norm
            if (i == 0) path.moveTo(x, py) else path.lineTo(x, py)
        }
        lp.color = color
        c.drawPath(path, lp)
    }

    c.drawText(footer, rect.left + 28f, rect.bottom - 18f, sp)
    return rect.bottom
}

private fun drawFrameTimeCardOnCanvas(
    c: Canvas,
    left: Float,
    top: Float,
    width: Float,
    height: Float,
    spikes: List<FrameTimeSpike>,
    footer: String,
    cardPaint: Paint,
    borderPaint: Paint,
    titleCol: Int,
    subCol: Int,
    gridCol: Int,
): Float {
    val rect = RectF(left, top, left + width, top + height)
    c.drawRoundRect(rect, 26f, 26f, cardPaint)
    c.drawRoundRect(rect, 26f, 26f, borderPaint)

    val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = titleCol
        textSize = 26f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    val sp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = subCol; textSize = 21f }
    c.drawText("Frame Time(ms)", rect.left + 28f, rect.top + 44f, tp)

    val chartL = rect.left + 32f
    val chartR = rect.right - 32f
    val chartT = rect.top + 68f
    val chartB = rect.bottom - 52f
    val chartW = chartR - chartL
    val chartH = chartB - chartT

    val gp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gridCol; strokeWidth = 1.3f }
    for (g in 0..4) {
        val gy = chartT + chartH * (g / 4f)
        c.drawLine(chartL, gy, chartR, gy, gp)
    }

    val spikePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f
        strokeCap = Paint.Cap.ROUND
    }
    for (item in spikes) {
        val ms = item.ms.coerceIn(0f, 100f)
        val x = chartL + chartW * item.xFrac.coerceIn(0f, 1f)
        val py = chartB - chartH * (ms / 100f)
        spikePaint.color = if (item.ms > 33.5f) Color.parseColor("#F59E0B") else Color.parseColor("#3B82F6")
        c.drawLine(x, chartB, x, py, spikePaint)
    }

    c.drawText(footer, rect.left + 28f, rect.bottom - 18f, sp)
    return rect.bottom
}

fun savePerfReportPng(context: Context, bitmap: Bitmap): Result<String> = runCatching {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
    val fileName = "OriginHooks_Perf_$stamp.png"

    val directDir = File("/sdcard/Originhooks")
    val directPath = runCatching {
        if (!directDir.exists()) directDir.mkdirs()
        if (directDir.exists() && directDir.canWrite()) {
            val outFile = File(directDir, fileName)
            FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            outFile.absolutePath
        } else {
            null
        }
    }.getOrNull()
    if (directPath != null) return@runCatching directPath

    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/OriginHooks")
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
    }
    val resolver = context.contentResolver
    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        ?: error("MediaStore insert returned null")
    resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        ?: error("Cannot open output stream")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
    }
    "Pictures/OriginHooks/$fileName"
}

fun sharePerfReportPng(context: Context, bitmap: Bitmap, chooserTitle: String): Result<Unit> = runCatching {
    val dir = File(context.cacheDir, "perf_reports").apply { mkdirs() }
    val outFile = File(dir, "originhooks_perf_report.png")
    FileOutputStream(outFile).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.fileprovider", outFile)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) })
}
