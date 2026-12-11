package com.originhooks.app.touchdot

/**
 * Unified, de-duplicated configuration for Feature #2 (TouchDot).
 */
data class TouchDotConfig(
    val presetId: Int = PRESET_NEON,
    val sizeDp: Int = DEFAULT_SIZE_DP,
    val alpha: Int = DEFAULT_ALPHA,
    val circleCrop: Boolean = false,
    val replaceAllSpots: Boolean = true,
    val tintEnabled: Boolean = false,
    val dotColor: Int = DEFAULT_DOT_COLOR,
    val cropScale: Float = 1.0f,
    val cropOffsetX: Float = 0.0f,
    val cropOffsetY: Float = 0.0f,
    val removeBg: Boolean = false,
    val bgTolerance: Int = DEFAULT_BG_TOLERANCE,
    val bgExtraSeeds: String = "",
    val isGif: Boolean = false,
    val gifDelayMs: Int = DEFAULT_GIF_DELAY_MS,
    val updateToken: Long = 0L,
) {
    val isCustomMedia: Boolean get() = presetId == PRESET_CUSTOM

    companion object {
        const val PRESET_CUSTOM = 0
        const val PRESET_NEON = 1
        const val PRESET_ORB = 2
        const val PRESET_STAR = 3
        const val PRESET_HEART = 4
        const val PRESET_CROSSHAIR = 5

        const val DEFAULT_SIZE_DP = 40
        const val DEFAULT_ALPHA = 100
        const val DEFAULT_BG_TOLERANCE = 35
        const val DEFAULT_GIF_DELAY_MS = 100
        const val DEFAULT_DOT_COLOR = 0xFF00E5FF.toInt()
        const val MAX_GIF_FRAMES = 24
        const val MAX_MEDIA_BYTES = 8 * 1024 * 1024
        const val MAX_BASE64_FALLBACK_BYTES = 256 * 1024

        val COLOR_PRESETS: IntArray = intArrayOf(
            0xFF00E5FF.toInt(), // Cyan
            0xFF3482FF.toInt(), // Miuix Blue
            0xFFA855F7.toInt(), // Purple
            0xFFFF4081.toInt(), // Pink
            0xFFFF6D00.toInt(), // Orange
            0xFFFFD54F.toInt(), // Gold
            0xFF00E676.toInt(), // Mint Green
            0xFFFFFFFF.toInt(), // White
        )

        const val MEDIA_FILE_NAME = "touchdot_media.bin"

        // SharedPreferences keys (stored in hook_prefs so system_server reads via XSharedPreferences)
        const val KEY_PRESET_ID = "td_preset_id"
        const val KEY_SIZE_DP = "td_size_dp"
        const val KEY_ALPHA = "td_alpha"
        const val KEY_CIRCLE_CROP = "td_circle_crop"
        const val KEY_REPLACE_ALL = "td_replace_all_spots"
        const val KEY_TINT_ENABLED = "td_tint_enabled"
        const val KEY_DOT_COLOR = "td_dot_color"
        const val KEY_CROP_SCALE = "td_crop_scale"
        const val KEY_CROP_OFFSET_X = "td_crop_offset_x"
        const val KEY_CROP_OFFSET_Y = "td_crop_offset_y"
        const val KEY_REMOVE_BG = "td_remove_bg"
        const val KEY_BG_TOLERANCE = "td_bg_tolerance"
        const val KEY_BG_EXTRA_SEEDS = "td_bg_extra_seeds"
        const val KEY_IS_GIF = "td_is_gif"
        const val KEY_GIF_DELAY_MS = "td_gif_delay_ms"
        const val KEY_UPDATE_TOKEN = "td_update_token"
        const val KEY_MEDIA_BASE64 = "td_media_base64"
    }
}
