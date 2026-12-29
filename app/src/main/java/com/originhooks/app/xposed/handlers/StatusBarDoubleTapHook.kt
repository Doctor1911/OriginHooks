package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserHandle
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.util.function.Consumer
import kotlin.math.hypot

/**
 * Feature #37 (com.android.systemui, Dual OriginOS 5 + OriginOS 6):
 * Status Bar Double-Tap Gestures (Left / Right split).
 *
 * Hooks `PhoneStatusBarView.onInterceptTouchEvent` and `onTouchEvent` (identical on OriginOS 5 & 6)
 * without consuming single taps or swipe-down gestures (Notification Shade / Control Center).
 * Supports independent Left (0–50%) and Right (50–100%) double-tap actions:
 * Sleep/Lock, Native Screenshot, Native Screen Record (SmartShot), Flashlight,
 * Expand Notifications, Expand Quick Settings, or Launch any App / specific Activity.
 */
class StatusBarDoubleTapHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_STATUS_BAR_DOUBLE_TAP)

    @Volatile private var enabled: Boolean = false
    @Volatile private var leftAction: String = HookPreferences.SB_DT_ACTION_SLEEP
    @Volatile private var rightAction: String = HookPreferences.SB_DT_ACTION_SCREENSHOT
    @Volatile private var leftTarget: String = ""
    @Volatile private var rightTarget: String = ""
    @Volatile private var hapticEnabled: Boolean = true
    @Volatile private var tornDown: Boolean = false
    @Volatile private var systemUiClassLoader: ClassLoader? = null

    private val mainHandler = Handler(Looper.getMainLooper())

    // Double-tap state (main UI thread only)
    private var lastProcessedEventTime: Long = -1L
    private var lastProcessedAction: Int = -1
    private var downRawX: Float = 0f
    private var downRawY: Float = 0f
    private var downTimeMs: Long = 0L
    private var movedBeyondSlop: Boolean = false
    private var lastTapRawX: Float = 0f
    private var lastTapRawY: Float = 0f
    private var lastTapTimeMs: Long = 0L
    private var lastTapWasLeft: Boolean = false
    private var doubleTapJustFiredEventTime: Long = -1L
    private var replayingScrollTop: Boolean = false
    private var pendingScrollTopRunnable: Runnable? = null
    private var pendingScrollTopEvent: MotionEvent? = null

    // Torch state tracker
    @Volatile private var torchCameraId: String? = null
    @Volatile private var torchEnabled: Boolean = false
    @Volatile private var torchCallbackRegistered: Boolean = false
    @Volatile private var torchContext: Context? = null
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId || torchCameraId == null) {
                torchEnabled = enabled
            }
        }
    }

    fun install(classLoader: ClassLoader) {
        tornDown = false
        systemUiClassLoader = classLoader
        reloadConfig()
        hookPhoneStatusBarView(classLoader)
        hookIslandTouchBridge(classLoader)
        hookStatusBarScrollToTop(classLoader)
    }

    fun cleanupForHotReload() {
        tornDown = true
        cancelPendingScrollTop()
        mainHandler.removeCallbacksAndMessages(null)
        if (torchCallbackRegistered) {
            runCatching {
                val cm = torchContext?.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                cm?.unregisterTorchCallback(torchCallback)
            }
            torchCallbackRegistered = false
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key.startsWith("sb_dt_")
        ) {
            reloadConfig()
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        leftAction = runCatching {
            prefs.getString(HookPreferences.KEY_SB_DT_LEFT_ACTION, HookPreferences.SB_DT_ACTION_SLEEP)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.SB_DT_ACTION_SLEEP }
        rightAction = runCatching {
            prefs.getString(HookPreferences.KEY_SB_DT_RIGHT_ACTION, HookPreferences.SB_DT_ACTION_SCREENSHOT)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.SB_DT_ACTION_SCREENSHOT }
        leftTarget = runCatching {
            prefs.getString(HookPreferences.KEY_SB_DT_LEFT_TARGET, "")
        }.getOrNull().orEmpty()
        rightTarget = runCatching {
            prefs.getString(HookPreferences.KEY_SB_DT_RIGHT_TARGET, "")
        }.getOrNull().orEmpty()
        hapticEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_DT_HAPTIC, true)
        }.getOrDefault(true)
    }

    private fun hookPhoneStatusBarView(cl: ClassLoader) {
        runCatching {
            val viewCls = Class.forName(
                "com.android.systemui.statusbar.phone.PhoneStatusBarView",
                false,
                cl,
            )
            var hooked = 0
            for (methodName in arrayOf("onInterceptTouchEvent", "onTouchEvent")) {
                val m = runCatching {
                    viewCls.getDeclaredMethod(methodName, MotionEvent::class.java)
                }.getOrNull() ?: continue
                m.isAccessible = true
                module.hook(m)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        if (enabled && !tornDown) {
                            val view = chain.thisObject as? View
                            val ev = chain.getArg(0) as? MotionEvent
                            if (view != null && ev != null) {
                                handleTouchEvent(view, ev)
                            }
                        }
                        chain.proceed()
                    }
                hooked++
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked PhoneStatusBarView touch ($hooked methods)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "PhoneStatusBarView hook failed: ${err.message}")
        }
    }

    /**
     * When Origin Island (music / live activity capsule) is active on OriginOS 5 & 6,
     * IslandTouchableRegionManager expands IslandWindowView across the entire status bar width
     * and forwards touches via VivoStatusBarIsLandInjector.onIslandTouch(View, MotionEvent)
     * directly to mTouchEventHandler — bypassing PhoneStatusBarView completely.
     * Hooking onIslandTouch restores left/right status-bar double-tap while ignoring taps
     * directly on the center capsule pill or expanded Island card.
     */
    private fun hookIslandTouchBridge(cl: ClassLoader) {
        runCatching {
            val injectorCls = Class.forName(
                "com.vivo.systemui.plugin.VivoStatusBarIsLandInjector",
                false,
                cl,
            )
            val m = injectorCls.declaredMethods.firstOrNull { method ->
                method.name == "onIslandTouch" &&
                    method.parameterTypes.any { it == MotionEvent::class.java }
            } ?: return@runCatching
            m.isAccessible = true

            val ctxField = runCatching {
                injectorCls.getDeclaredField("mContext").apply { isAccessible = true }
            }.getOrNull()
            val stateField = runCatching {
                injectorCls.getDeclaredField("mIslandCurState").apply { isAccessible = true }
            }.getOrNull()
            val widthField = runCatching {
                injectorCls.getDeclaredField("mIslandWidth").apply { isAccessible = true }
            }.getOrNull()
            val transXField = runCatching {
                injectorCls.getDeclaredField("mIslandTranslationX").apply { isAccessible = true }
            }.getOrNull()

            module.hook(m)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (enabled && !tornDown) {
                        val injector = chain.thisObject
                        val args = chain.args
                        val view = args.firstOrNull { it is View } as? View
                        val ev = args.firstOrNull { it is MotionEvent } as? MotionEvent
                        val ctx = view?.context ?: runCatching { ctxField?.get(injector) as? Context }.getOrNull()
                        if (ctx != null && ev != null) {
                            val islandState = runCatching { stateField?.getInt(injector) ?: 0 }.getOrDefault(0)
                            // State 4 = expanded Island card; ignore touches on expanded card
                            if (islandState != 4) {
                                val dm = ctx.resources.displayMetrics
                                val sbResId = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
                                val sbHeight = if (sbResId > 0) {
                                    ctx.resources.getDimensionPixelSize(sbResId).toFloat()
                                } else {
                                    48f * dm.density
                                }
                                val islandW = runCatching { widthField?.getFloat(injector) ?: 0f }.getOrDefault(0f)
                                val transX = runCatching { transXField?.getFloat(injector) ?: 0f }.getOrDefault(0f)
                                val centerX = dm.widthPixels * 0.5f + transX
                                val halfW = islandW * 0.5f
                                val onCapsule = islandW > 0f &&
                                    ev.rawX >= (centerX - halfW) &&
                                    ev.rawX <= (centerX + halfW)
                                val inStatusBarBand = ev.rawY <= (sbHeight * 1.5f)
                                if (inStatusBarBand && !onCapsule) {
                                    handleTouchEvent(ctx, view, ev)
                                } else if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                                    // Reset tap tracking if user tapped on the capsule itself
                                    movedBeyondSlop = true
                                    lastTapTimeMs = 0L
                                }
                            }
                        }
                    }
                    chain.proceed()
                }
            module.log(Log.INFO, TAG, "Hooked VivoStatusBarIsLandInjector.onIslandTouch (OS 5 & 6 Island compat)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "VivoStatusBarIsLandInjector hook skipped: ${err.message}")
        }
    }

    /**
     * OriginOS `StatusBarWindowTouchHelper.handleTouchEvent` injects `KeyEvent(542)` ("scroll to top")
     * immediately on every status-bar single-tap `ACTION_UP`. When Status Bar Double-Tap is active
     * on the tapped half, defer Tap #1's scroll-to-top until the double-tap window expires and
     * suppress it completely whenever Tap #2 completes a double-tap.
     */
    private fun hookStatusBarScrollToTop(cl: ClassLoader) {
        runCatching {
            val helperCls = Class.forName(
                "com.vivo.systemui.statusbar.phone.StatusBarWindowTouchHelper",
                false,
                cl,
            )
            val handleM = helperCls.getDeclaredMethod("handleTouchEvent", MotionEvent::class.java)
            handleM.isAccessible = true
            val handlerField = runCatching {
                helperCls.getDeclaredField("mMainHandler").apply { isAccessible = true }
            }.getOrNull()
            val longPressField = runCatching {
                helperCls.getDeclaredField("mPerformLongPress").apply { isAccessible = true }
            }.getOrNull()

            module.hook(handleM)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    if (!enabled || tornDown || replayingScrollTop) {
                        return@intercept chain.proceed()
                    }
                    val helper = chain.thisObject
                    val ev = chain.getArg(0) as? MotionEvent ?: return@intercept chain.proceed()
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            // A second touch started before the single-tap window expired: cancel deferred scroll-to-top
                            cancelPendingScrollTop()
                            chain.proceed()
                        }
                        MotionEvent.ACTION_UP -> {
                            val t = ev.eventTime
                            if (t == doubleTapJustFiredEventTime) {
                                // Double-tap completed: cancel long-press timer & swallow KeyEvent(542) scroll-to-top
                                cancelPendingScrollTop()
                                cancelHelperLongPress(helper, handlerField, longPressField)
                                return@intercept null
                            }
                            if (lastTapTimeMs > 0L && t == lastTapTimeMs) {
                                // Tap #1 on an active double-tap side: cancel long-press timer and wait to see
                                // whether Tap #2 arrives before letting Vivo inject scroll-to-top.
                                cancelHelperLongPress(helper, handlerField, longPressField)
                                cancelPendingScrollTop()
                                val cloned = MotionEvent.obtain(ev)
                                pendingScrollTopEvent = cloned
                                val runnable = Runnable {
                                    val replayEv = pendingScrollTopEvent
                                    pendingScrollTopEvent = null
                                    pendingScrollTopRunnable = null
                                    if (replayEv == null) return@Runnable
                                    try {
                                        if (!tornDown && helper != null) {
                                            replayingScrollTop = true
                                            try {
                                                handleM.invoke(helper, replayEv)
                                            } finally {
                                                replayingScrollTop = false
                                            }
                                        }
                                    } catch (_: Throwable) {
                                        // Best-effort single-tap scroll-to-top replay
                                    } finally {
                                        replayEv.recycle()
                                    }
                                }
                                pendingScrollTopRunnable = runnable
                                mainHandler.postDelayed(runnable, MAX_DOUBLE_TAP_MS + 20L)
                                return@intercept null
                            }
                            chain.proceed()
                        }
                        else -> chain.proceed()
                    }
                }
            module.log(Log.INFO, TAG, "Hooked StatusBarWindowTouchHelper (suppress scroll-to-top on double-tap)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "StatusBarWindowTouchHelper hook skipped: ${err.message}")
        }
    }

    private fun cancelHelperLongPress(
        helper: Any?,
        handlerField: java.lang.reflect.Field?,
        longPressField: java.lang.reflect.Field?,
    ) {
        if (helper == null || handlerField == null || longPressField == null) return
        runCatching {
            val h = handlerField.get(helper) as? Handler
            val r = longPressField.get(helper) as? Runnable
            if (h != null && r != null) h.removeCallbacks(r)
        }
    }

    private fun cancelPendingScrollTop() {
        pendingScrollTopRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingScrollTopRunnable = null
        pendingScrollTopEvent?.let { runCatching { it.recycle() } }
        pendingScrollTopEvent = null
    }

    private fun handleTouchEvent(view: View, ev: MotionEvent) {
        handleTouchEvent(view.context, view, ev)
    }

    private fun handleTouchEvent(ctx: Context, view: View?, ev: MotionEvent) {
        val action = ev.actionMasked
        val eventTime = ev.eventTime
        // Deduplicate when both onInterceptTouchEvent, onTouchEvent, or onIslandTouch see the exact same MotionEvent
        if (eventTime == lastProcessedEventTime && action == lastProcessedAction) {
            return
        }
        lastProcessedEventTime = eventTime
        lastProcessedAction = action

        if (ev.pointerCount > 1) {
            movedBeyondSlop = true
            return
        }

        val vc = ViewConfiguration.get(ctx)
        val touchSlop = vc.scaledTouchSlop.toFloat()
        val doubleTapSlop = vc.scaledDoubleTapSlop.toFloat().coerceAtLeast(touchSlop * 3f)

        when (action) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = ev.rawX
                downRawY = ev.rawY
                downTimeMs = eventTime
                movedBeyondSlop = false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!movedBeyondSlop) {
                    val dist = hypot((ev.rawX - downRawX).toDouble(), (ev.rawY - downRawY).toDouble()).toFloat()
                    if (dist > touchSlop) {
                        movedBeyondSlop = true
                    }
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                movedBeyondSlop = true
            }

            MotionEvent.ACTION_UP -> {
                if (movedBeyondSlop) return
                val tapDuration = eventTime - downTimeMs
                if (tapDuration > MAX_SINGLE_TAP_MS) return

                val widthPx = ctx.resources.displayMetrics.widthPixels.coerceAtLeast(1)
                val isLeft = ev.rawX < (widthPx * 0.5f)
                val chosenAction = if (isLeft) leftAction else rightAction
                if (chosenAction == HookPreferences.SB_DT_ACTION_NONE) {
                    lastTapTimeMs = 0L
                    return
                }

                val dt = eventTime - lastTapTimeMs
                val tapDist = hypot(
                    (ev.rawX - lastTapRawX).toDouble(),
                    (ev.rawY - lastTapRawY).toDouble(),
                ).toFloat()

                if (lastTapTimeMs > 0L &&
                    dt in MIN_DOUBLE_TAP_GAP_MS..MAX_DOUBLE_TAP_MS &&
                    isLeft == lastTapWasLeft &&
                    tapDist <= doubleTapSlop
                ) {
                    lastTapTimeMs = 0L
                    doubleTapJustFiredEventTime = eventTime
                    cancelPendingScrollTop()
                    if (hapticEnabled) {
                        runCatching {
                            if (view != null) {
                                view.performHapticFeedback(
                                    HapticFeedbackConstants.CLOCK_TICK,
                                    HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING,
                                )
                            } else {
                                val vib = ctx.getSystemService(Vibrator::class.java)
                                vib?.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK))
                            }
                        }
                    }
                    val target = if (isLeft) leftTarget else rightTarget
                    val appCtx = ctx.applicationContext ?: ctx
                    mainHandler.post {
                        if (!tornDown) {
                            executeAction(appCtx, chosenAction, target)
                        }
                    }
                } else {
                    lastTapRawX = ev.rawX
                    lastTapRawY = ev.rawY
                    lastTapTimeMs = eventTime
                    lastTapWasLeft = isLeft
                }
            }
        }
    }

    private fun executeAction(ctx: Context, action: String, target: String) {
        val locked = runCatching {
            (ctx.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)?.isKeyguardLocked == true
        }.getOrDefault(false)

        when (action) {
            HookPreferences.SB_DT_ACTION_SLEEP -> performSleep(ctx)
            HookPreferences.SB_DT_ACTION_SCREENSHOT -> if (!locked) performScreenshot(ctx)
            HookPreferences.SB_DT_ACTION_SCREEN_RECORD -> if (!locked) performScreenRecord(ctx)
            HookPreferences.SB_DT_ACTION_FLASHLIGHT -> toggleFlashlight(ctx)
            HookPreferences.SB_DT_ACTION_LAUNCH_ACTIVITY -> if (!locked) launchCustomActivity(ctx, target)
        }
    }

    @SuppressLint("PrivateApi")
    private fun performSleep(ctx: Context) {
        runCatching {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            val goToSleep = PowerManager::class.java.getMethod("goToSleep", Long::class.javaPrimitiveType)
            goToSleep.invoke(pm, SystemClock.uptimeMillis())
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "performSleep failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun performScreenshot(ctx: Context) {
        val ok = runCatching {
            val helperCls = Class.forName("com.android.internal.util.ScreenshotHelper")
            val helper = helperCls.getConstructor(Context::class.java).newInstance(ctx)
            val m = helperCls.getMethod(
                "takeScreenshot",
                Int::class.javaPrimitiveType,
                Handler::class.java,
                Consumer::class.java,
            )
            // Source 98 is OriginOS QS tile screenshot source (verified in VivoScreenshotControllerImpl)
            m.invoke(helper, 98, mainHandler, null)
            true
        }.getOrDefault(false)

        if (!ok) {
            runCatching {
                val intent = Intent("vivo.intent.action.TAKE_SCREEN_SHOT")
                ctx.sendBroadcast(intent)
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "performScreenshot fallback failed: ${err.message}")
            }
        }
    }

    private fun performScreenRecord(ctx: Context) {
        val ok = runCatching {
            val intent = Intent("vivo.action.ACTION_FLOAT_MAIN_WINDOW").apply {
                setPackage("com.vivo.smartshot")
                putExtra("send_package_name_intent", "com.vivo.upslide")
                putExtra("action_intent", "launch_screen_record")
            }
            ctx.startService(intent) != null
        }.getOrDefault(false)

        if (!ok) {
            runCatching {
                val fallback = Intent("com.vivo.smartshot.fullscreenrecorder.START").apply {
                    setPackage("com.vivo.smartshot")
                }
                ctx.startService(fallback)
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "performScreenRecord failed: ${err.message}")
            }
        }
    }

    private fun toggleFlashlight(ctx: Context) {
        runCatching {
            val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            if (!torchCallbackRegistered) {
                torchContext = ctx
                cm.registerTorchCallback(torchCallback, mainHandler)
                torchCallbackRegistered = true
            }
            val camId = torchCameraId ?: cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return
            torchCameraId = camId
            val next = !torchEnabled
            cm.setTorchMode(camId, next)
            torchEnabled = next
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "toggleFlashlight failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun launchCustomActivity(ctx: Context, rawTarget: String) {
        val trimmed = rawTarget.trim()
        if (trimmed.isEmpty()) {
            module.log(Log.WARN, TAG, "launchCustomActivity skipped: empty target")
            return
        }
        val slash = trimmed.indexOf('/')
        val pkg = if (slash > 0) trimmed.substring(0, slash).trim() else trimmed
        val rawCls = if (slash > 0) trimmed.substring(slash + 1).trim() else ""
        if (pkg.isEmpty()) return

        val intent = if (rawCls.isNotEmpty()) {
            val fullCls = if (rawCls.startsWith(".")) pkg + rawCls else rawCls
            Intent().apply {
                component = ComponentName(pkg, fullCls)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
                )
            }
        } else {
            val pm = ctx.packageManager
            val launch = pm.getLaunchIntentForPackage(pkg)
                ?: runCatching {
                    val mainIntent = Intent(Intent.ACTION_MAIN).setPackage(pkg)
                    val ri = pm.queryIntentActivities(mainIntent, 0)
                        .firstOrNull { it.activityInfo != null && it.activityInfo.exported }
                    ri?.activityInfo?.let { ai ->
                        Intent(Intent.ACTION_MAIN).apply {
                            component = ComponentName(ai.packageName, ai.name)
                        }
                    }
                }.getOrNull()
            launch?.apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
                )
            }
        }
        if (intent == null) {
            module.log(Log.WARN, TAG, "launchCustomActivity($trimmed): unable to resolve intent")
            return
        }

        val optionsBundle: Bundle? = runCatching {
            val opts = ActivityOptions.makeBasic()
            runCatching {
                ActivityOptions::class.java
                    .getMethod("setPendingIntentBackgroundActivityStartMode", Int::class.javaPrimitiveType)
                    .invoke(opts, 1) // MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
            opts.toBundle()
        }.getOrNull()

        // Tier 1: SystemUI ActivityStarter (preferred on OriginOS 5 & 6, handles BAL & shade)
        val startedViaStarter = runCatching {
            val cl = systemUiClassLoader ?: ctx.classLoader
            val depCls = Class.forName("com.android.systemui.Dependency", false, cl)
            val starterCls = Class.forName("com.android.systemui.plugins.ActivityStarter", false, cl)
            val starter = depCls.getMethod("get", Class::class.java).invoke(null, starterCls)
                ?: return@runCatching false
            val postM = runCatching {
                starterCls.getMethod("postStartActivityDismissingKeyguard", Intent::class.java, Int::class.javaPrimitiveType)
            }.getOrNull()
            if (postM != null) {
                postM.invoke(starter, intent, 0)
                return@runCatching true
            }
            val startM = runCatching {
                starterCls.getMethod("startActivity", Intent::class.java, Boolean::class.javaPrimitiveType)
            }.getOrNull()
            if (startM != null) {
                startM.invoke(starter, intent, true)
                return@runCatching true
            }
            false
        }.getOrDefault(false)
        if (startedViaStarter) return

        // Tier 2: startActivityAsUser(Intent, Bundle, UserHandle.CURRENT)
        val startedWithOptions = runCatching {
            val currentUser = UserHandle::class.java.getField("CURRENT").get(null) as UserHandle
            val m = Context::class.java.getMethod(
                "startActivityAsUser",
                Intent::class.java,
                Bundle::class.java,
                UserHandle::class.java,
            )
            m.invoke(ctx, intent, optionsBundle, currentUser)
            true
        }.getOrDefault(false)
        if (startedWithOptions) return

        // Tier 3: startActivityAsUser(Intent, UserHandle.CURRENT)
        val startedAsUser = runCatching {
            val currentUser = UserHandle::class.java.getField("CURRENT").get(null) as UserHandle
            val m = Context::class.java.getMethod(
                "startActivityAsUser",
                Intent::class.java,
                UserHandle::class.java,
            )
            m.invoke(ctx, intent, currentUser)
            true
        }.getOrDefault(false)
        if (startedAsUser) return

        // Tier 4: Direct ctx.startActivity
        runCatching {
            if (optionsBundle != null) {
                ctx.startActivity(intent, optionsBundle)
            } else {
                ctx.startActivity(intent)
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "launchCustomActivity($trimmed) failed: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "OriginHooks/SbDoubleTap"
        private const val MAX_SINGLE_TAP_MS = 260L
        private const val MIN_DOUBLE_TAP_GAP_MS = 35L
        private const val MAX_DOUBLE_TAP_MS = 340L
    }
}
