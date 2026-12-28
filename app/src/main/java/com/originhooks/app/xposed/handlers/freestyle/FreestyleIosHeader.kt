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
    private var plusX = 0f
    private var powerX = 0f
    private var topY = 0f
    private var pressed = 0
    private var pressT = 0f
    private var shown = 0f
    private var cachedSafeShift = STATUS_SHIFT_DP * density
    private var lastText: String? = null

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

    private fun find() {
        val root = rootContainer ?: return
        vivoHeader = engine.findByIdName(root, "qs_header")
        headerInner = engine.findByIdName(root, "qs_header_inner")
        services = engine.findByIdName(root, "split_qs_privacy_and_service")
        servicesText = engine.findByIdName(root, "front_service_text") as? TextView
        servicesIcon = engine.findByIdName(root, "front_service_image") as? ImageView
        statusContainer = engine.findByIdName(root, "vivo_split_qs_status_icons_container")
        statusRow = engine.findByIdName(root, "first_line_qs_status_icon")
    }

    private fun enforce() {
        if (headerInner == null || statusContainer == null) {
            find()
        }
        headerInner?.let { h ->
            if (h.alpha != 0f) h.alpha = 0f
        }
        services?.let { s ->
            if (s.alpha != 0f) s.alpha = 0f
        }
        val statusAlpha = statusRow?.let { sr ->
            sr.alpha * if (sr.isShown) 1f else 0f
        } ?: vivoHeader?.alpha ?: 1f
        val panelAlpha = engine.panelEffectiveAlpha(rootContainer)
        val baseAlpha = (statusAlpha * panelAlpha).coerceIn(0f, 1f)

        val springY = (engine.springFor(0) ?: 0f) * HEADER_SPRING
        if (translationY != springY) {
            translationY = springY
        }

        statusContainer?.let { sc ->
            // Recompute resting safeShift only when stationary & fully expanded so overscroll
            // springY and open/close fades never feed back into safeShift calculation.
            if (abs(springY) < 1f && baseAlpha > 0.95f) {
                val desiredShift = STATUS_SHIFT_DP * density
                val origin = engine.gridOrigin(this)
                val anchor = statusRow?.takeIf { it.height > 0 } ?: sc
                cachedSafeShift = if (origin != null && anchor.height > 0) {
                    val anchorLoc = IntArray(2)
                    val selfLoc = IntArray(2)
                    anchor.getLocationInWindow(anchorLoc)
                    getLocationInWindow(selfLoc)
                    val baseBottom = (anchorLoc[1] - selfLoc[1]) - sc.translationY + anchor.height
                    val maxShift = (origin[1] - baseBottom - 8f * density).coerceAtLeast(0f)
                    desiredShift.coerceAtMost(maxShift)
                } else {
                    desiredShift
                }
            }
            // Move status bar in 1:1 lockstep with '+' / power / services pill during overscroll,
            // and glide cleanly back to 0 when Control Center opens/closes to prevent duplication.
            val targetTy = cachedSafeShift * baseAlpha + springY
            if (abs(sc.translationY - targetTy) > 0.5f) {
                sc.translationY = targetTy
            }
        }

        val targetShown = baseAlpha * if (engine.isEditorOpen()) 0f else 1f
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

    fun restore() {
        headerInner?.alpha = 1f
        services?.alpha = 1f
        statusContainer?.translationY = 0f
        vivoHeader = null
        headerInner = null
        services = null
        servicesText = null
        servicesIcon = null
        statusContainer = null
        statusRow = null
    }

    override fun onDraw(canvas: Canvas) {
        if (shown <= 0.01f || width <= 0 || height <= 0) return
        val m = engine.metrics
        val origin = engine.gridOrigin(this)
        val leftX = origin?.get(0) ?: (38f * density)
        val rightX = if (m != null) leftX + m.gridW else (width - 38f * density)

        val btnR = 15f * density
        val inset = 0.6f * btnR
        plusX = leftX + inset
        powerX = rightX - inset
        topY = 40f * density

        val alphaInt = (shown * 255f).toInt().coerceIn(0, 255)
        val positions = floatArrayOf(plusX, powerX)
        val glyphs = arrayOf("add", "power_settings_new")
        for (i in 0..1) {
            val btnId = i + 1
            val cx = positions[i]
            val pT = if (pressed == btnId) pressT else 0f
            if (pT > 0.01f) {
                fillPaint.color = Color.argb((50f * pT * shown).toInt().coerceIn(0, 255), 255, 255, 255)
                canvas.drawCircle(cx, topY, 1.25f * btnR, fillPaint)
            }
            val color = (alphaInt shl 24) or 0x00FFFFFF
            FsVectorGlyphs.draw(canvas, glyphs[i], cx, topY, 21f * density * (1f - pT * 0.1f), color)
        }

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
                    hypot((x - powerX).toDouble(), (y - topY).toDouble()) < slop -> 2
                    !pillRect.isEmpty && pillRect.contains(x, y) -> 3
                    else -> 0
                }
                if (pressed == 0) {
                    return hiddenButtonsContain(x, y)
                }
                invalidate()
                return true
            }
            MotionEvent.ACTION_UP -> {
                val fired = pressed
                pressed = 0
                invalidate()
                if (fired != 0) performHapticFeedback(1)
                when (fired) {
                    1 -> engine.headerEdit(panel)
                    2 -> showPowerMenu()
                    3 -> runCatching { services?.performClick() }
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

    private fun hiddenButtonsContain(x: Float, y: Float): Boolean {
        val hidden = headerInner ?: return false
        val a = IntArray(2)
        val b = IntArray(2)
        hidden.getLocationInWindow(a)
        getLocationInWindow(b)
        val l = (a[0] - b[0]).toFloat()
        val t = (a[1] - b[1]).toFloat()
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
    }
}
