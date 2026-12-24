package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun RogRealtimeHudSettingsScreen(
    isFeatureEnabled: Boolean,
    isGameCubeScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var autoShow by remember { mutableStateOf(HookPreferences.isRogHudAutoShow(context, service)) }
    var sidebarBtn by remember { mutableStateOf(HookPreferences.isRogHudSidebarBtn(context, service)) }
    var touchThrough by remember { mutableStateOf(HookPreferences.isRogHudTouchThrough(context, service)) }
    var hudStyle by remember { mutableStateOf(HookPreferences.getRogHudStyle(context, service)) }
    var hudTheme by remember { mutableStateOf(HookPreferences.getRogHudTheme(context, service)) }
    var rgbSpeed by remember { mutableIntStateOf(HookPreferences.getRogHudRgbSpeed(context, service)) }
    var opacity by remember { mutableIntStateOf(HookPreferences.getRogHudOpacity(context, service)) }
    var scale by remember { mutableIntStateOf(HookPreferences.getRogHudScale(context, service)) }
    var refreshMs by remember { mutableIntStateOf(HookPreferences.getRogHudRefreshMs(context, service)) }
    var powerUnit by remember { mutableStateOf(HookPreferences.getRogHudPowerUnit(context, service)) }
    var showTime by remember { mutableStateOf(HookPreferences.isRogHudShowTime(context, service)) }
    var showFps by remember { mutableStateOf(HookPreferences.isRogHudShowFps(context, service)) }
    var showCpu by remember { mutableStateOf(HookPreferences.isRogHudShowCpu(context, service)) }
    var showCpuFreq by remember { mutableStateOf(HookPreferences.isRogHudShowCpuFreq(context, service)) }
    var showGpu by remember { mutableStateOf(HookPreferences.isRogHudShowGpu(context, service)) }
    var showGpuFreq by remember { mutableStateOf(HookPreferences.isRogHudShowGpuFreq(context, service)) }
    var showTemp by remember { mutableStateOf(HookPreferences.isRogHudShowTemp(context, service)) }
    var showCpuTemp by remember { mutableStateOf(HookPreferences.isRogHudShowCpuTemp(context, service)) }
    var showBattery by remember { mutableStateOf(HookPreferences.isRogHudShowBattery(context, service)) }
    var showPower by remember { mutableStateOf(HookPreferences.isRogHudShowPower(context, service)) }
    var showRam by remember { mutableStateOf(HookPreferences.isRogHudShowRam(context, service)) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.rogHudEditorTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Live Preview
            item {
                SmallTitle(text = strings.sbPreviewSection)
                RogHudLivePreviewCard(
                    style = hudStyle,
                    theme = hudTheme,
                    rgbSpeed = rgbSpeed,
                    opacityPercent = opacity,
                    scalePercent = scale,
                    powerUnit = powerUnit,
                    showTime = showTime,
                    showFps = showFps,
                    showCpu = showCpu,
                    showCpuFreq = showCpuFreq,
                    showGpu = showGpu,
                    showGpuFreq = showGpuFreq,
                    showTemp = showTemp,
                    showCpuTemp = showCpuTemp,
                    showBattery = showBattery,
                    showPower = showPower,
                    showRam = showRam,
                )
            }

            // Status & Scope
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    RogHudStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    RogHudStatusRow(
                        label = FeatureRegistry.PKG_VIVO_GAMECUBE,
                        value = if (isGameCubeScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isGameCubeScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            // GameCube & Display Behavior
            item {
                SmallTitle(text = strings.rogHudBehaviorSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.rogHudSidebarBtnTitle,
                        summary = strings.rogHudSidebarBtnDesc,
                        checked = sidebarBtn,
                        onCheckedChange = { checked ->
                            sidebarBtn = checked
                            HookPreferences.setRogHudSidebarBtn(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudAutoShowTitle,
                        summary = strings.rogHudAutoShowDesc,
                        checked = autoShow,
                        onCheckedChange = { checked ->
                            autoShow = checked
                            HookPreferences.setRogHudAutoShow(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudTouchThroughTitle,
                        summary = strings.rogHudTouchThroughDesc,
                        checked = touchThrough,
                        onCheckedChange = { checked ->
                            touchThrough = checked
                            HookPreferences.setRogHudTouchThrough(context, service, checked)
                        },
                    )
                }
            }

            // Layout & Theme Style
            item {
                SmallTitle(text = strings.rogHudAppearanceSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    // Style selector
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.rogHudStyleTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        val styles = listOf(
                            HookPreferences.ROG_STYLE_COMPACT to strings.rogHudStyleCompact,
                            HookPreferences.ROG_STYLE_DETAILED to strings.rogHudStyleDetailed,
                            HookPreferences.ROG_STYLE_GRAPH to strings.rogHudStyleGraph,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for ((key, label) in styles) {
                                val selected = hudStyle == key
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.surfaceVariant,
                                        )
                                        .clickable {
                                            hudStyle = key
                                            HookPreferences.setRogHudStyle(context, service, key)
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary
                                        else MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Theme accent selector
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.rogHudThemeTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        val themes = listOf(
                            Triple(HookPreferences.ROG_THEME_RED, strings.rogHudThemeRed, Color(0xFFFF2E4D)),
                            Triple(HookPreferences.ROG_THEME_GREEN, strings.rogHudThemeGreen, Color(0xFF00E676)),
                            Triple(HookPreferences.ROG_THEME_BLUE, strings.rogHudThemeBlue, Color(0xFF38BDF8)),
                            Triple(HookPreferences.ROG_THEME_MINIMAL, strings.rogHudThemeMinimal, Color(0xFFE5E7EB)),
                            Triple(HookPreferences.ROG_THEME_RGB, strings.rogHudThemeRgb, Color(0xFFA855F7)),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for ((key, label, dotColor) in themes) {
                                val selected = hudTheme == key
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                                            else MiuixTheme.colorScheme.surfaceVariant,
                                        )
                                        .border(
                                            width = if (selected) 1.5.dp else 0.dp,
                                            color = if (selected) dotColor else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp),
                                        )
                                        .clickable {
                                            hudTheme = key
                                            HookPreferences.setRogHudTheme(context, service, key)
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    if (key == HookPreferences.ROG_THEME_RGB) {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    Brush.sweepGradient(
                                                        listOf(
                                                            Color(0xFFFF2E4D),
                                                            Color(0xFFFF9900),
                                                            Color(0xFF00E676),
                                                            Color(0xFF00D4FF),
                                                            Color(0xFFA855F7),
                                                            Color(0xFFFF2E4D),
                                                        ),
                                                    ),
                                                ),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(dotColor),
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        text = label,
                                        fontSize = 10.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }

                        if (hudTheme == HookPreferences.ROG_THEME_RGB) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.sbRgbSpeedTitle,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$rgbSpeed/10",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Slider(
                                value = rgbSpeed.toFloat(),
                                onValueChange = { raw ->
                                    val next = raw.roundToInt().coerceIn(1, 10)
                                    if (next != rgbSpeed) {
                                        rgbSpeed = next
                                        HookPreferences.setRogHudRgbSpeed(context, service, next)
                                    }
                                },
                                valueRange = 1f..10f,
                                steps = 8,
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Background opacity
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.rogHudOpacityTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$opacity%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = opacity.toFloat(),
                            onValueChange = { raw ->
                                val next = ((raw / 5f).roundToInt() * 5).coerceIn(20, 95)
                                if (next != opacity) {
                                    opacity = next
                                    HookPreferences.setRogHudOpacity(context, service, next)
                                }
                            },
                            valueRange = 20f..95f,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // HUD Scale
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.rogHudScaleTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$scale%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = scale.toFloat(),
                            onValueChange = { raw ->
                                val next = ((raw / 5f).roundToInt() * 5).coerceIn(60, 130)
                                if (next != scale) {
                                    scale = next
                                    HookPreferences.setRogHudScale(context, service, next)
                                }
                            },
                            valueRange = 60f..130f,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Refresh rate slider (0.5s .. 3.0s, step 0.1s)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.rogHudRefreshTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = String.format(java.util.Locale.US, "%.1fs", refreshMs / 1000f),
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = (refreshMs / 100f).coerceIn(5f, 30f),
                            onValueChange = { raw ->
                                val nextMs = (raw.roundToInt().coerceIn(5, 30) * 100)
                                if (nextMs != refreshMs) {
                                    refreshMs = nextMs
                                    HookPreferences.setRogHudRefreshMs(context, service, nextMs)
                                }
                            },
                            valueRange = 5f..30f,
                            steps = 24,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    // Power unit selector
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.sbBatteryUnitTitle,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val units = listOf(
                                HookPreferences.ROG_POWER_UNIT_W to strings.sbBatteryUnitW,
                                HookPreferences.ROG_POWER_UNIT_MA to strings.sbBatteryUnitMa,
                            )
                            for ((unitKey, label) in units) {
                                val selected = powerUnit == unitKey
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.surfaceVariant,
                                        )
                                        .clickable {
                                            powerUnit = unitKey
                                            HookPreferences.setRogHudPowerUnit(context, service, unitKey)
                                        }
                                        .padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) MiuixTheme.colorScheme.onPrimary
                                        else MiuixTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Metrics to display (individual toggles)
            item {
                SmallTitle(text = strings.rogHudMetricsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.rogHudMetricTime,
                        checked = showTime,
                        onCheckedChange = { checked ->
                            showTime = checked
                            HookPreferences.setRogHudShowTime(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricFps,
                        checked = showFps,
                        onCheckedChange = { checked ->
                            showFps = checked
                            HookPreferences.setRogHudShowFps(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricCpu,
                        checked = showCpu,
                        onCheckedChange = { checked ->
                            showCpu = checked
                            HookPreferences.setRogHudShowCpu(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricCpuFreq,
                        checked = showCpuFreq,
                        onCheckedChange = { checked ->
                            showCpuFreq = checked
                            HookPreferences.setRogHudShowCpuFreq(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricGpu,
                        checked = showGpu,
                        onCheckedChange = { checked ->
                            showGpu = checked
                            HookPreferences.setRogHudShowGpu(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricGpuFreq,
                        checked = showGpuFreq,
                        onCheckedChange = { checked ->
                            showGpuFreq = checked
                            HookPreferences.setRogHudShowGpuFreq(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricTemp,
                        checked = showTemp,
                        onCheckedChange = { checked ->
                            showTemp = checked
                            HookPreferences.setRogHudShowTemp(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricCpuTemp,
                        checked = showCpuTemp,
                        onCheckedChange = { checked ->
                            showCpuTemp = checked
                            HookPreferences.setRogHudShowCpuTemp(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricBat,
                        checked = showBattery,
                        onCheckedChange = { checked ->
                            showBattery = checked
                            HookPreferences.setRogHudShowBattery(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricPower,
                        checked = showPower,
                        onCheckedChange = { checked ->
                            showPower = checked
                            HookPreferences.setRogHudShowPower(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.rogHudMetricRam,
                        checked = showRam,
                        onCheckedChange = { checked ->
                            showRam = checked
                            HookPreferences.setRogHudShowRam(context, service, checked)
                        },
                    )
                }
            }

            // Note
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.rogHudDetailNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RogHudLivePreviewCard(
    style: String,
    theme: String,
    rgbSpeed: Int,
    opacityPercent: Int,
    scalePercent: Int,
    powerUnit: String,
    showTime: Boolean,
    showFps: Boolean,
    showCpu: Boolean,
    showCpuFreq: Boolean,
    showGpu: Boolean,
    showGpuFreq: Boolean,
    showTemp: Boolean,
    showCpuTemp: Boolean,
    showBattery: Boolean,
    showPower: Boolean,
    showRam: Boolean,
) {
    val accent = when (theme) {
        HookPreferences.ROG_THEME_GREEN -> Color(0xFF00E676)
        HookPreferences.ROG_THEME_BLUE -> Color(0xFF38BDF8)
        HookPreferences.ROG_THEME_MINIMAL -> Color(0xFFE5E7EB)
        HookPreferences.ROG_THEME_RGB -> Color(0xFFFF2E93)
        else -> Color(0xFFFF2E4D)
    }

    val isRgb = theme == HookPreferences.ROG_THEME_RGB
    val rgbTransition = rememberInfiniteTransition(label = "rogPreviewRgb")
    val durationMs = ((10.0f - rgbSpeed.coerceIn(1, 10) * 0.9f).coerceIn(1.0f, 9.5f) * 1000f).roundToInt()
    val rgbPhase by rgbTransition.animateFloat(
        initialValue = 0f,
        targetValue = 420f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "rgbShift",
    )
    val borderBrush = if (isRgb) {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFFFF2E4D),
                Color(0xFFFF9900),
                Color(0xFF00E676),
                Color(0xFF00D4FF),
                Color(0xFFA855F7),
                Color(0xFFFF2E4D),
            ),
            start = Offset(rgbPhase, 0f),
            end = Offset(rgbPhase + 420f, 0f),
            tileMode = TileMode.Repeated,
        )
    } else {
        Brush.linearGradient(listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.55f)))
    }

    val bgAlpha = (opacityPercent / 100f).coerceIn(0.2f, 0.95f)
    val pwrText = if (powerUnit == HookPreferences.ROG_POWER_UNIT_MA) "-890mA" else "-4.8W"
    val fontScale = (scalePercent / 100f).coerceIn(0.60f, 1.25f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.linearGradient(
                    listOf(Color(0xFF0F172A), Color(0xFF1E1B2E), Color(0xFF111827)),
                ),
            )
            .padding(horizontal = 14.dp, vertical = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(topStart = 2.dp, topEnd = 8.dp, bottomEnd = 2.dp, bottomStart = 8.dp))
                .background(Color(0xFF0C0E14).copy(alpha = bgAlpha))
                .border(width = 1.2.dp, brush = borderBrush, shape = RoundedCornerShape(topStart = 2.dp, topEnd = 8.dp, bottomEnd = 2.dp, bottomStart = 8.dp)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(
                            when (style) {
                                HookPreferences.ROG_STYLE_DETAILED -> 110.dp
                                HookPreferences.ROG_STYLE_GRAPH -> 74.dp
                                else -> 26.dp
                            },
                        )
                        .background(borderBrush),
                )

                when (style) {
                    HookPreferences.ROG_STYLE_DETAILED -> {
                        Column(
                            modifier = Modifier
                                .width(205.dp)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("ROG REAL-TIME", fontSize = (9 * fontScale).sp, fontWeight = FontWeight.Bold, color = accent)
                                Text("120Hz", fontSize = (8.5 * fontScale).sp, color = Color(0xFF9CA3AF))
                            }
                            if (showTime) PreviewDetailRow("TIME", "20:15:30", "", Color.White, fontScale)
                            if (showFps) PreviewDetailRow("FPS", "120 FPS", "", Color(0xFF00E676), fontScale)
                            if (showCpu) PreviewDetailRow("CPU", "41%", "", Color.White, fontScale)
                            if (showCpuFreq) PreviewDetailRow("CPU CLK", "2.84 GHz", "", Color.White, fontScale)
                            if (showGpu) PreviewDetailRow("GPU", "66%", "", Color.White, fontScale)
                            if (showGpuFreq) PreviewDetailRow("GPU CLK", "680 MHz", "", Color.White, fontScale)
                            if (showTemp) PreviewDetailRow("BAT °C", "38.6°C", "", Color(0xFF38BDF8), fontScale)
                            if (showCpuTemp) PreviewDetailRow("CPU °C", "54°C", "", Color(0xFF38BDF8), fontScale)
                            if (showBattery) PreviewDetailRow("BAT", "82%", "", Color.White, fontScale)
                            if (showPower) PreviewDetailRow("POWER", pwrText, "", Color.White, fontScale)
                            if (showRam) PreviewDetailRow("RAM", "62%", "7.4/12G", Color.White, fontScale)
                        }
                    }

                    HookPreferences.ROG_STYLE_GRAPH -> {
                        Column(
                            modifier = Modifier
                                .width(226.dp)
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.width(46.dp)) {
                                    Text("119", fontSize = (20 * fontScale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF00E676))
                                    Text("FPS", fontSize = (8.5 * fontScale).sp, fontWeight = FontWeight.Bold, color = accent)
                                }
                                Canvas(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(38.dp),
                                ) {
                                    val samples = floatArrayOf(118f, 120f, 119f, 116f, 120f, 119f, 112f, 115f, 120f, 120f, 118f, 119f)
                                    val stepX = size.width / (samples.size - 1)
                                    val linePath = Path()
                                    val fillPath = Path()
                                    samples.forEachIndexed { idx, v ->
                                        val px = idx * stepX
                                        val py = size.height * (1f - (v / 125f).coerceIn(0f, 1f))
                                        if (idx == 0) {
                                            linePath.moveTo(px, py)
                                            fillPath.moveTo(px, size.height)
                                            fillPath.lineTo(px, py)
                                        } else {
                                            linePath.lineTo(px, py)
                                            fillPath.lineTo(px, py)
                                        }
                                    }
                                    fillPath.lineTo(size.width, size.height)
                                    fillPath.close()
                                    drawPath(
                                        fillPath,
                                        brush = Brush.verticalGradient(
                                            listOf(Color(0x6600E676), Color(0x0500E676)),
                                        ),
                                    )
                                    drawPath(
                                        linePath,
                                        color = Color(0xFF00E676),
                                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                                    )
                                }
                            }
                            Spacer(Modifier.height(5.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (showTime) Text("20:15:30", fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                if (showCpu) Text("C:41%", fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                if (showGpu) Text("G:66%", fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.SemiBold, color = Color.White)
                                if (showTemp) Text("38.6°", fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF38BDF8))
                                if (showBattery) Text("82%", fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE5E7EB))
                                if (showPower) Text(pwrText, fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE5E7EB))
                            }
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showTime) Text("20:15:30", fontSize = (11 * fontScale).sp, fontWeight = FontWeight.Bold, color = Color.White)
                            if (showFps) PreviewCompactChip("FPS", "120", accent, Color(0xFF00E676), fontScale)
                            if (showCpu) PreviewCompactChip("CPU", "41%", Color(0xFF9CA3AF), Color.White, fontScale)
                            if (showCpuFreq) PreviewCompactChip("CLK", "2.84G", Color(0xFF9CA3AF), Color.White, fontScale)
                            if (showGpu) PreviewCompactChip("GPU", "66%", Color(0xFF9CA3AF), Color.White, fontScale)
                            if (showGpuFreq) PreviewCompactChip("GCLK", "680M", Color(0xFF9CA3AF), Color.White, fontScale)
                            if (showTemp) PreviewCompactChip("TEMP", "38.6°", Color(0xFF9CA3AF), Color(0xFF38BDF8), fontScale)
                            if (showCpuTemp) PreviewCompactChip("CPU°", "54°", Color(0xFF9CA3AF), Color(0xFF38BDF8), fontScale)
                            if (showBattery) PreviewCompactChip("BAT", "82%", Color(0xFF9CA3AF), Color.White, fontScale)
                            if (showPower) PreviewCompactChip("PWR", pwrText, Color(0xFF9CA3AF), Color.White, fontScale)
                            if (showRam) PreviewCompactChip("RAM", "62%", Color(0xFF9CA3AF), Color.White, fontScale)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewCompactChip(
    label: String,
    value: String,
    labelColor: Color,
    valueColor: Color,
    fontScale: Float,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = (8.5 * fontScale).sp, fontWeight = FontWeight.Bold, color = labelColor)
        Text(value, fontSize = (11 * fontScale).sp, fontWeight = FontWeight.Bold, color = valueColor)
    }
}

@Composable
private fun RogHudStatusRow(
    label: String,
    value: String,
    color: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

@Composable
private fun PreviewDetailRow(
    label: String,
    primary: String,
    secondary: String,
    primaryColor: Color,
    fontScale: Float,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, fontSize = (9.5 * fontScale).sp, fontWeight = FontWeight.Bold, color = Color(0xFF9CA3AF))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(primary, fontSize = (10.5 * fontScale).sp, fontWeight = FontWeight.Bold, color = primaryColor)
            if (secondary.isNotEmpty()) {
                Text(secondary, fontSize = (8.5 * fontScale).sp, color = Color(0xFFCBD5E1))
            }
        }
    }
}
