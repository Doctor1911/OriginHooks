package com.originhooks.app.xposed.handlers

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * 2D Damped Harmonic Spring & Analytic Multi-Ripple physics simulation for
 * Lockscreen Liquid Theme.
 *
 * Shared by both `LockscreenLiquidHook` (SystemUI) and `LockscreenLiquidSettingsScreen`
 * (interactive live preview), with fixed-substep semi-implicit Euler integration so
 * 60 / 90 / 120 Hz frame rates remain unconditionally stable and smoothly auto-idle.
 */
class LockscreenLiquidPhysics {

    class ZoneState {
        var cx: Float = 0f
        var cy: Float = 0f
        var rx: Float = 180f
        var ry: Float = 180f
        var dx: Float = 0f
        var dy: Float = 0f
        var vx: Float = 0f
        var vy: Float = 0f
        var sq: Float = 0f
        var vSq: Float = 0f
        var grabbed: Boolean = false
        var targetDx: Float = 0f
        var targetDy: Float = 0f
        var phaseScale: Float = 1f

        fun resetMotion() {
            dx = 0f
            dy = 0f
            vx = 0f
            vy = 0f
            sq = 0f
            vSq = 0f
            grabbed = false
            targetDx = 0f
            targetDy = 0f
        }
    }

    class RippleState {
        var cx: Float = 0f
        var cy: Float = 0f
        var ageSec: Float = 0f
        var amp: Float = 0f

        fun clear() {
            ageSec = 0f
            amp = 0f
        }
    }

    private val zones = Array(LockscreenLiquidConfig.MAX_ZONES) { i ->
        ZoneState().apply {
            // Subtle organic stiffness variation across multi-zone setups
            phaseScale = when (i) {
                0 -> 1.00f
                1 -> 0.94f
                2 -> 1.06f
                else -> 0.97f
            }
        }
    }
    private val ripples = Array(LockscreenLiquidConfig.MAX_ZONES) { RippleState() }
    private var nextRippleSlot = 0

    private var settings = LockscreenLiquidConfig.Settings()
    private var surfaceW = 1080f
    private var surfaceH = 2400f
    private var activeZones = 1

    private var activeTouchZoneIdx = -1
    private var touchDownX = 0f
    private var touchDownY = 0f
    private var lastTouchX = 0f
    private var lastTouchY = 0f
    private var lastTouchMs = 0L
    private var lastRippleSpawnX = 0f
    private var lastRippleSpawnY = 0f
    private var lastRippleSpawnMs = 0L
    private var lastShakeRippleMs = 0L

    var waterWavelengthPx: Float = 120f
        private set
    var waterSpeedPx: Float = 720f
        private set
    var waterDecay: Float = 1.65f
        private set
    var waterRefractPx: Float = 38f
        private set

    fun activeZoneCount(): Int = activeZones
    fun zoneAt(index: Int): ZoneState = zones[index]
    fun rippleAt(index: Int): RippleState = ripples[index]
    fun isZonesMode(): Boolean = settings.areaMode == LockscreenLiquidConfig.AREA_ZONES
    fun currentMode(): String = settings.mode

    fun configure(newSettings: LockscreenLiquidConfig.Settings, width: Float, height: Float) {
        val prevArea = settings.areaMode
        settings = newSettings
        if (width >= 10f && height >= 10f) {
            surfaceW = width
            surfaceH = height
        }
        syncZoneGeometry(resetIfModeChanged = prevArea != newSettings.areaMode)
        updateWaterParams()
    }

    fun updateSurfaceSize(width: Float, height: Float) {
        if (width < 10f || height < 10f) return
        if (abs(width - surfaceW) < 1f && abs(height - surfaceH) < 1f) return
        surfaceW = width
        surfaceH = height
        syncZoneGeometry(resetIfModeChanged = false)
        updateWaterParams()
    }

    private fun updateWaterParams() {
        val minDim = min(surfaceW, surfaceH).coerceAtLeast(320f)
        val strength = settings.strengthPct / 100f
        val bounce = settings.bouncePct / 100f
        waterWavelengthPx = minDim * 0.115f
        waterSpeedPx = minDim * 0.68f
        waterDecay = (2.15f - 0.70f * bounce).coerceIn(0.85f, 2.40f)
        waterRefractPx = minDim * 0.036f * strength
    }

