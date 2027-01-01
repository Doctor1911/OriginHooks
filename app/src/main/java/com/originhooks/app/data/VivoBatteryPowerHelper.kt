package com.originhooks.app.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Resources
import android.os.BatteryManager
import org.xmlpull.v1.XmlPullParser
import java.io.File

/**
 * Shared Vivo / OriginOS 5-7 (1S single-cell + 2S dual-cell series) battery voltage resolver.
 *
 * On Vivo / iQOO 2S dual-cell devices (e.g. iQOO Neo 10 Pro+ V2463A: 2×3400 mAh in series,
 * 7.64V nominal / 8.8-8.9V max, 6800 mAh equivalent), Android's `BatteryManager.EXTRA_VOLTAGE`
 * often reports per-cell voltage (~4.1-4.45V, half of `/sys/class/power_supply/battery/voltage_now`)
 * while `BATTERY_PROPERTY_CURRENT_NOW` and `BATTERY_PROPERTY_CHARGE_COUNTER` remain in series pack
 * units (~3400 mAh). Multiplying raw `mA × EXTRA_VOLTAGE` therefore reports exactly half the real
 * battery wattage.
 *
 * This helper resolves the true effective pack voltage (mV) without requiring root by:
 * 1. Reading `/sys/class/power_supply/battery/voltage_now` directly when permitted (tested once to
 *    avoid repeated SELinux audit denials in unprivileged app processes).
 * 2. Comparing `BATTERY_PROPERTY_CHARGE_COUNTER / (level / 100)` against the device's marketing
 *    equivalent capacity from `power_profile.xml` (`battery.capacity`, public resource lookup with
 *    `PowerProfile` reflection fallback):
 *    - Ratio in `0.28..0.65` proves the fuel gauge uses 2S series pack units (~0.5× equivalent
 *      capacity), so single-cell `EXTRA_VOLTAGE` (< 5500 mV) must be multiplied by 2.
 *    - Ratio in `0.72..1.35` proves 1S or already-1S-scaled kernel units, so no doubling is applied.
 */
object VivoBatteryPowerHelper {
    private const val SYSFS_VOLTAGE_NOW = "/sys/class/power_supply/battery/voltage_now"
    private const val SYSFS_VOLTAGE_MAX = "/sys/class/power_supply/battery/voltage_max"

    // 0 = untested, 1 = readable, -1 = blocked/unavailable
    @Volatile private var sysfsState: Int = 0
    @Volatile private var cachedSysfsVoltageMaxRaw: Long = 0L
    @Volatile private var cachedDesignCapacityMah: Double = -1.0

    // 0 = unknown, 1 = confirmed 1S / 1S-equivalent units, 2 = confirmed 2S series units
    @Volatile private var cachedCellFactor: Int = 0

    fun resolveEffectiveVoltage(
        context: Context?,
        rawIntentVoltageMv: Int,
        batteryLevelPct: Int,
        sysfsVoltageUvOverride: Long = 0L,
    ): Pair<Int, Boolean> {
        val sysfsVolt = if (sysfsVoltageUvOverride > 0L) {
            sysfsVoltageUvOverride
        } else {
            readSysfsVoltageNowIfPermitted()
        }
        val sysfsMax = if (sysfsState == 1) cachedSysfsVoltageMaxRaw else 0L

        var counterUah = -1
        var designMah = 0.0
        if (context != null && cachedCellFactor == 0) {
            designMah = getDesignCapacityMah(context)
            if (designMah > 0.0 && batteryLevelPct in 5..100) {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                counterUah = runCatching {
                    bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: -1
                }.getOrDefault(-1)
            }
        }

        val (effectiveMv, isDualCell, updatedFactor) = resolveDualCellVoltageMv(
            rawIntentVoltageMv = rawIntentVoltageMv,
            sysfsVoltageRaw = sysfsVolt,
            sysfsVoltageMaxRaw = sysfsMax,
            chargeCounterUah = counterUah,
            batteryLevelPct = batteryLevelPct,
            designCapacityMah = designMah,
            cachedCellFactor = cachedCellFactor,
        )
        if (updatedFactor != 0 && cachedCellFactor == 0) {
            cachedCellFactor = updatedFactor
        }
        return effectiveMv to isDualCell
    }

