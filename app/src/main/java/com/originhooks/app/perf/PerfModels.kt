package com.originhooks.app.perf

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * CPU cluster metadata discovered dynamically from `/sys/devices/system/cpu/cpufreq/policy*`
 * (e.g. `CPU 0~5` + `CPU 6~7` on Snapdragon 8 Elite `SUN`, or 3 clusters on Dimensity).
 */
data class CpuClusterInfo(
    val label: String,
    val cpus: List<Int>,
    val maxFreqMhz: Int,
)

/**
 * 1-second telemetry sample captured during a Scene-style performance recording session.
 */
data class PerfSample(
    val elapsedSec: Int,
    val fps: Float,
    val frameTimeMaxMs: Float,
    val frameTimeP95Ms: Float,
    val frameTimesMs: List<Float> = emptyList(),
    val cpuTotalPct: Float = 0f,
    val clusterUsagePct: List<Float> = emptyList(),
    val clusterFreqMhz: List<Int> = emptyList(),
    val gpuPct: Float = -1f,
    val powerWatts: Float = 0f,
    val currentMa: Int = 0,
    val batteryPct: Int = 0,
    val batteryTempC: Float = 0f,
    val socTempC: Float = 0f,
)

data class ThreadLoadEntry(
    val tid: Int,
    val name: String,
    val avgCpuPct: Float,
    val peakCpuPct: Float,
)

data class PerfSession(
    val id: String,
    val packageName: String,
    val appName: String,
    val appVersion: String,
    val startedAtMs: Long,
    val durationSec: Int,
    val platform: String,
    val model: String,
    val osVersion: String,
    val profileTag: String,
    val layerCrop: String,
    val note: String = "",
    val clusters: List<CpuClusterInfo> = emptyList(),
    val samples: List<PerfSample> = emptyList(),
    val shellLogs: List<String> = emptyList(),
    val threads: List<ThreadLoadEntry> = emptyList(),
)

/**
 * Aggregated 8+ KPI summary computed across a full or trimmed session window.
 */
data class PerfKpiSummary(
    val maxFps: Float = 0f,
    val minFps: Float = 0f,
    val avgFps: Float = 0f,
    val jitterPct: Float = 0f,
    val fivePercentLowFps: Float? = null,
    val avgSocTempC: Float = 0f,
    val minSocTempC: Float = 0f,
    val maxSocTempC: Float = 0f,
    val maxBatTempC: Float = 0f,
    val avgBatTempC: Float = 0f,
    val avgPowerW: Float = 0f,
    val minPowerW: Float = 0f,
    val maxPowerW: Float = 0f,
    val avgCurrentMa: Int = 0,
    val minCurrentMa: Int = 0,
    val maxCurrentMa: Int = 0,
    val maxFrameTimeMs: Float = 0f,
    val avgFrameTimeMs: Float = 0f,
    val jankFrameCount: Int = 0,
)

/**
 * Computes Scene-style summary KPIs over a full or trimmed slice of [PerfSample]s.
 */
