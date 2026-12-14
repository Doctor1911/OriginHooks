package com.originhooks.app.ui

import androidx.compose.runtime.staticCompositionLocalOf

interface AppStrings {
    val appName: String
    val tabHome: String
    val tabFeatures: String
    val tabSettings: String
    val refresh: String
    val back: String
    val applyNow: String
    val appliedToast: String
    val reset: String
    val cancel: String
    val done: String

    // Home
    val statusLsposedActive: String
    val statusLsposedInactive: String
    val statusLsposedActiveDesc: String
    val statusLsposedInactiveDesc: String
    val summarySection: String
    val metricHooked: String
    val metricEnabled: String
    val metricTotal: String
    val quickGuideSection: String
    val guideStep1Title: String
    val guideStep1Desc: String
    val guideStep2Title: String
    val guideStep2Desc: String
    val guideStep3Title: String
    val guideStep3Desc: String
    val guideCompatTitle: String
    val guideCompatDesc: String
    val deviceInfoSection: String
    val appVersionLabel: String
    val deviceModelLabel: String
    val androidVersionLabel: String
    val originOsVersionLabel: String
    val systemBuildLabel: String
    val xposedFrameworkLabel: String
    val packageNameLabel: String
    val homeModuleEnabledTitle: String
    val homeModuleDisabledTitle: String
    val homeFeaturesActiveFmt: String
    val homeHooksReadyFmt: String
    val homeScopesSummaryPrefix: String
    val homeScopesNoneHint: String
    val homeFrameworkDisconnected: String

    // Features
    val featuresSectionTitle: String
    val hookStatusConfirmedPrefix: String
    val hookStatusNeedLsposed: String
    val hookStatusMissingScopePrefix: String
    val featureInfoBtnDesc: String
    val futureExtensibleNote: String
    val filterAll: String
    val filterEnabled: String
    val catUiStatusBar: String
    val catSystemNetwork: String
    val catCnRestrictions: String
    val catGesturesAi: String
    val featureSearchHint: String
    val featureSearchBtnDesc: String
    val featureNoMatch: String

    // Feature #1: SmartShot Show Touches
    val featSmartShotTitle: String
    val featSmartShotDesc: String
    val featSmartShotLsposedHint: String
    val ssEditorTitle: String
    val ssBootSection: String
    val ssAutoEnableBootTitle: String
    val ssAutoEnableBootDesc: String
    val ssAutoEnableNeedSystemScope: String
    val ssStatusSection: String
    val ssCurrentShowTouchesLabel: String
    val ssStateOn: String
    val ssStateOff: String
    val ssProtectionNote: String

    // Feature #2: TouchDot
    val featTouchDotTitle: String
    val featTouchDotDesc: String
    val featTouchDotLsposedHint: String

    // Feature #3: Disable Screen-Off Background Network Restriction
    val featBgNetTitle: String
    val featBgNetDesc: String
    val featBgNetLsposedHint: String

    // Feature #4: Unlock CN GMS
    val featCnGmsTitle: String
    val featCnGmsDesc: String
    val featCnGmsLsposedHint: String
    val cnGmsEditorTitle: String
    val cnGmsStatusSection: String
    val cnGmsOverallLabel: String
    val cnGmsUnlocked: String
    val cnGmsRestricted: String
    val cnGmsFeatureHidden: String
    val cnGmsFeaturePresent: String
    val cnGmsNoteSection: String
    val cnGmsRebootNote: String

    // Feature #5: Block Vivo OTA
    val featBlockOtaTitle: String
    val featBlockOtaDesc: String
    val featBlockOtaLsposedHint: String
    val otaEditorTitle: String
    val otaVersionSection: String
    val otaRealVersionLabel: String
    val otaForgedVersionLabel: String
    val otaLegacyModuleDetectedNote: String
    val otaExtraNotifSection: String
    val otaBlockSpaceNotifTitle: String
    val otaBlockSpaceNotifDesc: String
    val otaBlockDeviceNotifTitle: String
    val otaBlockDeviceNotifDesc: String
    val otaDaemonScopeHint: String
    val otaNoteSection: String
    val otaApplyNote: String

    // Feature #3 Detail Screen & Unified Apply / Force-Stop Actions
    val bgNetEditorTitle: String
    val bgNetStatusSection: String
    val bgNetStateLabel: String
    val bgNetScopeLabel: String
    val bgNetScopeReady: String
    val bgNetScopeMissing: String
    val bgNetNoteSection: String
    val bgNetDetailNote: String
    val actionForceStopSmartShot: String
    val actionForceStopOta: String
    val actionForceStopSystemUi: String
    val actionForceStopSentPrefix: String
    val actionForceStopFallbackToast: String
    val actionLiveEffectBtn: String
    val actionLiveEffectDialogTitle: String
    val bgNetLiveEffectDialogMsg: String
    val actionNeedRebootBtn: String
    val actionSoftRebootSubLabel: String
    val actionNeedRebootDialogTitle: String
    val actionSoftRebootJokeMsg: String
    val cnGmsNeedRebootDialogMsg: String

    // Feature #6: Notification Center AI Button -> Notification History
    val featAiHistoryTitle: String
    val featAiHistoryDesc: String
    val featAiHistoryLsposedHint: String
    val aiHistoryEditorTitle: String
    val aiHistoryStateLabel: String
    val systemUiScopeLabel: String
    val systemUiScopeReady: String
    val aiHistoryDetailNote: String
    val aiBtnTargetSection: String
    val aiBtnActionTitle: String
    val aiBtnActionNotifHistory: String
    val aiBtnActionSettings: String
    val aiBtnActionWifi: String
    val aiBtnActionBluetooth: String
    val aiBtnActionApps: String
    val aiBtnActionDevOptions: String
    val aiBtnActionBattery: String
    val aiBtnActionOriginHooks: String
    val aiBtnActionCustomApp: String
    val aiBtnPickAppTitle: String
    val aiBtnPickAppUnset: String
    val appPickerTapToManage: String
    val systemUiLiveEffectDialogMsg: String

    // Feature #7: Wi-Fi & 4G Data Usage in Notification Center
    val featWifiFlowTitle: String
    val featWifiFlowDesc: String
    val featWifiFlowLsposedHint: String
    val wifiFlowEditorTitle: String
    val wifiFlowSourcesSection: String
    val wifiFlowShowWifiTitle: String
    val wifiFlowShowWifiDesc: String
    val wifiFlowShowMobileTitle: String
    val wifiFlowShowMobileDesc: String
    val wifiFlowPeriodSection: String
    val wifiFlowPeriodTitle: String
    val wifiFlowPeriodBoth: String
    val wifiFlowPeriodToday: String
    val wifiFlowPreviewSection: String
    val wifiFlowPreviewWifiToday: String
    val wifiFlowPreviewWifiBoth: String
    val wifiFlowPreviewMobile: String
    val wifiFlowPreviewHidden: String
    val wifiFlowDetailNote: String

    // Feature #8: System Notification Control & Blocker (includes Dev Options warning)
    val featDevNotifTitle: String
    val featDevNotifDesc: String
    val featDevNotifLsposedHint: String
    val devNotifEditorTitle: String
    val devNotifStateLabel: String
    val devNotifTargetLabel: String
    val devNotifDetailNote: String
    val devNotifLiveEffectDialogMsg: String
    val sysNotifUnlockSection: String
    val sysNotifUnlockTitle: String
    val sysNotifUnlockDesc: String
    val sysNotifProtectCriticalTitle: String
    val sysNotifProtectCriticalDesc: String
    val sysNotifPresetsSection: String
    val sysNotifDevModeTitle: String
    val sysNotifDevModeDesc: String
    val sysNotifUsbTitle: String
    val sysNotifUsbDesc: String
    val sysNotifBgOverlayTitle: String
    val sysNotifBgOverlayDesc: String
    val sysNotifVpnTitle: String
    val sysNotifVpnDesc: String
    val sysNotifVivoAlertsTitle: String
    val sysNotifVivoAlertsDesc: String
    val sysNotifRecentSection: String
    val sysNotifRecentRefresh: String
    val sysNotifRecentEmpty: String
    val sysNotifBadgeBlocked: String
    val sysNotifBadgeShown: String
    val sysNotifBlockChannelBtn: String
    val sysNotifUnblockChannelBtn: String
    val sysNotifBlockTitleKwBtn: String
    val sysNotifCustomRulesSection: String
    val sysNotifKeywordsTitle: String
    val sysNotifKeywordHint: String
    val sysNotifAddBtn: String
    val sysNotifChannelsTitle: String
    val sysNotifRemoveBtn: String
    val sysNotifSystemAppsSection: String
    val sysNotifSystemAppsSearchHint: String
    val sysNotifRuleCountLabel: String

    // Feature #9: Circle to Search (OriginCTS + MiCTS + Corner Swipe)
    val featCtsTitle: String
    val featCtsDesc: String
    val featCtsLsposedHint: String
    val ctsEditorTitle: String
    val ctsGestureSection: String
    val ctsGestureHoldTitle: String
    val ctsGestureHoldDesc: String
    val ctsCornerSwipeTitle: String
    val ctsCornerSwipeDesc: String
    val ctsPowerGeminiTitle: String
    val ctsPowerGeminiDesc: String
    val ctsDelayTitle: String
    val ctsDelayDesc: String
    val ctsGoogleSection: String
    val ctsLiveTranslateTitle: String
    val ctsLiveTranslateDesc: String
    val ctsDeviceSpoofTitle: String
    val ctsDeviceSpoofDesc: String
    val ctsScopeSection: String
    val ctsScopeOk: String
    val ctsTestTriggerBtn: String
    val ctsTriggeredToast: String
    val ctsTriggerFailToast: String
    val ctsDetailNote: String
    val ctsNeedRebootDialogMsg: String

    // Feature #10: FCMFix for OriginOS
    val featFcmTitle: String
    val featFcmDesc: String
    val featFcmLsposedHint: String
    val fcmEditorTitle: String
    val fcmOriginOsSection: String
    val fcmVivoBypassTitle: String
    val fcmVivoBypassDesc: String
    val fcmUnfreezeTitle: String
    val fcmUnfreezeDesc: String
    val fcmKeepNotifTitle: String
    val fcmKeepNotifDesc: String
    val fcmAllowForceStopWakeTitle: String
    val fcmAllowForceStopWakeDesc: String
    val fcmGmsSection: String
    val fcmOptionalScopeMissing: String
    val fcmGmsFixTitle: String
    val fcmGmsFixDesc: String
    val fcmHeartbeatTitle: String
    val fcmReconnectTitle: String
    val fcmIntervalDefault: String
    val fcmReconnectNowBtn: String
    val fcmReconnectSentToast: String
    val fcmReconnectFailToast: String
    val fcmAppsSection: String
    val fcmSelectedSuffix: String
    val fcmSearchHint: String
    val fcmOnlyFcmAppsTitle: String
    val fcmOnlyFcmAppsDesc: String
    val fcmLoadingApps: String
    val fcmNoAppsFound: String
    val fcmDetailNote: String
    val fcmNeedRebootDialogMsg: String

    // Feature #11: Native AOSP Clipboard Overlay
    val featClipTitle: String
    val featClipDesc: String
    val featClipLsposedHint: String
    val clipEditorTitle: String
    val clipStateLabel: String
    val clipDetailNote: String

    // Feature #12: Unlock 3rd-Party Launchers
    val featLauncherTitle: String
    val featLauncherDesc: String
    val featLauncherLsposedHint: String
    val launcherEditorTitle: String
    val launcherStateLabel: String
    val launcherDetailNote: String

    // Feature #13: Block Domestic Redirects & Prompts
    val featDomesticTitle: String
    val featDomesticDesc: String
    val featDomesticLsposedHint: String
    val domesticEditorTitle: String
    val domesticOptionsSection: String
    val domesticBlockAppStoreTitle: String
    val domesticBlockAppStoreDesc: String
    val domesticPreferPlayStoreTitle: String
    val domesticPreferPlayStoreDesc: String
    val domesticSkipAdbVerifyTitle: String
    val domesticSkipAdbVerifyDesc: String
    val domesticSkipAppListWarnTitle: String
    val domesticSkipAppListWarnDesc: String
    val domesticDetailNote: String

    // Feature #14: Compact Incoming Call Banner (Zalo / Messenger / VoIP)
    val featCallBannerTitle: String
    val featCallBannerDesc: String
    val featCallBannerLsposedHint: String
    val callBannerEditorTitle: String
    val callBannerStateLabel: String
    val callBannerOptionsSection: String
    val callBannerAllAppsTitle: String
    val callBannerAllAppsDesc: String
    val callBannerDetailNote: String

    // Feature #15: Origin Workbench (ported from FuckWB)
    val featWbTitle: String
    val featWbDesc: String
    val featWbLsposedHint: String
    val wbEditorTitle: String
    val wbOptionsSection: String
    val wbShowExitBtnTitle: String
    val wbShowExitBtnDesc: String
    val wbQuickActionsSection: String
    val wbLaunchNowBtn: String
    val wbPinShortcutBtn: String
    val wbShortcutShortLabel: String
    val wbShortcutLongLabel: String
    val wbLaunchSentToast: String
    val wbLaunchFailToast: String
    val wbPinRequestedToast: String
    val wbPinAlreadyToast: String
    val wbPinUnsupportedToast: String
    val wbDetailNote: String
    val wbNeedRebootDialogMsg: String

    // Feature #16: Disable FLAG_SECURE (Allow Screenshots & Screen Recording)
    val featFlagSecureTitle: String
    val featFlagSecureDesc: String
    val featFlagSecureLsposedHint: String
    val flagSecureEditorTitle: String
    val flagSecureStateLabel: String
    val flagSecureOptionsSection: String
    val flagSecureBlockDetectTitle: String
    val flagSecureBlockDetectDesc: String
    val flagSecureDetailNote: String
    val flagSecureLiveEffectDialogMsg: String

    // Feature #17: Block Silent Reboot (Temp-Root Friendly)
    val featSilentRebootTitle: String
    val featSilentRebootDesc: String
    val featSilentRebootLsposedHint: String
    val silentRebootEditorTitle: String
    val silentRebootStateLabel: String
    val silentRebootOptionsSection: String
    val silentRebootBlockInactivityTitle: String
    val silentRebootBlockInactivityDesc: String
    val silentRebootDetailNote: String
    val silentRebootLiveEffectDialogMsg: String

    // Feature #18: Multiple Floating Windows + Pad Bounds
    val featMultiFfTitle: String
    val featMultiFfDesc: String
    val featMultiFfLsposedHint: String
    val multiFfEditorTitle: String
    val multiFfStateLabel: String
    val multiFfOptionsSection: String
    val multiFfLimitTitle: String
    val multiFfLimitDesc: String
    val multiFfPadBoundsTitle: String
    val multiFfPadBoundsDesc: String
    val multiFfDetailNote: String

    // Feature #20: Vivo Privacy & Telemetry Control
    val featPrivacyTitle: String
    val featPrivacyDesc: String
    val featPrivacyLsposedHint: String
    val privacyEditorTitle: String
    val privacyStateLabel: String
    val privacyAntiFraudSection: String
    val privacyAntiFraudTitle: String
    val privacyAntiFraudDesc: String
    val privacyTelemetrySection: String
    val privacyLogSystemTitle: String
    val privacyLogSystemDesc: String
    val privacyFeedbackTitle: String
    val privacyFeedbackDesc: String
    val privacyEpmTitle: String
    val privacyEpmDesc: String
    val privacyAbeTitle: String
    val privacyAbeDesc: String
    val privacyDeviceRegTitle: String
    val privacyDeviceRegDesc: String
    val privacyStateDisabled: String
    val privacyStateEnabled: String
    val privacyStateMissing: String
    val privacyRestoreAllBtn: String
    val privacyNeedEnableToast: String
    val privacyDisabledToast: String
    val privacyRestoredToast: String
    val privacyRestoredAllToast: String
    val privacyDetailNote: String
    val privacyLiveEffectDialogMsg: String

    // Feature #21: Per-App Heads-Up Banner Blocker
    val featHeadsUpTitle: String
    val featHeadsUpDesc: String
    val featHeadsUpLsposedHint: String
    val headsUpEditorTitle: String
    val headsUpStateLabel: String
    val headsUpOptionsSection: String
    val headsUpAllowCallsTitle: String
    val headsUpAllowCallsDesc: String
    val headsUpShowSystemTitle: String
    val headsUpShowSystemDesc: String
    val headsUpAppsSection: String
    val headsUpLoadingApps: String
    val headsUpDetailNote: String

    // TouchDot Editor
    val tdEditorTitle: String
    val tdPreviewSection: String
    val tdPreviewHintStatic: String
    val tdPreviewHintGif: String
    val tdSourceSection: String
    val tdPickMediaBtn: String
    val tdPresetNeon: String
    val tdPresetOrb: String
    val tdPresetStar: String
    val tdPresetHeart: String
    val tdPresetCrosshair: String
    val tdColorLabel: String
    val tdTintTitle: String
    val tdTintDesc: String
    val tdDisplaySection: String
    val tdSizeLabel: String
    val tdAlphaLabel: String
    val tdGifSpeedLabel: String
    val tdReplaceAllTitle: String
    val tdReplaceAllDesc: String
    val tdImageEditSection: String
    val tdCircleCropTitle: String
    val tdCircleCropDesc: String
    val tdZoomLabel: String
    val tdOffsetXLabel: String
    val tdOffsetYLabel: String
    val tdResetCropBtn: String
    val tdRemoveBgTitle: String
    val tdRemoveBgDesc: String
    val tdBgToleranceLabel: String
    val tdBgSeedsBtn: String
    val tdBgSeedsDialogTitle: String
    val tdBgSeedsDialogHint: String
    val tdBgClearSeeds: String
    val tdBgUndoSeed: String
    val tdPickFailedToast: String

    // Settings
    val appearanceSection: String
    val themeModeTitle: String
    val themeSystem: String
    val themeLight: String
    val themeDark: String
    val monetTitle: String
    val monetDesc: String
    val languageSection: String
    val languageTitle: String
    val languageSystem: String
    val languageVi: String
    val languageEn: String
    val languageRu: String
    val languageZh: String
    val aboutSection: String
    val authorSection: String
    val authorLabel: String
    val telegramLabel: String
    val versionTitle: String
    val modularTitle: String
    val modularDesc: String

