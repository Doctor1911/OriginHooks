package com.originhooks.app.xposed.handlers.launcher

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.util.Collections
import java.util.WeakHashMap

/**
 * Pixel Home Layout & Search Bar for OriginOS Launcher (`com.bbk.launcher2`):
 * elevates the dock/workspace/page indicator and injects a Pixel-style bottom search pill
 * synchronized with Hotseat translation, scale, and visibility.
 *
 * Hot-Reload-safe: discovers live Launcher activity immediately, avoids double-lifting
 * `HotseatCellLayout` children, and avoids invalid resource ID lookups.
 */
class LauncherPixelHomeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_PIXEL_HOME)
    private val iconSizeEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_ICON_SIZE)

    @Volatile private var enabled: Boolean = false
    @Volatile private var iconSizeEnabled: Boolean = false
    @Volatile private var searchTint: Int = 0
    @Volatile private var searchOffsetDp: Int = HookPreferences.LAUNCHER_SEARCH_OFFSET_DEFAULT
    @Volatile private var searchScalePct: Int = HookPreferences.LAUNCHER_SEARCH_SCALE_DEFAULT
    @Volatile private var cleanedUp: Boolean = false

    private fun isSearchTuningActive(): Boolean = enabled || iconSizeEnabled

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pixelHomeBars = Collections.synchronizedMap(WeakHashMap<View, PixelSearchPillView>())
    private val surfaceKindCache = Collections.synchronizedMap(WeakHashMap<View, Int>())
    private val origClipStates = Collections.synchronizedMap(WeakHashMap<ViewGroup, Pair<Boolean, Boolean>>())
    private var lastActivityRef: WeakReference<Activity>? = null
    private var tunedSearchPillRef: WeakReference<View>? = null
    private var tunedSearchBgRef: WeakReference<View>? = null
    @Volatile private var internalSearchScale: Boolean = false

    fun install() {
        cleanedUp = false
        refreshPrefs()
        var hookCount = 0

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onResume")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? Activity
                if (!cleanedUp && act != null && isHomeActivity(act)) {
                    lastActivityRef = WeakReference(act)
                    if (enabled || (isSearchTuningActive() && (searchOffsetDp != 0 || searchScalePct != 100))) {
                        mainHandler.post {
                            if (enabled) applyPixelHomeLayout(act)
                            applySearchPillTuning(act)
                        }
                    }
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = View::class.java.getDeclaredMethod("setTranslationY", Float::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                if (cleanedUp) return@intercept chain.proceed()
                val activeTranslate = enabled || (isSearchTuningActive() && searchOffsetDp != 0)
                val hasBars = pixelHomeBars.isNotEmpty()
                if (!activeTranslate && !hasBars) return@intercept chain.proceed()
                val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                val raw = chain.args.firstOrNull() as? Float
                val kind = if (activeTranslate) surfaceKind(view) else SURFACE_NONE
                val res = if (activeTranslate && raw != null && kind == SURFACE_INDICATOR) {
                    chain.proceed(arrayOf(raw - indicatorLiftPx(view.context)))
                } else {
                    chain.proceed()
                }
                if (hasBars) {
                    syncBar(view) { bar ->
                        bar.translationY = view.translationY
                    }
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = View::class.java.getDeclaredMethod(
                "layout",
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
            )
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                if (cleanedUp || !enabled) return@intercept chain.proceed()
                val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                if (surfaceKind(view) == SURFACE_DOCK && chain.args.size == 4) {
                    val lift = dp(view.context, DOCK_LIFT_DP)
                    val t = chain.args[1] as? Int
                    val b = chain.args[3] as? Int
                    if (t != null && b != null) {
                        val args = chain.args.toTypedArray()
                        args[1] = t - lift
                        args[3] = b - lift
                        return@intercept chain.proceed(args)
                    }
                }
                chain.proceed()
            }
            hookCount++
        }

        runCatching {
            val m = View::class.java.getDeclaredMethod("setScaleX", Float::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                if (!cleanedUp && !internalSearchScale && isSearchTuningActive() && searchScalePct != 100) {
                    val v = chain.thisObject as? View
                    if (v != null && (v === tunedSearchPillRef?.get() || v === tunedSearchBgRef?.get())) {
                        val raw = chain.args.firstOrNull() as? Float
                        if (raw != null) {
                            return@intercept chain.proceed(arrayOf(raw * (searchScalePct / 100f)))
                        }
                    }
                }
                val res = chain.proceed()
                if (!cleanedUp && pixelHomeBars.isNotEmpty()) {
                    (chain.thisObject as? View)?.let { v -> syncBar(v) { it.scaleX = v.scaleX } }
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = View::class.java.getDeclaredMethod("setScaleY", Float::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                if (!cleanedUp && !internalSearchScale && isSearchTuningActive() && searchScalePct != 100) {
                    val v = chain.thisObject as? View
                    if (v != null && (v === tunedSearchPillRef?.get() || v === tunedSearchBgRef?.get())) {
                        val raw = chain.args.firstOrNull() as? Float
                        if (raw != null) {
                            return@intercept chain.proceed(arrayOf(raw * (searchScalePct / 100f)))
                        }
                    }
                }
                val res = chain.proceed()
                if (!cleanedUp && pixelHomeBars.isNotEmpty()) {
                    (chain.thisObject as? View)?.let { v -> syncBar(v) { it.scaleY = v.scaleY } }
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = View::class.java.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                if (!cleanedUp && pixelHomeBars.isNotEmpty()) {
                    (chain.thisObject as? View)?.let { v -> syncBar(v) { it.visibility = v.visibility } }
                }
                res
            }
            hookCount++
        }

        // Immediately discover running Launcher after Hot Reload
        pixelHomeActive = enabled
        mainHandler.post {
            if (cleanedUp) return@post
            val act = resolveLiveLauncherActivity() ?: return@post
            if (enabled) applyPixelHomeLayout(act)
            if (enabled || (isSearchTuningActive() && (searchOffsetDp != 0 || searchScalePct != 100))) {
                applySearchPillTuning(act)
            }
        }

        module.log(Log.INFO, TAG, "Installed LauncherPixelHomeHook ($hookCount hooks, enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == iconSizeEnabledKey ||
            key == HookPreferences.KEY_LAUNCHER_PIXEL_SEARCH_TINT ||
            key == HookPreferences.KEY_LAUNCHER_SEARCH_OFFSET_DP ||
            key == HookPreferences.KEY_LAUNCHER_SEARCH_SCALE_PCT
        ) {
            refreshPrefs()
            mainHandler.post {
                if (cleanedUp) return@post
                val act = resolveLiveLauncherActivity()
                if (!enabled) {
                    detachAllBars(act)
                } else {
                    if (act != null && !act.isFinishing && !act.isDestroyed) {
                        applyPixelHomeLayout(act)
                    }
                    synchronized(pixelHomeBars) {
                        pixelHomeBars.values.forEach { it.invalidate() }
                    }
                }
                if (act != null && !act.isFinishing && !act.isDestroyed) {
                    if (isSearchTuningActive()) {
                        applySearchPillTuning(act)
                    } else {
                        resetSearchPillTuning(act)
                    }
                }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        enabled = false
        iconSizeEnabled = false
        pixelHomeActive = false
        searchOffsetDp = 0
        searchScalePct = 100
        surfaceKindCache.clear()
        tunedSearchPillRef = null
        tunedSearchBgRef = null
        val cachedAct = lastActivityRef?.get()
        lastActivityRef = null
        val teardown = {
            val act = cachedAct ?: LauncherCompatResolver.findLiveActivities().firstOrNull { isHomeActivity(it) }
            detachAllBars(act)
            if (act != null) resetSearchPillTuning(act) else restoreClipStates()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown()
        } else {
            mainHandler.post(teardown)
        }
    }

    private fun isHomeActivity(activity: Activity): Boolean =
        activity.packageName == FeatureRegistry.PKG_BBK_LAUNCHER &&
            activity.javaClass.name.startsWith("com.bbk.launcher2.Launcher")

    private fun resolveLiveLauncherActivity(): Activity? {
        lastActivityRef?.get()?.takeIf { !it.isFinishing && !it.isDestroyed }?.let { return it }
        val found = LauncherCompatResolver.findLiveActivities().firstOrNull { isHomeActivity(it) }
        if (found != null) {
            lastActivityRef = WeakReference(found)
        }
        return found
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        iconSizeEnabled = prefs?.getBoolean(iconSizeEnabledKey, false) == true
        pixelHomeActive = enabled
        searchTint = prefs?.getInt(HookPreferences.KEY_LAUNCHER_PIXEL_SEARCH_TINT, 0) ?: 0
        searchOffsetDp = (prefs?.getInt(
            HookPreferences.KEY_LAUNCHER_SEARCH_OFFSET_DP,
            HookPreferences.LAUNCHER_SEARCH_OFFSET_DEFAULT,
        ) ?: HookPreferences.LAUNCHER_SEARCH_OFFSET_DEFAULT)
            .coerceIn(HookPreferences.LAUNCHER_SEARCH_OFFSET_MIN, HookPreferences.LAUNCHER_SEARCH_OFFSET_MAX)
        searchScalePct = (prefs?.getInt(
            HookPreferences.KEY_LAUNCHER_SEARCH_SCALE_PCT,
            HookPreferences.LAUNCHER_SEARCH_SCALE_DEFAULT,
        ) ?: HookPreferences.LAUNCHER_SEARCH_SCALE_DEFAULT)
            .coerceIn(HookPreferences.LAUNCHER_SEARCH_SCALE_MIN, HookPreferences.LAUNCHER_SEARCH_SCALE_MAX)
    }

    private fun detachAllBars(activity: Activity?) {
        val bars = synchronized(pixelHomeBars) {
            val list = pixelHomeBars.values.toList()
            pixelHomeBars.clear()
            list
        }
        for (bar in bars) {
            (bar.parent as? ViewGroup)?.removeView(bar)
        }
        val content = activity?.findViewById<ViewGroup>(android.R.id.content) ?: return
        content.findViewWithTag<View>(BAR_TAG)?.let { v ->
            (v.parent as? ViewGroup)?.removeView(v)
        }
        findPrimarySurface(content, "Workspace")?.translationY = 0f
        findPrimarySurface(content, "Hotseat")?.apply {
            translationY = 0f
            requestLayout()
        }
        findLauncherSurface(content, "dock")?.translationY = 0f
        findPageIndicator(activity, content)?.translationY = 0f
    }

    private fun syncBar(source: View, block: (PixelSearchPillView) -> Unit) {
        pixelHomeBars[source]?.let(block)
    }

    private fun applyPixelHomeLayout(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        if (content.findViewWithTag<View>(BAR_TAG) != null) return

        findPrimarySurface(content, "Workspace")?.translationY = 0f
        val hotseat = findPrimarySurface(content, "Hotseat")
        hotseat?.apply {
            translationY = 0f
            requestLayout()
        }
        findLauncherSurface(content, "dock")?.translationY = 0f
        findPageIndicator(activity, content)?.translationY = 0f

        val host = findPixelLayerHost(content, hotseat) ?: findFrameHost(content) ?: return
        val bar = PixelSearchPillView(activity) { searchTint }.apply {
            tag = BAR_TAG
        }
        val lp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(activity, PILL_HEIGHT_DP)).apply {
            gravity = Gravity.BOTTOM
            leftMargin = dp(activity, 22)
            rightMargin = dp(activity, 22)
            bottomMargin = dp(activity, PILL_BOTTOM_MARGIN_DP)
        }

        var insertIdx = host.childCount
        for (i in 0 until host.childCount) {
            if (host.getChildAt(i).javaClass.name.contains("folder", ignoreCase = true)) {
                insertIdx = i
                break
            }
        }
        host.addView(bar, insertIdx, lp)

        if (hotseat != null) {
            pixelHomeBars[hotseat] = bar
            bar.alpha = 1f
            bar.scaleX = hotseat.scaleX
            bar.scaleY = hotseat.scaleY
            bar.visibility = hotseat.visibility
            bar.translationY = hotseat.translationY
        }
    }

    private fun applySearchPillTuning(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val indicator = findPageIndicator(activity, content)
        if (indicator != null) {
            // Setting translationY = 0f flows through our setTranslationY hook, applying exact
            // `-indicatorLiftPx(app)` (combining Pixel Home lift and user searchOffsetDp cleanly).
            indicator.translationY = 0f
            val scale = if (isSearchTuningActive()) (searchScalePct / 100f).coerceIn(0.7f, 1.3f) else 1f
            val searchView = findIndicatorSearchView(indicator)
            val searchPill = searchView ?: indicator
            // In OriginOS BBKLauncher2, IndicatorSearchBg (the blurred rounded pill background)
            // is a sibling of IndicatorSearchView inside SliderIndicator — scale both together!
            val searchBg = if (searchView != null) {
                findIndicatorSearchBg(indicator, searchView)
            } else {
                null
            }
            tunedSearchPillRef = WeakReference(searchPill)
            tunedSearchBgRef = searchBg?.let { WeakReference(it) }

            if (scale > 1.0f) {
                (indicator as? ViewGroup)?.let { disableClippingForScale(it) }
                (indicator.parent as? ViewGroup)?.let { disableClippingForScale(it) }
            } else {
                restoreClipStates()
            }

            internalSearchScale = true
            try {
                searchPill.scaleX = scale
                searchPill.scaleY = scale
                searchBg?.apply {
                    scaleX = scale
                    scaleY = scale
                }
            } finally {
                internalSearchScale = false
            }
        }
    }

    private fun resetSearchPillTuning(activity: Activity) {
        val content = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val indicator = findPageIndicator(activity, content)
        restoreClipStates()
        if (indicator == null) return
        indicator.translationY = 0f
        val searchView = findIndicatorSearchView(indicator)
        val searchBg = if (searchView != null) findIndicatorSearchBg(indicator, searchView) else null
        internalSearchScale = true
        try {
            indicator.scaleX = 1f
            indicator.scaleY = 1f
            searchView?.apply {
                scaleX = 1f
                scaleY = 1f
            }
            searchBg?.apply {
                scaleX = 1f
                scaleY = 1f
            }
        } finally {
            internalSearchScale = false
        }
    }

    private fun disableClippingForScale(group: ViewGroup) {
        synchronized(origClipStates) {
            if (!origClipStates.containsKey(group)) {
                origClipStates[group] = Pair(group.clipChildren, group.clipToPadding)
            }
        }
        group.clipChildren = false
        group.clipToPadding = false
    }

    private fun restoreClipStates() {
        val entries = synchronized(origClipStates) {
            val copy = origClipStates.entries.toList()
            origClipStates.clear()
            copy
        }
        for ((group, orig) in entries) {
            runCatching {
                group.clipChildren = orig.first
                group.clipToPadding = orig.second
            }
        }
    }

    private fun findIndicatorSearchView(root: View): View? {
        if (root.javaClass.name.endsWith(".IndicatorSearchView")) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findIndicatorSearchView(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findIndicatorSearchBg(indicator: View, searchView: View): View? {
        runCatching {
            val m = searchView.javaClass.getMethod("getIndicatorSearchBg")
            (m.invoke(searchView) as? View)?.let { return it }
        }
        return findIndicatorSearchBgByTree(indicator)
    }

    private fun findIndicatorSearchBgByTree(root: View): View? {
        val name = root.javaClass.name
        if (name.endsWith("\$IndicatorSearchBg") || name.endsWith(".IndicatorSearchBg")) return root
        if (LauncherCompatResolver.safeResEntryName(root) == "slider_indicator_bg") return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                findIndicatorSearchBgByTree(root.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun findPrimarySurface(root: ViewGroup, exactSimpleName: String): View? {
        if (root.javaClass.name.endsWith(".$exactSimpleName")) return root
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            val cls = child.javaClass.name
            if (cls.endsWith(".$exactSimpleName") || cls.endsWith(".Explore$exactSimpleName")) return child
            if (child is ViewGroup) {
                findPrimarySurface(child, exactSimpleName)?.let { return it }
            }
        }
        return null
    }

    private fun findLauncherSurface(root: ViewGroup, token: String): View? {
        if (root.javaClass.name.contains(token, ignoreCase = true) && !root.javaClass.name.contains("CellLayout")) {
            return root
        }
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            val cls = child.javaClass.name
            if (cls.contains(token, ignoreCase = true) && !cls.contains("CellLayout")) return child
            if (child is ViewGroup) {
                findLauncherSurface(child, token)?.let { return it }
            }
        }
        return null
    }

    private fun findPageIndicator(activity: Activity, root: ViewGroup): View? {
        findLauncherSurface(root, "SliderIndicator")?.let { return it }
        for (idName in listOf("page_indicator", "page_indicator_view", "workspace_indicator", "indicator")) {
            val id = activity.resources.getIdentifier(idName, "id", activity.packageName)
            if (id != 0) {
                root.findViewById<View>(id)?.let { return it }
            }
        }
        return findLauncherSurface(root, "simpleindicator")
            ?: findLauncherSurface(root, "pageindicator")
            ?: findViewByResourceToken(root, "indicator")
    }

    private fun findViewByResourceToken(root: ViewGroup, token: String): View? {
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            val entry = LauncherCompatResolver.safeResEntryName(child)
            if (entry.contains(token, ignoreCase = true)) return child
            if (child is ViewGroup) {
                findViewByResourceToken(child, token)?.let { return it }
            }
        }
        return null
    }

    private fun findFrameHost(root: ViewGroup): FrameLayout? {
        if (root is FrameLayout) return root
        for (i in 0 until root.childCount) {
            val child = root.getChildAt(i)
            if (child is ViewGroup) {
                findFrameHost(child)?.let { return it }
            }
        }
        return null
    }

    private fun findPixelLayerHost(root: ViewGroup, hotseat: View?): FrameLayout? {
        val target = hotseat ?: findPrimarySurface(root, "Hotseat") ?: return null
        var parent = target.parent
        while (parent is ViewGroup) {
            if (parent is FrameLayout) {
                for (i in 0 until parent.childCount) {
                    if (parent.getChildAt(i).javaClass.name.contains("folder", ignoreCase = true)) {
                        return parent
                    }
                }
            }
            parent = parent.parent
        }
        return null
    }

    private fun surfaceKind(view: View): Int {
        surfaceKindCache[view]?.let { return it }
        val name = view.javaClass.name
        val kind = when {
            name.contains("CellLayout") -> SURFACE_NONE
            name.endsWith(".Hotseat") || name.endsWith(".ExploreHotseat") -> SURFACE_DOCK
            name.endsWith(".SliderIndicator") ||
                name.endsWith(".SimpleIndicator") ||
                name.endsWith(".PageIndicator") ||
                name.endsWith(".WorkspaceIndicatorContainer") ||
                name.contains("PageIndicator", ignoreCase = true) ||
                name.contains("SimpleIndicator", ignoreCase = true) -> SURFACE_INDICATOR
            else -> SURFACE_NONE
        }
        surfaceKindCache[view] = kind
        return kind
    }

    private fun indicatorLiftPx(context: Context): Float {
        val pixelLift = if (enabled) dp(context, INDICATOR_LIFT_DP) else 0
        // Negative searchOffsetDp lifts UP (+lift), positive lowers DOWN (-lift).
        return (pixelLift - dp(context, searchOffsetDp)).toFloat()
    }

    private fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    companion object {
        private const val TAG = "OriginHooks/PixelHome"
        private const val BAR_TAG = "originhooks_pixel_search"
        private const val SURFACE_NONE = 0
        private const val SURFACE_DOCK = 1
        private const val SURFACE_INDICATOR = 2
        private const val PILL_HEIGHT_DP = 46
        private const val PILL_BOTTOM_MARGIN_DP = 10
        private const val DOCK_LIFT_DP = 52
        private const val INDICATOR_LIFT_DP = 48
        private const val WORKSPACE_BOTTOM_RESERVE_DP = 44

        @Volatile
        private var pixelHomeActive: Boolean = false

        fun workspaceBottomReservePx(activeOverride: Boolean? = null): Int {
            val active = activeOverride ?: pixelHomeActive
            if (!active) return 0
            val app = LauncherCompatResolver.currentApplication() ?: return 0
            return (WORKSPACE_BOTTOM_RESERVE_DP * app.resources.displayMetrics.density).toInt()
        }
    }
}
