package com.originhooks.app.model

import com.originhooks.app.ui.AppStrings

enum class FeatureCategory {
    DEV_TEST,
    UI_EFFECTS,
    STATUS_BAR,
    ISLAND,
    LAUNCHER,
    GAMES,
    SYSTEM_NETWORK,
    CN_RESTRICTIONS,
    GESTURES_AI,
    CHARGING,
}

enum class FeatureBadge {
    NONE,
    NEW,
    FIX,
    UNSTABLE,
}

enum class FeatureUnavailableReason {
    ORIGIN_OS6_PLUS,
    ORIGIN_OS7_NATIVE,
}

data class HookFeature(
    val id: String,
    val category: FeatureCategory,
    val targetPackage: String,
    val targetAppLabel: String,
    val requiresLsposed: Boolean = true,
    val hasSettings: Boolean = false,
    val defaultEnabled: Boolean = false,
    val badge: FeatureBadge = FeatureBadge.NONE,
    val requiresOriginOs6Plus: Boolean = false,
    val unsupportedOnOriginOs7Plus: Boolean = false,
    val titleProvider: (AppStrings) -> String,
    val descriptionProvider: (AppStrings) -> String,
    val lsposedInstructionProvider: (AppStrings) -> String,
)

data class FeatureRuntimeState(
    val feature: HookFeature,
    val isHookConfirmed: Boolean,
    val isEnabled: Boolean,
    val lastHookedTimeMs: Long = 0L,
    val lastHookDetail: String = "",
    val unavailableReason: FeatureUnavailableReason? = null,
)
