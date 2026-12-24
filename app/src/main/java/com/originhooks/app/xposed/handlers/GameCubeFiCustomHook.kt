package com.originhooks.app.xposed.handlers

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.Locale
import java.util.WeakHashMap

/**
 * "Custom" frame-interpolation picker inside the GameCube FI window
 * (com.vivo.gamecube, OriginOS 5).
 *
 * Injects an extra "Custom" row below the Optimize Power row of
 * `FrameInterViewV3` with two steppers:
 *  - left: in-game FPS (source frame rate), taps cycle 30/60/90/120;
 *  - right: desired output FPS after interpolation, taps cycle 60/90/120/144.
 *
 * Selecting Custom stores the choice in remote prefs and applies it through
 * the stock boost callback; `GameCubeUnlockHook` then synthesizes the V3
 * profile with exactly these values (depress derived like stock profiles).
 * Tapping any stock radio row clears the custom mode.
 */
class GameCubeFiCustomHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_GAMECUBE_UNLOCK,
    )

    @Volatile
    private var enabled: Boolean = false

    private class UiState(
        val sourceValue: TextView,
        val targetValue: TextView,
        val radioDot: View,
        var source: Int,
        var target: Int,
    )

    private val states = WeakHashMap<View, UiState>()

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookFrameInterViewV3(classLoader)
        module.log(Log.INFO, TAG, "GameCube FI custom picker installed (enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_FI_CUSTOM_ENABLED &&
            key != HookPreferences.KEY_FI_CUSTOM_SOURCE &&
            key != HookPreferences.KEY_FI_CUSTOM_TARGET
        ) {
            return
        }
        reloadConfig()
    }

    private fun reloadConfig() {
        enabled = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
    }

    @Volatile
    private var persistedLoaded: Boolean = false

    private fun prefCustomEnabled(): Boolean = FiCustomState.enabled

    private fun prefCustomSource(): Int = FiCustomState.source

    private fun prefCustomTarget(): Int = FiCustomState.target

    /**
     * Remote prefs are read-only from injected processes ("Read only
     * implementation" on edits), so Custom state is kept in [FiCustomState]
     * and persisted through GameCube's own SharedPreferences via `a7.y`.
     */

    private fun loadPersistedCustom(ctx: Context) {
        if (persistedLoaded) return
        persistedLoaded = true
        runCatching {
            val sp = ctx.getSharedPreferences(GC_PREFS_FILE, Context.MODE_PRIVATE)
            FiCustomState.enabled = sp.getBoolean(HookPreferences.KEY_FI_CUSTOM_ENABLED, false)
            FiCustomState.source = sp.getInt(HookPreferences.KEY_FI_CUSTOM_SOURCE, 60).coerceIn(30, 120)
            FiCustomState.target = sp.getInt(HookPreferences.KEY_FI_CUSTOM_TARGET, 120).coerceIn(60, 144)
            module.log(
                Log.INFO,
                TAG,
                "Loaded persisted FI custom: enabled=${FiCustomState.enabled} ${FiCustomState.source}->${FiCustomState.target}",
            )
        }
    }

    private fun writeCustom(enabled: Boolean, source: Int, target: Int, ctx: Context?) {
        FiCustomState.enabled = enabled
        FiCustomState.source = source.coerceIn(30, 120)
        FiCustomState.target = target.coerceIn(60, 144)
        runCatching {
            ctx?.getSharedPreferences(GC_PREFS_FILE, Context.MODE_PRIVATE)?.edit()
                ?.putBoolean(HookPreferences.KEY_FI_CUSTOM_ENABLED, enabled)
                ?.putInt(HookPreferences.KEY_FI_CUSTOM_SOURCE, FiCustomState.source)
                ?.putInt(HookPreferences.KEY_FI_CUSTOM_TARGET, FiCustomState.target)
                ?.apply()
            module.log(Log.INFO, TAG, "writeCustom enabled=$enabled $source->$target")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "writeCustom persist failed: ${err.message}")
        }
    }

    private fun hookFrameInterViewV3(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.gameassistant.frameinterpolation.frameinterstrategy.FrameInterViewV3",
                false,
                classLoader,
            )
            var hooked = 0
            for (ctor in cls.declaredConstructors) {
                val params = ctor.parameterTypes
                if (params.size != 5) continue
                if (params[0] != Context::class.java) continue
                if (params[1] != java.lang.Boolean.TYPE) continue
                if (params[2] != String::class.java) continue
                if (params[3] != Integer.TYPE) continue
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
            // Standard radio rows clear the custom mode before the stock handling.
            findOnClickMethod(cls)?.let { m ->
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val clicked = chain.getArg(0) as? View
                        val wasCustom = prefCustomEnabled()
                        val boostRow = clicked != null && isBoostRow(clicked)
                        if (clicked != null && isStandardRow(clicked)) {
                            writeCustom(false, prefCustomSource(), prefCustomTarget(), clicked.context)
                            (clicked.rootView as? View)?.let { refreshRadioFromPrefs(clicked) }
                        }
                        val res = chain.proceed()
                        // Stock view early-returns on Boost row when its
                        // internal selection already is BOOST (true while
                        // Custom is active, since Custom applies via BOOST),
                        // so the standard profile would never re-apply.
                        // Invoke the callback manually; if the view did
                        // process the click, the controller's same-state
                        // guard makes this second call a no-op.
                        if (wasCustom && boostRow && clicked != null) {
                            findFiView(clicked)?.let { fiView ->
                                fiView.postDelayed({ invokeBoostCallback(fiView) }, APPLY_DELAY_MS)
                            }
                        }
                        res
                    }
                hooked++
            }
            module.log(Log.INFO, TAG, "Hooked FrameInterViewV3 FI custom ($hooked)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FI custom hook skipped: ${err.message}")
        }
    }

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
            "layout_interpolation_close",
            "layout_boost_frame",
            "layout_opti_power",
            "rb_close",
            "rb_boost_frame",
            "rb_opti_power",
        ).map { res.getIdentifier(it, "id", pkg) }.filter { it != 0 }.toSet()
        return view.id in ids
    }

    private fun isBoostRow(view: View): Boolean {
        val res = view.resources
        val pkg = view.context.packageName
        val ids = listOf("layout_boost_frame", "rb_boost_frame")
            .map { res.getIdentifier(it, "id", pkg) }.filter { it != 0 }.toSet()
        return view.id in ids
    }

    private fun findFiView(from: View): View? {
        var cur: View? = from
        while (cur != null) {
            if (cur.javaClass.name ==
                "com.vivo.gameassistant.frameinterpolation.frameinterstrategy.FrameInterViewV3"
            ) {
                return cur
            }
            cur = cur.parent as? View
        }
        return null
    }

    private fun refreshRadioFromPrefs(anyView: View) {
        // Find the FI view root (the FrameInterViewV3 instance) by walking up.
        var cur: View? = anyView
        while (cur != null) {
            val state = synchronized(states) { states[cur] }
            if (state != null) {
                state.radioDot.visibility = View.GONE
                return
            }
            cur = cur.parent as? View
        }
    }

    private fun injectCustomRow(fiView: View) {
        runCatching {
            synchronized(states) { if (states.containsKey(fiView)) return }
            val ctx = fiView.context ?: return
            val pkg = ctx.packageName
            val res = fiView.resources
            fun idOf(name: String): Int = res.getIdentifier(name, "id", pkg)

            val content = fiView.findViewById<ViewGroup>(idOf("cc_has_sdk_root")) ?: return
            if (content.findViewWithTag<View>(ROW_TAG) != null) return
            val optiId = idOf("layout_opti_power")
            val boostId = idOf("layout_boost_frame")
            val effId = idOf("tv_effective_rule_des")
            if (optiId == 0 || boostId == 0) return
            val opti = content.findViewById<View>(optiId) ?: return
            val eff = content.findViewById<View>(effId)

            val density = ctx.resources.displayMetrics.density
            fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)

            val sample = fiView.findViewById<TextView>(idOf("tv_title_close"))
            val titleSizePx = sample?.textSize ?: (14f * ctx.resources.displayMetrics.scaledDensity)
            val titleColor = sample?.currentTextColor ?: Color.WHITE

            // Radio indicator (ring + inner dot), styled like stock VRadioButton.
            val ringBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.TRANSPARENT)
                setStroke(dp(2f), Color.argb(200, 255, 255, 255))
            }
            val radioDotBg = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#FFC107"))
            }
            val radioDot = View(ctx).apply {
                background = radioDotBg
                visibility = View.GONE
                layoutParams = FrameLayout.LayoutParams(dp(11f), dp(11f), Gravity.CENTER)
            }
            val radio = FrameLayout(ctx).apply {
                background = ringBg
                layoutParams = LinearLayout.LayoutParams(dp(22f), dp(22f)).apply {
                    marginStart = dp(10f)
                }
                addView(radioDot)
            }
            val headerLabel = TextView(ctx).apply {
                text = "Custom"
                setTextSize(TypedValue.COMPLEX_UNIT_PX, titleSizePx)
                setTextColor(titleColor)
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 1
                layoutParams = LinearLayout.LayoutParams(
                    0,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    1f,
                )
            }
            val header = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(17f), dp(14f), dp(17f), dp(2f))
                addView(headerLabel)
                addView(radio)
            }

            val lang = Locale.getDefault().language
            val sourceCaption = when (lang) {
                "ru" -> "В игре"
                "zh" -> "游戏内"
                else -> "In-game"
            }
            val targetCaption = when (lang) {
                "ru" -> "Интерполяция"
                "zh" -> "输出"
                else -> "Output"
            }

            fun stepBox(caption: String): Pair<LinearLayout, TextView> {
                val bg = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(10f).toFloat()
                    setColor(Color.argb(46, 255, 255, 255))
                    setStroke(dp(1f), Color.argb(70, 255, 255, 255))
                }
                val captionTv = TextView(ctx).apply {
                    text = caption
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * ctx.resources.displayMetrics.scaledDensity)
                    setTextColor(Color.argb(190, 255, 255, 255))
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
                val valueTv = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 20f * ctx.resources.displayMetrics.scaledDensity)
                    setTextColor(Color.WHITE)
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    maxLines = 1
                }
                val box = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    background = bg
                    setPadding(dp(8f), dp(8f), dp(8f), dp(8f))
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    addView(captionTv)
                    addView(valueTv)
                }
                return box to valueTv
            }

            val (sourceBox, sourceValueTv) = stepBox(sourceCaption)
            val (targetBox, targetValueTv) = stepBox(targetCaption)
            val arrow = TextView(ctx).apply {
                text = "→"
                setTextSize(TypedValue.COMPLEX_UNIT_PX, 18f * ctx.resources.displayMetrics.scaledDensity)
                setTextColor(Color.argb(200, 255, 255, 255))
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply {
                    marginStart = dp(6f)
                    marginEnd = dp(6f)
                }
            }
            val panels = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(17f), dp(8f), dp(17f), dp(14f))
                addView(sourceBox)
                addView(arrow)
                addView(targetBox)
            }

            val root = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                tag = ROW_TAG
                addView(header)
                // Live hint sits between header and panels: the window
                // scrolls, so anything below the panels is off-screen.
                addView(TextView(ctx).apply {
                    tag = HINT_TAG
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, 11f * ctx.resources.displayMetrics.scaledDensity)
                    setTextColor(Color.argb(200, 200, 200, 205))
                    gravity = Gravity.START
                    setPadding(dp(17f), dp(2f), dp(17f), dp(4f))
                })
                addView(panels)
            }

            loadPersistedCustom(ctx)
            val initialSource = snap(prefCustomSource(), SOURCE_VALUES)
            val initialTarget = snap(prefCustomTarget(), TARGET_VALUES)
            val state = UiState(sourceValueTv, targetValueTv, radioDot, initialSource, initialTarget)
            synchronized(states) { states[fiView] = state }
            refreshTexts(state)
            startHintUpdater(fiView)
            if (prefCustomEnabled()) {
                state.radioDot.visibility = View.VISIBLE
                uncheckStockRadios(fiView)
            }

            header.setOnClickListener { activateCustom(fiView, state) }
            sourceBox.setOnClickListener {
                state.source = cycle(state.source, SOURCE_VALUES)
                if (state.target <= state.source) {
                    state.target = TARGET_VALUES.firstOrNull { it > state.source } ?: 144
                }
                refreshTexts(state)
                writeCustom(state.radioDot.visibility == View.VISIBLE, state.source, state.target, ctx)
                if (state.radioDot.visibility == View.VISIBLE) {
                    fiView.postDelayed({
                        invokeBoostCallback(fiView)
                        scheduleRadioReassert(fiView, state)
                    }, APPLY_DELAY_MS)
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
                    fiView.postDelayed({
                        invokeBoostCallback(fiView)
                        scheduleRadioReassert(fiView, state)
                    }, APPLY_DELAY_MS)
                }
            }

            // Clone opti row params (anchors), retarget top anchor to opti row.
            val srcLp = opti.layoutParams ?: return
            val lpClass = srcLp.javaClass
            val whCtor = lpClass.constructors.firstOrNull { ctor ->
                ctor.parameterCount == 2 &&
                    ctor.parameterTypes[0] == Integer.TYPE &&
                    ctor.parameterTypes[1] == Integer.TYPE
            } ?: return
            val lp = whCtor.newInstance(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ) as ViewGroup.LayoutParams
            copyIntFields(lpClass, lp, srcLp)
            retargetAnchor(lpClass, lp, boostId, optiId)
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            (lp as? ViewGroup.MarginLayoutParams)?.let { margin ->
                margin.topMargin = 0
                margin.leftMargin = 0
                margin.rightMargin = 0
            }
            val rowId = View.generateViewId()
            root.id = rowId
            root.layoutParams = lp
            content.addView(root)

            // Point the following description text at our new row instead of opti row.
            eff?.let { effView ->
                val effLp = effView.layoutParams ?: return@let
                retargetAnchor(effLp.javaClass, effLp, optiId, rowId)
            }

            module.log(Log.INFO, TAG, "Injected Custom FI row into FrameInterViewV3")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FI custom row injection skipped: ${err.message}")
        }
    }

    private fun copyIntFields(lpClass: Class<*>, target: Any, source: Any) {
        var fieldCls: Class<*>? = lpClass
        while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
            for (field in fieldCls.declaredFields) {
                if (field.type != Integer.TYPE) continue
                runCatching {
                    field.isAccessible = true
                    field.setInt(target, field.getInt(source))
                }
            }
            fieldCls = fieldCls.superclass
        }
    }

    private fun retargetAnchor(lpClass: Class<*>, lp: Any, fromId: Int, toId: Int) {
        var fieldCls: Class<*>? = lpClass
        while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
            for (field in fieldCls.declaredFields) {
                if (field.type != Integer.TYPE) continue
                runCatching {
                    field.isAccessible = true
                    if (field.getInt(lp) == fromId) {
                        field.setInt(lp, toId)
                    }
                }
            }
            fieldCls = fieldCls.superclass
        }
    }

    private fun refreshTexts(state: UiState) {
        state.sourceValue.text = "${state.source} FPS"
        state.targetValue.text = "${state.target} FPS"
    }

    private fun activateCustom(fiView: View, state: UiState) {
        writeCustom(true, state.source, state.target, fiView.context)
        state.radioDot.visibility = View.VISIBLE
        uncheckStockRadios(fiView)
        fiView.postDelayed({
            invokeBoostCallback(fiView)
            scheduleRadioReassert(fiView, state)
        }, APPLY_DELAY_MS)
        module.log(Log.INFO, TAG, "FI Custom activated: ${state.source} -> ${state.target}")
    }

    /**
     * Live hint under the FI Custom panels showing which of the two
     * interpolation channels (FI `gamecube_frame_interpolation` vs SR
     * `..._for_sr`) is currently driving the display, with the actual
     * (depress:target) pair read back from Settings.
     */
    private fun startHintUpdater(fiView: View) {
        lateinit var runnable: Runnable
        runnable = Runnable {
            if (!fiView.isAttachedToWindow) return@Runnable
            runCatching {
                val hint = fiView.findViewWithTag<TextView>(HINT_TAG) ?: return@Runnable
                val ctx = fiView.context ?: return@Runnable
                val fi = settingsString(ctx, "gamecube_frame_interpolation")
                val sr = settingsString(ctx, "gamecube_frame_interpolation_for_sr")
                val fiPair = parsePair(fi)
                val srPair = parsePair(sr)
                val text = when {
                    fiPair != null -> hintFiActive(fiPair)
                    srPair != null -> hintSrActive(srPair)
                    else -> hintOff()
                }
                if (hint.text.toString() != text) hint.text = text
            }
            fiView.postDelayed(runnable, 1000L)
        }
        fiView.post(runnable)
    }

    private fun settingsString(ctx: android.content.Context, key: String): String? = runCatching {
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

    private fun hintFiActive(pair: Pair<Int, Int>): String {
        val (d, t) = pair
        return when (Locale.getDefault().language) {
            "ru" -> "Сейчас работает: Интерполяция $d:$t (эта настройка главнее SR)"
            "zh" -> "当前生效：插帧 $d:$t（优先于超分）"
            "vi" -> "Đang áp dụng: Nội suy $d:$t (ưu tiên hơn SR)"
            else -> "Active now: Interpolation $d:$t (wins over SR)"
        }
    }

    private fun hintSrActive(pair: Pair<Int, Int>): String {
        val (d, t) = pair
        return when (Locale.getDefault().language) {
            "ru" -> "Сейчас работает: SR Extreme $d:$t (обычная интерполяция выключена)"
            "zh" -> "当前生效：超分 Extreme $d:$t（普通插帧未开启）"
            "vi" -> "Đang áp dụng: SR Extreme $d:$t (nội suy thường đang tắt)"
            else -> "Active now: SR Extreme $d:$t (plain interpolation is off)"
        }
    }

    private fun hintOff(): String = when (Locale.getDefault().language) {
        "ru" -> "Интерполяция сейчас выключена"
        "zh" -> "插帧当前未开启"
        "vi" -> "Nội suy hiện đang tắt"
        else -> "Interpolation is currently off"
    }

    private fun scheduleRadioReassert(fiView: View, state: UiState) {
        // The controller refreshes the stock radios asynchronously after
        // applying, which would hide our Custom selection again — re-assert
        // it once that refresh has settled.
        fiView.postDelayed({
            uncheckStockRadios(fiView)
            state.radioDot.visibility = View.VISIBLE
        }, 350L)
        fiView.postDelayed({
            uncheckStockRadios(fiView)
            state.radioDot.visibility = View.VISIBLE
        }, 1200L)
    }

    private fun uncheckStockRadios(fiView: View) {
        val ctx = fiView.context ?: return
        val pkg = ctx.packageName
        for (name in listOf("rb_close", "rb_boost_frame", "rb_opti_power")) {
            val id = fiView.resources.getIdentifier(name, "id", pkg)
            if (id == 0) continue
            val rb = fiView.findViewById<View>(id) ?: continue
            runCatching {
                rb.javaClass.methods
                    .firstOrNull { it.name == "setChecked" && it.parameterCount == 1 }
                    ?.invoke(rb, false)
            }
        }
    }

    private fun invokeBoostCallback(fiView: View) {
        runCatching {
            val cl = fiView.context.classLoader
            val stateCls = Class.forName(
                "com.vivo.gameassistant.frameinterpolation.FrameInterpolationState",
                false,
                cl,
            )
            val boost = stateCls.getField("BOOST_FRAME").get(null) ?: return
            var cls: Class<*>? = fiView.javaClass
            while (cls != null) {
                val field = cls.declaredFields.firstOrNull { f ->
                    runCatching {
                        f.type.methods.any {
                            it.name == "b" &&
                                it.parameterCount == 1 &&
                                it.parameterTypes[0] == stateCls
                        }
                    }.getOrDefault(false)
                }
                if (field != null) {
                    field.isAccessible = true
                    val callback = field.get(fiView) ?: return
                    val m = field.type.getMethod("b", stateCls)
                    m.isAccessible = true
                    m.invoke(callback, boost)
                    return
                }
                cls = cls.superclass
            }
            module.log(Log.WARN, TAG, "FI callback field not found")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FI custom apply failed: ${err.message}")
        }
    }

    private fun cycle(current: Int, values: List<Int>): Int {
        val idx = values.indexOf(current)
        return if (idx < 0) values.first() else values[(idx + 1) % values.size]
    }

    private fun snap(value: Int, values: List<Int>): Int =
        if (value in values) value else values.minByOrNull { kotlin.math.abs(it - value) } ?: values.first()

    companion object {
        private const val TAG = "OriginHooks/FiCustom"
        private const val ROW_TAG = "oh_fi_custom_row"
        private const val HINT_TAG = "oh_fi_custom_hint"
        private const val CPU_DOT_TAG = "oh_fi_custom_radio"
        private const val APPLY_DELAY_MS = 250L
        private const val GC_PREFS_FILE = "game_cube_assistantui"
        private val SOURCE_VALUES = listOf(30, 60, 90, 120)
        private val TARGET_VALUES = listOf(60, 90, 120, 144)
    }
}
