package com.originhooks.app.data

import android.content.Context
import android.content.SharedPreferences
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.HookFeature
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.touchdot.TouchDotStorage
import io.github.libxposed.service.XposedService
import org.json.JSONArray
import org.json.JSONObject

data class BypassScheduleRule(
    val id: String,
    val enabled: Boolean = true,
    val startMinute: Int = 0,
    val endMinute: Int = 6 * 60,
    val targetPercent: Int = 80,
    val resumeDelta: Int = 3,
    val mode: String = HookPreferences.BYPASS_MODE_INPUT_SUSPEND,
    val normalFullAction: String = HookPreferences.NORMAL_FULL_KEEP,
)

object HookPreferences {
    const val REMOTE_PREFS_NAME = "originhooks_prefs"
    const val KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT = "smartshot_auto_enable_on_boot"
    const val KEY_OTA_BLOCK_SPACE_NOTIF = "ota_block_space_notif"
    const val KEY_OTA_BLOCK_DEVICE_NOTIF = "ota_block_device_notif"
    const val KEY_FORCE_STOP_REQUEST = "force_stop_request"
    const val KEY_DIAG_PROBE_REQUEST = "diag_probe_request"
    const val KEY_WIFI_FLOW_SHOW_WIFI = "wifi_flow_show_wifi"
    const val KEY_WIFI_FLOW_SHOW_MOBILE = "wifi_flow_show_mobile"
    const val KEY_WIFI_FLOW_PERIOD_MODE = "wifi_flow_period_mode"
    const val WIFI_FLOW_PERIOD_BOTH = "both"
    const val WIFI_FLOW_PERIOD_TODAY = "today"
    const val KEY_CTS_GESTURE_HOLD = "cts_gesture_hold"
    const val KEY_CTS_CORNER_SWIPE = "cts_corner_swipe"
    const val KEY_CTS_POWER_GEMINI = "cts_power_gemini"
    const val KEY_CTS_LIVE_TRANSLATE = "cts_live_translate"
    const val KEY_CTS_DEVICE_SPOOF = "cts_device_spoof"
    const val KEY_CTS_TRIGGER_DELAY_MS = "cts_trigger_delay_ms"
    const val KEY_CTS_TRIGGER_REQUEST = "cts_trigger_request"
    const val KEY_CTS_OVERLAY_OPACITY = "cts_overlay_opacity"
    const val KEY_CTS_ASSISTANT_RECOVERY = "cts_assistant_recovery"
    const val KEY_FCM_ALLOW_LIST = "fcm_allow_list"
    const val KEY_FCM_VIVO_BYPASS = "fcm_vivo_bypass"
    const val KEY_FCM_UNFREEZE = "fcm_unfreeze"
    const val KEY_FCM_KEEP_NOTIF = "fcm_keep_notif"
    const val KEY_FCM_ALLOW_FORCE_STOP_WAKE = "fcm_allow_force_stop_wake"
    const val KEY_FCM_LOW_BATTERY_STANDBY = "fcm_low_battery_standby"
    const val KEY_FCM_GMS_FIX = "fcm_gms_fix"
    const val KEY_FCM_HEARTBEAT_SEC = "fcm_heartbeat_sec"
    const val KEY_FCM_RECONNECT_SEC = "fcm_reconnect_sec"
    const val KEY_FCM_RECONNECT_REQUEST = "fcm_reconnect_request"
    const val KEY_DOMESTIC_BLOCK_APPSTORE = "domestic_block_appstore"
    const val KEY_DOMESTIC_PREFER_PLAY_STORE = "domestic_prefer_play_store"
    const val KEY_DOMESTIC_SKIP_ADB_VERIFY = "domestic_skip_adb_verify"
    const val KEY_DOMESTIC_SKIP_APP_LIST_WARN = "domestic_skip_app_list_warn"
    const val KEY_CALL_BANNER_ALL_APPS = "call_banner_all_apps"
    const val KEY_WB_SHOW_EXIT_BUTTON = "wb_show_exit_button"
    const val KEY_WB_KEEP_SIDE_APPS_RUNNING = "wb_keep_side_apps_running"
    const val KEY_DISABLE_SECURE_BLOCK_DETECT = "disable_secure_block_detect"
    const val KEY_SILENT_REBOOT_BLOCK_INACTIVITY = "silent_reboot_block_inactivity"
    const val KEY_MULTI_FREEFORM_LIMIT = "multi_freeform_limit"
    const val KEY_MULTI_FREEFORM_PAD_BOUNDS = "multi_freeform_pad_bounds"
    const val KEY_MULTI_FREEFORM_MINI_GRID = "multi_freeform_mini_grid"
    const val KEY_PRIVACY_ACTION_REQUEST = "privacy_action_request"
    const val KEY_PRIVACY_DISABLED_GROUPS = "privacy_disabled_groups"
    const val KEY_STRONGAUTH_DISABLE_TIMEOUT = "strongauth_disable_timeout"
    const val KEY_STRONGAUTH_DAYS = "strongauth_days"
    const val KEY_STRONGAUTH_BIOMETRIC_IDLE = "strongauth_biometric_idle"
    const val KEY_STRONGAUTH_ACK_ACCEPTED = "strongauth_ack_accepted"
    const val KEY_FORCE_FREEFORM_ALL_APPS = "force_freeform_all_apps"
    const val KEY_FORCE_FREEFORM_PACKAGES = "force_freeform_packages"
    const val KEY_RECENTS_STEALTH_HIDE_LIST = "recents_stealth_hide_list"
    const val KEY_RECENTS_STEALTH_PROTECT_KILL = "recents_stealth_protect_kill"
    const val KEY_ISLAND_ALL_MODE = "island_all_mode"
    const val KEY_ISLAND_APP_LIST = "island_app_list"
    const val KEY_ISLAND_DURATION_SEC = "island_duration_sec"
    const val KEY_ISLAND_MUSIC_ENABLED = "island_music_enabled"
    const val KEY_ISLAND_LIVE_EVENTS = "island_live_events"
    const val KEY_ISLAND_OTP_ENABLED = "island_otp_enabled"
    const val KEY_ISLAND_OS7_SPRING = "island_os7_spring"
    const val KEY_ISLAND_SPRING_PRESET = "island_spring_preset"
    const val ISLAND_SPRING_OS7 = "os7"
    const val ISLAND_SPRING_SNAPPY = "snappy"
    const val ISLAND_SPRING_ELASTIC = "elastic"
    const val KEY_BADGE_ALL_APPS = "badge_all_apps"
    const val KEY_BADGE_APP_LIST = "badge_app_list"
    const val KEY_BUBBLE_MODE = "bubble_mode"
    const val KEY_BUBBLE_APP_LIST = "bubble_app_list"
    const val KEY_BUBBLE_NO_AUTO_POPUP = "bubble_no_auto_popup"
    const val KEY_BUBBLE_KEEP_HUN_ICON = "bubble_keep_hun_icon"
    const val KEY_MULTI_AUDIO_ALL_APPS = "multi_audio_all_apps"
    const val KEY_MULTI_AUDIO_APP_LIST = "multi_audio_app_list"
    const val KEY_MULTI_AUDIO_PAUSE_CALL_ALARM = "multi_audio_pause_call_alarm"
    const val KEY_MULTI_AUDIO_NO_DUCK = "multi_audio_no_duck"
    const val KEY_LOCK_NOTIF_FOLD_BUBBLE = "lock_notif_fold_bubble"
    const val KEY_SB_EXTRA_HEIGHT_DP = "sb_extra_height_dp"
    const val KEY_SB_SHOW_SECONDS = "sb_show_seconds"
    const val KEY_SB_CLOCK_SCALE_PCT = "sb_clock_scale_pct"
    const val KEY_SB_RIGHT_ICON_SCALE_PCT = "sb_right_icon_scale_pct"
    const val KEY_SB_LANDSCAPE_ADAPT = "sb_landscape_adapt"
    const val KEY_SB_LANDSCAPE_EXTRA_HEIGHT_DP = "sb_landscape_extra_height_dp"
    const val KEY_SB_BATTERY_UNIT = "sb_battery_unit"
    const val KEY_SB_BATTERY_REFRESH_SEC = "sb_battery_refresh_sec"
    const val KEY_SB_SHOW_TEMP = "sb_show_temp"
    const val KEY_SB_SHOW_POWER = "sb_show_power"
    const val KEY_SB_SHOW_FPS = "sb_show_fps"
    const val KEY_SB_FPS_REFRESH_MS = "sb_fps_refresh_ms"
    const val SB_BATTERY_UNIT_W = "w"
    const val SB_BATTERY_UNIT_MA = "ma"
    const val KEY_SB_SUB_TEXT_SP = "sb_sub_text_sp"
    const val KEY_SB_LEFT_CONTENT = "sb_left_content"
    const val KEY_SB_RIGHT_CONTENT = "sb_right_content"
    const val KEY_SB_CUSTOM_TEXT = "sb_custom_text"
    const val KEY_SB_LEFT_CUSTOM_TEXT = "sb_left_custom_text"
    const val KEY_SB_RIGHT_CUSTOM_TEXT = "sb_right_custom_text"
    const val KEY_SB_LEFT_COLOR_HEX = "sb_left_color_hex"
    const val KEY_SB_RIGHT_COLOR_HEX = "sb_right_color_hex"
    const val KEY_SB_LEFT_RGB_MODE = "sb_left_rgb_mode"
    const val KEY_SB_RIGHT_RGB_MODE = "sb_right_rgb_mode"
    const val KEY_SB_LOCK_LEFT_RGB_MODE = "sb_lock_left_rgb_mode"
    const val KEY_SB_LEFT_RGB_COLORS = "sb_left_rgb_colors"
    const val KEY_SB_RIGHT_RGB_COLORS = "sb_right_rgb_colors"
    const val KEY_SB_LOCK_LEFT_RGB_COLORS = "sb_lock_left_rgb_colors"
    const val KEY_SB_RGB_SPEED = "sb_rgb_speed"
    const val KEY_SB_RGB_CLOCK = "sb_rgb_clock"
    const val KEY_SB_DECIMAL_BATTERY = "sb_decimal_battery"
    const val KEY_FLASH_NOTIF_ALL_APPS = "flash_notif_all_apps"
    const val KEY_FLASH_NOTIF_APP_LIST = "flash_notif_app_list"
    const val KEY_FLASH_NOTIF_SCREEN_OFF_ONLY = "flash_notif_screen_off_only"
    const val KEY_FLASH_NOTIF_RESPECT_DND = "flash_notif_respect_dnd"
    const val KEY_FLASH_NOTIF_BLINK_COUNT = "flash_notif_blink_count"
    const val KEY_FLASH_NOTIF_BLINK_MS = "flash_notif_blink_ms"
    const val KEY_FLASH_NOTIF_TEST_REQUEST = "flash_notif_test_request"
    const val KEY_ROG_HUD_AUTO_SHOW = "rog_hud_auto_show"
    const val KEY_ROG_HUD_SIDEBAR_BTN = "rog_hud_sidebar_btn"
    const val KEY_ROG_HUD_STYLE = "rog_hud_style"
    const val KEY_ROG_HUD_THEME = "rog_hud_theme"
    const val KEY_ROG_HUD_RGB_SPEED = "rog_hud_rgb_speed"
    const val KEY_ROG_HUD_OPACITY = "rog_hud_opacity"
    const val KEY_ROG_HUD_SCALE = "rog_hud_scale"
    const val KEY_ROG_HUD_REFRESH_MS = "rog_hud_refresh_ms"
    const val KEY_ROG_HUD_TOUCH_THROUGH = "rog_hud_touch_through"
    const val KEY_ROG_HUD_POWER_UNIT = "rog_hud_power_unit"
    const val KEY_ROG_HUD_SHOW_TIME = "rog_hud_show_time"
    const val KEY_ROG_HUD_SHOW_FPS = "rog_hud_show_fps"
    const val KEY_ROG_HUD_SHOW_CPU = "rog_hud_show_cpu"
    const val KEY_ROG_HUD_SHOW_CPU_FREQ = "rog_hud_show_cpu_freq"
    const val KEY_ROG_HUD_SHOW_GPU = "rog_hud_show_gpu"
    const val KEY_ROG_HUD_SHOW_GPU_FREQ = "rog_hud_show_gpu_freq"
    const val KEY_ROG_HUD_SHOW_TEMP = "rog_hud_show_temp"
    const val KEY_ROG_HUD_SHOW_CPU_TEMP = "rog_hud_show_cpu_temp"
    const val KEY_ROG_HUD_SHOW_BATTERY = "rog_hud_show_battery"
    const val KEY_ROG_HUD_SHOW_POWER = "rog_hud_show_power"
    const val KEY_ROG_HUD_SHOW_RAM = "rog_hud_show_ram"
    const val KEY_BYPASS_TARGET_PERCENT = "bypass_target_percent"
    const val KEY_BYPASS_RESUME_DELTA = "bypass_resume_delta"
    const val KEY_BYPASS_CUTOFF_MODE = "bypass_cutoff_mode"
    const val KEY_BYPASS_NORMAL_FULL_ACTION = "bypass_normal_full_action"
    const val KEY_BYPASS_SCHEDULE_ENABLED = "bypass_schedule_enabled"
    const val KEY_BYPASS_SCHEDULE_START_HOUR = "bypass_schedule_start_hour"
    const val KEY_BYPASS_SCHEDULE_END_HOUR = "bypass_schedule_end_hour"
    const val KEY_BYPASS_SCHEDULE_TARGET_PERCENT = "bypass_schedule_target_percent"
    const val KEY_BYPASS_SCHEDULE_MODE = "bypass_schedule_mode"
    const val KEY_BYPASS_SCHEDULE_RULES = "bypass_schedule_rules_json"
    const val KEY_BYPASS_NODE_RECHECK_TS = "bypass_node_recheck_ts"
    const val KEY_BYPASS_LINK_NATIVE_SWITCH = "bypass_link_native_switch"
    const val KEY_BYPASS_LINK_NATIVE_TARGET = "bypass_link_native_target"
    const val KEY_EXTRA_KSU_HIDE_JAILBREAK = "extra_ksu_hide_jailbreak"
    const val BYPASS_MODE_DIRECT_DRIVE = "direct_drive"
    const val BYPASS_MODE_INPUT_SUSPEND = "input_suspend"
    const val BYPASS_MODE_NORMAL = "normal"
    const val NORMAL_FULL_KEEP = "keep"
    const val NORMAL_FULL_DIRECT = "direct_drive"
    const val NORMAL_FULL_SUSPEND = "input_suspend"
    const val ROG_STYLE_COMPACT = "compact"
    const val ROG_STYLE_DETAILED = "detailed"
    const val ROG_STYLE_GRAPH = "graph"
    const val ROG_THEME_RED = "rog_red"
    const val ROG_THEME_GREEN = "cyber_green"
    const val ROG_THEME_BLUE = "ice_blue"
    const val ROG_THEME_MINIMAL = "minimal"
    const val ROG_THEME_RGB = "rgb"
    const val ROG_POWER_UNIT_W = "w"
    const val ROG_POWER_UNIT_MA = "ma"
    const val SB_RGB_OFF = "off"
    const val SB_RGB_AUTO = "auto"
    const val SB_RGB_CUSTOM = "custom"
    const val DEFAULT_SB_RGB_COLORS = "#FF4D6D,#38BDF8,#34D399"
    const val KEY_SB_LEFT_TEXT_SP = "sb_left_text_sp"
    const val KEY_SB_RIGHT_TEXT_SP = "sb_right_text_sp"
    const val KEY_SB_LEFT_FONT_WEIGHT = "sb_left_font_weight"
    const val KEY_SB_RIGHT_FONT_WEIGHT = "sb_right_font_weight"
    const val KEY_SB_LOCK_LEFT_FONT_WEIGHT = "sb_lock_left_font_weight"
    const val KEY_SB_LEFT_OFFSET_Y_DP = "sb_left_offset_y_dp"
    const val KEY_SB_LEFT_OFFSET_X_DP = "sb_left_offset_x_dp"
    const val KEY_SB_RIGHT_OFFSET_Y_DP = "sb_right_offset_y_dp"
    const val KEY_SB_RIGHT_OFFSET_X_DP = "sb_right_offset_x_dp"
    const val KEY_SB_LOCK_LEFT_CONTENT = "sb_lock_left_content"
    const val KEY_SB_LOCK_LEFT_CUSTOM_TEXT = "sb_lock_left_custom_text"
    const val KEY_SB_LOCK_LEFT_COLOR_HEX = "sb_lock_left_color_hex"
    const val KEY_SB_LOCK_LEFT_TEXT_SP = "sb_lock_left_text_sp"
    const val KEY_SB_LOCK_LEFT_OFFSET_Y_DP = "sb_lock_left_offset_y_dp"
    const val KEY_SB_LOCK_LEFT_OFFSET_X_DP = "sb_lock_left_offset_x_dp"
    const val KEY_SB_MARQUEE_ENABLED = "sb_marquee_enabled"
    const val KEY_SB_MARQUEE_TEXT = "sb_marquee_text"
    const val KEY_SB_MARQUEE_DIRECTION = "sb_marquee_direction"
    const val KEY_SB_MARQUEE_SPEED_DP = "sb_marquee_speed_dp"
    const val KEY_SB_MARQUEE_TEXT_SP = "sb_marquee_text_sp"
    const val KEY_SB_MARQUEE_FONT_WEIGHT = "sb_marquee_font_weight"
    const val KEY_SB_MARQUEE_OFFSET_Y_DP = "sb_marquee_offset_y_dp"
    const val KEY_SB_MARQUEE_ALPHA_PCT = "sb_marquee_alpha_pct"
    const val KEY_SB_MARQUEE_COLOR_HEX = "sb_marquee_color_hex"
    const val KEY_SB_MARQUEE_RGB_MODE = "sb_marquee_rgb_mode"
    const val KEY_SB_MARQUEE_RGB_SPEED = "sb_marquee_rgb_speed"
    const val SB_MARQUEE_DIR_RTL = "rtl"
    const val SB_MARQUEE_DIR_LTR = "ltr"
    const val SB_CONTENT_NONE = "none"
    const val SB_CONTENT_SOLAR = "solar"
    const val SB_CONTENT_LUNAR = "lunar"
    const val SB_CONTENT_SOLAR_LUNAR = "solar_lunar"
    const val SB_CONTENT_CUSTOM = "custom"
    const val SB_CONTENT_BATTERY = "battery"
    const val BUBBLE_MODE_OFF = "off"
    const val BUBBLE_MODE_ON = "on"
    const val BUBBLE_MODE_PER_APP = "per_app"
    const val KEY_HEADSUP_BLOCK_LIST = "headsup_block_list"
    const val KEY_HEADSUP_ALLOW_CALLS = "headsup_allow_calls"
    const val KEY_SYSNOTIF_UNLOCK_SETTINGS = "sysnotif_unlock_settings"
    const val KEY_SYSNOTIF_BLOCK_DEV_MODE = "sysnotif_block_dev_mode"
    const val KEY_SYSNOTIF_BLOCK_USB = "sysnotif_block_usb"
    const val KEY_SYSNOTIF_BLOCK_BG_OVERLAY = "sysnotif_block_bg_overlay"
    const val KEY_SYSNOTIF_BLOCK_VPN_NETWORK = "sysnotif_block_vpn_network"
    const val KEY_SYSNOTIF_BLOCK_VIVO_ALERTS = "sysnotif_block_vivo_alerts"
    const val KEY_SYSNOTIF_PROTECT_CRITICAL = "sysnotif_protect_critical"
    const val KEY_SYSNOTIF_BLOCKED_PACKAGES = "sysnotif_blocked_packages"
    const val KEY_SYSNOTIF_BLOCKED_CHANNELS = "sysnotif_blocked_channels"
    const val KEY_SYSNOTIF_BLOCKED_KEYWORDS = "sysnotif_blocked_keywords"
    const val KEY_AI_BTN_ACTION = "ai_btn_action"
    const val KEY_AI_BTN_CUSTOM_PKG = "ai_btn_custom_pkg"

