package com.originhooks.app.ui.miuix

import android.app.NotificationManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.HideDevModeNotifSystemHook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

private data class RecentSysNotifUi(
    val pkg: String,
    val channelId: String,
    val title: String,
    val text: String,
    val blocked: Boolean,
    val timestampMs: Long,
)

@Composable
fun HideDevNotifSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showGuideDialog by remember { mutableStateOf(false) }

    var unlockSettings by remember { mutableStateOf(HookPreferences.isSysNotifUnlockSettings(context, service)) }
    var protectCritical by remember { mutableStateOf(HookPreferences.isSysNotifProtectCritical(context, service)) }
    var blockDevMode by remember { mutableStateOf(HookPreferences.isSysNotifBlockDevMode(context, service)) }
    var blockUsb by remember { mutableStateOf(HookPreferences.isSysNotifBlockUsb(context, service)) }
    var blockBgOverlay by remember { mutableStateOf(HookPreferences.isSysNotifBlockBgOverlay(context, service)) }
    var blockVpnNetwork by remember { mutableStateOf(HookPreferences.isSysNotifBlockVpnNetwork(context, service)) }
    var blockVivoAlerts by remember { mutableStateOf(HookPreferences.isSysNotifBlockVivoAlerts(context, service)) }

    var blockedPackages by remember { mutableStateOf(HookPreferences.getSysNotifBlockedPackages(context, service)) }
    var blockedChannels by remember { mutableStateOf(HookPreferences.getSysNotifBlockedChannels(context, service)) }
    var blockedKeywords by remember { mutableStateOf(HookPreferences.getSysNotifBlockedKeywords(context, service)) }

    var keywordInput by remember { mutableStateOf("") }
    var showSystemAppPicker by remember { mutableStateOf(false) }

    var recentRefreshTick by remember { mutableIntStateOf(0) }
    var recentNotifs by remember { mutableStateOf<List<RecentSysNotifUi>>(emptyList()) }

    if (showSystemAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.sysNotifSystemAppsSection,
            searchHint = strings.sysNotifSystemAppsSearchHint,
            selectedPackages = blockedPackages,
            loadApps = { ctx -> scanSystemApps(ctx, blockedPackages) },
            onTogglePackage = { pkg, block ->
                val updated = if (block) blockedPackages + pkg else blockedPackages - pkg
                blockedPackages = updated
                HookPreferences.setSysNotifBlockedPackages(
                    context,
                    OriginHooksApplication.currentService,
                    updated,
                )
            },
            onBack = { showSystemAppPicker = false },
        )
        return
    }

    BackHandler(onBack = onBack)

    LaunchedEffect(recentRefreshTick) {
        recentNotifs = withContext(Dispatchers.IO) {
            fetchRecentSystemNotifications(context)
        }
    }

    val activePresetsCount = listOf(blockDevMode, blockUsb, blockBgOverlay, blockVpnNetwork, blockVivoAlerts).count { it }
    val totalRulesCount = activePresetsCount + blockedPackages.size + blockedChannels.size + blockedKeywords.size

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)
    val blockedRed = Color(0xFFD93838)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.devNotifEditorTitle,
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
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.actionLiveEffectBtn,
                    onClick = { showGuideDialog = true },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. Status Card
            item(key = "status") {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SysNotifStatusRow(
                        label = strings.devNotifStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        valueColor = if (isFeatureEnabled) activeGreen else warnAmber,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysNotifStatusRow(
                        label = strings.bgNetScopeLabel,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        valueColor = if (isSystemScopeGranted) activeGreen else warnAmber,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SysNotifStatusRow(
                        label = strings.devNotifTargetLabel,
                        value = "$totalRulesCount ${strings.sysNotifRuleCountLabel}",
                        valueColor = MiuixTheme.colorScheme.primary,
                    )
                }
            }

            // 2. Settings Unlock & Critical Guard
            item(key = "unlock_safety") {
                SmallTitle(text = strings.sysNotifUnlockSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.sysNotifUnlockTitle,
                        summary = strings.sysNotifUnlockDesc,
                        checked = unlockSettings,
                        onCheckedChange = { checked ->
                            unlockSettings = checked
                            HookPreferences.setSysNotifUnlockSettings(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sysNotifProtectCriticalTitle,
                        summary = strings.sysNotifProtectCriticalDesc,
                        checked = protectCritical,
                        onCheckedChange = { checked ->
                            protectCritical = checked
                            HookPreferences.setSysNotifProtectCritical(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                }
            }

            // 3. Quick Mute Presets
            item(key = "presets") {
                SmallTitle(text = strings.sysNotifPresetsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.sysNotifDevModeTitle,
                        summary = strings.sysNotifDevModeDesc,
                        checked = blockDevMode,
                        onCheckedChange = { checked ->
                            blockDevMode = checked
                            HookPreferences.setSysNotifBlockDevMode(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sysNotifUsbTitle,
                        summary = strings.sysNotifUsbDesc,
                        checked = blockUsb,
                        onCheckedChange = { checked ->
                            blockUsb = checked
                            HookPreferences.setSysNotifBlockUsb(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sysNotifBgOverlayTitle,
                        summary = strings.sysNotifBgOverlayDesc,
                        checked = blockBgOverlay,
                        onCheckedChange = { checked ->
                            blockBgOverlay = checked
                            HookPreferences.setSysNotifBlockBgOverlay(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sysNotifVpnTitle,
                        summary = strings.sysNotifVpnDesc,
                        checked = blockVpnNetwork,
                        onCheckedChange = { checked ->
                            blockVpnNetwork = checked
                            HookPreferences.setSysNotifBlockVpnNetwork(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.sysNotifVivoAlertsTitle,
                        summary = strings.sysNotifVivoAlertsDesc,
                        checked = blockVivoAlerts,
                        onCheckedChange = { checked ->
                            blockVivoAlerts = checked
                            HookPreferences.setSysNotifBlockVivoAlerts(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                }
            }

            // 4. Recent System Notifications (1-Tap Block)
            item(key = "recent_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SmallTitle(text = strings.sysNotifRecentSection)
                    Text(
                        text = strings.sysNotifRecentRefresh,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { recentRefreshTick++ }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    )
                }
            }

            if (recentNotifs.isEmpty()) {
                item(key = "recent_empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.sysNotifRecentEmpty,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = recentNotifs.take(15),
                    key = { "rec_${it.pkg}_${it.channelId}_${it.title}_${it.timestampMs}" },
                ) { item ->
                    val channelRule = if (item.channelId.isNotEmpty()) "${item.pkg}::${item.channelId}" else ""
                    val isChannelBlocked = channelRule.isNotEmpty() && channelRule in blockedChannels
                    val titleKw = item.title.trim()
                    val isTitleBlocked = titleKw.isNotEmpty() && blockedKeywords.any { it.equals(titleKw, ignoreCase = true) }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = item.title.ifEmpty { item.pkg },
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background((if (item.blocked) blockedRed else activeGreen).copy(alpha = 0.14f))
                                        .padding(horizontal = 7.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = if (item.blocked) strings.sysNotifBadgeBlocked else strings.sysNotifBadgeShown,
                                        style = MiuixTheme.textStyles.footnote2,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (item.blocked) blockedRed else activeGreen,
                                    )
                                }
                            }
                            if (item.text.isNotEmpty()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = item.text,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = if (item.channelId.isNotEmpty()) "${item.pkg} • ${item.channelId}" else item.pkg,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (channelRule.isNotEmpty()) {
                                    SmallActionChip(
                                        label = if (isChannelBlocked) strings.sysNotifUnblockChannelBtn else strings.sysNotifBlockChannelBtn,
                                        accentColor = if (isChannelBlocked) warnAmber else MiuixTheme.colorScheme.primary,
                                        onClick = {
                                            val updated = if (isChannelBlocked) {
                                                blockedChannels - channelRule
                                            } else {
                                                blockedChannels + channelRule
                                            }
                                            blockedChannels = updated
                                            HookPreferences.setSysNotifBlockedChannels(
                                                context,
                                                OriginHooksApplication.currentService,
                                                updated,
                                            )
                                        },
                                    )
                                }
                                if (titleKw.isNotEmpty() && !isTitleBlocked) {
                                    SmallActionChip(
                                        label = strings.sysNotifBlockTitleKwBtn,
                                        accentColor = blockedRed,
                                        onClick = {
                                            val updated = blockedKeywords + titleKw
                                            blockedKeywords = updated
                                            HookPreferences.setSysNotifBlockedKeywords(
                                                context,
                                                OriginHooksApplication.currentService,
                                                updated,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. Custom Keyword & Channel Rules
            item(key = "custom_rules") {
                SmallTitle(text = strings.sysNotifCustomRulesSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Text(
                            text = "${strings.sysNotifKeywordsTitle} (${blockedKeywords.size})",
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                    .border(
                                        width = 1.dp,
                                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                        shape = RoundedCornerShape(10.dp),
                                    )
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                            ) {
                                if (keywordInput.isEmpty()) {
                                    Text(
                                        text = strings.sysNotifKeywordHint,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                BasicTextField(
                                    value = keywordInput,
                                    onValueChange = { keywordInput = it },
                                    singleLine = true,
                                    textStyle = MiuixTheme.textStyles.body2.copy(
                                        color = MiuixTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            TextButton(
                                text = strings.sysNotifAddBtn,
                                enabled = keywordInput.trim().isNotEmpty(),
                                onClick = {
                                    val kw = keywordInput.trim()
                                    if (kw.isNotEmpty()) {
                                        val updated = blockedKeywords + kw
                                        blockedKeywords = updated
                                        HookPreferences.setSysNotifBlockedKeywords(
                                            context,
                                            OriginHooksApplication.currentService,
                                            updated,
                                        )
                                        keywordInput = ""
                                    }
                                },
                                colors = ButtonDefaults.textButtonColorsPrimary(),
                            )
                        }
                        if (blockedKeywords.isNotEmpty()) {
                            Spacer(Modifier.height(10.dp))
                            for (kw in blockedKeywords.sorted()) {
                                RemovableRuleRow(
                                    text = kw,
                                    removeLabel = strings.sysNotifRemoveBtn,
                                    onRemove = {
                                        val updated = blockedKeywords - kw
                                        blockedKeywords = updated
                                        HookPreferences.setSysNotifBlockedKeywords(
                                            context,
                                            OriginHooksApplication.currentService,
                                            updated,
                                        )
                                    },
                                )
                            }
                        }
                    }

                    if (blockedChannels.isNotEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = "${strings.sysNotifChannelsTitle} (${blockedChannels.size})",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(8.dp))
                            for (ch in blockedChannels.sorted()) {
                                RemovableRuleRow(
                                    text = ch.replace("::", " • "),
                                    removeLabel = strings.sysNotifRemoveBtn,
                                    onRemove = {
                                        val updated = blockedChannels - ch
                                        blockedChannels = updated
                                        HookPreferences.setSysNotifBlockedChannels(
                                            context,
                                            OriginHooksApplication.currentService,
                                            updated,
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }

            // 6. Block Entire System Apps (Dedicated Picker Entry Row)
            item(key = "sys_apps_entry") {
                SmallTitle(text = strings.sysNotifSystemAppsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    AppPickerEntryRow(
                        title = strings.sysNotifSystemAppsSection,
                        summary = strings.appPickerTapToManage,
                        valueText = "${blockedPackages.size} ${strings.fcmSelectedSuffix}",
                        onClick = { showSystemAppPicker = true },
                    )
                }
            }

            // 7. Note Card
            item(key = "note") {
                SmallTitle(text = strings.bgNetNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.devNotifDetailNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        OverlayDialog(
            title = strings.actionLiveEffectDialogTitle,
            show = showGuideDialog,
            onDismissRequest = { showGuideDialog = false },
        ) {
            Text(
                text = strings.devNotifLiveEffectDialogMsg,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(16.dp))
            TextButton(
                text = strings.done,
                onClick = { showGuideDialog = false },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SysNotifStatusRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}

@Composable
private fun SmallActionChip(
    label: String,
    accentColor: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accentColor.copy(alpha = 0.14f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = accentColor,
        )
    }
}

@Composable
private fun RemovableRuleRow(
    text: String,
    removeLabel: String,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = removeLabel,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFD93838),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClick = onRemove)
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun fetchRecentSystemNotifications(context: Context): List<RecentSysNotifUi> = runCatching {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return emptyList()
    val ch = nm.getNotificationChannel(HideDevModeNotifSystemHook.MAGIC_RECENT_CHANNEL_ID)
        ?: return emptyList()
    val raw = ch.description.orEmpty()
    if (raw.isBlank()) return emptyList()
    raw.split('\n').mapNotNull { line ->
        val parts = line.split('\t')
        if (parts.size < 6) return@mapNotNull null
        RecentSysNotifUi(
            pkg = parts[0],
            channelId = parts[1],
            title = parts[2],
            text = parts[3],
            blocked = parts[4] == "1",
            timestampMs = parts[5].toLongOrNull() ?: 0L,
        )
    }
}.getOrDefault(emptyList())

private fun scanSystemApps(context: Context, blockedPackages: Set<String>): List<PickerAppItem> {
    val pm = context.packageManager
    val selfPkg = context.packageName
    val apps = runCatching { pm.getInstalledApplications(PackageManager.MATCH_ALL) }
        .getOrDefault(emptyList())
    val out = ArrayList<PickerAppItem>()
    for (app in apps) {
        val pkg = app.packageName
        if (pkg == selfPkg) continue
        val isSys = (app.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
            pkg == "android" ||
            pkg.startsWith("com.vivo.") ||
            pkg.startsWith("com.iqoo.") ||
            pkg.startsWith("com.bbk.") ||
            pkg in blockedPackages
        if (!isSys) continue
        val label = runCatching { pm.getApplicationLabel(app).toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: pkg
        out.add(PickerAppItem(packageName = pkg, label = label, isSystem = true))
    }
    return out
}
