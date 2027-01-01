package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Extinguish SystemUI Companion (`com.android.systemui`, Dual OriginOS 5/6/7):
 *  1. **Touch Lock Overlay**: transparent full-screen touch absorber mounted while Extinguish
 *     is active so accidental pocket taps never trigger game UI (includes an emergency 5-tap
 *     within 1.8s escape hatch that wakes the screen cleanly).
 *  2. **Floating Control Pill**: optional draggable edge pill (tap = toggle Extinguish with
 *     1s countdown toast, long-press = quick auto-wake timer picker: Off / 5m / 15m / 30m / 60m).
 */
class ExtinguishUiHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val receiverRegistered = AtomicBoolean(false)

    @Volatile private var enabled: Boolean = false
    @Volatile private var touchLockEnabled: Boolean = true
    @Volatile private var floatingBtnEnabled: Boolean = false
    @Volatile private var isExtinguished: Boolean = false
    @Volatile private var hostContext: Context? = null

    private var windowManager: WindowManager? = null
    private var touchLockView: View? = null
    private var floatingView: View? = null
    private var floatingLp: WindowManager.LayoutParams? = null
    private var timerMenuView: View? = null

    private var emergencyTapCount = 0
    private var emergencyFirstTapMs = 0L

    private val stateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                ExtinguishSystemHook.ACTION_STATE -> {
                    val active = intent.getBooleanExtra(ExtinguishSystemHook.EXTRA_ACTIVE, false)
                    mainHandler.post {
                        isExtinguished = active
                        syncOverlays()
                    }
                }
                ExtinguishSystemHook.ACTION_CONTROL -> {
                    var changed = false
                    if (intent.hasExtra(ExtinguishSystemHook.EXTRA_TOUCH_LOCK)) {
                        touchLockEnabled = intent.getBooleanExtra(
                            ExtinguishSystemHook.EXTRA_TOUCH_LOCK,
                            touchLockEnabled,
                        )
                        changed = true
                    }
                    if (intent.hasExtra(ExtinguishSystemHook.EXTRA_FLOATING_BTN)) {
                        floatingBtnEnabled = intent.getBooleanExtra(
                            ExtinguishSystemHook.EXTRA_FLOATING_BTN,
                            floatingBtnEnabled,
                        )
                        changed = true
                    }
                    if (changed) {
                        mainHandler.post { syncOverlays() }
                    }
                }
            }
        }
    }

    fun install(cl: ClassLoader) {
        reloadConfig()
        hookContextBootstrap(cl)
        mainHandler.postDelayed({ tryAttachWithCurrentApp() }, 2000L)
    }

    fun cleanupForHotReload() {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            removeTouchLock()
            removeTimerMenu()
            removeFloatingPill()
        }
        if (receiverRegistered.compareAndSet(true, false)) {
            runCatching { hostContext?.unregisterReceiver(stateReceiver) }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK &&
            key != HookPreferences.KEY_EXTINGUISH_FLOATING_BTN
        ) {
            return
        }
        reloadConfig()
        mainHandler.post {
            if (hostContext == null) tryAttachWithCurrentApp()
            syncOverlays()
        }
    }

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        touchLockEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_TOUCH_LOCK, true)
        }.getOrDefault(true)
        floatingBtnEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_EXTINGUISH_FLOATING_BTN, false)
        }.getOrDefault(false)
    }

    private fun hookContextBootstrap(cl: ClassLoader) {
        runCatching {
            val psbvCls = Class.forName(
                "com.android.systemui.statusbar.phone.PhoneStatusBarView",
                false,
                cl,
            )
            val attach = runCatching { psbvCls.getDeclaredMethod("onAttachedToWindow") }.getOrNull()
                ?: psbvCls.getMethod("onAttachedToWindow")
            attach.isAccessible = true
            module.hook(attach)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val v = chain.thisObject as? View
                    if (v != null && hostContext == null) {
                        val ctx = v.context.applicationContext ?: v.context
                        mainHandler.post { initWithContext(ctx) }
                    }
                    res
                }
        }
    }

    private fun tryAttachWithCurrentApp() {
        if (hostContext != null) {
            syncOverlays()
            return
        }
        val ctx = IslandMediaArt.currentApplication() ?: return
        initWithContext(ctx)
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun initWithContext(ctx: Context) {
        hostContext = ctx
        windowManager = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        if (receiverRegistered.compareAndSet(false, true)) {
            val filter = IntentFilter().apply {
                addAction(ExtinguishSystemHook.ACTION_STATE)
                addAction(ExtinguishSystemHook.ACTION_CONTROL)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) {
                    ctx.registerReceiver(stateReceiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    ctx.registerReceiver(stateReceiver, filter)
                }
            }.onFailure { receiverRegistered.set(false) }
        }
        syncOverlays()
    }

    private fun syncOverlays() {
        if (!enabled) {
            removeTouchLock()
            removeTimerMenu()
            removeFloatingPill()
            return
        }
        if (isExtinguished && touchLockEnabled) {
            ensureTouchLock()
        } else {
            removeTouchLock()
        }
        if (floatingBtnEnabled && !isExtinguished) {
            ensureFloatingPill()
        } else {
            removeTimerMenu()
            removeFloatingPill()
        }
    }

    @SuppressLint("InlinedApi")
    private fun ensureTouchLock() {
        if (touchLockView != null) return
        val ctx = hostContext ?: return
        val wm = windowManager ?: return
        val blocker = object : View(ctx) {
            @SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    val now = SystemClock.uptimeMillis()
                    if (now - emergencyFirstTapMs > 1800L) {
                        emergencyFirstTapMs = now
                        emergencyTapCount = 1
                    } else {
                        emergencyTapCount++
                        if (emergencyTapCount >= 5) {
                            emergencyTapCount = 0
                            sendControl(ctx, "wake", 0L, -1)
                        }
                    }
                }
                return true
            }
        }
        val flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS

        for (type in OVERLAY_TYPES) {
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                type,
                flags,
                PixelFormat.TRANSLUCENT,
            ).apply {
                title = "OriginHooksExtinguishTouchLock"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    layoutInDisplayCutoutMode =
                        WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                }
            }
            if (runCatching { wm.addView(blocker, lp); true }.getOrDefault(false)) {
                touchLockView = blocker
                return
            }
        }
    }

    private fun removeTouchLock() {
        val v = touchLockView ?: return
        touchLockView = null
        emergencyTapCount = 0
        runCatching { windowManager?.removeViewImmediate(v) }
    }

    @SuppressLint("InlinedApi", "ClickableViewAccessibility")
    private fun ensureFloatingPill() {
        if (floatingView != null) return
        val ctx = hostContext ?: return
        val wm = windowManager ?: return
        val dp = ctx.resources.displayMetrics.density
        val sizePx = (42f * dp).toInt()
        val touchSlop = ViewConfiguration.get(ctx).scaledTouchSlop

        val pill = FloatingMoonPillView(ctx)
        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            OVERLAY_TYPES[0],
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (10f * dp).toInt()
            y = (ctx.resources.displayMetrics.heightPixels * 0.42f).toInt()
            title = "OriginHooksExtinguishPill"
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        var longPressed = false
        val longPressRunnable = Runnable {
            if (!dragged) {
                longPressed = true
                showTimerMenu(ctx)
            }
        }

        pill.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = lp.x
                    startY = lp.y
                    dragged = false
                    longPressed = false
                    mainHandler.postDelayed(longPressRunnable, 480L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (ev.rawX - downRawX).toInt()
                    val dy = (ev.rawY - downRawY).toInt()
                    if (!dragged && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragged = true
                        mainHandler.removeCallbacks(longPressRunnable)
                    }
                    if (dragged) {
                        lp.x = (startX - dx).coerceAtLeast(0)
                        lp.y = (startY + dy).coerceIn(0, ctx.resources.displayMetrics.heightPixels - sizePx)
                        runCatching { wm.updateViewLayout(pill, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressRunnable)
                    if (!dragged && !longPressed && ev.actionMasked == MotionEvent.ACTION_UP) {
                        Toast.makeText(ctx, localizedOffToast(), Toast.LENGTH_SHORT).show()
                        sendControl(ctx, "off", 900L, -1)
                    }
                    true
                }
                else -> false
            }
        }

        for (type in OVERLAY_TYPES) {
            lp.type = type
            if (runCatching { wm.addView(pill, lp); true }.getOrDefault(false)) {
                floatingView = pill
                floatingLp = lp
                return
            }
        }
    }

    private fun removeFloatingPill() {
        val v = floatingView ?: return
        floatingView = null
        floatingLp = null
        runCatching { windowManager?.removeViewImmediate(v) }
    }

    @SuppressLint("InlinedApi")
    private fun showTimerMenu(ctx: Context) {
        removeTimerMenu()
        val wm = windowManager ?: return
        val dp = ctx.resources.displayMetrics.density
        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val padH = (10f * dp).toInt()
            val padV = (8f * dp).toInt()
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                setColor(0xE614171F.toInt())
                cornerRadius = 18f * dp
                setStroke((1f * dp).toInt(), 0x44FFFFFF)
            }
        }
        val options = listOf(0 to "Off", 5 to "5m", 15 to "15m", 30 to "30m", 60 to "60m")
        for ((min, label) in options) {
            val tv = TextView(ctx).apply {
                text = label
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                val pH = (10f * dp).toInt()
                val pV = (6f * dp).toInt()
                setPadding(pH, pV, pH, pV)
                setOnClickListener {
                    removeTimerMenu()
                    val msg = if (min == 0) {
                        localizedOffToast()
                    } else {
                        "${localizedOffToast()} ($min min)"
                    }
                    Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
                    sendControl(ctx, "off", 900L, min)
                }
            }
            container.addView(tv)
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            OVERLAY_TYPES[0],
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = (floatingLp?.y ?: (ctx.resources.displayMetrics.heightPixels / 2))
            title = "OriginHooksExtinguishTimer"
        }
        for (type in OVERLAY_TYPES) {
            lp.type = type
            if (runCatching { wm.addView(container, lp); true }.getOrDefault(false)) {
                timerMenuView = container
                mainHandler.postDelayed({ removeTimerMenu() }, 5000L)
                return
            }
        }
    }

    private fun removeTimerMenu() {
        val v = timerMenuView ?: return
        timerMenuView = null
        runCatching { windowManager?.removeViewImmediate(v) }
    }

    private fun sendControl(ctx: Context, cmd: String, delayMs: Long, timerMin: Int) {
        runCatching {
            val intent = Intent(ExtinguishSystemHook.ACTION_CONTROL).apply {
                putExtra(ExtinguishSystemHook.EXTRA_CMD, cmd)
                putExtra(ExtinguishSystemHook.EXTRA_DELAY_MS, delayMs)
                if (timerMin >= 0) {
                    putExtra(ExtinguishSystemHook.EXTRA_TIMER_MIN, timerMin)
                }
            }
            ctx.sendBroadcast(intent)
        }
    }

    private fun localizedOffToast(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Tắt màn chạy ngầm • Bấm Nguồn/Âm lượng để mở"
        "zh" -> "息屏挂机中 • 按电源/音量键亮屏"
        "ru" -> "Экран выключен • Нажмите Питание/Громкость"
        else -> "Extinguishing screen • Press Power/Vol to wake"
    }

    private class FloatingMoonPillView(ctx: Context) : View(ctx) {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xCC161A24.toInt()
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = 0x7738BDF8
            strokeWidth = ctx.resources.displayMetrics.density * 1.4f
        }
        private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.WHITE
            strokeWidth = ctx.resources.displayMetrics.density * 1.9f
            strokeCap = Paint.Cap.ROUND
        }
        private val arcRect = RectF()

        override fun onDraw(canvas: Canvas) {
            val cx = width * 0.5f
            val cy = height * 0.5f
            val r = minOf(width, height) * 0.45f
            canvas.drawCircle(cx, cy, r, bgPaint)
            canvas.drawCircle(cx, cy, r - strokePaint.strokeWidth * 0.5f, strokePaint)

            // Minimal power-off moon icon
            val ir = r * 0.42f
            arcRect.set(cx - ir, cy - ir, cx + ir, cy + ir)
            canvas.drawArc(arcRect, -55f, 290f, false, iconPaint)
            canvas.drawLine(cx, cy - ir * 1.15f, cx, cy - ir * 0.15f, iconPaint)
        }
    }

    companion object {
        private const val TAG = "OriginHooks/ExtinguishUi"
        private val OVERLAY_TYPES = intArrayOf(
            2024, // TYPE_NAVIGATION_BAR_PANEL
            2017, // TYPE_STATUS_BAR_SUB_PANEL
            2015, // TYPE_SECURE_SYSTEM_OVERLAY
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        )
    }
}
