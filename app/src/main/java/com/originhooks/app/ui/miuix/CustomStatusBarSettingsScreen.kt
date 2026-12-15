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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.preference.SwitchPreference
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
    var landscapeAdapt by remember {
        mutableStateOf(HookPreferences.isSbLandscapeAdapt(context, service))
    }
    var batteryUnit by remember {
        mutableStateOf(HookPreferences.getSbBatteryUnit(context, service))
    }
    var batteryRefreshSec by remember {
        mutableIntStateOf(HookPreferences.getSbBatteryRefreshSec(context, service))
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
        HookPreferences.SB_CONTENT_BATTERY -> if (batteryUnit == HookPreferences.SB_BATTERY_UNIT_MA) {
            "34.2°C -720mA"
        } else {
            "34.2°C -2.8W"
        }
        else -> ""
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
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
                    val leftPreviewColor = parseComposeColorOrNull(leftColorHex) ?: Color(0xE6FFFFFF)
                    val rightPreviewColor = parseComposeColorOrNull(rightColorHex) ?: Color(0xE6FFFFFF)
                    val lockLeftPreviewColor = parseComposeColorOrNull(lockLeftColorHex) ?: Color.White
                    val barHeight = (40 + extraHeightDp).dp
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
                                    .fillMaxWidth(0.43f),
                                contentAlignment = Alignment.CenterStart,
                            ) {
                                if (lockLeftPreview.isNotEmpty()) {
                                    Text(
                                        text = lockLeftPreview,
                                        color = lockLeftPreviewColor,
                                        fontSize = lockLeftTextSp.sp,
                                        fontWeight = FontWeight.Medium,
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
                            // Left side preview
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .fillMaxWidth(0.43f),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Text(
                                    text = timeText,
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                )
                                if (leftPreview.isNotEmpty()) {
                                    Text(
                                        text = leftPreview,
                                        color = leftPreviewColor,
                                        fontSize = leftTextSp.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.offset(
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

                        // Right side preview
                        Column(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxWidth(0.43f),
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = "5G  97%",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                            if (!isLockPreview && rightPreview.isNotEmpty()) {
                                Text(
                                    text = rightPreview,
                                    color = rightPreviewColor,
                                    fontSize = rightTextSp.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.offset(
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
                        label = strings.privacyStateLabel,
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
                            )
                            Text(
                                text = if (extraHeightDp == 0) strings.uiScaleReset else "+${extraHeightDp} dp",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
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
                    SwitchPreference(
                        title = strings.sbLandscapeAdaptTitle,
                        summary = strings.sbLandscapeAdaptDesc,
                        checked = landscapeAdapt,
                        onCheckedChange = { checked ->
                            landscapeAdapt = checked
                            HookPreferences.setSbLandscapeAdapt(context, service, checked)
                        },
                    )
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
                                text = strings.sbBatteryRefreshTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${batteryRefreshSec}s",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.sbBatteryRefreshDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = batteryRefreshSec.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(1, 30)
                                if (next != batteryRefreshSec) {
                                    batteryRefreshSec = next
                                    HookPreferences.setSbBatteryRefreshSec(context, service, next)
                                }
                            },
                            valueRange = 1f..30f,
                            steps = 28,
                        )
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
            val sideMinSp = if (activeSide == 2) 9 else 7
            val sideMaxSp = if (activeSide == 2) 16 else 12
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
                            Text(
                                text = strings.sbColorTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = sideColorHex.ifEmpty { strings.sbColorAuto },
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        // Auto pill + quick color dots
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val isAuto = sideColorHex.isEmpty()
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
                                                leftColorHex = ""
                                                leftHexInput = ""
                                                HookPreferences.setSbLeftColorHex(context, service, "")
                                            }
                                            1 -> {
                                                rightColorHex = ""
                                                rightHexInput = ""
                                                HookPreferences.setSbRightColorHex(context, service, "")
                                            }
                                            else -> {
                                                lockLeftColorHex = ""
                                                lockLeftHexInput = ""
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

                            COLOR_PRESETS.forEach { preset ->
                                val presetColor = parseComposeColorOrNull(preset) ?: Color.White
                                val selected = sideColorHex.equals(preset, ignoreCase = true)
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
                                                    leftColorHex = preset
                                                    leftHexInput = preset
                                                    HookPreferences.setSbLeftColorHex(context, service, preset)
                                                }
                                                1 -> {
                                                    rightColorHex = preset
                                                    rightHexInput = preset
                                                    HookPreferences.setSbRightColorHex(context, service, preset)
                                                }
                                                else -> {
                                                    lockLeftColorHex = preset
                                                    lockLeftHexInput = preset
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
                                    ),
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
                                enabled = parsedHex.isNotEmpty() && parsedHex != sideColorHex,
                                onClick = {
                                    when (activeSide) {
                                        0 -> {
                                            leftColorHex = parsedHex
                                            leftHexInput = parsedHex
                                            HookPreferences.setSbLeftColorHex(context, service, parsedHex)
                                        }
                                        1 -> {
                                            rightColorHex = parsedHex
                                            rightHexInput = parsedHex
                                            HookPreferences.setSbRightColorHex(context, service, parsedHex)
                                        }
                                        else -> {
                                            lockLeftColorHex = parsedHex
                                            lockLeftHexInput = parsedHex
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
