package com.originhooks.app.ui.miuix

import android.app.TimePickerDialog
import android.content.DialogInterface
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.R
import com.originhooks.app.data.BypassScheduleRule
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.Switch
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Calendar
import java.util.UUID
import kotlin.math.roundToInt

private data class BypassNodeGrantResult(
    val success: Boolean,
    val message: String,
)

@Composable
fun AutoBypassChargeSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scope = rememberCoroutineScope()
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var targetPercent by remember { mutableIntStateOf(HookPreferences.getBypassTargetPercent(context, service)) }
    var resumeDelta by remember { mutableIntStateOf(HookPreferences.getBypassResumeDelta(context, service)) }
    var cutoffMode by remember { mutableStateOf(HookPreferences.getBypassCutoffMode(context, service)) }
    var normalFullAction by remember { mutableStateOf(HookPreferences.getBypassNormalFullAction(context, service)) }
    var linkNativeSwitch by remember { mutableStateOf(HookPreferences.isBypassLinkNativeSwitch(context, service)) }
    var linkNativeImmediate by remember { mutableStateOf(HookPreferences.isBypassLinkNativeImmediate(context, service)) }
    var linkNativeTarget by remember { mutableIntStateOf(HookPreferences.getBypassLinkNativeTarget(context, service)) }
    var rules by remember { mutableStateOf(HookPreferences.getBypassScheduleRules(context, service)) }
    var editingRule by remember { mutableStateOf<BypassScheduleRule?>(null) }
    var isCreatingNewRule by remember { mutableStateOf(false) }
    var grantingNode by remember { mutableStateOf(false) }
    var liveNodeState by remember {
        mutableStateOf(
            runCatching {
                Settings.Global.getString(context.contentResolver, AutoBypassChargeHook.SETTING_NODE_STATE)
            }.getOrNull(),
        )
    }

    LaunchedEffect(Unit) {
        HookPreferences.triggerBypassNodeRecheck(context, service)
        delay(250L)
        liveNodeState = runCatching {
            Settings.Global.getString(context.contentResolver, AutoBypassChargeHook.SETTING_NODE_STATE)
        }.getOrNull()
    }

    val nowCal = Calendar.getInstance()
    val currentMinuteOfDay = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)
    val activeRule = AutoBypassChargeHook.findMatchingRule(rules, currentMinuteOfDay)
    val hasAnyEnabledRule = rules.any { it.enabled }

    fun persistRules(updated: List<BypassScheduleRule>) {
        rules = updated
        HookPreferences.setBypassScheduleRules(context, service, updated)
    }

    fun shortModeLabel(mode: String): String = when (mode) {
        HookPreferences.BYPASS_MODE_INPUT_SUSPEND -> strings.bypassModeShortSuspend
        HookPreferences.BYPASS_MODE_NORMAL -> strings.bypassModeShortNormal
        else -> strings.bypassModeShortDirect
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.bypassEditorTitle,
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
            // Status & Hardware Node Permission
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BypassStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassStatusRow(
                        label = FeatureRegistry.PKG_SYSTEM,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassStatusRow(
                        label = strings.bypassNodeStatusLabel,
                        value = when (liveNodeState) {
                            AutoBypassChargeHook.STATE_READY -> strings.bypassNodeReady
                            AutoBypassChargeHook.STATE_PARTIAL -> strings.bypassNodePartial
                            AutoBypassChargeHook.STATE_DENIED -> strings.bypassNodeFailed
                            AutoBypassChargeHook.STATE_UNSUPPORTED -> strings.bypassNodeUnsupported
                            else -> strings.bypassNodeUnchecked
                        },
                        color = when (liveNodeState) {
                            AutoBypassChargeHook.STATE_READY -> Color(0xFF2E9E5B)
                            AutoBypassChargeHook.STATE_PARTIAL -> Color(0xFFD97706)
                            AutoBypassChargeHook.STATE_DENIED,
                            AutoBypassChargeHook.STATE_UNSUPPORTED -> Color(0xFFDC2626)
                            else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                    )
                    if (hasAnyEnabledRule) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BypassStatusRow(
                            label = strings.bypassScheduleWindowLabel,
                            value = if (activeRule != null) {
                                "${strings.bypassScheduleActiveNow} (${formatMinute(activeRule.startMinute)}–${formatMinute(activeRule.endMinute)})"
                            } else {
                                strings.bypassScheduleInactiveNow
                            },
                            color = if (activeRule != null) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = if (grantingNode) strings.bypassGrantingBtn else strings.bypassGrantBtn,
                            enabled = !grantingNode,
                            onClick = {
                                grantingNode = true
                                scope.launch {
                                    val res = withContext(Dispatchers.IO) {
                                        grantDisableChargePermissionViaSu()
                                    }
                                    grantingNode = false
                                    if (res.success) {
                                        HookPreferences.triggerBypassNodeRecheck(context, service)
                                        delay(300L)
                                        val refreshed = runCatching {
                                            Settings.Global.getString(
                                                context.contentResolver,
                                                AutoBypassChargeHook.SETTING_NODE_STATE,
                                            )
                                        }.getOrNull()
                                        liveNodeState = refreshed ?: AutoBypassChargeHook.STATE_READY
                                    } else {
                                        liveNodeState = AutoBypassChargeHook.STATE_DENIED
                                    }
                                    Toast.makeText(
                                        context,
                                        if (res.success) strings.bypassGrantSuccess else "${strings.bypassGrantFailed}: ${res.message}",
                                        Toast.LENGTH_LONG,
                                    ).show()
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Target % & Resume Delta
            item {
                SmallTitle(text = strings.bypassConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.bypassTargetTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$targetPercent%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.bypassTargetDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = targetPercent.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(20, 100)
                                if (next != targetPercent) {
                                    targetPercent = next
                                    HookPreferences.setBypassTargetPercent(context, service, next)
                                }
                            },
                            valueRange = 20f..100f,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

                    val resumeAt = (targetPercent - resumeDelta).coerceAtLeast(15)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = strings.bypassResumeTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$resumeAt% (-$resumeDelta%)",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.bypassResumeDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(8.dp))
                        Slider(
                            value = resumeDelta.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(1, 30)
                                if (next != resumeDelta) {
                                    resumeDelta = next
                                    HookPreferences.setBypassResumeDelta(context, service, next)
                                }
                            },
                            valueRange = 1f..30f,
                        )
                    }
                }
            }

            // Native Quick Settings & GameCube "Sạc nhánh" switch integration
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.bypassLinkNativeTitle,
                        summary = strings.bypassLinkNativeDesc,
                        checked = linkNativeSwitch,
                        onCheckedChange = { checked ->
                            linkNativeSwitch = checked
                            HookPreferences.setBypassLinkNativeSwitch(context, service, checked)
                        },
                    )
                    if (linkNativeSwitch) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BypassModeOptionRow(
                            title = strings.bypassLinkNativeModeImmediateTitle,
                            summary = strings.bypassLinkNativeModeImmediateDesc,
                            selected = linkNativeImmediate,
                            onClick = {
                                linkNativeImmediate = true
                                HookPreferences.setBypassLinkNativeImmediate(context, service, true)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BypassModeOptionRow(
                            title = strings.bypassLinkNativeModeThresholdTitle,
                            summary = strings.bypassLinkNativeModeThresholdDesc,
                            selected = !linkNativeImmediate,
                            onClick = {
                                linkNativeImmediate = false
                                HookPreferences.setBypassLinkNativeImmediate(context, service, false)
                            },
                        )
                        if (!linkNativeImmediate) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = strings.bypassLinkNativeTargetTitle,
                                        style = MiuixTheme.textStyles.body1,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "$linkNativeTarget%",
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.bypassLinkNativeTargetDesc,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(8.dp))
                                Slider(
                                    value = linkNativeTarget.toFloat().coerceIn(50f, 70f),
                                    onValueChange = { raw ->
                                        val next = raw.roundToInt().coerceIn(50, 70)
                                        if (next != linkNativeTarget) {
                                            linkNativeTarget = next
                                            HookPreferences.setBypassLinkNativeTarget(context, service, next)
                                        }
                                    },
                                    valueRange = 50f..70f,
                                )
                            }
                        }
                    }
                }
            }

            // Cutoff Mode Selector (Default / Outside Schedule)
            item {
                SmallTitle(text = if (hasAnyEnabledRule) strings.bypassModeDefaultSection else strings.bypassModeTitle)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BypassModeOptionRow(
                        title = strings.bypassModeDirectDriveTitle,
                        summary = strings.bypassModeDirectDriveDesc,
                        selected = cutoffMode == HookPreferences.BYPASS_MODE_DIRECT_DRIVE,
                        onClick = {
                            cutoffMode = HookPreferences.BYPASS_MODE_DIRECT_DRIVE
                            HookPreferences.setBypassCutoffMode(context, service, HookPreferences.BYPASS_MODE_DIRECT_DRIVE)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassModeOptionRow(
                        title = strings.bypassModeInputSuspendTitle,
                        summary = strings.bypassModeInputSuspendDesc,
                        selected = cutoffMode == HookPreferences.BYPASS_MODE_INPUT_SUSPEND,
                        onClick = {
                            cutoffMode = HookPreferences.BYPASS_MODE_INPUT_SUSPEND
                            HookPreferences.setBypassCutoffMode(context, service, HookPreferences.BYPASS_MODE_INPUT_SUSPEND)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BypassModeOptionRow(
                        title = strings.bypassModeNormalTitle,
                        summary = strings.bypassModeNormalDesc,
                        selected = cutoffMode == HookPreferences.BYPASS_MODE_NORMAL,
                        onClick = {
                            cutoffMode = HookPreferences.BYPASS_MODE_NORMAL
                            HookPreferences.setBypassCutoffMode(context, service, HookPreferences.BYPASS_MODE_NORMAL)
                        },
                    )
                    if (cutoffMode == HookPreferences.BYPASS_MODE_NORMAL) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        NormalFullActionPicker(
                            selected = normalFullAction,
                            onSelect = { action ->
                                normalFullAction = action
                                HookPreferences.setBypassNormalFullAction(context, service, action)
                            },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            // Multi-Rule Scheduled Time Windows Section
            item {
                SmallTitle(text = strings.bypassScheduleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    if (rules.isEmpty()) {
                        BasicComponent {
                            Text(
                                text = strings.bypassScheduleEmptyHint,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        rules.forEachIndexed { idx, rule ->
                            if (idx > 0) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            val isActiveRule = activeRule?.id == rule.id
                            val overlappingEarlier = if (rule.enabled) {
                                rules.take(idx).firstOrNull { prev ->
                                    prev.enabled && AutoBypassChargeHook.windowsOverlap(
                                        prev.startMinute,
                                        prev.endMinute,
                                        rule.startMinute,
                                        rule.endMinute,
                                    )
                                }
                            } else {
                                null
                            }
                            val overnightSuffix = if (rule.startMinute > rule.endMinute) {
                                " · ${strings.bypassScheduleOvernightTag}"
                            } else {
                                ""
                            }
                            val ruleResumeAt = (rule.targetPercent - rule.resumeDelta).coerceAtLeast(15)
                            val summaryText = if (rule.mode == HookPreferences.BYPASS_MODE_NORMAL) {
                                when (rule.normalFullAction) {
                                    HookPreferences.NORMAL_FULL_DIRECT ->
                                        "${shortModeLabel(rule.mode)} · 100% → ${strings.bypassModeShortDirect}"
                                    HookPreferences.NORMAL_FULL_SUSPEND -> {
                                        val fullResume = (100 - rule.resumeDelta).coerceAtLeast(15)
                                        "${shortModeLabel(rule.mode)} · 100% → ${strings.bypassModeShortSuspend} (${strings.bypassScheduleResumeShort} $fullResume%)"
                                    }
                                    else -> shortModeLabel(rule.mode)
                                }
                            } else {
                                "${rule.targetPercent}% (${strings.bypassScheduleResumeShort} $ruleResumeAt%) · ${shortModeLabel(rule.mode)}"
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        isCreatingNewRule = false
                                        editingRule = rule
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = "${formatMinute(rule.startMinute)} → ${formatMinute(rule.endMinute)}$overnightSuffix",
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (rule.enabled) {
                                                MiuixTheme.colorScheme.onSurface
                                            } else {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            },
                                        )
                                        if (isActiveRule) {
                                            Text(
                                                text = strings.bypassScheduleActiveNow,
                                                style = MiuixTheme.textStyles.footnote1,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF2E9E5B),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = summaryText,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                    if (overlappingEarlier != null) {
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "⚠ ${strings.bypassScheduleOverlapWarn} ${formatMinute(overlappingEarlier.startMinute)}→${formatMinute(overlappingEarlier.endMinute)}",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = Color(0xFFD97706),
                                        )
                                    }
                                }
                                if (rules.size > 1) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "▲",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = if (idx > 0) {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            } else {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.25f)
                                            },
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable(enabled = idx > 0) {
                                                    val mut = rules.toMutableList()
                                                    val item = mut.removeAt(idx)
                                                    mut.add(idx - 1, item)
                                                    persistRules(mut)
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                        Text(
                                            text = "▼",
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = if (idx < rules.lastIndex) {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            } else {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.25f)
                                            },
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .clickable(enabled = idx < rules.lastIndex) {
                                                    val mut = rules.toMutableList()
                                                    val item = mut.removeAt(idx)
                                                    mut.add(idx + 1, item)
                                                    persistRules(mut)
                                                }
                                                .padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = { checked ->
                                        persistRules(
                                            rules.map { item ->
                                                if (item.id == rule.id) item.copy(enabled = checked) else item
                                            },
                                        )
                                    },
                                )
                            }
                        }
                    }

                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = strings.bypassScheduleAddRuleBtn,
                            onClick = {
                                val lastEnd = rules.lastOrNull()?.endMinute
                                val defaultStart = lastEnd ?: 0
                                val defaultEnd = if (lastEnd != null) (lastEnd + 120) % 1440 else 360
                                val defaultMode = if (rules.isEmpty()) {
                                    HookPreferences.BYPASS_MODE_INPUT_SUSPEND
                                } else {
                                    HookPreferences.BYPASS_MODE_NORMAL
                                }
                                isCreatingNewRule = true
                                editingRule = BypassScheduleRule(
                                    id = UUID.randomUUID().toString(),
                                    enabled = true,
                                    startMinute = defaultStart,
                                    endMinute = defaultEnd,
                                    targetPercent = 80,
                                    resumeDelta = resumeDelta,
                                    mode = defaultMode,
                                    normalFullAction = HookPreferences.NORMAL_FULL_KEEP,
                                )
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Note
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.bypassDetailNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        val currentDraft = editingRule
        if (currentDraft != null) {
            BypassRuleEditorDialog(
                initial = currentDraft,
                existingRules = rules.filter { it.id != currentDraft.id && it.enabled },
                isNew = isCreatingNewRule,
                onSave = { saved ->
                    val updated = if (isCreatingNewRule) {
                        rules + saved
                    } else {
                        rules.map { if (it.id == saved.id) saved else it }
                    }
                    persistRules(updated)
                    editingRule = null
                },
                onDelete = if (isCreatingNewRule) {
                    null
                } else {
                    {
                        persistRules(rules.filterNot { it.id == currentDraft.id })
                        editingRule = null
                    }
                },
                onDismiss = { editingRule = null },
            )
        }
    }
}

@Composable
private fun BypassRuleEditorDialog(
    initial: BypassScheduleRule,
    existingRules: List<BypassScheduleRule>,
    isNew: Boolean,
    onSave: (BypassScheduleRule) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var startMinute by remember(initial.id) { mutableIntStateOf(initial.startMinute) }
    var endMinute by remember(initial.id) { mutableIntStateOf(initial.endMinute) }
    var targetPct by remember(initial.id) { mutableIntStateOf(initial.targetPercent) }
    var resumeDelta by remember(initial.id) { mutableIntStateOf(initial.resumeDelta) }
    var mode by remember(initial.id) { mutableStateOf(initial.mode) }
    var normalFullAction by remember(initial.id) { mutableStateOf(initial.normalFullAction) }

    val sameStartEnd = startMinute == endMinute
    val conflictingRule = if (!sameStartEnd) {
        existingRules.firstOrNull { other ->
            AutoBypassChargeHook.windowsOverlap(startMinute, endMinute, other.startMinute, other.endMinute)
        }
    } else {
        null
    }
    val overnightSuffix = if (startMinute > endMinute) " (${strings.bypassScheduleOvernightTag})" else ""
    val effectiveTarget = if (mode == HookPreferences.BYPASS_MODE_NORMAL) 100 else targetPct
    val resumeAt = (effectiveTarget - resumeDelta).coerceAtLeast(15)
    val showResumeSlider = mode != HookPreferences.BYPASS_MODE_NORMAL ||
        normalFullAction != HookPreferences.NORMAL_FULL_KEEP

    val isDarkTheme = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val accentArgb = MiuixTheme.colorScheme.primary.toArgb()

    fun openTimePicker(currentMinute: Int, onPicked: (Int) -> Unit) {
        val h = (currentMinute.coerceIn(0, 1439)) / 60
        val m = (currentMinute.coerceIn(0, 1439)) % 60
        val themeRes = if (isDarkTheme) {
            R.style.Theme_OriginHooks_TimePicker_Dark
        } else {
            R.style.Theme_OriginHooks_TimePicker_Light
        }
        val dialog = TimePickerDialog(
            context,
            themeRes,
            { _, pickedH, pickedM ->
                onPicked((pickedH * 60 + pickedM).coerceIn(0, 1439))
            },
            h,
            m,
            true,
        )
        dialog.show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.setTextColor(accentArgb)
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.setTextColor(accentArgb)
    }

    OverlayDialog(
        title = if (isNew) strings.bypassScheduleNewRuleTitle else strings.bypassScheduleEditRuleTitle,
        show = true,
        onDismissRequest = onDismiss,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.bypassScheduleWindowLabel,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = "${formatMinute(startMinute)} → ${formatMinute(endMinute)}$overnightSuffix",
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TimePickTile(
                    label = strings.bypassScheduleStartLabel,
                    value = formatMinute(startMinute),
                    onClick = { openTimePicker(startMinute) { startMinute = it } },
                    modifier = Modifier.weight(1f),
                )
                TimePickTile(
                    label = strings.bypassScheduleEndLabel,
                    value = formatMinute(endMinute),
                    onClick = { openTimePicker(endMinute) { endMinute = it } },
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.bypassScheduleTapTimeHint,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (sameStartEnd) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚠ ${strings.bypassScheduleSameTimeError}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = Color(0xFFDC2626),
                )
            } else if (conflictingRule != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "⚠ ${strings.bypassScheduleOverlapWarn} ${formatMinute(conflictingRule.startMinute)}→${formatMinute(conflictingRule.endMinute)}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = Color(0xFFD97706),
                )
            }

            if (mode != HookPreferences.BYPASS_MODE_NORMAL) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = strings.bypassScheduleTargetTitle,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = "$targetPct%",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = targetPct.toFloat(),
                    onValueChange = { targetPct = it.roundToInt().coerceIn(20, 100) },
                    valueRange = 20f..100f,
                )
            }

            if (showResumeSlider) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = strings.bypassResumeTitle,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = "$resumeAt% (-$resumeDelta%)",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Slider(
                    value = resumeDelta.toFloat().coerceIn(1f, 30f),
                    onValueChange = { resumeDelta = it.roundToInt().coerceIn(1, 30) },
                    valueRange = 1f..30f,
                )
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = strings.bypassScheduleModeTitle,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(4.dp))

            BypassModeOptionRow(
                title = strings.bypassModeShortDirect,
                summary = strings.bypassModeDirectDriveDesc,
                selected = mode == HookPreferences.BYPASS_MODE_DIRECT_DRIVE,
                onClick = { mode = HookPreferences.BYPASS_MODE_DIRECT_DRIVE },
            )
            HorizontalDivider()
            BypassModeOptionRow(
                title = strings.bypassModeShortSuspend,
                summary = strings.bypassModeInputSuspendDesc,
                selected = mode == HookPreferences.BYPASS_MODE_INPUT_SUSPEND,
                onClick = { mode = HookPreferences.BYPASS_MODE_INPUT_SUSPEND },
            )
            HorizontalDivider()
            BypassModeOptionRow(
                title = strings.bypassModeShortNormal,
                summary = strings.bypassModeNormalDesc,
                selected = mode == HookPreferences.BYPASS_MODE_NORMAL,
                onClick = { mode = HookPreferences.BYPASS_MODE_NORMAL },
            )

            if (mode == HookPreferences.BYPASS_MODE_NORMAL) {
                HorizontalDivider()
                Spacer(Modifier.height(8.dp))
                NormalFullActionPicker(
                    selected = normalFullAction,
                    onSelect = { normalFullAction = it },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (onDelete != null) {
                    TextButton(
                        text = strings.bypassScheduleDeleteBtn,
                        onClick = onDelete,
                        modifier = Modifier.weight(1f),
                    )
                }
                TextButton(
                    text = strings.bypassScheduleCancelBtn,
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings.bypassScheduleSaveBtn,
                    enabled = !sameStartEnd,
                    onClick = {
                        onSave(
                            initial.copy(
                                startMinute = startMinute,
                                endMinute = endMinute,
                                targetPercent = targetPct,
                                resumeDelta = resumeDelta,
                                mode = mode,
                                normalFullAction = normalFullAction,
                            ),
                        )
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun TimePickTile(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MiuixTheme.textStyles.title4,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun NormalFullActionPicker(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val options = listOf(
        HookPreferences.NORMAL_FULL_KEEP to strings.bypassNormalFullKeep,
        HookPreferences.NORMAL_FULL_DIRECT to strings.bypassNormalFullDirect,
        HookPreferences.NORMAL_FULL_SUSPEND to strings.bypassNormalFullSuspend,
    )
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = strings.bypassNormalFullTitle,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        options.forEach { (key, label) ->
            val isSel = selected == key
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        if (isSel) {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                        } else {
                            MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f)
                        },
                    )
                    .clickable { onSelect(key) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isSel) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (isSel) {
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@Composable
private fun BypassStatusRow(
    label: String,
    value: String,
    color: Color,
) {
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
            color = color,
        )
    }
}

/**
 * Grants `system:system 0664` on `/sys/class/cms_class/disable_charge` (which already carries the
 * `debugfs_fuelsummary` SELinux label writable by `system_server`) and installs a tiny boot script
 * in `/data/adb/service.d/originhooks_direct_drive.sh` so permissions persist across soft-reboots.
 * Strictly zero recursive force-delete commands.
 */
@Composable
private fun BypassModeOptionRow(
    title: String,
    summary: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = summary,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

private fun formatMinute(minuteOfDay: Int): String = AutoBypassChargeHook.formatMinute(minuteOfDay)

private fun grantDisableChargePermissionViaSu(): BypassNodeGrantResult {
    val node = AutoBypassChargeHook.NODE_DISABLE_CHARGE
    val keepChgSoc = AutoBypassChargeHook.NODE_KEEP_CHG_SOC
    val suspendNodes = AutoBypassChargeHook.INPUT_SUSPEND_NODES.joinToString(" ")
    return runCatching {
        val script = """
            NODE='$node'
            KEEP_SOC='$keepChgSoc'
            GRANTED=0
            for N in "${'$'}NODE" "${'$'}KEEP_SOC" $suspendNodes; do
                if [ -e "${'$'}N" ]; then
                    chown system:system "${'$'}N" 2>/dev/null && chmod 0664 "${'$'}N" 2>/dev/null && GRANTED=1
                fi
            done
            if [ "${'$'}GRANTED" -eq 0 ]; then
                echo "No bypass/input_suspend node found"
                exit 2
            fi
            mkdir -p /data/adb/service.d /data/adb/modules/originhooks_bypass_perm
            cat > /data/adb/service.d/originhooks_direct_drive.sh << 'EOF'
#!/system/bin/sh
grant_nodes() {
  for N in /sys/class/cms_class/disable_charge /sys/class/cms_class/keep_chg_soc /sys/class/qcom-battery/input_suspend /sys/class/power_supply/battery/input_suspend /sys/class/cms_class/input_suspend /sys/class/power_supply/usb/input_suspend; do
    [ -e "${'$'}N" ] && chown system:system "${'$'}N" 2>/dev/null && chmod 0664 "${'$'}N" 2>/dev/null
  done
}
grant_nodes
(
  for d in 5 15 40; do
    sleep "${'$'}d"
    grant_nodes
  done
) </dev/null >/dev/null 2>&1 &
EOF
            chmod 0755 /data/adb/service.d/originhooks_direct_drive.sh
            cat > /data/adb/modules/originhooks_bypass_perm/module.prop << 'EOF'
id=originhooks_bypass_perm
name=OriginHooks Bypass Charge Permission
version=v1.1
versionCode=2
author=OriginHooks
description=Auto-grants system:system 0664 on disable_charge & keep_chg_soc on boot / TempRoot with delayed re-apply (skip_mount safe).
EOF
            : > /data/adb/modules/originhooks_bypass_perm/skip_mount
            cp /data/adb/service.d/originhooks_direct_drive.sh /data/adb/modules/originhooks_bypass_perm/service.sh
            chmod 0755 /data/adb/modules/originhooks_bypass_perm/service.sh
            echo "OK"
        """.trimIndent()
        val result = RootShellHelper.execScript(script)
        val output = result.output.trim()
        BypassNodeGrantResult(
            success = result.isSuccess,
            message = output.ifBlank { if (result.isSuccess) "OK" else "exit ${result.exitCode}" },
        )
    }.getOrElse { err ->
        BypassNodeGrantResult(success = false, message = err.message ?: "su error")
    }
}
