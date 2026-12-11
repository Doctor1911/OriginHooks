package com.originhooks.app.model

import com.originhooks.app.ui.AppStrings

enum class FeatureCategory {
    UI_STATUSBAR,
    SYSTEM_NETWORK,
    CN_RESTRICTIONS,
    GESTURES_AI,
}

data class HookFeature(
    val id: String,
    val category: FeatureCategory,
    val targetPackage: String,
    val targetAppLabel: String,
    val requiresLsposed: Boolean = true,
    val hasSettings: Boolean = false,
    val defaultEnabled: Boolean = false,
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
)
