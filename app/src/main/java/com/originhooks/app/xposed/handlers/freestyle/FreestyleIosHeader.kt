package com.originhooks.app.xposed.handlers.freestyle

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * iOS 26 Control Center top header: "+" edit button on left, power button on right,
 * active foreground services pill in center, and synchronized status row translation.
 *
 * Uses verified Vivo OriginOS 5 / 6 / 7 view IDs (`qs_header`, `qs_header_inner`,
 * `split_qs_privacy_and_service`, `front_service_text`, `front_service_image`,
 * `vivo_split_qs_status_icons_container`, `first_line_qs_status_icon`).
 */
@SuppressLint("ViewConstructor")
internal class FreestyleIosHeader(
    context: Context,
    private val panel: ViewGroup,
    private val engine: FreestyleControlCenterHook,
) : View(context) {

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pillText = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13.5f * resources.displayMetrics.scaledDensity
        typeface = if (Build.VERSION.SDK_INT >= 28) {
            Typeface.create(Typeface.DEFAULT, 600, false)
        } else {
            Typeface.DEFAULT_BOLD
        }
    }

    private val pillRect = RectF()
    private val tmpLocA = IntArray(2)
    private val tmpLocB = IntArray(2)
    private val tmpOrigin = FloatArray(2)
    private var plusX = 0f
    private var gearX = 0f
    private var powerX = 0f
    private var topY = 0f
    private var pressed = 0
    private var pressT = 0f
    private var shown = 0f
    private var cachedSafeShift = STATUS_SHIFT_DP * density
    private var safeShiftValid = false
    private var lastMetricsForShift: FreestyleControlCenterHook.Metrics? = null
    private var lastText: String? = null
    private var triggeringServicesClick = false

    private var vivoHeader: View? = null
    private var headerInner: View? = null
    private var services: View? = null
    private var servicesText: TextView? = null
    private var servicesIcon: ImageView? = null
    private var statusContainer: View? = null
    private var statusRow: View? = null

    private val preDraw = ViewTreeObserver.OnPreDrawListener {
        enforce()
        true
    }

    init {
        setWillNotDraw(false)
        isClickable = false
        isFocusable = false
    }

    private val rootContainer: ViewGroup?
        get() = panel.parent as? ViewGroup

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        find()
        viewTreeObserver.addOnPreDrawListener(preDraw)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        viewTreeObserver.removeOnPreDrawListener(preDraw)
        restore()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        safeShiftValid = false
    }

    private fun find() {
        val root = rootContainer ?: return
        vivoHeader = engine.findByIdName(root, "qs_header")
        headerInner = engine.findByIdName(root, "qs_header_inner")
        services = engine.findByIdName(root, "split_qs_privacy_and_service")
        servicesText = engine.findByIdName(root, "front_service_text") as? TextView
        servicesIcon = engine.findByIdName(root, "front_service_image") as? ImageView
        statusContainer = engine.findByIdName(root, "vivo_split_qs_status_icons_container")
        statusRow = engine.findByIdName(root, "first_line_qs_status_icon")
        safeShiftValid = false
    }

    private fun enforce() {
        if (visibility != VISIBLE) return
        // Native panel layout can re-add its header views above this
        // overlay on open (stock gear drawn black over our white glyph);
        // stay topmost in the host.
        (parent as? ViewGroup)?.let { host ->
            if (host.indexOfChild(this) != host.childCount - 1) {
                bringToFront()
            }
        }
        if (headerInner == null || statusContainer == null) {
            find()
        }
        val sc = statusContainer
        val splitParent = sc?.parent
        val splitRatio = splitParent?.let { engine.floatField(it, "mRatio") }?.coerceIn(0f, 1f)
        val inNotifShade = splitParent != null &&
            engine.boolField(splitParent, "mShowNsStatusBar") == true &&
            engine.boolField(splitParent, "mShowQsStatusBar") == false

        val statusAlpha = statusRow?.let { sr ->
            if (!sr.isShown) 0f else sr.alpha
        } ?: vivoHeader?.alpha ?: 1f
        val panelAlpha = engine.panelEffectiveAlpha(rootContainer)
        val baseAlpha = (statusAlpha * panelAlpha).coerceIn(0f, 1f)

        // Synchronize statusContainer vertical offset 1:1 with VivoSplitQsStatusBarContainer.mRatio
        // (0 = resting top status bar, 1 = expanded Control Center) so FakeStatusBarView and
        // first_line_qs_status_icon glide smoothly together during open/close instead of jumping
        // when statusRow.alpha crosses Vivo's 0.5/0.7 cross-fade threshold.
        val shiftProgress = when {
            inNotifShade -> 0f
            splitRatio != null -> if (splitRatio < 0.999f) splitRatio else panelAlpha
            else -> baseAlpha
        }
        val headerVisibleAlpha = when {
            inNotifShade -> 0f
            splitRatio != null -> min(panelAlpha, splitRatio)
            else -> baseAlpha
        }

        // Fast-path exit when Control Center is closed/off-screen and already resting at 0.
        if (shiftProgress <= 0.005f && headerVisibleAlpha <= 0.005f && shown <= 0.005f) {
            if (translationY != 0f) translationY = 0f
            if (sc != null && sc.translationY != 0f) sc.translationY = 0f
            return
        }

        headerInner?.let { h ->
            if (h.alpha != 0f) h.alpha = 0f
            if (h.translationX != HIDDEN_TOUCH_SHIFT_PX) h.translationX = HIDDEN_TOUCH_SHIFT_PX
        }
        services?.let { s ->
            if (s.alpha != 0f) s.alpha = 0f
            if (!triggeringServicesClick && s.translationX != HIDDEN_TOUCH_SHIFT_PX) {
                s.translationX = HIDDEN_TOUCH_SHIFT_PX
            }
        }

        val springY = (engine.springFor(0) ?: 0f) * HEADER_SPRING
        if (abs(translationY - springY) > 0.1f) {
            translationY = springY
        }

        if (sc != null) {
            val curMetrics = engine.metrics
            if (curMetrics !== lastMetricsForShift) {
                lastMetricsForShift = curMetrics
                safeShiftValid = false
            }
            // Recompute resting safeShift once when stationary & fully expanded so overscroll
            // springY and open/close transitions never feed back into safeShift calculation.
            if (!safeShiftValid && abs(springY) < 1f && shiftProgress > 0.95f && panelAlpha > 0.95f) {
                val desiredShift = STATUS_SHIFT_DP * density
                val origin = engine.gridOrigin(this, tmpOrigin)
                val anchor = statusRow?.takeIf { it.height > 0 } ?: sc
                cachedSafeShift = if (origin != null && anchor.height > 0) {
                    anchor.getLocationInWindow(tmpLocA)
                    getLocationInWindow(tmpLocB)
                    val baseBottom = (tmpLocA[1] - tmpLocB[1]) - sc.translationY + anchor.height
                    val maxShift = (origin[1] - baseBottom - 8f * density).coerceAtLeast(0f)
                    desiredShift.coerceAtMost(maxShift)
                } else {
                    desiredShift
                }
                safeShiftValid = true
            }
            // Move status bar in 1:1 lockstep with Vivo's vertical mRatio during open/close
            // and with springY during overscroll.
            val targetTy = cachedSafeShift * shiftProgress + springY * shiftProgress
            if (abs(sc.translationY - targetTy) > 0.25f) {
                sc.translationY = targetTy
            }
        }

        val targetShown = (headerVisibleAlpha * (1f - engine.editorAppearProgress())).coerceIn(0f, 1f)
        if (abs(targetShown - shown) > 0.004f) {
            shown = targetShown
            invalidate()
        } else {
            val curText = servicesText?.text?.toString()
            if (curText != lastText) {
                invalidate()
            }
        }
    }

    fun restoreVisuals() {
        headerInner?.let { h ->
            h.alpha = 1f
            h.translationX = 0f
        }
        services?.let { s ->
            s.alpha = 1f
            s.translationX = 0f
        }
        statusContainer?.translationY = 0f
    }

    fun restore() {
        restoreVisuals()
        vivoHeader = null
        headerInner = null
        services = null
        servicesText = null
        servicesIcon = null
        statusContainer = null
        statusRow = null
        safeShiftValid = false
        lastMetricsForShift = null
    }

    override fun onDraw(canvas: Canvas) {
        if (shown <= 0.01f || width <= 0 || height <= 0) return
        val m = engine.metrics
        val origin = engine.gridOrigin(this, tmpOrigin)
        val leftX = origin?.get(0) ?: (38f * density)
        val rightX = if (m != null) leftX + m.gridW else (width - 38f * density)

        val btnR = 15f * density
        val inset = 0.6f * btnR
        plusX = leftX + inset
        gearX = plusX + btnR * 3.4f
        powerX = rightX - inset
        topY = 40f * density

        val alphaInt = (shown * 255f).toInt().coerceIn(0, 255)
        drawHeaderButton(canvas, btnId = 1, cx = plusX, glyph = "add", btnR = btnR, alphaInt = alphaInt)
        drawHeaderButton(canvas, btnId = 4, cx = gearX, glyph = "settings", btnR = btnR, alphaInt = alphaInt)
        drawHeaderButton(canvas, btnId = 2, cx = powerX, glyph = "power_settings_new", btnR = btnR, alphaInt = alphaInt)

        val svc = services
        val svcStr = servicesText?.text?.toString()?.takeIf { it.isNotBlank() && svc != null && svc.visibility == VISIBLE }
        lastText = servicesText?.text?.toString()

        if (svcStr != null) {
            val pillH = 30f * density
            val iconSize = 20f * density
            val maxTextW = ((rightX - leftX) * 0.7f - iconSize - 28f * density).coerceAtLeast(10f)
            val ellipsized = TextUtils.ellipsize(svcStr, pillText, maxTextW, TextUtils.TruncateAt.END).toString()
            val textW = pillText.measureText(ellipsized) + iconSize
            val cy = topY + 32f * density
            val halfW = (textW + 30f * density) / 2f
            val halfH = pillH / 2f
            pillRect.set(width / 2f - halfW, cy - halfH, width / 2f + halfW, cy + halfH)

            val pT = if (pressed == 3) pressT else 0f
            if (pT > 0.01f) {
                fillPaint.color = Color.argb((40f * pT).toInt().coerceIn(0, 255), 255, 255, 255)
                canvas.drawRoundRect(pillRect, halfH, halfH, fillPaint)
            }

            pillText.alpha = alphaInt
            val drawable = servicesIcon?.drawable
            val halfIcon = iconSize / 2f
            val iconCx = pillRect.left + 14f * density + halfIcon
            if (drawable != null) {
                val r = ((iconSize * 0.8f).toInt()) / 2
                drawable.setBounds((iconCx - r).toInt(), (cy - r).toInt(), (iconCx + r).toInt(), (cy + r).toInt())
                drawable.alpha = alphaInt
                drawable.draw(canvas)
            } else {
                FsVectorGlyphs.draw(canvas, "near_me", iconCx, cy, iconSize * 0.85f, (alphaInt shl 24) or 0x000A84FF)
            }
            val textY = cy - (pillText.descent() + pillText.ascent()) / 2f
            canvas.drawText(ellipsized, iconCx + halfIcon + 6f * density, textY, pillText)
        } else {
            pillRect.setEmpty()
        }

        val targetPress = if (pressed != 0) 1f else 0f
        if (abs(pressT - targetPress) <= 0.01f) {
            pressT = targetPress
        } else {
            pressT += (targetPress - pressT) * 0.35f
            postInvalidateOnAnimation()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (shown < 0.5f) return false
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val slop = 26f * density
                pressed = when {
                    hypot((x - plusX).toDouble(), (y - topY).toDouble()) < slop -> 1
                    hypot((x - gearX).toDouble(), (y - topY).toDouble()) < slop -> 4
                    hypot((x - powerX).toDouble(), (y - topY).toDouble()) < slop -> 2
                    !pillRect.isEmpty && pillRect.contains(x, y) -> 3
                    else -> 0
                }
                if (pressed == 0) {
                    return false
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (pressed != 0) {
                    val slop = 32f * density
                    val inside = when (pressed) {
                        1 -> hypot((x - plusX).toDouble(), (y - topY).toDouble()) < slop
                        4 -> hypot((x - gearX).toDouble(), (y - topY).toDouble()) < slop
                        2 -> hypot((x - powerX).toDouble(), (y - topY).toDouble()) < slop
                        3 -> !pillRect.isEmpty && pillRect.contains(x, y)
                        else -> false
                    }
                    if (!inside) {
                        pressed = 0
                        invalidate()
                    }
                }
                return pressed != 0
            }
            MotionEvent.ACTION_UP -> {
                val fired = pressed
                pressed = 0
                invalidate()
                if (fired != 0) performHapticFeedback(1)
                when (fired) {
                    1 -> engine.headerEdit(panel)
                    4 -> engine.openSystemSettings(context)
                    2 -> showPowerMenu()
                    3 -> runCatching {
                        services?.let { s ->
                            // Temporarily restore X offset so dialog launch animations anchor cleanly,
                            // then shift back off-screen so invisible stock services never steal Wi-Fi taps.
                            triggeringServicesClick = true
                            s.translationX = 0f
                            try {
                                s.performClick()
                            } finally {
                                triggeringServicesClick = false
                                s.post {
                                    if (s.alpha == 0f) s.translationX = HIDDEN_TOUCH_SHIFT_PX
                                }
                            }
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = 0
                invalidate()
                return true
            }
        }
        return true
    }

        private fun drawHeaderButton(
            canvas: Canvas,
            btnId: Int,
            cx: Float,
            glyph: String,
            btnR: Float,
            alphaInt: Int,
        ) {
            val pT = if (pressed == btnId) pressT else 0f
            if (pT > 0.01f) {
                fillPaint.color = Color.argb((50f * pT * shown).toInt().coerceIn(0, 255), 255, 255, 255)
                canvas.drawCircle(cx, topY, 1.25f * btnR, fillPaint)
            }
            // Settings gear must stay light in both themes; other header
            // buttons keep the adaptive white-based color.
            val color = (alphaInt shl 24) or 0x00FFFFFF
            FsVectorGlyphs.draw(canvas, glyph, cx, topY, 21f * density * (1f - pT * 0.1f), color)
        }

    private fun hiddenButtonsContain(x: Float, y: Float): Boolean {
        val hidden = headerInner ?: return false
        hidden.getLocationInWindow(tmpLocA)
        getLocationInWindow(tmpLocB)
        val l = (tmpLocA[0] - tmpLocB[0]).toFloat()
        val t = (tmpLocA[1] - tmpLocB[1]).toFloat()
        return x >= l && x <= l + hidden.width && y >= t && y <= t + hidden.height
    }

    private fun showPowerMenu() {
        val opened = runCatching {
            val wmg = Class.forName("android.view.WindowManagerGlobal")
            val wm = wmg.getMethod("getWindowManagerService").invoke(null)
            wm.javaClass.getMethod("showGlobalActions").invoke(wm)
            true
        }.getOrDefault(false)
        if (!opened) {
            runCatching {
                val svc = context.getSystemService("statusbar") ?: return
                svc.javaClass.getMethod("collapsePanels").invoke(svc)
            }
        }
    }

    companion object {
        private const val STATUS_SHIFT_DP = 55f
        private const val HEADER_SPRING = 0.5f
        private const val HIDDEN_TOUCH_SHIFT_PX = -10000f
    }
}
