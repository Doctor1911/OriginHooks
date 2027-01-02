package com.originhooks.app.xposed.handlers.freestyle

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Array as ReflectArray
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * OriginOS 7 (Android 17 / SystemUIPlugin v17+) Control Center adapter for
 * **iOS 26 Control Center Style** and **Freestyle Control Center**.
 *
 * OriginOS 7 replaced Vivo's legacy `VivoSuperQSPanel` / `VivoSuperQSFixTileLayout` /
 * `VivoSuperQSCustomTileLayout` hierarchy with a new MVVM + RecyclerView architecture
 * (`VivoSuperQSContainer`, `VivoSuperQSHeader`, `qs.tileimpl.os7.*`, `VivoEffectHelper`,
 * `ResizableContainerView`, `VivoQsMixMusicContainer`).
 *
 * This engine activates ONLY when `VivoSuperQSContainer` is present in `SystemUIPlugin`
 * (zero overhead on OriginOS 5 / 6) and cleanly supports live toggling & LSPosed Hot Reload.
 */
internal class Os7ControlCenterEngine(
    private val module: XposedInterface,
    private val host: FreestyleControlCenterHook,
    private val mainHandler: Handler,
) {
    @Volatile
    var detected: Boolean = false
        private set

    @Volatile
    private var cleanedUp: Boolean = false

    @Volatile
    private var freestyleEnabled: Boolean = false

    @Volatile
    private var isIosStyle: Boolean = false

    @Volatile
    private var lastQuickResizeMs: Long = 0L

    private var containerRef = WeakReference<ViewGroup>(null)
    private var dbControllerRef = WeakReference<Any>(null)
    private var musicContainerRef = WeakReference<ViewGroup>(null)

    @Volatile
    private var iosHeader: Os7IosHeaderView? = null

    private val hookedClasses = Collections.synchronizedSet(HashSet<String>())
    private val fieldCache = ConcurrentHashMap<String, Field>()
    private val missingFields = Collections.synchronizedSet(HashSet<String>())
    private val methodCache = ConcurrentHashMap<String, Method>()
    private val missingMethods = Collections.synchronizedSet(HashSet<String>())

    private val musicOverlays = WeakHashMap<ViewGroup, MusicOverlayState>()
    private val resizeBadges = WeakHashMap<View, ResizeBadgeState>()

    private class MusicOverlayState(
        val overlay: FreestyleMediaView,
        val hiddenChildren: MutableList<WeakReference<View>> = mutableListOf(),
    )

    private class ResizeBadgeState(
        val drawable: ResizeCornerDrawable,
        val overlayHost: WeakReference<View>,
        val clickHost: WeakReference<View>,
        val layoutListener: View.OnLayoutChangeListener,
    )

    fun updatePrefs(freestyle: Boolean, iosStyle: Boolean, notify: Boolean) {
        val prevFreestyle = freestyleEnabled
        val prevIos = isIosStyle
        freestyleEnabled = freestyle
        isIosStyle = iosStyle
        if (!notify || cleanedUp || !detected) return
        val apply = {
            if (!cleanedUp) {
                discoverLiveContainer()
                val container = containerRef.get()
                if (prevIos != iosStyle) {
                    applyIosTileLabels(container, hideLabels = iosStyle)
                    refreshAllEffectRadii(container)
                    syncIosHeader(container)
                }
                if (prevFreestyle != freestyle) {
                    refreshMusicResizeCapabilities(freestyle)
                    if (container != null) {
                        syncEditModeBadges(container, inEditMode = isContainerInEditMode(container))
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            apply()
        } else {
            mainHandler.post(apply)
        }
    }

    fun installPlugin(pluginClassLoader: ClassLoader): Boolean {
        val containerCls = runCatching {
            Class.forName(CLS_CONTAINER, false, pluginClassLoader)
        }.getOrNull() ?: return false

        detected = true
        cleanedUp = false

        var hooksInstalled = 0
        hooksInstalled += hookContainer(containerCls)
        hooksInstalled += hookDbController(pluginClassLoader)
        hooksInstalled += hookBaseTileView(pluginClassLoader)
        hooksInstalled += hookEffectHelper(pluginClassLoader)
        hooksInstalled += hookResizableAndMusic(pluginClassLoader)

        if (hooksInstalled > 0) {
            module.log(
                Log.INFO,
                TAG,
                "Installed OriginOS 7 Control Center hooks (hooks=$hooksInstalled, freestyle=$freestyleEnabled, ios26=$isIosStyle)",
            )
        }

        mainHandler.post {
            if (!cleanedUp) {
                discoverLiveContainer()
                val container = containerRef.get()
                if (container != null) {
                    if (isIosStyle) {
                        applyIosTileLabels(container, hideLabels = true)
                        refreshAllEffectRadii(container)
                        syncIosHeader(container)
                    }
                    if (freestyleEnabled) {
                        refreshMusicResizeCapabilities(true)
                        syncEditModeBadges(container, inEditMode = isContainerInEditMode(container))
                    }
                }
            }
        }
        return true
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        val teardown = {
            runCatching {
                iosHeader?.let { hdr ->
                    hdr.restore()
                    (hdr.parent as? ViewGroup)?.removeView(hdr)
                }
                iosHeader = null
            }
            runCatching { clearAllResizeBadges() }
            runCatching { refreshMusicResizeCapabilities(false) }
            runCatching { detachAllMusicOverlays() }
            val container = containerRef.get()
            if (container != null) {
                runCatching { applyIosTileLabels(container, hideLabels = false) }
                runCatching { refreshAllEffectRadii(container) }
            }
            containerRef = WeakReference(null)
            dbControllerRef = WeakReference(null)
            musicContainerRef = WeakReference(null)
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

    private fun markHooked(cls: Class<*>): Boolean {
        val key = "${cls.classLoader?.hashCode()}:${cls.name}"
        return hookedClasses.add(key)
    }

    private fun hookContainer(cls: Class<*>): Int {
        if (!markHooked(cls)) return 0
        var count = 0
        for (m in runCatching { cls.declaredMethods }.getOrNull().orEmpty()) {
            when (m.name) {
                "onAttachedToWindow" -> {
                    if (m.parameterCount != 0) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    (chain.thisObject as? ViewGroup)?.let { vg ->
                                        containerRef = WeakReference(vg)
                                        mainHandler.post {
                                            if (cleanedUp) return@post
                                            if (isIosStyle) {
                                                applyIosTileLabels(vg, hideLabels = true)
                                                refreshAllEffectRadii(vg)
                                            }
                                            syncIosHeader(vg)
                                            if (freestyleEnabled) {
                                                refreshMusicResizeCapabilities(true)
                                                syncEditModeBadges(vg, inEditMode = isContainerInEditMode(vg))
                                            }
                                        }
                                    }
                                }
                                res
                            }
                        count++
                    }
                }
                "onDetachedFromWindow" -> {
                    if (m.parameterCount != 0) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && chain.thisObject === containerRef.get()) {
                                    runCatching {
                                        iosHeader?.let { hdr ->
                                            hdr.restore()
                                            (hdr.parent as? ViewGroup)?.removeView(hdr)
                                        }
                                        iosHeader = null
                                    }
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
                "onEditModeChanged" -> {
                    if (m.parameterCount != 2 || m.parameterTypes[0] != Boolean::class.javaPrimitiveType) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    val vg = chain.thisObject as? ViewGroup
                                    val editing = (chain.args.getOrNull(0) as? Boolean) == true
                                    if (vg != null) {
                                        containerRef = WeakReference(vg)
                                        iosHeader?.onEditModeChanged(editing)
                                        mainHandler.post {
                                            if (cleanedUp) return@post
                                            syncIosHeader(vg)
                                            syncEditModeBadges(vg, inEditMode = editing)
                                            if (isIosStyle) {
                                                refreshAllEffectRadii(vg)
                                            }
                                        }
                                    }
                                }
                                res
                            }
                        count++
                    }
                }
                "onVisibilityChanged" -> {
                    if (m.parameterCount != 1 || m.parameterTypes[0] != Int::class.javaPrimitiveType) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    val vg = chain.thisObject as? ViewGroup
                                    if (vg != null) {
                                        containerRef = WeakReference(vg)
                                        if (isIosStyle) {
                                            syncIosHeader(vg)
                                        }
                                    }
                                }
                                res
                            }
                        count++
                    }
                }
                "onConfigurationChanged" -> {
                    if (m.parameterCount != 1) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    val vg = chain.thisObject as? ViewGroup
                                    if (vg != null) {
                                        containerRef = WeakReference(vg)
                                        mainHandler.post {
                                            if (cleanedUp) return@post
                                            syncIosHeader(vg)
                                            if (isIosStyle) refreshAllEffectRadii(vg)
                                        }
                                    }
                                }
                                res
                            }
                        count++
                    }
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked OS 7 VivoSuperQSContainer ($count methods)")
        }
        return count
    }

    private fun hookDbController(cl: ClassLoader): Int {
        val cls = runCatching { Class.forName(CLS_DB_CONTROLLER, false, cl) }.getOrNull() ?: return 0
        if (!markHooked(cls)) return 0
        var count = 0
        for (m in runCatching { cls.declaredMethods }.getOrNull().orEmpty()) {
            if (m.name != "enableDisplayTileLabel" || m.parameterCount != 0) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        chain.thisObject?.let { db ->
                            if (dbControllerRef.get() !== db) {
                                dbControllerRef = WeakReference(db)
                            }
                        }
                        if (!cleanedUp && isIosStyle) {
                            return@intercept false
                        }
                        chain.proceed()
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked OS 7 VivoQSCenterDBController.enableDisplayTileLabel")
        }
        return count
    }

    private fun hookBaseTileView(cl: ClassLoader): Int {
        val cls = runCatching { Class.forName(CLS_BASE_TILE, false, cl) }.getOrNull() ?: return 0
        if (!markHooked(cls)) return 0
        var count = 0
        for (m in runCatching { cls.declaredMethods }.getOrNull().orEmpty()) {
            when (m.name) {
                "setHasLabel", "showOrHideTextLabel" -> {
                    if (m.parameterCount != 1 || m.parameterTypes[0] != Boolean::class.javaPrimitiveType) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && isIosStyle) {
                                    return@intercept chain.proceed(arrayOf(false))
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
                "setEditMode" -> {
                    if (m.parameterCount != 1 || m.parameterTypes[0] != Boolean::class.javaPrimitiveType) continue
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    val tv = chain.thisObject as? View
                                    val editing = (chain.args.getOrNull(0) as? Boolean) == true
                                    if (tv != null) {
                                        tv.post {
                                            if (!cleanedUp) syncSingleTileResizeBadge(tv, editing)
                                        }
                                    }
                                }
                                res
                            }
                        count++
                    }
                }
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked OS 7 VivoBaseQSTileViewImpl ($count methods)")
        }
        return count
    }

    private fun hookEffectHelper(cl: ClassLoader): Int {
        val cls = runCatching { Class.forName(CLS_EFFECT_HELPER, false, cl) }.getOrNull() ?: return 0
        if (!markHooked(cls)) return 0
        var count = 0
        val floatT = Float::class.javaPrimitiveType
        for (m in runCatching { cls.declaredMethods }.getOrNull().orEmpty()) {
            if (m.name != "resizePath" || m.parameterCount != 6) continue
            if (m.parameterTypes.any { it != floatT }) continue
            runCatching {
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (!cleanedUp && isIosStyle) {
                            val helper = chain.thisObject
                            val view = helper?.let { findField(it.javaClass, "mView")?.get(it) as? View }
                            if (view != null) {
                                val left = chain.args[0] as Float
                                val top = chain.args[1] as Float
                                val right = chain.args[2] as Float
                                val bottom = chain.args[3] as Float
                                val w = right - left
                                val h = bottom - top
                                val overrideR = iosRadiusForEffectView(view, w, h)
                                if (overrideR != null) {
                                    return@intercept chain.proceed(
                                        arrayOf(left, top, right, bottom, overrideR, overrideR),
                                    )
                                }
                            }
                        }
                        chain.proceed()
                    }
                count++
            }
        }
        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked OS 7 VivoEffectHelper.resizePath for iOS 26 circles & pills")
        }
        return count
    }

    private fun hookResizableAndMusic(cl: ClassLoader): Int {
        var count = 0
        val resizableCls = runCatching { Class.forName(CLS_RESIZABLE, false, cl) }.getOrNull()
        val tileSizeEnumCls = runCatching { Class.forName(CLS_TILE_SIZE_ENUM, false, cl) }.getOrNull()
        if (resizableCls != null && tileSizeEnumCls != null && markHooked(resizableCls)) {
            for (m in runCatching { resizableCls.declaredMethods }.getOrNull().orEmpty()) {
                if (m.name != "setSupportSizes" || m.parameterCount != 1) continue
                if (!m.parameterTypes[0].isArray) continue
                runCatching {
                    m.isAccessible = true
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val self = chain.thisObject as? ViewGroup
                            if (!cleanedUp && freestyleEnabled && self != null && self.javaClass.name == CLS_MUSIC_CONTAINER) {
                                musicContainerRef = WeakReference(self)
                                val expanded = buildMusicSupportSizesArray(tileSizeEnumCls)
                                if (expanded != null) {
                                    return@intercept chain.proceed(arrayOf(expanded))
                                }
                            }
                            chain.proceed()
                        }
                    count++
                }
            }
        }

        val musicCls = runCatching { Class.forName(CLS_MUSIC_CONTAINER, false, cl) }.getOrNull()
        if (musicCls != null && markHooked(musicCls)) {
            for (m in runCatching { musicCls.declaredMethods }.getOrNull().orEmpty()) {
                if (m.name == "onAttachedToWindow" && m.parameterCount == 0) {
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    (chain.thisObject as? ViewGroup)?.let { mc ->
                                        musicContainerRef = WeakReference(mc)
                                        mc.post {
                                            if (!cleanedUp) syncMusicOverlay(mc, mc.width, mc.height)
                                        }
                                    }
                                }
                                res
                            }
                        count++
                    }
                } else if (m.name == "onDetachedFromWindow" && m.parameterCount == 0) {
                    runCatching {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                (chain.thisObject as? ViewGroup)?.let { mc ->
                                    runCatching { detachMusicOverlay(mc) }
                                }
                                chain.proceed()
                            }
                        count++
                    }
                }
            }
        }

        val customTileCls = runCatching { Class.forName(CLS_CUSTOM_TILE, false, cl) }.getOrNull()
        if (customTileCls != null && markHooked(customTileCls)) {
            for (m in runCatching { customTileCls.declaredMethods }.getOrNull().orEmpty()) {
                when (m.name) {
                    "onSizeChanged", "onResizeEnd" -> {
                        if (m.parameterCount != 3) continue
                        runCatching {
                            m.isAccessible = true
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (!cleanedUp) {
                                        val container = chain.args.getOrNull(0) as? ViewGroup
                                        val w = (chain.args.getOrNull(1) as? Int) ?: 0
                                        val h = (chain.args.getOrNull(2) as? Int) ?: 0
                                        if (container != null && container.javaClass.name == CLS_MUSIC_CONTAINER) {
                                            musicContainerRef = WeakReference(container)
                                            syncMusicOverlay(container, w, h)
                                        }
                                    }
                                    res
                                }
                            count++
                        }
                    }
                    "syncGear" -> {
                        if (m.parameterCount != 1) continue
                        runCatching {
                            m.isAccessible = true
                            module.hook(m)
                                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                                .intercept { chain ->
                                    val res = chain.proceed()
                                    if (!cleanedUp) {
                                        val customView = chain.thisObject?.let {
                                            findField(it.javaClass, "customView")?.get(it) as? ViewGroup
                                        }
                                        if (customView != null && customView.javaClass.name == CLS_MUSIC_CONTAINER) {
                                            musicContainerRef = WeakReference(customView)
                                            customView.post {
                                                if (!cleanedUp) syncMusicOverlay(customView, customView.width, customView.height)
                                            }
                                        }
                                    }
                                    res
                                }
                            count++
                        }
                    }
                }
            }
        }

        if (count > 0) {
            module.log(Log.INFO, TAG, "Hooked OS 7 ResizableContainerView / Music resize ($count methods)")
        }
        return count
    }

    private fun iosRadiusForEffectView(view: View, w: Float, h: Float): Float? {
        if (w <= 0f || h <= 0f) return null
        val halfMin = min(w, h) / 2f

        // Walk up 1..4 ancestors to classify the exact OS 7 tile type.
        var cur: View? = view
        var depth = 0
        while (cur != null && depth <= 4) {
            val simple = cur.javaClass.simpleName
            when (simple) {
                "VivoSuperQSHeader",
                "VivoSuperQSEditHeader",
                "VivoSuperQSConnectGroupTileViewImpl",
                "VivoSuperQSConnectEditTileViewImpl",
                "VivoQsMixMusicContainer",
                "VivoQSIOTContainer",
                "VivoSuperQSGroupItemTileViewImpl",
                -> return null

                "VivoQsBrightnessSlider",
                "VivoQsVolumeSlider",
                -> return min(halfMin, min(w, h) * 0.46f)

                "VivoSuperQSTileViewImpl",
                "VivoSuperQSFocusModeViewImpl",
                "VivoSuperQSVolumeGroupTileViewImpl",
                "VivoBaseQSTileViewImpl",
                -> {
                    // 1x1 square tile -> perfect circle (r = w/2); 1x2 horizontal pill -> stadium pill (r = h/2)
                    return halfMin
                }
            }
            cur = cur.parent as? View
            depth++
        }
        return null
    }

    private fun discoverLiveContainer() {
        if (containerRef.get()?.isAttachedToWindow == true) return
        val roots = runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val inst = wmgCls.getDeclaredMethod("getInstance").invoke(null) ?: return@runCatching emptyList<View>()
            val f = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            (f.get(inst) as? List<*>)?.filterIsInstance<View>().orEmpty()
        }.getOrDefault(emptyList())
        for (root in roots) {
            if (root is ViewGroup) walkDiscover(root)
        }
    }

    private fun walkDiscover(vg: ViewGroup) {
        when (vg.javaClass.name) {
            CLS_CONTAINER -> containerRef = WeakReference(vg)
            CLS_MUSIC_CONTAINER -> musicContainerRef = WeakReference(vg)
        }
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is ViewGroup) walkDiscover(c)
        }
    }

    private fun refreshAllEffectRadii(root: ViewGroup?) {
        if (root == null) return
        walkViews(root) { v ->
            if (v.javaClass.name == CLS_EFFECT_SIMPLE_VIEW ||
                v.javaClass.simpleName == "VivoQsBrightnessSlider" ||
                v.javaClass.simpleName == "VivoQsVolumeSlider"
            ) {
                runCatching {
                    findNoArgMethod(v.javaClass, "updateFilletClipPath")?.invoke(v)
                    v.invalidate()
                }
            }
        }
    }

    private fun applyIosTileLabels(root: ViewGroup?, hideLabels: Boolean) {
        val effectiveShow = if (hideLabels) {
            false
        } else {
            val db = dbControllerRef.get()
            if (db != null) {
                runCatching {
                    findField(db.javaClass, "mEnableDisplayTileLabel")?.getBoolean(db) ?: true
                }.getOrDefault(true)
            } else {
                true
            }
        }

        // Notify DBController callbacks if available so QSTileRecordInteractor & adapter recompute row height
        dbControllerRef.get()?.let { db ->
            runCatching {
                val cbList = findField(db.javaClass, "callBacksList")?.get(db) as? Iterable<*>
                cbList?.forEach { cb ->
                    if (cb != null) {
                        runCatching {
                            cb.javaClass.methods
                                .firstOrNull { it.name == "onTileLableChanged" && it.parameterCount == 1 }
                                ?.invoke(cb, effectiveShow)
                        }
                    }
                }
            }
        }

        if (root == null) return
        walkViews(root) { v ->
            if (isBaseTileView(v)) {
                runCatching {
                    v.javaClass.methods
                        .firstOrNull {
                            it.name == "setHasLabel" &&
                                it.parameterCount == 1 &&
                                it.parameterTypes[0] == Boolean::class.javaPrimitiveType
                        }
                        ?.invoke(v, effectiveShow)
                }
            }
        }
        root.requestLayout()
    }

    private fun refreshMusicResizeCapabilities(unlock: Boolean) {
        val mc = musicContainerRef.get() ?: return
        val cl = mc.javaClass.classLoader ?: return
        val enumCls = runCatching { Class.forName(CLS_TILE_SIZE_ENUM, false, cl) }.getOrNull() ?: return
        val arr = if (unlock) {
            buildMusicSupportSizesArray(enumCls)
        } else {
            buildSingleSizeArray(enumCls, "SIZE_2x2")
        } ?: return

        runCatching {
            val setSizes = mc.javaClass.methods.firstOrNull {
                it.name == "setSupportSizes" && it.parameterCount == 1 && it.parameterTypes[0].isArray
            }
            setSizes?.invoke(mc, arr)
        }

        if (!unlock) {
            detachMusicOverlay(mc)
        } else {
            syncMusicOverlay(mc, mc.width, mc.height)
        }
    }

    private fun buildMusicSupportSizesArray(enumCls: Class<*>): Any? {
        val s2x2 = enumConstant(enumCls, "SIZE_2x2") ?: return null
        val s1x4 = enumConstant(enumCls, "SIZE_1x4") ?: return null
        val s2x4 = enumConstant(enumCls, "SIZE_2x4") ?: return null
        val arr = ReflectArray.newInstance(enumCls, 3)
        ReflectArray.set(arr, 0, s2x2)
        ReflectArray.set(arr, 1, s1x4)
        ReflectArray.set(arr, 2, s2x4)
        return arr
    }

    private fun buildSingleSizeArray(enumCls: Class<*>, name: String): Any? {
        val item = enumConstant(enumCls, name) ?: return null
        val arr = ReflectArray.newInstance(enumCls, 1)
        ReflectArray.set(arr, 0, item)
        return arr
    }

    private fun enumConstant(enumCls: Class<*>, name: String): Any? = runCatching {
        findField(enumCls, name)?.get(null)
    }.getOrNull()

    private fun syncMusicOverlay(mc: ViewGroup, w: Int, h: Int) {
        if (cleanedUp || !freestyleEnabled) {
            detachMusicOverlay(mc)
            return
        }
        val gearName = runCatching {
            val gear = findNoArgMethod(mc.javaClass, "getCurrentGear")?.invoke(mc) ?: return@runCatching null
            val tileSize = findField(gear.javaClass, "tileSize")?.get(gear) ?: return@runCatching null
            tileSize.toString()
        }.getOrNull()

        val targetFsSize = when {
            gearName == "SIZE_1x4" -> FsSize.S4x1
            gearName == "SIZE_2x4" -> FsSize.S4x2
            gearName == "SIZE_2x2" -> null
            w > 0 && h > 0 && w > h * 2.2f -> FsSize.S4x1
            w > 0 && h > 0 && w > h * 1.35f -> FsSize.S4x2
            else -> null
        }

        if (targetFsSize == null) {
            detachMusicOverlay(mc)
            return
        }

        val state = musicOverlays.getOrPut(mc) {
            val ov = FreestyleMediaView(mc.context, host).apply {
                val radiusPx = 26f * mc.resources.displayMetrics.density
                background = GradientDrawable().apply {
                    setColor(0x401C1E24)
                    cornerRadius = radiusPx
                }
            }
            MusicOverlayState(ov)
        }
        state.overlay.sizeClass = targetFsSize
        val cellPx = if (w > 0) (w / 4.3f).toInt().coerceAtLeast(1) else 0
        if (cellPx > 0) {
            val gapPx = ((w - cellPx * 4) / 3).coerceAtLeast(0)
            state.overlay.metrics = FreestyleControlCenterHook.Metrics(cellPx, cellPx, gapPx, gapPx, 0)
        }

        // Hide stock 2x2 MixMusic child views cleanly (keep attached so plugin stays alive)
        for (i in 0 until mc.childCount) {
            val child = mc.getChildAt(i)
            if (child === state.overlay) continue
            // Keep Vivo's resize drag handle visible in Edit Mode!
            if (child.javaClass.simpleName.contains("DragHandle", ignoreCase = true)) continue
            if (child.visibility == View.VISIBLE) {
                child.visibility = View.INVISIBLE
                if (state.hiddenChildren.none { it.get() === child }) {
                    state.hiddenChildren.add(WeakReference(child))
                }
            }
        }

        if (state.overlay.parent !== mc) {
            val ov = state.overlay
            mc.post {
                if (cleanedUp || !freestyleEnabled || musicOverlays[mc]?.overlay !== ov) return@post
                if (!mc.isAttachedToWindow) return@post
                if (ov.parent !== mc) {
                    runCatching {
                        (ov.parent as? ViewGroup)?.removeView(ov)
                        mc.addView(
                            ov,
                            FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT,
                            ),
                        )
                    }
                }
                ov.visibility = View.VISIBLE
                ov.invalidate()
            }
        } else {
            state.overlay.visibility = View.VISIBLE
            state.overlay.invalidate()
        }
    }

    private fun detachMusicOverlay(mc: ViewGroup) {
        val state = musicOverlays.remove(mc) ?: return
        runCatching {
            (state.overlay.parent as? ViewGroup)?.removeView(state.overlay)
        }
        for (ref in state.hiddenChildren) {
            ref.get()?.let { child ->
                if (child.visibility == View.INVISIBLE) {
                    child.visibility = View.VISIBLE
                }
            }
        }
        state.hiddenChildren.clear()
    }

    private fun detachAllMusicOverlays() {
        for (mc in musicOverlays.keys.toList()) {
            detachMusicOverlay(mc)
        }
    }

    private fun syncEditModeBadges(container: ViewGroup, inEditMode: Boolean) {
        if (cleanedUp || !freestyleEnabled || !inEditMode) {
            clearAllResizeBadges()
            return
        }
        walkViews(container) { v ->
            if (isBaseTileView(v)) {
                syncSingleTileResizeBadge(v, inEditMode = true)
            }
        }
    }

    private fun syncSingleTileResizeBadge(tileView: View, inEditMode: Boolean) {
        if (cleanedUp || !freestyleEnabled || !inEditMode || !isResizableQuickTile(tileView)) {
            removeResizeBadge(tileView)
            return
        }
        val parentContainer = tileView.parent as? ViewGroup ?: return
        if (parentContainer.javaClass.name != CLS_GRID_ITEM_CONTAINER) return

        val overlayHost = runCatching {
            findNoArgMethod(tileView.javaClass, "getIconFrame")?.invoke(tileView) as? View
        }.getOrNull() ?: tileView

        val existing = resizeBadges[tileView]
        if (existing != null &&
            existing.overlayHost.get() === overlayHost &&
            existing.clickHost.get() === parentContainer
        ) {
            if (overlayHost.width > 0 && overlayHost.height > 0) {
                existing.drawable.setBounds(0, 0, overlayHost.width, overlayHost.height)
                existing.drawable.invalidateSelf()
            }
            return
        }
        if (existing != null) {
            removeResizeBadge(tileView)
        }

        val badge = ResizeCornerDrawable(tileView.resources.displayMetrics.density)
        if (overlayHost.width > 0 && overlayHost.height > 0) {
            badge.setBounds(0, 0, overlayHost.width, overlayHost.height)
        }
        val layoutListener = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            if (v.width > 0 && v.height > 0) {
                badge.setBounds(0, 0, v.width, v.height)
                badge.invalidateSelf()
            }
        }
        overlayHost.addOnLayoutChangeListener(layoutListener)
        overlayHost.overlay.add(badge)

        parentContainer.isClickable = true
        parentContainer.setOnClickListener {
            if (!cleanedUp && freestyleEnabled) {
                toggleQuickTileSize(tileView)
            }
        }
        resizeBadges[tileView] = ResizeBadgeState(
            drawable = badge,
            overlayHost = WeakReference(overlayHost),
            clickHost = WeakReference(parentContainer),
            layoutListener = layoutListener,
        )
    }

    private fun removeResizeBadge(tileView: View) {
        val state = resizeBadges.remove(tileView) ?: return
        state.overlayHost.get()?.let { host ->
            runCatching { host.removeOnLayoutChangeListener(state.layoutListener) }
            runCatching { host.overlay.remove(state.drawable) }
        }
        state.clickHost.get()?.let { hostView ->
            runCatching {
                hostView.setOnClickListener(null)
                hostView.isClickable = false
            }
        }
    }

    private fun clearAllResizeBadges() {
        for (tv in resizeBadges.keys.toList()) {
            removeResizeBadge(tv)
        }
    }

    private fun isBaseTileView(v: View): Boolean {
        var c: Class<*>? = v.javaClass
        while (c != null && c != View::class.java) {
            if (c.name == CLS_BASE_TILE) return true
            c = c.superclass
        }
        return false
    }

    private fun extractTileSpec(tileView: View): String? {
        val state = runCatching { findField(tileView.javaClass, "mQSTileState")?.get(tileView) }.getOrNull()
        val spec = state?.let { s ->
            runCatching { findField(s.javaClass, "spec")?.get(s) as? String }.getOrNull()
        }
        if (!spec.isNullOrEmpty()) return spec
        return tileView.tag as? String
    }

    private fun isResizableQuickTile(tileView: View): Boolean {
        if (tileView.javaClass.name != CLS_OS7_TILE_VIEW) return false
        val spec = extractTileSpec(tileView) ?: return false
        if (spec.isEmpty() || spec == "recycle_group" || FIXED_FLEX_SPECS.contains(spec)) return false
        return true
    }

    /**
     * Toggles a regular OS 7 tile between `1x1` (lower grid) and `2x1` pill (`SIZE_1x2` in upper flex)
     * using OriginOS 7's exact native `VivoQSContainerViewModel` + `QSTileRecordInteractor` pipeline.
     */
    private fun toggleQuickTileSize(tileView: View) {
        val now = SystemClock.uptimeMillis()
        if (now - lastQuickResizeMs < QUICK_RESIZE_DEBOUNCE_MS) return
        val container = containerRef.get() ?: return
        if (!isContainerInEditMode(container)) return
        val spec = extractTileSpec(tileView) ?: return
        if (spec.isEmpty() || spec == "recycle_group" || FIXED_FLEX_SPECS.contains(spec)) return

        lastQuickResizeMs = now
        runCatching {
            val vm = findNoArgMethod(container.javaClass, "getViewModel")?.invoke(container)
                ?: findField(container.javaClass, "viewModel")?.get(container)
                ?: return@runCatching
            val interactor = findField(vm.javaClass, "tileRecordInteractor")?.get(vm) ?: return@runCatching
            @Suppress("UNCHECKED_CAST")
            val gridSpecs = findField(interactor.javaClass, "_gridTileSpecs")?.get(interactor) as? MutableSet<String>
                ?: return@runCatching
            val cl = vm.javaClass.classLoader ?: return@runCatching
            val enumCls = Class.forName(CLS_TILE_SIZE_ENUM, false, cl)
            val size1x2 = enumConstant(enumCls, "SIZE_1x2") ?: return@runCatching

            val effRowSpan = vm.javaClass.methods.firstOrNull {
                it.name == "effectiveGridRowSpan" && it.parameterCount == 1
            } ?: return@runCatching
            val adjustRowSpan = vm.javaClass.methods.firstOrNull {
                it.name == "adjustGridRowSpan" && it.parameterCount == 4
            } ?: return@runCatching
            val addTile = vm.javaClass.methods.firstOrNull {
                it.name == "addTile" && it.parameterCount == 3
            } ?: return@runCatching
            val removeTile = vm.javaClass.methods.firstOrNull {
                it.name == "removeTile" && it.parameterCount == 2
            } ?: return@runCatching
            val removeFromGrid = interactor.javaClass.methods.firstOrNull {
                it.name == "removeGridTileFromLayoutConfig" && it.parameterCount == 1
            } ?: return@runCatching
            val insertToGrid = interactor.javaClass.methods.firstOrNull {
                it.name == "insertGridTileToLayoutConfig" && it.parameterCount == 2
            } ?: return@runCatching

            tileView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)

            if (gridSpecs.contains(spec)) {
                // Promote 1x1 (lower grid) -> 2x1 pill (upper flex)
                val oldRows = (effRowSpan.invoke(vm, gridSpecs.size) as? Int) ?: 1
                gridSpecs.remove(spec)
                val newSize = gridSpecs.size
                val newRows = (effRowSpan.invoke(vm, newSize) as? Int) ?: 0
                removeFromGrid.invoke(interactor, spec)
                adjustRowSpan.invoke(vm, oldRows, newRows, newSize, null)
                val placed = addTile.invoke(vm, spec, false, size1x2)
                if (placed == null) {
                    // Rollback safely if flex zone could not accept the widget
                    val rbOld = (effRowSpan.invoke(vm, gridSpecs.size) as? Int) ?: 0
                    gridSpecs.add(spec)
                    val rbSize = gridSpecs.size
                    val rbNew = (effRowSpan.invoke(vm, rbSize) as? Int) ?: 1
                    adjustRowSpan.invoke(vm, rbOld, rbNew, rbSize, null)
                    insertToGrid.invoke(interactor, -1, spec)
                }
            } else {
                // Demote 2x1 pill (upper flex) -> 1x1 (lower grid)
                removeTile.invoke(vm, spec, false)
                val oldRows = (effRowSpan.invoke(vm, gridSpecs.size) as? Int) ?: 0
                gridSpecs.add(spec)
                val newSize = gridSpecs.size
                val newRows = (effRowSpan.invoke(vm, newSize) as? Int) ?: 1
                adjustRowSpan.invoke(vm, oldRows, newRows, newSize, null)
                insertToGrid.invoke(interactor, -1, spec)
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "OS 7 quick-resize($spec) failed: ${err.message}")
        }
    }

    internal fun isContainerInEditMode(container: ViewGroup?): Boolean {
        if (container == null) return false
        return runCatching {
            (findNoArgMethod(container.javaClass, "inEditMode")?.invoke(container) as? Boolean) == true
        }.getOrDefault(false)
    }

    internal fun triggerContainerEditMode(container: ViewGroup) {
        runCatching {
            findNoArgMethod(container.javaClass, "enterEditMode")?.invoke(container)
        }.onFailure {
            val editBtn = host.findByIdName(container, "vivo_icon_edit")
            editBtn?.performClick()
        }
    }

    private fun syncIosHeader(container: ViewGroup?) {
        val want = isIosStyle && !cleanedUp && container != null &&
            container.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        val cur = iosHeader
        val hostParent = container?.parent as? ViewGroup
        if (!want || hostParent == null) {
            if (cur != null) {
                cur.restore()
                (cur.parent as? ViewGroup)?.removeView(cur)
                iosHeader = null
            }
            return
        }
        if (cur != null && cur.isAttachedToWindow && cur.parent === hostParent) {
            if (cur.visibility != View.VISIBLE) cur.visibility = View.VISIBLE
            return
        }
        if (cur != null) {
            cur.restore()
            (cur.parent as? ViewGroup)?.removeView(cur)
        }
        val hdr = Os7IosHeaderView(container.context, container, this, host)
        hostParent.addView(
            hdr,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )
        iosHeader = hdr
    }

    private fun walkViews(vg: ViewGroup, action: (View) -> Unit) {
        action(vg)
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is ViewGroup) {
                walkViews(c, action)
            } else {
                action(c)
            }
        }
    }

    internal fun findField(cls: Class<*>, name: String): Field? {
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

    internal fun findNoArgMethod(cls: Class<*>, name: String): Method? {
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

    /**
     * Subtle curved corner resize arc drawn via `ViewOverlay` on resizable OS 7 tiles in Edit Mode.
     */
    private class ResizeCornerDrawable(private val density: Float) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(215, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2.6f * density
            strokeCap = Paint.Cap.ROUND
        }
        private val arcRect = RectF()

        override fun draw(canvas: Canvas) {
            val b = bounds
            if (b.width() <= 0 || b.height() <= 0) return
            val inset = 5.5f * density
            val r = 10.5f * density
            val right = b.right - inset
            val bottom = b.bottom - inset
            arcRect.set(right - 2f * r, bottom - 2f * r, right, bottom)
            canvas.drawArc(arcRect, 14f, 62f, false, paint)
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * OriginOS 7 iOS 26 Control Center top header:
     * - Top-left `+` button (triggers native `VivoSuperQSContainer.enterEditMode()`)
     * - Top-right Power button (opens Global Actions Power Menu)
     * - Center active foreground services pill
     * - Synchronized status-bar vertical shift (`vivo_split_qs_status_icons_container`)
     * Automatically hides and restores stock views when entering Edit Mode or Landscape.
     */
    @SuppressLint("ViewConstructor")
    private class Os7IosHeaderView(
        context: Context,
        private val container: ViewGroup,
        private val os7: Os7ControlCenterEngine,
        private val host: FreestyleControlCenterHook,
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
        private val tmpLocA = IntArray(2)
        private val tmpLocB = IntArray(2)
        private var plusX = 0f
        private var gearX = 0f
        private var powerX = 0f
        private var topY = 0f
        private var pressed = 0
        private var pressT = 0f
        private var shown = 0f
        private var cachedSafeShift = STATUS_SHIFT_DP * density
        private var safeShiftValid = false
        private var lastText: String? = null
        private var triggeringServicesClick = false
        private var editModeActive = false

        private var vivoHeader: View? = null
        private var headerInner: View? = null
        private var rvContainer: View? = null
        private var rvFirst: View? = null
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

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            findViews()
            viewTreeObserver.addOnPreDrawListener(preDraw)
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            viewTreeObserver.removeOnPreDrawListener(preDraw)
            restore()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            safeShiftValid = false
        }

        fun onEditModeChanged(editing: Boolean) {
            editModeActive = editing
            if (editing) {
                restoreVisuals()
                if (shown > 0f) {
                    shown = 0f
                    invalidate()
                }
            }
        }

        private fun findViews() {
            vivoHeader = host.findByIdName(container, "super_qs_header")
                ?: host.findByIdName(container, "qs_header")
            headerInner = host.findByIdName(container, "qs_header_inner")
            rvContainer = host.findByIdName(container, "rv_container")
            rvFirst = host.findByIdName(container, "rv_first")

            val searchRoot = (container.parent as? ViewGroup) ?: container
            val topRoot = container.rootView
            services = host.findByIdName(searchRoot, "split_qs_privacy_and_service")
                ?: topRoot?.let { host.findByIdName(it, "split_qs_privacy_and_service") }
            servicesText = (host.findByIdName(searchRoot, "front_service_text")
                ?: topRoot?.let { host.findByIdName(it, "front_service_text") }) as? TextView
            servicesIcon = (host.findByIdName(searchRoot, "front_service_image")
                ?: topRoot?.let { host.findByIdName(it, "front_service_image") }) as? ImageView
            statusContainer = host.findByIdName(searchRoot, "vivo_split_qs_status_icons_container")
                ?: topRoot?.let { host.findByIdName(it, "vivo_split_qs_status_icons_container") }
            statusRow = host.findByIdName(searchRoot, "first_line_qs_status_icon")
                ?: topRoot?.let { host.findByIdName(it, "first_line_qs_status_icon") }
            safeShiftValid = false
        }

        private fun computeContainerAlpha(): Float {
            if (!container.isAttachedToWindow || !container.isShown) return 0f
            val target = rvContainer ?: container
            var a = 1f
            var cur: View? = target
            val stopAt = parent as? View
            while (cur != null) {
                if (cur.visibility != VISIBLE) return 0f
                a *= cur.alpha
                if (a <= 0.004f) return 0f
                if (cur === stopAt) break
                cur = cur.parent as? View
            }
            val screenW = resources.displayMetrics.widthPixels
            if (screenW > 0 && target.width > 0) {
                target.getLocationInWindow(tmpLocA)
                if (tmpLocA[0] + target.width <= 0 || tmpLocA[0] >= screenW) return 0f
            }
            return a.coerceIn(0f, 1f)
        }

        private fun enforce() {
            if (visibility != VISIBLE) return
            if (editModeActive || os7.isContainerInEditMode(container) ||
                resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
            ) {
                restoreVisuals()
                if (shown > 0.004f) {
                    shown = 0f
                    invalidate()
                }
                return
            }
            if (headerInner == null || statusContainer == null) {
                findViews()
            }

            val sc = statusContainer
            val splitParent = sc?.parent
            val splitRatio = splitParent?.let { host.floatField(it, "mRatio") }?.coerceIn(0f, 1f)
            val inNotifShade = splitParent != null &&
                host.boolField(splitParent, "mShowNsStatusBar") == true &&
                host.boolField(splitParent, "mShowQsStatusBar") == false

            val panelAlpha = computeContainerAlpha()
            val statusAlpha = statusRow?.let { if (!it.isShown) 0f else it.alpha }
                ?: vivoHeader?.alpha
                ?: 1f
            val baseAlpha = (statusAlpha * panelAlpha).coerceIn(0f, 1f)

            val shiftProgress = when {
                inNotifShade -> 0f
                splitRatio != null -> if (splitRatio < 0.999f) splitRatio else panelAlpha
                else -> baseAlpha
            }
            val headerVisibleAlpha = when {
                inNotifShade -> 0f
                splitRatio != null -> min(panelAlpha, splitRatio)
                else -> baseAlpha
            }

            if (shiftProgress <= 0.005f && headerVisibleAlpha <= 0.005f && shown <= 0.005f) {
                if (translationY != 0f) translationY = 0f
                if (sc != null && sc.translationY != 0f) sc.translationY = 0f
                return
            }

            headerInner?.let { h ->
                if (h.alpha != 0f) h.alpha = 0f
                if (h.translationX != HIDDEN_TOUCH_SHIFT_PX) h.translationX = HIDDEN_TOUCH_SHIFT_PX
            }
            services?.let { s ->
                if (s.alpha != 0f) s.alpha = 0f
                if (!triggeringServicesClick && s.translationX != HIDDEN_TOUCH_SHIFT_PX) {
                    s.translationX = HIDDEN_TOUCH_SHIFT_PX
                }
            }

            val springY = (vivoHeader?.translationY ?: 0f) * HEADER_SPRING
            if (abs(translationY - springY) > 0.1f) {
                translationY = springY
            }

            if (sc != null) {
                if (!safeShiftValid && abs(springY) < 1f && shiftProgress > 0.95f && panelAlpha > 0.95f) {
                    val desiredShift = STATUS_SHIFT_DP * density
                    val gridAnchor = rvFirst?.takeIf { it.height > 0 } ?: rvContainer
                    val anchor = statusRow?.takeIf { it.height > 0 } ?: sc
                    cachedSafeShift = if (gridAnchor != null && anchor.height > 0) {
                        anchor.getLocationInWindow(tmpLocA)
                        gridAnchor.getLocationInWindow(tmpLocB)
                        val baseBottom = tmpLocA[1] - sc.translationY + anchor.height
                        val maxShift = (tmpLocB[1] - baseBottom - 8f * density).coerceAtLeast(0f)
                        desiredShift.coerceAtMost(maxShift)
                    } else {
                        desiredShift
                    }
                    safeShiftValid = true
                }
                val targetTy = cachedSafeShift * shiftProgress + springY * shiftProgress
                if (abs(sc.translationY - targetTy) > 0.25f) {
                    sc.translationY = targetTy
                }
            }

            if (abs(headerVisibleAlpha - shown) > 0.004f) {
                shown = headerVisibleAlpha
                invalidate()
            } else {
                val curText = servicesText?.text?.toString()
                if (curText != lastText) invalidate()
            }
        }

        fun restoreVisuals() {
            headerInner?.let { h ->
                h.alpha = 1f
                h.translationX = 0f
            }
            services?.let { s ->
                s.alpha = 1f
                s.translationX = 0f
            }
            statusContainer?.translationY = 0f
        }

        fun restore() {
            restoreVisuals()
            vivoHeader = null
            headerInner = null
            rvContainer = null
            rvFirst = null
            services = null
            servicesText = null
            servicesIcon = null
            statusContainer = null
            statusRow = null
            safeShiftValid = false
        }

        override fun onDraw(canvas: Canvas) {
            if (shown <= 0.01f || width <= 0 || height <= 0) return
            var leftX = 32f * density
            var rightX = width - 32f * density
            val grid = rvFirst?.takeIf { it.width > 0 }
            if (grid != null) {
                grid.getLocationInWindow(tmpLocA)
                getLocationInWindow(tmpLocB)
                val gx = (tmpLocA[0] - tmpLocB[0]).toFloat()
                val pad = 12f * density
                leftX = (gx + grid.paddingLeft + pad).coerceIn(20f * density, width * 0.4f)
                rightX = (gx + grid.width - grid.paddingRight - pad).coerceIn(width * 0.6f, width - 20f * density)
            }

            val btnR = 15f * density
            val inset = 0.6f * btnR
            plusX = leftX + inset
            gearX = plusX + btnR * 3.4f
            powerX = rightX - inset
            topY = 40f * density

            val alphaInt = (shown * 255f).toInt().coerceIn(0, 255)
            drawHeaderButton(canvas, btnId = 1, cx = plusX, glyph = "add", btnR = btnR, alphaInt = alphaInt)
            drawHeaderButton(canvas, btnId = 4, cx = gearX, glyph = "settings", btnR = btnR, alphaInt = alphaInt)
            drawHeaderButton(canvas, btnId = 2, cx = powerX, glyph = "power_settings_new", btnR = btnR, alphaInt = alphaInt)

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
            if (shown < 0.5f || editModeActive) return false
            val x = event.x
            val y = event.y
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val slop = 26f * density
                    pressed = when {
                        hypot((x - plusX).toDouble(), (y - topY).toDouble()) < slop -> 1
                        hypot((x - gearX).toDouble(), (y - topY).toDouble()) < slop -> 4
                        hypot((x - powerX).toDouble(), (y - topY).toDouble()) < slop -> 2
                        !pillRect.isEmpty && pillRect.contains(x, y) -> 3
                        else -> 0
                    }
                    if (pressed == 0) return false
                    invalidate()
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (pressed != 0) {
                        val slop = 32f * density
                        val inside = when (pressed) {
                            1 -> hypot((x - plusX).toDouble(), (y - topY).toDouble()) < slop
                            4 -> hypot((x - gearX).toDouble(), (y - topY).toDouble()) < slop
                            2 -> hypot((x - powerX).toDouble(), (y - topY).toDouble()) < slop
                            3 -> !pillRect.isEmpty && pillRect.contains(x, y)
                            else -> false
                        }
                        if (!inside) {
                            pressed = 0
                            invalidate()
                        }
                    }
                    return pressed != 0
                }
                MotionEvent.ACTION_UP -> {
                    val fired = pressed
                    pressed = 0
                    invalidate()
                    if (fired != 0) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    when (fired) {
                        1 -> os7.triggerContainerEditMode(container)
                        4 -> host.openSystemSettings(context)
                        2 -> showPowerMenu()
                        3 -> runCatching {
                            services?.let { s ->
                                triggeringServicesClick = true
                                s.translationX = 0f
                                try {
                                    s.performClick()
                                } finally {
                                    triggeringServicesClick = false
                                    s.post {
                                        if (s.alpha == 0f) s.translationX = HIDDEN_TOUCH_SHIFT_PX
                                    }
                                }
                            }
                        }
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

        private fun drawHeaderButton(
            canvas: Canvas,
            btnId: Int,
            cx: Float,
            glyph: String,
            btnR: Float,
            alphaInt: Int,
        ) {
            val pT = if (pressed == btnId) pressT else 0f
            if (pT > 0.01f) {
                fillPaint.color = Color.argb((50f * pT * shown).toInt().coerceIn(0, 255), 255, 255, 255)
                canvas.drawCircle(cx, topY, 1.25f * btnR, fillPaint)
            }
            val color = (alphaInt shl 24) or 0x00FFFFFF
            FsVectorGlyphs.draw(canvas, glyph, cx, topY, 21f * density * (1f - pT * 0.1f), color)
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
    }

    companion object {
        private const val TAG = "OriginHooks/FreestyleCC"

        private const val CLS_CONTAINER = "com.vivo.systemuiplugin.systemui.vivoqscenter.mvvm.VivoSuperQSContainer"
        private const val CLS_DB_CONTROLLER = "com.vivo.systemuiplugin.systemui.vivoqscenter.settings.VivoQSCenterDBController"
        private const val CLS_BASE_TILE = "com.vivo.systemuiplugin.systemui.qs.tileimpl.os7.VivoBaseQSTileViewImpl"
        private const val CLS_OS7_TILE_VIEW = "com.vivo.systemuiplugin.systemui.qs.tileimpl.os7.VivoSuperQSTileViewImpl"
        private const val CLS_CUSTOM_TILE = "com.vivo.systemuiplugin.systemui.qs.tileimpl.os7.VivoSuperQSTileCustomViewImpl"
        private const val CLS_EFFECT_HELPER = "com.vivo.systemuiplugin.systemui.qs.utils.VivoEffectHelper"
        private const val CLS_EFFECT_SIMPLE_VIEW = "com.vivo.systemuiplugin.systemui.qs.ui.VivoEffectSimpleView"
        private const val CLS_RESIZABLE = "com.vivo.systemuiplugin.systemui.vivoqscenter.view.ResizableContainerView"
        private const val CLS_MUSIC_CONTAINER = "com.vivo.systemuiplugin.systemui.vivoqscenter.view.VivoQsMixMusicContainer"
        private const val CLS_TILE_SIZE_ENUM = "com.vivo.systemuiplugin.systemui.vivoqscenter.mvvm.model.TileSizeEnum"
        private const val CLS_GRID_ITEM_CONTAINER = "com.vivo.systemuiplugin.systemui.vivoqscenter.mvvm.view.GridItemContainer"

        private const val QUICK_RESIZE_DEBOUNCE_MS = 400L
        private const val STATUS_SHIFT_DP = 55f
        private const val HEADER_SPRING = 0.5f
        private const val HIDDEN_TOUCH_SHIFT_PX = -10000f

        private val FIXED_FLEX_SPECS = setOf(
            "connect_group",
            "music",
            "volume_seek_bar",
            "light_seek_bar",
            "focus_mode",
            "dnd",
            "zen_mode",
            "volume_group",
            "silent_mode",
            "iot",
            "recycle_group",
        )
    }
}
