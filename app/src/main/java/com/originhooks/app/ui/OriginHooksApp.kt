package com.originhooks.app.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.BackupPreview
import com.originhooks.app.data.BackupRestoreManager
import com.originhooks.app.data.BackupResult
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.ReleaseInfo
import com.originhooks.app.data.RestoreResult
import com.originhooks.app.data.UpdateCheckResult
import com.originhooks.app.data.UpdateChecker
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureBadge
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.HomeCardSticker
import com.originhooks.app.model.ThemeColorSpecOption
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.model.UpdateChannel
import com.originhooks.app.model.ThemePaletteStyleOption
import com.originhooks.app.theme.ThemeMediaStorage
import com.originhooks.app.theme.ThemePackageResult
import com.originhooks.app.ui.miuix.MiuixShell
import com.originhooks.app.workbench.WorkbenchShortcutHelper
import io.github.libxposed.service.XposedService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID

data class OriginHooksUiState(
    val selectedTab: Int,
    val openFeatureSettingsId: String?,
    val settings: AppUiSettings,
    val isLsposedActive: Boolean,
    val grantedScopes: Set<String>,
    val isSystemScopeGranted: Boolean,
    val isDaemonScopeGranted: Boolean,
    val isSystemUiScopeGranted: Boolean,
    val isUpslideScopeGranted: Boolean,
    val isGoogleScopeGranted: Boolean,
    val isGmsScopeGranted: Boolean,
    val isSpsScopeGranted: Boolean,
    val isSystemUiPluginScopeGranted: Boolean,
    val isMusicWidgetScopeGranted: Boolean,
    val isGameCubeScopeGranted: Boolean,
    val isPackageInstallerScopeGranted: Boolean,
    val updateAvailable: ReleaseInfo?,
    val isCheckingUpdate: Boolean,
    val updateStatusMessage: String?,
    val updateDownloadProgress: Int? = null,
    val hasDownloadedUpdateApk: Boolean = false,
    val autoEnableShowTouchesOnBoot: Boolean,
    val otaBlockSpaceNotif: Boolean,
    val otaBlockDeviceNotif: Boolean,
    val wifiFlowShowWifi: Boolean,
    val wifiFlowShowMobile: Boolean,
    val wifiFlowPeriodMode: String,
    val ctsGestureHold: Boolean,
    val ctsCornerSwipe: Boolean,
    val ctsPowerGemini: Boolean,
    val ctsLiveTranslate: Boolean,
    val ctsDeviceSpoof: Boolean,
    val ctsTriggerDelayMs: Int,
    val fcmAllowList: Set<String>,
    val fcmVivoBypass: Boolean,
    val fcmUnfreeze: Boolean,
    val fcmKeepNotif: Boolean,
    val fcmGmsFix: Boolean,
    val fcmHeartbeatSec: Int,
    val fcmReconnectSec: Int,
    val domesticBlockAppStore: Boolean,
    val domesticPreferPlayStore: Boolean,
    val domesticSkipAdbVerify: Boolean,
    val domesticSkipAppListWarn: Boolean,
    val callBannerAllApps: Boolean,
    val wbShowExitButton: Boolean,
    val disableSecureBlockDetect: Boolean,
    val silentRebootBlockInactivity: Boolean,
    val crtEffectStyle: String,
    val crtEffectSpeedOff: Int,
    val crtEffectSpeedOn: Int,
    val crtChromaStrength: Int,
    val frameworkBanner: String,
    val features: List<FeatureRuntimeState>,
    val seenBadgeFeatureIds: Set<String>,
    val pendingApplyFeatureIds: Set<String> = emptySet(),
    val pendingRestorePreview: BackupPreview?,
)

data class OriginHooksActions(
    val onSelectTab: (Int) -> Unit,
    val onOpenFeatureSettings: (String) -> Unit,
    val onCloseFeatureSettings: () -> Unit,
    val onRefresh: () -> Unit,
    val onToggleFeature: (String, Boolean) -> Unit,
    val onToggleAutoEnableShowTouchesOnBoot: (Boolean) -> Unit,
    val onToggleOtaBlockSpaceNotif: (Boolean) -> Unit,
    val onToggleOtaBlockDeviceNotif: (Boolean) -> Unit,
    val onToggleWifiFlowShowWifi: (Boolean) -> Unit,
    val onToggleWifiFlowShowMobile: (Boolean) -> Unit,
    val onChangeWifiFlowPeriodMode: (String) -> Unit,
    val onToggleCtsGestureHold: (Boolean) -> Unit,
    val onToggleCtsCornerSwipe: (Boolean) -> Unit,
    val onToggleCtsPowerGemini: (Boolean) -> Unit,
    val onToggleCtsLiveTranslate: (Boolean) -> Unit,
    val onToggleCtsDeviceSpoof: (Boolean) -> Unit,
    val onChangeCtsTriggerDelayMs: (Int) -> Unit,
    val onTriggerCtsNow: () -> Unit,
    val onToggleFcmPackage: (String, Boolean) -> Unit,
    val onToggleFcmVivoBypass: (Boolean) -> Unit,
    val onToggleFcmUnfreeze: (Boolean) -> Unit,
    val onToggleFcmKeepNotif: (Boolean) -> Unit,
    val onToggleFcmGmsFix: (Boolean) -> Unit,
    val onChangeFcmHeartbeatSec: (Int) -> Unit,
    val onChangeFcmReconnectSec: (Int) -> Unit,
    val onReconnectFcmNow: () -> Unit,
    val onToggleDomesticBlockAppStore: (Boolean) -> Unit,
    val onToggleDomesticPreferPlayStore: (Boolean) -> Unit,
    val onToggleDomesticSkipAdbVerify: (Boolean) -> Unit,
    val onToggleDomesticSkipAppListWarn: (Boolean) -> Unit,
    val onToggleCallBannerAllApps: (Boolean) -> Unit,
    val onToggleWbShowExitButton: (Boolean) -> Unit,
    val onToggleDisableSecureBlockDetect: (Boolean) -> Unit,
    val onToggleSilentRebootBlockInactivity: (Boolean) -> Unit,
    val onChangeCrtEffectStyle: (String) -> Unit,
    val onChangeCrtEffectSpeedOff: (Int) -> Unit,
    val onChangeCrtEffectSpeedOn: (Int) -> Unit,
    val onChangeCrtChromaStrength: (Int) -> Unit,
    val onLaunchWorkbenchNow: () -> Unit,
    val onPinWorkbenchShortcut: () -> Unit,
    val onForceStopPackages: (List<String>) -> Unit,
    val onApplyPendingPackages: (List<String>, Set<String>) -> Unit = { _, _ -> },
    val onDismissPendingApply: () -> Unit = {},
    val onChangeThemeMode: (ThemeMode) -> Unit,
    val onChangeUseMonet: (Boolean) -> Unit,
    val onChangeLanguage: (AppLanguage) -> Unit,
    val onChangeUiScalePercent: (Int) -> Unit,
    val onChangeAutoCheckUpdate: (Boolean) -> Unit,
    val onChangeUpdateChannel: (UpdateChannel) -> Unit = {},
    val onChangeUseGhProxy: (Boolean) -> Unit = {},
    val onUpdateUiSettings: (AppUiSettings) -> Unit,
    val onPickStaticBg: () -> Unit,
    val onPickDynamicBg: () -> Unit,
    val onClearGlobalBg: () -> Unit,
    val onPickHeroBanner: () -> Unit,
    val onPickHeroDynamic: () -> Unit,
    val onClearHeroBg: () -> Unit,
    val onAddSticker: () -> Unit,
    val onDeleteSticker: (String) -> Unit,
    val onExportThemePackage: (Boolean) -> Unit,
    val onImportThemePackage: () -> Unit,
    val onResetTheme: () -> Unit,
    val onCheckUpdates: () -> Unit,
    val onDownloadAndInstallUpdate: (ReleaseInfo) -> Unit = {},
    val onOpenUrl: (String) -> Unit,
    val onRequestBackupExport: () -> Unit,
    val onRequestBackupImport: () -> Unit,
    val onConfirmBackupRestore: () -> Unit,
    val onDismissBackupRestore: () -> Unit,
    val onReplayWelcome: () -> Unit = {},
)

