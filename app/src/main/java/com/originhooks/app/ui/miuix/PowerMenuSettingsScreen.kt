package com.originhooks.app.ui.miuix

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun PowerMenuSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    isSystemUiScopeGranted: Boolean,
    isSystemUiPluginScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var menuStyle by remember {
        mutableStateOf(HookPreferences.getPowerMenuStyle(context, service))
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
                    SimpleStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = "System Framework (system)",
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) activeGreen else warnAmber,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    val uiReady = isSystemUiScopeGranted || isSystemUiPluginScopeGranted
                    SimpleStatusRow(
                        label = "SystemUI / SystemUIPlugin",
                        value = if (uiReady) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (uiReady) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.powerMenuStyleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    PowerMenuStyleOptionRow(
                        title = strings.powerMenuStylePlusTitle,
                        summary = strings.powerMenuStylePlusDesc,
                        selected = menuStyle == HookPreferences.POWER_MENU_STYLE_PLUS,
                        onClick = {
                            menuStyle = HookPreferences.POWER_MENU_STYLE_PLUS
                            HookPreferences.setPowerMenuStyle(
                                context,
                                service,
                                HookPreferences.POWER_MENU_STYLE_PLUS,
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    PowerMenuStyleOptionRow(
                        title = strings.powerMenuStyleAospTitle,
                        summary = strings.powerMenuStyleAospDesc,
                        selected = menuStyle == HookPreferences.POWER_MENU_STYLE_AOSP,
                        onClick = {
                            menuStyle = HookPreferences.POWER_MENU_STYLE_AOSP
                            HookPreferences.setPowerMenuStyle(
                                context,
                                service,
                                HookPreferences.POWER_MENU_STYLE_AOSP,
                            )
                        },
                    )
                }
            }

            if (menuStyle == HookPreferences.POWER_MENU_STYLE_PLUS) {
            item {
                SmallTitle(text = strings.powerMenuOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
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
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = strings.powerMenuSliderTextTitle,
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
                                    value = sliderText,
                                    onValueChange = { next ->
                                        sliderText = next
                                        HookPreferences.setPowerSliderText(context, service, next)
                                    },
                                    singleLine = true,
                                    textStyle = MiuixTheme.textStyles.body2.copy(
                                        color = MiuixTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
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
private fun PowerMenuStyleOptionRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
            )
        }
    }
}
