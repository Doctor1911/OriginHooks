package com.originhooks.app.xposed

import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.xposed.diag.HookImpactReporter
import com.originhooks.app.xposed.handlers.AutoBypassChargeHook
import com.originhooks.app.xposed.handlers.AutoEnableShowTouchesBootHook
import com.originhooks.app.xposed.handlers.BlockDomesticPromptsHook
import com.originhooks.app.xposed.handlers.BlockSilentRebootHook
import com.originhooks.app.xposed.handlers.BlockVivoOtaHook
import com.originhooks.app.xposed.handlers.HideDeviceAdminsHook
import com.originhooks.app.xposed.handlers.HideRotationSuggestionHook
import com.originhooks.app.xposed.handlers.ClipboardOverlayHook
import com.originhooks.app.xposed.handlers.CompactCallHeadsUpHook
import com.originhooks.app.xposed.handlers.CorePatchHook
import com.originhooks.app.xposed.handlers.InstallerLockerHook
import com.originhooks.app.xposed.handlers.CtsFrameworkHook
import com.originhooks.app.xposed.handlers.CtsGoogleAppHook
import com.originhooks.app.xposed.handlers.CtsSystemUiHomeHook
import com.originhooks.app.xposed.handlers.CtsVivoGestureHook
import com.originhooks.app.xposed.handlers.UpslideEarlyBackFixHook
import com.originhooks.app.xposed.handlers.UpslideEarlyBackSysServerHook
import com.originhooks.app.xposed.handlers.UpslideEarlyBackSysUiHook
import com.originhooks.app.xposed.handlers.CustomStatusBarHook
import com.originhooks.app.xposed.handlers.DisableBgNetRestrictHook
import com.originhooks.app.xposed.handlers.DisableFlagSecureHook
import com.originhooks.app.xposed.handlers.FcmFixGmsHook
import com.originhooks.app.xposed.handlers.FcmFixSystemHook
import com.originhooks.app.xposed.handlers.ForceFreeformAllAppsHook
import com.originhooks.app.xposed.handlers.ForceStopBridgeHook
import com.originhooks.app.xposed.handlers.HideDevModeHoodSystemUiHook
import com.originhooks.app.xposed.handlers.HideDevModeNotifSystemHook
import com.originhooks.app.xposed.handlers.IslandAllAppsHook
import com.originhooks.app.xposed.handlers.IslandMusicWaveRealHook
import com.originhooks.app.xposed.handlers.FlashNotificationHook
import com.originhooks.app.xposed.handlers.RogRealtimeHudHook
import com.originhooks.app.xposed.handlers.IslandSpringAnimHook
import com.originhooks.app.xposed.handlers.KeepLockscreenNotifHook
import com.originhooks.app.xposed.handlers.MusicIslandHook
import com.originhooks.app.xposed.handlers.MusicPlayPanelHook
import com.originhooks.app.xposed.handlers.SafeMediaVolumeUnlockHook
import com.originhooks.app.xposed.handlers.SysNotifUnlockUiHook
import com.originhooks.app.xposed.handlers.MultiAudioFocusHook
import com.originhooks.app.xposed.handlers.MultiFreeformHook
import com.originhooks.app.xposed.handlers.PerAppHeadsUpBlockHook
import com.originhooks.app.xposed.handlers.RecentsStealthKeepAliveHook
import com.originhooks.app.xposed.handlers.SmartShotShowTouchesHook
import com.originhooks.app.xposed.handlers.StrongAuthTimeoutHook
import com.originhooks.app.xposed.handlers.SystemUiAiToHistoryHook
import com.originhooks.app.xposed.handlers.SystemUiWifiFlowHook
import com.originhooks.app.xposed.handlers.TouchDotSystemHook
import com.originhooks.app.xposed.handlers.UniversalBadgeHook
import com.originhooks.app.xposed.handlers.UniversalBadgeSystemUiHook
import com.originhooks.app.xposed.handlers.UnlockCnGmsHook
import com.originhooks.app.xposed.handlers.UnlockThirdPartyLauncherHook
import com.originhooks.app.xposed.handlers.KeepAccessibilityHook
import com.originhooks.app.xposed.handlers.DisableHdrBoostHook
import com.originhooks.app.xposed.handlers.VideoDisplayEnhanceHook
import com.originhooks.app.xposed.handlers.RandomPinPadHook
import com.originhooks.app.xposed.handlers.StatusBarDoubleTapHook
import com.originhooks.app.xposed.handlers.CleanPackageInstallerHook
import com.originhooks.app.xposed.handlers.CrtScreenOffHook
import com.originhooks.app.xposed.handlers.GameCubeFiCustomHook
import com.originhooks.app.xposed.handlers.launcher.LauncherCompatResolver
import com.originhooks.app.xposed.handlers.launcher.LauncherHomePillHook
import com.originhooks.app.xposed.handlers.launcher.LauncherIconSizeHook
import com.originhooks.app.xposed.handlers.launcher.LauncherPixelHomeHook
import com.originhooks.app.xposed.handlers.launcher.LauncherShakePhysicsHook
import com.originhooks.app.xposed.handlers.launcher.LauncherWorkProfileFixHook
import com.originhooks.app.xposed.handlers.launcher.RecentsRamInfoHook
import com.originhooks.app.xposed.handlers.freestyle.FreestyleControlCenterHook
import com.originhooks.app.xposed.handlers.sysui.CenteredNotifClockHook
import com.originhooks.app.xposed.handlers.sysui.ControlCenterMediaArtFillHook
import com.originhooks.app.xposed.handlers.sysui.MaterialNotificationsHook
import com.originhooks.app.xposed.handlers.sysui.PopOutButtonsHook
import com.originhooks.app.xposed.handlers.sysui.VolumeDialogStyleHook
import com.originhooks.app.xposed.handlers.GameCubeGpuPanelHook
import com.originhooks.app.xposed.handlers.GameCubeMonsterPlusHook
import com.originhooks.app.xposed.handlers.GameCubePanelTempsHook
import com.originhooks.app.xposed.handlers.GameCubePerfStatsHook
import com.originhooks.app.xposed.handlers.GameCubeSrCustomHook
import com.originhooks.app.xposed.handlers.GameCubeTouchRateHook
import com.originhooks.app.xposed.handlers.GameCubeUnlockHook
import com.originhooks.app.xposed.handlers.GameCubeVaaMemcHook
import com.originhooks.app.xposed.handlers.GameWatchMemcThermalHook
import com.originhooks.app.xposed.handlers.LowBatteryUnlockHook
import com.originhooks.app.xposed.handlers.NoStorageRestrictHook
import com.originhooks.app.xposed.handlers.RefreshRateLockHook
import com.originhooks.app.xposed.handlers.SystemGameUnlockHook
import org.luckypray.dexkit.DexKitBridge
import com.originhooks.app.xposed.handlers.DualSimSignalStackHook
import com.originhooks.app.xposed.handlers.AodMusicCoverHook
import com.originhooks.app.xposed.handlers.NightPearlAodMusicHook
import com.originhooks.app.xposed.handlers.BiometricPromptFpIconHook
import com.originhooks.app.xposed.handlers.CustomFingerprintIconHook
import com.originhooks.app.xposed.handlers.ExtinguishGameCubeHook
import com.originhooks.app.xposed.handlers.PerfBenchmarkGameCubeHook
import com.originhooks.app.xposed.handlers.ExtinguishSystemHook
import com.originhooks.app.xposed.handlers.ExtinguishUiHook
import com.originhooks.app.xposed.handlers.IslandGlowHook
import com.originhooks.app.xposed.handlers.IslandLauncherHook
import com.originhooks.app.xposed.handlers.LauncherCylinderHook
import com.originhooks.app.xposed.handlers.LauncherGenieAnimHook
import com.originhooks.app.xposed.handlers.GoogleFeedLauncherHook
import com.originhooks.app.xposed.handlers.IslandLyricStripHook
import com.originhooks.app.xposed.handlers.PlayerLyricsFontHook
import com.originhooks.app.xposed.handlers.PlayerLyricsHook
import com.originhooks.app.xposed.handlers.IslandSystemEventsHook
import com.originhooks.app.xposed.handlers.KeyguardBouncerElasticHook
import com.originhooks.app.xposed.handlers.LockscreenLiquidHook
import com.originhooks.app.xposed.handlers.LockscreenClockTemplatesHook
import com.originhooks.app.xposed.handlers.KsuHideJailbreakHook
import com.originhooks.app.xposed.handlers.LockIslandHook
import com.originhooks.app.xposed.handlers.LsposedIslandHook
import com.originhooks.app.xposed.handlers.MusicCoverFlipHook
import com.originhooks.app.xposed.handlers.NotificationGapFixHook
import com.originhooks.app.xposed.handlers.AospPowerMenuHook
import com.originhooks.app.xposed.handlers.PowerMenuHook
import com.originhooks.app.xposed.handlers.SettingsCaskScrollHook
import com.originhooks.app.xposed.handlers.SettingsHomeEntryHook
import com.originhooks.app.xposed.handlers.SoftRebootFrameworkHook
import com.originhooks.app.xposed.handlers.SystemFontHook
import com.originhooks.app.xposed.handlers.VivoPrivacyControlHook
import com.originhooks.app.xposed.handlers.WindowStyleLauncherHook
import com.originhooks.app.xposed.handlers.WindowStyleLockscreenHook
import com.originhooks.app.xposed.handlers.WindowStyleMoodCubeHook
import com.originhooks.app.xposed.diag.DiagnosticXposedInterface
import com.originhooks.app.xposed.diag.HookDiagnosticTracker
import com.originhooks.app.xposed.workbench.WorkbenchAppFilterHook
import com.originhooks.app.xposed.workbench.WorkbenchDesktopEntry
import com.originhooks.app.xposed.workbench.WorkbenchGates
import com.originhooks.app.xposed.workbench.WorkbenchLauncherEntryHook
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.util.Collections
import java.util.WeakHashMap

/**
 * Modern libxposed API 102 (minApiVersion=101) entry point for OriginHooks with Hot Reload support.
 */
class OriginHooksModule : XposedModule() {

