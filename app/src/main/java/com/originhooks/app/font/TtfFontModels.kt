package com.originhooks.app.font

/**
 * Result of inspecting a raw `.ttf` / `.otf` font file before applying or patching.
 */
data class FontInspectInfo(
    val isValid: Boolean,
    val errorReason: String? = null,
    val isTrueType: Boolean = true,
    val familyName: String = "",
    val subfamilyName: String = "",
    val fullName: String = "",
    val unitsPerEm: Int = 1000,
    val weightClass: Int = 400,
    val numGlyphs: Int = 0,
    val totalMappedChars: Int = 0,
    val hasFvarWght: Boolean = false,
    val wghtMin: Int = 400,
    val wghtDefault: Int = 400,
    val wghtMax: Int = 400,
    val vnNfcCovered: Int = 0,
    val vnNfcTotal: Int = 134,
    val missingNfdMarks: List<Int> = emptyList(),
    val hasWideDegreeSign: Boolean = false,
    val hasWideEnDash: Boolean = false,
    val degreeAdvanceRatio: Float = 0f,
    val spaceAdvanceRatio: Float = 0f,
    val fileSizeBytes: Int = 0,
) {
    val displayName: String
        get() = fullName.ifBlank { familyName }.ifBlank { "Custom Font" }

    val needsVietnameseNfdFix: Boolean
        get() = isValid && isTrueType && vnNfcCovered >= 20 && missingNfdMarks.isNotEmpty()

    val needsCjkPunctFix: Boolean
        get() = isValid && isTrueType && (hasWideDegreeSign || hasWideEnDash)
}

/**
 * Binary patch options applied strictly to a copy of the selected font file
 * (never modifies the user's original font).
 */
data class FontPatchOptions(
    val fixVietnameseNfd: Boolean = true,
    val fixCjkPunctuationWidth: Boolean = true,
    val spaceWidthPercent: Int = 100,
    val lineHeightPercent: Int = 100,
    val fontScalePercent: Int = 100,
    val variableWeight: Int = 0,
) {
    fun hasAnyModification(): Boolean =
        fixVietnameseNfd ||
            fixCjkPunctuationWidth ||
            spaceWidthPercent != 100 ||
            lineHeightPercent != 100 ||
            fontScalePercent != 100 ||
            variableWeight > 0

    fun signature(): String =
        "${if (fixVietnameseNfd) 1 else 0}_${if (fixCjkPunctuationWidth) 1 else 0}_${spaceWidthPercent}_${lineHeightPercent}_${fontScalePercent}_${variableWeight}"
}

/**
 * Saved entry in the user's local OriginHooks Font Library.
 */
data class SavedFontEntry(
    val id: String,
    val displayName: String,
    val fileName: String,
    val addedAtMs: Long,
    val sizeBytes: Long,
    val isVariable: Boolean = false,
    val wghtMin: Int = 400,
    val wghtDefault: Int = 400,
    val wghtMax: Int = 400,
    val vnNfcCovered: Int = 0,
    val missingNfdMarksCount: Int = 0,
    val hasWidePunct: Boolean = false,
)

/**
 * Built-in ROM stock font entry (dynamically checked via File.exists() for OS 5 & OS 6 compatibility).
 */
data class BuiltinRomFont(
    val id: String,
    val displayName: String,
    val path: String,
    val isDefaultVivoSans: Boolean = false,
)

/**
 * Snapshot of currently active system font & typography settings on the device.
 */
data class SystemFontLiveStatus(
    val activeSymlinkTarget: String,
    val activeFontLabel: String,
    val isCustomActive: Boolean,
    val isVivoSansActive: Boolean,
    val fontScale: Float,
    val fontWeightAdjustment: Int,
    val vivoWeightProp: Int,
)
