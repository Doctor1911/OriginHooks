package com.originhooks.app.xposed.workbench

import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Calibrated bar-phone (non-foldable) portrait & landscape geometry for Atom Workbench.
 * Ported directly from FuckWB v2.1.6 PhoneLayout.
 */
internal object WorkbenchPhoneLayout {
    private const val POINT_INFO =
        "com.android.wm.shell.vivomultitask.vivomultitaskui.VivoMultiTaskPointInfo"

    fun dp(context: Context?, value: Float): Int {
        val dm = context?.resources?.displayMetrics
        val minPx = dm?.let { min(it.widthPixels, it.heightPixels) }
        val scale = when {
            minPx == 1440 -> 4.0f
            minPx == 1080 || minPx == 1134 -> 3.0f
            minPx == 1260 || dm == null -> 3.5f
            else -> dm.density
        }
        return (value * scale + 0.5f).toInt()
    }

    fun gap(context: Context?): Int = dp(context, 13.0f)

    fun displayWidth(portrait: Boolean, w: Int, h: Int): Int =
        if (portrait) min(w, h) else max(w, h)

    fun displayHeight(portrait: Boolean, w: Int, h: Int): Int =
        if (portrait) max(w, h) else min(w, h)

    fun horizontalTopMargin(context: Context?, portrait: Boolean): Int =
        dp(context, if (portrait) 50.0f else 12.0f)

    fun verticalLeftOffset(context: Context?, portrait: Boolean): Int =
        dp(context, if (portrait) 12.0f else 50.0f)

    fun topBottomItemNormalWidth(context: Context?, portrait: Boolean, w: Int, h: Int): Int =
        if (portrait) dp(context, 74.0f) else (displayWidth(false, w, h) / 5.32f).toInt()

    fun topBottomItemNormalHeight(context: Context?, portrait: Boolean, w: Int, h: Int): Int =
        if (portrait) ((displayHeight(true, w, h) - dp(context, 104.0f)) / 6.5f).toInt() else dp(context, 61.0f)

    fun verticalNormalItemWidth(context: Context?, portrait: Boolean, w: Int, h: Int): Int =
        if (portrait) dp(context, 61.0f) else ((displayWidth(false, w, h) - dp(context, 104.0f)) / 6.5f).toInt()

    fun verticalNormalItemHeight(context: Context?, portrait: Boolean, w: Int, h: Int): Int =
        if (portrait) (displayHeight(true, w, h) / 5.4f).toInt() else dp(context, 74.0f)

    fun horizontalRecyclerviewSurfaceHeight(context: Context?, portrait: Boolean, w: Int, h: Int): Int =
        dp(context, 12.0f) + topBottomItemNormalHeight(context, portrait, w, h) + horizontalTopMargin(context, portrait)

    fun verticalRecyclerviewWidth(context: Context?, portrait: Boolean, w: Int, h: Int): Int =
        dp(context, 12.0f) + verticalNormalItemWidth(context, portrait, w, h) + verticalLeftOffset(context, portrait)

    fun maxAvailableRectLeftRight(context: Context?, portrait: Boolean, w: Int, h: Int): Rect {
        val dw = displayWidth(portrait, w, h)
        val dh = displayHeight(portrait, w, h)
        return if (portrait) {
            Rect(dp(context, 85.0f), dp(context, 50.0f), dw - dp(context, 12.0f), dh - dp(context, 50.0f))
        } else {
            Rect(
                dp(context, 12.0f) + verticalNormalItemWidth(context, false, w, h) + dp(context, 50.0f),
                dp(context, 18.0f),
                dw - dp(context, 42.0f),
                dh - dp(context, 18.0f),
            )
        }
    }

    fun maxAvailableRectTopBottom(context: Context?, portrait: Boolean, w: Int, h: Int): Rect {
        val dw = displayWidth(portrait, w, h)
        val dh = displayHeight(portrait, w, h)
        val top = horizontalRecyclerviewSurfaceHeight(context, portrait, w, h)
        val bottomPad = dp(context, if (portrait) 42.0f else 18.0f)
        return Rect(0, top, dw, dh - bottomPad)
    }