fun computePerfKpis(samples: List<PerfSample>): PerfKpiSummary {
    if (samples.isEmpty()) return PerfKpiSummary()

    val validFps = samples.map { it.fps }.filter { it > 0f }
    val maxFps = validFps.maxOrNull() ?: 0f
    val minFps = validFps.minOrNull() ?: 0f
    val avgFps = if (validFps.isNotEmpty()) validFps.average().toFloat() else 0f

    // Gather all per-frame durations (in ms); fall back to sample max/derived frame time
    val allFrames = ArrayList<Float>(samples.size * 8)
    for (s in samples) {
        if (s.frameTimesMs.isNotEmpty()) {
            for (ft in s.frameTimesMs) {
                if (ft in 0.5f..2500f) allFrames.add(ft)
            }
        } else if (s.frameTimeMaxMs > 0f) {
            allFrames.add(s.frameTimeMaxMs)
        } else if (s.fps > 0.5f) {
            allFrames.add(1000f / s.fps)
        }
    }

    val maxFrameTimeMs = max(
        samples.maxOfOrNull { it.frameTimeMaxMs } ?: 0f,
        allFrames.maxOrNull() ?: 0f,
    )
    val avgFrameTimeMs = if (allFrames.isNotEmpty()) allFrames.average().toFloat() else 0f
    val jankFrameCount = allFrames.count { it > 18.5f }

    // Jitter %: mean absolute frame-to-frame delta relative to average frame time (or FPS delta)
    val jitterPct = if (allFrames.size >= 3 && avgFrameTimeMs > 0.1f) {
        var deltaSum = 0.0
        for (i in 1 until allFrames.size) {
            deltaSum += abs(allFrames[i] - allFrames[i - 1])
        }
        val mad = deltaSum / (allFrames.size - 1)
        ((mad / avgFrameTimeMs) * 100.0).toFloat().coerceIn(0f, 100f)
    } else if (validFps.size >= 2 && avgFps > 0.1f) {
        var deltaSum = 0.0
        for (i in 1 until validFps.size) {
            deltaSum += abs(validFps[i] - validFps[i - 1])
        }
        val mad = deltaSum / (validFps.size - 1)
        ((mad / avgFps) * 100.0).toFloat().coerceIn(0f, 100f)
    } else {
        0f
    }

    // 5% Low FPS: average of the slowest 5% frames (converted to FPS), matching Scene / CapFrameX
    val fivePercentLowFps: Float? = if (allFrames.size >= 20) {
        val sortedDesc = allFrames.sortedDescending()
        val worstCount = ceil(sortedDesc.size * 0.05).toInt().coerceAtLeast(1)
        val avgWorstMs = sortedDesc.take(worstCount).average()
        if (avgWorstMs > 0.1) (1000.0 / avgWorstMs).toFloat().coerceAtMost(maxFps.coerceAtLeast(1f)) else null
    } else if (validFps.size >= 20) {
        val sortedAsc = validFps.sorted()
        val worstCount = ceil(sortedAsc.size * 0.05).toInt().coerceAtLeast(1)
        sortedAsc.take(worstCount).average().toFloat()
    } else {
        null
    }

    val validSoc = samples.map { it.socTempC }.filter { it > 0f }
    val validBat = samples.map { it.batteryTempC }.filter { it > 0f }
    val validWatts = samples.map { abs(it.powerWatts) }.filter { it > 0.01f }
    val validMa = samples.map { abs(it.currentMa) }.filter { it > 0 }

    return PerfKpiSummary(
        maxFps = maxFps,
        minFps = minFps,
        avgFps = avgFps,
        jitterPct = jitterPct,
        fivePercentLowFps = fivePercentLowFps,
        avgSocTempC = if (validSoc.isNotEmpty()) validSoc.average().toFloat() else 0f,
        minSocTempC = validSoc.minOrNull() ?: 0f,
        maxSocTempC = validSoc.maxOrNull() ?: 0f,
        maxBatTempC = validBat.maxOrNull() ?: 0f,
        avgBatTempC = if (validBat.isNotEmpty()) validBat.average().toFloat() else 0f,
        avgPowerW = if (validWatts.isNotEmpty()) validWatts.average().toFloat() else 0f,
        minPowerW = validWatts.minOrNull() ?: 0f,
        maxPowerW = validWatts.maxOrNull() ?: 0f,
        avgCurrentMa = if (validMa.isNotEmpty()) validMa.average().roundToInt() else 0,
        minCurrentMa = validMa.minOrNull() ?: 0,
        maxCurrentMa = validMa.maxOrNull() ?: 0,
        maxFrameTimeMs = maxFrameTimeMs,
        avgFrameTimeMs = avgFrameTimeMs,
        jankFrameCount = jankFrameCount,
    )
}

/**
 * Pure parser for `dumpsys SurfaceFlinger --latency <layer>` output.
 * Extracts new frame intervals (in ms) strictly newer than [lastSeenPresentNs],
 * returning `(fps, maxFrameMs, p95FrameMs, cappedFrameTimesMs, newLastSeenPresentNs)`.
 */
data class FrameIntervalBatch(
    val fps: Float,
    val maxFrameMs: Float,
    val p95FrameMs: Float,
    val frameTimesMs: List<Float>,
    val latestPresentNs: Long,
)