    @Volatile
    private var remotePrefs: SharedPreferences? = null
    @Volatile
    private var shouldListenPrefs: Boolean = false
    @Volatile
    private var prefListenerRegistered: Boolean = false
    @Volatile
    private var diagListenerRegistered: Boolean = false
    @Volatile
    private var tornDownForHotReload: Boolean = false
    private val moduleMainHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var isSystemServerProcess: Boolean = false
    @Volatile
    private var currentProcessName: String = ""
    @Volatile
    private var systemClassLoader: ClassLoader? = null
    @Volatile
    private var loadedPackageName: String? = null
    @Volatile
    private var loadedPackageClassLoader: ClassLoader? = null
    @Volatile
    private var loadedAppInfo: ApplicationInfo? = null
    @Volatile
    private var fingerprintUiClassLoader: ClassLoader? = null
    @Volatile
    private var fingerprintUiAppInfo: ApplicationInfo? = null
    private val discoveredSystemUiPluginClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val discoveredMusicWidgetClassLoaders: MutableMap<ClassLoader, String> =
        Collections.synchronizedMap(WeakHashMap())
    private val discoveredNightPearlPluginClassLoaders: MutableMap<ClassLoader, String> =
        Collections.synchronizedMap(WeakHashMap())
    private val discoveredQuickstepPluginClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    private var touchDotHook: TouchDotSystemHook? = null
    private var autoEnableShowTouchesHook: AutoEnableShowTouchesBootHook? = null
    private var bgNetRestrictHook: DisableBgNetRestrictHook? = null
    private var forceStopHook: ForceStopBridgeHook? = null
    private var hideDevNotifHook: HideDevModeNotifSystemHook? = null
    private var ctsFrameworkHook: CtsFrameworkHook? = null
    private var fcmFixSystemHook: FcmFixSystemHook? = null
    private var fcmFixGmsHook: FcmFixGmsHook? = null
    private var launcherUnlockHook: UnlockThirdPartyLauncherHook? = null
    private var domesticPromptsHook: BlockDomesticPromptsHook? = null
    private var aiToHistoryHook: SystemUiAiToHistoryHook? = null
    private var wifiFlowHook: SystemUiWifiFlowHook? = null
    private var clipboardOverlayHook: ClipboardOverlayHook? = null
    private var compactCallBannerHook: CompactCallHeadsUpHook? = null
    private var disableFlagSecureHook: DisableFlagSecureHook? = null
    private var blockSilentRebootHook: BlockSilentRebootHook? = null
    private var blockVivoOtaHook: BlockVivoOtaHook? = null
    private var ctsVivoGestureHook: CtsVivoGestureHook? = null
    private var upslideEarlyBackFixHook: UpslideEarlyBackFixHook? = null
    private var upslideEarlyBackSysUiHook: UpslideEarlyBackSysUiHook? = null
    private var upslideEarlyBackSysServerHook: UpslideEarlyBackSysServerHook? = null
    private var multiFreeformHook: MultiFreeformHook? = null
    private var vivoPrivacyControlHook: VivoPrivacyControlHook? = null
    private var perAppHeadsUpBlockHook: PerAppHeadsUpBlockHook? = null
    private var sysNotifUnlockUiHook: SysNotifUnlockUiHook? = null
    private var strongAuthTimeoutHook: StrongAuthTimeoutHook? = null
    private var forceFreeformAllAppsHook: ForceFreeformAllAppsHook? = null
    private var recentsStealthHook: RecentsStealthKeepAliveHook? = null
    private var islandAllAppsHook: IslandAllAppsHook? = null
    private var islandSpringAnimHook: IslandSpringAnimHook? = null
    private var musicIslandHook: MusicIslandHook? = null
    private var universalBadgeHook: UniversalBadgeHook? = null
    private var universalBadgeSysUiHook: UniversalBadgeSystemUiHook? = null
    private var hideRotationSuggestionHook: HideRotationSuggestionHook? = null
    private var hideDeviceAdminsHook: HideDeviceAdminsHook? = null
    private var corePatchHook: CorePatchHook? = null
    private var installerLockerHook: InstallerLockerHook? = null
    private var multiAudioFocusHook: MultiAudioFocusHook? = null
    private var keepLockscreenNotifHook: KeepLockscreenNotifHook? = null
    private var customStatusBarHook: CustomStatusBarHook? = null
    private var flashNotifHook: FlashNotificationHook? = null
    private var autoBypassChargeHook: AutoBypassChargeHook? = null
    private var rogHudHook: RogRealtimeHudHook? = null
    private var keepAccessibilityHook: KeepAccessibilityHook? = null
    private var disableHdrBoostHook: DisableHdrBoostHook? = null
    private var videoDisplayEnhanceHook: VideoDisplayEnhanceHook? = null
    private var randomPinPadHook: RandomPinPadHook? = null
    private var statusBarDoubleTapHook: StatusBarDoubleTapHook? = null
    private var cleanPackageInstallerHook: CleanPackageInstallerHook? = null
    private var ksuHideJailbreakHook: KsuHideJailbreakHook? = null
    private var systemFontHook: SystemFontHook? = null
    private var crtScreenOffHook: CrtScreenOffHook? = null
    private var gameCubeUnlockHook: GameCubeUnlockHook? = null
    private var gameCubeGpuPanelHook: GameCubeGpuPanelHook? = null
    private var gameCubeMonsterPlusHook: GameCubeMonsterPlusHook? = null
    private var gameCubeVaaMemcHook: GameCubeVaaMemcHook? = null
    private var gameCubeTouchRateHook: GameCubeTouchRateHook? = null
    private var gameWatchMemcThermalHook: GameWatchMemcThermalHook? = null
    private var lowBatteryUnlockHook: LowBatteryUnlockHook? = null
    private var systemGameUnlockHook: SystemGameUnlockHook? = null
    private var workbenchAppFilterSystemHook: WorkbenchAppFilterHook? = null
    private var workbenchAppFilterUiHook: WorkbenchAppFilterHook? = null
    private var gameCubeFiCustomHook: GameCubeFiCustomHook? = null
    private var gameCubeSrCustomHook: GameCubeSrCustomHook? = null
    private var gameCubePanelTempsHook: GameCubePanelTempsHook? = null
    private var gameCubePerfStatsHook: GameCubePerfStatsHook? = null
    private var powerMenuHook: PowerMenuHook? = null
    private var aospPowerMenuHook: AospPowerMenuHook? = null
    private var softRebootFrameworkHook: SoftRebootFrameworkHook? = null
    private var lsposedIslandHook: LsposedIslandHook? = null
    private var notificationGapFixHook: NotificationGapFixHook? = null
    private var musicCoverFlipHook: MusicCoverFlipHook? = null
    private var keyguardElasticHook: KeyguardBouncerElasticHook? = null
    private var musicPlayPanelHook: MusicPlayPanelHook? = null
    private var islandMusicWaveRealHook: IslandMusicWaveRealHook? = null
    private var safeMediaVolumeHook: SafeMediaVolumeUnlockHook? = null
    private var settingsHomeEntryHook: SettingsHomeEntryHook? = null
    private var settingsCaskHook: SettingsCaskScrollHook? = null
    private var dualSimSignalStackHook: DualSimSignalStackHook? = null
    private var extinguishSystemHook: ExtinguishSystemHook? = null
    private var extinguishUiHook: ExtinguishUiHook? = null
    private var extinguishGameCubeHook: ExtinguishGameCubeHook? = null
    private var perfBenchmarkGameCubeHook: PerfBenchmarkGameCubeHook? = null
    private var islandGlowHook: IslandGlowHook? = null
    private var islandLyricStripHook: IslandLyricStripHook? = null
    private var playerLyricsHook: PlayerLyricsHook? = null
    private var playerLyricsFontHook: PlayerLyricsFontHook? = null
    private var islandSystemEventsHook: IslandSystemEventsHook? = null
    private var islandLockHook: LockIslandHook? = null
    private var islandLauncherHook: IslandLauncherHook? = null
    private var launcherGenieAnimHook: LauncherGenieAnimHook? = null
    private var googleFeedHook: GoogleFeedLauncherHook? = null
    private var launcherIconSizeHook: LauncherIconSizeHook? = null
    private var launcherHomePillLauncherHook: LauncherHomePillHook? = null
    private var launcherHomePillUpslideHook: LauncherHomePillHook? = null
    private var launcherShakePhysicsHook: LauncherShakePhysicsHook? = null
    private var launcherPixelHomeHook: LauncherPixelHomeHook? = null
    private var launcherWorkProfileFixHook: LauncherWorkProfileFixHook? = null
    private var recentsRamInfoHook: RecentsRamInfoHook? = null
    private var launcherCylinderHook: LauncherCylinderHook? = null
    private var centeredNotifClockHook: CenteredNotifClockHook? = null
    private var materialNotificationsHook: MaterialNotificationsHook? = null
    private var volumeDialogStyleHook: VolumeDialogStyleHook? = null
    private var popOutButtonsSystemHook: PopOutButtonsHook? = null
    private var popOutButtonsSysUiHook: PopOutButtonsHook? = null
    private var freestyleControlCenterHook: FreestyleControlCenterHook? = null
    private var ccMediaArtFillHook: ControlCenterMediaArtFillHook? = null
    private var aodMusicCoverHook: AodMusicCoverHook? = null
    private var nightPearlAodMusicHook: NightPearlAodMusicHook? = null
    private var customFingerprintIconHook: CustomFingerprintIconHook? = null
    private var biometricPromptFpIconHook: BiometricPromptFpIconHook? = null
    private var windowStyleLauncherHook: WindowStyleLauncherHook? = null
    private var windowStyleLockscreenHook: WindowStyleLockscreenHook? = null
    private var windowStyleMoodCubeHook: WindowStyleMoodCubeHook? = null
    private var lockscreenLiquidHook: LockscreenLiquidHook? = null
    private var noStorageRestrictHook: NoStorageRestrictHook? = null
    private var refreshRateLockHook: RefreshRateLockHook? = null
    private var lockscreenClockTemplatesHook: LockscreenClockTemplatesHook? = null