    fun computeMainTaskRect(avail: Rect?, appBounds: Rect?): Rect? {
        if (avail == null || appBounds == null) return avail
        if (avail.width() <= 0 || avail.height() <= 0) return null
        if (appBounds.width() <= 0 || appBounds.height() <= 0) return null
        val scale = min(avail.width().toFloat() / appBounds.width(), avail.height().toFloat() / appBounds.height())
        val rw = max(1, (appBounds.width() * scale).toInt())
        val rh = max(1, (appBounds.height() * scale).toInt())
        val left = avail.left + (avail.width() - rw) / 2
        val top = avail.top + (avail.height() - rh) / 2
        return Rect(left, top, left + rw, top + rh)
    }

    fun mainTaskRect(
        context: Context?,
        portrait: Boolean,
        topBottom: Boolean,
        w: Int,
        h: Int,
        appBounds: Rect,
    ): Rect {
        val avail = if (topBottom) {
            maxAvailableRectTopBottom(context, portrait, w, h)
        } else {
            maxAvailableRectLeftRight(context, portrait, w, h)
        }
        val computed = computeMainTaskRect(avail, appBounds)
            ?: throw IllegalStateException("Invalid main task rect")
        if (!topBottom && !portrait) {
            val width = computed.width()
            computed.left = avail.left
            computed.right = avail.left + width
        }
        return computed
    }

    private fun fitChildToStrip(
        context: Context?,
        size: Point,
        portrait: Boolean,
        topBottom: Boolean,
        w: Int,
        h: Int,
    ): Point {
        val span = max(
            4,
            (if (topBottom) displayWidth(portrait, w, h) else displayHeight(portrait, w, h)) -
                dp(context, 12.0f) * 2 - gap(context) * 3,
        )
        val maxPerItem = span / 4.0f
        val cur = (if (topBottom) size.x else size.y).toFloat()
        if (cur <= maxPerItem) return Point(size)
        val ratio = maxPerItem / cur
        return Point(
            max(1, (size.x * ratio).toInt()),
            max(1, (size.y * ratio).toInt()),
        )
    }

    fun normalChildSize(context: Context?, portrait: Boolean, topBottom: Boolean, w: Int, h: Int): Point {
        val raw = if (topBottom) {
            Point(topBottomItemNormalWidth(context, portrait, w, h), topBottomItemNormalHeight(context, portrait, w, h))
        } else {
            Point(verticalNormalItemWidth(context, portrait, w, h), verticalNormalItemHeight(context, portrait, w, h))
        }
        return fitChildToStrip(context, raw, portrait, topBottom, w, h)
    }

    fun safeTaskRatio(bounds: Rect, taskPortrait: Boolean, rawRatio: Float): Float {
        if (!rawRatio.isNaN() && !rawRatio.isInfinite() && abs(rawRatio) <= Float.MAX_VALUE && rawRatio > 0f) {
            return rawRatio
        }
        if (bounds.width() > 0 && bounds.height() > 0) {
            val r = if (taskPortrait) {
                bounds.height().toFloat() / bounds.width()
            } else {
                bounds.width().toFloat() / bounds.height()
            }
            if (!r.isNaN() && !r.isInfinite() && r > 0f) return r
        }
        return 1.0f
    }

    fun childSize(
        context: Context?,
        portrait: Boolean,
        topBottom: Boolean,
        w: Int,
        h: Int,
        taskPortrait: Boolean,
        portraitRatio: Float,
        landRatio: Float,
    ): Point {
        val normal = normalChildSize(context, portrait, topBottom, w, h)
        val ratio = if (taskPortrait) portraitRatio else landRatio
        require(!ratio.isNaN() && !ratio.isInfinite() && ratio > 0f) { "Invalid ratio $ratio" }
        val cw: Float
        val ch: Float
        if (taskPortrait) {
            cw = min(normal.x.toFloat(), normal.y.toFloat() / ratio)
            ch = cw * ratio
        } else {
            cw = min(normal.x.toFloat(), normal.y.toFloat() * ratio)
            ch = cw / ratio
        }
        val pt = Point(max(1, cw.toInt()), max(1, ch.toInt()))
        return fitChildToStrip(context, pt, portrait, topBottom, w, h)
    }

