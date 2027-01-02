package com.originhooks.app.xposed.handlers.freestyle

import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.TextPaint
import android.util.Log
import android.view.InputEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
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

    private val os7Engine = Os7ControlCenterEngine(module, this, mainHandler)

    @Volatile
    private var freestyleEnabled = false

    @Volatile
    internal var isIosStyle = false
        private set

    // Visualizer setting: enlarged media tile tap opens the music app instead of
    // expanding the native OriginOS player (default off = native behaviour).
    @Volatile
    private var tapLaunchApp = false

    @Volatile
    private var enabled = false

    @Volatile
    private var wasActive = false

    @Volatile
    private var lastResetToken = 0L

    @Volatile
    private var resetTokenInitialized = false

    @Volatile
    private var cleanedUp = false

    private val tileWriteExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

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
    private var iotRef = WeakReference<View>(null)

    @Volatile
    private var scrollContainerClass: Class<*>? = null

    @Volatile
    private var editor: FreestyleEditorView? = null

    @Volatile
    private var editorAppear = 0f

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
    private val methodCache = ConcurrentHashMap<String, Method>()
    private val missingMethods = Collections.synchronizedSet(HashSet<String>())
    private val updateClipPathCache = ConcurrentHashMap<Class<*>, Method>()
    private val missingUpdateClipPath = Collections.synchronizedSet(HashSet<Class<*>>())
    private val resIdCache = ConcurrentHashMap<String, Int>()
    private val recordFields = ConcurrentHashMap<Class<*>, RecordFields>()

    private val nativeSizes = WeakHashMap<View, IntArray>()
    private val kinds = WeakHashMap<View, FsKind>()
    private val tileDecors = WeakHashMap<View, TileDecor>()
    private val tileDecorMisses = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val labelDecors = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap<TileDecor, Boolean>()))
    private val treeDecors = WeakHashMap<View, TreeDecor>()
    private val mediaDecors = WeakHashMap<View, MediaDecor>()
    private val iotDecors = WeakHashMap<View, IotDecor>()
    private val seekBarCache = WeakHashMap<View, WeakReference<View>>()
    private val focusViewsCache = WeakHashMap<View, Pair<View, View>>()
    private val clipRadiusCache = WeakHashMap<View, Float>()
    private val clipRadiusMisses = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val viewRows = WeakHashMap<View, Int>()
    private val vivoSpringViews = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val springRows = HashMap<Int, Float>()
    private var springMaxKey = -1
    private var lastPropagatedSpringRaw = Float.NaN

    private val tmpLocA = IntArray(2)
    private val tmpLocB = IntArray(2)
    private var dragViewRef = WeakReference<View>(null)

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

    fun isEditorOpen(): Boolean = editor != null && editor?.isClosing != true
    internal fun editorAppearProgress(): Float = editorAppear
    internal fun setEditorAppear(progress: Float) {
        editorAppear = progress.coerceIn(0f, 1f)
    }

    fun installSystemUi(classLoader: ClassLoader) {
        refreshPrefs(notifyLayout = false)
        if (frameworkHooked.compareAndSet(false, true)) {
            hookFrameworkSide()
        }
        installPlugin(classLoader)
    }

    fun installPlugin(pluginClassLoader: ClassLoader) {
        refreshPrefs(notifyLayout = false)
        val targetsList = listOf(TILE_LAYOUT, FIX_LAYOUT, CUSTOM_LAYOUT, SCROLL_CONTAINER, PANEL, PANEL_ANIMATOR, TILE_VIEW, TILE_VIEW_IMPL, BLUETOOTH_TILE, FAKE_MUSIC_DETAIL)
        var legacyGridFound = false
        var pluginQsPresent = false
        for (name in targetsList) {
            val cls = runCatching { Class.forName(name, false, pluginClassLoader) }.getOrNull() ?: continue
            if (name == FIX_LAYOUT || name == CUSTOM_LAYOUT || name == PANEL) {
                legacyGridFound = true
            }
            if (name == TILE_VIEW || name == PANEL_ANIMATOR) {
                pluginQsPresent = true
            }
            hookPluginClass(cls)
        }
        val os7Found = os7Engine.installPlugin(pluginClassLoader)
        if (!legacyGridFound && !os7Found && pluginQsPresent) {
            module.log(
                Log.WARN,
                TAG,
                "Neither OS 5/6 VivoSuperQSPanel nor OS 7 VivoSuperQSContainer found in SystemUIPlugin",
            )
        }
        // Hot Reload recovery: discover already-attached VivoSuperQSFixTileLayout / CustomTileLayout
        // so Freestyle / iOS 26 Control Center activates immediately on the next pull-down.
        if (!os7Engine.detected) {
            mainHandler.post {
                if (!cleanedUp) discoverLiveGrids()
            }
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
            key == HookPreferences.KEY_FREESTYLE_RESET_TOKEN ||
            key == HookPreferences.KEY_MUSIC_WAVE_TAP_LAUNCH_APP
        ) {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                refreshPrefs(notifyLayout = true)
            } else {
                mainHandler.post {
                    if (!cleanedUp) refreshPrefs(notifyLayout = true)
                }
            }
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
        val prevTapLaunch = tapLaunchApp
        tapLaunchApp = prefs?.getBoolean(HookPreferences.KEY_MUSIC_WAVE_TAP_LAUNCH_APP, false) ?: false
        if (tapLaunchApp != prevTapLaunch) {
            module.log(Log.INFO, TAG, "tapLaunchApp=$tapLaunchApp")
        }
        os7Engine.updatePrefs(freestyleEnabled, isIosStyle, notify = notifyLayout)

        val resetToken = prefs?.getLong(HookPreferences.KEY_FREESTYLE_RESET_TOKEN, 0L) ?: 0L
        val didReset = if (!resetTokenInitialized) {
            if (prefs != null) {
                resetTokenInitialized = true
                lastResetToken = resetToken
            }
            false
        } else {
            val changed = resetToken != 0L && resetToken != lastResetToken
            lastResetToken = resetToken
            changed
        }

        if (prevIos != isIosStyle) {
            metrics = null
            if (!freestyleEnabled) layout = null
        }

        if (didReset) {
            clearPersistedLayout()
            targetSignature = ""
        } else if (freestyleEnabled && !prevFreestyle) {
            layout = null
            loadPersistedLayout()
        } else if (!freestyleEnabled && prevFreestyle) {
            editor?.close(save = false, immediate = true)
            editor = null
            layout = null
        }

        if (!notifyLayout) return
        val apply = {
            if (!cleanedUp) {
                if (prevEnabled && !enabled) {
                    editor?.close(save = false, immediate = true)
                    editor = null
                    restoreAll()
                } else if (!freestyleEnabled && prevFreestyle && enabled) {
                    restoreAll()
                    captureDefault()
                } else if (didReset && enabled) {
                    reset()
                }
                targetSignature = ""
                requestLayoutAll()
                syncIosHeader()
                syncLabelLayer()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply()
        } else {
            mainHandler.post(apply)
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        os7Engine.cleanupForHotReload()
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { tileWriteExecutor.shutdownNow() }
        val teardown = {
            runCatching { morphAnimator?.cancel() }
            morphAnimator = null
            runCatching { editor?.close(save = false, immediate = true) }
            editor = null
            editorAppear = 0f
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
            runCatching { requestLayoutAll() }
            iotRef = WeakReference(null)
            dragSpec = null
            dragViewRef.get()?.translationZ = 0f
            dragViewRef = WeakReference(null)
            tileDecors.clear()
            treeDecors.clear()
            mediaDecors.clear()
            iotDecors.clear()
            seekBarCache.clear()
            focusViewsCache.clear()
            clipRadiusCache.clear()
            clipRadiusMisses.clear()
            labelDecors.clear()
            viewRows.clear()
            vivoSpringViews.clear()
            springRows.clear()
            springMaxKey = -1
            lastPropagatedSpringRaw = Float.NaN
            targets.clear()
            targetSizes.clear()
            fromRects.clear()
            shownRects.clear()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown()
        } else {
            val latch = java.util.concurrent.CountDownLatch(1)
            mainHandler.post {
                try {
                    teardown()
                } finally {
                    latch.countDown()
                }
            }
            runCatching { latch.await(200L, java.util.concurrent.TimeUnit.MILLISECONDS) }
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
                                val vg = if (!cleanedUp) chain.thisObject as? ViewGroup else null
                                if (vg != null) {
                                    remember(vg, isFixed)
                                    if (wasActive && !isActive()) {
                                        runCatching { handleInactiveTransition() }
                                    }
                                }
                                val res = chain.proceed()
                                if (!cleanedUp && vg != null) {
                                    if (isActive()) {
                                        wasActive = true
                                        runCatching { afterGridMeasure(vg) }
                                    } else if (wasActive) {
                                        runCatching { handleInactiveTransition() }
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
                    if (m.name == "showEdit") {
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
                    } else if (m.name == "runCloseLinkCenterAnimator") {
                        runCatching {
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val vg = chain.thisObject as? ViewGroup
                                    if (!cleanedUp && vg != null && isActive()) {
                                        val iot = (runCatching {
                                            findField(vg.javaClass, "mIotPluginViewContainer")?.get(vg) as? ViewGroup
                                        }.getOrNull()) ?: (iotRef.get() as? ViewGroup)
                                        if (iot != null) {
                                            iotDecors[iot]?.restore()
                                            iot.removeAllViews()
                                            iot.visibility = View.GONE
                                            iot.alpha = 1f
                                            iot.scaleX = 1f
                                            iot.scaleY = 1f
                                            iot.translationY = 0f
                                            viewRows.remove(iot)
                                        }
                                        runCatching { findField(vg.javaClass, "mIsIotShow")?.setBoolean(vg, false) }
                                        customRef.get()?.translationY = 0f
                                        targetSignature = ""
                                        requestLayoutAll()
                                        return@intercept null
                                    }
                                    chain.proceed()
                                }
                        }
                    } else if (m.name == "addIotPluginView") {
                        runCatching {
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (!cleanedUp && isActive()) {
                                        targetSignature = ""
                                        requestLayoutAll()
                                    }
                                    res
                                }
                        }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.showEdit/addIotPluginView/runCloseLinkCenterAnimator")
            }
            PANEL_ANIMATOR -> {
                for (m in methods) {
                    if (m.name != "executeIotExpandAnim") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && isActive()) {
                                    // Freestyle controls Connect Center's height directly; prevent Vivo's
                                    // stock expand animator from mutating mIotContainer.height or pushing
                                    // mCustomTileLayout.topMargin downward.
                                    requestLayoutAll()
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.executeIotExpandAnim")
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
            FAKE_MUSIC_DETAIL -> {
                for (m in methods) {
                    if (m.name != "showWithAnim" && m.name != "hideWithAnim") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp && shouldSuppressNativeMediaTransition()) {
                                    (chain.thisObject as? View)?.let { v ->
                                        runCatching { suppressFakeMediaTransition(v) }
                                    }
                                }
                                res
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.showWithAnim/hideWithAnim")
            }
            BLUETOOTH_TILE -> {
                for (m in methods) {
                    if (m.name != "getSecondaryLabel") continue
                    runCatching {
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp && enabled && res is String && res.isNotEmpty()) {
                                    val fixed = if (res.contains('%')) {
                                        fixBluetoothBatteryLabel(chain.thisObject, res) ?: res
                                    } else {
                                        res
                                    }
                                    val localized = FsText.localizeSecondaryLabel(fixed)
                                    if (localized != res) return@intercept localized
                                }
                                res
                            }
                    }
                }
                module.log(Log.INFO, TAG, "Hooked ${cls.simpleName}.getSecondaryLabel (battery % + locale fix)")
            }
        }
    }

    private fun shouldSuppressNativeMediaTransition(): Boolean {
        if (!enabled || !isActive()) return false
        return mediaDecors.values.any { it.hasVisibleOverlay() }
    }

    // Vivo's FakeMusicDetailLayout morphs a native gray copy of the QS media
    // tile into the full player before the real MusicCard window shows. When
    // our Freestyle overlay is active that fake tile replaces the full-bleed
    // album art and flashes gray, so skip the fake morph while keeping the
    // real MusicCard open/close flow untouched.
    private fun suppressFakeMediaTransition(v: View) {
        val animator = runCatching {
            findField(v.javaClass, "mAnimatorSet")?.get(v) as? android.animation.Animator
        }.getOrNull()
        runCatching { animator?.cancel() }
        runCatching {
            (findField(v.javaClass, "mFrom")?.get(v) as? View)?.visibility = View.VISIBLE
        }
        runCatching { v.visibility = View.GONE }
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
                        val ed = if (!cleanedUp) editor else null
                        if (ed != null && !ed.isClosing) {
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
                        if (ed != null && !ed.isClosing && v != null && ed.isAttachedToWindow && ed.rootView === v) {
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
                                if (fl != null && isScrollHost(fl)) {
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
                                if (fl != null && isScrollHost(fl)) {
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
            }.getOrNull() ?: findAncestorPanel(vg)
            if (panel != null) panelRef = WeakReference(panel)
        }
        // OS5 wraps the grids in a plain FrameLayout(id=scroll_container) inside
        // VivoPanelTileLayoutScrollerView instead of the OS6/7
        // VivoSuperQSPanelScrollContainer. Detect the real host dynamically.
        if (scrollContainerClass == null) {
            val parent = vg.parent as? View
            if (parent != null && (parent.javaClass.name.contains("ScrollContainer") ||
                    parent.javaClass.name.contains("ScrollerView"))
            ) {
                scrollContainerClass = parent.javaClass
            }
        }
    }

    private fun findAncestorPanel(vg: View): ViewGroup? {
        var p = vg.parent
        while (p is View) {
            if (p.javaClass.name == PANEL || (p.id != View.NO_ID && runCatching {
                    p.resources.getResourceEntryName(p.id)
                }.getOrNull() == "vivo_quick_settings_panel")
            ) {
                return p as? ViewGroup
            }
            p = p.parent
        }
        return null
    }

    private fun isQsScrollParent(p: View): Boolean {
        if (scrollContainerClass?.isInstance(p) == true) return true
        val cls = p.javaClass.name
        if (cls.contains("ScrollContainer") || cls.contains("ScrollerView")) return true
        val idName = if (p.id != View.NO_ID) {
            runCatching { p.resources.getResourceEntryName(p.id) }.getOrNull()
        } else {
            null
        }
        if (idName == "scroll_container") return true
        var cur: Any? = p.parent
        while (cur is View) {
            val n = cur.javaClass.name
            if (n == PANEL || n.contains("TileLayoutScrollerView") ||
                n.contains("QSPanelScrollContainer")
            ) {
                return true
            }
            cur = cur.parent
        }
        return false
    }

    private fun isScrollHost(fl: FrameLayout): Boolean {
        if (scrollContainerClass?.isInstance(fl) == true) return true
        val fixed = fixedRef.get() ?: return false
        val custom = customRef.get() ?: return false
        return fixed.parent === fl && custom.parent === fl
    }

    internal fun isActive(): Boolean {
        val fixed = fixedRef.get() ?: return false
        val custom = customRef.get() ?: return false
        if (!enabled || layout == null) return false
        if (fixed.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE) return false
        val p = fixed.parent as? View ?: return false
        if (p !== custom.parent) return false
        return isQsScrollParent(p)
    }

    private fun handleInactiveTransition() {
        if (!wasActive) return
        wasActive = false
        morphAnimator?.cancel()
        // Phase 1 (synchronous inside onMeasure/onLayout): restore LayoutParams, clipPaths,
        // outlines, and visibility ONLY — NEVER call addView()/removeView() during a
        // ViewGroup measure/layout traversal (mutating parent's child list mid-pass causes
        // NullPointerException in Framework ViewGroup.onMeasure and triggers LSPosed Safe Mode).
        editor?.visibility = View.GONE
        iosHeader?.let { hdr ->
            hdr.restoreVisuals()
            hdr.visibility = View.GONE
        }
        labelLayer?.visibility = View.GONE
        restoreAll(detachViews = false)
        // Phase 2 (after measure/layout finishes): safely detach overlay views from host.
        mainHandler.post {
            if (cleanedUp || isActive()) return@post
            editor?.close(save = false, immediate = true)
            mediaDecors.values.toList().forEach { runCatching { it.detachOverlay() } }
            syncIosHeader()
            syncLabelLayer()
        }
    }

    internal fun items(): List<Item> {
        val fixed = fixedRef.get() ?: return emptyList()
        val custom = customRef.get() ?: return emptyList()
        readMetrics(fixed, custom)
        val out = ArrayList<Item>()
        val seen = HashSet<String>()
        readRecords(fixed, true, out, seen)
        val container = fixed.parent as? FrameLayout
        val iot = container?.let { findActiveIot(it) }
        if (iot != null && seen.add(IOT_SPEC)) {
            out.add(makeIotItem(iot))
        }
        readRecords(custom, false, out, seen)
        return out
    }

    private fun makeIotItem(iot: View): Item {
        val vm = vivoMetrics
        val sz = nativeSizes.getOrPut(iot) {
            val w = iot.layoutParams?.width?.takeIf { it > 0 }
                ?: vm?.gridW
                ?: iot.measuredWidth
            val h = iot.measuredHeight.takeIf { it > 0 }
                ?: iot.layoutParams?.height?.takeIf { it > 0 }
                ?: vm?.cellH
                ?: 0
            intArrayOf(w, h)
        }
        if (sz[0] <= 0 && vm != null) sz[0] = vm.gridW
        if (sz[1] <= 0 && vm != null) sz[1] = vm.cellH
        return Item(IOT_SPEC, iot, FsKind.IOT, sz[0], sz[1], FsSize.S4x1, inFixed = false)
    }

    private fun readRecords(grid: ViewGroup, isFixed: Boolean, out: MutableList<Item>, seen: MutableSet<String>) {
        val getRecs = findNoArgMethod(grid.javaClass, "getTileRecords") ?: return
        val list = runCatching { getRecs.invoke(grid) as? List<*> }.getOrNull() ?: return
        for (rec in list) {
            if (rec == null) continue
            val rf = recordFields.getOrPut(rec.javaClass) {
                RecordFields(findField(rec.javaClass, "tile"), findField(rec.javaClass, "tileView"))
            }
            val view = runCatching { rf.view?.get(rec) as? View }.getOrNull() ?: continue
            if (view.parent !== grid) continue
            val tileObj = runCatching { rf.tile?.get(rec) }.getOrNull()
            val rawSpec = tileObj?.let { obj ->
                findNoArgMethod(obj.javaClass, "getTileSpec")?.let { m ->
                    runCatching { m.invoke(obj) as? String }.getOrNull()
                }
            }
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
            if (item.kind == FsKind.IOT || item.inFixed != isFixed) continue
            val rf = currentRect(item.spec) ?: continue
            val w = max(0, rf.width().roundToInt())
            val h = max(0, rf.height().roundToInt())
            applySize(item, w, h, targetSizes[item.spec])
            if (item.view.measuredWidth != w || item.view.measuredHeight != h || item.view.isLayoutRequested) {
                item.view.measure(exactly(w), exactly(h))
            }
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
        if (!isActive()) {
            if (wasActive) handleInactiveTransition()
            return
        }
        wasActive = true
        for (item in items()) {
            if (item.kind == FsKind.IOT || item.inFixed != isFixed) continue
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
        editor?.let { ed ->
            ed.markPositionsDirty()
            ed.invalidate()
        }
        if (isFixed) {
            val host = panelRef.get()?.parent
            val hdrOk = iosHeader?.let { it.isAttachedToWindow && it.parent === host && it.visibility == View.VISIBLE } == true
            val needHeaderSync = isIosStyle != hdrOk
            val lblOk = labelLayer?.let { it.isAttachedToWindow && it.parent === host && it.visibility == View.VISIBLE } == true
            val needLabelSync = !lblOk
            if (needHeaderSync || needLabelSync) {
                mainHandler.post {
                    if (cleanedUp) return@post
                    if (needHeaderSync) syncIosHeader()
                    if (needLabelSync) syncLabelLayer()
                }
            }
        }
    }

    private fun isIotContainer(v: View): Boolean {
        if (v.javaClass.name == IOT_CONTAINER) return true
        if (v.id != View.NO_ID) {
            val entry = runCatching { v.resources.getResourceEntryName(v.id) }.getOrNull()
            if (entry == "connect_center_container") return true
        }
        return false
    }

    private fun findActiveIot(container: FrameLayout): View? {
        val fixed = fixedRef.get()
        val custom = customRef.get()
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child === fixed || child === custom) continue
            if (!isIotContainer(child)) continue
            if (iotRef.get() !== child) iotRef = WeakReference(child)
            val hasChild = ((child as? ViewGroup)?.childCount ?: 0) > 0
            return if (child.visibility == View.VISIBLE && hasChild) child else null
        }
        return null
    }

    private fun afterScrollMeasure(container: FrameLayout) {
        if (!isActive()) return
        val fixed = fixedRef.get() ?: return
        if (fixed.parent !== container) return
        val list = items()
        val m = metrics
        var hasManagedIot = false
        if (m != null && list.isNotEmpty()) {
            plan(list)
            val iotItem = list.firstOrNull { it.kind == FsKind.IOT }
            if (iotItem != null) {
                hasManagedIot = true
                val rf = currentRect(iotItem.spec)
                val w = max(0, rf?.width()?.roundToInt() ?: 0)
                val h = max(0, rf?.height()?.roundToInt() ?: 0)
                iotDecor(iotItem).apply(w, h, targetSizes[iotItem.spec])
                if (iotItem.view.measuredWidth != w || iotItem.view.measuredHeight != h || iotItem.view.isLayoutRequested) {
                    iotItem.view.measure(exactly(w), exactly(h))
                }
            }
        }
        val topMargin = (fixed.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
        val editorExtra = if (isEditorOpen()) (96f * container.resources.displayMetrics.density).toInt() else 0
        val iotH = if (hasManagedIot) {
            0
        } else {
            findConnectCenter(container)?.takeIf { it.visibility == View.VISIBLE }?.measuredHeight ?: 0
        }
        setMeasured(
            container,
            container.measuredWidth,
            container.paddingTop + topMargin + fixed.measuredHeight + iotH + container.paddingBottom + editorExtra,
        )
    }

    private fun afterScrollLayout(container: FrameLayout) {
        if (!isActive()) return
        val fixed = fixedRef.get() ?: return
        val custom = customRef.get() ?: return
        if (fixed.parent !== container || custom.parent !== container) return
        custom.layout(fixed.left, fixed.top, fixed.left + custom.measuredWidth, fixed.top + custom.measuredHeight)
        if (custom.translationY != 0f) {
            custom.translationY = 0f
        }
        val m = metrics
        val iotItem = if (m != null) items().firstOrNull { it.kind == FsKind.IOT } else null
        if (iotItem != null && m != null) {
            val rf = currentRect(iotItem.spec)
            if (rf != null) {
                val w = max(0, rf.width().roundToInt())
                val h = max(0, rf.height().roundToInt())
                val decor = iotDecor(iotItem)
                if (iotItem.view.measuredWidth != w || iotItem.view.measuredHeight != h) {
                    decor.apply(w, h, targetSizes[iotItem.spec])
                    iotItem.view.measure(exactly(w), exactly(h))
                }
                val l = fixed.left + fixed.paddingLeft + rf.left.roundToInt()
                val t = fixed.top + fixed.paddingTop + rf.top.roundToInt()
                iotItem.view.layout(l, t, l + w, t + h)
                decor.postLayoutFix(w, h)
                if (w > 0 && h > 0) {
                    trackRow(iotItem, m)
                } else {
                    viewRows.remove(iotItem.view)
                }
            }
        } else {
            // OriginOS 5 fallback: when the connection-center card isn't promoted into the
            // Freestyle grid, keep it right below the repacked grid so it never overlaps tiles.
            val iot = findConnectCenter(container)
            if (iot != null && iot.visibility == View.VISIBLE) {
                val top = fixed.top + fixed.height
                iot.layout(iot.left, top, iot.left + iot.measuredWidth, top + iot.measuredHeight)
            }
            iotRef.get()?.let { viewRows.remove(it) }
        }
    }

    private fun findConnectCenter(container: ViewGroup): View? {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child === fixedRef.get() || child === customRef.get()) continue
            val idName = if (child.id != View.NO_ID) {
                runCatching { child.resources.getResourceEntryName(child.id) }.getOrNull()
            } else {
                null
            }
            if (idName == "connect_center_container") return child
        }
        return null
    }

    private fun routeToFixed(custom: ViewGroup, x: Float, y: Float): Boolean {
        val fixed = fixedRef.get() ?: return false
        for (i in 0 until custom.childCount) {
            val child = custom.getChildAt(i)
            if (child.visibility == View.VISIBLE && child.width > 0 && hit(child, x, y)) return false
        }
        val iot = iotRef.get()
        if (iot != null && iot.parent === custom.parent && iot.visibility == View.VISIBLE && iot.width > 0 && iot.height > 0) {
            val px = x + custom.left
            val py = y + custom.top
            if (hit(iot, px, py)) return true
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
        val iotItems = list.filter { it.kind == FsKind.IOT }
        val customItems = list.filter { !it.inFixed && it.kind != FsKind.IOT }
        val ordered = fixedItems + iotItems + customItems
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
            FsKind.TILE -> tileDecor(item.view)?.apply(w, h, effTarget, item.nativeSize)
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
        val maxKey = springMaxKey
        if (maxKey < 0 || springRows.isEmpty()) return null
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
                                    vivoSpringViews.add(v)
                                    val idx = callInt(v, "getAnimAreaIndex")
                                    if (idx >= 0) {
                                        springRows[idx] = raw
                                        if (idx > springMaxKey) springMaxKey = idx
                                    }
                                    val myTy = springFor(row) ?: raw
                                    if (abs(v.translationY - myTy) > 0.1f) {
                                        v.translationY = myTy
                                        editor?.let { ed ->
                                            ed.markPositionsDirty()
                                            ed.invalidate()
                                        }
                                    }
                                    // Propagate once per frame when the bottom-most animated area updates,
                                    // only to trailing rows Vivo's stock spring animator skips (O(N) instead of O(N^2)).
                                    if (idx >= 0 && idx == springMaxKey &&
                                        (lastPropagatedSpringRaw.isNaN() ||
                                            abs(raw - lastPropagatedSpringRaw) > 0.05f ||
                                            (raw == 0f && lastPropagatedSpringRaw != 0f))
                                    ) {
                                        lastPropagatedSpringRaw = raw
                                        for ((other, otherRow) in viewRows) {
                                            if (other !== v && !vivoSpringViews.contains(other) && other.isAttachedToWindow) {
                                                springFor(otherRow)?.let { targetTy ->
                                                    if (abs(other.translationY - targetTy) > 0.1f) {
                                                        other.translationY = targetTy
                                                    }
                                                }
                                            }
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
        val pair = focusViewsCache[item.view] ?: run {
            val group = findByIdName(item.view, "super_qs_tile_group") as? ViewGroup ?: return
            val zen = findByIdName(group, "zen_mode_container") ?: return
            val content = findByIdName(group, "qs_focus_content_container") ?: return
            (zen to content).also { focusViewsCache[item.view] = it }
        }
        val (zen, content) = pair
        val grown = ((w - m.cell).toFloat() / (m.w(2) - m.cell).coerceAtLeast(1)).coerceIn(0f, 1f)
        if (abs(content.alpha - grown) > 0.005f) content.alpha = grown
        val tx = lerp((w - zen.width) / 2f - zen.left, 0f, grown)
        if (abs(zen.translationX - tx) > 0.2f) zen.translationX = tx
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

    // Enlarged media tile tap routing: by default re-dispatch the tap into the
    // native media player view (stock OriginOS player expansion, same as a
    // normal-size tile tap on the artwork); only when the tap-launch setting is
    // on do we open the music app from the overlay instead.


    internal fun onMediaOverlayTap(
        overlay: FreestyleMediaView,
        downTime: Long,
        upTime: Long,
        x: Float,
        y: Float,
    ) {
        module.log(Log.INFO, TAG, "onMediaOverlayTap tapLaunchApp=$tapLaunchApp")
        if (tapLaunchApp) {
            overlay.openApp()
            return
        }
        val decor = mediaDecors.values.firstOrNull { it.isOverlay(overlay) }
        if (decor != null && decor.dispatchNativeTap(downTime, upTime, x, y)) return
        if (decor != null && decor.performNativeClick()) return
        overlay.openApp()
    }

    // Corner (media-output) taps always go to the native player at the same
    // coordinates: Vivo handles them inside the playerView touch routing
    // (controller.handleTouchEvent checks the corner rect), not via a click
    // listener on the corner container, so performClick() alone is a no-op.
    internal fun dispatchMediaTapToNative(
        overlay: FreestyleMediaView,
        downTime: Long,
        upTime: Long,
        x: Float,
        y: Float,
    ): Boolean {
        val decor = mediaDecors.values.firstOrNull { it.isOverlay(overlay) } ?: return false
        return decor.dispatchNativeTap(downTime, upTime, x, y)
    }

    internal fun dispatchMediaDownToNative(
        overlay: FreestyleMediaView,
        downTime: Long,
        x: Float,
        y: Float,
    ): Boolean {
        val decor = mediaDecors.values.firstOrNull { it.isOverlay(overlay) } ?: return false
        return decor.dispatchNativeDown(downTime, x, y)
    }

    internal fun dispatchMediaUpToNative(
        overlay: FreestyleMediaView,
        downTime: Long,
        upTime: Long,
        x: Float,
        y: Float,
    ): Boolean {
        val decor = mediaDecors.values.firstOrNull { it.isOverlay(overlay) } ?: return false
        return decor.dispatchNativeUp(downTime, upTime, x, y)
    }

    internal fun dispatchMediaCancelToNative(
        overlay: FreestyleMediaView,
        downTime: Long,
        x: Float,
        y: Float,
    ): Boolean {
        val decor = mediaDecors.values.firstOrNull { it.isOverlay(overlay) } ?: return false
        return decor.dispatchNativeCancel(downTime, x, y)
    }

    private fun mediaDecor(item: Item): MediaDecor =
        mediaDecors.getOrPut(item.view) { MediaDecor(item) }

    private fun iotDecor(item: Item): IotDecor =
        iotDecors.getOrPut(item.view) { IotDecor(item.view) }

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
        private val origIconLayerType: Int = icon.layerType
        private val origTileLayerType: Int = tile.layerType
        private val origFrameLayerType: Int = frame.layerType
        private val origBgLayerType: Int = bg.layerType
        private var iconImageView: ImageView? = null
        private var origIvLayerType: Int = View.LAYER_TYPE_NONE
        private var ivResolved = false

        private fun resolveIconImageView() {
            if (ivResolved) return
            val found = (icon as? ImageView)
                ?: findDescendant(icon, 0) { it is ImageView } as? ImageView
                ?: return
            iconImageView = found
            origIvLayerType = found.layerType
            ivResolved = true
        }

        private var nativeW = if (frameW > 0) frameW else tile.width
        private var nativeH = if (frameH > 0) frameH else tile.height
        private val origOutline: ViewOutlineProvider? = bg.outlineProvider
        private val origClip = bg.clipToOutline
        private var origFrameRadius: Float = readClipRadius(tile) ?: (min(nativeW, nativeH) / 2f)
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
        private var lastAppliedW = -1
        private var lastAppliedH = -1
        private var lastAppliedCellSide = -1

        /** Radius currently drawn by the tile background; used by the editor outline/handles. */
        fun effectiveRadius(w: Int, h: Int): Float {
            val half = min(w, h) / 2f
            val r = if (resized) radius else origFrameRadius
            return r.coerceIn(0f, half)
        }

        fun enforceLabelHidden() {
            if (vivoLabel != null && vivoLabel.visibility != View.GONE) {
                vivoLabel.visibility = View.GONE
                labelHidden = true
            }
        }

        fun apply(w: Int, h: Int, targetSize: FsSize, nativeSize: FsSize? = null) {
            val m = metrics ?: return
            // Native frame size from cell metrics, not the captured lp: after
            // a hot reload (no process restart) the captured frame/icon lps
            // may already carry a previous hook's enlarged values, which
            // would make the growth factor collapse to 1.
            val nativeFrameW = nativeSize?.let { m.w(it.w) } ?: nativeW
            val nativeFrameH = nativeSize?.let { m.h(it.h) } ?: nativeH
            if (nativeW <= 0 && tile.width > 0) {
                nativeW = tile.width
            }
            if (nativeH <= 0 && tile.height > 0) {
                nativeH = tile.height
            }
            if (nativeW <= 0 || nativeH <= 0) return
            if (cellSide <= 0) {
                cellSide = min(nativeW, nativeH)
                if (origFrameRadius <= 0f) {
                    origFrameRadius = readClipRadius(tile) ?: (cellSide / 2f)
                }
            }
            // In Freestyle (non-iOS) mode, a 1x1 tile at (m.cell, m.cellH) keeps frame & mBg
            // at their native square dimensions while hiding Vivo's below-tile label so rows
            // stay square and match connect_group/sliders without vertical stretching.
            val isNativeFreestyle1x1 = !isIosStyle &&
                targetSize == FsSize.S1x1 &&
                abs(w - m.cell) <= 2 &&
                abs(h - m.cellH) <= 2
            val isExactNativeFrame = abs(w - nativeFrameW) <= 1 && abs(h - nativeFrameH) <= 1
            enforceLabelHidden()
            // A native-sized multi-cell tile (e.g. stock 2x1 Bluetooth) still
            // gets the centered-icon treatment below; only true 1x1 tiles
            // keep the fully native layout via restore().
            val centerOnlyAtNative = isExactNativeFrame && targetSize != FsSize.S1x1
            if (isNativeFreestyle1x1 || (isExactNativeFrame && !centerOnlyAtNative)) {
                restore(keepLabelHidden = true)
                return
            }
            val wide = ((w - m.cell).toFloat() / (m.cell + m.gapH).coerceAtLeast(1)).coerceIn(0f, 1f)
            val tall = ((h - m.cellH).toFloat() / (m.cellH + m.gapV).coerceAtLeast(1)).coerceIn(0f, 1f)
            val newCellSide = min(m.cell, m.cellH)
            val newGrow = max(wide, tall)
            if (!centerOnlyAtNative && newGrow > 0.01f) {
                labelDecors.add(this)
            } else {
                labelDecors.remove(this)
            }
            if (resized &&
                lastAppliedW == w &&
                lastAppliedH == h &&
                lastAppliedCellSide == newCellSide
            ) {
                if (abs(label.grow - newGrow) > 0.005f || abs(label.tall - tall) > 0.005f) {
                    label.grow = newGrow
                    label.tall = tall
                    label.w = w
                    label.h = h
                }
                return
            }
            lastAppliedW = w
            lastAppliedH = h
            lastAppliedCellSide = newCellSide
            cellSide = newCellSide
            frame.layoutParams.width = w
            frame.layoutParams.height = h
            bg.layoutParams.width = w
            bg.layoutParams.height = h
            (bg.layoutParams as? FrameLayout.LayoutParams)?.gravity = 17

            val iw0 = if (iconW > 0) iconW else nativeW
            val ih0 = if (iconH > 0) iconH else nativeH
            // Center the icon in every non-1x1 tile and scale it with the
            // tile (uniform factor limited by the smaller axis ratio) via
            // a transform on mIcon. Layout-size growth alone does not
            // grow every tile's glyph (VivoQSIconViewImpl re-measures its
            // child at intrinsic size for some tiles), and the native
            // bind resets scaleType/matrix after our apply — the container
            // transform is the only scaling that survives all tiles.
            // Hardware layers are disabled on the whole tile->icon chain
            // while scaled so no ancestor rasterizes the glyph at native
            // size into a texture that then gets stretched.
            var iconScaleFactor = min(
                w.toFloat() / nativeFrameW.coerceAtLeast(1),
                h.toFloat() / nativeFrameH.coerceAtLeast(1),
            ).coerceIn(1f, 4f)
            if (iw0 > 0) iconScaleFactor = min(iconScaleFactor, w.toFloat() / iw0)
            if (ih0 > 0) iconScaleFactor = min(iconScaleFactor, h.toFloat() / ih0)
            iconScaleFactor = iconScaleFactor.coerceIn(1f, 4f)
            iconLp.width = iw0
            iconLp.height = ih0
            iconLp.gravity = 8388659
            iconLp.leftMargin = ((w - iw0) / 2f).roundToInt().coerceAtLeast(0)
            iconLp.topMargin = ((h - ih0) / 2f).roundToInt().coerceAtLeast(0)
            icon.scaleX = iconScaleFactor
            icon.scaleY = iconScaleFactor
            val chainLayer = if (iconScaleFactor > 1.01f) View.LAYER_TYPE_NONE else null
            tile.setLayerType(chainLayer ?: origTileLayerType, null)
            frame.setLayerType(chainLayer ?: origFrameLayerType, null)
            bg.setLayerType(chainLayer ?: origBgLayerType, null)
            icon.setLayerType(chainLayer ?: origIconLayerType, null)
            resolveIconImageView()
            iconImageView?.setLayerType(chainLayer ?: origIvLayerType, null)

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
            updateIconFrameClip(frame, w.toFloat(), h.toFloat(), radius)
            bg.invalidateOutline()
            label.grow = newGrow
            label.tall = tall
            label.w = w
            label.h = h
            if (newGrow > 0.01f) label.invalidateSelf()
            forceLayoutAll(tile, frame, bg, icon)
        }

        fun restore(keepLabelHidden: Boolean = false) {
            if (!keepLabelHidden && labelHidden) {
                labelHidden = false
                vivoLabel?.visibility = origLabelVis
            }
            labelDecors.remove(this)
            if (!resized) return
            val prevW = lastAppliedW
            val prevH = lastAppliedH
            resized = false
            lastAppliedW = -1
            lastAppliedH = -1
            lastAppliedCellSide = -1
            if (prevW <= 0 || frame.layoutParams.width == prevW) frame.layoutParams.width = frameW
            if (prevH <= 0 || frame.layoutParams.height == prevH) frame.layoutParams.height = frameH
            if (prevW <= 0 || bg.layoutParams.width == prevW) bg.layoutParams.width = bgW
            if (prevH <= 0 || bg.layoutParams.height == prevH) bg.layoutParams.height = bgH
            (bg.layoutParams as? FrameLayout.LayoutParams)?.gravity = bgGravity
            iconLp.width = iconW
            iconLp.height = iconH
            iconLp.gravity = iconGravity
            iconLp.leftMargin = iconMarginL
            iconLp.topMargin = iconMarginT
            icon.scaleX = 1f
            icon.scaleY = 1f
            icon.setLayerType(origIconLayerType, null)
            tile.setLayerType(origTileLayerType, null)
            frame.setLayerType(origFrameLayerType, null)
            bg.setLayerType(origBgLayerType, null)
            resolveIconImageView()
            iconImageView?.setLayerType(origIvLayerType, null)
            bg.outlineProvider = origOutline
            bg.clipToOutline = origClip
            val restoreW = frame.layoutParams.width.takeIf { it > 0 }?.toFloat() ?: nativeW.toFloat()
            val restoreH = frame.layoutParams.height.takeIf { it > 0 }?.toFloat() ?: nativeH.toFloat()
            val restoreR = if (abs(restoreW - nativeW) <= 2f && abs(restoreH - nativeH) <= 2f) {
                origFrameRadius
            } else {
                min(restoreW, restoreH) / 2f
            }
            updateIconFrameClip(frame, restoreW, restoreH, restoreR)
            bg.invalidateOutline()
            forceLayoutAll(tile, frame, bg, icon)
        }
    }

    private val marqueeFadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
    }
    private val marqueeFadeMatrix = Matrix()
    private val marqueeRightFadeGrad = LinearGradient(
        0f,
        0f,
        1f,
        0f,
        Color.BLACK,
        Color.TRANSPARENT,
        Shader.TileMode.CLAMP,
    )
    private val marqueeLeftFadeGrad = LinearGradient(
        0f,
        0f,
        1f,
        0f,
        Color.TRANSPARENT,
        Color.BLACK,
        Shader.TileMode.CLAMP,
    )

    private fun drawMarqueeLineShared(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        baselineY: Float,
        availW: Float,
        density: Float,
        nowMs: Long,
        marqueeStartMs: Long,
        allowScroll: Boolean,
    ): Boolean {
        val textW = paint.measureText(text)
        if (textW <= availW + 0.5f) {
            canvas.drawText(text, x, baselineY, paint)
            return false
        }

        val fadeW = min(availW * 0.14f, 12f * density)
        val fm = paint.fontMetrics
        val layerTop = baselineY + fm.top - 1f
        val layerBottom = baselineY + fm.bottom + 1f

        val offset: Float
        val gap = max(availW * 0.35f, 32f * density)
        val cycle = textW + gap
        if (allowScroll) {
            val speedPxPerSec = 30f * density
            val scrollMs = (cycle / speedPxPerSec * 1000f).toLong().coerceAtLeast(1000L)
            val totalMs = MARQUEE_PAUSE_MS + scrollMs
            val phase = (nowMs - marqueeStartMs).coerceAtLeast(0L) % totalMs
            offset = if (phase < MARQUEE_PAUSE_MS) 0f else ((phase - MARQUEE_PAUSE_MS) / 1000f) * speedPxPerSec
        } else {
            offset = 0f
        }

        val layerSave = canvas.saveLayer(x, layerTop, x + availW, layerBottom, null)
        canvas.clipRect(x, layerTop, x + availW, layerBottom)
        canvas.drawText(text, x - offset, baselineY, paint)
        if (allowScroll && offset > 0f) {
            val secondX = x - offset + cycle
            if (secondX < x + availW) {
                canvas.drawText(text, secondX, baselineY, paint)
            }
        }

        if (fadeW > 1f) {
            // Soft right-edge fade
            marqueeFadeMatrix.setScale(fadeW, 1f)
            marqueeFadeMatrix.postTranslate(x + availW - fadeW, 0f)
            marqueeRightFadeGrad.setLocalMatrix(marqueeFadeMatrix)
            marqueeFadePaint.shader = marqueeRightFadeGrad
            canvas.drawRect(x + availW - fadeW, layerTop, x + availW, layerBottom, marqueeFadePaint)

            // Soft left-edge fade smoothly slides in once marquee begins scrolling
            val leftFade = (offset / fadeW).coerceIn(0f, 1f)
            if (leftFade > 0.01f) {
                val leftStart = x - (1f - leftFade) * fadeW
                marqueeFadeMatrix.setScale(fadeW, 1f)
                marqueeFadeMatrix.postTranslate(leftStart, 0f)
                marqueeLeftFadeGrad.setLocalMatrix(marqueeFadeMatrix)
                marqueeFadePaint.shader = marqueeLeftFadeGrad
                canvas.drawRect(x, layerTop, x + leftFade * fadeW, layerBottom, marqueeFadePaint)
            }
        }
        canvas.restoreToCount(layerSave)
        return allowScroll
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

        override fun draw(canvas: Canvas) {
            drawWithAlpha(canvas, decor.tile.alpha, SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), allowScroll = false)
        }

        fun drawWithAlpha(
            canvas: Canvas,
            effectiveAlpha: Float,
            nowMs: Long,
            marqueeStartMs: Long,
            allowScroll: Boolean = true,
        ): Boolean {
            if (grow <= 0.01f || effectiveAlpha <= 0.005f) return false
            val stateObj = tileState(decor.tile) ?: return false
            val label = (stateField(stateObj, "label") as? CharSequence)?.toString()?.takeIf { it.isNotBlank() }
                ?: decor.tile.contentDescription?.toString()?.takeIf { it.isNotBlank() }
                ?: return false
            var st = (stateField(stateObj, "state") as? Int) ?: 1
            if (st != 2) {
                val activeFlag = runCatching {
                    findField(decor.tile.javaClass, "mTileState")?.getBoolean(decor.tile)
                }.getOrNull()
                if (activeFlag == true) st = 2
            }
            val rawSub = (stateField(stateObj, "secondaryLabel") as? CharSequence)?.toString()
                ?.takeIf { it.isNotBlank() }
            val sub = if (rawSub != null) {
                FsText.localizeSecondaryLabel(sanitizeSecondaryLabel(rawSub))
            } else {
                FsText.stateText(st)
            }
            if (!decor.tile.isShown || decor.tile.width <= 0) return false

            val side = decor.cellSide.toFloat()
            val color = if (st == 2) Color.BLACK else Color.WHITE
            val a = (grow * grow * 255f * effectiveAlpha).toInt().coerceIn(0, 255)
            if (a <= 0) return false

            titlePaint.color = color
            titlePaint.alpha = a
            subtitlePaint.color = color
            subtitlePaint.alpha = (a * if (st == 2) 0.7f else 0.64f).toInt()
            titlePaint.textSize = 0.185f * side
            subtitlePaint.textSize = 0.158f * side

            val x = lerp(0.9f * side, 0.24f * side, tall)
            val rightPad = 0.2f * side
            val availW = w - rightPad - x
            if (availW <= 0.3f * side) return false

            val density = decor.tile.resources.displayMetrics.density
            val gap = 0.03f * side
            val totalH = titlePaint.textSize + gap + subtitlePaint.textSize
            val yTop = lerp((h - totalH) / 2f, h - rightPad - totalH, tall)
            val titleBase = yTop + titlePaint.textSize * 0.92f
            val subTop = yTop + titlePaint.textSize + gap
            val subBase = subTop + subtitlePaint.textSize * 0.92f

            val titleMarquee = drawMarqueeLineShared(
                canvas = canvas,
                text = label,
                paint = titlePaint,
                x = x,
                baselineY = titleBase,
                availW = availW,
                density = density,
                nowMs = nowMs,
                marqueeStartMs = marqueeStartMs,
                allowScroll = allowScroll,
            )
            val subMarquee = drawMarqueeLineShared(
                canvas = canvas,
                text = sub,
                paint = subtitlePaint,
                x = x,
                baselineY = subBase,
                availW = availW,
                density = density,
                nowMs = nowMs,
                marqueeStartMs = marqueeStartMs,
                allowScroll = allowScroll,
            )
            return titleMarquee || subMarquee
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class IotLabelSpec(
        val alphaAnchor: View,
        val tipsView: View,
        val labelAlpha: Float,
        val titleText: String,
        val titleColor: Int,
        val titleSizePx: Float,
        val titleTypeface: Typeface?,
        val titleAlpha: Float,
        val subText: String?,
        val subColor: Int,
        val subSizePx: Float,
        val subTypeface: Typeface?,
        val subAlpha: Float,
    )

    @SuppressLint("ViewConstructor")
    private inner class LabelLayer(context: Context) : View(context) {
        private val tileMatrix = Matrix()
        private val layerMatrix = Matrix()
        private val inverse = Matrix()
        private val values = FloatArray(9)
        private val snapshotBuf = ArrayList<TileDecor>(8)
        private val iotTitlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private val iotSubPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        private var signature = 0L
        private var wasPanelVisible = false
        private var marqueeStartMs = 0L

        private fun activeIotSpec(): IotLabelSpec? {
            val iot = iotRef.get() ?: return null
            return iotDecors[iot]?.readLabelSpec()
        }

        private val preDraw = ViewTreeObserver.OnPreDrawListener {
            if (visibility != VISIBLE) return@OnPreDrawListener true
            if (labelDecors.isEmpty() && activeIotSpec() == null) {
                if (signature != 0L) {
                    signature = 0L
                    wasPanelVisible = false
                    invalidate()
                }
                return@OnPreDrawListener true
            }
            val sig = computeSignature()
            if (sig != signature) {
                signature = sig
                if (sig == 0L) wasPanelVisible = false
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
            wasPanelVisible = false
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

        private fun fillSnapshot() {
            snapshotBuf.clear()
            synchronized(labelDecors) {
                for (d in labelDecors) {
                    if (d.label.grow > 0.01f) snapshotBuf.add(d)
                }
            }
        }

        private fun computeSignature(): Long {
            val stopAt = parent as? View
            if (panelEffectiveAlpha(stopAt) <= 0.005f) return 0L
            fillSnapshot()
            val iotSpec = activeIotSpec()
            if (snapshotBuf.isEmpty() && iotSpec == null) return 0L
            toWindow(this, layerMatrix)
            var h = 17L
            for (i in 0 until snapshotBuf.size) {
                val d = snapshotBuf[i]
                val t = d.tile
                if (!t.isAttachedToWindow) continue
                val effAlpha = effectiveAlpha(t, stopAt)
                if (effAlpha <= 0.005f) continue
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
            if (iotSpec != null && iotSpec.tipsView.isAttachedToWindow) {
                val effAlpha = effectiveAlpha(iotSpec.alphaAnchor, stopAt) * iotSpec.labelAlpha
                if (effAlpha > 0.005f) {
                    toWindow(iotSpec.tipsView, tileMatrix)
                    tileMatrix.getValues(values)
                    for (f in values) h = h * 31L + (f * 100f).toLong()
                    h = h * 31L + iotSpec.tipsView.width
                    h = h * 31L + iotSpec.tipsView.height
                    h = h * 31L + (effAlpha * 255f).toLong()
                    h = h * 31L + iotSpec.titleText.hashCode()
                    h = h * 31L + iotSpec.titleColor
                    h = h * 31L + (iotSpec.titleSizePx * 10f).toLong()
                    h = h * 31L + (iotSpec.titleAlpha * 255f).toLong()
                    h = h * 31L + (iotSpec.subText?.hashCode() ?: 0)
                    h = h * 31L + iotSpec.subColor
                    h = h * 31L + (iotSpec.subSizePx * 10f).toLong()
                    h = h * 31L + (iotSpec.subAlpha * 255f).toLong()
                }
            }
            return h
        }

        private fun drawIotLabel(
            canvas: Canvas,
            spec: IotLabelSpec,
            effAlpha: Float,
            nowMs: Long,
            marqueeStartMs: Long,
            allowScroll: Boolean,
        ): Boolean {
            val tv = spec.tipsView
            val x = tv.paddingLeft.toFloat()
            val availW = (tv.width - tv.paddingLeft - tv.paddingRight).toFloat()
            val boxH = tv.height.toFloat()
            if (availW <= 4f || boxH <= 4f) return false

            val titleA = (Color.alpha(spec.titleColor) * effAlpha * spec.titleAlpha).roundToInt().coerceIn(0, 255)
            if (titleA <= 0) return false
            iotTitlePaint.color = spec.titleColor
            iotTitlePaint.alpha = titleA
            iotTitlePaint.textSize = spec.titleSizePx
            iotTitlePaint.typeface = spec.titleTypeface ?: Typeface.DEFAULT

            val density = tv.resources.displayMetrics.density
            val subText = spec.subText
            if (subText == null) {
                val fm = iotTitlePaint.fontMetrics
                val baseY = (boxH / 2f) - ((fm.ascent + fm.descent) / 2f)
                return drawMarqueeLineShared(
                    canvas = canvas,
                    text = spec.titleText,
                    paint = iotTitlePaint,
                    x = x,
                    baselineY = baseY,
                    availW = availW,
                    density = density,
                    nowMs = nowMs,
                    marqueeStartMs = marqueeStartMs,
                    allowScroll = allowScroll,
                )
            }

            val subA = (Color.alpha(spec.subColor) * effAlpha * spec.subAlpha).roundToInt().coerceIn(0, 255)
            iotSubPaint.color = spec.subColor
            iotSubPaint.alpha = subA
            iotSubPaint.textSize = spec.subSizePx
            iotSubPaint.typeface = spec.subTypeface ?: Typeface.DEFAULT

            val tfm = iotTitlePaint.fontMetrics
            val sfm = iotSubPaint.fontMetrics
            val titleH = tfm.descent - tfm.ascent
            val subH = sfm.descent - sfm.ascent
            val gap = 2f * density
            val totalH = titleH + gap + subH
            val topY = (boxH - totalH) / 2f
            val titleBase = topY - tfm.ascent
            val subBase = topY + titleH + gap - sfm.ascent

            val titleMarquee = drawMarqueeLineShared(
                canvas = canvas,
                text = spec.titleText,
                paint = iotTitlePaint,
                x = x,
                baselineY = titleBase,
                availW = availW,
                density = density,
                nowMs = nowMs,
                marqueeStartMs = marqueeStartMs,
                allowScroll = allowScroll,
            )
            val subMarquee = if (subA > 0) {
                drawMarqueeLineShared(
                    canvas = canvas,
                    text = subText,
                    paint = iotSubPaint,
                    x = x,
                    baselineY = subBase,
                    availW = availW,
                    density = density,
                    nowMs = nowMs,
                    marqueeStartMs = marqueeStartMs,
                    allowScroll = allowScroll,
                )
            } else {
                false
            }
            return titleMarquee || subMarquee
        }

        override fun onDraw(canvas: Canvas) {
            val iotSpec = activeIotSpec()
            if ((labelDecors.isEmpty() && iotSpec == null) || !isShown) {
                wasPanelVisible = false
                return
            }
            val stopAt = parent as? View
            val panelAlpha = panelEffectiveAlpha(stopAt)
            if (panelAlpha <= 0.005f) {
                wasPanelVisible = false
                return
            }
            fillSnapshot()
            if (snapshotBuf.isEmpty() && iotSpec == null) {
                wasPanelVisible = false
                return
            }
            val nowMs = SystemClock.uptimeMillis()
            if (!wasPanelVisible) {
                wasPanelVisible = true
                marqueeStartMs = nowMs
            }
            val allowScroll = !isEditorOpen()
            toWindow(this, layerMatrix)
            if (!layerMatrix.invert(inverse)) inverse.reset()
            val scroller = fixedRef.get()?.parent as? View
            val outerSave = canvas.save()
            if (scroller != null && scroller.width > 0 && scroller.height > 0) {
                scroller.getLocationInWindow(tmpLocA)
                getLocationInWindow(tmpLocB)
                val cl = (tmpLocA[0] - tmpLocB[0]).toFloat()
                val ct = (tmpLocA[1] - tmpLocB[1]).toFloat()
                canvas.clipRect(cl, ct, cl + scroller.width, ct + scroller.height)
            }
            var anyMarquee = false
            for (i in 0 until snapshotBuf.size) {
                val d = snapshotBuf[i]
                val t = d.tile
                val effAlpha = effectiveAlpha(t, stopAt)
                if (effAlpha <= 0.005f) continue
                toWindow(t, tileMatrix)
                tileMatrix.postConcat(inverse)
                val save = canvas.save()
                canvas.concat(tileMatrix)
                withoutNightMode(canvas) {
                    if (d.label.drawWithAlpha(canvas, effAlpha, nowMs, marqueeStartMs, allowScroll)) {
                        anyMarquee = true
                    }
                }
                canvas.restoreToCount(save)
            }
            if (iotSpec != null && iotSpec.tipsView.isAttachedToWindow) {
                val effAlpha = effectiveAlpha(iotSpec.alphaAnchor, stopAt) * iotSpec.labelAlpha
                if (effAlpha > 0.005f) {
                    toWindow(iotSpec.tipsView, tileMatrix)
                    tileMatrix.postConcat(inverse)
                    val save = canvas.save()
                    canvas.concat(tileMatrix)
                    withoutNightMode(canvas) {
                        if (drawIotLabel(canvas, iotSpec, effAlpha, nowMs, marqueeStartMs, allowScroll)) {
                            anyMarquee = true
                        }
                    }
                    canvas.restoreToCount(save)
                }
            }
            canvas.restoreToCount(outerSave)
            if (anyMarquee && !cleanedUp && visibility == VISIBLE && isAttachedToWindow && panelAlpha > 0.01f) {
                postInvalidateOnAnimation()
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
        private val clipTarget: View? = if (kind == FsKind.FOCUS) (iconFrame ?: bgView) else null
        private val origOutline: ViewOutlineProvider? = clipTarget?.outlineProvider
        private val origClip: Boolean = clipTarget?.clipToOutline ?: false
        private var outlineApplied = false
        private var currentOutlineRadius = 0f
        private var collected = false
        private var resized = false
        private var lastW = -1
        private var lastH = -1
        private var lastClipR = -1f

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
            if (isNative && !resized && !outlineApplied) return
            val targetR = if ((iconFrame != null || clipTarget != null) && kind != FsKind.SLIDER) {
                if (isNative) {
                    origClipRadius ?: (min(nativeW, nativeH) / 2f)
                } else {
                    clipRadius ?: origClipRadius ?: (min(w, h) / 2f)
                }
            } else {
                -1f
            }
            val lpStillMatches = collected && entries.all { e ->
                val lp = e.view.layoutParams ?: return@all true
                (!e.matchW || lp.width == w) && (!e.matchH || lp.height == h)
            }
            if (!isNative && resized && lpStillMatches && lastW == w && lastH == h && abs(lastClipR - targetR) < 0.25f) {
                return
            }
            if (!collected) {
                collected = true
                collect(root, 0)
            }
            val prevW = lastW
            val prevH = lastH
            resized = !isNative
            lastW = if (isNative) -1 else w
            lastH = if (isNative) -1 else h
            lastClipR = if (isNative) -1f else targetR
            for (e in entries) {
                val lp = e.view.layoutParams ?: continue
                if (e.matchW) {
                    if (!isNative) lp.width = w
                    else if (prevW <= 0 || lp.width == prevW) lp.width = e.w
                }
                if (e.matchH) {
                    if (!isNative) lp.height = h
                    else if (prevH <= 0 || lp.height == prevH) lp.height = e.h
                }
                e.view.forceLayout()
            }
            if (iconFrame != null && kind != FsKind.SLIDER && targetR >= 0f) {
                val cw = if (isNative) nativeW.toFloat() else w.toFloat()
                val ch = if (isNative) nativeH.toFloat() else h.toFloat()
                updateIconFrameClip(iconFrame, cw, ch, targetR)
            }
            if (clipTarget != null) {
                if (isNative) {
                    if (outlineApplied) {
                        outlineApplied = false
                        clipTarget.outlineProvider = origOutline
                        clipTarget.clipToOutline = origClip
                        clipTarget.invalidateOutline()
                    }
                } else if (targetR >= 0f) {
                    currentOutlineRadius = targetR
                    if (!outlineApplied) {
                        outlineApplied = true
                        clipTarget.outlineProvider = object : ViewOutlineProvider() {
                            override fun getOutline(view: View, outline: Outline) {
                                val r = currentOutlineRadius.coerceIn(0f, min(view.width, view.height) / 2f)
                                outline.setRoundRect(0, 0, view.width, view.height, r)
                            }
                        }
                        clipTarget.clipToOutline = true
                    }
                    clipTarget.invalidateOutline()
                }
            }
            root.forceLayout()
        }
    }

    private fun updateIconFrameClip(frame: View, w: Float, h: Float, radius: Float) {
        if (w <= 0f || h <= 0f) return
        val cls = frame.javaClass
        if (missingUpdateClipPath.contains(cls)) return
        val m = updateClipPathCache[cls] ?: run {
            val found = runCatching {
                cls.getMethod(
                    "updateClipPath",
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                )
            }.getOrNull()
            if (found != null) {
                updateClipPathCache[cls] = found
                found
            } else {
                missingUpdateClipPath.add(cls)
                return
            }
        }
        val clampedR = radius.coerceIn(0f, min(w, h) / 2f)
        runCatching {
            m.invoke(frame, w, h, clampedR)
            frame.invalidate()
        }
    }

    private fun readClipRadius(view: View): Float? {
        clipRadiusCache[view]?.let { return it }
        if (clipRadiusMisses.contains(view)) return null
        var resolved: Float? = null
        runCatching {
            val f = findField(view.javaClass, "mBgRadius")
            if (f != null) {
                val v = f.get(view)
                if (v is Number && v.toFloat() > 0f) resolved = v.toFloat()
            }
        }
        if (resolved == null) {
            runCatching {
                val params = findField(view.javaClass, "mParams")?.get(view) ?: return@runCatching
                val shape = findField(params.javaClass, "mQSTileBgShapeParams")?.get(params) ?: return@runCatching
                val r = findField(shape.javaClass, "mBgClipRadius")?.get(shape) as? Number
                if (r != null && r.toFloat() > 0f) resolved = r.toFloat()
            }
        }
        if (resolved != null) {
            clipRadiusCache[view] = resolved!!
        } else {
            clipRadiusMisses.add(view)
        }
        return resolved
    }

    private fun findSeekBarRadius(root: View): Float? {
        clipRadiusCache[root]?.let { return it }
        val cached = seekBarCache[root]?.get()
        val sb = cached ?: findDescendant(root, 0) {
            val n = it.javaClass.simpleName
            n.contains("SeekBar") || n.contains("Slider")
        }?.also { seekBarCache[root] = WeakReference(it) } ?: return null
        return runCatching {
            val v = findField(sb.javaClass, "mRadiusX")?.get(sb) as? Number
            v?.toFloat()?.takeIf { it > 0f }
        }.getOrNull()?.also { clipRadiusCache[root] = it }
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
            val loc = if (Looper.myLooper() == Looper.getMainLooper()) tmpLocA else IntArray(2)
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

    private inner class MediaDecor(private val item: Item) {
        private val root = item.view
        private val tree = TreeDecor(item.view, item.nativeW, item.nativeH, FsKind.MEDIA)
        private val nativeW = item.nativeW
        private val nativeH = item.nativeH
        private var overlay: FreestyleMediaView? = null
        private val playerView: View? by lazy {
            runCatching { findField(root.javaClass, "mCustomView")?.get(root) as? View }.getOrNull()
                ?: (findByIdName(root, "media_parent")?.parent as? View)
        }
        private val mediaClipMethod: Method? by lazy {
            val pv = playerView ?: return@lazy null
            runCatching {
                pv.javaClass.getMethod(
                    "updateClipPath",
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                    Float::class.javaPrimitiveType,
                )
            }.getOrNull()
        }
        private val contentViews: List<View> by lazy {
            // OriginOS 5 music tile uses top_parent/bottom_parent; older builds used rl_* names.
            // Missing the right views left the native player content visible under our overlay
            // (ghost title/art/controls) when the media tile was resized.
            listOf(
                "top_parent",
                "bottom_parent",
                "right_corner_container",
                "rl_top_parent",
                "rl_bottom_parent",
            ).mapNotNull { findByIdName(root, it) }.distinct()
        }
        private var cornerIcon: View? = null

        // Resolved lazily but not cached while missing: the fallback needs a
        // laid-out tile to locate the top-right icon, which a one-shot lazy
        // evaluated before first layout would miss forever.
        private fun resolveCornerIcon(): View? {
            cornerIcon?.let { return it }
            val found = findByIdName(root, "right_corner_container")
                ?: findDescendant(root, 0) { v ->
                    if (v !is android.widget.ImageView || root.width <= 0 || root.height <= 0) {
                        false
                    } else {
                        val loc = IntArray(2)
                        v.getLocationOnScreen(loc)
                        val rLoc = IntArray(2)
                        root.getLocationOnScreen(rLoc)
                        val cx = loc[0] - rLoc[0] + v.width / 2
                        val cy = loc[1] - rLoc[1] + v.height / 2
                        cx > root.width * 0.78f && cy < root.height * 0.32f
                    }
                }
            cornerIcon = found
            return found
        }

        private fun syncClipPath(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            // ControlCenterMediaPlayerView keeps its own clip path at the native 2x2 size;
            // without refreshing it the tile background is clipped to the old square when resized.
            val r = cornerRadius(item, w.toFloat(), h.toFloat())
            val pv = playerView
            runCatching { mediaClipMethod?.invoke(pv, w.toFloat(), h.toFloat(), r) }
            pv?.invalidate()
            root.invalidate()
        }

        fun apply(w: Int, h: Int, target: FsSize) {
            tree.apply(w, h)
            syncClipPath(w, h)
            // Native corner icons keep their fixed dp size when the tile grows;
            // scale them with the tile (geometric mean of the w/h ratios, so a
            // 4x2 tile does not stretch the icon only horizontally) growing
            // inward from the top-right corner.
            val iconScale = kotlin.math.sqrt(
                (w.toFloat() / nativeW.coerceAtLeast(1)) * (h.toFloat() / nativeH.coerceAtLeast(1)),
            ).coerceIn(1f, 2.2f)
            resolveCornerIcon()?.let { icon ->
                if (icon.width > 0) {
                    icon.pivotX = icon.width.toFloat()
                    icon.pivotY = 0f
                }
                icon.scaleX = iconScale
                icon.scaleY = iconScale
            }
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
            val ov = overlay ?: FreestyleMediaView(root.context, this@FreestyleControlCenterHook).also { created ->
                overlay = created
                mainHandler.post {
                    if (cleanedUp || overlay !== created) return@post
                    if (created.parent == null && host.isAttachedToWindow) {
                        runCatching {
                            host.addView(
                                created,
                                FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT),
                            )
                        }
                    }
                }
            }
            ov.sizeClass = target
            ov.metrics = m
            ov.alpha = frac
            ov.visibility = if (frac <= 0.001f) View.GONE else View.VISIBLE
            contentViews.forEach { it.alpha = 1f - frac }
            // The media-output corner button is not part of the faded native
            // content: the overlay has no equivalent, so keep it visible (and
            // scaled above) in enlarged tiles instead of fading it away. It
            // lives inside top_parent, whose alpha would multiply to 0, so
            // keep the parent opaque and fade only its other children
            // (album/title/author) instead.
            resolveCornerIcon()?.let { corner ->
                corner.alpha = 1f
                val parent = corner.parent as? ViewGroup
                if (parent != null && parent in contentViews) {
                    parent.alpha = 1f
                    for (i in 0 until parent.childCount) {
                        val child = parent.getChildAt(i)
                        if (child !== corner) child.alpha = 1f - frac
                    }
                }
                ov.cornerClickTarget = corner
                // Measure-independent: layoutParams width exists before the
                // first layout pass, measured width may still be 0 there.
                val cornerBaseW = corner.layoutParams?.width?.takeIf { it > 0 } ?: corner.width
                ov.cornerSizePx = cornerBaseW * iconScale
            }
        }

        fun restore(detachView: Boolean = true) {
            tree.apply(nativeW, nativeH)
            syncClipPath(nativeW, nativeH)
            resolveCornerIcon()?.let { icon ->
                icon.scaleX = 1f
                icon.scaleY = 1f
            }
            overlay?.visibility = View.GONE
            if (detachView) detachOverlay()
            contentViews.forEach { it.alpha = 1f }
            // Undo the per-child fade applied around the corner button.
            resolveCornerIcon()?.let { corner ->
                (corner.parent as? ViewGroup)?.let { parent ->
                    for (i in 0 until parent.childCount) {
                        parent.getChildAt(i).alpha = 1f
                    }
                }
            }
        }

        fun detachOverlay() {
            overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
            overlay = null
        }

        fun isOverlay(v: View): Boolean = overlay === v

        fun hasVisibleOverlay(): Boolean {
            val ov = overlay ?: return false
            return ov.parent != null && ov.visibility == View.VISIBLE && ov.alpha > 0.01f
        }

        fun performNativeClick(): Boolean = root.performClick()

        // Replay the overlay tap (overlay-local coordinates) into the native media
        // player view so its own touch handling decides — stock player expansion on
        // artwork taps, transport/seek handling elsewhere — identical to a tap on
        // the tile at native size where no overlay is present.
        fun dispatchNativeTap(downTime: Long, upTime: Long, x: Float, y: Float): Boolean {
            val pv = playerView ?: return false
            val pt = mapToPlayer(x, y) ?: return false
            val down = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, pt[0], pt[1], 0)
            val up = MotionEvent.obtain(downTime, upTime, MotionEvent.ACTION_UP, pt[0], pt[1], 0)
            val downHandled = pv.dispatchTouchEvent(down)
            val upHandled = pv.dispatchTouchEvent(up)
            down.recycle()
            up.recycle()
            return downHandled || upHandled
        }

        // Split down/up replay for the corner button: Vivo's long-press on
        // the media-output corner compares SCREEN coordinates (rawX/rawY)
        // against the corner container rect and needs real elapsed time
        // between DOWN and UP. Events are dispatched directly to the native
        // player view with raw=screen and local=view coordinates.
        fun dispatchNativeDown(downTime: Long, x: Float, y: Float): Boolean =
            dispatchCornerEvent(downTime, downTime, MotionEvent.ACTION_DOWN, x, y)

        fun dispatchNativeUp(downTime: Long, upTime: Long, x: Float, y: Float): Boolean =
            dispatchCornerEvent(downTime, upTime, MotionEvent.ACTION_UP, x, y)

        fun dispatchNativeCancel(downTime: Long, x: Float, y: Float): Boolean =
            dispatchCornerEvent(downTime, downTime, MotionEvent.ACTION_CANCEL, x, y)

        // The native corner hit-test (ControlCenterMediaPlayerView.
        // isLongClickRightCornerIndicator) uses the unscaled layout bounds of the
        // corner container, while we scale that view up visually for enlarged
        // tiles. Route corner presses to the unscaled container's center so
        // taps anywhere on the scaled icon reach the native button.
        private fun cornerTarget(): FloatArray? {
            val pv = playerView ?: return null
            val corner = resolveCornerIcon() ?: return null
            if (corner.width <= 0 || corner.height <= 0) return null
            val cLoc = IntArray(2)
            corner.getLocationOnScreen(cLoc)
            val pLoc = IntArray(2)
            pv.getLocationOnScreen(pLoc)
            val sx = cLoc[0] + corner.width / 2f
            val sy = cLoc[1] + corner.height / 2f
            val lx = sx - pLoc[0]
            val ly = sy - pLoc[1]
            if (lx < 0f || ly < 0f || lx >= pv.width || ly >= pv.height) return null
            return floatArrayOf(lx, ly, sx, sy)
        }

        private fun dispatchCornerEvent(
            downTime: Long,
            eventTime: Long,
            action: Int,
            x: Float,
            y: Float,
        ): Boolean {
            val pv = playerView ?: return false
            val pt = cornerTarget() ?: mapToPlayer(x, y) ?: return false
            val ev = MotionEvent.obtain(downTime, eventTime, action, pt[2], pt[3], 0)
            ev.offsetLocation(pt[0] - pt[2], pt[1] - pt[3])
            ev.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
            val handled = pv.dispatchTouchEvent(ev)
            ev.recycle()
            return handled
        }

        // Returns [localX, localY, screenX, screenY] in playerView coordinates.
        private fun mapToPlayer(x: Float, y: Float): FloatArray? {
            val pv = playerView ?: return null
            val ov = overlay ?: return null
            val oLoc = IntArray(2)
            ov.getLocationOnScreen(oLoc)
            val pLoc = IntArray(2)
            pv.getLocationOnScreen(pLoc)
            val dx = x + (oLoc[0] - pLoc[0]).toFloat()
            val dy = y + (oLoc[1] - pLoc[1]).toFloat()
            if (dx < 0f || dy < 0f || dx >= pv.width || dy >= pv.height) return null
            return floatArrayOf(dx, dy, (oLoc[0] + x).toFloat(), (oLoc[1] + y).toFloat())
        }
    }

    /**
     * Resizes and adapts Vivo's Connect Center (VivoQSIOTContainer -> layout_control -> ControlLayout)
     * across Freestyle sizes (1x1 icon pill, 2x1/2x2 compact pill, 3x1/4x1/4x2 full card) while
     * synchronizing Vivo's live glass material corner radius and restoring cleanly on disable/Hot Reload.
     */
    private inner class IotDecor(private val container: View) {
        private val origContainerW = container.layoutParams?.width ?: ViewGroup.LayoutParams.MATCH_PARENT
        private val origContainerH = container.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
        private val origContainerOutline: ViewOutlineProvider? = container.outlineProvider
        private val origContainerClip = container.clipToOutline

        private var cardRoot: View? = null
        private var origCardW = ViewGroup.LayoutParams.MATCH_PARENT
        private var origCardH = ViewGroup.LayoutParams.WRAP_CONTENT
        private var origCardOutline: ViewOutlineProvider? = null
        private var origCardClip = false
        private var origMaterialRadius = -1f

        private var controlLayout: View? = null
        private var origControlW = ViewGroup.LayoutParams.MATCH_PARENT
        private var origControlH = ViewGroup.LayoutParams.MATCH_PARENT

        private var innerRoot: View? = null
        private var origInnerW = ViewGroup.LayoutParams.MATCH_PARENT
        private var origInnerH = ViewGroup.LayoutParams.MATCH_PARENT

        private var stateView: View? = null
        private var origPadStart = 0
        private var origPadTop = 0
        private var origPadEnd = 0
        private var origPadBottom = 0

        private var iconIv: View? = null
        private var tipsView: View? = null
        private var titleTv: TextView? = null
        private var origTipsVis = View.VISIBLE
        private var origTipsMarginStart = 0
        private var origTipsMarginEnd = 0
        private var searchBox: View? = null
        private var origSearchVis = View.VISIBLE

        private var currentRadius = 0f
        private var outlineApplied = false
        private var cardOutlineApplied = false
        private var modified = false
        private var hiddenByFreestyle = false
        private var overlayLabelEnabled = false
        private var labelAlpha = 0f
        private var lastW = -1
        private var lastH = -1
        private var lastRadius = -1f

        private fun syncChildren() {
            val vg = container as? ViewGroup ?: return
            val first = if (vg.childCount > 0) vg.getChildAt(0) else null
            if (first !== cardRoot) {
                cardRoot = first
                cardOutlineApplied = false
                if (first != null) {
                    origCardW = first.layoutParams?.width ?: ViewGroup.LayoutParams.MATCH_PARENT
                    origCardH = first.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
                    origCardOutline = first.outlineProvider
                    origCardClip = first.clipToOutline
                    origMaterialRadius = readMaterialCornerRadius(first)
                }
                controlLayout = null
            }
            val cardVg = cardRoot as? ViewGroup
            val ctrl = if (cardVg != null && cardVg.childCount > 0) {
                findByIdName(cardVg, "control_layout") ?: cardVg.getChildAt(0)
            } else {
                null
            }
            if (ctrl !== controlLayout) {
                controlLayout = ctrl
                if (ctrl != null) {
                    origControlW = ctrl.layoutParams?.width ?: ViewGroup.LayoutParams.MATCH_PARENT
                    origControlH = ctrl.layoutParams?.height ?: ViewGroup.LayoutParams.MATCH_PARENT
                    stateView = findByIdName(ctrl, "control_state_view")
                    val firstInner = (ctrl as? ViewGroup)?.takeIf { it.childCount > 0 }?.getChildAt(0)
                    innerRoot = firstInner?.takeIf { it !== stateView && it is ViewGroup }
                    innerRoot?.let { ir ->
                        origInnerW = ir.layoutParams?.width ?: ViewGroup.LayoutParams.MATCH_PARENT
                        origInnerH = ir.layoutParams?.height ?: ViewGroup.LayoutParams.MATCH_PARENT
                    }
                    stateView?.let { sv ->
                        origPadStart = sv.paddingStart
                        origPadTop = sv.paddingTop
                        origPadEnd = sv.paddingEnd
                        origPadBottom = sv.paddingBottom
                    }
                    iconIv = stateView?.let { findByIdName(it, "control_connect_icon_iv") }
                    tipsView = stateView?.let { findByIdName(it, "control_tips_view") }
                    titleTv = tipsView?.let { findByIdName(it, "control_title") as? TextView }
                    tipsView?.let { tv ->
                        origTipsVis = tv.visibility
                        val mlp = tv.layoutParams as? ViewGroup.MarginLayoutParams
                        origTipsMarginStart = mlp?.marginStart ?: 0
                        origTipsMarginEnd = mlp?.marginEnd ?: 0
                    }
                    searchBox = stateView?.let { findByIdName(it, "control_search_icon_layout") }
                    searchBox?.let { origSearchVis = it.visibility }
                } else {
                    innerRoot = null
                    stateView = null
                    iconIv = null
                    tipsView = null
                    titleTv = null
                    searchBox = null
                }
            }
        }

        fun apply(w: Int, h: Int, target: FsSize?) {
            syncChildren()
            val card = cardRoot
            if (w <= 0 || h <= 0) {
                if (!hiddenByFreestyle && card != null) {
                    hiddenByFreestyle = true
                    modified = true
                    card.visibility = View.INVISIBLE
                }
                return
            }
            if (hiddenByFreestyle && card != null) {
                hiddenByFreestyle = false
                card.visibility = View.VISIBLE
            }
            val m = metrics ?: return
            val base = min(m.cell, m.cellH).toFloat()
            val radius = min(min(w, h) / 2f, base / 2f)
            val lpMatches = container.layoutParams?.let { it.width == w && it.height == h } != false &&
                card?.layoutParams?.let { it.width == w && it.height == h } != false &&
                controlLayout?.layoutParams?.let { it.width == w && it.height == h } != false &&
                innerRoot?.layoutParams?.let { it.width == w && it.height == h } != false
            if (modified && lpMatches && lastW == w && lastH == h && abs(lastRadius - radius) < 0.5f) {
                adaptInnerContent(w, m, target)
                // Inner content (padding/visibility/text state) may have changed even
                // at the same size; without a relayout it stayed stale until the
                // panel was collapsed and reopened.
                container.forceLayout()
                return
            }
            modified = true
            lastW = w
            lastH = h
            lastRadius = radius
            currentRadius = radius

            container.layoutParams?.let {
                it.width = w
                it.height = h
            }
            card?.layoutParams?.let {
                it.width = w
                it.height = h
            }
            controlLayout?.layoutParams?.let {
                it.width = w
                it.height = h
            }
            innerRoot?.layoutParams?.let {
                it.width = w
                it.height = h
            }

            if (!outlineApplied) {
                outlineApplied = true
                container.outlineProvider = object : ViewOutlineProvider() {
                    override fun getOutline(view: View, outline: Outline) {
                        val r = currentRadius.coerceIn(0f, min(view.width, view.height) / 2f)
                        outline.setRoundRect(0, 0, view.width, view.height, r)
                    }
                }
                container.clipToOutline = true
            }
            container.invalidateOutline()

            if (card != null) {
                if (!cardOutlineApplied) {
                    cardOutlineApplied = true
                    card.outlineProvider = object : ViewOutlineProvider() {
                        override fun getOutline(view: View, outline: Outline) {
                            val r = currentRadius.coerceIn(0f, min(view.width, view.height) / 2f)
                            outline.setRoundRect(0, 0, view.width, view.height, r)
                        }
                    }
                    card.clipToOutline = true
                }
                card.invalidateOutline()
                applyMaterialCornerRadius(card, radius)
            }

            adaptInnerContent(w, m, target)
            container.forceLayout()
            card?.forceLayout()
            controlLayout?.forceLayout()
            innerRoot?.forceLayout()
        }

        private fun adaptInnerContent(w: Int, m: Metrics, target: FsSize?) {
            val sv = stateView ?: return
            val d = container.resources.displayMetrics.density
            val isIconOnly = w <= m.cell + (m.gapH / 2)
            val isCompact = !isIconOnly && w < m.w(3) - (m.gapH / 2)
            val grown1 = ((w - m.cell).toFloat() / (m.w(2) - m.cell).coerceAtLeast(1)).coerceIn(0f, 1f)
            if (labelLayer == null && isActive() && !cleanedUp) {
                syncLabelLayer()
            }
            val useOverlay = labelLayer != null && !cleanedUp

            when {
                isIconOnly -> {
                    if (sv.paddingStart != 0 || sv.paddingEnd != 0) {
                        sv.setPaddingRelative(0, origPadTop, 0, origPadBottom)
                    }
                    tipsView?.let {
                        if (it.visibility != View.GONE) it.visibility = View.GONE
                        it.alpha = 0f
                    }
                    labelAlpha = 0f
                    overlayLabelEnabled = false
                    searchBox?.let {
                        if (it.visibility != View.GONE) it.visibility = View.GONE
                        it.alpha = 0f
                    }
                }
                isCompact -> {
                    val ps = (12f * d).roundToInt()
                    val pe = (10f * d).roundToInt()
                    if (sv.paddingStart != ps || sv.paddingEnd != pe) {
                        sv.setPaddingRelative(ps, origPadTop, pe, origPadBottom)
                    }
                    tipsView?.let { tv ->
                        if (tv.visibility != View.VISIBLE) tv.visibility = View.VISIBLE
                        tv.alpha = if (useOverlay) 0f else grown1
                        val mlp = tv.layoutParams as? ViewGroup.MarginLayoutParams
                        val ms = (8f * d).roundToInt()
                        val me = (6f * d).roundToInt()
                        if (mlp != null && (mlp.marginStart != ms || mlp.marginEnd != me)) {
                            mlp.marginStart = ms
                            mlp.marginEnd = me
                            tv.forceLayout()
                        }
                    }
                    labelAlpha = grown1
                    overlayLabelEnabled = useOverlay
                    searchBox?.let { sb ->
                        val hideSearch = target == FsSize.S2x1 || target == FsSize.S2x2 || w < m.w(3) - (m.gapH / 2)
                        if (hideSearch) {
                            if (sb.visibility != View.GONE) sb.visibility = View.GONE
                            sb.alpha = 0f
                        }
                    }
                }
                else -> {
                    if (sv.paddingStart != origPadStart || sv.paddingEnd != origPadEnd) {
                        sv.setPaddingRelative(origPadStart, origPadTop, origPadEnd, origPadBottom)
                    }
                    tipsView?.let { tv ->
                        if (tv.visibility != origTipsVis) tv.visibility = origTipsVis
                        tv.alpha = if (useOverlay) 0f else 1f
                        val mlp = tv.layoutParams as? ViewGroup.MarginLayoutParams
                        if (mlp != null && (mlp.marginStart != origTipsMarginStart || mlp.marginEnd != origTipsMarginEnd)) {
                            mlp.marginStart = origTipsMarginStart
                            mlp.marginEnd = origTipsMarginEnd
                            tv.forceLayout()
                        }
                    }
                    labelAlpha = if (origTipsVis == View.VISIBLE) 1f else 0f
                    overlayLabelEnabled = useOverlay
                    searchBox?.let { sb ->
                        if (sb.visibility != origSearchVis) sb.visibility = origSearchVis
                        sb.alpha = 1f
                    }
                }
            }
            // Native state text (e.g. the Wi-Fi-off hint) is swapped in-place by
            // Vivo while the panel stays open; without forcing a relayout of the
            // tips subtree (and invalidating it for the label layer's pre-draw
            // signature check) the resized card kept showing the previous
            // state's text/width until the panel was collapsed and reopened.
            sv.forceLayout()
            tipsView?.forceLayout()
            titleTv?.forceLayout()
            tipsView?.invalidate()
            labelLayer?.invalidate()
        }

        fun onLabelLayerReady() {
            if (!modified || hiddenByFreestyle || labelAlpha <= 0.005f || cleanedUp) return
            overlayLabelEnabled = true
            tipsView?.let { if (it.alpha != 0f) it.alpha = 0f }
        }

        fun readLabelSpec(): IotLabelSpec? {
            if (!modified || hiddenByFreestyle || !overlayLabelEnabled || labelAlpha <= 0.005f) return null
            val sv = stateView ?: return null
            if (sv.visibility != View.VISIBLE || !sv.isShown) return null
            val tvBox = tipsView ?: return null
            if (tvBox.visibility != View.VISIBLE || tvBox.width <= 0 || tvBox.height <= 0) return null
            val title = titleTv ?: (findByIdName(tvBox, "control_title") as? TextView)?.also { titleTv = it }
                ?: return null
            val titleText = title.text?.toString()?.trim()?.takeIf { it.isNotEmpty() } ?: return null
            var subTv: TextView? = null
            if (tvBox is ViewGroup) {
                for (i in 0 until tvBox.childCount) {
                    val child = tvBox.getChildAt(i)
                    if (child !== title &&
                        child is TextView &&
                        child.visibility == View.VISIBLE &&
                        child.alpha > 0.05f &&
                        !child.text.isNullOrBlank()
                    ) {
                        subTv = child
                        break
                    }
                }
            }
            return IotLabelSpec(
                alphaAnchor = sv,
                tipsView = tvBox,
                labelAlpha = labelAlpha,
                titleText = titleText,
                titleColor = title.currentTextColor,
                titleSizePx = title.textSize,
                titleTypeface = title.typeface,
                titleAlpha = title.alpha.coerceIn(0f, 1f),
                subText = subTv?.text?.toString()?.trim()?.takeIf { it.isNotEmpty() },
                subColor = subTv?.currentTextColor ?: Color.TRANSPARENT,
                subSizePx = subTv?.textSize ?: 0f,
                subTypeface = subTv?.typeface,
                subAlpha = subTv?.alpha?.coerceIn(0f, 1f) ?: 0f,
            )
        }

        fun postLayoutFix(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            val m = metrics ?: return
            val iv = iconIv ?: return
            val isIconOnly = w <= m.cell + (m.gapH / 2)
            val tx = if (isIconOnly && iv.width > 0) {
                (w - iv.width) / 2f - iv.left
            } else {
                0f
            }
            if (abs(iv.translationX - tx) > 0.2f) {
                iv.translationX = tx
            }
            if (!isIconOnly && overlayLabelEnabled && labelLayer != null && !cleanedUp) {
                tipsView?.let { if (it.alpha != 0f) it.alpha = 0f }
            }
        }

        fun restore() {
            if (!modified && !outlineApplied && !cardOutlineApplied) return
            modified = false
            hiddenByFreestyle = false
            overlayLabelEnabled = false
            labelAlpha = 0f
            lastW = -1
            lastH = -1
            lastRadius = -1f

            container.layoutParams?.let {
                it.width = origContainerW
                it.height = origContainerH
            }
            if (outlineApplied) {
                outlineApplied = false
                container.outlineProvider = origContainerOutline
                container.clipToOutline = origContainerClip
                container.invalidateOutline()
            }
            cardRoot?.let { card ->
                card.visibility = View.VISIBLE
                card.layoutParams?.let {
                    it.width = origCardW
                    it.height = origCardH
                }
                if (cardOutlineApplied) {
                    cardOutlineApplied = false
                    card.outlineProvider = origCardOutline
                    card.clipToOutline = origCardClip
                    card.invalidateOutline()
                }
                if (origMaterialRadius > 0f) {
                    applyMaterialCornerRadius(card, origMaterialRadius)
                }
                card.forceLayout()
            }
            controlLayout?.let { ctrl ->
                ctrl.layoutParams?.let {
                    it.width = origControlW
                    it.height = origControlH
                }
                ctrl.forceLayout()
            }
            innerRoot?.let { ir ->
                ir.layoutParams?.let {
                    it.width = origInnerW
                    it.height = origInnerH
                }
                ir.forceLayout()
            }
            stateView?.setPaddingRelative(origPadStart, origPadTop, origPadEnd, origPadBottom)
            iconIv?.translationX = 0f
            tipsView?.let { tv ->
                tv.visibility = origTipsVis
                tv.alpha = 1f
                (tv.layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                    it.marginStart = origTipsMarginStart
                    it.marginEnd = origTipsMarginEnd
                }
            }
            searchBox?.let { sb ->
                sb.visibility = origSearchVis
                sb.alpha = 1f
            }
            container.forceLayout()
        }

        private fun readMaterialCornerRadius(view: View): Float {
            return runCatching {
                val m = view.javaClass.methods.firstOrNull {
                    it.name == "getMaterialCornerRadius" && it.parameterCount == 0
                }
                (m?.invoke(view) as? Number)?.toFloat() ?: -1f
            }.getOrDefault(-1f)
        }

        private fun applyMaterialCornerRadius(view: View, radius: Float) {
            runCatching {
                val m = view.javaClass.methods.firstOrNull {
                    it.name == "setMaterialCornerRadius" &&
                        it.parameterCount == 1 &&
                        (it.parameterTypes[0] == Float::class.javaPrimitiveType || it.parameterTypes[0] == Float::class.javaObjectType)
                }
                m?.invoke(view, radius)
            }
        }
    }

    private fun restoreAll(detachViews: Boolean = true) {
        wasActive = false
        dragSpec = null
        dragViewRef.get()?.translationZ = 0f
        dragViewRef = WeakReference(null)
        tileDecors.values.toList().forEach { runCatching { it.restore() } }
        for ((v, td) in treeDecors) {
            val sz = nativeSizes[v]
            if (sz != null) runCatching { td.apply(sz[0], sz[1]) }
        }
        mediaDecors.values.toList().forEach { runCatching { it.restore(detachView = detachViews) } }
        iotDecors.values.toList().forEach { runCatching { it.restore() } }
        for (item in items()) {
            item.view.translationY = 0f
            item.view.translationX = 0f
            if (item.kind == FsKind.FOCUS) {
                findByIdName(item.view, "qs_focus_content_container")?.alpha = 1f
                findByIdName(item.view, "zen_mode_container")?.translationX = 0f
            }
        }
        iotRef.get()?.let { iot ->
            iot.translationY = 0f
            iot.translationX = 0f
            viewRows.remove(iot)
        }
        vivoSpringViews.clear()
        springRows.clear()
        springMaxKey = -1
        lastPropagatedSpringRaw = Float.NaN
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
            iotRef.get()?.let { iotDecors[it]?.onLabelLayerReady() }
        } else if (cur.visibility != View.VISIBLE) {
            cur.visibility = View.VISIBLE
            iotRef.get()?.let { iotDecors[it]?.onLabelLayerReady() }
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
        if (cur != null && cur.isAttachedToWindow && cur.parent === panel!!.parent) {
            if (cur.visibility != View.VISIBLE) cur.visibility = View.VISIBLE
            return
        }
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
        requestLayoutAll()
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
                                if (ed != null && !ed.isClosing && v != null && v === ed.rootView && ed.isAttachedToWindow) {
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

    internal fun editorClosing(view: FreestyleEditorView, save: Boolean) {
        if (editor === view && save) persist()
    }

    internal fun editorClosed(view: FreestyleEditorView) {
        if (editor === view) {
            editor = null
            editorAppear = 0f
            requestLayoutAll()
            labelLayer?.invalidate()
        }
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

    internal fun gridOrigin(target: View, out: FloatArray = FloatArray(2)): FloatArray? {
        val fixed = fixedRef.get() ?: return null
        val onMain = Looper.myLooper() == Looper.getMainLooper()
        val a = if (onMain) tmpLocA else IntArray(2)
        val b = if (onMain) tmpLocB else IntArray(2)
        fixed.getLocationInWindow(a)
        target.getLocationInWindow(b)
        out[0] = (a[0] - b[0] + fixed.paddingLeft).toFloat()
        out[1] = (a[1] - b[1] + fixed.paddingTop).toFloat()
        return out
    }

    internal fun fixedGrid(): ViewGroup? = fixedRef.get()
    internal fun customGrid(): ViewGroup? = customRef.get()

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
            // Match the real tile shape (rounded-square vs radio circle) instead of always
            // drawing a full-circle editor outline inside rounded-square tiles.
            FsKind.TILE -> {
                val r = tileDecors[item.view]?.effectiveRadius(w.roundToInt(), h.roundToInt())
                    ?: readClipRadius(item.view)
                    ?: (base * 0.36f)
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
        val v = items().firstOrNull { it.spec == spec }?.view
        dragViewRef = WeakReference(v)
        v?.translationZ = 8f
    }

    internal fun dragBy(dx: Float, dy: Float, base: RectF) {
        dragRect.set(base.left + dx, base.top + dy, base.right + dx, base.bottom + dy)
        val v = dragViewRef.get()
        val parent = v?.parent as? ViewGroup
        val fixed = fixedRef.get()
        if (v != null && parent != null && (parent === fixed || parent === customRef.get())) {
            val w = max(0, dragRect.width().roundToInt())
            val h = max(0, dragRect.height().roundToInt())
            val l = parent.paddingLeft + dragRect.left.roundToInt()
            val t = parent.paddingTop + dragRect.top.roundToInt()
            v.layout(l, t, l + w, t + h)
            editor?.let { ed ->
                ed.markPositionsDirty()
                ed.invalidate()
            }
        } else if (v != null && fixed != null && v === iotRef.get() && parent === fixed.parent) {
            val w = max(0, dragRect.width().roundToInt())
            val h = max(0, dragRect.height().roundToInt())
            val l = fixed.left + fixed.paddingLeft + dragRect.left.roundToInt()
            val t = fixed.top + fixed.paddingTop + dragRect.top.roundToInt()
            v.layout(l, t, l + w, t + h)
            editor?.let { ed ->
                ed.markPositionsDirty()
                ed.invalidate()
            }
        } else {
            requestLayoutAll()
        }
    }

    internal fun gridRect(spec: String): RectF? = currentRect(spec)?.let { RectF(it) }

    internal fun endDrag() {
        val spec = dragSpec ?: return
        val snap = HashMap<String, RectF>()
        for (k in targets.keys) currentRect(k)?.let { snap[k] = RectF(it) }
        dragSpec = null
        dragViewRef.get()?.translationZ = 0f
        dragViewRef = WeakReference(null)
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
            if (editTileList { it.remove(item.spec) }) {
                l.hidden.remove(item.spec)
                l.order.remove(item.spec)
                l.sizes.remove(item.spec)
                if (freestyleEnabled) persist()
            }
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
        val orderRef = if (isIosStyle) IOS_ORDER else DEFAULT_FIXED_ORDER
        val sorted = items().sortedWith(
            compareBy(
                {
                    when {
                        it.inFixed -> 0
                        it.kind == FsKind.IOT -> 1
                        else -> 2
                    }
                },
                { if (it.inFixed) orderRef.indexOf(it.spec).let { i -> if (i >= 0) i else 99 } else 0 },
            ),
        )
        if (sorted.isEmpty()) {
            layout = null
            clearPersistedLayout()
            return
        }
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

    private fun editTileList(change: (MutableList<String>) -> Unit): Boolean {
        val cr = appContext?.contentResolver ?: return false
        val current = tileList()
        if (current.isEmpty()) return false
        runCatching {
            tileWriteExecutor.execute {
                runCatching {
                    val fresh = tileList()
                    if (fresh.isNotEmpty()) {
                        change(fresh)
                        Settings.Secure.putString(cr, TILES_SETTING, fresh.joinToString(","))
                    }
                }
            }
        }
        return true
    }

    internal fun findByIdName(root: View, name: String): View? {
        val res = root.resources
        val rootPkg = root.context?.packageName
        val pkgs = arrayOf("com.vivo.systemuiplugin", rootPkg, "com.android.systemui")
        for (pkg in pkgs) {
            if (pkg.isNullOrEmpty()) continue
            val cacheKey = "$pkg:$name"
            val cachedId = resIdCache[cacheKey]
            val id = if (cachedId != null) {
                cachedId
            } else {
                val resolved = runCatching { res.getIdentifier(name, "id", pkg) }.getOrDefault(0)
                resIdCache[cacheKey] = resolved
                resolved
            }
            if (id != 0) {
                root.findViewById<View>(id)?.let { return it }
            }
        }
        return walkById(root, name, 0)
    }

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

    private fun findNoArgMethod(cls: Class<*>, name: String): Method? {
        val key = "${cls.name}#$name"
        methodCache[key]?.let { return it }
        if (missingMethods.contains(key)) return null
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            val m = runCatching { cur.getDeclaredMethod(name) }.getOrNull()
            if (m != null) {
                m.isAccessible = true
                methodCache[key] = m
                return m
            }
            cur = cur.superclass
        }
        missingMethods.add(key)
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

    internal fun floatField(obj: Any, name: String): Float? =
        runCatching { findField(obj.javaClass, name)?.getFloat(obj) }.getOrNull()

    internal fun boolField(obj: Any, name: String): Boolean? =
        runCatching { findField(obj.javaClass, name)?.getBoolean(obj) }.getOrNull()

    private fun callInt(obj: Any, name: String): Int {
        val m = findNoArgMethod(obj.javaClass, name) ?: return -1
        return runCatching { (m.invoke(obj) as? Int) ?: -1 }.getOrDefault(-1)
    }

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
        private const val MARQUEE_PAUSE_MS = 1200L
        private const val LOCAL_PREFS_NAME = "originhooks_freestyle_cc"
        private const val KEY_SAVED_LAYOUT = "layout_v1"
        private const val TILES_SETTING = "SUPER_QS_CENTER_DEFAULT_TILES"
        private const val STOCK_SETTING = "SUPER_QS_CENTER_STOCK_TILES"

        private const val TILE_LAYOUT = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSTileLayout"
        private const val FIX_LAYOUT = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSFixTileLayout"
        private const val CUSTOM_LAYOUT = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSCustomTileLayout"
        private const val SCROLL_CONTAINER = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSPanelScrollContainer"
        private const val PANEL = "com.vivo.systemuiplugin.systemui.vivoqscenter.VivoSuperQSPanel"
        private const val PANEL_ANIMATOR = "com.vivo.systemuiplugin.systemui.vivoqscenter.SuperQSPanelAnimator"
        private const val IOT_CONTAINER = "com.vivo.systemuiplugin.systemui.vivoqscenter.view.VivoQSIOTContainer"
        internal const val IOT_SPEC = "connect_center"
        private const val TILE_VIEW = "com.vivo.systemuiplugin.systemui.qs.VivoQSTileView"
        private const val TILE_VIEW_IMPL = "com.vivo.systemuiplugin.systemui.qs.tileimpl.VivoSuperQSTileViewImpl"
        private const val BLUETOOTH_TILE = "com.vivo.systemuiplugin.systemui.qs.tiles.VivoBluetoothTile"
        private const val FAKE_MUSIC_DETAIL = "com.vivo.systemuiplugin.systemui.qs.music.FakeMusicDetailLayout"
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
