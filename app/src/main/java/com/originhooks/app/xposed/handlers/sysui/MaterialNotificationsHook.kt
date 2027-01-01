package com.originhooks.app.xposed.handlers.sysui

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.roundToInt

/**
 * Material You Notification Styling (`com.android.systemui` + `com.vivo.systemuiplugin`):
 * overrides notification card corner radius and side padding resources for a crisp
 * Material You / Pixel notification shade layout, with best-effort live dimen refresh on
 * `NotificationStackScrollLayout` so changes apply immediately without restarting SystemUI.
 *
 * Ported from OriginCeiler (@unvoid) to libxposed API 102 + RemotePreferences.
 */
class MaterialNotificationsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_MATERIAL_NOTIFICATIONS)

    @Volatile private var enabled: Boolean = false
    @Volatile private var cornerRadiusDp: Int = HookPreferences.MAT_NOTIF_CORNER_DEFAULT
    @Volatile private var sidePaddingDp: Int = HookPreferences.MAT_NOTIF_PADDING_DEFAULT
    @Volatile private var cleanedUp: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    private val trackedStackLayouts = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    private val trackedOutlineViews = Collections.synchronizedMap(WeakHashMap<View, Boolean>())
    private val originalMaxRadii = Collections.synchronizedMap(WeakHashMap<View, Float>())
    private val dimenKindCache = java.util.concurrent.ConcurrentHashMap<Int, Int>()

    fun install(classLoader: ClassLoader? = null) {
        refreshPrefs()
        var count = 0
        count += hookDimen("getDimension") { it }
        count += hookDimen("getDimensionPixelSize") { px ->
            val r = px.roundToInt()
            when {
                r != 0 -> r
                px > 0f -> 1
                px < 0f -> -1
                else -> 0
            }
        }
        count += hookDimen("getDimensionPixelOffset") { it.toInt() }
        count += hookStackLayoutTracker(classLoader)
        count += hookVivoCornerPicker(classLoader)
        count += hookOutlineViewCorners(classLoader)
        // Hot Reload recovery: discover already-attached NotificationStackScrollLayout and
        // ExpandableOutlineView cards so existing notifications update immediately too.
        mainHandler.post {
            if (!cleanedUp) discoverLiveViews()
        }
        module.log(
            Log.INFO,
            TAG,
            "Installed MaterialNotificationsHook ($count hooks, enabled=$enabled, radius=${cornerRadiusDp}dp, pad=${sidePaddingDp}dp)",
        )
    }

    private fun discoverLiveViews() {
        val roots = runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val inst = wmgCls.getDeclaredMethod("getInstance").invoke(null) ?: return@runCatching emptyList<View>()
            val f = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            (f.get(inst) as? List<*>)?.filterIsInstance<View>().orEmpty()
        }.getOrDefault(emptyList())
        for (root in roots) {
            if (root is android.view.ViewGroup) walkAndDiscover(root)
        }
        if (enabled) {
            refreshLiveLayouts()
        }
    }

    private fun walkAndDiscover(vg: android.view.ViewGroup) {
        val clsName = vg.javaClass.name
        if (clsName == NSSL_CLASS) {
            trackedStackLayouts[vg] = true
        } else if (findField(vg.javaClass, "mRoundableState") != null) {
            trackedOutlineViews[vg] = true
        }
        for (i in 0 until vg.childCount) {
            val c = vg.getChildAt(i)
            if (c is android.view.ViewGroup) walkAndDiscover(c)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_MAT_NOTIF_CORNER_DP ||
            key == HookPreferences.KEY_MAT_NOTIF_PADDING_DP
        ) {
            refreshPrefs()
            mainHandler.post {
                if (!cleanedUp) refreshLiveLayouts()
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        mainHandler.removeCallbacksAndMessages(null)
        val outlines = synchronized(trackedOutlineViews) { trackedOutlineViews.keys.toList() }
        val stacks = synchronized(trackedStackLayouts) { trackedStackLayouts.keys.toList() }
        val savedRadii = synchronized(originalMaxRadii) { HashMap(originalMaxRadii) }
        trackedOutlineViews.clear()
        trackedStackLayouts.clear()
        originalMaxRadii.clear()
        dimenKindCache.clear()
        val restore = {
            for (v in outlines) {
                if (v.isAttachedToWindow) {
                    restoreOutlineView(v, savedRadii[v])
                }
            }
            for (v in stacks) {
                if (v.isAttachedToWindow) {
                    runCatching {
                        val m = v.javaClass.methods.firstOrNull {
                            (it.name == "onDensityOrFontScaleChanged" || it.name == "initDimens") &&
                                it.parameterTypes.isEmpty()
                        }
                        m?.invoke(v)
                    }
                    v.requestLayout()
                    v.invalidate()
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            restore()
        } else {
            mainHandler.post(restore)
        }
    }

    private fun refreshPrefs() {
        val prefs = prefsProvider()
        enabled = prefs?.getBoolean(enabledKey, false) == true
        cornerRadiusDp = (prefs?.getInt(HookPreferences.KEY_MAT_NOTIF_CORNER_DP, HookPreferences.MAT_NOTIF_CORNER_DEFAULT)
            ?: HookPreferences.MAT_NOTIF_CORNER_DEFAULT)
            .coerceIn(HookPreferences.MAT_NOTIF_CORNER_MIN, HookPreferences.MAT_NOTIF_CORNER_MAX)
        sidePaddingDp = (prefs?.getInt(HookPreferences.KEY_MAT_NOTIF_PADDING_DP, HookPreferences.MAT_NOTIF_PADDING_DEFAULT)
            ?: HookPreferences.MAT_NOTIF_PADDING_DEFAULT)
            .coerceIn(HookPreferences.MAT_NOTIF_PADDING_MIN, HookPreferences.MAT_NOTIF_PADDING_MAX)
    }

    private fun hookStackLayoutTracker(classLoader: ClassLoader?): Int {
        val cl = classLoader ?: return 0
        val cls = runCatching {
            Class.forName(NSSL_CLASS, false, cl)
        }.getOrNull() ?: return 0
        val methods = runCatching { cls.declaredMethods }.getOrNull() ?: return 0
        var count = 0
        for (m in methods) {
            if (m.name != "initDimens" && m.name != "onAttachedToWindow") continue
            runCatching {
                module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                    val res = chain.proceed()
                    if (!cleanedUp) {
                        (chain.thisObject as? View)?.let { v ->
                            trackedStackLayouts[v] = true
                        }
                    }
                    res
                }
                count++
            }
        }
        return count
    }

    private fun hookVivoCornerPicker(classLoader: ClassLoader?): Int {
        val cl = classLoader ?: return 0
        val cls = runCatching { Class.forName(VIVO_CORNER_PICKER_CLASS, false, cl) }.getOrNull() ?: return 0
        var count = 0
        for (m in runCatching { cls.declaredMethods }.getOrNull().orEmpty()) {
            if (Modifier.isAbstract(m.modifiers)) continue
            if (m.name == "getNotificationDefFillet" && m.parameterCount == 2) {
                runCatching {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        if (!cleanedUp && enabled) {
                            val ctx = chain.args.getOrNull(1) as? Context
                            if (ctx != null) {
                                return@intercept (cornerRadiusDp * ctx.resources.displayMetrics.density).roundToInt()
                            }
                        }
                        chain.proceed()
                    }
                    count++
                }
            }
        }
        return count
    }

    private fun hookOutlineViewCorners(classLoader: ClassLoader?): Int {
        val cl = classLoader ?: return 0
        val cls = runCatching { Class.forName(OUTLINE_VIEW_CLASS, false, cl) }.getOrNull() ?: return 0
        var count = 0
        for (m in runCatching { cls.declaredMethods }.getOrNull().orEmpty()) {
            if (Modifier.isAbstract(m.modifiers)) continue
            when {
                m.name == "onSystemFilletChanged" && m.parameterCount == 2 -> {
                    runCatching {
                        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                            val v = chain.thisObject as? View
                            if (!cleanedUp && v != null) {
                                trackedOutlineViews[v] = true
                                if (enabled) {
                                    val px = (cornerRadiusDp * v.resources.displayMetrics.density).roundToInt()
                                    val args = chain.args.toTypedArray()
                                    args[0] = px
                                    return@intercept chain.proceed(args)
                                }
                            }
                            chain.proceed()
                        }
                        count++
                    }
                }
                m.name.startsWith("initDimens") || m.name == "onAttachedToWindow" -> {
                    runCatching {
                        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                            val res = chain.proceed()
                            val v = chain.thisObject as? View
                            if (!cleanedUp && v != null) {
                                trackedOutlineViews[v] = true
                                if (enabled) {
                                    applyOutlineCornerRadius(v)
                                }
                            }
                            res
                        }
                        count++
                    }
                }
            }
        }
        return count
    }

    private fun applyOutlineCornerRadius(v: View) {
        val px = cornerRadiusDp * v.resources.displayMetrics.density
        runCatching {
            val state = findField(v.javaClass, "mRoundableState")?.get(v)
            if (state != null) {
                if (!originalMaxRadii.containsKey(v)) {
                    val cur = runCatching {
                        state.javaClass.methods.firstOrNull {
                            it.name == "getMaxRadius" && it.parameterCount == 0
                        }?.invoke(state) as? Float
                    }.getOrNull() ?: runCatching {
                        findField(state.javaClass, "maxRadius")?.get(state) as? Float
                    }.getOrNull()
                    if (cur != null && cur >= 0f) {
                        originalMaxRadii[v] = cur
                    }
                }
                val setMax = state.javaClass.methods.firstOrNull {
                    it.name == "setMaxRadius" && it.parameterCount == 1
                }
                if (setMax != null) {
                    setMax.invoke(state, px)
                    v.javaClass.methods.firstOrNull {
                        it.name == "applyRoundnessAndInvalidate" && it.parameterCount == 0
                    }?.invoke(v)
                    return
                }
            }
            v.javaClass.methods.firstOrNull {
                it.name == "onSystemFilletChanged" && it.parameterCount == 2
            }?.invoke(v, px.roundToInt(), 1)
        }
    }

    private fun restoreOutlineView(v: View, savedRadius: Float? = originalMaxRadii[v]) {
        runCatching {
            val init = findZeroArgMethod(v.javaClass, "initDimens", preferDeclaring = OUTLINE_VIEW_CLASS)
            if (init != null) {
                init.invoke(v)
                v.javaClass.methods.firstOrNull {
                    it.name == "applyRoundnessAndInvalidate" && it.parameterCount == 0
                }?.invoke(v)
                return
            }
            if (savedRadius != null && savedRadius >= 0f) {
                val state = findField(v.javaClass, "mRoundableState")?.get(v)
                val setMax = state?.javaClass?.methods?.firstOrNull {
                    it.name == "setMaxRadius" && it.parameterCount == 1
                }
                if (state != null && setMax != null) {
                    setMax.invoke(state, savedRadius)
                    v.javaClass.methods.firstOrNull {
                        it.name == "applyRoundnessAndInvalidate" && it.parameterCount == 0
                    }?.invoke(v)
                    return
                }
            }
        }
    }

    private fun findZeroArgMethod(
        start: Class<*>,
        prefix: String,
        preferDeclaring: String? = null,
    ): java.lang.reflect.Method? {
        var fallback: java.lang.reflect.Method? = null
        var cur: Class<*>? = start
        while (cur != null && cur != Any::class.java) {
            val m = cur.declaredMethods.firstOrNull {
                it.name.startsWith(prefix) && it.parameterCount == 0 && !Modifier.isAbstract(it.modifiers)
            }
            if (m != null) {
                m.isAccessible = true
                if (preferDeclaring == null || cur.name == preferDeclaring) return m
                if (fallback == null) fallback = m
            }
            cur = cur.superclass
        }
        return fallback
    }

    private fun findField(start: Class<*>, name: String): java.lang.reflect.Field? {
        var cur: Class<*>? = start
        while (cur != null && cur != Any::class.java) {
            val f = runCatching { cur.getDeclaredField(name) }.getOrNull()
            if (f != null) return f.apply { isAccessible = true }
            cur = cur.superclass
        }
        return null
    }

    private fun refreshLiveLayouts() {
        val seenOutlines = LinkedHashSet<View>()
        synchronized(trackedOutlineViews) { seenOutlines.addAll(trackedOutlineViews.keys) }
        val views = synchronized(trackedStackLayouts) { trackedStackLayouts.keys.toList() }
        for (v in views) {
            if (!v.isAttachedToWindow) continue
            if (v is android.view.ViewGroup) {
                for (i in 0 until v.childCount) {
                    val child = v.getChildAt(i)
                    if (findField(child.javaClass, "mRoundableState") != null) {
                        trackedOutlineViews[child] = true
                        seenOutlines.add(child)
                    }
                }
            }
        }
        for (v in seenOutlines) {
            if (!v.isAttachedToWindow) continue
            if (enabled) {
                applyOutlineCornerRadius(v)
            } else {
                restoreOutlineView(v)
            }
        }
        for (v in views) {
            if (!v.isAttachedToWindow) continue
            runCatching {
                val m = v.javaClass.methods.firstOrNull {
                    (it.name == "onDensityOrFontScaleChanged" || it.name == "initDimens") &&
                        it.parameterTypes.isEmpty()
                }
                m?.invoke(v)
            }
            v.requestLayout()
            v.invalidate()
        }
    }

    private fun hookDimen(methodName: String, convert: (Float) -> Any): Int {
        val m = runCatching {
            Resources::class.java.getDeclaredMethod(methodName, Int::class.javaPrimitiveType)
        }.getOrNull() ?: return 0

        module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
            val res = chain.proceed()
            if (cleanedUp || !enabled) return@intercept res
            val resources = chain.thisObject as? Resources ?: return@intercept res
            val id = chain.args.firstOrNull() as? Int ?: return@intercept res
            val dp = targetDp(resources, id) ?: return@intercept res
            convert(dp * resources.displayMetrics.density)
        }
        return 1
    }

    private fun targetDp(resources: Resources, id: Int): Float? {
        if (id ushr 24 != 0x7f) return null
        val kind = dimenKindCache.getOrPut(id) {
            val pkg = runCatching { resources.getResourcePackageName(id) }.getOrNull()
            if (pkg != FeatureRegistry.PKG_SYSTEMUI && pkg != FeatureRegistry.PKG_VIVO_SYSTEMUI_PLUGIN) {
                DIMEN_NONE
            } else {
                when (runCatching { resources.getResourceEntryName(id) }.getOrNull()) {
                    "notification_side_paddings" -> DIMEN_SIDE_PADDING
                    "notification_corner_radius",
                    "notification_shadow_radius",
                    "notification_shadow_radius_default",
                    "notification_shadow_radius_mellow",
                    "notification_shadow_radius_sharp",
                    "notification_shadow_radius_smooth",
                    -> DIMEN_CORNER_RADIUS
                    else -> DIMEN_NONE
                }
            }
        }
        return when (kind) {
            DIMEN_SIDE_PADDING -> sidePaddingDp.toFloat()
            DIMEN_CORNER_RADIUS -> cornerRadiusDp.toFloat()
            else -> null
        }
    }

    companion object {
        private const val TAG = "OriginHooks/MaterialNotif"
        private const val DIMEN_NONE = 0
        private const val DIMEN_SIDE_PADDING = 1
        private const val DIMEN_CORNER_RADIUS = 2
        private const val NSSL_CLASS = "com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout"
        private const val OUTLINE_VIEW_CLASS = "com.android.systemui.statusbar.notification.row.ExpandableOutlineView"
        private const val VIVO_CORNER_PICKER_CLASS = "com.vivo.systemui.statusbar.utils.VivoColorAndCornerPicker"
    }
}
