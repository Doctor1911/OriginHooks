package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import io.github.libxposed.api.XposedInterface
import kotlin.math.roundToInt

/**
 * Lightweight, click-through SystemUI overlay rendering a smooth scrolling marquee strip
 * right below the status bar WITHOUT expanding status bar height or altering app insets.
 *
 * Dual OriginOS 5 (API 35) & OriginOS 6 (API 36) compatible:
 * - Uses SystemUI's privileged WindowManager overlay (TYPE_NAVIGATION_BAR_PANEL -> fallback ladder).
 * - Multi-phrase rotation (one non-blank line per phrase), RTL or LTR direction.
 * - Auto-hides on lockscreen (Keyguard) and pauses VSync animation when screen is OFF.
 * - Remains visible in landscape / fullscreen games & videos with display cutout support.
 */
internal class StatusBarMarqueeOverlay(
    private val module: XposedInterface,
    private val statusBarHeightProvider: () -> Int,
    private val tintColorProvider: () -> Int,
    private val customTypefaceProvider: () -> Typeface? = { null },
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var hostContext: Context? = null
    @Volatile private var featureEnabled: Boolean = false
    @Volatile private var marqueeEnabled: Boolean = false
    @Volatile private var rawText: String = ""
    @Volatile private var phrases: List<String> = emptyList()
    @Volatile private var direction: String = HookPreferences.SB_MARQUEE_DIR_RTL
    @Volatile private var speedDpPerSec: Int = 35
    @Volatile private var textSp: Int = 11
    @Volatile private var fontWeight: Int = 600
    @Volatile private var offsetYDp: Int = 0
    @Volatile private var alphaPct: Int = 95
    @Volatile private var colorHex: String = ""
    @Volatile private var rgbMode: String = HookPreferences.SB_RGB_OFF
    @Volatile private var rgbSpeed: Int = 5
    @Volatile private var showInLandscape: Boolean = true
    @Volatile private var showInGame: Boolean = true
    @Volatile private var tornDown: Boolean = false
    @Volatile private var screenInteractive: Boolean = true
    @Volatile private var keyguardHiddenHint: Boolean = false

    private var windowManager: WindowManager? = null
    private var marqueeView: MarqueeStripView? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var receiverRegistered: Boolean = false
    private var gameModeObserverRegistered: Boolean = false
    private var lastTintColor: Int = Color.WHITE

    private val gameModeObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            if (!tornDown) {
                updateVisibilityAndAnimation()
            }
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (tornDown) return
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    mainHandler.post { updateVisibilityAndAnimation() }
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenInteractive = true
                    mainHandler.post { updateVisibilityAndAnimation() }
                    mainHandler.postDelayed({
                        if (!tornDown) updateVisibilityAndAnimation()
                    }, 220L)
                }
                Intent.ACTION_USER_PRESENT -> {
                    screenInteractive = true
                    keyguardHiddenHint = true
                    mainHandler.post { updateVisibilityAndAnimation() }
                }
                Intent.ACTION_CONFIGURATION_CHANGED -> {
                    mainHandler.post {
                        updateWindowLayout()
                        updateVisibilityAndAnimation()
                    }
                }
            }
        }
    }

    fun isMarqueePrefKey(key: String?): Boolean {
        if (key == null) return true
        return key == HookPreferences.KEY_SB_MARQUEE_ENABLED ||
            key == HookPreferences.KEY_SB_MARQUEE_TEXT ||
            key == HookPreferences.KEY_SB_MARQUEE_DIRECTION ||
            key == HookPreferences.KEY_SB_MARQUEE_SPEED_DP ||
            key == HookPreferences.KEY_SB_MARQUEE_TEXT_SP ||
            key == HookPreferences.KEY_SB_MARQUEE_FONT_WEIGHT ||
            key == HookPreferences.KEY_SB_MARQUEE_OFFSET_Y_DP ||
            key == HookPreferences.KEY_SB_MARQUEE_ALPHA_PCT ||
            key == HookPreferences.KEY_SB_MARQUEE_COLOR_HEX ||
            key == HookPreferences.KEY_SB_MARQUEE_RGB_MODE ||
            key == HookPreferences.KEY_SB_MARQUEE_RGB_SPEED ||
            key == HookPreferences.KEY_SB_MARQUEE_SHOW_LANDSCAPE ||
            key == HookPreferences.KEY_SB_MARQUEE_SHOW_IN_GAME
    }

    fun reloadConfig(prefs: SharedPreferences?, mainFeatureEnabled: Boolean) {
        featureEnabled = mainFeatureEnabled
        if (prefs == null) {
            marqueeEnabled = false
            phrases = emptyList()
            return
        }
        marqueeEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_MARQUEE_ENABLED, false)
        }.getOrDefault(false)
        val newText = runCatching {
            prefs.getString(HookPreferences.KEY_SB_MARQUEE_TEXT, "")
        }.getOrNull().orEmpty()
        if (newText != rawText || phrases.isEmpty()) {
            rawText = newText
            phrases = newText
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toList()
        }
        direction = runCatching {
            val d = prefs.getString(HookPreferences.KEY_SB_MARQUEE_DIRECTION, HookPreferences.SB_MARQUEE_DIR_RTL)
            if (d == HookPreferences.SB_MARQUEE_DIR_LTR) HookPreferences.SB_MARQUEE_DIR_LTR else HookPreferences.SB_MARQUEE_DIR_RTL
        }.getOrDefault(HookPreferences.SB_MARQUEE_DIR_RTL)
        speedDpPerSec = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_MARQUEE_SPEED_DP, 35)
        }.getOrDefault(35).coerceIn(5, 150)
        textSp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_MARQUEE_TEXT_SP, 11)
        }.getOrDefault(11).coerceIn(8, 18)
        fontWeight = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_MARQUEE_FONT_WEIGHT, 600)
        }.getOrDefault(600).coerceIn(200, 900)
        offsetYDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_MARQUEE_OFFSET_Y_DP, 0)
        }.getOrDefault(0).coerceIn(-16, 40)
        alphaPct = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_MARQUEE_ALPHA_PCT, 95)
        }.getOrDefault(95).coerceIn(30, 100)
        colorHex = runCatching {
            HookPreferences.normalizeColorHex(
                prefs.getString(HookPreferences.KEY_SB_MARQUEE_COLOR_HEX, "").orEmpty(),
            )
        }.getOrDefault("")
        rgbMode = runCatching {
            val raw = prefs.getString(HookPreferences.KEY_SB_MARQUEE_RGB_MODE, HookPreferences.SB_RGB_OFF)
            if (raw == HookPreferences.SB_RGB_AUTO) HookPreferences.SB_RGB_AUTO else HookPreferences.SB_RGB_OFF
        }.getOrDefault(HookPreferences.SB_RGB_OFF)
        rgbSpeed = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_MARQUEE_RGB_SPEED, 5)
        }.getOrDefault(5).coerceIn(1, 10)
        showInLandscape = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_MARQUEE_SHOW_LANDSCAPE, true)
        }.getOrDefault(true)
        showInGame = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_MARQUEE_SHOW_IN_GAME, true)
        }.getOrDefault(true)
    }

    fun attachOrUpdate(ctx: Context?) {
        if (tornDown) return
        if (ctx != null) {
            hostContext = ctx.applicationContext ?: ctx
        }
        mainHandler.post {
            if (tornDown) return@post
            syncOverlayState()
        }
    }

    fun onTintUpdated(tintColor: Int) {
        if (tornDown || tintColor == 0 || tintColor == lastTintColor) return
        lastTintColor = tintColor
        if (colorHex.isEmpty() && rgbMode == HookPreferences.SB_RGB_OFF) {
            marqueeView?.applyStyle(rebuildPaint = false)
        }
    }

    fun onStatusBarLayoutChanged() {
        if (tornDown || marqueeView == null) return
        mainHandler.post {
            if (!tornDown) {
                updateWindowLayout()
                updateVisibilityAndAnimation()
            }
        }
    }

    fun onKeyguardStatusBarVisible(visible: Boolean) {
        if (tornDown || marqueeView == null) return
        keyguardHiddenHint = !visible
        mainHandler.post {
            if (!tornDown) updateVisibilityAndAnimation()
        }
    }

    fun cleanupForHotReload() {
        tornDown = true
        mainHandler.removeCallbacksAndMessages(null)
        val ctx = hostContext
        val detachAction = Runnable {
            unregisterReceiverIfNeeded(ctx)
            removeOverlayView()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            detachAction.run()
        } else {
            mainHandler.post(detachAction)
        }
    }

    private fun shouldExist(): Boolean =
        !tornDown && featureEnabled && marqueeEnabled && phrases.isNotEmpty()

    private fun syncOverlayState() {
        val ctx = hostContext ?: return
        if (!shouldExist()) {
            unregisterReceiverIfNeeded(ctx)
            removeOverlayView()
            return
        }

        registerReceiverIfNeeded(ctx)

        val existing = marqueeView
        if (existing == null) {
            createAndAttachOverlayView(ctx)
        } else {
            existing.applyStyle(rebuildPaint = true)
            updateWindowLayout()
        }
        updateVisibilityAndAnimation()
    }

    private fun registerReceiverIfNeeded(ctx: Context) {
        if (!receiverRegistered) {
            runCatching {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                screenInteractive = pm?.isInteractive ?: true
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_CONFIGURATION_CHANGED)
                }
                ctx.registerReceiver(screenReceiver, filter)
                receiverRegistered = true
            }
        }
        if (!gameModeObserverRegistered) {
            runCatching {
                ctx.contentResolver.registerContentObserver(
                    Settings.System.getUriFor("is_game_mode"),
                    false,
                    gameModeObserver,
                )
                gameModeObserverRegistered = true
            }
        }
    }

    private fun unregisterReceiverIfNeeded(ctx: Context?) {
        if (receiverRegistered && ctx != null) {
            runCatching { ctx.unregisterReceiver(screenReceiver) }
            receiverRegistered = false
        }
        if (gameModeObserverRegistered && ctx != null) {
            runCatching { ctx.contentResolver.unregisterContentObserver(gameModeObserver) }
            gameModeObserverRegistered = false
        }
    }

    @SuppressLint("InlinedApi")
    private fun createAndAttachOverlayView(ctx: Context) {
        val wm = (ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager) ?: return
        windowManager = wm

        val view = MarqueeStripView(ctx)
        view.applyStyle(rebuildPaint = true)
        val stripHeight = computeStripHeightPx(ctx)
        val yPos = computeTargetYPx(ctx)

        val candidateTypes = intArrayOf(
            2024, // TYPE_NAVIGATION_BAR_PANEL (SystemUI privileged, floats above apps & games)
            2017, // TYPE_STATUS_BAR_SUB_PANEL
            2015, // TYPE_SECURE_SYSTEM_OVERLAY
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        )

        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        for (type in candidateTypes) {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                stripHeight,
                type,
                baseFlags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = 0
                y = yPos
                title = "OriginHooksMarquee"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            val added = runCatching {
                wm.addView(view, lp)
                true
            }.getOrDefault(false)
            if (added) {
                marqueeView = view
                layoutParams = lp
                module.log(Log.INFO, TAG, "Attached status bar marquee overlay (type=$type y=$yPos h=$stripHeight)")
                return
            }
        }
        module.log(Log.WARN, TAG, "Failed to attach marquee overlay with all window types")
    }

    private fun updateWindowLayout() {
        val ctx = hostContext ?: return
        val wm = windowManager ?: return
        val view = marqueeView ?: return
        val lp = layoutParams ?: return
        val newY = computeTargetYPx(ctx)
        val newH = computeStripHeightPx(ctx)
        if (lp.y != newY || lp.height != newH) {
            lp.y = newY
            lp.height = newH
            runCatching { wm.updateViewLayout(view, lp) }
        }
    }

    private fun removeOverlayView() {
        val view = marqueeView
        val wm = windowManager
        marqueeView = null
        layoutParams = null
        if (view != null) {
            view.stopAnimation()
            if (wm != null) {
                runCatching { wm.removeViewImmediate(view) }
            }
        }
    }

    private fun updateVisibilityAndAnimation() {
        val ctx = hostContext ?: return
        val view = marqueeView ?: return
        val locked = isKeyguardLocked(ctx)
        val isLandscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val inGame = !showInGame && isGameModeActive(ctx)
        val allowedByLandscape = showInLandscape || !isLandscape
        val shouldShow = shouldExist() && screenInteractive && !locked && allowedByLandscape && !inGame
        if (shouldShow) {
            if (view.visibility != View.VISIBLE) {
                view.visibility = View.VISIBLE
            }
            view.startAnimation()
        } else {
            view.stopAnimation()
            if (view.visibility != View.GONE) {
                view.visibility = View.GONE
            }
        }
    }

    private fun isGameModeActive(ctx: Context): Boolean = runCatching {
        Settings.System.getInt(ctx.contentResolver, "is_game_mode", 0) == 1
    }.getOrDefault(false)

    private fun isKeyguardLocked(ctx: Context): Boolean = runCatching {
        val km = ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        km?.isKeyguardLocked == true
    }.getOrDefault(false)

    private fun computeStripHeightPx(ctx: Context): Int {
        val density = ctx.resources.displayMetrics.density
        val scaledDensity = ctx.resources.displayMetrics.scaledDensity
        val textPx = textSp * scaledDensity
        return (textPx * 1.55f + 6f * density).roundToInt().coerceAtLeast((18f * density).roundToInt())
    }

    @SuppressLint("DiscouragedApi")
    private fun computeTargetYPx(ctx: Context): Int {
        val density = ctx.resources.displayMetrics.density
        val liveSbHeight = statusBarHeightProvider()
        val baseHeight = if (liveSbHeight > 0) {
            liveSbHeight
        } else {
            val isLandscape = ctx.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            val dimenName = if (isLandscape) "status_bar_height_landscape" else "status_bar_height"
            val id = ctx.resources.getIdentifier(dimenName, "dimen", "android")
                .takeIf { it != 0 }
                ?: ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
            if (id != 0) {
                runCatching { ctx.resources.getDimensionPixelSize(id) }.getOrDefault((32f * density).roundToInt())
            } else {
                (32f * density).roundToInt()
            }
        }
        return (baseHeight + offsetYDp * density).roundToInt().coerceAtLeast(0)
    }

    private inner class MarqueeStripView(ctx: Context) : View(ctx) {
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        private val shaderMatrix = Matrix()
        private var rainbowShader: LinearGradient? = null
        private var rainbowWavePx: Float = 0f
        private var rgbShiftPx: Float = 0f

        private var phraseIndex: Int = 0
        private var currentPhrase: String = ""
        private var currentPhraseWidth: Float = 0f
        private var scrollXPos: Float = Float.NaN
        private var lastDirection: String = HookPreferences.SB_MARQUEE_DIR_RTL

        private var animRunning: Boolean = false
        private var lastFrameNanos: Long = 0L

        private val frameCallback = object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                if (!animRunning || tornDown) return
                val dt = if (lastFrameNanos == 0L) {
                    0.016f
                } else {
                    ((frameTimeNanos - lastFrameNanos) / 1_000_000_000.0f).coerceIn(0f, 0.05f)
                }
                lastFrameNanos = frameTimeNanos

                val w = width.toFloat()
                if (w > 0f && phrases.isNotEmpty()) {
                    ensurePhraseReady(w)
                    val speedPx = speedDpPerSec * resources.displayMetrics.density
                    if (direction == HookPreferences.SB_MARQUEE_DIR_LTR) {
                        scrollXPos += speedPx * dt
                        if (scrollXPos > w) {
                            advancePhrase(w)
                        }
                    } else {
                        scrollXPos -= speedPx * dt
                        if (scrollXPos + currentPhraseWidth < 0f) {
                            advancePhrase(w)
                        }
                    }

                    if (rgbMode == HookPreferences.SB_RGB_AUTO && rainbowWavePx > 0f) {
                        val rgbPxPerSec = (10f + rgbSpeed * 26f) * resources.displayMetrics.density
                        rgbShiftPx = (rgbShiftPx + rgbPxPerSec * dt) % rainbowWavePx
                    }
                    invalidate()
                }

                if (animRunning && !tornDown) {
                    Choreographer.getInstance().postFrameCallback(this)
                }
            }
        }

        init {
            setWillNotDraw(false)
            isClickable = false
            isFocusable = false
        }

        fun applyStyle(rebuildPaint: Boolean) {
            val density = resources.displayMetrics.density
            val scaledDensity = resources.displayMetrics.scaledDensity
            if (rebuildPaint) {
                textPaint.textSize = textSp * scaledDensity
                val baseTf = customTypefaceProvider() ?: Typeface.DEFAULT
                textPaint.typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    Typeface.create(baseTf, fontWeight.coerceIn(200, 900), false)
                } else {
                    if (fontWeight >= 600) Typeface.create(baseTf, Typeface.BOLD) else baseTf
                }
            }

            val resolvedTint = tintColorProvider().takeIf { it != 0 } ?: lastTintColor
            val resolvedColor = if (colorHex.isNotEmpty()) {
                runCatching { Color.parseColor(colorHex) }.getOrDefault(resolvedTint)
            } else {
                resolvedTint
            }

            if (rgbMode == HookPreferences.SB_RGB_AUTO) {
                ensureRainbowShader()
                textPaint.shader = rainbowShader
                textPaint.color = Color.WHITE
                textPaint.setShadowLayer(1.6f * density, 0f, 0.8f * density, 0x99000000.toInt())
            } else {
                textPaint.shader = null
                textPaint.color = resolvedColor
                val lum = (0.299 * Color.red(resolvedColor) +
                    0.587 * Color.green(resolvedColor) +
                    0.114 * Color.blue(resolvedColor)) / 255.0
                val shadowColor = if (lum < 0.42) 0x88FFFFFF.toInt() else 0xAA000000.toInt()
                textPaint.setShadowLayer(1.6f * density, 0f, 0.8f * density, shadowColor)
            }
            textPaint.alpha = (alphaPct * 255 / 100).coerceIn(76, 255)

            if (lastDirection != direction) {
                lastDirection = direction
                scrollXPos = Float.NaN
            }
            val activePhrases = phrases
            if (activePhrases.isNotEmpty()) {
                phraseIndex %= activePhrases.size
                currentPhrase = activePhrases[phraseIndex]
                currentPhraseWidth = textPaint.measureText(currentPhrase)
            } else {
                currentPhrase = ""
                currentPhraseWidth = 0f
            }
            invalidate()
        }

        private fun ensureRainbowShader() {
            val desiredWave = (width.takeIf { it > 0 }?.toFloat() ?: (360f * resources.displayMetrics.density)) * 0.85f
            if (rainbowShader == null || kotlin.math.abs(desiredWave - rainbowWavePx) > 8f) {
                rainbowWavePx = desiredWave.coerceAtLeast(180f)
                rainbowShader = LinearGradient(
                    0f,
                    0f,
                    rainbowWavePx,
                    0f,
                    RAINBOW_COLORS,
                    null,
                    Shader.TileMode.REPEAT,
                )
            }
        }

        private fun ensurePhraseReady(viewWidth: Float) {
            val activePhrases = phrases
            if (activePhrases.isEmpty()) return
            if (phraseIndex >= activePhrases.size) {
                phraseIndex = 0
            }
            val expected = activePhrases[phraseIndex]
            if (expected != currentPhrase) {
                currentPhrase = expected
                currentPhraseWidth = textPaint.measureText(currentPhrase)
            }
            if (scrollXPos.isNaN()) {
                scrollXPos = if (direction == HookPreferences.SB_MARQUEE_DIR_LTR) {
                    -currentPhraseWidth
                } else {
                    viewWidth
                }
            }
        }

        private fun advancePhrase(viewWidth: Float) {
            val activePhrases = phrases
            if (activePhrases.isEmpty()) return
            phraseIndex = (phraseIndex + 1) % activePhrases.size
            currentPhrase = activePhrases[phraseIndex]
            currentPhraseWidth = textPaint.measureText(currentPhrase)
            scrollXPos = if (direction == HookPreferences.SB_MARQUEE_DIR_LTR) {
                -currentPhraseWidth
            } else {
                viewWidth
            }
        }

        fun startAnimation() {
            if (animRunning || tornDown) return
            animRunning = true
            lastFrameNanos = 0L
            Choreographer.getInstance().postFrameCallback(frameCallback)
        }

        fun stopAnimation() {
            if (!animRunning) return
            animRunning = false
            lastFrameNanos = 0L
            Choreographer.getInstance().removeFrameCallback(frameCallback)
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (rgbMode == HookPreferences.SB_RGB_AUTO) {
                rainbowShader = null
                ensureRainbowShader()
                textPaint.shader = rainbowShader
            }
            if (w > 0 && scrollXPos.isNaN() && phrases.isNotEmpty()) {
                ensurePhraseReady(w.toFloat())
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (currentPhrase.isEmpty() || scrollXPos.isNaN()) return
            if (rgbMode == HookPreferences.SB_RGB_AUTO) {
                ensureRainbowShader()
                rainbowShader?.let { shader ->
                    shaderMatrix.setTranslate(rgbShiftPx, 0f)
                    shader.setLocalMatrix(shaderMatrix)
                    textPaint.shader = shader
                }
            }
            val fm = textPaint.fontMetrics
            val baseline = (height - (fm.descent + fm.ascent)) * 0.5f
            canvas.drawText(currentPhrase, scrollXPos, baseline, textPaint)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/SbMarquee"
        private val RAINBOW_COLORS = intArrayOf(
            0xFFFF3366.toInt(),
            0xFFFF9922.toInt(),
            0xFFFFEE33.toInt(),
            0xFF33EE66.toInt(),
            0xFF22DDFF.toInt(),
            0xFF5577FF.toInt(),
            0xFFCC44FF.toInt(),
            0xFFFF3366.toInt(),
        )
    }
}
