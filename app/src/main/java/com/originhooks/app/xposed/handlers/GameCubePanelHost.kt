package com.originhooks.app.xposed.handlers

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ArgbEvaluator
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Method

/**
 * Native GameCube sub-panel host & UI component kit (`com.vivo.gamecube`, OriginOS 5 / 6 / 7).
 *
 * Pushes custom OriginHooks settings panels (ROG Info, Extinguish) directly into GameCube's
 * native `ExpandPageStarterImpl` (`com.vivo.gameassistant.homegui.sideslide.expandpage.window.b`)
 * using `WindowFragmentParams.LAUNCHMODE.OVERLAY` so they get:
 *  - Identical rounded dark/blur chrome, `<` back header bar, title typography, and slide transitions
 *    to stock GameCube tools (e.g. Highlights / Tiêu điểm).
 *  - Automatic dismissal when switching dock tabs, collapsing the sidebar, or rotating the screen.
 *
 * Falls back transparently to an in-place animated overlay inside `EdgeExpandPageView` if the
 * starter singleton has not been captured yet (e.g. Hot Reload while the sidebar stays open).
 */
object GameCubePanelHost {
    private const val TAG = "OriginHooks/GcPanelHost"

    private const val STARTER_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.expandpage.window.b"
    private const val PARAMS_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.expandpage.window.WindowFragmentParams"
    private const val LAUNCH_MODE_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.expandpage.window.WindowFragmentParams\$LAUNCHMODE"
    private const val NEW_EDGE_VIEW_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.controlcenter.switches.view.NewEdgeGameModeView"
    private const val EXPAND_PAGE_VIEW_CLASS =
        "com.vivo.gameassistant.homegui.sideslide.expandpage.window.EdgeExpandPageView"
    private const val FALLBACK_OVERLAY_TAG = "originhooks_gc_fallback_panel"

    const val COLOR_ACCENT_YELLOW: Int = 0xFFF6C815.toInt()
    const val COLOR_ON_ACCENT: Int = 0xFF16171A.toInt()
    const val COLOR_TEXT_PRIMARY: Int = 0xF2FFFFFF.toInt()
    const val COLOR_TEXT_SECONDARY: Int = 0x8CFFFFFF.toInt()
    const val COLOR_TEXT_MUTED: Int = 0x6EFFFFFF.toInt()
    const val COLOR_DIVIDER: Int = 0x1AFFFFFF
    const val COLOR_PILL_BG: Int = 0x18FFFFFF
    const val COLOR_CHIP_BG_OFF: Int = 0x14FFFFFF
    const val COLOR_CHIP_STROKE_OFF: Int = 0x22FFFFFF
    const val COLOR_CHIP_BG_ON: Int = 0x2EF6C815
    const val COLOR_CHIP_TEXT_ON: Int = 0xFFFFE57F.toInt()
    const val COLOR_FALLBACK_BG: Int = 0xF21A1B1F.toInt()

    private val lock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val panelInterpolator = PathInterpolator(0.4f, 0.0f, 0.2f, 0.96f)

    @Volatile private var hookedClassLoader: ClassLoader? = null
    @Volatile private var starterRef: WeakReference<Any>? = null
    @Volatile private var startPageMethod: Method? = null
    @Volatile private var params3ArgCtor: Constructor<*>? = null
    @Volatile private var paramsTagSetter: Method? = null
    @Volatile private var launchModeOverlay: Any? = null

    @Volatile private var activeDismiss: (() -> Unit)? = null
    @Volatile private var activePanelId: String? = null
    @Volatile private var activeFallbackRoot: WeakReference<View>? = null
    @Volatile private var lastOpenUptimeMs: Long = 0L

    data class ChipToggleItem(
        val label: String,
        val initialChecked: Boolean,
        val onToggle: (Boolean) -> Unit,
    )

    fun ensureHooked(module: XposedInterface, cl: ClassLoader) {
        synchronized(lock) {
            if (hookedClassLoader === cl) return
            starterRef = null
            startPageMethod = null
            params3ArgCtor = null
            paramsTagSetter = null
            launchModeOverlay = null
            if (installStarterHooks(module, cl)) {
                hookedClassLoader = cl
            }
        }
    }

