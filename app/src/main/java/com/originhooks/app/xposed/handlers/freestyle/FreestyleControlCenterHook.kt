package com.originhooks.app.xposed.handlers.freestyle

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.view.InputEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.text.NumberFormat
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.cos
import kotlin.math.sqrt

/**
 * Freestyle Control Center + iOS 26 Control Center Style hook (ported from OriginCeiler
 * to libxposed API 102 with full Hot Reload cleanup and OriginOS 5/6/7 support).
 */
class FreestyleControlCenterHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    internal data class Metrics(
        val cell: Int,
        val cellH: Int,
        val gapH: Int,
        val gapV: Int,
        val padLeft: Int,
    ) {
        val gridW: Int get() = cell * 4 + gapH * 3
        fun w(cells: Int): Int = cell * cells + (cells - 1) * gapH
        fun h(cells: Int): Int = cellH * cells + (cells - 1) * gapV
        fun x(col: Int): Int = col * (cell + gapH)
        fun y(row: Int): Int = row * (cellH + gapV)
    }

    internal data class Item(
        val spec: String,
        val view: View,
        val kind: FsKind,
        val nativeW: Int,
        val nativeH: Int,
        val nativeSize: FsSize,
        val inFixed: Boolean,
    ) {
        val sizes: List<FsSize> get() = kind.allowedSizes
    }

    private data class RecordFields(val tile: Field?, val view: Field?)

    internal val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var freestyleEnabled = false

    @Volatile
    internal var isIosStyle = false
        private set

    @Volatile
    private var enabled = false

    @Volatile
    private var lastResetToken = 0L

    @Volatile
    private var cleanedUp = false

    @Volatile
    private var appContext: Context? = null

    @Volatile
    internal var layout: FsLayout? = null
        private set

    @Volatile
    internal var metrics: Metrics? = null
        private set

    @Volatile
    private var vivoMetrics: Metrics? = null

    private var fixedRef = WeakReference<ViewGroup>(null)
    private var customRef = WeakReference<ViewGroup>(null)
    private var panelRef = WeakReference<ViewGroup>(null)

    @Volatile
    private var scrollContainerClass: Class<*>? = null

    @Volatile
    private var editor: FreestyleEditorView? = null

    @Volatile
    private var iosHeader: FreestyleIosHeader? = null

    @Volatile
    private var labelLayer: LabelLayer? = null

    @Volatile
    private var passThroughEdit = false

    @Volatile
    private var forwarding = false

    private val frameworkHooked = AtomicBoolean(false)
    private val hookedPluginClasses = Collections.synchronizedSet(HashSet<String>())
    private val springHooked = Collections.synchronizedSet(HashSet<Class<*>>())
    private val rootHooked = Collections.synchronizedSet(HashSet<Class<*>>())

    private val fieldCache = ConcurrentHashMap<String, Field>()
    private val missingFields = Collections.synchronizedSet(HashSet<String>())
    private val recordFields = ConcurrentHashMap<Class<*>, RecordFields>()

    private val nativeSizes = WeakHashMap<View, IntArray>()
    private val kinds = WeakHashMap<View, FsKind>()
    private val tileDecors = WeakHashMap<View, TileDecor>()
    private val tileDecorMisses = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val labelDecors = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<TileDecor, Boolean>()))
    private val treeDecors = WeakHashMap<View, TreeDecor>()
    private val mediaDecors = WeakHashMap<View, MediaDecor>()
    private val seekBarCache = WeakHashMap<View, WeakReference<View>>()
    private val viewRows = WeakHashMap<View, Int>()
    private val springRows = HashMap<Int, Float>()

    private val targets = LinkedHashMap<String, Rect>()
    private val targetSizes = LinkedHashMap<String, FsSize>()
    private val fromRects = HashMap<String, RectF>()
    private val shownRects = HashMap<String, RectF>()
    private var targetRows = 0
    private var targetSignature = ""
    private var fraction = 1f
    private var morphAnimator: ValueAnimator? = null
    private var dragSpec: String? = null
    private val dragRect = RectF()

    private val setMeasuredMethod: Method? by lazy {
        runCatching {
            View::class.java.getDeclaredMethod("setMeasuredDimension", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType)
                .apply { isAccessible = true }
        }.getOrNull()
    }

    private val canvasNightMode: Pair<Method, Method>? by lazy {
        runCatching {
            val setter = Canvas::class.java.getMethod("setNightMode", Int::class.javaPrimitiveType)
            val getter = Canvas::class.java.getMethod("getNightMode")
            setter to getter
        }.getOrNull()
    }

    fun isEditorOpen(): Boolean = editor != null

    fun installSystemUi(classLoader: ClassLoader) {
        refreshPrefs(notifyLayout = false)
        if (frameworkHooked.compareAndSet(false, true)) {
            hookFrameworkSide()
        }
        installPlugin(classLoader)
    }

    fun installPlugin(pluginClassLoader: ClassLoader) {
        refreshPrefs(notifyLayout = false)
        val targetsList = listOf(TILE_LAYOUT, FIX_LAYOUT, CUSTOM_LAYOUT, SCROLL_CONTAINER, PANEL, TILE_VIEW, TILE_VIEW_IMPL, BLUETOOTH_TILE)
        for (name in targetsList) {
            val cls = runCatching { Class.forName(name, false, pluginClassLoader) }.getOrNull() ?: continue
            hookPluginClass(cls)
        }
        // Hot Reload recovery: discover already-attached VivoSuperQSFixTileLayout / CustomTileLayout
        // so Freestyle / iOS 26 Control Center activates immediately on the next pull-down.
        mainHandler.post {
            if (!cleanedUp) discoverLiveGrids()
        }
    }

    private fun discoverLiveGrids() {
        val roots = runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val inst = wmgCls.getDeclaredMethod("getInstance").invoke(null) ?: return@runCatching emptyList<View>()
            val f = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            (f.get(inst) as? List<*>)?.filterIsInstance<View>().orEmpty()
        }.getOrDefault(emptyList())
        for (root in roots) {
            if (root is ViewGroup) walkAndDiscoverGrids(root)
        }
        if (fixedRef.get() != null && customRef.get() != null && enabled) {
            if (layout == null) captureDefault()
            targetSignature = ""
            requestLayoutAll()
            syncIosHeader()
            syncLabelLayer()
        }
    }

    private fun walkAndDiscoverGrids(vg: ViewGroup) {
        when (vg.javaClass.name) {
            FIX_LAYOUT -> remember(vg, isFixed = true)
            CUSTOM_LAYOUT -> remember(vg, isFixed = false)
            PANEL -> {
                if (panelRef.get() == null) panelRef = WeakReference(vg)
            }
        }
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is ViewGroup) walkAndDiscoverGrids(c)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER) ||
            key == HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER) ||
            key == HookPreferences.KEY_FREESTYLE_RESET_TOKEN
        ) {
            refreshPrefs(notifyLayout = true)
        }
    }

    private fun refreshPrefs(notifyLayout: Boolean) {
        val prefs = prefsProvider()
        val prevEnabled = enabled
        val prevIos = isIosStyle
        val prevFreestyle = freestyleEnabled

        freestyleEnabled = prefs?.getBoolean(
            HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_FREESTYLE_CONTROL_CENTER),
            false,
        ) ?: false
        isIosStyle = prefs?.getBoolean(
            HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_IOS26_CONTROL_CENTER),
            false,
        ) ?: false
        enabled = freestyleEnabled || isIosStyle

        val resetToken = prefs?.getLong(HookPreferences.KEY_FREESTYLE_RESET_TOKEN, 0L) ?: 0L
        val didReset = resetToken != 0L && resetToken != lastResetToken
        lastResetToken = resetToken

        if (prevIos != isIosStyle) {
            metrics = null
            if (!freestyleEnabled) layout = null
        }

        if (didReset) {
            clearPersistedLayout()
            layout = null
            targetSignature = ""
        } else if (freestyleEnabled && !prevFreestyle && layout == null) {
            loadPersistedLayout()
        } else if (!freestyleEnabled && prevFreestyle) {
            layout = null
        }

        if (!notifyLayout) return
        mainHandler.post {
            if (cleanedUp) return@post
            if (prevEnabled && !enabled) {
                editor?.close(save = false, immediate = true)
                editor = null
                restoreAll()
            } else if (didReset && enabled) {
                reset()
            }
            targetSignature = ""
            requestLayoutAll()
            syncIosHeader()
            syncLabelLayer()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        val teardown = {
            runCatching { morphAnimator?.cancel() }
            morphAnimator = null
            runCatching { editor?.close(save = false, immediate = true) }
            editor = null
            runCatching {
                iosHeader?.let { h ->
                    h.restore()
                    (h.parent as? ViewGroup)?.removeView(h)
                }
            }
            iosHeader = null
            runCatching {
                labelLayer?.let { l -> (l.parent as? ViewGroup)?.removeView(l) }
            }
            labelLayer = null
            runCatching { restoreAll() }
            tileDecors.clear()
            treeDecors.clear()
            mediaDecors.clear()
            seekBarCache.clear()
            labelDecors.clear()
            viewRows.clear()
            springRows.clear()
            targets.clear()
            targetSizes.clear()
            fromRects.clear()
            shownRects.clear()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown()
        } else {
            mainHandler.post(teardown)
        }
    }

    private fun hookPluginClass(cls: Class<*>) {
        val name = cls.name
        val key = "${cls.classLoader?.hashCode()}:$name"
        if (!hookedPluginClasses.add(key)) return
        val methods = runCatching { cls.declaredMethods }.getOrNull() ?: return
        when (name) {
            FIX_LAYOUT, CUSTOM_LAYOUT -> {
                val isFixed = (name == FIX_LAYOUT)
                for (m in methods) {
                    if (m.name != "onMeasure") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    (chain.thisObject as? ViewGroup)?.let { vg ->
                                        remember(vg, isFixed)
                                        runCatching { afterGridMeasure(vg) }
                                    }
                                }
                                res
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.onMeasure")
            }
            TILE_LAYOUT -> {
                for (m in methods) {
                    if (m.name != "onLayout") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    (chain.thisObject as? ViewGroup)?.let { vg ->
                                        runCatching { afterGridLayout(vg) }
                                    }
                                }
                                res
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.onLayout")
            }
            PANEL -> {
                for (m in methods) {
                    if (m.name != "showEdit") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val vg = chain.thisObject as? ViewGroup
                                if (!cleanedUp && vg != null) {
                                    panelRef = WeakReference(vg)
                                    ensureContext(vg.context)
                                    if (freestyleEnabled && !passThroughEdit) {
                                        val opened = runCatching { openEditor(vg) }.getOrDefault(false)
                                        if (opened) return@intercept null
                                    }
                                }
                                chain.proceed()
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.showEdit")
            }
            SCROLL_CONTAINER -> {
                scrollContainerClass = cls
                module.log(Log.INFO, TAG, "Captured ${cls.simpleName}")
            }
            TILE_VIEW, TILE_VIEW_IMPL -> {
                for (m in methods) {
                    if (m.name == "handleStateChanged") {
                        runCatching {
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (!cleanedUp) {
                                        (chain.thisObject as? View)?.let { v ->
                                            val td = tileDecors[v]
                                            td?.label?.invalidateSelf()
                                            if (isActive()) {
                                                td?.enforceLabelHidden()
                                            }
                                        }
                                    }
                                    res
                                }
                        }
                    } else if (m.name == "showOrHideTileName" &&
                        m.parameterCount == 1 &&
                        m.parameterTypes[0] == Boolean::class.javaPrimitiveType
                    ) {
                        runCatching {
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val v = chain.thisObject as? View
                                    if (!cleanedUp && v != null && isActive()) {
                                        return@intercept chain.proceed(arrayOf(false))
                                    }
                                    chain.proceed()
                                }
                        }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.handleStateChanged/showOrHideTileName")
            }
            BLUETOOTH_TILE -> {
                for (m in methods) {
                    if (m.name != "getSecondaryLabel") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp && enabled && res is String && res.contains('%')) {
                                    val fixed = fixBluetoothBatteryLabel(chain.thisObject, res)
                                    if (fixed != null) return@intercept fixed
                                }
                                res
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.getSecondaryLabel (battery % fix)")
            }
        }
    }

    private fun fixBluetoothBatteryLabel(tile: Any?, raw: String): String? {
        if (tile == null) return sanitizeSecondaryLabel(raw)
        val level = runCatching {
            val ctrl = findField(tile.javaClass, "mController")?.get(tile) ?: return@runCatching -1
            val list = ctrl.javaClass.methods
                .firstOrNull { it.name == "getConnectedDevices" && it.parameterCount == 0 }
                ?.invoke(ctrl) as? List<*> ?: return@runCatching -1
            if (list.size != 1) return@runCatching -1
            val dev = list[0] ?: return@runCatching -1
            (dev.javaClass.methods
                .firstOrNull { it.name == "getBatteryLevel" && it.parameterCount == 0 }
                ?.invoke(dev) as? Int) ?: -1
        }.getOrDefault(-1)
        if (level in 0..100) {
            val broken = runCatching { NumberFormat.getPercentInstance().format(level.toLong()) }.getOrNull()
            val fixedPct = runCatching { NumberFormat.getPercentInstance().format(level / 100.0) }.getOrDefault("$level%")
            if (!broken.isNullOrEmpty() && raw.contains(broken)) {
                return raw.replace(broken, fixedPct)
            }
        }
        return sanitizeSecondaryLabel(raw)
    }

    private fun sanitizeSecondaryLabel(raw: String): String {
        if (!raw.contains('%')) return raw
        return BROKEN_PCT_REGEX.replace(raw) { m ->
            val digits = m.groupValues[1].replace(".", "").replace(",", "")
            val n = digits.toIntOrNull()
            if (n != null && n in 200..10000 && n % 100 == 0) {
                "${n / 100}%"
            } else {
                m.value
            }
        }
    }

    private fun hookFrameworkSide() {
        runCatching {
            val receiverCls = Class.forName("android.view.InputEventReceiver")
            val finishMethod = receiverCls.getDeclaredMethod(
                "finishInputEvent",
                InputEvent::class.java,
                Boolean::class.javaPrimitiveType,
            ).apply { isAccessible = true }

            for (m in receiverCls.declaredMethods) {
                if (m.name != "dispatchInputEvent") continue
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp && editor != null) {
                            val ev = chain.args.getOrNull(1) as? MotionEvent
                            val clsName = chain.thisObject?.javaClass?.name.orEmpty()
                            if (ev != null && !clsName.contains("ViewRootImpl")) {
                                runCatching { finishMethod.invoke(chain.thisObject, ev, true) }
                                return@intercept null
                            }
                        }
                        chain.proceed()
                    }
            }
        }

        for (m in View::class.java.declaredMethods) {
            if (m.name != "dispatchPointerEvent") continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val ed = if (!cleanedUp) editor else null
                        val v = chain.thisObject as? View
                        if (ed != null && v != null && ed.isAttachedToWindow && ed.rootView === v) {
                            val ev = chain.args.firstOrNull() as? MotionEvent
                            if (ev != null) {
                                forwardToEditor(ed, ev)
                                return@intercept true
                            }
                        }
                        chain.proceed()
                    }
            }
        }

        for (m in FrameLayout::class.java.declaredMethods) {
            if (m.name == "onMeasure") {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val fl = chain.thisObject as? FrameLayout
                                if (fl != null && fl.javaClass === scrollContainerClass) {
                                    runCatching { afterScrollMeasure(fl) }
                                }
                            }
                            res
                        }
                }
            } else if (m.name == "onLayout") {
                runCatching {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val fl = chain.thisObject as? FrameLayout
                                if (fl != null && fl.javaClass === scrollContainerClass) {
                                    runCatching { afterScrollLayout(fl) }
                                }
                            }
                            res
                        }
                }
            }
        }

        for (m in ViewGroup::class.java.declaredMethods) {
            if (m.name != "dispatchTouchEvent") continue
            runCatching {
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp) {
                            val custom = customRef.get()
                            if (custom != null && chain.thisObject === custom) {
                                val ev = chain.args.firstOrNull() as? MotionEvent
                                if (ev != null && ev.actionMasked == MotionEvent.ACTION_DOWN &&
                                    isActive() && routeToFixed(custom, ev.x, ev.y)
                                ) {
                                    return@intercept false
                                }
                            }
                        }
                        chain.proceed()
                    }
            }
        }
    }

    private fun ensureContext(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext ?: context
        if (freestyleEnabled && layout == null) {
            loadPersistedLayout()
        }
    }

    private fun loadPersistedLayout() {
        val ctx = appContext ?: return
        val raw = runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE).getString(KEY_SAVED_LAYOUT, null)
        }.getOrNull()
        layout = FsLayout.decode(raw)
    }

    private fun clearPersistedLayout() {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE).edit().remove(KEY_SAVED_LAYOUT).apply()
        }
    }

    private fun persist() {
        val cur = layout ?: return
        val ctx = appContext ?: return
        val encoded = cur.encode()
        runCatching {
            ctx.getSharedPreferences(LOCAL_PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_SAVED_LAYOUT, encoded)
                .apply()
        }
    }

    private fun remember(vg: ViewGroup, isFixed: Boolean) {
        if (isFixed) {
            if (fixedRef.get() !== vg) fixedRef = WeakReference(vg)
        } else {
            if (customRef.get() !== vg) customRef = WeakReference(vg)
        }
        ensureContext(vg.context)
        if (panelRef.get() == null) {
            val panel = runCatching {
                findField(vg.javaClass, "mVivoSuperQSPanel")?.get(vg) as? ViewGroup
            }.getOrNull()
            if (panel != null) panelRef = WeakReference(panel)
        }
    }

    internal fun isActive(): Boolean {
        val fixed = fixedRef.get() ?: return false
        val custom = customRef.get() ?: return false
        if (!enabled || layout == null) return false
        val p = fixed.parent ?: return false
        return p === custom.parent && p.javaClass === scrollContainerClass
    }

    internal fun items(): List<Item> {
        val fixed = fixedRef.get() ?: return emptyList()
        val custom = customRef.get() ?: return emptyList()
        readMetrics(fixed, custom)
        val out = ArrayList<Item>()
        val seen = HashSet<String>()
        readRecords(fixed, true, out, seen)
        readRecords(custom, false, out, seen)
        return out
    }

    private fun readRecords(grid: ViewGroup, isFixed: Boolean, out: MutableList<Item>, seen: MutableSet<String>) {
        val list = runCatching {
            grid.javaClass.getMethod("getTileRecords").invoke(grid) as? List<*>
        }.getOrNull() ?: return
        for (rec in list) {
            if (rec == null) continue
            val rf = recordFields.getOrPut(rec.javaClass) {
                RecordFields(findField(rec.javaClass, "tile"), findField(rec.javaClass, "tileView"))
            }
            val view = runCatching { rf.view?.get(rec) as? View }.getOrNull() ?: continue
            if (view.parent !== grid) continue
            val tileObj = runCatching { rf.tile?.get(rec) }.getOrNull()
            val rawSpec = runCatching {
                tileObj?.javaClass?.getMethod("getTileSpec")?.invoke(tileObj) as? String
            }.getOrNull()
            val baseSpec = if (rawSpec.isNullOrEmpty() || rawSpec.contains(';') || rawSpec.contains('=')) {
                "view:${view.javaClass.simpleName}"
            } else {
                rawSpec
            }
            var unique = baseSpec
            var suffix = 2
            while (!seen.add(unique)) {
                unique = "$baseSpec#$suffix"
                suffix++
            }
            out.add(makeItem(unique, view, isFixed))
        }
    }

    private fun makeItem(spec: String, view: View, isFixed: Boolean): Item {
        val vm = vivoMetrics
        val sz = nativeSizes.getOrPut(view) {
            val w = callInt(view, "getViewWidth").takeIf { it > 0 }
                ?: view.layoutParams?.width?.takeIf { it > 0 }
                ?: view.measuredWidth
            val h = callInt(view, "getViewHeight").takeIf { it > 0 }
                ?: view.layoutParams?.height?.takeIf { it > 0 }
                ?: view.measuredHeight
            intArrayOf(w, h)
        }
        val kind = kinds.getOrPut(view) { kindOf(spec, view) }
        val nativeCell = when {
            kind == FsKind.TILE -> FsSize.S1x1
            vm == null -> FsSize.S1x1
            else -> FsSize(
                w = (((sz[0] + vm.gapH).toFloat() / (vm.cell + vm.gapH).coerceAtLeast(1)).roundToInt()).coerceIn(1, 4),
                h = (((sz[1] + vm.gapV).toFloat() / (vm.cellH + vm.gapV).coerceAtLeast(1)).roundToInt()).coerceIn(1, 4),
            )
        }
        return Item(spec, view, kind, sz[0], sz[1], nativeCell, isFixed)
    }

    private fun kindOf(spec: String, view: View): FsKind {
        return when (view.javaClass.simpleName) {
            "VivoSuperQSConnectGroupViewImpl" -> FsKind.CONNECT
            "VivoSuperQSFocusViewImpl" -> FsKind.FOCUS
            "VivoSuperQSRingVibrateViewImpl" -> FsKind.RINGER
            "VivoSuperQSTileCustomViewImpl" -> when {
                spec == "music" || findByIdName(view, "mix_music_container") != null -> FsKind.MEDIA
                spec.contains("seek_bar") || hasDescendant(view) { it.javaClass.simpleName.contains("Slider") } -> FsKind.SLIDER
                else -> FsKind.OTHER
            }
            "VivoSuperQSTileViewImpl" -> if (tileDecor(view) != null) FsKind.TILE else FsKind.OTHER
            else -> FsKind.OTHER
        }
    }

    private fun readMetrics(fixed: ViewGroup, custom: ViewGroup) {
        val cellW = intField(custom, "mCellWidth").takeIf { it > 0 }
            ?: intField(fixed, "mCellWidth").takeIf { it > 0 }
            ?: return
        val gapH = intField(custom, "mCellMarginHorizontal").takeIf { it >= 0 }
            ?: intField(fixed, "mCellMarginHorizontal").takeIf { it >= 0 }
            ?: (cellW * 0.357f).toInt()
        // Use square base cells (cellH = cellW, gapV = gapH) so 2x2 connect_group
        // (mBgWidth == mBgHeight == 2*cellW + gapH) and 1x2 sliders never stretch vertically
        // when Vivo's "Show tile labels" option adds 2 lines of text height to custom.mCellHeight.
        val cellH = cellW
        val gapV = gapH
        val base = Metrics(cellW, cellH, gapH, gapV, fixed.paddingLeft)
        val active = if (isIosStyle) {
            val gw = base.gridW
            val iosGap = (gw * 0.033f).roundToInt()
            val iosCell = (gw - iosGap * 3) / 4
            Metrics(iosCell, iosCell, iosGap, iosGap, fixed.paddingLeft)
        } else {
            base
        }
        vivoMetrics = base
        if (metrics != active) {
            metrics = active
            targetSignature = ""
        }
    }

    private fun sizeOf(item: Item, l: FsLayout): FsSize {
        val saved = l.sizes[item.spec]
        return if (saved != null && item.sizes.contains(saved)) {
            saved
        } else if (item.sizes.contains(item.nativeSize)) {
            item.nativeSize
        } else {
            item.sizes.first()
        }
    }

    private fun plan(items: List<Item>) {
        val l = layout ?: return
        val m = metrics ?: return
        for (item in items) {
            if (!l.sizes.containsKey(item.spec)) {
                l.order.add(item.spec)
                l.sizes[item.spec] = sizeOf(item, l)
            }
        }
        val bySpec = items.associateBy { it.spec }
        val visible = l.order.mapNotNull { spec ->
            val item = bySpec[spec] ?: return@mapNotNull null
            if (l.hidden.contains(spec)) return@mapNotNull null
            spec to sizeOf(item, l)
        }
        val (packed, rows) = FsGrid.pack(visible)

        val sb = StringBuilder().append(m.cell).append('/').append(m.cellH)
        for ((spec, c) in packed) {
            sb.append(';').append(spec).append(c.col).append(',').append(c.row).append(c.size)
        }
        for (item in items) {
            if (!packed.containsKey(item.spec)) sb.append(";-").append(item.spec)
        }
        val sig = sb.toString()
        if (sig == targetSignature) return

        val snap = targetSignature.isEmpty() || shownRects.isEmpty()
        val prev = HashMap<String, RectF>()
        for (item in items) {
            currentRect(item.spec)?.let { prev[item.spec] = RectF(it) }
        }

        targets.clear()
        targetSizes.clear()
        for ((spec, c) in packed) {
            val lPx = m.x(c.col)
            val tPx = m.y(c.row)
            targets[spec] = Rect(lPx, tPx, lPx + m.w(c.size.w), tPx + m.h(c.size.h))
            targetSizes[spec] = c.size
        }
        for (item in items) {
            if (!targets.containsKey(item.spec)) {
                val p = prev[item.spec]
                targets[item.spec] = if (p != null) {
                    Rect(p.centerX().toInt(), p.centerY().toInt(), p.centerX().toInt(), p.centerY().toInt())
                } else {
                    Rect()
                }
            }
        }
        targetRows = rows
        targetSignature = sig
        if (snap) {
            shownRects.clear()
            for ((k, v) in targets) shownRects[k] = RectF(v)
            fraction = 1f
            return
        }
        fromRects.clear()
        for ((k, v) in targets) {
            fromRects[k] = prev[k] ?: RectF(v.exactCenterX(), v.exactCenterY(), v.exactCenterX(), v.exactCenterY())
        }
        startMorph()
    }

    private fun startMorph() {
        morphAnimator?.cancel()
        fraction = 0f
        val va = ValueAnimator.ofFloat(0f, 1f)
        va.duration = ANIM_MS
        va.interpolator = SpringInterpolator
        va.addUpdateListener {
            fraction = it.animatedValue as Float
            requestLayoutAll()
            editor?.invalidate()
        }
        morphAnimator = va
        va.start()
    }

    private object SpringInterpolator : TimeInterpolator {
        private const val OMEGA = 12.5f
        override fun getInterpolation(input: Float): Float {
            if (input >= 1f) return 1f
            val t = input * 0.56f * 1.9f
            val wd = sqrt(0.4524f) * OMEGA
            val angle = (t * wd).toDouble()
            return 1f - exp(-9.25f * t) * (cos(angle).toFloat() + (9.25f / wd) * sin(angle).toFloat())
        }
    }

    private fun currentRect(spec: String): RectF? {
        if (spec == dragSpec) return dragRect
        val dst = targets[spec] ?: return null
        if (fraction < 1f) {
            val src = fromRects[spec]
            if (src != null) {
                return RectF(
                    lerp(src.left, dst.left.toFloat(), fraction),
                    lerp(src.top, dst.top.toFloat(), fraction),
                    lerp(src.right, dst.right.toFloat(), fraction),
                    lerp(src.bottom, dst.bottom.toFloat(), fraction),
                )
            }
        }
        return RectF(dst)
    }

    private fun gridHeight(m: Metrics): Int {
        var h = if (targetRows > 0) m.h(targetRows) else 0
        if (fraction >= 1f && dragSpec == null) return h
        for (spec in targets.keys) {
            currentRect(spec)?.let { h = max(h, it.bottom.toInt()) }
        }
        return h
    }

    private fun afterGridMeasure(grid: ViewGroup) {
        if (!isActive()) return
        val list = items()
        val m = metrics ?: return
        if (list.isEmpty()) return
        plan(list)
        val isFixed = grid === fixedRef.get()
        for (item in list) {
            if (item.inFixed != isFixed) continue
            val rf = currentRect(item.spec) ?: continue
            val w = max(0, rf.width().roundToInt())
            val h = max(0, rf.height().roundToInt())
            applySize(item, w, h, targetSizes[item.spec])
            item.view.measure(exactly(w), exactly(h))
        }
        setMeasured(
            grid,
            grid.paddingLeft + m.gridW + grid.paddingRight,
            grid.paddingTop + gridHeight(m) + grid.paddingBottom + m.gapV,
        )
    }

    private fun afterGridLayout(grid: ViewGroup) {
        val isFixed = grid === fixedRef.get()
        if ((!isFixed && grid !== customRef.get()) || !enabled) return
        if (layout == null) {
            if (isFixed) mainHandler.post { if (!cleanedUp) captureDefault() }
            return
        }
        val m = metrics ?: return
        if (!isActive()) return
        for (item in items()) {
            if (item.inFixed != isFixed) continue
            val rf = currentRect(item.spec) ?: continue
            val w = max(0, rf.width().roundToInt())
            val h = max(0, rf.height().roundToInt())
            if (item.view.measuredWidth != w || item.view.measuredHeight != h) {
                applySize(item, w, h, targetSizes[item.spec])
                item.view.measure(exactly(w), exactly(h))
            }
            val l = grid.paddingLeft + rf.left.roundToInt()
            val t = grid.paddingTop + rf.top.roundToInt()
            item.view.layout(l, t, l + w, t + h)
            if (item.kind == FsKind.FOCUS) focusFix(item, w)
            trackRow(item, m)
        }
        editor?.invalidate()
        if (isFixed) {
            mainHandler.post {
                if (cleanedUp) return@post
                syncIosHeader()
                syncLabelLayer()
            }
        }
    }

    private fun afterScrollMeasure(container: FrameLayout) {
        if (!isActive()) return
        val fixed = fixedRef.get() ?: return
        if (fixed.parent !== container) return
        val topMargin = (fixed.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        setMeasured(
            container,
            container.measuredWidth,
            container.paddingTop + topMargin + fixed.measuredHeight + container.paddingBottom,
        )
    }

    private fun afterScrollLayout(container: FrameLayout) {
        if (!isActive()) return
        val fixed = fixedRef.get() ?: return
        val custom = customRef.get() ?: return
        if (fixed.parent !== container || custom.parent !== container) return
        custom.layout(fixed.left, fixed.top, fixed.left + custom.measuredWidth, fixed.top + custom.measuredHeight)
    }

    private fun routeToFixed(custom: ViewGroup, x: Float, y: Float): Boolean {
        val fixed = fixedRef.get() ?: return false
        for (i in 0 until custom.childCount) {
            val child = custom.getChildAt(i)
            if (child.visibility == View.VISIBLE && child.width > 0 && hit(child, x, y)) return false
        }
        val fx = x + custom.left - fixed.left
        val fy = y + custom.top - fixed.top
        for (i in 0 until fixed.childCount) {
            val child = fixed.getChildAt(i)
            if (child.visibility == View.VISIBLE && child.width > 0 && hit(child, fx, fy)) return true
        }
        return false
    }

    private fun hit(v: View, x: Float, y: Float): Boolean {
        val l = v.left + v.translationX
        val t = v.top + v.translationY
        return x >= l && x < l + v.width && y >= t && y < t + v.height
    }

    private fun captureDefault() {
        if (!enabled || layout != null) return
        val fixed = fixedRef.get() ?: return
        val custom = customRef.get() ?: return
        if (fixed.parent !== custom.parent) return
        val list = items()
        val m = metrics ?: return
        if (list.isEmpty()) return

        val fixedItems = list.filter { it.inFixed }.let { fi ->
            if (isIosStyle) {
                fi.sortedBy { IOS_ORDER.indexOf(it.spec).let { idx -> if (idx >= 0) idx else 99 } }
            } else {
                fi.sortedWith(compareBy({ it.view.top / max(1, m.cellH / 2) }, { it.view.left }))
            }
        }
        val ordered = fixedItems + list.filter { !it.inFixed }
        val fl = FsLayout()
        for (item in ordered) {
            fl.order.add(item.spec)
            fl.sizes[item.spec] = if (item.sizes.contains(item.nativeSize)) item.nativeSize else item.sizes.first()
        }
        layout = fl
        targetSignature = ""
        requestLayoutAll()
    }

    internal fun requestLayoutAll() {
        fixedRef.get()?.let { f ->
            f.requestLayout()
            (f.parent as? View)?.requestLayout()
        }
        customRef.get()?.requestLayout()
    }

    private fun applySize(item: Item, w: Int, h: Int, target: FsSize?) {
        val effTarget = target ?: item.nativeSize
        when (item.kind) {
            FsKind.TILE -> tileDecor(item.view)?.apply(w, h, effTarget)
            FsKind.MEDIA -> mediaDecor(item).apply(w, h, effTarget)
            FsKind.FOCUS -> {
                val effH = if (!isIosStyle && effTarget == FsSize.S1x1 && item.nativeH > 0) {
                    min(h, item.nativeH)
                } else {
                    h
                }
                treeDecor(item).apply(w, effH, cornerRadius(item, w.toFloat(), effH.toFloat()))
            }
            FsKind.SLIDER -> treeDecor(item).apply(w, h, clipRadius = null)
            else -> treeDecor(item).apply(w, h, cornerRadius(item, w.toFloat(), h.toFloat()))
        }
    }

    private fun trackRow(item: Item, m: Metrics) {
        val r = targets[item.spec] ?: return
        viewRows[item.view] = (r.top.toFloat() / (m.cellH + m.gapV).coerceAtLeast(1)).roundToInt()
        hookSpring(item.view.javaClass)
    }

    internal fun springFor(row: Int): Float? {
        if (springRows.isEmpty()) return null
        val maxKey = springRows.keys.maxOrNull() ?: return null
        val mapped = (row.toFloat() / max(1, targetRows - 1)) * maxKey
        val i = mapped.toInt()
        val a = springAt(i) ?: return null
        val b = springAt(min(maxKey, i + 1)) ?: a
        return lerp(a, b, mapped - i)
    }

    private fun springAt(idx: Int): Float? {
        var cur = idx
        while (cur >= 0) {
            springRows[cur]?.let { return it }
            cur--
        }
        return null
    }

    private fun hookSpring(startCls: Class<*>) {
        if (!springHooked.add(startCls)) return
        var cls: Class<*>? = startCls
        while (cls != null && cls != View::class.java) {
            for (m in cls.declaredMethods) {
                if (m.parameterTypes.size != 1 || m.parameterTypes[0] != Float::class.javaPrimitiveType) continue
                when (m.name) {
                    "setTranslationVertical" -> runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val v = chain.thisObject as? View
                                val row = if (!cleanedUp && v != null) viewRows[v] else null
                                if (v != null && row != null && isActive()) {
                                    val raw = chain.args[0] as? Float ?: 0f
                                    val idx = callInt(v, "getAnimAreaIndex")
                                    if (idx >= 0) springRows[idx] = raw
                                    v.translationY = springFor(row) ?: raw
                                    // Propagate updated spring offsets to trailing rows Vivo's
                                    // stock spring animator skips (e.g. Row 6+ in iOS 26/Freestyle).
                                    for ((other, otherRow) in viewRows) {
                                        if (other !== v && other.isAttachedToWindow) {
                                            springFor(otherRow)?.let { other.translationY = it }
                                        }
                                    }
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                    }
                    "setTranslationHorizontal" -> runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val v = chain.thisObject as? View
                                if (!cleanedUp && v != null && viewRows.containsKey(v) && isActive()) {
                                    v.translationX = 0f
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                    }
                }
            }
            cls = cls.superclass
        }
    }

    private fun focusFix(item: Item, w: Int) {
        val m = metrics ?: return
        val group = findByIdName(item.view, "super_qs_tile_group") as? ViewGroup ?: return
        val zen = findByIdName(group, "zen_mode_container") ?: return
        val content = findByIdName(group, "qs_focus_content_container") ?: return
        val grown = ((w - m.cell).toFloat() / (m.w(2) - m.cell).coerceAtLeast(1)).coerceIn(0f, 1f)
        content.alpha = grown
        zen.translationX = lerp((w - zen.width) / 2f - zen.left, 0f, grown)
    }

    private fun tileDecor(view: View): TileDecor? {
        tileDecors[view]?.let { return it }
        if (tileDecorMisses.contains(view)) return null
        val icon = runCatching { findField(view.javaClass, "mIcon")?.get(view) as? View }.getOrNull()
        val frame = icon?.parent as? ViewGroup
        val bg = runCatching { findField(view.javaClass, "mBg")?.get(view) as? View }.getOrNull()
        if (icon == null || frame == null || bg == null ||
            frame.layoutParams == null || bg.layoutParams == null ||
            icon.layoutParams !is FrameLayout.LayoutParams
        ) {
            tileDecorMisses.add(view)
            return null
        }
        return TileDecor(view, frame, bg, icon).also { tileDecors[view] = it }
    }

    private fun treeDecor(item: Item): TreeDecor =
        treeDecors.getOrPut(item.view) { TreeDecor(item.view, item.nativeW, item.nativeH, item.kind) }

    private fun mediaDecor(item: Item): MediaDecor =
        mediaDecors.getOrPut(item.view) { MediaDecor(item) }

    private inner class TileDecor(
        val tile: View,
        val frame: ViewGroup,
        val bg: View,
        val icon: View,
    ) {
        private val frameW = frame.layoutParams.width
        private val frameH = frame.layoutParams.height
        private val bgW = bg.layoutParams.width
        private val bgH = bg.layoutParams.height
        private val bgGravity = (bg.layoutParams as? FrameLayout.LayoutParams)?.gravity ?: 17
        private val iconLp = icon.layoutParams as FrameLayout.LayoutParams
        private val iconW = iconLp.width
        private val iconH = iconLp.height
        private val iconGravity = iconLp.gravity
        private val iconMarginL = iconLp.leftMargin
        private val iconMarginT = iconLp.topMargin
        private val nativeW = if (frameW > 0) frameW else tile.width
        private val nativeH = if (frameH > 0) frameH else tile.height
        private val origOutline: ViewOutlineProvider? = bg.outlineProvider
        private val origClip = bg.clipToOutline
        private val origFrameRadius: Float = readClipRadius(tile) ?: (min(nativeW, nativeH) / 2f)
        private val vivoLabel: View? = runCatching { findField(tile.javaClass, "mLabel")?.get(tile) as? View }.getOrNull()
        private val origLabelVis: Int = vivoLabel?.visibility ?: View.VISIBLE

        val label = TileLabelDrawable(this)
        var resized = false
            private set
        var labelHidden = false
            private set
        var radius = 0f
            private set
        var cellSide = min(nativeW, nativeH)

        fun enforceLabelHidden() {
            if (vivoLabel != null && vivoLabel.visibility != View.GONE) {
                vivoLabel.visibility = View.GONE
                labelHidden = true
            }
        }

        fun apply(w: Int, h: Int, targetSize: FsSize) {
            val m = metrics ?: return
            if (nativeW <= 0 || nativeH <= 0) return
            // In Freestyle (non-iOS) mode, a 1x1 tile at (m.cell, m.cellH) keeps frame & mBg
            // at their native square dimensions while hiding Vivo's below-tile label so rows
            // stay square and match connect_group/sliders without vertical stretching.
            val isNativeFreestyle1x1 = !isIosStyle &&
                targetSize == FsSize.S1x1 &&
                abs(w - m.cell) <= 2 &&
                abs(h - m.cellH) <= 2
            val isExactNativeFrame = abs(w - nativeW) <= 1 && abs(h - nativeH) <= 1
            enforceLabelHidden()
            if (isNativeFreestyle1x1 || isExactNativeFrame) {
                restore(keepLabelHidden = true)
                return
            }
            val wide = ((w - m.cell).toFloat() / (m.cell + m.gapH).coerceAtLeast(1)).coerceIn(0f, 1f)
            val tall = ((h - m.cellH).toFloat() / (m.cellH + m.gapV).coerceAtLeast(1)).coerceIn(0f, 1f)
            cellSide = min(m.cell, m.cellH)
            frame.layoutParams.width = w
            frame.layoutParams.height = h
            bg.layoutParams.width = w
            bg.layoutParams.height = h
            (bg.layoutParams as? FrameLayout.LayoutParams)?.gravity = 17

            val iw = if (iconW > 0) iconW else nativeW
            val ih = if (iconH > 0) iconH else nativeH
            iconLp.width = iw
            iconLp.height = ih
            iconLp.gravity = 8388659
            iconLp.leftMargin = lerp((w - iw) / 2f, (m.cell - iw) / 2f, wide).roundToInt()
            iconLp.topMargin = lerp((h - ih) / 2f, (m.cellH - ih) / 2f, tall).roundToInt()

            radius = min(min(w, h) / 2f, cellSide / 2f)
            if (!resized) {
                resized = true
                bg.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        outline.setRoundRect(0, 0, view.width, view.height, radius)
                    }
                }
                bg.clipToOutline = true
            }
            labelDecors.add(this)
            updateIconFrameClip(frame, w.toFloat(), h.toFloat(), radius)
            bg.invalidateOutline()
            label.grow = max(wide, tall)
            label.tall = tall
            label.w = w
            label.h = h
            label.invalidateSelf()
            forceLayoutAll(tile, frame, bg, icon)
        }

        fun restore(keepLabelHidden: Boolean = false) {
            if (!keepLabelHidden && labelHidden) {
                labelHidden = false
                vivoLabel?.visibility = origLabelVis
            }
            if (!resized) return
            resized = false
            frame.layoutParams.width = frameW
            frame.layoutParams.height = frameH
            bg.layoutParams.width = bgW
            bg.layoutParams.height = bgH
            (bg.layoutParams as? FrameLayout.LayoutParams)?.gravity = bgGravity
            iconLp.width = iconW
            iconLp.height = iconH
            iconLp.gravity = iconGravity
            iconLp.leftMargin = iconMarginL
            iconLp.topMargin = iconMarginT
            bg.outlineProvider = origOutline
            bg.clipToOutline = origClip
            updateIconFrameClip(frame, nativeW.toFloat(), nativeH.toFloat(), origFrameRadius)
            labelDecors.remove(this)
            forceLayoutAll(tile, frame, bg, icon)
        }
    }

    private inner class TileLabelDrawable(private val decor: TileDecor) : Drawable() {
        var grow = 0f
        var tall = 0f
        var w = 0
        var h = 0

        private val titlePaint = TextPaint(1).apply {
            typeface = if (Build.VERSION.SDK_INT >= 28) Typeface.create(Typeface.DEFAULT, 650, false) else Typeface.DEFAULT_BOLD
        }
        private val subtitlePaint = TextPaint(1)

        override fun draw(canvas: Canvas) = drawWithAlpha(canvas, decor.tile.alpha)

        fun drawWithAlpha(canvas: Canvas, effectiveAlpha: Float) {
            if (grow <= 0.01f || effectiveAlpha <= 0.005f) return
            val stateObj = tileState(decor.tile) ?: return
            val label = (stateField(stateObj, "label") as? CharSequence)?.toString()?.takeIf { it.isNotBlank() }
                ?: decor.tile.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: return
            var st = (stateField(stateObj, "state") as? Int) ?: 1
            if (st != 2) {
                val activeFlag = runCatching {
                    findField(decor.tile.javaClass, "mTileState")?.getBoolean(decor.tile)
                }.getOrNull()
                if (activeFlag == true) st = 2
            }
            val rawSub = (stateField(stateObj, "secondaryLabel") as? CharSequence)?.toString()
                ?.takeIf { it.isNotBlank() }
            val sub = if (rawSub != null) sanitizeSecondaryLabel(rawSub) else FsText.stateText(st)
            if (!decor.tile.isShown || decor.tile.width <= 0) return

            val side = decor.cellSide.toFloat()
            val color = if (st == 2) Color.BLACK else Color.WHITE
            val a = (grow * grow * 255f * effectiveAlpha).toInt().coerceIn(0, 255)
            if (a <= 0) return

            titlePaint.color = color
            titlePaint.alpha = a
            subtitlePaint.color = color
            subtitlePaint.alpha = (a * if (st == 2) 0.7f else 0.64f).toInt()
            titlePaint.textSize = 0.185f * side
            subtitlePaint.textSize = 0.158f * side

            val x = lerp(0.9f * side, 0.24f * side, tall)
            val rightPad = 0.2f * side
            val availW = w - rightPad - x
            if (availW <= 0.3f * side) return

            val t = TextUtils.ellipsize(label, titlePaint, availW, TextUtils.TruncateAt.END).toString()
            val s = TextUtils.ellipsize(sub, subtitlePaint, availW, TextUtils.TruncateAt.END).toString()
            val gap = 0.03f * side
            val totalH = titlePaint.textSize + gap + subtitlePaint.textSize
            val yTop = lerp((h - totalH) / 2f, h - rightPad - totalH, tall)

            canvas.drawText(t, x, yTop + titlePaint.textSize * 0.92f, titlePaint)
            canvas.drawText(s, x, yTop + titlePaint.textSize + gap + subtitlePaint.textSize * 0.92f, subtitlePaint)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    @SuppressLint("ViewConstructor")
    private inner class LabelLayer(context: Context) : View(context) {
        private val tileMatrix = Matrix()
        private val layerMatrix = Matrix()
        private val inverse = Matrix()
        private val values = FloatArray(9)
        private var signature = 0L

        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            val sig = computeSignature()
            if (sig != signature) {
                signature = sig
                invalidate()
            }
            true
        }

        init {
            isClickable = false
            isFocusable = false
            setWillNotDraw(false)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent?): Boolean = false

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            viewTreeObserver.addOnPreDrawListener(preDraw)
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            viewTreeObserver.removeOnPreDrawListener(preDraw)
        }

        private fun toWindow(view: View, out: Matrix) {
            out.reset()
            var cur: View? = view
            while (cur != null) {
                if (!cur.matrix.isIdentity) out.postConcat(cur.matrix)
                if (Build.VERSION.SDK_INT >= 29) {
                    cur.animationMatrix?.let { out.postConcat(it) }
                }
                out.postTranslate(cur.left.toFloat(), cur.top.toFloat())
                val p = cur.parent as? View ?: break
                out.postTranslate(-p.scrollX.toFloat(), -p.scrollY.toFloat())
                cur = p
            }
        }

        private fun computeSignature(): Long {
            toWindow(this, layerMatrix)
            val stopAt = parent as? View
            var h = 17L
            val snapshot = synchronized(labelDecors) { labelDecors.toList() }
            for (d in snapshot) {
                val t = d.tile
                if (!t.isAttachedToWindow) continue
                val effAlpha = effectiveAlpha(t, stopAt)
                toWindow(t, tileMatrix)
                tileMatrix.getValues(values)
                for (f in values) h = h * 31L + (f * 100f).toLong()
                h = h * 31L + t.width
                h = h * 31L + t.height
                h = h * 31L + (effAlpha * 255f).toLong()
                h = h * 31L + if (t.isShown) 1L else 0L
                val st = tileState(t)
                if (st != null) {
                    h = h * 31L + (stateField(st, "label")?.hashCode() ?: 0)
                    h = h * 31L + (stateField(st, "secondaryLabel")?.hashCode() ?: 0)
                    h = h * 31L + ((stateField(st, "state") as? Int) ?: 0)
                }
            }
            return h
        }

        override fun onDraw(canvas: Canvas) {
            toWindow(this, layerMatrix)
            if (!layerMatrix.invert(inverse)) inverse.reset()
            val stopAt = parent as? View
            val snapshot = synchronized(labelDecors) { labelDecors.toList() }
            for (d in snapshot) {
                val t = d.tile
                val effAlpha = effectiveAlpha(t, stopAt)
                if (effAlpha <= 0.005f) continue
                toWindow(t, tileMatrix)
                tileMatrix.postConcat(inverse)
                val save = canvas.save()
                canvas.concat(tileMatrix)
                withoutNightMode(canvas) { d.label.drawWithAlpha(canvas, effAlpha) }
                canvas.restoreToCount(save)
            }
        }
    }

    private fun withoutNightMode(canvas: Canvas, block: () -> Unit) {
        val nm = canvasNightMode
        val prev = if (nm != null) runCatching { nm.second.invoke(canvas) as? Int }.getOrNull() else null
        if (nm != null) runCatching { nm.first.invoke(canvas, 0) }
        try {
            block()
        } finally {
            if (nm != null && prev != null && prev != 0) {
                runCatching { nm.first.invoke(canvas, prev) }
            }
        }
    }

    private class TreeEntry(val view: View, val w: Int, val h: Int, val matchW: Boolean, val matchH: Boolean)

    private inner class TreeDecor(
        private val root: View,
        private val nativeW: Int,
        private val nativeH: Int,
        private val kind: FsKind = FsKind.OTHER,
    ) {
        private val entries = ArrayList<TreeEntry>()
        private val iconFrame: View? = runCatching { findField(root.javaClass, "mIconFrame")?.get(root) as? View }.getOrNull()
        private val bgView: View? = runCatching { findField(root.javaClass, "mBg")?.get(root) as? View }.getOrNull()
        private val origClipRadius: Float? = readClipRadius(root)
        private var collected = false
        private var resized = false

        private fun collect(v: View, depth: Int) {
            if (v !== root) {
                val lp = v.layoutParams
                if (lp != null) {
                    val isCore = (v === iconFrame || v === bgView)
                    val mw = (lp.width > 0 && abs(lp.width - nativeW) <= 6) || (isCore && lp.width > 0)
                    val mh = (lp.height > 0 && abs(lp.height - nativeH) <= 6) || (isCore && lp.height > 0)
                    if (mw || mh) entries.add(TreeEntry(v, lp.width, lp.height, mw, mh))
                }
            }
            if (depth >= 5 || v !is ViewGroup) return
            for (i in 0 until v.childCount) collect(v.getChildAt(i), depth + 1)
        }

        fun apply(w: Int, h: Int, clipRadius: Float? = null) {
            val isNative = abs(w - nativeW) <= 1 && abs(h - nativeH) <= 1
            if (isNative && !resized) return
            if (!collected) {
                collected = true
                collect(root, 0)
            }
            resized = !isNative
            for (e in entries) {
                val lp = e.view.layoutParams ?: continue
                if (e.matchW) lp.width = if (isNative) e.w else w
                if (e.matchH) lp.height = if (isNative) e.h else h
                e.view.forceLayout()
            }
            if (iconFrame != null && kind != FsKind.SLIDER) {
                val r = if (isNative) {
                    origClipRadius ?: (min(nativeW, nativeH) / 2f)
                } else {
                    clipRadius ?: origClipRadius ?: (min(w, h) / 2f)
                }
                val cw = if (isNative) nativeW.toFloat() else w.toFloat()
                val ch = if (isNative) nativeH.toFloat() else h.toFloat()
                updateIconFrameClip(iconFrame, cw, ch, r)
            }
            root.forceLayout()
        }
    }

    private fun updateIconFrameClip(frame: View, w: Float, h: Float, radius: Float) {
        if (w <= 0f || h <= 0f) return
        val clampedR = radius.coerceIn(0f, min(w, h) / 2f)
        runCatching {
            val m = frame.javaClass.methods.firstOrNull {
                it.name == "updateClipPath" &&
                    it.parameterTypes.size == 3 &&
                    it.parameterTypes[0] == Float::class.javaPrimitiveType &&
                    it.parameterTypes[1] == Float::class.javaPrimitiveType &&
                    it.parameterTypes[2] == Float::class.javaPrimitiveType
            }
            if (m != null) {
                m.invoke(frame, w, h, clampedR)
                frame.invalidate()
            }
        }
    }

    private fun readClipRadius(view: View): Float? {
        runCatching {
            val f = findField(view.javaClass, "mBgRadius")
            if (f != null) {
                val v = f.get(view)
                if (v is Number && v.toFloat() > 0f) return v.toFloat()
            }
        }
        runCatching {
            val params = findField(view.javaClass, "mParams")?.get(view) ?: return@runCatching
            val shape = findField(params.javaClass, "mQSTileBgShapeParams")?.get(params) ?: return@runCatching
            val r = findField(shape.javaClass, "mBgClipRadius")?.get(shape) as? Number
            if (r != null && r.toFloat() > 0f) return r.toFloat()
        }
        return null
    }

    private fun findSeekBarRadius(root: View): Float? {
        val cached = seekBarCache[root]?.get()
        val sb = cached ?: findDescendant(root, 0) {
            val n = it.javaClass.simpleName
            n.contains("SeekBar") || n.contains("Slider")
        }?.also { seekBarCache[root] = WeakReference(it) } ?: return null
        return runCatching {
            val v = findField(sb.javaClass, "mRadiusX")?.get(sb) as? Number
            v?.toFloat()?.takeIf { it > 0f }
        }.getOrNull()
    }

    private fun findDescendant(v: View, depth: Int, pred: (View) -> Boolean): View? {
        if (pred(v)) return v
        if (depth > 8 || v !is ViewGroup) return null
        for (i in 0 until v.childCount) {
            findDescendant(v.getChildAt(i), depth + 1, pred)?.let { return it }
        }
        return null
    }

    internal fun effectiveAlpha(view: View, stopAt: View?): Float {
        if (!view.isAttachedToWindow || !view.isShown) return 0f
        var a = 1f
        var cur: View? = view
        while (cur != null && cur !== stopAt) {
            if (cur.visibility != View.VISIBLE) return 0f
            a *= cur.alpha
            if (a <= 0.002f) return 0f
            cur = cur.parent as? View
        }
        // Also guard against horizontal page swipe translating Control Center off-screen
        val screenW = view.resources.displayMetrics.widthPixels
        if (screenW > 0 && view.width > 0) {
            val loc = IntArray(2)
            view.getLocationInWindow(loc)
            if (loc[0] + view.width <= 0 || loc[0] >= screenW) return 0f
        }
        return a.coerceIn(0f, 1f)
    }

    internal fun panelEffectiveAlpha(stopAt: View?): Float {
        val fixed = fixedRef.get()
        if (fixed != null && fixed.isAttachedToWindow) {
            return effectiveAlpha(fixed, stopAt)
        }
        val panel = panelRef.get()
        if (panel != null && panel.isAttachedToWindow) {
            return effectiveAlpha(panel, stopAt)
        }
        return 0f
    }

    private inner class MediaDecor(item: Item) {
        private val root = item.view
        private val tree = TreeDecor(item.view, item.nativeW, item.nativeH, FsKind.MEDIA)
        private val nativeW = item.nativeW
        private val nativeH = item.nativeH
        private var overlay: FreestyleMediaView? = null
        private val contentViews: List<View> by lazy {
            listOfNotNull(findByIdName(root, "rl_top_parent"), findByIdName(root, "rl_bottom_parent"))
        }

        fun apply(w: Int, h: Int, target: FsSize) {
            tree.apply(w, h)
            val m = metrics ?: return
            val frac = max(
                abs(w - m.w(2)).toFloat() / (m.cell + m.gapH).coerceAtLeast(1),
                abs(h - m.h(2)).toFloat() / (m.cellH + m.gapV).coerceAtLeast(1),
            ).coerceIn(0f, 1f)
            if (frac <= 0.001f && overlay == null) return
            val vg = root as? ViewGroup ?: return
            val host = (0 until vg.childCount).map { vg.getChildAt(it) }.firstOrNull { it is FrameLayout } as? FrameLayout
                ?: (vg as? FrameLayout)
                ?: return
            val ov = overlay ?: FreestyleMediaView(root.context, this@FreestyleControlCenterHook).also {
                overlay = it
                host.addView(it, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            }
            ov.sizeClass = target
            ov.metrics = m
            ov.alpha = frac
            ov.visibility = if (frac <= 0.001f) View.GONE else View.VISIBLE
            contentViews.forEach { it.alpha = 1f - frac }
        }

        fun restore() {
            tree.apply(nativeW, nativeH)
            overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
            overlay = null
            contentViews.forEach { it.alpha = 1f }
        }
    }

    private fun restoreAll() {
        tileDecors.values.toList().forEach { runCatching { it.restore() } }
        for ((v, td) in treeDecors) {
            val sz = nativeSizes[v]
            if (sz != null) runCatching { td.apply(sz[0], sz[1]) }
        }
        mediaDecors.values.toList().forEach { runCatching { it.restore() } }
        for (item in items()) {
            item.view.translationY = 0f
            item.view.translationX = 0f
            if (item.kind == FsKind.FOCUS) {
                findByIdName(item.view, "qs_focus_content_container")?.alpha = 1f
                findByIdName(item.view, "zen_mode_container")?.translationX = 0f
            }
        }
        springRows.clear()
        targets.clear()
        shownRects.clear()
        targetSignature = ""
    }

    private fun syncLabelLayer() {
        val panel = panelRef.get()
        val host = panel?.parent as? ViewGroup
        if (!isActive() || host == null) {
            labelLayer?.let { (it.parent as? ViewGroup)?.removeView(it) }
            labelLayer = null
            return
        }
        val cur = labelLayer
        if (cur == null || cur.parent !== host) {
            cur?.let { (it.parent as? ViewGroup)?.removeView(it) }
            val layer = LabelLayer(host.context)
            host.addView(layer, host.indexOfChild(panel) + 1, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            labelLayer = layer
        }
    }

    private fun syncIosHeader() {
        val panel = panelRef.get()
        val want = isIosStyle && isActive() && panel != null
        val cur = iosHeader
        if (!want) {
            if (cur != null) {
                cur.restore()
                (cur.parent as? ViewGroup)?.removeView(cur)
                iosHeader = null
            }
            return
        }
        if (cur != null && cur.isAttachedToWindow && cur.parent === panel!!.parent) return
        if (cur != null) {
            cur.restore()
            (cur.parent as? ViewGroup)?.removeView(cur)
        }
        val host = panel!!.parent as? ViewGroup ?: return
        val hdr = FreestyleIosHeader(panel.context, panel, this)
        host.addView(hdr, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        iosHeader = hdr
    }

    internal fun headerEdit(panel: ViewGroup) {
        if (freestyleEnabled && runCatching { openEditor(panel) }.getOrDefault(false)) return
        openVivoEditor(panel)
    }

    private fun openEditor(panel: ViewGroup): Boolean {
        if (editor != null) return true
        if (layout == null) captureDefault()
        if (!isActive()) return false
        val host = panel.parent as? ViewGroup ?: return false
        val ed = FreestyleEditorView(panel.context, panel, this)
        editor = ed
        panel.rootView?.let { hookRootTouches(it) }
        host.addView(ed, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        ed.open()
        return true
    }

    private fun hookRootTouches(root: View) {
        var cls: Class<*>? = root.javaClass
        while (cls != null && cls != View::class.java) {
            if (rootHooked.add(cls)) {
                val m = runCatching { cls.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java) }.getOrNull()
                if (m != null) {
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val ed = if (!cleanedUp && !forwarding) editor else null
                                val v = chain.thisObject as? View
                                if (ed != null && v != null && v === ed.rootView && ed.isAttachedToWindow) {
                                    val ev = chain.args.firstOrNull() as? MotionEvent
                                    if (ev != null) {
                                        forwardToEditor(ed, ev)
                                        return@intercept true
                                    }
                                }
                                chain.proceed()
                            }
                    }
                }
            }
            cls = cls.superclass
        }
    }

    private fun forwardToEditor(ed: FreestyleEditorView, event: MotionEvent) {
        val loc = IntArray(2)
        ed.getLocationInWindow(loc)
        val copy = MotionEvent.obtain(event)
        copy.offsetLocation(-loc[0].toFloat(), -loc[1].toFloat())
        forwarding = true
        try {
            ed.dispatchTouchEvent(copy)
        } finally {
            forwarding = false
            copy.recycle()
        }
    }

    internal fun editorClosed(view: FreestyleEditorView, save: Boolean) {
        if (editor === view) editor = null
        if (save) persist()
    }

    internal fun openVivoEditor(panel: ViewGroup) {
        val editBtn = panel.rootView?.let { findByIdName(it, "vivo_icon_edit") } ?: panel
        passThroughEdit = true
        try {
            panel.javaClass.methods.firstOrNull {
                it.name == "showEdit" && it.parameterTypes.size == 1
            }?.invoke(panel, editBtn)
        } catch (_: Throwable) {
        } finally {
            passThroughEdit = false
        }
    }

    internal fun rectIn(item: Item, target: View, out: RectF): Boolean {
        val v = item.view
        if (v.width <= 0 || v.height <= 0 || !v.isAttachedToWindow) return false
        val parent = v.parent as? View ?: return false
        val a = IntArray(2)
        val b = IntArray(2)
        parent.getLocationInWindow(a)
        target.getLocationInWindow(b)
        val l = (a[0] - b[0]) + v.left + v.translationX
        val t = (a[1] - b[1]) + v.top + v.translationY
        out.set(l, t, l + v.width, t + v.height)
        return true
    }

    internal fun gridOrigin(target: View): FloatArray? {
        val fixed = fixedRef.get() ?: return null
        val a = IntArray(2)
        val b = IntArray(2)
        fixed.getLocationInWindow(a)
        target.getLocationInWindow(b)
        return floatArrayOf((a[0] - b[0] + fixed.paddingLeft).toFloat(), (a[1] - b[1] + fixed.paddingTop).toFloat())
    }

    internal fun targetSize(spec: String): FsSize? = targetSizes[spec]

    internal fun cornerRadius(item: Item, w: Float, h: Float): Float {
        val m = metrics
        val base = (if (m != null) min(m.cell, m.cellH) else min(item.nativeW, item.nativeH)).toFloat()
        val halfMin = min(w, h) / 2f
        return when (item.kind) {
            FsKind.SLIDER -> {
                val r = findSeekBarRadius(item.view) ?: (base * 0.34f)
                min(halfMin, r)
            }
            FsKind.CONNECT, FsKind.MEDIA -> {
                val r = readClipRadius(item.view)?.takeIf { it < halfMin } ?: (base * 0.36f)
                min(halfMin, r)
            }
            else -> min(halfMin, base / 2f)
        }
    }

    internal fun setSize(spec: String, size: FsSize) {
        val l = layout ?: return
        if (l.sizes[spec] == size) return
        l.sizes[spec] = size
        requestLayoutAll()
    }

    internal fun move(spec: String, anchor: String?, after: Boolean) {
        val l = layout ?: return
        if (spec == anchor) return
        if (!l.order.remove(spec)) return
        val idx = anchor?.let { l.order.indexOf(it).takeIf { i -> i >= 0 } }
        if (idx == null) {
            l.order.add(spec)
        } else {
            l.order.add(if (after) idx + 1 else idx, spec)
        }
        requestLayoutAll()
    }

    internal fun visibleOrder(): List<String> {
        val l = layout ?: return emptyList()
        return l.order.filter { !l.hidden.contains(it) && targetSizes.containsKey(it) }
    }

    internal fun startDrag(spec: String) {
        val rf = currentRect(spec) ?: return
        dragRect.set(rf)
        dragSpec = spec
    }

    internal fun dragBy(dx: Float, dy: Float, base: RectF) {
        dragRect.set(base.left + dx, base.top + dy, base.right + dx, base.bottom + dy)
        requestLayoutAll()
    }

    internal fun gridRect(spec: String): RectF? = currentRect(spec)?.let { RectF(it) }

    internal fun endDrag() {
        val spec = dragSpec ?: return
        val snap = HashMap<String, RectF>()
        for (k in targets.keys) currentRect(k)?.let { snap[k] = RectF(it) }
        dragSpec = null
        fromRects.clear()
        fromRects.putAll(snap)
        snap[spec]?.let { fromRects[spec] = it }
        startMorph()
    }

    internal fun remove(item: Item) {
        val l = layout ?: return
        l.hidden.add(item.spec)
        requestLayoutAll()
        if (item.kind != FsKind.TILE || item.spec.startsWith("view:")) return
        mainHandler.postDelayed({
            if (cleanedUp) return@postDelayed
            editTileList { it.remove(item.spec) }
            l.hidden.remove(item.spec)
            l.order.remove(item.spec)
            l.sizes.remove(item.spec)
        }, ANIM_MS)
    }

    internal fun add(spec: String) {
        val l = layout ?: return
        if (l.hidden.remove(spec)) {
            l.order.remove(spec)
            l.order.add(spec)
            requestLayoutAll()
            return
        }
        l.order.remove(spec)
        l.order.add(spec)
        l.sizes.putIfAbsent(spec, FsSize.S1x1)
        editTileList { if (!it.contains(spec)) it.add(spec) }
    }

    internal fun reset() {
        if (layout == null) return
        val orderRef = if (isIosStyle) IOS_ORDER else DEFAULT_FIXED_ORDER
        val sorted = items().sortedWith(
            compareBy({ !it.inFixed }, { if (it.inFixed) orderRef.indexOf(it.spec).let { i -> if (i >= 0) i else 99 } else 0 }),
        )
        val fresh = FsLayout()
        for (item in sorted) {
            fresh.order.add(item.spec)
            fresh.sizes[item.spec] = if (item.sizes.contains(item.nativeSize)) item.nativeSize else item.sizes.first()
        }
        layout = fresh
        targetSignature = ""
        clearPersistedLayout()
        requestLayoutAll()
    }

    internal fun hiddenSpecs(): List<String> = layout?.hidden?.toList().orEmpty()

    internal fun tileList(): MutableList<String> {
        val cr = appContext?.contentResolver ?: return mutableListOf()
        val raw = runCatching { Settings.Secure.getString(cr, TILES_SETTING) }.getOrNull().orEmpty()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toMutableList()
    }

    internal fun stockList(): List<String> {
        val cr = appContext?.contentResolver ?: return emptyList()
        val raw = runCatching { Settings.Secure.getString(cr, STOCK_SETTING) }.getOrNull().orEmpty()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun editTileList(change: (MutableList<String>) -> Unit) {
        val cr = appContext?.contentResolver ?: return
        val list = tileList()
        if (list.isEmpty()) return
        change(list)
        val joined = list.joinToString(",")
        Thread {
            runCatching { Settings.Secure.putString(cr, TILES_SETTING, joined) }
        }.start()
    }

    internal fun findByIdName(root: View, name: String): View? = walkById(root, name, 0)

    private fun walkById(v: View, name: String, depth: Int): View? {
        if (v.id != View.NO_ID) {
            val entry = runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull()
            if (entry == name) return v
        }
        if (depth > 12 || v !is ViewGroup) return null
        for (i in 0 until v.childCount) {
            walkById(v.getChildAt(i), name, depth + 1)?.let { return it }
        }
        return null
    }

    private fun hasDescendant(v: View, depth: Int = 0, pred: (View) -> Boolean): Boolean {
        if (pred(v)) return true
        if (depth > 8 || v !is ViewGroup) return false
        for (i in 0 until v.childCount) {
            if (hasDescendant(v.getChildAt(i), depth + 1, pred)) return true
        }
        return false
    }

    private fun findField(cls: Class<*>, name: String): Field? {
        val key = "${cls.name}#$name"
        fieldCache[key]?.let { return it }
        if (missingFields.contains(key)) return null
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null) {
                f.isAccessible = true
                fieldCache[key] = f
                return f
            }
            cur = cur.superclass
        }
        missingFields.add(key)
        return null
    }

    private fun intField(obj: Any, name: String): Int =
        runCatching { findField(obj.javaClass, name)?.getInt(obj) }.getOrNull() ?: -1

    private fun callInt(obj: Any, name: String): Int = runCatching {
        var cur: Class<*>? = obj.javaClass
        while (cur != null && cur != Any::class.java) {
            val m = runCatching { cur.getDeclaredMethod(name) }.getOrNull()
            if (m != null) {
                m.isAccessible = true
                return@runCatching (m.invoke(obj) as? Int) ?: -1
            }
            cur = cur.superclass
        }
        -1
    }.getOrDefault(-1)

    private fun tileState(tile: View): Any? =
        runCatching { findField(tile.javaClass, "mQSTileState")?.get(tile) }.getOrNull()

    private fun stateField(state: Any, name: String): Any? =
        runCatching { findField(state.javaClass, name)?.get(state) }.getOrNull()

    private fun setMeasured(v: View, w: Int, h: Int) {
        runCatching { setMeasuredMethod?.invoke(v, w, h) }
    }

    private fun exactly(px: Int): Int = View.MeasureSpec.makeMeasureSpec(max(0, px), View.MeasureSpec.EXACTLY)

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun forceLayoutAll(vararg views: View) {
        for (v in views) v.forceLayout()
    }

    companion object {
        private const val TAG = "OriginHooks/FreestyleCC"
        private const val ANIM_MS = 560L
        private const val LOCAL_PREFS_NAME = "originhooks_freestyle_cc"
        private const val KEY_SAVED_LAYOUT = "layout_v1"
        private const val TILES_SETTING = "SUPER_QS_CENTER_DEFAULT_TILES"
        private const val STOCK_SETTING = "SUPER_QS_CENTER_STOCK_TILES"

        private const val TILE_LAYOUT = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSTileLayout"
        private const val FIX_LAYOUT = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSFixTileLayout"
        private const val CUSTOM_LAYOUT = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSCustomTileLayout"
        private const val SCROLL_CONTAINER = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSPanelScrollContainer"
        private const val PANEL = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSPanel"
        private const val TILE_VIEW = "com.vivo.systemuiplugin.systemui.qs.VivoQSTileView"
        private const val TILE_VIEW_IMPL = "com.vivo.systemuiplugin.systemui.qs.tileimpl.VivoSuperQSTileViewImpl"
        private const val BLUETOOTH_TILE = "com.vivo.systemuiplugin.systemui.qs.tiles.VivoBluetoothTile"
        private val BROKEN_PCT_REGEX = Regex("(\\d{1,2}[.,]\\d{3}|\\d{3,5})%")

        private val IOS_ORDER = listOf(
            "connect_group",
            "music",
            "volume_group",
            "light_seek_bar",
            "volume_seek_bar",
            "focus_group",
        )
        private val DEFAULT_FIXED_ORDER = listOf(
            "connect_group",
            "music",
            "volume_group",
            "volume_seek_bar",
            "light_seek_bar",
            "focus_group",
        )
    }
}