    // Badges, In-App DPI, GitHub, Update Checker, Credits, TempRoot
    val badgeNew: String
    val badgeFix: String
    val fcmLowBatteryStandbyTitle: String
    val fcmLowBatteryStandbyDesc: String
    val fcmPlayIntegrityWarning: String
    val ctsOverlayOpacityTitle: String
    val ctsOverlayOpacityDesc: String
    val ctsAssistantRecoveryTitle: String
    val ctsAssistantRecoveryDesc: String
    val uiScaleTitle: String
    val uiScaleDesc: String
    val uiScaleReset: String
    val githubRepoLabel: String
    val autoUpdateCheckTitle: String
    val autoUpdateCheckDesc: String
    val updateCheckTitle: String
    val updateCheckDesc: String
    val updateChecking: String
    val updateCheckingShort: String
    val updateAvailablePrefix: String
    val updateBannerTapHint: String
    val updateUpToDate: String
    val updateCheckFailed: String
    val updateDownloadBtn: String
    val creditsSection: String
    val creditsIntro: String
    val creditsList: String
    val tempRootSection: String
    val tempRootEntryTitle: String
    val tempRootEntryDesc: String
    val tempRootScreenTitle: String
    val tempRootTargetSection: String
    val tempRootTargetDirLabel: String
    val tempRootSuStatusLabel: String
    val tempRootSuGranted: String
    val tempRootSuDenied: String
    val tempRootSuUnchecked: String
    val tempRootCheckingBtn: String
    val tempRootRequestSuBtn: String
    val tempRootListSection: String
    val tempRootPlaceholderTitle: String
    val tempRootPlaceholderDesc: String

    // Feature #21 StrongAuth Timeout
    val featStrongAuthTitle: String
    val featStrongAuthDesc: String
    val featStrongAuthLsposedHint: String
    val strongAuthEditorTitle: String
    val strongAuthConfigSection: String
    val strongAuthDisableTitle: String
    val strongAuthDisableDesc: String
    val strongAuthDaysTitle: String
    val strongAuthDaysDesc: String
    val strongAuthDaysUnit: String
    val strongAuthBioIdleTitle: String
    val strongAuthBioIdleDesc: String
    val strongAuthDetailNote: String
    val strongAuthWarnTitle: String
    val strongAuthWarnBody: String
    val strongAuthWarnCheckbox: String
    val strongAuthWarnOk: String

    // Feature #22 Force Freeform All Apps
    val featForceFreeformTitle: String
    val featForceFreeformDesc: String
    val featForceFreeformLsposedHint: String
    val forceFreeformEditorTitle: String
    val forceFreeformModeSection: String
    val forceFreeformAllTitle: String
    val forceFreeformAllDesc: String
    val forceFreeformAppsTitle: String
    val forceFreeformDetailNote: String

    // Feature #23 Recents Stealth & Kill-All Protect
    val featRecentsStealthTitle: String
    val featRecentsStealthDesc: String
    val featRecentsStealthLsposedHint: String
    val recentsStealthEditorTitle: String
    val recentsStealthConfigSection: String
    val recentsStealthAppsTitle: String
    val recentsStealthProtectTitle: String
    val recentsStealthProtectDesc: String
    val recentsStealthDetailNote: String

    // Feature #24 Atomic Island All Apps
    val featIslandAllAppsTitle: String
    val featIslandAllAppsDesc: String
    val featIslandAllAppsLsposedHint: String
    val islandEditorTitle: String
    val islandConfigSection: String
    val islandAllModeTitle: String
    val islandAllModeDesc: String
    val islandAppsTitle: String
    val islandMusicTitle: String
    val islandMusicDesc: String
    val islandLiveEventsTitle: String
    val islandLiveEventsDesc: String
    val islandOtpTitle: String
    val islandOtpDesc: String
    val islandSpringSection: String
    val islandOs7SpringTitle: String
    val islandOs7SpringDesc: String
    val islandSpringPresetOs7: String
    val islandSpringPresetSnappy: String
    val islandSpringPresetElastic: String
    val islandDurationTitle: String
    val islandDetailNote: String

    // Feature #25 Universal App Icon Badges
    val featUniversalBadgeTitle: String
    val featUniversalBadgeDesc: String
    val featUniversalBadgeLsposedHint: String
    val badgeEditorTitle: String
    val badgeConfigSection: String
    val badgeAllAppsTitle: String
    val badgeAllAppsDesc: String
    val badgeAppsTitle: String
    val badgeDetailNote: String

    // Feature #26 Chat Bubbles Control
    val featChatBubblesTitle: String
    val featChatBubblesDesc: String
    val featChatBubblesLsposedHint: String
    val bubbleEditorTitle: String
    val bubbleModeSection: String
    val bubbleModeOffTitle: String
    val bubbleModeOffDesc: String
    val bubbleModeOnTitle: String
    val bubbleModeOnDesc: String
    val bubbleModePerAppTitle: String
    val bubbleModePerAppDesc: String
    val bubbleAppsTitle: String
    val bubbleFixSection: String
    val bubbleNoAutoPopupTitle: String
    val bubbleNoAutoPopupDesc: String
    val bubbleKeepHunIconTitle: String
    val bubbleKeepHunIconDesc: String
    val bubbleDetailNote: String

    // Settings: Backup & Restore
    val backupRestoreSection: String
    val backupExportTitle: String
    val backupExportDesc: String
    val backupExportBtn: String
    val backupImportTitle: String
    val backupImportDesc: String
    val backupImportBtn: String
    val backupExportSuccessPrefix: String
    val backupExportFailPrefix: String
    val backupInvalidFileToast: String
    val backupConfirmTitle: String
    val backupConfirmBodyPrefix: String
    val backupConfirmBtn: String
    val backupRestoreSuccessPrefix: String
    val backupRestoreLocalOnlyNote: String
    val backupRestoreFailPrefix: String
}

object VietnameseStrings : AppStrings {
    override val appName = "OriginHooks"
    override val tabHome = "Trang chủ"
    override val tabFeatures = "Tính năng"
    override val tabSettings = "Cài đặt"
    override val refresh = "Làm mới"
    override val back = "Quay lại"
    override val applyNow = "Áp dụng ngay (không cần buộc dừng)"
    override val appliedToast = "Đã lưu & áp dụng trực tiếp — không cần buộc dừng hay khởi động lại"
    override val reset = "Đặt lại"
    override val cancel = "Hủy"
    override val done = "Xong"

    override val statusLsposedActive = "LSPosed đã kết nối"
    override val statusLsposedInactive = "LSPosed chưa kích hoạt"
    override val statusLsposedActiveDesc = "Module đã kết nối qua libxposed API 102 (tương thích ngược API 101, hỗ trợ Hot Reload). Tự động kiểm tra phạm vi ngay lập tức."
    override val statusLsposedInactiveDesc = "Vào LSPosed Manager → Mô-đun → bật OriginHooks rồi mở lại ứng dụng này."
    override val summarySection = "Tổng quan"
    override val metricHooked = "Đã hook"
    override val metricEnabled = "Đang bật"
    override val metricTotal = "Tổng tính năng"
    override val quickGuideSection = "Hướng dẫn kích hoạt"
    override val guideStep1Title = "Kích hoạt trong LSPosed"
    override val guideStep1Desc = "Mở LSPosed Manager → Mô-đun → bật OriginHooks. Ứng dụng sẽ tự kết nối trực tiếp qua XposedService."
    override val guideStep2Title = "Chọn phạm vi ứng dụng"
    override val guideStep2Desc = "Tích chọn các phạm vi cần dùng trong LSPosed Manager (riêng Khung hệ thống và Giao diện hệ thống cần khởi động lại máy 1 lần sau khi cấp lần đầu)."
    override val guideStep3Title = "Bật & tùy chỉnh tính năng"
    override val guideStep3Desc = "Sang tab Tính năng để gạt bật. Bấm vào từng dòng để mở tùy chỉnh riêng, hoặc bấm biểu tượng (i) để xem mô tả và phạm vi."
    override val guideCompatTitle = "Lưu ý tương thích OriginOS 5 & 6"
    override val guideCompatDesc = "• OriginOS 6 (Android 16): Hỗ trợ đầy đủ 21/21 tính năng.\n• OriginOS 5 (Android 15): Hỗ trợ 20/21 tính năng. Riêng \"Bàn làm việc Origin\" không hoạt động trên các bản ROM OS 5 màn phẳng không có sẵn nhân đa nhiệm vivomultitask (tự bỏ qua an toàn). \"Tắt chặn mạng nền\" dùng nhánh AOSP nền trên OS 5; các bản vá nhỏ khác giữa OS 5/6 có thể phụ thuộc phiên bản ROM từng máy."
    override val deviceInfoSection = "Thông tin thiết bị"
    override val appVersionLabel = "Phiên bản ứng dụng"
    override val deviceModelLabel = "Thiết bị"
    override val androidVersionLabel = "Phiên bản Android"
    override val originOsVersionLabel = "Phiên bản OriginOS"
    override val systemBuildLabel = "Phiên bản hệ thống"
    override val xposedFrameworkLabel = "Khung Xposed"
    override val packageNameLabel = "Gói module"
    override val homeModuleEnabledTitle = "Mô-đun đã bật"
    override val homeModuleDisabledTitle = "Mô-đun chưa bật"
    override val homeFeaturesActiveFmt = "%d/%d tính năng đang bật"
    override val homeHooksReadyFmt = "Đã sẵn sàng %d/%d tính năng • %s"
    override val homeScopesSummaryPrefix = "Phạm vi đã cấp"
    override val homeScopesNoneHint = "Chưa có phạm vi nào được cấp. Vào LSPosed Manager → OriginHooks để tích chọn ứng dụng đích."
    override val homeFrameworkDisconnected = "Chưa kết nối"

    override val featuresSectionTitle = "Danh sách tính năng hook"
    override val hookStatusConfirmedPrefix = "Đã hook sẵn sàng"
    override val hookStatusNeedLsposed = "Cần kích hoạt OriginHooks trong LSPosed trước khi bật."
    override val hookStatusMissingScopePrefix = "Chưa bật phạm vi trong LSPosed:"
    override val featureInfoBtnDesc = "Thông tin tính năng"
    override val futureExtensibleNote = "Bấm vào từng dòng để tùy chỉnh riêng."
    override val filterAll = "Tất cả"
    override val filterEnabled = "Đang bật"
    override val catUiStatusBar = "Giao diện & Thanh trạng thái"
    override val catSystemNetwork = "Hệ thống & Mạng"
    override val catCnRestrictions = "Gỡ giới hạn ROM CN"
    override val catGesturesAi = "Cử chỉ & AI"
    override val featureSearchHint = "Tìm tính năng hoặc gói đích..."
    override val featureSearchBtnDesc = "Tìm kiếm tính năng"
    override val featureNoMatch = "Không có tính năng nào phù hợp."

    override val featSmartShotTitle = "Giữ hiển thị thao tác chạm"
    override val featSmartShotDesc = "Chặn S-capture (com.vivo.smartshot) tự động tắt chấm chạm (show_touches = 0) mỗi khi tiến trình khởi chạy lại hoặc sau khi quay màn hình."
    override val featSmartShotLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.smartshot"
    override val ssEditorTitle = "Giữ hiển thị thao tác chạm"
    override val ssBootSection = "Khởi động lại máy"
    override val ssAutoEnableBootTitle = "Tự động bật khi khởi động lại"
    override val ssAutoEnableBootDesc = "Hook vào Khung hệ thống (system) để tự động bật lại \"Hiển thị thao tác chạm\" (show_touches = 1) sau mỗi lần khởi động lại máy."
    override val ssAutoEnableNeedSystemScope = "Tùy chọn này cần cấp thêm phạm vi Khung hệ thống (system) trong LSPosed."
    override val ssStatusSection = "Trạng thái hiện tại"
    override val ssCurrentShowTouchesLabel = "Hiển thị thao tác chạm"
    override val ssStateOn = "Đang bật"
    override val ssStateOff = "Đang tắt"
    override val ssProtectionNote = "Khi tính năng #1 được bật, OriginHooks sẽ chặn lỗi reset show_touches = 0 trong SmartShotApp.onCreate() và FullScreenRecorderService.onDestroy()."

    override val featTouchDotTitle = "Tùy biến điểm chạm (TouchDot)"
    override val featTouchDotDesc = "Thay chấm trắng mặc định bằng ảnh tĩnh (PNG/JPG/WebP), GIF động hoặc mẫu vector, hỗ trợ tách nền, cắt căn chỉnh và áp dụng ngay."
    override val featTouchDotLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"

    override val featBgNetTitle = "Tắt chặn mạng nền khi tắt màn hình"
    override val featBgNetDesc = "Chặn PowerEffectManager / NetworkPolicyManagerService giới hạn mạng nền của ứng dụng khi tắt màn hình (OriginOS), bật/tắt tức thì không cần cài module ZIP hay overlayfs."
    override val featBgNetLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"

