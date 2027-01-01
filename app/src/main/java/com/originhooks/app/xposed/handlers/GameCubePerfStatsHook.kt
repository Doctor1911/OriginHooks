package com.originhooks.app.xposed.handlers

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.hardware.display.DisplayManager
import android.os.BatteryManager
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Display
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.VivoBatteryPowerHelper
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.io.BufferedReader
import java.io.File
import java.io.FileInputStream
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/**
 * Live session statistics inside the GameCube performance panel.
 *
 * A background sampler (1 s cadence) collects:
 *  - game FPS from SurfaceFlinger layer timestamps — the same source the
 *    stock status panel uses (`dumpsys SurfaceFlinger --list` + per-layer
 *    frame times). GameCube's own `sp_game_fps_origin` cache is only
 *    written while frame interpolation is active, so it stays empty
 *    otherwise. Kept as a rolling history plus per-session aggregates
 *    (average / minimum / 1% low);
 *  - network ping (TCP connect timing) and jitter;
 *  - battery current and discharge forecast (remaining minutes), derived
 *    from `BatteryManager` current plus the %-per-minute slope;
 *  - game process PSS RAM and free device RAM.
 *
 * The UI is one flat, stock-styled section injected into
 * `performance_content_cl` after the shared split line: a clean area
 * sparkline followed by two compact metric rows (FPS aggregates, then
 * ping / battery / RAM) with the same typography and muted labels as the
 * stock status row, closed by a subtle divider matching the panel's own
 * split line. Anchoring follows the same technique as the temps hook.
 */
