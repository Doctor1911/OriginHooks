package com.originhooks.app.data

import android.os.BatteryManager
import com.originhooks.app.ui.home.computeVivoBatteryPower
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VivoBatteryPowerTest {
    @Test
    fun iqooNeo10ProPlus_zeroRootDualCellDoublesSingleCellIntentVoltage() {
        // Real V2463A readings: PowerProfile=6800 mAh, CHARGE_COUNTER=2,005,000 uAh @ 70%,
        // EXTRA_VOLTAGE=4420 mV (half of 8840 mV pack), CURRENT_NOW=+4841 mA.
        val (effectiveMv, isDualCell, factor) = VivoBatteryPowerHelper.resolveDualCellVoltageMv(
            rawIntentVoltageMv = 4420,
            chargeCounterUah = 2_005_000,
            batteryLevelPct = 70,
            designCapacityMah = 6800.0,
        )
        assertTrue(isDualCell)
        assertEquals(2, factor)
        assertEquals(8840, effectiveMv)

        val (watts, signedMa, _) = computeVivoBatteryPower(
            rawCurrentUa = 4_841_000,
            voltageMv = effectiveMv,
            plugged = true,
            status = BatteryManager.BATTERY_STATUS_CHARGING,
            isFull = false,
            prevPositiveMeansCharging = true,
        )
        assertEquals(4841, signedMa)
        assertEquals(42.79f, watts, 0.15f)
    }

    @Test
    fun iqooNeo10ProPlus_sysfsPackVoltageUsedDirectlyWithoutDoubling() {
        val (effectiveMv, isDualCell, factor) = VivoBatteryPowerHelper.resolveDualCellVoltageMv(
            rawIntentVoltageMv = 4138,
            sysfsVoltageRaw = 8_273_000L,
            chargeCounterUah = 2_005_000,
            batteryLevelPct = 70,
            designCapacityMah = 6800.0,
        )
        assertTrue(isDualCell)
        assertEquals(2, factor)
        assertEquals(8273, effectiveMv)
    }

    @Test
    fun singleCellDevice_keepsIntentVoltageUnchanged() {
        // Typical 6000 mAh 1S phone @ 70% -> charge_counter ~4,100,000 uAh (ratio ~0.98)
        val (effectiveMv, isDualCell, factor) = VivoBatteryPowerHelper.resolveDualCellVoltageMv(
            rawIntentVoltageMv = 4200,
            chargeCounterUah = 4_100_000,
            batteryLevelPct = 70,
            designCapacityMah = 6000.0,
        )
        assertFalse(isDualCell)
        assertEquals(1, factor)
        assertEquals(4200, effectiveMv)
    }

    @Test
    fun dualCellIntentAlreadyReportsPackVoltage_neverDoublesTwice() {
        val (effectiveMv, isDualCell, _) = VivoBatteryPowerHelper.resolveDualCellVoltageMv(
            rawIntentVoltageMv = 8840,
            chargeCounterUah = 2_005_000,
            batteryLevelPct = 70,
            designCapacityMah = 6800.0,
        )
        assertTrue(isDualCell)
        assertEquals(8840, effectiveMv)
    }

    @Test
    fun dualCellKernelWith1SEquivalentFuelGauge_avoidsDoubleCountingSysfsVoltage() {
        // Hypothetical 2S kernel where CHARGE_COUNTER & CURRENT_NOW are already scaled to 6800 mAh
        val (effectiveMv, isDualCell, factor) = VivoBatteryPowerHelper.resolveDualCellVoltageMv(
            rawIntentVoltageMv = 4420,
            sysfsVoltageRaw = 8_840_000L,
            chargeCounterUah = 4_760_000,
            batteryLevelPct = 70,
            designCapacityMah = 6800.0,
        )
        assertTrue(isDualCell)
        assertEquals(1, factor)
        assertEquals(4420, effectiveMv)
    }

    @Test
    fun sysfsVoltageMaxFallback_detects2SWhenChargeCounterUnavailable() {
        val (effectiveMv, isDualCell, factor) = VivoBatteryPowerHelper.resolveDualCellVoltageMv(
            rawIntentVoltageMv = 4420,
            sysfsVoltageMaxRaw = 8_800_000L,
        )
        assertTrue(isDualCell)
        assertEquals(2, factor)
        assertEquals(8840, effectiveMv)
    }
}
