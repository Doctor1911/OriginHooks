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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun WorkbenchSettingsScreen(
    isFeatureEnabled: Boolean,
    grantedScopes: Set<String>,
    showExitButton: Boolean,
    onToggleShowExitButton: (Boolean) -> Unit,
    onLaunchNow: () -> Unit,
    onPinShortcut: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val service = OriginHooksApplication.currentService
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    var showRebootDialog by remember { mutableStateOf(false) }
    var keepSideAppsRunning by remember {
        mutableStateOf(HookPreferences.isWbKeepSideAppsRunning(context, service))
    }

    val hasSystem = grantedScopes.contains("system") || grantedScopes.contains("android")
    val hasSystemUi = grantedScopes.contains(FeatureRegistry.PKG_SYSTEMUI)
    val hasLauncher = grantedScopes.contains(FeatureRegistry.PKG_BBK_LAUNCHER) ||
        grantedScopes.contains(FeatureRegistry.PKG_AOSP_LAUNCHER)
    val hasUpslide = grantedScopes.contains(FeatureRegistry.PKG_VIVO_UPSLIDE)
    val hasSettings = grantedScopes.contains(FeatureRegistry.PKG_SETTINGS)
    val hasPlugin = grantedScopes.contains(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.wbEditorTitle,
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
            NeedRebootBottomBar(onClick = { showRebootDialog = true })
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
                SmallTitle(text = strings.wbOptionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.wbShowExitBtnTitle,
                        summary = strings.wbShowExitBtnDesc,
                        checked = showExitButton,
                        onCheckedChange = onToggleShowExitButton,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.wbKeepSideAppsTitle,
                        summary = strings.wbKeepSideAppsDesc,
                        checked = keepSideAppsRunning,
                        onCheckedChange = { next ->
                            keepSideAppsRunning = next
                            HookPreferences.setWbKeepSideAppsRunning(context, service, next)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.wbQuickActionsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = strings.wbLaunchNowBtn,
                            onClick = onLaunchNow,
                            enabled = isFeatureEnabled && hasSystem && hasSystemUi,
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = strings.wbPinShortcutBtn,
                            onClick = onPinShortcut,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.ctsScopeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    WbScopeRow(FeatureRegistry.PKG_SYSTEM, hasSystem, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WbScopeRow(FeatureRegistry.PKG_SYSTEMUI, hasSystemUi, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WbScopeRow(FeatureRegistry.PKG_BBK_LAUNCHER, hasLauncher, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WbScopeRow(FeatureRegistry.PKG_VIVO_UPSLIDE, hasUpslide, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WbScopeRow(FeatureRegistry.PKG_SETTINGS, hasSettings, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    WbScopeRow(
                        FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                        hasPlugin,
                        strings.ctsScopeOk,
                        strings.fcmOptionalScopeMissing,
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.wbDetailNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        SoftRebootJokeDialog(
            show = showRebootDialog,
            onDismiss = { showRebootDialog = false },
        )
    }
}

@Composable
private fun WbScopeRow(
    pkg: String,
    granted: Boolean,
    okText: String,
    missingText: String,
) {
    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = pkg,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = if (granted) okText else missingText,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = if (granted) activeGreen else warnAmber,
        )
    }
}
