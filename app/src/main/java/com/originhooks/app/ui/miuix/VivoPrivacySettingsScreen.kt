package com.originhooks.app.ui.miuix

import android.widget.Toast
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.originhooks.app.xposed.handlers.VivoPrivacyGroups
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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

/**
 * Dedicated pure-Miuix settings screen for Feature #20:
 * Vivo Privacy & Telemetry Control (ported from Mooga BloatControl, upgraded to pure-LSPosed
 * via system_server PackageManager — zero root required).
 */
@Composable
fun VivoPrivacySettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var refreshTick by remember { mutableIntStateOf(0) }
    var showGuideDialog by remember { mutableStateOf(false) }

    val states = remember(refreshTick) {
        VivoPrivacyGroups.groups.keys.associateWith { gid ->
            VivoPrivacyGroups.queryGroupState(context.packageManager, gid)
        }
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    fun triggerGroup(groupId: String, disable: Boolean) {
        if ((disable && !isFeatureEnabled) || !isSystemScopeGranted) {
            Toast.makeText(context, strings.privacyNeedEnableToast, Toast.LENGTH_SHORT).show()
            return
        }
        val svc = OriginHooksApplication.currentService
        // Persist guarded disabled groups so system_server blocks Vivo from auto re-enabling ABE/etc.
        val currentSaved = HookPreferences.getPrivacyDisabledGroups(context, svc)
        val updatedSaved = when {
            groupId == VivoPrivacyGroups.ACTION_RESTORE_ALL -> emptySet()
            disable -> currentSaved + groupId
            else -> currentSaved - groupId
        }
        HookPreferences.setPrivacyDisabledGroups(context, svc, updatedSaved)

        val sent = HookPreferences.requestPrivacyAction(
            svc,
            groupId,
            disable,
        )
        if (!sent) {
            Toast.makeText(context, strings.privacyNeedEnableToast, Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(
            context,
            if (groupId == VivoPrivacyGroups.ACTION_RESTORE_ALL) {
                strings.privacyRestoredAllToast
            } else if (disable) {
                strings.privacyDisabledToast
            } else {
                strings.privacyRestoredToast
            },
            Toast.LENGTH_SHORT,
        ).show()
        scope.launch {
            delay(450L)
            refreshTick++
        }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.privacyEditorTitle,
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
                    PrivacyStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        valueColor = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    PrivacyStatusRow(
                        label = strings.bgNetScopeLabel,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        valueColor = if (isSystemScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.privacyAntiFraudSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    val st = states[VivoPrivacyGroups.GROUP_ANTIFRAUD] ?: VivoPrivacyGroups.GroupState.NOT_INSTALLED
                    SwitchPreference(
                        title = strings.privacyAntiFraudTitle,
                        summary = "${strings.privacyAntiFraudDesc} (${stateLabel(st, strings.privacyStateDisabled, strings.privacyStateEnabled, strings.privacyStateMissing)})",
                        checked = st == VivoPrivacyGroups.GroupState.DISABLED,
                        enabled = isFeatureEnabled && isSystemScopeGranted && st != VivoPrivacyGroups.GroupState.NOT_INSTALLED,
                        onCheckedChange = { checked -> triggerGroup(VivoPrivacyGroups.GROUP_ANTIFRAUD, checked) },
                    )
                }
            }

            item {
                SmallTitle(text = strings.privacyTelemetrySection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    val rows = listOf(
                        Triple(VivoPrivacyGroups.GROUP_LOGSYSTEM, strings.privacyLogSystemTitle, strings.privacyLogSystemDesc),
                        Triple(VivoPrivacyGroups.GROUP_FEEDBACK, strings.privacyFeedbackTitle, strings.privacyFeedbackDesc),
                        Triple(VivoPrivacyGroups.GROUP_EPM, strings.privacyEpmTitle, strings.privacyEpmDesc),
                        Triple(VivoPrivacyGroups.GROUP_ABE, strings.privacyAbeTitle, strings.privacyAbeDesc),
                        Triple(VivoPrivacyGroups.GROUP_DEVICEREG, strings.privacyDeviceRegTitle, strings.privacyDeviceRegDesc),
                    )
                    rows.forEachIndexed { idx, (gid, title, desc) ->
                        val st = states[gid] ?: VivoPrivacyGroups.GroupState.NOT_INSTALLED
                        SwitchPreference(
                            title = title,
                            summary = "$desc (${stateLabel(st, strings.privacyStateDisabled, strings.privacyStateEnabled, strings.privacyStateMissing)})",
                            checked = st == VivoPrivacyGroups.GroupState.DISABLED,
                            enabled = isFeatureEnabled && isSystemScopeGranted && st != VivoPrivacyGroups.GroupState.NOT_INSTALLED,
                            onCheckedChange = { checked -> triggerGroup(gid, checked) },
                        )
                        if (idx < rows.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = strings.privacyRestoreAllBtn,
                            onClick = { triggerGroup(VivoPrivacyGroups.ACTION_RESTORE_ALL, false) },
                            enabled = isSystemScopeGranted,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.privacyDetailNote,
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
                text = strings.privacyLiveEffectDialogMsg,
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

private fun stateLabel(
    state: VivoPrivacyGroups.GroupState,
    disabledStr: String,
    enabledStr: String,
    missingStr: String,
): String = when (state) {
    VivoPrivacyGroups.GroupState.DISABLED -> disabledStr
    VivoPrivacyGroups.GroupState.ENABLED -> enabledStr
    VivoPrivacyGroups.GroupState.NOT_INSTALLED -> missingStr
}

@Composable
private fun PrivacyStatusRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}