    fun cleanupForHotReload() {
        val dismissNow = synchronized(lock) {
            val d = activeDismiss
            activeDismiss = null
            activePanelId = null
            activeFallbackRoot = null
            starterRef = null
            startPageMethod = null
            params3ArgCtor = null
            paramsTagSetter = null
            launchModeOverlay = null
            hookedClassLoader = null
            d
        }
        if (dismissNow != null) {
            runOnMain { runCatching { dismissNow.invoke() } }
        }
    }

    private fun installStarterHooks(module: XposedInterface, cl: ClassLoader): Boolean {
        return runCatching {
            val starterCls = Class.forName(STARTER_CLASS, false, cl)
            val paramsCls = Class.forName(PARAMS_CLASS, false, cl)
            val launchModeCls = Class.forName(LAUNCH_MODE_CLASS, false, cl)
            val newEdgeCls = runCatching { Class.forName(NEW_EDGE_VIEW_CLASS, false, cl) }.getOrNull()

            launchModeOverlay = launchModeCls.enumConstants?.firstOrNull {
                (it as? Enum<*>)?.name == "OVERLAY"
            }
            params3ArgCtor = paramsCls.declaredConstructors.firstOrNull { ctor ->
                val p = ctor.parameterTypes
                p.size == 3 && p[1] == launchModeCls && p[2] == Float::class.javaPrimitiveType
            }?.apply { isAccessible = true }
            paramsTagSetter = paramsCls.declaredMethods.firstOrNull { m ->
                m.parameterCount == 1 && m.parameterTypes[0] == String::class.java && m.returnType == Void.TYPE
            }?.apply { isAccessible = true }

            val startM = starterCls.declaredMethods.firstOrNull { m ->
                val p = m.parameterTypes
                p.size == 2 && p[0] == View::class.java && p[1] == paramsCls
            }?.apply { isAccessible = true }
            startPageMethod = startM

            var hooked = 0
            if (startM != null) {
                module.hook(startM)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        chain.thisObject?.let { starterRef = WeakReference(it) }
                        dismissFallbackImmediately()
                        chain.proceed()
                    }
                hooked++
            }
            if (newEdgeCls != null) {
                val bindM = starterCls.declaredMethods.firstOrNull { m ->
                    m.parameterCount == 1 && m.parameterTypes[0] == newEdgeCls
                }?.apply { isAccessible = true }
                if (bindM != null) {
                    module.hook(bindM)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            chain.thisObject?.let { starterRef = WeakReference(it) }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked GameCube ExpandPageStarterImpl (hooks=$hooked)")
            hooked > 0
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "ExpandPageStarterImpl hook failed: ${err.message}")
        }.getOrDefault(false)
    }

    /**
     * Opens a custom sub-panel inside GameCube's right-hand panel container with native `<`
     * navigation header and slide transitions.
     */
    fun openSubPanel(
        panelId: String,
        anchorView: View,
        title: String,
        contentBuilder: (ctx: Context, dismiss: () -> Unit) -> View,
    ): Boolean {
        val now = SystemClock.uptimeMillis()
        if (now - lastOpenUptimeMs < 280L) return false
        if (activePanelId == panelId && activeDismiss != null) return true
        lastOpenUptimeMs = now

        val ctx = anchorView.context ?: return false
        if (tryOpenViaNativeStarter(panelId, ctx, title, contentBuilder)) {
            return true
        }
        return openViaExpandPageFallback(panelId, anchorView, ctx, title, contentBuilder)
    }

