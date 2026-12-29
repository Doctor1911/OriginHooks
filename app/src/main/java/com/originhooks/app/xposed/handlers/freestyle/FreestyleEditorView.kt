package com.originhooks.app.xposed.handlers.freestyle

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.SystemClock
import android.text.TextPaint
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.window.OnBackInvokedCallback
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Full-screen iOS-style live Freestyle Control Center layout editor.
 * Supports corner drag-to-resize, drag-to-reorder with live spring reflow,
 * top-left minus badge removal, Reset, Done, and bottom "+ Add a Control" sheet.
 */
@SuppressLint("ViewConstructor")
internal class FreestyleEditorView(
    context: Context,
    private val panel: ViewGroup,
    private val engine: FreestyleControlCenterHook,
) : FrameLayout(context) {

    private enum class Mode { NONE, BADGE, BODY, RESIZE, DRAG, EMPTY, SCROLL }
    private class Shown(val item: FreestyleControlCenterHook.Item, val rect: RectF, val radius: Float)

    private val density = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * density

    private var appear = 0f
    private var appearAnim: ValueAnimator? = null
    private var closing = false
    internal val isClosing: Boolean get() = closing

    private val badgeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xF04A4A4E.toInt() }
    private val badgeRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x41FFFFFF
    }
    private val badgeBar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val liftPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = Color.WHITE
    }
    private val liftGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        color = 0x55FFFFFF
    }

    private val rect = RectF()
    private val arcRect = RectF()
    private val tmpSelfLoc = IntArray(2)
    private val tmpFixedLoc = IntArray(2)
    private val tmpCustomLoc = IntArray(2)
    private val tmpOrigin = FloatArray(2)

    private val doneBtn = ChromeButton(context, FsText.done, bold = true, elevated = false) { close(save = true) }
    private val resetBtn = ChromeButton(context, FsText.reset, bold = false, elevated = false) {
        engine.reset()
        haptic(0)
        positionsDirty = true
        invalidate()
    }
    private val addBtn = ChromeButton(context, "+  ${FsText.addControl}", bold = true, elevated = true) { openGallery() }
    private val chromeButtons = arrayOf(doneBtn, resetBtn, addBtn)

    private val bottomScrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var lastScrimH = -1
    private var lastScrimBottomInset = -1

    private var gallery: FreestyleGalleryView? = null
    private var header: View? = null
    private var cachedEditIcon: View? = null
    private var cachedScroller: View? = null
    private var headerAlpha = 1f
    private var backCallback: Any? = null

    private var shown: List<Shown> = emptyList()
    @Volatile
    private var positionsDirty = true
    private var openedAt = SystemClock.uptimeMillis()
    private val slop = ViewConfiguration.get(context).scaledTouchSlop

    private var mode = Mode.NONE
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var touched: FreestyleControlCenterHook.Item? = null
    private var pressedBadge: String? = null
    private var dragSpec: String? = null
    private var resizeSpec: String? = null
    private val dragBase = RectF()
    private var resizeBaseW = 0f
    private var resizeBaseH = 0f
    private var lastReorder = 0L

    private val watchdog = object : Runnable {
        override fun run() {
            if (closing) return
            if (!panel.isShown || !isAttachedToWindow || panel.alpha < 0.05f) {
                close(save = true)
            } else {
                postDelayed(this, 400L)
            }
        }
    }

    init {
        setWillNotDraw(false)
        isClickable = true
        isFocusableInTouchMode = true
        clipChildren = false
        addView(doneBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(resetBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(addBtn, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
    }

    fun markPositionsDirty() {
        positionsDirty = true
    }

    fun open() {
        post { registerBack() }
        val parentVg = panel.parent as? ViewGroup
        header = parentVg?.let { engine.findByIdName(it, "qs_header") }
        cachedEditIcon = parentVg?.let { engine.findByIdName(it, "vivo_icon_edit") }
            ?: panel.rootView?.let { engine.findByIdName(it, "vivo_icon_edit") }
        cachedScroller = findScroller()
        headerAlpha = header?.alpha ?: 1f
        positionsDirty = true
        openedAt = SystemClock.uptimeMillis()
        requestFocus()
        haptic(0)
        animateAppear(1f, 260L, DecelerateInterpolator(1.6f), null)
        post(watchdog)
    }

    fun close(save: Boolean, immediate: Boolean = false) {
        if (closing) {
            if (immediate) {
                removeCallbacks(watchdog)
                unregisterBack()
                engine.endDrag()
                appearAnim?.cancel()
                appearAnim = null
                for (btn in chromeButtons) btn.animate().cancel()
                finishDetach()
            }
            return
        }
        closing = true
        removeCallbacks(watchdog)
        unregisterBack()
        engine.endDrag()
        gallery?.dismiss(true)
        gallery = null
        engine.editorClosing(this, save)
        if (immediate) {
            appearAnim?.cancel()
            appearAnim = null
            for (btn in chromeButtons) btn.animate().cancel()
            finishDetach()
            return
        }
        animateAppear(0f, 200L, DecelerateInterpolator(1.4f)) { finishDetach() }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility != VISIBLE && !closing) {
            close(save = true, immediate = true)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(watchdog)
        unregisterBack()
        engine.endDrag()
        appearAnim?.cancel()
        appearAnim = null
        super.onDetachedFromWindow()
    }

    private fun finishDetach() {
        engine.setEditorAppear(0f)
        engine.editorClosed(this)
        header?.alpha = headerAlpha
        (parent as? ViewGroup)?.removeView(this)
    }

    private fun registerBack() {
        if (Build.VERSION.SDK_INT < 33) return
        runCatching {
            val disp = findOnBackInvokedDispatcher() ?: return
            val cb = OnBackInvokedCallback {
                val g = gallery
                if (g != null) g.dismiss(false) else close(save = true)
            }
            disp.registerOnBackInvokedCallback(1_000_000, cb)
            backCallback = cb
        }
    }

    private fun unregisterBack() {
        if (Build.VERSION.SDK_INT < 33) return
        val cb = backCallback as? OnBackInvokedCallback ?: return
        runCatching { findOnBackInvokedDispatcher()?.unregisterOnBackInvokedCallback(cb) }
        backCallback = null
    }

    private fun animateAppear(to: Float, duration: Long, interpolator: TimeInterpolator, end: (() -> Unit)?) {
        appearAnim?.cancel()
        val va = ValueAnimator.ofFloat(appear, to)
        va.duration = duration
        va.interpolator = interpolator
        va.addUpdateListener {
            appear = it.animatedValue as Float
            val clamped = appear.coerceIn(0f, 1f)
            engine.setEditorAppear(clamped)
            header?.alpha = headerAlpha * (1f - clamped)
            val s = 0.88f + clamped * 0.12f
            for (btn in chromeButtons) {
                btn.alpha = clamped
                btn.scaleX = s
                btn.scaleY = s
            }
            invalidate()
        }
        if (end != null) {
            va.addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) {
                    cancelled = true
                }
                override fun onAnimationEnd(animation: Animator) {
                    if (!cancelled) end()
                }
            })
        }
        appearAnim = va
        va.start()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.action == KeyEvent.ACTION_UP) {
                val g = gallery
                if (g != null) g.dismiss(false) else close(save = true)
            }
            return true
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        positionsDirty = true
        val origin = engine.gridOrigin(this, tmpOrigin)
        val m = engine.metrics
        val gx = origin?.get(0) ?: dp(38f)
        val gr = if (m != null) gx + m.gridW else width - dp(38f)

        val editIcon = cachedEditIcon
        var topY = dp(96f)
        if (editIcon != null && editIcon.height > 0 && editIcon.isAttachedToWindow) {
            editIcon.getLocationInWindow(tmpFixedLoc)
            getLocationInWindow(tmpSelfLoc)
            topY = (tmpFixedLoc[1] - tmpSelfLoc[1]) + editIcon.height / 2f
        }
        val chromeY = if (engine.isIosStyle) dp(46f) else topY - dp(16f)

        place(doneBtn, min(width - dp(14f), gr + dp(14f)) - doneBtn.measuredWidth, chromeY)
        place(resetBtn, max(dp(14f), gx - dp(14f)), chromeY)
        val bottomInset = rootWindowInsets?.systemWindowInsetBottom ?: 0
        place(addBtn, (width - addBtn.measuredWidth) / 2f, height - bottomInset - dp(38f))
        gallery?.layout(0, 0, width, height)
    }

    private fun place(v: View, x: Float, cy: Float) {
        val l = x.toInt()
        val t = (cy - v.measuredHeight / 2f).toInt()
        v.layout(l, t, l + v.measuredWidth, t + v.measuredHeight)
        v.pivotX = v.measuredWidth / 2f
        v.pivotY = v.measuredHeight / 2f
    }

    private fun collect(): List<Shown> {
        val items = engine.items()
        if (items.isEmpty()) return emptyList()
        val fixed = engine.fixedGrid()
        val custom = engine.customGrid()
        getLocationInWindow(tmpSelfLoc)
        val hasFixed = fixed != null && fixed.isAttachedToWindow
        val hasCustom = custom != null && custom.isAttachedToWindow
        if (hasFixed) fixed!!.getLocationInWindow(tmpFixedLoc)
        if (hasCustom) custom!!.getLocationInWindow(tmpCustomLoc)
        val fOffX = tmpFixedLoc[0] - tmpSelfLoc[0]
        val fOffY = tmpFixedLoc[1] - tmpSelfLoc[1]
        val cOffX = tmpCustomLoc[0] - tmpSelfLoc[0]
        val cOffY = tmpCustomLoc[1] - tmpSelfLoc[1]

        val out = ArrayList<Shown>(items.size)
        for (i in 0 until items.size) {
            val item = items[i]
            val v = item.view
            if (v.width < 2 || v.height < 2 || !v.isAttachedToWindow) continue
            val p = v.parent as? View ?: continue
            val offX: Int
            val offY: Int
            if (hasFixed && p === fixed) {
                offX = fOffX
                offY = fOffY
            } else if (hasCustom && p === custom) {
                offX = cOffX
                offY = cOffY
            } else {
                val rf = RectF()
                if (engine.rectIn(item, this, rf) && rf.width() >= 2f && rf.height() >= 2f) {
                    out.add(Shown(item, rf, engine.cornerRadius(item, rf.width(), rf.height())))
                }
                continue
            }
            val l = offX + v.left + v.translationX
            val t = offY + v.top + v.translationY
            val w = v.width.toFloat()
            val h = v.height.toFloat()
            out.add(Shown(item, RectF(l, t, l + w, t + h), engine.cornerRadius(item, w, h)))
        }
        return out
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (positionsDirty || shown.isEmpty()) {
            shown = collect()
            positionsDirty = false
        }
        if (appear <= 0.001f) return
        val cell = engine.metrics?.cell?.toFloat() ?: dp(56f)
        val now = SystemClock.uptimeMillis()

        for (idx in 0 until shown.size) {
            val s = shown[idx]
            val pop = popFor(idx, now)
            if (pop <= 0.001f) continue
            val rad = s.radius
            val r = s.rect
            val isDrag = s.item.spec == dragSpec

            outlinePaint.strokeWidth = dp(1.1f)
            outlinePaint.alpha = (if (isDrag) 0 else (58f * pop).toInt()).coerceIn(0, 255)
            canvas.drawRoundRect(r, rad, rad, outlinePaint)

            if (isDrag) {
                liftGlowPaint.strokeWidth = dp(5.5f)
                canvas.drawRoundRect(r, rad, rad, liftGlowPaint)
                liftPaint.strokeWidth = dp(2f)
                liftPaint.alpha = 220
                canvas.drawRoundRect(r, rad, rad, liftPaint)
            }

            // Bottom-right corner resize arc handle
            if (s.item.sizes.size > 1 && !isDrag) {
                handlePaint.strokeWidth = dp(if (resizeSpec == s.item.spec) 4.6f else 3.6f)
                handlePaint.alpha = (235f * pop).toInt().coerceIn(0, 255)
                val inset = -handlePaint.strokeWidth * 0.2f
                val d2 = 2f * rad
                arcRect.set(r.right - d2 - inset, r.bottom - d2 - inset, r.right + inset, r.bottom + inset)
                val sweep = if (rad < min(r.width(), r.height()) / 2f - 1f || abs(r.width() - r.height()) >= 2f) 56f else 44f
                canvas.drawArc(arcRect, 45f - sweep / 2f, sweep, false, handlePaint)
            }

            // Top-left minus remove badge
            if (!isDrag) {
                val off = 0.2929f * rad
                val bx = r.left + off
                val by = r.top + off
                val br = 0.135f * cell * pop * if (pressedBadge == s.item.spec) 0.86f else 1f
                badgeFill.alpha = (240f * pop.coerceIn(0f, 1f)).toInt()
                canvas.drawCircle(bx, by, br, badgeFill)
                badgeRing.strokeWidth = dp(0.8f)
                canvas.drawCircle(bx, by, br, badgeRing)
                val bw = 0.48f * br
                val bh = 0.09f * br
                rect.set(bx - bw, by - bh, bx + bw, by + bh)
                canvas.drawRoundRect(rect, bh, bh, badgeBar)
            }
        }

        // Soft bottom gradient scrim so the floating "+ Add a Control" capsule separates cleanly
        // from the last row of tiles instead of clashing over bright tile resize handles.
        if (gallery == null && height > 0) {
            val bottomInset = rootWindowInsets?.systemWindowInsetBottom ?: 0
            val scrimH = (bottomInset + dp(104f)).toInt()
            if (height != lastScrimH || bottomInset != lastScrimBottomInset) {
                lastScrimH = height
                lastScrimBottomInset = bottomInset
                bottomScrimPaint.shader = android.graphics.LinearGradient(
                    0f,
                    (height - scrimH).toFloat(),
                    0f,
                    height.toFloat(),
                    intArrayOf(0x00000000, 0x99000000.toInt(), 0xD8000000.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    android.graphics.Shader.TileMode.CLAMP,
                )
            }
            bottomScrimPaint.alpha = (255f * appear.coerceIn(0f, 1f)).toInt()
            canvas.drawRect(0f, (height - scrimH).toFloat(), width.toFloat(), height.toFloat(), bottomScrimPaint)
        }

        val popEndMs = (220f * (1f + min((shown.size - 1).coerceAtLeast(0) * 0.005f, 0.08f))).toLong() + 32L
        if (!closing && (appear < 1f || now - openedAt < popEndMs || dragSpec != null || resizeSpec != null)) {
            postInvalidateOnAnimation()
        }
    }

    private fun popFor(index: Int, now: Long): Float {
        if (closing) return appear.coerceIn(0f, 1f)
        val delay = min(index * 0.005f, 0.08f)
        val t = (((now - openedAt) / 220f) - delay).coerceIn(0f, 1f) - 1f
        val overshoot = t * t * (2.2f * t + 1.2f) + 1f
        return (overshoot * appear.coerceIn(0f, 1f)).coerceAtLeast(0f)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (closing) return true
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x; downY = y; lastY = y
                mode = Mode.EMPTY
                touched = null
                val cell = engine.metrics?.cell?.toFloat() ?: dp(56f)
                for (s in shown.asReversed()) {
                    val off = s.radius * 0.2929f
                    if (hypot((x - (s.rect.left + off)).toDouble(), (y - (s.rect.top + off)).toDouble()) < 0.26f * cell) {
                        mode = Mode.BADGE
                        touched = s.item
                        pressedBadge = s.item.spec
                        invalidate()
                        break
                    }
                    if (s.item.sizes.size > 1 &&
                        hypot((x - (s.rect.right - off)).toDouble(), (y - (s.rect.bottom - off)).toDouble()) < 0.32f * cell
                    ) {
                        mode = Mode.RESIZE
                        touched = s.item
                        resizeSpec = s.item.spec
                        resizeBaseW = s.rect.width()
                        resizeBaseH = s.rect.height()
                        haptic(1)
                        break
                    }
                }
                if (mode == Mode.EMPTY) {
                    for (s in shown.asReversed()) {
                        if (s.rect.contains(x, y)) {
                            mode = Mode.BODY
                            touched = s.item
                            break
                        }
                    }
                }
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val movedFar = hypot((x - downX).toDouble(), (y - downY).toDouble()) > slop
                when (mode) {
                    Mode.BODY -> if (movedFar) startDrag()
                    Mode.EMPTY -> if (movedFar) mode = Mode.SCROLL
                    Mode.BADGE -> if (movedFar) {
                        mode = Mode.SCROLL
                        pressedBadge = null
                        invalidate()
                    }
                    else -> Unit
                }
                when (mode) {
                    Mode.DRAG -> drag(x, y)
                    Mode.RESIZE -> resize(x, y)
                    Mode.SCROLL -> scroll(y - lastY)
                    else -> Unit
                }
                lastY = y
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                val isUp = event.actionMasked == MotionEvent.ACTION_UP
                when (mode) {
                    Mode.EMPTY -> if (isUp) close(save = true)
                    Mode.BADGE -> if (isUp) touched?.let {
                        haptic(0)
                        engine.remove(it)
                    }
                    Mode.DRAG -> {
                        engine.endDrag()
                        dragSpec = null
                        haptic(1)
                    }
                    Mode.RESIZE -> resizeSpec = null
                    else -> Unit
                }
                pressedBadge = null
                mode = Mode.NONE
                invalidate()
            }
        }
        return true
    }

    private fun startDrag() {
        val item = touched ?: return
        val base = engine.gridRect(item.spec) ?: return
        mode = Mode.DRAG
        dragSpec = item.spec
        dragBase.set(base)
        engine.startDrag(item.spec)
        haptic(0)
    }

    private fun drag(x: Float, y: Float) {
        val spec = dragSpec ?: return
        engine.dragBy(x - downX, y - downY, dragBase)
        val now = SystemClock.uptimeMillis()
        if (now - lastReorder < 110L) return
        val m = engine.metrics ?: return
        val draggedSize = engine.targetSize(spec) ?: return
        val others = engine.visibleOrder().filter { it != spec }

        val cx = dragBase.centerX() + (x - downX)
        val cy = dragBase.centerY() + (y - downY)
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        for (idx in 0..others.size) {
            val candidate = ArrayList<Pair<String, FsSize>>(others.size + 1)
            for (i in 0 until idx) {
                val s = others[i]
                candidate.add(s to (engine.targetSize(s) ?: FsSize.S1x1))
            }
            candidate.add(spec to draggedSize)
            for (i in idx until others.size) {
                val s = others[i]
                candidate.add(s to (engine.targetSize(s) ?: FsSize.S1x1))
            }
            val cell = FsGrid.pack(candidate).first[spec] ?: continue
            val tx = m.x(cell.col) + m.w(cell.size.w) / 2f
            val ty = m.y(cell.row) + m.h(cell.size.h) / 2f
            val dist = hypot((tx - cx).toDouble(), (ty - cy).toDouble()).toFloat()
            if (dist < bestDist - 0.5f) {
                bestDist = dist
                bestIdx = idx
            }
        }
        val curIdx = engine.visibleOrder().indexOf(spec)
        if (bestIdx < 0 || bestIdx == curIdx) return
        val anchor = others.getOrNull(bestIdx)
        if (anchor != null) {
            engine.move(spec, anchor, after = false)
        } else {
            engine.move(spec, others.lastOrNull(), after = true)
        }
        lastReorder = now
        haptic(4)
    }

    private fun resize(x: Float, y: Float) {
        val item = touched ?: return
        val m = engine.metrics ?: return
        val targetCols = (resizeBaseW + (x - downX) + m.gapH) / (m.cell + m.gapH).toFloat()
        val targetRows = (resizeBaseH + (y - downY) + m.gapV) / (m.cellH + m.gapV).toFloat()
        val chosen = item.sizes.minByOrNull { sz ->
            val dw = sz.w - targetCols
            val dh = sz.h - targetRows
            dw * dw + dh * dh
        } ?: return
        if (chosen != engine.targetSize(item.spec)) {
            engine.setSize(item.spec, chosen)
            haptic(4)
        }
    }

    private fun findScroller(): View? {
        val container = engine.fixedGrid()?.parent as? View
        var cur: View? = container?.parent as? View
        while (cur != null && cur !== panel) {
            if (cur is android.widget.ScrollView ||
                cur.javaClass.name.contains("Scroll", ignoreCase = true) ||
                cur.canScrollVertically(1) ||
                cur.canScrollVertically(-1)
            ) {
                return cur
            }
            cur = cur.parent as? View
        }
        return engine.findByIdName(panel, "vivo_super_qs_tile_layout_parent_scroller")
            ?: (container?.parent as? View)
    }

    private fun scroll(dy: Float) {
        val scroller = cachedScroller?.takeIf { it.isAttachedToWindow }
            ?: findScroller()?.also { cachedScroller = it }
            ?: return
        val delta = (-dy).toInt()
        if (delta == 0) return
        if (scroller.canScrollVertically(if (delta > 0) 1 else -1)) {
            scroller.scrollBy(0, delta)
            positionsDirty = true
            invalidate()
        }
    }

    private fun haptic(type: Int) {
        runCatching { performHapticFeedback(type) }
    }

    private fun openGallery() {
        if (gallery != null) return
        val g = FreestyleGalleryView(
            context = context,
            panel = panel,
            engine = engine,
            onPick = { spec ->
                engine.add(spec)
                haptic(if (Build.VERSION.SDK_INT >= 30) 16 else 1)
            },
            onVivoEditor = {
                close(save = true)
                engine.openVivoEditor(panel)
            },
            onGone = { view ->
                if (gallery === view) gallery = null
                removeView(view)
                listOf(doneBtn, resetBtn, addBtn).forEach { it.animate().alpha(1f).setDuration(180L).start() }
                invalidate()
            },
        )
        gallery = g
        addView(g, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        listOf(doneBtn, resetBtn, addBtn).forEach { it.animate().alpha(0f).setDuration(150L).start() }
        g.show()
    }

    @SuppressLint("ViewConstructor")
    private class ChromeButton(
        context: Context,
        private val text: String,
        bold: Boolean,
        private val elevated: Boolean,
        private val onClick: () -> Unit,
    ) : View(context) {
        private val d = resources.displayMetrics.density
        private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = (if (elevated) 14.5f else 13.5f) * resources.displayMetrics.scaledDensity
            typeface = if (bold) {
                if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 650, false) else Typeface.DEFAULT_BOLD
            } else {
                Typeface.DEFAULT
            }
        }
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = if (elevated) 1.0f * d else 0.85f * d
            color = if (elevated) 0x42FFFFFF else 0x33FFFFFF
        }
        private val r = RectF()
        private var pressT = 0f
        private var pressedNow = false

        init {
            isClickable = true
            if (elevated) {
                elevation = 8f * d
            }
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val hPad = if (elevated) 44f * d else 30f * d
            val h = if (elevated) 44f * d else 38f * d
            setMeasuredDimension((paint.measureText(text) + hPad).toInt(), h.toInt())
        }

        override fun onDraw(canvas: Canvas) {
            val inset = stroke.strokeWidth / 2f
            r.set(inset, inset, width.toFloat() - inset, height.toFloat() - inset)
            val radius = r.height() / 2f
            // Opaque-leaning frosted dark glass capsule prevents underlying white tile handles
            // from bleeding through the button label.
            fill.color = if (elevated) 0xEB22242A.toInt() else 0xC426282E.toInt()
            canvas.drawRoundRect(r, radius, radius, fill)
            canvas.drawRoundRect(r, radius, radius, stroke)
            if (pressT > 0.01f) {
                fill.color = Color.argb((pressT * 52f).toInt(), 255, 255, 255)
                canvas.drawRoundRect(r, radius, radius, fill)
            }
            canvas.drawText(
                text,
                (width - paint.measureText(text)) / 2f,
                height / 2f - (paint.descent() + paint.ascent()) / 2f,
                paint,
            )
            val target = if (pressedNow) 1f else 0f
            if (abs(pressT - target) > 0.01f) {
                pressT += (target - pressT) * 0.35f
                postInvalidateOnAnimation()
            } else {
                pressT = target
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    pressedNow = true
                    animate().scaleX(0.94f).scaleY(0.94f).setDuration(90L).start()
                    invalidate()
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val inside = event.x in 0f..width.toFloat() && event.y in 0f..height.toFloat()
                    pressedNow = false
                    animate().scaleX(1f).scaleY(1f).setInterpolator(OvershootInterpolator(2.2f)).setDuration(240L).start()
                    invalidate()
                    if (event.actionMasked == MotionEvent.ACTION_UP && inside && alpha > 0.5f) {
                        performHapticFeedback(1)
                        onClick()
                    }
                }
            }
            return true
        }
    }
}