    override val featCnGmsTitle = "Mở khóa CN GMS"
    override val featCnGmsDesc = "Chặn hệ thống nạp 2 feature giới hạn GMS nội địa (cn.google.services & services_updater) ngay trong SystemConfig lúc boot, thay thế hoàn toàn module ZIP bind-mount."
    override val featCnGmsLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) • Cần khởi động lại sau khi đổi"
    override val cnGmsEditorTitle = "Mở khóa CN GMS"
    override val cnGmsStatusSection = "Kiểm tra trực tiếp hệ thống"
    override val cnGmsOverallLabel = "Trạng thái CN GMS"
    override val cnGmsUnlocked = "Đã mở khóa"
    override val cnGmsRestricted = "Đang bị giới hạn"
    override val cnGmsFeatureHidden = "Đã ẩn (không còn khai báo trong PackageManager)"
    override val cnGmsFeaturePresent = "Vẫn đang tồn tại (cần bật công tắc và khởi động lại máy)"
    override val cnGmsNoteSection = "Lưu ý"
    override val cnGmsRebootNote = "PackageManagerService chỉ đọc danh sách feature 1 lần lúc khởi động máy. Sau khi bật hoặc tắt công tắc Mở khóa CN GMS, hãy khởi động lại máy 1 lần để có hiệu lực. Khi đã thấy trạng thái \"Đã mở khóa\", bạn có thể gỡ bỏ module ZIP cn-gms-unlock-v2 trong KernelSU."

    override val featBlockOtaTitle = "Chặn cập nhật Vivo OTA"
    override val featBlockOtaDesc = "Giả lập chuỗi phiên bản tăng dần (.999) riêng trong ứng dụng Cập nhật hệ thống (com.bbk.updater) để chặn kiểm tra và thông báo OTA mà không làm sai lệch phiên bản toàn máy, thay thế module block_vivo_ota."
    override val featBlockOtaLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.bbk.updater (tùy chọn thêm com.vivo.daemonService)"
    override val otaEditorTitle = "Chặn cập nhật Vivo OTA"
    override val otaVersionSection = "Xem trước phiên bản OTA"
    override val otaRealVersionLabel = "Phiên bản hệ thống hiện tại"
    override val otaForgedVersionLabel = "Phiên bản báo cho Cập nhật"
    override val otaLegacyModuleDetectedNote = "Phát hiện thuộc tính hệ thống đang kết thúc bằng .999 (do module KernelSU block_vivo_ota cũ). Sau khi bật tính năng này và cấp phạm vi com.bbk.updater, bạn có thể gỡ bỏ block_vivo_ota trong KernelSU rồi khởi động lại để khôi phục phiên bản thật toàn máy."
    override val otaExtraNotifSection = "Chặn thông báo hệ thống phụ"
    override val otaBlockSpaceNotifTitle = "Ẩn thông báo dung lượng dữ liệu"
    override val otaBlockSpaceNotifDesc = "Giả lập ro.vendor.seed.notification.isEnable_2 = 0 để ẩn cảnh báo dung lượng dữ liệu bất thường."
    override val otaBlockDeviceNotifTitle = "Ẩn thông báo lỗi thiết bị"
    override val otaBlockDeviceNotifDesc = "Giả lập ro.vendor.seed.notification.isEnable_1 & isEnable_3 = 0 để ẩn cảnh báo bất thường thiết bị."
    override val otaDaemonScopeHint = "Để 2 tùy chọn ẩn thông báo phụ hoạt động đầy đủ, nên cấp thêm phạm vi com.vivo.daemonService trong LSPosed."
    override val otaNoteSection = "Lưu ý"
    override val otaApplyNote = "Khác với module system.prop cũ, tính năng này chỉ hook riêng trong com.bbk.updater nên không làm giả phiên bản trong Giới thiệu điện thoại hay các ứng dụng khác. Sau khi bật hoặc tắt, chỉ cần nhấn nút Buộc dừng bên dưới để áp dụng ngay (không cần khởi động lại máy)."

    override val bgNetEditorTitle = "Tắt chặn mạng nền"
    override val bgNetStatusSection = "Trạng thái hiện tại"
    override val bgNetStateLabel = "Tắt chặn mạng nền"
    override val bgNetScopeLabel = "Phạm vi Khung hệ thống"
    override val bgNetScopeReady = "Đã cấp (system)"
    override val bgNetScopeMissing = "Chưa cấp"
    override val bgNetNoteSection = "Cơ chế hoạt động"
    override val bgNetDetailNote = "Hook trực tiếp NetworkPolicyManagerService và VivoNetworkPolicyManagerServiceImpl trong system_server để chặn hệ thống ngắt mạng nền khi tắt màn hình. Khi bật hoặc tắt công tắc ngoài danh sách, hook sẽ nhận cấu hình mới tức thì và tự gỡ trạng thái chặn đang hoạt động."
    override val actionForceStopSmartShot = "Buộc dừng S-capture (com.vivo.smartshot)"
    override val actionForceStopOta = "Buộc dừng Cập nhật hệ thống"
    override val actionForceStopSystemUi = "Buộc dừng Giao diện hệ thống (SystemUI)"
    override val actionForceStopSentPrefix = "Đã buộc dừng:"
    override val actionForceStopFallbackToast = "Chưa cấp phạm vi system — đã mở Thông tin ứng dụng để bạn bấm Buộc dừng."
    override val actionLiveEffectBtn = "Áp dụng tức thì (không cần buộc dừng)"
    override val actionLiveEffectDialogTitle = "Không cần buộc dừng hay khởi động lại"
    override val bgNetLiveEffectDialogMsg = "Tính năng này can thiệp trực tiếp trong bộ nhớ system_server và có hiệu lực ngay lập tức khi bạn gạt bật/tắt công tắc. Bạn không cần buộc dừng ứng dụng nào và cũng không cần khởi động lại máy."
    override val actionNeedRebootBtn = "Cần khởi động lại máy để áp dụng"
    override val actionSoftRebootSubLabel = "Bấm vào đây để khởi động lại mềm"
    override val actionNeedRebootDialogTitle = "Khởi động lại mềm"
    override val actionSoftRebootJokeMsg = "Vào quản lý root - góc bên phải trên cùng - chọn khởi động lại mềm. Chứ nút này bấm cho vui :))"
    override val cnGmsNeedRebootDialogMsg = "Tính năng này không cần buộc dừng ứng dụng.\n\nPackageManagerService chỉ đọc danh sách feature của SystemConfig đúng 1 lần lúc khởi động. Sau khi bật hoặc tắt công tắc Mở khóa CN GMS, hãy khởi động lại máy 1 lần để có hiệu lực."

    override val featAiHistoryTitle = "Tùy chỉnh nút AI (Trung tâm thông báo)"
    override val featAiHistoryDesc = "Đổi nút góc trên bên phải Trung tâm thông báo từ Trình gợi nhắc AI sang mở Lịch sử thông báo, phím tắt Cài đặt hoặc bất kỳ ứng dụng nào bạn chọn (OS 5 & 6)."
    override val featAiHistoryLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val aiHistoryEditorTitle = "Tùy chỉnh nút AI"
    override val aiHistoryStateLabel = "Tùy chỉnh nút AI góc phải"
    override val systemUiScopeLabel = "Phạm vi Giao diện hệ thống"
    override val systemUiScopeReady = "Đã cấp (com.android.systemui)"
    override val aiHistoryDetailNote = "Hook trực tiếp nút AI trên Trung tâm thông báo (OS 6: VivoQSHeader.handleAiLauncherClick, OS 5: VivoAILauncherView.startAI trong SystemUIPlugin) để mở Lịch sử thông báo, các mục Cài đặt nhanh hoặc bất kỳ ứng dụng nào bạn chọn — có hiệu lực tức thì."
    override val aiBtnTargetSection = "Tác vụ khi nhấn nút AI"
    override val aiBtnActionTitle = "Hành động khi nhấn"
    override val aiBtnActionNotifHistory = "Lịch sử thông báo"
    override val aiBtnActionSettings = "Cài đặt hệ thống"
    override val aiBtnActionWifi = "Cài đặt Wi-Fi"
    override val aiBtnActionBluetooth = "Cài đặt Bluetooth"
    override val aiBtnActionApps = "Quản lý ứng dụng"
    override val aiBtnActionDevOptions = "Tùy chọn nhà phát triển"
    override val aiBtnActionBattery = "Pin & Mức dùng pin"
    override val aiBtnActionOriginHooks = "Mở OriginHooks"
    override val aiBtnActionCustomApp = "Mở ứng dụng khác..."
    override val aiBtnPickAppTitle = "Ứng dụng sẽ mở"
    override val aiBtnPickAppUnset = "Chưa chọn ứng dụng — nhấn để chọn"
    override val appPickerTapToManage = "Nhấn để chọn hoặc chỉnh danh sách"
    override val systemUiLiveEffectDialogMsg = "Sau khi đã cấp phạm vi Giao diện hệ thống (com.android.systemui) trong LSPosed và khởi động lại máy lần đầu, mọi thay đổi bật/tắt hoặc tùy chọn bên trong sẽ có hiệu lực ngay lập tức mà không cần buộc dừng hay khởi động lại nữa."

    override val featWifiFlowTitle = "Dung lượng Wi-Fi ở Trung tâm thông báo"
    override val featWifiFlowDesc = "Hiển thị dung lượng Wi-Fi (Hôm nay hoặc cả Hôm nay & Tháng này) ở khu vực dưới cùng Trung tâm thông báo; tự hiện Wi-Fi, 4G/5G hoặc cả 2 tùy mạng đang bật."
    override val featWifiFlowLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val wifiFlowEditorTitle = "Dung lượng Wi-Fi & 4G"
    override val wifiFlowSourcesSection = "Nguồn mạng hiển thị"
    override val wifiFlowShowWifiTitle = "Hiện dung lượng Wi-Fi"
    override val wifiFlowShowWifiDesc = "Tự hiển thị dòng Wi-Fi khi máy đang kết nối Wi-Fi."
    override val wifiFlowShowMobileTitle = "Hiện dữ liệu di động (4G/5G)"
    override val wifiFlowShowMobileDesc = "Hiển thị dòng SIM khi dữ liệu di động đang bật (khi bật cùng Wi-Fi sẽ hiện cả 2 dòng)."
    override val wifiFlowPeriodSection = "Định dạng Wi-Fi"
    override val wifiFlowPeriodTitle = "Thông tin hiển thị Wi-Fi"
    override val wifiFlowPeriodBoth = "Hôm nay & Tháng này"
    override val wifiFlowPeriodToday = "Chỉ hiện Hôm nay"
    override val wifiFlowPreviewSection = "Xem trước định dạng"
    override val wifiFlowPreviewWifiToday = "Wi-Fi  Đã dùng hôm nay: 1,2 GB"
    override val wifiFlowPreviewWifiBoth = "Wi-Fi  Đã dùng hôm nay: 1,2 GB  Đã dùng tháng này: 45,6 GB"
    override val wifiFlowPreviewMobile = "SIM 1  Đã dùng hôm nay: 320 MB  Đã dùng tháng này: 8,4 GB"
    override val wifiFlowPreviewHidden = "Đang tắt cả 2 nguồn — khu vực dung lượng sẽ ẩn."
    override val wifiFlowDetailNote = "Tự động theo trạng thái mạng: chỉ bật Wi-Fi sẽ hiện Wi-Fi, chỉ bật 4G/5G sẽ hiện 4G/5G, bật cả 2 cùng lúc sẽ hiện cả 2 dòng. Bạn cũng có thể tắt riêng 1 trong 2 nguồn ở phía trên."

    override val featDevNotifTitle = "Kiểm soát & Chặn thông báo hệ thống"
    override val featDevNotifDesc = "Mở khóa tắt mọi kênh thông báo hệ thống trong Cài đặt gốc, chặn nhanh cảnh báo Nhà phát triển / USB / chạy nền / VPN / Vivo và lọc nâng cao theo ứng dụng, kênh hoặc từ khóa (OS 5 & 6)."
    override val featDevNotifLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val devNotifEditorTitle = "Thông báo hệ thống"
    override val devNotifStateLabel = "Kiểm soát thông báo hệ thống"
    override val devNotifTargetLabel = "Quy tắc đang bật"
    override val devNotifDetailNote = "Hỗ trợ cả OriginOS 5 và OriginOS 6. Hook trực tiếp NotificationManagerService & PreferencesHelper trong system_server để mở khóa công tắc tắt thông báo cho mọi app hệ thống trong Cài đặt gốc, chặn theo nhóm/từ khóa/kênh/gói và ghi nhận 30 thông báo hệ thống gần nhất để bạn chặn 1 chạm (không cần quyền root). Nếu cấp thêm com.android.systemui, cũng ẩn luôn dải báo DevelopModeHood trên thanh trạng thái."
    override val devNotifLiveEffectDialogMsg = "Bộ lọc chặn & mở khóa kênh chạy trực tiếp trong system_server và áp dụng tức thì khi bật/tắt quy tắc. Nếu đây là lần đầu cập nhật lên bản có mở khóa Cài đặt & nhật ký thông báo gần đây, hãy khởi động lại mềm 1 lần để system_server nạp hook PreferencesHelper mới."
    override val sysNotifUnlockSection = "Mở khóa trong Cài đặt & An toàn"
    override val sysNotifUnlockTitle = "Mở khóa gạt tắt thông báo trong Cài đặt gốc"
    override val sysNotifUnlockDesc = "Gỡ khóa xám (isBlockable / isImportanceLocked) để bạn tự tắt thông báo hoặc từng kênh của mọi app hệ thống như Hệ thống Android, SystemUI, iQOO Secure, GMS..."
    override val sysNotifProtectCriticalTitle = "Bảo vệ cuộc gọi & báo thức"
    override val sysNotifProtectCriticalDesc = "Không bao giờ để bộ lọc nhóm hay từ khóa chặn nhầm cuộc gọi đến hoặc báo thức."
    override val sysNotifPresetsSection = "Chặn nhanh thông báo phiền"
    override val sysNotifDevModeTitle = "Cảnh báo Tùy chọn nhà phát triển"
    override val sysNotifDevModeDesc = "Chặn thông báo \"Tùy chọn nhà phát triển đã được bật\" (#10100) của com.vivo.daemonService và dải báo thanh trạng thái."
    override val sysNotifUsbTitle = "Gỡ lỗi USB & Kết nối USB"
    override val sysNotifUsbDesc = "Ẩn thông báo Gỡ lỗi USB, Gỡ lỗi không dây, Đang sạc qua USB và Truyền tệp qua USB."
    override val sysNotifBgOverlayTitle = "Chạy nền & Hiển thị trên app khác"
    override val sysNotifBgOverlayDesc = "Ẩn thông báo hệ thống \"Đang hiển thị trên ứng dụng khác\" và \"Đang chạy trong nền\"."
    override val sysNotifVpnTitle = "VPN & Cảnh báo mạng / Chứng chỉ CA"
    override val sysNotifVpnDesc = "Ẩn thông báo VPN đang kết nối và cảnh báo \"Mạng có thể bị giám sát\" khi cài chứng chỉ CA."
    override val sysNotifVivoAlertsTitle = "Cảnh báo hệ thống Vivo / iQOO"
    override val sysNotifVivoAlertsDesc = "Chặn thông báo làm phiền từ Bảo mật iQOO / SafeCenter / quản lý pin / cảnh báo âm lượng cao."
    override val sysNotifRecentSection = "Thông báo hệ thống gần đây (Chặn 1 chạm)"
    override val sysNotifRecentRefresh = "Làm mới"
    override val sysNotifRecentEmpty = "Chưa ghi nhận thông báo hệ thống nào gần đây. Nếu vừa cập nhật app, hãy khởi động lại mềm 1 lần rồi bấm Làm mới."
    override val sysNotifBadgeBlocked = "Đã chặn"
    override val sysNotifBadgeShown = "Đang hiện"
    override val sysNotifBlockChannelBtn = "Chặn kênh"
    override val sysNotifUnblockChannelBtn = "Bỏ chặn kênh"
    override val sysNotifBlockTitleKwBtn = "Chặn tiêu đề"
    override val sysNotifCustomRulesSection = "Bộ lọc tùy chỉnh"
    override val sysNotifKeywordsTitle = "Từ khóa tiêu đề / nội dung"
    override val sysNotifKeywordHint = "Nhập từ khóa muốn chặn (không phân biệt hoa/thường)..."
    override val sysNotifAddBtn = "Thêm"
    override val sysNotifChannelsTitle = "Kênh thông báo đã chặn"
    override val sysNotifRemoveBtn = "Xóa"
    override val sysNotifSystemAppsSection = "Chặn cả ứng dụng hệ thống"
    override val sysNotifSystemAppsSearchHint = "Tìm ứng dụng hoặc tên gói hệ thống..."
    override val sysNotifRuleCountLabel = "quy tắc"

    override val featCtsTitle = "Circle to Search (OriginCTS)"
    override val featCtsDesc = "Gộp trọn bộ OriginCTS + MiCTS: bật Circle to Search gốc trên OriginOS, giữ thanh cử chỉ đáy, vuốt chéo góc trái bên dưới (như máy quốc tế), giữ nút nguồn gọi Gemini, mở khóa Live Translate và ô Cài đặt nhanh."
    override val featCtsLsposedHint = "Yêu cầu LSPosed • Phạm vi: system, com.android.systemui, com.vivo.upslide, Google App"
    override val ctsEditorTitle = "Circle to Search"
    override val ctsGestureSection = "Cử chỉ & Phím tắt"
    override val ctsGestureHoldTitle = "Giữ thanh cử chỉ đáy / phím Home"
    override val ctsGestureHoldDesc = "Nhấn giữ giữa thanh điều hướng đáy (hoặc phím Home) để gọi Circle to Search."
    override val ctsCornerSwipeTitle = "Vuốt từ góc trái bên dưới lên"
    override val ctsCornerSwipeDesc = "Vuốt lên hoặc vuốt chéo từ vùng góc trái bên dưới (đã mở rộng vùng nhận và tự động tắt cử chỉ mở cửa sổ nhỏ góc trái của OriginOS để thay bằng Circle to Search)."
    override val ctsPowerGeminiTitle = "Giữ nút nguồn gọi Gemini thay Jovi"
    override val ctsPowerGeminiDesc = "Thay Jovi Voice bằng Google Assistant / Gemini khi nhấn giữ nút nguồn (cần đặt Google làm trợ lý mặc định)."
    override val ctsDelayTitle = "Độ trễ kích hoạt"
    override val ctsDelayDesc = "Tương tự MiCTS: tăng độ trễ (vd. 200–400 ms) nếu cần đợi đóng bảng Cài đặt nhanh hoặc chuyển cảnh trước khi quét màn hình."
    override val ctsGoogleSection = "Google App"
    override val ctsLiveTranslateTitle = "Mở khóa Dịch trực tiếp (Live Translate)"
    override val ctsLiveTranslateDesc = "Tự động mở khóa nút Dịch trực tiếp trong Circle to Search (dùng DexKit, bền vững khi Google App cập nhật)."
    override val ctsDeviceSpoofTitle = "Giả danh Pixel 9 Pro XL (từ MiCTS)"
    override val ctsDeviceSpoofDesc = "Giả lập Build.MODEL/MANUFACTURER sang Pixel 9 Pro XL bên trong Google App nếu bị ẩn CTS theo máy."
    override val ctsScopeSection = "Trạng thái phạm vi LSPosed"
    override val ctsScopeOk = "Đã bật"
    override val ctsTestTriggerBtn = "Thử mở Circle to Search ngay"
    override val ctsTriggeredToast = "Đã gửi lệnh mở Circle to Search"
    override val ctsTriggerFailToast = "Chưa sẵn sàng — hãy bật phạm vi system và khởi động lại máy"
    override val ctsDetailNote = "Tích đủ 4 phạm vi (system, com.android.systemui, com.vivo.upslide, com.google.android.googlequicksearchbox) trong LSPosed, gỡ bỏ 2 app OriginCTS và MiCTS cũ rồi khởi động lại máy 1 lần. Bạn cũng có thể thêm ô \"Circle to Search\" vào Trung tâm điều khiển."
    override val ctsNeedRebootDialogMsg = "Tính năng Circle to Search cần bật ContextualSearchManagerService ngay lúc khởi động hệ thống.\n\nSau khi gạt bật #9 và tích đủ 4 phạm vi trong LSPosed (và gỡ OriginCTS / MiCTS cũ để tránh xung đột), hãy khởi động lại máy 1 lần để có hiệu lực."

    override val featFcmTitle = "FCMFix cho OriginOS"
    override val featFcmDesc = "Sửa trễ/mất thông báo FCM được tối ưu riêng cho OriginOS: vượt chặn Tự khởi chạy CN & Tường lửa Vivo, tự rã đông app QuickFrozen khi có FCM, giữ thông báo khi vuốt đa nhiệm và sửa nhịp tim/kết nối lại GMS."
    override val featFcmLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) + tùy chọn com.google.android.gms"
    override val fcmEditorTitle = "FCMFix cho OriginOS"
    override val fcmOriginOsSection = "Tối ưu riêng cho OriginOS"
    override val fcmVivoBypassTitle = "Vượt chặn Tự khởi chạy & Tường lửa Vivo"
    override val fcmVivoBypassDesc = "Miễn trừ broadcast FCM (c2dm / MESSAGING_EVENT) khỏi bộ lọc ROM CN trong VivoBroadcastQueue và VivoBringupController."
    override val fcmUnfreezeTitle = "Tự rã đông app bị đóng băng khi có FCM"
    override val fcmUnfreezeDesc = "Ép forceUnfreeze = true trong FreezeStateHelperImpl khi có thông báo FCM gửi đến app đang bị QuickFrozen."
    override val fcmKeepNotifTitle = "Giữ thông báo khi vuốt xóa đa nhiệm"
    override val fcmKeepNotifDesc = "Chặn hệ thống tự xóa thông báo của ứng dụng đã chọn khi bạn vuốt đóng app khỏi màn hình gần đây."
    override val fcmAllowForceStopWakeTitle = "Đánh thức app kể cả khi đã Buộc dừng"
    override val fcmAllowForceStopWakeDesc = "Vẫn đóng tiến trình & giải phóng RAM khi buộc dừng, nhưng giữ sạch cờ FLAG_STOPPED cho app đã chọn (như Messenger, Zalo) để GMS vẫn gọi dậy nhận tin nhắn và cuộc gọi (OS 5 & 6)."
    override val fcmGmsSection = "Kết nối & Nhịp tim GMS"
    override val fcmOptionalScopeMissing = "Chưa bật (tùy chọn)"
    override val fcmGmsFixTitle = "Sửa kết nối & nhịp tim GMS"
    override val fcmGmsFixDesc = "Khóa chu kỳ Heartbeat / Reconnect trong com.google.android.gms và tự gửi GCM_RECONNECT khi hẹn giờ bị trễ quá 60 giây."
    override val fcmHeartbeatTitle = "Chu kỳ nhịp tim (Heartbeat)"
    override val fcmReconnectTitle = "Chu kỳ kết nối lại (Reconnect)"
    override val fcmIntervalDefault = "Mặc định GMS"
    override val fcmReconnectNowBtn = "Gửi lệnh kết nối lại FCM ngay"
    override val fcmReconnectSentToast = "Đã gửi lệnh GCM_RECONNECT tới GMS"
    override val fcmReconnectFailToast = "Chưa sẵn sàng — cần cấp phạm vi system"
    override val fcmAppsSection = "Ứng dụng nhận FCM"
    override val fcmSelectedSuffix = "đã chọn"
    override val fcmSearchHint = "Tìm theo tên hoặc tên gói..."
    override val fcmOnlyFcmAppsTitle = "Chỉ hiện ứng dụng dùng FCM"
    override val fcmOnlyFcmAppsDesc = "Tự động lọc các ứng dụng có khai báo c2dm / FirebaseMessaging (các app đã chọn luôn hiển thị)."
    override val fcmLoadingApps = "Đang quét danh sách ứng dụng FCM..."
    override val fcmNoAppsFound = "Không tìm thấy ứng dụng phù hợp."
    override val fcmDetailNote = "Sau khi bật #10 và khởi động lại máy 1 lần đầu tiên (tích thêm com.google.android.gms nếu muốn dùng phần nhịp tim GMS), mọi thay đổi danh sách ứng dụng hoặc công tắc tối ưu bên trên đều có hiệu lực tức thì. Bạn có thể gỡ ứng dụng FCMFix cũ để tránh trùng hook."
    override val fcmNeedRebootDialogMsg = "Lần đầu tiên bật FCMFix cho OriginOS cần khởi động lại máy 1 lần để system_server nạp đầy đủ hook OriginOS.\n\nSau đó, mỗi khi bạn thêm/bớt ứng dụng hoặc đổi các tùy chọn bên trong sẽ có hiệu lực ngay lập tức không cần khởi động lại. (Nếu mới tích thêm phạm vi com.google.android.gms, hãy khởi động lại hoặc buộc dừng Dịch vụ Google Play.)"

    override val featClipTitle = "Bảng xem trước & sửa Clipboard"
    override val featClipDesc = "Bật lại bảng xem trước góc dưới bên trái khi sao chép văn bản hoặc ảnh (giống ROM quốc tế/Pixel), hỗ trợ chạm chỉnh sửa nhanh, chia sẻ và tự che mật khẩu."
    override val featClipLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val clipEditorTitle = "Xem trước Clipboard"
    override val clipStateLabel = "Bảng xem trước khi sao chép"
    override val clipDetailNote = "Kích hoạt lại ClipboardListener gốc của Android 16 có sẵn trong SystemUI (bị Vivo tắt trống hàm start() trên ROM nội địa). Không cần quyền Trợ năng, không chạy nền tốn pin, bật/tắt có hiệu lực ngay sau lần khởi động đầu tiên."

    override val featLauncherTitle = "Mở khóa Launcher bên thứ 3"
    override val featLauncherDesc = "Gỡ bỏ khóa màn hình chính nội địa (HomeRestriction) để đặt Nova, Lawnchair, Niagara... làm Launcher mặc định mà không bị chặn hay tự reset về OriginOS Launcher."
    override val featLauncherLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val launcherEditorTitle = "Mở khóa Launcher bên thứ 3"
    override val launcherStateLabel = "Gỡ khóa Launcher mặc định"
    override val launcherDetailNote = "Tắt cờ isHomeRestriction / getHomeRestrictionEnabled và chặn goBackBbkHome ép quay lại com.bbk.launcher2 trong VivoPmsImpl & VivoPmsDatabaseUtils (hoạt động y hệt ROM quốc tế mIsOverseas = true)."

    override val featDomesticTitle = "Chặn chuyển hướng V-Appstore & cảnh báo CN"
    override val featDomesticDesc = "Ngăn OriginOS ép mở V-Appstore nội địa khi bấm link tải (market://), ưu tiên Google Play Store và bỏ hộp thoại xác minh lặp lại khi cài APK qua ADB."
    override val featDomesticLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val domesticEditorTitle = "Chặn chuyển hướng & cảnh báo CN"
    override val domesticOptionsSection = "Tùy chọn chặn nội địa"
    override val domesticBlockAppStoreTitle = "Chặn ép mở V-Appstore nội địa"
    override val domesticBlockAppStoreDesc = "Chặn VivoPmsImpl và VivoActivityStarterImpl chiếm quyền link market:// sang com.bbk.appstore."
    override val domesticPreferPlayStoreTitle = "Ưu tiên mở thẳng Google Play Store"
    override val domesticPreferPlayStoreDesc = "Tự chuyển link market:// sang Google Play (com.android.vending) nếu đã cài trên máy."
    override val domesticSkipAdbVerifyTitle = "Bỏ hộp thoại xác minh cài qua ADB"
    override val domesticSkipAdbVerifyDesc = "Tắt isNeedVerifyAdbInstall để không bị hiện bảng xác nhận khi cài APK bằng ADB."
    override val domesticSkipAppListWarnTitle = "Ẩn cảnh báo đọc danh sách ứng dụng"
    override val domesticSkipAppListWarnDesc = "Tự bỏ qua hộp thoại cảnh báo GET_INSTALLED_APPS lặp lại của VivoPmsDatabaseUtils."
    override val domesticDetailNote = "Tất cả tùy chọn chạy trực tiếp trong system_server và áp dụng tức thì khi bật/tắt (cần khởi động lại 1 lần sau khi cập nhật lên phiên bản có tính năng này)."

    override val featCallBannerTitle = "Thông báo cuộc gọi thu gọn (Zalo / Messenger)"
    override val featCallBannerDesc = "Khi màn hình đang mở khóa, hiển thị cuộc gọi đến (Zalo, Messenger, Telegram, WhatsApp...) dạng thẻ thông báo nhỏ ở trên cùng giống ROM quốc tế thay vì chiếm toàn màn hình."
    override val featCallBannerLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val callBannerEditorTitle = "Thông báo cuộc gọi thu gọn"
    override val callBannerStateLabel = "Thu gọn cuộc gọi khi đang mở máy"
    override val callBannerOptionsSection = "Phạm vi ứng dụng gọi"
    override val callBannerAllAppsTitle = "Áp dụng cho mọi ứng dụng gọi chuẩn Android"
    override val callBannerAllAppsDesc = "Bao gồm Zalo, Messenger, Telegram, WhatsApp, Discord và mọi app dùng CallStyle / CATEGORY_CALL (không ảnh hưởng Báo thức)."
    override val callBannerDetailNote = "Khi màn hình đang tắt hoặc đang khóa, cuộc gọi đến vẫn hiện toàn màn hình bình thường để tránh lỡ cuộc gọi. Riêng với Zalo, nếu trước đây bạn có cấp quyền \"Hiển thị cửa sổ bật lên trong nền\" thì hãy tắt quyền đó trong Thông tin ứng dụng Zalo để Zalo đi qua luồng thông báo chuẩn."

    override val featWbTitle = "Bàn làm việc Origin"
    override val featWbDesc = "Mở khóa chế độ đa cửa sổ Bàn làm việc Origin (vốn chỉ có trên máy gập) cho điện thoại màn hình thẳng: tối ưu bố cục dọc/ngang, nới góc vuốt vào, tùy chọn hiện nút Thoát khỏi bàn làm việc, thêm Đổi bố cục vào menu đầu cửa sổ và lối tắt màn hình chính."
    override val featWbLsposedHint = "Yêu cầu LSPosed • Phạm vi: system, com.android.systemui, com.bbk.launcher2, com.vivo.upslide, com.android.settings"
    override val wbEditorTitle = "Bàn làm việc Origin"
    override val wbOptionsSection = "Tùy chỉnh hiển thị"
    override val wbShowExitBtnTitle = "Hiện nút \"Thoát khỏi bàn làm việc\""
    override val wbShowExitBtnDesc = "Giữ nút thoát nhanh ở góc trên bên phải khi mở Bàn làm việc Origin (tắt nếu muốn gọn màn hình — vẫn có thể thoát qua menu đầu cửa sổ)."
    override val wbQuickActionsSection = "Truy cập nhanh"
    override val wbLaunchNowBtn = "Mở Bàn làm việc Origin ngay"
    override val wbPinShortcutBtn = "Tạo lối tắt ngoài màn hình chính"
    override val wbShortcutShortLabel = "Bàn làm việc"
    override val wbShortcutLongLabel = "Mở Bàn làm việc Origin"
    override val wbLaunchSentToast = "Đã gửi lệnh mở Bàn làm việc Origin"
    override val wbLaunchFailToast = "Chưa sẵn sàng — hãy bật phạm vi system & systemui rồi khởi động lại"
    override val wbPinRequestedToast = "Đã yêu cầu ghim lối tắt ra màn hình chính"
    override val wbPinAlreadyToast = "Lối tắt Bàn làm việc Origin đã có ngoài màn hình chính"
    override val wbPinUnsupportedToast = "Trình khởi chạy hiện tại không hỗ trợ ghim lối tắt"
    override val wbDetailNote = "Yêu cầu OriginOS 6 (hoặc bản ROM có sẵn nhân đa nhiệm vivomultitask — không hoạt động trên các bản OriginOS 5 màn phẳng bị cắt bỏ module này).\n\nTích chọn đủ các phạm vi ở trên trong LSPosed, bật công tắc #15 và khởi động lại máy 1 lần (khi tắt cũng cần khởi động lại để tắt hoàn toàn cờ hệ thống mà không vỡ bố cục). Tùy chọn hiện nút Thoát khỏi bàn làm việc có hiệu lực ngay ở lần mở tiếp theo. Nên gỡ ứng dụng FuckWB rời để tránh trùng hook."
    override val wbNeedRebootDialogMsg = "Bàn làm việc Origin bật cờ đa nhiệm (SUPPORT_VIVO_MULTI_TASK & FtFeature) ngay lúc khởi động hệ thống và SystemUI.\n\nSau khi bật hoặc tắt công tắc #15 (và tích chọn đủ phạm vi LSPosed, gỡ app FuckWB cũ nếu có), hãy khởi động lại máy 1 lần để có hiệu lực hoàn toàn."

    override val featFlagSecureTitle = "Cho phép chụp & quay màn hình (FLAG_SECURE)"
    override val featFlagSecureDesc = "Gỡ bỏ hạn chế bảo mật FLAG_SECURE trên toàn hệ thống để chụp ảnh, quay màn hình, xem trước đa nhiệm và trình chiếu mọi ứng dụng (ngân hàng, tab ẩn danh, chat bí mật, DRM...) không bị màn hình đen hay báo lỗi."
    override val featFlagSecureLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val flagSecureEditorTitle = "Cho phép chụp màn hình"
    override val flagSecureStateLabel = "Gỡ chặn chụp & quay màn hình"
    override val flagSecureOptionsSection = "Quyền riêng tư khi chụp"
    override val flagSecureBlockDetectTitle = "Chặn app phát hiện chụp / quay màn hình"
    override val flagSecureBlockDetectDesc = "Chặn callback phát hiện chụp ảnh (Android 14+) và quay màn hình (Android 15+) để ứng dụng không biết khi bạn chụp hoặc quay."
    override val flagSecureDetailNote = "Hook WindowState.isSecureLocked(), DevicePolicyManager, SensitiveContentPackages và ScreenCapture.CaptureArgs ngay trong system_server (kèm hỗ trợ trong SystemUI / S-capture). Sau khi khởi động lại 1 lần để nạp bản mới, công tắc bật/tắt áp dụng tức thì cho các cửa sổ mở sau đó."
    override val flagSecureLiveEffectDialogMsg = "Sau khi system_server đã nạp bản cập nhật có tính năng này (qua Hot Reload hoặc khởi động lại 1 lần), bạn có thể gạt bật/tắt tức thì mà không cần buộc dừng ứng dụng nào."

    override val featSilentRebootTitle = "Chặn tự khởi động lại ngầm (Silent Reboot)"
    override val featSilentRebootDesc = "Chặn cơ chế Vivo RMS tự khởi động lại ngầm ban đêm/định kỳ 7 ngày (reboot \"silent\") và tùy chọn chặn tự khởi động lại sau 72 giờ khóa máy — bảo vệ máy dùng temp root, không ảnh hưởng khởi động lại thủ công."
    override val featSilentRebootLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) + tùy chọn com.vivo.sps"
    override val silentRebootEditorTitle = "Chặn tự khởi động lại ngầm"
    override val silentRebootStateLabel = "Chặn Silent Reboot"
    override val silentRebootOptionsSection = "Bảo vệ bổ sung"
    override val silentRebootBlockInactivityTitle = "Chặn tự khởi động lại sau 72h khóa máy"
    override val silentRebootBlockInactivityDesc = "Chặn lệnh reboot có lý do inactivity của Android khi máy bị khóa liên tục 3 ngày không mở khóa."
    override val silentRebootDetailNote = "Bảo vệ 2 lớp: chặn trực tiếp PowerManagerService.reboot() & ShutdownThread.reboot() với lý do silent/unattended trong system_server, đồng thời giả lập persist.rms.disable_silent = true trong com.vivo.sps (nếu cấp thêm phạm vi) để NRMS-SilentRebootService không đặt lịch. Khởi động lại thủ công, Recovery và Bootloader vẫn hoạt động hoàn toàn bình thường."
    override val silentRebootLiveEffectDialogMsg = "Lớp chặn trong system_server hoạt động ngay lập tức khi bật công tắc mà không cần khởi động lại máy hay chạy lệnh su."

    override val featMultiFfTitle = "Đa cửa sổ nổi (Multi Floating Windows)"
    override val featMultiFfDesc = "Mở nhiều cửa sổ nổi cùng lúc (2–10 cửa sổ) mà không bị tự thu nhỏ (từ Vivo Tool, hỗ trợ cả OriginOS 5 & 6), kèm tùy chọn kích thước mặc định kiểu máy tính bảng (từ Mooga)."
    override val featMultiFfLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val multiFfEditorTitle = "Đa cửa sổ nổi"
    override val multiFfStateLabel = "Mở nhiều cửa sổ nổi"
    override val multiFfOptionsSection = "Tùy chỉnh cửa sổ nổi"
    override val multiFfLimitTitle = "Giới hạn cửa sổ nổi cùng lúc"
    override val multiFfLimitDesc = "Số cửa sổ nổi tối đa hiển thị đồng thời trên màn hình (mặc định: 2, tối đa: 10)."
    override val multiFfPadBoundsTitle = "Kích thước cửa sổ mặc định kiểu Pad"
    override val multiFfPadBoundsDesc = "Tạm bật cờ máy tính bảng khi tính khung mặc định của cửa sổ nổi để cửa sổ rộng rãi hơn (từ Mooga)."
    override val multiFfDetailNote = "Tương thích cả OriginOS 5 (Android 15) và OriginOS 6 (Android 16). Sau khi nạp hook trong system_server (khởi động lại mềm 1 lần sau khi cài/nâng cấp), việc thay đổi thanh trượt giới hạn hoặc kiểu Pad có hiệu lực ngay lập tức. Hãy gỡ Vivo Tool / Mooga nếu bật trùng để tránh xung đột."

    override val featPrivacyTitle = "Tắt dịch vụ thu thập dữ liệu & Anti-Fraud"
    override val featPrivacyDesc = "Tắt hoặc khôi phục các tiến trình chống lừa đảo (Anti-Fraud) và thu thập nhật ký/chẩn đoán nền của Vivo CN ngay trong system_server — 100% thuần LSPosed, không cần quyền root (từ Mooga, hỗ trợ OS 5 & 6)."
    override val featPrivacyLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val privacyEditorTitle = "Quyền riêng tư & Telemetry Vivo"
    override val privacyStateLabel = "Điều khiển thành phần hệ thống"
    override val privacyAntiFraudSection = "Chống lừa đảo nội địa (Anti-Fraud)"
    override val privacyAntiFraudTitle = "Tắt thành phần Anti-Fraud"
    override val privacyAntiFraudDesc = "Vô hiệu hóa 6 dịch vụ/provider Anti-Fraud trong iManager & Security Center"
    override val privacyTelemetrySection = "Nhật ký & Chẩn đoán nền Vivo"
    override val privacyLogSystemTitle = "Tắt Vivo LogSystem"
    override val privacyLogSystemDesc = "com.bbk.iqoo.logsystem — ghi nhận nhật ký hệ thống"
    override val privacyFeedbackTitle = "Tắt Vivo Feedback"
    override val privacyFeedbackDesc = "com.bbk.iqoo.feedback — gửi báo cáo phản hồi"
    override val privacyEpmTitle = "Tắt Vivo EPM"
    override val privacyEpmDesc = "com.vivo.epm — thu thập sự kiện & chẩn đoán ngoại lệ"
    override val privacyAbeTitle = "Tắt Vivo ABE"
    override val privacyAbeDesc = "com.vivo.abe — phân tích hành vi & tiêu thụ"
    override val privacyDeviceRegTitle = "Tắt Vivo DeviceReg"
    override val privacyDeviceRegDesc = "com.vivo.devicereg — đăng ký thiết bị lên máy chủ Vivo"
    override val privacyStateDisabled = "Đã tắt"
    override val privacyStateEnabled = "Đang chạy"
    override val privacyStateMissing = "Không có trên máy"
    override val privacyRestoreAllBtn = "Khôi phục mặc định tất cả"
    override val privacyNeedEnableToast = "Hãy bật công tắc #20 và cấp phạm vi system trước"
    override val privacyDisabledToast = "Đã tắt thành phần hệ thống"
    override val privacyRestoredToast = "Đã khôi phục thành phần về mặc định"
    override val privacyRestoredAllToast = "Đã khôi phục tất cả về mặc định"
    override val privacyDetailNote = "Chạy hoàn toàn bằng LSPosed thông qua PackageManager trong system_server (không gọi lệnh su hay pm). Trạng thái bị vô hiệu hóa được Android lưu bền vững sau khởi động lại; bạn có thể nhấn «Khôi phục mặc định tất cả» bất cứ lúc nào."
    override val privacyLiveEffectDialogMsg = "Mỗi công tắc gọi trực tiếp PackageManager trong system_server để tắt/bật ngay lập tức mà không cần quyền root hay khởi động lại máy."

    override val featHeadsUpTitle = "Chặn thông báo nổi theo từng ứng dụng"
    override val featHeadsUpDesc = "Lấy cảm hứng từ OriginOS 7: tắt banner thả xuống (Heads-up) gây phiền cho từng ứng dụng đã chọn nhưng vẫn giữ nguyên thông báo trong khay, màn hình khóa và chấm đỏ (hỗ trợ OS 5 & 6)."
    override val featHeadsUpLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val headsUpEditorTitle = "Chặn thông báo nổi (Heads-up)"
    override val headsUpStateLabel = "Chặn banner thả xuống"
    override val headsUpOptionsSection = "Tùy chọn ngoại lệ"
    override val headsUpAllowCallsTitle = "Vẫn cho phép cuộc gọi đến & báo thức"
    override val headsUpAllowCallsDesc = "Không chặn banner cuộc gọi (CallStyle / CATEGORY_CALL) và báo thức dù ứng dụng nằm trong danh sách chặn."
    override val headsUpShowSystemTitle = "Hiển thị cả ứng dụng hệ thống"
    override val headsUpShowSystemDesc = "Mở rộng danh sách để chặn thông báo nổi từ các ứng dụng hệ thống."
    override val headsUpAppsSection = "Ứng dụng bị chặn thông báo nổi"
    override val headsUpLoadingApps = "Đang tải danh sách ứng dụng..."
    override val headsUpDetailNote = "Hỗ trợ đầy đủ cả OriginOS 5 và OriginOS 6. Mọi thay đổi danh sách chặn có hiệu lực ngay lập tức mà không cần khởi động lại SystemUI."

    override val tdEditorTitle = "Tùy biến điểm chạm"
    override val tdPreviewSection = "Xem trước trực tiếp"
    override val tdPreviewHintStatic = "Chạm hoặc kéo trong khung để thử điểm chạm"
    override val tdPreviewHintGif = "GIF đang chạy — chạm hoặc kéo để thử"
    override val tdSourceSection = "Hình ảnh, GIF & Mẫu tạo sẵn"
    override val tdPickMediaBtn = "Chọn ảnh / GIF từ máy"
    override val tdPresetNeon = "Vòng Neon"
    override val tdPresetOrb = "Cầu Sáng"
    override val tdPresetStar = "Ngôi Sao"
    override val tdPresetHeart = "Trái Tim"
    override val tdPresetCrosshair = "Tâm Ngắm"
    override val tdColorLabel = "Màu sắc"
    override val tdTintTitle = "Phủ màu lên ảnh"
    override val tdTintDesc = "Nhuộm ảnh/GIF theo màu đang chọn"
    override val tdDisplaySection = "Hiển thị"
    override val tdSizeLabel = "Kích thước"
    override val tdAlphaLabel = "Độ rõ (Opacity)"
    override val tdGifSpeedLabel = "Tốc độ GIF"
    override val tdReplaceAllTitle = "Thay cả điểm giữ & di chuột"
    override val tdReplaceAllDesc = "Áp dụng cho cả TYPE_SPOT_HOVER và ANCHOR"
    override val tdImageEditSection = "Tách nền & Căn chỉnh ảnh"
    override val tdCircleCropTitle = "Bo tròn hình ảnh"
    override val tdCircleCropDesc = "Cắt khung hiển thị thành hình tròn"
    override val tdZoomLabel = "Thu phóng"
    override val tdOffsetXLabel = "Dịch ngang"
    override val tdOffsetYLabel = "Dịch dọc"
    override val tdResetCropBtn = "Đặt lại căn chỉnh"
    override val tdRemoveBgTitle = "Tách nền thông minh"
    override val tdRemoveBgDesc = "Tự xóa nền xung quanh, chỉ giữ nhân vật"
    override val tdBgToleranceLabel = "Độ nhạy tách nền"
    override val tdBgSeedsBtn = "Chạm xóa vùng kín trong ảnh"
    override val tdBgSeedsDialogTitle = "Chạm vào vùng nền cần xóa"
    override val tdBgSeedsDialogHint = "Chạm trực tiếp vào các vùng kín (như khoảng trắng giữa tay/tóc) để xóa thêm."
    override val tdBgClearSeeds = "Xóa điểm"
    override val tdBgUndoSeed = "Hoàn tác"
    override val tdPickFailedToast = "Không thể đọc tệp ảnh/GIF đã chọn"

    override val appearanceSection = "Giao diện Miuix"
    override val themeModeTitle = "Chế độ màu"
    override val themeSystem = "Theo hệ thống"
    override val themeLight = "Sáng"
    override val themeDark = "Tối"
    override val monetTitle = "Màu động Monet"
    override val monetDesc = "Đồng bộ màu nhấn theo hình nền hệ thống"
    override val languageSection = "Ngôn ngữ"
    override val languageTitle = "Ngôn ngữ hiển thị"
    override val languageSystem = "Theo hệ thống"
    override val languageVi = "Tiếng Việt"
    override val languageEn = "English"
    override val languageRu = "Русский"
    override val languageZh = "简体中文"
    override val aboutSection = "Thông tin"
    override val authorSection = "Tác giả"
    override val authorLabel = "Tác giả"
    override val telegramLabel = "Telegram"
    override val versionTitle = "Phiên bản"
    override val modularTitle = "Kiến trúc mở rộng"
    override val modularDesc = "Gom tất cả các bản vá hook LSPosed vào chung một APK duy nhất."

    override val badgeNew = "Mới"
    override val badgeFix = "Fix"
    override val fcmLowBatteryStandbyTitle = "Chế độ tiết kiệm pin (ngủ nền sau khi nhận thông báo)"
    override val fcmLowBatteryStandbyDesc = "Sau khi đẩy thông báo FCM 20 giây, nếu bạn không mở app thì hệ thống tự đưa app về trạng thái ngủ (Standby Rare) và dọn tiến trình nền để không tốn pin, nhưng vẫn giữ FLAG_STOPPED = false để lần sau vẫn nhận tin nhắn/cuộc gọi bình thường."
    override val fcmPlayIntegrityWarning = "Bảo vệ Play Integrity (3/3 STRONG): Đã gỡ com.google.android.gms khỏi phạm vi mặc định. FCMFix chạy 100% trong Khung hệ thống (system) mà không cần tích GMS để tránh tụt chứng nhận Google Play."
    override val ctsOverlayOpacityTitle = "Độ rõ lớp phủ Dịch trực tiếp (Live Translate)"
    override val ctsOverlayOpacityDesc = "Đồng bộ OriginCTS v0.10.6: giữ độ mờ lớp phủ tối đa 100% mà không làm lỗi cảm ứng hay cần lệnh su settings put global."
    override val ctsAssistantRecoveryTitle = "Tự khôi phục Google Assistant / Gemini"
    override val ctsAssistantRecoveryDesc = "Tự động đánh thức lại dịch vụ :interactor của Google nếu OriginOS đóng băng hoặc thu hồi ngầm."
    override val uiScaleTitle = "Tỷ lệ hiển thị / DPI ứng dụng"
    override val uiScaleDesc = "Chỉ thu phóng giao diện bên trong ứng dụng OriginHooks (không ảnh hưởng DPI toàn máy)."
    override val uiScaleReset = "Mặc định"
    override val githubRepoLabel = "Mã nguồn GitHub"
    override val autoUpdateCheckTitle = "Tự kiểm tra cập nhật"
    override val autoUpdateCheckDesc = "Tự động kiểm tra bản phát hành mới trên GitHub khi mở ứng dụng"
    override val updateCheckTitle = "Kiểm tra cập nhật"
    override val updateCheckDesc = "Kiểm tra bản phát hành mới nhất (kể cả Beta) trên GitHub"
    override val updateChecking = "Đang kiểm tra cập nhật trên GitHub..."
    override val updateCheckingShort = "Đang kiểm tra..."
    override val updateAvailablePrefix = "Có bản cập nhật mới:"
    override val updateBannerTapHint = "Bấm để mở trang phát hành trên GitHub"
    override val updateUpToDate = "Bạn đang dùng phiên bản mới nhất"
    override val updateCheckFailed = "Không thể kiểm tra cập nhật"
    override val updateDownloadBtn = "Tải về"
    override val creditsSection = "Cảm ơn & Ghi công"
    override val creditsIntro = "Xin cảm ơn các dự án mã nguồn mở, module và cộng đồng đã truyền cảm hứng & đóng góp kỹ thuật cho OriginHooks:"
    override val creditsList = "• OriginCTS (bonelag) — Circle to Search, Live Translate & Overlay Opacity\n• MiCTS — Kích hoạt CTS & giả lập Pixel\n• FCMFix — Khắc phục thông báo đẩy FCM\n• FuckWB — Mở khóa Bàn làm việc Origin\n• NeOrigin (nefanizzz) — Đảo Nguyên Tử SuperX & Trình phát nhạc bên thứ 3\n• Vivo Tool & Mooga — Đa cửa sổ nổi, chặn thông báo & kiểm soát quyền riêng tư\n• Miuix (YuKongA), DexKit (LuckyPray), libxposed API 102"
    override val tempRootSection = "TempRoot"
    override val tempRootEntryTitle = "Module TempRoot"
    override val tempRootEntryDesc = "Triển khai các module bổ sung vào /data/adb/modules (yêu cầu quyền su)"
    override val tempRootScreenTitle = "Module TempRoot"
    override val tempRootTargetSection = "Môi trường triển khai"
    override val tempRootTargetDirLabel = "Thư mục đích"
    override val tempRootSuStatusLabel = "Trạng thái quyền su"
    override val tempRootSuGranted = "Đã cấp quyền root (su)"
    override val tempRootSuDenied = "Chưa được cấp quyền su"
    override val tempRootSuUnchecked = "Chưa kiểm tra"
    override val tempRootCheckingBtn = "Đang yêu cầu quyền su..."
    override val tempRootRequestSuBtn = "Kiểm tra / Yêu cầu quyền su"
    override val tempRootListSection = "Danh sách module"
    override val tempRootPlaceholderTitle = "Chưa có gói module nào được nạp"
    override val tempRootPlaceholderDesc = "Khu vực này đã sẵn sàng để triển khai các tệp module bạn cung cấp vào /data/adb/modules sau khi bạn cấp quyền su."

    override val featStrongAuthTitle = "Tùy chỉnh thời hạn nhập lại mật khẩu (3 ngày)"
    override val featStrongAuthDesc = "Tùy chỉnh số ngày (1–365 ngày) hoặc tắt hoàn toàn yêu cầu bắt nhập lại mật khẩu/PIN sau 72 giờ không mở bằng mật khẩu trên OriginOS 5 & 6."
    override val featStrongAuthLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val strongAuthEditorTitle = "Thời hạn nhập mật khẩu"
    override val strongAuthConfigSection = "Cấu hình thời hạn StrongAuth"
    override val strongAuthDisableTitle = "Tắt hoàn toàn giới hạn 3 ngày"
    override val strongAuthDisableDesc = "Không yêu cầu nhập lại mật khẩu định kỳ sau 72 giờ (vẫn mở khóa bình thường bằng vân tay/khuôn mặt)."
    override val strongAuthDaysTitle = "Chu kỳ yêu cầu nhập mật khẩu"
    override val strongAuthDaysDesc = "Thay thế mốc 3 ngày mặc định bằng số ngày bạn chọn."
    override val strongAuthDaysUnit = "ngày"
    override val strongAuthBioIdleTitle = "Gỡ giới hạn chờ sinh trắc học yếu"
    override val strongAuthBioIdleDesc = "Kéo dài/tắt thời hạn hết hiệu lực của mở khóa khuôn mặt (Non-strong biometric idle timeout)."
    override val strongAuthDetailNote = "Hỗ trợ cả OriginOS 5 & 6 (hook trực tiếp VivoLockSettingsStrongAuthImpl và LockSettingsStrongAuth).\n\nLưu ý bảo mật: Sau khi KHỞI ĐỘNG LẠI NGUỒN HOÀN TOÀN (Cold Reboot), chip mã hóa FBE bắt buộc nhập mật khẩu 1 lần để giải mã dữ liệu — đây là giới hạn phần cứng Android không thể bỏ qua. Tính năng này áp dụng cho giới hạn 3 ngày định kỳ và các lần Khởi động lại mềm (Soft Reboot)."
    override val strongAuthWarnTitle = "Cảnh báo quan trọng — Tự chịu trách nhiệm"
    override val strongAuthWarnBody = "Tính năng này CHỈ DÀNH CHO NGƯỜI CÓ TRÍ NHỚ TỐT hoặc đã ghi chép/lưu mật khẩu màn hình khóa ở nơi an toàn.\n\nNếu bạn tắt hoặc kéo dài chu kỳ nhập mật khẩu quá lâu và QUÊN MẬT KHẨU khi máy khởi động lại, bạn sẽ KHÔNG THỂ giải mã dữ liệu và buộc phải xóa sạch máy.\n\nKhi bật tính năng này, bạn hoàn toàn tự chịu trách nhiệm nếu quên mật khẩu."
    override val strongAuthWarnCheckbox = "Tôi đã đọc và đồng ý tự chịu trách nhiệm"
    override val strongAuthWarnOk = "OK"

    override val featForceFreeformTitle = "Mở cửa sổ nhỏ cho mọi ứng dụng & game"
    override val featForceFreeformDesc = "Gỡ danh sách đen và giới hạn game tải cao của Vivo Freeform để mở cửa sổ nhỏ cho các ứng dụng & trò chơi vốn không được hệ thống hỗ trợ (OS 5 & 6)."
    override val featForceFreeformLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val forceFreeformEditorTitle = "Ép cửa sổ nhỏ mọi app"
    override val forceFreeformModeSection = "Phạm vi áp dụng"
    override val forceFreeformAllTitle = "Mở khóa toàn bộ ứng dụng & game"
    override val forceFreeformAllDesc = "Cho phép tất cả app và game (trừ Launcher/SystemUI) mở cửa sổ nhỏ mà không báo không hỗ trợ."
    override val forceFreeformAppsTitle = "Chọn ứng dụng/game riêng"
    override val forceFreeformDetailNote = "Hook VivoFreeformActivityManager & VivoFreeformMultiWindowConfig trên cả OriginOS 5 và 6. Khi tắt chế độ toàn bộ, bạn có thể chọn riêng từng game hoặc app muốn mở cửa sổ nhỏ."

    override val featRecentsStealthTitle = "Ẩn khỏi đa nhiệm & chống tắt (Kill All)"
    override val featRecentsStealthDesc = "Ẩn các ứng dụng đã chọn khỏi màn hình đa nhiệm (Recents) trong khi app vẫn chạy bình thường, đồng thời bảo vệ không bị nút Xóa tất cả (Kill All) dọn mất (OS 5 & 6)."
    override val featRecentsStealthLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val recentsStealthEditorTitle = "Ẩn đa nhiệm & giữ chạy nền"
    override val recentsStealthConfigSection = "Danh sách & bảo vệ"
    override val recentsStealthAppsTitle = "Ứng dụng ẩn khỏi đa nhiệm"
    override val recentsStealthProtectTitle = "Bảo vệ khỏi nút Xóa tất cả (Kill All)"
    override val recentsStealthProtectDesc = "Chặn Launcher, Recents và trình dọn RAM đóng hoặc buộc dừng các app trong danh sách (bạn vẫn có thể bấm Buộc dừng thủ công trong Cài đặt nếu muốn)."
    override val recentsStealthDetailNote = "Hook RecentTasks, ActivityTaskManagerService và ActivityManagerService trên cả OriginOS 5 & 6. Ứng dụng được chọn sẽ biến mất khỏi thẻ đa nhiệm nhưng vẫn giữ nguyên trạng thái hoạt động."

    override val featIslandAllAppsTitle = "Đưa mọi ứng dụng lên Đảo Nguyên Tử (Island)"
    override val featIslandAllAppsDesc = "Cho phép thông báo từ các ứng dụng bạn chọn (hoặc tất cả app người dùng) hiển thị dạng viên thuốc động trên Đảo Nguyên Tử gốc của OriginOS 5 & 6."
    override val featIslandAllAppsLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui, com.vivo.systemuiplugin & com.vivo.musicwidgetmix"
    override val islandEditorTitle = "Đảo Nguyên Tử cho mọi app"
    override val islandConfigSection = "Cấu hình Đảo Nguyên Tử"
    override val islandAllModeTitle = "Áp dụng cho tất cả ứng dụng người dùng"
    override val islandAllModeDesc = "Tự động đưa thông báo, tiến trình tải & trình phát nhạc của mọi app đã cài lên Đảo (tắt đi để chỉ chọn các app cụ thể)."
    override val islandAppsTitle = "Chọn ứng dụng lên Đảo"
    override val islandMusicTitle = "Mở khóa Đảo nhạc cho app bên thứ 3"
    override val islandMusicDesc = "Hỗ trợ Spotify, YouTube Music, Zing MP3, Apple Music, SoundCloud... hiện sóng nhạc & trình điều khiển trên Đảo gốc (cần phạm vi com.vivo.musicwidgetmix)."
    override val islandLiveEventsTitle = "Vòng tải xuống, cuộc gọi VoIP & hẹn giờ"
    override val islandLiveEventsDesc = "Hiển thị vòng tròn phần trăm tải xuống, sóng âm cuộc gọi VoIP (Telegram/Messenger/Zalo) và đếm ngược trực tiếp trên Đảo."
    override val islandOtpTitle = "Phát hiện mã OTP 1 chạm trên Đảo"
    override val islandOtpDesc = "Tự nhận diện mã OTP từ SMS, ngân hàng, Zalo, Telegram, email... và hiện lên Đảo — chạm 1 lần để sao chép ngay vào khay nhớ tạm."
    override val islandSpringSection = "Chuyển động Đảo Island (Không Blur)"
    override val islandOs7SpringTitle = "Hiệu ứng lò xo mượt kiểu OriginOS 7"
    override val islandOs7SpringDesc = "Mang các đường cong vật lý Spring mở/đóng/co giãn mới của OriginOS 7 xuống OS 5 & 6 — hoàn toàn KHÔNG thêm blur để giữ máy mát và mượt."
    override val islandSpringPresetOs7 = "OriginOS 7"
    override val islandSpringPresetSnappy = "Nhanh gọn"
    override val islandSpringPresetElastic = "Đàn hồi"
    override val islandDurationTitle = "Thời gian hiển thị trên Đảo"
    override val islandDetailNote = "Tiêm trực tiếp gói SuperX gốc (notification.superx.island) trước PluginNotificationListenerImpl & SuperXCapsuleDataController (tương thích cả OriginOS 5 & 6), đồng thời mở khóa danh sách trắng trong com.vivo.musicwidgetmix bằng DexKit. Hãy tích cả 3 phạm vi trong LSPosed rồi bấm Buộc dừng SystemUI bên dưới."

    override val featUniversalBadgeTitle = "Sửa đếm số thông báo trên icon (All Apps)"
    override val featUniversalBadgeDesc = "Đồng bộ chính xác số lượng thông báo đang có từ hệ thống sang huy hiệu biểu tượng trên màn hình chính cho mọi ứng dụng (hết lỗi đứng ở số 1 hoặc không hiện số, hoạt động kể cả khi đã tắt vivo.abe)."
    override val featUniversalBadgeLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val badgeEditorTitle = "Huy hiệu số thông báo"
    override val badgeConfigSection = "Cấu hình đếm huy hiệu"
    override val badgeAllAppsTitle = "Sửa cho tất cả ứng dụng"
    override val badgeAllAppsDesc = "Tự động tính tổng số thông báo thực tế và đẩy trực tiếp lên BBKLauncher2 cho mọi ứng dụng."
    override val badgeAppsTitle = "Chọn ứng dụng riêng"
    override val badgeDetailNote = "Hoạt động hoàn toàn trong system_server trên cả OriginOS 5 & 6: lắng nghe NotificationManagerService và phát broadcast chuẩn abe.action.CHANGE_APPLICATION_NOTIFICATION_NUM trực tiếp tới com.bbk.launcher2 với tổng số thông báo chính xác."

    override val featChatBubblesTitle = "Quản lý Bong bóng chat (Bubbles)"
    override val featChatBubblesDesc = "Bật/tắt hoàn toàn hoặc chọn ứng dụng dùng bong bóng chat; chống tự bung lại bong bóng đã đóng và sửa lỗi mất thông báo nổi (Heads-Up) / icon thanh trạng thái (OS 5 & 6)."
    override val featChatBubblesLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) & com.android.systemui"
    override val bubbleEditorTitle = "Bong bóng chat"
    override val bubbleModeSection = "Chế độ Bong bóng chat"
    override val bubbleModeOffTitle = "Tắt hoàn toàn bong bóng chat"
    override val bubbleModeOffDesc = "Tắt notification_bubbles hệ thống, chặn hoàn toàn FLAG_BUBBLE. Khắc phục triệt để lỗi tự bật bong bóng, mất thông báo nổi và ẩn icon thanh trạng thái."
    override val bubbleModeOnTitle = "Bật bong bóng chat (mọi ứng dụng)"
    override val bubbleModeOnDesc = "Mở khóa công tắc bong bóng chat bị ẩn trên OriginOS CN để dùng nút bong bóng trên thông báo."
    override val bubbleModePerAppTitle = "Chỉ cho phép ứng dụng đã chọn"
    override val bubbleModePerAppDesc = "Chỉ các ứng dụng bạn chọn mới được mở bong bóng; mọi ứng dụng khác bị tắt hoàn toàn."
    override val bubbleAppsTitle = "Chọn ứng dụng được dùng bong bóng"
    override val bubbleFixSection = "Chống tự bật & sửa lỗi thông báo"
    override val bubbleNoAutoPopupTitle = "Chống tự bung lại bong bóng đã đóng"
    override val bubbleNoAutoPopupDesc = "Tin nhắn mới sẽ KHÔNG tự bật lại bong bóng sau khi bạn đã kéo tắt (vẫn giữ nút bong bóng trên bảng thông báo để bấm mở thủ công khi cần)."
    override val bubbleKeepHunIconTitle = "Giữ Thông báo nổi & Icon thanh trạng thái"
    override val bubbleKeepHunIconDesc = "Gỡ cờ FLAG_SUPPRESS_NOTIFICATION để thông báo nổi và biểu tượng trên thanh trạng thái không bị ẩn bất thường khi từng dùng bong bóng."
    override val bubbleDetailNote = "Trên OriginOS CN, khi bấm nút bong bóng trên thông báo 1 lần, Android lưu vĩnh viễn trạng thái cho phép bong bóng của đoạn chat đó trong PreferencesHelper và gắn cờ FLAG_BUBBLE cho mọi tin nhắn sau — khiến bong bóng tự hiện lại dù đã đóng, đồng thời khiến SystemUI ẩn thông báo nổi (Heads-Up) và icon thanh trạng thái. Tính năng này đồng bộ trực tiếp Settings.Secure notification_bubbles + hook BubbleExtractor & SystemUI trên cả OriginOS 5 và 6 (có hiệu lực ngay)."

    override val backupRestoreSection = "Sao lưu & Khôi phục"
    override val backupExportTitle = "Sao lưu cấu hình"
    override val backupExportDesc = "Xuất toàn bộ công tắc tính năng, danh sách ứng dụng và cài đặt giao diện ra tệp JSON."
    override val backupExportBtn = "Xuất"
    override val backupImportTitle = "Khôi phục từ bản sao lưu"
    override val backupImportDesc = "Nạp lại toàn bộ cài đặt từ tệp JSON đã sao lưu và đồng bộ ngay sang LSPosed."
    override val backupImportBtn = "Nhập"
    override val backupExportSuccessPrefix = "Đã sao lưu thành công"
    override val backupExportFailPrefix = "Sao lưu thất bại"
    override val backupInvalidFileToast = "Tệp sao lưu OriginHooks không hợp lệ"
    override val backupConfirmTitle = "Xác nhận khôi phục"
    override val backupConfirmBodyPrefix = "Khôi phục sẽ ghi đè toàn bộ cấu hình hiện tại bằng bản sao lưu:"
    override val backupConfirmBtn = "Khôi phục ngay"
    override val backupRestoreSuccessPrefix = "Đã khôi phục cấu hình"
    override val backupRestoreLocalOnlyNote = "(chưa kết nối LSPosed, sẽ tự đồng bộ khi kích hoạt)"
    override val backupRestoreFailPrefix = "Khôi phục thất bại"
}

