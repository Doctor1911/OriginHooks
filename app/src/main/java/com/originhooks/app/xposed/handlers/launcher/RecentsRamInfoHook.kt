package com.originhooks.app.xposed.handlers.launcher

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.WindowInsets
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Recents Corner RAM Info (`com.bbk.launcher2` + `QuickstepPlugin` / `com.vivo.recents`).
 *
 * Verified across OriginOS 5 (API 35), OriginOS 6 (API 36), and OriginOS 7 (API 37):
 * - `BBKLauncher2` loads `QuickstepPlugin.apk` (`com.vivo.recents`) via unobfuscated
 *   `com.android.quickstep.recents.plugin.RecentsPluginHub`.
 * - Inside `QuickstepPlugin`, `com.vivo.recents.views.RecentsView` and
 *   `com.vivo.recents.actions.RecentsBottomActionsController` share identical unobfuscated
 *   signatures across OS 5 / OS 6 / OS 7.
 * - Positions the badge via `translationX` / `translationY` / `rotation` (matching Vivo's
 *   `SingleLayoutModeBottomActions` so it works identically whether `isRecentsOptEnabled()`
 *   is true or false, and across portrait, landscape, and fixed-landscape modes).
 * - Syncs visibility with `RecentsBottomActionsController` + `RecentsView` gesture state so
 *   the badge NEVER flashes during quick swipe-up-to-home gestures, fades cleanly in/out with
 *   Recents, and refreshes live when apps are swiped away or Clear All is tapped.
 */
class RecentsRamInfoHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_RECENTS_RAM_INFO)
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile private var cleanedUp = false
    @Volatile private var enabled = false
    @Volatile private var position = HookPreferences.RECENTS_RAM_POS_TOP_RIGHT
    @Volatile private var format = HookPreferences.RECENTS_RAM_FMT_USED_TOTAL
    @Volatile private var style = HookPreferences.RECENTS_RAM_STYLE_PILL
    @Volatile private var roundTotal = true
    @Volatile private var colorByLoad = true
    @Volatile private var textSizeSp = HookPreferences.RECENTS_RAM_TEXT_SIZE_DEFAULT
    @Volatile private var bgAlphaPct = HookPreferences.RECENTS_RAM_BG_ALPHA_DEFAULT
    @Volatile private var offsetXDp = HookPreferences.RECENTS_RAM_OFFSET_DEFAULT
    @Volatile private var offsetYDp = HookPreferences.RECENTS_RAM_OFFSET_DEFAULT

    @Volatile private var onPluginClassLoaderDiscovered: ((ClassLoader) -> Unit)? = null

    private val hookedPluginClassLoaders: MutableSet<ClassLoader> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val trackedRecentsViews: MutableSet<ViewGroup> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))
    private val controllers: MutableMap<ViewGroup, BadgeController> =
        Collections.synchronizedMap(WeakHashMap())
    private val bottomCtrlToRecents: MutableMap<Any, WeakReference<ViewGroup>> =
        Collections.synchronizedMap(WeakHashMap())

    // Cached reflection members for QuickstepPlugin classes (cleared on hot reload)
    @Volatile private var rvGestureStateField: Field? = null
    @Volatile private var rvEmptyViewField: Field? = null
    @Volatile private var rvTasksField: Field? = null
    @Volatile private var rvGetTaskLayoutStateMethod: Method? = null
    @Volatile private var rvBottomActionsCtrlField: Field? = null
    @Volatile private var tlsIsPortraitMethod: Method? = null
    @Volatile private var tlsIsHorizontalMethod: Method? = null
    @Volatile private var tlsGetDisplayRotationMethod: Method? = null
    @Volatile private var bacBottomActionsField: Field? = null
    @Volatile private var baseActionsRecentsViewField: Field? = null

    fun setPluginClassLoaderCallback(callback: (ClassLoader) -> Unit) {
        onPluginClassLoaderDiscovered = callback
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun installLauncher(
        launcherClassLoader: ClassLoader,
        savedPluginClassLoaders: Collection<ClassLoader> = emptyList(),
    ) {
        cleanedUp = false
        reloadConfig()
        hookRecentsPluginHub(launcherClassLoader)
        for (savedCl in savedPluginClassLoaders) {
            installPlugin(savedCl)
        }
        probeLiveRecentsPluginHub(launcherClassLoader)
        scheduleLiveViewScan()
    }

    fun installPlugin(pluginClassLoader: ClassLoader) {
        if (cleanedUp) return
        val added = synchronized(hookedPluginClassLoaders) {
            hookedPluginClassLoaders.add(pluginClassLoader)
        }
        if (!added) return

        val rvCls = runCatching {
            Class.forName(CLASS_RECENTS_VIEW, false, pluginClassLoader)
        }.getOrNull() ?: return

        reloadConfig()
        onPluginClassLoaderDiscovered?.invoke(pluginClassLoader)

        val rvHooks = hookRecentsView(rvCls)
        val bacHooks = hookBottomActionsController(pluginClassLoader)
        module.log(
            Log.INFO,
            TAG,
            "Hooked QuickstepPlugin Recents RAM Info (rvHooks=$rvHooks bacHooks=$bacHooks enabled=$enabled)",
        )
        scheduleLiveViewScan()
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            !key.startsWith(PREF_PREFIX)
        ) {
            return
        }
        reloadConfig()
        runOnMain {
            if (cleanedUp) return@runOnMain
            applyConfigToTrackedViews()
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        val snapshotViews = synchronized(trackedRecentsViews) { trackedRecentsViews.toList() }
        val snapshotCtrls = synchronized(controllers) { controllers.values.toList() }
        val teardown = Runnable {
            for (ctrl in snapshotCtrls) {
                runCatching { ctrl.destroy() }
            }
            for (rv in snapshotViews) {
                runCatching { removeAnyTaggedBadge(rv) }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardown.run()
        } else {
            Handler(Looper.getMainLooper()).post(teardown)
        }
        synchronized(trackedRecentsViews) { trackedRecentsViews.clear() }
        synchronized(controllers) { controllers.clear() }
        synchronized(bottomCtrlToRecents) { bottomCtrlToRecents.clear() }
        synchronized(hookedPluginClassLoaders) { hookedPluginClassLoaders.clear() }
        rvGestureStateField = null
        rvEmptyViewField = null
        rvTasksField = null
        rvGetTaskLayoutStateMethod = null
        rvBottomActionsCtrlField = null
        tlsIsPortraitMethod = null
        tlsIsHorizontalMethod = null
        tlsGetDisplayRotationMethod = null
        bacBottomActionsField = null
        baseActionsRecentsViewField = null
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        position = HookPreferences.sanitizeRecentsRamPosition(
            runCatching { prefs.getString(HookPreferences.KEY_RECENTS_RAM_POSITION, null) }.getOrNull(),
        )
        format = HookPreferences.sanitizeRecentsRamFormat(
            runCatching { prefs.getString(HookPreferences.KEY_RECENTS_RAM_FORMAT, null) }.getOrNull(),
        )
        style = HookPreferences.sanitizeRecentsRamStyle(
            runCatching { prefs.getString(HookPreferences.KEY_RECENTS_RAM_STYLE, null) }.getOrNull(),
        )
        roundTotal = runCatching {
            prefs.getBoolean(HookPreferences.KEY_RECENTS_RAM_ROUND_TOTAL, true)
        }.getOrDefault(true)
        colorByLoad = runCatching {
            prefs.getBoolean(HookPreferences.KEY_RECENTS_RAM_COLOR_BY_LOAD, true)
        }.getOrDefault(true)
        textSizeSp = runCatching {
            prefs.getInt(HookPreferences.KEY_RECENTS_RAM_TEXT_SIZE_SP, HookPreferences.RECENTS_RAM_TEXT_SIZE_DEFAULT)
        }.getOrDefault(HookPreferences.RECENTS_RAM_TEXT_SIZE_DEFAULT)
            .coerceIn(HookPreferences.RECENTS_RAM_TEXT_SIZE_MIN, HookPreferences.RECENTS_RAM_TEXT_SIZE_MAX)
        bgAlphaPct = runCatching {
            prefs.getInt(HookPreferences.KEY_RECENTS_RAM_BG_ALPHA, HookPreferences.RECENTS_RAM_BG_ALPHA_DEFAULT)
        }.getOrDefault(HookPreferences.RECENTS_RAM_BG_ALPHA_DEFAULT)
            .coerceIn(HookPreferences.RECENTS_RAM_BG_ALPHA_MIN, HookPreferences.RECENTS_RAM_BG_ALPHA_MAX)
        offsetXDp = runCatching {
            prefs.getInt(HookPreferences.KEY_RECENTS_RAM_OFFSET_X_DP, HookPreferences.RECENTS_RAM_OFFSET_DEFAULT)
        }.getOrDefault(HookPreferences.RECENTS_RAM_OFFSET_DEFAULT)
            .coerceIn(HookPreferences.RECENTS_RAM_OFFSET_X_MIN, HookPreferences.RECENTS_RAM_OFFSET_X_MAX)
        offsetYDp = runCatching {
            prefs.getInt(HookPreferences.KEY_RECENTS_RAM_OFFSET_Y_DP, HookPreferences.RECENTS_RAM_OFFSET_DEFAULT)
        }.getOrDefault(HookPreferences.RECENTS_RAM_OFFSET_DEFAULT)
            .coerceIn(HookPreferences.RECENTS_RAM_OFFSET_Y_MIN, HookPreferences.RECENTS_RAM_OFFSET_Y_MAX)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookRecentsPluginHub(launcherCl: ClassLoader) {
        runCatching {
            val hubCls = Class.forName(CLASS_RECENTS_PLUGIN_HUB, false, launcherCl)
            var hooked = 0
            for (method in hubCls.declaredMethods) {
                when (method.name) {
                    "onPluginLoaded" -> {
                        if (method.isBridge || method.isSynthetic || method.parameterCount < 1) continue
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    val plugin = runCatching { chain.getArg(0) }.getOrNull()
                                    val pluginCl = plugin?.javaClass?.classLoader
                                    if (pluginCl != null && pluginCl != launcherCl) {
                                        installPlugin(pluginCl)
                                    }
                                }
                                res
                            }
                        hooked++
                    }

                    "onPluginUnloaded" -> {
                        if (method.isBridge || method.isSynthetic) continue
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp) {
                                    runOnMain { teardownAllBadges() }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked RecentsPluginHub ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "RecentsPluginHub hook skipped: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun probeLiveRecentsPluginHub(launcherCl: ClassLoader) {
        runCatching {
            val hubCls = Class.forName(CLASS_RECENTS_PLUGIN_HUB, false, launcherCl)
            val sInstanceField = findFieldInHierarchy(hubCls, "sInstance") ?: return@runCatching
            val hub = sInstanceField.get(null) ?: return@runCatching
            val pluginField = findFieldInHierarchy(hubCls, "mRecentsPlugin") ?: return@runCatching
            val plugin = pluginField.get(hub) ?: return@runCatching
            val pluginCl = plugin.javaClass.classLoader
            if (pluginCl != null && pluginCl != launcherCl) {
                installPlugin(pluginCl)
            }
        }
    }

    private fun hookRecentsView(rvCls: Class<*>): Int {
        var hooked = 0
        for (method in rvCls.declaredMethods) {
            if (method.isBridge || method.isSynthetic) continue
            when (method.name) {
                "onAttachedToWindow" -> if (method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                (chain.thisObject as? ViewGroup)?.let { registerRecentsView(it) }
                            }
                            res
                        }
                    hooked++
                }

                "onDetachedFromWindow" -> if (method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp) {
                                (chain.thisObject as? ViewGroup)?.let { detachRecentsView(it) }
                            }
                            chain.proceed()
                        }
                    hooked++
                }

                "onLayout" -> if (method.parameterCount == 5) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                (chain.thisObject as? ViewGroup)?.let { repositionBadge(it) }
                            }
                            res
                        }
                    hooked++
                }

                "onLayoutCompleted" -> if (method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                (chain.thisObject as? ViewGroup)?.let { repositionBadge(it) }
                            }
                            res
                        }
                    hooked++
                }

                "onConfigurationChanged" -> if (method.parameterCount == 1) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                (chain.thisObject as? ViewGroup)?.let { rv ->
                                    controllers[rv]?.applyStyle()
                                    repositionBadge(rv)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "showActionButtons" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                val anim = chain.getArg(0) as? Boolean ?: true
                                if (rv != null) showBadge(rv, anim)
                            }
                            res
                        }
                    hooked++
                }

                "dismissActionButtons" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val rv = chain.thisObject as? ViewGroup
                                val anim = chain.getArg(0) as? Boolean ?: false
                                if (rv != null && !isRecentsShowingEmptyState(rv)) {
                                    hideBadge(rv, anim)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "showEmptyView" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                val anim = chain.getArg(0) as? Boolean ?: true
                                if (rv != null && rv.visibility == View.VISIBLE) {
                                    showBadge(rv, anim)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "showEmptyViewIfNeeded" -> if (method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                if (rv != null && rv.visibility == View.VISIBLE && isEmptyViewVisible(rv)) {
                                    showBadge(rv, anim = true)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "dismissEmptyView" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val rv = chain.thisObject as? ViewGroup
                                val anim = chain.getArg(0) as? Boolean ?: false
                                if (rv != null && isTasksListEmpty(rv)) {
                                    hideBadge(rv, anim)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "enterStandardRecents" -> {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                if (rv != null && rv.visibility == View.VISIBLE && isRecentsActiveState(rv)) {
                                    showBadge(rv, anim = true)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "onEnterStandardRecentsCompletely" -> {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                if (rv != null && rv.visibility == View.VISIBLE) {
                                    showBadge(rv, anim = true)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "onForceEnterRecents" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                val enter = chain.getArg(0) as? Boolean ?: false
                                if (rv != null && enter && rv.visibility == View.VISIBLE) {
                                    showBadge(rv, anim = false)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "resetRecents", "startHome", "onEnterHome" -> {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (!cleanedUp) {
                                (chain.thisObject as? ViewGroup)?.let { hideBadge(it, anim = false) }
                            }
                            chain.proceed()
                        }
                    hooked++
                }

                "setVisibility" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Int::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val vis = chain.getArg(0) as? Int ?: View.GONE
                                val rv = chain.thisObject as? ViewGroup
                                if (rv != null && vis != View.VISIBLE) {
                                    hideBadge(rv, anim = false)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "onTaskMenuShowOrHide" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = chain.thisObject as? ViewGroup
                                val showMenu = chain.getArg(0) as? Boolean ?: false
                                if (rv != null) controllers[rv]?.setBehindMenu(showMenu)
                            }
                            res
                        }
                    hooked++
                }

                "setIsLaunchTaskAnimRunning" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val launching = chain.getArg(0) as? Boolean ?: false
                                val rv = chain.thisObject as? ViewGroup
                                if (rv != null) {
                                    controllers[rv]?.setMaterialSuppressed(launching)
                                    if (launching) {
                                        hideBadge(rv, anim = true)
                                    }
                                }
                            }
                            res
                        }
                    hooked++
                }

                "removeTask", "removeTasks", "dismissAllTasks", "onActionTrigger" -> {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                (chain.thisObject as? ViewGroup)?.let { schedulePostCleanRefresh(it) }
                            }
                            res
                        }
                    hooked++
                }
            }
        }
        return hooked
    }

    private fun hookBottomActionsController(pluginCl: ClassLoader): Int {
        val bacCls = runCatching {
            Class.forName(CLASS_BOTTOM_ACTIONS_CTRL, false, pluginCl)
        }.getOrNull() ?: return 0

        var hooked = 0
        for (ctor in bacCls.declaredConstructors) {
            if (ctor.parameterCount == 1) {
                ctor.isAccessible = true
                module.hook(ctor)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            val ctrlObj = chain.thisObject
                            val rv = chain.getArg(0) as? ViewGroup
                            if (ctrlObj != null && rv != null) {
                                bottomCtrlToRecents[ctrlObj] = WeakReference(rv)
                                registerRecentsView(rv)
                            }
                        }
                        res
                    }
                hooked++
            }
        }

        for (method in bacCls.declaredMethods) {
            if (method.isBridge || method.isSynthetic) continue
            when (method.name) {
                "show" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = resolveRecentsViewFromBottomCtrl(chain.thisObject)
                                val anim = chain.getArg(0) as? Boolean ?: true
                                if (rv != null) showBadge(rv, anim)
                            }
                            res
                        }
                    hooked++
                }

                "dismiss" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                val rv = resolveRecentsViewFromBottomCtrl(chain.thisObject)
                                val anim = chain.getArg(0) as? Boolean ?: false
                                if (rv != null && !isRecentsShowingEmptyState(rv)) {
                                    hideBadge(rv, anim)
                                }
                            }
                            res
                        }
                    hooked++
                }

                "getAnimation" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val animator = res as? Animator
                            if (!cleanedUp && animator != null) {
                                val show = chain.getArg(0) as? Boolean ?: false
                                val rv = resolveRecentsViewFromBottomCtrl(chain.thisObject)
                                if (rv != null) {
                                    val rvRef = WeakReference(rv)
                                    animator.addListener(object : AnimatorListenerAdapter() {
                                        override fun onAnimationStart(animation: Animator) {
                                            if (cleanedUp) return
                                            val target = rvRef.get() ?: return
                                            if (show) {
                                                if (enabled) showBadge(target, anim = true)
                                            } else {
                                                hideBadge(target, anim = true)
                                            }
                                        }
                                    })
                                }
                            }
                            res
                        }
                    hooked++
                }

                "getAnimationForDragView" -> if (method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val animator = res as? Animator
                            if (!cleanedUp && animator != null) {
                                val rv = resolveRecentsViewFromBottomCtrl(chain.thisObject)
                                if (rv != null) {
                                    val rvRef = WeakReference(rv)
                                    animator.addListener(object : AnimatorListenerAdapter() {
                                        override fun onAnimationStart(animation: Animator) {
                                            if (cleanedUp) return
                                            rvRef.get()?.let { hideBadge(it, anim = true) }
                                        }
                                    })
                                }
                            }
                            res
                        }
                    hooked++
                }

                "relayout" -> if (method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                resolveRecentsViewFromBottomCtrl(chain.thisObject)?.let { repositionBadge(it) }
                            }
                            res
                        }
                    hooked++
                }

                "onTaskMenuShowOrHide" -> if (method.parameterCount == 1 &&
                    method.parameterTypes[0] == Boolean::class.javaPrimitiveType
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp && enabled) {
                                val rv = resolveRecentsViewFromBottomCtrl(chain.thisObject)
                                val showMenu = chain.getArg(0) as? Boolean ?: false
                                if (rv != null) controllers[rv]?.setBehindMenu(showMenu)
                            }
                            res
                        }
                    hooked++
                }
            }
        }
        return hooked
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun scheduleLiveViewScan() {
        runOnMain {
            if (cleanedUp) return@runOnMain
            scanWindowManagerForRecentsViews()
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun scanWindowManagerForRecentsViews() {
        runCatching {
            val wmgCls = Class.forName("android.view.WindowManagerGlobal")
            val wmg = wmgCls.getMethod("getInstance").invoke(null) ?: return@runCatching
            val viewsField = wmgCls.getDeclaredField("mViews").apply { isAccessible = true }
            val views = (viewsField.get(wmg) as? List<*>)?.toList() ?: return@runCatching
            for (root in views) {
                val v = root as? View ?: continue
                findRecentsViewsRecursive(v)
            }
        }
    }

    private fun findRecentsViewsRecursive(view: View) {
        if (view is ViewGroup && view.javaClass.name == CLASS_RECENTS_VIEW) {
            installPlugin(view.javaClass.classLoader ?: return)
            registerRecentsView(view)
            return
        }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findRecentsViewsRecursive(view.getChildAt(i))
            }
        }
    }

    private fun registerRecentsView(rv: ViewGroup) {
        trackedRecentsViews.add(rv)
        runCatching {
            val ctrlField = rvBottomActionsCtrlField
                ?: findFieldInHierarchy(rv.javaClass, "mBottomActionsController")?.also { rvBottomActionsCtrlField = it }
            val bac = ctrlField?.get(rv)
            if (bac != null) {
                bottomCtrlToRecents[bac] = WeakReference(rv)
            }
        }
        if (enabled) {
            val ctrl = ensureController(rv)
            if (rv.visibility == View.VISIBLE && (isRecentsActiveState(rv) || isEmptyViewVisible(rv))) {
                ctrl.show(anim = false)
            }
        } else {
            removeAnyTaggedBadge(rv)
        }
    }

    private fun detachRecentsView(rv: ViewGroup) {
        trackedRecentsViews.remove(rv)
        controllers.remove(rv)?.destroy()
    }

    private fun teardownAllBadges() {
        val snapshotCtrls = synchronized(controllers) { controllers.values.toList() }
        synchronized(controllers) { controllers.clear() }
        for (ctrl in snapshotCtrls) {
            runCatching { ctrl.destroy() }
        }
        val snapshotViews = synchronized(trackedRecentsViews) { trackedRecentsViews.toList() }
        for (rv in snapshotViews) {
            runCatching { removeAnyTaggedBadge(rv) }
        }
    }

    private fun applyConfigToTrackedViews() {
        val snapshotViews = synchronized(trackedRecentsViews) { trackedRecentsViews.toList() }
        if (!enabled) {
            teardownAllBadges()
            return
        }
        for (rv in snapshotViews) {
            if (!rv.isAttachedToWindow) continue
            val ctrl = ensureController(rv)
            ctrl.applyStyle()
            ctrl.refreshNow(animateBar = false)
            ctrl.reposition()
            if (rv.visibility == View.VISIBLE && (isRecentsActiveState(rv) || isEmptyViewVisible(rv))) {
                ctrl.show(anim = false)
            }
        }
    }

    private fun ensureController(rv: ViewGroup): BadgeController {
        controllers[rv]?.let { return it }
        removeAnyTaggedBadge(rv)
        val created = BadgeController(rv)
        controllers[rv] = created
        return created
    }

    private fun showBadge(rv: ViewGroup, anim: Boolean) {
        if (!enabled || cleanedUp) return
        trackedRecentsViews.add(rv)
        val ctrl = ensureController(rv)
        ctrl.show(anim)
    }

    private fun hideBadge(rv: ViewGroup, anim: Boolean) {
        controllers[rv]?.hide(anim)
    }

    private fun repositionBadge(rv: ViewGroup) {
        controllers[rv]?.reposition()
    }

    private fun schedulePostCleanRefresh(rv: ViewGroup) {
        controllers[rv]?.scheduleBurstRefresh()
    }

    private fun removeAnyTaggedBadge(rv: ViewGroup) {
        for (i in rv.childCount - 1 downTo 0) {
            val child = rv.getChildAt(i)
            if (child?.tag == BADGE_TAG) {
                runCatching { rv.removeViewAt(i) }
            }
        }
    }

    private fun resolveRecentsViewFromBottomCtrl(ctrlObj: Any?): ViewGroup? {
        if (ctrlObj == null) return null
        bottomCtrlToRecents[ctrlObj]?.get()?.let { return it }
        return runCatching {
            val baField = bacBottomActionsField
                ?: findFieldInHierarchy(ctrlObj.javaClass, "mBottomActions")?.also { bacBottomActionsField = it }
            val ba = baField?.get(ctrlObj) ?: return@runCatching null
            val rvField = baseActionsRecentsViewField
                ?: findFieldInHierarchy(ba.javaClass, "mRecentsView")?.also { baseActionsRecentsViewField = it }
            val rv = rvField?.get(ba) as? ViewGroup ?: return@runCatching null
            bottomCtrlToRecents[ctrlObj] = WeakReference(rv)
            rv
        }.getOrNull()
    }

    private fun readGestureState(rv: ViewGroup): Int = runCatching {
        val f = rvGestureStateField
            ?: findFieldInHierarchy(rv.javaClass, "mGestureState")?.also { rvGestureStateField = it }
        f?.getInt(rv) ?: -1
    }.getOrDefault(-1)

    private fun isRecentsActiveState(rv: ViewGroup): Boolean {
        val gs = readGestureState(rv)
        return gs == GESTURE_STATE_RECENTS || gs == GESTURE_STATE_RECENTS_COMPLETE
    }

    private fun isEmptyViewVisible(rv: ViewGroup): Boolean = runCatching {
        val f = rvEmptyViewField
            ?: findFieldInHierarchy(rv.javaClass, "mEmptyView")?.also { rvEmptyViewField = it }
        val emptyView = f?.get(rv) as? View
        emptyView != null && emptyView.visibility == View.VISIBLE
    }.getOrDefault(false)

    private fun isTasksListEmpty(rv: ViewGroup): Boolean = runCatching {
        val f = rvTasksField
            ?: findFieldInHierarchy(rv.javaClass, "mTasks")?.also { rvTasksField = it }
        val list = f?.get(rv) as? Collection<*>
        list != null && list.isEmpty()
    }.getOrDefault(false)

    private fun isRecentsShowingEmptyState(rv: ViewGroup): Boolean {
        if (rv.visibility != View.VISIBLE) return false
        if (isEmptyViewVisible(rv)) return true
        return isRecentsActiveState(rv) && isTasksListEmpty(rv)
    }

    private fun readLayoutInfo(rv: ViewGroup): LayoutInfo {
        val defaultPortrait = rv.resources.configuration.orientation != Configuration.ORIENTATION_LANDSCAPE
        return runCatching {
            val getter = rvGetTaskLayoutStateMethod
                ?: rv.javaClass.getMethod("getTaskLayoutState").also { rvGetTaskLayoutStateMethod = it }
            val tls = getter.invoke(rv) ?: return@runCatching LayoutInfo(defaultPortrait, true, 0)
            val isPortM = tlsIsPortraitMethod
                ?: tls.javaClass.getMethod("isActivityPortrait").also { tlsIsPortraitMethod = it }
            val isHorizM = tlsIsHorizontalMethod
                ?: tls.javaClass.getMethod("isLayoutHorizontal").also { tlsIsHorizontalMethod = it }
            val rotM = tlsGetDisplayRotationMethod
                ?: tls.javaClass.getMethod("getDisplayRotation").also { tlsGetDisplayRotationMethod = it }
            LayoutInfo(
                isPortrait = (isPortM.invoke(tls) as? Boolean) ?: defaultPortrait,
                isHorizontal = (isHorizM.invoke(tls) as? Boolean) ?: true,
                displayRotation = (rotM.invoke(tls) as? Int) ?: 0,
            )
        }.getOrDefault(LayoutInfo(defaultPortrait, true, 0))
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private data class LayoutInfo(
        val isPortrait: Boolean,
        val isHorizontal: Boolean,
        val displayRotation: Int,
    )

    private data class RamSnapshot(
        val displayText: String,
        val usedFraction: Float,
        val usedPct: Int,
    )

    private fun readRamSnapshot(context: Context): RamSnapshot {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        if (am != null) {
            runCatching { am.getMemoryInfo(mi) }
        }
        val totalBytes = mi.totalMem.coerceAtLeast(1L)
        val availBytes = mi.availMem.coerceIn(0L, totalBytes)
        val exactTotalGb = totalBytes / GIB_BYTES
        val availGb = availBytes / GIB_BYTES

        val displayTotalGb: Double
        val displayUsedGb: Double
        val totalStr: String
        if (roundTotal) {
            val marketed = snapToMarketedRamGb(exactTotalGb)
            displayTotalGb = marketed.toDouble()
            displayUsedGb = (displayTotalGb - availGb).coerceIn(0.0, displayTotalGb)
            totalStr = marketed.toString()
        } else {
            displayTotalGb = exactTotalGb
            displayUsedGb = ((totalBytes - availBytes).coerceAtLeast(0L)) / GIB_BYTES
            totalStr = String.format(Locale.US, "%.1f", displayTotalGb)
        }

        val usedFraction = (displayUsedGb / displayTotalGb).toFloat().coerceIn(0f, 1f)
        val usedPct = (usedFraction * 100f).roundToInt().coerceIn(0, 100)
        val usedStr = String.format(Locale.US, "%.1f", displayUsedGb)
        val availStr = String.format(Locale.US, "%.1f", availGb.coerceIn(0.0, displayTotalGb))

        val text = when (format) {
            HookPreferences.RECENTS_RAM_FMT_USED_TOTAL_PCT -> "$usedStr / $totalStr GB · $usedPct%"
            HookPreferences.RECENTS_RAM_FMT_RAM_USED_TOTAL -> "RAM $usedStr / $totalStr GB"
            HookPreferences.RECENTS_RAM_FMT_FREE_TOTAL -> "${localizedFreePrefix()} $availStr / $totalStr GB"
            else -> "$usedStr / $totalStr GB"
        }
        return RamSnapshot(displayText = text, usedFraction = usedFraction, usedPct = usedPct)
    }

    private inner class BadgeController(private val recentsView: ViewGroup) {
        private val ctx: Context = recentsView.context
        private val root: LinearLayout = LinearLayout(ctx)
        private val topRow: LinearLayout = LinearLayout(ctx)
        private val dotView: View = View(ctx)
        private val labelView: TextView = TextView(ctx)
        private val barTrack: FrameLayout = FrameLayout(ctx)
        private val barFill: View = View(ctx)

        private val glassBg = GlassCapsuleDrawable()
        private val dotBg = GradientDrawable()
        private val trackBg = GradientDrawable()
        private val fillBg = GradientDrawable()

        private var barAnimator: ValueAnimator? = null
        private var alphaAnimator: ValueAnimator? = null
        private var currentBarFraction = 0f
        private var hasNativeMaterial = false
        private var lastAppliedRadiusPx = -1f
        private var showing = false
        private var lastRefreshMs = 0L
        private var destroyed = false

        private val layoutListener = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (!destroyed && ((r - l) != (or - ol) || (b - t) != (ob - ot))) {
                updateNativeCornerRadiusIfNeeded()
                root.invalidateOutline()
                reposition()
            }
        }

        private val periodicRefresh = object : Runnable {
            override fun run() {
                if (destroyed || cleanedUp || !enabled || !showing || !recentsView.isAttachedToWindow) {
                    return
                }
                if (recentsView.visibility != View.VISIBLE) {
                    hide(anim = false)
                    return
                }
                refreshNow(animateBar = true)
                mainHandler.postDelayed(this, REFRESH_INTERVAL_MS)
            }
        }

        private val burstRefresh1 = Runnable {
            if (!destroyed && !cleanedUp && enabled && showing) refreshNow(animateBar = true)
        }
        private val burstRefresh2 = Runnable {
            if (!destroyed && !cleanedUp && enabled && showing) refreshNow(animateBar = true)
        }
        private val burstRefresh3 = Runnable {
            if (!destroyed && !cleanedUp && enabled && showing) refreshNow(animateBar = true)
        }

        init {
            root.tag = BADGE_TAG
            root.orientation = LinearLayout.VERTICAL
            root.gravity = Gravity.CENTER_HORIZONTAL
            root.isClickable = false
            root.isFocusable = false
            root.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
            // Keep INVISIBLE (not GONE) when hidden so RecentsView pre-measures exact size before fade-in
            root.visibility = View.INVISIBLE
            root.alpha = 0f
            root.translationZ = 2f
            root.clipToOutline = true
            root.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val w = view.width
                    val h = view.height
                    if (w <= 0 || h <= 0) return
                    outline.setRoundRect(0, 0, w, h, computeCornerRadiusPx(h))
                }
            }

            topRow.orientation = LinearLayout.HORIZONTAL
            topRow.gravity = Gravity.CENTER_VERTICAL

            dotBg.shape = GradientDrawable.OVAL
            dotView.background = dotBg

            labelView.maxLines = 1
            labelView.includeFontPadding = false
            labelView.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            labelView.fontFeatureSettings = "tnum"

            topRow.addView(dotView)
            topRow.addView(labelView)
            root.addView(
                topRow,
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )

            trackBg.shape = GradientDrawable.RECTANGLE
            barTrack.background = trackBg
            barTrack.clipToOutline = true
            fillBg.shape = GradientDrawable.RECTANGLE
            barFill.background = fillBg
            barFill.pivotX = 0f
            barFill.scaleX = 0.04f
            barTrack.addView(
                barFill,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ),
            )
            root.addView(barTrack)

            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START,
            )
            recentsView.addView(root, lp)
            root.addOnLayoutChangeListener(layoutListener)

            applyStyle()
            refreshNow(animateBar = false)
            reposition()
        }

        private fun computeCornerRadiusPx(heightPx: Int): Float =
            if (style == HookPreferences.RECENTS_RAM_STYLE_PROGRESS) {
                dpF(14f).coerceAtMost((heightPx * 0.5f).coerceAtLeast(dpF(12f)))
            } else {
                (heightPx * 0.5f).coerceAtLeast(dpF(15f))
            }

        private fun updateNativeCornerRadiusIfNeeded() {
            if (!hasNativeMaterial || destroyed) return
            val h = root.height.takeIf { it > 0 } ?: root.measuredHeight
            if (h <= 0) return
            val r = computeCornerRadiusPx(h)
            if (kotlin.math.abs(r - lastAppliedRadiusPx) > 0.5f) {
                lastAppliedRadiusPx = r
                VivoMaterialBridge.setCornerRadius(root, r)
            }
        }

        fun applyStyle() {
            if (destroyed) return
            val isPill = style == HookPreferences.RECENTS_RAM_STYLE_PILL
            val isProgress = style == HookPreferences.RECENTS_RAM_STYLE_PROGRESS
            val isMinimal = style == HookPreferences.RECENTS_RAM_STYLE_MINIMAL

            labelView.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp.toFloat())
            labelView.setTextColor(Color.WHITE)

            val dotSize = dp(if (isMinimal) 5f else 6f)
            val dotLp = LinearLayout.LayoutParams(dotSize, dotSize).apply {
                marginEnd = dp(6f)
            }
            dotView.layoutParams = dotLp
            dotView.visibility = if (isProgress) View.GONE else View.VISIBLE

            // Reset native material before re-applying
            if (hasNativeMaterial) {
                VivoMaterialBridge.clear(root)
                hasNativeMaterial = false
                lastAppliedRadiusPx = -1f
            }

            if (isMinimal) {
                root.clipToOutline = false
                root.background = null
                root.setPadding(dp(4f), dp(2f), dp(4f), dp(2f))
                labelView.setShadowLayer(dpF(3.5f), 0f, dpF(1f), 0xB3000000.toInt())
            } else {
                root.clipToOutline = true
                // Subtle shadow keeps crisp white legibility over bright wallpapers even inside glass
                labelView.setShadowLayer(dpF(2f), 0f, dpF(0.6f), 0x4D000000)

                val padH = dp(13f)
                val padV = dp(if (isProgress) 6.5f else 7f)
                root.setPadding(padH, padV, padH, padV)

                val radiusPx = computeCornerRadiusPx(
                    root.height.takeIf { it > 0 } ?: root.measuredHeight.takeIf { it > 0 } ?: dp(32f),
                )
                val wantsGlass = bgAlphaPct > 0
                val nativeApplied = if (wantsGlass && isRealtimeBlurEnabled(ctx)) {
                    VivoMaterialBridge.applyFrostedGlass(
                        view = root,
                        cornerRadiusPx = radiusPx,
                        alphaScale = (bgAlphaPct / 48f).coerceIn(0.15f, 1.85f),
                        currentAlpha = root.alpha,
                    )
                } else {
                    false
                }
                hasNativeMaterial = nativeApplied
                if (nativeApplied) {
                    lastAppliedRadiusPx = radiusPx
                }

                glassBg.configure(
                    strokeWidthPx = dpF(1.1f).coerceAtLeast(1.5f),
                    fixedRadiusPx = if (isProgress) dpF(14f) else -1f,
                    alphaPct = bgAlphaPct,
                    nativeBlurActive = nativeApplied,
                )
                root.background = glassBg
                root.invalidateOutline()
            }

            if (isProgress) {
                val trackH = dp(2.5f).coerceAtLeast(2)
                trackBg.cornerRadius = trackH / 2f
                trackBg.setColor(0x47FFFFFF)
                fillBg.cornerRadius = trackH / 2f
                val trackLp = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    trackH,
                ).apply {
                    topMargin = dp(4.5f)
                }
                barTrack.layoutParams = trackLp
                barTrack.visibility = View.VISIBLE
            } else {
                barTrack.visibility = View.GONE
            }

            // Re-apply accent color with current fraction
            updateAccentColors(currentBarFraction)
            if (isPill || isProgress || isMinimal) {
                root.requestLayout()
            }
        }

        fun refreshNow(animateBar: Boolean) {
            if (destroyed) return
            lastRefreshMs = System.currentTimeMillis()
            val snap = readRamSnapshot(ctx)
            val textChanged = labelView.text?.toString() != snap.displayText
            if (textChanged) {
                labelView.text = snap.displayText
            }
            updateAccentColors(snap.usedFraction)
            if (style == HookPreferences.RECENTS_RAM_STYLE_PROGRESS) {
                animateBarTo(snap.usedFraction, animateBar)
            } else {
                currentBarFraction = snap.usedFraction
            }
            if (textChanged) {
                reposition()
            }
        }

        private fun updateAccentColors(usedFraction: Float) {
            val accent = if (colorByLoad) {
                when {
                    usedFraction >= 0.85f -> COLOR_LOAD_HIGH
                    usedFraction >= 0.70f -> COLOR_LOAD_MID
                    else -> COLOR_LOAD_LOW
                }
            } else {
                COLOR_ACCENT_NEUTRAL
            }
            dotBg.setColor(accent)
            fillBg.setColor(accent)
        }

        private fun animateBarTo(target: Float, animate: Boolean) {
            barAnimator?.cancel()
            val clamped = target.coerceIn(0.04f, 1f)
            if (!animate || barTrack.width <= 0) {
                currentBarFraction = clamped
                applyBarFillWidth(clamped)
                return
            }
            val start = currentBarFraction.coerceIn(0f, 1f)
            barAnimator = ValueAnimator.ofFloat(start, clamped).apply {
                duration = 280L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    if (destroyed) return@addUpdateListener
                    val v = anim.animatedValue as Float
                    currentBarFraction = v
                    applyBarFillWidth(v)
                }
                start()
            }
        }

        private fun applyBarFillWidth(fraction: Float) {
            barFill.pivotX = 0f
            barFill.scaleX = fraction.coerceIn(0.04f, 1f)
        }

        private fun setCombinedAlpha(a: Float) {
            val clamped = a.coerceIn(0f, 1f)
            root.alpha = clamped
            if (hasNativeMaterial) {
                VivoMaterialBridge.setAlpha(root, clamped)
            }
        }

        fun setMaterialSuppressed(suppressed: Boolean) {
            if (!destroyed && hasNativeMaterial) {
                VivoMaterialBridge.setUpdateSuppressed(root, suppressed)
            }
        }

        fun show(anim: Boolean) {
            if (destroyed || cleanedUp || !enabled) return
            if (root.parent !== recentsView) {
                runCatching { (root.parent as? ViewGroup)?.removeView(root) }
                val lp = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.TOP or Gravity.START,
                )
                runCatching { recentsView.addView(root, lp) }
            }
            val now = System.currentTimeMillis()
            if (!showing || now - lastRefreshMs > 400L) {
                refreshNow(animateBar = showing)
            }
            reposition()
            updateNativeCornerRadiusIfNeeded()
            val wasShowing = showing
            showing = true

            alphaAnimator?.cancel()
            alphaAnimator = null
            root.animate().cancel()
            root.visibility = View.VISIBLE
            if (hasNativeMaterial) {
                VivoMaterialBridge.setUpdateSuppressed(root, false)
            }
            if (!anim) {
                setCombinedAlpha(1f)
            } else if (!wasShowing || root.alpha < 0.99f) {
                val startAlpha = root.alpha.coerceIn(0f, 1f)
                alphaAnimator = ValueAnimator.ofFloat(startAlpha, 1f).apply {
                    duration = SHOW_ANIM_MS
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { va ->
                        if (!destroyed) setCombinedAlpha(va.animatedValue as Float)
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (!destroyed && showing) {
                                setCombinedAlpha(1f)
                            }
                        }
                    })
                    start()
                }
            }

            mainHandler.removeCallbacks(periodicRefresh)
            mainHandler.postDelayed(periodicRefresh, REFRESH_INTERVAL_MS)
        }

        fun hide(anim: Boolean) {
            if (destroyed) return
            val wasShowing = showing
            showing = false
            mainHandler.removeCallbacks(periodicRefresh)
            mainHandler.removeCallbacks(burstRefresh1)
            mainHandler.removeCallbacks(burstRefresh2)
            mainHandler.removeCallbacks(burstRefresh3)

            if (!wasShowing && root.visibility != View.VISIBLE && root.alpha == 0f) return
            alphaAnimator?.cancel()
            alphaAnimator = null
            root.animate().cancel()
            if (!anim) {
                setCombinedAlpha(0f)
                root.visibility = View.INVISIBLE
            } else {
                val startAlpha = root.alpha.coerceIn(0f, 1f)
                alphaAnimator = ValueAnimator.ofFloat(startAlpha, 0f).apply {
                    duration = HIDE_ANIM_MS
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { va ->
                        if (!destroyed) setCombinedAlpha(va.animatedValue as Float)
                    }
                    addListener(object : AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: Animator) {
                            if (!destroyed && !showing) {
                                root.visibility = View.INVISIBLE
                            }
                        }
                    })
                    start()
                }
            }
        }

        fun setBehindMenu(behind: Boolean) {
            if (destroyed) return
            root.translationZ = if (behind) -1f else 2f
        }

        fun scheduleBurstRefresh() {
            if (destroyed || cleanedUp || !enabled) return
            mainHandler.removeCallbacks(burstRefresh1)
            mainHandler.removeCallbacks(burstRefresh2)
            mainHandler.removeCallbacks(burstRefresh3)
            mainHandler.postDelayed(burstRefresh1, 260L)
            mainHandler.postDelayed(burstRefresh2, 750L)
            mainHandler.postDelayed(burstRefresh3, 1450L)
        }

        fun reposition() {
            if (destroyed) return
            val rvW = recentsView.measuredWidth.takeIf { it > 0 } ?: recentsView.width
            val rvH = recentsView.measuredHeight.takeIf { it > 0 } ?: recentsView.height
            if (rvW <= 0 || rvH <= 0) return

            var bw = root.measuredWidth
            var bh = root.measuredHeight
            if (bw <= 0 || bh <= 0) {
                val spec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
                root.measure(spec, spec)
                bw = root.measuredWidth
                bh = root.measuredHeight
            }
            if (bw <= 0 || bh <= 0) return

            if (style == HookPreferences.RECENTS_RAM_STYLE_PROGRESS) {
                applyBarFillWidth(currentBarFraction)
            }

            val layoutInfo = readLayoutInfo(recentsView)
            val offX = dpF(offsetXDp.toFloat())
            val offY = dpF(offsetYDp.toFloat())

            // Fixed-landscape (Launcher stays portrait while active task is landscape)
            if (layoutInfo.isPortrait && !layoutInfo.isHorizontal &&
                (layoutInfo.displayRotation == 1 || layoutInfo.displayRotation == 3)
            ) {
                positionFixedLandscape(rvW, rvH, bw, bh, layoutInfo.displayRotation, offX, offY)
                return
            }

            val insets = readInsets(recentsView)
            val sideMargin = dpF(16f)
            val topBaseY = insets.top + dpF(8f)
            val isRight = position == HookPreferences.RECENTS_RAM_POS_TOP_RIGHT ||
                position == HookPreferences.RECENTS_RAM_POS_BOTTOM_RIGHT
            val isBottom = position == HookPreferences.RECENTS_RAM_POS_BOTTOM_RIGHT ||
                position == HookPreferences.RECENTS_RAM_POS_BOTTOM_LEFT

            var tx = if (isRight) {
                rvW - insets.right - sideMargin - bw + offX
            } else {
                insets.left + sideMargin + offX
            }

            var ty: Float
            if (!isBottom) {
                ty = topBaseY + offY
            } else {
                val anchor = findBottomActionAnchor(rvH)
                if (anchor != null) {
                    val anchorCenterY = anchor.translationY + anchor.height * 0.5f
                    ty = anchorCenterY - bh * 0.5f + offY
                    val gap = dpF(8f)
                    if (isRight) {
                        val anchorRight = anchor.translationX + anchor.width
                        if (tx < anchorRight + gap) {
                            ty = anchor.translationY - bh - dpF(10f) + offY
                        }
                    } else {
                        val anchorLeft = anchor.translationX
                        if (tx + bw > anchorLeft - gap) {
                            ty = anchor.translationY - bh - dpF(10f) + offY
                        }
                    }
                } else {
                    ty = rvH - insets.bottom - dpF(44f) - bh + offY
                }
            }

            val clampPad = dpF(4f)
            tx = tx.coerceIn(clampPad, (rvW - bw - clampPad).coerceAtLeast(clampPad))
            ty = ty.coerceIn(clampPad, (rvH - bh - clampPad).coerceAtLeast(clampPad))

            root.pivotX = bw * 0.5f
            root.pivotY = bh * 0.5f
            root.rotation = 0f
            root.translationX = (tx - root.left).roundToInt().toFloat()
            root.translationY = (ty - root.top).roundToInt().toFloat()
        }

        private fun positionFixedLandscape(
            rvW: Int,
            rvH: Int,
            bw: Int,
            bh: Int,
            displayRotation: Int,
            offX: Float,
            offY: Float,
        ) {
            val edgeMargin = dpF(16f)
            val topBottomPad = dpF(18f)
            val isRight = position == HookPreferences.RECENTS_RAM_POS_TOP_RIGHT ||
                position == HookPreferences.RECENTS_RAM_POS_BOTTOM_RIGHT
            val isBottom = position == HookPreferences.RECENTS_RAM_POS_BOTTOM_RIGHT ||
                position == HookPreferences.RECENTS_RAM_POS_BOTTOM_LEFT

            val visualHalfW = bh * 0.5f
            val visualHalfH = bw * 0.5f
            val cx: Float
            val cy: Float
            val rot: Float
            if (displayRotation == 1) {
                // Visual top is physical right (X = rvW), visual right is physical bottom (Y = rvH)
                rot = 90f
                cx = if (isBottom) {
                    topBottomPad + visualHalfW - offY
                } else {
                    rvW - topBottomPad - visualHalfW - offY
                }
                cy = if (isRight) {
                    rvH - edgeMargin - visualHalfH + offX
                } else {
                    edgeMargin + visualHalfH + offX
                }
            } else {
                // displayRotation == 3: visual top is physical left (X = 0), visual right is physical top (Y = 0)
                rot = 270f
                cx = if (isBottom) {
                    rvW - topBottomPad - visualHalfW + offY
                } else {
                    topBottomPad + visualHalfW + offY
                }
                cy = if (isRight) {
                    edgeMargin + visualHalfH - offX
                } else {
                    rvH - edgeMargin - visualHalfH - offX
                }
            }

            root.pivotX = bw * 0.5f
            root.pivotY = bh * 0.5f
            root.rotation = rot
            root.translationX = (cx - bw * 0.5f).roundToInt().toFloat()
            root.translationY = (cy - bh * 0.5f).roundToInt().toFloat()
        }

        private fun findBottomActionAnchor(rvH: Int): View? {
            var best: View? = null
            var bestBottom = 0f
            for (i in 0 until recentsView.childCount) {
                val child = recentsView.getChildAt(i) ?: continue
                if (child === root || child.tag == BADGE_TAG) continue
                if (child.visibility != View.VISIBLE) continue
                val clsName = child.javaClass.name
                if (clsName.contains("TaskStackView") || child is TextView) continue
                val h = child.height
                val w = child.width
                if (h <= 0 || w <= 0 || h > rvH * 0.25f) continue
                val ty = child.translationY
                if (ty > rvH * 0.55f && ty + h > bestBottom) {
                    bestBottom = ty + h
                    best = child
                }
            }
            return best
        }

        fun destroy() {
            if (destroyed) return
            destroyed = true
            showing = false
            mainHandler.removeCallbacks(periodicRefresh)
            mainHandler.removeCallbacks(burstRefresh1)
            mainHandler.removeCallbacks(burstRefresh2)
            mainHandler.removeCallbacks(burstRefresh3)
            runCatching { barAnimator?.cancel() }
            barAnimator = null
            runCatching { alphaAnimator?.cancel() }
            alphaAnimator = null
            runCatching { root.animate().cancel() }
            if (hasNativeMaterial) {
                VivoMaterialBridge.clear(root)
                hasNativeMaterial = false
            }
            runCatching { root.removeOnLayoutChangeListener(layoutListener) }
            runCatching { (root.parent as? ViewGroup)?.removeView(root) }
        }

        private fun dp(v: Float): Int =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).roundToInt()

        private fun dpF(v: Float): Float =
            TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics)
    }

    private fun isRealtimeBlurEnabled(context: Context): Boolean = runCatching {
        Settings.System.getInt(context.contentResolver, "realtime_blur_state", 1) == 1
    }.getOrDefault(true)

    /**
     * Draws an OriginOS Liquid Glass specular rim + inner frost sheen matching the stock
     * Recents Clear-All button. When Vivo's native GPU backdrop blur (`View.setMaterial`) is
     * active, the interior stays transparent except for a subtle top specular sheen; on
     * OriginOS 5 or when blur is disabled, it renders a frosted translucent glass fill.
     */
    private class GlassCapsuleDrawable : Drawable() {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val rect = RectF()
        private val strokeRect = RectF()

        private var strokeWidthPx = 2f
        private var fixedRadiusPx = -1f
        private var alphaPct = 48
        private var nativeBlurActive = false
        private var lastW = 0
        private var lastH = 0

        fun configure(
            strokeWidthPx: Float,
            fixedRadiusPx: Float,
            alphaPct: Int,
            nativeBlurActive: Boolean,
        ) {
            this.strokeWidthPx = strokeWidthPx
            this.fixedRadiusPx = fixedRadiusPx
            this.alphaPct = alphaPct.coerceIn(0, 100)
            this.nativeBlurActive = nativeBlurActive
            this.rimPaint.strokeWidth = strokeWidthPx
            this.lastW = 0
            this.lastH = 0
            invalidateSelf()
        }

        private fun rebuildShaders(w: Int, h: Int) {
            if (w <= 0 || h <= 0) return
            val scale = (alphaPct / 48f).coerceIn(0f, 1.85f)
            val rimTopAlpha = if (alphaPct == 0) 0 else (118f * scale.coerceIn(0.45f, 1.35f)).roundToInt().coerceIn(32, 165)
            val rimMidAlpha = if (alphaPct == 0) 0 else (34f * scale.coerceIn(0.45f, 1.35f)).roundToInt().coerceIn(10, 60)
            val rimBotAlpha = if (alphaPct == 0) 0 else (78f * scale.coerceIn(0.45f, 1.35f)).roundToInt().coerceIn(22, 120)
            rimPaint.shader = LinearGradient(
                0f,
                0f,
                w.toFloat(),
                h.toFloat(),
                intArrayOf(
                    Color.argb(rimTopAlpha, 255, 255, 255),
                    Color.argb(rimMidAlpha, 225, 238, 255),
                    Color.argb(rimBotAlpha, 255, 255, 255),
                ),
                floatArrayOf(0f, 0.52f, 1f),
                Shader.TileMode.CLAMP,
            )

            if (nativeBlurActive) {
                fillPaint.shader = null
                fillPaint.color = Color.TRANSPARENT
                val sheenTop = (26f * scale.coerceIn(0.3f, 1.4f)).roundToInt().coerceIn(0, 42)
                tintPaint.shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    h.toFloat(),
                    Color.argb(sheenTop, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP,
                )
            } else {
                val baseAlpha = if (alphaPct == 0) 0 else (36f + alphaPct * 0.95f).roundToInt().coerceIn(0, 155)
                fillPaint.shader = null
                fillPaint.color = Color.argb(baseAlpha, 34, 42, 58)
                val frostTop = if (alphaPct == 0) 0 else (56f + alphaPct * 0.55f).roundToInt().coerceIn(0, 125)
                val frostBot = if (alphaPct == 0) 0 else (28f + alphaPct * 0.35f).roundToInt().coerceIn(0, 80)
                tintPaint.shader = LinearGradient(
                    0f,
                    0f,
                    w.toFloat(),
                    h.toFloat(),
                    Color.argb(frostTop, 236, 244, 255),
                    Color.argb(frostBot, 210, 224, 245),
                    Shader.TileMode.CLAMP,
                )
            }
            lastW = w
            lastH = h
        }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width()
            val h = b.height()
            if (w <= 0 || h <= 0) return
            if (w != lastW || h != lastH) {
                rebuildShaders(w, h)
            }
            val r = if (fixedRadiusPx > 0f) fixedRadiusPx.coerceAtMost(h * 0.5f) else h * 0.5f
            rect.set(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            if (!nativeBlurActive && fillPaint.color != Color.TRANSPARENT) {
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
            canvas.drawRoundRect(rect, r, r, tintPaint)
            if (alphaPct > 0) {
                val half = strokeWidthPx * 0.5f
                strokeRect.set(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half)
                canvas.drawRoundRect(strokeRect, (r - half).coerceAtLeast(0f), (r - half).coerceAtLeast(0f), rimPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            fillPaint.alpha = alpha
            tintPaint.alpha = alpha
            rimPaint.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            fillPaint.colorFilter = colorFilter
            tintPaint.colorFilter = colorFilter
            rimPaint.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * Safe reflection bridge to Vivo's OriginOS 6 / 7 framework `View.setMaterial*` GPU
     * frosted-glass API (identical parameters to `SpaceSystemHelper.BOTTOM_ACTIONS_BACKGROUND_DARK_MATERIAL_PARAMS`).
     */
    private object VivoMaterialBridge {
        @Volatile private var resolved = false
        @Volatile private var mSetMaterial: Method? = null
        @Volatile private var mSetMaterialCustom3: Method? = null
        @Volatile private var mSetMaterialCustom2: Method? = null
        @Volatile private var mSetMaterialCornerRadius: Method? = null
        @Volatile private var mSetMaterialFps: Method? = null
        @Volatile private var mSetMaterialAlpha: Method? = null
        @Volatile private var mSetMaterialUpdateSuppressed: Method? = null
        @Volatile private var mClearMaterial: Method? = null

        private fun ensureResolved() {
            if (resolved) return
            synchronized(this) {
                if (resolved) return
                val viewCls = View::class.java
                val i = Int::class.javaPrimitiveType!!
                val f = Float::class.javaPrimitiveType!!
                val b = Boolean::class.javaPrimitiveType!!
                mSetMaterial = runCatching { viewCls.getMethod("setMaterial", i, i) }.getOrNull()
                mSetMaterialCustom3 = runCatching {
                    viewCls.getMethod("setMaterialCustomized", f, f, i, f, i, i, f, i, i, f, i, f, i)
                }.getOrNull()
                mSetMaterialCustom2 = runCatching {
                    viewCls.getMethod("setMaterialCustomized", f, f, i, f, i, i, f, i, f, i)
                }.getOrNull()
                mSetMaterialCornerRadius = runCatching {
                    viewCls.getMethod("setMaterialCornerRadius", f, f, f, f)
                }.getOrNull()
                mSetMaterialFps = runCatching { viewCls.getMethod("setMaterialFPS", i) }.getOrNull()
                mSetMaterialAlpha = runCatching { viewCls.getMethod("setMaterialAlpha", f) }.getOrNull()
                mSetMaterialUpdateSuppressed = runCatching {
                    viewCls.getMethod("setMaterialUpdateSuppressed", b)
                }.getOrNull()
                mClearMaterial = runCatching { viewCls.getMethod("clearMaterial") }.getOrNull()
                resolved = true
            }
        }

        fun applyFrostedGlass(
            view: View,
            cornerRadiusPx: Float,
            alphaScale: Float,
            currentAlpha: Float,
        ): Boolean {
            ensureResolved()
            val setMat = mSetMaterial ?: return false
            val ok = runCatching { (setMat.invoke(view, 0, 3) as? Boolean) == true }.getOrDefault(false)
            if (!ok) return false

            // Exact Vivo Clear-All button frosted glass recipe (SpaceSystemHelper.BOTTOM_ACTIONS_BACKGROUND_DARK_MATERIAL_PARAMS)
            val mask1Opacity = (0.18f * alphaScale).coerceIn(0.04f, 0.42f)
            val mask2Opacity = (0.10f * alphaScale).coerceIn(0.02f, 0.28f)
            val custom3 = mSetMaterialCustom3
            val custom2 = mSetMaterialCustom2
            runCatching {
                when {
                    custom3 != null -> custom3.invoke(
                        view,
                        0.15f,
                        50.0f,
                        0xEBEBEB,
                        mask1Opacity,
                        0,
                        0xF7F7F7,
                        mask2Opacity,
                        0,
                        0,
                        0.0f,
                        0,
                        1.0f,
                        0,
                    )
                    custom2 != null -> custom2.invoke(
                        view,
                        0.15f,
                        50.0f,
                        0xEBEBEB,
                        mask1Opacity,
                        0,
                        0xF7F7F7,
                        mask2Opacity,
                        0,
                        1.0f,
                        0,
                    )
                }
            }
            setCornerRadius(view, cornerRadiusPx)
            runCatching { mSetMaterialFps?.invoke(view, 10) }
            setAlpha(view, currentAlpha)
            return true
        }

        fun setCornerRadius(view: View, radiusPx: Float) {
            ensureResolved()
            runCatching {
                mSetMaterialCornerRadius?.invoke(view, radiusPx, radiusPx, radiusPx, radiusPx)
            }
        }

        fun setAlpha(view: View, alpha: Float) {
            ensureResolved()
            runCatching { mSetMaterialAlpha?.invoke(view, alpha.coerceIn(0f, 1f)) }
        }

        fun setUpdateSuppressed(view: View, suppressed: Boolean) {
            ensureResolved()
            runCatching { mSetMaterialUpdateSuppressed?.invoke(view, suppressed) }
        }

        fun clear(view: View) {
            ensureResolved()
            runCatching { mClearMaterial?.invoke(view) }
        }
    }

    private data class EdgeInsets(val left: Int, val top: Int, val right: Int, val bottom: Int)

    private fun readInsets(view: View): EdgeInsets {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wi = view.rootWindowInsets
            if (wi != null) {
                val sys = wi.getInsetsIgnoringVisibility(
                    WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout(),
                )
                val nav = wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
                val top = sys.top.coerceAtLeast(readDimenPx(view.context, "status_bar_height"))
                return EdgeInsets(
                    left = maxOf(sys.left, nav.left),
                    top = top,
                    right = maxOf(sys.right, nav.right),
                    bottom = nav.bottom,
                )
            }
        }
        return EdgeInsets(
            left = 0,
            top = readDimenPx(view.context, "status_bar_height"),
            right = 0,
            bottom = readDimenPx(view.context, "navigation_bar_height"),
        )
    }

    @SuppressLint("DiscouragedApi")
    private fun readDimenPx(context: Context, name: String): Int = runCatching {
        val id = context.resources.getIdentifier(name, "dimen", "android")
        if (id > 0) context.resources.getDimensionPixelSize(id) else 0
    }.getOrDefault(0)

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/RecentsRam"
        private const val BADGE_TAG = "originhooks_recents_ram_badge_v1"
        private const val PREF_PREFIX = "recents_ram_"

        const val CLASS_RECENTS_PLUGIN_HUB = "com.android.quickstep.recents.plugin.RecentsPluginHub"
        const val CLASS_RECENTS_VIEW = "com.vivo.recents.views.RecentsView"
        const val CLASS_BOTTOM_ACTIONS_CTRL = "com.vivo.recents.actions.RecentsBottomActionsController"

        private const val GESTURE_STATE_RECENTS = 3
        private const val GESTURE_STATE_RECENTS_COMPLETE = 5
        private const val REFRESH_INTERVAL_MS = 1500L
        private const val SHOW_ANIM_MS = 220L
        private const val HIDE_ANIM_MS = 140L
        private const val GIB_BYTES = 1_073_741_824.0

        private const val COLOR_LOAD_LOW = 0xFF34D399.toInt()
        private const val COLOR_LOAD_MID = 0xFFFBBF24.toInt()
        private const val COLOR_LOAD_HIGH = 0xFFF87171.toInt()
        private const val COLOR_ACCENT_NEUTRAL = 0xFF60A5FA.toInt()

        private val MARKETED_TIERS_GB = intArrayOf(2, 3, 4, 6, 8, 12, 16, 18, 24, 32)

        internal fun snapToMarketedRamGb(exactGb: Double): Int {
            for (tier in MARKETED_TIERS_GB) {
                val tolerance = when {
                    tier >= 24 -> 3.0
                    tier >= 12 -> 2.2
                    else -> 1.3
                }
                if (exactGb <= tier + 0.35 && exactGb >= tier - tolerance) {
                    return tier
                }
            }
            return ceil(exactGb).toInt().coerceAtLeast(1)
        }

        internal fun localizedFreePrefix(): String = when (Locale.getDefault().language.lowercase(Locale.US)) {
            "vi" -> "Trống"
            "zh" -> "可用"
            "ru" -> "Своб."
            "uk" -> "Вільно"
            "ja" -> "空き"
            "ko" -> "여유"
            "es" -> "Libre"
            "pt" -> "Livre"
            "id" -> "Tersedia"
            "th" -> "ว่าง"
            else -> "Free"
        }
    }
}
