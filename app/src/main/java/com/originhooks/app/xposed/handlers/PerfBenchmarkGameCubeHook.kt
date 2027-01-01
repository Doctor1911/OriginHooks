package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.VivoBatteryPowerHelper
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.perf.CpuClusterInfo
import com.originhooks.app.perf.PerfSample
import com.originhooks.app.perf.PerfSession
import com.originhooks.app.perf.PerfSessionCodec
import com.originhooks.app.perf.computePerfKpis
import com.originhooks.app.perf.extractSurfaceFlingerLayerId
import com.originhooks.app.perf.formatClusterLabel
import com.originhooks.app.perf.isNoiseSurfaceFlingerLayer
import com.originhooks.app.perf.isSurfaceFlingerLatencyEmpty
import com.originhooks.app.perf.normalizeSurfaceFlingerListLine
import com.originhooks.app.perf.parseSurfaceFlingerLatency
import com.originhooks.app.perf.surfaceFlingerLayerPriority
import com.originhooks.app.xposed.diag.HookDiagnosticTracker
import io.github.libxposed.api.XposedInterface
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.FileReader
import java.io.InputStreamReader
import java.text.SimpleDateFormat
import java.util.Collections
import java.util.Date
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scene-style FPS & Performance Session Recorder integrated directly into GameCube's
 * Performance Panel (`PerformancePanelPanelView` -> `performance_content_cl`).
 *
 * When [GameCubePanelTempsHook] is active, the compact pill button sits dead-center inside
 * `oh_panel_temps_row` between CPU temp (left) and Battery temp (right). When Panel Temps is
 * disabled, it injects a slim centered standalone row right below `mode_shift_bar_layout`
 * (supporting both OriginOS 5/6 `split_line_layout_refreshrate` margin-push and OriginOS 7
 * `group_container_view` top-anchor retargeting).
 *
 * Recording runs completely silently in the background with ZERO floating overlay window;
 * users tap the in-panel button to start, close the panel to play cleanly, and re-open the
 * Performance Panel to check elapsed time or tap to stop and save the session to OriginHooks.
 */
class PerfBenchmarkGameCubeHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_PERF_BENCHMARK)
    private val tempsEnabledKey = HookPreferences.featureEnabledKey(FeatureRegistry.FEATURE_GAMECUBE_PANEL_TEMPS)

    @Volatile private var cleanedUp = false
    @Volatile private var enabled = false
    @Volatile private var showPanelBtn = true
    @Volatile private var recording = false
    @Volatile private var appContext: Context? = null
    @Volatile private var activeGamePkg = ""
    @Volatile private var gameLeftForegroundMs = 0L
    @Volatile private var lastCheckpointSamples = 0
    @Volatile private var lastCheckpointMs = 0L
    @Volatile private var forceLayerRediscover = false
    @Volatile private var bridgePendingNewLayer = false
    private var consecutiveZeroFpsTicks = 0
    private val recordingFlag = AtomicBoolean(false)

    private class DiscoveredLayer(
        val name: String,
        val latestPresentNs: Long,
        val rawLatency: String,
    )

    private enum class AutoStopReason {
        MANUAL,
        GAME_CLOSED,
        GAME_SWITCHED,
        HOT_RELOAD,
        DISABLED,
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    private var sfBinderCache: IBinder? = null
    private var sfDumpExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "OH-GcPerfSf").apply { isDaemon = true }
    }
    private var samplerExec: ScheduledExecutorService? = null
    private var samplerFuture: ScheduledFuture<*>? = null

    private class PanelBtnState(
        val btn: TextView,
        val bg: GradientDrawable,
        val density: Float,
        val insideTempsRow: Boolean,
        val restoreLayout: () -> Unit,
    )

    // Panels we injected into (owned by this ClassLoader instance) vs currently attached panels.
    private val injectedPanels = WeakHashMap<View, PanelBtnState>()
    private val attachedPanels = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val pendingRetries = WeakHashMap<View, Runnable>()
    private val watchedListeners = WeakHashMap<View, View.OnAttachStateChangeListener>()

    // Battery state tracked during recording
    @Volatile private var batLevel = 0
    @Volatile private var batTempC = 0f
    @Volatile private var batVoltMv = 0
    @Volatile private var batStatus = BatteryManager.BATTERY_STATUS_UNKNOWN
    @Volatile private var batPlugged = false
    @Volatile private var batFull = false
    @Volatile private var polarityPositiveMeansCharging: Boolean? = null
    @Volatile private var batteryReceiverRegistered = false

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent == null) return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            if (level >= 0) batLevel = ((level * 100f) / scale).roundToInt().coerceIn(0, 100)
            val rawTemp = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0)
            if (rawTemp > 0) batTempC = rawTemp / 10f
            val rawVolt = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
            if (rawVolt > 0) batVoltMv = if (rawVolt > 100_000) rawVolt / 1000 else rawVolt
            val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_UNKNOWN)
            batStatus = st
            batFull = st == BatteryManager.BATTERY_STATUS_FULL
            batPlugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
        }
    }

    // Active recording session accumulators
    private val sessionLock = Any()
    private var sessionStartMs = 0L
    private var sessionPkg = ""
    private var sessionAppName = ""
    private var sessionAppVer = ""
    private var sessionLayer = ""
    private var sessionCrop = ""
    private var sessionClusters: List<CpuClusterInfo> = emptyList()
    private var socThermalPath: String? = null
    private var lastSfPresentNs = 0L
    private var baselinePrimed = false
    private var prevCpuTotal: Pair<Long, Long>? = null
    private val prevCoreJiffies = HashMap<Int, Pair<Long, Long>>()
    private val samples = ArrayList<PerfSample>(256)
    private val shellLogs = ArrayList<String>(32)
    private var lastHighTempLogged = false

    fun install(cl: ClassLoader) {
        cleanedUp = false
        reloadConfig()
        hookPanelLifecycle(cl)
        hookAssistantServiceLifecycle(cl)
        module.log(
            Log.INFO,
            TAG,
            "Installed silent Scene FPS Recorder in GameCube Performance Panel (enabled=$enabled show=$showPanelBtn)",
        )
    }

    fun cleanupForHotReload() {
        cleanedUp = true
        enabled = false
        stopRecordingInternal(saveSession = true, syncPush = true, reason = AutoStopReason.HOT_RELOAD)
        activeGamePkg = ""
        gameLeftForegroundMs = 0L
        lastCheckpointSamples = 0
        lastCheckpointMs = 0L
        forceLayerRediscover = false
        bridgePendingNewLayer = false
        consecutiveZeroFpsTicks = 0
        mainHandler.removeCallbacksAndMessages(null)
        unregisterBatteryReceiver()
        runCatching { samplerFuture?.cancel(true) }
        samplerFuture = null
        runCatching { samplerExec?.shutdownNow() }
        samplerExec = null
        runCatching { sfDumpExec.shutdownNow() }
        sfBinderCache = null

        val retriesSnapshot: List<Pair<View, Runnable>> = synchronized(pendingRetries) {
            pendingRetries.entries.map { it.key to it.value }.also { pendingRetries.clear() }
        }
        val listenersSnapshot: List<Pair<View, View.OnAttachStateChangeListener>> = synchronized(watchedListeners) {
            watchedListeners.entries.map { it.key to it.value }.also { watchedListeners.clear() }
        }
        val panelsSnapshot: List<Pair<View, PanelBtnState>> = synchronized(injectedPanels) {
            injectedPanels.entries.map { it.key to it.value }.also { injectedPanels.clear() }
        }
        synchronized(attachedPanels) {
            attachedPanels.clear()
        }

        val teardownTask = Runnable {
            for ((panel, r) in retriesSnapshot) {
                runCatching { panel.removeCallbacks(r) }
            }
            for ((panel, listener) in listenersSnapshot) {
                runCatching { panel.removeOnAttachStateChangeListener(listener) }
            }
            for ((_, state) in panelsSnapshot) {
                runCatching { state.restoreLayout() }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            teardownTask.run()
        } else {
            Handler(Looper.getMainLooper()).post(teardownTask)
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (cleanedUp) return
        if (key != null &&
            key != enabledKey &&
            key != HookPreferences.KEY_PERF_GAMECUBE_BTN
        ) {
            return
        }
        reloadConfig()
        if (!enabled && recording) {
            stopRecordingInternal(saveSession = true, syncPush = false, reason = AutoStopReason.DISABLED)
        }
        if (!shouldShowPanelButton()) {
            teardownAllInjectedPanels()
        } else {
            val attached: List<View> = synchronized(attachedPanels) { attachedPanels.toList() }
            mainHandler.post {
                if (cleanedUp || !shouldShowPanelButton()) return@post
                for (panel in attached) {
                    injectPanelButton(panel, attempt = 0)
                }
            }
        }
    }

    private fun shouldShowPanelButton(): Boolean = enabled && showPanelBtn

    private fun reloadConfig() {
        val prefs = runCatching { prefsProvider() }.getOrNull() ?: return
        enabled = runCatching { prefs.getBoolean(enabledKey, false) }.getOrDefault(false)
        showPanelBtn = runCatching { prefs.getBoolean(HookPreferences.KEY_PERF_GAMECUBE_BTN, true) }.getOrDefault(true)
    }

    private fun tempsEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(tempsEnabledKey, false) == true
    }.getOrDefault(false)

    private fun teardownAllInjectedPanels() {
        val retriesSnapshot: List<Pair<View, Runnable>> = synchronized(pendingRetries) {
            pendingRetries.entries.map { it.key to it.value }.also { pendingRetries.clear() }
        }
        val panelsSnapshot: List<Pair<View, PanelBtnState>> = synchronized(injectedPanels) {
            injectedPanels.entries.map { it.key to it.value }.also { injectedPanels.clear() }
        }
        val task = Runnable {
            for ((panel, r) in retriesSnapshot) {
                runCatching { panel.removeCallbacks(r) }
            }
            for ((_, state) in panelsSnapshot) {
                runCatching { state.restoreLayout() }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
        }
    }

    private fun hookPanelLifecycle(classLoader: ClassLoader) {
        runCatching {
            val cls = Class.forName(
                "com.vivo.gameassistant.homegui.sideslide.panels.performance.common.panel.PerformancePanelPanelView",
                false,
                classLoader,
            )
            val declared = cls.declaredMethods
            val hasAttachHook = declared.any {
                it.name == "onAttachedToWindow" && it.parameterTypes.isEmpty()
            }
            var hooked = 0
            for (method in declared) {
                if (method.parameterTypes.isNotEmpty()) continue
                if (method.name == "onAttachedToWindow") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                (chain.thisObject as? View)?.let { panel ->
                                    onPanelAttached(panel)
                                }
                            }
                            res
                        }
                    hooked++
                } else if (method.name == "onDetachedFromWindow") {
                    module.hook(method)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            (chain.thisObject as? View)?.let { panel ->
                                onPanelDetached(panel)
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            // OriginOS 7 (GameCube 15.x) inflates the panel inside the constructor and has no
            // onAttachedToWindow override; hook the max-arity constructor + attach listener.
            if (!hasAttachHook) {
                val ctors = cls.declaredConstructors.filter { it.parameterTypes.isNotEmpty() }
                val maxParams = ctors.maxOfOrNull { it.parameterCount } ?: 0
                for (ctor in ctors) {
                    if (ctor.parameterCount != maxParams) continue
                    ctor.isAccessible = true
                    module.hook(ctor)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept { chain ->
                            val res = chain.proceed()
                            if (!cleanedUp) {
                                (chain.thisObject as? View)?.let { panel ->
                                    watchReattach(panel)
                                    onPanelAttached(panel)
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked performance panel lifecycle ($hooked methods, attachHook=$hasAttachHook)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Performance panel hook skipped: ${err.message}")
        }
    }

    private fun watchReattach(panel: View) {
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (!cleanedUp) onPanelAttached(v)
            }

            override fun onViewDetachedFromWindow(v: View) {
                onPanelDetached(v)
            }
        }
        synchronized(watchedListeners) {
            if (watchedListeners.containsKey(panel)) return
            watchedListeners[panel] = listener
        }
        panel.addOnAttachStateChangeListener(listener)
    }

    private fun onPanelAttached(panel: View) {
        synchronized(attachedPanels) {
            attachedPanels.add(panel)
        }
        if (shouldShowPanelButton()) {
            injectPanelButton(panel, attempt = 0)
        }
    }

    private fun onPanelDetached(panel: View) {
        synchronized(attachedPanels) {
            attachedPanels.remove(panel)
        }
        synchronized(pendingRetries) {
            pendingRetries.remove(panel)?.let { runCatching { panel.removeCallbacks(it) } }
        }
        // Recording intentionally continues silently in background when the sidebar panel closes.
    }

    /**
     * Hooks `com.vivo.gameassistant.AssistantUIService` and its inner game-lifecycle binder
     * callbacks so swiping a game away from Recents or exiting without tapping Stop NEVER loses
     * the recorded session:
     * - `onDestroy()` synchronously flushes the session to OriginHooks before `:assistantui` dies.
     * - Background callbacks immediately write a checkpoint and start the auto-stop grace timer.
     */
    private fun hookAssistantServiceLifecycle(classLoader: ClassLoader) {
        runCatching {
            val svcCls = Class.forName("com.vivo.gameassistant.AssistantUIService", false, classLoader)
            var hooked = 0
            for (method in svcCls.declaredMethods) {
                when (method.name) {
                    "onCreate" -> {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    (chain.thisObject as? Service)?.applicationContext?.let { ctx ->
                                        appContext = ctx
                                    }
                                }
                                res
                            }
                        hooked++
                    }
                    "onDestroy" -> {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && recordingFlag.get()) {
                                    stopRecordingInternal(
                                        saveSession = true,
                                        syncPush = true,
                                        reason = AutoStopReason.GAME_CLOSED,
                                    )
                                }
                                activeGamePkg = ""
                                gameLeftForegroundMs = 0L
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }

            val funcParamCls = runCatching {
                Class.forName("com.vivo.gameassistant.FuncParam", false, classLoader)
            }.getOrNull()

            for (inner in svcCls.declaredClasses) {
                for (method in inner.declaredMethods) {
                    val params = method.parameterTypes
                    // 1. handleGameInForeground(FuncParam)
                    if (funcParamCls != null && params.size == 1 && params[0] == funcParamCls) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                val res = chain.proceed()
                                if (!cleanedUp) {
                                    val pkg = extractPackageFromFuncParam(chain.getArg(0))
                                    if (!pkg.isNullOrEmpty()) {
                                        activeGamePkg = pkg
                                        if (recordingFlag.get()) {
                                            val curSessionPkg = synchronized(sessionLock) { sessionPkg }
                                            if (pkg == curSessionPkg) {
                                                onRecordedGameReturnedToForeground()
                                            } else if (curSessionPkg.isNotEmpty()) {
                                                stopRecordingInternal(
                                                    saveSession = true,
                                                    syncPush = false,
                                                    reason = AutoStopReason.GAME_SWITCHED,
                                                )
                                            }
                                        }
                                    }
                                }
                                res
                            }
                        hooked++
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
                                if (!cleanedUp && recordingFlag.get()) {
                                    val oldPkg = (chain.getArg(1) as? String).orEmpty()
                                    val curSessionPkg = synchronized(sessionLock) { sessionPkg }
                                    if (oldPkg.isEmpty() || curSessionPkg.isEmpty() || oldPkg == curSessionPkg) {
                                        onRecordedGameLeftForeground()
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                    // 3. handleProcessDiedForGame(int pid, String pkgName, boolean isSupportGame)
                    // Unique (int, String, boolean) -> void binder callback on both OS 5 & OS 7;
                    // fires immediately when the game process is killed / swiped away in Recents,
                    // and NEVER fires when opening a small floating window over the game.
                    if (params.size == 3 &&
                        params[0] == Int::class.javaPrimitiveType &&
                        params[1] == String::class.java &&
                        params[2] == Boolean::class.javaPrimitiveType &&
                        method.returnType == Void.TYPE
                    ) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp && recordingFlag.get()) {
                                    val diedPkg = (chain.getArg(1) as? String).orEmpty()
                                    val curSessionPkg = synchronized(sessionLock) { sessionPkg }
                                    if (diedPkg.isNotEmpty() && diedPkg == curSessionPkg) {
                                        stopRecordingInternal(
                                            saveSession = true,
                                            syncPush = false,
                                            reason = AutoStopReason.GAME_CLOSED,
                                        )
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                    // 4. updateActualForePkgName(String pkg, List<String> visiblePkgs)
                    if (params.size == 2 &&
                        params[0] == String::class.java &&
                        List::class.java.isAssignableFrom(params[1])
                    ) {
                        module.hook(method)
                            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                            .intercept { chain ->
                                if (!cleanedUp) {
                                    val pkg = (chain.getArg(0) as? String).orEmpty()
                                    val visiblePkgs = (chain.getArg(1) as? List<*>)
                                        ?.mapNotNull { it as? String }
                                        .orEmpty()
                                    if (pkg.isNotEmpty() && pkg != FeatureRegistry.PKG_VIVO_GAMECUBE && pkg != "com.android.systemui") {
                                        val curSessionPkg = synchronized(sessionLock) { sessionPkg }
                                        if (recordingFlag.get() && curSessionPkg.isNotEmpty()) {
                                            val stillVisible = pkg == curSessionPkg || visiblePkgs.contains(curSessionPkg)
                                            if (stillVisible) {
                                                if (pkg == curSessionPkg) {
                                                    onRecordedGameReturnedToForeground()
                                                } else {
                                                    // Fullscreen game is still visible behind a small floating window
                                                    gameLeftForegroundMs = 0L
                                                }
                                            } else {
                                                onRecordedGameLeftForeground()
                                            }
                                        } else if (!isNonGameSystemPackage(pkg)) {
                                            val curActive = activeGamePkg
                                            if (curActive.isEmpty() || !visiblePkgs.contains(curActive)) {
                                                activeGamePkg = pkg
                                            }
                                        }
                                    }
                                }
                                chain.proceed()
                            }
                        hooked++
                    }
                }
            }
            if (hooked > 0) {
                module.log(Log.INFO, TAG, "Hooked AssistantUIService auto-save lifecycle ($hooked methods)")
            }
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "AssistantUIService auto-save hook skipped: ${err.message}")
        }
    }

    private fun onRecordedGameReturnedToForeground() {
        val wasAway = gameLeftForegroundMs > 0L
        gameLeftForegroundMs = 0L
        if (wasAway) {
            forceLayerRediscover = true
            bridgePendingNewLayer = true
        }
    }

    private fun onRecordedGameLeftForeground() {
        val now = SystemClock.elapsedRealtime()
        if (gameLeftForegroundMs == 0L) {
            gameLeftForegroundMs = now
        }
        val ctx = appContext ?: return
        if (now - lastCheckpointMs >= MIN_BG_CHECKPOINT_GAP_MS) {
            flushCheckpointAsync(ctx)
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
        if (pkg == FeatureRegistry.PKG_VIVO_GAMECUBE ||
            pkg == "com.android.systemui" ||
            pkg == "com.vivo.recents" ||
            pkg == "com.vivo.upslide"
        ) {
            return true
        }
        return pkg.startsWith("com.bbk.launcher") ||
            pkg.startsWith("com.android.launcher") ||
            pkg.contains("launcher", ignoreCase = true)
    }

    private fun injectPanelButton(panel: View, attempt: Int) {
        if (cleanedUp || !shouldShowPanelButton()) return
        runCatching {
            val ctx = panel.context ?: return
            appContext = ctx.applicationContext ?: ctx
            val pkg = ctx.packageName
            val res = panel.resources
            fun idOf(name: String): Int = res.getIdentifier(name, "id", pkg)

            val content = panel.findViewById<ViewGroup>(idOf("performance_content_cl")) ?: return
            val anchorId = idOf("mode_shift_bar_layout")
            if (anchorId == 0) return

            val tempsRow = content.findViewWithTag<View>(TEMP_ROW_TAG) as? LinearLayout
            if (tempsRow == null && tempsEnabled() && attempt < MAX_INJECT_ATTEMPTS) {
                val retry = Runnable {
                    synchronized(pendingRetries) { pendingRetries.remove(panel) }
                    if (!cleanedUp && shouldShowPanelButton()) {
                        injectPanelButton(panel, attempt + 1)
                    }
                }
                synchronized(pendingRetries) {
                    pendingRetries.remove(panel)?.let { panel.removeCallbacks(it) }
                    pendingRetries[panel] = retry
                }
                panel.postDelayed(retry, RETRY_DELAY_MS)
                return
            }

            // If this panel is already managed by the current module instance, verify placement
            // matches current Panel Temps state and simply refresh button UI.
            val existingState = synchronized(injectedPanels) { injectedPanels[panel] }
            if (existingState != null) {
                val hostStillValid = existingState.btn.parent != null &&
                    ((existingState.insideTempsRow && tempsRow != null && existingState.btn.parent === tempsRow) ||
                        (!existingState.insideTempsRow && tempsRow == null))
                if (hostStillValid) {
                    updateButtonUi(existingState)
                    return
                }
                synchronized(injectedPanels) { injectedPanels.remove(panel) }
                runCatching { existingState.restoreLayout() }
            }

            val density = ctx.resources.displayMetrics.density
            fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)

            // Clean up any stale views left over from an older module ClassLoader after Hot Reload.
            removeStaleInjections(content, tempsRow, idOf("split_line_layout_refreshrate"), dp(STANDALONE_ROW_HEIGHT_DP))

            val (btn, bg) = createRecordButton(ctx, density)

            val state: PanelBtnState = if (tempsRow != null) {
                btn.layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(BTN_HEIGHT_DP),
                ).apply {
                    leftMargin = dp(6f)
                    rightMargin = dp(6f)
                }
                val insertIndex = if (tempsRow.childCount >= 2) 1 else tempsRow.childCount
                tempsRow.addView(btn, insertIndex)
                PanelBtnState(
                    btn = btn,
                    bg = bg,
                    density = density,
                    insideTempsRow = true,
                    restoreLayout = {
                        runCatching { (btn.parent as? ViewGroup)?.removeView(btn) }
                    },
                )
            } else {
                injectStandaloneRow(
                    content = content,
                    ctx = ctx,
                    btn = btn,
                    bg = bg,
                    density = density,
                    anchorId = anchorId,
                    splitId = idOf("split_line_layout_refreshrate"),
                    groupId = idOf("group_container_view"),
                ) ?: return
            }

            synchronized(injectedPanels) {
                injectedPanels[panel] = state
            }
            updateButtonUi(state)
            module.log(
                Log.INFO,
                TAG,
                "Injected FPS Rec button into performance panel (insideTempsRow=${state.insideTempsRow})",
            )
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "FPS Rec panel button injection skipped: ${err.message}")
        }
    }

    private fun removeStaleInjections(
        content: ViewGroup,
        tempsRow: LinearLayout?,
        splitId: Int,
        standalonePushPx: Int,
    ) {
        tempsRow?.findViewWithTag<View>(BTN_TAG)?.let { staleBtn ->
            runCatching { (staleBtn.parent as? ViewGroup)?.removeView(staleBtn) }
        }
        content.findViewWithTag<View>(STANDALONE_ROW_TAG)?.let { staleRow ->
            runCatching { content.removeView(staleRow) }
            val split = if (splitId != 0) content.findViewById<View>(splitId) else null
            val splitLp = split?.layoutParams as? ViewGroup.MarginLayoutParams
            if (splitLp != null && splitLp.topMargin >= standalonePushPx) {
                splitLp.topMargin -= standalonePushPx
            }
        }
    }

    private fun injectStandaloneRow(
        content: ViewGroup,
        ctx: Context,
        btn: TextView,
        bg: GradientDrawable,
        density: Float,
        anchorId: Int,
        splitId: Int,
        groupId: Int,
    ): PanelBtnState? {
        fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)
        val pushPx = dp(STANDALONE_ROW_HEIGHT_DP)

        btn.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            dp(BTN_HEIGHT_DP),
        )
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            tag = STANDALONE_ROW_TAG
            setPadding(dp(15f), dp(3f), dp(15f), dp(3f))
            minimumHeight = pushPx
            addView(btn)
        }

        val split = if (splitId != 0) content.findViewById<View>(splitId) else null
        if (split != null) {
            // OriginOS 5/6: clone split line's ConstraintLayout params (topToBottom = mode_shift_bar_layout)
            // and push the split line down by the row height.
            val srcLp = split.layoutParams ?: return null
            val lp = cloneConstraintParams(srcLp) ?: return null
            lp.width = ViewGroup.LayoutParams.MATCH_PARENT
            lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
            (lp as? ViewGroup.MarginLayoutParams)?.let { m ->
                m.topMargin = dp(2f)
                m.leftMargin = 0
                m.rightMargin = 0
            }
            row.layoutParams = lp
            content.addView(row)
            val splitMargin = split.layoutParams as? ViewGroup.MarginLayoutParams
            splitMargin?.let { it.topMargin += pushPx }
            content.requestLayout()

            return PanelBtnState(
                btn = btn,
                bg = bg,
                density = density,
                insideTempsRow = false,
                restoreLayout = {
                    runCatching { (row.parent as? ViewGroup)?.removeView(row) }
                    val cur = (split.layoutParams as? ViewGroup.MarginLayoutParams)
                    if (cur != null && cur.topMargin >= pushPx) {
                        cur.topMargin -= pushPx
                    }
                    runCatching { content.requestLayout() }
                },
            )
        }

        // OriginOS 7 (GameCube 15.x): no split line; anchor below mode_shift_bar_layout and
        // retarget group_container_view (or any sibling anchored to mode_shift_bar_layout) below row.
        val group = if (groupId != 0) content.findViewById<View>(groupId) else null
        val groupLp = group?.layoutParams ?: return null
        val lp = cloneConstraintParams(groupLp) ?: return null
        lp.width = ViewGroup.LayoutParams.MATCH_PARENT
        lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
        (lp as? ViewGroup.MarginLayoutParams)?.let { m ->
            m.topMargin = dp(2f)
            m.leftMargin = 0
            m.rightMargin = 0
        }
        val rowId = View.generateViewId()
        row.id = rowId
        row.layoutParams = lp
        content.addView(row)
        val retargeted = ArrayList<ViewGroup.LayoutParams>(2)
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child === row) continue
            val childLp = child.layoutParams ?: continue
            if (retargetTopAnchor(childLp, anchorId, rowId)) {
                retargeted.add(childLp)
            }
        }
        content.requestLayout()

        return PanelBtnState(
            btn = btn,
            bg = bg,
            density = density,
            insideTempsRow = false,
            restoreLayout = {
                for (childLp in retargeted) {
                    retargetTopAnchor(childLp, rowId, anchorId)
                }
                runCatching { (row.parent as? ViewGroup)?.removeView(row) }
                runCatching { content.requestLayout() }
            },
        )
    }

    private fun cloneConstraintParams(srcLp: ViewGroup.LayoutParams): ViewGroup.LayoutParams? {
        val lpClass = srcLp.javaClass
        val whCtor = lpClass.constructors.firstOrNull { ctor ->
            ctor.parameterCount == 2 &&
                ctor.parameterTypes[0] == Integer.TYPE &&
                ctor.parameterTypes[1] == Integer.TYPE
        } ?: return null
        return runCatching {
            val lp = whCtor.newInstance(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ) as ViewGroup.LayoutParams
            var fieldCls: Class<*>? = lpClass
            while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
                for (field in fieldCls.declaredFields) {
                    if (field.type != Integer.TYPE) continue
                    runCatching {
                        field.isAccessible = true
                        field.setInt(lp, field.getInt(srcLp))
                    }
                }
                fieldCls = fieldCls.superclass
            }
            lp
        }.getOrNull()
    }

    private fun retargetTopAnchor(lp: ViewGroup.LayoutParams, fromId: Int, toId: Int): Boolean {
        if (fromId == 0 || toId == 0 || fromId == toId) return false
        var changed = false
        var fieldCls: Class<*>? = lp.javaClass
        while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
            for (field in fieldCls.declaredFields) {
                if (field.type != Integer.TYPE) continue
                runCatching {
                    field.isAccessible = true
                    if (field.getInt(lp) == fromId) {
                        field.setInt(lp, toId)
                        changed = true
                    }
                }
            }
            fieldCls = fieldCls.superclass
        }
        return changed
    }

    private fun createRecordButton(ctx: Context, density: Float): Pair<TextView, GradientDrawable> {
        fun dp(value: Float): Int = (value * density).toInt().coerceAtLeast(1)
        fun dpf(value: Float): Float = value * density
        val medium = runCatching {
            Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }.getOrDefault(Typeface.DEFAULT_BOLD)

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dpf(BTN_HEIGHT_DP * 0.5f)
            setColor(COLOR_IDLE_BG)
            setStroke(dp(0.8f), COLOR_IDLE_STROKE)
        }

        val btn = TextView(ctx).apply {
            tag = BTN_TAG
            setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(9.5f))
            typeface = medium
            includeFontPadding = false
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(10f), 0, dp(10f), 0)
            background = bg
            isClickable = true
            isFocusable = true
            setOnClickListener { v ->
                runCatching { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                val c = v.context?.applicationContext ?: v.context ?: return@setOnClickListener
                toggleRecording(c)
            }
        }
        return btn to bg
    }

    private fun updateButtonUi(state: PanelBtnState) {
        val strokePx = (0.8f * state.density).toInt().coerceAtLeast(1)
        val isRec = recording
        val sb = SpannableStringBuilder()
        if (isRec) {
            state.bg.setColor(COLOR_REC_BG)
            state.bg.setStroke(strokePx, COLOR_REC_STROKE)
            val elapsed = currentElapsedSec()
            val mm = elapsed / 60
            val ss = elapsed % 60
            sb.append("■")
            sb.setSpan(ForegroundColorSpan(COLOR_REC_ICON), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(0.82f), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append("  ")
            val textStart = sb.length
            sb.append(String.format(Locale.US, "%02d:%02d", mm, ss))
            sb.setSpan(ForegroundColorSpan(Color.WHITE), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        } else {
            state.bg.setColor(COLOR_IDLE_BG)
            state.bg.setStroke(strokePx, COLOR_IDLE_STROKE)
            sb.append("●")
            sb.setSpan(ForegroundColorSpan(COLOR_IDLE_DOT), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(RelativeSizeSpan(0.86f), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.append("  ")
            val textStart = sb.length
            sb.append(localizedPanelButtonLabel())
            sb.setSpan(ForegroundColorSpan(COLOR_IDLE_TEXT), textStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        state.btn.text = sb
    }

    private fun updateAllAttachedButtons() {
        val states: List<PanelBtnState> = synchronized(injectedPanels) {
            synchronized(attachedPanels) {
                attachedPanels.mapNotNull { injectedPanels[it] }
            }
        }
        for (state in states) {
            runCatching { updateButtonUi(state) }
        }
    }

    private fun currentElapsedSec(): Int = synchronized(sessionLock) {
        if (samples.isNotEmpty()) {
            samples.size
        } else if (sessionStartMs > 0L) {
            ((System.currentTimeMillis() - sessionStartMs).coerceAtLeast(0L) / 1000L).toInt()
        } else {
            0
        }
    }

    private fun toggleRecording(ctx: Context) {
        if (cleanedUp) return
        if (recordingFlag.get()) {
            stopRecordingInternal(saveSession = true, syncPush = false, reason = AutoStopReason.MANUAL)
        } else {
            startRecording(ctx)
        }
        updateAllAttachedButtons()
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerBatteryReceiver(ctx: Context) {
        if (batteryReceiverRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                ctx.registerReceiver(batteryReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                ctx.registerReceiver(batteryReceiver, filter)
            }
        }.getOrNull()
        batteryReceiverRegistered = true
        sticky?.let { batteryReceiver.onReceive(ctx, it) }
    }

    private fun unregisterBatteryReceiver() {
        if (!batteryReceiverRegistered) return
        runCatching { appContext?.unregisterReceiver(batteryReceiver) }
        batteryReceiverRegistered = false
    }

    private fun startRecording(ctx: Context) {
        if (!recordingFlag.compareAndSet(false, true)) return
        appContext = ctx.applicationContext ?: ctx
        registerBatteryReceiver(appContext ?: ctx)

        val fgPkg = activeGamePkg.takeIf { it.isNotBlank() && !isNonGameSystemPackage(it) }
            ?: resolveForegroundGamePkg(ctx).ifBlank { ctx.packageName }
        val pm = ctx.packageManager
        val appName = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(fgPkg, 0)).toString()
        }.getOrDefault(fgPkg)
        val appVer = runCatching {
            pm.getPackageInfo(fgPkg, 0).versionName.orEmpty()
        }.getOrDefault("")

        synchronized(sessionLock) {
            sessionStartMs = System.currentTimeMillis()
            sessionPkg = fgPkg
            sessionAppName = appName
            sessionAppVer = appVer
            sessionLayer = ""
            sessionCrop = resolveScreenResolution(ctx)
            sessionClusters = discoverCpuClusters()
            socThermalPath = findSocThermalPath()
            lastSfPresentNs = 0L
            baselinePrimed = false
            prevCpuTotal = null
            prevCoreJiffies.clear()
            samples.clear()
            shellLogs.clear()
            lastHighTempLogged = false
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(sessionStartMs))
            shellLogs.add("[$ts] Start recording: $appName ($fgPkg)")
            if (sessionClusters.isNotEmpty()) {
                shellLogs.add("[$ts] Topology: ${sessionClusters.joinToString(" | ") { "${it.label} (${it.maxFreqMhz}MHz)" }}")
            }
        }

        gameLeftForegroundMs = 0L
        lastCheckpointSamples = 0
        lastCheckpointMs = 0L
        forceLayerRediscover = false
        bridgePendingNewLayer = true
        consecutiveZeroFpsTicks = 0
        recording = true
        mainHandler.post {
            updateAllAttachedButtons()
            Toast.makeText(ctx, localizedStartToast(appName), Toast.LENGTH_SHORT).show()
        }

        val exec = samplerExec ?: Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "OH-GcPerfRec").apply { isDaemon = true }
        }.also { samplerExec = it }

        // Prime CPU & SurfaceFlinger baseline immediately, then sample every 1s
        samplerFuture?.cancel(false)
        samplerFuture = exec.scheduleWithFixedDelay({
            if (!cleanedUp && recordingFlag.get()) {
                runCatching { sampleTick(appContext ?: ctx) }
            }
        }, 0L, 1000L, TimeUnit.MILLISECONDS)
    }

    private fun buildSessionSnapshotLocked(
        stopLogNote: String?,
        trimTrailingZeroFps: Boolean,
    ): PerfSession? {
        if (samples.isEmpty()) return null
        val snapshotSamples = ArrayList(samples)
        if (trimTrailingZeroFps && snapshotSamples.size > 1) {
            var trimmed = 0
            while (snapshotSamples.size > 1 &&
                trimmed < MAX_TRAILING_ZERO_TRIM &&
                snapshotSamples.last().fps <= 0.1f
            ) {
                snapshotSamples.removeAt(snapshotSamples.lastIndex)
                trimmed++
            }
        }
        val snapshotLogs = ArrayList(shellLogs)
        if (stopLogNote != null) {
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            snapshotLogs.add("[$ts] $stopLogNote (${snapshotSamples.size}s captured)")
        }
        return PerfSession(
            id = "gc_${sessionStartMs}",
            packageName = sessionPkg,
            appName = sessionAppName,
            appVersion = sessionAppVer,
            startedAtMs = sessionStartMs,
            durationSec = snapshotSamples.size,
            platform = readSysProp("ro.soc.model")
                .ifBlank { readSysProp("ro.board.platform").ifBlank { Build.HARDWARE } }
                .uppercase(Locale.US),
            model = Build.MODEL,
            osVersion = "Android ${Build.VERSION.RELEASE}",
            profileTag = "GameCube",
            layerCrop = sessionCrop,
            note = "",
            clusters = sessionClusters,
            samples = snapshotSamples,
            shellLogs = snapshotLogs,
            threads = emptyList(),
        )
    }

    private fun flushCheckpointAsync(ctx: Context) {
        val snapshot: PerfSession = synchronized(sessionLock) {
            if (samples.isEmpty()) return
            lastCheckpointSamples = samples.size
            lastCheckpointMs = SystemClock.elapsedRealtime()
            buildSessionSnapshotLocked(stopLogNote = null, trimTrailingZeroFps = false) ?: return
        }
        val exec = samplerExec ?: return
        runCatching {
            exec.execute {
                pushSessionToOriginHooks(ctx, snapshot)
            }
        }
    }

    private fun stopRecordingInternal(
        saveSession: Boolean,
        syncPush: Boolean = false,
        reason: AutoStopReason = AutoStopReason.MANUAL,
    ) {
        if (!recordingFlag.compareAndSet(true, false)) return
        recording = false
        gameLeftForegroundMs = 0L
        forceLayerRediscover = false
        bridgePendingNewLayer = false
        consecutiveZeroFpsTicks = 0
        runCatching { samplerFuture?.cancel(false) }
        samplerFuture = null
        unregisterBatteryReceiver()
        mainHandler.post {
            updateAllAttachedButtons()
        }

        val ctx = appContext ?: return
        if (!saveSession) return

        val stopNote = when (reason) {
            AutoStopReason.MANUAL -> "Stopped"
            AutoStopReason.GAME_CLOSED -> "Auto-saved (game closed)"
            AutoStopReason.GAME_SWITCHED -> "Auto-saved (switched game)"
            AutoStopReason.HOT_RELOAD -> "Auto-saved (Hot Reload)"
            AutoStopReason.DISABLED -> "Auto-saved (recorder disabled)"
        }
        val built: PerfSession? = synchronized(sessionLock) {
            buildSessionSnapshotLocked(
                stopLogNote = stopNote,
                trimTrailingZeroFps = reason != AutoStopReason.MANUAL,
            )
        }

        if (built == null) {
            if (reason == AutoStopReason.MANUAL) {
                mainHandler.post {
                    Toast.makeText(ctx, localizedShortSessionToast(), Toast.LENGTH_SHORT).show()
                }
            }
            return
        }

        val kpi = computePerfKpis(built.samples)
        val notifyUi: (Boolean) -> Unit = { ok ->
            if (reason != AutoStopReason.HOT_RELOAD) {
                mainHandler.post {
                    runCatching {
                        val msg = if (ok) {
                            if (reason == AutoStopReason.GAME_CLOSED || reason == AutoStopReason.GAME_SWITCHED) {
                                localizedAutoSavedToast(kpi.avgFps, kpi.avgPowerW)
                            } else {
                                localizedSavedToast(kpi.avgFps, kpi.avgPowerW)
                            }
                        } else {
                            localizedSaveFailedToast()
                        }
                        Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }

        // If already on a background thread (e.g. auto-stop inside sampleTick), push immediately
        // without hopping executors so the session lands in OriginHooks before the process exits.
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val ok = pushSessionToOriginHooks(ctx, built)
            notifyUi(ok)
            return
        }

        if (syncPush) {
            val oneShot = Executors.newSingleThreadExecutor { r ->
                Thread(r, "OH-GcPerfFlush").apply { isDaemon = true }
            }
            val ok = try {
                oneShot.submit<Boolean> { pushSessionToOriginHooks(ctx, built) }
                    .get(SYNC_FLUSH_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            } catch (_: Throwable) {
                false
            } finally {
                runCatching { oneShot.shutdownNow() }
            }
            notifyUi(ok)
            return
        }

        val pushExec = samplerExec ?: Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "OH-GcPerfPush").apply { isDaemon = true }
        }.also { samplerExec = it }

        runCatching {
            pushExec.execute {
                val ok = pushSessionToOriginHooks(ctx, built)
                notifyUi(ok)
            }
        }.onFailure {
            val ok = pushSessionToOriginHooks(ctx, built)
            notifyUi(ok)
        }
    }

    private fun pushSessionToOriginHooks(ctx: Context, session: PerfSession): Boolean {
        return runCatching {
            val payload = PerfSessionCodec.toJson(session)
            val uri = Uri.parse("content://${HookDiagnosticTracker.PROVIDER_AUTHORITY}")
            val extras = Bundle().apply {
                putString(HookDiagnosticTracker.EXTRA_PAYLOAD, payload)
            }
            val res = ctx.contentResolver.call(
                uri,
                HookDiagnosticTracker.METHOD_PERF_SESSION,
                FeatureRegistry.PKG_VIVO_GAMECUBE,
                extras,
            )
            res?.getBoolean("ok", false) == true
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Failed pushing perf session to OriginHooks: ${err.message}")
        }.getOrDefault(false)
    }

    private fun sampleTick(ctx: Context) {
        val elapsedSec: Int
        val targetPkg: String
        val clusters: List<CpuClusterInfo>
        var layer: String
        var prevPresent: Long
        synchronized(sessionLock) {
            elapsedSec = samples.size
            targetPkg = sessionPkg
            clusters = sessionClusters
            layer = sessionLayer
            prevPresent = lastSfPresentNs
        }

        // Check whether the recorded game has been closed or left foreground
        val nowMono = SystemClock.elapsedRealtime()
        if (targetPkg.isNotEmpty() && targetPkg != FeatureRegistry.PKG_VIVO_GAMECUBE) {
            val fgPkg = resolveForegroundGamePkg(ctx)
            if (fgPkg == targetPkg) {
                onRecordedGameReturnedToForeground()
            } else if (fgPkg.isNotEmpty() && fgPkg != targetPkg) {
                if (gameLeftForegroundMs == 0L) {
                    gameLeftForegroundMs = nowMono
                }
            }
        }

        val allowGenericFallback = targetPkg.isEmpty() || targetPkg == FeatureRegistry.PKG_VIVO_GAMECUBE
        var preQueriedRawLatency: String? = null
        var rediscoveredThisTick = false
        var targetLayerFoundOnRediscover: Boolean? = null

        // Discover active SurfaceFlinger layer on first tick, after returning from Recents/background,
        // or when the tracked layer stops producing frames (e.g. recreated SurfaceView with new #id).
        val shouldProactiveDiscover = layer.isEmpty() ||
            forceLayerRediscover ||
            (consecutiveZeroFpsTicks >= 1 && consecutiveZeroFpsTicks % 2 == 1)
        if (shouldProactiveDiscover) {
            forceLayerRediscover = false
            rediscoveredThisTick = true
            val discovered = discoverActiveLayer(targetPkg, allowGenericFallback = allowGenericFallback)
            targetLayerFoundOnRediscover = discovered != null
            if (discovered != null && discovered.name != layer) {
                val shouldSwitch = layer.isEmpty() ||
                    discovered.latestPresentNs > prevPresent ||
                    consecutiveZeroFpsTicks >= 1
                if (shouldSwitch) {
                    layer = discovered.name
                    preQueriedRawLatency = discovered.rawLatency
                    bridgePendingNewLayer = true
                    synchronized(sessionLock) {
                        sessionLayer = discovered.name
                        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                        shellLogs.add("[$ts] SurfaceFlinger layer: ${discovered.name.take(72)}")
                    }
                }
            } else if (discovered != null && discovered.name == layer) {
                preQueriedRawLatency = discovered.rawLatency
            }
        }

        // 1. Real per-frame SurfaceFlinger latency (with immediate same-tick layer recovery)
        var fps = 0f
        var maxFt = 0f
        var p95Ft = 0f
        var frameTimes: List<Float> = emptyList()
        var layerGone = false
        if (layer.isNotEmpty()) {
            var rawLatency = preQueriedRawLatency ?: querySurfaceFlinger(arrayOf("--latency", layer))
            layerGone = isSurfaceFlingerLatencyEmpty(rawLatency)
            var batch = parseSurfaceFlingerLatency(
                rawOutput = rawLatency,
                lastSeenPresentNs = prevPresent,
                bridgeFromLastSeen = !bridgePendingNewLayer,
            )

            if ((layerGone || batch.fps <= 0.1f) && !rediscoveredThisTick) {
                rediscoveredThisTick = true
                val discovered = discoverActiveLayer(targetPkg, allowGenericFallback = allowGenericFallback)
                targetLayerFoundOnRediscover = discovered != null
                if (discovered != null && discovered.name != layer &&
                    (layerGone || discovered.latestPresentNs > prevPresent)
                ) {
                    layer = discovered.name
                    bridgePendingNewLayer = true
                    rawLatency = discovered.rawLatency
                    layerGone = isSurfaceFlingerLatencyEmpty(rawLatency)
                    batch = parseSurfaceFlingerLatency(
                        rawOutput = rawLatency,
                        lastSeenPresentNs = prevPresent,
                        bridgeFromLastSeen = false,
                    )
                    synchronized(sessionLock) {
                        sessionLayer = discovered.name
                        val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
                        shellLogs.add("[$ts] SurfaceFlinger layer switched: ${discovered.name.take(72)}")
                    }
                } else if (layerGone && discovered == null) {
                    layer = ""
                    bridgePendingNewLayer = true
                    synchronized(sessionLock) { sessionLayer = "" }
                }
            }

            if (batch.latestPresentNs > prevPresent) {
                synchronized(sessionLock) { lastSfPresentNs = batch.latestPresentNs }
                bridgePendingNewLayer = false
            }
            fps = batch.fps
            maxFt = batch.maxFrameMs
            p95Ft = batch.p95FrameMs
            frameTimes = batch.frameTimesMs
        }

        if (fps > 0.1f) {
            consecutiveZeroFpsTicks = 0
        } else {
            consecutiveZeroFpsTicks++
        }

        // If the recorded game's own SurfaceFlinger layer is actively rendering frames right now,
        // the game is still live on screen (e.g. fullscreen behind a small floating window / PiP / split screen).
        if (fps > 0.5f && !allowGenericFallback) {
            gameLeftForegroundMs = 0L
        }

        // Auto-save & stop when the user swipes away / closes the game without tapping Stop
        val bgSince = gameLeftForegroundMs
        if (bgSince > 0L) {
            val bgMs = nowMono - bgSince
            val targetHasLayer = when {
                !layerGone && layer.isNotEmpty() -> true
                !allowGenericFallback && targetLayerFoundOnRediscover != null -> targetLayerFoundOnRediscover
                else -> discoverActiveLayer(targetPkg, allowGenericFallback = false) != null
            }
            val gameExited = (bgMs >= AUTO_STOP_BACKGROUND_MS && fps <= 0.1f) ||
                (bgMs >= AUTO_STOP_LAYER_GONE_MS && !targetHasLayer)
            if (gameExited) {
                stopRecordingInternal(
                    saveSession = true,
                    syncPush = false,
                    reason = AutoStopReason.GAME_CLOSED,
                )
                return
            }
            // Don't pollute AVG FPS / 1% Low with 0-FPS exit frames during the brief grace period
            if (fps <= 0.1f) {
                return
            }
        }

        // 2. CPU total + per-cluster usage from /proc/stat
        val (cpuTotal, clusterUsages) = readCpuUsageByCluster(clusters)

        // 3. CPU frequency per cluster (MHz)
        val clusterFreqs = clusters.map { cluster ->
            val firstCpu = cluster.cpus.firstOrNull() ?: 0
            val khz = readFirstLineInt("/sys/devices/system/cpu/cpu$firstCpu/cpufreq/scaling_cur_freq") ?: 0
            (khz / 1000).coerceAtLeast(0)
        }

        // 4. GPU utilization (%)
        val gpuPct = readGpuUsagePct()

        // 5. Power (W) & Current (mA)
        val (watts, signedMa) = readBatteryPower(ctx)

        // 6. SoC Temperature (°C)
        val socTemp = readSocTempC()
        if (socTemp >= 48f && !lastHighTempLogged) {
            lastHighTempLogged = true
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            synchronized(sessionLock) {
                shellLogs.add(String.format(Locale.US, "[$ts] Thermal alert: SoC %.1f°C · Bat %.1f°C", socTemp, batTempC))
            }
        }

        // Tick 0 primes /proc/stat & SurfaceFlinger watermark so sample #1 has pure fresh deltas
        if (!baselinePrimed) {
            baselinePrimed = true
            return
        }

        val sample = PerfSample(
            elapsedSec = elapsedSec,
            fps = fps,
            frameTimeMaxMs = maxFt,
            frameTimeP95Ms = p95Ft,
            frameTimesMs = frameTimes,
            cpuTotalPct = cpuTotal,
            clusterUsagePct = clusterUsages,
            clusterFreqMhz = clusterFreqs,
            gpuPct = gpuPct,
            powerWatts = abs(watts),
            currentMa = signedMa,
            batteryPct = batLevel,
            batteryTempC = batTempC,
            socTempC = socTemp,
        )

        val checkpointSnapshot: PerfSession? = synchronized(sessionLock) {
            samples.add(sample)
            val count = samples.size
            val shouldCheckpoint = (lastCheckpointSamples == 0 && count >= FIRST_CHECKPOINT_SEC) ||
                (count - lastCheckpointSamples >= CHECKPOINT_INTERVAL_SEC)
            if (shouldCheckpoint) {
                lastCheckpointSamples = count
                lastCheckpointMs = SystemClock.elapsedRealtime()
                buildSessionSnapshotLocked(stopLogNote = null, trimTrailingZeroFps = false)
            } else {
                null
            }
        }
        if (checkpointSnapshot != null) {
            pushSessionToOriginHooks(ctx, checkpointSnapshot)
        }

        // Only refresh the in-panel button if a panel is currently open (no floating window).
        val hasOpenPanel = synchronized(attachedPanels) { attachedPanels.isNotEmpty() }
        if (hasOpenPanel) {
            mainHandler.post { updateAllAttachedButtons() }
        }
    }

    private fun discoverCpuClusters(): List<CpuClusterInfo> {
        val policyDir = File("/sys/devices/system/cpu/cpufreq")
        val policies = policyDir.listFiles { f -> f.isDirectory && f.name.startsWith("policy") }
            ?.sortedBy { it.name.removePrefix("policy").toIntOrNull() ?: 99 }
            .orEmpty()

        val result = ArrayList<CpuClusterInfo>()
        for (p in policies) {
            val relatedRaw = readFirstLine(File(p, "related_cpus").absolutePath).orEmpty()
            val cpus = relatedRaw.split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
            if (cpus.isEmpty()) continue
            val maxKhz = readFirstLineInt(File(p, "cpuinfo_max_freq").absolutePath)
                ?: readFirstLineInt(File(p, "scaling_max_freq").absolutePath)
                ?: 2_400_000
            result.add(CpuClusterInfo(formatClusterLabel(cpus), cpus, (maxKhz / 1000).coerceAtLeast(600)))
        }
        if (result.isNotEmpty()) return result

        val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
        return listOf(CpuClusterInfo(formatClusterLabel((0 until cores).toList()), (0 until cores).toList(), 2400))
    }

    private fun readCpuUsageByCluster(clusters: List<CpuClusterInfo>): Pair<Float, List<Float>> {
        val coreUsage = HashMap<Int, Float>()
        var totalPct = 0f
        runCatching {
            BufferedReader(FileReader("/proc/stat")).use { br ->
                var line = br.readLine()
                while (line != null) {
                    if (line.startsWith("cpu")) {
                        val parts = line.trim().split(Regex("\\s+"))
                        if (parts.size >= 8) {
                            val user = parts[1].toLongOrNull() ?: 0L
                            val nice = parts[2].toLongOrNull() ?: 0L
                            val sys = parts[3].toLongOrNull() ?: 0L
                            val idle = parts[4].toLongOrNull() ?: 0L
                            val iowait = parts[5].toLongOrNull() ?: 0L
                            val irq = parts[6].toLongOrNull() ?: 0L
                            val softirq = parts[7].toLongOrNull() ?: 0L
                            val total = user + nice + sys + idle + iowait + irq + softirq
                            val idleAll = idle + iowait

                            if (parts[0] == "cpu") {
                                val prev = prevCpuTotal
                                prevCpuTotal = total to idleAll
                                if (prev != null && total > prev.first) {
                                    val dt = (total - prev.first).toFloat()
                                    val di = (idleAll - prev.second).coerceAtLeast(0L).toFloat()
                                    totalPct = (((dt - di) / dt) * 100f).coerceIn(0f, 100f)
                                }
                            } else {
                                val idx = parts[0].removePrefix("cpu").toIntOrNull()
                                if (idx != null) {
                                    val prev = prevCoreJiffies[idx]
                                    prevCoreJiffies[idx] = total to idleAll
                                    if (prev != null && total > prev.first) {
                                        val dt = (total - prev.first).toFloat()
                                        val di = (idleAll - prev.second).coerceAtLeast(0L).toFloat()
                                        coreUsage[idx] = (((dt - di) / dt) * 100f).coerceIn(0f, 100f)
                                    }
                                }
                            }
                        }
                    } else if (line.startsWith("intr")) {
                        break
                    }
                    line = br.readLine()
                }
            }
        }
        val clusterAvgs = clusters.map { cl ->
            val vals = cl.cpus.mapNotNull { coreUsage[it] }
            if (vals.isNotEmpty()) vals.average().toFloat() else totalPct
        }
        return totalPct to clusterAvgs
    }

    private fun readGpuUsagePct(): Float {
        val qcom = readFirstLine("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
        if (!qcom.isNullOrBlank()) {
            val pct = qcom.replace("%", "").trim().toFloatOrNull()
            if (pct != null) return pct.coerceIn(0f, 100f)
        }
        val mtk = readFirstLine("/sys/kernel/ged/hal/gpu_utilization")
        if (!mtk.isNullOrBlank()) {
            val pct = mtk.trim().split(Regex("\\s+")).firstOrNull()?.toFloatOrNull()
            if (pct != null) return pct.coerceIn(0f, 100f)
        }
        return -1f
    }

    private fun findSocThermalPath(): String? {
        val dir = File("/sys/class/thermal")
        val zones = dir.listFiles { f -> f.name.startsWith("thermal_zone") } ?: return null
        var fallback: String? = null
        for (z in zones) {
            val type = readFirstLine(File(z, "type").absolutePath)?.lowercase(Locale.US) ?: continue
            val tempPath = File(z, "temp").absolutePath
            val sample = readFirstLineInt(tempPath) ?: continue
            if (sample !in 15..120_000) continue
            if (type.contains("cpu") || type.contains("soc") || type.contains("mtktscpu") || type.contains("tsens")) {
                return tempPath
            }
            if (fallback == null && !type.contains("batt")) {
                fallback = tempPath
            }
        }
        return fallback
    }

    private fun readSocTempC(): Float {
        val path = socThermalPath ?: return 0f
        val raw = readFirstLineInt(path) ?: return 0f
        val c = if (raw > 1000) raw / 1000f else if (raw > 150) raw / 10f else raw.toFloat()
        return if (c in 10f..115f) c else 0f
    }

    private fun readBatteryPower(ctx: Context): Pair<Float, Int> {
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager ?: return (0f to 0)
        val rawNow = runCatching { bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) }.getOrDefault(0)
        if (rawNow == 0 || rawNow == Int.MIN_VALUE) return (0f to 0)
        val absMaDouble = abs(rawNow.toLong()) / 1000.0
        val absMa = absMaDouble.roundToInt()
        if (absMa == 0 || (batFull && batPlugged && absMa < 5)) return (0f to 0)
        if (!batPlugged && batStatus == BatteryManager.BATTERY_STATUS_DISCHARGING && absMa >= 50) {
            polarityPositiveMeansCharging = rawNow < 0
        }
        val posMeansCharging = polarityPositiveMeansCharging ?: true
        val isReceiving = when {
            !batPlugged -> false
            batStatus == BatteryManager.BATTERY_STATUS_DISCHARGING ||
                batStatus == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
            else -> if (posMeansCharging) rawNow > 0 else rawNow < 0
        }
        val signedMa = if (isReceiving) absMa else -absMa
        val (effectiveVoltMv, _) = VivoBatteryPowerHelper.resolveEffectiveVoltage(
            context = ctx,
            rawIntentVoltageMv = batVoltMv,
            batteryLevelPct = batLevel,
        )
        val voltV = if (effectiveVoltMv > 0) effectiveVoltMv / 1000f else 3.85f
        val watts = ((if (isReceiving) absMaDouble else -absMaDouble).toFloat() / 1000f) * voltV
        return watts to signedMa
    }

    @Suppress("DEPRECATION")
    private fun resolveForegroundGamePkg(ctx: Context): String {
        return runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching ""
            val tasks = am.getRunningTasks(8)
            var fallback = ""
            for (t in tasks) {
                val p = t.topActivity?.packageName.orEmpty()
                if (p.isEmpty() || p == FeatureRegistry.PKG_VIVO_GAMECUBE || p == "com.android.systemui") {
                    continue
                }
                val mode = readTaskWindowingMode(t)
                if (isFloatingWindowMode(mode)) {
                    // Ignore small floating / Vivo Freeform / PiP overlays on top of the game
                    continue
                }
                if (mode == WINDOWING_MODE_FULLSCREEN) {
                    return@runCatching p
                }
                if (fallback.isEmpty()) {
                    fallback = p
                }
            }
            fallback
        }.getOrDefault("")
    }

    private fun isFloatingWindowMode(mode: Int): Boolean =
        mode == WINDOWING_MODE_PINNED ||
            mode == WINDOWING_MODE_FREEFORM ||
            mode >= WINDOWING_MODE_OEM_FLOATING_MIN

    private fun readTaskWindowingMode(task: ActivityManager.RunningTaskInfo): Int = runCatching {
        val cfgField = task.javaClass.getField("configuration")
        val cfg = cfgField.get(task) ?: return@runCatching -1
        val winCfgField = cfg.javaClass.getField("windowConfiguration")
        val winCfg = winCfgField.get(cfg) ?: return@runCatching -1
        val getter = winCfg.javaClass.getMethod("getWindowingMode")
        (getter.invoke(winCfg) as? Int) ?: -1
    }.getOrDefault(-1)

    private fun resolveScreenResolution(ctx: Context): String = runCatching {
        val dm = ctx.resources.displayMetrics
        "${dm.widthPixels}x${dm.heightPixels}"
    }.getOrDefault("")

    private fun discoverActiveLayer(
        targetPkg: String,
        allowGenericFallback: Boolean = false,
    ): DiscoveredLayer? {
        val listOut = querySurfaceFlinger(arrayOf("--list"), maxLines = 4000)
        if (listOut.isBlank()) return null
        val pkgCandidates = ArrayList<String>()
        val genericCandidates = ArrayList<String>()
        val lines = listOut.lines()
        for (i in lines.lastIndex downTo 0) {
            val cleaned = normalizeSurfaceFlingerListLine(lines[i])
            if (isNoiseSurfaceFlingerLayer(cleaned, extraIgnoreToken = FeatureRegistry.PKG_VIVO_GAMECUBE)) {
                continue
            }
            if (targetPkg.isNotEmpty() && cleaned.contains(targetPkg)) {
                pkgCandidates.add(cleaned)
            } else if (cleaned.startsWith("SurfaceView[") || cleaned.contains("BLAST")) {
                genericCandidates.add(cleaned)
            }
        }
        val candidates = when {
            pkgCandidates.isNotEmpty() -> pkgCandidates
            allowGenericFallback -> genericCandidates
            else -> emptyList()
        }
        if (candidates.isEmpty()) return null

        val prioritized = candidates.sortedWith(
            compareByDescending<String> { surfaceFlingerLayerPriority(it, targetPkg) }
                .thenByDescending { extractSurfaceFlingerLayerId(it) },
        )

        val nowNs = System.nanoTime()
        var best: DiscoveredLayer? = null
        var bestActiveMotion = false
        var bestFresh = false
        var bestPrio = -1
        var bestFps = -1f

        for (c in prioritized.take(MAX_LAYER_PROBES)) {
            val out = querySurfaceFlinger(arrayOf("--latency", c))
            val parsed = parseSurfaceFlingerLatency(out, 0L)
            val ts = parsed.latestPresentNs
            val prio = surfaceFlingerLayerPriority(c, targetPkg)
            val fresh = ts > 0L && (nowNs - ts) in -500_000_000L..2_500_000_000L
            val activeMotion = fresh && (parsed.fps >= 5f || parsed.frameTimesMs.size >= 3)

            val better = when {
                best == null -> true
                activeMotion != bestActiveMotion -> activeMotion
                fresh != bestFresh -> fresh
                activeMotion -> when {
                    prio != bestPrio -> prio > bestPrio
                    parsed.fps != bestFps -> parsed.fps > bestFps
                    else -> ts > best.latestPresentNs
                }
                ts != best.latestPresentNs -> ts > best.latestPresentNs
                else -> prio > bestPrio
            }
            if (better) {
                best = DiscoveredLayer(name = c, latestPresentNs = ts, rawLatency = out)
                bestActiveMotion = activeMotion
                bestFresh = fresh
                bestPrio = prio
                bestFps = parsed.fps
            }
        }
        return best ?: prioritized.firstOrNull()?.let { DiscoveredLayer(it, 0L, "") }
    }

    @SuppressLint("PrivateApi", "BlockedPrivateApi")
    private fun querySurfaceFlinger(args: Array<String>, maxLines: Int = 400): String {
        val sf = sfBinderCache?.takeIf { it.isBinderAlive } ?: runCatching {
            val sm = Class.forName("android.os.ServiceManager")
            val getService = sm.getDeclaredMethod("getService", String::class.java)
            (getService.invoke(null, "SurfaceFlinger") as? IBinder)?.also { sfBinderCache = it }
        }.getOrNull() ?: return ""

        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull() ?: return ""
        val readPfd = pipe[0]
        val writePfd = pipe[1]
        return try {
            val future = sfDumpExec.submit {
                try {
                    sf.dump(writePfd.fileDescriptor, args)
                } catch (_: Throwable) {
                } finally {
                    runCatching { writePfd.close() }
                }
            }
            val sb = StringBuilder(4096)
            BufferedReader(InputStreamReader(FileInputStream(readPfd.fileDescriptor))).use { br ->
                var line = br.readLine()
                var count = 0
                while (line != null && count < maxLines) {
                    sb.append(line).append('\n')
                    line = br.readLine()
                    count++
                }
            }
            runCatching { future.get(800L, TimeUnit.MILLISECONDS) }
            sb.toString()
        } catch (_: Throwable) {
            ""
        } finally {
            runCatching { readPfd.close() }
            runCatching { writePfd.close() }
        }
    }

    @SuppressLint("PrivateApi")
    private fun readSysProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        cls.getMethod("get", String::class.java, String::class.java).invoke(null, key, "") as? String ?: ""
    }.getOrDefault("")

    private fun readFirstLine(path: String): String? = runCatching {
        BufferedReader(FileReader(path)).use { it.readLine()?.trim() }
    }.getOrNull()

    private fun readFirstLineInt(path: String): Int? = readFirstLine(path)?.toIntOrNull()

    private fun localizedPanelButtonLabel(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Ghi FPS"
        "zh" -> "帧率记录"
        "ru" -> "Запись"
        else -> "FPS Rec"
    }

    private fun localizedStartToast(appName: String): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Đang ghi FPS cho $appName · Mở lại Bảng hiệu suất để dừng"
        "zh" -> "开始记录 $appName 帧率 · 重新打开性能面板停止"
        "ru" -> "Запись FPS для $appName · Откройте панель производительности, чтобы остановить"
        else -> "Recording FPS for $appName · Re-open Performance Panel to stop"
    }

    private fun localizedSavedToast(avgFps: Float, avgW: Float): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> String.format(Locale.US, "Đã lưu phiên ghi · AVG %.1f FPS · %.2fW (Xem trong OriginHooks)", avgFps, avgW)
        "zh" -> String.format(Locale.US, "已保存记录 · AVG %.1f FPS · %.2fW (在 OriginHooks 查看)", avgFps, avgW)
        else -> String.format(Locale.US, "Session saved · AVG %.1f FPS · %.2fW (View in OriginHooks)", avgFps, avgW)
    }

    private fun localizedAutoSavedToast(avgFps: Float, avgW: Float): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> String.format(Locale.US, "Đã tự lưu phiên ghi khi thoát game · AVG %.1f FPS · %.2fW", avgFps, avgW)
        "zh" -> String.format(Locale.US, "退出游戏已自动保存 · AVG %.1f FPS · %.2fW", avgFps, avgW)
        else -> String.format(Locale.US, "Auto-saved on game exit · AVG %.1f FPS · %.2fW", avgFps, avgW)
    }

    private fun localizedShortSessionToast(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Phiên ghi quá ngắn, chưa có dữ liệu"
        else -> "Recording too short — no samples saved"
    }

    private fun localizedSaveFailedToast(): String = when (Locale.getDefault().language.lowercase(Locale.ROOT)) {
        "vi" -> "Không gửi được báo cáo về OriginHooks"
        else -> "Failed sending session to OriginHooks"
    }

    companion object {
        private const val TAG = "OriginHooks/PerfRecGC"
        private const val TEMP_ROW_TAG = "oh_panel_temps_row"
        private const val BTN_TAG = "oh_perf_rec_panel_btn"
        private const val STANDALONE_ROW_TAG = "oh_perf_rec_standalone_row"
        private const val BTN_HEIGHT_DP = 24f
        private const val STANDALONE_ROW_HEIGHT_DP = 32f
        private const val MAX_INJECT_ATTEMPTS = 6
        private const val RETRY_DELAY_MS = 150L
        private const val FIRST_CHECKPOINT_SEC = 10
        private const val CHECKPOINT_INTERVAL_SEC = 15
        private const val MIN_BG_CHECKPOINT_GAP_MS = 3_000L
        private const val AUTO_STOP_LAYER_GONE_MS = 3_500L
        private const val AUTO_STOP_BACKGROUND_MS = 8_000L
        private const val MAX_TRAILING_ZERO_TRIM = 6
        private const val SYNC_FLUSH_TIMEOUT_MS = 1_200L
        private const val MAX_LAYER_PROBES = 12
        private const val WINDOWING_MODE_FULLSCREEN = 1
        private const val WINDOWING_MODE_PINNED = 2
        private const val WINDOWING_MODE_FREEFORM = 5
        private const val WINDOWING_MODE_OEM_FLOATING_MIN = 100

        private val COLOR_IDLE_BG: Int = Color.argb(34, 255, 255, 255)
        private val COLOR_IDLE_STROKE: Int = Color.argb(46, 255, 255, 255)
        private val COLOR_IDLE_DOT: Int = Color.parseColor("#FF4D6D")
        private val COLOR_IDLE_TEXT: Int = Color.argb(238, 255, 255, 255)
        private val COLOR_REC_BG: Int = Color.argb(72, 255, 59, 92)
        private val COLOR_REC_STROKE: Int = Color.argb(180, 255, 77, 109)
        private val COLOR_REC_ICON: Int = Color.parseColor("#FF5C77")
    }
}
