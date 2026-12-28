package com.originhooks.app.xposed.handlers.sysui

import android.content.SharedPreferences
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.util.VietnameseLunarCalendar
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.Calendar
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max

/**
 * Large Centered Notification Center Clock (`com.vivo.systemuiplugin.systemui.statusbar.header.VivoQSHeader`)
 * with configurable clock scale and optional native Vivo Liquid Glass glyph shader.
 *
 * Ported from OriginCeiler (@unvoid) to libxposed API 102 + RemotePreferences,
 * with clean Hot Reload teardown and view state restoration.
 */
class CenteredNotifClockHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CENTERED_NOTIF_CLOCK)

    @Volatile private var enabled: Boolean = false
    @Volatile private var clockScalePct: Int = HookPreferences.NOTIF_CLOCK_SCALE_DEFAULT
    @Volatile private var glassEnabled: Boolean = true
    @Volatile private var lunarEnabled: Boolean = false
    @Volatile private var lunarFormat: Int = HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_SHORT
    @Volatile private var lunarPos: Int = HookPreferences.NOTIF_CLOCK_LUNAR_POS_SAME_LINE
    @Volatile private var lunarSep: Int = HookPreferences.NOTIF_CLOCK_LUNAR_SEP_DOT
    @Volatile private var cleanedUp: Boolean = false
    @Volatile private var restoringResources: Boolean = false

    private val internalDateUpdate = ThreadLocal<Boolean>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val hookedHeaderLoaders = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<ClassLoader, Boolean>()))
    private val viewHooksInstalled = AtomicBoolean(false)
    private val trackedHeaders = Collections.synchronizedMap(WeakHashMap<ViewGroup, HeaderSnapshot>())
    private val trackedContainers = Collections.synchronizedMap(WeakHashMap<ViewGroup, Boolean>())
    private val trackedDateViews = Collections.synchronizedMap(WeakHashMap<TextView, String>())
    private val originalClockSizes = Collections.synchronizedMap(WeakHashMap<View, Float>())

    private data class ConstraintSnapshot(
        val startToStart: Int?,
        val startToEnd: Int?,
        val endToEnd: Int?,
        val endToStart: Int?,
        val topToTop: Int?,
        val topToBottom: Int?,
        val bottomToTop: Int?,
        val bottomToBottom: Int?,
        val verticalChainStyle: Int?,
        val marginStart: Int,
        val topMargin: Int,
        val bottomMargin: Int,
        val gravity: Int,
        val includeFontPadding: Boolean,
    )

    private data class HeaderSnapshot(
        val minHeight: Int,
        val lpHeight: Int?,
        val clockSnap: ConstraintSnapshot?,
        val dateSnap: ConstraintSnapshot?,
    )

    fun installSystemUi() {
        refreshPrefs()
        if (!viewHooksInstalled.compareAndSet(false, true)) return
        var count = 0
        for (setter in listOf("setScaleX", "setScaleY")) {
            runCatching {
                val m = View::class.java.getDeclaredMethod(setter, Float::class.javaPrimitiveType)
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val view = chain.thisObject as? View
                    if (!cleanedUp && enabled && view != null && originalClockSizes.containsKey(view)) {
                        val v = chain.args.firstOrNull() as? Float
                        if (v != null && v < 1f) {
                            return@intercept chain.proceed(arrayOf(1f))
                        }
                    }
                    chain.proceed()
                }
                count++
            }
        }
        runCatching {
            val setText = TextView::class.java.getDeclaredMethod(
                "setText",
                CharSequence::class.java,
                TextView.BufferType::class.java,
            )
            module.hook(setText).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val tv = chain.thisObject as? TextView
                if (!cleanedUp && enabled && tv != null && internalDateUpdate.get() != true && trackedDateViews.containsKey(tv)) {
                    val raw = chain.args.firstOrNull()?.toString()
                    if (!raw.isNullOrEmpty()) {
                        trackedDateViews[tv] = raw
                        tv.setTag(TAG_RAW_DATE, raw)
                        val formatted = formatDateText(raw)
                        if (formatted != raw) {
                            val args = chain.args.toTypedArray()
                            args[0] = formatted
                            return@intercept chain.proceed(args)
                        }
                    }
                }
                chain.proceed()
            }
            count++
        }
        module.log(Log.INFO, TAG, "Installed SystemUI Clock scale & date guards ($count hooks, enabled=$enabled)")
    }

    fun installPlugin(pluginClassLoader: ClassLoader) {
        refreshPrefs()
        val headerCls = runCatching { Class.forName(HEADER_CLASS, false, pluginClassLoader) }.getOrNull() ?: return
        if (!hookedHeaderLoaders.add(pluginClassLoader)) return

        val targets = setOf("onLayout", "setStandAloneControlCenterNotificationPage", "updateResources")
        val methods = runCatching { headerCls.declaredMethods }.getOrNull() ?: return
        var count = 0
        for (m in methods) {
            if (Modifier.isAbstract(m.modifiers) || m.name !in targets) continue
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (!cleanedUp && !restoringResources) {
                    val header = chain.thisObject as? ViewGroup
                    if (header != null) {
                        ensureSnapshot(header)
                        if (enabled) {
                            applyCenteredHeader(header)
                        }
                    }
                }
                res
            }
            count++
        }
        // Collapse VivoSimpleHeaderContainer.mSpaceView (72px empty spacer below header)
        // when centered clock is enabled so "Trung tâm thông báo" sits tightly below the clock.
        val simpleContainerCls = runCatching {
            Class.forName(SIMPLE_HEADER_CONTAINER_CLASS, false, pluginClassLoader)
        }.getOrNull()
        if (simpleContainerCls != null) {
            for (m in runCatching { simpleContainerCls.declaredMethods }.getOrNull().orEmpty()) {
                if (Modifier.isAbstract(m.modifiers)) continue
                if (m.name == "updateSpaceViewVisibility" || m.name == "getQuickQSHeaderHeight") {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val container = chain.thisObject as? ViewGroup
                        if (!cleanedUp && container != null) {
                            trackedContainers[container] = true
                            if (m.name == "getQuickQSHeaderHeight" && enabled) {
                                setContainerSpaceVisible(container, visible = false)
                            }
                        }
                        val res = chain.proceed()
                        if (!cleanedUp && container != null && m.name == "updateSpaceViewVisibility" && enabled) {
                            setContainerSpaceVisible(container, visible = false)
                        }
                        res
                    }
                    count++
                }
            }
        }

        module.log(Log.INFO, TAG, "Installed VivoQSHeader hooks ($count hooks, enabled=$enabled, scale=$clockScalePct%)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_NOTIF_CLOCK_SCALE ||
            key == HookPreferences.KEY_NOTIF_CLOCK_GLASS ||
            key == HookPreferences.KEY_NOTIF_CLOCK_LUNAR ||
            key == HookPreferences.KEY_NOTIF_CLOCK_LUNAR_FORMAT ||
            key == HookPreferences.KEY_NOTIF_CLOCK_LUNAR_POSITION ||
            key == HookPreferences.KEY_NOTIF_CLOCK_LUNAR_SEP
        ) {
            refreshPrefs()
            mainHandler.post {
                if (cleanedUp) return@post
                val headers = synchronized(trackedHeaders) { trackedHeaders.keys.toList() }
                for (h in headers) {
                    if (!h.isAttachedToWindow) continue
                    if (enabled) {
                        applyCenteredHeader(h)
                    } else {
                        restoreHeader(h)
                    }
                }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        val headerSnaps = synchronized(trackedHeaders) {
            trackedHeaders.entries.map { it.key to it.value }
        }
        val clockOrigs = synchronized(originalClockSizes) {
            originalClockSizes.entries.map { it.key to it.value }.toMap()
        }
        val containers = synchronized(trackedContainers) { trackedContainers.keys.toList() }
        enabled = false
        val restore = {
            for ((h, snap) in headerSnaps) {
                if (h.isAttachedToWindow) {
                    restoreHeaderWithSnapshot(h, snap, clockOrigs)
                }
            }
            for (c in containers) {
                if (c.isAttachedToWindow) {
                    restoreContainerSpace(c)
                }
            }
            trackedHeaders.clear()
            trackedContainers.clear()
            trackedDateViews.clear()
            originalClockSizes.clear()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restore()
        } else {
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                try {
                    restore()
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(200L, java.util.concurrent.TimeUnit.MILLISECONDS) }
        }
        hookedHeaderLoaders.clear()
        viewHooksInstalled.set(false)
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        clockScalePct = (prefs?.getInt(HookPreferences.KEY_NOTIF_CLOCK_SCALE, HookPreferences.NOTIF_CLOCK_SCALE_DEFAULT)
            ?: HookPreferences.NOTIF_CLOCK_SCALE_DEFAULT)
            .coerceIn(HookPreferences.NOTIF_CLOCK_SCALE_MIN, HookPreferences.NOTIF_CLOCK_SCALE_MAX)
        glassEnabled = prefs?.getBoolean(HookPreferences.KEY_NOTIF_CLOCK_GLASS, true) != false
        lunarEnabled = prefs?.getBoolean(HookPreferences.KEY_NOTIF_CLOCK_LUNAR, false) == true
        lunarFormat = (prefs?.getInt(HookPreferences.KEY_NOTIF_CLOCK_LUNAR_FORMAT, HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_SHORT)
            ?: HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_SHORT)
            .coerceIn(0, HookPreferences.NOTIF_CLOCK_LUNAR_FORMAT_DETAIL_CANCHI)
        lunarPos = (prefs?.getInt(HookPreferences.KEY_NOTIF_CLOCK_LUNAR_POSITION, HookPreferences.NOTIF_CLOCK_LUNAR_POS_SAME_LINE)
            ?: HookPreferences.NOTIF_CLOCK_LUNAR_POS_SAME_LINE)
            .coerceIn(0, HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK)
        lunarSep = (prefs?.getInt(HookPreferences.KEY_NOTIF_CLOCK_LUNAR_SEP, HookPreferences.NOTIF_CLOCK_LUNAR_SEP_DOT)
            ?: HookPreferences.NOTIF_CLOCK_LUNAR_SEP_DOT)
            .coerceIn(0, HookPreferences.NOTIF_CLOCK_LUNAR_SEP_PAREN)
    }

    private fun ensureSnapshot(header: ViewGroup) {
        if (trackedHeaders.containsKey(header)) return
        val clock = readField(header, "mHeaderClock") as? TextView
        val date = readField(header, "mRightDateView") as? TextView
        // Preserve original header heights across Hot Reload ClassLoader boundaries using primitive IntArray.
        val taggedHeights = header.getTag(TAG_HEADER_HEIGHTS) as? IntArray
        val minH = taggedHeights?.getOrNull(0) ?: header.minimumHeight
        val lpH = taggedHeights?.getOrNull(1)?.takeIf { it != Int.MIN_VALUE } ?: header.layoutParams?.height
        if (taggedHeights == null) {
            header.setTag(TAG_HEADER_HEIGHTS, intArrayOf(minH, lpH ?: Int.MIN_VALUE))
        }
        trackedHeaders[header] = HeaderSnapshot(
            minHeight = minH,
            lpHeight = lpH,
            clockSnap = clock?.let { snapshotView(it) },
            dateSnap = date?.let { snapshotView(it) },
        )
    }

    private fun resolveOriginalClockSize(header: ViewGroup, clock: TextView): Float {
        originalClockSizes[clock]?.let { return it }
        (clock.getTag(TAG_ORIG_TEXT_SIZE) as? Float)?.takeIf { it > 0f }?.let { tagged ->
            originalClockSizes[clock] = tagged
            return tagged
        }
        val spDensity = header.resources.displayMetrics.density.coerceAtLeast(1f)
        var sizePx = clock.textSize
        // Guard against inheriting an already-inflated textSize from an older pre-tag Hot Reload.
        if (sizePx > MAX_STOCK_CLOCK_PX_FACTOR * spDensity) {
            restoringResources = true
            try {
                runCatching {
                    header.javaClass.methods.firstOrNull {
                        it.name == "updateResources" && it.parameterTypes.isEmpty()
                    }?.invoke(header)
                }
            } finally {
                restoringResources = false
            }
            val refreshed = clock.textSize
            sizePx = if (refreshed > 0f && refreshed <= MAX_STOCK_CLOCK_PX_FACTOR * spDensity) {
                refreshed
            } else {
                DEFAULT_STOCK_CLOCK_DP * spDensity
            }
        }
        originalClockSizes[clock] = sizePx
        clock.setTag(TAG_ORIG_TEXT_SIZE, sizePx)
        return sizePx
    }

    private fun snapshotView(view: TextView): ConstraintSnapshot? {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return null
        return ConstraintSnapshot(
            startToStart = readIntField(lp, "startToStart"),
            startToEnd = readIntField(lp, "startToEnd"),
            endToEnd = readIntField(lp, "endToEnd"),
            endToStart = readIntField(lp, "endToStart"),
            topToTop = readIntField(lp, "topToTop"),
            topToBottom = readIntField(lp, "topToBottom"),
            bottomToTop = readIntField(lp, "bottomToTop"),
            bottomToBottom = readIntField(lp, "bottomToBottom"),
            verticalChainStyle = readIntField(lp, "verticalChainStyle"),
            marginStart = lp.marginStart,
            topMargin = lp.topMargin,
            bottomMargin = lp.bottomMargin,
            gravity = view.gravity,
            includeFontPadding = view.includeFontPadding,
        )
    }

    private fun restoreView(view: TextView, snap: ConstraintSnapshot?) {
        if (snap == null) return
        view.gravity = snap.gravity
        view.includeFontPadding = snap.includeFontPadding
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        snap.startToStart?.let { setIntFieldIfDiff(lp, "startToStart", it) }
        snap.startToEnd?.let { setIntFieldIfDiff(lp, "startToEnd", it) }
        snap.endToEnd?.let { setIntFieldIfDiff(lp, "endToEnd", it) }
        snap.endToStart?.let { setIntFieldIfDiff(lp, "endToStart", it) }
        snap.topToTop?.let { setIntFieldIfDiff(lp, "topToTop", it) }
        snap.topToBottom?.let { setIntFieldIfDiff(lp, "topToBottom", it) }
        snap.bottomToTop?.let { setIntFieldIfDiff(lp, "bottomToTop", it) }
        snap.bottomToBottom?.let { setIntFieldIfDiff(lp, "bottomToBottom", it) }
        snap.verticalChainStyle?.let { setIntFieldIfDiff(lp, "verticalChainStyle", it) }
        lp.marginStart = snap.marginStart
        lp.topMargin = snap.topMargin
        lp.bottomMargin = snap.bottomMargin
        view.layoutParams = lp
    }

    private fun applyCenteredHeader(header: ViewGroup) {
        ensureSnapshot(header)
        val clock = readField(header, "mHeaderClock") as? TextView ?: return
        val date = readField(header, "mRightDateView") as? TextView ?: return

        val baseSize = resolveOriginalClockSize(header, clock)
        clock.gravity = Gravity.CENTER
        date.gravity = Gravity.CENTER
        clock.includeFontPadding = false
        date.includeFontPadding = false
        clock.visibility = View.VISIBLE
        date.visibility = View.VISIBLE
        clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, baseSize * (clockScalePct / 100f))
        clock.scaleX = 1f
        clock.scaleY = 1f

        val rawDate = captureRawDate(date)
        val formattedDate = formatDateText(rawDate)
        if (date.text?.toString() != formattedDate) {
            setDateTextInternal(date, formattedDate)
        }

        if (glassEnabled) {
            applyLiquidGlass(clock)
        } else {
            clearLiquidGlass(clock)
        }

        val density = header.resources.displayMetrics.density
        val belowClockLunar = syncBelowClockLunarView(header, clock, date, density)

        val clockFm = clock.paint.fontMetrics
        val dateFm = date.paint.fontMetrics
        val clockH = (clockFm.descent - clockFm.ascent).toInt().coerceAtLeast(1)
        val dateLines = formattedDate.count { it == '\n' } + 1
        val singleDateLineH = (dateFm.descent - dateFm.ascent).toInt().coerceAtLeast(1)
        val dateH = dateLines * singleDateLineH + (dateLines - 1) * (3f * density).toInt()
        val lunarH = if (belowClockLunar != null) {
            val lFm = belowClockLunar.paint.fontMetrics
            (lFm.descent - lFm.ascent).toInt().coerceAtLeast(1) + (4f * density).toInt()
        } else {
            0
        }
        // Tight height that both grows AND shrinks cleanly when the user adjusts clock scale or lunar lines.
        val desiredH = max((68f * density).toInt(), clockH + dateH + lunarH + (12f * density).toInt())
        var changed = false
        if (header.minimumHeight != desiredH) {
            header.minimumHeight = desiredH
            changed = true
        }
        header.layoutParams?.let { lp ->
            if (lp.height != desiredH) {
                lp.height = desiredH
                header.layoutParams = lp
                changed = true
            }
        }
        clock.translationX = 0f
        clock.translationY = 0f
        date.translationX = 0f
        date.translationY = 0f

        val clockBottomToTop = belowClockLunar?.id ?: -1
        val clockBottomToBottom = if (belowClockLunar != null) -1 else 0
        if (centerConstraintParams(clock, topToTop = -1, topToBottom = date.id, bottomToTop = clockBottomToTop, bottomToBottom = clockBottomToBottom)) {
            changed = true
        }
        if (centerConstraintParams(date, topToTop = 0, topToBottom = -1, bottomToTop = clock.id, bottomToBottom = -1)) {
            changed = true
        }
        if (belowClockLunar != null) {
            if (centerConstraintParams(belowClockLunar, topToTop = -1, topToBottom = clock.id, bottomToTop = -1, bottomToBottom = 0)) {
                changed = true
            }
            if (updateVerticalMargins(belowClockLunar, (2f * density).toInt(), (2f * density).toInt())) {
                changed = true
            }
        }
        if (updateVerticalMargins(clock, (2f * density).toInt(), (2f * density).toInt())) {
            changed = true
        }
        if (updateVerticalMargins(date, (4f * density).toInt(), (2f * density).toInt())) {
            changed = true
        }
        findSimpleHeaderContainer(header)?.let { container ->
            trackedContainers[container] = true
            if (setContainerSpaceVisible(container, visible = false)) {
                changed = true
            }
        }
        if (changed) {
            if (header.isInLayout) {
                header.post { if (!cleanedUp && header.isAttachedToWindow) header.requestLayout() }
            } else {
                header.requestLayout()
            }
        }
    }

    private fun restoreHeader(header: ViewGroup) {
        restoreHeaderWithSnapshot(header, trackedHeaders[header], originalClockSizes)
    }

    private fun restoreHeaderWithSnapshot(
        header: ViewGroup,
        snap: HeaderSnapshot?,
        origSizes: Map<View, Float>,
    ) {
        val clock = readField(header, "mHeaderClock") as? TextView
        val date = readField(header, "mRightDateView") as? TextView
        removeBelowClockLunarView(header)
        if (clock != null) {
            val orig = origSizes[clock] ?: (clock.getTag(TAG_ORIG_TEXT_SIZE) as? Float)
            if (orig != null && orig > 0f) {
                clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, orig)
            }
            clearLiquidGlass(clock)
            restoreView(clock, snap?.clockSnap)
        }
        if (date != null) {
            val raw = trackedDateViews.remove(date) ?: (date.getTag(TAG_RAW_DATE) as? String)
            date.setTag(TAG_RAW_DATE, null)
            if (!raw.isNullOrEmpty() && date.text?.toString() != raw) {
                setDateTextInternal(date, raw)
            }
            restoreView(date, snap?.dateSnap)
        }
        header.minimumHeight = snap?.minHeight ?: 0
        if (snap?.lpHeight != null) {
            header.layoutParams?.let { lp ->
                if (lp.height != snap.lpHeight) {
                    lp.height = snap.lpHeight
                    header.layoutParams = lp
                }
            }
        }
        restoringResources = true
        try {
            runCatching {
                header.javaClass.methods.firstOrNull {
                    it.name == "updateResources" && it.parameterTypes.isEmpty()
                }?.invoke(header)
            }
        } finally {
            restoringResources = false
        }
        header.requestLayout()
        findSimpleHeaderContainer(header)?.let { restoreContainerSpace(it) }
    }

    private fun captureRawDate(date: TextView): String {
        trackedDateViews[date]?.let { return it }
        val tagged = date.getTag(TAG_RAW_DATE) as? String
        val raw = if (!tagged.isNullOrEmpty()) tagged else date.text?.toString().orEmpty()
        trackedDateViews[date] = raw
        if (raw.isNotEmpty()) {
            date.setTag(TAG_RAW_DATE, raw)
        }
        return raw
    }

    private fun setDateTextInternal(date: TextView, text: String) {
        internalDateUpdate.set(true)
        try {
            date.text = text
        } finally {
            internalDateUpdate.remove()
        }
    }

    private fun formatDateText(raw: String): String {
        if (raw.isEmpty()) return raw
        val expanded = VietnameseLunarCalendar.expandVietnameseWeekdays(raw)
        if (!lunarEnabled || lunarPos == HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK) {
            return expanded
        }
        val lunarStr = VietnameseLunarCalendar.formatLunarPreset(Calendar.getInstance(), lunarFormat)
        return when (lunarPos) {
            HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_DATE -> "$expanded\n$lunarStr"
            else -> {
                val lines = expanded.split('\n').toMutableList()
                val idx = lines.indexOfLast { it.isNotBlank() }.takeIf { it >= 0 } ?: 0
                lines[idx] = VietnameseLunarCalendar.joinSolarAndLunar(lines[idx], lunarStr, lunarSep)
                lines.joinToString("\n")
            }
        }
    }

    private fun syncBelowClockLunarView(
        header: ViewGroup,
        clock: TextView,
        date: TextView,
        density: Float,
    ): TextView? {
        if (!lunarEnabled || lunarPos != HookPreferences.NOTIF_CLOCK_LUNAR_POS_BELOW_CLOCK) {
            removeBelowClockLunarView(header)
            return null
        }
        var tv = header.findViewWithTag<TextView>(TAG_LUNAR_VIEW)
        if (tv == null) {
            tv = TextView(header.context).apply {
                id = View.generateViewId()
                tag = TAG_LUNAR_VIEW
                gravity = Gravity.CENTER
                includeFontPadding = false
            }
            val lp = runCatching {
                date.layoutParams.javaClass
                    .getConstructor(Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                    .newInstance(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    as ViewGroup.LayoutParams
            }.getOrElse {
                ViewGroup.MarginLayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            header.addView(tv, lp)
        }
        tv.setTextColor(date.textColors)
        tv.typeface = date.typeface
        tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, (date.textSize * 0.92f).coerceAtLeast(11f * density))
        tv.gravity = Gravity.CENTER
        tv.includeFontPadding = false
        tv.visibility = View.VISIBLE
        val lunarText = VietnameseLunarCalendar.formatLunarPreset(Calendar.getInstance(), lunarFormat)
        if (tv.text?.toString() != lunarText) {
            tv.text = lunarText
        }
        return tv
    }

    private fun removeBelowClockLunarView(header: ViewGroup) {
        header.findViewWithTag<View>(TAG_LUNAR_VIEW)?.let { v ->
            (v.parent as? ViewGroup)?.removeView(v)
        }
    }

    private fun findSimpleHeaderContainer(header: ViewGroup): ViewGroup? {
        var cur = header.parent as? ViewGroup
        for (i in 0 until 5) {
            if (cur == null) return null
            if (cur.javaClass.name == SIMPLE_HEADER_CONTAINER_CLASS) return cur
            cur = cur.parent as? ViewGroup
        }
        return null
    }

    private fun setContainerSpaceVisible(container: ViewGroup, visible: Boolean): Boolean {
        val space = readField(container, "mSpaceView") as? View ?: return false
        val targetVis = if (visible) View.VISIBLE else View.GONE
        if (space.visibility == targetVis) return false
        space.visibility = targetVis
        container.requestLayout()
        return true
    }

    private fun restoreContainerSpace(container: ViewGroup) {
        var called = false
        runCatching {
            val m = container.javaClass.methods
                .firstOrNull { it.name == "updateSpaceViewVisibility" && it.parameterTypes.isEmpty() }
            if (m != null) {
                m.invoke(container)
                called = true
            }
        }
        if (!called) {
            setContainerSpaceVisible(container, visible = true)
        }
        container.requestLayout()
    }

    private fun clearLiquidGlass(clock: TextView) {
        runCatching {
            val cl = clock.javaClass.classLoader ?: return
            val blurCls = Class.forName("com.vivo.systemuiplugin.keyguard.blur.VivoMaterialBlurDelegator", false, cl)
            val setMaterial = blurCls.declaredMethods.firstOrNull {
                it.name == "setMaterial" && it.parameterTypes.size == 3
            } ?: return
            setMaterial.isAccessible = true
            setMaterial.invoke(null, clock, 0, 0)
            clock.invalidate()
        }
    }

    private fun applyLiquidGlass(clock: TextView) {
        runCatching {
            clock.background = null
            clock.setShadowLayer(0f, 0f, 0f, 0)
            val cl = clock.javaClass.classLoader ?: return
            val blurCls = Class.forName("com.vivo.systemuiplugin.keyguard.blur.VivoMaterialBlurDelegator", false, cl)
            val setMaterial = blurCls.declaredMethods.firstOrNull {
                it.name == "setMaterial" && it.parameterTypes.size == 3
            } ?: return
            setMaterial.isAccessible = true
            setMaterial.invoke(null, clock, 0, 1)

            val applierCls = Class.forName("com.vivo.systemuiplugin.keyguard.time.material.applier.GlassApplier", false, cl)
            val applierInst = applierCls.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
            val setGlassColor = applierCls.declaredMethods.firstOrNull {
                it.name == "setGlassViewColor" && it.parameterTypes.size == 9
            }
            if (setGlassColor != null) {
                setGlassColor.isAccessible = true
                setGlassColor.invoke(
                    applierInst,
                    clock,
                    0.04f,
                    Color.rgb(238, 245, 255),
                    0.32f,
                    1,
                    1f,
                    null,
                    1f,
                    false,
                )
            }

            val blurInst = blurCls.getDeclaredField("INSTANCE").apply { isAccessible = true }.get(null)
            val setRim = blurCls.declaredMethods.firstOrNull {
                it.name == "setLiquidGlassRimLightIfNeeded" && it.parameterTypes.size == 3
            }
            if (setRim != null) {
                setRim.isAccessible = true
                setRim.invoke(blurInst, clock, 3, null)
            }
            clock.invalidate()
        }
    }

    private fun centerConstraintParams(
        view: View,
        topToTop: Int,
        topToBottom: Int,
        bottomToTop: Int,
        bottomToBottom: Int,
    ): Boolean {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return false
        var changed = false
        if (setIntFieldIfDiff(lp, "startToStart", 0)) changed = true
        if (setIntFieldIfDiff(lp, "startToEnd", -1)) changed = true
        if (setIntFieldIfDiff(lp, "endToEnd", 0)) changed = true
        if (setIntFieldIfDiff(lp, "endToStart", -1)) changed = true
        if (setIntFieldIfDiff(lp, "topToTop", topToTop)) changed = true
        if (setIntFieldIfDiff(lp, "topToBottom", topToBottom)) changed = true
        if (setIntFieldIfDiff(lp, "bottomToTop", bottomToTop)) changed = true
        if (setIntFieldIfDiff(lp, "bottomToBottom", bottomToBottom)) changed = true
        if (setIntFieldIfDiff(lp, "verticalChainStyle", 2)) changed = true
        if (lp.marginStart != 0) {
            lp.marginStart = 0
            changed = true
        }
        if (changed) view.layoutParams = lp
        return changed
    }

    private fun updateVerticalMargins(view: View, top: Int, bottom: Int): Boolean {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return false
        if (lp.topMargin == top && lp.bottomMargin == bottom) return false
        lp.topMargin = top
        lp.bottomMargin = bottom
        view.layoutParams = lp
        return true
    }

    private fun readField(obj: Any, name: String): Any? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            val f = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.get(obj)
                }.getOrNull()
            }
            cls = cls.superclass
        }
        return null
    }

    private fun readIntField(obj: Any, name: String): Int? {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            val f = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    f.getInt(obj)
                }.getOrNull()
            }
            cls = cls.superclass
        }
        return null
    }

    private fun setIntFieldIfDiff(obj: Any, name: String, value: Int): Boolean {
        var cls: Class<*>? = obj.javaClass
        while (cls != null && cls != Any::class.java) {
            val f = runCatching { cls.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                return runCatching {
                    f.isAccessible = true
                    if (f.getInt(obj) != value) {
                        f.setInt(obj, value)
                        true
                    } else {
                        false
                    }
                }.getOrDefault(false)
            }
            cls = cls.superclass
        }
        return false
    }

    companion object {
        private const val TAG = "OriginHooks/CenteredNotifClock"
        private const val HEADER_CLASS = "com.vivo.systemuiplugin.systemui.statusbar.header.VivoQSHeader"
        private const val SIMPLE_HEADER_CONTAINER_CLASS = "com.vivo.systemuiplugin.systemui.VivoSimpleHeaderContainer"
        private const val CLOCK_CLASS = "com.vivo.systemuiplugin.android.systemui.statusbar.policy.Clock"
        private const val TAG_ORIG_TEXT_SIZE = 0x7E5A1401
        private const val TAG_HEADER_HEIGHTS = 0x7E5A1402
        private const val TAG_RAW_DATE = 0x7E5A1403
        private const val TAG_LUNAR_VIEW = "originhooks_notif_clock_lunar"
        private const val MAX_STOCK_CLOCK_PX_FACTOR = 34f
        private const val DEFAULT_STOCK_CLOCK_DP = 24f
    }
}
