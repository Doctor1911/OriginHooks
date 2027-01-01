package com.originhooks.app.impact

import com.originhooks.app.model.FeatureRegistry

/**
 * Real-world hook impact metrics aggregated locally from hooked system/app processes
 * via [com.originhooks.app.diagnostics.DiagnosticsProvider] (`method = "impact"`).
 */
enum class ImpactMetric(
    val key: String,
    val featureId: String,
    val isDurationMinutes: Boolean = false,
) {
    OTA_BLOCKED(
        key = "ota_blocked",
        featureId = FeatureRegistry.FEATURE_BLOCK_VIVO_OTA,
    ),
    CN_PROMPTS_BLOCKED(
        key = "cn_prompts_blocked",
        featureId = FeatureRegistry.FEATURE_BLOCK_DOMESTIC_PROMPTS,
    ),
    HEADSUP_BLOCKED(
        key = "headsup_blocked",
        featureId = FeatureRegistry.FEATURE_PER_APP_HEADSUP_BLOCK,
    ),
    SILENT_REBOOT_BLOCKED(
        key = "silent_reboot_blocked",
        featureId = FeatureRegistry.FEATURE_BLOCK_SILENT_REBOOT,
    ),
    BYPASS_SESSIONS(
        key = "bypass_sessions",
        featureId = FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE,
    ),
    BYPASS_MINUTES(
        key = "bypass_minutes",
        featureId = FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE,
        isDurationMinutes = true,
    ),
    FCM_WAKES(
        key = "fcm_wakes",
        featureId = FeatureRegistry.FEATURE_FCM_FIX,
    ),
    ACCESSIBILITY_SAVED(
        key = "accessibility_saved",
        featureId = FeatureRegistry.FEATURE_KEEP_ACCESSIBILITY,
    ),
    ISLAND_TRACKS(
        key = "island_tracks",
        featureId = FeatureRegistry.FEATURE_ISLAND_LYRIC_STRIP,
    );

    companion object {
        private val byKey: Map<String, ImpactMetric> = entries.associateBy { it.key }

        fun fromKey(key: String?): ImpactMetric? = key?.let { byKey[it] }
    }
}

data class ImpactSnapshot(
    val todayDateKey: String = "",
    val todayCounts: Map<ImpactMetric, Long> = emptyMap(),
    val totalCounts: Map<ImpactMetric, Long> = emptyMap(),
    val lastEventAtMs: Long = 0L,
) {
    /** Total discrete protection/enhancement events recorded today (excluding raw minute ticks). */
    val todayEventTotal: Long
        get() = todayCounts.entries
            .filterNot { it.key.isDurationMinutes }
            .sumOf { it.value.coerceAtLeast(0L) }

    /** Total discrete protection/enhancement events recorded all-time (excluding raw minute ticks). */
    val allTimeEventTotal: Long
        get() = totalCounts.entries
            .filterNot { it.key.isDurationMinutes }
            .sumOf { it.value.coerceAtLeast(0L) }

    val todayBypassMinutes: Long
        get() = todayCounts[ImpactMetric.BYPASS_MINUTES] ?: 0L

    val totalBypassMinutes: Long
        get() = totalCounts[ImpactMetric.BYPASS_MINUTES] ?: 0L

    val hasAnyActivity: Boolean
        get() = allTimeEventTotal > 0L || totalBypassMinutes > 0L

    fun todayOf(metric: ImpactMetric): Long = todayCounts[metric] ?: 0L

    fun totalOf(metric: ImpactMetric): Long = totalCounts[metric] ?: 0L

    /**
     * Returns top active metrics sorted by today's activity first, then all-time activity.
     */
    fun topActiveMetrics(limit: Int = 3): List<ImpactMetric> =
        ImpactMetric.entries
            .filter { todayOf(it) > 0L || totalOf(it) > 0L }
            .sortedWith(
                compareByDescending<ImpactMetric> { todayOf(it) }
                    .thenByDescending { totalOf(it) },
            )
            .take(limit)
}
