package com.originhooks.app.ui

import androidx.compose.runtime.staticCompositionLocalOf

interface AppStrings {
    val appName: String
    val tabHome: String
    val tabFeatures: String
    val tabSettings: String
    val tabExtras: String
    val extrasHooksSection: String
    val extrasKsuHideTitle: String
    val extrasKsuHideSubtitle: String
    val extrasKsuHideDesc: String
    val extrasKsuHideNote: String
    val extrasKsuHideToggleTitle: String
    val extrasKsuHideToggleDesc: String
    val extrasKsuHideDetectedSection: String
    val extrasKsuHideNoManagerFound: String
    val extrasKsuHideScopeGranted: String
    val extrasKsuHideScopeMissing: String
    val extrasKsuHideForceStopBtn: String
    val extrasKsuHideForceStopDone: String
    val extrasKsuHideWarningTitle: String
    val extrasKsuHideWarningBody: String
    val extrasAppsSection: String
    val extrasModulesSection: String
    val extrasPurposeSection: String
    val extrasDownloadSection: String
    val extrasGithubLinkLabel: String
    val extrasDownloadBtn: String
    val extrasDownloadingBtn: String
    val extrasOpenBrowserBtn: String
    val extrasDownloadSuccess: String
    val extrasDownloadFailed: String
    val extrasApkBadge: String
    val extrasModuleBadge: String
    val extrasGameCubeTitle: String
    val extrasGameCubeSubtitle: String
    val extrasGameCubeDesc: String
    val extrasGameCubeNote: String
    val extrasAboutPhoneTitle: String
    val extrasAboutPhoneSubtitle: String
    val extrasAboutPhoneDesc: String
    val extrasAboutPhoneNote: String
    val extrasUpdateSection: String
    val extrasInstalledVerLabel: String
    val extrasLatestVerLabel: String
    val extrasNotInstalledLabel: String
    val extrasCheckUpdateBtn: String
    val extrasCheckingUpdateBtn: String
    val extrasUpdateAvailableLabel: String
    val extrasUpToDateLabel: String
    val extrasUpdateCheckFailed: String
    val extrasDownloadLatestBtn: String
    val extrasCompanionApkLabel: String
    val extrasDownloadCompanionApkBtn: String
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
    val featurePreviewBtn: String
    val featurePreviewHint: String
    val featurePreviewLoading: String
    val featurePreviewEmptyTitle: String
    val featurePreviewEmptyDesc: String
    val featurePreviewScreenshot: String
    val featurePreviewVideo: String
    val featurePreviewNoScreenshot: String
    val featurePreviewVideoError: String
    val featurePreviewImageError: String
    val featurePreviewAutoCaption: String
    val futureExtensibleNote: String
    val filterAll: String
    val filterEnabled: String
    val catDevTest: String get() = "Dev Test"
    val devTestOk: String get() = "OK"
    val devTestFail: String get() = "Broken"
    val devTestUntested: String get() = "Untested"
    val devTestAll: String get() = "All"
    val devTestNote: String get() = "Note"
    val devTestNoteTitle: String get() = "Dev Test Note"
    val devTestNoteHint: String get() = "Describe what failed or works (optional)..."
    val devTestClearNote: String get() = "Clear"
    val devTestSave: String get() = "Save"
    val devTestCopyReport: String get() = "Copy Report"
    val devTestCopiedToast: String get() = "Copied & exported Dev Test report"
    val devTestSavedPathHint: String get() = "Auto-saved"
    val catUiEffects: String
    val catStatusBar: String
    val catIsland: String
    val catLauncher: String get() = "Home Screen"
    val catSystemNetwork: String
    val catCnRestrictions: String
    val catGesturesAi: String
    val catCharging: String
    val featureSearchHint: String
    val featureSearchBtnDesc: String
    val featureNoMatch: String
    val featureOpenSettings: String get() = "Open settings"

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
    val sysUiRestartCooldownFmt: String get() = "Wait %ds before restarting System UI again to avoid LSPosed Safe Mode."
    val actionForceStopFallbackToast: String
    val actionLiveEffectBtn: String
    val actionLiveEffectDialogTitle: String
    val bgNetLiveEffectDialogMsg: String
    val actionNeedRebootBtn: String
    val actionSoftRebootSubLabel: String
    val actionNeedRebootDialogTitle: String
    val actionSoftRebootJokeMsg: String
    val cnGmsNeedRebootDialogMsg: String
    val homePendingApplyTitle: String get() = "Changes waiting to apply"
    val homePendingApplySubtitleFmt: String get() = "%d feature(s) changed — apply to take effect"
    val homePendingApplyRestartFmt: String get() = "Restart %s"
    val homePendingApplyReboot: String get() = "Device reboot required"
    val homePendingApplyRestartAction: String get() = "Restart"
    val homePendingApplyRebootAction: String get() = "How to reboot"
    val homePendingApplyDismiss: String get() = "Dismiss"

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
    val featWbOs6Restriction: String get() = "Requires OriginOS 6+"
    val wbEditorTitle: String
    val wbOptionsSection: String
    val wbShowExitBtnTitle: String
    val wbShowExitBtnDesc: String
    val wbKeepSideAppsTitle: String
    val wbKeepSideAppsDesc: String
    val wbFilterSection: String get() = "App Filter"
    val wbFilterModeTitle: String get() = "Activation Scope"
    val wbFilterModeAll: String get() = "All Apps"
    val wbFilterModeBlacklist: String get() = "Blacklist"
    val wbFilterModeWhitelist: String get() = "Whitelist"
    val wbFilterAllDesc: String get() = "Workbench can be triggered from any app (default)."
    val wbFilterBlacklistDesc: String get() = "Blocks Workbench corner gesture and entry inside selected apps (e.g. games). Applies live without reboot."
    val wbFilterWhitelistDesc: String get() = "Only allows Workbench inside selected apps. Direct Home shortcut / Launch Now button still works. Applies live without reboot."
    val wbFilterBlacklistEntryTitle: String get() = "Excluded Apps (Blacklist)"
    val wbFilterBlacklistEntryDesc: String get() = "Select games or apps where Workbench must never activate"
    val wbFilterWhitelistEntryTitle: String get() = "Allowed Apps (Whitelist)"
    val wbFilterWhitelistEntryDesc: String get() = "Select apps where Workbench is allowed to activate"
    val wbFilterSelectedCountFmt: String get() = "%d selected"
    val wbFilterNoneSelected: String get() = "None"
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
    val multiFfMiniGridTitle: String
    val multiFfMiniGridDesc: String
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
    val badgeUnstable: String
    val fcmLowBatteryStandbyTitle: String
    val fcmLowBatteryStandbyDesc: String
    val fcmPlayIntegrityWarning: String
    val ctsOverlayOpacityTitle: String
    val ctsOverlayOpacityDesc: String
    val ctsAssistantRecoveryTitle: String
    val ctsAssistantRecoveryDesc: String
    val ctsVoiceMatchUnlockTitle: String
    val ctsVoiceMatchUnlockDesc: String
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
    val tempRootManagerLabel: String
    val tempRootManagerUnknown: String
    val tempRootManagerFallback: String
    val tempRootInstalledBadge: String
    val tempRootDeployBtn: String
    val tempRootDeployingBtn: String
    val tempRootExportBtn: String
    val tempRootExportingBtn: String
    val tempRootDeploySuccess: String
    val tempRootDeployFailed: String
    val tempRootExportSuccess: String
    val tempRootExportFailed: String
    val tempRootLogSection: String
    val tempRootClearLogBtn: String
    val tempRootModVrKillerTitle: String
    val tempRootModVrKillerDesc: String
    val tempRootModVrKillerNote: String
    val tempRootModV4aTitle: String
    val tempRootModV4aDesc: String
    val tempRootModV4aNote: String
    val tempRootModV4aHidlTitle: String
    val tempRootModV4aHidlDesc: String
    val tempRootModV4aHidlNote: String
    val tempRootModChargeBoostTitle: String
    val tempRootModChargeBoostDesc: String
    val tempRootModChargeBoostNote: String
    val tempRootModChargeBoostV2425Title: String
        get() = "iQOO Neo 10 Charge Boost (V2425A)"
    val tempRootModChargeBoostV2425Desc: String
        get() = "Safe fast-charging boost for iQOO Neo 10 (V2425A / Snapdragon 8 Gen 3 / dual-cell 120W): tunes USER_IBAT via pmic-votable while keeping all DCHG_FCC hardware protections, 11500mA device-tree cap, and dual thermal guards (board 45–52°C, battery 40.5–43.5°C)."
    val tempRootModChargeBoostV2425Note: String
        get() = "V2425A / PD2425 only • skip_mount TempRoot Safe • VI / EN WebUI"
    val tempRootModChargeBoostV2352Title: String
        get() = "iQOO Z9 Turbo Charge Boost (V2352A · 80W)"
    val tempRootModChargeBoostV2352Desc: String
        get() = "Dedicated Turbo 80W fast-charge boost for iQOO Z9 Turbo (V2352A / Snapdragon 8s Gen 3) by @huyzxr: 14100 mA DT / 17500 mA OC DCHG_FCC channel, 3 battery thermal profiles (43°C / 49.5°C / 51°C), 1-tap Turbo 80W preset, iOS 18 Liquid Glass 4-language WebUI with HD 3D live screen mirror."
    val tempRootModChargeBoostV2352Note: String
        get() = "V2352A / PD2352 only • Author: @huyzxr • skip_mount TempRoot Safe • EN / VI / RU / ZH WebUI"
    val tempRootModSmartThermalMonsterTitle: String
    val tempRootModSmartThermalMonsterDesc: String
    val tempRootModSmartThermalMonsterNote: String
    val tempRootModThermalTitle: String
    val tempRootModThermalDesc: String
    val tempRootModThermalNote: String
    val tempRootModAntiMagicaTitle: String
    val tempRootModAntiMagicaDesc: String
    val tempRootModAntiMagicaNote: String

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
    val islandSpringSpeedTitle: String
    val islandSpringBounceTitle: String
    val islandGestureSection: String
    val islandSwipeSwitchTitle: String
    val islandSwipeSwitchDesc: String
    val islandTapSideSwitchTitle: String
    val islandTapSideSwitchDesc: String
    val islandSwipeSensitivityTitle: String
    val islandSwipeSensitivityDesc: String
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

    // Feature #27 Multi-App Concurrent Audio Playback
    val featMultiAudioTitle: String
    val featMultiAudioDesc: String
    val featMultiAudioLsposedHint: String
    val multiAudioEditorTitle: String
    val multiAudioConfigSection: String
    val multiAudioAllAppsTitle: String
    val multiAudioAllAppsDesc: String
    val multiAudioAppsTitle: String
    val multiAudioPauseCallTitle: String
    val multiAudioPauseCallDesc: String
    val multiAudioNoDuckTitle: String
    val multiAudioNoDuckDesc: String
    val multiAudioDetailNote: String

    // Feature #28 Keep Notifications on Lockscreen
    val featKeepLockNotifTitle: String
    val featKeepLockNotifDesc: String
    val featKeepLockNotifLsposedHint: String
    val keepLockNotifEditorTitle: String
    val keepLockNotifConfigSection: String
    val keepLockNotifFoldBubbleTitle: String
    val keepLockNotifFoldBubbleDesc: String
    val keepLockNotifDetailNote: String

    // Feature #29 Custom Status Bar (2-line & Height Expansion)
    val featCustomSbTitle: String
    val featCustomSbDesc: String
    val featCustomSbLsposedHint: String
    val sbEditorTitle: String
    val sbPreviewSection: String
    val sbStateLabel: String
    val sbLayoutSection: String
    val sbExtraHeightTitle: String
    val sbExtraHeightDesc: String
    val sbShowSecondsTitle: String
    val sbShowSecondsDesc: String
    val sbClockSizeTitle: String
    val sbRightIconSizeTitle: String
    val sbDecimalBatteryTitle: String
    val sbDecimalBatteryDesc: String
    val sbLandscapeAdaptTitle: String
    val sbLandscapeAdaptDesc: String
    val sbLandscapeHeightTitle: String
    val sbLandscapeHeightDesc: String
    val sbBatteryUnitTitle: String
    val sbBatteryUnitDesc: String
    val sbBatteryUnitW: String
    val sbBatteryUnitMa: String
    val sbBatteryRefreshTitle: String
    val sbBatteryRefreshDesc: String
    val sbSubSizeTitle: String
    val sbFontWeightTitle: String
    val sbTabLeft: String
    val sbTabRight: String
    val sbTabLockLeft: String
    val sbLockLeftSection: String
    val sbColorTitle: String
    val sbColorAuto: String
    val sbColorHexHint: String
    val sbColorPickerBtn: String
    val sbColorPickerTitle: String
    val sbColorOpacityLabel: String
    val sbRgbAuto: String
    val sbRgbCustom: String
    val sbRgbCustomHint: String
    val sbRgbAddColorBtn: String
    val sbRgbSpeedTitle: String
    val sbRgbClockTitle: String
    val sbRgbClockDesc: String
    val sbOffsetYTitle: String
    val sbOffsetXTitle: String
    val sbOffsetSection: String
    val sbOffsetDesc: String
    val sbLeftOffsetYTitle: String
    val sbLeftOffsetXTitle: String
    val sbRightOffsetYTitle: String
    val sbRightOffsetXTitle: String
    val sbOffsetResetBtn: String
    val sbCustomTextSection: String
    val sbCustomTextDesc: String
    val sbCustomTextHint: String
    val sbSaveBtn: String
    val sbLeftSection: String
    val sbRightSection: String
    val sbOptNone: String
    val sbOptSolar: String
    val sbOptLunar: String
    val sbOptSolarLunar: String
    val sbOptCustom: String
    val sbOptBattery: String
    val sbBatteryItemsHint: String
    val sbBatteryItemTemp: String
    val sbBatteryItemPower: String
    val sbBatteryItemFps: String
    val sbFpsRefreshTitle: String
    val sbMarqueeSection: String
    val sbMarqueeEnableTitle: String
    val sbMarqueeEnableDesc: String
    val sbMarqueeTextTitle: String
    val sbMarqueeTextHint: String
    val sbMarqueeTextPlaceholder: String
    val sbMarqueeDirectionTitle: String
    val sbMarqueeDirRtl: String
    val sbMarqueeDirLtr: String
    val sbMarqueeSpeedTitle: String
    val sbMarqueeOffsetYTitle: String
    val sbDetailNote: String

    // Feature #30 Camera Flash Notification (All / Selected Apps)
    val featFlashNotifTitle: String
    val featFlashNotifDesc: String
    val featFlashNotifLsposedHint: String
    val flashNotifEditorTitle: String
    val flashNotifConfigSection: String
    val flashNotifAllAppsTitle: String
    val flashNotifAllAppsDesc: String
    val flashNotifAppsTitle: String
    val flashNotifScreenOffTitle: String
    val flashNotifScreenOffDesc: String
    val flashNotifDndTitle: String
    val flashNotifDndDesc: String
    val flashNotifCountTitle: String
    val flashNotifCountUnit: String
    val flashNotifSpeedTitle: String
    val flashNotifTestBtn: String
    val flashNotifTestSent: String
    val flashNotifTestNoScope: String
    val flashNotifTestSystemBtn: String
    val flashNotifTestSystemCountdownBtn: String
    val flashNotifTestSystemScheduled: String
    val flashNotifTestSystemSent: String
    val flashNotifTestSystemPermDenied: String
    val flashNotifTestSystemNotifTitle: String
    val flashNotifTestSystemNotifBody: String
    val flashNotifDetailNote: String

    val featRogHudTitle: String
    val featRogHudDesc: String
    val featRogHudLsposedHint: String
    val rogHudEditorTitle: String
    val rogHudForceStopBtn: String
    val rogHudBehaviorSection: String
    val rogHudSidebarBtnTitle: String
    val rogHudSidebarBtnDesc: String
    val rogHudAutoShowTitle: String
    val rogHudAutoShowDesc: String
    val rogHudTouchThroughTitle: String
    val rogHudTouchThroughDesc: String
    val rogHudAppearanceSection: String
    val rogHudStyleTitle: String
    val rogHudStyleCompact: String
    val rogHudStyleDetailed: String
    val rogHudStyleGraph: String
    val rogHudThemeTitle: String
    val rogHudThemeRed: String
    val rogHudThemeGreen: String
    val rogHudThemeBlue: String
    val rogHudThemeMinimal: String
    val rogHudThemeRgb: String
    val rogHudOpacityTitle: String
    val rogHudScaleTitle: String
    val rogHudRefreshTitle: String
    val rogHudMetricsSection: String
    val rogHudMetricTime: String
    val rogHudMetricFps: String
    val rogHudMetricCpu: String
    val rogHudMetricCpuFreq: String
    val rogHudMetricGpu: String
    val rogHudMetricGpuFreq: String
    val rogHudMetricTemp: String
    val rogHudMetricCpuTemp: String
    val rogHudMetricBat: String
    val rogHudMetricPower: String
    val rogHudMetricRam: String
    val rogHudDetailNote: String

    // Feature #31 Auto Direct-Drive / Bypass Charging
    val featBypassTitle: String
    val featBypassDesc: String
    val featBypassLsposedHint: String
    val bypassEditorTitle: String
    val bypassNodeStatusLabel: String
    val bypassNodeReady: String
    val bypassNodePartial: String
    val bypassNodeFailed: String
    val bypassNodeUnsupported: String
    val bypassNodeUnchecked: String
    val bypassGrantBtn: String
    val bypassGrantingBtn: String
    val bypassGrantSuccess: String
    val bypassGrantFailed: String
    val bypassConfigSection: String
    val bypassTargetTitle: String
    val bypassTargetDesc: String
    val bypassResumeTitle: String
    val bypassResumeDesc: String
    val bypassModeTitle: String
    val bypassModeDirectDriveTitle: String
    val bypassModeDirectDriveDesc: String
    val bypassModeInputSuspendTitle: String
    val bypassModeInputSuspendDesc: String
    val bypassModeNormalTitle: String
    val bypassModeNormalDesc: String
    val bypassModeDefaultSection: String
    val bypassScheduleSection: String
    val bypassScheduleToggleTitle: String
    val bypassScheduleToggleDesc: String
    val bypassScheduleWindowLabel: String
    val bypassScheduleStartLabel: String
    val bypassScheduleEndLabel: String
    val bypassScheduleTargetTitle: String
    val bypassScheduleModeTitle: String
    val bypassScheduleActiveNow: String
    val bypassScheduleInactiveNow: String
    val bypassScheduleOvernightTag: String
    val bypassScheduleAddRuleBtn: String
    val bypassScheduleEditRuleTitle: String
    val bypassScheduleNewRuleTitle: String
    val bypassScheduleEmptyHint: String
    val bypassScheduleDeleteBtn: String
    val bypassScheduleSaveBtn: String
    val bypassScheduleCancelBtn: String
    val bypassModeShortDirect: String
    val bypassModeShortSuspend: String
    val bypassModeShortNormal: String
    val bypassNormalFullTitle: String
    val bypassNormalFullKeep: String
    val bypassNormalFullDirect: String
    val bypassNormalFullSuspend: String
    val bypassScheduleTapTimeHint: String
    val bypassScheduleResumeShort: String
    val bypassScheduleOverlapWarn: String
    val bypassScheduleSameTimeError: String
    val bypassLinkNativeTitle: String
    val bypassLinkNativeDesc: String
    val bypassLinkNativeTargetTitle: String
    val bypassLinkNativeTargetDesc: String
    val bypassLinkNativeModeImmediateTitle: String
    val bypassLinkNativeModeImmediateDesc: String
    val bypassLinkNativeModeThresholdTitle: String
    val bypassLinkNativeModeThresholdDesc: String
    val bypassDetailNote: String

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

    // Feature #34: Keep Accessibility Permanently Enabled
    val featKeepA11yTitle: String
    val featKeepA11yDesc: String
    val featKeepA11yLsposedHint: String
    val keepA11yEditorTitle: String
    val keepA11yAllTitle: String
    val keepA11yAllDesc: String
    val keepA11yAppsTitle: String
    val keepA11yRebindTitle: String
    val keepA11yRebindDesc: String
    val keepA11yDetailNote: String

    // Feature #35: Disable HDR / Ultra HDR / XDR Brightness Boost
    val featDisableHdrBoostTitle: String
    val featDisableHdrBoostDesc: String
    val featDisableHdrBoostLsposedHint: String

    // Feature #36: Randomize Lockscreen PIN Keypad
    val featRandomPinTitle: String
    val featRandomPinDesc: String
    val featRandomPinLsposedHint: String
    val randomPinEditorTitle: String
    val randomPinConfigSection: String
    val randomPinShuffleOnWrongTitle: String
    val randomPinShuffleOnWrongDesc: String
    val randomPinAutoShuffleTitle: String
    val randomPinAutoShuffleDesc: String
    val randomPinAutoShuffleIntervalTitle: String
    val randomPinAutoShuffleIntervalDesc: String
    val randomPinNote: String

    // Feature #37: Status Bar Double-Tap Gestures (Left / Right)
    val featSbDtTitle: String
    val featSbDtDesc: String
    val featSbDtLsposedHint: String
    val sbDtEditorTitle: String
    val sbDtLeftSection: String
    val sbDtRightSection: String
    val sbDtActionNone: String
    val sbDtActionSleep: String
    val sbDtActionScreenshot: String
    val sbDtActionScreenRecord: String
    val sbDtActionFlashlight: String
    val sbDtActionLaunchActivity: String
    val sbDtTargetLabel: String
    val sbDtTargetNotSet: String
    val sbDtPickTargetBtn: String
    val sbDtPickAppTitle: String
    val sbDtSearchHint: String
    val sbDtLaunchDefaultApp: String
    val sbDtLoadingApps: String
    val sbDtHapticTitle: String
    val sbDtHapticDesc: String
    val sbDtNote: String

    // Feature #38: Clean Stock PackageInstaller
    val featPkgInstTitle: String
    val featPkgInstDesc: String
    val featPkgInstLsposedHint: String
    val pkgInstEditorTitle: String
    val pkgInstConfigSection: String
    val pkgInstUseAospTitle: String
    val pkgInstUseAospDesc: String
    val pkgInstBlockGuardTitle: String
    val pkgInstBlockGuardDesc: String
    val pkgInstNote: String

    // Diagnostics & Debug Report (Settings)
    val diagSectionTitle: String
    val diagEntryTitle: String
    val diagEntryDesc: String
    val diagEntryBtn: String
    val diagScreenTitle: String
    val diagReadyTitle: String
    val diagReadyDesc: String
    val diagScanningTitle: String
    val diagSummaryAllGood: String
    val diagSummaryHasWarnings: String
    val diagSummaryHasErrors: String
    val diagStatusPass: String
    val diagStatusWarn: String
    val diagStatusIdle: String
    val diagStatusFail: String
    val diagStatusOff: String
    val diagIncludeRootTitle: String
    val diagIncludeRootDesc: String
    val diagRunBtn: String
    val diagRerunBtn: String
    val diagRunningBtn: String
    val diagEnvSection: String
    val diagCheckLsposedTitle: String
    val diagCheckLsposedInactive: String
    val diagCheckPrefsSyncTitle: String
    val diagCheckPrefsNoService: String
    val diagCheckPrefsSynced: String
    val diagCheckPrefsMismatchPrefix: String
    val diagCheckProbeTitle: String
    val diagCheckProbeCoreMissing: String
    val diagCheckProbeRespondedUnit: String
    val diagCheckProbeNone: String
    val diagCheckRootLogsTitle: String
    val diagCheckRootDenied: String
    val diagFeaturesSection: String
    val diagFilterEnabled: String
    val diagFilterIssues: String
    val diagFilterAll: String
    val diagNoIssuesFound: String
    val diagNoEnabledFeatures: String
    val diagFeatureDisabled: String
    val diagMissingScopePrefix: String
    val diagOptionalScopeMissing: String
    val diagCoreProcNotHooked: String
    val diagAppRunningNotHooked: String
    val diagTargetNotRunning: String
    val diagErrorsUnit: String
    val diagWarningsUnit: String
    val diagZeroHooksWarn: String
    val diagDetailTargets: String
    val diagDetailResponding: String
    val diagForceStopTargetBtn: String
    val diagExportSection: String
    val diagPrivacyNote: String
    val diagShareBtn: String
    val diagShareChooserTitle: String
    val diagSaveFileBtn: String
    val diagCopySummaryBtn: String
    val diagCopiedToast: String
    val diagSaveSuccessToast: String
    val diagSaveFailPrefix: String
    val diagConfirmedCachedPrefix: String
    val diagConfirmedLspLog: String
    val diagMarkBrokenBtn: String
    val diagUnmarkBrokenBtn: String
    val diagUserIssueHint: String
    val diagMarkedCountPrefix: String
    val diagInspectClassesBtn: String
    val diagInspectedReadyPrefix: String
    val diagUserNoteLabel: String

    // Feature #39: System Font Manager & Customizer
    val featSysFontTitle: String
    val featSysFontDesc: String
    val featSysFontLsposedHint: String
    val sfScreenTitle: String
    val sfStatusSection: String
    val sfActiveFontLabel: String
    val sfRestoreDefaultBtn: String
    val sfPreviewSection: String
    val sfPreviewHint: String
    val sfPreviewPatching: String
    val sfImportBtn: String
    val sfLibrarySection: String
    val sfLibraryEmpty: String
    val sfBuiltinSection: String
    val sfSelectedTag: String
    val sfApplyThisBtn: String
    val sfDeleteBtn: String
    val sfInspectVnOk: String
    val sfInspectNfdMissing: String
    val sfInspectNfdFixed: String
    val sfInspectPunctWide: String
    val sfInspectPunctFixed: String
    val sfInspectVariable: String
    val sfInspectStatic: String
    val sfPatchSection: String
    val sfFixVnNfdTitle: String
    val sfFixVnNfdDesc: String
    val sfFixCjkPunctTitle: String
    val sfFixCjkPunctDesc: String
    val sfSpaceWidthLabel: String
    val sfLineHeightLabel: String
    val sfFontScaleLabel: String
    val sfVarWeightLabel: String
    val sfApplySystemBtn: String
    val sfResetPatchBtn: String
    val sfTypographySection: String
    val sfSysFontScaleLabel: String
    val sfSysWeightAdjLabel: String
    val sfVivoWeightLabel: String
    val sfVivoWeightOnlyNote: String

    // Category: Games + GameCube Unlock/Temps/PerfStats + CRT Screen-Off
    val catGames: String
    val featGameCubeUnlockTitle: String
    val featGameCubeUnlockDesc: String
    val featGameCubeUnlockLsposedHint: String
    val gcUnlockScopeReady: String get() = "Scope granted"
    val gcUnlockScopeMissing: String get() = "Enable in LSPosed"
    val gcUnlockScopeOptionalMissing: String get() = "Optional — tick in LSPosed for full unlock"
    val gcUnlockScopeSystemNote: String get() = "Real hardware VAA & thermal clamp"
    val gcUnlockScopeGameWatchNote: String get() = "MEMC thermal FPS lock"
    val featLowBattUnlockTitle: String get() = "Remove Low-Battery Limits"
    val featLowBattUnlockDesc: String get() = "Disables intrusive low-battery restrictions across Camera (forced exit & Flash lock), System Flashlight & Control Center, Origin Workbench nano windows, AOD (<10%), and SystemUI low-battery alerts — with per-item toggles."
    val featLowBattUnlockLsposedHint: String get() = "Requires LSPosed • Scope: com.android.camera, com.android.systemui, com.vivo.daemonService (optional: com.vivo.systemuiplugin, com.bbk.launcher2)"
    val lowBattAppsSection: String get() = "Low-Battery Restrictions"
    val lowBattCameraTitle: String get() = "Camera (No Forced Exit & Unlock Flash)"
    val lowBattCameraDesc: String get() = "Blocks the low-battery countdown exit dialog, keeps Shutter active, and unlocks Flash / Aura Light below 10–15% (keeps thermal protection)."
    val lowBattFlashlightTitle: String get() = "Flashlight & Control Center"
    val lowBattFlashlightDesc: String get() = "Prevents flashlight auto-shutoff on low power and removes Control Center low-battery tile locks (≤ 20%)."
    val lowBattWorkbenchTitle: String get() = "Origin Workbench (Nano Windows)"
    val lowBattWorkbenchDesc: String get() = "Prevents Workbench from stopping background nano-window apps below 20% battery (keeps thermal & memory limits)."
    val lowBattAodTitle: String get() = "Always-On Display (AOD < 10%)"
    val lowBattAodDesc: String get() = "Keeps NightPearl / AOD running below 10% battery while still displaying your real battery percentage."
    val lowBattSysUiDialogTitle: String get() = "SystemUI Low-Battery Alerts & Sound"
    val lowBattSysUiDialogDesc: String get() = "Suppresses low-battery popup dialogs, notifications, Low-Battery Island, and warning chimes (keeps critical 0% shutdown countdown)."
    val lowBattSafetyNote: String get() = "Hardware thermal limits and the 0% safe-shutdown countdown remain active. Changes apply live; restart Camera once if it is already open."
    val lowBattRestartCameraBtn: String get() = "Restart Camera App"
    val featVideoDisplayEnhanceTitle: String get() = "Video Display Enhancement Unlock"
    val featVideoDisplayEnhanceDesc: String get() = "Unlocks Visual Enhancement (SDR to HDR) and Q1/Nova hardware Video Frame Interpolation (MEMC) & Super Resolution (AISR) for all video players (VLC, mpv, Plex, Jellyfin, third-party apps...) in stock Display Settings, plus an optional toggle to keep MEMC active with video overlays. Supports OriginOS 5 / 6 / 7."
    val featVideoDisplayEnhanceLsposedHint: String get() = "Requires LSPosed • Scope: System Framework (system)"
    val featUpslideEarlyBackTitle: String get() = "Fix Early Back Swipe on OriginOS 5"
    val featUpslideEarlyBackDesc: String get() = "Delays left/right edge-back gestures for about 1 s after switching apps so an immediate early swipe isn't closed to the launcher before predictive-back callbacks are registered. OriginOS 5 (Android 15) only; bottom-bar and normal gestures are unaffected."
    val featUpslideEarlyBackLsposedHint: String get() = "Requires LSPosed • Scope: UpSlide (system, com.vivo.upslide, com.android.systemui)"
    val vdeOptionsSection: String get() = "Enhancement Options"
    val vdeUnlockSdr2HdrTitle: String get() = "Visual Enhancement (SDR to HDR)"
    val vdeUnlockSdr2HdrDesc: String get() = "Unlocks stock color & contrast video enhancement for all installed apps in Display Settings (each app starts OFF so you choose which ones to enable)."
    val vdeUnlockNovaMemcTitle: String get() = "Video Frame Interpolation (Q1 MEMC)"
    val vdeUnlockNovaMemcDesc: String get() = "Unlocks hardware high-FPS video smoothing for all installed apps on Q1/Nova display-chip devices (each app starts OFF)."
    val vdeUnlockNovaAisrTitle: String get() = "Video Super Resolution (Q1 AISR)"
    val vdeUnlockNovaAisrDesc: String get() = "Unlocks hardware video upscaling & sharpening for all installed apps on Q1/Nova display-chip devices (each app starts OFF)."
    val vdeIgnoreDanmakuTitle: String get() = "Keep MEMC Active with Video Overlays"
    val vdeIgnoreDanmakuDesc: String get() = "Prevents video frame interpolation from pausing when scrolling comments (danmaku) or floating UI overlays appear on top of fullscreen video."
    val vdeNote: String get() = "Changes apply live via Hot Reload. Newly unlocked apps start OFF — enable the players you want in OriginOS Settings → Display & Brightness → Enhanced Display. Hardware MEMC / AISR options automatically skip on devices without a Q1/Nova display chip."
    val gcUnlockDisplayGpuSection: String get() = "GPU & Display"
    val gcUnlockGpuPanelTitle: String get() = "Adreno / MTK GPU Settings Panel"
    val gcUnlockGpuPanelDesc: String get() = "Unlocks the GPU settings panel (MSAA, Anisotropic, Texture Filtering, Mip LOD Bias, AutoVRS/AIVRS) for all games & regions, removes OS 7 game blacklists, and guards empty-list crashes."
    val gcUnlockVaaTitle: String get() = "Hardware VAA Anti-Aliasing"
    val gcUnlockVaaDesc: String get() = "Unlocks VAA across GameCube and system_server (GLES & Vulkan) for all games, including non-SDK titles."
    val gcUnlockMemcVsrCoexistTitle: String get() = "Allow Simultaneous MEMC + VSR"
    val gcUnlockMemcVsrCoexistDesc: String get() = "Removes mutual exclusion between Frame Interpolation (MEMC) and Super Resolution (VSR) so both can run together."
    val gcUnlockPerfTouchSection: String get() = "Performance & Touch"
    val gcUnlockMonsterPlusTitle: String get() = "MONSTER+ Mode (No Cooler Required)"
    val gcUnlockMonsterPlusDesc: String get() = "Unlocks MONSTER+ mode in ModeShiftBar and skips the cooler confirmation popup without a Bluetooth cooler. Resets cleanly on game exit."
    val gcUnlockMaxTouchRateTitle: String get() = "Max Touch Sampling Rate"
    val gcUnlockMaxTouchRateDesc: String get() = "Unlocks hardware-max VTS touch sampling rate for both Smart (default) and High modes across all games, keeping Low at 120 Hz."
    val gcUnlockKplBadgeTitle: String get() = "KPL Official Match Banner"
    val gcUnlockKplBadgeDesc: String get() = "Shows the KPL Esports certification badge on the GameCube Turbo launch banner."
    val gcUnlockThermalSection: String get() = "Thermal Override (Advanced)"
    val gcUnlockMemcNoThermalCapTitle: String get() = "Disable Thermal FPS & MEMC/VSR Cap"
    val gcUnlockMemcNoThermalCapDesc: String get() = "Prevents GameCube, GameWatch (ThermalFpsAdjuster), and system_server (RefreshRateAdjuster / FramePacing) from lowering native game FPS, MEMC FPS, or shutting off FI/SR when the device gets hot."
    val gcUnlockThermalWarning: String get() = "Caution: Disabling MEMC/VSR thermal protection raises device temperatures and battery wear. Recommended only when using an external cooling fan."
    val gcUnlockNote: String get() = "Core Frame Interpolation (FI) & Super Resolution (SR) unlocks plus Custom FPS/SR rows stay active whenever GameCube Unlock is enabled. Sub-switches apply live via Hot Reload; tick com.vivo.gamewatch in LSPosed if using the GameWatch thermal lock."
    val gcUnlockRestartAppsBtn: String get() = "Restart GameCube & GameWatch"
    val featPanelTempsTitle: String
    val featPanelTempsDesc: String
    val featPanelTempsLsposedHint: String
    val featPerfStatsTitle: String
    val featPerfStatsDesc: String
    val featPerfStatsLsposedHint: String
    val featCrtScreenOffTitle: String
    val featCrtScreenOffDesc: String
    val featCrtScreenOffLsposedHint: String
    val crtStyleSection: String
    val crtStyleTitle: String
    val crtStylePreviewSection: String
    val crtStyleBeamTitle: String
    val crtStyleBeamDesc: String
    val crtStyleLinesTitle: String
    val crtStyleLinesDesc: String
    val crtStyleNote: String
    val crtSpeedSection: String
    val crtSpeedTitle: String
    val crtSpeedDesc: String
    val crtSpeedSlow: String
    val crtSpeedFast: String
    val crtSpeedOffTitle: String get() = "Screen-off speed"
    val crtSpeedOffDesc: String get() = "Duration of the CRT animation when the screen turns off."
    val crtSpeedOnTitle: String get() = "Screen-on speed"
    val crtSpeedOnDesc: String get() = "Duration of the CRT animation when the screen turns on."
    val crtChromaTitle: String get() = "Chromatic aberration"
    val crtChromaDesc: String get() = "Strength of the RGB colour split around the CRT beam and lines. 0 disables it."
    val crtChromaLow: String get() = "Off"
    val crtChromaHigh: String get() = "Strong"
    val featPowerMenuTitle: String
    val featPowerMenuDesc: String
    val featPowerMenuLsposedHint: String
    val powerMenuOptionsSection: String
    val powerMenuSliderTitle: String
    val powerMenuSliderDesc: String
    val powerMenuSliderTextTitle: String
    val powerMenuBelowRebootTitle: String
    val powerMenuBelowRebootDesc: String
    val powerMenuSpacingTitle: String
    val powerMenuSpacingDesc: String
    val powerMenuLongPressTitle: String
    val powerMenuLongPressDesc: String
    val powerMenuHideSosTitle: String
    val powerMenuHideSosDesc: String
    val powerMenuNote: String
    val featLsposedIslandTitle: String
    val featLsposedIslandDesc: String
    val featLsposedIslandLsposedHint: String
    val featNotifGapFixTitle: String
    val featNotifGapFixDesc: String
    val featNotifGapFixLsposedHint: String
    val featMusicCoverFlipTitle: String
    val featMusicCoverFlipDesc: String
    val featMusicCoverFlipLsposedHint: String
    val featSettingsHomeEntryTitle: String
    val featSettingsHomeEntryDesc: String
    val featSettingsHomeEntryLsposedHint: String
    val featSignalStackTitle: String
    val featSignalStackDesc: String
    val featSignalStackLsposedHint: String
    val signalStackOptionsSection: String
    val signalStackHideTypeTitle: String
    val signalStackHideTypeDesc: String
    val signalStackScaleTitle: String
    val signalStackScaleDesc: String
    val signalStackNote: String
    val sfApplyTypoBtn: String
    val sfResetTypoBtn: String
    val sfStatusBarFontSection: String
    val sfSbFontEnableTitle: String
    val sfSbFontEnableDesc: String
    val sfSbFontActivePrefix: String
    val sfSbFontApplySelectedBtn: String
    val sfNote: String
    val sfToastImported: String
    val sfToastImportFailed: String
    val sfToastAppliedLive: String
    val sfToastAppliedRoot: String
    val sfToastFailedPrefix: String
    val sfToastRestored: String
    val sfToastTypoApplied: String
    val sfToastSbFontApplied: String
    val sfToastSbFontDisabled: String
    val sfToastPickFirst: String
    // Theme Studio (SukiSU Nova Hybrid A+B)
    val themeStudioTitle: String
    val themeStudioDesc: String
    val themeStudioOpenBtn: String
    val themeStudioResetBtn: String
    val themeStudioResetConfirmTitle: String
    val themeStudioResetConfirmMsg: String
    val themeStudioResetDoneToast: String
    val tsTabColors: String
    val tsTabBackground: String
    val tsTabHomeCard: String
    val tsTabLayout: String
    val tsTabPackage: String
    val tsPreviewBadge: String
    val tsPreviewCardTitle: String
    val tsPreviewCardSubtitle: String
    val tsPreviewAccentBtn: String
    val tsPreviewStickerHint: String
    val tsPureBlackTitle: String
    val tsPureBlackDesc: String
    val tsKeyColorSection: String
    val tsKeyColorAuto: String
    val tsKeyColorCustomBtn: String
    val tsExtractBgColorTitle: String
    val tsExtractBgColorDesc: String
    val tsExtractedSwatchesLabel: String
    val tsExtractNowBtn: String
    val tsPaletteStyleSection: String
    val tsColorSpecSection: String
    val tsColorSpec2025: String
    val tsColorSpec2021: String
    val tsBgMediaSection: String
    val tsPickStaticBgBtn: String
    val tsPickDynamicBgBtn: String
    val tsClearBgBtn: String
    val tsBgActivePhoto: String
    val tsBgActiveDynamic: String
    val tsBgNone: String
    val tsVideoEngineTitle: String
    val tsVideoEngineExo: String
    val tsVideoEngineNative: String
    val tsDynamicMuteTitle: String
    val tsDynamicMuteDesc: String
    val tsDynamicSpeedLabel: String
    val tsBgBlurLabel: String
    val tsBgScrimLabel: String
    val tsCardAlphaLabel: String
    val tsHeroMediaSection: String
    val tsPickHeroBannerBtn: String
    val tsPickHeroDynamicBtn: String
    val tsClearHeroBtn: String
    val tsHeroScrimLabel: String
    val tsHeroTextSection: String
    val tsCustomHomeTitleLabel: String
    val tsCustomHomeTitleHint: String
    val tsHideHomeSubtitleTitle: String
    val tsHideHomeSubtitleDesc: String
    val tsHideHomeDecorTitle: String
    val tsHideHomeDecorDesc: String
    val tsStickersSection: String
    val tsAddStickerBtn: String
    val tsStickersEmpty: String
    val tsStickerSizeLabel: String
    val tsStickerRotationLabel: String
    val tsStickerOpacityLabel: String
    val tsStickerCenterBtn: String
    val tsStickerDeleteBtn: String
    val tsFloatingBarTitle: String
    val tsFloatingBarDesc: String
    val tsShowBadgesTitle: String
    val tsShowBadgesDesc: String
    val tsPackageSection: String
    val tsPackageDesc: String
    val tsIncludeVideoTitle: String
    val tsIncludeVideoDesc: String
    val tsExportThemeBtn: String
    val tsImportThemeBtn: String
    val tsExportSuccessFmt: String
    val tsImportSuccessFmt: String
    val tsMediaPickedToast: String
    val tsMediaErrorPrefix: String
    val featMusicIslandVisualizerTitle: String
    val featMusicIslandVisualizerDesc: String
    val featMusicIslandVisualizerLsposedHint: String
    val musicWaveSettingsTitle: String
    val musicWaveSettingsDesc: String
    val musicWaveBarsTitle: String
    val musicWaveBarsDesc: String
    val musicWaveFrequenciesTitle: String
    val musicWaveFrequenciesDesc: String
    val musicWaveExactModeTitle: String
    val musicWaveExactModeDesc: String
    val musicWaveBandwidthTitle: String
    val musicWaveBandwidthDesc: String
    val musicWaveSensitivityTitle: String
    val musicWaveSensitivityDesc: String
    val musicWaveDelayTitle: String
    val musicWaveDelayDesc: String
    val musicWaveMinBrightnessTitle: String
    val musicWaveMinBrightnessDesc: String
    val musicWaveTapLaunchAppTitle: String
    val musicWaveTapLaunchAppDesc: String
    val musicWaveStyleTitle: String
    val musicWaveStyleDesc: String
    val musicWaveStyleBars: String
    val musicWaveStyleLine: String
    val musicWaveStyleCircle: String
    val musicWaveStyleDots: String
    val musicWaveBarLabelFmt: String
    val musicWaveBandSummaryFmt: String
    val musicWaveFreqValueFmt: String
    val musicWaveFreqDialogTitleFmt: String
    val musicWaveFreqDialogHint: String
    val musicWaveFreqApply: String
    val musicWaveResetTitle: String
    val musicWaveResetDesc: String
    val musicWaveDetailNote: String
    val musicWaveColorTitle: String
    val musicWaveColorDesc: String
    val musicWaveColorAuto: String
    val musicWaveColorPickerTitle: String
    val musicWaveColorOpacity: String
    val featIslandPlayPanelTitle: String
    val featIslandPlayPanelDesc: String
    val featIslandPlayPanelLsposedHint: String
    val featSafeMediaVolumeTitle: String
    val featSafeMediaVolumeDesc: String
    val featSafeMediaVolumeLsposedHint: String
    val featuresSwitchToGridDesc: String
    val featuresSwitchToListDesc: String
    val tsFeaturesGridTitle: String
    val tsFeaturesGridDesc: String
    val uiStyleTitle: String
    val uiStyleDesc: String
    val uiStyleMiuix: String
    val uiStyleMaterial: String
    val tsPureMiuixChip: String
    val tsTextColorSection: String
    val tsTextColorDesc: String
    val tsTextColorCustomBtn: String
    val tsBgCropBtn: String
    val tsHeroCropBtn: String
    val tsCropDialogTitleBg: String
    val tsCropDialogTitleHero: String
    val tsCropHint: String
    val tsCropZoomLabel: String
    val tsCropPosXLabel: String
    val tsCropPosYLabel: String
    val tsCropPresetLeft: String
    val tsCropPresetCenter: String
    val tsCropPresetRight: String
    val tsCropPresetTop: String
    val tsCropPresetBottom: String
    val tsStickerRemoveBgBtn: String
    val tsStickerRestoreBgBtn: String
    val sbMarqueeShowLandscapeTitle: String
    val sbMarqueeShowLandscapeDesc: String
    val sbMarqueeShowInGameTitle: String
    val sbMarqueeShowInGameDesc: String
    val sbTempRefreshTitle: String
    val sbPowerRefreshTitle: String
    val sbCpuRefreshTitle: String
    val sbCpuFreqRefreshTitle: String
    val sbGpuRefreshTitle: String
    // Extinguish (True Screen-Off Background Run)
    val featExtinguishTitle: String
    val featExtinguishDesc: String
    val featExtinguishLsposedHint: String
    val extinguishModeSection: String
    val extinguishModePowerOff: String
    val extinguishModeBrightness: String
    val extinguishModeDesc: String
    val extinguishControlsSection: String
    val extinguishGameCubeBtnTitle: String
    val extinguishGameCubeBtnDesc: String
    val extinguishFloatingBtnTitle: String
    val extinguishFloatingBtnDesc: String
    val extinguishWakeVolumeTitle: String
    val extinguishWakeVolumeDesc: String
    val extinguishTouchLockTitle: String
    val extinguishTouchLockDesc: String
    val extinguishTimerTitle: String
    val extinguishTestBtn: String
    val extinguishEnableFirstToast: String
    val extinguishTestToast: String
    val extinguishNote: String
    // Atomic Island Glow / Breathing Border
    val featIslandGlowTitle: String
    val featIslandGlowDesc: String
    val featIslandGlowLsposedHint: String
    val islandGlowStyleSection: String
    val islandGlowStyleBreathing: String
    val islandGlowStyleFlowing: String
    val islandGlowStyleStatic: String
    val islandGlowColorModeTitle: String
    val islandGlowColorAuto: String
    val islandGlowColorCustom: String
    val islandGlowWidthTitle: String
    val islandGlowIntensityTitle: String
    val islandGlowSpeedTitle: String
    val islandGlowNote: String
    val islandEdgeStyleOff: String
    val islandEdgeStyleRainbow: String
    val islandEdgeStyleComet: String
    val islandEdgeStyleNeon: String
    val islandEdgeStylePulse: String
    val islandEdgeStyleAurora: String
    val islandEdgeStyleMusicBeat: String
    val islandEdgeStyleDualComets: String
    val islandEdgeStylePrismCrystal: String
    val islandEdgeStyleGyroGlass: String
    val islandSysBatteryOs7Section: String
    val islandSysBatteryStyleTitle: String
    val islandSysBatteryStyleDesc: String
    val islandSysBatteryStyleCircle: String
    val islandSysBatteryStyleHor: String
    val islandSysBatteryStyleVer: String
    val islandSysBatteryPreviewBtn: String
    val islandSysLowBatTitle: String
    val islandSysLowBatDesc: String
    val islandSysLowBatLevelTitle: String
    val islandContentSwitchAnimTitle: String
    val islandContentSwitchAnimDesc: String
    val islandTimerStyleTitle: String get() = "Island Timer Style"
    val islandTimerStyleDesc: String get() = "Smooth animates changed digits with an odometer roll; Classic keeps the old instant tick."
    val islandTimerStyleSmooth: String get() = "Smooth"
    val islandTimerStyleClassic: String get() = "Classic (Old)"
    val featKeyguardElasticTitle: String
    val featKeyguardElasticDesc: String
    val featKeyguardElasticLsposedHint: String
    val keyguardElasticConfigSection: String
    val keyguardElasticKeyPressTitle: String
    val keyguardElasticKeyPressDesc: String
    val keyguardElasticAppearTitle: String
    val keyguardElasticAppearDesc: String
    val keyguardElasticStrengthTitle: String
    val keyguardElasticNote: String
    val islandGlowExpandedTitle: String
    val islandGlowExpandedDesc: String
    val islandSpotSection: String
    val islandSpotAurora: String
    val islandSpotSunset: String
    val islandSpotNebula: String
    val islandSpotOpal: String
    val islandSpotMusicGlow: String
    val islandSpotPrismMist: String
    val islandSpotLiquidWave: String
    val islandSpotMusicWave: String
    val islandSpotStardust: String
    val islandSpotLaserBeam: String
    val islandSpotAuroraCurtains: String
    val islandSpotHoloPrism: String
    val islandSpotSolarFlare: String
    val islandSpotSizeTitle: String
    val islandSizeCompact: String
    val islandSizeMedium: String
    val islandSizeLarge: String
    val islandSpotSpeedTitle: String
    val islandSpeedSlow: String
    val islandSpeedNormal: String
    val islandSpeedFast: String
    val islandSpotAlphaTitle: String
    val islandSpotOnlyMusicTitle: String
    val islandSpotOnlyMusicDesc: String
    val islandSpotExpandedTitle: String
    val islandSpotExpandedDesc: String
    val islandRingSection: String
    val islandRingDefault: String
    val islandRingThicknessTitle: String
    val islandRingThin: String
    val islandRingNormal: String
    val islandRingThick: String
    val islandBgSection: String
    val islandBgEnableTitle: String
    val islandBgEnableDesc: String
    val islandBgNoImage: String
    val islandBgPickBtn: String
    val islandBgResetBtn: String
    val islandBgAlphaTitle: String
    val islandBgSavedToast: String
    val islandBgResetToast: String
    // Dynamic Island Granular Live Events, Blacklists, System Events & AOD Music
    val featIslandLockTitle: String
        get() = "Lock in the island"
    val featIslandLockDesc: String
        get() = "Shows a lock in the island on the lock screen with a face-scan ring, failure shake and unlock animation; hides vivo's face icon and tips. Changes apply live without restarting SystemUI."
    val featIslandLockLsposedHint: String
        get() = "Requires LSPosed • Scopes: com.android.systemui and com.vivo.systemuiplugin"
    val featYandexMapsIslandTitle: String
        get() = "Yandex Maps"
    val featYandexMapsIslandDesc: String
        get() = "Shows Yandex Maps and Navigator hints in Origin Island while the app is minimized: maneuver, distance, ETA, lanes and traffic lights. Background navigation must be enabled in Yandex Maps."
    val featYandexMapsIslandLsposedHint: String
        get() = "Requires LSPosed • Scopes: com.android.systemui and com.vivo.systemuiplugin"
    val featIslandSysEventsTitle: String
    val featIslandSysEventsDesc: String
    val featIslandSysEventsLsposedHint: String
    val islandSysEventsSection: String
    val islandSysChargingTitle: String
    val islandSysChargingDesc: String
    val islandSysBluetoothTitle: String
    val islandSysBluetoothDesc: String
    val islandSysFlashlightTitle: String
    val islandSysFlashlightDesc: String
    val islandSysPrivacyTitle: String
    val islandSysPrivacyDesc: String
    val islandSysEventsNote: String
    val featIslandAodMusicTitle: String
    val featIslandAodMusicDesc: String
    val featIslandAodMusicLsposedHint: String
    val islandMusicLockscreenTitle: String
    val islandMusicLockscreenDesc: String
    val islandMusicBlacklistTitle: String
    val islandMusicBlacklistDesc: String
    val islandDownloadsTitle: String
    val islandDownloadsDesc: String
    val islandDownloadPercentOutsideTitle: String
    val islandDownloadPercentOutsideDesc: String
    val islandDownloadExitAnimTitle: String
    val islandDownloadExitAnimDesc: String
    val islandDownloadBlacklistTitle: String
    val islandDownloadBlacklistDesc: String
    val islandExpandAllTitle: String
    val islandExpandAllDesc: String
    val islandExpandAppsTitle: String
    val islandExpandAppsDesc: String
    val islandSystemAppsTitle: String
    val islandSystemAppsDesc: String
    val islandRecordingTitle: String
    val islandRecordingDesc: String
    val islandTimersTitle: String
    val islandTimersDesc: String
    val islandCallsTitle: String
    val islandCallsDesc: String
    val islandTaxiTitle: String
    val islandTaxiDesc: String
    // Karaoke Live Lyrics Strip below Atomic Island
    val featLyricStripTitle: String
    val featLyricStripDesc: String
    val featLyricStripLsposedHint: String
    val lyricStripOptionsSection: String
    val lyricStripOnlineTitle: String
    val lyricStripOnlineDesc: String
    val lyricStripDualLineTitle: String
    val lyricStripDualLineDesc: String
    val lyricStripHideLandTitle: String
    val lyricStripHideLandDesc: String
    val lyricStripOpacityTitle: String
    val lyricStripFontTitle: String
    val lyricStripOffsetYTitle: String
    val lyricStripSyncOffsetTitle: String
    val lyricStripNote: String
    val lyricModeSection: String
        get() = "Display Locations"
    val lyricShowStripTitle: String
        get() = "Karaoke Strip Below Island"
    val lyricShowStripDesc: String
        get() = "Floating frosted glass pill below Atomic Island with word-by-word karaoke highlight (requires com.android.systemui)."
    val featPlayerLyricsTitle: String
        get() = "Lyrics in Origin Player"
    val featPlayerLyricsDesc: String
        get() = "Shows synced lyrics inside Origin Player for any MediaSession app using local .mlrc/.lrc or LRCLIB (requires com.vivo.musicwidgetmix)."
    val featPlayerLyricsLsposedHint: String
        get() = "Requires LSPosed • Scope: com.vivo.musicwidgetmix"
    val playerLyricsOptionsSection: String
        get() = "Origin Player Options"
    val playerLyricsFontTitle: String
        get() = "Origin Player Lyrics Font Size"
    val playerLyricsFontDefaultLabel: String
        get() = "Default"
    val featHideRotationSuggestionTitle: String
    val featHideRotationSuggestionDesc: String
    val featHideRotationSuggestionLsposedHint: String
    val featHideDeviceAdminsTitle: String
    val featHideDeviceAdminsDesc: String
    val featHideDeviceAdminsLsposedHint: String
    val hideDeviceAdminsEditorTitle: String
    val hideDeviceAdminsAppsSection: String
    val hideDeviceAdminsAppsTitle: String
    val hideDeviceAdminsAppsDesc: String
    val hideDeviceAdminsNote: String
    val featLauncherGenieTitle: String get() = "Genie App Animation (Liquid Warp)"
    val featLauncherGenieDesc: String get() = "Enables hardware GPU Genie warp animation when opening and closing desktop apps on OriginOS 5 & 6."
    val featLauncherGenieLsposedHint: String get() = "Requires LSPosed • Scope: OriginOS Launcher (com.bbk.launcher2)"
    val genieStyleSection: String get() = "Animation Style & Triggers"
    val genieStyleTitle: String get() = "Deform Curve Style"
    val genieStyleAuto: String get() = "Auto (Pinch Toward Icon)"
    val genieStyleBottom: String get() = "Bottom Pinch (macOS Genie \\_/)"
    val genieStyleTop: String get() = "Top Pinch (/‾\\)"
    val genieStyleSfLiquid: String get() = "OriginOS 6 Liquid Mesh"
    val genieOnOpenTitle: String get() = "Apply on App Open"
    val genieOnOpenDesc: String get() = "Unfold app windows with liquid Genie warp from the icon."
    val genieOnCloseTitle: String get() = "Apply on App Close"
    val genieOnCloseDesc: String get() = "Suck app windows smoothly into the icon when returning home."
    val genieKeepBlurTitle: String get() = "Keep Dynamic Motion Blur"
    val genieKeepBlurDesc: String get() = "Combine SurfaceFlinger deform mesh with live transition blur."
    val genieTuningSection: String get() = "Physics Tuning"
    val geniePreviewSection: String get() = "Live Preview"
    val geniePreviewTapHint: String get() = "Tap preview to replay • updates live with all 5 sliders"
    val geniePresetsSection: String get() = "Quick Presets"
    val geniePresetGentle: String get() = "Gentle"
    val geniePresetStandard: String get() = "Standard"
    val geniePresetSnappy: String get() = "Snappy"
    val geniePresetExpressive: String get() = "Bold"
    val genieIntensityTitle: String get() = "Bend / Trapezoid Intensity"
    val genieStretchTitle: String get() = "Flight Stretch"
    val genieThrowHeightTitle: String get() = "Swipe-Up Throw Height"
    val genieCornerRadiusTitle: String get() = "Corner Radius"
    val genieStiffnessTitle: String get() = "Spring Speed / Stiffness"
    val genieForceStopLauncher: String get() = "Force Stop OriginOS Launcher (com.bbk.launcher2)"
    val genieNote: String get() = "Uses hardware SurfaceFlinger projective Genie rendering on OriginOS 5 & 6 at full 120fps with dynamic R8 discovery. Changes apply immediately; if you just granted Launcher scope, tap Force Stop Launcher once."
    val featCorePatchTitle: String get() = "Package Signature Patch (CorePatch)"
    val featCorePatchDesc: String get() = "Bypass APK signature verification, downgrade restrictions, digest mismatch, minSdk, and Play Protect verifier on OriginOS 5 & 6."
    val featCorePatchLsposedHint: String get() = "Requires System Framework (system) scope in LSPosed. Changes apply immediately."
    val cpSignatureSection: String get() = "Signature & Downgrade Bypasses"
    val cpDowngradeTitle: String get() = "Bypass App Downgrade"
    val cpDowngradeDesc: String get() = "Allow installing an older version over a newer installed version."
    val cpVerificationTitle: String get() = "Bypass APK Signature Verification"
    val cpVerificationDesc: String get() = "Allow installing APKs with modified contents or invalid signatures."
    val cpDigestTitle: String get() = "Bypass Different Signature Reinstall"
    val cpDigestDesc: String get() = "Allow installing over an existing app signed with a different key."
    val cpExactSigTitle: String get() = "Bypass Split APK Exact Signature Match"
    val cpExactSigDesc: String get() = "Allow base and split APKs to use mismatched signatures."
    val cpUsePrevSigTitle: String get() = "Use Previous Installed Signatures (Caution)"
    val cpUsePrevSigDesc: String get() = "Adopt the existing app's signing certificates during replacement. Enable only when needed."
    val cpSharedUserTitle: String get() = "Bypass Shared User Verification"
    val cpSharedUserDesc: String get() = "Allow packages sharing a sharedUserId to use different signing certificates."
    val cpInstallChecksSection: String get() = "Installation & Runtime Restrictions"
    val cpMinSdkTitle: String get() = "Bypass Minimum SDK Version Check"
    val cpMinSdkDesc: String get() = "Allow installing APKs whose minSdkVersion exceeds the current Android API level."
    val cpArscAlignTitle: String get() = "Bypass resources.arsc Alignment Check"
    val cpArscAlignDesc: String get() = "Allow APKs with compressed or non-4-byte-aligned resources.arsc."
    val cpDisableVerifierTitle: String get() = "Disable Package Verification Agent"
    val cpDisableVerifierDesc: String get() = "Skip Google Play Protect / system verifier scans during APK installation."
    val cpDisableDevVerifTitle: String get() = "Disable Developer Verification (Android 16+)"
    val cpDisableDevVerifDesc: String get() = "Skip developer identity verification on newer Android 16+ builds."
    val cpDevVerifierAppTitle: String get() = "Disable Android Developer Verifier App"
    val cpDevVerifierAppChecking: String get() = "Checking com.google.android.verifier..."
    val cpDevVerifierAppNotInstalled: String get() = "Not installed (com.google.android.verifier not detected on this device)."
    val cpDevVerifierAppDisabledDesc: String get() = "Disabled for all users (%s) — hides the Developer Options entry and stops background checks."
    val cpDevVerifierAppEnabledDesc: String get() = "Active on %s — toggle on to disable com.google.android.verifier across all users (requires Root)."
    val cpDevVerifierAppRootRequired: String get() = "Root permission is required to disable or re-enable com.google.android.verifier."
    val cpDevVerifierAppUpdating: String get() = "Updating com.google.android.verifier state..."
    val cpHiddenApiSysAppTitle: String get() = "Allow Hidden APIs for Modified System Apps"
    val cpHiddenApiSysAppDesc: String get() = "Prevent hidden-API crashes on system apps whose platform signature changed."
    val cpDisableAdbRestrictTitle: String get() = "Disable OriginOS ADB Install Restrictions"
    val cpDisableAdbRestrictDesc: String get() = "Skip Vivo's ADB install and uninstall verification prompts."
    val cpBypassBlocklistTitle: String get() = "Bypass OriginOS Installation Blocklist"
    val cpBypassBlocklistDesc: String get() = "Bypass Vivo's local/cloud install blacklists and CoreAppsGuard restrictions (-201/-903/-904/-909/-910)."
    val cpNote: String get() = "Clean-room AOSP PackageManager patch for OriginOS 5 & 6 (system scope). Disable any standalone CorePatch module in LSPosed to avoid duplicate hooks. Toggles take effect immediately without rebooting."
    val featInstallerLockerTitle: String get() = "Installer Locker"
    val featInstallerLockerDesc: String get() = "Lock APK installation, Session installs (CONFIRM_INSTALL), and optional uninstall requests to your preferred installer."
    val featInstallerLockerLsposedHint: String get() = "Requires System Framework (system) scope in LSPosed. Works system-wide without selecting individual apps."
    val ilTargetSection: String get() = "Target Installer (Tap to Select • Long-Press to Force Component)"
    val ilSystemDefaultTitle: String get() = "System Default"
    val ilSystemDefaultDesc: String get() = "Use the system default installer"
    val ilNoInstallersFound: String get() = "No APK installer apps detected on this device."
    val ilOptionsSection: String get() = "Redirect Options"
    val ilInterceptSessionTitle: String get() = "Intercept Session Installs (CONFIRM_INSTALL)"
    val ilInterceptSessionDesc: String get() = "Redirect modern PackageInstaller.Session confirmation dialogs (split APKs / app stores)."
    val ilInterceptUninstallTitle: String get() = "Redirect Uninstall Requests"
    val ilInterceptUninstallDesc: String get() = "Forward ACTION_DELETE and ACTION_UNINSTALL_PACKAGE requests to the locked installer."
    val ilForceComponentTitle: String get() = "Force Explicit Activity Component"
    val ilForceComponentDesc: String get() = "Specify the installer's Activity class directly to bypass apps that hardcode the system installer."
    val ilFixUriPermTitle: String get() = "Auto-Grant URI Read Permission (Android 14–16)"
    val ilFixUriPermDesc: String get() = "Add FLAG_GRANT_READ_URI_PERMISSION when redirecting APK URIs to prevent path permission errors."
    val ilNote: String get() = "Clean-room system_server installer router for OriginOS 5 & 6. Automatically falls back to the stock installer if the selected app is uninstalled or doesn't handle an action. Disable standalone InxLocker in LSPosed to avoid conflicts."
    // Custom Lockscreen, AOD & BiometricPrompt Fingerprint Icon
    val featCustomFpIconTitle: String get() = "Custom Fingerprint Icon (Lockscreen, AOD & Apps)"
    val featCustomFpIconDesc: String get() = "Replace the lockscreen, AOD, and in-app BiometricPrompt fingerprint icon with any custom PNG/JPG/WebP image, animated GIF, or vector preset with smart background removal, shape masks, border, outer glow, and separate AOD controls."
    val featCustomFpIconLsposedHint: String get() = "Requires LSPosed • Scope: FingerprintUI (com.vivo.fingerprintui) + System UI (for in-app BiometricPrompt)"
    val fpIconEditorTitle: String get() = "Custom Fingerprint Icon"
    val fpIconPreviewLock: String get() = "Lockscreen"
    val fpIconPreviewAod: String get() = "AOD"
    val fpIconPreviewAodStockHint: String get() = "Stock system icon on AOD"
    val fpIconStatusSection: String get() = "Module & Scope Status"
    val fpIconScopeNote: String get() = "Enable this feature and tick FingerprintUI (com.vivo.fingerprintui) in LSPosed Scope. Tap Force Stop once after granting scope for the first time; subsequent edits apply live."
    val fpIconForceStopBtn: String get() = "Force Stop FingerprintUI (com.vivo.fingerprintui)"
    val fpIconSourceSection: String get() = "Image Source & Presets"
    val fpIconPickMediaBtn: String get() = "Pick Image / GIF from Gallery"
    val fpIconPresetCyber: String get() = "Cyber Ring"
    val fpIconPresetBio: String get() = "Bio Core"
    val fpIconPresetOrb: String get() = "Energy Orb"
    val fpIconPresetStar: String get() = "Star Halo"
    val fpIconPresetHeart: String get() = "Heart Glow"
    val fpIconPresetHex: String get() = "Hex Shield"
    val fpIconDisplaySection: String get() = "Size, Position & Opacity"
    val fpIconSizeLabel: String get() = "Icon Size"
    val fpIconLockAlphaLabel: String get() = "Lockscreen Opacity"
    val fpIconPosXLabel: String get() = "Horizontal Position Offset"
    val fpIconPosYLabel: String get() = "Vertical Position Offset"
    val fpIconResetPosBtn: String get() = "Reset Position Offset"
    val fpIconSuppressEntranceTitle: String get() = "Block Stock Entrance Animation"
    val fpIconSuppressEntranceDesc: String get() = "Prevents stock theme entrance frames from overwriting your custom icon (keeps touch press animation intact)."
    val fpIconEditSection: String get() = "Shape, Background Removal & Transform"
    val fpIconShapeLabel: String get() = "Clip Shape"
    val fpIconShapeOriginal: String get() = "Original"
    val fpIconShapeCircle: String get() = "Circle"
    val fpIconShapeSquircle: String get() = "Squircle"
    val fpIconShapeHexagon: String get() = "Hexagon"
    val fpIconShapeDiamond: String get() = "Diamond"
    val fpIconRotationLabel: String get() = "Rotation Angle"
    val fpIconFlipHBtn: String get() = "Flip Horizontal"
    val fpIconEffectsSection: String get() = "Border, Outer Glow & Backdrop"
    val fpIconBorderTitle: String get() = "Icon Border"
    val fpIconBorderDesc: String get() = "Draw a crisp border ring matching the selected clip shape."
    val fpIconBorderWidthLabel: String get() = "Border Thickness"
    val fpIconGlowTitle: String get() = "Outer Glow Halo"
    val fpIconGlowDesc: String get() = "Add a soft radiant glow around the fingerprint icon."
    val fpIconGlowIntensityLabel: String get() = "Glow Intensity"
    val fpIconBackdropTitle: String get() = "Dark Glass Backdrop"
    val fpIconBackdropDesc: String get() = "Add a translucent dark backing so the icon stands out on bright wallpapers."
    val fpIconBackdropAlphaLabel: String get() = "Backdrop Darkness"
    val fpIconAodSection: String get() = "Always-On Display (AOD)"
    val fpIconAodModeLabel: String get() = "AOD Appearance"
    val fpIconAodDimmed: String get() = "Dimmed Color"
    val fpIconAodGrayscale: String get() = "Monochrome / Gray"
    val fpIconAodSame: String get() = "Same as Lockscreen"
    val fpIconAodStock: String get() = "Keep Stock Icon"
    val fpIconAodAlphaLabel: String get() = "AOD Brightness"
    val fpIconAodTintTitle: String get() = "Custom AOD Tint Color"
    val fpIconAodTintDesc: String get() = "Apply a dedicated monochrome tint on AOD to match your clock or save OLED wear."
    val fpIconBiometricSection: String get() = "In-App Biometric Verification"
    val fpIconBiometricTitle: String get() = "Apply to BiometricPrompt Dialogs"
    val fpIconBiometricDesc: String get() = "Also replace the fingerprint icon in app verification dialogs (Bitwarden, banking apps, passkeys, etc.). Requires System UI scope."
    val fpIconNote: String get() = "Hooks com.vivo.fingerprintui Vulkan rendering (Lockscreen & AOD) and com.android.systemui BaseFpAnimActionView (in-app BiometricPrompt) using R8-safe reflection for OriginOS 5, 6 & 7. Does not affect ultrasonic or optical fingerprint unlocking; GIF animation automatically pauses when closed or screen turns off."

    // ---- BBK Launcher Suite (ported from OriginCeiler) ----
    val launcherColorDefault: String get() = "Default"

    // 1. Custom Home Screen Grid
    val featLauncherGridTitle: String get() = "Custom Home Screen Grid"
    val featLauncherGridDesc: String get() = "Customize Home Screen columns and rows beyond stock limits, with automatic folder & widget fit scaling."
    val featLauncherGridLsposedHint: String get() = "Enable scope: OriginOS Launcher (com.bbk.launcher2), then force stop Launcher."
    val launcherGridSection: String get() = "Custom Grid Dimensions"
    val launcherGridColsTitle: String get() = "Columns"
    val launcherGridRowsTitle: String get() = "Rows"
    val launcherGridRowSpacingTitle: String get() = "Row Spacing"
    val launcherSearchPillSection: String get() = "Bottom Search Button"
    val launcherSearchOffsetTitle: String get() = "Vertical Offset (up / down)"
    val launcherSearchScaleTitle: String get() = "Search Button Size"
    val launcherGridStockSection: String get() = "Stock Reference Grid (Auto-Fit)"
    val launcherGridOrigColsTitle: String get() = "Stock Columns"
    val launcherGridOrigRowsTitle: String get() = "Stock Rows"
    val launcherGridNote: String get() = "Automatically matches OriginOS Launcher's native density profile (4x6 / 4x7 / 5x9) and fits cells, outlines, folders, and widgets cleanly without corrupting stock layout settings. Force stop Launcher if icons need a full database reflow."

    // 2. Launcher Icon Size
    val featLauncherIconSizeTitle: String get() = "Launcher Icon Size"
    val featLauncherIconSizeDesc: String get() = "Scale home screen and dock icons from 70% to 150% in real time without clipping."
    val featLauncherIconSizeLsposedHint: String get() = "Enable scope: OriginOS Launcher (com.bbk.launcher2)."
    val launcherIconSizeSection: String get() = "Icon Scale"
    val launcherIconSizeSliderTitle: String get() = "Home & Dock Icon Size"
    val launcherIconLabelSizeSliderTitle: String get() = "Icon Label Font Size"
    val launcherIconSizeNote: String get() = "Applies immediately while dragging the slider without restarting Launcher, preserving native open/close scale animations."

    // 3. Hide Home Pill on Home Screen
    val featLauncherHidePillTitle: String get() = "Hide Home Pill on Home Screen"
    val featLauncherHidePillDesc: String get() = "Smoothly fades out the bottom navigation bar pill on the Home Screen while keeping it visible inside apps."
    val featLauncherHidePillLsposedHint: String get() = "Enable scopes: OriginOS Launcher (com.bbk.launcher2) & Vivo UpSlide (com.vivo.upslide)."
    val launcherHidePillRestartBtn: String get() = "Restart Launcher & UpSlide"
    val launcherHidePillNote: String get() = "Tracks Home Screen focus in com.bbk.launcher2 and smoothly animates HomeIndicatorView alpha in com.vivo.upslide. Both scopes are required."

    // 4. Shake Icon Physics
    val featLauncherShakeTitle: String get() = "Shake Icon Physics"
    val featLauncherShakeDesc: String get() = "Shake your phone on the Home Screen to drop all icons with real-time 2D gravity, tilt, bounce, and drag physics."
    val featLauncherShakeLsposedHint: String get() = "Enable scope: OriginOS Launcher (com.bbk.launcher2)."
    val launcherShakeSection: String get() = "Shake Trigger"
    val launcherShakeSensTitle: String get() = "Shake Threshold (lower = easier)"
    val launcherShakeTestBtn: String get() = "Test Shake Drop Now"
    val launcherShakeNote: String get() = "Drag and toss icons with your finger or tilt your phone. Double-tap anywhere, shake again, or press Back/Home to fly all icons smoothly back into place."


    // 6. Pixel Home Layout & Search Bar
    val featLauncherPixelHomeTitle: String get() = "Pixel Home Layout & Search Bar"
    val featLauncherPixelHomeDesc: String get() = "Elevates the dock & workspace and adds a Pixel-style bottom search pill (Google, Voice, Lens & AI Mode)."
    val featLauncherPixelHomeLsposedHint: String get() = "Enable scope: OriginOS Launcher (com.bbk.launcher2)."
    val launcherPixelHomeSection: String get() = "Search Bar Appearance"
    val launcherPixelHomeTintTitle: String get() = "Search Pill Accent Tint"
    val launcherPixelHomeNote: String get() = "Syncs smoothly with dock animations, scale, and folder/overview visibility. Tap Google, Mic, Lens, or AI Mode directly from the bottom bar."

    // ---- SystemUI Style & Control Center Suite (ported from OriginCeiler) ----
    val sysUiScopeGranted: String get() = "Scope granted"
    val sysUiScopeMissing: String get() = "Not in Scope"
    val sysUiForceStopBtn: String get() = "Force Stop System UI"
    val sysUiStyleSectionAppearance: String get() = "Appearance"
    val sysUiStyleRestartNoteTitle: String get() = "How it works"

    val featCenteredNotifClockTitle: String get() = "Centered Notification Clock"
    val featCenteredNotifClockDesc: String get() = "Large centered clock in the Notification Center with optional native Vivo Liquid Glass glyph effect."
    val featCenteredNotifClockLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val notifClockScaleTitle: String get() = "Clock Size"
    val notifClockGlassTitle: String get() = "Liquid Glass Effect"
    val notifClockGlassDesc: String get() = "Apply Vivo's native Liquid Glass rendering to the centered Notification Center clock."
    val notifClockLunarSection: String get() = "Lunar Calendar"
    val notifClockLunarTitle: String get() = "Show Lunar Date"
    val notifClockLunarDesc: String get() = "Display Vietnamese Lunar date alongside the Notification Center clock and date."
    val notifClockLunarPosTitle: String get() = "Display Position"
    val notifClockLunarPosSameLine: String get() = "Same line with solar date"
    val notifClockLunarPosBelowDate: String get() = "Separate line below solar date"
    val notifClockLunarPosBelowClock: String get() = "Separate line below large clock"
    val notifClockLunarFormatTitle: String get() = "Lunar Format"
    val notifClockLunarFormatShort: String get() = "Short (20/11 ÂL)"
    val notifClockLunarFormatFull: String get() = "Full (20 tháng 11 ÂL)"
    val notifClockLunarFormatFullCanChi: String get() = "Full + Year Can Chi"
    val notifClockLunarFormatShortCanChi: String get() = "Short + Year Can Chi"
    val notifClockLunarFormatDetailCanChi: String get() = "Detailed (Day & Year Can Chi)"
    val notifClockLunarSepTitle: String get() = "Inline Separator"
    val notifClockLunarSepDot: String get() = "Bullet ( • )"
    val notifClockLunarSepPipe: String get() = "Vertical bar ( | )"
    val notifClockLunarSepDash: String get() = "Dash ( - )"
    val notifClockLunarSepParen: String get() = "Parentheses ( ... )"
    val notifClockLunarPreview: String get() = "Live Preview"

    val featMaterialNotifTitle: String get() = "Material You Notifications"
    val featMaterialNotifDesc: String get() = "Material You rounded corners and side padding for Notification Center cards."
    val featMaterialNotifLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val matNotifCornerTitle: String get() = "Corner Radius"
    val matNotifPaddingTitle: String get() = "Side Padding"

    val featAospVolumeBarTitle: String get() = "AOSP / Material 3 Volume Dialog"
    val featAospVolumeBarDesc: String get() = "Replace Vivo's volume dialog with Android's AOSP Monet or Material 3 Expressive segmented pill slider."
    val featAospVolumeBarLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val featAospPowerMenuTitle: String get() = "AOSP Power Menu"
    val featAospPowerMenuDesc: String get() = "Use Android's centered AOSP power menu, replace Emergency with Soft Reboot, and keep fingerprint/face unlock working after Lock Now."
    val featAospPowerMenuLsposedHint: String get() = "Enable scope: System UI (com.android.systemui). Applies live."
    val aospVolumeBarNote: String get() = "Switches live between Vivo's native volume bar, AOSP Monet, and Material 3 Expressive without restarting System UI."
    val volumeStyleSectionTitle: String get() = "Volume Dialog Style"
    val volumeStyleMaterialTitle: String get() = "Material 3 Expressive"
    val volumeStyleMaterialDesc: String get() = "Segmented pill slider with aligned circular ringer & settings buttons and adaptive Light/Dark surface."
    val volumeStyleAospTitle: String get() = "AOSP (Monet)"
    val volumeStyleAospDesc: String get() = "Stock Android VolumeDialogImpl tinted with your system Monet accent color."
    val volumePerAppSectionTitle: String get() = "Per-App Volume (Multi-App)"
    val volumePerAppExpandTitle: String get() = "Expand button (compact)"
    val volumePerAppExpandDesc: String get() = "Keep a single compact column by default and tap the chevron button to expand sliders for active media apps."
    val volumePerAppAutoTitle: String get() = "Auto-show side-by-side"
    val volumePerAppAutoDesc: String get() = "Automatically show per-app sliders beside the main volume bar whenever media apps are playing."
    val volumePerAppOffTitle: String get() = "Off"
    val volumePerAppOffDesc: String get() = "Do not attach per-app volume sliders."
    val volumePerAppSystemOffHint: String get() = "Vivo's \"Adjust media volume for individual apps\" is currently OFF in Sound Settings. Enable it so the system applies per-app levels."
    val volumePerAppOpenSoundSettings: String get() = "Open Sound Settings"

    val featMaterialVolumeTitle: String get() = "Material 3 Volume Dialog"
    val featMaterialVolumeDesc: String get() = "Material 3 Expressive segmented pill volume slider with adaptive dark/light surfaces (auto-enables AOSP volume dialog)."
    val featMaterialVolumeLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val materialVolumeNote: String get() = "Automatically activates AOSP VolumeDialogImpl and replaces sliders with a Material 3 Expressive segmented pill + custom dimensions. Applies live immediately when toggled."

    val featPopOutButtonsTitle: String get() = "Pop Out Hardware Buttons"
    val featPopOutButtonsDesc: String get() = "iOS-style spring-physics black edge indent bulge when pressing Power or Volume keys."
    val featPopOutButtonsLsposedHint: String get() = "Enable scopes: System Framework (android) and System UI (com.android.systemui)."
    val popOutCalibrationSection: String get() = "Edge Calibration"
    val popOutPreviewTitle: String get() = "Live Position Markers"
    val popOutPreviewDesc: String get() = "Show live alignment guides on the screen edge while adjusting button positions."
    val popOutLeftSideTitle: String get() = "Buttons on Left Edge"
    val popOutLeftSideDesc: String get() = "Move the indent bulge to the left screen edge instead of the right."
    val popOutDepthTitle: String get() = "Indent Depth"
    val popOutVolUpYTitle: String get() = "Volume Up Position"
    val popOutVolDownYTitle: String get() = "Volume Down Position"
    val popOutPowerYTitle: String get() = "Power Button Position"
    val popOutResetDefaults: String get() = "Reset Calibration Defaults"

    val featFreestyleCcTitle: String get() = "Freestyle Control Center"
    val featFreestyleCcDesc: String get() = "iOS-style live Control Center editor: resize tiles & media player, drag to reorder, and add/remove controls."
    val featFreestyleCcLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val freestyleCcUsageTitle: String get() = "Live Editor Guide"
    val freestyleCcUsageDesc: String get() = "Pull down Control Center and tap the Edit icon to enter Freestyle mode: drag tiles to rearrange, drag bottom-right corner handles to resize, tap '-' to remove, or tap '+ Add a Control' to add system & third-party tiles."
    val freestyleCcResetLayout: String get() = "Reset Freestyle Layout"

    val featIos26CcTitle: String get() = "iOS 26 Control Center Style"
    val featIos26CcDesc: String get() = "iOS 26 grid proportions, tile ordering, and top '+' / Power / Services header for Control Center."
    val featIos26CcLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val ios26CcNoteTitle: String get() = "Works Standalone or with Freestyle"
    val ios26CcNoteDesc: String get() = "Applies iOS 26 4-column proportions, tile order, and top floating '+' & Power header. Pair with Freestyle Control Center to freely resize and rearrange every tile."

    val featCcMediaArtFillTitle: String get() = "Control Center Full Album Art"
    val featCcMediaArtFillDesc: String get() = "Fill the Control Center media tile with full-bleed album artwork, Hi-Res cover matching, and YouTube 4:3 black-bar trimming."
    val featCcMediaArtFillLsposedHint: String get() = "Enable scope: System UI (com.android.systemui)."
    val ccMediaFillHideThumbTitle: String get() = "Hide Small Album Thumbnail"
    val ccMediaFillHideThumbDesc: String get() = "Hide the stock corner thumbnail while full-bleed artwork is active."
    val ccMediaFillDimTitle: String get() = "Dark Overlay Intensity"
    val ccMediaFillBlurTitle: String get() = "Background Blur"
    val ccMediaFillCornerTitle: String get() = "Corner Radius"
    val ccMediaFillCornerAuto: String get() = "Auto (System)"
    val ccMediaFillSectionQuality: String get() = "Artwork & Transitions"
    val ccMediaFillCrossfadeTitle: String get() = "Smooth Track Crossfade"
    val ccMediaFillCrossfadeDesc: String get() = "Fade smoothly between album covers when switching tracks."
    val ccMediaFillHiResTitle: String get() = "Hi-Res Artwork from MediaSession"
    val ccMediaFillHiResDesc: String get() = "Upgrade soft thumbnails using higher-resolution cover art from the active media session."
    val ccMediaFillTrimBarsTitle: String get() = "Trim YouTube 4:3 Black Bars"
    val ccMediaFillTrimBarsDesc: String get() = "Automatically crop top & bottom letterbox bars from 4:3 video thumbnails."
    val ccMediaFillNoteTitle: String get() = "OriginOS 5 / 6 / 7 • Live Updates"
    val ccMediaFillNoteDesc: String get() = "Changes take effect immediately without restarting SystemUI and also work with Freestyle / iOS 26 Control Center. Inspired by OriginMediaFill (MIT, @MallKeyyy)."

    val featWindowStyleTitle: String get() = "Window Style Effects"
    val featWindowStyleDesc: String get() = "Live window effects on the home screen and lock screen (snow, fireworks, sakura, aurora, rain, stars…) plus 4 season themes."
    val featWindowStyleLsposedHint: String get() = "Requires LSPosed • Scopes: OriginOS Launcher (com.bbk.launcher2), System UI (com.android.systemui) and optionally Mood Cube (com.vivo.moodcube)"

    val featSettingsCaskTitle: String get() = "Settings Cask Scroll"
    val featSettingsCaskDesc: String get() = "iPhone-style 3D scroll animation for Settings lists (14 styles, adjustable speed, intensity and curve)."
    val featSettingsCaskLsposedHint: String get() = "Requires LSPosed • Scope: Settings (com.android.settings)"

    val featLauncherCylinderTitle: String get() = "Home Cylinder Swipe"
    val featLauncherCylinderDesc: String get() = "iPhone-style cylinder page transition when swiping the home screen (14 styles, 120 Hz GPU path)."
    val featLauncherCylinderLsposedHint: String get() = "Requires LSPosed • Scope: Launcher (com.bbk.launcher2)"

    val featGoogleFeedTitle: String get() = "Google Feed"
    val featGoogleFeedDesc: String get() = "Swipe right from the first screen to open Google Feed (Discover) or a compatible 3rd-party feed app (e.g. HomeFeeder) instead of Vivo HiBoard."
    val featGoogleFeedLsposedHint: String get() = "Requires LSPosed • Scope: Launcher (com.bbk.launcher2)"
    val googleFeedScopeReady: String get() = "Scope granted"
    val googleFeedScopeMissing: String get() = "Enable Launcher in LSPosed"
    val googleFeedProviderSection: String get() = "Feed Provider (WINDOW_OVERLAY)"
    val googleFeedProviderDefaultLabel: String get() = "Google (Default)"
    val googleFeedReadyBadge: String get() = "Ready"
    val googleFeedNotInstalledBadge: String get() = "Not installed"
    val googleFeedNoThirdPartyFound: String get() = "No 3rd-party WINDOW_OVERLAY apps detected yet. Install a compatible app such as HomeFeeder, AidlBridge, or Lawnfeed and tap Rescan."
    val googleFeedCustomSection: String get() = "Custom Provider Package"
    val googleFeedCustomLabel: String get() = "Package name"
    val googleFeedCustomPlaceholder: String get() = "e.g. ua.itaysonlab.homefeeder"
    val googleFeedCustomValid: String get() = "Compatible WINDOW_OVERLAY service found"
    val googleFeedCustomNoService: String get() = "App installed, but no WINDOW_OVERLAY service detected"
    val googleFeedCustomNotInstalled: String get() = "Package not currently installed"
    val googleFeedApplyBtn: String get() = "Apply"
    val googleFeedResetBtn: String get() = "Default (Google)"
    val googleFeedRescanBtn: String get() = "Rescan"
    val googleFeedRestartLauncherBtn: String get() = "Restart Launcher"
    val googleFeedNote: String get() = "Supports any app implementing the Launcher3 WINDOW_OVERLAY (ILauncherOverlay) protocol. Switching providers rebinds live without restarting the launcher; enable Left Screen in Home Settings first."

    val featLockscreenLiquidTitle: String get() = "Lockscreen Liquid Theme"
    val featLockscreenLiquidDesc: String get() = "OriginOS 7-style interactive squishy jelly & water-ripple lockscreen wallpaper with touch, shake, custom zones, and Depth Effect support."
    val featLockscreenLiquidLsposedHint: String get() = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    val liquidScopeReady: String get() = "Scope granted"
    val liquidScopeMissing: String get() = "Enable System UI in LSPosed"
    val liquidPreviewSection: String get() = "Live Preview & Zone Editor"
    val liquidPreviewTestTab: String get() = "Test Live"
    val liquidPreviewEditZonesTab: String get() = "Edit Zones"
    val liquidShakeTestBtn: String get() = "Shake"
    val liquidPreviewTouchHint: String get() = "Touch or drag to feel the physics"
    val liquidPreviewDragHint: String get() = "Drag or tap to place soft zones"
    val liquidPickPhotoBtn: String get() = "Gallery"
    val liquidLoadLockscreenBtn: String get() = "Use Lockscreen"
    val liquidLoadLockscreenLoading: String get() = "Reading…"
    val liquidLoadLockscreenOk: String get() = "Loaded current lockscreen wallpaper"
    val liquidLoadLockscreenFailed: String get() = "Unable to read system lockscreen wallpaper (root access required)"
    val liquidResetPhotoBtn: String get() = "Default"
    val liquidAddZoneBtn: String get() = "Zone"
    val liquidRemoveZoneBtn: String get() = "Delete"
    val liquidZoneWidthTitle: String get() = "Zone Width"
    val liquidZoneHeightTitle: String get() = "Zone Height"
    val liquidModeSection: String get() = "Effect Mode & Area"
    val liquidEffectStyleTitle: String get() = "Liquid Physics Style"
    val liquidModeSquishy: String get() = "Squishy Jelly (Q弹)"
    val liquidModeWater: String get() = "Water Ripple"
    val liquidAreaModeTitle: String get() = "Active Area"
    val liquidAreaFull: String get() = "Full Screen"
    val liquidAreaZones: String get() = "Local Zones (1–4)"
    val liquidPhysicsSection: String get() = "Physics Tuning"
    val liquidStrengthTitle: String get() = "Deformation Strength"
    val liquidBounceTitle: String get() = "Bounciness (Jiggle)"
    val liquidFullRadiusTitle: String get() = "Touch Radius"
    val liquidInteractionSection: String get() = "Shake & Touch Interaction"
    val liquidShakeEnableTitle: String get() = "Shake & Tilt Bounce"
    val liquidShakeEnableDesc: String get() = "Use motion sensor on lockscreen so shaking or tilting bounces the wallpaper."
    val liquidShakeSensTitle: String get() = "Motion Sensitivity"
    val liquidTouchCaptureTitle: String get() = "Hold Drag Inside Zones"
    val liquidTouchCaptureDesc: String get() = "Capture drags inside custom zones so you can squish freely; swiping outside zones unlocks normally."
    val liquidAutoBounceTitle: String get() = "Auto-Bounce in Zones"
    val liquidAutoBounceDesc: String get() = "Automatically jiggle the designated zones when waking the lockscreen and repeat periodically."
    val liquidAutoBounceIntervalTitle: String get() = "Auto-Bounce Interval"
    val liquidAutoBouncePowerTitle: String get() = "Auto-Bounce Strength"
    val featOs7NativeRestriction: String get() = "OriginOS 7 already includes this natively (disabled on OS 7+ to prevent conflicts)"
    val liquidCompatibilityNote: String get() = "Runs 100% on GPU (AGSL 120Hz) and auto-idles to 0% when still. Supports OriginOS 5 & 6 static, Depth-of-Field, template, and magazine lockscreen wallpapers (disabled on OriginOS 7+ since Liquid Theme is built in; skips third-party live wallpapers automatically)."

    val updateChannelTitle: String get() = "Update Channel"
    val updateChannelDesc: String get() = "Stable receives official releases; Nightly tracks rolling builds from dev."
    val updateChannelStable: String get() = "Stable"
    val updateChannelNightly: String get() = "Nightly (dev)"
    val updateGhProxyTitle: String get() = "GitHub Download Accelerator (gh-proxy)"
    val updateGhProxyDesc: String get() = "Route update checks and APK downloads through gh-proxy mirror for faster access (auto-fallback if GitHub is unreachable)."
    val updateDownloadProxyBtn: String get() = "Download (gh-proxy)"
    val updateViaProxyHint: String get() = "Downloading via gh-proxy mirror"
    val updateDownloadingPrefix: String get() = "Downloading"
    val updateInstallNowBtn: String get() = "Install APK"
    val updateGrantInstallPermToast: String get() = "Allow OriginHooks to install unknown apps, then tap Install again"
    val updateDownloadFailedToast: String get() = "Update download failed"
    val updateOpenBrowserBtn: String get() = "Browser"

    val qfsCardTitle: String get() = "Quick Force-Stop"
    val qfsCardSubtitleFmt: String get() = "%d target apps from enabled features · Tap to pick"
    val qfsCardSubtitleEmpty: String get() = "Force-stop target apps without hunting in Settings"
    val qfsDialogTitle: String get() = "Force-Stop Target Apps"
    val qfsStopActiveAppsBtnFmt: String get() = "Stop Apps (%d)"
    val qfsStopAllBtnFmt: String get() = "Stop All (%d)"
    val qfsRestartSystemUiShortBtn: String get() = "System UI"
    val qfsPickAppsBtn: String get() = "Pick Apps"
    val qfsStopSingleBtn: String get() = "Stop"
    val qfsStoppedCheck: String get() = "✓ Force-stopped"
    val qfsActiveSectionTitle: String get() = "Used by enabled features"
    val qfsNoActiveTargetsHint: String get() = "No app-level features enabled yet. Pick any installed target app below."
    val qfsOtherSectionFmt: String get() = "Other target apps (%d)"
    val qfsNoSystemScopeHint: String get() = "Enable 'system' scope in LSPosed for 1-tap silent force-stop. Tapping Stop will open App Info instead."
    val qfsScopeMissingTag: String get() = "No scope"
    val qfsSystemUiReloadNote: String get() = "restarts status bar"
    val qfsPkgSystemUi: String get() = "System UI"
    val qfsPkgLauncher: String get() = "OriginOS Launcher"
    val qfsPkgGameCube: String get() = "GameCube"
    val qfsPkgCamera: String get() = "Camera"
    val qfsPkgOriginPlayer: String get() = "Origin Player"
    val qfsPkgNightPearlAod: String get() = "NightPearl AOD"
    val qfsPkgVivoAod: String get() = "Always-On Display"
    val qfsPkgFingerprintUi: String get() = "FingerprintUI"
    val qfsPkgSettings: String get() = "Settings"
    val qfsPkgSmartShot: String get() = "S-capture"
    val qfsPkgPackageInstaller: String get() = "Package Installer"
    val qfsPkgSystemUpdate: String get() = "System Update"
    val qfsPkgUpSlide: String get() = "UpSlide"
    val qfsPkgRecents: String get() = "Recents"

    val lockIslandLivePreviewTitle: String get() = "Live Preview (tap states to test)"
    val lockIslandStateLocked: String get() = "Locked"
    val lockIslandStateScanning: String get() = "Scanning"
    val lockIslandStateFailed: String get() = "Failed"
    val lockIslandStateUnlocked: String get() = "Unlocked"
    val lockIslandScopesReady: String get() = "Scopes granted • Applies live"
    val lockIslandScopesMissing: String get() = "Enable System UI & SystemUIPlugin in LSPosed"
    val lockIslandStyleSection: String get() = "Display Style"
    val lockIslandStyleExpandedTitle: String get() = "Detailed"
    val lockIslandStyleExpandedDesc: String get() = "Current expanded card under the camera cutout: circular scan ring, status text, unlock animation and optional scan bar."
    val lockIslandStyleCompactTitle: String get() = "Simple"
    val lockIslandStyleCompactDesc: String get() = "Classic ZeroXWare compact capsule around the camera cutout: padlock, 3D rotating scan ring and shackle-open unlock."
    val lockIslandExpandedOptionsSection: String get() = "Detailed Style Options"
    val lockIslandShowScanBarTitle: String get() = "Show scan progress bar"
    val lockIslandShowScanBarDesc: String get() = "Animated cyan sweep bar along the bottom edge while scanning face."
    val lockIslandAlwaysExpandTitle: String get() = "Always expand on lock screen"
    val lockIslandAlwaysExpandDesc: String get() = "Keep the full card with status text visible even when idle before face scan starts."
    val lockIslandExpandModeTitle: String get() = "Island expansion"
    val lockIslandExpandNever: String get() = "Compact only"
    val lockIslandExpandOnScan: String get() = "On scan"
    val lockIslandExpandAlways: String get() = "Always"
    val lockIslandExpandNeverDesc: String get() = "Keep the capsule compact around the camera even while scanning and unlocking (rotating cyan ring and lock animation stay inside the small pill)."
    val lockIslandExpandOnScanDesc: String get() = "Stay compact while locked and expand smoothly when scanning face, failing, or unlocking."
    val lockIslandUnlockBehaviorSection: String get() = "After Unlock"
    val lockIslandAutoHideTitle: String get() = "Auto-hide on lock screen after unlock"
    val lockIslandAutoHideDescFmt: String get() = "When 'Stay on lock screen after Face Unlock' is enabled, automatically hide the lock island after %d s."
    val lockIslandAutoHideDelayTitle: String get() = "Auto-hide delay"
    val lockIslandAutoHideIdleTitle: String get() = "Auto-hide when idle on lock screen"
    val lockIslandAutoHideIdleDescFmt: String get() = "Automatically hide the lock island after %d s if not unlocking to keep the lock screen clean."
    val lockIslandUnlockHoldTitle: String get() = "Keep visible after unlock"
    val lockIslandUnlockHoldDescFmt: String get() = "Keep the unlocked island on screen for %d s after unlocking (0 s hides it immediately)."
    val lockIslandPositionSection: String get() = "Position Alignment"
    val lockIslandOffsetYTitle: String get() = "Vertical offset"
    val lockIslandResetOffsetBtn: String get() = "Reset offset to 0 px"
    val lockIslandNote: String get() = "All style and offset changes take effect immediately on the next wake/unlock without restarting SystemUI. Supports OriginOS 5, 6 & 7."

    // Welcome Onboarding Screen
    val welcomeSkip: String get() = "Skip"
    val welcomeNext: String get() = "Next"
    val welcomeFinish: String get() = "Get started"
    val welcomeHeroTagline: String get() = "Precision-crafted customization for OriginOS"
    val welcomeHeroBadgeFmt: String get() = "%d+ modules · OriginOS 5 / 6 / 7"
    val welcomeHeroFootNote: String get() = "Modular Xposed architecture with instant hot-reload support"
    val welcomeLangTitle: String get() = "Choose your language"
    val welcomeLangSubtitle: String get() = "You can switch anytime in Settings"
    val welcomeStyleTitle: String get() = "Style & Appearance"
    val welcomeStyleSubtitle: String get() = "Live preview — changes apply immediately"
    val welcomePureBlackTitle: String get() = "AMOLED Pure Black"
    val welcomePureBlackDesc: String get() = "True #000000 background when Dark mode is active"
    val welcomeThemeStudioHint: String get() = "Tip: Customize live video wallpapers, stickers & custom palettes anytime in Theme Studio."
    val welcomeStatusTitle: String get() = "Engine & Community"
    val welcomeStatusSubtitle: String get() = "Check your LSPosed status and connect with the open-source project"
    val welcomeStatusActive: String get() = "LSPosed Module Active"
    val welcomeStatusInactive: String get() = "LSPosed Not Active Yet"
    val welcomeStatusActiveDescFmt: String get() = "%s · %d scopes granted"
    val welcomeStatusInactiveDesc: String get() = "Enable OriginHooks in LSPosed Manager and grant target scopes to activate hooks."
    val welcomeGithubTitle: String get() = "Star on GitHub"
    val welcomeGithubDesc: String get() = "Doctor1911/OriginHooks · Open source"
    val welcomeTelegramTitle: String get() = "Telegram Contact"
    val welcomeTelegramDesc: String get() = "@The_Doctor_N · Updates & feedback"
    val welcomeExploreTitle: String get() = "Signature Highlights"
    val welcomeExploreSubtitle: String get() = "Tap any card to jump straight in, or start from Home"
    val welcomeExploreThemeStudioDesc: String get() = "Live wallpapers, stickers, glass blur & custom color engine"
    val welcomeExploreIslandDesc: String get() = "Bring notifications, glow & live lyrics to Origin Island"
    val welcomeExploreFreestyleDesc: String get() = "Drag, resize & reshape Control Center tiles freely"
    val welcomeExploreRogHudDesc: String get() = "Live FPS, CPU, temps & wattage HUD inside GameCube"
    val welcomeExploreLiquidDesc: String get() = "OriginOS 7 interactive jelly/water lockscreen with Depth"
    val welcomeReplayTitle: String get() = "Replay Welcome Screen"
    val welcomeReplayDesc: String get() = "Re-open the first-launch setup & highlights guide"
    val welcomeReplayBtn: String get() = "Open"

    // NoStorageRestrict (Direct POSIX Android/data + SAF / DocumentsUI Folder Access)
    val featNoStorageRestrictTitle: String get() = "Remove Storage Folder Restrictions"
    val featNoStorageRestrictDesc: String get() = "Unlock direct Android/data & Android/obb access for file managers (X-plore, MT Manager, RAR, ZArchiver...) and bypass SAF/DocumentsUI folder restrictions."
    val featNoStorageRestrictLsposedHint: String get() = "System (system) enables direct Android/data & obb access for file managers. Optional: tick External Storage + Files for SAF picker bypass."
    val nsrEditorTitle: String get() = "Storage Folder Access"
    val nsrScopeDirectTag: String get() = "Direct"
    val nsrForceStopSafBtn: String get() = "Force-stop External Storage & Files"
    val nsrDirectSection: String get() = "Direct Access (No SAF Needed)"
    val nsrDirectToggleTitle: String get() = "Direct Android/data & Android/obb access"
    val nsrDirectToggleDesc: String get() = "Grants MOUNT_EXTERNAL_ANDROID_WRITABLE inside system_server so file managers (X-plore, MT Manager, RAR, ZArchiver...) can browse Android/data & obb directly."
    val nsrDirectModeTitle: String get() = "Eligible apps"
    val nsrDirectModeManagersLabel: String get() = "All File Managers"
    val nsrDirectModeManagersDesc: String get() = "Automatically unlocks every app holding Android's All Files Access (MANAGE_EXTERNAL_STORAGE) permission."
    val nsrDirectModeWhitelistDesc: String get() = "Only unlocks direct Android/data & obb access for apps selected in the whitelist below."
    val nsrDirectWhitelistEntryTitle: String get() = "Whitelist apps"
    val nsrDirectWhitelistEntryDesc: String get() = "File managers granted direct Android/data & obb access"
    val nsrAllFilesBadge: String get() = "All Files"
    val nsrSafSection: String get() = "SAF / DocumentsUI Picker"
    val nsrSafToggleTitle: String get() = "Bypass SAF folder picker blocks"
    val nsrSafToggleDesc: String get() = "Unblocks selecting Android/data, Android/obb, Download, and root storage in DocumentsUI (inspired by NoStorageRestrict)."
    val nsrDetailNote: String get() = "• Direct access works via system_server (StorageManagerService) without needing MediaProvider scope or root. Close and reopen a file manager once after enabling so Android applies the new mount view.\n• SAF bypass applies globally to all apps using the system folder picker once External Storage & Files scopes are enabled. Supports OriginOS 5, 6 & 7."

    // Screen Refresh Rate Lock (Vivo RMS FixRate)
    val featRefreshRateLockTitle: String get() = "Screen Refresh Rate Lock"
    val featRefreshRateLockDesc: String get() = "Lock display refresh rate (60 / 90 / 120 / 144Hz+) via Vivo RMS FixRate with All Apps, Blacklist, or Whitelist scopes while preserving DC anti-flicker dimming."
    val featRefreshRateLockLsposedHint: String get() = "Requires System Framework (system) in LSPosed Scope. Takes effect immediately without reboot."
    val rrEditorTitle: String get() = "Screen Refresh Rate Lock"
    val rrActiveTargetFmt: String get() = "Target: %d Hz"
    val rrModeAutoLabel: String get() = "Auto"
    val rrLiveCurrentLabel: String get() = "Current display rate"
    val rrTargetSection: String get() = "Target Refresh Rate"
    val rrTargetTitle: String get() = "Fixed refresh rate"
    val rrTargetDesc: String get() = "Select a panel-supported refresh rate to lock, or Auto to let OriginOS VRR/LTPO manage it dynamically."
    val rrScopeSection: String get() = "Application Scope"
    val rrScopeModeTitle: String get() = "Where refresh rate lock applies"
    val rrScopeAllDesc: String get() = "Lock the selected refresh rate globally across all apps."
    val rrScopeBlacklistDesc: String get() = "Lock globally except when a blacklisted app is in the foreground (falls back to system Auto)."
    val rrScopeWhitelistDesc: String get() = "Only lock when a whitelisted app is in the foreground; all other apps keep system Auto."
    val rrScopeBlacklistEntryTitle: String get() = "Blacklist apps"
    val rrScopeBlacklistEntryDesc: String get() = "Apps that keep system Auto refresh rate"
    val rrScopeWhitelistEntryTitle: String get() = "Whitelist apps"
    val rrScopeWhitelistEntryDesc: String get() = "Apps that lock to the chosen refresh rate"
    val rrDetailNote: String get() = "• Uses Vivo's native RMS FixRate voting engine (priority -1, inspired by AndroPlus-org/vivo-HighRefresh-NoRoot) so DC1P anti-flicker dimming stays intact while beating app/system VRR drops.\n• All target Hz and scope changes apply immediately without reboot or SystemUI restart. Supports OriginOS 5, 6 & 7."

    // Home Quick Features (FinaSU-style 2-column grid)
    val homeQuickFeaturesSection: String get() = "Quick Features"
    val homeQuickRefreshRateTitle: String get() = "Refresh Rate"
    val homeQuickBypassTitle: String get() = "Bypass Charge"
    val homeQuickExtinguishTitle: String get() = "Screen-Off Run"
    val homeQuickStorageTitle: String get() = "Storage Access"
    val homeQuickItemsSection: String get() = "Quick Toggles & Shortcuts"
    val homeQuickScreenHint: String get() = "Toggle any feature directly with the switch, or tap a row to open its full configuration."

    // Built-in Mini-Games hub
    val miniGamesTitle: String get() = "Mini-game"
    val miniGamesCountFmt: String get() = "%d games"
    val miniGameBestFmt: String get() = "Best: %s"
    val miniGameScoreFmt: String get() = "Score: %d"
    val miniGameMovesFmt: String get() = "Moves: %d"
    val miniGameMinesFmt: String get() = "Mines: %d"
    val miniGameLevelFmt: String get() = "Level: %d"
    val miniGameLinesFmt: String get() = "Lines: %d"
    val miniGameLivesFmt: String get() = "Lives: %d/%d"
    val miniGamePairsProgressFmt: String get() = "Pairs: %d/%d"
    val miniGameOptimalFmt: String get() = "Optimal: %d"
    val miniGameRingsFmt: String get() = "%d rings"
    val miniGameDiffEasy: String get() = "Easy"
    val miniGameDiffNormal: String get() = "Normal"
    val miniGameDiffHard: String get() = "Hard"
    val miniGameDiffExtreme: String get() = "Extreme"
    val miniGameHintTapFly: String get() = "Tap to fly"
    val miniGameHintSwipeStart: String get() = "Swipe to start"
    val miniGameHintTapJump: String get() = "Tap to jump"
    val miniGameHintBlocks: String get() = "Tap to rotate · Swipe to move"
    val miniGameHintDragBricks: String get() = "Drag paddle to launch"
    val miniGameHintQuickMath: String get() = "Tap to start"
    val miniGameFlagMode: String get() = "Flag"
    val miniGameUndo: String get() = "Undo"
    val miniGameHint: String get() = "Hint"
    val miniGameAutoComplete: String get() = "Auto-complete"
    val miniGameNoMovesTitle: String get() = "No Moves Left"
    val miniGameNoMovesDesc: String get() = "No playable moves remain on the board."
    val miniGameNoMovesWithStockDesc: String get() = "No playable moves remain (including the stock pile)."
    val miniGameInspectBoard: String get() = "Inspect board"
    val miniGameHintPrefixFmt: String get() = "Hint: %s"
    val miniGameHintApply: String get() = "Move"
    val miniGameHintDrawStock: String get() = "Draw from stock"
    val miniGameHintRecycleStock: String get() = "Recycle stock"
    val miniGameHintToFoundationFmt: String get() = "Move %s to foundation"
    val miniGameHintToEmptyColFmt: String get() = "Move %s to empty column"
    val miniGameHintMoveFmt: String get() = "Move %s → %s"
    val miniGameTimesUp: String get() = "Time's Up!"
    val miniGamePaused: String get() = "Paused"
    val miniGameGameOver: String get() = "Game Over"
    val miniGameYouWin: String get() = "You Win!"
    val miniGameTapToStart: String get() = "Start"
    val miniGamePlayAgain: String get() = "Play Again"
    val miniGamePause: String get() = "Pause"
    val miniGameResume: String get() = "Resume"
    val miniGameRestart: String get() = "Restart"
    val miniGame2048Title: String get() = "2048"
    val miniGame2048Desc: String get() = "Swipe to merge matching tiles"
    val miniGameFlappyTitle: String get() = "Flappy"
    val miniGameFlappyDesc: String get() = "Tap to fly through the pipes"
    val miniGameSnakeTitle: String get() = "Snake"
    val miniGameSnakeDesc: String get() = "Eat food, don't hit yourself"
    val miniGameDinoTitle: String get() = "Dino"
    val miniGameDinoDesc: String get() = "Tap to jump over cacti"
    val miniGameBlocksTitle: String get() = "Blocks"
    val miniGameBlocksDesc: String get() = "Stack shapes, clear lines"
    val miniGameBricksTitle: String get() = "Bricks"
    val miniGameBricksDesc: String get() = "Bounce the ball, break walls"
    val miniGameMinerTitle: String get() = "Miner"
    val miniGameMinerDesc: String get() = "Tap to reveal, hold to flag"
    val miniGamePairsTitle: String get() = "Pairs"
    val miniGamePairsDesc: String get() = "Flip cards, match all pairs"
    val miniGameHanoiTitle: String get() = "Tower of Hanoi"
    val miniGameHanoiDesc: String get() = "Move all rings to the last peg"
    val miniGameSolitaireTitle: String get() = "Solitaire"
    val miniGameSolitaireDesc: String get() = "Stack cards by suit from Ace to King"
    val miniGameQuickMathTitle: String get() = "Quick Math"
    val miniGameQuickMathDesc: String get() = "Solve +, −, × before time runs out"

    // Lockscreen Clock Templates (Monet Bubbles & Liquid Glass, OriginOS 6 / 7)
    val featClockTplTitle: String get() = "Lockscreen Clock Templates (Bubbles & Glass)"
    val featClockTplDesc: String get() = "Adds a 3rd 'More' tab inside OriginOS Lockscreen Editor with 4 Monet Bubble styles, 4 native Liquid Glass styles, 10 embedded fonts, and smooth AOD transitions (ported from ClockTemplates v1.4.0 by Endge)."
    val featClockTplLsposedHint: String get() = "Enable System UI, SystemUIPlugin & Themes (com.bbk.theme) in LSPosed Scope. Supports OriginOS 6 & 7."
    val clockTplEditorTitle: String get() = "Lockscreen Clock Templates"
    val clockTplScopeThemeTag: String get() = "Editor"
    val clockTplForceStopBtn: String get() = "Force-stop Themes & System UI"
    val clockTplOptionsSection: String get() = "Editor Integration"
    val clockTplShowTabTitle: String get() = "Show 'More' tab in Lockscreen Editor"
    val clockTplShowTabDesc: String get() = "Injects the 3rd tab next to Classic / Custom in OriginOS's native lockscreen clock customizer."
    val clockTplDetailNote: String get() = "• How to use: Enable the feature and grant LSPosed scopes for System UI, SystemUIPlugin, and Themes (com.bbk.theme) → open Settings → Lock screen & wallpaper → Lock screen style → tap the clock → switch to the 'More' tab.\n• Includes 4 Monet Bubble templates (Zephyr, Balloons, Mosaic, Stretch) and 4 native OriginOS Liquid Glass templates (Cascade, Overlap, Wave, Lens) with Glass/Color toggle, 10 fonts, and smooth centered AOD transitions.\n• Ported & adapted for OriginHooks from ClockTemplates v1.4.0 by Endge. Supports OriginOS 6 & 7."

    // Ellen Joe Floating Companion Pet (#6)
    val tsHeroMascotTitle: String get() = "Ellen Joe Companion"
    val tsHeroMascotDesc: String get() = "Always-on Ellen Joe shark companion across every screen (including Welcome & Mini-Games) — reacts to features, games, headpats, tail pokes, and gets hungry for hidden snacks."
    val tsHeroMascotSizeTitle: String get() = "Companion Size"
    val tsHeroMascotFlingTitle: String get() = "Fling Bounce Sensitivity"
    val settingsSecretFeedTitle: String get() = "Secret Snack Drawer · Feed Ellen"
    val settingsSecretFeedDesc: String get() = "Hand Ellen a strawberry lollipop & shark biscuit"
    val settingsSecretFeedBtn: String get() = "Feed 🍭"
    val settingsSecretFeedCountFmt: String get() = "Fed %d time(s)"
    val companionMoodInactive: String get() = "Enable OriginHooks in LSPosed to wake me up!"
    val companionMoodOverheatFmt: String get() = "Getting warm (%.1f°C) — time to cool down!"
    val companionMoodBypassFmt: String get() = "Bypass Charge active · protecting battery at %d%%"
    val companionMoodFastChargeFmt: String get() = "Fast charging at %.1f W!"
    val companionMoodChargingFmt: String get() = "Charging smoothly · %d%%"
    val companionMoodMusic: String get() = "Vibing to your music!"
    val companionMoodLowBatteryFmt: String get() = "Low battery (%d%%) — plug in soon"
    val companionMoodHappyFmt: String get() = "Cool %.1f°C · %d hooks running smoothly"
    val companionMoodHappySimpleFmt: String get() = "All systems good · %d hooks active"

    // Live Power Dashboard & Hook Impact Stats (#2)
    val homeLiveSectionTitle: String get() = "Live Monitor & Impact"
    val livePowerLabel: String get() = "Power"
    val liveTempLabel: String get() = "Temp"
    val liveStateLabel: String get() = "Status"
    val liveStateBypass: String get() = "Bypass"
    val liveStateFastCharge: String get() = "Fast"
    val liveStateCharging: String get() = "Charging"
    val liveStateFull: String get() = "Full"
    val liveStateDischarging: String get() = "Battery"
    val liveMusicPlayingTag: String get() = "Playing music"
    val impactTodayLabel: String get() = "Today"
    val impactAllTimeLabel: String get() = "Total"
    val impactEventsFmt: String get() = "%d events"
    val impactEmptyHint: String get() = "Counters grow automatically as your enabled hooks protect & enhance OriginOS."
    val impactDetailsBtn: String get() = "Stats Details"
    val setupCardOpenBtn: String get() = "Setup Card"
    val impactScreenTitle: String get() = "Live Monitor & Impact"
    val impactHardwareSection: String get() = "Real-Time Power & Device"
    val impactRamLabel: String get() = "RAM Usage"
    val impactVoltageLabel: String get() = "Battery Voltage"
    val impactBypassNodeLabel: String get() = "Bypass Node"
    val impactHooksSection: String get() = "Hook Protection & Activity"
    val impactHookActiveTag: String get() = "Active"
    val impactHookOffTag: String get() = "Off"
    val impactResetBtn: String get() = "Reset All Counters"
    val impactResetConfirmTitle: String get() = "Reset Impact Stats?"
    val impactResetConfirmBody: String get() = "This clears both today's and all-time hook activity counters."
    val impactResetDoneToast: String get() = "Impact counters reset"
    val impactUnitHour: String get() = "h"
    val impactUnitMin: String get() = "m"
    val impactMetricOtaTitle: String get() = "Vivo OTA Checks Blocked"
    val impactMetricOtaShort: String get() = "OTA Blocked"
    val impactMetricCnTitle: String get() = "CN Prompts & Redirects Blocked"
    val impactMetricCnShort: String get() = "CN Blocked"
    val impactMetricHeadsUpTitle: String get() = "Heads-Up Banners Filtered"
    val impactMetricHeadsUpShort: String get() = "Heads-Up"
    val impactMetricSilentRebootTitle: String get() = "Silent Reboots Prevented"
    val impactMetricSilentRebootShort: String get() = "Silent Reboot"
    val impactMetricBypassSessionsTitle: String get() = "Bypass Charge Activations"
    val impactMetricBypassSessionsShort: String get() = "Bypass Runs"
    val impactMetricBypassMinutesTitle: String get() = "Battery Saved via Bypass"
    val impactMetricBypassMinutesShort: String get() = "Bypass Time"
    val impactMetricFcmTitle: String get() = "FCM Background Wakes Helped"
    val impactMetricFcmShort: String get() = "FCM Wakes"
    val impactMetricA11yTitle: String get() = "Accessibility Services Saved"
    val impactMetricA11yShort: String get() = "A11y Kept"
    val impactMetricIslandTracksTitle: String get() = "Island Music Tracks Enhanced"
    val impactMetricIslandTracksShort: String get() = "Island Music"

    // Share Setup Card Studio (#1)
    val setupCardScreenTitle: String get() = "Setup Card Studio"
    val setupCardPreviewHint: String get() = "High-res 1080×1480 PNG ready to share"
    val setupCardThemeSection: String get() = "Card Style"
    val setupCardThemeDark: String get() = "Origin Dark"
    val setupCardThemeLight: String get() = "Clean Light"
    val setupCardThemeNeon: String get() = "Cyber Neon"
    val setupCardThemeAurora: String get() = "Aurora"
    val setupCardOptionsSection: String get() = "Customize Card"
    val setupCardCustomTitleLabel: String get() = "Card Headline"
    val setupCardCustomTitleHint: String get() = "My OriginOS Setup"
    val setupCardIncludeMascotTitle: String get() = "Show Companion Mascot"
    val setupCardIncludeFeaturesTitle: String get() = "Show Highlight Features"
    val setupCardIncludeStatsTitle: String get() = "Show Impact Stats"
    val setupCardSaveBtn: String get() = "Save PNG"
    val setupCardShareBtn: String get() = "Share Card"
    val setupCardSavedFmt: String get() = "Saved: %s"
    val setupCardSaveFailed: String get() = "Could not export Setup Card"
    val setupCardShareTitle: String get() = "Share OriginHooks Setup Card"
    val setupCardHooksActiveLabel: String get() = "HOOKS ACTIVE"
    val setupCardHighlightsLabel: String get() = "SIGNATURE SETUP"
    val setupCardImpactLabel: String get() = "PROTECTION & IMPACT"
    val setupCardMoreFmt: String get() = "+%d more"

    // Scene-style FPS Recorder & Performance Report
    val featPerfBenchmarkTitle: String get() = "Scene FPS Recorder & Perf Report"
    val featPerfBenchmarkDesc: String get() = "Adds a 1-tap silent FPS Recorder button directly inside GameCube's Performance Panel (plus optional global Root floating pill for any app) with full Scene-style charts: FPS, Frame Time, CPU clusters/freq, GPU, Power, Thermal, Threads & PNG export."
    val featPerfBenchmarkLsposedHint: String get() = "Enable GameCube (com.vivo.gamecube) in LSPosed Scope to show the button inside the Performance Panel. Global floating pill also works on any app via Root."
    val perfSettingsTitle: String get() = "FPS Recorder & Perf Report"
    val perfGameCubeSection: String get() = "GameCube Performance Panel"
    val perfGameCubeBtnTitle: String get() = "Show 'FPS Rec' button in Performance Panel"
    val perfGameCubeBtnDesc: String get() = "Places a compact start/stop FPS Recorder button directly inside GameCube's Performance Panel (between CPU & Battery temp). Records silently with no floating window."
    val perfForceStopGameCubeBtn: String get() = "Force-stop GameCube to apply"
    val perfRootOverlaySection: String get() = "Global Floating Recorder (Any App · Root)"
    val perfRootOverlayDesc: String get() = "Launches a Scene-style floating FPS capsule that records any foreground app or game via Root — including per-thread CPU load statistics."
    val perfLaunchOverlayBtn: String get() = "Show Floating FPS Recorder Pill"
    val perfCloseOverlayBtn: String get() = "Close Floating Pill"
    val perfStopRecordingPillBtn: String get() = "Stop Recording & Close Pill"
    val perfNeedOverlayPermToast: String get() = "Please allow 'Display over other apps' for OriginHooks"
    val perfHistorySection: String get() = "Recorded Sessions"
    val perfFilterAll: String get() = "All"
    val perfHistoryEmptyTitle: String get() = "No recorded sessions yet"
    val perfHistoryEmptyDesc: String get() = "Tap 'FPS Rec' inside GameCube's Performance Panel or launch the Floating Pill above to record your first session."
    val perfDeleteConfirmTitle: String get() = "Delete recorded session?"
    val perfDeleteBtn: String get() = "Delete"
    val perfNotePlaceholder: String get() = "Note not set, tap here to enter"
    val perfNoteDialogTitle: String get() = "Session Note"
    val perfTrimActiveTag: String get() = "Trim ON"
    val perfTrimRangeFmt: String get() = "Window: %ds – %ds (total %ds)"
    val perfDistributionTag: String get() = "Dist"
    val perfLogsEmpty: String get() = "No shell/event logs recorded for this session."
    val perfThreadStatsTitle: String get() = "Thread statistics"
    val perfThreadStatsDesc: String get() = "View thread load statistics"
    val perfThreadStatsCountFmt: String get() = "%d active threads captured"
    val perfThreadStatsEmptyHint: String get() = "Per-thread CPU stats require recording via the Global Floating Pill (Root) so /proc/<pid>/task is accessible."
    val perfVsSelectTitle: String get() = "Compare with another session (VS)"
    val perfShareTitle: String get() = "Share Performance Report"
    val perfShareBtn: String get() = "Share"
    val perfExportBtn: String get() = "Export PNG"
    val perfExportSavedFmt: String get() = "Saved report: %s"
    val perfExportFailed: String get() = "Failed to export performance report"

    // Recents Corner RAM Info
    val featRecentsRamTitle: String get() = "Recents Corner RAM Info"
    val featRecentsRamDesc: String get() = "Shows live used / total RAM right in the corner of the OriginOS Recents screen (supports Top-Right, Top-Left, and Bottom corners, multiple formats & styles, and instant live refresh)."
    val featRecentsRamLsposedHint: String get() = "Requires LSPosed • Scope: Launcher (com.bbk.launcher2)"
    val recentsRamPositionSection: String get() = "Corner Position"
    val recentsRamPosTopRight: String get() = "Top Right"
    val recentsRamPosTopLeft: String get() = "Top Left"
    val recentsRamPosBottomRight: String get() = "Bottom Right"
    val recentsRamPosBottomLeft: String get() = "Bottom Left"
    val recentsRamFormatSection: String get() = "Display Format"
    val recentsRamFmtUsedTotal: String get() = "8.4 / 16 GB"
    val recentsRamFmtUsedTotalPct: String get() = "8.4 / 16 GB · 52%"
    val recentsRamFmtRamPrefix: String get() = "RAM 8.4 / 16 GB"
    val recentsRamFmtFreeTotal: String get() = "Free 7.6 / 16 GB"
    val recentsRamStyleSection: String get() = "Appearance & Behavior"
    val recentsRamStylePill: String get() = "Frosted Glass"
    val recentsRamStyleProgress: String get() = "Progress Bar"
    val recentsRamStyleMinimal: String get() = "Minimal"
    val recentsRamRoundTotalTitle: String get() = "Round total RAM to spec"
    val recentsRamRoundTotalDesc: String get() = "Shows marketed RAM (e.g. 16 GB) instead of kernel-usable RAM (e.g. 15.1 GB)."
    val recentsRamColorByLoadTitle: String get() = "Color indicator by load"
    val recentsRamColorByLoadDesc: String get() = "Turns green (<70%), amber (70–85%), or red (≥85%) depending on RAM usage."
    val recentsRamTuningSection: String get() = "Size & Fine-Tuning"
    val recentsRamTextSizeLabel: String get() = "Text size"
    val recentsRamBgAlphaLabel: String get() = "Background opacity"
    val recentsRamOffsetXLabel: String get() = "Horizontal offset"
    val recentsRamOffsetYLabel: String get() = "Vertical offset"
    val recentsRamNote: String get() = "Changes apply live in Launcher without restarting (OriginOS 5 / 6 / 7). Bottom positions automatically align beside the Clear All button and shift up if space is tight."
}

object VietnameseStrings : AppStrings {
    override val appName = "OriginHooks"
    override val tabHome = "Trang chủ"
    override val tabFeatures = "Tính năng"
    override val tabSettings = "Cài đặt"
    override val tabExtras = "Khác"
    override val extrasHooksSection = "Tiện ích Hook bổ sung"
    override val extrasKsuHideTitle = "Fake Root Vĩnh Viễn (KSU)"
    override val extrasKsuHideSubtitle = "Ẩn nhãn Chế độ Jailbreak & Tuỳ chỉnh trong FinaSU, KernelSU, KSUNext, SukiSU, BakaSU, YukiSU..."
    override val extrasKsuHideDesc = "Chỉ fake hiển thị giao diện trên màn hình chính của trình quản lý root họ KernelSU để ẩn nhãn Chế độ Jailbreak (Late-load) và Tuỳ chỉnh (Custom LKM). Toàn bộ cơ chế Temp Root, Khởi động lại mềm (Soft Reboot) và cảnh báo AVB khi flash phân vùng vẫn giữ nguyên 100%."
    override val extrasKsuHideNote = "• Hỗ trợ: FinaSU, KernelSU, KernelSU-Next, SukiSU-Ultra, ReSukiSU, BakaSU, YukiSU, RKSU, MKSU, KOWSU, WildKSU và các bản đổi tên gói.\n• Cách kích hoạt: Bật công tắc phía trên → vào LSPosed → mở OriginHooks → tick đúng app trình quản lý root bạn đang dùng (kể cả bản đổi tên gói) → buộc dừng rồi mở lại trình quản lý.\n• Có thể gỡ bỏ APK KSU-Hide-Jailbreak rời nếu đã cài trước đó."
    override val extrasKsuHideToggleTitle = "Bật Fake Root Vĩnh Viễn"
    override val extrasKsuHideToggleDesc = "Áp dụng ngay khi mở lại trình quản lý root đã cấp Scope trong LSPosed."
    override val extrasKsuHideDetectedSection = "Trình quản lý KSU phát hiện trên máy"
    override val extrasKsuHideNoManagerFound = "Không phát hiện trình quản lý họ KernelSU nào (nếu bạn dùng bản đổi tên gói ẩn, chỉ cần tick app đó trong Scope của OriginHooks trên LSPosed)."
    override val extrasKsuHideScopeGranted = "Đã cấp Scope"
    override val extrasKsuHideScopeMissing = "Chưa tick Scope"
    override val extrasKsuHideForceStopBtn = "Buộc dừng trình quản lý để áp dụng"
    override val extrasKsuHideForceStopDone = "Đã buộc dừng trình quản lý — mở lại để xem kết quả"
    override val extrasKsuHideWarningTitle = "Cảnh báo quan trọng"
    override val extrasKsuHideWarningBody = "Đây CHỈ là fake hiển thị trên giao diện trong ứng dụng — thiết bị vẫn đang chạy Temp Root (bootloader bị khóa). TUYỆT ĐỐI KHÔNG flash hoặc ghi đè bất kỳ phân vùng nào (boot, init_boot, vendor_boot...) nếu không máy sẽ bị BRICK. Hãy tự chịu trách nhiệm khi sử dụng."
    override val extrasAppsSection = "Ứng dụng bổ trợ (APK)"
    override val extrasModulesSection = "Module TempRoot (ZIP)"
    override val extrasPurposeSection = "Công dụng & Lưu ý"
    override val extrasDownloadSection = "Liên kết & Tải xuống"
    override val extrasGithubLinkLabel = "Liên kết GitHub"
    override val extrasDownloadBtn = "Tải xuống từ GitHub"
    override val extrasDownloadingBtn = "Đang tải xuống..."
    override val extrasOpenBrowserBtn = "Mở liên kết trên trình duyệt"
    override val extrasDownloadSuccess = "Đã tải vào Download/"
    override val extrasDownloadFailed = "Tải xuống thất bại"
    override val extrasApkBadge = "APK · GitHub"
    override val extrasModuleBadge = "Module ZIP"
    override val extrasGameCubeTitle = "GameCube Unlock by Koskori"
    override val extrasGameCubeSubtitle = "Mở khóa MONSTER+, nội suy khung hình, VSR & chống bóp nhiệt"
    override val extrasGameCubeDesc = "Module LSPosed chuyên dụng cho máy vivo / iQOO chạy OriginOS 5 & 6. Hỗ trợ mở khóa chế độ MONSTER+, nội suy khung hình (MEMC), siêu độ phân giải (VSR), SuperGyro, bảng điều khiển GPU, hồ sơ riêng theo từng game và chống bóp nhiệt đa tầng (System / GameWatch / PEM)."
    override val extrasGameCubeNote = "Phiên bản 0.1.42 (PD2463 v2 · ~5.2 MB). Bấm tải xuống để tải tệp APK trực tiếp từ GitHub về máy, cài đặt và bật trong LSPosed (tích GameCube, GameWatch, Khung hệ thống, PEM).\n\n• Hướng dẫn bật Chế độ nâng cao (Bypass): Mở GameCube Unlock và nhấn nhiều lần vào tên tác giả để mở khóa Chế độ nâng cao, sau đó bật chế độ Bypass.\n• Lưu ý: Tính năng có thể không tương thích với tất cả các dòng máy."
    override val extrasAboutPhoneTitle = "About Phone Studio (@huyzxr)"
    override val extrasAboutPhoneSubtitle = "Tùy biến Giới thiệu điện thoại, ảnh/video nền, thông số, LED RGB & pin 100%"
    override val extrasAboutPhoneDesc = "Module LSPosed phong cách iOS cho OriginOS 5, 6 & 7 (vivo / iQOO): nền video/ảnh lặp 0ms + cắt xoay kiểu iOS, tùy chỉnh 6/6 thông số máy, logo Dual-RGB / Dual-PNG, thẻ Tài khoản Vivo kính mờ + viền RGB, và giả lập dung lượng pin tối đa (50%–100%). Hỗ trợ 4 ngôn ngữ (VI / EN / 中文 / RU)."
    override val extrasAboutPhoneNote = "Tự động kiểm tra bản phát hành mới nhất trực tiếp từ GitHub (huyzxr/About-Phone). Tải APK, cài đặt và bật trong LSPosed (tích Cài đặt, Tài khoản Vivo, Quản lý pin)."
    override val extrasUpdateSection = "Cập nhật từ GitHub"
    override val extrasInstalledVerLabel = "Phiên bản đã cài"
    override val extrasLatestVerLabel = "Mới nhất trên GitHub"
    override val extrasNotInstalledLabel = "Chưa cài đặt"
    override val extrasCheckUpdateBtn = "Kiểm tra cập nhật"
    override val extrasCheckingUpdateBtn = "Đang kiểm tra..."
    override val extrasUpdateAvailableLabel = "Có bản mới"
    override val extrasUpToDateLabel = "Đã là bản mới nhất"
    override val extrasUpdateCheckFailed = "Không kiểm tra được cập nhật"
    override val extrasDownloadLatestBtn = "Tải bản mới nhất từ GitHub"
    override val extrasCompanionApkLabel = "Ứng dụng đi kèm (APK · GitHub)"
    override val extrasDownloadCompanionApkBtn = "Tải xuống APK đi kèm từ GitHub"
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
    override val guideCompatDesc = "• OriginOS 6 (Android 16): Hỗ trợ đầy đủ 29/29 tính năng.\n• OriginOS 5 (Android 15): Hỗ trợ 28/29 tính năng (riêng \"Bàn làm việc Origin\" chỉ có trên OriginOS 6 và sẽ tự ẩn/bỏ qua an toàn trên máy OS 5)."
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
    override val featurePreviewBtn = "Xem trước"
    override val featurePreviewHint = "Ảnh chụp/video minh họa tính năng này."
    override val featurePreviewLoading = "Đang tải xem trước…"
    override val featurePreviewEmptyTitle = "Chưa có xem trước"
    override val featurePreviewEmptyDesc = "Thêm ảnh hoặc video ngắn vào assets/previews/{id}/ (ví dụ 1.webp, 2.png, preview.mp4)."
    override val featurePreviewScreenshot = "Ảnh chụp"
    override val featurePreviewVideo = "Video"
    override val featurePreviewNoScreenshot = "Chưa có ảnh chụp cho tính năng này."
    override val featurePreviewVideoError = "Không thể tải video xem trước."
    override val featurePreviewImageError = "Không thể tải ảnh xem trước."
    override val featurePreviewAutoCaption = "Minh họa tự động — xem trước trực tiếp"
    override val futureExtensibleNote = "Bấm vào từng dòng để tùy chỉnh riêng."
    override val filterAll = "Tất cả"
    override val filterEnabled = "Đang bật"
    override val catDevTest = "Dev Test"
    override val devTestOk = "Hoàn thiện"
    override val devTestFail = "Lỗi"
    override val devTestUntested = "Chưa test"
    override val devTestAll = "Tất cả"
    override val devTestNote = "Ghi chú"
    override val devTestNoteTitle = "Ghi chú Dev Test"
    override val devTestNoteHint = "Mô tả nhanh lỗi hoặc trạng thái (tùy chọn)..."
    override val devTestClearNote = "Xóa"
    override val devTestSave = "Lưu"
    override val devTestCopyReport = "Sao chép"
    override val devTestCopiedToast = "Đã sao chép & lưu file báo cáo Dev Test"
    override val devTestSavedPathHint = "Tự lưu tại"
    override val catUiEffects = "Giao diện & Hiệu ứng"
    override val catStatusBar = "Thanh trạng thái"
    override val catIsland = "Đảo Island"
    override val catLauncher = "Màn hình chính"
    override val catSystemNetwork = "Hệ thống & Mạng"
    override val catCnRestrictions = "Gỡ giới hạn ROM CN"
    override val catGesturesAi = "Cử chỉ & AI"
    override val catCharging = "Sạc"
    override val featureSearchHint = "Tìm tính năng hoặc gói đích..."
    override val featureSearchBtnDesc = "Tìm kiếm tính năng"
    override val featureNoMatch = "Không có tính năng nào phù hợp."
    override val featureOpenSettings = "Mở cài đặt"

    override val featSmartShotTitle = "Giữ hiển thị thao tác chạm"
    override val featSmartShotDesc = "Không bị tự tắt dấu chấm chạm trên màn hình mỗi khi bạn quay màn hình xong hoặc khởi động lại máy."
    override val featSmartShotLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.smartshot"
    override val ssEditorTitle = "Giữ hiển thị thao tác chạm"
    override val ssBootSection = "Khởi động lại máy"
    override val ssAutoEnableBootTitle = "Tự động bật khi khởi động lại"
    override val ssAutoEnableBootDesc = "Tự động bật lại dấu chấm hiển thị thao tác chạm sau mỗi lần khởi động lại máy."
    override val ssAutoEnableNeedSystemScope = "Tùy chọn này cần cấp thêm phạm vi Khung hệ thống (system) trong LSPosed."
    override val ssStatusSection = "Trạng thái hiện tại"
    override val ssCurrentShowTouchesLabel = "Hiển thị thao tác chạm"
    override val ssStateOn = "Đang bật"
    override val ssStateOff = "Đang tắt"
    override val ssProtectionNote = "Ngăn trình quay màn hình S-capture tự động tắt mục \"Hiển thị thao tác chạm\" mỗi khi mở hoặc quay màn hình xong."

    override val featTouchDotTitle = "Tùy biến điểm chạm (TouchDot)"
    override val featTouchDotDesc = "Thay chấm trắng chạm màn hình bằng ảnh, ảnh động GIF hoặc biểu tượng tùy thích, hỗ trợ tự xóa nền và áp dụng ngay."
    override val featTouchDotLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"

    override val featBgNetTitle = "Tắt chặn mạng nền khi tắt màn hình"
    override val featBgNetDesc = "Giữ kết nối mạng ổn định cho các ứng dụng tải file, đồng bộ hoặc chạy ngầm khi bạn tắt màn hình. Bật/tắt có hiệu lực ngay."
    override val featBgNetLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"

    override val featCnGmsTitle = "Mở khóa dịch vụ Google (CN GMS)"
    override val featCnGmsDesc = "Mở khóa đầy đủ Google Play và dịch vụ Google trên ROM nội địa Trung Quốc mà không cần cài thêm module ZIP rời."
    override val featCnGmsLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) • Cần khởi động lại sau khi đổi"
    override val cnGmsEditorTitle = "Mở khóa CN GMS"
    override val cnGmsStatusSection = "Kiểm tra trực tiếp hệ thống"
    override val cnGmsOverallLabel = "Trạng thái CN GMS"
    override val cnGmsUnlocked = "Đã mở khóa"
    override val cnGmsRestricted = "Đang bị giới hạn"
    override val cnGmsFeatureHidden = "Đã gỡ giới hạn Google nội địa"
    override val cnGmsFeaturePresent = "Vẫn đang bị giới hạn (hãy bật công tắc và khởi động lại máy)"
    override val cnGmsNoteSection = "Lưu ý"
    override val cnGmsRebootNote = "Hệ thống chỉ kiểm tra cấu hình Google một lần lúc khởi động máy. Sau khi bật hoặc tắt, hãy khởi động lại máy 1 lần để có hiệu lực. Khi đã báo \"Đã mở khóa\", bạn có thể gỡ module mở khóa GMS cũ."

    override val featBlockOtaTitle = "Chặn cập nhật hệ thống (OTA)"
    override val featBlockOtaDesc = "Ngăn máy tự kiểm tra, tải về hoặc nhắc cập nhật phần mềm Vivo ngoài ý muốn mà không làm sai thông tin phiên bản máy."
    override val featBlockOtaLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.bbk.updater (tùy chọn thêm com.vivo.daemonService)"
    override val otaEditorTitle = "Chặn cập nhật Vivo OTA"
    override val otaVersionSection = "Xem trước phiên bản OTA"
    override val otaRealVersionLabel = "Phiên bản hệ thống hiện tại"
    override val otaForgedVersionLabel = "Phiên bản báo cho Cập nhật"
    override val otaLegacyModuleDetectedNote = "Phát hiện máy đang dùng module chặn OTA cũ (phiên bản kết thúc bằng .999). Sau khi bật tính năng này, bạn có thể gỡ module cũ rồi khởi động lại để máy hiện đúng phiên bản thật."
    override val otaExtraNotifSection = "Chặn thông báo hệ thống phụ"
    override val otaBlockSpaceNotifTitle = "Ẩn thông báo dung lượng dữ liệu"
    override val otaBlockSpaceNotifDesc = "Ẩn các cảnh báo dung lượng dữ liệu bất thường từ hệ thống."
    override val otaBlockDeviceNotifTitle = "Ẩn thông báo lỗi thiết bị"
    override val otaBlockDeviceNotifDesc = "Ẩn các cảnh báo bất thường thiết bị từ hệ thống Vivo."
    override val otaDaemonScopeHint = "Để 2 tùy chọn ẩn thông báo phụ hoạt động đầy đủ, nên cấp thêm phạm vi com.vivo.daemonService trong LSPosed."
    override val otaNoteSection = "Lưu ý"
    override val otaApplyNote = "Chỉ tác động riêng ứng dụng Cập nhật hệ thống nên không làm sai tên phiên bản trong Cài đặt hay ứng dụng khác. Sau khi bật/tắt, bấm nút Buộc dừng bên dưới để áp dụng ngay."

    override val bgNetEditorTitle = "Tắt chặn mạng nền"
    override val bgNetStatusSection = "Trạng thái hiện tại"
    override val bgNetStateLabel = "Tắt chặn mạng nền"
    override val bgNetScopeLabel = "Phạm vi Khung hệ thống"
    override val bgNetScopeReady = "Đã cấp (system)"
    override val bgNetScopeMissing = "Chưa cấp"
    override val bgNetNoteSection = "Lưu ý"
    override val bgNetDetailNote = "Ngăn OriginOS tự ngắt kết nối mạng của các ứng dụng đang chạy ngầm khi khóa màn hình. Bật hoặc tắt công tắc sẽ có hiệu lực ngay lập tức mà không cần khởi động lại."
    override val actionForceStopSmartShot = "Buộc dừng S-capture (com.vivo.smartshot)"
    override val actionForceStopOta = "Buộc dừng Cập nhật hệ thống"
    override val actionForceStopSystemUi = "Buộc dừng Giao diện hệ thống (SystemUI)"
    override val actionForceStopSentPrefix = "Đã buộc dừng:"
    override val sysUiRestartCooldownFmt = "Vui lòng đợi %ds trước khi khởi động lại System UI để tránh LSPosed vào chế độ an toàn."
    override val actionForceStopFallbackToast = "Chưa cấp phạm vi system — đã mở Thông tin ứng dụng để bạn bấm Buộc dừng."
    override val actionLiveEffectBtn = "Áp dụng tức thì (không cần buộc dừng)"
    override val actionLiveEffectDialogTitle = "Không cần buộc dừng hay khởi động lại"
    override val bgNetLiveEffectDialogMsg = "Tính năng này can thiệp trực tiếp trong bộ nhớ system_server và có hiệu lực ngay lập tức khi bạn gạt bật/tắt công tắc. Bạn không cần buộc dừng ứng dụng nào và cũng không cần khởi động lại máy."
    override val actionNeedRebootBtn = "Cần khởi động lại máy để áp dụng"
    override val actionSoftRebootSubLabel = "Bấm vào đây để khởi động lại mềm"
    override val actionNeedRebootDialogTitle = "Khởi động lại mềm"
    override val actionSoftRebootJokeMsg = "Vào quản lý root - góc bên phải trên cùng - chọn khởi động lại mềm. Chứ nút này bấm cho vui :))"
    override val homePendingApplyTitle = "Thay đổi chờ áp dụng"
    override val homePendingApplySubtitleFmt = "%d tính năng đã thay đổi — áp dụng để có hiệu lực"
    override val homePendingApplyRestartFmt = "Khởi động lại %s"
    override val homePendingApplyReboot = "Cần khởi động lại thiết bị"
    override val homePendingApplyRestartAction = "Khởi động lại"
    override val homePendingApplyRebootAction = "Cách khởi động lại"
    override val homePendingApplyDismiss = "Đóng"
    override val cnGmsNeedRebootDialogMsg = "Tính năng này không cần buộc dừng ứng dụng.\n\nPackageManagerService chỉ đọc danh sách feature của SystemConfig đúng 1 lần lúc khởi động. Sau khi bật hoặc tắt công tắc Mở khóa CN GMS, hãy khởi động lại máy 1 lần để có hiệu lực."

    override val featAiHistoryTitle = "Tùy chỉnh nút AI (Trung tâm thông báo)"
    override val featAiHistoryDesc = "Đổi nút góc trên bên phải Trung tâm thông báo từ Trình gợi nhắc AI sang mở Lịch sử thông báo, phím tắt Cài đặt hoặc bất kỳ ứng dụng nào bạn chọn (OS 5 & 6)."
    override val featAiHistoryLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val aiHistoryEditorTitle = "Tùy chỉnh nút AI"
    override val aiHistoryStateLabel = "Tùy chỉnh nút AI góc phải"
    override val systemUiScopeLabel = "Phạm vi Giao diện hệ thống"
    override val systemUiScopeReady = "Đã cấp (com.android.systemui)"
    override val aiHistoryDetailNote = "Đổi chức năng của nút AI ở góc trên bên phải Trung tâm thông báo sang mở Lịch sử thông báo, các mục Cài đặt nhanh, ứng dụng hoặc Activity bất kỳ bạn muốn — áp dụng ngay lập tức."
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
    override val aiBtnActionCustomApp = "Mở ứng dụng / Activity tùy chỉnh..."
    override val aiBtnPickAppTitle = "Ứng dụng / Activity sẽ mở"
    override val aiBtnPickAppUnset = "Chưa chọn ứng dụng / Activity — nhấn để chọn"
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

    override val featDevNotifTitle = "Chặn thông báo hệ thống"
    override val featDevNotifDesc = "Mở khóa nút tắt thông báo cho các ứng dụng hệ thống vốn bị ẩn, chặn nhanh các cảnh báo phiền (Nhà phát triển, USB, VPN, chạy nền...) và lọc theo từ khóa."
    override val featDevNotifLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val devNotifEditorTitle = "Thông báo hệ thống"
    override val devNotifStateLabel = "Kiểm soát thông báo hệ thống"
    override val devNotifTargetLabel = "Quy tắc đang bật"
    override val devNotifDetailNote = "Mở khóa công tắc tắt thông báo bị làm mờ cho mọi ứng dụng hệ thống trong Cài đặt, đồng thời chặn triệt để các thông báo phiền theo nhóm, từ khóa hoặc chạm 1 lần vào 30 thông báo gần nhất (hỗ trợ cả OriginOS 5 & 6)."
    override val devNotifLiveEffectDialogMsg = "Mọi quy tắc chặn đều có hiệu lực ngay lập tức sau khi bật/tắt. Nếu đây là lần đầu cập nhật, hãy khởi động lại mềm 1 lần để nạp đầy đủ."
    override val sysNotifUnlockSection = "Mở khóa trong Cài đặt & An toàn"
    override val sysNotifUnlockTitle = "Mở khóa gạt tắt thông báo trong Cài đặt gốc"
    override val sysNotifUnlockDesc = "Gỡ khóa bị làm mờ để bạn tự gạt tắt thông báo của các ứng dụng hệ thống như Hệ thống Android, Bảo mật iQOO, Không làm phiền..."
    override val sysNotifProtectCriticalTitle = "Bảo vệ cuộc gọi & báo thức"
    override val sysNotifProtectCriticalDesc = "Không bao giờ để bộ lọc nhóm hay từ khóa chặn nhầm cuộc gọi đến hoặc báo thức."
    override val sysNotifPresetsSection = "Chặn nhanh thông báo phiền"
    override val sysNotifDevModeTitle = "Cảnh báo Tùy chọn nhà phát triển"
    override val sysNotifDevModeDesc = "Ẩn thông báo \"Tùy chọn nhà phát triển đã được bật\" và thanh cảnh báo phía trên màn hình."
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

    override val featCtsTitle = "Circle to Search & Dịch màn hình"
    override val featCtsDesc = "Khoanh tròn để tìm kiếm hoặc dịch trực tiếp ngay trên màn hình bằng cách giữ thanh cử chỉ đáy, vuốt góc trái bên dưới hoặc giữ nút nguồn gọi Gemini."
    override val featCtsLsposedHint = "Yêu cầu LSPosed • Phạm vi: system, com.android.systemui, com.vivo.upslide, Google App"
    override val ctsEditorTitle = "Circle to Search"
    override val ctsGestureSection = "Cử chỉ & Phím tắt"
    override val ctsGestureHoldTitle = "Giữ thanh cử chỉ đáy / phím Home"
    override val ctsGestureHoldDesc = "Nhấn giữ giữa thanh điều hướng đáy (hoặc phím Home) để gọi Circle to Search."
    override val ctsCornerSwipeTitle = "Vuốt từ góc trái bên dưới lên"
    override val ctsCornerSwipeDesc = "Vuốt lên từ góc trái bên dưới để mở Circle to Search (thay thế cử chỉ cửa sổ nhỏ ở góc trái)."
    override val ctsPowerGeminiTitle = "Giữ nút nguồn gọi Gemini thay Jovi"
    override val ctsPowerGeminiDesc = "Nhấn giữ nút nguồn sẽ mở Google Assistant / Gemini thay vì Jovi (cần đặt Google làm trợ lý mặc định)."
    override val ctsDelayTitle = "Độ trễ kích hoạt"
    override val ctsDelayDesc = "Tăng độ trễ (vd. 200–400 ms) nếu cần đợi đóng bảng Cài đặt nhanh trước khi quét màn hình."
    override val ctsGoogleSection = "Google App"
    override val ctsLiveTranslateTitle = "Mở khóa Dịch trực tiếp (Live Translate)"
    override val ctsLiveTranslateDesc = "Tự động mở khóa nút Dịch trực tiếp toàn màn hình ngay trong Circle to Search."
    override val ctsDeviceSpoofTitle = "Giả lập máy Pixel 9 Pro XL"
    override val ctsDeviceSpoofDesc = "Giả lập tên máy thành Pixel 9 Pro XL riêng bên trong Google App nếu bị ẩn tính năng Circle to Search."
    override val ctsScopeSection = "Trạng thái phạm vi LSPosed"
    override val ctsScopeOk = "Đã bật"
    override val ctsTestTriggerBtn = "Thử mở Circle to Search ngay"
    override val ctsTriggeredToast = "Đã gửi lệnh mở Circle to Search"
    override val ctsTriggerFailToast = "Chưa sẵn sàng — hãy bật phạm vi system và khởi động lại máy"
    override val ctsDetailNote = "Tích đủ 4 phạm vi bên trên trong LSPosed, gỡ bỏ app OriginCTS / MiCTS cũ (nếu có) rồi khởi động lại máy 1 lần. Bạn cũng có thể thêm ô \"Circle to Search\" vào Trung tâm điều khiển."
    override val ctsNeedRebootDialogMsg = "Sau khi bật tính năng này và tích đủ 4 phạm vi trong LSPosed (gỡ app OriginCTS / MiCTS cũ nếu có), hãy khởi động lại máy 1 lần để sử dụng."

    override val featFcmTitle = "FCMFix — Sửa chậm thông báo"
    override val featFcmDesc = "Giúp nhận tin nhắn và cuộc gọi đến kịp thời từ Messenger, Zalo, Telegram... mà vẫn tiết kiệm pin và giữ nguyên 3/3 chứng nhận Google Play."
    override val featFcmLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val fcmEditorTitle = "FCMFix — Sửa chậm thông báo"
    override val fcmOriginOsSection = "Tối ưu cho OriginOS"
    override val fcmVivoBypassTitle = "Cho phép nhận thông báo khi app đóng"
    override val fcmVivoBypassDesc = "Bỏ qua chặn tự khởi chạy và tường lửa của ROM nội địa khi có tin nhắn/cuộc gọi gửi tới."
    override val fcmUnfreezeTitle = "Tự đánh thức ứng dụng đang bị ngủ đông"
    override val fcmUnfreezeDesc = "Tự động đánh thức ứng dụng ngay khi có tin nhắn đến để không bị trễ thông báo."
    override val fcmKeepNotifTitle = "Giữ thông báo khi vuốt xóa đa nhiệm"
    override val fcmKeepNotifDesc = "Không tự xóa thông báo của ứng dụng đã chọn khi bạn vuốt đóng app khỏi màn hình gần đây."
    override val fcmAllowForceStopWakeTitle = "Vẫn nhận tin nhắn & cuộc gọi sau khi Buộc dừng"
    override val fcmAllowForceStopWakeDesc = "Vẫn đóng ứng dụng để giải phóng RAM khi bạn bấm Buộc dừng, nhưng cho phép đánh thức lại mỗi khi có tin nhắn hoặc cuộc gọi mới."
    override val fcmGmsSection = "Kết nối & Nhịp tim Google (Tùy chọn)"
    override val fcmOptionalScopeMissing = "Chưa bật (tùy chọn)"
    override val fcmGmsFixTitle = "Giữ kết nối Google luôn ổn định"
    override val fcmGmsFixDesc = "Giữ nhịp kết nối thông báo đều đặn hơn (chỉ dùng nếu bạn tự tích thêm phạm vi Dịch vụ Google Play)."
    override val fcmHeartbeatTitle = "Chu kỳ kiểm tra kết nối"
    override val fcmReconnectTitle = "Chu kỳ kết nối lại"
    override val fcmIntervalDefault = "Mặc định hệ thống"
    override val fcmReconnectNowBtn = "Kết nối lại thông báo ngay"
    override val fcmReconnectSentToast = "Đã gửi lệnh kết nối lại thông báo"
    override val fcmReconnectFailToast = "Chưa sẵn sàng — cần cấp phạm vi system"
    override val fcmAppsSection = "Ứng dụng cần nhận thông báo kịp thời"
    override val fcmSelectedSuffix = "đã chọn"
    override val fcmSearchHint = "Tìm theo tên ứng dụng..."
    override val fcmOnlyFcmAppsTitle = "Chỉ hiện ứng dụng hỗ trợ thông báo đẩy"
    override val fcmOnlyFcmAppsDesc = "Lọc nhanh các ứng dụng chat, mạng xã hội, ngân hàng... (ứng dụng bạn đã chọn luôn hiển thị)."
    override val fcmLoadingApps = "Đang tải danh sách ứng dụng..."
    override val fcmNoAppsFound = "Không tìm thấy ứng dụng phù hợp."
    override val fcmDetailNote = "Sau khi bật và khởi động lại mềm 1 lần đầu tiên, mọi thay đổi danh sách ứng dụng hoặc tùy chọn bên trên đều có hiệu lực ngay. Không cần tích Dịch vụ Google Play trong LSPosed để giữ trọn chứng nhận Google Play Integrity."
    override val fcmNeedRebootDialogMsg = "Lần đầu tiên bật FCMFix cần khởi động lại mềm 1 lần. Sau đó mọi thay đổi danh sách ứng dụng hoặc công tắc bên trong sẽ áp dụng ngay lập tức."

    override val featClipTitle = "Khung xem trước & sửa Clipboard"
    override val featClipDesc = "Hiện bảng xem trước gọn gàng ở góc dưới khi sao chép văn bản hoặc ảnh (kiểu Pixel), chạm để chỉnh sửa nhanh, chia sẻ và tự che mật khẩu."
    override val featClipLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val clipEditorTitle = "Xem trước Clipboard"
    override val clipStateLabel = "Bảng xem trước khi sao chép"
    override val clipDetailNote = "Bật lại khung xem trước sao chép gốc của Android vốn bị ẩn trên ROM nội địa. Không cần quyền Trợ năng, không tốn pin và áp dụng ngay khi bật/tắt."

    override val featLauncherTitle = "Mở khóa Launcher bên thứ 3"
    override val featLauncherDesc = "Cho phép đặt Nova, Lawnchair, Niagara... làm màn hình chính mặc định trên ROM nội địa mà không bị chặn hay tự đổi về màn hình chính gốc."
    override val featLauncherLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val launcherEditorTitle = "Mở khóa Launcher bên thứ 3"
    override val launcherStateLabel = "Cho phép đổi màn hình chính mặc định"
    override val launcherDetailNote = "Gỡ giới hạn khóa màn hình chính mặc định trên ROM nội địa để bạn thoải mái dùng bất kỳ Launcher nào như trên bản quốc tế."

    override val featDomesticTitle = "Chặn chuyển hướng V-Appstore & cảnh báo CN"
    override val featDomesticDesc = "Giữ link tải ứng dụng mở đúng Google Play thay vì tự nhảy sang V-Appstore Trung Quốc, đồng thời bỏ các bảng hỏi xác minh phiền khi cài app."
    override val featDomesticLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val domesticEditorTitle = "Chặn chuyển hướng & cảnh báo CN"
    override val domesticOptionsSection = "Tùy chọn chặn nội địa"
    override val domesticBlockAppStoreTitle = "Chặn tự nhảy sang V-Appstore"
    override val domesticBlockAppStoreDesc = "Ngăn hệ thống tự chuyển các đường dẫn tải ứng dụng sang cửa hàng ứng dụng nội địa Trung Quốc."
    override val domesticPreferPlayStoreTitle = "Ưu tiên mở thẳng Google Play Store"
    override val domesticPreferPlayStoreDesc = "Tự động mở link tải ứng dụng bằng Google Play Store nếu đã cài trên máy."
    override val domesticSkipAdbVerifyTitle = "Bỏ hộp thoại xác minh cài qua ADB"
    override val domesticSkipAdbVerifyDesc = "Không hiện bảng hỏi xác nhận lặp lại mỗi khi cài file APK từ máy tính qua ADB."
    override val domesticSkipAppListWarnTitle = "Ẩn cảnh báo đọc danh sách ứng dụng"
    override val domesticSkipAppListWarnDesc = "Bỏ qua bảng cảnh báo lặp đi lặp lại khi ứng dụng xin quyền kiểm tra danh sách app đã cài."
    override val domesticDetailNote = "Tất cả tùy chọn có hiệu lực ngay khi bật/tắt (chỉ cần khởi động lại mềm 1 lần sau khi mới cài ứng dụng)."

    override val featCallBannerTitle = "Thông báo cuộc gọi thu gọn (Zalo / Messenger)"
    override val featCallBannerDesc = "Khi đang dùng máy, cuộc gọi đến từ Zalo, Messenger, Telegram... sẽ hiện dạng thanh nhỏ gọn ở trên cùng thay vì che kín màn hình."
    override val featCallBannerLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val callBannerEditorTitle = "Thông báo cuộc gọi thu gọn"
    override val callBannerStateLabel = "Thu gọn cuộc gọi khi đang mở máy"
    override val callBannerOptionsSection = "Phạm vi ứng dụng gọi"
    override val callBannerAllAppsTitle = "Áp dụng cho mọi ứng dụng gọi"
    override val callBannerAllAppsDesc = "Bao gồm Zalo, Messenger, Telegram, WhatsApp, Discord và các ứng dụng gọi khác (không ảnh hưởng Báo thức)."
    override val callBannerDetailNote = "Khi màn hình đang tắt hoặc đang khóa, cuộc gọi đến vẫn hiện toàn màn hình bình thường để tránh lỡ cuộc gọi. Riêng với Zalo, hãy tắt quyền \"Hiển thị cửa sổ bật lên trong nền\" trong Thông tin ứng dụng Zalo để thanh thu gọn hoạt động ổn định."

    override val featWbTitle = "Bàn làm việc Origin (Workbench)"
    override val featWbDesc = "Mở khóa chế độ đa nhiệm chia nhiều khung kiểu máy gập ngay trên điện thoại thường (dành cho OriginOS 6)."
    override val featWbLsposedHint = "Yêu cầu LSPosed • Phạm vi: system, com.android.systemui, com.bbk.launcher2, com.vivo.upslide, com.android.settings"
    override val featWbOs6Restriction = "Yêu cầu OriginOS 6 trở lên"
    override val wbEditorTitle = "Bàn làm việc Origin"
    override val wbOptionsSection = "Tùy chỉnh hiển thị"
    override val wbShowExitBtnTitle = "Hiện nút \"Thoát khỏi bàn làm việc\""
    override val wbShowExitBtnDesc = "Giữ nút thoát nhanh ở góc trên bên phải (tắt nếu muốn gọn màn hình — vẫn thoát được qua thanh trên đầu cửa sổ)."
    override val wbKeepSideAppsTitle = "Giữ app thanh bên chạy ngầm (Multi-Resume)"
    override val wbKeepSideAppsDesc = "Ngăn hệ thống tự tạm dừng (ForceInvisible) các ứng dụng ở cột bên/hàng trên khi bạn chuyển sang ứng dụng khác trong Bàn làm việc."
    override val wbFilterSection = "Lọc ứng dụng"
    override val wbFilterModeTitle = "Phạm vi kích hoạt"
    override val wbFilterModeAll = "Mọi ứng dụng"
    override val wbFilterModeBlacklist = "Danh sách đen"
    override val wbFilterModeWhitelist = "Danh sách trắng"
    override val wbFilterAllDesc = "Bàn làm việc có thể kích hoạt ở mọi ứng dụng (mặc định)."
    override val wbFilterBlacklistDesc = "Chặn cử chỉ góc và lệnh mở Bàn làm việc trong các app đã chọn (vd: game). Có hiệu lực ngay không cần khởi động lại."
    override val wbFilterWhitelistDesc = "Chỉ cho phép kích hoạt Bàn làm việc trong các app đã chọn. Phím tắt màn hình chính / nút Mở ngay vẫn hoạt động. Có hiệu lực ngay không cần khởi động lại."
    override val wbFilterBlacklistEntryTitle = "Ứng dụng bị chặn (Danh sách đen)"
    override val wbFilterBlacklistEntryDesc = "Chọn game hoặc ứng dụng không muốn kích hoạt Bàn làm việc"
    override val wbFilterWhitelistEntryTitle = "Ứng dụng được phép (Danh sách trắng)"
    override val wbFilterWhitelistEntryDesc = "Chọn các ứng dụng cho phép kích hoạt Bàn làm việc"
    override val wbFilterSelectedCountFmt = "Đã chọn %d"
    override val wbFilterNoneSelected = "Chưa chọn"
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
    override val wbDetailNote = "Chỉ hỗ trợ OriginOS 6 (các bản OriginOS 5 màn phẳng không có sẵn chế độ này). Sau khi bật hoặc tắt, hãy khởi động lại máy 1 lần để áp dụng hoàn chỉnh. Nên gỡ ứng dụng FuckWB rời nếu có."
    override val wbNeedRebootDialogMsg = "Sau khi bật hoặc tắt Bàn làm việc Origin (và gỡ app FuckWB cũ nếu có), hãy khởi động lại máy 1 lần để áp dụng hoàn chỉnh."

    override val featFlagSecureTitle = "Cho phép chụp & quay màn hình"
    override val featFlagSecureDesc = "Chụp ảnh và quay video màn hình ở những ứng dụng bình thường bị chặn hoặc đen màn hình (ngân hàng, tab ẩn danh, chat bí mật...)."
    override val featFlagSecureLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val flagSecureEditorTitle = "Cho phép chụp màn hình"
    override val flagSecureStateLabel = "Gỡ chặn chụp & quay màn hình"
    override val flagSecureOptionsSection = "Quyền riêng tư khi chụp"
    override val flagSecureBlockDetectTitle = "Ẩn việc chụp / quay màn hình với ứng dụng"
    override val flagSecureBlockDetectDesc = "Ngăn ứng dụng phát hiện và gửi cảnh báo khi bạn chụp ảnh hoặc quay video màn hình."
    override val flagSecureDetailNote = "Gỡ giới hạn bảo mật chụp và quay màn hình trên toàn hệ thống. Sau lần khởi động lại đầu tiên, bạn có thể bật/tắt nhanh và áp dụng ngay cho các ứng dụng mở sau đó."
    override val flagSecureLiveEffectDialogMsg = "Bạn có thể bật/tắt ngay lập tức mà không cần khởi động lại hay buộc dừng ứng dụng."

    override val featSilentRebootTitle = "Chặn tự khởi động lại ngầm"
    override val featSilentRebootDesc = "Ngăn máy tự khởi động lại lúc nửa đêm hoặc khi không dùng lâu — rất hữu ích để không bị mất TempRoot (vẫn khởi động lại thủ công bình thường)."
    override val featSilentRebootLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) + tùy chọn com.vivo.sps"
    override val silentRebootEditorTitle = "Chặn tự khởi động lại ngầm"
    override val silentRebootStateLabel = "Chặn tự khởi động lại ngầm"
    override val silentRebootOptionsSection = "Bảo vệ bổ sung"
    override val silentRebootBlockInactivityTitle = "Chặn tự khởi động lại sau 72h khóa máy"
    override val silentRebootBlockInactivityDesc = "Ngăn máy tự khởi động lại nếu bạn để khóa màn hình liên tục quá 3 ngày."
    override val silentRebootDetailNote = "Chặn các lệnh tự khởi động lại ngầm vào ban đêm hoặc theo lịch của Vivo, giúp giữ phiên TempRoot ổn định. Bạn vẫn có thể bấm Khởi động lại thủ công hoàn toàn bình thường."
    override val silentRebootLiveEffectDialogMsg = "Tính năng có hiệu lực ngay khi bật công tắc mà không cần khởi động lại máy."

    override val featMultiFfTitle = "Mở nhiều cửa sổ nổi cùng lúc"
    override val featMultiFfDesc = "Mở đồng thời từ 2 đến 10 cửa sổ nổi mà không bị tự thu nhỏ, kèm tùy chọn khung cửa sổ rộng rãi kiểu máy tính bảng."
    override val featMultiFfLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val multiFfEditorTitle = "Mở nhiều cửa sổ nổi"
    override val multiFfStateLabel = "Mở nhiều cửa sổ nổi"
    override val multiFfOptionsSection = "Tùy chỉnh cửa sổ nổi"
    override val multiFfLimitTitle = "Số cửa sổ nổi tối đa cùng lúc"
    override val multiFfLimitDesc = "Chọn số cửa sổ nhỏ được mở song song trên màn hình (từ 2 đến 10)."
    override val multiFfPadBoundsTitle = "Kích thước cửa sổ rộng kiểu máy tính bảng"
    override val multiFfPadBoundsDesc = "Làm khung cửa sổ nhỏ mặc định rộng rãi hơn khi mở."
    override val multiFfMiniGridTitle = "Tự căn chỉnh cửa sổ nhỏ theo lưới 3 cột"
    override val multiFfMiniGridDesc = "Tự xếp gọn cửa sổ nhỏ theo hàng Phải → Giữa → Trái và nhớ đúng vị trí từng ô khi phóng to rồi thu gọn lại."
    override val multiFfDetailNote = "Hỗ trợ cả OriginOS 5 và OriginOS 6. Sau khi khởi động lại mềm 1 lần đầu, mọi thay đổi giới hạn, kích thước hoặc tự căn chỉnh đều có hiệu lực ngay."

    override val featPrivacyTitle = "Tắt dịch vụ thu thập dữ liệu Vivo"
    override val featPrivacyDesc = "Tắt các dịch vụ đo lường, gửi báo cáo và chạy ngầm không cần thiết của Vivo nội địa để máy nhẹ hơn, mát hơn — có thể bật lại bất cứ lúc nào."
    override val featPrivacyLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val privacyEditorTitle = "Dịch vụ chạy ngầm Vivo"
    override val privacyStateLabel = "Điều khiển dịch vụ hệ thống"
    override val privacyAntiFraudSection = "Chống lừa đảo nội địa (Anti-Fraud)"
    override val privacyAntiFraudTitle = "Tắt thành phần Anti-Fraud"
    override val privacyAntiFraudDesc = "Tắt các dịch vụ kiểm duyệt ứng dụng nội địa trong iManager & Trung tâm bảo mật."
    override val privacyTelemetrySection = "Nhật ký & Chẩn đoán nền Vivo"
    override val privacyLogSystemTitle = "Tắt Vivo LogSystem"
    override val privacyLogSystemDesc = "Dịch vụ ghi nhật ký hệ thống chạy ngầm"
    override val privacyFeedbackTitle = "Tắt Vivo Feedback"
    override val privacyFeedbackDesc = "Dịch vụ gửi báo cáo phản hồi về máy chủ"
    override val privacyEpmTitle = "Tắt Vivo EPM"
    override val privacyEpmDesc = "Dịch vụ thu thập dữ liệu lỗi & sự kiện hệ thống"
    override val privacyAbeTitle = "Tắt Vivo ABE"
    override val privacyAbeDesc = "Dịch vụ theo dõi thói quen sử dụng & tiêu thụ pin (giữ tắt bền vững, không tự chạy lại)"
    override val privacyDeviceRegTitle = "Tắt Vivo DeviceReg"
    override val privacyDeviceRegDesc = "Dịch vụ đăng ký thiết bị lên máy chủ Vivo"
    override val privacyStateDisabled = "Đã tắt"
    override val privacyStateEnabled = "Đang chạy"
    override val privacyStateMissing = "Không có trên máy"
    override val privacyRestoreAllBtn = "Khôi phục mặc định tất cả"
    override val privacyNeedEnableToast = "Hãy bật công tắc và cấp phạm vi system trước"
    override val privacyDisabledToast = "Đã tắt dịch vụ hệ thống"
    override val privacyRestoredToast = "Đã khôi phục dịch vụ về mặc định"
    override val privacyRestoredAllToast = "Đã khôi phục tất cả về mặc định"
    override val privacyDetailNote = "Trạng thái tắt được giữ ổn định qua các lần khởi động lại (không để dịch vụ tự bật lại). Bạn có thể bấm \"Khôi phục mặc định tất cả\" bất cứ lúc nào."
    override val privacyLiveEffectDialogMsg = "Mỗi công tắc sẽ tắt hoặc bật lại dịch vụ ngay lập tức mà không cần khởi động lại máy."

    override val featHeadsUpTitle = "Chặn thông báo nổi theo từng app"
    override val featHeadsUpDesc = "Chọn ứng dụng không được hiện thông báo trượt từ trên xuống khi đang dùng máy hoặc chơi game, nhưng vẫn giữ thông báo trong khay và màn hình khóa."
    override val featHeadsUpLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val headsUpEditorTitle = "Chặn thông báo nổi"
    override val headsUpStateLabel = "Chặn thông báo trượt xuống"
    override val headsUpOptionsSection = "Tùy chọn ngoại lệ"
    override val headsUpAllowCallsTitle = "Vẫn cho phép cuộc gọi đến & báo thức"
    override val headsUpAllowCallsDesc = "Không chặn thông báo cuộc gọi đến và báo thức kể cả khi ứng dụng nằm trong danh sách chặn."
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

    override val appearanceSection = "Giao diện"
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
    override val badgeUnstable = "Không ổn định"
    override val fcmLowBatteryStandbyTitle = "Tiết kiệm pin (cho app ngủ sau khi báo xong)"
    override val fcmLowBatteryStandbyDesc = "Sau khi đẩy thông báo 20 giây mà bạn không mở app, máy sẽ tự cho app ngủ lại để khỏi tốn pin nhưng vẫn nhận được tin nhắn và cuộc gọi lần sau."
    override val fcmPlayIntegrityWarning = "Bảo vệ Play Integrity (3/3): Không cần tích Dịch vụ Google Play trong LSPosed để tránh mất chứng nhận Google Play."
    override val ctsOverlayOpacityTitle = "Giữ chữ dịch hiển thị rõ nét"
    override val ctsOverlayOpacityDesc = "Giữ chữ Dịch trực tiếp hiển thị rõ 100% không bị mờ hay lỗi cảm ứng."
    override val ctsAssistantRecoveryTitle = "Tự khôi phục trợ lý Google / Gemini"
    override val ctsAssistantRecoveryDesc = "Tự động kích hoạt lại trợ lý Google nếu máy tự đóng ngầm sau thời gian dài."
    override val ctsVoiceMatchUnlockTitle = "Mở khóa Ok Google / Voice Match"
    override val ctsVoiceMatchUnlockDesc = "Cấp quyền Hotword & tự giữ dịch vụ giọng nói Google trên ROM CN để bật gọi \"Ok Google\" / \"Hey Google\" (hoạt động khi sáng màn hình; chọn Google làm Trợ lý mặc định)."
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
    override val creditsList = "Đóng góp chính:\n" +
        "• @Vaccinator424 (OriginHooks-Fork) — Phụ trách tương thích OriginOS 5, khóa Workbench OS 5, Menu nguồn mở rộng & AOSP, gộp cột sóng 2 SIM, lật bìa nhạc 3D, vá khoảng trống thông báo, thông báo LSPosed trên Đảo, Ổ khóa trên Đảo, đồng hồ đếm giờ cuộn mượt, Yandex Maps, sóng nhạc Goertzel chính xác & độ trễ, tinh chỉnh CRT, sửa vuốt ngược sớm OS 5, lối tắt Cài đặt Neo10 OS 5, NightPearl AOD, lời Karaoke .mlrc & Player Lyrics, Google Feed, Hiệu ứng cửa sổ, Cuộn Cask, Cylinder FX, Tìm kiếm tính năng, Ảnh xem trước & các module TempRoot\n" +
        "• @huyzxr — Thermal Killer v2.9.12-unlock, About Phone Studio, Z9 Turbo Charge Boost (v2352a-charge-boost-vi) & kiến trúc tự dò R8 OriginOS 5/6 (OriginGenie-OS6)\n" +
        "• @wuhutakeoffyoo — Mở khóa nâng cao hiển thị video (SDR2HDR / nội suy MEMC & siêu phân giải AISR phần cứng Q1/Nova) & chẩn đoán Heads-Up OS 5\n" +
        "• @bmquang — Đóng góp cộng đồng, hiệu ứng, hoạt ảnh tùy biến & ảnh xem trước\n\n" +
        "Dự án, module & nguồn tham khảo:\n" +
        "• OriginCTS (bonelag) & MiCTS (parallelcc) — Circle to Search, Live Translate & giả lập Pixel\n" +
        "• FCMFix (kooritea) — Kiến trúc khắc phục thông báo đẩy & đánh thức FCM\n" +
        "• FuckWB — Mở khóa Bàn làm việc Origin (Workbench)\n" +
        "• NeOrigin (NeFaniZzz) — Đảo Nguyên Tử SuperX, hiệu ứng Viền/Hào quang/Vòng tiến độ, Ảnh nền mở rộng, Sự kiện hệ thống, Bìa nhạc AOD, Đảo nhạc bên thứ 3 & bản vá KernelSU Anti-Magica (NeOrigin Non-Commercial License)\n" +
        "• Extinguish (Moderpach) — Cảm hứng chạy nền tắt hẳn màn hình (OLED Power Off)\n" +
        "• ColorIsland (victhorcaius) — Cảm hứng viền sáng & thanh lời bài hát Karaoke trên Đảo\n" +
        "• OriginCeiler (unvoid) — Bộ tùy biến BBK Launcher, SystemUI (Đồng hồ giữa, Thông báo Material, Thanh âm lượng AOSP/Material 3, Nút nổi Pop Out) & Trung tâm điều khiển Freestyle / iOS 26\n" +
        "• OriginMediaFill (MallKeyyy, MIT) — Cảm hứng bìa nhạc tràn viền Trung tâm điều khiển\n" +
        "• ClockTemplates (Endge) — Mẫu đồng hồ Màn khóa Bong bóng Monet & Kính lỏng gốc\n" +
        "• vivo-HighRefresh-NoRoot (AndroPlus-org) — Cơ chế khóa tần số quét qua RMS FixRate gốc của Vivo\n" +
        "• NoStorageRestrict (DanGLVK) — Cảm hứng bỏ chặn thư mục Android/data & obb trong SAF/DocumentsUI\n" +
        "• CorePatch (LSPosed) & AOSP (Apache 2.0) — Ý tưởng vá chữ ký & cài đặt gói (clean-room MIT)\n" +
        "• InxLocker (Chimioo) — Ý tưởng khóa trình cài đặt APK & Session toàn hệ thống (clean-room MIT)\n" +
        "• ZeroXWare — Kiến trúc Ổ khóa trên Đảo, Google Feed màn hình -1 & lời bài hát trong Origin Player\n" +
        "• Z10-Vip (minhkhoi1516) — Tham khảo Bảng phát nhạc mở rộng bên thứ 3 & Bỏ giới hạn âm lượng an toàn\n" +
        "• SukiSU Nova (SukiSU-Nova) — Cảm hứng giao diện Material 3 Expressive, Studio Giao diện, nền động & sticker\n" +
        "• Scene — Cảm hứng giao diện đo hiệu năng & báo cáo 6 biểu đồ FPS / Frame-Time / CPU / GPU / Công suất\n" +
        "• Evolution X / AOSP — Hiệu ứng tắt màn hình CRT ElectronBeam cổ điển\n" +
        "• DynamicAperture, Vivo Tool & Mooga — Đa cửa sổ nổi, chặn thông báo & kiểm soát quyền riêng tư\n" +
        "• ViPER4Android / ViPERFX_RE (likelikeslike, pittvandewitt, MrWhite214, Zackptg5, Martmists, Iscle, llsl), 404Neko (vr.ko Killer) & 酷安:怎又心存妄想 (Thermal Killer gốc) — Module TempRoot cho vivo/iQOO\n" +
        "• LRCLIB (lrclib.net) — API lời bài hát đồng bộ mã nguồn mở\n\n" +
        "Thư viện mã nguồn mở:\n" +
        "• libxposed API 102 (LSPosed), Miuix (YuKongA), DexKit (LuckyPray), KavaRef (HighCapable), libsu (topjohnwu), AndroidHiddenApiBypass (LSPosed), HiddenApiRefinePlugin (RikkaApps), Coil, AndroidX Media3"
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
    override val tempRootListSection = "Danh sách module tích hợp"
    override val tempRootPlaceholderTitle = "Chưa có gói module nào được nạp"
    override val tempRootPlaceholderDesc = "Khu vực này đã sẵn sàng để triển khai các tệp module bạn cung cấp vào /data/adb/modules sau khi bạn cấp quyền su."
    override val tempRootManagerLabel = "Trình quản lý root"
    override val tempRootManagerUnknown = "Chưa xác định"
    override val tempRootManagerFallback = "TempRoot (giải nén trực tiếp)"
    override val tempRootInstalledBadge = "Đã cài"
    override val tempRootDeployBtn = "Triển khai trực tiếp"
    override val tempRootDeployingBtn = "Đang triển khai..."
    override val tempRootExportBtn = "Xuất ZIP vào Download"
    override val tempRootExportingBtn = "Đang xuất..."
    override val tempRootDeploySuccess = "Triển khai thành công! Khởi động lại (hoặc Soft Reboot) để kích hoạt."
    override val tempRootDeployFailed = "Triển khai thất bại — xem nhật ký bên dưới."
    override val tempRootExportSuccess = "Đã xuất vào Download/"
    override val tempRootExportFailed = "Xuất file ZIP thất bại"
    override val tempRootLogSection = "Nhật ký thao tác"
    override val tempRootClearLogBtn = "Xóa log"
    override val tempRootModVrKillerTitle = "Vô hiệu hóa vr.ko (vr.ko Killer)"
    override val tempRootModVrKillerDesc = "Vô hiệu hóa module nhân chống root vr.ko trên máy vivo/iQOO (rất hữu ích khi dùng TempRoot). Tự động chạy sau khi TempRoot hoặc khởi động lại mềm để gỡ đầu dò sys_exit, kèm bảng điều khiển WebUI tiếng Việt."
    override val tempRootModVrKillerNote = "Tác giả: 404Neko • Kernel Android 12–17 (5.10 – 6.18) • Đã Việt hóa"
    override val tempRootModV4aTitle = "ViPER4Android RE (AIDL · Bản vá vivo/iQOO)"
    override val tempRootModV4aDesc = "Bộ xử lý hiệu ứng âm thanh ViPER4Android RE dành cho Android 15+ (AIDL Audio HAL) với bản vá tương thích vivo/iQOO. Tự động vá cấu hình audio_effects, khai báo viper.control và áp dụng SELinux cho KernelSU / APatch / Magisk."
    override val tempRootModV4aNote = "Yêu cầu Android 15+ (AIDL) • Cần cài kèm app ViPER4Android • Đã Việt hóa"
    override val tempRootModV4aHidlTitle = "ViPER4Android RE (HIDL · Bản vá vivo/iQOO)"
    override val tempRootModV4aHidlDesc = "Bộ xử lý hiệu ứng âm thanh ViPER4Android RE cho các máy vivo / iQOO dùng HIDL Audio HAL (Android 14/15, OriginOS 5 hoặc dòng chip chưa lên AIDL). Tự động vá đầy đủ audio_effects (.xml/.conf), hỗ trợ USB-C/Submix, bind-mount an toàn cho TempRoot/KSU và tự khởi động lại audio HAL."
    override val tempRootModV4aHidlNote = "Dành cho máy dùng HIDL (Non-AIDL) • Cần cài kèm app ViPER4Android • Đã Việt hóa"
    override val tempRootModChargeBoostTitle = "Tăng tốc sạc iQOO Neo 10 Pro+ (V2463A)"
    override val tempRootModChargeBoostDesc = "Tăng tốc sạc an toàn cho iQOO Neo 10 Pro+ (V2463A / Snapdragon 8 Elite / pin 2-cell 120W): điều chỉnh USER_IBAT qua pmic-votable, giữ nguyên bảo vệ phần cứng DCHG_FCC, trần dòng DT gốc 11500mA, bảo vệ nhiệt kép (mạch 45–52°C, pin 40.5–43.5°C) và tự động tạm dừng Charge Boost khi bật Cấp nguồn trực tiếp / Ngắt nguồn vào."
    override val tempRootModChargeBoostNote = "Chỉ dành cho V2463A (Neo 10 Pro+) • skip_mount an toàn TempRoot • WebUI tiếng Việt"
    override val tempRootModChargeBoostV2425Title = "Tăng tốc sạc iQOO Neo 10 (V2425A)"
    override val tempRootModChargeBoostV2425Desc = "Tăng tốc sạc an toàn cho iQOO Neo 10 (V2425A / Snapdragon 8 Gen 3 / pin đôi 120W): can thiệp USER_IBAT qua pmic-votable, giữ nguyên toàn bộ lớp bảo vệ phần cứng DCHG_FCC, trần dòng device-tree 11500mA và bảo vệ nhiệt kép (bo mạch 45–52°C, pin 40.5–43.5°C)."
    override val tempRootModChargeBoostV2425Note = "Chỉ dành cho V2425A (Neo 10) • skip_mount an toàn TempRoot • WebUI Tiếng Việt / English"
    override val tempRootModChargeBoostV2352Title = "Tăng tốc sạc iQOO Z9 Turbo (V2352A · 80W)"
    override val tempRootModChargeBoostV2352Desc = "Module tăng tốc sạc nhanh Turbo 80W chuyên biệt cho iQOO Z9 Turbo (V2352A / Snapdragon 8s Gen 3) bởi @huyzxr: kênh DCHG_FCC 14100 mA DT / mở khóa OC 17500 mA, 3 mức nhiệt độ pin (43°C / 49.5°C / 51°C), preset 1 chạm Turbo 80W, WebUI iOS 18 Liquid Glass 4 ngôn ngữ kèm mô hình 3D phản chiếu màn hình thật."
    override val tempRootModChargeBoostV2352Note = "Chỉ dành cho V2352A (Z9 Turbo) • Tác giả: @huyzxr • skip_mount an toàn TempRoot • WebUI EN / VI / RU / ZH"
    override val tempRootModSmartThermalMonsterTitle = "SmartThermal Monster Unlock (iQOO Neo 10)"
    override val tempRootModSmartThermalMonsterDesc = "Chỉ dành cho iQOO Neo 10 (PD2425). Mở khóa trần CPU/GPU theo kiểu thích ứng (không khóa xung cố định) và tắt giới hạn nhiệt/độ sáng/FPS chỉ khi ở chế độ Monster (power_save_type 5-8) trong game đã chọn Ultra. Chế độ Cân bằng/Tiết kiệm pin giữ nguyên stock. Vẫn giữ bảo vệ phần cứng pin/PMIC. Tự khôi phục stock khi pin >= 55°C hoặc CPU >= 108°C. Hỗ trợ OriginOS 6/7 mang tính thử nghiệm."
    override val tempRootModSmartThermalMonsterNote = "Chỉ iQOO Neo 10 (PD2425) • OriginOS 5 ổn định, OriginOS 6/7 thử nghiệm • Chỉ kích hoạt ở Monster mode (Ultra Game Mode) • Dùng có rủi ro"
    override val tempRootModThermalTitle = "Tắt điều khiển nhiệt & Mở khóa xung CPU/GPU"
    override val tempRootModThermalDesc = "Bản v2.9.12-unlock (@huyzxr) cho OriginOS 5/6: tích hợp WebUI đa ngôn ngữ (VI/EN/ZH/RU) với 7 công tắc bật/tắt hoàn tác tức thì, khóa trạng thái nhiệt Android chống tụt FPS khi nóng, giữ đúng xung CPU/GPU tự chỉnh (3C/Scene/FKM), tắt dịch vụ nhiệt/PEM/RSC FAS và sửa triệt để lỗi chạy trùng 2 tiến trình nền trên TempRoot (SIGKILL + .daemon.lock)."
    override val tempRootModThermalNote = "OriginOS 5/6 • WebUI đa ngôn ngữ & 7 công tắc • Khóa nhiệt chống tụt FPS • TempRoot Safe\n\n• Lưu ý: Mở WebUI ngay trong KernelSU/SukiSU/APatch để bật/tắt từng mục; nên dùng 3C CPU Manager để quản lý xung CPU/GPU.\n• Khuyến nghị gắn sò lạnh tản nhiệt nếu chơi game nặng ở mức xung tối đa."
    override val tempRootModAntiMagicaTitle = "Sửa lỗi treo Manager khi TempRoot (Anti-Magica)"
    override val tempRootModAntiMagicaDesc = "Bỏ qua lệnh late-load --magica (khởi động lại adbd) khi kernelsu.ko đã nạp sẵn, khắc phục lỗi đơ app hoặc tự khởi động lại máy khi mở trình quản lý lúc dùng TempRoot. Tự động hỗ trợ đa Manager (KernelSU, FinaSU, Baku, KSU-Next, SukiSU...)."
    override val tempRootModAntiMagicaNote = "Tác giả: NeFaniZzz • Nâng cấp đa Manager • Tự khôi phục khi gỡ • Đã Việt hóa"

    override val featStrongAuthTitle = "Tùy chỉnh hạn nhập lại mật khẩu (3 ngày)"
    override val featStrongAuthDesc = "Thay đổi chu kỳ 3 ngày bắt nhập lại mật khẩu mở khóa (1–365 ngày) hoặc cho phép dùng vân tay sau khi khởi động lại mềm."
    override val featStrongAuthLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val strongAuthEditorTitle = "Hạn nhập lại mật khẩu"
    override val strongAuthConfigSection = "Tùy chỉnh thời hạn"
    override val strongAuthDisableTitle = "Tắt giới hạn bắt nhập mật khẩu sau 3 ngày"
    override val strongAuthDisableDesc = "Không bắt nhập lại mật khẩu định kỳ sau 72 giờ (vẫn mở khóa bình thường bằng vân tay/khuôn mặt)."
    override val strongAuthDaysTitle = "Chu kỳ yêu cầu nhập mật khẩu"
    override val strongAuthDaysDesc = "Thay mốc 3 ngày mặc định bằng số ngày bạn muốn."
    override val strongAuthDaysUnit = "ngày"
    override val strongAuthBioIdleTitle = "Giữ mở khóa khuôn mặt không bị hết hạn"
    override val strongAuthBioIdleDesc = "Không bị hệ thống tự tắt mở khóa khuôn mặt sau một thời gian không dùng."
    override val strongAuthDetailNote = "Hỗ trợ cả OriginOS 5 & 6.\n\nLưu ý bảo mật: Sau khi TẮT NGUỒN / KHỞI ĐỘNG LẠI HOÀN TOÀN, điện thoại Android vẫn bắt nhập mật khẩu 1 lần để mở khóa dữ liệu — đây là bảo mật phần cứng không thể bỏ qua. Tính năng này áp dụng cho giới hạn 3 ngày định kỳ và khi Khởi động lại mềm."
    override val strongAuthWarnTitle = "Cảnh báo quan trọng — Tự chịu trách nhiệm"
    override val strongAuthWarnBody = "Tính năng này CHỈ DÀNH CHO NGƯỜI CÓ TRÍ NHỚ TỐT hoặc đã ghi chép/lưu mật khẩu màn hình khóa ở nơi an toàn.\n\nNếu bạn tắt hoặc kéo dài chu kỳ nhập mật khẩu quá lâu và QUÊN MẬT KHẨU khi máy khởi động lại, bạn sẽ KHÔNG THỂ giải mã dữ liệu và buộc phải xóa sạch máy.\n\nKhi bật tính năng này, bạn hoàn toàn tự chịu trách nhiệm nếu quên mật khẩu."
    override val strongAuthWarnCheckbox = "Tôi đã đọc và đồng ý tự chịu trách nhiệm"
    override val strongAuthWarnOk = "OK"

    override val featForceFreeformTitle = "Mở cửa sổ nhỏ cho mọi app & game"
    override val featForceFreeformDesc = "Cho phép mở dạng cửa sổ nổi (cửa sổ nhỏ) kể cả với các game hoặc ứng dụng vốn bị máy báo không hỗ trợ."
    override val featForceFreeformLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val forceFreeformEditorTitle = "Cửa sổ nhỏ cho mọi app"
    override val forceFreeformModeSection = "Phạm vi áp dụng"
    override val forceFreeformAllTitle = "Mở khóa toàn bộ ứng dụng & game"
    override val forceFreeformAllDesc = "Cho phép tất cả ứng dụng và game mở cửa sổ nhỏ mà không báo không hỗ trợ."
    override val forceFreeformAppsTitle = "Chọn ứng dụng/game riêng"
    override val forceFreeformDetailNote = "Hỗ trợ cả OriginOS 5 và OriginOS 6. Tắt chế độ toàn bộ ở trên nếu bạn chỉ muốn chọn riêng một vài game hoặc ứng dụng."

    override val featRecentsStealthTitle = "Ẩn khỏi đa nhiệm & chống đóng tất cả"
    override val featRecentsStealthDesc = "Giấu ứng dụng đã chọn khỏi màn hình đa nhiệm nhưng vẫn cho chạy ngầm bình thường, không bị đóng khi bấm nút Xóa tất cả."
    override val featRecentsStealthLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val recentsStealthEditorTitle = "Ẩn đa nhiệm & giữ chạy nền"
    override val recentsStealthConfigSection = "Danh sách & bảo vệ"
    override val recentsStealthAppsTitle = "Ứng dụng ẩn khỏi đa nhiệm"
    override val recentsStealthProtectTitle = "Bảo vệ khỏi nút Xóa tất cả"
    override val recentsStealthProtectDesc = "Giữ các ứng dụng đã chọn không bị đóng khi bạn bấm nút Xóa tất cả ở màn hình đa nhiệm (bạn vẫn có thể bấm Buộc dừng trong Cài đặt nếu muốn)."
    override val recentsStealthDetailNote = "Hỗ trợ cả OriginOS 5 và 6. Ứng dụng được chọn sẽ không hiện thẻ trên màn hình đa nhiệm nhưng vẫn tiếp tục chạy bình thường."

    override val featIslandAllAppsTitle = "Đảo Nguyên Tử cho mọi ứng dụng"
    override val featIslandAllAppsDesc = "Đưa thông báo, trình phát nhạc (YouTube, Spotify...), tiến trình tải, cuộc gọi và mã OTP 1 chạm lên Đảo Island gốc với hiệu ứng mượt kiểu OriginOS 7."
    override val featIslandAllAppsLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui, com.vivo.systemuiplugin & com.vivo.musicwidgetmix"
    override val islandEditorTitle = "Đảo Nguyên Tử cho mọi app"
    override val islandConfigSection = "Cấu hình Đảo Nguyên Tử"
    override val islandAllModeTitle = "Áp dụng cho tất cả ứng dụng đã cài"
    override val islandAllModeDesc = "Tự động đưa thông báo, tiến trình tải & trình phát nhạc của mọi app lên Đảo (tắt đi nếu chỉ muốn chọn riêng vài app)."
    override val islandAppsTitle = "Chọn ứng dụng lên Đảo"
    override val islandMusicTitle = "Mở khóa Đảo nhạc cho app bên thứ 3"
    override val islandMusicDesc = "Hỗ trợ YouTube, Spotify, Zing MP3, Apple Music, SoundCloud... hiện sóng nhạc trên Đảo và tự ẩn thẻ nhạc trùng lặp."
    override val islandLiveEventsTitle = "Vòng tải xuống, cuộc gọi & hẹn giờ"
    override val islandLiveEventsDesc = "Hiện vòng tròn phần trăm tải xuống, sóng âm cuộc gọi (Zalo/Messenger/Telegram) và bộ đếm giờ trực tiếp trên Đảo."
    override val islandOtpTitle = "Sao chép mã OTP 1 chạm trên Đảo"
    override val islandOtpDesc = "Tự nhận diện mã OTP từ SMS, ngân hàng, Zalo, Telegram... và hiện lên Đảo — chạm 1 lần để sao chép ngay."
    override val islandSpringSection = "Hiệu ứng chuyển động Đảo"
    override val islandOs7SpringTitle = "Hiệu ứng bật nảy mượt kiểu OriginOS 7"
    override val islandOs7SpringDesc = "Chuyển động mở/đóng Đảo mượt mà như OriginOS 7 và không dùng hiệu ứng làm mờ nặng để giữ máy mát."
    override val islandSpringPresetOs7 = "OriginOS 7"
    override val islandSpringPresetSnappy = "Nhanh gọn"
    override val islandSpringPresetElastic = "Đàn hồi"
    override val islandSpringSpeedTitle = "Tốc độ chuyển động lò xo"
    override val islandSpringBounceTitle = "Độ nảy hiệu ứng lò xo"
    override val islandGestureSection = "Cử chỉ & độ nhạy chuyển Đảo"
    override val islandSwipeSwitchTitle = "Vuốt trái/phải để chuyển Đảo"
    override val islandSwipeSwitchDesc = "Vuốt ngang trực tiếp trên Đảo chính để xoay vòng giữa các ứng dụng nhạc hoặc sự kiện đang chạy."
    override val islandTapSideSwitchTitle = "Chạm Đảo phụ để đổi vị trí"
    override val islandTapSideSwitchDesc = "Khi bật, chạm vào bong bóng Đảo phụ sẽ đổi chỗ sang Đảo chính thay vì bung thẻ lớn như mặc định."
    override val islandSwipeSensitivityTitle = "Độ nhạy vuốt Đảo"
    override val islandSwipeSensitivityDesc = "Tăng để rút ngắn quãng vuốt và mở rộng góc vuốt ngang; giảm để tránh vuốt nhầm."
    override val islandDurationTitle = "Thời gian hiển thị trên Đảo"
    override val islandDetailNote = "Tích chọn đủ 3 phạm vi (SystemUI, SystemUIPlugin, MusicWidget) trong LSPosed rồi bấm Buộc dừng SystemUI bên dưới để áp dụng ngay (hỗ trợ cả OriginOS 5 & 6)."

    override val featUniversalBadgeTitle = "Sửa số đếm thông báo trên icon"
    override val featUniversalBadgeDesc = "Hiển thị đúng số lượng thông báo chưa đọc trên biểu tượng ngoài màn hình chính cho mọi ứng dụng thay vì bị đứng ở số 1 hoặc không hiện."
    override val featUniversalBadgeLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val badgeEditorTitle = "Huy hiệu số thông báo"
    override val badgeConfigSection = "Cấu hình đếm huy hiệu"
    override val badgeAllAppsTitle = "Sửa cho tất cả ứng dụng"
    override val badgeAllAppsDesc = "Tự động cập nhật đúng số lượng thông báo chưa đọc lên icon ngoài màn hình chính cho mọi ứng dụng."
    override val badgeAppsTitle = "Chọn ứng dụng riêng"
    override val badgeDetailNote = "Hỗ trợ cả OriginOS 5 & 6, hoạt động ổn định ngay cả khi bạn đã tắt dịch vụ nền Vivo ABE."


    override val featMultiAudioTitle = "Phát nhiều âm thanh cùng lúc"
    override val featMultiAudioDesc = "Nghe nhạc nền song song khi lướt video Facebook, TikTok hoặc chơi game mà không bị tự dừng nhạc."
    override val featMultiAudioLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val multiAudioEditorTitle = "Phát nhiều âm thanh cùng lúc"
    override val multiAudioConfigSection = "Cấu hình phát song song"
    override val multiAudioAllAppsTitle = "Áp dụng cho tất cả ứng dụng"
    override val multiAudioAllAppsDesc = "Mọi ứng dụng khác nhau đều có thể phát âm thanh cùng lúc mà không tự ngắt nhau."
    override val multiAudioAppsTitle = "Chọn ứng dụng được giữ phát nền"
    override val multiAudioPauseCallTitle = "Tự tạm dừng khi có cuộc gọi & báo thức"
    override val multiAudioPauseCallDesc = "Vẫn cho phép cuộc gọi điện thoại, gọi Zalo/Messenger/Telegram và báo thức tạm dừng nhạc nền."
    override val multiAudioNoDuckTitle = "Giữ nguyên âm lượng (không hạ tiếng)"
    override val multiAudioNoDuckDesc = "Không để hệ thống tự giảm nhỏ tiếng nhạc nền khi có âm thanh ngắn từ ứng dụng khác."
    override val multiAudioDetailNote = "Hỗ trợ cả OriginOS 5 & 6. Khi lướt từ video này sang video khác trong cùng một ứng dụng (như Facebook/TikTok), video cũ vẫn tự dừng bình thường để không bị chồng tiếng. Cần khởi động lại mềm 1 lần sau khi cài; sau đó mọi tùy chỉnh có hiệu lực ngay."

    override val featKeepLockNotifTitle = "Giữ thông báo trên màn hình khoá"
    override val featKeepLockNotifDesc = "Mở máy rồi khoá lại vẫn giữ nguyên thông báo chưa đọc trên màn hình khoá cho tới khi bạn bấm xem hoặc vuốt xoá."
    override val featKeepLockNotifLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val keepLockNotifEditorTitle = "Giữ thông báo màn hình khoá"
    override val keepLockNotifConfigSection = "Kiểu hiển thị trên màn hình khoá"
    override val keepLockNotifFoldBubbleTitle = "Gom vào bong bóng \"N thông báo\" (OS 6)"
    override val keepLockNotifFoldBubbleDesc = "Thu gọn thông báo thành viên nang \"N thông báo\" ở dưới màn hình khoá (chạm để mở ra xem). Tắt để dùng kiểu mặc định trong Cài đặt máy."
    override val keepLockNotifDetailNote = "Mặc định trên OriginOS, sau khi bạn mở khoá máy thì thông báo cũ sẽ biến mất khỏi màn hình khoá. Bật tính năng này sẽ giữ thông báo ở lại trên cả OriginOS 5 & 6 cho tới khi bạn bấm xem hoặc vuốt xoá, áp dụng ngay khi bật/tắt."

    override val featCustomSbTitle = "Tùy biến thanh trạng thái (2 dòng & mở rộng)"
    override val featCustomSbDesc = "Mở rộng chiều cao thanh trạng thái và thêm ngày dương lịch, âm lịch Việt Nam, tên riêng (vd: Nguyễn Văn A), giây đồng hồ hoặc nhiệt độ pin ở cả 2 bên trái/phải."
    override val featCustomSbLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val sbEditorTitle = "Tùy biến thanh trạng thái"
    override val sbPreviewSection = "Xem trước trực tiếp"
    override val sbStateLabel = "Trạng thái tính năng"
    override val sbLayoutSection = "Chiều cao & đồng hồ"
    override val sbExtraHeightTitle = "Mở rộng chiều cao thanh trạng thái"
    override val sbExtraHeightDesc = "Tăng thêm chiều cao khi cầm dọc (0 → +12 dp) để 2 dòng chữ thoáng và dễ đọc hơn, tự đẩy nội dung ứng dụng xuống không bị che."
    override val sbShowSecondsTitle = "Hiện giây trên đồng hồ"
    override val sbShowSecondsDesc = "Hiển thị đầy đủ giờ:phút:giây (vd: 08:02:56) và tự dừng đếm khi tắt màn hình để tiết kiệm pin."
    override val sbClockSizeTitle = "Cỡ chữ đồng hồ"
    override val sbRightIconSizeTitle = "Cỡ biểu tượng bên phải (Wi-Fi, Pin...)"
    override val sbDecimalBatteryTitle = "Hiện % pin chi tiết (.xx%)"
    override val sbDecimalBatteryDesc = "Hiển thị thêm 2 số thập phân ngay cạnh biểu tượng pin (vd: 35.81%) cập nhật liên tục theo dòng sạc/xả thực tế."
    override val sbLandscapeAdaptTitle = "Thích ứng khi xoay ngang màn hình"
    override val sbLandscapeAdaptDesc = "Tự động cân chỉnh chiều cao, cỡ chữ và chiều rộng dòng phụ khi xoay ngang để vẫn hiển thị gọn đẹp không bị cắt chữ."
    override val sbLandscapeHeightTitle = "Mở rộng chiều cao khi xoay ngang"
    override val sbLandscapeHeightDesc = "Chỉnh riêng độ cao tăng thêm cho thanh trạng thái ở chế độ ngang (0 → +14 dp, mặc định +6 dp)."
    override val sbBatteryUnitTitle = "Đơn vị công suất / dòng điện pin"
    override val sbBatteryUnitDesc = "Hiển thị cả khi đang sạc (⚡) và khi đang dùng pin (dấu -), tùy chọn giữa W hoặc mA (mAh)."
    override val sbBatteryUnitW = "Watt (W)"
    override val sbBatteryUnitMa = "mA (mAh)"
    override val sbBatteryRefreshTitle = "Chu kỳ cập nhật nhiệt độ, công suất & FPS"
    override val sbBatteryRefreshDesc = "Tự động cập nhật thông số pin & FPS theo số giây bạn chọn (tự dừng khi tắt màn hình để không tốn pin)."
    override val sbSubSizeTitle = "Cỡ chữ dòng phụ"
    override val sbFontWeightTitle = "Độ đậm / mỏng chữ"
    override val sbTabLeft = "Trái"
    override val sbTabRight = "Phải"
    override val sbTabLockLeft = "Khóa (Trái)"
    override val sbLockLeftSection = "Góc trái màn hình khóa"
    override val sbColorTitle = "Màu chữ dòng phụ"
    override val sbColorAuto = "Tự động"
    override val sbColorHexHint = "#FF6B6B"
    override val sbColorPickerBtn = "Bảng chọn màu"
    override val sbColorPickerTitle = "Chọn màu sắc"
    override val sbColorOpacityLabel = "Độ mờ đục"
    override val sbRgbAuto = "RGB cầu vồng"
    override val sbRgbCustom = "RGB tùy chỉnh"
    override val sbRgbCustomHint = "Chữ sẽ đổi màu mượt lần lượt qua các màu bên dưới (chạm vào chấm màu để xóa, tối thiểu 2 màu, tối đa 6 màu)."
    override val sbRgbAddColorBtn = "+ Thêm màu"
    override val sbRgbSpeedTitle = "Tốc độ sóng màu RGB"
    override val sbRgbClockTitle = "Áp dụng sóng RGB cho cả đồng hồ"
    override val sbRgbClockDesc = "Đồng bộ hiệu ứng cầu vồng chạy ngang cho cả đồng hồ và dòng phụ bên trái."
    override val sbOffsetYTitle = "Khoảng cách Trên / Dưới"
    override val sbOffsetXTitle = "Dịch Trái / Phải"
    override val sbOffsetSection = "Khoảng cách dòng phụ (Trên / Dưới / Trái / Phải)"
    override val sbOffsetDesc = "Chỉnh vị trí dòng bên dưới cho từng bên để không bị dính sát với dòng trên hoặc mép màn hình (âm = lên trên / sang trái, dương = xuống dưới / sang phải)."
    override val sbLeftOffsetYTitle = "Bên trái — Trên / Dưới"
    override val sbLeftOffsetXTitle = "Bên trái — Trái / Phải"
    override val sbRightOffsetYTitle = "Bên phải — Trên / Dưới"
    override val sbRightOffsetXTitle = "Bên phải — Trái / Phải"
    override val sbOffsetResetBtn = "Đặt lại vị trí (0 dp)"
    override val sbCustomTextSection = "Tên / Chữ tùy chỉnh"
    override val sbCustomTextDesc = "Nhập tên của bạn, biệt danh hoặc biểu tượng (vd: Nguyễn Văn A) rồi chọn \"Tên / Chữ tùy chỉnh\" ở bên trái hoặc bên phải phía dưới."
    override val sbCustomTextHint = "Ví dụ: Nguyễn Văn A..."
    override val sbSaveBtn = "Lưu"
    override val sbLeftSection = "Dòng phụ bên trái (dưới đồng hồ)"
    override val sbRightSection = "Dòng phụ bên phải (dưới Wi-Fi / Pin)"
    override val sbOptNone = "Tắt"
    override val sbOptSolar = "Ngày dương lịch (T3, 15/12)"
    override val sbOptLunar = "Ngày âm lịch Việt Nam (07/11 ÂL)"
    override val sbOptSolarLunar = "Dương + Âm lịch (15/12 • 07/11)"
    override val sbOptCustom = "Tên / Chữ tùy chỉnh"
    override val sbOptBattery = "Pin, công suất, CPU/GPU & FPS"
    override val sbBatteryItemsHint = "Chọn các thông số hiển thị:"
    override val sbBatteryItemTemp = "Nhiệt độ"
    override val sbBatteryItemPower = "Công suất"
    override val sbBatteryItemFps = "FPS"
    override val sbFpsRefreshTitle = "Chu kỳ cập nhật FPS"
    override val sbMarqueeSection = "Chữ chạy dưới thanh trạng thái"
    override val sbMarqueeEnableTitle = "Bật hàng chữ chạy"
    override val sbMarqueeEnableDesc = "Hiển thị 1 hàng chữ chạy sát mép dưới thanh trạng thái (không mở rộng thanh trạng thái, xuyên chạm 100%). Tự ẩn khi khóa màn hình, vẫn hiện khi xoay ngang / chơi game."
    override val sbMarqueeTextTitle = "Nội dung chữ chạy"
    override val sbMarqueeTextHint = "Nhập nhiều dòng để chạy xoay vòng từng câu, rồi bấm Lưu."
    override val sbMarqueeTextPlaceholder = "Ví dụ:\nChào mừng trở lại\niQOO Neo 10 Pro+"
    override val sbMarqueeDirectionTitle = "Chiều chạy"
    override val sbMarqueeDirRtl = "Phải → Trái"
    override val sbMarqueeDirLtr = "Trái → Phải"
    override val sbMarqueeSpeedTitle = "Tốc độ chạy"
    override val sbMarqueeOffsetYTitle = "Vị trí dọc (Y)"
    override val sbDetailNote = "Hỗ trợ cả OriginOS 5 & 6. Tự động đổi màu Sáng/Tối theo nền ứng dụng và ẩn gọn khi xem video hoặc chơi game toàn màn hình. Mọi thay đổi (kể cả thanh kéo chiều cao) áp dụng ngay lập tức sau lần khởi động lại mềm đầu tiên."

    override val featFlashNotifTitle = "Nháy đèn Flash khi có thông báo"
    override val featFlashNotifDesc = "Mở rộng nháy đèn flash camera sau cho mọi ứng dụng bên thứ 3 (Zalo, Telegram, Messenger...) hoặc chọn riêng từng ứng dụng, chỉnh số lần nháy, tốc độ và chỉ nháy khi tắt màn hình (OS 5 & 6)."
    override val featFlashNotifLsposedHint = "Cần LSPosed • Phạm vi: System Framework (system)"
    override val flashNotifEditorTitle = "Nháy đèn Flash thông báo"
    override val flashNotifConfigSection = "Cấu hình nháy đèn"
    override val flashNotifAllAppsTitle = "Nháy cho tất cả ứng dụng"
    override val flashNotifAllAppsDesc = "Tự động nháy đèn khi có thông báo mới từ mọi app người dùng (tắt đi để chọn riêng từng app như Zalo, Messenger, Telegram)."
    override val flashNotifAppsTitle = "Chọn ứng dụng được nháy đèn"
    override val flashNotifScreenOffTitle = "Chỉ nháy khi tắt màn hình"
    override val flashNotifScreenOffDesc = "Tắt để nháy đèn flash ngay cả khi đang mở màn hình."
    override val flashNotifDndTitle = "Tôn trọng chế độ Không làm phiền"
    override val flashNotifDndDesc = "Tự động không nháy đèn khi máy đang bật Không làm phiền (DND)."
    override val flashNotifCountTitle = "Số lần nháy mỗi thông báo"
    override val flashNotifCountUnit = "lần"
    override val flashNotifSpeedTitle = "Độ dài mỗi nhịp nháy"
    override val flashNotifTestBtn = "Thử nháy đèn flash ngay"
    override val flashNotifTestSent = "Đã gửi lệnh nháy thử đèn flash!"
    override val flashNotifTestNoScope = "Chưa cấp phạm vi System Framework (system) hoặc chưa khởi động lại mềm sau khi cài."
    override val flashNotifTestSystemBtn = "Gửi thông báo thử đến hệ thống"
    override val flashNotifTestSystemCountdownBtn = "Gửi thông báo thử sau %ds... (chạm để huỷ)"
    override val flashNotifTestSystemScheduled = "Tắt màn hình ngay! Thông báo thử sẽ gửi sau 5 giây."
    override val flashNotifTestSystemSent = "Đã gửi thông báo thử đến hệ thống!"
    override val flashNotifTestSystemPermDenied = "Cần cấp quyền Thông báo cho OriginHooks để gửi thông báo thử."
    override val flashNotifTestSystemNotifTitle = "Thử nghiệm nháy đèn Flash"
    override val flashNotifTestSystemNotifBody = "Thông báo thử từ OriginHooks để kiểm tra hook hệ thống."
    override val flashNotifDetailNote = "Hỗ trợ cả OriginOS 5 & 6. Tự động bỏ qua thông báo chạy nền / im lặng, không làm gián đoạn khi đang mở camera hoặc bật đèn pin thủ công. Chỉ cần khởi động lại mềm 1 lần đầu để nạp hook."

    override val featRogHudTitle = "Thông tin thời gian thực ROG (Game HUD)"
    override val featRogHudDesc = "Thanh nổi giám sát FPS thực, CPU, GPU, nhiệt độ, pin/công suất & biểu đồ FPS chuẩn phong cách ROG Game Genie — tích hợp nút bật/tắt trực tiếp ngay trong thanh bên GameCube."
    override val featRogHudLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.gamecube"
    override val rogHudEditorTitle = "Thông tin thời gian thực ROG"
    override val rogHudForceStopBtn = "Buộc dừng GameCube để áp dụng ngay"
    override val rogHudBehaviorSection = "Tích hợp GameCube & Hiển thị"
    override val rogHudSidebarBtnTitle = "Nút bật/tắt nhanh trong GameCube"
    override val rogHudSidebarBtnDesc = "Thêm ô ROG Info ngay trong Công cụ trò chơi GameCube (nhấn để mở bảng tùy chỉnh trực tiếp)."
    override val rogHudAutoShowTitle = "Tự hiện khi vào game"
    override val rogHudAutoShowDesc = "Tự động mở thanh thông tin thời gian thực khi vào game và tự ẩn khi thoát game."
    override val rogHudTouchThroughTitle = "Khóa chạm xuyên thấu khi chơi"
    override val rogHudTouchThroughDesc = "Bỏ qua thao tác chạm lên thanh HUD để không cản combat. Tắt mục này nếu muốn kéo vị trí hoặc chạm đúp đổi kiểu."
    override val rogHudAppearanceSection = "Giao diện & Phong cách ROG"
    override val rogHudStyleTitle = "Kiểu hiển thị"
    override val rogHudStyleCompact = "Thanh ngang"
    override val rogHudStyleDetailed = "Chi tiết"
    override val rogHudStyleGraph = "Biểu đồ FPS"
    override val rogHudThemeTitle = "Chủ đề màu nhấn"
    override val rogHudThemeRed = "ROG Đỏ"
    override val rogHudThemeGreen = "Cyber"
    override val rogHudThemeBlue = "Băng"
    override val rogHudThemeMinimal = "Tối giản"
    override val rogHudThemeRgb = "RGB"
    override val rogHudOpacityTitle = "Độ mờ nền"
    override val rogHudScaleTitle = "Tỉ lệ kích thước HUD"
    override val rogHudRefreshTitle = "Chu kỳ cập nhật thông số"
    override val rogHudMetricsSection = "Thông số hiển thị"
    override val rogHudMetricTime = "Thời gian hiện tại (HH:mm:ss)"
    override val rogHudMetricFps = "FPS thực (SurfaceFlinger)"
    override val rogHudMetricCpu = "Mức tải CPU (%)"
    override val rogHudMetricCpuFreq = "Xung nhịp CPU (GHz)"
    override val rogHudMetricGpu = "Mức tải GPU (%)"
    override val rogHudMetricGpuFreq = "Xung nhịp GPU (MHz)"
    override val rogHudMetricTemp = "Nhiệt độ pin (°C)"
    override val rogHudMetricCpuTemp = "Nhiệt độ CPU (°C)"
    override val rogHudMetricBat = "Phần trăm pin (%)"
    override val rogHudMetricPower = "Công suất / Dòng điện (W / mA)"
    override val rogHudMetricRam = "Bộ nhớ RAM (% & GB)"
    override val rogHudDetailNote = "Hỗ trợ OriginOS 5 & 6 (cả Snapdragon & Dimensity), không cần root. Kéo thả tự do (nhớ vị trí riêng cho dọc/ngang) và chạm đúp lên HUD để xoay nhanh 3 kiểu (Thanh ngang → Chi tiết → Biểu đồ FPS). Tích chọn com.vivo.gamecube trong LSPosed."
    override val featBypassTitle = "Cấp nguồn trực tiếp tự động (Direct Drive)"
    override val featBypassDesc = "Tự động ngắt nạp vào pin và chuyển sang cấp nguồn trực tiếp phần cứng khi sạc đạt mốc cài đặt (vd: 90%) — chạy hoàn toàn tự động trong system_server kể cả khi đóng hẳn app."
    override val featBypassLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) + 1 lần mở quyền node (su)"
    override val bypassEditorTitle = "Cấp nguồn trực tiếp tự động"
    override val bypassNodeStatusLabel = "Quyền node disable_charge"
    override val bypassNodeReady = "Đã mở quyền (system)"
    override val bypassNodePartial = "Mới mở 1 phần — bấm mở lại"
    override val bypassNodeFailed = "Chưa cấp quyền (bấm nút dưới)"
    override val bypassNodeUnsupported = "Máy không có node hỗ trợ"
    override val bypassNodeUnchecked = "Chưa kiểm tra"
    override val bypassGrantBtn = "Mở quyền phần cứng (su) & Tự giữ sau khởi động"
    override val bypassGrantingBtn = "Đang cấp quyền..."
    override val bypassGrantSuccess = "Đã mở quyền & cài module tự chạy (service.d + modules)"
    override val bypassGrantFailed = "Mở quyền thất bại"
    override val bypassConfigSection = "Ngưỡng cấp nguồn trực tiếp"
    override val bypassTargetTitle = "Mốc pin ngắt sạc & chạy nguồn trực tiếp"
    override val bypassTargetDesc = "Khi đang cắm sạc và pin đạt mức này, hệ thống tự ghi disable_charge=1 để dừng nạp hoàn toàn (0 mA vào pin)."
    override val bypassResumeTitle = "Sạc lại khi pin tụt xuống"
    override val bypassResumeDesc = "Khoảng tụt pin trước khi tự mở lại sạc bình thường để tránh bật/tắt liên tục."
    override val bypassModeTitle = "Chế độ khi đạt mốc dừng sạc"
    override val bypassModeDirectDriveTitle = "Cấp nguồn trực tiếp cho hệ thống (Giữ nguyên % pin)"
    override val bypassModeDirectDriveDesc = "Ngắt dòng nạp vào pin (disable_charge=1), máy dùng điện thẳng từ củ sạc nên % pin giữ nguyên."
    override val bypassModeInputSuspendTitle = "Ngắt hẳn nguồn vào từ củ sạc (Pin có thể tụt)"
    override val bypassModeInputSuspendDesc = "Tạm ngắt toàn bộ nguồn cấp từ cổng sạc (keep_chg_soc / input_suspend) như rút sạc; pin sẽ tụt tự nhiên cho tới ngưỡng sạc lại."
    override val bypassModeNormalTitle = "Sạc bình thường (Không giới hạn)"
    override val bypassModeNormalDesc = "Không ngắt sạc — máy sạc đầy bình thường lên 100% (rất tiện kết hợp với lịch sạc để qua giờ tự sạc đầy)."
    override val bypassModeDefaultSection = "Chế độ mặc định (ngoài khung giờ)"
    override val bypassScheduleSection = "Lịch sạc theo khung giờ"
    override val bypassScheduleToggleTitle = "Bật chuyển chế độ tự động theo giờ"
    override val bypassScheduleToggleDesc = "Tự đổi mốc pin & chế độ sạc theo khung giờ (chạy ngầm trong system_server, không cần mở lại app)."
    override val bypassScheduleWindowLabel = "Khung giờ áp dụng"
    override val bypassScheduleStartLabel = "Giờ bắt đầu"
    override val bypassScheduleEndLabel = "Giờ kết thúc"
    override val bypassScheduleTargetTitle = "Mốc pin trong khung giờ"
    override val bypassScheduleModeTitle = "Chế độ trong khung giờ"
    override val bypassScheduleActiveNow = "Đang áp dụng"
    override val bypassScheduleInactiveNow = "Đang dùng cấu hình mặc định"
    override val bypassScheduleOvernightTag = "Qua đêm"
    override val bypassScheduleAddRuleBtn = "+ Thêm quy tắc theo giờ"
    override val bypassScheduleEditRuleTitle = "Chỉnh sửa quy tắc"
    override val bypassScheduleNewRuleTitle = "Thêm quy tắc theo giờ"
    override val bypassScheduleEmptyHint = "Chưa có quy tắc nào. Bấm nút bên dưới để thêm nhiều khung giờ khác nhau (ưu tiên khớp từ trên xuống dưới)."
    override val bypassScheduleDeleteBtn = "Xóa"
    override val bypassScheduleSaveBtn = "Lưu"
    override val bypassScheduleCancelBtn = "Hủy"
    override val bypassModeShortDirect = "Cấp nguồn trực tiếp"
    override val bypassModeShortSuspend = "Ngắt hẳn nguồn vào"
    override val bypassModeShortNormal = "Sạc bình thường"
    override val bypassNormalFullTitle = "Khi sạc đạt 100%"
    override val bypassNormalFullKeep = "Tiếp tục sạc (mặc định của máy)"
    override val bypassNormalFullDirect = "Ngắt sạc ngay — Cấp nguồn trực tiếp"
    override val bypassNormalFullSuspend = "Ngắt sạc ngay — Ngắt hẳn nguồn vào"
    override val bypassScheduleTapTimeHint = "Chạm vào khung giờ bên trên để chọn chính xác đến từng phút"
    override val bypassScheduleResumeShort = "sạc lại"
    override val bypassScheduleOverlapWarn = "Trùng giờ với"
    override val bypassScheduleSameTimeError = "Giờ bắt đầu và giờ kết thúc không được giống nhau"
    override val bypassLinkNativeTitle = "Liên kết công tắc Sạc nhánh (QS & GameCube)"
    override val bypassLinkNativeDesc = "Khi bật công tắc Sạc nhánh ở ô Cài đặt nhanh hoặc bảng GameCube, tự động áp dụng ngưỡng pin bên dưới để bật cấp nguồn trực tiếp phần cứng (disable_charge=1) và tạm dừng Charge Boost; tắt sẽ trả về quy tắc bình thường."
    override val bypassLinkNativeTargetTitle = "Ngưỡng % khi bật Sạc nhánh"
    override val bypassLinkNativeTargetDesc = "Cho phép sạc tới mức này rồi mới bật cấp nguồn trực tiếp (nếu pin đang cao hơn sẽ ngắt sạc ngay). Khuyên dùng 50% – 60% khi chơi game lâu."
    override val bypassLinkNativeModeImmediateTitle = "Ngắt sạc ngay lập tức"
    override val bypassLinkNativeModeImmediateDesc = "Bật công tắc Sạc nhánh là chuyển thẳng sang cấp nguồn trực tiếp (disable_charge=1) ở mọi mức pin (> 15%)."
    override val bypassLinkNativeModeThresholdTitle = "Sạc đến ngưỡng % mới bật"
    override val bypassLinkNativeModeThresholdDesc = "Cho phép sạc tới mức % đã chọn bên dưới (50%–70%) rồi mới bật cấp nguồn trực tiếp."
    override val bypassDetailNote = "Sử dụng node phần cứng /sys/class/cms_class/disable_charge & keep_chg_soc / input_suspend trên máy vivo/iQOO (OriginOS 5 & 6). Hook và báo thức lịch chạy trực tiếp trong system_server nên không cần mở OriginHooks hay chạy ngầm. Tự động khôi phục sạc bình thường khi rút sạc, tắt tính năng hoặc pin ≤ 15%."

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

    override val featKeepA11yTitle = "Giữ quyền Trợ năng vĩnh viễn"
    override val featKeepA11yDesc = "Ngăn OriginOS tự tắt quyền Trợ năng khi bạn vuốt đóng ứng dụng ở đa nhiệm hoặc hệ thống dọn RAM, đồng thời tự kết nối lại dịch vụ."
    override val featKeepA11yLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val keepA11yEditorTitle = "Giữ quyền Trợ năng"
    override val keepA11yAllTitle = "Giữ cho tất cả app đã bật Trợ năng"
    override val keepA11yAllDesc = "Bảo vệ toàn bộ ứng dụng đang có quyền Trợ năng không bị tự tắt khi đóng app."
    override val keepA11yAppsTitle = "Chọn ứng dụng cần giữ riêng"
    override val keepA11yRebindTitle = "Tự khởi chạy lại dịch vụ khi bị đóng"
    override val keepA11yRebindDesc = "Tự động gỡ trạng thái lỗi và kết nối lại dịch vụ Trợ năng sau ~1.5 giây nếu app bị vuốt đóng hay dọn RAM."
    override val keepA11yDetailNote = "Hỗ trợ cả OriginOS 5 & 6 (không cần root). Bạn vẫn có thể tự vào Cài đặt → Trợ năng để gạt tắt thủ công hoặc gỡ ứng dụng hoàn toàn bình thường. Tắt mục 'Giữ cho tất cả app' ở trên nếu chỉ muốn bảo vệ vài ứng dụng cụ thể."

    override val featDisableHdrBoostTitle = "Tắt tăng sáng HDR / XDR"
    override val featDisableHdrBoostDesc = "Ngăn màn hình tự tăng độ sáng chói mắt khi lướt trúng ảnh Ultra HDR hoặc video HDR (TikTok, Facebook, YouTube, Album...) mà vẫn giữ nguyên độ sáng ngoài trời nắng."
    override val featDisableHdrBoostLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"

    override val featRandomPinTitle = "Trộn ngẫu nhiên bàn phím PIN"
    override val featRandomPinDesc = "Đảo ngẫu nhiên vị trí các phím số 0–9 trên màn hình nhập mã PIN mở khóa mỗi lần vào để chống nhìn trộm mật khẩu (hỗ trợ cả PIN 4/6 số và PIN tùy chỉnh có nút OK)."
    override val featRandomPinLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val randomPinEditorTitle = "Trộn bàn phím PIN"
    override val randomPinConfigSection = "Tùy chọn trộn số"
    override val randomPinShuffleOnWrongTitle = "Trộn lại khi nhập sai mã PIN"
    override val randomPinShuffleOnWrongDesc = "Tự động đảo vị trí các số 0–9 ngay sau mỗi lần nhập sai mật khẩu (ngoài việc trộn mỗi lần mở màn hình nhập PIN)."
    override val randomPinAutoShuffleTitle = "Tự động đổi lại số định kỳ"
    override val randomPinAutoShuffleDesc = "Liên tục đảo ngẫu nhiên vị trí phím số 0–9 sau mỗi 1–3 giây khi màn hình nhập PIN đang mở để tăng cường chống nhìn trộm (tự dừng ngay khi tắt/mở khóa máy)."
    override val randomPinAutoShuffleIntervalTitle = "Chu kỳ tự đổi số"
    override val randomPinAutoShuffleIntervalDesc = "Điều chỉnh khoảng thời gian tự trộn lại phím số (1s – 3s, mỗi nấc 0.5s)."
    override val randomPinNote = "Tương thích OriginOS 5 & 6 (cả bàn phím PIN 4/6 số tự mở và PIN tùy độ dài có nút OK). Hoán vị đồng bộ 1–1 đủ 10 số 0–9 nên bấm số nào nhập đúng số đó, tắt công tắc sẽ tự trả về thứ tự 1–9, 0 ngay lập tức."

    override val featSbDtTitle = "Chạm đúp Thanh trạng thái (Trái / Phải)"
    override val featSbDtDesc = "Chia thanh trạng thái làm 2 nửa Trái và Phải với hành động chạm đúp độc lập: tắt màn hình, chụp ảnh màn hình, ghi màn hình, bật đèn pin hoặc mở bất kỳ ứng dụng / Activity nào."
    override val featSbDtLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val sbDtEditorTitle = "Chạm đúp Thanh trạng thái"
    override val sbDtLeftSection = "Nửa trái thanh trạng thái (0% – 50%)"
    override val sbDtRightSection = "Nửa phải thanh trạng thái (50% – 100%)"
    override val sbDtActionNone = "Không làm gì (Tắt)"
    override val sbDtActionSleep = "Tắt màn hình (Khóa máy)"
    override val sbDtActionScreenshot = "Chụp ảnh màn hình"
    override val sbDtActionScreenRecord = "Ghi màn hình"
    override val sbDtActionFlashlight = "Bật / Tắt đèn pin"
    override val sbDtActionLaunchActivity = "Mở ứng dụng / Activity tùy chỉnh"
    override val sbDtTargetLabel = "Đích đang chọn"
    override val sbDtTargetNotSet = "Chưa chọn ứng dụng / Activity"
    override val sbDtPickTargetBtn = "Chọn"
    override val sbDtPickAppTitle = "Chọn ứng dụng"
    override val sbDtSearchHint = "Tìm ứng dụng hoặc Activity..."
    override val sbDtLaunchDefaultApp = "Mở thẳng ứng dụng (mặc định)"
    override val sbDtLoadingApps = "Đang tải danh sách..."
    override val sbDtHapticTitle = "Rung nhẹ khi chạm đúp"
    override val sbDtHapticDesc = "Tạo phản hồi rung ngắn mỗi khi kích hoạt thao tác chạm đúp trên thanh trạng thái."
    override val sbDtNote = "Tương thích OriginOS 5 & 6 (cả màn hình dọc và ngang). Không cản trở thao tác vuốt xuống mở thông báo / Trung tâm điều khiển. Để mở Activity cụ thể của 1 app, chọn hành động \"Mở ứng dụng / Activity tùy chỉnh\" rồi bấm Chọn."

    override val featPkgInstTitle = "Dọn sạch Trình cài đặt gói gốc"
    override val featPkgInstDesc = "Bỏ qua màn hình chờ quét sâu bảo mật, cảnh báo xác minh đăng ký ứng dụng, hộp thoại bật Bảo vệ siêu cấp và gợi ý V-Appstore trên trình cài đặt APK gốc của Vivo."
    override val featPkgInstLsposedHint = "Yêu cầu LSPosed • Phạm vi: Trình cài đặt gói (com.android.packageinstaller)"
    override val pkgInstEditorTitle = "Dọn sạch Trình cài đặt gốc"
    override val pkgInstConfigSection = "Tùy chọn cài đặt APK"
    override val pkgInstUseAospTitle = "Dùng giao diện cài đặt AOSP gốc (khuyên dùng)"
    override val pkgInstUseAospDesc = "Chuyển thẳng sang luồng cài đặt AOSP tích hợp sẵn trong trình cài đặt gói của máy — cài APK 1 chạm tức thì, bỏ toàn bộ bước chờ quét sâu, cảnh báo chưa đăng ký, ô Hộp cách ly và gợi ý V-Appstore."
    override val pkgInstBlockGuardTitle = "Chặn hộp thoại \"Bật Bảo vệ siêu cấp\""
    override val pkgInstBlockGuardDesc = "Tự động đóng ngay cửa sổ mời bật Bảo vệ siêu cấp sau khi cài xong ứng dụng."
    override val pkgInstNote = "Yêu cầu tích chọn \"Trình cài đặt gói\" (com.android.packageinstaller) trong LSPosed rồi buộc dừng Trình cài đặt gói 1 lần (không cần khởi động lại máy). Hỗ trợ OriginOS 5 & 6."

    override val diagSectionTitle = "Gỡ lỗi & Chẩn đoán"
    override val diagEntryTitle = "Kiểm tra lỗi & Xuất báo cáo"
    override val diagEntryDesc = "Quét trạng thái thực tế của toàn bộ hook đang bật, phát hiện thiếu scope hoặc lỗi trên ROM và xuất báo cáo gửi nhà phát triển."
    override val diagEntryBtn = "Mở"
    override val diagScreenTitle = "Gỡ lỗi & Chẩn đoán"
    override val diagReadyTitle = "Sẵn sàng chẩn đoán"
    override val diagReadyDesc = "Bấm Chạy kiểm tra để quét toàn bộ tiến trình và hook đang bật."
    override val diagScanningTitle = "Đang kiểm tra các tiến trình & hook..."
    override val diagSummaryAllGood = "Tất cả tính năng đang bật hoạt động tốt"
    override val diagSummaryHasWarnings = "Có cảnh báo cần chú ý"
    override val diagSummaryHasErrors = "Phát hiện tính năng bị lỗi"
    override val diagStatusPass = "Đạt"
    override val diagStatusWarn = "Cảnh báo"
    override val diagStatusIdle = "Chờ mở"
    override val diagStatusFail = "Lỗi"
    override val diagStatusOff = "Tắt"
    override val diagIncludeRootTitle = "Quét sâu bằng Root (logcat + LSPosed log)"
    override val diagIncludeRootDesc = "Tùy chọn: dùng quyền su (chỉ đọc) để kèm logcat, log LSPosed, PID tiến trình đích và danh sách module KSU/Magisk vào báo cáo."
    override val diagRunBtn = "Chạy kiểm tra"
    override val diagRerunBtn = "Chạy lại kiểm tra"
    override val diagRunningBtn = "Đang quét..."
    override val diagEnvSection = "Môi trường & Phạm vi (Scope)"
    override val diagCheckLsposedTitle = "Kết nối LSPosed Framework"
    override val diagCheckLsposedInactive = "Chưa kích hoạt module trong LSPosed"
    override val diagCheckPrefsSyncTitle = "Đồng bộ cấu hình (RemotePreferences)"
    override val diagCheckPrefsNoService = "Không đọc được RemotePreferences do LSPosed chưa hoạt động"
    override val diagCheckPrefsSynced = "Đồng bộ hoàn toàn"
    override val diagCheckPrefsMismatchPrefix = "Lệch khóa cấu hình"
    override val diagCheckProbeTitle = "Phản hồi trực tiếp từ các tiến trình đích (Live Probe)"
    override val diagCheckProbeCoreMissing = "Tiến trình lõi chưa phản hồi"
    override val diagCheckProbeRespondedUnit = "tiến trình phản hồi"
    override val diagCheckProbeNone = "Chưa có tiến trình nào phản hồi — hãy khởi động lại mềm hoặc kiểm tra LSPosed"
    override val diagCheckRootLogsTitle = "Thu thập log hệ thống (Root)"
    override val diagCheckRootDenied = "Chưa cấp quyền Root hoặc bị từ chối"
    override val diagFeaturesSection = "Kết quả kiểm tra tính năng"
    override val diagFilterEnabled = "Đang bật"
    override val diagFilterIssues = "Chỉ lỗi/cảnh báo"
    override val diagFilterAll = "Tất cả"
    override val diagNoIssuesFound = "Không phát hiện lỗi hay cảnh báo nào trên các tính năng đang bật."
    override val diagNoEnabledFeatures = "Chưa có tính năng nào đang bật."
    override val diagFeatureDisabled = "Đang tắt"
    override val diagMissingScopePrefix = "Thiếu Scope bắt buộc"
    override val diagOptionalScopeMissing = "Chưa tick Scope phụ"
    override val diagCoreProcNotHooked = "Tiến trình lõi chưa nạp module (cần khởi động lại mềm)"
    override val diagAppRunningNotHooked = "App đích đang chạy nhưng chưa nhận hook (hãy buộc dừng rồi mở lại)"
    override val diagTargetNotRunning = "App đích chưa khởi chạy trong RAM (hãy mở app để kích hoạt)"
    override val diagErrorsUnit = "lỗi"
    override val diagWarningsUnit = "cảnh báo"
    override val diagZeroHooksWarn = "Đã nạp vào tiến trình nhưng gắn 0 hooks (có thể khác phiên bản ROM hoặc chưa kích hoạt)"
    override val diagDetailTargets = "Phạm vi đích"
    override val diagDetailResponding = "Tiến trình đã phản hồi"
    override val diagForceStopTargetBtn = "Buộc dừng app đích"
    override val diagExportSection = "Xuất & Gửi báo cáo lỗi"
    override val diagPrivacyNote = "Báo cáo chỉ chứa thông tin ROM (OriginOS 5/6), phiên bản APK hệ thống mục tiêu, trạng thái hook và log lỗi OriginHooks — không thu thập IMEI, tài khoản, nội dung thông báo hay clipboard."
    override val diagShareBtn = "Chia sẻ file báo cáo (.txt)"
    override val diagShareChooserTitle = "Gửi báo cáo chẩn đoán OriginHooks"
    override val diagSaveFileBtn = "Lưu file .txt"
    override val diagCopySummaryBtn = "Sao chép tóm tắt"
    override val diagCopiedToast = "Đã sao chép tóm tắt báo cáo"
    override val diagSaveSuccessToast = "Đã lưu file báo cáo thành công"
    override val diagSaveFailPrefix = "Xuất báo cáo thất bại"
    override val diagConfirmedCachedPrefix = "xác nhận lúc"
    override val diagConfirmedLspLog = "Đã xác nhận hoạt động qua LSPosed log"
    override val diagMarkBrokenBtn = "Đánh dấu tính năng này bị lỗi (để soi Class & báo dev)"
    override val diagUnmarkBrokenBtn = "Đã đánh dấu báo lỗi ✓ (bấm để bỏ)"
    override val diagUserIssueHint = "Nếu tính năng hiện Đạt nhưng thực tế không hoạt động (ví dụ trên OriginOS 5), chỉ cần mở chi tiết tính năng đó → bấm Đánh dấu lỗi rồi bấm Chia sẻ hoặc Lưu file — app sẽ tự soi chữ ký Class (Reflection) trước khi xuất báo cáo."
    override val diagMarkedCountPrefix = "Tính năng bạn đánh dấu lỗi"
    override val diagInspectClassesBtn = "Soi chữ ký Class (Reflection)"
    override val diagInspectedReadyPrefix = "Đã thu thập chữ ký Reflection sẵn trong báo cáo"
    override val diagUserNoteLabel = "Mô tả lỗi bạn gặp (tùy chọn, VD: OS 5 không chạy...)"

    override val featSysFontTitle = "Quản lý & Tùy chỉnh Font hệ thống"
    override val featSysFontDesc = "Đổi font toàn hệ thống từ file .ttf/.otf không cần khởi động lại (bền qua reboot mất TempRoot), tự vá lỗi Tiếng Việt tổ hợp NFD (ộ, ứ, ữ...) & dấu °/–, chỉnh khoảng trắng, giãn dòng, UPM, độ đậm và font riêng cho Thanh trạng thái."
    override val featSysFontLsposedHint = "Yêu cầu LSPosed • Phạm vi: System Framework (system) • Tự chọn thêm System UI nếu dùng font riêng cho Thanh trạng thái."
    override val sfScreenTitle = "Font hệ thống & Chữ"
    override val sfStatusSection = "Font đang áp dụng"
    override val sfActiveFontLabel = "Font hệ thống hiện tại"
    override val sfRestoreDefaultBtn = "Khôi phục vivo Sans gốc (1 chạm)"
    override val sfPreviewSection = "Xem trước trực tiếp (gồm mẫu NFD)"
    override val sfPreviewHint = "Nhập một file .ttf hoặc .otf để xem trước trực tiếp (hỗ trợ kiểm tra Tiếng Việt NFD/NFC và dấu °/– ngay tại đây)."
    override val sfPreviewPatching = "Đang áp dụng bản vá xem trước..."
    override val sfImportBtn = "Nhập file Font (.ttf / .otf)"
    override val sfLibrarySection = "Thư viện Font đã lưu"
    override val sfLibraryEmpty = "Chưa có font nào. Bấm \"Nhập file Font\" ở trên để thêm font vào thư viện."
    override val sfBuiltinSection = "Font gốc có sẵn trong ROM"
    override val sfSelectedTag = "Đang chọn"
    override val sfApplyThisBtn = "Áp dụng"
    override val sfDeleteBtn = "Xóa"
    override val sfInspectVnOk = "Tiếng Việt"
    override val sfInspectNfdMissing = "Thiếu dấu tổ hợp NFD"
    override val sfInspectNfdFixed = "Đã tự vá NFD → NFC"
    override val sfInspectPunctWide = "Dấu ° / – bị hở"
    override val sfInspectPunctFixed = "Đã tự vá dấu ° / –"
    override val sfInspectVariable = "Variable Font"
    override val sfInspectStatic = "Font tĩnh"
    override val sfPatchSection = "Bộ vá & Tinh chỉnh file Font (trên bản sao)"
    override val sfFixVnNfdTitle = "Tự vá lỗi Tiếng Việt tổ hợp (NFD → NFC)"
    override val sfFixVnNfdDesc = "Tự bổ sung 8 dấu tổ hợp (U+0300..U+0323) & bảng OpenType GSUB ccmp — sửa dứt điểm lỗi chữ ộ, ứ, ữ, ệ, ì bị thu nhỏ lệch về Roboto trong Cài đặt & GameCube."
    override val sfFixCjkPunctTitle = "Tự vá khoảng trắng ký tự CJK (° , –)"
    override val sfFixCjkPunctDesc = "Tự thu gọn khoảng trắng thừa bên phải dấu độ ° (32.4° C → 32.4°C) và dấu gạch nối – trên các font Trung Quốc / Genshin."
    override val sfSpaceWidthLabel = "Độ rộng dấu cách (Space Width)"
    override val sfLineHeightLabel = "Giãn dòng (Line Height)"
    override val sfFontScaleLabel = "Cân cỡ riêng của file Font (UPM Scale)"
    override val sfVarWeightLabel = "Độ dày mặc định Variable Font (wght)"
    override val sfApplySystemBtn = "Áp dụng toàn hệ thống"
    override val sfResetPatchBtn = "Mặc định"
    override val sfTypographySection = "Tinh chỉnh chữ toàn hệ thống"
    override val sfSysFontScaleLabel = "Cỡ chữ hệ thống siêu mịn"
    override val sfSysWeightAdjLabel = "Độ đậm chữ hệ thống (Weight Adj)"
    override val sfVivoWeightLabel = "Độ dày vivo Sans (persist.vivo.fontsize)"
    override val sfVivoWeightOnlyNote = "Độ dày vivo Sans (persist.vivo.fontsize) chỉ có tác dụng khi dùng font gốc vivo Sans. Với Variable Font tùy chỉnh, hãy chỉnh mục Độ dày mặc định Variable Font (wght) ở trên."

    override val catGames = "Trò chơi"
    override val featGameCubeUnlockTitle = "Mở khóa GameCube (mọi game)"
    override val featGameCubeUnlockDesc = "Mở khóa FI & SR tùy chỉnh, bảng cài đặt GPU (Adreno/MTK + AutoVRS), MONSTER+ không cần sò lạnh, VAA phần cứng, chạy song song MEMC+VSR, cảm ứng tối đa và chặn hạ FPS khi nóng. Tương thích OriginOS 5 / 6 / 7."
    override val featGameCubeUnlockLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.gamecube (tùy chọn thêm system & com.vivo.gamewatch)"
    override val gcUnlockScopeReady = "Đã cấp phạm vi"
    override val gcUnlockScopeMissing = "Cần bật trong LSPosed"
    override val gcUnlockScopeOptionalMissing = "Tùy chọn — tick thêm trong LSPosed để mở khóa đủ"
    override val gcUnlockScopeSystemNote = "VAA phần cứng thật & giữ ngưỡng nhiệt hệ thống"
    override val gcUnlockScopeGameWatchNote = "Chặn GameWatch hạ FPS MEMC khi nóng"
    override val featLowBattUnlockTitle = "Gỡ giới hạn pin yếu"
    override val featLowBattUnlockDesc = "Bỏ các chặn/ép thoát phiền phức khi pin yếu cho Máy ảnh (ép thoát & khóa Flash), Đèn pin & Trung tâm điều khiển, Origin Workbench (<20%), AOD (<10%) và cảnh báo pin yếu SystemUI — bật tắt riêng từng mục."
    override val featLowBattUnlockLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.camera, com.android.systemui, com.vivo.daemonService (tùy chọn: com.vivo.systemuiplugin, com.bbk.launcher2)"
    override val lowBattAppsSection = "Tùy chỉnh từng mục pin yếu"
    override val lowBattCameraTitle = "Máy ảnh (Bỏ ép thoát & mở khóa Flash)"
    override val lowBattCameraDesc = "Tắt hộp thoại đếm ngược ép thoát Camera khi pin yếu, giữ nút chụp hoạt động và mở khóa Flash / Aura Light dưới 10–15% (giữ nguyên bảo vệ quá nhiệt)."
    override val lowBattFlashlightTitle = "Đèn pin & Trung tâm điều khiển"
    override val lowBattFlashlightDesc = "Ngăn tự tắt đèn pin khi vào tiết kiệm pin và bỏ khóa nút Trung tâm điều khiển khi pin ≤ 20%."
    override val lowBattWorkbenchTitle = "Origin Workbench (Cửa sổ nhỏ)"
    override val lowBattWorkbenchDesc = "Ngăn Workbench tự đóng các app cửa sổ nano khi pin dưới 20% (giữ nguyên giới hạn nhiệt độ & RAM)."
    override val lowBattAodTitle = "Màn hình luôn bật (AOD dưới 10%)"
    override val lowBattAodDesc = "Giữ AOD (NightPearl) vẫn hiển thị khi pin dưới 10% mà vẫn báo đúng % pin thực tế."
    override val lowBattSysUiDialogTitle = "Cảnh báo & âm thanh pin yếu SystemUI"
    override val lowBattSysUiDialogDesc = "Tắt hộp thoại pin yếu, thông báo, Đảo pin yếu và âm thanh cảnh báo (vẫn giữ đếm ngược 0% tắt máy an toàn)."
    override val lowBattSafetyNote = "Bảo vệ quá nhiệt phần cứng và đếm ngược tắt máy an toàn ở 0% vẫn được giữ nguyên. Bật/tắt có hiệu lực ngay; nếu Máy ảnh đang mở sẵn hãy khởi động lại 1 lần."
    override val lowBattRestartCameraBtn = "Khởi động lại Máy ảnh"
    override val featVideoDisplayEnhanceTitle = "Mở khóa nâng cao hiển thị video"
    override val featVideoDisplayEnhanceDesc = "Mở khóa Tăng cường thị giác (SDR sang HDR) cùng Nội suy khung hình video (MEMC) và Siêu phân giải video (AISR) phần cứng Q1/Nova cho mọi trình phát video (VLC, mpv, Plex, Jellyfin, app bên thứ ba...) trong Cài đặt gốc, kèm tùy chọn giữ MEMC khi có lớp phủ video. Hỗ trợ OriginOS 5 / 6 / 7."
    override val featVideoDisplayEnhanceLsposedHint = "Yêu cầu LSPosed • Phạm vi: System Framework (system)"
    override val featUpslideEarlyBackTitle = "Sửa lỗi vuốt ngược sớm trên OriginOS 5"
    override val featUpslideEarlyBackDesc = "Trì hoãn thao tác vuốt ngược từ cạnh trái/phải khoảng 1 giây sau khi chuyển ứng dụng để cú vuốt quá sớm không đóng ứng dụng về màn hình chính trước khi callback predictive-back được đăng ký. Chỉ áp dụng cho OriginOS 5 (Android 15); thanh dưới và cử chỉ thông thường không bị ảnh hưởng."
    override val featUpslideEarlyBackLsposedHint = "Yêu cầu LSPosed • Phạm vi: UpSlide (system, com.vivo.upslide, com.android.systemui)"
    override val vdeOptionsSection = "Tùy chọn nâng cao"
    override val vdeUnlockSdr2HdrTitle = "Tăng cường thị giác (SDR sang HDR)"
    override val vdeUnlockSdr2HdrDesc = "Mở khóa tăng cường màu sắc & độ tương phản video cho mọi ứng dụng trong Cài đặt hiển thị (mặc định TẮT từng app để bạn tự chọn)."
    override val vdeUnlockNovaMemcTitle = "Nội suy khung hình video (Q1 MEMC)"
    override val vdeUnlockNovaMemcDesc = "Mở khóa làm mượt video FPS cao bằng phần cứng cho mọi ứng dụng trên máy có chip Q1/Nova (mặc định TẮT từng app)."
    override val vdeUnlockNovaAisrTitle = "Siêu phân giải video (Q1 AISR)"
    override val vdeUnlockNovaAisrDesc = "Mở khóa nâng cấp & làm nét video bằng phần cứng cho mọi ứng dụng trên máy có chip Q1/Nova (mặc định TẮT từng app)."
    override val vdeIgnoreDanmakuTitle = "Giữ MEMC khi có lớp phủ video"
    override val vdeIgnoreDanmakuDesc = "Ngăn nội suy khung hình video tự tạm dừng khi có bình luận chạy (danmaku) hoặc lớp phủ UI nổi trên video toàn màn hình."
    override val vdeNote = "Thay đổi có hiệu lực ngay qua Hot Reload. Ứng dụng mới mở khóa mặc định TẮT — hãy bật các trình phát bạn muốn trong Cài đặt OriginOS → Màn hình & độ sáng → Hiển thị nâng cao. Tùy chọn MEMC / AISR phần cứng tự bỏ qua trên máy không có chip Q1/Nova."
    override val gcUnlockDisplayGpuSection = "GPU & Hiển thị"
    override val gcUnlockGpuPanelTitle = "Bảng cài đặt GPU (Adreno / MTK)"
    override val gcUnlockGpuPanelDesc = "Mở khóa bảng chỉnh GPU (MSAA, Anisotropic, Lọc kết cấu, Mip LOD Bias, AutoVRS/AIVRS) cho mọi game & ROM, gỡ danh sách đen OS 7 và chống crash danh sách rỗng."
    override val gcUnlockVaaTitle = "Khử răng cưa phần cứng VAA"
    override val gcUnlockVaaDesc = "Mở khóa VAA đồng bộ ở cả GameCube lẫn system_server (GLES & Vulkan) cho mọi game, kể cả game không gửi cờ SDK."
    override val gcUnlockMemcVsrCoexistTitle = "Chạy song song MEMC + VSR"
    override val gcUnlockMemcVsrCoexistDesc = "Gỡ giới hạn loại trừ nhau giữa Nội suy khung hình (MEMC) và Siêu phân giải (VSR) để bật đồng thời cả hai."
    override val gcUnlockPerfTouchSection = "Hiệu năng & Cảm ứng"
    override val gcUnlockMonsterPlusTitle = "Chế độ MONSTER+ (không cần sò lạnh)"
    override val gcUnlockMonsterPlusDesc = "Mở khóa chế độ MONSTER+ trên thanh trượt hiệu năng và bỏ qua hộp thoại yêu cầu sò lạnh Bluetooth. Tự trả về mặc định khi thoát game."
    override val gcUnlockMaxTouchRateTitle = "Tần số lấy mẫu cảm ứng tối đa"
    override val gcUnlockMaxTouchRateDesc = "Mở khóa mức quét cảm ứng VTS tối đa của phần cứng cho cả chế độ Thông minh (mặc định) và Cao trên mọi game; giữ mức Thấp ở 120 Hz."
    override val gcUnlockKplBadgeTitle = "Huy hiệu KPL trên banner khởi động"
    override val gcUnlockKplBadgeDesc = "Hiển thị nhãn chứng nhận thiết bị thi đấu KPL trên banner Turbo khi vào game."
    override val gcUnlockThermalSection = "Vượt ngưỡng nhiệt (Nâng cao)"
    override val gcUnlockMemcNoThermalCapTitle = "Chặn bóp FPS game & MEMC/VSR khi nóng"
    override val gcUnlockMemcNoThermalCapDesc = "Ngăn GameCube, GameWatch (ThermalFpsAdjuster) và system_server (RefreshRateAdjuster / FramePacing) tự động hạ FPS gốc của game, hạ FPS nội suy hoặc tắt FI/SR khi máy nóng."
    override val gcUnlockThermalWarning = "Cảnh báo: Tắt cơ chế giảm tải nhiệt MEMC/VSR có thể làm máy rất nóng và nhanh chai pin. Chỉ nên bật khi dùng kèm sò lạnh tản nhiệt."
    override val gcUnlockNote = "Mở khóa FI/SR cơ bản cùng hàng tùy chỉnh FPS/SR luôn chạy khi bật Mở khóa GameCube. Các công tắc con nhận thay đổi ngay qua Hot Reload; nhớ tick thêm com.vivo.gamewatch trong LSPosed nếu bật chặn hạ FPS khi nóng."
    override val gcUnlockRestartAppsBtn = "Khởi động lại GameCube & GameWatch"
    override val featPanelTempsTitle = "Nhiệt độ trong bảng GameCube"
    override val featPanelTempsDesc = "Hiển thị chip nhiệt độ CPU và Pin (°C) trực tiếp ngay trong bảng hiệu năng GameCube cạnh thanh chế độ hiệu năng. Tương thích OriginOS 5 & 6."
    override val featPanelTempsLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.gamecube"
    override val featPerfStatsTitle = "Thống kê hiệu năng GameCube"
    override val featPerfStatsDesc = "Chèn khối thống kê live ngay trong bảng hiệu năng GameCube: biểu đồ FPS (Avg / Min / 1% Low), Ping + Jitter, dòng pin + dự đoán thời lượng chơi còn lại và RAM game/trống."
    override val featPerfStatsLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.gamecube"
    override val featCrtScreenOffTitle = "Hiệu ứng tắt màn hình CRT"
    override val featCrtScreenOffDesc = "Hiệu ứng tắt nguồn kiểu tivi CRT cổ điển (ElectronBeam / Hai đường trắng) bằng shader GLSL riêng, hoạt động ngay khi bấm nút nguồn trên OriginOS 5 & 6."
    override val featCrtScreenOffLsposedHint = "Yêu cầu LSPosed • Phạm vi: system"
    override val crtStyleSection = "Kiểu hiệu ứng"
    override val crtStyleTitle = "Hiệu ứng CRT"
    override val crtStylePreviewSection = "Mô tả hiệu ứng"
    override val crtStyleBeamTitle = "Tia điện tử (Electron Beam)"
    override val crtStyleBeamDesc = "Toàn bộ màn hình thu dọc thành một dải sáng có lệch màu RGB rồi co gọn về tâm."
    override val crtStyleLinesTitle = "Hai đường trắng"
    override val crtStyleLinesDesc = "Dải sáng trắng thu gọn vào giữa màn hình rồi tắt dần."
    override val crtStyleNote = "Kiểu và tốc độ đã chọn có hiệu lực ngay ở lần tắt hoặc bật màn hình tiếp theo."
    override val crtSpeedSection = "Tốc độ"
    override val crtSpeedTitle = "Tốc độ hiệu ứng"
    override val crtSpeedDesc = "Điều chỉnh tốc độ thu màn hình khi tắt và bật nguồn (50% chậm – 200% nhanh)."
    override val crtSpeedSlow = "Chậm"
    override val crtSpeedFast = "Nhanh"
    override val crtSpeedOffTitle = "Tốc độ tắt màn hình"
    override val crtSpeedOffDesc = "Thời lượng hiệu ứng CRT khi tắt màn hình."
    override val crtSpeedOnTitle = "Tốc độ bật màn hình"
    override val crtSpeedOnDesc = "Thời lượng hiệu ứng CRT khi bật màn hình."
    override val crtChromaTitle = "Quang sai màu"
    override val crtChromaDesc = "Độ mạnh tách màu RGB quanh tia và vạch CRT. 0 để tắt."
    override val crtChromaLow = "Tắt"
    override val crtChromaHigh = "Mạnh"
    override val featPowerMenuTitle = "Menu nguồn (AOSP / Power Menu+)"
    override val featPowerMenuDesc = "Một tính năng với kiểu hiển thị tùy chọn: Power Menu+ gốc (thanh trượt Soft Reboot, giữ lâu, ẩn SOS) hoặc menu nguồn AOSP gốc. Chuyển đổi trực tiếp."
    override val featPowerMenuLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) & Giao diện hệ thống (com.android.systemui / com.vivo.systemuiplugin)"
    override val powerMenuOptionsSection = "Tùy chọn Menu nguồn"
    override val powerMenuSliderTitle = "Thanh trượt Khởi động lại mềm"
    override val powerMenuSliderDesc = "Tái sử dụng thanh trượt cập nhật gốc thành thanh trượt Khởi động lại mềm (Soft Reboot)."
    override val powerMenuSliderTextTitle = "Nhãn thanh trượt"
    override val powerMenuBelowRebootTitle = "Đặt thanh trượt dưới nút Khởi động lại"
    override val powerMenuBelowRebootDesc = "Di chuyển thanh trượt Khởi động lại mềm xuống bên dưới nút Khởi động lại."
    override val powerMenuSpacingTitle = "Cân bằng khoảng cách"
    override val powerMenuSpacingDesc = "Tự cân đều khoảng cách giữa Khởi động lại mềm, Tắt nguồn và Khởi động lại."
    override val powerMenuLongPressTitle = "Giữ lâu nút Khởi động lại"
    override val powerMenuLongPressDesc = "Nhấn giữ biểu tượng Khởi động lại để kích hoạt Khởi động lại mềm nhanh."
    override val powerMenuHideSosTitle = "Ẩn nút SOS & chữ gợi ý"
    override val powerMenuHideSosDesc = "Ẩn nút gọi khẩn cấp SOS và dòng hướng dẫn ép khởi động lại phía dưới."
    override val powerMenuNote = "Khởi động lại mềm (kiểu Power Menu+) chỉ khởi động lại không gian người dùng (system_server / zygote) mà không khởi động lại kernel — rất an toàn cho máy dùng Temp Root. Kiểu AOSP hiển thị menu nguồn gốc Android. Hỗ trợ OriginOS 5, 6 & 7."
    override val featLsposedIslandTitle = "Thông báo LSPosed trên Đảo"
    override val featLsposedIslandDesc = "Chuyển thông báo cài đặt / cập nhật mô-đun của LSPosed lên Đảo Nguyên Tử dạng viên thuốc gọn gàng, tự ẩn khi đang phát nhạc."
    override val featLsposedIslandLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system) & Giao diện hệ thống (com.android.systemui)"
    override val featNotifGapFixTitle = "Vá khoảng trống Trung tâm thông báo"
    override val featNotifGapFixDesc = "Sửa lỗi khoảng trắng thừa bên dưới thẻ tiện ích 4×2 / media trong Trung tâm thông báo."
    override val featNotifGapFixLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val featMusicCoverFlipTitle = "Lật bìa nhạc 3D trên Đảo"
    override val featMusicCoverFlipDesc = "Thêm hiệu ứng lật thẻ 3D trục Y kèm bật nảy nhẹ cho bìa album khi chuyển bài trên Đảo Nguyên Tử mở rộng."
    override val featMusicCoverFlipLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.musicwidgetmix (tùy chọn thêm com.vivo.sps)"
    override val featSettingsHomeEntryTitle = "Lối tắt OriginHooks trong Cài đặt"
    override val featSettingsHomeEntryDesc = "Chèn mục lối tắt OriginHooks ngay đầu trang chủ ứng dụng Cài đặt hệ thống (hỗ trợ cả OriginOS 5, 6 & 7)."
    override val featSettingsHomeEntryLsposedHint = "Yêu cầu LSPosed • Phạm vi: Cài đặt (com.android.settings)"
    override val featSignalStackTitle = "Xếp chồng sóng 2 SIM"
    override val featSignalStackDesc = "Gộp 2 cột sóng di động thành 1 biểu tượng xếp chồng 2 tầng kiểu native kèm nhãn 5G/4G sắc nét, tự thu gọn khi Đảo Nguyên Tử mở rộng."
    override val featSignalStackLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val signalStackOptionsSection = "Tùy chọn xếp chồng sóng"
    override val signalStackHideTypeTitle = "Ẩn nhãn mạng (5G / 4G)"
    override val signalStackHideTypeDesc = "Ẩn chữ loại mạng bên cạnh biểu tượng sóng, chỉ giữ lại 2 tầng vạch sóng."
    override val signalStackScaleTitle = "Cỡ chữ nhãn mạng"
    override val signalStackScaleDesc = "Điều chỉnh tỷ lệ hiển thị của nhãn 5G / 4G / LTE bên cạnh cột sóng."
    override val signalStackNote = "Tự động kích hoạt khi lắp và bật 2 SIM (áp dụng cho cả thanh trạng thái và màn hình khóa). Nếu chỉ có 1 SIM hoạt động, hệ thống tự giữ biểu tượng gốc. Hỗ trợ OriginOS 5 & 6."
    override val sfApplyTypoBtn = "Áp dụng chữ hệ thống"
    override val sfResetTypoBtn = "Mặc định"
    override val sfStatusBarFontSection = "Font riêng cho Thanh trạng thái & Chữ chạy"
    override val sfSbFontEnableTitle = "Bật font riêng cho Thanh trạng thái & Marquee"
    override val sfSbFontEnableDesc = "Dùng riêng một file font cho đồng hồ, thông số phụ và chữ chạy dưới thanh trạng thái mà không cần đổi font toàn hệ thống (không cần Root, áp dụng tức thì)."
    override val sfSbFontActivePrefix = "Font Thanh trạng thái đang dùng"
    override val sfSbFontApplySelectedBtn = "Áp dụng font đang chọn cho Thanh trạng thái"
    override val sfNote = "• Tương thích OriginOS 5 (Android 15) & OriginOS 6 (Android 16), áp dụng nóng không cần khởi động lại và không cần mount /system.\n• Font lưu tại /data/vfonts/ nên vẫn giữ nguyên kể cả khi khởi động lại mất TempRoot.\n• Không bao giờ sửa file font gốc của bạn; nếu muốn về zin chỉ cần bấm Khôi phục vivo Sans gốc."
    override val sfToastImported = "Đã nhập font"
    override val sfToastImportFailed = "Nhập font thất bại"
    override val sfToastAppliedLive = "Đã áp dụng font hệ thống tức thì!"
    override val sfToastAppliedRoot = "Đã áp dụng font hệ thống (qua Root)!"
    override val sfToastFailedPrefix = "Áp dụng thất bại"
    override val sfToastRestored = "Đã khôi phục vivo Sans mặc định"
    override val sfToastTypoApplied = "Đã áp dụng tinh chỉnh chữ hệ thống"
    override val sfToastSbFontApplied = "Đã áp dụng font riêng cho Thanh trạng thái"
    override val sfToastSbFontDisabled = "Đã tắt font riêng Thanh trạng thái"
    override val sfToastPickFirst = "Hãy nhập và chọn một font trong thư viện trước"
    override val themeStudioTitle = "Studio Giao diện"
    override val themeStudioDesc = "Tùy chỉnh màu sắc, nền ảnh/video, thẻ Trang chủ, Sticker, thanh nổi & gói .ohtheme"
    override val themeStudioOpenBtn = "Mở Studio"
    override val themeStudioResetBtn = "Đặt lại"
    override val themeStudioResetConfirmTitle = "Đặt lại giao diện?"
    override val themeStudioResetConfirmMsg = "Toàn bộ màu tùy chỉnh, ảnh/video nền, ảnh thẻ Home, Sticker và thanh nổi sẽ trở về mặc định."
    override val themeStudioResetDoneToast = "Đã đặt lại giao diện mặc định"
    override val tsTabColors = "Màu sắc"
    override val tsTabBackground = "Hình nền"
    override val tsTabHomeCard = "Thẻ Home"
    override val tsTabLayout = "Bố cục"
    override val tsTabPackage = "Gói Theme"
    override val tsPreviewBadge = "Xem trước trực tiếp"
    override val tsPreviewCardTitle = "Thẻ kính mẫu"
    override val tsPreviewCardSubtitle = "Áp dụng toàn bộ 30+ màn hình"
    override val tsPreviewAccentBtn = "Điểm nhấn"
    override val tsPreviewStickerHint = "Chạm & kéo / 2 ngón phóng to xoay Sticker trực tiếp trên thẻ"
    override val tsPureBlackTitle = "Nền đen tuyệt đối (AMOLED)"
    override val tsPureBlackDesc = "Đặt nền và bề mặt thành đen #000000 ở chế độ tối."
    override val tsKeyColorSection = "Màu chủ đạo (Key Color)"
    override val tsKeyColorAuto = "Tự động"
    override val tsKeyColorCustomBtn = "Tự chọn HSV"
    override val tsExtractBgColorTitle = "Tự lấy màu từ hình nền"
    override val tsExtractBgColorDesc = "Tự động trích màu nổi bật khi đổi ảnh hoặc video nền."
    override val tsExtractedSwatchesLabel = "Màu trích từ hình nền (Palette)"
    override val tsExtractNowBtn = "Trích màu ngay"
    override val tsPaletteStyleSection = "Phong cách bảng màu (10 kiểu)"
    override val tsColorSpecSection = "Chuẩn thuật toán màu"
    override val tsColorSpec2025 = "Spec 2025 (Mới)"
    override val tsColorSpec2021 = "Spec 2021 (Cổ điển)"
    override val tsBgMediaSection = "Ảnh nền & Hình nền động toàn app"
    override val tsPickStaticBgBtn = "Chọn ảnh nền"
    override val tsPickDynamicBgBtn = "Chọn Video / GIF"
    override val tsClearBgBtn = "Xóa nền"
    override val tsBgActivePhoto = "Đang dùng ảnh tĩnh"
    override val tsBgActiveDynamic = "Đang dùng nền động"
    override val tsBgNone = "Chưa đặt hình nền tùy chỉnh"
    override val tsVideoEngineTitle = "Engine phát Video nền"
    override val tsVideoEngineExo = "ExoPlayer (Mượt)"
    override val tsVideoEngineNative = "Native (Nhẹ pin)"
    override val tsDynamicMuteTitle = "Tắt tiếng video nền"
    override val tsDynamicMuteDesc = "Khuyên bật để không ảnh hưởng âm thanh nhạc hoặc game."
    override val tsDynamicSpeedLabel = "Tốc độ phát video"
    override val tsBgBlurLabel = "Độ mờ nền (Blur)"
    override val tsBgScrimLabel = "Lớp phủ tối / sáng (Scrim)"
    override val tsCardAlphaLabel = "Độ đậm thẻ kính (Card Alpha)"
    override val tsHeroMediaSection = "Ảnh nền / Nền động thẻ Trang chủ"
    override val tsPickHeroBannerBtn = "Chọn ảnh thẻ"
    override val tsPickHeroDynamicBtn = "Chọn Video / GIF"
    override val tsClearHeroBtn = "Xóa ảnh thẻ"
    override val tsHeroScrimLabel = "Lớp phủ đọc chữ thẻ Home"
    override val tsHeroTextSection = "Nội dung & Trang trí thẻ Home"
    override val tsCustomHomeTitleLabel = "Tiêu đề tùy chỉnh (để trống = mặc định)"
    override val tsCustomHomeTitleHint = "VD: iQOO Neo 10 Pro+ • OriginHooks"
    override val tsHideHomeSubtitleTitle = "Ẩn dòng trạng thái phụ"
    override val tsHideHomeSubtitleDesc = "Giữ thẻ Trang chủ tối giản, tập trung vào ảnh banner & Sticker."
    override val tsHideHomeDecorTitle = "Ẩn vòng tròn trạng thái góc phải"
    override val tsHideHomeDecorDesc = "Ẩn biểu tượng vòng tròn tích xanh/cảnh báo ở góc dưới phải."
    override val tsStickersSection = "Nhãn dán (Stickers — PNG / WebP / GIF)"
    override val tsAddStickerBtn = "Thêm Sticker"
    override val tsStickersEmpty = "Chưa có Sticker nào. Thêm ảnh PNG trong suốt hoặc GIF động rồi kéo thả ngay trên khung xem trước."
    override val tsStickerSizeLabel = "Kích thước Sticker"
    override val tsStickerRotationLabel = "Góc xoay"
    override val tsStickerOpacityLabel = "Độ mờ đục"
    override val tsStickerCenterBtn = "Căn giữa"
    override val tsStickerDeleteBtn = "Xóa Sticker"
    override val tsFloatingBarTitle = "Thanh điều hướng nổi (Floating Bar)"
    override val tsFloatingBarDesc = "Chuyển thanh tab dưới đáy thành dạng viên thuốc nổi bo tròn kiểu Miuix."
    override val tsShowBadgesTitle = "Hiển thị nhãn Mới / Fix"
    override val tsShowBadgesDesc = "Hiện chấm báo và nhãn tính năng mới hoặc vừa sửa lỗi trên danh sách."
    override val tsPackageSection = "Xuất & Nhập gói chủ đề (.ohtheme)"
    override val tsPackageDesc = "Đóng gói toàn bộ màu sắc, ảnh nền, banner thẻ Home và Sticker thành 1 tệp .ohtheme để sao lưu hoặc chia sẻ."
    override val tsIncludeVideoTitle = "Đính kèm video nền động"
    override val tsIncludeVideoDesc = "Bao gồm tệp MP4/WebM khi xuất gói (tệp xuất sẽ nặng hơn)."
    override val tsExportThemeBtn = "Xuất gói .ohtheme"
    override val tsImportThemeBtn = "Nhập gói .ohtheme"
    override val tsExportSuccessFmt = "Đã xuất gói Theme (%d tệp • %s)"
    override val tsImportSuccessFmt = "Đã áp dụng gói Theme (%d tài nguyên)"
    override val tsMediaPickedToast = "Đã cập nhật hình ảnh / video"
    override val tsMediaErrorPrefix = "Không thể nạp tệp"
    override val featMusicIslandVisualizerTitle = "Visualizer nhạc trên Đảo"
    override val featMusicIslandVisualizerDesc = "Hiển thị thanh visualizer động trong Origin Island khi đang phát nhạc."
    override val featMusicIslandVisualizerLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.systemuiplugin"
    override val musicWaveSettingsTitle = "Cài đặt visualizer"
    override val musicWaveSettingsDesc = "Chọn số thanh, tần số và màu sắc của visualizer."
    override val musicWaveBarsTitle = "Số thanh"
    override val musicWaveBarsDesc = "Số thanh visualizer hiển thị (1–12). Mặc định là 5. Đổi số thanh sẽ đặt lại tần số về mặc định."
    override val musicWaveFrequenciesTitle = "Tần số các thanh"
    override val musicWaveFrequenciesDesc = "Chạm vào một thanh để đặt tần số phản ứng. Tần số lân cận tự động chia dải phổ."
    override val musicWaveExactModeTitle = "Phản ứng theo tần số chính xác"
    override val musicWaveExactModeDesc = "Mỗi thanh chỉ phản ứng với một dải hẹp quanh tần số của nó thay vì toàn bộ khoảng giữa các thanh lân cận."
    override val musicWaveBandwidthTitle = "Độ rộng phản hồi"
    override val musicWaveBandwidthDesc = "Dải quanh tần số của thanh rộng bao nhiêu. 0% là đúng một tần số."
    override val musicWaveSensitivityTitle = "Độ nhạy"
    override val musicWaveSensitivityDesc = "Điều chỉnh mức độ phản ứng của các thanh với nhạc."
    override val musicWaveDelayTitle = "Độ trễ phản hồi của các thanh"
    override val musicWaveDelayDesc = "Giá trị thấp: các thanh phản ứng và rơi xuống ngay lập tức theo âm thanh; giá trị cao: phản ứng có độ trễ và mượt hơn."
    override val musicWaveMinBrightnessTitle = "Độ sáng tối thiểu của thanh (Tự động)"
    override val musicWaveMinBrightnessDesc = "Ở chế độ màu tự động, các màu bìa album tối được làm sáng lên tối thiểu tới mức này để các thanh không bị chìm trên đảo đen. 0% là tắt."
    override val musicWaveTapLaunchAppTitle = "Mở ứng dụng nhạc khi chạm vào trình phát phóng to"
    override val musicWaveTapLaunchAppDesc = "Tắt (mặc định): chạm vào trình phát đã phóng to sẽ mở Origin Player gốc như khi ở kích thước thường. Bật: chạm sẽ mở ứng dụng nhạc."
    override val musicWaveStyleTitle = "Kiểu visualizer"
    override val musicWaveStyleDesc = "Hình dạng visualizer: thanh, đường, vòng tròn hoặc chấm."
    override val musicWaveStyleBars = "Thanh"
    override val musicWaveStyleLine = "Đường"
    override val musicWaveStyleCircle = "Vòng tròn"
    override val musicWaveStyleDots = "Chấm"
    override val musicWaveBarLabelFmt = "Thanh %1\$d"
    override val musicWaveBandSummaryFmt = "Dải: %1\$d–%2\$d Hz"
    override val musicWaveFreqValueFmt = "%1\$d Hz"
    override val musicWaveFreqDialogTitleFmt = "Tần số thanh %1\$d"
    override val musicWaveFreqDialogHint = "Tần số, Hz"
    override val musicWaveFreqApply = "Áp dụng"
    override val musicWaveResetTitle = "Đặt lại tần số"
    override val musicWaveResetDesc = "Khôi phục phân bố tần số mặc định theo số thanh hiện tại."
    override val musicWaveDetailNote = "Mỗi thanh phản ứng với dải tần giữa trung điểm các thanh lân cận. Ví dụ 60 Hz cho âm trầm, 2000 Hz cho trung cao và cao. Thay đổi áp dụng ngay trên Đảo."
    override val musicWaveColorTitle = "Màu các thanh"
    override val musicWaveColorDesc = "Tự động lấy màu từ bìa nhạc hoặc chọn một màu cố định cho tất cả các thanh."
    override val musicWaveColorAuto = "Tự động"
    override val musicWaveColorPickerTitle = "Màu các thanh"
    override val musicWaveColorOpacity = "Độ trong suốt"
    override val featIslandPlayPanelTitle = "Bảng phát nhạc mở rộng cho app bên thứ 3"
    override val featIslandPlayPanelDesc = "Hiển thị tên bài hát, ca sĩ, ảnh bìa, nút điều khiển và thanh tiến trình thật trong bảng nhạc mở rộng."
    override val featIslandPlayPanelLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.musicwidgetmix"
    override val featSafeMediaVolumeTitle = "Bỏ giới hạn âm lượng an toàn (Safe Media Volume)"
    override val featSafeMediaVolumeDesc = "Tắt cảnh báo âm lượng lớn, tự động hạ âm lượng tai nghe Bluetooth/có dây và hộp thoại an toàn thính giác (CSD) khi nghe nhạc bằng tai nghe."
    override val featSafeMediaVolumeLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val featuresSwitchToGridDesc = "Đổi sang dạng lưới 2 cột"
    override val featuresSwitchToListDesc = "Đổi về dạng danh sách thu gọn"
    override val tsFeaturesGridTitle = "Tab Tính năng dạng lưới 2 cột"
    override val tsFeaturesGridDesc = "Chuyển tab Tính năng giữa danh sách thu gọn ban đầu và lưới ô danh mục 2 cột."
    override val uiStyleTitle = "Phong cách giao diện"
    override val uiStyleDesc = "Chuyển giữa Miuix gốc và Material 3 Expressive (kiểu SukiSU Nova)."
    override val uiStyleMiuix = "Miuix"
    override val uiStyleMaterial = "Material"
    override val tsPureMiuixChip = "Thuần Miuix"
    override val tsTextColorSection = "Màu chữ tùy chỉnh"
    override val tsTextColorDesc = "Chọn màu chữ nổi bật hơn nếu chữ bị trùng màu với hình nền tùy chỉnh."
    override val tsTextColorCustomBtn = "Chọn màu chữ tùy chỉnh (HSV)"
    override val tsBgCropBtn = "Cắt & Chỉnh vị trí"
    override val tsHeroCropBtn = "Cắt & Chỉnh vị trí"
    override val tsCropDialogTitleBg = "Chỉnh khung hình nền"
    override val tsCropDialogTitleHero = "Chỉnh khung ảnh thẻ"
    override val tsCropHint = "Kéo bằng 1 ngón để chọn vùng hiển thị, chụm 2 ngón để thu phóng."
    override val tsCropZoomLabel = "Thu phóng"
    override val tsCropPosXLabel = "Vị trí ngang (Trái / Phải)"
    override val tsCropPosYLabel = "Vị trí dọc (Trên / Dưới)"
    override val tsCropPresetLeft = "Trái"
    override val tsCropPresetCenter = "Giữa"
    override val tsCropPresetRight = "Phải"
    override val tsCropPresetTop = "Trên"
    override val tsCropPresetBottom = "Dưới"
    override val tsStickerRemoveBgBtn = "Xóa nền sticker"
    override val tsStickerRestoreBgBtn = "Khôi phục ảnh gốc"
    override val sbMarqueeShowLandscapeTitle = "Hiển thị khi xoay ngang"
    override val sbMarqueeShowLandscapeDesc = "Tắt để tự động ẩn dải chữ chạy khi màn hình xoay ngang."
    override val sbMarqueeShowInGameTitle = "Hiển thị khi chơi game"
    override val sbMarqueeShowInGameDesc = "Tắt để tự động ẩn dải chữ chạy khi đang vào game (Chế độ trò chơi)."
    override val sbTempRefreshTitle = "Chu kỳ cập nhật nhiệt độ"
    override val sbPowerRefreshTitle = "Chu kỳ cập nhật công suất"
    override val sbCpuRefreshTitle = "Chu kỳ cập nhật CPU %"
    override val sbCpuFreqRefreshTitle = "Chu kỳ cập nhật CPU GHz"
    override val sbGpuRefreshTitle = "Chu kỳ cập nhật GPU %"
    override val featExtinguishTitle = "Tắt màn chạy ngầm (Extinguish)"
    override val featExtinguishDesc = "Ngắt nguồn tấm nền / đèn nền OLED thật trong system_server để treo game & chạy nền không cần Shizuku, tích hợp nút GameCube & Quick Settings."
    override val featExtinguishLsposedHint = "Yêu cầu LSPosed • Phạm vi: system, com.android.systemui & com.vivo.gamecube"
    override val extinguishModeSection = "Chế độ ngắt tấm nền"
    override val extinguishModePowerOff = "Ngắt nguồn (Power Off)"
    override val extinguishModeBrightness = "Đèn nền -1 (OLED)"
    override val extinguishModeDesc = "Ngắt nguồn tấm nền tiết kiệm pin tối đa; Đèn nền -1 tương thích cao nếu game bị dừng khi tắt hiển thị."
    override val extinguishControlsSection = "Điều khiển & Bảo vệ"
    override val extinguishGameCubeBtnTitle = "Nút nhanh trong thanh bên GameCube"
    override val extinguishGameCubeBtnDesc = "Thêm ô 'Tắt màn' ngay trong Công cụ trò chơi GameCube cạnh ROG Info (nhấn để mở bảng tùy chỉnh & tắt màn)."
    override val extinguishFloatingBtnTitle = "Nút nổi điều khiển nhanh"
    override val extinguishFloatingBtnDesc = "Hiện nút tròn nhỏ kéo thả được trên mép màn hình (chạm tắt màn, giữ lâu chọn hẹn giờ)."
    override val extinguishWakeVolumeTitle = "Mở màn hình bằng phím Âm lượng"
    override val extinguishWakeVolumeDesc = "Bấm Tăng hoặc Giảm âm lượng để bật sáng lại ngay lập tức (phím Nguồn luôn luôn mở lại được)."
    override val extinguishTouchLockTitle = "Khóa chạm chống bấm nhầm"
    override val extinguishTouchLockDesc = "Chặn toàn bộ cảm ứng khi đang tắt màn (chạm nhanh 5 lần liên tiếp để mở khẩn cấp)."
    override val extinguishTimerTitle = "Hẹn giờ tự bật sáng lại"
    override val extinguishTestBtn = "Thử tắt màn ngay (sau 1.2s)"
    override val extinguishEnableFirstToast = "Hãy bật công tắc tính năng trước khi thử"
    override val extinguishTestToast = "Đang tắt màn • Bấm phím Nguồn hoặc Âm lượng để mở lại"
    override val extinguishNote = "Chạy trực tiếp qua system_server không cần Shizuku hay Trợ năng. Phím Nguồn, cuộc gọi đến, hoặc chạm nhanh 5 lần luôn tự động bật lại màn hình an toàn. Bạn cũng có thể thêm ô Quick Settings 'Extinguish' vào Trung tâm điều khiển."
    override val featIslandGlowTitle = "Trang trí & Hiệu ứng Đảo"
    override val featIslandGlowDesc = "Viền phát sáng (11 kiểu), Hào quang bên trong Đảo (13 hiệu ứng), Vòng tiến độ & Ảnh nền tùy chỉnh khi mở rộng."
    override val featIslandGlowLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui & com.vivo.systemuiplugin"
    override val islandGlowStyleSection = "Viền phát sáng Đảo (Edge Glow)"
    override val islandGlowStyleBreathing = "Nhịp thở"
    override val islandGlowStyleFlowing = "Chạy viền"
    override val islandGlowStyleStatic = "Tĩnh"
    override val islandGlowColorModeTitle = "Nguồn màu viền"
    override val islandGlowColorAuto = "Tự động"
    override val islandGlowColorCustom = "Tự chọn"
    override val islandGlowWidthTitle = "Độ dày viền sáng"
    override val islandGlowIntensityTitle = "Cường độ phát sáng"
    override val islandGlowSpeedTitle = "Tốc độ chuyển động"
    override val islandGlowNote = "Vẽ trực tiếp bằng phần cứng quanh khung động DynamicCapsuleContainer trên cả OriginOS 5 & 6 (giới hạn 30fps mượt mà), tự bám sát chuyển động co giãn lò xo và tự nghỉ 0% CPU khi ẩn đảo."
    override val islandEdgeStyleOff = "Tắt"
    override val islandEdgeStyleRainbow = "Cầu vồng"
    override val islandEdgeStyleComet = "Sao chổi"
    override val islandEdgeStyleNeon = "Neon Cyber"
    override val islandEdgeStylePulse = "Xung Cyan"
    override val islandEdgeStyleAurora = "Cực quang"
    override val islandEdgeStyleMusicBeat = "Nhịp nhạc"
    override val islandEdgeStyleDualComets = "Sao chổi đôi"
    override val islandEdgeStylePrismCrystal = "Pha lê"
    override val islandEdgeStyleGyroGlass = "Kính Gyroscope (OS 7)"
    override val islandSysBatteryOs7Section = "Đảo Pin & Cảnh báo pin yếu (OS 7)"
    override val islandSysBatteryStyleTitle = "Kiểu icon pin trên Đảo"
    override val islandSysBatteryStyleDesc = "Chọn kiểu biểu tượng pin chuẩn OriginOS 7 khi cắm sạc hoặc cảnh báo pin yếu"
    override val islandSysBatteryStyleCircle = "Tròn"
    override val islandSysBatteryStyleHor = "Ngang"
    override val islandSysBatteryStyleVer = "Dọc"
    override val islandSysBatteryPreviewBtn = "Xem thử trên Đảo"
    override val islandSysLowBatTitle = "Cảnh báo pin yếu tuỳ chỉnh trên Đảo"
    override val islandSysLowBatDesc = "Tự động hiện nhắc pin yếu trên Đảo khi pin xuống dưới mốc bạn chọn"
    override val islandSysLowBatLevelTitle = "Mốc % cảnh báo pin yếu"
    override val islandContentSwitchAnimTitle = "Chuyển cảnh chữ & icon mượt (OS 7)"
    override val islandContentSwitchAnimDesc = "Hiệu ứng trượt & phóng mượt khi Đảo đổi tên bài hát, icon hoặc nội dung mới"
    override val islandTimerStyleTitle = "Kiểu chuyển số đồng hồ trên Đảo"
    override val islandTimerStyleDesc = "Mượt: các chữ số đổi cuộn như đồng hồ cơ; Cổ điển: nhảy số tức thì như kiểu cũ."
    override val islandTimerStyleSmooth = "Mượt"
    override val islandTimerStyleClassic = "Cổ điển (Cũ)"
    override val featKeyguardElasticTitle = "Đàn hồi bàn phím PIN / Pattern (OS 7)"
    override val featKeyguardElasticDesc = "Hiệu ứng nhấn phím nảy lò xo và bung tầng mượt chuẩn OriginOS 7 cho màn hình khóa PIN & Hình vẽ"
    override val featKeyguardElasticLsposedHint = "Bật phạm vi System UI trong LSPosed để kích hoạt hiệu ứng đàn hồi màn hình khóa."
    override val keyguardElasticConfigSection = "Hiệu ứng đàn hồi màn hình khóa"
    override val keyguardElasticKeyPressTitle = "Nảy phím khi chạm"
    override val keyguardElasticKeyPressDesc = "Nén nhẹ khi nhấn và bung đàn hồi lò xo khi nhả phím số PIN / lưới hình vẽ"
    override val keyguardElasticAppearTitle = "Bung tầng khi mở khóa"
    override val keyguardElasticAppearDesc = "Các hàng phím PIN bung dần từng lớp và lưới hình vẽ phóng đàn hồi khi mở màn hình nhập mật khẩu"
    override val keyguardElasticStrengthTitle = "Cường độ đàn hồi"
    override val keyguardElasticNote = "Tương thích hoàn toàn với OriginOS 5, 6 & 7 và tính năng Trộn bàn phím PIN ngẫu nhiên. Trên OriginOS 7 gốc, hiệu ứng bung tầng tự động nhường cho hoạt ảnh có sẵn của hệ thống."
    override val islandGlowExpandedTitle = "Giữ viền khi Đảo mở rộng"
    override val islandGlowExpandedDesc = "Tiếp tục hiển thị viền phát sáng xung quanh thẻ Đảo lớn (nhạc, thông báo)."
    override val islandSpotSection = "Hào quang bên trong Đảo (Aura)"
    override val islandSpotAurora = "Bắc cực quang"
    override val islandSpotSunset = "Hoàng hôn"
    override val islandSpotNebula = "Tinh vân"
    override val islandSpotOpal = "Ánh trăng"
    override val islandSpotMusicGlow = "Màu bìa nhạc"
    override val islandSpotPrismMist = "Sương lăng kính"
    override val islandSpotLiquidWave = "Sóng lỏng Neon"
    override val islandSpotMusicWave = "Sóng nhạc lỏng"
    override val islandSpotStardust = "Đom đóm sao"
    override val islandSpotLaserBeam = "Tia Laser"
    override val islandSpotAuroraCurtains = "Màn cực quang"
    override val islandSpotHoloPrism = "Lăng kính Holo"
    override val islandSpotSolarFlare = "Bão mặt trời"
    override val islandSpotSizeTitle = "Kích thước hào quang"
    override val islandSizeCompact = "Gọn"
    override val islandSizeMedium = "Vừa"
    override val islandSizeLarge = "Lớn"
    override val islandSpotSpeedTitle = "Tốc độ hào quang"
    override val islandSpeedSlow = "Chậm"
    override val islandSpeedNormal = "Vừa"
    override val islandSpeedFast = "Nhanh"
    override val islandSpotAlphaTitle = "Độ rõ hào quang"
    override val islandSpotOnlyMusicTitle = "Chỉ hiện khi phát nhạc"
    override val islandSpotOnlyMusicDesc = "Ẩn hào quang khi không có trình phát nhạc hoạt động."
    override val islandSpotExpandedTitle = "Giữ hào quang khi mở rộng"
    override val islandSpotExpandedDesc = "Tiếp tục hiệu ứng ánh sáng bên trong thẻ Đảo mở rộng."
    override val islandRingSection = "Vòng tiến độ tải xuống (Progress Ring)"
    override val islandRingDefault = "Mặc định"
    override val islandRingThicknessTitle = "Độ dày vòng tiến độ"
    override val islandRingThin = "Mỏng"
    override val islandRingNormal = "Vừa"
    override val islandRingThick = "Dày"
    override val islandBgSection = "Ảnh nền Đảo khi mở rộng"
    override val islandBgEnableTitle = "Bật ảnh nền Đảo mở rộng"
    override val islandBgEnableDesc = "Hiển thị ảnh tùy chọn phía sau thẻ Đảo mở rộng (trình phát nhạc, thẻ lớn)."
    override val islandBgNoImage = "Chưa chọn ảnh nền"
    override val islandBgPickBtn = "Chọn ảnh"
    override val islandBgResetBtn = "Đặt lại"
    override val islandBgAlphaTitle = "Độ rõ ảnh nền"
    override val islandBgSavedToast = "Đã lưu ảnh nền Đảo mở rộng"
    override val islandBgResetToast = "Đã xóa ảnh nền Đảo mở rộng"
    override val featIslandLockTitle = "Khoá trong Đảo"
    override val featIslandLockDesc = "Hiển thị ổ khoá trong Đảo trên màn hình khoá kèm vòng quét khuôn mặt, rung khi nhận diện thất bại và hiệu ứng mở khoá; ẩn biểu tượng khuôn mặt và gợi ý của vivo. Thay đổi có hiệu lực trực tiếp, không cần khởi động lại SystemUI."
    override val featIslandLockLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui và com.vivo.systemuiplugin"
    override val featYandexMapsIslandTitle = "Yandex Maps trên Đảo"
    override val featYandexMapsIslandDesc = "Hiển thị chỉ dẫn của Yandex Maps và Navigator trên Đảo Nguyên Tử khi ứng dụng thu nhỏ: hướng rẽ, khoảng cách, ETA, làn đường và đèn giao thông. Cần bật dẫn đường nền trong Yandex Maps."
    override val featYandexMapsIslandLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui & com.vivo.systemuiplugin"
    override val featIslandSysEventsTitle = "Sự kiện hệ thống trên Đảo"
    override val featIslandSysEventsDesc = "Hiển thị Đảo cho Sạc pin / FlashCharge, Tai nghe Bluetooth & % pin, Đèn pin (chạm để tắt), và chỉ báo Mic / Camera."
    override val featIslandSysEventsLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui & com.vivo.systemuiplugin"
    override val islandSysEventsSection = "Loại sự kiện hệ thống"
    override val islandSysChargingTitle = "Sạc pin & FlashCharge"
    override val islandSysChargingDesc = "Hiện vòng % pin và trạng thái sạc nhanh / không dây khi cắm cáp."
    override val islandSysBluetoothTitle = "Bluetooth & Tai nghe TWS"
    override val islandSysBluetoothDesc = "Hiện tên thiết bị và % pin khi kết nối tai nghe / loa Bluetooth."
    override val islandSysFlashlightTitle = "Đèn pin (Chạm 1 lần để tắt)"
    override val islandSysFlashlightDesc = "Hiển thị đảo khi bật đèn pin, chạm trực tiếp lên đảo để tắt nhanh."
    override val islandSysPrivacyTitle = "Chỉ báo Quyền riêng tư (Mic / Camera)"
    override val islandSysPrivacyDesc = "Cảnh báo trực tiếp trên đảo khi ứng dụng đang dùng Micro hoặc Camera."
    override val islandSysEventsNote = "Hoạt động ổn định trên cả OriginOS 5 & 6. Khi bật đèn pin, chỉ cần chạm lên viên thuốc Đảo để tắt ngay không cần kéo bảng điều khiển."
    override val featIslandAodMusicTitle = "Bìa nhạc trên Màn hình luôn bật (AOD)"
    override val featIslandAodMusicDesc = "Hiển thị ảnh bìa, tên bài hát và ca sĩ của ứng dụng nhạc bên thứ 3 (Spotify, YouTube Music...) ngay trên AOD."
    override val featIslandAodMusicLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.nightpearl + com.android.systemui + com.vivo.sps / com.vivo.musicwidgetmix (Always-On Display)"
    override val islandMusicLockscreenTitle = "Hiện nhạc thứ 3 trên Màn hình khóa"
    override val islandMusicLockscreenDesc = "Cho phép Spotify, YouTube Music... hiển thị thẻ nhạc trên màn hình khóa."
    override val islandMusicBlacklistTitle = "Danh sách đen app nhạc"
    override val islandMusicBlacklistDesc = "Loại trừ các ứng dụng không muốn hiện lên đảo nhạc"
    override val islandDownloadsTitle = "Tiến độ tải xuống"
    override val islandDownloadsDesc = "Hiện vòng tiến độ tải từ trình duyệt, Google Play, ADM, Telegram..."
    override val islandDownloadPercentOutsideTitle = "Hiện % bên ngoài vòng tiến độ"
    override val islandDownloadPercentOutsideDesc = "Vẽ con số % sắc nét ngay bên trái vòng tròn tải xuống."
    override val islandDownloadExitAnimTitle = "Hiệu ứng thu app tải về Đảo"
    override val islandDownloadExitAnimDesc = "Khi vuốt về màn hình chính từ app đang tải, cửa sổ sẽ thu thẳng vào Đảo (cần phạm vi Launcher)."
    override val islandDownloadBlacklistTitle = "Danh sách đen tải xuống"
    override val islandDownloadBlacklistDesc = "Bỏ qua thông báo tải xuống từ các app đã chọn"
    override val islandExpandAllTitle = "Mở rộng thẻ Đảo cho mọi ứng dụng"
    override val islandExpandAllDesc = "Chạm vào Đảo để mở thẻ lớn xem chi tiết & nút thao tác thay vì vào thẳng ứng dụng (OTP vẫn chạm 1 lần để sao chép)"
    override val islandExpandAppsTitle = "Ứng dụng mở rộng thẻ Đảo"
    override val islandExpandAppsDesc = "Chọn từng ứng dụng muốn chạm để mở rộng thẻ Đảo lớn (Đồng hồ bấm giờ/Hẹn giờ luôn hỗ trợ mở rộng)"
    override val islandSystemAppsTitle = "Thông báo ứng dụng hệ thống"
    override val islandSystemAppsDesc = "Cho phép thông báo từ ứng dụng hệ thống (Tin nhắn, Chụp/Ghi màn hình, Ghi âm, Lịch, Cài đặt...); vẫn tự lọc rác nền"
    override val islandRecordingTitle = "Ghi màn hình & Ghi âm"
    override val islandRecordingDesc = "Hiển thị đồng hồ ghi trực tiếp trên Đảo kèm thẻ mở rộng có nút Tạm dừng / Dừng ghi"
    override val islandTimersTitle = "Hẹn giờ & Bấm giờ"
    override val islandTimersDesc = "Hiển thị đồng hồ đếm ngược / bấm giờ trực tiếp trên Đảo."
    override val islandCallsTitle = "Cuộc gọi & VoIP"
    override val islandCallsDesc = "Hiển thị sóng âm cuộc gọi Zalo, Messenger, Telegram, WhatsApp, Discord..."
    override val islandTaxiTitle = "Đặt xe & Giao đồ ăn"
    override val islandTaxiDesc = "Theo dõi chuyến xe / đơn giao hàng trên Đảo (Grab, Be, Xanh SM, ShopeeFood, Gojek, Uber, Yandex...)."
    override val featLyricStripTitle = "Lời bài hát (Đảo & Trình phát)"
    override val featLyricStripDesc = "Hiển thị lời karaoke đồng bộ dưới Đảo Nguyên Tử và ngay trong Origin Player cho mọi trình phát MediaSession. Ưu tiên file .mlrc/.lrc cục bộ, sau đó tải từ LRCLIB."
    override val featLyricStripLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.android.systemui & com.vivo.musicwidgetmix"
    override val lyricModeSection = "Vị trí hiển thị lời bài hát"
    override val lyricShowStripTitle = "Thanh lời Karaoke dưới Đảo"
    override val lyricShowStripDesc = "Dải kính mờ nổi dưới Đảo Nguyên Tử với tô chữ từng từ khi có mốc .mlrc (cần com.android.systemui)."
    override val lyricStripOptionsSection = "Tuỳ chỉnh dải lời bài hát"
    override val lyricStripOnlineTitle = "Tự tải lời đồng bộ (LRCLIB)"
    override val lyricStripOnlineDesc = "Tự động tìm và lưu bộ nhớ đệm lời LRC chuẩn thời gian trên LRCLIB khi không có file .mlrc/.lrc cục bộ."
    override val lyricStripDualLineTitle = "Hiển thị 2 dòng (Xem trước câu sau)"
    override val lyricStripDualLineDesc = "Hiện thêm dòng lời tiếp theo mờ nhẹ phía dưới câu đang hát."
    override val lyricStripHideLandTitle = "Tự ẩn khi xoay ngang"
    override val lyricStripHideLandDesc = "Ẩn dải lời khi xem video toàn màn hình hoặc chơi game màn hình ngang."
    override val lyricStripOpacityTitle = "Độ mờ nền kính"
    override val lyricStripFontTitle = "Cỡ chữ lời bài hát"
    override val lyricStripOffsetYTitle = "Khoảng cách dưới Đảo"
    override val lyricStripSyncOffsetTitle = "Bù độ trễ lời (ms)"
    override val lyricStripNote = "Dùng chung file .mlrc/.lrc trong Music, Download, Documents và nguồn LRCLIB cho cả dải Karaoke dưới Đảo lẫn Origin Player. Hiệu ứng tô chữ từng từ bật khi file lời có mốc thời gian từng chữ."
    override val featPlayerLyricsTitle = "Lời bài hát trong Origin Player"
    override val featPlayerLyricsDesc = "Hiển thị lời đồng bộ ngay trong trình phát Origin Player cho mọi app nhạc dùng MediaSession (cần com.vivo.musicwidgetmix, áp dụng từ bài tiếp theo)."
    override val featPlayerLyricsLsposedHint = "Yêu cầu LSPosed • Phạm vi: com.vivo.musicwidgetmix"
    override val playerLyricsOptionsSection = "Tuỳ chỉnh Origin Player"
    override val playerLyricsFontTitle = "Cỡ chữ lời bài hát (Origin Player)"
    override val playerLyricsFontDefaultLabel = "Mặc định"
    override val featHideRotationSuggestionTitle = "Ẩn nút gợi ý xoay màn hình"
    override val featHideRotationSuggestionDesc = "Ẩn hoàn toàn nút tròn gợi ý xoay màn hình nổi lên ở góc dưới khi nghiêng máy lúc tắt Tự động xoay (hỗ trợ cả cử chỉ và 3 phím, áp dụng ngay)."
    override val featHideRotationSuggestionLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val featHideDeviceAdminsTitle = "Ẩn Quản trị viên thiết bị (theo app)"
    override val featHideDeviceAdminsDesc = "Khai báo với các ứng dụng đã chọn rằng không có Quản trị viên thiết bị hay Profile/Device Owner nào đang kích hoạt (che cả Shelter Work Profile)."
    override val featHideDeviceAdminsLsposedHint = "Yêu cầu LSPosed • Phạm vi: Khung hệ thống (system)"
    override val hideDeviceAdminsEditorTitle = "Ẩn Quản trị viên thiết bị"
    override val hideDeviceAdminsAppsSection = "Ứng dụng áp dụng"
    override val hideDeviceAdminsAppsTitle = "Chọn ứng dụng cần che"
    override val hideDeviceAdminsAppsDesc = "Các ứng dụng được chọn sẽ thấy danh sách Quản trị viên thiết bị trống hoàn toàn."
    override val hideDeviceAdminsNote = "Hook trực tiếp DevicePolicyManagerService trong system_server nên các ứng dụng được chọn không cần tích vào phạm vi LSPosed, không ảnh hưởng Cài đặt hay Shelter và có hiệu lực ngay (hỗ trợ OriginOS 5 & 6)."
    override val featLauncherGenieTitle = "Hoạt ảnh đóng mở app kiểu Genie"
    override val featLauncherGenieDesc = "Bật hiệu ứng uốn cong/hút lỏng kiểu macOS Genie 120fps bằng GPU SurfaceFlinger khi mở và đóng ứng dụng trên OriginOS 5 & 6."
    override val featLauncherGenieLsposedHint = "Yêu cầu LSPosed • Phạm vi: Màn hình chính (com.bbk.launcher2)"
    override val genieStyleSection = "Kiểu hiệu ứng & Kích hoạt"
    override val genieStyleTitle = "Kiểu uốn cong Genie"
    override val genieStyleAuto = "Tự động bóp về hướng icon (Chuẩn)"
    override val genieStyleBottom = "Luôn bóp đáy kiểu macOS Genie (\\_/)"
    override val genieStyleTop = "Luôn bóp đỉnh (/‾\\)"
    override val genieStyleSfLiquid = "Uốn cong lỏng OriginOS 6"
    override val genieOnOpenTitle = "Áp dụng khi mở ứng dụng"
    override val genieOnOpenDesc = "Cửa sổ app bung lỏng từ biểu tượng ra toàn màn hình."
    override val genieOnCloseTitle = "Áp dụng khi đóng ứng dụng"
    override val genieOnCloseDesc = "Cửa sổ app uốn cong hút mượt vào biểu tượng khi về màn hình chính."
    override val genieKeepBlurTitle = "Giữ làm mờ động khi chuyển cảnh"
    override val genieKeepBlurDesc = "Kết hợp hiệu ứng uốn GPU với làm mờ chuyển cảnh động của hệ thống."
    override val genieTuningSection = "Tinh chỉnh vật lý"
    override val geniePreviewSection = "Xem trước trực tiếp"
    override val geniePreviewTapHint = "Chạm để phát lại • cập nhật tức thì theo cả 5 thanh trượt"
    override val geniePresetsSection = "Preset nhanh"
    override val geniePresetGentle = "Nhẹ nhàng"
    override val geniePresetStandard = "Tiêu chuẩn"
    override val geniePresetSnappy = "Nhanh gọn"
    override val geniePresetExpressive = "Nổi bật"
    override val genieIntensityTitle = "Cường độ uốn cong (Bóp hình thang)"
    override val genieStretchTitle = "Độ kéo dài theo quỹ đạo"
    override val genieThrowHeightTitle = "Độ cao khi hất về"
    override val genieCornerRadiusTitle = "Độ bo góc tròn"
    override val genieStiffnessTitle = "Tốc độ / Độ cứng lò xo"
    override val genieForceStopLauncher = "Buộc dừng Màn hình chính (com.bbk.launcher2)"
    override val genieNote = "Sử dụng trực tiếp dựng hình phối cảnh GPU SurfaceFlinger 120fps trên cả OriginOS 5 & 6 kèm tự động dò lớp R8. Tùy chỉnh có hiệu lực ngay; nếu mới cấp phạm vi Launcher thì bấm Buộc dừng Màn hình chính 1 lần."
    override val featCorePatchTitle = "Vá chữ ký & Cài đặt APK (CorePatch)"
    override val featCorePatchDesc = "Bỏ qua kiểm tra chữ ký APK, cho phép hạ cấp, cài đè khác chữ ký, vượt minSdk và tắt quét Play Protect (OriginOS 5 & 6)."
    override val featCorePatchLsposedHint = "Cần bật phạm vi Khung hệ thống (system) trong LSPosed. Có hiệu lực ngay khi bật."
    override val cpSignatureSection = "Bỏ qua chữ ký & Hạ cấp"
    override val cpDowngradeTitle = "Cho phép hạ cấp ứng dụng (Downgrade)"
    override val cpDowngradeDesc = "Cho phép cài đặt phiên bản cũ đè lên phiên bản mới hơn mà không cần gỡ."
    override val cpVerificationTitle = "Bỏ qua xác minh chữ ký APK"
    override val cpVerificationDesc = "Cho phép cài APK đã chỉnh sửa nội dung hoặc chữ ký không hợp lệ."
    override val cpDigestTitle = "Cho phép cài đè khác chữ ký (Bypass Digest)"
    override val cpDigestDesc = "Cho phép cài đè ứng dụng hiện có bằng bản APK ký bằng khóa khác."
    override val cpExactSigTitle = "Cho phép Split APK khác chữ ký"
    override val cpExactSigDesc = "Bỏ kiểm tra khớp chữ ký tuyệt đối giữa gói base và các gói split (.apks/.xapk)."
    override val cpUsePrevSigTitle = "Dùng chữ ký cũ của ứng dụng đã cài (Thận trọng)"
    override val cpUsePrevSigDesc = "Giữ nguyên chứng chỉ chữ ký của bản đang cài khi cập nhật đè. Chỉ bật khi thật sự cần."
    override val cpSharedUserTitle = "Bỏ qua xác minh sharedUserId"
    override val cpSharedUserDesc = "Cho phép các gói dùng chung sharedUserId sử dụng chữ ký khác nhau."
    override val cpInstallChecksSection = "Ràng buộc cài đặt & Hệ thống"
    override val cpMinSdkTitle = "Bỏ qua giới hạn minSdkVersion"
    override val cpMinSdkDesc = "Cho phép cài APK yêu cầu phiên bản Android cao hơn phiên bản máy hiện tại."
    override val cpArscAlignTitle = "Bỏ qua ràng buộc căn lề resources.arsc"
    override val cpArscAlignDesc = "Cho phép cài APK có tệp resources.arsc bị nén hoặc chưa căn lề 4-byte."
    override val cpDisableVerifierTitle = "Tắt tác nhân quét cài đặt (Play Protect)"
    override val cpDisableVerifierDesc = "Bỏ qua bước gửi quét Play Protect / trình xác minh hệ thống khi cài APK."
    override val cpDisableDevVerifTitle = "Tắt xác minh nhà phát triển (Android 16+)"
    override val cpDisableDevVerifDesc = "Bỏ qua kiểm tra danh tính nhà phát triển trên các bản Android 16+ mới."
    override val cpDevVerifierAppTitle = "Tắt gói Android Developer Verifier (Root)"
    override val cpDevVerifierAppChecking = "Đang kiểm tra com.google.android.verifier..."
    override val cpDevVerifierAppNotInstalled = "Chưa cài đặt — chưa phát hiện com.google.android.verifier trên máy."
    override val cpDevVerifierAppDisabledDesc = "Đã tắt trên mọi người dùng (%s) — ẩn mục trong Tùy chọn nhà phát triển và chặn quét ngầm."
    override val cpDevVerifierAppEnabledDesc = "Đang bật trên %s — bật để tắt com.google.android.verifier trên tất cả người dùng (cần Root)."
    override val cpDevVerifierAppRootRequired = "Cần cấp quyền Root để tắt hoặc bật lại com.google.android.verifier."
    override val cpDevVerifierAppUpdating = "Đang cập nhật trạng thái com.google.android.verifier..."
    override val cpHiddenApiSysAppTitle = "Mở Hidden API cho app hệ thống đã sửa chữ ký"
    override val cpHiddenApiSysAppDesc = "Giúp ứng dụng hệ thống đã mod (mất chữ ký platform) gọi được Hidden API không bị crash."
    override val cpDisableAdbRestrictTitle = "Tắt hạn chế cài/gỡ qua ADB (OriginOS)"
    override val cpDisableAdbRestrictDesc = "Bỏ qua bước xác minh / hỏi mật khẩu của Vivo khi cài đặt hoặc gỡ ứng dụng qua ADB."
    override val cpBypassBlocklistTitle = "Bỏ qua danh sách đen cấm cài đặt (OriginOS)"
    override val cpBypassBlocklistDesc = "Bỏ qua chặn cài từ danh sách đen máy chủ/nội bộ Vivo và CoreAppsGuard (mã lỗi -201/-903/-904/-909/-910)."
    override val cpNote = "Bản vá sạch (clean-room) cho PackageManager trên OriginOS 5 & 6 (phạm vi system). Nếu đang cài module CorePatch rời trong LSPosed, hãy tắt module rời để tránh hook chồng nhau. Bật/tắt có hiệu lực tức thì không cần khởi động lại."
    override val featInstallerLockerTitle = "Khóa trình cài đặt (Installer Locker)"
    override val featInstallerLockerDesc = "Chặn và chuyển hướng mọi yêu cầu cài đặt APK, phiên cài đặt (CONFIRM_INSTALL) và gỡ cài đặt sang trình cài đặt bạn chọn."
    override val featInstallerLockerLsposedHint = "Chỉ cần bật phạm vi Khung hệ thống (system) trong LSPosed — tự áp dụng toàn hệ thống không cần chọn từng app."
    override val ilTargetSection = "Trình cài đặt đích (Chạm để chọn • Nhấn giữ để bật Force Component)"
    override val ilSystemDefaultTitle = "Mặc định hệ thống"
    override val ilSystemDefaultDesc = "Dùng trình cài đặt mặc định của hệ thống"
    override val ilNoInstallersFound = "Không tìm thấy trình cài đặt APK nào trên thiết bị."
    override val ilOptionsSection = "Tùy chọn chuyển hướng"
    override val ilInterceptSessionTitle = "Chặn phiên cài đặt hiện đại (Session Install)"
    override val ilInterceptSessionDesc = "Chuyển hướng hộp thoại xác nhận CONFIRM_INSTALL của các app dùng PackageInstaller.Session / split APK."
    override val ilInterceptUninstallTitle = "Chuyển hướng gỡ cài đặt"
    override val ilInterceptUninstallDesc = "Chuyển các yêu cầu gỡ ứng dụng (ACTION_DELETE / UNINSTALL_PACKAGE) sang trình cài đặt đã khóa."
    override val ilForceComponentTitle = "Cưỡng chế gọi Activity đích (Force Component)"
    override val ilForceComponentDesc = "Chỉ định thẳng lớp Activity của trình cài đặt đích để vượt qua app cố tình gọi cứng trình cài đặt hệ thống."
    override val ilFixUriPermTitle = "Tự động cấp quyền đọc URI (Android 14–16)"
    override val ilFixUriPermDesc = "Tự thêm FLAG_GRANT_READ_URI_PERMISSION khi chuyển hướng tệp APK để tránh lỗi quyền đọc đường dẫn."
    override val ilNote = "Bộ định tuyến trình cài đặt clean-room trong system_server cho OriginOS 5 & 6. Tự động hoàn nguyên về trình cài đặt gốc nếu app đích bị gỡ hoặc không hỗ trợ hành động đó. Hãy tắt module InxLocker rời trong LSPosed nếu có."
    override val featCustomFpIconTitle = "Ảnh biểu tượng vân tay tùy chỉnh"
    override val featCustomFpIconDesc = "Thay icon vân tay màn hình khóa, AOD và hộp thoại xác minh trong ứng dụng (BiometricPrompt) bằng ảnh PNG/JPG/WebP, ảnh động GIF hoặc 6 mẫu vector kèm tách nền, cắt hình, viền, hào quang."
    override val featCustomFpIconLsposedHint = "Yêu cầu LSPosed • Phạm vi: FingerprintUI (com.vivo.fingerprintui) + System UI (cho hộp thoại trong app)"
    override val fpIconEditorTitle = "Biểu tượng vân tay tùy chỉnh"
    override val fpIconPreviewLock = "Màn hình khóa"
    override val fpIconPreviewAod = "AOD"
    override val fpIconPreviewAodStockHint = "Giữ icon mặc định hệ thống trên AOD"
    override val fpIconStatusSection = "Trạng thái phạm vi (Scope)"
    override val fpIconScopeNote = "Bật công tắc tính năng này và tick FingerprintUI (com.vivo.fingerprintui) trong LSPosed. Bấm Buộc dừng 1 lần sau khi cấp phạm vi lần đầu; các lần chỉnh sau tự áp dụng tức thì."
    override val fpIconForceStopBtn = "Buộc dừng FingerprintUI (com.vivo.fingerprintui)"
    override val fpIconSourceSection = "Nguồn ảnh & Mẫu có sẵn"
    override val fpIconPickMediaBtn = "Chọn ảnh / GIF từ thư viện"
    override val fpIconPresetCyber = "Vòng Cyber"
    override val fpIconPresetBio = "Lõi vân tay"
    override val fpIconPresetOrb = "Cầu năng lượng"
    override val fpIconPresetStar = "Sao hào quang"
    override val fpIconPresetHeart = "Tim phát sáng"
    override val fpIconPresetHex = "Khiên lục giác"
    override val fpIconDisplaySection = "Kích thước, Vị trí & Độ mờ"
    override val fpIconSizeLabel = "Kích thước biểu tượng"
    override val fpIconLockAlphaLabel = "Độ rõ trên màn hình khóa"
    override val fpIconPosXLabel = "Dịch ngang trên màn hình"
    override val fpIconPosYLabel = "Dịch dọc trên màn hình"
    override val fpIconResetPosBtn = "Đặt lại vị trí về tâm cảm biến"
    override val fpIconSuppressEntranceTitle = "Chặn hoạt ảnh xuất hiện mặc định"
    override val fpIconSuppressEntranceDesc = "Ngăn chuỗi khung hình theme gốc đè lên ảnh tùy chỉnh khi sáng màn hình (vẫn giữ hiệu ứng nhấn vân tay)."
    override val fpIconEditSection = "Khung hình, Tách nền & Biến đổi"
    override val fpIconShapeLabel = "Kiểu cắt khung hình"
    override val fpIconShapeOriginal = "Nguyên bản"
    override val fpIconShapeCircle = "Tròn"
    override val fpIconShapeSquircle = "Bo mềm"
    override val fpIconShapeHexagon = "Lục giác"
    override val fpIconShapeDiamond = "Kim cương"
    override val fpIconRotationLabel = "Góc xoay ảnh"
    override val fpIconFlipHBtn = "Lật ngang"
    override val fpIconEffectsSection = "Viền, Hào quang & Nền kính"
    override val fpIconBorderTitle = "Viền khung biểu tượng"
    override val fpIconBorderDesc = "Vẽ đường viền sắc nét bám theo kiểu khung hình đã chọn."
    override val fpIconBorderWidthLabel = "Độ dày viền"
    override val fpIconGlowTitle = "Hào quang phát sáng"
    override val fpIconGlowDesc = "Tạo quầng sáng mềm xung quanh biểu tượng vân tay."
    override val fpIconGlowIntensityLabel = "Cường độ hào quang"
    override val fpIconBackdropTitle = "Nền kính tối phía sau"
    override val fpIconBackdropDesc = "Thêm lớp nền tối mờ giúp biểu tượng nổi bật rõ trên hình nền sáng."
    override val fpIconBackdropAlphaLabel = "Độ tối lớp nền"
    override val fpIconAodSection = "Màn hình luôn bật (AOD)"
    override val fpIconAodModeLabel = "Hiển thị trên AOD"
    override val fpIconAodDimmed = "Giữ màu (làm dịu)"
    override val fpIconAodGrayscale = "Đen trắng / Đơn sắc"
    override val fpIconAodSame = "Giống màn hình khóa"
    override val fpIconAodStock = "Giữ icon hệ thống"
    override val fpIconAodAlphaLabel = "Độ sáng trên AOD"
    override val fpIconAodTintTitle = "Phủ màu riêng cho AOD"
    override val fpIconAodTintDesc = "Nhuộm một màu dịu riêng trên AOD để đồng bộ đồng hồ và giảm lưu ảnh OLED."
    override val fpIconBiometricSection = "Hộp thoại xác minh ứng dụng"
    override val fpIconBiometricTitle = "Áp dụng cho BiometricPrompt trong ứng dụng"
    override val fpIconBiometricDesc = "Thay luôn icon vân tay trên hộp thoại xác minh sinh trắc học (Bitwarden, ngân hàng, khóa mật khẩu...). Cần cấp phạm vi System UI."
    override val fpIconNote = "Hook trực tiếp lớp vẽ Vulkan trong com.vivo.fingerprintui (màn hình khóa & AOD) và BaseFpAnimActionView trong com.android.systemui (hộp thoại xác minh ứng dụng) bằng reflection động (hỗ trợ OriginOS 5, 6 & 7). Không ảnh hưởng mở khóa vân tay siêu âm/quang học; ảnh GIF tự tạm dừng khi đóng hộp thoại hoặc tắt màn hình."

    // ---- Bộ tùy biến BBK Launcher (OriginCeiler) ----
    override val launcherColorDefault = "Mặc định"

    override val featLauncherGridTitle = "Lưới màn hình chính tùy chỉnh"
    override val featLauncherGridDesc = "Tùy chỉnh số cột và hàng trên Màn hình chính vượt giới hạn gốc, tự động co giãn thư mục & tiện ích cho vừa khít."
    override val featLauncherGridLsposedHint = "Bật phạm vi: Màn hình chính OriginOS (com.bbk.launcher2), sau đó buộc dừng Launcher."
    override val launcherGridSection = "Kích thước lưới tùy chỉnh"
    override val launcherGridColsTitle = "Số cột"
    override val launcherGridRowsTitle = "Số hàng"
    override val launcherGridRowSpacingTitle = "Khoảng cách giữa các hàng"
    override val launcherSearchPillSection = "Nút Tìm kiếm ở dưới"
    override val launcherSearchOffsetTitle = "Vị trí lên / xuống"
    override val launcherSearchScaleTitle = "Kích thước nút Tìm kiếm"
    override val launcherGridStockSection = "Lưới gốc tham chiếu (Tự căn vừa)"
    override val launcherGridOrigColsTitle = "Số cột gốc"
    override val launcherGridOrigRowsTitle = "Số hàng gốc"
    override val launcherGridNote = "Tự động ghép hồ sơ mật độ gốc của OriginOS Launcher (4x6 / 4x7 / 5x9), căn vừa khít ô lưới, khung viền lưới, thư mục và tiện ích mà không làm hỏng lưới gốc. Bấm Buộc dừng Launcher nếu cần sắp xếp lại hoàn toàn dữ liệu màn hình."

    override val featLauncherIconSizeTitle = "Tùy chỉnh kích thước biểu tượng"
    override val featLauncherIconSizeDesc = "Phóng to/thu nhỏ biểu tượng trên màn hình chính và thanh Dock từ 70% đến 150% theo thời gian thực không bị cắt viền."
    override val featLauncherIconSizeLsposedHint = "Bật phạm vi: Màn hình chính OriginOS (com.bbk.launcher2)."
    override val launcherIconSizeSection = "Tỷ lệ biểu tượng"
    override val launcherIconSizeSliderTitle = "Kích thước icon màn hình chính & Dock"
    override val launcherIconLabelSizeSliderTitle = "Cỡ chữ tên ứng dụng"
    override val launcherIconSizeNote = "Áp dụng tức thì khi kéo thanh trượt mà không cần khởi động lại Launcher, vẫn giữ nguyên hiệu ứng phóng to/thu nhỏ khi mở app."

    override val featLauncherHidePillTitle = "Ẩn thanh cử chỉ trên Màn hình chính"
    override val featLauncherHidePillDesc = "Tự động làm mờ ẩn thanh điều hướng dưới đáy khi ở Màn hình chính, và tự hiện lại mượt mà khi mở ứng dụng."
    override val featLauncherHidePillLsposedHint = "Bật phạm vi: Màn hình chính (com.bbk.launcher2) & Vivo UpSlide (com.vivo.upslide)."
    override val launcherHidePillRestartBtn = "Khởi động lại Launcher & UpSlide"
    override val launcherHidePillNote = "Theo dõi trạng thái màn hình chính ở com.bbk.launcher2 và làm mờ mượt thanh HomeIndicatorView bên com.vivo.upslide. Cần bật đủ cả 2 phạm vi."

    override val featLauncherShakeTitle = "Vật lý lắc rơi biểu tượng"
    override val featLauncherShakeDesc = "Lắc điện thoại ở Màn hình chính để toàn bộ icon rơi xuống theo vật lý 2D (trọng lực nghiêng máy, va chạm, nảy và kéo thả)."
    override val featLauncherShakeLsposedHint = "Bật phạm vi: Màn hình chính OriginOS (com.bbk.launcher2)."
    override val launcherShakeSection = "Cảm biến lắc"
    override val launcherShakeSensTitle = "Ngưỡng lực lắc (càng thấp càng nhạy)"
    override val launcherShakeTestBtn = "Lắc thử ngay"
    override val launcherShakeNote = "Có thể dùng tay kéo/ném icon hoặc nghiêng máy để icon lăn theo trọng lực. Chạm đúp màn hình, lắc lại hoặc bấm Quay lại/Home để icon bay về đúng vị trí cũ."


    override val featLauncherPixelHomeTitle = "Bố cục Pixel & Thanh tìm kiếm"
    override val featLauncherPixelHomeDesc = "Nâng cao thanh Dock & lưới ứng dụng, đồng thời thêm thanh tìm kiếm kiểu Google Pixel (Google, Giọng nói, Lens & Chế độ AI) ở cạnh dưới."
    override val featLauncherPixelHomeLsposedHint = "Bật phạm vi: Màn hình chính OriginOS (com.bbk.launcher2)."
    override val launcherPixelHomeSection = "Giao diện thanh tìm kiếm"
    override val launcherPixelHomeTintTitle = "Màu nhấn thanh tìm kiếm"
    override val launcherPixelHomeNote = "Đồng bộ mượt theo chuyển động, thu phóng và ẩn/hiện của thanh Dock khi mở thư mục hoặc đa nhiệm. Chạm trực tiếp vào Google, Mic, Lens hoặc Chế độ AI trên thanh."

    // ---- Bộ tùy biến SystemUI & Trung tâm điều khiển (OriginCeiler) ----
    override val sysUiScopeGranted = "Đã cấp Scope"
    override val sysUiScopeMissing = "Chưa tick Scope"
    override val sysUiForceStopBtn = "Buộc dừng Giao diện hệ thống (System UI)"
    override val sysUiStyleSectionAppearance = "Giao diện"
    override val sysUiStyleRestartNoteTitle = "Cách hoạt động"

    override val featCenteredNotifClockTitle = "Đồng hồ lớn căn giữa (Trung tâm thông báo)"
    override val featCenteredNotifClockDesc = "Phóng to và căn giữa đồng hồ trong Trung tâm thông báo, hỗ trợ hiệu ứng kính lỏng Liquid Glass gốc của Vivo."
    override val featCenteredNotifClockLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val notifClockScaleTitle = "Kích thước đồng hồ"
    override val notifClockGlassTitle = "Hiệu ứng Liquid Glass"
    override val notifClockGlassDesc = "Áp dụng hiệu ứng kính lỏng gốc của Vivo lên đồng hồ căn giữa trong bảng thông báo."
    override val notifClockLunarSection = "Âm lịch"
    override val notifClockLunarTitle = "Hiển thị ngày âm lịch"
    override val notifClockLunarDesc = "Hiển thị thêm ngày âm lịch Việt Nam tại phần ngày tháng của đồng hồ thông báo."
    override val notifClockLunarPosTitle = "Vị trí hiển thị"
    override val notifClockLunarPosSameLine = "Cùng dòng với ngày dương"
    override val notifClockLunarPosBelowDate = "Dòng riêng dưới ngày dương"
    override val notifClockLunarPosBelowClock = "Dòng riêng dưới đồng hồ lớn"
    override val notifClockLunarFormatTitle = "Định dạng âm lịch"
    override val notifClockLunarFormatShort = "Ngắn gọn (20/11 ÂL)"
    override val notifClockLunarFormatFull = "Đầy đủ (20 tháng 11 ÂL)"
    override val notifClockLunarFormatFullCanChi = "Đầy đủ + Năm Can Chi"
    override val notifClockLunarFormatShortCanChi = "Ngắn gọn + Năm Can Chi"
    override val notifClockLunarFormatDetailCanChi = "Chi tiết (Ngày & Năm Can Chi)"
    override val notifClockLunarSepTitle = "Dấu phân cách (cùng dòng)"
    override val notifClockLunarSepDot = "Chấm tròn ( • )"
    override val notifClockLunarSepPipe = "Gạch đứng ( | )"
    override val notifClockLunarSepDash = "Gạch ngang ( - )"
    override val notifClockLunarSepParen = "Trong ngoặc đơn ( ... )"
    override val notifClockLunarPreview = "Xem trước trực tiếp"

    override val featMaterialNotifTitle = "Thông báo Material You"
    override val featMaterialNotifDesc = "Tùy chỉnh bo góc và khoảng cách hai bên theo phong cách Material You cho thẻ thông báo."
    override val featMaterialNotifLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val matNotifCornerTitle = "Độ bo góc thẻ"
    override val matNotifPaddingTitle = "Khoảng cách lề ngang"

    override val featAospVolumeBarTitle = "Thanh âm lượng AOSP / Material 3"
    override val featAospVolumeBarDesc = "Thay thế bảng âm lượng của Vivo bằng giao diện AOSP Monet hoặc Material 3 Expressive dạng viên thuốc phân đoạn."
    override val featAospVolumeBarLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val featAospPowerMenuTitle = "Menu nguồn AOSP"
    override val featAospPowerMenuDesc = "Dùng menu nguồn AOSP căn giữa màn hình, thay nút Khẩn cấp bằng Khởi động lại mềm và giữ mở khóa vân tay khi bấm Khóa ngay."
    override val featAospPowerMenuLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui). Áp dụng trực tiếp."
    override val aospVolumeBarNote = "Chuyển đổi trực tiếp giữa bảng âm lượng gốc của Vivo, AOSP Monet và Material 3 Expressive ngay khi bật/tắt — không cần khởi động lại System UI."
    override val volumeStyleSectionTitle = "Kiểu bảng âm lượng"
    override val volumeStyleMaterialTitle = "Material 3 Expressive"
    override val volumeStyleMaterialDesc = "Thanh kéo viên thuốc phân đoạn kèm nút chế độ chuông & cài đặt bo tròn đồng bộ theo nền Sáng/Tối."
    override val volumeStyleAospTitle = "AOSP gốc (Monet)"
    override val volumeStyleAospDesc = "Hộp thoại VolumeDialogImpl gốc của Android phủ màu nhấn Monet hệ thống."
    override val volumePerAppSectionTitle = "Âm lượng theo ứng dụng (Đa app)"
    override val volumePerAppExpandTitle = "Nút mở rộng (gọn 1 cột)"
    override val volumePerAppExpandDesc = "Mặc định giữ 1 cột gọn, bấm nút mũi tên để bung thanh chỉnh âm lượng cho các app đang phát nhạc."
    override val volumePerAppAutoTitle = "Tự động hiện bên cạnh"
    override val volumePerAppAutoDesc = "Tự động hiện thêm cột thanh kéo của từng app đang phát media ngay cạnh thanh âm lượng chính."
    override val volumePerAppOffTitle = "Tắt"
    override val volumePerAppOffDesc = "Không gắn thanh chỉnh âm lượng theo từng ứng dụng."
    override val volumePerAppSystemOffHint = "Mục \"Âm lượng theo ứng dụng cụ thể\" trong Cài đặt âm thanh của máy đang TẮT. Hãy bật mục này để hệ thống áp dụng âm lượng riêng cho từng app."
    override val volumePerAppOpenSoundSettings = "Mở Cài đặt âm thanh"

    override val featMaterialVolumeTitle = "Bảng âm lượng Material 3"
    override val featMaterialVolumeDesc = "Thanh kéo âm lượng dạng viên thuốc phân đoạn Material 3 Expressive (tự kích hoạt hộp thoại âm lượng AOSP)."
    override val featMaterialVolumeLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val materialVolumeNote = "Tự động bật AOSP VolumeDialogImpl và thay thanh kéo bằng kiểu Material 3 Expressive phân đoạn theo nền Sáng/Tối. Áp dụng trực tiếp ngay khi bật/tắt."

    override val featPopOutButtonsTitle = "Hiệu ứng phím cứng lún viền (Pop Out)"
    override val featPopOutButtonsDesc = "Hiển thị hiệu ứng lún cạnh màn hình vật lý lò xo kiểu iOS khi bấm nút Nguồn hoặc Âm lượng."
    override val featPopOutButtonsLsposedHint = "Bật phạm vi: Khung hệ thống (android) và Giao diện hệ thống (com.android.systemui)."
    override val popOutCalibrationSection = "Căn chỉnh vị trí nút"
    override val popOutPreviewTitle = "Hiện vạch căn chỉnh trực tiếp"
    override val popOutPreviewDesc = "Hiển thị mốc đỏ/trắng ngay trên cạnh màn hình khi kéo thanh chỉnh vị trí nút."
    override val popOutLeftSideTitle = "Phím nằm ở cạnh trái"
    override val popOutLeftSideDesc = "Chuyển hiệu ứng lún viền sang cạnh trái màn hình thay vì cạnh phải."
    override val popOutDepthTitle = "Độ sâu vết lún"
    override val popOutVolUpYTitle = "Vị trí nút Tăng âm lượng"
    override val popOutVolDownYTitle = "Vị trí nút Giảm âm lượng"
    override val popOutPowerYTitle = "Vị trí nút Nguồn"
    override val popOutResetDefaults = "Khôi phục vị trí mặc định"

    override val featFreestyleCcTitle = "Trung tâm điều khiển Freestyle"
    override val featFreestyleCcDesc = "Trình chỉnh sửa trực tiếp kiểu iOS: kéo đổi cỡ ô & trình phát nhạc, sắp xếp lại vị trí và thêm/xóa ô điều khiển."
    override val featFreestyleCcLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val freestyleCcUsageTitle = "Hướng dẫn chỉnh sửa trực tiếp"
    override val freestyleCcUsageDesc = "Kéo Trung tâm điều khiển xuống rồi bấm nút Sửa để vào chế độ Freestyle: kéo ô để đổi chỗ, kéo góc dưới-phải để đổi kích thước, bấm dấu '-' để ẩn hoặc '+ Thêm điều khiển' để thêm ô hệ thống & ứng dụng thứ 3."
    override val freestyleCcResetLayout = "Đặt lại bố cục Freestyle"

    override val featIos26CcTitle = "Phong cách Trung tâm điều khiển iOS 26"
    override val featIos26CcDesc = "Tỷ lệ lưới 4 cột, thứ tự ô và thanh tiêu đề '+' / Nguồn / Dịch vụ nổi kiểu iOS 26."
    override val featIos26CcLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val ios26CcNoteTitle = "Dùng độc lập hoặc kết hợp Freestyle"
    override val ios26CcNoteDesc = "Áp dụng tỷ lệ lưới 4 cột kiểu iOS 26, sắp xếp ô chuẩn và thanh đầu '+' / Nguồn. Có thể bật kèm Trung tâm điều khiển Freestyle để tự do kéo đổi cỡ và sắp xếp mọi ô."

    override val featCcMediaArtFillTitle = "Bìa nhạc tràn viền Control Center"
    override val featCcMediaArtFillDesc = "Phủ ảnh bìa album toàn bộ ô trình phát nhạc trong Trung tâm điều khiển, tự lấy ảnh nét Hi-Res và cắt viền đen YouTube 4:3."
    override val featCcMediaArtFillLsposedHint = "Bật phạm vi: Giao diện hệ thống (com.android.systemui)."
    override val ccMediaFillHideThumbTitle = "Ẩn ảnh bìa nhỏ mặc định"
    override val ccMediaFillHideThumbDesc = "Ẩn thumbnail nhỏ góc trên khi ảnh bìa tràn viền đang hiển thị."
    override val ccMediaFillDimTitle = "Độ tối lớp phủ nền"
    override val ccMediaFillBlurTitle = "Độ mờ ảnh nền"
    override val ccMediaFillCornerTitle = "Độ bo góc"
    override val ccMediaFillCornerAuto = "Tự động (Hệ thống)"
    override val ccMediaFillSectionQuality = "Chất lượng ảnh & Chuyển cảnh"
    override val ccMediaFillCrossfadeTitle = "Chuyển bài mượt (Crossfade)"
    override val ccMediaFillCrossfadeDesc = "Hòa mượt giữa hai ảnh bìa khi chuyển sang bài tiếp theo."
    override val ccMediaFillHiResTitle = "Tự lấy ảnh nét từ MediaSession"
    override val ccMediaFillHiResDesc = "Tự nâng cấp ảnh bìa độ phân giải cao hơn từ phiên phát nhạc đang chạy."
    override val ccMediaFillTrimBarsTitle = "Tự cắt viền đen YouTube 4:3"
    override val ccMediaFillTrimBarsDesc = "Loại bỏ hai dải đen trên/dưới của thumbnail video YouTube tỷ lệ 4:3."
    override val ccMediaFillNoteTitle = "Hỗ trợ OriginOS 5 / 6 / 7 • Áp dụng tức thì"
    override val ccMediaFillNoteDesc = "Mọi tùy chỉnh có hiệu lực ngay không cần khởi động lại SystemUI, tương thích Freestyle & iOS 26 Control Center. Lấy cảm hứng từ OriginMediaFill (MIT, @MallKeyyy)."

    override val featWindowStyleTitle = "Hiệu ứng kiểu cửa sổ"
    override val featWindowStyleDesc = "Hiệu ứng cửa sổ sống động trên màn hình chính và màn khóa (tuyết, pháo hoa, hoa anh đào, cực quang, mưa, sao…) kèm 4 chủ đề theo mùa."
    override val featWindowStyleLsposedHint = "Yêu cầu LSPosed • Phạm vi: Màn hình chính (com.bbk.launcher2), Giao diện hệ thống (com.android.systemui) và tùy chọn Khối tâm trạng (com.vivo.moodcube)"

    override val featSettingsCaskTitle = "Cuộn Cài đặt (iPhone Cask)"
    override val featSettingsCaskDesc = "Hiệu ứng cuộn danh sách Cài đặt kiểu iPhone 3D (14 kiểu, tùy chỉnh tốc độ, cường độ và đường cong)."
    override val featSettingsCaskLsposedHint = "Yêu cầu LSPosed • Phạm vi: Cài đặt (com.android.settings)"

    override val featLauncherCylinderTitle = "Vuốt trang hình trụ"
    override val featLauncherCylinderDesc = "Hiệu ứng chuyển trang hình trụ kiểu iPhone khi vuốt màn hình chính (14 kiểu, đường GPU 120Hz)."
    override val featLauncherCylinderLsposedHint = "Yêu cầu LSPosed • Phạm vi: Trình khởi chạy (com.bbk.launcher2)"

    override val featGoogleFeedTitle = "Bảng tin Google"
    override val featGoogleFeedDesc = "Vuốt sang phải từ màn hình đầu tiên để mở Google Feed (Discover) hoặc ứng dụng bảng tin bên thứ 3 (như HomeFeeder) thay cho HiBoard của vivo."
    override val featGoogleFeedLsposedHint = "Yêu cầu LSPosed • Phạm vi: Trình khởi chạy (com.bbk.launcher2)"
    override val googleFeedScopeReady = "Đã cấp phạm vi"
    override val googleFeedScopeMissing = "Cần bật Trình khởi chạy trong LSPosed"
    override val googleFeedProviderSection = "Ứng dụng Bảng tin (WINDOW_OVERLAY)"
    override val googleFeedProviderDefaultLabel = "Google (Mặc định)"
    override val googleFeedReadyBadge = "Sẵn sàng"
    override val googleFeedNotInstalledBadge = "Chưa cài đặt"
    override val googleFeedNoThirdPartyFound = "Chưa phát hiện app bảng tin bên thứ 3 nào hỗ trợ WINDOW_OVERLAY. Hãy cài app tương thích như HomeFeeder, AidlBridge hoặc Lawnfeed rồi nhấn Quét lại."
    override val googleFeedCustomSection = "Gói ứng dụng tùy chỉnh"
    override val googleFeedCustomLabel = "Tên gói (package name)"
    override val googleFeedCustomPlaceholder = "VD: ua.itaysonlab.homefeeder"
    override val googleFeedCustomValid = "Đã tìm thấy dịch vụ WINDOW_OVERLAY tương thích"
    override val googleFeedCustomNoService = "Đã cài ứng dụng nhưng không thấy dịch vụ WINDOW_OVERLAY"
    override val googleFeedCustomNotInstalled = "Gói ứng dụng hiện chưa được cài trên máy"
    override val googleFeedApplyBtn = "Áp dụng"
    override val googleFeedResetBtn = "Mặc định (Google)"
    override val googleFeedRescanBtn = "Quét lại"
    override val googleFeedRestartLauncherBtn = "Khởi động lại Launcher"
    override val googleFeedNote = "Hỗ trợ mọi app dùng chuẩn WINDOW_OVERLAY (ILauncherOverlay) như Google, HomeFeeder, AidlBridge, Lawnfeed. Đổi nguồn sẽ tự kết nối lại ngay không cần restart Launcher (nhớ bật Màn hình bên trái trong cài đặt Màn hình chính)."

    override val featLockscreenLiquidTitle = "Hình nền khóa Liquid (OS 7)"
    override val featLockscreenLiquidDesc = "Hiệu ứng thạch đàn hồi (Q弹) & gợn sóng nước trên màn hình khóa khi chạm, kéo hoặc lắc máy — hỗ trợ khoanh vùng cục bộ và giữ nguyên Depth Effect."
    override val featLockscreenLiquidLsposedHint = "Yêu cầu LSPosed • Phạm vi: Giao diện hệ thống (com.android.systemui)"
    override val liquidScopeReady = "Đã cấp phạm vi"
    override val liquidScopeMissing = "Cần bật System UI trong LSPosed"
    override val liquidPreviewSection = "Xem trước trực tiếp & Khoanh vùng"
    override val liquidPreviewTestTab = "Chạm thử"
    override val liquidPreviewEditZonesTab = "Chỉnh vùng"
    override val liquidShakeTestBtn = "Lắc thử"
    override val liquidPreviewTouchHint = "Chạm hoặc kéo để thử cảm giác nhún nẩy"
    override val liquidPreviewDragHint = "Kéo hoặc chạm để đặt vùng mềm"
    override val liquidPickPhotoBtn = "Chọn ảnh"
    override val liquidLoadLockscreenBtn = "Đọc ảnh khóa"
    override val liquidLoadLockscreenLoading = "Đang đọc…"
    override val liquidLoadLockscreenOk = "Đã tải hình nền màn hình khóa hiện tại"
    override val liquidLoadLockscreenFailed = "Không đọc được ảnh màn hình khóa (cần quyền Root)"
    override val liquidResetPhotoBtn = "Mặc định"
    override val liquidAddZoneBtn = "Vùng"
    override val liquidRemoveZoneBtn = "Xóa"
    override val liquidZoneWidthTitle = "Chiều rộng vùng"
    override val liquidZoneHeightTitle = "Chiều cao vùng"
    override val liquidModeSection = "Chế độ & Phạm vi hiệu ứng"
    override val liquidEffectStyleTitle = "Kiểu vật lý chất lỏng"
    override val liquidModeSquishy = "Thạch nẩy (Q弹)"
    override val liquidModeWater = "Sóng nước"
    override val liquidAreaModeTitle = "Vùng tác động"
    override val liquidAreaFull = "Toàn ảnh"
    override val liquidAreaZones = "Khoanh vùng (1–4)"
    override val liquidPhysicsSection = "Tinh chỉnh vật lý"
    override val liquidStrengthTitle = "Cường độ biến dạng"
    override val liquidBounceTitle = "Độ nẩy đàn hồi (Duang)"
    override val liquidFullRadiusTitle = "Bán kính chạm"
    override val liquidInteractionSection = "Cảm biến lắc & Tương tác chạm"
    override val liquidShakeEnableTitle = "Lắc & nghiêng máy để nẩy"
    override val liquidShakeEnableDesc = "Dùng cảm biến gia tốc trên màn hình khóa để hình nền tự nhún nẩy khi lắc máy."
    override val liquidShakeSensTitle = "Độ nhạy lắc máy"
    override val liquidTouchCaptureTitle = "Giữ kéo nắn trong vùng chọn"
    override val liquidTouchCaptureDesc = "Ưu tiên giữ thao tác kéo bên trong vùng mềm để nắn liên tục; vuốt ngoài vùng vẫn mở khóa bình thường."
    override val liquidAutoBounceTitle = "Tự động nhún nẩy vùng chỉ định"
    override val liquidAutoBounceDesc = "Tự động nhún nẩy ở các vùng đã khoanh khi bật sáng màn hình khóa và lặp lại định kỳ."
    override val liquidAutoBounceIntervalTitle = "Chu kỳ tự nhún"
    override val liquidAutoBouncePowerTitle = "Lực nhún tự động"
    override val featOs7NativeRestriction = "OriginOS 7 đã hỗ trợ sẵn — tự tắt trên OS 7+ để tránh xung đột"
    override val liquidCompatibilityNote = "Chạy 100% GPU (AGSL 120Hz) và tự nghỉ về 0% pin khi đứng yên. Hỗ trợ OriginOS 5 & 6 cho hình nền tĩnh, Depth Effect (đồng hồ sau nhân vật), template và tạp chí (tự tắt trên OriginOS 7+ vì đã có sẵn; bỏ qua hình nền động bên thứ 3)."

    override val updateChannelTitle = "Kênh cập nhật"
    override val updateChannelDesc = "Ổn định (Stable) nhận bản phát hành chính thức; Thử nghiệm (Nightly) nhận bản build tự động mới nhất từ nhánh dev."
    override val updateChannelStable = "Ổn định (Stable)"
    override val updateChannelNightly = "Thử nghiệm (Nightly)"
    override val updateGhProxyTitle = "Tăng tốc tải GitHub (gh-proxy)"
    override val updateGhProxyDesc = "Tải APK và kiểm tra cập nhật qua máy chủ tăng tốc gh-proxy (tự động dự phòng khi mạng chậm hoặc không vào được GitHub)."
    override val updateDownloadProxyBtn = "Tải (gh-proxy)"
    override val updateViaProxyHint = "Đang tải qua máy chủ tăng tốc gh-proxy"
    override val updateDownloadingPrefix = "Đang tải"
    override val updateInstallNowBtn = "Cài đặt ngay"
    override val updateGrantInstallPermToast = "Hãy cấp quyền cài ứng dụng không rõ nguồn gốc cho OriginHooks rồi bấm Cài đặt lại"
    override val updateDownloadFailedToast = "Tải bản cập nhật thất bại"
    override val updateOpenBrowserBtn = "Trình duyệt"

    override val qfsCardTitle = "Buộc dừng ứng dụng đích"
    override val qfsCardSubtitleFmt = "%d ứng dụng từ tính năng đang bật · Bấm để chọn từng app"
    override val qfsCardSubtitleEmpty = "Buộc dừng nhanh ứng dụng hệ thống ngay tại trang chủ"
    override val qfsDialogTitle = "Buộc dừng ứng dụng đích"
    override val qfsStopActiveAppsBtnFmt = "Dừng app (%d)"
    override val qfsStopAllBtnFmt = "Dừng tất cả (%d)"
    override val qfsRestartSystemUiShortBtn = "System UI"
    override val qfsPickAppsBtn = "Chọn app"
    override val qfsStopSingleBtn = "Dừng"
    override val qfsStoppedCheck = "✓ Đã buộc dừng"
    override val qfsActiveSectionTitle = "Cần buộc dừng (tính năng đang bật)"
    override val qfsNoActiveTargetsHint = "Chưa có tính năng nào cần buộc dừng app riêng. Bạn có thể chọn ứng dụng đích bên dưới."
    override val qfsOtherSectionFmt = "Ứng dụng đích khác (%d)"
    override val qfsNoSystemScopeHint = "Hãy bật phạm vi 'system' trong LSPosed để buộc dừng 1 chạm. Hiện tại bấm Dừng sẽ mở Thông tin ứng dụng."
    override val qfsScopeMissingTag = "Chưa cấp phạm vi"
    override val qfsSystemUiReloadNote = "tải lại thanh trạng thái"
    override val qfsPkgSystemUi = "Giao diện hệ thống (System UI)"
    override val qfsPkgLauncher = "Màn hình chính (Launcher)"
    override val qfsPkgGameCube = "GameCube (Trợ lý trò chơi)"
    override val qfsPkgCamera = "Máy ảnh (Camera)"
    override val qfsPkgOriginPlayer = "Origin Player (Trình phát nhạc)"
    override val qfsPkgNightPearlAod = "NightPearl AOD"
    override val qfsPkgVivoAod = "Màn hình luôn bật (AOD)"
    override val qfsPkgFingerprintUi = "Vân tay (FingerprintUI)"
    override val qfsPkgSettings = "Cài đặt (Settings)"
    override val qfsPkgSmartShot = "S-capture (Chụp & quay MH)"
    override val qfsPkgPackageInstaller = "Trình cài đặt gói"
    override val qfsPkgSystemUpdate = "Cập nhật hệ thống (OTA)"
    override val qfsPkgUpSlide = "UpSlide (Thanh cử chỉ)"
    override val qfsPkgRecents = "Đa nhiệm (Recents)"

    override val lockIslandLivePreviewTitle = "Xem trước trực tiếp (bấm trạng thái để thử)"
    override val lockIslandStateLocked = "Khóa"
    override val lockIslandStateScanning = "Quét mặt"
    override val lockIslandStateFailed = "Thất bại"
    override val lockIslandStateUnlocked = "Mở khóa"
    override val lockIslandScopesReady = "Đã cấp phạm vi • Áp dụng trực tiếp"
    override val lockIslandScopesMissing = "Cần bật System UI và SystemUIPlugin trong LSPosed"
    override val lockIslandStyleSection = "Kiểu hiển thị"
    override val lockIslandStyleExpandedTitle = "Chi tiết"
    override val lockIslandStyleExpandedDesc = "Thẻ mở rộng hiện tại dưới lỗ camera: vòng quét tròn, chữ trạng thái, hiệu ứng mở khóa và thanh quét tùy chọn."
    override val lockIslandStyleCompactTitle = "Đơn giản"
    override val lockIslandStyleCompactDesc = "Viên thuốc nhỏ gọn kiểu ZeroXWare ôm sát lỗ camera: ổ khóa, vòng quét 3D xoay và hiệu ứng bật chốt khóa."
    override val lockIslandExpandedOptionsSection = "Tùy chọn kiểu Chi tiết"
    override val lockIslandShowScanBarTitle = "Hiển thị thanh quét"
    override val lockIslandShowScanBarDesc = "Hiển thị thanh quét màu xanh chạy mượt ở mép dưới đảo khi nhận diện khuôn mặt."
    override val lockIslandAlwaysExpandTitle = "Luôn mở rộng trên màn hình khóa"
    override val lockIslandAlwaysExpandDesc = "Giữ khung mở rộng có chữ ngay cả khi màn hình khóa đứng yên chưa quét khuôn mặt."
    override val lockIslandExpandModeTitle = "Mở rộng Đảo"
    override val lockIslandExpandNever = "Không mở rộng"
    override val lockIslandExpandOnScan = "Khi nhận diện"
    override val lockIslandExpandAlways = "Luôn mở rộng"
    override val lockIslandExpandNeverDesc = "Luôn giữ viên thuốc gọn quanh lỗ camera kể cả khi quét và mở khóa (vòng quét xanh và hiệu ứng ổ khóa nằm gọn trong viên thuốc)."
    override val lockIslandExpandOnScanDesc = "Gọn quanh camera lúc chờ khóa, tự mở rộng khung có chữ khi quét mặt, thất bại hoặc mở khóa."
    override val lockIslandUnlockBehaviorSection = "Sau khi mở khóa"
    override val lockIslandAutoHideTitle = "Tự ẩn khi ở lại màn hình khóa"
    override val lockIslandAutoHideDescFmt = "Khi bật chế độ không vào màn hình chính ngay sau khi mở khóa, tự ẩn Đảo khóa sau %d giây."
    override val lockIslandAutoHideDelayTitle = "Thời gian tự ẩn"
    override val lockIslandAutoHideIdleTitle = "Tự ẩn khi chờ trên màn hình khóa"
    override val lockIslandAutoHideIdleDescFmt = "Tự động ẩn Đảo khóa sau %d giây nếu không mở khóa để màn hình khóa gọn gàng hơn."
    override val lockIslandUnlockHoldTitle = "Giữ hiển thị sau khi mở khóa"
    override val lockIslandUnlockHoldDescFmt = "Giữ Đảo đã mở khóa trên màn hình thêm %d giây sau khi mở khóa (0 giây sẽ ẩn ngay)."
    override val lockIslandPositionSection = "Căn chỉnh vị trí"
    override val lockIslandOffsetYTitle = "Độ lệch dọc"
    override val lockIslandResetOffsetBtn = "Đặt lại về 0 px"
    override val lockIslandNote = "Mọi thay đổi kiểu hiển thị và vị trí đều có hiệu lực ngay lập tức mà không cần khởi động lại SystemUI. Hỗ trợ OriginOS 5, 6 & 7."

    // Welcome Onboarding Screen
    override val welcomeSkip = "Bỏ qua"
    override val welcomeNext = "Tiếp theo"
    override val welcomeFinish = "Bắt đầu sử dụng"
    override val welcomeHeroTagline = "Tùy biến OriginOS không giới hạn"
    override val welcomeHeroBadgeFmt = "%d+ tính năng · OriginOS 5 / 6 / 7"
    override val welcomeHeroFootNote = "Kiến trúc module sạch sẽ, áp dụng trực tiếp và hỗ trợ Hot Reload"
    override val welcomeLangTitle = "Chọn ngôn ngữ"
    override val welcomeLangSubtitle = "Có thể thay đổi bất cứ lúc nào trong Cài đặt"
    override val welcomeStyleTitle = "Phong cách & Giao diện"
    override val welcomeStyleSubtitle = "Xem trước trực tiếp — thay đổi áp dụng ngay lập tức"
    override val welcomePureBlackTitle = "Đen tuyền AMOLED"
    override val welcomePureBlackDesc = "Nền đen tuyệt đối #000000 khi sử dụng chế độ Tối"
    override val welcomeThemeStudioHint = "Mẹo: Tùy biến ảnh nền động, video, sticker và bảng màu sâu hơn trong Theme Studio."
    override val welcomeStatusTitle = "Hệ thống & Cộng đồng"
    override val welcomeStatusSubtitle = "Kiểm tra nhanh trạng thái LSPosed và kết nối dự án mã nguồn mở"
    override val welcomeStatusActive = "LSPosed đang hoạt động"
    override val welcomeStatusInactive = "Chưa kích hoạt trong LSPosed"
    override val welcomeStatusActiveDescFmt = "%s · Đã cấp %d phạm vi"
    override val welcomeStatusInactiveDesc = "Hãy bật OriginHooks trong LSPosed Manager và cấp phạm vi ứng dụng để kích hoạt hook."
    override val welcomeGithubTitle = "Mã nguồn mở GitHub"
    override val welcomeGithubDesc = "Doctor1911/OriginHooks · Ủng hộ sao & báo lỗi"
    override val welcomeTelegramTitle = "Liên hệ Telegram"
    override val welcomeTelegramDesc = "@The_Doctor_N · Góp ý & cập nhật"
    override val welcomeExploreTitle = "Khám phá nổi bật"
    override val welcomeExploreSubtitle = "Chạm vào mục bất kỳ để mở ngay, hoặc bắt đầu từ Trang chủ"
    override val welcomeExploreThemeStudioDesc = "Ảnh nền động, sticker, độ mờ kính & bảng màu riêng"
    override val welcomeExploreIslandDesc = "Mở rộng mọi ứng dụng, viền sáng & lời bài hát lên Đảo Island"
    override val welcomeExploreFreestyleDesc = "Tự do sắp xếp, đổi kích thước ô Trung tâm điều khiển"
    override val welcomeExploreRogHudDesc = "Bảng FPS, CPU, nhiệt độ & công suất tích hợp GameCube"
    override val welcomeExploreLiquidDesc = "Màn hình khóa chất lỏng tương tác kiểu OS 7 kèm chiều sâu"
    override val welcomeReplayTitle = "Xem lại màn hình chào mừng"
    override val welcomeReplayDesc = "Mở lại hướng dẫn thiết lập ban đầu & khám phá tính năng"
    override val welcomeReplayBtn = "Mở"

    // NoStorageRestrict (Direct POSIX Android/data + SAF / DocumentsUI Folder Access)
    override val featNoStorageRestrictTitle = "Gỡ giới hạn truy cập thư mục"
    override val featNoStorageRestrictDesc = "Mở quyền truy cập trực tiếp Android/data & Android/obb cho các trình quản lý tệp (X-plore, MT Manager, RAR, ZArchiver...) và bỏ chặn chọn thư mục SAF / DocumentsUI."
    override val featNoStorageRestrictLsposedHint = "Khung hệ thống (system) mở truy cập trực tiếp Android/data & obb cho mọi app quản lý tệp. Tùy chọn: tick thêm External Storage + Tệp để bỏ chặn trình chọn SAF."
    override val nsrEditorTitle = "Gỡ giới hạn truy cập thư mục"
    override val nsrScopeDirectTag = "Trực tiếp"
    override val nsrForceStopSafBtn = "Buộc dừng External Storage & Tệp"
    override val nsrDirectSection = "Truy cập trực tiếp (Không cần SAF)"
    override val nsrDirectToggleTitle = "Mở thẳng Android/data & Android/obb"
    override val nsrDirectToggleDesc = "Cấp quyền MOUNT_EXTERNAL_ANDROID_WRITABLE từ system_server giúp X-plore, MT Manager, RAR, ZArchiver... đọc/ghi trực tiếp Android/data & obb như trình quản lý tệp gốc."
    override val nsrDirectModeTitle = "Phạm vi ứng dụng được mở"
    override val nsrDirectModeManagersLabel = "App có quyền Tất cả tệp"
    override val nsrDirectModeManagersDesc = "Tự động mở cho mọi ứng dụng đã được cấp quyền Truy cập tất cả tệp (MANAGE_EXTERNAL_STORAGE) như X-plore, MT Manager, RAR, ZArchiver..."
    override val nsrDirectModeWhitelistDesc = "Chỉ mở quyền truy cập trực tiếp Android/data & obb cho các ứng dụng được chọn trong Danh sách trắng bên dưới."
    override val nsrDirectWhitelistEntryTitle = "Chọn ứng dụng Danh sách trắng"
    override val nsrDirectWhitelistEntryDesc = "Các app quản lý tệp được đọc/ghi thẳng Android/data & obb"
    override val nsrAllFilesBadge = "Tất cả tệp"
    override val nsrSafSection = "Trình chọn thư mục SAF / DocumentsUI"
    override val nsrSafToggleTitle = "Bỏ chặn trình chọn thư mục SAF"
    override val nsrSafToggleDesc = "Gỡ chặn khi ứng dụng mở trình chọn DocumentsUI vào Android/data, Android/obb, Download và bộ nhớ gốc (lấy cảm hứng từ NoStorageRestrict)."
    override val nsrDetailNote = "• Truy cập trực tiếp hoạt động ngay qua system_server (StorageManagerService), không cần thêm scope MediaProvider hay root. Sau khi bật hoặc đổi chế độ, chỉ cần đóng và mở lại X-plore / MT Manager / RAR 1 lần để Android cấp vùng mount mới.\n• Gỡ chặn SAF áp dụng chung cho mọi app gọi trình chọn thư mục hệ thống khi đã bật scope External Storage & Tệp. Hỗ trợ OriginOS 5, 6 & 7."

    // Screen Refresh Rate Lock (Vivo RMS FixRate)
    override val featRefreshRateLockTitle = "Khóa tần số quét màn hình"
    override val featRefreshRateLockDesc = "Khóa cố định tần số quét (60 / 90 / 120 / 144Hz+) qua Vivo RMS FixRate theo chế độ Mọi ứng dụng, Danh sách đen hoặc Danh sách trắng mà vẫn giữ DC dimming chống nháy."
    override val featRefreshRateLockLsposedHint = "Cần Khung hệ thống (system) trong Phạm vi LSPosed. Thay đổi có hiệu lực ngay lập tức không cần khởi động lại."
    override val rrEditorTitle = "Khóa tần số quét màn hình"
    override val rrActiveTargetFmt = "Mục tiêu: %d Hz"
    override val rrModeAutoLabel = "Tự động"
    override val rrLiveCurrentLabel = "Tần số quét hiện tại"
    override val rrTargetSection = "Tần số quét mục tiêu"
    override val rrTargetTitle = "Chọn mức tần số quét cố định"
    override val rrTargetDesc = "Chọn mức Hz mà tấm nền hỗ trợ để khóa cố định, hoặc chọn Tự động để hệ thống tự điều chỉnh VRR/LTPO."
    override val rrScopeSection = "Phạm vi ứng dụng"
    override val rrScopeModeTitle = "Chế độ áp dụng theo ứng dụng"
    override val rrScopeAllDesc = "Áp dụng khóa tần số quét trên toàn bộ ứng dụng."
    override val rrScopeBlacklistDesc = "Áp dụng cho mọi ứng dụng, trừ các ứng dụng trong Danh sách đen (trả về Tự động)."
    override val rrScopeWhitelistDesc = "Chỉ khóa tần số quét khi mở ứng dụng trong Danh sách trắng; các ứng dụng khác chạy Tự động."
    override val rrScopeBlacklistEntryTitle = "Chọn ứng dụng Danh sách đen"
    override val rrScopeBlacklistEntryDesc = "Các ứng dụng không bị khóa tần số quét"
    override val rrScopeWhitelistEntryTitle = "Chọn ứng dụng Danh sách trắng"
    override val rrScopeWhitelistEntryDesc = "Các ứng dụng sẽ khóa ở mức Hz đã chọn"
    override val rrDetailNote = "• Sử dụng trực tiếp cơ chế bỏ phiếu RMS FixRate gốc của Vivo (priority -1, tham khảo AndroPlus-org/vivo-HighRefresh-NoRoot) giúp vượt qua hạ Hz của hệ thống/ứng dụng mà vẫn giữ nguyên DC1P chống nháy màn hình.\n• Mọi thay đổi mức Hz và danh sách ứng dụng đều áp dụng tức thì không cần khởi động lại. Hỗ trợ OriginOS 5, 6 & 7."

    // Home Quick Features (FinaSU-style 2-column grid)
    override val homeQuickFeaturesSection = "Tính năng nhanh"
    override val homeQuickRefreshRateTitle = "Tần số quét"
    override val homeQuickBypassTitle = "Sạc nhánh"
    override val homeQuickExtinguishTitle = "Tắt màn chạy ngầm"
    override val homeQuickStorageTitle = "Gỡ chặn thư mục"
    override val homeQuickItemsSection = "Bật tắt & lối tắt nhanh"
    override val homeQuickScreenHint = "Gạt công tắc để bật/tắt trực tiếp hoặc chạm vào từng mục để mở cài đặt chi tiết."

    // Built-in Mini-Games hub
    override val miniGamesTitle = "Mini-game"
    override val miniGamesCountFmt = "%d trò chơi"
    override val miniGameBestFmt = "Kỷ lục: %s"
    override val miniGameScoreFmt = "Điểm: %d"
    override val miniGameMovesFmt = "Lượt: %d"
    override val miniGameMinesFmt = "Mìn: %d"
    override val miniGameLevelFmt = "Cấp độ: %d"
    override val miniGameLinesFmt = "Hàng: %d"
    override val miniGameLivesFmt = "Mạng: %d/%d"
    override val miniGamePairsProgressFmt = "Cặp: %d/%d"
    override val miniGameOptimalFmt = "Tối ưu: %d"
    override val miniGameRingsFmt = "%d vòng"
    override val miniGameDiffEasy = "Dễ"
    override val miniGameDiffNormal = "Thường"
    override val miniGameDiffHard = "Khó"
    override val miniGameDiffExtreme = "Siêu khó"
    override val miniGameHintTapFly = "Chạm để bay"
    override val miniGameHintSwipeStart = "Vuốt để bắt đầu"
    override val miniGameHintTapJump = "Chạm để nhảy"
    override val miniGameHintBlocks = "Chạm để xoay · Vuốt để di chuyển"
    override val miniGameHintDragBricks = "Chạm hoặc kéo để bắt đầu"
    override val miniGameHintQuickMath = "Chạm để bắt đầu"
    override val miniGameFlagMode = "Gắn cờ"
    override val miniGameUndo = "Hoàn tác"
    override val miniGameHint = "Gợi ý"
    override val miniGameAutoComplete = "Tự động xếp xong"
    override val miniGameNoMovesTitle = "Hết nước đi"
    override val miniGameNoMovesDesc = "Không còn nước đi khả dụng nào trên bàn bài."
    override val miniGameNoMovesWithStockDesc = "Không còn nước đi khả dụng nào (kể cả trong bộ bài)."
    override val miniGameInspectBoard = "Xem bàn bài"
    override val miniGameHintPrefixFmt = "Gợi ý: %s"
    override val miniGameHintApply = "Đi"
    override val miniGameHintDrawStock = "Rút bài từ bộ bài"
    override val miniGameHintRecycleStock = "Lật lại bộ bài"
    override val miniGameHintToFoundationFmt = "Đưa %s lên ô gốc"
    override val miniGameHintToEmptyColFmt = "Chuyển %s sang cột trống"
    override val miniGameHintMoveFmt = "Chuyển %s → %s"
    override val miniGameTimesUp = "Hết giờ!"
    override val miniGamePaused = "Tạm dừng"
    override val miniGameGameOver = "Thua rồi"
    override val miniGameYouWin = "Chiến thắng!"
    override val miniGameTapToStart = "Bắt đầu"
    override val miniGamePlayAgain = "Chơi lại"
    override val miniGamePause = "Tạm dừng"
    override val miniGameResume = "Tiếp tục"
    override val miniGameRestart = "Chơi lại"
    override val miniGame2048Title = "2048"
    override val miniGame2048Desc = "Vuốt để ghép các ô lại với nhau"
    override val miniGameFlappyTitle = "Flappy"
    override val miniGameFlappyDesc = "Chạm để bay lách qua các ống"
    override val miniGameSnakeTitle = "Snake"
    override val miniGameSnakeDesc = "Ăn mồi, tránh tự đâm vào mình"
    override val miniGameDinoTitle = "Dino"
    override val miniGameDinoDesc = "Chạm để nhảy qua xương rồng"
    override val miniGameBlocksTitle = "Blocks"
    override val miniGameBlocksDesc = "Ghép hình, xóa dòng"
    override val miniGameBricksTitle = "Bricks"
    override val miniGameBricksDesc = "Bật bóng, phá tường"
    override val miniGameMinerTitle = "Miner"
    override val miniGameMinerDesc = "Chạm để mở, giữ để gắn cờ"
    override val miniGamePairsTitle = "Pairs"
    override val miniGamePairsDesc = "Lật bài, tìm cặp giống nhau"
    override val miniGameHanoiTitle = "Tower of Hanoi"
    override val miniGameHanoiDesc = "Chuyển hết vòng sang cột cuối"
    override val miniGameSolitaireTitle = "Solitaire"
    override val miniGameSolitaireDesc = "Xếp bài theo chất từ Át đến K"
    override val miniGameQuickMathTitle = "Tính nhanh"
    override val miniGameQuickMathDesc = "Tính nhẩm +, −, × trước khi hết giờ"

    // Lockscreen Clock Templates (Monet Bubbles & Liquid Glass, OriginOS 6 / 7)
    override val featClockTplTitle = "Mẫu đồng hồ Màn khóa (Bong bóng & Kính)"
    override val featClockTplDesc = "Thêm tab thứ 3 'Thêm' ngay trong trình chỉnh sửa Màn hình khóa gốc OriginOS với 4 kiểu Bong bóng Monet, 4 kiểu Kính lỏng (Liquid Glass), 10 phông chữ tích hợp và chuyển cảnh AOD mượt mà (port từ ClockTemplates v1.4.0 của Endge)."
    override val featClockTplLsposedHint = "Cần bật System UI, SystemUIPlugin & Chủ đề (com.bbk.theme) trong Phạm vi LSPosed. Hỗ trợ OriginOS 6 & 7."
    override val clockTplEditorTitle = "Mẫu đồng hồ Màn khóa"
    override val clockTplScopeThemeTag = "Trình sửa"
    override val clockTplForceStopBtn = "Buộc dừng Chủ đề & System UI"
    override val clockTplOptionsSection = "Tích hợp Trình chỉnh sửa"
    override val clockTplShowTabTitle = "Hiện tab 'Thêm' trong Trình sửa màn khóa"
    override val clockTplShowTabDesc = "Chèn tab thứ 3 bên cạnh Cổ điển / Tùy chỉnh khi bấm chỉnh đồng hồ màn hình khóa."
    override val clockTplDetailNote = "• Cách dùng: Bật tính năng và cấp phạm vi LSPosed cho System UI, SystemUIPlugin và Chủ đề (com.bbk.theme) → vào Cài đặt → Màn hình khóa & hình nền → Chỉnh sửa màn hình khóa → chạm vào đồng hồ → chuyển sang tab 'Thêm'.\n• Gồm 4 kiểu Bong bóng Monet (Kẹo dẻo, Bong bóng, Khảm màu, Kéo giãn) và 4 kiểu Kính lỏng OriginOS gốc (Thác đổ, Xếp lớp, Sóng lượn, Thấu kính) kèm chuyển chế độ Kính/Màu, 10 phông chữ và đồng hồ AOD căn giữa mượt mà.\n• Tích hợp và tối ưu cho OriginHooks từ ClockTemplates v1.4.0 của Endge. Hỗ trợ OriginOS 6 & 7."

    // Ellen Joe Floating Companion Pet (#6)
    override val tsHeroMascotTitle = "Trợ lý Ellen Joe"
    override val tsHeroMascotDesc = "Ellen Joe luôn đồng hành trên mọi màn hình (kể cả Chào mừng & Mini-game) — phản ứng theo tính năng, mini-game, xoa đầu, giận khi đụng đuôi và đôi khi sẽ đòi ăn."
    override val tsHeroMascotSizeTitle = "Kích thước Ellen"
    override val tsHeroMascotFlingTitle = "Độ nhạy vuốt bay"
    override val settingsSecretFeedTitle = "Ngăn kéo bí mật · Cho Ellen ăn"
    override val settingsSecretFeedDesc = "Tặng Ellen kẹo mút dâu & bánh cá giòn rụm"
    override val settingsSecretFeedBtn = "Cho ăn 🍭"
    override val settingsSecretFeedCountFmt = "Đã cho ăn %d lần"
    override val companionMoodInactive = "Bật module trong LSPosed để đánh thức mình nhé!"
    override val companionMoodOverheatFmt = "Hơi nóng rồi (%.1f°C) — cho máy nghỉ chút nhé!"
    override val companionMoodBypassFmt = "Bypass Charge đang chạy · bảo vệ pin ở %d%%"
    override val companionMoodFastChargeFmt = "Đang sạc nhanh %.1f W!"
    override val companionMoodChargingFmt = "Đang sạc êm ái · %d%%"
    override val companionMoodMusic = "Đang chill theo điệu nhạc!"
    override val companionMoodLowBatteryFmt = "Pin yếu (%d%%) — sắp cần cắm sạc rồi"
    override val companionMoodHappyFmt = "Mát mẻ %.1f°C · %d hook đang chạy mượt"
    override val companionMoodHappySimpleFmt = "Mọi thứ ổn định · %d hook đang bật"

    // Live Power Dashboard & Hook Impact Stats (#2)
    override val homeLiveSectionTitle = "Giám sát & Hoạt động"
    override val livePowerLabel = "Công suất"
    override val liveTempLabel = "Nhiệt độ"
    override val liveStateLabel = "Trạng thái"
    override val liveStateBypass = "Bypass"
    override val liveStateFastCharge = "Sạc nhanh"
    override val liveStateCharging = "Đang sạc"
    override val liveStateFull = "Đầy pin"
    override val liveStateDischarging = "Dùng pin"
    override val liveMusicPlayingTag = "Đang phát nhạc"
    override val impactTodayLabel = "Hôm nay"
    override val impactAllTimeLabel = "Tổng cộng"
    override val impactEventsFmt = "%d lượt"
    override val impactEmptyHint = "Số liệu tự động tăng khi các hook bạn bật hoạt động ngầm bảo vệ và tối ưu OriginOS."
    override val impactDetailsBtn = "Chi tiết thống kê"
    override val setupCardOpenBtn = "Tạo Setup Card"
    override val impactScreenTitle = "Giám sát & Thống kê"
    override val impactHardwareSection = "Nguồn & Thiết bị trực tiếp"
    override val impactRamLabel = "Bộ nhớ RAM"
    override val impactVoltageLabel = "Điện áp pin"
    override val impactBypassNodeLabel = "Trạng thái Bypass"
    override val impactHooksSection = "Hoạt động bảo vệ của Hook"
    override val impactHookActiveTag = "Đang bật"
    override val impactHookOffTag = "Đang tắt"
    override val impactResetBtn = "Đặt lại số liệu"
    override val impactResetConfirmTitle = "Đặt lại toàn bộ thống kê?"
    override val impactResetConfirmBody = "Thao tác này sẽ xóa sạch bộ đếm hôm nay và tổng cộng."
    override val impactResetDoneToast = "Đã đặt lại số liệu thống kê"
    override val impactUnitHour = "g"
    override val impactUnitMin = "p"
    override val impactMetricOtaTitle = "Lượt chặn kiểm tra OTA Vivo"
    override val impactMetricOtaShort = "Chặn OTA"
    override val impactMetricCnTitle = "Prompt nội địa & chuyển hướng CN"
    override val impactMetricCnShort = "Chặn CN"
    override val impactMetricHeadsUpTitle = "Thông báo nổi (Heads-Up) đã lọc"
    override val impactMetricHeadsUpShort = "Lọc Heads-Up"
    override val impactMetricSilentRebootTitle = "Lượt chặn tự khởi động lại ngầm"
    override val impactMetricSilentRebootShort = "Chặn Reboot"
    override val impactMetricBypassSessionsTitle = "Số lần kích hoạt Bypass Charge"
    override val impactMetricBypassSessionsShort = "Lần Bypass"
    override val impactMetricBypassMinutesTitle = "Thời gian bảo vệ pin bằng Bypass"
    override val impactMetricBypassMinutesShort = "Giờ Bypass"
    override val impactMetricFcmTitle = "Đánh thức thông báo FCM nền"
    override val impactMetricFcmShort = "FCM nền"
    override val impactMetricA11yTitle = "Dịch vụ Trợ năng được giữ sống"
    override val impactMetricA11yShort = "Giữ Trợ năng"
    override val impactMetricIslandTracksTitle = "Bài nhạc hiển thị trên Island"
    override val impactMetricIslandTracksShort = "Nhạc Island"

    // Share Setup Card Studio (#1)
    override val setupCardScreenTitle = "Tạo Setup Card"
    override val setupCardPreviewHint = "Ảnh PNG sắc nét 1080×1480 sẵn sàng chia sẻ"
    override val setupCardThemeSection = "Phong cách thẻ"
    override val setupCardThemeDark = "Origin Tối"
    override val setupCardThemeLight = "Sáng Gọn"
    override val setupCardThemeNeon = "Cyber Neon"
    override val setupCardThemeAurora = "Aurora"
    override val setupCardOptionsSection = "Tùy chỉnh nội dung"
    override val setupCardCustomTitleLabel = "Tiêu đề trên thẻ"
    override val setupCardCustomTitleHint = "Setup OriginOS của tôi"
    override val setupCardIncludeMascotTitle = "Hiện linh vật Companion"
    override val setupCardIncludeFeaturesTitle = "Hiện tính năng nổi bật"
    override val setupCardIncludeStatsTitle = "Hiện thống kê hoạt động"
    override val setupCardSaveBtn = "Lưu PNG"
    override val setupCardShareBtn = "Chia sẻ ngay"
    override val setupCardSavedFmt = "Đã lưu: %s"
    override val setupCardSaveFailed = "Không thể xuất Setup Card"
    override val setupCardShareTitle = "Chia sẻ Setup Card OriginHooks"
    override val setupCardHooksActiveLabel = "HOOK ĐANG BẬT"
    override val setupCardHighlightsLabel = "TÍNH NĂNG NỔI BẬT"
    override val setupCardImpactLabel = "BẢO VỆ & HOẠT ĐỘNG"
    override val setupCardMoreFmt = "+%d tính năng"

    // Scene-style FPS Recorder & Performance Report
    override val featPerfBenchmarkTitle = "Ghi FPS & Báo cáo Hiệu năng (Scene)"
    override val featPerfBenchmarkDesc = "Thêm nút Ghi FPS 1 chạm trực tiếp trong Bảng hiệu suất GameCube — ghi ngầm không hiện cửa sổ nổi (kèm nút nổi Root tùy chọn cho mọi app) với đầy đủ 6 biểu đồ kiểu Scene: FPS, Frame Time, CPU cụm nhân/xung nhịp, GPU, Công suất, Nhiệt độ, Thread & xuất ảnh PNG."
    override val featPerfBenchmarkLsposedHint = "Bật GameCube (com.vivo.gamecube) trong Phạm vi LSPosed để hiện nút trong Bảng hiệu suất. Nút nổi Root dùng được cho mọi ứng dụng."
    override val perfSettingsTitle = "Ghi FPS & Báo cáo Hiệu năng"
    override val perfGameCubeSection = "Bảng hiệu suất GameCube"
    override val perfGameCubeBtnTitle = "Hiện nút 'Ghi FPS' trong Bảng hiệu suất"
    override val perfGameCubeBtnDesc = "Đặt nút bấm bật/dừng ghi FPS trực tiếp trong Bảng hiệu suất GameCube (giữa nhiệt độ CPU & Pin). Ghi ngầm hoàn toàn, không hiện cửa sổ nổi."
    override val perfForceStopGameCubeBtn = "Buộc dừng GameCube để áp dụng"
    override val perfRootOverlaySection = "Nút nổi Ghi FPS toàn cục (Mọi ứng dụng · Root)"
    override val perfRootOverlayDesc = "Bật nút nổi FPS kiểu Scene ghi được mọi app hoặc game đang mở qua Root — hỗ trợ đầy đủ thống kê luồng (Thread statistics)."
    override val perfLaunchOverlayBtn = "Bật nút nổi Ghi FPS"
    override val perfCloseOverlayBtn = "Tắt nút nổi Ghi FPS"
    override val perfStopRecordingPillBtn = "Dừng ghi & Tắt nút nổi"
    override val perfNeedOverlayPermToast = "Hãy cấp quyền 'Hiển thị trên ứng dụng khác' cho OriginHooks"
    override val perfHistorySection = "Lịch sử phiên ghi"
    override val perfFilterAll = "Tất cả"
    override val perfHistoryEmptyTitle = "Chưa có phiên ghi nào"
    override val perfHistoryEmptyDesc = "Bấm nút 'Ghi FPS' trong Bảng hiệu suất GameCube hoặc bật nút nổi phía trên để bắt đầu ghi phiên đầu tiên."
    override val perfDeleteConfirmTitle = "Xóa phiên ghi này?"
    override val perfDeleteBtn = "Xóa"
    override val perfNotePlaceholder = "Chưa có ghi chú, chạm vào đây để nhập"
    override val perfNoteDialogTitle = "Ghi chú phiên ghi"
    override val perfTrimActiveTag = "Đang cắt"
    override val perfTrimRangeFmt = "Khoảng xem: %ds – %ds (tổng %ds)"
    override val perfDistributionTag = "Phân bố"
    override val perfLogsEmpty = "Không có nhật ký sự kiện nào trong phiên này."
    override val perfThreadStatsTitle = "Thống kê luồng (Thread)"
    override val perfThreadStatsDesc = "Xem mức tải CPU từng luồng của ứng dụng"
    override val perfThreadStatsCountFmt = "Đã thu thập %d luồng hoạt động"
    override val perfThreadStatsEmptyHint = "Thống kê chi tiết từng luồng cần ghi qua Nút nổi toàn cục (Root) để đọc được /proc/<pid>/task."
    override val perfVsSelectTitle = "Chọn phiên khác để so sánh (VS)"
    override val perfShareTitle = "Chia sẻ báo cáo hiệu năng"
    override val perfShareBtn = "Chia sẻ"
    override val perfExportBtn = "Xuất PNG"
    override val perfExportSavedFmt = "Đã lưu báo cáo: %s"
    override val perfExportFailed = "Không thể xuất ảnh báo cáo hiệu năng"

    // Recents Corner RAM Info
    override val featRecentsRamTitle = "Hiển thị RAM ở góc Đa nhiệm"
    override val featRecentsRamDesc = "Hiển thị RAM đang dùng / tổng dung lượng trực tiếp ở góc màn hình Đa nhiệm (Recents) của OriginOS — hỗ trợ góc trên phải, trên trái và góc dưới cạnh nút Đóng tất cả, nhiều định dạng & kiểu hiển thị, tự cập nhật tức thì."
    override val featRecentsRamLsposedHint = "Cần LSPosed • Phạm vi: Trình khởi chạy hệ thống (com.bbk.launcher2)"
    override val recentsRamPositionSection = "Vị trí hiển thị"
    override val recentsRamPosTopRight = "Góc trên phải"
    override val recentsRamPosTopLeft = "Góc trên trái"
    override val recentsRamPosBottomRight = "Góc dưới phải"
    override val recentsRamPosBottomLeft = "Góc dưới trái"
    override val recentsRamFormatSection = "Định dạng hiển thị"
    override val recentsRamFmtUsedTotal = "8.4 / 16 GB"
    override val recentsRamFmtUsedTotalPct = "8.4 / 16 GB · 52%"
    override val recentsRamFmtRamPrefix = "RAM 8.4 / 16 GB"
    override val recentsRamFmtFreeTotal = "Trống 7.6 / 16 GB"
    override val recentsRamStyleSection = "Kiểu dáng & Hành vi"
    override val recentsRamStylePill = "Kính mờ"
    override val recentsRamStyleProgress = "Thanh RAM"
    override val recentsRamStyleMinimal = "Tối giản"
    override val recentsRamRoundTotalTitle = "Làm tròn tổng dung lượng RAM"
    override val recentsRamRoundTotalDesc = "Hiển thị tổng RAM chuẩn máy (vd: 16 GB) thay vì dung lượng khả dụng kernel (vd: 15.1 GB)."
    override val recentsRamColorByLoadTitle = "Đổi màu theo mức tải RAM"
    override val recentsRamColorByLoadDesc = "Tự đổi xanh (<70%), vàng (70–85%) hoặc đỏ (≥85%) theo lượng RAM đang dùng."
    override val recentsRamTuningSection = "Kích thước & Căn chỉnh"
    override val recentsRamTextSizeLabel = "Cỡ chữ"
    override val recentsRamBgAlphaLabel = "Độ đậm nền"
    override val recentsRamOffsetXLabel = "Dịch ngang"
    override val recentsRamOffsetYLabel = "Dịch dọc"
    override val recentsRamNote = "Mọi thay đổi áp dụng trực tiếp không cần khởi động lại Launcher (hỗ trợ OriginOS 5 / 6 / 7). Vị trí góc dưới tự căn ngang hàng cạnh nút Đóng tất cả và tự né chồng lấn."
}

object EnglishStrings : AppStrings {
    override val appName = "OriginHooks"
    override val tabHome = "Home"
    override val tabFeatures = "Features"
    override val tabSettings = "Settings"
    override val tabExtras = "More"
    override val extrasHooksSection = "Built-in Extra Hooks"
    override val extrasKsuHideTitle = "Fake Permanent Root (KSU)"
    override val extrasKsuHideSubtitle = "Hide Jailbreak Mode & Custom badges in FinaSU, KernelSU, KSUNext, SukiSU, BakaSU, YukiSU..."
    override val extrasKsuHideDesc = "Purely cosmetic Home UI spoof for KernelSU-family root managers that hides Jailbreak / Late-load and Custom LKM badges while keeping Temp Root, automatic Soft Reboot, and locked-bootloader AVB flash warnings 100% intact."
    override val extrasKsuHideNote = "• Supported: FinaSU, KernelSU, KernelSU-Next, SukiSU-Ultra, ReSukiSU, BakaSU, YukiSU, RKSU, MKSU, KOWSU, WildKSU, and custom-renamed builds.\n• How to enable: Turn on the switch above → open LSPosed → OriginHooks → check your root manager app in Scope (including renamed builds) → force-stop & reopen the manager.\n• You can uninstall any standalone KSU-Hide-Jailbreak APK once enabled here."
    override val extrasKsuHideToggleTitle = "Enable Fake Permanent Root"
    override val extrasKsuHideToggleDesc = "Takes effect as soon as the scoped root manager is reopened."
    override val extrasKsuHideDetectedSection = "Detected KSU Managers on Device"
    override val extrasKsuHideNoManagerFound = "No known KernelSU-family manager detected (if you use a custom-renamed manager, simply tick it in OriginHooks' LSPosed Scope)."
    override val extrasKsuHideScopeGranted = "Scope granted"
    override val extrasKsuHideScopeMissing = "Not in Scope"
    override val extrasKsuHideForceStopBtn = "Force-stop managers to apply"
    override val extrasKsuHideForceStopDone = "Managers force-stopped — reopen to apply"
    override val extrasKsuHideWarningTitle = "Important Warning"
    override val extrasKsuHideWarningBody = "This is ONLY a cosmetic UI display spoof inside the app — your device is still running Temp Root (locked bootloader). DO NOT flash or overwrite any partition (boot, init_boot, vendor_boot...) or your device WILL BE BRICKED. Use at your own risk."
    override val extrasAppsSection = "Companion Apps (APK)"
    override val extrasModulesSection = "TempRoot Modules (ZIP)"
    override val extrasPurposeSection = "Purpose & Notes"
    override val extrasDownloadSection = "Link & Download"
    override val extrasGithubLinkLabel = "GitHub Link"
    override val extrasDownloadBtn = "Download from GitHub"
    override val extrasDownloadingBtn = "Downloading..."
    override val extrasOpenBrowserBtn = "Open link in browser"
    override val extrasDownloadSuccess = "Downloaded to Download/"
    override val extrasDownloadFailed = "Download failed"
    override val extrasApkBadge = "APK · GitHub"
    override val extrasModuleBadge = "Module ZIP"
    override val extrasGameCubeTitle = "GameCube Unlock by Koskori"
    override val extrasGameCubeSubtitle = "Unlock MONSTER+, Frame Interpolation, VSR & thermal bypass"
    override val extrasGameCubeDesc = "Dedicated LSPosed module for vivo / iQOO devices running OriginOS 5 & 6. Unlocks MONSTER+, Frame Interpolation (MEMC), Super Resolution (VSR), SuperGyro, GPU controls, per-app game profiles, and multi-tier thermal bypass (System / GameWatch / PEM)."
    override val extrasGameCubeNote = "Version 0.1.42 (PD2463 v2 · ~5.2 MB). Tap Download to fetch the APK directly from GitHub, install it, and enable in LSPosed (scope: GameCube, GameWatch, System Framework, PEM).\n\n• How to enable Advanced Mode (Bypass): Open GameCube Unlock and tap the author's name multiple times to unlock Advanced Mode, then enable Bypass mode.\n• Note: May not be compatible with all devices."
    override val extrasAboutPhoneTitle = "About Phone Studio (@huyzxr)"
    override val extrasAboutPhoneSubtitle = "Customize About Phone video/photo BG, specs, RGB logo & 100% Battery Health"
    override val extrasAboutPhoneDesc = "iOS-styled LSPosed Studio for OriginOS 5, 6 & 7 (vivo / iQOO): 0ms looping video/photo banners with iOS cropper, 6/6 custom device specs, Dual-RGB / Dual-PNG logo LED, Vivo Account frosted glass + RGB borders, and fake Maximum Battery Capacity (50%–100%). Supports 4 languages (EN / VI / 中文 / RU)."
    override val extrasAboutPhoneNote = "Automatically checks the latest GitHub release (huyzxr/About-Phone). Download & install the APK, then enable it in LSPosed (Settings, Vivo Account, Power Saving)."
    override val extrasUpdateSection = "GitHub Updates"
    override val extrasInstalledVerLabel = "Installed version"
    override val extrasLatestVerLabel = "Latest on GitHub"
    override val extrasNotInstalledLabel = "Not installed"
    override val extrasCheckUpdateBtn = "Check for updates"
    override val extrasCheckingUpdateBtn = "Checking..."
    override val extrasUpdateAvailableLabel = "Update available"
    override val extrasUpToDateLabel = "Up to date"
    override val extrasUpdateCheckFailed = "Update check failed"
    override val extrasDownloadLatestBtn = "Download latest from GitHub"
    override val extrasCompanionApkLabel = "Companion App (APK · GitHub)"
    override val extrasDownloadCompanionApkBtn = "Download Companion APK from GitHub"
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
    override val guideCompatDesc = "• OriginOS 6 (Android 16): Full support for all 29/29 features.\n• OriginOS 5 (Android 15): Supports 28/29 features (only \"Origin Workbench\" is exclusive to OriginOS 6 and safely skipped on OS 5)."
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
    override val featurePreviewBtn = "Preview"
    override val featurePreviewHint = "Screenshot/video preview of this feature."
    override val featurePreviewLoading = "Loading preview…"
    override val featurePreviewEmptyTitle = "No preview yet"
    override val featurePreviewEmptyDesc = "Add images or a short video to assets/previews/{id}/ (for example 1.webp, 2.png, preview.mp4)."
    override val featurePreviewScreenshot = "Screenshot"
    override val featurePreviewVideo = "Video"
    override val featurePreviewNoScreenshot = "No screenshot available for this feature."
    override val featurePreviewVideoError = "Could not load video preview."
    override val featurePreviewImageError = "Could not load image preview."
    override val featurePreviewAutoCaption = "Auto-generated illustrative preview"
    override val futureExtensibleNote = "Tap each row to open its custom settings."
    override val filterAll = "All"
    override val filterEnabled = "Enabled"
    override val catUiEffects = "UI & Effects"
    override val catStatusBar = "Status Bar"
    override val catIsland = "Dynamic Island"
    override val catLauncher = "Home Screen"
    override val catSystemNetwork = "System & Network"
    override val catCnRestrictions = "CN ROM Unlocks"
    override val catGesturesAi = "Gestures & AI"
    override val catCharging = "Charging"
    override val featureSearchHint = "Search features or target package..."
    override val featureSearchBtnDesc = "Search features"
    override val featureNoMatch = "No matching features found."

    override val featSmartShotTitle = "Keep Show Taps Enabled"
    override val featSmartShotDesc = "Prevents screen recording (S-capture) from turning off your touch indicator dots after recording or rebooting."
    override val featSmartShotLsposedHint = "Requires LSPosed • Scope: com.vivo.smartshot"
    override val ssEditorTitle = "Keep Show Taps Enabled"
    override val ssBootSection = "Device Reboot"
    override val ssAutoEnableBootTitle = "Auto-enable on reboot"
    override val ssAutoEnableBootDesc = "Automatically turns \"Show taps\" back on after every device reboot."
    override val ssAutoEnableNeedSystemScope = "This option requires System Framework (system) scope in LSPosed."
    override val ssStatusSection = "Current Status"
    override val ssCurrentShowTouchesLabel = "Show taps"
    override val ssStateOn = "On"
    override val ssStateOff = "Off"
    override val ssProtectionNote = "Stops S-capture from automatically turning off \"Show taps\" whenever it opens or finishes a screen recording."

    override val featTouchDotTitle = "Custom Touch Pointer (TouchDot)"
    override val featTouchDotDesc = "Replace the default white touch circle with your own image, animated GIF, or preset icon, with smart background removal."
    override val featTouchDotLsposedHint = "Requires LSPosed • Scope: System Framework (system)"

    override val featBgNetTitle = "Keep Background Network Alive"
    override val featBgNetDesc = "Prevents OriginOS from cutting off background downloads or app syncing when the screen turns off. Applies immediately."
    override val featBgNetLsposedHint = "Requires LSPosed • Scope: System Framework (system)"

    override val featCnGmsTitle = "Unlock Google Services (CN GMS)"
    override val featCnGmsDesc = "Enables full Google Play and GMS support on Chinese OriginOS ROMs without installing a separate ZIP module."
    override val featCnGmsLsposedHint = "Requires LSPosed • Scope: System Framework (system) • Reboot after toggling"
    override val cnGmsEditorTitle = "Unlock CN GMS"
    override val cnGmsStatusSection = "Live System Verification"
    override val cnGmsOverallLabel = "CN GMS Status"
    override val cnGmsUnlocked = "Unlocked"
    override val cnGmsRestricted = "Restricted"
    override val cnGmsFeatureHidden = "China GMS restrictions removed"
    override val cnGmsFeaturePresent = "Still restricted (enable toggle and reboot once)"
    override val cnGmsNoteSection = "Note"
    override val cnGmsRebootNote = "Android reads Google service settings once during boot. Reboot once after toggling ON or OFF. Once it shows \"Unlocked\", you can safely remove any old GMS unlock ZIP module."

    override val featBlockOtaTitle = "Block System Updates (OTA)"
    override val featBlockOtaDesc = "Stops automatic Vivo system update checks, downloads, and update nags without changing your real device version elsewhere."
    override val featBlockOtaLsposedHint = "Requires LSPosed • Scope: com.bbk.updater (optional: com.vivo.daemonService)"
    override val otaEditorTitle = "Block Vivo OTA Updates"
    override val otaVersionSection = "OTA Version Preview"
    override val otaRealVersionLabel = "Current system version"
    override val otaForgedVersionLabel = "Version reported to Updater"
    override val otaLegacyModuleDetectedNote = "Detected an older OTA-blocking module (version ends in .999). Once enabled here, you can remove the old module and reboot to restore your real version everywhere else."
    override val otaExtraNotifSection = "Extra Notification Suppression"
    override val otaBlockSpaceNotifTitle = "Hide abnormal storage warning"
    override val otaBlockSpaceNotifDesc = "Hides abnormal storage usage alerts from the system."
    override val otaBlockDeviceNotifTitle = "Hide abnormal device warning"
    override val otaBlockDeviceNotifDesc = "Hides abnormal device status warnings from Vivo."
    override val otaDaemonScopeHint = "For full coverage of the extra notification toggles, also grant com.vivo.daemonService scope in LSPosed."
    override val otaNoteSection = "Note"
    override val otaApplyNote = "Only affects the System Update app so your real version stays accurate in Settings and other apps. Tap Force Stop below after toggling to apply immediately."

    override val bgNetEditorTitle = "Background Network Unlock"
    override val bgNetStatusSection = "Current Status"
    override val bgNetStateLabel = "Keep Background Network Alive"
    override val bgNetScopeLabel = "System Framework Scope"
    override val bgNetScopeReady = "Granted (system)"
    override val bgNetScopeMissing = "Not granted"
    override val bgNetNoteSection = "Note"
    override val bgNetDetailNote = "Prevents OriginOS from restricting background network access while the screen is off. Toggling the switch takes effect immediately with no reboot needed."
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
    override val homePendingApplyTitle = "Changes waiting to apply"
    override val homePendingApplySubtitleFmt = "%d feature(s) changed — apply to take effect"
    override val homePendingApplyRestartFmt = "Restart %s"
    override val homePendingApplyReboot = "Device reboot required"
    override val homePendingApplyRestartAction = "Restart"
    override val homePendingApplyRebootAction = "How to reboot"
    override val homePendingApplyDismiss = "Dismiss"
    override val cnGmsNeedRebootDialogMsg = "No app force-stop is needed for this feature.\n\nPackageManagerService reads SystemConfig features once during early boot. After toggling Unlock CN GMS ON or OFF, reboot your device once for changes to take effect."

    override val featAiHistoryTitle = "Customize Notification Center AI Button"
    override val featAiHistoryDesc = "Remaps the top-right Notification Center AI button to open Notification History, quick Settings pages, or any installed app (OS 5 & 6)."
    override val featAiHistoryLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val aiHistoryEditorTitle = "AI Button Shortcut"
    override val aiHistoryStateLabel = "Customize Top-Right AI Button"
    override val systemUiScopeLabel = "System UI Scope"
    override val systemUiScopeReady = "Granted (com.android.systemui)"
    override val aiHistoryDetailNote = "Remaps the top-right AI button in Notification Center to open Notification History, quick settings shortcuts, or any app / Activity you pick — applies immediately."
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
    override val aiBtnActionCustomApp = "Launch Custom App / Activity..."
    override val aiBtnPickAppTitle = "App / Activity to launch"
    override val aiBtnPickAppUnset = "No app / Activity selected — tap to choose"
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

    override val featDevNotifTitle = "System Notification Filter"
    override val featDevNotifDesc = "Unlock hidden notification toggles for system apps in Settings and silence annoying alerts (Developer Mode, USB, VPN, Background...) or filter by keyword."
    override val featDevNotifLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val devNotifEditorTitle = "System Notifications"
    override val devNotifStateLabel = "System Notification Control"
    override val devNotifTargetLabel = "Active rules"
    override val devNotifDetailNote = "Unlocks greyed-out notification toggles for system apps in Android Settings and lets you silence annoying system alerts by category, keyword, or 1-tap from the 30 most recent notifications (OS 5 & 6)."
    override val devNotifLiveEffectDialogMsg = "All blocking rules apply immediately when toggled. Soft reboot once if you just installed or upgraded."
    override val sysNotifUnlockSection = "Settings Unlock & Safety"
    override val sysNotifUnlockTitle = "Unlock toggles in System Settings"
    override val sysNotifUnlockDesc = "Lets you turn off notifications or individual channels for system apps like Android System, iQOO Secure, Do Not Disturb, etc."
    override val sysNotifProtectCriticalTitle = "Protect calls & alarms"
    override val sysNotifProtectCriticalDesc = "Prevents presets and keyword filters from ever silencing incoming calls or alarms."
    override val sysNotifPresetsSection = "Quick Mute Presets"
    override val sysNotifDevModeTitle = "Developer Options warning"
    override val sysNotifDevModeDesc = "Hides the \"Developer options enabled\" notification and top status-bar warning strip."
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

    override val featCtsTitle = "Circle to Search & Live Translate"
    override val featCtsDesc = "Circle anything on screen to search or live-translate by holding the bottom bar, swiping up from the bottom-left corner, or holding the power button for Gemini."
    override val featCtsLsposedHint = "Requires LSPosed • Scopes: system, com.android.systemui, com.vivo.upslide, Google App"
    override val ctsEditorTitle = "Circle to Search"
    override val ctsGestureSection = "Gestures & Shortcuts"
    override val ctsGestureHoldTitle = "Bottom gesture bar / Home hold"
    override val ctsGestureHoldDesc = "Press and hold the center of the bottom gesture bar (or Home key) to trigger Circle to Search."
    override val ctsCornerSwipeTitle = "Bottom-left corner swipe up"
    override val ctsCornerSwipeDesc = "Swipe up from the bottom-left corner to open Circle to Search (replaces the bottom-left Small Window gesture)."
    override val ctsPowerGeminiTitle = "Power hold → Gemini / Google Assistant"
    override val ctsPowerGeminiDesc = "Replaces Jovi Voice on power-button hold with Google Assistant / Gemini (set Google as default assistant)."
    override val ctsDelayTitle = "Trigger delay"
    override val ctsDelayDesc = "Increase delay (e.g. 200–400 ms) if you want Quick Settings to close before capturing the screen."
    override val ctsGoogleSection = "Google App"
    override val ctsLiveTranslateTitle = "Unlock Live Translate"
    override val ctsLiveTranslateDesc = "Automatically unlocks full-screen Live Translate inside Circle to Search."
    override val ctsDeviceSpoofTitle = "Spoof Pixel 9 Pro XL"
    override val ctsDeviceSpoofDesc = "Reports your device as Pixel 9 Pro XL inside Google App only if Circle to Search is hidden."
    override val ctsScopeSection = "LSPosed Scope Status"
    override val ctsScopeOk = "Enabled"
    override val ctsTestTriggerBtn = "Test Launch Circle to Search"
    override val ctsTriggeredToast = "Circle to Search request sent"
    override val ctsTriggerFailToast = "Not ready — enable system scope and reboot once"
    override val ctsDetailNote = "Enable all 4 scopes above in LSPosed, remove old OriginCTS / MiCTS apps if installed, and reboot once. A \"Circle to Search\" Quick Settings tile is also included."
    override val ctsNeedRebootDialogMsg = "After enabling this feature and all 4 scopes in LSPosed (removing old OriginCTS / MiCTS apps if installed), reboot once to activate."

    override val featFcmTitle = "FCMFix — Reliable Push Alerts"
    override val featFcmDesc = "Receive messages and calls on time from Messenger, Telegram, Zalo... without draining battery in the background while keeping 3/3 Google Play Integrity."
    override val featFcmLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val fcmEditorTitle = "FCMFix — Reliable Push Alerts"
    override val fcmOriginOsSection = "OriginOS Optimizations"
    override val fcmVivoBypassTitle = "Allow push alerts when app is closed"
    override val fcmVivoBypassDesc = "Bypasses CN ROM auto-start and firewall restrictions when messages or calls arrive."
    override val fcmUnfreezeTitle = "Auto-wake frozen apps on new messages"
    override val fcmUnfreezeDesc = "Automatically wakes apps paused by system battery management when a push alert arrives."
    override val fcmKeepNotifTitle = "Keep notifications on Recents swipe"
    override val fcmKeepNotifDesc = "Prevents selected apps' notifications from disappearing when swiping them away from Recents."
    override val fcmAllowForceStopWakeTitle = "Keep receiving alerts after Force Stop"
    override val fcmAllowForceStopWakeDesc = "Still closes the app to free RAM on Force Stop, while letting new messages and calls wake it up again."
    override val fcmGmsSection = "Google Connection & Heartbeat (Optional)"
    override val fcmOptionalScopeMissing = "Not enabled (optional)"
    override val fcmGmsFixTitle = "Keep Google push connection steady"
    override val fcmGmsFixDesc = "Stabilizes Google push heartbeat timers (only active if you manually enable Google Play Services scope)."
    override val fcmHeartbeatTitle = "Heartbeat interval"
    override val fcmReconnectTitle = "Reconnect interval"
    override val fcmIntervalDefault = "System Default"
    override val fcmReconnectNowBtn = "Reconnect Push Service Now"
    override val fcmReconnectSentToast = "Push reconnect signal sent"
    override val fcmReconnectFailToast = "Not ready — System Framework scope is required"
    override val fcmAppsSection = "Apps Needing Timely Alerts"
    override val fcmSelectedSuffix = "selected"
    override val fcmSearchHint = "Search by app name..."
    override val fcmOnlyFcmAppsTitle = "Show push-capable apps only"
    override val fcmOnlyFcmAppsDesc = "Filters messaging, social, and banking apps that use push notifications (selected apps always stay visible)."
    override val fcmLoadingApps = "Loading apps..."
    override val fcmNoAppsFound = "No matching apps found."
    override val fcmDetailNote = "After enabling and soft rebooting once, all app selections and options apply immediately. Leave Google Play Services unchecked in LSPosed to preserve Google Play Integrity."
    override val fcmNeedRebootDialogMsg = "Enabling FCMFix for the first time requires 1 soft reboot. Afterward, adding/removing apps or changing options applies immediately."

    override val featClipTitle = "Floating Clipboard Preview"
    override val featClipDesc = "Shows a handy preview card in the bottom corner when copying text or images (Pixel style) to quickly edit, share, or hide passwords."
    override val featClipLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val clipEditorTitle = "Clipboard Preview"
    override val clipStateLabel = "Floating clipboard preview"
    override val clipDetailNote = "Restores Android's built-in clipboard preview overlay hidden on Chinese ROMs. Zero accessibility services, no extra battery drain, applies live."

    override val featLauncherTitle = "Unlock 3rd-Party Launchers"
    override val featLauncherDesc = "Lets you set Nova, Lawnchair, Niagara, or any custom launcher as your default home screen without being blocked or reset."
    override val featLauncherLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val launcherEditorTitle = "Unlock 3rd-Party Launchers"
    override val launcherStateLabel = "Allow custom default launcher"
    override val launcherDetailNote = "Removes the CN ROM default home screen lock so third-party launchers work just like on Global ROMs."

    override val featDomesticTitle = "Block V-Appstore Redirects & CN Prompts"
    override val featDomesticDesc = "Opens app download links in Google Play instead of Chinese V-Appstore and skips annoying CN ROM install prompts."
    override val featDomesticLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val domesticEditorTitle = "Block CN Redirects & Prompts"
    override val domesticOptionsSection = "Domestic Suppression Options"
    override val domesticBlockAppStoreTitle = "Block V-Appstore redirect"
    override val domesticBlockAppStoreDesc = "Stops the system from hijacking store links to Chinese V-Appstore."
    override val domesticPreferPlayStoreTitle = "Prefer Google Play Store"
    override val domesticPreferPlayStoreDesc = "Opens store links directly in Google Play Store when installed."
    override val domesticSkipAdbVerifyTitle = "Skip ADB install verification prompt"
    override val domesticSkipAdbVerifyDesc = "Skips repetitive confirmation dialogs when installing APKs via ADB."
    override val domesticSkipAppListWarnTitle = "Suppress app-list access warning"
    override val domesticSkipAppListWarnDesc = "Skips repeated popups asking whether an app can read your installed apps list."
    override val domesticDetailNote = "All options take effect immediately when toggled (requires 1 soft reboot after first install)."

    override val featCallBannerTitle = "Compact Call Banner (Zalo / Messenger)"
    override val featCallBannerDesc = "Shows incoming VoIP calls (Zalo, Messenger, Telegram, WhatsApp...) as a compact top banner while using your phone instead of taking over the screen."
    override val featCallBannerLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val callBannerEditorTitle = "Compact Call Banner"
    override val callBannerStateLabel = "Compact banner when unlocked"
    override val callBannerOptionsSection = "Call App Coverage"
    override val callBannerAllAppsTitle = "Apply to all calling apps"
    override val callBannerAllAppsDesc = "Covers Zalo, Messenger, Telegram, WhatsApp, Discord, and other calling apps (Alarms stay unaffected)."
    override val callBannerDetailNote = "When the screen is off or locked, incoming calls still appear full-screen normally. For Zalo, keep \"Display pop-up windows while running in background\" OFF in App Info for best results."

    override val featWbTitle = "Origin Workbench"
    override val featWbDesc = "Unlocks the foldable-style multi-window Workbench mode on regular bar phones (OriginOS 6)."
    override val featWbLsposedHint = "Requires LSPosed • Scopes: system, com.android.systemui, com.bbk.launcher2, com.vivo.upslide, com.android.settings"
    override val featWbOs6Restriction = "Requires OriginOS 6+"
    override val wbEditorTitle = "Origin Workbench"
    override val wbOptionsSection = "Display Options"
    override val wbShowExitBtnTitle = "Show \"Exit Workbench\" button"
    override val wbShowExitBtnDesc = "Keep the top-right Exit button visible (turn off for a cleaner screen — you can still exit from the top bar menu)."
    override val wbKeepSideAppsTitle = "Keep side apps running (Multi-Resume)"
    override val wbKeepSideAppsDesc = "Prevent OriginOS from pausing (ForceInvisible) side/top strip apps when switching to another app in Workbench."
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
    override val wbDetailNote = "Requires OriginOS 6 (OriginOS 5 bar phones do not include this mode). Reboot once after turning ON or OFF, and uninstall standalone FuckWB if present."
    override val wbNeedRebootDialogMsg = "Reboot once after turning Origin Workbench ON or OFF (and remove standalone FuckWB if installed) for full effect."

    override val featFlagSecureTitle = "Allow Screenshots & Recording"
    override val featFlagSecureDesc = "Take screenshots and screen recordings inside apps that normally block them or show a black screen (banking, incognito, secret chats...)."
    override val featFlagSecureLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val flagSecureEditorTitle = "Allow Screenshots & Recording"
    override val flagSecureStateLabel = "Bypass screenshot restriction"
    override val flagSecureOptionsSection = "Privacy Options"
    override val flagSecureBlockDetectTitle = "Hide screenshots & recording from apps"
    override val flagSecureBlockDetectDesc = "Prevents apps from detecting when you take a screenshot or record your screen."
    override val flagSecureDetailNote = "Removes system-wide screenshot and screen recording restrictions. Once loaded, toggling applies immediately to newly opened apps."
    override val flagSecureLiveEffectDialogMsg = "Toggling ON/OFF takes effect immediately with no reboot or force-stop required."

    override val featSilentRebootTitle = "Block Silent Auto-Reboot"
    override val featSilentRebootDesc = "Prevents overnight or idle auto-reboots so you never lose TempRoot sessions (manual reboots work normally)."
    override val featSilentRebootLsposedHint = "Requires LSPosed • Scope: System Framework (system) + optional com.vivo.sps"
    override val silentRebootEditorTitle = "Block Silent Reboot"
    override val silentRebootStateLabel = "Block Silent Reboot"
    override val silentRebootOptionsSection = "Extra Protection"
    override val silentRebootBlockInactivityTitle = "Block 72h inactivity auto-reboot"
    override val silentRebootBlockInactivityDesc = "Prevents automatic reboot if the phone stays locked for 3 consecutive days."
    override val silentRebootDetailNote = "Blocks Vivo's scheduled overnight and idle silent reboots while keeping manual reboots, Recovery, and Bootloader completely unaffected."
    override val silentRebootLiveEffectDialogMsg = "Takes effect immediately when toggled ON with no reboot required."

    override val featMultiFfTitle = "Multiple Floating Windows"
    override val featMultiFfDesc = "Run 2 to 10 floating mini-windows simultaneously without auto-minimizing, plus optional wider tablet-style window sizing."
    override val featMultiFfLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val multiFfEditorTitle = "Multiple Floating Windows"
    override val multiFfStateLabel = "Allow multiple floating windows"
    override val multiFfOptionsSection = "Floating Window Options"
    override val multiFfLimitTitle = "Simultaneous windows limit"
    override val multiFfLimitDesc = "Maximum number of floating windows open at once (2 to 10)."
    override val multiFfPadBoundsTitle = "Tablet-style wider windows"
    override val multiFfPadBoundsDesc = "Makes the default floating window size wider and more comfortable."
    override val multiFfMiniGridTitle = "Auto 3-Col Mini Grid & Keep Pos"
    override val multiFfMiniGridDesc = "Align mini windows Right → Center → Left in rows and restore each window to its exact slot."
    override val multiFfDetailNote = "Supports both OriginOS 5 and OriginOS 6. After 1 soft reboot on first install, slider, size, and mini-grid changes apply immediately."

    override val featPrivacyTitle = "Disable Vivo Telemetry Services"
    override val featPrivacyDesc = "Turn off unwanted Vivo background logging, analytics, and telemetry services for a lighter, cooler phone — reversible anytime."
    override val featPrivacyLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val privacyEditorTitle = "Vivo Background Services"
    override val privacyStateLabel = "System service control"
    override val privacyAntiFraudSection = "Domestic Anti-Fraud"
    override val privacyAntiFraudTitle = "Disable Anti-Fraud components"
    override val privacyAntiFraudDesc = "Disables CN app-scanning components inside iManager & Security Center."
    override val privacyTelemetrySection = "Vivo Background Telemetry & Logs"
    override val privacyLogSystemTitle = "Disable Vivo LogSystem"
    override val privacyLogSystemDesc = "Background system log collector"
    override val privacyFeedbackTitle = "Disable Vivo Feedback"
    override val privacyFeedbackDesc = "Diagnostic feedback reporting service"
    override val privacyEpmTitle = "Disable Vivo EPM"
    override val privacyEpmDesc = "Error & system event analytics"
    override val privacyAbeTitle = "Disable Vivo ABE"
    override val privacyAbeDesc = "Usage & battery behavior tracker (stays disabled reliably)"
    override val privacyDeviceRegTitle = "Disable Vivo DeviceReg"
    override val privacyDeviceRegDesc = "Device registration background service"
    override val privacyStateDisabled = "Disabled"
    override val privacyStateEnabled = "Active"
    override val privacyStateMissing = "Not installed"
    override val privacyRestoreAllBtn = "Restore All to Default"
    override val privacyNeedEnableToast = "Enable this feature and grant system scope first"
    override val privacyDisabledToast = "System service disabled"
    override val privacyRestoredToast = "Service restored to default"
    override val privacyRestoredAllToast = "Restored all services to default"
    override val privacyDetailNote = "Disabled services stay off across reboots without turning themselves back on. Tap \"Restore All to Default\" anytime to revert."
    override val privacyLiveEffectDialogMsg = "Each toggle disables or restores the service immediately with no reboot required."

    override val featHeadsUpTitle = "Per-App Heads-Up Blocker"
    override val featHeadsUpDesc = "Stop selected apps from dropping floating banners over your screen while keeping notifications in the shade and lockscreen."
    override val featHeadsUpLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val headsUpEditorTitle = "Heads-Up Blocker"
    override val headsUpStateLabel = "Block floating banners"
    override val headsUpOptionsSection = "Exceptions"
    override val headsUpAllowCallsTitle = "Still allow incoming calls & alarms"
    override val headsUpAllowCallsDesc = "Keeps incoming call and alarm banners visible even if the app is blocked."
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

    override val appearanceSection = "Appearance"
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
    override val badgeUnstable = "Unstable"
    override val fcmLowBatteryStandbyTitle = "Battery saver (sleep after push delivery)"
    override val fcmLowBatteryStandbyDesc = "20s after delivering a notification, if you don't open the app, puts it back to sleep to save battery while still waking up for future messages and calls."
    override val fcmPlayIntegrityWarning = "Play Integrity (3/3) protection: Leave Google Play Services unchecked in LSPosed to avoid losing Play Integrity."
    override val ctsOverlayOpacityTitle = "Keep Live Translate text clear"
    override val ctsOverlayOpacityDesc = "Keeps Live Translate text crisp at 100% visibility without touch-blocking issues."
    override val ctsAssistantRecoveryTitle = "Auto-recover Google Assistant / Gemini"
    override val ctsAssistantRecoveryDesc = "Automatically restores Google Assistant if the system closes it in the background."
    override val ctsVoiceMatchUnlockTitle = "Unlock Ok Google / Voice Match"
    override val ctsVoiceMatchUnlockDesc = "Grants Hotword privileges & keeps Google VoiceInteraction active on CN ROMs to enable \"Ok Google\" / \"Hey Google\" wake (works while screen is on; set Google as default assistant)."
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
    override val creditsList = "Contributors:\n" +
        "• @Vaccinator424 (OriginHooks-Fork) — OriginOS 5 maintainer & Workbench gating, Power Menu Plus & AOSP Power Menu, Dual SIM signal stack, 3D album flip, notification gap patch, LSPosed Island alerts, Lock Island, smooth Island timer, Yandex Maps, Goertzel exact-band Visualizer & bar delay, CRT tuning, Early UpSlide Back Fix (OS 5), Neo10 OS 5 Settings entry, NightPearl AOD, local .mlrc Karaoke & Player Lyrics, Google Feed, Window Style Effects, Cask Scroll, Cylinder FX, Feature Search, Rich Previews & TempRoot modules\n" +
        "• @huyzxr — Thermal Killer v2.9.12-unlock, About Phone Studio, Z9 Turbo Charge Boost (v2352a-charge-boost-vi) & OriginOS 5/6 R8 discovery reference (OriginGenie-OS6)\n" +
        "• @wuhutakeoffyoo — Video Display Enhancement unlock (SDR2HDR / Q1/Nova hardware Video MEMC & AISR) & OS 5 Heads-Up diagnostics\n" +
        "• @bmquang — Community contributions, custom effects, animations & feature previews\n\n" +
        "Modules & Reference Sources:\n" +
        "• OriginCTS (bonelag) & MiCTS (parallelcc) — Circle to Search, Live Translate & Pixel device spoof\n" +
        "• FCMFix (kooritea) — FCM push delivery & wake-up architecture reference\n" +
        "• FuckWB — Origin Workbench multi-window unlock\n" +
        "• NeOrigin (NeFaniZzz) — Native SuperX Atomic Island, Edge/Aura/Ring effects, Expanded Background, System Events, AOD Music Cover, 3rd-party Music Island & KernelSU Anti-Magica fix (NeOrigin Non-Commercial License)\n" +
        "• Extinguish (Moderpach) — True Screen-Off OLED background run inspiration\n" +
        "• ColorIsland (victhorcaius) — Island glow & live karaoke lyrics inspiration\n" +
        "• OriginCeiler (unvoid) — BBK Launcher suite, SystemUI styles (Centered Clock, Material Notifications, AOSP/Material 3 Volume, Pop Out Buttons) & Freestyle / iOS 26 Control Center\n" +
        "• OriginMediaFill (MallKeyyy, MIT) — Full-bleed Control Center Media Art backdrop inspiration\n" +
        "• ClockTemplates (Endge) — Monet Bubble & Native Liquid Glass Lockscreen Clock Templates\n" +
        "• vivo-HighRefresh-NoRoot (AndroPlus-org) — Vivo RMS FixRate refresh-rate voting engine reference\n" +
        "• NoStorageRestrict (DanGLVK) — SAF / DocumentsUI Android/data & obb folder bypass inspiration\n" +
        "• CorePatch (LSPosed) & AOSP (Apache 2.0) — Package signature & installation patch concept (clean-room MIT)\n" +
        "• InxLocker (Chimioo) — System-wide APK & Session installer locker concept (clean-room MIT)\n" +
        "• ZeroXWare — Lock in the Island, Google Feed minus-one launcher & Origin Player Lyrics architecture\n" +
        "• Z10-Vip (minhkhoi1516) — Expanded 3rd-party Music Play Panel & Safe Media Volume Unlock reference\n" +
        "• SukiSU Nova (SukiSU-Nova) — Material 3 Expressive UI, Theme Studio, dynamic wallpaper & sticker inspiration\n" +
        "• Scene — Performance benchmark UI & 6-chart FPS / Frame-Time / CPU / GPU / Power report inspiration\n" +
        "• Evolution X / AOSP — Classic CRT ElectronBeam screen-off shader\n" +
        "• DynamicAperture, Vivo Tool & Mooga — Multi-freeform, notification & privacy control references\n" +
        "• ViPER4Android / ViPERFX_RE (likelikeslike, pittvandewitt, MrWhite214, Zackptg5, Martmists, Iscle, llsl), 404Neko (vr.ko Killer) & 酷安:怎又心存妄想 (base Thermal Killer) — Bundled TempRoot modules for vivo/iQOO\n" +
        "• LRCLIB (lrclib.net) — Open-source synced lyrics API\n\n" +
        "Core Open-Source Libraries:\n" +
        "• libxposed API 102 (LSPosed), Miuix (YuKongA), DexKit (LuckyPray), KavaRef (HighCapable), libsu (topjohnwu), AndroidHiddenApiBypass (LSPosed), HiddenApiRefinePlugin (RikkaApps), Coil, AndroidX Media3"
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
    override val tempRootManagerLabel = "Root manager"
    override val tempRootManagerUnknown = "Unknown"
    override val tempRootManagerFallback = "TempRoot (direct extract)"
    override val tempRootInstalledBadge = "Installed"
    override val tempRootDeployBtn = "Deploy Directly"
    override val tempRootDeployingBtn = "Deploying..."
    override val tempRootExportBtn = "Export ZIP to Download"
    override val tempRootExportingBtn = "Exporting..."
    override val tempRootDeploySuccess = "Deployed successfully! Reboot (or Soft Reboot) to activate."
    override val tempRootDeployFailed = "Deployment failed — check the log below."
    override val tempRootExportSuccess = "Exported to Download/"
    override val tempRootExportFailed = "Failed to export ZIP"
    override val tempRootLogSection = "Operation Log"
    override val tempRootClearLogBtn = "Clear"
    override val tempRootModVrKillerTitle = "vr.ko Killer (Disable vr.ko)"
    override val tempRootModVrKillerDesc = "Disables vivo/iQOO's vr.ko anti-root kernel probe on __tracepoint_sys_exit (especially useful for TempRoot). Automatically runs after TempRoot or soft reboot, with a Vietnamese KernelSU WebUI."
    override val tempRootModVrKillerNote = "Author: 404Neko • Android 12–17 kernels (5.10–6.18) • Localized VI"
    override val tempRootModV4aTitle = "ViPER4Android RE (AIDL · vivo/iQOO Fix)"
    override val tempRootModV4aDesc = "ViPER4Android Reverse Engineered audio processor for Android 15+ AIDL Audio HAL with vivo/iQOO compatibility fixes. Auto-patches audio_effects XMLs, declares viper.control, and applies SELinux rules."
    override val tempRootModV4aNote = "Requires Android 15+ (AIDL) • Pair with ViPER4Android app • Localized VI"
    override val tempRootModV4aHidlTitle = "ViPER4Android RE (HIDL · vivo/iQOO Fix)"
    override val tempRootModV4aHidlDesc = "ViPER4Android Reverse Engineered audio processor for vivo/iQOO devices using legacy HIDL Audio HAL (OriginOS 5 / Android 14–15). Auto-patches all audio_effects (.xml/.conf) with USB/Submix deviceEffects, TempRoot/KSU bind-mount, and full audio HAL restart."
    override val tempRootModV4aHidlNote = "For HIDL (Non-AIDL) devices • Pair with ViPER4Android app • Localized VI"
    override val tempRootModChargeBoostTitle = "iQOO Neo 10 Pro+ Charge Boost (V2463A)"
    override val tempRootModChargeBoostDesc = "Safe fast-charging boost for iQOO Neo 10 Pro+ (V2463A / Snapdragon 8 Elite / 2-cell 120W): tunes USER_IBAT via pmic-votable while keeping all DCHG_FCC hardware protections, 11500mA DT cap, dual thermal guards (board 45–52°C, battery 40.5–43.5°C), and auto-pauses Charge Boost whenever Direct Drive / Input Suspend bypass is active."
    override val tempRootModChargeBoostNote = "V2463A (Neo 10 Pro+) only • skip_mount TempRoot Safe • Vietnamese WebUI"
    override val tempRootModChargeBoostV2425Title = "iQOO Neo 10 Charge Boost (V2425A)"
    override val tempRootModChargeBoostV2425Desc = "Safe fast-charging boost for iQOO Neo 10 (V2425A / Snapdragon 8 Gen 3 / dual-cell 120W): injects USER_IBAT via pmic-votable while keeping all DCHG_FCC hardware protections, clamps to the 11500mA device-tree cap, and enforces dual thermal guards (board 45–52°C, battery 40.5–43.5°C)."
    override val tempRootModChargeBoostV2425Note = "V2425A (Neo 10) only • skip_mount TempRoot Safe • VI / EN WebUI"
    override val tempRootModChargeBoostV2352Title = "iQOO Z9 Turbo Charge Boost (V2352A · 80W)"
    override val tempRootModChargeBoostV2352Desc = "Dedicated Turbo 80W fast-charge boost for iQOO Z9 Turbo (V2352A / Snapdragon 8s Gen 3) by @huyzxr: 14100 mA DT / 17500 mA OC DCHG_FCC channel, 3 battery thermal profiles (43°C / 49.5°C / 51°C), 1-tap Turbo 80W preset, iOS 18 Liquid Glass 4-language WebUI with HD 3D live screen mirror."
    override val tempRootModChargeBoostV2352Note = "V2352A (Z9 Turbo) only • Author: @huyzxr • skip_mount TempRoot Safe • EN / VI / RU / ZH WebUI"
    override val tempRootModSmartThermalMonsterTitle = "SmartThermal Monster Unlock (iQOO Neo 10)"
    override val tempRootModSmartThermalMonsterDesc = "For iQOO Neo 10 (PD2425) only. Adaptively uncaps CPU/GPU ceilings (not fixed clocks) and disables thermal brightness/FPS caps only in Monster mode (power_save_type 5-8) inside Ultra-selected games. Balanced/Power Saving stay stock. Battery/PMIC hardware protections remain intact. Emergency guard restores stock at battery >= 55°C or CPU >= 108°C. OriginOS 6/7 support is experimental."
    override val tempRootModSmartThermalMonsterNote = "iQOO Neo 10 (PD2425) only • OriginOS 5 stable, OriginOS 6/7 experimental • Activates only in Monster mode (Ultra Game Mode) • Use at your own risk"
    override val tempRootModThermalTitle = "vivo/iQOO Thermal Killer & CPU/GPU Unlock"
    override val tempRootModThermalDesc = "v2.9.12-unlock (@huyzxr) for OriginOS 5/6: multilingual WebUI (VI/EN/ZH/RU) with 7 live toggles and instant rollback, Android thermal status lock to prevent FPS drops, preserves custom CPU/GPU clocks (3C/Scene/FKM), disables thermal/PEM/RSC FAS throttling, and fixes duplicate background daemons under TempRoot (SIGKILL + .daemon.lock)."
    override val tempRootModThermalNote = "OriginOS 5/6 • Multilingual WebUI & 7 toggles • Thermal lock anti-FPS drop • TempRoot Safe\n\n• Tip: Open WebUI in KernelSU/SukiSU/APatch to toggle each feature live; pair with 3C CPU Manager for custom CPU/GPU clocks.\n• Recommended: Use an external semiconductor cooler (TEC) if playing heavy games at max clocks."
    override val tempRootModAntiMagicaTitle = "KernelSU Anti-Magica Fix (Multi-Manager)"
    override val tempRootModAntiMagicaDesc = "Skips late-load --magica (adbd restart) when kernelsu.ko is already loaded, fixing manager freeze/reboot on cold start under TempRoot. Upgraded to auto-patch all installed KSU managers (KernelSU, FinaSU, Baku, KSU-Next, SukiSU)."
    override val tempRootModAntiMagicaNote = "Author: NeFaniZzz • Multi-Manager support • Clean restore on uninstall"

    override val featStrongAuthTitle = "Lockscreen 3-Day Password Timeout"
    override val featStrongAuthDesc = "Customize the 3-day mandatory password prompt (1–365 days) or allow fingerprint unlock after a soft reboot."
    override val featStrongAuthLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val strongAuthEditorTitle = "Password Timeout"
    override val strongAuthConfigSection = "Timeout Settings"
    override val strongAuthDisableTitle = "Disable 3-day password prompt"
    override val strongAuthDisableDesc = "Stops the periodic 72-hour password prompt so fingerprint and face unlock keep working."
    override val strongAuthDaysTitle = "Password re-entry interval"
    override val strongAuthDaysDesc = "Replace the default 3-day prompt with your preferred number of days."
    override val strongAuthDaysUnit = "days"
    override val strongAuthBioIdleTitle = "Keep face unlock from expiring"
    override val strongAuthBioIdleDesc = "Prevents face unlock from timing out after idle periods."
    override val strongAuthDetailNote = "Works on both OriginOS 5 & 6.\n\nSecurity note: After a full power-off / Cold Reboot, Android hardware encryption always requires your PIN/password once to unlock storage. This setting applies to the 3-day prompt and Soft Reboots."
    override val strongAuthWarnTitle = "Important Warning — Use At Your Own Risk"
    override val strongAuthWarnBody = "This feature is ONLY for users with strong memory or who have safely backed up their lockscreen PIN/password.\n\nIf you disable or extend the password timeout and FORGET your password before a reboot, you will NOT be able to decrypt your device and will have to factory reset.\n\nBy enabling this feature, you accept full responsibility if you forget your password."
    override val strongAuthWarnCheckbox = "I have read and agree to take full responsibility"
    override val strongAuthWarnOk = "OK"

    override val featForceFreeformTitle = "Small Window for All Apps & Games"
    override val featForceFreeformDesc = "Open any app or game in a floating mini-window, even if the system normally says it's unsupported."
    override val featForceFreeformLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val forceFreeformEditorTitle = "Small Window for All Apps"
    override val forceFreeformModeSection = "Target Scope"
    override val forceFreeformAllTitle = "Unlock all apps & games"
    override val forceFreeformAllDesc = "Allows every app and game to open in Small Window mode."
    override val forceFreeformAppsTitle = "Pick specific apps / games"
    override val forceFreeformDetailNote = "Works on both OriginOS 5 & 6. Turn off \"Unlock all\" above if you only want to allow specific apps or games."

    override val featRecentsStealthTitle = "Hide from Recents & Protect from Clear All"
    override val featRecentsStealthDesc = "Hide selected apps from the Recents screen while keeping them running normally and safe from the Clear All button."
    override val featRecentsStealthLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val recentsStealthEditorTitle = "Hide from Recents"
    override val recentsStealthConfigSection = "Apps & Protection"
    override val recentsStealthAppsTitle = "Hidden & protected apps"
    override val recentsStealthProtectTitle = "Protect from Clear All"
    override val recentsStealthProtectDesc = "Stops the Clear All button in Recents from closing listed apps (manual Force Stop in Settings still works)."
    override val recentsStealthDetailNote = "Works on both OriginOS 5 & 6. Selected apps won't show up as cards in Recents while continuing to run normally."

    override val featIslandAllAppsTitle = "Atomic Island for All Apps"
    override val featIslandAllAppsDesc = "Show notifications, 3rd-party music players (YouTube, Spotify...), downloads, calls, and 1-tap OTP codes on Atomic Island with smooth OriginOS 7 animations."
    override val featIslandAllAppsLsposedHint = "Requires LSPosed • Scopes: com.android.systemui, com.vivo.systemuiplugin & com.vivo.musicwidgetmix"
    override val islandEditorTitle = "Atomic Island for All Apps"
    override val islandConfigSection = "Atomic Island Settings"
    override val islandAllModeTitle = "Enable for all installed apps"
    override val islandAllModeDesc = "Automatically displays notifications, downloads & music players from all apps on Atomic Island (turn off to pick specific apps)."
    override val islandAppsTitle = "Select Island apps"
    override val islandMusicTitle = "Unlock 3rd-party Music Players"
    override val islandMusicDesc = "Enables YouTube, Spotify, Apple Music, SoundCloud, Zing MP3... on Music Island and hides duplicate music cards."
    override val islandLiveEventsTitle = "Download ring, calls & timers"
    override val islandLiveEventsDesc = "Shows live download progress rings, VoIP call audio waves (Telegram/Messenger/Zalo), and timers on Atomic Island."
    override val islandOtpTitle = "1-Tap OTP Copy on Island"
    override val islandOtpDesc = "Automatically detects OTP codes from SMS, banking, and chat notifications — tap once to copy instantly."
    override val islandSpringSection = "Island Animations"
    override val islandOs7SpringTitle = "OriginOS 7-style Smooth Spring"
    override val islandOs7SpringDesc = "Brings smooth OriginOS 7 spring animations to OS 5 & 6 without heavy blur effects to keep the phone cool."
    override val islandSpringPresetOs7 = "OriginOS 7"
    override val islandSpringPresetSnappy = "Snappy"
    override val islandSpringPresetElastic = "Elastic"
    override val islandSpringSpeedTitle = "Spring Transition Speed"
    override val islandSpringBounceTitle = "Spring Bounce Elasticity"
    override val islandGestureSection = "Island Gesture & Sensitivity"
    override val islandSwipeSwitchTitle = "Swipe Left/Right to Switch Island"
    override val islandSwipeSwitchDesc = "Swipe horizontally directly on the Main Pill to rotate between active music apps or live events."
    override val islandTapSideSwitchTitle = "Tap Side Bubble to Switch Island"
    override val islandTapSideSwitchDesc = "When enabled, tapping the circular side bubble swaps it into the Main Pill instead of expanding its card."
    override val islandSwipeSensitivityTitle = "Island Swipe Sensitivity"
    override val islandSwipeSensitivityDesc = "Increase for shorter swipe distance and wider horizontal angle; decrease to prevent accidental swipes."
    override val islandDurationTitle = "Capsule display duration"
    override val islandDetailNote = "Enable all 3 scopes (SystemUI, SystemUIPlugin, MusicWidget) in LSPosed and tap Force Stop SystemUI below to apply right away (OS 5 & 6)."

    override val featUniversalBadgeTitle = "Accurate App Icon Badges"
    override val featUniversalBadgeDesc = "Shows the real unread notification count on home screen app icons for all apps instead of staying stuck at 1 or missing."
    override val featUniversalBadgeLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val badgeEditorTitle = "App Icon Badges"
    override val badgeConfigSection = "Badge Settings"
    override val badgeAllAppsTitle = "Fix badges for all apps"
    override val badgeAllAppsDesc = "Automatically updates home screen app icons with the real unread notification count."
    override val badgeAppsTitle = "Select specific apps"
    override val badgeDetailNote = "Works on both OriginOS 5 & 6, even if Vivo ABE background telemetry is disabled."


    override val featMultiAudioTitle = "Multi-App Audio Playback"
    override val featMultiAudioDesc = "Keep background music playing while scrolling Facebook/TikTok videos or gaming without pausing each other."
    override val featMultiAudioLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val multiAudioEditorTitle = "Multi-App Audio Playback"
    override val multiAudioConfigSection = "Concurrent Audio Settings"
    override val multiAudioAllAppsTitle = "Allow for all apps"
    override val multiAudioAllAppsDesc = "Any two different apps can play audio at the same time without interrupting each other."
    override val multiAudioAppsTitle = "Select protected audio apps"
    override val multiAudioPauseCallTitle = "Pause during calls & alarms"
    override val multiAudioPauseCallDesc = "Still lets phone calls, VoIP calls (Messenger, Zalo, Telegram), and alarms pause background music."
    override val multiAudioNoDuckTitle = "Keep full volume (no ducking)"
    override val multiAudioNoDuckDesc = "Prevents background music volume from dipping when another app plays a short sound."
    override val multiAudioDetailNote = "Works on both OriginOS 5 & 6. Switching videos inside the same app (like Facebook or TikTok) still stops the previous video normally. Requires 1 soft reboot after install; all options apply live."

    override val featKeepLockNotifTitle = "Keep Notifications on Lockscreen"
    override val featKeepLockNotifDesc = "Unread notifications stay on the lock screen even after unlocking until you open or swipe them away."
    override val featKeepLockNotifLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val keepLockNotifEditorTitle = "Keep Lockscreen Notifications"
    override val keepLockNotifConfigSection = "Lockscreen Display Style"
    override val keepLockNotifFoldBubbleTitle = "Fold into \"N notifications\" bubble (OS 6)"
    override val keepLockNotifFoldBubbleDesc = "Folds kept notifications into Vivo's \"N notifications\" pill at the bottom of the lockscreen (tap to expand). Turn off to follow system settings."
    override val keepLockNotifDetailNote = "OriginOS normally hides old notifications from the lock screen after unlocking. This keeps them visible on both OriginOS 5 & 6 until opened or swiped away, and applies live when toggled."

    override val featCustomSbTitle = "Custom Status Bar (2-Line & Expand)"
    override val featCustomSbDesc = "Expand status bar height and add solar date, Vietnamese lunar date, custom name, clock seconds, or battery temp/wattage on both left and right sides."
    override val featCustomSbLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val sbEditorTitle = "Custom Status Bar"
    override val sbPreviewSection = "Live Preview"
    override val sbStateLabel = "Feature status"
    override val sbLayoutSection = "Height & Clock"
    override val sbExtraHeightTitle = "Expand status bar height"
    override val sbExtraHeightDesc = "Adds extra vertical room in portrait (0 → +12 dp) for crisp 2-line text and automatically pushes app content down."
    override val sbShowSecondsTitle = "Show clock seconds"
    override val sbShowSecondsDesc = "Display HH:mm:ss on the top clock (automatically pauses when screen is off to save battery)."
    override val sbClockSizeTitle = "Clock text size"
    override val sbRightIconSizeTitle = "Right icons size (Wi-Fi, Battery...)"
    override val sbDecimalBatteryTitle = "Live decimal battery (.xx%)"
    override val sbDecimalBatteryDesc = "Shows 2 live decimal digits on the status bar battery percent (e.g. 35.81%) tracked from real charging/discharging current."
    override val sbLandscapeAdaptTitle = "Adapt in landscape orientation"
    override val sbLandscapeAdaptDesc = "Automatically adapts status bar height, text scale, and width when rotated sideways so both lines stay crisp."
    override val sbLandscapeHeightTitle = "Expand status bar height in landscape"
    override val sbLandscapeHeightDesc = "Set separate extra status bar height when rotated sideways (0 → +14 dp, default +6 dp)."
    override val sbBatteryUnitTitle = "Battery power / current unit"
    override val sbBatteryUnitDesc = "Shows live charging (⚡) and discharging (-) values, selectable between Watts (W) and mA (mAh)."
    override val sbBatteryUnitW = "Watts (W)"
    override val sbBatteryUnitMa = "mA (mAh)"
    override val sbBatteryRefreshTitle = "Temp, power & FPS refresh interval"
    override val sbBatteryRefreshDesc = "Refresh live battery stats & FPS every N seconds while screen is on (auto-pauses when screen turns off)."
    override val sbSubSizeTitle = "Second-line text size"
    override val sbFontWeightTitle = "Text thickness (weight)"
    override val sbTabLeft = "Left"
    override val sbTabRight = "Right"
    override val sbTabLockLeft = "Lock (Left)"
    override val sbLockLeftSection = "Lockscreen top-left"
    override val sbColorTitle = "Second-line text color"
    override val sbColorAuto = "Auto"
    override val sbColorHexHint = "#FF6B6B"
    override val sbColorPickerBtn = "Color palette"
    override val sbColorPickerTitle = "Pick a color"
    override val sbColorOpacityLabel = "Opacity"
    override val sbRgbAuto = "RGB Rainbow"
    override val sbRgbCustom = "Custom RGB"
    override val sbRgbCustomHint = "Smoothly cycles through your custom colors below (tap any dot to remove, 2–6 colors)."
    override val sbRgbAddColorBtn = "+ Add color"
    override val sbRgbSpeedTitle = "RGB wave speed"
    override val sbRgbClockTitle = "Apply RGB wave to top clock"
    override val sbRgbClockDesc = "Syncs the horizontal moving RGB gradient across both the clock and the left second line."
    override val sbOffsetYTitle = "Up / Down spacing"
    override val sbOffsetXTitle = "Left / Right shift"
    override val sbOffsetSection = "Second-Line Position (Up / Down / Left / Right)"
    override val sbOffsetDesc = "Fine-tune vertical and horizontal spacing for each side so lines never crowd each other (negative = up / left, positive = down / right)."
    override val sbLeftOffsetYTitle = "Left side — Up / Down"
    override val sbLeftOffsetXTitle = "Left side — Left / Right"
    override val sbRightOffsetYTitle = "Right side — Up / Down"
    override val sbRightOffsetXTitle = "Right side — Left / Right"
    override val sbOffsetResetBtn = "Reset positions (0 dp)"
    override val sbCustomTextSection = "Custom Text / Name"
    override val sbCustomTextDesc = "Enter any custom name or text, then pick \"Custom text\" on either the left or right side below."
    override val sbCustomTextHint = "e.g. Your Name..."
    override val sbSaveBtn = "Save"
    override val sbLeftSection = "Left second line (under clock)"
    override val sbRightSection = "Right second line (under Wi-Fi / Battery)"
    override val sbOptNone = "Off"
    override val sbOptSolar = "Solar date (Tue, 15/12)"
    override val sbOptLunar = "Vietnamese lunar date (07/11 ÂL)"
    override val sbOptSolarLunar = "Solar + Lunar date (15/12 • 07/11)"
    override val sbOptCustom = "Custom text / name"
    override val sbOptBattery = "Battery, power, CPU/GPU & FPS"
    override val sbBatteryItemsHint = "Pick the metrics to display:"
    override val sbBatteryItemTemp = "Temp"
    override val sbBatteryItemPower = "Power"
    override val sbBatteryItemFps = "FPS"
    override val sbFpsRefreshTitle = "FPS refresh interval"
    override val sbMarqueeSection = "Below-Status-Bar Marquee"
    override val sbMarqueeEnableTitle = "Enable scrolling marquee text"
    override val sbMarqueeEnableDesc = "Floats a smooth click-through scrolling text strip right below the status bar without expanding status bar height. Auto-hides on lockscreen; stays visible in landscape & games."
    override val sbMarqueeTextTitle = "Marquee phrases"
    override val sbMarqueeTextHint = "Enter one phrase per line to rotate smoothly in sequence, then tap Save."
    override val sbMarqueeTextPlaceholder = "Example:\nWelcome back\niQOO Neo 10 Pro+"
    override val sbMarqueeDirectionTitle = "Scroll direction"
    override val sbMarqueeDirRtl = "Right → Left"
    override val sbMarqueeDirLtr = "Left → Right"
    override val sbMarqueeSpeedTitle = "Scroll speed"
    override val sbMarqueeOffsetYTitle = "Vertical position (Y)"
    override val sbDetailNote = "Works on both OriginOS 5 & 6. Automatically adapts light/dark text colors and hides cleanly in fullscreen videos or games. All options including height apply live after 1 soft reboot."

    override val featFlashNotifTitle = "Camera Flash Notification"
    override val featFlashNotifDesc = "Blink the rear camera flash for incoming notifications from all 3rd-party apps (Telegram, Messenger, WhatsApp, Zalo...) or selected apps, with blink count, speed, and screen-off control (OS 5 & 6)."
    override val featFlashNotifLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val flashNotifEditorTitle = "Flash Notification"
    override val flashNotifConfigSection = "Flash Behavior"
    override val flashNotifAllAppsTitle = "Flash for all apps"
    override val flashNotifAllAppsDesc = "Automatically blink for new alerting notifications from all user apps (turn off to pick specific apps)."
    override val flashNotifAppsTitle = "Select apps to flash"
    override val flashNotifScreenOffTitle = "Only when screen is off"
    override val flashNotifScreenOffDesc = "Turn off to flash even while the screen is on."
    override val flashNotifDndTitle = "Respect Do Not Disturb"
    override val flashNotifDndDesc = "Automatically skip flashing whenever Do Not Disturb (DND) is active."
    override val flashNotifCountTitle = "Blink count per notification"
    override val flashNotifCountUnit = "blinks"
    override val flashNotifSpeedTitle = "Blink pulse duration"
    override val flashNotifTestBtn = "Test Flash Now"
    override val flashNotifTestSent = "Test flash triggered!"
    override val flashNotifTestNoScope = "System Framework (system) scope is missing or needs 1 soft reboot after installing."
    override val flashNotifTestSystemBtn = "Send Test System Notification"
    override val flashNotifTestSystemCountdownBtn = "Sending test notification in %ds... (tap to cancel)"
    override val flashNotifTestSystemScheduled = "Turn off your screen now! Test notification will fire in 5s."
    override val flashNotifTestSystemSent = "Test notification posted to system!"
    override val flashNotifTestSystemPermDenied = "Notification permission is required to send a test notification."
    override val flashNotifTestSystemNotifTitle = "Flash Notification Test"
    override val flashNotifTestSystemNotifBody = "Test notification from OriginHooks to verify the system hook."
    override val flashNotifDetailNote = "Supports both OriginOS 5 & 6. Ignores silent/ongoing alerts and automatically skips if the camera is open or your flashlight is already turned on. Needs 1 soft reboot once to load the hook."

    override val featRogHudTitle = "ROG Real-Time Info (Game HUD)"
    override val featRogHudDesc = "ROG Game Genie style floating HUD showing real FPS, CPU, GPU, temperatures, battery power & live FPS graph — with a built-in ON/OFF toggle right inside the GameCube sidebar."
    override val featRogHudLsposedHint = "Requires LSPosed • Scope: com.vivo.gamecube"
    override val rogHudEditorTitle = "ROG Real-Time Info"
    override val rogHudForceStopBtn = "Force-stop GameCube to Apply"
    override val rogHudBehaviorSection = "GameCube Integration & Behavior"
    override val rogHudSidebarBtnTitle = "Quick toggle in GameCube sidebar"
    override val rogHudSidebarBtnDesc = "Inject a native ROG Info tile into GameCube's Game Tools grid (tap to open the in-panel settings page)."
    override val rogHudAutoShowTitle = "Auto-show when entering a game"
    override val rogHudAutoShowDesc = "Automatically display the floating HUD when a game starts and hide it cleanly on exit."
    override val rogHudTouchThroughTitle = "Touch-through lock"
    override val rogHudTouchThroughDesc = "Pass all touches through the HUD so it never interferes with gameplay. Disable to drag or double-tap to switch layout."
    override val rogHudAppearanceSection = "ROG Style & Appearance"
    override val rogHudStyleTitle = "HUD Layout"
    override val rogHudStyleCompact = "Compact Bar"
    override val rogHudStyleDetailed = "Detailed"
    override val rogHudStyleGraph = "FPS Graph"
    override val rogHudThemeTitle = "Accent Theme"
    override val rogHudThemeRed = "ROG Red"
    override val rogHudThemeGreen = "Cyber"
    override val rogHudThemeBlue = "Ice"
    override val rogHudThemeMinimal = "Minimal"
    override val rogHudThemeRgb = "RGB"
    override val rogHudOpacityTitle = "Background opacity"
    override val rogHudScaleTitle = "HUD scale"
    override val rogHudRefreshTitle = "Telemetry refresh interval"
    override val rogHudMetricsSection = "Visible Metrics"
    override val rogHudMetricTime = "Current Time (HH:mm:ss)"
    override val rogHudMetricFps = "Real-time FPS (SurfaceFlinger)"
    override val rogHudMetricCpu = "CPU Load (%)"
    override val rogHudMetricCpuFreq = "CPU Frequency (GHz)"
    override val rogHudMetricGpu = "GPU Load (%)"
    override val rogHudMetricGpuFreq = "GPU Frequency (MHz)"
    override val rogHudMetricTemp = "Battery Temperature (°C)"
    override val rogHudMetricCpuTemp = "CPU Temperature (°C)"
    override val rogHudMetricBat = "Battery Level (%)"
    override val rogHudMetricPower = "Power / Current (W / mA)"
    override val rogHudMetricRam = "RAM Usage (% & GB)"
    override val rogHudDetailNote = "Supports OriginOS 5 & 6 (Snapdragon & Dimensity), zero root required. Drag anywhere (remembers separate portrait/landscape positions) and double-tap the HUD to cycle Compact → Detailed → FPS Graph. Enable com.vivo.gamecube in LSPosed."
    override val featBypassTitle = "Auto Direct-Drive (Bypass Charging)"
    override val featBypassDesc = "Automatically stops battery charging and switches to true hardware direct power at your target percentage (e.g. 90%) inside system_server — works even when OriginHooks is closed."
    override val featBypassLsposedHint = "Requires LSPosed • Scope: System Framework (system) + one-time node grant (su)"
    override val bypassEditorTitle = "Auto Direct-Drive"
    override val bypassNodeStatusLabel = "disable_charge node"
    override val bypassNodeReady = "Writable (system)"
    override val bypassNodePartial = "Partial — tap grant again"
    override val bypassNodeFailed = "Permission needed (tap below)"
    override val bypassNodeUnsupported = "Unsupported on this device"
    override val bypassNodeUnchecked = "Not checked"
    override val bypassGrantBtn = "Grant Hardware Node (su) & Auto-Persist"
    override val bypassGrantingBtn = "Granting..."
    override val bypassGrantSuccess = "Granted nodes & installed auto-boot module (service.d + modules)"
    override val bypassGrantFailed = "Grant failed"
    override val bypassConfigSection = "Bypass Thresholds"
    override val bypassTargetTitle = "Stop charging & enable Direct Drive at"
    override val bypassTargetDesc = "When plugged in and battery reaches this level, sets disable_charge=1 for true 0 mA hardware bypass."
    override val bypassResumeTitle = "Resume charging hysteresis"
    override val bypassResumeDesc = "How many percent battery must drop before normal charging resumes, preventing rapid toggling."
    override val bypassModeTitle = "Cutoff Behavior at Target Level"
    override val bypassModeDirectDriveTitle = "Direct System Power (Hold Battery %)"
    override val bypassModeDirectDriveDesc = "Cuts battery charging (disable_charge=1) while powering the phone directly from the charger so battery % stays steady."
    override val bypassModeInputSuspendTitle = "Cut Charger Power Completely (Battery May Drain)"
    override val bypassModeInputSuspendDesc = "Suspends charger input power (keep_chg_soc / input_suspend) as if unplugged; battery drains naturally until the resume threshold."
    override val bypassModeNormalTitle = "Normal Charging (No Limit)"
    override val bypassModeNormalDesc = "Do not stop charging — charges normally to 100% (great with Schedule to auto-top-up after the overnight window)."
    override val bypassModeDefaultSection = "Default Mode (Outside Schedule)"
    override val bypassScheduleSection = "Scheduled Charging Window"
    override val bypassScheduleToggleTitle = "Auto-Switch Mode by Time Window"
    override val bypassScheduleToggleDesc = "Automatically switches target % & mode on schedule inside system_server — no need to reopen OriginHooks."
    override val bypassScheduleWindowLabel = "Active Time Window"
    override val bypassScheduleStartLabel = "Start Hour"
    override val bypassScheduleEndLabel = "End Hour"
    override val bypassScheduleTargetTitle = "Target % During Window"
    override val bypassScheduleModeTitle = "Mode During Window"
    override val bypassScheduleActiveNow = "Active now"
    override val bypassScheduleInactiveNow = "Using default policy"
    override val bypassScheduleOvernightTag = "Overnight"
    override val bypassScheduleAddRuleBtn = "+ Add Time Rule"
    override val bypassScheduleEditRuleTitle = "Edit Time Rule"
    override val bypassScheduleNewRuleTitle = "Add Time Rule"
    override val bypassScheduleEmptyHint = "No rules yet. Tap below to add multiple time windows (matched top to bottom)."
    override val bypassScheduleDeleteBtn = "Delete"
    override val bypassScheduleSaveBtn = "Save"
    override val bypassScheduleCancelBtn = "Cancel"
    override val bypassModeShortDirect = "Direct Drive"
    override val bypassModeShortSuspend = "Cut Input"
    override val bypassModeShortNormal = "Normal Charge"
    override val bypassNormalFullTitle = "When reaching 100%"
    override val bypassNormalFullKeep = "Keep charging (stock behavior)"
    override val bypassNormalFullDirect = "Stop at 100% — Direct Drive"
    override val bypassNormalFullSuspend = "Stop at 100% — Cut Charger Input"
    override val bypassScheduleTapTimeHint = "Tap either time above to pick exact hour & minute"
    override val bypassScheduleResumeShort = "resume"
    override val bypassScheduleOverlapWarn = "Overlaps with"
    override val bypassScheduleSameTimeError = "Start time and end time must be different"
    override val bypassLinkNativeTitle = "Link Native Bypass Switch (QS & GameCube)"
    override val bypassLinkNativeDesc = "When toggling the stock Bypass Charging switch in Quick Settings or GameCube sidebar, apply the % threshold below to engage hardware Direct Drive (disable_charge=1) and auto-pause Charge Boost; turning it off restores normal rules."
    override val bypassLinkNativeTargetTitle = "Bypass Switch Target %"
    override val bypassLinkNativeTargetDesc = "Charge up to this level before engaging hardware Direct Drive (cuts off immediately if battery is already at or above this %). Recommended 50%–60% for long gaming."
    override val bypassLinkNativeModeImmediateTitle = "Cut charging immediately"
    override val bypassLinkNativeModeImmediateDesc = "Switch immediately to hardware Direct Drive (disable_charge=1) at any battery level (> 15%) when Bypass Charging is toggled ON."
    override val bypassLinkNativeModeThresholdTitle = "Charge to threshold first"
    override val bypassLinkNativeModeThresholdDesc = "Allow charging up to the selected threshold below (50%–70%) before enabling Direct Drive."
    override val bypassDetailNote = "Uses vivo/iQOO hardware nodes /sys/class/cms_class/disable_charge & keep_chg_soc / input_suspend (OriginOS 5 & 6). Runs directly inside system_server BatteryService with exact RTC wake alarms — zero background app needed. Automatically restores normal charging when unplugged, disabled, or battery ≤ 15%."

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

    override val featKeepA11yTitle = "Keep Accessibility Permanently On"
    override val featKeepA11yDesc = "Prevents OriginOS from disabling Accessibility permissions when apps are swiped away from Recents or force-stopped, and auto-rebinds killed services."
    override val featKeepA11yLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val keepA11yEditorTitle = "Keep Accessibility On"
    override val keepA11yAllTitle = "Protect all enabled Accessibility apps"
    override val keepA11yAllDesc = "Keep every enabled Accessibility service active even after closing or swiping the app away."
    override val keepA11yAppsTitle = "Pick specific apps to protect"
    override val keepA11yRebindTitle = "Auto-rebind killed services"
    override val keepA11yRebindDesc = "Automatically clears crashed state and reconnects the Accessibility service after ~1.5s if the process is killed."
    override val keepA11yDetailNote = "Supports OriginOS 5 & 6 (zero root). Manual toggle-off in Settings → Accessibility and app uninstall continue to work normally. Turn off 'Protect all' above to choose specific apps."

    override val featDisableHdrBoostTitle = "Disable HDR / XDR Brightness Boost"
    override val featDisableHdrBoostDesc = "Stops the screen from suddenly brightening when scrolling past Ultra HDR photos or HDR videos (TikTok, Facebook, YouTube, Gallery...) while keeping outdoor sunlight HBM intact."
    override val featDisableHdrBoostLsposedHint = "Requires LSPosed • Scope: System Framework (system)"

    override val featRandomPinTitle = "Scramble Lockscreen PIN Pad"
    override val featRandomPinDesc = "Randomizes the 0–9 digit positions on the lockscreen PIN keypad every time you enter it to prevent shoulder-surfing (supports both fixed 4/6-digit PIN and custom PIN with OK button)."
    override val featRandomPinLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val randomPinEditorTitle = "Scramble PIN Pad"
    override val randomPinConfigSection = "Scramble Options"
    override val randomPinShuffleOnWrongTitle = "Reshuffle on wrong PIN"
    override val randomPinShuffleOnWrongDesc = "Automatically re-randomize the 0–9 digits immediately after an incorrect PIN attempt (in addition to shuffling every time the keypad opens)."
    override val randomPinAutoShuffleTitle = "Auto-reshuffle periodically"
    override val randomPinAutoShuffleDesc = "Continuously re-randomize the 0–9 keys every 1–3 seconds while the PIN keypad is visible for extra anti-shoulder-surfing security (stops immediately on unlock or screen off)."
    override val randomPinAutoShuffleIntervalTitle = "Auto-reshuffle interval"
    override val randomPinAutoShuffleIntervalDesc = "Choose how often digits re-shuffle while on the PIN screen (1s – 3s, 0.5s steps)."
    override val randomPinNote = "Compatible with OriginOS 5 & 6 (both fixed 4/6-digit and custom-length PIN keypads). Uses a strict 1-to-1 permutation of 0–9 so every tapped digit matches its label; disabling immediately restores standard 1–9, 0 order."

    override val featSbDtTitle = "Status Bar Double-Tap (Left / Right)"
    override val featSbDtDesc = "Splits the status bar into independent Left and Right double-tap zones: lock screen, screenshot, screen record, flashlight, or launch any app / specific Activity."
    override val featSbDtLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val sbDtEditorTitle = "Status Bar Double-Tap"
    override val sbDtLeftSection = "Left Half of Status Bar (0% – 50%)"
    override val sbDtRightSection = "Right Half of Status Bar (50% – 100%)"
    override val sbDtActionNone = "Do nothing (Off)"
    override val sbDtActionSleep = "Lock / Turn off screen"
    override val sbDtActionScreenshot = "Take screenshot"
    override val sbDtActionScreenRecord = "Screen recording"
    override val sbDtActionFlashlight = "Toggle flashlight"
    override val sbDtActionLaunchActivity = "Launch custom App / Activity"
    override val sbDtTargetLabel = "Selected target"
    override val sbDtTargetNotSet = "No app / Activity selected"
    override val sbDtPickTargetBtn = "Pick"
    override val sbDtPickAppTitle = "Select App"
    override val sbDtSearchHint = "Search app or Activity..."
    override val sbDtLaunchDefaultApp = "Launch app directly (default)"
    override val sbDtLoadingApps = "Loading..."
    override val sbDtHapticTitle = "Haptic feedback on double-tap"
    override val sbDtHapticDesc = "Trigger a subtle tick vibration whenever a status bar double-tap gesture fires."
    override val sbDtNote = "Compatible with OriginOS 5 & 6 in both portrait and landscape. Does not interfere with swipe-down gestures for Notifications or Control Center."

    override val featPkgInstTitle = "Clean Stock Package Installer"
    override val featPkgInstDesc = "Skips Vivo's slow deep-security scan, unregistered-app warning, Super Guard upsell popups, and V-Appstore banners when installing APKs."
    override val featPkgInstLsposedHint = "Requires LSPosed • Scope: Package Installer (com.android.packageinstaller)"
    override val pkgInstEditorTitle = "Clean Stock Installer"
    override val pkgInstConfigSection = "APK Install Options"
    override val pkgInstUseAospTitle = "Use built-in clean AOSP installer (recommended)"
    override val pkgInstUseAospDesc = "Routes directly to the clean AOSP installer embedded inside Vivo's PackageInstaller — instant 1-tap APK installs with zero deep-scan wait, unregistered-app warnings, sandbox checkboxes, or V-Appstore ads."
    override val pkgInstBlockGuardTitle = "Block \"Super Guard\" upsell popup"
    override val pkgInstBlockGuardDesc = "Automatically dismisses the post-install Super Guard prompt if triggered."
    override val pkgInstNote = "Enable \"Package Installer\" (com.android.packageinstaller) in LSPosed scope and force-stop it once (no reboot needed). Supports OriginOS 5 & 6."

    override val diagSectionTitle = "Debug & Diagnostics"
    override val diagEntryTitle = "Run Health Check & Bug Report"
    override val diagEntryDesc = "Inspect live status of every enabled hook, detect missing scopes or ROM mismatches, and export a diagnostic report to send to the developer."
    override val diagEntryBtn = "Open"
    override val diagScreenTitle = "Debug & Diagnostics"
    override val diagReadyTitle = "Ready to run diagnostics"
    override val diagReadyDesc = "Tap Run Check to inspect all active processes and hooks."
    override val diagScanningTitle = "Probing active processes & hooks..."
    override val diagSummaryAllGood = "All enabled features look healthy"
    override val diagSummaryHasWarnings = "Warnings detected"
    override val diagSummaryHasErrors = "Broken features detected"
    override val diagStatusPass = "OK"
    override val diagStatusWarn = "Warn"
    override val diagStatusIdle = "Idle"
    override val diagStatusFail = "Fail"
    override val diagStatusOff = "Off"
    override val diagIncludeRootTitle = "Deep Root Scan (logcat + LSPosed log)"
    override val diagIncludeRootDesc = "Optional read-only su scan to attach filtered logcat, LSPosed module logs, live target PIDs, and KSU/Magisk module list."
    override val diagRunBtn = "Run Check"
    override val diagRerunBtn = "Re-run Check"
    override val diagRunningBtn = "Scanning..."
    override val diagEnvSection = "Environment & Scope Audit"
    override val diagCheckLsposedTitle = "LSPosed Framework Connection"
    override val diagCheckLsposedInactive = "Module is not active in LSPosed"
    override val diagCheckPrefsSyncTitle = "Configuration Sync (RemotePreferences)"
    override val diagCheckPrefsNoService = "Cannot read RemotePreferences because LSPosed is inactive"
    override val diagCheckPrefsSynced = "Fully synced"
    override val diagCheckPrefsMismatchPrefix = "Mismatched keys"
    override val diagCheckProbeTitle = "Live Process Telemetry (Hook Probe)"
    override val diagCheckProbeCoreMissing = "Core process did not reply"
    override val diagCheckProbeRespondedUnit = "processes replied"
    override val diagCheckProbeNone = "No hooked process replied — try soft reboot or verify LSPosed"
    override val diagCheckRootLogsTitle = "Deep System Logs (Root)"
    override val diagCheckRootDenied = "Root permission denied or unavailable"
    override val diagFeaturesSection = "Feature Health Results"
    override val diagFilterEnabled = "Enabled"
    override val diagFilterIssues = "Issues only"
    override val diagFilterAll = "All"
    override val diagNoIssuesFound = "No errors or warnings found on any enabled feature."
    override val diagNoEnabledFeatures = "No features are currently enabled."
    override val diagFeatureDisabled = "Disabled"
    override val diagMissingScopePrefix = "Missing required scope"
    override val diagOptionalScopeMissing = "Optional scope not ticked"
    override val diagCoreProcNotHooked = "Core process not hooked (soft reboot required)"
    override val diagAppRunningNotHooked = "Target app is running without hooks (force-stop & reopen)"
    override val diagTargetNotRunning = "Target app not running in RAM (open it to activate)"
    override val diagErrorsUnit = "errors"
    override val diagWarningsUnit = "warnings"
    override val diagZeroHooksWarn = "Loaded in process with 0 hooks attached (possible ROM mismatch or lazy trigger)"
    override val diagDetailTargets = "Target scopes"
    override val diagDetailResponding = "Responding processes"
    override val diagForceStopTargetBtn = "Force-stop target app"
    override val diagExportSection = "Export & Send Bug Report"
    override val diagPrivacyNote = "The report only contains ROM/OriginOS info, target system APK versions, hook status, and filtered OriginHooks logs — no IMEI, accounts, notifications, or clipboard data."
    override val diagShareBtn = "Share Report File (.txt)"
    override val diagShareChooserTitle = "Send OriginHooks Diagnostic Report"
    override val diagSaveFileBtn = "Save .txt File"
    override val diagCopySummaryBtn = "Copy Summary"
    override val diagCopiedToast = "Diagnostic summary copied"
    override val diagSaveSuccessToast = "Report saved successfully"
    override val diagSaveFailPrefix = "Failed to export report"
    override val diagConfirmedCachedPrefix = "verified at"
    override val diagConfirmedLspLog = "Verified active via LSPosed log"
    override val diagMarkBrokenBtn = "Mark as broken (inspect Classes & report)"
    override val diagUnmarkBrokenBtn = "Marked as broken ✓ (tap to unmark)"
    override val diagUserIssueHint = "If a feature shows OK but doesn't work in practice (e.g. on OriginOS 5), expand it → tap Mark as broken → tap Share or Save — the app will automatically inspect Class signatures via Reflection before exporting."
    override val diagMarkedCountPrefix = "Marked broken features"
    override val diagInspectClassesBtn = "Inspect Class Signatures (Reflection)"
    override val diagInspectedReadyPrefix = "Reflection signatures captured in report"
    override val diagUserNoteLabel = "Describe the issue (optional, e.g. OS 5 hook not firing...)"

    override val featSysFontTitle = "System Font Manager & Customizer"
    override val featSysFontDesc = "Change system-wide font from any .ttf/.otf live without reboot (persists across TempRoot reboots), auto-fix Vietnamese NFD combining marks & CJK °/– spacing, tune space/line-height/UPM/weight, and set a separate Status Bar font."
    override val featSysFontLsposedHint = "Requires LSPosed • Scope: System Framework (system) • Optional: System UI for independent Status Bar font."
    override val sfScreenTitle = "System Font & Typography"
    override val sfStatusSection = "Active System Font"
    override val sfActiveFontLabel = "Current System Font"
    override val sfRestoreDefaultBtn = "Restore Default vivo Sans (1-Tap)"
    override val sfPreviewSection = "Live Preview (incl. NFD Test)"
    override val sfPreviewHint = "Import a .ttf or .otf file to inspect coverage and preview live patched rendering right here."
    override val sfPreviewPatching = "Patching live preview..."
    override val sfImportBtn = "Import Font File (.ttf / .otf)"
    override val sfLibrarySection = "Saved Font Library"
    override val sfLibraryEmpty = "No custom fonts saved yet. Tap \"Import Font File\" above to add one."
    override val sfBuiltinSection = "Built-in ROM Stock Fonts"
    override val sfSelectedTag = "Selected"
    override val sfApplyThisBtn = "Apply"
    override val sfDeleteBtn = "Delete"
    override val sfInspectVnOk = "Vietnamese"
    override val sfInspectNfdMissing = "Missing NFD Marks"
    override val sfInspectNfdFixed = "NFD → NFC Auto-Fixed"
    override val sfInspectPunctWide = "Wide ° / – Gap"
    override val sfInspectPunctFixed = "° / – Tightened"
    override val sfInspectVariable = "Variable Font"
    override val sfInspectStatic = "Static Font"
    override val sfPatchSection = "Binary Font Patcher (Copy Only)"
    override val sfFixVnNfdTitle = "Auto-Fix Vietnamese NFD → NFC (ccmp)"
    override val sfFixVnNfdDesc = "Injects missing combining diacritics (U+0300..U+0323) and an OpenType GSUB ccmp table so OriginOS NFD strings (ộ, ứ, ữ, ệ, ì...) never shrink or fall back to Roboto."
    override val sfFixCjkPunctTitle = "Tighten CJK Punctuation Spacing (° , –)"
    override val sfFixCjkPunctDesc = "Trims excessive full-width trailing whitespace on ° (32.4° C → 32.4°C) and en-dash – in CJK / game fonts."
    override val sfSpaceWidthLabel = "Space Width"
    override val sfLineHeightLabel = "Line Height"
    override val sfFontScaleLabel = "Per-Font Glyph Scale (UPM)"
    override val sfVarWeightLabel = "Variable Font Default Weight (wght)"
    override val sfApplySystemBtn = "Apply System-Wide"
    override val sfResetPatchBtn = "Reset"
    override val sfTypographySection = "System Typography Tuning"
    override val sfSysFontScaleLabel = "Fine System Font Scale"
    override val sfSysWeightAdjLabel = "System Font Weight Adjustment"
    override val sfVivoWeightLabel = "vivo Sans Weight (persist.vivo.fontsize)"
    override val sfVivoWeightOnlyNote = "vivo Sans Weight (persist.vivo.fontsize) only applies when stock vivo Sans is active. For custom Variable Fonts, use the Variable Font Weight (wght) slider above."

    override val catGames = "Games"
    override val featGameCubeUnlockTitle = "GameCube Unlock (All Games)"
    override val featGameCubeUnlockDesc = "Unlocks custom FI & SR, Adreno/MTK GPU Panel + AutoVRS, MONSTER+ without cooler, hardware VAA, simultaneous MEMC+VSR, max touch sampling rate, and optional MEMC thermal lock. Supports OriginOS 5 / 6 / 7."
    override val featGameCubeUnlockLsposedHint = "Requires LSPosed • Scope: com.vivo.gamecube (optional: system & com.vivo.gamewatch)"
    override val featPanelTempsTitle = "GameCube Panel Temperatures"
    override val featPanelTempsDesc = "Displays live CPU and Battery temperature chips (°C) inside the GameCube performance panel right below the power-mode bar. Supports OriginOS 5 & 6."
    override val featPanelTempsLsposedHint = "Requires LSPosed • Scope: com.vivo.gamecube"
    override val featPerfStatsTitle = "GameCube Performance Stats"
    override val featPerfStatsDesc = "Adds a live session stats block inside the GameCube performance panel: real-time FPS graph (Avg / Min / 1% Low), network Ping & Jitter, battery current with playtime estimate, and game/free RAM."
    override val featPerfStatsLsposedHint = "Requires LSPosed • Scope: com.vivo.gamecube"
    override val featCrtScreenOffTitle = "CRT Screen-Off Animation"
    override val featCrtScreenOffDesc = "Classic Evolution X–style CRT TV screen-off animation (Electron Beam / Two White Lines) powered by a custom GLSL shader when pressing the power button on OriginOS 5 & 6."
    override val featCrtScreenOffLsposedHint = "Requires LSPosed • Scope: system"
    override val crtStyleSection = "Effect Style"
    override val crtStyleTitle = "CRT Effect"
    override val crtStylePreviewSection = "Effect Description"
    override val crtStyleBeamTitle = "Electron Beam"
    override val crtStyleBeamDesc = "Collapses the live screen vertically with RGB chromatic split into a bright horizontal line that shrinks to the center."
    override val crtStyleLinesTitle = "Two White Lines"
    override val crtStyleLinesDesc = "A bright white band collapses smoothly toward the center and fades out."
    override val crtStyleNote = "Selected style and speed take effect on the very next screen-off / screen-on transition."
    override val crtSpeedSection = "Speed"
    override val crtSpeedTitle = "Animation Speed"
    override val crtSpeedDesc = "Controls how fast the CRT animation plays on screen off and on (50% slow – 200% fast)."
    override val crtSpeedSlow = "Slow"
    override val crtSpeedFast = "Fast"
    override val crtSpeedOffTitle = "Screen-off speed"
    override val crtSpeedOffDesc = "Duration of the CRT animation when the screen turns off."
    override val crtSpeedOnTitle = "Screen-on speed"
    override val crtSpeedOnDesc = "Duration of the CRT animation when the screen turns on."
    override val crtChromaTitle = "Chromatic aberration"
    override val crtChromaDesc = "Strength of the RGB colour split around the CRT beam and lines. 0 disables it."
    override val crtChromaLow = "Off"
    override val crtChromaHigh = "Strong"
    override val featPowerMenuTitle = "Power Menu (AOSP / Power Menu+)"
    override val featPowerMenuDesc = "One feature with selectable style: native Power Menu+ (Soft Reboot slider, long-press shortcut, hide SOS) or stock AOSP power menu. Switches live."
    override val featPowerMenuLsposedHint = "Requires LSPosed • Scope: System Framework (system) & System UI (com.android.systemui / com.vivo.systemuiplugin)"
    override val powerMenuOptionsSection = "Power Menu options"
    override val powerMenuSliderTitle = "Soft Reboot slider"
    override val powerMenuSliderDesc = "Repurposes the built-in update slider into a Soft Reboot slider."
    override val powerMenuSliderTextTitle = "Slider label"
    override val powerMenuBelowRebootTitle = "Place slider below Reboot"
    override val powerMenuBelowRebootDesc = "Moves the Soft Reboot slider beneath the Reboot action."
    override val powerMenuSpacingTitle = "Balance spacing"
    override val powerMenuSpacingDesc = "Evenly spaces Soft Reboot, Power Off, and Reboot sliders."
    override val powerMenuLongPressTitle = "Long-press Reboot icon"
    override val powerMenuLongPressDesc = "Long-pressing the Reboot icon triggers a quick Soft Reboot."
    override val powerMenuHideSosTitle = "Hide SOS & bottom hints"
    override val powerMenuHideSosDesc = "Hides the SOS emergency button and forced-restart hint text."
    override val powerMenuNote = "Soft Reboot (Power Menu+ style) restarts userspace (system_server / zygote) without rebooting the kernel — ideal for Temp Root devices. AOSP style shows Android's stock power menu. Supports OriginOS 5, 6 & 7."
    override val featLsposedIslandTitle = "LSPosed Notifications on Island"
    override val featLsposedIslandDesc = "Routes LSPosed module install/update alerts into a clean Origin Island capsule and automatically yields while music is playing."
    override val featLsposedIslandLsposedHint = "Requires LSPosed • Scope: System Framework (system) & System UI (com.android.systemui)"
    override val featNotifGapFixTitle = "Notification Shade Gap Fix"
    override val featNotifGapFixDesc = "Fixes excessive blank vertical spacing below the 4×2 widget / media card in the Notification Center."
    override val featNotifGapFixLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val featMusicCoverFlipTitle = "3D Music Cover Flip on Island"
    override val featMusicCoverFlipDesc = "Adds a smooth Y-axis 3D card flip with spring wobble when switching tracks in the expanded Origin Island music card."
    override val featMusicCoverFlipLsposedHint = "Requires LSPosed • Scope: com.vivo.musicwidgetmix (optionally com.vivo.sps)"
    override val featSettingsHomeEntryTitle = "OriginHooks Entry in Settings"
    override val featSettingsHomeEntryDesc = "Injects an OriginHooks shortcut card at the top of the native System Settings home screen (OriginOS 5, 6 & 7)."
    override val featSettingsHomeEntryLsposedHint = "Requires LSPosed • Scope: Settings (com.android.settings)"
    override val featSettingsCaskTitle = "Settings Cask Scroll"
    override val featSettingsCaskDesc = "iPhone-style 3D scroll animation for Settings lists (14 styles, adjustable speed, intensity and curve)."
    override val featSettingsCaskLsposedHint = "Requires LSPosed • Scope: Settings (com.android.settings)"
    override val featLauncherCylinderTitle = "Home Cylinder Swipe"
    override val featLauncherCylinderDesc = "iPhone-style cylinder page transition when swiping the home screen (14 styles, 120 Hz GPU path)."
    override val featLauncherCylinderLsposedHint = "Requires LSPosed • Scope: Launcher (com.bbk.launcher2)"

    override val featGoogleFeedTitle = "Google Feed"
    override val featGoogleFeedDesc = "Swipe right from the first screen to open Google Feed (Discover) or a compatible 3rd-party feed app (e.g. HomeFeeder) instead of Vivo HiBoard."
    override val featGoogleFeedLsposedHint = "Requires LSPosed • Scope: Launcher (com.bbk.launcher2)"
    override val featSignalStackTitle = "Dual-SIM Stacked Signal Bars"
    override val featSignalStackDesc = "Combines two SIM signal indicators into a compact native-style stacked icon with crisp 5G/4G badges that auto-hide when Island expands."
    override val featSignalStackLsposedHint = "Requires LSPosed • Scope: System UI (com.android.systemui)"
    override val signalStackOptionsSection = "Signal Stack options"
    override val signalStackHideTypeTitle = "Hide network label (5G / 4G)"
    override val signalStackHideTypeDesc = "Hides the 5G/4G/LTE badge next to the stacked signal bars."
    override val signalStackScaleTitle = "Network label scale"
    override val signalStackScaleDesc = "Adjusts the size of the 5G / 4G / LTE badge beside the stacked signal."
    override val signalStackNote = "Activates automatically when 2 SIMs are active (status bar & lockscreen). Single-SIM mode keeps stock icons untouched. Supports OriginOS 5 & 6."
    override val sfApplyTypoBtn = "Apply Typography"
    override val sfResetTypoBtn = "Default"
    override val sfStatusBarFontSection = "Independent Status Bar & Marquee Font"
    override val sfSbFontEnableTitle = "Use Custom Font for Status Bar & Marquee"
    override val sfSbFontEnableDesc = "Apply a dedicated font to the status bar clock, sublines, and scrolling marquee without changing the global system font (zero root, live reload)."
    override val sfSbFontActivePrefix = "Active Status Bar Font"
    override val sfSbFontApplySelectedBtn = "Apply Selected Font to Status Bar"
    override val sfNote = "• Supports OriginOS 5 (Android 15) & OriginOS 6 (Android 16) with live no-reboot reload and zero /system mount.\n• Stored in /data/vfonts/ so your custom font survives full reboots even after losing TempRoot.\n• Original files are never modified; restore stock vivo Sans in 1 tap anytime."
    override val sfToastImported = "Font imported"
    override val sfToastImportFailed = "Font import failed"
    override val sfToastAppliedLive = "System font applied live!"
    override val sfToastAppliedRoot = "System font applied (via Root)!"
    override val sfToastFailedPrefix = "Failed"
    override val sfToastRestored = "Restored default vivo Sans"
    override val sfToastTypoApplied = "System typography applied"
    override val sfToastSbFontApplied = "Status Bar custom font applied"
    override val sfToastSbFontDisabled = "Status Bar custom font disabled"
    override val sfToastPickFirst = "Import and select a font from the library first"
    override val themeStudioTitle = "Theme Studio"
    override val themeStudioDesc = "Customize colors, photo/video wallpaper, Home card, stickers, floating bar & .ohtheme packages"
    override val themeStudioOpenBtn = "Open Studio"
    override val themeStudioResetBtn = "Reset"
    override val themeStudioResetConfirmTitle = "Reset Appearance?"
    override val themeStudioResetConfirmMsg = "All custom colors, wallpaper/video, Home banner, stickers, and floating bar will be restored to defaults."
    override val themeStudioResetDoneToast = "Restored default appearance"
    override val tsTabColors = "Colors"
    override val tsTabBackground = "Wallpaper"
    override val tsTabHomeCard = "Home Card"
    override val tsTabLayout = "Layout"
    override val tsTabPackage = "Theme Pack"
    override val tsPreviewBadge = "Live Preview"
    override val tsPreviewCardTitle = "Sample Glass Card"
    override val tsPreviewCardSubtitle = "Applies across all 30+ screens"
    override val tsPreviewAccentBtn = "Accent"
    override val tsPreviewStickerHint = "Tap & drag / pinch-rotate stickers directly on the card"
    override val tsPureBlackTitle = "AMOLED Pure Black"
    override val tsPureBlackDesc = "Uses true #000000 background and surface in dark mode."
    override val tsKeyColorSection = "Seed Color (Key Color)"
    override val tsKeyColorAuto = "Auto"
    override val tsKeyColorCustomBtn = "HSV Picker"
    override val tsExtractBgColorTitle = "Auto-extract color from wallpaper"
    override val tsExtractBgColorDesc = "Automatically picks a vibrant seed color whenever wallpaper changes."
    override val tsExtractedSwatchesLabel = "Extracted from wallpaper (Palette)"
    override val tsExtractNowBtn = "Extract Now"
    override val tsPaletteStyleSection = "Palette Style (10 styles)"
    override val tsColorSpecSection = "Color Spec"
    override val tsColorSpec2025 = "Spec 2025 (New)"
    override val tsColorSpec2021 = "Spec 2021 (Classic)"
    override val tsBgMediaSection = "App-Wide Photo & Dynamic Wallpaper"
    override val tsPickStaticBgBtn = "Pick Photo"
    override val tsPickDynamicBgBtn = "Pick Video / GIF"
    override val tsClearBgBtn = "Clear"
    override val tsBgActivePhoto = "Static photo active"
    override val tsBgActiveDynamic = "Dynamic media active"
    override val tsBgNone = "No custom wallpaper set"
    override val tsVideoEngineTitle = "Dynamic Video Engine"
    override val tsVideoEngineExo = "ExoPlayer (Smooth)"
    override val tsVideoEngineNative = "Native (Low Power)"
    override val tsDynamicMuteTitle = "Mute background video"
    override val tsDynamicMuteDesc = "Recommended so background video never interrupts music or games."
    override val tsDynamicSpeedLabel = "Playback Speed"
    override val tsBgBlurLabel = "Background Blur"
    override val tsBgScrimLabel = "Dark / Light Scrim"
    override val tsCardAlphaLabel = "Glass Card Opacity"
    override val tsHeroMediaSection = "Hero Card Photo / Dynamic Banner"
    override val tsPickHeroBannerBtn = "Pick Banner"
    override val tsPickHeroDynamicBtn = "Pick Video / GIF"
    override val tsClearHeroBtn = "Clear Banner"
    override val tsHeroScrimLabel = "Hero Card Readability Scrim"
    override val tsHeroTextSection = "Hero Card Text & Decoration"
    override val tsCustomHomeTitleLabel = "Custom title (blank = default)"
    override val tsCustomHomeTitleHint = "e.g. iQOO Neo 10 Pro+ • OriginHooks"
    override val tsHideHomeSubtitleTitle = "Hide status subtitle lines"
    override val tsHideHomeSubtitleDesc = "Keeps the Home card clean to showcase your banner & stickers."
    override val tsHideHomeDecorTitle = "Hide corner emblem ring"
    override val tsHideHomeDecorDesc = "Hides the check/warning ring emblem in the bottom-right corner."
    override val tsStickersSection = "Stickers (PNG / WebP / GIF)"
    override val tsAddStickerBtn = "Add Sticker"
    override val tsStickersEmpty = "No stickers yet. Add transparent PNG, WebP, or animated GIF stickers and drag them directly on the live preview."
    override val tsStickerSizeLabel = "Sticker Size"
    override val tsStickerRotationLabel = "Rotation"
    override val tsStickerOpacityLabel = "Opacity"
    override val tsStickerCenterBtn = "Center"
    override val tsStickerDeleteBtn = "Delete Sticker"
    override val tsFloatingBarTitle = "Floating Navigation Bar"
    override val tsFloatingBarDesc = "Switches the bottom tab bar into a rounded Miuix floating pill."
    override val tsShowBadgesTitle = "Show New / Fix Badges"
    override val tsShowBadgesDesc = "Shows indicator dots and New/Fix pills on updated features."
    override val tsPackageSection = "Theme Package Export & Import (.ohtheme)"
    override val tsPackageDesc = "Bundles all colors, wallpaper, Home banner, and stickers into one portable .ohtheme archive."
    override val tsIncludeVideoTitle = "Include dynamic video files"
    override val tsIncludeVideoDesc = "Bundles MP4/WebM files inside the archive (increases file size)."
    override val tsExportThemeBtn = "Export .ohtheme"
    override val tsImportThemeBtn = "Import .ohtheme"
    override val tsExportSuccessFmt = "Exported Theme Pack (%d files • %s)"
    override val tsImportSuccessFmt = "Applied Theme Pack (%d assets)"
    override val tsMediaPickedToast = "Media updated"
    override val tsMediaErrorPrefix = "Failed to load media"
    override val featMusicIslandVisualizerTitle = "Music Island Visualizer"
    override val featMusicIslandVisualizerDesc = "Shows an audio visualizer in Origin Island while music is playing."
    override val featMusicIslandVisualizerLsposedHint = "Requires LSPosed • Scopes: com.vivo.systemuiplugin"
    override val musicWaveSettingsTitle = "Visualizer settings"
    override val musicWaveSettingsDesc = "Choose the number of bars, frequencies and color of the visualizer."
    override val musicWaveBarsTitle = "Number of bars"
    override val musicWaveBarsDesc = "How many visualizer bars to show (1–12). Default is 5. Changing the count resets bar frequencies."
    override val musicWaveFrequenciesTitle = "Bar frequencies"
    override val musicWaveFrequenciesDesc = "Tap a bar to set the frequency it reacts to. Neighboring frequencies split the spectrum automatically."
    override val musicWaveExactModeTitle = "React to exact frequency"
    override val musicWaveExactModeDesc = "Each bar reacts only to a narrow band around its own frequency instead of the whole range between neighboring bars."
    override val musicWaveBandwidthTitle = "Response width"
    override val musicWaveBandwidthDesc = "How wide the band around the bar frequency is. 0% means a single frequency."
    override val musicWaveSensitivityTitle = "Sensitivity"
    override val musicWaveSensitivityDesc = "Scales how strongly the bars react to the music."
    override val musicWaveDelayTitle = "Bar response delay"
    override val musicWaveDelayDesc = "Low values make bars react and fall instantly with the sound; high values add lag and smoothing."
    override val musicWaveMinBrightnessTitle = "Minimum bar brightness (Auto)"
    override val musicWaveMinBrightnessDesc = "In Auto color mode, dark album colors are brightened to at least this lightness so bars stay visible on the black island. 0% disables."
    override val musicWaveTapLaunchAppTitle = "Open music app on enlarged player tap"
    override val musicWaveTapLaunchAppDesc = "Off (default): tapping the enlarged player expands the native OriginOS player, like a normal-size tile. On: tapping opens the music app instead."
    override val musicWaveStyleTitle = "Visualizer style"
    override val musicWaveStyleDesc = "Shape of the visualizer: bars, line, circle or dots."
    override val musicWaveStyleBars = "Bars"
    override val musicWaveStyleLine = "Line"
    override val musicWaveStyleCircle = "Circle"
    override val musicWaveStyleDots = "Dots"
    override val musicWaveBarLabelFmt = "Bar %1\$d"
    override val musicWaveBandSummaryFmt = "Range: %1\$d–%2\$d Hz"
    override val musicWaveFreqValueFmt = "%1\$d Hz"
    override val musicWaveFreqDialogTitleFmt = "Bar %1\$d frequency"
    override val musicWaveFreqDialogHint = "Frequency, Hz"
    override val musicWaveFreqApply = "Apply"
    override val musicWaveResetTitle = "Reset frequencies"
    override val musicWaveResetDesc = "Restore log-spaced default frequencies for the current bar count."
    override val musicWaveDetailNote = "A bar reacts to the frequency range between the midpoints to its neighboring bars. For example, 60 Hz covers bass while 2000 Hz covers the upper mids and highs. Changes apply to the island immediately."
    override val musicWaveColorTitle = "Bar color"
    override val musicWaveColorDesc = "Take colors from the track artwork automatically, or pick one fixed color for all bars."
    override val musicWaveColorAuto = "Auto"
    override val musicWaveColorPickerTitle = "Bar color"
    override val musicWaveColorOpacity = "Opacity"
    override val featIslandPlayPanelTitle = "Expanded Music Panel for Third-Party Apps"
    override val featIslandPlayPanelDesc = "Shows real track title, artist, album art, playback controls and progress bar in the expanded music panel."
    override val featIslandPlayPanelLsposedHint = "Requires LSPosed • Scope: com.vivo.musicwidgetmix"
    override val featSafeMediaVolumeTitle = "Unlock Safe Media Volume"
    override val featSafeMediaVolumeDesc = "Removes loud-volume warnings, automatic headphone volume lowering and hearing-safety (CSD) dialogs when listening via Bluetooth or wired headphones."
    override val featSafeMediaVolumeLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val featuresSwitchToGridDesc = "Switch to 2-column category grid"
    override val featuresSwitchToListDesc = "Switch to collapsible category list"
    override val tsFeaturesGridTitle = "2-Column Category Grid (Features)"
    override val tsFeaturesGridDesc = "Switches the Features tab between the classic collapsible list and 2-column category tiles."
    override val uiStyleTitle = "UI Style"
    override val uiStyleDesc = "Switch between stock Miuix and SukiSU Nova-style Material 3 Expressive."
    override val uiStyleMiuix = "Miuix"
    override val uiStyleMaterial = "Material"
    override val tsPureMiuixChip = "Pure Miuix"
    override val tsTextColorSection = "Custom Text Color"
    override val tsTextColorDesc = "Pick a higher-contrast text color when text blends into your custom wallpaper."
    override val tsTextColorCustomBtn = "Pick Custom Text Color (HSV)"
    override val tsBgCropBtn = "Crop & Position"
    override val tsHeroCropBtn = "Crop & Position"
    override val tsCropDialogTitleBg = "Frame Wallpaper"
    override val tsCropDialogTitleHero = "Frame Card Media"
    override val tsCropHint = "Drag with 1 finger to pan the visible area, pinch with 2 fingers to zoom."
    override val tsCropZoomLabel = "Zoom"
    override val tsCropPosXLabel = "Horizontal position (Left / Right)"
    override val tsCropPosYLabel = "Vertical position (Top / Bottom)"
    override val tsCropPresetLeft = "Left"
    override val tsCropPresetCenter = "Center"
    override val tsCropPresetRight = "Right"
    override val tsCropPresetTop = "Top"
    override val tsCropPresetBottom = "Bottom"
    override val tsStickerRemoveBgBtn = "Remove Sticker Background"
    override val tsStickerRestoreBgBtn = "Restore Original"
    override val sbMarqueeShowLandscapeTitle = "Show in Landscape"
    override val sbMarqueeShowLandscapeDesc = "Turn off to automatically hide the marquee strip in landscape mode."
    override val sbMarqueeShowInGameTitle = "Show While Gaming"
    override val sbMarqueeShowInGameDesc = "Turn off to automatically hide the marquee strip while Game Mode is active."
    override val sbTempRefreshTitle = "Temperature refresh interval"
    override val sbPowerRefreshTitle = "Power refresh interval"
    override val sbCpuRefreshTitle = "CPU % refresh interval"
    override val sbCpuFreqRefreshTitle = "CPU GHz refresh interval"
    override val sbGpuRefreshTitle = "GPU % refresh interval"
    override val featExtinguishTitle = "True Screen-Off Run (Extinguish)"
    override val featExtinguishDesc = "Cuts real OLED panel power or backlight inside system_server for AFK gaming & background runs with zero Shizuku, plus a native GameCube button & QS Tile."
    override val featExtinguishLsposedHint = "Requires LSPosed • Scopes: system, com.android.systemui & com.vivo.gamecube"
    override val extinguishModeSection = "Display Cut-Off Mode"
    override val extinguishModePowerOff = "Power Mode Off"
    override val extinguishModeBrightness = "Brightness -1 (OLED)"
    override val extinguishModeDesc = "Power Mode Off saves the most battery; Brightness -1 offers maximum compatibility if a game pauses when the display powers down."
    override val extinguishControlsSection = "Controls & Safety"
    override val extinguishGameCubeBtnTitle = "GameCube Sidebar Tile"
    override val extinguishGameCubeBtnDesc = "Injects a native 'Screen Off' tile into GameCube's Game Tools grid next to ROG Info (tap to open its customization panel)."
    override val extinguishFloatingBtnTitle = "Floating Control Button"
    override val extinguishFloatingBtnDesc = "Shows a compact draggable edge pill (tap to extinguish, long-press for quick timer picker)."
    override val extinguishWakeVolumeTitle = "Wake with Volume Keys"
    override val extinguishWakeVolumeDesc = "Press Volume Up or Down to restore the display instantly (Power key always wakes safely)."
    override val extinguishTouchLockTitle = "Touch Lock Protection"
    override val extinguishTouchLockDesc = "Absorbs accidental pocket touches while extinguished (5 rapid taps always triggers emergency wake)."
    override val extinguishTimerTitle = "Auto-Wake Timer"
    override val extinguishTestBtn = "Extinguish Now (1.2s delay)"
    override val extinguishEnableFirstToast = "Please enable this feature first"
    override val extinguishTestToast = "Extinguishing display • Press Power or Volume to wake"
    override val extinguishNote = "Runs natively in system_server without Shizuku or Accessibility. Power key, incoming calls, or 5 rapid taps always restore the display safely. You can also add the 'Extinguish' Quick Settings tile."
    override val featIslandGlowTitle = "Island Styling & Effects"
    override val featIslandGlowDesc = "Edge Glow (11 styles), Dynamic Island Aura (13 effects), Progress Ring styles & Custom Expanded Background."
    override val featIslandGlowLsposedHint = "Requires LSPosed • Scopes: com.android.systemui & com.vivo.systemuiplugin"
    override val islandGlowStyleSection = "Border Edge Glow"
    override val islandGlowStyleBreathing = "Breathing"
    override val islandGlowStyleFlowing = "Flowing"
    override val islandGlowStyleStatic = "Static"
    override val islandGlowColorModeTitle = "Color Source"
    override val islandGlowColorAuto = "Auto"
    override val islandGlowColorCustom = "Custom"
    override val islandGlowWidthTitle = "Border Thickness"
    override val islandGlowIntensityTitle = "Glow Intensity"
    override val islandGlowSpeedTitle = "Animation Speed"
    override val islandGlowNote = "Hardware-accelerated drawing around DynamicCapsuleContainer on both OriginOS 5 & 6 (capped at 30fps), tracking every spring morph frame and idling at 0% CPU when hidden."
    override val islandEdgeStyleOff = "Off"
    override val islandEdgeStyleRainbow = "Rainbow"
    override val islandEdgeStyleComet = "Comet"
    override val islandEdgeStyleNeon = "Neon Cyber"
    override val islandEdgeStylePulse = "Pulse Aura"
    override val islandEdgeStyleAurora = "Golden Aurora"
    override val islandEdgeStyleMusicBeat = "Music Beat"
    override val islandEdgeStyleDualComets = "Twin Comets"
    override val islandEdgeStylePrismCrystal = "Prism Crystal"
    override val islandEdgeStyleGyroGlass = "Gyro Glass (OS 7)"
    override val islandSysBatteryOs7Section = "Battery Island & Low-Battery Alert (OS 7)"
    override val islandSysBatteryStyleTitle = "Island Battery Icon Style"
    override val islandSysBatteryStyleDesc = "Choose an OriginOS 7 battery icon style for charging and low-battery Island capsules"
    override val islandSysBatteryStyleCircle = "Circle"
    override val islandSysBatteryStyleHor = "Horizontal"
    override val islandSysBatteryStyleVer = "Vertical"
    override val islandSysBatteryPreviewBtn = "Preview on Island"
    override val islandSysLowBatTitle = "Custom Low-Battery Island Alert"
    override val islandSysLowBatDesc = "Automatically show a low-battery reminder on the Island when battery drops below your threshold"
    override val islandSysLowBatLevelTitle = "Low-Battery Alert Threshold"
    override val islandContentSwitchAnimTitle = "Smooth Text & Icon Morph (OS 7)"
    override val islandContentSwitchAnimDesc = "OriginOS 7-style smooth slide and pop transition whenever Island text, song title, or icon updates"
    override val islandTimerStyleTitle = "Island Timer Style"
    override val islandTimerStyleDesc = "Smooth animates changed digits with an odometer roll; Classic keeps the old instant tick."
    override val islandTimerStyleSmooth = "Smooth"
    override val islandTimerStyleClassic = "Classic (Old)"
    override val featKeyguardElasticTitle = "Elastic PIN & Pattern Keypad (OS 7)"
    override val featKeyguardElasticDesc = "OriginOS 7-style tactile spring key press and layered bouncer appear animations for Lockscreen PIN & Pattern"
    override val featKeyguardElasticLsposedHint = "Enable System UI scope in LSPosed to activate Lockscreen elastic animations."
    override val keyguardElasticConfigSection = "Lockscreen Elastic Physics"
    override val keyguardElasticKeyPressTitle = "Tactile Spring Key Press"
    override val keyguardElasticKeyPressDesc = "Subtle press-down compression and elastic spring rebound on PIN keys and Pattern pad"
    override val keyguardElasticAppearTitle = "Layered Bouncer Appear"
    override val keyguardElasticAppearDesc = "Staggered row spring-in for PIN keypad and elastic zoom-in for Pattern grid when opening the bouncer"
    override val keyguardElasticStrengthTitle = "Bounce Strength"
    override val keyguardElasticNote = "Fully compatible with OriginOS 5, 6 & 7 and Random PIN Keypad. On native OriginOS 7, layered appear defers to the system bouncer animator automatically."
    override val islandGlowExpandedTitle = "Keep Edge Glow When Expanded"
    override val islandGlowExpandedDesc = "Continue drawing border glow around expanded island cards."
    override val islandSpotSection = "Dynamic Island Aura"
    override val islandSpotAurora = "Aurora"
    override val islandSpotSunset = "Sunset Haze"
    override val islandSpotNebula = "Deep Space"
    override val islandSpotOpal = "Moonlight Opal"
    override val islandSpotMusicGlow = "Album Glow"
    override val islandSpotPrismMist = "Prism Mist"
    override val islandSpotLiquidWave = "Neon Wave"
    override val islandSpotMusicWave = "Music Wave"
    override val islandSpotStardust = "Stardust"
    override val islandSpotLaserBeam = "Laser Beam"
    override val islandSpotAuroraCurtains = "Aurora Curtains"
    override val islandSpotHoloPrism = "Holo Prism"
    override val islandSpotSolarFlare = "Solar Plasma"
    override val islandSpotSizeTitle = "Aura Size"
    override val islandSizeCompact = "Compact"
    override val islandSizeMedium = "Medium"
    override val islandSizeLarge = "Large"
    override val islandSpotSpeedTitle = "Aura Speed"
    override val islandSpeedSlow = "Slow"
    override val islandSpeedNormal = "Normal"
    override val islandSpeedFast = "Fast"
    override val islandSpotAlphaTitle = "Aura Opacity"
    override val islandSpotOnlyMusicTitle = "Only During Music"
    override val islandSpotOnlyMusicDesc = "Show interior aura only while media playback is active."
    override val islandSpotExpandedTitle = "Keep Aura When Expanded"
    override val islandSpotExpandedDesc = "Keep interior aura active inside expanded island cards."
    override val islandRingSection = "Progress Ring Customization"
    override val islandRingDefault = "Default"
    override val islandRingThicknessTitle = "Ring Thickness"
    override val islandRingThin = "Thin"
    override val islandRingNormal = "Normal"
    override val islandRingThick = "Thick"
    override val islandBgSection = "Expanded Island Background"
    override val islandBgEnableTitle = "Enable Custom Background"
    override val islandBgEnableDesc = "Display a custom photo behind expanded island cards (music player, live cards)."
    override val islandBgNoImage = "No image selected yet"
    override val islandBgPickBtn = "Select Image"
    override val islandBgResetBtn = "Reset"
    override val islandBgAlphaTitle = "Image Opacity"
    override val islandBgSavedToast = "Island background saved"
    override val islandBgResetToast = "Island background reset"
    override val featIslandLockTitle = "Lock in the island"
    override val featIslandLockDesc = "Shows a lock in the island on the lock screen with a face-scan ring, failure shake and unlock animation; hides vivo's face icon and tips. Changes apply live without restarting SystemUI."
    override val featIslandLockLsposedHint = "Requires LSPosed • Scopes: com.android.systemui and com.vivo.systemuiplugin"
    override val featYandexMapsIslandTitle = "Yandex Maps on Island"
    override val featYandexMapsIslandDesc = "Shows Yandex Maps and Navigator hints in Origin Island while the app is minimized: maneuver, distance, ETA, lanes and traffic lights. Background navigation must be enabled in Yandex Maps."
    override val featYandexMapsIslandLsposedHint = "Requires LSPosed • Scopes: com.android.systemui & com.vivo.systemuiplugin"
    override val featIslandSysEventsTitle = "Island System Events"
    override val featIslandSysEventsDesc = "Show Atomic Island capsules for Charging / FlashCharge, Bluetooth TWS battery, Flashlight (1-tap off), and Mic / Camera privacy."
    override val featIslandSysEventsLsposedHint = "Requires LSPosed • Scopes: com.android.systemui & com.vivo.systemuiplugin"
    override val islandSysEventsSection = "System Event Capsules"
    override val islandSysChargingTitle = "Charging & FlashCharge"
    override val islandSysChargingDesc = "Show battery percentage ring and fast/wireless charging status on plug-in."
    override val islandSysBluetoothTitle = "Bluetooth & Earphones"
    override val islandSysBluetoothDesc = "Show device name and TWS battery percentage popup on connect."
    override val islandSysFlashlightTitle = "Flashlight (1-Tap Off)"
    override val islandSysFlashlightDesc = "Keep flashlight indicator on island; tap the capsule to turn off immediately."
    override val islandSysPrivacyTitle = "Privacy Indicator (Mic / Camera)"
    override val islandSysPrivacyDesc = "Show live island badge whenever an app accesses Microphone or Camera."
    override val islandSysEventsNote = "Works on both OriginOS 5 & 6. When Flashlight is active, simply tap the Island pill to switch it off without pulling down Quick Settings."
    override val featIslandAodMusicTitle = "AOD Third-Party Music Cover"
    override val featIslandAodMusicDesc = "Display album artwork, track title, and artist for third-party players (Spotify, YouTube Music, etc.) on Always-On Display."
    override val featIslandAodMusicLsposedHint = "Requires LSPosed • Scope: com.vivo.nightpearl + com.android.systemui + com.vivo.sps / com.vivo.musicwidgetmix (Always-On Display)"
    override val islandMusicLockscreenTitle = "Third-Party Music on Lockscreen"
    override val islandMusicLockscreenDesc = "Allow third-party music players to show lockscreen media controls."
    override val islandMusicBlacklistTitle = "Music App Blacklist"
    override val islandMusicBlacklistDesc = "Exclude apps from appearing on the Music Island"
    override val islandDownloadsTitle = "Downloads Progress"
    override val islandDownloadsDesc = "Show live progress ring for browsers, Google Play, Telegram & download managers."
    override val islandDownloadPercentOutsideTitle = "Percentage Outside Ring"
    override val islandDownloadPercentOutsideDesc = "Draw crisp percentage text next to the circular download ring."
    override val islandDownloadExitAnimTitle = "Return-to-Island Exit Animation"
    override val islandDownloadExitAnimDesc = "Collapse downloading apps smoothly into the Island when swiping home (requires Launcher scope)."
    override val islandDownloadBlacklistTitle = "Download Blacklist"
    override val islandDownloadBlacklistDesc = "Ignore download notifications from selected apps"
    override val islandExpandAllTitle = "Expand Island Card for All Apps"
    override val islandExpandAllDesc = "Tap the Island pill to expand a full card with details & action buttons instead of opening the app directly (1-tap OTP still copies immediately)"
    override val islandExpandAppsTitle = "Expandable Island Card Apps"
    override val islandExpandAppsDesc = "Choose specific apps whose Island pill expands into a large card on tap (Stopwatch/Timer always supports expanding)"
    override val islandSystemAppsTitle = "System App Notifications"
    override val islandSystemAppsDesc = "Allow notifications from user-facing system apps (Messages, Screen Recorder, Sound Recorder, Calendar, Settings...); background daemon spam stays filtered"
    override val islandRecordingTitle = "Screen & Voice Recording"
    override val islandRecordingDesc = "Show a live recording timer on the Island with an expandable card for Pause / Stop controls"
    override val islandTimersTitle = "Timers & Stopwatch"
    override val islandTimersDesc = "Show live countdown and stopwatch indicators on the Island."
    override val islandCallsTitle = "Phone & VoIP Calls"
    override val islandCallsDesc = "Show call waveform for Telegram, WhatsApp, Zalo, Messenger, Discord & dialer."
    override val islandTaxiTitle = "Taxi & Food Delivery"
    override val islandTaxiDesc = "Track ride-hailing & food deliveries on the Island (Grab, Be, Xanh SM, ShopeeFood, Gojek, Uber, Yandex...)."
    override val featLyricStripTitle = "Synced Lyrics (Island & Player)"
    override val featLyricStripDesc = "Shows synced karaoke lyrics below Atomic Island and inside Origin Player for any MediaSession player. Uses local .mlrc/.lrc first, then LRCLIB."
    override val featLyricStripLsposedHint = "Requires LSPosed • Scopes: com.android.systemui & com.vivo.musicwidgetmix"
    override val lyricModeSection = "Display Locations"
    override val lyricShowStripTitle = "Karaoke Strip Below Island"
    override val lyricShowStripDesc = "Floating frosted glass pill below Atomic Island with word-by-word highlight when .mlrc timings exist (requires com.android.systemui)."
    override val lyricStripOptionsSection = "Lyrics Strip Options"
    override val lyricStripOnlineTitle = "Auto-Fetch Synced LRC (LRCLIB)"
    override val lyricStripOnlineDesc = "Automatically fetches and caches time-synced lyrics from LRCLIB when no local .mlrc/.lrc file matches."
    override val lyricStripDualLineTitle = "Dual-Line Mode (Next Line Preview)"
    override val lyricStripDualLineDesc = "Shows a subtle preview of the upcoming lyric line beneath the active karaoke line."
    override val lyricStripHideLandTitle = "Auto-Hide in Landscape"
    override val lyricStripHideLandDesc = "Automatically hides the lyrics pill during fullscreen videos or landscape games."
    override val lyricStripOpacityTitle = "Glass Background Opacity"
    override val lyricStripFontTitle = "Lyrics Font Size"
    override val lyricStripOffsetYTitle = "Offset Below Island"
    override val lyricStripSyncOffsetTitle = "Sync Offset (ms)"
    override val lyricStripNote = "Shares local .mlrc/.lrc lookup (Music, Download, Documents) and LRCLIB across both the Island Karaoke Strip and Origin Player. Word-by-word highlight activates when per-word timings are present."
    override val featPlayerLyricsTitle = "Lyrics in Origin Player"
    override val featPlayerLyricsDesc = "Shows synced lyrics inside Origin Player for any standard MediaSession music app (requires com.vivo.musicwidgetmix; applies from next track)."
    override val featPlayerLyricsLsposedHint = "Requires LSPosed • Scope: com.vivo.musicwidgetmix"
    override val playerLyricsOptionsSection = "Origin Player Options"
    override val playerLyricsFontTitle = "Origin Player Lyrics Font Size"
    override val playerLyricsFontDefaultLabel = "Default"
    override val featHideRotationSuggestionTitle = "Hide Rotate Suggestion Button"
    override val featHideRotationSuggestionDesc = "Hides the floating rotate-screen suggestion icon that pops up in the corner when tilting the phone with Auto-Rotate off (works on both gesture and 3-button nav, applies immediately)."
    override val featHideRotationSuggestionLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val featHideDeviceAdminsTitle = "Hide Active Device Admins (Per-App)"
    override val featHideDeviceAdminsDesc = "Reports no active Device Admins or Profile/Device Owner to selected apps (including hiding Shelter Work Profile owner)."
    override val featHideDeviceAdminsLsposedHint = "Requires LSPosed • Scope: System Framework (system)"
    override val hideDeviceAdminsEditorTitle = "Hide Device Admins"
    override val hideDeviceAdminsAppsSection = "Target Apps"
    override val hideDeviceAdminsAppsTitle = "Select apps to hide from"
    override val hideDeviceAdminsAppsDesc = "Selected apps will see an empty active Device Admin & Profile/Device Owner list."
    override val hideDeviceAdminsNote = "Hooks DevicePolicyManagerService directly in system_server so target apps do not need to be added to LSPosed scope, without affecting Settings or Shelter (applies immediately on OriginOS 5 & 6)."
    override val featLauncherGenieTitle = "Genie App Animation (Liquid Warp)"
    override val featLauncherGenieDesc = "Enables hardware GPU Genie warp animation when opening and closing desktop apps on OriginOS 5 & 6."
    override val featLauncherGenieLsposedHint = "Requires LSPosed • Scope: OriginOS Launcher (com.bbk.launcher2)"
    override val genieStyleSection = "Animation Style & Triggers"
    override val genieStyleTitle = "Deform Curve Style"
    override val genieStyleAuto = "Auto (Pinch Toward Icon)"
    override val genieStyleBottom = "Bottom Pinch (macOS Genie \\_/)"
    override val genieStyleTop = "Top Pinch (/‾\\)"
    override val genieStyleSfLiquid = "OriginOS 6 Liquid Mesh"
    override val genieOnOpenTitle = "Apply on App Open"
    override val genieOnOpenDesc = "Unfold app windows with liquid Genie warp from the icon."
    override val genieOnCloseTitle = "Apply on App Close"
    override val genieOnCloseDesc = "Suck app windows smoothly into the icon when returning home."
    override val genieKeepBlurTitle = "Keep Dynamic Motion Blur"
    override val genieKeepBlurDesc = "Combine SurfaceFlinger deform mesh with live transition blur."
    override val genieTuningSection = "Physics Tuning"
    override val geniePreviewSection = "Live Preview"
    override val geniePreviewTapHint = "Tap preview to replay • updates live with all 5 sliders"
    override val geniePresetsSection = "Quick Presets"
    override val geniePresetGentle = "Gentle"
    override val geniePresetStandard = "Standard"
    override val geniePresetSnappy = "Snappy"
    override val geniePresetExpressive = "Bold"
    override val genieIntensityTitle = "Bend / Trapezoid Intensity"
    override val genieStretchTitle = "Flight Stretch"
    override val genieThrowHeightTitle = "Swipe-Up Throw Height"
    override val genieCornerRadiusTitle = "Corner Radius"
    override val genieStiffnessTitle = "Spring Speed / Stiffness"
    override val genieForceStopLauncher = "Force Stop OriginOS Launcher (com.bbk.launcher2)"
    override val genieNote = "Uses hardware SurfaceFlinger projective Genie rendering on OriginOS 5 & 6 at full 120fps with dynamic R8 discovery. Changes apply immediately; if you just granted Launcher scope, tap Force Stop Launcher once."
    override val featCorePatchTitle = "Package Signature Patch (CorePatch)"
    override val featCorePatchDesc = "Bypass APK signature verification, downgrade restrictions, digest mismatch, minSdk, and Play Protect verifier on OriginOS 5 & 6."
    override val featCorePatchLsposedHint = "Requires System Framework (system) scope in LSPosed. Changes apply immediately."
    override val cpSignatureSection = "Signature & Downgrade Bypasses"
    override val cpDowngradeTitle = "Bypass App Downgrade"
    override val cpDowngradeDesc = "Allow installing an older version over a newer installed version."
    override val cpVerificationTitle = "Bypass APK Signature Verification"
    override val cpVerificationDesc = "Allow installing APKs with modified contents or invalid signatures."
    override val cpDigestTitle = "Bypass Different Signature Reinstall"
    override val cpDigestDesc = "Allow installing over an existing app signed with a different key."
    override val cpExactSigTitle = "Bypass Split APK Exact Signature Match"
    override val cpExactSigDesc = "Allow base and split APKs to use mismatched signatures."
    override val cpUsePrevSigTitle = "Use Previous Installed Signatures (Caution)"
    override val cpUsePrevSigDesc = "Adopt the existing app's signing certificates during replacement. Enable only when needed."
    override val cpSharedUserTitle = "Bypass Shared User Verification"
    override val cpSharedUserDesc = "Allow packages sharing a sharedUserId to use different signing certificates."
    override val cpInstallChecksSection = "Installation & Runtime Restrictions"
    override val cpMinSdkTitle = "Bypass Minimum SDK Version Check"
    override val cpMinSdkDesc = "Allow installing APKs whose minSdkVersion exceeds the current Android API level."
    override val cpArscAlignTitle = "Bypass resources.arsc Alignment Check"
    override val cpArscAlignDesc = "Allow APKs with compressed or non-4-byte-aligned resources.arsc."
    override val cpDisableVerifierTitle = "Disable Package Verification Agent"
    override val cpDisableVerifierDesc = "Skip Google Play Protect / system verifier scans during APK installation."
    override val cpDisableDevVerifTitle = "Disable Developer Verification (Android 16+)"
    override val cpDisableDevVerifDesc = "Skip developer identity verification on newer Android 16+ builds."
    override val cpDevVerifierAppTitle = "Disable Android Developer Verifier App (Root)"
    override val cpDevVerifierAppChecking = "Checking com.google.android.verifier..."
    override val cpDevVerifierAppNotInstalled = "Not installed — com.google.android.verifier not detected on this device."
    override val cpDevVerifierAppDisabledDesc = "Disabled for all users (%s) — hides the Developer Options entry and stops background checks."
    override val cpDevVerifierAppEnabledDesc = "Active on %s — toggle on to disable com.google.android.verifier across all users (requires Root)."
    override val cpDevVerifierAppRootRequired = "Root permission is required to disable or re-enable com.google.android.verifier."
    override val cpDevVerifierAppUpdating = "Updating com.google.android.verifier state..."
    override val cpHiddenApiSysAppTitle = "Allow Hidden APIs for Modified System Apps"
    override val cpHiddenApiSysAppDesc = "Prevent hidden-API crashes on system apps whose platform signature changed."
    override val cpDisableAdbRestrictTitle = "Disable OriginOS ADB Install Restrictions"
    override val cpDisableAdbRestrictDesc = "Skip Vivo's ADB install and uninstall verification prompts."
    override val cpBypassBlocklistTitle = "Bypass OriginOS Installation Blocklist"
    override val cpBypassBlocklistDesc = "Bypass Vivo's local/cloud install blacklists and CoreAppsGuard restrictions (-201/-903/-904/-909/-910)."
    override val cpNote = "Clean-room AOSP PackageManager patch for OriginOS 5 & 6 (system scope). Disable any standalone CorePatch module in LSPosed to avoid duplicate hooks. Toggles take effect immediately without rebooting."
    override val featInstallerLockerTitle = "Installer Locker"
    override val featInstallerLockerDesc = "Lock APK installation, Session installs (CONFIRM_INSTALL), and optional uninstall requests to your preferred installer."
    override val featInstallerLockerLsposedHint = "Requires System Framework (system) scope in LSPosed. Works system-wide without selecting individual apps."
    override val ilTargetSection = "Target Installer (Tap to Select • Long-Press to Force Component)"
    override val ilSystemDefaultTitle = "System Default"
    override val ilSystemDefaultDesc = "Use the system default installer"
    override val ilNoInstallersFound = "No APK installer apps detected on this device."
    override val ilOptionsSection = "Redirect Options"
    override val ilInterceptSessionTitle = "Intercept Session Installs (CONFIRM_INSTALL)"
    override val ilInterceptSessionDesc = "Redirect modern PackageInstaller.Session confirmation dialogs (split APKs / app stores)."
    override val ilInterceptUninstallTitle = "Redirect Uninstall Requests"
    override val ilInterceptUninstallDesc = "Forward ACTION_DELETE and ACTION_UNINSTALL_PACKAGE requests to the locked installer."
    override val ilForceComponentTitle = "Force Explicit Activity Component"
    override val ilForceComponentDesc = "Specify the installer's Activity class directly to bypass apps that hardcode the system installer."
    override val ilFixUriPermTitle = "Auto-Grant URI Read Permission (Android 14–16)"
    override val ilFixUriPermDesc = "Add FLAG_GRANT_READ_URI_PERMISSION when redirecting APK URIs to prevent path permission errors."
    override val ilNote = "Clean-room system_server installer router for OriginOS 5 & 6. Automatically falls back to the stock installer if the selected app is uninstalled or doesn't handle an action. Disable standalone InxLocker in LSPosed to avoid conflicts."
    override val featCustomFpIconTitle = "Custom Fingerprint Icon (Lockscreen, AOD & Apps)"
    override val featCustomFpIconDesc = "Replace the lockscreen, AOD, and in-app BiometricPrompt fingerprint icon with any custom PNG/JPG/WebP image, animated GIF, or vector preset with smart background removal, shape masks, border, outer glow, and separate AOD controls."
    override val featCustomFpIconLsposedHint = "Requires LSPosed • Scope: FingerprintUI (com.vivo.fingerprintui) + System UI (for in-app BiometricPrompt)"
    override val fpIconEditorTitle = "Custom Fingerprint Icon"
    override val fpIconPreviewLock = "Lockscreen"
    override val fpIconPreviewAod = "AOD"
    override val fpIconPreviewAodStockHint = "Stock system icon on AOD"
    override val fpIconStatusSection = "Module & Scope Status"
    override val fpIconScopeNote = "Enable this feature and tick FingerprintUI (com.vivo.fingerprintui) in LSPosed Scope. Tap Force Stop once after granting scope for the first time; subsequent edits apply live."
    override val fpIconForceStopBtn = "Force Stop FingerprintUI (com.vivo.fingerprintui)"
    override val fpIconSourceSection = "Image Source & Presets"
    override val fpIconPickMediaBtn = "Pick Image / GIF from Gallery"
    override val fpIconPresetCyber = "Cyber Ring"
    override val fpIconPresetBio = "Bio Core"
    override val fpIconPresetOrb = "Energy Orb"
    override val fpIconPresetStar = "Star Halo"
    override val fpIconPresetHeart = "Heart Glow"
    override val fpIconPresetHex = "Hex Shield"
    override val fpIconDisplaySection = "Size, Position & Opacity"
    override val fpIconSizeLabel = "Icon Size"
    override val fpIconLockAlphaLabel = "Lockscreen Opacity"
    override val fpIconPosXLabel = "Horizontal Position Offset"
    override val fpIconPosYLabel = "Vertical Position Offset"
    override val fpIconResetPosBtn = "Reset Position Offset"
    override val fpIconSuppressEntranceTitle = "Block Stock Entrance Animation"
    override val fpIconSuppressEntranceDesc = "Prevents stock theme entrance frames from overwriting your custom icon (keeps touch press animation intact)."
    override val fpIconEditSection = "Shape, Background Removal & Transform"
    override val fpIconShapeLabel = "Clip Shape"
    override val fpIconShapeOriginal = "Original"
    override val fpIconShapeCircle = "Circle"
    override val fpIconShapeSquircle = "Squircle"
    override val fpIconShapeHexagon = "Hexagon"
    override val fpIconShapeDiamond = "Diamond"
    override val fpIconRotationLabel = "Rotation Angle"
    override val fpIconFlipHBtn = "Flip Horizontal"
    override val fpIconEffectsSection = "Border, Outer Glow & Backdrop"
    override val fpIconBorderTitle = "Icon Border"
    override val fpIconBorderDesc = "Draw a crisp border ring matching the selected clip shape."
    override val fpIconBorderWidthLabel = "Border Thickness"
    override val fpIconGlowTitle = "Outer Glow Halo"
    override val fpIconGlowDesc = "Add a soft radiant glow around the fingerprint icon."
    override val fpIconGlowIntensityLabel = "Glow Intensity"
    override val fpIconBackdropTitle = "Dark Glass Backdrop"
    override val fpIconBackdropDesc = "Add a translucent dark backing so the icon stands out on bright wallpapers."
    override val fpIconBackdropAlphaLabel = "Backdrop Darkness"
    override val fpIconAodSection = "Always-On Display (AOD)"
    override val fpIconAodModeLabel = "AOD Appearance"
    override val fpIconAodDimmed = "Dimmed Color"
    override val fpIconAodGrayscale = "Monochrome / Gray"
    override val fpIconAodSame = "Same as Lockscreen"
    override val fpIconAodStock = "Keep Stock Icon"
    override val fpIconAodAlphaLabel = "AOD Brightness"
    override val fpIconAodTintTitle = "Custom AOD Tint Color"
    override val fpIconAodTintDesc = "Apply a dedicated monochrome tint on AOD to match your clock or save OLED wear."
    override val fpIconBiometricSection = "In-App Biometric Verification"
    override val fpIconBiometricTitle = "Apply to BiometricPrompt Dialogs"
    override val fpIconBiometricDesc = "Also replace the fingerprint icon in app verification dialogs (Bitwarden, banking apps, passkeys, etc.). Requires System UI scope."
    override val fpIconNote = "Hooks com.vivo.fingerprintui Vulkan rendering (Lockscreen & AOD) and com.android.systemui BaseFpAnimActionView (in-app BiometricPrompt) using R8-safe reflection for OriginOS 5, 6 & 7. Does not affect ultrasonic or optical fingerprint unlocking; GIF animation automatically pauses when closed or screen turns off."
}

val LocalAppStrings = staticCompositionLocalOf<AppStrings> { VietnameseStrings }
