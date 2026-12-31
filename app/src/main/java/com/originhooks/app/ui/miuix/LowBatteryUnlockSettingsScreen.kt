package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val LB_SCOPE_GREEN = Color(0xFF2E9E5B)
private val LB_SCOPE_WARN = Color(0xFFD97706)

@Composable
fun LowBatteryUnlockSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val xposedService = OriginHooksApplication.currentService
    val topBarState = rememberTopAppBarState()
    val scrollBehavior = MiuixScrollBehavior(topBarState)

    val grantedScopes = remember(xposedService) {
        HookPreferences.getGrantedScopes(xposedService)
    }
    val hasCameraScope = grantedScopes.contains(FeatureRegistry.PKG_VIVO_CAMERA)
    val hasSystemUiScope = grantedScopes.contains(FeatureRegistry.PKG_SYSTEMUI)
    val hasDaemonScope = grantedScopes.contains(FeatureRegistry.PKG_VIVO_DAEMON)

    var cameraEnabled by remember {
        mutableStateOf(HookPreferences.isLowBattCameraEnabled(context, xposedService))
    }
    var flashlightEnabled by remember {
        mutableStateOf(HookPreferences.isLowBattFlashlightEnabled(context, xposedService))
    }
    var workbenchEnabled by remember {
        mutableStateOf(HookPreferences.isLowBattWorkbenchEnabled(context, xposedService))
    }
    var aodEnabled by remember {
        mutableStateOf(HookPreferences.isLowBattAodEnabled(context, xposedService))
    }
    var sysUiDialogEnabled by remember {
        mutableStateOf(HookPreferences.isLowBattSysUiDialogEnabled(context, xposedService))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featLowBattUnlockTitle,
                color = originTopBarColor(),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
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
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLowBattUnlockTitle,
                        summary = strings.featLowBattUnlockDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LowBattScopeRow(
                            granted = hasCameraScope,
                            text = if (hasCameraScope) {
                                "${strings.gcUnlockScopeReady} • ${FeatureRegistry.PKG_VIVO_CAMERA}"
                            } else {
                                "${strings.gcUnlockScopeMissing} • ${FeatureRegistry.PKG_VIVO_CAMERA}"
                            },
                        )
                        LowBattScopeRow(
                            granted = hasSystemUiScope,
                            text = if (hasSystemUiScope) {
                                "${strings.gcUnlockScopeReady} • ${FeatureRegistry.PKG_SYSTEMUI}"
                            } else {
                                "${strings.gcUnlockScopeMissing} • ${FeatureRegistry.PKG_SYSTEMUI}"
                            },
                        )
                        LowBattScopeRow(
                            granted = hasDaemonScope,
                            text = if (hasDaemonScope) {
                                "${strings.gcUnlockScopeReady} • ${FeatureRegistry.PKG_VIVO_DAEMON}"
                            } else {
                                "${strings.gcUnlockScopeOptionalMissing} • ${FeatureRegistry.PKG_VIVO_DAEMON}"
                            },
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = strings.lowBattAppsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.lowBattCameraTitle,
                        summary = strings.lowBattCameraDesc,
                        checked = cameraEnabled,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            cameraEnabled = checked
                            HookPreferences.setLowBattCameraEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.lowBattFlashlightTitle,
                        summary = strings.lowBattFlashlightDesc,
                        checked = flashlightEnabled,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            flashlightEnabled = checked
                            HookPreferences.setLowBattFlashlightEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.lowBattWorkbenchTitle,
                        summary = strings.lowBattWorkbenchDesc,
                        checked = workbenchEnabled,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            workbenchEnabled = checked
                            HookPreferences.setLowBattWorkbenchEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.lowBattAodTitle,
                        summary = strings.lowBattAodDesc,
                        checked = aodEnabled,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            aodEnabled = checked
                            HookPreferences.setLowBattAodEnabled(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.lowBattSysUiDialogTitle,
                        summary = strings.lowBattSysUiDialogDesc,
                        checked = sysUiDialogEnabled,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            sysUiDialogEnabled = checked
                            HookPreferences.setLowBattSysUiDialogEnabled(context, xposedService, checked)
                        },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = strings.lowBattSafetyNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        TextButton(
                            text = strings.lowBattRestartCameraBtn,
                            onClick = { onForceStop(listOf(FeatureRegistry.PKG_VIVO_CAMERA)) },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColors(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LowBattScopeRow(granted: Boolean, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) LB_SCOPE_GREEN else LB_SCOPE_WARN),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = if (granted) LB_SCOPE_GREEN else LB_SCOPE_WARN,
        )
    }
}
