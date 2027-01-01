package com.originhooks.app.xposed.diag

import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free, debounced, LSPosed Hot-Reload-safe impact event reporter for Xposed hooks.
 *
 * Hooks call [record] on hot paths with O(1) atomic increments and optional per-key cooldowns;
 * deltas are batched on a single daemon thread and sent to [com.originhooks.app.diagnostics.DiagnosticsProvider]
 * (`method = "impact"`). Zero blocking on system_server / SystemUI threads.
 */
object HookImpactReporter {

    private const val FLUSH_DEBOUNCE_MS = 8_000L
    private const val URGENT_FLUSH_DEBOUNCE_MS = 2_000L
    private const val MAX_RETRY_PENDING_PER_METRIC = 500L
    private const val MAX_COOLDOWN_KEYS = 64

    @Volatile
    private var shutdown = false

    private val pending = ConcurrentHashMap<String, AtomicLong>()
    private val lastRecordedMs = ConcurrentHashMap<String, Long>()
    private val flushScheduled = AtomicBoolean(false)

    private val executorLock = Any()
    private var executor: ScheduledExecutorService? = null
    private var pendingFuture: ScheduledFuture<*>? = null

    /**
     * Records a hook impact event. Safe to invoke from any hooked thread.
     *
     * @param metricKey Metric identifier matching [com.originhooks.app.impact.ImpactMetric.key].
     * @param delta Positive increment (default 1).
     * @param cooldownMs Optional minimum interval between counted events for [cooldownKey].
     * @param cooldownKey Key used for throttling noisy hooks (defaults to [metricKey]).
     * @param urgent If true, flushes sooner (~2s instead of ~8s).
     */
    fun record(
        metricKey: String,
        delta: Long = 1L,
        cooldownMs: Long = 0L,
        cooldownKey: String = metricKey,
        urgent: Boolean = false,
    ) {
        if (shutdown || delta <= 0L || metricKey.isBlank()) return
        if (cooldownMs > 0L) {
            val now = SystemClock.elapsedRealtime()
            val prev = lastRecordedMs[cooldownKey]
            if (prev != null && now - prev < cooldownMs) return
            if (lastRecordedMs.size >= MAX_COOLDOWN_KEYS && !lastRecordedMs.containsKey(cooldownKey)) {
                lastRecordedMs.clear()
            }
            lastRecordedMs[cooldownKey] = now
        }
        val counter = pending[metricKey] ?: pending.computeIfAbsent(metricKey) { AtomicLong(0L) }
        counter.addAndGet(delta)
        scheduleFlush(if (urgent) URGENT_FLUSH_DEBOUNCE_MS else FLUSH_DEBOUNCE_MS)
    }

    private fun scheduleFlush(delayMs: Long) {
        if (shutdown) return
        if (!flushScheduled.compareAndSet(false, true)) return
        runCatching {
            synchronized(executorLock) {
                if (shutdown) {
                    flushScheduled.set(false)
                    return
                }
                val exec = executor ?: Executors.newSingleThreadScheduledExecutor { runnable ->
                    Thread(runnable, "OH-ImpactFlush").apply { isDaemon = true }
                }.also { executor = it }
                pendingFuture = exec.schedule({
                    flushScheduled.set(false)
                    flushPending()
                }, delayMs, TimeUnit.MILLISECONDS)
            }
        }.onFailure {
            flushScheduled.set(false)
        }
    }

    private fun flushPending() {
        if (shutdown) return
        val drained = LinkedHashMap<String, Long>()
        for ((key, counter) in pending) {
            val value = counter.getAndSet(0L)
            if (value > 0L) {
                drained[key] = value
            }
        }
        if (drained.isEmpty()) return

        val sent = runCatching {
            val ctx = HookDiagnosticTracker.resolveProcessContext() ?: return@runCatching false
            val payload = JSONObject().apply {
                for ((k, v) in drained) {
                    put(k, v)
                }
            }.toString()
            val uri = Uri.parse("content://${HookDiagnosticTracker.PROVIDER_AUTHORITY}")
            val extras = Bundle().apply {
                putString(HookDiagnosticTracker.EXTRA_PAYLOAD, payload)
            }
            val pkgTag = HookDiagnosticTracker.currentPackageTag()
            val res = ctx.contentResolver.call(
                uri,
                HookDiagnosticTracker.METHOD_IMPACT,
                pkgTag,
                extras,
            )
            res?.getBoolean("ok", false) == true
        }.getOrDefault(false)

        if (!sent && !shutdown) {
            for ((key, value) in drained) {
                val counter = pending[key] ?: pending.computeIfAbsent(key) { AtomicLong(0L) }
                val updated = (counter.get() + value).coerceAtMost(MAX_RETRY_PENDING_PER_METRIC)
                counter.set(updated)
            }
        }
    }

    fun cleanupForHotReload() {
        shutdown = true
        flushScheduled.set(false)
        synchronized(executorLock) {
            runCatching { pendingFuture?.cancel(false) }
            pendingFuture = null
            runCatching { executor?.shutdownNow() }
            executor = null
        }
        lastRecordedMs.clear()
        pending.clear()
    }

    fun resetForHotReload() {
        shutdown = false
    }
}
