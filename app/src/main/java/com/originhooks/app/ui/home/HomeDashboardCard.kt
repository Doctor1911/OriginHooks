package com.originhooks.app.ui.home

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.impact.ImpactMetric
import com.originhooks.app.impact.ImpactSnapshot
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksActions
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.abs

const val HOME_IMPACT_STATS_ROUTE = "__home_impact_stats__"
const val HOME_SETUP_CARD_ROUTE = "__home_setup_card__"

internal fun metricShortLabel(metric: ImpactMetric, strings: AppStrings): String = when (metric) {
    ImpactMetric.OTA_BLOCKED -> strings.impactMetricOtaShort
    ImpactMetric.CN_PROMPTS_BLOCKED -> strings.impactMetricCnShort
    ImpactMetric.HEADSUP_BLOCKED -> strings.impactMetricHeadsUpShort
    ImpactMetric.SILENT_REBOOT_BLOCKED -> strings.impactMetricSilentRebootShort
    ImpactMetric.BYPASS_SESSIONS -> strings.impactMetricBypassSessionsShort
    ImpactMetric.BYPASS_MINUTES -> strings.impactMetricBypassMinutesShort
    ImpactMetric.FCM_WAKES -> strings.impactMetricFcmShort
    ImpactMetric.ACCESSIBILITY_SAVED -> strings.impactMetricA11yShort
    ImpactMetric.ISLAND_TRACKS -> strings.impactMetricIslandTracksShort
}

internal fun metricFullTitle(metric: ImpactMetric, strings: AppStrings): String = when (metric) {
    ImpactMetric.OTA_BLOCKED -> strings.impactMetricOtaTitle
    ImpactMetric.CN_PROMPTS_BLOCKED -> strings.impactMetricCnTitle
    ImpactMetric.HEADSUP_BLOCKED -> strings.impactMetricHeadsUpTitle
    ImpactMetric.SILENT_REBOOT_BLOCKED -> strings.impactMetricSilentRebootTitle
    ImpactMetric.BYPASS_SESSIONS -> strings.impactMetricBypassSessionsTitle
    ImpactMetric.BYPASS_MINUTES -> strings.impactMetricBypassMinutesTitle
    ImpactMetric.FCM_WAKES -> strings.impactMetricFcmTitle
    ImpactMetric.ACCESSIBILITY_SAVED -> strings.impactMetricA11yTitle
    ImpactMetric.ISLAND_TRACKS -> strings.impactMetricIslandTracksTitle
}

internal fun metricIcon(metric: ImpactMetric): ImageVector = when (metric) {
    ImpactMetric.OTA_BLOCKED -> AppIcons.Shield
    ImpactMetric.CN_PROMPTS_BLOCKED -> AppIcons.Shield
    ImpactMetric.HEADSUP_BLOCKED -> AppIcons.Close
    ImpactMetric.SILENT_REBOOT_BLOCKED -> AppIcons.PowerStop
    ImpactMetric.BYPASS_SESSIONS -> AppIcons.Bolt
    ImpactMetric.BYPASS_MINUTES -> AppIcons.Bolt
    ImpactMetric.FCM_WAKES -> AppIcons.Refresh
    ImpactMetric.ACCESSIBILITY_SAVED -> AppIcons.CheckCircle
    ImpactMetric.ISLAND_TRACKS -> AppIcons.MusicNote
}

