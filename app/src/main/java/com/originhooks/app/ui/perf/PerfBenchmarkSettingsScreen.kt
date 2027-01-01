package com.originhooks.app.ui.perf

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.perf.PerfOverlayService
import com.originhooks.app.perf.PerfSession
import com.originhooks.app.perf.PerfSessionCodec
import com.originhooks.app.perf.PerfSessionStore
import com.originhooks.app.perf.computePerfKpis
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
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

@Composable
fun PerfBenchmarkSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStopGameCube: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val service = OriginHooksApplication.currentService
    val strings = LocalAppStrings.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var gameCubeBtn by remember {
        mutableStateOf(HookPreferences.isPerfGameCubeBtn(context, service))
    }
    val overlayRunning by PerfOverlayService.isRunning.collectAsState()
    val overlayRecording by PerfOverlayService.isRecording.collectAsState()
    val storeVersion by PerfSessionStore.version.collectAsState()
    var resumeTick by remember { mutableIntStateOf(0) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val allSessions = remember(storeVersion, resumeTick) {
        PerfSessionStore.listSessions(context)
    }
    var selectedPkgFilter by remember { mutableStateOf<String?>(null) }
    var openSessionId by remember { mutableStateOf<String?>(null) }
    var pendingDeleteSession by remember { mutableStateOf<PerfSession?>(null) }

    val openedSession = remember(openSessionId, allSessions) {
        openSessionId?.let { id -> allSessions.firstOrNull { it.id == id } }
    }
    if (openedSession != null) {
        PerfReportScreen(
            initialSession = openedSession,
            allSessions = allSessions,
            onSessionUpdated = { resumeTick++ },
            onBack = { openSessionId = null },
        )
        return
    }

    val distinctApps = remember(allSessions) {
        allSessions.distinctBy { it.packageName }.map { it.packageName to it.appName }
    }
    val filteredSessions = remember(allSessions, selectedPkgFilter) {
        val f = selectedPkgFilter
        if (f == null) allSessions else allSessions.filter { it.packageName == f }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.perfSettingsTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = strings.back,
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
            // 1. GameCube Sidebar Integration Section
            item(key = "perf_gc_section_title") {
                SmallTitle(text = strings.perfGameCubeSection)
            }
            item(key = "perf_gc_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = strings.featPerfBenchmarkTitle,
                            summary = strings.featPerfBenchmarkDesc,
                            checked = isFeatureEnabled,
                            onCheckedChange = onToggleFeature,
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.perfGameCubeBtnTitle,
                            summary = strings.perfGameCubeBtnDesc,
                            checked = gameCubeBtn,
                            onCheckedChange = { checked ->
                                gameCubeBtn = checked
                                HookPreferences.setPerfGameCubeBtn(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                            TextButton(
                                text = strings.perfForceStopGameCubeBtn,
                                onClick = {
                                    onForceStopGameCube(listOf(FeatureRegistry.PKG_VIVO_GAMECUBE))
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 2. Global Root Floating FPS Pill Section (works on ANY app/game)
            item(key = "perf_root_overlay_title") {
                SmallTitle(text = strings.perfRootOverlaySection)
            }
            item(key = "perf_root_overlay_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = strings.perfRootOverlayDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        TextButton(
                            text = when {
                                overlayRecording -> strings.perfStopRecordingPillBtn
                                overlayRunning -> strings.perfCloseOverlayBtn
                                else -> strings.perfLaunchOverlayBtn
                            },
                            colors = if (overlayRunning) {
                                ButtonDefaults.textButtonColors()
                            } else {
                                ButtonDefaults.textButtonColorsPrimary()
                            },
                            onClick = {
                                if (overlayRunning) {
                                    PerfOverlayService.stopOverlay(context)
                                } else {
                                    if (!Settings.canDrawOverlays(context)) {
                                        Toast.makeText(context, strings.perfNeedOverlayPermToast, Toast.LENGTH_LONG).show()
                                        runCatching {
                                            context.startActivity(
                                                Intent(
                                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                                    Uri.parse("package:${context.packageName}"),
                                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                            )
                                        }
                                    } else {
                                        PerfOverlayService.startOverlay(context)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 3. Recorded Sessions History Section
            item(key = "perf_history_title") {
                SmallTitle(text = "${strings.perfHistorySection} (${allSessions.size})")
            }

            if (distinctApps.size > 1) {
                item(key = "perf_app_filter_row") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChipPill(
                            label = strings.perfFilterAll,
                            selected = selectedPkgFilter == null,
                            onClick = { selectedPkgFilter = null },
                        )
                        for ((pkg, name) in distinctApps) {
                            FilterChipPill(
                                label = name,
                                selected = selectedPkgFilter == pkg,
                                onClick = { selectedPkgFilter = pkg },
                            )
                        }
                    }
                }
            }

            if (filteredSessions.isEmpty()) {
                item(key = "perf_history_empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = AppIcons.Activity,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = strings.perfHistoryEmptyTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.perfHistoryEmptyDesc,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                items(filteredSessions, key = { it.id }) { session ->
                    SessionHistoryCard(
                        session = session,
                        onOpen = { openSessionId = session.id },
                        onDelete = { pendingDeleteSession = session },
                    )
                }
            }
        }
    }

    val del = pendingDeleteSession
    if (del != null) {
        OverlayDialog(
            show = true,
            onDismissRequest = { pendingDeleteSession = null },
            title = strings.perfDeleteConfirmTitle,
            summary = "${del.appName} (${del.durationSec}s)",
        ) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextButton(text = strings.cancel, onClick = { pendingDeleteSession = null }, modifier = Modifier.weight(1f))
                TextButton(
                    text = strings.perfDeleteBtn,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    onClick = {
                        PerfSessionStore.deleteSession(context, del.id)
                        pendingDeleteSession = null
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun FilterChipPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MiuixTheme.colorScheme.surfaceContainer,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
        )
    }
}

@Composable
private fun SessionHistoryCard(
    session: PerfSession,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val kpi = remember(session.id) { computePerfKpis(session.samples) }
    val appIcon = remember(session.packageName) { loadAppIconBitmap(context, session.packageName) }
    val dateLabel = remember(session.startedAtMs) {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(session.startedAtMs))
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpen)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (appIcon != null) {
                Image(
                    bitmap = appIcon,
                    contentDescription = session.appName,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.15f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = AppIcons.Activity,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = session.appName,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "$dateLabel · ${session.durationSec}s · ${session.profileTag}",
                    fontSize = 11.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "AVG ${PerfSessionCodec.formatDecimal(kpi.avgFps, 1)} FPS",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    if (kpi.avgPowerW > 0f) {
                        Text(
                            text = "${PerfSessionCodec.formatDecimal(kpi.avgPowerW, 2)}W",
                            fontSize = 12.sp,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                    if (kpi.maxBatTempC > 0f) {
                        Text(
                            text = "${PerfSessionCodec.formatDecimal(kpi.maxBatTempC, 1)}°C",
                            fontSize = 12.sp,
                            color = Color(0xFFF59E0B),
                        )
                    }
                }
                if (session.note.isNotBlank()) {
                    Text(
                        text = session.note,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    imageVector = AppIcons.Trash,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}
