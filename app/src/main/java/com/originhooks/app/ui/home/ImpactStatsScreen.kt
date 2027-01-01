package com.originhooks.app.ui.home

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.impact.ImpactStore
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.abs

@Composable
fun ImpactStatsScreen(
    state: OriginHooksUiState,
    onOpenSetupCard: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val isBypassEnabled = remember(state.features) {
        state.features.firstOrNull { it.feature.id == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE }?.isEnabled == true
    }
    val enabledFeatureIds = remember(state.features) {
        state.features.filter { it.isEnabled }.map { it.feature.id }.toSet()
    }
    val telemetry = rememberLiveDeviceTelemetry(isAutoBypassEnabled = isBypassEnabled)
    val impact = rememberImpactSnapshot()
    var showResetDialog by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.impactScreenTitle,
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
                    IconButton(onClick = onOpenSetupCard) {
                        Icon(
                            imageVector = AppIcons.Share,
                            contentDescription = strings.setupCardOpenBtn,
                            tint = MiuixTheme.colorScheme.primary,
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
            // 1. Live Hardware Power & Thermal Section
            item(key = "stats_hw_title") {
                SmallTitle(text = strings.impactHardwareSection)
            }
            item(key = "stats_hw_card") {
                val powerText = if (telemetry.isBypassActive) {
                    "0.0 W (${strings.liveStateBypass})"
                } else if (!telemetry.hasValidPower) {
                    "--"
                } else {
                    val wSign = if (telemetry.watts > 0.05f) "+" else if (telemetry.watts < -0.05f) "−" else ""
                    val maSign = if (telemetry.signedMa > 0) "+" else ""
                    String.format(Locale.US, "%s%.1f W · %s%d mA", wSign, abs(telemetry.watts), maSign, telemetry.signedMa)
                }
                val tempText = if (telemetry.tempC > 0f) {
                    String.format(Locale.US, "%.1f°C · %d%%", telemetry.tempC, telemetry.batteryPct)
                } else {
                    "${telemetry.batteryPct}%"
                }
                val voltText = if (telemetry.voltageMv > 0) {
                    val suffix = if (telemetry.isDualCell) " · 2S" else ""
                    String.format(Locale.US, "%.2f V (%d mV%s)", telemetry.voltageMv / 1000f, telemetry.voltageMv, suffix)
                } else {
                    "--"
                }
                val ramText = if (telemetry.totalRamMb > 0) {
                    String.format(
                        Locale.US,
                        "%.1f / %.1f GB",
                        telemetry.usedRamMb / 1024f,
                        telemetry.totalRamMb / 1024f,
                    )
                } else {
                    "--"
                }
                val nodeLabel = when (telemetry.bypassNodeState) {
                    AutoBypassChargeHook.STATE_READY -> strings.bypassNodeReady
                    AutoBypassChargeHook.STATE_PARTIAL -> strings.bypassNodePartial
                    AutoBypassChargeHook.STATE_DENIED -> strings.bypassNodeFailed
                    AutoBypassChargeHook.STATE_UNSUPPORTED -> strings.bypassNodeUnsupported
                    else -> strings.bypassNodeUnchecked
                }

                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        StatKeyValueRow(strings.livePowerLabel, powerText)
                        HorizontalDivider()
                        StatKeyValueRow(strings.liveTempLabel, tempText)
                        HorizontalDivider()
                        StatKeyValueRow(strings.impactVoltageLabel, voltText)
                        HorizontalDivider()
                        StatKeyValueRow(strings.impactRamLabel, ramText)
                        HorizontalDivider()
                        StatKeyValueRow(strings.impactBypassNodeLabel, nodeLabel)
                    }
                }
            }

            // 2. Summary Banner (Today + All-time + Bypass Duration)
            item(key = "stats_summary_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        SummaryCounterColumn(
                            label = strings.impactTodayLabel,
                            value = impact.todayEventTotal.toString(),
                            accent = MiuixTheme.colorScheme.onSurface,
                        )
                        SummaryCounterColumn(
                            label = strings.impactAllTimeLabel,
                            value = impact.allTimeEventTotal.toString(),
                            accent = MiuixTheme.colorScheme.primary,
                        )
                        SummaryCounterColumn(
                            label = strings.liveStateBypass,
                            value = formatDurationMinutes(impact.totalBypassMinutes, strings),
                            accent = Color(0xFF059669),
                        )
                    }
                }
            }

            // 3. Detailed Hook Activity Breakdown (all 9 metrics)
            item(key = "stats_hooks_title") {
                SmallTitle(text = strings.impactHooksSection)
            }
            item(key = "stats_hooks_card") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                    ) {
                        ImpactMetric.entries.forEachIndexed { index, metric ->
                            if (index > 0) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            val todayVal = impact.todayOf(metric)
                            val totalVal = impact.totalOf(metric)
                            val todayStr = if (metric.isDurationMinutes) {
                                formatDurationMinutes(todayVal, strings)
                            } else {
                                todayVal.toString()
                            }
                            val totalStr = if (metric.isDurationMinutes) {
                                formatDurationMinutes(totalVal, strings)
                            } else {
                                totalVal.toString()
                            }
                            val featureOn = metric.featureId in enabledFeatureIds
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (featureOn) {
                                                MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                            } else {
                                                MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = metricIcon(metric),
                                        contentDescription = null,
                                        tint = if (featureOn) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                        modifier = Modifier.size(17.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = metricFullTitle(metric, strings),
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(
                                                if (featureOn) {
                                                    Color(0xFF10B981).copy(alpha = 0.14f)
                                                } else {
                                                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.06f)
                                                },
                                            )
                                            .padding(horizontal = 7.dp, vertical = 1.dp),
                                    ) {
                                        Text(
                                            text = if (featureOn) strings.impactHookActiveTag else strings.impactHookOffTag,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (featureOn) {
                                                Color(0xFF059669)
                                            } else {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            },
                                        )
                                    }
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = totalStr,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = if (totalVal > 0L) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                    )
                                    Text(
                                        text = "${strings.impactTodayLabel}: $todayStr",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Actions: Setup Card + Reset
            item(key = "stats_actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(
                        text = strings.setupCardOpenBtn,
                        onClick = onOpenSetupCard,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    TextButton(
                        text = strings.impactResetBtn,
                        onClick = { showResetDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    OverlayDialog(
        show = showResetDialog,
        onDismissRequest = { showResetDialog = false },
        title = strings.impactResetConfirmTitle,
        summary = strings.impactResetConfirmBody,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = strings.cancel,
                onClick = { showResetDialog = false },
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = strings.impactResetBtn,
                onClick = {
                    ImpactStore.resetAll(context)
                    showResetDialog = false
                    Toast.makeText(context, strings.impactResetDoneToast, Toast.LENGTH_SHORT).show()
                },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatKeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun SummaryCounterColumn(
    label: String,
    value: String,
    accent: Color,
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