object EnglishStrings : AppStrings {
    override val appName = "OriginHooks"
    override val tabHome = "Home"
    override val tabFeatures = "Features"
    override val tabSettings = "Settings"
    override val refresh = "Refresh"
    override val back = "Back"
    override val applyNow = "Apply Now (No Force Stop Needed)"
    override val appliedToast = "Saved & reloaded live — no force stop or reboot needed"
    override val reset = "Reset"
    override val cancel = "Cancel"
    override val done = "Done"

    override val statusLsposedActive = "LSPosed Connected"
    override val statusLsposedInactive = "LSPosed Not Active"
    override val statusLsposedActiveDesc = "Connected via libxposed API 102 (API 101 compatible, Hot Reload ready). Scopes are verified live automatically."
    override val statusLsposedInactiveDesc = "Open LSPosed Manager → Modules → enable OriginHooks, then reopen this app."
    override val summarySection = "Overview"
    override val metricHooked = "Hooked"
    override val metricEnabled = "Enabled"
    override val metricTotal = "Total"
    override val quickGuideSection = "Activation Guide"
    override val guideStep1Title = "Enable in LSPosed"
    override val guideStep1Desc = "Open LSPosed Manager → Modules → enable OriginHooks. The app connects automatically via XposedService."
    override val guideStep2Title = "Select target scopes"
    override val guideStep2Desc = "Tick the required scopes in LSPosed Manager (System Framework and System UI require 1 reboot the first time)."
    override val guideStep3Title = "Toggle & customize"
    override val guideStep3Desc = "Switch to the Features tab to enable hooks. Tap any row to customize it, or tap (i) to view details and required scopes."
    override val guideCompatTitle = "OriginOS 5 & 6 Compatibility"
    override val guideCompatDesc = "• OriginOS 6 (Android 16): Full support for all 21/21 features.\n• OriginOS 5 (Android 15): Supports 20/21 features. \"Origin Workbench\" will not work on OS 5 bar-phone ROMs that omit the vivomultitask engine (safely skipped). \"Disable Screen-Off Network Restriction\" uses the AOSP background-chain fallback on OS 5; minor ROM builds may vary."
    override val deviceInfoSection = "Device Info"
    override val appVersionLabel = "App Version"
    override val deviceModelLabel = "Device"
    override val androidVersionLabel = "Android Version"
    override val originOsVersionLabel = "OriginOS Version"
    override val systemBuildLabel = "System Build"
    override val xposedFrameworkLabel = "Xposed Framework"
    override val packageNameLabel = "Module Package"
    override val homeModuleEnabledTitle = "Module Active"
    override val homeModuleDisabledTitle = "Module Inactive"
    override val homeFeaturesActiveFmt = "%d/%d features enabled"
    override val homeHooksReadyFmt = "%d/%d hooks ready • %s"
    override val homeScopesSummaryPrefix = "Granted scopes"
    override val homeScopesNoneHint = "No scopes granted yet. Open LSPosed Manager → OriginHooks and select target apps."
    override val homeFrameworkDisconnected = "Not connected"