    private fun syncZoneGeometry(resetIfModeChanged: Boolean) {
        if (settings.areaMode == LockscreenLiquidConfig.AREA_ZONES) {
            val list = settings.zones.take(LockscreenLiquidConfig.MAX_ZONES)
            activeZones = list.size.coerceAtLeast(1)
            for (i in 0 until activeZones) {
                val cfg = list[i].normalized()
                val z = zones[i]
                z.cx = cfg.nx * surfaceW
                z.cy = cfg.ny * surfaceH
                z.rx = cfg.rx * surfaceW
                z.ry = cfg.ry * surfaceH
                if (resetIfModeChanged) z.resetMotion()
            }
            for (i in activeZones until LockscreenLiquidConfig.MAX_ZONES) {
                zones[i].resetMotion()
            }
        } else {
            activeZones = 1
            val r = (settings.fullRadiusPct / 100f) * min(surfaceW, surfaceH)
            val z0 = zones[0]
            if (resetIfModeChanged || z0.cx <= 0f || z0.cy <= 0f) {
                z0.cx = surfaceW * 0.5f
                z0.cy = surfaceH * 0.48f
            }
            z0.rx = r
            z0.ry = r
            if (resetIfModeChanged) z0.resetMotion()
            for (i in 1 until LockscreenLiquidConfig.MAX_ZONES) {
                zones[i].resetMotion()
            }
        }
    }

    /**
     * Returns index of hotspot containing `(screenX, screenY)` (with generous 1.25x hit margin),
     * or -1 if outside all zones.
     */
    fun hitTestZone(screenX: Float, screenY: Float): Int {
        if (!isZonesMode()) return 0
        var bestIdx = -1
        var bestDist2 = Float.MAX_VALUE
        for (i in 0 until activeZones) {
            val z = zones[i]
            val nx = (screenX - z.cx) / max(z.rx * 1.25f, 16f)
            val ny = (screenY - z.cy) / max(z.ry * 1.25f, 16f)
            val d2 = nx * nx + ny * ny
            if (d2 <= 1.0f && d2 < bestDist2) {
                bestDist2 = d2
                bestIdx = i
            }
        }
        return bestIdx
    }

    /**
     * Handles pointer down. Returns true if an effect was triggered (so caller should wake up
     * the render loop).
     */
    fun onTouchDown(screenX: Float, screenY: Float, nowMs: Long): Boolean {
        touchDownX = screenX
        touchDownY = screenY
        lastTouchX = screenX
        lastTouchY = screenY
        lastTouchMs = nowMs

        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) {
            val hit = if (isZonesMode()) hitTestZone(screenX, screenY) else 0
            if (hit < 0) return false
            spawnRipple(screenX, screenY, 1.0f, nowMs)
            return true
        }

