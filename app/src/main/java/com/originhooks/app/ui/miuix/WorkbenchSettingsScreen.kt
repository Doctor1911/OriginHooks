package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.theme.LocalUiStyle
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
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
    var filterMode by remember {
        mutableStateOf(HookPreferences.getWbAppFilterMode(context, service))
    }
    var blacklistPackages by remember {
        mutableStateOf(HookPreferences.getWbBlacklistPackages(context, service))
    }
    var whitelistPackages by remember {
        mutableStateOf(HookPreferences.getWbWhitelistPackages(context, service))
    }
    var showAppPicker by remember { mutableStateOf(false) }

    val hasSystem = grantedScopes.contains("system") || grantedScopes.contains("android")
    val hasSystemUi = grantedScopes.contains(FeatureRegistry.PKG_SYSTEMUI)
    val hasLauncher = grantedScopes.contains(FeatureRegistry.PKG_BBK_LAUNCHER) ||
        grantedScopes.contains(FeatureRegistry.PKG_AOSP_LAUNCHER)
    val hasUpslide = grantedScopes.contains(FeatureRegistry.PKG_VIVO_UPSLIDE)
    val hasSettings = grantedScopes.contains(FeatureRegistry.PKG_SETTINGS)
    val hasPlugin = grantedScopes.contains(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)

    if (showAppPicker && filterMode != HookPreferences.WB_FILTER_ALL) {
        val isWhitelist = filterMode == HookPreferences.WB_FILTER_WHITELIST
        val selectedPackages = if (isWhitelist) whitelistPackages else blacklistPackages
        MultiAppPickerSubScreen(
            title = if (isWhitelist) strings.wbFilterWhitelistEntryTitle else strings.wbFilterBlacklistEntryTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = selectedPackages,
            loadApps = { ctx -> scanWorkbenchFilterApps(ctx) },
            onTogglePackage = { pkg, checked ->
                val curService = OriginHooksApplication.currentService
                if (isWhitelist) {
                    val next = if (checked) whitelistPackages + pkg else whitelistPackages - pkg
                    whitelistPackages = next
                    HookPreferences.setWbWhitelistPackages(context, curService, next)
                } else {
                    val next = if (checked) blacklistPackages + pkg else blacklistPackages - pkg
                    blacklistPackages = next
                    HookPreferences.setWbBlacklistPackages(context, curService, next)
                }
            },
            onBack = { showAppPicker = false },
            filterToggleTitle = strings.headsUpShowSystemTitle,
            filterToggleSummary = strings.headsUpShowSystemDesc,
            filterToggleDefault = false,
            filterPredicate = { item, showSys, isSelected -> showSys || !item.isSystem || isSelected },
        )
        return
    }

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
                SmallTitle(text = strings.wbFilterSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.wbFilterModeTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        val modeDesc = when (filterMode) {
                            HookPreferences.WB_FILTER_BLACKLIST -> strings.wbFilterBlacklistDesc
                            HookPreferences.WB_FILTER_WHITELIST -> strings.wbFilterWhitelistDesc
                            else -> strings.wbFilterAllDesc
                        }
                        Text(
                            text = modeDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val modes = listOf(
                                HookPreferences.WB_FILTER_ALL to strings.wbFilterModeAll,
                                HookPreferences.WB_FILTER_BLACKLIST to strings.wbFilterModeBlacklist,
                                HookPreferences.WB_FILTER_WHITELIST to strings.wbFilterModeWhitelist,
                            )
                            for ((mode, label) in modes) {
                                WbFilterModeChip(
                                    label = label,
                                    selected = filterMode == mode,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (filterMode != mode) {
                                            filterMode = mode
                                            HookPreferences.setWbAppFilterMode(
                                                context,
                                                OriginHooksApplication.currentService,
                                                mode,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }

                    if (filterMode != HookPreferences.WB_FILTER_ALL) {
                        val isWhitelist = filterMode == HookPreferences.WB_FILTER_WHITELIST
                        val count = if (isWhitelist) whitelistPackages.size else blacklistPackages.size
                        val countBadge = if (count == 0) {
                            strings.wbFilterNoneSelected
                        } else {
                            String.format(strings.wbFilterSelectedCountFmt, count)
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = if (isWhitelist) {
                                strings.wbFilterWhitelistEntryTitle
                            } else {
                                strings.wbFilterBlacklistEntryTitle
                            },
                            summary = if (isWhitelist) {
                                strings.wbFilterWhitelistEntryDesc
                            } else {
                                strings.wbFilterBlacklistEntryDesc
                            },
                            valueText = countBadge,
                            onClick = { showAppPicker = true },
                        )
                    }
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
private fun WbFilterModeChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val isMaterial = LocalUiStyle.current == AppUiStyle.MATERIAL
    val bgColor = when {
        selected && isMaterial -> MaterialTheme.colorScheme.primary
        selected -> MiuixTheme.colorScheme.primary
        isMaterial -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MiuixTheme.colorScheme.surfaceVariant
    }
    val fgColor = when {
        selected && isMaterial -> MaterialTheme.colorScheme.onPrimary
        selected -> MiuixTheme.colorScheme.onPrimary
        isMaterial -> MaterialTheme.colorScheme.onSurface
        else -> MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun scanWorkbenchFilterApps(context: Context): List<PickerAppItem> {
    val pm = context.packageManager
    val installed = runCatching {
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
    }.getOrDefault(emptyList())
    return installed
        .asSequence()
        .filter { it.packageName != context.packageName }
        .map { ai ->
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName)
            PickerAppItem(
                packageName = ai.packageName,
                label = label.ifBlank { ai.packageName },
                isSystem = isSys,
            )
        }
        .sortedBy { it.label.lowercase() }
        .toList()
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
