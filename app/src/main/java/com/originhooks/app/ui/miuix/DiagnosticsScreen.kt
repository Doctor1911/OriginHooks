package com.originhooks.app.ui.miuix

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.diagnostics.DiagSeverity
import com.originhooks.app.diagnostics.DiagnosticsEngine
import com.originhooks.app.diagnostics.DiagnosticsReport
import com.originhooks.app.diagnostics.EnvCheckRow
import com.originhooks.app.diagnostics.FeatureDiagItem
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TextField
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val TELEGRAM_REPORT_URL = "https://t.me/The_Doctor_N"
private const val GITHUB_ISSUES_URL = "https://github.com/Doctor1911/OriginHooks/issues/new"

@Composable
fun DiagnosticsScreen(
    onForceStopPackages: (List<String>) -> Unit,
    onOpenUrl: (String) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f

    var includeRootLogs by rememberSaveable { mutableStateOf(false) }
    var isRunning by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<DiagnosticsReport?>(null) }
    // 0 = Enabled only, 1 = Issues only (FAIL/WARN), 2 = All features
    var filterMode by rememberSaveable { mutableIntStateOf(0) }
    var expandedIds by remember { mutableStateOf(emptySet<String>()) }
    var markedBrokenIds by remember { mutableStateOf(emptySet<String>()) }
    var inspectedFeatureIds by remember { mutableStateOf(emptySet<String>()) }
    var userNote by rememberSaveable { mutableStateOf("") }

    suspend fun runScanAndReturn(
        withRoot: Boolean = includeRootLogs,
        inspectIds: Set<String> = markedBrokenIds,
    ): DiagnosticsReport {
        isRunning = true
        return try {
            val res = DiagnosticsEngine.runDiagnostics(
                context = context,
                service = OriginHooksApplication.currentService,
                strings = strings,
                includeRootLogs = withRoot,
                inspectFeatureIds = inspectIds,
                userNote = userNote,
            )
            report = res
            inspectedFeatureIds = inspectIds
            expandedIds = (
                res.enabledItems
                    .filter { it.severity == DiagSeverity.FAIL }
                    .map { it.featureId } + inspectIds
                ).toSet()
            res
        } finally {
            isRunning = false
        }
    }

    fun triggerScan(
        withRoot: Boolean = includeRootLogs,
        inspectIds: Set<String> = markedBrokenIds,
    ) {
        if (isRunning) return
        scope.launch {
            runScanAndReturn(withRoot = withRoot, inspectIds = inspectIds)
        }
    }

    fun needsReflectionRefresh(): Boolean {
        val cur = report ?: return true
        if (includeRootLogs != cur.rootLogs.requested) return true
        if (markedBrokenIds.isEmpty()) return false
        return markedBrokenIds.any { it !in inspectedFeatureIds }
    }

    // Automatically run lightweight zero-root diagnostics on first open
    LaunchedEffect(Unit) {
        if (report == null && !isRunning) {
            triggerScan(withRoot = false)
        }
    }

    val saveReportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val base = if (needsReflectionRefresh() && !isRunning) {
                    runScanAndReturn(includeRootLogs, markedBrokenIds)
                } else {
                    report
                }
                val current = base?.copy(
                    userReportedFeatureIds = markedBrokenIds,
                    userNote = userNote.trim(),
                ) ?: return@launch
                DiagnosticsEngine.exportReportToUri(context, uri, current)
                    .onSuccess {
                        Toast.makeText(context, strings.diagSaveSuccessToast, Toast.LENGTH_SHORT).show()
                    }
                    .onFailure { err ->
                        Toast.makeText(
                            context,
                            "${strings.diagSaveFailPrefix}: ${err.message}",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
            }
        }
    }

    val filteredFeatures = remember(report, filterMode) {
        val r = report ?: return@remember emptyList()
        when (filterMode) {
            1 -> r.enabledItems.filter { it.severity == DiagSeverity.FAIL || it.severity == DiagSeverity.WARN }
            2 -> r.featureItems
            else -> r.enabledItems
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.diagScreenTitle,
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
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Hero Summary & Controls Card
            item {
                val cur = report
                val overallSeverity = when {
                    cur == null -> DiagSeverity.IDLE
                    cur.failCount > 0 || !cur.env.isLsposedActive -> DiagSeverity.FAIL
                    cur.warnCount > 0 || !cur.env.remotePrefsSyncOk -> DiagSeverity.WARN
                    else -> DiagSeverity.PASS
                }
                val (bannerBg, bannerFg, dotColor) = severityBannerColors(overallSeverity, isDark)

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(bannerBg)
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(10.dp)
                                    .clip(CircleShape)
                                    .background(dotColor),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when {
                                        isRunning -> strings.diagScanningTitle
                                        cur == null -> strings.diagReadyTitle
                                        overallSeverity == DiagSeverity.FAIL -> "${strings.diagSummaryHasErrors} (${cur.failCount})"
                                        overallSeverity == DiagSeverity.WARN -> "${strings.diagSummaryHasWarnings} (${cur.warnCount})"
                                        else -> strings.diagSummaryAllGood
                                    },
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.SemiBold,
                                    color = bannerFg,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = if (cur != null) {
                                        "${cur.env.originOsVersion} (API ${cur.env.sdkInt}) • " +
                                            "${if (cur.env.isLsposedActive) "${cur.env.frameworkName.ifBlank { "LSPosed" }} API ${cur.env.apiVersion}" else "LSPosed OFF"} • ${cur.durationMs}ms"
                                    } else {
                                        strings.diagReadyDesc
                                    },
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = bannerFg.copy(alpha = 0.85f),
                                )
                            }
                        }

                        if (cur != null) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DiagStatPill(
                                    label = strings.diagStatusPass,
                                    count = cur.passCount,
                                    severity = DiagSeverity.PASS,
                                    isDark = isDark,
                                    modifier = Modifier.weight(1f),
                                )
                                DiagStatPill(
                                    label = strings.diagStatusWarn,
                                    count = cur.warnCount,
                                    severity = DiagSeverity.WARN,
                                    isDark = isDark,
                                    modifier = Modifier.weight(1f),
                                )
                                DiagStatPill(
                                    label = strings.diagStatusIdle,
                                    count = cur.idleCount,
                                    severity = DiagSeverity.IDLE,
                                    isDark = isDark,
                                    modifier = Modifier.weight(1f),
                                )
                                DiagStatPill(
                                    label = strings.diagStatusFail,
                                    count = cur.failCount,
                                    severity = DiagSeverity.FAIL,
                                    isDark = isDark,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    SwitchPreference(
                        title = strings.diagIncludeRootTitle,
                        summary = strings.diagIncludeRootDesc,
                        checked = includeRootLogs,
                        onCheckedChange = { includeRootLogs = it },
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
                    ) {
                        TextButton(
                            text = if (isRunning) strings.diagRunningBtn else if (cur == null) strings.diagRunBtn else strings.diagRerunBtn,
                            enabled = !isRunning,
                            onClick = { triggerScan(includeRootLogs) },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 2. Environment & Scope Checks
            val curReport = report
            if (curReport != null) {
                item {
                    SmallTitle(text = strings.diagEnvSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        curReport.envChecks.forEachIndexed { idx, row ->
                            if (idx > 0) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            EnvCheckItemRow(row = row, isDark = isDark)
                        }
                    }
                }

                // 3. Per-Feature Diagnostic List
                item {
                    SmallTitle(text = "${strings.diagFeaturesSection} (${filteredFeatures.size})")
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DiagFilterChip(
                            text = "${strings.diagFilterEnabled} (${curReport.enabledItems.size})",
                            selected = filterMode == 0,
                            onClick = { filterMode = 0 },
                        )
                        DiagFilterChip(
                            text = "${strings.diagFilterIssues} (${curReport.failCount + curReport.warnCount})",
                            selected = filterMode == 1,
                            onClick = { filterMode = 1 },
                        )
                        DiagFilterChip(
                            text = "${strings.diagFilterAll} (${curReport.featureItems.size})",
                            selected = filterMode == 2,
                            onClick = { filterMode = 2 },
                        )
                    }
                }

                if (filteredFeatures.isEmpty()) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = if (filterMode == 1) strings.diagNoIssuesFound else strings.diagNoEnabledFeatures,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.padding(16.dp),
                            )
                        }
                    }
                } else {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            filteredFeatures.forEachIndexed { idx, item ->
                                if (idx > 0) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                                val expanded = item.featureId in expandedIds
                                val isMarked = item.featureId in markedBrokenIds
                                FeatureDiagRow(
                                    item = item,
                                    expanded = expanded,
                                    isMarkedBroken = isMarked,
                                    isDark = isDark,
                                    onToggleExpand = {
                                        expandedIds = if (expanded) {
                                            expandedIds - item.featureId
                                        } else {
                                            expandedIds + item.featureId
                                        }
                                    },
                                    onToggleMarkBroken = {
                                        markedBrokenIds = if (isMarked) {
                                            markedBrokenIds - item.featureId
                                        } else {
                                            markedBrokenIds + item.featureId
                                        }
                                    },
                                    onForceStop = { pkgs -> onForceStopPackages(pkgs) },
                                )
                            }
                        }
                    }
                }

                // 4. Export & Send Report Card
                item {
                    val effectiveReport = curReport.copy(
                        userReportedFeatureIds = markedBrokenIds,
                        userNote = userNote.trim(),
                    )
                    val totalInspectedClasses = DiagnosticsEngine
                        .collectRelevantInspections(effectiveReport)
                        .values
                        .sumOf { it.size }
                    SmallTitle(text = strings.diagExportSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = strings.diagUserIssueHint,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )

                            if (markedBrokenIds.isNotEmpty()) {
                                val markedTitles = curReport.featureItems
                                    .filter { it.featureId in markedBrokenIds }
                                    .joinToString(", ") { it.title }
                                Text(
                                    text = "${strings.diagMarkedCountPrefix} (${markedBrokenIds.size}): $markedTitles",
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.Medium,
                                    color = severityBannerColors(DiagSeverity.FAIL, isDark).second,
                                )
                                TextButton(
                                    text = if (isRunning) {
                                        strings.diagRunningBtn
                                    } else {
                                        "${strings.diagInspectClassesBtn} (${markedBrokenIds.size})"
                                    },
                                    enabled = !isRunning,
                                    onClick = { triggerScan(includeRootLogs, markedBrokenIds) },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }

                            if (totalInspectedClasses > 0) {
                                Text(
                                    text = "${strings.diagInspectedReadyPrefix}: $totalInspectedClasses classes",
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = severityBannerColors(DiagSeverity.PASS, isDark).second,
                                )
                            }

                            TextField(
                                value = userNote,
                                onValueChange = { if (it.length <= 400) userNote = it },
                                label = strings.diagUserNoteLabel,
                                maxLines = 3,
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Text(
                                text = strings.diagPrivacyNote,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )

                            TextButton(
                                text = if (isRunning) strings.diagRunningBtn else strings.diagShareBtn,
                                enabled = !isRunning,
                                onClick = {
                                    scope.launch {
                                        val latest = if (needsReflectionRefresh()) {
                                            runScanAndReturn(includeRootLogs, markedBrokenIds)
                                        } else {
                                            effectiveReport
                                        }.copy(
                                            userReportedFeatureIds = markedBrokenIds,
                                            userNote = userNote.trim(),
                                        )
                                        DiagnosticsEngine.shareReportFile(
                                            context = context,
                                            report = latest,
                                            chooserTitle = strings.diagShareChooserTitle,
                                        ).onFailure { err ->
                                            Toast.makeText(
                                                context,
                                                "${strings.diagSaveFailPrefix}: ${err.message}",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            TextButton(
                                text = strings.diagSaveFileBtn,
                                enabled = !isRunning,
                                onClick = {
                                    runCatching {
                                        saveReportLauncher.launch(DiagnosticsEngine.defaultReportFileName())
                                    }.onFailure { err ->
                                        Toast.makeText(
                                            context,
                                            "${strings.diagSaveFailPrefix}: ${err.message}",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )

                            HorizontalDivider()

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                TextButton(
                                    text = "Telegram",
                                    onClick = { onOpenUrl(TELEGRAM_REPORT_URL) },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = "GitHub Issues",
                                    onClick = { onOpenUrl(GITHUB_ISSUES_URL) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagStatPill(
    label: String,
    count: Int,
    severity: DiagSeverity,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val (bg, fg, _) = severityBannerColors(severity, isDark)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .padding(vertical = 8.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = count.toString(),
            style = MiuixTheme.textStyles.headline1,
            fontWeight = FontWeight.Bold,
            color = fg,
        )
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = fg.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DiagFilterChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.surfaceContainerHigh
    }
    val fg = if (selected) {
        MiuixTheme.colorScheme.onPrimary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    Text(
        text = text,
        style = MiuixTheme.textStyles.footnote1,
        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
        color = fg,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

@Composable
private fun EnvCheckItemRow(
    row: EnvCheckRow,
    isDark: Boolean,
) {
    val (_, fg, dotColor) = severityBannerColors(row.severity, isDark)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(8.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = row.title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = row.detail,
                style = MiuixTheme.textStyles.footnote1,
                color = if (row.severity == DiagSeverity.PASS) {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                } else {
                    fg
                },
            )
        }
    }
}

@Composable
private fun FeatureDiagRow(
    item: FeatureDiagItem,
    expanded: Boolean,
    isMarkedBroken: Boolean,
    isDark: Boolean,
    onToggleExpand: () -> Unit,
    onToggleMarkBroken: () -> Unit,
    onForceStop: (List<String>) -> Unit,
) {
    val strings = LocalAppStrings.current
    val (badgeBg, badgeFg, _) = severityBannerColors(item.severity, isDark)
    val badgeText = when {
        !item.enabled -> strings.diagStatusOff
        item.severity == DiagSeverity.PASS -> strings.diagStatusPass
        item.severity == DiagSeverity.WARN -> strings.diagStatusWarn
        item.severity == DiagSeverity.FAIL -> strings.diagStatusFail
        else -> strings.diagStatusIdle
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = item.summary,
                    style = MiuixTheme.textStyles.footnote1,
                    color = if (item.severity == DiagSeverity.FAIL || item.severity == DiagSeverity.WARN) {
                        badgeFg
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = if (expanded) 5 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = badgeText,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = badgeFg,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(badgeBg)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                imageVector = if (expanded) AppIcons.ChevronDown else AppIcons.ChevronRight,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(16.dp),
            )
        }

        if (expanded) {
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f))
                    .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "ID: ${item.featureId} • Hooks: ${item.hooksInstalled} • Hits: ${item.totalHits}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                if (item.hookHits.isNotEmpty()) {
                    val sortedHooks = item.hookHits.entries.sortedBy { it.key }
                    val shown = sortedHooks.take(8)
                    val moreCount = (sortedHooks.size - shown.size).coerceAtLeast(0)
                    shown.forEach { (hName, hits) ->
                        Text(
                            text = "• $hName [hits=$hits]",
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (hits == 0) {
                                severityBannerColors(DiagSeverity.WARN, isDark).second
                            } else {
                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                            },
                        )
                    }
                    if (moreCount > 0) {
                        Text(
                            text = "  (+$moreCount hooks in .txt report)",
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
                if (item.classInspections.isNotEmpty()) {
                    val foundCount = item.classInspections.count { it.found }
                    val missingCount = item.classInspections.size - foundCount
                    Text(
                        text = "Reflection: ${item.classInspections.size} classes (found=$foundCount, missing=$missingCount)",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = if (missingCount > 0) {
                            severityBannerColors(DiagSeverity.WARN, isDark).second
                        } else {
                            severityBannerColors(DiagSeverity.PASS, isDark).second
                        },
                    )
                }
                if (item.targetProcesses.isNotEmpty()) {
                    Text(
                        text = "${strings.diagDetailTargets}: ${item.targetProcesses.joinToString(", ")}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (item.respondingProcesses.isNotEmpty()) {
                    Text(
                        text = "${strings.diagDetailResponding}: ${item.respondingProcesses.joinToString(", ")}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (item.missingRequiredScopes.isNotEmpty()) {
                    Text(
                        text = "${strings.diagMissingScopePrefix}: ${item.missingRequiredScopes.joinToString(", ")}",
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Medium,
                        color = severityBannerColors(DiagSeverity.FAIL, isDark).second,
                    )
                }
                if (item.missingOptionalScopes.isNotEmpty()) {
                    Text(
                        text = "${strings.diagOptionalScopeMissing}: ${item.missingOptionalScopes.joinToString(", ")}",
                        style = MiuixTheme.textStyles.footnote1,
                        color = severityBannerColors(DiagSeverity.WARN, isDark).second,
                    )
                }
                item.errors.forEach { err ->
                    Text(
                        text = "ERR: $err",
                        style = MiuixTheme.textStyles.footnote1,
                        color = severityBannerColors(DiagSeverity.FAIL, isDark).second,
                    )
                }
                item.warnings.forEach { warn ->
                    Text(
                        text = "WARN: $warn",
                        style = MiuixTheme.textStyles.footnote1,
                        color = severityBannerColors(DiagSeverity.WARN, isDark).second,
                    )
                }
                item.infos.take(2).forEach { info ->
                    Text(
                        text = "INFO: $info",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                if (item.enabled && item.forceStopPackages.isNotEmpty() &&
                    (item.severity == DiagSeverity.FAIL || item.severity == DiagSeverity.IDLE || item.severity == DiagSeverity.WARN)
                ) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        text = "${strings.diagForceStopTargetBtn} (${item.forceStopPackages.joinToString(", ")})",
                        onClick = { onForceStop(item.forceStopPackages) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (item.enabled) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        text = if (isMarkedBroken) strings.diagUnmarkBrokenBtn else strings.diagMarkBrokenBtn,
                        onClick = onToggleMarkBroken,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

private fun severityBannerColors(severity: DiagSeverity, isDark: Boolean): Triple<Color, Color, Color> {
    return when (severity) {
        DiagSeverity.PASS -> if (isDark) {
            Triple(Color(0xFF172E22), Color(0xFF8CE6B2), Color(0xFF3CC97F))
        } else {
            Triple(Color(0xFFE3F5EB), Color(0xFF14532D), Color(0xFF16A34A))
        }
        DiagSeverity.WARN -> if (isDark) {
            Triple(Color(0xFF3E3219), Color(0xFFF6D28B), Color(0xFFE5A93C))
        } else {
            Triple(Color(0xFFFEF3C7), Color(0xFF78350F), Color(0xFFD97706))
        }
        DiagSeverity.FAIL -> if (isDark) {
            Triple(Color(0xFF3E1C1E), Color(0xFFFFA3A8), Color(0xFFEF4444))
        } else {
            Triple(Color(0xFFFEE2E2), Color(0xFF7F1D1D), Color(0xFFDC2626))
        }
        DiagSeverity.IDLE -> if (isDark) {
            Triple(Color(0xFF272A30), Color(0xFFB4BDC9), Color(0xFF8C96A5))
        } else {
            Triple(Color(0xFFEDF0F5), Color(0xFF475569), Color(0xFF64748B))
        }
    }
}