    override val featuresSectionTitle = "Hook Features"
    override val hookStatusConfirmedPrefix = "Hook ready"
    override val hookStatusNeedLsposed = "Activate OriginHooks in LSPosed to unlock this feature."
    override val hookStatusMissingScopePrefix = "Scope not enabled in LSPosed:"
    override val featureInfoBtnDesc = "Feature details"
    override val futureExtensibleNote = "Tap each row to open its custom settings."
    override val filterAll = "All"
    override val filterEnabled = "Enabled"
    override val catUiStatusBar = "UI & Status Bar"
    override val catSystemNetwork = "System & Network"
    override val catCnRestrictions = "CN ROM Unlocks"
    override val catGesturesAi = "Gestures & AI"
    override val featureSearchHint = "Search features or target package..."
    override val featureSearchBtnDesc = "Search features"
    override val featureNoMatch = "No matching features found."

    override val featSmartShotTitle = "Keep Show Taps Enabled"
    override val featSmartShotDesc = "Prevents S-capture (com.vivo.smartshot) from resetting show_touches to 0 on cold start or after screen recording."
    override val featSmartShotLsposedHint = "Requires LSPosed • Scope: com.vivo.smartshot"
    override val ssEditorTitle = "Keep Show Taps Enabled"
    override val ssBootSection = "Device Reboot"
    override val ssAutoEnableBootTitle = "Auto-enable on reboot"
    override val ssAutoEnableBootDesc = "Hooks System Framework (system) to automatically turn \"Show taps\" (show_touches = 1) back on after every device reboot."
    override val ssAutoEnableNeedSystemScope = "This option requires System Framework (system) scope in LSPosed."
    override val ssStatusSection = "Current Status"
    override val ssCurrentShowTouchesLabel = "Show taps (show_touches)"
    override val ssStateOn = "On"
    override val ssStateOff = "Off"
    override val ssProtectionNote = "When Feature #1 is enabled, OriginHooks blocks the unconditional show_touches = 0 reset in SmartShotApp.onCreate() and FullScreenRecorderService.onDestroy()."

