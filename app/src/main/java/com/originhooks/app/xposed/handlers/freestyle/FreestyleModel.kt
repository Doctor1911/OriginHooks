package com.originhooks.app.xposed.handlers.freestyle

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import java.util.Locale

internal data class FsSize(val w: Int, val h: Int) {
    override fun toString(): String = "${w}x$h"

    companion object {
        val S1x1 = FsSize(1, 1)
        val S1x2 = FsSize(1, 2)
        val S2x1 = FsSize(2, 1)
        val S2x2 = FsSize(2, 2)
        val S3x1 = FsSize(3, 1)
        val S4x1 = FsSize(4, 1)
        val S4x2 = FsSize(4, 2)
        val S4x4 = FsSize(4, 4)

        fun parse(raw: String): FsSize? {
            val parts = raw.split('x')
            if (parts.size != 2) return null
            val w = parts[0].toIntOrNull() ?: return null
            val h = parts[1].toIntOrNull() ?: return null
            if (w !in 1..4 || h !in 1..4) return null
            return FsSize(w, h)
        }
    }
}

internal enum class FsKind(val defaultSize: FsSize, val allowedSizes: List<FsSize>) {
    TILE(FsSize.S1x1, listOf(FsSize.S1x1, FsSize.S2x1, FsSize.S2x2)),
    CONNECT(FsSize.S2x2, listOf(FsSize.S2x2)),
    MEDIA(FsSize.S2x2, listOf(FsSize.S2x2, FsSize.S4x1, FsSize.S4x2, FsSize.S4x4)),
    SLIDER(FsSize.S1x2, listOf(FsSize.S1x2)),
    RINGER(FsSize.S2x1, listOf(FsSize.S2x1)),
    FOCUS(FsSize.S2x1, listOf(FsSize.S1x1, FsSize.S2x1)),
    IOT(FsSize.S4x1, listOf(FsSize.S1x1, FsSize.S2x1, FsSize.S2x2, FsSize.S3x1, FsSize.S4x1, FsSize.S4x2)),
    OTHER(FsSize.S1x1, listOf(FsSize.S1x1)),
}

internal data class FsCell(
    val col: Int,
    val row: Int,
    val size: FsSize,
)

internal object FsGrid {
    const val COLS = 4

    fun pack(items: List<Pair<String, FsSize>>, cols: Int = COLS): Pair<Map<String, FsCell>, Int> {
        val grid = ArrayList<BooleanArray>()
        val result = LinkedHashMap<String, FsCell>(items.size)

        fun ensureRow(r: Int) {
            while (grid.size <= r) grid.add(BooleanArray(cols))
        }

        fun fits(col: Int, row: Int, w: Int, h: Int): Boolean {
            if (col + w > cols) return false
            for (dr in 0 until h) {
                val rr = row + dr
                if (rr >= grid.size) continue
                val rowArr = grid[rr]
                for (dc in 0 until w) {
                    if (rowArr[col + dc]) return false
                }
            }
            return true
        }

        fun occupy(col: Int, row: Int, w: Int, h: Int) {
            ensureRow(row + h - 1)
            for (dr in 0 until h) {
                val rowArr = grid[row + dr]
                for (dc in 0 until w) {
                    rowArr[col + dc] = true
                }
            }
        }

        for ((spec, rawSize) in items) {
            val w = rawSize.w.coerceIn(1, cols)
            val h = rawSize.h.coerceIn(1, 4)
            var placed = false
            var row = 0
            while (!placed) {
                var col = 0
                while (col <= cols - w) {
                    if (fits(col, row, w, h)) {
                        occupy(col, row, w, h)
                        result[spec] = FsCell(col, row, FsSize(w, h))
                        placed = true
                        break
                    }
                    col++
                }
                row++
            }
        }
        return result to grid.size
    }
}

