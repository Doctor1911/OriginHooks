package com.originhooks.app.xposed.handlers.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Smoothly hides the bottom navigation home pill (`HomeIndicatorView`, `HomeIndicatorContainer`,
 * and `IndicatorImageView` inside `com.vivo.upslide`) while on the OriginOS home screen
 * (`com.bbk.launcher2`), and restores it inside apps.
 *
 * Uses TWO complementary home-detection paths across OriginOS 5 / 6 / 7:
 * 1. **In-process native signal (primary)**: hooks `HomeIndicatorController` `(Bundle)` methods
 *    inside `com.vivo.upslide` which receive `bundle.getString("topClassName")` directly from
 *    WindowManagerService on every foreground window change (no cross-UID broadcast drops).
 * 2. **Launcher broadcast (backup)**: tracks `Launcher` `onResume`/`onPause`/`onWindowFocusChanged`
 *    in `com.bbk.launcher2` for overlay/recents transitions.
 *
 * Targets `HomeIndicatorView` (and its child `HomeIndicatorContainer` / `IndicatorImageView`)
 * directly rather than UpSlide's outer touch-gesture root, preserving swipe-up navigation.
 */
class LauncherHomePillHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_LAUNCHER_HIDE_HOME_PILL)

    @Volatile private var enabled: Boolean = false
    @Volatile private var isUpslideRole: Boolean = false
    @Volatile private var cleanedUp: Boolean = false

    // Launcher side state
    @Volatile private var launcherResumed: Boolean = false
    @Volatile private var launcherFocused: Boolean = false
    @Volatile private var lastSent: Boolean? = null
    private var launcherAppRef: WeakReference<Context>? = null
    private var launcherReceiver: BroadcastReceiver? = null
    private val launcherReceiverRegistered = AtomicBoolean(false)

    // UpSlide side state
    @Volatile private var onHome: Boolean = false
    @Volatile private var internalAlpha: Boolean = false
    private var indicatorRef: WeakReference<View>? = null
    private var upslideAppRef: WeakReference<Context>? = null
    private var upslideReceiver: BroadcastReceiver? = null
    private val upslideWired = AtomicBoolean(false)

    private val mainHandler = Handler(Looper.getMainLooper())
    private val emphasized = PathInterpolator(0.2f, 0f, 0f, 1f)
    private var currentAnimator: android.animation.ValueAnimator? = null
    private val hideRunnable = Runnable { applyPillVisibility(animated = true) }

    fun installLauncher() {
        isUpslideRole = false
        cleanedUp = false
        refreshPrefs()
        var hookCount = 0

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onResume")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? Activity
                if (!cleanedUp && act != null && isHomeActivity(act)) {
                    attachLauncher(act)
                    launcherResumed = true
                    launcherFocused = act.hasWindowFocus() || launcherFocused
                    publishState(act, force = false)
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onPause")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? Activity
                if (!cleanedUp && act != null && isHomeActivity(act)) {
                    launcherResumed = false
                    publishState(act, force = false)
                }
                res
            }
            hookCount++
        }

        runCatching {
            val m = Activity::class.java.getDeclaredMethod("onWindowFocusChanged", Boolean::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val act = chain.thisObject as? Activity
                val focused = chain.args.firstOrNull() as? Boolean
                if (!cleanedUp && act != null && focused != null && isHomeActivity(act)) {
                    launcherFocused = focused
                    publishState(act, force = false)
                }
                res
            }
            hookCount++
        }

        LauncherCompatResolver.currentApplication()?.let { attachLauncherContext(it) }
        mainHandler.post {
            if (cleanedUp) return@post
            val liveHome = LauncherCompatResolver.findLiveActivities().firstOrNull { isHomeActivity(it) }
            if (liveHome != null) {
                attachLauncher(liveHome)
                val focused = liveHome.hasWindowFocus()
                launcherResumed = focused
                launcherFocused = focused
                publishState(liveHome, force = true)
            }
        }
        module.log(Log.INFO, TAG, "Installed Launcher-side HomePill hooks ($hookCount hooks)")
    }

    fun installUpslide(classLoader: ClassLoader) {
        isUpslideRole = true
        cleanedUp = false
        refreshPrefs()
        var hookCount = 0

        // 1. Primary in-process detection (OS 5 / OS 6 / OS 7):
        //    Hook HomeIndicatorController methods taking (Bundle), which receive `topClassName`
        //    (WindowManager attrs title: "com.bbk.launcher2/com.bbk.launcher2.Launcher"),
        //    `topPkgName`, and `isLauncherTop` directly from VivoDisplayPolicyImpl.
        runCatching {
            val ctrlCls = Class.forName(CONTROLLER_CLASS, false, classLoader)
            for (m in ctrlCls.declaredMethods) {
                if (Modifier.isAbstract(m.modifiers) || Modifier.isStatic(m.modifiers)) continue
                if (m.parameterCount == 1 && m.parameterTypes[0] == Bundle::class.java) {
                    module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                        val res = chain.proceed()
                        if (!cleanedUp) {
                            captureIndicatorFromController(chain.thisObject)
                            val bundle = chain.args.firstOrNull() as? Bundle
                            val atHome = resolveAtHomeFromBundle(bundle)
                            if (atHome != null && onHome != atHome) {
                                onHome = atHome
                                mainHandler.post {
                                    if (!cleanedUp) schedulePillUpdate()
                                }
                            }
                        }
                        res
                    }
                    hookCount++
                }
            }
        }

        // 2. Discover HomeIndicatorView whenever UpSlide attaches/recreates it (rotation/fold/insets/style)
        runCatching {
            val m = View::class.java.getDeclaredMethod("onAttachedToWindow")
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val res = chain.proceed()
                val view = chain.thisObject as? View
                if (!cleanedUp && view != null && isPillVisualView(view)) {
                    val indicator = findAncestorIndicatorView(view)
                    if (indicator != null) {
                        indicatorRef = WeakReference(indicator)
                        wireUpslide(indicator.context.applicationContext)
                        mainHandler.post { if (!cleanedUp) applyPillVisibility(animated = false) }
                    }
                }
                res
            }
            hookCount++
        }

        // 3. Intercept setAlpha, setAlphaNoInvalidation & setVisibility on HomeIndicatorView,
        //    HomeIndicatorContainer, and IndicatorImageView so UpSlide's own animations/resets
        //    cannot resurrect the pill while on Home.
        runCatching {
            val m = View::class.java.getDeclaredMethod("setAlpha", Float::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val view = chain.thisObject as? View
                if (!cleanedUp && !internalAlpha && view != null && isPillVisualView(view)) {
                    if (isHomeIndicatorView(view)) {
                        indicatorRef = WeakReference(view)
                        wireUpslide(view.context.applicationContext)
                    }
                    if (enabled && onHome) {
                        val target = chain.args.firstOrNull() as? Float
                        if (target != null && target > 0.01f) {
                            return@intercept chain.proceed(arrayOf(0f))
                        }
                    }
                }
                chain.proceed()
            }
            hookCount++
        }

        runCatching {
            val m = View::class.java.getDeclaredMethod("setAlphaNoInvalidation", Float::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val view = chain.thisObject as? View
                if (!cleanedUp && !internalAlpha && enabled && onHome && view != null && isPillVisualView(view)) {
                    val target = chain.args.firstOrNull() as? Float
                    if (target != null && target > 0.01f) {
                        return@intercept chain.proceed(arrayOf(0f))
                    }
                }
                chain.proceed()
            }
            hookCount++
        }

        // Some OS builds restore the pill via visibility instead of alpha.
        runCatching {
            val m = View::class.java.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType)
            module.hook(m).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept { chain ->
                val view = chain.thisObject as? View
                if (!cleanedUp && !internalAlpha && view != null && isPillContainerView(view)) {
                    if (isHomeIndicatorView(view)) {
                        indicatorRef = WeakReference(view)
                        wireUpslide(view.context.applicationContext)
                    }
                    if (enabled && onHome) {
                        val vis = chain.args.firstOrNull() as? Int
                        if (vis == View.VISIBLE) {
                            return@intercept chain.proceed(arrayOf(View.INVISIBLE))
                        }
                    }
                }
                chain.proceed()
            }
            hookCount++
        }

        LauncherCompatResolver.currentApplication()?.let { wireUpslide(it) }
        mainHandler.post {
            if (cleanedUp) return@post
            discoverHomeIndicatorView()
            applyPillVisibility(animated = false)
        }
        module.log(Log.INFO, TAG, "Installed UpSlide-side HomePill hooks ($hookCount hooks, enabled=$enabled)")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key == null || key == enabledKey) {
            refreshPrefs()
            if (isUpslideRole) {
                mainHandler.post {
                    if (cleanedUp) return@post
                    if (indicatorRef?.get() == null) {
                        discoverHomeIndicatorView()
                    }
                    if (enabled) {
                        val ctx = upslideAppRef?.get() ?: LauncherCompatResolver.currentApplication()
                        ctx?.let { queryLauncherState(it) }
                    }
                    schedulePillUpdate()
                }
            }
        }
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        mainHandler.removeCallbacksAndMessages(null)
        if (isUpslideRole) {
            val app = upslideAppRef?.get()
            val recv = upslideReceiver
            if (app != null && recv != null) {
                runCatching { app.unregisterReceiver(recv) }
            }
            upslideReceiver = null
            upslideWired.set(false)
            upslideAppRef = null
            val pill = indicatorRef?.get()
            indicatorRef = null
            enabled = false
            onHome = false
            val restoreBlock = {
                runCatching {
                    currentAnimator?.cancel()
                    currentAnimator = null
                    if (pill != null) {
                        setPillAlphaDirect(pill, 1f)
                    }
                }
            }
            if (Looper.myLooper() == Looper.getMainLooper()) {
                restoreBlock()
            } else {
                mainHandler.post { restoreBlock() }
            }
        } else {
            val app = launcherAppRef?.get()
            val recv = launcherReceiver
            if (app != null && recv != null) {
                runCatching { app.unregisterReceiver(recv) }
            }
            launcherReceiver = null
            launcherReceiverRegistered.set(false)
            launcherAppRef = null
            lastSent = null
        }
    }

    private fun refreshPrefs() {
        enabled = prefsProvider()?.getBoolean(enabledKey, false) == true
    }

    private fun isHomeActivity(activity: Activity): Boolean =
        activity.packageName == FeatureRegistry.PKG_BBK_LAUNCHER &&
            isLauncherClassName(activity.javaClass.name)

    private fun resolveAtHomeFromBundle(bundle: Bundle?): Boolean? {
        if (bundle == null) return null
        val topClass = bundle.getString("topClassName")
            ?: bundle.getString("topActivityName")
            ?: bundle.getString("componentName")
        if (!topClass.isNullOrBlank()) {
            return isLauncherClassName(topClass)
        }
        if (bundle.containsKey("isLauncherTop")) {
            return bundle.getBoolean("isLauncherTop", false)
        }
        val topPkg = bundle.getString("topPkgName")
            ?: bundle.getString("topPackageName")
            ?: bundle.getString("packageName")
        if (!topPkg.isNullOrBlank()) {
            return topPkg == FeatureRegistry.PKG_BBK_LAUNCHER
        }
        return null
    }

    private fun isLauncherClassName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed == FeatureRegistry.PKG_BBK_LAUNCHER) return true
        val slashIdx = trimmed.indexOf('/')
        if (slashIdx > 0) {
            val pkgPart = trimmed.substring(0, slashIdx)
            val clsPart = trimmed.substring(slashIdx + 1)
            if (pkgPart != FeatureRegistry.PKG_BBK_LAUNCHER) return false
            return clsPart == ".Launcher" ||
                clsPart.startsWith("com.bbk.launcher2.Launcher") ||
                clsPart.startsWith("com.bbk.launcher2.launcher.Launcher") ||
                clsPart.endsWith(".Launcher")
        }
        return trimmed.startsWith("com.bbk.launcher2.Launcher") ||
            trimmed.startsWith("com.bbk.launcher2.launcher.Launcher")
    }

    private fun findAncestorIndicatorView(view: View): View? {
        var cur: Any? = view
        while (cur is View) {
            if (isHomeIndicatorView(cur)) return cur
            cur = cur.parent
        }
        return null
    }

    private fun isHomeIndicatorView(view: View): Boolean {
        val name = view.javaClass.name
        return name == INDICATOR_CLASS || name.endsWith(".HomeIndicatorView")
    }

    private fun isPillContainerView(view: View): Boolean {
        val name = view.javaClass.name
        return name == INDICATOR_CLASS ||
            name.endsWith(".HomeIndicatorView") ||
            name.endsWith(".HomeIndicatorContainer")
    }

    private fun isPillVisualView(view: View): Boolean {
        val name = view.javaClass.name
        return name == INDICATOR_CLASS ||
            name.endsWith(".HomeIndicatorView") ||
            name.endsWith(".HomeIndicatorContainer") ||
            name.endsWith(".IndicatorImageView")
    }

    private fun captureIndicatorFromController(controller: Any?) {
        if (controller == null) return
        if (indicatorRef?.get()?.isAttachedToWindow == true) return
        runCatching {
            for (f in controller.javaClass.declaredFields) {
                if (f.type.name == INDICATOR_CLASS || f.type.name.endsWith(".HomeIndicatorView")) {
                    f.isAccessible = true
                    val v = f.get(controller) as? View
                    if (v != null) {
                        indicatorRef = WeakReference(v)
                        v.context?.applicationContext?.let { wireUpslide(it) }
                        return
                    }
                }
            }
        }
    }

    private fun discoverHomeIndicatorView(): View? {
        indicatorRef?.get()?.takeIf { it.isAttachedToWindow }?.let { return it }
        for (root in LauncherCompatResolver.findWindowRootViews()) {
            val found = findIndicatorRecursive(root)
            if (found != null) {
                indicatorRef = WeakReference(found)
                wireUpslide(found.context.applicationContext)
                return found
            }
        }
        return null
    }

    private fun findIndicatorRecursive(view: View): View? {
        if (isHomeIndicatorView(view)) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                findIndicatorRecursive(view.getChildAt(i))?.let { return it }
            }
        }
        return null
    }

    private fun attachLauncher(activity: Activity) {
        attachLauncherContext(activity.applicationContext)
    }

    private fun attachLauncherContext(app: Context) {
        launcherAppRef = WeakReference(app)
        if (launcherReceiverRegistered.compareAndSet(false, true)) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val ctx = launcherAppRef?.get() ?: return
                    publishState(ctx, force = true)
                }
            }
            launcherReceiver = receiver
            runCatching {
                val filter = IntentFilter(ACTION_QUERY)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    app.registerReceiver(receiver, filter)
                }
            }
        }
    }

    private fun publishState(context: Context, force: Boolean) {
        val atHome = launcherResumed && launcherFocused
        if (force || lastSent != atHome) {
            lastSent = atHome
            runCatching {
                context.sendBroadcast(
                    Intent(ACTION_STATE)
                        .setPackage(FeatureRegistry.PKG_VIVO_UPSLIDE)
                        .putExtra(EXTRA_HOME, atHome),
                )
            }
        }
    }

    private fun wireUpslide(app: Context) {
        upslideAppRef = WeakReference(app)
        if (upslideWired.compareAndSet(false, true)) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    onHome = intent.getBooleanExtra(EXTRA_HOME, false)
                    mainHandler.post {
                        if (cleanedUp) return@post
                        if (indicatorRef?.get() == null) {
                            discoverHomeIndicatorView()
                        }
                        schedulePillUpdate()
                    }
                }
            }
            upslideReceiver = receiver
            runCatching {
                val filter = IntentFilter(ACTION_STATE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
                } else {
                    @Suppress("UnspecifiedRegisterReceiverFlag")
                    app.registerReceiver(receiver, filter)
                }
                queryLauncherState(app)
            }
        }
    }

    private fun queryLauncherState(app: Context) {
        runCatching {
            app.sendBroadcast(Intent(ACTION_QUERY).setPackage(FeatureRegistry.PKG_BBK_LAUNCHER))
        }
    }

    private fun schedulePillUpdate() {
        mainHandler.removeCallbacks(hideRunnable)
        if (enabled && onHome) {
            mainHandler.postDelayed(hideRunnable, HIDE_DELAY_MS)
        } else {
            applyPillVisibility(animated = true)
        }
    }

    private fun applyPillVisibility(animated: Boolean) {
        val indicator = indicatorRef?.get()?.takeIf { it.isAttachedToWindow } ?: discoverHomeIndicatorView() ?: return
        val shouldHide = enabled && onHome
        val targetAlpha = if (shouldHide) 0f else 1f
        indicator.animate().cancel()
        currentAnimator?.cancel()
        currentAnimator = null
        if (!animated || !indicator.isAttachedToWindow) {
            setPillAlphaDirect(indicator, targetAlpha)
            return
        }
        val startAlpha = indicator.alpha
        if (abs(startAlpha - targetAlpha) < 0.01f) {
            // Ensure inner IndicatorImageView/HomeIndicatorContainer match targetAlpha too
            setPillAlphaDirect(indicator, targetAlpha)
            return
        }
        val duration = if (shouldHide) HIDE_DURATION_MS else SHOW_DURATION_MS
        val anim = android.animation.ValueAnimator.ofFloat(startAlpha, targetAlpha).apply {
            this.duration = duration
            interpolator = emphasized
            addUpdateListener { va ->
                val v = va.animatedValue as Float
                setPillAlphaDirect(indicator, v)
            }
        }
        currentAnimator = anim
        anim.start()
    }

    private fun setPillAlphaDirect(indicator: View, alpha: Float) {
        internalAlpha = true
        try {
            val shouldHide = enabled && onHome && alpha <= 0.01f
            val targetVis = if (shouldHide) View.INVISIBLE else View.VISIBLE
            if (indicator.visibility != View.GONE && indicator.visibility != targetVis) {
                indicator.visibility = targetVis
            }
            indicator.alpha = alpha
            applyStateToPillChildren(indicator, alpha, targetVis)
        } finally {
            internalAlpha = false
        }
    }

    private fun applyStateToPillChildren(view: View, alpha: Float, visibility: Int) {
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val c = view.getChildAt(i)
                val name = c.javaClass.name
                if (name.endsWith(".HomeIndicatorContainer")) {
                    c.alpha = alpha
                    if (c.visibility != View.GONE && c.visibility != visibility) {
                        c.visibility = visibility
                    }
                } else if (name.endsWith(".IndicatorImageView")) {
                    c.alpha = alpha
                }
                if (c is ViewGroup) applyStateToPillChildren(c, alpha, visibility)
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/HomePill"
        private const val CONTROLLER_CLASS = "com.vivo.upslide.navigation.homeindicator.HomeIndicatorController"
        private const val INDICATOR_CLASS = "com.vivo.upslide.navigation.homeindicator.HomeIndicatorView"
        private const val ACTION_STATE = "com.originhooks.action.HOME_PILL_STATE"
        private const val ACTION_QUERY = "com.originhooks.action.HOME_PILL_QUERY"
        private const val EXTRA_HOME = "home"
        private const val HIDE_DELAY_MS = 160L
        private const val HIDE_DURATION_MS = 320L
        private const val SHOW_DURATION_MS = 180L
    }
}