    override val featTouchDotTitle = "Custom Touch Dot (TouchDot)"
    override val featTouchDotDesc = "Replaces the default white tap dot with custom PNG/JPG/WebP, animated GIF, or vector presets with background removal and live reload."
    override val featTouchDotLsposedHint = "Requires LSPosed • Scope: System Framework (system)"

    override val featBgNetTitle = "Disable Screen-Off Network Restriction"
    override val featBgNetDesc = "Blocks OriginOS PowerEffectManager / NetworkPolicyManagerService from restricting background network access when the screen is off. Instant live toggle with no ZIP module or overlayfs."
    override val featBgNetLsposedHint = "Requires LSPosed • Scope: System Framework (system)"

    override val featCnGmsTitle = "Unlock CN GMS"
    override val featCnGmsDesc = "Blocks China-region GMS restriction features (cn.google.services & services_updater) inside SystemConfig at boot, fully replacing bind-mount ZIP modules."
    override val featCnGmsLsposedHint = "Requires LSPosed • Scope: System Framework (system) • Reboot after toggling"
    override val cnGmsEditorTitle = "Unlock CN GMS"
    override val cnGmsStatusSection = "Live System Verification"
    override val cnGmsOverallLabel = "CN GMS Status"
    override val cnGmsUnlocked = "Unlocked"
    override val cnGmsRestricted = "Restricted"
    override val cnGmsFeatureHidden = "Hidden (not declared in PackageManager)"
    override val cnGmsFeaturePresent = "Still present (enable toggle and reboot once)"
    override val cnGmsNoteSection = "Note"
    override val cnGmsRebootNote = "PackageManagerService reads system features once during early boot. Reboot once after toggling Unlock CN GMS ON or OFF. Once verified as \"Unlocked\", you can remove the cn-gms-unlock-v2 ZIP module from KernelSU."

    override val featBlockOtaTitle = "Block Vivo OTA Updates"
    override val featBlockOtaDesc = "Spoofs the incremental version (.999) strictly inside System Update (com.bbk.updater) to block OTA checks and notifications without faking the version system-wide, replacing the block_vivo_ota KernelSU module."
    override val featBlockOtaLsposedHint = "Requires LSPosed • Scope: com.bbk.updater (optional: com.vivo.daemonService)"
    override val otaEditorTitle = "Block Vivo OTA Updates"
    override val otaVersionSection = "OTA Version Preview"
    override val otaRealVersionLabel = "Current system version"
    override val otaForgedVersionLabel = "Version reported to Updater"
    override val otaLegacyModuleDetectedNote = "Current system property already ends with .999 (likely from the legacy block_vivo_ota KernelSU module). Once this feature is enabled with com.bbk.updater scope granted, you can remove block_vivo_ota in KernelSU and reboot to restore the real system version everywhere else."
    override val otaExtraNotifSection = "Extra Notification Suppression"
    override val otaBlockSpaceNotifTitle = "Hide abnormal storage warning"
    override val otaBlockSpaceNotifDesc = "Returns 0 for ro.vendor.seed.notification.isEnable_2."
    override val otaBlockDeviceNotifTitle = "Hide abnormal device warning"
    override val otaBlockDeviceNotifDesc = "Returns 0 for ro.vendor.seed.notification.isEnable_1 & isEnable_3."
    override val otaDaemonScopeHint = "For full coverage of the extra notification toggles, also grant com.vivo.daemonService scope in LSPosed."
    override val otaNoteSection = "Note"
    override val otaApplyNote = "Unlike the old system.prop module, this hooks SystemProperties inside com.bbk.updater only, keeping your real version intact across the rest of the system. Tap Force Stop below after toggling to apply immediately without rebooting."

    override val bgNetEditorTitle = "Background Network Unlock"
    override val bgNetStatusSection = "Current Status"
    override val bgNetStateLabel = "Disable Screen-Off Restriction"
    override val bgNetScopeLabel = "System Framework Scope"
    override val bgNetScopeReady = "Granted (system)"
    override val bgNetScopeMissing = "Not granted"
    override val bgNetNoteSection = "How It Works"
    override val bgNetDetailNote = "Hooks NetworkPolicyManagerService and VivoNetworkPolicyManagerServiceImpl directly inside system_server to prevent OriginOS from restricting background network when the screen turns off. Toggling the switch applies immediately and lifts any active restriction live."
    override val actionForceStopSmartShot = "Force Stop S-capture (com.vivo.smartshot)"
    override val actionForceStopOta = "Force Stop System Update"
    override val actionForceStopSystemUi = "Force Stop System UI (com.android.systemui)"
    override val actionForceStopSentPrefix = "Force-stopped:"
    override val actionForceStopFallbackToast = "System scope not granted — opened App Info so you can tap Force Stop."
    override val actionLiveEffectBtn = "Instant Live Effect (No Force Stop Needed)"
    override val actionLiveEffectDialogTitle = "No Force Stop or Reboot Needed"
    override val bgNetLiveEffectDialogMsg = "This hook runs live inside system_server memory and takes effect immediately when toggled ON or OFF. You do not need to force-stop any app or reboot your device."
    override val actionNeedRebootBtn = "Reboot Required to Apply"
    override val actionSoftRebootSubLabel = "Tap here to soft reboot"
    override val actionNeedRebootDialogTitle = "Soft Reboot"
    override val actionSoftRebootJokeMsg = "Open your root manager - top-right corner - choose Soft Reboot. This button is just for fun :))"
    override val cnGmsNeedRebootDialogMsg = "No app force-stop is needed for this feature.\n\nPackageManagerService reads SystemConfig features once during early boot. After toggling Unlock CN GMS ON or OFF, reboot your device once for changes to take effect."

    override val featAiHistoryTitle = "Customize Notification Center AI Button"
    override val featAiHistoryDesc = "Remaps the top-right Notification Center AI button to open Notification History, quick Settings pages, or any installed app (OS 5 & 6)."
    override val featAiHistoryLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val aiHistoryEditorTitle = "AI Button Shortcut"
    override val aiHistoryStateLabel = "Customize Top-Right AI Button"
    override val systemUiScopeLabel = "System UI Scope"
    override val systemUiScopeReady = "Granted (com.android.systemui)"
    override val aiHistoryDetailNote = "Hooks the Notification Center AI button (OS 6: VivoQSHeader.handleAiLauncherClick, OS 5: VivoAILauncherView.startAI inside SystemUIPlugin) to launch Notification History, quick system shortcuts, or any app you choose — applies live."
    override val aiBtnTargetSection = "Action on Tap"
    override val aiBtnActionTitle = "Target action"
    override val aiBtnActionNotifHistory = "Notification History"
    override val aiBtnActionSettings = "System Settings"
    override val aiBtnActionWifi = "Wi-Fi Settings"
    override val aiBtnActionBluetooth = "Bluetooth Settings"
    override val aiBtnActionApps = "Manage Apps"
    override val aiBtnActionDevOptions = "Developer Options"
    override val aiBtnActionBattery = "Battery Usage"
    override val aiBtnActionOriginHooks = "Open OriginHooks"
    override val aiBtnActionCustomApp = "Launch Custom App..."
    override val aiBtnPickAppTitle = "App to launch"
    override val aiBtnPickAppUnset = "No app selected — tap to choose"
    override val appPickerTapToManage = "Tap to choose or manage apps"
    override val systemUiLiveEffectDialogMsg = "Once System UI (com.android.systemui) scope is enabled in LSPosed and loaded after reboot, toggling this feature or changing its options applies immediately without force-stopping or rebooting."

    override val featWifiFlowTitle = "Wi-Fi Data Usage in Notification Shade"
    override val featWifiFlowDesc = "Shows Wi-Fi data usage (Today only or Today & Month) at the bottom of Notification Center, automatically adapting to Wi-Fi, 4G/5G, or both."
    override val featWifiFlowLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val wifiFlowEditorTitle = "Wi-Fi & Mobile Usage"
    override val wifiFlowSourcesSection = "Display Sources"
    override val wifiFlowShowWifiTitle = "Show Wi-Fi usage"
    override val wifiFlowShowWifiDesc = "Display Wi-Fi usage line whenever Wi-Fi is connected."
    override val wifiFlowShowMobileTitle = "Show Mobile Data (4G/5G) usage"
    override val wifiFlowShowMobileDesc = "Display SIM usage line when mobile data is enabled (shows both lines when Wi-Fi & 4G are on together)."
    override val wifiFlowPeriodSection = "Wi-Fi Display Format"
    override val wifiFlowPeriodTitle = "Wi-Fi usage period"
    override val wifiFlowPeriodBoth = "Today & This Month"
    override val wifiFlowPeriodToday = "Today only"
    override val wifiFlowPreviewSection = "Format Preview"
    override val wifiFlowPreviewWifiToday = "Wi-Fi  Used today: 1.2 GB"
    override val wifiFlowPreviewWifiBoth = "Wi-Fi  Used today: 1.2 GB  Used this month: 45.6 GB"
    override val wifiFlowPreviewMobile = "SIM 1  Used today: 320 MB  Used this month: 8.4 GB"
    override val wifiFlowPreviewHidden = "Both sources disabled — bottom usage area will stay hidden."
    override val wifiFlowDetailNote = "Automatically adapts to active networks: Wi-Fi only shows Wi-Fi, Mobile only shows SIM, and having both enabled shows both lines. You can disable either source independently above."

    override val featDevNotifTitle = "System Notification Control & Blocker"
    override val featDevNotifDesc = "Unlock system app & channel toggles in Android Settings, 1-tap mute Developer Options / USB / Background / VPN / Vivo alerts, and filter by package, channel, or keyword (OS 5 & 6)."
    override val featDevNotifLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val devNotifEditorTitle = "System Notifications"
    override val devNotifStateLabel = "System Notification Control"
    override val devNotifTargetLabel = "Active rules"
    override val devNotifDetailNote = "Supports both OriginOS 5 and OriginOS 6. Hooks NotificationManagerService & PreferencesHelper inside system_server to unlock greyed-out system notification toggles in Settings, block by preset / package / channel / keyword, and capture the last 30 system notifications for 1-tap blocking (zero root). Also hides DevelopModeHood in SystemUI when scoped."
    override val devNotifLiveEffectDialogMsg = "Blocking rules take effect immediately inside system_server. If you just updated to this version, perform a single Soft Reboot so system_server loads the new PreferencesHelper unlock and recent-notification bridge."
    override val sysNotifUnlockSection = "Settings Unlock & Safety"
    override val sysNotifUnlockTitle = "Unlock toggles in System Settings"
    override val sysNotifUnlockDesc = "Removes non-blockable locks (isBlockable / isImportanceLocked) so you can disable notifications or channels of any system app (Android System, SystemUI, iQOO Secure, GMS...)."
    override val sysNotifProtectCriticalTitle = "Protect calls & alarms"
    override val sysNotifProtectCriticalDesc = "Prevents presets and keyword filters from ever silencing incoming calls or alarms."
    override val sysNotifPresetsSection = "Quick Mute Presets"
    override val sysNotifDevModeTitle = "Developer Options warning"
    override val sysNotifDevModeDesc = "Blocks \"Developer options enabled\" (#10100) from com.vivo.daemonService and its status-bar hood."
    override val sysNotifUsbTitle = "USB Debugging & USB Connection"
    override val sysNotifUsbDesc = "Hides USB debugging, Wireless debugging, Charging via USB, and File transfer alerts."
    override val sysNotifBgOverlayTitle = "Background & Overlay alerts"
    override val sysNotifBgOverlayDesc = "Hides Android System \"displaying over other apps\" and \"running in the background\" alerts."
    override val sysNotifVpnTitle = "VPN & Network / CA Cert alerts"
    override val sysNotifVpnDesc = "Hides active VPN alerts and \"Network may be monitored\" CA certificate warnings."
    override val sysNotifVivoAlertsTitle = "Vivo / iQOO System nudges"
    override val sysNotifVivoAlertsDesc = "Blocks annoying alerts from iQOO Secure, SafeCenter, power/battery nudges, and high-volume warnings."
    override val sysNotifRecentSection = "Recent System Notifications (1-Tap Block)"
    override val sysNotifRecentRefresh = "Refresh"
    override val sysNotifRecentEmpty = "No recent system notifications captured yet. If you just updated, soft reboot once and tap Refresh."
    override val sysNotifBadgeBlocked = "Blocked"
    override val sysNotifBadgeShown = "Shown"
    override val sysNotifBlockChannelBtn = "Block channel"
    override val sysNotifUnblockChannelBtn = "Unblock channel"
    override val sysNotifBlockTitleKwBtn = "Block title"
    override val sysNotifCustomRulesSection = "Custom Filters"
    override val sysNotifKeywordsTitle = "Title / text keywords"
    override val sysNotifKeywordHint = "Enter keyword to block (case-insensitive)..."
    override val sysNotifAddBtn = "Add"
    override val sysNotifChannelsTitle = "Blocked channels"
    override val sysNotifRemoveBtn = "Remove"
    override val sysNotifSystemAppsSection = "Block Entire System Apps"
    override val sysNotifSystemAppsSearchHint = "Search system apps or package names..."
    override val sysNotifRuleCountLabel = "rules"

