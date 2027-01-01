package com.originhooks.app.impact

import android.os.BatteryManager
import com.originhooks.app.model.FeatureCategory
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.VietnameseStrings
import com.originhooks.app.ui.games.OriginMiniGame
import com.originhooks.app.ui.home.CompanionDialogue
import com.originhooks.app.ui.home.CompanionMood
import com.originhooks.app.ui.home.LiveDeviceTelemetry
import com.originhooks.app.ui.home.MiniGameMoodEvent
import com.originhooks.app.ui.home.computeVivoBatteryPower
import com.originhooks.app.ui.home.resolveCompanionMood
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImpactAndCompanionTest {

    @Test
    fun parseImpactDeltaJson_parsesValidAndClampsOutliers() {
        val raw = """{"ota_blocked":3,"fcm_wakes":9999,"unknown_key":5,"headsup_blocked":-4,"bypass_minutes":0}"""
        val parsed = ImpactStore.parseImpactDeltaJson(raw)
        assertEquals(2, parsed.size)
        assertEquals(3L, parsed[ImpactMetric.OTA_BLOCKED])
        assertEquals(500L, parsed[ImpactMetric.FCM_WAKES])
    }

    @Test
    fun parseImpactDeltaJson_handlesMalformedAndBlankSafely() {
        assertTrue(ImpactStore.parseImpactDeltaJson("").isEmpty())
        assertTrue(ImpactStore.parseImpactDeltaJson("not-json").isEmpty())
    }

    @Test
    fun resolveCompanionMood_followsStrictPriorityOrder() {
        val base = LiveDeviceTelemetry(batteryPct = 70, tempC = 34f, isPlugged = false)

        // 1. Inactive LSPosed overrides everything (even overheat & bypass)
        assertEquals(
            CompanionMood.INACTIVE,
            resolveCompanionMood(false, base.copy(tempC = 45f, isBypassActive = true)),
        )
        // 2. Overheat >= 41C overrides bypass/charging
        assertEquals(
            CompanionMood.OVERHEAT,
            resolveCompanionMood(true, base.copy(tempC = 41.2f, isBypassActive = true, isPlugged = true, watts = 30f)),
        )
        // 3. Bypass overrides charging
        assertEquals(
            CompanionMood.BYPASS,
            resolveCompanionMood(true, base.copy(isBypassActive = true, isPlugged = true, isCharging = true)),
        )
        // 4. Fast charging >= 18W
        assertEquals(
            CompanionMood.FAST_CHARGING,
            resolveCompanionMood(true, base.copy(isPlugged = true, isCharging = true, watts = 22.5f)),
        )
        // 5. Regular charging
        assertEquals(
            CompanionMood.CHARGING,
            resolveCompanionMood(true, base.copy(isPlugged = true, isCharging = true, watts = 9.0f)),
        )
        // 6. Music playing
        assertEquals(
            CompanionMood.MUSIC,
            resolveCompanionMood(true, base.copy(isMusicPlaying = true)),
        )
        // 7. Low battery unplugged <= 15%
        assertEquals(
            CompanionMood.LOW_BATTERY,
            resolveCompanionMood(true, base.copy(batteryPct = 12, isPlugged = false)),
        )
        // 8. Default happy
        assertEquals(
            CompanionMood.HAPPY,
            resolveCompanionMood(true, base),
        )
    }

    @Test
    fun computeVivoBatteryPower_handlesDischargingAndPolarityCalibration() {
        // Standard AOSP polarity: negative current while discharging -> positive means charging
        val (w1, ma1, pol1) = computeVivoBatteryPower(
            rawCurrentUa = -500_000, // -500 mA
            voltageMv = 4000,
            plugged = false,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING,
            isFull = false,
            prevPositiveMeansCharging = null,
        )
        assertEquals(-500, ma1)
        assertEquals(-2.0f, w1, 0.01f)
        assertEquals(true, pol1)

        // Charging 2S dual-cell (8400 mV, +4000 mA = +33.6 W)
        val (w2, ma2, _) = computeVivoBatteryPower(
            rawCurrentUa = 4_000_000,
            voltageMv = 8400,
            plugged = true,
            status = BatteryManager.BATTERY_STATUS_CHARGING,
            isFull = false,
            prevPositiveMeansCharging = pol1,
        )
        assertEquals(4000, ma2)
        assertEquals(33.6f, w2, 0.05f)

        // Inverted kernel polarity: positive raw current when discharging -> negative means charging
        val (w3, ma3, pol3) = computeVivoBatteryPower(
            rawCurrentUa = 600_000,
            voltageMv = 4000,
            plugged = false,
            status = BatteryManager.BATTERY_STATUS_DISCHARGING,
            isFull = false,
            prevPositiveMeansCharging = null,
        )
        assertEquals(-600, ma3)
        assertEquals(-2.4f, w3, 0.01f)
        assertEquals(false, pol3)
    }

    @Test
    fun companionDialogue_generatesWelcomeAndFeatureLines() {
        val cool = LiveDeviceTelemetry(batteryPct = 75, tempC = 33.5f, isPlugged = false)
        val welcomeVi = CompanionDialogue.welcomeLine(
            isVi = true,
            isLsposedActive = true,
            telemetry = cool,
            isReturning = true,
        )
        assertTrue(welcomeVi.contains("chủ nhân", ignoreCase = true))

        val bypassOnVi = CompanionDialogue.featureToggleLine(
            isVi = true,
            featureId = FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE,
            featureTitle = "Bypass Charge",
            category = FeatureCategory.CHARGING,
            enabled = true,
        )
        assertTrue(bypassOnVi.contains("Bypass Charge"))

        val genericOnVi = CompanionDialogue.featureToggleLine(
            isVi = true,
            featureId = "custom_unknown_feature",
            featureTitle = "Chế độ siêu mượt",
            category = FeatureCategory.GAMES,
            enabled = true,
        )
        assertTrue(genericOnVi.contains("Chế độ siêu mượt"))

        val disableEn = CompanionDialogue.featureToggleLine(
            isVi = false,
            featureId = FeatureRegistry.FEATURE_BLOCK_VIVO_OTA,
            featureTitle = "Block OTA",
            category = FeatureCategory.SYSTEM_NETWORK,
            enabled = false,
        )
        assertTrue(disableEn.contains("Block OTA"))

        val tapStatus = CompanionDialogue.tapLine(
            isVi = true,
            mood = CompanionMood.HAPPY,
            telemetry = cool,
            enabledCount = 79,
            strings = VietnameseStrings,
            tapIndex = 1,
        )
        assertTrue(tapStatus.contains("79"))
        assertTrue(CompanionDialogue.dragDropLine(true).isNotBlank())
        assertTrue(CompanionDialogue.longPressLine(true).isNotBlank())
        assertTrue(CompanionDialogue.tailTouchLine(true).contains("đuôi", ignoreCase = true))
        assertTrue(CompanionDialogue.tailTouchLine(false).contains("tail", ignoreCase = true))
        assertTrue(CompanionDialogue.flingLine(true, dizzy = false).isNotBlank())
        assertTrue(CompanionDialogue.flingLine(true, dizzy = true).isNotBlank())
        assertTrue(CompanionDialogue.flingLine(false, dizzy = true).isNotBlank())
    }

    @Test
    fun companionDialogue_hungryHintsNeverDirectlyRevealAuthorOrTapCount() {
        repeat(8) {
            val viHint = CompanionDialogue.hungryLine(isVi = true, includeHint = true)
            val enHint = CompanionDialogue.hungryLine(isVi = false, includeHint = true)
            assertTrue(viHint.isNotBlank())
            assertTrue(enHint.isNotBlank())
            // Must stay subtle/cryptic — never explicitly say "Đoctor", "tác giả", "5 lần", "author", "5 times"
            assertFalse("VI hint leaked direct spoiler: $viHint", viHint.contains("Đoctor", ignoreCase = true))
            assertFalse("VI hint leaked direct spoiler: $viHint", viHint.contains("tác giả", ignoreCase = true))
            assertFalse("VI hint leaked direct spoiler: $viHint", viHint.contains("5 lần", ignoreCase = true))
            assertFalse("EN hint leaked direct spoiler: $enHint", enHint.contains("Doctor", ignoreCase = true))
            assertFalse("EN hint leaked direct spoiler: $enHint", enHint.contains("author", ignoreCase = true))
            assertFalse("EN hint leaked direct spoiler: $enHint", enHint.contains("5 times", ignoreCase = true))
        }
        assertTrue(CompanionDialogue.hungryLine(isVi = true, includeHint = false).isNotBlank())
        assertTrue(CompanionDialogue.fedLine(isVi = true, feedCount = 3, alreadyFull = false).isNotBlank())
        assertTrue(CompanionDialogue.fedLine(isVi = false, feedCount = 1, alreadyFull = true).isNotBlank())
        for (tap in 3..5) {
            assertTrue(CompanionDialogue.secretKnockLine(isVi = true, tapCount = tap).isNotBlank())
            assertTrue(CompanionDialogue.secretKnockLine(isVi = false, tapCount = tap).isNotBlank())
        }
        for (page in 0..4) {
            assertTrue(CompanionDialogue.onboardingPageLine(isVi = true, page = page).isNotBlank())
            assertTrue(CompanionDialogue.onboardingPageLine(isVi = false, page = page).isNotBlank())
        }
    }

    @Test
    fun companionDialogue_coversAllElevenMiniGamesAndSituations() {
        assertTrue(CompanionDialogue.miniGameLine(true, "hub", MiniGameMoodEvent.ENTER_HUB).isNotBlank())
        assertTrue(CompanionDialogue.miniGameLine(false, "hub", MiniGameMoodEvent.ENTER_HUB).isNotBlank())
        for (game in OriginMiniGame.entries) {
            val enterVi = CompanionDialogue.miniGameLine(true, game.id, MiniGameMoodEvent.ENTER_GAME)
            val enterEn = CompanionDialogue.miniGameLine(false, game.id, MiniGameMoodEvent.ENTER_GAME)
            assertTrue("Missing VI enter line for ${game.id}", enterVi.isNotBlank())
            assertTrue("Missing EN enter line for ${game.id}", enterEn.isNotBlank())

            for (kind in listOf(MiniGameMoodEvent.WIN, MiniGameMoodEvent.GAME_OVER, MiniGameMoodEvent.NEW_BEST, MiniGameMoodEvent.MILESTONE)) {
                assertTrue(CompanionDialogue.miniGameLine(true, game.id, kind, value = 42, extra = 15).isNotBlank())
                assertTrue(CompanionDialogue.miniGameLine(false, game.id, kind, value = 42, extra = 15).isNotBlank())
            }
        }
        assertTrue(CompanionDialogue.miniGameLine(true, "solitaire", MiniGameMoodEvent.STUCK).contains("hết nước", ignoreCase = true))
        assertTrue(CompanionDialogue.miniGameLine(true, "solitaire", MiniGameMoodEvent.HINT_USED).isNotBlank())
        assertTrue(CompanionDialogue.miniGameLine(true, "bricks", MiniGameMoodEvent.LIFE_LOST, value = 1).contains("1"))
        assertTrue(CompanionDialogue.miniGameLine(true, "hanoi", MiniGameMoodEvent.WIN, value = 15, extra = 15).contains("HOÀN HẢO"))
    }
}
