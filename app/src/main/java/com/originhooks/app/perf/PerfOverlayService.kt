package com.originhooks.app.perf

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.originhooks.app.MainActivity
import com.originhooks.app.R
import com.originhooks.app.data.RootShellHelper
import com.originhooks.app.data.VivoBatteryPowerHelper
import com.originhooks.app.ui.home.computeVivoBatteryPower
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Scene-style global floating FPS recorder service backed by `libsu` Root telemetry.
 * Works on ANY foreground app or game (including non-GameCube apps) and captures full
 * SurfaceFlinger frame times, `crop: WxH`, per-cluster CPU usage & frequency, GPU usage,
 * Power (W/mA), SoC & Battery temperature, and per-thread CPU statistics (`/proc/<pid>/task`).
 */
class PerfOverlayService : Service() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var worker: ScheduledExecutorService? = null
    private var tickFuture: ScheduledFuture<*>? = null

    private var pillView: View? = null
    private var pillFpsTv: TextView? = null
    private var pillSubTv: TextView? = null
    private var pillBg: GradientDrawable? = null

    // Battery snapshot
    @Volatile private var batLevel = 0
    @Volatile private var batTempC = 0f
    @Volatile private var batVoltMv = 0
    @Volatile private var batStatus = BatteryManager.BATTERY_STATUS_UNKNOWN
    @Volatile private var batPlugged = false
    @Volatile private var batFull = false
    @Volatile private var polarityHint: Boolean? = null
    private var batReceiverRegistered = false

    private val batReceiver = object : BroadcastReceiver() {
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

    // Telemetry state
    private val lock = Any()
    private var clusters: List<CpuClusterInfo> = emptyList()
    private var socZonePath: String = ""
    private var gpuPath: String = ""
    private var gpuIsMtk: Boolean = false
    private var lastSfPresentNs: Long = 0L
    private var activeLayer: String = ""
    private var activeCrop: String = ""
    private var activePkg: String = ""
    private var activePid: Int = -1
    private var forceRescanLayer: Boolean = false
    private var bridgePendingNewLayer: Boolean = true
    private var consecutiveZeroFpsTicks: Int = 0
    private var prevTotalJiffies: Pair<Long, Long>? = null
    private val prevCoreJiffies = HashMap<Int, Pair<Long, Long>>()
    private val prevThreadJiffies = HashMap<Int, Pair<String, Long>>()
    private val threadCpuSum = HashMap<Int, Pair<String, Double>>()
    private val threadCpuCount = HashMap<Int, Int>()
    private val threadCpuPeak = HashMap<Int, Float>()
    private var threadWindowTotalJiffies: Long = 0L

    // Active recording buffers
    @Volatile private var recording = false
    @Volatile private var timerAutoHidden = false
    private val hideTimerRunnable = Runnable {
        timerAutoHidden = true
        pillSubTv?.visibility = View.GONE
    }
    private var recStartMs = 0L
    private var recPkg = ""
    private var recAppName = ""
    private var recAppVer = ""
    private var recCrop = ""
    private val recSamples = ArrayList<PerfSample>(256)
    private val recLogs = ArrayList<String>(32)
    private var lastCheckpointSamples = 0
    private var tickCount = 0

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    override fun onCreate() {
        super.onCreate()
        _isRunning.value = true
        startForegroundNotification()
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(batReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(batReceiver, filter)
            }
        }.getOrNull()
        batReceiverRegistered = true
        sticky?.let { batReceiver.onReceive(this, it) }

        showOverlayPill()

        worker = Executors.newSingleThreadScheduledExecutor { r ->
            Thread(r, "OH-PerfRootSvc").apply { isDaemon = true }
        }
        worker?.execute { initHardwareTopologyRoot() }
        tickFuture = worker?.scheduleWithFixedDelay({
            runCatching { sampleRootTick() }
        }, 300L, 1000L, TimeUnit.MILLISECONDS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                if (recording) stopAndSaveRecording()
                stopSelf()
            }
            ACTION_TOGGLE_RECORD -> toggleRecording()
        }
        return START_STICKY
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (recording) {
            saveCheckpointIfNeeded(force = true)
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        if (recording) {
            stopAndSaveRecording()
        }
        _isRecording.value = false
        _isRunning.value = false
        timerAutoHidden = false
        forceRescanLayer = false
        bridgePendingNewLayer = true
        consecutiveZeroFpsTicks = 0
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { tickFuture?.cancel(true) }
        tickFuture = null
        runCatching { worker?.shutdownNow() }
        worker = null
        removeOverlayPill()
        if (batReceiverRegistered) {
            runCatching { unregisterReceiver(batReceiver) }
            batReceiverRegistered = false
        }
        super.onDestroy()
    }

    private fun startForegroundNotification() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && nm != null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "OriginHooks FPS Recorder",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
        val openPi = PendingIntent.getActivity(
            this,
            4011,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopPi = PendingIntent.getService(
            this,
            4012,
            Intent(this, PerfOverlayService::class.java).setAction(ACTION_STOP_SERVICE),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        val notif = builder
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("OriginHooks FPS Recorder")
            .setContentText("Tap floating pill to record · Long-press pill to close")
            .setContentIntent(openPi)
            .addAction(
                Notification.Action.Builder(null, "Close", stopPi).build(),
            )
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(
                NOTIF_ID,
                notif,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            )
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showOverlayPill() {
        val wm = getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        val dm = resources.displayMetrics
        val density = dm.density

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 999f * density
            setColor(0xD94B6334.toInt()) // Scene-style olive pill when idle
            setStroke((1.1f * density).roundToInt(), 0x70FFFFFF.toInt())
        }
        pillBg = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding((10 * density).roundToInt(), (5 * density).roundToInt(), (10 * density).roundToInt(), (5 * density).roundToInt())
        }

        val fpsTv = TextView(this).apply {
            text = "--"
            setTextColor(Color.WHITE)
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val subTv = TextView(this).apply {
            text = ""
            setTextColor(0xEEFFFFFF.toInt())
            textSize = 11f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
            visibility = View.GONE
        }
        root.addView(fpsTv)
        root.addView(subTv)
        pillFpsTv = fpsTv
        pillSubTv = subTv

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (10 * density).roundToInt()
            y = (220 * density).roundToInt()
            title = PILL_WINDOW_TITLE
        }

        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var dragged = false
        var longPressed = false
        val slop = 10f * density
        val longPressTask = Runnable {
            if (!dragged) {
                longPressed = true
                if (recording) stopAndSaveRecording()
                stopSelf()
            }
        }

        root.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    startX = lp.x
                    startY = lp.y
                    dragged = false
                    longPressed = false
                    mainHandler.postDelayed(longPressTask, 750L)
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - downX
                    val dy = ev.rawY - downY
                    if (!dragged && (abs(dx) > slop || abs(dy) > slop)) {
                        dragged = true
                        mainHandler.removeCallbacks(longPressTask)
                    }
                    if (dragged) {
                        lp.x = (startX - dx).roundToInt().coerceIn(0, dm.widthPixels)
                        lp.y = (startY + dy).roundToInt().coerceIn(0, dm.heightPixels)
                        runCatching { wm.updateViewLayout(root, lp) }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    mainHandler.removeCallbacks(longPressTask)
                    if (!dragged && !longPressed && ev.actionMasked == MotionEvent.ACTION_UP) {
                        toggleRecording()
                    }
                    true
                }
                else -> false
            }
        }

        runCatching {
            wm.addView(root, lp)
            pillView = root
        }
    }

    private fun removeOverlayPill() {
        val v = pillView ?: return
        pillView = null
        pillFpsTv = null
        pillSubTv = null
        pillBg = null
        runCatching {
            (getSystemService(Context.WINDOW_SERVICE) as? WindowManager)?.removeViewImmediate(v)
        }
    }

    private fun toggleRecording() {
        if (recording) {
            stopAndSaveRecording()
        } else {
            startRecording()
        }
    }

    private fun startRecording() {
        val pkg = activePkg.ifBlank { packageName }
        val appName = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
        val appVer = runCatching {
            packageManager.getPackageInfo(pkg, 0).versionName.orEmpty()
        }.getOrDefault("")

        synchronized(lock) {
            recStartMs = System.currentTimeMillis()
            recPkg = pkg
            recAppName = appName
            recAppVer = appVer
            recCrop = activeCrop.ifBlank { "${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels}" }
            recSamples.clear()
            recLogs.clear()
            lastCheckpointSamples = 0
            forceRescanLayer = true
            bridgePendingNewLayer = true
            consecutiveZeroFpsTicks = 0
            prevThreadJiffies.clear()
            threadCpuSum.clear()
            threadCpuCount.clear()
            threadCpuPeak.clear()
            threadWindowTotalJiffies = 0L
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(recStartMs))
            recLogs.add("[$ts] Start recording: $appName ($pkg)")
            if (activeLayer.isNotEmpty()) {
                recLogs.add("[$ts] Layer: ${activeLayer.take(72)} ($recCrop)")
            }
            if (clusters.isNotEmpty()) {
                recLogs.add("[$ts] Clusters: ${clusters.joinToString(" | ") { "${it.label} (${it.maxFreqMhz}MHz)" }}")
            }
        }
        recording = true
        timerAutoHidden = false
        _isRecording.value = true
        mainHandler.removeCallbacks(hideTimerRunnable)
        mainHandler.post {
            pillBg?.setColor(0xE0DC2626.toInt())
            pillSubTv?.visibility = View.VISIBLE
            pillSubTv?.text = " · 00:00"
        }
        mainHandler.postDelayed(hideTimerRunnable, TIMER_AUTO_HIDE_MS)
    }

    private fun buildSessionLocked(appendStopLog: Boolean): PerfSession? {
        if (recSamples.isEmpty()) return null
        val logsCopy = ArrayList(recLogs)
        if (appendStopLog) {
            val ts = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
            logsCopy.add("[$ts] Stopped (${recSamples.size}s captured)")
        }

        val threadList = threadCpuSum.entries.mapNotNull { (tid, pair) ->
            val count = threadCpuCount[tid] ?: 1
            val avg = (pair.second / count.coerceAtLeast(1)).toFloat()
            if (avg < 0.2f) return@mapNotNull null
            ThreadLoadEntry(
                tid = tid,
                name = pair.first,
                avgCpuPct = avg.coerceIn(0f, 100f),
                peakCpuPct = (threadCpuPeak[tid] ?: avg).coerceIn(0f, 100f),
            )
        }.sortedByDescending { it.avgCpuPct }.take(20)

        return PerfSession(
            id = "root_${recStartMs}",
            packageName = recPkg,
            appName = recAppName,
            appVersion = recAppVer,
            startedAtMs = recStartMs,
            durationSec = recSamples.size,
            platform = readSysProp("ro.soc.model").ifBlank { readSysProp("ro.board.platform").ifBlank { Build.HARDWARE } }.uppercase(Locale.US),
            model = Build.MODEL,
            osVersion = "Android ${Build.VERSION.RELEASE}",
            profileTag = "Root",
            layerCrop = recCrop,
            note = "",
            clusters = clusters,
            samples = ArrayList(recSamples),
            shellLogs = logsCopy,
            threads = threadList,
        )
    }

    private fun saveCheckpointIfNeeded(force: Boolean = false) {
        val snapshot: PerfSession = synchronized(lock) {
            val count = recSamples.size
            if (count == 0) return
            val due = force ||
                (lastCheckpointSamples == 0 && count >= 10) ||
                (count - lastCheckpointSamples >= 15)
            if (!due) return
            lastCheckpointSamples = count
            buildSessionLocked(appendStopLog = false) ?: return
        }
        PerfSessionStore.saveSession(applicationContext, snapshot)
    }

    private fun stopAndSaveRecording() {
        recording = false
        timerAutoHidden = false
        _isRecording.value = false
        mainHandler.removeCallbacks(hideTimerRunnable)
        mainHandler.post {
            pillBg?.setColor(0xD94B6334.toInt())
            pillSubTv?.visibility = View.GONE
        }

        val session: PerfSession? = synchronized(lock) {
            buildSessionLocked(appendStopLog = true)
        }

        if (session == null) return
        PerfSessionStore.saveSession(applicationContext, session)
        val kpi = computePerfKpis(session.samples)
        mainHandler.post {
            val msg = String.format(
                Locale.US,
                "Saved %s · AVG %.1f FPS · %.2fW",
                session.appName,
                kpi.avgFps,
                kpi.avgPowerW,
            )
            Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()
        }
    }

    private fun initHardwareTopologyRoot() {
        val script = """
            echo "===POLICIES==="
            for p in /sys/devices/system/cpu/cpufreq/policy*; do
              [ -d "${'$'}p" ] || continue
              rel=${'$'}(cat "${'$'}p/related_cpus" 2>/dev/null)
              mx=${'$'}(cat "${'$'}p/cpuinfo_max_freq" 2>/dev/null || cat "${'$'}p/scaling_max_freq" 2>/dev/null)
              echo "${'$'}p|${'$'}rel|${'$'}mx"
            done
            echo "===THERMAL==="
            for z in /sys/class/thermal/thermal_zone*; do
              [ -d "${'$'}z" ] || continue
              tp=${'$'}(cat "${'$'}z/type" 2>/dev/null)
              val=${'$'}(cat "${'$'}z/temp" 2>/dev/null)
              echo "${'$'}z/temp|${'$'}tp|${'$'}val"
            done
            echo "===GPU==="
            if [ -r /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage ]; then
              echo "QCOM|/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage"
            elif [ -r /sys/kernel/ged/hal/gpu_utilization ]; then
              echo "MTK|/sys/kernel/ged/hal/gpu_utilization"
            fi
        """.trimIndent()
        val res = RootShellHelper.execScript(script)
        if (!res.isSuccess) return

        val parsedClusters = ArrayList<CpuClusterInfo>()
        var foundThermal = ""
        var fallbackThermal = ""
        var foundGpu = ""
        var isMtk = false
        var section = ""

        for (rawLine in res.output.lineSequence()) {
            val line = rawLine.trim()
            when (line) {
                "===POLICIES===" -> { section = "P"; continue }
                "===THERMAL===" -> { section = "T"; continue }
                "===GPU===" -> { section = "G"; continue }
            }
            if (line.isEmpty()) continue
            val parts = line.split('|')
            when (section) {
                "P" -> if (parts.size >= 3) {
                    val cpus = parts[1].trim().split(Regex("\\s+")).mapNotNull { it.toIntOrNull() }.sorted()
                    val maxMhz = ((parts[2].trim().toIntOrNull() ?: 2_400_000) / 1000).coerceAtLeast(600)
                    if (cpus.isNotEmpty()) {
                        parsedClusters.add(CpuClusterInfo(formatClusterLabel(cpus), cpus, maxMhz))
                    }
                }
                "T" -> if (parts.size >= 3) {
                    val path = parts[0]
                    val type = parts[1].lowercase(Locale.US)
                    val v = parts[2].trim().toIntOrNull() ?: continue
                    if (v !in 15..120_000) continue
                    if (foundThermal.isEmpty() && (type.contains("cpu") || type.contains("soc") || type.contains("mtktscpu") || type.contains("tsens"))) {
                        foundThermal = path
                    } else if (fallbackThermal.isEmpty() && !type.contains("batt")) {
                        fallbackThermal = path
                    }
                }
                "G" -> if (parts.size >= 2) {
                    isMtk = parts[0] == "MTK"
                    foundGpu = parts[1]
                }
            }
        }

        synchronized(lock) {
            clusters = if (parsedClusters.isNotEmpty()) {
                parsedClusters
            } else {
                val cores = Runtime.getRuntime().availableProcessors().coerceIn(1, 16)
                listOf(CpuClusterInfo(formatClusterLabel((0 until cores).toList()), (0 until cores).toList(), 2400))
            }
            socZonePath = foundThermal.ifEmpty { fallbackThermal }
            gpuPath = foundGpu
            gpuIsMtk = isMtk
        }
    }

    private fun sampleRootTick() {
        tickCount++
        val scanLayer = activeLayer.isEmpty() ||
            forceRescanLayer ||
            tickCount % 4 == 1 ||
            (consecutiveZeroFpsTicks >= 1 && consecutiveZeroFpsTicks % 2 == 1)
        forceRescanLayer = false
        val curClusters: List<CpuClusterInfo>
        val curSocPath: String
        val curGpuPath: String
        val curLayer: String
        val curPid: Int
        val curRecPkg: String
        synchronized(lock) {
            curClusters = clusters
            curSocPath = socZonePath
            curGpuPath = gpuPath
            curLayer = activeLayer
            curPid = activePid
            curRecPkg = if (recording) recPkg else ""
        }

        val sb = StringBuilder(1024)
        if (scanLayer) {
            sb.append("echo '===FG==='\n")
            sb.append("dumpsys window 2>/dev/null | grep -E 'mCurrentFocus|mFocusedApp' | tail -n 2\n")
            sb.append("echo '===SFLIST==='\n")
            sb.append("dumpsys SurfaceFlinger --list 2>/dev/null\n")
        }
        if (curLayer.isNotEmpty()) {
            val safeLayer = curLayer.replace("'", "'\\''")
            sb.append("echo '===SFLAT==='\n")
            sb.append("dumpsys SurfaceFlinger --latency '$safeLayer' 2>/dev/null\n")
        }
        sb.append("echo '===STAT==='\n")
        sb.append("head -n 20 /proc/stat 2>/dev/null\n")
        sb.append("echo '===FREQ==='\n")
        for (cl in curClusters) {
            val c0 = cl.cpus.firstOrNull() ?: 0
            sb.append("cat /sys/devices/system/cpu/cpu$c0/cpufreq/scaling_cur_freq 2>/dev/null || echo 0\n")
        }
        if (curGpuPath.isNotEmpty()) {
            sb.append("echo '===GPU==='\n")
            sb.append("cat '$curGpuPath' 2>/dev/null\n")
        }
        if (curSocPath.isNotEmpty()) {
            sb.append("echo '===SOC==='\n")
            sb.append("cat '$curSocPath' 2>/dev/null\n")
        }
        sb.append("echo '===BATVOLT==='\n")
        sb.append("cat /sys/class/power_supply/battery/voltage_now 2>/dev/null || echo 0\n")
        if (recording && curPid > 0 && tickCount % 3 == 0) {
            sb.append("echo '===THREADS==='\n")
            sb.append("for t in /proc/$curPid/task/*; do [ -r \"\${t}/stat\" ] && cat \"\${t}/stat\" 2>/dev/null; done | head -n 40\n")
        }

        val res = RootShellHelper.execScript(sb.toString())
        if (!res.isSuccess) return

        val sections = HashMap<String, MutableList<String>>()
        var curKey = ""
        for (rawLine in res.output.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.startsWith("===") && trimmed.endsWith("===")) {
                curKey = trimmed
                sections[curKey] = ArrayList()
            } else if (curKey.isNotEmpty()) {
                sections[curKey]?.add(rawLine)
            }
        }

        // Parse FG package & discover layer if scanned
        var switchedToLayer = ""
        if (scanLayer) {
            val fgLines = sections["===FG==="].orEmpty()
            val pkgRegex = Regex("""([a-zA-Z0-9_]+\.[a-zA-Z0-9_.]+)/""")
            var detectedPkg = ""
            for (l in fgLines.asReversed()) {
                val m = pkgRegex.find(l)
                if (m != null) {
                    val p = m.groupValues[1]
                    if (p != "com.android.systemui") {
                        detectedPkg = p
                        break
                    }
                }
            }
            if (detectedPkg.isNotEmpty() && detectedPkg != activePkg) {
                activePkg = detectedPkg
                val pidRes = RootShellHelper.execScript("pidof '$detectedPkg' 2>/dev/null")
                activePid = pidRes.output.trim().split(Regex("\\s+")).firstOrNull()?.toIntOrNull() ?: -1
                if (activeCrop.isEmpty()) {
                    activeCrop = "${resources.displayMetrics.widthPixels}x${resources.displayMetrics.heightPixels}"
                }
            }
            val sfList = sections["===SFLIST==="].orEmpty()
            val bestLayer = if (curRecPkg.isNotEmpty()) {
                pickBestLayer(sfList, curRecPkg, allowGenericFallback = false)
                    .ifEmpty { pickBestLayer(sfList, activePkg, allowGenericFallback = true) }
            } else {
                pickBestLayer(sfList, activePkg, allowGenericFallback = true)
            }
            if (bestLayer.isNotEmpty() && bestLayer != activeLayer) {
                synchronized(lock) {
                    activeLayer = bestLayer
                }
                bridgePendingNewLayer = true
                switchedToLayer = bestLayer
            }
        }

        // Parse SurfaceFlinger latency (immediately probe new layer on switch to avoid 0-FPS gap)
        var sfLatRaw = if (switchedToLayer.isNotEmpty()) {
            val safeNew = switchedToLayer.replace("'", "'\\''")
            RootShellHelper.execScript("dumpsys SurfaceFlinger --latency '$safeNew' 2>/dev/null").output
        } else {
            sections["===SFLAT==="]?.joinToString("\n").orEmpty()
        }
        if (isSurfaceFlingerLatencyEmpty(sfLatRaw) && !scanLayer) {
            // Tracked layer disappeared (e.g. recreated after Recents); recover immediately in same tick
            val sfListOut = RootShellHelper.execScript("dumpsys SurfaceFlinger --list 2>/dev/null").output.lines()
            val recovered = if (curRecPkg.isNotEmpty()) {
                pickBestLayer(sfListOut, curRecPkg, allowGenericFallback = false)
                    .ifEmpty { pickBestLayer(sfListOut, activePkg, allowGenericFallback = true) }
            } else {
                pickBestLayer(sfListOut, activePkg, allowGenericFallback = true)
            }
            if (recovered.isNotEmpty() && recovered != activeLayer) {
                synchronized(lock) { activeLayer = recovered }
                bridgePendingNewLayer = true
                val safeRec = recovered.replace("'", "'\\''")
                sfLatRaw = RootShellHelper.execScript("dumpsys SurfaceFlinger --latency '$safeRec' 2>/dev/null").output
            } else {
                forceRescanLayer = true
            }
        }

        val batch = parseSurfaceFlingerLatency(
            rawOutput = sfLatRaw,
            lastSeenPresentNs = lastSfPresentNs,
            bridgeFromLastSeen = !bridgePendingNewLayer,
        )
        if (batch.latestPresentNs > lastSfPresentNs) {
            lastSfPresentNs = batch.latestPresentNs
            bridgePendingNewLayer = false
        }
        if (batch.fps > 0.1f) {
            consecutiveZeroFpsTicks = 0
        } else {
            consecutiveZeroFpsTicks++
            if (isSurfaceFlingerLatencyEmpty(sfLatRaw)) {
                forceRescanLayer = true
            }
        }

        // Parse CPU stat
        val (cpuTotal, clusterUsages, deltaTotalJiffies) = parseCpuStatLines(sections["===STAT==="].orEmpty(), curClusters)
        if (recording && deltaTotalJiffies > 0L) {
            threadWindowTotalJiffies += deltaTotalJiffies
        }

        // Parse Freq
        val clusterFreqs = sections["===FREQ==="].orEmpty().map { line ->
            ((line.trim().toIntOrNull() ?: 0) / 1000).coerceAtLeast(0)
        }

        // Parse GPU
        val gpuLine = sections["===GPU==="]?.firstOrNull()?.trim().orEmpty()
        val gpuPct = if (gpuLine.isEmpty()) {
            -1f
        } else if (gpuIsMtk) {
            gpuLine.split(Regex("\\s+")).firstOrNull()?.toFloatOrNull()?.coerceIn(0f, 100f) ?: -1f
        } else {
            gpuLine.replace("%", "").trim().toFloatOrNull()?.coerceIn(0f, 100f) ?: -1f
        }

        // Parse SoC Temp
        val socRaw = sections["===SOC==="]?.firstOrNull()?.trim()?.toIntOrNull() ?: 0
        val socTemp = when {
            socRaw > 1000 -> socRaw / 1000f
            socRaw > 150 -> socRaw / 10f
            socRaw in 15..115 -> socRaw.toFloat()
            else -> 0f
        }

        // Parse Threads
        val thrLines = sections["===THREADS==="].orEmpty()
        if (recording && thrLines.isNotEmpty() && threadWindowTotalJiffies > 0L) {
            updateThreadStats(thrLines, threadWindowTotalJiffies)
            threadWindowTotalJiffies = 0L
        }

        // Read Battery Power (Vivo 1S/2S calibrated)
        val sysfsVoltUv = sections["===BATVOLT==="]?.firstOrNull()?.trim()?.toLongOrNull() ?: 0L
        val (effectiveVoltMv, _) = VivoBatteryPowerHelper.resolveEffectiveVoltage(
            context = this,
            rawIntentVoltageMv = batVoltMv,
            batteryLevelPct = batLevel,
            sysfsVoltageUvOverride = sysfsVoltUv,
        )
        val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawUa = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0 }.getOrDefault(0)
        val (watts, signedMa, nextPol) = computeVivoBatteryPower(
            rawCurrentUa = rawUa,
            voltageMv = effectiveVoltMv,
            plugged = batPlugged,
            status = batStatus,
            isFull = batFull,
            prevPositiveMeansCharging = polarityHint,
        )
        polarityHint = nextPol

        var elapsed = 0
        if (recording) {
            synchronized(lock) {
                val sample = PerfSample(
                    elapsedSec = recSamples.size,
                    fps = batch.fps,
                    frameTimeMaxMs = batch.maxFrameMs,
                    frameTimeP95Ms = batch.p95FrameMs,
                    frameTimesMs = batch.frameTimesMs,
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
                recSamples.add(sample)
                elapsed = recSamples.size
            }
            saveCheckpointIfNeeded()
        }

        mainHandler.post {
            pillFpsTv?.text = if (batch.fps > 0.5f) "${batch.fps.roundToInt()}" else "0"
            if (recording) {
                if (timerAutoHidden || elapsed >= TIMER_AUTO_HIDE_SEC) {
                    timerAutoHidden = true
                    if (pillSubTv?.visibility != View.GONE) {
                        pillSubTv?.visibility = View.GONE
                    }
                } else {
                    val mm = elapsed / 60
                    val ss = elapsed % 60
                    pillSubTv?.text = String.format(Locale.US, " · %02d:%02d", mm, ss)
                }
            }
        }
    }

    private fun pickBestLayer(
        lines: List<String>,
        targetPkg: String,
        allowGenericFallback: Boolean = true,
    ): String {
        val pkgHits = ArrayList<String>()
        val genericHits = ArrayList<String>()
        for (i in lines.lastIndex downTo 0) {
            val l = normalizeSurfaceFlingerListLine(lines[i])
            if (isNoiseSurfaceFlingerLayer(l, extraIgnoreToken = PILL_WINDOW_TITLE)) {
                continue
            }
            if (targetPkg.isNotEmpty() && l.contains(targetPkg)) {
                pkgHits.add(l)
            } else if (l.startsWith("SurfaceView[") || l.contains("BLAST")) {
                genericHits.add(l)
            }
        }
        val pool = when {
            pkgHits.isNotEmpty() -> pkgHits
            allowGenericFallback -> genericHits
            else -> emptyList()
        }
        return pool.sortedWith(
            compareByDescending<String> { surfaceFlingerLayerPriority(it, targetPkg) }
                .thenByDescending { extractSurfaceFlingerLayerId(it) },
        ).firstOrNull().orEmpty()
    }

    private fun parseCpuStatLines(
        lines: List<String>,
        clusterList: List<CpuClusterInfo>,
    ): Triple<Float, List<Float>, Long> {
        val corePct = HashMap<Int, Float>()
        var totalPct = 0f
        var deltaTotal = 0L
        for (line in lines) {
            if (!line.startsWith("cpu")) continue
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 8) continue
            val total = (1..7).sumOf { parts[it].toLongOrNull() ?: 0L }
            val idle = (parts[4].toLongOrNull() ?: 0L) + (parts[5].toLongOrNull() ?: 0L)
            if (parts[0] == "cpu") {
                val prev = prevTotalJiffies
                prevTotalJiffies = total to idle
                if (prev != null && total > prev.first) {
                    deltaTotal = total - prev.first
                    val di = (idle - prev.second).coerceAtLeast(0L)
                    totalPct = (((deltaTotal - di).toFloat() / deltaTotal.toFloat()) * 100f).coerceIn(0f, 100f)
                }
            } else {
                val idx = parts[0].removePrefix("cpu").toIntOrNull() ?: continue
                val prev = prevCoreJiffies[idx]
                prevCoreJiffies[idx] = total to idle
                if (prev != null && total > prev.first) {
                    val dt = (total - prev.first).toFloat()
                    val di = (idle - prev.second).coerceAtLeast(0L).toFloat()
                    corePct[idx] = (((dt - di) / dt) * 100f).coerceIn(0f, 100f)
                }
            }
        }
        val clusterAvgs = clusterList.map { cl ->
            val vals = cl.cpus.mapNotNull { corePct[it] }
            if (vals.isNotEmpty()) vals.average().toFloat() else totalPct
        }
        return Triple(totalPct, clusterAvgs, deltaTotal)
    }

    private fun updateThreadStats(statLines: List<String>, deltaTotalJiffies: Long) {
        val numCores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        val perCoreDelta = (deltaTotalJiffies.toDouble() / numCores).coerceAtLeast(1.0)
        synchronized(lock) {
            for (line in statLines) {
                val lparen = line.indexOf('(')
                val rparen = line.lastIndexOf(')')
                if (lparen <= 0 || rparen <= lparen) continue
                val tid = line.substring(0, lparen).trim().toIntOrNull() ?: continue
                val name = line.substring(lparen + 1, rparen).trim()
                val rest = line.substring(rparen + 1).trim().split(Regex("\\s+"))
                // utime is field 14 (index 11 after ')'), stime is field 15 (index 12 after ')')
                if (rest.size <= 12) continue
                val utime = rest[11].toLongOrNull() ?: 0L
                val stime = rest[12].toLongOrNull() ?: 0L
                val jiffies = utime + stime
                val prev = prevThreadJiffies[tid]
                prevThreadJiffies[tid] = name to jiffies
                if (prev != null && jiffies >= prev.second) {
                    val dt = (jiffies - prev.second).toDouble()
                    val pct = ((dt / perCoreDelta) * 100.0).toFloat().coerceIn(0f, 100f)
                    val prevSum = threadCpuSum[tid]?.second ?: 0.0
                    threadCpuSum[tid] = name to (prevSum + pct)
                    threadCpuCount[tid] = (threadCpuCount[tid] ?: 0) + 1
                    val prevPeak = threadCpuPeak[tid] ?: 0f
                    if (pct > prevPeak) threadCpuPeak[tid] = pct
                }
            }
        }
    }

    @SuppressLint("PrivateApi")
    private fun readSysProp(key: String): String = runCatching {
        val cls = Class.forName("android.os.SystemProperties")
        cls.getMethod("get", String::class.java, String::class.java).invoke(null, key, "") as? String ?: ""
    }.getOrDefault("")

    companion object {
        private const val CHANNEL_ID = "originhooks_perf_recorder"
        private const val NOTIF_ID = 4109
        private const val PILL_WINDOW_TITLE = "OriginHooksRootPerfPill"
        private const val TIMER_AUTO_HIDE_MS = 3_000L
        private const val TIMER_AUTO_HIDE_SEC = 3
        const val ACTION_STOP_SERVICE = "io.github.doctor1911.originhooks.ACTION_PERF_STOP"
        const val ACTION_TOGGLE_RECORD = "io.github.doctor1911.originhooks.ACTION_PERF_TOGGLE"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _isRecording = MutableStateFlow(false)
        val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

        fun startOverlay(context: Context) {
            val intent = Intent(context, PerfOverlayService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopOverlay(context: Context) {
            context.stopService(Intent(context, PerfOverlayService::class.java))
        }
    }
}
