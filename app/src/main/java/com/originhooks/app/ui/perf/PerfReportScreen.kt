package com.originhooks.app.ui.perf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.perf.PerfSession
import com.originhooks.app.perf.PerfSessionCodec
import com.originhooks.app.perf.PerfSessionStore
import com.originhooks.app.perf.buildTimeAlignedFrameSpikes
import com.originhooks.app.perf.computePerfKpis
import com.originhooks.app.perf.computeSamplesSpanSec
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.originTopBarColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private val CLUSTER_PALETTE = listOf(
    Color(0xFF14B8A6), // teal (e.g. CPU 0~5)
    Color(0xFFF97316), // orange (e.g. CPU 6~7)
    Color(0xFFEC4899), // pink (3rd cluster if present)
    Color(0xFF8B5CF6), // purple
)

@Composable
fun PerfReportScreen(
    initialSession: PerfSession,
    allSessions: List<PerfSession>,
    onSessionUpdated: (PerfSession) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val isDark = LocalIsDarkTheme.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var session by remember(initialSession.id) { mutableStateOf(initialSession) }
    var busyExport by remember { mutableStateOf(false) }

    // Interactive chart toggles & trim window
    var showTrimBar by remember { mutableStateOf(false) }
    var trimStartFrac by remember(session.id) { mutableFloatStateOf(0f) }
    var trimEndFrac by remember(session.id) { mutableFloatStateOf(1f) }
    var showFpsTrace by remember { mutableStateOf(true) }
    var showTempTrace by remember { mutableStateOf(true) }
    var showCpuTrace by remember { mutableStateOf(false) }
    var showGpuTrace by remember { mutableStateOf(false) }
    var tempTraceUsesSoc by remember { mutableStateOf(false) }
    var powerShowMa by remember { mutableStateOf(false) }
    var showCpuUsageDist by remember { mutableStateOf(false) }
    var showCpuFreqDist by remember { mutableStateOf(false) }

    // Dialog states
    var showNoteDialog by remember { mutableStateOf(false) }
    var noteDraft by remember(session.id) { mutableStateOf(session.note) }
    var showThreadsDialog by remember { mutableStateOf(false) }
    var showVsPicker by remember { mutableStateOf(false) }
    var compareTarget by remember { mutableStateOf<PerfSession?>(null) }

    val totalN = session.samples.size
    val startIdx = if (totalN <= 1) 0 else (trimStartFrac * (totalN - 1)).roundToInt().coerceIn(0, totalN - 1)
    val endIdx = if (totalN <= 1) (totalN - 1).coerceAtLeast(0) else (trimEndFrac * (totalN - 1)).roundToInt().coerceIn(startIdx, totalN - 1)
    val activeSamples = remember(session, startIdx, endIdx) {
        if (session.samples.isEmpty()) emptyList() else session.samples.subList(startIdx, endIdx + 1)
    }
    val kpi = remember(activeSamples) { computePerfKpis(activeSamples) }
    val elapsedSecs = remember(activeSamples) { activeSamples.map { it.elapsedSec } }
    val activeSpanSec = remember(activeSamples, session.durationSec) {
        computeSamplesSpanSec(activeSamples, session.durationSec)
    }

    val appIconBitmap = remember(session.packageName) {
        loadAppIconBitmap(context, session.packageName)
    }

    val axisColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
    val gridColor = MiuixTheme.colorScheme.onSurface.copy(alpha = if (isDark) 0.10f else 0.08f)

    val otherSessions = remember(allSessions, session.id) {
        allSessions.filter { it.id != session.id }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = session.appName,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = strings.back,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                actions = {
                    if (otherSessions.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { showVsPicker = true }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "VS",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                    }
                    IconButton(
                        enabled = !busyExport,
                        onClick = {
                            if (busyExport || activeSamples.isEmpty()) return@IconButton
                            busyExport = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val bmp = renderPerfReportBitmap(session, activeSamples, isDark = isDark)
                                    try {
                                        sharePerfReportPng(context, bmp, strings.perfShareTitle)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                busyExport = false
                                if (res.isFailure) {
                                    Toast.makeText(context, strings.perfExportFailed, Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                    ) {
                        Icon(
                            imageVector = AppIcons.Share,
                            contentDescription = strings.perfShareBtn,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(
                        enabled = !busyExport,
                        onClick = {
                            if (busyExport || activeSamples.isEmpty()) return@IconButton
                            busyExport = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    val bmp = renderPerfReportBitmap(session, activeSamples, isDark = isDark)
                                    try {
                                        savePerfReportPng(context, bmp)
                                    } finally {
                                        bmp.recycle()
                                    }
                                }
                                busyExport = false
                                val msg = res.fold(
                                    onSuccess = { p -> String.format(strings.perfExportSavedFmt, p) },
                                    onFailure = { strings.perfExportFailed },
                                )
                                Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            }
                        },
                    ) {
                        Icon(
                            imageVector = AppIcons.Download,
                            contentDescription = strings.perfExportBtn,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = paddingValues.calculateTopPadding() + 8.dp,
                bottom = paddingValues.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Device & Environment 4-Column Header Card
            item(key = "perf_device_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        DeviceMetaCol(AppIcons.CpuChip, "Platform", session.platform.ifBlank { "SoC" }, Modifier.weight(1f))
                        DeviceMetaCol(AppIcons.Smartphone, "Model", session.model.ifBlank { "--" }, Modifier.weight(1f))
                        DeviceMetaCol(AppIcons.AndroidRobot, "OS", session.osVersion.ifBlank { "--" }, Modifier.weight(1f))
                        DeviceMetaCol(AppIcons.Sparkles, "Profile", session.profileTag.ifBlank { "OriginHooks" }, Modifier.weight(1f))
                    }
                }
            }

            // 2. Clickable Session Note Card
            item(key = "perf_note_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                noteDraft = session.note
                                showNoteDialog = true
                            }
                            .padding(horizontal = 16.dp, vertical = 13.dp),
                    ) {
                        Text(
                            text = session.note.ifBlank { strings.perfNotePlaceholder },
                            style = MiuixTheme.textStyles.body2,
                            color = if (session.note.isBlank()) {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // 3. Recorded Session Summary & 2x4 KPI Card
            item(key = "perf_kpi_card") {
                val dateStr = remember(session.startedAtMs) {
                    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(session.startedAtMs))
                }
                val timeStr = remember(session.startedAtMs) {
                    SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(session.startedAtMs))
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // App Header Row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (appIconBitmap != null) {
                                Image(
                                    bitmap = appIconBitmap,
                                    contentDescription = session.appName,
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = AppIcons.Gamepad,
                                        contentDescription = null,
                                        tint = MiuixTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                val titleLine = if (session.appVersion.isNotBlank()) {
                                    "${session.appName}(${session.appVersion})"
                                } else {
                                    session.appName
                                }
                                Text(
                                    text = titleLine,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = buildString {
                                        if (session.layerCrop.isNotBlank()) append("crop: ${session.layerCrop} · ")
                                        append("${activeSpanSec}s")
                                    },
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = dateStr,
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = timeStr,
                                    fontSize = 11.sp,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }

                        HorizontalDivider()

                        // Row 1: MAX / MIN / AVG / JITTER FPS
                        Row(modifier = Modifier.fillMaxWidth()) {
                            KpiCell("MAX", PerfSessionCodec.formatDecimal(kpi.maxFps, 1), "FPS", Modifier.weight(1f))
                            KpiCell("MIN", PerfSessionCodec.formatDecimal(kpi.minFps, 1), "FPS", Modifier.weight(1f))
                            KpiCell(
                                "AVG",
                                PerfSessionCodec.formatDecimal(kpi.avgFps, 1),
                                "FPS",
                                Modifier.weight(1f),
                                valueColor = MiuixTheme.colorScheme.primary,
                            )
                            KpiCell("JITTER", "${PerfSessionCodec.formatDecimal(kpi.jitterPct, 1)}%", "FPS", Modifier.weight(1f))
                        }

                        // Row 2: 5% LOW / AVG SOC / MAX Battery / AVG Power
                        Row(modifier = Modifier.fillMaxWidth()) {
                            KpiCell(
                                "5% LOW",
                                kpi.fivePercentLowFps?.let { PerfSessionCodec.formatDecimal(it, 1) } ?: "--",
                                "FPS",
                                Modifier.weight(1f),
                            )
                            KpiCell(
                                "AVG",
                                if (kpi.avgSocTempC > 0f) PerfSessionCodec.formatDecimal(kpi.avgSocTempC, 1) else "--",
                                "SOC(°C)",
                                Modifier.weight(1f),
                            )
                            KpiCell(
                                "MAX",
                                if (kpi.maxBatTempC > 0f) PerfSessionCodec.formatDecimal(kpi.maxBatTempC, 1) else "--",
                                "Battery(°C)",
                                Modifier.weight(1f),
                            )
                            KpiCell(
                                "AVG",
                                if (kpi.avgPowerW > 0f) PerfSessionCodec.formatDecimal(kpi.avgPowerW, 2) else "--",
                                "Power(W)",
                                Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // 4. Chart 1: Combined FPS & Temperature(°C) + CPU/GPU toggles + Trim
            item(key = "perf_chart_fps") {
                val maxFpsAxis = ceil(max(60f, kpi.maxFps) / 15f) * 15f
                val leftTicks = List(5) { i -> (maxFpsAxis / 4f) * i }
                val tempVals = if (tempTraceUsesSoc) {
                    activeSamples.map { it.socTempC }
                } else {
                    activeSamples.map { it.batteryTempC }
                }
                val validTemps = tempVals.filter { it > 0f }
                val tempMin = ((validTemps.minOrNull() ?: 25f) - 4f).coerceAtLeast(15f)
                val tempMax = ((validTemps.maxOrNull() ?: 45f) + 4f).coerceAtLeast(tempMin + 10f)
                val rightTicks = listOf(tempMin, (tempMin + tempMax) / 2f, tempMax)

                val chartSeries = buildList {
                    if (showFpsTrace) {
                        add(SceneChartSeries("FPS", Color(0xFF94A3B8), activeSamples.map { it.fps }, useRightAxis = false, fillArea = true))
                    }
                    if (showTempTrace && validTemps.isNotEmpty()) {
                        add(SceneChartSeries("TEMP", Color(0xFFF59E0B), tempVals, useRightAxis = true))
                    }
                    if (showCpuTrace) {
                        add(SceneChartSeries("CPU", Color(0xFFA855F7), activeSamples.map { it.cpuTotalPct * (maxFpsAxis / 100f) }, useRightAxis = false))
                    }
                    if (showGpuTrace && activeSamples.any { it.gpuPct >= 0f }) {
                        add(SceneChartSeries("GPU", Color(0xFF3B82F6), activeSamples.map { if (it.gpuPct >= 0f) it.gpuPct * (maxFpsAxis / 100f) else -1f }, useRightAxis = false))
                    }
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("FPS", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
                                MiniPillAction(
                                    label = if (showTrimBar) strings.perfTrimActiveTag else "✂",
                                    active = showTrimBar,
                                    onClick = { showTrimBar = !showTrimBar },
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (tempTraceUsesSoc) "SOC(°C)" else "Temperature(°C)",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                MiniPillAction(
                                    label = "⇄",
                                    active = tempTraceUsesSoc,
                                    onClick = { tempTraceUsesSoc = !tempTraceUsesSoc },
                                )
                            }
                        }

                        if (showTrimBar && totalN > 2) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = String.format(
                                        Locale.US,
                                        strings.perfTrimRangeFmt,
                                        activeSamples.firstOrNull()?.elapsedSec ?: startIdx,
                                        activeSamples.lastOrNull()?.elapsedSec ?: endIdx,
                                        session.samples.lastOrNull()?.elapsedSec ?: (totalN - 1),
                                    ),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                                Slider(
                                    value = trimStartFrac,
                                    onValueChange = { trimStartFrac = it.coerceIn(0f, (trimEndFrac - 0.05f).coerceAtLeast(0f)) },
                                )
                                Slider(
                                    value = trimEndFrac,
                                    onValueChange = { trimEndFrac = it.coerceIn((trimStartFrac + 0.05f).coerceAtMost(1f), 1f) },
                                )
                            }
                        }

                        SceneMultiLineChart(
                            series = chartSeries,
                            elapsedSeconds = elapsedSecs,
                            leftMin = 0f,
                            leftMax = maxFpsAxis,
                            leftTicks = leftTicks,
                            rightMin = tempMin,
                            rightMax = tempMax,
                            rightTicks = rightTicks,
                            axisTextColor = axisColor,
                            gridColor = gridColor,
                        )

                        // Interactive Legend Toggles
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            LegendToggleChip("FPS", Color(0xFF94A3B8), showFpsTrace) { showFpsTrace = !showFpsTrace }
                            LegendToggleChip("TEMP(°C)", Color(0xFFF59E0B), showTempTrace) { showTempTrace = !showTempTrace }
                            LegendToggleChip("CPU(%)", Color(0xFFA855F7), showCpuTrace) { showCpuTrace = !showCpuTrace }
                            LegendToggleChip("GPU(%)", Color(0xFF3B82F6), showGpuTrace) { showGpuTrace = !showGpuTrace }
                        }
                    }
                }
            }

            // 5. Chart 2: Frame Time(ms) (120Hz interval ticks, time-aligned with FPS chart)
            item(key = "perf_chart_frametime") {
                val frameSpikes = remember(activeSamples) { buildTimeAlignedFrameSpikes(activeSamples) }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("Frame Time(ms)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
                        SceneFrameTimeChart(
                            spikes = frameSpikes,
                            elapsedSeconds = elapsedSecs,
                            axisTextColor = axisColor,
                            gridColor = gridColor,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "MAX: ${kpi.maxFrameTimeMs.roundToInt()}ms",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "AVG: ${PerfSessionCodec.formatDecimal(kpi.avgFrameTimeMs, 1)}ms · >18.5ms: ${kpi.jankFrameCount}",
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            // 6. Chart 3: CPU Usage(%)
            item(key = "perf_chart_cpu_usage") {
                val cpuSeries = buildList {
                    add(SceneChartSeries("Total", Color(0xFF3B82F6), activeSamples.map { it.cpuTotalPct }))
                    session.clusters.forEachIndexed { idx, cl ->
                        add(
                            SceneChartSeries(
                                label = cl.label,
                                color = CLUSTER_PALETTE[idx % CLUSTER_PALETTE.size],
                                values = activeSamples.map { s -> s.clusterUsagePct.getOrElse(idx) { s.cpuTotalPct } },
                            ),
                        )
                    }
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("CPU Usage(%)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
                            MiniPillAction(
                                label = strings.perfDistributionTag,
                                active = showCpuUsageDist,
                                onClick = { showCpuUsageDist = !showCpuUsageDist },
                            )
                        }
                        SceneMultiLineChart(
                            series = cpuSeries,
                            elapsedSeconds = elapsedSecs,
                            leftMin = 0f,
                            leftMax = 100f,
                            leftTicks = listOf(0f, 20f, 40f, 60f, 80f, 100f),
                            axisTextColor = axisColor,
                            gridColor = gridColor,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            LegendStaticDot("Total", Color(0xFF3B82F6))
                            session.clusters.forEachIndexed { idx, cl ->
                                LegendStaticDot(cl.label, CLUSTER_PALETTE[idx % CLUSTER_PALETTE.size])
                            }
                        }
                        if (showCpuUsageDist && activeSamples.isNotEmpty()) {
                            HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                val avgTotal = activeSamples.map { it.cpuTotalPct }.average().toFloat()
                                DistributionBarRow("Total", avgTotal, 100f, "${PerfSessionCodec.formatDecimal(avgTotal, 1)}%", Color(0xFF3B82F6))
                                session.clusters.forEachIndexed { idx, cl ->
                                    val avgCl = activeSamples.map { s -> s.clusterUsagePct.getOrElse(idx) { s.cpuTotalPct } }.average().toFloat()
                                    DistributionBarRow(
                                        cl.label,
                                        avgCl,
                                        100f,
                                        "${PerfSessionCodec.formatDecimal(avgCl, 1)}%",
                                        CLUSTER_PALETTE[idx % CLUSTER_PALETTE.size],
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 7. Chart 4: CPU Frequency(MHz)
            item(key = "perf_chart_cpu_freq") {
                val rawMaxFreq = max(
                    session.clusters.maxOfOrNull { it.maxFreqMhz } ?: 2400,
                    activeSamples.maxOfOrNull { s -> s.clusterFreqMhz.maxOrNull() ?: 0 } ?: 2400,
                )
                val maxFreqAxis = (ceil(rawMaxFreq / 600f) * 600f).coerceAtLeast(2400f)
                val freqTicks = List(5) { i -> (maxFreqAxis / 4f) * i }
                val freqSeries = session.clusters.mapIndexed { idx, cl ->
                    SceneChartSeries(
                        label = cl.label,
                        color = CLUSTER_PALETTE[idx % CLUSTER_PALETTE.size],
                        values = activeSamples.map { it.clusterFreqMhz.getOrElse(idx) { 0 }.toFloat() },
                    )
                }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("CPU Frequency(MHz)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
                            MiniPillAction(
                                label = strings.perfDistributionTag,
                                active = showCpuFreqDist,
                                onClick = { showCpuFreqDist = !showCpuFreqDist },
                            )
                        }
                        SceneMultiLineChart(
                            series = freqSeries,
                            elapsedSeconds = elapsedSecs,
                            leftMin = 0f,
                            leftMax = maxFreqAxis,
                            leftTicks = freqTicks,
                            axisTextColor = axisColor,
                            gridColor = gridColor,
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            session.clusters.forEachIndexed { idx, cl ->
                                LegendStaticDot(cl.label, CLUSTER_PALETTE[idx % CLUSTER_PALETTE.size])
                            }
                        }
                        if (showCpuFreqDist && activeSamples.isNotEmpty()) {
                            HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                session.clusters.forEachIndexed { idx, cl ->
                                    val freqs = activeSamples.map { it.clusterFreqMhz.getOrElse(idx) { 0 } }
                                    val avgM = freqs.average().roundToInt()
                                    val maxM = freqs.maxOrNull() ?: 0
                                    DistributionBarRow(
                                        cl.label,
                                        avgM.toFloat(),
                                        maxFreqAxis,
                                        "AVG ${avgM} · MAX ${maxM} MHz",
                                        CLUSTER_PALETTE[idx % CLUSTER_PALETTE.size],
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 8. Chart 5: Combined Power(W / mA) & Capacity(%)
            item(key = "perf_chart_power") {
                val pValues = if (powerShowMa) {
                    activeSamples.map { kotlin.math.abs(it.currentMa).toFloat() }
                } else {
                    activeSamples.map { it.powerWatts }
                }
                val maxLeft = if (powerShowMa) {
                    (ceil(max(1000f, kpi.maxCurrentMa.toFloat()) / 500f) * 500f)
                } else {
                    max(5f, ceil(kpi.maxPowerW + 1f))
                }
                val leftTicks = List(6) { i -> (maxLeft / 5f) * i }
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = if (powerShowMa) "Current(mA)" else "Power(W)",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                MiniPillAction(
                                    label = "⇄",
                                    active = powerShowMa,
                                    onClick = { powerShowMa = !powerShowMa },
                                )
                            }
                            Text("Capacity %", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
                        }
                        SceneMultiLineChart(
                            series = listOf(
                                SceneChartSeries(if (powerShowMa) "mA" else "Power(W)", Color(0xFF3B82F6), pValues, useRightAxis = false, fillArea = true),
                                SceneChartSeries("Capacity(%)", Color(0xFF38BDF8), activeSamples.map { it.batteryPct.toFloat() }, useRightAxis = true),
                            ),
                            elapsedSeconds = elapsedSecs,
                            leftMin = 0f,
                            leftMax = maxLeft,
                            leftTicks = leftTicks,
                            rightMin = 0f,
                            rightMax = 100f,
                            rightTicks = listOf(0f, 20f, 40f, 60f, 80f, 100f),
                            axisTextColor = axisColor,
                            gridColor = gridColor,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            LegendStaticDot(if (powerShowMa) "Current(mA)" else "Power(W)", Color(0xFF3B82F6))
                            LegendStaticDot("Capacity(%)", Color(0xFF38BDF8))
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (powerShowMa) {
                                Text("MAX: ${kpi.maxCurrentMa}mA", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
                                Text("MIN: ${kpi.minCurrentMa}mA", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                Text("AVG: ${kpi.avgCurrentMa}mA", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.primary)
                            } else {
                                Text("MAX: ${PerfSessionCodec.formatDecimal(kpi.maxPowerW, 2)}W", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
                                Text("MIN: ${PerfSessionCodec.formatDecimal(kpi.minPowerW, 2)}W", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                Text("AVG: ${PerfSessionCodec.formatDecimal(kpi.avgPowerW, 2)}W", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }

            // 9. Chart 6: CPU Temperature(°C)
            item(key = "perf_chart_soc_temp") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("CPU Temperature(°C)", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
                        SceneMultiLineChart(
                            series = listOf(
                                SceneChartSeries("CPU Temp", Color(0xFFFB923C), activeSamples.map { it.socTempC }, fillArea = true),
                            ),
                            elapsedSeconds = elapsedSecs,
                            leftMin = 0f,
                            leftMax = 100f,
                            leftTicks = listOf(0f, 20f, 40f, 60f, 80f, 100f),
                            axisTextColor = axisColor,
                            gridColor = gridColor,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("MAX: ${PerfSessionCodec.formatDecimal(kpi.maxSocTempC, 1)}°C", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFB923C))
                            Text("MIN: ${PerfSessionCodec.formatDecimal(kpi.minSocTempC, 1)}°C", fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                            Text("AVG: ${PerfSessionCodec.formatDecimal(kpi.avgSocTempC, 1)}°C", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface)
                        }
                    }
                }
            }

            // 10. Shell / Event Logs Card
            item(key = "perf_shell_logs") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("Shell Logs", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.onSurface)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color(0xFF0D1117))
                                .padding(10.dp),
                        ) {
                            val logText = if (session.shellLogs.isEmpty()) {
                                strings.perfLogsEmpty
                            } else {
                                session.shellLogs.joinToString("\n")
                            }
                            Text(
                                text = logText,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFFCBD5E1),
                            )
                        }
                    }
                }
            }

            // 11. Thread statistics Entry Card
            item(key = "perf_thread_stats") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showThreadsDialog = true }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF3B82F6).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.CpuChip,
                                contentDescription = null,
                                tint = Color(0xFF3B82F6),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.perfThreadStatsTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (session.threads.isNotEmpty()) {
                                    String.format(Locale.US, strings.perfThreadStatsCountFmt, session.threads.size)
                                } else {
                                    strings.perfThreadStatsDesc
                                },
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
    }

    // Session Note Editor Dialog
    OverlayDialog(
        show = showNoteDialog,
        onDismissRequest = { showNoteDialog = false },
        title = strings.perfNoteDialogTitle,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                    .border(1.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                if (noteDraft.isEmpty()) {
                    Text(
                        text = strings.perfNotePlaceholder,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                    )
                }
                BasicTextField(
                    value = noteDraft,
                    onValueChange = { noteDraft = it.take(240) },
                    textStyle = MiuixTheme.textStyles.body2.copy(color = MiuixTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(text = strings.cancel, onClick = { showNoteDialog = false }, modifier = Modifier.weight(1f))
                TextButton(
                    text = strings.applyNow,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        val updated = PerfSessionStore.updateNote(context, session.id, noteDraft)
                        if (updated != null) {
                            session = updated
                            onSessionUpdated(updated)
                        }
                        showNoteDialog = false
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    // Thread Statistics Modal
    OverlayDialog(
        show = showThreadsDialog,
        onDismissRequest = { showThreadsDialog = false },
        title = strings.perfThreadStatsTitle,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (session.threads.isEmpty()) {
                Text(
                    text = strings.perfThreadStatsEmptyHint,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            } else {
                for (th in session.threads.take(12)) {
                    DistributionBarRow(
                        label = "${th.name} (#${th.tid})",
                        value = th.avgCpuPct,
                        maxValue = 100f,
                        trailing = "${PerfSessionCodec.formatDecimal(th.avgCpuPct, 1)}% (max ${PerfSessionCodec.formatDecimal(th.peakCpuPct, 0)}%)",
                        color = Color(0xFF3B82F6),
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            TextButton(text = strings.back, onClick = { showThreadsDialog = false }, modifier = Modifier.fillMaxWidth())
        }
    }

    // VS Session Picker Dialog
    OverlayDialog(
        show = showVsPicker,
        onDismissRequest = { showVsPicker = false },
        title = strings.perfVsSelectTitle,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (cand in otherSessions.take(8)) {
                val candKpi = remember(cand.id) { computePerfKpis(cand.samples) }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f))
                        .clickable {
                            compareTarget = cand
                            showVsPicker = false
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(cand.appName, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MiuixTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${SimpleDateFormat("MM-dd HH:mm", Locale.US).format(Date(cand.startedAtMs))} · ${cand.durationSec}s · ${cand.profileTag}",
                            fontSize = 11.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Text(
                        "${PerfSessionCodec.formatDecimal(candKpi.avgFps, 1)} FPS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }
            TextButton(text = strings.cancel, onClick = { showVsPicker = false }, modifier = Modifier.fillMaxWidth())
        }
    }

    // VS Side-by-side KPI Comparison Dialog
    val cmp = compareTarget
    if (cmp != null) {
        val kpiB = remember(cmp.id) { computePerfKpis(cmp.samples) }
        OverlayDialog(
            show = true,
            onDismissRequest = { compareTarget = null },
            title = "VS · ${session.appName}",
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("A: ${session.profileTag} (${session.durationSec}s)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MiuixTheme.colorScheme.primary)
                    Text("B: ${cmp.profileTag} (${cmp.durationSec}s)", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
                }
                HorizontalDivider()
                VsCompareRow("AVG FPS", kpi.avgFps, kpiB.avgFps, higherIsBetter = true, suffix = "")
                VsCompareRow("5% LOW", kpi.fivePercentLowFps ?: 0f, kpiB.fivePercentLowFps ?: 0f, higherIsBetter = true, suffix = "")
                VsCompareRow("JITTER", kpi.jitterPct, kpiB.jitterPct, higherIsBetter = false, suffix = "%")
                VsCompareRow("AVG Power", kpi.avgPowerW, kpiB.avgPowerW, higherIsBetter = false, suffix = "W", decimals = 2)
                VsCompareRow("AVG SOC", kpi.avgSocTempC, kpiB.avgSocTempC, higherIsBetter = false, suffix = "°C")
                VsCompareRow("MAX Bat", kpi.maxBatTempC, kpiB.maxBatTempC, higherIsBetter = false, suffix = "°C")
                Spacer(Modifier.height(4.dp))
                TextButton(text = strings.back, onClick = { compareTarget = null }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun DeviceMetaCol(icon: ImageVector, label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(imageVector = icon, contentDescription = null, tint = MiuixTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.height(4.dp))
        Text(label, fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun KpiCell(
    topLabel: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier,
    valueColor: Color = MiuixTheme.colorScheme.onSurface,
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(topLabel, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
        Text(value, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = valueColor, maxLines = 1)
        Text(unit, fontSize = 10.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun MiniPillAction(label: String, active: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (active) MiuixTheme.colorScheme.primary.copy(alpha = 0.22f)
                else MiuixTheme.colorScheme.primary.copy(alpha = 0.10f),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun LegendToggleChip(label: String, color: Color, active: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) color.copy(alpha = 0.16f) else MiuixTheme.colorScheme.onSurface.copy(alpha = 0.05f))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(if (active) color else color.copy(alpha = 0.30f)),
        )
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = if (active) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun LegendStaticDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Text(label, fontSize = 11.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun DistributionBarRow(
    label: String,
    value: Float,
    maxValue: Float,
    trailing: String,
    color: Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontSize = 11.sp, fontWeight = FontWeight.Medium, color = MiuixTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Text(trailing, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = color)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(color.copy(alpha = 0.14f)),
        ) {
            val frac = (value / maxValue.coerceAtLeast(1f)).coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxWidth(frac)
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(color),
            )
        }
    }
}

@Composable
private fun VsCompareRow(
    label: String,
    valA: Float,
    valB: Float,
    higherIsBetter: Boolean,
    suffix: String,
    decimals: Int = 1,
) {
    val diff = valA - valB
    val aBetter = if (higherIsBetter) diff > 0.05f else diff < -0.05f
    val bBetter = if (higherIsBetter) diff < -0.05f else diff > 0.05f
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 12.sp, color = MiuixTheme.colorScheme.onSurfaceVariantSummary, modifier = Modifier.weight(1.1f))
        Text(
            "${PerfSessionCodec.formatDecimal(valA, decimals)}$suffix",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (aBetter) Color(0xFF10B981) else MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            "${PerfSessionCodec.formatDecimal(valB, decimals)}$suffix",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = if (bBetter) Color(0xFF10B981) else MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun loadAppIconBitmap(context: android.content.Context, packageName: String): ImageBitmap? {
    if (packageName.isBlank()) return null
    return runCatching {
        val drawable: Drawable = context.packageManager.getApplicationIcon(packageName)
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            drawable.bitmap.asImageBitmap()
        } else {
            val size = 72
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            drawable.setBounds(0, 0, size, size)
            drawable.draw(canvas)
            bmp.asImageBitmap()
        }
    }.getOrNull()
}
