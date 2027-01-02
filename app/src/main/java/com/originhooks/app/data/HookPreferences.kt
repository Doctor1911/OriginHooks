package com.originhooks.app.data

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.FeatureUnavailableReason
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
    private const val KEY_PENDING_APPLY_FEATURE_IDS = "pending_apply_feature_ids"
    private const val KEY_PENDING_APPLY_BOOT_COUNT = "pending_apply_boot_count"
    // Hooks whose pref listener applies toggles immediately without a process restart.
    private val LIVE_APPLY_FEATURE_IDS = setOf(
        FeatureRegistry.FEATURE_SMARTSHOT_KEEP_SHOW_TOUCHES,
        FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER,
        FeatureRegistry.FEATURE_DISABLE_BG_NET_RESTRICT,
        FeatureRegistry.FEATURE_HIDE_DEV_MODE_NOTIF,
        FeatureRegistry.FEATURE_CLIPBOARD_OVERLAY,
        FeatureRegistry.FEATURE_UNLOCK_THIRD_PARTY_LAUNCHER,
        FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS,
        FeatureRegistry.FEATURE_COMPACT_CALL_BANNER,
        FeatureRegistry.FEATURE_DISABLE_FLAG_SECURE,
        FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT,
        FeatureRegistry.FEATURE_VIVO_PRIVACY_CONTROL,
        FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK,
        FeatureRegistry.FEATURE_ISLAND_ALL_APPS,
        FeatureRegistry.FEATURE_HIDE_ROTATION_SUGGESTION,
        FeatureRegistry.FEATURE_KEEP_LOCKSCREEN_NOTIF,
        FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR,
        FeatureRegistry.FEATURE_ROG_REALTIME_HUD,
        FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF,
        FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE,
        FeatureRegistry.FEATURE_DISABLE_HDR_BOOST,
        FeatureRegistry.FEATURE_VIDEO_DISPLAY_ENHANCE,
        FeatureRegistry.FEATURE_RANDOM_PIN_PAD,
        FeatureRegistry.FEATURE_STATUS_BAR_DOUBLE_TAP,
        FeatureRegistry.FEATURE_CLEAN_PACKAGE_INSTALLER,
        FeatureRegistry.FEATURE_CRT_SCREEN_OFF,
        FeatureRegistry.FEATURE_LAUNCHER_GENIE_ANIM,
        FeatureRegistry.FEATURE_KEYGUARD_ELASTIC_BOUNCER,
        FeatureRegistry.FEATURE_CORE_PATCH,
        FeatureRegistry.FEATURE_INSTALLER_LOCKER,
        FeatureRegistry.FEATURE_POWER_MENU_PLUS,
        FeatureRegistry.FEATURE_AOSP_POWER_MENU,
        FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF,
        FeatureRegistry.FEATURE_MUSIC_COVER_FLIP,
        FeatureRegistry.FEATURE_SAFE_MEDIA_VOLUME_UNLOCK,
        FeatureRegistry.FEATURE_ISLAND_SYSTEM_EVENTS,
        FeatureRegistry.FEATURE_ISLAND_GLOW,
        FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC,
        FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP,
        FeatureRegistry.FEATURE_ISLAND_LOCK,
        FeatureRegistry.FEATURE_YANDEX_MAPS_ISLAND,
        FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL,
        FeatureRegistry.FEATURE_AOSP_VOLUME_BAR,
        FeatureRegistry.FEATURE_POP_OUT_BUTTONS,
        FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER,
        FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER,
        FeatureRegistry.FEATURE_CC_MEDIA_ART_FILL,
        FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK,
        FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX,
        FeatureRegistry.FEATURE_REFRESH_RATE_LOCK,
        FeatureRegistry.FEATURE_RECENTS_RAM_INFO,
    )
    const val KEY_DIAG_PROBE_REQUEST = "diag_probe_request"
    const val KEY_POWER_SLIDER_ENABLED = "power_slider_enabled"
    const val KEY_POWER_SLIDER_TEXT = "power_slider_text"
    const val KEY_POWER_MENU_STYLE = "power_menu_style"
    const val POWER_MENU_STYLE_PLUS = "plus"
    const val POWER_MENU_STYLE_AOSP = "aosp"
    const val DEFAULT_POWER_SLIDER_TEXT = "Soft Reboot"
    const val KEY_POWER_SLIDER_BELOW_REBOOT = "power_slider_below_reboot"
    const val KEY_POWER_SPACING_ENABLED = "power_spacing_enabled"
    const val KEY_POWER_LONG_PRESS_ENABLED = "power_long_press_enabled"
    const val KEY_POWER_HIDE_SOS = "power_hide_sos"
    const val KEY_POWER_AOSP_MENU_ENABLED = "power_aosp_menu_enabled"
    const val KEY_SIGNAL_STACK_HIDE_TYPE = "signal_stack_hide_type"
    const val KEY_SIGNAL_STACK_TYPE_SCALE = "signal_stack_type_scale"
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
    const val KEY_CTS_VOICE_MATCH_UNLOCK = "cts_voice_match_unlock"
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
    const val KEY_WB_APP_FILTER_MODE = "wb_app_filter_mode"
    const val KEY_WB_BLACKLIST_PACKAGES = "wb_blacklist_packages"
    const val KEY_WB_WHITELIST_PACKAGES = "wb_whitelist_packages"
    const val WB_FILTER_ALL = "all"
    const val WB_FILTER_BLACKLIST = "blacklist"
    const val WB_FILTER_WHITELIST = "whitelist"
    const val KEY_LOW_BATT_CAMERA = "low_batt_camera"
    const val KEY_LOW_BATT_FLASHLIGHT = "low_batt_flashlight"
    const val KEY_LOW_BATT_WORKBENCH = "low_batt_workbench"
    const val KEY_LOW_BATT_AOD = "low_batt_aod"
    const val KEY_LOW_BATT_SYSUI_DIALOG = "low_batt_sysui_dialog"
    const val KEY_VDE_UNLOCK_SDR2HDR = "vde_unlock_sdr2hdr"
    const val KEY_VDE_UNLOCK_NOVA_MEMC = "vde_unlock_nova_memc"
    const val KEY_VDE_UNLOCK_NOVA_AISR = "vde_unlock_nova_aisr"
    const val KEY_VDE_IGNORE_DANMAKU = "vde_ignore_danmaku"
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
    const val KEY_ISLAND_SYSTEM_APPS = "island_system_apps"
    const val KEY_ISLAND_APP_LIST = "island_app_list"
    const val KEY_ISLAND_DURATION_SEC = "island_duration_sec"
    const val KEY_ISLAND_MUSIC_ENABLED = "island_music_enabled"
    const val KEY_ISLAND_MUSIC_LOCKSCREEN = "island_music_lockscreen"
    const val KEY_ISLAND_MUSIC_BLACKLIST = "island_music_blacklist"
    const val KEY_ISLAND_LIVE_EVENTS = "island_live_events"
    const val KEY_ISLAND_DOWNLOADS_ENABLED = "island_downloads_enabled"
    const val KEY_ISLAND_DOWNLOAD_PERCENT_OUTSIDE = "island_download_percent_outside"
    const val KEY_ISLAND_DOWNLOAD_EXIT_ANIM = "island_download_exit_anim"
    const val KEY_ISLAND_DOWNLOAD_BLACKLIST = "island_download_blacklist"
    const val KEY_ISLAND_TIMERS_ENABLED = "island_timers_enabled"
    const val KEY_ISLAND_RECORDING_ENABLED = "island_recording_enabled"
    const val KEY_ISLAND_CALLS_ENABLED = "island_calls_enabled"
    const val KEY_ISLAND_TAXI_ENABLED = "island_taxi_enabled"
    const val KEY_ISLAND_OTP_ENABLED = "island_otp_enabled"
    const val KEY_ISLAND_EXPAND_ALL_APPS = "island_expand_all_apps"
    const val KEY_ISLAND_EXPAND_APPS = "island_expand_apps"
    const val KEY_ISLAND_SYS_CHARGING = "island_sys_charging"
    const val KEY_ISLAND_SYS_BLUETOOTH = "island_sys_bluetooth"
    const val KEY_ISLAND_SYS_FLASHLIGHT = "island_sys_flashlight"
    const val KEY_ISLAND_SYS_PRIVACY = "island_sys_privacy"
    const val KEY_ISLAND_SYS_BATTERY_STYLE = "island_sys_battery_style"
    const val ISLAND_SYS_BATTERY_CIRCLE = "circle"
    const val ISLAND_SYS_BATTERY_HORIZONTAL = "horizontal"
    const val ISLAND_SYS_BATTERY_VERTICAL = "vertical"
    const val KEY_ISLAND_SYS_LOW_BATTERY = "island_sys_low_battery"
    const val KEY_ISLAND_SYS_LOW_BATTERY_LEVEL = "island_sys_low_battery_level"
    const val KEY_ISLAND_SYS_BATTERY_PREVIEW_TS = "island_sys_battery_preview_ts"
    const val KEY_ISLAND_OS7_SPRING = "island_os7_spring"
    const val KEY_ISLAND_CONTENT_SWITCH_ANIM = "island_content_switch_anim"
    const val KEY_ISLAND_TIMER_STYLE = "island_timer_style"
    const val ISLAND_TIMER_STYLE_SMOOTH = "smooth"
    const val ISLAND_TIMER_STYLE_CLASSIC = "classic"
    const val KEY_ISLAND_SPRING_PRESET = "island_spring_preset"
    const val KEY_ISLAND_SPRING_SPEED = "island_spring_speed"
    const val KEY_ISLAND_SPRING_BOUNCE = "island_spring_bounce"
    const val KEY_ISLAND_SWIPE_SENSITIVITY = "island_swipe_sensitivity"
    const val KEY_ISLAND_SWIPE_SWITCH = "island_swipe_switch"
    const val KEY_ISLAND_TAP_SIDE_SWITCH = "island_tap_side_switch"
    const val KEY_BOUNCER_ELASTIC_KEY_PRESS = "bouncer_elastic_key_press"
    const val KEY_BOUNCER_ELASTIC_APPEAR = "bouncer_elastic_appear"
    const val KEY_BOUNCER_ELASTIC_STRENGTH = "bouncer_elastic_strength"
    const val ISLAND_SPRING_OS7 = "os7"
    const val ISLAND_SPRING_SNAPPY = "snappy"
    const val ISLAND_SPRING_ELASTIC = "elastic"
    const val KEY_MUSIC_WAVE_BAR_COUNT = "music_wave_bar_count"
    const val KEY_MUSIC_WAVE_BAR_FREQS = "music_wave_bar_freqs"
    const val KEY_MUSIC_WAVE_BAR_COLOR = "music_wave_bar_color"
    const val KEY_MUSIC_WAVE_EXACT_MODE = "music_wave_exact_mode"
    const val KEY_MUSIC_WAVE_BANDWIDTH_PCT = "music_wave_bandwidth_pct"
    const val KEY_MUSIC_WAVE_SENSITIVITY_PCT = "music_wave_sensitivity_pct"
    const val KEY_MUSIC_WAVE_STYLE = "music_wave_style"
    const val KEY_MUSIC_WAVE_DELAY_MS = "music_wave_delay_ms"
    const val KEY_MUSIC_WAVE_MIN_BRIGHTNESS_PCT = "music_wave_min_brightness_pct"
    const val KEY_MUSIC_WAVE_TAP_LAUNCH_APP = "music_wave_tap_launch_app"
    const val KEY_BADGE_ALL_APPS = "badge_all_apps"
    const val KEY_BADGE_APP_LIST = "badge_app_list"
    const val KEY_MULTI_AUDIO_ALL_APPS = "multi_audio_all_apps"
    const val KEY_MULTI_AUDIO_APP_LIST = "multi_audio_app_list"
    const val KEY_HIDE_DEVICE_ADMINS_APP_LIST = "hide_device_admins_app_list"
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
    const val KEY_SB_SHOW_CPU = "sb_show_cpu"
    const val KEY_SB_SHOW_CPU_FREQ = "sb_show_cpu_freq"
    const val KEY_SB_SHOW_GPU = "sb_show_gpu"
    const val KEY_SB_SHOW_FPS = "sb_show_fps"
    const val KEY_SB_TEMP_REFRESH_SEC = "sb_temp_refresh_sec"
    const val KEY_SB_CPU_REFRESH_SEC = "sb_cpu_refresh_sec"
    const val KEY_SB_CPU_FREQ_REFRESH_SEC = "sb_cpu_freq_refresh_sec"
    const val KEY_SB_GPU_REFRESH_SEC = "sb_gpu_refresh_sec"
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

    // Extinguish (True Screen-Off Background Run)
    const val KEY_EXTINGUISH_MODE = "extinguish_mode"
    const val EXTINGUISH_MODE_POWER_OFF = "power_off"
    const val EXTINGUISH_MODE_BRIGHTNESS_NEG1 = "brightness_neg1"
    const val KEY_EXTINGUISH_GAMECUBE_BTN = "extinguish_gamecube_btn"
    const val KEY_PERF_GAMECUBE_BTN = "perf_benchmark_gamecube_btn"
    const val KEY_EXTINGUISH_FLOATING_BTN = "extinguish_floating_btn"
    const val KEY_EXTINGUISH_WAKE_VOLUME = "extinguish_wake_volume"
    const val KEY_EXTINGUISH_TOUCH_LOCK = "extinguish_touch_lock"
    const val KEY_EXTINGUISH_TIMER_MIN = "extinguish_timer_min"
    const val KEY_EXTINGUISH_ACTION_REQUEST = "extinguish_action_request"

    // Atomic Island Styling & Effects (Edge Glow + Aura/Spot Glow + Progress Ring + Expanded BG)
    const val KEY_ISLAND_GLOW_STYLE = "island_glow_style"
    const val ISLAND_GLOW_STYLE_OFF = "off"
    const val ISLAND_GLOW_STYLE_BREATHING = "breathing"
    const val ISLAND_GLOW_STYLE_FLOWING = "flowing"
    const val ISLAND_GLOW_STYLE_STATIC = "static"
    const val ISLAND_GLOW_STYLE_RAINBOW = "rainbow"
    const val ISLAND_GLOW_STYLE_COMET = "comet"
    const val ISLAND_GLOW_STYLE_NEON = "neon"
    const val ISLAND_GLOW_STYLE_PULSE = "pulse"
    const val ISLAND_GLOW_STYLE_AURORA = "aurora"
    const val ISLAND_GLOW_STYLE_MUSIC_BEAT = "music_beat"
    const val ISLAND_GLOW_STYLE_DUAL_COMETS = "dual_comets"
    const val ISLAND_GLOW_STYLE_PRISM_CRYSTAL = "prism_crystal"
    const val ISLAND_GLOW_STYLE_GYRO_GLASS = "gyro_glass"
    const val KEY_ISLAND_GLOW_COLOR_MODE = "island_glow_color_mode"
    const val ISLAND_GLOW_COLOR_AUTO = "auto"
    const val ISLAND_GLOW_COLOR_RGB = "rgb"
    const val ISLAND_GLOW_COLOR_CUSTOM = "custom"
    const val KEY_ISLAND_GLOW_COLOR_HEX = "island_glow_color_hex"
    const val KEY_ISLAND_GLOW_WIDTH_DP = "island_glow_width_dp"
    const val KEY_ISLAND_GLOW_INTENSITY = "island_glow_intensity"
    const val KEY_ISLAND_GLOW_SPEED = "island_glow_speed"
    const val KEY_ISLAND_GLOW_EXPANDED = "island_glow_expanded"

    // Lock in the Island (Simple ZeroXWare vs Detailed Preview-style)
    const val KEY_ISLAND_LOCK_STYLE = "island_lock_style"
    const val ISLAND_LOCK_STYLE_COMPACT = "compact"
    const val ISLAND_LOCK_STYLE_EXPANDED = "expanded"
    const val KEY_ISLAND_LOCK_SHOW_SCAN_BAR = "island_lock_show_scan_bar"
    const val KEY_ISLAND_LOCK_ALWAYS_EXPAND = "island_lock_always_expand"
    const val KEY_ISLAND_LOCK_EXPAND_MODE = "island_lock_expand_mode"
    const val ISLAND_LOCK_EXPAND_NEVER = "never"
    const val ISLAND_LOCK_EXPAND_ON_SCAN = "on_scan"
    const val ISLAND_LOCK_EXPAND_ALWAYS = "always"
    const val KEY_ISLAND_LOCK_AUTO_HIDE_UNLOCKED = "island_lock_auto_hide_unlocked"
    const val KEY_ISLAND_LOCK_AUTO_HIDE_SEC = "island_lock_auto_hide_sec"
    const val KEY_ISLAND_LOCK_AUTO_HIDE_IDLE = "island_lock_auto_hide_idle"
    const val KEY_ISLAND_LOCK_AUTO_HIDE_IDLE_SEC = "island_lock_auto_hide_idle_sec"
    const val KEY_ISLAND_LOCK_UNLOCK_HOLD_SEC = "island_lock_unlock_hold_sec"
    const val KEY_ISLAND_LOCK_OFFSET_Y = "island_lock_offset_y"

    // Island Aura / Spot Glow (0 = Off, 1..13 = NeOrigin Aura & Advanced Visual effects)
    const val KEY_ISLAND_SPOT_STYLE = "island_spot_style"
    const val KEY_ISLAND_SPOT_SIZE = "island_spot_size"
    const val KEY_ISLAND_SPOT_SPEED = "island_spot_speed"
    const val KEY_ISLAND_SPOT_ALPHA = "island_spot_alpha"
    const val KEY_ISLAND_SPOT_ONLY_MUSIC = "island_spot_only_music"
    const val KEY_ISLAND_SPOT_EXPANDED = "island_spot_expanded"

    // Progress Ring Customization (0=Default, 1=Rainbow, 2=Comet, 3=Neon, 4=Pulse)
    const val KEY_ISLAND_RING_STYLE = "island_ring_style"
    const val KEY_ISLAND_RING_THICKNESS = "island_ring_thickness"

    // Expanded Island Custom Background Image
    const val KEY_ISLAND_EXPANDED_BG_ENABLED = "island_expanded_bg_enabled"
    const val KEY_ISLAND_EXPANDED_BG_ALPHA = "island_expanded_bg_alpha"
    const val KEY_ISLAND_EXPANDED_BG_TOKEN = "island_expanded_bg_token"
    const val KEY_ISLAND_EXPANDED_BG_BASE64 = "island_expanded_bg_base64"
    const val ISLAND_EXPANDED_BG_FILE = "island_expanded_bg.png"

    // Karaoke Live Lyrics Strip below Atomic Island
    const val KEY_LYRIC_STRIP_SHOW_STRIP = "lyric_strip_show_strip"
    const val KEY_LYRIC_STRIP_DUAL_LINE = "lyric_strip_dual_line"
    const val KEY_LYRIC_STRIP_OPACITY = "lyric_strip_opacity"
    const val KEY_LYRIC_STRIP_FONT_SP = "lyric_strip_font_sp"
    const val KEY_LYRIC_STRIP_OFFSET_Y_DP = "lyric_strip_offset_y_dp"
    const val KEY_LYRIC_STRIP_HIDE_LANDSCAPE = "lyric_strip_hide_landscape"
    const val KEY_LYRIC_STRIP_SYNC_OFFSET_MS = "lyric_strip_sync_offset_ms"
    const val KEY_LYRIC_STRIP_ONLINE_FETCH = "lyric_strip_online_fetch"
    const val KEY_PLAYER_LYRICS_FONT_SP = "player_lyrics_font_sp"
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
    const val KEY_BYPASS_LINK_NATIVE_IMMEDIATE = "bypass_link_native_immediate"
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
    const val KEY_SB_MARQUEE_SHOW_LANDSCAPE = "sb_marquee_show_landscape"
    const val KEY_SB_MARQUEE_SHOW_IN_GAME = "sb_marquee_show_in_game"
    const val SB_MARQUEE_DIR_RTL = "rtl"
    const val SB_MARQUEE_DIR_LTR = "ltr"
    const val SB_CONTENT_NONE = "none"
    const val SB_CONTENT_SOLAR = "solar"
    const val SB_CONTENT_LUNAR = "lunar"
    const val SB_CONTENT_SOLAR_LUNAR = "solar_lunar"
    const val SB_CONTENT_CUSTOM = "custom"
    const val SB_CONTENT_BATTERY = "battery"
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
    private const val KEY_UPDATE_CHANNEL = "update_channel"
    private const val KEY_UPDATE_USE_GH_PROXY = "update_use_gh_proxy"
    private const val KEY_SEEN_BADGES_PREFIX = "seen_badges_v_"
    const val CURRENT_WELCOME_VERSION = 1
    private const val KEY_WELCOME_SEEN_VERSION = "welcome_seen_version"

    // Theme Studio (ui_prefs)
    private const val KEY_THEME_UI_STYLE = "theme_ui_style"
    private const val KEY_THEME_KEY_COLOR = "theme_key_color"
    private const val KEY_THEME_TEXT_COLOR = "theme_text_color"
    private const val KEY_THEME_PURE_BLACK = "theme_pure_black"
    private const val KEY_THEME_PALETTE_STYLE = "theme_palette_style"
    private const val KEY_THEME_COLOR_SPEC = "theme_color_spec"
    private const val KEY_THEME_EXTRACT_BG_COLOR = "theme_extract_bg_color"
    private const val KEY_THEME_BG_IMAGE_PATH = "theme_bg_image_path"
    private const val KEY_THEME_DYNAMIC_BG_PATH = "theme_dynamic_bg_path"
    private const val KEY_THEME_DYNAMIC_BG_MUTED = "theme_dynamic_bg_muted"
    private const val KEY_THEME_DYNAMIC_BG_SPEED = "theme_dynamic_bg_speed"
    private const val KEY_THEME_VIDEO_ENGINE = "theme_video_engine"
    private const val KEY_THEME_BG_BLUR = "theme_bg_blur"
    private const val KEY_THEME_BG_SCRIM = "theme_bg_scrim"
    private const val KEY_THEME_BG_FOCUS_X = "theme_bg_focus_x"
    private const val KEY_THEME_BG_FOCUS_Y = "theme_bg_focus_y"
    private const val KEY_THEME_BG_ZOOM = "theme_bg_zoom"
    private const val KEY_THEME_CARD_ALPHA = "theme_card_alpha"
    private const val KEY_THEME_BG_UPDATED_AT = "theme_bg_updated_at"
    private const val KEY_THEME_HERO_BANNER_PATH = "theme_hero_banner_path"
    private const val KEY_THEME_HERO_DYNAMIC_PATH = "theme_hero_dynamic_path"
    private const val KEY_THEME_HERO_SCRIM = "theme_hero_scrim"
    private const val KEY_THEME_HERO_FOCUS_X = "theme_hero_focus_x"
    private const val KEY_THEME_HERO_FOCUS_Y = "theme_hero_focus_y"
    private const val KEY_THEME_HERO_ZOOM = "theme_hero_zoom"
    private const val KEY_THEME_CUSTOM_HOME_TITLE = "theme_custom_home_title"
    private const val KEY_THEME_HIDE_HOME_SUBTITLE = "theme_hide_home_subtitle"
    private const val KEY_THEME_HIDE_HOME_DECOR = "theme_hide_home_decor"
    private const val KEY_THEME_SHOW_HERO_MASCOT = "theme_show_hero_mascot"
    private const val KEY_THEME_HERO_MASCOT_STYLE = "theme_hero_mascot_style"
    private const val KEY_THEME_HERO_MASCOT_SIZE_PCT = "theme_hero_mascot_size_pct"
    private const val KEY_THEME_HERO_MASCOT_FLING_PCT = "theme_hero_mascot_fling_pct"
    private const val KEY_COMPANION_POS_X = "companion_pet_pos_x"
    private const val KEY_COMPANION_POS_Y = "companion_pet_pos_y"
    private const val KEY_COMPANION_LAST_FED_MS = "companion_pet_last_fed_ms"
    private const val KEY_COMPANION_FEED_COUNT = "companion_pet_feed_count"
    private const val KEY_THEME_HOME_STICKERS_JSON = "theme_home_stickers_json"
    private const val KEY_THEME_FLOATING_BOTTOM_BAR = "theme_floating_bottom_bar"
    private const val KEY_THEME_SHOW_NEW_FIX_BADGES = "theme_show_new_fix_badges"
    private const val KEY_THEME_FEATURES_GRID_LAYOUT = "theme_features_grid_layout"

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

    // Feature #39: System Font Manager & Customizer (system_server + optional SystemUI status bar font)
    const val KEY_SF_APPLY_REQUEST = "sf_apply_request"
    const val KEY_SF_ACTIVE_FONT_ID = "sf_active_font_id"
    const val KEY_SF_ACTIVE_FONT_NAME = "sf_active_font_name"
    const val KEY_SF_FIX_VN_NFD = "sf_fix_vn_nfd"
    const val KEY_SF_FIX_CJK_PUNCT = "sf_fix_cjk_punct"
    const val KEY_SF_SPACE_WIDTH_PCT = "sf_space_width_pct"
    const val KEY_SF_LINE_HEIGHT_PCT = "sf_line_height_pct"
    const val KEY_SF_FONT_SCALE_PCT = "sf_font_scale_pct"
    const val KEY_SF_VAR_WEIGHT = "sf_var_weight"
    const val KEY_SF_SB_FONT_ENABLED = "sf_sb_font_enabled"
    const val KEY_SF_SB_FONT_ID = "sf_sb_font_id"
    const val KEY_SF_SB_FONT_NAME = "sf_sb_font_name"
    const val KEY_SF_SB_FONT_TOKEN = "sf_sb_font_token"

    // Feature #40: CRT Screen-Off Animation (system_server)
    const val KEY_CRT_EFFECT_STYLE = "crt_effect_style"
    const val CRT_EFFECT_BEAM = "beam"
    const val CRT_EFFECT_LINES = "lines"
    const val KEY_CRT_EFFECT_SPEED = "crt_effect_speed" // legacy (maps to off+on)
    const val KEY_CRT_EFFECT_SPEED_OFF = "crt_effect_speed_off"
    const val KEY_CRT_EFFECT_SPEED_ON = "crt_effect_speed_on"
    const val KEY_CRT_CHROMA_STRENGTH = "crt_chroma_strength"
    const val CRT_SPEED_MIN = 50
    const val CRT_SPEED_MAX = 200
    const val CRT_SPEED_DEFAULT = 100
    const val CRT_CHROMA_MIN = 0
    const val CRT_CHROMA_MAX = 200
    const val CRT_CHROMA_DEFAULT = 100

    // Launcher Genie Warp App Animation (com.bbk.launcher2, Perspective Genie + OS6 SF Liquid)
    const val KEY_GENIE_STYLE = "genie_anim_style"

    // ---- BBK Launcher Suite (ported from OriginCeiler) ----
    // 1. Custom Home Screen Grid
    const val KEY_LAUNCHER_GRID_COLUMNS = "launcher_grid_columns"
    const val KEY_LAUNCHER_GRID_ROWS = "launcher_grid_rows"
    const val KEY_LAUNCHER_GRID_ORIG_COLUMNS = "launcher_grid_orig_columns"
    const val KEY_LAUNCHER_GRID_ORIG_ROWS = "launcher_grid_orig_rows"
    const val LAUNCHER_GRID_COL_MIN = 3
    const val LAUNCHER_GRID_COL_MAX = 9
    const val LAUNCHER_GRID_COL_DEFAULT = 5
    const val LAUNCHER_GRID_ROW_MIN = 4
    const val LAUNCHER_GRID_ROW_MAX = 12
    const val LAUNCHER_GRID_ROW_DEFAULT = 7
    const val KEY_LAUNCHER_GRID_ROW_SPACING_PCT = "launcher_grid_row_spacing_pct"
    const val LAUNCHER_GRID_ROW_SPACING_MIN = 50
    const val LAUNCHER_GRID_ROW_SPACING_MAX = 130
    const val LAUNCHER_GRID_ROW_SPACING_DEFAULT = 100
    const val KEY_LAUNCHER_SEARCH_OFFSET_DP = "launcher_search_offset_dp"
    const val LAUNCHER_SEARCH_OFFSET_MIN = -40
    const val LAUNCHER_SEARCH_OFFSET_MAX = 40
    const val LAUNCHER_SEARCH_OFFSET_DEFAULT = 0
    const val KEY_LAUNCHER_SEARCH_SCALE_PCT = "launcher_search_scale_pct"
    const val LAUNCHER_SEARCH_SCALE_MIN = 70
    const val LAUNCHER_SEARCH_SCALE_MAX = 130
    const val LAUNCHER_SEARCH_SCALE_DEFAULT = 100

    // 2. Launcher Icon Size
    const val KEY_LAUNCHER_ICON_SIZE_PCT = "launcher_icon_size_pct"
    const val LAUNCHER_ICON_SIZE_MIN = 70
    const val LAUNCHER_ICON_SIZE_MAX = 150
    const val LAUNCHER_ICON_SIZE_DEFAULT = 100
    const val KEY_LAUNCHER_ICON_LABEL_SIZE_PCT = "launcher_icon_label_size_pct"
    const val LAUNCHER_ICON_LABEL_SIZE_MIN = 65
    const val LAUNCHER_ICON_LABEL_SIZE_MAX = 125
    const val LAUNCHER_ICON_LABEL_SIZE_DEFAULT = 100

    // 4. Shake Icon Physics
    const val KEY_LAUNCHER_SHAKE_SENSITIVITY = "launcher_shake_sensitivity"
    const val KEY_LAUNCHER_SHAKE_TEST_TOKEN = "launcher_shake_test_token"
    const val LAUNCHER_SHAKE_SENS_MIN = 15
    const val LAUNCHER_SHAKE_SENS_MAX = 40
    const val LAUNCHER_SHAKE_SENS_DEFAULT = 24 // 2.4G

    // 6. Pixel Home Layout & Search Bar
    const val KEY_LAUNCHER_PIXEL_SEARCH_TINT = "launcher_pixel_search_tint"

    // 7. Recents Corner RAM Info
    const val KEY_RECENTS_RAM_POSITION = "recents_ram_position"
    const val KEY_RECENTS_RAM_FORMAT = "recents_ram_format"
    const val KEY_RECENTS_RAM_STYLE = "recents_ram_style"
    const val KEY_RECENTS_RAM_ROUND_TOTAL = "recents_ram_round_total"
    const val KEY_RECENTS_RAM_COLOR_BY_LOAD = "recents_ram_color_by_load"
    const val KEY_RECENTS_RAM_TEXT_SIZE_SP = "recents_ram_text_size_sp"
    const val KEY_RECENTS_RAM_BG_ALPHA = "recents_ram_bg_alpha"
    const val KEY_RECENTS_RAM_OFFSET_X_DP = "recents_ram_offset_x_dp"
    const val KEY_RECENTS_RAM_OFFSET_Y_DP = "recents_ram_offset_y_dp"
    const val RECENTS_RAM_POS_TOP_RIGHT = "top_right"
    const val RECENTS_RAM_POS_TOP_LEFT = "top_left"
    const val RECENTS_RAM_POS_BOTTOM_RIGHT = "bottom_right"
    const val RECENTS_RAM_POS_BOTTOM_LEFT = "bottom_left"
    const val RECENTS_RAM_FMT_USED_TOTAL = "used_total"
    const val RECENTS_RAM_FMT_USED_TOTAL_PCT = "used_total_pct"
    const val RECENTS_RAM_FMT_RAM_USED_TOTAL = "ram_used_total"
    const val RECENTS_RAM_FMT_FREE_TOTAL = "free_total"
    const val RECENTS_RAM_STYLE_PILL = "pill"
    const val RECENTS_RAM_STYLE_PROGRESS = "progress"
    const val RECENTS_RAM_STYLE_MINIMAL = "minimal"
    const val RECENTS_RAM_TEXT_SIZE_MIN = 10
    const val RECENTS_RAM_TEXT_SIZE_MAX = 18
    const val RECENTS_RAM_TEXT_SIZE_DEFAULT = 12
    const val RECENTS_RAM_BG_ALPHA_MIN = 0
    const val RECENTS_RAM_BG_ALPHA_MAX = 100
    const val RECENTS_RAM_BG_ALPHA_DEFAULT = 48
    const val RECENTS_RAM_OFFSET_X_MIN = -60
    const val RECENTS_RAM_OFFSET_X_MAX = 60
    const val RECENTS_RAM_OFFSET_Y_MIN = -40
    const val RECENTS_RAM_OFFSET_Y_MAX = 80
    const val RECENTS_RAM_OFFSET_DEFAULT = 0

    // ---- SystemUI Style & Control Center Suite (ported from OriginCeiler) ----
    // 1. Centered Notification Clock
    const val KEY_NOTIF_CLOCK_SCALE = "notif_clock_scale"
    const val KEY_NOTIF_CLOCK_GLASS = "notif_clock_glass"
    const val KEY_NOTIF_CLOCK_LUNAR = "notif_clock_lunar"
    const val KEY_NOTIF_CLOCK_LUNAR_FORMAT = "notif_clock_lunar_format"
    const val KEY_NOTIF_CLOCK_LUNAR_POSITION = "notif_clock_lunar_position"
    const val KEY_NOTIF_CLOCK_LUNAR_SEP = "notif_clock_lunar_sep"
    const val NOTIF_CLOCK_SCALE_MIN = 80
    const val NOTIF_CLOCK_SCALE_MAX = 220
    const val NOTIF_CLOCK_SCALE_DEFAULT = 140
    const val NOTIF_CLOCK_LUNAR_FORMAT_SHORT = 0
    const val NOTIF_CLOCK_LUNAR_FORMAT_FULL = 1
    const val NOTIF_CLOCK_LUNAR_FORMAT_FULL_CANCHI = 2
    const val NOTIF_CLOCK_LUNAR_FORMAT_SHORT_CANCHI = 3
    const val NOTIF_CLOCK_LUNAR_FORMAT_DETAIL_CANCHI = 4
    const val NOTIF_CLOCK_LUNAR_POS_SAME_LINE = 0
    const val NOTIF_CLOCK_LUNAR_POS_BELOW_DATE = 1
    const val NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK = 2
    const val NOTIF_CLOCK_LUNAR_SEP_DOT = 0
    const val NOTIF_CLOCK_LUNAR_SEP_PIPE = 1
    const val NOTIF_CLOCK_LUNAR_SEP_DASH = 2
    const val NOTIF_CLOCK_LUNAR_SEP_PAREN = 3

    // 2. Material You Notifications
    const val KEY_MAT_NOTIF_CORNER_DP = "mat_notif_corner_dp"
    const val KEY_MAT_NOTIF_PADDING_DP = "mat_notif_padding_dp"
    const val MAT_NOTIF_CORNER_MIN = 8
    const val MAT_NOTIF_CORNER_MAX = 36
    const val MAT_NOTIF_CORNER_DEFAULT = 18
    const val MAT_NOTIF_PADDING_MIN = 0
    const val MAT_NOTIF_PADDING_MAX = 48
    const val MAT_NOTIF_PADDING_DEFAULT = 32

    // 2b. Unified Volume Dialog Style (AOSP Monet / Material 3 Expressive)
    const val KEY_VOLUME_DIALOG_STYLE = "volume_dialog_style"
    const val VOLUME_STYLE_MATERIAL = "material3"
    const val VOLUME_STYLE_AOSP = "aosp"
    val VALID_VOLUME_STYLES = setOf(VOLUME_STYLE_MATERIAL, VOLUME_STYLE_AOSP)

    const val KEY_VOLUME_PER_APP_MODE = "volume_per_app_mode"
    const val VOLUME_PER_APP_OFF = "off"
    const val VOLUME_PER_APP_AUTO = "auto"
    const val VOLUME_PER_APP_EXPAND = "expand"
    val VALID_VOLUME_PER_APP_MODES = setOf(VOLUME_PER_APP_OFF, VOLUME_PER_APP_AUTO, VOLUME_PER_APP_EXPAND)

    // 3. Pop Out Buttons (iOS-style screen edge indent)
    const val KEY_POP_OUT_DEPTH = "pop_out_depth"
    const val KEY_POP_OUT_VOL_UP_Y = "pop_out_vol_up_y"
    const val KEY_POP_OUT_VOL_DOWN_Y = "pop_out_vol_down_y"
    const val KEY_POP_OUT_POWER_Y = "pop_out_power_y"
    const val KEY_POP_OUT_LEFT_SIDE = "pop_out_left_side"
    const val KEY_POP_OUT_EDIT_PREVIEW = "pop_out_edit_preview"

    // Google Feed / 3rd-party Minus-One Overlay Provider
    const val KEY_GOOGLE_FEED_PROVIDER = "google_feed_provider"

    // Lockscreen Liquid Theme (OriginOS 7-style Squishy / Water Ripple)
    const val KEY_LOCKSCREEN_LIQUID_MODE = "lockscreen_liquid_mode"
    const val KEY_LOCKSCREEN_LIQUID_AREA = "lockscreen_liquid_area"
    const val KEY_LOCKSCREEN_LIQUID_ZONES = "lockscreen_liquid_zones"
    const val KEY_LOCKSCREEN_LIQUID_STRENGTH = "lockscreen_liquid_strength"
    const val KEY_LOCKSCREEN_LIQUID_BOUNCE = "lockscreen_liquid_bounce"
    const val KEY_LOCKSCREEN_LIQUID_RADIUS = "lockscreen_liquid_radius"
    const val KEY_LOCKSCREEN_LIQUID_SHAKE = "lockscreen_liquid_shake"
    const val KEY_LOCKSCREEN_LIQUID_SHAKE_SENS = "lockscreen_liquid_shake_sens"
    const val KEY_LOCKSCREEN_LIQUID_TOUCH_CAPTURE = "lockscreen_liquid_touch_capture"
    const val KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE = "lockscreen_liquid_auto_bounce"
    const val KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_INTERVAL = "lockscreen_liquid_auto_bounce_interval"
    const val KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_POWER = "lockscreen_liquid_auto_bounce_power"
    const val POP_OUT_DEPTH_MIN = 2
    const val POP_OUT_DEPTH_MAX = 24
    const val POP_OUT_DEPTH_DEFAULT = 6
    const val POP_OUT_VOL_UP_DEFAULT = 28
    const val POP_OUT_VOL_DOWN_DEFAULT = 38
    const val POP_OUT_POWER_DEFAULT = 50

    // 4. Freestyle Control Center
    const val KEY_FREESTYLE_RESET_TOKEN = "freestyle_reset_token"
    const val GENIE_STYLE_AUTO = "auto"
    const val GENIE_STYLE_BOTTOM = "bottom"
    const val GENIE_STYLE_TOP = "top"
    const val GENIE_STYLE_SF_LIQUID = "sf_liquid"
    val VALID_GENIE_STYLES = setOf(
        GENIE_STYLE_AUTO,
        GENIE_STYLE_BOTTOM,
        GENIE_STYLE_TOP,
        GENIE_STYLE_SF_LIQUID,
    )
    const val KEY_GENIE_INTENSITY = "genie_anim_intensity"
    const val GENIE_INTENSITY_MIN = 0
    const val GENIE_INTENSITY_MAX = 150
    const val GENIE_INTENSITY_DEFAULT = 100
    const val KEY_GENIE_STRETCH = "genie_anim_stretch"
    const val GENIE_STRETCH_MIN = 0
    const val GENIE_STRETCH_MAX = 150
    const val GENIE_STRETCH_DEFAULT = 50
    const val KEY_GENIE_THROW_HEIGHT = "genie_anim_throw_height"
    const val GENIE_THROW_HEIGHT_MIN = 0
    const val GENIE_THROW_HEIGHT_MAX = 200
    const val GENIE_THROW_HEIGHT_DEFAULT = 100
    const val KEY_GENIE_CORNER_RADIUS = "genie_anim_corner_radius"
    const val GENIE_CORNER_RADIUS_MIN = 0
    const val GENIE_CORNER_RADIUS_MAX = 200
    const val GENIE_CORNER_RADIUS_DEFAULT = 100
    const val KEY_GENIE_STIFFNESS = "genie_anim_stiffness"
    const val GENIE_STIFFNESS_MIN = 200
    const val GENIE_STIFFNESS_MAX = 700
    const val GENIE_STIFFNESS_DEFAULT = 420
    const val KEY_GENIE_ON_OPEN = "genie_anim_on_open"
    const val KEY_GENIE_ON_CLOSE = "genie_anim_on_close"
    const val KEY_GENIE_KEEP_BLUR = "genie_anim_keep_blur"

    // CorePatch Clean-Room (system_server PackageManager signature & install bypasses)
    const val CORE_PATCH_KEY_PREFIX = "cp_"
    const val KEY_CP_DOWNGRADE = "cp_bypass_downgrade"
    const val KEY_CP_VERIFICATION = "cp_bypass_verification"
    const val KEY_CP_DIGEST = "cp_bypass_digest"
    const val KEY_CP_EXACT_SIG = "cp_bypass_exact_sig"
    const val KEY_CP_USE_PREV_SIG = "cp_use_prev_sig"
    const val KEY_CP_SHARED_USER = "cp_bypass_shared_user"
    const val KEY_CP_MIN_SDK = "cp_bypass_min_sdk"
    const val KEY_CP_ARSC_ALIGN = "cp_bypass_arsc_align"
    const val KEY_CP_DISABLE_VERIFIER = "cp_disable_verifier"
    const val KEY_CP_DISABLE_DEV_VERIF = "cp_disable_dev_verif"
    const val KEY_CP_HIDDEN_API_SYSAPP = "cp_allow_hidden_api_sysapp"
    const val KEY_CP_DISABLE_ADB_RESTRICT = "cp_disable_adb_restrict"
    const val KEY_CP_BYPASS_BLOCKLIST = "cp_bypass_blocklist"

    // ---- Installer Locker (Clean-Room AOSP system_server) ----
    const val INSTALLER_LOCKER_KEY_PREFIX = "il_"
    const val KEY_IL_TARGET_PKG = "il_target_pkg"
    const val KEY_IL_TARGET_ACTIVITY = "il_target_activity"
    const val KEY_IL_FORCE_COMPONENT = "il_force_component"
    const val KEY_IL_INTERCEPT_SESSION = "il_intercept_session"
    const val KEY_IL_INTERCEPT_UNINSTALL = "il_intercept_uninstall"
    const val KEY_IL_FIX_URI_PERMISSION = "il_fix_uri_permission"

    // Feature #41: GameCube FI Custom state keys (shared with GameCubeUnlockHook / FiCustomHook)
    const val KEY_FI_CUSTOM_ENABLED = "fi_custom_enabled"
    const val KEY_FI_CUSTOM_SOURCE = "fi_custom_source"
    const val KEY_FI_CUSTOM_TARGET = "fi_custom_target"

    // GameCube Unlock advanced sub-toggles (OS 5 / 6 / 7)
    const val KEY_GAMECUBE_UNLOCK_GPU_PANEL = "gamecube_unlock_gpu_panel"
    const val KEY_GAMECUBE_UNLOCK_MONSTER_PLUS = "gamecube_unlock_monster_plus"
    const val KEY_GAMECUBE_UNLOCK_KPL_BADGE = "gamecube_unlock_kpl_badge"
    const val KEY_GAMECUBE_UNLOCK_VAA = "gamecube_unlock_vaa"
    const val KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST = "gamecube_unlock_memc_vsr_coexist"
    const val KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP = "gamecube_unlock_memc_no_thermal_cap"
    const val KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE = "gamecube_unlock_max_touch_rate"

    // Control Center Full Album Art (OriginOS 5 / 6 / 7)
    const val CC_MEDIA_FILL_KEY_PREFIX = "cc_media_fill_"
    const val KEY_CC_MEDIA_FILL_HIDE_THUMB = "cc_media_fill_hide_thumb"
    const val KEY_CC_MEDIA_FILL_DIM_PERCENT = "cc_media_fill_dim_percent"
    const val KEY_CC_MEDIA_FILL_BLUR_PERCENT = "cc_media_fill_blur_percent"
    const val KEY_CC_MEDIA_FILL_CORNER_DP = "cc_media_fill_corner_dp"
    const val KEY_CC_MEDIA_FILL_CROSSFADE = "cc_media_fill_crossfade"
    const val KEY_CC_MEDIA_FILL_HIRES = "cc_media_fill_hires"
    const val KEY_CC_MEDIA_FILL_TRIM_BARS = "cc_media_fill_trim_bars"
    const val CC_MEDIA_FILL_DIM_MIN = 0
    const val CC_MEDIA_FILL_DIM_MAX = 85
    const val CC_MEDIA_FILL_DIM_DEFAULT = 38
    const val CC_MEDIA_FILL_BLUR_MIN = 0
    const val CC_MEDIA_FILL_BLUR_MAX = 100
    const val CC_MEDIA_FILL_BLUR_DEFAULT = 0
    const val CC_MEDIA_FILL_CORNER_MIN = 0
    const val CC_MEDIA_FILL_CORNER_MAX = 40
    const val CC_MEDIA_FILL_CORNER_DEFAULT = 0

    // Screen Refresh Rate Lock (Vivo RMS FixRate, OS 5 / 6 / 7)
    const val KEY_REFRESH_RATE_TARGET_HZ = "refresh_rate_target_hz"
    const val KEY_REFRESH_RATE_SCOPE_MODE = "refresh_rate_scope_mode"
    const val KEY_REFRESH_RATE_BLACKLIST = "refresh_rate_blacklist"
    const val KEY_REFRESH_RATE_WHITELIST = "refresh_rate_whitelist"
    const val RR_SCOPE_ALL = "all"
    const val RR_SCOPE_BLACKLIST = "blacklist"
    const val RR_SCOPE_WHITELIST = "whitelist"
    const val REFRESH_RATE_MIN_HZ = 30
    const val REFRESH_RATE_MAX_HZ = 240
    const val REFRESH_RATE_DEFAULT_HZ = 120

    // NoStorageRestrict (Direct POSIX Android/data + SAF/DocumentsUI bypass, OS 5 / 6 / 7)
    const val KEY_NSR_SAF_ENABLED = "nsr_saf_enabled"
    const val KEY_NSR_DIRECT_ENABLED = "nsr_direct_enabled"
    const val KEY_NSR_DIRECT_MODE = "nsr_direct_mode"
    const val KEY_NSR_DIRECT_WHITELIST = "nsr_direct_whitelist"
    const val NSR_DIRECT_MODE_ALL_MANAGERS = "managers"
    const val NSR_DIRECT_MODE_WHITELIST = "whitelist"

    // Lockscreen Clock Templates (Monet Bubbles & Liquid Glass, OS 6 / 7)
    const val KEY_CLOCK_TPL_SHOW_TAB = "clock_tpl_show_tab"

    fun featureEnabledKey(featureId: String): String = "feature_$featureId"

    /**
     * Merged Power Menu feature: legacy users who only had the stand-alone AOSP Power Menu
     * feature enabled keep working seamlessly (feature stays active and style resolves to AOSP
     * until an explicit style is chosen in the merged settings screen).
     */
    fun isPowerMenuFeatureEnabled(prefs: SharedPreferences?): Boolean {
        if (prefs == null) return false
        val merged = runCatching {
            prefs.getBoolean(featureEnabledKey(FeatureRegistry.FEATURE_POWER_MENU_PLUS), false)
        }.getOrDefault(false)
        if (merged) return true
        return runCatching {
            prefs.getBoolean(featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU), false)
        }.getOrDefault(false)
    }

    fun resolvePowerMenuStyle(prefs: SharedPreferences?): String {
        if (prefs == null) return POWER_MENU_STYLE_PLUS
        val hasBoolKey = runCatching { prefs.contains(KEY_POWER_AOSP_MENU_ENABLED) }.getOrDefault(false)
        if (hasBoolKey) {
            val aosp = runCatching { prefs.getBoolean(KEY_POWER_AOSP_MENU_ENABLED, false) }.getOrDefault(false)
            return if (aosp) POWER_MENU_STYLE_AOSP else POWER_MENU_STYLE_PLUS
        }
        val explicit = runCatching { prefs.getString(KEY_POWER_MENU_STYLE, null) }.getOrNull()
        if (explicit == POWER_MENU_STYLE_AOSP || explicit == POWER_MENU_STYLE_PLUS) return explicit
        val legacyAosp = runCatching {
            prefs.getBoolean(featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU), false)
        }.getOrDefault(false)
        return if (legacyAosp) POWER_MENU_STYLE_AOSP else POWER_MENU_STYLE_PLUS
    }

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

    fun getWbAppFilterMode(context: Context, service: XposedService?): String =
        when (readStringPref(context, service, KEY_WB_APP_FILTER_MODE, WB_FILTER_ALL)) {
            WB_FILTER_BLACKLIST -> WB_FILTER_BLACKLIST
            WB_FILTER_WHITELIST -> WB_FILTER_WHITELIST
            else -> WB_FILTER_ALL
        }

    fun setWbAppFilterMode(context: Context, service: XposedService?, mode: String) {
        val safe = when (mode) {
            WB_FILTER_BLACKLIST -> WB_FILTER_BLACKLIST
            WB_FILTER_WHITELIST -> WB_FILTER_WHITELIST
            else -> WB_FILTER_ALL
        }
        writeStringPref(context, service, KEY_WB_APP_FILTER_MODE, safe)
    }

    fun getWbBlacklistPackages(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_WB_BLACKLIST_PACKAGES, ""))

    fun setWbBlacklistPackages(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        writeStringPref(context, service, KEY_WB_BLACKLIST_PACKAGES, encoded)
    }

    fun getWbWhitelistPackages(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_WB_WHITELIST_PACKAGES, ""))

    fun setWbWhitelistPackages(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        writeStringPref(context, service, KEY_WB_WHITELIST_PACKAGES, encoded)
    }

    fun isLowBattCameraEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOW_BATT_CAMERA, true)

    fun setLowBattCameraEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOW_BATT_CAMERA, enabled)

    fun isLowBattFlashlightEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOW_BATT_FLASHLIGHT, true)

    fun setLowBattFlashlightEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOW_BATT_FLASHLIGHT, enabled)

    fun isLowBattWorkbenchEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOW_BATT_WORKBENCH, true)

    fun setLowBattWorkbenchEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOW_BATT_WORKBENCH, enabled)

    fun isLowBattAodEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOW_BATT_AOD, true)

    fun setLowBattAodEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOW_BATT_AOD, enabled)

    fun isLowBattSysUiDialogEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOW_BATT_SYSUI_DIALOG, true)

    fun setLowBattSysUiDialogEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOW_BATT_SYSUI_DIALOG, enabled)

    fun isVdeUnlockSdr2HdrEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_VDE_UNLOCK_SDR2HDR, true)

    fun setVdeUnlockSdr2HdrEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_VDE_UNLOCK_SDR2HDR, enabled)

    fun isVdeUnlockNovaMemcEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_VDE_UNLOCK_NOVA_MEMC, true)

    fun setVdeUnlockNovaMemcEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_VDE_UNLOCK_NOVA_MEMC, enabled)

    fun isVdeUnlockNovaAisrEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_VDE_UNLOCK_NOVA_AISR, true)

    fun setVdeUnlockNovaAisrEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_VDE_UNLOCK_NOVA_AISR, enabled)

    fun isVdeIgnoreDanmakuEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_VDE_IGNORE_DANMAKU, false)

    fun setVdeIgnoreDanmakuEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_VDE_IGNORE_DANMAKU, enabled)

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

    fun dispatchSystemFontRequest(context: Context, service: XposedService?, payload: String): Boolean {
        getLocalMirrorPrefs(context).edit().putString(KEY_SF_APPLY_REQUEST, payload).apply()
        val remote = getRemotePrefs(service) ?: return false
        return runCatching {
            remote.edit().putString(KEY_SF_APPLY_REQUEST, payload).commit()
        }.getOrDefault(false)
    }

    fun getSfActiveFontId(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SF_ACTIVE_FONT_ID, "")

    fun setSfActiveFontId(context: Context, service: XposedService?, id: String) =
        writeStringPref(context, service, KEY_SF_ACTIVE_FONT_ID, id)

    fun getSfActiveFontName(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SF_ACTIVE_FONT_NAME, "")

    fun setSfActiveFontName(context: Context, service: XposedService?, name: String) =
        writeStringPref(context, service, KEY_SF_ACTIVE_FONT_NAME, name)

    fun getSfPatchOptions(context: Context, service: XposedService?): com.originhooks.app.font.FontPatchOptions =
        com.originhooks.app.font.FontPatchOptions(
            fixVietnameseNfd = readBoolPref(context, service, KEY_SF_FIX_VN_NFD, true),
            fixCjkPunctuationWidth = readBoolPref(context, service, KEY_SF_FIX_CJK_PUNCT, true),
            spaceWidthPercent = readIntPref(context, service, KEY_SF_SPACE_WIDTH_PCT, 100).coerceIn(60, 160),
            lineHeightPercent = readIntPref(context, service, KEY_SF_LINE_HEIGHT_PCT, 100).coerceIn(80, 130),
            fontScalePercent = readIntPref(context, service, KEY_SF_FONT_SCALE_PCT, 100).coerceIn(80, 120),
            variableWeight = readIntPref(context, service, KEY_SF_VAR_WEIGHT, 0).coerceIn(0, 1000),
        )

    fun setSfPatchOptions(
        context: Context,
        service: XposedService?,
        opts: com.originhooks.app.font.FontPatchOptions,
    ) {
        writeBoolPref(context, service, KEY_SF_FIX_VN_NFD, opts.fixVietnameseNfd)
        writeBoolPref(context, service, KEY_SF_FIX_CJK_PUNCT, opts.fixCjkPunctuationWidth)
        writeIntPref(context, service, KEY_SF_SPACE_WIDTH_PCT, opts.spaceWidthPercent.coerceIn(60, 160))
        writeIntPref(context, service, KEY_SF_LINE_HEIGHT_PCT, opts.lineHeightPercent.coerceIn(80, 130))
        writeIntPref(context, service, KEY_SF_FONT_SCALE_PCT, opts.fontScalePercent.coerceIn(80, 120))
        writeIntPref(context, service, KEY_SF_VAR_WEIGHT, opts.variableWeight.coerceIn(0, 1000))
    }

    fun isSfStatusBarFontEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SF_SB_FONT_ENABLED, false)

    fun setSfStatusBarFontEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SF_SB_FONT_ENABLED, enabled)

    fun getSfStatusBarFontId(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SF_SB_FONT_ID, "")

    fun setSfStatusBarFontId(context: Context, service: XposedService?, id: String) =
        writeStringPref(context, service, KEY_SF_SB_FONT_ID, id)

    fun getSfStatusBarFontName(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_SF_SB_FONT_NAME, "")

    fun setSfStatusBarFontName(context: Context, service: XposedService?, name: String) =
        writeStringPref(context, service, KEY_SF_SB_FONT_NAME, name)

    fun bumpSfStatusBarFontToken(context: Context, service: XposedService?) {
        val token = System.currentTimeMillis()
        getLocalMirrorPrefs(context).edit().putLong(KEY_SF_SB_FONT_TOKEN, token).apply()
        getRemotePrefs(service)?.edit()?.putLong(KEY_SF_SB_FONT_TOKEN, token)?.commit()
    }

    fun getCrtEffectStyle(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_CRT_EFFECT_STYLE, CRT_EFFECT_BEAM)
        return if (raw == CRT_EFFECT_LINES) CRT_EFFECT_LINES else CRT_EFFECT_BEAM
    }

    fun setCrtEffectStyle(context: Context, service: XposedService?, style: String) {
        val safe = if (style == CRT_EFFECT_LINES) CRT_EFFECT_LINES else CRT_EFFECT_BEAM
        writeStringPref(context, service, KEY_CRT_EFFECT_STYLE, safe)
    }

    private fun readCrtSpeedPref(
        context: Context,
        service: XposedService?,
        key: String,
    ): Int {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val raw = when {
            remote != null && remote.contains(key) -> remote.getInt(key, CRT_SPEED_DEFAULT)
            local.contains(key) -> local.getInt(key, CRT_SPEED_DEFAULT)
            // migration: fall back to legacy single speed
            remote != null && remote.contains(KEY_CRT_EFFECT_SPEED) ->
                remote.getInt(KEY_CRT_EFFECT_SPEED, CRT_SPEED_DEFAULT)
            local.contains(KEY_CRT_EFFECT_SPEED) ->
                local.getInt(KEY_CRT_EFFECT_SPEED, CRT_SPEED_DEFAULT)
            else -> CRT_SPEED_DEFAULT
        }
        return raw.coerceIn(CRT_SPEED_MIN, CRT_SPEED_MAX)
    }

    fun getCrtEffectSpeedOff(context: Context, service: XposedService?): Int =
        readCrtSpeedPref(context, service, KEY_CRT_EFFECT_SPEED_OFF)

    fun setCrtEffectSpeedOff(context: Context, service: XposedService?, speedPercent: Int) =
        writeIntPref(
            context,
            service,
            KEY_CRT_EFFECT_SPEED_OFF,
            speedPercent.coerceIn(CRT_SPEED_MIN, CRT_SPEED_MAX),
        )

    fun getCrtEffectSpeedOn(context: Context, service: XposedService?): Int =
        readCrtSpeedPref(context, service, KEY_CRT_EFFECT_SPEED_ON)

    fun setCrtEffectSpeedOn(context: Context, service: XposedService?, speedPercent: Int) =
        writeIntPref(
            context,
            service,
            KEY_CRT_EFFECT_SPEED_ON,
            speedPercent.coerceIn(CRT_SPEED_MIN, CRT_SPEED_MAX),
        )

    fun getCrtChromaStrength(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_CRT_CHROMA_STRENGTH, CRT_CHROMA_DEFAULT)
            .coerceIn(CRT_CHROMA_MIN, CRT_CHROMA_MAX)

    fun setCrtChromaStrength(context: Context, service: XposedService?, strength: Int) =
        writeIntPref(
            context,
            service,
            KEY_CRT_CHROMA_STRENGTH,
            strength.coerceIn(CRT_CHROMA_MIN, CRT_CHROMA_MAX),
        )

    // Legacy single-speed API (kept for back-compat): maps to both off/on.
    fun getCrtEffectSpeed(context: Context, service: XposedService?): Int =
        getCrtEffectSpeedOff(context, service)

    fun setCrtEffectSpeed(context: Context, service: XposedService?, speedPercent: Int) {
        val safe = speedPercent.coerceIn(CRT_SPEED_MIN, CRT_SPEED_MAX)
        writeIntPref(context, service, KEY_CRT_EFFECT_SPEED, safe)
        writeIntPref(context, service, KEY_CRT_EFFECT_SPEED_OFF, safe)
        writeIntPref(context, service, KEY_CRT_EFFECT_SPEED_ON, safe)
    }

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

    fun isCtsVoiceMatchUnlock(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CTS_VOICE_MATCH_UNLOCK, false)

    fun setCtsVoiceMatchUnlock(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CTS_VOICE_MATCH_UNLOCK, enabled)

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

    fun isIslandContentSwitchAnimEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_CONTENT_SWITCH_ANIM, true)

    fun setIslandContentSwitchAnimEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_CONTENT_SWITCH_ANIM, enabled)

    fun getIslandTimerStyle(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_ISLAND_TIMER_STYLE, ISLAND_TIMER_STYLE_SMOOTH)
        return if (raw == ISLAND_TIMER_STYLE_CLASSIC) ISLAND_TIMER_STYLE_CLASSIC else ISLAND_TIMER_STYLE_SMOOTH
    }

    fun setIslandTimerStyle(context: Context, service: XposedService?, style: String) {
        val safe = if (style == ISLAND_TIMER_STYLE_CLASSIC) ISLAND_TIMER_STYLE_CLASSIC else ISLAND_TIMER_STYLE_SMOOTH
        writeStringPref(context, service, KEY_ISLAND_TIMER_STYLE, safe)
    }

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

    fun getIslandSpringSpeed(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SPRING_SPEED, 100).coerceIn(60, 160)

    fun setIslandSpringSpeed(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_ISLAND_SPRING_SPEED, pct.coerceIn(60, 160))

    fun getIslandSpringBounce(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SPRING_BOUNCE, 100).coerceIn(50, 160)

    fun setIslandSpringBounce(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_ISLAND_SPRING_BOUNCE, pct.coerceIn(50, 160))

    fun getIslandSwipeSensitivity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SWIPE_SENSITIVITY, 100).coerceIn(50, 200)

    fun setIslandSwipeSensitivity(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_ISLAND_SWIPE_SENSITIVITY, pct.coerceIn(50, 200))

    fun isIslandSwipeSwitchEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SWIPE_SWITCH, true)

    fun setIslandSwipeSwitchEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SWIPE_SWITCH, enabled)

    fun isIslandTapSideSwitchEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_TAP_SIDE_SWITCH, false)

    fun setIslandTapSideSwitchEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_TAP_SIDE_SWITCH, enabled)

    fun isMusicIslandVisualizerEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, featureEnabledKey(FeatureRegistry.FEATURE_MUSIC_ISLAND_VISUALIZER), false)

    fun isIslandMusicPlayPanelEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, featureEnabledKey(FeatureRegistry.FEATURE_ISLAND_MUSIC_PLAY_PANEL), false)

    fun getMusicIslandVisualizerBarCount(context: Context, service: XposedService?): Int {
        val raw = readIntPref(context, service, KEY_MUSIC_WAVE_BAR_COUNT, MusicWaveTuning.DEFAULT_BARS)
        return MusicWaveTuning.sanitizeBarCount(raw)
    }

    fun getMusicIslandVisualizerFrequencies(context: Context, service: XposedService?): List<Int> {
        val count = getMusicIslandVisualizerBarCount(context, service)
        val raw = readStringPref(context, service, KEY_MUSIC_WAVE_BAR_FREQS, "")
        return MusicWaveTuning.parseFrequencies(raw, count).toList()
    }

    fun setMusicIslandVisualizerBarCount(context: Context, service: XposedService?, count: Int) {
        val safeCount = MusicWaveTuning.sanitizeBarCount(count)
        val defaults = MusicWaveTuning.defaultFrequencies(safeCount)
        val encoded = MusicWaveTuning.encodeFrequencies(defaults)
        getLocalMirrorPrefs(context).edit()
            .putInt(KEY_MUSIC_WAVE_BAR_COUNT, safeCount)
            .putString(KEY_MUSIC_WAVE_BAR_FREQS, encoded)
            .apply()
        getRemotePrefs(service)?.edit()
            ?.putInt(KEY_MUSIC_WAVE_BAR_COUNT, safeCount)
            ?.putString(KEY_MUSIC_WAVE_BAR_FREQS, encoded)
            ?.apply()
    }

    fun setMusicIslandVisualizerFrequencies(context: Context, service: XposedService?, frequencies: List<Int>) {
        val safeCount = MusicWaveTuning.sanitizeBarCount(frequencies.size)
        val safeFreqs = MusicWaveTuning.parseFrequencies(
            MusicWaveTuning.encodeFrequencies(frequencies.toIntArray()),
            safeCount,
        )
        val encoded = MusicWaveTuning.encodeFrequencies(safeFreqs)
        getLocalMirrorPrefs(context).edit()
            .putInt(KEY_MUSIC_WAVE_BAR_COUNT, safeCount)
            .putString(KEY_MUSIC_WAVE_BAR_FREQS, encoded)
            .apply()
        getRemotePrefs(service)?.edit()
            ?.putInt(KEY_MUSIC_WAVE_BAR_COUNT, safeCount)
            ?.putString(KEY_MUSIC_WAVE_BAR_FREQS, encoded)
            ?.apply()
    }

    fun resetMusicIslandVisualizerFrequencies(context: Context, service: XposedService?) {
        val count = getMusicIslandVisualizerBarCount(context, service)
        val encoded = MusicWaveTuning.encodeFrequencies(MusicWaveTuning.defaultFrequencies(count))
        getLocalMirrorPrefs(context).edit().putString(KEY_MUSIC_WAVE_BAR_FREQS, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_MUSIC_WAVE_BAR_FREQS, encoded)?.apply()
    }

    fun getMusicIslandVisualizerColor(context: Context, service: XposedService?): String =
        normalizeColorHex(readStringPref(context, service, KEY_MUSIC_WAVE_BAR_COLOR, ""))

    fun setMusicIslandVisualizerColor(context: Context, service: XposedService?, hex: String) {
        val clean = normalizeColorHex(hex)
        writeStringPref(context, service, KEY_MUSIC_WAVE_BAR_COLOR, clean)
    }

    /** true = each bar reacts only to a narrow band around its own Hz value. */
    fun isMusicIslandVisualizerExactMode(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MUSIC_WAVE_EXACT_MODE, false)

    fun setMusicIslandVisualizerExactMode(
        context: Context,
        service: XposedService?,
        enabled: Boolean,
    ) = writeBoolPref(context, service, KEY_MUSIC_WAVE_EXACT_MODE, enabled)

    /** Half-width of the exact-mode band in percent of the bar center frequency (0..50). */
    fun getMusicIslandVisualizerBandwidth(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_MUSIC_WAVE_BANDWIDTH_PCT, 8).coerceIn(0, 50)

    fun setMusicIslandVisualizerBandwidth(
        context: Context,
        service: XposedService?,
        percent: Int,
    ) = writeIntPref(context, service, KEY_MUSIC_WAVE_BANDWIDTH_PCT, percent.coerceIn(0, 50))

    /** Displayed level multiplier in percent (10..300). */
    fun getMusicIslandVisualizerSensitivity(context: Context, service: XposedService?): Int =
        MusicWaveTuning.sanitizeSensitivity(
            readIntPref(
                context,
                service,
                KEY_MUSIC_WAVE_SENSITIVITY_PCT,
                MusicWaveTuning.DEFAULT_SENSITIVITY_PCT,
            ),
        )

    fun setMusicIslandVisualizerSensitivity(
        context: Context,
        service: XposedService?,
        percent: Int,
    ) = writeIntPref(
        context,
        service,
        KEY_MUSIC_WAVE_SENSITIVITY_PCT,
        MusicWaveTuning.sanitizeSensitivity(percent),
    )

    fun getMusicIslandVisualizerDelayMs(context: Context, service: XposedService?): Int =
        MusicWaveTuning.sanitizeDelayMs(
            readIntPref(
                context,
                service,
                KEY_MUSIC_WAVE_DELAY_MS,
                MusicWaveTuning.DEFAULT_DELAY_MS,
            ),
        )

    fun setMusicIslandVisualizerDelayMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_MUSIC_WAVE_DELAY_MS, MusicWaveTuning.sanitizeDelayMs(ms))

    fun getMusicIslandVisualizerMinBrightnessPct(context: Context, service: XposedService?): Int =
        MusicWaveTuning.sanitizeMinBrightnessPct(
            readIntPref(
                context,
                service,
                KEY_MUSIC_WAVE_MIN_BRIGHTNESS_PCT,
                MusicWaveTuning.DEFAULT_BRIGHTNESS_PCT,
            ),
        )

    fun setMusicIslandVisualizerMinBrightnessPct(context: Context, service: XposedService?, percent: Int) =
        writeIntPref(
            context,
            service,
            KEY_MUSIC_WAVE_MIN_BRIGHTNESS_PCT,
            MusicWaveTuning.sanitizeMinBrightnessPct(percent),
        )
    fun isMusicIslandVisualizerTapLaunchApp(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_MUSIC_WAVE_TAP_LAUNCH_APP, false)

    fun setMusicIslandVisualizerTapLaunchApp(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_MUSIC_WAVE_TAP_LAUNCH_APP, enabled)

    fun getMusicIslandVisualizerStyle(context: Context, service: XposedService?): Int =
        MusicWaveTuning.sanitizeStyle(
            readIntPref(context, service, KEY_MUSIC_WAVE_STYLE, MusicWaveTuning.STYLE_BARS),
        )

    fun setMusicIslandVisualizerStyle(context: Context, service: XposedService?, style: Int) =
        writeIntPref(context, service, KEY_MUSIC_WAVE_STYLE, MusicWaveTuning.sanitizeStyle(style))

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

    fun getHideDeviceAdminsAppList(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_HIDE_DEVICE_ADMINS_APP_LIST, ""))

    fun setHideDeviceAdminsAppList(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted().joinToString(",")
        getLocalMirrorPrefs(context).edit().putString(KEY_HIDE_DEVICE_ADMINS_APP_LIST, encoded).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_HIDE_DEVICE_ADMINS_APP_LIST, encoded)?.apply()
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

    /**
     * Decodes a per-metric refresh interval into milliseconds (500..10000 ms, 100 ms / 0.1 s step).
     * Automatically migrates legacy integer-second values (1..30) -> (raw * 1000).
     */
    fun decodeSbMetricRefreshMs(raw: Int, defaultMs: Int): Int {
        val ms = when {
            raw in 1..30 -> raw * 1000
            raw >= 100 -> raw
            else -> defaultMs
        }
        return ((ms + 50) / 100 * 100).coerceIn(500, 10000)
    }

    fun getSbBatteryRefreshMs(context: Context, service: XposedService?): Int =
        decodeSbMetricRefreshMs(readIntPref(context, service, KEY_SB_BATTERY_REFRESH_SEC, 3000), 3000)

    fun setSbBatteryRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_BATTERY_REFRESH_SEC, decodeSbMetricRefreshMs(ms, 3000))

    fun isSbShowTemp(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_TEMP, true)

    fun setSbShowTemp(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_TEMP, enabled)

    fun isSbShowPower(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_POWER, true)

    fun setSbShowPower(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_POWER, enabled)

    fun isSbShowCpu(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_CPU, false)

    fun setSbShowCpu(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_CPU, enabled)

    fun isSbShowCpuFreq(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_CPU_FREQ, false)

    fun setSbShowCpuFreq(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_CPU_FREQ, enabled)

    fun isSbShowGpu(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_GPU, false)

    fun setSbShowGpu(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_GPU, enabled)

    fun getSbTempRefreshMs(context: Context, service: XposedService?): Int {
        val fallback = getSbBatteryRefreshMs(context, service)
        return decodeSbMetricRefreshMs(readIntPref(context, service, KEY_SB_TEMP_REFRESH_SEC, fallback), fallback)
    }

    fun setSbTempRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_TEMP_REFRESH_SEC, decodeSbMetricRefreshMs(ms, 3000))

    fun getSbCpuRefreshMs(context: Context, service: XposedService?): Int =
        decodeSbMetricRefreshMs(readIntPref(context, service, KEY_SB_CPU_REFRESH_SEC, 2000), 2000)

    fun setSbCpuRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_CPU_REFRESH_SEC, decodeSbMetricRefreshMs(ms, 2000))

    fun getSbCpuFreqRefreshMs(context: Context, service: XposedService?): Int =
        decodeSbMetricRefreshMs(readIntPref(context, service, KEY_SB_CPU_FREQ_REFRESH_SEC, 2000), 2000)

    fun setSbCpuFreqRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_CPU_FREQ_REFRESH_SEC, decodeSbMetricRefreshMs(ms, 2000))

    fun getSbGpuRefreshMs(context: Context, service: XposedService?): Int =
        decodeSbMetricRefreshMs(readIntPref(context, service, KEY_SB_GPU_REFRESH_SEC, 2000), 2000)

    fun setSbGpuRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_GPU_REFRESH_SEC, decodeSbMetricRefreshMs(ms, 2000))

    fun isSbShowFps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_SHOW_FPS, false)

    fun setSbShowFps(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SB_SHOW_FPS, enabled)

    fun getSbFpsRefreshMs(context: Context, service: XposedService?): Int =
        ((readIntPref(context, service, KEY_SB_FPS_REFRESH_MS, 1000) + 50) / 100 * 100).coerceIn(500, 10000)

    fun setSbFpsRefreshMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_SB_FPS_REFRESH_MS, ((ms + 50) / 100 * 100).coerceIn(500, 10000))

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
        readIntPref(context, service, KEY_ROG_HUD_SCALE, 100).coerceIn(30, 130)

    fun setRogHudScale(context: Context, service: XposedService?, scale: Int) =
        writeIntPref(context, service, KEY_ROG_HUD_SCALE, scale.coerceIn(30, 130))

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
        readIntPref(context, service, KEY_BYPASS_RESUME_DELTA, 3).coerceIn(1, 30)

    fun setBypassResumeDelta(context: Context, service: XposedService?, delta: Int) =
        writeIntPref(context, service, KEY_BYPASS_RESUME_DELTA, delta.coerceIn(1, 30))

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
                val resumeDelta = obj.optInt("resumeDelta", 3).coerceIn(1, 30)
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
                    put("resumeDelta", rule.resumeDelta.coerceIn(1, 30))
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

    fun isBypassLinkNativeImmediate(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BYPASS_LINK_NATIVE_IMMEDIATE, false)

    fun setBypassLinkNativeImmediate(context: Context, service: XposedService?, immediate: Boolean) =
        writeBoolPref(context, service, KEY_BYPASS_LINK_NATIVE_IMMEDIATE, immediate)

    fun getBypassLinkNativeTarget(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BYPASS_LINK_NATIVE_TARGET, 60).coerceIn(50, 70)

    fun setBypassLinkNativeTarget(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_BYPASS_LINK_NATIVE_TARGET, pct.coerceIn(50, 70))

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

    fun isSbMarqueeShowLandscape(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_MARQUEE_SHOW_LANDSCAPE, true)

    fun setSbMarqueeShowLandscape(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_SB_MARQUEE_SHOW_LANDSCAPE, show)

    fun isSbMarqueeShowInGame(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SB_MARQUEE_SHOW_IN_GAME, true)

    fun setSbMarqueeShowInGame(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_SB_MARQUEE_SHOW_IN_GAME, show)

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

    private const val SYSTEMUI_RESTART_COOLDOWN_MS = 75_000L

    @Volatile
    private var lastSystemUiForceStopElapsedMs: Long = 0L

    fun remainingSystemUiRestartCooldownSec(): Int {
        val last = lastSystemUiForceStopElapsedMs
        if (last <= 0L) return 0
        val elapsed = android.os.SystemClock.elapsedRealtime() - last
        if (elapsed !in 0L until SYSTEMUI_RESTART_COOLDOWN_MS) return 0
        return (((SYSTEMUI_RESTART_COOLDOWN_MS - elapsed) + 999L) / 1000L).toInt()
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
        val ok = runCatching {
            remote.edit().putString(KEY_FORCE_STOP_REQUEST, token).commit()
        }.getOrDefault(false)
        if (ok && FeatureRegistry.PKG_SYSTEMUI in clean) {
            lastSystemUiForceStopElapsedMs = android.os.SystemClock.elapsedRealtime()
        }
        return ok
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

    fun getPowerMenuStyle(context: Context, service: XposedService?): String {
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        if (remote != null && (remote.contains(KEY_POWER_AOSP_MENU_ENABLED) || remote.contains(KEY_POWER_MENU_STYLE))) {
            return resolvePowerMenuStyle(remote)
        }
        if (local.contains(KEY_POWER_AOSP_MENU_ENABLED) || local.contains(KEY_POWER_MENU_STYLE)) {
            return resolvePowerMenuStyle(local)
        }
        return resolvePowerMenuStyle(remote ?: local)
    }

    fun setPowerMenuStyle(context: Context, service: XposedService?, style: String) {
        val clean = if (style == POWER_MENU_STYLE_AOSP) POWER_MENU_STYLE_AOSP else POWER_MENU_STYLE_PLUS
        val isAosp = clean == POWER_MENU_STYLE_AOSP
        getLocalMirrorPrefs(context).edit()
            .putString(KEY_POWER_MENU_STYLE, clean)
            .putBoolean(KEY_POWER_AOSP_MENU_ENABLED, isAosp)
            .apply()
        getRemotePrefs(service)?.edit()
            ?.putString(KEY_POWER_MENU_STYLE, clean)
            ?.putBoolean(KEY_POWER_AOSP_MENU_ENABLED, isAosp)
            ?.apply()
    }

    fun isPowerSliderEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POWER_SLIDER_ENABLED, true)

    fun setPowerSliderEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_POWER_SLIDER_ENABLED, enabled)

    fun getPowerSliderText(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_POWER_SLIDER_TEXT, DEFAULT_POWER_SLIDER_TEXT)

    fun setPowerSliderText(context: Context, service: XposedService?, text: String) {
        val clean = text.trim().ifEmpty { DEFAULT_POWER_SLIDER_TEXT }
        getLocalMirrorPrefs(context).edit().putString(KEY_POWER_SLIDER_TEXT, clean).apply()
        getRemotePrefs(service)?.edit()?.putString(KEY_POWER_SLIDER_TEXT, clean)?.apply()
    }

    fun isPowerSliderBelowReboot(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POWER_SLIDER_BELOW_REBOOT, false)

    fun setPowerSliderBelowReboot(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_POWER_SLIDER_BELOW_REBOOT, enabled)

    fun isPowerSpacingEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POWER_SPACING_ENABLED, true)

    fun setPowerSpacingEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_POWER_SPACING_ENABLED, enabled)

    fun isPowerLongPressEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POWER_LONG_PRESS_ENABLED, true)

    fun setPowerLongPressEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_POWER_LONG_PRESS_ENABLED, enabled)

    fun isPowerHideSos(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POWER_HIDE_SOS, false)

    fun setPowerHideSos(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_POWER_HIDE_SOS, enabled)

    fun isPowerAospMenuEnabled(context: Context, service: XposedService?): Boolean =
        getPowerMenuStyle(context, service) == POWER_MENU_STYLE_AOSP

    fun setPowerAospMenuEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        setPowerMenuStyle(context, service, if (enabled) POWER_MENU_STYLE_AOSP else POWER_MENU_STYLE_PLUS)

    fun isSignalStackHideType(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_SIGNAL_STACK_HIDE_TYPE, false)

    fun setSignalStackHideType(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_SIGNAL_STACK_HIDE_TYPE, enabled)

    fun getSignalStackTypeScale(context: Context, service: XposedService?): Int {
        val remote = getRemotePrefs(service)
        val raw = if (remote != null && remote.contains(KEY_SIGNAL_STACK_TYPE_SCALE)) {
            remote.getInt(KEY_SIGNAL_STACK_TYPE_SCALE, 100)
        } else {
            getLocalMirrorPrefs(context).getInt(KEY_SIGNAL_STACK_TYPE_SCALE, 100)
        }
        return raw.coerceIn(80, 120)
    }

    fun setSignalStackTypeScale(context: Context, service: XposedService?, scale: Int) {
        val clamped = scale.coerceIn(80, 120)
        getLocalMirrorPrefs(context).edit().putInt(KEY_SIGNAL_STACK_TYPE_SCALE, clamped).apply()
        getRemotePrefs(service)?.edit()?.putInt(KEY_SIGNAL_STACK_TYPE_SCALE, clamped)?.apply()
    }

    fun isFeatureSupportedOnCurrentOs(feature: HookFeature): Boolean {
        if (feature.requiresOriginOs6Plus && Build.VERSION.SDK_INT < 36) return false
        if (feature.unsupportedOnOriginOs7Plus && Build.VERSION.SDK_INT >= 37) return false
        if (feature.id == FeatureRegistry.FEATURE_UPSLIDE_EARLY_BACK_FIX &&
            Build.VERSION.SDK_INT != 35
        ) {
            return false
        }
        return true
    }

    fun isFeatureHookReady(service: XposedService?, feature: HookFeature): Boolean {
        if (!feature.requiresLsposed) return true
        if (service == null) return false
        val scopes = getGrantedScopes(service)
        val hasSystem = scopes.contains("system") || scopes.contains("android")
        if (feature.id == FeatureRegistry.FEATURE_POWER_MENU_PLUS ||
            feature.id == FeatureRegistry.FEATURE_ISLAND_LSPOSED_NOTIF
        ) {
            val hasUi = scopes.contains(FeatureRegistry.PKG_SYSTEMUI) ||
                scopes.contains(FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN)
            return hasSystem && hasUi
        }
        if (feature.id == FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL) {
            return scopes.contains(FeatureRegistry.PKG_BBK_LAUNCHER) &&
                scopes.contains(FeatureRegistry.PKG_VIVO_UPSLIDE)
        }
        if (feature.id == FeatureRegistry.FEATURE_POP_OUT_BUTTONS) {
            return hasSystem && scopes.contains(FeatureRegistry.PKG_SYSTEMUI)
        }
        if (feature.id == FeatureRegistry.FEATURE_WINDOW_STYLE_EFFECTS) {
            return scopes.contains(FeatureRegistry.PKG_BBK_LAUNCHER) &&
                scopes.contains(FeatureRegistry.PKG_SYSTEMUI)
        }
        if (feature.id == FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) {
            return scopes.contains(FeatureRegistry.PKG_VIVO_AOD) ||
                scopes.contains(FeatureRegistry.PKG_VIVO_NIGHTPEARL)
        }
        if (feature.id == FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT) {
            return hasSystem || scopes.contains(FeatureRegistry.PKG_EXTERNAL_STORAGE)
        }
        return if (feature.targetPackage == FeatureRegistry.PKG_SYSTEM) {
            hasSystem
        } else {
            scopes.contains(feature.targetPackage)
        }
    }

    fun loadUiSettings(context: Context): AppUiSettings {
        val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
        val rawStickers = prefs.getString(KEY_THEME_HOME_STICKERS_JSON, "").orEmpty()
        return AppUiSettings(
            uiStyle = com.originhooks.app.model.AppUiStyle.fromKey(
                prefs.getString(KEY_THEME_UI_STYLE, null),
            ),
            themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME_MODE, ThemeMode.SYSTEM.key)),
            useMonet = prefs.getBoolean(KEY_USE_MONET, true),
            language = AppLanguage.fromKey(prefs.getString(KEY_LANGUAGE, AppLanguage.SYSTEM.key)),
            uiScalePercent = prefs.getInt(KEY_UI_SCALE_PERCENT, 100).coerceIn(75, 125),
            autoCheckUpdate = prefs.getBoolean(KEY_AUTO_CHECK_UPDATE, true),
            updateChannel = com.originhooks.app.model.UpdateChannel.fromKey(
                prefs.getString(
                    KEY_UPDATE_CHANNEL,
                    if (com.originhooks.app.BuildConfig.IS_NIGHTLY_BUILD) {
                        com.originhooks.app.model.UpdateChannel.NIGHTLY.key
                    } else {
                        com.originhooks.app.model.UpdateChannel.STABLE.key
                    },
                ),
            ),
            useGhProxy = prefs.getBoolean(KEY_UPDATE_USE_GH_PROXY, false),
            keyColorHex = normalizeColorHex(prefs.getString(KEY_THEME_KEY_COLOR, "").orEmpty()),
            customTextColorHex = normalizeColorHex(prefs.getString(KEY_THEME_TEXT_COLOR, "").orEmpty()),
            pureBlack = prefs.getBoolean(KEY_THEME_PURE_BLACK, false),
            paletteStyle = com.originhooks.app.model.ThemePaletteStyleOption.fromKey(
                prefs.getString(KEY_THEME_PALETTE_STYLE, null),
            ),
            colorSpec = com.originhooks.app.model.ThemeColorSpecOption.fromKey(
                prefs.getString(KEY_THEME_COLOR_SPEC, null),
            ),
            extractColorFromBg = prefs.getBoolean(KEY_THEME_EXTRACT_BG_COLOR, false),
            bgImagePath = prefs.getString(KEY_THEME_BG_IMAGE_PATH, "").orEmpty(),
            dynamicBgPath = prefs.getString(KEY_THEME_DYNAMIC_BG_PATH, "").orEmpty(),
            dynamicBgMuted = prefs.getBoolean(KEY_THEME_DYNAMIC_BG_MUTED, true),
            dynamicBgSpeedPercent = prefs.getInt(KEY_THEME_DYNAMIC_BG_SPEED, 100).coerceIn(50, 150),
            videoEngine = com.originhooks.app.model.DynamicVideoEngine.fromKey(
                prefs.getString(KEY_THEME_VIDEO_ENGINE, null),
            ),
            bgBlurPercent = prefs.getInt(KEY_THEME_BG_BLUR, 0).coerceIn(0, 100),
            bgScrimPercent = prefs.getInt(KEY_THEME_BG_SCRIM, 0).coerceIn(-80, 80),
            bgFocusX = prefs.getFloat(KEY_THEME_BG_FOCUS_X, 0f).coerceIn(-1f, 1f),
            bgFocusY = prefs.getFloat(KEY_THEME_BG_FOCUS_Y, 0f).coerceIn(-1f, 1f),
            bgZoomPercent = prefs.getInt(KEY_THEME_BG_ZOOM, 100).coerceIn(100, 250),
            cardAlphaPercent = prefs.getInt(KEY_THEME_CARD_ALPHA, 82).coerceIn(20, 100),
            bgUpdatedAt = prefs.getLong(KEY_THEME_BG_UPDATED_AT, 0L),
            heroBannerPath = prefs.getString(KEY_THEME_HERO_BANNER_PATH, "").orEmpty(),
            heroDynamicPath = prefs.getString(KEY_THEME_HERO_DYNAMIC_PATH, "").orEmpty(),
            heroScrimPercent = prefs.getInt(KEY_THEME_HERO_SCRIM, -25).coerceIn(-80, 80),
            heroFocusX = prefs.getFloat(KEY_THEME_HERO_FOCUS_X, 0f).coerceIn(-1f, 1f),
            heroFocusY = prefs.getFloat(KEY_THEME_HERO_FOCUS_Y, 0f).coerceIn(-1f, 1f),
            heroZoomPercent = prefs.getInt(KEY_THEME_HERO_ZOOM, 100).coerceIn(100, 250),
            customHomeTitle = prefs.getString(KEY_THEME_CUSTOM_HOME_TITLE, "").orEmpty(),
            hideHomeSubtitle = prefs.getBoolean(KEY_THEME_HIDE_HOME_SUBTITLE, false),
            hideHomeDecor = prefs.getBoolean(KEY_THEME_HIDE_HOME_DECOR, false),
            showHeroMascot = true,
            heroMascotStyle = com.originhooks.app.model.HeroMascotStyle.ELLEN_CHIBI,
            heroMascotSizePct = prefs.getInt(KEY_THEME_HERO_MASCOT_SIZE_PCT, 100).coerceIn(60, 160),
            heroMascotFlingSensitivityPct = prefs.getInt(KEY_THEME_HERO_MASCOT_FLING_PCT, 100).coerceIn(50, 200),
            homeStickers = decodeHomeStickers(rawStickers),
            floatingBottomBar = prefs.getBoolean(KEY_THEME_FLOATING_BOTTOM_BAR, false),
            showNewFixBadges = prefs.getBoolean(KEY_THEME_SHOW_NEW_FIX_BADGES, true),
            featuresGridLayout = prefs.getBoolean(KEY_THEME_FEATURES_GRID_LAYOUT, false),
        )
    }

    fun saveUiSettings(context: Context, settings: AppUiSettings) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_THEME_UI_STYLE, settings.uiStyle.key)
            .putString(KEY_THEME_MODE, settings.themeMode.key)
            .putBoolean(KEY_USE_MONET, settings.useMonet)
            .putString(KEY_LANGUAGE, settings.language.key)
            .putInt(KEY_UI_SCALE_PERCENT, settings.uiScalePercent.coerceIn(75, 125))
            .putBoolean(KEY_AUTO_CHECK_UPDATE, settings.autoCheckUpdate)
            .putString(KEY_UPDATE_CHANNEL, settings.updateChannel.key)
            .putBoolean(KEY_UPDATE_USE_GH_PROXY, settings.useGhProxy)
            .putString(KEY_THEME_KEY_COLOR, normalizeColorHex(settings.keyColorHex))
            .putString(KEY_THEME_TEXT_COLOR, normalizeColorHex(settings.customTextColorHex))
            .putBoolean(KEY_THEME_PURE_BLACK, settings.pureBlack)
            .putString(KEY_THEME_PALETTE_STYLE, settings.paletteStyle.key)
            .putString(KEY_THEME_COLOR_SPEC, settings.colorSpec.key)
            .putBoolean(KEY_THEME_EXTRACT_BG_COLOR, settings.extractColorFromBg)
            .putString(KEY_THEME_BG_IMAGE_PATH, settings.bgImagePath)
            .putString(KEY_THEME_DYNAMIC_BG_PATH, settings.dynamicBgPath)
            .putBoolean(KEY_THEME_DYNAMIC_BG_MUTED, settings.dynamicBgMuted)
            .putInt(KEY_THEME_DYNAMIC_BG_SPEED, settings.dynamicBgSpeedPercent.coerceIn(50, 150))
            .putString(KEY_THEME_VIDEO_ENGINE, settings.videoEngine.key)
            .putInt(KEY_THEME_BG_BLUR, settings.bgBlurPercent.coerceIn(0, 100))
            .putInt(KEY_THEME_BG_SCRIM, settings.bgScrimPercent.coerceIn(-80, 80))
            .putFloat(KEY_THEME_BG_FOCUS_X, settings.bgFocusX.coerceIn(-1f, 1f))
            .putFloat(KEY_THEME_BG_FOCUS_Y, settings.bgFocusY.coerceIn(-1f, 1f))
            .putInt(KEY_THEME_BG_ZOOM, settings.bgZoomPercent.coerceIn(100, 250))
            .putInt(KEY_THEME_CARD_ALPHA, settings.cardAlphaPercent.coerceIn(20, 100))
            .putLong(KEY_THEME_BG_UPDATED_AT, settings.bgUpdatedAt)
            .putString(KEY_THEME_HERO_BANNER_PATH, settings.heroBannerPath)
            .putString(KEY_THEME_HERO_DYNAMIC_PATH, settings.heroDynamicPath)
            .putInt(KEY_THEME_HERO_SCRIM, settings.heroScrimPercent.coerceIn(-80, 80))
            .putFloat(KEY_THEME_HERO_FOCUS_X, settings.heroFocusX.coerceIn(-1f, 1f))
            .putFloat(KEY_THEME_HERO_FOCUS_Y, settings.heroFocusY.coerceIn(-1f, 1f))
            .putInt(KEY_THEME_HERO_ZOOM, settings.heroZoomPercent.coerceIn(100, 250))
            .putString(KEY_THEME_CUSTOM_HOME_TITLE, settings.customHomeTitle.take(48))
            .putBoolean(KEY_THEME_HIDE_HOME_SUBTITLE, settings.hideHomeSubtitle)
            .putBoolean(KEY_THEME_HIDE_HOME_DECOR, settings.hideHomeDecor)
            .putBoolean(KEY_THEME_SHOW_HERO_MASCOT, true)
            .putString(KEY_THEME_HERO_MASCOT_STYLE, settings.heroMascotStyle.key)
            .putInt(KEY_THEME_HERO_MASCOT_SIZE_PCT, settings.heroMascotSizePct.coerceIn(60, 160))
            .putInt(KEY_THEME_HERO_MASCOT_FLING_PCT, settings.heroMascotFlingSensitivityPct.coerceIn(50, 200))
            .putString(KEY_THEME_HOME_STICKERS_JSON, encodeHomeStickers(settings.homeStickers))
            .putBoolean(KEY_THEME_FLOATING_BOTTOM_BAR, settings.floatingBottomBar)
            .putBoolean(KEY_THEME_SHOW_NEW_FIX_BADGES, settings.showNewFixBadges)
            .putBoolean(KEY_THEME_FEATURES_GRID_LAYOUT, settings.featuresGridLayout)
            .apply()
    }

    fun getCompanionPosition(context: Context): Pair<Float, Float> {
        val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
        val x = prefs.getFloat(KEY_COMPANION_POS_X, 0.96f).coerceIn(0f, 1f)
        val y = prefs.getFloat(KEY_COMPANION_POS_Y, 0.78f).coerceIn(0f, 1f)
        return x to y
    }

    fun setCompanionPosition(context: Context, normX: Float, normY: Float) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_COMPANION_POS_X, normX.coerceIn(0f, 1f))
            .putFloat(KEY_COMPANION_POS_Y, normY.coerceIn(0f, 1f))
            .apply()
    }

    fun getCompanionLastFedMs(context: Context): Long =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getLong(KEY_COMPANION_LAST_FED_MS, 0L)
            .coerceAtLeast(0L)

    fun getCompanionFeedCount(context: Context): Int =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_COMPANION_FEED_COUNT, 0)
            .coerceAtLeast(0)

    fun recordCompanionFed(context: Context, nowMs: Long = System.currentTimeMillis()): Int {
        val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
        val nextCount = (prefs.getInt(KEY_COMPANION_FEED_COUNT, 0) + 1).coerceAtLeast(1)
        prefs.edit()
            .putLong(KEY_COMPANION_LAST_FED_MS, nowMs)
            .putInt(KEY_COMPANION_FEED_COUNT, nextCount)
            .apply()
        return nextCount
    }

    private fun encodeHomeStickers(stickers: List<com.originhooks.app.model.HomeCardSticker>): String {
        if (stickers.isEmpty()) return ""
        val arr = org.json.JSONArray()
        stickers.forEach { s ->
            arr.put(
                org.json.JSONObject().apply {
                    put("id", s.id)
                    put("f", s.fileName)
                    put("x", s.xPercent.toDouble())
                    put("y", s.yPercent.toDouble())
                    put("s", s.scale.toDouble())
                    put("r", s.rotation.toDouble())
                    put("a", s.alpha.toDouble())
                    if (s.originalFileName.isNotBlank()) put("orig", s.originalFileName)
                    if (s.bgRemoved) put("rmbg", true)
                    if (s.bgTolerance != 38) put("tol", s.bgTolerance)
                    if (s.bgExtraSeeds.isNotBlank()) put("seeds", s.bgExtraSeeds)
                },
            )
        }
        return arr.toString()
    }

    private fun decodeHomeStickers(raw: String): List<com.originhooks.app.model.HomeCardSticker> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = org.json.JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").ifBlank { "st_$i" }
                    val fileName = obj.optString("f", "")
                    if (fileName.isBlank()) continue
                    add(
                        com.originhooks.app.model.HomeCardSticker(
                            id = id,
                            fileName = fileName,
                            xPercent = obj.optDouble("x", 0.72).toFloat().coerceIn(0.05f, 0.95f),
                            yPercent = obj.optDouble("y", 0.50).toFloat().coerceIn(0.05f, 0.95f),
                            scale = obj.optDouble("s", 1.0).toFloat().coerceIn(0.3f, 2.5f),
                            rotation = obj.optDouble("r", 0.0).toFloat().coerceIn(-180f, 180f),
                            alpha = obj.optDouble("a", 1.0).toFloat().coerceIn(0.2f, 1.0f),
                            originalFileName = obj.optString("orig", ""),
                            bgRemoved = obj.optBoolean("rmbg", false),
                            bgTolerance = obj.optInt("tol", 38).coerceIn(5, 110),
                            bgExtraSeeds = obj.optString("seeds", ""),
                        ),
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    fun saveAutoCheckUpdate(context: Context, enabled: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_AUTO_CHECK_UPDATE, enabled).apply()
    }

    fun saveUpdateChannel(context: Context, channel: com.originhooks.app.model.UpdateChannel) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString(KEY_UPDATE_CHANNEL, channel.key).apply()
    }

    fun saveUseGhProxy(context: Context, enabled: Boolean) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_UPDATE_USE_GH_PROXY, enabled).apply()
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

    fun getWelcomeSeenVersion(context: Context): Int =
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_WELCOME_SEEN_VERSION, 0)

    fun shouldShowWelcome(context: Context): Boolean =
        getWelcomeSeenVersion(context) < CURRENT_WELCOME_VERSION

    fun markWelcomeSeen(context: Context, version: Int = CURRENT_WELCOME_VERSION) {
        context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_WELCOME_SEEN_VERSION, version)
            .apply()
    }

    fun isFeatureEnabled(context: Context, service: XposedService?, featureId: String): Boolean {
        val key = featureEnabledKey(featureId)
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        if (featureId == FeatureRegistry.FEATURE_POWER_MENU_PLUS) {
            val merged = when {
                remote != null && remote.contains(key) -> remote.getBoolean(key, false)
                else -> local.getBoolean(key, false)
            }
            if (merged) return true
            val legacyKey = featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU)
            return when {
                remote != null && remote.contains(legacyKey) -> remote.getBoolean(legacyKey, false)
                else -> local.getBoolean(legacyKey, false)
            }
        }
        return when {
            remote != null && remote.contains(key) -> remote.getBoolean(key, false)
            else -> local.getBoolean(key, false)
        }
    }

    // ---- Extinguish (True Screen-Off Background Run) ----
    fun getExtinguishMode(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_EXTINGUISH_MODE, EXTINGUISH_MODE_POWER_OFF).let {
            if (it == EXTINGUISH_MODE_BRIGHTNESS_NEG1) it else EXTINGUISH_MODE_POWER_OFF
        }

    fun setExtinguishMode(context: Context, service: XposedService?, mode: String) =
        writeStringPref(
            context,
            service,
            KEY_EXTINGUISH_MODE,
            if (mode == EXTINGUISH_MODE_BRIGHTNESS_NEG1) mode else EXTINGUISH_MODE_POWER_OFF,
        )

    fun isExtinguishGameCubeBtn(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_EXTINGUISH_GAMECUBE_BTN, true)

    fun setExtinguishGameCubeBtn(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_EXTINGUISH_GAMECUBE_BTN, enabled)

    fun isPerfGameCubeBtn(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_PERF_GAMECUBE_BTN, true)

    fun setPerfGameCubeBtn(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_PERF_GAMECUBE_BTN, enabled)

    fun isExtinguishFloatingBtn(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_EXTINGUISH_FLOATING_BTN, false)

    fun setExtinguishFloatingBtn(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_EXTINGUISH_FLOATING_BTN, enabled)

    fun isExtinguishWakeVolume(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_EXTINGUISH_WAKE_VOLUME, true)

    fun setExtinguishWakeVolume(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_EXTINGUISH_WAKE_VOLUME, enabled)

    fun isExtinguishTouchLock(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_EXTINGUISH_TOUCH_LOCK, true)

    fun setExtinguishTouchLock(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_EXTINGUISH_TOUCH_LOCK, enabled)

    fun getExtinguishTimerMin(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_EXTINGUISH_TIMER_MIN, 0).coerceIn(0, 240)

    fun setExtinguishTimerMin(context: Context, service: XposedService?, minutes: Int) =
        writeIntPref(context, service, KEY_EXTINGUISH_TIMER_MIN, minutes.coerceIn(0, 240))

    fun requestExtinguishAction(context: Context, service: XposedService?, cmd: String, delayMs: Long = 0L) {
        val token = "$cmd:$delayMs:${System.currentTimeMillis()}"
        writeStringPref(context, service, KEY_EXTINGUISH_ACTION_REQUEST, token)
    }

    // ---- Atomic Island Glow ----
    fun getIslandGlowStyle(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ISLAND_GLOW_STYLE, ISLAND_GLOW_STYLE_BREATHING).let {
            if (it in VALID_ISLAND_GLOW_STYLES) it else ISLAND_GLOW_STYLE_BREATHING
        }

    val VALID_ISLAND_GLOW_STYLES = setOf(
        ISLAND_GLOW_STYLE_OFF,
        ISLAND_GLOW_STYLE_BREATHING,
        ISLAND_GLOW_STYLE_FLOWING,
        ISLAND_GLOW_STYLE_STATIC,
        ISLAND_GLOW_STYLE_RAINBOW,
        ISLAND_GLOW_STYLE_COMET,
        ISLAND_GLOW_STYLE_NEON,
        ISLAND_GLOW_STYLE_PULSE,
        ISLAND_GLOW_STYLE_AURORA,
        ISLAND_GLOW_STYLE_MUSIC_BEAT,
        ISLAND_GLOW_STYLE_DUAL_COMETS,
        ISLAND_GLOW_STYLE_PRISM_CRYSTAL,
        ISLAND_GLOW_STYLE_GYRO_GLASS,
    )

    fun setIslandGlowStyle(context: Context, service: XposedService?, style: String) =
        writeStringPref(context, service, KEY_ISLAND_GLOW_STYLE, style)

    fun isIslandGlowExpanded(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_GLOW_EXPANDED, true)

    fun setIslandGlowExpanded(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_GLOW_EXPANDED, enabled)

    // ---- Island Aura / Spot Glow ----
    fun getIslandSpotStyle(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SPOT_STYLE, 0).coerceIn(0, 13)

    fun setIslandSpotStyle(context: Context, service: XposedService?, style: Int) =
        writeIntPref(context, service, KEY_ISLAND_SPOT_STYLE, style.coerceIn(0, 13))

    fun getIslandSpotSize(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SPOT_SIZE, 0).coerceIn(0, 2)

    fun setIslandSpotSize(context: Context, service: XposedService?, size: Int) =
        writeIntPref(context, service, KEY_ISLAND_SPOT_SIZE, size.coerceIn(0, 2))

    fun getIslandSpotSpeed(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SPOT_SPEED, 1).coerceIn(0, 2)

    fun setIslandSpotSpeed(context: Context, service: XposedService?, speed: Int) =
        writeIntPref(context, service, KEY_ISLAND_SPOT_SPEED, speed.coerceIn(0, 2))

    fun getIslandSpotAlpha(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SPOT_ALPHA, 75).coerceIn(10, 100)

    fun setIslandSpotAlpha(context: Context, service: XposedService?, alpha: Int) =
        writeIntPref(context, service, KEY_ISLAND_SPOT_ALPHA, alpha.coerceIn(10, 100))

    fun isIslandSpotOnlyMusic(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SPOT_ONLY_MUSIC, false)

    fun setIslandSpotOnlyMusic(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SPOT_ONLY_MUSIC, enabled)

    fun isIslandSpotExpanded(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SPOT_EXPANDED, true)

    fun setIslandSpotExpanded(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SPOT_EXPANDED, enabled)

    // ---- Progress Ring Customization ----
    fun getIslandRingStyle(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_RING_STYLE, 0).coerceIn(0, 4)

    fun setIslandRingStyle(context: Context, service: XposedService?, style: Int) =
        writeIntPref(context, service, KEY_ISLAND_RING_STYLE, style.coerceIn(0, 4))

    fun getIslandRingThickness(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_RING_THICKNESS, 0).coerceIn(0, 2)

    fun setIslandRingThickness(context: Context, service: XposedService?, thickness: Int) =
        writeIntPref(context, service, KEY_ISLAND_RING_THICKNESS, thickness.coerceIn(0, 2))

    // ---- Expanded Island Custom Background ----
    fun isIslandExpandedBgEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_EXPANDED_BG_ENABLED, false)

    fun setIslandExpandedBgEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_EXPANDED_BG_ENABLED, enabled)

    fun getIslandExpandedBgAlpha(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_EXPANDED_BG_ALPHA, 80).coerceIn(10, 100)

    fun setIslandExpandedBgAlpha(context: Context, service: XposedService?, alpha: Int) =
        writeIntPref(context, service, KEY_ISLAND_EXPANDED_BG_ALPHA, alpha.coerceIn(10, 100))

    fun getIslandExpandedBgToken(context: Context, service: XposedService?): Long {
        val remote = getRemotePrefs(service)
        if (remote != null && remote.contains(KEY_ISLAND_EXPANDED_BG_TOKEN)) {
            return runCatching { remote.getLong(KEY_ISLAND_EXPANDED_BG_TOKEN, 0L) }.getOrDefault(0L)
        }
        return getLocalMirrorPrefs(context).getLong(KEY_ISLAND_EXPANDED_BG_TOKEN, 0L)
    }

    fun saveIslandExpandedBgBytes(context: Context, service: XposedService?, pngBytes: ByteArray?) {
        val localFile = java.io.File(context.filesDir, ISLAND_EXPANDED_BG_FILE)
        val token = if (pngBytes != null && pngBytes.isNotEmpty()) System.currentTimeMillis() else 0L
        if (pngBytes != null && pngBytes.isNotEmpty()) {
            runCatching { localFile.writeBytes(pngBytes) }
            if (service != null) {
                runCatching {
                    service.openRemoteFile(ISLAND_EXPANDED_BG_FILE).use { pfd ->
                        android.os.ParcelFileDescriptor.AutoCloseOutputStream(pfd).use { out ->
                            out.write(pngBytes)
                            out.flush()
                        }
                    }
                }
            }
        } else {
            runCatching { localFile.delete() }
        }
        val b64 = if (pngBytes != null && pngBytes.size <= 420_000) {
            android.util.Base64.encodeToString(pngBytes, android.util.Base64.NO_WRAP)
        } else {
            ""
        }
        fun write(p: SharedPreferences) {
            p.edit()
                .putLong(KEY_ISLAND_EXPANDED_BG_TOKEN, token)
                .putString(KEY_ISLAND_EXPANDED_BG_BASE64, b64)
                .putBoolean(KEY_ISLAND_EXPANDED_BG_ENABLED, pngBytes != null && pngBytes.isNotEmpty())
                .apply()
        }
        write(getLocalMirrorPrefs(context))
        getRemotePrefs(service)?.let { write(it) }
    }

    // ---- Granular Live Events, Lockscreen Music & Blacklists ----
    fun isIslandMusicLockscreenEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_MUSIC_LOCKSCREEN, true)

    fun setIslandMusicLockscreenEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_MUSIC_LOCKSCREEN, enabled)

    fun getIslandMusicBlacklist(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_ISLAND_MUSIC_BLACKLIST, ""))

    fun setIslandMusicBlacklist(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("\n")
        writeStringPref(context, service, KEY_ISLAND_MUSIC_BLACKLIST, encoded)
    }

    fun isIslandDownloadsEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_DOWNLOADS_ENABLED, true)

    fun setIslandDownloadsEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_DOWNLOADS_ENABLED, enabled)

    fun isIslandDownloadPercentOutside(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_DOWNLOAD_PERCENT_OUTSIDE, false)

    fun setIslandDownloadPercentOutside(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_DOWNLOAD_PERCENT_OUTSIDE, enabled)

    fun isIslandDownloadExitAnim(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_DOWNLOAD_EXIT_ANIM, true)

    fun setIslandDownloadExitAnim(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_DOWNLOAD_EXIT_ANIM, enabled)

    fun getIslandDownloadBlacklist(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_ISLAND_DOWNLOAD_BLACKLIST, ""))

    fun setIslandDownloadBlacklist(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("\n")
        writeStringPref(context, service, KEY_ISLAND_DOWNLOAD_BLACKLIST, encoded)
    }

    fun isIslandTimersEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_TIMERS_ENABLED, true)

    fun setIslandTimersEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_TIMERS_ENABLED, enabled)

    fun isIslandRecordingEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_RECORDING_ENABLED, true)

    fun setIslandRecordingEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_RECORDING_ENABLED, enabled)

    fun isIslandSystemAppsEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SYSTEM_APPS, true)

    fun setIslandSystemAppsEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SYSTEM_APPS, enabled)

    fun isIslandCallsEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_CALLS_ENABLED, true)

    fun setIslandCallsEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_CALLS_ENABLED, enabled)

    fun isIslandTaxiEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_TAXI_ENABLED, true)

    fun setIslandTaxiEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_TAXI_ENABLED, enabled)

    fun isIslandExpandAllApps(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_EXPAND_ALL_APPS, false)

    fun setIslandExpandAllApps(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_EXPAND_ALL_APPS, enabled)

    fun getIslandExpandApps(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_ISLAND_EXPAND_APPS, ""))

    fun setIslandExpandApps(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString("\n")
        writeStringPref(context, service, KEY_ISLAND_EXPAND_APPS, encoded)
    }

    // ---- Island System Events ----
    fun isIslandSysChargingEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SYS_CHARGING, true)

    fun setIslandSysChargingEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SYS_CHARGING, enabled)

    fun isIslandSysBluetoothEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SYS_BLUETOOTH, true)

    fun setIslandSysBluetoothEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SYS_BLUETOOTH, enabled)

    fun isIslandSysFlashlightEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SYS_FLASHLIGHT, true)

    fun setIslandSysFlashlightEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SYS_FLASHLIGHT, enabled)

    fun isIslandSysPrivacyEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SYS_PRIVACY, true)

    fun setIslandSysPrivacyEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SYS_PRIVACY, enabled)

    fun getIslandSysBatteryStyle(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ISLAND_SYS_BATTERY_STYLE, ISLAND_SYS_BATTERY_CIRCLE).let {
            when (it) {
                ISLAND_SYS_BATTERY_HORIZONTAL, ISLAND_SYS_BATTERY_VERTICAL -> it
                else -> ISLAND_SYS_BATTERY_CIRCLE
            }
        }

    fun setIslandSysBatteryStyle(context: Context, service: XposedService?, style: String) {
        val safe = when (style) {
            ISLAND_SYS_BATTERY_HORIZONTAL, ISLAND_SYS_BATTERY_VERTICAL -> style
            else -> ISLAND_SYS_BATTERY_CIRCLE
        }
        writeStringPref(context, service, KEY_ISLAND_SYS_BATTERY_STYLE, safe)
    }

    fun isIslandSysLowBatteryEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_SYS_LOW_BATTERY, false)

    fun setIslandSysLowBatteryEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_SYS_LOW_BATTERY, enabled)

    fun getIslandSysLowBatteryLevel(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_SYS_LOW_BATTERY_LEVEL, 20).coerceIn(5, 50)

    fun setIslandSysLowBatteryLevel(context: Context, service: XposedService?, level: Int) =
        writeIntPref(context, service, KEY_ISLAND_SYS_LOW_BATTERY_LEVEL, level.coerceIn(5, 50))

    fun requestIslandSysBatteryPreview(context: Context, service: XposedService?) {
        val ts = System.currentTimeMillis()
        getLocalMirrorPrefs(context).edit().putLong(KEY_ISLAND_SYS_BATTERY_PREVIEW_TS, ts).apply()
        getRemotePrefs(service)?.edit()?.putLong(KEY_ISLAND_SYS_BATTERY_PREVIEW_TS, ts)?.apply()
    }

    // ---- Keyguard Elastic Bouncer (OS 7) ----
    fun isBouncerElasticKeyPressEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BOUNCER_ELASTIC_KEY_PRESS, true)

    fun setBouncerElasticKeyPressEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BOUNCER_ELASTIC_KEY_PRESS, enabled)

    fun isBouncerElasticAppearEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BOUNCER_ELASTIC_APPEAR, true)

    fun setBouncerElasticAppearEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BOUNCER_ELASTIC_APPEAR, enabled)

    fun getBouncerElasticStrength(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BOUNCER_ELASTIC_STRENGTH, 100).coerceIn(60, 150)

    fun setBouncerElasticStrength(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_BOUNCER_ELASTIC_STRENGTH, pct.coerceIn(60, 150))

    fun getIslandGlowColorMode(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ISLAND_GLOW_COLOR_MODE, ISLAND_GLOW_COLOR_AUTO).let {
            if (it == ISLAND_GLOW_COLOR_RGB || it == ISLAND_GLOW_COLOR_CUSTOM) it else ISLAND_GLOW_COLOR_AUTO
        }

    fun setIslandGlowColorMode(context: Context, service: XposedService?, mode: String) =
        writeStringPref(context, service, KEY_ISLAND_GLOW_COLOR_MODE, mode)

    fun getIslandGlowColorHex(context: Context, service: XposedService?): String =
        normalizeColorHex(readStringPref(context, service, KEY_ISLAND_GLOW_COLOR_HEX, "#38BDF8")).ifEmpty { "#38BDF8" }

    fun setIslandGlowColorHex(context: Context, service: XposedService?, hex: String) =
        writeStringPref(context, service, KEY_ISLAND_GLOW_COLOR_HEX, normalizeColorHex(hex).ifEmpty { "#38BDF8" })

    fun getIslandGlowWidthDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_GLOW_WIDTH_DP, 2).coerceIn(1, 5)

    fun setIslandGlowWidthDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_ISLAND_GLOW_WIDTH_DP, dp.coerceIn(1, 5))

    fun getIslandGlowIntensity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_GLOW_INTENSITY, 75).coerceIn(20, 100)

    fun setIslandGlowIntensity(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_ISLAND_GLOW_INTENSITY, pct.coerceIn(20, 100))

    fun getIslandGlowSpeed(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_GLOW_SPEED, 5).coerceIn(1, 10)

    fun setIslandGlowSpeed(context: Context, service: XposedService?, speed: Int) =
        writeIntPref(context, service, KEY_ISLAND_GLOW_SPEED, speed.coerceIn(1, 10))

    // ---- Lock in the Island ----
    fun getIslandLockStyle(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_ISLAND_LOCK_STYLE, ISLAND_LOCK_STYLE_EXPANDED).let {
            if (it == ISLAND_LOCK_STYLE_COMPACT) ISLAND_LOCK_STYLE_COMPACT else ISLAND_LOCK_STYLE_EXPANDED
        }

    fun setIslandLockStyle(context: Context, service: XposedService?, style: String) =
        writeStringPref(
            context,
            service,
            KEY_ISLAND_LOCK_STYLE,
            if (style == ISLAND_LOCK_STYLE_COMPACT) ISLAND_LOCK_STYLE_COMPACT else ISLAND_LOCK_STYLE_EXPANDED,
        )

    fun isIslandLockShowScanBar(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_LOCK_SHOW_SCAN_BAR, true)

    fun setIslandLockShowScanBar(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_LOCK_SHOW_SCAN_BAR, show)

    fun isIslandLockAlwaysExpand(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_LOCK_ALWAYS_EXPAND, false)

    fun setIslandLockAlwaysExpand(context: Context, service: XposedService?, alwaysExpand: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_LOCK_ALWAYS_EXPAND, alwaysExpand)

    fun getIslandLockExpandMode(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_ISLAND_LOCK_EXPAND_MODE, "")
        return when (raw) {
            ISLAND_LOCK_EXPAND_NEVER,
            ISLAND_LOCK_EXPAND_ON_SCAN,
            ISLAND_LOCK_EXPAND_ALWAYS,
            -> raw
            else -> if (isIslandLockAlwaysExpand(context, service)) {
                ISLAND_LOCK_EXPAND_ALWAYS
            } else {
                ISLAND_LOCK_EXPAND_ON_SCAN
            }
        }
    }

    fun setIslandLockExpandMode(context: Context, service: XposedService?, mode: String) {
        val clean = when (mode) {
            ISLAND_LOCK_EXPAND_NEVER,
            ISLAND_LOCK_EXPAND_ON_SCAN,
            ISLAND_LOCK_EXPAND_ALWAYS,
            -> mode
            else -> ISLAND_LOCK_EXPAND_ON_SCAN
        }
        writeStringPref(context, service, KEY_ISLAND_LOCK_EXPAND_MODE, clean)
        writeBoolPref(context, service, KEY_ISLAND_LOCK_ALWAYS_EXPAND, clean == ISLAND_LOCK_EXPAND_ALWAYS)
    }

    fun getIslandLockOffsetY(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_LOCK_OFFSET_Y, 0).coerceIn(-60, 120)

    fun setIslandLockOffsetY(context: Context, service: XposedService?, offsetPx: Int) =
        writeIntPref(context, service, KEY_ISLAND_LOCK_OFFSET_Y, offsetPx.coerceIn(-60, 120))

    fun isIslandLockAutoHideUnlocked(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_UNLOCKED, true)

    fun setIslandLockAutoHideUnlocked(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_UNLOCKED, enabled)

    fun getIslandLockAutoHideSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_SEC, 3).coerceIn(1, 10)

    fun setIslandLockAutoHideSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_SEC, sec.coerceIn(1, 10))

    fun isIslandLockAutoHideIdle(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_IDLE, true)

    fun setIslandLockAutoHideIdle(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_IDLE, enabled)

    fun getIslandLockAutoHideIdleSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_IDLE_SEC, 3).coerceIn(1, 15)

    fun setIslandLockAutoHideIdleSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_ISLAND_LOCK_AUTO_HIDE_IDLE_SEC, sec.coerceIn(1, 15))

    fun getIslandLockUnlockHoldSec(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_ISLAND_LOCK_UNLOCK_HOLD_SEC, 0).coerceIn(0, 30)

    fun setIslandLockUnlockHoldSec(context: Context, service: XposedService?, sec: Int) =
        writeIntPref(context, service, KEY_ISLAND_LOCK_UNLOCK_HOLD_SEC, sec.coerceIn(0, 30))

    // ---- Karaoke Live Lyrics Strip ----
    fun isLyricStripShowStrip(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LYRIC_STRIP_SHOW_STRIP, true)

    fun setLyricStripShowStrip(context: Context, service: XposedService?, show: Boolean) =
        writeBoolPref(context, service, KEY_LYRIC_STRIP_SHOW_STRIP, show)

    fun isPlayerLyricsSubEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(
            context,
            service,
            featureEnabledKey(FeatureRegistry.FEATURE_PLAYER_LYRICS),
            true,
        )

    fun setPlayerLyricsSubEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(
            context,
            service,
            featureEnabledKey(FeatureRegistry.FEATURE_PLAYER_LYRICS),
            enabled,
        )

    fun isLyricStripDualLine(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LYRIC_STRIP_DUAL_LINE, false)

    fun setLyricStripDualLine(context: Context, service: XposedService?, dual: Boolean) =
        writeBoolPref(context, service, KEY_LYRIC_STRIP_DUAL_LINE, dual)

    fun getLyricStripOpacity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LYRIC_STRIP_OPACITY, 68).coerceIn(20, 95)

    fun setLyricStripOpacity(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_LYRIC_STRIP_OPACITY, pct.coerceIn(20, 95))

    fun getLyricStripFontSp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LYRIC_STRIP_FONT_SP, 12).coerceIn(10, 16)

    fun setLyricStripFontSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_LYRIC_STRIP_FONT_SP, sp.coerceIn(10, 16))

    fun getLyricStripOffsetYDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LYRIC_STRIP_OFFSET_Y_DP, 4).coerceIn(-12, 36)

    fun setLyricStripOffsetYDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_LYRIC_STRIP_OFFSET_Y_DP, dp.coerceIn(-12, 36))

    fun isLyricStripHideLandscape(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LYRIC_STRIP_HIDE_LANDSCAPE, true)

    fun setLyricStripHideLandscape(context: Context, service: XposedService?, hide: Boolean) =
        writeBoolPref(context, service, KEY_LYRIC_STRIP_HIDE_LANDSCAPE, hide)

    fun getLyricStripSyncOffsetMs(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LYRIC_STRIP_SYNC_OFFSET_MS, 0).coerceIn(-2000, 2000)

    fun setLyricStripSyncOffsetMs(context: Context, service: XposedService?, ms: Int) =
        writeIntPref(context, service, KEY_LYRIC_STRIP_SYNC_OFFSET_MS, ms.coerceIn(-2000, 2000))

    fun isLyricStripOnlineFetch(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LYRIC_STRIP_ONLINE_FETCH, true)

    fun setLyricStripOnlineFetch(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LYRIC_STRIP_ONLINE_FETCH, enabled)

    fun getPlayerLyricsFontSp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_PLAYER_LYRICS_FONT_SP, 18).coerceIn(10, 28)

    fun setPlayerLyricsFontSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_PLAYER_LYRICS_FONT_SP, sp.coerceIn(10, 28))

    // ---- Launcher Genie Warp App Animation ----
    fun getGenieStyle(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_GENIE_STYLE, GENIE_STYLE_AUTO)
            .takeIf { it in VALID_GENIE_STYLES } ?: GENIE_STYLE_AUTO

    fun setGenieStyle(context: Context, service: XposedService?, style: String) =
        writeStringPref(context, service, KEY_GENIE_STYLE, if (style in VALID_GENIE_STYLES) style else GENIE_STYLE_AUTO)

    fun getGenieIntensity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_GENIE_INTENSITY, GENIE_INTENSITY_DEFAULT)
            .coerceIn(GENIE_INTENSITY_MIN, GENIE_INTENSITY_MAX)

    fun setGenieIntensity(context: Context, service: XposedService?, value: Int) =
        writeIntPref(context, service, KEY_GENIE_INTENSITY, value.coerceIn(GENIE_INTENSITY_MIN, GENIE_INTENSITY_MAX))

    fun getGenieStretch(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_GENIE_STRETCH, GENIE_STRETCH_DEFAULT)
            .coerceIn(GENIE_STRETCH_MIN, GENIE_STRETCH_MAX)

    fun setGenieStretch(context: Context, service: XposedService?, value: Int) =
        writeIntPref(context, service, KEY_GENIE_STRETCH, value.coerceIn(GENIE_STRETCH_MIN, GENIE_STRETCH_MAX))

    fun getGenieThrowHeight(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_GENIE_THROW_HEIGHT, GENIE_THROW_HEIGHT_DEFAULT)
            .coerceIn(GENIE_THROW_HEIGHT_MIN, GENIE_THROW_HEIGHT_MAX)

    fun setGenieThrowHeight(context: Context, service: XposedService?, value: Int) =
        writeIntPref(
            context,
            service,
            KEY_GENIE_THROW_HEIGHT,
            value.coerceIn(GENIE_THROW_HEIGHT_MIN, GENIE_THROW_HEIGHT_MAX),
        )

    fun getGenieCornerRadius(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_GENIE_CORNER_RADIUS, GENIE_CORNER_RADIUS_DEFAULT)
            .coerceIn(GENIE_CORNER_RADIUS_MIN, GENIE_CORNER_RADIUS_MAX)

    fun setGenieCornerRadius(context: Context, service: XposedService?, value: Int) =
        writeIntPref(
            context,
            service,
            KEY_GENIE_CORNER_RADIUS,
            value.coerceIn(GENIE_CORNER_RADIUS_MIN, GENIE_CORNER_RADIUS_MAX),
        )

    fun getGenieStiffness(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_GENIE_STIFFNESS, GENIE_STIFFNESS_DEFAULT)
            .coerceIn(GENIE_STIFFNESS_MIN, GENIE_STIFFNESS_MAX)

    fun setGenieStiffness(context: Context, service: XposedService?, value: Int) =
        writeIntPref(context, service, KEY_GENIE_STIFFNESS, value.coerceIn(GENIE_STIFFNESS_MIN, GENIE_STIFFNESS_MAX))

    fun isGenieOnOpenEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GENIE_ON_OPEN, true)

    fun setGenieOnOpenEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GENIE_ON_OPEN, enabled)

    fun isGenieOnCloseEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GENIE_ON_CLOSE, true)

    fun setGenieOnCloseEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GENIE_ON_CLOSE, enabled)

    fun isGenieKeepBlurEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GENIE_KEEP_BLUR, true)

    fun setGenieKeepBlurEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GENIE_KEEP_BLUR, enabled)

    // ---- CorePatch Clean-Room (PackageManager Signature & Install Patch) ----
    fun isCpDowngradeEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_DOWNGRADE, true)

    fun setCpDowngradeEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_DOWNGRADE, enabled)

    fun isCpVerificationEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_VERIFICATION, true)

    fun setCpVerificationEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_VERIFICATION, enabled)

    fun isCpDigestEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_DIGEST, true)

    fun setCpDigestEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_DIGEST, enabled)

    fun isCpExactSigEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_EXACT_SIG, false)

    fun setCpExactSigEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_EXACT_SIG, enabled)

    fun isCpUsePrevSigEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_USE_PREV_SIG, false)

    fun setCpUsePrevSigEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_USE_PREV_SIG, enabled)

    fun isCpSharedUserEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_SHARED_USER, false)

    fun setCpSharedUserEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_SHARED_USER, enabled)

    fun isCpMinSdkEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_MIN_SDK, false)

    fun setCpMinSdkEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_MIN_SDK, enabled)

    fun isCpArscAlignEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_ARSC_ALIGN, false)

    fun setCpArscAlignEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_ARSC_ALIGN, enabled)

    fun isCpDisableVerifierEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_DISABLE_VERIFIER, true)

    fun setCpDisableVerifierEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_DISABLE_VERIFIER, enabled)

    fun isCpDisableDevVerifEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_DISABLE_DEV_VERIF, false)

    fun setCpDisableDevVerifEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_DISABLE_DEV_VERIF, enabled)

    fun isCpHiddenApiSysAppEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_HIDDEN_API_SYSAPP, false)

    fun setCpHiddenApiSysAppEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_HIDDEN_API_SYSAPP, enabled)

    fun isCpDisableAdbRestrictEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_DISABLE_ADB_RESTRICT, false)

    fun setCpDisableAdbRestrictEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_DISABLE_ADB_RESTRICT, enabled)

    fun isCpBypassBlocklistEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CP_BYPASS_BLOCKLIST, true)

    fun setCpBypassBlocklistEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CP_BYPASS_BLOCKLIST, enabled)

    // ---- Installer Locker (Clean-Room AOSP system_server) ----
    fun getIlTargetPackage(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_IL_TARGET_PKG, "")

    fun setIlTargetPackage(context: Context, service: XposedService?, pkg: String) =
        writeStringPref(context, service, KEY_IL_TARGET_PKG, pkg.trim())

    fun getIlTargetActivity(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_IL_TARGET_ACTIVITY, "")

    fun setIlTargetActivity(context: Context, service: XposedService?, activity: String) =
        writeStringPref(context, service, KEY_IL_TARGET_ACTIVITY, activity.trim())

    fun isIlForceComponentEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_IL_FORCE_COMPONENT, false)

    fun setIlForceComponentEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_IL_FORCE_COMPONENT, enabled)

    fun isIlInterceptSessionEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_IL_INTERCEPT_SESSION, true)

    fun setIlInterceptSessionEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_IL_INTERCEPT_SESSION, enabled)

    fun isIlInterceptUninstallEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_IL_INTERCEPT_UNINSTALL, false)

    fun setIlInterceptUninstallEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_IL_INTERCEPT_UNINSTALL, enabled)

    fun isIlFixUriPermissionEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_IL_FIX_URI_PERMISSION, true)

    fun setIlFixUriPermissionEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_IL_FIX_URI_PERMISSION, enabled)

    // ---- Control Center Full Album Art (OriginOS 5 / 6 / 7) ----
    fun isCcMediaFillHideThumbEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CC_MEDIA_FILL_HIDE_THUMB, true)

    fun setCcMediaFillHideThumbEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CC_MEDIA_FILL_HIDE_THUMB, enabled)

    fun getCcMediaFillDimPercent(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_CC_MEDIA_FILL_DIM_PERCENT, CC_MEDIA_FILL_DIM_DEFAULT)
            .coerceIn(CC_MEDIA_FILL_DIM_MIN, CC_MEDIA_FILL_DIM_MAX)

    fun setCcMediaFillDimPercent(context: Context, service: XposedService?, percent: Int) =
        writeIntPref(
            context,
            service,
            KEY_CC_MEDIA_FILL_DIM_PERCENT,
            percent.coerceIn(CC_MEDIA_FILL_DIM_MIN, CC_MEDIA_FILL_DIM_MAX),
        )

    fun getCcMediaFillBlurPercent(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_CC_MEDIA_FILL_BLUR_PERCENT, CC_MEDIA_FILL_BLUR_DEFAULT)
            .coerceIn(CC_MEDIA_FILL_BLUR_MIN, CC_MEDIA_FILL_BLUR_MAX)

    fun setCcMediaFillBlurPercent(context: Context, service: XposedService?, percent: Int) =
        writeIntPref(
            context,
            service,
            KEY_CC_MEDIA_FILL_BLUR_PERCENT,
            percent.coerceIn(CC_MEDIA_FILL_BLUR_MIN, CC_MEDIA_FILL_BLUR_MAX),
        )

    fun getCcMediaFillCornerDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_CC_MEDIA_FILL_CORNER_DP, CC_MEDIA_FILL_CORNER_DEFAULT)
            .coerceIn(CC_MEDIA_FILL_CORNER_MIN, CC_MEDIA_FILL_CORNER_MAX)

    fun setCcMediaFillCornerDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(
            context,
            service,
            KEY_CC_MEDIA_FILL_CORNER_DP,
            dp.coerceIn(CC_MEDIA_FILL_CORNER_MIN, CC_MEDIA_FILL_CORNER_MAX),
        )

    fun isCcMediaFillCrossfadeEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CC_MEDIA_FILL_CROSSFADE, true)

    fun setCcMediaFillCrossfadeEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CC_MEDIA_FILL_CROSSFADE, enabled)

    fun isCcMediaFillHiResEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CC_MEDIA_FILL_HIRES, true)

    fun setCcMediaFillHiResEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CC_MEDIA_FILL_HIRES, enabled)

    fun isCcMediaFillTrimBarsEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CC_MEDIA_FILL_TRIM_BARS, true)

    fun setCcMediaFillTrimBarsEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CC_MEDIA_FILL_TRIM_BARS, enabled)

    // ---- BBK Launcher Suite (ported from OriginCeiler) ----
    fun getLauncherGridColumns(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_GRID_COLUMNS, LAUNCHER_GRID_COL_DEFAULT)
            .coerceIn(LAUNCHER_GRID_COL_MIN, LAUNCHER_GRID_COL_MAX)

    fun setLauncherGridColumns(context: Context, service: XposedService?, cols: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_GRID_COLUMNS, cols.coerceIn(LAUNCHER_GRID_COL_MIN, LAUNCHER_GRID_COL_MAX))

    fun getLauncherGridRows(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_GRID_ROWS, LAUNCHER_GRID_ROW_DEFAULT)
            .coerceIn(LAUNCHER_GRID_ROW_MIN, LAUNCHER_GRID_ROW_MAX)

    fun setLauncherGridRows(context: Context, service: XposedService?, rows: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_GRID_ROWS, rows.coerceIn(LAUNCHER_GRID_ROW_MIN, LAUNCHER_GRID_ROW_MAX))

    fun getLauncherGridOrigColumns(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_GRID_ORIG_COLUMNS, 4).coerceIn(3, 6)

    fun setLauncherGridOrigColumns(context: Context, service: XposedService?, cols: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_GRID_ORIG_COLUMNS, cols.coerceIn(3, 6))

    fun getLauncherGridOrigRows(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_GRID_ORIG_ROWS, 7).coerceIn(4, 10)

    fun setLauncherGridOrigRows(context: Context, service: XposedService?, rows: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_GRID_ORIG_ROWS, rows.coerceIn(4, 10))

    fun getLauncherGridRowSpacingPct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_GRID_ROW_SPACING_PCT, LAUNCHER_GRID_ROW_SPACING_DEFAULT)
            .coerceIn(LAUNCHER_GRID_ROW_SPACING_MIN, LAUNCHER_GRID_ROW_SPACING_MAX)

    fun setLauncherGridRowSpacingPct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LAUNCHER_GRID_ROW_SPACING_PCT,
            pct.coerceIn(LAUNCHER_GRID_ROW_SPACING_MIN, LAUNCHER_GRID_ROW_SPACING_MAX),
        )

    fun getLauncherSearchOffsetDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_SEARCH_OFFSET_DP, LAUNCHER_SEARCH_OFFSET_DEFAULT)
            .coerceIn(LAUNCHER_SEARCH_OFFSET_MIN, LAUNCHER_SEARCH_OFFSET_MAX)

    fun setLauncherSearchOffsetDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(
            context,
            service,
            KEY_LAUNCHER_SEARCH_OFFSET_DP,
            dp.coerceIn(LAUNCHER_SEARCH_OFFSET_MIN, LAUNCHER_SEARCH_OFFSET_MAX),
        )

    fun getLauncherSearchScalePct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_SEARCH_SCALE_PCT, LAUNCHER_SEARCH_SCALE_DEFAULT)
            .coerceIn(LAUNCHER_SEARCH_SCALE_MIN, LAUNCHER_SEARCH_SCALE_MAX)

    fun setLauncherSearchScalePct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LAUNCHER_SEARCH_SCALE_PCT,
            pct.coerceIn(LAUNCHER_SEARCH_SCALE_MIN, LAUNCHER_SEARCH_SCALE_MAX),
        )

    fun getLauncherIconSizePct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_ICON_SIZE_PCT, LAUNCHER_ICON_SIZE_DEFAULT)
            .coerceIn(LAUNCHER_ICON_SIZE_MIN, LAUNCHER_ICON_SIZE_MAX)

    fun setLauncherIconSizePct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_ICON_SIZE_PCT, pct.coerceIn(LAUNCHER_ICON_SIZE_MIN, LAUNCHER_ICON_SIZE_MAX))

    fun getLauncherIconLabelSizePct(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_ICON_LABEL_SIZE_PCT, LAUNCHER_ICON_LABEL_SIZE_DEFAULT)
            .coerceIn(LAUNCHER_ICON_LABEL_SIZE_MIN, LAUNCHER_ICON_LABEL_SIZE_MAX)

    fun setLauncherIconLabelSizePct(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LAUNCHER_ICON_LABEL_SIZE_PCT,
            pct.coerceIn(LAUNCHER_ICON_LABEL_SIZE_MIN, LAUNCHER_ICON_LABEL_SIZE_MAX),
        )

    fun getLauncherShakeSensitivity(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_SHAKE_SENSITIVITY, LAUNCHER_SHAKE_SENS_DEFAULT)
            .coerceIn(LAUNCHER_SHAKE_SENS_MIN, LAUNCHER_SHAKE_SENS_MAX)

    fun setLauncherShakeSensitivity(context: Context, service: XposedService?, value: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_SHAKE_SENSITIVITY, value.coerceIn(LAUNCHER_SHAKE_SENS_MIN, LAUNCHER_SHAKE_SENS_MAX))

    fun triggerLauncherShakeTest(context: Context, service: XposedService?) {
        val token = System.currentTimeMillis()
        getLocalMirrorPrefs(context).edit().putLong(KEY_LAUNCHER_SHAKE_TEST_TOKEN, token).apply()
        getRemotePrefs(service)?.edit()?.putLong(KEY_LAUNCHER_SHAKE_TEST_TOKEN, token)?.commit()
    }

    fun getLauncherPixelSearchTint(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_LAUNCHER_PIXEL_SEARCH_TINT, 0)

    fun setLauncherPixelSearchTint(context: Context, service: XposedService?, color: Int) =
        writeIntPref(context, service, KEY_LAUNCHER_PIXEL_SEARCH_TINT, color)

    // ---- SystemUI Style & Control Center Suite (ported from OriginCeiler) ----
    fun getNotifClockScale(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_NOTIF_CLOCK_SCALE, NOTIF_CLOCK_SCALE_DEFAULT)
            .coerceIn(NOTIF_CLOCK_SCALE_MIN, NOTIF_CLOCK_SCALE_MAX)

    fun setNotifClockScale(context: Context, service: XposedService?, scale: Int) =
        writeIntPref(context, service, KEY_NOTIF_CLOCK_SCALE, scale.coerceIn(NOTIF_CLOCK_SCALE_MIN, NOTIF_CLOCK_SCALE_MAX))

    fun isNotifClockGlassEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_NOTIF_CLOCK_GLASS, true)

    fun setNotifClockGlassEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_NOTIF_CLOCK_GLASS, enabled)

    fun isNotifClockLunarEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_NOTIF_CLOCK_LUNAR, false)

    fun setNotifClockLunarEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_NOTIF_CLOCK_LUNAR, enabled)

    fun getNotifClockLunarFormat(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_NOTIF_CLOCK_LUNAR_FORMAT, NOTIF_CLOCK_LUNAR_FORMAT_SHORT)
            .coerceIn(0, NOTIF_CLOCK_LUNAR_FORMAT_DETAIL_CANCHI)

    fun setNotifClockLunarFormat(context: Context, service: XposedService?, format: Int) =
        writeIntPref(context, service, KEY_NOTIF_CLOCK_LUNAR_FORMAT, format.coerceIn(0, NOTIF_CLOCK_LUNAR_FORMAT_DETAIL_CANCHI))

    fun getNotifClockLunarPosition(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_NOTIF_CLOCK_LUNAR_POSITION, NOTIF_CLOCK_LUNAR_POS_SAME_LINE)
            .coerceIn(0, NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK)

    fun setNotifClockLunarPosition(context: Context, service: XposedService?, pos: Int) =
        writeIntPref(context, service, KEY_NOTIF_CLOCK_LUNAR_POSITION, pos.coerceIn(0, NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK))

    fun getNotifClockLunarSep(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_NOTIF_CLOCK_LUNAR_SEP, NOTIF_CLOCK_LUNAR_SEP_DOT)
            .coerceIn(0, NOTIF_CLOCK_LUNAR_SEP_PAREN)

    fun setNotifClockLunarSep(context: Context, service: XposedService?, sep: Int) =
        writeIntPref(context, service, KEY_NOTIF_CLOCK_LUNAR_SEP, sep.coerceIn(0, NOTIF_CLOCK_LUNAR_SEP_PAREN))

    fun getMatNotifCornerDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_MAT_NOTIF_CORNER_DP, MAT_NOTIF_CORNER_DEFAULT)
            .coerceIn(MAT_NOTIF_CORNER_MIN, MAT_NOTIF_CORNER_MAX)

    fun setMatNotifCornerDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_MAT_NOTIF_CORNER_DP, dp.coerceIn(MAT_NOTIF_CORNER_MIN, MAT_NOTIF_CORNER_MAX))

    fun getMatNotifPaddingDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_MAT_NOTIF_PADDING_DP, MAT_NOTIF_PADDING_DEFAULT)
            .coerceIn(MAT_NOTIF_PADDING_MIN, MAT_NOTIF_PADDING_MAX)

    fun setMatNotifPaddingDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_MAT_NOTIF_PADDING_DP, dp.coerceIn(MAT_NOTIF_PADDING_MIN, MAT_NOTIF_PADDING_MAX))

    fun getVolumeDialogStyle(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_VOLUME_DIALOG_STYLE, VOLUME_STYLE_MATERIAL)
        return if (raw in VALID_VOLUME_STYLES) raw else VOLUME_STYLE_MATERIAL
    }

    fun setVolumeDialogStyle(context: Context, service: XposedService?, style: String) {
        val valid = if (style in VALID_VOLUME_STYLES) style else VOLUME_STYLE_MATERIAL
        writeStringPref(context, service, KEY_VOLUME_DIALOG_STYLE, valid)
    }

    fun getVolumePerAppMode(context: Context, service: XposedService?): String {
        val raw = readStringPref(context, service, KEY_VOLUME_PER_APP_MODE, VOLUME_PER_APP_EXPAND)
        return if (raw in VALID_VOLUME_PER_APP_MODES) raw else VOLUME_PER_APP_EXPAND
    }

    fun setVolumePerAppMode(context: Context, service: XposedService?, mode: String) {
        val valid = if (mode in VALID_VOLUME_PER_APP_MODES) mode else VOLUME_PER_APP_EXPAND
        writeStringPref(context, service, KEY_VOLUME_PER_APP_MODE, valid)
    }

    fun getPopOutDepth(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_POP_OUT_DEPTH, POP_OUT_DEPTH_DEFAULT)
            .coerceIn(POP_OUT_DEPTH_MIN, POP_OUT_DEPTH_MAX)

    fun setPopOutDepth(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_POP_OUT_DEPTH, dp.coerceIn(POP_OUT_DEPTH_MIN, POP_OUT_DEPTH_MAX))

    fun getPopOutVolUpY(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_POP_OUT_VOL_UP_Y, POP_OUT_VOL_UP_DEFAULT).coerceIn(5, 95)

    fun setPopOutVolUpY(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_POP_OUT_VOL_UP_Y, pct.coerceIn(5, 95))

    fun getPopOutVolDownY(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_POP_OUT_VOL_DOWN_Y, POP_OUT_VOL_DOWN_DEFAULT).coerceIn(5, 95)

    fun setPopOutVolDownY(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_POP_OUT_VOL_DOWN_Y, pct.coerceIn(5, 95))

    fun getPopOutPowerY(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_POP_OUT_POWER_Y, POP_OUT_POWER_DEFAULT).coerceIn(5, 95)

    fun setPopOutPowerY(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_POP_OUT_POWER_Y, pct.coerceIn(5, 95))

    fun isPopOutLeftSide(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POP_OUT_LEFT_SIDE, false)

    fun setPopOutLeftSide(context: Context, service: XposedService?, left: Boolean) =
        writeBoolPref(context, service, KEY_POP_OUT_LEFT_SIDE, left)

    fun isPopOutEditPreview(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_POP_OUT_EDIT_PREVIEW, false)

    fun setPopOutEditPreview(context: Context, service: XposedService?, preview: Boolean) =
        writeBoolPref(context, service, KEY_POP_OUT_EDIT_PREVIEW, preview)

    // ---- Lockscreen Liquid Theme ----
    fun getLockscreenLiquidMode(context: Context, service: XposedService?): String =
        readStringPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_MODE,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.MODE_SQUISHY,
        ).takeIf { it in com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.VALID_MODES }
            ?: com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.MODE_SQUISHY

    fun setLockscreenLiquidMode(context: Context, service: XposedService?, mode: String) {
        val safe = mode.takeIf { it in com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.VALID_MODES }
            ?: com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.MODE_SQUISHY
        writeStringPref(context, service, KEY_LOCKSCREEN_LIQUID_MODE, safe)
    }

    fun getLockscreenLiquidArea(context: Context, service: XposedService?): String =
        readStringPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_AREA,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AREA_FULL,
        ).takeIf { it in com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.VALID_AREAS }
            ?: com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AREA_FULL

    fun setLockscreenLiquidArea(context: Context, service: XposedService?, area: String) {
        val safe = area.takeIf { it in com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.VALID_AREAS }
            ?: com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AREA_FULL
        writeStringPref(context, service, KEY_LOCKSCREEN_LIQUID_AREA, safe)
    }

    fun getLockscreenLiquidZones(context: Context, service: XposedService?): String =
        readStringPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_ZONES,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.DEFAULT_ZONES_SPEC,
        )

    fun setLockscreenLiquidZones(context: Context, service: XposedService?, spec: String) =
        writeStringPref(context, service, KEY_LOCKSCREEN_LIQUID_ZONES, spec)

    fun getLockscreenLiquidStrength(context: Context, service: XposedService?): Int =
        readIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_STRENGTH,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.STRENGTH_DEFAULT,
        ).coerceIn(
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.STRENGTH_MIN,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.STRENGTH_MAX,
        )

    fun setLockscreenLiquidStrength(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_STRENGTH,
            pct.coerceIn(
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.STRENGTH_MIN,
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.STRENGTH_MAX,
            ),
        )

    fun getLockscreenLiquidBounce(context: Context, service: XposedService?): Int =
        readIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_BOUNCE,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.BOUNCE_DEFAULT,
        ).coerceIn(
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.BOUNCE_MIN,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.BOUNCE_MAX,
        )

    fun setLockscreenLiquidBounce(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_BOUNCE,
            pct.coerceIn(
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.BOUNCE_MIN,
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.BOUNCE_MAX,
            ),
        )

    fun getLockscreenLiquidRadius(context: Context, service: XposedService?): Int =
        readIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_RADIUS,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.RADIUS_DEFAULT,
        ).coerceIn(
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.RADIUS_MIN,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.RADIUS_MAX,
        )

    fun setLockscreenLiquidRadius(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_RADIUS,
            pct.coerceIn(
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.RADIUS_MIN,
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.RADIUS_MAX,
            ),
        )

    fun isLockscreenLiquidShakeEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOCKSCREEN_LIQUID_SHAKE, true)

    fun setLockscreenLiquidShakeEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOCKSCREEN_LIQUID_SHAKE, enabled)

    fun getLockscreenLiquidShakeSens(context: Context, service: XposedService?): Int =
        readIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_SHAKE_SENS,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.SHAKE_SENS_DEFAULT,
        ).coerceIn(
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.SHAKE_SENS_MIN,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.SHAKE_SENS_MAX,
        )

    fun setLockscreenLiquidShakeSens(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_SHAKE_SENS,
            pct.coerceIn(
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.SHAKE_SENS_MIN,
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.SHAKE_SENS_MAX,
            ),
        )

    fun isLockscreenLiquidTouchCapture(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOCKSCREEN_LIQUID_TOUCH_CAPTURE, true)

    fun setLockscreenLiquidTouchCapture(context: Context, service: XposedService?, capture: Boolean) =
        writeBoolPref(context, service, KEY_LOCKSCREEN_LIQUID_TOUCH_CAPTURE, capture)

    fun isLockscreenLiquidAutoBounceEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE, false)

    fun setLockscreenLiquidAutoBounceEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE, enabled)

    fun getLockscreenLiquidAutoBounceInterval(context: Context, service: XposedService?): Int =
        readIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_INTERVAL,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_DEFAULT,
        ).coerceIn(
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MIN,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MAX,
        )

    fun setLockscreenLiquidAutoBounceInterval(context: Context, service: XposedService?, deciseconds: Int) =
        writeIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_INTERVAL,
            deciseconds.coerceIn(
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MIN,
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_INTERVAL_MAX,
            ),
        )

    fun getLockscreenLiquidAutoBouncePower(context: Context, service: XposedService?): Int =
        readIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_POWER,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_POWER_DEFAULT,
        ).coerceIn(
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MIN,
            com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MAX,
        )

    fun setLockscreenLiquidAutoBouncePower(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(
            context,
            service,
            KEY_LOCKSCREEN_LIQUID_AUTO_BOUNCE_POWER,
            pct.coerceIn(
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MIN,
                com.originhooks.app.xposed.handlers.LockscreenLiquidConfig.AUTO_BOUNCE_POWER_MAX,
            ),
        )

    fun getGoogleFeedProvider(context: Context, service: XposedService?): String =
        readStringPref(context, service, KEY_GOOGLE_FEED_PROVIDER, "").trim()

    fun setGoogleFeedProvider(context: Context, service: XposedService?, packageName: String) =
        writeStringPref(context, service, KEY_GOOGLE_FEED_PROVIDER, packageName.trim())

    fun getGameCubeUnlockGpuPanel(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_GPU_PANEL, true)

    fun setGameCubeUnlockGpuPanel(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_GPU_PANEL, enabled)

    fun getGameCubeUnlockMonsterPlus(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MONSTER_PLUS, true)

    fun setGameCubeUnlockMonsterPlus(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MONSTER_PLUS, enabled)

    fun getGameCubeUnlockKplBadge(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_KPL_BADGE, false)

    fun setGameCubeUnlockKplBadge(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_KPL_BADGE, enabled)

    fun getGameCubeUnlockVaa(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_VAA, true)

    fun setGameCubeUnlockVaa(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_VAA, enabled)

    fun getGameCubeUnlockMemcVsrCoexist(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST, true)

    fun setGameCubeUnlockMemcVsrCoexist(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MEMC_VSR_COEXIST, enabled)

    fun getGameCubeUnlockMemcNoThermalCap(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP, false)

    fun setGameCubeUnlockMemcNoThermalCap(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MEMC_NO_THERMAL_CAP, enabled)

    fun getGameCubeUnlockMaxTouchRate(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE, true)

    fun setGameCubeUnlockMaxTouchRate(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_GAMECUBE_UNLOCK_MAX_TOUCH_RATE, enabled)

    // ---- Screen Refresh Rate Lock ----
    fun getRefreshRateTargetHz(context: Context, service: XposedService?): Int {
        val raw = readIntPref(context, service, KEY_REFRESH_RATE_TARGET_HZ, REFRESH_RATE_DEFAULT_HZ)
        return if (raw <= 0) 0 else raw.coerceIn(REFRESH_RATE_MIN_HZ, REFRESH_RATE_MAX_HZ)
    }

    fun setRefreshRateTargetHz(context: Context, service: XposedService?, hz: Int) {
        val safe = if (hz <= 0) 0 else hz.coerceIn(REFRESH_RATE_MIN_HZ, REFRESH_RATE_MAX_HZ)
        writeIntPref(context, service, KEY_REFRESH_RATE_TARGET_HZ, safe)
    }

    fun getRefreshRateScopeMode(context: Context, service: XposedService?): String =
        when (readStringPref(context, service, KEY_REFRESH_RATE_SCOPE_MODE, RR_SCOPE_ALL)) {
            RR_SCOPE_BLACKLIST -> RR_SCOPE_BLACKLIST
            RR_SCOPE_WHITELIST -> RR_SCOPE_WHITELIST
            else -> RR_SCOPE_ALL
        }

    fun setRefreshRateScopeMode(context: Context, service: XposedService?, mode: String) {
        val safe = when (mode) {
            RR_SCOPE_BLACKLIST -> RR_SCOPE_BLACKLIST
            RR_SCOPE_WHITELIST -> RR_SCOPE_WHITELIST
            else -> RR_SCOPE_ALL
        }
        writeStringPref(context, service, KEY_REFRESH_RATE_SCOPE_MODE, safe)
    }

    fun getRefreshRateBlacklist(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_REFRESH_RATE_BLACKLIST, ""))

    fun setRefreshRateBlacklist(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        writeStringPref(context, service, KEY_REFRESH_RATE_BLACKLIST, encoded)
    }

    fun getRefreshRateWhitelist(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_REFRESH_RATE_WHITELIST, ""))

    fun setRefreshRateWhitelist(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        writeStringPref(context, service, KEY_REFRESH_RATE_WHITELIST, encoded)
    }

    // ---- NoStorageRestrict (Direct Access + SAF Bypass) ----
    fun isNsrSafEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_NSR_SAF_ENABLED, true)

    fun setNsrSafEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_NSR_SAF_ENABLED, enabled)

    fun isNsrDirectEnabled(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_NSR_DIRECT_ENABLED, true)

    fun setNsrDirectEnabled(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_NSR_DIRECT_ENABLED, enabled)

    fun getNsrDirectMode(context: Context, service: XposedService?): String =
        when (readStringPref(context, service, KEY_NSR_DIRECT_MODE, NSR_DIRECT_MODE_ALL_MANAGERS)) {
            NSR_DIRECT_MODE_WHITELIST -> NSR_DIRECT_MODE_WHITELIST
            else -> NSR_DIRECT_MODE_ALL_MANAGERS
        }

    fun setNsrDirectMode(context: Context, service: XposedService?, mode: String) {
        val safe = if (mode == NSR_DIRECT_MODE_WHITELIST) NSR_DIRECT_MODE_WHITELIST else NSR_DIRECT_MODE_ALL_MANAGERS
        writeStringPref(context, service, KEY_NSR_DIRECT_MODE, safe)
    }

    fun getNsrDirectWhitelist(context: Context, service: XposedService?): Set<String> =
        parsePackageSet(readStringPref(context, service, KEY_NSR_DIRECT_WHITELIST, ""))

    fun setNsrDirectWhitelist(context: Context, service: XposedService?, packages: Set<String>) {
        val encoded = packages.map { it.trim() }.filter { it.isNotEmpty() }.sorted().joinToString(",")
        writeStringPref(context, service, KEY_NSR_DIRECT_WHITELIST, encoded)
    }

    // ---- Lockscreen Clock Templates ----
    fun isClockTplShowTab(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_CLOCK_TPL_SHOW_TAB, true)

    fun setClockTplShowTab(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_CLOCK_TPL_SHOW_TAB, enabled)

    // ---- Recents Corner RAM Info ----
    fun sanitizeRecentsRamPosition(raw: String?): String = when (raw) {
        RECENTS_RAM_POS_TOP_LEFT,
        RECENTS_RAM_POS_BOTTOM_RIGHT,
        RECENTS_RAM_POS_BOTTOM_LEFT -> raw
        else -> RECENTS_RAM_POS_TOP_RIGHT
    }

    fun sanitizeRecentsRamFormat(raw: String?): String = when (raw) {
        RECENTS_RAM_FMT_USED_TOTAL_PCT,
        RECENTS_RAM_FMT_RAM_USED_TOTAL,
        RECENTS_RAM_FMT_FREE_TOTAL -> raw
        else -> RECENTS_RAM_FMT_USED_TOTAL
    }

    fun sanitizeRecentsRamStyle(raw: String?): String = when (raw) {
        RECENTS_RAM_STYLE_PROGRESS,
        RECENTS_RAM_STYLE_MINIMAL -> raw
        else -> RECENTS_RAM_STYLE_PILL
    }

    fun getRecentsRamPosition(context: Context, service: XposedService?): String =
        sanitizeRecentsRamPosition(readStringPref(context, service, KEY_RECENTS_RAM_POSITION, RECENTS_RAM_POS_TOP_RIGHT))

    fun setRecentsRamPosition(context: Context, service: XposedService?, pos: String) =
        writeStringPref(context, service, KEY_RECENTS_RAM_POSITION, sanitizeRecentsRamPosition(pos))

    fun getRecentsRamFormat(context: Context, service: XposedService?): String =
        sanitizeRecentsRamFormat(readStringPref(context, service, KEY_RECENTS_RAM_FORMAT, RECENTS_RAM_FMT_USED_TOTAL))

    fun setRecentsRamFormat(context: Context, service: XposedService?, fmt: String) =
        writeStringPref(context, service, KEY_RECENTS_RAM_FORMAT, sanitizeRecentsRamFormat(fmt))

    fun getRecentsRamStyle(context: Context, service: XposedService?): String =
        sanitizeRecentsRamStyle(readStringPref(context, service, KEY_RECENTS_RAM_STYLE, RECENTS_RAM_STYLE_PILL))

    fun setRecentsRamStyle(context: Context, service: XposedService?, st: String) =
        writeStringPref(context, service, KEY_RECENTS_RAM_STYLE, sanitizeRecentsRamStyle(st))

    fun isRecentsRamRoundTotal(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_RECENTS_RAM_ROUND_TOTAL, true)

    fun setRecentsRamRoundTotal(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_RECENTS_RAM_ROUND_TOTAL, enabled)

    fun isRecentsRamColorByLoad(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_RECENTS_RAM_COLOR_BY_LOAD, true)

    fun setRecentsRamColorByLoad(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_RECENTS_RAM_COLOR_BY_LOAD, enabled)

    fun getRecentsRamTextSizeSp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_RECENTS_RAM_TEXT_SIZE_SP, RECENTS_RAM_TEXT_SIZE_DEFAULT)
            .coerceIn(RECENTS_RAM_TEXT_SIZE_MIN, RECENTS_RAM_TEXT_SIZE_MAX)

    fun setRecentsRamTextSizeSp(context: Context, service: XposedService?, sp: Int) =
        writeIntPref(context, service, KEY_RECENTS_RAM_TEXT_SIZE_SP, sp.coerceIn(RECENTS_RAM_TEXT_SIZE_MIN, RECENTS_RAM_TEXT_SIZE_MAX))

    fun getRecentsRamBgAlpha(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_RECENTS_RAM_BG_ALPHA, RECENTS_RAM_BG_ALPHA_DEFAULT)
            .coerceIn(RECENTS_RAM_BG_ALPHA_MIN, RECENTS_RAM_BG_ALPHA_MAX)

    fun setRecentsRamBgAlpha(context: Context, service: XposedService?, pct: Int) =
        writeIntPref(context, service, KEY_RECENTS_RAM_BG_ALPHA, pct.coerceIn(RECENTS_RAM_BG_ALPHA_MIN, RECENTS_RAM_BG_ALPHA_MAX))

    fun getRecentsRamOffsetXDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_RECENTS_RAM_OFFSET_X_DP, RECENTS_RAM_OFFSET_DEFAULT)
            .coerceIn(RECENTS_RAM_OFFSET_X_MIN, RECENTS_RAM_OFFSET_X_MAX)

    fun setRecentsRamOffsetXDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_RECENTS_RAM_OFFSET_X_DP, dp.coerceIn(RECENTS_RAM_OFFSET_X_MIN, RECENTS_RAM_OFFSET_X_MAX))

    fun getRecentsRamOffsetYDp(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_RECENTS_RAM_OFFSET_Y_DP, RECENTS_RAM_OFFSET_DEFAULT)
            .coerceIn(RECENTS_RAM_OFFSET_Y_MIN, RECENTS_RAM_OFFSET_Y_MAX)

    fun setRecentsRamOffsetYDp(context: Context, service: XposedService?, dp: Int) =
        writeIntPref(context, service, KEY_RECENTS_RAM_OFFSET_Y_DP, dp.coerceIn(RECENTS_RAM_OFFSET_Y_MIN, RECENTS_RAM_OFFSET_Y_MAX))

    fun triggerFreestyleReset(context: Context, service: XposedService?) {
        val token = System.currentTimeMillis()
        getLocalMirrorPrefs(context).edit().putLong(KEY_FREESTYLE_RESET_TOKEN, token).apply()
        getRemotePrefs(service)?.edit()?.putLong(KEY_FREESTYLE_RESET_TOKEN, token)?.commit()
    }

    fun setFeatureEnabled(
        context: Context,
        service: XposedService?,
        featureId: String,
        enabled: Boolean,
    ) {
        val feature = FeatureRegistry.findById(featureId)
        if (enabled && feature != null && !isFeatureSupportedOnCurrentOs(feature)) return
        val key = featureEnabledKey(featureId)
        val remote = getRemotePrefs(service)
        val local = getLocalMirrorPrefs(context)
        val previous = when {
            remote != null && remote.contains(key) -> remote.getBoolean(key, false)
            else -> local.getBoolean(key, false)
        }
        local.edit().putBoolean(key, enabled).apply()
        remote?.edit()?.putBoolean(key, enabled)?.apply()
        if (featureId == FeatureRegistry.FEATURE_POWER_MENU_PLUS && !enabled) {
            val legacyKey = featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU)
            local.edit().putBoolean(legacyKey, false).apply()
            remote?.edit()?.putBoolean(legacyKey, false)?.apply()
        }
        if (previous != enabled) {
            if (!enabled) {
                clearPendingApplyFeatureIds(context, setOf(featureId))
            } else if (featureId !in LIVE_APPLY_FEATURE_IDS) {
                markFeaturePendingApply(context, featureId)
            }
        }
        if (featureId == FeatureRegistry.FEATURE_TOUCHDOT_CUSTOM_POINTER) {
            TouchDotStorage.sendReloadBroadcast(context)
        }
    }

    private fun currentBootCount(context: Context): Int = runCatching {
        android.provider.Settings.Global.getInt(
            context.contentResolver,
            android.provider.Settings.Global.BOOT_COUNT,
            -1,
        )
    }.getOrDefault(-1)

    private fun purgeLegacyPendingApplyFromMirror(context: Context) {
        val mirror = getLocalMirrorPrefs(context)
        if (mirror.contains(KEY_PENDING_APPLY_FEATURE_IDS) || mirror.contains(KEY_PENDING_APPLY_BOOT_COUNT)) {
            mirror.edit()
                .remove(KEY_PENDING_APPLY_FEATURE_IDS)
                .remove(KEY_PENDING_APPLY_BOOT_COUNT)
                .apply()
        }
    }

    fun getPendingApplyFeatureIds(context: Context): Set<String> {
        purgeLegacyPendingApplyFromMirror(context)
        val prefs = getUiPrefs(context)
        val storedBoot = prefs.getInt(KEY_PENDING_APPLY_BOOT_COUNT, -1)
        val boot = currentBootCount(context)
        if (boot >= 0 && storedBoot >= 0 && storedBoot != boot) {
            prefs.edit()
                .remove(KEY_PENDING_APPLY_FEATURE_IDS)
                .remove(KEY_PENDING_APPLY_BOOT_COUNT)
                .apply()
            return emptySet()
        }
        val raw = prefs.getStringSet(KEY_PENDING_APPLY_FEATURE_IDS, emptySet())?.toSet() ?: emptySet()
        val valid = raw.filter { FeatureRegistry.findById(it) != null }.toSet()
        if (valid.size != raw.size) {
            prefs.edit().putStringSet(KEY_PENDING_APPLY_FEATURE_IDS, valid).apply()
        }
        return valid
    }

    fun markFeaturePendingApply(context: Context, featureId: String) {
        purgeLegacyPendingApplyFromMirror(context)
        val prefs = getUiPrefs(context)
        val boot = currentBootCount(context)
        val storedBoot = prefs.getInt(KEY_PENDING_APPLY_BOOT_COUNT, -1)
        val base = if (boot >= 0 && storedBoot >= 0 && storedBoot != boot) {
            emptySet()
        } else {
            prefs.getStringSet(KEY_PENDING_APPLY_FEATURE_IDS, emptySet())?.toSet() ?: emptySet()
        }
        prefs.edit()
            .putStringSet(KEY_PENDING_APPLY_FEATURE_IDS, base + featureId)
            .putInt(KEY_PENDING_APPLY_BOOT_COUNT, boot)
            .apply()
    }

    fun clearPendingApplyFeatureIds(context: Context, featureIds: Set<String>) {
        purgeLegacyPendingApplyFromMirror(context)
        if (featureIds.isEmpty()) return
        val prefs = getUiPrefs(context)
        val remaining = (prefs.getStringSet(KEY_PENDING_APPLY_FEATURE_IDS, emptySet())?.toSet() ?: emptySet()) - featureIds
        val editor = prefs.edit().putStringSet(KEY_PENDING_APPLY_FEATURE_IDS, remaining)
        if (remaining.isEmpty()) editor.remove(KEY_PENDING_APPLY_BOOT_COUNT)
        editor.apply()
    }

    fun clearAllPendingApplyFeatureIds(context: Context) {
        purgeLegacyPendingApplyFromMirror(context)
        getUiPrefs(context).edit()
            .remove(KEY_PENDING_APPLY_FEATURE_IDS)
            .remove(KEY_PENDING_APPLY_BOOT_COUNT)
            .apply()
    }

    fun loadFeatureStates(
        context: Context,
        service: XposedService?,
    ): List<FeatureRuntimeState> {
        val remotePrefs = getRemotePrefs(service)
        val localPrefs = getLocalMirrorPrefs(context)

        return FeatureRegistry.features.map { feature ->
            val ready = isFeatureHookReady(service, feature)
            val osSupported = isFeatureSupportedOnCurrentOs(feature)
            val key = featureEnabledKey(feature.id)
            val savedEnabled = readFeatureSavedEnabled(
                feature.id,
                feature.defaultEnabled,
                key,
                remotePrefs,
                localPrefs,
            )
            FeatureRuntimeState(
                feature = feature,
                isHookConfirmed = ready,
                isEnabled = ready && savedEnabled && osSupported,
                unavailableReason = when {
                    feature.requiresOriginOs6Plus && Build.VERSION.SDK_INT < 36 ->
                        FeatureUnavailableReason.ORIGIN_OS6_PLUS
                    feature.unsupportedOnOriginOs7Plus && Build.VERSION.SDK_INT >= 37 ->
                        FeatureUnavailableReason.ORIGIN_OS7_NATIVE
                    else -> null
                },
            )
        }
    }

    fun readFeatureSavedEnabled(
        featureId: String,
        defaultEnabled: Boolean,
        key: String,
        remotePrefs: SharedPreferences?,
        localPrefs: SharedPreferences,
    ): Boolean {
        val merged = when {
            remotePrefs != null && remotePrefs.contains(key) ->
                remotePrefs.getBoolean(key, defaultEnabled)
            else ->
                localPrefs.getBoolean(key, defaultEnabled)
        }
        if (merged || featureId != FeatureRegistry.FEATURE_POWER_MENU_PLUS) return merged
        val legacyKey = featureEnabledKey(FeatureRegistry.FEATURE_AOSP_POWER_MENU)
        return when {
            remotePrefs != null && remotePrefs.contains(legacyKey) ->
                remotePrefs.getBoolean(legacyKey, false)
            else ->
                localPrefs.getBoolean(legacyKey, false)
        }
    }
}
