package com.originhooks.app.xposed.handlers.freestyle

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Editable
import android.text.TextPaint
import android.text.TextUtils
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.animation.PathInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.OverScroller
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Searchable iOS-style bottom-sheet control gallery for adding hidden widgets,
 * native Vivo tiles, or third-party Quick Settings tiles into Freestyle Control Center.
 */
@SuppressLint("ViewConstructor")
internal class FreestyleGalleryView(
    context: Context,
    private val panel: ViewGroup,
    private val engine: FreestyleControlCenterHook,
    private val onPick: (String) -> Unit,
    private val onVivoEditor: () -> Unit,
    private val onGone: (FreestyleGalleryView) -> Unit,
) : FrameLayout(context) {

    private class Entry(
        val spec: String,
        val title: String,
        val glyph: String,
        val icon: Drawable?,
        val kind: FsKind,
        val size: FsSize,
    )

    private class Section(val title: String?, val entries: List<Entry>)
    private class Hit(val rect: RectF, val entry: Entry?)

    private val d = resources.displayMetrics.density
    private val sp = resources.displayMetrics.scaledDensity
    @Volatile private var cachedThirdParty: List<Entry>? = null
    @Volatile private var loadingThirdParty: Boolean = false
    private val vivo = FreestyleVivoTiles(panel) { post { rebuild() } }

    private var all: List<Section> = buildSections()
    private var sections: List<Section> = all
    private var query = ""
    private var progress = 0f
    private var anim: ValueAnimator? = null
    private var dragAnim: ValueAnimator? = null
    private var dragOffset = 0f
    private var scrollYPos = 0f
    private var contentHeight = 0f
    private val scroller = OverScroller(context)
    private var velocity: VelocityTracker? = null

    private val scrim = Paint()
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 16f * sp
        typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 650, false) else Typeface.DEFAULT_BOLD
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 215
        textSize = 11f * sp
        textAlign = Paint.Align.CENTER
    }
    private val plateTitle = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 650, false) else Typeface.DEFAULT_BOLD
    }
    private val plateSub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        alpha = 180
    }
    private val buttonPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 14f * sp
        textAlign = Paint.Align.CENTER
    }
    private val whiteTint = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
    private val sheet = RectF()
    private val r = RectF()
    private val path = Path()

    private val hits = ArrayList<Hit>()
    private var pressed: Hit? = null
    private var pressT = 0f

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var moved = false
    private var draggingSheet = false
    private var inSearch = false

    private val search = EditText(context).apply {
        background = null
        setTextColor(Color.WHITE)
        setHintTextColor(0x83FFFFFF.toInt())
        hint = FsText.search
        textSize = 16f
        isSingleLine = true
        inputType = 524289
        imeOptions = 268435459
        gravity = 16
        setPadding((44f * d).toInt(), 0, (14f * d).toInt(), 0)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = filter(s?.toString().orEmpty())
        })
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        addView(search, LayoutParams(LayoutParams.MATCH_PARENT, (44f * d).toInt()))
    }

    private val sheetHeight: Float get() = height * 0.9f
    private val sheetTop: Float get() = (height - sheetHeight * progress) + dragOffset
    private val pad: Float get() = 22f * d

    private fun buildSections(): List<Section> {
        val out = ArrayList<Section>()
        val itemsBySpec = engine.items().associateBy { it.spec }
        val activeSpecs = itemsBySpec.keys
        val primary = ArrayList<Entry>()

        for (spec in engine.hiddenSpecs()) {
            val item = itemsBySpec[spec] ?: continue
            val saved = engine.layout?.sizes?.get(spec)
            val sz = if (saved != null && item.sizes.contains(saved)) saved else item.nativeSize
            primary.add(Entry(spec, FsText.name(spec), FsText.glyph(spec), null, item.kind, sz))
        }

        val currentList = engine.tileList().toSet()
        val stock = if (vivo.systemDone && vivo.available.isNotEmpty()) {
            synchronized(vivo.available) { vivo.available.toList() }
        } else {
            engine.stockList()
        }
        for (spec in stock) {
            if (!currentList.contains(spec) && !activeSpecs.contains(spec) && !spec.startsWith("custom(")) {
                val title = vivo.labels[spec] ?: FsText.name(spec)
                primary.add(Entry(spec, title, FsText.glyph(spec), null, FsKind.TILE, FsSize.S1x1))
            }
        }
        if (primary.isNotEmpty()) out.add(Section(null, primary))

        val thirdParty = thirdPartyTilesAsync(currentList + activeSpecs)
        if (thirdParty.isNotEmpty()) out.add(Section(FsText.sectionApps, thirdParty))
        return out
    }

    private fun thirdPartyTilesAsync(current: Set<String>): List<Entry> {
        val cached = cachedThirdParty
        if (cached != null) {
            val existingComponents = current.mapNotNull { spec ->
                if (spec.startsWith("custom(")) {
                    ComponentName.unflattenFromString(spec.removePrefix("custom(").removeSuffix(")"))
                } else {
                    null
                }
            }.toSet()
            return cached.filter { entry ->
                val cn = ComponentName.unflattenFromString(
                    entry.spec.removePrefix("custom(").removeSuffix(")"),
                )
                cn == null || !existingComponents.contains(cn)
            }
        }
        if (!loadingThirdParty) {
            loadingThirdParty = true
            Thread {
                val loaded = queryAllThirdPartyTiles()
                cachedThirdParty = loaded
                loadingThirdParty = false
                post {
                    if (isAttachedToWindow) {
                        rebuild()
                        invalidate()
                    }
                }
            }.start()
        }
        return emptyList()
    }

    private fun queryAllThirdPartyTiles(): List<Entry> {
        val pm = context.packageManager
        val services = runCatching {
            pm.queryIntentServices(Intent("android.service.quicksettings.action.QS_TILE"), 128)
        }.getOrNull().orEmpty()

        val entries = ArrayList<Entry>()
        for (ri in services) {
            val si = ri.serviceInfo ?: continue
            if (si.permission != "android.permission.BIND_QUICK_SETTINGS_TILE") continue
            val cn = ComponentName(si.packageName, si.name)
            val label = runCatching { si.loadLabel(pm).toString() }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: si.packageName
            val icon = runCatching { si.loadIcon(pm)?.mutate() }.getOrNull()?.apply {
                colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            }
            entries.add(Entry("custom(${cn.flattenToShortString()})", label, "apps", icon, FsKind.TILE, FsSize.S1x1))
        }
        return entries.sortedBy { it.title.lowercase(Locale.ROOT) }
    }

    private fun rebuild() {
        all = buildSections()
        val prevScroll = scrollYPos
        filter(query)
        scrollYPos = prevScroll.coerceIn(0f, maxScroll())
    }

    private fun filter(text: String) {
        query = text.trim()
        sections = if (query.isEmpty()) {
            all
        } else {
            all.mapNotNull { sec ->
                val matched = sec.entries.filter { it.title.contains(query, ignoreCase = true) }
                if (matched.isEmpty()) null else Section(sec.title, matched)
            }
        }
        scrollYPos = 0f
        invalidate()
    }

    fun show() {
        vivo.start()
        animateTo(1f, 520L, PathInterpolator(0.2f, 1.15f, 0.32f, 1f), null)
    }

    fun dismiss(immediate: Boolean) {
        hideKeyboard()
        vivo.stop()
        if (immediate) {
            anim?.cancel()
            dragAnim?.cancel()
            onGone(this)
            return
        }
        animateTo(0f, 260L, DecelerateInterpolator()) { onGone(this) }
    }

    private fun hideKeyboard() {
        runCatching {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            imm?.hideSoftInputFromWindow(windowToken, 0)
        }
        search.clearFocus()
    }

    private fun animateTo(target: Float, duration: Long, interpolator: TimeInterpolator, end: (() -> Unit)?) {
        anim?.cancel()
        val va = ValueAnimator.ofFloat(progress, target)
        va.duration = duration
        va.interpolator = interpolator
        va.addUpdateListener {
            progress = it.animatedValue as Float
            invalidate()
        }
        if (end != null) {
            va.addListener(object : AnimatorListenerAdapter() {
                private var cancelled = false
                override fun onAnimationCancel(animation: Animator) { cancelled = true }
                override fun onAnimationEnd(animation: Animator) { if (!cancelled) end() }
            })
        }
        anim = va
        va.start()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        search.layout(pad.toInt(), 0, width - pad.toInt(), (44f * d).toInt())
    }

    override fun dispatchDraw(canvas: Canvas) {
        val topY = sheetTop
        search.translationY = topY + 26f * d
        search.alpha = progress.coerceIn(0f, 1f)
        drawSheet(canvas, topY)
        super.dispatchDraw(canvas)
    }

    private fun drawSheet(canvas: Canvas, topY: Float) {
        scrim.color = Color.argb((progress.coerceIn(0f, 1f) * 145f).toInt(), 0, 0, 0)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrim)

        sheet.set(0f, topY, width.toFloat(), height + 40f * d)
        fill.color = 0xF21C1C1E.toInt()
        canvas.drawRoundRect(sheet, 34f * d, 34f * d, fill)

        // Grab handle
        fill.color = 0x67FFFFFF
        r.set(width / 2f - 18f * d, topY + 9f * d, width / 2f + 18f * d, topY + 14f * d)
        canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fill)

        // Search pill
        r.set(pad, topY + 26f * d, width - pad, topY + 70f * d)
        fill.color = 0x27FFFFFF
        canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fill)
        FsVectorGlyphs.draw(canvas, "search", r.left + 24f * d, r.centerY(), 20f * d, 0x99FFFFFF.toInt())

        val clipTop = topY + 84f * d
        canvas.save()
        canvas.clipRect(0f, clipTop, width.toFloat(), height.toFloat())
        var curY = clipTop + 10f * d - scrollYPos
        hits.clear()

        val innerW = width - 2f * pad
        val gap = innerW * 0.06f
        val cell = (innerW - 3f * gap) / 4f
        val labelExtra = 30f * d
        val rowStep = cell + labelExtra

        if (sections.isEmpty()) {
            val emptyMsg = if (query.isEmpty()) FsText.nothingToAdd else FsText.nothingFound
            canvas.drawText(emptyMsg, width / 2f, curY + 30f * d, labelPaint)
            curY += 60f * d
        }

        for (sec in sections) {
            if (sec.title != null) {
                fill.color = 0x20FFFFFF
                canvas.drawRect(pad, curY, width - pad, curY + d, fill)
                curY += 18f * d
                canvas.drawText(sec.title, pad, curY + headerPaint.textSize, headerPaint)
                curY += headerPaint.textSize + 16f * d
            }
            val (packed, rows) = FsGrid.pack(sec.entries.map { it.spec to it.size })
            for (e in sec.entries) {
                val c = packed[e.spec] ?: continue
                val x = pad + c.col * (cell + gap)
                val y = curY + c.row * rowStep
                val cw = c.size.w * cell + (c.size.w - 1) * gap
                val ch = c.size.h * cell + (c.size.h - 1) * (rowStep - cell)
                val card = RectF(x, y, x + cw, y + ch)
                val hit = Hit(RectF(card.left, card.top, card.right, card.bottom + labelExtra), e)
                hits.add(hit)
                val p = if (pressed === hit) pressT else 0f
                canvas.save()
                val sc = 1f - p * 0.06f
                canvas.scale(sc, sc, card.centerX(), card.centerY())
                drawControl(canvas, e, card, cell, p)
                canvas.restore()
                drawLabel(canvas, e.title, card.centerX(), card.bottom + 6f * d, cw + 0.8f * gap)
            }
            curY += rows * rowStep + 14f * d
        }

        // Vivo native editor fallback pill
        val btnHalfW = (buttonPaint.measureText(FsText.vivoEditor) + 40f * d) / 2f
        r.set(width / 2f - btnHalfW, curY + 10f * d, width / 2f + btnHalfW, curY + 54f * d)
        val vivoHit = Hit(RectF(r), null)
        hits.add(vivoHit)
        fill.color = Color.argb(if (pressed === vivoHit) (36 + 40 * pressT).toInt() else 36, 255, 255, 255)
        canvas.drawRoundRect(r, r.height() / 2f, r.height() / 2f, fill)
        canvas.drawText(FsText.vivoEditor, r.centerX(), r.centerY() - (buttonPaint.descent() + buttonPaint.ascent()) / 2f, buttonPaint)

        contentHeight = (curY + 100f * d + scrollYPos) - (clipTop + 10f * d)
        canvas.restore()

        if (scroller.computeScrollOffset()) {
            scrollYPos = scroller.currY.toFloat()
            postInvalidateOnAnimation()
        }
        val targetP = if (pressed != null) 1f else 0f
        if (abs(pressT - targetP) > 0.01f) {
            pressT += (targetP - pressT) * 0.35f
            postInvalidateOnAnimation()
        } else {
            pressT = targetP
        }
    }

    private fun drawControl(canvas: Canvas, e: Entry, rect: RectF, cell: Float, press: Float) {
        val halfCell = cell / 2f
        val rad = min(min(rect.width(), rect.height()) / 2f, halfCell)
        fill.color = Color.argb((46 + 34 * press).toInt(), 255, 255, 255)
        canvas.drawRoundRect(rect, rad, rad, fill)

        when (e.kind) {
            FsKind.SLIDER -> {
                canvas.save()
                path.rewind()
                path.addRoundRect(rect, rad, rad, Path.Direction.CW)
                canvas.clipPath(path)
                fill.color = 0xF3FFFFFF.toInt()
                canvas.drawRect(rect.left, rect.top + rect.height() * 0.52f, rect.right, rect.bottom, fill)
                canvas.restore()
                FsVectorGlyphs.draw(canvas, e.glyph, rect.centerX(), rect.bottom - 0.42f * cell, cell * 0.34f, 0xFF3A3A3C.toInt())
            }
            FsKind.MEDIA -> {
                val artSide = cell * 0.62f
                val mPad = cell * 0.2f
                r.set(rect.left + mPad, rect.top + mPad, rect.left + mPad + artSide, rect.top + mPad + artSide)
                fill.color = 0x33FFFFFF
                canvas.drawRoundRect(r, artSide * 0.2f, artSide * 0.2f, fill)
                FsVectorGlyphs.draw(canvas, "music_note", r.centerX(), r.centerY(), artSide * 0.5f, 0xCCFFFFFF.toInt())
                plateTitle.textSize = 0.15f * cell
                val msg = TextUtils.ellipsize(FsText.notPlaying, plateTitle, rect.width() - 0.4f * cell, TextUtils.TruncateAt.END).toString()
                canvas.drawText(msg, rect.left + mPad, rect.bottom - artSide, plateTitle)
                val cy = rect.bottom - 0.3f * cell
                FsVectorGlyphs.draw(canvas, "skip_previous", rect.centerX() - cell * 0.55f, cy, cell * 0.26f, 0x99FFFFFF.toInt())
                FsVectorGlyphs.draw(canvas, "play_arrow", rect.centerX(), cy, cell * 0.34f, Color.WHITE)
                FsVectorGlyphs.draw(canvas, "skip_next", rect.centerX() + cell * 0.55f, cy, cell * 0.26f, 0x99FFFFFF.toInt())
            }
            FsKind.CONNECT -> {
                val cr = cell * 0.36f
                listOf("flight", "bluetooth", "wifi", "swap_vert").forEachIndexed { idx, g ->
                    val cx = rect.left + rect.width() * if (idx % 2 == 0) 0.29f else 0.71f
                    val cy = rect.top + rect.height() * if (idx < 2) 0.29f else 0.71f
                    fill.color = if (g == "wifi") 0xFF0A84FF.toInt() else 0x33FFFFFF
                    canvas.drawCircle(cx, cy, cr, fill)
                    FsVectorGlyphs.draw(canvas, g, cx, cy, cr * 0.95f, Color.WHITE)
                }
            }
            FsKind.RINGER -> {
                val cr = rect.height() * 0.36f
                listOf("vibration", "notifications_off").forEachIndexed { idx, g ->
                    val cx = rect.left + rect.width() * if (idx == 0) 0.27f else 0.73f
                    fill.color = 0x33FFFFFF
                    canvas.drawCircle(cx, rect.centerY(), cr, fill)
                    FsVectorGlyphs.draw(canvas, g, cx, rect.centerY(), cr * 0.95f, Color.WHITE)
                }
            }
            FsKind.IOT -> {
                val wide = rect.width() > rect.height() * 1.4f
                val ix = if (wide) rect.left + cell * 0.48f else rect.centerX()
                val iy = rect.centerY()
                val iconSize = cell * 0.42f
                FsVectorGlyphs.draw(canvas, "connect_center", ix, iy, iconSize, Color.WHITE)
                if (wide) {
                    val showSearch = rect.width() > cell * 2.5f
                    plateTitle.textSize = 0.18f * cell
                    val tx = ix + cell * 0.44f
                    val rightReserve = if (showSearch) cell * 0.85f else cell * 0.22f
                    val maxW = (rect.right - tx - rightReserve).coerceAtLeast(8f)
                    val title = TextUtils.ellipsize(e.title, plateTitle, maxW, TextUtils.TruncateAt.END).toString()
                    canvas.drawText(title, tx, rect.centerY() - (plateTitle.descent() + plateTitle.ascent()) / 2f, plateTitle)
                    if (showSearch) {
                        val sr = cell * 0.28f
                        val sx = rect.right - cell * 0.44f
                        fill.color = 0x33FFFFFF
                        canvas.drawCircle(sx, rect.centerY(), sr, fill)
                        FsVectorGlyphs.draw(canvas, "search", sx, rect.centerY(), sr * 1.05f, Color.WHITE)
                    }
                }
            }
            else -> {
                val icon = e.icon ?: vivo.icons[e.spec]?.also { it.colorFilter = whiteTint }
                val wide = rect.width() > rect.height() * 1.4f
                val ix = if (wide) rect.left + rect.height() / 2f else rect.centerX()
                val iy = if (rect.height() > 1.4f * cell) rect.top + halfCell else rect.centerY()
                val iconSize = cell * 0.4f
                if (icon != null) {
                    val half = (iconSize / 2f).toInt()
                    icon.setBounds(ix.toInt() - half, iy.toInt() - half, ix.toInt() + half, iy.toInt() + half)
                    icon.draw(canvas)
                } else {
                    FsVectorGlyphs.draw(canvas, e.glyph, ix, iy, iconSize, Color.WHITE)
                }
                if (wide) {
                    plateTitle.textSize = 0.17f * cell
                    plateSub.textSize = 0.145f * cell
                    val tx = rect.left + rect.height() * 0.92f
                    val maxW = (rect.right - tx - 0.15f * cell).coerceAtLeast(8f)
                    val title = TextUtils.ellipsize(e.title, plateTitle, maxW, TextUtils.TruncateAt.END).toString()
                    canvas.drawText(title, tx, rect.centerY() - 0.02f * cell, plateTitle)
                    canvas.drawText(FsText.stateText(1), tx, rect.centerY() + plateSub.textSize, plateSub)
                }
            }
        }
    }

    private fun drawLabel(canvas: Canvas, text: String, cx: Float, topY: Float, maxW: Float) {
        val single = TextUtils.ellipsize(text, labelPaint, maxW, TextUtils.TruncateAt.END).toString()
        if (single == text || !text.contains(' ')) {
            canvas.drawText(single, cx, topY + labelPaint.textSize, labelPaint)
            return
        }
        var cut = text.length
        while (cut > 0 && labelPaint.measureText(text, 0, cut) > maxW) {
            val spIdx = text.lastIndexOf(' ', cut - 1)
            cut = if (spIdx > 0) spIdx else 0
        }
        if (cut <= 0) {
            canvas.drawText(single, cx, topY + labelPaint.textSize, labelPaint)
            return
        }
        canvas.drawText(text.substring(0, cut), cx, topY + labelPaint.textSize, labelPaint)
        val line2 = TextUtils.ellipsize(text.substring(cut).trim(), labelPaint, maxW, TextUtils.TruncateAt.END).toString()
        canvas.drawText(line2, cx, topY + labelPaint.textSize * 2.15f, labelPaint)
    }

    private fun maxScroll(): Float = max(0f, contentHeight - (sheetHeight - 100f * d))

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val topY = sheetTop
            inSearch = event.y in (topY + 26f * d)..(topY + 70f * d) &&
                event.x in pad..(width - pad)
        }
        if (inSearch) {
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                search.requestFocus()
                runCatching {
                    val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
                    imm?.showSoftInput(search, InputMethodManager.SHOW_IMPLICIT)
                }
            }
            val copy = MotionEvent.obtain(event)
            copy.offsetLocation(-search.left.toFloat(), -(search.top + search.translationY))
            search.dispatchTouchEvent(copy)
            copy.recycle()
            return true
        }
        return onTouchEvent(event)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val topY = sheetTop
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                scroller.forceFinished(true)
                downX = event.x; downY = event.y; lastY = event.y
                moved = false; draggingSheet = false
                velocity?.recycle()
                velocity = VelocityTracker.obtain().apply { addMovement(event) }
                pressed = if (event.y >= topY + 84f * d) {
                    hits.firstOrNull { it.rect.contains(event.x, event.y) }
                } else {
                    null
                }
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                velocity?.addMovement(event)
                if (!moved && hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > slop) {
                    moved = true
                    pressed = null
                    draggingSheet = downY >= topY && ((scrollYPos <= 0f && event.y > downY) || downY < topY + 24f * d)
                    if (draggingSheet) hideKeyboard()
                }
                if (moved) {
                    val dy = event.y - lastY
                    if (draggingSheet) {
                        dragOffset = max(0f, dragOffset + dy)
                    } else {
                        scrollYPos = (scrollYPos - dy).coerceIn(0f, maxScroll())
                    }
                    invalidate()
                }
                lastY = event.y
            }
            MotionEvent.ACTION_UP -> {
                velocity?.addMovement(event)
                velocity?.computeCurrentVelocity(1000)
                val yv = velocity?.yVelocity ?: 0f
                if (!moved) {
                    val hit = pressed
                    pressed = null
                    when {
                        event.y < topY -> dismiss(false)
                        hit?.entry != null -> {
                            performHapticFeedback(1)
                            onPick(hit.entry.spec)
                            dismiss(false)
                        }
                        hit != null -> onVivoEditor()
                        else -> hideKeyboard()
                    }
                } else if (!draggingSheet) {
                    scroller.fling(0, scrollYPos.toInt(), 0, (-yv).toInt(), 0, 0, 0, maxScroll().toInt())
                    postInvalidateOnAnimation()
                } else if (dragOffset > sheetHeight * 0.2f || yv > 1800f) {
                    dismiss(false)
                } else {
                    dragAnim?.cancel()
                    dragAnim = ValueAnimator.ofFloat(dragOffset, 0f).apply {
                        duration = 240L
                        interpolator = DecelerateInterpolator()
                        addUpdateListener {
                            dragOffset = it.animatedValue as Float
                            invalidate()
                        }
                        start()
                    }
                }
                velocity?.recycle()
                velocity = null
                invalidate()
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                velocity?.recycle()
                velocity = null
                invalidate()
            }
        }
        return true
    }
}
