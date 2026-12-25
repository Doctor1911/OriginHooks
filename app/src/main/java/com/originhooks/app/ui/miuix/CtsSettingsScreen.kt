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
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun CtsSettingsScreen(
    isSystemScopeGranted: Boolean,
    isSystemUiScopeGranted: Boolean,
    isUpslideScopeGranted: Boolean,
    isGoogleScopeGranted: Boolean,
    gestureHoldEnabled: Boolean,
    cornerSwipeEnabled: Boolean,
    powerGeminiEnabled: Boolean,
    liveTranslateEnabled: Boolean,
    deviceSpoofEnabled: Boolean,
    triggerDelayMs: Int,
    onToggleGestureHold: (Boolean) -> Unit,
    onToggleCornerSwipe: (Boolean) -> Unit,
    onTogglePowerGemini: (Boolean) -> Unit,
    onToggleLiveTranslate: (Boolean) -> Unit,
    onToggleDeviceSpoof: (Boolean) -> Unit,
    onChangeTriggerDelayMs: (Int) -> Unit,
    onTriggerCtsNow: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    var showRebootDialog by remember { mutableStateOf(false) }
    var overlayOpacity by remember {
        mutableStateOf(HookPreferences.getCtsOverlayOpacity(context, service))
    }
    var assistantRecovery by remember {
        mutableStateOf(HookPreferences.isCtsAssistantRecovery(context, service))
    }
    var voiceMatchUnlock by remember {
        mutableStateOf(HookPreferences.isCtsVoiceMatchUnlock(context, service))
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.ctsEditorTitle,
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
                SmallTitle(text = strings.ctsGestureSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.ctsGestureHoldTitle,
                        summary = strings.ctsGestureHoldDesc,
                        checked = gestureHoldEnabled,
                        onCheckedChange = onToggleGestureHold,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ctsCornerSwipeTitle,
                        summary = strings.ctsCornerSwipeDesc,
                        checked = cornerSwipeEnabled,
                        onCheckedChange = onToggleCornerSwipe,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ctsPowerGeminiTitle,
                        summary = strings.ctsPowerGeminiDesc,
                        checked = powerGeminiEnabled,
                        onCheckedChange = onTogglePowerGemini,
                    )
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
                                text = strings.ctsDelayTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$triggerDelayMs ms",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.ctsDelayDesc,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Slider(
                            value = triggerDelayMs.toFloat().coerceIn(0f, 1000f),
                            onValueChange = { raw ->
                                val snapped = ((raw / 50f).roundToInt() * 50).coerceIn(0, 1000)
                                if (snapped != triggerDelayMs) {
                                    onChangeTriggerDelayMs(snapped)
                                }
                            },
                            valueRange = 0f..1000f,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.ctsGoogleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.ctsLiveTranslateTitle,
                        summary = strings.ctsLiveTranslateDesc,
                        checked = liveTranslateEnabled,
                        onCheckedChange = onToggleLiveTranslate,
                    )
                    if (liveTranslateEnabled) {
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
                                    text = strings.ctsOverlayOpacityTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$overlayOpacity%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.ctsOverlayOpacityDesc,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Slider(
                                value = overlayOpacity.toFloat().coerceIn(50f, 100f),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(50, 100)
                                    if (snapped != overlayOpacity) {
                                        overlayOpacity = snapped
                                        HookPreferences.setCtsOverlayOpacity(context, service, snapped)
                                    }
                                },
                                valueRange = 50f..100f,
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ctsAssistantRecoveryTitle,
                        summary = strings.ctsAssistantRecoveryDesc,
                        checked = assistantRecovery,
                        onCheckedChange = { checked ->
                            assistantRecovery = checked
                            HookPreferences.setCtsAssistantRecovery(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ctsVoiceMatchUnlockTitle,
                        summary = strings.ctsVoiceMatchUnlockDesc,
                        checked = voiceMatchUnlock,
                        onCheckedChange = { checked ->
                            voiceMatchUnlock = checked
                            HookPreferences.setCtsVoiceMatchUnlock(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.ctsDeviceSpoofTitle,
                        summary = strings.ctsDeviceSpoofDesc,
                        checked = deviceSpoofEnabled,
                        onCheckedChange = onToggleDeviceSpoof,
                    )
                }
            }

            item {
                SmallTitle(text = strings.ctsScopeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    CtsScopeRow(FeatureRegistry.PKG_SYSTEM, isSystemScopeGranted, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CtsScopeRow(FeatureRegistry.PKG_SYSTEMUI, isSystemUiScopeGranted, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CtsScopeRow(FeatureRegistry.PKG_VIVO_UPSLIDE, isUpslideScopeGranted, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    CtsScopeRow(FeatureRegistry.PKG_GOOGLE_APP, isGoogleScopeGranted, strings.ctsScopeOk, strings.bgNetScopeMissing)
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = strings.ctsTestTriggerBtn,
                            onClick = onTriggerCtsNow,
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
                            text = strings.ctsDetailNote,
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
private fun CtsScopeRow(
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
