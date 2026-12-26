package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.OverlayDropdownPreference
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class GeniePreset(
    val stiffness: Int,
    val intensity: Int,
    val stretch: Int,
    val throwHeight: Int,
    val cornerRadius: Int,
)

private val PRESET_GENTLE = GeniePreset(stiffness = 340, intensity = 65, stretch = 60, throwHeight = 70, cornerRadius = 100)
private val PRESET_STANDARD = GeniePreset(stiffness = 420, intensity = 100, stretch = 100, throwHeight = 100, cornerRadius = 100)
private val PRESET_SNAPPY = GeniePreset(stiffness = 580, intensity = 85, stretch = 75, throwHeight = 80, cornerRadius = 100)
private val PRESET_EXPRESSIVE = GeniePreset(stiffness = 360, intensity = 140, stretch = 135, throwHeight = 150, cornerRadius = 125)

@Composable
fun LauncherGenieSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val isLauncherScopeGranted = HookPreferences
        .getGrantedScopes(service)
        .contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var style by remember { mutableStateOf(HookPreferences.getGenieStyle(context, service)) }
    var intensity by remember { mutableIntStateOf(HookPreferences.getGenieIntensity(context, service)) }
    var stretch by remember { mutableIntStateOf(HookPreferences.getGenieStretch(context, service)) }
    var throwHeight by remember { mutableIntStateOf(HookPreferences.getGenieThrowHeight(context, service)) }
    var cornerRadius by remember { mutableIntStateOf(HookPreferences.getGenieCornerRadius(context, service)) }
    var stiffness by remember { mutableIntStateOf(HookPreferences.getGenieStiffness(context, service)) }
    var onOpen by remember { mutableStateOf(HookPreferences.isGenieOnOpenEnabled(context, service)) }
    var onClose by remember { mutableStateOf(HookPreferences.isGenieOnCloseEnabled(context, service)) }
    var keepBlur by remember { mutableStateOf(HookPreferences.isGenieKeepBlurEnabled(context, service)) }

    val applyPreset: (GeniePreset) -> Unit = { p ->
        stiffness = p.stiffness
        intensity = p.intensity
        stretch = p.stretch
        throwHeight = p.throwHeight
        cornerRadius = p.cornerRadius
        HookPreferences.setGenieStiffness(context, service, p.stiffness)
        HookPreferences.setGenieIntensity(context, service, p.intensity)
        HookPreferences.setGenieStretch(context, service, p.stretch)
        HookPreferences.setGenieThrowHeight(context, service, p.throwHeight)
        HookPreferences.setGenieCornerRadius(context, service, p.cornerRadius)
    }

    val presets = listOf(
        strings.geniePresetGentle to PRESET_GENTLE,
        strings.geniePresetStandard to PRESET_STANDARD,
        strings.geniePresetSnappy to PRESET_SNAPPY,
        strings.geniePresetExpressive to PRESET_EXPRESSIVE,
    )

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    val styleKeys = listOf(
        HookPreferences.GENIE_STYLE_AUTO,
        HookPreferences.GENIE_STYLE_BOTTOM,
        HookPreferences.GENIE_STYLE_TOP,
        HookPreferences.GENIE_STYLE_SF_LIQUID,
    )
    val styleLabels = listOf(
        strings.genieStyleAuto,
        strings.genieStyleBottom,
        strings.genieStyleTop,
        strings.genieStyleSfLiquid,
    )
    val selectedStyleIdx = styleKeys.indexOf(style).coerceAtLeast(0)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLauncherGenieTitle,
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
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.genieForceStopLauncher,
                    onClick = { onForceStop(listOf(FeatureRegistry.PKG_BBK_LAUNCHER)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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
            item {
                SmallTitle(text = strings.geniePreviewSection)
                GenieLivePreviewCard(
                    style = style,
                    intensityPct = intensity,
                    stretchPct = stretch,
                    throwHeightPct = throwHeight,
                    cornerRadiusPct = cornerRadius,
                    stiffness = stiffness,
                    hint = strings.geniePreviewTapHint,
                )
            }

            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLauncherGenieTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_BBK_LAUNCHER,
                        value = if (isLauncherScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isLauncherScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.geniePresetsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        presets.forEach { (label, preset) ->
                            val isSelected = stiffness == preset.stiffness &&
                                intensity == preset.intensity &&
                                stretch == preset.stretch &&
                                throwHeight == preset.throwHeight &&
                                cornerRadius == preset.cornerRadius
                            val bg = if (isSelected) {
                                MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                            } else {
                                MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            }
                            val borderColor = if (isSelected) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                Color.Transparent
                            }
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(bg)
                                    .border(1.dp, borderColor, RoundedCornerShape(12.dp))
                                    .clickable { applyPreset(preset) }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = label,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.genieStyleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = strings.genieStyleTitle,
                        items = styleLabels,
                        selectedIndex = selectedStyleIdx,
                        onSelectedIndexChange = { idx ->
                            val next = styleKeys.getOrElse(idx) { HookPreferences.GENIE_STYLE_AUTO }
                            style = next
                            HookPreferences.setGenieStyle(context, service, next)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.genieOnOpenTitle,
                        summary = strings.genieOnOpenDesc,
                        checked = onOpen,
                        onCheckedChange = { checked ->
                            onOpen = checked
                            HookPreferences.setGenieOnOpenEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.genieOnCloseTitle,
                        summary = strings.genieOnCloseDesc,
                        checked = onClose,
                        onCheckedChange = { checked ->
                            onClose = checked
                            HookPreferences.setGenieOnCloseEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.genieKeepBlurTitle,
                        summary = strings.genieKeepBlurDesc,
                        checked = keepBlur,
                        onCheckedChange = { checked ->
                            keepBlur = checked
                            HookPreferences.setGenieKeepBlurEnabled(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.genieTuningSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.genieIntensityTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$intensity%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = intensity.toFloat(),
                                onValueChange = { v ->
                                    val snapped = (v / 5f).roundToInt() * 5
                                    val clamped = snapped.coerceIn(
                                        HookPreferences.GENIE_INTENSITY_MIN,
                                        HookPreferences.GENIE_INTENSITY_MAX,
                                    )
                                    intensity = clamped
                                    HookPreferences.setGenieIntensity(context, service, clamped)
                                },
                                valueRange = HookPreferences.GENIE_INTENSITY_MIN.toFloat()..
                                    HookPreferences.GENIE_INTENSITY_MAX.toFloat(),
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.genieStretchTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$stretch%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = stretch.toFloat(),
                                onValueChange = { v ->
                                    val snapped = (v / 5f).roundToInt() * 5
                                    val clamped = snapped.coerceIn(
                                        HookPreferences.GENIE_STRETCH_MIN,
                                        HookPreferences.GENIE_STRETCH_MAX,
                                    )
                                    stretch = clamped
                                    HookPreferences.setGenieStretch(context, service, clamped)
                                },
                                valueRange = HookPreferences.GENIE_STRETCH_MIN.toFloat()..
                                    HookPreferences.GENIE_STRETCH_MAX.toFloat(),
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.genieThrowHeightTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$throwHeight%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = throwHeight.toFloat(),
                                onValueChange = { v ->
                                    val snapped = (v / 10f).roundToInt() * 10
                                    val clamped = snapped.coerceIn(
                                        HookPreferences.GENIE_THROW_HEIGHT_MIN,
                                        HookPreferences.GENIE_THROW_HEIGHT_MAX,
                                    )
                                    throwHeight = clamped
                                    HookPreferences.setGenieThrowHeight(context, service, clamped)
                                },
                                valueRange = HookPreferences.GENIE_THROW_HEIGHT_MIN.toFloat()..
                                    HookPreferences.GENIE_THROW_HEIGHT_MAX.toFloat(),
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.genieCornerRadiusTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$cornerRadius%",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = cornerRadius.toFloat(),
                                onValueChange = { v ->
                                    val snapped = (v / 10f).roundToInt() * 10
                                    val clamped = snapped.coerceIn(
                                        HookPreferences.GENIE_CORNER_RADIUS_MIN,
                                        HookPreferences.GENIE_CORNER_RADIUS_MAX,
                                    )
                                    cornerRadius = clamped
                                    HookPreferences.setGenieCornerRadius(context, service, clamped)
                                },
                                valueRange = HookPreferences.GENIE_CORNER_RADIUS_MIN.toFloat()..
                                    HookPreferences.GENIE_CORNER_RADIUS_MAX.toFloat(),
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.genieStiffnessTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "$stiffness",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Slider(
                                value = stiffness.toFloat(),
                                onValueChange = { v ->
                                    val snapped = (v / 20f).roundToInt() * 20
                                    val clamped = snapped.coerceIn(
                                        HookPreferences.GENIE_STIFFNESS_MIN,
                                        HookPreferences.GENIE_STIFFNESS_MAX,
                                    )
                                    stiffness = clamped
                                    HookPreferences.setGenieStiffness(context, service, clamped)
                                },
                                valueRange = HookPreferences.GENIE_STIFFNESS_MIN.toFloat()..
                                    HookPreferences.GENIE_STIFFNESS_MAX.toFloat(),
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.genieNote,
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
private fun GenieLivePreviewCard(
    style: String,
    intensityPct: Int,
    stretchPct: Int,
    throwHeightPct: Int,
    cornerRadiusPct: Int,
    stiffness: Int,
    hint: String,
) {
    val progress = remember { Animatable(0f) }
    var isOpenPhase by remember { mutableStateOf(true) }
    var tapToken by remember { mutableIntStateOf(0) }

    val speedScale = (420f / stiffness.toFloat()).coerceIn(0.75f, 1.55f)
    val durationMs = ((if (isOpenPhase) 420f else 480f) * speedScale).toInt().coerceIn(260, 760)

    LaunchedEffect(tapToken, stiffness, intensityPct, stretchPct, throwHeightPct, cornerRadiusPct, style) {
        while (true) {
            isOpenPhase = true
            progress.snapTo(0f)
            progress.animateTo(1f, animationSpec = tween(durationMillis = durationMs, easing = LinearEasing))
            delay(520L)
            isOpenPhase = false
            progress.snapTo(0f)
            progress.animateTo(1f, animationSpec = tween(durationMillis = durationMs, easing = LinearEasing))
            delay(620L)
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { tapToken++ }
                .padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .width(154.dp)
                    .height(256.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .border(2.dp, MiuixTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(24.dp)),
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val w = size.width
                    val h = size.height

                    // Wallpaper gradient backdrop
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF1A1438),
                                Color(0xFF282064),
                                Color(0xFF142A4C),
                            ),
                            start = Offset(0f, 0f),
                            end = Offset(w, h),
                        ),
                    )

                    // Top Atomic Island pill
                    val pillW = w * 0.34f
                    val pillH = 10.dp.toPx()
                    drawRoundRect(
                        color = Color(0xFF0A0A10),
                        topLeft = Offset((w - pillW) * 0.5f, 8.dp.toPx()),
                        size = Size(pillW, pillH),
                        cornerRadius = CornerRadius(pillH * 0.5f, pillH * 0.5f),
                    )

                    // Dock icons at bottom (icon index 1 is the active Genie anchor)
                    val iconSize = w * 0.165f
                    val dockY = h - iconSize - 14.dp.toPx()
                    val dockColors = listOf(
                        Color(0xFF3B82F6),
                        Color(0xFF8B5CF6),
                        Color(0xFF10B981),
                        Color(0xFFF59E0B),
                    )
                    val gap = (w - iconSize * 4f) / 5f
                    val activeCol = 1
                    val pinchTop = style == HookPreferences.GENIE_STYLE_TOP
                    val anchorIconX = gap + activeCol * (iconSize + gap)
                    val anchorIconY = if (pinchTop) 34.dp.toPx() else dockY

                    for (i in 0 until 4) {
                        val ix = gap + i * (iconSize + gap)
                        val iy = if (pinchTop && i == activeCol) anchorIconY else dockY
                        drawRoundRect(
                            color = dockColors[i].copy(alpha = if (i == activeCol) 0.38f else 0.85f),
                            topLeft = Offset(ix, iy),
                            size = Size(iconSize, iconSize),
                            cornerRadius = CornerRadius(iconSize * 0.28f, iconSize * 0.28f),
                        )
                    }

                    // Compute live Genie curve matching LauncherGenieAnimHook math
                    val rawT = progress.value.coerceIn(0f, 1f)
                    val k = if (isOpenPhase) 4.8f else 4.4f
                    val u = previewCriticallyDamped(rawT, k)
                    val uH = if (isOpenPhase) u else 1f - (1f - u).coerceIn(0f, 1f).pow(1.60f)

                    val bellEnv = if (rawT <= 0f || rawT >= 1f) {
                        0f
                    } else if (isOpenPhase) {
                        previewSmoothstep(0.04f, 0.22f, rawT) * (1f - previewSmoothstep(0.44f, 0.78f, rawT))
                    } else {
                        previewSmoothstep(0.08f, 0.34f, rawT) * (1f - previewSmoothstep(0.52f, 0.76f, rawT))
                    }

                    val maxPinch = (0.38f * (intensityPct / 100f)).coerceIn(0f, 0.50f)
                    val pinch = maxPinch * bellEnv
                    val stretchFactor = (0.24f * (stretchPct / 100f)).coerceIn(0f, 0.36f)
                    val stretchMult = 1f + stretchFactor * (if (isOpenPhase) 0.75f else 0.50f) * bellEnv
                    val throwScale = (throwHeightPct / 100f).coerceIn(0f, 2.0f)
                    val arcPhase = if (!isOpenPhase && rawT > 0f && rawT < 0.65f) {
                        previewSmoothstep(0f, 0.22f, rawT) * (1f - previewSmoothstep(0.28f, 0.62f, rawT))
                    } else {
                        0f
                    }
                    val liftY = -18.dp.toPx() * throwScale * arcPhase

                    val sCx = if (isOpenPhase) anchorIconX + iconSize * 0.5f else w * 0.5f
                    val sCy = if (isOpenPhase) anchorIconY + iconSize * 0.5f else h * 0.5f
                    val tCx = if (isOpenPhase) w * 0.5f else anchorIconX + iconSize * 0.5f
                    val tCy = if (isOpenPhase) h * 0.5f else anchorIconY + iconSize * 0.5f

                    val sW = if (isOpenPhase) iconSize else w * 0.92f
                    val sH = if (isOpenPhase) iconSize else h * 0.92f
                    val tW = if (isOpenPhase) w * 0.92f else iconSize
                    val tH = if (isOpenPhase) h * 0.92f else iconSize

                    val curCx = sCx + (tCx - sCx) * u
                    val curCy = sCy + (tCy - sCy) * u + liftY
                    val curW = (sW + (tW - sW) * u).coerceAtLeast(4f)
                    val curH = ((sH + (tH - sH) * uH) * stretchMult).coerceIn(4f, h * 0.94f)
                    val curL = curCx - curW * 0.5f
                    val curR = curCx + curW * 0.5f
                    val curT = (curCy - curH * 0.5f).coerceIn(4f, h - 4f)
                    val curB = (curCy + curH * 0.5f).coerceIn(curT + 4f, h - 4f)

                    val anchorX = (anchorIconX + iconSize * 0.5f).coerceIn(curL, curR)
                    val pL = curL + (anchorX - curL) * pinch
                    val pR = curR - (curR - anchorX) * pinch

                    val radScale = (cornerRadiusPct / 100f).coerceIn(0f, 2f)
                    val r = min(min(curW, curH) * 0.24f * radScale, min(curW, curH) * 0.44f)

                    val path = Path().apply {
                        val tlX = if (pinchTop) pL else curL
                        val trX = if (pinchTop) pR else curR
                        val brX = if (pinchTop) curR else pR
                        val blX = if (pinchTop) curL else pL

                        val midY = (curT + curB) * 0.5f
                        moveTo(tlX + r, curT)
                        lineTo(trX - r, curT)
                        quadraticTo(trX, curT, trX, curT + r)
                        quadraticTo((trX + brX) * 0.5f, midY, brX, curB - r)
                        quadraticTo(brX, curB, brX - r, curB)
                        lineTo(blX + r, curB)
                        quadraticTo(blX, curB, blX, curB - r)
                        quadraticTo((blX + tlX) * 0.5f, midY, tlX, curT + r)
                        quadraticTo(tlX, curT, tlX + r, curT)
                        close()
                    }

                    drawPath(
                        path = path,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0xFF7C4DFF), Color(0xFF4F8BFF)),
                            startY = curT,
                            endY = curB,
                        ),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = hint,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun previewCriticallyDamped(t: Float, k: Float): Float {
    if (t <= 0f) return 0f
    if (t >= 1f) return 1f
    val raw = 1f - (1f + k * t) * exp((-k * t).toDouble()).toFloat()
    val end = 1f - (1f + k) * exp((-k).toDouble()).toFloat()
    return (raw / end).coerceIn(0f, 1f)
}

private fun previewSmoothstep(edge0: Float, edge1: Float, x: Float): Float {
    if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}