    private val diagPrefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == HookPreferences.KEY_DIAG_PROBE_REQUEST) {
            val token = runCatching { prefs.getString(key, null) }.getOrNull()
            val keyCount = runCatching { prefs.all.size }.getOrDefault(-1)
            HookDiagnosticTracker.respondToProbeAsync(token, keyCount)
        }
    }

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == HookPreferences.KEY_DIAG_PROBE_REQUEST) return@OnSharedPreferenceChangeListener
        touchDotHook?.onRemotePrefsChanged(key)
        autoEnableShowTouchesHook?.onRemotePrefsChanged(key)
        bgNetRestrictHook?.onRemotePrefsChanged(key)
        forceStopHook?.onRemotePrefsChanged(key)
        hideDevNotifHook?.onRemotePrefsChanged(key)
        ctsFrameworkHook?.onRemotePrefsChanged(key)
        ctsVivoGestureHook?.onRemotePrefsChanged(key)
        upslideEarlyBackFixHook?.onRemotePrefsChanged(key)
        upslideEarlyBackSysUiHook?.onRemotePrefsChanged(key)
        upslideEarlyBackSysServerHook?.onRemotePrefsChanged(key)
        fcmFixSystemHook?.onRemotePrefsChanged(key)
        launcherUnlockHook?.onRemotePrefsChanged(key)
        domesticPromptsHook?.onRemotePrefsChanged(key)
        wifiFlowHook?.onRemotePrefsChanged(key)
        clipboardOverlayHook?.onRemotePrefsChanged(key)
        compactCallBannerHook?.onRemotePrefsChanged(key)
        disableFlagSecureHook?.onRemotePrefsChanged(key)
        blockSilentRebootHook?.onRemotePrefsChanged(key)
        multiFreeformHook?.onRemotePrefsChanged(key)
        vivoPrivacyControlHook?.onRemotePrefsChanged(key)
        perAppHeadsUpBlockHook?.onRemotePrefsChanged(key)
        strongAuthTimeoutHook?.onRemotePrefsChanged(key)
        forceFreeformAllAppsHook?.onRemotePrefsChanged(key)
        recentsStealthHook?.onRemotePrefsChanged(key)
        islandAllAppsHook?.onRemotePrefsChanged(key)
        islandSpringAnimHook?.onRemotePrefsChanged(key)
        islandMusicWaveRealHook?.onRemotePrefsChanged(key)
        musicIslandHook?.onRemotePrefsChanged(key)
        musicPlayPanelHook?.onRemotePrefsChanged(key)
        safeMediaVolumeHook?.onRemotePrefsChanged(key)
        universalBadgeHook?.onRemotePrefsChanged(key)
        universalBadgeSysUiHook?.onRemotePrefsChanged(key)
        hideRotationSuggestionHook?.onRemotePrefsChanged(key)
        hideDeviceAdminsHook?.onRemotePrefsChanged(key)
        corePatchHook?.onRemotePrefsChanged(key)
        installerLockerHook?.onRemotePrefsChanged(key)
        multiAudioFocusHook?.onRemotePrefsChanged(key)
        keepLockscreenNotifHook?.onRemotePrefsChanged(key)
        customStatusBarHook?.onRemotePrefsChanged(key)
        flashNotifHook?.onRemotePrefsChanged(key)
        autoBypassChargeHook?.onRemotePrefsChanged(key)
        rogHudHook?.onRemotePrefsChanged(key)
        keepAccessibilityHook?.onRemotePrefsChanged(key)
        disableHdrBoostHook?.onRemotePrefsChanged(key)
        videoDisplayEnhanceHook?.onRemotePrefsChanged(key)
        randomPinPadHook?.onRemotePrefsChanged(key)
        keyguardElasticHook?.onRemotePrefsChanged(key)
        statusBarDoubleTapHook?.onRemotePrefsChanged(key)
        cleanPackageInstallerHook?.onRemotePrefsChanged(key)
        systemFontHook?.onRemotePrefsChanged(key)
        crtScreenOffHook?.onRemotePrefsChanged(key)
        gameCubeUnlockHook?.onRemotePrefsChanged(key)
        gameCubeGpuPanelHook?.onRemotePrefsChanged(key)
        gameCubeMonsterPlusHook?.onRemotePrefsChanged(key)
        gameCubeVaaMemcHook?.onRemotePrefsChanged(key)
        gameCubeTouchRateHook?.onRemotePrefsChanged(key)
        gameWatchMemcThermalHook?.onRemotePrefsChanged(key)
        lowBatteryUnlockHook?.onRemotePrefsChanged(key)
        systemGameUnlockHook?.onRemotePrefsChanged(key)
        workbenchAppFilterSystemHook?.onRemotePrefsChanged(key)
        workbenchAppFilterUiHook?.onRemotePrefsChanged(key)
        gameCubeFiCustomHook?.onRemotePrefsChanged(key)
        gameCubeSrCustomHook?.onRemotePrefsChanged(key)
        gameCubePanelTempsHook?.onRemotePrefsChanged(key)
        gameCubePerfStatsHook?.onRemotePrefsChanged(key)
        settingsHomeEntryHook?.onPrefsChanged(key)
        settingsCaskHook?.onRemotePrefsChanged(key)
        dualSimSignalStackHook?.onPrefsChanged(key)
        extinguishSystemHook?.onRemotePrefsChanged(key)
        extinguishUiHook?.onRemotePrefsChanged(key)
        extinguishGameCubeHook?.onRemotePrefsChanged(key)
        perfBenchmarkGameCubeHook?.onRemotePrefsChanged(key)
        islandGlowHook?.onRemotePrefsChanged(key)
        islandLyricStripHook?.onRemotePrefsChanged(key)
        playerLyricsHook?.onRemotePrefsChanged(key)
        playerLyricsFontHook?.onRemotePrefsChanged(key)
        islandSystemEventsHook?.onRemotePrefsChanged(key)
        islandLockHook?.onRemotePrefsChanged(key)
        islandLauncherHook?.onRemotePrefsChanged(key)
        launcherGenieAnimHook?.onRemotePrefsChanged(key)
        googleFeedHook?.onRemotePrefsChanged(key)
        launcherIconSizeHook?.onRemotePrefsChanged(key)
        launcherHomePillLauncherHook?.onRemotePrefsChanged(key)
        launcherHomePillUpslideHook?.onRemotePrefsChanged(key)
        launcherShakePhysicsHook?.onRemotePrefsChanged(key)
        launcherPixelHomeHook?.onRemotePrefsChanged(key)
        recentsRamInfoHook?.onRemotePrefsChanged(key)
        launcherCylinderHook?.onRemotePrefsChanged(key)
        centeredNotifClockHook?.onRemotePrefsChanged(key)
        materialNotificationsHook?.onRemotePrefsChanged(key)
        volumeDialogStyleHook?.onRemotePrefsChanged(key)
        popOutButtonsSystemHook?.onRemotePrefsChanged(key)
        popOutButtonsSysUiHook?.onRemotePrefsChanged(key)
        freestyleControlCenterHook?.onRemotePrefsChanged(key)
        ccMediaArtFillHook?.onRemotePrefsChanged(key)
        aodMusicCoverHook?.onRemotePrefsChanged(key)
        nightPearlAodMusicHook?.onRemotePrefsChanged(key)
        customFingerprintIconHook?.onRemotePrefsChanged(key)
        biometricPromptFpIconHook?.onRemotePrefsChanged(key)
        windowStyleLauncherHook?.onRemotePrefsChanged(key)
        powerMenuHook?.onRemotePrefsChanged(key)
        aospPowerMenuHook?.onRemotePrefsChanged(key)
        softRebootFrameworkHook?.onRemotePrefsChanged(key)
        windowStyleLockscreenHook?.onRemotePrefsChanged(key)
        windowStyleMoodCubeHook?.onRemotePrefsChanged(key)
        lockscreenLiquidHook?.onRemotePrefsChanged(key)
        noStorageRestrictHook?.onRemotePrefsChanged(key)
        refreshRateLockHook?.onRemotePrefsChanged(key)
        lockscreenClockTemplatesHook?.onRemotePrefsChanged(key)
    }

    private fun ensureRemotePrefs(): SharedPreferences? {
        val cached = remotePrefs
        if (cached != null) {
            if (!diagListenerRegistered && !tornDownForHotReload) {
                runCatching {
                    cached.registerOnSharedPreferenceChangeListener(diagPrefListener)
                    diagListenerRegistered = true
                }
            }
            if (shouldListenPrefs && !prefListenerRegistered && !tornDownForHotReload) {
                runCatching {
                    cached.registerOnSharedPreferenceChangeListener(prefListener)
                    prefListenerRegistered = true
                }
            }
            return cached
        }
        return runCatching {
            getRemotePreferences(HookPreferences.REMOTE_PREFS_NAME).also { prefs ->
                remotePrefs = prefs
                if (!diagListenerRegistered && !tornDownForHotReload) {
                    runCatching {
                        prefs.registerOnSharedPreferenceChangeListener(diagPrefListener)
                        diagListenerRegistered = true
                    }
                }
                if (shouldListenPrefs && !prefListenerRegistered && !tornDownForHotReload) {
                    runCatching {
                        prefs.registerOnSharedPreferenceChangeListener(prefListener)
                        prefListenerRegistered = true
                    }
                }
            }
        }.getOrNull()
    }

    private fun attachRemotePrefs(registerSystemListener: Boolean) {
        shouldListenPrefs = registerSystemListener
        prefListenerRegistered = false
        diagListenerRegistered = false
        val prefs = ensureRemotePrefs()
        val hasKeys = prefs != null && runCatching { prefs.all.isNotEmpty() }.getOrDefault(false)
        if (!hasKeys && registerSystemListener) {
            scheduleRemotePrefsRetry(attempt = 0)
        }
    }

    private fun tracked(featureId: String): XposedInterface =
        DiagnosticXposedInterface(this, featureId)

    private inline fun runHookInstall(featureId: String, block: (XposedInterface) -> Unit) {
        HookDiagnosticTracker.markInstallStart(featureId)
        try {
            block(tracked(featureId))
        } catch (t: Throwable) {
            HookDiagnosticTracker.recordError(featureId, "install", "Unhandled install failure", t)
            log(Log.ERROR, TAG, "Hook install failed for $featureId", t)
        } finally {
            HookDiagnosticTracker.markInstallFinish(featureId)
        }
    }

    private inline fun runWorkbenchHookInstall(block: (XposedInterface) -> Unit) {
        if (!WorkbenchGates.isSupported()) return
        runHookInstall(FeatureRegistry.FEATURE_ATOM_WORKBENCH, block)
    }

    private fun scheduleRemotePrefsRetry(attempt: Int) {
        if (attempt >= REMOTE_PREFS_RETRY_DELAYS_MS.size || tornDownForHotReload) return
        val delayMs = REMOTE_PREFS_RETRY_DELAYS_MS[attempt]
        moduleMainHandler.postDelayed({
            if (tornDownForHotReload) return@postDelayed
            val prefs = ensureRemotePrefs()
            val count = if (prefs != null) runCatching { prefs.all.size }.getOrDefault(0) else 0
            if (prefs != null && (count > 0 || attempt == REMOTE_PREFS_RETRY_DELAYS_MS.lastIndex)) {
                log(
                    Log.INFO,
                    TAG,
                    "Late RemotePreferences ready on retry #${attempt + 1} (keys=$count, proc=$currentProcessName) -> reloading hooks",
                )
                runCatching { prefListener.onSharedPreferenceChanged(prefs, null) }
            } else {
                scheduleRemotePrefsRetry(attempt + 1)
            }
        }, delayMs)
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        super.onModuleLoaded(param)
        isSystemServerProcess = param.isSystemServer
        currentProcessName = param.processName
        HookDiagnosticTracker.recordProcessLoaded(
            processName = param.processName,
            isSystemServer = param.isSystemServer,
            frameworkName = frameworkName,
            apiVersion = apiVersion,
        )
        log(
            Log.INFO,
            TAG,
            "Loaded in process=${param.processName} isSystemServer=${param.isSystemServer} framework=$frameworkName API=$apiVersion",
        )
        val shouldListenPrefs = param.isSystemServer ||
            param.processName == FeatureRegistry.PKG_SYSTEMUI ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN) ||
            param.processName == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET ||
            param.processName == FeatureRegistry.PKG_VIVO_AOD ||
            param.processName == FeatureRegistry.PKG_VIVO_NIGHTPEARL ||
            param.processName == FeatureRegistry.PKG_VIVO_FINGERPRINTUI ||
            param.processName == FeatureRegistry.PROC_VIVO_BIOMETRICS ||
            param.processName.startsWith("${FeatureRegistry.PROC_VIVO_BIOMETRICS}:") ||
            param.processName == FeatureRegistry.PKG_BBK_LAUNCHER ||
            param.processName == FeatureRegistry.PKG_VIVO_SMARTSHOT ||
            param.processName == FeatureRegistry.PKG_VIVO_UPSLIDE ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_SPS) ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_GAMECUBE) ||
            param.processName.startsWith(FeatureRegistry.PKG_VIVO_GAMEWATCH) ||
            param.processName == FeatureRegistry.PKG_VIVO_CAMERA ||
            param.processName == FeatureRegistry.PKG_VIVO_DAEMON ||
            param.processName == FeatureRegistry.PKG_PACKAGE_INSTALLER ||
            param.processName == FeatureRegistry.PKG_EXTERNAL_STORAGE ||
            param.processName.startsWith(FeatureRegistry.PKG_DOCUMENTSUI) ||
            param.processName.startsWith(FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI) ||
            param.processName == FeatureRegistry.PKG_VIVO_MOODCUBE ||
            param.processName == FeatureRegistry.PKG_BBK_THEME ||
            param.processName == FeatureRegistry.PKG_SETTINGS
        attachRemotePrefs(registerSystemListener = shouldListenPrefs)
        if (WorkbenchGates.isWorkbenchProcess(param.isSystemServer, param.processName)) {
            val cl = OriginHooksModule::class.java.classLoader ?: ClassLoader.getSystemClassLoader()
            runWorkbenchHookInstall { m ->
                WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
            }
        }
    }

    override fun onSystemServerStarting(param: XposedModuleInterface.SystemServerStartingParam) {
        super.onSystemServerStarting(param)
        isSystemServerProcess = true
        systemClassLoader = param.classLoader
        HookDiagnosticTracker.recordPackageLoaded("android")
        HookDiagnosticTracker.registerClassLoader(param.classLoader)
        installSystemServerHooks(param.classLoader, savedState = null)
    }

    override fun onPackageLoaded(param: XposedModuleInterface.PackageLoadedParam) {
        super.onPackageLoaded(param)
        HookDiagnosticTracker.registerClassLoader(param.defaultClassLoader)
        if (!param.isFirstPackage) {
            if (param.packageName == FeatureRegistry.PKG_VIVO_FINGERPRINTUI) {
                if (loadedPackageName == null) {
                    loadedPackageName = param.packageName
                    loadedPackageClassLoader = param.defaultClassLoader
                    loadedAppInfo = param.applicationInfo
                }
                HookDiagnosticTracker.recordPackageLoaded(param.packageName)
                if (!shouldListenPrefs) {
                    attachRemotePrefs(registerSystemListener = true)
                } else {
                    ensureRemotePrefs()
                }
                installFingerprintUiHooks(param.defaultClassLoader, param.applicationInfo, savedState = null)
                HookDiagnosticTracker.scheduleCheckinAsync({
                    runCatching { ensureRemotePrefs()?.all?.size ?: -1 }.getOrDefault(-1)
                })
                return
            }
            applySystemUiPluginHooks(param.defaultClassLoader)
            return
        }
        loadedPackageName = param.packageName
        loadedPackageClassLoader = param.defaultClassLoader
        loadedAppInfo = param.applicationInfo
        HookDiagnosticTracker.recordPackageLoaded(param.packageName)
        installPackageHooks(
            packageName = param.packageName,
            classLoader = param.defaultClassLoader,
            appInfo = param.applicationInfo,
            processName = currentProcessName.ifEmpty { param.packageName },
            savedState = null,
        )
        if (!(param.packageName == FeatureRegistry.PKG_VIVO_GAMECUBE && currentProcessName.endsWith(":daemon"))) {
            HookDiagnosticTracker.scheduleCheckinAsync({
                runCatching { ensureRemotePrefs()?.all?.size ?: -1 }.getOrDefault(-1)
            })
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        log(Log.INFO, TAG, "Preparing hot reload (isSystemServer=$isSystemServerProcess pkg=$loadedPackageName)")
        tornDownForHotReload = true
        moduleMainHandler.removeCallbacksAndMessages(null)
        runCatching {
            remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefListener)
            remotePrefs?.unregisterOnSharedPreferenceChangeListener(diagPrefListener)
        }
        prefListenerRegistered = false
        diagListenerRegistered = false
        HookImpactReporter.cleanupForHotReload()
        fcmFixSystemHook?.cleanupForHotReload()
        fcmFixGmsHook?.cleanupForHotReload()
        domesticPromptsHook?.cleanupForHotReload()
        blockSilentRebootHook?.cleanupForHotReload()
        blockVivoOtaHook?.cleanupForHotReload()
        perAppHeadsUpBlockHook?.cleanupForHotReload()
        touchDotHook?.cleanupForHotReload()
        forceStopHook?.cleanupForHotReload()
        autoEnableShowTouchesHook?.cleanupForHotReload()
        ctsFrameworkHook?.cleanupForHotReload()
        customStatusBarHook?.cleanupForHotReload()
        randomPinPadHook?.cleanupForHotReload()
        keyguardElasticHook?.cleanupForHotReload()
        statusBarDoubleTapHook?.cleanupForHotReload()
        flashNotifHook?.cleanupForHotReload()
        autoBypassChargeHook?.cleanupForHotReload()
        rogHudHook?.cleanupForHotReload()
        keepAccessibilityHook?.cleanupForHotReload()
        systemFontHook?.cleanupForHotReload()
        crtScreenOffHook?.cleanupForHotReload()
        gameCubeUnlockHook?.cleanupForHotReload()
        gameCubeGpuPanelHook?.cleanupForHotReload()
        gameCubeMonsterPlusHook?.cleanupForHotReload()
        gameCubeVaaMemcHook?.cleanupForHotReload()
        gameCubeTouchRateHook?.cleanupForHotReload()
        gameWatchMemcThermalHook?.cleanupForHotReload()
        lowBatteryUnlockHook?.cleanupForHotReload()
        systemGameUnlockHook?.cleanupForHotReload()
        workbenchAppFilterSystemHook?.cleanupForHotReload()
        workbenchAppFilterUiHook?.cleanupForHotReload()
        gameCubePanelTempsHook?.cleanupForHotReload()
        gameCubePerfStatsHook?.cleanupForHotReload()
        gameCubeSrCustomHook?.cleanupForHotReload()
        softRebootFrameworkHook?.cleanupForHotReload()
        lsposedIslandHook?.cleanupForHotReload()
        musicCoverFlipHook?.cleanupForHotReload()
        musicIslandHook?.cleanupForHotReload()
        musicPlayPanelHook?.cleanupForHotReload()
        islandMusicWaveRealHook?.cleanupForHotReload()
        settingsHomeEntryHook?.cleanupForHotReload()
        settingsCaskHook?.cleanupForHotReload()
        dualSimSignalStackHook?.cleanupForHotReload()
        extinguishSystemHook?.cleanupForHotReload()
        extinguishUiHook?.cleanupForHotReload()
        extinguishGameCubeHook?.cleanupForHotReload()
        perfBenchmarkGameCubeHook?.cleanupForHotReload()
        islandGlowHook?.cleanupForHotReload()
        islandLyricStripHook?.cleanupForHotReload()
        playerLyricsHook?.cleanupForHotReload()
        playerLyricsFontHook?.cleanupForHotReload()
        islandSystemEventsHook?.cleanupForHotReload()
        islandLockHook?.cleanupForHotReload()
        islandLauncherHook?.cleanupForHotReload()
        launcherGenieAnimHook?.cleanupForHotReload()
        googleFeedHook?.cleanupForHotReload()
        launcherIconSizeHook?.cleanupForHotReload()
        launcherHomePillLauncherHook?.cleanupForHotReload()
        launcherHomePillUpslideHook?.cleanupForHotReload()
        launcherShakePhysicsHook?.cleanupForHotReload()
        launcherPixelHomeHook?.cleanupForHotReload()
        launcherWorkProfileFixHook?.cleanupForHotReload()
        recentsRamInfoHook?.cleanupForHotReload()
        recentsRamInfoHook = null
        centeredNotifClockHook?.cleanupForHotReload()
        materialNotificationsHook?.cleanupForHotReload()
        volumeDialogStyleHook?.cleanupForHotReload()
        popOutButtonsSystemHook?.cleanupForHotReload()
        popOutButtonsSysUiHook?.cleanupForHotReload()
        freestyleControlCenterHook?.cleanupForHotReload()
        ccMediaArtFillHook?.cleanupForHotReload()
        aodMusicCoverHook?.cleanupForHotReload()
        nightPearlAodMusicHook?.cleanupForHotReload()
        customFingerprintIconHook?.cleanupForHotReload()
        biometricPromptFpIconHook?.cleanupForHotReload()
        islandAllAppsHook?.cleanupForHotReload()
        islandSpringAnimHook?.cleanupForHotReload()
        hideRotationSuggestionHook?.cleanupForHotReload()
        hideDeviceAdminsHook?.cleanupForHotReload()
        multiFreeformHook?.cleanupForHotReload()
        vivoPrivacyControlHook?.cleanupForHotReload()
        corePatchHook?.cleanupForHotReload()
        installerLockerHook?.cleanupForHotReload()
        launcherCylinderHook?.cleanupForHotReload()
        windowStyleLauncherHook?.cleanupForHotReload()
        windowStyleLockscreenHook?.cleanupForHotReload()
        windowStyleMoodCubeHook?.cleanupForHotReload()
        powerMenuHook?.cleanupForHotReload()
        powerMenuHook = null
        aospPowerMenuHook?.cleanupForHotReload()
        aospPowerMenuHook = null
        lockscreenLiquidHook?.cleanupForHotReload()
        videoDisplayEnhanceHook?.cleanupForHotReload()
        upslideEarlyBackFixHook?.cleanupForHotReload()
        upslideEarlyBackSysUiHook?.cleanupForHotReload()
        upslideEarlyBackSysServerHook?.cleanupForHotReload()
        noStorageRestrictHook?.cleanupForHotReload()
        refreshRateLockHook?.cleanupForHotReload()
        lockscreenClockTemplatesHook?.cleanupForHotReload()

        val saved = HashMap<String, Any>()
        saved["is_system_server"] = isSystemServerProcess
        saved["proc_name"] = currentProcessName
        systemClassLoader?.let { saved["sys_cl"] = it }
        loadedPackageName?.let { saved["pkg_name"] = it }
        loadedPackageClassLoader?.let { saved["pkg_cl"] = it }
        loadedAppInfo?.let { saved["app_info"] = it }
        fingerprintUiClassLoader?.let { saved["fpui_cl"] = it }
        fingerprintUiAppInfo?.let { saved["fpui_app_info"] = it }
        synchronized(discoveredSystemUiPluginClassLoaders) {
            if (discoveredSystemUiPluginClassLoaders.isNotEmpty()) {
                saved["sysui_plugin_cls"] = discoveredSystemUiPluginClassLoaders.toList()
            }
        }
        synchronized(discoveredMusicWidgetClassLoaders) {
            if (discoveredMusicWidgetClassLoaders.isNotEmpty()) {
                saved["music_widget_cls"] = HashMap(discoveredMusicWidgetClassLoaders)
            }
        }
        synchronized(discoveredNightPearlPluginClassLoaders) {
            if (discoveredNightPearlPluginClassLoaders.isNotEmpty()) {
                saved["nightpearl_plugin_cls"] = HashMap(discoveredNightPearlPluginClassLoaders)
            }
        }
        synchronized(discoveredQuickstepPluginClassLoaders) {
            if (discoveredQuickstepPluginClassLoaders.isNotEmpty()) {
                saved["quickstep_plugin_cls"] = discoveredQuickstepPluginClassLoaders.toList()
            }
        }
        touchDotHook?.exportState(saved)
        bgNetRestrictHook?.exportState(saved)
        forceStopHook?.exportState(saved)
        hideDevNotifHook?.exportState(saved)
        fcmFixSystemHook?.exportState(saved)
        launcherUnlockHook?.exportState(saved)
        aiToHistoryHook?.exportState(saved)
        wifiFlowHook?.exportState(saved)
        clipboardOverlayHook?.exportState(saved)
        islandAllAppsHook?.exportState(saved)
        flashNotifHook?.exportState(saved)
        autoBypassChargeHook?.exportState(saved)
        customStatusBarHook?.exportState(saved)
        systemFontHook?.exportState(saved)
        extinguishSystemHook?.exportState(saved)
        customFingerprintIconHook?.exportState(saved)
        volumeDialogStyleHook?.exportState(saved)
        googleFeedHook?.exportState(saved)
        islandLyricStripHook?.exportState(saved)
        playerLyricsHook?.exportState(saved)
        videoDisplayEnhanceHook?.exportState(saved)
        systemGameUnlockHook?.exportState(saved)
        refreshRateLockHook?.exportState(saved)
        lockscreenClockTemplatesHook?.exportState(saved)
        param.setSavedInstanceState(saved)
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        param.oldHookHandles.forEach { handle ->
            runCatching { handle.unhook() }
        }
        val saved = param.savedInstanceState as? Map<*, *>
        val wasSystem = saved?.get("is_system_server") as? Boolean ?: false
        val procName = saved?.get("proc_name") as? String ?: ""
        val sysCl = saved?.get("sys_cl") as? ClassLoader
        val pkgName = saved?.get("pkg_name") as? String
        val pkgCl = saved?.get("pkg_cl") as? ClassLoader
        val appInfo = saved?.get("app_info") as? ApplicationInfo

        isSystemServerProcess = wasSystem
        currentProcessName = procName
        systemClassLoader = sysCl
        loadedPackageName = pkgName
        loadedPackageClassLoader = pkgCl
        loadedAppInfo = appInfo
        tornDownForHotReload = false
        HookImpactReporter.resetForHotReload()
        HookDiagnosticTracker.recordHotReloaded(
            processName = procName.ifEmpty { pkgName.orEmpty() },
            packageName = pkgName,
            isSystemServer = wasSystem,
            frameworkName = frameworkName,
            apiVersion = apiVersion,
        )

        val shouldListenPrefs = wasSystem ||
            pkgName == FeatureRegistry.PKG_SYSTEMUI ||
            pkgName == FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN ||
            pkgName == FeatureRegistry.PKG_VIVO_MUSIC_WIDGET ||
            pkgName == FeatureRegistry.PKG_VIVO_AOD ||
            pkgName == FeatureRegistry.PKG_VIVO_NIGHTPEARL ||
            pkgName == FeatureRegistry.PKG_VIVO_FINGERPRINTUI ||
            procName == FeatureRegistry.PROC_VIVO_BIOMETRICS ||
            procName.startsWith("${FeatureRegistry.PROC_VIVO_BIOMETRICS}:") ||
            pkgName == FeatureRegistry.PKG_BBK_LAUNCHER ||
            pkgName == FeatureRegistry.PKG_VIVO_SMARTSHOT ||
            pkgName == FeatureRegistry.PKG_VIVO_UPSLIDE ||
            pkgName == FeatureRegistry.PKG_VIVO_SPS ||
            pkgName?.startsWith(FeatureRegistry.PKG_VIVO_GAMECUBE) == true ||
            pkgName?.startsWith(FeatureRegistry.PKG_VIVO_GAMEWATCH) == true ||
            pkgName == FeatureRegistry.PKG_VIVO_CAMERA ||
            pkgName == FeatureRegistry.PKG_VIVO_DAEMON ||
            pkgName == FeatureRegistry.PKG_PACKAGE_INSTALLER ||
            pkgName == FeatureRegistry.PKG_EXTERNAL_STORAGE ||
            pkgName == FeatureRegistry.PKG_DOCUMENTSUI ||
            pkgName == FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI ||
            pkgName == FeatureRegistry.PKG_BBK_THEME ||
            pkgName == FeatureRegistry.PKG_SETTINGS
        attachRemotePrefs(registerSystemListener = shouldListenPrefs)

        if (wasSystem && sysCl != null) {
            HookDiagnosticTracker.registerClassLoader(sysCl)
            installSystemServerHooks(sysCl, saved)
        } else if (pkgName != null) {
            HookDiagnosticTracker.registerClassLoader(pkgCl)
            installPackageHooks(pkgName, pkgCl, appInfo, procName.ifEmpty { pkgName }, saved)
            if (pkgName != FeatureRegistry.PKG_VIVO_FINGERPRINTUI) {
                (saved?.get("fpui_cl") as? ClassLoader)?.let { fpuiCl ->
                    val fpuiAppInfo = saved["fpui_app_info"] as? ApplicationInfo
                    HookDiagnosticTracker.registerClassLoader(fpuiCl)
                    installFingerprintUiHooks(fpuiCl, fpuiAppInfo, saved)
                }
            }
            if (!(pkgName == FeatureRegistry.PKG_VIVO_GAMECUBE && procName.endsWith(":daemon"))) {
                HookDiagnosticTracker.scheduleCheckinAsync({
                    runCatching { ensureRemotePrefs()?.all?.size ?: -1 }.getOrDefault(-1)
                }, delayMs = 800L)
            }
        } else {
            (saved?.get("fpui_cl") as? ClassLoader)?.let { fpuiCl ->
                val fpuiAppInfo = saved["fpui_app_info"] as? ApplicationInfo
                HookDiagnosticTracker.registerClassLoader(fpuiCl)
                installFingerprintUiHooks(fpuiCl, fpuiAppInfo, saved)
                HookDiagnosticTracker.scheduleCheckinAsync({
                    runCatching { ensureRemotePrefs()?.all?.size ?: -1 }.getOrDefault(-1)
                }, delayMs = 800L)
            }
        }
        log(Log.INFO, TAG, "Hot reload completed (isSystemServer=$wasSystem pkg=$pkgName API=$apiVersion)")
    }

    private fun installSystemServerHooks(classLoader: ClassLoader, savedState: Map<*, *>?) {
        runHookInstall(FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER) { m ->
            val hook = TouchDotSystemHook(m) { ensureRemotePrefs() }
            touchDotHook = hook
            hook.install(classLoader)
            if (savedState != null) hook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_SYSTEM_FONT) { m ->
            val sfHook = SystemFontHook(m) { ensureRemotePrefs() }
            systemFontHook = sfHook
            sfHook.install(classLoader)
            if (savedState != null) sfHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_CRT_SCREEN_OFF) { m ->
            val crtHook = CrtScreenOffHook(m) { ensureRemotePrefs() }
            crtScreenOffHook = crtHook
            crtHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_POWER_MENU_PLUS) { m ->
            val srHook = SoftRebootFrameworkHook(m) { ensureRemotePrefs() }
            softRebootFrameworkHook = srHook
            srHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF) { m ->
            val lsHook = LsposedIslandHook(m) { ensureRemotePrefs() }
            lsposedIslandHook = lsHook
            lsHook.installFramework(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES) { m ->
            val showTouchesBootHook = AutoEnableShowTouchesBootHook(m) { ensureRemotePrefs() }
            autoEnableShowTouchesHook = showTouchesBootHook
            showTouchesBootHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_DISABLE_BG_NET_RESTRICT) { m ->
            val bgNetHook = DisableBgNetRestrictHook(m) { ensureRemotePrefs() }
            bgNetRestrictHook = bgNetHook
            bgNetHook.install(classLoader)
            if (savedState != null) bgNetHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_UNLOCK_CN_GMS) { m ->
            UnlockCnGmsHook(m) { ensureRemotePrefs() }.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_SAFE_MEDIA_VOLUME_UNLOCK) { m ->
            val smvHook = SafeMediaVolumeUnlockHook(m) { ensureRemotePrefs() }
            safeMediaVolumeHook = smvHook
            smvHook.install(classLoader)
        }

        runHookInstall(DIAG_INTERNAL_FORCE_STOP) { m ->
            val fsHook = ForceStopBridgeHook(m) { ensureRemotePrefs() }
            forceStopHook = fsHook
            fsHook.install(classLoader)
            if (savedState != null) fsHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF) { m ->
            val devNotifHook = HideDevModeNotifSystemHook(m) { ensureRemotePrefs() }
            hideDevNotifHook = devNotifHook
            devNotifHook.install(classLoader)
            if (savedState != null) devNotifHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH) { m ->
            val ctsHook = CtsFrameworkHook(m) { ensureRemotePrefs() }
            ctsFrameworkHook = ctsHook
            ctsHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_FCM_FIX) { m ->
            val fcmHook = FcmFixSystemHook(m) { ensureRemotePrefs() }
            fcmFixSystemHook = fcmHook
            fcmHook.install(classLoader)
            if (savedState != null) fcmHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER) { m ->
            val launcherHook = UnlockThirdPartyLauncherHook(m) { ensureRemotePrefs() }
            launcherUnlockHook = launcherHook
            launcherHook.install(classLoader)
            if (savedState != null) launcherHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS) { m ->
            val domHook = BlockDomesticPromptsHook(m) { ensureRemotePrefs() }
            domesticPromptsHook = domHook
            domHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE) { m ->
            val flagSecureHook = DisableFlagSecureHook(m) { ensureRemotePrefs() }
            disableFlagSecureHook = flagSecureHook
            flagSecureHook.installSystemServer(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT) { m ->
            val silentRebootHook = BlockSilentRebootHook(m) { ensureRemotePrefs() }
            blockSilentRebootHook = silentRebootHook
            silentRebootHook.installSystemServer(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX) { m ->
            val earlyBackSysServerHook = UpslideEarlyBackSysServerHook(m) { ensureRemotePrefs() }
            upslideEarlyBackSysServerHook = earlyBackSysServerHook
            earlyBackSysServerHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_MULTI_FREEFORM) { m ->
            val ffHook = MultiFreeformHook(m) { ensureRemotePrefs() }
            multiFreeformHook = ffHook
            ffHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL) { m ->
            val privacyHook = VivoPrivacyControlHook(m) { ensureRemotePrefs() }
            vivoPrivacyControlHook = privacyHook
            privacyHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT) { m ->
            val saHook = StrongAuthTimeoutHook(m) { ensureRemotePrefs() }
            strongAuthTimeoutHook = saHook
            saHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_FORCE_FREEFORM_ALL) { m ->
            val ffAllHook = ForceFreeformAllAppsHook(m) { ensureRemotePrefs() }
            forceFreeformAllAppsHook = ffAllHook
            ffAllHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_RECENTS_STEALTH) { m ->
            val rsHook = RecentsStealthKeepAliveHook(m) { ensureRemotePrefs() }
            recentsStealthHook = rsHook
            rsHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_UNIVERSAL_BADGE) { m ->
            val badgeHook = UniversalBadgeHook(m) { ensureRemotePrefs() }
            universalBadgeHook = badgeHook
            badgeHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_HIDE_ROTATION_SUGGESTION) { m ->
            val rotSuggestHook = HideRotationSuggestionHook(m) { ensureRemotePrefs() }
            hideRotationSuggestionHook = rotSuggestHook
            rotSuggestHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_HIDE_DEVICE_ADMINS) { m ->
            val hideAdminsHook = HideDeviceAdminsHook(m) { ensureRemotePrefs() }
            hideDeviceAdminsHook = hideAdminsHook
            hideAdminsHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_CORE_PATCH) { m ->
            val cpHook = CorePatchHook(m) { ensureRemotePrefs() }
            corePatchHook = cpHook
            cpHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_INSTALLER_LOCKER) { m ->
            val ilHook = InstallerLockerHook(m) { ensureRemotePrefs() }
            installerLockerHook = ilHook
            ilHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_MULTI_AUDIO_FOCUS) { m ->
            val audioHook = MultiAudioFocusHook(m) { ensureRemotePrefs() }
            multiAudioFocusHook = audioHook
            audioHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_FLASH_NOTIF) { m ->
            val flashHook = FlashNotificationHook(m) { ensureRemotePrefs() }
            flashNotifHook = flashHook
            flashHook.install(classLoader)
            if (savedState != null) flashHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE) { m ->
            val bypassHook = AutoBypassChargeHook(m) { ensureRemotePrefs() }
            autoBypassChargeHook = bypassHook
            bypassHook.install(classLoader)
            if (savedState != null) bypassHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY) { m ->
            val keepA11yHook = KeepAccessibilityHook(m) { ensureRemotePrefs() }
            keepAccessibilityHook = keepA11yHook
            keepA11yHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_DISABLE_HDR_BOOST) { m ->
            val hdrBoostHook = DisableHdrBoostHook(m) { ensureRemotePrefs() }
            disableHdrBoostHook = hdrBoostHook
            hdrBoostHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE) { m ->
            val vdeHook = VideoDisplayEnhanceHook(m) { ensureRemotePrefs() }
            videoDisplayEnhanceHook = vdeHook
            vdeHook.install(classLoader)
            if (savedState != null) vdeHook.restoreState(savedState)
        }

        runWorkbenchHookInstall { m ->
            WorkbenchGates.installSystemServer(m, classLoader) { ensureRemotePrefs() }
            val wbFilter = WorkbenchAppFilterHook(m) { ensureRemotePrefs() }
            workbenchAppFilterSystemHook = wbFilter
            wbFilter.installSystemServer(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF) { m ->
            val extHook = ExtinguishSystemHook(m) { ensureRemotePrefs() }
            extinguishSystemHook = extHook
            if (savedState != null) extHook.restoreState(savedState)
            extHook.install(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_POP_OUT_BUTTONS) { m ->
            val popOutHook = PopOutButtonsHook(m) { ensureRemotePrefs() }
            popOutButtonsSystemHook = popOutHook
            popOutHook.installSystemServer(classLoader)
        }

        runHookInstall(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK) { m ->
            val sysGameHook = SystemGameUnlockHook(m) { ensureRemotePrefs() }
            systemGameUnlockHook = sysGameHook
            sysGameHook.install(classLoader)
            if (savedState != null) sysGameHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_REFRESH_RATE_LOCK) { m ->
            val rrHook = RefreshRateLockHook(m) { ensureRemotePrefs() }
            refreshRateLockHook = rrHook
            rrHook.install(classLoader)
            if (savedState != null) rrHook.restoreState(savedState)
        }

        runHookInstall(FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT) { m ->
            val nsrHook = NoStorageRestrictHook(m) { ensureRemotePrefs() }
            noStorageRestrictHook = nsrHook
            nsrHook.installSystemServer(classLoader)
        }
    }

    private fun installFingerprintUiHooks(
        cl: ClassLoader,
        appInfo: ApplicationInfo?,
        savedState: Map<*, *>?,
    ) {
        fingerprintUiClassLoader = cl
        if (appInfo != null) fingerprintUiAppInfo = appInfo
        runHookInstall(FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON) { m ->
            val fpHook = CustomFingerprintIconHook(m) { ensureRemotePrefs() }
            customFingerprintIconHook = fpHook
            fpHook.install(cl, appInfo)
            if (savedState != null) fpHook.restoreState(savedState)
        }
    }

    private fun installPackageHooks(
        packageName: String,
        classLoader: ClassLoader?,
        appInfo: ApplicationInfo?,
        processName: String,
        savedState: Map<*, *>?,
    ) {
        when (packageName) {
            FeatureRegistry.PKG_VIVO_SMARTSHOT -> {
                runHookInstall(FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES) { m ->
                    SmartShotShowTouchesHook(m) { ensureRemotePrefs() }.install()
                }
                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val islandHook = IslandAllAppsHook(m) { ensureRemotePrefs() }
                    islandAllAppsHook = islandHook
                    islandHook.installSmartShotBridge(classLoader)
                }
                classLoader?.let { cl ->
                    runHookInstall(FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE) { m ->
                        val fsHook = DisableFlagSecureHook(m) { ensureRemotePrefs() }
                        disableFlagSecureHook = fsHook
                        fsHook.installCaptureHelper(cl)
                    }
                }
            }
            FeatureRegistry.PKG_VIVO_NIGHTPEARL -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) { m ->
                    val hook = NightPearlAodMusicHook(m) { ensureRemotePrefs() }
                    nightPearlAodMusicHook = hook
                    hook.installNightPearl(cl, appInfo?.sourceDir)
                }
            }
            FeatureRegistry.PKG_BBK_UPDATER,
            FeatureRegistry.PKG_VIVO_DAEMON -> {
                runHookInstall(FeatureRegistry.FEATURE_BLOCK_VIVO_OTA) { m ->
                    val otaHook = BlockVivoOtaHook(m, packageName) { ensureRemotePrefs() }
                    blockVivoOtaHook = otaHook
                    otaHook.install()
                }
                if (packageName == FeatureRegistry.PKG_VIVO_DAEMON && classLoader != null) {
                    runHookInstall(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK) { m ->
                        val lbHook = LowBatteryUnlockHook(m) { ensureRemotePrefs() }
                        lowBatteryUnlockHook = lbHook
                        lbHook.installDaemonService(classLoader, appInfo)
                    }
                }
            }
            FeatureRegistry.PKG_SYSTEMUI -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_SYSTEMUI_AI_TO_HISTORY) { m ->
                    val aiHook = SystemUiAiToHistoryHook(m) { ensureRemotePrefs() }
                    aiToHistoryHook = aiHook
                    aiHook.install(cl)
                    if (savedState != null) aiHook.restoreState(savedState)
                }

                runHookInstall(FeatureRegistry.FEATURE_SYSTEMUI_WIFI_FLOW) { m ->
                    val flowHook = SystemUiWifiFlowHook(m) { ensureRemotePrefs() }
                    wifiFlowHook = flowHook
                    flowHook.install(cl)
                    if (savedState != null) flowHook.restoreState(savedState)
                }

                runHookInstall(FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF) { m ->
                    HideDevModeHoodSystemUiHook(m) { ensureRemotePrefs() }.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH) { m ->
                    CtsSystemUiHomeHook(m) { ensureRemotePrefs() }.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY) { m ->
                    val clipHook = ClipboardOverlayHook(m) { ensureRemotePrefs() }
                    clipboardOverlayHook = clipHook
                    clipHook.install(cl)
                    if (savedState != null) clipHook.restoreState(savedState)
                }

                runHookInstall(FeatureRegistry.FEATURE_COMPACT_CALL_BANNER) { m ->
                    val callHook = CompactCallHeadsUpHook(m) { ensureRemotePrefs() }
                    compactCallBannerHook = callHook
                    callHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE) { m ->
                    val fsHook = DisableFlagSecureHook(m) { ensureRemotePrefs() }
                    disableFlagSecureHook = fsHook
                    fsHook.installCaptureHelper(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF) { m ->
                    val unlockUiHook = SysNotifUnlockUiHook(m) { ensureRemotePrefs() }
                    sysNotifUnlockUiHook = unlockUiHook
                    unlockUiHook.installSystemUiPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_POWER_MENU_PLUS) { m ->
                    val pmHook = PowerMenuHook(m) { ensureRemotePrefs() }
                    powerMenuHook = pmHook
                    pmHook.install(cl)
                    val aospHook = AospPowerMenuHook(m) { ensureRemotePrefs() }
                    aospPowerMenuHook = aospHook
                    aospHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val islHook = IslandAllAppsHook(m) { ensureRemotePrefs() }
                    islandAllAppsHook = islHook
                    islHook.onPluginClassLoaderDiscovered = { pluginCl ->
                        applySystemUiPluginHooks(pluginCl)
                    }
                    islHook.installPlugin(cl)
                    if (savedState != null) islHook.restoreState(savedState)

                    val springHook = IslandSpringAnimHook(m) { ensureRemotePrefs() }
                    islandSpringAnimHook = springHook
                    springHook.install(cl)

                    val waveHook = IslandMusicWaveRealHook(m) { ensureRemotePrefs() }
                    islandMusicWaveRealHook = waveHook
                    waveHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_GLOW) { m ->
                    val glowHook = IslandGlowHook(m) { ensureRemotePrefs() }
                    islandGlowHook = glowHook
                    glowHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS) { m ->
                    val sysEvHook = IslandSystemEventsHook(m) { ensureRemotePrefs() }
                    islandSystemEventsHook = sysEvHook
                    sysEvHook.installSystemUi(cl, isPrimaryProcess = (processName == FeatureRegistry.PKG_SYSTEMUI))
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val aodHook = AodMusicCoverHook(m) { ensureRemotePrefs() }
                    aodMusicCoverHook = aodHook
                    aodHook.installKeyguardPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_MUSIC_COVER_FLIP) { m ->
                    val flipHook = MusicCoverFlipHook(m) { ensureRemotePrefs() }
                    musicCoverFlipHook = flipHook
                    flipHook.install(cl)
                }

                // Overlay-only SystemUI hooks must run strictly in the primary com.android.systemui
                // process (never inside com.vivo.systemuiplugin:island) to avoid duplicate overlays.
                if (processName == FeatureRegistry.PKG_SYSTEMUI) {
                    runHookInstall(FeatureRegistry.FEATURE_ISLAND_LOCK) { m ->
                        val lockHook = islandLockHook
                            ?: LockIslandHook(m) { ensureRemotePrefs() }.also { islandLockHook = it }
                        lockHook.installSystemUi(cl)
                    }

                    runHookInstall(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP) { m ->
                        val lyricHook = IslandLyricStripHook(m) { ensureRemotePrefs() }
                        islandLyricStripHook = lyricHook
                        if (savedState != null) lyricHook.restoreState(savedState)
                        lyricHook.install(cl)
                        val fontHook = PlayerLyricsFontHook(m) { ensureRemotePrefs() }
                        playerLyricsFontHook = fontHook
                        fontHook.install()
                    }

                    runHookInstall(FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX) { m ->
                        val earlyBackSysUiHook = UpslideEarlyBackSysUiHook(m) { ensureRemotePrefs() }
                        upslideEarlyBackSysUiHook = earlyBackSysUiHook
                        earlyBackSysUiHook.install(cl)
                    }

                    runHookInstall(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF) { m ->
                        val extUiHook = ExtinguishUiHook(m) { ensureRemotePrefs() }
                        extinguishUiHook = extUiHook
                        extUiHook.install(cl)
                    }

                    runHookInstall(FeatureRegistry.FEATURE_POP_OUT_BUTTONS) { m ->
                        val popOutUi = PopOutButtonsHook(m) { ensureRemotePrefs() }
                        popOutButtonsSysUiHook = popOutUi
                        popOutUi.installSystemUi()
                    }

                    runHookInstall(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) { m ->
                        val npUiHook = NightPearlAodMusicHook(m) { ensureRemotePrefs() }
                        nightPearlAodMusicHook = npUiHook
                        npUiHook.prepareSystemUiHost()
                    }

                    runHookInstall(FeatureRegistry.FEATURE_MULTI_FREEFORM) { m ->
                        val ffUiHook = MultiFreeformHook(m) { ensureRemotePrefs() }
                        multiFreeformHook = ffUiHook
                        ffUiHook.installSystemUi(cl)
                    }
                }

                runHookInstall(FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK) { m ->
                    val clockHook = CenteredNotifClockHook(m) { ensureRemotePrefs() }
                    centeredNotifClockHook = clockHook
                    clockHook.installSystemUi()
                    clockHook.installPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS) { m ->
                    val matNotifHook = MaterialNotificationsHook(m) { ensureRemotePrefs() }
                    materialNotificationsHook = matNotifHook
                    matNotifHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_AOSP_VOLUME_BAR) { m ->
                    val volHook = VolumeDialogStyleHook(m) { ensureRemotePrefs() }
                    volumeDialogStyleHook = volHook
                    if (savedState != null) volHook.restoreState(savedState)
                    volHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER) { m ->
                    val fsHook = freestyleControlCenterHook ?: FreestyleControlCenterHook(m) { ensureRemotePrefs() }
                        .also { freestyleControlCenterHook = it }
                    fsHook.installSystemUi(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER) { m ->
                    val fsHook = freestyleControlCenterHook ?: FreestyleControlCenterHook(m) { ensureRemotePrefs() }
                        .also { freestyleControlCenterHook = it }
                    fsHook.installSystemUi(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL) { m ->
                    val mediaFillHook = ControlCenterMediaArtFillHook(m) { ensureRemotePrefs() }
                    ccMediaArtFillHook = mediaFillHook
                    mediaFillHook.installSystemUi(cl)
                }

                if (!processName.contains(":") && android.os.Build.VERSION.SDK_INT < 37) {
                    runHookInstall(FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME) { m ->
                        val liquidHook = LockscreenLiquidHook(m) { ensureRemotePrefs() }
                        lockscreenLiquidHook = liquidHook
                        liquidHook.installSystemUi(cl)
                    }
                }

                if (!processName.contains(":") && android.os.Build.VERSION.SDK_INT >= 36) {
                    runHookInstall(FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES) { m ->
                        val tplHook = LockscreenClockTemplatesHook(m) { ensureRemotePrefs() }
                        lockscreenClockTemplatesHook = tplHook
                        tplHook.installSystemUi(cl, savedState)
                    }
                }

                runHookInstall(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK) { m ->
                    val lbHook = LowBatteryUnlockHook(m) { ensureRemotePrefs() }
                    lowBatteryUnlockHook = lbHook
                    lbHook.installSystemUi(cl)
                }

                listenForSystemUiPluginClassLoader()

                // Replay already-loaded SystemUIPlugin ClassLoaders after LSPosed Hot Reload
                // so Power Menu+ and Island plugin hooks survive APK overwrites without SystemUI restart.
                (savedState?.get("sysui_plugin_cls") as? List<*>)?.forEach { entry ->
                    val pluginCl = entry as? ClassLoader ?: return@forEach
                    applySystemUiPluginHooks(pluginCl)
                }
                (savedState?.get("nightpearl_plugin_cls") as? Map<*, *>)?.forEach { (k, v) ->
                    val pluginCl = k as? ClassLoader ?: return@forEach
                    applyNightPearlPluginHooks(pluginCl, v as? String)
                }
                (savedState?.get("music_widget_cls") as? Map<*, *>)?.forEach { (k, v) ->
                    val pluginCl = k as? ClassLoader ?: return@forEach
                    applySystemUiMusicWidgetPluginHooks(pluginCl, v as? String)
                }
                if (processName == FeatureRegistry.PKG_SYSTEMUI) {
                    nightPearlAodMusicHook?.discoverLiveNightPearlPlugin { pluginCl ->
                        applyNightPearlPluginHooks(pluginCl, null)
                    }
                    playerLyricsFontHook?.discoverLiveMusicWidgetPlugin { pluginCl ->
                        applySystemUiMusicWidgetPluginHooks(pluginCl, null)
                    }
                }

                runHookInstall(FeatureRegistry.FEATURE_UNIVERSAL_BADGE) { m ->
                    val badgeSysUi = UniversalBadgeSystemUiHook(m) { ensureRemotePrefs() }
                    universalBadgeSysUiHook = badgeSysUi
                    badgeSysUi.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK) { m ->
                    val headsUpHook = PerAppHeadsUpBlockHook(m) { ensureRemotePrefs() }
                    perAppHeadsUpBlockHook = headsUpHook
                    headsUpHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_KEEP_LOCKSCREEN_NOTIF) { m ->
                    val lockNotifHook = KeepLockscreenNotifHook(m) { ensureRemotePrefs() }
                    keepLockscreenNotifHook = lockNotifHook
                    lockNotifHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR) { m ->
                    val sbHook = CustomStatusBarHook(m) { ensureRemotePrefs() }
                    customStatusBarHook = sbHook
                    sbHook.install(cl)
                    if (savedState != null) sbHook.restoreState(savedState)
                }

                runHookInstall(FeatureRegistry.FEATURE_RANDOM_PIN_PAD) { m ->
                    val pinHook = RandomPinPadHook(m) { ensureRemotePrefs() }
                    randomPinPadHook = pinHook
                    pinHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER) { m ->
                    val elasticHook = KeyguardBouncerElasticHook(m) { ensureRemotePrefs() }
                    keyguardElasticHook = elasticHook
                    elasticHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_STATUS_BAR_DOUBLE_TAP) { m ->
                    val sbDtHook = StatusBarDoubleTapHook(m) { ensureRemotePrefs() }
                    statusBarDoubleTapHook = sbDtHook
                    sbDtHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF) { m ->
                    val lsHook = LsposedIslandHook(m) { ensureRemotePrefs() }
                    lsposedIslandHook = lsHook
                    lsHook.installUi(cl, FeatureRegistry.PKG_SYSTEMUI)
                }

                runHookInstall(FeatureRegistry.FEATURE_NOTIF_GAP_FIX) { m ->
                    val gapHook = NotificationGapFixHook(m) { ensureRemotePrefs() }
                    notificationGapFixHook = gapHook
                    gapHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK) { m ->
                    val sigHook = DualSimSignalStackHook(m) { ensureRemotePrefs() }
                    dualSimSignalStackHook = sigHook
                    sigHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON) { m ->
                    val bpFpHook = BiometricPromptFpIconHook(m) { ensureRemotePrefs() }
                    biometricPromptFpIconHook = bpFpHook
                    bpFpHook.install(cl)
                }

                runWorkbenchHookInstall { m ->
                    WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
                    WorkbenchGates.installUi(m, cl) { ensureRemotePrefs() }
                    WorkbenchDesktopEntry.install(m, cl) { ensureRemotePrefs() }
                    val wbUiFilter = WorkbenchAppFilterHook(m) { ensureRemotePrefs() }
                    workbenchAppFilterUiHook = wbUiFilter
                    wbUiFilter.installUi(cl)
                }

                if (!processName.contains(":")) {
                    runHookInstall(FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS) { m ->
                        val wsHook = WindowStyleLockscreenHook(m)
                        windowStyleLockscreenHook = wsHook
                        wsHook.install(cl)
                    }
                }
            }
            FeatureRegistry.PKG_VIVO_UPSLIDE -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH) { m ->
                    val gestureHook = CtsVivoGestureHook(m) { ensureRemotePrefs() }
                    ctsVivoGestureHook = gestureHook
                    gestureHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX) { m ->
                    val earlyBackHook = UpslideEarlyBackFixHook(m) { ensureRemotePrefs() }
                    upslideEarlyBackFixHook = earlyBackHook
                    earlyBackHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_RECENTS_STEALTH) { m ->
                    val rsHook = RecentsStealthKeepAliveHook(m) { ensureRemotePrefs() }
                    recentsStealthHook = rsHook
                    rsHook.installUpSlide(cl)
                }

                runWorkbenchHookInstall { m ->
                    WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
                }

                runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL) { m ->
                    val pillHook = LauncherHomePillHook(m) { ensureRemotePrefs() }
                    launcherHomePillUpslideHook = pillHook
                    pillHook.installUpslide(cl)
                }
            }
            FeatureRegistry.PKG_BBK_LAUNCHER,
            FeatureRegistry.PKG_AOSP_LAUNCHER -> {
                val cl = classLoader ?: return
                if (packageName == FeatureRegistry.PKG_BBK_LAUNCHER) {
                    LauncherCompatResolver.primeApkPath(appInfo?.sourceDir)
                    runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                        val launcherHook = IslandLauncherHook(m) { ensureRemotePrefs() }
                        islandLauncherHook = launcherHook
                        launcherHook.install(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM) { m ->
                        val genieHook = LauncherGenieAnimHook(m) { ensureRemotePrefs() }
                        launcherGenieAnimHook = genieHook
                        genieHook.install(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE) { m ->
                        val sizeHook = LauncherIconSizeHook(m) { ensureRemotePrefs() }
                        launcherIconSizeHook = sizeHook
                        sizeHook.install()
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL) { m ->
                        val pillHook = LauncherHomePillHook(m) { ensureRemotePrefs() }
                        launcherHomePillLauncherHook = pillHook
                        pillHook.installLauncher()
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS) { m ->
                        val shakeHook = LauncherShakePhysicsHook(m) { ensureRemotePrefs() }
                        launcherShakePhysicsHook = shakeHook
                        shakeHook.install()
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME) { m ->
                        val pixelHook = LauncherPixelHomeHook(m) { ensureRemotePrefs() }
                        launcherPixelHomeHook = pixelHook
                        pixelHook.install()
                    }
                    runCatching {
                        val wpHook = LauncherWorkProfileFixHook(this)
                        launcherWorkProfileFixHook = wpHook
                        wpHook.install(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK) { m ->
                        val lbHook = LowBatteryUnlockHook(m) { ensureRemotePrefs() }
                        lowBatteryUnlockHook = lbHook
                        lbHook.installLauncher(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_RECENTS_RAM_INFO) { m ->
                        val savedQuickstepCls = (savedState?.get("quickstep_plugin_cls") as? List<*>)
                            ?.filterIsInstance<ClassLoader>()
                            .orEmpty()
                        val ramHook = RecentsRamInfoHook(m) { ensureRemotePrefs() }
                        ramHook.setPluginClassLoaderCallback { pluginCl ->
                            discoveredQuickstepPluginClassLoaders.add(pluginCl)
                            HookDiagnosticTracker.registerClassLoader(pluginCl)
                        }
                        recentsRamInfoHook = ramHook
                        ramHook.installLauncher(cl, savedQuickstepCls)
                        listenForQuickstepPluginClassLoader()
                    }
                }
                runWorkbenchHookInstall { m ->
                    WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
                    if (WorkbenchGates.isUiProcess(processName)) {
                        WorkbenchGates.installUi(m, cl) { ensureRemotePrefs() }
                        WorkbenchLauncherEntryHook.install(m, cl) { ensureRemotePrefs() }
                    }
                }
                if (!processName.contains(":")) {
                    runHookInstall(FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS) { m ->
                        val wsHook = WindowStyleLauncherHook(m)
                        windowStyleLauncherHook = wsHook
                        wsHook.install(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_LAUNCHER_CYLINDER_FX) { m ->
                        val cylinderHook = LauncherCylinderHook(m) { ensureRemotePrefs() }
                        launcherCylinderHook = cylinderHook
                        cylinderHook.install(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_GOOGLE_FEED) { m ->
                        val gfHook = GoogleFeedLauncherHook(m) { ensureRemotePrefs() }
                        googleFeedHook = gfHook
                        if (savedState != null) gfHook.restoreState(savedState)
                        gfHook.install(cl)
                    }
                    runHookInstall(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP) { m ->
                        val fontHook = PlayerLyricsFontHook(m) { ensureRemotePrefs() }
                        playerLyricsFontHook = fontHook
                        fontHook.install()
                    }
                }
            }
            FeatureRegistry.PKG_VIVO_MOODCUBE -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS) { m ->
                    val wsHook = WindowStyleMoodCubeHook(m)
                    windowStyleMoodCubeHook = wsHook
                    wsHook.install(cl)
                }
            }
            FeatureRegistry.PKG_VIVO_RECENTS -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_RECENTS_RAM_INFO) { m ->
                    val ramHook = RecentsRamInfoHook(m) { ensureRemotePrefs() }
                    recentsRamInfoHook = ramHook
                    ramHook.installPlugin(cl)
                }
                runWorkbenchHookInstall { m ->
                    WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
                    if (WorkbenchGates.isUiProcess(processName)) {
                        WorkbenchGates.installUi(m, cl) { ensureRemotePrefs() }
                    }
                }
            }
            FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF) { m ->
                    val unlockUiHook = SysNotifUnlockUiHook(m) { ensureRemotePrefs() }
                    sysNotifUnlockUiHook = unlockUiHook
                    unlockUiHook.installSystemUiPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val islHook = IslandAllAppsHook(m) { ensureRemotePrefs() }
                    islandAllAppsHook = islHook
                    islHook.installPlugin(cl)

                    val springHook = IslandSpringAnimHook(m) { ensureRemotePrefs() }
                    islandSpringAnimHook = springHook
                    springHook.install(cl)

                    val waveHook = IslandMusicWaveRealHook(m) { ensureRemotePrefs() }
                    islandMusicWaveRealHook = waveHook
                    waveHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_POWER_MENU_PLUS) { m ->
                    val pmHook = PowerMenuHook(m) { ensureRemotePrefs() }
                    powerMenuHook = pmHook
                    pmHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF) { m ->
                    val lsHook = LsposedIslandHook(m) { ensureRemotePrefs() }
                    lsposedIslandHook = lsHook
                    lsHook.installUi(cl, FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_GLOW) { m ->
                    val glowHook = IslandGlowHook(m) { ensureRemotePrefs() }
                    islandGlowHook = glowHook
                    glowHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS) { m ->
                    val sysEvHook = IslandSystemEventsHook(m) { ensureRemotePrefs() }
                    islandSystemEventsHook = sysEvHook
                    sysEvHook.installPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_LOCK) { m ->
                    val lockHook = islandLockHook
                        ?: LockIslandHook(m) { ensureRemotePrefs() }.also { islandLockHook = it }
                    lockHook.installPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val aodHook = AodMusicCoverHook(m) { ensureRemotePrefs() }
                    aodMusicCoverHook = aodHook
                    aodHook.installKeyguardPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_MUSIC_COVER_FLIP) { m ->
                    val flipHook = MusicCoverFlipHook(m) { ensureRemotePrefs() }
                    musicCoverFlipHook = flipHook
                    flipHook.install(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP) { m ->
                    val fontHook = PlayerLyricsFontHook(m) { ensureRemotePrefs() }
                    playerLyricsFontHook = fontHook
                    fontHook.install()
                }

                runHookInstall(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK) { m ->
                    val lbHook = LowBatteryUnlockHook(m) { ensureRemotePrefs() }
                    lowBatteryUnlockHook = lbHook
                    lbHook.installSystemUiPlugin(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL) { m ->
                    val mediaFillHook = ccMediaArtFillHook
                        ?: ControlCenterMediaArtFillHook(m) { ensureRemotePrefs() }.also {
                            ccMediaArtFillHook = it
                        }
                    mediaFillHook.installSystemUi(cl)
                    mediaFillHook.installPlugin(cl)
                }

                if (android.os.Build.VERSION.SDK_INT >= 36) {
                    runHookInstall(FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES) { m ->
                        val tplHook = lockscreenClockTemplatesHook
                            ?: LockscreenClockTemplatesHook(m) { ensureRemotePrefs() }.also {
                                lockscreenClockTemplatesHook = it
                            }
                        tplHook.installSystemUiPlugin(cl)
                    }
                }

                runWorkbenchHookInstall { m ->
                    WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
                }
            }
            FeatureRegistry.PKG_VIVO_AOD -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) { m ->
                    val aodHook = AodMusicCoverHook(m) { ensureRemotePrefs() }
                    aodMusicCoverHook = aodHook
                    aodHook.installAod(cl)
                }
            }
            FeatureRegistry.PKG_VIVO_FINGERPRINTUI -> {
                val cl = classLoader ?: return
                installFingerprintUiHooks(cl, appInfo, savedState)
            }
            FeatureRegistry.PKG_VIVO_MUSIC_WIDGET -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val mHook = MusicIslandHook(m) { ensureRemotePrefs() }
                    musicIslandHook = mHook
                    mHook.install(cl, appInfo)

                    val panelHook = MusicPlayPanelHook(m) { ensureRemotePrefs() }
                    musicPlayPanelHook = panelHook
                    panelHook.install(cl)
                    mHook.onPinChanged = { panelHook.forceRebindFromPin() }
                }
                runHookInstall(FeatureRegistry.FEATURE_MUSIC_COVER_FLIP) { m ->
                    val flipHook = MusicCoverFlipHook(m) { ensureRemotePrefs() }
                    musicCoverFlipHook = flipHook
                    flipHook.install(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP) { m ->
                    val lyricsHook = PlayerLyricsHook(m) { ensureRemotePrefs() }
                    playerLyricsHook = lyricsHook
                    lyricsHook.install(cl)
                    if (savedState != null) lyricsHook.restoreState(savedState)
                    val fontHook = PlayerLyricsFontHook(m) { ensureRemotePrefs() }
                    playerLyricsFontHook = fontHook
                    fontHook.install()
                    fontHook.installPlugin(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) { m ->
                    val npHook = NightPearlAodMusicHook(m) { ensureRemotePrefs() }
                    nightPearlAodMusicHook = npHook
                    npHook.installMusicWidgetMix(cl, appInfo?.sourceDir)
                }
            }
            FeatureRegistry.PKG_SETTINGS -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF) { m ->
                    SysNotifUnlockUiHook(m) { ensureRemotePrefs() }.installSettingsApp(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_SETTINGS_HOME_ENTRY) { m ->
                    val entryHook = SettingsHomeEntryHook(m) { ensureRemotePrefs() }
                    settingsHomeEntryHook = entryHook
                    entryHook.install(cl, appInfo)
                }
                runHookInstall(FeatureRegistry.FEATURE_SETTINGS_CASK_SCROLL) { m ->
                    val caskHook = SettingsCaskScrollHook(m) { ensureRemotePrefs() }
                    settingsCaskHook = caskHook
                    caskHook.install(cl)
                }
                runWorkbenchHookInstall { m ->
                    WorkbenchGates.installCore(m, cl) { ensureRemotePrefs() }
                    WorkbenchGates.hookSettingsDeviceType(m, cl) { ensureRemotePrefs() }
                }
            }
            FeatureRegistry.PKG_GOOGLE_APP -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH) { m ->
                    CtsGoogleAppHook(m) { ensureRemotePrefs() }.install(cl, appInfo, processName)
                }
            }
            FeatureRegistry.PKG_GMS -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_FCM_FIX) { m ->
                    val gmsHook = FcmFixGmsHook(m) { ensureRemotePrefs() }
                    fcmFixGmsHook = gmsHook
                    gmsHook.install(cl, processName)
                }
            }
            FeatureRegistry.PKG_VIVO_SPS -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT) { m ->
                    val silentRebootHook = BlockSilentRebootHook(m) { ensureRemotePrefs() }
                    blockSilentRebootHook = silentRebootHook
                    silentRebootHook.installVivoSps(cl)
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_ALL_APPS) { m ->
                    val mHook = MusicIslandHook(m) { ensureRemotePrefs() }
                    musicIslandHook = mHook
                    val panelHook = MusicPlayPanelHook(m) { ensureRemotePrefs() }
                    musicPlayPanelHook = panelHook
                    mHook.onPinChanged = { panelHook.forceRebindFromPin() }
                    listenForMusicWidgetSpsClassLoader(mHook)
                }

                runHookInstall(FeatureRegistry.FEATURE_MUSIC_COVER_FLIP) { m ->
                    val flipHook = MusicCoverFlipHook(m) { ensureRemotePrefs() }
                    musicCoverFlipHook = flipHook
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP) { m ->
                    val fontHook = PlayerLyricsFontHook(m) { ensureRemotePrefs() }
                    playerLyricsFontHook = fontHook
                    fontHook.install()
                }

                runHookInstall(FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) { m ->
                    val npHook = NightPearlAodMusicHook(m) { ensureRemotePrefs() }
                    nightPearlAodMusicHook = npHook
                }

                // Replay already-loaded MusicWidgetMix ClassLoaders after LSPosed Hot Reload
                (savedState?.get("music_widget_cls") as? Map<*, *>)?.forEach { (k, v) ->
                    val pluginCl = k as? ClassLoader ?: return@forEach
                    applyMusicWidgetPluginHooks(pluginCl, v as? String)
                }
            }
            FeatureRegistry.PKG_VIVO_GAMECUBE -> {
                // Skip :daemon process (GameDaemonService) — only hook :assistantui / main UI
                if (processName.endsWith(":daemon")) return
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_ROG_REALTIME_HUD) { m ->
                    val hudHook = RogRealtimeHudHook(m) { ensureRemotePrefs() }
                    rogHudHook = hudHook
                    hudHook.install(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK) { m ->
                    val sharedBridge = runCatching {
                        val apkPath = appInfo?.sourceDir
                        if (!apkPath.isNullOrEmpty()) {
                            System.loadLibrary("dexkit")
                            DexKitBridge.create(apkPath)
                        } else {
                            null
                        }
                    }.getOrNull()
                    try {
                        val unlockHook = GameCubeUnlockHook(m) { ensureRemotePrefs() }
                        gameCubeUnlockHook = unlockHook
                        unlockHook.install(cl, appInfo, sharedBridge)

                        val gpuHook = GameCubeGpuPanelHook(m) { ensureRemotePrefs() }
                        gameCubeGpuPanelHook = gpuHook
                        gpuHook.install(cl, sharedBridge)

                        val monsterHook = GameCubeMonsterPlusHook(m) { ensureRemotePrefs() }
                        gameCubeMonsterPlusHook = monsterHook
                        monsterHook.install(cl, sharedBridge)

                        val vaaMemcHook = GameCubeVaaMemcHook(m) { ensureRemotePrefs() }
                        gameCubeVaaMemcHook = vaaMemcHook
                        vaaMemcHook.install(cl, sharedBridge)

                        val touchRateHook = GameCubeTouchRateHook(m) { ensureRemotePrefs() }
                        gameCubeTouchRateHook = touchRateHook
                        touchRateHook.install(cl, sharedBridge)
                    } finally {
                        runCatching { sharedBridge?.close() }
                    }

                    val fiHook = GameCubeFiCustomHook(m) { ensureRemotePrefs() }
                    gameCubeFiCustomHook = fiHook
                    fiHook.install(cl)

                    val srHook = GameCubeSrCustomHook(m) { ensureRemotePrefs() }
                    gameCubeSrCustomHook = srHook
                    srHook.install(cl, appInfo)
                }
                runHookInstall(FeatureRegistry.FEATURE_GAMECUBE_PANEL_TEMPS) { m ->
                    val tempsHook = GameCubePanelTempsHook(m) { ensureRemotePrefs() }
                    gameCubePanelTempsHook = tempsHook
                    tempsHook.install(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_GAMECUBE_PERF_STATS) { m ->
                    val perfHook = GameCubePerfStatsHook(m) { ensureRemotePrefs() }
                    gameCubePerfStatsHook = perfHook
                    perfHook.install(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF) { m ->
                    val extGcHook = ExtinguishGameCubeHook(m) { ensureRemotePrefs() }
                    extinguishGameCubeHook = extGcHook
                    extGcHook.install(cl)
                }
                runHookInstall(FeatureRegistry.FEATURE_PERF_BENCHMARK) { m ->
                    val perfRecHook = PerfBenchmarkGameCubeHook(m) { ensureRemotePrefs() }
                    perfBenchmarkGameCubeHook = perfRecHook
                    perfRecHook.install(cl)
                }
            }
            FeatureRegistry.PKG_VIVO_GAMEWATCH -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_GAMECUBE_UNLOCK) { m ->
                    val gwHook = GameWatchMemcThermalHook(m) { ensureRemotePrefs() }
                    gameWatchMemcThermalHook = gwHook
                    gwHook.install(cl, appInfo)
                }
            }
            FeatureRegistry.PKG_VIVO_CAMERA -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK) { m ->
                    val lbHook = LowBatteryUnlockHook(m) { ensureRemotePrefs() }
                    lowBatteryUnlockHook = lbHook
                    lbHook.installCamera(cl, appInfo)
                }
            }
            FeatureRegistry.PKG_PACKAGE_INSTALLER -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER) { m ->
                    val pkgInstHook = CleanPackageInstallerHook(m) { ensureRemotePrefs() }
                    cleanPackageInstallerHook = pkgInstHook
                    pkgInstHook.install(cl)
                }
            }
            FeatureRegistry.PKG_EXTERNAL_STORAGE -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT) { m ->
                    val nsrHook = NoStorageRestrictHook(m) { ensureRemotePrefs() }
                    noStorageRestrictHook = nsrHook
                    nsrHook.installExternalStorage(cl)
                }
            }
            FeatureRegistry.PKG_DOCUMENTSUI,
            FeatureRegistry.PKG_GOOGLE_DOCUMENTSUI,
            -> {
                val cl = classLoader ?: return
                runHookInstall(FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT) { m ->
                    val nsrHook = NoStorageRestrictHook(m) { ensureRemotePrefs() }
                    noStorageRestrictHook = nsrHook
                    nsrHook.installDocumentsUi(cl, packageName)
                }
            }
            FeatureRegistry.PKG_BBK_THEME -> {
                val cl = classLoader ?: return
                if (android.os.Build.VERSION.SDK_INT >= 36) {
                    runHookInstall(FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES) { m ->
                        val tplHook = LockscreenClockTemplatesHook(m) { ensureRemotePrefs() }
                        lockscreenClockTemplatesHook = tplHook
                        tplHook.installThemeEditor(cl, savedState)
                    }
                }
            }
            else -> {
                val cl = classLoader ?: return
                runHookInstall(HookPreferences.KEY_EXTRA_KSU_HIDE_JAILBREAK) { m ->
                    val ksuHook = KsuHideJailbreakHook(m) { ensureRemotePrefs() }
                    if (ksuHook.install(cl, packageName, appInfo)) {
                        ksuHideJailbreakHook = ksuHook
                    }
                }
            }
        }
    }

    private fun applySystemUiPluginHooks(pluginCl: ClassLoader) {
        discoveredSystemUiPluginClassLoaders.add(pluginCl)
        HookDiagnosticTracker.registerClassLoader(pluginCl)
        aiToHistoryHook?.tryHookPluginClassLoader(pluginCl)
        sysNotifUnlockUiHook?.installSystemUiPlugin(pluginCl)
        islandAllAppsHook?.installPlugin(pluginCl)
        islandSpringAnimHook?.install(pluginCl)
        islandMusicWaveRealHook?.install(pluginCl)
        islandGlowHook?.install(pluginCl)
        islandSystemEventsHook?.installPlugin(pluginCl)
        islandLockHook?.installPlugin(pluginCl)
        aodMusicCoverHook?.installKeyguardPlugin(pluginCl)
        musicCoverFlipHook?.install(pluginCl)
        powerMenuHook?.install(pluginCl)
        centeredNotifClockHook?.installPlugin(pluginCl)
        freestyleControlCenterHook?.installPlugin(pluginCl)
        ccMediaArtFillHook?.installPlugin(pluginCl)
        lockscreenLiquidHook?.installSystemUiPlugin(pluginCl)
        lockscreenClockTemplatesHook?.installSystemUiPlugin(pluginCl)
        lowBatteryUnlockHook?.installSystemUiPlugin(pluginCl)
    }

    private fun applyMusicWidgetPluginHooks(pluginCl: ClassLoader, dexPath: String?) {
        val cleanPath = dexPath?.takeIf { it.isNotEmpty() }
        discoveredMusicWidgetClassLoaders[pluginCl] = cleanPath.orEmpty()
        HookDiagnosticTracker.registerClassLoader(pluginCl)
        musicIslandHook?.installSpsPlugin(pluginCl, cleanPath)
        musicCoverFlipHook?.install(pluginCl)
        musicPlayPanelHook?.install(pluginCl)
        playerLyricsFontHook?.installPlugin(pluginCl)
        nightPearlAodMusicHook?.installMusicWidgetMix(pluginCl, cleanPath)
    }

    private fun applySystemUiMusicWidgetPluginHooks(pluginCl: ClassLoader, dexPath: String?) {
        val cleanPath = dexPath?.takeIf { it.isNotEmpty() }
        discoveredMusicWidgetClassLoaders[pluginCl] = cleanPath.orEmpty()
        HookDiagnosticTracker.registerClassLoader(pluginCl)
        playerLyricsFontHook?.installPlugin(pluginCl)
    }

    private fun applyNightPearlPluginHooks(pluginCl: ClassLoader, dexPath: String?) {
        val cleanPath = dexPath?.takeIf { it.isNotEmpty() }
        discoveredNightPearlPluginClassLoaders[pluginCl] = cleanPath.orEmpty()
        HookDiagnosticTracker.registerClassLoader(pluginCl)
        nightPearlAodMusicHook?.installSystemUiNightPearlPlugin(pluginCl, cleanPath)
    }

    private fun listenForQuickstepPluginClassLoader() {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            for (ctor in baseDexCls.declaredConstructors) {
                hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!tornDownForHotReload) {
                            val cl = chain.thisObject as? ClassLoader
                            val firstArg = runCatching { chain.getArg(0)?.toString() }.getOrNull().orEmpty()
                            if (cl != null && firstArg.contains("QuickstepPlugin", ignoreCase = true)) {
                                discoveredQuickstepPluginClassLoaders.add(cl)
                                HookDiagnosticTracker.registerClassLoader(cl)
                                recentsRamInfoHook?.installPlugin(cl)
                            }
                        }
                        res
                    }
            }
            log(Log.INFO, TAG, "Listening for QuickstepPlugin ClassLoader")
        }.onFailure { err ->
            log(Log.WARN, TAG, "Failed to hook BaseDexClassLoader for QuickstepPlugin", err)
        }
    }

    private fun listenForSystemUiPluginClassLoader() {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            for (ctor in baseDexCls.declaredConstructors) {
                hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val cl = chain.thisObject as? ClassLoader
                        val firstArg = runCatching { chain.getArg(0)?.toString() }.getOrNull().orEmpty()
                        if (cl != null && firstArg.contains("SystemUIPlugin", ignoreCase = true)) {
                            applySystemUiPluginHooks(cl)
                        } else if (cl != null && firstArg.contains("NightPearl", ignoreCase = true)) {
                            val dexPath = firstArg.substringBefore(':').takeIf { it.endsWith(".apk") || it.endsWith(".jar") }
                            applyNightPearlPluginHooks(cl, dexPath)
                        } else if (cl != null && firstArg.contains("musicwidgetmix", ignoreCase = true)) {
                            val dexPath = firstArg.substringBefore(':').takeIf { it.endsWith(".apk") || it.endsWith(".jar") }
                            applySystemUiMusicWidgetPluginHooks(cl, dexPath)
                        }
                        res
                    }
            }
            log(Log.INFO, TAG, "Listening for SystemUIPlugin ClassLoader (shared)")
        }.onFailure { err ->
            HookDiagnosticTracker.recordModuleWarning("Failed to hook BaseDexClassLoader in SystemUI", err)
            log(Log.WARN, TAG, "Failed to hook BaseDexClassLoader", err)
        }
    }

    private fun listenForMusicWidgetSpsClassLoader(mHook: MusicIslandHook) {
        runCatching {
            val baseDexCls = Class.forName("dalvik.system.BaseDexClassLoader")
            for (ctor in baseDexCls.declaredConstructors) {
                hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        val cl = chain.thisObject as? ClassLoader
                        val firstArg = runCatching { chain.getArg(0)?.toString() }.getOrNull().orEmpty()
                        if (cl != null && firstArg.contains("musicwidgetmix", ignoreCase = true)) {
                            val dexPath = firstArg.substringBefore(':').takeIf { it.endsWith(".apk") || it.endsWith(".jar") }
                            applyMusicWidgetPluginHooks(cl, dexPath)
                        }
                        res
                    }
            }
            log(Log.INFO, TAG, "Listening for MusicWidgetMix ClassLoader in com.vivo.sps")
        }.onFailure { err ->
            HookDiagnosticTracker.recordModuleWarning("Failed to hook BaseDexClassLoader in com.vivo.sps", err)
            log(Log.WARN, TAG, "Failed to hook BaseDexClassLoader in com.vivo.sps", err)
        }
    }

    companion object {
        private const val TAG = "OriginHooks"
        private const val DIAG_INTERNAL_FORCE_STOP = "internal_force_stop"
        private val REMOTE_PREFS_RETRY_DELAYS_MS = longArrayOf(3_000L, 10_000L, 25_000L)
    }
}