@Composable
fun OriginHooksApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var featureSettingsStackRaw by rememberSaveable { mutableStateOf("") }
    val openFeatureSettingsId = featureSettingsStackRaw
        .substringAfterLast('\n')
        .ifEmpty { null }
    var updateAvailable by remember { mutableStateOf<ReleaseInfo?>(null) }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var updateStatusMessage by remember { mutableStateOf<String?>(null) }
    var updateDownloadProgress by remember { mutableStateOf<Int?>(null) }
    var downloadedUpdateTag by remember { mutableStateOf<String?>(null) }
    var downloadedUpdateFile by remember { mutableStateOf<java.io.File?>(null) }
    var pendingRestorePreview by remember { mutableStateOf<BackupPreview?>(null) }
    var settings by remember { mutableStateOf(HookPreferences.loadUiSettings(context)) }
    var seenBadgeFeatureIds by remember { mutableStateOf(HookPreferences.loadSeenBadgeFeatureIds(context)) }
    var pendingApplyFeatureIds by remember { mutableStateOf(HookPreferences.getPendingApplyFeatureIds(context)) }
    var xposedService by remember { mutableStateOf(OriginHooksApplication.currentService) }
    var features by remember { mutableStateOf(HookPreferences.loadFeatureStates(context, xposedService)) }
    var autoEnableOnBoot by remember {
        mutableStateOf(HookPreferences.isAutoEnableShowTouchesOnBoot(context, xposedService))
    }
    var otaBlockSpaceNotif by remember {
        mutableStateOf(HookPreferences.isOtaBlockSpaceNotif(context, xposedService))
    }
    var otaBlockDeviceNotif by remember {
        mutableStateOf(HookPreferences.isOtaBlockDeviceNotif(context, xposedService))
    }
    var wifiFlowShowWifi by remember {
        mutableStateOf(HookPreferences.isWifiFlowShowWifi(context, xposedService))
    }
    var wifiFlowShowMobile by remember {
        mutableStateOf(HookPreferences.isWifiFlowShowMobile(context, xposedService))
    }
    var wifiFlowPeriodMode by remember {
        mutableStateOf(HookPreferences.getWifiFlowPeriodMode(context, xposedService))
    }
    var ctsGestureHold by remember {
        mutableStateOf(HookPreferences.isCtsGestureHold(context, xposedService))
    }
    var ctsCornerSwipe by remember {
        mutableStateOf(HookPreferences.isCtsCornerSwipe(context, xposedService))
    }
    var ctsPowerGemini by remember {
        mutableStateOf(HookPreferences.isCtsPowerGemini(context, xposedService))
    }
    var ctsLiveTranslate by remember {
        mutableStateOf(HookPreferences.isCtsLiveTranslate(context, xposedService))
    }
    var ctsDeviceSpoof by remember {
        mutableStateOf(HookPreferences.isCtsDeviceSpoof(context, xposedService))
    }
    var ctsTriggerDelayMs by remember {
        mutableIntStateOf(HookPreferences.getCtsTriggerDelayMs(context, xposedService))
    }
    var fcmAllowList by remember {
        mutableStateOf(HookPreferences.getFcmAllowList(context, xposedService))
    }
    var fcmVivoBypass by remember {
        mutableStateOf(HookPreferences.isFcmVivoBypass(context, xposedService))
    }
    var fcmUnfreeze by remember {
        mutableStateOf(HookPreferences.isFcmUnfreeze(context, xposedService))
    }
    var fcmKeepNotif by remember {
        mutableStateOf(HookPreferences.isFcmKeepNotif(context, xposedService))
    }
    var fcmGmsFix by remember {
        mutableStateOf(HookPreferences.isFcmGmsFix(context, xposedService))
    }
    var fcmHeartbeatSec by remember {
        mutableIntStateOf(HookPreferences.getFcmHeartbeatSec(context, xposedService))
    }
    var fcmReconnectSec by remember {
        mutableIntStateOf(HookPreferences.getFcmReconnectSec(context, xposedService))
    }
    var domesticBlockAppStore by remember {
        mutableStateOf(HookPreferences.isDomesticBlockAppStore(context, xposedService))
    }
    var domesticPreferPlayStore by remember {
        mutableStateOf(HookPreferences.isDomesticPreferPlayStore(context, xposedService))
    }
    var domesticSkipAdbVerify by remember {
        mutableStateOf(HookPreferences.isDomesticSkipAdbVerify(context, xposedService))
    }
    var domesticSkipAppListWarn by remember {
        mutableStateOf(HookPreferences.isDomesticSkipAppListWarn(context, xposedService))
    }
    var callBannerAllApps by remember {
        mutableStateOf(HookPreferences.isCallBannerAllApps(context, xposedService))
    }
    var wbShowExitButton by remember {
        mutableStateOf(HookPreferences.isWbShowExitButton(context, xposedService))
    }
    var disableSecureBlockDetect by remember {
        mutableStateOf(HookPreferences.isDisableSecureBlockDetect(context, xposedService))
    }
    var silentRebootBlockInactivity by remember {
        mutableStateOf(HookPreferences.isSilentRebootBlockInactivity(context, xposedService))
    }
    var crtEffectStyle by remember {
        mutableStateOf(HookPreferences.getCrtEffectStyle(context, xposedService))
    }
    var crtEffectSpeedOff by remember {
        mutableIntStateOf(HookPreferences.getCrtEffectSpeedOff(context, xposedService))
    }
    var crtEffectSpeedOn by remember {
        mutableIntStateOf(HookPreferences.getCrtEffectSpeedOn(context, xposedService))
    }
    var crtChromaStrength by remember {
        mutableIntStateOf(HookPreferences.getCrtChromaStrength(context, xposedService))
    }

    fun refreshState(svc: XposedService? = xposedService) {
        xposedService = svc
        features = HookPreferences.loadFeatureStates(context, svc)
        pendingApplyFeatureIds = HookPreferences.getPendingApplyFeatureIds(context)
        autoEnableOnBoot = HookPreferences.isAutoEnableShowTouchesOnBoot(context, svc)
        otaBlockSpaceNotif = HookPreferences.isOtaBlockSpaceNotif(context, svc)
        otaBlockDeviceNotif = HookPreferences.isOtaBlockDeviceNotif(context, svc)
        wifiFlowShowWifi = HookPreferences.isWifiFlowShowWifi(context, svc)
        wifiFlowShowMobile = HookPreferences.isWifiFlowShowMobile(context, svc)
        wifiFlowPeriodMode = HookPreferences.getWifiFlowPeriodMode(context, svc)
        ctsGestureHold = HookPreferences.isCtsGestureHold(context, svc)
        ctsCornerSwipe = HookPreferences.isCtsCornerSwipe(context, svc)
        ctsPowerGemini = HookPreferences.isCtsPowerGemini(context, svc)
        ctsLiveTranslate = HookPreferences.isCtsLiveTranslate(context, svc)
        ctsDeviceSpoof = HookPreferences.isCtsDeviceSpoof(context, svc)
        ctsTriggerDelayMs = HookPreferences.getCtsTriggerDelayMs(context, svc)
        fcmAllowList = HookPreferences.getFcmAllowList(context, svc)
        fcmVivoBypass = HookPreferences.isFcmVivoBypass(context, svc)
        fcmUnfreeze = HookPreferences.isFcmUnfreeze(context, svc)
        fcmKeepNotif = HookPreferences.isFcmKeepNotif(context, svc)
        fcmGmsFix = HookPreferences.isFcmGmsFix(context, svc)
        fcmHeartbeatSec = HookPreferences.getFcmHeartbeatSec(context, svc)
        fcmReconnectSec = HookPreferences.getFcmReconnectSec(context, svc)
        domesticBlockAppStore = HookPreferences.isDomesticBlockAppStore(context, svc)
        domesticPreferPlayStore = HookPreferences.isDomesticPreferPlayStore(context, svc)
        domesticSkipAdbVerify = HookPreferences.isDomesticSkipAdbVerify(context, svc)
        domesticSkipAppListWarn = HookPreferences.isDomesticSkipAppListWarn(context, svc)
        callBannerAllApps = HookPreferences.isCallBannerAllApps(context, svc)
        wbShowExitButton = HookPreferences.isWbShowExitButton(context, svc)
        disableSecureBlockDetect = HookPreferences.isDisableSecureBlockDetect(context, svc)
        silentRebootBlockInactivity = HookPreferences.isSilentRebootBlockInactivity(context, svc)
        crtEffectStyle = HookPreferences.getCrtEffectStyle(context, svc)
        crtEffectSpeedOff = HookPreferences.getCrtEffectSpeedOff(context, svc)
        crtEffectSpeedOn = HookPreferences.getCrtEffectSpeedOn(context, svc)
        crtChromaStrength = HookPreferences.getCrtChromaStrength(context, svc)
    }

    DisposableEffect(Unit) {
        val listener = OriginHooksApplication.ServiceStateListener { svc ->
            refreshState(svc)
        }
        OriginHooksApplication.addListener(listener)
        onDispose { OriginHooksApplication.removeListener(listener) }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                refreshState(OriginHooksApplication.currentService)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val strings = remember(settings.language) {
        when (settings.language) {
            AppLanguage.VI -> VietnameseStrings
            AppLanguage.EN -> EnglishStrings
            AppLanguage.ZH -> ChineseStrings
            AppLanguage.ZH_TW -> TraditionalChineseStrings
            AppLanguage.RU -> RussianStrings
            AppLanguage.UK -> UkrainianStrings
            AppLanguage.ID -> IndonesianStrings
            AppLanguage.TH -> ThaiStrings
            AppLanguage.ES -> SpanishStrings
            AppLanguage.PT -> PortugueseStrings
            AppLanguage.JA -> JapaneseStrings
            AppLanguage.KO -> KoreanStrings
            AppLanguage.SYSTEM -> {
                val loc = Locale.getDefault()
                val lang = loc.language.lowercase(Locale.ROOT)
                val country = loc.country.uppercase(Locale.ROOT)
                val script = loc.script
                when (lang) {
                    "vi" -> VietnameseStrings
                    "zh" -> if (script.equals("Hant", true) || country in setOf("TW", "HK", "MO")) {
                        TraditionalChineseStrings
                    } else {
                        ChineseStrings
                    }
                    "ru" -> RussianStrings
                    "uk" -> UkrainianStrings
                    "id", "in" -> IndonesianStrings
                    "th" -> ThaiStrings
                    "es" -> SpanishStrings
                    "pt" -> PortugueseStrings
                    "ja" -> JapaneseStrings
                    "ko" -> KoreanStrings
                    else -> EnglishStrings
                }
            }
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri != null) {
            when (val res = BackupRestoreManager.exportToUri(context, xposedService, uri)) {
                is BackupResult.Success -> {
                    Toast.makeText(
                        context,
                        "${strings.backupExportSuccessPrefix} (${res.totalItems})",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
                is BackupResult.Failed -> {
                    Toast.makeText(
                        context,
                        "${strings.backupExportFailPrefix}: ${res.reason}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            BackupRestoreManager.inspectBackupUri(context, uri)
                .onSuccess { preview ->
                    pendingRestorePreview = preview
                }
                .onFailure {
                    Toast.makeText(
                        context,
                        strings.backupInvalidFileToast,
                        Toast.LENGTH_LONG,
                    ).show()
                }
        }
    }

    var pendingThemeExportIncludeVideo by remember { mutableStateOf(false) }

    fun applyAndPersistUiSettings(next: AppUiSettings) {
        settings = next
        HookPreferences.saveUiSettings(context, next)
    }

    val staticBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    val copied = ThemeMediaStorage.copyPickedMedia(
                        context = context,
                        uri = uri,
                        slotPrefix = "bg_photo",
                        replaceExistingPath = settings.bgImagePath,
                        fallbackExt = "jpg",
                    )
                    copied.map { path ->
                        if (settings.dynamicBgPath.isNotBlank()) {
                            ThemeMediaStorage.deleteManagedFile(context, settings.dynamicBgPath)
                        }
                        val autoHex = if (settings.extractColorFromBg) {
                            ThemeMediaStorage.extractPaletteSwatches(context, path)
                                .firstOrNull()
                                ?.let { ThemeMediaStorage.argbToHex(it) }
                        } else {
                            null
                        }
                        path to autoHex
                    }
                }
                res.onSuccess { (path, autoHex) ->
                    applyAndPersistUiSettings(
                        settings.copy(
                            bgImagePath = path,
                            dynamicBgPath = "",
                            bgFocusX = 0f,
                            bgFocusY = 0f,
                            bgZoomPercent = 100,
                            bgUpdatedAt = System.currentTimeMillis(),
                            keyColorHex = autoHex ?: settings.keyColorHex,
                            useMonet = if (autoHex != null) true else settings.useMonet,
                        ),
                    )
                    Toast.makeText(context, strings.tsMediaPickedToast, Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "${strings.tsMediaErrorPrefix}: ${err.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val dynamicBgPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    val copied = ThemeMediaStorage.copyPickedMedia(
                        context = context,
                        uri = uri,
                        slotPrefix = "bg_dyn",
                        replaceExistingPath = settings.dynamicBgPath,
                        fallbackExt = "mp4",
                    )
                    copied.map { path ->
                        val autoHex = if (settings.extractColorFromBg) {
                            ThemeMediaStorage.extractPaletteSwatches(context, path)
                                .firstOrNull()
                                ?.let { ThemeMediaStorage.argbToHex(it) }
                        } else {
                            null
                        }
                        path to autoHex
                    }
                }
                res.onSuccess { (path, autoHex) ->
                    applyAndPersistUiSettings(
                        settings.copy(
                            dynamicBgPath = path,
                            bgFocusX = 0f,
                            bgFocusY = 0f,
                            bgZoomPercent = 100,
                            bgUpdatedAt = System.currentTimeMillis(),
                            keyColorHex = autoHex ?: settings.keyColorHex,
                            useMonet = if (autoHex != null) true else settings.useMonet,
                        ),
                    )
                    Toast.makeText(context, strings.tsMediaPickedToast, Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "${strings.tsMediaErrorPrefix}: ${err.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val heroBannerPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    ThemeMediaStorage.copyPickedMedia(
                        context = context,
                        uri = uri,
                        slotPrefix = "hero_photo",
                        replaceExistingPath = settings.heroBannerPath,
                        fallbackExt = "jpg",
                    ).also { copied ->
                        if (copied.isSuccess && settings.heroDynamicPath.isNotBlank()) {
                            ThemeMediaStorage.deleteManagedFile(context, settings.heroDynamicPath)
                        }
                    }
                }
                res.onSuccess { path ->
                    applyAndPersistUiSettings(
                        settings.copy(
                            heroBannerPath = path,
                            heroDynamicPath = "",
                            heroFocusX = 0f,
                            heroFocusY = 0f,
                            heroZoomPercent = 100,
                            bgUpdatedAt = System.currentTimeMillis(),
                        ),
                    )
                    Toast.makeText(context, strings.tsMediaPickedToast, Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "${strings.tsMediaErrorPrefix}: ${err.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val heroDynamicPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    ThemeMediaStorage.copyPickedMedia(
                        context = context,
                        uri = uri,
                        slotPrefix = "hero_dyn",
                        replaceExistingPath = settings.heroDynamicPath,
                        fallbackExt = "mp4",
                    )
                }
                res.onSuccess { path ->
                    applyAndPersistUiSettings(
                        settings.copy(
                            heroDynamicPath = path,
                            heroFocusX = 0f,
                            heroFocusY = 0f,
                            heroZoomPercent = 100,
                            bgUpdatedAt = System.currentTimeMillis(),
                        ),
                    )
                    Toast.makeText(context, strings.tsMediaPickedToast, Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "${strings.tsMediaErrorPrefix}: ${err.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val stickerPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    ThemeMediaStorage.copyPickedMedia(
                        context = context,
                        uri = uri,
                        slotPrefix = "sticker",
                        replaceExistingPath = null,
                        fallbackExt = "png",
                    )
                }
                res.onSuccess { path ->
                    val idx = settings.homeStickers.size
                    val xPos = (0.76f - (idx % 3) * 0.14f).coerceIn(0.18f, 0.86f)
                    val yPos = (0.50f + ((idx % 2) * 0.14f - 0.07f)).coerceIn(0.22f, 0.78f)
                    val newSticker = HomeCardSticker(
                        id = UUID.randomUUID().toString(),
                        fileName = path,
                        xPercent = xPos,
                        yPercent = yPos,
                    )
                    applyAndPersistUiSettings(
                        settings.copy(
                            homeStickers = settings.homeStickers + newSticker,
                            bgUpdatedAt = System.currentTimeMillis(),
                        ),
                    )
                    Toast.makeText(context, strings.tsMediaPickedToast, Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        "${strings.tsMediaErrorPrefix}: ${err.message}",
                        Toast.LENGTH_LONG,
                    ).show()
                }
            }
        }
    }

    val themeExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip"),
    ) { uri ->
        if (uri != null) {
            val includeVideo = pendingThemeExportIncludeVideo
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    ThemeMediaStorage.exportThemePackage(context, settings, uri, includeVideo)
                }
                when (res) {
                    is ThemePackageResult.ExportSuccess -> {
                        Toast.makeText(
                            context,
                            String.format(
                                strings.tsExportSuccessFmt,
                                res.fileCount,
                                ThemeMediaStorage.formatSizeMb(res.bytesWritten),
                            ),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    is ThemePackageResult.Failed -> {
                        Toast.makeText(
                            context,
                            "${strings.backupExportFailPrefix}: ${res.reason}",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    else -> Unit
                }
            }
        }
    }

    val themeImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            coroutineScope.launch {
                val res = withContext(Dispatchers.IO) {
                    ThemeMediaStorage.importThemePackage(context, settings, uri)
                }
                when (res) {
                    is ThemePackageResult.ImportSuccess -> {
                        settings = res.settings
                        Toast.makeText(
                            context,
                            String.format(strings.tsImportSuccessFmt, res.restoredAssets),
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    is ThemePackageResult.Failed -> {
                        Toast.makeText(
                            context,
                            "${strings.backupRestoreFailPrefix}: ${res.reason}",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                    else -> Unit
                }
            }
        }
    }

    fun runUpdateCheck(
        manual: Boolean,
        channelOverride: UpdateChannel = settings.updateChannel,
        proxyOverride: Boolean = settings.useGhProxy,
    ) {
        if (isCheckingUpdate) return
        isCheckingUpdate = true
        if (manual) updateStatusMessage = strings.updateChecking
        coroutineScope.launch {
            when (val res = UpdateChecker.checkForUpdates(channel = channelOverride, useGhProxy = proxyOverride)) {
                is UpdateCheckResult.UpdateAvailable -> {
                    updateAvailable = res.release
                    updateStatusMessage = "${strings.updateAvailablePrefix} ${res.release.tagName}"
                }
                is UpdateCheckResult.UpToDate -> {
                    updateAvailable = null
                    if (manual) {
                        updateStatusMessage = strings.updateUpToDate
                        Toast.makeText(context, strings.updateUpToDate, Toast.LENGTH_SHORT).show()
                    }
                }
                is UpdateCheckResult.Failed -> {
                    if (manual) {
                        updateStatusMessage = "${strings.updateCheckFailed}: ${res.reason}"
                        Toast.makeText(context, strings.updateCheckFailed, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            isCheckingUpdate = false
        }
    }

    // Silent background check once on app launch (when auto-check is enabled in Settings)
    LaunchedEffect(Unit) {
        if (settings.autoCheckUpdate) {
            runUpdateCheck(manual = false)
        }
    }

    val frameworkBanner = remember(xposedService) {
        val svc = xposedService ?: return@remember ""
        runCatching { "${svc.frameworkName} • API ${svc.apiVersion}" }.getOrDefault("LSPosed • API 102")
    }

    val uiState = OriginHooksUiState(
        selectedTab = selectedTab,
        openFeatureSettingsId = openFeatureSettingsId,
        settings = settings,
        isLsposedActive = xposedService != null,
        grantedScopes = HookPreferences.getGrantedScopes(xposedService),
        isSystemScopeGranted = HookPreferences.isSystemScopeGranted(xposedService),
        isDaemonScopeGranted = HookPreferences.isDaemonScopeGranted(xposedService),
        isSystemUiScopeGranted = HookPreferences.isSystemUiScopeGranted(xposedService),
        isUpslideScopeGranted = HookPreferences.isUpslideScopeGranted(xposedService),
        isGoogleScopeGranted = HookPreferences.isGoogleScopeGranted(xposedService),
        isGmsScopeGranted = HookPreferences.isGmsScopeGranted(xposedService),
        isSpsScopeGranted = HookPreferences.isSpsScopeGranted(xposedService),
        isSystemUiPluginScopeGranted = HookPreferences.isSystemUiPluginScopeGranted(xposedService),
        isMusicWidgetScopeGranted = HookPreferences.isMusicWidgetScopeGranted(xposedService),
        isGameCubeScopeGranted = HookPreferences.isGameCubeScopeGranted(xposedService),
        isPackageInstallerScopeGranted = HookPreferences.isPackageInstallerScopeGranted(xposedService),
        updateAvailable = updateAvailable,
        isCheckingUpdate = isCheckingUpdate,
        updateStatusMessage = updateStatusMessage,
        updateDownloadProgress = updateDownloadProgress,
        hasDownloadedUpdateApk = updateAvailable != null &&
            downloadedUpdateTag == updateAvailable?.tagName &&
            downloadedUpdateFile?.isFile == true,
        autoEnableShowTouchesOnBoot = autoEnableOnBoot,
        otaBlockSpaceNotif = otaBlockSpaceNotif,
        otaBlockDeviceNotif = otaBlockDeviceNotif,
        wifiFlowShowWifi = wifiFlowShowWifi,
        wifiFlowShowMobile = wifiFlowShowMobile,
        wifiFlowPeriodMode = wifiFlowPeriodMode,
        ctsGestureHold = ctsGestureHold,
        ctsCornerSwipe = ctsCornerSwipe,
        ctsPowerGemini = ctsPowerGemini,
        ctsLiveTranslate = ctsLiveTranslate,
        ctsDeviceSpoof = ctsDeviceSpoof,
        ctsTriggerDelayMs = ctsTriggerDelayMs,
        fcmAllowList = fcmAllowList,
        fcmVivoBypass = fcmVivoBypass,
        fcmUnfreeze = fcmUnfreeze,
        fcmKeepNotif = fcmKeepNotif,
        fcmGmsFix = fcmGmsFix,
        fcmHeartbeatSec = fcmHeartbeatSec,
        fcmReconnectSec = fcmReconnectSec,
        domesticBlockAppStore = domesticBlockAppStore,
        domesticPreferPlayStore = domesticPreferPlayStore,
        domesticSkipAdbVerify = domesticSkipAdbVerify,
        domesticSkipAppListWarn = domesticSkipAppListWarn,
        callBannerAllApps = callBannerAllApps,
        wbShowExitButton = wbShowExitButton,
        disableSecureBlockDetect = disableSecureBlockDetect,
        silentRebootBlockInactivity = silentRebootBlockInactivity,
        crtEffectStyle = crtEffectStyle,
        crtEffectSpeedOff = crtEffectSpeedOff,
        crtEffectSpeedOn = crtEffectSpeedOn,
        crtChromaStrength = crtChromaStrength,
        frameworkBanner = frameworkBanner,
        features = features,
        seenBadgeFeatureIds = seenBadgeFeatureIds,
        pendingApplyFeatureIds = pendingApplyFeatureIds,
        pendingRestorePreview = pendingRestorePreview,
    )

    val actions = OriginHooksActions(
        onSelectTab = {
            selectedTab = it
            featureSettingsStackRaw = ""
        },
        onOpenFeatureSettings = { featureId ->
            val feature = FeatureRegistry.findById(featureId)
            if (feature != null &&
                (feature.badge == FeatureBadge.NEW || feature.badge == FeatureBadge.FIX) &&
                featureId !in seenBadgeFeatureIds
            ) {
                seenBadgeFeatureIds = HookPreferences.markBadgeSeen(context, featureId)
            }
            val cur = featureSettingsStackRaw
            val top = cur.substringAfterLast('\n')
            if (top != featureId) {
                featureSettingsStackRaw = if (cur.isEmpty()) featureId else "$cur\n$featureId"
            }
        },
        onCloseFeatureSettings = {
            val cur = featureSettingsStackRaw
            val sep = cur.lastIndexOf('\n')
            featureSettingsStackRaw = if (sep > 0) cur.substring(0, sep) else ""
        },
        onRefresh = { refreshState(OriginHooksApplication.currentService) },
        onToggleFeature = { featureId, enabled ->
            val feature = FeatureRegistry.findById(featureId)
            val svc = xposedService
            if (feature != null &&
                HookPreferences.isFeatureHookReady(svc, feature) &&
                HookPreferences.isFeatureSupportedOnCurrentOs(feature)
            ) {
                HookPreferences.setFeatureEnabled(context, svc, featureId, enabled)
                com.originhooks.app.ui.home.CompanionEventBus.emitFeatureToggle(
                    featureId = feature.id,
                    featureTitle = feature.titleProvider(strings),
                    category = feature.category,
                    enabled = enabled,
                )
            }
            refreshState(svc)
        },
        onToggleAutoEnableShowTouchesOnBoot = { enabled ->
            val svc = xposedService
            if (HookPreferences.isSystemScopeGranted(svc)) {
                HookPreferences.setAutoEnableShowTouchesOnBoot(context, svc, enabled)
                autoEnableOnBoot = enabled
            }
        },
        onToggleOtaBlockSpaceNotif = { enabled ->
            HookPreferences.setOtaBlockSpaceNotif(context, xposedService, enabled)
            otaBlockSpaceNotif = enabled
        },
        onToggleOtaBlockDeviceNotif = { enabled ->
            HookPreferences.setOtaBlockDeviceNotif(context, xposedService, enabled)
            otaBlockDeviceNotif = enabled
        },
        onToggleWifiFlowShowWifi = { enabled ->
            HookPreferences.setWifiFlowShowWifi(context, xposedService, enabled)
            wifiFlowShowWifi = enabled
        },
        onToggleWifiFlowShowMobile = { enabled ->
            HookPreferences.setWifiFlowShowMobile(context, xposedService, enabled)
            wifiFlowShowMobile = enabled
        },
        onChangeWifiFlowPeriodMode = { mode ->
            HookPreferences.setWifiFlowPeriodMode(context, xposedService, mode)
            wifiFlowPeriodMode = mode
        },
        onToggleCtsGestureHold = { enabled ->
            HookPreferences.setCtsGestureHold(context, xposedService, enabled)
            ctsGestureHold = enabled
        },
        onToggleCtsCornerSwipe = { enabled ->
            HookPreferences.setCtsCornerSwipe(context, xposedService, enabled)
            ctsCornerSwipe = enabled
        },
        onToggleCtsPowerGemini = { enabled ->
            HookPreferences.setCtsPowerGemini(context, xposedService, enabled)
            ctsPowerGemini = enabled
        },
        onToggleCtsLiveTranslate = { enabled ->
            HookPreferences.setCtsLiveTranslate(context, xposedService, enabled)
            ctsLiveTranslate = enabled
        },
        onToggleCtsDeviceSpoof = { enabled ->
            HookPreferences.setCtsDeviceSpoof(context, xposedService, enabled)
            ctsDeviceSpoof = enabled
        },
        onChangeCtsTriggerDelayMs = { delayMs ->
            HookPreferences.setCtsTriggerDelayMs(context, xposedService, delayMs)
            ctsTriggerDelayMs = delayMs
        },
        onTriggerCtsNow = {
            val ok = HookPreferences.requestTriggerCts(xposedService)
            Toast.makeText(
                context,
                if (ok) strings.ctsTriggeredToast else strings.ctsTriggerFailToast,
                Toast.LENGTH_SHORT,
            ).show()
        },
        onToggleFcmPackage = { pkg, enabled ->
            val updated = if (enabled) fcmAllowList + pkg else fcmAllowList - pkg
            HookPreferences.setFcmAllowList(context, xposedService, updated)
            fcmAllowList = updated
        },
        onToggleFcmVivoBypass = { enabled ->
            HookPreferences.setFcmVivoBypass(context, xposedService, enabled)
            fcmVivoBypass = enabled
        },
        onToggleFcmUnfreeze = { enabled ->
            HookPreferences.setFcmUnfreeze(context, xposedService, enabled)
            fcmUnfreeze = enabled
        },
        onToggleFcmKeepNotif = { enabled ->
            HookPreferences.setFcmKeepNotif(context, xposedService, enabled)
            fcmKeepNotif = enabled
        },
        onToggleFcmGmsFix = { enabled ->
            HookPreferences.setFcmGmsFix(context, xposedService, enabled)
            fcmGmsFix = enabled
        },
        onChangeFcmHeartbeatSec = { sec ->
            HookPreferences.setFcmHeartbeatSec(context, xposedService, sec)
            fcmHeartbeatSec = sec
        },
        onChangeFcmReconnectSec = { sec ->
            HookPreferences.setFcmReconnectSec(context, xposedService, sec)
            fcmReconnectSec = sec
        },
        onReconnectFcmNow = {
            val ok = HookPreferences.requestFcmReconnect(xposedService)
            Toast.makeText(
                context,
                if (ok) strings.fcmReconnectSentToast else strings.fcmReconnectFailToast,
                Toast.LENGTH_SHORT,
            ).show()
        },
        onToggleDomesticBlockAppStore = { enabled ->
            HookPreferences.setDomesticBlockAppStore(context, xposedService, enabled)
            domesticBlockAppStore = enabled
        },
        onToggleDomesticPreferPlayStore = { enabled ->
            HookPreferences.setDomesticPreferPlayStore(context, xposedService, enabled)
            domesticPreferPlayStore = enabled
        },
        onToggleDomesticSkipAdbVerify = { enabled ->
            HookPreferences.setDomesticSkipAdbVerify(context, xposedService, enabled)
            domesticSkipAdbVerify = enabled
        },
        onToggleDomesticSkipAppListWarn = { enabled ->
            HookPreferences.setDomesticSkipAppListWarn(context, xposedService, enabled)
            domesticSkipAppListWarn = enabled
        },
        onToggleCallBannerAllApps = { enabled ->
            HookPreferences.setCallBannerAllApps(context, xposedService, enabled)
            callBannerAllApps = enabled
        },
        onToggleWbShowExitButton = { enabled ->
            HookPreferences.setWbShowExitButton(context, xposedService, enabled)
            wbShowExitButton = enabled
        },
        onToggleDisableSecureBlockDetect = { enabled ->
            HookPreferences.setDisableSecureBlockDetect(context, xposedService, enabled)
            disableSecureBlockDetect = enabled
        },
        onToggleSilentRebootBlockInactivity = { enabled ->
            HookPreferences.setSilentRebootBlockInactivity(context, xposedService, enabled)
            silentRebootBlockInactivity = enabled
        },
        onChangeCrtEffectStyle = { style ->
            HookPreferences.setCrtEffectStyle(context, xposedService, style)
            crtEffectStyle = style
        },
        onChangeCrtEffectSpeedOff = { speed ->
            HookPreferences.setCrtEffectSpeedOff(context, xposedService, speed)
            crtEffectSpeedOff = speed
        },
        onChangeCrtEffectSpeedOn = { speed ->
            HookPreferences.setCrtEffectSpeedOn(context, xposedService, speed)
            crtEffectSpeedOn = speed
        },
        onChangeCrtChromaStrength = { strength ->
            HookPreferences.setCrtChromaStrength(context, xposedService, strength)
            crtChromaStrength = strength
        },
        onLaunchWorkbenchNow = {
            val ok = HookPreferences.isSystemScopeGranted(xposedService) &&
                HookPreferences.isSystemUiScopeGranted(xposedService) &&
                WorkbenchShortcutHelper.launchWorkbenchNow(context)
            Toast.makeText(
                context,
                if (ok) strings.wbLaunchSentToast else strings.wbLaunchFailToast,
                Toast.LENGTH_SHORT,
            ).show()
        },
        onPinWorkbenchShortcut = {
            val msg = when (
                WorkbenchShortcutHelper.requestPinShortcut(
                    context = context,
                    shortLabel = strings.wbShortcutShortLabel,
                    longLabel = strings.wbShortcutLongLabel,
                )
            ) {
                WorkbenchShortcutHelper.PinResult.REQUESTED -> strings.wbPinRequestedToast
                WorkbenchShortcutHelper.PinResult.ALREADY_PINNED -> strings.wbPinAlreadyToast
                WorkbenchShortcutHelper.PinResult.UNSUPPORTED -> strings.wbPinUnsupportedToast
                WorkbenchShortcutHelper.PinResult.FAILED -> strings.wbPinUnsupportedToast
            }
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        },
        onApplyPendingPackages = { packages, featureIds ->
            val clean = packages.filter { it.isNotBlank() }.distinct()
            if (clean.isNotEmpty()) {
                val sysUiCooldown = if (FeatureRegistry.PKG_SYSTEMUI in clean) {
                    HookPreferences.remainingSystemUiRestartCooldownSec()
                } else {
                    0
                }
                if (sysUiCooldown > 0) {
                    Toast.makeText(
                        context,
                        strings.sysUiRestartCooldownFmt.format(sysUiCooldown),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    val dispatched = HookPreferences.requestForceStop(xposedService, clean)
                    if (dispatched) {
                        HookPreferences.clearPendingApplyFeatureIds(context, featureIds)
                        pendingApplyFeatureIds = HookPreferences.getPendingApplyFeatureIds(context)
                        Toast.makeText(
                            context,
                            "${strings.actionForceStopSentPrefix} ${clean.joinToString(", ")}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        Toast.makeText(context, strings.actionForceStopFallbackToast, Toast.LENGTH_LONG).show()
                        runCatching {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", clean.first(), null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }
                }
            }
        },
        onDismissPendingApply = {
            HookPreferences.clearAllPendingApplyFeatureIds(context)
            pendingApplyFeatureIds = emptySet()
        },
        onForceStopPackages = { packages ->
            val clean = packages.filter { it.isNotBlank() }.distinct()
            if (clean.isNotEmpty()) {
                val sysUiCooldown = if (FeatureRegistry.PKG_SYSTEMUI in clean) {
                    HookPreferences.remainingSystemUiRestartCooldownSec()
                } else {
                    0
                }
                if (sysUiCooldown > 0) {
                    Toast.makeText(
                        context,
                        strings.sysUiRestartCooldownFmt.format(sysUiCooldown),
                        Toast.LENGTH_LONG,
                    ).show()
                } else {
                    val dispatched = HookPreferences.requestForceStop(xposedService, clean)
                    if (dispatched) {
                        Toast.makeText(
                            context,
                            "${strings.actionForceStopSentPrefix} ${clean.joinToString(", ")}",
                            Toast.LENGTH_SHORT,
                        ).show()
                    } else {
                        Toast.makeText(context, strings.actionForceStopFallbackToast, Toast.LENGTH_LONG).show()
                        runCatching {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", clean.first(), null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                    }
                }
            }
        },
        onChangeThemeMode = { mode ->
            HookPreferences.saveThemeMode(context, mode)
            settings = settings.copy(themeMode = mode)
        },
        onChangeUseMonet = { useMonet ->
            val updated = if (useMonet) {
                settings.copy(useMonet = true)
            } else {
                settings.copy(
                    useMonet = false,
                    keyColorHex = "",
                    extractColorFromBg = false,
                )
            }
            applyAndPersistUiSettings(updated)
        },
        onChangeLanguage = { lang ->
            HookPreferences.saveLanguage(context, lang)
            settings = settings.copy(language = lang)
        },
        onChangeUiScalePercent = { percent ->
            val clamped = percent.coerceIn(75, 125)
            HookPreferences.saveUiScalePercent(context, clamped)
            settings = settings.copy(uiScalePercent = clamped)
        },
        onChangeAutoCheckUpdate = { enabled ->
            HookPreferences.saveAutoCheckUpdate(context, enabled)
            settings = settings.copy(autoCheckUpdate = enabled)
        },
        onChangeUpdateChannel = { channel ->
            HookPreferences.saveUpdateChannel(context, channel)
            settings = settings.copy(updateChannel = channel)
            updateAvailable = null
            updateStatusMessage = null
            downloadedUpdateTag = null
            downloadedUpdateFile = null
        },
        onChangeUseGhProxy = { enabled ->
            HookPreferences.saveUseGhProxy(context, enabled)
            settings = settings.copy(useGhProxy = enabled)
            updateAvailable?.let { rel ->
                val direct = rel.directApkDownloadUrl
                if (direct != null) {
                    updateAvailable = rel.copy(
                        apkDownloadUrl = if (enabled) UpdateChecker.proxifyUrl(direct) else direct,
                        viaProxy = enabled,
                    )
                }
            }
        },
        onUpdateUiSettings = { next ->
            applyAndPersistUiSettings(next)
        },
        onPickStaticBg = {
            runCatching { staticBgPickerLauncher.launch(arrayOf("image/*")) }
        },
        onPickDynamicBg = {
            runCatching {
                dynamicBgPickerLauncher.launch(arrayOf("video/*", "image/gif", "image/webp"))
            }
        },
        onClearGlobalBg = {
            val oldPhoto = settings.bgImagePath
            val oldDyn = settings.dynamicBgPath
            applyAndPersistUiSettings(
                settings.copy(
                    bgImagePath = "",
                    dynamicBgPath = "",
                    bgFocusX = 0f,
                    bgFocusY = 0f,
                    bgZoomPercent = 100,
                    bgUpdatedAt = System.currentTimeMillis(),
                ),
            )
            coroutineScope.launch(Dispatchers.IO) {
                ThemeMediaStorage.deleteManagedFile(context, oldPhoto)
                ThemeMediaStorage.deleteManagedFile(context, oldDyn)
            }
        },
        onPickHeroBanner = {
            runCatching { heroBannerPickerLauncher.launch(arrayOf("image/*")) }
        },
        onPickHeroDynamic = {
            runCatching {
                heroDynamicPickerLauncher.launch(arrayOf("video/*", "image/gif", "image/webp"))
            }
        },
        onClearHeroBg = {
            val oldBanner = settings.heroBannerPath
            val oldDyn = settings.heroDynamicPath
            applyAndPersistUiSettings(
                settings.copy(
                    heroBannerPath = "",
                    heroDynamicPath = "",
                    heroFocusX = 0f,
                    heroFocusY = 0f,
                    heroZoomPercent = 100,
                    bgUpdatedAt = System.currentTimeMillis(),
                ),
            )
            coroutineScope.launch(Dispatchers.IO) {
                ThemeMediaStorage.deleteManagedFile(context, oldBanner)
                ThemeMediaStorage.deleteManagedFile(context, oldDyn)
            }
        },
        onAddSticker = {
            runCatching {
                stickerPickerLauncher.launch(arrayOf("image/png", "image/webp", "image/gif", "image/*"))
            }
        },
        onDeleteSticker = { stickerId ->
            val target = settings.homeStickers.firstOrNull { it.id == stickerId }
            applyAndPersistUiSettings(
                settings.copy(
                    homeStickers = settings.homeStickers.filterNot { it.id == stickerId },
                    bgUpdatedAt = System.currentTimeMillis(),
                ),
            )
            if (target != null) {
                coroutineScope.launch(Dispatchers.IO) {
                    ThemeMediaStorage.deleteManagedFile(context, target.fileName)
                    if (target.originalFileName.isNotBlank() && target.originalFileName != target.fileName) {
                        ThemeMediaStorage.deleteManagedFile(context, target.originalFileName)
                    }
                }
            }
        },
        onExportThemePackage = { includeVideo ->
            pendingThemeExportIncludeVideo = includeVideo
            runCatching {
                themeExportLauncher.launch(ThemeMediaStorage.defaultThemePackageFileName())
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "${strings.backupExportFailPrefix}: ${err.message}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
        onImportThemePackage = {
            runCatching {
                themeImportLauncher.launch(arrayOf("application/zip", "application/octet-stream", "*/*"))
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "${strings.backupRestoreFailPrefix}: ${err.message}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
        onResetTheme = {
            val reset = AppUiSettings(
                uiStyle = AppUiStyle.MIUIX,
                themeMode = ThemeMode.SYSTEM,
                useMonet = false,
                language = settings.language,
                autoCheckUpdate = settings.autoCheckUpdate,
                updateChannel = settings.updateChannel,
                useGhProxy = settings.useGhProxy,
                keyColorHex = "",
                customTextColorHex = "",
                pureBlack = false,
                paletteStyle = ThemePaletteStyleOption.TONAL_SPOT,
                colorSpec = ThemeColorSpecOption.SPEC_2021,
                extractColorFromBg = false,
                floatingBottomBar = false,
                featuresGridLayout = false,
                uiScalePercent = 100,
            )
            applyAndPersistUiSettings(reset)
            coroutineScope.launch(Dispatchers.IO) {
                ThemeMediaStorage.clearAllThemeMedia(context)
            }
            Toast.makeText(context, strings.themeStudioResetDoneToast, Toast.LENGTH_SHORT).show()
        },
        onCheckUpdates = { runUpdateCheck(manual = true) },
        onDownloadAndInstallUpdate = { rel ->
            if (updateDownloadProgress != null) {
                // Already downloading
            } else if (downloadedUpdateTag == rel.tagName && downloadedUpdateFile?.isFile == true) {
                val launched = runCatching {
                    UpdateChecker.launchApkInstaller(context, downloadedUpdateFile!!)
                }.getOrDefault(false)
                if (!launched) {
                    Toast.makeText(context, strings.updateGrantInstallPermToast, Toast.LENGTH_LONG).show()
                }
            } else if (rel.apkDownloadUrl == null && rel.directApkDownloadUrl == null) {
                runCatching {
                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(rel.htmlUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                }
            } else {
                updateDownloadProgress = 0
                coroutineScope.launch {
                    val result = UpdateChecker.downloadApkToCache(
                        context = context,
                        release = rel,
                        preferGhProxy = settings.useGhProxy,
                        onProgress = { pct ->
                            coroutineScope.launch { updateDownloadProgress = pct }
                        },
                    )
                    updateDownloadProgress = null
                    if (result.isSuccess) {
                        val file = result.getOrThrow()
                        downloadedUpdateTag = rel.tagName
                        downloadedUpdateFile = file
                        val launched = runCatching {
                            UpdateChecker.launchApkInstaller(context, file)
                        }.getOrDefault(false)
                        if (!launched) {
                            Toast.makeText(context, strings.updateGrantInstallPermToast, Toast.LENGTH_LONG).show()
                        }
                    } else {
                        val reason = result.exceptionOrNull()?.message ?: "unknown"
                        Toast.makeText(
                            context,
                            "${strings.updateDownloadFailedToast}: $reason",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        },
        onOpenUrl = { url ->
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            }
        },
        onRequestBackupExport = {
            runCatching {
                backupExportLauncher.launch(BackupRestoreManager.defaultBackupFileName())
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "${strings.backupExportFailPrefix}: ${err.message}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
        onRequestBackupImport = {
            runCatching {
                backupImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            }.onFailure { err ->
                Toast.makeText(
                    context,
                    "${strings.backupRestoreFailPrefix}: ${err.message}",
                    Toast.LENGTH_LONG,
                ).show()
            }
        },
        onConfirmBackupRestore = {
            val preview = pendingRestorePreview
            pendingRestorePreview = null
            if (preview != null) {
                when (val res = BackupRestoreManager.restoreFromPreview(context, xposedService, preview)) {
                    is RestoreResult.Success -> {
                        settings = HookPreferences.loadUiSettings(context)
                        refreshState(xposedService)
                        val total = res.hookCount + res.uiCount
                        val msg = if (res.syncedToLsposed) {
                            "${strings.backupRestoreSuccessPrefix} ($total)"
                        } else {
                            "${strings.backupRestoreSuccessPrefix} ($total) ${strings.backupRestoreLocalOnlyNote}"
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                    is RestoreResult.Failed -> {
                        Toast.makeText(
                            context,
                            "${strings.backupRestoreFailPrefix}: ${res.reason}",
                            Toast.LENGTH_LONG,
                        ).show()
                    }
                }
            }
        },
        onDismissBackupRestore = { pendingRestorePreview = null },
    )

    val baseDensity = LocalDensity.current
    val scaleFactor = settings.uiScalePercent.coerceIn(75, 125) / 100f
    val appDensity = remember(baseDensity, scaleFactor) {
        Density(
            density = baseDensity.density * scaleFactor,
            fontScale = baseDensity.fontScale,
        )
    }

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalDensity provides appDensity,
    ) {
        MiuixShell(
            state = uiState,
            actions = actions,
        )
    }
}
