package com.originhooks.app.impact

import android.content.Context
import android.os.Process
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Thread-safe local persistence for real hook impact counters reported via
 * [com.originhooks.app.diagnostics.DiagnosticsProvider].
 *
 * Uses daily local-date rollover (`yyyy-MM-dd`) alongside cumulative all-time totals.
 */
object ImpactStore {

    private const val PREFS_NAME = "originhooks_impact_stats"
    private const val KEY_TODAY_DATE = "today_date"
    private const val KEY_LAST_EVENT_MS = "last_event_ms"
    private const val PREFIX_TODAY = "today_"
    private const val PREFIX_TOTAL = "total_"
    private const val MAX_DELTA_PER_METRIC = 500L

    private val lock = Any()
    private val _version = MutableStateFlow(0L)
    val version: StateFlow<Long> = _version.asStateFlow()

    internal fun currentDateKey(nowMs: Long = System.currentTimeMillis()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(nowMs))

    private val FLAT_JSON_PAIR_REGEX = Regex(""""([a-z0-9_]+)"\s*:\s*(-?\d+)""")

    /**
     * Pure parser for flat impact delta payloads (`{"ota_blocked":2,"fcm_wakes":3}`).
     * Unknown keys, non-positive values, and malformed JSON are ignored; each metric is clamped.
     */
    internal fun parseImpactDeltaJson(rawJson: String): Map<ImpactMetric, Long> {
        val trimmed = rawJson.trim()
        if (!trimmed.startsWith('{') || !trimmed.endsWith('}')) return emptyMap()
        val result = LinkedHashMap<ImpactMetric, Long>()
        for (match in FLAT_JSON_PAIR_REGEX.findAll(trimmed)) {
            val metric = ImpactMetric.fromKey(match.groupValues[1]) ?: continue
            val rawVal = match.groupValues[2].toLongOrNull() ?: continue
            if (rawVal > 0L) {
                result[metric] = rawVal.coerceAtMost(MAX_DELTA_PER_METRIC)
            }
        }
        return result
    }

    /**
     * Accepts a Binder-UID-verified batch of metric deltas from a hooked process.
     */
    fun acceptBatch(
        context: Context,
        callingUid: Int,
        declaredPkg: String?,
        rawJson: String,
    ): Boolean {
        val deltas = parseImpactDeltaJson(rawJson)
        if (deltas.isEmpty()) return false

        val pkg = declaredPkg.orEmpty().trim()
        val verified = verifyCaller(context, callingUid, pkg)
        if (!verified) return false

        val nowMs = System.currentTimeMillis()
        val today = currentDateKey(nowMs)

        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storedDate = prefs.getString(KEY_TODAY_DATE, "").orEmpty()
            val rolledOver = storedDate != today
            val editor = prefs.edit()
            if (rolledOver) {
                for (metric in ImpactMetric.entries) {
                    editor.putLong(PREFIX_TODAY + metric.key, 0L)
                }
                editor.putString(KEY_TODAY_DATE, today)
            }
            for ((metric, delta) in deltas) {
                val prevToday = if (rolledOver) 0L else prefs.getLong(PREFIX_TODAY + metric.key, 0L)
                val prevTotal = prefs.getLong(PREFIX_TOTAL + metric.key, 0L)
                editor.putLong(PREFIX_TODAY + metric.key, (prevToday + delta).coerceAtLeast(0L))
                editor.putLong(PREFIX_TOTAL + metric.key, (prevTotal + delta).coerceAtLeast(0L))
            }
            editor.putLong(KEY_LAST_EVENT_MS, nowMs)
            editor.apply()
        }
        _version.value = _version.value + 1L
        return true
    }

    fun loadSnapshot(context: Context): ImpactSnapshot {
        val today = currentDateKey()
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val storedDate = prefs.getString(KEY_TODAY_DATE, "").orEmpty()
            val sameDay = storedDate == today
            val todayMap = LinkedHashMap<ImpactMetric, Long>()
            val totalMap = LinkedHashMap<ImpactMetric, Long>()
            for (metric in ImpactMetric.entries) {
                val t = if (sameDay) prefs.getLong(PREFIX_TODAY + metric.key, 0L).coerceAtLeast(0L) else 0L
                val all = prefs.getLong(PREFIX_TOTAL + metric.key, 0L).coerceAtLeast(0L)
                todayMap[metric] = t
                totalMap[metric] = all
            }
            val lastMs = prefs.getLong(KEY_LAST_EVENT_MS, 0L).coerceAtLeast(0L)
            return ImpactSnapshot(
                todayDateKey = today,
                todayCounts = todayMap,
                totalCounts = totalMap,
                lastEventAtMs = lastMs,
            )
        }
    }

    fun resetAll(context: Context) {
        val today = currentDateKey()
        synchronized(lock) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .clear()
                .putString(KEY_TODAY_DATE, today)
                .apply()
        }
        _version.value = _version.value + 1L
    }

    private fun verifyCaller(context: Context, callingUid: Int, declaredPkg: String): Boolean {
        if (callingUid == Process.myUid() || callingUid == Process.SYSTEM_UID) {
            return true
        }
        if (declaredPkg.isBlank()) return false
        val pm = context.packageManager
        val callerPkgs = runCatching {
            pm.getPackagesForUid(callingUid)?.toSet().orEmpty()
        }.getOrDefault(emptySet())
        return declaredPkg in callerPkgs
    }
}
