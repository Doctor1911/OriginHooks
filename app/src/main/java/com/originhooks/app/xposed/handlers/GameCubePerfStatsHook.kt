package com.originhooks.app.xposed.handlers

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import io.github.libxposed.api.XposedInterface
import java.net.InetSocketAddress
import java.net.Socket
import java.util.Locale
import java.util.WeakHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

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
    private val fpsHistory = ArrayDeque<Int>()
    private val fpsSession = ArrayList<Int>()
    private val pingHistory = ArrayDeque<Int>()
    @Volatile private var lastPingMs: Int = -1
    @Volatile private var lastJitterMs: Float = -1f
    @Volatile private var batPct: Int = -1
    @Volatile private var batCurrentMa: Int = 0
    @Volatile private var batCharging: Boolean = false
    @Volatile private var forecastMin: Int = -1
    @Volatile private var gameRamMb: Int = -1
    @Volatile private var freeRamMb: Int = -1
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
        synchronized(updaters) {
            for ((panel, state) in updaters) {
                runCatching { panel.removeCallbacks(state.runnable) }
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

    private fun sampleOnce() {
        val ctx = appCtx ?: return
        val cl = hookClassLoader ?: return
        tick++
        val pkg = pkgFromCl(cl)
        pkg?.let { pkg ->
            val fps = readGameFps(ctx, cl, pkg)
            if (fps > 0) {
                synchronized(stateLock) {
                    if (sessionPkg != pkg) {
                        sessionPkg = pkg
                        fpsHistory.clear()
                        fpsSession.clear()
                        batAnchorPct = -1
                        forecastMin = -1
                    }
                    fpsHistory.addLast(fps)
                    while (fpsHistory.size > HISTORY_CAP) fpsHistory.removeFirst()
                    fpsSession.add(fps)
                    while (fpsSession.size > SESSION_CAP) fpsSession.removeAt(0)
                }
            }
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
        }
        updateBattery(ctx)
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

    /**
     * Game FPS via SurfaceFlinger `--latency`, mirroring GameCube's own
     * FpsManager: discover the game layer from `--list`, find the newest
     * complete 3-column timestamp row, count frames presented in the
     * last 800 ms and scale by 1.25 (800 ms -> per-second). No root is
     * needed; GameCube runs the same shell commands.
     */
    private fun readGameFps(ctx: Context, cl: ClassLoader, pkg: String): Int {
        val layer = discoverLayer(pkg) ?: return -1
        val out = runShell("dumpsys SurfaceFlinger --latency \"$layer\"") ?: return -1
        val rows = out.lineSequence()
            .map { it.split("\t") }
            .filter { it.size == 3 && it[0].length == it[1].length && it[0] != "0" }
            .mapNotNull { parts ->
                val t = parts.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
                if (t == 0L) null else t
            }
            .toList()
        if (rows.size < 30) return -1
        val latest = rows.last()
        val cutoff = latest - 800_000_000L
        val count = rows.count { it in cutoff..latest }
        if (count <= 0) return -1
        val fps = count * 1.25f
        return if (fps in 1f..240f) fps.toInt() else -1
    }

    @Volatile
    private var cachedLayer: String? = null

    @Volatile
    private var cachedLayerPkg: String? = null

    private fun discoverLayer(pkg: String): String? {
        if (cachedLayer != null && cachedLayerPkg == pkg) return cachedLayer
        val list = runShell("dumpsys SurfaceFlinger --list") ?: return null
        val lines = list.lineSequence().toList()
        val re = Regex(".*" + Regex.escape(pkg) + "/.*|SurfaceView.*" + Regex.escape(pkg) + ".")
        val candidates = lines.filter { re.matches(it.trim()) }
        if (candidates.isEmpty()) return null
        // Prefer the BLAST layer (holds the real buffer timestamps).
        val pick = candidates.firstOrNull { it.contains("(BLAST)") } ?: candidates.last()
        val layer = pick.substringAfter("{").substringBefore(" parentId").trim()
        if (layer.isNotEmpty()) {
            cachedLayer = layer
            cachedLayerPkg = pkg
        }
        return layer.ifEmpty { null }
    }

    private fun readLayerTimes(layer: String): List<Long>? {
        val out = runShell("dumpsys SurfaceFlinger --latency \"$layer\"") ?: return null
        val times = out.lineSequence()
            .map { it.split("\t") }
            .filter { it.size == 3 && it[0].length == it[1].length }
            .mapNotNull { it.getOrNull(1)?.toLongOrNull() }
            .filter { it != 0L }
            .toList()
        return times.ifEmpty { null }
    }

    private fun runShell(cmd: String): String? = runCatching {
        val proc = ProcessBuilder("sh", "-c", cmd)
            .redirectErrorStream(true)
            .start()
        val text = proc.inputStream.bufferedReader().use { it.readText() }
        proc.waitFor(4, TimeUnit.SECONDS)
        text.ifEmpty { null }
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
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val rawUa = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0
            var currentMa = if (rawUa == Int.MIN_VALUE || rawUa == 0) 0 else rawUa / 1000
            if (currentMa == 0) {
                // Some vivo builds report nothing through BatteryManager;
                // fall back to the power_supply sysfs node.
                currentMa = readSysfsCurrentMa(charging)
            }
            synchronized(stateLock) {
                if (pct >= 0) {
                    batPct = pct
                    batCharging = charging
                    batCurrentMa = currentMa
                    val ts = SystemClock.elapsedRealtime()
                    if (charging) {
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
        val avg: Int,
        val min: Int,
        val low1: Int,
        val ping: Int,
        val jitter: Float,
        val batPct: Int,
        val batMa: Int,
        val charging: Boolean,
        val forecast: Int,
        val gameRamMb: Int,
        val freeRamMb: Int,
    )

    private fun snapshot(): Snapshot = synchronized(stateLock) {
        val hist = fpsHistory.toList()
        val sess = fpsSession
        val avg = if (sess.isEmpty()) -1 else sess.average().toInt()
        val min = sess.minOrNull() ?: -1
        val low1 = if (sess.isEmpty()) {
            -1
        } else {
            val sorted = sess.sorted()
            val n = maxOf(1, sorted.size / 100)
            sorted.take(n).average().toInt()
        }
        Snapshot(
            history = hist,
            avg = avg,
            min = min,
            low1 = low1,
            ping = lastPingMs,
            jitter = lastJitterMs,
            batPct = batPct,
            batMa = batCurrentMa,
            charging = batCharging,
            forecast = forecastMin,
            gameRamMb = gameRamMb,
            freeRamMb = freeRamMb,
        )
    }

    // ---------------- UI ----------------

    private class FpsGraphView(ctx: Context) : View(ctx) {
        var values: List<Int> = emptyList()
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

    private class StatsBlockView(ctx: Context) : LinearLayout(ctx) {
        val graph: FpsGraphView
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
            val graphH = dp(36f)
            val labelGap = dp(2f)
            val fpsValueH = dp(16.5f)
            val fpsLabelH = dp(9.5f)
            val secValueH = dp(14.5f)
            val secLabelH = dp(9f)
            val row1Top = dp(4f)
            val row2Top = dp(5f)
            val dividerTop = dp(6f)
            val dividerH = dp(1f)
            fixedHeightPx = graphH + row1Top + fpsValueH + labelGap + fpsLabelH +
                row2Top + secValueH + labelGap + secLabelH + dividerTop + dividerH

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

            graph = FpsGraphView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, graphH)
            }
            addView(graph)

            avgMetric = column(Gravity.START, 13.5f, 8f, fpsValueH, fpsLabelH)
            minMetric = column(Gravity.CENTER_HORIZONTAL, 13.5f, 8f, fpsValueH, fpsLabelH)
            lowMetric = column(Gravity.END, 13.5f, 8f, fpsValueH, fpsLabelH)
            addView(row(avgMetric, minMetric, lowMetric, row1Top))

            pingMetric = column(Gravity.START, 12f, 7.5f, secValueH, secLabelH)
            battMetric = column(Gravity.CENTER_HORIZONTAL, 12f, 7.5f, secValueH, secLabelH)
            ramMetric = column(Gravity.END, 12f, 7.5f, secValueH, secLabelH)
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
            if (content.findViewWithTag<View>(BLOCK_TAG) != null) {
                startUpdater(panel, findUi(panel))
                return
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

            val density = ctx.resources.displayMetrics.density
            fun dp(v: Float): Int = (v * density).toInt().coerceAtLeast(1)

            val block = StatsBlockView(ctx)

            val split = content.findViewById<View>(idOf("split_line_layout_refreshrate"))
            val refreshLabel = content.findViewById<View>(idOf("tv_refresh_rate"))
            val group = content.findViewById<View>(idOf("group_container_view"))
            val modeId = idOf("mode_shift_bar_layout")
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
                panel.postDelayed({ enforcePush.run() }, 250L)
                panel.postDelayed({ enforcePush.run() }, 800L)
            } else if (group != null && modeId != 0) {
                // OriginOS 7 (GameCube 15.x): no split line / tv_refresh_rate.
                // Insert below the temps row when present (otherwise below the
                // mode bar) and re-anchor the group container below our block.
                val groupLp = group.layoutParams ?: return
                val lp = cloneParams(group) ?: return
                val anchorId = tempsRow?.let { row ->
                    if (row.id == 0) row.id = View.generateViewId()
                    row.id
                } ?: modeId
                if (tempsRow != null) {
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
                content.requestLayout()
                module.log(Log.INFO, TAG, "Injected perf stats block into performance panel (OS7 layout)")
            } else {
                return
            }

            module.log(Log.INFO, TAG, "Injected perf stats block into performance panel")
            startUpdater(panel, UiRefs(block))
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
        val block = panel.findViewWithTag<StatsBlockView>(BLOCK_TAG) ?: return null
        return UiRefs(block)
    }

    private fun startUpdater(panel: View, found: UiRefs?) {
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
            updaters[panel] = UpdaterState(runnable, ui)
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
            "charging" -> "зарядка"
            "ram" -> "RAM"
            "ramGame" -> "RAM игры"
            "free" -> "своб."
            "freeTitle" -> "Свободно"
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
            "charging" -> "充电"
            "ram" -> "内存"
            "ramGame" -> "游戏内存"
            "free" -> "可用"
            "freeTitle" -> "可用内存"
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
            "charging" -> "đang sạc"
            "ram" -> "RAM"
            "ramGame" -> "RAM game"
            "free" -> "trống"
            "freeTitle" -> "Trống"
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
            "charging" -> "charging"
            "ram" -> "RAM"
            "ramGame" -> "Game RAM"
            "free" -> "free"
            "freeTitle" -> "Free"
            "hour" -> "h"
            "minute" -> "m"
            else -> key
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
        block.graph.invalidate()
        val locale = Locale.getDefault()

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

        if (s.batPct < 0) {
            block.battMetric.value.text = styledValue("—", color = COLOR_DIM)
            setLabel(block.battMetric.label, word("batt"))
        } else if (s.charging) {
            val ma = s.batMa
            if (ma > 30) {
                if (ma >= 1000) {
                    block.battMetric.value.text = styledValue(
                        String.format(locale, "+%.1f", ma / 1000f),
                        "A",
                    )
                } else {
                    block.battMetric.value.text = styledValue("+$ma", "mA")
                }
                setLabel(block.battMetric.label, "${word("batt")} · ${word("charging")}")
            } else {
                block.battMetric.value.text = styledValue(word("charging"), color = COLOR_CHARGE)
                setLabel(block.battMetric.label, word("batt"))
            }
        } else {
            val ma = s.batMa
            if (ma < -30) {
                if (kotlin.math.abs(ma) >= 1000) {
                    block.battMetric.value.text = styledValue(
                        String.format(locale, "%.1f", ma / 1000f),
                        "A",
                    )
                } else {
                    block.battMetric.value.text = styledValue(ma.toString(), "mA")
                }
                val label = if (s.forecast > 0) {
                    "${word("batt")} · ~${fmtDuration(s.forecast)}"
                } else {
                    word("batt")
                }
                setLabel(block.battMetric.label, label)
            } else if (s.forecast > 0) {
                block.battMetric.value.text = styledValue("~${fmtDuration(s.forecast)}")
                setLabel(block.battMetric.label, word("batt"))
            } else {
                // Current unavailable: show charge level so the slot still
                // carries useful battery info instead of an empty dash.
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
        private const val UPDATE_INTERVAL_MS = 1000L
        private const val HISTORY_CAP = 240
        private const val SESSION_CAP = 20000
        private const val GRAPH_POINTS = 180

        private val COLOR_LINE: Int = Color.parseColor("#8FD4FF")
        private val COLOR_FILL_TOP: Int = Color.argb(72, 143, 212, 255)
        private val COLOR_FILL_BOTTOM: Int = Color.argb(0, 143, 212, 255)
        private val COLOR_BASE: Int = Color.argb(22, 255, 255, 255)
        private val COLOR_DIVIDER: Int = Color.argb(14, 255, 255, 255)
        private val COLOR_DIM: Int = Color.argb(153, 255, 255, 255)
        private val COLOR_UNIT: Int = Color.argb(204, 255, 255, 255)
        private val COLOR_WARN: Int = Color.parseColor("#FFCF44")
        private val COLOR_CHARGE: Int = Color.parseColor("#8BE8B0")
    }
}
