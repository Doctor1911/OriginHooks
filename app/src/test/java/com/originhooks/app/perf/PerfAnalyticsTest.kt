package com.originhooks.app.perf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PerfAnalyticsTest {

    @Test
    fun computePerfKpis_calculatesFpsJitterFivePercentLowAndPowerAccurately() {
        // 25 samples (~60 FPS steady with 2 stutter drops to 30 FPS / 33.3ms)
        val samples = List(25) { sec ->
            val stutter = sec == 10 || sec == 20
            val fps = if (stutter) 30f else 60f
            val ft = if (stutter) 33.3f else 16.6f
            PerfSample(
                elapsedSec = sec,
                fps = fps,
                frameTimeMaxMs = ft,
                frameTimeP95Ms = ft,
                frameTimesMs = listOf(ft, ft),
                cpuTotalPct = 42f,
                clusterUsagePct = listOf(35f, 55f),
                clusterFreqMhz = listOf(1800, 3200),
                gpuPct = 65f,
                powerWatts = 3.5f + (sec % 3) * 0.25f,
                currentMa = 900,
                batteryPct = 80,
                batteryTempC = 34.5f + if (sec > 15) 1.5f else 0f,
                socTempC = 45.0f + if (sec > 15) 5.0f else 0f,
            )
        }
        val kpi = computePerfKpis(samples)
        assertEquals(60f, kpi.maxFps, 0.1f)
        assertEquals(30f, kpi.minFps, 0.1f)
        assertEquals(57.6f, kpi.avgFps, 0.2f)
        assertNotNull(kpi.fivePercentLowFps)
        assertTrue(kpi.fivePercentLowFps!! in 29f..31f)
        assertEquals(33.3f, kpi.maxFrameTimeMs, 0.1f)
        assertEquals(4, kpi.jankFrameCount)
        assertEquals(36.0f, kpi.maxBatTempC, 0.1f)
        assertEquals(50.0f, kpi.maxSocTempC, 0.1f)
        assertTrue(kpi.avgPowerW in 3.6f..3.9f)
    }

    @Test
    fun parseSurfaceFlingerLatency_extractsIntervalsAndDeduplicates() {
        val base = 1_000_000_000_000L
        val step120Hz = 8_333_333L // ~8.33ms -> 120 FPS
        val sb = StringBuilder("8333333\n")
        for (i in 0..10) {
            val t = base + i * step120Hz
            sb.append("${t - 1000}\t$t\t${t + 1000}\n")
        }
        val first = parseSurfaceFlingerLatency(sb.toString(), lastSeenPresentNs = 0L)
        assertTrue(first.fps in 115f..125f)
        assertEquals(10, first.frameTimesMs.size)
        assertEquals(base + 10 * step120Hz, first.latestPresentNs)

        // Calling again with same buffer and updated watermark must yield 0 fresh frames
        val dup = parseSurfaceFlingerLatency(sb.toString(), lastSeenPresentNs = first.latestPresentNs)
        assertEquals(0f, dup.fps, 0.01f)
        assertTrue(dup.frameTimesMs.isEmpty())
    }

    @Test
    fun parseSurfaceFlingerLatency_noBridgeAcrossRecentsAvoidsFakeSpike() {
        val oldWatermark = 1_000_000_000_000L
        // User returned from Recents 1.8s later; new SurfaceView layer presents at 120 FPS
        val newBase = oldWatermark + 1_800_000_000L
        val step120Hz = 8_333_333L
        val sb = StringBuilder("8333333\n")
        for (i in 0..10) {
            val t = newBase + i * step120Hz
            sb.append("${t - 1000}\t$t\t${t + 1000}\n")
        }
        val resumed = parseSurfaceFlingerLatency(
            rawOutput = sb.toString(),
            lastSeenPresentNs = oldWatermark,
            bridgeFromLastSeen = false,
        )
        assertTrue(resumed.fps in 115f..125f)
        assertTrue("Must not inject 1800ms pause gap as frame spike", resumed.maxFrameMs < 15f)
        assertEquals(10, resumed.frameTimesMs.size)
    }

    @Test
    fun surfaceFlingerLayerHelpers_filterNoiseAndPreferNewerLayerId() {
        val pkg = "com.riotgames.league.wildrift"
        val bg = "Background for SurfaceView[$pkg/$pkg.MainActivity](BLAST)#999"
        val oldSv = "SurfaceView[$pkg/$pkg.MainActivity](BLAST)#120"
        val newSv = "SurfaceView[$pkg/$pkg.MainActivity](BLAST)#458"
        assertTrue(isNoiseSurfaceFlingerLayer(bg))
        assertTrue(!isNoiseSurfaceFlingerLayer(newSv))
        assertEquals(458L, extractSurfaceFlingerLayerId(newSv))
        assertTrue(extractSurfaceFlingerLayerId(newSv) > extractSurfaceFlingerLayerId(oldSv))
        assertEquals(5, surfaceFlingerLayerPriority(newSv, pkg))
    }

    @Test
    fun computeSamplesSpanSec_andTimeAlignedSpikes_handleDownsampledLongSessions() {
        val samples = listOf(
            PerfSample(elapsedSec = 0, fps = 120f, frameTimeMaxMs = 8.3f, frameTimeP95Ms = 8.3f, frameTimesMs = listOf(8.3f, 8.3f)),
            PerfSample(elapsedSec = 900, fps = 120f, frameTimeMaxMs = 8.4f, frameTimeP95Ms = 8.4f, frameTimesMs = listOf(8.4f, 8.4f)),
            PerfSample(elapsedSec = 1849, fps = 0f, frameTimeMaxMs = 0f, frameTimeP95Ms = 0f, frameTimesMs = emptyList()),
        )
        assertEquals(1850, computeSamplesSpanSec(samples, fallbackDurationSec = 1850))
        val spikes = buildTimeAlignedFrameSpikes(samples)
        assertEquals(4, spikes.size)
        // Spikes from t=0..900 should remain in the first ~half of the 1849s timeline
        assertTrue(spikes.all { it.xFrac < 0.75f })
    }

    @Test
    fun formatClusterLabel_formatsRangesCleanly() {
        assertEquals("CPU 0~5", formatClusterLabel(listOf(5, 0, 2, 1, 4, 3)))
        assertEquals("CPU 6~7", formatClusterLabel(listOf(6, 7)))
        assertEquals("CPU 7", formatClusterLabel(listOf(7)))
    }
}
