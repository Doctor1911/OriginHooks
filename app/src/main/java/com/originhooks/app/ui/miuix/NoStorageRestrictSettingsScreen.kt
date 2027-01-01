package com.originhooks.app.ui.miuix

import android.Manifest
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
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.LocalUiStyle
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
fun NoStorageRestrictSettingsScreen(
    isFeatureEnabled: Boolean,
    grantedScopes: Set<String>,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val service = OriginHooksApplication.currentService
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var safEnabled by remember {
        mutableStateOf(HookPreferences.isNsrSafEnabled(context, service))
    }
    var directEnabled by remember {
        mutableStateOf(HookPreferences.isNsrDirectEnabled(context, service))
    }
    var directMode by remember {
        mutableStateOf(HookPreferences.getNsrDirectMode(context, service))
    }
    var directWhitelist by remember {
        mutableStateOf(HookPreferences.getNsrDirectWhitelist(context, service))
    }
    var showAppPicker by remember { mutableStateOf(false) }

    val hasSystem = grantedScopes.contains("system") || grantedScopes.contains("android")
    val hasExtStorage = grantedScopes.contains(FeatureRegistry.PKG_EXTERNAL_STORAGE)
    val hasDocUi = grantedScopes.contains(FeatureRegistry.PKG_DOCUMENTSUI) ||
        grantedScopes.contains(FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI)

    if (showAppPicker && directMode == HookPreferences.NSR_DIRECT_MODE_WHITELIST) {
        MultiAppPickerSubScreen(
            title = strings.nsrDirectWhitelistEntryTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = directWhitelist,
            loadApps = { ctx -> scanStorageDirectApps(ctx, strings.nsrAllFilesBadge) },
            onTogglePackage = { pkg, checked ->
                val curService = OriginHooksApplication.currentService
                val next = if (checked) directWhitelist + pkg else directWhitelist - pkg
                directWhitelist = next
                HookPreferences.setNsrDirectWhitelist(context, curService, next)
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
                title = strings.nsrEditorTitle,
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
            // Master Toggle & Scopes
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featNoStorageRestrictTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    NsrScopeRow(
                        label = "${FeatureRegistry.PKG_SYSTEM} (${strings.nsrScopeDirectTag})",
                        granted = hasSystem,
                        okText = strings.ctsScopeOk,
                        missingText = strings.bgNetScopeMissing,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    NsrScopeRow(
                        label = "${FeatureRegistry.PKG_EXTERNAL_STORAGE} (SAF)",
                        granted = hasExtStorage,
                        okText = strings.ctsScopeOk,
                        missingText = strings.fcmOptionalScopeMissing,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    NsrScopeRow(
                        label = "${FeatureRegistry.PKG_DOCUMENTSUI} (SAF)",
                        granted = hasDocUi,
                        okText = strings.ctsScopeOk,
                        missingText = strings.fcmOptionalScopeMissing,
                    )
                    if (hasExtStorage || hasDocUi) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Box(modifier = Modifier.padding(14.dp)) {
                            TextButton(
                                text = strings.nsrForceStopSafBtn,
                                onClick = {
                                    onForceStop(
                                        listOf(
                                            FeatureRegistry.PKG_EXTERNAL_STORAGE,
                                            FeatureRegistry.PKG_DOCUMENTSUI,
                                            FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI,
                                        ),
                                    )
                                },
                                colors = ButtonDefaults.textButtonColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // Layer 1: Direct POSIX Access (All File Managers: X-plore, MT Manager, RAR, ZArchiver...)
            item {
                SmallTitle(text = strings.nsrDirectSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.nsrDirectToggleTitle,
                        summary = strings.nsrDirectToggleDesc,
                        checked = directEnabled,
                        onCheckedChange = { checked ->
                            directEnabled = checked
                            HookPreferences.setNsrDirectEnabled(
                                context,
                                OriginHooksApplication.currentService,
                                checked,
                            )
                        },
                    )
                    if (directEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = strings.nsrDirectModeTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            val modeDesc = if (directMode == HookPreferences.NSR_DIRECT_MODE_WHITELIST) {
                                strings.nsrDirectModeWhitelistDesc
                            } else {
                                strings.nsrDirectModeManagersDesc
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
                                NsrModeChip(
                                    label = strings.nsrDirectModeManagersLabel,
                                    selected = directMode != HookPreferences.NSR_DIRECT_MODE_WHITELIST,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (directMode != HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS) {
                                            directMode = HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS
                                            HookPreferences.setNsrDirectMode(
                                                context,
                                                OriginHooksApplication.currentService,
                                                HookPreferences.NSR_DIRECT_MODE_ALL_MANAGERS,
                                            )
                                        }
                                    },
                                )
                                NsrModeChip(
                                    label = strings.wbFilterModeWhitelist,
                                    selected = directMode == HookPreferences.NSR_DIRECT_MODE_WHITELIST,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (directMode != HookPreferences.NSR_DIRECT_MODE_WHITELIST) {
                                            directMode = HookPreferences.NSR_DIRECT_MODE_WHITELIST
                                            HookPreferences.setNsrDirectMode(
                                                context,
                                                OriginHooksApplication.currentService,
                                                HookPreferences.NSR_DIRECT_MODE_WHITELIST,
                                            )
                                        }
                                    },
                                )
                            }
                        }

                        if (directMode == HookPreferences.NSR_DIRECT_MODE_WHITELIST) {
                            val countBadge = if (directWhitelist.isEmpty()) {
                                strings.wbFilterNoneSelected
                            } else {
                                String.format(strings.wbFilterSelectedCountFmt, directWhitelist.size)
                            }
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            AppPickerEntryRow(
                                title = strings.nsrDirectWhitelistEntryTitle,
                                summary = strings.nsrDirectWhitelistEntryDesc,
                                valueText = countBadge,
                                onClick = { showAppPicker = true },
                            )
                        }
                    }
                }
            }

            // Layer 2: SAF / DocumentsUI Folder Picker Bypass
            item {
                SmallTitle(text = strings.nsrSafSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.nsrSafToggleTitle,
                        summary = strings.nsrSafToggleDesc,
                        checked = safEnabled,
                        onCheckedChange = { checked ->
                            safEnabled = checked
                            HookPreferences.setNsrSafEnabled(
                                context,
                                OriginHooksApplication.currentService,
                                checked,
                            )
                        },
                    )
                }
            }

            // Note
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.nsrDetailNote,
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
private fun NsrModeChip(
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
            .padding(horizontal = 8.dp, vertical = 10.dp),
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

@Composable
private fun NsrScopeRow(
    label: String,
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
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = if (granted) okText else missingText,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = if (granted) activeGreen else warnAmber,
        )
    }
}

private fun scanStorageDirectApps(context: Context, allFilesBadge: String): List<PickerAppItem> {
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
            val requestsManageAll = runCatching {
                val pkgInfo = pm.getPackageInfo(ai.packageName, PackageManager.GET_PERMISSIONS)
                pkgInfo.requestedPermissions?.contains(Manifest.permission.MANAGE_EXTERNAL_STORAGE) == true
            }.getOrDefault(false)
            PickerAppItem(
                packageName = ai.packageName,
                label = label.ifBlank { ai.packageName },
                isSystem = isSys,
                badgeText = if (requestsManageAll) allFilesBadge else null,
                filterFlag = requestsManageAll,
            )
        }
        .sortedWith(compareByDescending<PickerAppItem> { it.filterFlag }.thenBy { it.label.lowercase() })
        .toList()
}