    const val AI_ACTION_NOTIF_HISTORY = "notification_history"
    const val AI_ACTION_SETTINGS = "settings"
    const val AI_ACTION_WIFI = "wifi_settings"
    const val AI_ACTION_BLUETOOTH = "bluetooth_settings"
    const val AI_ACTION_APPS = "app_settings"
    const val AI_ACTION_DEV_OPTIONS = "dev_settings"
    const val AI_ACTION_BATTERY = "battery_settings"
    const val AI_ACTION_ORIGINHOOKS = "originhooks"
    const val AI_ACTION_CUSTOM_APP = "custom_app"
    private const val LOCAL_MIRROR_PREFS_NAME = "originhooks_local_mirror"
    private const val UI_PREFS_NAME = "ui_prefs"

    private const val KEY_THEME_MODE = "theme_mode"
    private const val KEY_USE_MONET = "use_monet"
    private const val KEY_LANGUAGE = "language"
    private const val KEY_UI_SCALE_PERCENT = "ui_scale_percent"
    private const val KEY_AUTO_CHECK_UPDATE = "auto_check_update"
    private const val KEY_SEEN_BADGES_PREFIX = "seen_badges_v_"

    // Feature #34: Keep Accessibility Permanently Enabled (system_server)
    const val KEY_KEEP_A11Y_ALL_APPS = "keep_a11y_all_apps"
    const val KEY_KEEP_A11Y_PACKAGES = "keep_a11y_packages"
    const val KEY_KEEP_A11Y_AUTO_REBIND = "keep_a11y_auto_rebind"

    // Feature #36: Randomize Lockscreen PIN Keypad (com.android.systemui)
    const val KEY_RANDOM_PIN_SHUFFLE_ON_WRONG = "random_pin_shuffle_on_wrong"
    const val KEY_RANDOM_PIN_AUTO_SHUFFLE = "random_pin_auto_shuffle"
    const val KEY_RANDOM_PIN_AUTO_SHUFFLE_MS = "random_pin_auto_shuffle_ms"

    // Feature #37: Status Bar Double-Tap Gestures (Left / Right)
    const val KEY_SB_DT_LEFT_ACTION = "sb_dt_left_action"
    const val KEY_SB_DT_RIGHT_ACTION = "sb_dt_right_action"
    const val KEY_SB_DT_LEFT_TARGET = "sb_dt_left_target"
    const val KEY_SB_DT_RIGHT_TARGET = "sb_dt_right_target"
    const val KEY_SB_DT_HAPTIC = "sb_dt_haptic"

    const val SB_DT_ACTION_NONE = "none"
    const val SB_DT_ACTION_SLEEP = "sleep"
    const val SB_DT_ACTION_SCREENSHOT = "screenshot"
    const val SB_DT_ACTION_SCREEN_RECORD = "screen_record"
    const val SB_DT_ACTION_FLASHLIGHT = "flashlight"
    const val SB_DT_ACTION_LAUNCH_ACTIVITY = "launch_activity"