class GameCubePerfStatsHook(
    private val module: XposedInterface,
    private val prefsProvider: () -> SharedPreferences?,
) {
    private val enabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_GAMECUBE_PERF_STATS,
    )
    private val tempsEnabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_GAMECUBE_PANEL_TEMPS,
    )
    private val perfBenchEnabledKey = HookPreferences.featureEnabledKey(
        FeatureRegistry.FEATURE_PERF_BENCHMARK,
    )

    @Volatile
    private var enabled: Boolean = false

    @Volatile
    private var appCtx: Context? = null

    @Volatile
    private var hookClassLoader: ClassLoader? = null

    private val samplerStarted = AtomicBoolean(false)
    private var sampler: ScheduledExecutorService? = null

    // ---- sampler state (guarded by stateLock) ----
    private val stateLock = Any()
    private var sessionPkg: String? = null
    private var sessionStartElapsedMs: Long = 0L
    private val fpsHistory = ArrayDeque<Int>()
    private val fpsSession = ArrayList<Int>()
    private val pingHistory = ArrayDeque<Int>()
    @Volatile private var lastPingMs: Int = -1
    @Volatile private var lastJitterMs: Float = -1f
    @Volatile private var batPct: Int = -1
    @Volatile private var batCurrentMa: Int = 0
    @Volatile private var batWatts: Float = 0f
    @Volatile private var batVoltageMv: Int = 0
    @Volatile private var batCharging: Boolean = false
    @Volatile private var batPlugged: Boolean = false
    @Volatile private var batBypass: Boolean = false
    @Volatile private var chargingSignPositive: Boolean? = null
    @Volatile private var forecastMin: Int = -1
    @Volatile private var gameRamMb: Int = -1
    @Volatile private var freeRamMb: Int = -1
    @Volatile private var cpuPct: Int = -1
    @Volatile private var cpuGhz: Float = 0f
    @Volatile private var gpuPct: Int = -1
    @Volatile private var gpuMhz: Int = 0
    private var prevCpuTotal: Long = 0L
    private var prevCpuIdle: Long = 0L
    private var cachedCpuMaxFreqs: IntArray? = null
    private var batAnchorTsMs: Long = 0L
    private var batAnchorPct: Int = -1
    private var tick: Long = 0L

    private class MetricViews(
        val root: LinearLayout,
        val value: TextView,
        val label: TextView,
    )

    private class UiRefs(
        val block: StatsBlockView,
    )

    private class UpdaterState(
        val runnable: Runnable,
        val ui: UiRefs,
        val restoreLayout: (() -> Unit)? = null,
    )

    private val updaters = WeakHashMap<View, UpdaterState>()

    private val watchedPanels =
        java.util.Collections.newSetFromMap(WeakHashMap<View, Boolean>())

    private fun watchReattach(panel: View) {
        synchronized(watchedPanels) {
            if (!watchedPanels.add(panel)) return
        }
        panel.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (enabled) {
                    appCtx = v.context?.applicationContext ?: v.context
                    startSampler()
                    injectStats(v, attempt = 0)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                synchronized(updaters) {
                    updaters.remove(v)?.let { v.removeCallbacks(it.runnable) }
                }
            }
        })
    }

    fun install(classLoader: ClassLoader) {
        hookClassLoader = classLoader
        reloadConfig()
        hookPanelLifecycle(classLoader)
        module.log(Log.INFO, TAG, "GameCube perf stats installed (enabled=$enabled)")
    }

    fun cleanupForHotReload() {
        enabled = false
        runCatching { sampler?.shutdownNow() }
        sampler = null
        samplerStarted.set(false)
        runCatching { sfDumpExecutor?.shutdownNow() }
        sfDumpExecutor = null
        sfBinderCache = null
        cachedLayer = null
        cachedLayerPkg = null
        lastLayerScanMs = 0L
        fallbackActivePkg = null
        prevCpuTotal = 0L
        prevCpuIdle = 0L
        cachedCpuMaxFreqs = null
        chargingSignPositive = null
        cpuPct = -1
        cpuGhz = 0f
        gpuPct = -1
        gpuMhz = 0
        batWatts = 0f
        batVoltageMv = 0
        batPlugged = false
        batBypass = false
        synchronized(stateLock) {
            sessionStartElapsedMs = 0L
        }
        synchronized(updaters) {
            for ((panel, state) in updaters) {
                runCatching { panel.removeCallbacks(state.runnable) }
                runCatching {
                    panel.post {
                        runCatching {
                            (state.ui.block.parent as? ViewGroup)?.removeView(state.ui.block)
                            state.restoreLayout?.invoke()
                        }
                    }
                }
            }
            updaters.clear()
        }
    }

    fun onRemotePrefsChanged(key: String?) {
        if (key != null && key != enabledKey) return
        reloadConfig()
        module.log(Log.INFO, TAG, "GameCube perf stats enabled=$enabled")
    }

    private fun reloadConfig() {
        enabled = runCatching {
            prefsProvider()?.getBoolean(enabledKey, false) == true
        }.getOrDefault(false)
    }

    private fun tempsEnabled(): Boolean = runCatching {
        prefsProvider()?.getBoolean(tempsEnabledKey, false) == true
    }.getOrDefault(false)

    private fun perfRecStandaloneExpected(): Boolean = runCatching {
        val prefs = prefsProvider() ?: return false
        !tempsEnabled() &&
            prefs.getBoolean(perfBenchEnabledKey, false) &&
            prefs.getBoolean(HookPreferences.KEY_PERF_GAMECUBE_BTN, true)
    }.getOrDefault(false)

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
                            if (enabled) {
                                (chain.thisObject as? View)?.let { panel ->
                                    appCtx = panel.context?.applicationContext ?: panel.context
                                    startSampler()
                                    injectStats(panel, attempt = 0)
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
                                synchronized(updaters) {
                                    updaters.remove(panel)?.let { panel.removeCallbacks(it.runnable) }
                                }
                            }
                            chain.proceed()
                        }
                    hooked++
                }
            }
            // OriginOS 7 (GameCube 15.x) inflates the panel inside the
            // constructor and has no onAttachedToWindow override.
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
                            if (enabled) {
                                (chain.thisObject as? View)?.let { panel ->
                                    appCtx = panel.context?.applicationContext ?: panel.context
                                    startSampler()
                                    injectStats(panel, attempt = 0)
                                    watchReattach(panel)
                                }
                            }
                            res
                        }
                    hooked++
                }
            }
            module.log(Log.INFO, TAG, "Hooked performance panel lifecycle (stats) ($hooked methods, attachHook=$hasAttachHook)")
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Perf stats panel hook skipped: ${err.message}")
        }
    }

    // ---------------- sampler ----------------

    private fun startSampler() {
        if (!samplerStarted.compareAndSet(false, true)) return
        sampler = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "oh-perfstats").apply { isDaemon = true }
        }
        sampler?.scheduleWithFixedDelay({
            runCatching { sampleOnce() }
        }, 0L, 1L, TimeUnit.SECONDS)
    }

    @Volatile
    private var fallbackActivePkg: String? = null

    private fun hasAttachedPanel(): Boolean = synchronized(updaters) { updaters.isNotEmpty() }

    private fun resetSession() {
        val now = SystemClock.elapsedRealtime()
        synchronized(stateLock) {
            fpsHistory.clear()
            fpsSession.clear()
            pingHistory.clear()
            lastPingMs = -1
            lastJitterMs = -1f
            batAnchorPct = -1
            batAnchorTsMs = 0L
            forecastMin = -1
            sessionStartElapsedMs = now
        }
    }

    private fun sampleOnce() {
        if (!enabled) return
        val ctx = appCtx ?: return
        val cl = hookClassLoader ?: return
        val pkg = resolveGamePkg(ctx, cl)
        if (pkg == null) {
            if (hasAttachedPanel()) {
                updateCpuGpu()
                updateBattery(ctx)
            }
            return
        }
        tick++
        synchronized(stateLock) {
            if (sessionPkg != pkg) {
                sessionPkg = pkg
                sessionStartElapsedMs = SystemClock.elapsedRealtime()
                fpsHistory.clear()
                fpsSession.clear()
                pingHistory.clear()
                lastPingMs = -1
                lastJitterMs = -1f
                batAnchorPct = -1
                batAnchorTsMs = 0L
                forecastMin = -1
                gameRamMb = -1
            } else if (sessionStartElapsedMs <= 0L) {
                sessionStartElapsedMs = SystemClock.elapsedRealtime()
            }
        }
        val fps = readGameFps(ctx, pkg)
        if (fps > 0) {
            synchronized(stateLock) {
                fpsHistory.addLast(fps)
                while (fpsHistory.size > HISTORY_CAP) fpsHistory.removeFirst()
                fpsSession.add(fps)
                while (fpsSession.size > SESSION_CAP) fpsSession.removeAt(0)
            }
        }
        updateCpuGpu()
        if (tick % 3L == 0L) {
            val ping = measurePingMs()
            synchronized(stateLock) {
                if (ping > 0) {
                    lastPingMs = ping
                    val prev = pingHistory.lastOrNull()
                    pingHistory.addLast(ping)
                    while (pingHistory.size > 12) pingHistory.removeFirst()
                    if (prev != null) {
                        val diffs = pingHistory.zipWithNext { a, b -> kotlin.math.abs(b - a) }
                        lastJitterMs = if (diffs.isEmpty()) 0f else diffs.average().toFloat()
                    }
                }
            }
        }
        if (tick % 2L == 0L) updateRam(ctx, cl, pkg)
        updateBattery(ctx)
    }

    private fun updateCpuGpu() {
        val (cPct, cGhz) = readCpuMetrics()
        val (gPct, gMhz) = readGpuMetrics()
        cpuPct = cPct
        cpuGhz = cGhz
        gpuPct = gPct
        gpuMhz = gMhz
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
        val statPct = readProcStatCpuPercent()
        val pct = when {
            statPct >= 0 -> statPct
            maxSum > 0L -> ((curSum * 100f) / maxSum).roundToInt().coerceIn(0, 100)
            else -> -1
        }
        return pct to ghz
    }

    private fun readProcStatCpuPercent(): Int {
        val line = readFirstLine("/proc/stat") ?: return -1
        if (!line.startsWith("cpu ")) return -1
        val parts = line.substring(4).trim().split(REGEX_WHITESPACE)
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
        val qcomBusy = readFirstLine("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")
        if (!qcomBusy.isNullOrEmpty()) {
            val pct = qcomBusy.replace("%", "").trim().toFloatOrNull()?.roundToInt()?.coerceIn(0, 100)
            if (pct != null) {
                val clkHz = readFirstLineLong("/sys/class/kgsl/kgsl-3d0/gpuclk")
                val mhz = when {
                    clkHz > 1_000_000L -> (clkHz / 1_000_000L).toInt()
                    clkHz > 1_000L -> (clkHz / 1_000L).toInt()
                    else -> readFirstLineInt("/sys/class/kgsl/kgsl-3d0/clock_mhz").coerceAtLeast(0)
                }
                return pct to mhz
            }
        }
        val mtkGed = readFirstLine("/sys/kernel/ged/hal/gpu_utilization")
        if (!mtkGed.isNullOrEmpty()) {
            val firstToken = mtkGed.trim().split(' ').firstOrNull()?.toFloatOrNull()
            if (firstToken != null) {
                return firstToken.roundToInt().coerceIn(0, 100) to readMtkGpuMhz()
            }
        }
        val mtkMali = readFirstLine("/proc/mtk_mali/utilization")
            ?: readFirstLine("/proc/mtk_mali/gpu_utilization")
            ?: readFirstLine("/proc/mali/utilization")
        if (!mtkMali.isNullOrEmpty()) {
            val num = REGEX_DIGITS.find(mtkMali)?.value?.toIntOrNull()
            if (num != null) {
                return num.coerceIn(0, 100) to readMtkGpuMhz()
            }
        }
        return -1 to 0
    }

    private fun readMtkGpuMhz(): Int {
        val status = readWholeShortFile("/proc/gpufreqv2/gpufreq_status")
        if (status.isNotEmpty()) {
            val khz = REGEX_MTK_FREQ.find(status)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (khz != null && khz > 0) {
                return if (khz > 10_000) khz / 1000 else khz
            }
        }
        val varDump = readWholeShortFile("/proc/gpufreq/gpufreq_var_dump")
        if (varDump.isNotEmpty()) {
            val khz = REGEX_MTK_FREQ.find(varDump)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (khz != null && khz > 0) {
                return if (khz > 10_000) khz / 1000 else khz
            }
        }
        return 0
    }

    private fun readFirstLineInt(path: String): Int =
        readFirstLine(path)?.toIntOrNull() ?: 0

    private fun readFirstLineLong(path: String): Long =
        readFirstLine(path)?.toLongOrNull() ?: 0L

    private fun readWholeShortFile(path: String): String = runCatching {
        File(path).bufferedReader().use { br ->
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

    @Suppress("DEPRECATION")
    private fun resolveGamePkg(ctx: Context, cl: ClassLoader): String? {
        val fromCl = pkgFromCl(cl)
        if (!fromCl.isNullOrEmpty() && !isNonGameSystemPackage(fromCl)) {
            fallbackActivePkg = null
            return fromCl
        }
        val panelOpen = hasAttachedPanel()
        val trackedFallback = fallbackActivePkg
        if (!panelOpen && trackedFallback == null) return null

        val topApp = runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching null
            val tasks = am.getRunningTasks(4)
            for (t in tasks) {
                val p = t.topActivity?.packageName.orEmpty()
                if (p.isEmpty() || isOverlayPackage(p)) continue
                return@runCatching if (isNonGameSystemPackage(p)) null else p
            }
            null
        }.getOrNull()

        if (topApp == null) {
            fallbackActivePkg = null
            return null
        }
        if (panelOpen) {
            fallbackActivePkg = topApp
            return topApp
        }
        return if (topApp == trackedFallback) {
            topApp
        } else {
            fallbackActivePkg = null
            null
        }
    }

    private fun isOverlayPackage(pkg: String): Boolean =
        pkg == FeatureRegistry.PKG_VIVO_GAMECUBE ||
            pkg == "com.vivo.gameassistant" ||
            pkg == "com.android.systemui" ||
            pkg == "com.vivo.upslide" ||
            pkg == "android"

    private fun isNonGameSystemPackage(pkg: String): Boolean {
        if (isOverlayPackage(pkg) ||
            pkg == "com.android.settings" ||
            pkg == "com.originhooks.app"
        ) {
            return true
        }
        return pkg.startsWith("com.bbk.launcher") ||
            pkg.startsWith("com.android.launcher") ||
            pkg.contains("launcher", ignoreCase = true)
    }

    private fun pkgFromCl(cl: ClassLoader): String? {
        val candidates = listOf(
            Triple("b7.u", "l0", "X0"),                    // OS5
            Triple("com.vivo.gameassistant.p", "V", "O0"), // OS6
            Triple("com.vivo.gameassistant.r", "V", "U0"), // OS7
        )
        for ((clsName, factory, getter) in candidates) {
            val pkg = runCatching {
                val inst = Class.forName(clsName, false, cl).getMethod(factory).invoke(null) ?: return@runCatching null
                inst.javaClass.methods.firstOrNull { it.name == getter && it.parameterCount == 0 }?.invoke(inst) as? String
            }.getOrNull()
            if (!pkg.isNullOrEmpty()) return pkg
        }
        return null
    }

    @Volatile
    private var cachedLayer: String? = null

    @Volatile
    private var cachedLayerPkg: String? = null

    @Volatile
    private var lastLayerScanMs: Long = 0L

    @Volatile
    private var sfBinderCache: IBinder? = null

    @Volatile
    private var sfDumpExecutor: ExecutorService? = null

    /**
     * Measure real game FPS via SurfaceFlinger Binder dump (with direct
     * `/system/bin/dumpsys` fallback), active multi-layer probing, automatic
     * stale-layer invalidation, and kernel `measured_fps` fallback.
     */
    private fun readGameFps(ctx: Context, pkg: String): Int {
        val nowMs = SystemClock.elapsedRealtime()
        val maxRefresh = readDisplayRefreshMax(ctx)

        val needScan = cachedLayerPkg != pkg ||
            (cachedLayer.isNullOrEmpty() && nowMs - lastLayerScanMs >= LAYER_RETRY_COOLDOWN_MS) ||
            (!cachedLayer.isNullOrEmpty() && nowMs - lastLayerScanMs >= LAYER_RESCAN_MS)
        if (needScan) {
            cachedLayer = discoverActiveGameLayer(pkg)
            cachedLayerPkg = pkg
            lastLayerScanMs = nowMs
        }

        val layer = cachedLayer
        if (!layer.isNullOrEmpty()) {
            val latencyOut = querySurfaceFlinger(arrayOf("--latency", layer))
            val (fps, fresh) = parseLatencyFps(latencyOut, System.nanoTime(), maxRefresh)
            if (fresh) return fps

            // Layer went stale or was recreated (e.g. splash -> gameplay swap):
            // invalidate cache and re-probe immediately if cooldown permits.
            cachedLayer = null
            if (nowMs - lastLayerScanMs >= LAYER_RETRY_COOLDOWN_MS) {
                val rediscovered = discoverActiveGameLayer(pkg)
                cachedLayer = rediscovered
                cachedLayerPkg = pkg
                lastLayerScanMs = nowMs
                if (!rediscovered.isNullOrEmpty() && rediscovered != layer) {
                    val retryOut = querySurfaceFlinger(arrayOf("--latency", rediscovered))
                    val (retryFps, retryFresh) = parseLatencyFps(retryOut, System.nanoTime(), maxRefresh)
                    if (retryFresh) return retryFps
                }
            }
        }

        val kernelFps = readKernelMeasuredFps(maxRefresh)
        if (kernelFps > 0) return kernelFps

        return -1
    }

    private fun parseLatencyFps(latencyOut: String, nowNs: Long, maxRefresh: Float): Pair<Int, Boolean> {
        if (latencyOut.isBlank()) return -1 to false
        val timestamps = ArrayList<Long>(128)
        for (line in latencyOut.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("--")) continue
            val parts = trimmed.split('\t')
            if (parts.size == 3) {
                val t1 = parts[1].toLongOrNull() ?: continue
                if (t1 > 0L && t1 != Long.MAX_VALUE) {
                    timestamps.add(t1)
                }
            }
        }
        if (timestamps.isEmpty()) return -1 to false
        val latest = timestamps.last()
        if (nowNs - latest > STALE_NS) return -1 to false

        val cutoff = nowNs - 1_000_000_000L
        var count = 0
        var earliestInWindow = latest
        for (i in timestamps.lastIndex downTo 0) {
            val t = timestamps[i]
            if (t < cutoff) break
            count++
            earliestInWindow = t
        }
        if (count <= 0) return -1 to true
        if (count == 1) return 1 to true

        val spanNs = (latest - earliestInWindow).coerceAtLeast(1L)
        val rawFps = if (
            timestamps.size >= 115 ||
            (earliestInWindow > nowNs - 900_000_000L && nowNs - latest < 120_000_000L && spanNs >= 150_000_000L)
        ) {
            ((count - 1).toDouble() * 1_000_000_000.0 / spanNs.toDouble()).toFloat()
        } else {
            count.toFloat()
        }
        val clamped = rawFps.coerceIn(1f, (maxRefresh + 2f).coerceAtLeast(60f)).roundToInt()
        return clamped to true
    }

    private fun discoverActiveGameLayer(targetPkg: String): String? {
        val listOut = querySurfaceFlinger(arrayOf("--list"))
        if (listOut.isBlank()) return null

        val pkgCandidates = ArrayList<String>()
        val genericCandidates = ArrayList<String>()
        val lines = listOut.lines()
        for (i in lines.lastIndex downTo 0) {
            val line = lines[i].trim()
            if (line.isEmpty() || isIgnoredOverlayLayer(line)) continue
            val cleaned = if (line.startsWith("RequestedLayerState")) {
                val start = line.indexOf('{')
                val end = line.indexOf(" parentId")
                if (start >= 0 && end > start) line.substring(start + 1, end).trim() else line
            } else {
                line
            }
            if (cleaned.isEmpty()) continue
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

        val nowNs = System.nanoTime()
        pickBestFreshLayer(pkgCandidates, nowNs)?.let { return it }
        return pickBestFreshLayer(genericCandidates, nowNs)
    }

    private fun isIgnoredOverlayLayer(line: String): Boolean =
        line.contains("StatusBar") ||
            line.contains("NavigationBar") ||
            line.contains("EdgeGameModeView") ||
            line.contains("InputMethod") ||
            line.contains("Wallpaper") ||
            line.contains("ScreenDecor") ||
            line.contains("NotificationShade") ||
            line.contains("OriginHooks") ||
            line.contains(FeatureRegistry.PKG_VIVO_GAMECUBE) ||
            line.contains("com.vivo.gameassistant") ||
            line.contains("PointerLocation")

    private fun layerPriority(name: String): Int = when {
        name.contains("SurfaceView") && name.contains("BLAST") -> 4
        name.contains("SurfaceView") -> 3
        name.contains("BLAST") -> 2
        else -> 1
    }

    private fun pickBestFreshLayer(candidates: List<String>, nowNs: Long): String? {
        if (candidates.isEmpty()) return null
        val prioritized = candidates.sortedByDescending { layerPriority(it) }
        var bestLayer: String? = null
        var bestRecentCount = -1
        var bestPriority = -1
        var bestLatestTs = 0L
        val cutoffNs = nowNs - 1_000_000_000L

        for (layer in prioritized.take(MAX_LAYER_PROBES)) {
            val out = querySurfaceFlinger(arrayOf("--latency", layer))
            if (out.isBlank()) continue
            var recentCount = 0
            var latestTs = 0L
            for (l in out.lineSequence()) {
                val parts = l.trim().split('\t')
                if (parts.size == 3) {
                    val t1 = parts[1].toLongOrNull() ?: continue
                    if (t1 > 0L && t1 != Long.MAX_VALUE) {
                        if (t1 >= cutoffNs) recentCount++
                        if (t1 > latestTs) latestTs = t1
                    }
                }
            }
            if (latestTs <= 0L || nowNs - latestTs > STALE_NS) continue
            val prio = layerPriority(layer)
            val better = recentCount > bestRecentCount ||
                (recentCount == bestRecentCount && prio > bestPriority) ||
                (recentCount == bestRecentCount && prio == bestPriority && latestTs > bestLatestTs)
            if (better) {
                bestLayer = layer
                bestRecentCount = recentCount
                bestPriority = prio
                bestLatestTs = latestTs
            }
        }
        return bestLayer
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
                Thread(r, "oh-perfstats-sf").apply { isDaemon = true }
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
                    if (sb.length > MAX_SF_DUMP_CHARS) break
                }
            }
            runCatching { future.get(2, TimeUnit.SECONDS) }
            sb.toString()
        } catch (_: Throwable) {
            ""
        } finally {
            runCatching { readPfd.close() }
            runCatching { writePfd.close() }
        }
    }

    private fun execDumpsysSurfaceFlingerDirect(args: Array<String>): String {
        var proc: Process? = null
        return try {
            val cmd = ArrayList<String>(args.size + 2).apply {
                add("/system/bin/dumpsys")
                add("SurfaceFlinger")
                addAll(args)
            }
            proc = ProcessBuilder(cmd)
                .redirectErrorStream(false)
                .start()
            val sb = StringBuilder(4096)
            BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                var line = br.readLine()
                while (line != null && sb.length <= MAX_SF_DUMP_CHARS) {
                    sb.append(line).append('\n')
                    line = br.readLine()
                }
            }
            proc.waitFor(2, TimeUnit.SECONDS)
            sb.toString()
        } catch (_: Throwable) {
            ""
        } finally {
            runCatching { proc?.destroyForcibly() }
        }
    }

    private fun readKernelMeasuredFps(maxRefresh: Float): Int {
        val cap = (maxRefresh + 2f).coerceAtLeast(60f)
        val qcomNodes = arrayOf(
            "/sys/class/drm/sde-crtc-0/measured_fps",
            "/sys/class/drm/sde-crtc-1/measured_fps",
            "/sys/class/graphics/fb0/measured_fps",
        )
        for (path in qcomNodes) {
            val line = readFirstLine(path) ?: continue
            val m = REGEX_MEASURED_FPS.find(line) ?: REGEX_LEADING_NUMBER.find(line)
            val v = m?.groupValues?.getOrNull(1)?.toFloatOrNull()
            if (v != null && v >= 1f) {
                return v.coerceIn(1f, cap).roundToInt()
            }
        }
        val fasFps = readFirstLine("/sys/rsc/fas/fps")?.let {
            REGEX_ANY_NUMBER.find(it)?.groupValues?.getOrNull(1)?.toFloatOrNull()
        }
        if (fasFps != null && fasFps >= 1f) {
            return fasFps.coerceIn(1f, cap).roundToInt()
        }
        return -1
    }

    private fun readDisplayRefreshMax(ctx: Context): Float {
        val dmRate = runCatching {
            val dm = ctx.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
            dm?.getDisplay(Display.DEFAULT_DISPLAY)?.refreshRate
        }.getOrNull()
        if (dmRate != null && dmRate in 30f..240f) return dmRate
        return runCatching {
            val wm = ctx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            @Suppress("DEPRECATION")
            wm?.defaultDisplay?.refreshRate ?: 240f
        }.getOrDefault(240f).coerceIn(30f, 240f)
    }

    private fun readFirstLine(path: String): String? = runCatching {
        File(path).bufferedReader().use { it.readLine()?.trim() }
    }.getOrNull()

    private fun measurePingMs(): Int {
        for (host in listOf("8.8.8.8", "1.1.1.1")) {
            var best = -1
            repeat(2) {
                val t0 = SystemClock.elapsedRealtime()
                val ok = runCatching {
                    Socket().use { s ->
                        s.connect(InetSocketAddress(host, 53), 700)
                    }
                    true
                }.getOrDefault(false)
                if (ok) {
                    val ms = (SystemClock.elapsedRealtime() - t0).toInt()
                    if (best < 0 || ms < best) best = ms
                }
            }
            if (best > 0) return best
        }
        return -1
    }

    private fun updateRam(ctx: Context, cl: ClassLoader, pkg: String) {
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val pid = gamePid(ctx, cl, pkg, am)
            if (pid > 0) {
                val infos = am.getProcessMemoryInfo(intArrayOf(pid))
                val pssKb = infos.firstOrNull()?.totalPss ?: 0
                if (pssKb > 0) gameRamMb = pssKb / 1024
            }
            val mi = ActivityManager.MemoryInfo()
            am.getMemoryInfo(mi)
            freeRamMb = (mi.availMem / 1024 / 1024).toInt()
        }
    }

    private fun gamePid(ctx: Context, cl: ClassLoader, pkg: String, am: ActivityManager): Int {
        for (clsName in listOf("com.vivo.gameassistant.utils.z0","com.vivo.gameassistant.utils.e0","com.vivo.gameassistant.utils.i0")) {
            val pid = runCatching {
                val util = Class.forName(clsName, false, cl)
                val m = util.methods.firstOrNull {
                    it.name == "P" && it.parameterCount == 2 &&
                        it.parameterTypes[0] == Context::class.java &&
                        it.parameterTypes[1] == String::class.java &&
                        (it.returnType == Integer.TYPE || it.returnType == java.lang.Integer.TYPE)
                } ?: return@runCatching 0
                (m.invoke(null, ctx, pkg) as? Number)?.toInt() ?: 0
            }.getOrDefault(0)
            if (pid > 0) return pid
        }
        // OS7: game pid is cached on the assistant manager (r.V().T0()).
        runCatching {
            val inst = Class.forName("com.vivo.gameassistant.r", false, cl).getMethod("V").invoke(null)
            val m = inst.javaClass.methods.firstOrNull {
                it.name == "T0" && it.parameterCount == 0 && it.returnType == Integer.TYPE
            } ?: return@runCatching
            val pid = (m.invoke(inst) as? Number)?.toInt() ?: -1
            if (pid > 0) return pid
        }
        // OS7 fallback: ActivityManagerNative.getPidByPkgName via m.A0(pkg).
        runCatching {
            val util = Class.forName("com.vivo.common.utils.m", false, cl)
            val m = util.methods.firstOrNull {
                it.name == "A0" && it.parameterCount == 1 &&
                    it.parameterTypes[0] == String::class.java &&
                    it.returnType == Integer.TYPE
            } ?: return@runCatching
            val pid = (m.invoke(null, pkg) as? Number)?.toInt() ?: -1
            if (pid > 0) return pid
        }
        return am.runningAppProcesses.firstOrNull { it.processName == pkg }?.pid ?: 0
    }

    private fun updateBattery(ctx: Context) {
        runCatching {
            val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val pct = if (level >= 0) level * 100 / scale else -1
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val voltageMv = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
            val statusCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL

            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val rawUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
            var signedMa = 0
            var signedMaPrecise = 0f
            var receivingCharge = statusCharging
            if (rawUa != Int.MIN_VALUE && rawUa != 0) {
                // Health HAL always reports in µA on API 29+; divide by 1000 cleanly even for
                // small bypass/trickle currents such as -7000 µA (-7 mA).
                val absMaDouble = kotlin.math.abs(rawUa.toLong()) / 1000.0
                val absMa = absMaDouble.roundToInt()
                // Auto-calibrate ONLY when genuinely unplugged & discharging; hardware bypass
                // charge reports plugged+CHARGING while discharging under load.
                if (!plugged && status == BatteryManager.BATTERY_STATUS_DISCHARGING && absMa >= 50) {
                    chargingSignPositive = rawUa < 0
                }
                val posMeansCharging = chargingSignPositive ?: true
                receivingCharge = when {
                    !plugged -> false
                    status == BatteryManager.BATTERY_STATUS_DISCHARGING ||
                        status == BatteryManager.BATTERY_STATUS_NOT_CHARGING -> false
                    else -> if (posMeansCharging) rawUa > 0 else rawUa < 0
                }
                signedMa = if (receivingCharge) absMa else -absMa
                signedMaPrecise = if (receivingCharge) absMaDouble.toFloat() else -absMaDouble.toFloat()
            } else {
                val sysfsMa = readSysfsCurrentMa(statusCharging)
                signedMa = sysfsMa
                signedMaPrecise = sysfsMa.toFloat()
                receivingCharge = plugged && sysfsMa > 0
            }

            val (effectiveVoltageMv, _) = VivoBatteryPowerHelper.resolveEffectiveVoltage(
                context = ctx,
                rawIntentVoltageMv = voltageMv,
                batteryLevelPct = pct,
            )
            val voltV = if (effectiveVoltageMv > 0) effectiveVoltageMv / 1000f else 3.85f
            val watts = (signedMaPrecise / 1000f) * voltV
            val isBypass = plugged &&
                status != BatteryManager.BATTERY_STATUS_FULL &&
                (
                    status == BatteryManager.BATTERY_STATUS_NOT_CHARGING ||
                        status == BatteryManager.BATTERY_STATUS_DISCHARGING ||
                        (!receivingCharge && kotlin.math.abs(signedMa) <= 80)
                    )

            synchronized(stateLock) {
                if (pct >= 0) {
                    batPct = pct
                    batCharging = receivingCharge && !isBypass
                    batPlugged = plugged
                    batBypass = isBypass
                    batVoltageMv = effectiveVoltageMv
                    batCurrentMa = signedMa
                    batWatts = watts
                    val ts = SystemClock.elapsedRealtime()
                    if (receivingCharge || isBypass) {
                        batAnchorPct = -1
                        forecastMin = -1
                    } else {
                        if (batAnchorPct < 0) {
                            batAnchorPct = pct
                            batAnchorTsMs = ts
                            forecastMin = -1
                        } else if (pct < batAnchorPct) {
                            val drop = batAnchorPct - pct
                            val elapsedMin = (ts - batAnchorTsMs) / 60000.0
                            if (drop >= 1 && elapsedMin >= 0.5) {
                                val rate = drop / elapsedMin // % per minute
                                forecastMin = if (rate > 0) (pct / rate).toInt() else -1
                            }
                            batAnchorPct = pct
                            batAnchorTsMs = ts
                        }
                    }
                }
            }
        }
    }

    private fun readSysfsCurrentMa(charging: Boolean): Int = runCatching {
        val candidates = listOf(
            "/sys/class/power_supply/battery/current_now",
            "/sys/class/power_supply/bq_bms/current_now",
        )
        for (path in candidates) {
            val raw = runCatching {
                java.io.File(path).bufferedReader().use { it.readLine()?.trim()?.toLongOrNull() }
            }.getOrNull() ?: continue
            if (raw == 0L) continue
            val ma = (kotlin.math.abs(raw) / 1000L).toInt()
            if (ma > 0) return@runCatching if (charging) ma else -ma
        }
        0
    }.getOrDefault(0)

    private data class Snapshot(
        val history: List<Int>,
        val liveFps: Int,
        val targetFps: Int,
        val stabilityPct: Int,
        val sessionElapsedSec: Long,
        val avg: Int,
        val min: Int,
        val low1: Int,
        val cpuPct: Int,
        val cpuGhz: Float,
        val gpuPct: Int,
        val gpuMhz: Int,
        val ping: Int,
        val jitter: Float,
        val batPct: Int,
        val batMa: Int,
        val batWatts: Float,
        val charging: Boolean,
        val bypass: Boolean,
        val forecast: Int,
        val gameRamMb: Int,
        val freeRamMb: Int,
    )

    private fun snapshot(): Snapshot = synchronized(stateLock) {
        val hist = fpsHistory.toList()
        val sess = fpsSession
        val avg = if (sess.isEmpty()) -1 else sess.average().toInt()
        val min = sess.minOrNull() ?: -1
        val liveFps = hist.lastOrNull() ?: -1
        val low1: Int
        val targetFps: Int
        val stabilityPct: Int
        if (sess.isEmpty()) {
            low1 = -1
            targetFps = -1
            stabilityPct = -1
        } else {
            val sorted = sess.sorted()
            val n = maxOf(1, sorted.size / 100)
            low1 = sorted.take(n).average().toInt()
            val p90Idx = ((sorted.size - 1) * 90 / 100).coerceIn(0, sorted.lastIndex)
            targetFps = sorted[p90Idx].coerceAtLeast(1)
            if (sess.size >= 3) {
                val floor = minOf((targetFps * 0.90f).toInt(), (targetFps - 4).coerceAtLeast(1))
                val stableCount = sess.count { it >= floor }
                stabilityPct = ((stableCount * 100f) / sess.size).roundToInt().coerceIn(0, 100)
            } else {
                stabilityPct = -1
            }
        }
        val elapsedSec = if (sessionStartElapsedMs > 0L) {
            ((SystemClock.elapsedRealtime() - sessionStartElapsedMs) / 1000L).coerceAtLeast(0L)
        } else {
            0L
        }
        Snapshot(
            history = hist,
            liveFps = liveFps,
            targetFps = targetFps,
            stabilityPct = stabilityPct,
            sessionElapsedSec = elapsedSec,
            avg = avg,
            min = min,
            low1 = low1,
            cpuPct = cpuPct,
            cpuGhz = cpuGhz,
            gpuPct = gpuPct,
            gpuMhz = gpuMhz,
            ping = lastPingMs,
            jitter = lastJitterMs,
            batPct = batPct,
            batMa = batCurrentMa,
            batWatts = batWatts,
            charging = batCharging,
            bypass = batBypass,
            forecast = forecastMin,
            gameRamMb = gameRamMb,
            freeRamMb = freeRamMb,
        )
    }

    // ---------------- UI ----------------

    private class FpsGraphView(ctx: Context) : View(ctx) {
        var values: List<Int> = emptyList()
        var targetRef: Int = -1
        private val density = resources.displayMetrics.density
        private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f * density
            color = COLOR_LINE
            strokeJoin = Paint.Join.ROUND
            strokeCap = Paint.Cap.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * density
            color = COLOR_BASE
        }
        private val refPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 0.9f * density
            color = COLOR_REF_LINE
            pathEffect = DashPathEffect(floatArrayOf(3f * density, 3f * density), 0f)
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val haloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val linePath = Path()
        private val fillPath = Path()

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val padH = 3f * density
            val topPad = 5f * density
            val baselineY = h - 2f * density
            canvas.drawLine(padH, baselineY, w - padH, baselineY, basePaint)
            val visible = values.takeLast(GRAPH_POINTS)
            if (visible.isEmpty()) return
            val peak = visible.maxOrNull()?.coerceAtLeast(0) ?: 0
            val scaleMax = when {
                peak <= 60 -> 60f
                peak <= 90 -> 90f
                peak <= 120 -> 120f
                peak <= 144 -> 144f
                peak <= 180 -> 180f
                else -> 240f
            }
            val startX = padH
            val endX = w - padH
            val spanW = endX - startX
            val usableH = (baselineY - topPad).coerceAtLeast(1f)
            fun yOf(v: Int): Float {
                val clamped = v.coerceIn(0, scaleMax.toInt()).toFloat()
                return baselineY - usableH * (clamped / scaleMax)
            }
            if (targetRef > 0) {
                val ry = yOf(targetRef)
                canvas.drawLine(startX, ry, endX, ry, refPaint)
            }
            linePath.reset()
            fillPath.reset()
            if (visible.size == 1) {
                val y = yOf(visible[0])
                linePath.moveTo(startX, y)
                linePath.lineTo(endX, y)
                fillPath.moveTo(startX, baselineY)
                fillPath.lineTo(startX, y)
                fillPath.lineTo(endX, y)
                fillPath.lineTo(endX, baselineY)
                fillPath.close()
                fillPaint.shader = LinearGradient(
                    0f,
                    topPad,
                    0f,
                    baselineY,
                    COLOR_FILL_TOP,
                    COLOR_FILL_BOTTOM,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawPath(fillPath, fillPaint)
                canvas.drawPath(linePath, linePaint)
                drawPoint(canvas, endX, y, visible[0])
                return
            }
            // Spread the samples collected so far across the full width so
            // the sparkline is readable right away instead of hugging the
            // right edge until the 3-minute history fills up.
            val stepX = spanW / (visible.size - 1).toFloat()
            var lx = 0f
            var ly = 0f
            var lastV = 0
            for ((i, raw) in visible.withIndex()) {
                val x = startX + i * stepX
                val y = yOf(raw)
                if (i == 0) {
                    linePath.moveTo(x, y)
                    fillPath.moveTo(x, baselineY)
                    fillPath.lineTo(x, y)
                } else {
                    linePath.lineTo(x, y)
                    fillPath.lineTo(x, y)
                }
                lx = x
                ly = y
                lastV = raw
            }
            fillPath.lineTo(lx, baselineY)
            fillPath.close()
            fillPaint.shader = LinearGradient(
                0f,
                topPad,
                0f,
                baselineY,
                COLOR_FILL_TOP,
                COLOR_FILL_BOTTOM,
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(fillPath, fillPaint)
            canvas.drawPath(linePath, linePaint)
            drawPoint(canvas, lx, ly, lastV)
        }

        private fun drawPoint(canvas: Canvas, x: Float, y: Float, value: Int) {
            val low = value in 1..34
            val color = if (low) COLOR_WARN else COLOR_LINE
            haloPaint.color = Color.argb(76, Color.red(color), Color.green(color), Color.blue(color))
            dotPaint.color = if (low) COLOR_WARN else Color.WHITE
            canvas.drawCircle(x, y, 4.2f * density, haloPaint)
            canvas.drawCircle(x, y, 2.1f * density, dotPaint)
        }
    }

    private class LoadBarView(ctx: Context, private val coolColor: Int) : View(ctx) {
        private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = COLOR_BAR_TRACK
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val rect = RectF()
        private var fraction: Float = 0f
        private var fillColor: Int = coolColor

        fun setPercent(pct: Int) {
            val f = if (pct < 0) 0f else (pct / 100f).coerceIn(0f, 1f)
            val c = when {
                pct >= 85 -> COLOR_HOT
                pct >= 65 -> COLOR_WARN
                else -> coolColor
            }
            if (f != fraction || c != fillColor) {
                fraction = f
                fillColor = c
                invalidate()
            }
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val r = h / 2f
            rect.set(0f, 0f, w, h)
            canvas.drawRoundRect(rect, r, r, trackPaint)
            if (fraction > 0.01f) {
                val fillW = (w * fraction).coerceAtLeast(h)
                fillPaint.color = fillColor
                rect.set(0f, 0f, fillW.coerceAtMost(w), h)
                canvas.drawRoundRect(rect, r, r, fillPaint)
            }
        }
    }

    private class LoadMetricViews(
        val root: LinearLayout,
        val titleVal: TextView,
        val freqText: TextView,
        val bar: LoadBarView,
    )

    private class StatsBlockView(
        ctx: Context,
        onResetClick: () -> Unit,
    ) : LinearLayout(ctx) {
        val headerStatus: TextView
        val resetBtn: TextView
        val graph: FpsGraphView
        val cpuLoad: LoadMetricViews
        val gpuLoad: LoadMetricViews
        val avgMetric: MetricViews
        val minMetric: MetricViews
        val lowMetric: MetricViews
        val pingMetric: MetricViews
        val battMetric: MetricViews
        val ramMetric: MetricViews
        val fixedHeightPx: Int

        init {
            orientation = VERTICAL
            tag = BLOCK_TAG
            val density = resources.displayMetrics.density
            fun dp(v: Float): Int = (v * density).toInt().coerceAtLeast(1)
            fun dpf(v: Float): Float = v * density
            val medium = runCatching {
                Typeface.create("sans-serif-medium", Typeface.NORMAL)
            }.getOrDefault(Typeface.DEFAULT_BOLD)

            // Fixed line heights keep the block height deterministic, so the
            // stock refresh-rate section can be shifted below it before the
            // very first layout pass (no overlap flash while opening).
            val headerH = dp(17f)
            val graphTop = dp(3f)
            val graphH = dp(32f)
            val loadBarTop = dp(5f)
            val loadTitleH = dp(14f)
            val loadBarGap = dp(3f)
            val loadBarH = dp(4f)
            val loadSectionH = loadTitleH + loadBarGap + loadBarH
            val labelGap = dp(1.5f)
            val fpsValueH = dp(15.5f)
            val fpsLabelH = dp(9f)
            val secValueH = dp(14f)
            val secLabelH = dp(9f)
            val row1Top = dp(5f)
            val row2Top = dp(5f)
            val dividerTop = dp(5f)
            val dividerH = dp(1f)
            fixedHeightPx = headerH + graphTop + graphH +
                loadBarTop + loadSectionH +
                row1Top + fpsValueH + labelGap + fpsLabelH +
                row2Top + secValueH + labelGap + secLabelH +
                dividerTop + dividerH

            // Header strip: stability badge + elapsed session time + Reset pill
            headerStatus = TextView(ctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(9.5f))
                setTextColor(COLOR_DIM)
                typeface = medium
                includeFontPadding = false
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(0, headerH, 1f)
            }
            resetBtn = TextView(ctx).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(8.5f))
                setTextColor(COLOR_UNIT)
                typeface = medium
                includeFontPadding = false
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(7f), 0, dp(7f), 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dpf(8.5f)
                    setColor(COLOR_RESET_BG)
                }
                layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, headerH).apply {
                    leftMargin = dp(6f)
                }
                isClickable = true
                isFocusable = true
                setOnClickListener { v ->
                    runCatching { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                    onResetClick()
                }
            }
            addView(LinearLayout(ctx).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, headerH)
                addView(headerStatus)
                addView(resetBtn)
            })

            graph = FpsGraphView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, graphH).apply {
                    topMargin = graphTop
                }
            }
            addView(graph)

            fun loadBlock(coolColor: Int): LoadMetricViews {
                val titleVal = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(10f))
                    setTextColor(Color.WHITE)
                    typeface = medium
                    includeFontPadding = false
                    gravity = Gravity.START or Gravity.CENTER_VERTICAL
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(0, loadTitleH, 1f)
                }
                val freqText = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(8.5f))
                    setTextColor(COLOR_DIM)
                    includeFontPadding = false
                    gravity = Gravity.END or Gravity.CENTER_VERTICAL
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT, loadTitleH).apply {
                        leftMargin = dp(4f)
                    }
                }
                val topRow = LinearLayout(ctx).apply {
                    orientation = HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, loadTitleH)
                    addView(titleVal)
                    addView(freqText)
                }
                val bar = LoadBarView(ctx, coolColor).apply {
                    layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, loadBarH).apply {
                        topMargin = loadBarGap
                    }
                }
                val root = LinearLayout(ctx).apply {
                    orientation = VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, loadSectionH, 1f)
                    addView(topRow)
                    addView(bar)
                }
                return LoadMetricViews(root, titleVal, freqText, bar)
            }

            cpuLoad = loadBlock(COLOR_CPU_BAR)
            gpuLoad = loadBlock(COLOR_GPU_BAR)
            (gpuLoad.root.layoutParams as LinearLayout.LayoutParams).leftMargin = dp(10f)
            addView(LinearLayout(ctx).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, loadSectionH).apply {
                    topMargin = loadBarTop
                }
                addView(cpuLoad.root)
                addView(gpuLoad.root)
            })

            fun column(
                gravity: Int,
                valueSizeDp: Float,
                labelSizeDp: Float,
                valueH: Int,
                labelH: Int,
            ): MetricViews {
                val value = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(valueSizeDp))
                    setTextColor(Color.WHITE)
                    typeface = medium
                    includeFontPadding = false
                    this.gravity = gravity or Gravity.CENTER_VERTICAL
                    maxLines = 1
                    layoutParams = LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT,
                        valueH,
                    )
                    runCatching {
                        setAutoSizeTextTypeUniformWithConfiguration(
                            (valueSizeDp * 0.64f * density).toInt().coerceAtLeast(6),
                            (valueSizeDp * density).toInt().coerceAtLeast(8),
                            1,
                            TypedValue.COMPLEX_UNIT_PX,
                        )
                    }
                }
                val label = TextView(ctx).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, dpf(labelSizeDp))
                    setTextColor(COLOR_DIM)
                    includeFontPadding = false
                    this.gravity = gravity or Gravity.CENTER_VERTICAL
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    layoutParams = LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT,
                        labelH,
                    ).apply {
                        topMargin = labelGap
                    }
                    runCatching {
                        setAutoSizeTextTypeUniformWithConfiguration(
                            (labelSizeDp * 0.64f * density).toInt().coerceAtLeast(5),
                            (labelSizeDp * density).toInt().coerceAtLeast(7),
                            1,
                            TypedValue.COMPLEX_UNIT_PX,
                        )
                    }
                }
                val root = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    this.gravity = gravity
                    addView(value)
                    addView(label)
                    layoutParams = LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                }
                return MetricViews(root, value, label)
            }

            fun row(left: MetricViews, center: MetricViews, right: MetricViews, topMargin: Int): LinearLayout =
                LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LayoutParams.MATCH_PARENT,
                        LayoutParams.WRAP_CONTENT,
                    ).apply {
                        this.topMargin = topMargin
                    }
                    addView(left.root)
                    addView(center.root)
                    addView(right.root)
                }

            avgMetric = column(Gravity.START, 13f, 7.8f, fpsValueH, fpsLabelH)
            minMetric = column(Gravity.CENTER_HORIZONTAL, 13f, 7.8f, fpsValueH, fpsLabelH)
            lowMetric = column(Gravity.END, 13f, 7.8f, fpsValueH, fpsLabelH)
            addView(row(avgMetric, minMetric, lowMetric, row1Top))

            pingMetric = column(Gravity.START, 11.5f, 7.4f, secValueH, secLabelH)
            battMetric = column(Gravity.CENTER_HORIZONTAL, 11.5f, 7.4f, secValueH, secLabelH)
            ramMetric = column(Gravity.END, 11.5f, 7.4f, secValueH, secLabelH)
            addView(row(pingMetric, battMetric, ramMetric, row2Top))

            addView(View(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, dividerH).apply {
                    topMargin = dividerTop
                }
                setBackgroundColor(COLOR_DIVIDER)
            })
        }
    }

    private fun injectStats(panel: View, attempt: Int) {
        runCatching {
            val ctx = panel.context ?: return
            val pkg = ctx.packageName
            val res = panel.resources
            fun idOf(name: String): Int = res.getIdentifier(name, "id", pkg)

            val content = panel.findViewById<ViewGroup>(idOf("performance_content_cl")) ?: return
            val existingBlock = content.findViewWithTag<View>(BLOCK_TAG)
            if (existingBlock is StatsBlockView) {
                startUpdater(panel, UiRefs(existingBlock))
                return
            } else if (existingBlock != null) {
                // Stale StatsBlockView left over from an older module ClassLoader after Hot Reload:
                // remove it cleanly and undo its margin push before injecting the updated layout.
                val staleHeight = existingBlock.height.takeIf { it > 0 }
                    ?: existingBlock.layoutParams?.height?.takeIf { it > 0 }
                    ?: 0
                val staleTop = (existingBlock.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
                content.removeView(existingBlock)
                if (staleHeight > 0) {
                    val rl = content.findViewById<View>(idOf("tv_refresh_rate"))
                        ?.layoutParams as? ViewGroup.MarginLayoutParams
                    if (rl != null && rl.topMargin >= staleHeight + staleTop) {
                        rl.topMargin -= (staleHeight + staleTop)
                    }
                }
            }
            // If the temps row feature is on, wait briefly for its row:
            // the temps hook pushes the split line down by the chip-row
            // height, and our block anchors below that split line, so we
            // must inject after it has done its layout push.
            val tempsRow = content.findViewWithTag<View>(TEMP_ROW_TAG)
            if (tempsEnabled() && tempsRow == null && attempt < 6) {
                panel.postDelayed({ injectStats(panel, attempt + 1) }, 250L)
                return
            }
            val recRow = if (tempsRow == null) content.findViewWithTag<View>(PERF_REC_ROW_TAG) else null
            if (tempsRow == null && perfRecStandaloneExpected() && recRow == null && attempt < 6) {
                panel.postDelayed({ injectStats(panel, attempt + 1) }, 250L)
                return
            }
            val topInjectedRow = tempsRow ?: recRow

            val density = ctx.resources.displayMetrics.density
            fun dp(v: Float): Int = (v * density).toInt().coerceAtLeast(1)

            lateinit var block: StatsBlockView
            block = StatsBlockView(ctx) {
                resetSession()
                runCatching { updateUi(ctx, UiRefs(block)) }
            }

            val split = content.findViewById<View>(idOf("split_line_layout_refreshrate"))
            val refreshLabel = content.findViewById<View>(idOf("tv_refresh_rate"))
            val group = content.findViewById<View>(idOf("group_container_view"))
            val modeId = idOf("mode_shift_bar_layout")
            var restoreLayout: (() -> Unit)? = null
            if (split != null && refreshLabel != null) {
                if (split.id == 0) split.id = View.generateViewId()
                val splitIndex = content.indexOfChild(split)

                // Anchor the block below the stock split line and push the
                // refresh-rate section down by the fixed block height plus
                // the block's own top offset, keeping the stock section gap.
                // This is applied synchronously before the panel's first
                // layout so there is no overlap flash on open.
                val blockTopMargin = dp(6f)
                val refreshLp = refreshLabel.layoutParams as? ViewGroup.MarginLayoutParams
                val baseRefreshTop = refreshLp?.topMargin ?: 0
                val targetRefreshTop = baseRefreshTop + blockTopMargin + block.fixedHeightPx
                if (refreshLp != null && refreshLp.topMargin != targetRefreshTop) {
                    refreshLp.topMargin = targetRefreshTop
                }
                val lp = cloneParams(refreshLabel) ?: return
                retargetTopAnchor(lp, refreshLabel.layoutParams, split.id, split.id)
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = block.fixedHeightPx
                (lp as? ViewGroup.MarginLayoutParams)?.let { m ->
                    m.topMargin = blockTopMargin
                    m.leftMargin = dp(15f)
                    m.rightMargin = dp(15f)
                }
                block.layoutParams = lp
                content.addView(block, splitIndex + 1)

                // The target margin is absolute, and is re-applied on layout
                // changes in case stock resets or re-measures that label.
                val enforcePush = Runnable {
                    if (block.parent !== content) return@Runnable
                    val current = content.findViewById<View>(idOf("tv_refresh_rate"))
                        ?.layoutParams as? ViewGroup.MarginLayoutParams
                    if (current != null && current.topMargin != targetRefreshTop) {
                        current.topMargin = targetRefreshTop
                        content.requestLayout()
                    }
                }
                val pushListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                    enforcePush.run()
                }
                block.addOnLayoutChangeListener(pushListener)
                refreshLabel.addOnLayoutChangeListener(pushListener)
                restoreLayout = {
                    block.removeOnLayoutChangeListener(pushListener)
                    refreshLabel.removeOnLayoutChangeListener(pushListener)
                    val cur = content.findViewById<View>(idOf("tv_refresh_rate"))
                        ?.layoutParams as? ViewGroup.MarginLayoutParams
                    if (cur != null) {
                        cur.topMargin = baseRefreshTop
                        content.requestLayout()
                    }
                }
                panel.postDelayed({ enforcePush.run() }, 250L)
                panel.postDelayed({ enforcePush.run() }, 800L)
            } else if (group != null && modeId != 0) {
                // OriginOS 7 (GameCube 15.x): no split line / tv_refresh_rate.
                // Insert below the temps row when present (otherwise below the
                // mode bar) and re-anchor the group container below our block.
                val groupLp = group.layoutParams ?: return
                val lp = cloneParams(group) ?: return
                val anchorId = topInjectedRow?.let { row ->
                    if (row.id == 0) row.id = View.generateViewId()
                    row.id
                } ?: modeId
                if (topInjectedRow != null) {
                    retargetTopAnchor(lp, groupLp, modeId, anchorId)
                }
                lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                lp.height = ViewGroup.LayoutParams.WRAP_CONTENT
                (lp as? ViewGroup.MarginLayoutParams)?.let { m ->
                    m.topMargin = dp(6f)
                    m.leftMargin = dp(15f)
                    m.rightMargin = dp(15f)
                }
                val blockId = View.generateViewId()
                block.id = blockId
                block.layoutParams = lp
                content.addView(block)
                // The group container currently sits below tempsRow/mode bar.
                retargetTopAnchor(groupLp, groupLp, anchorId, blockId)
                if (anchorId != modeId) {
                    retargetTopAnchor(groupLp, groupLp, modeId, blockId)
                }
                restoreLayout = {
                    retargetTopAnchor(groupLp, groupLp, blockId, anchorId)
                    content.requestLayout()
                }
                content.requestLayout()
                module.log(Log.INFO, TAG, "Injected perf stats block into performance panel (OS7 layout)")
            } else {
                return
            }

            module.log(Log.INFO, TAG, "Injected perf stats block into performance panel")
            startUpdater(panel, UiRefs(block), restoreLayout)
        }.onFailure { err ->
            module.log(Log.WARN, TAG, "Perf stats injection skipped: ${err.message}")
        }
    }

    private fun cloneParams(srcView: View): ViewGroup.LayoutParams? {
        val srcLp = srcView.layoutParams ?: return null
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

    private fun retargetTopAnchor(
        lp: ViewGroup.LayoutParams,
        srcLp: ViewGroup.LayoutParams,
        fromId: Int,
        toId: Int,
    ) {
        if (fromId == 0 || toId == 0 || fromId == toId) return
        var fieldCls: Class<*>? = lp.javaClass
        while (fieldCls != null && fieldCls != ViewGroup.MarginLayoutParams::class.java) {
            for (field in fieldCls.declaredFields) {
                if (field.type != Integer.TYPE) continue
                runCatching {
                    field.isAccessible = true
                    if (field.getInt(srcLp) == fromId) field.setInt(lp, toId)
                }
            }
            fieldCls = fieldCls.superclass
        }
    }

    private fun findUi(panel: View): UiRefs? {
        val block = panel.findViewWithTag<View>(BLOCK_TAG) as? StatsBlockView ?: return null
        return UiRefs(block)
    }

    private fun startUpdater(
        panel: View,
        found: UiRefs?,
        restoreLayout: (() -> Unit)? = null,
    ) {
        synchronized(updaters) {
            if (updaters.containsKey(panel)) return
            val ui = found ?: findUi(panel) ?: return
            lateinit var runnable: Runnable
            runnable = Runnable {
                if (!panel.isAttachedToWindow) {
                    synchronized(updaters) { updaters.remove(panel) }
                    return@Runnable
                }
                runCatching { updateUi(panel.context, ui) }
                panel.postDelayed(runnable, UPDATE_INTERVAL_MS)
            }
            updaters[panel] = UpdaterState(runnable, ui, restoreLayout)
            panel.post(runnable)
        }
    }

    private fun lang(): String = Locale.getDefault().language

    private fun word(key: String): String = when (lang()) {
        "ru" -> when (key) {
            "avg" -> "ср. FPS"
            "min" -> "мин. FPS"
            "low" -> "1% low"
            "ping" -> "Пинг"
            "batt" -> "Батарея"
            "power" -> "Мощность"
            "charging" -> "зарядка"
            "bypass" -> "обход"
            "ram" -> "RAM"
            "ramGame" -> "RAM игры"
            "free" -> "своб."
            "freeTitle" -> "Свободно"
            "stability" -> "Стаб."
            "reset" -> "↻ Сброс"
            "hour" -> "ч"
            "minute" -> "м"
            else -> key
        }
        "zh" -> when (key) {
            "avg" -> "平均 FPS"
            "min" -> "最低 FPS"
            "low" -> "1% low"
            "ping" -> "延迟"
            "batt" -> "电池"
            "power" -> "功耗"
            "charging" -> "充电"
            "bypass" -> "旁路供电"
            "ram" -> "内存"
            "ramGame" -> "游戏内存"
            "free" -> "可用"
            "freeTitle" -> "可用内存"
            "stability" -> "稳帧"
            "reset" -> "↻ 重置"
            "hour" -> "时"
            "minute" -> "分"
            else -> key
        }
        "vi" -> when (key) {
            "avg" -> "TB FPS"
            "min" -> "thấp nhất"
            "low" -> "1% low"
            "ping" -> "Ping"
            "batt" -> "Pin"
            "power" -> "Công suất"
            "charging" -> "đang sạc"
            "bypass" -> "trực tiếp"
            "ram" -> "RAM"
            "ramGame" -> "RAM game"
            "free" -> "trống"
            "freeTitle" -> "Trống"
            "stability" -> "Ổn định"
            "reset" -> "↻ Đặt lại"
            "hour" -> "g"
            "minute" -> "p"
            else -> key
        }
        else -> when (key) {
            "avg" -> "avg FPS"
            "min" -> "min FPS"
            "low" -> "1% low"
            "ping" -> "Ping"
            "batt" -> "Battery"
            "power" -> "Power"
            "charging" -> "charging"
            "bypass" -> "bypass"
            "ram" -> "RAM"
            "ramGame" -> "Game RAM"
            "free" -> "free"
            "freeTitle" -> "Free"
            "stability" -> "Stable"
            "reset" -> "↻ Reset"
            "hour" -> "h"
            "minute" -> "m"
            else -> key
        }
    }

    private fun fmtElapsedTimer(totalSec: Long): String {
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        } else {
            String.format(Locale.US, "%02d:%02d", m, s)
        }
    }

    private fun fmtGbShort(mb: Int): String {
        val gb = mb / 1024f
        return if (gb >= 1f) String.format(Locale.getDefault(), "%.1fGB", gb)
        else "$mb MB"
    }

    private fun fmtSizeParts(mb: Int): Pair<String, String> {
        val gb = mb / 1024f
        return if (gb >= 1f) {
            String.format(Locale.getDefault(), "%.1f", gb) to "GB"
        } else {
            mb.toString() to "MB"
        }
    }

    private fun fmtDuration(totalMin: Int): String {
        val h = totalMin / 60
        val m = totalMin % 60
        if (lang() == "zh") {
            return if (h > 0) "${h}时${m}分" else "${m}分"
        }
        val hu = word("hour")
        val mu = word("minute")
        return if (h > 0) "$h$hu $m$mu" else "$m$mu"
    }

    private fun styledValue(
        main: String,
        unit: String? = null,
        color: Int = Color.WHITE,
    ): CharSequence {
        val sb = SpannableStringBuilder()
        val start = sb.length
        sb.append(main)
        sb.setSpan(
            ForegroundColorSpan(color),
            start,
            sb.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
        if (!unit.isNullOrEmpty()) {
            val unitStart = sb.length
            sb.append(" ").append(unit)
            sb.setSpan(
                RelativeSizeSpan(0.66f),
                unitStart,
                sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
            sb.setSpan(
                ForegroundColorSpan(COLOR_UNIT),
                unitStart,
                sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        return sb
    }

    private fun setLabel(tv: TextView, text: String) {
        if (tv.text?.toString() != text) tv.text = text
    }

    private fun updateUi(ctx: Context, ui: UiRefs) {
        val s = snapshot()
        val block = ui.block
        block.graph.values = s.history
        block.graph.targetRef = s.targetFps
        block.graph.invalidate()
        val locale = Locale.getDefault()

        // Header strip: live FPS + stability % + elapsed session time + Reset pill
        setLabel(block.resetBtn, word("reset"))
        val headerSb = SpannableStringBuilder()
        if (s.liveFps > 0) {
            val fpsText = "${s.liveFps} FPS"
            val st = headerSb.length
            headerSb.append(fpsText)
            headerSb.setSpan(
                ForegroundColorSpan(Color.WHITE),
                st,
                headerSb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (s.stabilityPct >= 0) {
            if (headerSb.isNotEmpty()) headerSb.append("  ·  ")
            val stabColor = when {
                s.stabilityPct >= 92 -> COLOR_CHARGE
                s.stabilityPct >= 75 -> COLOR_WARN
                else -> COLOR_HOT
            }
            val st = headerSb.length
            headerSb.append("${word("stability")} ${s.stabilityPct}%")
            headerSb.setSpan(
                ForegroundColorSpan(stabColor),
                st,
                headerSb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (s.sessionElapsedSec > 0L) {
            if (headerSb.isNotEmpty()) headerSb.append("  ·  ")
            val st = headerSb.length
            headerSb.append(fmtElapsedTimer(s.sessionElapsedSec))
            headerSb.setSpan(
                ForegroundColorSpan(COLOR_DIM),
                st,
                headerSb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        if (headerSb.isEmpty()) {
            headerSb.append("FPS")
            headerSb.setSpan(
                ForegroundColorSpan(COLOR_DIM),
                0,
                headerSb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
            )
        }
        block.headerStatus.text = headerSb

        // OS 7 style CPU & GPU load progress bars
        if (s.cpuPct >= 0) {
            val cpuColor = when {
                s.cpuPct >= 85 -> COLOR_HOT
                s.cpuPct >= 65 -> COLOR_WARN
                else -> Color.WHITE
            }
            block.cpuLoad.titleVal.text = styledValue("CPU ${s.cpuPct}%", color = cpuColor)
            setLabel(
                block.cpuLoad.freqText,
                if (s.cpuGhz >= 0.1f) String.format(locale, "%.1fGHz", s.cpuGhz) else "",
            )
        } else {
            block.cpuLoad.titleVal.text = styledValue("CPU —", color = COLOR_DIM)
            setLabel(block.cpuLoad.freqText, "")
        }
        block.cpuLoad.bar.setPercent(s.cpuPct)

        if (s.gpuPct >= 0) {
            val gpuColor = when {
                s.gpuPct >= 85 -> COLOR_HOT
                s.gpuPct >= 65 -> COLOR_WARN
                else -> Color.WHITE
            }
            block.gpuLoad.titleVal.text = styledValue("GPU ${s.gpuPct}%", color = gpuColor)
            setLabel(
                block.gpuLoad.freqText,
                if (s.gpuMhz > 0) "${s.gpuMhz}MHz" else "",
            )
        } else {
            block.gpuLoad.titleVal.text = styledValue("GPU —", color = COLOR_DIM)
            setLabel(block.gpuLoad.freqText, "")
        }
        block.gpuLoad.bar.setPercent(s.gpuPct)

        if (s.avg >= 0) {
            block.avgMetric.value.text = styledValue(s.avg.toString())
            block.minMetric.value.text = styledValue(s.min.toString())
            block.lowMetric.value.text = styledValue(s.low1.toString())
        } else {
            block.avgMetric.value.text = styledValue("—", color = COLOR_DIM)
            block.minMetric.value.text = styledValue("—", color = COLOR_DIM)
            block.lowMetric.value.text = styledValue("—", color = COLOR_DIM)
        }
        setLabel(block.avgMetric.label, word("avg"))
        setLabel(block.minMetric.label, word("min"))
        setLabel(block.lowMetric.label, word("low"))

        if (s.ping > 0) {
            block.pingMetric.value.text = styledValue(s.ping.toString(), "ms")
            val jitterPart = if (s.jitter >= 0f) " · ±${s.jitter.toInt()} ms" else ""
            setLabel(block.pingMetric.label, word("ping") + jitterPart)
        } else {
            block.pingMetric.value.text = styledValue("—", color = COLOR_DIM)
            setLabel(block.pingMetric.label, word("ping"))
        }

        // Power (W) + current (mA) + bypass/charging/forecast sub-label
        val absWatts = kotlin.math.abs(s.batWatts)
        if (s.batPct < 0) {
            block.battMetric.value.text = styledValue("—", color = COLOR_DIM)
            setLabel(block.battMetric.label, word("power"))
        } else if (s.bypass) {
            val wMain = if (absWatts >= 0.05f) {
                String.format(locale, "%.1f", s.batWatts)
            } else {
                "0.0"
            }
            block.battMetric.value.text = styledValue(wMain, "W", color = COLOR_CHARGE)
            val maSub = if (s.batMa != 0) " · ${s.batMa}mA" else ""
            setLabel(block.battMetric.label, "${word("bypass")}$maSub")
        } else if (s.charging) {
            if (absWatts >= 0.1f) {
                block.battMetric.value.text = styledValue(
                    String.format(locale, "+%.1f", absWatts),
                    "W",
                    color = COLOR_CHARGE,
                )
                val maSub = if (s.batMa > 0) " · +${s.batMa}mA" else ""
                setLabel(block.battMetric.label, "${word("charging")}$maSub")
            } else {
                block.battMetric.value.text = styledValue(word("charging"), color = COLOR_CHARGE)
                setLabel(block.battMetric.label, word("power"))
            }
        } else {
            if (absWatts >= 0.1f) {
                val wColor = when {
                    absWatts >= 7.5f -> COLOR_HOT
                    absWatts >= 5.0f -> COLOR_WARN
                    else -> Color.WHITE
                }
                block.battMetric.value.text = styledValue(
                    String.format(locale, "-%.1f", absWatts),
                    "W",
                    color = wColor,
                )
                val sub = when {
                    s.forecast > 0 -> "~${fmtDuration(s.forecast)}"
                    s.batMa != 0 -> "${s.batMa}mA"
                    else -> "${s.batPct}%"
                }
                setLabel(block.battMetric.label, "${word("power")} · $sub")
            } else if (s.forecast > 0) {
                block.battMetric.value.text = styledValue("~${fmtDuration(s.forecast)}")
                setLabel(block.battMetric.label, word("batt"))
            } else {
                block.battMetric.value.text = styledValue("${s.batPct}%")
                setLabel(block.battMetric.label, word("batt"))
            }
        }

        when {
            s.gameRamMb > 0 && s.freeRamMb > 0 -> {
                val (main, unit) = fmtSizeParts(s.gameRamMb)
                block.ramMetric.value.text = styledValue(main, unit)
                setLabel(
                    block.ramMetric.label,
                    "${word("ram")} · ${word("free")} ${fmtGbShort(s.freeRamMb)}",
                )
            }
            s.gameRamMb > 0 -> {
                val (main, unit) = fmtSizeParts(s.gameRamMb)
                block.ramMetric.value.text = styledValue(main, unit)
                setLabel(block.ramMetric.label, word("ramGame"))
            }
            s.freeRamMb > 0 -> {
                val (main, unit) = fmtSizeParts(s.freeRamMb)
                block.ramMetric.value.text = styledValue(main, unit)
                setLabel(block.ramMetric.label, word("freeTitle"))
            }
            else -> {
                block.ramMetric.value.text = styledValue("—", color = COLOR_DIM)
                setLabel(block.ramMetric.label, word("ram"))
            }
        }
    }

    companion object {
        private const val TAG = "OriginHooks/PerfStats"
        private const val BLOCK_TAG = "oh_perf_stats_block"
        private const val TEMP_ROW_TAG = "oh_panel_temps_row"
        private const val PERF_REC_ROW_TAG = "oh_perf_rec_standalone_row"
        private const val UPDATE_INTERVAL_MS = 1000L
        private const val LAYER_RESCAN_MS = 5_000L
        private const val LAYER_RETRY_COOLDOWN_MS = 2_000L
        private const val STALE_NS = 1_200_000_000L
        private const val MAX_LAYER_PROBES = 10
        private const val MAX_SF_DUMP_CHARS = 262_144
        private const val HISTORY_CAP = 240
        private const val SESSION_CAP = 20000
        private const val GRAPH_POINTS = 180

        private val REGEX_MEASURED_FPS = Regex("fps\\s*[:=]\\s*([0-9]+(?:\\.[0-9]+)?)", RegexOption.IGNORE_CASE)
        private val REGEX_LEADING_NUMBER = Regex("^([0-9]+(?:\\.[0-9]+)?)")
        private val REGEX_ANY_NUMBER = Regex("([0-9]+(?:\\.[0-9]+)?)")
        private val REGEX_WHITESPACE = Regex("\\s+")
        private val REGEX_DIGITS = Regex("\\d+")
        private val REGEX_MTK_FREQ = Regex("freq\\s*[:=]\\s*(\\d+)", RegexOption.IGNORE_CASE)

        private val COLOR_LINE: Int = Color.parseColor("#8FD4FF")
        private val COLOR_FILL_TOP: Int = Color.argb(72, 143, 212, 255)
        private val COLOR_FILL_BOTTOM: Int = Color.argb(0, 143, 212, 255)
        private val COLOR_BASE: Int = Color.argb(22, 255, 255, 255)
        private val COLOR_REF_LINE: Int = Color.argb(46, 143, 212, 255)
        private val COLOR_BAR_TRACK: Int = Color.argb(30, 255, 255, 255)
        private val COLOR_CPU_BAR: Int = Color.parseColor("#5AC8FA")
        private val COLOR_GPU_BAR: Int = Color.parseColor("#8E9BFF")
        private val COLOR_RESET_BG: Int = Color.argb(28, 255, 255, 255)
        private val COLOR_DIVIDER: Int = Color.argb(14, 255, 255, 255)
        private val COLOR_DIM: Int = Color.argb(153, 255, 255, 255)
        private val COLOR_UNIT: Int = Color.argb(204, 255, 255, 255)
        private val COLOR_WARN: Int = Color.parseColor("#FFCF44")
        private val COLOR_HOT: Int = Color.parseColor("#FF6B6B")
        private val COLOR_CHARGE: Int = Color.parseColor("#8BE8B0")
    }
}