internal data class FsLayout(
    val order: MutableList<String> = mutableListOf(),
    val sizes: MutableMap<String, FsSize> = mutableMapOf(),
    val hidden: MutableSet<String> = mutableSetOf(),
) {
    fun encode(): String {
        val sb = StringBuilder(PREFIX)
        for (spec in order) {
            if (spec.isEmpty()) continue
            val size = sizes[spec] ?: continue
            sb.append(';').append(spec).append('=').append(size.toString())
        }
        if (hidden.isNotEmpty()) {
            sb.append(";H:").append(hidden.joinToString(","))
        }
        return sb.toString()
    }

    companion object {
        private const val PREFIX = "fs1"

        fun decode(raw: String?): FsLayout? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(';')
            if (parts.firstOrNull() != PREFIX) return null
            val layout = FsLayout()
            for (i in 1 until parts.size) {
                val token = parts[i]
                if (token.isEmpty()) continue
                if (token.startsWith("H:")) {
                    val hiddenStr = token.removePrefix("H:")
                    if (hiddenStr.isNotEmpty()) {
                        hiddenStr.split(',').forEach { spec ->
                            if (spec.isNotEmpty()) layout.hidden.add(spec)
                        }
                    }
                    continue
                }
                val eq = token.lastIndexOf('=')
                if (eq <= 0) continue
                val spec = token.substring(0, eq)
                val size = FsSize.parse(token.substring(eq + 1)) ?: continue
                if (!layout.order.contains(spec)) {
                    layout.order.add(spec)
                }
                layout.sizes[spec] = size
            }
            return if (layout.order.isEmpty() && layout.hidden.isEmpty()) null else layout
        }
    }
}

internal object FsText {
    private val lang: String get() = Locale.getDefault().language.lowercase(Locale.ROOT)
    private val isVi: Boolean get() = lang == "vi"
    private val isRu: Boolean get() = lang == "ru"
    private val isZh: Boolean get() = lang == "zh"

    val done: String
        get() = when {
            isVi -> "Xong"
            isRu -> "Готово"
            isZh -> "完成"
            else -> "Done"
        }

    val reset: String
        get() = when {
            isVi -> "Đặt lại"
            isRu -> "Сброс"
            isZh -> "重置"
            else -> "Reset"
        }

    val addControl: String
        get() = when {
            isVi -> "Thêm điều khiển"
            isRu -> "Добавить элемент"
            isZh -> "添加控制"
            else -> "Add a Control"
        }

    val search: String
        get() = when {
            isVi -> "Tìm điều khiển"
            isRu -> "Поиск элементов"
            isZh -> "搜索控制"
            else -> "Search Controls"
        }

    val vivoEditor: String
        get() = when {
            isVi -> "Trình sửa mặc định của Vivo"
            isRu -> "Стандартный редактор vivo"
            isZh -> "系统原生编辑"
            else -> "Open Vivo Editor"
        }

    val sectionApps: String
        get() = when {
            isVi -> "Ứng dụng"
            isRu -> "Приложения"
            isZh -> "应用"
            else -> "Apps"
        }

    val nothingToAdd: String
        get() = when {
            isVi -> "Không còn điều khiển nào để thêm"
            isRu -> "Нет доступных элементов"
            isZh -> "没有可添加的控制"
            else -> "No more controls to add"
        }

    val nothingFound: String
        get() = when {
            isVi -> "Không tìm thấy kết quả"
            isRu -> "Ничего не найдено"
            isZh -> "未找到匹配项"
            else -> "No matching controls"
        }

    val notPlaying: String
        get() = when {
            isVi -> "Không phát"
            isRu -> "Не воспроизводится"
            isZh -> "未播放"
            else -> "Not Playing"
        }