fun parseSurfaceFlingerLatency(
    rawOutput: String,
    lastSeenPresentNs: Long,
    maxFramesPerSec: Int = 24,
    bridgeFromLastSeen: Boolean = true,
): FrameIntervalBatch {
    if (rawOutput.isBlank()) {
        return FrameIntervalBatch(0f, 0f, 0f, emptyList(), lastSeenPresentNs)
    }
    val allValidTs = ArrayList<Long>(128)
    for (line in rawOutput.lineSequence()) {
        val parts = line.trim().split('\t')
        if (parts.size != 3) continue
        val t1 = parts[1].toLongOrNull() ?: continue
        if (t1 <= 0L || t1 == Long.MAX_VALUE) continue
        allValidTs.add(t1)
    }
    if (allValidTs.size < 2) {
        val latest = allValidTs.lastOrNull() ?: lastSeenPresentNs
        return FrameIntervalBatch(0f, 0f, 0f, emptyList(), max(latest, lastSeenPresentNs))
    }
    allValidTs.sort()

    // Collect timestamps strictly newer than lastSeenPresentNs. Only bridge from the previous
    // tick's watermark when continuing on the same live layer (never across Recents/layer switches).
    val freshIntervals = ArrayList<Float>(128)
    var prevTs = if (bridgeFromLastSeen && lastSeenPresentNs > 0L) lastSeenPresentNs else 0L
    var newCount = 0
    var firstFreshTs = 0L
    var latestTs = lastSeenPresentNs

    for (ts in allValidTs) {
        if (ts <= lastSeenPresentNs) {
            if (bridgeFromLastSeen) prevTs = ts
            continue
        }
        if (firstFreshTs == 0L) firstFreshTs = ts
        if (ts > latestTs) latestTs = ts
        newCount++
        if (prevTs > 0L) {
            val dtMs = (ts - prevTs) / 1_000_000.0
            if (dtMs in 1.0..2500.0) {
                freshIntervals.add(dtMs.toFloat())
            }
        }
        prevTs = ts
    }

    if (newCount == 0) {
        return FrameIntervalBatch(0f, 0f, 0f, emptyList(), latestTs)
    }

    // Compute accurate FPS from exact interval count over interval span (avoids +1 fencepost bias)
    val spanSec = if (freshIntervals.isNotEmpty()) {
        freshIntervals.sumOf { it.toDouble() } / 1000.0
    } else {
        (latestTs - firstFreshTs) / 1_000_000_000.0
    }
    val fps = when {
        freshIntervals.isNotEmpty() && spanSec >= 0.05 ->
            (freshIntervals.size / spanSec).toFloat().coerceIn(0f, 240f)
        freshIntervals.isNotEmpty() ->
            (1000.0 / freshIntervals.average()).toFloat().coerceIn(0f, 240f)
        spanSec >= 0.08 ->
            (newCount / spanSec).toFloat().coerceIn(0f, 240f)
        else -> newCount.toFloat().coerceIn(0f, 240f)
    }

    val maxMs = freshIntervals.maxOrNull() ?: if (fps > 0.5f) 1000f / fps else 0f
    val sorted = freshIntervals.sorted()
    val p95Ms = if (sorted.isNotEmpty()) {
        sorted[((sorted.size - 1) * 0.95f).roundToInt().coerceIn(0, sorted.lastIndex)]
    } else {
        maxMs
    }

    // Downsample per-second frame times slightly so JSON payload stays tiny even on 144Hz games
    // while ALWAYS preserving the peak spikes!
    val kept = if (freshIntervals.size <= maxFramesPerSec) {
        freshIntervals
    } else {
        val out = ArrayList<Float>(maxFramesPerSec)
        val bucketSize = freshIntervals.size.toFloat() / maxFramesPerSec
        for (i in 0 until maxFramesPerSec) {
            val start = (i * bucketSize).toInt().coerceIn(0, freshIntervals.lastIndex)
            val end = ((i + 1) * bucketSize).toInt().coerceIn(start + 1, freshIntervals.size)
            var peak = 0f
            for (j in start until end) {
                if (freshIntervals[j] > peak) peak = freshIntervals[j]
            }
            out.add(peak)
        }
        out
    }

    return FrameIntervalBatch(
        fps = fps,
        maxFrameMs = maxMs,
        p95FrameMs = p95Ms,
        frameTimesMs = kept,
        latestPresentNs = latestTs,
    )
}

/**
 * Formats CPU index lists into Scene-style cluster labels (`CPU 0~5`, `CPU 6~7`, `CPU 7`).
 */
fun formatClusterLabel(cpus: List<Int>): String {
    if (cpus.isEmpty()) return "CPU"
    val sorted = cpus.distinct().sorted()
    val first = sorted.first()
    val last = sorted.last()
    return if (first == last) "CPU $first" else "CPU $first~$last"
}

/**
 * Computes the true elapsed duration (seconds) spanned by [samples], even when a long session
 * (>20 minutes) was downsampled by [PerfSessionCodec] to stay safely under Binder limits.
 */
