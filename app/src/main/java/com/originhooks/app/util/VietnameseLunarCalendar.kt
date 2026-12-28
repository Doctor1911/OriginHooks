package com.originhooks.app.util

import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.sin

/**
 * Accurate Vietnamese Astronomical Lunar Calendar (Ho Ngoc Duc algorithm, UTC+7).
 * Computes solar-to-lunar date conversion for 1900..2100 with zero external dependencies
 * and daily caching for negligible CPU overhead inside SystemUI.
 */
object VietnameseLunarCalendar {

    data class LunarDate(
        val day: Int,
        val month: Int,
        val year: Int,
        val isLeap: Boolean,
    )

    @Volatile private var cachedKey: Int = -1
    @Volatile private var cachedLunar: LunarDate? = null

    fun solarToLunar(dd: Int, mm: Int, yy: Int, timeZone: Double = 7.0): LunarDate {
        val key = yy * 10000 + mm * 100 + dd
        val cached = cachedLunar
        if (cached != null && cachedKey == key && timeZone == 7.0) {
            return cached
        }
        val dayNumber = jdFromDate(dd, mm, yy)
        val k = floor((dayNumber - 2415021.076998695) / 29.530588853).toInt()
        var monthStart = getNewMoonDay(k + 1, timeZone)
        if (monthStart > dayNumber) {
            monthStart = getNewMoonDay(k, timeZone)
        }
        var a11 = getLunarMonth11(yy, timeZone)
        var b11 = a11
        val lunarYear: Int
        if (a11 >= monthStart) {
            lunarYear = yy
            a11 = getLunarMonth11(yy - 1, timeZone)
        } else {
            lunarYear = yy + 1
            b11 = getLunarMonth11(yy + 1, timeZone)
        }
        val lunarDay = dayNumber - monthStart + 1
        val diff = floor((monthStart - a11) / 29.0).toInt()
        var lunarLeap = false
        var lunarMonth = diff + 11
        if (b11 - a11 > 365) {
            val leapMonthDiff = getLeapMonthOffset(a11, timeZone)
            if (diff >= leapMonthDiff) {
                lunarMonth = diff + 10
                if (diff == leapMonthDiff) {
                    lunarLeap = true
                }
            }
        }
        if (lunarMonth > 12) {
            lunarMonth -= 12
        }
        if (lunarMonth >= 11 && diff < 4) {
            // Year belongs to previous lunar year
            val result = LunarDate(lunarDay, lunarMonth, lunarYear - 1, lunarLeap)
            if (timeZone == 7.0) {
                cachedKey = key
                cachedLunar = result
            }
            return result
        }
        val result = LunarDate(lunarDay, lunarMonth, lunarYear, lunarLeap)
        if (timeZone == 7.0) {
            cachedKey = key
            cachedLunar = result
        }
        return result
    }

    fun formatSolarShort(cal: Calendar): String {
        val wd = when (cal.get(Calendar.DAY_OF_WEEK)) {
            Calendar.SUNDAY -> "CN"
            Calendar.MONDAY -> "T2"
            Calendar.TUESDAY -> "T3"
            Calendar.WEDNESDAY -> "T4"
            Calendar.THURSDAY -> "T5"
            Calendar.FRIDAY -> "T6"
            Calendar.SATURDAY -> "T7"
            else -> ""
        }
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val m = cal.get(Calendar.MONTH) + 1
        return String.format(Locale.US, "%s, %02d/%02d", wd, d, m)
    }

    fun formatLunarShort(cal: Calendar): String {
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val m = cal.get(Calendar.MONTH) + 1
        val y = cal.get(Calendar.YEAR)
        val lunar = solarToLunar(d, m, y, 7.0)
        val leapSuffix = if (lunar.isLeap) "N" else ""
        return String.format(Locale.US, "%02d/%02d%s ÂL", lunar.day, lunar.month, leapSuffix)
    }

    private val CAN = arrayOf("Giáp", "Ất", "Bính", "Đinh", "Mậu", "Kỷ", "Canh", "Tân", "Nhâm", "Quý")
    private val CHI = arrayOf("Tý", "Sửu", "Dần", "Mão", "Thìn", "Tỵ", "Ngọ", "Mùi", "Thân", "Dậu", "Tuất", "Hợi")