    override val featCtsTitle = "Circle to Search (OriginCTS)"
    override val featCtsDesc = "All-in-one OriginCTS + MiCTS: native Circle to Search on OriginOS, bottom-bar hold, bottom-left corner diagonal swipe (international style), power-key Gemini, Live Translate unlock, and QS Tile."
    override val featCtsLsposedHint = "Requires LSPosed • Scopes: system, com.android.systemui, com.vivo.upslide, Google App"
    override val ctsEditorTitle = "Circle to Search"
    override val ctsGestureSection = "Gestures & Shortcuts"
    override val ctsGestureHoldTitle = "Bottom gesture bar / Home hold"
    override val ctsGestureHoldDesc = "Press and hold the center of the bottom gesture bar (or Home key) to trigger Circle to Search."
    override val ctsCornerSwipeTitle = "Bottom-left corner swipe up"
    override val ctsCornerSwipeDesc = "Swipe up or diagonally inward from the expanded bottom-left corner zone (automatically disables OriginOS's bottom-left Small Window gesture and replaces it with Circle to Search)."
    override val ctsPowerGeminiTitle = "Power hold → Gemini / Google Assistant"
    override val ctsPowerGeminiDesc = "Replaces Jovi Voice on power-button hold with Google Assistant / Gemini (requires Google as default assistant)."
    override val ctsDelayTitle = "Trigger delay"
    override val ctsDelayDesc = "Like MiCTS: increase delay (e.g. 200–400 ms) to let Quick Settings or transitions finish before capturing the screen."
    override val ctsGoogleSection = "Google App"
    override val ctsLiveTranslateTitle = "Unlock Live Translate"
    override val ctsLiveTranslateDesc = "Automatically unlocks Live Translate inside Circle to Search via DexKit (survives Google App updates)."
    override val ctsDeviceSpoofTitle = "Spoof Pixel 9 Pro XL (from MiCTS)"
    override val ctsDeviceSpoofDesc = "Spoofs Build.MODEL/MANUFACTURER to Pixel 9 Pro XL inside Google App if CTS is device-gated."
    override val ctsScopeSection = "LSPosed Scope Status"
    override val ctsScopeOk = "Enabled"
    override val ctsTestTriggerBtn = "Test Launch Circle to Search"
    override val ctsTriggeredToast = "Circle to Search request sent"
    override val ctsTriggerFailToast = "Not ready — enable system scope and reboot once"
    override val ctsDetailNote = "Enable all 4 scopes (system, com.android.systemui, com.vivo.upslide, com.google.android.googlequicksearchbox) in LSPosed, uninstall old OriginCTS & MiCTS to avoid hook conflicts, and reboot once. A \"Circle to Search\" Quick Settings tile is also included."
    override val ctsNeedRebootDialogMsg = "Circle to Search enables ContextualSearchManagerService during early SystemServer boot.\n\nAfter turning Feature #9 ON and ticking all 4 scopes in LSPosed (and removing old OriginCTS / MiCTS apps), reboot once for everything to activate."

    override val featFcmTitle = "FCMFix for OriginOS"
    override val featFcmDesc = "OriginOS-optimized FCM push fix: bypasses Vivo CN Auto-start & Firewall blocks, immediately unfreezes QuickFrozen apps on FCM delivery, optionally keeps notifications on recents swipe, and fixes GMS heartbeat/reconnect."
    override val featFcmLsposedHint = "Requires LSPosed • Scope: System Framework (system) + optional com.google.android.gms"
    override val fcmEditorTitle = "FCMFix for OriginOS"
    override val fcmOriginOsSection = "OriginOS Optimizations"
    override val fcmVivoBypassTitle = "Bypass Vivo Auto-start & Firewall"
    override val fcmVivoBypassDesc = "Exempts FCM broadcasts (c2dm / MESSAGING_EVENT) from Vivo's CN autostart filter and VivoBringupController."
    override val fcmUnfreezeTitle = "Auto-unfreeze frozen apps on FCM"
    override val fcmUnfreezeDesc = "Forces forceUnfreeze = true in FreezeStateHelperImpl whenever an FCM push arrives for a QuickFrozen allow-listed app."
    override val fcmKeepNotifTitle = "Keep notifications on Recents swipe"
    override val fcmKeepNotifDesc = "Prevents NotificationManagerService from clearing selected apps' notifications when swiped away from Recents."
    override val fcmAllowForceStopWakeTitle = "Allow FCM wake-up after Force Stop"
    override val fcmAllowForceStopWakeDesc = "Still kills the process and frees RAM on Force Stop, but keeps FLAG_STOPPED cleared for selected apps (e.g. Messenger, Zalo) so GMS still delivers messages and calls (OS 5 & 6)."
    override val fcmGmsSection = "GMS Connection & Heartbeat"
    override val fcmOptionalScopeMissing = "Not enabled (optional)"
    override val fcmGmsFixTitle = "GMS Reconnect & Heartbeat fix"
    override val fcmGmsFixDesc = "Locks Heartbeat / Reconnect timers inside com.google.android.gms and auto-broadcasts GCM_RECONNECT if overdue >60s."
    override val fcmHeartbeatTitle = "Heartbeat interval"
    override val fcmReconnectTitle = "Reconnect interval"
    override val fcmIntervalDefault = "GMS Default"
    override val fcmReconnectNowBtn = "Send FCM Reconnect Now"
    override val fcmReconnectSentToast = "Sent GCM_RECONNECT broadcast to GMS"
    override val fcmReconnectFailToast = "Not ready — System Framework scope is required"
    override val fcmAppsSection = "FCM Allow-List Apps"
    override val fcmSelectedSuffix = "selected"
    override val fcmSearchHint = "Search by app name or package..."
    override val fcmOnlyFcmAppsTitle = "Show FCM-capable apps only"
    override val fcmOnlyFcmAppsDesc = "Filters apps declaring c2dm / FirebaseMessaging components (selected apps always stay visible)."
    override val fcmLoadingApps = "Scanning installed FCM apps..."
    override val fcmNoAppsFound = "No matching apps found."
    override val fcmDetailNote = "After enabling #10 and rebooting once (also tick com.google.android.gms if you want GMS heartbeat/reconnect fixes), all app list and toggle changes apply live instantly. Uninstall the standalone FCMFix app to avoid duplicate hooks."
    override val fcmNeedRebootDialogMsg = "Enabling FCMFix for OriginOS the first time requires 1 reboot so system_server loads all OriginOS hooks.\n\nAfterward, adding/removing apps or toggling options applies immediately without rebooting."

    override val featClipTitle = "Clipboard Preview & Editor Overlay"
    override val featClipDesc = "Restores Android's native bottom-left floating clipboard preview when copying text or images (Global/Pixel style) with quick edit, share, and sensitive password masking."
    override val featClipLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val clipEditorTitle = "Clipboard Overlay"
    override val clipStateLabel = "Floating clipboard preview"
    override val clipDetailNote = "Re-enables Android 16's built-in SystemUI ClipboardListener (which Vivo gutted to a no-op on CN ROM). Zero accessibility services, zero battery overhead, and instant live toggle once loaded."

    override val featLauncherTitle = "Unlock 3rd-Party Launchers"
    override val featLauncherDesc = "Removes OriginOS CN's HomeRestriction lock so Nova, Lawnchair, Niagara, etc. stay set as your default launcher without being blocked or auto-reset to OriginOS Launcher."
    override val featLauncherLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val launcherEditorTitle = "Unlock 3rd-Party Launchers"
    override val launcherStateLabel = "Disable Home Restriction"
    override val launcherDetailNote = "Disables isHomeRestriction / getHomeRestrictionEnabled and stops goBackBbkHome from reverting back to com.bbk.launcher2 in VivoPmsImpl & VivoPmsDatabaseUtils — matching Global ROM behavior."

    override val featDomesticTitle = "Block V-Appstore Redirects & CN Prompts"
    override val featDomesticDesc = "Stops OriginOS CN from hijacking market:// links to Chinese V-Appstore, optionally routes them to Google Play Store, and suppresses repetitive ADB install confirmation dialogs."
    override val featDomesticLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val domesticEditorTitle = "Block CN Redirects & Prompts"
    override val domesticOptionsSection = "Domestic Suppression Options"
    override val domesticBlockAppStoreTitle = "Block V-Appstore redirect"
    override val domesticBlockAppStoreDesc = "Prevents VivoPmsImpl and VivoActivityStarterImpl from hijacking market:// links to com.bbk.appstore."
    override val domesticPreferPlayStoreTitle = "Route market:// to Google Play Store"
    override val domesticPreferPlayStoreDesc = "Directly targets Google Play (com.android.vending) when installed."
    override val domesticSkipAdbVerifyTitle = "Skip ADB install verification prompt"
    override val domesticSkipAdbVerifyDesc = "Returns false for isNeedVerifyAdbInstall to avoid confirmation popups during ADB installs."
    override val domesticSkipAppListWarnTitle = "Suppress app-list access warning dialog"
    override val domesticSkipAppListWarnDesc = "Skips repetitive VivoPmsDatabaseUtils GET_INSTALLED_APPS confirmation popups."
    override val domesticDetailNote = "All options run live inside system_server and take effect immediately once loaded after upgrading."

    override val featCallBannerTitle = "Compact Call Banner (Zalo / Messenger)"
    override val featCallBannerDesc = "Shows incoming VoIP/messaging calls (Zalo, Messenger, Telegram, WhatsApp, etc.) as a compact top heads-up banner while unlocked — matching Global ROM instead of forcing full-screen."
    override val featCallBannerLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val callBannerEditorTitle = "Compact Call Banner"
    override val callBannerStateLabel = "Compact banner when unlocked"
    override val callBannerOptionsSection = "Call App Coverage"
    override val callBannerAllAppsTitle = "Include all standard Android call apps"
    override val callBannerAllAppsDesc = "Covers Zalo, Messenger, Telegram, WhatsApp, Discord, and any app using CallStyle / CATEGORY_CALL (Alarms stay unaffected)."
    override val callBannerDetailNote = "When the screen is off or locked, incoming calls still display full-screen normally. For Zalo specifically, keep \"Display pop-up windows while running in background\" OFF in App Info so it uses Android's standard call notification path."

    override val featWbTitle = "Origin Workbench"
    override val featWbDesc = "Unlocks OriginOS's foldable-exclusive Origin Workbench multi-window mode on bar phones with calibrated portrait/landscape geometry, relaxed swipe-in gesture, optional Exit Workbench button, Switch Layout pill menu, fallback app picker, and desktop shortcut."
    override val featWbLsposedHint = "Requires LSPosed • Scopes: system, com.android.systemui, com.bbk.launcher2, com.vivo.upslide, com.android.settings"
    override val wbEditorTitle = "Origin Workbench"
    override val wbOptionsSection = "Display Options"
    override val wbShowExitBtnTitle = "Show \"Exit Workbench\" button"
    override val wbShowExitBtnDesc = "Keep the top-right Exit Workbench button visible (turn off for a cleaner screen — you can still exit from the top pill menu)."
    override val wbQuickActionsSection = "Quick Access"
    override val wbLaunchNowBtn = "Launch Origin Workbench Now"
    override val wbPinShortcutBtn = "Pin Desktop Shortcut"
    override val wbShortcutShortLabel = "Workbench"
    override val wbShortcutLongLabel = "Open Origin Workbench"
    override val wbLaunchSentToast = "Origin Workbench launch request sent"
    override val wbLaunchFailToast = "Not ready — enable system & systemui scopes and reboot once"
    override val wbPinRequestedToast = "Desktop shortcut pin requested"
    override val wbPinAlreadyToast = "Origin Workbench shortcut is already pinned"
    override val wbPinUnsupportedToast = "Current launcher does not support pinned shortcuts"
    override val wbDetailNote = "Requires OriginOS 6 (or a ROM that ships the vivomultitask engine — not supported on OriginOS 5 bar-phone ROMs where this module is absent).\n\nTick the scopes above in LSPosed, enable Feature #15, and reboot once (toggling #15 OFF also takes full effect after reboot without breaking layout mid-session). The Exit button option applies immediately on next open. Uninstall standalone FuckWB to avoid duplicate hooks."
    override val wbNeedRebootDialogMsg = "Origin Workbench sets multi-task flags (SUPPORT_VIVO_MULTI_TASK & FtFeature) during early boot in SystemServer and SystemUI.\n\nAfter turning #15 ON or OFF (and selecting the required scopes in LSPosed / removing standalone FuckWB), reboot once for full effect."

    override val featFlagSecureTitle = "Allow Screenshots & Recording (Disable FLAG_SECURE)"
    override val featFlagSecureDesc = "Removes FLAG_SECURE system-wide so screenshots, screen recordings, recents thumbnails, and screen casting work in protected apps (banking, incognito, secret chats, DRM) without black screens."
    override val featFlagSecureLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val flagSecureEditorTitle = "Disable FLAG_SECURE"
    override val flagSecureStateLabel = "Bypass screenshot restriction"
    override val flagSecureOptionsSection = "Detection Bypass"
    override val flagSecureBlockDetectTitle = "Block screenshot & recording detection"
    override val flagSecureBlockDetectDesc = "Suppresses Android 14+ screenshot listeners and Android 15+ screen recording callbacks so apps are not notified."
    override val flagSecureDetailNote = "Hooks WindowState.isSecureLocked(), DevicePolicyManager, SensitiveContentPackages, and ScreenCapture.CaptureArgs inside system_server (plus SystemUI / S-capture capture args). Once loaded, toggling applies immediately to windows."
    override val flagSecureLiveEffectDialogMsg = "Once system_server has loaded this hook (via Hot Reload or 1 reboot after upgrading), toggling ON/OFF takes effect immediately without force-stopping any app."

    override val featSilentRebootTitle = "Block Silent Auto-Reboot"
    override val featSilentRebootDesc = "Blocks Vivo RMS's silent overnight / 7-day periodic auto-reboot (reboot \"silent\") and optionally Android's 72h lockscreen inactivity reboot — protects temp-root sessions without affecting manual reboots."
    override val featSilentRebootLsposedHint = "Requires LSPosed • Scope: System Framework (system) + optional com.vivo.sps"
    override val silentRebootEditorTitle = "Block Silent Reboot"
    override val silentRebootStateLabel = "Block Silent Reboot"
    override val silentRebootOptionsSection = "Extra Protection"
    override val silentRebootBlockInactivityTitle = "Block 72h inactivity auto-reboot"
    override val silentRebootBlockInactivityDesc = "Also blocks Android's inactivity reboot if the device remains locked for 3 consecutive days."
    override val silentRebootDetailNote = "Two-layer protection: rejects silent/unattended reboot calls in PowerManagerService & ShutdownThread inside system_server, and spoofs persist.rms.disable_silent = true inside com.vivo.sps (when scoped) so NRMS-SilentRebootService never schedules silent reboots. Manual reboots, recovery, and bootloader remain unaffected."
    override val silentRebootLiveEffectDialogMsg = "The system_server guard applies live immediately when toggled ON without rebooting or needing root commands."

    override val featMultiFfTitle = "Multiple Floating Windows"
    override val featMultiFfDesc = "Allows opening 2–10 floating windows simultaneously without auto-minimizing (from Vivo Tool, works on both OriginOS 5 & 6), plus optional tablet-style Pad Freeform Bounds (from Mooga)."
    override val featMultiFfLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val multiFfEditorTitle = "Multiple Floating Windows"
    override val multiFfStateLabel = "Allow multiple floating windows"
    override val multiFfOptionsSection = "Floating Window Options"
    override val multiFfLimitTitle = "Simultaneous windows limit"
    override val multiFfLimitDesc = "Maximum number of floating windows visible at once (default: 2, max: 10)."
    override val multiFfPadBoundsTitle = "Pad-style default window bounds"
    override val multiFfPadBoundsDesc = "Temporarily enables tablet bounds when calculating default freeform window size for wider windows (from Mooga)."
    override val multiFfDetailNote = "Compatible with both OriginOS 5 (Android 15) and OriginOS 6 (Android 16). After system_server loads the hook (1 soft reboot after installing/upgrading), changing the limit slider or Pad Bounds applies live immediately. Remove Vivo Tool / Mooga if using the same hook to avoid conflicts."

    override val featPrivacyTitle = "Disable Vivo Telemetry & Anti-Fraud"
    override val featPrivacyDesc = "Disable or restore Vivo CN's Anti-Fraud components and background telemetry/logging packages directly via system_server — 100% pure LSPosed, zero root needed (from Mooga, works on OS 5 & 6)."
    override val featPrivacyLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val privacyEditorTitle = "Vivo Privacy & Telemetry"
    override val privacyStateLabel = "System component control"
    override val privacyAntiFraudSection = "Domestic Anti-Fraud"
    override val privacyAntiFraudTitle = "Disable Anti-Fraud components"
    override val privacyAntiFraudDesc = "Disables 6 Anti-Fraud services/providers inside iManager & Security Center"
    override val privacyTelemetrySection = "Vivo Background Telemetry & Logs"
    override val privacyLogSystemTitle = "Disable Vivo LogSystem"
    override val privacyLogSystemDesc = "com.bbk.iqoo.logsystem — system log collection"
    override val privacyFeedbackTitle = "Disable Vivo Feedback"
    override val privacyFeedbackDesc = "com.bbk.iqoo.feedback — diagnostic feedback reporting"
    override val privacyEpmTitle = "Disable Vivo EPM"
    override val privacyEpmDesc = "com.vivo.epm — exception & event telemetry"
    override val privacyAbeTitle = "Disable Vivo ABE"
    override val privacyAbeDesc = "com.vivo.abe — behavior & power analytics"
    override val privacyDeviceRegTitle = "Disable Vivo DeviceReg"
    override val privacyDeviceRegDesc = "com.vivo.devicereg — device registration service"
    override val privacyStateDisabled = "Disabled"
    override val privacyStateEnabled = "Active"
    override val privacyStateMissing = "Not installed"
    override val privacyRestoreAllBtn = "Restore All to Default"
    override val privacyNeedEnableToast = "Enable Feature #20 and grant system scope first"
    override val privacyDisabledToast = "System component disabled"
    override val privacyRestoredToast = "Component restored to default"
    override val privacyRestoredAllToast = "Restored all components to default"
    override val privacyDetailNote = "Runs purely via LSPosed using PackageManager inside system_server (no root/su shell commands). Disabled states persist across reboots; tap \"Restore All to Default\" anytime to revert."
    override val privacyLiveEffectDialogMsg = "Each switch calls PackageManager directly inside system_server to disable or restore components immediately with zero root and no reboot."

