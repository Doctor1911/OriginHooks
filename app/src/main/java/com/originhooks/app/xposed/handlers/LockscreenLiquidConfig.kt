package com.originhooks.app.xposed.handlers

import java.util.Locale

/**
 * Shared configuration, constants, and compact zone serialization for
 * Lockscreen Liquid Theme (OriginOS 7-style Squishy / Water Ripple lockscreen wallpaper).
 *
 * Kept free of Xposed dependencies so both the SystemUI hook and the Compose settings
 * live preview share identical defaults, bounds, and zone parsing.
 */
object LockscreenLiquidConfig {
    const val TAG = "OriginHooks.LockscreenLiquid"

    const val MODE_SQUISHY = "squishy"
    const val MODE_WATER = "water"
    val VALID_MODES = setOf(MODE_SQUISHY, MODE_WATER)

    const val AREA_FULL = "full"
    const val AREA_ZONES = "zones"
    val VALID_AREAS = setOf(AREA_FULL, AREA_ZONES)

    const val MAX_ZONES = 4

    const val STRENGTH_MIN = 30
    const val STRENGTH_MAX = 180
    const val STRENGTH_DEFAULT = 100

    const val BOUNCE_MIN = 30
    const val BOUNCE_MAX = 150
    const val BOUNCE_DEFAULT = 100

    const val RADIUS_MIN = 12
    const val RADIUS_MAX = 45
    const val RADIUS_DEFAULT = 24

    const val SHAKE_SENS_MIN = 30
    const val SHAKE_SENS_MAX = 180
    const val SHAKE_SENS_DEFAULT = 100

    const val AUTO_BOUNCE_INTERVAL_MIN = 15 // 1.5s (in deciseconds)
    const val AUTO_BOUNCE_INTERVAL_MAX = 100 // 10.0s
    const val AUTO_BOUNCE_INTERVAL_DEFAULT = 35 // 3.5s

    const val AUTO_BOUNCE_POWER_MIN = 30
    const val AUTO_BOUNCE_POWER_MAX = 150
    const val AUTO_BOUNCE_POWER_DEFAULT = 85

    const val ZONE_RADIUS_MIN = 0.06f
    const val ZONE_RADIUS_MAX = 0.45f

    const val DEFAULT_ZONES_SPEC = "0.500,0.480,0.200,0.160"

    data class LiquidZone(
        val nx: Float,
        val ny: Float,
        val rx: Float,
        val ry: Float,
    ) {
        fun normalized(): LiquidZone = LiquidZone(
            nx = nx.coerceIn(0.05f, 0.95f),
            ny = ny.coerceIn(0.08f, 0.92f),
            rx = rx.coerceIn(ZONE_RADIUS_MIN, ZONE_RADIUS_MAX),
            ry = ry.coerceIn(ZONE_RADIUS_MIN, ZONE_RADIUS_MAX),
        )
    }

    data class Settings(
        val enabled: Boolean = false,
        val mode: String = MODE_SQUISHY,
        val areaMode: String = AREA_FULL,
        val zones: List<LiquidZone> = defaultZones(),
        val strengthPct: Int = STRENGTH_DEFAULT,
        val bouncePct: Int = BOUNCE_DEFAULT,
        val fullRadiusPct: Int = RADIUS_DEFAULT,
        val shakeEnabled: Boolean = true,
        val shakeSensPct: Int = SHAKE_SENS_DEFAULT,
        val touchCaptureInZones: Boolean = true,
        val autoBounceEnabled: Boolean = false,
        val autoBounceIntervalDs: Int = AUTO_BOUNCE_INTERVAL_DEFAULT,
        val autoBouncePowerPct: Int = AUTO_BOUNCE_POWER_DEFAULT,
    )

    fun defaultZones(): List<LiquidZone> = listOf(
        LiquidZone(0.50f, 0.48f, 0.20f, 0.16f),
    )

    fun parseZones(spec: String?): List<LiquidZone> {
        if (spec.isNullOrBlank()) return defaultZones()
        val out = ArrayList<LiquidZone>(MAX_ZONES)
        for (part in spec.split(';')) {
            if (out.size >= MAX_ZONES) break
            val tokens = part.trim().split(',')
            if (tokens.size < 4) continue
            val nx = tokens[0].toFloatOrNull() ?: continue
            val ny = tokens[1].toFloatOrNull() ?: continue
            val rx = tokens[2].toFloatOrNull() ?: continue
            val ry = tokens[3].toFloatOrNull() ?: continue
            if (!nx.isFinite() || !ny.isFinite() || !rx.isFinite() || !ry.isFinite()) continue
            out.add(LiquidZone(nx, ny, rx, ry).normalized())
        }
        return if (out.isEmpty()) defaultZones() else out
    }

    fun formatZones(zones: List<LiquidZone>): String {
        val safe = if (zones.isEmpty()) defaultZones() else zones.take(MAX_ZONES)
        return safe.joinToString(";") { z ->
            val n = z.normalized()
            String.format(Locale.US, "%.3f,%.3f,%.3f,%.3f", n.nx, n.ny, n.rx, n.ry)
        }
    }
}
