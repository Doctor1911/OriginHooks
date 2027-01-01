package com.originhooks.app.ui.miuix

import android.annotation.SuppressLint
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.BuildConfig
import com.originhooks.app.data.DevTestFilter
import com.originhooks.app.data.DevTestRecord
import com.originhooks.app.data.DevTestStore
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.ReleaseInfo
import com.originhooks.app.data.UpdateChecker
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureBadge
import com.originhooks.app.model.FeatureCategory
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.FeatureUnavailableReason
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.model.UpdateChannel
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.DevTestItemActionStrip
import com.originhooks.app.ui.DevTestNoteDialog
import com.originhooks.app.ui.DevTestSummaryBar
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksActions
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.VietnameseStrings
import com.originhooks.app.ui.WelcomeOnboardingScreen
import com.originhooks.app.ui.filterDevTestItems
import com.originhooks.app.ui.games.MiniGamesHubScreen
import com.originhooks.app.ui.home.COMPANION_ALREADY_FULL_WINDOW_MS
import com.originhooks.app.ui.home.CompanionEventBus
import com.originhooks.app.ui.home.FloatingCompanionPetOverlay
import com.originhooks.app.ui.home.HOME_IMPACT_STATS_ROUTE
import com.originhooks.app.ui.home.HOME_SETUP_CARD_ROUTE
import com.originhooks.app.ui.home.HomeLiveDashboardCard
import com.originhooks.app.ui.home.ImpactStatsScreen
import com.originhooks.app.ui.home.SetupCardScreen
import com.originhooks.app.ui.home.rememberImpactSnapshot
import com.originhooks.app.ui.home.rememberLiveDeviceTelemetry
import com.originhooks.app.ui.material.MaterialMainShell
import com.originhooks.app.ui.perf.PerfBenchmarkSettingsScreen
import com.originhooks.app.ui.theme.AppBackgroundLayer
import com.originhooks.app.ui.theme.AppThemeWrapper
import com.originhooks.app.ui.theme.HomeCardStickerLayer
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalHasCustomBackground
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.MediaSurfaceLayer
import com.originhooks.app.ui.theme.originTopBarGradientBrush
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownDefaults
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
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
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun MiuixShell(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current

    // Hoisted scroll & filter states so returning from any feature detail screen preserves exact position!
    val homeListState = rememberLazyListState()
    val featuresListState = rememberLazyListState()
    val featuresGridState = rememberLazyGridState()
    val categoryListStates = remember { mutableMapOf<FeatureCategory, LazyListState>() }
    val extrasListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    var showWelcome by rememberSaveable { mutableStateOf(HookPreferences.shouldShowWelcome(context)) }
    var isWelcomeReplay by rememberSaveable { mutableStateOf(false) }
    var openExtraItemId by rememberSaveable { mutableStateOf<String?>(null) }
    var openDiagnosticsScreen by rememberSaveable { mutableStateOf(false) }
    var openThemeStudio by rememberSaveable { mutableStateOf(false) }
    val effectiveActions = remember(actions) {
        actions.copy(
            onReplayWelcome = {
                isWelcomeReplay = true
                showWelcome = true
            },
        )
    }
    var selectedCategoryName by rememberSaveable { mutableStateOf<String?>(null) }
    var collapsedCategoryNamesCsv by rememberSaveable {
        mutableStateOf(FeatureCategory.entries.joinToString(",") { it.name })
    }
    val collapsedCategories = remember(collapsedCategoryNamesCsv) {
        collapsedCategoryNamesCsv.split(',')
            .mapNotNull { name -> FeatureCategory.entries.firstOrNull { it.name == name } }
            .toSet()
    }
    val selectedCategory = selectedCategoryName?.let { name ->
        FeatureCategory.entries.firstOrNull { it.name == name }
    }

    AppThemeWrapper(settings = state.settings) {
        Box(modifier = Modifier.fillMaxSize()) {
            Crossfade(
                targetState = showWelcome,
                animationSpec = tween(320),
                label = "welcome_root_crossfade",
            ) { showingWelcome ->
                if (showingWelcome) {
                    WelcomeOnboardingScreen(
                        state = state,
                        actions = effectiveActions,
                        isReplay = isWelcomeReplay,
                        onFinish = {
                            HookPreferences.markWelcomeSeen(context)
                            showWelcome = false
                            isWelcomeReplay = false
                        },
                        onOpenThemeStudio = {
                            HookPreferences.markWelcomeSeen(context)
                            showWelcome = false
                            isWelcomeReplay = false
                            openThemeStudio = true
                        },
                        onOpenFeature = { featureId ->
                            HookPreferences.markWelcomeSeen(context)
                            showWelcome = false
                            isWelcomeReplay = false
                            effectiveActions.onSelectTab(1)
                            effectiveActions.onOpenFeatureSettings(featureId)
                        },
                    )
                } else if (openThemeStudio) {
                    ThemeStudioScreen(
                        settings = state.settings,
                        isLsposedActive = state.isLsposedActive,
                        enabledFeatureCount = state.features.count { it.isEnabled },
                        totalFeatureCount = state.features.size,
                        onUpdateSettings = effectiveActions.onUpdateUiSettings,
                        onPickStaticBg = effectiveActions.onPickStaticBg,
                        onPickDynamicBg = effectiveActions.onPickDynamicBg,
                        onClearGlobalBg = effectiveActions.onClearGlobalBg,
                        onPickHeroBanner = effectiveActions.onPickHeroBanner,
                        onPickHeroDynamic = effectiveActions.onPickHeroDynamic,
                        onClearHeroBg = effectiveActions.onClearHeroBg,
                        onAddSticker = effectiveActions.onAddSticker,
                        onDeleteSticker = effectiveActions.onDeleteSticker,
                        onExportThemePackage = effectiveActions.onExportThemePackage,
                        onImportThemePackage = effectiveActions.onImportThemePackage,
                        onResetTheme = effectiveActions.onResetTheme,
                        onBack = { openThemeStudio = false },
                    )
                } else {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AppBackgroundLayer(
                            settings = state.settings,
                            modifier = Modifier.matchParentSize(),
                        )
                        MiuixShellContent(
                            state = state,
                            actions = effectiveActions,
                            homeListState = homeListState,
                            featuresListState = featuresListState,
                            featuresGridState = featuresGridState,
                            categoryListStates = categoryListStates,
                            collapsedCategories = collapsedCategories,
                            onToggleCategoryCollapse = { cat ->
                                val next = if (cat in collapsedCategories) {
                                    collapsedCategories - cat
                                } else {
                                    collapsedCategories + cat
                                }
                                collapsedCategoryNamesCsv = next.joinToString(",") { it.name }
                            },
                            selectedCategory = selectedCategory,
                            onSelectCategory = { selectedCategoryName = it.name },
                            onClearCategory = {
                                selectedCategory?.let { categoryListStates.remove(it) }
                                selectedCategoryName = null
                            },
                            extrasListState = extrasListState,
                            settingsListState = settingsListState,
                            openExtraItemId = openExtraItemId,
                            onOpenExtraItem = { openExtraItemId = it },
                            openDiagnosticsScreen = openDiagnosticsScreen,
                            onOpenDiagnosticsScreen = { openDiagnosticsScreen = it },
                            onOpenThemeStudio = { openThemeStudio = true },
                        )
                    }
                }
            }

            // Always-on Ellen Joe floating companion across Welcome Onboarding, Theme Studio,
            // Main Shell, Settings, and all Mini-Games (cannot be disabled).
            val initialPetPos = remember(context) { HookPreferences.getCompanionPosition(context) }
            val isAutoBypassOn = remember(state.features) {
                state.features.firstOrNull {
                    it.feature.id == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE
                }?.isEnabled == true
            }
            val petEnabledCount = remember(state.features) {
                state.features.count { it.isEnabled }
            }
            FloatingCompanionPetOverlay(
                style = state.settings.heroMascotStyle,
                sizePct = state.settings.heroMascotSizePct,
                flingSensitivityPct = state.settings.heroMascotFlingSensitivityPct,
                isWelcomeOnboarding = showWelcome,
                isLsposedActive = state.isLsposedActive,
                isAutoBypassEnabled = isAutoBypassOn,
                enabledCount = petEnabledCount,
                isDark = LocalIsDarkTheme.current,
                hasGlobalBg = state.settings.hasGlobalBackground && !showWelcome && !openThemeStudio,
                isVietnamese = strings === VietnameseStrings,
                strings = strings,
                initialPosX = initialPetPos.first,
                initialPosY = initialPetPos.second,
                onSavePosition = { nx, ny ->
                    HookPreferences.setCompanionPosition(context, nx, ny)
                },
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun MiuixShellContent(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    homeListState: LazyListState,
    featuresListState: LazyListState,
    featuresGridState: LazyGridState,
    categoryListStates: MutableMap<FeatureCategory, LazyListState>,
    collapsedCategories: Set<FeatureCategory>,
    onToggleCategoryCollapse: (FeatureCategory) -> Unit,
    selectedCategory: FeatureCategory?,
    onSelectCategory: (FeatureCategory) -> Unit,
    onClearCategory: () -> Unit,
    extrasListState: LazyListState,
    settingsListState: LazyListState,
    openExtraItemId: String?,
    onOpenExtraItem: (String?) -> Unit,
    openDiagnosticsScreen: Boolean,
    onOpenDiagnosticsScreen: (Boolean) -> Unit,
    onOpenThemeStudio: () -> Unit,
) {
    val strings = LocalAppStrings.current
    if (openDiagnosticsScreen) {
        DiagnosticsScreen(
            onForceStopPackages = actions.onForceStopPackages,
            onOpenUrl = actions.onOpenUrl,
            onBack = { onOpenDiagnosticsScreen(false) },
        )
        return
    }

    val activeExtraId = openExtraItemId
    if (activeExtraId != null) {
        ExtraItemDetailScreen(
            itemId = activeExtraId,
            onBack = { onOpenExtraItem(null) },
        )
        return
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
                return
            }

            FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER -> {
                TouchDotSettingsScreen(onBack = actions.onCloseFeatureSettings)
                return
            }

            FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON }
                    ?.isEnabled == true
                FingerprintIconSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isFingerprintUiScopeGranted = state.grantedScopes.contains(
                        FeatureRegistry.PKG_VIVO_FINGERPRINTUI,
                    ),
                    isSystemUiScopeGranted = state.grantedScopes.contains(
                        FeatureRegistry.PKG_SYSTEMUI,
                    ),
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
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
                return
            }

            FeatureRegistry.FEATURE_UNLOCK_CN_GMS -> {
                CnGmsSettingsScreen(onBack = actions.onCloseFeatureSettings)
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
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
                return
            }

            FeatureRegistry.FEATURE_HIDE_DEVICE_ADMINS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_HIDE_DEVICE_ADMINS }
                    ?.isEnabled == true
                HideDeviceAdminsSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_HIDE_DEVICE_ADMINS, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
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
                return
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
                return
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
                return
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
                return
            }

            FeatureRegistry.FEATURE_ROG_REALTIME_HUD -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ROG_REALTIME_HUD }
                    ?.isEnabled == true
                RogRealtimeHudSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isGameCubeScopeGranted = state.isGameCubeScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE }
                    ?.isEnabled == true
                AutoBypassChargeSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY }
                    ?.isEnabled == true
                KeepAccessibilitySettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_RANDOM_PIN_PAD -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_RANDOM_PIN_PAD }
                    ?.isEnabled == true
                RandomPinPadSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER }
                    ?.isEnabled == true
                KeyguardBouncerElasticSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_STATUS_BAR_DOUBLE_TAP -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_STATUS_BAR_DOUBLE_TAP }
                    ?.isEnabled == true
                StatusBarDoubleTapSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER }
                    ?.isEnabled == true
                CleanPackageInstallerSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isPackageInstallerScopeGranted = state.isPackageInstallerScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_SYSTEM_FONT -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_SYSTEM_FONT }
                    ?.isEnabled == true
                SystemFontSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onEnableFeature = { actions.onToggleFeature(FeatureRegistry.FEATURE_SYSTEM_FONT, true) },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_CRT_SCREEN_OFF -> {
                CrtSettingsScreen(
                    effectStyle = state.crtEffectStyle,
                    effectSpeedOff = state.crtEffectSpeedOff,
                    effectSpeedOn = state.crtEffectSpeedOn,
                    chromaStrength = state.crtChromaStrength,
                    onChangeEffectStyle = actions.onChangeCrtEffectStyle,
                    onChangeEffectSpeedOff = actions.onChangeCrtEffectSpeedOff,
                    onChangeEffectSpeedOn = actions.onChangeCrtEffectSpeedOn,
                    onChangeChromaStrength = actions.onChangeCrtChromaStrength,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM }
                    ?.isEnabled == true
                LauncherGenieSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE }
                    ?.isEnabled == true
                LauncherIconSizeSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL }
                    ?.isEnabled == true
                LauncherHideHomePillSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS }
                    ?.isEnabled == true
                LauncherShakePhysicsSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME }
                    ?.isEnabled == true
                LauncherPixelHomeSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK }
                    ?.isEnabled == true
                CenteredNotifClockSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS }
                    ?.isEnabled == true
                MaterialNotificationsSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_AOSP_VOLUME_BAR -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_AOSP_VOLUME_BAR }
                    ?.isEnabled == true
                VolumeDialogStyleSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_AOSP_VOLUME_BAR, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_POP_OUT_BUTTONS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_POP_OUT_BUTTONS }
                    ?.isEnabled == true
                PopOutButtonsSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_POP_OUT_BUTTONS, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER }
                    ?.isEnabled == true
                FreestyleControlCenterSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER }
                    ?.isEnabled == true
                Ios26ControlCenterSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL }
                    ?.isEnabled == true
                ControlCenterMediaArtFillSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_CORE_PATCH -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_CORE_PATCH }
                    ?.isEnabled == true
                CorePatchSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_CORE_PATCH, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_INSTALLER_LOCKER -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_INSTALLER_LOCKER }
                    ?.isEnabled == true
                InstallerLockerSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_INSTALLER_LOCKER, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_POWER_MENU_PLUS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_POWER_MENU_PLUS }
                    ?.isEnabled == true
                PowerMenuSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isSystemUiPluginScopeGranted = state.isSystemUiPluginScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_POWER_MENU_PLUS, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK }
                    ?.isEnabled == true
                DualSimSignalStackSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF }
                    ?.isEnabled == true
                ExtinguishSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isGameCubeScopeGranted = state.isGameCubeScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS }
                    ?.isEnabled == true
                IslandSystemEventsSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isSystemUiPluginScopeGranted = state.isSystemUiPluginScopeGranted,
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_ISLAND_GLOW -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ISLAND_GLOW }
                    ?.isEnabled == true
                IslandGlowSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isSystemUiPluginScopeGranted = state.isSystemUiPluginScopeGranted,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_ISLAND_LOCK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ISLAND_LOCK }
                    ?.isEnabled == true
                LockIslandSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    isSystemUiPluginScopeGranted = state.isSystemUiPluginScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_ISLAND_LOCK, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP }
                    ?.isEnabled == true
                IslandLyricSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemUiScopeGranted = state.isSystemUiScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS }
                    ?.isEnabled == true
                WindowStyleSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_SETTINGS_CASK_SCROLL -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_SETTINGS_CASK_SCROLL }
                    ?.isEnabled == true
                SettingsCaskSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_SETTINGS_CASK_SCROLL, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LAUNCHER_CYLINDER_FX -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LAUNCHER_CYLINDER_FX }
                    ?.isEnabled == true
                LauncherCylinderSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LAUNCHER_CYLINDER_FX, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME }
                    ?.isEnabled == true
                LockscreenLiquidSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_GAMECUBE_UNLOCK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_GAMECUBE_UNLOCK }
                    ?.isEnabled == true
                GameCubeUnlockSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK }
                    ?.isEnabled == true
                LowBatteryUnlockSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE }
                    ?.isEnabled == true
                VideoDisplayEnhanceSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_GOOGLE_FEED -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_GOOGLE_FEED }
                    ?.isEnabled == true
                GoogleFeedSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_GOOGLE_FEED, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_REFRESH_RATE_LOCK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_REFRESH_RATE_LOCK }
                    ?.isEnabled == true
                RefreshRateLockSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    isSystemScopeGranted = state.isSystemScopeGranted,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_REFRESH_RATE_LOCK, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT }
                    ?.isEnabled == true
                NoStorageRestrictSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    grantedScopes = state.grantedScopes,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES }
                    ?.isEnabled == true
                LockscreenClockTemplatesSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    grantedScopes = state.grantedScopes,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES, checked)
                    },
                    onForceStop = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_PERF_BENCHMARK -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_PERF_BENCHMARK }
                    ?.isEnabled == true
                PerfBenchmarkSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_PERF_BENCHMARK, checked)
                    },
                    onForceStopGameCube = actions.onForceStopPackages,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            FeatureRegistry.FEATURE_RECENTS_RAM_INFO -> {
                val isEnabled = state.features
                    .firstOrNull { it.feature.id == FeatureRegistry.FEATURE_RECENTS_RAM_INFO }
                    ?.isEnabled == true
                RecentsRamInfoSettingsScreen(
                    isFeatureEnabled = isEnabled,
                    onToggleFeature = { checked ->
                        actions.onToggleFeature(FeatureRegistry.FEATURE_RECENTS_RAM_INFO, checked)
                    },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            HOME_QUICK_FEATURES_ROUTE -> {
                HomeQuickFeaturesScreen(
                    state = state,
                    actions = actions,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            HOME_MINI_GAMES_ROUTE -> {
                MiniGamesHubScreen(
                    hasGlobalBg = state.settings.hasGlobalBackground,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            HOME_IMPACT_STATS_ROUTE -> {
                ImpactStatsScreen(
                    state = state,
                    onOpenSetupCard = { actions.onOpenFeatureSettings(HOME_SETUP_CARD_ROUTE) },
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }

            HOME_SETUP_CARD_ROUTE -> {
                SetupCardScreen(
                    state = state,
                    onBack = actions.onCloseFeatureSettings,
                )
                return
            }
        }

        val activeCategory = if (state.selectedTab == 1 && state.settings.featuresGridLayout) selectedCategory else null
        val exitCategory = onClearCategory
        var showFeatureSearch by remember { mutableStateOf(false) }
        var showQuickForceStop by remember { mutableStateOf(false) }

        if (state.settings.uiStyle == AppUiStyle.MATERIAL) {
            MaterialMainShell(
                state = state,
                actions = actions,
                homeListState = homeListState,
                featuresListState = featuresListState,
                featuresGridState = featuresGridState,
                categoryListStates = categoryListStates,
                collapsedCategories = collapsedCategories,
                onToggleCategoryCollapse = onToggleCategoryCollapse,
                activeCategory = activeCategory,
                onSelectCategory = onSelectCategory,
                onExitCategory = exitCategory,
                extrasListState = extrasListState,
                settingsListState = settingsListState,
                onOpenExtraItem = { onOpenExtraItem(it) },
                onOpenDiagnostics = { onOpenDiagnosticsScreen(true) },
                onOpenThemeStudio = onOpenThemeStudio,
            )
            return
        }

        val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
        val titles = listOf(strings.tabHome, strings.tabFeatures, strings.tabExtras, strings.tabSettings)
        val icons = listOf(AppIcons.Home, AppIcons.Extension, AppIcons.CubeBox, AppIcons.Settings)

        LaunchedEffect(state.selectedTab, activeCategory, state.settings.featuresGridLayout) {
            scrollBehavior.state.heightOffset = 0f
        }

        val hasGlobalBg = state.settings.hasGlobalBackground
        val topBarGradient = originTopBarGradientBrush()
        val cardAlpha = LocalCardAlpha.current

        Scaffold(
            topBar = {
                Box(
                    modifier = if (hasGlobalBg) {
                        Modifier.background(topBarGradient)
                    } else {
                        Modifier
                    },
                ) {
                TopAppBar(
                    color = if (hasGlobalBg) Color.Transparent else originTopBarColor(),
                    title = when {
                        activeCategory != null -> categoryTitle(strings, activeCategory)
                        state.selectedTab == 0 -> strings.appName
                        else -> titles[state.selectedTab]
                    },
                    navigationIcon = {
                        if (activeCategory != null) {
                            IconButton(onClick = exitCategory) {
                                Icon(
                                    imageVector = AppIcons.Back,
                                    contentDescription = strings.back,
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    },
                    actions = {
                        if (state.selectedTab == 0 || state.selectedTab == 1) {
                            IconButton(onClick = { showQuickForceStop = true }) {
                                Icon(
                                    imageVector = AppIcons.PowerStop,
                                    contentDescription = strings.qfsCardTitle,
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                        if (state.selectedTab == 1 && activeCategory == null) {
                            IconButton(onClick = { showFeatureSearch = true }) {
                                Icon(
                                    imageVector = AppIcons.Search,
                                    contentDescription = strings.featureSearchBtnDesc,
                                    tint = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                            val isGrid = state.settings.featuresGridLayout
                            IconButton(
                                onClick = {
                                    exitCategory()
                                    actions.onUpdateUiSettings(
                                        state.settings.copy(featuresGridLayout = !isGrid),
                                    )
                                },
                            ) {
                                Icon(
                                    imageVector = if (isGrid) AppIcons.ViewList else AppIcons.ViewGrid,
                                    contentDescription = if (isGrid) {
                                        strings.featuresSwitchToListDesc
                                    } else {
                                        strings.featuresSwitchToGridDesc
                                    },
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
                }
            },
            bottomBar = {
                val navAlpha = (cardAlpha + 0.18f).coerceIn(0.74f, 0.90f)
                val navBarColor = if (hasGlobalBg) {
                    MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = navAlpha)
                } else {
                    MiuixTheme.colorScheme.surface
                }
                if (state.settings.floatingBottomBar) {
                    FloatingNavigationBar(
                        color = if (hasGlobalBg) {
                            MiuixTheme.colorScheme.surfaceContainerHigh.copy(alpha = navAlpha)
                        } else {
                            MiuixTheme.colorScheme.surfaceContainer
                        },
                    ) {
                        titles.forEachIndexed { index, label ->
                            FloatingNavigationBarItem(
                                selected = state.selectedTab == index,
                                onClick = {
                                    if (index == 1 && state.selectedTab == 1) {
                                        exitCategory()
                                    }
                                    actions.onSelectTab(index)
                                },
                                icon = icons[index],
                                label = label,
                            )
                        }
                    }
                } else {
                    NavigationBar(
                        color = navBarColor,
                    ) {
                        titles.forEachIndexed { index, label ->
                            NavigationBarItem(
                                selected = state.selectedTab == index,
                                onClick = {
                                    if (index == 1 && state.selectedTab == 1) {
                                        exitCategory()
                                    }
                                    actions.onSelectTab(index)
                                },
                                icon = icons[index],
                                label = label,
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            val layoutDir = LocalLayoutDirection.current
            val effectivePadding = if (hasGlobalBg) {
                PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDir),
                    top = 0.dp,
                    end = innerPadding.calculateEndPadding(layoutDir),
                    bottom = innerPadding.calculateBottomPadding(),
                )
            } else {
                innerPadding
            }
            val listModifier = Modifier
                .fillMaxSize()
                .then(
                    if (hasGlobalBg) {
                        Modifier.padding(top = innerPadding.calculateTopPadding())
                    } else {
                        Modifier
                    },
                )
                .nestedScroll(scrollBehavior.nestedScrollConnection)

            when (state.selectedTab) {
                0 -> MiuixHomeTab(
                    state = state,
                    actions = actions,
                    listState = homeListState,
                    contentPadding = effectivePadding,
                    modifier = listModifier,
                )
                1 -> MiuixFeaturesTab(
                    state = state,
                    actions = actions,
                    listState = featuresListState,
                    gridState = featuresGridState,
                    categoryListStates = categoryListStates,
                    collapsedCategories = collapsedCategories,
                    onToggleCategoryCollapse = onToggleCategoryCollapse,
                    selectedCategory = activeCategory,
                    onSelectCategory = onSelectCategory,
                    onBackToCategories = exitCategory,
                    contentPadding = effectivePadding,
                    modifier = listModifier,
                )
                2 -> MiuixExtrasTab(
                    listState = extrasListState,
                    contentPadding = effectivePadding,
                    onOpenItem = { onOpenExtraItem(it) },
                    modifier = listModifier,
                )
                else -> MiuixSettingsTab(
                    state = state,
                    actions = actions,
                    listState = settingsListState,
                    contentPadding = effectivePadding,
                    onOpenDiagnostics = { onOpenDiagnosticsScreen(true) },
                    onOpenThemeStudio = onOpenThemeStudio,
                    modifier = listModifier,
                )
            }
            if (showFeatureSearch) {
                MiuixFeatureSearchDialog(
                    features = state.features,
                    onOpenSettings = { id ->
                        showFeatureSearch = false
                        actions.onOpenFeatureSettings(id)
                    },
                    onToggleFeature = actions.onToggleFeature,
                    onDismiss = { showFeatureSearch = false },
                )
            }
            if (showQuickForceStop) {
                QuickForceStopDialog(
                    state = state,
                    onForceStop = actions.onForceStopPackages,
                    onDismiss = { showQuickForceStop = false },
                )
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
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    val hasGlobalBg = state.settings.hasGlobalBackground
    val hookedCount = state.features.count { it.isHookConfirmed }
    val enabledCount = state.features.count { it.isEnabled }
    val totalCount = state.features.size
    val isHealthy = state.isLsposedActive && hookedCount > 0
    val isBypassEnabled = remember(state.features) {
        state.features.firstOrNull { it.feature.id == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE }?.isEnabled == true
    }
    val liveTelemetry = rememberLiveDeviceTelemetry(isAutoBypassEnabled = isBypassEnabled)
    val impactSnapshot = rememberImpactSnapshot()

    val hasHeroMedia = state.settings.hasHeroBackground
    val rawHeroBg = when {
        isHealthy && isDark -> Color(0xFF172E22)
        isHealthy -> Color(0xFFE3F5EB)
        isDark -> Color(0xFF3E3219)
        else -> Color(0xFFFEF3C7)
    }
    val heroBg = if (!hasHeroMedia && hasGlobalBg) {
        rawHeroBg.copy(alpha = (cardAlpha + 0.12f).coerceIn(0.48f, 0.90f))
    } else {
        rawHeroBg
    }
    val heroTitleColor = if (hasHeroMedia) {
        Color.White
    } else when {
        isHealthy && isDark -> Color(0xFFD6F5E3)
        isHealthy -> Color(0xFF12452B)
        isDark -> Color(0xFFF6DFB0)
        else -> Color(0xFF6B4707)
    }
    val heroBodyColor = if (hasHeroMedia) {
        Color.White.copy(alpha = 0.88f)
    } else when {
        isHealthy && isDark -> Color(0xFFA7D9BD)
        isHealthy -> Color(0xFF286344)
        isDark -> Color(0xFFD6C29A)
        else -> Color(0xFF8A5D12)
    }
    val heroRingColor = if (hasHeroMedia) {
        Color.White.copy(alpha = 0.55f)
    } else when {
        isHealthy && isDark -> Color(0xFF3CC97F).copy(alpha = 0.72f)
        isHealthy -> Color(0xFF22A05D).copy(alpha = 0.55f)
        isDark -> Color(0xFFE5B962)
        else -> Color(0xFFD99622).copy(alpha = 0.65f)
    }

    val originOsVersion = remember {
        readOriginSystemProp("ro.vivo.os.build.display.id")
            .ifBlank {
                val osName = readOriginSystemProp("ro.vivo.os.name")
                val osVer = readOriginSystemProp("ro.vivo.os.version")
                listOf(osName, osVer).filter { it.isNotBlank() }.joinToString(" ")
            }
            .ifBlank { "OriginOS" }
    }
    val systemBuild = remember {
        readOriginSystemProp("ro.build.display.id").ifBlank { Build.DISPLAY }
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
        // 1. Hero Module Status Banner (customizable banner/video, title, subtitle, decor & Stickers)
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(heroBg)
                    .then(
                        if (hasGlobalBg) {
                            Modifier.border(
                                width = 0.85.dp,
                                color = Color.White.copy(alpha = if (isDark) 0.14f else 0.55f),
                                shape = RoundedCornerShape(20.dp),
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (hasHeroMedia) {
                    MediaSurfaceLayer(
                        imagePath = state.settings.heroBannerPath,
                        dynamicPath = state.settings.heroDynamicPath,
                        blurPercent = 0,
                        scrimPercent = state.settings.heroScrimPercent,
                        muted = true,
                        speedPercent = state.settings.dynamicBgSpeedPercent,
                        videoEngine = state.settings.videoEngine,
                        updatedAt = state.settings.bgUpdatedAt,
                        focusX = state.settings.heroFocusX,
                        focusY = state.settings.heroFocusY,
                        zoomPercent = state.settings.heroZoomPercent,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                if (!state.settings.hideHomeDecor) {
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
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 20.dp,
                            end = if (state.settings.hideHomeDecor) 20.dp else 96.dp,
                            top = 20.dp,
                            bottom = 20.dp,
                        ),
                ) {
                    Text(
                        text = state.settings.customHomeTitle.ifBlank {
                            if (state.isLsposedActive) {
                                strings.homeModuleEnabledTitle
                            } else {
                                strings.homeModuleDisabledTitle
                            }
                        },
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold,
                        color = heroTitleColor,
                    )
                    if (!state.settings.hideHomeSubtitle) {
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

                HomeCardStickerLayer(
                    stickers = state.settings.homeStickers,
                    editable = false,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        // 2. GitHub Update Banner (replaces Granted Scopes card — shown when a new release is on GitHub; tap to download & install)
        val newRelease = state.updateAvailable
        if (newRelease != null) {
            item(key = "home_github_update") {
                val dlPct = state.updateDownloadProgress
                Card(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = dlPct == null) {
                                actions.onDownloadAndInstallUpdate(newRelease)
                            }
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
                                text = when {
                                    dlPct != null -> "${strings.updateDownloadingPrefix}... $dlPct%"
                                    state.hasDownloadedUpdateApk -> strings.updateInstallNowBtn
                                    else -> strings.updateBannerTapHint
                                },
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

        // 2b. Quick Features (FinaSU-style single 2-tile row: Refresh Rate + Quick Features)
        item(key = "home_quick_features") {
            HomeQuickFeaturesGrid(
                state = state,
                actions = actions,
                isMaterial = false,
            )
        }

        // 2b-2. Pending feature changes waiting for a restart
        if (state.pendingApplyFeatureIds.isNotEmpty()) {
            item(key = "home_pending_apply") {
                PendingApplyCard(
                    features = state.features,
                    pendingIds = state.pendingApplyFeatureIds,
                    grantedScopes = state.grantedScopes,
                    onForceStopPackages = actions.onApplyPendingPackages,
                    onDismiss = actions.onDismissPendingApply,
                )
            }
        }

        // 2c. Live Power/Thermal Monitor + Hook Impact Summary + Setup Card entry
        item(key = "home_live_dashboard") {
            HomeLiveDashboardCard(
                state = state,
                actions = actions,
                telemetry = liveTelemetry,
                impact = impactSnapshot,
                isMaterial = false,
            )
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
            MiuixSectionTitle(text = strings.quickGuideSection)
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
    downloadProgress: Int?,
    hasDownloadedApk: Boolean,
    onDownloadAndInstall: () -> Unit,
    onOpenBrowser: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val isDownloading = downloadProgress != null
    OverlayDialog(
        title = "${strings.updateAvailablePrefix} ${release.tagName}",
        show = true,
        onDismissRequest = { if (!isDownloading) onDismiss() },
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
        if (downloadProgress != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                text = "${strings.updateDownloadingPrefix}... $downloadProgress%",
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            TextButton(
                text = if (isDownloading) strings.updateOpenBrowserBtn else strings.cancel,
                onClick = {
                    if (isDownloading) {
                        onOpenBrowser(release.apkDownloadUrl ?: release.htmlUrl)
                    } else {
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = when {
                    downloadProgress != null -> "$downloadProgress%"
                    hasDownloadedApk -> strings.updateInstallNowBtn
                    release.viaProxy -> strings.updateDownloadProxyBtn
                    else -> strings.updateDownloadBtn
                },
                enabled = !isDownloading,
                onClick = onDownloadAndInstall,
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
internal fun readOriginSystemProp(key: String): String = runCatching {
    val cls = Class.forName("android.os.SystemProperties")
    val get = cls.getMethod("get", String::class.java, String::class.java)
    (get.invoke(null, key, "") as? String).orEmpty().trim()
}.getOrDefault("")

@Composable
private fun MiuixSectionTitle(text: String) {
    val hasGlobalBg = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    if (hasGlobalBg) {
        Box(
            modifier = Modifier
                .padding(start = 4.dp, top = 4.dp, bottom = 8.dp)
                .clip(CircleShape)
                .background(
                    MiuixTheme.colorScheme.surfaceContainer.copy(
                        alpha = (cardAlpha + 0.12f).coerceIn(0.62f, 0.88f),
                    ),
                )
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.12f else 0.52f),
                    shape = CircleShape,
                )
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    } else {
        SmallTitle(text = text)
    }
}

@Composable
private fun MiuixFooterHint(text: String) {
    val hasGlobalBg = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    if (hasGlobalBg) {
        Box(
            modifier = Modifier
                .padding(horizontal = 4.dp, vertical = 2.dp)
                .clip(CircleShape)
                .background(
                    MiuixTheme.colorScheme.surfaceContainer.copy(
                        alpha = (cardAlpha + 0.12f).coerceIn(0.62f, 0.88f),
                    ),
                )
                .border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.12f else 0.52f),
                    shape = CircleShape,
                )
                .padding(horizontal = 12.dp, vertical = 5.dp),
        ) {
            Text(
                text = text,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    } else {
        Text(
            text = text,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MiuixInfoRow(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    val rowMod = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 14.dp)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp)
    }
    Row(
        modifier = rowMod,
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
        Text(text = value, style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
    }
}

internal fun categoryTitle(strings: com.originhooks.app.ui.AppStrings, category: FeatureCategory): String = when (category) {
    FeatureCategory.DEV_TEST -> strings.catDevTest
    FeatureCategory.UI_EFFECTS -> strings.catUiEffects
    FeatureCategory.STATUS_BAR -> strings.catStatusBar
    FeatureCategory.ISLAND -> strings.catIsland
    FeatureCategory.LAUNCHER -> strings.catLauncher
    FeatureCategory.GAMES -> strings.catGames
    FeatureCategory.SYSTEM_NETWORK -> strings.catSystemNetwork
    FeatureCategory.CN_RESTRICTIONS -> strings.catCnRestrictions
    FeatureCategory.GESTURES_AI -> strings.catGesturesAi
    FeatureCategory.CHARGING -> strings.catCharging
}

internal fun categoryIcon(category: FeatureCategory): ImageVector = when (category) {
    FeatureCategory.DEV_TEST -> AppIcons.CpuChip
    FeatureCategory.UI_EFFECTS -> AppIcons.Palette
    FeatureCategory.STATUS_BAR -> AppIcons.Smartphone
    FeatureCategory.ISLAND -> AppIcons.OriginRing
    FeatureCategory.LAUNCHER -> AppIcons.Home
    FeatureCategory.GAMES -> AppIcons.Gamepad
    FeatureCategory.SYSTEM_NETWORK -> AppIcons.Globe
    FeatureCategory.CN_RESTRICTIONS -> AppIcons.LockOpen
    FeatureCategory.GESTURES_AI -> AppIcons.Sparkles
    FeatureCategory.CHARGING -> AppIcons.Bolt
}

internal fun categoryAccent(category: FeatureCategory): Color = when (category) {
    FeatureCategory.DEV_TEST -> Color(0xFFF43F5E)
    FeatureCategory.UI_EFFECTS -> Color(0xFF818CF8)
    FeatureCategory.STATUS_BAR -> Color(0xFF60A5FA)
    FeatureCategory.ISLAND -> Color(0xFF38BDF8)
    FeatureCategory.LAUNCHER -> Color(0xFFFB923C)
    FeatureCategory.GAMES -> Color(0xFFA78BFA)
    FeatureCategory.SYSTEM_NETWORK -> Color(0xFF22D3EE)
    FeatureCategory.CN_RESTRICTIONS -> Color(0xFFFBBF24)
    FeatureCategory.GESTURES_AI -> Color(0xFFF472B6)
    FeatureCategory.CHARGING -> Color(0xFF34D399)
}

@Composable
internal fun FeatureCategoryTile(
    title: String,
    enabledCount: Int,
    totalCount: Int,
    hasUnseenBadge: Boolean,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
) {
    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
    val tileHeight = (182f + (fontScale - 1f) * 68f).dp
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(tileHeight),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .clickable(onClick = onClick)
                .padding(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(accent.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(24.dp),
                    )
                }
                if (hasUnseenBadge) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.primary),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(top = 8.dp, bottom = 8.dp),
                contentAlignment = Alignment.BottomStart,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
            ) {
                if (totalCount > 0 && enabledCount > 0) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(enabledCount.toFloat() / totalCount.toFloat())
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "$enabledCount/$totalCount",
                    style = MiuixTheme.textStyles.footnote2,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun MiuixFeaturesTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    gridState: LazyGridState,
    categoryListStates: MutableMap<FeatureCategory, LazyListState>,
    collapsedCategories: Set<FeatureCategory>,
    onToggleCategoryCollapse: (FeatureCategory) -> Unit,
    selectedCategory: FeatureCategory?,
    onSelectCategory: (FeatureCategory) -> Unit,
    onBackToCategories: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var infoDialogFeature by remember { mutableStateOf<FeatureRuntimeState?>(null) }
    var pendingStrongAuthEnable by remember { mutableStateOf(false) }
    var devTestRecords by remember { mutableStateOf(DevTestStore.loadAll(context)) }
    var devTestFilter by remember { mutableStateOf(DevTestFilter.ALL) }
    var noteDialogFeature by remember { mutableStateOf<FeatureRuntimeState?>(null) }

    val groupedFeatures = remember(state.features) {
        FeatureCategory.entries.mapNotNull { cat ->
            val items = state.features.filter { it.feature.category == cat }
            if (items.isEmpty()) null else cat to items
        }
    }

    if (!state.settings.featuresGridLayout) {
        // Original default layout: Collapsible Category Cards List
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
            groupedFeatures.forEach { (category, items) ->
                val isCollapsed = category in collapsedCategories
                val catEnabledCount = items.count { it.isEnabled }
                val hasUnseen = state.settings.showNewFixBadges && items.any {
                    (it.feature.badge == FeatureBadge.NEW || it.feature.badge == FeatureBadge.FIX) &&
                        it.feature.id !in state.seenBadgeFeatureIds
                }
                val accent = categoryAccent(category)
                item(key = "cat_list_${category.name}") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleCategoryCollapse(category) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = categoryIcon(category),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = categoryTitle(strings, category),
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.weight(1f),
                            )
                            if (hasUnseen && isCollapsed) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(MiuixTheme.colorScheme.primary),
                                )
                                Spacer(Modifier.width(8.dp))
                            }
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
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                imageVector = if (isCollapsed) AppIcons.ChevronRight else AppIcons.ChevronDown,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.size(18.dp),
                            )
                        }

                        if (!isCollapsed) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            val isDevTestCat = category == FeatureCategory.DEV_TEST
                            if (isDevTestCat) {
                                DevTestSummaryBar(
                                    allDevItems = items,
                                    records = devTestRecords,
                                    selectedFilter = devTestFilter,
                                    onSelectFilter = { devTestFilter = it },
                                    subTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    accentColor = accent,
                                )
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            val visibleItems = if (isDevTestCat) {
                                filterDevTestItems(items, devTestRecords, devTestFilter)
                            } else {
                                items
                            }
                            if (visibleItems.isEmpty()) {
                                Text(
                                    text = strings.featureNoMatch,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                )
                            }
                            visibleItems.forEachIndexed { idx, item ->
                                SplitFeatureRow(
                                    item = item,
                                    showBadge = item.feature.badge == FeatureBadge.UNSTABLE ||
                                        (state.settings.showNewFixBadges &&
                                            item.feature.badge != FeatureBadge.NONE &&
                                            item.feature.id !in state.seenBadgeFeatureIds),
                                    onOpenSettings = {
                                        if (item.feature.hasSettings && item.unavailableReason == null) {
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
                                if (isDevTestCat) {
                                    DevTestItemActionStrip(
                                        record = devTestRecords[item.feature.id] ?: DevTestRecord(),
                                        subTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        onSetStatus = { newStatus ->
                                            devTestRecords = DevTestStore.updateStatus(
                                                context,
                                                devTestRecords,
                                                item.feature.id,
                                                newStatus,
                                                strings,
                                            )
                                        },
                                        onOpenNote = { noteDialogFeature = item },
                                    )
                                }
                                if (idx < visibleItems.lastIndex) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
            }
            item(key = "feature_footer") {
                MiuixFooterHint(text = strings.futureExtensibleNote)
            }
        }
    } else if (selectedCategory == null) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = modifier,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            groupedFeatures.forEach { (category, items) ->
                val catEnabledCount = items.count { it.isEnabled }
                val hasUnseen = state.settings.showNewFixBadges && items.any {
                    (it.feature.badge == FeatureBadge.NEW || it.feature.badge == FeatureBadge.FIX) &&
                        it.feature.id !in state.seenBadgeFeatureIds
                }
                item(key = "cat_${category.name}") {
                    FeatureCategoryTile(
                        title = categoryTitle(strings, category),
                        enabledCount = catEnabledCount,
                        totalCount = items.size,
                        hasUnseenBadge = hasUnseen,
                        icon = categoryIcon(category),
                        accent = categoryAccent(category),
                        onClick = { onSelectCategory(category) },
                    )
                }
            }
            item(key = "feature_footer", span = { GridItemSpan(2) }) {
                MiuixFooterHint(text = strings.futureExtensibleNote)
            }
        }
    } else {
        val categoryItems = remember(state.features, selectedCategory) {
            state.features.filter { it.feature.category == selectedCategory }
        }
        val detailListState = remember(selectedCategory) {
            categoryListStates.getOrPut(selectedCategory) { LazyListState() }
        }
        BackHandler(
            enabled = infoDialogFeature == null && noteDialogFeature == null && !pendingStrongAuthEnable,
            onBack = onBackToCategories,
        )
        val isDevTestDetail = selectedCategory == FeatureCategory.DEV_TEST
        val detailVisibleItems = if (isDevTestDetail) {
            filterDevTestItems(categoryItems, devTestRecords, devTestFilter)
        } else {
            categoryItems
        }
        LazyColumn(
            state = detailListState,
            modifier = modifier,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isDevTestDetail) {
                item(key = "cat_dev_test_summary") {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        DevTestSummaryBar(
                            allDevItems = categoryItems,
                            records = devTestRecords,
                            selectedFilter = devTestFilter,
                            onSelectFilter = { devTestFilter = it },
                            subTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            accentColor = categoryAccent(FeatureCategory.DEV_TEST),
                        )
                    }
                }
            }
            item(key = "cat_card_${selectedCategory.name}") {
                Card(modifier = Modifier.fillMaxWidth()) {
                    if (detailVisibleItems.isEmpty()) {
                        Text(
                            text = strings.featureNoMatch,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    }
                    detailVisibleItems.forEachIndexed { idx, item ->
                        SplitFeatureRow(
                            item = item,
                            showBadge = item.feature.badge == FeatureBadge.UNSTABLE ||
                                (state.settings.showNewFixBadges &&
                                    item.feature.badge != FeatureBadge.NONE &&
                                    item.feature.id !in state.seenBadgeFeatureIds),
                            onOpenSettings = {
                                if (item.feature.hasSettings && item.unavailableReason == null) {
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
                        if (isDevTestDetail) {
                            DevTestItemActionStrip(
                                record = devTestRecords[item.feature.id] ?: DevTestRecord(),
                                subTextColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                onSetStatus = { newStatus ->
                                    devTestRecords = DevTestStore.updateStatus(
                                        context,
                                        devTestRecords,
                                        item.feature.id,
                                        newStatus,
                                        strings,
                                    )
                                },
                                onOpenNote = { noteDialogFeature = item },
                            )
                        }
                        if (idx < detailVisibleItems.lastIndex) {
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        }
                    }
                }
            }
            item(key = "feature_footer") {
                MiuixFooterHint(text = strings.futureExtensibleNote)
            }
        }
    }

    val activeInfo = infoDialogFeature
    if (activeInfo != null) {
        val confirmedGreen = Color(0xFF2E9E5B)
        val warnAmber = Color(0xFFD97706)
        val targetLabel = if (activeInfo.feature.id == FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) {
            "${FeatureRegistry.PKG_VIVO_NIGHTPEARL} + ${FeatureRegistry.PKG_SYSTEMUI} + ${FeatureRegistry.PKG_VIVO_SPS}"
        } else {
            activeInfo.feature.targetPackage
        }
        val hookStatusLine = when {
            activeInfo.isHookConfirmed ->
                "${strings.hookStatusConfirmedPrefix} • $targetLabel"
            !state.isLsposedActive ->
                strings.hookStatusNeedLsposed
            else ->
                "${strings.hookStatusMissingScopePrefix} $targetLabel"
        }
        OverlayDialog(
            title = activeInfo.feature.titleProvider(strings),
            show = true,
            onDismissRequest = { infoDialogFeature = null },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
            if (activeInfo.feature.requiresLsposed && activeInfo.unavailableReason == null) {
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
            if (activeInfo.unavailableReason != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when (activeInfo.unavailableReason) {
                        FeatureUnavailableReason.ORIGIN_OS6_PLUS -> strings.featWbOs6Restriction
                        FeatureUnavailableReason.ORIGIN_OS7_NATIVE -> strings.featOs7NativeRestriction
                    },
                    style = MiuixTheme.textStyles.footnote1,
                    color = warnAmber,
                )
            }
            if (activeInfo.feature.requiresLsposed) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = activeInfo.feature.lsposedInstructionProvider(strings),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Spacer(Modifier.height(12.dp))
            FeaturePreviewInline(
                featureId = activeInfo.feature.id,
            )
            Spacer(Modifier.height(12.dp))
            TextButton(
                text = strings.done,
                onClick = { infoDialogFeature = null },
                colors = ButtonDefaults.textButtonColorsPrimary(),
                modifier = Modifier.fillMaxWidth(),
            )
            }
        }
    }

    val activeNoteFeature = noteDialogFeature
    if (activeNoteFeature != null) {
        DevTestNoteDialog(
            featureTitle = activeNoteFeature.feature.titleProvider(strings),
            initialNote = devTestRecords[activeNoteFeature.feature.id]?.note.orEmpty(),
            onSave = { noteText ->
                devTestRecords = DevTestStore.updateNote(
                    context,
                    devTestRecords,
                    activeNoteFeature.feature.id,
                    noteText,
                    strings,
                )
                noteDialogFeature = null
            },
            onDismiss = { noteDialogFeature = null },
        )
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
    val needsAttention = item.feature.requiresLsposed && !item.isHookConfirmed && item.unavailableReason == null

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
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.feature.titleProvider(strings),
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showBadge) {
                        Spacer(Modifier.width(6.dp))
                        val (badgeLabel, badgeColor) = when (item.feature.badge) {
                            FeatureBadge.UNSTABLE -> strings.badgeUnstable to Color(0xFFEA580C)
                            FeatureBadge.NEW -> strings.badgeNew to MiuixTheme.colorScheme.primary
                            else -> strings.badgeFix to Color(0xFFD97706)
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(badgeColor.copy(alpha = 0.14f))
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MiuixTheme.textStyles.footnote2,
                                fontWeight = FontWeight.Bold,
                                color = badgeColor,
                            )
                        }
                    }
                }
                if (item.unavailableReason != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when (item.unavailableReason) {
                            FeatureUnavailableReason.ORIGIN_OS6_PLUS -> strings.featWbOs6Restriction
                            FeatureUnavailableReason.ORIGIN_OS7_NATIVE -> strings.featOs7NativeRestriction
                        },
                        style = MiuixTheme.textStyles.footnote1,
                        color = warnAmber,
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
                    if (item.isHookConfirmed && item.unavailableReason == null) onToggle(checked)
                },
                enabled = item.isHookConfirmed && item.unavailableReason == null,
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
    onOpenDiagnostics: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    var showUpdateDialog by remember { mutableStateOf(false) }
    var authorTapCount by remember { mutableIntStateOf(0) }
    var authorLastTapMs by remember { mutableLongStateOf(0L) }
    var secretFeedUnlocked by remember { mutableStateOf(false) }
    var secretFeedCount by remember(context) { mutableIntStateOf(HookPreferences.getCompanionFeedCount(context)) }
    val themeOptions = listOf(strings.themeSystem, strings.themeLight, strings.themeDark)
    val languageEntries = listOf(
        AppLanguage.SYSTEM to strings.languageSystem,
        AppLanguage.VI to "Tiếng Việt",
        AppLanguage.EN to "English",
        AppLanguage.ZH to "简体中文",
        AppLanguage.ZH_TW to "繁體中文",
        AppLanguage.RU to "Русский",
        AppLanguage.UK to "Українська",
        AppLanguage.ID to "Bahasa Indonesia",
        AppLanguage.TH to "ภาษาไทย",
        AppLanguage.ES to "Español",
        AppLanguage.PT to "Português",
        AppLanguage.JA to "日本語",
        AppLanguage.KO to "한국어",
    )
    val languageOptions = languageEntries.map { it.second }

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
            MiuixSectionTitle(text = strings.appearanceSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                AppPickerEntryRow(
                    title = strings.themeStudioTitle,
                    summary = strings.themeStudioDesc,
                    valueText = strings.themeStudioOpenBtn,
                    onClick = onOpenThemeStudio,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                val solidDropdownColors = if (state.settings.hasGlobalBackground) {
                    DropdownDefaults.dropdownColors(
                        containerColor = MiuixTheme.colorScheme.background,
                    )
                } else {
                    DropdownDefaults.dropdownColors()
                }
                OverlayDropdownPreference(
                    title = strings.uiStyleTitle,
                    items = listOf(strings.uiStyleMiuix, strings.uiStyleMaterial),
                    selectedIndex = if (state.settings.uiStyle == AppUiStyle.MATERIAL) 1 else 0,
                    dropdownColors = solidDropdownColors,
                    onSelectedIndexChange = { idx ->
                        val nextStyle = if (idx == 1) AppUiStyle.MATERIAL else AppUiStyle.MIUIX
                        actions.onUpdateUiSettings(state.settings.copy(uiStyle = nextStyle))
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                OverlayDropdownPreference(
                    title = strings.themeModeTitle,
                    items = themeOptions,
                    selectedIndex = when (state.settings.themeMode) {
                        ThemeMode.SYSTEM -> 0
                        ThemeMode.LIGHT -> 1
                        ThemeMode.DARK -> 2
                    },
                    dropdownColors = solidDropdownColors,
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
            }
        }

        item {
            MiuixSectionTitle(text = strings.backupRestoreSection)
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
            MiuixSectionTitle(text = strings.diagSectionTitle)
            Card(modifier = Modifier.fillMaxWidth()) {
                AppPickerEntryRow(
                    title = strings.diagEntryTitle,
                    summary = strings.diagEntryDesc,
                    valueText = strings.diagEntryBtn,
                    onClick = onOpenDiagnostics,
                )
            }
        }

        item {
            MiuixSectionTitle(text = strings.languageSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                OverlayDropdownPreference(
                    title = strings.languageTitle,
                    items = languageOptions,
                    selectedIndex = languageEntries.indexOfFirst { it.first == state.settings.language }.coerceAtLeast(0),
                    dropdownColors = if (state.settings.hasGlobalBackground) {
                        DropdownDefaults.dropdownColors(
                            containerColor = MiuixTheme.colorScheme.background,
                        )
                    } else {
                        DropdownDefaults.dropdownColors()
                    },
                    onSelectedIndexChange = { idx ->
                        val lang = languageEntries.getOrNull(idx)?.first ?: AppLanguage.SYSTEM
                        actions.onChangeLanguage(lang)
                    },
                )
            }
        }

        item {
            MiuixSectionTitle(text = strings.authorSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                MiuixInfoRow(
                    label = strings.authorLabel,
                    value = "Đoctor",
                    onClick = {
                        val now = SystemClock.elapsedRealtime()
                        val nextTaps = if (now - authorLastTapMs <= 2_500L) authorTapCount + 1 else 1
                        authorLastTapMs = now
                        authorTapCount = nextTaps
                        if (!secretFeedUnlocked) {
                            haptic.performHapticFeedback(
                                if (nextTaps >= 5) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                            )
                            if (nextTaps in 3..4) {
                                CompanionEventBus.emitSecretKnock(nextTaps)
                            } else if (nextTaps >= 5) {
                                secretFeedUnlocked = true
                                CompanionEventBus.emitSecretKnock(5)
                            }
                        }
                    },
                )
                AnimatedVisibility(visible = secretFeedUnlocked) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        val feedSummary = if (secretFeedCount > 0) {
                            "${strings.settingsSecretFeedDesc} · ${String.format(strings.settingsSecretFeedCountFmt, secretFeedCount)}"
                        } else {
                            strings.settingsSecretFeedDesc
                        }
                        AppPickerEntryRow(
                            title = strings.settingsSecretFeedTitle,
                            summary = feedSummary,
                            valueText = strings.settingsSecretFeedBtn,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val nowWall = System.currentTimeMillis()
                                val prevFed = HookPreferences.getCompanionLastFedMs(context)
                                val alreadyFull = prevFed > 0L && (nowWall - prevFed) < COMPANION_ALREADY_FULL_WINDOW_MS
                                val newCount = HookPreferences.recordCompanionFed(context, nowWall)
                                secretFeedCount = newCount
                                CompanionEventBus.emitFed(feedCount = newCount, alreadyFull = alreadyFull)
                            },
                        )
                    }
                }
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
            MiuixSectionTitle(text = strings.aboutSection)
            Card(modifier = Modifier.fillMaxWidth()) {
                val versionDisplay = if (BuildConfig.IS_NIGHTLY_BUILD) {
                    "${BuildConfig.VERSION_NAME}-nightly · ${BuildConfig.GIT_SHA} (${BuildConfig.VERSION_CODE})"
                } else {
                    "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                }
                MiuixInfoRow(strings.versionTitle, versionDisplay)
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = strings.autoUpdateCheckTitle,
                    summary = strings.autoUpdateCheckDesc,
                    checked = state.settings.autoCheckUpdate,
                    onCheckedChange = actions.onChangeAutoCheckUpdate,
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                val channelDropdownColors = if (state.settings.hasGlobalBackground) {
                    DropdownDefaults.dropdownColors(
                        containerColor = MiuixTheme.colorScheme.background,
                    )
                } else {
                    DropdownDefaults.dropdownColors()
                }
                OverlayDropdownPreference(
                    title = strings.updateChannelTitle,
                    summary = strings.updateChannelDesc,
                    items = listOf(strings.updateChannelStable, strings.updateChannelNightly),
                    selectedIndex = if (state.settings.updateChannel == UpdateChannel.NIGHTLY) 1 else 0,
                    dropdownColors = channelDropdownColors,
                    onSelectedIndexChange = { idx ->
                        val next = if (idx == 1) UpdateChannel.NIGHTLY else UpdateChannel.STABLE
                        actions.onChangeUpdateChannel(next)
                    },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = strings.updateGhProxyTitle,
                    summary = strings.updateGhProxyDesc,
                    checked = state.settings.useGhProxy,
                    onCheckedChange = actions.onChangeUseGhProxy,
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
                AppPickerEntryRow(
                    title = strings.welcomeReplayTitle,
                    summary = strings.welcomeReplayDesc,
                    valueText = strings.welcomeReplayBtn,
                    onClick = actions.onReplayWelcome,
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
            MiuixSectionTitle(text = strings.creditsSection)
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
            downloadProgress = state.updateDownloadProgress,
            hasDownloadedApk = state.hasDownloadedUpdateApk,
            onDownloadAndInstall = {
                actions.onDownloadAndInstallUpdate(rel)
            },
            onOpenBrowser = { url ->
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