fun computeSamplesSpanSec(samples: List<PerfSample>, fallbackDurationSec: Int = 0): Int {
    if (samples.isEmpty()) return fallbackDurationSec.coerceAtLeast(0)
    if (samples.size == 1) return 1
    val span = samples.last().elapsedSec - samples.first().elapsedSec + 1
    return max(span, samples.size)
}

/** Single frame-time spike positioned at normalized [xFrac] (`0f..1f`) along the session timeline. */
data class FrameTimeSpike(
    val xFrac: Float,
    val ms: Float,
)

/**
 * Maps per-second frame-time spikes onto the actual elapsed-time X axis (`0f..1f`) so 0-FPS gaps
 * and variable frame densities stay aligned 1:1 with the FPS/Temperature charts above it.
 */
fun buildTimeAlignedFrameSpikes(samples: List<PerfSample>): List<FrameTimeSpike> {
    if (samples.isEmpty()) return emptyList()
    val tStart = samples.first().elapsedSec
    val tEnd = samples.last().elapsedSec
    val useElapsed = samples.size >= 2 && tEnd > tStart
    val span = if (useElapsed) (tEnd - tStart).toFloat() else (samples.size - 1).coerceAtLeast(1).toFloat()
    val out = ArrayList<FrameTimeSpike>(samples.size * 8)
    for (idx in samples.indices) {
        val s = samples[idx]
        val basePos = if (useElapsed) (s.elapsedSec - tStart).toFloat() else idx.toFloat()
        val nextPos = if (idx < samples.lastIndex) {
            if (useElapsed) (samples[idx + 1].elapsedSec - tStart).toFloat() else (idx + 1).toFloat()
        } else {
            basePos + 1f
        }
        val baseFrac = (basePos / span).coerceIn(0f, 1f)
        val slotFrac = ((nextPos - basePos).coerceAtLeast(0f) / span).coerceIn(0f, 1f - baseFrac)
        if (s.frameTimesMs.isNotEmpty()) {
            val k = s.frameTimesMs.size
            for (j in 0 until k) {
                val ms = s.frameTimesMs[j]
                if (ms <= 0f) continue
                val xFrac = (baseFrac + (j.toFloat() / k) * slotFrac).coerceIn(0f, 1f)
                out.add(FrameTimeSpike(xFrac, ms))
            }
        } else if (s.frameTimeMaxMs > 0f) {
            out.add(FrameTimeSpike(baseFrac, s.frameTimeMaxMs))
        }
    }
    return out
}

fun isSurfaceFlingerLatencyEmpty(rawOutput: String): Boolean {
    if (rawOutput.isBlank()) return true
    var nonBlank = 0
    for (line in rawOutput.lineSequence()) {
        if (line.isNotBlank()) {
            nonBlank++
            if (nonBlank > 1) return false
        }
    }
    return true
}

fun normalizeSurfaceFlingerListLine(rawLine: String): String {
    val line = rawLine.trim()
    if (line.isEmpty()) return ""
    return if (line.startsWith("RequestedLayerState")) {
        val s = line.indexOf('{')
        val e = line.indexOf(" parentId")
        if (s >= 0 && e > s) line.substring(s + 1, e).trim() else line
    } else {
        line
    }
}

fun extractSurfaceFlingerLayerId(layerName: String): Long {
    val hash = layerName.lastIndexOf('#')
    if (hash < 0 || hash >= layerName.lastIndex) return 0L
    return layerName.substring(hash + 1).trim().toLongOrNull() ?: 0L
}

fun surfaceFlingerLayerPriority(layerName: String, targetPkg: String): Int = when {
    layerName.contains("SurfaceView") && layerName.contains("BLAST") -> 5
    layerName.contains("SurfaceView") -> 4
    layerName.contains("BLAST") -> 3
    targetPkg.isNotEmpty() && layerName.contains("$targetPkg/") -> 2
    else -> 1
}

