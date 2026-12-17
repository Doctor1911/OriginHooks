package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Shader
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.CharacterStyle
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.util.VietnameseLunarCalendar
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Calendar
import java.util.Locale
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
    private val module: XposedModule,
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
    @Volatile private var batteryRefreshSec: Int = 3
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
    private var rgbAccumPhase: Float = 0f
    private var rgbLastFrameMs: Long = 0L
    private var rgbFrameCallbackScheduled: Boolean = false
    private var rightWaveCachedText: String = ""
    private var rightWaveSpans: Array<MutableRgbSpan> = emptyArray()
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
    @Volatile private var lastClockTintColor: Int = Color.WHITE
    private val inClockScaleApply = ThreadLocal<Boolean>()

    private data class WaveShaderCache(
        val shader: LinearGradient,
        val matrix: Matrix,
        val waveWidth: Float,
        val colorsHash: Int,
    )
    private val waveShaderCaches = HashMap<String, WaveShaderCache>(4)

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
    @Volatile private var batteryCurrentIsMicroAmp: Boolean = false
    @Volatile private var rightPlainText: String = ""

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
            if (!batteryReceiverRegistered || !isScreenInteractive || !needsBatteryData()) return
            val ctx = appContext ?: return
            val prev = latestBatteryText
            queryBatterySnapshotOnce()
            if (latestBatteryText == prev) {
                recomputeBatteryText(ctx)
            }
            if (latestBatteryText != prev) {
                phoneStatusBarRef?.get()?.let { updateAllSubLineOverlays(it) }
                keyguardStatusBarRef?.get()?.let { updateLockscreenLeftOverlay(it) }
            }
            mainHandler.postDelayed(this, batteryRefreshSec * 1000L)
        }
    }

    private val rgbFrameCallback: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            rgbFrameCallbackScheduled = false
            if (!batteryReceiverRegistered || !isScreenInteractive || !needsRgbTicker()) {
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
                // Smooth 60 FPS VSYNC-locked cadence (~16ms) — butter-smooth on 60/90/120/144Hz
                // OriginOS 5 & 6 displays while avoiding wasted 120Hz GPU redraws.
                if (deltaMs >= 15L) {
                    val dtSec = (deltaMs.coerceIn(1L, 120L)) / 1000f
                    val cycleSec = rgbCycleDurationSec(rgbSpeed)
                    rgbAccumPhase = (rgbAccumPhase + dtSec / cycleSec) % 1f
                    rgbLastFrameMs = nowMs
                    applyRgbColorsNow()
                }
            }
            if (batteryReceiverRegistered && isScreenInteractive && needsRgbTicker()) {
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
            if (!batteryReceiverRegistered || !isScreenInteractive || !needsDecimalBattery()) return
            stepDecimalBatteryFraction(appContext)
            applyDecimalBatteryToAllViews()
            mainHandler.postDelayed(this, decimalBatteryIntervalMs())
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    mainHandler.removeCallbacks(batteryPollRunnable)
                    stopRgbTicker()
                    mainHandler.removeCallbacks(decimalBatteryRunnable)
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    val ctx = context ?: appContext
                    if (ctx != null && needsBatteryData()) {
                        recomputeBatteryText(ctx)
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
        reloadConfig()
        hookSystemBarUtils(classLoader)
        hookStatusBarWindowController(classLoader)
        hookPhoneStatusBarView(classLoader)
        hookKeyguardStatusBarView(classLoader)
        hookClock(classLoader)
        hookBatteryMeterView(classLoader)
        hookSoftVrr(classLoader)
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
            key == HookPreferences.KEY_SB_LOCK_LEFT_OFFSET_X_DP
        ) {
            reloadConfig()
        if (key == HookPreferences.KEY_SB_BATTERY_UNIT) {
            appContext?.let { recomputeBatteryText(it) }
        }
        mainHandler.post {
            syncBatteryReceiverState()
            refreshStatusBarHeightLive()
            refreshAllUiLive()
        }
        }
    }

    private fun reloadConfig() {
        val prefs = prefsProvider()
        if (prefs == null) {
            enabled = false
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
        batteryRefreshSec = runCatching {
            prefs.getInt(HookPreferences.KEY_SB_BATTERY_REFRESH_SEC, 3)
        }.getOrDefault(3).coerceIn(1, 30)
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
                                psbv.post { updateAllSubLineOverlays(psbv) }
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
                            phoneStatusBarRef?.get()?.let { psbv ->
                                updateAllSubLineOverlays(psbv)
                            }
                            return@intercept chain.proceed()
                        }

                        applyClockScale(clock)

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
                        baseTime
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
        if (!TextUtils.equals(subView.text, leftText)) {
            subView.text = leftText
        }
        leftSubViewRef = WeakReference(subView)
        applyWaveOrSolidColor(
            tv = subView,
            rgbMode = leftRgbMode,
            rgbColors = leftRgbColors,
            staticColor = leftColorInt,
            fallbackAuto = leftFallback,
            cacheKey = "left",
            sharedWaveWidth = computeLeftWaveWidth(ctx),
            xPhaseOffsetPx = -leftOffsetXPx,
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
        if (subView.text?.toString() != rightText) {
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
        val ctx = psbv.context
        val subTint = withSubAlpha(tint)
        findStartSideContainer(psbv)?.findViewWithTag<TextView>(TAG_LEFT_SUB_VIEW)?.let { tv ->
            applyWaveOrSolidColor(
                tv = tv,
                rgbMode = leftRgbMode,
                rgbColors = leftRgbColors,
                staticColor = leftColorInt,
                fallbackAuto = subTint,
                cacheKey = "left",
                sharedWaveWidth = computeLeftWaveWidth(ctx),
                xPhaseOffsetPx = -dpToPx(ctx, leftOffsetXDp).toFloat(),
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

    private fun applyClockRgbWave(clock: TextView) {
        val active = enabled && rgbClock
        if (!active) {
            if (clock.paint.shader != null) {
                clock.paint.shader = null
                clock.invalidate()
            }
            return
        }
        val effectiveClockRgbMode = if (leftRgbMode != HookPreferences.SB_RGB_OFF) {
            leftRgbMode
        } else {
            HookPreferences.SB_RGB_AUTO
        }
        applyWaveOrSolidColor(
            tv = clock,
            rgbMode = effectiveClockRgbMode,
            rgbColors = leftRgbColors,
            staticColor = null,
            fallbackAuto = lastClockTintColor,
            cacheKey = "clock",
            sharedWaveWidth = computeLeftWaveWidth(clock.context),
            xPhaseOffsetPx = 0f,
        )
    }

    private fun computeLeftWaveWidth(ctx: Context): Float {
        val clockW = topClockRef?.get()?.width?.toFloat() ?: 0f
        return max(clockW * 2.0f, dpToPx(ctx, 145).toFloat())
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
                val ctx = leftTv.context
                applyWaveOrSolidColor(
                    tv = leftTv,
                    rgbMode = leftRgbMode,
                    rgbColors = leftRgbColors,
                    staticColor = leftColorInt,
                    fallbackAuto = subTint,
                    cacheKey = "left",
                    sharedWaveWidth = computeLeftWaveWidth(ctx),
                    xPhaseOffsetPx = -dpToPx(ctx, leftOffsetXDp).toFloat(),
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
                val ctx = lockTv.context
                applyWaveOrSolidColor(
                    tv = lockTv,
                    rgbMode = lockLeftRgbMode,
                    rgbColors = lockLeftRgbColors,
                    staticColor = lockLeftColorInt,
                    fallbackAuto = lastClockTintColor,
                    cacheKey = "lock",
                    sharedWaveWidth = max(lockTv.width.toFloat() * 1.9f, dpToPx(ctx, 150).toFloat()),
                    xPhaseOffsetPx = 0f,
                )
            }
        }
    }

    private fun applyWaveOrSolidColor(
        tv: TextView,
        rgbMode: String,
        rgbColors: IntArray,
        staticColor: Int?,
        fallbackAuto: Int,
        cacheKey: String,
        sharedWaveWidth: Float,
        xPhaseOffsetPx: Float,
    ) {
        val isWaveActive = enabled && (
            rgbMode == HookPreferences.SB_RGB_AUTO ||
                (rgbMode == HookPreferences.SB_RGB_CUSTOM && rgbColors.size >= 2)
            )
        if (!isWaveActive) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && cacheKey != "lock") {
                runCatching { tv.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) }
            }
            if (tv.paint.shader != null) {
                tv.paint.shader = null
            }
            val solid = staticColor ?: fallbackAuto
            if (tv.currentTextColor != solid) {
                tv.setTextColor(solid)
            }
            tv.invalidate()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM && cacheKey != "lock") {
            if (tv.requestedFrameRate != 60f) {
                runCatching { tv.setRequestedFrameRate(60f) }
            }
        }
        if (!lastSoftVrrLiftedForRgb && isScreenInteractive) {
            syncStatusBarSoftVrrForRgb(true)
        }

        val waveColors = if (rgbMode == HookPreferences.SB_RGB_AUTO) {
            RAINBOW_WAVE_COLORS
        } else {
            IntArray(rgbColors.size + 1) { idx ->
                if (idx == rgbColors.size) rgbColors[0] else rgbColors[idx]
            }
        }
        val waveWidth = max(sharedWaveWidth, 120f)
        val shiftPx = rgbAccumPhase * waveWidth + xPhaseOffsetPx

        // Create a fresh shifted LinearGradient per VSYNC frame instead of mutating a cached
        // shader's localMatrix. On Android 15 (OriginOS 5) HWUI/Skia, mutating localMatrix on
        // the same LinearGradient reference can be skipped by TextView display-list caching when
        // seconds are hidden — causing visible stutter/jumps. A shifted LinearGradient forces
        // HWUI to upload the new gradient coordinates smoothly on every 60fps frame.
        val shader = LinearGradient(
            shiftPx,
            0f,
            shiftPx + waveWidth,
            0f,
            waveColors,
            null,
            Shader.TileMode.REPEAT,
        )
        if (cacheKey != "clock" && tv.currentTextColor != Color.WHITE) {
            tv.setTextColor(Color.WHITE)
        }
        tv.paint.shader = shader
        tv.postInvalidateOnAnimation()
    }

    private class MutableRgbSpan(var color: Int) : CharacterStyle() {
        override fun updateDrawState(tp: TextPaint) {
            tp.color = color
        }
    }

    /**
     * Zero-allocation per-character MutableRgbSpan wave for right-side sub-line.
     * Immune to OriginOS 6 status_bar_end_side_container LinearGradient shader clamping quirks
     * and avoids setText()/requestLayout() churn so 60 FPS VSYNC stays silky-smooth on OS 5 & 6.
     */
    private fun applyRightWaveOrSolidColor(
        tv: TextView,
        plainText: String,
        fallbackAuto: Int,
    ) {
        if (tv.paint.shader != null) {
            tv.paint.shader = null
        }
        val isWaveActive = enabled && (
            rightRgbMode == HookPreferences.SB_RGB_AUTO ||
                (rightRgbMode == HookPreferences.SB_RGB_CUSTOM && rightRgbColors.size >= 2)
            )
        if (!isWaveActive || plainText.isEmpty()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
                runCatching { tv.setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT) }
            }
            rightWaveCachedText = ""
            rightWaveSpans = emptyArray()
            if (tv.text is Spannable && plainText.isNotEmpty()) {
                tv.text = plainText
            }
            val solid = rightColorInt ?: fallbackAuto
            if (tv.currentTextColor != solid) {
                tv.setTextColor(solid)
            }
            tv.invalidate()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            if (tv.requestedFrameRate != 60f) {
                runCatching { tv.setRequestedFrameRate(60f) }
            }
        }
        if (!lastSoftVrrLiftedForRgb && isScreenInteractive) {
            syncStatusBarSoftVrrForRgb(true)
        }

        val waveColors = if (rightRgbMode == HookPreferences.SB_RGB_AUTO) {
            RAINBOW_WAVE_COLORS
        } else {
            IntArray(rightRgbColors.size + 1) { idx ->
                if (idx == rightRgbColors.size) rightRgbColors[0] else rightRgbColors[idx]
            }
        }
        val timePhase = rgbAccumPhase
        val spanChars = max(plainText.length.toFloat(), 10f)
        val needRebuildSpans = rightWaveCachedText != plainText ||
            rightWaveSpans.size != plainText.length ||
            tv.text !is Spannable ||
            tv.text.length != plainText.length

        if (needRebuildSpans) {
            val ssb = SpannableStringBuilder(plainText)
            val spans = Array(plainText.length) { i ->
                val u = (i.toFloat() / spanChars) * 0.55f - timePhase + 0.30f
                val norm = ((u % 1f) + 1f) % 1f
                MutableRgbSpan(sampleWaveColor(waveColors, norm)).also { sp ->
                    ssb.setSpan(sp, i, i + 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            rightWaveCachedText = plainText
            rightWaveSpans = spans
            tv.setText(ssb, TextView.BufferType.SPANNABLE)
        } else {
            val spans = rightWaveSpans
            for (i in spans.indices) {
                val u = (i.toFloat() / spanChars) * 0.55f - timePhase + 0.30f
                val norm = ((u % 1f) + 1f) % 1f
                spans[i].color = sampleWaveColor(waveColors, norm)
            }
            tv.postInvalidateOnAnimation()
        }
    }

    private fun sampleWaveColor(colors: IntArray, normPos: Float): Int {
        if (colors.size <= 1) return colors.firstOrNull() ?: Color.WHITE
        val segments = colors.size - 1
        val scaled = normPos.coerceIn(0f, 1f) * segments
        val idx = scaled.toInt().coerceIn(0, segments - 1)
        val frac = scaled - idx
        val c0 = colors[idx]
        val c1 = colors[idx + 1]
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

    private fun createWeightTypeface(weight: Int): Typeface =
        runCatching {
            Typeface.create(Typeface.DEFAULT, weight.coerceIn(200, 900), false)
        }.getOrElse {
            Typeface.create("sans-serif-medium", if (weight >= 650) Typeface.BOLD else Typeface.NORMAL)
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
        if (!TextUtils.equals(lockView.text, lockText)) {
            lockView.text = lockText
        }
        lockLeftSubViewRef = WeakReference(lockView)
        applyWaveOrSolidColor(
            tv = lockView,
            rgbMode = lockLeftRgbMode,
            rgbColors = lockLeftRgbColors,
            staticColor = lockLeftColorInt,
            fallbackAuto = lockFallback,
            cacheKey = "lock",
            sharedWaveWidth = max(lockView.width.toFloat() * 1.9f, dpToPx(ctx, 150).toFloat()),
            xPhaseOffsetPx = 0f,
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

    private fun scheduleBatteryPoll() {
        mainHandler.removeCallbacks(batteryPollRunnable)
        if (batteryReceiverRegistered && isScreenInteractive && needsBatteryData()) {
            mainHandler.postDelayed(batteryPollRunnable, batteryRefreshSec * 1000L)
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
        if (batteryReceiverRegistered && isScreenInteractive && needsRgbTicker()) {
            syncStatusBarSoftVrrForRgb(true)
            rgbFrameCallbackScheduled = true
            Choreographer.getInstance().postFrameCallback(rgbFrameCallback)
        } else {
            syncStatusBarSoftVrrForRgb(false)
        }
    }

    private fun syncBatteryReceiverState() {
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
                recomputeBatteryText(ctx)
                scheduleBatteryPoll()
            } else {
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

    private fun queryBatterySnapshotOnce() {
        val ctx = appContext ?: return
        runCatching {
            val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (sticky != null) updateBatterySnapshot(ctx, sticky)
        }
    }

    private fun updateBatterySnapshot(ctx: Context?, intent: Intent) {
        val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        val rawLevel = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val rawScale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        val nativeSocDecimal = intent.getIntExtra("soc_decimal", 0)
        val prevStatus = lastBatteryStatus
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
        recomputeBatteryText(ctx)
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
        // 1. Android 15+ (API 35+, OriginOS 5 & 6) ViewRootImpl Toolkit Frame Rate voting
        //    ONLY on StatusBarWindowView text views (NEVER on Keyguard/NotificationShadeWindowView).
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            val defaultRate = View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
            topClockRef?.get()?.let { tv ->
                val want = if (rgbActive && rgbClock) 60f else defaultRate
                runCatching { tv.setRequestedFrameRate(want) }
            }
            leftSubViewRef?.get()?.let { tv ->
                val want = if (rgbActive && leftRgbMode != HookPreferences.SB_RGB_OFF) 60f else defaultRate
                runCatching { tv.setRequestedFrameRate(want) }
            }
            rightSubViewRef?.get()?.let { tv ->
                val want = if (rgbActive && rightRgbMode != HookPreferences.SB_RGB_OFF) 60f else defaultRate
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
        val currAbs = abs(rawCurr)
        if (currAbs == 0 || rawCurr == Int.MIN_VALUE) return 0.0
        // Once the kernel reports >= 25,000, latch µA unit permanently so low idle / trickle
        // currents (e.g. 15,000 µA = 15 mA) are NEVER misread as 15,000 mA (1000x spike)!
        if (currAbs >= 25_000) {
            batteryCurrentIsMicroAmp = true
        }
        val ma = if (batteryCurrentIsMicroAmp) {
            currAbs / 1_000.0
        } else {
            // Unlatched: guard against bogus >8A discharge or >25A charge spikes
            val maxReasonable = if (isCharging) 25_000.0 else 8_000.0
            if (currAbs.toDouble() > maxReasonable) {
                batteryCurrentIsMicroAmp = true
                currAbs / 1_000.0
            } else {
                currAbs.toDouble()
            }
        }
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

    private fun recomputeBatteryText(ctx: Context?) {
        val tempStr = if (lastTempTenths > 0) {
            String.format(Locale.US, "%.1f°C", lastTempTenths / 10f)
        } else {
            ""
        }

        val isCharging = lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING
        val isFull = lastBatteryStatus == BatteryManager.BATTERY_STATUS_FULL
        val isPlugged = lastBatteryPlugged != 0
        // At 100% (BATTERY_STATUS_FULL) while still plugged in, the battery often continues
        // receiving trickle/saturation current. Keep showing positive (+ / ⚡) until current drops to ~0.
        val isReceivingCharge = isCharging || (isFull && isPlugged)
        var powerStr = ""
        if (ctx != null) {
            runCatching {
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                val rawCurr = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
                val ma = parseCurrentNowMa(rawCurr, isReceivingCharge)
                if (ma > 0.5) {
                    val maInt = ma.roundToInt()
                    val volts = when {
                        lastVoltageMv > 1000 -> lastVoltageMv / 1000.0
                        lastVoltageMv > 0 -> lastVoltageMv.toDouble()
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

        latestBatteryText = when {
            tempStr.isNotEmpty() && powerStr.isNotEmpty() -> "$tempStr $powerStr"
            powerStr.isNotEmpty() -> powerStr
            else -> tempStr
        }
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
        }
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
            0xFFFF3366.toInt(),
        )
    }
}