    private val PCT_BATTERY_REGEX = Regex("^(\\d{1,3}(?:[.,]\\d+)?%)[\\s\\u00A0]*battery\\.?$", RegexOption.IGNORE_CASE)
    private val BATTERY_PCT_REGEX = Regex("^battery[\\s\\u00A0]*(\\d{1,3}(?:[.,]\\d+)?%)\\.?$", RegexOption.IGNORE_CASE)
    private val CONNECTED_BATTERY_REGEX = Regex(
        "^(?:connected|active)[^\\d]*(\\d{1,3}(?:[.,]\\d+)?%)[\\s\\u00A0]*(?:battery)?\\.?$",
        RegexOption.IGNORE_CASE,
    )
    private val NUM_DEVICES_REGEX = Regex("^(\\d+)[\\s\\u00A0]+devices?$", RegexOption.IGNORE_CASE)

    fun localizeSecondaryLabel(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty() || (!isVi && !isRu && !isZh)) return raw

        val pctMatch = PCT_BATTERY_REGEX.matchEntire(trimmed)
            ?: BATTERY_PCT_REGEX.matchEntire(trimmed)
            ?: CONNECTED_BATTERY_REGEX.matchEntire(trimmed)
        if (pctMatch != null) {
            val pct = pctMatch.groupValues[1]
            return when {
                isVi -> "Pin $pct"
                isRu -> "Заряд $pct"
                isZh -> "电量 $pct"
                else -> raw
            }
        }

        val devMatch = NUM_DEVICES_REGEX.matchEntire(trimmed)
        if (devMatch != null) {
            val n = devMatch.groupValues[1]
            return when {
                isVi -> "$n thiết bị"
                isRu -> "$n устр."
                isZh -> "$n 台设备"
                else -> raw
            }
        }

