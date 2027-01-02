package com.originhooks.app.ui.miuix

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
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
import com.originhooks.app.util.VietnameseLunarCalendar
import java.util.Calendar
import java.util.Locale
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val SYSUI_GREEN = Color(0xFF2E9E5B)
private val SYSUI_WARN = Color(0xFFD97706)

@Composable
private fun SysUiSliderRow(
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
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ScopeStatusRow(label: String, granted: Boolean) {
    val strings = LocalAppStrings.current
    BasicComponent(
        title = label,
        endActions = {
            Text(
                text = if (granted) strings.sysUiScopeGranted else strings.sysUiScopeMissing,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = if (granted) SYSUI_GREEN else SYSUI_WARN,
            )
        },
    )
}

@Composable
fun CenteredNotifClockSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var scalePct by remember { mutableIntStateOf(HookPreferences.getNotifClockScale(context, service)) }
    var glassEnabled by remember { mutableStateOf(HookPreferences.isNotifClockGlassEnabled(context, service)) }
    var lunarEnabled by remember { mutableStateOf(HookPreferences.isNotifClockLunarEnabled(context, service)) }
    var lunarFormat by remember { mutableIntStateOf(HookPreferences.getNotifClockLunarFormat(context, service)) }
    var lunarPos by remember { mutableIntStateOf(HookPreferences.getNotifClockLunarPosition(context, service)) }
    var lunarSep by remember { mutableIntStateOf(HookPreferences.getNotifClockLunarSep(context, service)) }

    val previewCal = remember { Calendar.getInstance() }
    val previewWeekday = remember(previewCal) {
        when (previewCal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "Chủ nhật"
            Calendar.MONDAY -> "Thứ 2"
            Calendar.TUESDAY -> "Thứ 3"
            Calendar.WEDNESDAY -> "Thứ 4"
            Calendar.THURSDAY -> "Thứ 5"
            Calendar.FRIDAY -> "Thứ 6"
            Calendar.SATURDAY -> "Thứ 7"
            else -> ""
        }
    }
    val previewSolar = remember(previewCal) {
        "${previewCal.get(Calendar.DAY_OF_MONTH)} tháng ${previewCal.get(Calendar.MONTH) + 1}, ${previewCal.get(Calendar.YEAR)}"
    }
    val previewTime = remember(previewCal) {
        String.format(
            Locale.US,
            "%02d:%02d",
            previewCal.get(Calendar.HOUR_OF_DAY),
            previewCal.get(Calendar.MINUTE),
        )
    }
    val previewLunar = remember(previewCal, lunarFormat) {
        VietnameseLunarCalendar.formatLunarPreset(previewCal, lunarFormat)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featCenteredNotifClockTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featCenteredNotifClockTitle,
                        summary = strings.featCenteredNotifClockDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted)
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = strings.sysUiStyleSectionAppearance,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SysUiSliderRow(
                        title = strings.notifClockScaleTitle,
                        valueText = "$scalePct%",
                        value = scalePct.toFloat(),
                        range = HookPreferences.NOTIF_CLOCK_SCALE_MIN.toFloat()..HookPreferences.NOTIF_CLOCK_SCALE_MAX.toFloat(),
                        onValueChange = { raw ->
                            val snapped = (raw / 5f).roundToInt() * 5
                            if (snapped != scalePct) {
                                scalePct = snapped
                                HookPreferences.setNotifClockScale(context, service, snapped)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.notifClockGlassTitle,
                        summary = strings.notifClockGlassDesc,
                        checked = glassEnabled,
                        onCheckedChange = { checked ->
                            glassEnabled = checked
                            HookPreferences.setNotifClockGlassEnabled(context, service, checked)
                        },
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = strings.notifClockLunarSection,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.notifClockLunarTitle,
                        summary = strings.notifClockLunarDesc,
                        checked = lunarEnabled,
                        onCheckedChange = { checked ->
                            lunarEnabled = checked
                            HookPreferences.setNotifClockLunarEnabled(context, service, checked)
                        },
                    )
                    if (lunarEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    text = strings.notifClockLunarPreview,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                val dateLine = when (lunarPos) {
                                    HookPreferences.NOTIF_CLOCK_LUNAR_POS_SAME_LINE ->
                                        "$previewWeekday\n${VietnameseLunarCalendar.joinSolarAndLunar(previewSolar, previewLunar, lunarSep)}"
                                    HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_DATE ->
                                        "$previewWeekday\n$previewSolar\n$previewLunar"
                                    else -> "$previewWeekday\n$previewSolar"
                                }
                                Text(
                                    text = dateLine,
                                    style = MiuixTheme.textStyles.body2,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = previewTime,
                                    fontSize = (28f * (scalePct / 140f).coerceIn(0.7f, 1.35f)).sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                )
                                if (lunarPos == HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK) {
                                    Text(
                                        text = previewLunar,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        NotifLunarOptionGroup(
                            title = strings.notifClockLunarPosTitle,
                            options = listOf(
                                HookPreferences.NOTIF_CLOCK_LUNAR_POS_SAME_LINE to strings.notifClockLunarPosSameLine,
                                HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_DATE to strings.notifClockLunarPosBelowDate,
                                HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK to strings.notifClockLunarPosBelowClock,
                            ),
                            selected = lunarPos,
                            onSelect = { pos ->
                                lunarPos = pos
                                HookPreferences.setNotifClockLunarPosition(context, service, pos)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        NotifLunarOptionGroup(
                            title = strings.notifClockLunarFormatTitle,
                            options = listOf(
                                HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_SHORT to strings.notifClockLunarFormatShort,
                                HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_FULL to strings.notifClockLunarFormatFull,
                                HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_FULL_CANCHI to strings.notifClockLunarFormatFullCanChi,
                                HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_SHORT_CANCHI to strings.notifClockLunarFormatShortCanChi,
                                HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_DETAIL_CANCHI to strings.notifClockLunarFormatDetailCanChi,
                            ),
                            selected = lunarFormat,
                            onSelect = { fmt ->
                                lunarFormat = fmt
                                HookPreferences.setNotifClockLunarFormat(context, service, fmt)
                            },
                        )
                        if (lunarPos == HookPreferences.NOTIF_CLOCK_LUNAR_POS_SAME_LINE) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            NotifLunarOptionGroup(
                                title = strings.notifClockLunarSepTitle,
                                options = listOf(
                                    HookPreferences.NOTIF_CLOCK_LUNAR_SEP_DOT to strings.notifClockLunarSepDot,
                                    HookPreferences.NOTIF_CLOCK_LUNAR_SEP_PIPE to strings.notifClockLunarSepPipe,
                                    HookPreferences.NOTIF_CLOCK_LUNAR_SEP_DASH to strings.notifClockLunarSepDash,
                                    HookPreferences.NOTIF_CLOCK_LUNAR_SEP_PAREN to strings.notifClockLunarSepParen,
                                ),
                                selected = lunarSep,
                                onSelect = { sep ->
                                    lunarSep = sep
                                    HookPreferences.setNotifClockLunarSep(context, service, sep)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotifLunarOptionGroup(
    title: String,
    options: List<Pair<Int, String>>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        for ((value, label) in options) {
            val isSelected = value == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(value) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = if (isSelected) "✓" else "",
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Bold,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
    }
}

@Composable
fun MaterialNotificationsSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var cornerDp by remember { mutableIntStateOf(HookPreferences.getMatNotifCornerDp(context, service)) }
    var paddingDp by remember { mutableIntStateOf(HookPreferences.getMatNotifPaddingDp(context, service)) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featMaterialNotifTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featMaterialNotifTitle,
                        summary = strings.featMaterialNotifDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted)
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = strings.sysUiStyleSectionAppearance,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SysUiSliderRow(
                        title = strings.matNotifCornerTitle,
                        valueText = "${cornerDp} dp",
                        value = cornerDp.toFloat(),
                        range = HookPreferences.MAT_NOTIF_CORNER_MIN.toFloat()..HookPreferences.MAT_NOTIF_CORNER_MAX.toFloat(),
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != cornerDp) {
                                cornerDp = v
                                HookPreferences.setMatNotifCornerDp(context, service, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysUiSliderRow(
                        title = strings.matNotifPaddingTitle,
                        valueText = "${paddingDp} dp",
                        value = paddingDp.toFloat(),
                        range = HookPreferences.MAT_NOTIF_PADDING_MIN.toFloat()..HookPreferences.MAT_NOTIF_PADDING_MAX.toFloat(),
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != paddingDp) {
                                paddingDp = v
                                HookPreferences.setMatNotifPaddingDp(context, service, v)
                            }
                        },
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(16.dp))
                TextButton(
                    text = strings.sysUiForceStopBtn,
                    onClick = { onForceStop(listOf(FeatureRegistry.PKG_SYSTEMUI)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
fun VolumeDialogStyleSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var selectedStyle by remember {
        mutableStateOf(HookPreferences.getVolumeDialogStyle(context, service))
    }
    var perAppMode by remember {
        mutableStateOf(HookPreferences.getVolumePerAppMode(context, service))
    }
    var systemPerAppEnabled by remember {
        mutableStateOf(
            runCatching {
                Settings.System.getInt(context.contentResolver, "app_volume_adjust_individual", 0) == 1
            }.getOrDefault(true),
        )
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                systemPerAppEnabled = runCatching {
                    Settings.System.getInt(context.contentResolver, "app_volume_adjust_individual", 0) == 1
                }.getOrDefault(true)
            }
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featAospVolumeBarTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featAospVolumeBarTitle,
                        summary = strings.featAospVolumeBarDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted)
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = strings.volumeStyleSectionTitle,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    val isMat = selectedStyle == HookPreferences.VOLUME_STYLE_MATERIAL
                    val isAosp = selectedStyle == HookPreferences.VOLUME_STYLE_AOSP
                    BasicComponent(
                        title = strings.volumeStyleMaterialTitle,
                        summary = strings.volumeStyleMaterialDesc,
                        enabled = isFeatureEnabled,
                        onClick = {
                            selectedStyle = HookPreferences.VOLUME_STYLE_MATERIAL
                            HookPreferences.setVolumeDialogStyle(context, service, HookPreferences.VOLUME_STYLE_MATERIAL)
                        },
                        endActions = {
                            if (isMat) {
                                Text(
                                    text = "✓",
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = strings.volumeStyleAospTitle,
                        summary = strings.volumeStyleAospDesc,
                        enabled = isFeatureEnabled,
                        onClick = {
                            selectedStyle = HookPreferences.VOLUME_STYLE_AOSP
                            HookPreferences.setVolumeDialogStyle(context, service, HookPreferences.VOLUME_STYLE_AOSP)
                        },
                        endActions = {
                            if (isAosp) {
                                Text(
                                    text = "✓",
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                        },
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = strings.volumePerAppSectionTitle,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    val modes = listOf(
                        Triple(
                            HookPreferences.VOLUME_PER_APP_EXPAND,
                            strings.volumePerAppExpandTitle,
                            strings.volumePerAppExpandDesc,
                        ),
                        Triple(
                            HookPreferences.VOLUME_PER_APP_AUTO,
                            strings.volumePerAppAutoTitle,
                            strings.volumePerAppAutoDesc,
                        ),
                        Triple(
                            HookPreferences.VOLUME_PER_APP_OFF,
                            strings.volumePerAppOffTitle,
                            strings.volumePerAppOffDesc,
                        ),
                    )
                    modes.forEachIndexed { idx, (modeKey, title, desc) ->
                        if (idx > 0) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                        BasicComponent(
                            title = title,
                            summary = desc,
                            enabled = isFeatureEnabled,
                            onClick = {
                                perAppMode = modeKey
                                HookPreferences.setVolumePerAppMode(context, service, modeKey)
                            },
                            endActions = {
                                if (perAppMode == modeKey) {
                                    Text(
                                        text = "✓",
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Bold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                            },
                        )
                    }
                    if (perAppMode != HookPreferences.VOLUME_PER_APP_OFF && !systemPerAppEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent(
                            title = strings.volumePerAppOpenSoundSettings,
                            summary = strings.volumePerAppSystemOffHint,
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_SOUND_SETTINGS)
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                }
                            },
                            endActions = {
                                Text(
                                    text = "›",
                                    style = MiuixTheme.textStyles.title3,
                                    color = SYSUI_WARN,
                                )
                            },
                        )
                    }
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    BasicComponent(
                        title = strings.sysUiStyleRestartNoteTitle,
                        summary = strings.aospVolumeBarNote,
                    )
                }
            }
        }
    }
}

@Composable
fun PopOutButtonsSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var depthDp by remember { mutableIntStateOf(HookPreferences.getPopOutDepth(context, service)) }
    var volUpY by remember { mutableIntStateOf(HookPreferences.getPopOutVolUpY(context, service)) }
    var volDownY by remember { mutableIntStateOf(HookPreferences.getPopOutVolDownY(context, service)) }
    var powerY by remember { mutableIntStateOf(HookPreferences.getPopOutPowerY(context, service)) }
    var leftSide by remember { mutableStateOf(HookPreferences.isPopOutLeftSide(context, service)) }
    var editPreview by remember { mutableStateOf(HookPreferences.isPopOutEditPreview(context, service)) }

    // Ensure calibration guide overlay is automatically turned off when exiting settings
    DisposableEffect(Unit) {
        onDispose {
            if (editPreview) {
                HookPreferences.setPopOutEditPreview(context, service, false)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featPopOutButtonsTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featPopOutButtonsTitle,
                        summary = strings.featPopOutButtonsDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow("System Framework (android)", isSystemScopeGranted)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted)
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(
                    text = strings.popOutCalibrationSection,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.popOutPreviewTitle,
                        summary = strings.popOutPreviewDesc,
                        checked = editPreview,
                        onCheckedChange = { checked ->
                            editPreview = checked
                            HookPreferences.setPopOutEditPreview(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.popOutLeftSideTitle,
                        summary = strings.popOutLeftSideDesc,
                        checked = leftSide,
                        onCheckedChange = { checked ->
                            leftSide = checked
                            HookPreferences.setPopOutLeftSide(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysUiSliderRow(
                        title = strings.popOutDepthTitle,
                        valueText = "${depthDp} dp",
                        value = depthDp.toFloat(),
                        range = HookPreferences.POP_OUT_DEPTH_MIN.toFloat()..HookPreferences.POP_OUT_DEPTH_MAX.toFloat(),
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != depthDp) {
                                depthDp = v
                                HookPreferences.setPopOutDepth(context, service, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysUiSliderRow(
                        title = strings.popOutVolUpYTitle,
                        valueText = "$volUpY%",
                        value = volUpY.toFloat(),
                        range = 5f..95f,
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != volUpY) {
                                volUpY = v
                                HookPreferences.setPopOutVolUpY(context, service, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysUiSliderRow(
                        title = strings.popOutVolDownYTitle,
                        valueText = "$volDownY%",
                        value = volDownY.toFloat(),
                        range = 5f..95f,
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != volDownY) {
                                volDownY = v
                                HookPreferences.setPopOutVolDownY(context, service, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysUiSliderRow(
                        title = strings.popOutPowerYTitle,
                        valueText = "$powerY%",
                        value = powerY.toFloat(),
                        range = 5f..95f,
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != powerY) {
                                powerY = v
                                HookPreferences.setPopOutPowerY(context, service, v)
                            }
                        },
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(14.dp))
                TextButton(
                    text = strings.popOutResetDefaults,
                    onClick = {
                        depthDp = HookPreferences.POP_OUT_DEPTH_DEFAULT
                        volUpY = HookPreferences.POP_OUT_VOL_UP_DEFAULT
                        volDownY = HookPreferences.POP_OUT_VOL_DOWN_DEFAULT
                        powerY = HookPreferences.POP_OUT_POWER_DEFAULT
                        leftSide = false
                        HookPreferences.setPopOutDepth(context, service, depthDp)
                        HookPreferences.setPopOutVolUpY(context, service, volUpY)
                        HookPreferences.setPopOutVolDownY(context, service, volDownY)
                        HookPreferences.setPopOutPowerY(context, service, powerY)
                        HookPreferences.setPopOutLeftSide(context, service, false)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
fun FreestyleControlCenterSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    var tapLaunchApp by remember {
        mutableStateOf(HookPreferences.isMusicIslandVisualizerTapLaunchApp(context, service))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featFreestyleCcTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featFreestyleCcTitle,
                        summary = strings.featFreestyleCcDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.musicWaveTapLaunchAppTitle,
                        summary = strings.musicWaveTapLaunchAppDesc,
                        checked = tapLaunchApp,
                        onCheckedChange = { checked ->
                            tapLaunchApp = checked
                            HookPreferences.setMusicIslandVisualizerTapLaunchApp(
                                context,
                                service,
                                checked,
                            )
                        },
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    BasicComponent(
                        title = strings.freestyleCcUsageTitle,
                        summary = strings.freestyleCcUsageDesc,
                    )
                }
            }
            item {
                Spacer(modifier = Modifier.height(14.dp))
                TextButton(
                    text = strings.freestyleCcResetLayout,
                    onClick = { HookPreferences.triggerFreestyleReset(context, service) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                )
            }
        }
    }
}

@Composable
fun Ios26ControlCenterSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featIos26CcTitle,
                color = originTopBarColor(),
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp)) {
                        Icon(AppIcons.Back, contentDescription = strings.back)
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    SwitchPreference(
                        title = strings.featIos26CcTitle,
                        summary = strings.featIos26CcDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    ScopeStatusRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted)
                }
            }
            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.padding(horizontal = 12.dp)) {
                    BasicComponent(
                        title = strings.ios26CcNoteTitle,
                        summary = strings.ios26CcNoteDesc,
                    )
                }
            }
        }
    }
}
