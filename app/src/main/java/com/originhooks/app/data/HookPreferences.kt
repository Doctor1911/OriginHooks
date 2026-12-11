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

object HookPreferences {
    const val REMOTE_PREFS_NAME = "originhooks_prefs"
    const val KEY_SMARTSHOT_AUTO_ENABLE_ON_BOOT = "smartshot_auto_enable_on_boot"
    const val KEY_OTA_BLOCK_SPACE_NOTIF = "ota_block_space_notif"
    const val KEY_OTA_BLOCK_DEVICE_NOTIF = "ota_block_device_notif"
    const val KEY_FORCE_STOP_REQUEST = "force_stop_request"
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
    const val KEY_FCM_ALLOW_LIST = "fcm_allow_list"
    const val KEY_FCM_VIVO_BYPASS = "fcm_vivo_bypass"
    const val KEY_FCM_UNFREEZE = "fcm_unfreeze"
    const val KEY_FCM_KEEP_NOTIF = "fcm_keep_notif"
    const val KEY_FCM_ALLOW_FORCE_STOP_WAKE = "fcm_allow_force_stop_wake"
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
    const val KEY_DISABLE_SECURE_BLOCK_DETECT = "disable_secure_block_detect"
    const val KEY_SILENT_REBOOT_BLOCK_INACTIVITY = "silent_reboot_block_inactivity"
    const val KEY_MULTI_FREEFORM_LIMIT = "multi_freeform_limit"
    const val KEY_MULTI_FREEFORM_PAD_BOUNDS = "multi_freeform_pad_bounds"
    const val KEY_BLUR_ISLAND_UNIFY = "blur_island_unify"
    const val KEY_BLUR_RADIUS_SCALE = "blur_radius_scale"
    const val KEY_BLUR_ALPHA_SCALE = "blur_alpha_scale"
    const val KEY_BLUR_PER_SCENE = "blur_per_scene"
    const val KEY_PRIVACY_ACTION_REQUEST = "privacy_action_request"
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

    fun featureEnabledKey(featureId: String): String = "feature_$featureId"

    fun getLocalMirrorPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(LOCAL_MIRROR_PREFS_NAME, Context.MODE_PRIVATE)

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

    fun isFcmGmsFix(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_FCM_GMS_FIX, true)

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

    fun blurSceneRadiusKey(suffix: String): String = "blur_radius_scale_$suffix"

    fun blurSceneAlphaKey(suffix: String): String = "blur_alpha_scale_$suffix"

    fun isBlurIslandUnify(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BLUR_ISLAND_UNIFY, true)

    fun setBlurIslandUnify(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BLUR_ISLAND_UNIFY, enabled)

    fun getBlurRadiusScale(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BLUR_RADIUS_SCALE, 100).coerceIn(0, 200)

    fun setBlurRadiusScale(context: Context, service: XposedService?, scale: Int) =
        writeIntPref(context, service, KEY_BLUR_RADIUS_SCALE, scale.coerceIn(0, 200))

    fun getBlurAlphaScale(context: Context, service: XposedService?): Int =
        readIntPref(context, service, KEY_BLUR_ALPHA_SCALE, 100).coerceIn(0, 200)

    fun setBlurAlphaScale(context: Context, service: XposedService?, scale: Int) =
        writeIntPref(context, service, KEY_BLUR_ALPHA_SCALE, scale.coerceIn(0, 200))

    fun isBlurPerScene(context: Context, service: XposedService?): Boolean =
        readBoolPref(context, service, KEY_BLUR_PER_SCENE, false)

    fun setBlurPerScene(context: Context, service: XposedService?, enabled: Boolean) =
        writeBoolPref(context, service, KEY_BLUR_PER_SCENE, enabled)

    fun getBlurSceneRadius(context: Context, service: XposedService?, suffix: String, default: Int = 100): Int =
        readIntPref(context, service, blurSceneRadiusKey(suffix), default).coerceIn(0, 200)

    fun setBlurSceneRadius(context: Context, service: XposedService?, suffix: String, scale: Int) =
        writeIntPref(context, service, blurSceneRadiusKey(suffix), scale.coerceIn(0, 200))

    fun getBlurSceneAlpha(context: Context, service: XposedService?, suffix: String, default: Int = 100): Int =
        readIntPref(context, service, blurSceneAlphaKey(suffix), default).coerceIn(0, 200)

    fun setBlurSceneAlpha(context: Context, service: XposedService?, suffix: String, scale: Int) =
        writeIntPref(context, service, blurSceneAlphaKey(suffix), scale.coerceIn(0, 200))

    fun requestPrivacyAction(service: XposedService?, groupId: String, disable: Boolean): Boolean {
        val remote = getRemotePrefs(service)
        if (!isSystemScopeGranted(service) || remote == null) return false
        val token = "$groupId|${if (disable) 1 else 0}|${System.currentTimeMillis()}"
        return runCatching {
            remote.edit().putString(KEY_PRIVACY_ACTION_REQUEST, token).commit()
        }.getOrDefault(false)
    }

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
        )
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