    internal fun resolveDualCellVoltageMv(
        rawIntentVoltageMv: Int,
        sysfsVoltageRaw: Long = 0L,
        sysfsVoltageMaxRaw: Long = 0L,
        chargeCounterUah: Int = -1,
        batteryLevelPct: Int = -1,
        designCapacityMah: Double = 0.0,
        cachedCellFactor: Int = 0,
    ): Triple<Int, Boolean, Int> {
        val intentMv = if (rawIntentVoltageMv > 100_000) rawIntentVoltageMv / 1000 else rawIntentVoltageMv
        val sysfsMv = when {
            sysfsVoltageRaw > 100_000L -> (sysfsVoltageRaw / 1000L).toInt()
            sysfsVoltageRaw in 2_500L..20_000L -> sysfsVoltageRaw.toInt()
            else -> 0
        }
        val sysfsMaxMv = when {
            sysfsVoltageMaxRaw > 100_000L -> (sysfsVoltageMaxRaw / 1000L).toInt()
            sysfsVoltageMaxRaw in 3_000L..20_000L -> sysfsVoltageMaxRaw.toInt()
            else -> 0
        }

        var cellFactor = cachedCellFactor
        if (chargeCounterUah > 100_000 && batteryLevelPct in 5..100 && designCapacityMah in 1_500.0..20_000.0) {
            val impliedFullMah = (chargeCounterUah / 1000.0) / (batteryLevelPct / 100.0)
            val ratio = impliedFullMah / designCapacityMah
            cellFactor = when {
                ratio in 0.28..0.65 -> 2
                ratio in 0.72..1.35 -> 1
                else -> cellFactor
            }
        }

        // 1. Hardware sysfs directly reports total 2S pack voltage (e.g. 8273 mV on iQOO Neo 10 Pro+).
        if (sysfsMv in 6_000..20_000) {
            // Guard: if fuel gauge already scaled current/charge_counter to 1S equivalent, avoid 2x over-report.
            if (cellFactor == 1) {
                val perCellMv = if (intentMv in 2_500..5_500) intentMv else sysfsMv / 2
                return Triple(perCellMv, true, 1)
            }
            val factor = if (cellFactor == 0) 2 else cellFactor
            return Triple(sysfsMv, true, factor)
        }

        // 2. Broadcast EXTRA_VOLTAGE itself already reports total 2S pack voltage (>= 6.0V).
        if (intentMv in 6_000..20_000) {
            val factor = if (cellFactor == 0) 2 else cellFactor
            return Triple(intentMv, true, factor)
        }

        // 3. Single-cell EXTRA_VOLTAGE (~2.5V..5.5V) on a confirmed 2S series-pack fuel gauge.
        val singleCellMv = when {
            intentMv in 2_500..5_500 -> intentMv
            sysfsMv in 2_500..5_500 -> sysfsMv
            else -> intentMv
        }
        val needsDoubling = singleCellMv in 2_500..5_500 &&
            (cellFactor == 2 || (cellFactor == 0 && sysfsMaxMv in 6_000..20_000))
        if (needsDoubling) {
            return Triple(singleCellMv * 2, true, 2)
        }

        return Triple(singleCellMv, false, cellFactor)
    }

    private fun readSysfsVoltageNowIfPermitted(): Long {
        if (sysfsState == -1) return 0L
        val raw = runCatching {
            File(SYSFS_VOLTAGE_NOW).bufferedReader().use { it.readLine()?.trim()?.toLongOrNull() ?: 0L }
        }.getOrDefault(0L)
        if (raw > 0L) {
            if (sysfsState == 0) {
                sysfsState = 1
                cachedSysfsVoltageMaxRaw = runCatching {
                    File(SYSFS_VOLTAGE_MAX).bufferedReader().use { it.readLine()?.trim()?.toLongOrNull() ?: 0L }
                }.getOrDefault(0L)
            }
            return raw
        }
        if (sysfsState == 0) {
            sysfsState = -1
        }
        return 0L
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun getDesignCapacityMah(context: Context): Double {
        val cached = cachedDesignCapacityMah
        if (cached >= 0.0) return cached

        var resolved = readDesignCapacityFromXml(context)
        if (resolved <= 0.0) {
            resolved = runCatching {
                val ppCls = Class.forName("com.android.internal.os.PowerProfile")
                val ctor = ppCls.getConstructor(Context::class.java)
                val pp = ctor.newInstance(context)
                val m = ppCls.getMethod("getBatteryCapacity")
                (m.invoke(pp) as? Double) ?: 0.0
            }.getOrDefault(0.0)
        }
        val valid = if (resolved in 1_500.0..20_000.0) resolved else 0.0
        cachedDesignCapacityMah = valid
        return valid
    }

    @SuppressLint("DiscouragedApi")
    private fun readDesignCapacityFromXml(context: Context): Double {
        val resourcesCandidates = listOfNotNull(
            runCatching { context.resources }.getOrNull(),
            runCatching { Resources.getSystem() }.getOrNull(),
        )
        for (res in resourcesCandidates) {
            val id = runCatching { res.getIdentifier("power_profile", "xml", "android") }.getOrDefault(0)
            if (id == 0) continue
            val value = runCatching {
                val parser = res.getXml(id)
                try {
                    var eventType = parser.eventType
                    while (eventType != XmlPullParser.END_DOCUMENT) {
                        if (eventType == XmlPullParser.START_TAG &&
                            parser.name == "item" &&
                            parser.getAttributeValue(null, "name") == "battery.capacity"
                        ) {
                            val parsed = parser.nextText().trim().toDoubleOrNull()
                            if (parsed != null && parsed in 1_500.0..20_000.0) {
                                return@runCatching parsed
                            }
                        }
                        eventType = parser.next()
                    }
                    0.0
                } finally {
                    parser.close()
                }
            }.getOrDefault(0.0)
            if (value in 1_500.0..20_000.0) return value
        }
        return 0.0
    }
}
