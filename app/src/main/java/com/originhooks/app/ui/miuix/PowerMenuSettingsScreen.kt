package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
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

@Composable
fun PowerMenuSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    isSystemUiScopeGranted: Boolean,
    isSystemUiPluginScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var aospMenuEnabled by remember {
        mutableStateOf(HookPreferences.isPowerAospMenuEnabled(context, service))
    }
    var sliderEnabled by remember {
        mutableStateOf(HookPreferences.isPowerSliderEnabled(context, service))
    }
    var sliderText by remember {
        mutableStateOf(HookPreferences.getPowerSliderText(context, service))
    }
    var belowReboot by remember {
        mutableStateOf(HookPreferences.isPowerSliderBelowReboot(context, service))
    }
    var spacingEnabled by remember {
        mutableStateOf(HookPreferences.isPowerSpacingEnabled(context, service))
    }
    var longPressEnabled by remember {
        mutableStateOf(HookPreferences.isPowerLongPressEnabled(context, service))
    }
    var hideSos by remember {
        mutableStateOf(HookPreferences.isPowerHideSos(context, service))
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featPowerMenuTitle,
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
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featPowerMenuTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "System Framework (system)",
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) activeGreen else warnAmber,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    val uiReady = if (aospMenuEnabled) {
                        isSystemUiScopeGranted
                    } else {
                        isSystemUiScopeGranted || isSystemUiPluginScopeGranted
                    }
                    SimpleStatusRow(
                        label = if (aospMenuEnabled) "SystemUI (com.android.systemui)" else "SystemUI / SystemUIPlugin",
                        value = if (uiReady) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (uiReady) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.powerMenuOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featAospPowerMenuTitle,
                        summary = strings.featAospPowerMenuDesc,
                        checked = aospMenuEnabled,
                        onCheckedChange = { checked ->
                            aospMenuEnabled = checked
                            HookPreferences.setPowerAospMenuEnabled(context, service, checked)
                        },
                    )
                    if (aospMenuEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        PowerSoftRebootLabelField(
                            title = strings.powerMenuSliderTextTitle,
                            value = sliderText,
                            onValueChange = { next ->
                                sliderText = next
                                HookPreferences.setPowerSliderText(context, service, next)
                            },
                        )
                    } else {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.powerMenuSliderTitle,
                            summary = strings.powerMenuSliderDesc,
                            checked = sliderEnabled,
                            onCheckedChange = { checked ->
                                sliderEnabled = checked
                                HookPreferences.setPowerSliderEnabled(context, service, checked)
                            },
                        )
                        if (sliderEnabled) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            PowerSoftRebootLabelField(
                                title = strings.powerMenuSliderTextTitle,
                                value = sliderText,
                                onValueChange = { next ->
                                    sliderText = next
                                    HookPreferences.setPowerSliderText(context, service, next)
                                },
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SwitchPreference(
                                title = strings.powerMenuBelowRebootTitle,
                                summary = strings.powerMenuBelowRebootDesc,
                                checked = belowReboot,
                                onCheckedChange = { checked ->
                                    belowReboot = checked
                                    HookPreferences.setPowerSliderBelowReboot(context, service, checked)
                                },
                            )
                            if (!belowReboot) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                SwitchPreference(
                                    title = strings.powerMenuSpacingTitle,
                                    summary = strings.powerMenuSpacingDesc,
                                    checked = spacingEnabled,
                                    onCheckedChange = { checked ->
                                        spacingEnabled = checked
                                        HookPreferences.setPowerSpacingEnabled(context, service, checked)
                                    },
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.powerMenuLongPressTitle,
                            summary = strings.powerMenuLongPressDesc,
                            checked = longPressEnabled,
                            onCheckedChange = { checked ->
                                longPressEnabled = checked
                                HookPreferences.setPowerLongPressEnabled(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.powerMenuHideSosTitle,
                            summary = strings.powerMenuHideSosDesc,
                            checked = hideSos,
                            onCheckedChange = { checked ->
                                hideSos = checked
                                HookPreferences.setPowerHideSos(context, service, checked)
                            },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.powerMenuNote,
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
private fun PowerSoftRebootLabelField(
    title: String,
    value: String,
    onValueChange: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(MiuixTheme.colorScheme.background)
                .border(
                    1.dp,
                    MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                    RoundedCornerShape(10.dp),
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MiuixTheme.textStyles.body2.copy(
                    color = MiuixTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
