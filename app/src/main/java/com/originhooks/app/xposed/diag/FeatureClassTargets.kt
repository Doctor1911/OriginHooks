package com.originhooks.app.xposed.diag

import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry

/**
 * Maps each OriginHooks feature to its key target framework/system classes (OriginOS 5 & 6)
 * so [HookDiagnosticTracker] can inspect live method/field signatures via Reflection
 * (with `initialize = false`) when a feature fails or is marked broken on another ROM.
 */
object FeatureClassTargets {

    fun classesFor(featureId: String): List<String> = when (featureId) {
        FeatureRegistry.FEATURE_SYSTEMUI_AI_TO_HISTORY -> listOf(
            "com.android.systemui.qs.VivoQSHeader",
            "com.vivo.systemuiplugin.qs.VivoAILauncherView",
            "com.android.systemui.qs.QuickStatusBarHeader",
        )
        FeatureRegistry.FEATURE_SYSTEMUI_WIFI_FLOW -> listOf(
            "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout",
            "com.vivo.systemui.statusbar.notification.VivoFooterView",
            "com.android.systemui.statusbar.notification.footer.ui.view.FooterView",
        )
        FeatureRegistry.FEATURE_ISLAND_ALL_APPS -> listOf(
            "com.android.systemui.statusbar.notification.collection.coordinator.MediaCoordinator",
            "com.android.systemui.Dependency",
            "com.vivo.systemui.plugin.VivoMixMusicPluginManager",
            "com.vivo.systemui.plugin.notification.VivoNotiMixMusicController",
            "com.android.systemui.statusbar.NotificationListener",
            "com.vivo.systemuiplugin.superx.statusbar.SuperXCapsuleDataController",
            "com.vivo.island.widget.IslandTextView",
            "com.vivo.island.widget.music.IslandMusicWaveView",
            "com.vivo.island.data.AtomIslandsBean",
        )
        FeatureRegistry.FEATURE_ATOM_WORKBENCH -> listOf(
            "com.vivo.multitask.VivoMultiTaskCoordinator",
            "com.android.wm.shell.vivomultitask.VivoMultiTaskPolicyManager",
            "com.android.wm.shell.vivomultitask.VivoMultiTaskState",
        )
        FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR -> listOf(
            "com.android.systemui.statusbar.phone.PhoneStatusBarView",
            "com.android.systemui.statusbar.policy.Clock",
            "com.vivo.systemui.battery.VivoBatteryMeterView",
            "com.vivo.common.utils.SoftVrrUtils",
        )
        FeatureRegistry.FEATURE_STATUS_BAR_DOUBLE_TAP -> listOf(
            "com.android.systemui.statusbar.phone.PhoneStatusBarView",
            "com.vivo.systemui.plugin.VivoStatusBarIsLandInjector",
            "com.android.systemui.plugins.ActivityStarter",
        )
        FeatureRegistry.FEATURE_RANDOM_PIN_PAD -> listOf(
            "com.android.keyguard.vivo.bouncer.VivoPinView",
            "com.android.keyguard.vivo.bouncer.VivoPinViewComplex",
            "com.android.keyguard.VivoPinView",
            "com.android.keyguard.VivoPinViewComplex",
            "com.android.keyguard.KeyguardPINView",
        )
        FeatureRegistry.FEATURE_KEEP_LOCKSCREEN_NOTIF -> listOf(
            "com.android.systemui.statusbar.notification.interruption.VivoKeyguardNotificationVisibilityProviderImpl",
            "com.android.systemui.statusbar.notification.collection.coordinator.KeyguardCoordinator",
        )
        FeatureRegistry.FEATURE_COMPACT_CALL_BANNER -> listOf(
            "com.android.systemui.statusbar.notification.interruption.VisualInterruptionDecisionProviderImpl",
            "com.android.systemui.statusbar.notification.interruption.FullScreenIntentDecisionProvider",
            "com.android.systemui.statusbar.notification.interruption.NotificationInterruptStateProviderImpl",
            "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl",
            "com.android.systemui.statusbar.notification.row.ExpandableNotificationRow",
            "com.android.systemui.statusbar.notification.row.wrapper.NotificationCallTemplateViewWrapper",
        )
        FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK -> listOf(
            "com.android.systemui.statusbar.policy.HeadsUpManager",
            "com.android.systemui.statusbar.notification.headsup.HeadsUpManagerImpl",
        )
        FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY -> listOf(
            "com.android.systemui.clipboardoverlay.ClipboardListener",
            "com.android.systemui.clipboardoverlay.ClipboardOverlayView",
            "com.android.systemui.clipboardoverlay.EditTextActivity",
        )
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF -> listOf(
            "com.android.server.notification.NotificationManagerService",
            "com.android.server.notification.PreferencesHelper",
            "com.android.server.notification.VivoPreferencesHelperImpl",
            "com.vivo.systemui.statusbar.phone.DevelopModeHoodData",
        )
        FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER -> listOf(
            "com.android.packageinstaller.InstallStart",
            "com.android.packageinstaller.InstallInstalling",
            "com.vivo.packageinstaller.InstallUtil",
            "com.google.packageinstaller.InstallStart",
        )
        FeatureRegistry.FEATURE_ROG_REALTIME_HUD -> listOf(
            "com.vivo.gamecube.assistantui.AssistantView",
            "com.vivo.gamecube.service.GameAssistantService",
        )
        FeatureRegistry.FEATURE_PERF_BENCHMARK -> listOf(
            "com.vivo.gameassistant.homegui.sideslide.panels.performance.common.panel.PerformancePanelPanelView",
        )
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK -> listOf(
            "com.vivo.gameassistant.utils.e0",
            "com.vivo.gameassistant.utils.z0",
            "com.vivo.gameassistant.utils.i0",
            "com.vivo.gameassistant.frameinterpolation.frameinterstrategy.FrameInterViewV3",
            "com.vivo.gameassistant.superresolution.SuperResolutionView",
            "com.vivo.gameassistant.controlpanel.GpuPanelView",
            "com.vivo.gameassistant.homegui.sideslide.panels.performance.modeshift.ModeShiftBar",
            "com.vivo.gameassistant.homegui.sideslide.panels.performance.samplingrate.SamplingRateView",
            "com.vivo.common.frameintersupportlist.entity.a",
        )
        FeatureRegistry.FEATURE_GAMECUBE_PANEL_TEMPS,
        FeatureRegistry.FEATURE_GAMECUBE_PERF_STATS -> listOf(
            "com.vivo.gameassistant.homegui.sideslide.panels.performance.common.panel.PerformancePanelPanelView",
        )
        FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK -> listOf(
            "com.android.camera.ui.ext.DefaultUICtlHandler",
            "com.android.camera.ui.commonui.ShutterButton",
            "com.vivo.systemui.power.PowerWarningsManager",
            "com.vivo.systemui.statusbar.island.LowPowerIsland",
            "com.android.wm.shell.vivomultitask.policy.VivoMultiTaskPolicyManager",
            "com.vivo.systemuiplugin.systemui.statusbar.policy.VivoFlashlightControllerImpl",
            "com.vivo.systemuiplugin.systemui.qs.controllers.impl.VivoLowerPowerModeControllerImpl",
            "com.vivo.daemonService.flashlight.VivoFlashlightService",
        )
        FeatureRegistry.FEATURE_CRT_SCREEN_OFF -> listOf(
            "com.android.server.display.DisplayPowerController",
            "com.android.server.display.ColorFade",
            "com.android.server.display.VivoColorFadeImpl",
            "com.android.server.display.VivoDisplayPowerControllerImpl",
        )
        FeatureRegistry.FEATURE_POWER_MENU_PLUS -> listOf(
            "com.vivo.systemuiplugin.systemui.statusbar.globalactions.VivoShutdownActionDialog",
            "com.android.systemui.globalactions.GlobalActionsComponent",
            "com.android.systemui.globalactions.GlobalActionsImpl",
            "com.android.server.am.ActivityManagerService",
            "com.android.server.policy.PhoneWindowManager",
        )
        FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF -> listOf(
            "com.android.server.notification.NotificationManagerService",
        )
        FeatureRegistry.FEATURE_NOTIF_GAP_FIX -> listOf(
            "com.vivo.systemui.statusbar.notification.stack.VivoStackScrollAlgorithm",
            "com.android.systemui.statusbar.notification.stack.StackScrollAlgorithm",
            "com.android.systemui.statusbar.notification.stack.MediaContainerView",
        )
        FeatureRegistry.FEATURE_MUSIC_COVER_FLIP -> listOf(
            "com.vivo.musicwidgetmix.view.steep.island.IslandMusicWidget",
            "com.vivo.musicwidgetmix.view.steep.MusicControlPanelView",
        )
        FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER -> listOf(
            "com.android.keyguard.vivo.bouncer.VivoNumPadKey",
            "com.android.keyguard.vivo.bouncer.VivoPinView",
            "com.android.keyguard.vivo.bouncer.VivoLockPatternView",
            "com.android.keyguard.VivoNumPadKey",
            "com.android.keyguard.VivoPinView",
            "com.android.keyguard.vivo.VivoLockPatternView",
        )
        FeatureRegistry.FEATURE_SETTINGS_HOME_ENTRY -> listOf(
            "com.vivo.settings.settingslib.drawer.Tile",
            "com.vivo.settings.dashboard.DashboardRecyclerAdapter",
            "com.vivo.settings.dashboard.DashboardAdapter",
            "com.vivo.settings.dashboard.DashboardData",
        )
        FeatureRegistry.FEATURE_DUAL_SIM_SIGNAL_STACK -> listOf(
            "com.android.systemui.statusbar.phone.StatusIconContainer",
            "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView",
            "com.vivo.systemui.statusbar.network.VivoMobileSignal",
        )
        FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF -> listOf(
            "com.android.server.display.DisplayControl",
            "android.view.SurfaceControl",
            "com.android.server.policy.PhoneWindowManager",
            "com.vivo.gameassistant.homegui.sideslide.controlcenter.switches.view.EdgeFunctionsAdapter",
        )
        FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS -> listOf(
            "com.android.systemui.statusbar.policy.FlashlightControllerImpl",
            "com.vivo.systemuiplugin.systemui.statusbar.policy.VivoFlashlightControllerImpl",
            "com.android.settingslib.bluetooth.BluetoothEventManager",
            "com.android.systemui.statusbar.policy.BluetoothControllerImpl",
        )
        FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC -> listOf(
            "com.vivo.aod.manager.AodMediaManager",
            "com.vivo.aod.widget.AodMusicView",
            "com.vivo.nightpearl.view.ScreenOffClockView",
            "com.vivo.aod_keyguard.view.AodKeyguardViewContainer",
            "com.vivo.aod_keyguard.view.GradientFrameLayout",
            "com.vivo.musicwidgetmix.service.MusicWidgetMixService",
            "com.vivo.musicwidgetmix.utils.d",
        )
        FeatureRegistry.FEATURE_CUSTOM_FINGERPRINT_ICON -> listOf(
            "com.vivo.fingerprintui.FingerprintUiService",
            "com.vivo.fingerprint.vkrenderer.VkRootView",
            "com.vivo.fingerprint.vkrenderer.VkImageView",
            "com.vivo.fingerprint.vkrenderer.Renderer",
            "com.vivo.fingerprint.fswappy.VkRootView",
            "com.vivo.fingerprint.fswappy.VkImageView",
            "com.vivo.fingerprint.fswappy.Renderer",
            "com.android.keyguard.vivo.bouncer.global.bio.widget.fp.BaseFpAnimActionView",
            "com.android.keyguard.vivo.global.bio.widget.fp.BaseFpAnimActionView",
            "com.android.systemui.biometrics.vivo.VivoGlobalAuthFpView",
        )
        FeatureRegistry.FEATURE_ISLAND_GLOW -> listOf(
            "com.vivo.island.view.DynamicCapsuleContainer",
            "com.vivo.island.data.AtomIslandsBean",
            "com.vivo.island.widget.CircleProgressBar",
            "com.vivo.island.template.AtomIslandBaseLinearLayout",
        )
        FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP -> listOf(
            "com.android.systemui.statusbar.phone.PhoneStatusBarView",
            "com.vivo.musicwidgetmix.service.MusicWidgetMixService",
            "com.vivo.musicwidgetmix.event.LrcUpdateEvent",
        )
        FeatureRegistry.FEATURE_ISLAND_LOCK -> listOf(
            "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl",
            "com.vivo.systemuiplugin.keyguard.theme.view.VivoFaceUnlockView",
        )
        FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE -> listOf(
            "com.android.server.BatteryService",
        )
        FeatureRegistry.FEATURE_SYSTEM_FONT -> listOf(
            "com.android.server.am.ActivityManagerService",
            "android.graphics.Typeface",
            "android.app.ConfigurationController",
        )
        FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY -> listOf(
            "com.android.server.accessibility.AccessibilityManagerService",
            "com.android.server.accessibility.AccessibilityServiceConnection",
        )
        FeatureRegistry.FEATURE_DISABLE_HDR_BOOST -> listOf(
            "com.android.server.display.color.AppHdrController",
            "com.android.server.display.HighBrightnessModeController",
            "android.view.SurfaceControlHdrLayerInfoListener",
        )
        FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE -> listOf(
            "com.android.server.display.color.displayenhance.Sdr2HdrSwDisplayEnhanceController",
            "com.android.server.display.color.displayenhance.DisplayEnhanceController",
            "com.android.server.display.color.displayenhance.DisplayEnhanceNovaWhiteList",
            "com.android.server.display.color.displayenhance.NovaUsecaseControllerV3",
            "com.android.server.display.color.displayenhance.NovaUsecaseControllerV2",
            "com.android.server.display.color.displayenhance.NovaUsecaseControllerV1",
        )
        FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT -> listOf(
            "com.android.server.locksettings.LockSettingsStrongAuth",
            "com.android.server.locksettings.VivoLockSettingsStrongAuthImpl",
            "com.android.server.locksettings.LockSettingsService",
        )
        FeatureRegistry.FEATURE_FCM_FIX -> listOf(
            "com.android.server.am.BroadcastController",
            "com.android.server.am.ActivityManagerService",
            "com.android.server.am.VivoBroadcastQueueModernImpl",
            "com.android.server.am.firewall.VivoBringupController",
            "com.android.server.am.FreezeStateHelperImpl",
            "com.android.server.job.VivoJobSchedulerServiceImpl",
            "com.android.server.am.VivoFcmGoldPassSupervisor",
            "com.android.server.notification.NotificationManagerService",
        )
        FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS -> listOf(
            "com.android.server.pm.VivoPmsImpl",
            "com.android.server.wm.VivoActivityStarterImpl",
            "com.android.server.pm.VivoPmsDatabaseUtils",
        )
        FeatureRegistry.FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER -> listOf(
            "com.android.server.pm.VivoPmsImpl",
            "com.android.server.pm.VivoPmsDatabaseUtils",
        )
        FeatureRegistry.FEATURE_DISABLE_BG_NET_RESTRICT -> listOf(
            "com.android.server.net.NetworkPolicyManagerService",
            "com.android.server.net.VivoNetworkPolicyManagerServiceImpl",
        )
        FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE -> listOf(
            "com.android.server.wm.WindowManagerService",
            "com.android.server.wm.WindowState",
            "android.window.ScreenCapture\$CaptureArgs",
        )
        FeatureRegistry.FEATURE_MULTI_FREEFORM -> listOf(
            "com.android.server.wm.VivoFreeformTaskBoundsHelper",
            "com.android.server.wm.VivoFreeformTaskBoundsUtils",
            "com.android.server.wm.VivoFreeformGesturesPointerEventListener",
        )
        FeatureRegistry.FEATURE_FORCE_FREEFORM_ALL -> listOf(
            "com.android.server.wm.VivoFreeformActivityManager",
            "com.android.server.wm.VivoFreeformMultiWindowConfig",
        )
        FeatureRegistry.FEATURE_RECENTS_STEALTH -> listOf(
            "com.android.server.am.ActivityManagerService",
            "com.android.server.am.VivoAmsImpl",
            "com.vivo.services.rms.RMAms",
        )
        FeatureRegistry.FEATURE_UNIVERSAL_BADGE -> listOf(
            "com.android.server.notification.NotificationManagerService",
            "com.android.server.notification.VivoNotificationManagerServiceImpl",
        )
        FeatureRegistry.FEATURE_HIDE_ROTATION_SUGGESTION -> listOf(
            "com.android.server.wm.DisplayRotation",
        )
        FeatureRegistry.FEATURE_HIDE_DEVICE_ADMINS -> listOf(
            "com.android.server.devicepolicy.DevicePolicyManagerService",
        )
        FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM -> listOf(
            "apptransition.sfanim.WindowTransition",
            "apptransition.sfanim.LauncherAppTransition",
        )
        FeatureRegistry.FEATURE_LAUNCHER_CYLINDER_FX -> listOf(
            "com.bbk.launcher2.ui.PagedView",
            "com.bbk.launcher2.ui.Workspace",
            "com.android.launcher3.PagedView",
            "com.android.launcher3.Workspace",
        )
        FeatureRegistry.FEATURE_GOOGLE_FEED -> listOf(
            "com.vivo.jovi.remoteservice.launcherclient.HiboardOverlayClient",
            "com.vivo.jovi.remoteservice.launcherclient.ILauncherOverlay",
            "com.vivo.jovi.remoteservice.launcherclient.ILauncherOverlay\$Stub",
            "com.vivo.jovi.remoteservice.launcherclient.ILauncherOverlayCallback",
        )
        FeatureRegistry.FEATURE_LOCKSCREEN_LIQUID_THEME -> listOf(
            "com.android.systemui.shade.NotificationShadeWindowView",
            "com.android.systemui.statusbar.StatusBarStateControllerImpl",
            "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl",
            "com.vivo.systemuiplugin.keyguard.wallpaper.KeyguardWallpaperContainer",
            "com.vivo.systemuiplugin.keyguard.wallpaper.template.TemplateWallpaperView",
            "com.vivo.systemuiplugin.keyguard.wallpaper.template.StaticWallpaperDOFView",
        )
        FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS -> listOf(
            "com.android.systemui.shade.NotificationShadeWindowView",
            "com.android.systemui.shade.ShadeExpansionStateManager",
            "com.vivo.systemui.statusbar.phone.VivoPanelHolderState",
            "com.android.systemui.statusbar.StatusBarStateControllerImpl",
            "com.android.systemui.statusbar.policy.KeyguardStateControllerImpl",
            "com.android.systemui.shade.NotificationShadeWindowControllerImpl",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.QSCenterWindowView",
            "com.bbk.launcher2.Launcher",
            "com.vivo.moodcube.ui.deformer.WallPaperDeformPanel",
            "com.vivo.moodcube.ui.deformer.DeformGridView",
            "com.vivo.moodcube.ui.deformer.d",
            "com.vivo.moodcube.ui.deformer.c",
            "t4.f",
            "x5.i",
            "a5.b",
            "e6.b",
        )
        FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE -> listOf(
            "com.bbk.launcher2.launcherIcon.ui.icon.ItemIcon",
            "com.bbk.launcher2.icon.ItemIcon",
            "com.bbk.launcher2.ui.icon.ItemIcon",
        )
        FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL -> listOf(
            "com.vivo.upslide.navigation.homeindicator.HomeIndicatorView",
        )
        FeatureRegistry.FEATURE_LAUNCHER_SHAKE_PHYSICS -> listOf(
            "com.bbk.launcher2.ui.Workspace",
            "com.bbk.launcher2.ui.hotseat.Hotseat",
        )
        FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME -> listOf(
            "com.bbk.launcher2.ui.Workspace",
            "com.bbk.launcher2.ui.hotseat.Hotseat",
        )
        FeatureRegistry.FEATURE_RECENTS_RAM_INFO -> listOf(
            "com.android.quickstep.recents.plugin.RecentsPluginHub",
            "com.vivo.recents.views.RecentsView",
            "com.vivo.recents.actions.RecentsBottomActionsController",
        )
        FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK -> listOf(
            "com.vivo.systemuiplugin.systemui.statusbar.header.VivoQSHeader",
            "com.vivo.systemuiplugin.android.systemui.statusbar.policy.Clock",
        )
        FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS -> listOf(
            "android.content.res.Resources",
        )
        FeatureRegistry.FEATURE_AOSP_VOLUME_BAR -> listOf(
            "com.android.systemui.volume.VolumeDialogComponent",
            "com.android.systemui.volume.VolumeDialogImpl",
        )
        FeatureRegistry.FEATURE_POP_OUT_BUTTONS -> listOf(
            "com.android.server.policy.PhoneWindowManager",
            "android.app.Application",
        )
        FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER,
        FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER -> listOf(
            "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSPanel",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSTileLayout",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSFixTileLayout",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSCustomTileLayout",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.mvvm.VivoSuperQSContainer",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.view.VivoSuperQSHeader",
            "com.vivo.systemuiplugin.systemui.vivoqscenter.view.VivoQsMixMusicContainer",
            "com.vivo.systemuiplugin.systemui.qs.utils.VivoEffectHelper",
        )
        FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL -> listOf(
            "com.vivo.systemuiplugin.systemui.vivoqscenter.media.controller.VivoMusicWidgetManager",
        )
        FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT -> listOf(
            "com.android.server.StorageManagerService",
            "com.android.externalstorage.ExternalStorageProvider",
            "com.android.documentsui.ActivityConfig",
        )
        FeatureRegistry.FEATURE_REFRESH_RATE_LOCK -> listOf(
            "com.vivo.services.rms.RMServer",
            "com.android.server.wm.ActivityTaskManagerService",
            "com.android.server.wm.DisplayContent",
        )
        FeatureRegistry.FEATURE_LOCKSCREEN_CLOCK_TEMPLATES -> listOf(
            "com.vivo.systemuiplugin.keyguard.time.style.TimeComponent",
            "com.vivo.systemuiplugin.keyguard.settings.customization.TimeConfigEditor",
            "com.vivo.systemuiplugin.keyguard.theme.ThemeEditorKeyguardPluginImpl",
            "com.vivo.systemuiplugin.keyguard.settings.preview.time.view.TimeConfigTitleView",
        )
        FeatureRegistry.FEATURE_CORE_PATCH -> listOf(
            "com.android.server.pm.InstallPackageHelper",
            "com.android.server.pm.PackageManagerServiceUtils",
            "com.android.server.pm.ReconcilePackageUtils",
            "com.android.server.pm.VerifyingSession",
            "com.android.internal.pm.pkg.parsing.ParsingPackageUtils",
            "android.util.apk.ApkSignatureVerifier",
        )
        FeatureRegistry.FEATURE_INSTALLER_LOCKER -> listOf(
            "com.android.server.wm.ActivityStarter\$Request",
            "com.android.server.pm.PackageInstallerSession",
        )
        FeatureRegistry.FEATURE_MULTI_AUDIO_FOCUS -> listOf(
            "com.android.server.audio.FocusRequester",
            "com.android.server.audio.VivoAudioFocusPolicy",
        )
        FeatureRegistry.FEATURE_FLASH_NOTIF -> listOf(
            "com.android.server.notification.NotificationAttentionHelper",
        )
        FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER -> listOf(
            "com.android.server.input.InputManagerService",
            "android.view.PointerIcon",
        )
        FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES -> listOf(
            "com.android.server.input.InputManagerService",
            "com.vivo.smartshot.ScreenRecordService",
        )
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH -> listOf(
            "com.android.server.policy.PhoneWindowManager",
            "com.android.systemui.navigationbar.views.NavigationBar",
            "com.android.systemui.navigationbar.views.buttons.KeyButtonView",
        )
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX -> listOf(
            "com.vivo.upslide.navigation.sideslide.view.SideSlideGestureBar",
            "com.vivo.upslide.navigation.sideslide.controller.BaseSideSlideGestureBarController",
            "com.android.wm.shell.back.BackAnimationController",
            "com.android.wm.shell.back.BackAnimationController\$BackAnimationImpl",
            "com.android.wm.shell.recents.RecentsTransitionHandler",
            "com.android.wm.shell.recents.RecentsTransitionHandler\$RecentsController",
            "com.android.server.policy.PhoneWindowManager",
            "com.android.server.wm.WindowManagerService",
        )
        FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT -> listOf(
            "com.android.server.power.PowerManagerService\$BinderService",
            "com.android.server.power.ShutdownThread",
        )
        FeatureRegistry.FEATURE_UNLOCK_CN_GMS -> listOf(
            "com.android.server.SystemConfig",
        )
        FeatureRegistry.FEATURE_SAFE_MEDIA_VOLUME_UNLOCK -> listOf(
            "com.android.server.audio.AudioService",
            "com.android.server.audio.VivoAudioServiceExtension",
            "com.android.server.audio.SoundDoseHelper",
        )
        FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL -> listOf(
            "com.android.server.pm.PackageManagerService",
        )
        FeatureRegistry.FEATURE_BLOCK_VIVO_OTA -> listOf(
            "android.os.SystemProperties",
        )
        HookPreferences.KEY_EXTRA_KSU_HIDE_JAILBREAK -> listOf(
            "me.weishu.kernelsu.Natives",
            "com.rifsxd.ksunext.Natives",
            "com.shirkneko.sukisu.Natives",
            "org.bakasu.bakasu.Natives",
            "org.rouyashiki.yukisu.Natives",
            "com.resukisu.resukisu.Natives",
            "com.twj.wksu.Natives",
        )
        else -> emptyList()
    }
}
