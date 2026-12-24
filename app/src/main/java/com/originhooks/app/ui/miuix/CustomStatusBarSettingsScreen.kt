package com.originhooks.app.ui.miuix

import android.graphics.Color as AndroidColor
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.util.VietnameseLunarCalendar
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
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private val COLOR_PRESETS = listOf(
    "#FFFFFF",
    "#38BDF8",
    "#34D399",
    "#FBBF24",
    "#FB7185",
    "#C084FC",
    "#FB923C",
    "#111827",
)

@Composable
fun CustomStatusBarSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    // Global layout controls
    var extraHeightDp by remember {
        mutableIntStateOf(HookPreferences.getSbExtraHeightDp(context, service))
    }
    var showSeconds by remember {
        mutableStateOf(HookPreferences.isSbShowSeconds(context, service))
    }
    var clockScalePct by remember {
        mutableIntStateOf(HookPreferences.getSbClockScalePct(context, service))
    }
    var rightIconScalePct by remember {
        mutableIntStateOf(HookPreferences.getSbRightIconScalePct(context, service))
    }
    var landscapeAdapt by remember {
        mutableStateOf(HookPreferences.isSbLandscapeAdapt(context, service))
    }
    var landscapeExtraHeightDp by remember {
        mutableIntStateOf(HookPreferences.getSbLandscapeExtraHeightDp(context, service))
    }
    var showColorPickerDialog by remember { mutableStateOf(false) }
    var colorPickerForRgbAdd by remember { mutableStateOf(false) }

    // Per-side RGB states
    var leftRgbMode by remember {
        mutableStateOf(HookPreferences.getSbLeftRgbMode(context, service))
    }
    var rightRgbMode by remember {
        mutableStateOf(HookPreferences.getSbRightRgbMode(context, service))
    }
    var lockLeftRgbMode by remember {
        mutableStateOf(HookPreferences.getSbLockLeftRgbMode(context, service))
    }
    var leftRgbColors by remember {
        mutableStateOf(HookPreferences.getSbLeftRgbColors(context, service))
    }
    var rightRgbColors by remember {
        mutableStateOf(HookPreferences.getSbRightRgbColors(context, service))
    }
    var lockLeftRgbColors by remember {
        mutableStateOf(HookPreferences.getSbLockLeftRgbColors(context, service))
    }
    var rgbSpeed by remember {
        mutableIntStateOf(HookPreferences.getSbRgbSpeed(context, service))
    }
    var rgbClock by remember {
        mutableStateOf(HookPreferences.isSbRgbClock(context, service))
    }
    var decimalBattery by remember {
        mutableStateOf(HookPreferences.isSbDecimalBattery(context, service))
    }
    var rgbPhase by remember { mutableFloatStateOf(0f) }
    val anyRgbActive = rgbClock ||
        leftRgbMode != HookPreferences.SB_RGB_OFF ||
        rightRgbMode != HookPreferences.SB_RGB_OFF ||
        lockLeftRgbMode != HookPreferences.SB_RGB_OFF

    LaunchedEffect(anyRgbActive) {
        if (!anyRgbActive) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val dtSec = ((frameNanos - lastNanos).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                    val cycleSec = (10.0f - rgbSpeed * 0.9f).coerceIn(1.0f, 9.5f)
                    rgbPhase = (rgbPhase + dtSec / cycleSec) % 1f
                }
                lastNanos = frameNanos
            }
        }
    }
    var batteryUnit by remember {
        mutableStateOf(HookPreferences.getSbBatteryUnit(context, service))
    }
    var batteryRefreshMs by remember {
        mutableIntStateOf(HookPreferences.getSbBatteryRefreshMs(context, service))
    }
    var tempRefreshMs by remember {
        mutableIntStateOf(HookPreferences.getSbTempRefreshMs(context, service))
    }
    var cpuRefreshMs by remember {
        mutableIntStateOf(HookPreferences.getSbCpuRefreshMs(context, service))
    }
    var cpuFreqRefreshMs by remember {
        mutableIntStateOf(HookPreferences.getSbCpuFreqRefreshMs(context, service))
    }
    var gpuRefreshMs by remember {
        mutableIntStateOf(HookPreferences.getSbGpuRefreshMs(context, service))
    }
    var showTemp by remember {
        mutableStateOf(HookPreferences.isSbShowTemp(context, service))
    }
    var showPower by remember {
        mutableStateOf(HookPreferences.isSbShowPower(context, service))
    }
    var showCpu by remember {
        mutableStateOf(HookPreferences.isSbShowCpu(context, service))
    }
    var showCpuFreq by remember {
        mutableStateOf(HookPreferences.isSbShowCpuFreq(context, service))
    }
    var showGpu by remember {
        mutableStateOf(HookPreferences.isSbShowGpu(context, service))
    }
    var showFps by remember {
        mutableStateOf(HookPreferences.isSbShowFps(context, service))
    }
    var fpsRefreshMs by remember {
        mutableIntStateOf(HookPreferences.getSbFpsRefreshMs(context, service))
    }

    // Active side tab: 0 = Left (Clock), 1 = Right (Wi-Fi / Battery)
    var activeSide by remember { mutableIntStateOf(0) }

    // Left side independent state
    var leftContent by remember {
        mutableStateOf(HookPreferences.getSbLeftContent(context, service))
    }
    var leftCustomInput by remember {
        mutableStateOf(HookPreferences.getSbLeftCustomText(context, service))
    }
    var leftCustomSaved by remember {
        mutableStateOf(HookPreferences.getSbLeftCustomText(context, service))
    }
    var leftColorHex by remember {
        mutableStateOf(HookPreferences.getSbLeftColorHex(context, service))
    }
    var leftHexInput by remember {
        mutableStateOf(HookPreferences.getSbLeftColorHex(context, service))
    }
    var leftTextSp by remember {
        mutableIntStateOf(HookPreferences.getSbLeftTextSp(context, service))
    }
    var leftFontWeight by remember {
        mutableIntStateOf(HookPreferences.getSbLeftFontWeight(context, service))
    }
    var leftOffsetYDp by remember {
        mutableIntStateOf(HookPreferences.getSbLeftOffsetYDp(context, service))
    }
    var leftOffsetXDp by remember {
        mutableIntStateOf(HookPreferences.getSbLeftOffsetXDp(context, service))
    }

    // Right side independent state
    var rightContent by remember {
        mutableStateOf(HookPreferences.getSbRightContent(context, service))
    }
    var rightCustomInput by remember {
        mutableStateOf(HookPreferences.getSbRightCustomText(context, service))
    }
    var rightCustomSaved by remember {
        mutableStateOf(HookPreferences.getSbRightCustomText(context, service))
    }
    var rightColorHex by remember {
        mutableStateOf(HookPreferences.getSbRightColorHex(context, service))
    }
    var rightHexInput by remember {
        mutableStateOf(HookPreferences.getSbRightColorHex(context, service))
    }
    var rightTextSp by remember {
        mutableIntStateOf(HookPreferences.getSbRightTextSp(context, service))
    }
    var rightFontWeight by remember {
        mutableIntStateOf(HookPreferences.getSbRightFontWeight(context, service))
    }
    var rightOffsetYDp by remember {
        mutableIntStateOf(HookPreferences.getSbRightOffsetYDp(context, service))
    }
    var rightOffsetXDp by remember {
        mutableIntStateOf(HookPreferences.getSbRightOffsetXDp(context, service))
    }

    // Lockscreen top-left independent state
    var lockLeftContent by remember {
        mutableStateOf(HookPreferences.getSbLockLeftContent(context, service))
    }
    var lockLeftCustomInput by remember {
        mutableStateOf(HookPreferences.getSbLockLeftCustomText(context, service))
    }
    var lockLeftCustomSaved by remember {
        mutableStateOf(HookPreferences.getSbLockLeftCustomText(context, service))
    }
    var lockLeftColorHex by remember {
        mutableStateOf(HookPreferences.getSbLockLeftColorHex(context, service))
    }
    var lockLeftHexInput by remember {
        mutableStateOf(HookPreferences.getSbLockLeftColorHex(context, service))
    }
    var lockLeftTextSp by remember {
        mutableIntStateOf(HookPreferences.getSbLockLeftTextSp(context, service))
    }
    var lockLeftFontWeight by remember {
        mutableIntStateOf(HookPreferences.getSbLockLeftFontWeight(context, service))
    }
    var lockLeftOffsetYDp by remember {
        mutableIntStateOf(HookPreferences.getSbLockLeftOffsetYDp(context, service))
    }
    var lockLeftOffsetXDp by remember {
        mutableIntStateOf(HookPreferences.getSbLockLeftOffsetXDp(context, service))
    }

    val previewCal = remember { Calendar.getInstance() }
    val slotOptions = listOf(
        HookPreferences.SB_CONTENT_NONE to strings.sbOptNone,
        HookPreferences.SB_CONTENT_SOLAR to strings.sbOptSolar,
        HookPreferences.SB_CONTENT_LUNAR to strings.sbOptLunar,
        HookPreferences.SB_CONTENT_SOLAR_LUNAR to strings.sbOptSolarLunar,
        HookPreferences.SB_CONTENT_CUSTOM to strings.sbOptCustom,
        HookPreferences.SB_CONTENT_BATTERY to strings.sbOptBattery,
    )

    fun previewSlotText(mode: String, customText: String): String = when (mode) {
        HookPreferences.SB_CONTENT_SOLAR -> VietnameseLunarCalendar.formatSolarShort(previewCal)
        HookPreferences.SB_CONTENT_LUNAR -> VietnameseLunarCalendar.formatLunarShort(previewCal)
        HookPreferences.SB_CONTENT_SOLAR_LUNAR -> VietnameseLunarCalendar.formatSolarAndLunar(previewCal)
        HookPreferences.SB_CONTENT_CUSTOM -> customText.trim()
        HookPreferences.SB_CONTENT_BATTERY -> buildList {
            if (showTemp) add("34.2°C")
            if (showPower) {
                add(if (batteryUnit == HookPreferences.SB_BATTERY_UNIT_MA) "-720mA" else "-2.8W")
            }
            if (showCpu) add("CPU24%")
            if (showCpuFreq) add("2.85GHz")
            if (showGpu) add("GPU18%")
            if (showFps) add("120FPS")
        }.joinToString(" ").ifEmpty { "34.2°C" }
        else -> ""
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.sbEditorTitle,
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
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.actionForceStopSystemUi,
                    onClick = {
                        onForceStop(listOf(FeatureRegistry.PKG_SYSTEMUI))
                    },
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
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live Preview Card
            item {
                SmallTitle(text = strings.sbPreviewSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    val timeText = remember(showSeconds) {
                        val h = previewCal.get(Calendar.HOUR_OF_DAY)
                        val m = previewCal.get(Calendar.MINUTE)
                        val s = previewCal.get(Calendar.SECOND)
                        if (showSeconds) {
                            String.format(Locale.US, "%02d:%02d:%02d", h, m, s)
                        } else {
                            String.format(Locale.US, "%02d:%02d", h, m)
                        }
                    }
                    val leftPreview = previewSlotText(leftContent, leftCustomInput)
                    val rightPreview = previewSlotText(rightContent, rightCustomInput)
                    val lockLeftPreview = previewSlotText(lockLeftContent, lockLeftCustomInput)
                    val densityPx = LocalDensity.current.density
                    val leftWaveWidthPx = 165f * densityPx
                    val leftWaveBrush = buildPreviewWaveBrush(
                        rgbMode = leftRgbMode,
                        rgbHexList = leftRgbColors,
                        phase = rgbPhase,
                        waveWidthPx = leftWaveWidthPx,
                        phaseOffsetPx = 0f,
                    )
                    val rightWaveBrush = buildPreviewWaveBrush(
                        rgbMode = rightRgbMode,
                        rgbHexList = rightRgbColors,
                        phase = rgbPhase,
                        waveWidthPx = 165f * densityPx,
                        phaseOffsetPx = 55f * densityPx,
                    )
                    val lockLeftWaveBrush = buildPreviewWaveBrush(
                        rgbMode = lockLeftRgbMode,
                        rgbHexList = lockLeftRgbColors,
                        phase = rgbPhase,
                        waveWidthPx = 180f * densityPx,
                        phaseOffsetPx = 0f,
                    )
                    val leftStaticColor = parseComposeColorOrNull(leftColorHex) ?: Color(0xE6FFFFFF)
                    val rightStaticColor = parseComposeColorOrNull(rightColorHex) ?: Color(0xE6FFFFFF)
                    val lockLeftStaticColor = parseComposeColorOrNull(lockLeftColorHex) ?: Color.White
                    val barHeight = (40 + extraHeightDp).dp
                    val topShiftDp = if (extraHeightDp >= 4) 6 else 5
                    val bottomMarginDp = if (extraHeightDp >= 4) 1 else 0
                    val isLockPreview = activeSide == 2

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF101318))
                            .height(if (isLockPreview) 40.dp else barHeight)
                            .padding(horizontal = 14.dp),
                    ) {
                        if (isLockPreview) {
                            // Lockscreen status bar top-left preview
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.43f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (lockLeftPreview.isNotEmpty()) {
                                    Text(
                                        text = lockLeftPreview,
                                        color = if (lockLeftWaveBrush != null) Color.Unspecified else lockLeftStaticColor,
                                        style = TextStyle(
                                            brush = lockLeftWaveBrush,
                                            fontSize = lockLeftTextSp.sp,
                                            fontWeight = FontWeight(lockLeftFontWeight),
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.offset(
                                            x = lockLeftOffsetXDp.dp,
                                            y = lockLeftOffsetYDp.dp,
                                        ),
                                    )
                                }
                            }
                        } else {
                            // Left side preview (1:1 FrameLayout geometry matching PhoneStatusBarView)
                            Box(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.43f),
                            ) {
                                val clockBrush = if (rgbClock) {
                                    leftWaveBrush ?: buildPreviewWaveBrush(
                                        rgbMode = HookPreferences.SB_RGB_AUTO,
                                        rgbHexList = leftRgbColors,
                                        phase = rgbPhase,
                                        waveWidthPx = leftWaveWidthPx,
                                        phaseOffsetPx = 0f,
                                    )
                                } else {
                                    null
                                }
                                val clockFontSp = (12f * (clockScalePct / 100f)).coerceIn(9f, 18f).sp
                                Text(
                                    text = timeText,
                                    color = if (clockBrush != null) Color.Unspecified else Color.White,
                                    style = TextStyle(
                                        brush = clockBrush,
                                        fontSize = clockFontSp,
                                        fontWeight = FontWeight.SemiBold,
                                    ),
                                    maxLines = 1,
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .offset(y = if (leftPreview.isNotEmpty()) (-topShiftDp).dp else 0.dp),
                                )
                                if (leftPreview.isNotEmpty()) {
                                    Text(
                                        text = leftPreview,
                                        color = if (leftWaveBrush != null) Color.Unspecified else leftStaticColor,
                                        style = TextStyle(
                                            brush = leftWaveBrush,
                                            fontSize = leftTextSp.sp,
                                            fontWeight = FontWeight(leftFontWeight),
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(bottom = bottomMarginDp.dp)
                                            .offset(
                                                x = leftOffsetXDp.dp,
                                                y = leftOffsetYDp.dp,
                                            ),
                                    )
                                }
                            }
                        }

                        // Center punch-hole camera
                        Box(
                            modifier = Modifier
                                .align(Alignment.Center)
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF232830)),
                        )

                        // Right side preview (1:1 FrameLayout geometry matching PhoneStatusBarView)
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .fillMaxWidth(0.43f),
                        ) {
                            val rightTopSp = (11f * (rightIconScalePct / 100f)).coerceIn(8.5f, 16f)
                            val rightBatteryAnnotated = remember(decimalBattery, rightTopSp) {
                                buildAnnotatedString {
                                    append("5G  97")
                                    if (decimalBattery) {
                                        withStyle(SpanStyle(fontSize = (rightTopSp * 0.76f).sp)) {
                                            append(".45%")
                                        }
                                    } else {
                                        append("%")
                                    }
                                }
                            }
                            Text(
                                text = rightBatteryAnnotated,
                                color = Color.White,
                                fontSize = rightTopSp.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                modifier = Modifier
                                    .align(Alignment.CenterEnd)
                                    .offset(y = if (!isLockPreview && rightPreview.isNotEmpty()) (-topShiftDp).dp else 0.dp),
                            )
                            if (!isLockPreview && rightPreview.isNotEmpty()) {
                                Text(
                                    text = rightPreview,
                                    color = if (rightWaveBrush != null) Color.Unspecified else rightStaticColor,
                                    style = TextStyle(
                                        brush = rightWaveBrush,
                                        fontSize = rightTextSp.sp,
                                        fontWeight = FontWeight(rightFontWeight),
                                    ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(bottom = bottomMarginDp.dp)
                                        .offset(
                                            x = rightOffsetXDp.dp,
                                            y = rightOffsetYDp.dp,
                                        ),
                                )
                            }
                        }
                    }
                }
            }

            // 2. Status Card
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    StatusBarSimpleRow(
                        label = strings.sbStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    StatusBarSimpleRow(
                        label = FeatureRegistry.PKG_SYSTEMUI,
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            // 3. Common Height & Clock Seconds Card
            item {
                SmallTitle(text = strings.sbLayoutSection)
                Card(modifier = Modifier.fillMaxWidth()) {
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
                                text = strings.sbExtraHeightTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f).padding(end = 10.dp),
                            )
                            Text(
                                text = if (extraHeightDp == 0) strings.uiScaleReset else "+${extraHeightDp} dp",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.sbExtraHeightDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = extraHeightDp.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(0, 12)
                                if (next != extraHeightDp) {
                                    extraHeightDp = next
                                    HookPreferences.setSbExtraHeightDp(context, service, next)
                                }
                            },
                            valueRange = 0f..12f,
                            steps = 11,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sbShowSecondsTitle,
                        summary = strings.sbShowSecondsDesc,
                        checked = showSeconds,
                        onCheckedChange = { checked ->
                            showSeconds = checked
                            HookPreferences.setSbShowSeconds(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                text = strings.sbClockSizeTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (clockScalePct == 100) strings.uiScaleReset else "$clockScalePct%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = clockScalePct.toFloat(),
                            onValueChange = { raw ->
                                val stepped = ((raw / 5f).roundToInt() * 5).coerceIn(75, 140)
                                if (stepped != clockScalePct) {
                                    clockScalePct = stepped
                                    HookPreferences.setSbClockScalePct(context, service, stepped)
                                }
                            },
                            valueRange = 75f..140f,
                            steps = 12,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sbRgbClockTitle,
                        summary = strings.sbRgbClockDesc,
                        checked = rgbClock,
                        onCheckedChange = { checked ->
                            rgbClock = checked
                            HookPreferences.setSbRgbClock(context, service, checked)
                        },
                    )
                    if (anyRgbActive) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                    text = strings.sbRgbSpeedTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f).padding(end = 10.dp),
                                )
                                Text(
                                    text = "${rgbSpeed}/10",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Slider(
                                value = rgbSpeed.toFloat(),
                                onValueChange = { raw ->
                                    val next = raw.roundToInt().coerceIn(1, 10)
                                    if (next != rgbSpeed) {
                                        rgbSpeed = next
                                        HookPreferences.setSbRgbSpeed(context, service, next)
                                    }
                                },
                                valueRange = 1f..10f,
                                steps = 8,
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                text = strings.sbRightIconSizeTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (rightIconScalePct == 100) strings.uiScaleReset else "$rightIconScalePct%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = rightIconScalePct.toFloat(),
                            onValueChange = { raw ->
                                val stepped = ((raw / 5f).roundToInt() * 5).coerceIn(75, 130)
                                if (stepped != rightIconScalePct) {
                                    rightIconScalePct = stepped
                                    HookPreferences.setSbRightIconScalePct(context, service, stepped)
                                }
                            },
                            valueRange = 75f..130f,
                            steps = 10,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sbDecimalBatteryTitle,
                        summary = strings.sbDecimalBatteryDesc,
                        checked = decimalBattery,
                        onCheckedChange = { checked ->
                            decimalBattery = checked
                            HookPreferences.setSbDecimalBattery(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sbLandscapeAdaptTitle,
                        summary = strings.sbLandscapeAdaptDesc,
                        checked = landscapeAdapt,
                        onCheckedChange = { checked ->
                            landscapeAdapt = checked
                            HookPreferences.setSbLandscapeAdapt(context, service, checked)
                        },
                    )
                    if (landscapeAdapt) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                    text = strings.sbLandscapeHeightTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (landscapeExtraHeightDp == 0) {
                                        strings.uiScaleReset
                                    } else {
                                        "+${landscapeExtraHeightDp} dp"
                                    },
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.sbLandscapeHeightDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Slider(
                                value = landscapeExtraHeightDp.toFloat(),
                                onValueChange = { raw ->
                                    val next = raw.roundToInt().coerceIn(0, 14)
                                    if (next != landscapeExtraHeightDp) {
                                        landscapeExtraHeightDp = next
                                        HookPreferences.setSbLandscapeExtraHeightDp(context, service, next)
                                    }
                                },
                                valueRange = 0f..14f,
                                steps = 13,
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.sbBatteryUnitDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            SideSegmentTab(
                                title = strings.sbBatteryUnitW,
                                selected = batteryUnit == HookPreferences.SB_BATTERY_UNIT_W,
                                onClick = {
                                    batteryUnit = HookPreferences.SB_BATTERY_UNIT_W
                                    HookPreferences.setSbBatteryUnit(context, service, HookPreferences.SB_BATTERY_UNIT_W)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(12.dp),
                                    ),
                            )
                            SideSegmentTab(
                                title = strings.sbBatteryUnitMa,
                                selected = batteryUnit == HookPreferences.SB_BATTERY_UNIT_MA,
                                onClick = {
                                    batteryUnit = HookPreferences.SB_BATTERY_UNIT_MA
                                    HookPreferences.setSbBatteryUnit(context, service, HookPreferences.SB_BATTERY_UNIT_MA)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(12.dp),
                                    ),
                            )
                        }
                    }
                }
            }

            // 4. Independent Left / Right / Lockscreen-Left Segmented Switcher
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SideSegmentTab(
                            title = strings.sbTabLeft,
                            selected = activeSide == 0,
                            onClick = { activeSide = 0 },
                            modifier = Modifier.weight(1f),
                        )
                        SideSegmentTab(
                            title = strings.sbTabRight,
                            selected = activeSide == 1,
                            onClick = { activeSide = 1 },
                            modifier = Modifier.weight(1f),
                        )
                        SideSegmentTab(
                            title = strings.sbTabLockLeft,
                            selected = activeSide == 2,
                            onClick = { activeSide = 2 },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // 5. Active Side Settings (Content, Custom Name, Color, Size, 4-Way Position)
            val sideContent = when (activeSide) {
                0 -> leftContent
                1 -> rightContent
                else -> lockLeftContent
            }
            val sideCustomInput = when (activeSide) {
                0 -> leftCustomInput
                1 -> rightCustomInput
                else -> lockLeftCustomInput
            }
            val sideCustomSaved = when (activeSide) {
                0 -> leftCustomSaved
                1 -> rightCustomSaved
                else -> lockLeftCustomSaved
            }
            val sideColorHex = when (activeSide) {
                0 -> leftColorHex
                1 -> rightColorHex
                else -> lockLeftColorHex
            }
            val sideRgbMode = when (activeSide) {
                0 -> leftRgbMode
                1 -> rightRgbMode
                else -> lockLeftRgbMode
            }
            val sideRgbColors = when (activeSide) {
                0 -> leftRgbColors
                1 -> rightRgbColors
                else -> lockLeftRgbColors
            }
            val sideHexInput = when (activeSide) {
                0 -> leftHexInput
                1 -> rightHexInput
                else -> lockLeftHexInput
            }
            val sideTextSp = when (activeSide) {
                0 -> leftTextSp
                1 -> rightTextSp
                else -> lockLeftTextSp
            }
            val sideFontWeight = when (activeSide) {
                0 -> leftFontWeight
                1 -> rightFontWeight
                else -> lockLeftFontWeight
            }
            val sideMinSp = if (activeSide == 2) 9 else 7
            val sideMaxSp = if (activeSide == 2) 20 else 18
            val sideOffsetY = when (activeSide) {
                0 -> leftOffsetYDp
                1 -> rightOffsetYDp
                else -> lockLeftOffsetYDp
            }
            val sideOffsetX = when (activeSide) {
                0 -> leftOffsetXDp
                1 -> rightOffsetXDp
                else -> lockLeftOffsetXDp
            }
            val sideMinY = if (activeSide == 2) -12 else -10
            val sideMaxY = 12
            val sideMinX = when (activeSide) {
                0 -> -20
                1 -> -24
                else -> -16
            }
            val sideMaxX = when (activeSide) {
                0 -> 24
                1 -> 20
                else -> 32
            }

            // 5a. Slot Content Selector
            item {
                SmallTitle(
                    text = when (activeSide) {
                        0 -> strings.sbLeftSection
                        1 -> strings.sbRightSection
                        else -> strings.sbLockLeftSection
                    },
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    slotOptions.forEachIndexed { idx, (key, label) ->
                        if (idx > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        StatusBarSlotOptionRow(
                            title = label,
                            selected = sideContent == key,
                            onClick = {
                                when (activeSide) {
                                    0 -> {
                                        leftContent = key
                                        HookPreferences.setSbLeftContent(context, service, key)
                                    }
                                    1 -> {
                                        rightContent = key
                                        HookPreferences.setSbRightContent(context, service, key)
                                    }
                                    else -> {
                                        lockLeftContent = key
                                        HookPreferences.setSbLockLeftContent(context, service, key)
                                    }
                                }
                            },
                        )
                        if (key == HookPreferences.SB_CONTENT_BATTERY && sideContent == HookPreferences.SB_CONTENT_BATTERY) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
                            ) {
                                Text(
                                    text = strings.sbBatteryItemsHint,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(8.dp))
                                val activeMetricsCount = listOf(showTemp, showPower, showCpu, showCpuFreq, showGpu, showFps).count { it }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SideSegmentTab(
                                        title = strings.sbBatteryItemTemp,
                                        selected = showTemp,
                                        onClick = {
                                            if (!showTemp || activeMetricsCount > 1) {
                                                showTemp = !showTemp
                                                HookPreferences.setSbShowTemp(context, service, showTemp)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                    )
                                    SideSegmentTab(
                                        title = strings.sbBatteryItemPower,
                                        selected = showPower,
                                        onClick = {
                                            if (!showPower || activeMetricsCount > 1) {
                                                showPower = !showPower
                                                HookPreferences.setSbShowPower(context, service, showPower)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                    )
                                    SideSegmentTab(
                                        title = strings.sbBatteryItemFps,
                                        selected = showFps,
                                        onClick = {
                                            if (!showFps || activeMetricsCount > 1) {
                                                showFps = !showFps
                                                HookPreferences.setSbShowFps(context, service, showFps)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    SideSegmentTab(
                                        title = "CPU %",
                                        selected = showCpu,
                                        onClick = {
                                            if (!showCpu || activeMetricsCount > 1) {
                                                showCpu = !showCpu
                                                HookPreferences.setSbShowCpu(context, service, showCpu)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                    )
                                    SideSegmentTab(
                                        title = "CPU GHz",
                                        selected = showCpuFreq,
                                        onClick = {
                                            if (!showCpuFreq || activeMetricsCount > 1) {
                                                showCpuFreq = !showCpuFreq
                                                HookPreferences.setSbShowCpuFreq(context, service, showCpuFreq)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                    )
                                    SideSegmentTab(
                                        title = "GPU %",
                                        selected = showGpu,
                                        onClick = {
                                            if (!showGpu || activeMetricsCount > 1) {
                                                showGpu = !showGpu
                                                HookPreferences.setSbShowGpu(context, service, showGpu)
                                            }
                                        },
                                        modifier = Modifier
                                            .weight(1f)
                                            .border(
                                                width = 1.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                                shape = RoundedCornerShape(12.dp),
                                            ),
                                    )
                                }
                                if (showTemp) {
                                    MetricRefreshMsSlider(
                                        title = strings.sbTempRefreshTitle,
                                        intervalMs = tempRefreshMs,
                                        onIntervalMsChange = { next ->
                                            tempRefreshMs = next
                                            HookPreferences.setSbTempRefreshMs(context, service, next)
                                        },
                                    )
                                }
                                if (showPower) {
                                    MetricRefreshMsSlider(
                                        title = strings.sbPowerRefreshTitle,
                                        intervalMs = batteryRefreshMs,
                                        onIntervalMsChange = { next ->
                                            batteryRefreshMs = next
                                            HookPreferences.setSbBatteryRefreshMs(context, service, next)
                                        },
                                    )
                                }
                                if (showCpu) {
                                    MetricRefreshMsSlider(
                                        title = strings.sbCpuRefreshTitle,
                                        intervalMs = cpuRefreshMs,
                                        onIntervalMsChange = { next ->
                                            cpuRefreshMs = next
                                            HookPreferences.setSbCpuRefreshMs(context, service, next)
                                        },
                                    )
                                }
                                if (showCpuFreq) {
                                    MetricRefreshMsSlider(
                                        title = strings.sbCpuFreqRefreshTitle,
                                        intervalMs = cpuFreqRefreshMs,
                                        onIntervalMsChange = { next ->
                                            cpuFreqRefreshMs = next
                                            HookPreferences.setSbCpuFreqRefreshMs(context, service, next)
                                        },
                                    )
                                }
                                if (showGpu) {
                                    MetricRefreshMsSlider(
                                        title = strings.sbGpuRefreshTitle,
                                        intervalMs = gpuRefreshMs,
                                        onIntervalMsChange = { next ->
                                            gpuRefreshMs = next
                                            HookPreferences.setSbGpuRefreshMs(context, service, next)
                                        },
                                    )
                                }
                                if (showFps) {
                                    MetricRefreshMsSlider(
                                        title = strings.sbFpsRefreshTitle,
                                        intervalMs = fpsRefreshMs,
                                        onIntervalMsChange = { next ->
                                            fpsRefreshMs = next
                                            HookPreferences.setSbFpsRefreshMs(context, service, next)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5b. Per-side Custom Name / Text
            item {
                SmallTitle(text = strings.sbCustomTextSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.sbCustomTextDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                if (sideCustomInput.isEmpty()) {
                                    Text(
                                        text = strings.sbCustomTextHint,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                BasicTextField(
                                    value = sideCustomInput,
                                    onValueChange = { v ->
                                        if (v.length <= 36) {
                                            when (activeSide) {
                                                0 -> leftCustomInput = v
                                                1 -> rightCustomInput = v
                                                else -> lockLeftCustomInput = v
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = MiuixTheme.textStyles.body2.copy(
                                        color = MiuixTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            TextButton(
                                text = strings.sbSaveBtn,
                                enabled = sideCustomInput.trim() != sideCustomSaved,
                                onClick = {
                                    val clean = sideCustomInput.trim()
                                    when (activeSide) {
                                        0 -> {
                                            leftCustomSaved = clean
                                            leftCustomInput = clean
                                            HookPreferences.setSbLeftCustomText(context, service, clean)
                                        }
                                        1 -> {
                                            rightCustomSaved = clean
                                            rightCustomInput = clean
                                            HookPreferences.setSbRightCustomText(context, service, clean)
                                        }
                                        else -> {
                                            lockLeftCustomSaved = clean
                                            lockLeftCustomInput = clean
                                            HookPreferences.setSbLockLeftCustomText(context, service, clean)
                                        }
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }
                }
            }

            // 5c. Per-side Color & Font Size
            item {
                SmallTitle(text = strings.sbColorTitle)
                Card(modifier = Modifier.fillMaxWidth()) {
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.sbColorTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = when (sideRgbMode) {
                                        HookPreferences.SB_RGB_AUTO -> strings.sbRgbAuto
                                        HookPreferences.SB_RGB_CUSTOM -> strings.sbRgbCustom
                                        else -> sideColorHex.ifEmpty { strings.sbColorAuto }
                                    },
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            TextButton(
                                text = strings.sbColorPickerBtn,
                                onClick = {
                                    colorPickerForRgbAdd = false
                                    showColorPickerDialog = true
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        // Mode pills: Auto, RGB Rainbow, Custom RGB
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val isAuto = sideRgbMode == HookPreferences.SB_RGB_OFF && sideColorHex.isEmpty()
                            val isRgbAuto = sideRgbMode == HookPreferences.SB_RGB_AUTO
                            val isRgbCustom = sideRgbMode == HookPreferences.SB_RGB_CUSTOM

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isAuto) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable {
                                        when (activeSide) {
                                            0 -> {
                                                leftRgbMode = HookPreferences.SB_RGB_OFF
                                                leftColorHex = ""
                                                leftHexInput = ""
                                                HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                                HookPreferences.setSbLeftColorHex(context, service, "")
                                            }
                                            1 -> {
                                                rightRgbMode = HookPreferences.SB_RGB_OFF
                                                rightColorHex = ""
                                                rightHexInput = ""
                                                HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                                HookPreferences.setSbRightColorHex(context, service, "")
                                            }
                                            else -> {
                                                lockLeftRgbMode = HookPreferences.SB_RGB_OFF
                                                lockLeftColorHex = ""
                                                lockLeftHexInput = ""
                                                HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                                HookPreferences.setSbLockLeftColorHex(context, service, "")
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = strings.sbColorAuto,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isAuto) Color.White else MiuixTheme.colorScheme.onSurface,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isRgbAuto) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable {
                                        when (activeSide) {
                                            0 -> {
                                                leftRgbMode = HookPreferences.SB_RGB_AUTO
                                                HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_AUTO)
                                            }
                                            1 -> {
                                                rightRgbMode = HookPreferences.SB_RGB_AUTO
                                                HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_AUTO)
                                            }
                                            else -> {
                                                lockLeftRgbMode = HookPreferences.SB_RGB_AUTO
                                                HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_AUTO)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = strings.sbRgbAuto,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isRgbAuto) Color.White else MiuixTheme.colorScheme.onSurface,
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(
                                        if (isRgbCustom) MiuixTheme.colorScheme.primary
                                        else MiuixTheme.colorScheme.surfaceContainerHigh,
                                    )
                                    .clickable {
                                        when (activeSide) {
                                            0 -> {
                                                leftRgbMode = HookPreferences.SB_RGB_CUSTOM
                                                HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_CUSTOM)
                                            }
                                            1 -> {
                                                rightRgbMode = HookPreferences.SB_RGB_CUSTOM
                                                HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_CUSTOM)
                                            }
                                            else -> {
                                                lockLeftRgbMode = HookPreferences.SB_RGB_CUSTOM
                                                HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_CUSTOM)
                                            }
                                        }
                                    }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                Text(
                                    text = strings.sbRgbCustom,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isRgbCustom) Color.White else MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }

                        if (sideRgbMode == HookPreferences.SB_RGB_CUSTOM) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = strings.sbRgbCustomHint,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                sideRgbColors.forEachIndexed { idx, hex ->
                                    val c = parseComposeColorOrNull(hex) ?: Color.White
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(CircleShape)
                                            .border(
                                                width = 1.5.dp,
                                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.55f),
                                                shape = CircleShape,
                                            )
                                            .padding(3.dp)
                                            .clip(CircleShape)
                                            .background(c)
                                            .clickable(enabled = sideRgbColors.size > 2) {
                                                val updated = sideRgbColors.toMutableList().apply { removeAt(idx) }
                                                when (activeSide) {
                                                    0 -> {
                                                        leftRgbColors = updated
                                                        HookPreferences.setSbLeftRgbColors(context, service, updated)
                                                    }
                                                    1 -> {
                                                        rightRgbColors = updated
                                                        HookPreferences.setSbRightRgbColors(context, service, updated)
                                                    }
                                                    else -> {
                                                        lockLeftRgbColors = updated
                                                        HookPreferences.setSbLockLeftRgbColors(context, service, updated)
                                                    }
                                                }
                                            },
                                    )
                                }
                                if (sideRgbColors.size < 6) {
                                    TextButton(
                                        text = strings.sbRgbAddColorBtn,
                                        onClick = {
                                            colorPickerForRgbAdd = true
                                            showColorPickerDialog = true
                                        },
                                        colors = ButtonDefaults.textButtonColorsPrimary(),
                                    )
                                }
                            }
                        }

                        if (sideRgbMode != HookPreferences.SB_RGB_OFF) {
                            Spacer(Modifier.height(10.dp))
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
                                    text = "${rgbSpeed}/10",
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
                                        HookPreferences.setSbRgbSpeed(context, service, next)
                                    }
                                },
                                valueRange = 1f..10f,
                                steps = 8,
                            )
                        }

                        Spacer(Modifier.height(10.dp))
                        // Quick static color dots
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            COLOR_PRESETS.forEach { preset ->
                                val presetColor = parseComposeColorOrNull(preset) ?: Color.White
                                val selected = sideRgbMode == HookPreferences.SB_RGB_OFF &&
                                    sideColorHex.equals(preset, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = if (selected) 2.5.dp else 1.dp,
                                            color = if (selected) MiuixTheme.colorScheme.primary
                                            else MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                                            shape = CircleShape,
                                        )
                                        .padding(3.dp)
                                        .clip(CircleShape)
                                        .background(presetColor)
                                        .clickable {
                                            when (activeSide) {
                                                0 -> {
                                                    leftRgbMode = HookPreferences.SB_RGB_OFF
                                                    leftColorHex = preset
                                                    leftHexInput = preset
                                                    HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                                    HookPreferences.setSbLeftColorHex(context, service, preset)
                                                }
                                                1 -> {
                                                    rightRgbMode = HookPreferences.SB_RGB_OFF
                                                    rightColorHex = preset
                                                    rightHexInput = preset
                                                    HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                                    HookPreferences.setSbRightColorHex(context, service, preset)
                                                }
                                                else -> {
                                                    lockLeftRgbMode = HookPreferences.SB_RGB_OFF
                                                    lockLeftColorHex = preset
                                                    lockLeftHexInput = preset
                                                    HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                                    HookPreferences.setSbLockLeftColorHex(context, service, preset)
                                                }
                                            }
                                        },
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))
                        val parsedHex = HookPreferences.normalizeColorHex(sideHexInput)
                        val swatchColor = parseComposeColorOrNull(parsedHex)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor ?: MiuixTheme.colorScheme.surfaceContainerHigh)
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.4f),
                                        shape = CircleShape,
                                    )
                                    .clickable {
                                        colorPickerForRgbAdd = false
                                        showColorPickerDialog = true
                                    },
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 9.dp),
                            ) {
                                if (sideHexInput.isEmpty()) {
                                    Text(
                                        text = strings.sbColorHexHint,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                BasicTextField(
                                    value = sideHexInput,
                                    onValueChange = { v ->
                                        if (v.length <= 9) {
                                            when (activeSide) {
                                                0 -> leftHexInput = v
                                                1 -> rightHexInput = v
                                                else -> lockLeftHexInput = v
                                            }
                                        }
                                    },
                                    singleLine = true,
                                    textStyle = MiuixTheme.textStyles.body2.copy(
                                        color = MiuixTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            TextButton(
                                text = strings.sbSaveBtn,
                                enabled = parsedHex.isNotEmpty() && (parsedHex != sideColorHex || sideRgbMode != HookPreferences.SB_RGB_OFF),
                                onClick = {
                                    when (activeSide) {
                                        0 -> {
                                            leftRgbMode = HookPreferences.SB_RGB_OFF
                                            leftColorHex = parsedHex
                                            leftHexInput = parsedHex
                                            HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                            HookPreferences.setSbLeftColorHex(context, service, parsedHex)
                                        }
                                        1 -> {
                                            rightRgbMode = HookPreferences.SB_RGB_OFF
                                            rightColorHex = parsedHex
                                            rightHexInput = parsedHex
                                            HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                            HookPreferences.setSbRightColorHex(context, service, parsedHex)
                                        }
                                        else -> {
                                            lockLeftRgbMode = HookPreferences.SB_RGB_OFF
                                            lockLeftColorHex = parsedHex
                                            lockLeftHexInput = parsedHex
                                            HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                                            HookPreferences.setSbLockLeftColorHex(context, service, parsedHex)
                                        }
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                text = strings.sbSubSizeTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${sideTextSp} sp",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = sideTextSp.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(sideMinSp, sideMaxSp)
                                if (next != sideTextSp) {
                                    when (activeSide) {
                                        0 -> {
                                            leftTextSp = next
                                            HookPreferences.setSbLeftTextSp(context, service, next)
                                        }
                                        1 -> {
                                            rightTextSp = next
                                            HookPreferences.setSbRightTextSp(context, service, next)
                                        }
                                        else -> {
                                            lockLeftTextSp = next
                                            HookPreferences.setSbLockLeftTextSp(context, service, next)
                                        }
                                    }
                                }
                            },
                            valueRange = sideMinSp.toFloat()..sideMaxSp.toFloat(),
                            steps = (sideMaxSp - sideMinSp - 1).coerceAtLeast(0),
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                text = strings.sbFontWeightTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$sideFontWeight",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight(sideFontWeight),
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = sideFontWeight.toFloat(),
                            onValueChange = { raw ->
                                val next = ((raw / 100f).roundToInt() * 100).coerceIn(200, 900)
                                if (next != sideFontWeight) {
                                    when (activeSide) {
                                        0 -> {
                                            leftFontWeight = next
                                            HookPreferences.setSbLeftFontWeight(context, service, next)
                                        }
                                        1 -> {
                                            rightFontWeight = next
                                            HookPreferences.setSbRightFontWeight(context, service, next)
                                        }
                                        else -> {
                                            lockLeftFontWeight = next
                                            HookPreferences.setSbLockLeftFontWeight(context, service, next)
                                        }
                                    }
                                }
                            },
                            valueRange = 200f..900f,
                            steps = 6,
                        )
                    }
                }
            }

            // 5d. Per-side 4-Way Position Sliders (Up/Down & Left/Right)
            item {
                val hasSideOffset = sideOffsetY != 0 || sideOffsetX != 0
                SmallTitle(text = strings.sbOffsetSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.sbOffsetDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    StatusBarOffsetSliderRow(
                        title = strings.sbOffsetYTitle,
                        valueDp = sideOffsetY,
                        minDp = sideMinY,
                        maxDp = sideMaxY,
                        onValueChange = { next ->
                            when (activeSide) {
                                0 -> {
                                    leftOffsetYDp = next
                                    HookPreferences.setSbLeftOffsetYDp(context, service, next)
                                }
                                1 -> {
                                    rightOffsetYDp = next
                                    HookPreferences.setSbRightOffsetYDp(context, service, next)
                                }
                                else -> {
                                    lockLeftOffsetYDp = next
                                    HookPreferences.setSbLockLeftOffsetYDp(context, service, next)
                                }
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    StatusBarOffsetSliderRow(
                        title = strings.sbOffsetXTitle,
                        valueDp = sideOffsetX,
                        minDp = sideMinX,
                        maxDp = sideMaxX,
                        onValueChange = { next ->
                            when (activeSide) {
                                0 -> {
                                    leftOffsetXDp = next
                                    HookPreferences.setSbLeftOffsetXDp(context, service, next)
                                }
                                1 -> {
                                    rightOffsetXDp = next
                                    HookPreferences.setSbRightOffsetXDp(context, service, next)
                                }
                                else -> {
                                    lockLeftOffsetXDp = next
                                    HookPreferences.setSbLockLeftOffsetXDp(context, service, next)
                                }
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        TextButton(
                            text = strings.sbOffsetResetBtn,
                            enabled = hasSideOffset,
                            onClick = {
                                when (activeSide) {
                                    0 -> {
                                        leftOffsetYDp = 0
                                        leftOffsetXDp = 0
                                        HookPreferences.setSbLeftOffsetYDp(context, service, 0)
                                        HookPreferences.setSbLeftOffsetXDp(context, service, 0)
                                    }
                                    1 -> {
                                        rightOffsetYDp = 0
                                        rightOffsetXDp = 0
                                        HookPreferences.setSbRightOffsetYDp(context, service, 0)
                                        HookPreferences.setSbRightOffsetXDp(context, service, 0)
                                    }
                                    else -> {
                                        lockLeftOffsetYDp = 0
                                        lockLeftOffsetXDp = 0
                                        HookPreferences.setSbLockLeftOffsetYDp(context, service, 0)
                                        HookPreferences.setSbLockLeftOffsetXDp(context, service, 0)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 5e. Below-Status-Bar Scrolling Marquee Strip (no height expansion)
            item {
                StatusBarMarqueeSection()
            }

            // 6. Notes Card
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.sbDetailNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }

    if (showColorPickerDialog) {
        val initialSideHex = if (colorPickerForRgbAdd) {
            "#38BDF8"
        } else {
            when (activeSide) {
                0 -> leftColorHex
                1 -> rightColorHex
                else -> lockLeftColorHex
            }
        }
        HsvColorPickerDialog(
            title = strings.sbColorPickerTitle,
            initialHex = initialSideHex,
            opacityLabel = strings.sbColorOpacityLabel,
            autoLabel = strings.sbColorAuto,
            cancelLabel = strings.cancel,
            confirmLabel = "OK",
            onSelectAuto = {
                when (activeSide) {
                    0 -> {
                        leftRgbMode = HookPreferences.SB_RGB_OFF
                        leftColorHex = ""
                        leftHexInput = ""
                        HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                        HookPreferences.setSbLeftColorHex(context, service, "")
                    }
                    1 -> {
                        rightRgbMode = HookPreferences.SB_RGB_OFF
                        rightColorHex = ""
                        rightHexInput = ""
                        HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                        HookPreferences.setSbRightColorHex(context, service, "")
                    }
                    else -> {
                        lockLeftRgbMode = HookPreferences.SB_RGB_OFF
                        lockLeftColorHex = ""
                        lockLeftHexInput = ""
                        HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                        HookPreferences.setSbLockLeftColorHex(context, service, "")
                    }
                }
                showColorPickerDialog = false
            },
            onDismiss = { showColorPickerDialog = false },
            onConfirm = { pickedHex ->
                if (colorPickerForRgbAdd) {
                    when (activeSide) {
                        0 -> {
                            val updated = (leftRgbColors + pickedHex).take(6)
                            leftRgbColors = updated
                            leftRgbMode = HookPreferences.SB_RGB_CUSTOM
                            HookPreferences.setSbLeftRgbColors(context, service, updated)
                            HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_CUSTOM)
                        }
                        1 -> {
                            val updated = (rightRgbColors + pickedHex).take(6)
                            rightRgbColors = updated
                            rightRgbMode = HookPreferences.SB_RGB_CUSTOM
                            HookPreferences.setSbRightRgbColors(context, service, updated)
                            HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_CUSTOM)
                        }
                        else -> {
                            val updated = (lockLeftRgbColors + pickedHex).take(6)
                            lockLeftRgbColors = updated
                            lockLeftRgbMode = HookPreferences.SB_RGB_CUSTOM
                            HookPreferences.setSbLockLeftRgbColors(context, service, updated)
                            HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_CUSTOM)
                        }
                    }
                } else {
                    when (activeSide) {
                        0 -> {
                            leftRgbMode = HookPreferences.SB_RGB_OFF
                            leftColorHex = pickedHex
                            leftHexInput = pickedHex
                            HookPreferences.setSbLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                            HookPreferences.setSbLeftColorHex(context, service, pickedHex)
                        }
                        1 -> {
                            rightRgbMode = HookPreferences.SB_RGB_OFF
                            rightColorHex = pickedHex
                            rightHexInput = pickedHex
                            HookPreferences.setSbRightRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                            HookPreferences.setSbRightColorHex(context, service, pickedHex)
                        }
                        else -> {
                            lockLeftRgbMode = HookPreferences.SB_RGB_OFF
                            lockLeftColorHex = pickedHex
                            lockLeftHexInput = pickedHex
                            HookPreferences.setSbLockLeftRgbMode(context, service, HookPreferences.SB_RGB_OFF)
                            HookPreferences.setSbLockLeftColorHex(context, service, pickedHex)
                        }
                    }
                }
                showColorPickerDialog = false
            },
        )
    }
}

private val PREVIEW_RAINBOW_COLORS = listOf(
    Color(0xFFFF3366),
    Color(0xFFFF9922),
    Color(0xFFFFEE33),
    Color(0xFF33EE66),
    Color(0xFF22DDFF),
    Color(0xFF5577FF),
    Color(0xFFCC44FF),
    Color(0xFFFF3366),
)

private fun buildPreviewWaveBrush(
    rgbMode: String,
    rgbHexList: List<String>,
    phase: Float,
    waveWidthPx: Float,
    phaseOffsetPx: Float,
): Brush? {
    val colors: List<Color> = when (rgbMode) {
        HookPreferences.SB_RGB_AUTO -> PREVIEW_RAINBOW_COLORS
        HookPreferences.SB_RGB_CUSTOM -> {
            val parsed = rgbHexList.mapNotNull { parseComposeColorOrNull(it) }
            if (parsed.size < 2) return null else parsed + parsed.first()
        }
        else -> return null
    }
    val w = waveWidthPx.coerceAtLeast(120f)
    val shiftPx = phase * w + phaseOffsetPx
    return Brush.linearGradient(
        colors = colors,
        start = Offset(shiftPx - w, 0f),
        end = Offset(shiftPx, 0f),
        tileMode = TileMode.Repeated,
    )
}

private fun parseComposeColorOrNull(hex: String): Color? {
    val clean = HookPreferences.normalizeColorHex(hex)
    if (clean.isEmpty()) return null
    return runCatching { Color(AndroidColor.parseColor(clean)) }.getOrNull()
}

@Composable
private fun SideSegmentTab(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) Color.White else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StatusBarSlotOptionRow(
    title: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(CircleShape)
                .border(
                    width = if (selected) 6.dp else 1.5.dp,
                    color = if (selected) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.5f)
                    },
                    shape = CircleShape,
                ),
        )
    }
}

@Composable
private fun StatusBarOffsetSliderRow(
    title: String,
    valueDp: Int,
    minDp: Int,
    maxDp: Int,
    onValueChange: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = when {
                    valueDp > 0 -> "+${valueDp} dp"
                    else -> "${valueDp} dp"
                },
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = if (valueDp == 0) {
                    MiuixTheme.colorScheme.onSurfaceVariantSummary
                } else {
                    MiuixTheme.colorScheme.primary
                },
            )
        }
        Spacer(Modifier.height(6.dp))
        Slider(
            value = valueDp.toFloat(),
            onValueChange = { raw ->
                val next = raw.roundToInt().coerceIn(minDp, maxDp)
                if (next != valueDp) {
                    onValueChange(next)
                }
            },
            valueRange = minDp.toFloat()..maxDp.toFloat(),
            steps = (maxDp - minDp - 1).coerceAtLeast(0),
        )
    }
}

@Composable
private fun MetricRefreshMsSlider(
    title: String,
    intervalMs: Int,
    onIntervalMsChange: (Int) -> Unit,
) {
    val clamped = ((intervalMs + 50) / 100 * 100).coerceIn(500, 10000)
    Spacer(Modifier.height(12.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer)
                    .clickable(enabled = clamped > 500) {
                        onIntervalMsChange((clamped - 100).coerceIn(500, 10000))
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "−",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Bold,
                    color = if (clamped > 500) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface,
                )
            }
            Text(
                text = String.format(Locale.US, "%.1fs", clamped / 1000f),
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(7.dp))
                    .background(MiuixTheme.colorScheme.secondaryContainer)
                    .clickable(enabled = clamped < 10000) {
                        onIntervalMsChange((clamped + 100).coerceIn(500, 10000))
                    }
                    .padding(horizontal = 8.dp, vertical = 2.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "+",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Bold,
                    color = if (clamped < 10000) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.disabledOnSurface,
                )
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Slider(
        value = clamped / 1000f,
        onValueChange = { raw ->
            val snapped = ((raw * 10f).roundToInt() * 100).coerceIn(500, 10000)
            if (snapped != clamped) {
                onIntervalMsChange(snapped)
            }
        },
        valueRange = 0.5f..10.0f,
    )
}

@Composable
private fun StatusBarSimpleRow(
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
            fontWeight = FontWeight.Medium,
            color = color,
        )
    }
}
