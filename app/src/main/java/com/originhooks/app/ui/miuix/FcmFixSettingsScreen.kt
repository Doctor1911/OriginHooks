package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class FcmAppEntry(
    val packageName: String,
    val label: String,
    val hasFcm: Boolean,
)

private val HEARTBEAT_OPTIONS_SEC = listOf(0, 120, 180, 240, 300, 480)
private val RECONNECT_OPTIONS_SEC = listOf(0, 30, 60, 120, 180)
private val appIconCache = LruCache<String, ImageBitmap>(120)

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
    var allowForceStopWake by remember {
        mutableStateOf(
            HookPreferences.isFcmAllowForceStopWake(context, OriginHooksApplication.currentService),
        )
    }
    var searchQuery by remember { mutableStateOf("") }
    var onlyFcmApps by remember { mutableStateOf(true) }
    var isLoadingApps by remember { mutableStateOf(true) }
    var installedApps by remember { mutableStateOf<List<FcmAppEntry>>(emptyList()) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) {
            scanInstalledApps(context, allowList)
        }
        installedApps = loaded
        isLoadingApps = false
    }

    val filteredApps = remember(installedApps, allowList, searchQuery, onlyFcmApps) {
        val q = searchQuery.trim().lowercase()
        installedApps
            .filter { entry ->
                val isSelected = entry.packageName in allowList
                val passFcmFilter = !onlyFcmApps || entry.hasFcm || isSelected
                val passQuery = q.isEmpty() ||
                    entry.label.lowercase().contains(q) ||
                    entry.packageName.lowercase().contains(q)
                passFcmFilter && passQuery
            }
            .sortedWith(
                compareByDescending<FcmAppEntry> { it.packageName in allowList }
                    .thenByDescending { it.hasFcm }
                    .thenBy { it.label.lowercase() },
            )
    }

    val fcmDetectedCount = remember(installedApps) { installedApps.count { it.hasFcm } }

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
                }
            }

            // 2. GMS Reconnect & Heartbeat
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

            // 3. App Allow-List Header + Search + Filter
            item(key = "app_filter") {
                val sectionLabel = "${strings.fcmAppsSection} (${allowList.size} ${strings.fcmSelectedSuffix} • $fcmDetectedCount FCM)"
                SmallTitle(text = sectionLabel)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = AppIcons.Search,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f)) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = strings.fcmSearchHint,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                singleLine = true,
                                textStyle = MiuixTheme.textStyles.body2.copy(
                                    color = MiuixTheme.colorScheme.onSurface,
                                ),
                                cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { searchQuery = "" }
                                    .padding(4.dp),
                            ) {
                                Icon(
                                    imageVector = AppIcons.Close,
                                    contentDescription = strings.cancel,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.fcmOnlyFcmAppsTitle,
                        summary = strings.fcmOnlyFcmAppsDesc,
                        checked = onlyFcmApps,
                        onCheckedChange = { onlyFcmApps = it },
                    )
                }
            }

            // 4. App List Items
            if (isLoadingApps) {
                item(key = "apps_loading") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.fcmLoadingApps,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item(key = "apps_empty") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        BasicComponent {
                            Text(
                                text = strings.fcmNoAppsFound,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            } else {
                items(
                    items = filteredApps,
                    key = { it.packageName },
                ) { entry ->
                    val isChecked = entry.packageName in allowList
                    val appIcon by produceState<ImageBitmap?>(
                        initialValue = appIconCache.get(entry.packageName),
                        key1 = entry.packageName,
                    ) {
                        if (value == null) {
                            value = withContext(Dispatchers.IO) {
                                loadAppIconBitmap(context, entry.packageName)
                            }
                        }
                    }

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTogglePackage(entry.packageName, !isChecked) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (appIcon != null) {
                                Image(
                                    bitmap = appIcon!!,
                                    contentDescription = entry.label,
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = entry.label,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (entry.hasFcm) {
                                        Spacer(Modifier.width(6.dp))
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(activeGreen.copy(alpha = 0.14f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = "FCM",
                                                style = MiuixTheme.textStyles.footnote2,
                                                fontWeight = FontWeight.SemiBold,
                                                color = activeGreen,
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = entry.packageName,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Switch(
                                checked = isChecked,
                                onCheckedChange = { checked ->
                                    onTogglePackage(entry.packageName, checked)
                                },
                            )
                        }
                    }
                }
            }

            // 5. Note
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

private fun scanInstalledApps(
    context: Context,
    selectedPackages: Set<String>,
): List<FcmAppEntry> {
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
    val out = ArrayList<FcmAppEntry>(apps.size)
    for (app in apps) {
        val pkg = app.packageName
        if (pkg == selfPkg || pkg == FeatureRegistry.PKG_GMS) continue
        val isUserOrUpdated = (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val hasFcm = pkg in fcmPackages
        val isSelected = pkg in selectedPackages
        if (!isUserOrUpdated && !hasFcm && !isSelected) continue

        val label = runCatching { pm.getApplicationLabel(app)?.toString() }
            .getOrNull()
            ?.takeIf { it.isNotBlank() }
            ?: pkg
        out.add(
            FcmAppEntry(
                packageName = pkg,
                label = label,
                hasFcm = hasFcm,
            ),
        )
    }
    return out
}

private fun loadAppIconBitmap(context: Context, packageName: String): ImageBitmap? {
    appIconCache.get(packageName)?.let { return it }
    return runCatching {
        val drawable = context.packageManager.getApplicationIcon(packageName)
        drawable.toBitmap(width = 96, height = 96).asImageBitmap().also { bmp ->
            appIconCache.put(packageName, bmp)
        }
    }.getOrNull()
}
