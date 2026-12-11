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
import io.github.libxposed.api.XposedModule
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.abs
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
    private val module: XposedModule,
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
        // 1. Hook NavigationSettingsUtils.getLeftBottomCornerSideGestureValue(...) -> "side_none"
        runCatching {
            val utilCls = Class.forName(
                "com.vivo.upslide.navigation.settings.misc.NavigationSettingsUtils",
                false,
                cl,
            )
            for (m in utilCls.declaredMethods) {
                if (m.name == "getLeftBottomCornerSideGestureValue" && m.returnType == String::class.java) {
                    module.hook(m)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (isEnabled() && isCornerSwipeEnabled()) {
                                return@intercept VALUE_CORNER_NONE
                            }
                            chain.proceed()
                        }
                }
            }
            module.log(Log.INFO, TAG, "Hooked NavigationSettingsUtils.getLeftBottomCornerSideGestureValue")
        }

        // 2. Hook NavigationConfiguration.getGestureSlideLeftBottomCornerOrder() -> "side_none"
        runCatching {
            val cfgCls = Class.forName(
                "com.vivo.upslide.navigation.NavigationConfiguration",
                false,
                cl,
            )
            val m = cfgCls.getDeclaredMethod("getGestureSlideLeftBottomCornerOrder")
            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (isEnabled() && isCornerSwipeEnabled()) {
                        return@intercept VALUE_CORNER_NONE
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked NavigationConfiguration.getGestureSlideLeftBottomCornerOrder")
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

                    // 1. Check expanded bottom-left corner zone:
                    //    - Bottom bar: left ~32% of screen width (up to 125dp)
                    //    - Left bar: lower ~22% of screen height (up to 175dp from bottom)
                    val cornerWidthPx = min(dm.widthPixels * 0.32f, 125f * density)
                    val cornerHeightPx = min(dm.heightPixels * 0.22f, 175f * density)
                    val inBottomLeftCorner = allowCornerSwipe && if (isBottomBar) {
                        downRawX <= cornerWidthPx
                    } else {
                        downRawY >= dm.heightPixels - cornerHeightPx
                    }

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
                            val triggerDist = 26f * view.resources.displayMetrics.density

                            if (dist >= slop * 0.85f) {
                                // Preserve native horizontal Back (on Left bar) and bottom-bar app-switch (on Bottom bar)
                                val clearlyNotGoogleSwipe = if (isBottomBar) {
                                    dy < -slop * 0.4f ||
                                        dx < -slop * 0.9f ||
                                        (dist >= slop * 1.4f && dx > dy * 2.4f)
                                } else {
                                    dx < -slop * 0.4f ||
                                        dy < -slop * 0.4f ||
                                        (dist >= slop * 1.4f && dx > dy * 2.0f)
                                }

                                if (clearlyNotGoogleSwipe) {
                                    replayAndReset(invokeOriginal)
                                    return false
                                }

                                val validTrigger = if (isBottomBar) {
                                    dist >= triggerDist && dy > slop * 0.55f && dx >= -slop * 0.4f
                                } else {
                                    dist >= triggerDist && dy > slop * 0.55f && dx > slop * 0.25f && dy >= dx * 0.40f
                                }
                                if (validTrigger) {
                                    mode = Mode.CLAIMED
                                    recycleDown()
                                    if (triggerCts("corner_swipe")) {
                                        return true
                                    }
                                    reset()
                                    return false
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
                            // Support quick flicks that lift before a late ACTION_MOVE crosses triggerDist
                            if (event.actionMasked == MotionEvent.ACTION_UP) {
                                val dx = event.rawX - downRawX
                                val dy = downRawY - event.rawY
                                val dist = hypot(dx, dy)
                                val quickTriggerDist = 20f * view.resources.displayMetrics.density
                                val quickValid = if (isBottomBar) {
                                    dist >= quickTriggerDist && dy > slop * 0.5f && dx >= -slop * 0.4f && dx <= dy * 2.4f
                                } else {
                                    dist >= quickTriggerDist && dy > slop * 0.5f && dx > slop * 0.25f && dy >= dx * 0.40f
                                }
                                if (quickValid) {
                                    mode = Mode.CLAIMED
                                    recycleDown()
                                    val ok = triggerCts("corner_flick")
                                    reset()
                                    if (ok) return true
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
                // OriginOS 6 (obfuscated): k(Context) -> j() + u(boolean)
                val os6Done = runCatching {
                    val helper = helperCls.getMethod("k", Context::class.java).invoke(null, view.context)
                    helper?.javaClass?.getMethod("j")?.invoke(helper)
                    helper?.javaClass?.getMethod("u", Boolean::class.javaPrimitiveType)?.invoke(helper, false)
                    true
                }.getOrDefault(false)
                // OriginOS 5 (unobfuscated): getInstance(Context) -> cancelRecentAnimation() + notifyGestureBarShrink(boolean)
                if (!os6Done) {
                    val helper = helperCls.getMethod("getInstance", Context::class.java).invoke(null, view.context)
                    runCatching { helper?.javaClass?.getMethod("cancelRecentAnimation")?.invoke(helper) }
                    runCatching {
                        helper?.javaClass?.getMethod("notifyGestureBarShrink", Boolean::class.javaPrimitiveType)
                            ?.invoke(helper, false)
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

        override fun onViewAttachedToWindow(v: View) {}

        override fun onViewDetachedFromWindow(v: View) {
            reset()
        }
    }

    companion object {
        private const val TAG = "OriginHooks/CtsVivoGesture"
        private const val KEY_VIVO_LEFT_BOTTOM_CORNER =
            "navigation_gesture_left_bottom_corner_side"
        private const val VALUE_CORNER_NONE = "side_none"
    }
}
