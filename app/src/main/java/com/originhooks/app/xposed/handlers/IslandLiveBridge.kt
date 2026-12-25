package com.originhooks.app.xposed.handlers

import android.graphics.Color

/**
 * Lightweight in-process state bus shared between Atomic Island hooks
 * ([IslandGlowHook], [IslandLyricStripHook], [IslandMusicWaveRealHook]) running in SystemUI.
 */
internal object IslandLiveBridge {
    @Volatile var primaryColor: Int = Color.parseColor("#38BDF8")
    @Volatile var secondaryColor: Int = Color.parseColor("#A855F7")
    @Volatile var hasCustomAccent: Boolean = false

    @Volatile var islandState: Int = 0 // 0=hidden, 1..3=collapsed pill, 4=expanded card
    @Volatile var islandBottomPx: Int = 0
    @Volatile var lastUpdateMs: Long = 0L

    // Live music beat & playback state shared between IslandMusicWaveView and IslandGlowHook
    @Volatile var musicPlaying: Boolean = false
    @Volatile var lastMusicBeatMs: Long = 0L
    @Volatile var beatEnergy: Float = 0.45f
    @Volatile private var smoothColor: Int = Color.parseColor("#38BDF8")
    @Volatile private var lastColorStepMs: Long = 0L

    fun updateAccent(c1: Int, c2: Int) {
        if (c1 == 0 && c2 == 0) return
        val safe1 = if (c1 != 0) brightenIfDark(c1) else brightenIfDark(c2)
        val safe2 = if (c2 != 0) brightenIfDark(c2) else safe1
        primaryColor = safe1
        secondaryColor = safe2
        hasCustomAccent = true
    }

    fun updateMusicBeat(playing: Boolean, energy: Float, color: Int = 0) {
        musicPlaying = playing
        lastMusicBeatMs = android.os.SystemClock.uptimeMillis()
        beatEnergy = (beatEnergy * 0.65f + energy.coerceIn(0f, 1f) * 0.35f)
        if (color != 0 && (color and 0x00FFFFFF) != 0) {
            updateAccent(color, secondaryColor)
        }
    }

    fun isMusicActiveRecently(nowUptimeMs: Long = android.os.SystemClock.uptimeMillis()): Boolean =
        musicPlaying || (nowUptimeMs - lastMusicBeatMs) < 2500L

    fun animatedPrimaryColor(nowUptimeMs: Long = android.os.SystemClock.uptimeMillis()): Int {
        val target = primaryColor
        val cur = smoothColor
        if (cur == target) return target
        val dt = (if (lastColorStepMs > 0L) nowUptimeMs - lastColorStepMs else 16L).coerceIn(1L, 100L)
        lastColorStepMs = nowUptimeMs
        val alpha = (1.0 - kotlin.math.exp(-dt / 250.0)).toFloat().coerceIn(0.02f, 1f)
        val r = (Color.red(cur) + (Color.red(target) - Color.red(cur)) * alpha).toInt()
        val g = (Color.green(cur) + (Color.green(target) - Color.green(cur)) * alpha).toInt()
        val b = (Color.blue(cur) + (Color.blue(target) - Color.blue(cur)) * alpha).toInt()
        val blended = if (kotlin.math.abs(r - Color.red(target)) <= 1 &&
            kotlin.math.abs(g - Color.green(target)) <= 1 &&
            kotlin.math.abs(b - Color.blue(target)) <= 1
        ) target else Color.rgb(r, g, b)
        smoothColor = blended
        return blended
    }

    fun updateIslandGeometry(state: Int, bottomPx: Int) {
        islandState = state
        if (bottomPx > 0) {
            islandBottomPx = bottomPx
        }
        lastUpdateMs = System.currentTimeMillis()
    }

    fun isIslandExpanded(): Boolean = islandState == 4

    fun brightenIfDark(color: Int): Int {
        val hsv = FloatArray(3)
        Color.colorToHSV(color or (0xFF shl 24), hsv)
        if (hsv[1] < 0.25f) hsv[1] = 0.55f
        if (hsv[2] < 0.65f) hsv[2] = 0.88f
        return Color.HSVToColor(0xFF, hsv)
    }
}
