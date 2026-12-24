package com.originhooks.app.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Color as AndroidColor
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.ThemeColorSpecOption
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.model.ThemePaletteStyleOption
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

val LocalIsDarkTheme = compositionLocalOf { false }
val LocalHasCustomBackground = compositionLocalOf { false }
val LocalCardAlpha = compositionLocalOf { 1f }
val LocalUiStyle = compositionLocalOf { AppUiStyle.MIUIX }
val LocalCustomTextColor = compositionLocalOf<Color?> { null }

/**
 * Provides a frosted tonal cover color for sub-screen TopAppBars whenever a custom
 * wallpaper is active, harmonizing with the card glass hue & Light/Dark mode instead of
 * a harsh solid black/white slab, while keeping stock pure Miuix `surface` when no wallpaper is set.
 */
@Composable
fun originTopBarColor(): Color {
    if (!LocalHasCustomBackground.current) {
        return MiuixTheme.colorScheme.surface
    }
    val customText = LocalCustomTextColor.current
    val cardAlpha = LocalCardAlpha.current
    val baseBg = if (customText != null) {
        if (customText.luminance() < 0.45f) Color(0xFFF3F5F9) else Color(0xFF141418)
    } else {
        MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 1f)
    }
    return baseBg.copy(alpha = maxOf(cardAlpha + 0.16f, 0.80f).coerceAtMost(0.90f))
}

/**
 * Silky vertical gradient veil for main-shell TopAppBars (where the scroll viewport is
 * already clipped below the bar), blending the status bar & title seamlessly into custom
 * wallpapers with zero harsh horizontal cut-line.
 */
@Composable
fun originTopBarGradientBrush(): Brush {
    val customText = LocalCustomTextColor.current
    val cardAlpha = LocalCardAlpha.current
    val isDark = LocalIsDarkTheme.current
    val baseBg = when {
        customText != null -> if (customText.luminance() < 0.45f) Color(0xFFF4F6FA) else Color(0xFF121318)
        isDark -> lerp(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 1f), Color(0xFF0E1015), 0.25f)
        else -> lerp(MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 1f), Color.White, 0.35f)
    }
    val topAlpha = (cardAlpha + 0.16f).coerceIn(0.62f, 0.84f)
    val midAlpha = (cardAlpha * 0.62f).coerceIn(0.28f, 0.56f)
    return Brush.verticalGradient(
        0.0f to baseBg.copy(alpha = topAlpha),
        0.65f to baseBg.copy(alpha = midAlpha),
        1.0f to Color.Transparent,
    )
}

data class ResolvedThemeBundle(
    val controller: ThemeController,
    val colors: Colors,
    val materialColorScheme: ColorScheme,
    val isDark: Boolean,
    val customTextColor: Color?,
)

fun ThemePaletteStyleOption.toMiuixStyle(): ThemePaletteStyle = when (this) {
    ThemePaletteStyleOption.TONAL_SPOT -> ThemePaletteStyle.TonalSpot
    ThemePaletteStyleOption.NEUTRAL -> ThemePaletteStyle.Neutral
    ThemePaletteStyleOption.VIBRANT -> ThemePaletteStyle.Vibrant
    ThemePaletteStyleOption.EXPRESSIVE -> ThemePaletteStyle.Expressive
    ThemePaletteStyleOption.RAINBOW -> ThemePaletteStyle.Rainbow
    ThemePaletteStyleOption.FRUIT_SALAD -> ThemePaletteStyle.FruitSalad
    ThemePaletteStyleOption.MONOCHROME -> ThemePaletteStyle.Monochrome
    ThemePaletteStyleOption.FIDELITY -> ThemePaletteStyle.Fidelity
    ThemePaletteStyleOption.CONTENT -> ThemePaletteStyle.Content
    ThemePaletteStyleOption.CMF -> ThemePaletteStyle.Cmf
}

fun ThemeColorSpecOption.toMiuixSpec(): ThemeColorSpec = when (this) {
    ThemeColorSpecOption.SPEC_2025 -> ThemeColorSpec.Spec2025
    ThemeColorSpecOption.SPEC_2021 -> ThemeColorSpec.Spec2021
}

