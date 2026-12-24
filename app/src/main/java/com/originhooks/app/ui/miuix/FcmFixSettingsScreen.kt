package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.originhooks.app.ui.adaptive.OverlayDropdownPreference
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val HEARTBEAT_OPTIONS_SEC = listOf(0, 120, 180, 240, 300, 480)
private val RECONNECT_OPTIONS_SEC = listOf(0, 30, 60, 120, 180)

@Composable
fun FcmFixSettingsScreen(
    isSystemScopeGranted: Boolean,
    isGmsScopeGranted: Boolean,
    allowList: Set<String>,
    vivoBypassEnabled: Boolean,
    unfreezeEnabled: Boolean,
    keepNotifEnabled: Boolean,
    gmsFixEnabled: Boolean,
    heartbeatSec: Int,
    reconnectSec: Int,
    onTogglePackage: (String, Boolean) -> Unit,
    onToggleVivoBypass: (Boolean) -> Unit,
    onToggleUnfreeze: (Boolean) -> Unit,
    onToggleKeepNotif: (Boolean) -> Unit,
    onToggleGmsFix: (Boolean) -> Unit,
    onChangeHeartbeatSec: (Int) -> Unit,
    onChangeReconnectSec: (Int) -> Unit,
    onReconnectFcmNow: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showRebootDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var allowForceStopWake by remember {
        mutableStateOf(
            HookPreferences.isFcmAllowForceStopWake(context, OriginHooksApplication.currentService),
        )
    }
    var lowBatteryStandby by remember {
        mutableStateOf(
            HookPreferences.isFcmLowBatteryStandby(context, OriginHooksApplication.currentService),
        )
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.fcmAppsSection,
            searchHint = strings.fcmSearchHint,
            selectedPackages = allowList,
            loadApps = { ctx -> scanFcmApps(ctx, allowList) },
            onTogglePackage = onTogglePackage,
            onBack = { showAppPicker = false },
            filterToggleTitle = strings.fcmOnlyFcmAppsTitle,
            filterToggleSummary = strings.fcmOnlyFcmAppsDesc,
            filterToggleDefault = true,
            filterPredicate = { item, onlyFcm, isSelected -> !onlyFcm || item.filterFlag || isSelected },
        )
        return
    }

    BackHandler(onBack = onBack)

    val heartbeatLabels = remember(strings) {
        listOf(
            strings.fcmIntervalDefault,
            "120s (2m)",
            "180s (3m)",
            "240s (4m)",
            "300s (5m)",
            "480s (8m)",
        )
    }
    val reconnectLabels = remember(strings) {
        listOf(
            strings.fcmIntervalDefault,
            "30s",
            "60s",
            "120s",
            "180s",
        )
    }
    val selectedHeartbeatIdx = HEARTBEAT_OPTIONS_SEC.indexOf(heartbeatSec).let { if (it >= 0) it else 0 }
    val selectedReconnectIdx = RECONNECT_OPTIONS_SEC.indexOf(reconnectSec).let { if (it >= 0) it else 0 }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.fcmEditorTitle,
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. OriginOS Optimizations
            item(key = "originos_opts") {
                SmallTitle(text = strings.fcmOriginOsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.fcmVivoBypassTitle,
                        summary = strings.fcmVivoBypassDesc,
                        checked = vivoBypassEnabled,
                        onCheckedChange = onToggleVivoBypass,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.fcmUnfreezeTitle,
                        summary = strings.fcmUnfreezeDesc,
                        checked = unfreezeEnabled,
                        onCheckedChange = onToggleUnfreeze,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.fcmKeepNotifTitle,
                        summary = strings.fcmKeepNotifDesc,
                        checked = keepNotifEnabled,
                        onCheckedChange = onToggleKeepNotif,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.fcmAllowForceStopWakeTitle,
                        summary = strings.fcmAllowForceStopWakeDesc,
                        checked = allowForceStopWake,
                        onCheckedChange = { checked ->
                            allowForceStopWake = checked
                            HookPreferences.setFcmAllowForceStopWake(
                                context,
                                OriginHooksApplication.currentService,
                                checked,
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.fcmLowBatteryStandbyTitle,
                        summary = strings.fcmLowBatteryStandbyDesc,
                        checked = lowBatteryStandby,
                        onCheckedChange = { checked ->
                            lowBatteryStandby = checked
                            HookPreferences.setFcmLowBatteryStandby(
                                context,
                                OriginHooksApplication.currentService,
                                checked,
                            )
                        },
                    )
                }
            }

            // 2. App Allow-List Entry Row (opens dedicated App Picker)
            item(key = "app_picker_entry") {
                SmallTitle(text = strings.fcmAppsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    AppPickerEntryRow(
                        title = strings.fcmAppsSection,
                        summary = strings.appPickerTapToManage,
                        valueText = "${allowList.size} ${strings.fcmSelectedSuffix}",
                        onClick = { showAppPicker = true },
                    )
                }
            }

            // 3. GMS Reconnect & Heartbeat
            item(key = "gms_opts") {
                SmallTitle(text = strings.fcmGmsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = FeatureRegistry.PKG_GMS,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isGmsScopeGranted) strings.ctsScopeOk else strings.fcmOptionalScopeMissing,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isGmsScopeGranted) activeGreen else warnAmber,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BasicComponent {
                        Text(
                            text = strings.fcmPlayIntegrityWarning,
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (isGmsScopeGranted) warnAmber else activeGreen,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.fcmGmsFixTitle,
                        summary = strings.fcmGmsFixDesc,
                        checked = gmsFixEnabled,
                        onCheckedChange = onToggleGmsFix,
                    )
                    if (gmsFixEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        OverlayDropdownPreference(
                            title = strings.fcmHeartbeatTitle,
                            items = heartbeatLabels,
                            selectedIndex = selectedHeartbeatIdx,
                            onSelectedIndexChange = { idx ->
                                onChangeHeartbeatSec(HEARTBEAT_OPTIONS_SEC.getOrElse(idx) { 0 })
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        OverlayDropdownPreference(
                            title = strings.fcmReconnectTitle,
                            items = reconnectLabels,
                            selectedIndex = selectedReconnectIdx,
                            onSelectedIndexChange = { idx ->
                                onChangeReconnectSec(RECONNECT_OPTIONS_SEC.getOrElse(idx) { 0 })
                            },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = strings.fcmReconnectNowBtn,
                            onClick = onReconnectFcmNow,
                            enabled = isSystemScopeGranted,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // 4. Note
            item(key = "fcm_note") {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.fcmDetailNote,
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

private fun scanFcmApps(
    context: Context,
    selectedPackages: Set<String>,
): List<PickerAppItem> {
    val pm = context.packageManager
    val fcmPackages = HashSet<String>()

    val flags = PackageManager.MATCH_DISABLED_COMPONENTS
    runCatching {
        pm.queryBroadcastReceivers(Intent("com.google.android.c2dm.intent.RECEIVE"), flags)
            .forEach { info -> info.activityInfo?.packageName?.let { fcmPackages.add(it) } }
    }
    runCatching {
        pm.queryIntentServices(Intent("com.google.firebase.MESSAGING_EVENT"), flags)
            .forEach { info -> info.serviceInfo?.packageName?.let { fcmPackages.add(it) } }
    }
    runCatching {
        pm.queryIntentServices(Intent("com.google.firebase.INSTANCE_ID_EVENT"), flags)
            .forEach { info -> info.serviceInfo?.packageName?.let { fcmPackages.add(it) } }
    }

    val apps = runCatching {
        pm.getInstalledApplications(PackageManager.MATCH_ALL)
    }.getOrDefault(emptyList())

    val selfPkg = context.packageName
    val out = ArrayList<PickerAppItem>(apps.size)
    for (app in apps) {
        val pkg = app.packageName
        if (pkg == selfPkg || pkg == FeatureRegistry.PKG_GMS) continue
        val isUserOrUpdated = (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val hasFcm = pkg in fcmPackages
        val isSelected = pkg in selectedPackages
        if (!isUserOrUpdated && !hasFcm && !isSelected) continue

        val label = runCatching { pm.getApplicationLabel(app).toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: pkg
        out.add(
            PickerAppItem(
                packageName = pkg,
                label = label,
                isSystem = !isUserOrUpdated,
                badgeText = if (hasFcm) "FCM" else null,
                filterFlag = hasFcm,
            ),
        )
    }
    return out
}
