package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.min

/**
 * Feature #9 (com.vivo.upslide side): Hooks Vivo SideSlideGestureBar.onTouchEvent() to support:
 * 1. Center bottom-bar hold (like OriginCTS) -> launches Circle to Search.
 * 2. Expanded bottom-left corner upward / diagonal-inward swipe (like international Android/Pixel)
 *    on both SideSlideGestureBar-Bottom and SideSlideGestureBar-Left -> launches Circle to Search,
 *    while automatically overriding Vivo's conflicting bottom-left Small Window gesture.
 */
class CtsVivoGestureHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_CIRCLE_TO_SEARCH,
    )

    private val viewTrackers = Collections.synchronizedMap(WeakHashMap<View, GestureTracker>())
    @Volatile private var upslideContext: Context? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        if (Build.VERSION.SDK_INT < 35) return
        hookLeftBottomSmallWindowOverride(classLoader)
        runCatching {
            val barCls = Class.forName(
                "com.vivo.upslide.navigation.sideslide.view.SideSlideGestureBar",
                false,
                classLoader,
            )
            val onTouchMethod = barCls.getDeclaredMethod("onTouchEvent", MotionEvent::class.java)

            module.hook(onTouchMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!isEnabled()) {
                        return@intercept chain.proceed()
                    }
                    val view = chain.thisObject as? View ?: return@intercept chain.proceed()
                    if (upslideContext == null) {
                        upslideContext = view.context.applicationContext ?: view.context
                        syncVivoLeftBottomSetting(upslideContext)
                    }
                    val event = chain.getArg(0) as? MotionEvent ?: return@intercept chain.proceed()
                    val lp = view.layoutParams as? WindowManager.LayoutParams
                        ?: return@intercept chain.proceed()
                    val title = lp.title?.toString().orEmpty()
                    val isBottomBar = title.startsWith("SideSlideGestureBar-Bottom")
                    val isLeftBar = title.startsWith("SideSlideGestureBar-Left")
                    if (!isBottomBar && !isLeftBar) {
                        return@intercept chain.proceed()
                    }

                    val tracker = synchronized(viewTrackers) {
                        viewTrackers.getOrPut(view) {
                            GestureTracker(view, classLoader, onTouchMethod)
                        }
                    }

                    val consumed = tracker.onTouch(
                        event = event,
                        isBottomBar = isBottomBar,
                        allowCenterHold = isBottomBar && isGestureHoldEnabled(),
                        allowCornerSwipe = isCornerSwipeEnabled(),
                        invokeOriginal = { replayEvt ->
                            chain.proceed(arrayOf(replayEvt))
                        },
                    )
                    if (consumed) {
                        return@intercept true
                    }

                    val result = chain.proceed()
                    if (event.actionMasked == MotionEvent.ACTION_UP ||
                        event.actionMasked == MotionEvent.ACTION_CANCEL
                    ) {
                        tracker.reset()
                    }
                    result
                }

            module.log(Log.INFO, TAG, "Installed Vivo SideSlideGestureBar CTS hook (hold + expanded bottom-left corner swipe)")
        }.onFailure { err ->
            module.log(Log.ERROR, TAG, "Failed to install Vivo gesture CTS hook", err)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null || key == enabledKey || key == HookPreferences.KEY_CTS_CORNER_SWIPE) {
            mainHandler.post { syncVivoLeftBottomSetting(upslideContext) }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookLeftBottomSmallWindowOverride(cl: ClassLoader) {
        // OriginOS 5 / 6: NavigationSettingsUtils.getLeftBottomCornerSideGestureValue(...) -> "side_none"
        runCatching {
            val utilCls = Class.forName(
                "com.vivo.upslide.navigation.settings.misc.NavigationSettingsUtils",
                false,
                cl,
            )
            for (m in utilCls.declaredMethods) {
                if (m.name == "getLeftBottomCornerSideGestureValue" && m.returnType == String::class.java) {
                    hookCornerStringMethod(m)
                }
            }
            module.log(Log.INFO, TAG, "Hooked NavigationSettingsUtils.getLeftBottomCornerSideGestureValue")
        }

        // OriginOS 7 fallback: NavigationSettingsUtils moved to com.vivo.upslide.navigation (Q / R)
        runCatching {
            val utilCls = Class.forName(
                "com.vivo.upslide.navigation.NavigationSettingsUtils",
                false,
                cl,
            )
            var hooked = 0
            for (m in utilCls.declaredMethods) {
                val params = m.parameterTypes
                val isQ = m.name == "Q" && params.size == 1 && params[0] == Context::class.java
                val isR = m.name == "R" && params.size == 2 &&
                    params[0] == Context::class.java && params[1] == String::class.java
                if ((isQ || isR) && m.returnType == String::class.java) {
                    hookCornerStringMethod(m)
                    hooked++
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked OS7 NavigationSettingsUtils corner reader ($hooked methods)")
            }
        }

        // OriginOS 5 / 6: NavigationConfiguration.getGestureSlideLeftBottomCornerOrder() -> "side_none"
        runCatching {
            val cfgCls = Class.forName(
                "com.vivo.upslide.navigation.NavigationConfiguration",
                false,
                cl,
            )
            val m = cfgCls.getDeclaredMethod("getGestureSlideLeftBottomCornerOrder")
            hookCornerStringMethod(m)
            module.log(Log.INFO, TAG, "Hooked NavigationConfiguration.getGestureSlideLeftBottomCornerOrder")
        }

        // OriginOS 7 fallback: NavigationConfiguration.N() -> "side_none"
        runCatching {
            val cfgCls = Class.forName(
                "com.vivo.upslide.navigation.NavigationConfiguration",
                false,
                cl,
            )
            val m = cfgCls.getDeclaredMethod("N")
            if (m.returnType == String::class.java) {
                hookCornerStringMethod(m)
                module.log(Log.INFO, TAG, "Hooked OS7 NavigationConfiguration.N() corner order")
            }
        }
    }

    private fun hookCornerStringMethod(m: Method) {
        module.hook(m)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept { chain ->
                if (isEnabled() && isCornerSwipeEnabled()) {
                    return@intercept VALUE_CORNER_NONE
                }
                chain.proceed()
            }
    }

    private fun syncVivoLeftBottomSetting(ctx: Context?) {
        if (ctx == null) return
        if (!isEnabled() || !isCornerSwipeEnabled()) return
        runCatching {
            val cr = ctx.contentResolver
            val current = Settings.Secure.getString(cr, KEY_VIVO_LEFT_BOTTOM_CORNER)
            if (current != VALUE_CORNER_NONE) {
                Settings.Secure.putString(cr, KEY_VIVO_LEFT_BOTTOM_CORNER, VALUE_CORNER_NONE)
                module.log(Log.INFO, TAG, "Overrode $KEY_VIVO_LEFT_BOTTOM_CORNER ($current -> $VALUE_CORNER_NONE) from UpSlide")
            }
        }
    }

    private fun isEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(enabledKey, false) == true
    }.getOrDefault(false)

    private fun isGestureHoldEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_GESTURE_HOLD, true) ?: true
    }.getOrDefault(true)

    private fun isCornerSwipeEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(HookPreferences.KEY_CTS_CORNER_SWIPE, true) ?: true
    }.getOrDefault(true)

    private fun getTriggerDelayMs(): Long = runCatching {
        (prefsProvider()?.getInt(HookPreferences.KEY_CTS_TRIGGER_DELAY_MS, 0) ?: 0)
            .coerceIn(0, 1000)
            .toLong()
    }.getOrDefault(0L)

    private enum class Mode {
        IDLE,
        HOLD_PENDING,
        CORNER_PENDING,
        CLAIMED,
    }

    private inner class GestureTracker(
        private val view: View,
        private val classLoader: ClassLoader,
        private val touchMethod: Method,
    ) : Runnable, View.OnAttachStateChangeListener {

        private val slop = ViewConfiguration.get(view.context).scaledTouchSlop.toFloat()
        private var mode = Mode.IDLE
        private var bufferedDown: MotionEvent? = null
        private var downX = 0f
        private var downY = 0f
        private var downRawX = 0f
        private var downRawY = 0f

        init {
            view.addOnAttachStateChangeListener(this)
        }

        fun onTouch(
            event: MotionEvent,
            isBottomBar: Boolean,
            allowCenterHold: Boolean,
            allowCornerSwipe: Boolean,
            invokeOriginal: (MotionEvent) -> Any?,
        ): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    reset()
                    if (event.pointerCount != 1 || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) {
                        return false
                    }
                    val dm = view.resources.displayMetrics
                    val density = dm.density
                    downX = event.x
                    downY = event.y
                    downRawX = event.rawX
                    downRawY = event.rawY

                    // 1. Match Vivo's exact Small Window corner zone (48dp x 48dp at bottom-left):
                    //    Intercepts edge touches in this corner so SideSlideGestureBar doesn't fire
                    //    Home/Back while CtsFrameworkHook's PointerEventListener triggers CTS cleanly.
                    val cornerPx = VIVO_CORNER_ZONE_DP * density
                    val fullHeight = runCatching {
                        view.context.getSystemService(WindowManager::class.java)
                            ?.maximumWindowMetrics?.bounds?.height()
                            ?.takeIf { it > 0 }
                    }.getOrNull() ?: dm.heightPixels
                    val inBottomLeftCorner = allowCornerSwipe &&
                        downRawX in 0f..cornerPx &&
                        downRawY >= fullHeight - cornerPx

                    if (inBottomLeftCorner) {
                        mode = Mode.CORNER_PENDING
                        bufferedDown = MotionEvent.obtain(event)
                        return true
                    }

                    // 2. Check center bottom-bar hold zone (OriginCTS behavior, no overlap with left corner)
                    if (allowCenterHold && isBottomBar) {
                        val halfWidth = view.width / 2f
                        val holdHalfSpan = min(halfWidth * 0.65f, 72f * density)
                        if (abs(downX - halfWidth) <= holdHalfSpan) {
                            mode = Mode.HOLD_PENDING
                            bufferedDown = MotionEvent.obtain(event)
                            view.postDelayed(this, ViewConfiguration.getLongPressTimeout().toLong())
                            return true
                        }
                    }
                    return false
                }

                MotionEvent.ACTION_MOVE -> {
                    when (mode) {
                        Mode.CLAIMED -> return true

                        Mode.HOLD_PENDING -> {
                            val movedTooMuch = event.pointerCount != 1 ||
                                abs(event.x - downX) > slop ||
                                abs(event.y - downY) > slop
                            if (movedTooMuch) {
                                replayAndReset(invokeOriginal)
                                return false
                            }
                            return true
                        }

                        Mode.CORNER_PENDING -> {
                            if (event.pointerCount != 1) {
                                replayAndReset(invokeOriginal)
                                return false
                            }
                            val dx = event.rawX - downRawX // positive = right (inward from left corner)
                            val dy = downRawY - event.rawY // positive = up (inward from bottom corner)
                            val dist = hypot(dx, dy)

                            if (dist > slop) {
                                // Exact Vivo Small Window angle gate: 20° < atan2(dy, dx) < 70°
                                // Preserves <20° Back/app-switch and >70° Home gestures.
                                if (!isValidVivoCornerAngle(dx, dy)) {
                                    replayAndReset(invokeOriginal)
                                    return false
                                }
                                val dragThresholdPx = VIVO_CORNER_DRAG_DP * view.resources.displayMetrics.density
                                if (dist >= dragThresholdPx) {
                                    mode = Mode.CLAIMED
                                    recycleDown()
                                    cancelVivoLauncherGesture()
                                    return true
                                }
                            }
                            return true
                        }

                        Mode.IDLE -> return false
                    }
                }

                MotionEvent.ACTION_POINTER_DOWN -> {
                    if (mode == Mode.HOLD_PENDING || mode == Mode.CORNER_PENDING) {
                        replayAndReset(invokeOriginal)
                        return false
                    }
                    return mode == Mode.CLAIMED
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    return when (mode) {
                        Mode.CLAIMED -> {
                            reset()
                            true
                        }
                        Mode.CORNER_PENDING -> {
                            // Consume valid quick corner flicks so SideSlideGestureBar doesn't fire Home/Back;
                            // CtsFrameworkHook's PointerEventListener handles launching CTS cleanly without double-fire.
                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                val dx = event.rawX - downRawX
                                val dy = downRawY - event.rawY
                                val dist = hypot(dx, dy)
                                val quickTriggerDist = VIVO_CORNER_FLICK_DP * view.resources.displayMetrics.density
                                if (dist >= quickTriggerDist && isValidVivoCornerAngle(dx, dy)) {
                                    mode = Mode.CLAIMED
                                    recycleDown()
                                    cancelVivoLauncherGesture()
                                    reset()
                                    return true
                                }
                            }
                            replayAndReset(invokeOriginal)
                            false
                        }
                        Mode.HOLD_PENDING -> {
                            replayAndReset(invokeOriginal)
                            false
                        }
                        Mode.IDLE -> false
                    }
                }

                else -> return mode == Mode.CLAIMED
            }
        }

        // Long-press timer callback for center bottom-bar hold
        override fun run() {
            if (mode != Mode.HOLD_PENDING) return
            if (!view.isAttachedToWindow || !view.isShown) {
                reset()
                return
            }
            mode = Mode.CLAIMED
            if (triggerCts("bottom_hold")) {
                recycleDown()
                return
            }
            // Fallback: replay buffered DOWN if CTS couldn't launch (e.g. locked screen)
            val down = bufferedDown
            reset()
            if (down != null) {
                runCatching {
                    // Use reflection fallback on original method if needed
                    touchMethod.invoke(view, down)
                }
                down.recycle()
            }
        }

        private fun isValidVivoCornerAngle(dx: Float, dy: Float): Boolean {
            if (dx <= 0f || dy <= 0f) return false
            val deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble()))
            return deg > VIVO_CORNER_MIN_ANGLE_DEG && deg < VIVO_CORNER_MAX_ANGLE_DEG
        }

        private fun triggerCts(source: String): Boolean {
            val launched = CtsNativeLauncher.launchFromNavigation(
                view.context,
                classLoader,
                CtsNativeLauncher.ENTRYPOINT_LONG_PRESS_NAV_HANDLE,
                delayMs = getTriggerDelayMs(),
            ) {
                cancelVivoLauncherGesture()
            }
            if (launched) {
                view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                module.log(Log.INFO, TAG, "Triggered Circle to Search via $source")
            }
            return launched
        }

        private fun cancelVivoLauncherGesture() {
            runCatching {
                val helperCls = Class.forName(
                    "com.vivo.upslide.dependency.VivoLauncherHelper",
                    false,
                    classLoader,
                )
                // OriginOS 6 / 7 (obfuscated): k(Context) -> j() + u/v/p(boolean)
                val os6Done = runCatching {
                    val helper = helperCls.getMethod("k", Context::class.java).invoke(null, view.context)
                    helper?.javaClass?.getMethod("j")?.invoke(helper)
                    var statusDone = false
                    for (name in arrayOf("u", "v", "p")) {
                        val ok = runCatching {
                            helper?.javaClass?.getMethod(name, Boolean::class.javaPrimitiveType)
                                ?.invoke(helper, false)
                            true
                        }.getOrDefault(false)
                        if (ok) {
                            statusDone = true
                            if (name != "p") break
                        }
                    }
                    if (!statusDone) error("no side-slip status method")
                    true
                }.getOrDefault(false)
                // OriginOS 5 (unobfuscated): getInstance(Context) -> cancelRecentAnimation() + onSideSlipStatusChanged(boolean)
                if (!os6Done) {
                    val helper = helperCls.getMethod("getInstance", Context::class.java).invoke(null, view.context)
                    runCatching { helper?.javaClass?.getMethod("cancelRecentAnimation")?.invoke(helper) }
                    val sideSlipDone = runCatching {
                        helper?.javaClass?.getMethod("onSideSlipStatusChanged", Boolean::class.javaPrimitiveType)
                            ?.invoke(helper, false)
                        true
                    }.getOrDefault(false)
                    if (!sideSlipDone) {
                        runCatching {
                            helper?.javaClass?.getMethod("notifyGestureBarShrink", Boolean::class.javaPrimitiveType)
                                ?.invoke(helper, false)
                        }
                    }
                }
            }
        }

        private fun replayAndReset(invokeOriginal: (MotionEvent) -> Any?) {
            view.removeCallbacks(this)
            val down = bufferedDown
            bufferedDown = null
            mode = Mode.IDLE
            if (down != null) {
                runCatching { invokeOriginal(down) }
                down.recycle()
            }
        }

        private fun recycleDown() {
            bufferedDown?.recycle()
            bufferedDown = null
        }

        fun reset() {
            view.removeCallbacks(this)
            mode = Mode.IDLE
            recycleDown()
        }

        override fun onViewAttachedToWindow(v: View) {
            // No-op: gesture buffer only needs cleanup on detach.
        }

        override fun onViewDetachedFromWindow(v: View) {
            reset()
        }
    }

    companion object {
        private const val TAG = "OriginHooks/CtsVivoGesture"
        private const val KEY_VIVO_LEFT_BOTTOM_CORNER =
            "navigation_gesture_left_bottom_corner_side"
        private const val VALUE_CORNER_NONE = "side_none"
        private const val VIVO_CORNER_ZONE_DP = 48f
        private const val VIVO_CORNER_DRAG_DP = 36f
        private const val VIVO_CORNER_FLICK_DP = 24f
        private const val VIVO_CORNER_MIN_ANGLE_DEG = 20.0
        private const val VIVO_CORNER_MAX_ANGLE_DEG = 70.0
    }
}