        return when (trimmed.lowercase(Locale.ROOT).trimEnd('.', '…')) {
            "audio" -> when {
                isVi -> "Âm thanh"
                isRu -> "Аудио"
                isZh -> "音频"
                else -> raw
            }
            "headset" -> when {
                isVi -> "Tai nghe"
                isRu -> "Гарнитура"
                isZh -> "耳机"
                else -> raw
            }
            "hearing aids", "hearing aid" -> when {
                isVi -> "Trợ thính"
                isRu -> "Слуховой аппарат"
                isZh -> "助听器"
                else -> raw
            }
            "input" -> when {
                isVi -> "Thiết bị nhập"
                isRu -> "Ввод"
                isZh -> "输入设备"
                else -> raw
            }
            "turning on" -> when {
                isVi -> "Đang bật…"
                isRu -> "Включение…"
                isZh -> "正在开启…"
                else -> raw
            }
            "turning off" -> when {
                isVi -> "Đang tắt…"
                isRu -> "Выключение…"
                isZh -> "正在关闭…"
                else -> raw
            }
            "connecting" -> when {
                isVi -> "Đang kết nối…"
                isRu -> "Подключение…"
                isZh -> "正在连接…"
                else -> raw
            }
            "connected" -> when {
                isVi -> "Đã kết nối"
                isRu -> "Подключено"
                isZh -> "已连接"
                else -> raw
            }
            "disconnected" -> when {
                isVi -> "Đã ngắt kết nối"
                isRu -> "Отключено"
                isZh -> "已断开"
                else -> raw
            }
            "active" -> when {
                isVi -> "Đang hoạt động"
                isRu -> "Активно"
                isZh -> "使用中"
                else -> raw
            }
            "on" -> stateText(2)
            "off" -> stateText(1)
            "unavailable" -> stateText(0)
            else -> raw
        }
    }

    fun stateText(state: Int): String = when (state) {
        2 -> when {
            isVi -> "Bật"
            isRu -> "Вкл"
            isZh -> "开"
            else -> "On"
        }
        0 -> when {
            isVi -> "Không khả dụng"
            isRu -> "Недоступно"
            isZh -> "不可用"
            else -> "Unavailable"
        }
        else -> when {
            isVi -> "Tắt"
            isRu -> "Выкл"
            isZh -> "关"
            else -> "Off"
        }
    }

    fun name(spec: String): String = when (spec) {
        "connect_group" -> if (isVi) "Kết nối" else if (isZh) "连接" else "Connectivity"
        "music" -> if (isVi) "Phát nhạc" else if (isZh) "媒体播放" else "Now Playing"
        "light_seek_bar" -> if (isVi) "Độ sáng" else if (isZh) "亮度" else "Brightness"
        "volume_seek_bar" -> if (isVi) "Âm lượng" else if (isZh) "音量" else "Volume"
        "volume_group" -> if (isVi) "Chuông & Rung" else if (isZh) "铃声" else "Ringer"
        "focus_group" -> if (isVi) "Tập trung" else if (isZh) "专注模式" else "Focus"
        "connect_center" -> when {
            isVi -> "Trung tâm kết nối"
            isRu -> "Центр подключений"
            isZh -> "互联中心"
            else -> "Connect Center"
        }
        "wifi" -> "Wi-Fi"
        "bt" -> "Bluetooth"
        "cell", "data" -> if (isVi) "Dữ liệu di động" else if (isZh) "移动数据" else "Mobile Data"
        "airplane" -> if (isVi) "Chế độ máy bay" else if (isZh) "飞行模式" else "Airplane Mode"
        "flashlight" -> if (isVi) "Đèn pin" else if (isZh) "手电筒" else "Flashlight"
        "rotation" -> if (isVi) "Xoay màn hình" else if (isZh) "自动旋转" else "Auto-Rotate"
        "dnd" -> if (isVi) "Không làm phiền" else if (isZh) "勿扰模式" else "Do Not Disturb"
        "hotspot" -> if (isVi) "Điểm phát sóng" else if (isZh) "个人热点" else "Hotspot"
        "location" -> if (isVi) "Vị trí" else if (isZh) "定位" else "Location"
        "nfc" -> "NFC"
        "dark", "night" -> if (isVi) "Chế độ tối" else if (isZh) "深色模式" else "Dark Mode"
        "saver", "lowpower" -> if (isVi) "Tiết kiệm pin" else if (isZh) "省电模式" else "Battery Saver"
        "screenrecord" -> if (isVi) "Ghi màn hình" else if (isZh) "录屏" else "Screen Record"
        "screenshot" -> if (isVi) "Chụp màn hình" else if (isZh) "截屏" else "Screenshot"
        "calc" -> if (isVi) "Máy tính" else if (isZh) "计算器" else "Calculator"
        "cast" -> if (isVi) "Truyền màn hình" else if (isZh) "投屏" else "Cast"
        else -> {
            val clean = spec.removePrefix("custom(").removeSuffix(")")
                .substringAfterLast('/')
                .substringAfterLast('.')
                .replace('_', ' ')
                .trim()
            clean.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
    }

    fun glyph(spec: String): String = when {
        spec == "light_seek_bar" -> "brightness_6"
        spec == "volume_seek_bar" -> "volume_up"
        spec == "music" -> "music_note"
        spec == "connect_group" -> "wifi"
        spec == "volume_group" -> "vibration"
        spec == "connect_center" -> "connect_center"
        spec == "focus_group" || spec == "dnd" -> "do_not_disturb_on"
        spec.contains("wifi", ignoreCase = true) -> "wifi"
        spec.contains("bt", ignoreCase = true) || spec.contains("blue", ignoreCase = true) -> "bluetooth"
        spec.contains("air", ignoreCase = true) || spec.contains("flight", ignoreCase = true) -> "flight"
        spec.contains("flash", ignoreCase = true) || spec.contains("torch", ignoreCase = true) -> "flashlight_on"
        spec.contains("rot", ignoreCase = true) -> "screen_rotation"
        spec.contains("loc", ignoreCase = true) || spec.contains("gps", ignoreCase = true) -> "near_me"
        spec.contains("dark", ignoreCase = true) || spec.contains("night", ignoreCase = true) -> "dark_mode"
        spec.contains("mut", ignoreCase = true) || spec.contains("silent", ignoreCase = true) -> "notifications_off"
        spec.contains("vib", ignoreCase = true) -> "vibration"
        spec.contains("cell", ignoreCase = true) || spec.contains("data", ignoreCase = true) -> "swap_vert"
        else -> "apps"
    }
}