    private fun tryOpenViaNativeStarter(
        panelId: String,
        ctx: Context,
        title: String,
        contentBuilder: (ctx: Context, dismiss: () -> Unit) -> View,
    ): Boolean {
        val starter = starterRef?.get() ?: return false
        val startM = startPageMethod ?: return false
        val ctor = params3ArgCtor ?: return false
        val overlayMode = launchModeOverlay ?: return false

        return runCatching {
            val container = FrameLayout(ctx).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                setBackgroundColor(Color.TRANSPARENT)
            }
            val params = ctor.newInstance(null, overlayMode, -1.0f)
            runCatching { paramsTagSetter?.invoke(params, "OriginHooks_$panelId") }

            val fragment = startM.invoke(starter, container, params) ?: return@runCatching false

            val panelRoot = findInflatedWindowPanelRoot(container, fragment)
            val pkg = ctx.packageName
            val res = ctx.resources

            var titleSet = false
            if (panelRoot != null) {
                val titleId = res.getIdentifier("game_cube_window_title_txt", "id", pkg)
                if (titleId != 0) {
                    panelRoot.findViewById<TextView>(titleId)?.let { tv ->
                        tv.text = title
                        titleSet = true
                    }
                }
                for (hideName in arrayOf("iv_boost_frame_tip", "iv_boost_custom_icon", "tv_title_tip")) {
                    val id = res.getIdentifier(hideName, "id", pkg)
                    if (id != 0) {
                        panelRoot.findViewById<View>(id)?.visibility = View.GONE
                    }
                }
            }
            if (!titleSet) {
                applyTitleViaReflection(fragment, title)
            }

            val backBtnId = res.getIdentifier("game_cube_window_title_img", "id", pkg)
            val backBtn = if (panelRoot != null && backBtnId != 0) {
                panelRoot.findViewById<View>(backBtnId)
            } else {
                null
            }

            var dismissed = false
            val dismissAction: () -> Unit = {
                if (!dismissed) {
                    dismissed = true
                    clearActiveIfMatches(panelId)
                    runOnMain {
                        if (backBtn != null && backBtn.isAttachedToWindow) {
                            runCatching { backBtn.performClick() }
                        } else {
                            invokeFragmentFinish(fragment)
                        }
                    }
                }
            }

            container.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) {
                    dismissed = true
                    clearActiveIfMatches(panelId)
                }
            })

            val body = contentBuilder(ctx, dismissAction)
            container.addView(
                body,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )

            synchronized(lock) {
                activePanelId = panelId
                activeDismiss = dismissAction
            }
            true
        }.onFailure { err ->
            Log.w(TAG, "Native ExpandPage open failed, falling back: ${err.message}")
        }.getOrDefault(false)
    }

    private fun openViaExpandPageFallback(
        panelId: String,
        anchorView: View,
        ctx: Context,
        title: String,
        contentBuilder: (ctx: Context, dismiss: () -> Unit) -> View,
    ): Boolean {
        val host = findExpandPageView(anchorView) ?: return false
        val existing = host.findViewWithTag<View>(FALLBACK_OVERLAY_TAG)
        if (existing != null) {
            runCatching { host.removeView(existing) }
        }

        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()

        val root = LinearLayout(ctx).apply {
            tag = FALLBACK_OVERLAY_TAG
            orientation = LinearLayout.VERTICAL
            isClickable = true
            isFocusable = true
            background = GradientDrawable().apply {
                setColor(COLOR_FALLBACK_BG)
                cornerRadius = 22f * dp
            }
            elevation = 8f * dp
        }

        var dismissed = false
        val dismissAction: () -> Unit = {
            if (!dismissed) {
                dismissed = true
                clearActiveIfMatches(panelId)
                runOnMain {
                    if (root.parent is ViewGroup) {
                        val slideOut = ObjectAnimator.ofFloat(
                            root,
                            View.TRANSLATION_X,
                            0f,
                            (host.width.takeIf { it > 0 } ?: dpPx(280f)).toFloat(),
                        )
                        val fadeOut = ObjectAnimator.ofFloat(root, View.ALPHA, 1f, 0f)
                        AnimatorSet().apply {
                            playTogether(slideOut, fadeOut)
                            duration = 240L
                            interpolator = panelInterpolator
                            addListener(object : AnimatorListenerAdapter() {
                                override fun onAnimationEnd(animation: Animator) {
                                    (root.parent as? ViewGroup)?.removeView(root)
                                }
                            })
                            start()
                        }
                    }
                }
            }
        }

        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpPx(12f), dpPx(14f), dpPx(16f), dpPx(10f))
        }
        val backIcon = BackChevronView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(dpPx(34f), dpPx(34f))
            setOnClickListener { dismissAction() }
        }
        val titleTv = TextView(ctx).apply {
            text = title
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                marginStart = dpPx(6f)
            }
        }
        header.addView(backIcon)
        header.addView(titleTv)
        root.addView(
            header,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val body = contentBuilder(ctx, dismissAction)
        root.addView(
            body,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            ),
        )

        root.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                dismissed = true
                clearActiveIfMatches(panelId)
            }
        })

        val startTx = (host.width.takeIf { it > 0 } ?: dpPx(280f)).toFloat()
        root.translationX = startTx
        host.addView(
            root,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        ObjectAnimator.ofFloat(root, View.TRANSLATION_X, startTx, 0f).apply {
            duration = 320L
            interpolator = panelInterpolator
            start()
        }

        synchronized(lock) {
            activePanelId = panelId
            activeDismiss = dismissAction
            activeFallbackRoot = WeakReference(root)
        }
        return true
    }

    private fun dismissFallbackImmediately() {
        val fb = activeFallbackRoot?.get() ?: return
        activeFallbackRoot = null
        runOnMain {
            (fb.parent as? ViewGroup)?.removeView(fb)
        }
    }

    private fun findInflatedWindowPanelRoot(container: View, fragment: Any): View? {
        var cur: View? = container
        repeat(4) {
            val parent = cur?.parent as? View ?: return@repeat
            cur = parent
            val id = parent.context?.resources?.getIdentifier(
                "game_cube_window_title_txt",
                "id",
                parent.context.packageName,
            ) ?: 0
            if (id != 0 && parent.findViewById<View>(id) != null) {
                return parent
            }
        }
        // Fallback: inspect ViewGroup/View fields directly on ExpandPageFragment
        var cls: Class<*>? = fragment.javaClass
        while (cls != null && cls != Any::class.java) {
            for (f in cls.declaredFields) {
                if (ViewGroup::class.java.isAssignableFrom(f.type)) {
                    f.isAccessible = true
                    val v = runCatching { f.get(fragment) as? View }.getOrNull() ?: continue
                    val id = v.context?.resources?.getIdentifier(
                        "game_cube_window_title_txt",
                        "id",
                        v.context.packageName,
                    ) ?: 0
                    if (id != 0 && v.findViewById<View>(id) != null) {
                        return v
                    }
                }
            }
            cls = cls.superclass
        }
        return null
    }

    private fun applyTitleViaReflection(fragment: Any, title: String) {
        var cls: Class<*>? = fragment.javaClass
        while (cls != null && cls != Any::class.java) {
            for (f in cls.declaredFields) {
                if (f.type == TextView::class.java) {
                    f.isAccessible = true
                    val tv = runCatching { f.get(fragment) as? TextView }.getOrNull()
                    if (tv != null) {
                        tv.text = title
                        return
                    }
                }
            }
            cls = cls.superclass
        }
    }

    private fun invokeFragmentFinish(fragment: Any) {
        var cls: Class<*>? = fragment.javaClass
        while (cls != null && cls != Any::class.java) {
            for (name in arrayOf("f", "w")) {
                val m = runCatching { cls.getDeclaredMethod(name) }.getOrNull()
                if (m != null && m.returnType == Void.TYPE) {
                    m.isAccessible = true
                    if (runCatching { m.invoke(fragment); true }.getOrDefault(false)) {
                        return
                    }
                }
            }
            cls = cls.superclass
        }
    }

    private fun findExpandPageView(from: View): FrameLayout? {
        val pkg = from.context?.packageName
        val panelId = if (!pkg.isNullOrEmpty()) {
            from.resources.getIdentifier("edv_edge_window_panel", "id", pkg)
        } else {
            0
        }
        var cur: View? = from
        while (cur != null) {
            if (cur is FrameLayout) {
                if ((panelId != 0 && cur.id == panelId) ||
                    cur.javaClass.name == EXPAND_PAGE_VIEW_CLASS ||
                    cur.javaClass.simpleName == "EdgeExpandPageView"
                ) {
                    return cur
                }
            }
            cur = cur.parent as? View
        }
        return null
    }

    private fun clearActiveIfMatches(panelId: String) {
        synchronized(lock) {
            if (activePanelId == panelId) {
                activePanelId = null
                activeDismiss = null
                activeFallbackRoot = null
            }
        }
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    // -------------------------------------------------------------------------
    // Native GameCube UI kit (styled after stock Highlights / Tiêu điểm panel)
    // -------------------------------------------------------------------------

    fun createScrollBody(ctx: Context): Pair<ScrollView, LinearLayout> {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        val scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            isFillViewport = true
            setBackgroundColor(Color.TRANSPARENT)
        }
        val content = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpPx(16f), dpPx(4f), dpPx(16f), dpPx(20f))
        }
        scroll.addView(
            content,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        return scroll to content
    }

    fun createSectionLabel(ctx: Context, text: String): TextView {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        return TextView(ctx).apply {
            this.text = text
            setTextColor(COLOR_TEXT_SECONDARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, dpPx(10f), 0, dpPx(6f))
        }
    }

    fun createDivider(ctx: Context): View {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        return View(ctx).apply {
            setBackgroundColor(COLOR_DIVIDER)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpPx(0.8f).coerceAtLeast(1),
            ).apply {
                topMargin = dpPx(8f)
                bottomMargin = dpPx(4f)
            }
        }
    }

    fun createSwitchRow(
        ctx: Context,
        title: String,
        subtitle: String? = null,
        initialChecked: Boolean,
        onToggle: (Boolean) -> Unit,
    ): Pair<View, (Boolean) -> Unit> {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()

        var checked = initialChecked
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dpPx(10f), 0, dpPx(10f))
        }
        val textCol = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f,
            ).apply {
                marginEnd = dpPx(12f)
            }
        }
        textCol.addView(
            TextView(ctx).apply {
                text = title
                setTextColor(COLOR_TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            },
        )
        if (!subtitle.isNullOrEmpty()) {
            textCol.addView(
                TextView(ctx).apply {
                    text = subtitle
                    setTextColor(COLOR_TEXT_MUTED)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                    setPadding(0, dpPx(2f), 0, 0)
                },
            )
        }
        val sw = GameCubeSwitchView(ctx).apply {
            setChecked(initialChecked, animate = false)
            layoutParams = LinearLayout.LayoutParams(dpPx(46f), dpPx(26f))
        }
        val setCheckedExternal: (Boolean) -> Unit = { next ->
            checked = next
            sw.setChecked(next, animate = true)
        }
        val toggleAction = View.OnClickListener {
            checked = !checked
            sw.setChecked(checked, animate = true)
            onToggle(checked)
        }
        row.setOnClickListener(toggleAction)
        sw.setOnClickListener(toggleAction)
        row.addView(textCol)
        row.addView(sw)
        return row to setCheckedExternal
    }

    fun <T> createSegmentedRow(
        ctx: Context,
        title: String,
        options: List<Pair<T, String>>,
        initial: T,
        stacked: Boolean = true,
        onSelect: (T) -> Unit,
    ): View {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        var current = initial

        val pillTrack = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpPx(3f), dpPx(3f), dpPx(3f), dpPx(3f))
            background = GradientDrawable().apply {
                setColor(COLOR_PILL_BG)
                cornerRadius = 11f * dp
            }
        }
        val tabViews = ArrayList<Pair<T, TextView>>(options.size)

        fun refreshTabs() {
            for ((value, tv) in tabViews) {
                val selected = value == current
                tv.background = if (selected) {
                    GradientDrawable().apply {
                        setColor(COLOR_ACCENT_YELLOW)
                        cornerRadius = 9f * dp
                    }
                } else {
                    null
                }
                tv.setTextColor(if (selected) COLOR_ON_ACCENT else COLOR_TEXT_SECONDARY)
                tv.typeface = Typeface.create(
                    "sans-serif-medium",
                    if (selected) Typeface.BOLD else Typeface.NORMAL,
                )
            }
        }

        for ((value, label) in options) {
            val tv = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, if (options.size >= 5) 11.5f else 12.5f)
                setPadding(dpPx(8f), dpPx(7f), dpPx(8f), dpPx(7f))
                layoutParams = if (stacked) {
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                } else {
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        minWidth = dpPx(52f)
                    }
                }
                setOnClickListener {
                    if (current != value) {
                        current = value
                        refreshTabs()
                        onSelect(value)
                    }
                }
            }
            tabViews.add(value to tv)
            pillTrack.addView(tv)
        }
        refreshTabs()

        return if (stacked) {
            LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dpPx(8f), 0, dpPx(8f))
                addView(
                    TextView(ctx).apply {
                        text = title
                        setTextColor(COLOR_TEXT_PRIMARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setPadding(0, 0, 0, dpPx(8f))
                    },
                )
                addView(
                    pillTrack,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        } else {
            LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dpPx(9f), 0, dpPx(9f))
                addView(
                    TextView(ctx).apply {
                        text = title
                        setTextColor(COLOR_TEXT_PRIMARY)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f,
                        ).apply {
                            marginEnd = dpPx(10f)
                        }
                    },
                )
                addView(
                    pillTrack,
                    LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ),
                )
            }
        }
    }

    fun createColorThemeRow(
        ctx: Context,
        title: String,
        themes: List<Triple<String, String, Int>>,
        initial: String,
        rgbKey: String,
        onSelect: (String) -> Unit,
    ): View {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        var current = initial

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpPx(8f), 0, dpPx(8f))
        }
        container.addView(
            TextView(ctx).apply {
                text = title
                setTextColor(COLOR_TEXT_PRIMARY)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setPadding(0, 0, 0, dpPx(8f))
            },
        )
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val items = ArrayList<Triple<String, LinearLayout, TextView>>(themes.size)

        fun refresh() {
            for ((key, box, tv) in items) {
                val selected = key == current
                box.background = GradientDrawable().apply {
                    setColor(if (selected) COLOR_CHIP_BG_ON else COLOR_CHIP_BG_OFF)
                    cornerRadius = 10f * dp
                    setStroke(dpPx(1f), if (selected) COLOR_ACCENT_YELLOW else COLOR_CHIP_STROKE_OFF)
                }
                tv.setTextColor(if (selected) COLOR_CHIP_TEXT_ON else COLOR_TEXT_SECONDARY)
                tv.typeface = Typeface.create(
                    "sans-serif-medium",
                    if (selected) Typeface.BOLD else Typeface.NORMAL,
                )
            }
        }

        for ((index, triple) in themes.withIndex()) {
            val (key, label, dotColor) = triple
            val box = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dpPx(4f), dpPx(7f), dpPx(4f), dpPx(7f))
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                ).apply {
                    if (index > 0) marginStart = dpPx(5f)
                }
            }
            val dot = ColorDotView(ctx, dotColor, isRgb = key == rgbKey).apply {
                layoutParams = LinearLayout.LayoutParams(dpPx(14f), dpPx(14f))
            }
            val tv = TextView(ctx).apply {
                text = label
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                setPadding(0, dpPx(4f), 0, 0)
            }
            box.addView(dot)
            box.addView(tv)
            box.setOnClickListener {
                if (current != key) {
                    current = key
                    refresh()
                    onSelect(key)
                }
            }
            items.add(Triple(key, box, tv))
            row.addView(box)
        }
        refresh()
        container.addView(
            row,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )
        return container
    }

    @SuppressLint("ClickableViewAccessibility")
    fun createSliderRow(
        ctx: Context,
        title: String,
        minVal: Int,
        maxVal: Int,
        step: Int,
        initialVal: Int,
        formatValue: (Int) -> String,
        onChange: (Int) -> Unit,
    ): View {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        val safeStep = step.coerceAtLeast(1)
        val stepsCount = ((maxVal - minVal) / safeStep).coerceAtLeast(1)
        val clampedInit = initialVal.coerceIn(minVal, maxVal)

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpPx(8f), 0, dpPx(6f))
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(ctx).apply {
            text = title
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val valueTv = TextView(ctx).apply {
            text = formatValue(clampedInit)
            setTextColor(COLOR_ACCENT_YELLOW)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        header.addView(titleTv)
        header.addView(valueTv)
        container.addView(header)

        val seekBar = SeekBar(ctx).apply {
            max = stepsCount
            progress = ((clampedInit - minVal) / safeStep).coerceIn(0, stepsCount)
            splitTrack = false
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.WHITE)
                setSize(dpPx(16f), dpPx(16f))
                setStroke(dpPx(2f), COLOR_ACCENT_YELLOW)
            }
            progressDrawable = android.graphics.drawable.LayerDrawable(
                arrayOf(
                    GradientDrawable().apply {
                        setColor(0x2BFFFFFF)
                        cornerRadius = 3f * dp
                    },
                    android.graphics.drawable.ClipDrawable(
                        GradientDrawable().apply {
                            setColor(COLOR_ACCENT_YELLOW)
                            cornerRadius = 3f * dp
                        },
                        Gravity.START,
                        android.graphics.drawable.ClipDrawable.HORIZONTAL,
                    ),
                ),
            ).apply {
                setId(0, android.R.id.background)
                setId(1, android.R.id.progress)
            }
            setPadding(dpPx(8f), dpPx(8f), dpPx(8f), dpPx(8f))
            // Only lock parent interception once horizontal drag exceeds slop so vertical scrolling never jumps value
            val dragSlop = (ViewConfiguration.get(ctx).scaledTouchSlop * 0.5f).coerceAtLeast(4f * dp)
            var downX = 0f
            var downY = 0f
            var horizontalLocked = false
            setOnTouchListener { v, ev ->
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = ev.x
                        downY = ev.y
                        horizontalLocked = false
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!horizontalLocked) {
                            val dx = kotlin.math.abs(ev.x - downX)
                            val dy = kotlin.math.abs(ev.y - downY)
                            if (dx > dragSlop && dx > dy) {
                                horizontalLocked = true
                                v.parent?.requestDisallowInterceptTouchEvent(true)
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        if (horizontalLocked) {
                            horizontalLocked = false
                            v.parent?.requestDisallowInterceptTouchEvent(false)
                        }
                    }
                }
                false
            }
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                    val next = (minVal + progress * safeStep).coerceIn(minVal, maxVal)
                    valueTv.text = formatValue(next)
                    if (fromUser) {
                        onChange(next)
                    }
                }
                override fun onStartTrackingTouch(sb: SeekBar?) = Unit
                override fun onStopTrackingTouch(sb: SeekBar?) = Unit
            })
        }
        container.addView(
            seekBar,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dpPx(32f),
            ).apply {
                topMargin = dpPx(2f)
            },
        )
        return container
    }

    fun createChipGrid(ctx: Context, items: List<ChipToggleItem>, columns: Int = 3): View {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        val safeCols = columns.coerceAtLeast(1)

        val grid = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dpPx(4f), 0, dpPx(8f))
        }

        var idx = 0
        while (idx < items.size) {
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    if (idx > 0) topMargin = dpPx(6f)
                }
            }
            for (c in 0 until safeCols) {
                val itemIndex = idx + c
                if (itemIndex < items.size) {
                    val item = items[itemIndex]
                    var checked = item.initialChecked
                    val chip = TextView(ctx).apply {
                        text = item.label
                        gravity = Gravity.CENTER
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                        setPadding(dpPx(6f), dpPx(8f), dpPx(6f), dpPx(8f))
                        layoutParams = LinearLayout.LayoutParams(
                            0,
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            1f,
                        ).apply {
                            if (c > 0) marginStart = dpPx(6f)
                        }
                    }
                    fun applyChipStyle() {
                        chip.background = GradientDrawable().apply {
                            setColor(if (checked) COLOR_CHIP_BG_ON else COLOR_CHIP_BG_OFF)
                            cornerRadius = 10f * dp
                            setStroke(
                                dpPx(1f),
                                if (checked) COLOR_ACCENT_YELLOW else COLOR_CHIP_STROKE_OFF,
                            )
                        }
                        chip.setTextColor(if (checked) COLOR_CHIP_TEXT_ON else COLOR_TEXT_SECONDARY)
                        chip.typeface = Typeface.create(
                            "sans-serif-medium",
                            if (checked) Typeface.BOLD else Typeface.NORMAL,
                        )
                    }
                    applyChipStyle()
                    chip.setOnClickListener {
                        checked = !checked
                        applyChipStyle()
                        item.onToggle(checked)
                    }
                    row.addView(chip)
                } else {
                    row.addView(
                        View(ctx).apply {
                            layoutParams = LinearLayout.LayoutParams(0, 1, 1f).apply {
                                if (c > 0) marginStart = dpPx(6f)
                            }
                        },
                    )
                }
            }
            grid.addView(row)
            idx += safeCols
        }
        return grid
    }

    fun createPrimaryActionButton(ctx: Context, label: String, onClick: () -> Unit): TextView {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        return TextView(ctx).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(COLOR_ON_ACCENT)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            background = GradientDrawable().apply {
                setColor(COLOR_ACCENT_YELLOW)
                cornerRadius = 13f * dp
            }
            setPadding(dpPx(14f), dpPx(11f), dpPx(14f), dpPx(11f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dpPx(4f)
                bottomMargin = dpPx(6f)
            }
            setOnClickListener { onClick() }
        }
    }

    fun createSecondaryActionButton(ctx: Context, label: String, onClick: () -> Unit): TextView {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        return TextView(ctx).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(COLOR_TEXT_PRIMARY)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            background = GradientDrawable().apply {
                setColor(COLOR_PILL_BG)
                cornerRadius = 11f * dp
                setStroke(dpPx(0.8f), COLOR_CHIP_STROKE_OFF)
            }
            setPadding(dpPx(12f), dpPx(9f), dpPx(12f), dpPx(9f))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dpPx(8f)
                bottomMargin = dpPx(4f)
            }
            setOnClickListener { onClick() }
        }
    }

    fun createHintText(ctx: Context, text: String): TextView {
        val dp = ctx.resources.displayMetrics.density
        fun dpPx(v: Float): Int = (v * dp).toInt()
        return TextView(ctx).apply {
            this.text = text
            setTextColor(COLOR_TEXT_MUTED)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setPadding(0, dpPx(6f), 0, dpPx(4f))
        }
    }

    // -------------------------------------------------------------------------
    // Custom lightweight views for native GameCube look
    // -------------------------------------------------------------------------

    private class GameCubeSwitchView(ctx: Context) : View(ctx) {
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = ctx.resources.displayMetrics.density * 1.1f
        }
        private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val argb = ArgbEvaluator()
        private var progress: Float = 0f
        private var animator: ValueAnimator? = null

        fun setChecked(checked: Boolean, animate: Boolean) {
            val target = if (checked) 1f else 0f
            animator?.cancel()
            if (!animate) {
                progress = target
                invalidate()
                return
            }
            animator = ValueAnimator.ofFloat(progress, target).apply {
                duration = 180L
                interpolator = panelInterpolator
                addUpdateListener {
                    progress = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            animator?.cancel()
            animator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val r = h * 0.5f

            val trackOff = 0xFF26282E.toInt()
            val trackOn = COLOR_ACCENT_YELLOW
            trackPaint.color = argb.evaluate(progress, trackOff, trackOn) as Int
            canvas.drawRoundRect(0f, 0f, w, h, r, r, trackPaint)

            if (progress < 0.99f) {
                strokePaint.color = Color.argb(((1f - progress) * 48f).toInt(), 255, 255, 255)
                val halfS = strokePaint.strokeWidth * 0.5f
                canvas.drawRoundRect(halfS, halfS, w - halfS, h - halfS, r, r, strokePaint)
            }

            val pad = h * 0.14f
            val thumbR = (h - pad * 2f) * 0.5f
            val cx = pad + thumbR + (w - (pad + thumbR) * 2f) * progress
            val cy = h * 0.5f
            val thumbOff = 0xFF8E929B.toInt()
            thumbPaint.color = argb.evaluate(progress, thumbOff, Color.WHITE) as Int
            canvas.drawCircle(cx, cy, thumbR, thumbPaint)
        }
    }

    private class ColorDotView(
        ctx: Context,
        private val dotColor: Int,
        private val isRgb: Boolean,
    ) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private var shaderBuilt = false

        override fun onDraw(canvas: Canvas) {
            val cx = width * 0.5f
            val cy = height * 0.5f
            val r = minOf(cx, cy)
            if (r <= 0f) return
            if (isRgb && !shaderBuilt) {
                paint.shader = SweepGradient(
                    cx,
                    cy,
                    intArrayOf(
                        0xFFFF2E4D.toInt(),
                        0xFFFF9900.toInt(),
                        0xFF00E676.toInt(),
                        0xFF00D4FF.toInt(),
                        0xFFA855F7.toInt(),
                        0xFFFF2E4D.toInt(),
                    ),
                    null,
                )
                shaderBuilt = true
            } else if (!isRgb) {
                paint.color = dotColor
            }
            canvas.drawCircle(cx, cy, r, paint)
        }
    }

    private class BackChevronView(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = COLOR_TEXT_PRIMARY
            strokeWidth = ctx.resources.displayMetrics.density * 2.1f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()

        override fun onDraw(canvas: Canvas) {
            val cx = width * 0.5f
            val cy = height * 0.5f
            val s = minOf(width, height) * 0.24f
            path.reset()
            path.moveTo(cx + s * 0.55f, cy - s)
            path.lineTo(cx - s * 0.45f, cy)
            path.lineTo(cx + s * 0.55f, cy + s)
            canvas.drawPath(path, paint)
        }
    }
}