fun parseHexToComposeColor(hex: String): Color? {
    val clean = hex.trim()
    if (clean.isEmpty()) return null
    val normalized = if (clean.startsWith("#")) clean else "#$clean"
    return runCatching { Color(AndroidColor.parseColor(normalized)) }.getOrNull()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun buildMaterialColorSchemeFromMiuix(
    base: Colors,
    isDark: Boolean,
): ColorScheme {
    return if (isDark) {
        val surface = base.surface
        val lowest = lerp(surface, Color.Black, 0.35f)
        val low = lerp(surface, base.surfaceContainer, 0.55f)
        val container = base.surfaceContainer
        val high = base.surfaceContainerHigh
        val highest = base.surfaceContainerHighest
        val bright = lerp(high, Color.White, 0.06f)
        val dim = lerp(surface, Color.Black, 0.2f)
        val tertiary = lerp(base.primary, Color(0xFFA78BFA), 0.35f)
        darkColorScheme(
            primary = base.primary,
            onPrimary = base.onPrimary,
            primaryContainer = base.primaryContainer,
            onPrimaryContainer = base.onPrimaryContainer,
            secondary = base.secondary,
            onSecondary = base.onSecondary,
            secondaryContainer = base.secondaryContainer,
            onSecondaryContainer = base.onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = base.onPrimary,
            tertiaryContainer = base.tertiaryContainer,
            onTertiaryContainer = base.onTertiaryContainer,
            background = base.background,
            onBackground = base.onBackground,
            surface = surface,
            onSurface = base.onSurface,
            surfaceVariant = base.surfaceVariant,
            onSurfaceVariant = base.onSurfaceVariantSummary,
            surfaceTint = base.primary,
            surfaceBright = bright,
            surfaceDim = dim,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = container,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest,
            outline = base.outline,
            outlineVariant = base.dividerLine,
            error = base.error,
            onError = base.onError,
            errorContainer = base.errorContainer,
            onErrorContainer = base.onErrorContainer,
        )
    } else {
        val surface = base.surface
        val lowest = Color.White
        val low = lerp(surface, base.surfaceContainer, 0.50f)
        val container = base.surfaceContainer
        val high = base.surfaceContainerHigh
        val highest = base.surfaceContainerHighest
        val bright = Color.White
        val dim = lerp(surface, Color.Black, 0.06f)
        val tertiary = lerp(base.primary, Color(0xFF7C3AED), 0.35f)
        lightColorScheme(
            primary = base.primary,
            onPrimary = base.onPrimary,
            primaryContainer = base.primaryContainer,
            onPrimaryContainer = base.onPrimaryContainer,
            secondary = base.secondary,
            onSecondary = base.onSecondary,
            secondaryContainer = base.secondaryContainer,
            onSecondaryContainer = base.onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = base.onPrimary,
            tertiaryContainer = base.tertiaryContainer,
            onTertiaryContainer = base.onTertiaryContainer,
            background = base.background,
            onBackground = base.onBackground,
            surface = surface,
            onSurface = base.onSurface,
            surfaceVariant = base.surfaceVariant,
            onSurfaceVariant = base.onSurfaceVariantSummary,
            surfaceTint = base.primary,
            surfaceBright = bright,
            surfaceDim = dim,
            surfaceContainerLowest = lowest,
            surfaceContainerLow = low,
            surfaceContainer = container,
            surfaceContainerHigh = high,
            surfaceContainerHighest = highest,
            outline = base.outline,
            outlineVariant = base.dividerLine,
            error = base.error,
            onError = base.onError,
            errorContainer = base.errorContainer,
            onErrorContainer = base.onErrorContainer,
        )
    }
}

private fun applySurfaceModifiersToMaterial(
    base: ColorScheme,
    isDark: Boolean,
    pureBlack: Boolean,
    hasBackground: Boolean,
    cardAlpha: Float,
    customTextColor: Color?,
): ColorScheme {
    val highAlpha = (cardAlpha + 0.06f).coerceAtMost(0.96f)
    val highestAlpha = (cardAlpha + 0.12f).coerceAtMost(0.98f)
    val surfaced = when {
        isDark && pureBlack && hasBackground -> base.copy(
            background = Color(0xFF121216),
            surface = Color.Black.copy(alpha = 0f),
            surfaceDim = Color.Black.copy(alpha = 0f),
            surfaceBright = Color(0xFF141419).copy(alpha = highAlpha),
            surfaceContainerLowest = Color.Black.copy(alpha = cardAlpha),
            surfaceContainerLow = Color(0xFF0A0A0D).copy(alpha = cardAlpha),
            surfaceContainer = Color(0xFF111115).copy(alpha = cardAlpha),
            surfaceContainerHigh = Color(0xFF18181E).copy(alpha = highAlpha),
            surfaceContainerHighest = Color(0xFF22222A).copy(alpha = highestAlpha),
            surfaceVariant = Color(0xFF16161B).copy(alpha = maxOf(cardAlpha, 0.88f)),
            secondaryContainer = base.secondaryContainer.copy(alpha = highAlpha),
        )

        isDark && pureBlack -> base.copy(
            background = Color.Black,
            surface = Color.Black,
            surfaceDim = Color.Black,
            surfaceBright = Color(0xFF1A1A20),
            surfaceContainerLowest = Color.Black,
            surfaceContainerLow = Color(0xFF0B0B0E),
            surfaceContainer = Color(0xFF121216),
            surfaceContainerHigh = Color(0xFF191920),
            surfaceContainerHighest = Color(0xFF23232C),
            surfaceVariant = Color(0xFF16161C),
        )

        hasBackground -> {
            val glassTintTarget = if (isDark) Color(0xFF0E1015) else Color.White
            val glassBlend = if (isDark) 0.22f else 0.36f
            base.copy(
                background = base.background,
                surface = base.surface.copy(alpha = 0f),
                surfaceDim = base.surfaceDim.copy(alpha = 0f),
                surfaceBright = lerp(base.surfaceBright, glassTintTarget, glassBlend).copy(alpha = highAlpha),
                surfaceContainerLowest = lerp(base.surfaceContainerLowest, glassTintTarget, glassBlend).copy(alpha = cardAlpha),
                surfaceContainerLow = lerp(base.surfaceContainerLow, glassTintTarget, glassBlend).copy(alpha = cardAlpha),
                surfaceContainer = lerp(base.surfaceContainer, glassTintTarget, glassBlend).copy(alpha = cardAlpha),
                surfaceContainerHigh = lerp(base.surfaceContainerHigh, glassTintTarget, glassBlend * 0.8f).copy(alpha = highAlpha),
                surfaceContainerHighest = lerp(base.surfaceContainerHighest, glassTintTarget, glassBlend * 0.6f).copy(alpha = highestAlpha),
                surfaceVariant = lerp(base.surfaceVariant, glassTintTarget, glassBlend * 0.7f).copy(alpha = maxOf(cardAlpha, 0.86f)),
                secondaryContainer = base.secondaryContainer.copy(alpha = highAlpha),
            )
        }

        else -> base
    }
    if (customTextColor == null) return surfaced
    val textIsDark = customTextColor.luminance() < 0.45f
    // Ensure solid popup/topBar background contrasts cleanly with customTextColor
    val safeSolidBg = when {
        hasBackground && textIsDark && isDark -> Color(0xFFF3F5F9)
        hasBackground && !textIsDark && !isDark -> Color(0xFF141418)
        else -> surfaced.background
    }
    return surfaced.copy(
        background = safeSolidBg,
        onBackground = customTextColor,
        onSurface = customTextColor,
        onSurfaceVariant = customTextColor.copy(alpha = 0.78f),
    )
}

@Composable
fun rememberResolvedThemeBundle(
    settings: AppUiSettings,
    hasBackground: Boolean = settings.hasGlobalBackground,
    applyCustomTextColor: Boolean = true,
): ResolvedThemeBundle {
    val context = LocalContext.current
    val systemDark = isSystemInDarkTheme()
    val isDark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val keyColor = remember(settings.keyColorHex) {
        parseHexToComposeColor(settings.keyColorHex)
    }
    val customTextColor = remember(settings.customTextColorHex, applyCustomTextColor) {
        if (applyCustomTextColor) parseHexToComposeColor(settings.customTextColorHex) else null
    }
    val useDynamicEngine = settings.useMonet || keyColor != null
    val schemeMode = when (settings.themeMode) {
        ThemeMode.SYSTEM -> if (useDynamicEngine) ColorSchemeMode.MonetSystem else ColorSchemeMode.System
        ThemeMode.LIGHT -> if (useDynamicEngine) ColorSchemeMode.MonetLight else ColorSchemeMode.Light
        ThemeMode.DARK -> if (useDynamicEngine) ColorSchemeMode.MonetDark else ColorSchemeMode.Dark
    }
    val paletteStyle = settings.paletteStyle.toMiuixStyle()
    val colorSpec = settings.colorSpec.toMiuixSpec()

    // Pure stock Miuix controller when Monet & keyColor are both OFF
    val baseController = remember(useDynamicEngine, schemeMode, keyColor, paletteStyle, colorSpec, isDark) {
        if (!useDynamicEngine) {
            ThemeController(colorSchemeMode = schemeMode)
        } else {
            ThemeController(
                colorSchemeMode = schemeMode,
                keyColor = keyColor,
                colorSpec = colorSpec,
                paletteStyle = paletteStyle,
                isDark = isDark,
            )
        }
    }
    val baseColors = baseController.currentColors()
    val cardAlpha = settings.cardAlphaPercent.coerceIn(20, 100) / 100f
    val needsOverride = hasBackground || (isDark && settings.pureBlack) || customTextColor != null

    val resolvedColors = remember(baseColors, isDark, settings.pureBlack, hasBackground, cardAlpha, customTextColor) {
        val surfaced = when {
            isDark && settings.pureBlack && hasBackground -> baseColors.copy(
                // Keep `background` SOLID OPAQUE because Miuix DialogDefaults.backgroundColor() reads `Colors.background`!
                background = Color(0xFF141418),
                surface = Color.Black.copy(alpha = 0f),
                surfaceContainer = Color(0xFF0A0A0D).copy(alpha = cardAlpha),
                surfaceContainerHigh = Color(0xFF141418).copy(alpha = (cardAlpha + 0.08f).coerceAtMost(0.96f)),
                surfaceContainerHighest = Color(0xFF1D1D22).copy(alpha = (cardAlpha + 0.14f).coerceAtMost(0.98f)),
                surfaceVariant = Color(0xFF121216).copy(alpha = maxOf(cardAlpha, 0.90f)),
                secondaryContainer = baseColors.secondaryContainer.copy(alpha = (cardAlpha + 0.06f).coerceAtMost(0.96f)),
                windowDimming = Color.Black.copy(alpha = 0.62f),
                disabledOnSurface = baseColors.onSurface.copy(alpha = 0.78f),
                disabledOnSecondary = baseColors.onSecondary.copy(alpha = 0.78f),
            )

            isDark && settings.pureBlack -> baseColors.copy(
                background = Color(0xFF141418),
                surface = Color.Black,
                surfaceContainer = Color(0xFF0F0F12),
                surfaceContainerHigh = Color(0xFF17171B),
                surfaceContainerHighest = Color(0xFF202026),
                surfaceVariant = Color(0xFF141418),
            )

            hasBackground -> {
                val glassTintTarget = if (isDark) Color(0xFF0E1015) else Color.White
                val glassBlend = if (isDark) 0.22f else 0.36f
                baseColors.copy(
                    // Keep `background` SOLID OPAQUE so every Miuix OverlayDialog popup stays crisp and never see-through!
                    background = baseColors.background,
                    surface = baseColors.surface.copy(alpha = 0f),
                    surfaceContainer = lerp(baseColors.surfaceContainer, glassTintTarget, glassBlend).copy(alpha = cardAlpha),
                    surfaceContainerHigh = lerp(baseColors.surfaceContainerHigh, glassTintTarget, glassBlend * 0.8f)
                        .copy(alpha = (cardAlpha + 0.08f).coerceAtMost(0.96f)),
                    surfaceContainerHighest = lerp(baseColors.surfaceContainerHighest, glassTintTarget, glassBlend * 0.6f)
                        .copy(alpha = (cardAlpha + 0.14f).coerceAtMost(0.98f)),
                    surfaceVariant = lerp(baseColors.surfaceVariant, glassTintTarget, glassBlend * 0.7f)
                        .copy(alpha = maxOf(cardAlpha, 0.88f)),
                    secondaryContainer = baseColors.secondaryContainer.copy(alpha = (cardAlpha + 0.06f).coerceAtMost(0.96f)),
                    windowDimming = Color.Black.copy(alpha = 0.58f),
                    disabledOnSurface = baseColors.onSurface.copy(alpha = 0.78f),
                    disabledOnSecondary = baseColors.onSecondary.copy(alpha = 0.78f),
                )
            }

            else -> baseColors
        }

        if (customTextColor == null) {
            surfaced
        } else {
            val textIsDark = customTextColor.luminance() < 0.45f
            val safePopupBg = when {
                hasBackground && textIsDark && isDark -> Color(0xFFF3F5F9)
                hasBackground && !textIsDark && !isDark -> Color(0xFF141418)
                else -> surfaced.background
            }
            surfaced.copy(
                background = safePopupBg,
                onBackground = customTextColor,
                onBackgroundVariant = customTextColor.copy(alpha = 0.80f),
                onSurface = customTextColor,
                onSurfaceSecondary = customTextColor.copy(alpha = 0.82f),
                onSurfaceVariantSummary = customTextColor.copy(alpha = 0.78f),
                onSurfaceVariantActions = customTextColor.copy(alpha = 0.86f),
                onSurfaceContainer = customTextColor,
                onSurfaceContainerVariant = customTextColor.copy(alpha = 0.78f),
                onSurfaceContainerHigh = customTextColor,
                onSurfaceContainerHighest = customTextColor,
                disabledOnSurface = customTextColor.copy(alpha = 0.55f),
            )
        }
    }

    // Passing a fresh ThemeController guarantees MiuixTheme(controller = ...) ALWAYS observes
    // changes immediately and provides all 6 CompositionLocals (never freezes on stale Colors refs!).
    val effectiveController = remember(needsOverride, baseController, resolvedColors, isDark) {
        if (!needsOverride) {
            baseController
        } else {
            ThemeController(
                colorSchemeMode = if (isDark) ColorSchemeMode.Dark else ColorSchemeMode.Light,
                lightColors = resolvedColors,
                darkColors = resolvedColors,
                isDark = isDark,
            )
        }
    }

    val useNativeAndroidDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        settings.useMonet &&
        keyColor == null &&
        settings.paletteStyle == ThemePaletteStyleOption.TONAL_SPOT &&
        settings.colorSpec == ThemeColorSpecOption.SPEC_2021

    val materialBase = remember(
        useNativeAndroidDynamic,
        context,
        baseColors,
        isDark,
    ) {
        if (useNativeAndroidDynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            if (isDark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        } else {
            buildMaterialColorSchemeFromMiuix(baseColors, isDark)
        }
    }

    val resolvedMaterial = remember(
        materialBase,
        isDark,
        settings.pureBlack,
        hasBackground,
        cardAlpha,
        customTextColor,
    ) {
        applySurfaceModifiersToMaterial(
            base = materialBase,
            isDark = isDark,
            pureBlack = settings.pureBlack,
            hasBackground = hasBackground,
            cardAlpha = cardAlpha,
            customTextColor = customTextColor,
        )
    }

    return remember(effectiveController, resolvedColors, resolvedMaterial, isDark, customTextColor) {
        ResolvedThemeBundle(
            controller = effectiveController,
            colors = resolvedColors,
            materialColorScheme = resolvedMaterial,
            isDark = isDark,
            customTextColor = customTextColor,
        )
    }
}

@Composable
fun rememberResolvedThemeColors(
    settings: AppUiSettings,
    hasBackground: Boolean = settings.hasGlobalBackground,
): Pair<Colors, Boolean> {
    val bundle = rememberResolvedThemeBundle(settings = settings, hasBackground = hasBackground)
    return bundle.colors to bundle.isDark
}

@Composable
fun AppThemeWrapper(
    settings: AppUiSettings,
    syncSystemBars: Boolean = true,
    content: @Composable () -> Unit,
) {
    val hasBackground = settings.hasGlobalBackground
    val bundle = rememberResolvedThemeBundle(
        settings = settings,
        hasBackground = hasBackground,
        applyCustomTextColor = true,
    )
    val cardAlpha = if (hasBackground) {
        settings.cardAlphaPercent.coerceIn(20, 100) / 100f
    } else {
        1f
    }

    if (syncSystemBars) {
        val view = LocalView.current
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            insetsController.isAppearanceLightStatusBars = !bundle.isDark
            insetsController.isAppearanceLightNavigationBars = !bundle.isDark
        }
    }

    CompositionLocalProvider(
        LocalIsDarkTheme provides bundle.isDark,
        LocalHasCustomBackground provides hasBackground,
        LocalCardAlpha provides cardAlpha,
        LocalUiStyle provides settings.uiStyle,
        LocalCustomTextColor provides bundle.customTextColor,
    ) {
        MaterialTheme(colorScheme = bundle.materialColorScheme) {
            MiuixTheme(controller = bundle.controller) {
                content()
            }
        }
    }
}
