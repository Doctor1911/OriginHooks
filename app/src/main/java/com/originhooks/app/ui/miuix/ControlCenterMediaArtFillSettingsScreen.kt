package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.unit.dp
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val CC_FILL_GREEN = Color(0xFF2E9E5B)
private val CC_FILL_WARN = Color(0xFFD97706)

@Composable
fun ControlCenterMediaArtFillSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var hideThumb by remember {
        mutableStateOf(HookPreferences.isCcMediaFillHideThumbEnabled(context, service))
    }
    var dimPercent by remember {
        mutableIntStateOf(HookPreferences.getCcMediaFillDimPercent(context, service))
    }
    var blurPercent by remember {
        mutableIntStateOf(HookPreferences.getCcMediaFillBlurPercent(context, service))
    }
    var cornerDp by remember {
        mutableIntStateOf(HookPreferences.getCcMediaFillCornerDp(context, service))
    }
    var crossfade by remember {
        mutableStateOf(HookPreferences.isCcMediaFillCrossfadeEnabled(context, service))
    }
    var hiRes by remember {
        mutableStateOf(HookPreferences.isCcMediaFillHiResEnabled(context, service))
    }
    var trimBars by remember {
        mutableStateOf(HookPreferences.isCcMediaFillTrimBarsEnabled(context, service))
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featCcMediaArtFillTitle,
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featCcMediaArtFillTitle,
                        summary = strings.featCcMediaArtFillDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent(
                        title = FeatureRegistry.PKG_SYSTEMUI,
                        endActions = {
                            Text(
                                text = if (isSystemUiScopeGranted) {
                                    strings.sysUiScopeGranted
                                } else {
                                    strings.sysUiScopeMissing
                                },
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = if (isSystemUiScopeGranted) CC_FILL_GREEN else CC_FILL_WARN,
                            )
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.sysUiStyleSectionAppearance)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.ccMediaFillHideThumbTitle,
                        summary = strings.ccMediaFillHideThumbDesc,
                        checked = hideThumb,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            hideThumb = checked
                            HookPreferences.setCcMediaFillHideThumbEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CcMediaSliderRow(
                        title = strings.ccMediaFillDimTitle,
                        valueText = "$dimPercent%",
                        value = dimPercent.toFloat(),
                        range = HookPreferences.CC_MEDIA_FILL_DIM_MIN.toFloat()..
                            HookPreferences.CC_MEDIA_FILL_DIM_MAX.toFloat(),
                        enabled = isFeatureEnabled,
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != dimPercent) {
                                dimPercent = v
                                HookPreferences.setCcMediaFillDimPercent(context, service, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CcMediaSliderRow(
                        title = strings.ccMediaFillBlurTitle,
                        valueText = if (blurPercent == 0) strings.ssStateOff else "$blurPercent%",
                        value = blurPercent.toFloat(),
                        range = HookPreferences.CC_MEDIA_FILL_BLUR_MIN.toFloat()..
                            HookPreferences.CC_MEDIA_FILL_BLUR_MAX.toFloat(),
                        enabled = isFeatureEnabled,
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != blurPercent) {
                                blurPercent = v
                                HookPreferences.setCcMediaFillBlurPercent(context, service, v)
                            }
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CcMediaSliderRow(
                        title = strings.ccMediaFillCornerTitle,
                        valueText = if (cornerDp == 0) strings.ccMediaFillCornerAuto else "$cornerDp dp",
                        value = cornerDp.toFloat(),
                        range = HookPreferences.CC_MEDIA_FILL_CORNER_MIN.toFloat()..
                            HookPreferences.CC_MEDIA_FILL_CORNER_MAX.toFloat(),
                        enabled = isFeatureEnabled,
                        onValueChange = { raw ->
                            val v = raw.roundToInt()
                            if (v != cornerDp) {
                                cornerDp = v
                                HookPreferences.setCcMediaFillCornerDp(context, service, v)
                            }
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.ccMediaFillSectionQuality)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.ccMediaFillCrossfadeTitle,
                        summary = strings.ccMediaFillCrossfadeDesc,
                        checked = crossfade,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            crossfade = checked
                            HookPreferences.setCcMediaFillCrossfadeEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ccMediaFillHiResTitle,
                        summary = strings.ccMediaFillHiResDesc,
                        checked = hiRes,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            hiRes = checked
                            HookPreferences.setCcMediaFillHiResEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ccMediaFillTrimBarsTitle,
                        summary = strings.ccMediaFillTrimBarsDesc,
                        checked = trimBars,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            trimBars = checked
                            HookPreferences.setCcMediaFillTrimBarsEnabled(context, service, checked)
                        },
                    )
                }
            }

            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent(
                        title = strings.ccMediaFillNoteTitle,
                        summary = strings.ccMediaFillNoteDesc,
                    )
                }
            }
        }
    }
}

@Composable
private fun CcMediaSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
) {
    BasicComponent(enabled = enabled) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.45f),
                )
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.45f),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