fun isNoiseSurfaceFlingerLayer(cleaned: String, extraIgnoreToken: String = ""): Boolean {
    if (cleaned.isEmpty()) return true
    if (extraIgnoreToken.isNotEmpty() && cleaned.contains(extraIgnoreToken)) return true
    return cleaned.startsWith("Background for") ||
        cleaned.startsWith("Bounds for") ||
        cleaned.startsWith("Surface(name=") ||
        cleaned.startsWith("ActivityRecord{") ||
        cleaned.startsWith("WindowToken{") ||
        cleaned.startsWith("Task=") ||
        cleaned.startsWith("Display ") ||
        cleaned.startsWith("ColorFade") ||
        cleaned.startsWith("Mirror") ||
        cleaned.contains("MirrorRoot") ||
        cleaned.contains("StatusBar") ||
        cleaned.contains("NavigationBar") ||
        cleaned.contains("EdgeGameModeView") ||
        cleaned.contains("InputMethod") ||
        cleaned.contains("Wallpaper") ||
        cleaned.contains("ScreenDecor") ||
        cleaned.contains("NotificationShade") ||
        cleaned.contains("OriginHooks") ||
        cleaned.contains("Toast") ||
        cleaned.contains("PointerLocation") ||
        cleaned.contains("DimLayer") ||
        cleaned.contains("Splash Screen") ||
        cleaned.contains("SnapshotStartingWindow") ||
        cleaned.contains("TaskSnapshot") ||
        cleaned.contains("Letterbox") ||
        cleaned.contains("Input Consumer") ||
        cleaned.contains("RotationLayer") ||
        cleaned.contains("WindowedMagnification") ||
        cleaned.contains("HideDisplayCutout")
}

/**
 * Compact JSON serializer/deserializer for [PerfSession].
 * Automatically caps samples to [MAX_SERIALIZED_SAMPLES] so Binder transfers stay safe (< 380 KB).
 */
object PerfSessionCodec {

    private const val MAX_SERIALIZED_SAMPLES = 1_200

    fun toJson(session: PerfSession): String {
        val samples = if (session.samples.size <= MAX_SERIALIZED_SAMPLES) {
            session.samples
        } else {
            val step = session.samples.size.toFloat() / MAX_SERIALIZED_SAMPLES
            List(MAX_SERIALIZED_SAMPLES) { idx ->
                session.samples[(idx * step).toInt().coerceIn(0, session.samples.lastIndex)]
            }
        }
        val root = JSONObject().apply {
            put("id", session.id)
            put("pkg", session.packageName)
            put("app", session.appName)
            put("ver", session.appVersion)
            put("ts", session.startedAtMs)
            put("dur", session.durationSec)
            put("plat", session.platform)
            put("mod", session.model)
            put("os", session.osVersion)
            put("prof", session.profileTag)
            put("crop", session.layerCrop)
            put("note", session.note)

            put(
                "cls",
                JSONArray().apply {
                    for (c in session.clusters) {
                        put(
                            JSONObject().apply {
                                put("l", c.label)
                                put("m", c.maxFreqMhz)
                                put("c", JSONArray().apply { c.cpus.forEach { put(it) } })
                            },
                        )
                    }
                },
            )

            put(
                "smp",
                JSONArray().apply {
                    for (s in samples) {
                        put(
                            JSONObject().apply {
                                put("t", s.elapsedSec)
                                put("f", round1(s.fps))
                                put("fm", round1(s.frameTimeMaxMs))
                                put("fp", round1(s.frameTimeP95Ms))
                                if (s.frameTimesMs.isNotEmpty()) {
                                    put(
                                        "ft",
                                        JSONArray().apply {
                                            s.frameTimesMs.take(16).forEach { put(round1(it)) }
                                        },
                                    )
                                }
                                put("ct", round1(s.cpuTotalPct))
                                if (s.clusterUsagePct.isNotEmpty()) {
                                    put("cu", JSONArray().apply { s.clusterUsagePct.forEach { put(round1(it)) } })
                                }
                                if (s.clusterFreqMhz.isNotEmpty()) {
                                    put("cf", JSONArray().apply { s.clusterFreqMhz.forEach { put(it) } })
                                }
                                put("g", round1(s.gpuPct))
                                put("w", round2(s.powerWatts))
                                put("ma", s.currentMa)
                                put("cap", s.batteryPct)
                                put("bt", round1(s.batteryTempC))
                                put("st", round1(s.socTempC))
                            },
                        )
                    }
                },
            )

            put(
                "log",
                JSONArray().apply {
                    session.shellLogs.take(40).forEach { put(it.take(180)) }
                },
            )

            put(
                "thr",
                JSONArray().apply {
                    session.threads.take(25).forEach { th ->
                        put(
                            JSONObject().apply {
                                put("i", th.tid)
                                put("n", th.name.take(40))
                                put("a", round1(th.avgCpuPct))
                                put("p", round1(th.peakCpuPct))
                            },
                        )
                    }
                },
            )
        }
        return root.toString()
    }