    override val featHeadsUpTitle = "Per-App Heads-Up Banner Blocker"
    override val featHeadsUpDesc = "Inspired by OriginOS 7: suppresses distracting drop-down Heads-Up banners for selected apps while keeping notifications intact in the Shade, Lockscreen, and Badges (OS 5 & 6)."
    override val featHeadsUpLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val headsUpEditorTitle = "Heads-Up Banner Blocker"
    override val headsUpStateLabel = "Block floating banners"
    override val headsUpOptionsSection = "Exceptions"
    override val headsUpAllowCallsTitle = "Still allow incoming calls & alarms"
    override val headsUpAllowCallsDesc = "Keeps incoming call (CallStyle / CATEGORY_CALL) and alarm banners visible even if the app is blocked."
    override val headsUpShowSystemTitle = "Show system apps"
    override val headsUpShowSystemDesc = "Include system packages in the app list below."
    override val headsUpAppsSection = "Blocked Heads-Up Apps"
    override val headsUpLoadingApps = "Loading installed apps..."
    override val headsUpDetailNote = "Works on both OriginOS 5 and OriginOS 6. Toggling apps takes effect live immediately without restarting SystemUI."

    override val tdEditorTitle = "TouchDot Customizer"
    override val tdPreviewSection = "Live Preview"
    override val tdPreviewHintStatic = "Touch or drag inside the box to preview"
    override val tdPreviewHintGif = "GIF animating — touch or drag to preview"
    override val tdSourceSection = "Image, GIF & Presets"
    override val tdPickMediaBtn = "Pick Image / GIF"
    override val tdPresetNeon = "Neon Ring"
    override val tdPresetOrb = "Glow Orb"
    override val tdPresetStar = "Star"
    override val tdPresetHeart = "Heart"
    override val tdPresetCrosshair = "Crosshair"
    override val tdColorLabel = "Color"
    override val tdTintTitle = "Tint Custom Image"
    override val tdTintDesc = "Apply selected color over the image/GIF"
    override val tdDisplaySection = "Display"
    override val tdSizeLabel = "Size"
    override val tdAlphaLabel = "Opacity"
    override val tdGifSpeedLabel = "GIF Frame Delay"
    override val tdReplaceAllTitle = "Replace Hover & Anchor Spots"
    override val tdReplaceAllDesc = "Also applies to TYPE_SPOT_HOVER and ANCHOR"
    override val tdImageEditSection = "Background Removal & Framing"
    override val tdCircleCropTitle = "Circle Crop"
    override val tdCircleCropDesc = "Clip image into a soft circle"
    override val tdZoomLabel = "Zoom"
    override val tdOffsetXLabel = "Horizontal Offset"
    override val tdOffsetYLabel = "Vertical Offset"
    override val tdResetCropBtn = "Reset Framing"
    override val tdRemoveBgTitle = "Smart Background Removal"
    override val tdRemoveBgDesc = "Automatically removes outer background around subject"
    override val tdBgToleranceLabel = "Removal Sensitivity"
    override val tdBgSeedsBtn = "Tap to Erase Enclosed Areas"
    override val tdBgSeedsDialogTitle = "Tap Enclosed Areas to Erase"
    override val tdBgSeedsDialogHint = "Tap directly on enclosed background pockets to remove them as well."
    override val tdBgClearSeeds = "Clear Points"
    override val tdBgUndoSeed = "Undo"
    override val tdPickFailedToast = "Failed to decode selected image/GIF"

    override val appearanceSection = "Miuix Appearance"
    override val themeModeTitle = "Color Mode"
    override val themeSystem = "Follow System"
    override val themeLight = "Light"
    override val themeDark = "Dark"
    override val monetTitle = "Monet Dynamic Color"
    override val monetDesc = "Match accent colors to system wallpaper"
    override val languageSection = "Language"
    override val languageTitle = "Display Language"
    override val languageSystem = "Follow System"
    override val languageVi = "Tiếng Việt"
    override val languageEn = "English"
    override val languageRu = "Русский"
    override val languageZh = "简体中文"
    override val aboutSection = "About"
    override val authorSection = "Author"
    override val authorLabel = "Author"
    override val telegramLabel = "Telegram"
    override val versionTitle = "Version"
    override val modularTitle = "Extensible Hub"
    override val modularDesc = "All future LSPosed hooks managed cleanly inside a single APK."

    override val badgeNew = "New"
    override val badgeFix = "Fix"
    override val fcmLowBatteryStandbyTitle = "Low-battery standby after push delivery"
    override val fcmLowBatteryStandbyDesc = "20s after an FCM push wakes an app, if it is not in the foreground, automatically move it to RARE standby and trim idle background processes to save battery while keeping FLAG_STOPPED = false for future pushes."
    override val fcmPlayIntegrityWarning = "Play Integrity (3/3 STRONG) protection: com.google.android.gms is excluded from default scope. FCMFix works 100% inside System Framework (system) without hooking GMS so Play Integrity stays intact."
    override val ctsOverlayOpacityTitle = "Live Translate Overlay Opacity"
    override val ctsOverlayOpacityDesc = "OriginCTS v0.10.6 sync: keeps Live Translate overlay crisp up to 100% opacity without touch-blocking issues or global settings root hacks."
    override val ctsAssistantRecoveryTitle = "Auto-recover Google Assistant / Gemini"
    override val ctsAssistantRecoveryDesc = "Automatically re-initializes Google's VoiceInteractionService if OriginOS kills or freezes :interactor."
    override val uiScaleTitle = "App UI Scale / DPI"
    override val uiScaleDesc = "Scales density inside OriginHooks only (does not change system display DPI)."
    override val uiScaleReset = "Reset"
    override val githubRepoLabel = "GitHub Repository"
    override val autoUpdateCheckTitle = "Auto-check for updates"
    override val autoUpdateCheckDesc = "Automatically check GitHub Releases when opening the app"
    override val updateCheckTitle = "Check for Updates"
    override val updateCheckDesc = "Check latest GitHub Releases (including Beta pre-releases)"
    override val updateChecking = "Checking GitHub releases..."
    override val updateCheckingShort = "Checking..."
    override val updateAvailablePrefix = "Update available:"
    override val updateBannerTapHint = "Tap to open release on GitHub"
    override val updateUpToDate = "You are on the latest version"
    override val updateCheckFailed = "Update check failed"
    override val updateDownloadBtn = "Download"
    override val creditsSection = "Credits & Acknowledgments"
    override val creditsIntro = "Special thanks to the open-source projects, modules, and authors ported or referenced in OriginHooks:"
    override val creditsList = "• OriginCTS (bonelag) — Circle to Search, Live Translate & Overlay Opacity\n• MiCTS — CTS launch & Pixel spoof\n• FCMFix — FCM push delivery hooks\n• FuckWB — Origin Workbench unlock\n• NeOrigin (nefanizzz) — Native SuperX Atomic Island & 3rd-party Music Island\n• Vivo Tool & Mooga — Multi-freeform, notification & privacy tools\n• Miuix (YuKongA), DexKit (LuckyPray), libxposed API 102"
    override val tempRootSection = "TempRoot"
    override val tempRootEntryTitle = "TempRoot Modules"
    override val tempRootEntryDesc = "Deploy helper modules into /data/adb/modules (requires su)"
    override val tempRootScreenTitle = "TempRoot Modules"
    override val tempRootTargetSection = "Deployment Target"
    override val tempRootTargetDirLabel = "Target directory"
    override val tempRootSuStatusLabel = "Root (su) status"
    override val tempRootSuGranted = "Root (su) granted"
    override val tempRootSuDenied = "Root (su) denied"
    override val tempRootSuUnchecked = "Not checked"
    override val tempRootCheckingBtn = "Requesting su..."
    override val tempRootRequestSuBtn = "Check / Request su Access"
    override val tempRootListSection = "Bundled Modules"
    override val tempRootPlaceholderTitle = "No module payloads bundled yet"
    override val tempRootPlaceholderDesc = "This slot is ready to deploy user-provided module packages into /data/adb/modules once you grant su permission."

    override val featStrongAuthTitle = "Customize Lockscreen 3-Day Password Timeout"
    override val featStrongAuthDesc = "Customize the 72h StrongAuth password timeout (1–365 days) or disable periodic password re-entry completely on OriginOS 5 & 6."
    override val featStrongAuthLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val strongAuthEditorTitle = "Password Timeout (StrongAuth)"
    override val strongAuthConfigSection = "StrongAuth Timeout Policy"
    override val strongAuthDisableTitle = "Disable 3-day timeout completely"
    override val strongAuthDisableDesc = "Suppresses the periodic 72-hour password prompt (fingerprint/biometrics keep working)."
    override val strongAuthDaysTitle = "Password re-entry interval"
    override val strongAuthDaysDesc = "Replaces the default 3-day StrongAuth interval with your chosen number of days."
    override val strongAuthDaysUnit = "days"
    override val strongAuthBioIdleTitle = "Relax non-strong biometric idle timeout"
    override val strongAuthBioIdleDesc = "Extends or disables convenience/face biometric idle expiration."
    override val strongAuthDetailNote = "Supports both OriginOS 5 & 6 (hooks VivoLockSettingsStrongAuthImpl & LockSettingsStrongAuth).\n\nNote: After a full COLD REBOOT, Android FBE hardware encryption always requires your PIN/password once to decrypt storage. This feature covers the 3-day timeout and Soft Reboots."
    override val strongAuthWarnTitle = "Important Warning — Use At Your Own Risk"
    override val strongAuthWarnBody = "This feature is ONLY for users with strong memory or who have safely backed up their lockscreen PIN/password.\n\nIf you disable or extend the password timeout and FORGET your password before a reboot, you will NOT be able to decrypt your device and will have to factory reset.\n\nBy enabling this feature, you accept full responsibility if you forget your password."
    override val strongAuthWarnCheckbox = "I have read and agree to take full responsibility"
    override val strongAuthWarnOk = "OK"

    override val featForceFreeformTitle = "Force Small Window for All Apps & Games"
    override val featForceFreeformDesc = "Unlocks Vivo Freeform / Small Window for unsupported apps and high-load games on OriginOS 5 & 6."
    override val featForceFreeformLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val forceFreeformEditorTitle = "Force Small Window"
    override val forceFreeformModeSection = "Target Scope"
    override val forceFreeformAllTitle = "Unlock all apps & games"
    override val forceFreeformAllDesc = "Allows every app and game (except Launcher/SystemUI) to open in Small Window mode."
    override val forceFreeformAppsTitle = "Pick specific apps / games"
    override val forceFreeformDetailNote = "Hooks VivoFreeformActivityManager & VivoFreeformMultiWindowConfig on both OriginOS 5 & 6. Turn off \"Unlock all\" to pick individual apps or games."

    override val featRecentsStealthTitle = "Hide from Recents & Protect from Kill All"
    override val featRecentsStealthDesc = "Hides selected apps from Recents while keeping them running alive, and protects them from Recents Clear All / Kill All on OriginOS 5 & 6."
    override val featRecentsStealthLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val recentsStealthEditorTitle = "Recents Stealth & Keep-Alive"
    override val recentsStealthConfigSection = "Apps & Protection"
    override val recentsStealthAppsTitle = "Hidden & protected apps"
    override val recentsStealthProtectTitle = "Protect from Kill All / Clear All"
    override val recentsStealthProtectDesc = "Blocks Launcher, Recents, and RAM cleaners from killing listed apps (manual Force Stop from Settings still works)."
    override val recentsStealthDetailNote = "Hooks RecentTasks, ActivityTaskManagerService, and ActivityManagerService on both OriginOS 5 & 6. Selected apps vanish from Recents cards while staying alive."

    override val featIslandAllAppsTitle = "Atomic Island for All Apps"
    override val featIslandAllAppsDesc = "Displays notifications from selected apps (or all user apps) as native Atomic Island capsules on OriginOS 5 & 6."
    override val featIslandAllAppsLsposedHint = "Requires LSPosed • Scopes: com.android.systemui, com.vivo.systemuiplugin & com.vivo.musicwidgetmix"
    override val islandEditorTitle = "Atomic Island All Apps"
    override val islandConfigSection = "Atomic Island Settings"
    override val islandAllModeTitle = "Enable for all user apps"
    override val islandAllModeDesc = "Shows notifications, downloads & media players from all user apps on Atomic Island (turn off to pick specific apps)."
    override val islandAppsTitle = "Select Island apps"
    override val islandMusicTitle = "Unlock 3rd-party Music Players on Island"
    override val islandMusicDesc = "Enables Spotify, YouTube Music, Apple Music, SoundCloud, Zing MP3, etc. on the native Music Island (requires com.vivo.musicwidgetmix scope)."
    override val islandLiveEventsTitle = "Download ring, VoIP calls & timers"
    override val islandLiveEventsDesc = "Shows native circular download progress, VoIP call audio wave, and live timer capsules on Atomic Island."
    override val islandOtpTitle = "Smart 1-Tap OTP on Atomic Island"
    override val islandOtpDesc = "Automatically detects OTP codes from SMS, banking, chat & email notifications and shows them on the Island — tap once to copy instantly."
    override val islandSpringSection = "Island Spring Physics (No Blur)"
    override val islandOs7SpringTitle = "OriginOS 7-style Spring Animations"
    override val islandOs7SpringDesc = "Backports OriginOS 7 kinetic appear, collapse, card-bloom & width-morph spring physics to OS 5 & 6 — strictly NO GPU blur to keep the phone cool."
    override val islandSpringPresetOs7 = "OriginOS 7"
    override val islandSpringPresetSnappy = "Snappy"
    override val islandSpringPresetElastic = "Elastic"
    override val islandDurationTitle = "Capsule display duration"
    override val islandDetailNote = "Injects native SuperX bundles (notification.superx.island) before PluginNotificationListenerImpl & SuperXCapsuleDataController on both OriginOS 5 & 6, and unlocks com.vivo.musicwidgetmix whitelists via DexKit. Enable all 3 scopes in LSPosed and tap Force Stop below."

    override val featUniversalBadgeTitle = "Accurate App Icon Badges (All Apps)"
    override val featUniversalBadgeDesc = "Syncs exact active notification counts to BBKLauncher2 app icon badges for all apps (fixes badges stuck at 1 or missing, even with vivo.abe disabled)."
    override val featUniversalBadgeLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val badgeEditorTitle = "App Icon Badges"
    override val badgeConfigSection = "Badge Sync Settings"
    override val badgeAllAppsTitle = "Fix badges for all apps"
    override val badgeAllAppsDesc = "Computes exact live notification counts and pushes them directly to BBKLauncher2."
    override val badgeAppsTitle = "Select specific apps"
    override val badgeDetailNote = "Runs purely inside system_server on both OriginOS 5 & 6: observes NotificationManagerService and broadcasts abe.action.CHANGE_APPLICATION_NOTIFICATION_NUM directly to com.bbk.launcher2."

    override val featChatBubblesTitle = "Chat Bubbles Control"
    override val featChatBubblesDesc = "Enable, disable, or allow Chat Bubbles per app; prevents dismissed bubbles from auto-reopening and fixes missing Heads-Up banners & status bar icons (OS 5 & 6)."
    override val featChatBubblesLsposedHint = "Requires LSPosed • Scopes: System Framework (system) & com.android.systemui"
    override val bubbleEditorTitle = "Chat Bubbles"
    override val bubbleModeSection = "Chat Bubbles Mode"
    override val bubbleModeOffTitle = "Disable Chat Bubbles completely"
    override val bubbleModeOffDesc = "Turns off notification_bubbles and strips FLAG_BUBBLE globally. Completely fixes phantom bubbles, missing Heads-Up, and missing status bar icons."
    override val bubbleModeOnTitle = "Enable Chat Bubbles (all apps)"
    override val bubbleModeOnDesc = "Unlocks the hidden AOSP Chat Bubbles toggle on OriginOS CN so the notification bubble button works reliably."
    override val bubbleModePerAppTitle = "Allow only selected apps"
    override val bubbleModePerAppDesc = "Only selected apps can show chat bubbles; all other apps are blocked."
    override val bubbleAppsTitle = "Select bubble-enabled apps"
    override val bubbleFixSection = "Anti-Phantom Bubble & Notification Fixes"
    override val bubbleNoAutoPopupTitle = "Prevent auto-reopening dismissed bubbles"
    override val bubbleNoAutoPopupDesc = "New messages will NOT auto-pop a bubble after you dismissed it (the manual bubble button in the notification shade still works)."
    override val bubbleKeepHunIconTitle = "Keep Heads-Up & Status Bar icons"
    override val bubbleKeepHunIconDesc = "Strips FLAG_SUPPRESS_NOTIFICATION so Heads-Up banners and status bar notification icons are never unexpectedly hidden."
    override val bubbleDetailNote = "On OriginOS CN, tapping a notification's bubble button once permanently enables bubbles for that conversation in PreferencesHelper and attaches FLAG_BUBBLE to future messages — causing bubbles to reappear after dismissal and SystemUI to suppress Heads-Up and status bar icons. Syncs Settings.Secure notification_bubbles live and hooks BubbleExtractor & SystemUI on both OriginOS 5 & 6."

    override val backupRestoreSection = "Backup & Restore"
    override val backupExportTitle = "Backup configuration"
    override val backupExportDesc = "Export all feature switches, custom app lists, and UI settings to a JSON file."
    override val backupExportBtn = "Export"
    override val backupImportTitle = "Restore from backup"
    override val backupImportDesc = "Import settings from a saved JSON backup and sync immediately to LSPosed."
    override val backupImportBtn = "Import"
    override val backupExportSuccessPrefix = "Backup saved"
    override val backupExportFailPrefix = "Backup failed"
    override val backupInvalidFileToast = "Invalid OriginHooks backup file"
    override val backupConfirmTitle = "Confirm Restore"
    override val backupConfirmBodyPrefix = "Restoring will overwrite your current configuration with this backup:"
    override val backupConfirmBtn = "Restore Now"
    override val backupRestoreSuccessPrefix = "Configuration restored"
    override val backupRestoreLocalOnlyNote = "(LSPosed inactive, saved locally)"
    override val backupRestoreFailPrefix = "Restore failed"
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { VietnameseStrings }
