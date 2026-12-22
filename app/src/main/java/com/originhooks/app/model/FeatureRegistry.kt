package com.originhooks.app.model

/**
 * Central feature registry.
 * To add a new hookable feature later:
 * 1. Add a HookFeature entry here (set hasSettings = true if it has a custom config screen).
 * 2. Implement a handler in xposed/handlers/ and dispatch it in OriginHooksModule.
 * 3. Add its targetPackage ("system" or package name) to resources/META-INF/xposed/scope.list.
 */
object FeatureRegistry {
    const val FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES = "smartshot_keep_show_touches"
    const val FEATURE_TOUCHDOT_CUSTOM_POINTER = "touchdot_custom_pointer"
    const val FEATURE_DISABLE_BG_NET_RESTRICT = "disable_bg_net_restrict"
    const val FEATURE_UNLOCK_CN_GMS = "unlock_cn_gms"
    const val FEATURE_BLOCK_VIVO_OTA = "block_vivo_ota"
    const val FEATURE_SYSTEMUI_AI_TO_HISTORY = "systemui_ai_to_history"
    const val FEATURE_SYSTEMUI_WIFI_FLOW = "systemui_wifi_flow"
    const val FEATURE_HIDE_DEV_MODE_NOTIF = "hide_dev_mode_notif"
    const val FEATURE_CIRCLE_TO_SEARCH = "circle_to_search"
    const val FEATURE_FCM_FIX = "fcm_fix"
    const val FEATURE_CLIPBOARD_OVERLAY = "clipboard_overlay"
    const val FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER = "unlock_third_party_launcher"
    const val FEATURE_BLOCK_DOMESTIC_PROMPTS = "block_domestic_prompts"
    const val FEATURE_COMPACT_CALL_BANNER = "compact_call_banner"
    const val FEATURE_ATOM_WORKBENCH = "atom_workbench"
    const val FEATURE_DISABLE_FLAG_SECURE = "disable_flag_secure"
    const val FEATURE_BLOCK_SILENT_REBOOT = "block_silent_reboot"
    const val FEATURE_MULTI_FREEFORM = "multi_freeform"
    const val FEATURE_VIVO_PRIVACY_CONTROL = "vivo_privacy_control"
    const val FEATURE_PER_APP_HEADSUP_BLOCK = "per_app_headsup_block"
    const val FEATURE_STRONGAUTH_TIMEOUT = "strongauth_timeout"
    const val FEATURE_FORCE_FREEFORM_ALL = "force_freeform_all"
    const val FEATURE_RECENTS_STEALTH = "recents_stealth"
    const val FEATURE_ISLAND_ALL_APPS = "island_all_apps"
    const val FEATURE_UNIVERSAL_BADGE = "universal_badge"
    const val FEATURE_CHAT_BUBBLES = "chat_bubbles"
    const val FEATURE_MULTI_AUDIO_FOCUS = "multi_audio_focus"
    const val FEATURE_KEEP_LOCKSCREEN_NOTIF = "keep_lockscreen_notif"
    const val FEATURE_CUSTOM_STATUS_BAR = "custom_status_bar"
    const val FEATURE_FLASH_NOTIF = "flash_notification"
    const val FEATURE_ROG_REALTIME_HUD = "rog_realtime_hud"
    const val FEATURE_AUTO_BYPASS_CHARGE = "auto_bypass_charge"
    const val FEATURE_KEEP_ACCESSIBILITY = "keep_accessibility"
    const val FEATURE_DISABLE_HDR_BOOST = "disable_hdr_boost"
    const val FEATURE_RANDOM_PIN_PAD = "random_pin_pad"
    const val FEATURE_STATUS_BAR_DOUBLE_TAP = "status_bar_double_tap"
    const val FEATURE_CLEAN_PACKAGE_INSTALLER = "clean_package_installer"