    fun childOffset(
        context: Context?,
        sizes: List<Point>,
        portrait: Boolean,
        topBottom: Boolean,
        w: Int,
        h: Int,
        index: Int,
    ): Int {
        require(index >= 0 && sizes.size <= 4) { "Invalid childOffset args" }
        if (index > 0) return gap(context)
        val normal = normalChildSize(context, portrait, topBottom, w, h)
        val spans = ArrayList<Int>(sizes.size + 1)
        for (p in sizes) spans.add(if (topBottom) p.x else p.y)
        if (sizes.size < 4) spans.add(if (topBottom) normal.x else normal.y)
        val totalItems = spans.sum()
        val gaps = gap(context) * max(0, spans.size - 1)
        val axis = if (topBottom) displayWidth(portrait, w, h) else displayHeight(portrait, w, h)
        return ((axis - (totalItems + gaps)) / 2.0f + 0.5f).toInt()
    }

    fun perspectiveRatio(context: Context?, portrait: Boolean, topBottom: Boolean, extent: Int): Float {
        if (!topBottom && !portrait) return 1.0f
        val useShort = if (topBottom) !portrait else portrait
        val base = dp(context, if (useShort) 512.0f else 3215.0f)
        require(extent in 1 until base) { "Invalid extent $extent vs base $base" }
        return (base - extent).toFloat() / base.toFloat()
    }

    fun childQuads(
        context: Context?,
        sizes: List<Point>,
        portrait: Boolean,
        topBottom: Boolean,
        w: Int,
        h: Int,
    ): List<Array<Point>> {
        require(w > 0 && h > 0 && sizes.size <= 4) { "Invalid childQuads args" }
        val normal = normalChildSize(context, portrait, topBottom, w, h)
        val all = ArrayList<Point>(sizes)
        if (sizes.size < 4) all.add(normal)

        var cursor = childOffset(context, sizes, portrait, topBottom, w, h, 0)
        val pRatio = perspectiveRatio(
            context,
            portrait,
            topBottom,
            if (topBottom) normal.y else normal.x,
        )
        val mid = (if (topBottom) displayWidth(portrait, w, h) else displayHeight(portrait, w, h)) / 2
        val quads = ArrayList<Array<Point>>(all.size)

        for (sz in all) {
            if (topBottom) {
                val topY = horizontalTopMargin(context, portrait)
                val xSkew = ((1.0f - pRatio) * (mid - cursor) + cursor).toInt()
                quads.add(
                    arrayOf(
                        Point(cursor, topY),
                        Point(cursor + sz.x, topY),
                        Point((sz.x * pRatio + xSkew).toInt(), topY + sz.y),
                        Point(xSkew, topY + sz.y),
                    ),
                )
            } else {
                val leftX = verticalLeftOffset(context, portrait)
                val ySkew = ((1.0f - pRatio) * (mid - cursor) + cursor).toInt()
                quads.add(
                    arrayOf(
                        Point(leftX, cursor),
                        Point(leftX + sz.x, ySkew),
                        Point(leftX + sz.x, (sz.y * pRatio + ySkew).toInt()),
                        Point(leftX, cursor + sz.y),
                    ),
                )
            }
            cursor += gap(context) + (if (topBottom) sz.x else sz.y)
        }
        return quads
    }

    fun childPointInfos(
        classLoader: ClassLoader,
        context: Context?,
        sizes: List<Point>,
        portrait: Boolean,
        topBottom: Boolean,
        w: Int,
        h: Int,
    ): ArrayList<Any> {
        val quads = childQuads(context, sizes, portrait, topBottom, w, h)
        val out = ArrayList<Any>(quads.size)
        for (q in quads) {
            out.add(toPointInfo(classLoader, q[0], q[1], q[2], q[3]))
        }
        return out
    }

    fun toPointInfo(classLoader: ClassLoader, rect: Rect): Any = toPointInfo(
        classLoader,
        Point(rect.left, rect.top),
        Point(rect.right, rect.top),
        Point(rect.right, rect.bottom),
        Point(rect.left, rect.bottom),
    )

    fun toPointInfo(
        classLoader: ClassLoader,
        p0: Point,
        p1: Point,
        p2: Point,
        p3: Point,
    ): Any {
        val cls = Class.forName(POINT_INFO, false, classLoader)
        return cls.getConstructor(
            Point::class.java,
            Point::class.java,
            Point::class.java,
            Point::class.java,
        ).newInstance(p0, p1, p2, p3)
    }
}
