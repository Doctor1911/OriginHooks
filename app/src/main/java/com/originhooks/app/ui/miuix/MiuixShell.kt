package com.originhooks.app.ui.miuix

import android.annotation.SuppressLint
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.BuildConfig
import com.originhooks.app.data.ReleaseInfo
import com.originhooks.app.data.UpdateChecker
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.FeatureBadge
import com.originhooks.app.model.FeatureCategory
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksActions
import com.originhooks.app.ui.OriginHooksUiState
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController

@Composable
fun MiuixShell(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
) {
    val strings = LocalAppStrings.current
    val schemeMode = when (state.settings.themeMode) {
        ThemeMode.SYSTEM -> if (state.settings.useMonet) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
        ThemeMode.LIGHT -> if (state.settings.useMonet) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
        ThemeMode.DARK -> if (state.settings.useMonet) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
    }
    val themeController = remember(schemeMode) { ThemeController(schemeMode) }

    // Hoisted scroll & filter states so returning from any feature detail screen preserves exact position!
    val homeListState = rememberLazyListState()
    val featuresListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    var selectedFeatureFilter by rememberSaveable { mutableStateOf("ALL") }
    var collapsedCategories by remember { mutableStateOf(FeatureCategory.entries.toSet()) }
    var featureSearchOpen by rememberSaveable { mutableStateOf(false) }
    var featureSearchQuery by rememberSaveable { mutableStateOf("") }

    MiuixTheme(controller = themeController) {
        if (state.openTempRootModules) {
            TempRootModulesScreen(onBack = actions.onCloseTempRootModules)
            return@MiuixTheme
        }

        // Dedicated feature sub-screens (opened by tapping the left text area of a feature row)
        when (state.openFeatureSettingsId) {
            FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES -> {
                SmartShotSettingsScreen(
                    isLsposedActive = state.isLsposedActive,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    autoEnableOnBoot = state.autoEnableShowTouchesOnBoot,
                    onToggleAutoEnableOnBoot = actions.onToggleAutoEnableShowTouchesOnBoot,
                    onForceStop = { actions.onForceStopPackages(listOf(FeatureRegistry.PKG_VIVO_SMARTSHOT)) },
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER -> {
                TouchDotSettingsScreen(onBack = actions.onCloseFeatureSettings)
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_DISABLE_BG_NET_RESTRICT -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_DISABLE_BG_NET_RESTRICT }
                    ?.isEnabled == true
                BgNetSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_UNLOCK_CN_GMS -> {
                CnGmsSettingsScreen(onBack = actions.onCloseFeatureSettings)
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_BLOCK_VIVO_OTA -> {
                BlockOtaSettingsScreen(
                    isDaemonScopeGranted = state.isDaemonScopeGranted,
                    blockSpaceNotif = state.otaBlockSpaceNotif,
                    blockDeviceNotif = state.otaBlockDeviceNotif,
                    onToggleBlockSpaceNotif = actions.onToggleOtaBlockSpaceNotif,
                    onToggleBlockDeviceNotif = actions.onToggleOtaBlockDeviceNotif,
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_SYSTEMUI_AI_TO_HISTORY -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_SYSTEMUI_AI_TO_HISTORY }
                    ?.isEnabled == true
                AiToHistorySettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_SYSTEMUI_WIFI_FLOW -> {
                WifiFlowSettingsScreen(
                    showWifi = state.wifiFlowShowWifi,
                    showMobile = state.wifiFlowShowMobile,
                    periodMode = state.wifiFlowPeriodMode,
                    onToggleShowWifi = actions.onToggleWifiFlowShowWifi,
                    onToggleShowMobile = actions.onToggleWifiFlowShowMobile,
                    onChangePeriodMode = actions.onChangeWifiFlowPeriodMode,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF }
                    ?.isEnabled == true
                HideDevNotifSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH -> {
                CtsSettingsScreen(
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isUpslideScopeGranted = state.isUpslideScopeGranted,
                    isGoogleScopeGranted = state.isGoogleScopeGranted,
                    gestureHoldEnabled = state.ctsGestureHold,
                    cornerSwipeEnabled = state.ctsCornerSwipe,
                    powerGeminiEnabled = state.ctsPowerGemini,
                    liveTranslateEnabled = state.ctsLiveTranslate,
                    deviceSpoofEnabled = state.ctsDeviceSpoof,
                    triggerDelayMs = state.ctsTriggerDelayMs,
                    onToggleGestureHold = actions.onToggleCtsGestureHold,
                    onToggleCornerSwipe = actions.onToggleCtsCornerSwipe,
                    onTogglePowerGemini = actions.onToggleCtsPowerGemini,
                    onToggleLiveTranslate = actions.onToggleCtsLiveTranslate,
                    onToggleDeviceSpoof = actions.onToggleCtsDeviceSpoof,
                    onChangeTriggerDelayMs = actions.onChangeCtsTriggerDelayMs,
                    onTriggerCtsNow = actions.onTriggerCtsNow,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_FCM_FIX -> {
                FcmFixSettingsScreen(
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isGmsScopeGranted = state.isGmsScopeGranted,
                    allowList = state.fcmAllowList,
                    vivoBypassEnabled = state.fcmVivoBypass,
                    unfreezeEnabled = state.fcmUnfreeze,
                    keepNotifEnabled = state.fcmKeepNotif,
                    gmsFixEnabled = state.fcmGmsFix,
                    heartbeatSec = state.fcmHeartbeatSec,
                    reconnectSec = state.fcmReconnectSec,
                    onTogglePackage = actions.onToggleFcmPackage,
                    onToggleVivoBypass = actions.onToggleFcmVivoBypass,
                    onToggleUnfreeze = actions.onToggleFcmUnfreeze,
                    onToggleKeepNotif = actions.onToggleFcmKeepNotif,
                    onToggleGmsFix = actions.onToggleFcmGmsFix,
                    onChangeHeartbeatSec = actions.onChangeFcmHeartbeatSec,
                    onChangeReconnectSec = actions.onChangeFcmReconnectSec,
                    onReconnectFcmNow = actions.onReconnectFcmNow,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY }
                    ?.isEnabled == true
                ClipboardOverlaySettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER }
                    ?.isEnabled == true
                ThirdPartyLauncherSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS -> {
                DomesticPromptsSettingsScreen(
                    blockAppStoreRedirect = state.domesticBlockAppStore,
                    preferPlayStore = state.domesticPreferPlayStore,
                    skipAdbVerify = state.domesticSkipAdbVerify,
                    skipAppListWarn = state.domesticSkipAppListWarn,
                    onToggleBlockAppStoreRedirect = actions.onToggleDomesticBlockAppStore,
                    onTogglePreferPlayStore = actions.onToggleDomesticPreferPlayStore,
                    onToggleSkipAdbVerify = actions.onToggleDomesticSkipAdbVerify,
                    onToggleSkipAppListWarn = actions.onToggleDomesticSkipAppListWarn,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_COMPACT_CALL_BANNER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_COMPACT_CALL_BANNER }
                    ?.isEnabled == true
                CompactCallBannerSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    includeAllCallApps = state.callBannerAllApps,
                    onToggleIncludeAllCallApps = actions.onToggleCallBannerAllApps,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_ATOM_WORKBENCH -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ATOM_WORKBENCH }
                    ?.isEnabled == true
                WorkbenchSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    grantedScopes = state.grantedScopes,
                    showExitButton = state.wbShowExitButton,
                    onToggleShowExitButton = actions.onToggleWbShowExitButton,
                    onLaunchNow = actions.onLaunchWorkbenchNow,
                    onPinShortcut = actions.onPinWorkbenchShortcut,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE }
                    ?.isEnabled == true
                DisableFlagSecureSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    blockDetection = state.disableSecureBlockDetect,
                    onToggleBlockDetection = actions.onToggleDisableSecureBlockDetect,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT }
                    ?.isEnabled == true
                BlockSilentRebootSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isSpsScopeGranted = state.isSpsScopeGranted,
                    blockInactivity = state.silentRebootBlockInactivity,
                    onToggleBlockInactivity = actions.onToggleSilentRebootBlockInactivity,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_MULTI_FREEFORM -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_MULTI_FREEFORM }
                    ?.isEnabled == true
                MultiFreeformSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL }
                    ?.isEnabled == true
                VivoPrivacySettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK }
                    ?.isEnabled == true
                HeadsUpBlockSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT }
                    ?.isEnabled == true
                StrongAuthSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_FORCE_FREEFORM_ALL -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_FORCE_FREEFORM_ALL }
                    ?.isEnabled == true
                ForceFreeformSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_RECENTS_STEALTH -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_RECENTS_STEALTH }
                    ?.isEnabled == true
                RecentsStealthSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_ISLAND_ALL_APPS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ISLAND_ALL_APPS }
                    ?.isEnabled == true
                IslandAllAppsSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isSystemUiPluginScopeGranted = state.isSystemUiPluginScopeGranted,
                    isMusicWidgetScopeGranted = state.isMusicWidgetScopeGranted,
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_UNIVERSAL_BADGE -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_UNIVERSAL_BADGE }
                    ?.isEnabled == true
                UniversalBadgeSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_CHAT_BUBBLES -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CHAT_BUBBLES }
                    ?.isEnabled == true
                ChatBubblesSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_MULTI_AUDIO_FOCUS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_MULTI_AUDIO_FOCUS }
                    ?.isEnabled == true
                MultiAudioFocusSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_KEEP_LOCKSCREEN_NOTIF -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_KEEP_LOCKSCREEN_NOTIF }
                    ?.isEnabled == true
                KeepLockscreenNotifSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR }
                    ?.isEnabled == true
                CustomStatusBarSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_FLASH_NOTIF -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_FLASH_NOTIF }
                    ?.isEnabled == true
                FlashNotificationSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }

            FeatureRegistry.FEATURE_ROG_REALTIME_HUD -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ROG_REALTIME_HUD }
                    ?.isEnabled == true
                RogRealtimeHudSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isGameCubeScopeGranted = state.isGameCubeScopeGranted,
                    onForceStopGameCube = {
                        actions.onForceStopPackages(listOf(FeatureRegistry.PKG_VIVO_GAMECUBE))
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return@MiuixTheme
            }
        }

        val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
        val titles = listOf(strings.tabHome, strings.tabFeatures, strings.tabSettings)
        val icons = listOf(AppIcons.Home, AppIcons.Extension, AppIcons.Settings)

        Scaffold(
            topBar = {
                TopAppBar(
                    title = if (state.selectedTab == 0) strings.appName else titles[state.selectedTab],
                    actions = {
                        if (state.selectedTab == 1) {
                            IconButton(
                                onClick = {
                                    featureSearchOpen = !featureSearchOpen
                                    if (!featureSearchOpen) featureSearchQuery = ""
                                },
                            ) {
                                Icon(
                                    imageVector = if (featureSearchOpen) AppIcons.Close else AppIcons.Search,
                                    contentDescription = strings.featureSearchBtnDesc,
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        if (state.selectedTab == 0 || state.selectedTab == 1) {
                            IconButton(onClick = actions.onRefresh) {
                                Icon(
                                    imageVector = AppIcons.Refresh,
                                    contentDescription = strings.refresh,
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
            bottomBar = {
                NavigationBar {
                    titles.forEachIndexed { index, label ->
                        NavigationBarItem(
                            selected = state.selectedTab == index,
                            onClick = { actions.onSelectTab(index) },
                            icon = icons[index],
                            label = label,
                        )
                    }
                }
            },
        ) { innerPadding ->
            val listModifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection)

            when (state.selectedTab) {
                0 -> MiuixHomeTab(
                    state = state,
                    actions = actions,
                    listState = homeListState,
                    contentPadding = innerPadding,
                    modifier = listModifier,
                )
                1 -> MiuixFeaturesTab(
                    state = state,
                    actions = actions,
                    listState = featuresListState,
                    selectedFilter = selectedFeatureFilter,
                    onSelectFilter = { selectedFeatureFilter = it },
                    collapsedCategories = collapsedCategories,
                    onToggleCategoryCollapse = { cat ->
                        collapsedCategories = if (cat in collapsedCategories) {
                            collapsedCategories - cat
                        } else {
                            collapsedCategories + cat
                        }
                    },
                    searchOpen = featureSearchOpen,
                    searchQuery = featureSearchQuery,
                    onSearchQueryChange = { featureSearchQuery = it },
                    contentPadding = innerPadding,
                    modifier = listModifier,
                )
                else -> MiuixSettingsTab(
                    state = state,
                    actions = actions,
                    listState = settingsListState,
                    contentPadding = innerPadding,
                    modifier = listModifier,
                )
            }
        }
    }
}

@Composable
private fun MiuixHomeTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
    val hookedCount = state.features.count { it.isHookConfirmed }
    val enabledCount = state.features.count { it.isEnabled }
    val totalCount = state.features.size
    val isHealthy = state.isLsposedActive && hookedCount > 0

    val heroBg = when {
        isHealthy && isDark -> Color(0xFF172E22)
        isHealthy -> Color(0xFFE3F5EB)
        isDark -> Color(0xFF3E3219)
        else -> Color(0xFFFEF3C7)
    }
    val heroTitleColor = when {
        isHealthy && isDark -> Color(0xFFD6F5E3)
        isHealthy -> Color(0xFF12452B)
        isDark -> Color(0xFFF6DFB0)
        else -> Color(0xFF6B4707)
    }
    val heroBodyColor = when {
        isHealthy && isDark -> Color(0xFFA7D9BD)
        isHealthy -> Color(0xFF286344)
        isDark -> Color(0xFFD6C29A)
        else -> Color(0xFF8A5D12)
    }
    val heroRingColor = when {
        isHealthy && isDark -> Color(0xFF3CC97F).copy(alpha = 0.72f)
        isHealthy -> Color(0xFF22A05D).copy(alpha = 0.55f)
        isDark -> Color(0xFFE5B962)
        else -> Color(0xFFD99622).copy(alpha = 0.65f)
    }

    val originOsVersion = remember {
        readSystemProp("ro.vivo.os.build.display.id")
            .ifBlank {
                val osName = readSystemProp("ro.vivo.os.name")
                val osVer = readSystemProp("ro.vivo.os.version")
                listOf(osName, osVer).filter { it.isNotBlank() }.joinToString(" ")
            }
            .ifBlank { "OriginOS" }
    }
    val systemBuild = remember {
        readSystemProp("ro.build.display.id").ifBlank { Build.DISPLAY }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Hero Module Status Banner (with semi-cropped bottom-right ring emblem)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(heroBg),
            ) {
                Canvas(
                    modifier = Modifier
                        .size(116.dp)
                        .align(Alignment.BottomEnd)
                        .offset(x = 14.dp, y = 18.dp),
                ) {
                    val strokeW = 9.dp.toPx()
                    val radius = (size.minDimension - strokeW) / 2f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    drawCircle(
                        color = heroRingColor,
                        radius = radius,
                        center = center,
                        style = Stroke(width = strokeW),
                    )
                    if (isHealthy) {
                        val path = androidx.compose.ui.graphics.Path().apply {
                            moveTo(center.x - radius * 0.38f, center.y + radius * 0.02f)
                            lineTo(center.x - radius * 0.08f, center.y + radius * 0.32f)
                            lineTo(center.x + radius * 0.42f, center.y - radius * 0.26f)
                        }
                        drawPath(
                            path = path,
                            color = heroRingColor,
                            style = Stroke(
                                width = strokeW,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round,
                            ),
                        )
                    } else {
                        drawLine(
                            color = heroRingColor,
                            start = Offset(center.x, center.y - radius * 0.42f),
                            end = Offset(center.x, center.y + radius * 0.14f),
                            strokeWidth = strokeW,
                            cap = StrokeCap.Round,
                        )
                        drawCircle(
                            color = heroRingColor,
                            radius = strokeW * 0.56f,
                            center = Offset(center.x, center.y + radius * 0.42f),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 96.dp, top = 20.dp, bottom = 20.dp),
                ) {
                    Text(
                        text = if (state.isLsposedActive) {
                            strings.homeModuleEnabledTitle
                        } else {
                            strings.homeModuleDisabledTitle
                        },
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = heroTitleColor,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = String.format(strings.homeFeaturesActiveFmt, enabledCount, totalCount),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = heroBodyColor,
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = if (state.isLsposedActive) {
                            String.format(
                                strings.homeHooksReadyFmt,
                                hookedCount,
                                totalCount,
                                state.frameworkBanner.ifEmpty { "LSPosed" },
                            )
                        } else {
                            strings.statusLsposedInactiveDesc
                        },
                        style = MiuixTheme.textStyles.body2,
                        color = heroBodyColor.copy(alpha = 0.92f),
                    )
                }
            }
        }

        // 2. GitHub Update Banner (replaces Granted Scopes card — shown when a new release is on GitHub; tap to open)
        val newRelease = state.updateAvailable
        if (newRelease != null) {
            item(key = "home_github_update") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { actions.onOpenUrl(newRelease.htmlUrl) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${strings.updateAvailablePrefix} ${newRelease.tagName}",
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = strings.updateBannerTapHint,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // 3. Unified Device & System Info Icon List Card
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                ) {
                    HomeIconInfoRow(
                        icon = AppIcons.Hash,
                        title = strings.appVersionLabel,
                        subtitle = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    )
                    HomeIconInfoRow(
                        icon = AppIcons.Smartphone,
                        title = strings.deviceModelLabel,
                        subtitle = "${Build.MODEL} · ${Build.PRODUCT}",
                    )
                    HomeIconInfoRow(
                        icon = AppIcons.AndroidRobot,
                        title = strings.androidVersionLabel,
                        subtitle = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    )
                    HomeIconInfoRow(
                        icon = AppIcons.OriginRing,
                        title = strings.originOsVersionLabel,
                        subtitle = originOsVersion,
                    )
                    HomeIconInfoRow(
                        icon = AppIcons.CpuChip,
                        title = strings.systemBuildLabel,
                        subtitle = systemBuild,
                    )
                    HomeIconInfoRow(
                        icon = AppIcons.CubeBox,
                        title = strings.xposedFrameworkLabel,
                        subtitle = state.frameworkBanner.ifEmpty { strings.homeFrameworkDisconnected },
                    )
                    HomeIconInfoRow(
                        icon = AppIcons.Extension,
                        title = strings.packageNameLabel,
                        subtitle = BuildConfig.APPLICATION_ID,
                    )
                }
            }
        }

        // 4. Module Activation Guide Card
        item {
            SmallTitle(text = strings.quickGuideSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    HomeGuideStepRow(
                        stepNumber = "1",
                        title = strings.guideStep1Title,
                        description = strings.guideStep1Desc,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    HomeGuideStepRow(
                        stepNumber = "2",
                        title = strings.guideStep2Title,
                        description = strings.guideStep2Desc,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    HomeGuideStepRow(
                        stepNumber = "3",
                        title = strings.guideStep3Title,
                        description = strings.guideStep3Desc,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    HomeGuideInfoRow(
                        title = strings.guideCompatTitle,
                        description = strings.guideCompatDesc,
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateReleaseDialog(
    release: ReleaseInfo,
    onDownload: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    OverlayDialog(
        title = "${strings.updateAvailablePrefix} ${release.tagName}",
        show = true,
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = release.title,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
        )
        if (release.notes.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = release.notes.take(420),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(16.dp))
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
                text = strings.updateDownloadBtn,
                onClick = { onDownload(release.apkDownloadUrl ?: release.htmlUrl) },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun HomeGuideInfoRow(
    title: String,
    description: String,
) {
    val warnAmber = Color(0xFFD97706)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(warnAmber.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = AppIcons.Info,
                contentDescription = null,
                tint = warnAmber,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = description,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun HomeGuideStepRow(
    stepNumber: String,
    title: String,
    description: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 1.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stepNumber,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                text = description,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun HomeIconInfoRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.width(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@SuppressLint("PrivateApi")
private fun readSystemProp(key: String): String = runCatching {
    val cls = Class.forName("android.os.SystemProperties")
    val get = cls.getMethod("get", String::class.java, String::class.java)
    (get.invoke(null, key, "") as? String).orEmpty().trim()
}.getOrDefault("")

@Composable
private fun MiuixInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
        Text(text = value, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

@Composable
private fun MiuixFeaturesTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    selectedFilter: String,
    onSelectFilter: (String) -> Unit,
    collapsedCategories: Set<FeatureCategory>,
    onToggleCategoryCollapse: (FeatureCategory) -> Unit,
    searchOpen: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var infoDialogFeature by remember { mutableStateOf<FeatureRuntimeState?>(null) }
    var pendingStrongAuthEnable by remember { mutableStateOf(false) }

    val enabledTotal = remember(state.features) { state.features.count { it.isEnabled } }
    val normalizedQuery = searchQuery.trim().lowercase()
    val isFilteringSingleOrSearch = normalizedQuery.isNotEmpty() || selectedFilter != "ALL"

    val filteredFeatures = remember(state.features, selectedFilter, normalizedQuery, strings) {
        state.features.filter { item ->
            val passFilter = when (selectedFilter) {
                "ALL" -> true
                "ENABLED" -> item.isEnabled
                else -> item.feature.category.name == selectedFilter
            }
            val passQuery = normalizedQuery.isEmpty() ||
                item.feature.titleProvider(strings).lowercase().contains(normalizedQuery) ||
                item.feature.targetPackage.lowercase().contains(normalizedQuery) ||
                item.feature.descriptionProvider(strings).lowercase().contains(normalizedQuery)
            passFilter && passQuery
        }
    }

    val groupedFeatures = remember(filteredFeatures) {
        FeatureCategory.entries.mapNotNull { cat ->
            val items = filteredFeatures.filter { it.feature.category == cat }
            if (items.isEmpty()) null else cat to items
        }
    }

    val filterChips = listOf(
        "ALL" to "${strings.filterAll} (${state.features.size})",
        "ENABLED" to "${strings.filterEnabled} ($enabledTotal)",
        FeatureCategory.UI_STATUSBAR.name to strings.catUiStatusBar,
        FeatureCategory.SYSTEM_NETWORK.name to strings.catSystemNetwork,
        FeatureCategory.CN_RESTRICTIONS.name to strings.catCnRestrictions,
        FeatureCategory.GESTURES_AI.name to strings.catGesturesAi,
    )

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Optional collapsible search bar (toggled from TopAppBar search icon)
        if (searchOpen) {
            item(key = "feature_search_bar") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MiuixTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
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
                                    text = strings.featureSearchHint,
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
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
                                    .clickable { onSearchQueryChange("") }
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
                }
            }
        }

        // 1-row horizontal filter chips
        item(key = "feature_filter_chips") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filterChips.forEach { (key, label) ->
                    val selected = selectedFilter == key
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (selected) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.surfaceContainerHigh
                                },
                            )
                            .clickable { onSelectFilter(key) }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = label,
                            style = MiuixTheme.textStyles.footnote1,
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

        if (groupedFeatures.isEmpty()) {
            item(key = "feature_empty") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.featureNoMatch,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        } else {
            groupedFeatures.forEach { (category, items) ->
                val isCollapsed = !isFilteringSingleOrSearch && (category in collapsedCategories)
                val catEnabledCount = items.count { it.isEnabled }
                val catTitle = when (category) {
                    FeatureCategory.UI_STATUSBAR -> strings.catUiStatusBar
                    FeatureCategory.SYSTEM_NETWORK -> strings.catSystemNetwork
                    FeatureCategory.CN_RESTRICTIONS -> strings.catCnRestrictions
                    FeatureCategory.GESTURES_AI -> strings.catGesturesAi
                }

                item(key = "cat_${category.name}") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        // Collapsible Category Header
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleCategoryCollapse(category) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = catTitle,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            ) {
                                Text(
                                    text = "$catEnabledCount/${items.size}",
                                    style = MiuixTheme.textStyles.footnote2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            if (!isFilteringSingleOrSearch) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (isCollapsed) AppIcons.ChevronRight else AppIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        if (!isCollapsed) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            items.forEachIndexed { idx, item ->
                                SplitFeatureRow(
                                    item = item,
                                    showBadge = item.feature.badge != FeatureBadge.NONE &&
                                        item.feature.id !in state.seenBadgeFeatureIds,
                                    onOpenSettings = {
                                        if (item.feature.hasSettings) {
                                            actions.onOpenFeatureSettings(item.feature.id)
                                        }
                                    },
                                    onOpenInfo = { infoDialogFeature = item },
                                    onToggle = { checked ->
                                        if (checked && item.feature.id == FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT) {
                                            pendingStrongAuthEnable = true
                                        } else {
                                            actions.onToggleFeature(item.feature.id, checked)
                                        }
                                    },
                                )
                                if (idx < items.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        item(key = "feature_footer") {
            Text(
                text = strings.futureExtensibleNote,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
    }

    val activeInfo = infoDialogFeature
    if (activeInfo != null) {
        val confirmedGreen = Color(0xFF2E9E5B)
        val warnAmber = Color(0xFFD97706)
        val hookStatusLine = when {
            activeInfo.isHookConfirmed ->
                "${strings.hookStatusConfirmedPrefix} • ${activeInfo.feature.targetPackage}"
            !state.isLsposedActive ->
                strings.hookStatusNeedLsposed
            else ->
                "${strings.hookStatusMissingScopePrefix} ${activeInfo.feature.targetPackage}"
        }
        OverlayDialog(
            title = activeInfo.feature.titleProvider(strings),
            show = true,
            onDismissRequest = { infoDialogFeature = null },
        ) {
            if (activeInfo.feature.requiresLsposed) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            (if (activeInfo.isHookConfirmed) confirmedGreen else warnAmber).copy(alpha = 0.12f),
                        )
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(if (activeInfo.isHookConfirmed) confirmedGreen else warnAmber),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = hookStatusLine,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = if (activeInfo.isHookConfirmed) confirmedGreen else warnAmber,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            Text(
                text = activeInfo.feature.descriptionProvider(strings),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            if (activeInfo.feature.requiresLsposed) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = activeInfo.feature.lsposedInstructionProvider(strings),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(16.dp))
            TextButton(
                text = strings.done,
                onClick = { infoDialogFeature = null },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    StrongAuthWarningDialog(
        show = pendingStrongAuthEnable,
        onDismiss = { pendingStrongAuthEnable = false },
        onConfirm = {
            pendingStrongAuthEnable = false
            actions.onToggleFeature(FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT, true)
        },
    )
}

/**
 * Clean split horizontal row:
 * - Left area: Title only (tappable to open feature settings if hasSettings == true)
 * - Info icon button: amber when missing LSPosed scope, normal when ready; opens details + live hook status
 * - Subtle vertical divider
 * - Right area: Dedicated Switch (strictly disabled until scope is granted in LSPosed)
 */
@Composable
private fun SplitFeatureRow(
    item: FeatureRuntimeState,
    showBadge: Boolean,
    onOpenSettings: () -> Unit,
    onOpenInfo: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val strings = LocalAppStrings.current
    val warnAmber = Color(0xFFD97706)
    val needsAttention = item.feature.requiresLsposed && !item.isHookConfirmed

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left clickable zone (opens feature settings when available)
        Row(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (item.feature.hasSettings) {
                        Modifier.clickable(onClick = onOpenSettings)
                    } else {
                        Modifier
                    },
                )
                .padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = item.feature.titleProvider(strings),
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (showBadge) {
                Spacer(Modifier.width(6.dp))
                val isNew = item.feature.badge == FeatureBadge.NEW
                val badgeColor = if (isNew) MiuixTheme.colorScheme.primary else Color(0xFFD97706)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(badgeColor.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        text = if (isNew) strings.badgeNew else strings.badgeFix,
                        style = MiuixTheme.textStyles.footnote2,
                        fontWeight = FontWeight.Bold,
                        color = badgeColor,
                    )
                }
            }
        }

        // Info icon button: amber warning tint when scope is not granted in LSPosed, normal tint when ready
        IconButton(
            onClick = onOpenInfo,
            modifier = Modifier.padding(end = 4.dp),
        ) {
            Icon(
                imageVector = AppIcons.Info,
                contentDescription = strings.featureInfoBtnDesc,
                tint = if (needsAttention) warnAmber else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(20.dp),
            )
        }

        // Clean vertical split divider between text/info zone and toggle switch
        Box(
            modifier = Modifier
                .padding(vertical = 14.dp)
                .width(1.dp)
                .fillMaxHeight()
                .background(MiuixTheme.colorScheme.outline.copy(alpha = 0.35f)),
        )

        // Right independent toggle zone
        Box(
            modifier = Modifier
                .padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Switch(
                checked = item.isEnabled,
                onCheckedChange = { checked ->
                    if (item.isHookConfirmed) onToggle(checked)
                },
                enabled = item.isHookConfirmed,
            )
        }
    }
}

@Composable
private fun MiuixSettingsTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var showUpdateDialog by remember { mutableStateOf(false) }
    val themeOptions = listOf(strings.themeSystem, strings.themeLight, strings.themeDark)
    val languageOptions = listOf(
        strings.languageSystem,
        strings.languageVi,
        strings.languageEn,
        strings.languageRu,
        strings.languageZh,
    )

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 12.dp,
            bottom = contentPadding.calculateBottomPadding() + 20.dp,
            start = 12.dp,
            end = 12.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            SmallTitle(text = strings.appearanceSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = strings.themeModeTitle,
                    items = themeOptions,
                    selectedIndex = when (state.settings.themeMode) {
                        ThemeMode.SYSTEM -> 0
                        ThemeMode.LIGHT -> 1
                        ThemeMode.DARK -> 2
                    },
                    onSelectedIndexChange = { idx ->
                        val mode = when (idx) {
                            1 -> ThemeMode.LIGHT
                            2 -> ThemeMode.DARK
                            else -> ThemeMode.SYSTEM
                        }
                        actions.onChangeThemeMode(mode)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = strings.monetTitle,
                    summary = strings.monetDesc,
                    checked = state.settings.useMonet,
                    onCheckedChange = actions.onChangeUseMonet,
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
                            text = strings.uiScaleTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${state.settings.uiScalePercent}%",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                            if (state.settings.uiScalePercent != 100) {
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = strings.uiScaleReset,
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                        .clickable { actions.onChangeUiScalePercent(100) }
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = strings.uiScaleDesc,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(10.dp))
                    Slider(
                        value = state.settings.uiScalePercent.toFloat().coerceIn(75f, 125f),
                        onValueChange = { raw ->
                            val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(75, 125)
                            if (snapped != state.settings.uiScalePercent) {
                                actions.onChangeUiScalePercent(snapped)
                            }
                        },
                        valueRange = 75f..125f,
                    )
                }
            }
        }

        item {
            SmallTitle(text = strings.backupRestoreSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                AppPickerEntryRow(
                    title = strings.backupExportTitle,
                    summary = strings.backupExportDesc,
                    valueText = strings.backupExportBtn,
                    onClick = actions.onRequestBackupExport,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AppPickerEntryRow(
                    title = strings.backupImportTitle,
                    summary = strings.backupImportDesc,
                    valueText = strings.backupImportBtn,
                    onClick = actions.onRequestBackupImport,
                )
            }
        }

        item {
            SmallTitle(text = strings.tempRootSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                AppPickerEntryRow(
                    title = strings.tempRootEntryTitle,
                    summary = strings.tempRootEntryDesc,
                    valueText = "/data/adb/modules",
                    onClick = actions.onOpenTempRootModules,
                )
            }
        }

        item {
            SmallTitle(text = strings.languageSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = strings.languageTitle,
                    items = languageOptions,
                    selectedIndex = when (state.settings.language) {
                        AppLanguage.SYSTEM -> 0
                        AppLanguage.VI -> 1
                        AppLanguage.EN -> 2
                        AppLanguage.RU -> 3
                        AppLanguage.ZH -> 4
                    },
                    onSelectedIndexChange = { idx ->
                        val lang = when (idx) {
                            1 -> AppLanguage.VI
                            2 -> AppLanguage.EN
                            3 -> AppLanguage.RU
                            4 -> AppLanguage.ZH
                            else -> AppLanguage.SYSTEM
                        }
                        actions.onChangeLanguage(lang)
                    },
                )
            }
        }

        item {
            SmallTitle(text = strings.authorSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixInfoRow(strings.authorLabel, "Đoctor")
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                MiuixInfoRow(strings.telegramLabel, "@The_Doctor_N")
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AppPickerEntryRow(
                    title = strings.githubRepoLabel,
                    summary = UpdateChecker.REPO_URL,
                    valueText = "GitHub",
                    onClick = { actions.onOpenUrl(UpdateChecker.REPO_URL) },
                )
            }
        }

        item {
            SmallTitle(text = strings.aboutSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixInfoRow(strings.versionTitle, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = strings.autoUpdateCheckTitle,
                    summary = strings.autoUpdateCheckDesc,
                    checked = state.settings.autoCheckUpdate,
                    onCheckedChange = actions.onChangeAutoCheckUpdate,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                AppPickerEntryRow(
                    title = strings.updateCheckTitle,
                    summary = state.updateStatusMessage ?: strings.updateCheckDesc,
                    valueText = when {
                        state.isCheckingUpdate -> strings.updateCheckingShort
                        state.updateAvailable != null -> state.updateAvailable.tagName
                        else -> null
                    },
                    onClick = {
                        if (state.updateAvailable != null) {
                            showUpdateDialog = true
                        } else {
                            actions.onCheckUpdates()
                        }
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                BasicComponent {
                    Text(strings.modularTitle, style = MiuixTheme.textStyles.headline1, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(2.dp))
                    Text(strings.modularDesc, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                }
            }
        }

        item {
            SmallTitle(text = strings.creditsSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                BasicComponent {
                    Text(
                        text = strings.creditsIntro,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = strings.creditsList,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }

    val rel = state.updateAvailable
    if (showUpdateDialog && rel != null) {
        UpdateReleaseDialog(
            release = rel,
            onDownload = { url ->
                showUpdateDialog = false
                actions.onOpenUrl(url)
            },
            onDismiss = { showUpdateDialog = false },
        )
    }

    val restorePreview = state.pendingRestorePreview
    if (restorePreview != null) {
        val dateText = remember(restorePreview.exportedAtMs) {
            if (restorePreview.exportedAtMs > 0L) {
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(restorePreview.exportedAtMs))
            } else {
                "—"
            }
        }
        OverlayDialog(
            title = strings.backupConfirmTitle,
            show = true,
            onDismissRequest = actions.onDismissBackupRestore,
        ) {
            Text(
                text = strings.backupConfirmBodyPrefix,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = "• OriginHooks v${restorePreview.appVersionName}\n• $dateText\n• Hooks: ${restorePreview.hookCount}  •  UI: ${restorePreview.uiCount}",
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TextButton(
                    text = strings.cancel,
                    onClick = actions.onDismissBackupRestore,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings.backupConfirmBtn,
                    onClick = actions.onConfirmBackupRestore,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