    const val PKG_VIVO_SMARTSHOT = "com.vivo.smartshot"
    const val PKG_SYSTEM = "system"
    const val PKG_BBK_UPDATER = "com.bbk.updater"
    const val PKG_VIVO_DAEMON = "com.vivo.daemonService"
    const val PKG_SYSTEMUI = "com.android.systemui"
    const val PKG_VIVO_UPSLIDE = "com.vivo.upslide"
    const val PKG_GOOGLE_APP = "com.google.android.googlequicksearchbox"
    const val PKG_GMS = "com.google.android.gms"
    const val PKG_BBK_LAUNCHER = "com.bbk.launcher2"
    const val PKG_AOSP_LAUNCHER = "com.android.launcher3"
    const val PKG_VIVO_RECENTS = "com.vivo.recents"
    const val PKG_VIVO_SYSTEMUI_PLUGIN = "com.vivo.systemuiplugin"
    const val PKG_SETTINGS = "com.android.settings"
    const val PKG_VIVO_SPS = "com.vivo.sps"
    const val PKG_VIVO_MUSIC_WIDGET = "com.vivo.musicwidgetmix"
    const val PKG_VIVO_GAMECUBE = "com.vivo.gamecube"
    const val PKG_PACKAGE_INSTALLER = "com.android.packageinstaller"