    fun canChiYear(lunarYear: Int): String =
        "${CAN[(lunarYear + 6).mod(10)]} ${CHI[(lunarYear + 8).mod(12)]}"

    fun canChiDay(dd: Int, mm: Int, yy: Int): String {
        val jd = jdFromDate(dd, mm, yy)
        return "${CAN[(jd + 9).mod(10)]} ${CHI[(jd + 1).mod(12)]}"
    }

    /**
     * Formats lunar date for Centered Notification Clock according to preset [formatIdx]:
     * 0 = Short (`20/11 ÂL`), 1 = Full (`20 tháng 11 ÂL`),
     * 2 = Full + Year Can Chi (`20 tháng 11, Bính Ngọ`),
     * 3 = Short + Year Can Chi (`20/11 ÂL • Bính Ngọ`),
     * 4 = Full Can Chi (`20/11 ÂL • Ngày ... • Bính Ngọ`).
     */
    fun formatLunarPreset(cal: Calendar, formatIdx: Int): String {
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val m = cal.get(Calendar.MONTH) + 1
        val y = cal.get(Calendar.YEAR)
        val lunar = solarToLunar(d, m, y, 7.0)
        val leapShort = if (lunar.isLeap) "N" else ""
        val leapFull = if (lunar.isLeap) " nhuận" else ""
        val yearCC = canChiYear(lunar.year)
        return when (formatIdx) {
            1 -> "${lunar.day} tháng ${lunar.month}$leapFull ÂL"
            2 -> "${lunar.day} tháng ${lunar.month}$leapFull, $yearCC"
            3 -> String.format(Locale.US, "%02d/%02d%s ÂL • %s", lunar.day, lunar.month, leapShort, yearCC)
            4 -> String.format(
                Locale.US,
                "%02d/%02d%s ÂL • Ngày %s • %s",
                lunar.day,
                lunar.month,
                leapShort,
                canChiDay(d, m, y),
                yearCC,
            )
            else -> String.format(Locale.US, "%02d/%02d%s ÂL", lunar.day, lunar.month, leapShort)
        }
    }

    /**
     * Combines a solar date line with a lunar string using separator preset [sepIdx]:
     * 0 = ` • `, 1 = ` | `, 2 = ` - `, 3 = ` (...)`.
     */
    fun joinSolarAndLunar(solarLine: String, lunarText: String, sepIdx: Int): String = when (sepIdx) {
        1 -> "$solarLine | $lunarText"
        2 -> "$solarLine - $lunarText"
        3 -> "$solarLine ($lunarText)"
        else -> "$solarLine • $lunarText"
    }

    /**
     * Expands abbreviated Vietnamese weekdays (`Th 2`..`Th 7`, `CN`) into full names
     * (`Thứ 2`..`Thứ 7`, `Chủ nhật`). Non-Vietnamese text is returned unchanged.
     */
    fun expandVietnameseWeekdays(text: String): String {
        if (text.isEmpty()) return text
        var out = text.replace(Regex("""(?<![\p{L}\d])Th\s*([2-7])(?![\p{L}\d])"""), "Thứ $1")
        out = out.replace(Regex("""(?<![\p{L}\d])CN(?![\p{L}\d])"""), "Chủ nhật")
        return out
    }

    fun formatSolarAndLunar(cal: Calendar): String {
        val d = cal.get(Calendar.DAY_OF_MONTH)
        val m = cal.get(Calendar.MONTH) + 1
        val y = cal.get(Calendar.YEAR)
        val lunar = solarToLunar(d, m, y, 7.0)
        val leapSuffix = if (lunar.isLeap) "N" else ""
        return String.format(Locale.US, "%02d/%02d • %02d/%02d%s", d, m, lunar.day, lunar.month, leapSuffix)
    }

