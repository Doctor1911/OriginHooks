package com.originhooks.app.ui.miuix

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.R
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.MusicWaveTuning
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.FlashNotificationHook
import java.util.Locale
import kotlinx.coroutines.delay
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
import kotlin.math.roundToInt

/**
 * Mandatory 10-second countdown safety warning dialog for StrongAuth Password Timeout feature.
 * User MUST tick "I have read and agree" AND wait 10 seconds while the OK button stays dimmed.
 */
@Composable
fun StrongAuthWarningDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (!show) return
    val strings = LocalAppStrings.current
    var agreed by remember(show) { mutableStateOf(false) }
    var remainingSec by remember(show) { mutableIntStateOf(10) }

    LaunchedEffect(show) {
        remainingSec = 10
        while (remainingSec > 0) {
            delay(1_000L)
            remainingSec--
        }
    }

    val canConfirm = agreed && remainingSec == 0
    val warnRed = Color(0xFFDC2626)

    OverlayDialog(
        title = strings.strongAuthWarnTitle,
        show = true,
        onDismissRequest = onDismiss,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(warnRed.copy(alpha = 0.10f))
                .border(1.dp, warnRed.copy(alpha = 0.28f), RoundedCornerShape(12.dp))
                .padding(12.dp),
        ) {
            Text(
                text = strings.strongAuthWarnBody,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .clickable { agreed = !agreed }
                .padding(vertical = 8.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(
                        if (agreed) MiuixTheme.colorScheme.primary else Color.Transparent,
                    )
                    .border(
                        width = 1.5.dp,
                        color = if (agreed) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline,
                        shape = RoundedCornerShape(6.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (agreed) {
                    Icon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = strings.strongAuthWarnCheckbox,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = strings.cancel,
                onClick = onDismiss,
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = if (remainingSec > 0) "${strings.strongAuthWarnOk} (${remainingSec}s)" else strings.strongAuthWarnOk,
                onClick = { if (canConfirm) onConfirm() },
                enabled = canConfirm,
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier
                    .weight(1f)
                    .alpha(if (canConfirm) 1f else 0.45f),
            )
        }
    }
}

@Composable
fun StrongAuthSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showRebootDialog by remember { mutableStateOf(false) }
    var showWarnDialog by remember { mutableStateOf(false) }
    var disableTimeout by remember {
        mutableStateOf(HookPreferences.isStrongAuthDisableTimeout(context, service))
    }
    var customDays by remember {
        mutableIntStateOf(HookPreferences.getStrongAuthDays(context, service))
    }
    var biometricIdle by remember {
        mutableStateOf(HookPreferences.isStrongAuthBiometricIdle(context, service))
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.strongAuthEditorTitle,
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
                        color = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = strings.bgNetScopeLabel,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.strongAuthConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.strongAuthDisableTitle,
                        summary = strings.strongAuthDisableDesc,
                        checked = disableTimeout,
                        onCheckedChange = { checked ->
                            if (checked) {
                                showWarnDialog = true
                            } else {
                                disableTimeout = false
                                HookPreferences.setStrongAuthDisableTimeout(context, service, false)
                            }
                        },
                    )
                    if (!disableTimeout) {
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
                                    text = strings.strongAuthDaysTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$customDays ${strings.strongAuthDaysUnit}",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.strongAuthDaysDesc,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Slider(
                                value = customDays.toFloat().coerceIn(1f, 365f),
                                onValueChange = { raw ->
                                    val snapped = raw.roundToInt().coerceIn(1, 365)
                                    if (snapped != customDays) {
                                        customDays = snapped
                                        HookPreferences.setStrongAuthDays(context, service, snapped)
                                    }
                                },
                                valueRange = 1f..365f,
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.strongAuthBioIdleTitle,
                        summary = strings.strongAuthBioIdleDesc,
                        checked = biometricIdle,
                        onCheckedChange = { checked ->
                            biometricIdle = checked
                            HookPreferences.setStrongAuthBiometricIdle(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.strongAuthDetailNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }

        StrongAuthWarningDialog(
            show = showWarnDialog,
            onDismiss = { showWarnDialog = false },
            onConfirm = {
                showWarnDialog = false
                disableTimeout = true
                HookPreferences.setStrongAuthAckAccepted(context, true)
                HookPreferences.setStrongAuthDisableTimeout(context, service, true)
            },
        )
        SoftRebootJokeDialog(
            show = showRebootDialog,
            onDismiss = { showRebootDialog = false },
        )
    }
}

@Composable
fun ForceFreeformSettingsScreen(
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
        mutableStateOf(HookPreferences.isForceFreeformAllApps(context, service))
    }
    var selectedPackages by remember {
        mutableStateOf(HookPreferences.getForceFreeformPackages(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.forceFreeformAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = selectedPackages,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, selectedPackages) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) selectedPackages + pkg else selectedPackages - pkg
                selectedPackages = updated
                HookPreferences.setForceFreeformPackages(context, service, updated)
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
                title = strings.forceFreeformEditorTitle,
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
                        title = strings.forceFreeformAllTitle,
                        summary = strings.forceFreeformAllDesc,
                        checked = allApps,
                        onCheckedChange = { checked ->
                            allApps = checked
                            HookPreferences.setForceFreeformAllApps(context, service, checked)
                        },
                    )
                    if (!allApps) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.forceFreeformAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${selectedPackages.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.forceFreeformDetailNote,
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
fun RecentsStealthSettingsScreen(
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
    var hiddenList by remember {
        mutableStateOf(HookPreferences.getRecentsStealthHideList(context, service))
    }
    var protectKill by remember {
        mutableStateOf(HookPreferences.isRecentsStealthProtectKill(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.recentsStealthAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = hiddenList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, hiddenList) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) hiddenList + pkg else hiddenList - pkg
                hiddenList = updated
                HookPreferences.setRecentsStealthHideList(context, service, updated)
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
                title = strings.recentsStealthEditorTitle,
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
                SmallTitle(text = strings.recentsStealthConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    AppPickerEntryRow(
                        title = strings.recentsStealthAppsTitle,
                        summary = strings.appPickerTapToManage,
                        valueText = "${hiddenList.size} ${strings.fcmSelectedSuffix}",
                        onClick = { showAppPicker = true },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.recentsStealthProtectTitle,
                        summary = strings.recentsStealthProtectDesc,
                        checked = protectKill,
                        onCheckedChange = { checked ->
                            protectKill = checked
                            HookPreferences.setRecentsStealthProtectKill(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.recentsStealthDetailNote,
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
fun IslandAllAppsSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    isSystemUiPluginScopeGranted: Boolean,
    isMusicWidgetScopeGranted: Boolean,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showAppPicker by remember { mutableStateOf(false) }
    var showMusicBlacklistPicker by remember { mutableStateOf(false) }
    var showDownloadBlacklistPicker by remember { mutableStateOf(false) }
    var showExpandAppsPicker by remember { mutableStateOf(false) }
    var allMode by remember {
        mutableStateOf(HookPreferences.isIslandAllMode(context, service))
    }
    var systemAppsEnabled by remember {
        mutableStateOf(HookPreferences.isIslandSystemAppsEnabled(context, service))
    }
    var musicEnabled by remember {
        mutableStateOf(HookPreferences.isIslandMusicEnabled(context, service))
    }
    var musicLockscreen by remember {
        mutableStateOf(HookPreferences.isIslandMusicLockscreenEnabled(context, service))
    }
    var musicBlacklist by remember {
        mutableStateOf(HookPreferences.getIslandMusicBlacklist(context, service))
    }
    var visualizerEnabled by remember {
        mutableStateOf(HookPreferences.isMusicIslandVisualizerEnabled(context, service))
    }
    var showVisualizerSettings by remember { mutableStateOf(false) }
    var playPanelEnabled by remember {
        mutableStateOf(HookPreferences.isIslandMusicPlayPanelEnabled(context, service))
    }
    var liveEventsEnabled by remember {
        mutableStateOf(HookPreferences.isIslandLiveEventsEnabled(context, service))
    }
    var downloadsEnabled by remember {
        mutableStateOf(HookPreferences.isIslandDownloadsEnabled(context, service))
    }
    var downloadPercentOutside by remember {
        mutableStateOf(HookPreferences.isIslandDownloadPercentOutside(context, service))
    }
    var downloadExitAnim by remember {
        mutableStateOf(HookPreferences.isIslandDownloadExitAnim(context, service))
    }
    var downloadBlacklist by remember {
        mutableStateOf(HookPreferences.getIslandDownloadBlacklist(context, service))
    }
    var timersEnabled by remember {
        mutableStateOf(HookPreferences.isIslandTimersEnabled(context, service))
    }
    var timerStyle by remember {
        mutableStateOf(HookPreferences.getIslandTimerStyle(context, service))
    }
    var recordingEnabled by remember {
        mutableStateOf(HookPreferences.isIslandRecordingEnabled(context, service))
    }
    var callsEnabled by remember {
        mutableStateOf(HookPreferences.isIslandCallsEnabled(context, service))
    }
    var taxiEnabled by remember {
        mutableStateOf(HookPreferences.isIslandTaxiEnabled(context, service))
    }
    var otpEnabled by remember {
        mutableStateOf(HookPreferences.isIslandOtpEnabled(context, service))
    }
    var expandAllApps by remember {
        mutableStateOf(HookPreferences.isIslandExpandAllApps(context, service))
    }
    var expandApps by remember {
        mutableStateOf(HookPreferences.getIslandExpandApps(context, service))
    }
    var os7SpringEnabled by remember {
        mutableStateOf(HookPreferences.isIslandOs7SpringEnabled(context, service))
    }
    var contentSwitchAnimEnabled by remember {
        mutableStateOf(HookPreferences.isIslandContentSwitchAnimEnabled(context, service))
    }
    var springPreset by remember {
        mutableStateOf(HookPreferences.getIslandSpringPreset(context, service))
    }
    var springSpeedPct by remember {
        mutableIntStateOf(HookPreferences.getIslandSpringSpeed(context, service))
    }
    var springBouncePct by remember {
        mutableIntStateOf(HookPreferences.getIslandSpringBounce(context, service))
    }
    var swipeSwitchEnabled by remember {
        mutableStateOf(HookPreferences.isIslandSwipeSwitchEnabled(context, service))
    }
    var swipeSensitivityPct by remember {
        mutableIntStateOf(HookPreferences.getIslandSwipeSensitivity(context, service))
    }
    var appList by remember {
        mutableStateOf(HookPreferences.getIslandAppList(context, service))
    }
    var durationSec by remember {
        mutableIntStateOf(HookPreferences.getIslandDurationSec(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.islandAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = appList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList, includeSelf = true, includeExtraSystem = true) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setIslandAppList(context, service, updated)
            },
            onBack = { showAppPicker = false },
        )
        return
    }

    if (showMusicBlacklistPicker) {
        MultiAppPickerSubScreen(
            title = strings.islandMusicBlacklistTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = musicBlacklist,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, musicBlacklist, includeSelf = false) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) musicBlacklist + pkg else musicBlacklist - pkg
                musicBlacklist = updated
                HookPreferences.setIslandMusicBlacklist(context, service, updated)
            },
            onBack = { showMusicBlacklistPicker = false },
        )
        return
    }

    if (showDownloadBlacklistPicker) {
        MultiAppPickerSubScreen(
            title = strings.islandDownloadBlacklistTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = downloadBlacklist,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, downloadBlacklist, includeSelf = false) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) downloadBlacklist + pkg else downloadBlacklist - pkg
                downloadBlacklist = updated
                HookPreferences.setIslandDownloadBlacklist(context, service, updated)
            },
            onBack = { showDownloadBlacklistPicker = false },
        )
        return
    }

    if (showExpandAppsPicker) {
        MultiAppPickerSubScreen(
            title = strings.islandExpandAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = expandApps,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, expandApps, includeSelf = true, includeExtraSystem = true) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) expandApps + pkg else expandApps - pkg
                expandApps = updated
                HookPreferences.setIslandExpandApps(context, service, updated)
            },
            onBack = { showExpandAppsPicker = false },
        )
        return
    }

    if (showVisualizerSettings) {
        MusicVisualizerSettingsSubScreen(
            onBack = {
                visualizerEnabled = HookPreferences.isMusicIslandVisualizerEnabled(context, service)
                showVisualizerSettings = false
            },
        )
        return
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.islandEditorTitle,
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
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.actionForceStopSystemUi,
                    onClick = {
                        onForceStop(
                            listOf(
                                FeatureRegistry.PKG_SYSTEMUI,
                                FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                                FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
                            ),
                        )
                    },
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
                    SimpleStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_SYSTEMUI,
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN,
                        value = if (isSystemUiPluginScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiPluginScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_VIVO_MUSIC_WIDGET,
                        value = if (isMusicWidgetScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isMusicWidgetScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            item {
                SmallTitle(text = strings.islandConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.islandAllModeTitle,
                        summary = strings.islandAllModeDesc,
                        checked = allMode,
                        onCheckedChange = { checked ->
                            allMode = checked
                            HookPreferences.setIslandAllMode(context, service, checked)
                        },
                    )
                    if (allMode) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandSystemAppsTitle,
                            summary = strings.islandSystemAppsDesc,
                            checked = systemAppsEnabled,
                            onCheckedChange = { checked ->
                                systemAppsEnabled = checked
                                HookPreferences.setIslandSystemAppsEnabled(context, service, checked)
                            },
                        )
                    } else {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.islandAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${appList.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.islandMusicTitle,
                        summary = strings.islandMusicDesc,
                        checked = musicEnabled,
                        onCheckedChange = { checked ->
                            musicEnabled = checked
                            HookPreferences.setIslandMusicEnabled(context, service, checked)
                        },
                    )
                    if (musicEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandMusicLockscreenTitle,
                            summary = strings.islandMusicLockscreenDesc,
                            checked = musicLockscreen,
                            onCheckedChange = { checked ->
                                musicLockscreen = checked
                                HookPreferences.setIslandMusicLockscreenEnabled(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.islandMusicBlacklistTitle,
                            summary = strings.islandMusicBlacklistDesc,
                            valueText = "${musicBlacklist.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showMusicBlacklistPicker = true },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { showVisualizerSettings = true }
                                .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = strings.featMusicIslandVisualizerTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = strings.featMusicIslandVisualizerDesc,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Box(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Switch(
                                checked = visualizerEnabled,
                                onCheckedChange = { checked ->
                                    visualizerEnabled = checked
                                    HookPreferences.setFeatureEnabled(
                                        context,
                                        service,
                                        FeatureRegistry.FEATURE_MUSIC_ISLAND_VISUALIZER,
                                        checked,
                                    )
                                },
                            )
                        }
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.featIslandPlayPanelTitle,
                        summary = strings.featIslandPlayPanelDesc,
                        checked = playPanelEnabled,
                        onCheckedChange = { checked ->
                            playPanelEnabled = checked
                            HookPreferences.setFeatureEnabled(
                                context,
                                service,
                                FeatureRegistry.FEATURE_ISLAND_MUSIC_PLAY_PANEL,
                                checked,
                            )
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.islandLiveEventsTitle,
                        summary = strings.islandLiveEventsDesc,
                        checked = liveEventsEnabled,
                        onCheckedChange = { checked ->
                            liveEventsEnabled = checked
                            HookPreferences.setIslandLiveEventsEnabled(context, service, checked)
                        },
                    )
                    if (liveEventsEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandDownloadsTitle,
                            summary = strings.islandDownloadsDesc,
                            checked = downloadsEnabled,
                            onCheckedChange = { checked ->
                                downloadsEnabled = checked
                                HookPreferences.setIslandDownloadsEnabled(context, service, checked)
                            },
                        )
                        if (downloadsEnabled) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SwitchPreference(
                                title = strings.islandDownloadPercentOutsideTitle,
                                summary = strings.islandDownloadPercentOutsideDesc,
                                checked = downloadPercentOutside,
                                onCheckedChange = { checked ->
                                    downloadPercentOutside = checked
                                    HookPreferences.setIslandDownloadPercentOutside(context, service, checked)
                                },
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            SwitchPreference(
                                title = strings.islandDownloadExitAnimTitle,
                                summary = strings.islandDownloadExitAnimDesc,
                                checked = downloadExitAnim,
                                onCheckedChange = { checked ->
                                    downloadExitAnim = checked
                                    HookPreferences.setIslandDownloadExitAnim(context, service, checked)
                                },
                            )
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            AppPickerEntryRow(
                                title = strings.islandDownloadBlacklistTitle,
                                summary = strings.islandDownloadBlacklistDesc,
                                valueText = "${downloadBlacklist.size} ${strings.fcmSelectedSuffix}",
                                onClick = { showDownloadBlacklistPicker = true },
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandTimersTitle,
                            summary = strings.islandTimersDesc,
                            checked = timersEnabled,
                            onCheckedChange = { checked ->
                                timersEnabled = checked
                                HookPreferences.setIslandTimersEnabled(context, service, checked)
                            },
                        )
                        if (timersEnabled) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                            ) {
                                Text(
                                    text = strings.islandTimerStyleTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.islandTimerStyleDesc,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    val timerStyles = listOf(
                                        HookPreferences.ISLAND_TIMER_STYLE_SMOOTH to strings.islandTimerStyleSmooth,
                                        HookPreferences.ISLAND_TIMER_STYLE_CLASSIC to strings.islandTimerStyleClassic,
                                    )
                                    for ((key, label) in timerStyles) {
                                        val selected = timerStyle == key
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(
                                                    if (selected) {
                                                        MiuixTheme.colorScheme.primary
                                                    } else {
                                                        MiuixTheme.colorScheme.surfaceVariant
                                                    },
                                                )
                                                .clickable {
                                                    timerStyle = key
                                                    HookPreferences.setIslandTimerStyle(context, service, key)
                                                }
                                                .padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = label,
                                                style = MiuixTheme.textStyles.body2,
                                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                color = if (selected) {
                                                    MiuixTheme.colorScheme.onPrimary
                                                } else {
                                                    MiuixTheme.colorScheme.onSurface
                                                },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandRecordingTitle,
                            summary = strings.islandRecordingDesc,
                            checked = recordingEnabled,
                            onCheckedChange = { checked ->
                                recordingEnabled = checked
                                HookPreferences.setIslandRecordingEnabled(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandCallsTitle,
                            summary = strings.islandCallsDesc,
                            checked = callsEnabled,
                            onCheckedChange = { checked ->
                                callsEnabled = checked
                                HookPreferences.setIslandCallsEnabled(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.islandTaxiTitle,
                            summary = strings.islandTaxiDesc,
                            checked = taxiEnabled,
                            onCheckedChange = { checked ->
                                taxiEnabled = checked
                                HookPreferences.setIslandTaxiEnabled(context, service, checked)
                            },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.islandOtpTitle,
                        summary = strings.islandOtpDesc,
                        checked = otpEnabled,
                        onCheckedChange = { checked ->
                            otpEnabled = checked
                            HookPreferences.setIslandOtpEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.islandExpandAllTitle,
                        summary = strings.islandExpandAllDesc,
                        checked = expandAllApps,
                        onCheckedChange = { checked ->
                            expandAllApps = checked
                            HookPreferences.setIslandExpandAllApps(context, service, checked)
                        },
                    )
                    if (!expandAllApps) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.islandExpandAppsTitle,
                            summary = strings.islandExpandAppsDesc,
                            valueText = "${expandApps.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showExpandAppsPicker = true },
                        )
                    }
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
                                text = strings.islandDurationTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${durationSec}s",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Slider(
                            value = durationSec.toFloat().coerceIn(3f, 30f),
                            onValueChange = { raw ->
                                val snapped = raw.roundToInt().coerceIn(3, 30)
                                if (snapped != durationSec) {
                                    durationSec = snapped
                                    HookPreferences.setIslandDurationSec(context, service, snapped)
                                }
                            },
                            valueRange = 3f..30f,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.islandSpringSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.islandOs7SpringTitle,
                        summary = strings.islandOs7SpringDesc,
                        checked = os7SpringEnabled,
                        onCheckedChange = { checked ->
                            os7SpringEnabled = checked
                            HookPreferences.setIslandOs7SpringEnabled(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.islandContentSwitchAnimTitle,
                        summary = strings.islandContentSwitchAnimDesc,
                        checked = contentSwitchAnimEnabled,
                        onCheckedChange = { checked ->
                            contentSwitchAnimEnabled = checked
                            HookPreferences.setIslandContentSwitchAnimEnabled(context, service, checked)
                        },
                    )
                    if (os7SpringEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val presets = listOf(
                                HookPreferences.ISLAND_SPRING_OS7 to strings.islandSpringPresetOs7,
                                HookPreferences.ISLAND_SPRING_SNAPPY to strings.islandSpringPresetSnappy,
                                HookPreferences.ISLAND_SPRING_ELASTIC to strings.islandSpringPresetElastic,
                            )
                            for ((key, label) in presets) {
                                val selected = springPreset == key
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            if (selected) {
                                                MiuixTheme.colorScheme.primary
                                            } else {
                                                MiuixTheme.colorScheme.surfaceVariant
                                            },
                                        )
                                        .clickable {
                                            springPreset = key
                                            HookPreferences.setIslandSpringPreset(context, service, key)
                                        }
                                        .padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = label,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MiuixTheme.colorScheme.onPrimary
                                        } else {
                                            MiuixTheme.colorScheme.onSurface
                                        },
                                    )
                                }
                            }
                        }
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
                                    text = strings.islandSpringSpeedTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${springSpeedPct}%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Slider(
                                value = springSpeedPct.toFloat().coerceIn(60f, 160f),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(60, 160)
                                    if (snapped != springSpeedPct) {
                                        springSpeedPct = snapped
                                        HookPreferences.setIslandSpringSpeed(context, service, snapped)
                                    }
                                },
                                valueRange = 60f..160f,
                            )
                        }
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
                                    text = strings.islandSpringBounceTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${springBouncePct}%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Slider(
                                value = springBouncePct.toFloat().coerceIn(50f, 160f),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(50, 160)
                                    if (snapped != springBouncePct) {
                                        springBouncePct = snapped
                                        HookPreferences.setIslandSpringBounce(context, service, snapped)
                                    }
                                },
                                valueRange = 50f..160f,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.islandGestureSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.islandSwipeSwitchTitle,
                        summary = strings.islandSwipeSwitchDesc,
                        checked = swipeSwitchEnabled,
                        onCheckedChange = { checked ->
                            swipeSwitchEnabled = checked
                            HookPreferences.setIslandSwipeSwitchEnabled(context, service, checked)
                        },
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
                                text = strings.islandSwipeSensitivityTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${swipeSensitivityPct}%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.islandSwipeSensitivityDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Slider(
                            value = swipeSensitivityPct.toFloat().coerceIn(50f, 200f),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(50, 200)
                                if (snapped != swipeSensitivityPct) {
                                    swipeSensitivityPct = snapped
                                    HookPreferences.setIslandSwipeSensitivity(context, service, snapped)
                                }
                            },
                            valueRange = 50f..200f,
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.islandDetailNote,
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
private fun MusicVisualizerSettingsSubScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var enabled by remember {
        mutableStateOf(HookPreferences.isMusicIslandVisualizerEnabled(context, service))
    }
    var waveBarCount by remember {
        mutableIntStateOf(HookPreferences.getMusicIslandVisualizerBarCount(context, service))
    }
    var waveFreqs by remember {
        mutableStateOf(HookPreferences.getMusicIslandVisualizerFrequencies(context, service))
    }
    var waveColorHex by remember {
        mutableStateOf(HookPreferences.getMusicIslandVisualizerColor(context, service))
    }
    var waveStyle by remember {
        mutableIntStateOf(HookPreferences.getMusicIslandVisualizerStyle(context, service))
    }
    var waveSensitivity by remember {
        mutableIntStateOf(HookPreferences.getMusicIslandVisualizerSensitivity(context, service))
    }
    var waveDelayMs by remember {
        mutableIntStateOf(HookPreferences.getMusicIslandVisualizerDelayMs(context, service))
    }
    var waveExactMode by remember {
        mutableStateOf(HookPreferences.isMusicIslandVisualizerExactMode(context, service))
    }
    var waveBandwidth by remember {
        mutableIntStateOf(HookPreferences.getMusicIslandVisualizerBandwidth(context, service))
    }
    var editingWaveBar by remember { mutableIntStateOf(-1) }
    var showColorPicker by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.musicWaveSettingsTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featMusicIslandVisualizerTitle,
                        summary = strings.featMusicIslandVisualizerDesc,
                        checked = enabled,
                        onCheckedChange = { checked ->
                            enabled = checked
                            HookPreferences.setFeatureEnabled(
                                context,
                                service,
                                FeatureRegistry.FEATURE_MUSIC_ISLAND_VISUALIZER,
                                checked,
                            )
                            if (!checked) {
                                editingWaveBar = -1
                                showColorPicker = false
                            }
                        },
                    )
                    if (enabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = strings.musicWaveSettingsDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.musicWaveBarsTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = waveBarCount.toString(),
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.musicWaveBarsDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Slider(
                                value = waveBarCount.toFloat(),
                                onValueChange = { raw ->
                                    val snapped = raw.roundToInt().coerceIn(
                                        MusicWaveTuning.MIN_BARS,
                                        MusicWaveTuning.MAX_BARS,
                                    )
                                    if (snapped != waveBarCount) {
                                        waveBarCount = snapped
                                        HookPreferences.setMusicIslandVisualizerBarCount(
                                            context,
                                            service,
                                            snapped,
                                        )
                                        waveFreqs = HookPreferences.getMusicIslandVisualizerFrequencies(
                                            context,
                                            service,
                                        )
                                        if (editingWaveBar >= snapped) editingWaveBar = -1
                                    }
                                },
                                valueRange = MusicWaveTuning.MIN_BARS.toFloat()..
                                    MusicWaveTuning.MAX_BARS.toFloat(),
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = strings.musicWaveStyleTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.musicWaveStyleDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val styles = listOf(
                                    MusicWaveTuning.STYLE_BARS to strings.musicWaveStyleBars,
                                    MusicWaveTuning.STYLE_LINE to strings.musicWaveStyleLine,
                                    MusicWaveTuning.STYLE_CIRCLE to strings.musicWaveStyleCircle,
                                    MusicWaveTuning.STYLE_DOTS to strings.musicWaveStyleDots,
                                )
                                for ((style, label) in styles) {
                                    WaveStyleChip(
                                        label = label,
                                        selected = waveStyle == style,
                                        modifier = Modifier.weight(1f),
                                        onClick = {
                                            if (waveStyle != style) {
                                                waveStyle = style
                                                HookPreferences.setMusicIslandVisualizerStyle(
                                                    context,
                                                    service,
                                                    style,
                                                )
                                            }
                                        },
                                    )
                                }
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                    text = strings.musicWaveSensitivityTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${waveSensitivity}%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.musicWaveSensitivityDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Slider(
                                value = waveSensitivity.toFloat().coerceIn(
                                    MusicWaveTuning.MIN_SENSITIVITY_PCT.toFloat(),
                                    MusicWaveTuning.MAX_SENSITIVITY_PCT.toFloat(),
                                ),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(
                                        MusicWaveTuning.MIN_SENSITIVITY_PCT,
                                        MusicWaveTuning.MAX_SENSITIVITY_PCT,
                                    )
                                    if (snapped != waveSensitivity) {
                                        waveSensitivity = snapped
                                        HookPreferences.setMusicIslandVisualizerSensitivity(
                                            context,
                                            service,
                                            snapped,
                                        )
                                    }
                                },
                                valueRange = MusicWaveTuning.MIN_SENSITIVITY_PCT.toFloat()..
                                    MusicWaveTuning.MAX_SENSITIVITY_PCT.toFloat(),
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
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
                                    text = strings.musicWaveDelayTitle,
                                    style = MiuixTheme.textStyles.body1,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${waveDelayMs} ms",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.musicWaveDelayDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(8.dp))
                            Slider(
                                value = waveDelayMs.toFloat().coerceIn(
                                    MusicWaveTuning.MIN_DELAY_MS.toFloat(),
                                    MusicWaveTuning.MAX_DELAY_MS.toFloat(),
                                ),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 10f).roundToInt() * 10).coerceIn(
                                        MusicWaveTuning.MIN_DELAY_MS,
                                        MusicWaveTuning.MAX_DELAY_MS,
                                    )
                                    if (snapped != waveDelayMs) {
                                        waveDelayMs = snapped
                                        HookPreferences.setMusicIslandVisualizerDelayMs(
                                            context,
                                            service,
                                            snapped,
                                        )
                                    }
                                },
                                valueRange = MusicWaveTuning.MIN_DELAY_MS.toFloat()..MusicWaveTuning.MAX_DELAY_MS.toFloat(),
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.musicWaveExactModeTitle,
                            summary = strings.musicWaveExactModeDesc,
                            checked = waveExactMode,
                            onCheckedChange = { checked ->
                                waveExactMode = checked
                                HookPreferences.setMusicIslandVisualizerExactMode(
                                    context,
                                    service,
                                    checked,
                                )
                            },
                        )
                        if (waveExactMode) {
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
                                        text = strings.musicWaveBandwidthTitle,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        text = "${waveBandwidth}%",
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.primary,
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = strings.musicWaveBandwidthDesc,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Spacer(Modifier.height(8.dp))
                                Slider(
                                    value = waveBandwidth.toFloat().coerceIn(0f, 50f),
                                    onValueChange = { raw ->
                                        val snapped = raw.roundToInt().coerceIn(0, 50)
                                        if (snapped != waveBandwidth) {
                                            waveBandwidth = snapped
                                            HookPreferences.setMusicIslandVisualizerBandwidth(
                                                context,
                                                service,
                                                snapped,
                                            )
                                        }
                                    },
                                    valueRange = 0f..50f,
                                )
                            }
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 12.dp),
                        ) {
                            Text(
                                text = strings.musicWaveFrequenciesTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.musicWaveFrequenciesDesc,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        val waveEdges = if (waveExactMode) {
                            MusicWaveTuning.narrowBandEdges(waveFreqs.toIntArray(), waveBandwidth)
                        } else {
                            MusicWaveTuning.bandEdges(waveFreqs.toIntArray())
                        }
                        waveFreqs.forEachIndexed { index, freqHz ->
                            val edge = waveEdges.getOrNull(index)
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            AppPickerEntryRow(
                                title = String.format(Locale.getDefault(), strings.musicWaveBarLabelFmt, index + 1),
                                summary = if (edge != null) {
                                    String.format(
                                        Locale.getDefault(),
                                        strings.musicWaveBandSummaryFmt,
                                        edge[0].roundToInt(),
                                        edge[1].roundToInt(),
                                    )
                                } else {
                                    ""
                                },
                                valueText = String.format(Locale.getDefault(), strings.musicWaveFreqValueFmt, freqHz),
                                onClick = { editingWaveBar = index },
                            )
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.musicWaveColorTitle,
                            summary = strings.musicWaveColorDesc,
                            valueText = waveColorHex.ifEmpty { strings.musicWaveColorAuto },
                            onClick = { showColorPicker = true },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.musicWaveResetTitle,
                            summary = strings.musicWaveResetDesc,
                            valueText = null,
                            onClick = {
                                HookPreferences.resetMusicIslandVisualizerFrequencies(context, service)
                                waveFreqs = HookPreferences.getMusicIslandVisualizerFrequencies(context, service)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = strings.musicWaveDetailNote,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }
        }
    }

    val editWaveIndex = editingWaveBar
    if (editWaveIndex >= 0 && editWaveIndex < waveFreqs.size) {
        var freqInput by remember(editWaveIndex, waveFreqs.getOrNull(editWaveIndex)) {
            mutableStateOf(waveFreqs.getOrNull(editWaveIndex)?.toString().orEmpty())
        }
        val parsedFreq = freqInput.trim().toIntOrNull()
            ?.takeIf { it in MusicWaveTuning.MIN_FREQ_HZ..MusicWaveTuning.MAX_FREQ_HZ }
        Dialog(
            onDismissRequest = { editingWaveBar = -1 },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                cornerRadius = 22.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                ) {
                    Text(
                        text = String.format(
                            Locale.getDefault(),
                            strings.musicWaveFreqDialogTitleFmt,
                            editWaveIndex + 1,
                        ),
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = strings.musicWaveFrequenciesDesc,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(12.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        if (freqInput.isEmpty()) {
                            Text(
                                text = strings.musicWaveFreqDialogHint,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        BasicTextField(
                            value = freqInput,
                            onValueChange = { v ->
                                if (v.length <= 5 && v.all { it.isDigit() }) freqInput = v
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = MiuixTheme.textStyles.body2.copy(
                                color = MiuixTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (parsedFreq != null) {
                        val previewFreqs = waveFreqs.toMutableList().also { it[editWaveIndex] = parsedFreq }
                        val previewEdges = if (waveExactMode) {
                            MusicWaveTuning.narrowBandEdges(previewFreqs.toIntArray(), waveBandwidth)
                        } else {
                            MusicWaveTuning.bandEdges(previewFreqs.toIntArray())
                        }
                        val previewEdge = previewEdges.getOrNull(editWaveIndex)
                        if (previewEdge != null) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = String.format(
                                    Locale.getDefault(),
                                    strings.musicWaveBandSummaryFmt,
                                    previewEdge[0].roundToInt(),
                                    previewEdge[1].roundToInt(),
                                ),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    ) {
                        TextButton(
                            text = strings.cancel,
                            onClick = { editingWaveBar = -1 },
                        )
                        TextButton(
                            text = strings.musicWaveFreqApply,
                            enabled = parsedFreq != null,
                            onClick = {
                                if (parsedFreq != null) {
                                    val updated = waveFreqs.toMutableList().also { it[editWaveIndex] = parsedFreq }
                                    waveFreqs = updated
                                    HookPreferences.setMusicIslandVisualizerFrequencies(context, service, updated)
                                    editingWaveBar = -1
                                }
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                        )
                    }
                }
            }
        }
    }

    if (showColorPicker) {
        HsvColorPickerDialog(
            title = strings.musicWaveColorPickerTitle,
            initialHex = waveColorHex.ifEmpty { "#38BDF8" },
            opacityLabel = strings.musicWaveColorOpacity,
            autoLabel = strings.musicWaveColorAuto,
            cancelLabel = strings.cancel,
            confirmLabel = strings.musicWaveFreqApply,
            onSelectAuto = {
                waveColorHex = ""
                HookPreferences.setMusicIslandVisualizerColor(context, service, "")
                showColorPicker = false
            },
            onDismiss = { showColorPicker = false },
            onConfirm = { pickedHex ->
                val clean = HookPreferences.normalizeColorHex(pickedHex)
                waveColorHex = clean
                HookPreferences.setMusicIslandVisualizerColor(context, service, clean)
                showColorPicker = false
            },
        )
    }
}

@Composable
private fun WaveStyleChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.surfaceVariant,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.onPrimary
            else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
fun UniversalBadgeSettingsScreen(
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
        mutableStateOf(HookPreferences.isBadgeAllApps(context, service))
    }
    var appList by remember {
        mutableStateOf(HookPreferences.getBadgeAppList(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.badgeAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = appList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setBadgeAppList(context, service, updated)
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
                title = strings.badgeEditorTitle,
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
                SmallTitle(text = strings.badgeConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.badgeAllAppsTitle,
                        summary = strings.badgeAllAppsDesc,
                        checked = allApps,
                        onCheckedChange = { checked ->
                            allApps = checked
                            HookPreferences.setBadgeAllApps(context, service, checked)
                        },
                    )
                    if (!allApps) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.badgeAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${appList.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.badgeDetailNote,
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
fun ChatBubblesSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    isSystemUiScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showAppPicker by remember { mutableStateOf(false) }
    var mode by remember {
        mutableStateOf(HookPreferences.getBubbleMode(context, service))
    }
    var appList by remember {
        mutableStateOf(HookPreferences.getBubbleAppList(context, service))
    }
    var noAutoPopup by remember {
        mutableStateOf(HookPreferences.isBubbleNoAutoPopup(context, service))
    }
    var keepHunIcon by remember {
        mutableStateOf(HookPreferences.isBubbleKeepHunIcon(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.bubbleAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = appList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setBubbleAppList(context, service, updated)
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
                title = strings.bubbleEditorTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.privacyStateLabel,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_SYSTEM,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_SYSTEMUI,
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            item {
                SmallTitle(text = strings.bubbleModeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BubbleModeOptionRow(
                        title = strings.bubbleModeOffTitle,
                        summary = strings.bubbleModeOffDesc,
                        selected = mode == HookPreferences.BUBBLE_MODE_OFF,
                        onClick = {
                            mode = HookPreferences.BUBBLE_MODE_OFF
                            HookPreferences.setBubbleMode(context, service, HookPreferences.BUBBLE_MODE_OFF)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BubbleModeOptionRow(
                        title = strings.bubbleModeOnTitle,
                        summary = strings.bubbleModeOnDesc,
                        selected = mode == HookPreferences.BUBBLE_MODE_ON,
                        onClick = {
                            mode = HookPreferences.BUBBLE_MODE_ON
                            HookPreferences.setBubbleMode(context, service, HookPreferences.BUBBLE_MODE_ON)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BubbleModeOptionRow(
                        title = strings.bubbleModePerAppTitle,
                        summary = strings.bubbleModePerAppDesc,
                        selected = mode == HookPreferences.BUBBLE_MODE_PER_APP,
                        onClick = {
                            mode = HookPreferences.BUBBLE_MODE_PER_APP
                            HookPreferences.setBubbleMode(context, service, HookPreferences.BUBBLE_MODE_PER_APP)
                        },
                    )
                    if (mode == HookPreferences.BUBBLE_MODE_PER_APP) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.bubbleAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${appList.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                }
            }

            if (mode != HookPreferences.BUBBLE_MODE_OFF) {
                item {
                    SmallTitle(text = strings.bubbleFixSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = strings.bubbleNoAutoPopupTitle,
                            summary = strings.bubbleNoAutoPopupDesc,
                            checked = noAutoPopup,
                            onCheckedChange = { checked ->
                                noAutoPopup = checked
                                HookPreferences.setBubbleNoAutoPopup(context, service, checked)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.bubbleKeepHunIconTitle,
                            summary = strings.bubbleKeepHunIconDesc,
                            checked = keepHunIcon,
                            onCheckedChange = { checked ->
                                keepHunIcon = checked
                                HookPreferences.setBubbleKeepHunIcon(context, service, checked)
                            },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.bubbleDetailNote,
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
fun HideDeviceAdminsSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var showAppPicker by remember { mutableStateOf(false) }
    var appList by remember {
        mutableStateOf(HookPreferences.getHideDeviceAdminsAppList(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.hideDeviceAdminsAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = appList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setHideDeviceAdminsAppList(context, service, updated)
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
                title = strings.hideDeviceAdminsEditorTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.privacyStateLabel,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_SYSTEM,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            item {
                SmallTitle(text = strings.hideDeviceAdminsAppsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    AppPickerEntryRow(
                        title = strings.hideDeviceAdminsAppsTitle,
                        summary = strings.hideDeviceAdminsAppsDesc,
                        valueText = "${appList.size} ${strings.fcmSelectedSuffix}",
                        onClick = { showAppPicker = true },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.hideDeviceAdminsNote,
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
private fun BubbleModeOptionRow(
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
        Spacer(Modifier.width(12.dp))
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(RoundedCornerShape(11.dp))
                .border(
                    width = 2.dp,
                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline,
                    shape = RoundedCornerShape(11.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(MiuixTheme.colorScheme.primary),
                )
            }
        }
    }
}

@Composable
internal fun SimpleStatusRow(label: String, value: String, color: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body1,
            color = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = color,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
        )
    }
}

@Composable
fun MultiAudioFocusSettingsScreen(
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
        mutableStateOf(HookPreferences.isMultiAudioAllApps(context, service))
    }
    var appList by remember {
        mutableStateOf(HookPreferences.getMultiAudioAppList(context, service))
    }
    var pauseOnCallOrAlarm by remember {
        mutableStateOf(HookPreferences.isMultiAudioPauseCallAlarm(context, service))
    }
    var noDuck by remember {
        mutableStateOf(HookPreferences.isMultiAudioNoDuck(context, service))
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.multiAudioAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = appList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setMultiAudioAppList(context, service, updated)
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
                title = strings.multiAudioEditorTitle,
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
                SmallTitle(text = strings.multiAudioConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.multiAudioAllAppsTitle,
                        summary = strings.multiAudioAllAppsDesc,
                        checked = allApps,
                        onCheckedChange = { checked ->
                            allApps = checked
                            HookPreferences.setMultiAudioAllApps(context, service, checked)
                        },
                    )
                    if (!allApps) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.multiAudioAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${appList.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.multiAudioPauseCallTitle,
                        summary = strings.multiAudioPauseCallDesc,
                        checked = pauseOnCallOrAlarm,
                        onCheckedChange = { checked ->
                            pauseOnCallOrAlarm = checked
                            HookPreferences.setMultiAudioPauseCallAlarm(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.multiAudioNoDuckTitle,
                        summary = strings.multiAudioNoDuckDesc,
                        checked = noDuck,
                        onCheckedChange = { checked ->
                            noDuck = checked
                            HookPreferences.setMultiAudioNoDuck(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.multiAudioDetailNote,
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
fun KeepLockscreenNotifSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var foldIntoBubble by remember {
        mutableStateOf(HookPreferences.isLockNotifFoldBubble(context, service))
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.keepLockNotifEditorTitle,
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
                        label = FeatureRegistry.PKG_SYSTEMUI,
                        value = if (isSystemUiScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemUiScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                }
            }

            item {
                SmallTitle(text = strings.keepLockNotifConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.keepLockNotifFoldBubbleTitle,
                        summary = strings.keepLockNotifFoldBubbleDesc,
                        checked = foldIntoBubble,
                        onCheckedChange = { checked ->
                            foldIntoBubble = checked
                            HookPreferences.setLockNotifFoldBubble(context, service, checked)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.keepLockNotifDetailNote,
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
fun FlashNotificationSettingsScreen(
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
        mutableStateOf(HookPreferences.isFlashNotifAllApps(context, service))
    }
    var appList by remember {
        mutableStateOf(HookPreferences.getFlashNotifAppList(context, service))
    }
    var screenOffOnly by remember {
        mutableStateOf(HookPreferences.isFlashNotifScreenOffOnly(context, service))
    }
    var respectDnd by remember {
        mutableStateOf(HookPreferences.isFlashNotifRespectDnd(context, service))
    }
    var blinkCount by remember {
        mutableIntStateOf(HookPreferences.getFlashNotifBlinkCount(context, service))
    }
    var blinkMs by remember {
        mutableIntStateOf(HookPreferences.getFlashNotifBlinkMs(context, service))
    }
    var testCountdownSec by remember { mutableIntStateOf(0) }

    fun triggerSystemTestNotification() {
        if (testCountdownSec > 0) {
            FlashTestNotifScheduler.cancel()
            testCountdownSec = 0
            return
        }
        val appCtx = context.applicationContext
        val notifTitle = strings.flashNotifTestSystemNotifTitle
        val notifBody = strings.flashNotifTestSystemNotifBody
        val sentMsg = strings.flashNotifTestSystemSent
        if (screenOffOnly) {
            testCountdownSec = 5
            Toast.makeText(context, strings.flashNotifTestSystemScheduled, Toast.LENGTH_LONG).show()
            FlashTestNotifScheduler.schedule(delayMs = 5_000L) {
                postFlashTestSystemNotification(appCtx, notifTitle, notifBody)
            }
        } else {
            postFlashTestSystemNotification(appCtx, notifTitle, notifBody)
            Toast.makeText(context, sentMsg, Toast.LENGTH_SHORT).show()
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            triggerSystemTestNotification()
        } else {
            Toast.makeText(context, strings.flashNotifTestSystemPermDenied, Toast.LENGTH_LONG).show()
        }
    }

    LaunchedEffect(testCountdownSec) {
        if (testCountdownSec > 0) {
            delay(1_000L)
            testCountdownSec -= 1
        }
    }

    if (showAppPicker) {
        MultiAppPickerSubScreen(
            title = strings.flashNotifAppsTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = appList,
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList, includeSelf = true) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setFlashNotifAppList(context, service, updated)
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
                title = strings.flashNotifEditorTitle,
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
                SmallTitle(text = strings.flashNotifConfigSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.flashNotifAllAppsTitle,
                        summary = strings.flashNotifAllAppsDesc,
                        checked = allApps,
                        onCheckedChange = { checked ->
                            allApps = checked
                            HookPreferences.setFlashNotifAllApps(context, service, checked)
                        },
                    )
                    if (!allApps) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = strings.flashNotifAppsTitle,
                            summary = strings.appPickerTapToManage,
                            valueText = "${appList.size} ${strings.fcmSelectedSuffix}",
                            onClick = { showAppPicker = true },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.flashNotifScreenOffTitle,
                        summary = strings.flashNotifScreenOffDesc,
                        checked = screenOffOnly,
                        onCheckedChange = { checked ->
                            screenOffOnly = checked
                            HookPreferences.setFlashNotifScreenOffOnly(context, service, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SwitchPreference(
                        title = strings.flashNotifDndTitle,
                        summary = strings.flashNotifDndDesc,
                        checked = respectDnd,
                        onCheckedChange = { checked ->
                            respectDnd = checked
                            HookPreferences.setFlashNotifRespectDnd(context, service, checked)
                        },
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
                                text = strings.flashNotifCountTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "$blinkCount ${strings.flashNotifCountUnit}",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = blinkCount.toFloat(),
                            onValueChange = { raw ->
                                val next = raw.roundToInt().coerceIn(1, 6)
                                if (next != blinkCount) {
                                    blinkCount = next
                                    HookPreferences.setFlashNotifBlinkCount(context, service, next)
                                }
                            },
                            valueRange = 1f..6f,
                            steps = 4,
                        )
                    }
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
                                text = strings.flashNotifSpeedTitle,
                                style = MiuixTheme.textStyles.body1,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${blinkMs} ms",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Slider(
                            value = blinkMs.toFloat(),
                            onValueChange = { raw ->
                                val next = ((raw / 50f).roundToInt() * 50).coerceIn(100, 500)
                                if (next != blinkMs) {
                                    blinkMs = next
                                    HookPreferences.setFlashNotifBlinkMs(context, service, next)
                                }
                            },
                            valueRange = 100f..500f,
                            steps = 7,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        TextButton(
                            text = strings.flashNotifTestBtn,
                            onClick = {
                                val ok = HookPreferences.requestTestFlashNotification(service)
                                Toast.makeText(
                                    context,
                                    if (ok) strings.flashNotifTestSent else strings.flashNotifTestNoScope,
                                    Toast.LENGTH_SHORT,
                                ).show()
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(
                            text = if (testCountdownSec > 0) {
                                String.format(strings.flashNotifTestSystemCountdownBtn, testCountdownSec)
                            } else {
                                strings.flashNotifTestSystemBtn
                            },
                            onClick = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (!granted) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        return@TextButton
                                    }
                                }
                                triggerSystemTestNotification()
                            },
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
                            text = strings.flashNotifDetailNote,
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

internal fun scanAllUserAndSelectedApps(
    context: Context,
    selectedPackages: Set<String>,
    includeSelf: Boolean = false,
    includeExtraSystem: Boolean = false,
): List<PickerAppItem> {
    val pm = context.packageManager
    val selfPkg = context.packageName
    val apps = runCatching { pm.getInstalledApplications(PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
    val out = ArrayList<PickerAppItem>(apps.size)
    val extraSystemPkgs = if (includeExtraSystem) {
        setOf(
            "com.vivo.smartshot",
            "com.android.bbksoundrecorder",
            "com.vivo.soundrecorder",
            "com.android.bluetooth",
            "com.android.providers.downloads",
            "com.android.mms",
            "com.android.BBKClock",
        )
    } else {
        emptySet()
    }
    for (app in apps) {
        val pkg = app.packageName
        if (!includeSelf && pkg == selfPkg) continue
        val isUserOrUpdated = (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val hasLaunch = pm.getLaunchIntentForPackage(pkg) != null
        val isSelected = pkg in selectedPackages
        if (!isUserOrUpdated && !hasLaunch && !isSelected && pkg !in extraSystemPkgs) continue
        val label = runCatching { pm.getApplicationLabel(app).toString() }
            .getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
        out.add(
            PickerAppItem(
                packageName = pkg,
                label = label,
                isSystem = !isUserOrUpdated,
            ),
        )
    }
    return out
}

private object FlashTestNotifScheduler {
    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null

    fun schedule(delayMs: Long, action: () -> Unit) {
        cancel()
        val r = Runnable {
            pending = null
            action()
        }
        pending = r
        handler.postDelayed(r, delayMs)
    }

    fun cancel() {
        pending?.let { handler.removeCallbacks(it) }
        pending = null
    }
}

private var lastFlashTestNotifId = 30900

private fun postFlashTestSystemNotification(
    context: Context,
    title: String,
    body: String,
) {
    runCatching {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channelId = "originhooks_flash_test"
        val channel = NotificationChannel(
            channelId,
            title,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            enableVibration(true)
            enableLights(true)
        }
        nm.createNotificationChannel(channel)

        // Cancel previous test notification and use a fresh ID so Android never treats it as a silent update
        nm.cancel(FlashNotificationHook.TEST_NOTIF_TAG, lastFlashTestNotifId)
        val nextId = if (lastFlashTestNotifId >= 30999) 30900 else lastFlashTestNotifId + 1
        lastFlashTestNotifId = nextId

        val notification = Notification.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setWhen(System.currentTimeMillis())
            .build()

        nm.notify(FlashNotificationHook.TEST_NOTIF_TAG, nextId, notification)
    }
}