    val features: List<HookFeature> = listOf(
        HookFeature(
            id = FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_VIVO_SMARTSHOT,
            targetAppLabel = "S-capture",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featSmartShotTitle },
            descriptionProvider = { it.featSmartShotDesc },
            lsposedInstructionProvider = { it.featSmartShotLsposedHint },
        ),
        HookFeature(
            id = FEATURE_TOUCHDOT_CUSTOM_POINTER,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featTouchDotTitle },
            descriptionProvider = { it.featTouchDotDesc },
            lsposedInstructionProvider = { it.featTouchDotLsposedHint },
        ),
        HookFeature(
            id = FEATURE_DISABLE_BG_NET_RESTRICT,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featBgNetTitle },
            descriptionProvider = { it.featBgNetDesc },
            lsposedInstructionProvider = { it.featBgNetLsposedHint },
        ),
        HookFeature(
            id = FEATURE_UNLOCK_CN_GMS,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featCnGmsTitle },
            descriptionProvider = { it.featCnGmsDesc },
            lsposedInstructionProvider = { it.featCnGmsLsposedHint },
        ),
        HookFeature(
            id = FEATURE_BLOCK_VIVO_OTA,
            category = FeatureCategory.CN_RESTRICTIONS,
            targetPackage = PKG_BBK_UPDATER,
            targetAppLabel = "System Update",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featBlockOtaTitle },
            descriptionProvider = { it.featBlockOtaDesc },
            lsposedInstructionProvider = { it.featBlockOtaLsposedHint },
        ),
        HookFeature(
            id = FEATURE_SYSTEMUI_AI_TO_HISTORY,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featAiHistoryTitle },
            descriptionProvider = { it.featAiHistoryDesc },
            lsposedInstructionProvider = { it.featAiHistoryLsposedHint },
        ),
        HookFeature(
            id = FEATURE_SYSTEMUI_WIFI_FLOW,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featWifiFlowTitle },
            descriptionProvider = { it.featWifiFlowDesc },
            lsposedInstructionProvider = { it.featWifiFlowLsposedHint },
        ),
        HookFeature(
            id = FEATURE_HIDE_DEV_MODE_NOTIF,
            category = FeatureCategory.CN_RESTRICTIONS,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featDevNotifTitle },
            descriptionProvider = { it.featDevNotifDesc },
            lsposedInstructionProvider = { it.featDevNotifLsposedHint },
        ),
        HookFeature(
            id = FEATURE_CIRCLE_TO_SEARCH,
            category = FeatureCategory.GESTURES_AI,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featCtsTitle },
            descriptionProvider = { it.featCtsDesc },
            lsposedInstructionProvider = { it.featCtsLsposedHint },
        ),
        HookFeature(
            id = FEATURE_FCM_FIX,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featFcmTitle },
            descriptionProvider = { it.featFcmDesc },
            lsposedInstructionProvider = { it.featFcmLsposedHint },
        ),
        HookFeature(
            id = FEATURE_CLIPBOARD_OVERLAY,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featClipTitle },
            descriptionProvider = { it.featClipDesc },
            lsposedInstructionProvider = { it.featClipLsposedHint },
        ),
        HookFeature(
            id = FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER,
            category = FeatureCategory.CN_RESTRICTIONS,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featLauncherTitle },
            descriptionProvider = { it.featLauncherDesc },
            lsposedInstructionProvider = { it.featLauncherLsposedHint },
        ),
        HookFeature(
            id = FEATURE_BLOCK_DOMESTIC_PROMPTS,
            category = FeatureCategory.CN_RESTRICTIONS,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featDomesticTitle },
            descriptionProvider = { it.featDomesticDesc },
            lsposedInstructionProvider = { it.featDomesticLsposedHint },
        ),
        HookFeature(
            id = FEATURE_COMPACT_CALL_BANNER,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featCallBannerTitle },
            descriptionProvider = { it.featCallBannerDesc },
            lsposedInstructionProvider = { it.featCallBannerLsposedHint },
        ),
        HookFeature(
            id = FEATURE_ATOM_WORKBENCH,
            category = FeatureCategory.GESTURES_AI,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featWbTitle },
            descriptionProvider = { it.featWbDesc },
            lsposedInstructionProvider = { it.featWbLsposedHint },
        ),
        HookFeature(
            id = FEATURE_DISABLE_FLAG_SECURE,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featFlagSecureTitle },
            descriptionProvider = { it.featFlagSecureDesc },
            lsposedInstructionProvider = { it.featFlagSecureLsposedHint },
        ),
        HookFeature(
            id = FEATURE_BLOCK_SILENT_REBOOT,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featSilentRebootTitle },
            descriptionProvider = { it.featSilentRebootDesc },
            lsposedInstructionProvider = { it.featSilentRebootLsposedHint },
        ),
        HookFeature(
            id = FEATURE_MULTI_FREEFORM,
            category = FeatureCategory.GESTURES_AI,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featMultiFfTitle },
            descriptionProvider = { it.featMultiFfDesc },
            lsposedInstructionProvider = { it.featMultiFfLsposedHint },
        ),
        HookFeature(
            id = FEATURE_VIVO_PRIVACY_CONTROL,
            category = FeatureCategory.CN_RESTRICTIONS,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featPrivacyTitle },
            descriptionProvider = { it.featPrivacyDesc },
            lsposedInstructionProvider = { it.featPrivacyLsposedHint },
        ),
        HookFeature(
            id = FEATURE_PER_APP_HEADSUP_BLOCK,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featHeadsUpTitle },
            descriptionProvider = { it.featHeadsUpDesc },
            lsposedInstructionProvider = { it.featHeadsUpLsposedHint },
        ),
        HookFeature(
            id = FEATURE_STRONGAUTH_TIMEOUT,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featStrongAuthTitle },
            descriptionProvider = { it.featStrongAuthDesc },
            lsposedInstructionProvider = { it.featStrongAuthLsposedHint },
        ),
        HookFeature(
            id = FEATURE_FORCE_FREEFORM_ALL,
            category = FeatureCategory.GESTURES_AI,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featForceFreeformTitle },
            descriptionProvider = { it.featForceFreeformDesc },
            lsposedInstructionProvider = { it.featForceFreeformLsposedHint },
        ),
        HookFeature(
            id = FEATURE_RECENTS_STEALTH,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featRecentsStealthTitle },
            descriptionProvider = { it.featRecentsStealthDesc },
            lsposedInstructionProvider = { it.featRecentsStealthLsposedHint },
        ),
        HookFeature(
            id = FEATURE_ISLAND_ALL_APPS,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            badge = FeatureBadge.FIX,
            titleProvider = { it.featIslandAllAppsTitle },
            descriptionProvider = { it.featIslandAllAppsDesc },
            lsposedInstructionProvider = { it.featIslandAllAppsLsposedHint },
        ),
        HookFeature(
            id = FEATURE_UNIVERSAL_BADGE,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featUniversalBadgeTitle },
            descriptionProvider = { it.featUniversalBadgeDesc },
            lsposedInstructionProvider = { it.featUniversalBadgeLsposedHint },
        ),
        HookFeature(
            id = FEATURE_CHAT_BUBBLES,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featChatBubblesTitle },
            descriptionProvider = { it.featChatBubblesDesc },
            lsposedInstructionProvider = { it.featChatBubblesLsposedHint },
        ),
        HookFeature(
            id = FEATURE_MULTI_AUDIO_FOCUS,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featMultiAudioTitle },
            descriptionProvider = { it.featMultiAudioDesc },
            lsposedInstructionProvider = { it.featMultiAudioLsposedHint },
        ),
        HookFeature(
            id = FEATURE_KEEP_LOCKSCREEN_NOTIF,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featKeepLockNotifTitle },
            descriptionProvider = { it.featKeepLockNotifDesc },
            lsposedInstructionProvider = { it.featKeepLockNotifLsposedHint },
        ),
        HookFeature(
            id = FEATURE_CUSTOM_STATUS_BAR,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featCustomSbTitle },
            descriptionProvider = { it.featCustomSbDesc },
            lsposedInstructionProvider = { it.featCustomSbLsposedHint },
        ),
        HookFeature(
            id = FEATURE_FLASH_NOTIF,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featFlashNotifTitle },
            descriptionProvider = { it.featFlashNotifDesc },
            lsposedInstructionProvider = { it.featFlashNotifLsposedHint },
        ),
        HookFeature(
            id = FEATURE_ROG_REALTIME_HUD,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_VIVO_GAMECUBE,
            targetAppLabel = "GameCube",
            requiresLsposed = true,
            hasSettings = true,
            badge = FeatureBadge.FIX,
            defaultEnabled = false,
            titleProvider = { it.featRogHudTitle },
            descriptionProvider = { it.featRogHudDesc },
            lsposedInstructionProvider = { it.featRogHudLsposedHint },
        ),
        HookFeature(
            id = FEATURE_AUTO_BYPASS_CHARGE,
            category = FeatureCategory.CHARGING,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            badge = FeatureBadge.FIX,
            defaultEnabled = false,
            titleProvider = { it.featBypassTitle },
            descriptionProvider = { it.featBypassDesc },
            lsposedInstructionProvider = { it.featBypassLsposedHint },
        ),
        HookFeature(
            id = FEATURE_KEEP_ACCESSIBILITY,
            category = FeatureCategory.SYSTEM_NETWORK,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = true,
            badge = FeatureBadge.FIX,
            defaultEnabled = false,
            titleProvider = { it.featKeepA11yTitle },
            descriptionProvider = { it.featKeepA11yDesc },
            lsposedInstructionProvider = { it.featKeepA11yLsposedHint },
        ),
        HookFeature(
            id = FEATURE_DISABLE_HDR_BOOST,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEM,
            targetAppLabel = "System Framework",
            requiresLsposed = true,
            hasSettings = false,
            defaultEnabled = false,
            titleProvider = { it.featDisableHdrBoostTitle },
            descriptionProvider = { it.featDisableHdrBoostDesc },
            lsposedInstructionProvider = { it.featDisableHdrBoostLsposedHint },
        ),
        HookFeature(
            id = FEATURE_RANDOM_PIN_PAD,
            category = FeatureCategory.UI_STATUSBAR,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            defaultEnabled = false,
            titleProvider = { it.featRandomPinTitle },
            descriptionProvider = { it.featRandomPinDesc },
            lsposedInstructionProvider = { it.featRandomPinLsposedHint },
        ),
        HookFeature(
            id = FEATURE_STATUS_BAR_DOUBLE_TAP,
            category = FeatureCategory.GESTURES_AI,
            targetPackage = PKG_SYSTEMUI,
            targetAppLabel = "System UI",
            requiresLsposed = true,
            hasSettings = true,
            badge = FeatureBadge.NEW,
            defaultEnabled = false,
            titleProvider = { it.featSbDtTitle },
            descriptionProvider = { it.featSbDtDesc },
            lsposedInstructionProvider = { it.featSbDtLsposedHint },
        ),
        HookFeature(
            id = FEATURE_CLEAN_PACKAGE_INSTALLER,
            category = FeatureCategory.CN_RESTRICTIONS,
            targetPackage = PKG_PACKAGE_INSTALLER,
            targetAppLabel = "Package Installer",
            requiresLsposed = true,
            hasSettings = true,
            badge = FeatureBadge.NEW,
            defaultEnabled = false,
            titleProvider = { it.featPkgInstTitle },
            descriptionProvider = { it.featPkgInstDesc },
            lsposedInstructionProvider = { it.featPkgInstLsposedHint },
        ),
    )

    fun findById(id: String): HookFeature? = features.firstOrNull { it.id == id }
}
