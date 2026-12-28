package com.originhooks.app.xposed.handlers

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ApplicationInfo
import android.graphics.Color
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import org.luckypray.dexkit.DexKitBridge
import org.luckypray.dexkit.query.FindMethod
import org.luckypray.dexkit.query.matchers.MethodMatcher
import java.lang.reflect.Method
import java.util.Locale
import java.util.WeakHashMap

/**
 * Custom Super Resolution row inside GameCube's SR window
 * (`SuperResolutionView`, OriginOS 5).
 *
 * Stock SR has three levels (Original / High / Extreme). Extreme (state 2)
 * additionally drives frame interpolation through its own settings
 * channel `gamecube_frame_interpolation_for_sr` with hardcoded
 * (depress, target) values from the SR strategy (`a.f/g/h`).
 *
 * This hook injects a fourth "Custom" row below the Extreme row. Selecting
 * it applies Extreme SR (`S0(2)` path) but rewrites the SR-interpolation
 * channel with a user-picked (depress, targetFPS) pair, using the same
 * accepted depress values as the FI custom feature. Tapping a stock row
 * clears the custom selection.
 */
class GameCubeSrCustomHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK,
    )

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var cleanedUp: Boolean = false

    @Volatile
    private var persistedLoaded: Boolean = false

    @Volatile
    private var discoveredSrWriterMethod: Method? = null

    private class UiState(
        val targetLabel: TextView,
        val radioDot: TextView,
        var source: Int,
        var target: Int,
    )

    private val states = WeakHashMap<View, UiState>()

    fun install(classLoader: ClassLoader, appInfo: ApplicationInfo? = null) {
        reloadConfig()
        hookSuperResolutionView(classLoader)
        hookSrWriter(classLoader, appInfo)
        module.log(Log.INFO, TAG, "GameCube SR custom installed (enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null && key != enabledKey) return
        reloadConfig()
        module.log(Log.INFO, TAG, "GameCube SR custom enabled=$enabled")
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        discoveredSrWriterMethod = null
        synchronized(states) { states.clear() }
    }

    private fun reloadConfig() {
        enabled = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
    }

    // ---- persisted state in GameCube prefs (a7.y) + in-memory mirror ----

    @Synchronized
    private fun loadPersisted(ctx: Context) {
        if (persistedLoaded) return
        persistedLoaded = true
        runCatching {
            val sp = ctx.getSharedPreferences(GC_PREFS_FILE, Context.MODE_PRIVATE)
            SrCustomState.enabled = sp.getBoolean(KEY_SR_CUSTOM_ENABLED, false)
            SrCustomState.source = sp.getInt(KEY_SR_CUSTOM_SOURCE, 60).coerceIn(30, 120)
            SrCustomState.target = sp.getInt(KEY_SR_CUSTOM_TARGET, 120).coerceIn(60, 144)
            module.log(
                Log.INFO, TAG,
                "Loaded SR custom: enabled=${SrCustomState.enabled} ${SrCustomState.source}->${SrCustomState.target}",
            )
        }
    }

    private fun writeCustom(enabled: Boolean, source: Int, target: Int, ctx: Context?) {
        SrCustomState.enabled = enabled
        SrCustomState.source = source.coerceIn(30, 120)
        SrCustomState.target = target.coerceIn(60, 144)
        runCatching {
            ctx?.getSharedPreferences(GC_PREFS_FILE, Context.MODE_PRIVATE)?.edit()
                ?.putBoolean(KEY_SR_CUSTOM_ENABLED, enabled)
                ?.putInt(KEY_SR_CUSTOM_SOURCE, SrCustomState.source)
                ?.putInt(KEY_SR_CUSTOM_TARGET, SrCustomState.target)
                ?.apply()
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SR custom persist failed: ${err.message}")
        }
    }

    // ---- hooks ----

    private fun hookSuperResolutionView(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.gameassistant.superresolution.SuperResolutionView",
                false,
                classLoader,
            )
            var hooked = 0
            for (ctor in cls.declaredConstructors) {
                val params = ctor.parameterTypes
                if (params.size != 4) continue
                if (params[0] != Context::class.java) continue
                if (params[1] != android.util.AttributeSet::class.java) continue
                if (params[2] != Integer.TYPE) continue
                ctor.isAccessible = true
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (enabled) {
                            (chain.thisObject as? View)?.let { injectCustomRow(it) }
                        }
                        res
                    }
                hooked++
            }
            // Stock rows clear the SR custom selection before stock handling.
            findOnClickMethod(cls)?.let { m ->
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val clicked = chain.getArg(0) as? View
                        if (clicked != null && isStandardRow(clicked)) {
                            if (SrCustomState.enabled) {
                                writeCustom(false, SrCustomState.source, SrCustomState.target, clicked.context)
                            }
                            findSrView(clicked)?.let { refreshRadio(it) }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked SuperResolutionView SR custom ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SR custom hook skipped: ${err.message}")
        }
    }

    /**
     * Intercept the stock SR-interpolation settings writer:
     *  OS5 a7.t.a, OS6 com.vivo.common.utils.l0.a, OS7 com.vivo.common.utils.s0.a
     * signature (Context, boolean on, int pid, int depress, int target, int gameIndex).
     *
     * While SR Custom is active, keep the stock pid/gameIndex arguments (they
     * are computed internally by GameCube and are always correct for the
     * current game) but replace depress/target with the user's pair. This also
     * corrects any later stock write that would otherwise overwrite our
     * custom pair after the SR state settles.
     */
    private fun hookSrWriter(classLoader: ClassLoader, appInfo: ApplicationInfo?) {
        val candidates = listOf(
            "a7.t",                         // OS5
            "com.vivo.common.utils.l0",     // OS6
            "com.vivo.common.utils.s0",     // OS7
        )
        var hookedAny = false
        for (className in candidates) {
            runCatching {
                val cls = Class.forName(className, false, classLoader)
                var hooked = 0
                for (m in cls.declaredMethods) {
                    if (!isSrWriterSignature(m)) continue
                    if (hookSrWriterMethod(m, className)) hooked++
                }
                if (hooked > 0) {
                    module.log(Log.INFO, TAG, "Hooked SR interp writer $className ($hooked methods)")
                    hookedAny = true
                }
            }
        }
        // DexKit fallback for newer GameCube builds where the obfuscated class name shifted
        if (!hookedAny && appInfo != null && !appInfo.sourceDir.isNullOrEmpty()) {
            runCatching {
                System.loadLibrary("dexkit")
                DexKitBridge.create(appInfo.sourceDir).use { bridge ->
                    val found = bridge.findMethod(
                        FindMethod.create().matcher(
                            MethodMatcher.create()
                                .usingStrings("gamecube_frame_interpolation_for_sr")
                                .paramTypes(
                                    Context::class.java,
                                    java.lang.Boolean.TYPE,
                                    Integer.TYPE,
                                    Integer.TYPE,
                                    Integer.TYPE,
                                    Integer.TYPE,
                                ),
                        ),
                    )
                    for (md in found) {
                        runCatching {
                            val m = md.getMethodInstance(classLoader)
                            if (hookSrWriterMethod(m, "dexkit:${m.declaringClass.name}#${m.name}")) {
                                module.log(
                                    Log.INFO,
                                    TAG,
                                    "Hooked SR interp writer ${m.declaringClass.name}#${m.name} (dexkit)",
                                )
                                hookedAny = true
                            }
                        }
                    }
                }
            }.onFailure { err ->
                module.log(Log.INFO, TAG, "DexKit SR writer scan skipped: ${err.message}")
            }
        }
        if (!hookedAny) module.log(Log.WARN, TAG, "SR interp writer hook not installed")
    }

    private fun isSrWriterSignature(m: Method): Boolean {
        val p = m.parameterTypes
        return p.size == 6 &&
            p[0] == Context::class.java &&
            p[1] == java.lang.Boolean.TYPE &&
            p[2] == Integer.TYPE &&
            p[3] == Integer.TYPE &&
            p[4] == Integer.TYPE &&
            p[5] == Integer.TYPE
    }

    private fun hookSrWriterMethod(m: Method, label: String): Boolean = runCatching {
        m.isAccessible = true
        if (discoveredSrWriterMethod == null) discoveredSrWriterMethod = m
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                val ctx = chain.getArg(0) as? Context
                val on = chain.getArg(1) as? Boolean == true
                if (ctx != null && on) {
                    loadPersisted(ctx)
                    if (SrCustomState.enabled) {
                        val pid = (chain.getArg(2) as? Number)?.toInt() ?: -1
                        val gameIndex = (chain.getArg(5) as? Number)?.toInt() ?: -1
                        val target = SrCustomState.target.coerceIn(60, 144)
                        val depress = depressFor(SrCustomState.source, target)
                        if (pid > 0 && gameIndex >= 0) {
                            val value = "1:$gameIndex:$pid:$depress:$target"
                            val wrote = runCatching {
                                android.provider.Settings.System.putString(
                                    ctx.contentResolver,
                                    "gamecube_frame_interpolation_for_sr",
                                    value,
                                )
                                true
                            }.getOrDefault(false)
                            if (wrote) {
                                module.log(
                                    Log.INFO,
                                    TAG,
                                    "SR writer override ($label): pid=$pid gameIndex=$gameIndex depress=$depress target=$target",
                                )
                                return@intercept null
                            }
                        }
                    }
                }
                chain.proceed()
            }
        true
    }.getOrDefault(false)

    private fun findOnClickMethod(cls: Class<*>): java.lang.reflect.Method? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val m = cur.declaredMethods.firstOrNull {
                it.name == "onClick" &&
                    it.parameterCount == 1 &&
                    it.parameterTypes[0] == View::class.java
            }
            if (m != null) return m
            cur = cur.superclass
        }
        return null
    }

    private fun isStandardRow(view: View): Boolean {
        val res = view.resources
        val pkg = view.context.packageName
        val ids = listOf(
            "layout_original_resolution",
            "layout_high_resolution",
            "layout_extreme_resolution",
            "rb_original",
            "rb_high",
            "rb_extreme",
        ).map { res.getIdentifier(it, "id", pkg) }.filter { it != 0 }.toSet()
        return view.id in ids
    }

    private fun findSrView(from: View): View? {
        var cur: View? = from
        while (cur != null) {
            if (cur.javaClass.name == SR_VIEW_CLASS) return cur
            cur = cur.parent as? View
        }
        return null
    }

    // ---- UI ----

    private fun injectCustomRow(srView: View) {
        runCatching {
            if (srView.findViewWithTag<View>(ROW_TAG) != null) return
            val ctx = srView.context ?: return
            loadPersisted(ctx)
            val pkg = ctx.packageName
            val res = srView.resources
            fun idOf(name: String): Int = res.getIdentifier(name, "id", pkg)

            val extremeRow = srView.findViewById<View>(idOf("layout_extreme_resolution"))
                ?: srView.findViewById<View>(idOf("rb_extreme"))
                ?: return
            val parent = extremeRow.parent as? ViewGroup ?: return

            val density = ctx.resources.displayMetrics.density
            fun dp(v: Float): Int = (v * density).toInt().coerceAtLeast(1)

            val sample = extremeRow.findViewById<TextView>(idOf("tv_extreme_resolution"))
                ?: srView.findViewById<TextView>(idOf("tv_extreme_resolution"))
            val textColor = sample?.currentTextColor ?: Color.WHITE
            val dimColor = Color.argb(200, 200, 200, 205)
            val smallPx = 12f * ctx.resources.displayMetrics.scaledDensity
            val titlePx = (sample?.textSize ?: smallPx).coerceAtMost(16f * ctx.resources.displayMetrics.scaledDensity)

            val radioDot = TextView(ctx).apply {
                tag = RADIO_TAG
                text = "●"
                setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx)
                setTextColor(Color.YELLOW)
                gravity = Gravity.CENTER
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            }
            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(ctx).apply {
                    text = "Custom"
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, titlePx)
                    setTextColor(textColor)
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                })
                addView(radioDot)
            }

            fun box(tag: String): Pair<LinearLayout, TextView> {
                val caption = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, smallPx)
                    setTextColor(dimColor)
                    gravity = Gravity.CENTER
                }
                val value = TextView(ctx).apply {
                    this.tag = tag
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, smallPx * 1.7f)
                    setTextColor(textColor)
                    typeface = android.graphics.Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                }
                val b = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = android.graphics.drawable.GradientDrawable().apply {
                        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                        cornerRadius = dp(10f).toFloat()
                        setColor(Color.argb(120, 70, 70, 76))
                    }
                    setPadding(dp(10f), dp(8f), dp(10f), dp(8f))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(caption)
                    addView(value)
                }
                return b to value
            }
            val (sourceBox, sourceTv) = box(SOURCE_TAG)
            val (targetBox, targetTv) = box(TARGET_TAG)
            (sourceBox.findViewById<TextView>(0) as? TextView)?.text = captionGameFps()
            (targetBox.findViewById<TextView>(0) as? TextView)?.text = captionInterpFps()
            val arrow = TextView(ctx).apply {
                text = "→"
                setTextSize(TypedValue.COMPLEX_UNIT_PX, smallPx * 1.4f)
                setTextColor(dimColor)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    leftMargin = dp(6f); rightMargin = dp(6f)
                }
            }
            val panels = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(sourceBox)
                addView(arrow)
                addView(targetBox)
            }
            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                tag = ROW_TAG
                addView(header)
                // Live hint sits between header and panels (window
                // scrolls; anything below the panels is off-screen).
                addView(TextView(ctx).apply {
                    tag = HINT_TAG
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * ctx.resources.displayMetrics.scaledDensity)
                    setTextColor(dimColor)
                    gravity = Gravity.START
                    setPadding(dp(17f), dp(2f), dp(17f), dp(4f))
                })
                addView(panels)
            }

            val state = UiState(
                targetLabel = targetTv,
                radioDot = radioDot,
                source = SrCustomState.source,
                target = SrCustomState.target,
            )
            synchronized(states) { states[srView] = state }
            refreshTexts(state)
            startHintUpdater(srView, state)
            if (SrCustomState.enabled) {
                state.radioDot.visibility = View.VISIBLE
                uncheckStockRadios(srView)
            }

            header.setOnClickListener { activateCustom(srView, state) }
            sourceBox.setOnClickListener {
                state.source = cycle(state.source, SOURCE_VALUES)
                if (state.target <= state.source) {
                    state.target = TARGET_VALUES.firstOrNull { it > state.source } ?: 144
                }
                refreshTexts(state)
                writeCustom(state.radioDot.visibility == View.VISIBLE, state.source, state.target, ctx)
                if (state.radioDot.visibility == View.VISIBLE) {
                    srView.postDelayed({ applyCustom(srView, state) }, APPLY_DELAY_MS)
                }
            }
            targetBox.setOnClickListener {
                state.target = cycle(state.target, TARGET_VALUES)
                if (state.target <= state.source) {
                    state.source = SOURCE_VALUES.lastOrNull { it < state.target } ?: 30
                }
                refreshTexts(state)
                writeCustom(state.radioDot.visibility == View.VISIBLE, state.source, state.target, ctx)
                if (state.radioDot.visibility == View.VISIBLE) {
                    srView.postDelayed({ applyCustom(srView, state) }, APPLY_DELAY_MS)
                }
            }

            insertBelow(parent, extremeRow, root, srView)
            module.log(Log.INFO, TAG, "Injected SR Custom row into SuperResolutionView")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SR custom row injection skipped: ${err.message}")
        }
    }

    private fun captionGameFps(): String = when (Locale.getDefault().language) {
        "ru" -> "В игре"
        "zh" -> "游戏中"
        "vi" -> "Trong game"
        else -> "In game"
    }

    private fun captionInterpFps(): String = when (Locale.getDefault().language) {
        "ru" -> "Интерполяция"
        "zh" -> "插帧"
        "vi" -> "Nội suy"
        else -> "Interpolation"
    }

    private fun refreshTexts(state: UiState) {
        state.targetLabel.text = ""
        // values are rendered by the two boxes; keep references simple:
        val root = state.targetLabel.parent?.parent as? ViewGroup ?: return
        // source value tv is the other tagged view in the same row
        val srcTv = root.findViewWithTag<TextView>(SOURCE_TAG)
        val tgtTv = root.findViewWithTag<TextView>(TARGET_TAG)
        srcTv?.text = "${state.source} FPS"
        tgtTv?.text = "${state.target} FPS"
    }

    private fun insertBelow(parent: ViewGroup, anchor: View, newView: View, srView: View) {
        // OriginOS 7 layout has an extra VAA switch but the same chain shape;
        // insert cleanly by anchoring our row below Extreme and moving the
        // tips label's top constraint below our row (no margin stacking).
        if (insertBelowOs7(parent, anchor, newView, srView)) return
        // Clone the tv_frame_tips params: anchored below the extreme row,
        // full width — exactly where the Custom block must sit.
        val pkg = srView.context.packageName
        val tips = srView.findViewById<View>(
            srView.resources.getIdentifier("tv_frame_tips", "id", pkg)
        )
        val srcView = tips ?: anchor
        if (srcView.id == 0) srcView.id = View.generateViewId()
        if (anchor.id == 0) anchor.id = View.generateViewId()
        val lp = cloneLayoutParams(srcView) ?: run {
            newView.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
            parent.addView(newView, parent.indexOfChild(anchor) + 1)
            // Push the tips and everything below by our measured height.
            newView.post { pushDownBelow(parent, anchor, newView.height) }
            return
        }
        retargetTopAnchor(lp, srcView.layoutParams, srcView.id, anchor.id)
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        (lp as? ViewGroup.MarginLayoutParams)?.let { m ->
            m.leftMargin = 0
            m.rightMargin = 0
        }
        newView.layoutParams = lp
        parent.addView(newView, parent.indexOfChild(anchor) + 1)
        newView.post { pushDownBelow(parent, anchor, newView.height) }
    }

    private fun insertBelowOs7(parent: ViewGroup, anchor: View, newView: View, srView: View): Boolean {
        val hasOs7Writer = runCatching {
            Class.forName("com.vivo.common.utils.s0", false, srView.context.classLoader)
            true
        }.getOrDefault(false)
        if (!hasOs7Writer) return false
        return runCatching {
            val pkg = srView.context.packageName
            val res = srView.resources
            val highId = res.getIdentifier("layout_high_resolution", "id", pkg)
            if (anchor.id == 0) anchor.id = View.generateViewId()
            val lp = cloneLayoutParams(anchor) ?: return false
            if (highId != 0) retargetTopAnchor(lp, anchor.layoutParams, highId, anchor.id)
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            (lp as? ViewGroup.MarginLayoutParams)?.let { m ->
                m.leftMargin = 0
                m.rightMargin = 0
                m.topMargin = 0
            }
            val rowId = View.generateViewId()
            newView.id = rowId
            newView.layoutParams = lp
            parent.addView(newView, parent.indexOfChild(anchor) + 1)
            val tipsId = res.getIdentifier("tv_frame_tips", "id", pkg)
            if (tipsId != 0) {
                srView.findViewById<View>(tipsId)?.let { tips ->
                    tips.layoutParams?.let { tlp ->
                        retargetTopAnchor(tlp, tlp, anchor.id, rowId)
                        tips.requestLayout()
                    }
                }
            }
            parent.requestLayout()
            true
        }.getOrDefault(false)
    }

    private fun pushDownBelow(parent: ViewGroup, anchor: View, height: Int) {
        if (height <= 0) return
        val idx = parent.indexOfChild(anchor)
        for (i in idx + 1 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child.tag == ROW_TAG) continue
            (child.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
                params.topMargin += height
            }
        }
        parent.requestLayout()
    }

    private fun cloneLayoutParams(srcView: View): ViewGroup.LayoutParams? {
        val srcLp = srcView.layoutParams ?: return null
        val lpClass = srcLp.javaClass
        val whCtor = lpClass.constructors.firstOrNull { ctor ->
            ctor.parameterCount == 2 &&
                ctor.parameterTypes[0] == Integer.TYPE &&
                ctor.parameterTypes[1] == Integer.TYPE
        } ?: return null
        return runCatching {
            val lp = whCtor.newInstance(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ) as ViewGroup.LayoutParams
            var fieldCls: Class<*>? = lpClass
            while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
                for (field in fieldCls.declaredFields) {
                    if (field.type != Integer.TYPE) continue
                    runCatching {
                        field.isAccessible = true
                        field.setInt(lp, field.getInt(srcLp))
                    }
                }
                fieldCls = fieldCls.superclass
            }
            lp
        }.getOrNull()
    }

    private fun retargetTopAnchor(
        lp: ViewGroup.LayoutParams,
        srcLp: ViewGroup.LayoutParams,
        fromId: Int,
        toId: Int,
    ) {
        if (fromId == 0 || toId == 0 || fromId == toId) return
        var fieldCls: Class<*>? = lp.javaClass
        while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
            for (field in fieldCls.declaredFields) {
                if (field.type != Integer.TYPE) continue
                runCatching {
                    field.isAccessible = true
                    if (field.getInt(srcLp) == fromId) field.setInt(lp, toId)
                }
            }
            fieldCls = fieldCls.superclass
        }
    }

    private fun refreshRadio(srView: View) {
        synchronized(states) { states.remove(srView) }
    }

    private fun uncheckStockRadios(srView: View) {
        val ctx = srView.context ?: return
        val pkg = ctx.packageName
        for (name in listOf("rb_original", "rb_high", "rb_extreme")) {
            val id = srView.resources.getIdentifier(name, "id", pkg)
            if (id == 0) continue
            val rb = srView.findViewById<View>(id) ?: continue
            runCatching {
                rb.javaClass.methods
                    .firstOrNull { it.name == "setChecked" && it.parameterCount == 1 }
                    ?.invoke(rb, false)
            }
        }
        // Hide stock selection dots.
        synchronized(states) { states[srView] }?.radioDot?.visibility = View.VISIBLE
    }

    private fun activateCustom(srView: View, state: UiState) {
        writeCustom(true, state.source, state.target, srView.context)
        state.radioDot.visibility = View.VISIBLE
        uncheckStockRadios(srView)
        srView.postDelayed({ applyCustom(srView, state) }, APPLY_DELAY_MS)
        module.log(Log.INFO, TAG, "SR Custom activated: ${state.source} -> ${state.target}")
    }

    private fun applyCustom(srView: View, state: UiState) {
        runCatching {
            val ctx = srView.context ?: return
            // 1) Apply stock Extreme (state 2) through the SR presenter.
            invokeSrLevel(srView, 2)
            // 2) Rewrite the SR interpolation channel with our pair.
            // t.a signature: (ctx, on, pid, depress, target, gameIndexF) —
            // gameIndex comes from the SR strategy (f17045w.f()), not from
            // b7.u. Writing (gameIndex, pid, ...) here produced a malformed
            // string the Iris driver silently ignored.
            val gameIndex = currentGameIndex(ctx)
            val pid = currentGamePid(ctx)
            val depress = depressFor(state.source, state.target)
            val ok = writeSrInterpConfig(ctx, pid, depress, state.target, gameIndex)
            module.log(
                Log.INFO, TAG,
                "SR Custom applied: level=2 gameIndex=$gameIndex pid=$pid depress=$depress target=${state.target} wrote=$ok",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SR custom apply failed: ${err.message}")
        }
    }

    private fun invokeSrLevel(srView: View, level: Int) {
        runCatching {
            val cl = srView.context.classLoader
            var cls: Class<*>? = srView.javaClass
            while (cls != null) {
                val field = cls.declaredFields.firstOrNull { f ->
                    runCatching {
                        f.type.methods.any {
                            it.name == "a" && it.parameterCount == 1 &&
                                it.parameterTypes[0] == Integer.TYPE
                        }
                    }.getOrDefault(false)
                }
                if (field != null) {
                    field.isAccessible = true
                    val presenter = field.get(srView) ?: return
                    val m = field.type.getMethod("a", Integer.TYPE)
                    m.isAccessible = true
                    m.invoke(presenter, level)
                    return
                }
                cls = cls.superclass
            }
            module.log(Log.WARN, TAG, "SR presenter field not found")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SR level invoke failed: ${err.message}")
        }
    }

    private fun currentGameIndex(ctx: Context): Int {
        val cl = ctx.classLoader
        // OS7 (GameCube 15.x): r.Y0() is the display rotation, not a game
        // index. Read the SR strategy's game index instead.
        os7SrGameIndex(ctx)?.let { return it }
        // OS5: b7.u.l0().W0() ; OS6: com.vivo.gameassistant.p.V().W0()/R0()/X0()
        val candidates = listOf(
            Triple("b7.u", "l0", listOf("W0", "R0")),
            Triple("com.vivo.gameassistant.p", "V", listOf("W0", "R0", "X0")),
        )
        for ((clsName, factory, names) in candidates) {
            val inst = runCatching { Class.forName(clsName, false, cl).getMethod(factory).invoke(null) }.getOrNull() ?: continue
            for (name in names) {
                val m = inst.javaClass.methods.firstOrNull { it.name == name && it.parameterCount == 0 && it.returnType == Integer.TYPE } ?: continue
                val v = (m.invoke(inst) as? Number)?.toInt() ?: continue
                if (v >= 0) return v
            }
        }
        return -1
    }

    private fun os7SrGameIndex(ctx: Context): Int? {
        val cl = ctx.classLoader
        val hasOs7Manager = runCatching {
            Class.forName("com.vivo.gameassistant.r", false, cl)
            true
        }.getOrDefault(false)
        if (!hasOs7Manager) return null
        // 1) Live SR strategy: r.V().D0() -> field C -> f().
        //    The controller may not be constructed yet; fall through if so.
        runCatching {
            val rInst = Class.forName("com.vivo.gameassistant.r", false, cl).getMethod("V").invoke(null)
            val ctrl = rInst.javaClass.methods
                .firstOrNull { it.name == "D0" && it.parameterCount == 0 }
                ?.invoke(rInst)
            if (ctrl != null) {
                val fld = ctrl.javaClass.declaredFields.firstOrNull { it.name == "C" }
                if (fld != null) {
                    fld.isAccessible = true
                    val strat = fld.get(ctrl)
                    if (strat != null) {
                        var c: Class<*>? = strat.javaClass
                        while (c != null) {
                            val m = c.declaredMethods.firstOrNull {
                                it.name == "f" && it.parameterCount == 0 && it.returnType == Integer.TYPE
                            }
                            if (m != null) {
                                m.isAccessible = true
                                val v = (m.invoke(strat) as? Number)?.toInt()
                                if (v != null && v >= 0) return v
                                break
                            }
                            c = c.superclass
                        }
                    }
                }
            }
        }
        // 2) Emulate the stock strategy f() using uc.f.f51948a + uc.e.h().
        return runCatching {
            val pkg = pkgFromCl(cl) ?: return@runCatching null
            val fCls = Class.forName("uc.f", false, cl)
            val list = (fCls.getField("f51948a").get(null) as? List<Any?>) ?: emptyList<Any?>()
            if (list.isEmpty()) return@runCatching 3
            if (pkg == "com.miHoYo.Yuanshen" || pkg == "com.miHoYo.ys.bilibili") return@runCatching 3
            val item = list.firstOrNull { it != null && runCatching { it.javaClass.getMethod("s").invoke(it) as? String }.getOrNull() == pkg }
                ?: return@runCatching 0
            (runCatching { item.javaClass.getMethod("h").invoke(item) as? Number }.getOrNull()?.toInt()) ?: 0
        }.getOrNull()
    }

    private fun currentGamePid(ctx: Context): Int {
        runCatching {
            val cl = ctx.classLoader
            val pkg = pkgFromCl(cl) ?: return -1
            // OS5: z0.P(Context,String) returns int pid; OS6: e0 may differ.
            for (clsName in listOf("com.vivo.gameassistant.utils.z0","com.vivo.gameassistant.utils.e0","com.vivo.gameassistant.utils.i0")) {
                val util = runCatching { Class.forName(clsName, false, cl) }.getOrNull() ?: continue
                val m = util.methods.firstOrNull {
                    it.name == "P" && it.parameterCount == 2 &&
                        it.parameterTypes[0] == Context::class.java &&
                        it.parameterTypes[1] == String::class.java &&
                        (it.returnType == Integer.TYPE || it.returnType == java.lang.Integer.TYPE)
                } ?: continue
                val v = (m.invoke(null, ctx, pkg) as? Number)?.toInt() ?: continue
                if (v > 0) return v
            }
            // OS7: controller field Y (set by w1) or r.V().T0() (mPid).
            runCatching {
                val rInst = Class.forName("com.vivo.gameassistant.r", false, cl).getMethod("V").invoke(null)
                val ctrl = rInst.javaClass.methods
                    .firstOrNull { it.name == "D0" && it.parameterCount == 0 }
                    ?.invoke(rInst)
                if (ctrl != null) {
                    val fld = ctrl.javaClass.declaredFields.firstOrNull { it.name == "Y" && it.type == Integer.TYPE }
                    if (fld != null) {
                        fld.isAccessible = true
                        val v = fld.getInt(ctrl)
                        if (v > 0) return v
                    }
                }
                val m = rInst.javaClass.methods.firstOrNull {
                    it.name == "T0" && it.parameterCount == 0 && it.returnType == Integer.TYPE
                }
                val v = (m?.invoke(rInst) as? Number)?.toInt() ?: -1
                if (v > 0) return v
            }
            // OS7: ActivityManagerNative.getPidByPkgName via m.A0(pkg).
            runCatching {
                val util = Class.forName("com.vivo.common.utils.m", false, cl)
                val m = util.methods.firstOrNull {
                    it.name == "A0" && it.parameterCount == 1 &&
                        it.parameterTypes[0] == String::class.java &&
                        it.returnType == Integer.TYPE
                } ?: return@runCatching
                val v = (m.invoke(null, pkg) as? Number)?.toInt() ?: -1
                if (v > 0) return v
            }
            runCatching {
                val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
                val v = am?.runningAppProcesses?.firstOrNull { it.processName == pkg }?.pid ?: 0
                if (v > 0) return v
            }
        }
        return -1
    }

    private fun pkgFromCl(cl: ClassLoader): String? {
        val candidates = listOf(
            Triple("b7.u", "l0", "X0"),                    // OS5
            Triple("com.vivo.gameassistant.p", "V", "O0"), // OS6
            Triple("com.vivo.gameassistant.r", "V", "U0"), // OS7
        )
        for ((clsName, factory, getter) in candidates) {
            val pkg = runCatching {
                val inst = Class.forName(clsName, false, cl).getMethod(factory).invoke(null) ?: return@runCatching null
                inst.javaClass.methods.firstOrNull { it.name == getter && it.parameterCount == 0 }?.invoke(inst) as? String
            }.getOrNull()
            if (!pkg.isNullOrEmpty()) return pkg
        }
        return null
    }

    private fun writeSrInterpConfig(
        ctx: Context,
        pid: Int,
        depress: Int,
        target: Int,
        gameIndexF: Int,
    ): Boolean = runCatching {
        discoveredSrWriterMethod?.let { m ->
            m.invoke(null, ctx, true, pid, depress, target, gameIndexF)
            return true
        }
        val cl = ctx.classLoader
        val candidates = listOf(
            "a7.t",                     // OS5
            "com.vivo.common.utils.l0", // OS6
            "com.vivo.common.utils.s0", // OS7
        )
        for (cn in candidates) {
            val tCls = runCatching { Class.forName(cn, false, cl) }.getOrNull() ?: continue
            val m = tCls.methods.firstOrNull { isSrWriterSignature(it) } ?: continue
            m.invoke(null, ctx, true, pid, depress, target, gameIndexF)
            return true
        }
        false
    }.getOrDefault(false)

    private fun depressFor(source: Int, target: Int): Int {
        val preferThird = target >= source * 24 / 10
        return when (target) {
            90 -> 45
            120 -> if (preferThird) 40 else 60
            144 -> if (preferThird) 48 else 72
            else -> if (preferThird) target / 3 else target / 2
        }.coerceIn(1, 144)
    }

    /**
     * Live hint under the SR Custom panels. The SR pair only drives the
     * display while the plain FI channel is off; when FI Boost/Custom is
     * active, the FI setting wins and this hint says so explicitly.
     */
    private fun startHintUpdater(srView: View, state: UiState) {
        lateinit var runnable: Runnable
        runnable = Runnable {
            if (!srView.isAttachedToWindow) return@Runnable
            runCatching {
                val hint = srView.findViewWithTag<TextView>(HINT_TAG) ?: return@Runnable
                val ctx = srView.context ?: return@Runnable
                val fi = settingsString(ctx, "gamecube_frame_interpolation")
                val sr = settingsString(ctx, "gamecube_frame_interpolation_for_sr")
                val fiPair = parsePair(fi)
                val srPair = parsePair(sr)
                val enabledCustom = state.radioDot.visibility == View.VISIBLE
                val text = when {
                    fiPair != null -> hintFiWins(fiPair)
                    srPair != null && enabledCustom -> hintSrActive(srPair)
                    srPair != null -> hintSrStockActive(srPair)
                    else -> hintOff()
                }
                if (hint.text.toString() != text) hint.text = text
            }
            srView.postDelayed(runnable, 1000L)
        }
        srView.post(runnable)
    }

    private fun settingsString(ctx: Context, key: String): String? = runCatching {
        android.provider.Settings.System.getString(ctx.contentResolver, key)
    }.getOrNull()

    private fun parsePair(value: String?): Pair<Int, Int>? {
        val parts = value?.split(":") ?: return null
        if (parts.size < 5 || parts[0] != "1") return null
        val depress = parts[3].toIntOrNull() ?: return null
        val target = parts[4].toIntOrNull() ?: return null
        if (depress <= 0 || target <= 0) return null
        return depress to target
    }

    private fun hintFiWins(pair: Pair<Int, Int>): String {
        val (d, t) = pair
        return when (Locale.getDefault().language) {
            "ru" -> "Сейчас работает: Интерполяция $d:$t — эта пара главнее SR"
            "zh" -> "当前生效：插帧 $d:$t（优先于超分）"
            "vi" -> "Đang áp dụng: Nội suy $d:$t (ưu tiên hơn SR)"
            else -> "Active now: Interpolation $d:$t — wins over SR"
        }
    }

    private fun hintSrActive(pair: Pair<Int, Int>): String {
        val (d, t) = pair
        return when (Locale.getDefault().language) {
            "ru" -> "Сейчас работает: SR Extreme Custom $d:$t"
            "zh" -> "当前生效：超分 Extreme 自定义 $d:$t"
            "vi" -> "Đang áp dụng: SR Extreme Custom $d:$t"
            else -> "Active now: SR Extreme Custom $d:$t"
        }
    }

    private fun hintSrStockActive(pair: Pair<Int, Int>): String {
        val (d, t) = pair
        return when (Locale.getDefault().language) {
            "ru" -> "Сейчас работает: SR Extreme $d:$t"
            "zh" -> "当前生效：超分 Extreme $d:$t"
            "vi" -> "Đang áp dụng: SR Extreme $d:$t"
            else -> "Active now: SR Extreme $d:$t"
        }
    }

    private fun hintOff(): String = when (Locale.getDefault().language) {
        "ru" -> "Интерполяция сейчас выключена"
        "zh" -> "插帧当前未开启"
        "vi" -> "Nội suy hiện đang tắt"
        else -> "Interpolation is currently off"
    }

    private fun cycle(current: Int, values: List<Int>): Int {
        val idx = values.indexOf(current)
        return if (idx < 0) values.first() else values[(idx + 1) % values.size]
    }

    companion object {
        private const val TAG = "OriginHooks/SrCustom"
        private const val ROW_TAG = "oh_sr_custom_row"
        private const val HINT_TAG = "oh_sr_custom_hint"
        private const val RADIO_TAG = "oh_sr_custom_radio"
        private const val SOURCE_TAG = "oh_sr_custom_source"
        private const val TARGET_TAG = "oh_sr_custom_target"
        private const val SR_VIEW_CLASS =
            "com.vivo.gameassistant.superresolution.SuperResolutionView"
        private const val GC_PREFS_FILE = "game_cube_assistantui"
        private const val KEY_SR_CUSTOM_ENABLED = "sr_custom_enabled"
        private const val KEY_SR_CUSTOM_SOURCE = "sr_custom_source"
        private const val KEY_SR_CUSTOM_TARGET = "sr_custom_target"
        private const val APPLY_DELAY_MS = 300L
        private val SOURCE_VALUES = listOf(30, 60, 90, 120)
        private val TARGET_VALUES = listOf(60, 90, 120, 144)
    }
}

