package com.originhooks.app.ui.miuix

import android.app.ActivityManager
import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.xposed.handlers.launcher.RecentsRamInfoHook
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

private const val PREVIEW_GIB = 1_073_741_824.0

@Composable
fun RecentsRamInfoSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var position by remember { mutableStateOf(HookPreferences.getRecentsRamPosition(context, service)) }
    var format by remember { mutableStateOf(HookPreferences.getRecentsRamFormat(context, service)) }
    var style by remember { mutableStateOf(HookPreferences.getRecentsRamStyle(context, service)) }
    var roundTotal by remember { mutableStateOf(HookPreferences.isRecentsRamRoundTotal(context, service)) }
    var colorByLoad by remember { mutableStateOf(HookPreferences.isRecentsRamColorByLoad(context, service)) }
    var textSizeSp by remember { mutableIntStateOf(HookPreferences.getRecentsRamTextSizeSp(context, service)) }
    var bgAlphaPct by remember { mutableIntStateOf(HookPreferences.getRecentsRamBgAlpha(context, service)) }
    var offsetXDp by remember { mutableIntStateOf(HookPreferences.getRecentsRamOffsetXDp(context, service)) }
    var offsetYDp by remember { mutableIntStateOf(HookPreferences.getRecentsRamOffsetYDp(context, service)) }

    var liveUsedRatio by remember { mutableFloatStateOf(0.54f) }
    var liveRamLabel by remember { mutableStateOf("8.6 / 16 GB") }

    LaunchedEffect(format, roundTotal) {
        while (true) {
            val (label, ratio) = readLiveDeviceRamPreview(context, format, roundTotal)
            liveRamLabel = label
            liveUsedRatio = ratio
            delay(1500L)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = s.featRecentsRamTitle,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = s.back, tint = MiuixTheme.colorScheme.onSurface)
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                RecentsRamLivePreviewCard(
                    label = liveRamLabel,
                    usedRatio = liveUsedRatio,
                    position = position,
                    style = style,
                    colorByLoad = colorByLoad,
                    textSizeSp = textSizeSp,
                    bgAlphaPct = bgAlphaPct,
                    offsetXDp = offsetXDp,
                    offsetYDp = offsetYDp,
                )
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = s.featRecentsRamTitle,
                        summary = s.featRecentsRamDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                }
            }

            item { SmallTitle(text = s.recentsRamPositionSection) }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val posOptions = listOf(
                            HookPreferences.RECENTS_RAM_POS_TOP_RIGHT to s.recentsRamPosTopRight,
                            HookPreferences.RECENTS_RAM_POS_TOP_LEFT to s.recentsRamPosTopLeft,
                            HookPreferences.RECENTS_RAM_POS_BOTTOM_RIGHT to s.recentsRamPosBottomRight,
                            HookPreferences.RECENTS_RAM_POS_BOTTOM_LEFT to s.recentsRamPosBottomLeft,
                        )
                        posOptions.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.forEach { (value, label) ->
                                    RecentsRamOptionChip(
                                        label = label,
                                        selected = position == value,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            position = value
                                            HookPreferences.setRecentsRamPosition(context, service, value)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SmallTitle(text = s.recentsRamFormatSection) }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fmtOptions = listOf(
                            HookPreferences.RECENTS_RAM_FMT_USED_TOTAL to s.recentsRamFmtUsedTotal,
                            HookPreferences.RECENTS_RAM_FMT_USED_TOTAL_PCT to s.recentsRamFmtUsedTotalPct,
                            HookPreferences.RECENTS_RAM_FMT_RAM_USED_TOTAL to s.recentsRamFmtRamPrefix,
                            HookPreferences.RECENTS_RAM_FMT_FREE_TOTAL to s.recentsRamFmtFreeTotal,
                        )
                        fmtOptions.chunked(2).forEach { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                row.forEach { (value, label) ->
                                    RecentsRamOptionChip(
                                        label = label,
                                        selected = format == value,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            format = value
                                            HookPreferences.setRecentsRamFormat(context, service, value)
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { SmallTitle(text = s.recentsRamStyleSection) }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val styles = listOf(
                                HookPreferences.RECENTS_RAM_STYLE_PILL to s.recentsRamStylePill,
                                HookPreferences.RECENTS_RAM_STYLE_PROGRESS to s.recentsRamStyleProgress,
                                HookPreferences.RECENTS_RAM_STYLE_MINIMAL to s.recentsRamStyleMinimal,
                            )
                            styles.forEach { (value, label) ->
                                RecentsRamOptionChip(
                                    label = label,
                                    selected = style == value,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        style = value
                                        HookPreferences.setRecentsRamStyle(context, service, value)
                                    },
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = s.recentsRamRoundTotalTitle,
                            summary = s.recentsRamRoundTotalDesc,
                            checked = roundTotal,
                            onCheckedChange = {
                                roundTotal = it
                                HookPreferences.setRecentsRamRoundTotal(context, service, it)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = s.recentsRamColorByLoadTitle,
                            summary = s.recentsRamColorByLoadDesc,
                            checked = colorByLoad,
                            onCheckedChange = {
                                colorByLoad = it
                                HookPreferences.setRecentsRamColorByLoad(context, service, it)
                            },
                        )
                    }
                }
            }

            item { SmallTitle(text = s.recentsRamTuningSection) }
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        RecentsRamSliderRow(
                            title = s.recentsRamTextSizeLabel,
                            valueText = "${textSizeSp} sp",
                            value = textSizeSp.toFloat(),
                            range = HookPreferences.RECENTS_RAM_TEXT_SIZE_MIN.toFloat()..
                                HookPreferences.RECENTS_RAM_TEXT_SIZE_MAX.toFloat(),
                            onValueChange = {
                                val v = it.roundToInt()
                                textSizeSp = v
                                HookPreferences.setRecentsRamTextSizeSp(context, service, v)
                            },
                        )
                        if (style != HookPreferences.RECENTS_RAM_STYLE_MINIMAL) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            RecentsRamSliderRow(
                                title = s.recentsRamBgAlphaLabel,
                                valueText = "$bgAlphaPct%",
                                value = bgAlphaPct.toFloat(),
                                range = HookPreferences.RECENTS_RAM_BG_ALPHA_MIN.toFloat()..
                                    HookPreferences.RECENTS_RAM_BG_ALPHA_MAX.toFloat(),
                                onValueChange = {
                                    val v = it.roundToInt()
                                    bgAlphaPct = v
                                    HookPreferences.setRecentsRamBgAlpha(context, service, v)
                                },
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        RecentsRamSliderRow(
                            title = s.recentsRamOffsetXLabel,
                            valueText = "${if (offsetXDp > 0) "+" else ""}${offsetXDp} dp",
                            value = offsetXDp.toFloat(),
                            range = HookPreferences.RECENTS_RAM_OFFSET_X_MIN.toFloat()..
                                HookPreferences.RECENTS_RAM_OFFSET_X_MAX.toFloat(),
                            onValueChange = {
                                val v = it.roundToInt()
                                offsetXDp = v
                                HookPreferences.setRecentsRamOffsetXDp(context, service, v)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        RecentsRamSliderRow(
                            title = s.recentsRamOffsetYLabel,
                            valueText = "${if (offsetYDp > 0) "+" else ""}${offsetYDp} dp",
                            value = offsetYDp.toFloat(),
                            range = HookPreferences.RECENTS_RAM_OFFSET_Y_MIN.toFloat()..
                                HookPreferences.RECENTS_RAM_OFFSET_Y_MAX.toFloat(),
                            onValueChange = {
                                val v = it.roundToInt()
                                offsetYDp = v
                                HookPreferences.setRecentsRamOffsetYDp(context, service, v)
                            },
                        )
                    }
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = s.recentsRamNote,
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentsRamLivePreviewCard(
    label: String,
    usedRatio: Float,
    position: String,
    style: String,
    colorByLoad: Boolean,
    textSizeSp: Int,
    bgAlphaPct: Int,
    offsetXDp: Int,
    offsetYDp: Int,
) {
    val accentColor = if (colorByLoad) {
        when {
            usedRatio >= 0.85f -> Color(0xFFF87171)
            usedRatio >= 0.70f -> Color(0xFFFBBF24)
            else -> Color(0xFF34D399)
        }
    } else {
        Color(0xFF60A5FA)
    }

    val badgeAlignment = when (position) {
        HookPreferences.RECENTS_RAM_POS_TOP_LEFT -> Alignment.TopStart
        HookPreferences.RECENTS_RAM_POS_BOTTOM_RIGHT -> Alignment.BottomEnd
        HookPreferences.RECENTS_RAM_POS_BOTTOM_LEFT -> Alignment.BottomStart
        else -> Alignment.TopEnd
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        Color(0xFF1A2236),
                        Color(0xFF28203E),
                        Color(0xFF162436),
                    ),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .padding(14.dp),
    ) {
        // Stylized stacked Recents cards in center
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = (-22).dp, y = 4.dp)
                .size(width = 76.dp, height = 104.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color.White.copy(alpha = 0.08f))
                .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .offset(x = 12.dp, y = (-2).dp)
                .size(width = 88.dp, height = 114.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(Color(0xFF334155), Color(0xFF1E293B)),
                    ),
                )
                .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(16.dp)),
        )

        // Simulated Clear-All button centered at bottom
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .size(30.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.18f))
                .border(1.dp, Color.White.copy(alpha = 0.24f), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(text = "×", color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }

        // Live RAM badge at selected corner (OriginOS Liquid Glass matching Clear-All button)
        val isMinimal = style == HookPreferences.RECENTS_RAM_STYLE_MINIMAL
        val isProgress = style == HookPreferences.RECENTS_RAM_STYLE_PROGRESS
        val previewOffX = (offsetXDp * 0.25f).dp
        val previewOffY = (offsetYDp * 0.25f).dp
        val pillShape = RoundedCornerShape(if (isProgress) 12.dp else 999.dp)
        val glassIntensity = (bgAlphaPct / 100f).coerceIn(0f, 1f)

        Column(
            modifier = Modifier
                .align(badgeAlignment)
                .offset(x = previewOffX, y = previewOffY)
                .then(
                    if (isMinimal) {
                        Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                    } else {
                        Modifier
                            .clip(pillShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(
                                        Color(0xFFEAF2FF).copy(alpha = 0.14f + glassIntensity * 0.22f),
                                        Color(0xFFD6E4FA).copy(alpha = 0.08f + glassIntensity * 0.14f),
                                    ),
                                ),
                            )
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (bgAlphaPct == 0) 0f else 0.52f),
                                        Color.White.copy(alpha = if (bgAlphaPct == 0) 0f else 0.16f),
                                        Color.White.copy(alpha = if (bgAlphaPct == 0) 0f else 0.36f),
                                    ),
                                ),
                                shape = pillShape,
                            )
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    },
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!isProgress) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = textSizeSp.coerceIn(10, 16).sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
            }
            if (isProgress) {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .width(84.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(Color.White.copy(alpha = 0.22f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(usedRatio.coerceIn(0.05f, 1f))
                            .height(3.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(accentColor),
                    )
                }
            }
        }
    }
}

