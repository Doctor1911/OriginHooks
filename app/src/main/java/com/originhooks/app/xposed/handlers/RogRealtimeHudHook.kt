package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.VivoBatteryPowerHelper
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileReader
import java.io.InputStreamReader
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.Collections
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Feature #31 (com.vivo.gamecube, Dual OriginOS 5 + OriginOS 6, zero su):
 * ROG Real-Time Info Floating HUD + native GameCube Sidebar toggle button.
 *
 * - Injects a sleek ROG Info ON/OFF + quick-style toggle directly inside Vivo GameCube's sidebar
 *   (`PhoneStatusPanelLayout` / `NewEdgeGameModeView`).
 * - Renders a hardware-accelerated, chamfered-corner ROG Game Genie style floating HUD with 3 modes:
 *   1. Compact single-line bar (`compact`)
 *   2. Detailed 2-column telemetry card with load bars (`detailed`)
 *   3. Real-time FPS line graph + telemetry strip (`graph`)
 * - Measures real FPS via `dumpsys SurfaceFlinger --latency` (running with GameCube's native
 *   system_app privileges), CPU load & GHz, Qualcomm/MediaTek GPU load & MHz, CPU & Battery
 *   temperatures, Battery % & Power (W / mA, 1S + 2S dual-cell aware), and RAM usage.
 * - Pauses 100% when hidden, when screen turns off, or when leaving a game.
 */
class RogRealtimeHudHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_ROG_REALTIME_HUD)

    @Volatile private var enabled: Boolean = false
    @Volatile private var autoShowInGame: Boolean = true
    @Volatile private var showSidebarBtn: Boolean = true
    @Volatile private var hudStyle: String = HookPreferences.ROG_STYLE_COMPACT
    @Volatile private var hudTheme: String = HookPreferences.ROG_THEME_RED
    @Volatile private var hudRgbSpeed: Int = 5
    @Volatile private var hudOpacity: Int = 78
    @Volatile private var hudScale: Int = 100
    @Volatile private var refreshMs: Int = 1000
    @Volatile private var touchThrough: Boolean = false
    @Volatile private var powerUnit: String = HookPreferences.ROG_POWER_UNIT_W
    @Volatile private var showTime: Boolean = false
    @Volatile private var showFps: Boolean = true
    @Volatile private var showCpu: Boolean = true
    @Volatile private var showCpuFreq: Boolean = false
    @Volatile private var showGpu: Boolean = true
    @Volatile private var showGpuFreq: Boolean = false
    @Volatile private var showTemp: Boolean = true
    @Volatile private var showCpuTemp: Boolean = false
    @Volatile private var showBattery: Boolean = true
    @Volatile private var showPower: Boolean = true
    @Volatile private var showRam: Boolean = false
    @Volatile private var batFull: Boolean = false
    @Volatile private var batPlugged: Boolean = false

    @Volatile private var appContext: Context? = null
    @Volatile private var currentGamePkg: String = ""
    @Volatile private var activeGamePkg: String = ""
    @Volatile private var inGameSession: Boolean = false
    @Volatile private var hudUserVisible: Boolean = false
    @Volatile private var userExplicitlyToggled: Boolean = false
    @Volatile private var screenInteractive: Boolean = true
    @Volatile private var receiverRegistered: Boolean = false
    @Volatile private var seenGameModeSettingActive: Boolean = false
    @Volatile private var localStateRestored: Boolean = false

    private val mainHandler = Handler(Looper.getMainLooper())
    @Volatile private var workerThread: HandlerThread? = null
    @Volatile private var workerHandler: Handler? = null

    private var hudView: RogHudCanvasView? = null
    private var hudParams: WindowManager.LayoutParams? = null
    private val rogTileProvider = object : GameCubeSidebarInjector.TileProvider {
        override val id: String = "rog_realtime_hud"
        override fun isVisible(): Boolean = enabled && showSidebarBtn
        override fun bindTile(adapter: Any, itemView: View, bgOn: Drawable?, bgOff: Drawable?) {
            bindRogGameToolsTile(itemView, bgOn, bgOff)
        }
        override fun clearTile(itemView: View) {
            GameCubeSidebarInjector.clearDefaultTileListeners(itemView)
        }
        override fun customizeTitle(ctx: Context): String = "ROG Info"
        override fun createCustomizeIcon(ctx: Context): Drawable =
            RogTileIconDrawable(Color.WHITE, false, resolveAccentColor())
    }

    private var savedPortraitX: Int = Int.MIN_VALUE
    private var savedPortraitY: Int = Int.MIN_VALUE
    private var savedLandscapeX: Int = Int.MIN_VALUE
    private var savedLandscapeY: Int = Int.MIN_VALUE

    // Live telemetry state (written on worker thread, read on UI thread)
    @Volatile private var snapshot = TelemetrySnapshot()
    private val fpsHistory = FloatArray(GRAPH_SAMPLES)
    private var fpsHistoryCount = 0
    private var fpsHistoryHead = 0

    // Incremental CPU / SurfaceFlinger caches
    private var prevCpuTotal: Long = 0L
    private var prevCpuIdle: Long = 0L
    private var cachedSurfaceLayer: String = ""
    private var cachedSurfaceLayerPkg: String = ""
    private var lastLayerScanMs: Long = 0L
    private var lastFrameVsyncNs: Long = 0L
    @Volatile private var sfBinderCache: IBinder? = null
    @Volatile private var sfDumpExecutor: ExecutorService? = null
    private var cachedCpuThermalPath: String? = null
    private var thermalScanned: Boolean = false
    private var cachedCpuMaxFreqs: IntArray? = null

    // Battery sticky info
    @Volatile private var batLevel: Int = -1
    @Volatile private var batTempC: Float = 0f
    @Volatile private var batVoltageMv: Int = 0
    @Volatile private var batStatus: Int = -1
    @Volatile private var batCharging: Boolean = false
    @Volatile private var chargingSignPositive: Boolean? = null

    private var gameModeObserverRegistered: Boolean = false
    private val gameModeObserver = object : ContentObserver(mainHandler) {
        override fun onChange(selfChange: Boolean) {
            val ctx = appContext ?: return
            handleGameModeFlagChanged(ctx)
        }
    }

    private fun handleGameModeFlagChanged(ctx: Context) {
        runCatching {
            val mode = android.provider.Settings.System.getInt(ctx.contentResolver, "is_game_mode", -1)
            if (mode == 1) {
                seenGameModeSettingActive = true
                inGameSession = true
                restoreLocalStateIfNeeded(ctx)
                if (enabled && shouldShowHudForSession()) {
                    hudUserVisible = true
                    mainHandler.postDelayed({
                        val stillInGame = runCatching {
                            android.provider.Settings.System.getInt(ctx.contentResolver, "is_game_mode", 1) == 1
                        }.getOrDefault(true)
                        if (stillInGame && inGameSession && enabled && hudUserVisible) {
                            showHudOverlay()
                        }
                    }, 180L)
                } else {
                    removeHudOverlay()
                }
                updateSidebarToggleUi()
            } else if (mode == 0) {
                inGameSession = false
                removeHudOverlay()
            }
        }
    }

    private val screenAndBatteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    screenInteractive = false
                    stopPolling()
                    hudView?.setRgbAnimationActive(false)
                }
                Intent.ACTION_SCREEN_ON -> {
                    screenInteractive = true
                    val ctx = appContext
                    if (ctx != null) {
                        handleGameModeFlagChanged(ctx)
                    }
                    if (hudView != null) {
                        startPolling()
                        hudView?.setRgbAnimationActive(hudTheme == HookPreferences.ROG_THEME_RGB)
                    }
                }
                Intent.ACTION_CLOSE_SYSTEM_DIALOGS -> {
                    val reason = intent.getStringExtra("reason").orEmpty()
                    if (reason == "homekey" || reason == "recentapps" || reason == "fs_gesture") {
                        inGameSession = false
                        mainHandler.post { removeHudOverlay() }
                        // If user only peeked Recents and returned to the same game without is_game_mode toggling,
                        // re-check is_game_mode briefly after gesture settles so HUD restores seamlessly.
                        if (reason == "recentapps") {
                            mainHandler.postDelayed({
                                val ctx = appContext ?: return@postDelayed
                                val stillGame = runCatching {
                                    android.provider.Settings.System.getInt(ctx.contentResolver, "is_game_mode", 0) == 1
                                }.getOrDefault(false)
                                if (stillGame && enabled && shouldShowHudForSession()) {
                                    inGameSession = true
                                    hudUserVisible = true
                                    showHudOverlay()
                                }
                            }, 900L)
                        }
                    }
                }
                Intent.ACTION_BATTERY_CHANGED -> {
                    updateBatteryFromIntent(intent)
                }
            }
        }
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!enabled || !hudUserVisible || !inGameSession || !screenInteractive || hudView == null) return
            val ctx = appContext ?: return
            // Safety guard: OriginOS sets Settings.System "is_game_mode" = 1 while a game is foreground
            // and immediately flips it back to 0 when swiping Home or switching to a non-game app.
            val gameModeFlag = runCatching {
                android.provider.Settings.System.getInt(ctx.contentResolver, "is_game_mode", -1)
            }.getOrDefault(-1)
            if (gameModeFlag == 1) {
                seenGameModeSettingActive = true
            } else if (gameModeFlag == 0 && seenGameModeSettingActive) {
                inGameSession = false
                mainHandler.post { removeHudOverlay() }
                return
            }
            val data = collectTelemetry(ctx)
            snapshot = data
            mainHandler.post {
                hudView?.updateSnapshot(data, copyFpsHistory())
            }
            val delay = refreshMs.coerceIn(500, 3000).toLong()
            workerHandler?.postDelayed(this, delay)
        }
    }

    fun install(classLoader: ClassLoader) {
        reloadConfig()
        hookAssistantUiService(classLoader)
        hookFpsManager(classLoader)
        hookGameCubeSidebar(classLoader)
        module.log(Log.INFO, TAG, "Installed RogRealtimeHudHook in com.vivo.gamecube")
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key == null ||
            key == enabledKey ||
            key.startsWith("rog_hud_")
        ) {
            if (key != null && key.startsWith("rog_hud_")) {
                clearLocalOverride(key)
            }
            reloadConfig()
            appContext?.let { applyLocalOverrides(it) }
            if (key == HookPreferences.KEY_ROG_HUD_SIDEBAR_BTN && showSidebarBtn) {
                GameCubeSidebarInjector.unhideInCustomize(rogTileProvider.id)
            }
            if (key == HookPreferences.KEY_ROG_HUD_STYLE) {
                persistStyle(hudStyle)
            }
            mainHandler.post {
                if (!enabled) {
                    removeHudOverlay()
                    removeSidebarToggle()
                } else {
                    if (hudView != null) {
                        applyConfigToHud()
                    } else if (inGameSession && shouldShowHudForSession()) {
                        hudUserVisible = true
                        showHudOverlay()
                    }
                    updateSidebarToggleUi()
                }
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
        autoShowInGame = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_AUTO_SHOW, true) }.getOrDefault(true)
        showSidebarBtn = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SIDEBAR_BTN, true) }.getOrDefault(true)
        hudStyle = runCatching {
            prefs.getString(HookPreferences.KEY_ROG_HUD_STYLE, HookPreferences.ROG_STYLE_COMPACT)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.ROG_STYLE_COMPACT }
        hudTheme = runCatching {
            prefs.getString(HookPreferences.KEY_ROG_HUD_THEME, HookPreferences.ROG_THEME_RED)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.ROG_THEME_RED }
        hudRgbSpeed = runCatching { prefs.getInt(HookPreferences.KEY_ROG_HUD_RGB_SPEED, 5) }.getOrDefault(5).coerceIn(1, 10)
        hudOpacity = runCatching { prefs.getInt(HookPreferences.KEY_ROG_HUD_OPACITY, 78) }.getOrDefault(78).coerceIn(20, 95)
        hudScale = runCatching { prefs.getInt(HookPreferences.KEY_ROG_HUD_SCALE, 100) }.getOrDefault(100).coerceIn(30, 130)
        refreshMs = runCatching { prefs.getInt(HookPreferences.KEY_ROG_HUD_REFRESH_MS, 1000) }.getOrDefault(1000).coerceIn(500, 3000)
        touchThrough = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_TOUCH_THROUGH, false) }.getOrDefault(false)
        powerUnit = runCatching {
            prefs.getString(HookPreferences.KEY_ROG_HUD_POWER_UNIT, HookPreferences.ROG_POWER_UNIT_W)
        }.getOrNull().orEmpty().ifEmpty { HookPreferences.ROG_POWER_UNIT_W }
        showTime = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_TIME, false) }.getOrDefault(false)
        showFps = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_FPS, true) }.getOrDefault(true)
        showCpu = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_CPU, true) }.getOrDefault(true)
        showCpuFreq = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_CPU_FREQ, false) }.getOrDefault(false)
        showGpu = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_GPU, true) }.getOrDefault(true)
        showGpuFreq = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_GPU_FREQ, false) }.getOrDefault(false)
        showTemp = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_TEMP, true) }.getOrDefault(true)
        showCpuTemp = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_CPU_TEMP, false) }.getOrDefault(false)
        showBattery = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_BATTERY, true) }.getOrDefault(true)
        showPower = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_POWER, true) }.getOrDefault(true)
        showRam = runCatching { prefs.getBoolean(HookPreferences.KEY_ROG_HUD_SHOW_RAM, false) }.getOrDefault(false)
    }

    @SuppressLint("PrivateApi")
    private fun hookAssistantUiService(cl: ClassLoader) {
        runCatching {
            val svcCls = Class.forName("com.vivo.gameassistant.AssistantUIService", false, cl)
            for (method in svcCls.declaredMethods) {
                when (method.name) {
                    "onCreate" -> {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                val svc = chain.thisObject as? Service
                                if (svc != null) {
                                    appContext = svc.applicationContext
                                    restoreLocalStateIfNeeded(svc.applicationContext)
                                    ensureReceiverRegistered(svc.applicationContext)
                                }
                                res
                            }
                    }
                    "onDestroy" -> {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                inGameSession = false
                                currentGamePkg = ""
                                activeGamePkg = ""
                                cachedSurfaceLayer = ""
                                mainHandler.post { removeHudOverlay() }
                                chain.proceed()
                            }
                    }
                }
            }
            val funcParamCls = runCatching {
                Class.forName("com.vivo.gameassistant.FuncParam", false, cl)
            }.getOrNull()

            // Hook inner game foreground / background binder callbacks in AssistantUIService
            for (inner in svcCls.declaredClasses) {
                for (method in inner.declaredMethods) {
                    val params = method.parameterTypes
                    // 1. handleGameInForeground(FuncParam)
                    if (funcParamCls != null && params.size == 1 && params[0] == funcParamCls) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                appContext?.let { restoreLocalStateIfNeeded(it) }
                                val pkg = extractPackageFromFuncParam(chain.getArg(0))
                                if (!pkg.isNullOrEmpty()) {
                                    activeGamePkg = pkg
                                    currentGamePkg = pkg
                                    cachedSurfaceLayer = ""
                                }
                                inGameSession = true
                                if (enabled && shouldShowHudForSession()) {
                                    hudUserVisible = true
                                    mainHandler.postDelayed({
                                        if (inGameSession && enabled && hudUserVisible) {
                                            showHudOverlay()
                                        }
                                    }, 220L)
                                }
                                res
                            }
                    }
                    // 2. handleGameInBackground(int oldPid, String oldPkg, String forePkg)
                    if (params.size == 3 &&
                        params[0] == Int::class.javaPrimitiveType &&
                        params[1] == String::class.java &&
                        params[2] == String::class.java
                    ) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                inGameSession = false
                                mainHandler.post { removeHudOverlay() }
                                chain.proceed()
                            }
                    }
                    // 3. handleInBackgroundForGame(int pid)
                    if (params.size == 1 &&
                        params[0] == Int::class.javaPrimitiveType &&
                        method.returnType == Void.TYPE
                    ) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                inGameSession = false
                                mainHandler.post { removeHudOverlay() }
                                chain.proceed()
                            }
                    }
                    // 4. updateActualForePkgName(String pkg, List<String>)
                    // Never show HUD for launchers/non-games; immediately hide when leaving active game;
                    // automatically restore HUD when returning to the game from Recents/multitasking.
                    if (params.size == 2 &&
                        params[0] == String::class.java &&
                        List::class.java.isAssignableFrom(params[1])
                    ) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val pkg = chain.getArg(0) as? String
                                if (!pkg.isNullOrEmpty() && pkg != FeatureRegistry.PKG_VIVO_GAMECUBE) {
                                    val ctx = appContext
                                    if (ctx != null) restoreLocalStateIfNeeded(ctx)
                                    val isGameModeOn = ctx != null && runCatching {
                                        android.provider.Settings.System.getInt(ctx.contentResolver, "is_game_mode", 0) == 1
                                    }.getOrDefault(false)

                                    if (isNonGameSystemPackage(pkg) ||
                                        (activeGamePkg.isNotEmpty() && pkg != activeGamePkg && !isGameModeOn)
                                    ) {
                                        inGameSession = false
                                        mainHandler.post { removeHudOverlay() }
                                    } else if ((activeGamePkg.isNotEmpty() && pkg == activeGamePkg) || isGameModeOn) {
                                        activeGamePkg = pkg
                                        currentGamePkg = pkg
                                        cachedSurfaceLayer = ""
                                        inGameSession = true
                                        if (enabled && shouldShowHudForSession()) {
                                            hudUserVisible = true
                                            mainHandler.post { showHudOverlay() }
                                        }
                                    }
                                }
                                chain.proceed()
                            }
                    }
                }
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "AssistantUIService hook skipped: ${err.message}")
        }
    }

    private fun extractPackageFromFuncParam(funcParam: Any?): String? {
        if (funcParam == null) return null
        return runCatching {
            for (field in funcParam.javaClass.declaredFields) {
                if (field.type == String::class.java) {
                    field.isAccessible = true
                    val v = field.get(funcParam) as? String
                    if (!v.isNullOrEmpty() && v.contains('.') && !v.contains(' ') && !isNonGameSystemPackage(v)) {
                        return@runCatching v
                    }
                }
            }
            null
        }.getOrNull()
    }

    private fun isNonGameSystemPackage(pkg: String): Boolean {
        if (pkg in NON_GAME_PACKAGES) return true
        return pkg.startsWith("com.bbk.launcher") ||
            pkg.startsWith("com.android.launcher") ||
            pkg.contains("launcher", ignoreCase = true)
    }

    @SuppressLint("PrivateApi")
    private fun hookFpsManager(cl: ClassLoader) {
        runCatching {
            val fpsCls = Class.forName("com.vivo.gameassistant.framedisplay.FpsManager", false, cl)
            for (method in fpsCls.declaredMethods) {
                val params = method.parameterTypes
                if (params.size == 1 &&
                    params[0] == String::class.java &&
                    (method.returnType == Void.TYPE || method.returnType == Float::class.javaPrimitiveType)
                ) {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val pkg = chain.getArg(0) as? String
                            if (!pkg.isNullOrEmpty() &&
                                pkg.contains('.') &&
                                !pkg.contains(' ') &&
                                pkg != FeatureRegistry.PKG_VIVO_GAMECUBE &&
                                !isNonGameSystemPackage(pkg)
                            ) {
                                activeGamePkg = pkg
                                currentGamePkg = pkg
                                cachedSurfaceLayer = ""
                            }
                            chain.proceed()
                        }
                }
            }
        }.onFailure { err ->
            module.log(Log.INFO, TAG, "FpsManager not present (expected on OS 7): ${err.message}")
        }
    }

    @SuppressLint("PrivateApi")
    private fun hookGameCubeSidebar(cl: ClassLoader) {
        // 1. Capture Context safely from PhoneStatusPanelLayout without injecting any floating overlay pill
        runCatching {
            val panelCls = Class.forName(
                "com.vivo.gameassistant.homegui.sideslide.controlcenter.statuspanel.PhoneStatusPanelLayout",
                false,
                cl,
            )
            val attachMethod = runCatching { panelCls.getDeclaredMethod("onAttachedToWindow") }.getOrNull()
                ?: panelCls.getMethod("onAttachedToWindow")
            attachMethod.isAccessible = true
            module.hook(attachMethod)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val res = chain.proceed()
                    val view = chain.thisObject as? View
                    if (view != null) {
                        appContext = view.context.applicationContext
                        restoreLocalStateIfNeeded(view.context.applicationContext)
                        ensureReceiverRegistered(view.context.applicationContext)
                    }
                    res
                }
        }

        // 2. Native tile injection directly inside Game Tools grid ("Công cụ trò chơi" -> EdgeFunctionsAdapter)
        GameCubeSidebarInjector.register(module, cl, rogTileProvider)
    }

    private fun bindRogGameToolsTile(itemView: View, bgOn: Drawable?, bgOff: Drawable?) {
        val ctx = itemView.context ?: return
        appContext = ctx.applicationContext
        restoreLocalStateIfNeeded(ctx.applicationContext)
        ensureReceiverRegistered(ctx.applicationContext)

        val active = enabled && hudUserVisible
        val allImages = ArrayList<ImageView>(3)
        var labelTv: TextView? = null
        GameCubeSidebarInjector.collectTileViews(itemView, allImages) { tv -> if (labelTv == null) labelTv = tv }

        var iconView: ImageView? = null
        for (iv in allImages) {
            val simple = iv.javaClass.simpleName
            val resName = runCatching {
                if (iv.id != View.NO_ID) ctx.resources.getResourceEntryName(iv.id) else ""
            }.getOrDefault("")
            if (resName.contains("red", ignoreCase = true) || resName.contains("dot", ignoreCase = true)) {
                iv.visibility = View.GONE
            } else if (simple.contains("SwitchImage", ignoreCase = true) || resName.contains("icon", ignoreCase = true)) {
                iconView = iv
            }
        }
        if (iconView == null) {
            iconView = allImages.firstOrNull { it.visibility == View.VISIBLE } ?: allImages.firstOrNull()
        }

        val onTileTap = View.OnClickListener {
            openRogCustomizationPanel(itemView)
        }

        iconView?.apply {
            visibility = View.VISIBLE
            alpha = 1.0f
            foreground = null
            val targetBg = if (active) bgOn else bgOff
            if (targetBg != null) {
                background = targetBg.constantState?.newDrawable(ctx.resources)?.mutate() ?: targetBg
            }
            val iconColor = if (active) Color.parseColor("#181A20") else Color.WHITE
            setImageDrawable(RogTileIconDrawable(iconColor, active, resolveAccentColor()))
            setOnClickListener(onTileTap)
            setOnLongClickListener(null)
            isLongClickable = false
        }

        labelTv?.apply {
            text = if (active) "ROG Info\n(${shortStyleTag()})" else "ROG Info"
            setTextColor(if (active) Color.WHITE else 0xCCFFFFFF.toInt())
            visibility = View.VISIBLE
            setOnClickListener(onTileTap)
            setOnLongClickListener(null)
            isLongClickable = false
        }
    }

    private fun openRogCustomizationPanel(anchorView: View) {
        val opened = GameCubePanelHost.openSubPanel(
            panelId = rogTileProvider.id,
            anchorView = anchorView,
            title = "ROG Info",
        ) { panelCtx, _ ->
            buildRogSubPanel(panelCtx)
        }
        if (!opened) {
            toggleHudFromSidebar()
        }
    }

    private fun buildRogSubPanel(ctx: Context): View {
        val (scroll, content) = GameCubePanelHost.createScrollBody(ctx)

        // Master display toggle right at the top
        val (masterRow, _) = GameCubePanelHost.createSwitchRow(
            ctx = ctx,
            title = tr("Hiển thị ROG Info", "Show ROG Info", "显示 ROG Info", "Показать ROG Info"),
            subtitle = tr("Bật/tắt bảng thông số nổi theo thời gian thực", "Toggle floating real-time HUD overlay", "开关游戏内实时悬浮监控条", "Вкл/выкл плавающую панель HUD"),
            initialChecked = hudUserVisible,
        ) { checked ->
            setHudVisibleFromPanel(checked)
        }
        content.addView(masterRow)

        content.addView(
            GameCubePanelHost.createSwitchRow(
                ctx = ctx,
                title = tr("Tự động hiện khi vào game", "Auto-show in game", "进入游戏自动显示", "Автопоказ в игре"),
                initialChecked = autoShowInGame,
            ) { checked ->
                autoShowInGame = checked
                persistLocalBool(HookPreferences.KEY_ROG_HUD_AUTO_SHOW, checked)
            }.first,
        )

        content.addView(
            GameCubePanelHost.createSwitchRow(
                ctx = ctx,
                title = tr("Xuyên chạm (Touch-through)", "Touch-through", "穿透点击", "Сквозные касания"),
                subtitle = tr("Tắt để kéo thả vị trí HUD trực tiếp", "Turn off to drag HUD position freely", "关闭后可直接拖动悬浮条位置", "Выключите, чтобы двигать HUD"),
                initialChecked = touchThrough,
            ) { checked ->
                touchThrough = checked
                persistLocalBool(HookPreferences.KEY_ROG_HUD_TOUCH_THROUGH, checked)
                applyConfigToHud()
            }.first,
        )

        content.addView(GameCubePanelHost.createDivider(ctx))
        content.addView(
            GameCubePanelHost.createSectionLabel(
                ctx,
                tr("Giao diện & Bố cục", "Appearance & Layout", "外观与布局", "Внешний вид"),
            ),
        )

        content.addView(
            GameCubePanelHost.createSegmentedRow(
                ctx = ctx,
                title = tr("Kiểu hiển thị", "Layout style", "显示样式", "Стиль панели"),
                options = listOf(
                    HookPreferences.ROG_STYLE_COMPACT to tr("1D Ngang", "1D Bar", "单行", "1D Бар"),
                    HookPreferences.ROG_STYLE_DETAILED to tr("2C Chi tiết", "2C Detail", "详细", "2C Детали"),
                    HookPreferences.ROG_STYLE_GRAPH to tr("Biểu đồ FPS", "FPS Graph", "曲线图", "График FPS"),
                ),
                initial = hudStyle,
                stacked = true,
            ) { selected ->
                hudStyle = selected
                persistStyle(selected)
                persistLocalString(HookPreferences.KEY_ROG_HUD_STYLE, selected)
                applyConfigToHud()
                updateSidebarToggleUi()
            },
        )

        val rgbSpeedRow = GameCubePanelHost.createSliderRow(
            ctx = ctx,
            title = tr("Tốc độ hiệu ứng RGB", "RGB animation speed", "RGB 流动速度", "Скорость RGB"),
            minVal = 1,
            maxVal = 10,
            step = 1,
            initialVal = hudRgbSpeed,
            formatValue = { "$it/10" },
        ) { next ->
            hudRgbSpeed = next
            persistLocalInt(HookPreferences.KEY_ROG_HUD_RGB_SPEED, next)
            applyConfigToHud()
        }.apply {
            visibility = if (hudTheme == HookPreferences.ROG_THEME_RGB) View.VISIBLE else View.GONE
        }

        content.addView(
            GameCubePanelHost.createColorThemeRow(
                ctx = ctx,
                title = tr("Chủ đề màu", "Color theme", "主题配色", "Цветовая тема"),
                themes = listOf(
                    Triple(HookPreferences.ROG_THEME_RED, tr("Đỏ", "Red", "红", "Красн."), Color.parseColor("#FF2E4D")),
                    Triple(HookPreferences.ROG_THEME_GREEN, tr("Xanh", "Green", "绿", "Зелён."), Color.parseColor("#00E676")),
                    Triple(HookPreferences.ROG_THEME_BLUE, tr("Lam", "Blue", "蓝", "Синий"), Color.parseColor("#38BDF8")),
                    Triple(HookPreferences.ROG_THEME_MINIMAL, tr("Trắng", "Clean", "极简", "Белый"), Color.parseColor("#E5E7EB")),
                    Triple(HookPreferences.ROG_THEME_RGB, "RGB", Color.parseColor("#A855F7")),
                ),
                initial = hudTheme,
                rgbKey = HookPreferences.ROG_THEME_RGB,
            ) { selected ->
                hudTheme = selected
                persistLocalString(HookPreferences.KEY_ROG_HUD_THEME, selected)
                rgbSpeedRow.visibility = if (selected == HookPreferences.ROG_THEME_RGB) View.VISIBLE else View.GONE
                applyConfigToHud()
                updateSidebarToggleUi()
            },
        )
        content.addView(rgbSpeedRow)

        content.addView(
            GameCubePanelHost.createSliderRow(
                ctx = ctx,
                title = tr("Độ mờ nền", "Background opacity", "背景不透明度", "Прозрачность"),
                minVal = 20,
                maxVal = 95,
                step = 5,
                initialVal = hudOpacity,
                formatValue = { "$it%" },
            ) { next ->
                hudOpacity = next
                persistLocalInt(HookPreferences.KEY_ROG_HUD_OPACITY, next)
                applyConfigToHud()
            },
        )

        content.addView(
            GameCubePanelHost.createSliderRow(
                ctx = ctx,
                title = tr("Kích thước HUD", "HUD scale", "界面缩放", "Масштаб HUD"),
                minVal = 30,
                maxVal = 130,
                step = 5,
                initialVal = hudScale,
                formatValue = { "$it%" },
            ) { next ->
                hudScale = next
                persistLocalInt(HookPreferences.KEY_ROG_HUD_SCALE, next)
                applyConfigToHud()
            },
        )

        content.addView(
            GameCubePanelHost.createSegmentedRow(
                ctx = ctx,
                title = tr("Tốc độ cập nhật", "Refresh interval", "刷新间隔", "Интервал"),
                options = listOf(
                    500 to "0.5s",
                    1000 to "1.0s",
                    1500 to "1.5s",
                    2000 to "2.0s",
                ),
                initial = when {
                    refreshMs <= 750 -> 500
                    refreshMs <= 1250 -> 1000
                    refreshMs <= 1750 -> 1500
                    else -> 2000
                },
                stacked = true,
            ) { selectedMs ->
                refreshMs = selectedMs
                persistLocalInt(HookPreferences.KEY_ROG_HUD_REFRESH_MS, selectedMs)
            },
        )

        content.addView(
            GameCubePanelHost.createSegmentedRow(
                ctx = ctx,
                title = tr("Đơn vị công suất", "Power unit", "功耗单位", "Мощность"),
                options = listOf(
                    HookPreferences.ROG_POWER_UNIT_W to "W",
                    HookPreferences.ROG_POWER_UNIT_MA to "mA",
                ),
                initial = powerUnit,
                stacked = false,
            ) { selected ->
                powerUnit = selected
                persistLocalString(HookPreferences.KEY_ROG_HUD_POWER_UNIT, selected)
                applyConfigToHud()
            },
        )

        content.addView(GameCubePanelHost.createDivider(ctx))
        content.addView(
            GameCubePanelHost.createSectionLabel(
                ctx,
                tr("Chỉ số hiển thị", "Telemetry Metrics", "显示参数", "Показатели"),
            ),
        )

        val metricItems = listOf(
            GameCubePanelHost.ChipToggleItem(tr("Giờ", "Time", "时间", "Время"), showTime) {
                showTime = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_TIME, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem("FPS", showFps) {
                showFps = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_FPS, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem("CPU %", showCpu) {
                showCpu = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_CPU, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem("CPU GHz", showCpuFreq) {
                showCpuFreq = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_CPU_FREQ, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem("GPU %", showGpu) {
                showGpu = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_GPU, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem("GPU MHz", showGpuFreq) {
                showGpuFreq = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_GPU_FREQ, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem(tr("Nhiệt pin", "Bat °C", "电池温度", "Бат. °C"), showTemp) {
                showTemp = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_TEMP, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem(tr("Nhiệt CPU", "CPU °C", "CPU温度", "CPU °C"), showCpuTemp) {
                showCpuTemp = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_CPU_TEMP, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem(tr("Pin %", "Bat %", "电量", "Заряд"), showBattery) {
                showBattery = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_BATTERY, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem(tr("Công suất", "Power", "功耗", "Ватты"), showPower) {
                showPower = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_POWER, it)
                applyConfigToHud()
            },
            GameCubePanelHost.ChipToggleItem("RAM", showRam) {
                showRam = it
                persistLocalBool(HookPreferences.KEY_ROG_HUD_SHOW_RAM, it)
                applyConfigToHud()
            },
        )
        content.addView(GameCubePanelHost.createChipGrid(ctx, metricItems, columns = 3))

        content.addView(
            GameCubePanelHost.createSecondaryActionButton(
                ctx,
                tr("Đặt lại vị trí HUD mặc định", "Reset HUD Position", "重置悬浮条位置", "Сбросить позицию HUD"),
            ) {
                resetHudPosition()
                Toast.makeText(
                    ctx,
                    tr("Đã đặt lại vị trí ROG Info", "ROG Info position reset", "已重置 ROG Info 位置", "Позиция ROG Info сброшена"),
                    Toast.LENGTH_SHORT,
                ).show()
            },
        )

        return scroll
    }

    private fun setHudVisibleFromPanel(visible: Boolean) {
        userExplicitlyToggled = true
        hudUserVisible = visible
        persistUserVisible(visible)
        if (visible) {
            inGameSession = true
            showHudOverlay()
        } else {
            removeHudOverlay()
        }
        updateSidebarToggleUi()
    }

    private fun resetHudPosition() {
        savedPortraitX = Int.MIN_VALUE
        savedPortraitY = Int.MIN_VALUE
        savedLandscapeX = Int.MIN_VALUE
        savedLandscapeY = Int.MIN_VALUE
        appContext?.let { ctx ->
            runCatching {
                ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                    .edit()
                    .remove("pos_portrait_x")
                    .remove("pos_portrait_y")
                    .remove("pos_landscape_x")
                    .remove("pos_landscape_y")
                    .apply()
            }
        }
        repositionHudForCurrentOrientation()
    }

    private fun tr(vi: String, en: String, zh: String, ru: String): String =
        when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
            "vi" -> vi
            "zh" -> zh
            "ru" -> ru
            else -> en
        }

    private fun shortStyleTag(): String = when (hudStyle) {
        HookPreferences.ROG_STYLE_DETAILED -> "2C"
        HookPreferences.ROG_STYLE_GRAPH -> "FPS~"
        else -> "1D"
    }

    private fun updateSidebarToggleUi() {
        GameCubeSidebarInjector.notifyAllAdapters()
    }

    private fun removeSidebarToggle() {
        GameCubeSidebarInjector.notifyAllAdapters()
    }

    private fun findFieldInHierarchy(cls: Class<*>, name: String): Field? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val f = runCatching { cur.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            if (f != null) return f
            cur = cur.superclass
        }
        return null
    }

    private fun findMethodInHierarchy(cls: Class<*>, name: String, vararg params: Class<*>): Method? {
        var cur: Class<*>? = cls
        while (cur != null) {
            val m = runCatching { cur.getDeclaredMethod(name, *params).apply { isAccessible = true } }.getOrNull()
            if (m != null) return m
            cur = cur.superclass
        }
        return null
    }

    private class RogTileIconDrawable(
        private val strokeColor: Int,
        private val isOn: Boolean,
        private val accentColor: Int,
    ) : Drawable() {
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val wavePath = Path()

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            if (w <= 0f || h <= 0f) return
            val s = min(w, h)
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            val half = s * 0.28f

            // Chamfered monitor frame
            strokePaint.color = strokeColor
            strokePaint.strokeWidth = (s * 0.048f).coerceAtLeast(2.2f)
            val frame = Path().apply {
                val l = cx - half
                val t = cy - half * 0.82f
                val r = cx + half
                val bt = cy + half * 0.82f
                val cut = half * 0.34f
                moveTo(l + cut, t)
                lineTo(r, t)
                lineTo(r, bt - cut)
                lineTo(r - cut, bt)
                lineTo(l, bt)
                lineTo(l, t + cut)
                close()
            }
            canvas.drawPath(frame, strokePaint)

            // Live FPS waveform inside the monitor frame
            wavePath.reset()
            val wl = cx - half * 0.62f
            val wr = cx + half * 0.62f
            val baseY = cy + half * 0.18f
            val span = wr - wl
            wavePath.moveTo(wl, baseY)
            wavePath.lineTo(wl + span * 0.25f, baseY)
            wavePath.lineTo(wl + span * 0.42f, cy - half * 0.38f)
            wavePath.lineTo(wl + span * 0.60f, cy + half * 0.34f)
            wavePath.lineTo(wl + span * 0.78f, cy - half * 0.16f)
            wavePath.lineTo(wr, cy - half * 0.16f)
            strokePaint.color = if (isOn) accentColor else strokeColor
            strokePaint.strokeWidth = (s * 0.052f).coerceAtLeast(2.4f)
            canvas.drawPath(wavePath, strokePaint)

            // Active status dot at top-right corner
            if (isOn) {
                fillPaint.color = accentColor
                canvas.drawCircle(cx + half * 0.62f, cy - half * 0.44f, s * 0.042f, fillPaint)
            }
        }

        override fun setAlpha(alpha: Int) {
            strokePaint.alpha = alpha
            fillPaint.alpha = alpha
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            strokePaint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private fun toggleHudFromSidebar() {
        userExplicitlyToggled = true
        hudUserVisible = !hudUserVisible
        persistUserVisible(hudUserVisible)
        if (hudUserVisible) {
            inGameSession = true
            showHudOverlay()
        } else {
            removeHudOverlay()
        }
        updateSidebarToggleUi()
    }

    private fun cycleHudStyle() {
        hudStyle = when (hudStyle) {
            HookPreferences.ROG_STYLE_COMPACT -> HookPreferences.ROG_STYLE_DETAILED
            HookPreferences.ROG_STYLE_DETAILED -> HookPreferences.ROG_STYLE_GRAPH
            else -> HookPreferences.ROG_STYLE_COMPACT
        }
        persistStyle(hudStyle)
        persistLocalString(HookPreferences.KEY_ROG_HUD_STYLE, hudStyle)
        applyConfigToHud()
        updateSidebarToggleUi()
    }

    private fun shouldShowHudForSession(): Boolean =
        if (userExplicitlyToggled) hudUserVisible else autoShowInGame

    private fun restoreLocalStateIfNeeded(ctx: Context) {
        if (localStateRestored) return
        synchronized(this) {
            if (localStateRestored) return
            val sp = runCatching {
                ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
            }.getOrNull() ?: return
            savedPortraitX = sp.getInt("pos_portrait_x", Int.MIN_VALUE)
            savedPortraitY = sp.getInt("pos_portrait_y", Int.MIN_VALUE)
            savedLandscapeX = sp.getInt("pos_landscape_x", Int.MIN_VALUE)
            savedLandscapeY = sp.getInt("pos_landscape_y", Int.MIN_VALUE)
            userExplicitlyToggled = sp.getBoolean("has_user_toggle", false)
            hudUserVisible = if (userExplicitlyToggled) {
                sp.getBoolean("last_user_visible", autoShowInGame)
            } else {
                autoShowInGame
            }
            val savedStyle = sp.getString("last_style", null)
            if (!savedStyle.isNullOrEmpty()) {
                hudStyle = savedStyle
            }
            applyLocalOverrides(ctx)
            localStateRestored = true
        }
    }

    private fun applyLocalOverrides(ctx: Context) {
        val sp = runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
        }.getOrNull() ?: return
        fun ov(k: String) = "ov_$k"
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_AUTO_SHOW))) {
            autoShowInGame = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_AUTO_SHOW), autoShowInGame)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_TOUCH_THROUGH))) {
            touchThrough = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_TOUCH_THROUGH), touchThrough)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_STYLE))) {
            sp.getString(ov(HookPreferences.KEY_ROG_HUD_STYLE), null)?.takeIf { it.isNotEmpty() }?.let {
                hudStyle = it
            }
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_THEME))) {
            sp.getString(ov(HookPreferences.KEY_ROG_HUD_THEME), null)?.takeIf { it.isNotEmpty() }?.let {
                hudTheme = it
            }
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_RGB_SPEED))) {
            hudRgbSpeed = sp.getInt(ov(HookPreferences.KEY_ROG_HUD_RGB_SPEED), hudRgbSpeed).coerceIn(1, 10)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_OPACITY))) {
            hudOpacity = sp.getInt(ov(HookPreferences.KEY_ROG_HUD_OPACITY), hudOpacity).coerceIn(20, 95)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SCALE))) {
            hudScale = sp.getInt(ov(HookPreferences.KEY_ROG_HUD_SCALE), hudScale).coerceIn(30, 130)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_REFRESH_MS))) {
            refreshMs = sp.getInt(ov(HookPreferences.KEY_ROG_HUD_REFRESH_MS), refreshMs).coerceIn(500, 3000)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_POWER_UNIT))) {
            sp.getString(ov(HookPreferences.KEY_ROG_HUD_POWER_UNIT), null)?.takeIf { it.isNotEmpty() }?.let {
                powerUnit = it
            }
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_TIME))) {
            showTime = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_TIME), showTime)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_FPS))) {
            showFps = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_FPS), showFps)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_CPU))) {
            showCpu = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_CPU), showCpu)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_CPU_FREQ))) {
            showCpuFreq = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_CPU_FREQ), showCpuFreq)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_GPU))) {
            showGpu = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_GPU), showGpu)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_GPU_FREQ))) {
            showGpuFreq = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_GPU_FREQ), showGpuFreq)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_TEMP))) {
            showTemp = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_TEMP), showTemp)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_CPU_TEMP))) {
            showCpuTemp = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_CPU_TEMP), showCpuTemp)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_BATTERY))) {
            showBattery = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_BATTERY), showBattery)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_POWER))) {
            showPower = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_POWER), showPower)
        }
        if (sp.contains(ov(HookPreferences.KEY_ROG_HUD_SHOW_RAM))) {
            showRam = sp.getBoolean(ov(HookPreferences.KEY_ROG_HUD_SHOW_RAM), showRam)
        }
    }

    private fun persistLocalBool(key: String, value: Boolean) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean("ov_$key", value)
                .apply()
        }
    }

    private fun persistLocalInt(key: String, value: Int) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt("ov_$key", value)
                .apply()
        }
    }

    private fun persistLocalString(key: String, value: String) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("ov_$key", value)
                .apply()
        }
    }

    private fun clearLocalOverride(key: String) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .remove("ov_$key")
                .apply()
        }
    }

    private fun persistUserVisible(visible: Boolean) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putBoolean("has_user_toggle", true)
                .putBoolean("last_user_visible", visible)
                .commit()
        }
    }

    private fun persistPosition(isLandscape: Boolean, x: Int, y: Int) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putInt(if (isLandscape) "pos_landscape_x" else "pos_portrait_x", x)
                .putInt(if (isLandscape) "pos_landscape_y" else "pos_portrait_y", y)
                .commit()
        }
    }

    private fun persistStyle(style: String) {
        val ctx = appContext ?: return
        runCatching {
            ctx.getSharedPreferences(LOCAL_STATE_PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString("last_style", style)
                .commit()
        }
    }

    private fun currentDisplayBounds(ctx: Context, wm: WindowManager): Pair<Int, Int> {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            val b = runCatching { wm.currentWindowMetrics.bounds }.getOrNull()
            if (b != null && b.width() > 0 && b.height() > 0) {
                return b.width() to b.height()
            }
        }
        val dm = ctx.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    private fun resolveTargetPosition(ctx: Context, wm: WindowManager, viewW: Int, viewH: Int): Triple<Boolean, Int, Int> {
        val density = ctx.resources.displayMetrics.density
        val (realW, realH) = currentDisplayBounds(ctx, wm)
        val isLand = realW > realH
        val estW = if (viewW > 0) viewW else (120f * density).roundToInt()
        val estH = if (viewH > 0) viewH else (30f * density).roundToInt()
        val maxX = (realW - estW).coerceAtLeast(0)
        val maxY = (realH - estH).coerceAtLeast(0)
        val rawX = if (isLand && savedLandscapeX != Int.MIN_VALUE) {
            savedLandscapeX
        } else if (!isLand && savedPortraitX != Int.MIN_VALUE) {
            savedPortraitX
        } else {
            (18f * density).roundToInt()
        }
        val rawY = if (isLand && savedLandscapeY != Int.MIN_VALUE) {
            savedLandscapeY
        } else if (!isLand && savedPortraitY != Int.MIN_VALUE) {
            savedPortraitY
        } else {
            (if (isLand) 14f else 42f).let { (it * density).roundToInt() }
        }
        return Triple(isLand, rawX.coerceIn(0, maxX), rawY.coerceIn(0, maxY))
    }

    private fun repositionHudForCurrentOrientation() {
        val ctx = appContext ?: return
        val view = hudView ?: return
        val lp = hudParams ?: return
        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        restoreLocalStateIfNeeded(ctx)
        val (_, targetX, targetY) = resolveTargetPosition(ctx, wm, view.width, view.height)
        if (lp.x != targetX || lp.y != targetY) {
            lp.x = targetX
            lp.y = targetY
            runCatching { wm.updateViewLayout(view, lp) }
        }
    }

    private fun showHudOverlay() {
        val ctx = appContext ?: return
        if (!enabled || !hudUserVisible || !inGameSession) return
        restoreLocalStateIfNeeded(ctx)
        if (hudView != null) {
            applyConfigToHud()
            repositionHudForCurrentOrientation()
            startPolling()
            return
        }

        val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val view = RogHudCanvasView(ctx).apply {
            onOrientationChangedCallback = {
                mainHandler.post { repositionHudForCurrentOrientation() }
            }
        }
        val (_, initX, initY) = resolveTargetPosition(ctx, wm, 0, 0)

        val baseFlags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL
        val finalFlags = if (touchThrough) {
            baseFlags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        } else {
            baseFlags
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            finalFlags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = initX
            y = initY
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            title = HUD_WINDOW_TITLE
        }

        installTouchDragAndDoubleTap(view, wm, lp)

        val added = runCatching {
            wm.addView(view, lp)
            true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "TYPE_APPLICATION_OVERLAY failed (${err.message}), trying fallback")
        }.getOrDefault(false)

        if (!added) {
            lp.type = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            val fallbackOk = runCatching {
                wm.addView(view, lp)
                true
            }.onFailure { err ->
                module.log(Log.ERROR, TAG, "Failed to attach ROG HUD overlay: ${err.message}")
            }.getOrDefault(false)
            if (!fallbackOk) return
        }

        hudView = view
        hudParams = lp
        applyConfigToHud()
        startPolling()
        updateSidebarToggleUi()
        // Re-sync position once the game finishes rotating portrait -> landscape during cold launch
        mainHandler.postDelayed({ repositionHudForCurrentOrientation() }, 450L)
        mainHandler.postDelayed({ repositionHudForCurrentOrientation() }, 1200L)
    }

    private fun applyConfigToHud() {
        val view = hudView ?: return
        val lp = hudParams
        val ctx = appContext
        if (lp != null && ctx != null) {
            val wantTouchThrough = touchThrough
            val hasFlag = (lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE) != 0
            if (wantTouchThrough != hasFlag) {
                lp.flags = if (wantTouchThrough) {
                    lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                } else {
                    lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
                }
                val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                runCatching { wm?.updateViewLayout(view, lp) }
            }
        }
        view.applyAppearance(
            style = hudStyle,
            theme = hudTheme,
            rgbSpeed = hudRgbSpeed,
            opacityPercent = hudOpacity,
            scalePercent = hudScale,
            powerUnit = powerUnit,
            showTime = showTime,
            showFps = showFps,
            showCpu = showCpu,
            showCpuFreq = showCpuFreq,
            showGpu = showGpu,
            showGpuFreq = showGpuFreq,
            showTemp = showTemp,
            showCpuTemp = showCpuTemp,
            showBattery = showBattery,
            showPower = showPower,
            showRam = showRam,
        )
        view.setRgbAnimationActive(screenInteractive && hudTheme == HookPreferences.ROG_THEME_RGB)
    }

    private fun removeHudOverlay() {
        stopPolling()
        val view = hudView
        val ctx = appContext
        hudView = null
        hudParams = null
        if (view != null && ctx != null) {
            view.setRgbAnimationActive(false)
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            runCatching { wm?.removeViewImmediate(view) }
        }
        updateSidebarToggleUi()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun installTouchDragAndDoubleTap(
        view: View,
        wm: WindowManager,
        lp: WindowManager.LayoutParams,
    ) {
        val touchSlop = ViewConfiguration.get(view.context).scaledTouchSlop
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        var lastTapMs = 0L

        view.setOnTouchListener { v, ev ->
            if (touchThrough) return@setOnTouchListener false
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = ev.rawX
                    downRawY = ev.rawY
                    startX = lp.x
                    startY = lp.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downRawX
                    val dy = ev.rawY - downRawY
                    if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                        dragging = true
                    }
                    if (dragging) {
                        val (realW, realH) = currentDisplayBounds(v.context, wm)
                        val maxX = (realW - v.width).coerceAtLeast(0)
                        val maxY = (realH - v.height).coerceAtLeast(0)
                        lp.x = (startX + dx.roundToInt()).coerceIn(0, maxX)
                        lp.y = (startY + dy.roundToInt()).coerceIn(0, maxY)
                        runCatching { wm.updateViewLayout(v, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val (realW, realH) = currentDisplayBounds(v.context, wm)
                        val isLand = realW > realH
                        if (isLand) {
                            savedLandscapeX = lp.x
                            savedLandscapeY = lp.y
                        } else {
                            savedPortraitX = lp.x
                            savedPortraitY = lp.y
                        }
                        persistPosition(isLand, lp.x, lp.y)
                    } else if (ev.actionMasked == MotionEvent.ACTION_UP) {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastTapMs <= 340L) {
                            lastTapMs = 0L
                            cycleHudStyle()
                        } else {
                            lastTapMs = now
                        }
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun ensureWorkerHandler(): Handler {
        val existing = workerHandler
        if (existing != null) return existing
        synchronized(this) {
            val again = workerHandler
            if (again != null) return again
            val t = HandlerThread("OriginHooks-RogHud").apply { start() }
            workerThread = t
            return Handler(t.looper).also { workerHandler = it }
        }
    }

    private fun startPolling() {
        val h = ensureWorkerHandler()
        h.removeCallbacks(pollRunnable)
        h.post(pollRunnable)
    }

    private fun stopPolling() {
        workerHandler?.removeCallbacks(pollRunnable)
    }

    fun cleanupForHotReload() {
        enabled = false
        hudUserVisible = false
        inGameSession = false
        localStateRestored = false
        batStatus = -1
        chargingSignPositive = null
        GameCubeSidebarInjector.unregister(rogTileProvider.id)
        mainHandler.removeCallbacksAndMessages(null)
        workerHandler?.removeCallbacksAndMessages(null)
        workerHandler = null
        runCatching { workerThread?.quitSafely() }
        workerThread = null
        runCatching { sfDumpExecutor?.shutdownNow() }
        sfDumpExecutor = null
        val ctx = appContext
        synchronized(this) {
            if (receiverRegistered && ctx != null) {
                runCatching { ctx.unregisterReceiver(screenAndBatteryReceiver) }
            }
            receiverRegistered = false
            if (gameModeObserverRegistered && ctx != null) {
                runCatching { ctx.contentResolver.unregisterContentObserver(gameModeObserver) }
            }
            gameModeObserverRegistered = false
        }
        val view = hudView
        hudView = null
        hudParams = null
        if (view != null && ctx != null) {
            mainHandler.post {
                val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
                runCatching { wm?.removeViewImmediate(view) }
            }
        }
    }

    private fun ensureReceiverRegistered(ctx: Context) {
        if (receiverRegistered) return
        synchronized(this) {
            if (receiverRegistered) return
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS)
                addAction(Intent.ACTION_BATTERY_CHANGED)
            }
            val sticky = runCatching {
                ctx.registerReceiver(screenAndBatteryReceiver, filter, Context.RECEIVER_EXPORTED)
            }.getOrNull()
            if (sticky != null) {
                updateBatteryFromIntent(sticky)
            }
            if (!gameModeObserverRegistered) {
                runCatching {
                    ctx.contentResolver.registerContentObserver(
                        android.provider.Settings.System.getUriFor("is_game_mode"),
                        false,
                        gameModeObserver,
                    )
                    gameModeObserverRegistered = true
                }
            }
            receiverRegistered = true
            mainHandler.post { handleGameModeFlagChanged(ctx) }
        }
    }

    private fun updateBatteryFromIntent(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
        if (level >= 0) {
            batLevel = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
        }
        val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
        if (rawTemp > 0) {
            batTempC = rawTemp / 10f
        }
        val rawVolt = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        if (rawVolt > 0) {
            batVoltageMv = if (rawVolt > 100_000) rawVolt / 1000 else rawVolt
        }
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)
        batStatus = status
        batFull = status == BatteryManager.BATTERY_STATUS_FULL
        batPlugged = plugged != 0
        batCharging = status == BatteryManager.BATTERY_STATUS_CHARGING || (batFull && batPlugged)
    }

    private fun resolveAccentColor(): Int = when (hudTheme) {
        HookPreferences.ROG_THEME_GREEN -> Color.parseColor("#00E676")
        HookPreferences.ROG_THEME_BLUE -> Color.parseColor("#38BDF8")
        HookPreferences.ROG_THEME_MINIMAL -> Color.parseColor("#F3F4F6")
        HookPreferences.ROG_THEME_RGB -> Color.parseColor("#FF2E93")
        else -> Color.parseColor("#FF2E4D")
    }

    // =========================================================================
    // Hardware Telemetry Collection (Background Thread, Zero Root)
    // =========================================================================

    private fun collectTelemetry(ctx: Context): TelemetrySnapshot {
        val fps = if (showFps || hudStyle == HookPreferences.ROG_STYLE_GRAPH) {
            measureRealFps(ctx)
        } else {
            0f
        }
        if (fps > 0f) {
            pushFpsSample(fps)
        }

        val timeStr = if (showTime) {
            java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(java.util.Date())
        } else {
            ""
        }
        val (cpuPct, cpuGhz) = if (showCpu || showCpuFreq) readCpuMetrics() else (0 to 0f)
        val (gpuPct, gpuMhz) = if (showGpu || showGpuFreq) readGpuMetrics() else (0 to 0)
        val cpuTemp = if (showCpuTemp) readCpuThermalTempC() else 0f
        val batTemp = if (showTemp) batTempC else 0f

        var powerW = 0f
        var currentMa = 0
        if (showPower) {
            val (w, ma) = readBatteryPower(ctx)
            powerW = w
            currentMa = ma
        }

        var ramPct = 0
        var ramUsedGb = 0f
        var ramTotalGb = 0f
        if (showRam) {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am != null) {
                val mi = ActivityManager.MemoryInfo()
                am.getMemoryInfo(mi)
                if (mi.totalMem > 0L) {
                    val used = (mi.totalMem - mi.availMem).coerceAtLeast(0L)
                    ramPct = ((used * 100f) / mi.totalMem).roundToInt().coerceIn(0, 100)
                    ramUsedGb = used / 1_073_741_824f
                    ramTotalGb = mi.totalMem / 1_073_741_824f
                }
            }
        }

        val refreshRate = runCatching {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.refreshRate ?: 60f
        }.getOrDefault(60f).coerceAtLeast(60f)

        return TelemetrySnapshot(
            timeText = timeStr,
            fps = fps,
            displayMaxFps = refreshRate,
            cpuPercent = cpuPct,
            cpuGhz = cpuGhz,
            gpuPercent = gpuPct,
            gpuMhz = gpuMhz,
            cpuTempC = cpuTemp,
            batTempC = batTemp,
            batteryPercent = batLevel.coerceAtLeast(0),
            batteryCharging = batCharging,
            powerWatts = powerW,
            currentMa = currentMa,
            ramPercent = ramPct,
            ramUsedGb = ramUsedGb,
            ramTotalGb = ramTotalGb,
        )
    }

    private fun pushFpsSample(fps: Float) {
        synchronized(fpsHistory) {
            fpsHistory[fpsHistoryHead] = fps
            fpsHistoryHead = (fpsHistoryHead + 1) % GRAPH_SAMPLES
            if (fpsHistoryCount < GRAPH_SAMPLES) fpsHistoryCount++
        }
    }

    private fun copyFpsHistory(): FloatArray {
        synchronized(fpsHistory) {
            val out = FloatArray(fpsHistoryCount)
            val start = if (fpsHistoryCount < GRAPH_SAMPLES) 0 else fpsHistoryHead
            for (i in 0 until fpsHistoryCount) {
                out[i] = fpsHistory[(start + i) % GRAPH_SAMPLES]
            }
            return out
        }
    }

    private fun measureRealFps(ctx: Context): Float {
        val now = SystemClock.elapsedRealtime()
        val pkg = resolveForegroundGamePkg(ctx)
        if (cachedSurfaceLayer.isEmpty() ||
            cachedSurfaceLayerPkg != pkg ||
            now - lastLayerScanMs > 5_000L
        ) {
            val found = discoverActiveGameLayer(pkg)
            if (found.isNotEmpty()) {
                cachedSurfaceLayer = found
                cachedSurfaceLayerPkg = pkg
                lastLayerScanMs = now
            } else {
                cachedSurfaceLayer = ""
                cachedSurfaceLayerPkg = pkg
                lastLayerScanMs = now
            }
        }

        if (cachedSurfaceLayer.isNotEmpty()) {
            val latencyOut = querySurfaceFlinger(arrayOf("--latency", cachedSurfaceLayer))
            if (latencyOut.isNotBlank()) {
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
                if (timestamps.isNotEmpty()) {
                    val nowNs = System.nanoTime()
                    val latest = timestamps.last()
                    if (nowNs - latest > 1_200_000_000L) {
                        lastLayerScanMs = 0L
                        return 0f
                    }
                    lastFrameVsyncNs = latest
                    val cutoff = nowNs - 1_000_000_000L
                    var count = 0
                    var earliestInWindow = latest
                    for (i in timestamps.lastIndex downTo 0) {
                        val t = timestamps[i]
                        if (t < cutoff) break
                        count++
                        earliestInWindow = t
                    }
                    val maxRefresh = readDisplayRefreshFallback(ctx)
                    if (count <= 1) return count.toFloat()
                    val spanNs = (latest - earliestInWindow).coerceAtLeast(1L)
                    val rawFps = if (
                        timestamps.size >= 115 ||
                        (earliestInWindow > nowNs - 900_000_000L && nowNs - latest < 120_000_000L && spanNs >= 150_000_000L)
                    ) {
                        ((count - 1).toDouble() * 1_000_000_000.0 / spanNs.toDouble()).toFloat()
                    } else {
                        count.toFloat()
                    }
                    return rawFps.coerceIn(0f, maxRefresh + 2f)
                } else {
                    cachedSurfaceLayer = ""
                    lastLayerScanMs = 0L
                }
            } else {
                cachedSurfaceLayer = ""
                lastLayerScanMs = 0L
            }
        }

        // Fallback 1: kernel sysfs measured FPS (Snapdragon sde-crtc / MediaTek fpsgo / Vivo RSC)
        val sysfsFps = readKernelMeasuredFps(ctx)
        if (sysfsFps >= 0f) return sysfsFps

        // Fallback 2: display refresh rate if every real FPS source is unavailable
        return readDisplayRefreshFallback(ctx)
    }

    @Suppress("DEPRECATION")
    private fun resolveForegroundGamePkg(ctx: Context): String {
        val known = currentGamePkg.ifEmpty { activeGamePkg }
        if (known.isNotEmpty() && !isNonGameSystemPackage(known)) return known
        return runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching ""
            val tasks = am.getRunningTasks(4)
            for (t in tasks) {
                val p = t.topActivity?.packageName.orEmpty()
                if (p.isNotEmpty() && p != FeatureRegistry.PKG_VIVO_GAMECUBE && !isNonGameSystemPackage(p)) {
                    return@runCatching p
                }
            }
            ""
        }.getOrDefault("")
    }

    private fun discoverActiveGameLayer(targetPkg: String): String {
        val listOut = querySurfaceFlinger(arrayOf("--list"))
        if (listOut.isBlank()) return ""

        val pkgCandidates = ArrayList<String>()
        val genericCandidates = ArrayList<String>()
        // Reverse so newest foreground layers (at the bottom of --list) are probed first
        val lines = listOut.lines()
        for (i in lines.lastIndex downTo 0) {
            val line = lines[i].trim()
            if (line.isEmpty()) continue
            if (line.contains(HUD_WINDOW_TITLE) ||
                line.contains("StatusBar") ||
                line.contains("NavigationBar") ||
                line.contains("EdgeGameModeView") ||
                line.contains("InputMethod") ||
                line.contains("Wallpaper") ||
                line.contains("ScreenDecor") ||
                line.contains("NotificationShade") ||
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
            if (targetPkg.isNotEmpty() && cleaned.contains(targetPkg)) {
                pkgCandidates.add(cleaned)
            } else if (
                cleaned.startsWith("SurfaceView[") ||
                cleaned.contains("SurfaceView - ") ||
                cleaned.contains("BLAST")
            ) {
                genericCandidates.add(cleaned)
            }
        }

        val candidates = if (pkgCandidates.isNotEmpty()) pkgCandidates else genericCandidates
        if (candidates.isEmpty()) return ""

        // Prefer SurfaceView/BLAST layers (games render on SurfaceView / BLASTBufferQueue)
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
        for (layer in prioritized.take(8)) {
            val out = querySurfaceFlinger(arrayOf("--latency", layer))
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
            if (validCount >= 2 && latestTs > bestLatest) {
                bestLatest = latestTs
                bestLayer = layer
            }
        }
        return bestLayer.ifEmpty { prioritized.firstOrNull().orEmpty() }
    }

    private fun querySurfaceFlinger(args: Array<String>): String {
        val viaBinder = dumpSurfaceFlingerBinder(args)
        if (viaBinder.isNotBlank()) return viaBinder
        return execDumpsysSurfaceFlingerDirect(args)
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun dumpSurfaceFlingerBinder(args: Array<String>): String {
        val sf = sfBinderCache ?: runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getDeclaredMethod("getService", String::class.java)
            (getService.invoke(null, "SurfaceFlinger") as? IBinder)?.also { sfBinderCache = it }
        }.getOrNull() ?: return ""

        val exec = sfDumpExecutor ?: synchronized(this) {
            sfDumpExecutor ?: Executors.newSingleThreadExecutor { r ->
                Thread(r, "OriginHooks-RogSfDump").apply { isDaemon = true }
            }.also { sfDumpExecutor = it }
        }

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

    private fun execDumpsysSurfaceFlingerDirect(args: Array<String>): String {
        return runCatching {
            val cmd = ArrayList<String>(args.size + 2).apply {
                add("/system/bin/dumpsys")
                add("SurfaceFlinger")
                addAll(args)
            }
            val proc = ProcessBuilder(cmd)
                .redirectErrorStream(false)
                .start()
            val sb = StringBuilder(4096)
            BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                var line = br.readLine()
                while (line != null && sb.length <= 262_144) {
                    sb.append(line).append('\n')
                    line = br.readLine()
                }
            }
            proc.destroy()
            sb.toString()
        }.getOrDefault("")
    }

    private fun readKernelMeasuredFps(ctx: Context): Float {
        val maxRefresh = readDisplayRefreshFallback(ctx)
        // Qualcomm Snapdragon DRM measured_fps (e.g. "fps: 119.8 duration:1001.2ms frame_count:120")
        val qcomNodes = arrayOf(
            "/sys/class/drm/sde-crtc-0/measured_fps",
            "/sys/class/drm/sde-crtc-1/measured_fps",
            "/sys/class/graphics/fb0/measured_fps",
        )
        for (path in qcomNodes) {
            val line = readFirstLine(path) ?: continue
            val m = Regex("fps\\s*[:=]\\s*([0-9]+(?:\\.[0-9]+)?)", RegexOption.IGNORE_CASE).find(line)
                ?: Regex("^([0-9]+(?:\\.[0-9]+)?)").find(line)
            val v = m?.groupValues?.getOrNull(1)?.toFloatOrNull()
            if (v != null && v >= 0f) {
                return v.coerceIn(0f, maxRefresh + 2f)
            }
        }
        // Vivo RSC FAS / MediaTek FPSGO fallback
        val fasFps = readFirstLine("/sys/rsc/fas/fps")?.let {
            Regex("([0-9]+(?:\\.[0-9]+)?)").find(it)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        }
        if (fasFps != null && fasFps > 0f) {
            return fasFps.coerceIn(0f, maxRefresh + 2f)
        }
        return -1f
    }

    private fun readDisplayRefreshFallback(ctx: Context): Float {
        return runCatching {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.refreshRate ?: 60f
        }.getOrDefault(60f).coerceIn(30f, 165f)
    }

    private fun readCpuMetrics(): Pair<Int, Float> {
        val coreCount = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
        if (cachedCpuMaxFreqs == null || cachedCpuMaxFreqs!!.size != coreCount) {
            cachedCpuMaxFreqs = IntArray(coreCount) { i ->
                readFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq")
                    .takeIf { it > 0 }
                    ?: readFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_max_freq")
            }
        }
        val maxArr = cachedCpuMaxFreqs!!
        var curMaxKhz = 0
        var curSum = 0L
        var maxSum = 0L
        for (i in 0 until coreCount) {
            val cur = readFirstLineInt("/sys/devices/system/cpu/cpu$i/cpufreq/scaling_cur_freq")
            if (cur > 0) {
                if (cur > curMaxKhz) curMaxKhz = cur
                val mx = maxArr[i].coerceAtLeast(cur)
                curSum += cur
                maxSum += mx
            }
        }
        val ghz = curMaxKhz / 1_000_000f

        // Prefer real /proc/stat delta CPU usage when readable in GameCube process
        val statPct = readProcStatCpuPercent()
        val pct = if (statPct >= 0) {
            statPct
        } else if (maxSum > 0L) {
            ((curSum * 100f) / maxSum).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        return pct to ghz
    }

    private fun readProcStatCpuPercent(): Int {
        val line = readFirstLine("/proc/stat") ?: return -1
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

    private fun readGpuMetrics(): Pair<Int, Int> {
        // 1. Qualcomm Adreno (kgsl-3d0)
        val qcomBusy = readFirstLine("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
        if (!qcomBusy.isNullOrEmpty()) {
            val pct = qcomBusy.replace("%", "").trim().toFloatOrNull()?.roundToInt()?.coerceIn(0, 100) ?: 0
            val clkHz = readFirstLineLong("/sys/class/kgsl/kgsl-3d0/gpuclk")
            val mhz = when {
                clkHz > 1_000_000L -> (clkHz / 1_000_000L).toInt()
                clkHz > 1_000L -> (clkHz / 1_000L).toInt()
                else -> readFirstLineInt("/sys/class/kgsl/kgsl-3d0/clock_mhz").coerceAtLeast(0)
            }
            return pct to mhz
        }

        // 2. MediaTek Dimensity (GED / Mali / gpufreqv2)
        val mtkGed = readFirstLine("/sys/kernel/ged/hal/gpu_utilization")
        if (!mtkGed.isNullOrEmpty()) {
            val firstToken = mtkGed.trim().split(' ').firstOrNull()?.toFloatOrNull()
            if (firstToken != null) {
                val mhz = readMtkGpuMhz()
                return firstToken.roundToInt().coerceIn(0, 100) to mhz
            }
        }
        val mtkMali = readFirstLine("/proc/mtk_mali/utilization")
            ?: readFirstLine("/proc/mtk_mali/gpu_utilization")
            ?: readFirstLine("/proc/mali/utilization")
        if (!mtkMali.isNullOrEmpty()) {
            val num = Regex("\\d+").find(mtkMali)?.value?.toIntOrNull()
            if (num != null) {
                return num.coerceIn(0, 100) to readMtkGpuMhz()
            }
        }
        return 0 to 0
    }

    private fun readMtkGpuMhz(): Int {
        val status = readWholeShortFile("/proc/gpufreqv2/gpufreq_status")
        if (status.isNotEmpty()) {
            val match = Regex("Freq\\s*[:=]\\s*(\\d+)").find(status)
            val khz = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (khz != null && khz > 0) {
                return if (khz > 10_000) khz / 1000 else khz
            }
        }
        val varDump = readWholeShortFile("/proc/gpufreq/gpufreq_var_dump")
        if (varDump.isNotEmpty()) {
            val match = Regex("freq\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE).find(varDump)
            val khz = match?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (khz != null && khz > 0) {
                return if (khz > 10_000) khz / 1000 else khz
            }
        }
        return 0
    }

    private fun readCpuThermalTempC(): Float {
        if (!thermalScanned) {
            thermalScanned = true
            cachedCpuThermalPath = findCpuThermalZonePath()
        }
        val path = cachedCpuThermalPath ?: return 0f
        val raw = readFirstLineInt(path)
        if (raw <= 0) return 0f
        val c = when {
            raw > 1000 -> raw / 1000f
            raw > 200 -> raw / 10f
            else -> raw.toFloat()
        }
        return if (c in 10f..110f) c else 0f
    }

    private fun findCpuThermalZonePath(): String? {
        val dir = File("/sys/class/thermal")
        val zones = dir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
        var fallback: String? = null
        for (z in zones.sortedBy { it.name }) {
            val type = readFirstLine(File(z, "type").absolutePath)?.lowercase(Locale.US) ?: continue
            val tempPath = File(z, "temp").absolutePath
            val sample = readFirstLineInt(tempPath)
            if (sample <= 0) continue
            if (type.startsWith("cpu-0") || type.contains("cpuss") || type.contains("mtktscpu")) {
                return tempPath
            }
            if (fallback == null && (type.contains("cpu") || type.contains("soc") || type.contains("tsens") || type.contains("skin"))) {
                fallback = tempPath
            }
        }
        return fallback
    }

    private fun readBatteryPower(ctx: Context): Pair<Float, Int> {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return (0f to 0)
        val rawNow = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrDefault(0)
        if (rawNow == 0 || rawNow == Int.MIN_VALUE) return (0f to 0)
        // Android Health HAL / BatteryManager.BATTERY_PROPERTY_CURRENT_NOW always reports in µA
        // on API 29+ (OriginOS 5 & 6). Never skip /1000 for small values like -7000 µA (-7 mA)
        // during bypass charging or trickle charging.
        val absMaDouble = abs(rawNow.toLong()) / 1000.0
        val absMa = absMaDouble.roundToInt()
        if (absMa == 0) return (0f to 0)
        if (batFull && batPlugged && absMa < 5) return (0f to 0)
        // Auto-calibrate kernel current sign polarity ONLY when genuinely unplugged and
        // discharging. Never calibrate from plugged+CHARGING because hardware bypass charge
        // (disable_charge=1) reports status=CHARGING while discharging under load.
        // Default follows AOSP Health HAL spec: positive = charging, negative = discharging.
        if (!batPlugged && batStatus == BatteryManager.BATTERY_STATUS_DISCHARGING && absMa >= 50) {
            chargingSignPositive = rawNow < 0
        }
        val posMeansCharging = chargingSignPositive ?: true
        val isReceivingCharge = when {
            !batPlugged -> false
            batStatus == BatteryManager.BATTERY_STATUS_DISCHARGING ||
                batStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
            else -> if (posMeansCharging) rawNow > 0 else rawNow < 0
        }
        val signedMa = if (isReceivingCharge) absMa else -absMa
        val (effectiveVoltageMv, _) = VivoBatteryPowerHelper.resolveEffectiveVoltage(
            context = ctx,
            rawIntentVoltageMv = batVoltageMv,
            batteryLevelPct = batLevel,
        )
        val voltV = if (effectiveVoltageMv > 0) effectiveVoltageMv / 1000f else 3.85f
        val signedMaPrecise = if (isReceivingCharge) absMaDouble.toFloat() else -absMaDouble.toFloat()
        val watts = (signedMaPrecise / 1000f) * voltV
        return watts to signedMa
    }

    private fun readFirstLine(path: String): String? = runCatching {
        BufferedReader(FileReader(path)).use { it.readLine()?.trim() }
    }.getOrNull()

    private fun readWholeShortFile(path: String): String = runCatching {
        BufferedReader(FileReader(path)).use { br ->
            val sb = StringBuilder(512)
            var line = br.readLine()
            var n = 0
            while (line != null && n < 24) {
                sb.append(line).append('\n')
                line = br.readLine()
                n++
            }
            sb.toString()
        }
    }.getOrDefault("")

    private fun readFirstLineInt(path: String): Int =
        readFirstLine(path)?.toIntOrNull() ?: 0

    private fun readFirstLineLong(path: String): Long =
        readFirstLine(path)?.toLongOrNull() ?: 0L

    private data class TelemetrySnapshot(
        val timeText: String = "",
        val fps: Float = 0f,
        val displayMaxFps: Float = 60f,
        val cpuPercent: Int = 0,
        val cpuGhz: Float = 0f,
        val gpuPercent: Int = 0,
        val gpuMhz: Int = 0,
        val cpuTempC: Float = 0f,
        val batTempC: Float = 0f,
        val batteryPercent: Int = 0,
        val batteryCharging: Boolean = false,
        val powerWatts: Float = 0f,
        val currentMa: Int = 0,
        val ramPercent: Int = 0,
        val ramUsedGb: Float = 0f,
        val ramTotalGb: Float = 0f,
    )

    // =========================================================================
    // Custom ROG Game Genie Style Canvas Floating HUD View
    // =========================================================================

    private class RogHudCanvasView(context: Context) : View(context) {
        private val density = context.resources.displayMetrics.density
        private val scaledDensity = context.resources.displayMetrics.scaledDensity
        var onOrientationChangedCallback: (() -> Unit)? = null

        override fun onConfigurationChanged(newConfig: Configuration?) {
            super.onConfigurationChanged(newConfig)
            onOrientationChangedCallback?.invoke()
        }

        private var style: String = HookPreferences.ROG_STYLE_COMPACT
        private var theme: String = HookPreferences.ROG_THEME_RED
        private var rgbSpeed: Int = 5
        private var opacityPercent: Int = 78
        private var scalePercent: Int = 100
        private var powerUnit: String = HookPreferences.ROG_POWER_UNIT_W
        private var showTime: Boolean = false
        private var showFps: Boolean = true
        private var showCpu: Boolean = true
        private var showCpuFreq: Boolean = false
        private var showGpu: Boolean = true
        private var showGpuFreq: Boolean = false
        private var showTemp: Boolean = true
        private var showCpuTemp: Boolean = false
        private var showBattery: Boolean = true
        private var showPower: Boolean = true
        private var showRam: Boolean = false

        private var data: TelemetrySnapshot = TelemetrySnapshot()
        private var history: FloatArray = FloatArray(0)

        private var rgbRunning: Boolean = false
        private var rgbAccumPhase: Float = 0f
        private var rgbLastFrameMs: Long = 0L
        private var liveTimeText: String = ""
        private val liveTimeFmt = java.text.SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        private val clockTickRunnable = object : Runnable {
            override fun run() {
                if (!showTime || !isAttachedToWindow) return
                liveTimeText = liveTimeFmt.format(java.util.Date())
                invalidate()
                val delay = (1000L - (System.currentTimeMillis() % 1000L)).coerceIn(50L, 1000L)
                postDelayed(this, delay)
            }
        }
        private val rgbTickRunnable = object : Runnable {
            override fun run() {
                if (!rgbRunning || !isAttachedToWindow) {
                    rgbLastFrameMs = 0L
                    return
                }
                val nowMs = SystemClock.uptimeMillis()
                val prev = rgbLastFrameMs
                if (prev == 0L) {
                    rgbLastFrameMs = nowMs
                } else {
                    val deltaMs = nowMs - prev
                    if (deltaMs >= 15L) {
                        val dtSec = deltaMs.coerceIn(1L, 120L) / 1000f
                        val cycleSec = (10.0f - rgbSpeed.coerceIn(1, 10) * 0.9f).coerceIn(1.0f, 9.5f)
                        rgbAccumPhase = (rgbAccumPhase + dtSec / cycleSec) % 1f
                        rgbLastFrameMs = nowMs
                        invalidate()
                    }
                }
                postOnAnimation(this)
            }
        }

        private val bgPath = Path()
        private val graphFillPath = Path()
        private val graphLinePath = Path()
        private val barRect = RectF()

        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            color = Color.parseColor("#33FFFFFF")
        }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            color = Color.parseColor("#9CA3AF")
        }
        private val valuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            color = Color.WHITE
            fontFeatureSettings = "tnum"
        }
        private val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT
            color = Color.parseColor("#CBD5E1")
            fontFeatureSettings = "tnum"
        }
        private val bigFpsPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.DEFAULT_BOLD
            color = Color.parseColor("#00E676")
            fontFeatureSettings = "tnum"
        }
        private val graphLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val graphFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val barTrackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#2AFFFFFF")
        }

        private fun dp(v: Float): Float = v * density * (scalePercent / 100f)
        private fun sp(v: Float): Float = v * scaledDensity * (scalePercent / 100f)

        fun applyAppearance(
            style: String,
            theme: String,
            rgbSpeed: Int,
            opacityPercent: Int,
            scalePercent: Int,
            powerUnit: String,
            showTime: Boolean,
            showFps: Boolean,
            showCpu: Boolean,
            showCpuFreq: Boolean,
            showGpu: Boolean,
            showGpuFreq: Boolean,
            showTemp: Boolean,
            showCpuTemp: Boolean,
            showBattery: Boolean,
            showPower: Boolean,
            showRam: Boolean,
        ) {
            this.style = style
            this.theme = theme
            this.rgbSpeed = rgbSpeed.coerceIn(1, 10)
            this.opacityPercent = opacityPercent.coerceIn(20, 95)
            this.scalePercent = scalePercent.coerceIn(30, 130)
            this.powerUnit = powerUnit
            this.showTime = showTime
            this.showFps = showFps
            this.showCpu = showCpu
            this.showCpuFreq = showCpuFreq
            this.showGpu = showGpu
            this.showGpuFreq = showGpuFreq
            this.showTemp = showTemp
            this.showCpuTemp = showCpuTemp
            this.showBattery = showBattery
            this.showPower = showPower
            this.showRam = showRam
            syncClockTicker()
            requestLayout()
            invalidate()
        }

        private fun syncClockTicker() {
            removeCallbacks(clockTickRunnable)
            if (showTime && isAttachedToWindow) {
                liveTimeText = liveTimeFmt.format(java.util.Date())
                val delay = (1000L - (System.currentTimeMillis() % 1000L)).coerceIn(50L, 1000L)
                postDelayed(clockTickRunnable, delay)
            }
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            syncClockTicker()
        }

        fun updateSnapshot(newData: TelemetrySnapshot, newHistory: FloatArray) {
            data = newData
            history = newHistory
            if (style == HookPreferences.ROG_STYLE_COMPACT) {
                requestLayout()
            }
            invalidate()
        }

        fun setRgbAnimationActive(active: Boolean) {
            if (rgbRunning == active) return
            rgbRunning = active
            removeCallbacks(rgbTickRunnable)
            rgbLastFrameMs = 0L
            if (active) {
                postOnAnimation(rgbTickRunnable)
            }
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            rgbRunning = false
            removeCallbacks(rgbTickRunnable)
            removeCallbacks(clockTickRunnable)
        }

        private fun accentColor(): Int = when (theme) {
            HookPreferences.ROG_THEME_GREEN -> Color.parseColor("#00E676")
            HookPreferences.ROG_THEME_BLUE -> Color.parseColor("#38BDF8")
            HookPreferences.ROG_THEME_MINIMAL -> Color.parseColor("#E5E7EB")
            HookPreferences.ROG_THEME_RGB -> Color.parseColor("#FF2E93")
            else -> Color.parseColor("#FF2E4D")
        }

        private fun fpsColor(fps: Float): Int = when {
            fps <= 0f -> Color.parseColor("#9CA3AF")
            fps >= 55f -> Color.parseColor("#00E676")
            fps >= 35f -> Color.parseColor("#FBBF24")
            else -> Color.parseColor("#FF3B5C")
        }

        private fun tempColor(tempC: Float): Int = when {
            tempC >= 46f -> Color.parseColor("#FF3B5C")
            tempC >= 41f -> Color.parseColor("#FBBF24")
            else -> Color.parseColor("#38BDF8")
        }

        private fun loadColor(pct: Int): Int = when {
            pct >= 85 -> Color.parseColor("#FF3B5C")
            pct >= 60 -> Color.parseColor("#FBBF24")
            else -> accentColor()
        }

        private fun formatPower(): String {
            return if (powerUnit == HookPreferences.ROG_POWER_UNIT_MA) {
                if (data.currentMa == 0) "" else {
                    val sign = if (data.currentMa > 0) "+" else ""
                    "$sign${data.currentMa}mA"
                }
            } else {
                if (abs(data.powerWatts) < 0.1f) "" else {
                    val sign = if (data.powerWatts > 0f) "+" else ""
                    String.format(Locale.US, "%s%.1fW", sign, data.powerWatts)
                }
            }
        }

        private fun currentClockText(): String = liveTimeText.ifEmpty { data.timeText }

        private fun buildCompactItems(): List<Triple<String, String, Int>> {
            val items = ArrayList<Triple<String, String, Int>>(11)
            val clockTxt = currentClockText()
            if (showTime && clockTxt.isNotEmpty()) {
                items.add(Triple("", clockTxt, Color.WHITE))
            }
            if (showFps) {
                val txt = if (data.fps > 0.5f) "${data.fps.roundToInt()}" else "--"
                items.add(Triple("FPS", txt, fpsColor(data.fps)))
            }
            if (showCpu) {
                items.add(Triple("CPU", "${data.cpuPercent}%", Color.WHITE))
            }
            if (showCpuFreq) {
                val txt = if (data.cpuGhz > 0.1f) String.format(Locale.US, "%.2fG", data.cpuGhz) else "--"
                items.add(Triple(if (showCpu) "CLK" else "CPU", txt, Color(0xFFE2E8F0.toInt())))
            }
            if (showGpu) {
                items.add(Triple("GPU", "${data.gpuPercent}%", Color.WHITE))
            }
            if (showGpuFreq) {
                val txt = if (data.gpuMhz > 0) "${data.gpuMhz}M" else "--"
                items.add(Triple(if (showGpu) "GCLK" else "GPU", txt, Color(0xFFE2E8F0.toInt())))
            }
            if (showTemp) {
                val txt = if (data.batTempC > 0f) String.format(Locale.US, "%.1f°", data.batTempC) else "--"
                items.add(Triple(if (showCpuTemp) "BAT°" else "TEMP", txt, tempColor(data.batTempC)))
            }
            if (showCpuTemp) {
                val txt = if (data.cpuTempC > 0f) String.format(Locale.US, "%.0f°", data.cpuTempC) else "--"
                items.add(Triple("CPU°", txt, tempColor(data.cpuTempC)))
            }
            if (showBattery) {
                val bolt = if (data.batteryCharging) "⚡" else ""
                items.add(Triple("BAT", "$bolt${data.batteryPercent}%", if (data.batteryCharging) Color.parseColor("#00E676") else Color.WHITE))
            }
            if (showPower) {
                val pwr = formatPower()
                val txt = if (pwr.isNotEmpty()) pwr else "0"
                val pwrCharging = data.currentMa > 0
                val bolt = if (pwrCharging && pwr.isNotEmpty()) "⚡" else ""
                items.add(Triple("PWR", "$bolt$txt", if (pwrCharging) Color.parseColor("#00E676") else Color.WHITE))
            }
            if (showRam) {
                items.add(Triple("RAM", "${data.ramPercent}%", Color.WHITE))
            }
            if (items.isEmpty()) {
                val txt = if (data.fps > 0.5f) "${data.fps.roundToInt()}" else "--"
                items.add(Triple("FPS", txt, fpsColor(data.fps)))
            }
            return items
        }

        private fun Color(argb: Int): Int = argb

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            when (style) {
                HookPreferences.ROG_STYLE_DETAILED -> {
                    val rows = countDetailedRows().coerceAtLeast(1)
                    val w = dp(194f).roundToInt()
                    val h = (dp(22f) + rows * dp(23f) + dp(8f)).roundToInt()
                    setMeasuredDimension(w, h)
                }
                HookPreferences.ROG_STYLE_GRAPH -> {
                    val w = dp(218f).roundToInt()
                    val h = dp(82f).roundToInt()
                    setMeasuredDimension(w, h)
                }
                else -> {
                    labelPaint.textSize = sp(8.5f)
                    valuePaint.textSize = sp(11.5f)
                    val items = buildCompactItems()
                    var totalW = dp(16f)
                    for ((i, item) in items.withIndex()) {
                        val lblW = if (item.first.isNotEmpty()) labelPaint.measureText(item.first) + dp(3.5f) else 0f
                        totalW += lblW + valuePaint.measureText(item.second)
                        if (i < items.lastIndex) totalW += dp(13f)
                    }
                    val h = dp(26f).roundToInt()
                    setMeasuredDimension(totalW.roundToInt().coerceAtLeast(dp(64f).roundToInt()), h)
                }
            }
        }

        private fun countDetailedRows(): Int {
            var r = 0
            if (showTime) r++
            if (showFps) r++
            if (showCpu) r++
            if (showCpuFreq) r++
            if (showGpu) r++
            if (showGpuFreq) r++
            if (showTemp) r++
            if (showCpuTemp) r++
            if (showBattery) r++
            if (showPower) r++
            if (showRam) r++
            return r
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            drawRogFrame(canvas, w, h)

            when (style) {
                HookPreferences.ROG_STYLE_DETAILED -> drawDetailedMode(canvas, w, h)
                HookPreferences.ROG_STYLE_GRAPH -> drawGraphMode(canvas, w, h)
                else -> drawCompactMode(canvas, w, h)
            }
        }

        private fun drawRogFrame(canvas: Canvas, w: Float, h: Float) {
            val cut = dp(6f)
            bgPath.reset()
            bgPath.moveTo(cut, 0f)
            bgPath.lineTo(w, 0f)
            bgPath.lineTo(w, h - cut)
            bgPath.lineTo(w - cut, h)
            bgPath.lineTo(0f, h)
            bgPath.lineTo(0f, cut)
            bgPath.close()

            val alpha = (opacityPercent * 255 / 100).coerceIn(50, 245)
            bgPaint.color = Color.argb(alpha, 12, 14, 20)
            canvas.drawPath(bgPath, bgPaint)

            if (theme == HookPreferences.ROG_THEME_RGB) {
                val waveW = density * 260f
                val shiftPx = rgbAccumPhase * waveW
                val shader = LinearGradient(
                    shiftPx, 0f, shiftPx + waveW, 0f,
                    RGB_COLORS, null, Shader.TileMode.REPEAT,
                )
                borderPaint.shader = shader
                accentPaint.shader = shader
            } else {
                borderPaint.shader = null
                accentPaint.shader = null
                val ac = accentColor()
                borderPaint.color = Color.argb(170, Color.red(ac), Color.green(ac), Color.blue(ac))
                accentPaint.color = ac
            }

            borderPaint.strokeWidth = dp(1.2f)
            canvas.drawPath(bgPath, borderPaint)

            // Signature ROG neon accent bar along the left edge
            val stripW = dp(2.6f)
            canvas.drawRect(0f, cut + dp(1f), stripW, h - dp(3f), accentPaint)
        }

        private fun drawCompactMode(canvas: Canvas, w: Float, h: Float) {
            labelPaint.textSize = sp(8.5f)
            valuePaint.textSize = sp(11.5f)
            dividerPaint.strokeWidth = dp(0.9f)

            val items = buildCompactItems()
            var x = dp(9f)
            val valBaseline = h / 2f - (valuePaint.descent() + valuePaint.ascent()) / 2f
            val lblBaseline = valBaseline

            for ((i, item) in items.withIndex()) {
                val (lbl, value, color) = item
                if (lbl.isNotEmpty()) {
                    labelPaint.color = if (lbl == "FPS") accentColor() else Color.parseColor("#9CA3AF")
                    canvas.drawText(lbl, x, lblBaseline, labelPaint)
                    x += labelPaint.measureText(lbl) + dp(3.5f)
                }

                valuePaint.color = color
                canvas.drawText(value, x, valBaseline, valuePaint)
                x += valuePaint.measureText(value)

                if (i < items.lastIndex) {
                    val divX = x + dp(6.5f)
                    canvas.drawLine(divX, dp(6f), divX, h - dp(6f), dividerPaint)
                    x += dp(13f)
                }
            }
        }

        private fun drawDetailedMode(canvas: Canvas, w: Float, h: Float) {
            val padL = dp(10f)
            val padR = dp(9f)
            var y = dp(15f)

            // Header
            labelPaint.textSize = sp(8.5f)
            labelPaint.color = accentColor()
            canvas.drawText("ROG REAL-TIME", padL, y, labelPaint)

            subPaint.textSize = sp(8f)
            val hzTxt = "${data.displayMaxFps.roundToInt()}Hz"
            canvas.drawText(hzTxt, w - padR - subPaint.measureText(hzTxt), y, subPaint)

            y += dp(5f)
            dividerPaint.strokeWidth = dp(0.8f)
            canvas.drawLine(padL, y, w - padR, y, dividerPaint)
            y += dp(15f)

            val rowStep = dp(23f)
            labelPaint.textSize = sp(9.5f)
            valuePaint.textSize = sp(11f)
            subPaint.textSize = sp(8.5f)

            fun drawRow(
                label: String,
                primary: String,
                secondary: String,
                primaryColor: Int,
                barFraction: Float?,
                barColor: Int,
            ) {
                labelPaint.color = Color.parseColor("#9CA3AF")
                canvas.drawText(label, padL, y, labelPaint)

                valuePaint.color = primaryColor
                val valW = valuePaint.measureText(primary)
                val secW = if (secondary.isNotEmpty()) subPaint.measureText(secondary) + dp(4f) else 0f
                canvas.drawText(primary, w - padR - secW - valW, y, valuePaint)
                if (secondary.isNotEmpty()) {
                    canvas.drawText(secondary, w - padR - subPaint.measureText(secondary), y, subPaint)
                }

                if (barFraction != null) {
                    val barY = y + dp(4f)
                    val barH = dp(2.4f)
                    val barW = w - padL - padR
                    barRect.set(padL, barY, padL + barW, barY + barH)
                    canvas.drawRoundRect(barRect, barH, barH, barTrackPaint)
                    val filledW = (barW * barFraction.coerceIn(0f, 1f)).coerceAtLeast(dp(2f))
                    barRect.set(padL, barY, padL + filledW, barY + barH)
                    accentPaint.shader = null
                    accentPaint.color = barColor
                    canvas.drawRoundRect(barRect, barH, barH, accentPaint)
                }
                y += rowStep
            }

            if (showTime) {
                drawRow("TIME", currentClockText().ifEmpty { "--:--:--" }, "", Color.WHITE, null, accentColor())
            }
            if (showFps) {
                val fTxt = if (data.fps > 0.5f) "${data.fps.roundToInt()} FPS" else "-- FPS"
                val frac = (data.fps / data.displayMaxFps.coerceAtLeast(60f)).coerceIn(0f, 1f)
                drawRow("FPS", fTxt, "", fpsColor(data.fps), frac, fpsColor(data.fps))
            }
            if (showCpu) {
                drawRow("CPU", "${data.cpuPercent}%", "", Color.WHITE, data.cpuPercent / 100f, loadColor(data.cpuPercent))
            }
            if (showCpuFreq) {
                val ghz = if (data.cpuGhz > 0.1f) String.format(Locale.US, "%.2f GHz", data.cpuGhz) else "--"
                drawRow("CPU CLK", ghz, "", Color.WHITE, null, accentColor())
            }
            if (showGpu) {
                drawRow("GPU", "${data.gpuPercent}%", "", Color.WHITE, data.gpuPercent / 100f, loadColor(data.gpuPercent))
            }
            if (showGpuFreq) {
                val mhz = if (data.gpuMhz > 0) "${data.gpuMhz} MHz" else "--"
                drawRow("GPU CLK", mhz, "", Color.WHITE, null, accentColor())
            }
            if (showTemp) {
                val pTxt = if (data.batTempC > 0f) String.format(Locale.US, "%.1f°C", data.batTempC) else "--"
                drawRow("BAT °C", pTxt, "", tempColor(data.batTempC), null, tempColor(data.batTempC))
            }
            if (showCpuTemp) {
                val cTxt = if (data.cpuTempC > 0f) String.format(Locale.US, "%.0f°C", data.cpuTempC) else "--"
                drawRow("CPU °C", cTxt, "", tempColor(data.cpuTempC), null, tempColor(data.cpuTempC))
            }
            if (showBattery) {
                val bolt = if (data.batteryCharging) "⚡" else ""
                drawRow(
                    "BAT",
                    "$bolt${data.batteryPercent}%",
                    "",
                    if (data.batteryCharging) Color.parseColor("#00E676") else Color.WHITE,
                    data.batteryPercent / 100f,
                    if (data.batteryPercent <= 20) Color.parseColor("#FF3B5C") else Color.parseColor("#00E676"),
                )
            }
            if (showPower) {
                val pwr = formatPower()
                val pwrCharging = data.currentMa > 0
                val bolt = if (pwrCharging && pwr.isNotEmpty()) "⚡" else ""
                drawRow(
                    "POWER",
                    if (pwr.isNotEmpty()) "$bolt$pwr" else "0",
                    "",
                    if (pwrCharging) Color.parseColor("#00E676") else Color.WHITE,
                    null,
                    accentColor(),
                )
            }
            if (showRam) {
                val gb = if (data.ramTotalGb > 0f) {
                    String.format(Locale.US, "%.1f/%.0fG", data.ramUsedGb, data.ramTotalGb)
                } else ""
                drawRow("RAM", "${data.ramPercent}%", gb, Color.WHITE, data.ramPercent / 100f, loadColor(data.ramPercent))
            }
        }

        private fun drawGraphMode(canvas: Canvas, w: Float, h: Float) {
            val padL = dp(10f)
            val padR = dp(9f)
            val topAreaH = dp(52f)

            // Big FPS readout on top-left
            val fpsCol = fpsColor(data.fps)
            bigFpsPaint.textSize = sp(22f)
            bigFpsPaint.color = fpsCol
            val fpsText = if (data.fps > 0.5f) "${data.fps.roundToInt()}" else "--"
            canvas.drawText(fpsText, padL, dp(29f), bigFpsPaint)

            labelPaint.textSize = sp(8.5f)
            labelPaint.color = accentColor()
            canvas.drawText("FPS", padL, dp(42f), labelPaint)

            // Real-time FPS line graph on top-right
            val gLeft = padL + dp(46f)
            val gRight = w - padR
            val gTop = dp(9f)
            val gBottom = topAreaH - dp(4f)
            val gW = (gRight - gLeft).coerceAtLeast(dp(40f))
            val gH = (gBottom - gTop).coerceAtLeast(dp(20f))

            // Subtle reference guide lines (top & mid)
            dividerPaint.strokeWidth = dp(0.7f)
            canvas.drawLine(gLeft, gTop, gRight, gTop, dividerPaint)
            canvas.drawLine(gLeft, gTop + gH / 2f, gRight, gTop + gH / 2f, dividerPaint)
            canvas.drawLine(gLeft, gBottom, gRight, gBottom, dividerPaint)

            val maxScale = max(data.displayMaxFps, 60f)
            val pts = history
            if (pts.size >= 2) {
                graphLinePath.reset()
                graphFillPath.reset()
                val stepX = gW / (GRAPH_SAMPLES - 1).coerceAtLeast(1)
                val offsetIndex = GRAPH_SAMPLES - pts.size
                for (i in pts.indices) {
                    val px = gLeft + (offsetIndex + i) * stepX
                    val ratio = (pts[i] / maxScale).coerceIn(0f, 1f)
                    val py = gBottom - ratio * gH
                    if (i == 0) {
                        graphLinePath.moveTo(px, py)
                        graphFillPath.moveTo(px, gBottom)
                        graphFillPath.lineTo(px, py)
                    } else {
                        graphLinePath.lineTo(px, py)
                        graphFillPath.lineTo(px, py)
                    }
                }
                val lastX = gLeft + (offsetIndex + pts.lastIndex) * stepX
                graphFillPath.lineTo(lastX, gBottom)
                graphFillPath.close()

                graphFillPaint.shader = LinearGradient(
                    0f, gTop, 0f, gBottom,
                    Color.argb(95, Color.red(fpsCol), Color.green(fpsCol), Color.blue(fpsCol)),
                    Color.argb(8, Color.red(fpsCol), Color.green(fpsCol), Color.blue(fpsCol)),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawPath(graphFillPath, graphFillPaint)

                graphLinePaint.strokeWidth = dp(1.8f)
                graphLinePaint.color = fpsCol
                canvas.drawPath(graphLinePath, graphLinePaint)
            }

            // Bottom compact telemetry strip
            dividerPaint.strokeWidth = dp(0.8f)
            canvas.drawLine(padL, topAreaH + dp(2f), w - padR, topAreaH + dp(2f), dividerPaint)

            val stripY = h - dp(9f)
            valuePaint.textSize = sp(9.5f)
            val parts = ArrayList<Pair<String, Int>>(8)
            val clockTxt = currentClockText()
            if (showTime && clockTxt.isNotEmpty()) parts.add(clockTxt to Color.WHITE)
            if (showCpu) parts.add("C:${data.cpuPercent}%" to Color.WHITE)
            if (showCpuFreq && data.cpuGhz > 0.1f) parts.add(String.format(Locale.US, "%.1fG", data.cpuGhz) to Color.parseColor("#CBD5E1"))
            if (showGpu) parts.add("G:${data.gpuPercent}%" to Color.WHITE)
            if (showGpuFreq && data.gpuMhz > 0) parts.add("${data.gpuMhz}M" to Color.parseColor("#CBD5E1"))
            if (showTemp && data.batTempC > 0f) parts.add(String.format(Locale.US, "%.1f°", data.batTempC) to tempColor(data.batTempC))
            if (showCpuTemp && data.cpuTempC > 0f) parts.add(String.format(Locale.US, "C%.0f°", data.cpuTempC) to tempColor(data.cpuTempC))
            if (showBattery) parts.add("${data.batteryPercent}%" to if (data.batteryCharging) Color.parseColor("#00E676") else Color.parseColor("#E5E7EB"))
            if (showPower) {
                val pwr = formatPower()
                val pwrCharging = data.currentMa > 0
                if (pwr.isNotEmpty()) parts.add(pwr to if (pwrCharging) Color.parseColor("#00E676") else Color.parseColor("#E5E7EB"))
            }
            if (showRam) parts.add("R:${data.ramPercent}%" to Color.parseColor("#CBD5E1"))

            var x = padL
            for ((txt, col) in parts) {
                val tw = valuePaint.measureText(txt)
                if (x + tw > w - padR + dp(2f)) break
                valuePaint.color = col
                canvas.drawText(txt, x, stripY, valuePaint)
                x += tw + dp(8f)
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/RogHud"
        private const val HUD_WINDOW_TITLE = "OriginHooksRogHud"
        private const val LOCAL_STATE_PREFS = "originhooks_rog_hud_local"
        private const val GRAPH_SAMPLES = 40
        private val NON_GAME_PACKAGES = setOf(
            "com.bbk.launcher2",
            "com.android.launcher3",
            "com.vivo.recents",
            "com.android.systemui",
            "com.vivo.upslide",
            "com.android.settings",
            "com.vivo.gamecube",
            "io.github.doctor1911.originhooks",
        )
        private val RGB_COLORS = intArrayOf(
            Color.parseColor("#FF2E4D"),
            Color.parseColor("#FF9900"),
            Color.parseColor("#00E676"),
            Color.parseColor("#00D4FF"),
            Color.parseColor("#A855F7"),
            Color.parseColor("#FF2E4D"),
        )
    }
}
