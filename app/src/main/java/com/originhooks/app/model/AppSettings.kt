package com.originhooks.app.model

enum class AppUiStyle(val key: String) {
    MIUIX("miuix"),
    MATERIAL("material");

    companion object {
        fun fromKey(key: String?): AppUiStyle =
            entries.firstOrNull { it.key == key } ?: MIUIX
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class ThemePaletteStyleOption(val key: String) {
    TONAL_SPOT("tonal_spot"),
    NEUTRAL("neutral"),
    VIBRANT("vibrant"),
    EXPRESSIVE("expressive"),
    RAINBOW("rainbow"),
    FRUIT_SALAD("fruit_salad"),
    MONOCHROME("monochrome"),
    FIDELITY("fidelity"),
    CONTENT("content"),
    CMF("cmf");

    companion object {
        fun fromKey(key: String?): ThemePaletteStyleOption =
            entries.firstOrNull { it.key == key } ?: TONAL_SPOT
    }
}

enum class ThemeColorSpecOption(val key: String) {
    SPEC_2025("spec_2025"),
    SPEC_2021("spec_2021");

    companion object {
        fun fromKey(key: String?): ThemeColorSpecOption =
            entries.firstOrNull { it.key == key } ?: SPEC_2021
    }
}

enum class DynamicVideoEngine(val key: String) {
    AUTO_EXOPLAYER("auto_exoplayer"),
    NATIVE_LOW_POWER("native_low_power");

    companion object {
        fun fromKey(key: String?): DynamicVideoEngine =
            entries.firstOrNull { it.key == key } ?: AUTO_EXOPLAYER
    }
}

enum class HeroMascotStyle(val key: String) {
    ELLEN_CHIBI("ellen_chibi");

    companion object {
        fun fromKey(key: String?): HeroMascotStyle = ELLEN_CHIBI
    }
}

data class HomeCardSticker(
    val id: String,
    val fileName: String,
    val xPercent: Float = 0.72f,
    val yPercent: Float = 0.50f,
    val scale: Float = 1.0f,
    val rotation: Float = 0f,
    val alpha: Float = 1.0f,
    val originalFileName: String = "",
    val bgRemoved: Boolean = false,
    val bgTolerance: Int = 38,
    val bgExtraSeeds: String = "",
)

enum class AppLanguage(val key: String) {
    SYSTEM("system"),
    VI("vi"),
    EN("en"),
    ZH("zh"),
    ZH_TW("zh_tw"),
    RU("ru"),
    UK("uk"),
    ID("id"),
    TH("th"),
    ES("es"),
    PT("pt"),
    JA("ja"),
    KO("ko");

    companion object {
        fun fromKey(key: String?): AppLanguage =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class UpdateChannel(val key: String) {
    STABLE("stable"),
    NIGHTLY("nightly");

    companion object {
        fun fromKey(key: String?): UpdateChannel =
            entries.firstOrNull { it.key == key } ?: STABLE
    }
}

data class AppUiSettings(
    val uiStyle: AppUiStyle = AppUiStyle.MIUIX,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useMonet: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val uiScalePercent: Int = 100,
    val autoCheckUpdate: Boolean = true,
    val updateChannel: UpdateChannel = UpdateChannel.STABLE,
    val useGhProxy: Boolean = false,
    // Theme Studio — Colors & Palette
    val keyColorHex: String = "",
    val customTextColorHex: String = "",
    val pureBlack: Boolean = false,
    val paletteStyle: ThemePaletteStyleOption = ThemePaletteStyleOption.TONAL_SPOT,
    val colorSpec: ThemeColorSpecOption = ThemeColorSpecOption.SPEC_2021,
    val extractColorFromBg: Boolean = false,
    // Theme Studio — Wallpaper & Dynamic Background
    val bgImagePath: String = "",
    val dynamicBgPath: String = "",
    val dynamicBgMuted: Boolean = true,
    val dynamicBgSpeedPercent: Int = 100,
    val videoEngine: DynamicVideoEngine = DynamicVideoEngine.AUTO_EXOPLAYER,
    val bgBlurPercent: Int = 0,
    val bgScrimPercent: Int = 0,
    val bgFocusX: Float = 0f,
    val bgFocusY: Float = 0f,
    val bgZoomPercent: Int = 100,
    val cardAlphaPercent: Int = 82,
    val bgUpdatedAt: Long = 0L,
    // Theme Studio — Home Hero Card & Stickers
    val heroBannerPath: String = "",
    val heroDynamicPath: String = "",
    val heroScrimPercent: Int = -25,
    val heroFocusX: Float = 0f,
    val heroFocusY: Float = 0f,
    val heroZoomPercent: Int = 100,
    val customHomeTitle: String = "",
    val hideHomeSubtitle: Boolean = false,
    val hideHomeDecor: Boolean = false,
    val showHeroMascot: Boolean = true,
    val heroMascotStyle: HeroMascotStyle = HeroMascotStyle.ELLEN_CHIBI,
    val heroMascotSizePct: Int = 100,
    val heroMascotFlingSensitivityPct: Int = 100,
    val homeStickers: List<HomeCardSticker> = emptyList(),
    // Theme Studio — Navigation & Layout
    val floatingBottomBar: Boolean = false,
    val showNewFixBadges: Boolean = true,
    val featuresGridLayout: Boolean = false,
) {
    val hasGlobalBackground: Boolean
        get() = dynamicBgPath.isNotBlank() || bgImagePath.isNotBlank()

    val hasHeroBackground: Boolean
        get() = heroDynamicPath.isNotBlank() || heroBannerPath.isNotBlank()
}