    // Feature #38: Clean Stock PackageInstaller (com.android.packageinstaller)
    const val KEY_PKG_INST_USE_AOSP = "pkg_inst_use_aosp"
    const val KEY_PKG_INST_BLOCK_SUPER_GUARD = "pkg_inst_block_super_guard"

    fun featureEnabledKey(featureId: String): String = "feature_$featureId"

    fun getLocalMirrorPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)

    fun getUiPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)

    fun getRemotePrefs(service: XposedService? = OriginHooksApplication.currentService): SharedPreferences? {
        if (service == null) return null
        return runCatching { service.getRemotePreferences(REMOTE_PREFS_NAME) }.getOrNull()
    }

    fun getGrantedScopes(service: XposedService?): Set<String> {
        if (service == null) return emptySet()
        return runCatching { service.scope?.toSet().orEmpty() }.getOrDefault(emptySet())
    }

    fun isSystemScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        val scopes = getGrantedScopes(service)
        return scopes.contains("system") || scopes.contains("android")
    }

    fun isDaemonScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_DAEMON)
    }

    fun isSystemUiScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_SYSTEMUI)
    }

    fun isUpslideScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_UPSLIDE)
    }

    fun isGoogleScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_GOOGLE_APP)
    }

    fun isGmsScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_GMS)
    }

    fun isSpsScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_SPS)
    }

    fun isSystemUiPluginScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)
    }

    fun isMusicWidgetScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_MUSIC_WIDGET)
    }

    fun isGameCubeScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_VIVO_GAMECUBE)
    }

    fun isPackageInstallerScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_PACKAGE_INSTALLER)
    }

    fun isBbkLauncherScopeGranted(service: XposedService?): Boolean {
        if (service == null) return false
        return getGrantedScopes(service).contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    }

    fun parsePackageSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split(',')
            .asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun readIntPref(context: Context, service: XposedService?, key: String, default: Int): Int {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(key) -> remote.getInt(key, default)
            else -> local.getInt(key, default)
        }
    }

    private fun writeIntPref(context: Context, service: XposedService?, key: String, value: Int) {
        getLocalMirrorPrefs(context).edit().putInt(key, value).apply()
        getRemotePrefs(service)?.edit()?.putInt(key, value)?.apply()
    }

    private fun writeStringPref(context: Context, service: XposedService?, key: String, value: String) {
        getLocalMirrorPrefs(context).edit().putString(key, value).apply()
        getRemotePrefs(service)?.edit()?.putString(key, value)?.apply()
    }

    fun getFcmAllowList(context: Context, service: XposedService?): Set<String> {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val raw = when {
            remote != null && remote.contains(KEY_FCM_ALLOW_LIST) ->
                remote.getString(KEY_FCM_ALLOW_LIST, "")
            else ->
                local.getString(KEY_FCM_ALLOW_LIST, "")
        }
        return parsePackageSet(raw)
    }

    fun setFcmAllowList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_FCM_ALLOW_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_FCM_ALLOW_LIST, encoded)?.apply()
    }

    fun isFcmVivoBypass(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_VIVO_BYPASS, true)

    fun setFcmVivoBypass(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FCM_VIVO_BYPASS, enabled)

    fun isFcmUnfreeze(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_UNFREEZE, true)

    fun setFcmUnfreeze(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FCM_UNFREEZE, enabled)

    fun isFcmKeepNotif(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_KEEP_NOTIF, false)

    fun setFcmKeepNotif(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FCM_KEEP_NOTIF, enabled)

    fun isFcmAllowForceStopWake(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_ALLOW_FORCE_STOP_WAKE, true)

    fun setFcmAllowForceStopWake(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FCM_ALLOW_FORCE_STOP_WAKE, enabled)

    fun isFcmLowBatteryStandby(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_LOW_BATTERY_STANDBY, false)

    fun setFcmLowBatteryStandby(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FCM_LOW_BATTERY_STANDBY, enabled)

    fun isFcmGmsFix(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_GMS_FIX, false)

    fun setFcmGmsFix(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FCM_GMS_FIX, enabled)

    fun getFcmHeartbeatSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_FCM_HEARTBEAT_SEC, 0)

    fun setFcmHeartbeatSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_FCM_HEARTBEAT_SEC, sec.coerceAtLeast(0))

    fun getFcmReconnectSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_FCM_RECONNECT_SEC, 0)

    fun setFcmReconnectSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_FCM_RECONNECT_SEC, sec.coerceAtLeast(0))

    fun requestFcmReconnect(service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        if (!isSystemScopeGranted(service) || remote == null) return false
        return runCatching {
            remote.edit()
                .putString(KEY_FCM_RECONNECT_REQUEST, System.currentTimeMillis().toString())
                .commit()
        }.getOrDefault(false)
    }

    fun isDomesticBlockAppStore(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_DOMESTIC_BLOCK_APPSTORE, true)

    fun setDomesticBlockAppStore(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_DOMESTIC_BLOCK_APPSTORE, enabled)

    fun isDomesticPreferPlayStore(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_DOMESTIC_PREFER_PLAY_STORE, true)

    fun setDomesticPreferPlayStore(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_DOMESTIC_PREFER_PLAY_STORE, enabled)

    fun isDomesticSkipAdbVerify(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_DOMESTIC_SKIP_ADB_VERIFY, true)

    fun setDomesticSkipAdbVerify(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_DOMESTIC_SKIP_ADB_VERIFY, enabled)

    fun isDomesticSkipAppListWarn(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_DOMESTIC_SKIP_APP_LIST_WARN, false)

    fun setDomesticSkipAppListWarn(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_DOMESTIC_SKIP_APP_LIST_WARN, enabled)

    fun isCallBannerAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CALL_BANNER_ALL_APPS, true)

    fun setCallBannerAllApps(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CALL_BANNER_ALL_APPS, enabled)

    fun isWbShowExitButton(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_WB_SHOW_EXIT_BUTTON, true)

    fun setWbShowExitButton(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_WB_SHOW_EXIT_BUTTON, enabled)

    fun isWbKeepSideAppsRunning(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_WB_KEEP_SIDE_APPS_RUNNING, true)

    fun setWbKeepSideAppsRunning(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_WB_KEEP_SIDE_APPS_RUNNING, enabled)

    fun isDisableSecureBlockDetect(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_DISABLE_SECURE_BLOCK_DETECT, true)

    fun setDisableSecureBlockDetect(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_DISABLE_SECURE_BLOCK_DETECT, enabled)

    fun isSilentRebootBlockInactivity(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SILENT_REBOOT_BLOCK_INACTIVITY, true)

    fun setSilentRebootBlockInactivity(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SILENT_REBOOT_BLOCK_INACTIVITY, enabled)

    fun getMultiFreeformLimit(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_MULTI_FREEFORM_LIMIT, 2).coerceIn(2, 10)

    fun setMultiFreeformLimit(context: Context, service: XposedService?, limit: Int) =
        writeIntPref(context, service, KEY_MULTI_FREEFORM_LIMIT, limit.coerceIn(2, 10))

    fun isMultiFreeformPadBounds(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MULTI_FREEFORM_PAD_BOUNDS, false)

    fun setMultiFreeformPadBounds(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_MULTI_FREEFORM_PAD_BOUNDS, enabled)

    fun isMultiFreeformMiniGrid(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MULTI_FREEFORM_MINI_GRID, false)

    fun setMultiFreeformMiniGrid(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_MULTI_FREEFORM_MINI_GRID, enabled)

    fun isKeepA11yAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_KEEP_A11Y_ALL_APPS, true)

    fun setKeepA11yAllApps(context: Context, service: XposedService?, allApps: Boolean) =
        writeBoolPref(context, service, KEY_KEEP_A11Y_ALL_APPS, allApps)

    fun isKeepA11yAutoRebind(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_KEEP_A11Y_AUTO_REBIND, true)

    fun setKeepA11yAutoRebind(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_KEEP_A11Y_AUTO_REBIND, enabled)

    fun getKeepA11yPackages(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_KEEP_A11Y_PACKAGES, ""))

    fun setKeepA11yPackages(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_KEEP_A11Y_PACKAGES, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_KEEP_A11Y_PACKAGES, encoded)?.apply()
    }

    fun isRandomPinShuffleOnWrong(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_RANDOM_PIN_SHUFFLE_ON_WRONG, false)

    fun setRandomPinShuffleOnWrong(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_RANDOM_PIN_SHUFFLE_ON_WRONG, enabled)

    fun isRandomPinAutoShuffle(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_RANDOM_PIN_AUTO_SHUFFLE, false)

    fun setRandomPinAutoShuffle(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_RANDOM_PIN_AUTO_SHUFFLE, enabled)

    fun getRandomPinAutoShuffleMs(context: Context, service: XposedService?): Int =
        ((readIntPref(context, service, KEY_RANDOM_PIN_AUTO_SHUFFLE_MS, 2000) + 250) / 500 * 500)
            .coerceIn(1000, 3000)

    fun setRandomPinAutoShuffleMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(
            context,
            service,
            KEY_RANDOM_PIN_AUTO_SHUFFLE_MS,
            ((ms + 250) / 500 * 500).coerceIn(1000, 3000),
        )

    private fun sanitizeSbDoubleTapAction(raw: String): String = when (raw) {
        SB_DT_ACTION_NONE,
        SB_DT_ACTION_SLEEP,
        SB_DT_ACTION_SCREENSHOT,
        SB_DT_ACTION_SCREEN_RECORD,
        SB_DT_ACTION_FLASHLIGHT,
        SB_DT_ACTION_LAUNCH_ACTIVITY,
        -> raw
        else -> SB_DT_ACTION_NONE
    }

    fun getSbDoubleTapLeftAction(context: Context, service: XposedService?): String =
        sanitizeSbDoubleTapAction(readStringPref(context, service, KEY_SB_DT_LEFT_ACTION, SB_DT_ACTION_SLEEP))

    fun setSbDoubleTapLeftAction(context: Context, service: XposedService?, action: String) =
        writeStringPref(context, service, KEY_SB_DT_LEFT_ACTION, sanitizeSbDoubleTapAction(action))

    fun getSbDoubleTapRightAction(context: Context, service: XposedService?): String =
        sanitizeSbDoubleTapAction(readStringPref(context, service, KEY_SB_DT_RIGHT_ACTION, SB_DT_ACTION_SCREENSHOT))

    fun setSbDoubleTapRightAction(context: Context, service: XposedService?, action: String) =
        writeStringPref(context, service, KEY_SB_DT_RIGHT_ACTION, sanitizeSbDoubleTapAction(action))

    fun getSbDoubleTapLeftTarget(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_DT_LEFT_TARGET, "")

    fun setSbDoubleTapLeftTarget(context: Context, service: XposedService?, target: String) =
        writeStringPref(context, service, KEY_SB_DT_LEFT_TARGET, target)

    fun getSbDoubleTapRightTarget(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_DT_RIGHT_TARGET, "")

    fun setSbDoubleTapRightTarget(context: Context, service: XposedService?, target: String) =
        writeStringPref(context, service, KEY_SB_DT_RIGHT_TARGET, target)

    fun isSbDoubleTapHaptic(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_DT_HAPTIC, true)

    fun setSbDoubleTapHaptic(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_DT_HAPTIC, enabled)

    fun isPkgInstUseAosp(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_PKG_INST_USE_AOSP, true)

    fun setPkgInstUseAosp(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_PKG_INST_USE_AOSP, enabled)

    fun isPkgInstBlockSuperGuard(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_PKG_INST_BLOCK_SUPER_GUARD, true)

    fun setPkgInstBlockSuperGuard(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_PKG_INST_BLOCK_SUPER_GUARD, enabled)

    fun requestPrivacyAction(service: XposedService?, groupId: String, disable: Boolean): Boolean {
        val remote = getRemotePrefs(service)
        if (!isSystemScopeGranted(service) || remote == null) return false
        val token = "$groupId|${if (disable) 1 else 0}|${System.currentTimeMillis()}"
        return runCatching {
            remote.edit().putString(KEY_PRIVACY_ACTION_REQUEST, token).commit()
        }.getOrDefault(false)
    }

    fun getPrivacyDisabledGroups(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_PRIVACY_DISABLED_GROUPS, ""))

    fun setPrivacyDisabledGroups(context: Context, service: XposedService?, groups: Set<String>) {
        val encoded = groups.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_PRIVACY_DISABLED_GROUPS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_PRIVACY_DISABLED_GROUPS, encoded)?.apply()
    }

    fun getCtsOverlayOpacity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_CTS_OVERLAY_OPACITY, 100).coerceIn(50, 100)

    fun setCtsOverlayOpacity(context: Context, service: XposedService?, percent: Int) =
        writeIntPref(context, service, KEY_CTS_OVERLAY_OPACITY, percent.coerceIn(50, 100))

    fun isCtsAssistantRecovery(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_ASSISTANT_RECOVERY, true)

    fun setCtsAssistantRecovery(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_ASSISTANT_RECOVERY, enabled)

    fun isStrongAuthDisableTimeout(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_STRONGAUTH_DISABLE_TIMEOUT, false)

    fun setStrongAuthDisableTimeout(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_STRONGAUTH_DISABLE_TIMEOUT, enabled)

    fun getStrongAuthDays(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_STRONGAUTH_DAYS, 30).coerceIn(1, 365)

    fun setStrongAuthDays(context: Context, service: XposedService?, days: Int) =
        writeIntPref(context, service, KEY_STRONGAUTH_DAYS, days.coerceIn(1, 365))

    fun isStrongAuthBiometricIdle(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_STRONGAUTH_BIOMETRIC_IDLE, false)

    fun setStrongAuthBiometricIdle(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_STRONGAUTH_BIOMETRIC_IDLE, enabled)

    fun isStrongAuthAckAccepted(context: Context): Boolean =
        getLocalMirrorPrefs(context).getBoolean(KEY_STRONGAUTH_ACK_ACCEPTED, false)

    fun setStrongAuthAckAccepted(context: Context, accepted: Boolean) {
        getLocalMirrorPrefs(context).edit().putBoolean(KEY_STRONGAUTH_ACK_ACCEPTED, accepted).apply()
    }

    fun isForceFreeformAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FORCE_FREEFORM_ALL_APPS, true)

    fun setForceFreeformAllApps(context: Context, service: XposedService?, allApps: Boolean) =
        writeBoolPref(context, service, KEY_FORCE_FREEFORM_ALL_APPS, allApps)

    fun getForceFreeformPackages(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_FORCE_FREEFORM_PACKAGES, ""))

    fun setForceFreeformPackages(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_FORCE_FREEFORM_PACKAGES, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_FORCE_FREEFORM_PACKAGES, encoded)?.apply()
    }

    fun getRecentsStealthHideList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_RECENTS_STEALTH_HIDE_LIST, ""))

    fun setRecentsStealthHideList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_RECENTS_STEALTH_HIDE_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_RECENTS_STEALTH_HIDE_LIST, encoded)?.apply()
    }

    fun isRecentsStealthProtectKill(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_RECENTS_STEALTH_PROTECT_KILL, true)

    fun setRecentsStealthProtectKill(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_RECENTS_STEALTH_PROTECT_KILL, enabled)

    fun isIslandAllMode(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_ALL_MODE, false)

    fun setIslandAllMode(context: Context, service: XposedService?, allMode: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_ALL_MODE, allMode)

    fun getIslandAppList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_ISLAND_APP_LIST, ""))

    fun setIslandAppList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_ISLAND_APP_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_ISLAND_APP_LIST, encoded)?.apply()
    }

    fun getIslandDurationSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_DURATION_SEC, 6).coerceIn(3, 30)

    fun setIslandDurationSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_ISLAND_DURATION_SEC, sec.coerceIn(3, 30))

    fun isIslandMusicEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_MUSIC_ENABLED, true)

    fun setIslandMusicEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_MUSIC_ENABLED, enabled)

    fun isIslandLiveEventsEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_LIVE_EVENTS, true)

    fun setIslandLiveEventsEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_LIVE_EVENTS, enabled)

    fun isIslandOtpEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_OTP_ENABLED, true)

    fun setIslandOtpEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_OTP_ENABLED, enabled)

    fun isIslandOs7SpringEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_OS7_SPRING, true)

    fun setIslandOs7SpringEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_OS7_SPRING, enabled)

    fun getIslandSpringPreset(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_ISLAND_SPRING_PRESET, ISLAND_SPRING_OS7)
        return when (raw) {
            ISLAND_SPRING_SNAPPY, ISLAND_SPRING_ELASTIC, ISLAND_SPRING_OS7 -> raw
            else -> ISLAND_SPRING_OS7
        }
    }

    fun setIslandSpringPreset(context: Context, service: XposedService?, preset: String) {
        val safe = when (preset) {
            ISLAND_SPRING_SNAPPY, ISLAND_SPRING_ELASTIC, ISLAND_SPRING_OS7 -> preset
            else -> ISLAND_SPRING_OS7
        }
        getLocalMirrorPrefs(context).edit().putString(KEY_ISLAND_SPRING_PRESET, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_ISLAND_SPRING_PRESET, safe)?.apply()
    }

    fun isBadgeAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BADGE_ALL_APPS, true)

    fun setBadgeAllApps(context: Context, service: XposedService?, allApps: Boolean) =
        writeBoolPref(context, service, KEY_BADGE_ALL_APPS, allApps)

    fun getBadgeAppList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_BADGE_APP_LIST, ""))

    fun setBadgeAppList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_BADGE_APP_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_BADGE_APP_LIST, encoded)?.apply()
    }

    fun getBubbleMode(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_BUBBLE_MODE, BUBBLE_MODE_OFF)
        return when (raw) {
            BUBBLE_MODE_ON, BUBBLE_MODE_PER_APP, BUBBLE_MODE_OFF -> raw
            else -> BUBBLE_MODE_OFF
        }
    }

    fun setBubbleMode(context: Context, service: XposedService?, mode: String) {
        val safe = when (mode) {
            BUBBLE_MODE_ON, BUBBLE_MODE_PER_APP, BUBBLE_MODE_OFF -> mode
            else -> BUBBLE_MODE_OFF
        }
        getLocalMirrorPrefs(context).edit().putString(KEY_BUBBLE_MODE, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_BUBBLE_MODE, safe)?.apply()
    }

    fun getBubbleAppList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_BUBBLE_APP_LIST, ""))

    fun setBubbleAppList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_BUBBLE_APP_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_BUBBLE_APP_LIST, encoded)?.apply()
    }

    fun isBubbleNoAutoPopup(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BUBBLE_NO_AUTO_POPUP, true)

    fun setBubbleNoAutoPopup(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BUBBLE_NO_AUTO_POPUP, enabled)

    fun isBubbleKeepHunIcon(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BUBBLE_KEEP_HUN_ICON, true)

    fun setBubbleKeepHunIcon(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BUBBLE_KEEP_HUN_ICON, enabled)

    fun isMultiAudioAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MULTI_AUDIO_ALL_APPS, true)

    fun setMultiAudioAllApps(context: Context, service: XposedService?, allApps: Boolean) =
        writeBoolPref(context, service, KEY_MULTI_AUDIO_ALL_APPS, allApps)

    fun getMultiAudioAppList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_MULTI_AUDIO_APP_LIST, ""))

    fun setMultiAudioAppList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_MULTI_AUDIO_APP_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_MULTI_AUDIO_APP_LIST, encoded)?.apply()
    }

    fun isMultiAudioPauseCallAlarm(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MULTI_AUDIO_PAUSE_CALL_ALARM, true)

    fun setMultiAudioPauseCallAlarm(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_MULTI_AUDIO_PAUSE_CALL_ALARM, enabled)

    fun isMultiAudioNoDuck(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MULTI_AUDIO_NO_DUCK, true)

    fun setMultiAudioNoDuck(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_MULTI_AUDIO_NO_DUCK, enabled)

    fun isLockNotifFoldBubble(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOCK_NOTIF_FOLD_BUBBLE, true)

    fun setLockNotifFoldBubble(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOCK_NOTIF_FOLD_BUBBLE, enabled)

    fun getSbExtraHeightDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_EXTRA_HEIGHT_DP, 0).coerceIn(0, 12)

    fun setSbExtraHeightDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_EXTRA_HEIGHT_DP, dp.coerceIn(0, 12))

    fun isSbShowSeconds(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_SECONDS, false)

    fun setSbShowSeconds(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_SECONDS, enabled)

    fun getSbClockScalePct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_CLOCK_SCALE_PCT, 100).coerceIn(75, 140)

    fun setSbClockScalePct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_SB_CLOCK_SCALE_PCT, pct.coerceIn(75, 140))

    fun getSbRightIconScalePct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_RIGHT_ICON_SCALE_PCT, 100).coerceIn(75, 130)

    fun setSbRightIconScalePct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_SB_RIGHT_ICON_SCALE_PCT, pct.coerceIn(75, 130))

    fun isSbLandscapeAdapt(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_LANDSCAPE_ADAPT, true)

    fun setSbLandscapeAdapt(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_LANDSCAPE_ADAPT, enabled)

    fun getSbLandscapeExtraHeightDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LANDSCAPE_EXTRA_HEIGHT_DP, 6).coerceIn(0, 14)

    fun setSbLandscapeExtraHeightDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_LANDSCAPE_EXTRA_HEIGHT_DP, dp.coerceIn(0, 14))

    fun getSbBatteryUnit(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_SB_BATTERY_UNIT, SB_BATTERY_UNIT_W)
        return if (raw == SB_BATTERY_UNIT_MA) SB_BATTERY_UNIT_MA else SB_BATTERY_UNIT_W
    }

    fun setSbBatteryUnit(context: Context, service: XposedService?, unit: String) {
        val safe = if (unit == SB_BATTERY_UNIT_MA) SB_BATTERY_UNIT_MA else SB_BATTERY_UNIT_W
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_BATTERY_UNIT, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_BATTERY_UNIT, safe)?.apply()
    }

    fun getSbBatteryRefreshSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_BATTERY_REFRESH_SEC, 3).coerceIn(1, 30)

    fun setSbBatteryRefreshSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_SB_BATTERY_REFRESH_SEC, sec.coerceIn(1, 30))

    fun isSbShowTemp(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_TEMP, true)

    fun setSbShowTemp(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_TEMP, enabled)

    fun isSbShowPower(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_POWER, true)

    fun setSbShowPower(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_POWER, enabled)

    fun isSbShowFps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_FPS, false)

    fun setSbShowFps(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_FPS, enabled)

    fun getSbFpsRefreshMs(context: Context, service: XposedService?): Int =
        ((readIntPref(context, service, KEY_SB_FPS_REFRESH_MS, 1000) + 50) / 100 * 100).coerceIn(200, 3000)

    fun setSbFpsRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_FPS_REFRESH_MS, ((ms + 50) / 100 * 100).coerceIn(200, 3000))

    fun getSbSubTextSp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_SUB_TEXT_SP, 9).coerceIn(7, 18)

    fun setSbSubTextSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_SB_SUB_TEXT_SP, sp.coerceIn(7, 18))

    fun getSbLeftContent(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_LEFT_CONTENT, SB_CONTENT_SOLAR_LUNAR)

    fun setSbLeftContent(context: Context, service: XposedService?, mode: String) {
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LEFT_CONTENT, mode).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LEFT_CONTENT, mode)?.apply()
    }

    fun getSbRightContent(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_RIGHT_CONTENT, SB_CONTENT_CUSTOM)

    fun setSbRightContent(context: Context, service: XposedService?, mode: String) {
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_RIGHT_CONTENT, mode).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_RIGHT_CONTENT, mode)?.apply()
    }

    fun getSbCustomText(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_CUSTOM_TEXT, "")

    fun setSbCustomText(context: Context, service: XposedService?, text: String) {
        val clean = text.trim()
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_CUSTOM_TEXT, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_CUSTOM_TEXT, clean)?.apply()
    }

    fun getSbLeftCustomText(context: Context, service: XposedService?): String {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_SB_LEFT_CUSTOM_TEXT) ->
                remote.getString(KEY_SB_LEFT_CUSTOM_TEXT, "").orEmpty()
            local.contains(KEY_SB_LEFT_CUSTOM_TEXT) ->
                local.getString(KEY_SB_LEFT_CUSTOM_TEXT, "").orEmpty()
            else -> getSbCustomText(context, service)
        }
    }

    fun setSbLeftCustomText(context: Context, service: XposedService?, text: String) {
        val clean = text.trim()
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LEFT_CUSTOM_TEXT, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LEFT_CUSTOM_TEXT, clean)?.apply()
    }

    fun getSbRightCustomText(context: Context, service: XposedService?): String {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_SB_RIGHT_CUSTOM_TEXT) ->
                remote.getString(KEY_SB_RIGHT_CUSTOM_TEXT, "").orEmpty()
            local.contains(KEY_SB_RIGHT_CUSTOM_TEXT) ->
                local.getString(KEY_SB_RIGHT_CUSTOM_TEXT, "").orEmpty()
            else -> getSbCustomText(context, service)
        }
    }

    fun setSbRightCustomText(context: Context, service: XposedService?, text: String) {
        val clean = text.trim()
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_RIGHT_CUSTOM_TEXT, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_RIGHT_CUSTOM_TEXT, clean)?.apply()
    }

    fun getSbLeftColorHex(context: Context, service: XposedService?): String =
        normalizeColorHex(readStringPref(context, service, KEY_SB_LEFT_COLOR_HEX, ""))

    fun setSbLeftColorHex(context: Context, service: XposedService?, hex: String) {
        val clean = normalizeColorHex(hex)
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LEFT_COLOR_HEX, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LEFT_COLOR_HEX, clean)?.apply()
    }

    fun getSbRightColorHex(context: Context, service: XposedService?): String =
        normalizeColorHex(readStringPref(context, service, KEY_SB_RIGHT_COLOR_HEX, ""))

    fun setSbRightColorHex(context: Context, service: XposedService?, hex: String) {
        val clean = normalizeColorHex(hex)
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_RIGHT_COLOR_HEX, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_RIGHT_COLOR_HEX, clean)?.apply()
    }

    private fun normalizeRgbMode(raw: String): String = when (raw) {
        SB_RGB_AUTO, SB_RGB_CUSTOM -> raw
        else -> SB_RGB_OFF
    }

    fun parseRgbColorList(raw: String): List<String> {
        val parsed = raw.split(",")
            .map { normalizeColorHex(it) }
            .filter { it.isNotEmpty() }
            .take(6)
        return if (parsed.size >= 2) parsed else DEFAULT_SB_RGB_COLORS.split(",")
    }

    fun getSbLeftRgbMode(context: Context, service: XposedService?): String =
        normalizeRgbMode(readStringPref(context, service, KEY_SB_LEFT_RGB_MODE, SB_RGB_OFF))

    fun setSbLeftRgbMode(context: Context, service: XposedService?, mode: String) {
        val safe = normalizeRgbMode(mode)
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LEFT_RGB_MODE, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LEFT_RGB_MODE, safe)?.apply()
    }

    fun getSbRightRgbMode(context: Context, service: XposedService?): String =
        normalizeRgbMode(readStringPref(context, service, KEY_SB_RIGHT_RGB_MODE, SB_RGB_OFF))

    fun setSbRightRgbMode(context: Context, service: XposedService?, mode: String) {
        val safe = normalizeRgbMode(mode)
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_RIGHT_RGB_MODE, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_RIGHT_RGB_MODE, safe)?.apply()
    }

    fun getSbLockLeftRgbMode(context: Context, service: XposedService?): String =
        normalizeRgbMode(readStringPref(context, service, KEY_SB_LOCK_LEFT_RGB_MODE, SB_RGB_OFF))

    fun setSbLockLeftRgbMode(context: Context, service: XposedService?, mode: String) {
        val safe = normalizeRgbMode(mode)
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LOCK_LEFT_RGB_MODE, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LOCK_LEFT_RGB_MODE, safe)?.apply()
    }

    fun getSbLeftRgbColors(context: Context, service: XposedService?): List<String> =
        parseRgbColorList(readStringPref(context, service, KEY_SB_LEFT_RGB_COLORS, DEFAULT_SB_RGB_COLORS))

    fun setSbLeftRgbColors(context: Context, service: XposedService?, colors: List<String>) {
        val encoded = parseRgbColorList(colors.joinToString(",")).joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LEFT_RGB_COLORS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LEFT_RGB_COLORS, encoded)?.apply()
    }

    fun getSbRightRgbColors(context: Context, service: XposedService?): List<String> =
        parseRgbColorList(readStringPref(context, service, KEY_SB_RIGHT_RGB_COLORS, DEFAULT_SB_RGB_COLORS))

    fun setSbRightRgbColors(context: Context, service: XposedService?, colors: List<String>) {
        val encoded = parseRgbColorList(colors.joinToString(",")).joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_RIGHT_RGB_COLORS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_RIGHT_RGB_COLORS, encoded)?.apply()
    }

    fun getSbLockLeftRgbColors(context: Context, service: XposedService?): List<String> =
        parseRgbColorList(readStringPref(context, service, KEY_SB_LOCK_LEFT_RGB_COLORS, DEFAULT_SB_RGB_COLORS))

    fun setSbLockLeftRgbColors(context: Context, service: XposedService?, colors: List<String>) {
        val encoded = parseRgbColorList(colors.joinToString(",")).joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LOCK_LEFT_RGB_COLORS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LOCK_LEFT_RGB_COLORS, encoded)?.apply()
    }

    fun getSbRgbSpeed(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_RGB_SPEED, 5).coerceIn(1, 10)

    fun setSbRgbSpeed(context: Context, service: XposedService?, speed: Int) =
        writeIntPref(context, service, KEY_SB_RGB_SPEED, speed.coerceIn(1, 10))

    fun isSbRgbClock(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_RGB_CLOCK, false)

    fun setSbRgbClock(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_RGB_CLOCK, enabled)

    fun isSbDecimalBattery(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_DECIMAL_BATTERY, false)

    fun setSbDecimalBattery(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_DECIMAL_BATTERY, enabled)

    fun isFlashNotifAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FLASH_NOTIF_ALL_APPS, true)

    fun setFlashNotifAllApps(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FLASH_NOTIF_ALL_APPS, enabled)

    fun getFlashNotifAppList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_FLASH_NOTIF_APP_LIST, ""))

    fun setFlashNotifAppList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_FLASH_NOTIF_APP_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_FLASH_NOTIF_APP_LIST, encoded)?.apply()
    }

    fun isFlashNotifScreenOffOnly(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FLASH_NOTIF_SCREEN_OFF_ONLY, true)

    fun setFlashNotifScreenOffOnly(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FLASH_NOTIF_SCREEN_OFF_ONLY, enabled)

    fun isFlashNotifRespectDnd(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FLASH_NOTIF_RESPECT_DND, true)

    fun setFlashNotifRespectDnd(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_FLASH_NOTIF_RESPECT_DND, enabled)

    fun getFlashNotifBlinkCount(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_FLASH_NOTIF_BLINK_COUNT, 2).coerceIn(1, 6)

    fun setFlashNotifBlinkCount(context: Context, service: XposedService?, count: Int) =
        writeIntPref(context, service, KEY_FLASH_NOTIF_BLINK_COUNT, count.coerceIn(1, 6))

    fun getFlashNotifBlinkMs(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_FLASH_NOTIF_BLINK_MS, 200).coerceIn(100, 500)

    fun setFlashNotifBlinkMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_FLASH_NOTIF_BLINK_MS, ms.coerceIn(100, 500))

    fun requestTestFlashNotification(service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        if (!isSystemScopeGranted(service) || remote == null) return false
        val token = "test|${System.currentTimeMillis()}"
        return runCatching {
            remote.edit().putString(KEY_FLASH_NOTIF_TEST_REQUEST, token).commit()
        }.getOrDefault(false)
    }

    fun isRogHudAutoShow(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_AUTO_SHOW, true)

    fun setRogHudAutoShow(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_AUTO_SHOW, enabled)

    fun isRogHudSidebarBtn(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SIDEBAR_BTN, true)

    fun setRogHudSidebarBtn(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SIDEBAR_BTN, enabled)

    fun getRogHudStyle(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ROG_HUD_STYLE, ROG_STYLE_COMPACT)

    fun setRogHudStyle(context: Context, service: XposedService?, style: String) =
        writeStringPref(context, service, KEY_ROG_HUD_STYLE, style)

    fun getRogHudTheme(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ROG_HUD_THEME, ROG_THEME_RED)

    fun setRogHudTheme(context: Context, service: XposedService?, theme: String) =
        writeStringPref(context, service, KEY_ROG_HUD_THEME, theme)

    fun getRogHudRgbSpeed(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ROG_HUD_RGB_SPEED, 5).coerceIn(1, 10)

    fun setRogHudRgbSpeed(context: Context, service: XposedService?, speed: Int) =
        writeIntPref(context, service, KEY_ROG_HUD_RGB_SPEED, speed.coerceIn(1, 10))

    fun getRogHudOpacity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ROG_HUD_OPACITY, 78).coerceIn(20, 95)

    fun setRogHudOpacity(context: Context, service: XposedService?, opacity: Int) =
        writeIntPref(context, service, KEY_ROG_HUD_OPACITY, opacity.coerceIn(20, 95))

    fun getRogHudScale(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ROG_HUD_SCALE, 100).coerceIn(60, 130)

    fun setRogHudScale(context: Context, service: XposedService?, scale: Int) =
        writeIntPref(context, service, KEY_ROG_HUD_SCALE, scale.coerceIn(60, 130))

    fun getRogHudRefreshMs(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ROG_HUD_REFRESH_MS, 1000).coerceIn(500, 3000)

    fun setRogHudRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_ROG_HUD_REFRESH_MS, ms.coerceIn(500, 3000))

    fun isRogHudTouchThrough(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_TOUCH_THROUGH, false)

    fun setRogHudTouchThrough(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_TOUCH_THROUGH, enabled)

    fun getRogHudPowerUnit(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ROG_HUD_POWER_UNIT, ROG_POWER_UNIT_W)

    fun setRogHudPowerUnit(context: Context, service: XposedService?, unit: String) =
        writeStringPref(context, service, KEY_ROG_HUD_POWER_UNIT, unit)

    fun isRogHudShowTime(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_TIME, false)

    fun setRogHudShowTime(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_TIME, show)

    fun isRogHudShowFps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_FPS, true)

    fun setRogHudShowFps(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_FPS, show)

    fun isRogHudShowCpu(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_CPU, true)

    fun setRogHudShowCpu(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_CPU, show)

    fun isRogHudShowCpuFreq(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_CPU_FREQ, false)

    fun setRogHudShowCpuFreq(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_CPU_FREQ, show)

    fun isRogHudShowGpu(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_GPU, true)

    fun setRogHudShowGpu(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_GPU, show)

    fun isRogHudShowGpuFreq(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_GPU_FREQ, false)

    fun setRogHudShowGpuFreq(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_GPU_FREQ, show)

    fun isRogHudShowTemp(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_TEMP, true)

    fun setRogHudShowTemp(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_TEMP, show)

    fun isRogHudShowCpuTemp(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_CPU_TEMP, false)

    fun setRogHudShowCpuTemp(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_CPU_TEMP, show)

    fun isRogHudShowBattery(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_BATTERY, true)

    fun setRogHudShowBattery(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_BATTERY, show)

    fun isRogHudShowPower(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_POWER, true)

    fun setRogHudShowPower(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_POWER, show)

    fun isRogHudShowRam(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ROG_HUD_SHOW_RAM, false)

    fun setRogHudShowRam(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ROG_HUD_SHOW_RAM, show)

    fun getBypassTargetPercent(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_TARGET_PERCENT, 90).coerceIn(20, 100)

    fun setBypassTargetPercent(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_BYPASS_TARGET_PERCENT, pct.coerceIn(20, 100))

    fun getBypassResumeDelta(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_RESUME_DELTA, 3).coerceIn(1, 10)

    fun setBypassResumeDelta(context: Context, service: XposedService?, delta: Int) =
        writeIntPref(context, service, KEY_BYPASS_RESUME_DELTA, delta.coerceIn(1, 10))

    fun getBypassCutoffMode(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_BYPASS_CUTOFF_MODE, BYPASS_MODE_DIRECT_DRIVE)

    fun setBypassCutoffMode(context: Context, service: XposedService?, mode: String) =
        writeStringPref(context, service, KEY_BYPASS_CUTOFF_MODE, mode)

    fun getBypassNormalFullAction(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_BYPASS_NORMAL_FULL_ACTION, NORMAL_FULL_KEEP)

    fun setBypassNormalFullAction(context: Context, service: XposedService?, action: String) =
        writeStringPref(context, service, KEY_BYPASS_NORMAL_FULL_ACTION, action)

    fun isBypassScheduleEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BYPASS_SCHEDULE_ENABLED, false)

    fun setBypassScheduleEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BYPASS_SCHEDULE_ENABLED, enabled)

    fun getBypassScheduleStartHour(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_SCHEDULE_START_HOUR, 0).coerceIn(0, 23)

    fun setBypassScheduleStartHour(context: Context, service: XposedService?, hour: Int) =
        writeIntPref(context, service, KEY_BYPASS_SCHEDULE_START_HOUR, hour.coerceIn(0, 23))

    fun getBypassScheduleEndHour(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_SCHEDULE_END_HOUR, 6).coerceIn(0, 23)

    fun setBypassScheduleEndHour(context: Context, service: XposedService?, hour: Int) =
        writeIntPref(context, service, KEY_BYPASS_SCHEDULE_END_HOUR, hour.coerceIn(0, 23))

    fun getBypassScheduleTargetPercent(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_SCHEDULE_TARGET_PERCENT, 80).coerceIn(20, 100)

    fun setBypassScheduleTargetPercent(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_BYPASS_SCHEDULE_TARGET_PERCENT, pct.coerceIn(20, 100))

    fun getBypassScheduleMode(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_BYPASS_SCHEDULE_MODE, BYPASS_MODE_INPUT_SUSPEND)

    fun setBypassScheduleMode(context: Context, service: XposedService?, mode: String) =
        writeStringPref(context, service, KEY_BYPASS_SCHEDULE_MODE, mode)

    fun parseBypassScheduleRules(json: String?): List<BypassScheduleRule> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            val list = ArrayList<BypassScheduleRule>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { "rule_$i" }
                val enabled = obj.optBoolean("enabled", true)
                val startMinute = if (obj.has("startMinute")) {
                    obj.optInt("startMinute", 0)
                } else {
                    obj.optInt("startHour", 0) * 60
                }.coerceIn(0, 1439)
                val endMinute = if (obj.has("endMinute")) {
                    obj.optInt("endMinute", 360)
                } else {
                    obj.optInt("endHour", 6) * 60
                }.coerceIn(0, 1439)
                val targetPercent = obj.optInt("targetPercent", 80).coerceIn(20, 100)
                val resumeDelta = obj.optInt("resumeDelta", 3).coerceIn(1, 10)
                val rawMode = obj.optString("mode", BYPASS_MODE_INPUT_SUSPEND)
                val mode = when (rawMode) {
                    BYPASS_MODE_DIRECT_DRIVE, BYPASS_MODE_INPUT_SUSPEND, BYPASS_MODE_NORMAL -> rawMode
                    else -> BYPASS_MODE_DIRECT_DRIVE
                }
                val rawFull = obj.optString("normalFullAction", NORMAL_FULL_KEEP)
                val normalFullAction = when (rawFull) {
                    NORMAL_FULL_KEEP, NORMAL_FULL_DIRECT, NORMAL_FULL_SUSPEND -> rawFull
                    else -> NORMAL_FULL_KEEP
                }
                list.add(
                    BypassScheduleRule(
                        id = id,
                        enabled = enabled,
                        startMinute = startMinute,
                        endMinute = endMinute,
                        targetPercent = targetPercent,
                        resumeDelta = resumeDelta,
                        mode = mode,
                        normalFullAction = normalFullAction,
                    ),
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun serializeBypassScheduleRules(rules: List<BypassScheduleRule>): String {
        val arr = JSONArray()
        for (rule in rules) {
            arr.put(
                JSONObject().apply {
                    put("id", rule.id)
                    put("enabled", rule.enabled)
                    put("startMinute", rule.startMinute.coerceIn(0, 1439))
                    put("endMinute", rule.endMinute.coerceIn(0, 1439))
                    put("targetPercent", rule.targetPercent.coerceIn(20, 100))
                    put("resumeDelta", rule.resumeDelta.coerceIn(1, 10))
                    put("mode", rule.mode)
                    put("normalFullAction", rule.normalFullAction)
                },
            )
        }
        return arr.toString()
    }

    fun getBypassScheduleRules(context: Context, service: XposedService?): List<BypassScheduleRule> {
        val raw = readStringPref(context, service, KEY_BYPASS_SCHEDULE_RULES, "")
        if (raw.isNotBlank()) {
            return parseBypassScheduleRules(raw)
        }
        // Migrate legacy single schedule window if present
        if (isBypassScheduleEnabled(context, service)) {
            return listOf(
                BypassScheduleRule(
                    id = "legacy_1",
                    enabled = true,
                    startMinute = getBypassScheduleStartHour(context, service) * 60,
                    endMinute = getBypassScheduleEndHour(context, service) * 60,
                    targetPercent = getBypassScheduleTargetPercent(context, service),
                    resumeDelta = getBypassResumeDelta(context, service),
                    mode = getBypassScheduleMode(context, service),
                    normalFullAction = NORMAL_FULL_KEEP,
                ),
            )
        }
        return emptyList()
    }

    fun setBypassScheduleRules(context: Context, service: XposedService?, rules: List<BypassScheduleRule>) {
        writeStringPref(context, service, KEY_BYPASS_SCHEDULE_RULES, serializeBypassScheduleRules(rules))
    }

    fun triggerBypassNodeRecheck(context: Context, service: XposedService?) {
        writeStringPref(context, service, KEY_BYPASS_NODE_RECHECK_TS, System.currentTimeMillis().toString())
    }

    fun isBypassLinkNativeSwitch(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BYPASS_LINK_NATIVE_SWITCH, true)

    fun setBypassLinkNativeSwitch(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BYPASS_LINK_NATIVE_SWITCH, enabled)

    fun getBypassLinkNativeTarget(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_LINK_NATIVE_TARGET, 60).coerceIn(50, 80)

    fun setBypassLinkNativeTarget(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_BYPASS_LINK_NATIVE_TARGET, pct.coerceIn(50, 80))

    fun isExtraKsuHideJailbreakEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_EXTRA_KSU_HIDE_JAILBREAK, false)

    fun setExtraKsuHideJailbreakEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_EXTRA_KSU_HIDE_JAILBREAK, enabled)

    fun isSbMarqueeEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_MARQUEE_ENABLED, false)

    fun setSbMarqueeEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_MARQUEE_ENABLED, enabled)

    fun getSbMarqueeText(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_MARQUEE_TEXT, "")

    fun setSbMarqueeText(context: Context, service: XposedService?, text: String) =
        writeStringPref(context, service, KEY_SB_MARQUEE_TEXT, text.take(600))

    fun getSbMarqueeDirection(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_SB_MARQUEE_DIRECTION, SB_MARQUEE_DIR_RTL)
        return if (raw == SB_MARQUEE_DIR_LTR) SB_MARQUEE_DIR_LTR else SB_MARQUEE_DIR_RTL
    }

    fun setSbMarqueeDirection(context: Context, service: XposedService?, dir: String) {
        val clean = if (dir == SB_MARQUEE_DIR_LTR) SB_MARQUEE_DIR_LTR else SB_MARQUEE_DIR_RTL
        writeStringPref(context, service, KEY_SB_MARQUEE_DIRECTION, clean)
    }

    fun getSbMarqueeSpeedDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_MARQUEE_SPEED_DP, 35).coerceIn(5, 150)

    fun setSbMarqueeSpeedDp(context: Context, service: XposedService?, speedDp: Int) =
        writeIntPref(context, service, KEY_SB_MARQUEE_SPEED_DP, speedDp.coerceIn(5, 150))

    fun getSbMarqueeTextSp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_MARQUEE_TEXT_SP, 11).coerceIn(8, 18)

    fun setSbMarqueeTextSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_SB_MARQUEE_TEXT_SP, sp.coerceIn(8, 18))

    fun getSbMarqueeFontWeight(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_MARQUEE_FONT_WEIGHT, 600).coerceIn(200, 900)

    fun setSbMarqueeFontWeight(context: Context, service: XposedService?, weight: Int) =
        writeIntPref(context, service, KEY_SB_MARQUEE_FONT_WEIGHT, weight.coerceIn(200, 900))

    fun getSbMarqueeOffsetYDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_MARQUEE_OFFSET_Y_DP, 0).coerceIn(-16, 40)

    fun setSbMarqueeOffsetYDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_MARQUEE_OFFSET_Y_DP, dp.coerceIn(-16, 40))

    fun getSbMarqueeAlphaPct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_MARQUEE_ALPHA_PCT, 95).coerceIn(30, 100)

    fun setSbMarqueeAlphaPct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_SB_MARQUEE_ALPHA_PCT, pct.coerceIn(30, 100))

    fun getSbMarqueeColorHex(context: Context, service: XposedService?): String =
        normalizeColorHex(readStringPref(context, service, KEY_SB_MARQUEE_COLOR_HEX, ""))

    fun setSbMarqueeColorHex(context: Context, service: XposedService?, hex: String) =
        writeStringPref(context, service, KEY_SB_MARQUEE_COLOR_HEX, normalizeColorHex(hex))

    fun getSbMarqueeRgbMode(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_SB_MARQUEE_RGB_MODE, SB_RGB_OFF)
        return if (raw == SB_RGB_AUTO) SB_RGB_AUTO else SB_RGB_OFF
    }

    fun setSbMarqueeRgbMode(context: Context, service: XposedService?, mode: String) {
        val clean = if (mode == SB_RGB_AUTO) SB_RGB_AUTO else SB_RGB_OFF
        writeStringPref(context, service, KEY_SB_MARQUEE_RGB_MODE, clean)
    }

    fun getSbMarqueeRgbSpeed(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_MARQUEE_RGB_SPEED, 5).coerceIn(1, 10)

    fun setSbMarqueeRgbSpeed(context: Context, service: XposedService?, speed: Int) =
        writeIntPref(context, service, KEY_SB_MARQUEE_RGB_SPEED, speed.coerceIn(1, 10))

    fun getSbLeftTextSp(context: Context, service: XposedService?): Int {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val raw = when {
            remote != null && remote.contains(KEY_SB_LEFT_TEXT_SP) -> remote.getInt(KEY_SB_LEFT_TEXT_SP, 9)
            local.contains(KEY_SB_LEFT_TEXT_SP) -> local.getInt(KEY_SB_LEFT_TEXT_SP, 9)
            else -> getSbSubTextSp(context, service)
        }
        return raw.coerceIn(7, 18)
    }

    fun setSbLeftTextSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_SB_LEFT_TEXT_SP, sp.coerceIn(7, 18))

    fun getSbRightTextSp(context: Context, service: XposedService?): Int {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val raw = when {
            remote != null && remote.contains(KEY_SB_RIGHT_TEXT_SP) -> remote.getInt(KEY_SB_RIGHT_TEXT_SP, 9)
            local.contains(KEY_SB_RIGHT_TEXT_SP) -> local.getInt(KEY_SB_RIGHT_TEXT_SP, 9)
            else -> getSbSubTextSp(context, service)
        }
        return raw.coerceIn(7, 18)
    }

    fun setSbRightTextSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_SB_RIGHT_TEXT_SP, sp.coerceIn(7, 18))

    fun getSbLeftFontWeight(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LEFT_FONT_WEIGHT, 500).coerceIn(200, 900)

    fun setSbLeftFontWeight(context: Context, service: XposedService?, weight: Int) =
        writeIntPref(context, service, KEY_SB_LEFT_FONT_WEIGHT, weight.coerceIn(200, 900))

    fun getSbRightFontWeight(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_RIGHT_FONT_WEIGHT, 500).coerceIn(200, 900)

    fun setSbRightFontWeight(context: Context, service: XposedService?, weight: Int) =
        writeIntPref(context, service, KEY_SB_RIGHT_FONT_WEIGHT, weight.coerceIn(200, 900))

    fun getSbLockLeftFontWeight(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LOCK_LEFT_FONT_WEIGHT, 500).coerceIn(200, 900)

    fun setSbLockLeftFontWeight(context: Context, service: XposedService?, weight: Int) =
        writeIntPref(context, service, KEY_SB_LOCK_LEFT_FONT_WEIGHT, weight.coerceIn(200, 900))

    fun normalizeColorHex(raw: String): String {
        val trimmed = raw.trim().removePrefix("#").uppercase()
        if (trimmed.isEmpty()) return ""
        val valid = (trimmed.length == 6 || trimmed.length == 8) &&
            trimmed.all { it in '0'..'9' || it in 'A'..'F' }
        return if (valid) "#$trimmed" else ""
    }

    fun getSbLeftOffsetYDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LEFT_OFFSET_Y_DP, 0).coerceIn(-10, 12)

    fun setSbLeftOffsetYDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_LEFT_OFFSET_Y_DP, dp.coerceIn(-10, 12))

    fun getSbLeftOffsetXDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LEFT_OFFSET_X_DP, 0).coerceIn(-20, 24)

    fun setSbLeftOffsetXDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_LEFT_OFFSET_X_DP, dp.coerceIn(-20, 24))

    fun getSbRightOffsetYDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_RIGHT_OFFSET_Y_DP, 0).coerceIn(-10, 12)

    fun setSbRightOffsetYDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_RIGHT_OFFSET_Y_DP, dp.coerceIn(-10, 12))

    fun getSbRightOffsetXDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_RIGHT_OFFSET_X_DP, 0).coerceIn(-24, 20)

    fun setSbRightOffsetXDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_RIGHT_OFFSET_X_DP, dp.coerceIn(-24, 20))

    fun getSbLockLeftContent(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_LOCK_LEFT_CONTENT, SB_CONTENT_NONE)

    fun setSbLockLeftContent(context: Context, service: XposedService?, mode: String) {
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LOCK_LEFT_CONTENT, mode).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LOCK_LEFT_CONTENT, mode)?.apply()
    }

    fun getSbLockLeftCustomText(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SB_LOCK_LEFT_CUSTOM_TEXT, "")

    fun setSbLockLeftCustomText(context: Context, service: XposedService?, text: String) {
        val clean = text.trim()
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LOCK_LEFT_CUSTOM_TEXT, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LOCK_LEFT_CUSTOM_TEXT, clean)?.apply()
    }

    fun getSbLockLeftColorHex(context: Context, service: XposedService?): String =
        normalizeColorHex(readStringPref(context, service, KEY_SB_LOCK_LEFT_COLOR_HEX, ""))

    fun setSbLockLeftColorHex(context: Context, service: XposedService?, hex: String) {
        val clean = normalizeColorHex(hex)
        getLocalMirrorPrefs(context).edit().putString(KEY_SB_LOCK_LEFT_COLOR_HEX, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SB_LOCK_LEFT_COLOR_HEX, clean)?.apply()
    }

    fun getSbLockLeftTextSp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LOCK_LEFT_TEXT_SP, 13).coerceIn(9, 20)

    fun setSbLockLeftTextSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_SB_LOCK_LEFT_TEXT_SP, sp.coerceIn(9, 20))

    fun getSbLockLeftOffsetYDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LOCK_LEFT_OFFSET_Y_DP, 0).coerceIn(-12, 12)

    fun setSbLockLeftOffsetYDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_LOCK_LEFT_OFFSET_Y_DP, dp.coerceIn(-12, 12))

    fun getSbLockLeftOffsetXDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_SB_LOCK_LEFT_OFFSET_X_DP, 0).coerceIn(-16, 32)

    fun setSbLockLeftOffsetXDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_SB_LOCK_LEFT_OFFSET_X_DP, dp.coerceIn(-16, 32))

    fun isHeadsUpAllowCalls(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_HEADSUP_ALLOW_CALLS, true)

    fun setHeadsUpAllowCalls(context: Context, service: XposedService?, allow: Boolean) =
        writeBoolPref(context, service, KEY_HEADSUP_ALLOW_CALLS, allow)

    fun getHeadsUpBlockList(context: Context, service: XposedService?): Set<String> {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val raw = when {
            remote != null && remote.contains(KEY_HEADSUP_BLOCK_LIST) ->
                remote.getString(KEY_HEADSUP_BLOCK_LIST, "")
            else ->
                local.getString(KEY_HEADSUP_BLOCK_LIST, "")
        }
        return parsePackageSet(raw)
    }

    fun setHeadsUpBlockList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.asSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_HEADSUP_BLOCK_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_HEADSUP_BLOCK_LIST, encoded)?.apply()
    }

    private fun readBoolPref(context: Context, service: XposedService?, key: String, default: Boolean): Boolean {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(key) -> remote.getBoolean(key, default)
            else -> local.getBoolean(key, default)
        }
    }

    private fun writeBoolPref(context: Context, service: XposedService?, key: String, value: Boolean) {
        getLocalMirrorPrefs(context).edit().putBoolean(key, value).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(key, value)?.apply()
    }

    fun isCtsGestureHold(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_GESTURE_HOLD, true)

    fun setCtsGestureHold(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_GESTURE_HOLD, enabled)

    fun isCtsCornerSwipe(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_CORNER_SWIPE, true)

    fun setCtsCornerSwipe(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_CORNER_SWIPE, enabled)

    fun isCtsPowerGemini(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_POWER_GEMINI, true)

    fun setCtsPowerGemini(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_POWER_GEMINI, enabled)

    fun isCtsLiveTranslate(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_LIVE_TRANSLATE, true)

    fun setCtsLiveTranslate(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_LIVE_TRANSLATE, enabled)

    fun isCtsDeviceSpoof(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_DEVICE_SPOOF, false)

    fun setCtsDeviceSpoof(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_DEVICE_SPOOF, enabled)

    fun getCtsTriggerDelayMs(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_CTS_TRIGGER_DELAY_MS, 0).coerceIn(0, 1000)

    fun setCtsTriggerDelayMs(context: Context, service: XposedService?, delayMs: Int) =
        writeIntPref(context, service, KEY_CTS_TRIGGER_DELAY_MS, delayMs.coerceIn(0, 1000))

    fun requestTriggerCts(service: XposedService?, entrypoint: Int = 1): Boolean {
        val remote = getRemotePrefs(service)
        if (!isSystemScopeGranted(service) || remote == null) return false
        val token = "$entrypoint|${System.currentTimeMillis()}"
        return runCatching {
            remote.edit().putString(KEY_CTS_TRIGGER_REQUEST, token).commit()
        }.getOrDefault(false)
    }

    fun isWifiFlowShowWifi(context: Context, service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_WIFI_FLOW_SHOW_WIFI) ->
                remote.getBoolean(KEY_WIFI_FLOW_SHOW_WIFI, true)
            else ->
                local.getBoolean(KEY_WIFI_FLOW_SHOW_WIFI, true)
        }
    }

    fun setWifiFlowShowWifi(context: Context, service: XposedService?, enabled: Boolean) {
        getLocalMirrorPrefs(context).edit().putBoolean(KEY_WIFI_FLOW_SHOW_WIFI, enabled).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(KEY_WIFI_FLOW_SHOW_WIFI, enabled)?.apply()
    }

    fun isWifiFlowShowMobile(context: Context, service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_WIFI_FLOW_SHOW_MOBILE) ->
                remote.getBoolean(KEY_WIFI_FLOW_SHOW_MOBILE, true)
            else ->
                local.getBoolean(KEY_WIFI_FLOW_SHOW_MOBILE, true)
        }
    }

    fun setWifiFlowShowMobile(context: Context, service: XposedService?, enabled: Boolean) {
        getLocalMirrorPrefs(context).edit().putBoolean(KEY_WIFI_FLOW_SHOW_MOBILE, enabled).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(KEY_WIFI_FLOW_SHOW_MOBILE, enabled)?.apply()
    }

    fun getWifiFlowPeriodMode(context: Context, service: XposedService?): String {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val raw = when {
            remote != null && remote.contains(KEY_WIFI_FLOW_PERIOD_MODE) ->
                remote.getString(KEY_WIFI_FLOW_PERIOD_MODE, WIFI_FLOW_PERIOD_BOTH)
            else ->
                local.getString(KEY_WIFI_FLOW_PERIOD_MODE, WIFI_FLOW_PERIOD_BOTH)
        }
        return if (raw == WIFI_FLOW_PERIOD_TODAY) WIFI_FLOW_PERIOD_TODAY else WIFI_FLOW_PERIOD_BOTH
    }

    fun setWifiFlowPeriodMode(context: Context, service: XposedService?, mode: String) {
        val safe = if (mode == WIFI_FLOW_PERIOD_TODAY) WIFI_FLOW_PERIOD_TODAY else WIFI_FLOW_PERIOD_BOTH
        getLocalMirrorPrefs(context).edit().putString(KEY_WIFI_FLOW_PERIOD_MODE, safe).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_WIFI_FLOW_PERIOD_MODE, safe)?.apply()
    }

    fun isOtaBlockSpaceNotif(context: Context, service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_OTA_BLOCK_SPACE_NOTIF) ->
                remote.getBoolean(KEY_OTA_BLOCK_SPACE_NOTIF, false)
            else ->
                local.getBoolean(KEY_OTA_BLOCK_SPACE_NOTIF, false)
        }
    }

    fun setOtaBlockSpaceNotif(context: Context, service: XposedService?, enabled: Boolean) {
        getLocalMirrorPrefs(context).edit().putBoolean(KEY_OTA_BLOCK_SPACE_NOTIF, enabled).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(KEY_OTA_BLOCK_SPACE_NOTIF, enabled)?.apply()
    }

    fun isOtaBlockDeviceNotif(context: Context, service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_OTA_BLOCK_DEVICE_NOTIF) ->
                remote.getBoolean(KEY_OTA_BLOCK_DEVICE_NOTIF, false)
            else ->
                local.getBoolean(KEY_OTA_BLOCK_DEVICE_NOTIF, false)
        }
    }

    fun setOtaBlockDeviceNotif(context: Context, service: XposedService?, enabled: Boolean) {
        getLocalMirrorPrefs(context).edit().putBoolean(KEY_OTA_BLOCK_DEVICE_NOTIF, enabled).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(KEY_OTA_BLOCK_DEVICE_NOTIF, enabled)?.apply()
    }

    /**
     * Triggers ForceStopBridgeHook inside system_server via RemotePreferences.
     * Returns true if the request was dispatched to system_server; false if system scope is not granted.
     */
    fun requestForceStop(
        service: XposedService?,
        packages: List<String>,
    ): Boolean {
        val clean = packages.filter { it.isNotBlank() }.distinct()
        if (clean.isEmpty()) return false
        val remote = getRemotePrefs(service) ?: return false
        val canHandle = isSystemScopeGranted(service) ||
            (clean.size == 1 && clean[0] == FeatureRegistry.PKG_SYSTEMUI && isSystemUiScopeGranted(service))
        if (!canHandle) return false
        val token = "${clean.joinToString(",")}|${System.currentTimeMillis()}"
        return runCatching {
            remote.edit().putString(KEY_FORCE_STOP_REQUEST, token).commit()
        }.getOrDefault(false)
    }

    /**
     * Broadcasts a one-time diagnostic probe nonce via RemotePreferences so all active hooked
     * processes report their runtime hook health back to [DiagnosticsProvider].
     */
    fun dispatchDiagnosticProbe(
        service: XposedService?,
        nonce: String,
        inspectFeatureIds: Set<String> = emptySet(),
    ): Boolean {
        val remote = getRemotePrefs(service) ?: return false
        val inspectPart = inspectFeatureIds
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .sorted()
            .joinToString(",")
        val token = if (inspectPart.isNotEmpty()) {
            "$nonce|${System.currentTimeMillis()}|$inspectPart"
        } else {
            "$nonce|${System.currentTimeMillis()}"
        }
        return runCatching {
            remote.edit().putString(KEY_DIAG_PROBE_REQUEST, token).commit()
        }.getOrDefault(false)
    }

    fun isAutoEnableShowTouchesOnBoot(context: Context, service: XposedService?): Boolean {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT) ->
                remote.getBoolean(KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT, false)
            else ->
                local.getBoolean(KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT, false)
        }
    }

    fun setAutoEnableShowTouchesOnBoot(
        context: Context,
        service: XposedService?,
        enabled: Boolean,
    ) {
        getLocalMirrorPrefs(context).edit().putBoolean(KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT, enabled).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT, enabled)?.apply()
    }

    fun isSysNotifUnlockSettings(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_UNLOCK_SETTINGS, true)

    fun setSysNotifUnlockSettings(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_UNLOCK_SETTINGS, enabled)

    fun isSysNotifBlockDevMode(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_BLOCK_DEV_MODE, true)

    fun setSysNotifBlockDevMode(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_BLOCK_DEV_MODE, enabled)

    fun isSysNotifBlockUsb(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_BLOCK_USB, false)

    fun setSysNotifBlockUsb(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_BLOCK_USB, enabled)

    fun isSysNotifBlockBgOverlay(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_BLOCK_BG_OVERLAY, false)

    fun setSysNotifBlockBgOverlay(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_BLOCK_BG_OVERLAY, enabled)

    fun isSysNotifBlockVpnNetwork(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_BLOCK_VPN_NETWORK, false)

    fun setSysNotifBlockVpnNetwork(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_BLOCK_VPN_NETWORK, enabled)

    fun isSysNotifBlockVivoAlerts(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_BLOCK_VIVO_ALERTS, false)

    fun setSysNotifBlockVivoAlerts(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_BLOCK_VIVO_ALERTS, enabled)

    fun isSysNotifProtectCritical(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SYSNOTIF_PROTECT_CRITICAL, true)

    fun setSysNotifProtectCritical(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SYSNOTIF_PROTECT_CRITICAL, enabled)

    fun getSysNotifBlockedPackages(context: Context, service: XposedService?): Set<String> {
        val raw = readStringPref(context, service, KEY_SYSNOTIF_BLOCKED_PACKAGES, "")
        return parsePackageSet(raw)
    }

    fun setSysNotifBlockedPackages(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_SYSNOTIF_BLOCKED_PACKAGES, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SYSNOTIF_BLOCKED_PACKAGES, encoded)?.apply()
    }

    fun getSysNotifBlockedChannels(context: Context, service: XposedService?): Set<String> {
        val raw = readStringPref(context, service, KEY_SYSNOTIF_BLOCKED_CHANNELS, "")
        return parseLineSet(raw)
    }

    fun setSysNotifBlockedChannels(context: Context, service: XposedService?, channels: Set<String>) {
        val encoded = channels.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString("\n")
        getLocalMirrorPrefs(context).edit().putString(KEY_SYSNOTIF_BLOCKED_CHANNELS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SYSNOTIF_BLOCKED_CHANNELS, encoded)?.apply()
    }

    fun getSysNotifBlockedKeywords(context: Context, service: XposedService?): Set<String> {
        val raw = readStringPref(context, service, KEY_SYSNOTIF_BLOCKED_KEYWORDS, "")
        return parseLineSet(raw)
    }

    fun setSysNotifBlockedKeywords(context: Context, service: XposedService?, keywords: Set<String>) {
        val encoded = keywords.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString("\n")
        getLocalMirrorPrefs(context).edit().putString(KEY_SYSNOTIF_BLOCKED_KEYWORDS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_SYSNOTIF_BLOCKED_KEYWORDS, encoded)?.apply()
    }

    fun getAiBtnAction(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_AI_BTN_ACTION, AI_ACTION_NOTIF_HISTORY)

    fun setAiBtnAction(context: Context, service: XposedService?, action: String) {
        getLocalMirrorPrefs(context).edit().putString(KEY_AI_BTN_ACTION, action).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_AI_BTN_ACTION, action)?.apply()
    }

    fun getAiBtnCustomPkg(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_AI_BTN_CUSTOM_PKG, "")

    fun setAiBtnCustomPkg(context: Context, service: XposedService?, pkg: String) {
        val clean = pkg.trim()
        getLocalMirrorPrefs(context).edit().putString(KEY_AI_BTN_CUSTOM_PKG, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_AI_BTN_CUSTOM_PKG, clean)?.apply()
    }

    fun parseLineSet(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return raw.split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    private fun readStringPref(
        context: Context,
        service: XposedService?,
        key: String,
        defaultValue: String,
    ): String {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        return when {
            remote != null && remote.contains(key) -> remote.getString(key, defaultValue) ?: defaultValue
            else -> local.getString(key, defaultValue) ?: defaultValue
        }
    }

    fun isFeatureHookReady(service: XposedService?, feature: HookFeature): Boolean {
        if (!feature.requiresLsposed) return true
        if (service == null) return false
        val scopes = getGrantedScopes(service)
        return if (feature.targetPackage == FeatureRegistry.PKG_SYSTEM) {
            scopes.contains("system") || scopes.contains("android")
        } else {
            scopes.contains(feature.targetPackage)
        }
    }

    fun loadUiSettings(context: Context): AppUiSettings {
        val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
        return AppUiSettings(
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key)),
            useMonet = prefs.getBoolean(KEY_USE_MONET, true),
            language = AppLanguage.fromKey(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.key)),
            uiScalePercent = prefs.getInt(KEY_UI_SCALE_PERCENT, 100).coerceIn(75, 125),
            autoCheckUpdate = prefs.getBoolean(KEY_AUTO_CHECK_UPDATE, true),
        )
    }

    fun saveAutoCheckUpdate(context: Context, enabled: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_CHECK_UPDATE, enabled).apply()
    }

    fun saveUiScalePercent(context: Context, percent: Int) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putInt(KEY_UI_SCALE_PERCENT, percent.coerceIn(75, 125)).apply()
    }

    fun saveThemeMode(context: Context, mode: ThemeMode) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_THEME_MODE, mode.key).apply()
    }

    fun saveUseMonet(context: Context, useMonet: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_USE_MONET, useMonet).apply()
    }

    fun saveLanguage(context: Context, language: AppLanguage) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_LANGUAGE, language.key).apply()
    }

    private fun seenBadgesPrefsKey(): String =
        "$KEY_SEEN_BADGES_PREFIX${com.originhooks.app.BuildConfig.VERSION_CODE}"

    fun loadSeenBadgeFeatureIds(context: Context): Set<String> {
        val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getStringSet(seenBadgesPrefsKey(), emptySet())?.toSet().orEmpty()
    }

    fun markBadgeSeen(context: Context, featureId: String): Set<String> {
        val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
        val key = seenBadgesPrefsKey()
        val updated = prefs.getStringSet(key, emptySet())?.toMutableSet() ?: mutableSetOf()
        updated.add(featureId)
        prefs.edit().putStringSet(key, updated).apply()
        return updated.toSet()
    }

    fun setFeatureEnabled(
        context: Context,
        service: XposedService?,
        featureId: String,
        enabled: Boolean,
    ) {
        val key = featureEnabledKey(featureId)
        getLocalMirrorPrefs(context).edit().putBoolean(key, enabled).apply()
        getRemotePrefs(service)?.edit()?.putBoolean(key, enabled)?.apply()
        if (featureId == FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER) {
            TouchDotStorage.sendReloadBroadcast(context)
        }
    }

    fun loadFeatureStates(
        context: Context,
        service: XposedService?,
    ): List<FeatureRuntimeState> {
        val remotePrefs = getRemotePrefs(service)
        val localPrefs = getLocalMirrorPrefs(context)

        return FeatureRegistry.features.map { feature ->
            val ready = isFeatureHookReady(service, feature)
            val key = featureEnabledKey(feature.id)
            val savedEnabled = when {
                remotePrefs != null && remotePrefs.contains(key) ->
                    remotePrefs.getBoolean(key, feature.defaultEnabled)
                else ->
                    localPrefs.getBoolean(key, feature.defaultEnabled)
            }
            FeatureRuntimeState(
                feature = feature,
                isHookConfirmed = ready,
                isEnabled = ready && savedEnabled,
            )
        }
    }
}
