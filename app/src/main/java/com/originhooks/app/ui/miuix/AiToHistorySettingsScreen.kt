package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val AI_BTN_ACTIONS = listOf(
    HookPreferences.AI_ACTION_NOTIF_HISTORY,
    HookPreferences.AI_ACTION_SETTINGS,
    HookPreferences.AI_ACTION_WIFI,
    HookPreferences.AI_ACTION_BLUETOOTH,
    HookPreferences.AI_ACTION_APPS,
    HookPreferences.AI_ACTION_DEV_OPTIONS,
    HookPreferences.AI_ACTION_BATTERY,
    HookPreferences.AI_ACTION_ORIGINHOOKS,
    HookPreferences.AI_ACTION_CUSTOM_APP,
)

@Composable
fun AiToHistorySettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showGuideDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var selectedAction by remember {
        mutableStateOf(HookPreferences.getAiBtnAction(context, service))
    }
    var customPkg by remember {
        mutableStateOf(HookPreferences.getAiBtnCustomPkg(context, service))
    }

    if (showAppPicker) {
        SingleAppPickerSubScreen(
            title = strings.aiBtnPickAppTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackage = customPkg,
            loadApps = { ctx -> scanLaunchableApps(ctx) },
            onSelectPackage = { pkg ->
                customPkg = pkg
                HookPreferences.setAiBtnCustomPkg(context, OriginHooksApplication.currentService, pkg)
            },
            onBack = { showAppPicker = false },
        )
        return
    }

    val actionLabels = remember(strings) {
        listOf(
            strings.aiBtnActionNotifHistory,
            strings.aiBtnActionSettings,
            strings.aiBtnActionWifi,
            strings.aiBtnActionBluetooth,
            strings.aiBtnActionApps,
            strings.aiBtnActionDevOptions,
            strings.aiBtnActionBattery,
            strings.aiBtnActionOriginHooks,
            strings.aiBtnActionCustomApp,
        )
    }
    val selectedActionIdx = AI_BTN_ACTIONS.indexOf(selectedAction).let { if (it >= 0) it else 0 }
    val customAppLabel = remember(customPkg) {
        if (customPkg.isBlank()) {
            ""
        } else {
            runCatching {
                val ai = context.packageManager.getApplicationInfo(customPkg, 0)
                context.packageManager.getApplicationLabel(ai).toString()
            }.getOrDefault(customPkg)
        }
    }

    BackHandler(onBack = onBack)

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.aiHistoryEditorTitle,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.aiHistoryStateLabel,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isFeatureEnabled) activeGreen else warnAmber,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.systemUiScopeLabel,
                            style = MiuixTheme.textStyles.body1,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isSystemUiScopeGranted) strings.systemUiScopeReady else strings.bgNetScopeMissing,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.aiBtnTargetSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = strings.aiBtnActionTitle,
                        items = actionLabels,
                        selectedIndex = selectedActionIdx,
                        onSelectedIndexChange = { idx ->
                            val next = AI_BTN_ACTIONS.getOrElse(idx) { HookPreferences.AI_ACTION_NOTIF_HISTORY }
                            selectedAction = next
                            HookPreferences.setAiBtnAction(context, OriginHooksApplication.currentService, next)
                        },
                    )
                    if (selectedAction == HookPreferences.AI_ACTION_CUSTOM_APP) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.aiBtnPickAppTitle,
                            summary = if (customPkg.isBlank()) {
                                strings.aiBtnPickAppUnset
                            } else {
                                "$customAppLabel ($customPkg)"
                            },
                            onClick = { showAppPicker = true },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.bgNetNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.aiHistoryDetailNote,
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
                text = strings.systemUiLiveEffectDialogMsg,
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

private fun scanLaunchableApps(context: Context): List<PickerAppItem> {
    val pm = context.packageManager
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = runCatching { pm.queryIntentActivities(launcherIntent, 0) }
        .getOrDefault(emptyList())
    val seen = HashSet<String>()
    val out = ArrayList<PickerAppItem>(resolved.size)
    for (ri in resolved) {
        val pkg = ri.activityInfo?.packageName ?: continue
        if (!seen.add(pkg)) continue
        val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg).ifBlank { pkg }
        out.add(PickerAppItem(packageName = pkg, label = label))
    }
    return out.sortedBy { it.label.lowercase() }
}
