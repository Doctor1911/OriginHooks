package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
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

/**
 * Dedicated pure-Miuix settings screen for Feature #34:
 * Keep Accessibility Services Permanently Enabled (system_server — OriginOS 5 & 6).
 */
@Composable
fun KeepAccessibilitySettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showRebootDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var allApps by remember {
        mutableStateOf(HookPreferences.isKeepA11yAllApps(context, service))
    }
    var autoRebind by remember {
        mutableStateOf(HookPreferences.isKeepA11yAutoRebind(context, service))
    }
    var selectedPackages by remember {
        mutableStateOf(HookPreferences.getKeepA11yPackages(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.keepA11yAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = selectedPackages,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, selectedPackages) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) selectedPackages + pkg else selectedPackages - pkg
                selectedPackages = updated
                HookPreferences.setKeepA11yPackages(context, service, updated)
            },
            onBack = { showAppPicker = false },
        )
        return
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.keepA11yEditorTitle,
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
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SimpleStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = strings.bgNetScopeLabel,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            item {
                SmallTitle(text = strings.forceFreeformModeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.keepA11yAllTitle,
                        summary = strings.keepA11yAllDesc,
                        checked = allApps,
                        onCheckedChange = { checked ->
                            allApps = checked
                            HookPreferences.setKeepA11yAllApps(context, service, checked)
                        },
                    )
                    if (!allApps) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.keepA11yAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${selectedPackages.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.keepA11yRebindTitle,
                        summary = strings.keepA11yRebindDesc,
                        checked = autoRebind,
                        onCheckedChange = { checked ->
                            autoRebind = checked
                            HookPreferences.setKeepA11yAutoRebind(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.keepA11yDetailNote,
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
