package com.originhooks.app.model

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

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

data class AppUiSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val useMonet: Boolean = true,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val uiScalePercent: Int = 100,
    val autoCheckUpdate: Boolean = true,
)
