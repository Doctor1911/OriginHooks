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
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.text.TextUtils
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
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
    @Volatile private var landscapeAdapt: Boolean = true
    @Volatile private var batteryUnit: String = HookPreferences.SB_BATTERY_UNIT_W
    @Volatile private var batteryRefreshSec: Int = 3
    @Volatile private var leftTextSp: Int = 9
    @Volatile private var rightTextSp: Int = 9
    @Volatile private var leftContent: String = HookPreferences.SB_CONTENT_SOLAR_LUNAR
    @Volatile private var rightContent: String = HookPreferences.SB_CONTENT_CUSTOM
    @Volatile private var leftCustomText: String = ""
    @Volatile private var rightCustomText: String = ""
    @Volatile private var leftColorInt: Int? = null
    @Volatile private var rightColorInt: Int? = null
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
    @Volatile private var clockUpdateSecondsMethod: Method? = null
    @Volatile private var clockUpdateDirectlyMethod: Method? = null
    @Volatile private var clockUpdateMethod: Method? = null
    @Volatile private var secondsForcedByUs: Boolean = false
    @Volatile private var lastClockTintColor: Int = Color.WHITE

    @Volatile private var topClockRef: WeakReference<TextView>? = null
    @Volatile private var phoneStatusBarRef: WeakReference<ViewGroup>? = null
    @Volatile private var keyguardStatusBarRef: WeakReference<ViewGroup>? = null
    @Volatile private var keyguardCarrierField: Field? = null
    @Volatile private var sbContentsField: Field? = null
    @Volatile private var psbvUpdateHeightMethod: Method? = null
    @Volatile private var windowControllerRef: WeakReference<Any>? = null
    @Volatile private var refreshHeightMethod: Method? = null

    @Volatile private var appContext: Context? = null
    @Volatile private var batteryReceiverRegistered: Boolean = false
    @Volatile private var latestBatteryText: String = ""
    @Volatile private var lastTempTenths: Int = -1
    @Volatile private var lastVoltageMv: Int = -1
    @Volatile private var lastBatteryStatus: Int = -1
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

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return
            when (action) {
                Intent.ACTION_SCREEN_OFF -> {
                    isScreenInteractive = false
                    mainHandler.removeCallbacks(batteryPollRunnable)
                }
                Intent.ACTION_SCREEN_ON -> {
                    isScreenInteractive = true
                    val ctx = context ?: appContext
                    if (ctx != null && needsBatteryData()) {
                        recomputeBatteryText(ctx)
                        mainHandler.post { refreshAllUiLive() }
                        scheduleBatteryPoll()
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    updateBatterySnapshot(context ?: appContext, intent)
                    mainHandler.post { refreshAllUiLive() }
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
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key == HookPreferences.KEY_SB_EXTRA_HEIGHT_DP ||
            key == HookPreferences.KEY_SB_SHOW_SECONDS ||
            key == HookPreferences.KEY_SB_LANDSCAPE_ADAPT ||
            key == HookPreferences.KEY_SB_BATTERY_UNIT ||
            key == HookPreferences.KEY_SB_BATTERY_REFRESH_SEC ||
            key == HookPreferences.KEY_SB_SUB_TEXT_SP ||
            key == HookPreferences.KEY_SB_LEFT_TEXT_SP ||
            key == HookPreferences.KEY_SB_RIGHT_TEXT_SP ||
            key == HookPreferences.KEY_SB_LEFT_CONTENT ||
            key == HookPreferences.KEY_SB_RIGHT_CONTENT ||
            key == HookPreferences.KEY_SB_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_LEFT_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_RIGHT_CUSTOM_TEXT ||
            key == HookPreferences.KEY_SB_LEFT_COLOR_HEX ||
            key == HookPreferences.KEY_SB_RIGHT_COLOR_HEX ||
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
        landscapeAdapt = runCatching {
            prefs.getBoolean(HookPreferences.KEY_SB_LANDSCAPE_ADAPT, true)
        }.getOrDefault(true)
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
        }.getOrDefault(9).coerceIn(7, 12)
        leftTextSp = runCatching {
            if (prefs.contains(HookPreferences.KEY_SB_LEFT_TEXT_SP)) {
                prefs.getInt(HookPreferences.KEY_SB_LEFT_TEXT_SP, legacySp)
            } else {
                legacySp
            }
        }.getOrDefault(legacySp).coerceIn(7, 12)
        rightTextSp = runCatching {
            if (prefs.contains(HookPreferences.KEY_SB_RIGHT_TEXT_SP)) {
                prefs.getInt(HookPreferences.KEY_SB_RIGHT_TEXT_SP, legacySp)
            } else {
                legacySp
            }
        }.getOrDefault(legacySp).coerceIn(7, 12)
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
        }.getOrDefault(13).coerceIn(9, 16)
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
                    method.parameterCount == 2 &&
                    method.parameterTypes[0] == Resources::class.java
                ) {
                    method.isAccessible = true
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val base = (chain.proceed() as? Int) ?: return@intercept 0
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
                            val base = (chain.proceed() as? Int) ?: return@intercept 0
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
        for (clsName in candidates) {
            runCatching {
                val cls = Class.forName(clsName, false, cl)
                if (cls.isInterface) return@runCatching
                val refreshM = cls.declaredMethods.firstOrNull {
                    it.name == "refreshStatusBarHeight" && it.parameterCount == 0
                }?.apply { isAccessible = true }
                if (refreshM != null) {
                    refreshHeightMethod = refreshM
                    module.hook(refreshM)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            chain.thisObject?.let { windowControllerRef = WeakReference(it) }
                            chain.proceed()
                        }
                }
                for (ctor in cls.declaredConstructors) {
                    ctor.isAccessible = true
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            chain.thisObject?.let { windowControllerRef = WeakReference(it) }
                            res
                        }
                }
                module.log(Log.INFO, TAG, "Hooked $clsName for live height refresh")
                return
            }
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
        runCatching {
            val cls = Class.forName("com.android.systemui.statusbar.phone.KeyguardStatusBarView", false, cl)
            keyguardCarrierField = findField(cls, "mCarrierLabel")
            var hooked = 0
            for (method in cls.declaredMethods) {
                val isZeroArgTarget = (method.name == "onFinishInflate" ||
                    method.name == "onAttachedToWindow" ||
                    method.name == "updateIconsAndTextColors" ||
                    method.name == "updateVisibilities" ||
                    method.name == "onThemeChanged") && method.parameterCount == 0
                val isConfigTarget = method.name == "onConfigurationChanged" &&
                    method.parameterCount == 1 &&
                    method.parameterTypes[0] == Configuration::class.java
                if (isZeroArgTarget || isConfigTarget) {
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
            module.log(Log.INFO, TAG, "Hooked KeyguardStatusBarView ($hooked methods)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "KeyguardStatusBarView hook failed: ${err.message}")
        }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun hookClock(cl: ClassLoader) {
        runCatching {
            val cls = Class.forName("com.android.systemui.statusbar.policy.Clock", false, cl)
            clockIconManagerField = findField(cls, "mIconManagerID")
            clockShowSecondsField = findField(cls, "mShowSeconds")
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
                        if (appContext == null) {
                            appContext = clock.context.applicationContext ?: clock.context
                            mainHandler.post { syncBatteryReceiverState() }
                        }

                        if (!enabled) {
                            restoreClockSecondsIfNeeded(clock)
                            phoneStatusBarRef?.get()?.let { psbv ->
                                updateAllSubLineOverlays(psbv)
                            }
                            return@intercept chain.proceed()
                        }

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

            // 2. Hook onDarkChanged to sync exact light/dark tint onto right-side custom label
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
            return
        }

        startContainer.clipChildren = false
        startContainer.clipToPadding = false

        val liveTint = topClockRef?.get()?.currentTextColor ?: lastClockTintColor
        lastClockTintColor = liveTint
        val resolvedLeftColor = leftColorInt ?: withSubAlpha(liveTint)

        val ctx = psbv.context
        val clockStartPad = topClockRef?.get()?.paddingStart ?: 0
        val desiredBottomMargin = dpToPx(ctx, if (isLandscape) 0 else if (extraHeightDp >= 4) 1 else 0)
        val effectiveSp = if (isLandscape) (leftTextSp - 1).coerceAtLeast(7) else leftTextSp
        val effectiveMaxWidth = dpToPx(ctx, if (isLandscape) 196 else 144)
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
                setTextColor(resolvedLeftColor)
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
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, effectiveSp.toFloat())
        subView.setTextColor(resolvedLeftColor)
        subView.translationX = dpToPx(ctx, leftOffsetXDp).toFloat()
        subView.translationY = dpToPx(ctx, effectiveOffsetY).toFloat()
        if (!TextUtils.equals(subView.text, leftText)) {
            subView.text = leftText
        }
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
        val resolvedRightColor = rightColorInt ?: withSubAlpha(liveTint)

        val ctx = psbv.context
        val desiredBottomMargin = dpToPx(ctx, if (isLandscape) 0 else if (extraHeightDp >= 4) 1 else 0)
        val effectiveSp = if (isLandscape) (rightTextSp - 1).coerceAtLeast(7) else rightTextSp
        val effectiveMaxWidth = dpToPx(ctx, if (isLandscape) 196 else 144)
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
                setTextColor(resolvedRightColor)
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
        subView.setTextSize(TypedValue.COMPLEX_UNIT_SP, effectiveSp.toFloat())
        subView.setTextColor(resolvedRightColor)
        subView.translationX = dpToPx(ctx, rightOffsetXDp).toFloat()
        subView.translationY = dpToPx(ctx, effectiveOffsetY).toFloat()
        if (!TextUtils.equals(subView.text, rightText)) {
            subView.text = rightText
        }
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
        return if (hasAnySubLineEnabled()) {
            extraHeightDp.coerceAtLeast(6).coerceAtMost(10)
        } else {
            extraHeightDp.coerceAtMost(8)
        }
    }

    private fun applySubTextColors(tint: Int) {
        val psbv = phoneStatusBarRef?.get() ?: return
        val subTint = withSubAlpha(tint)
        findStartSideContainer(psbv)?.findViewWithTag<TextView>(TAG_LEFT_SUB_VIEW)
            ?.setTextColor(leftColorInt ?: subTint)
        findEndSideContainer(psbv)?.findViewWithTag<TextView>(TAG_RIGHT_SUB_VIEW)
            ?.setTextColor(rightColorInt ?: subTint)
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
        val carrierView = findKeyguardCarrierLabel(ksbv)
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
        if (carrierView != null && carrierView.alpha != 0f) {
            carrierView.alpha = 0f
        }

        val ctx = ksbv.context
        val carrierTint = carrierView?.currentTextColor?.takeIf { Color.alpha(it) > 0 }
        val resolvedColor = lockLeftColorInt ?: (carrierTint ?: lastClockTintColor)
        val startMargin = (carrierView?.layoutParams as? ViewGroup.MarginLayoutParams)
            ?.marginStart
            ?.takeIf { it > 0 }
            ?: dpToPx(ctx, 18)
        val topPad = carrierView?.paddingTop ?: 0

        if (lockView == null) {
            lockView = TextView(ctx).apply {
                tag = TAG_LOCK_LEFT_VIEW
                isSingleLine = true
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                includeFontPadding = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                maxWidth = dpToPx(ctx, 156)
                setPaddingRelative(0, topPad, 0, 0)
                setTextColor(resolvedColor)
            }
            val lp = if (ksbv is RelativeLayout) {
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
            ksbv.addView(lockView, lp)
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

        lockView.setTextSize(TypedValue.COMPLEX_UNIT_SP, lockLeftTextSp.toFloat())
        lockView.setTextColor(resolvedColor)
        lockView.translationX = dpToPx(ctx, lockLeftOffsetXDp).toFloat()
        lockView.translationY = dpToPx(ctx, lockLeftOffsetYDp).toFloat()
        if (!TextUtils.equals(lockView.text, lockText)) {
            lockView.text = lockText
        }
        if (lockView.visibility != View.VISIBLE) {
            lockView.visibility = View.VISIBLE
        }
    }

    private fun findKeyguardCarrierLabel(ksbv: ViewGroup): TextView? {
        (runCatching { keyguardCarrierField?.get(ksbv) as? TextView }.getOrNull())?.let { return it }
        val ctx = ksbv.context
        val resId = ctx.resources.getIdentifier("keyguard_carrier_text", "id", ctx.packageName)
        if (resId != 0) {
            (ksbv.findViewById<View>(resId) as? TextView)?.let { return it }
        }
        return null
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

    private fun syncBatteryReceiverState() {
        val ctx = appContext ?: return
        val needBattery = needsBatteryData()
        if (needBattery && !batteryReceiverRegistered) {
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
                if (sticky != null) {
                    updateBatterySnapshot(ctx, sticky)
                } else {
                    queryBatterySnapshotOnce()
                }
                scheduleBatteryPoll()
            }
        } else if (!needBattery && batteryReceiverRegistered) {
            mainHandler.removeCallbacks(batteryPollRunnable)
            runCatching {
                ctx.unregisterReceiver(batteryReceiver)
                batteryReceiverRegistered = false
            }
        } else if (needBattery) {
            recomputeBatteryText(ctx)
            scheduleBatteryPoll()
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
        val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1)
        if (tempTenths > 0) lastTempTenths = tempTenths
        if (voltageMv > 0) lastVoltageMv = voltageMv
        if (status != -1) lastBatteryStatus = status
        recomputeBatteryText(ctx)
    }

    private fun recomputeBatteryText(ctx: Context?) {
        val tempStr = if (lastTempTenths > 0) {
            String.format(Locale.US, "%.1f°C", lastTempTenths / 10f)
        } else {
            ""
        }

        val isCharging = lastBatteryStatus == BatteryManager.BATTERY_STATUS_CHARGING
        val isFull = lastBatteryStatus == BatteryManager.BATTERY_STATUS_FULL
        var powerStr = ""
        if (ctx != null) {
            runCatching {
                val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                val rawCurr = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
                val currAbs = abs(rawCurr)
                if (currAbs > 0) {
                    // Android reports µA (typically >= 20000 while screen is on) or mA on some Vivo kernels
                    val ma = if (currAbs >= 20_000) currAbs / 1_000.0 else currAbs.toDouble()
                    val maInt = ma.roundToInt()
                    val volts = when {
                        lastVoltageMv > 1000 -> lastVoltageMv / 1000.0
                        lastVoltageMv > 0 -> lastVoltageMv.toDouble()
                        else -> 4.0
                    }
                    val watts = (ma / 1000.0) * volts
                    if (!(isFull && !isCharging && ma < 25.0)) {
                        if (batteryUnit == HookPreferences.SB_BATTERY_UNIT_MA) {
                            if (maInt in 1..30_000) {
                                powerStr = if (isCharging) "⚡${maInt}mA" else "-${maInt}mA"
                            }
                        } else {
                            if (watts in 0.05..250.0) {
                                val wFormatted = if (watts >= 10.0) {
                                    "${watts.roundToInt()}W"
                                } else {
                                    String.format(Locale.US, "%.1fW", watts)
                                }
                                powerStr = if (isCharging) "⚡$wFormatted" else "-$wFormatted"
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
                refresh.invoke(ctrl)
            }
        }
        runCatching {
            val psbv = phoneStatusBarRef?.get()
            val updateH = psbvUpdateHeightMethod
            if (psbv != null && updateH != null) {
                updateH.invoke(psbv)
            }
        }
    }

    private fun refreshAllUiLive() {
        val clock = topClockRef?.get()
        if (clock != null) {
            runCatching {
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
            }
        }
        phoneStatusBarRef?.get()?.let { psbv ->
            updateAllSubLineOverlays(psbv)
        }
        keyguardStatusBarRef?.get()?.let { ksbv ->
            updateLockscreenLeftOverlay(ksbv)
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
    }
}
