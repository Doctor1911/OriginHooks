package com.originhooks.app.xposed.handlers.clocktemplates

import java.util.Locale

/**
 * Localized labels for the injected "More" Lockscreen Clock Templates tab inside OriginOS
 * Lockscreen Editor (`com.bbk.theme` / `com.vivo.systemuiplugin`), supporting Vietnamese,
 * Russian, Chinese, and English.
 */
internal object ClockStrings {
    private fun lang(): String = Locale.getDefault().language.lowercase(Locale.ROOT)

    private fun pick(en: String, vi: String, ru: String, zh: String): String = when (lang()) {
        "vi" -> vi
        "ru" -> ru
        "zh" -> zh
        else -> en
    }

    @JvmStatic fun tabTitle(): String = pick("More", "Thêm", "Больше", "更多")

    @JvmStatic fun subTabLabels(): Array<String> = arrayOf(
        pick("All", "Tất cả", "Все", "全部"),
        pick("Bubbles", "Bong bóng", "Пузыри", "气泡"),
        pick("Glass", "Kính", "Стекло", "玻璃"),
        pick("Tune", "Tùy chỉnh", "Настройки", "调节"),
    )

    @JvmStatic fun tplName(id: Int): String = when (id) {
        0 -> pick("Stock", "Mặc định", "Сток", "默认")
        1 -> pick("Zephyr", "Kẹo dẻo", "Зефир", "棉花糖")
        2 -> pick("Balloons", "Bong bóng", "Шарики", "气球")
        3 -> pick("Mosaic", "Khảm màu", "Мозаика", "马赛克")
        4 -> pick("Stretch", "Kéo giãn", "Тянучка", "拉伸")
        5 -> pick("Cascade", "Thác đổ", "Каскад", "层叠")
        6 -> pick("Overlap", "Xếp lớp", "Наложение", "交叠")
        7 -> pick("Wave", "Sóng lượn", "Волна", "波浪")
        8 -> pick("Lens", "Thấu kính", "Линза", "透镜")
        else -> pick("Stock", "Mặc định", "Сток", "默认")
    }

    @JvmStatic fun monetModeName(id: Int): String = when (id) {
        0 -> pick("Auto", "Tự động", "Авто", "自动")
        1 -> pick("Vivid", "Rực rỡ", "Ярче", "鲜艳")
        2 -> pick("Pastel", "Nhẹ nhàng", "Пастель", "柔和")
        3 -> pick("Contrast", "Tương phản", "Контраст", "高对比")
        else -> pick("Auto", "Tự động", "Авто", "自动")
    }

    @JvmStatic fun glassTintName(id: Int): String = when (id) {
        0 -> pick("Ice", "Băng", "Лёд", "冰透")
        1 -> pick("Clear", "Trong", "Чистый", "纯净")
        2 -> "Monet"
        3 -> pick("Warm", "Ấm", "Тёплый", "暖色")
        else -> pick("Ice", "Băng", "Лёд", "冰透")
    }

    @JvmStatic fun glassModeName(id: Int): String = when (id) {
        0 -> pick("Glass", "Kính", "Стекло", "玻璃")
        1 -> pick("Color", "Màu", "Цвет", "纯色")
        else -> pick("Glass", "Kính", "Стекло", "玻璃")
    }

    @JvmStatic fun glassFontName(id: Int): String = when (id) {
        0 -> pick("Auto", "Tự động", "Авто", "自动")
        1 -> "Playfair"
        2 -> "Fraunces"
        3 -> "Cormorant"
        4 -> "Bodoni"
        5 -> "DM Serif"
        6 -> "Cinzel"
        7 -> "Italiana"
        8 -> "Prata"
        9 -> "Fredoka"
        else -> pick("Auto", "Tự động", "Авто", "自动")
    }

    @JvmStatic fun modeLabel(): String = pick("Mode:", "Kiểu:", "Режим:", "模式:")
    @JvmStatic fun fontLabel(): String = pick("Font", "Phông chữ", "Шрифт", "字体")
    @JvmStatic fun tintLabel(): String = pick("Tint:", "Tông:", "Оттенок:", "色调:")
    @JvmStatic fun scaleLabel(): String = pick("Size", "Cỡ chữ", "Размер", "大小")
    @JvmStatic fun stretchYLabel(): String = pick("Height Y", "Cao Y", "Высота Y", "高度 Y")
    @JvmStatic fun stretchXLabel(): String = pick("Width X", "Rộng X", "Ширина X", "宽度 X")
    @JvmStatic fun spacingLabel(): String = pick("Spacing", "Khoảng cách", "Интервал", "间距")
    @JvmStatic fun offsetYLabel(): String = pick("Offset Y", "Dịch Y", "Сдвиг Y", "垂直偏移")
    @JvmStatic fun glassStrengthLabel(): String = pick("Glass density", "Độ dày kính", "Плотность стекла", "玻璃浓度")
    @JvmStatic fun glassBlurLabel(): String = pick("Glass blur", "Độ mờ kính", "Размытие стекла", "玻璃模糊")
    @JvmStatic fun outlineLabel(): String = pick("Outline", "Viền chữ", "Обводка", "描边")
    @JvmStatic fun applyHint(): String = pick(
        "Saved when tapping Apply",
        "Sẽ lưu khi bấm Áp dụng",
        "Сохранится по кнопке «Применить»",
        "点击「应用」后保存",
    )
    @JvmStatic fun resetLabel(): String = pick("Reset", "Đặt lại", "Сброс", "重置")
}
