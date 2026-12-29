package com.originhooks.app.xposed.handlers.launcher

import android.app.Activity
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.max

/**
 * Scales home screen & dock launcher icons from 70% to 150% in real time,
 * disabling ancestor clipping and preserving Launcher's own scale animations.
 *
 * Hot-Reload-safe: actively discovers already-attached icons via `ActivityThread`
 * on install, resume, and preference updates, and restores original scale cleanly.
 */
class LauncherIconSizeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var scalePercent: Int = HookPreferences.LAUNCHER_ICON_SIZE_DEFAULT
    @Volatile private var labelSizePercent: Int = HookPreferences.LAUNCHER_ICON_LABEL_SIZE_DEFAULT
    @Volatile private var cleanedUp: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val iconViews = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    private val folderLabelViews = Collections.synchronizedMap(WeakHashMap<TextView, Boolean>())
    private val cachedMult = Collections.synchronizedMap(WeakHashMap<View, Float>())
    private val baseScaleX = Collections.synchronizedMap(WeakHashMap<View, Float>())
    private val baseScaleY = Collections.synchronizedMap(WeakHashMap<View, Float>())
    private val baseTextSizes = Collections.synchronizedMap(WeakHashMap<TextView, Float>())
    private val basePadH = Collections.synchronizedMap(WeakHashMap<TextView, Pair<Int, Int>>())
    private val savedClipStates = Collections.synchronizedMap(WeakHashMap<View, BooleanArray>())
    private val internalScale = ThreadLocal<Boolean>()
    private val internalLabelEdit = ThreadLocal<Boolean>()
    @Volatile private var canonicalWorkspaceLabelPx: Float = 0f
    @Volatile private var canonicalFolderLabelPx: Float = 0f

    fun install() {
        cleanedUp = false
        refreshPrefs()
        var hookCount = 0

        runCatching {
            val m = View::class.java.getDeclaredMethod("onAttachedToWindow")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (cleanedUp) return@intercept res
                val view = chain.thisObject as? View
                if (view != null) {
                    if (isScalableHomeItem(view)) {
                        trackIcon(view)
                        if (isActive() || isLabelFitActive()) {
                            if (isActive()) disableClipping(view)
                            applyScale(view)
                        }
                    } else if (view is TextView && LauncherCompatResolver.isOpenFolderLauncherIcon(view)) {
                        trackAndFitFolderLabel(view)
                    }
                }
                res
            }
            hookCount++
        }

        for (setter in listOf("setScaleX", "setScaleY")) {
            runCatching {
                val m = View::class.java.getDeclaredMethod(setter, Float::class.javaPrimitiveType)
                val isX = setter == "setScaleX"
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    if (cleanedUp || internalScale.get() == true) return@intercept chain.proceed()
                    val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                    val mult = cachedMult[view] ?: return@intercept chain.proceed()
                    val raw = chain.args.firstOrNull() as? Float ?: return@intercept chain.proceed()
                    if (isX) baseScaleX[view] = raw else baseScaleY[view] = raw
                    if (isActive() && abs(mult - 1f) > 0.001f) {
                        return@intercept chain.proceed(arrayOf(raw * mult))
                    }
                    chain.proceed()
                }
                hookCount++
            }
        }

        for (getter in listOf("getScaleX", "getScaleY")) {
            runCatching {
                val m = View::class.java.getDeclaredMethod(getter)
                val isX = getter == "getScaleX"
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (cleanedUp || internalScale.get() == true || !isActive()) return@intercept res
                    val view = chain.thisObject as? View ?: return@intercept res
                    if (cachedMult[view] != null) {
                        val base = if (isX) baseScaleX[view] else baseScaleY[view]
                        if (base != null) return@intercept base
                    }
                    res
                }
                hookCount++
            }
        }

        hookCount += hookAnimator()

        // Keep long app labels cleanly fitted without colliding with neighbors when text updates
        runCatching {
            val m = TextView::class.java.getDeclaredMethod(
                "setText",
                CharSequence::class.java,
                TextView.BufferType::class.java,
            )
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (!cleanedUp && internalLabelEdit.get() != true && isLabelFitActive()) {
                    val tv = chain.thisObject as? TextView
                    if (tv != null) {
                        val mult = cachedMult[tv] ?: (tv.parent as? View)?.let { cachedMult[it] }
                        if (mult != null) {
                            fitIconLabel(tv, mult)
                        } else if (folderLabelViews.containsKey(tv) || LauncherCompatResolver.isOpenFolderLauncherIcon(tv)) {
                            trackAndFitFolderLabel(tv)
                        }
                    }
                }
                res
            }
            hookCount++
        }

        // Intercept stock Launcher setTextSize calls so folder & home labels stay 100% uniform
        // even when Launcher recycles/re-binds icons across different folders.
        runCatching {
            val m = TextView::class.java.getDeclaredMethod(
                "setTextSize",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            )
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                if (cleanedUp || internalLabelEdit.get() == true) return@intercept chain.proceed()
                val tv = chain.thisObject as? TextView ?: return@intercept chain.proceed()
                val unit = chain.args.getOrNull(0) as? Int ?: return@intercept chain.proceed()
                val rawSize = chain.args.getOrNull(1) as? Float ?: return@intercept chain.proceed()
                val mult = cachedMult[tv] ?: (tv.parent as? View)?.let { cachedMult[it] }
                val isFolderLabel = mult == null &&
                    (folderLabelViews.containsKey(tv) || LauncherCompatResolver.isOpenFolderLauncherIcon(tv))
                if (mult == null && !isFolderLabel) return@intercept chain.proceed()

                val incomingPx = TypedValue.applyDimension(unit, rawSize, tv.resources.displayMetrics)
                if (incomingPx > 0f) {
                    baseTextSizes[tv] = incomingPx
                    if (isFolderLabel) {
                        folderLabelViews[tv] = true
                        recordCanonicalFolderBase(tv, incomingPx, fromStockSetter = true)
                    } else {
                        recordCanonicalWorkspaceBase(tv, incomingPx, fromStockSetter = true)
                    }
                }

                if (!isLabelFitActive() || incomingPx <= 0f) {
                    return@intercept chain.proceed()
                }

                val targetPx = if (isFolderLabel) {
                    computeFolderTargetPx(tv)
                } else {
                    computeWorkspaceTargetPx(tv, mult ?: 1f)
                }
                if (targetPx > 0f) {
                    return@intercept chain.proceed(arrayOf<Any?>(TypedValue.COMPLEX_UNIT_PX, targetPx))
                }
                chain.proceed()
            }
            hookCount++
        }

        // Re-discover already-attached icons on Launcher resume (ensures seamless Hot Reload recovery)
        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onResume")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? Activity
                if (!cleanedUp && (isActive() || isLabelFitActive()) && act != null && act.packageName == FeatureRegistry.PKG_BBK_LAUNCHER) {
                    mainHandler.post { discoverAndApplyFromActivity(act) }
                }
                res
            }
            hookCount++
        }

        // Immediately discover live icons if Launcher is already running (Hot Reload!)
        mainHandler.post {
            if (!cleanedUp && (isActive() || isLabelFitActive())) {
                discoverAllLiveActivities()
            }
        }

        module.log(Log.INFO, TAG, "Installed LauncherIconSizeHook ($hookCount hooks, enabled=$enabled, scale=$scalePercent%)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_LAUNCHER_ICON_SIZE_PCT ||
            key == HookPreferences.KEY_LAUNCHER_ICON_LABEL_SIZE_PCT
        ) {
            refreshPrefs()
            mainHandler.post {
                if (cleanedUp) return@post
                if (isActive() || isLabelFitActive()) {
                    discoverAllLiveActivities()
                }
                applyToAllAttached()
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        val snapshot = synchronized(iconViews) {
            iconViews.keys.map { v -> Triple(v, baseScaleX[v] ?: 1f, baseScaleY[v] ?: 1f) }
        }
        val textSnapshot = synchronized(baseTextSizes) {
            baseTextSizes.entries.map { (tv, sz) -> Triple(tv, sz, basePadH[tv]) }
        }
        val clipSnapshot = synchronized(savedClipStates) {
            savedClipStates.entries.map { (v, flags) -> v to flags }
        }
        enabled = false
        iconViews.clear()
        folderLabelViews.clear()
        cachedMult.clear()
        baseScaleX.clear()
        baseScaleY.clear()
        baseTextSizes.clear()
        basePadH.clear()
        savedClipStates.clear()
        canonicalWorkspaceLabelPx = 0f
        canonicalFolderLabelPx = 0f
        internalScale.remove()
        internalLabelEdit.remove()
        val restoreBlock = {
            // Restore BOTH attached and detached cached views (closed folders keep detached ItemIcons
            // in memory; skipping detached views would leave them stuck at a stale scale/textSize!).
            for ((v, bx, by) in snapshot) {
                internalScale.set(true)
                try {
                    v.scaleX = bx
                    v.scaleY = by
                    if (v.isAttachedToWindow) v.invalidate()
                } finally {
                    internalScale.remove()
                }
            }
            for ((tv, sz, pads) in textSnapshot) {
                internalLabelEdit.set(true)
                try {
                    tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, sz)
                    tv.textScaleX = 1f
                    if (pads != null) {
                        tv.setPadding(pads.first, tv.paddingTop, pads.second, tv.paddingBottom)
                    }
                } finally {
                    internalLabelEdit.remove()
                }
            }
            restoreClipSnapshot(clipSnapshot)
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restoreBlock()
        } else {
            mainHandler.post { restoreBlock() }
        }
    }

    private fun trackIcon(view: View) {
        if (!iconViews.containsKey(view)) {
            iconViews[view] = true
            baseScaleX.putIfAbsent(view, 1f)
            baseScaleY.putIfAbsent(view, 1f)
        }
        cachedMult[view] = effectiveScale(view)
    }

    private fun discoverAllLiveActivities() {
        for (act in LauncherCompatResolver.findLiveActivities()) {
            if (act.packageName == FeatureRegistry.PKG_BBK_LAUNCHER) {
                discoverAndApplyFromActivity(act)
            }
        }
        for (root in LauncherCompatResolver.findWindowRootViews()) {
            if (root is ViewGroup) {
                walkAndAttach(root)
            }
        }
    }

    private fun discoverAndApplyFromActivity(activity: Activity) {
        if (cleanedUp || (!isActive() && !isLabelFitActive()) || activity.isFinishing || activity.isDestroyed) return
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        walkAndAttach(content)
    }

    private fun walkAndAttach(group: ViewGroup) {
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (isScalableHomeItem(child)) {
                trackIcon(child)
                if (isActive()) disableClipping(child)
                applyScale(child)
            } else if (child is TextView && LauncherCompatResolver.isOpenFolderLauncherIcon(child)) {
                trackAndFitFolderLabel(child)
            } else if (child is ViewGroup) {
                walkAndAttach(child)
            }
        }
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        scalePercent = (prefs?.getInt(HookPreferences.KEY_LAUNCHER_ICON_SIZE_PCT, HookPreferences.LAUNCHER_ICON_SIZE_DEFAULT)
            ?: HookPreferences.LAUNCHER_ICON_SIZE_DEFAULT)
            .coerceIn(HookPreferences.LAUNCHER_ICON_SIZE_MIN, HookPreferences.LAUNCHER_ICON_SIZE_MAX)
        labelSizePercent = (prefs?.getInt(
            HookPreferences.KEY_LAUNCHER_ICON_LABEL_SIZE_PCT,
            HookPreferences.LAUNCHER_ICON_LABEL_SIZE_DEFAULT,
        ) ?: HookPreferences.LAUNCHER_ICON_LABEL_SIZE_DEFAULT)
            .coerceIn(HookPreferences.LAUNCHER_ICON_LABEL_SIZE_MIN, HookPreferences.LAUNCHER_ICON_LABEL_SIZE_MAX)
    }

    private fun hookAnimator(): Int {
        val scaleXConst = staticIntField(ViewPropertyAnimator::class.java, "SCALE_X", 8)
        val scaleYConst = staticIntField(ViewPropertyAnimator::class.java, "SCALE_Y", 16)
        val viewField: Field = runCatching {
            ViewPropertyAnimator::class.java.getDeclaredField("mView").apply { isAccessible = true }
        }.getOrNull() ?: return 0

        var count = 0
        runCatching {
            val setVal = ViewPropertyAnimator::class.java.getDeclaredMethod(
                "setValue",
                Int::class.javaPrimitiveType,
                Float::class.javaPrimitiveType,
            )
            module.hook(setVal).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                if (cleanedUp || !isActive()) return@intercept chain.proceed()
                val prop = chain.args.getOrNull(0) as? Int ?: return@intercept chain.proceed()
                if (prop != scaleXConst && prop != scaleYConst) return@intercept chain.proceed()
                val view = animatedIcon(viewField, chain.thisObject) ?: return@intercept chain.proceed()
                val mult = cachedMult[view] ?: return@intercept chain.proceed()
                val raw = chain.args.getOrNull(1) as? Float ?: return@intercept chain.proceed()
                if (prop == scaleXConst) baseScaleX[view] = raw else baseScaleY[view] = raw
                if (abs(mult - 1f) > 0.001f) {
                    chain.proceed(arrayOf<Any?>(prop, raw * mult))
                } else {
                    chain.proceed()
                }
            }
            count++
        }

        runCatching {
            val getVal = ViewPropertyAnimator::class.java.getDeclaredMethod(
                "getValue",
                Int::class.javaPrimitiveType,
            )
            module.hook(getVal).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (cleanedUp || !isActive()) return@intercept res
                val prop = chain.args.getOrNull(0) as? Int ?: return@intercept res
                if (prop != scaleXConst && prop != scaleYConst) return@intercept res
                val view = animatedIcon(viewField, chain.thisObject) ?: return@intercept res
                val raw = res as? Float ?: return@intercept res
                val mult = cachedMult[view] ?: return@intercept res
                if (mult > 0f && abs(mult - 1f) > 0.001f) raw / mult else res
            }
            count++
        }
        return count
    }

    private fun animatedIcon(viewField: Field, animator: Any?): View? {
        val v = runCatching { viewField.get(animator) as? View }.getOrNull() ?: return null
        return if (cachedMult.containsKey(v)) v else null
    }

    private fun isScalableHomeItem(view: View): Boolean =
        LauncherCompatResolver.isWorkspaceLauncherIcon(view) ||
            LauncherCompatResolver.isWorkspaceWidgetHostView(view)

    private fun isActive(): Boolean = enabled

    private fun isLabelFitActive(): Boolean = enabled

    private fun effectiveScale(view: View): Float {
        if (!isActive()) return 1f
        val userScale = scalePercent / 100f
        val isLargeFolder = view.javaClass.name.contains("OriginFolder", ignoreCase = true) &&
            LauncherCompatResolver.isLargeFolderView(view)
        val isWidget = LauncherCompatResolver.isWorkspaceWidgetHostView(view)
        if (isLargeFolder || isWidget) {
            // For 2x2+ folders & widgets, damp both shrink and grow (~0.50x of 1x1 delta) so their
            // outer edges stay aligned with adjacent 1x1 icons whether scaling down or scaling up.
            val damped = 1f + ((userScale - 1f) * 0.50f)
            return damped.coerceIn(0.68f, 1.08f)
        }
        return userScale.coerceIn(0.4f, 1.5f)
    }

    private fun applyToAllAttached() {
        val snapshot = synchronized(iconViews) { iconViews.keys.toList() }
        for (view in snapshot) {
            if (isScalableHomeItem(view)) {
                if (view.isAttachedToWindow && isActive()) disableClipping(view)
                applyScale(view)
            } else {
                // Reclassified view (e.g. moved into a folder): ensure clean 1x scale
                cachedMult.remove(view)
                applyScaleInternal(view, 1f)
            }
        }
        val folderSnapshot = synchronized(folderLabelViews) { folderLabelViews.keys.toList() }
        for (tv in folderSnapshot) {
            if (isLabelFitActive()) {
                fitOpenFolderLabel(tv)
            } else {
                restoreIconLabel(tv)
            }
        }
        if (!isActive()) {
            val clipSnapshot = synchronized(savedClipStates) {
                savedClipStates.entries.map { (v, flags) -> v to flags }.also { savedClipStates.clear() }
            }
            restoreClipSnapshot(clipSnapshot)
        }
    }

    private fun applyScale(view: View) {
        val mult = effectiveScale(view)
        cachedMult[view] = mult
        applyScaleInternal(view, mult)
        val labelTv = resolveLabelTextView(view)
        if (view.width <= 0 && isActive()) {
            view.post {
                if (!cleanedUp && view.isAttachedToWindow && isActive()) {
                    val refreshed = effectiveScale(view)
                    if (abs(refreshed - (cachedMult[view] ?: mult)) > 0.005f) {
                        cachedMult[view] = refreshed
                        applyScaleInternal(view, refreshed)
                    }
                    labelTv?.takeIf { it.isAttachedToWindow }?.let { fitIconLabel(it, cachedMult[view] ?: refreshed) }
                }
            }
        }
        if (labelTv == null) return
        if (isLabelFitActive()) {
            if (labelTv.width > 0) {
                fitIconLabel(labelTv, mult)
            } else {
                labelTv.post {
                    if (!cleanedUp && labelTv.isAttachedToWindow && isLabelFitActive()) {
                        val refreshed = effectiveScale(view)
                        if (abs(refreshed - (cachedMult[view] ?: mult)) > 0.005f) {
                            cachedMult[view] = refreshed
                            applyScaleInternal(view, refreshed)
                        }
                        fitIconLabel(labelTv, cachedMult[view] ?: refreshed)
                    }
                }
            }
        } else {
            restoreIconLabel(labelTv)
        }
    }

    private fun resolveLabelTextView(view: View): TextView? {
        if (view is TextView) return view
        if (view is ViewGroup && view.javaClass.name.contains("OriginFolder", ignoreCase = true)) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                if (child is TextView) return child
            }
        }
        return null
    }

    private fun trackAndFitFolderLabel(tv: TextView) {
        folderLabelViews[tv] = true
        // Ensure open-folder icons are NEVER scaled as workspace items
        if (cachedMult.remove(tv) != null) {
            iconViews.remove(tv)
            applyScaleInternal(tv, 1f)
        }
        if (isLabelFitActive()) {
            fitOpenFolderLabel(tv)
        } else {
            restoreIconLabel(tv)
        }
    }

    private fun recordCanonicalWorkspaceBase(tv: TextView, px: Float, fromStockSetter: Boolean = false) {
        val density = tv.resources.displayMetrics.density
        if (px < 9f * density || px > 22f * density) return
        if (fromStockSetter || px > canonicalWorkspaceLabelPx) {
            canonicalWorkspaceLabelPx = px
        }
    }

    private fun recordCanonicalFolderBase(tv: TextView, px: Float, fromStockSetter: Boolean = false) {
        val density = tv.resources.displayMetrics.density
        if (px < 9f * density || px > 22f * density) return
        if (fromStockSetter || px > canonicalFolderLabelPx) {
            canonicalFolderLabelPx = px
        }
    }

    private fun resolveUniformFolderBasePx(tv: TextView): Float {
        val recorded = baseTextSizes[tv] ?: tv.textSize.also {
            if (it > 0f) baseTextSizes[tv] = it
        }
        if (recorded > 0f) {
            recordCanonicalFolderBase(tv, recorded)
        }
        val ref = max(canonicalFolderLabelPx, canonicalWorkspaceLabelPx)
        // If a cached folder TextView was previously left with a shrunken textSize (e.g. from an
        // earlier Hot Reload or folder morph animation), heal its base to the canonical stock size
        // so every folder stays 100% synchronized and also restores cleanly when disabled.
        if (ref > 0f) {
            if (recorded <= 0f || recorded < ref * 0.90f) {
                baseTextSizes[tv] = ref
            }
            return ref
        }
        return if (recorded > 0f) recorded else 12f * tv.resources.displayMetrics.scaledDensity
    }

    private fun computeWorkspaceTargetPx(tv: TextView, mult: Float): Float {
        val basePx = baseTextSizes[tv] ?: tv.textSize.also {
            if (it > 0f) baseTextSizes[tv] = it
        }
        if (basePx <= 0f) return 0f
        recordCanonicalWorkspaceBase(tv, basePx)
        val safeMult = mult.coerceAtLeast(0.4f)
        val userLabelScale = (labelSizePercent / 100f).coerceIn(0.65f, 1.25f)
        return (basePx / safeMult) * userLabelScale
    }

    private fun computeFolderTargetPx(tv: TextView): Float {
        val basePx = resolveUniformFolderBasePx(tv)
        if (basePx <= 0f) return 0f
        val userLabelScale = (labelSizePercent / 100f).coerceIn(0.65f, 1.25f)
        return basePx * userLabelScale
    }

    private fun fitOpenFolderLabel(tv: TextView) {
        if (cleanedUp) return
        val origPads = basePadH[tv] ?: Pair(tv.paddingLeft, tv.paddingRight).also {
            basePadH[tv] = it
        }
        val targetPx = computeFolderTargetPx(tv)
        if (targetPx <= 0f) return

        internalLabelEdit.set(true)
        try {
            if (tv.paddingLeft != origPads.first || tv.paddingRight != origPads.second) {
                tv.setPadding(origPads.first, tv.paddingTop, origPads.second, tv.paddingBottom)
            }
            if (abs(tv.textSize - targetPx) > 0.4f) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetPx)
            }
            if (abs(tv.textScaleX - 1f) > 0.01f) {
                tv.textScaleX = 1f
            }
        } finally {
            internalLabelEdit.remove()
        }
    }

    /**
     * Applies one uniform user-configurable font size across every app icon & folder title,
     * neutralizes `scaleX > 1.0` text blow-up, and reserves symmetric side padding so labels
     * never collide with adjacent columns.
     */
    private fun fitIconLabel(tv: TextView, mult: Float) {
        if (cleanedUp || tv.width <= 0) return
        val basePx = baseTextSizes[tv] ?: tv.textSize.also {
            if (it > 0f) baseTextSizes[tv] = it
        }
        val origPads = basePadH[tv] ?: Pair(tv.paddingLeft, tv.paddingRight).also {
            basePadH[tv] = it
        }
        if (basePx <= 0f) return
        recordCanonicalWorkspaceBase(tv, basePx)

        val density = tv.resources.displayMetrics.density
        val safeEdgePx = 3f * density
        val safeMult = mult.coerceAtLeast(0.4f)
        val userLabelScale = (labelSizePercent / 100f).coerceIn(0.65f, 1.25f)

        val scalePad = when {
            safeMult > 1f -> ((tv.width * (safeMult - 1f)) / (2f * safeMult) + (safeEdgePx / safeMult)).toInt()
            safeMult > 0.96f -> safeEdgePx.toInt()
            else -> 0
        }
        val padL = max(origPads.first, scalePad)
        val padR = max(origPads.second, scalePad)

        // Exact visual font-size uniformity across 1x1 icons, 1x1 folders, and 2x2 folders:
        // rendered size = safeMult * (basePx / safeMult) * userLabelScale = basePx * userLabelScale.
        val targetPx = (basePx / safeMult) * userLabelScale

        internalLabelEdit.set(true)
        try {
            if (tv.paddingLeft != padL || tv.paddingRight != padR) {
                tv.setPadding(padL, tv.paddingTop, padR, tv.paddingBottom)
            }
            if (abs(tv.textSize - targetPx) > 0.4f) {
                tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetPx)
            }
            if (abs(tv.textScaleX - 1f) > 0.01f) {
                tv.textScaleX = 1f
            }
        } finally {
            internalLabelEdit.remove()
        }
    }

    private fun restoreIconLabel(tv: TextView) {
        val basePx = baseTextSizes[tv] ?: return
        val origPads = basePadH[tv]
        internalLabelEdit.set(true)
        try {
            tv.setTextSize(TypedValue.COMPLEX_UNIT_PX, basePx)
            tv.textScaleX = 1f
            if (origPads != null) {
                tv.setPadding(origPads.first, tv.paddingTop, origPads.second, tv.paddingBottom)
            }
        } finally {
            internalLabelEdit.remove()
        }
    }

    private fun applyScaleInternal(view: View, mult: Float) {
        internalScale.set(true)
        try {
            val bx = baseScaleX[view] ?: 1f
            val by = baseScaleY[view] ?: 1f
            view.scaleX = bx * mult
            view.scaleY = by * mult
            view.invalidate()
        } finally {
            internalScale.remove()
        }
    }

    private fun disableClipping(view: View) {
        if (!savedClipStates.containsKey(view)) {
            savedClipStates[view] = booleanArrayOf(false, false, view.clipToOutline)
        }
        view.clipToOutline = false
        var parent = view.parent
        for (i in 0 until 12) {
            val vg = parent as? ViewGroup ?: return
            if (!savedClipStates.containsKey(vg)) {
                savedClipStates[vg] = booleanArrayOf(vg.clipChildren, vg.clipToPadding, vg.clipToOutline)
            }
            vg.clipChildren = false
            vg.clipToPadding = false
            vg.clipToOutline = false
            parent = vg.parent
        }
    }

    private fun restoreClipSnapshot(snapshot: List<Pair<View, BooleanArray>>) {
        for ((v, flags) in snapshot) {
            if (!v.isAttachedToWindow) continue
            runCatching {
                v.clipToOutline = flags[2]
                if (v is ViewGroup) {
                    v.clipChildren = flags[0]
                    v.clipToPadding = flags[1]
                }
            }
        }
    }

    private fun staticIntField(cls: Class<*>, name: String, fallback: Int): Int = runCatching {
        cls.getDeclaredField(name).apply { isAccessible = true }.getInt(null)
    }.getOrDefault(fallback)

    companion object {
        private const val TAG = "OriginHooks/LauncherIconSize"
    }
}