@Composable
private fun RecentsRamOptionChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg = if (selected) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
    } else {
        MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    val border = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
    }
    val textColor = if (selected) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun RecentsRamSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    BasicComponent {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
            )
        }
    }
}

private fun readLiveDeviceRamPreview(
    context: Context,
    format: String,
    roundTotal: Boolean,
): Pair<String, Float> {
    val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val mi = ActivityManager.MemoryInfo()
    if (am != null) {
        runCatching { am.getMemoryInfo(mi) }
    }
    val totalBytes = mi.totalMem.coerceAtLeast(1L)
    val availBytes = mi.availMem.coerceIn(0L, totalBytes)
    val exactTotalGb = totalBytes / PREVIEW_GIB
    val availGb = availBytes / PREVIEW_GIB

    val displayTotalGb: Double
    val displayUsedGb: Double
    val totalStr: String
    if (roundTotal) {
        val marketed = RecentsRamInfoHook.snapToMarketedRamGb(exactTotalGb)
        displayTotalGb = marketed.toDouble()
        displayUsedGb = (displayTotalGb - availGb).coerceIn(0.0, displayTotalGb)
        totalStr = marketed.toString()
    } else {
        displayTotalGb = exactTotalGb
        displayUsedGb = ((totalBytes - availBytes).coerceAtLeast(0L)) / PREVIEW_GIB
        totalStr = String.format(Locale.US, "%.1f", displayTotalGb)
    }

    val ratio = (displayUsedGb / displayTotalGb).toFloat().coerceIn(0f, 1f)
    val pct = (ratio * 100f).roundToInt().coerceIn(0, 100)
    val usedStr = String.format(Locale.US, "%.1f", displayUsedGb)
    val availStr = String.format(Locale.US, "%.1f", availGb.coerceIn(0.0, displayTotalGb))

    val text = when (format) {
        HookPreferences.RECENTS_RAM_FMT_USED_TOTAL_PCT -> "$usedStr / $totalStr GB · $pct%"
        HookPreferences.RECENTS_RAM_FMT_RAM_USED_TOTAL -> "RAM $usedStr / $totalStr GB"
        HookPreferences.RECENTS_RAM_FMT_FREE_TOTAL ->
            "${RecentsRamInfoHook.localizedFreePrefix()} $availStr / $totalStr GB"
        else -> "$usedStr / $totalStr GB"
    }
    return text to ratio
}