        val strength = settings.strengthPct / 100f
        if (isZonesMode()) {
            val hit = hitTestZone(screenX, screenY)
            activeTouchZoneIdx = hit
            if (hit < 0) return false
            val z = zones[hit]
            z.grabbed = true
            z.targetDx = 0f
            z.targetDy = 0f
            // Crisp tactile poke indent on initial touch
            z.vSq -= 2.4f * strength
            return true
        } else {
            val z0 = zones[0]
            activeTouchZoneIdx = 0
            val r = (settings.fullRadiusPct / 100f) * min(surfaceW, surfaceH)
            // Keep existing residual velocity damped when jumping to a new touch location
            val distMoved = hypot(screenX - z0.cx, screenY - z0.cy)
            if (distMoved > r * 0.6f) {
                z0.dx *= 0.25f
                z0.dy *= 0.25f
                z0.vx *= 0.25f
                z0.vy *= 0.25f
            }
            z0.cx = screenX
            z0.cy = screenY
            z0.rx = r
            z0.ry = r
            z0.grabbed = true
            z0.targetDx = 0f
            z0.targetDy = 0f
            z0.vSq -= 2.4f * strength
            return true
        }
    }

    /**
     * Handles pointer move. Returns true if physics state changed.
     */
    fun onTouchMove(screenX: Float, screenY: Float, nowMs: Long): Boolean {
        val dtSec = ((nowMs - lastTouchMs).coerceIn(4L, 50L)) / 1000f
        val stepDx = screenX - lastTouchX
        val stepDy = screenY - lastTouchY
        lastTouchX = screenX
        lastTouchY = screenY
        lastTouchMs = nowMs

        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) {
            if (isZonesMode() && hitTestZone(screenX, screenY) < 0) return false
            val movedSinceSpawn = hypot(screenX - lastRippleSpawnX, screenY - lastRippleSpawnY)
            val minStep = min(surfaceW, surfaceH) * 0.085f
            if (movedSinceSpawn >= minStep && (nowMs - lastRippleSpawnMs) >= 75L) {
                spawnRipple(screenX, screenY, 0.72f, nowMs)
                return true
            }
            return false
        }

        val idx = activeTouchZoneIdx
        if (idx < 0 || idx >= activeZones) return false
        val z = zones[idx]
        val strength = settings.strengthPct / 100f
        val maxPull = min(z.rx, z.ry) * (0.62f * strength).coerceIn(0.25f, 1.05f)
        val rawDx = (screenX - touchDownX) * 0.78f * strength
        val rawDy = (screenY - touchDownY) * 0.78f * strength
        val rawMag = hypot(rawDx, rawDy)
        if (rawMag > 0.001f) {
            val softMag = maxPull * tanh((rawMag / max(maxPull, 1f)).toDouble()).toFloat()
            val scale = softMag / rawMag
            z.targetDx = rawDx * scale
            z.targetDy = rawDy * scale
        } else {
            z.targetDx = 0f
            z.targetDy = 0f
        }
        // Feed subtle drag momentum so quick flicks snap harder on release
        val vLimit = maxPull * 12f
        val instVx = (stepDx / dtSec).coerceIn(-vLimit, vLimit)
        val instVy = (stepDy / dtSec).coerceIn(-vLimit, vLimit)
        z.vx = z.vx * 0.55f + instVx * 0.45f
        z.vy = z.vy * 0.55f + instVy * 0.45f
        return true
    }

    /**
     * Releases active grab so the elastic spring rebounds freely.
     */
    fun onTouchUp(nowMs: Long): Boolean {
        val idx = activeTouchZoneIdx
        activeTouchZoneIdx = -1
        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) return false
        if (idx < 0 || idx >= activeZones) return false
        val z = zones[idx]
        if (!z.grabbed) return false
        z.grabbed = false
        z.targetDx = 0f
        z.targetDy = 0f
        // If it was a short tap/poke with tiny drag, add a lively upward-outward rebound
        val dragMag = hypot(lastTouchX - touchDownX, lastTouchY - touchDownY)
        val strength = settings.strengthPct / 100f
        if (dragMag < 24f) {
            z.vSq += 3.2f * strength
            z.vy += min(z.rx, z.ry) * 0.75f * strength
        } else {
            // Boost release velocity slightly for satisfying "duang" snap-back
            val boost = (0.75f + 0.35f * (settings.bouncePct / 100f))
            z.vx *= boost
            z.vy *= boost
            z.vSq += 1.4f * strength
        }
        lastTouchMs = nowMs
        return true
    }

    /**
     * Feeds linear acceleration (m/s^2) from accelerometer / linear-acceleration sensor.
     * Returns true if impulse exceeded deadzone and woke up the simulation.
     */
    fun onLinearAcceleration(ax: Float, ay: Float, az: Float, nowMs: Long): Boolean {
        if (!settings.shakeEnabled) return false
        val mag = sqrt(ax * ax + ay * ay + az * az)
        if (mag < 1.35f) return false

        val sens = settings.shakeSensPct / 100f
        val strength = settings.strengthPct / 100f

        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) {
            if (mag < 3.6f || (nowMs - lastShakeRippleMs) < 220L) return false
            lastShakeRippleMs = nowMs
            val amp = ((mag - 2.5f) / 10f * sens).coerceIn(0.35f, 1.15f)
            if (isZonesMode()) {
                for (i in 0 until activeZones) {
                    spawnRipple(zones[i].cx, zones[i].cy, amp, nowMs)
                }
            } else {
                val rx = (surfaceW * 0.5f + (-ax * 22f)).coerceIn(surfaceW * 0.18f, surfaceW * 0.82f)
                val ry = (surfaceH * 0.48f + (ay * 22f)).coerceIn(surfaceH * 0.20f, surfaceH * 0.80f)
                spawnRipple(rx, ry, amp, nowMs)
            }
            return true
        }

        // In full mode, recenter gracefully if currently idle before wobbling
        if (!isZonesMode() && isAtRest()) {
            zones[0].cx = surfaceW * 0.5f
            zones[0].cy = surfaceH * 0.48f
        }

        val gain = 36f * sens * strength
        var woke = false
        for (i in 0 until activeZones) {
            val z = zones[i]
            if (z.grabbed) continue
            val maxV = min(z.rx, z.ry) * 14f
            // Screen X is opposite to physical right-acceleration of phone frame; Y is inverted on screen
            z.vx = (z.vx - ax * gain * z.phaseScale).coerceIn(-maxV, maxV)
            z.vy = (z.vy + ay * gain * z.phaseScale).coerceIn(-maxV, maxV)
            if (abs(az) > 1.8f) {
                z.vSq = (z.vSq + az * 0.28f * sens * strength).coerceIn(-9f, 9f)
            }
            woke = true
        }
        return woke
    }

    /**
     * Triggers an automatic elastic bounce pulse on the active/designated hotspot zone(s)
     * (or a gentle water ripple from each zone center in Water mode).
     */
    fun triggerAutoBounce(pulseIndex: Int, nowMs: Long): Boolean {
        val power = (settings.autoBouncePowerPct / 100f) * (settings.strengthPct / 100f)
        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) {
            val amp = (0.52f * power).coerceIn(0.25f, 1.05f)
            if (isZonesMode()) {
                for (i in 0 until activeZones) {
                    spawnRipple(zones[i].cx, zones[i].cy, amp, nowMs)
                }
            } else {
                spawnRipple(surfaceW * 0.5f, surfaceH * 0.48f, amp, nowMs)
            }
            return true
        }

        if (!isZonesMode() && isAtRest()) {
            zones[0].cx = surfaceW * 0.5f
            zones[0].cy = surfaceH * 0.48f
        }

        var woke = false
        for (i in 0 until activeZones) {
            val z = zones[i]
            if (z.grabbed) continue
            val scale = min(z.rx, z.ry)
            val maxV = scale * 13f
            val dirX = if ((pulseIndex + i) % 2 == 0) 1f else -1f
            val jitter = if (i % 2 == 0) 1.0f else 0.88f
            z.vx = (z.vx + dirX * scale * 2.2f * power * jitter).coerceIn(-maxV, maxV)
            z.vy = (z.vy - scale * 5.4f * power * jitter).coerceIn(-maxV, maxV)
            z.vSq = (z.vSq + 4.4f * power * jitter).coerceIn(-9f, 9f)
            woke = true
        }
        return woke
    }

    private fun spawnRipple(cx: Float, cy: Float, amp: Float, nowMs: Long) {
        val slot = ripples[nextRippleSlot]
        nextRippleSlot = (nextRippleSlot + 1) % ripples.size
        slot.cx = cx
        slot.cy = cy
        slot.ageSec = 0f
        slot.amp = amp.coerceIn(0.2f, 1.25f)
        lastRippleSpawnX = cx
        lastRippleSpawnY = cy
        lastRippleSpawnMs = nowMs
    }

    /**
     * Advances simulation by `dtSec` (clamped to prevent huge jumps after stalls).
     * Returns true while still animating, false when completely at rest.
     */
    fun step(dtSecRaw: Float): Boolean {
        val dtTotal = dtSecRaw.coerceIn(0.001f, 0.05f)
        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) {
            var anyAlive = false
            for (r in ripples) {
                if (r.amp <= 0.002f) continue
                r.ageSec += dtTotal
                val effectiveAmp = r.amp * kotlin.math.exp((-r.ageSec * waterDecay).toDouble()).toFloat()
                if (effectiveAmp < 0.004f || r.ageSec > 3.2f) {
                    r.clear()
                } else {
                    anyAlive = true
                }
            }
            return anyAlive
        }

        val bounceNorm = ((settings.bouncePct - LockscreenLiquidConfig.BOUNCE_MIN).toFloat() /
            (LockscreenLiquidConfig.BOUNCE_MAX - LockscreenLiquidConfig.BOUNCE_MIN).toFloat())
            .coerceIn(0f, 1f)
        // Natural angular frequency omega (rad/s) & damping ratio zeta
        // Higher bounce = softer damping (more "duang duang" rebounds)
        val baseOmega = 15.5f + 4.5f * bounceNorm
        val freeZeta = 0.40f - 0.31f * bounceNorm // 0.40 (firm) -> 0.18 (default) -> 0.09 (super jiggly)
        val sqOmega = baseOmega * 1.15f
        val sqZeta = (freeZeta * 1.15f).coerceIn(0.10f, 0.48f)

        // Two substeps guarantee stability even on 60Hz frames with high stiffness
        val subSteps = if (dtTotal > 0.012f) 2 else 1
        val dt = dtTotal / subSteps

        var anyMoving = false
        for (i in 0 until activeZones) {
            val z = zones[i]
            val omega = baseOmega * z.phaseScale
            val maxDisp = min(z.rx, z.ry) * 1.15f

            repeat(subSteps) {
                if (z.grabbed) {
                    // Tightly damped follow spring while finger drags the jelly
                    val followOmega = 28f
                    val followC = 2f * 0.88f * followOmega
                    val ax = followOmega * followOmega * (z.targetDx - z.dx) - followC * z.vx
                    val ay = followOmega * followOmega * (z.targetDy - z.dy) - followC * z.vy
                    z.vx += ax * dt
                    z.vy += ay * dt
                    z.dx = (z.dx + z.vx * dt).coerceIn(-maxDisp, maxDisp)
                    z.dy = (z.dy + z.vy * dt).coerceIn(-maxDisp, maxDisp)
                } else {
                    val k = omega * omega
                    val c = 2f * freeZeta * omega
                    val ax = -k * z.dx - c * z.vx
                    val ay = -k * z.dy - c * z.vy
                    z.vx += ax * dt
                    z.vy += ay * dt
                    z.dx = (z.dx + z.vx * dt).coerceIn(-maxDisp, maxDisp)
                    z.dy = (z.dy + z.vy * dt).coerceIn(-maxDisp, maxDisp)
                }

                // Radial poke/bulge spring
                val sqAcc = -(sqOmega * sqOmega) * z.sq - (2f * sqZeta * sqOmega) * z.vSq
                z.vSq += sqAcc * dt
                z.sq = (z.sq + z.vSq * dt).coerceIn(-0.65f, 0.65f)
            }

            if (z.grabbed || !isZoneAtRest(z)) {
                anyMoving = true
            } else {
                z.resetMotion()
            }
        }
        return anyMoving
    }

    private fun isZoneAtRest(z: ZoneState): Boolean {
        return abs(z.dx) < 0.25f &&
            abs(z.dy) < 0.25f &&
            abs(z.vx) < 1.8f &&
            abs(z.vy) < 1.8f &&
            abs(z.sq) < 0.003f &&
            abs(z.vSq) < 0.025f
    }

    fun isAtRest(): Boolean {
        if (settings.mode == LockscreenLiquidConfig.MODE_WATER) {
            return ripples.all { it.amp <= 0.002f }
        }
        for (i in 0 until activeZones) {
            val z = zones[i]
            if (z.grabbed || !isZoneAtRest(z)) return false
        }
        return true
    }

    fun reset() {
        activeTouchZoneIdx = -1
        for (z in zones) z.resetMotion()
        for (r in ripples) r.clear()
    }
}
