package com.originhooks.app.fingerprinticon

/**
 * Configuration for Custom Lockscreen & AOD Fingerprint Icon (com.vivo.fingerprintui).
 */
data class FingerprintIconConfig(
    val presetId: Int = PRESET_CYBER_RING,
    val sizeDp: Int = DEFAULT_SIZE_DP,
    val lockscreenAlpha: Int = DEFAULT_LOCKSCREEN_ALPHA,
    val posOffsetXdp: Int = 0,
    val posOffsetYdp: Int = 0,
    val shapeMode: Int = SHAPE_ORIGINAL,
    val cropScale: Float = 1.0f,
    val cropOffsetX: Float = 0.0f,
    val cropOffsetY: Float = 0.0f,
    val rotationDeg: Int = 0,
    val flipHorizontal: Boolean = false,
    val removeBg: Boolean = false,
    val bgTolerance: Int = DEFAULT_BG_TOLERANCE,
    val bgExtraSeeds: String = "",
    val tintEnabled: Boolean = false,
    val accentColor: Int = DEFAULT_ACCENT_COLOR,
    val borderEnabled: Boolean = false,
    val borderWidthDp: Int = DEFAULT_BORDER_WIDTH_DP,
    val borderColor: Int = DEFAULT_BORDER_COLOR,
    val glowEnabled: Boolean = false,
    val glowIntensity: Int = DEFAULT_GLOW_INTENSITY,
    val glowColor: Int = DEFAULT_GLOW_COLOR,
    val backdropEnabled: Boolean = false,
    val backdropAlpha: Int = DEFAULT_BACKDROP_ALPHA,
    val suppressEntranceAnim: Boolean = true,
    val aodMode: Int = AOD_DIMMED_COLOR,
    val aodAlpha: Int = DEFAULT_AOD_ALPHA,
    val aodTintEnabled: Boolean = false,
    val aodTintColor: Int = DEFAULT_AOD_TINT_COLOR,
    val applyBiometricPrompt: Boolean = true,
    val isGif: Boolean = false,
    val gifDelayMs: Int = DEFAULT_GIF_DELAY_MS,
    val updateToken: Long = 0L,
) {
    val isCustomMedia: Boolean get() = presetId == PRESET_CUSTOM

    companion object {
        const val PRESET_CUSTOM = 0
        const val PRESET_CYBER_RING = 1
        const val PRESET_BIOMETRIC_CORE = 2
        const val PRESET_ENERGY_ORB = 3
        const val PRESET_STAR_HALO = 4
        const val PRESET_HEART_GLOW = 5
        const val PRESET_HEX_SHIELD = 6

        const val SHAPE_ORIGINAL = 0
        const val SHAPE_CIRCLE = 1
        const val SHAPE_SQUIRCLE = 2
        const val SHAPE_HEXAGON = 3
        const val SHAPE_DIAMOND = 4

        const val AOD_SAME = 0
        const val AOD_DIMMED_COLOR = 1
        const val AOD_GRAYSCALE = 2
        const val AOD_STOCK = 3

        const val DEFAULT_SIZE_DP = 64
        const val MIN_SIZE_DP = 32
        const val MAX_SIZE_DP = 110

        const val DEFAULT_LOCKSCREEN_ALPHA = 100
        const val DEFAULT_AOD_ALPHA = 65
        const val DEFAULT_BG_TOLERANCE = 35
        const val DEFAULT_BORDER_WIDTH_DP = 2
        const val DEFAULT_GLOW_INTENSITY = 65
        const val DEFAULT_BACKDROP_ALPHA = 45
        const val DEFAULT_GIF_DELAY_MS = 100

        const val DEFAULT_ACCENT_COLOR = 0xFF00E5FF.toInt()
        const val DEFAULT_BORDER_COLOR = 0xFFFFFFFF.toInt()
        const val DEFAULT_GLOW_COLOR = 0xFF00E5FF.toInt()
        const val DEFAULT_AOD_TINT_COLOR = 0xFFFFFFFF.toInt()

        const val MAX_GIF_FRAMES = 24
        const val MAX_MEDIA_BYTES = 8 * 1024 * 1024
        const val MAX_BASE64_FALLBACK_BYTES = 256 * 1024

        val COLOR_PRESETS: IntArray = intArrayOf(
            0xFF00E5FF.toInt(), // Cyan
            0xFF3482FF.toInt(), // Electric Blue
            0xFFA855F7.toInt(), // Violet
            0xFFFF4081.toInt(), // Hot Pink
            0xFFFF3B30.toInt(), // Crimson
            0xFFFF6D00.toInt(), // Orange
            0xFFFFD54F.toInt(), // Gold
            0xFF00E676.toInt(), // Neon Green
            0xFF10B981.toInt(), // Emerald
            0xFFFFFFFF.toInt(), // White
            0xFFB0BEC5.toInt(), // Silver
            0xFF1E293B.toInt(), // Obsidian
        )

        const val MEDIA_FILE_NAME = "fp_icon_media.bin"

        const val KEY_PREFIX = "fp_icon_"
        const val KEY_PRESET_ID = "fp_icon_preset_id"
        const val KEY_SIZE_DP = "fp_icon_size_dp"
        const val KEY_LOCKSCREEN_ALPHA = "fp_icon_ls_alpha"
        const val KEY_POS_OFFSET_X_DP = "fp_icon_pos_x_dp"
        const val KEY_POS_OFFSET_Y_DP = "fp_icon_pos_y_dp"
        const val KEY_SHAPE_MODE = "fp_icon_shape_mode"
        const val KEY_CROP_SCALE = "fp_icon_crop_scale"
        const val KEY_CROP_OFFSET_X = "fp_icon_crop_offset_x"
        const val KEY_CROP_OFFSET_Y = "fp_icon_crop_offset_y"
        const val KEY_ROTATION_DEG = "fp_icon_rotation_deg"
        const val KEY_FLIP_HORIZONTAL = "fp_icon_flip_h"
        const val KEY_REMOVE_BG = "fp_icon_remove_bg"
        const val KEY_BG_TOLERANCE = "fp_icon_bg_tolerance"
        const val KEY_BG_EXTRA_SEEDS = "fp_icon_bg_extra_seeds"
        const val KEY_TINT_ENABLED = "fp_icon_tint_enabled"
        const val KEY_ACCENT_COLOR = "fp_icon_accent_color"
        const val KEY_BORDER_ENABLED = "fp_icon_border_enabled"
        const val KEY_BORDER_WIDTH_DP = "fp_icon_border_width_dp"
        const val KEY_BORDER_COLOR = "fp_icon_border_color"
        const val KEY_GLOW_ENABLED = "fp_icon_glow_enabled"
        const val KEY_GLOW_INTENSITY = "fp_icon_glow_intensity"
        const val KEY_GLOW_COLOR = "fp_icon_glow_color"
        const val KEY_BACKDROP_ENABLED = "fp_icon_backdrop_enabled"
        const val KEY_BACKDROP_ALPHA = "fp_icon_backdrop_alpha"
        const val KEY_SUPPRESS_ENTRANCE = "fp_icon_suppress_entrance"
        const val KEY_AOD_MODE = "fp_icon_aod_mode"
        const val KEY_AOD_ALPHA = "fp_icon_aod_alpha"
        const val KEY_AOD_TINT_ENABLED = "fp_icon_aod_tint_enabled"
        const val KEY_AOD_TINT_COLOR = "fp_icon_aod_tint_color"
        const val KEY_APPLY_BIOMETRIC_PROMPT = "fp_icon_apply_biometric_prompt"
        const val KEY_IS_GIF = "fp_icon_is_gif"
        const val KEY_GIF_DELAY_MS = "fp_icon_gif_delay_ms"
        const val KEY_UPDATE_TOKEN = "fp_icon_update_token"
        const val KEY_MEDIA_BASE64 = "fp_icon_media_base64"
    }
}