/**
 * Compact Live Power/Thermal + Hook Impact Summary card placed on the Home tab
 * for both MIUIX and Material 3 shells, with 1-tap entry to Stats Details and Setup Card Studio.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeLiveDashboardCard(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    telemetry: LiveDeviceTelemetry,
    impact: ImpactSnapshot,
    isMaterial: Boolean,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    val hasGlobalBg = state.settings.hasGlobalBackground

    val primaryColor = if (isMaterial) MaterialTheme.colorScheme.primary else MiuixTheme.colorScheme.primary
    val onSurface = if (isMaterial) MaterialTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurface
    val subText = if (isMaterial) MaterialTheme.colorScheme.onSurfaceVariant else MiuixTheme.colorScheme.onSurfaceVariantSummary

    val pillBg = if (isDark) {
        Color.White.copy(alpha = if (hasGlobalBg) 0.08f else 0.06f)
    } else {
        Color.Black.copy(alpha = if (hasGlobalBg) 0.055f else 0.042f)
    }

    val powerColor = when {
        telemetry.isBypassActive -> Color(0xFF06D6A0)
        telemetry.isPlugged && telemetry.watts >= 18f -> Color(0xFFF59E0B)
        telemetry.isPlugged && telemetry.watts > 0.4f -> Color(0xFF38BDF8)
        else -> onSurface
    }
    val tempColor = when {
        telemetry.tempC >= 41f -> Color(0xFFFF4D6D)
        telemetry.tempC >= 38f -> Color(0xFFF59E0B)
        telemetry.tempC > 0f -> Color(0xFF22C55E)
        else -> subText
    }
    val stateLabel = when {
        telemetry.isBypassActive -> strings.liveStateBypass
        telemetry.isPlugged && telemetry.isFull -> strings.liveStateFull
        telemetry.isPlugged && telemetry.watts >= 18f -> strings.liveStateFastCharge
        telemetry.isPlugged && telemetry.isCharging -> strings.liveStateCharging
        else -> strings.liveStateDischarging
    }
    val powerMainText = when {
        telemetry.isBypassActive -> "0.0 W"
        !telemetry.hasValidPower -> "-- W"
        else -> {
            val sign = if (telemetry.watts > 0.05f) "+" else if (telemetry.watts < -0.05f) "−" else ""
            String.format(Locale.US, "%s%.1f W", sign, abs(telemetry.watts))
        }
    }
    val powerSubText = when {
        telemetry.isBypassActive -> strings.liveStateBypass
        telemetry.signedMa == 0 -> "${telemetry.voltageMv} mV"
        else -> {
            val sign = if (telemetry.signedMa > 0) "+" else ""
            "${sign}${telemetry.signedMa} mA"
        }
    }
    val tempMainText = if (telemetry.tempC > 0f) {
        String.format(Locale.US, "%.1f°C", telemetry.tempC)
    } else {
        "--°C"
    }
    val stateSubText = if (telemetry.isMusicPlaying) {
        strings.liveMusicPlayingTag
    } else {
        "${telemetry.batteryPct}%"
    }

    val topMetrics = impact.topActiveMetrics(limit = 3)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val chevronRotation by animateFloatAsState(
        targetValue = if (expanded) 270f else 90f,
        animationSpec = tween(durationMillis = 220),
        label = "home_dashboard_chevron",
    )
    val collapsedSummary = buildString {
        append(powerMainText)
        append(" · ")
        append(tempMainText)
        if (impact.todayEventTotal > 0L) {
            append(" · ")
            append(String.format(Locale.US, strings.impactEventsFmt, impact.todayEventTotal))
        } else {
            append(" · ")
            append("${telemetry.batteryPct}%")
        }
    }

    val corner = if (isMaterial) 24.dp else 18.dp
    val surfaceColor = if (isMaterial) {
        val base = MaterialTheme.colorScheme.surfaceContainerLow
        if (hasGlobalBg) base.copy(alpha = cardAlpha) else base
    } else {
        val base = MiuixTheme.colorScheme.surfaceContainer
        if (hasGlobalBg) base.copy(alpha = cardAlpha) else base
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(surfaceColor)
            .then(
                if (hasGlobalBg) {
                    Modifier.border(
                        width = 0.75.dp,
                        color = Color.White.copy(alpha = if (isDark) 0.14f else 0.55f),
                        shape = RoundedCornerShape(corner),
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
        ) {
            // Section Header (tap to expand/collapse)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(primaryColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center,
                ) {
                    AdaptiveTinyIcon(
                        icon = AppIcons.Activity,
                        tint = primaryColor,
                        isMaterial = isMaterial,
                        size = 15.dp,
                    )
                }
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.weight(1f)) {
                    AdaptiveText(
                        text = strings.homeLiveSectionTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = onSurface,
                        isMaterial = isMaterial,
                    )
                    if (!expanded) {
                        Spacer(Modifier.height(1.dp))
                        AdaptiveText(
                            text = collapsedSummary,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = subText,
                            isMaterial = isMaterial,
                        )
                    }
                }
                if (telemetry.isBypassActive) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF06D6A0).copy(alpha = 0.16f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    ) {
                        AdaptiveText(
                            text = "BYPASS",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF059669),
                            isMaterial = isMaterial,
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                AdaptiveTinyIcon(
                    icon = AppIcons.ChevronRight,
                    tint = subText,
                    isMaterial = isMaterial,
                    size = 18.dp,
                    modifier = Modifier.rotate(chevronRotation),
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(180)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(140)),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // 3 Live Metric Tiles (Power · Thermal · Status)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        LiveMetricTile(
                            label = strings.livePowerLabel,
                            value = powerMainText,
                            sub = powerSubText,
                            accent = powerColor,
                            bg = pillBg,
                            subColor = subText,
                            isMaterial = isMaterial,
                            modifier = Modifier.weight(1f),
                        )
                        LiveMetricTile(
                            label = strings.liveTempLabel,
                            value = tempMainText,
                            sub = "${telemetry.batteryPct}%",
                            accent = tempColor,
                            bg = pillBg,
                            subColor = subText,
                            isMaterial = isMaterial,
                            modifier = Modifier.weight(1f),
                        )
                        LiveMetricTile(
                            label = strings.liveStateLabel,
                            value = stateLabel,
                            sub = stateSubText,
                            accent = if (telemetry.isMusicPlaying) Color(0xFFA78BFA) else primaryColor,
                            bg = pillBg,
                            subColor = subText,
                            isMaterial = isMaterial,
                            modifier = Modifier.weight(1f),
                        )
                    }

                    HorizontalDivider()

                    // Impact Stats Summary Strip (clickable -> ImpactStatsScreen)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { actions.onOpenFeatureSettings(HOME_IMPACT_STATS_ROUTE) }
                            .padding(vertical = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Column {
                                    AdaptiveText(
                                        text = strings.impactTodayLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = subText,
                                        isMaterial = isMaterial,
                                    )
                                    AdaptiveText(
                                        text = String.format(Locale.US, strings.impactEventsFmt, impact.todayEventTotal),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = onSurface,
                                        isMaterial = isMaterial,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(24.dp)
                                        .background(subText.copy(alpha = 0.22f)),
                                )
                                Column {
                                    AdaptiveText(
                                        text = strings.impactAllTimeLabel,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = subText,
                                        isMaterial = isMaterial,
                                    )
                                    AdaptiveText(
                                        text = String.format(Locale.US, strings.impactEventsFmt, impact.allTimeEventTotal),
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = primaryColor,
                                        isMaterial = isMaterial,
                                    )
                                }
                            }
                            AdaptiveTinyIcon(
                                icon = AppIcons.ChevronRight,
                                tint = subText,
                                isMaterial = isMaterial,
                                size = 18.dp,
                            )
                        }

                        if (topMetrics.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (metric in topMetrics) {
                                    val value = impact.totalOf(metric)
                                    val formattedVal = if (metric.isDurationMinutes) {
                                        formatDurationMinutes(value, strings)
                                    } else {
                                        value.toString()
                                    }
                                    Row(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(pillBg)
                                            .padding(horizontal = 9.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        AdaptiveTinyIcon(
                                            icon = metricIcon(metric),
                                            tint = primaryColor,
                                            isMaterial = isMaterial,
                                            size = 12.dp,
                                        )
                                        AdaptiveText(
                                            text = "${metricShortLabel(metric, strings)}: $formattedVal",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = onSurface,
                                            isMaterial = isMaterial,
                                        )
                                    }
                                }
                            }
                        } else {
                            AdaptiveText(
                                text = strings.impactEmptyHint,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                color = subText,
                                isMaterial = isMaterial,
                                maxLines = 2,
                            )
                        }
                    }

                    // Action Buttons Row: Stats Details + Create Setup Card
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DashboardActionButton(
                            icon = AppIcons.Activity,
                            label = strings.impactDetailsBtn,
                            primary = false,
                            primaryColor = primaryColor,
                            onSurface = onSurface,
                            pillBg = pillBg,
                            isMaterial = isMaterial,
                            onClick = { actions.onOpenFeatureSettings(HOME_IMPACT_STATS_ROUTE) },
                            modifier = Modifier.weight(1f),
                        )
                        DashboardActionButton(
                            icon = AppIcons.Share,
                            label = strings.setupCardOpenBtn,
                            primary = true,
                            primaryColor = primaryColor,
                            onSurface = onSurface,
                            pillBg = pillBg,
                            isMaterial = isMaterial,
                            onClick = { actions.onOpenFeatureSettings(HOME_SETUP_CARD_ROUTE) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveMetricTile(
    label: String,
    value: String,
    sub: String,
    accent: Color,
    bg: Color,
    subColor: Color,
    isMaterial: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(13.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 9.dp),
    ) {
        AdaptiveText(
            text = label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            color = subColor,
            isMaterial = isMaterial,
            maxLines = 1,
        )
        Spacer(Modifier.height(3.dp))
        AdaptiveText(
            text = value,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = accent,
            isMaterial = isMaterial,
            maxLines = 1,
        )
        Spacer(Modifier.height(1.dp))
        AdaptiveText(
            text = sub,
            fontSize = 11.sp,
            fontWeight = FontWeight.Normal,
            color = subColor,
            isMaterial = isMaterial,
            maxLines = 1,
        )
    }
}

@Composable
private fun DashboardActionButton(
    icon: ImageVector,
    label: String,
    primary: Boolean,
    primaryColor: Color,
    onSurface: Color,
    pillBg: Color,
    isMaterial: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = if (primary) primaryColor.copy(alpha = 0.16f) else pillBg
    val fg = if (primary) primaryColor else onSurface
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        AdaptiveTinyIcon(icon = icon, tint = fg, isMaterial = isMaterial, size = 15.dp)
        Spacer(Modifier.width(6.dp))
        AdaptiveText(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            color = fg,
            isMaterial = isMaterial,
            maxLines = 1,
        )
    }
}

@Composable
private fun AdaptiveText(
    text: String,
    fontSize: androidx.compose.ui.unit.TextUnit,
    fontWeight: FontWeight,
    color: Color,
    isMaterial: Boolean,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
) {
    if (isMaterial) {
        MaterialText(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    } else {
        MiuixText(
            text = text,
            fontSize = fontSize,
            fontWeight = fontWeight,
            color = color,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
    }
}

@Composable
private fun AdaptiveTinyIcon(
    icon: ImageVector,
    tint: Color,
    isMaterial: Boolean,
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    if (isMaterial) {
        MaterialIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = modifier.size(size),
        )
    } else {
        MiuixIcon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = modifier.size(size),
        )
    }
}
