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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.R
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.FlashNotificationHook
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.SwitchPreference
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
    var allMode by remember {
        mutableStateOf(HookPreferences.isIslandAllMode(context, service))
    }
    var musicEnabled by remember {
        mutableStateOf(HookPreferences.isIslandMusicEnabled(context, service))
    }
    var liveEventsEnabled by remember {
        mutableStateOf(HookPreferences.isIslandLiveEventsEnabled(context, service))
    }
    var otpEnabled by remember {
        mutableStateOf(HookPreferences.isIslandOtpEnabled(context, service))
    }
    var os7SpringEnabled by remember {
        mutableStateOf(HookPreferences.isIslandOs7SpringEnabled(context, service))
    }
    var springPreset by remember {
        mutableStateOf(HookPreferences.getIslandSpringPreset(context, service))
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
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList) },
            onTogglePackage = { pkg, checked ->
                val updated = if (checked) appList + pkg else appList - pkg
                appList = updated
                HookPreferences.setIslandAppList(context, service, updated)
            },
            onBack = { showAppPicker = false },
        )
        return
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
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
                    if (!allMode) {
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
                    SimpleStatusRow(
                        label = strings.privacyStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        color = if (isFeatureEnabled) Color(0xFF2E9E5B) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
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
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = color,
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
            loadApps = { ctx -> scanAllUserAndSelectedApps(ctx, appList) },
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
): List<PickerAppItem> {
    val pm = context.packageManager
    val selfPkg = context.packageName
    val apps = runCatching { pm.getInstalledApplications(PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
    val out = ArrayList<PickerAppItem>(apps.size)
    for (app in apps) {
        val pkg = app.packageName
        if (pkg == selfPkg) continue
        val isUserOrUpdated = (app.flags and ApplicationInfo.FLAG_SYSTEM) == 0 ||
            (app.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
        val hasLaunch = pm.getLaunchIntentForPackage(pkg) != null
        val isSelected = pkg in selectedPackages
        if (!isUserOrUpdated && !hasLaunch && !isSelected) continue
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