    private fun jdFromDate(dd: Int, mm: Int, yy: Int): Int {
        val a = (14 - mm) / 12
        val y = yy + 4800 - a
        val m = mm + 12 * a - 3
        var jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - y / 100 + y / 400 - 32045
        if (jd < 2299161) {
            jd = dd + (153 * m + 2) / 5 + 365 * y + y / 4 - 32083
        }
        return jd
    }

    private fun newMoon(k: Int): Double {
        val t = k / 1236.85
        val t2 = t * t
        val t3 = t2 * t
        val dr = PI / 180.0
        var jd1 = 2415020.75933 + 29.53058868 * k + 0.0001178 * t2 - 0.000000155 * t3
        jd1 += 0.00033 * sin((166.56 + 132.87 * t - 0.009173 * t2) * dr)
        val m = 359.2242 + 29.10535608 * k - 0.0000333 * t2 - 0.00000347 * t3
        val mpr = 306.0253 + 385.81691806 * k + 0.0107306 * t2 + 0.00001236 * t3
        val f = 21.2964 + 390.67050646 * k - 0.0016528 * t2 - 0.00000239 * t3
        var c1 = (0.1734 - 0.000393 * t) * sin(m * dr) + 0.0021 * sin(2 * dr * m)
        c1 = c1 - 0.4068 * sin(mpr * dr) + 0.0161 * sin(dr * 2 * mpr)
        c1 -= 0.0004 * sin(dr * 3 * mpr)
        c1 = c1 + 0.0104 * sin(dr * 2 * f) - 0.0051 * sin(dr * (m + mpr))
        c1 = c1 - 0.0074 * sin(dr * (m - mpr)) + 0.0004 * sin(dr * (2 * f + m))
        c1 = c1 - 0.0004 * sin(dr * (2 * f - m)) - 0.0006 * sin(dr * (2 * f + mpr))
        c1 = c1 + 0.0010 * sin(dr * (2 * f - mpr)) + 0.0005 * sin(dr * (2 * mpr + m))
        val deltaT = if (t < -11) {
            0.001 + 0.000839 * t + 0.0002261 * t2 - 0.00000845 * t3 - 0.000000081 * t * t3
        } else {
            -0.000278 + 0.000265 * t + 0.000262 * t2
        }
        return jd1 + c1 - deltaT
    }

    private fun sunLongitude(jdn: Double): Double {
        val t = (jdn - 2451545.0) / 36525.0
        val t2 = t * t
        val dr = PI / 180.0
        val m = 357.52910 + 35999.05030 * t - 0.0001559 * t2 - 0.00000048 * t * t2
        val l0 = 280.46645 + 36000.76983 * t + 0.0003032 * t2
        var dl = (1.914600 - 0.004817 * t - 0.000014 * t2) * sin(dr * m)
        dl += (0.019993 - 0.000101 * t) * sin(dr * 2 * m) + 0.000290 * sin(dr * 3 * m)
        var l = (l0 + dl) * dr
        l -= PI * 2 * floor(l / (PI * 2))
        return l
    }

    private fun getSunLongitude(dayNumber: Int, timeZone: Double): Int {
        return floor(sunLongitude(dayNumber - 0.5 - timeZone / 24.0) / PI * 6.0).toInt()
    }

    private fun getNewMoonDay(k: Int, timeZone: Double): Int {
        return floor(newMoon(k) + 0.5 + timeZone / 24.0).toInt()
    }

    private fun getLunarMonth11(yy: Int, timeZone: Double): Int {
        val off = jdFromDate(31, 12, yy) - 2415021
        val k = floor(off / 29.530588853).toInt()
        var nm = getNewMoonDay(k, timeZone)
        val sunLong = getSunLongitude(nm, timeZone)
        if (sunLong >= 9) {
            nm = getNewMoonDay(k - 1, timeZone)
        }
        return nm
    }

    private fun getLeapMonthOffset(a11: Int, timeZone: Double): Int {
        val k = floor((a11 - 2415021.076998695) / 29.530588853 + 0.5).toInt()
        var last: Int
        var i = 1
        var arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone)
        do {
            last = arc
            i++
            arc = getSunLongitude(getNewMoonDay(k + i, timeZone), timeZone)
        } while (arc != last && i < 14)
        return i - 1
    }
}