/**
 * Lightweight vector glyph drawer so Freestyle Control Center requires ZERO multi-megabyte TTF assets.
 */
internal object FsVectorGlyphs {
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    fun draw(canvas: Canvas, name: String, cx: Float, cy: Float, size: Float, color: Int) {
        val r = size * 0.44f
        val sw = (size * 0.105f).coerceAtLeast(1.5f)
        strokePaint.color = color
        strokePaint.strokeWidth = sw
        fillPaint.color = color

        canvas.save()
        canvas.translate(cx, cy)
        when (name) {
            "add" -> {
                canvas.drawLine(-r * 0.85f, 0f, r * 0.85f, 0f, strokePaint)
                canvas.drawLine(0f, -r * 0.85f, 0f, r * 0.85f, strokePaint)
            }
            "power_settings_new" -> {
                rect.set(-r * 0.82f, -r * 0.82f, r * 0.82f, r * 0.82f)
                canvas.drawArc(rect, -52f, 284f, false, strokePaint)
                canvas.drawLine(0f, -r * 0.95f, 0f, -r * 0.12f, strokePaint)
            }
            "settings" -> {
                // Stock OriginOS QS header gear: filled hexagon nut with a
                // circular hole. Always white: the control-center header
                // background is dark in both light and dark themes, so the
                // caller-provided theme color (which goes dark in the light
                // theme) must not be used for this glyph.
                // Drawn via clip+rect instead of drawPath: Vivo's QS panel
                // recolors pure-white path fills to the theme text color
                // (black in the light theme), which turned this glyph
                // black; rect/circle fills bypass that path recoloring.
                // The hole is punched with CLEAR inside a saveLayer so it
                // stays transparent over whatever is beneath.
                val gearPath = Path()
                for (i in 0 until 6) {
                    val rad = Math.toRadians(-90.0 + i * 60.0)
                    val px = kotlin.math.cos(rad).toFloat() * r * 0.92f
                    val py = kotlin.math.sin(rad).toFloat() * r * 0.92f
                    if (i == 0) gearPath.moveTo(px, py) else gearPath.lineTo(px, py)
                }
                gearPath.close()
                val gearPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                gearPaint.style = Paint.Style.FILL
                gearPaint.color = Color.WHITE
                val layerRect = RectF(-r, -r, r, r)
                canvas.saveLayer(layerRect, null)
                canvas.clipPath(gearPath)
                canvas.drawRect(-r, -r, r, r, gearPaint)
                gearPaint.xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR)
                canvas.drawCircle(0f, 0f, r * 0.34f, gearPaint)
                gearPaint.xfermode = null
                canvas.restore()
            }
            "near_me" -> {
                path.rewind()
                path.moveTo(r * 0.85f, -r * 0.85f)
                path.lineTo(-r * 0.85f, -r * 0.10f)
                path.lineTo(-r * 0.10f, r * 0.12f)
                path.lineTo(r * 0.12f, r * 0.85f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            "search" -> {
                val cr = r * 0.56f
                val ox = -r * 0.18f
                val oy = -r * 0.18f
                canvas.drawCircle(ox, oy, cr, strokePaint)
                canvas.drawLine(ox + cr * 0.72f, oy + cr * 0.72f, r * 0.82f, r * 0.82f, strokePaint)
            }
            "music_note" -> {
                canvas.drawCircle(-r * 0.28f, r * 0.45f, r * 0.34f, fillPaint)
                canvas.drawLine(r * 0.02f, r * 0.42f, r * 0.02f, -r * 0.78f, strokePaint)
                canvas.drawLine(r * 0.02f, -r * 0.78f, r * 0.62f, -r * 0.54f, strokePaint)
            }
            "volume_mute" -> {
                drawSpeakerBase(canvas, r, offsetX = 0.05f)
            }
            "volume_up" -> {
                drawSpeakerBase(canvas, r, offsetX = -0.18f)
                rect.set(-r * 0.1f, -r * 0.42f, r * 0.48f, r * 0.42f)
                canvas.drawArc(rect, -48f, 96f, false, strokePaint)
                rect.set(-r * 0.1f, -r * 0.72f, r * 0.82f, r * 0.72f)
                canvas.drawArc(rect, -52f, 104f, false, strokePaint)
            }
            "play_arrow" -> {
                path.rewind()
                path.moveTo(-r * 0.45f, -r * 0.72f)
                path.lineTo(r * 0.75f, 0f)
                path.lineTo(-r * 0.45f, r * 0.72f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            "skip_previous", "skip_next" -> {
                val dir = if (name == "skip_next") 1f else -1f
                path.rewind()
                path.moveTo(-dir * r * 0.75f, -r * 0.55f)
                path.lineTo(dir * r * 0.05f, 0f)
                path.lineTo(-dir * r * 0.75f, r * 0.55f)
                path.close()
                canvas.drawPath(path, fillPaint)
                path.rewind()
                path.moveTo(dir * r * 0.0f, -r * 0.55f)
                path.lineTo(dir * r * 0.8f, 0f)
                path.lineTo(dir * r * 0.0f, r * 0.55f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            "brightness_6" -> {
                canvas.drawCircle(0f, 0f, r * 0.42f, fillPaint)
                for (i in 0 until 8) {
                    val rad = Math.toRadians(i * 45.0)
                    val cos = kotlin.math.cos(rad).toFloat()
                    val sin = kotlin.math.sin(rad).toFloat()
                    canvas.drawLine(cos * r * 0.66f, sin * r * 0.66f, cos * r * 0.92f, sin * r * 0.92f, strokePaint)
                }
            }
            "wifi" -> {
                canvas.drawCircle(0f, r * 0.62f, r * 0.14f, fillPaint)
                rect.set(-r * 0.45f, r * 0.05f, r * 0.45f, r * 0.95f)
                canvas.drawArc(rect, -135f, 90f, false, strokePaint)
                rect.set(-r * 0.85f, -r * 0.35f, r * 0.85f, r * 1.35f)
                canvas.drawArc(rect, -135f, 90f, false, strokePaint)
            }
            "bluetooth" -> {
                path.rewind()
                path.moveTo(-r * 0.35f, -r * 0.35f)
                path.lineTo(r * 0.42f, r * 0.35f)
                path.lineTo(0f, r * 0.78f)
                path.lineTo(0f, -r * 0.78f)
                path.lineTo(r * 0.42f, -r * 0.35f)
                path.lineTo(-r * 0.35f, r * 0.35f)
                canvas.drawPath(path, strokePaint)
            }
            "flight" -> {
                canvas.drawLine(0f, -r * 0.82f, 0f, r * 0.82f, strokePaint)
                canvas.drawLine(-r * 0.78f, r * 0.05f, r * 0.78f, r * 0.05f, strokePaint)
                canvas.drawLine(-r * 0.32f, r * 0.68f, r * 0.32f, r * 0.68f, strokePaint)
            }
            "swap_vert" -> {
                canvas.drawLine(-r * 0.35f, -r * 0.65f, -r * 0.35f, r * 0.55f, strokePaint)
                canvas.drawLine(-r * 0.65f, -r * 0.32f, -r * 0.35f, -r * 0.68f, strokePaint)
                canvas.drawLine(-r * 0.05f, -r * 0.32f, -r * 0.35f, -r * 0.68f, strokePaint)
                canvas.drawLine(r * 0.35f, -r * 0.55f, r * 0.35f, r * 0.65f, strokePaint)
                canvas.drawLine(r * 0.05f, r * 0.32f, r * 0.35f, r * 0.68f, strokePaint)
                canvas.drawLine(r * 0.65f, r * 0.32f, r * 0.35f, r * 0.68f, strokePaint)
            }
            "vibration" -> {
                rect.set(-r * 0.32f, -r * 0.62f, r * 0.32f, r * 0.62f)
                canvas.drawRoundRect(rect, r * 0.14f, r * 0.14f, strokePaint)
                canvas.drawLine(-r * 0.62f, -r * 0.38f, -r * 0.62f, r * 0.38f, strokePaint)
                canvas.drawLine(r * 0.62f, -r * 0.38f, r * 0.62f, r * 0.38f, strokePaint)
            }
            "notifications_off" -> {
                rect.set(-r * 0.52f, -r * 0.62f, r * 0.52f, r * 0.46f)
                canvas.drawArc(rect, 180f, 180f, false, strokePaint)
                canvas.drawLine(-r * 0.52f, -r * 0.08f, -r * 0.62f, r * 0.45f, strokePaint)
                canvas.drawLine(r * 0.52f, -r * 0.08f, r * 0.62f, r * 0.45f, strokePaint)
                canvas.drawLine(-r * 0.68f, r * 0.45f, r * 0.68f, r * 0.45f, strokePaint)
                canvas.drawLine(-r * 0.72f, -r * 0.72f, r * 0.72f, r * 0.72f, strokePaint)
            }
            "do_not_disturb_on", "dark_mode" -> {
                canvas.drawCircle(0f, 0f, r * 0.78f, strokePaint)
                canvas.drawLine(-r * 0.42f, 0f, r * 0.42f, 0f, strokePaint)
            }
            "flashlight_on" -> {
                rect.set(-r * 0.36f, -r * 0.72f, r * 0.36f, -r * 0.28f)
                canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, strokePaint)
                rect.set(-r * 0.22f, -r * 0.28f, r * 0.22f, r * 0.75f)
                canvas.drawRoundRect(rect, r * 0.08f, r * 0.08f, strokePaint)
            }
            "screen_rotation" -> {
                rect.set(-r * 0.72f, -r * 0.72f, r * 0.72f, r * 0.72f)
                canvas.drawArc(rect, -40f, 260f, false, strokePaint)
            }
            "connect_center" -> {
                canvas.drawCircle(0f, 0f, r * 0.44f, strokePaint)
                canvas.drawCircle(0f, -r * 0.82f, r * 0.14f, fillPaint)
                canvas.drawCircle(-r * 0.74f, r * 0.46f, r * 0.14f, fillPaint)
                canvas.drawCircle(r * 0.74f, r * 0.46f, r * 0.14f, fillPaint)
            }
            else -> {
                val cell = r * 0.34f
                val off = r * 0.42f
                val rad = cell * 0.4f
                for (dx in floatArrayOf(-off, off)) {
                    for (dy in floatArrayOf(-off, off)) {
                        rect.set(dx - cell, dy - cell, dx + cell, dy + cell)
                        canvas.drawRoundRect(rect, rad, rad, fillPaint)
                    }
                }
            }
        }
        canvas.restore()
    }

    private fun drawSpeakerBase(canvas: Canvas, r: Float, offsetX: Float) {
        val ox = r * offsetX
        path.rewind()
        path.moveTo(ox - r * 0.62f, -r * 0.24f)
        path.lineTo(ox - r * 0.25f, -r * 0.24f)
        path.lineTo(ox + r * 0.18f, -r * 0.62f)
        path.lineTo(ox + r * 0.18f, r * 0.62f)
        path.lineTo(ox - r * 0.25f, r * 0.24f)
        path.lineTo(ox - r * 0.62f, r * 0.24f)
        path.close()
        canvas.drawPath(path, fillPaint)
    }
}