    fun fromJson(raw: String): PerfSession? = runCatching {
        if (raw.isBlank()) return@runCatching null
        val root = JSONObject(raw)
        val id = root.optString("id").ifBlank { return@runCatching null }

        val clusters = ArrayList<CpuClusterInfo>()
        val clsArr = root.optJSONArray("cls")
        if (clsArr != null) {
            for (i in 0 until clsArr.length()) {
                val obj = clsArr.optJSONObject(i) ?: continue
                val cpusArr = obj.optJSONArray("c")
                val cpus = ArrayList<Int>()
                if (cpusArr != null) {
                    for (j in 0 until cpusArr.length()) cpus.add(cpusArr.optInt(j))
                }
                clusters.add(
                    CpuClusterInfo(
                        label = obj.optString("l", formatClusterLabel(cpus)),
                        cpus = cpus,
                        maxFreqMhz = obj.optInt("m", 2400),
                    ),
                )
            }
        }

        val samples = ArrayList<PerfSample>()
        val smpArr = root.optJSONArray("smp")
        if (smpArr != null) {
            for (i in 0 until smpArr.length()) {
                val obj = smpArr.optJSONObject(i) ?: continue
                val ftList = ArrayList<Float>()
                obj.optJSONArray("ft")?.let { arr ->
                    for (j in 0 until arr.length()) ftList.add(arr.optDouble(j, 0.0).toFloat())
                }
                val cuList = ArrayList<Float>()
                obj.optJSONArray("cu")?.let { arr ->
                    for (j in 0 until arr.length()) cuList.add(arr.optDouble(j, 0.0).toFloat())
                }
                val cfList = ArrayList<Int>()
                obj.optJSONArray("cf")?.let { arr ->
                    for (j in 0 until arr.length()) cfList.add(arr.optInt(j, 0))
                }
                samples.add(
                    PerfSample(
                        elapsedSec = obj.optInt("t", i),
                        fps = obj.optDouble("f", 0.0).toFloat(),
                        frameTimeMaxMs = obj.optDouble("fm", 0.0).toFloat(),
                        frameTimeP95Ms = obj.optDouble("fp", 0.0).toFloat(),
                        frameTimesMs = ftList,
                        cpuTotalPct = obj.optDouble("ct", 0.0).toFloat(),
                        clusterUsagePct = cuList,
                        clusterFreqMhz = cfList,
                        gpuPct = obj.optDouble("g", -1.0).toFloat(),
                        powerWatts = obj.optDouble("w", 0.0).toFloat(),
                        currentMa = obj.optInt("ma", 0),
                        batteryPct = obj.optInt("cap", 0),
                        batteryTempC = obj.optDouble("bt", 0.0).toFloat(),
                        socTempC = obj.optDouble("st", 0.0).toFloat(),
                    ),
                )
            }
        }

        val logs = ArrayList<String>()
        root.optJSONArray("log")?.let { arr ->
            for (i in 0 until arr.length()) {
                val line = arr.optString(i)
                if (line.isNotEmpty()) logs.add(line)
            }
        }

        val threads = ArrayList<ThreadLoadEntry>()
        root.optJSONArray("thr")?.let { arr ->
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                threads.add(
                    ThreadLoadEntry(
                        tid = obj.optInt("i", 0),
                        name = obj.optString("n", "thread"),
                        avgCpuPct = obj.optDouble("a", 0.0).toFloat(),
                        peakCpuPct = obj.optDouble("p", 0.0).toFloat(),
                    ),
                )
            }
        }

        PerfSession(
            id = id,
            packageName = root.optString("pkg", ""),
            appName = root.optString("app", root.optString("pkg", "Unknown")),
            appVersion = root.optString("ver", ""),
            startedAtMs = root.optLong("ts", System.currentTimeMillis()),
            durationSec = root.optInt("dur", samples.size),
            platform = root.optString("plat", ""),
            model = root.optString("mod", ""),
            osVersion = root.optString("os", ""),
            profileTag = root.optString("prof", "OriginHooks"),
            layerCrop = root.optString("crop", ""),
            note = root.optString("note", ""),
            clusters = clusters,
            samples = samples,
            shellLogs = logs,
            threads = threads,
        )
    }.getOrNull()

    private fun round1(v: Float): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Float): Double = (v * 100.0).roundToInt() / 100.0

    fun formatDecimal(v: Float, decimals: Int = 1): String =
        String.format(Locale.getDefault(), "%.${decimals}f", v)
}
