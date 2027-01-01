package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.VivoBatteryPowerHelper
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.util.VietnameseLunarCalendar
import io.github.libxposed.api.XposedInterface
import java.io.BufferedReader
import java.io.FileInputStream
import java.io.InputStreamReader
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Feature #29 (com.android.systemui, Dual OriginOS 5 + OriginOS 6):
 * Custom Status Bar (Tuỳ biến thanh trạng thái).
 *
 * Verified against both OriginOS 5 (API 35) and OriginOS 6 (API 36) `SystemUI.apk` + `framework.jar`:
 * 1. Live Status Bar Height Expansion (`0..12 dp`):
 *    Hooks `SystemBarUtils.getStatusBarHeight(Resources, DisplayCutout)` &
 *    `SystemBarUtils.getStatusBarHeightForRotation(Context, int)` in portrait orientation and calls
 *    `StatusBarWindowController(Impl).refreshStatusBarHeight()` + `PhoneStatusBarView.updateStatusBarHeight()`
 *    so both the bar window and app WindowInsets update live with zero reboot.
 * 2. Left side (2-line Clock via `SpannableStringBuilder` inside top `Clock`):
 *    Supports solar date, accurate Vietnamese lunar calendar (UTC+7), combined solar+lunar, custom
 *    text, battery temp/charging power, and optional seconds (`mShowSeconds`). Automatically inherits
 *    dark/light tint and Atomic Island / fullscreen fade animations.
 * 3. Right side (2-line overlay inside `PhoneStatusBarView` end-side container):
 *    Adds a lightweight tagged `TextView` neatly below the right system icons and shifts the icon
 *    row upward slightly when active, syncing dark/light tint directly from the top `Clock`.
 */
class CustomStatusBarHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_CUSTOM_STATUS_BAR)

    @Volatile private var enabled: Boolean = false
    @Volatile private var extraHeightDp: Int = 0
    @Volatile private var showSeconds: Boolean = false
    @Volatile private var clockScalePct: Int = 100
    @Volatile private var rightIconScalePct: Int = 100
    @Volatile private var landscapeAdapt: Boolean = true
    @Volatile private var landscapeExtraHeightDp: Int = 6
    @Volatile private var batteryUnit: String = HookPreferences.SB_BATTERY_UNIT_W
    @Volatile private var batteryRefreshMs: Int = 3000
    @Volatile private var tempRefreshMs: Int = 3000
    @Volatile private var cpuRefreshMs: Int = 2000
    @Volatile private var cpuFreqRefreshMs: Int = 2000
    @Volatile private var gpuRefreshMs: Int = 2000
    @Volatile private var showBatteryTemp: Boolean = true
    @Volatile private var showBatteryPower: Boolean = true
    @Volatile private var showCpuUsage: Boolean = false
    @Volatile private var showCpuFreq: Boolean = false
    @Volatile private var showGpuUsage: Boolean = false
    @Volatile private var showCurrentFps: Boolean = false
    @Volatile private var fpsRefreshMs: Int = 1000
    @Volatile private var cachedTempStr: String = ""
    @Volatile private var lastTempSampleMs: Long = 0L
    @Volatile private var cachedPowerStr: String = ""
    @Volatile private var lastPowerSampleMs: Long = 0L
    @Volatile private var cachedCpuPct: Int = -1
    @Volatile private var lastCpuPctSampleMs: Long = 0L
    @Volatile private var cachedCpuGhz: Float = -1f
    @Volatile private var lastCpuFreqSampleMs: Long = 0L
    @Volatile private var cachedGpuPct: Int = -1
    @Volatile private var lastGpuSampleMs: Long = 0L
    @Volatile private var prevCpuTotal: Long = 0L
    @Volatile private var prevCpuIdle: Long = 0L
    @Volatile private var cachedCpuMaxFreqs: IntArray? = null
    private val fpsWorkerLock = Any()
    @Volatile private var fpsWorkerThread: HandlerThread? = null
    @Volatile private var fpsWorkerHandler: Handler? = null
    @Volatile private var fpsDumpExecutor: ExecutorService? = null
    @Volatile private var sfBinderCache: IBinder? = null
    @Volatile private var fpsPollScheduled: Boolean = false
    @Volatile private var cachedFpsLayer: String = ""
    @Volatile private var cachedFpsPkg: String = ""
    @Volatile private var lastFpsLayerScanMs: Long = 0L
    @Volatile private var liveMeasuredFps: Int = -1
    @Volatile private var liveMeasuredFpsMs: Long = 0L
    @Volatile private var leftTextSp: Int = 9
    @Volatile private var rightTextSp: Int = 9
    @Volatile private var leftFontWeight: Int = 500
    @Volatile private var rightFontWeight: Int = 500
    @Volatile private var lockLeftFontWeight: Int = 500
    @Volatile private var leftContent: String = HookPreferences.SB_CONTENT_SOLAR_LUNAR
    @Volatile private var rightContent: String = HookPreferences.SB_CONTENT_CUSTOM
    @Volatile private var leftCustomText: String = ""
    @Volatile private var rightCustomText: String = ""
    @Volatile private var leftColorInt: Int? = null
    @Volatile private var rightColorInt: Int? = null
    @Volatile private var leftRgbMode: String = HookPreferences.SB_RGB_OFF
    @Volatile private var rightRgbMode: String = HookPreferences.SB_RGB_OFF
    @Volatile private var lockLeftRgbMode: String = HookPreferences.SB_RGB_OFF
    @Volatile private var leftRgbColors: IntArray = intArrayOf(0xFFFF4D6D.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt())
    @Volatile private var rightRgbColors: IntArray = intArrayOf(0xFFFF4D6D.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt())
    @Volatile private var lockLeftRgbColors: IntArray = intArrayOf(0xFFFF4D6D.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt())
    @Volatile private var rgbSpeed: Int = 5
    @Volatile private var rgbClock: Boolean = false
    @Volatile private var decimalBattery: Boolean = false
    private class WaveSpanState {
        var cachedText: String = ""
        var spans: Array<MutableRgbSpan> = emptyArray()
    }

    private var rgbAccumPhase: Float = 0f
    private var rgbLastFrameMs: Long = 0L
    private var rgbFrameCallbackScheduled: Boolean = false
    private val clockWaveState = WaveSpanState()
    private val leftWaveState = WaveSpanState()
    private val rightWaveState = WaveSpanState()
    private val lockWaveState = WaveSpanState()
    @Volatile private var leftOffsetYDp: Int = 0
    @Volatile private var leftOffsetXDp: Int = 0
    @Volatile private var rightOffsetYDp: Int = 0
    @Volatile private var rightOffsetXDp: Int = 0
    @Volatile private var lockLeftContent: String = HookPreferences.SB_CONTENT_NONE
    @Volatile private var lockLeftCustomText: String = ""
    @Volatile private var lockLeftColorInt: Int? = null
    @Volatile private var lockLeftTextSp: Int = 13
    @Volatile private var lockLeftOffsetYDp: Int = 0
    @Volatile private var lockLeftOffsetXDp: Int = 0

    @Volatile private var clockIconManagerField: Field? = null
    @Volatile private var clockShowSecondsField: Field? = null
    @Volatile private var clockCachedWidthField: Field? = null
    @Volatile private var clockUpdateSecondsMethod: Method? = null
    @Volatile private var clockUpdateDirectlyMethod: Method? = null
    @Volatile private var clockUpdateMethod: Method? = null
    @Volatile private var secondsForcedByUs: Boolean = false
    @Volatile private var defaultClockTextSizePx: Float = 0f
    @Volatile private var defaultClockTypeface: Typeface? = null
    @Volatile private var sbCustomFontEnabled: Boolean = false
    @Volatile private var sbCustomFontToken: Long = 0L
    @Volatile private var loadedSbFontToken: Long = -1L
    @Volatile private var sbCustomTypeface: Typeface? = null
    @Volatile private var lastClockTintColor: Int = Color.WHITE
    private val inClockScaleApply = ThreadLocal<Boolean>()
    private val marqueeOverlay = StatusBarMarqueeOverlay(
        module = module,
        statusBarHeightProvider = {
            val psbv = phoneStatusBarRef?.get()
            if (psbv != null && psbv.visibility == View.VISIBLE && psbv.height > 0) psbv.height else 0
        },
        tintColorProvider = { lastClockTintColor },
        customTypefaceProvider = { resolveCustomSbTypeface(appContext) },
    )

    // Live decimal battery (.xx%) tracking across status bar & keyguard BatteryMeterView instances
    private val batteryMeterRefs = ArrayList<WeakReference<View>>()
    @Volatile private var batteryPercentViewField: Field? = null
    @Volatile private var batteryLevelField: Field? = null
    @Volatile private var batterySetPercentMethod: Method? = null
    @Volatile private var inDecimalBatteryApply: Boolean = false
    @Volatile private var lastBatteryLevel: Int = -1
    @Volatile private var decimalFraction: Double = 0.50
    @Volatile private var lastDecimalTickMs: Long = 0L
    @Volatile private var lastChargeCounterUah: Int = -1
    @Volatile private var levelAnchorCounterUah: Int = -1
    @Volatile private var measuredUahPerPercent: Double = 0.0
    @Volatile private var lastNativeSocDecimal: Int = 0
    @Volatile private var lastNativeSocMs: Long = 0L
    @Volatile private var batteryDesignCapacityMah: Double = 0.0
    @Volatile private var effectiveCapacityUah: Double = 0.0
    @Volatile private var cachedSysfsChargeFullMah: Double = 0.0
    @Volatile private var cachedSysfsChargeFullMs: Long = 0L
    @Volatile private var chargingSignPositive: Boolean? = null
    @Volatile private var tornDown: Boolean = false
    @Volatile private var leftPlainText: String = ""
    @Volatile private var rightPlainText: String = ""
    @Volatile private var lockLeftPlainText: String = ""

    @Volatile private var softVrrInstanceRef: WeakReference<Any>? = null
    @Volatile private var softVrrIsEnableField: Field? = null
    @Volatile private var softVrrHasFunctionField: Field? = null
    @Volatile private var softVrrStatusBarFpsField: Field? = null
    @Volatile private var softVrrGetInstanceMethod: Method? = null
    @Volatile private var softVrrEnhanceFpsMethod: Method? = null
    @Volatile private var softVrrRecoverFpsMethod: Method? = null
    @Volatile private var lastSoftVrrLiftedForRgb: Boolean = false
    private val inSoftVrrApply = ThreadLocal<Boolean>()

    @Volatile private var topClockRef: WeakReference<TextView>? = null
    @Volatile private var leftSubViewRef: WeakReference<TextView>? = null
    @Volatile private var rightSubViewRef: WeakReference<TextView>? = null
    @Volatile private var lockLeftSubViewRef: WeakReference<TextView>? = null
    @Volatile private var phoneStatusBarRef: WeakReference<ViewGroup>? = null
    @Volatile private var keyguardStatusBarRef: WeakReference<ViewGroup>? = null
    @Volatile private var keyguardCarrierField: Field? = null
    @Volatile private var sbContentsField: Field? = null
    @Volatile private var psbvUpdateHeightMethod: Method? = null
    @Volatile private var psbvUpdateWindowHeightMethod: Method? = null
    @Volatile private var windowControllerRef: WeakReference<Any>? = null
    @Volatile private var refreshHeightMethod: Method? = null
    @Volatile private var wcBarHeightField: Field? = null
    @Volatile private var wcLpField: Field? = null
    @Volatile private var wcLpChangedField: Field? = null
    @Volatile private var wcWindowManagerField: Field? = null
    @Volatile private var wcStatusBarWindowViewField: Field? = null
    @Volatile private var wcIsAttachedField: Field? = null
    @Volatile private var initialHeightSynced: Boolean = false
    private val inHeightHook = ThreadLocal<Boolean>()

    @Volatile private var appContext: Context? = null
    @Volatile private var batteryReceiverRegistered: Boolean = false
    @Volatile private var latestBatteryText: String = ""
    @Volatile private var lastTempTenths: Int = -1
    @Volatile private var lastVoltageMv: Int = -1
    @Volatile private var lastBatteryStatus: Int = -1
    @Volatile private var lastBatteryPlugged: Int = 0
    @Volatile private var isScreenInteractive: Boolean = true

    private val mainHandler = Handler(Looper.getMainLooper())

    private val batteryPollRunnable: Runnable = object : Runnable {
        override fun run() {
            if (tornDown || !batteryReceiverRegistered || !isScreenInteractive || !needsBatteryData()) return
            val ctx = appContext ?: return
            val prev = latestBatteryText
            val nowMs = SystemClock.elapsedRealtime()
            val needStickyRefresh = (showBatteryTemp && isMetricDue(lastTempSampleMs, tempRefreshMs.toLong(), nowMs)) ||
                (showBatteryPower && isMetricDue(lastPowerSampleMs, batteryRefreshMs.toLong(), nowMs))
            if (needStickyRefresh) {
                // Fetch fresh sticky temp/voltage metadata without forcing unrelated metrics to sample early
                queryBatterySnapshotOnce(forceSample = false)
            } else {
                recomputeBatteryText(ctx, forceSample = false)
            }
            if (latestBatteryText != prev) {
                phoneStatusBarRef?.get()?.let { updateAllSubLineOverlays(it) }
                keyguardStatusBarRef?.get()?.let { updateLockscreenLeftOverlay(it) }
            }
            if (!tornDown) {
                scheduleBatteryPoll()
            }
        }
    }

    private val rgbFrameCallback: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            rgbFrameCallbackScheduled = false
            if (tornDown || !batteryReceiverRegistered || !isScreenInteractive || !needsRgbTicker()) {
                rgbLastFrameMs = 0L
                return
            }
            val nowMs = frameTimeNanos / 1_000_000L
            val prevMs = rgbLastFrameMs
            if (prevMs == 0L) {
                rgbLastFrameMs = nowMs
                applyRgbColorsNow()
            } else {
                val deltaMs = nowMs - prevMs
                // Smooth ~30 FPS VSYNC-locked cadence (~32ms) — visually identical for drifting
                // status-bar color gradients while halving SystemUI/SurfaceFlinger redraw load.
                if (deltaMs >= 32L) {
                    val dtSec = (deltaMs.coerceIn(1L, 120L)) / 1000f
                    val cycleSec = rgbCycleDurationSec(rgbSpeed)
                    rgbAccumPhase = (rgbAccumPhase + dtSec / cycleSec) % 1f
                    rgbLastFrameMs = nowMs
                    applyRgbColorsNow()
                }
            }
            if (!tornDown && batteryReceiverRegistered && isScreenInteractive && needsRgbTicker()) {
                rgbFrameCallbackScheduled = true
                Choreographer.getInstance().postFrameCallback(this)
            }
        }
    }

    private fun stopRgbTicker() {
        if (rgbFrameCallbackScheduled) {
            runCatching { Choreographer.getInstance().removeFrameCallback(rgbFrameCallback) }
            rgbFrameCallbackScheduled = false
        }
        rgbLastFrameMs = 0L
    }

    private fun rgbCycleDurationSec(speed: Int): Float =
        (10.0f - speed.coerceIn(1, 10) * 0.9f).coerceIn(1.0f, 9.5f)

    private val decimalBatteryRunnable: Runnable = object : Runnable {
        override fun run() {
            if (tornDown || !batteryReceiverRegistered || !isScreenInteractive || !needsDecimalBattery()) return
            stepDecimalBatteryFraction(appContext)
            applyDecimalBatteryToAllViews()
            if (!tornDown) {
                mainHandler.postDelayed(this, decimalBatteryIntervalMs())
            }
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (tornDown) return
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    stopFpsWorker()
                    mainHandler.removeCallbacks(batteryPollRunnable)
                    stopRgbTicker()
                    mainHandler.removeCallbacks(decimalBatteryRunnable)
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    val ctx = context ?: appContext
                    if (ctx != null && needsBatteryData()) {
                        recomputeBatteryText(ctx, forceSample = true)
                        mainHandler.post { refreshAllUiLive() }
                        scheduleBatteryPoll()
                    }
                    if (needsRgbTicker()) {
                        syncStatusBarSoftVrrForRgb(true)
                        applyRgbColorsNow()
                        scheduleRgbTick()
                        mainHandler.postDelayed({
                            if (isScreenInteractive && needsRgbTicker()) {
                                syncStatusBarSoftVrrForRgb(true)
                            }
                        }, 300L)
                    }
                    if (needsDecimalBattery()) {
                        lastDecimalTickMs = SystemClock.elapsedRealtime()
                        applyDecimalBatteryToAllViews()
                        scheduleDecimalBatteryTick()
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    val ctx = context ?: appContext
                    if (needsBatteryData() || needsDecimalBattery()) {
                        updateBatterySnapshot(ctx, intent)
                        if (needsBatteryData()) {
                            mainHandler.post { refreshAllUiLive() }
                        }
                        if (needsDecimalBattery()) {
                            mainHandler.post { applyDecimalBatteryToAllViews() }
                        }
                    }
                }
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    fun install(classLoader: ClassLoader) {
        tornDown = false
        reloadConfig()
        hookSystemBarUtils(classLoader)
        hookStatusBarWindowController(classLoader)
        hookPhoneStatusBarView(classLoader)
        hookKeyguardStatusBarView(classLoader)
        hookClock(classLoader)
        hookBatteryMeterView(classLoader)
        hookSoftVrr(classLoader)
    }

    /**
     * Stops all background Choreographer ticks, Handler callbacks, BroadcastReceivers, and the FPS
     * worker thread before LSPosed Hot Reload swaps in a new instance so two CustomStatusBarHook
     * instances never race on the same Clock / StatusBar views.
     */
    fun cleanupForHotReload() {
        tornDown = true
        marqueeOverlay.cleanupForHotReload()
        stopFpsWorker()
        synchronized(fpsWorkerLock) {
            runCatching { fpsWorkerThread?.quitSafely() }
            runCatching { fpsDumpExecutor?.shutdownNow() }
            fpsWorkerThread = null
            fpsWorkerHandler = null
            fpsDumpExecutor = null
        }
        val ctx = appContext
        mainHandler.post {
            stopRgbTicker()
            mainHandler.removeCallbacks(batteryPollRunnable)
            mainHandler.removeCallbacks(decimalBatteryRunnable)
            if (batteryReceiverRegistered && ctx != null) {
                runCatching { ctx.unregisterReceiver(batteryReceiver) }
                batteryReceiverRegistered = false
            }
        }
    }

    fun exportState(out: MutableMap<String, Any>) {
        appContext?.let { out["sb_ctx"] = it }
        topClockRef?.get()?.let { out["sb_clock"] = it }
        phoneStatusBarRef?.get()?.let { out["sb_psbv"] = it }
        keyguardStatusBarRef?.get()?.let { out["sb_ksbv"] = it }
        windowControllerRef?.get()?.let { out["sb_wc"] = it }
        out["sb_tint"] = lastClockTintColor
        if (defaultClockTextSizePx > 0f) out["sb_clock_base_px"] = defaultClockTextSizePx
        out["sb_rgb_phase"] = rgbAccumPhase
        chargingSignPositive?.let { out["sb_charge_sign_pos_v3"] = it }
    }

    fun restoreState(saved: Map<*, *>) {
        (saved["sb_ctx"] as? Context)?.let { appContext = it }
        (saved["sb_clock"] as? TextView)?.let { topClockRef = WeakReference(it) }
        (saved["sb_psbv"] as? ViewGroup)?.let { phoneStatusBarRef = WeakReference(it) }
        (saved["sb_ksbv"] as? ViewGroup)?.let { keyguardStatusBarRef = WeakReference(it) }
        saved["sb_wc"]?.let { captureWindowController(it) }
        (saved["sb_tint"] as? Int)?.let { lastClockTintColor = it }
        (saved["sb_clock_base_px"] as? Float)?.let { if (it > 0f) defaultClockTextSizePx = it }
        (saved["sb_rgb_phase"] as? Float)?.let { rgbAccumPhase = it }
        (saved["sb_charge_sign_pos_v3"] as? Boolean)?.let { chargingSignPositive = it }
        mainHandler.post {
            if (!tornDown) {
                syncBatteryReceiverState()
                refreshAllUiLive()
                marqueeOverlay.attachOrUpdate(appContext)
            }
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_SB_EXTRA_HEIGHT_DP ||
            key == HookPreferences.KEY_SB_SHOW_SECONDS ||
            key == HookPreferences.KEY_SB_CLOCK_SCALE_PCT ||
            key == HookPreferences.KEY_SB_RIGHT_ICON_SCALE_PCT ||
            key == HookPreferences.KEY_SB_LANDSCAPE_ADAPT ||
            key == HookPreferences.KEY_SB_LANDSCAPE_EXTRA_HEIGHT_DP ||
            key == HookPreferences.KEY_SB_BATTERY_UNIT ||
            key == HookPreferences.KEY_SB_BATTERY_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_TEMP_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_CPU_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_CPU_FREQ_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_GPU_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_SHOW_TEMP ||
            key == HookPreferences.KEY_SB_SHOW_POWER ||
            key == HookPreferences.KEY_SB_SHOW_CPU ||
            key == HookPreferences.KEY_SB_SHOW_CPU_FREQ ||
            key == HookPreferences.KEY_SB_SHOW_GPU ||
            key == HookPreferences.KEY_SB_SHOW_FPS ||
            key == HookPreferences.KEY_SB_FPS_REFRESH_MS ||
            key == HookPreferences.KEY_SB_SUB_TEXT_SP ||
            key == HookPreferences.KEY_SB_LEFT_TEXT_SP ||
            key == HookPreferences.KEY_SB_RIGHT_TEXT_SP ||
            key == HookPreferences.KEY_SB_LEFT_FONT_WEIGHT ||
            key == HookPreferences.KEY_SB_RIGHT_FONT_WEIGHT ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_FONT_WEIGHT ||
            key == HookPreferences.KEY_SB_LEFT_CONTENT ||
            key == HookPreferences.KEY_SB_RIGHT_CONTENT ||
            key == HookPreferences.KEY_SB_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_LEFT_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_RIGHT_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_LEFT_COLOR_HEX ||
            key == HookPreferences.KEY_SB_RIGHT_COLOR_HEX ||
            key == HookPreferences.KEY_SB_LEFT_RGB_MODE ||
            key == HookPreferences.KEY_SB_RIGHT_RGB_MODE ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_RGB_MODE ||
            key == HookPreferences.KEY_SB_LEFT_RGB_COLORS ||
            key == HookPreferences.KEY_SB_RIGHT_RGB_COLORS ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_RGB_COLORS ||
            key == HookPreferences.KEY_SB_RGB_SPEED ||
            key == HookPreferences.KEY_SB_RGB_CLOCK ||
            key == HookPreferences.KEY_SB_DECIMAL_BATTERY ||
            key == HookPreferences.KEY_SB_LEFT_OFFSET_Y_DP ||
            key == HookPreferences.KEY_SB_LEFT_OFFSET_X_DP ||
            key == HookPreferences.KEY_SB_RIGHT_OFFSET_Y_DP ||
            key == HookPreferences.KEY_SB_RIGHT_OFFSET_X_DP ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_CONTENT ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_COLOR_HEX ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_TEXT_SP ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_OFFSET_Y_DP ||
            key == HookPreferences.KEY_SB_LOCK_LEFT_OFFSET_X_DP ||
            key == HookPreferences.KEY_SF_SB_FONT_ENABLED ||
            key == HookPreferences.KEY_SF_SB_FONT_TOKEN ||
            marqueeOverlay.isMarqueePrefKey(key)
        ) {
            reloadConfig()
        if (key == HookPreferences.KEY_SB_BATTERY_UNIT ||
            key == HookPreferences.KEY_SB_BATTERY_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_TEMP_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_CPU_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_CPU_FREQ_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_GPU_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_SHOW_TEMP ||
            key == HookPreferences.KEY_SB_SHOW_POWER ||
            key == HookPreferences.KEY_SB_SHOW_CPU ||
            key == HookPreferences.KEY_SB_SHOW_CPU_FREQ ||
            key == HookPreferences.KEY_SB_SHOW_GPU ||
            key == HookPreferences.KEY_SB_SHOW_FPS
        ) {
            appContext?.let { recomputeBatteryText(it, forceSample = true) }
        }
        mainHandler.post {
            syncBatteryReceiverState()
            refreshStatusBarHeightLive()
            refreshAllUiLive()
            marqueeOverlay.attachOrUpdate(appContext)
        }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
            marqueeOverlay.reloadConfig(null, false)
            return
        }
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        extraHeightDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_EXTRA_HEIGHT_DP, 0)
        }.getOrDefault(0).coerceIn(0, 12)
        showSeconds = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_SECONDS, false)
        }.getOrDefault(false)
        clockScalePct = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_CLOCK_SCALE_PCT, 100)
        }.getOrDefault(100).coerceIn(75, 140)
        rightIconScalePct = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_RIGHT_ICON_SCALE_PCT, 100)
        }.getOrDefault(100).coerceIn(75, 130)
        landscapeAdapt = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_LANDSCAPE_ADAPT, true)
        }.getOrDefault(true)
        landscapeExtraHeightDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LANDSCAPE_EXTRA_HEIGHT_DP, 6)
        }.getOrDefault(6).coerceIn(0, 14)
        batteryUnit = runCatching {
            val raw = prefs.getString(HookPreferences.KEY_SB_BATTERY_UNIT, HookPreferences.SB_BATTERY_UNIT_W)
            if (raw == HookPreferences.SB_BATTERY_UNIT_MA) {
                HookPreferences.SB_BATTERY_UNIT_MA
            } else {
                HookPreferences.SB_BATTERY_UNIT_W
            }
        }.getOrDefault(HookPreferences.SB_BATTERY_UNIT_W)
        batteryRefreshMs = HookPreferences.decodeSbMetricRefreshMs(
            runCatching { prefs.getInt(HookPreferences.KEY_SB_BATTERY_REFRESH_SEC, 3000) }.getOrDefault(3000),
            3000,
        )
        tempRefreshMs = HookPreferences.decodeSbMetricRefreshMs(
            runCatching { prefs.getInt(HookPreferences.KEY_SB_TEMP_REFRESH_SEC, batteryRefreshMs) }.getOrDefault(batteryRefreshMs),
            batteryRefreshMs,
        )
        cpuRefreshMs = HookPreferences.decodeSbMetricRefreshMs(
            runCatching { prefs.getInt(HookPreferences.KEY_SB_CPU_REFRESH_SEC, 2000) }.getOrDefault(2000),
            2000,
        )
        cpuFreqRefreshMs = HookPreferences.decodeSbMetricRefreshMs(
            runCatching { prefs.getInt(HookPreferences.KEY_SB_CPU_FREQ_REFRESH_SEC, 2000) }.getOrDefault(2000),
            2000,
        )
        gpuRefreshMs = HookPreferences.decodeSbMetricRefreshMs(
            runCatching { prefs.getInt(HookPreferences.KEY_SB_GPU_REFRESH_SEC, 2000) }.getOrDefault(2000),
            2000,
        )
        showBatteryTemp = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_TEMP, true)
        }.getOrDefault(true)
        showBatteryPower = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_POWER, true)
        }.getOrDefault(true)
        showCpuUsage = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_CPU, false)
        }.getOrDefault(false)
        showCpuFreq = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_CPU_FREQ, false)
        }.getOrDefault(false)
        showGpuUsage = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_GPU, false)
        }.getOrDefault(false)
        showCurrentFps = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_SHOW_FPS, false)
        }.getOrDefault(false)
        fpsRefreshMs = runCatching {
            val raw = prefs.getInt(HookPreferences.KEY_SB_FPS_REFRESH_MS, 1000)
            ((raw + 50) / 100 * 100).coerceIn(500, 10000)
        }.getOrDefault(1000)
        if (!showBatteryTemp && !showBatteryPower && !showCpuUsage && !showCpuFreq && !showGpuUsage && !showCurrentFps) {
            showBatteryTemp = true
        }
        val legacySp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_SUB_TEXT_SP, 9)
        }.getOrDefault(9).coerceIn(7, 18)
        leftTextSp = runCatching {
            if (prefs.contains(HookPreferences.KEY_SB_LEFT_TEXT_SP)) {
                prefs.getInt(HookPreferences.KEY_SB_LEFT_TEXT_SP, legacySp)
            } else {
                legacySp
            }
        }.getOrDefault(legacySp).coerceIn(7, 18)
        rightTextSp = runCatching {
            if (prefs.contains(HookPreferences.KEY_SB_RIGHT_TEXT_SP)) {
                prefs.getInt(HookPreferences.KEY_SB_RIGHT_TEXT_SP, legacySp)
            } else {
                legacySp
            }
        }.getOrDefault(legacySp).coerceIn(7, 18)
        leftFontWeight = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LEFT_FONT_WEIGHT, 500)
        }.getOrDefault(500).coerceIn(200, 900)
        rightFontWeight = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_RIGHT_FONT_WEIGHT, 500)
        }.getOrDefault(500).coerceIn(200, 900)
        lockLeftFontWeight = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LOCK_LEFT_FONT_WEIGHT, 500)
        }.getOrDefault(500).coerceIn(200, 900)
        leftContent = runCatching {
            prefs.getString(HookPreferences.KEY_SB_LEFT_CONTENT, HookPreferences.SB_CONTENT_SOLAR_LUNAR)
        }.getOrNull() ?: HookPreferences.SB_CONTENT_SOLAR_LUNAR
        rightContent = runCatching {
            prefs.getString(HookPreferences.KEY_SB_RIGHT_CONTENT, HookPreferences.SB_CONTENT_CUSTOM)
        }.getOrNull() ?: HookPreferences.SB_CONTENT_CUSTOM
        val legacyText = runCatching {
            prefs.getString(HookPreferences.KEY_SB_CUSTOM_TEXT, "")
        }.getOrNull()?.trim().orEmpty()
        leftCustomText = runCatching {
            if (prefs.contains(HookPreferences.KEY_SB_LEFT_CUSTOM_TEXT)) {
                prefs.getString(HookPreferences.KEY_SB_LEFT_CUSTOM_TEXT, "").orEmpty().trim()
            } else {
                legacyText
            }
        }.getOrDefault(legacyText)
        rightCustomText = runCatching {
            if (prefs.contains(HookPreferences.KEY_SB_RIGHT_CUSTOM_TEXT)) {
                prefs.getString(HookPreferences.KEY_SB_RIGHT_CUSTOM_TEXT, "").orEmpty().trim()
            } else {
                legacyText
            }
        }.getOrDefault(legacyText)
        leftColorInt = parseOptionalColor(
            runCatching { prefs.getString(HookPreferences.KEY_SB_LEFT_COLOR_HEX, "") }.getOrNull().orEmpty()
        )
        rightColorInt = parseOptionalColor(
            runCatching { prefs.getString(HookPreferences.KEY_SB_RIGHT_COLOR_HEX, "") }.getOrNull().orEmpty()
        )
        leftRgbMode = runCatching {
            prefs.getString(HookPreferences.KEY_SB_LEFT_RGB_MODE, HookPreferences.SB_RGB_OFF)
        }.getOrNull() ?: HookPreferences.SB_RGB_OFF
        rightRgbMode = runCatching {
            prefs.getString(HookPreferences.KEY_SB_RIGHT_RGB_MODE, HookPreferences.SB_RGB_OFF)
        }.getOrNull() ?: HookPreferences.SB_RGB_OFF
        lockLeftRgbMode = runCatching {
            prefs.getString(HookPreferences.KEY_SB_LOCK_LEFT_RGB_MODE, HookPreferences.SB_RGB_OFF)
        }.getOrNull() ?: HookPreferences.SB_RGB_OFF
        leftRgbColors = parseRgbIntArray(
            runCatching { prefs.getString(HookPreferences.KEY_SB_LEFT_RGB_COLORS, HookPreferences.DEFAULT_SB_RGB_COLORS) }.getOrNull().orEmpty()
        )
        rightRgbColors = parseRgbIntArray(
            runCatching { prefs.getString(HookPreferences.KEY_SB_RIGHT_RGB_COLORS, HookPreferences.DEFAULT_SB_RGB_COLORS) }.getOrNull().orEmpty()
        )
        lockLeftRgbColors = parseRgbIntArray(
            runCatching { prefs.getString(HookPreferences.KEY_SB_LOCK_LEFT_RGB_COLORS, HookPreferences.DEFAULT_SB_RGB_COLORS) }.getOrNull().orEmpty()
        )
        rgbSpeed = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_RGB_SPEED, 5)
        }.getOrDefault(5).coerceIn(1, 10)
        rgbClock = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_RGB_CLOCK, false)
        }.getOrDefault(false)
        decimalBattery = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_DECIMAL_BATTERY, false)
        }.getOrDefault(false)
        leftOffsetYDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LEFT_OFFSET_Y_DP, 0)
        }.getOrDefault(0).coerceIn(-10, 12)
        leftOffsetXDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LEFT_OFFSET_X_DP, 0)
        }.getOrDefault(0).coerceIn(-20, 24)
        rightOffsetYDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_RIGHT_OFFSET_Y_DP, 0)
        }.getOrDefault(0).coerceIn(-10, 12)
        rightOffsetXDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_RIGHT_OFFSET_X_DP, 0)
        }.getOrDefault(0).coerceIn(-24, 20)
        lockLeftContent = runCatching {
            prefs.getString(HookPreferences.KEY_SB_LOCK_LEFT_CONTENT, HookPreferences.SB_CONTENT_NONE)
        }.getOrNull() ?: HookPreferences.SB_CONTENT_NONE
        lockLeftCustomText = runCatching {
            prefs.getString(HookPreferences.KEY_SB_LOCK_LEFT_CUSTOM_TEXT, "")
        }.getOrNull()?.trim().orEmpty()
        lockLeftColorInt = parseOptionalColor(
            runCatching { prefs.getString(HookPreferences.KEY_SB_LOCK_LEFT_COLOR_HEX, "") }.getOrNull().orEmpty()
        )
        lockLeftTextSp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LOCK_LEFT_TEXT_SP, 13)
        }.getOrDefault(13).coerceIn(9, 20)
        lockLeftOffsetYDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LOCK_LEFT_OFFSET_Y_DP, 0)
        }.getOrDefault(0).coerceIn(-12, 12)
        lockLeftOffsetXDp = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_LOCK_LEFT_OFFSET_X_DP, 0)
        }.getOrDefault(0).coerceIn(-16, 32)
        sbCustomFontEnabled = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SF_SB_FONT_ENABLED, false)
        }.getOrDefault(false)
        sbCustomFontToken = runCatching {
            prefs.getLong(HookPreferences.KEY_SF_SB_FONT_TOKEN, 0L)
        }.getOrDefault(0L)
        if (!sbCustomFontEnabled) {
            sbCustomTypeface = null
            loadedSbFontToken = -1L
        } else {
            resolveCustomSbTypeface(appContext)
        }
        marqueeOverlay.reloadConfig(prefs, enabled)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSystemBarUtils(cl: ClassLoader) {
        runCatching {
            val sbuCls = Class.forName("com.android.internal.policy.SystemBarUtils", false, cl)
            var hooked = 0
            for (method in sbuCls.declaredMethods) {
                if (method.name == "getStatusBarHeight" &&
                    method.parameterCount == 1 &&
                    method.parameterTypes[0] == Context::class.java
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (inHeightHook.get() == true) return@intercept chain.proceed()
                            inHeightHook.set(true)
                            val base = try {
                                (chain.proceed() as? Int) ?: return@intercept 0
                            } finally {
                                inHeightHook.set(false)
                            }
                            if (!enabled) return@intercept base
                            val ctx = chain.getArg(0) as? Context ?: return@intercept base
                            val isPortrait = ctx.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                            val extra = extraHeightForOrientation(isPortrait)
                            if (extra > 0) {
                                base + (extra * ctx.resources.displayMetrics.density).roundToInt()
                            } else {
                                base
                            }
                        }
                    hooked++
                } else if (method.name == "getStatusBarHeight" &&
                    method.parameterCount == 2 &&
                    method.parameterTypes[0] == Resources::class.java
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (inHeightHook.get() == true) return@intercept chain.proceed()
                            inHeightHook.set(true)
                            val base = try {
                                (chain.proceed() as? Int) ?: return@intercept 0
                            } finally {
                                inHeightHook.set(false)
                            }
                            if (!enabled) return@intercept base
                            val res = chain.getArg(0) as? Resources ?: return@intercept base
                            val isPortrait = res.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
                            val extra = extraHeightForOrientation(isPortrait)
                            if (extra > 0) {
                                base + (extra * res.displayMetrics.density).roundToInt()
                            } else {
                                base
                            }
                        }
                    hooked++
                } else if (method.name == "getStatusBarHeightForRotation" &&
                    method.parameterCount == 2 &&
                    method.parameterTypes[0] == Context::class.java
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            if (inHeightHook.get() == true) return@intercept chain.proceed()
                            inHeightHook.set(true)
                            val base = try {
                                (chain.proceed() as? Int) ?: return@intercept 0
                            } finally {
                                inHeightHook.set(false)
                            }
                            if (!enabled) return@intercept base
                            val ctx = chain.getArg(0) as? Context ?: return@intercept base
                            val rot = (chain.getArg(1) as? Int) ?: 0
                            val isPortrait = (rot == 0 || rot == 2)
                            val extra = extraHeightForOrientation(isPortrait)
                            if (extra > 0) {
                                base + (extra * ctx.resources.displayMetrics.density).roundToInt()
                            } else {
                                base
                            }
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked SystemBarUtils height ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "SystemBarUtils hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookStatusBarWindowController(cl: ClassLoader) {
        val candidates = listOf(
            "com.android.systemui.statusbar.window.StatusBarWindowControllerImpl", // OS 6
            "com.android.systemui.statusbar.window.StatusBarWindowController",     // OS 5
        )
        val captureMethods = setOf(
            "refreshStatusBarHeight",
            "attach",
            "apply",
            "applyHeight",
            "onRotationChanged",
            "getBarLayoutParams",
        )
        for (clsName in candidates) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                if (cls.isInterface) return@runCatching
                if (wcBarHeightField == null) {
                    wcBarHeightField = findField(cls, "mBarHeight") ?: findField(cls, "barHeight")
                }
                if (wcLpField == null) {
                    wcLpField = findField(cls, "mLp") ?: findField(cls, "lp")
                }
                if (wcLpChangedField == null) {
                    wcLpChangedField = findField(cls, "mLpChanged") ?: findField(cls, "lpChanged")
                }
                if (wcWindowManagerField == null) {
                    wcWindowManagerField = findField(cls, "mWindowManager") ?: findField(cls, "windowManager")
                }
                if (wcStatusBarWindowViewField == null) {
                    wcStatusBarWindowViewField = findField(cls, "mStatusBarWindowView")
                        ?: findField(cls, "statusBarWindowView")
                }
                if (wcIsAttachedField == null) {
                    wcIsAttachedField = findField(cls, "mIsAttached") ?: findField(cls, "isAttached")
                }

                var hooked = 0
                for (method in cls.declaredMethods) {
                    if (method.name == "refreshStatusBarHeight" && method.parameterCount == 0) {
                        method.isAccessible = true
                        if (refreshHeightMethod == null) {
                            refreshHeightMethod = method
                        }
                    }
                    if (method.name in captureMethods) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                chain.thisObject?.let { captureWindowController(it) }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
                for (ctor in cls.declaredConstructors) {
                    ctor.isAccessible = true
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            chain.thisObject?.let { captureWindowController(it) }
                            res
                        }
                    hooked++
                }
                module.log(Log.INFO, TAG, "Hooked $clsName ($hooked hooks) for live height refresh")
            }
        }
    }

    private fun captureWindowController(instance: Any) {
        windowControllerRef = WeakReference(instance)
        val cls = instance.javaClass
        if (refreshHeightMethod == null || refreshHeightMethod?.declaringClass != cls) {
            cls.declaredMethods.firstOrNull {
                it.name == "refreshStatusBarHeight" && it.parameterCount == 0
            }?.apply { isAccessible = true }?.let { refreshHeightMethod = it }
        }
        if (wcBarHeightField == null || wcBarHeightField?.declaringClass != cls) {
            wcBarHeightField = findField(cls, "mBarHeight") ?: findField(cls, "barHeight")
        }
        if (wcLpField == null || wcLpField?.declaringClass != cls) {
            wcLpField = findField(cls, "mLp") ?: findField(cls, "lp")
        }
        if (wcLpChangedField == null || wcLpChangedField?.declaringClass != cls) {
            wcLpChangedField = findField(cls, "mLpChanged") ?: findField(cls, "lpChanged")
        }
        if (wcWindowManagerField == null || wcWindowManagerField?.declaringClass != cls) {
            wcWindowManagerField = findField(cls, "mWindowManager") ?: findField(cls, "windowManager")
        }
        if (wcStatusBarWindowViewField == null || wcStatusBarWindowViewField?.declaringClass != cls) {
            wcStatusBarWindowViewField = findField(cls, "mStatusBarWindowView")
                ?: findField(cls, "statusBarWindowView")
        }
        if (wcIsAttachedField == null || wcIsAttachedField?.declaringClass != cls) {
            wcIsAttachedField = findField(cls, "mIsAttached") ?: findField(cls, "isAttached")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookPhoneStatusBarView(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.systemui.statusbar.phone.PhoneStatusBarView", false, cl)
            sbContentsField = findField(cls, "mSbContents")
            psbvUpdateHeightMethod = cls.declaredMethods.firstOrNull {
                it.name == "updateStatusBarHeight" && it.parameterCount == 0
            }?.apply { isAccessible = true }
            psbvUpdateWindowHeightMethod = cls.declaredMethods.firstOrNull {
                it.name == "updateWindowHeight" && it.parameterCount == 0
            }?.apply { isAccessible = true }

            var hooked = 0
            for (method in cls.declaredMethods) {
                val isLifecycle = (method.name == "onAttachedToWindow" ||
                    method.name == "onFinishInflate" ||
                    method.name == "updateStatusBarHeight") && method.parameterCount == 0
                val isConfigChanged = method.name == "onConfigurationChanged" &&
                    method.parameterCount == 1 &&
                    method.parameterTypes[0] == Configuration::class.java
                if (isLifecycle || isConfigChanged) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val psbv = chain.thisObject as? ViewGroup
                            if (psbv != null) {
                                phoneStatusBarRef = WeakReference(psbv)
                                if (appContext == null) {
                                    appContext = psbv.context.applicationContext ?: psbv.context
                                    mainHandler.post { syncBatteryReceiverState() }
                                }
                                if (!initialHeightSynced) {
                                    initialHeightSynced = true
                                    mainHandler.postDelayed({ refreshStatusBarHeightLive() }, 350L)
                                }
                                psbv.post {
                                    updateAllSubLineOverlays(psbv)
                                    marqueeOverlay.attachOrUpdate(psbv.context)
                                    marqueeOverlay.onStatusBarLayoutChanged()
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked PhoneStatusBarView ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "PhoneStatusBarView hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookKeyguardStatusBarView(cl: ClassLoader) {
        val candidates = listOf(
            "com.vivo.systemui.statusbar.phone.VivoKeyguardStatusBarView", // OriginOS 5 & 6 primary
            "com.android.systemui.statusbar.phone.KeyguardStatusBarView",  // AOSP fallback
        )
        val targetNames = setOf(
            "onFinishInflate",
            "onAttachedToWindow",
            "updateIconsAndTextColors",
            "onThemeChanged",
            "setIconsColor",
            "setDarkOnKeyguard",
            "updateVisibilities",
            "updatePadding",
            "updateKeyguardStatusBarHeight",
            "onConfigurationChanged",
            "setVisibility",
        )
        for (clsName in candidates) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                if (keyguardCarrierField == null) {
                    keyguardCarrierField = findField(cls, "mCarrierLabel")
                }
                var hooked = 0
                for (method in cls.declaredMethods) {
                    if (method.name in targetNames) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val ksbv = chain.thisObject as? ViewGroup
                                if (ksbv != null) {
                                    keyguardStatusBarRef = WeakReference(ksbv)
                                    if (appContext == null) {
                                        appContext = ksbv.context.applicationContext ?: ksbv.context
                                        mainHandler.post { syncBatteryReceiverState() }
                                    }
                                    ksbv.post { updateLockscreenLeftOverlay(ksbv) }
                                }
                                res
                            }
                        hooked++
                    }
                }
                module.log(Log.INFO, TAG, "Hooked $clsName ($hooked methods)")
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "$clsName hook skipped: ${err.message}")
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookClock(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.systemui.statusbar.policy.Clock", false, cl)
            clockIconManagerField = findField(cls, "mIconManagerID")
            clockShowSecondsField = findField(cls, "mShowSeconds")
            clockCachedWidthField = findField(cls, "mCachedWidth")
            clockUpdateSecondsMethod = cls.declaredMethods.firstOrNull {
                it.name == "updateShowSeconds" && it.parameterCount == 0
            }?.apply { isAccessible = true }
            clockUpdateDirectlyMethod = cls.declaredMethods.firstOrNull {
                it.name == "updateClockDirectly" && it.parameterCount == 0
            }?.apply { isAccessible = true }
            clockUpdateMethod = cls.declaredMethods.firstOrNull {
                it.name == "updateClock" && it.parameterCount == 0
            }?.apply { isAccessible = true }

            var hooked = 0
            // 0. Hook FontSizeUtils.updateFontSize(TextView, int) & TextView.setTextSize(int, float)
            // so charging/Atomic Island/native resizes NEVER cause top clock to jump big/small
            runCatching {
                val fsuCls = Class.forName("com.android.systemui.FontSizeUtils", false, cl)
                for (m in fsuCls.declaredMethods) {
                    if (m.name == "updateFontSize" &&
                        m.parameterCount == 2 &&
                        TextView::class.java.isAssignableFrom(m.parameterTypes[0])
                    ) {
                        m.isAccessible = true
                        module.hook(m)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val tv = chain.getArg(0) as? TextView
                                val tracked = topClockRef?.get()
                                if (tv != null && (tv === tracked || (tv.javaClass.name == "com.android.systemui.statusbar.policy.Clock" && isTopStatusBarClock(tv)))) {
                                    topClockRef = WeakReference(tv)
                                    val dimenArg = chain.getArg(1) as? Int
                                    val isDefaultClockDimen = dimenArg != null && runCatching {
                                        tv.resources.getResourceEntryName(dimenArg) == "status_bar_clock_size"
                                    }.getOrDefault(false)
                                    if (isDefaultClockDimen && dimenArg != null) {
                                        val resPx = runCatching {
                                            tv.resources.getDimensionPixelSize(dimenArg).toFloat()
                                        }.getOrDefault(0f)
                                        if (resPx > 1f) {
                                            defaultClockTextSizePx = resPx
                                            tv.setTag(TAG_KEY_NATIVE_CLOCK_SIZE, resPx)
                                        }
                                    } else if (defaultClockTextSizePx <= 0f) {
                                        defaultClockTextSizePx = resolveNativeClockTextSizePx(tv)
                                    }
                                    applyClockScale(tv)
                                }
                                res
                            }
                        hooked++
                    }
                }
            }
            // Guard top clock size via FontSizeUtils + Clock methods + per-view layout listener
            // (avoiding a global TextView.setTextSize hook that deoptimizes all TextViews in SystemUI on boot).
            // 1. Hook getSmallTime() — identical name & signature on OS 5 & OS 6
            val getSmallTimeM = cls.declaredMethods.firstOrNull {
                it.name == "getSmallTime" && it.parameterCount == 0
            }
            if (getSmallTimeM != null) {
                getSmallTimeM.isAccessible = true
                module.hook(getSmallTimeM)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept { chain ->
                        val clock = chain.thisObject as? TextView ?: return@intercept chain.proceed()
                        if (!isTopStatusBarClock(clock)) return@intercept chain.proceed()

                        topClockRef = WeakReference(clock)
                        if (defaultClockTextSizePx <= 0f) {
                            defaultClockTextSizePx = resolveNativeClockTextSizePx(clock)
                        }
                        if (appContext == null) {
                            appContext = clock.context.applicationContext ?: clock.context
                            mainHandler.post { syncBatteryReceiverState() }
                        }

                        if (!enabled) {
                            restoreClockSecondsIfNeeded(clock)
                            applyClockScale(clock)
                                applyClockCustomTypeface(clock)
                            phoneStatusBarRef?.get()?.let { psbv ->
                                updateAllSubLineOverlays(psbv)
                            }
                            return@intercept chain.proceed()
                        }

                        applyClockScale(clock)
                                applyClockCustomTypeface(clock)

                        if (showSeconds) {
                            runCatching {
                                if (clockShowSecondsField?.getBoolean(clock) != true) {
                                    clockShowSecondsField?.setBoolean(clock, true)
                                    secondsForcedByUs = true
                                    clockUpdateSecondsMethod?.invoke(clock)
                                }
                            }
                        } else if (secondsForcedByUs) {
                            runCatching {
                                clockShowSecondsField?.setBoolean(clock, false)
                                secondsForcedByUs = false
                                clockUpdateSecondsMethod?.invoke(clock)
                            }
                        }

                        val baseTime = (chain.proceed() as? CharSequence) ?: ""
                        val cal = Calendar.getInstance()
                        phoneStatusBarRef?.get()?.let { psbv ->
                            updateAllSubLineOverlays(psbv, cal)
                        }
                        keyguardStatusBarRef?.get()?.let { ksbv ->
                            updateLockscreenLeftOverlay(ksbv, cal)
                        }
                        if (enabled && rgbClock && baseTime.isNotEmpty()) {
                            decorateClockTimeForRgb(baseTime)
                        } else {
                            baseTime
                        }
                    }
                hooked++
            }

            // 2. Hook onDarkChanged, onTuningChanged, reloadDimens, onDensityOrFontScaleChanged, updateClock(Inner)
            val clockSizeGuardNames = setOf(
                "reloadDimens",
                "onDensityOrFontScaleChanged",
                "updateClock",
                "updateClockInner",
                "updateClockDirectly",
            )
            for (method in cls.declaredMethods) {
                if (method.name == "onDarkChanged" && method.parameterCount == 3) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val clock = chain.thisObject as? TextView
                            if (clock != null && isTopStatusBarClock(clock)) {
                                topClockRef = WeakReference(clock)
                                val tint = clock.currentTextColor
                                if (tint != lastClockTintColor) {
                                    lastClockTintColor = tint
                                    applySubTextColors(tint)
                                    marqueeOverlay.onTintUpdated(tint)
                                }
                                applyClockRgbWave(clock)
                            }
                            res
                        }
                    hooked++
                } else if (method.name in clockSizeGuardNames && method.parameterCount == 0) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val clock = chain.thisObject as? TextView
                            if (clock != null && isTopStatusBarClock(clock)) {
                                topClockRef = WeakReference(clock)
                                applyClockScale(clock)
                                applyClockCustomTypeface(clock)
                                applyClockRgbWave(clock)
                            }
                            res
                        }
                    hooked++
                } else if (method.name.endsWith("updateClockInner") &&
                    method.parameterCount == 1 &&
                    method.parameterTypes[0] == cls
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            val clock = chain.getArg(0) as? TextView
                            if (clock != null && isTopStatusBarClock(clock)) {
                                topClockRef = WeakReference(clock)
                                applyClockScale(clock)
                                applyClockCustomTypeface(clock)
                                applyClockRgbWave(clock)
                            }
                            res
                        }
                    hooked++
                } else if (method.name == "onTuningChanged" && method.parameterCount == 2) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val clock = chain.thisObject as? TextView
                            val keyArg = chain.getArg(0) as? String
                            if (enabled && showSeconds && keyArg == "clock_seconds" &&
                                clock != null && isTopStatusBarClock(clock)
                            ) {
                                runCatching {
                                    clockShowSecondsField?.setBoolean(clock, true)
                                    secondsForcedByUs = true
                                    clockUpdateSecondsMethod?.invoke(clock)
                                }
                                return@intercept null
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked Clock ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Clock hook failed: ${err.message}")
        }
    }

    private fun isTopStatusBarClock(clock: TextView): Boolean {
        val mgrId = runCatching { clockIconManagerField?.get(clock) as? String }.getOrNull().orEmpty()
        if (mgrId == "Top_Status_Bar") return true
        if (mgrId.isNotEmpty()) return false
        var p = clock.parent
        var depth = 0
        while (p is View && depth < 10) {
            if (p.javaClass.simpleName == "PhoneStatusBarView") return true
            p = p.parent
            depth++
        }
        return false
    }

    private fun restoreClockSecondsIfNeeded(clock: TextView) {
        if (!enabled && secondsForcedByUs) {
            secondsForcedByUs = false
            runCatching {
                clockShowSecondsField?.setBoolean(clock, false)
                clockUpdateSecondsMethod?.invoke(clock)
            }
        }
    }

    private fun resolveNativeClockTextSizePx(clock: TextView): Float {
        // 1. Reuse the original native size saved on the live View across LSPosed Hot Reloads
        //    so overwriting OriginHooks never compounds clockScalePct on top of an already-scaled size.
        val tagged = clock.getTag(TAG_KEY_NATIVE_CLOCK_SIZE) as? Float
        if (tagged != null && tagged > 1f) return tagged

        // 2. Fall back to SystemUI's authoritative R.dimen.status_bar_clock_size (OS 5 & OS 6)
        //    so even the first upgrade from an older OriginHooks (without the View tag) recovers cleanly.
        val res = clock.resources
        val dimenId = runCatching {
            res.getIdentifier("status_bar_clock_size", "dimen", clock.context.packageName)
        }.getOrDefault(0)
        val fromDimen = if (dimenId != 0) {
            runCatching { res.getDimensionPixelSize(dimenId).toFloat() }.getOrDefault(0f)
        } else {
            0f
        }
        val nativePx = if (fromDimen > 1f) fromDimen else clock.textSize
        if (nativePx > 1f) {
            clock.setTag(TAG_KEY_NATIVE_CLOCK_SIZE, nativePx)
        }
        return nativePx
    }

    private fun ensureClockSizeLayoutGuard(clock: TextView) {
        if (clock.getTag(TAG_KEY_CLOCK_SIZE_GUARD) == true) return
        clock.setTag(TAG_KEY_CLOCK_SIZE_GUARD, true)
        clock.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
            val tv = v as? TextView ?: return@addOnLayoutChangeListener
            if (!enabled || inClockScaleApply.get() == true) return@addOnLayoutChangeListener
            val basePx = defaultClockTextSizePx
            if (basePx <= 0f) return@addOnLayoutChangeListener
            val targetPx = basePx * (clockScalePct / 100f)
            if (abs(tv.textSize - targetPx) > 0.5f) {
                tv.post { applyClockScale(tv) }
            }
        }
    }

    private fun applyClockScale(clock: TextView) {
        ensureClockSizeLayoutGuard(clock)
        if (inClockScaleApply.get() == true) return
        val basePx = defaultClockTextSizePx
        if (basePx <= 0f) return
        val factor = if (enabled) clockScalePct / 100f else 1.0f
        val targetPx = basePx * factor
        inClockScaleApply.set(true)
        try {
            val sizeChanged = abs(clock.textSize - targetPx) > 0.5f
            if (sizeChanged) {
                clock.setTextSize(TypedValue.COMPLEX_UNIT_PX, targetPx)
            }
            val fm = clock.paint.fontMetricsInt
            val desiredLineHeight = (fm.descent - fm.ascent).coerceAtLeast(1)
            val desiredLpHeight = ceil(desiredLineHeight.toDouble()).toInt()
            var layoutChanged = sizeChanged
            if (clock.lineHeight != desiredLineHeight) {
                runCatching { clock.lineHeight = desiredLineHeight }
                layoutChanged = true
            }
            val lp = clock.layoutParams
            if (lp != null && lp.height > 0 && abs(lp.height - desiredLpHeight) > 1) {
                lp.height = desiredLpHeight
                clock.layoutParams = lp
                layoutChanged = true
            }
            if (layoutChanged) {
                runCatching { clockCachedWidthField?.setInt(clock, -1) }
                clock.requestLayout()
            }
        } finally {
            inClockScaleApply.set(false)
        }
    }

    private fun applyRightIconScale(endContainer: FrameLayout, endContent: View?) {
        if (endContent == null) return
        val scale = if (enabled) rightIconScalePct / 100f else 1.0f
        if (scale != 1.0f) {
            endContainer.clipChildren = false
            endContainer.clipToPadding = false
            if (endContent is ViewGroup) {
                endContent.clipChildren = false
                endContent.clipToPadding = false
            }
        }
        if (endContent.width > 0 && endContent.height > 0) {
            endContent.pivotX = endContent.width.toFloat()
            endContent.pivotY = endContent.height * 0.5f
        }
        if (endContent.getTag(TAG_KEY_PIVOT_LISTENER) != true) {
            endContent.setTag(TAG_KEY_PIVOT_LISTENER, true)
            endContent.addOnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                if (v.width > 0 && v.height > 0) {
                    v.pivotX = v.width.toFloat()
                    v.pivotY = v.height * 0.5f
                }
            }
        }
        if (endContent.scaleX != scale) endContent.scaleX = scale
        if (endContent.scaleY != scale) endContent.scaleY = scale
    }

    private fun updateAllSubLineOverlays(psbv: ViewGroup, cal: Calendar = Calendar.getInstance()) {
        updateLeftSideOverlay(psbv, cal)
        updateRightSideOverlay(psbv, cal)
    }

    private fun updateLeftSideOverlay(psbv: ViewGroup, cal: Calendar = Calendar.getInstance()) {
        val startContainer = findStartSideContainer(psbv) ?: return
        val startContent = findPrimaryChild(startContainer, TAG_LEFT_SUB_VIEW)
        var subView = startContainer.findViewWithTag<TextView>(TAG_LEFT_SUB_VIEW)

        val isLandscape = psbv.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val allowInCurrentOrientation = !isLandscape || landscapeAdapt
        val leftText = if (enabled && allowInCurrentOrientation) buildSlotText(leftContent, leftCustomText, cal) else ""
        if (leftText.isEmpty()) {
            subView?.visibility = View.GONE
            if (startContent != null && startContent.translationY != 0f) {
                startContent.translationY = 0f
            }
            topClockRef?.get()?.let { applyClockRgbWave(it) }
            return
        }

        startContainer.clipChildren = false
        startContainer.clipToPadding = false

        val liveTint = topClockRef?.get()?.currentTextColor ?: lastClockTintColor
        lastClockTintColor = liveTint
        val leftFallback = withSubAlpha(liveTint)

        val ctx = psbv.context
        val clockStartPad = topClockRef?.get()?.paddingStart ?: 0
        val desiredBottomMargin = dpToPx(ctx, if (isLandscape) 0 else if (extraHeightDp >= 4) 1 else 0)
        val effectiveSp = if (isLandscape) (leftTextSp - 1).coerceAtLeast(7) else leftTextSp
        val effectiveMaxWidth = dpToPx(ctx, if (isLandscape) 220 else 160)
        val effectiveOffsetY = if (isLandscape) leftOffsetYDp.coerceIn(-6, 6) else leftOffsetYDp

        if (subView == null) {
            subView = TextView(ctx).apply {
                tag = TAG_LEFT_SUB_VIEW
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                gravity = Gravity.START
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxWidth = effectiveMaxWidth
                setTextColor(leftColorInt ?: leftFallback)
            }
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START or Gravity.BOTTOM,
            ).apply {
                marginStart = clockStartPad
                bottomMargin = desiredBottomMargin
            }
            startContainer.addView(subView, lp)
        } else {
            val lp = subView.layoutParams as? FrameLayout.LayoutParams
            if (lp != null && (lp.bottomMargin != desiredBottomMargin || lp.marginStart != clockStartPad)) {
                lp.marginStart = clockStartPad
                lp.bottomMargin = desiredBottomMargin
                subView.layoutParams = lp
            }
        }

        subView.maxWidth = effectiveMaxWidth
        subView.typeface = createWeightTypeface(leftFontWeight)
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, effectiveSp.toFloat())
        val leftOffsetXPx = dpToPx(ctx, leftOffsetXDp).toFloat()
        subView.translationX = leftOffsetXPx
        subView.translationY = dpToPx(ctx, effectiveOffsetY).toFloat()
        leftPlainText = leftText
        if (leftRgbMode == HookPreferences.SB_RGB_OFF && !TextUtils.equals(subView.text, leftText)) {
            subView.text = leftText
        }
        leftSubViewRef = WeakReference(subView)
        applySpanWaveOrSolidColor(
            tv = subView,
            plainText = leftText,
            rgbMode = leftRgbMode,
            rgbColors = leftRgbColors,
            staticColor = leftColorInt,
            fallbackAuto = leftFallback,
            state = leftWaveState,
            isLock = false,
            isClock = false,
            phaseOffset = 0.0f,
        )
        topClockRef?.get()?.let { applyClockRgbWave(it) }
        if (subView.visibility != View.VISIBLE) {
            subView.visibility = View.VISIBLE
        }

        if (startContent != null) {
            val shiftDp = if (isLandscape) 4 else if (extraHeightDp >= 4) 6 else 5
            val shiftPx = -dpToPx(ctx, shiftDp).toFloat()
            if (startContent.translationY != shiftPx) {
                startContent.translationY = shiftPx
            }
        }
    }

    private fun updateRightSideOverlay(psbv: ViewGroup, cal: Calendar = Calendar.getInstance()) {
        val endContainer = findEndSideContainer(psbv) ?: return
        val endContent = findPrimaryChild(endContainer, TAG_RIGHT_SUB_VIEW)
        applyRightIconScale(endContainer, endContent)
        var subView = endContainer.findViewWithTag<TextView>(TAG_RIGHT_SUB_VIEW)

        val isLandscape = psbv.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        val allowInCurrentOrientation = !isLandscape || landscapeAdapt
        val rightText = if (enabled && allowInCurrentOrientation) buildSlotText(rightContent, rightCustomText, cal) else ""
        if (rightText.isEmpty()) {
            subView?.visibility = View.GONE
            if (endContent != null && endContent.translationY != 0f) {
                endContent.translationY = 0f
            }
            return
        }

        endContainer.clipChildren = false
        endContainer.clipToPadding = false

        val liveTint = topClockRef?.get()?.currentTextColor ?: lastClockTintColor
        lastClockTintColor = liveTint
        val rightFallback = withSubAlpha(liveTint)

        val ctx = psbv.context
        val desiredBottomMargin = dpToPx(ctx, if (isLandscape) 0 else if (extraHeightDp >= 4) 1 else 0)
        val effectiveSp = if (isLandscape) (rightTextSp - 1).coerceAtLeast(7) else rightTextSp
        val effectiveMaxWidth = dpToPx(ctx, if (isLandscape) 220 else 160)
        val effectiveOffsetY = if (isLandscape) rightOffsetYDp.coerceIn(-6, 6) else rightOffsetYDp

        if (subView == null) {
            subView = TextView(ctx).apply {
                tag = TAG_RIGHT_SUB_VIEW
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                gravity = Gravity.END
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxWidth = effectiveMaxWidth
                setTextColor(rightColorInt ?: rightFallback)
            }
            val lp = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.BOTTOM,
            ).apply {
                bottomMargin = desiredBottomMargin
            }
            endContainer.addView(subView, lp)
        } else {
            val lp = subView.layoutParams as? FrameLayout.LayoutParams
            if (lp != null && lp.bottomMargin != desiredBottomMargin) {
                lp.bottomMargin = desiredBottomMargin
                subView.layoutParams = lp
            }
        }

        subView.maxWidth = effectiveMaxWidth
        subView.typeface = createWeightTypeface(rightFontWeight)
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, effectiveSp.toFloat())
        subView.translationX = dpToPx(ctx, rightOffsetXDp).toFloat()
        subView.translationY = dpToPx(ctx, effectiveOffsetY).toFloat()
        rightPlainText = rightText
        if (rightRgbMode == HookPreferences.SB_RGB_OFF && !TextUtils.equals(subView.text, rightText)) {
            subView.text = rightText
        }
        rightSubViewRef = WeakReference(subView)
        applyRightWaveOrSolidColor(
            tv = subView,
            plainText = rightText,
            fallbackAuto = rightFallback,
        )
        if (subView.visibility != View.VISIBLE) {
            subView.visibility = View.VISIBLE
        }

        if (endContent != null) {
            val shiftDp = if (isLandscape) 4 else if (extraHeightDp >= 4) 6 else 5
            val shiftPx = -dpToPx(ctx, shiftDp).toFloat()
            if (endContent.translationY != shiftPx) {
                endContent.translationY = shiftPx
            }
        }
    }

    private fun hasAnySubLineEnabled(): Boolean {
        val leftOn = leftContent != HookPreferences.SB_CONTENT_NONE &&
            (leftContent != HookPreferences.SB_CONTENT_CUSTOM || leftCustomText.isNotEmpty())
        val rightOn = rightContent != HookPreferences.SB_CONTENT_NONE &&
            (rightContent != HookPreferences.SB_CONTENT_CUSTOM || rightCustomText.isNotEmpty())
        return leftOn || rightOn
    }

    private fun extraHeightForOrientation(isPortrait: Boolean): Int {
        if (isPortrait) return extraHeightDp
        if (!landscapeAdapt) return 0
        return landscapeExtraHeightDp
    }

    private fun applySubTextColors(tint: Int) {
        val psbv = phoneStatusBarRef?.get() ?: return
        val subTint = withSubAlpha(tint)
        findStartSideContainer(psbv)?.findViewWithTag<TextView>(TAG_LEFT_SUB_VIEW)?.let { tv ->
            applySpanWaveOrSolidColor(
                tv = tv,
                plainText = leftPlainText.ifEmpty { tv.text?.toString().orEmpty() },
                rgbMode = leftRgbMode,
                rgbColors = leftRgbColors,
                staticColor = leftColorInt,
                fallbackAuto = subTint,
                state = leftWaveState,
                isLock = false,
                isClock = false,
                phaseOffset = 0.0f,
            )
        }
        findEndSideContainer(psbv)?.findViewWithTag<TextView>(TAG_RIGHT_SUB_VIEW)?.let { tv ->
            applyRightWaveOrSolidColor(
                tv = tv,
                plainText = rightPlainText.ifEmpty { tv.text?.toString().orEmpty() },
                fallbackAuto = subTint,
            )
        }
    }

    private fun effectiveClockRgbMode(): String =
        if (leftRgbMode != HookPreferences.SB_RGB_OFF) {
            leftRgbMode
        } else {
            HookPreferences.SB_RGB_AUTO
        }

    /**
     * Pre-decorates the CharSequence returned by Clock.getSmallTime() with MutableRgbSpan instances
     * so Clock.setText(smallTime) renders RGB on the very first frame with zero white-flash window
     * while preserving any native RelativeSizeSpan (e.g. 12h AM/PM styling).
     */
    private fun decorateClockTimeForRgb(baseTime: CharSequence): CharSequence {
        val plain = baseTime.toString()
        if (plain.isEmpty()) return baseTime
        val rgbMode = effectiveClockRgbMode()
        val isWaveActive = enabled && rgbClock && (
            rgbMode == HookPreferences.SB_RGB_AUTO ||
                (rgbMode == HookPreferences.SB_RGB_CUSTOM && leftRgbColors.size >= 2)
            )
        if (!isWaveActive) return baseTime

        val waveColors = resolveCyclicWaveColors(rgbMode, leftRgbColors)
        val spanChars = max(plain.length.toFloat(), 8f)
        val spans = if (clockWaveState.cachedText == plain && clockWaveState.spans.size == plain.length) {
            clockWaveState.spans
        } else {
            Array(plain.length) { MutableRgbSpan(Color.WHITE) }.also { created ->
                clockWaveState.cachedText = plain
                clockWaveState.spans = created
            }
        }
        val timePhase = rgbAccumPhase
        val ssb = SpannableStringBuilder(baseTime)
        val existing = ssb.getSpans(0, ssb.length, MutableRgbSpan::class.java)
        for (old in existing) {
            ssb.removeSpan(old)
        }
        for (i in spans.indices) {
            val u = (i.toFloat() / spanChars) * 0.55f - timePhase
            val norm = ((u % 1f) + 1f) % 1f
            spans[i].color = sampleWaveColorCyclic(waveColors, norm)
            ssb.setSpan(spans[i], i, i + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        return ssb
    }

    private fun applyClockRgbWave(clock: TextView) {
        val active = enabled && rgbClock
        val plain = clock.text?.toString().orEmpty()
        applySpanWaveOrSolidColor(
            tv = clock,
            plainText = plain,
            rgbMode = if (active) effectiveClockRgbMode() else HookPreferences.SB_RGB_OFF,
            rgbColors = leftRgbColors,
            staticColor = null,
            fallbackAuto = lastClockTintColor,
            state = clockWaveState,
            isLock = false,
            isClock = true,
            phaseOffset = 0.0f,
        )
    }

    private fun applyRgbColorsNow() {
        val clock = topClockRef?.get()
        if (clock != null && clock.isAttachedToWindow) {
            applyClockRgbWave(clock)
        }
        val psbv = phoneStatusBarRef?.get()
        val subTint = withSubAlpha(lastClockTintColor)
        if (leftRgbMode != HookPreferences.SB_RGB_OFF) {
            val leftTv = leftSubViewRef?.get()?.takeIf { it.isAttachedToWindow }
                ?: psbv?.let { findStartSideContainer(it)?.findViewWithTag<TextView>(TAG_LEFT_SUB_VIEW) }
            if (leftTv != null && leftTv.visibility == View.VISIBLE) {
                applySpanWaveOrSolidColor(
                    tv = leftTv,
                    plainText = leftPlainText.ifEmpty { leftTv.text?.toString().orEmpty() },
                    rgbMode = leftRgbMode,
                    rgbColors = leftRgbColors,
                    staticColor = leftColorInt,
                    fallbackAuto = subTint,
                    state = leftWaveState,
                    isLock = false,
                    isClock = false,
                    phaseOffset = 0.0f,
                )
            }
        }
        if (rightRgbMode != HookPreferences.SB_RGB_OFF) {
            val rightTv = rightSubViewRef?.get()?.takeIf { it.isAttachedToWindow }
                ?: psbv?.let { findEndSideContainer(it)?.findViewWithTag<TextView>(TAG_RIGHT_SUB_VIEW) }
            if (rightTv != null && rightTv.visibility == View.VISIBLE) {
                applyRightWaveOrSolidColor(
                    tv = rightTv,
                    plainText = rightPlainText.ifEmpty { rightTv.text?.toString().orEmpty() },
                    fallbackAuto = subTint,
                )
            }
        }
        val ksbv = keyguardStatusBarRef?.get()
        if (lockLeftRgbMode != HookPreferences.SB_RGB_OFF) {
            val lockTv = lockLeftSubViewRef?.get()?.takeIf { it.isAttachedToWindow }
                ?: ksbv?.findViewWithTag<TextView>(TAG_LOCK_LEFT_VIEW)
            if (lockTv != null && lockTv.visibility == View.VISIBLE) {
                applySpanWaveOrSolidColor(
                    tv = lockTv,
                    plainText = lockLeftPlainText.ifEmpty { lockTv.text?.toString().orEmpty() },
                    rgbMode = lockLeftRgbMode,
                    rgbColors = lockLeftRgbColors,
                    staticColor = lockLeftColorInt,
                    fallbackAuto = lastClockTintColor,
                    state = lockWaveState,
                    isLock = true,
                    isClock = false,
                    phaseOffset = 0.0f,
                )
            }
        }
    }

    private class MutableRgbSpan(var color: Int) : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.color = color
        }
    }

    /**
     * Unified zero-allocation per-character MutableRgbSpan wave for Clock, left/right sub-lines,
     * and lockscreen label.
     *
     * Immune to OriginOS 6 HWUI/Skia LinearGradient shader drops (which caused solid-white flashes
     * on Clock during setText/redraws) and OriginOS 5 LinearGradient matrix-cache stalls, with zero
     * per-frame native Shader JNI allocations or setText()/requestLayout() churn.
     */
    private fun applySpanWaveOrSolidColor(
        tv: TextView,
        plainText: String,
        rgbMode: String,
        rgbColors: IntArray,
        staticColor: Int?,
        fallbackAuto: Int,
        state: WaveSpanState,
        isLock: Boolean,
        isClock: Boolean,
        phaseOffset: Float,
    ) {
        if (tv.paint.shader != null) {
            tv.paint.shader = null
        }
        val isWaveActive = enabled && (
            rgbMode == HookPreferences.SB_RGB_AUTO ||
                (rgbMode == HookPreferences.SB_RGB_CUSTOM && rgbColors.size >= 2)
            )
        if (!isWaveActive || plainText.isEmpty()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && !isLock) {
                if (tv.requestedFrameRate != View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) {
                    runCatching { tv.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) }
                }
            }
            state.cachedText = ""
            state.spans = emptyArray()
            val curText = tv.text
            if (curText is Spanned && plainText.isNotEmpty()) {
                val oldSpans = curText.getSpans(0, curText.length, MutableRgbSpan::class.java)
                if (oldSpans.isNotEmpty()) {
                    if (isClock) {
                        val cleaned = SpannableStringBuilder(curText)
                        for (sp in cleaned.getSpans(0, cleaned.length, MutableRgbSpan::class.java)) {
                            cleaned.removeSpan(sp)
                        }
                        tv.text = cleaned
                    } else {
                        tv.text = plainText
                    }
                }
            }
            if (!isClock) {
                val solid = staticColor ?: fallbackAuto
                if (tv.currentTextColor != solid) {
                    tv.setTextColor(solid)
                }
            }
            tv.invalidate()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && !isLock) {
            if (tv.requestedFrameRate != View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE) {
                runCatching { tv.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE) }
            }
        }
        if (softVrrGetInstanceMethod != null && !lastSoftVrrLiftedForRgb && isScreenInteractive) {
            syncStatusBarSoftVrrForRgb(true)
        }

        val waveColors = resolveCyclicWaveColors(rgbMode, rgbColors)
        val timePhase = rgbAccumPhase
        val minSpanChars = if (isClock) 8f else 10f
        val spanChars = max(plainText.length.toFloat(), minSpanChars)
        val currentSpanned = tv.text as? Spanned
        val spansLive = currentSpanned != null &&
            state.cachedText == plainText &&
            state.spans.size == plainText.length &&
            currentSpanned.length == plainText.length &&
            currentSpanned.getSpanStart(state.spans[0]) == 0 &&
            currentSpanned.getSpanStart(state.spans[plainText.length - 1]) == plainText.length - 1

        if (spansLive) {
            val spans = state.spans
            for (i in spans.indices) {
                val u = (i.toFloat() / spanChars) * 0.55f - timePhase + phaseOffset
                val norm = ((u % 1f) + 1f) % 1f
                spans[i].color = sampleWaveColorCyclic(waveColors, norm)
            }
            tv.invalidate()
        } else {
            val curText = tv.text
            val ssb = if (isClock && curText is Spanned && TextUtils.equals(curText, plainText)) {
                SpannableStringBuilder(curText).apply {
                    for (sp in getSpans(0, length, MutableRgbSpan::class.java)) {
                        removeSpan(sp)
                    }
                }
            } else {
                SpannableStringBuilder(plainText)
            }
            val spans = Array(plainText.length) { i ->
                val u = (i.toFloat() / spanChars) * 0.55f - timePhase + phaseOffset
                val norm = ((u % 1f) + 1f) % 1f
                MutableRgbSpan(sampleWaveColorCyclic(waveColors, norm)).also { sp ->
                    ssb.setSpan(sp, i, i + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            state.cachedText = plainText
            state.spans = spans
            tv.setText(ssb, TextView.BufferType.SPANNABLE)
        }
    }

    private fun applyRightWaveOrSolidColor(
        tv: TextView,
        plainText: String,
        fallbackAuto: Int,
    ) {
        applySpanWaveOrSolidColor(
            tv = tv,
            plainText = plainText,
            rgbMode = rightRgbMode,
            rgbColors = rightRgbColors,
            staticColor = rightColorInt,
            fallbackAuto = fallbackAuto,
            state = rightWaveState,
            isLock = false,
            isClock = false,
            phaseOffset = 0.30f,
        )
    }

    private fun resolveCyclicWaveColors(rgbMode: String, rgbColors: IntArray): IntArray =
        if (rgbMode == HookPreferences.SB_RGB_AUTO || rgbColors.size < 2) {
            RAINBOW_WAVE_COLORS
        } else {
            rgbColors
        }

    private fun sampleWaveColorCyclic(colors: IntArray, normPos: Float): Int {
        if (colors.size <= 1) return colors.firstOrNull() ?: Color.WHITE
        val segments = colors.size
        val wrapped = ((normPos % 1f) + 1f) % 1f
        val scaled = wrapped * segments
        val idx = scaled.toInt().coerceIn(0, segments - 1)
        val nextIdx = (idx + 1) % segments
        val frac = scaled - idx
        val c0 = colors[idx]
        val c1 = colors[nextIdx]
        val r = (Color.red(c0) + (Color.red(c1) - Color.red(c0)) * frac).roundToInt().coerceIn(0, 255)
        val g = (Color.green(c0) + (Color.green(c1) - Color.green(c0)) * frac).roundToInt().coerceIn(0, 255)
        val b = (Color.blue(c0) + (Color.blue(c1) - Color.blue(c0)) * frac).roundToInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    private fun parseRgbIntArray(raw: String): IntArray {
        val list = HookPreferences.parseRgbColorList(raw).mapNotNull { hex ->
            runCatching { Color.parseColor(hex) }.getOrNull()
        }
        return if (list.size >= 2) {
            list.toIntArray()
        } else {
            intArrayOf(0xFFFF4D6D.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt())
        }
    }

    private fun resolveCustomSbTypeface(ctx: Context?): Typeface? {
        if (!sbCustomFontEnabled) return null
        val curToken = sbCustomFontToken
        val cached = sbCustomTypeface
        if (cached != null && loadedSbFontToken == curToken) return cached
        val targetCtx = ctx ?: return cached
        val loaded = runCatching {
            val cacheFile = java.io.File(targetCtx.cacheDir, "oh_sb_font_$curToken.ttf")
            if (!cacheFile.isFile || cacheFile.length() < 1024L) {
                targetCtx.cacheDir.listFiles()?.forEach { f ->
                    if (f.name.startsWith("oh_sb_font_") && f.name != cacheFile.name) {
                        runCatching { f.delete() }
                    }
                }
                val pfd = module.openRemoteFile(SystemFontHook.REMOTE_STATUSBAR_FONT_FILE)
                pfd.use { fd ->
                    java.io.FileInputStream(fd.fileDescriptor).use { input ->
                        java.io.FileOutputStream(cacheFile).use { out ->
                            input.copyTo(out)
                            out.flush()
                        }
                    }
                }
            }
            if (cacheFile.isFile && cacheFile.length() >= 1024L) {
                Typeface.createFromFile(cacheFile)
            } else {
                null
            }
        }.getOrNull()
        if (loaded != null) {
            sbCustomTypeface = loaded
            loadedSbFontToken = curToken
        }
        return loaded ?: cached
    }

    private fun applyClockCustomTypeface(clock: TextView) {
        if (defaultClockTypeface == null) {
            defaultClockTypeface = clock.typeface
        }
        val custom = if (sbCustomFontEnabled) resolveCustomSbTypeface(clock.context) else null
        if (custom != null) {
            if (clock.typeface !== custom) clock.typeface = custom
        } else {
            val orig = defaultClockTypeface
            if (orig != null && clock.typeface !== orig) {
                clock.typeface = orig
            }
        }
    }

    private fun createWeightTypeface(weight: Int): Typeface {
        val custom = if (sbCustomFontEnabled) resolveCustomSbTypeface(appContext) else null
        if (custom != null) {
            return runCatching {
                Typeface.create(custom, weight.coerceIn(200, 900), false)
            }.getOrDefault(custom)
        }
        return runCatching {
            Typeface.create(Typeface.DEFAULT, weight.coerceIn(200, 900), false)
        }.getOrElse {
            Typeface.create("sans-serif-medium", if (weight >= 650) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    private fun parseOptionalColor(hex: String): Int? {
        val clean = HookPreferences.normalizeColorHex(hex)
        if (clean.isEmpty()) return null
        return runCatching { Color.parseColor(clean) }.getOrNull()
    }

    private fun withSubAlpha(color: Int): Int {
        val baseAlpha = Color.alpha(color)
        val scaled = (baseAlpha * 0.90f).roundToInt().coerceIn(0, 255)
        return Color.argb(scaled, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun findStartSideContainer(psbv: ViewGroup): FrameLayout? {
        val ctx = psbv.context
        val resId = ctx.resources.getIdentifier("status_bar_start_side_container", "id", ctx.packageName)
        if (resId != 0) {
            (psbv.findViewById<View>(resId) as? FrameLayout)?.let { return it }
        }
        val contents = (runCatching { sbContentsField?.get(psbv) as? ViewGroup }.getOrNull())
            ?: return null
        for (i in 0 until contents.childCount) {
            val child = contents.getChildAt(i)
            if (child is FrameLayout) return child
        }
        return null
    }

    private fun findEndSideContainer(psbv: ViewGroup): FrameLayout? {
        val ctx = psbv.context
        val resId = ctx.resources.getIdentifier("status_bar_end_side_container", "id", ctx.packageName)
        if (resId != 0) {
            (psbv.findViewById<View>(resId) as? FrameLayout)?.let { return it }
        }
        val contents = (runCatching { sbContentsField?.get(psbv) as? ViewGroup }.getOrNull())
            ?: return null
        for (i in contents.childCount - 1 downTo 0) {
            val child = contents.getChildAt(i)
            if (child is FrameLayout) return child
        }
        return null
    }

    private fun findPrimaryChild(container: FrameLayout, skipTag: String): View? {
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child.tag != skipTag) return child
        }
        return null
    }

    private fun buildSlotText(mode: String, sideCustomText: String, cal: Calendar): String {
        return when (mode) {
            HookPreferences.SB_CONTENT_SOLAR -> VietnameseLunarCalendar.formatSolarShort(cal)
            HookPreferences.SB_CONTENT_LUNAR -> VietnameseLunarCalendar.formatLunarShort(cal)
            HookPreferences.SB_CONTENT_SOLAR_LUNAR -> VietnameseLunarCalendar.formatSolarAndLunar(cal)
            HookPreferences.SB_CONTENT_CUSTOM -> sideCustomText
            HookPreferences.SB_CONTENT_BATTERY -> latestBatteryText.ifEmpty {
                queryBatterySnapshotOnce()
                latestBatteryText
            }
            else -> ""
        }
    }

    private fun updateLockscreenLeftOverlay(ksbv: ViewGroup, cal: Calendar = Calendar.getInstance()) {
        val ctx = ksbv.context
        val carrierView = findKeyguardCarrierLabel(ksbv)
        val startContainerId = ctx.resources.getIdentifier("status_bar_start_side_container", "id", ctx.packageName)
        val targetHost: ViewGroup = (if (startContainerId != 0) {
            ksbv.findViewById<View>(startContainerId) as? FrameLayout
        } else {
            null
        }) ?: ksbv

        var lockView = ksbv.findViewWithTag<TextView>(TAG_LOCK_LEFT_VIEW)

        val lockText = if (enabled) buildSlotText(lockLeftContent, lockLeftCustomText, cal) else ""
        if (lockText.isEmpty()) {
            lockView?.visibility = View.GONE
            if (carrierView != null && carrierView.alpha == 0f) {
                carrierView.alpha = 1f
            }
            return
        }

        ksbv.clipChildren = false
        ksbv.clipToPadding = false
        targetHost.clipChildren = false
        targetHost.clipToPadding = false
        (targetHost.parent as? ViewGroup)?.let {
            it.clipChildren = false
            it.clipToPadding = false
        }
        if (carrierView != null && carrierView.alpha != 0f) {
            carrierView.alpha = 0f
        }

        val carrierTint = carrierView?.currentTextColor?.takeIf { Color.alpha(it) > 0 }
        val lockFallback = carrierTint ?: lastClockTintColor
        val insideStartContainer = targetHost !== ksbv && targetHost is FrameLayout
        val startMargin = if (insideStartContainer) {
            (carrierView?.layoutParams as? ViewGroup.MarginLayoutParams)
                ?.marginStart
                ?.coerceIn(0, dpToPx(ctx, 16))
                ?: dpToPx(ctx, 4)
        } else {
            (carrierView?.layoutParams as? ViewGroup.MarginLayoutParams)
                ?.marginStart
                ?.takeIf { it > 0 }
                ?: dpToPx(ctx, 18)
        }
        val topPad = carrierView?.paddingTop ?: 0

        if (lockView == null) {
            lockView = TextView(ctx).apply {
                tag = TAG_LOCK_LEFT_VIEW
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                typeface = createWeightTypeface(lockLeftFontWeight)
                maxWidth = dpToPx(ctx, 180)
                setPaddingRelative(0, topPad, 0, 0)
                setTextColor(lockLeftColorInt ?: lockFallback)
            }
            val lp = if (targetHost is RelativeLayout) {
                RelativeLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                ).apply {
                    addRule(RelativeLayout.ALIGN_PARENT_START)
                    marginStart = startMargin
                }
            } else {
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.START or Gravity.CENTER_VERTICAL,
                ).apply {
                    marginStart = startMargin
                }
            }
            targetHost.addView(lockView, lp)
        } else {
            if (lockView.paddingTop != topPad) {
                lockView.setPaddingRelative(0, topPad, 0, 0)
            }
            val lp = lockView.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null && lp.marginStart != startMargin) {
                lp.marginStart = startMargin
                lockView.layoutParams = lp
            }
        }

        lockView.typeface = createWeightTypeface(lockLeftFontWeight)
        lockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, lockLeftTextSp.toFloat())
        lockView.translationX = dpToPx(ctx, lockLeftOffsetXDp).toFloat()
        lockView.translationY = dpToPx(ctx, lockLeftOffsetYDp).toFloat()
        lockLeftPlainText = lockText
        if (lockLeftRgbMode == HookPreferences.SB_RGB_OFF && !TextUtils.equals(lockView.text, lockText)) {
            lockView.text = lockText
        }
        lockLeftSubViewRef = WeakReference(lockView)
        applySpanWaveOrSolidColor(
            tv = lockView,
            plainText = lockText,
            rgbMode = lockLeftRgbMode,
            rgbColors = lockLeftRgbColors,
            staticColor = lockLeftColorInt,
            fallbackAuto = lockFallback,
            state = lockWaveState,
            isLock = true,
            isClock = false,
            phaseOffset = 0.0f,
        )
        if (lockView.visibility != View.VISIBLE) {
            lockView.visibility = View.VISIBLE
        }
    }

    private fun findKeyguardCarrierLabel(ksbv: ViewGroup): TextView? {
        val ctx = ksbv.context
        val resId = ctx.resources.getIdentifier("keyguard_carrier_text", "id", ctx.packageName)
        if (resId != 0) {
            (ksbv.findViewById<View>(resId) as? TextView)?.let { return it }
        }
        return runCatching { keyguardCarrierField?.get(ksbv) as? TextView }.getOrNull()
    }

    private fun needsBatteryData(): Boolean =
        enabled && (
            leftContent == HookPreferences.SB_CONTENT_BATTERY ||
                rightContent == HookPreferences.SB_CONTENT_BATTERY ||
                lockLeftContent == HookPreferences.SB_CONTENT_BATTERY
            )

    private fun isMetricDue(lastSampleMs: Long, intervalMs: Long, nowMs: Long): Boolean {
        if (lastSampleMs == 0L) return true
        val guardMs = (intervalMs - 60L).coerceAtLeast(150L)
        return (nowMs - lastSampleMs) >= guardMs
    }

    private fun remainingMetricDelayMs(lastSampleMs: Long, intervalMs: Long, nowMs: Long): Long {
        if (lastSampleMs == 0L) return 100L
        val elapsed = (nowMs - lastSampleMs).coerceAtLeast(0L)
        return if (elapsed >= intervalMs) 100L else (intervalMs - elapsed)
    }

    private fun nextMetricPollDelayMs(nowMs: Long): Long {
        var minDelay = Long.MAX_VALUE
        if (showBatteryTemp) {
            minDelay = minOf(minDelay, remainingMetricDelayMs(lastTempSampleMs, tempRefreshMs.toLong(), nowMs))
        }
        if (showBatteryPower) {
            minDelay = minOf(minDelay, remainingMetricDelayMs(lastPowerSampleMs, batteryRefreshMs.toLong(), nowMs))
        }
        if (showCpuUsage) {
            minDelay = minOf(minDelay, remainingMetricDelayMs(lastCpuPctSampleMs, cpuRefreshMs.toLong(), nowMs))
        }
        if (showCpuFreq) {
            minDelay = minOf(minDelay, remainingMetricDelayMs(lastCpuFreqSampleMs, cpuFreqRefreshMs.toLong(), nowMs))
        }
        if (showGpuUsage) {
            minDelay = minOf(minDelay, remainingMetricDelayMs(lastGpuSampleMs, gpuRefreshMs.toLong(), nowMs))
        }
        return if (minDelay == Long.MAX_VALUE) 10_000L else minDelay.coerceIn(100L, 10_000L)
    }

    private fun scheduleBatteryPoll() {
        mainHandler.removeCallbacks(batteryPollRunnable)
        val anyPolledMetric = showBatteryTemp || showBatteryPower || showCpuUsage || showCpuFreq || showGpuUsage
        if (batteryReceiverRegistered && isScreenInteractive && needsBatteryData() && anyPolledMetric) {
            val delayMs = nextMetricPollDelayMs(SystemClock.elapsedRealtime())
            mainHandler.postDelayed(batteryPollRunnable, delayMs)
        }
    }

    private fun needsRgbTicker(): Boolean =
        enabled && (
            rgbClock ||
                (leftRgbMode != HookPreferences.SB_RGB_OFF && leftContent != HookPreferences.SB_CONTENT_NONE) ||
                (rightRgbMode != HookPreferences.SB_RGB_OFF && rightContent != HookPreferences.SB_CONTENT_NONE) ||
                (lockLeftRgbMode != HookPreferences.SB_RGB_OFF && lockLeftContent != HookPreferences.SB_CONTENT_NONE)
            )

    private fun needsDecimalBattery(): Boolean = enabled && decimalBattery

    private fun decimalBatteryIntervalMs(): Long =
        if (lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING) 400L else 1000L

    private fun scheduleDecimalBatteryTick() {
        mainHandler.removeCallbacks(decimalBatteryRunnable)
        if (batteryReceiverRegistered && isScreenInteractive && needsDecimalBattery()) {
            mainHandler.postDelayed(decimalBatteryRunnable, decimalBatteryIntervalMs())
        }
    }

    private fun scheduleRgbTick() {
        stopRgbTicker()
        if (!tornDown && batteryReceiverRegistered && isScreenInteractive && needsRgbTicker()) {
            syncStatusBarSoftVrrForRgb(true)
            rgbFrameCallbackScheduled = true
            Choreographer.getInstance().postFrameCallback(rgbFrameCallback)
        } else {
            syncStatusBarSoftVrrForRgb(false)
        }
    }

    private fun syncBatteryReceiverState() {
        if (tornDown) return
        val ctx = appContext ?: return
        val needBattery = needsBatteryData()
        val needRgb = needsRgbTicker()
        val needDecimal = needsDecimalBattery()
        val needReceiver = needBattery || needRgb || needDecimal
        if (needReceiver && !batteryReceiverRegistered) {
            runCatching {
                val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
                isScreenInteractive = pm?.isInteractive ?: true
                val filter = IntentFilter().apply {
                    addAction(Intent.ACTION_BATTERY_CHANGED)
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                }
                val sticky = ctx.registerReceiver(batteryReceiver, filter)
                batteryReceiverRegistered = true
                if (needBattery || needDecimal) {
                    if (sticky != null) {
                        updateBatterySnapshot(ctx, sticky)
                    } else {
                        queryBatterySnapshotOnce()
                    }
                }
                if (needBattery) {
                    scheduleBatteryPoll()
                }
                if (needRgb) {
                    scheduleRgbTick()
                }
                if (needDecimal) {
                    lastDecimalTickMs = SystemClock.elapsedRealtime()
                    applyDecimalBatteryToAllViews()
                    scheduleDecimalBatteryTick()
                }
            }
        } else if (!needReceiver && batteryReceiverRegistered) {
            stopFpsWorker()
            mainHandler.removeCallbacks(batteryPollRunnable)
            stopRgbTicker()
            syncStatusBarSoftVrrForRgb(false)
            mainHandler.removeCallbacks(decimalBatteryRunnable)
            runCatching {
                ctx.unregisterReceiver(batteryReceiver)
                batteryReceiverRegistered = false
            }
        } else if (needReceiver) {
            if (needBattery) {
                if (showCurrentFps && isScreenInteractive) {
                    startFpsWorkerIfNeeded()
                } else {
                    stopFpsWorker()
                }
                recomputeBatteryText(ctx, forceSample = true)
                scheduleBatteryPoll()
            } else {
                stopFpsWorker()
                mainHandler.removeCallbacks(batteryPollRunnable)
            }
            if (needRgb) {
                scheduleRgbTick()
            } else {
                stopRgbTicker()
                syncStatusBarSoftVrrForRgb(false)
            }
            if (needDecimal) {
                if (lastDecimalTickMs == 0L || lastBatteryLevel < 0) {
                    lastDecimalTickMs = SystemClock.elapsedRealtime()
                    queryBatterySnapshotOnce()
                }
                applyDecimalBatteryToAllViews()
                scheduleDecimalBatteryTick()
            } else {
                mainHandler.removeCallbacks(decimalBatteryRunnable)
                restoreNativeBatteryPercentAllViews()
            }
        }
    }

    private fun queryBatterySnapshotOnce(forceSample: Boolean = false) {
        val ctx = appContext ?: return
        var handled = false
        runCatching {
            val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) {
                updateBatterySnapshot(ctx, sticky, forceSample = forceSample)
                handled = true
            }
        }
        if (!handled) {
            recomputeBatteryText(ctx, forceSample = forceSample)
        }
    }

    private fun updateBatterySnapshot(
        ctx: Context?,
        intent: Intent,
        forceSample: Boolean = false,
    ) {
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val rawVoltage = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val voltageMv = if (rawVoltage > 100_000) rawVoltage / 1000 else rawVoltage
        val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val rawScale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val nativeSocDecimal = intent.getIntExtra("soc_decimal", 0)
        val prevStatus = lastBatteryStatus
        val prevPlugged = lastBatteryPlugged
        if (tempTenths > 0) lastTempTenths = tempTenths
        if (voltageMv > 0) lastVoltageMv = voltageMv
        if (status != -1) lastBatteryStatus = status
        lastBatteryPlugged = plugged
        if (rawLevel >= 0) {
            val pct = ((rawLevel * 100f) / rawScale).roundToInt().coerceIn(0, 100)
            // Vivo sends soc_decimal = level * 100 (e.g. 7500 -> .00) on PD PPS / discharging.
            // Only snap to native soc_decimal when it carries genuine non-zero sub-percent digits
            // AND the value actually changed so periodic sticky polls never reset live integration!
            val isRealNativeDecimal = nativeSocDecimal > 0 &&
                abs((pct * 100) - nativeSocDecimal) < 300 &&
                (nativeSocDecimal % 100 != 0)
            if (isRealNativeDecimal) {
                if (nativeSocDecimal != lastNativeSocDecimal) {
                    val nativeLevel = (nativeSocDecimal / 100).coerceIn(0, 100)
                    val nativeFrac = ((nativeSocDecimal % 100) / 100.0).coerceIn(0.0, 0.99)
                    val isChargingNow = lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING
                    val sameLevel = nativeLevel == lastBatteryLevel
                    val directionOk = !sameLevel ||
                        (isChargingNow && nativeFrac >= decimalFraction - 0.005) ||
                        (!isChargingNow && nativeFrac <= decimalFraction + 0.005)
                    lastNativeSocDecimal = nativeSocDecimal
                    lastNativeSocMs = SystemClock.elapsedRealtime()
                    if (directionOk) {
                        lastBatteryLevel = nativeLevel
                        decimalFraction = nativeFrac
                        lastDecimalTickMs = lastNativeSocMs
                    }
                }
            } else {
                onBatteryIntegerLevelObserved(ctx, pct)
            }
            // If just switched from charging to discharging right at .00 boundary, give natural headroom
            if (prevStatus == BatteryManager.BATTERY_STATUS_CHARGING &&
                lastBatteryStatus != BatteryManager.BATTERY_STATUS_CHARGING &&
                decimalFraction < 0.02 &&
                pct in 1..99
            ) {
                decimalFraction = 0.50
            }
        }
        val plugOrStatusChanged = (prevPlugged != plugged) || (prevStatus != -1 && status != -1 && prevStatus != status)
        recomputeBatteryText(ctx, forceSample = forceSample || plugOrStatusChanged)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookBatteryMeterView(cl: ClassLoader) {
        val candidates = listOf(
            "com.android.systemui.battery.BatteryMeterView",
            "com.vivo.systemui.battery.VivoBatteryMeterView",
        )
        val targetMethods = setOf(
            "setPercentTextAtCurrentLevel",
            "updatePercentText",
            "updatePercentTextLegacy",
            "onBatteryLevelChanged",
            "onAttachedToWindow",
        )
        for (clsName in candidates) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                if (batteryPercentViewField == null) {
                    batteryPercentViewField = findField(cls, "mBatteryPercentView")
                }
                if (batteryLevelField == null) {
                    batteryLevelField = findField(cls, "mLevel")
                }
                if (batterySetPercentMethod == null) {
                    batterySetPercentMethod = cls.declaredMethods.firstOrNull {
                        it.name == "setPercentTextAtCurrentLevel" && it.parameterCount == 0
                    }?.apply { isAccessible = true }
                }
                var hooked = 0
                for (method in cls.declaredMethods) {
                    if (method.name in targetMethods) {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val bmv = chain.thisObject as? View
                                if (bmv != null) {
                                    trackBatteryMeterView(bmv)
                                    if (appContext == null) {
                                        appContext = bmv.context.applicationContext ?: bmv.context
                                        mainHandler.post { syncBatteryReceiverState() }
                                    }
                                    if (!inDecimalBatteryApply && needsDecimalBattery()) {
                                        applyDecimalBatteryToView(bmv)
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                }
                module.log(Log.INFO, TAG, "Hooked $clsName ($hooked methods) for decimal battery")
            }.onFailure { err ->
                module.log(Log.WARN, TAG, "$clsName decimal battery hook skipped: ${err.message}")
            }
        }
    }

    /**
     * OriginOS 5 (Android 15) `SoftVrrUtils` caps the StatusBar DecorView to `mStatusBarFps = 2.0f`
     * via `VRRUtils.setVRRFpsForWindow(...)`, lifting it only for ~2 seconds on wake/touch
     * (`boostFpsStatusBar`) before clamping back to 2 FPS.
     *
     * IMPORTANT: NEVER hook `View.setSoftFrameParam` globally or touch `NotificationShadeWindowView`
     * (`KeyguardStatusBarView.rootView`), as invoking `setSoftFrameParam` on the Lockscreen/Shade
     * window freezes Lockscreen + Notification Shade on OriginOS 5!
     * Instead, ONLY hook `SoftVrrUtils` itself using Vivo's own official APIs:
     * - On `enableFunction`: skip enabling SoftVRR when RGB is already active at startup (identical
     *   to Vivo's own flagship whitelist `PD2408/PD2405/PD2415/PD2419` and OriginOS 6).
     * - If SoftVRR is already active (Hot Reload toggle): raise `mStatusBarFps` to `60.0f` and call
     *   Vivo's own `enhanceStatusBarFps(60.0f, ...)` on `mStatusBarDecorView` ONLY.
     * - When RGB is turned off: restore `mStatusBarFps = 2.0f` and `recoverToStatusBarBaseFps`.
     */
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookSoftVrr(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.vivo.systemui.statusbar.perfopt.SoftVrrUtils", false, cl)
            softVrrIsEnableField = findField(cls, "mIsEnable")
            softVrrHasFunctionField = findField(cls, "mHasFunction")
            softVrrStatusBarFpsField = findField(cls, "mStatusBarFps")
            softVrrGetInstanceMethod = cls.declaredMethods.firstOrNull {
                it.name == "getInstance" && it.parameterCount == 0
            }?.apply { isAccessible = true }
            softVrrEnhanceFpsMethod = cls.declaredMethods.firstOrNull {
                it.name == "enhanceStatusBarFps" &&
                    it.parameterCount == 2 &&
                    it.parameterTypes[0] == Float::class.javaPrimitiveType
            }?.apply { isAccessible = true }
            softVrrRecoverFpsMethod = cls.declaredMethods.firstOrNull {
                it.name == "recoverToStatusBarBaseFps" && it.parameterCount == 1
            }?.apply { isAccessible = true }

            var hooked = 0
            for (method in cls.declaredMethods) {
                when (method.name) {
                    "enableFunction" -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = chain.thisObject
                                if (inst != null) softVrrInstanceRef = WeakReference(inst)
                                if (needsRgbTicker()) {
                                    // Match Vivo's flagship whitelist (PD2408/PD2405/PD2415/PD2419):
                                    // keep mStatusBarFps at 60f and skip enabling 2 FPS SoftVRR.
                                    runCatching { softVrrStatusBarFpsField?.setFloat(inst, 60.0f) }
                                    return@intercept null
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                    "enableStatusBarFps",
                    "recoverToStatusBarBaseFps",
                    "enhanceStatusBarFps",
                    "initStatusBarDecorView",
                    -> {
                        method.isAccessible = true
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val inst = chain.thisObject
                                if (inst != null) softVrrInstanceRef = WeakReference(inst)
                                if (inSoftVrrApply.get() == true) return@intercept chain.proceed()
                                if (needsRgbTicker()) {
                                    runCatching { softVrrStatusBarFpsField?.setFloat(inst, 60.0f) }
                                    if (method.name == "enhanceStatusBarFps" && method.parameterCount == 2) {
                                        val reqFps = (chain.getArg(0) as? Float) ?: 60.0f
                                        if (reqFps < 60.0f) {
                                            val args = chain.args.toTypedArray()
                                            args[0] = 60.0f
                                            return@intercept chain.proceed(args)
                                        }
                                    }
                                }
                                val res = chain.proceed()
                                if (method.name == "initStatusBarDecorView" && needsRgbTicker() && isScreenInteractive) {
                                    mainHandler.post { syncStatusBarSoftVrrForRgb(true) }
                                }
                                res
                            }
                        hooked++
                    }
                }
            }
            module.log(Log.INFO, TAG, "Hooked SoftVrrUtils ($hooked methods) for OS5 RGB smoothness")
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "SoftVrrUtils not present (expected on OS6): ${err.message}")
        }
    }

    private fun syncStatusBarSoftVrrForRgb(rgbActive: Boolean) {
        // 1. Android 15+ (API 35+, OriginOS 5 & 6) ViewRootImpl Toolkit Frame Rate voting:
        //    NEVER vote a numeric 60f here — on 120Hz/144Hz panels, voting 60f from the
        //    always-on-top StatusBar window drags the entire display down to 60Hz while swiping!
        //    Use REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE so StatusBar RGB redraws never
        //    interfere with the foreground app's 120Hz/144Hz refresh rate.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val defaultRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            val noPref = View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
            topClockRef?.get()?.let { tv ->
                val want = if (rgbActive && rgbClock) noPref else defaultRate
                runCatching { tv.setRequestedFrameRate(want) }
            }
            leftSubViewRef?.get()?.let { tv ->
                val want = if (rgbActive && leftRgbMode != HookPreferences.SB_RGB_OFF) noPref else defaultRate
                runCatching { tv.setRequestedFrameRate(want) }
            }
            rightSubViewRef?.get()?.let { tv ->
                val want = if (rgbActive && rightRgbMode != HookPreferences.SB_RGB_OFF) noPref else defaultRate
                runCatching { tv.setRequestedFrameRate(want) }
            }
        }

        // 2. OriginOS 5 SoftVrrUtils StatusBar FPS cap control (ONLY touches mStatusBarDecorView)
        val softInst = softVrrInstanceRef?.get() ?: runCatching {
            softVrrGetInstanceMethod?.invoke(null)?.also {
                softVrrInstanceRef = WeakReference(it)
            }
        }.getOrNull() ?: return

        val hasFunc = runCatching { softVrrHasFunctionField?.getBoolean(softInst) == true }.getOrDefault(false)
        inSoftVrrApply.set(true)
        try {
            if (rgbActive) {
                runCatching { softVrrStatusBarFpsField?.setFloat(softInst, 60.0f) }
                if (hasFunc) {
                    runCatching { softVrrEnhanceFpsMethod?.invoke(softInst, 60.0f, "originhooks_rgb") }
                }
                lastSoftVrrLiftedForRgb = true
            } else if (lastSoftVrrLiftedForRgb && !needsRgbTicker()) {
                runCatching { softVrrStatusBarFpsField?.setFloat(softInst, 2.0f) }
                if (hasFunc) {
                    runCatching { softVrrRecoverFpsMethod?.invoke(softInst, "originhooks_rgb_off") }
                }
                lastSoftVrrLiftedForRgb = false
            }
        } finally {
            inSoftVrrApply.set(false)
        }
    }

    private fun trackBatteryMeterView(bmv: View) {
        synchronized(batteryMeterRefs) {
            val iter = batteryMeterRefs.iterator()
            var exists = false
            while (iter.hasNext()) {
                val ref = iter.next().get()
                if (ref == null) {
                    iter.remove()
                } else if (ref === bmv) {
                    exists = true
                }
            }
            if (!exists) {
                batteryMeterRefs.add(WeakReference(bmv))
            }
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun ensureBatteryDesignCapacity(ctx: Context?): Double {
        if (batteryDesignCapacityMah > 500.0) return batteryDesignCapacityMah
        if (ctx != null) {
            val cap = runCatching {
                val ppCls = Class.forName("com.android.internal.os.PowerProfile")
                val ctor = ppCls.getConstructor(Context::class.java)
                val pp = ctor.newInstance(ctx)
                val m = ppCls.getMethod("getBatteryCapacity")
                (m.invoke(pp) as? Double) ?: 0.0
            }.getOrDefault(0.0)
            if (cap in 1500.0..20000.0) {
                batteryDesignCapacityMah = cap
                return cap
            }
        }
        batteryDesignCapacityMah = 5500.0
        return batteryDesignCapacityMah
    }

    private fun onBatteryIntegerLevelObserved(ctx: Context?, newLevel: Int) {
        if (newLevel !in 0..100) return
        val prev = lastBatteryLevel
        val nowMs = SystemClock.elapsedRealtime()
        val isCharging = lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING
        if (prev == -1) {
            if (newLevel == 0) return
            lastBatteryLevel = newLevel
            lastDecimalTickMs = nowMs
            val designMah = ensureBatteryDesignCapacity(ctx)
            val bm = ctx?.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val counter = runCatching {
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: -1
            }.getOrDefault(-1)
            if (counter > 10_000 && newLevel in 1..99) {
                lastChargeCounterUah = counter
                levelAnchorCounterUah = counter
                val impliedUah = counter / (newLevel / 100.0)
                if (newLevel in 10..95 && impliedUah in 1_000_000.0..15_000_000.0) {
                    effectiveCapacityUah = impliedUah
                } else {
                    val designUah = designMah * 1000.0
                    val ratio = impliedUah / designUah
                    effectiveCapacityUah = when {
                        ratio in 0.35..0.65 -> designUah * 0.5
                        ratio in 0.75..1.30 -> designUah
                        else -> impliedUah
                    }
                }
            }
            // Start with unbiased direction headroom so <100% battery health never clamps to .00%
            decimalFraction = when {
                newLevel >= 100 -> 0.0
                isCharging -> 0.20
                else -> 0.85
            }
        } else if (newLevel != prev) {
            // Guard against bogus 0% glitch while running
            if (newLevel == 0 && prev > 2) return
            decimalFraction = when {
                newLevel >= 100 -> 0.0
                newLevel > prev -> 0.01
                else -> 0.99
            }
            lastBatteryLevel = newLevel
            lastDecimalTickMs = nowMs
            val bm = ctx?.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val counter = runCatching {
                bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER) ?: -1
            }.getOrDefault(-1)
            if (counter > 10_000) {
                if (levelAnchorCounterUah > 10_000) {
                    val lvlDiff = abs(newLevel - prev).coerceAtLeast(1)
                    val stepUah = abs(counter - levelAnchorCounterUah).toDouble() / lvlDiff
                    if (stepUah in 8_000.0..120_000.0) {
                        measuredUahPerPercent = if (measuredUahPerPercent <= 0.0) {
                            stepUah
                        } else {
                            measuredUahPerPercent * 0.6 + stepUah * 0.4
                        }
                    }
                }
                levelAnchorCounterUah = counter
                lastChargeCounterUah = counter
                if (newLevel in 1..99 && effectiveCapacityUah <= 0.0) {
                    val designUah = ensureBatteryDesignCapacity(ctx) * 1000.0
                    val implied = counter / (newLevel / 100.0)
                    effectiveCapacityUah = if (implied / designUah in 0.35..0.65) designUah * 0.5 else designUah
                }
            }
        }
    }

    private fun resolvePackCapacityMah(ctx: Context?): Double {
        val nowMs = SystemClock.elapsedRealtime()
        if (nowMs - cachedSysfsChargeFullMs > 30_000L) {
            cachedSysfsChargeFullMs = nowMs
            val sysfsUah = runCatching {
                java.io.File("/sys/class/power_supply/battery/charge_full")
                    .readText()
                    .trim()
                    .toLongOrNull() ?: 0L
            }.getOrDefault(0L)
            if (sysfsUah in 1_000_000L..15_000_000L) {
                cachedSysfsChargeFullMah = sysfsUah / 1000.0
            }
        }
        return when {
            cachedSysfsChargeFullMah in 1000.0..15000.0 -> cachedSysfsChargeFullMah
            measuredUahPerPercent in 8_000.0..120_000.0 -> measuredUahPerPercent / 10.0
            effectiveCapacityUah in 1_000_000.0..15_000_000.0 -> effectiveCapacityUah / 1000.0
            else -> ensureBatteryDesignCapacity(ctx)
        }
    }

    private fun parseCurrentNowMa(rawCurr: Int, isCharging: Boolean): Double {
        if (rawCurr == 0 || rawCurr == Int.MIN_VALUE) return 0.0
        // Android Health HAL / BatteryManager.BATTERY_PROPERTY_CURRENT_NOW always reports in µA
        // on API 29+ (OriginOS 5, 6 & 7). Never skip /1000 for small values like -7000 µA (-7 mA)
        // during hardware bypass or trickle charging (avoids 1000x power spikes after Hot Reload).
        val ma = abs(rawCurr.toLong()) / 1_000.0
        return ma.coerceIn(0.0, if (isCharging) 25_000.0 else 8_000.0)
    }

    private fun stepDecimalBatteryFraction(ctx: Context?) {
        if (ctx == null) return
        val lvl = lastBatteryLevel
        if (lvl !in 0..99) return
        val nowMs = SystemClock.elapsedRealtime()
        val prevMs = lastDecimalTickMs
        lastDecimalTickMs = nowMs
        if (prevMs <= 0L) return

        // If Vivo FlashCharge is actively feeding genuine live soc_decimal digits, let it drive
        // directly without running parallel integration that could fight or jump backwards.
        if (lastNativeSocDecimal > 0 && (nowMs - lastNativeSocMs) < 2_500L) {
            return
        }

        val dtSec = ((nowMs - prevMs) / 1000.0).coerceIn(0.05, 3.0)
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return
        val isCharging = lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING
        val isFull = lastBatteryStatus == BatteryManager.BATTERY_STATUS_FULL
        if (isFull && !isCharging) return

        val packCapMah = resolvePackCapacityMah(ctx)
        val highSocChargeScale = when {
            lvl >= 95 -> 1.85
            lvl >= 85 -> 1.45
            else -> 1.0
        }
        val effectiveStepCapMah = if (isCharging) packCapMah * highSocChargeScale else packCapMah * 1.30

        val rawCurr = runCatching {
            bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrDefault(0)
        val ma = parseCurrentNowMa(rawCurr, isCharging)
        if (ma <= 0.5) return

        // Smooth monotonic current integration (no lumpy CHARGE_COUNTER double-counting jumps)
        val rawStep = (ma * dtSec) / (effectiveStepCapMah * 36.0)
        val maxStep = if (isCharging) 0.05 else 0.02
        val clampedStep = rawStep.coerceIn(0.0, maxStep)
        val deltaPct = if (isCharging) clampedStep else -clampedStep

        if (deltaPct != 0.0) {
            // Smooth asymptotic boundary taper so .xx% decelerates gracefully near .01% / .99%
            val taper = if (deltaPct < 0.0 && decimalFraction < 0.25) {
                (decimalFraction / 0.25).coerceIn(0.06, 1.0)
            } else if (deltaPct > 0.0 && decimalFraction > 0.72) {
                ((0.99 - decimalFraction) / 0.27).coerceIn(0.06, 1.0)
            } else {
                1.0
            }
            decimalFraction = (decimalFraction + deltaPct * taper).coerceIn(0.01, 0.99)
        }
    }

    private fun applyDecimalBatteryToAllViews() {
        val snapshot = synchronized(batteryMeterRefs) {
            batteryMeterRefs.mapNotNull { it.get() }
        }
        for (bmv in snapshot) {
            if (bmv.isAttachedToWindow) {
                applyDecimalBatteryToView(bmv)
            }
        }
    }

    private fun applyDecimalBatteryToView(bmv: View) {
        if (!needsDecimalBattery()) return
        val percentView = runCatching { batteryPercentViewField?.get(bmv) as? TextView }.getOrNull() ?: return
        if (percentView.visibility != View.VISIBLE) return

        if (lastBatteryLevel !in 1..100) {
            queryBatterySnapshotOnce()
        }
        val viewLevel = runCatching { batteryLevelField?.getInt(bmv) }.getOrNull()
        val level = when {
            lastBatteryLevel in 1..100 -> lastBatteryLevel
            viewLevel != null && viewLevel in 1..100 -> viewLevel
            else -> return
        }

        val text: CharSequence = if (level >= 100) {
            "100%"
        } else {
            val fracInt = floor(decimalFraction * 100.0).toInt().coerceIn(0, 99)
            val intStr = level.toString()
            val decStr = String.format(Locale.US, ".%02d%%", fracInt)
            SpannableStringBuilder(intStr).apply {
                append(decStr)
                setSpan(
                    RelativeSizeSpan(0.76f),
                    intStr.length,
                    length,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE,
                )
            }
        }

        inDecimalBatteryApply = true
        try {
            if (percentView.fontFeatureSettings != "tnum") {
                percentView.fontFeatureSettings = "tnum"
            }
            if (!TextUtils.equals(percentView.text, text)) {
                percentView.text = text
            }
        } finally {
            inDecimalBatteryApply = false
        }
    }

    private fun restoreNativeBatteryPercentAllViews() {
        val snapshot = synchronized(batteryMeterRefs) {
            batteryMeterRefs.mapNotNull { it.get() }
        }
        inDecimalBatteryApply = true
        try {
            for (bmv in snapshot) {
                val percentView = runCatching { batteryPercentViewField?.get(bmv) as? TextView }.getOrNull()
                if (percentView != null && percentView.fontFeatureSettings == "tnum") {
                    percentView.fontFeatureSettings = null
                }
                runCatching { batterySetPercentMethod?.invoke(bmv) }
            }
        } finally {
            inDecimalBatteryApply = false
        }
    }

    private fun recomputeBatteryText(ctx: Context?, forceSample: Boolean = false) {
        val nowMs = SystemClock.elapsedRealtime()

        // 1. Battery temperature (independent `tempRefreshMs` interval)
        if (showBatteryTemp && (forceSample || isMetricDue(lastTempSampleMs, tempRefreshMs.toLong(), nowMs))) {
            lastTempSampleMs = nowMs
            cachedTempStr = if (lastTempTenths > 0) {
                String.format(Locale.US, "%.1f°C", lastTempTenths / 10f)
            } else {
                ""
            }
        }

        // 2. Battery charge/discharge power (independent `batteryRefreshMs` interval)
        if (showBatteryPower && (forceSample || isMetricDue(lastPowerSampleMs, batteryRefreshMs.toLong(), nowMs))) {
            lastPowerSampleMs = nowMs
            val isCharging = lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING
            val isFull = lastBatteryStatus == BatteryManager.BATTERY_STATUS_FULL
            val isPlugged = lastBatteryPlugged != 0
            var powerStr = ""
            if (ctx != null) {
                runCatching {
                    val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                    val rawCurr = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
                    val hasCurr = rawCurr != 0 && rawCurr != Int.MIN_VALUE
                    val absMa = if (hasCurr) abs(rawCurr.toLong()) / 1_000.0 else 0.0
                    // Auto-calibrate kernel current sign polarity ONLY when genuinely unplugged and
                    // discharging (physically unambiguous). Never calibrate from plugged+CHARGING
                    // because hardware bypass charge (disable_charge=1) reports status=CHARGING
                    // while discharging hundreds of mA under load, which would poison polarity.
                    // Default follows AOSP Health HAL spec: positive = charging, negative = discharging.
                    if (hasCurr && !isPlugged && lastBatteryStatus == BatteryManager.BATTERY_STATUS_DISCHARGING && absMa >= 50.0) {
                        chargingSignPositive = rawCurr < 0
                    }
                    val posMeansCharging = chargingSignPositive ?: true
                    val isReceivingCharge = when {
                        !isPlugged -> false
                        lastBatteryStatus == BatteryManager.BATTERY_STATUS_DISCHARGING ||
                            lastBatteryStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
                        hasCurr -> if (posMeansCharging) rawCurr > 0 else rawCurr < 0
                        else -> isCharging
                    }
                    val ma = parseCurrentNowMa(rawCurr, isReceivingCharge)
                    if (ma > 0.5) {
                        val maInt = ma.roundToInt()
                        val (effectiveVoltageMv, _) = VivoBatteryPowerHelper.resolveEffectiveVoltage(
                            context = ctx,
                            rawIntentVoltageMv = lastVoltageMv,
                            batteryLevelPct = lastBatteryLevel,
                        )
                        val volts = when {
                            effectiveVoltageMv > 1000 -> effectiveVoltageMv / 1000.0
                            effectiveVoltageMv > 0 -> effectiveVoltageMv.toDouble()
                            else -> 4.0
                        }
                        val watts = (ma / 1000.0) * volts
                        val stoppedTrickle = isFull && isPlugged && ma < 5.0
                        if (!stoppedTrickle) {
                            if (batteryUnit == HookPreferences.SB_BATTERY_UNIT_MA) {
                                if (maInt in 1..30_000) {
                                    powerStr = if (isReceivingCharge) "⚡${maInt}mA" else "-${maInt}mA"
                                }
                            } else {
                                if (watts in 0.05..250.0) {
                                    val wFormatted = if (watts >= 10.0) {
                                        "${watts.roundToInt()}W"
                                    } else {
                                        String.format(Locale.US, "%.1fW", watts)
                                    }
                                    powerStr = if (isReceivingCharge) "⚡$wFormatted" else "-$wFormatted"
                                }
                            }
                        }
                    }
                }
            }
            cachedPowerStr = powerStr
        }

        // 3. CPU %, CPU GHz, GPU % (each governed by its own independent refresh interval, sampled off-main-thread!)
        val sampleCpuPct = showCpuUsage && (forceSample || isMetricDue(lastCpuPctSampleMs, cpuRefreshMs.toLong(), nowMs))
        val sampleCpuFreq = showCpuFreq && (forceSample || isMetricDue(lastCpuFreqSampleMs, cpuFreqRefreshMs.toLong(), nowMs))
        val sampleGpuPct = showGpuUsage && (forceSample || isMetricDue(lastGpuSampleMs, gpuRefreshMs.toLong(), nowMs))
        if (sampleCpuPct) lastCpuPctSampleMs = nowMs
        if (sampleCpuFreq) lastCpuFreqSampleMs = nowMs
        if (sampleGpuPct) lastGpuSampleMs = nowMs
        if (sampleCpuPct || sampleCpuFreq || sampleGpuPct) {
            scheduleCpuGpuSampleAsync(
                sampleCpuPct = sampleCpuPct,
                sampleCpuFreq = sampleCpuFreq,
                sampleGpuPct = sampleGpuPct,
            )
        }

        assembleBatteryTelemetryText(ctx)
    }

    /**
     * Pure in-memory formatter: combines cached Temp / Power / CPU % / CPU GHz / GPU % with live FPS
     * WITHOUT re-querying BatteryManager or sysfs — so each metric strictly honors its own refresh interval!
     */
    private fun assembleBatteryTelemetryText(ctx: Context?) {
        val parts = ArrayList<String>(6)
        if (showBatteryTemp && cachedTempStr.isNotEmpty()) {
            parts.add(cachedTempStr)
        }
        if (showBatteryPower && cachedPowerStr.isNotEmpty()) {
            parts.add(cachedPowerStr)
        }
        if (showCpuUsage && cachedCpuPct >= 0) {
            parts.add("CPU${cachedCpuPct}%")
        }
        if (showCpuFreq && cachedCpuGhz > 0.05f) {
            parts.add(String.format(Locale.US, "%.2fGHz", cachedCpuGhz))
        }
        if (showGpuUsage && cachedGpuPct >= 0) {
            parts.add("GPU${cachedGpuPct}%")
        }
        if (showCurrentFps) {
            val fpsVal = readLiveFps(ctx)
            if (fpsVal >= 0) {
                parts.add("${fpsVal}FPS")
            }
        }
        latestBatteryText = parts.joinToString(" ")
    }

    private fun ensureWorkerHandlerLocked(): Handler {
        val existing = fpsWorkerHandler
        if (existing != null && fpsWorkerThread?.isAlive == true) return existing
        val t = HandlerThread("OriginHooks-StatusBarTelemetry").apply { start() }
        fpsWorkerThread = t
        val h = Handler(t.looper)
        fpsWorkerHandler = h
        return h
    }

    private fun scheduleCpuGpuSampleAsync(
        sampleCpuPct: Boolean,
        sampleCpuFreq: Boolean,
        sampleGpuPct: Boolean,
    ) {
        if (tornDown || !isScreenInteractive || !needsBatteryData()) return
        val handler = synchronized(fpsWorkerLock) { ensureWorkerHandlerLocked() }
        handler.post {
            if (tornDown || !isScreenInteractive || !needsBatteryData()) return@post
            var changed = false
            if (sampleCpuPct) {
                val newCpu = readStatusBarCpuPercent()
                if (newCpu != cachedCpuPct) changed = true
                cachedCpuPct = newCpu
            }
            if (sampleCpuFreq) {
                val newGhz = readStatusBarCpuGhz()
                if (kotlin.math.abs(newGhz - cachedCpuGhz) >= 0.005f) changed = true
                cachedCpuGhz = newGhz
            }
            if (sampleGpuPct) {
                val newGpu = readStatusBarGpuPercent()
                if (newGpu != cachedGpuPct) changed = true
                cachedGpuPct = newGpu
            }
            if (changed) {
                mainHandler.post {
                    if (tornDown || !isScreenInteractive || !needsBatteryData()) return@post
                    val prevText = latestBatteryText
                    assembleBatteryTelemetryText(appContext)
                    if (latestBatteryText != prevText) {
                        phoneStatusBarRef?.get()?.let { updateAllSubLineOverlays(it) }
                        keyguardStatusBarRef?.get()?.let { updateLockscreenLeftOverlay(it) }
                    }
                }
            }
        }
    }

    private fun readStatusBarCpuGhz(): Float {
        val coreCount = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
        var maxCurKhz = 0
        for (i in 0 until coreCount) {
            val cur = readSysfsFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            if (cur > maxCurKhz) maxCurKhz = cur
        }
        return if (maxCurKhz > 0) maxCurKhz / 1_000_000f else -1f
    }

    private fun readStatusBarCpuPercent(): Int {
        // 1. Primary: real /proc/stat delta CPU usage
        val statPct = readProcStatCpuPercent()
        if (statPct >= 0) return statPct

        // 2. Fallback (first tick before delta exists, or SELinux-restricted /proc/stat):
        //    weighted ratio of per-core scaling_cur_freq / cpuinfo_max_freq
        val coreCount = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
        if (cachedCpuMaxFreqs == null || cachedCpuMaxFreqs!!.size != coreCount) {
            cachedCpuMaxFreqs = IntArray(coreCount) { i ->
                readSysfsFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                    .takeIf { it > 0 }
                    ?: readSysfsFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_max_freq")
            }
        }
        val maxArr = cachedCpuMaxFreqs!!
        var curSum = 0L
        var maxSum = 0L
        for (i in 0 until coreCount) {
            val cur = readSysfsFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            if (cur > 0) {
                val mx = maxArr[i].coerceAtLeast(cur)
                curSum += cur
                maxSum += mx
            }
        }
        return if (maxSum > 0L) ((curSum * 100f) / maxSum).roundToInt().coerceIn(0, 100) else 0
    }

    private fun readProcStatCpuPercent(): Int {
        val line = readSysfsFirstLine("/proc/stat") ?: return -1
        if (!line.startsWith("cpu ")) return -1
        val parts = line.substring(4).trim().split(Regex("\\s+"))
        if (parts.size < 7) return -1
        val idle = parts[3].toLongOrNull() ?: return -1
        var total = 0L
        for (i in 0..6) {
            total += parts[i].toLongOrNull() ?: return -1
        }
        val prevT = prevCpuTotal
        val prevI = prevCpuIdle
        prevCpuTotal = total
        prevCpuIdle = idle
        if (prevT <= 0L || total <= prevT) return -1
        val dTotal = (total - prevT).toFloat()
        val dIdle = (idle - prevI).coerceAtLeast(0L).toFloat()
        return (((dTotal - dIdle) / dTotal) * 100f).roundToInt().coerceIn(0, 100)
    }

    private fun readStatusBarGpuPercent(): Int {
        // 1. Qualcomm Adreno (kgsl-3d0)
        val qcomBusy = readSysfsFirstLine("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
        if (!qcomBusy.isNullOrEmpty()) {
            return qcomBusy.replace("%", "").trim().toFloatOrNull()?.roundToInt()?.coerceIn(0, 100) ?: 0
        }
        val qcomRatio = readSysfsFirstLine("/sys/class/kgsl/kgsl-3d0/gpubusy")
        if (!qcomRatio.isNullOrEmpty()) {
            val toks = qcomRatio.trim().split(Regex("\\s+"))
            val busy = toks.getOrNull(0)?.toLongOrNull() ?: 0L
            val total = toks.getOrNull(1)?.toLongOrNull() ?: 0L
            if (total > 0L) return ((busy * 100f) / total).roundToInt().coerceIn(0, 100)
            return 0
        }
        // 2. MediaTek Dimensity (GED / Mali)
        val mtkGed = readSysfsFirstLine("/sys/kernel/ged/hal/gpu_utilization")
        if (!mtkGed.isNullOrEmpty()) {
            val first = mtkGed.trim().split(' ').firstOrNull()?.toFloatOrNull()
            if (first != null) return first.roundToInt().coerceIn(0, 100)
        }
        val mtkMali = readSysfsFirstLine("/proc/mtk_mali/utilization")
            ?: readSysfsFirstLine("/proc/mtk_mali/gpu_utilization")
            ?: readSysfsFirstLine("/proc/mali/utilization")
        if (!mtkMali.isNullOrEmpty()) {
            val num = Regex("\\d+").find(mtkMali)?.value?.toIntOrNull()
            if (num != null) return num.coerceIn(0, 100)
        }
        return -1
    }

    private fun readSysfsFirstLine(path: String): String? = runCatching {
        val f = java.io.File(path)
        if (!f.canRead()) return@runCatching null
        BufferedReader(InputStreamReader(FileInputStream(f))).use { it.readLine()?.trim() }
    }.getOrNull()

    private fun readSysfsFirstLineInt(path: String): Int =
        readSysfsFirstLine(path)?.toIntOrNull() ?: 0

    private fun readLiveFps(ctx: Context?): Int {
        if (ctx != null && showCurrentFps && isScreenInteractive) {
            startFpsWorkerIfNeeded()
        }
        val nowMs = SystemClock.elapsedRealtime()
        val staleWindowMs = (fpsRefreshMs.toLong() * 3L).coerceAtLeast(3_000L)
        if (liveMeasuredFps >= 0 && (nowMs - liveMeasuredFpsMs) <= staleWindowMs) {
            return liveMeasuredFps
        }
        val hz = readDisplayRefreshHz(ctx)
        if (hz > 0) return hz
        return liveMeasuredFps
    }

    private val fpsWorkerRunnable: Runnable = object : Runnable {
        override fun run() {
            if (tornDown || !isScreenInteractive || !showCurrentFps || !needsBatteryData()) {
                fpsPollScheduled = false
                return
            }
            val ctx = appContext
            if (ctx != null) {
                val measured = sampleSurfaceFlingerFps(ctx)
                if (measured >= 0) {
                    val prev = liveMeasuredFps
                    liveMeasuredFps = measured
                    liveMeasuredFpsMs = SystemClock.elapsedRealtime()
                    if (measured != prev) {
                        mainHandler.post {
                            val c = appContext ?: return@post
                            if (!isScreenInteractive || !showCurrentFps || !needsBatteryData()) return@post
                            val prevText = latestBatteryText
                            assembleBatteryTelemetryText(c)
                            if (latestBatteryText != prevText) {
                                phoneStatusBarRef?.get()?.let { updateAllSubLineOverlays(it) }
                                keyguardStatusBarRef?.get()?.let { updateLockscreenLeftOverlay(it) }
                            }
                        }
                    }
                }
            }
            val delayMs = fpsRefreshMs.toLong().coerceIn(500L, 10_000L)
            synchronized(fpsWorkerLock) {
                if (isScreenInteractive && showCurrentFps && needsBatteryData()) {
                    fpsWorkerHandler?.postDelayed(this, delayMs)
                } else {
                    fpsPollScheduled = false
                }
            }
        }
    }

    private fun startFpsWorkerIfNeeded() {
        synchronized(fpsWorkerLock) {
            if (tornDown || !isScreenInteractive || !showCurrentFps || !needsBatteryData()) return
            val h = ensureWorkerHandlerLocked()
            if (fpsDumpExecutor == null) {
                fpsDumpExecutor = Executors.newSingleThreadExecutor()
            }
            if (!fpsPollScheduled) {
                fpsPollScheduled = true
                h.removeCallbacks(fpsWorkerRunnable)
                h.post(fpsWorkerRunnable)
            }
        }
    }

    private fun stopFpsWorker() {
        synchronized(fpsWorkerLock) {
            fpsPollScheduled = false
            fpsWorkerHandler?.removeCallbacks(fpsWorkerRunnable)
            cachedFpsLayer = ""
            cachedFpsPkg = ""
            lastFpsLayerScanMs = 0L
        }
    }

    /**
     * Measures exact real-time rendered FPS of the foreground app/game layer using SystemUI's
     * legitimate DUMP + ACCESS_SURFACE_FLINGER permissions via direct IBinder.dump (zero shell
     * subprocess spawn, ~1-2ms on background HandlerThread). Works identically on OriginOS 5 & 6.
     */
    private fun sampleSurfaceFlingerFps(ctx: Context): Int {
        val nowMs = SystemClock.elapsedRealtime()
        val topPkg = resolveTopForegroundPackage(ctx)
        if (cachedFpsLayer.isEmpty() ||
            cachedFpsPkg != topPkg ||
            (nowMs - lastFpsLayerScanMs) > 4_000L
        ) {
            val found = discoverForegroundSurfaceLayer(topPkg)
            if (found.isNotEmpty()) {
                cachedFpsLayer = found
                cachedFpsPkg = topPkg
                lastFpsLayerScanMs = nowMs
            } else {
                cachedFpsLayer = ""
                cachedFpsPkg = topPkg
                lastFpsLayerScanMs = nowMs
                return -1
            }
        }

        val latencyOut = dumpSurfaceFlinger(arrayOf("--latency", cachedFpsLayer))
        if (latencyOut.isBlank()) {
            cachedFpsLayer = ""
            return -1
        }

        val timestamps = ArrayList<Long>(128)
        for (line in latencyOut.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("--")) continue
            val parts = trimmed.split('\t')
            if (parts.size == 3) {
                val t0 = parts[0].toLongOrNull() ?: continue
                val t1 = parts[1].toLongOrNull() ?: continue
                if (t0 > 0L && t1 > 0L && t1 != Long.MAX_VALUE) {
                    timestamps.add(t1)
                }
            }
        }
        if (timestamps.isEmpty()) {
            // Layer has no presented frames yet; trigger re-scan next tick
            lastFpsLayerScanMs = 0L
            return 0
        }

        val nowNs = System.nanoTime()
        val latest = timestamps.last()
        // If foreground layer hasn't presented a single frame in >1.2s, real rendered FPS is 0
        if (nowNs - latest > 1_200_000_000L) {
            lastFpsLayerScanMs = 0L
            return 0
        }

        val cutoff = nowNs - 1_000_000_000L
        var count = 0
        var earliestInWindow = latest
        for (i in timestamps.lastIndex downTo 0) {
            val t = timestamps[i]
            if (t < cutoff) break
            count++
            earliestInWindow = t
        }
        if (count <= 1) return count

        val spanNs = (latest - earliestInWindow).coerceAtLeast(1L)
        val maxHz = readMaxPanelHz(ctx)
        // When ring buffer (127 frames) fills in <1s (e.g. 120/144 FPS), compute rate from exact span
        val fps = if (timestamps.size >= 115 || (earliestInWindow > nowNs - 900_000_000L && nowNs - latest < 120_000_000L && spanNs >= 150_000_000L)) {
            (((count - 1).toDouble() * 1_000_000_000.0) / spanNs.toDouble()).roundToInt()
        } else {
            count
        }
        return fps.coerceIn(0, maxHz)
    }

    private fun discoverForegroundSurfaceLayer(targetPkg: String): String {
        val listOut = dumpSurfaceFlinger(arrayOf("--list"))
        if (listOut.isBlank()) return ""

        val candidates = ArrayList<String>()
        for (rawLine in listOut.lineSequence()) {
            val line = rawLine.trim()
            if (line.isEmpty()) continue
            if (line.contains("StatusBar") ||
                line.contains("NavigationBar") ||
                line.contains("NotificationShade") ||
                line.contains("ScreenDecor") ||
                line.contains("InputMethod") ||
                line.contains("Wallpaper") ||
                line.contains("EdgeGameModeView") ||
                line.contains("OriginHooks")
            ) {
                continue
            }
            val cleaned = if (line.startsWith("RequestedLayerState")) {
                val start = line.indexOf('{')
                val end = line.indexOf(" parentId")
                if (start >= 0 && end > start) line.substring(start + 1, end).trim() else line
            } else {
                line
            }
            if (targetPkg.isNotEmpty()) {
                if (cleaned.contains(targetPkg)) {
                    candidates.add(cleaned)
                }
            } else if (cleaned.startsWith("SurfaceView[") || cleaned.contains("BLAST")) {
                candidates.add(cleaned)
            }
        }

        if (candidates.isEmpty()) return ""

        val prioritized = candidates.sortedByDescending { name ->
            when {
                name.contains("SurfaceView") && name.contains("BLAST") -> 4
                name.contains("SurfaceView") -> 3
                name.contains("BLAST") -> 2
                else -> 1
            }
        }

        var bestLayer = ""
        var bestLatest = 0L
        for (layer in prioritized.take(6)) {
            val out = dumpSurfaceFlinger(arrayOf("--latency", layer))
            if (out.isBlank()) continue
            var validCount = 0
            var latestTs = 0L
            for (l in out.lineSequence()) {
                val parts = l.trim().split('\t')
                if (parts.size == 3) {
                    val t1 = parts[1].toLongOrNull() ?: continue
                    if (t1 > 0L && t1 != Long.MAX_VALUE) {
                        validCount++
                        if (t1 > latestTs) latestTs = t1
                    }
                }
            }
            if (validCount >= 1 && latestTs > bestLatest) {
                bestLatest = latestTs
                bestLayer = layer
            }
        }
        return bestLayer.ifEmpty { prioritized.first() }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun dumpSurfaceFlinger(args: Array<String>): String {
        val sf = sfBinderCache ?: runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getDeclaredMethod("getService", String::class.java)
            (getService.invoke(null, "SurfaceFlinger") as? IBinder)?.also { sfBinderCache = it }
        }.getOrNull() ?: return ""

        val exec = fpsDumpExecutor ?: return ""
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return ""
        val readPfd = pipe[0]
        val writePfd = pipe[1]

        return try {
            val future = exec.submit {
                try {
                    sf.dump(writePfd.fileDescriptor, args)
                } catch (_: Throwable) {
                } finally {
                    runCatching { writePfd.close() }
                }
            }
            val sb = StringBuilder(4096)
            BufferedReader(InputStreamReader(FileInputStream(readPfd.fileDescriptor))).use { br ->
                var line: String?
                while (br.readLine().also { line = it } != null) {
                    sb.append(line).append('\n')
                    if (sb.length > 262_144) break
                }
            }
            runCatching { future.get() }
            sb.toString()
        } catch (_: Throwable) {
            ""
        } finally {
            runCatching { readPfd.close() }
            runCatching { writePfd.close() }
        }
    }

    @Suppress("DEPRECATION")
    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun resolveTopForegroundPackage(ctx: Context): String {
        val tasksFromAtm = runCatching {
            val atmCls = Class.forName("android.app.ActivityTaskManager")
            val atm = atmCls.getDeclaredMethod("getInstance").invoke(null) ?: return@runCatching null
            val m = atmCls.getDeclaredMethod("getTasks", Int::class.javaPrimitiveType)
            m.invoke(atm, 3) as? List<*>
        }.getOrNull()

        val tasks = tasksFromAtm ?: runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            am?.getRunningTasks(3)
        }.getOrNull() ?: return ""

        for (item in tasks) {
            val info = item as? ActivityManager.RunningTaskInfo ?: continue
            val pkg = info.topActivity?.packageName
            if (!pkg.isNullOrEmpty() && pkg != "com.android.systemui") {
                return pkg
            }
        }
        return ""
    }

    @SuppressLint("PrivateApi")
    private fun readDisplayRefreshHz(ctx: Context?): Int {
        val rmsHz = runCatching {
            val cls = Class.forName("com.vivo.rms.common.RefreshRateRequester")
            val m = cls.getDeclaredMethod("getRefreshRate")
            (m.invoke(null) as? Float)?.roundToInt() ?: 0
        }.getOrDefault(0)
        if (rmsHz > 0) return rmsHz
        if (ctx != null) {
            val dmHz = runCatching {
                val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate?.roundToInt() ?: 0
            }.getOrDefault(0)
            if (dmHz > 0) return dmHz
        }
        return 0
    }

    private fun readMaxPanelHz(ctx: Context?): Int {
        if (ctx != null) {
            val maxSupported = runCatching {
                val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
                dm?.getDisplay(Display.DEFAULT_DISPLAY)?.supportedModes
                    ?.maxOfOrNull { it.refreshRate.roundToInt() } ?: 0
            }.getOrDefault(0)
            if (maxSupported >= 60) return maxSupported
        }
        return 144
    }

    private fun refreshStatusBarHeightLive() {
        runCatching {
            val ctrl = windowControllerRef?.get()
            val refresh = refreshHeightMethod
            if (ctrl != null && refresh != null) {
                // Force dirty so refreshStatusBarHeight() ALWAYS runs apply() even if only landscape height changed
                runCatching { wcBarHeightField?.setInt(ctrl, -1) }
                refresh.invoke(ctrl)
                // Also force WindowManager.updateViewLayout when paramsForRotation[] changed in place
                runCatching {
                    val isAttached = wcIsAttachedField?.getBoolean(ctrl) ?: true
                    val lp = wcLpField?.get(ctrl) as? WindowManager.LayoutParams
                    val lpChanged = wcLpChangedField?.get(ctrl) as? WindowManager.LayoutParams
                    val wm = wcWindowManagerField?.get(ctrl) as? WindowManager
                    val winView = wcStatusBarWindowViewField?.get(ctrl) as? View
                    if (isAttached && lp != null && wm != null && winView != null) {
                        if (lpChanged != null) {
                            lp.copyFrom(lpChanged)
                        }
                        wm.updateViewLayout(winView, lp)
                    }
                }
            }
        }
        runCatching {
            val psbv = phoneStatusBarRef?.get()
            if (psbv != null) {
                psbvUpdateHeightMethod?.invoke(psbv)
                runCatching { psbvUpdateWindowHeightMethod?.invoke(psbv) }
                psbv.requestLayout()
            }
        }
    }

    private fun refreshAllUiLive() {
        val clock = topClockRef?.get()
        if (clock != null) {
            runCatching {
                applyClockScale(clock)
                                applyClockCustomTypeface(clock)
                if (enabled && showSeconds) {
                    clockShowSecondsField?.setBoolean(clock, true)
                    secondsForcedByUs = true
                    clockUpdateSecondsMethod?.invoke(clock)
                } else if (secondsForcedByUs) {
                    clockShowSecondsField?.setBoolean(clock, false)
                    secondsForcedByUs = false
                    clockUpdateSecondsMethod?.invoke(clock)
                }
                val direct = clockUpdateDirectlyMethod
                if (direct != null) {
                    direct.invoke(clock)
                } else {
                    clockUpdateMethod?.invoke(clock)
                }
                applyClockRgbWave(clock)
            }
        }
        phoneStatusBarRef?.get()?.let { psbv ->
            updateAllSubLineOverlays(psbv)
        }
        keyguardStatusBarRef?.get()?.let { ksbv ->
            updateLockscreenLeftOverlay(ksbv)
            marqueeOverlay.onKeyguardStatusBarVisible(ksbv.visibility == View.VISIBLE)
        }
        marqueeOverlay.attachOrUpdate(appContext)
        marqueeOverlay.onStatusBarLayoutChanged()
        if (needsDecimalBattery()) {
            applyDecimalBatteryToAllViews()
        } else {
            restoreNativeBatteryPercentAllViews()
        }
    }

    private fun dpToPx(ctx: Context, dp: Int): Int =
        (dp * ctx.resources.displayMetrics.density).roundToInt()

    private fun findField(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    companion object {
        private const val TAG = "OriginHooks/CustomStatusBar"
        private const val TAG_LEFT_SUB_VIEW = "originhooks_sb_left_sub"
        private const val TAG_RIGHT_SUB_VIEW = "originhooks_sb_right_sub"
        private const val TAG_LOCK_LEFT_VIEW = "originhooks_sb_lock_left"
        private const val TAG_KEY_PIVOT_LISTENER = 0x5A1B2C3D
        private const val TAG_KEY_NATIVE_CLOCK_SIZE = 0x5A1B2C3E
        private const val TAG_KEY_CLOCK_SIZE_GUARD = 0x5A1B2C3F
        private val RAINBOW_WAVE_COLORS = intArrayOf(
            0xFFFF3366.toInt(),
            0xFFFF9922.toInt(),
            0xFFFFEE33.toInt(),
            0xFF33EE66.toInt(),
            0xFF22DDFF.toInt(),
            0xFF5577FF.toInt(),
            0xFFCC44FF.toInt(),
        )
    }
}
