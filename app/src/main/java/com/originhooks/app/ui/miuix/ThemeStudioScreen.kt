package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.originhooks.app.model.AppUiSettings
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.DynamicVideoEngine
import com.originhooks.app.model.HomeCardSticker
import com.originhooks.app.model.ThemeColorSpecOption
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.model.ThemePaletteStyleOption
import com.originhooks.app.theme.ThemeMediaStorage
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.home.CompanionMood
import com.originhooks.app.ui.home.HeroCompanionMascot
import com.originhooks.app.ui.theme.HomeCardStickerLayer
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalCustomTextColor
import com.originhooks.app.ui.theme.LocalHasCustomBackground
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.MediaSurfaceLayer
import com.originhooks.app.ui.theme.parseHexToComposeColor
import com.originhooks.app.ui.theme.rememberResolvedThemeBundle
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.OverlayDialog
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private enum class ThemeStudioCategory {
    COLORS,
    BACKGROUND,
    HOME_CARD,
    LAYOUT,
    PACKAGE,
}

private val PRESET_KEY_COLORS = listOf(
    "#3482FF", // Origin Blue
    "#00A86B", // Jade Green
    "#7C4DFF", // Nova Violet
    "#EC4899", // Sakura Pink
    "#EF4444", // Crimson Red
    "#F97316", // Sunset Orange
    "#EAB308", // Amber Gold
    "#06B6D4", // Cyan
    "#6366F1", // Indigo
    "#14B8A6", // Teal
)

private val PRESET_TEXT_COLORS = listOf(
    "#FFFFFF", // Pure White
    "#111827", // Deep Charcoal
    "#F3F4F6", // Soft Light Gray
    "#FEF08A", // Warm Soft Yellow
    "#93C5FD", // Sky Blue
    "#86EFAC", // Mint Green
    "#F9A8D4", // Soft Pink
    "#FDBA74", // Peach
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeStudioScreen(
    settings: AppUiSettings,
    isLsposedActive: Boolean,
    enabledFeatureCount: Int,
    totalFeatureCount: Int,
    onUpdateSettings: (AppUiSettings) -> Unit,
    onPickStaticBg: () -> Unit,
    onPickDynamicBg: () -> Unit,
    onClearGlobalBg: () -> Unit,
    onPickHeroBanner: () -> Unit,
    onPickHeroDynamic: () -> Unit,
    onClearHeroBg: () -> Unit,
    onAddSticker: () -> Unit,
    onDeleteSticker: (String) -> Unit,
    onExportThemePackage: (Boolean) -> Unit,
    onImportThemePackage: () -> Unit,
    onResetTheme: () -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var activeTabIndex by rememberSaveable { mutableIntStateOf(0) }
    val activeTab = ThemeStudioCategory.entries.getOrElse(activeTabIndex) { ThemeStudioCategory.COLORS }
    var showHsvPicker by remember { mutableStateOf(false) }
    var showTextColorHsvPicker by remember { mutableStateOf(false) }
    var showBgCropDialog by remember { mutableStateOf(false) }
    var showHeroCropDialog by remember { mutableStateOf(false) }
    var bgRemoverStickerId by remember { mutableStateOf<String?>(null) }
    var showResetDialog by remember { mutableStateOf(false) }
    var selectedStickerId by remember { mutableStateOf<String?>(null) }
    var includeVideoInExport by rememberSaveable { mutableStateOf(false) }
    var extractedSwatches by remember { mutableStateOf<List<Int>>(emptyList()) }
    var lastObservedBgMedia by remember { mutableStateOf("${settings.bgImagePath}|${settings.dynamicBgPath}") }
    var lastObservedHeroMedia by remember { mutableStateOf("${settings.heroBannerPath}|${settings.heroDynamicPath}") }

    LaunchedEffect(settings.bgImagePath, settings.dynamicBgPath, settings.bgUpdatedAt) {
        val cur = "${settings.bgImagePath}|${settings.dynamicBgPath}"
        if (cur != lastObservedBgMedia) {
            lastObservedBgMedia = cur
            if (activeTab == ThemeStudioCategory.BACKGROUND && settings.hasGlobalBackground) {
                showBgCropDialog = true
            }
        }
    }

    LaunchedEffect(settings.heroBannerPath, settings.heroDynamicPath, settings.bgUpdatedAt) {
        val cur = "${settings.heroBannerPath}|${settings.heroDynamicPath}"
        if (cur != lastObservedHeroMedia) {
            lastObservedHeroMedia = cur
            if (activeTab == ThemeStudioCategory.HOME_CARD && settings.hasHeroBackground) {
                showHeroCropDialog = true
            }
        }
    }

    // Keep selected sticker valid if stickers list changes
    LaunchedEffect(settings.homeStickers) {
        if (selectedStickerId != null && settings.homeStickers.none { it.id == selectedStickerId }) {
            selectedStickerId = settings.homeStickers.lastOrNull()?.id
        } else if (selectedStickerId == null && settings.homeStickers.isNotEmpty() && activeTab == ThemeStudioCategory.HOME_CARD) {
            selectedStickerId = settings.homeStickers.last().id
        }
    }

    // Extract multi-swatch wallpaper palette via AndroidX Palette + Kotlin fallback
    val activeBgSource = settings.dynamicBgPath.ifBlank { settings.bgImagePath }
    LaunchedEffect(activeBgSource, settings.bgUpdatedAt) {
        extractedSwatches = if (activeBgSource.isBlank()) {
            emptyList()
        } else {
            withContext(Dispatchers.IO) {
                ThemeMediaStorage.extractPaletteSwatches(context, activeBgSource)
            }
        }
    }

    // Use opaque clean studio chrome (without overriding studio controls with custom text color)
    // so controls stay 100% readable while the Live Preview shows the real custom text color!
    val studioBundle = rememberResolvedThemeBundle(
        settings = settings,
        hasBackground = false,
        applyCustomTextColor = false,
    )

    BackHandler(
        enabled = !showHsvPicker && !showTextColorHsvPicker && !showBgCropDialog && !showHeroCropDialog && bgRemoverStickerId == null && !showResetDialog,
        onBack = onBack,
    )

    CompositionLocalProvider(
        LocalHasCustomBackground provides false,
        LocalCardAlpha provides 1f,
        LocalCustomTextColor provides null,
    ) {
    MaterialTheme(colorScheme = studioBundle.materialColorScheme) {
        MiuixTheme(controller = studioBundle.controller) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = strings.themeStudioTitle,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = AppIcons.Back,
                                contentDescription = strings.back,
                                tint = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                    },
                    actions = {
                        Text(
                            text = strings.themeStudioResetBtn,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(end = 12.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .clickable { showResetDialog = true }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = innerPadding.calculateTopPadding()),
            ) {
                // 1. Pinned Live Interactive Preview Stage (always visible while dragging sliders or stickers!)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    ThemeStudioLivePreview(
                        settings = settings,
                        isLsposedActive = isLsposedActive,
                        enabledCount = enabledFeatureCount,
                        totalCount = totalFeatureCount,
                        stickersEditable = activeTab == ThemeStudioCategory.HOME_CARD,
                        selectedStickerId = selectedStickerId,
                        onSelectSticker = { selectedStickerId = it },
                        onUpdateSticker = { updated ->
                            onUpdateSettings(
                                settings.copy(
                                    homeStickers = settings.homeStickers.map {
                                        if (it.id == updated.id) updated else it
                                    },
                                ),
                            )
                        },
                    )
                }

                // 2. Pinned Category Pill Switcher
                val tabItems = listOf(
                    ThemeStudioCategory.COLORS to strings.tsTabColors,
                    ThemeStudioCategory.BACKGROUND to strings.tsTabBackground,
                    ThemeStudioCategory.HOME_CARD to strings.tsTabHomeCard,
                    ThemeStudioCategory.LAYOUT to strings.tsTabLayout,
                    ThemeStudioCategory.PACKAGE to strings.tsTabPackage,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    tabItems.forEachIndexed { idx, (_, label) ->
                        val selected = idx == activeTabIndex
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (selected) {
                                        MiuixTheme.colorScheme.primary
                                    } else {
                                        MiuixTheme.colorScheme.surfaceContainer
                                    },
                                )
                                .clickable { activeTabIndex = idx }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(
                                text = label,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) {
                                    MiuixTheme.colorScheme.onPrimary
                                } else {
                                    MiuixTheme.colorScheme.onSurface
                                },
                            )
                        }
                    }
                }

                // 3. Scrollable Active Category Controls
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        top = 6.dp,
                        bottom = innerPadding.calculateBottomPadding() + 28.dp,
                        start = 12.dp,
                        end = 12.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (activeTab) {
                        ThemeStudioCategory.COLORS -> {
                            item(key = "panel_colors") {
                                ColorsPanel(
                                    settings = settings,
                                    extractedSwatches = extractedSwatches,
                                    hasWallpaper = activeBgSource.isNotBlank(),
                                    onUpdateSettings = onUpdateSettings,
                                    onOpenHsvPicker = { showHsvPicker = true },
                                    onOpenTextColorPicker = { showTextColorHsvPicker = true },
                                )
                            }
                        }

                        ThemeStudioCategory.BACKGROUND -> {
                            item(key = "panel_bg") {
                                BackgroundPanel(
                                    settings = settings,
                                    onUpdateSettings = onUpdateSettings,
                                    onPickStaticBg = onPickStaticBg,
                                    onPickDynamicBg = onPickDynamicBg,
                                    onOpenBgCrop = { showBgCropDialog = true },
                                    onClearGlobalBg = onClearGlobalBg,
                                )
                            }
                        }

                        ThemeStudioCategory.HOME_CARD -> {
                            item(key = "panel_home_card") {
                                HomeCardPanel(
                                    settings = settings,
                                    selectedStickerId = selectedStickerId,
                                    onSelectSticker = { selectedStickerId = it },
                                    onUpdateSettings = onUpdateSettings,
                                    onPickHeroBanner = onPickHeroBanner,
                                    onPickHeroDynamic = onPickHeroDynamic,
                                    onOpenHeroCrop = { showHeroCropDialog = true },
                                    onOpenStickerBgRemover = { stickerId -> bgRemoverStickerId = stickerId },
                                    onClearHeroBg = onClearHeroBg,
                                    onAddSticker = onAddSticker,
                                    onDeleteSticker = onDeleteSticker,
                                )
                            }
                        }

                        ThemeStudioCategory.LAYOUT -> {
                            item(key = "panel_layout") {
                                LayoutPanel(
                                    settings = settings,
                                    onUpdateSettings = onUpdateSettings,
                                )
                            }
                        }

                        ThemeStudioCategory.PACKAGE -> {
                            item(key = "panel_package") {
                                PackagePanel(
                                    settings = settings,
                                    includeVideo = includeVideoInExport,
                                    onToggleIncludeVideo = { includeVideoInExport = it },
                                    onExport = { onExportThemePackage(includeVideoInExport) },
                                    onImport = onImportThemePackage,
                                    onRequestReset = { showResetDialog = true },
                                )
                            }
                        }
                    }
                }
            }
        }

        if (showHsvPicker) {
            HsvColorPickerDialog(
                title = strings.tsKeyColorSection,
                initialHex = settings.keyColorHex.ifBlank { "#3482FF" },
                opacityLabel = strings.tsStickerOpacityLabel,
                autoLabel = strings.tsKeyColorAuto,
                cancelLabel = strings.cancel,
                confirmLabel = strings.done,
                onSelectAuto = {
                    showHsvPicker = false
                    onUpdateSettings(settings.copy(keyColorHex = ""))
                },
                onDismiss = { showHsvPicker = false },
                onConfirm = { pickedHex ->
                    showHsvPicker = false
                    // Keep opaque RGB hex for seed color
                    val clean = pickedHex.removePrefix("#")
                    val rgbHex = if (clean.length == 8) "#${clean.substring(2)}" else "#$clean"
                    onUpdateSettings(settings.copy(keyColorHex = rgbHex, useMonet = true))
                },
            )
        }

        if (showTextColorHsvPicker) {
            HsvColorPickerDialog(
                title = strings.tsTextColorSection,
                initialHex = settings.customTextColorHex.ifBlank { "#FFFFFF" },
                opacityLabel = strings.tsStickerOpacityLabel,
                autoLabel = strings.tsKeyColorAuto,
                cancelLabel = strings.cancel,
                confirmLabel = strings.done,
                onSelectAuto = {
                    showTextColorHsvPicker = false
                    onUpdateSettings(settings.copy(customTextColorHex = ""))
                },
                onDismiss = { showTextColorHsvPicker = false },
                onConfirm = { pickedHex ->
                    showTextColorHsvPicker = false
                    val clean = pickedHex.removePrefix("#")
                    val rgbHex = if (clean.length == 8) "#${clean.substring(2)}" else "#$clean"
                    onUpdateSettings(settings.copy(customTextColorHex = rgbHex))
                },
            )
        }

        if (showBgCropDialog && settings.hasGlobalBackground) {
            MediaCropEditorDialog(
                title = strings.tsCropDialogTitleBg,
                isHeroBanner = false,
                imagePath = settings.bgImagePath,
                dynamicPath = settings.dynamicBgPath,
                videoEngine = settings.videoEngine,
                updatedAt = settings.bgUpdatedAt,
                initialFocusX = settings.bgFocusX,
                initialFocusY = settings.bgFocusY,
                initialZoomPercent = settings.bgZoomPercent,
                onDismiss = { showBgCropDialog = false },
                onConfirm = { fx, fy, zoomPct ->
                    showBgCropDialog = false
                    onUpdateSettings(
                        settings.copy(
                            bgFocusX = fx,
                            bgFocusY = fy,
                            bgZoomPercent = zoomPct,
                        ),
                    )
                },
            )
        }

        if (showHeroCropDialog && settings.hasHeroBackground) {
            MediaCropEditorDialog(
                title = strings.tsCropDialogTitleHero,
                isHeroBanner = true,
                imagePath = settings.heroBannerPath,
                dynamicPath = settings.heroDynamicPath,
                videoEngine = settings.videoEngine,
                updatedAt = settings.bgUpdatedAt,
                initialFocusX = settings.heroFocusX,
                initialFocusY = settings.heroFocusY,
                initialZoomPercent = settings.heroZoomPercent,
                onDismiss = { showHeroCropDialog = false },
                onConfirm = { fx, fy, zoomPct ->
                    showHeroCropDialog = false
                    onUpdateSettings(
                        settings.copy(
                            heroFocusX = fx,
                            heroFocusY = fy,
                            heroZoomPercent = zoomPct,
                        ),
                    )
                },
            )
        }

        val targetBgRemoverSticker = bgRemoverStickerId?.let { id ->
            settings.homeStickers.firstOrNull { it.id == id }
        }
        if (targetBgRemoverSticker != null) {
            StickerBgRemoverDialog(
                sticker = targetBgRemoverSticker,
                onDismiss = { bgRemoverStickerId = null },
                onApplyProcessed = { newPngPath, origSourcePath, tol, extraSeeds ->
                    bgRemoverStickerId = null
                    onUpdateSettings(
                        settings.copy(
                            homeStickers = settings.homeStickers.map { st ->
                                if (st.id == targetBgRemoverSticker.id) {
                                    st.copy(
                                        fileName = newPngPath,
                                        originalFileName = origSourcePath,
                                        bgRemoved = true,
                                        bgTolerance = tol,
                                        bgExtraSeeds = extraSeeds,
                                    )
                                } else {
                                    st
                                }
                            },
                            bgUpdatedAt = System.currentTimeMillis(),
                        ),
                    )
                },
                onRestoreOriginal = { origSourcePath ->
                    val oldCutout = targetBgRemoverSticker.fileName
                    bgRemoverStickerId = null
                    onUpdateSettings(
                        settings.copy(
                            homeStickers = settings.homeStickers.map { st ->
                                if (st.id == targetBgRemoverSticker.id) {
                                    st.copy(
                                        fileName = origSourcePath,
                                        bgRemoved = false,
                                    )
                                } else {
                                    st
                                }
                            },
                            bgUpdatedAt = System.currentTimeMillis(),
                        ),
                    )
                    if (oldCutout != origSourcePath) {
                        ThemeMediaStorage.deleteManagedFile(context, oldCutout)
                    }
                },
            )
        }

        if (showResetDialog) {
            OverlayDialog(
                title = strings.themeStudioResetConfirmTitle,
                show = true,
                onDismissRequest = { showResetDialog = false },
            ) {
                Text(
                    text = strings.themeStudioResetConfirmMsg,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = strings.cancel,
                        onClick = { showResetDialog = false },
                        colors = ButtonDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.themeStudioResetBtn,
                        onClick = {
                            showResetDialog = false
                            selectedStickerId = null
                            onResetTheme()
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
        }
    }
    }
}

@Composable
private fun ThemeStudioLivePreview(
    settings: AppUiSettings,
    isLsposedActive: Boolean,
    enabledCount: Int,
    totalCount: Int,
    stickersEditable: Boolean,
    selectedStickerId: String?,
    onSelectSticker: (String?) -> Unit,
    onUpdateSticker: (HomeCardSticker) -> Unit,
) {
    val strings = LocalAppStrings.current
    val previewBundle = rememberResolvedThemeBundle(
        settings = settings,
        hasBackground = settings.hasGlobalBackground,
    )
    val isDark = previewBundle.isDark
    val isMaterial = settings.uiStyle == AppUiStyle.MATERIAL
    val baseBgColor = if (isDark && settings.pureBlack) {
        Color.Black
    } else if (isDark) {
        Color(0xFF0E0F12)
    } else {
        Color(0xFFF3F4F6)
    }

    val isHealthy = isLsposedActive
    val cardAlpha = settings.cardAlphaPercent.coerceIn(20, 100) / 100f
    val rawHeroBg = when {
        isMaterial && isHealthy -> previewBundle.materialColorScheme.primaryContainer
        isMaterial -> previewBundle.materialColorScheme.tertiaryContainer
        isHealthy && isDark -> Color(0xFF172E22)
        isHealthy -> Color(0xFFE3F5EB)
        isDark -> Color(0xFF3E3219)
        else -> Color(0xFFFEF3C7)
    }
    val heroBg = if (!settings.hasHeroBackground && settings.hasGlobalBackground) {
        rawHeroBg.copy(alpha = (cardAlpha + 0.12f).coerceIn(0.48f, 0.90f))
    } else {
        rawHeroBg
    }
    val heroTitleColor = if (settings.hasHeroBackground) {
        Color.White
    } else when {
        isMaterial && isHealthy -> previewBundle.materialColorScheme.onPrimaryContainer
        isMaterial -> previewBundle.materialColorScheme.onTertiaryContainer
        isHealthy && isDark -> Color(0xFFD6F5E3)
        isHealthy -> Color(0xFF12452B)
        isDark -> Color(0xFFF6DFB0)
        else -> Color(0xFF6B4707)
    }
    val heroBodyColor = if (settings.hasHeroBackground) {
        Color.White.copy(alpha = 0.88f)
    } else when {
        isMaterial && isHealthy -> previewBundle.materialColorScheme.onPrimaryContainer.copy(alpha = 0.82f)
        isMaterial -> previewBundle.materialColorScheme.onTertiaryContainer.copy(alpha = 0.82f)
        isHealthy && isDark -> Color(0xFFA7D9BD)
        isHealthy -> Color(0xFF286344)
        isDark -> Color(0xFFD6C29A)
        else -> Color(0xFF8A5D12)
    }

    MaterialTheme(colorScheme = previewBundle.materialColorScheme) {
        MiuixTheme(controller = previewBundle.controller) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(if (isMaterial) 26.dp else 22.dp))
                .background(baseBgColor)
                .border(
                    width = 1.dp,
                    color = MiuixTheme.colorScheme.outline.copy(alpha = 0.28f),
                    shape = RoundedCornerShape(if (isMaterial) 26.dp else 22.dp),
                ),
        ) {
            if (settings.hasGlobalBackground) {
                MediaSurfaceLayer(
                    imagePath = settings.bgImagePath,
                    dynamicPath = settings.dynamicBgPath,
                    blurPercent = settings.bgBlurPercent,
                    scrimPercent = settings.bgScrimPercent,
                    muted = settings.dynamicBgMuted,
                    speedPercent = settings.dynamicBgSpeedPercent,
                    videoEngine = settings.videoEngine,
                    paused = false,
                    updatedAt = settings.bgUpdatedAt,
                    focusX = settings.bgFocusX,
                    focusY = settings.bgFocusY,
                    zoomPercent = settings.bgZoomPercent,
                    modifier = Modifier.matchParentSize(),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Header status strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isMaterial) {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                } else {
                                    MiuixTheme.colorScheme.surfaceContainer
                                },
                            )
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "${strings.tsPreviewBadge} · ${if (isMaterial) strings.uiStyleMaterial else strings.uiStyleMiuix}",
                            style = MiuixTheme.textStyles.footnote2,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isMaterial) MaterialTheme.colorScheme.primary else MiuixTheme.colorScheme.primary,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(
                                    if (isMaterial) {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    } else {
                                        MiuixTheme.colorScheme.surfaceContainer
                                    },
                                )
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = if (!settings.useMonet && settings.keyColorHex.isBlank()) {
                                    strings.tsPureMiuixChip
                                } else {
                                    settings.paletteStyle.displayName()
                                },
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                        }
                        if (settings.hasGlobalBackground) {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(MiuixTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 8.dp, vertical = 4.dp),
                            ) {
                                Text(
                                    text = "${settings.cardAlphaPercent}%",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }

                // Mini Hero Card (interactive sticker stage when HOME_CARD tab is active)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (stickersEditable) 126.dp else 94.dp)
                        .clip(RoundedCornerShape(if (isMaterial) 24.dp else 18.dp))
                        .background(heroBg),
                ) {
                    if (settings.hasHeroBackground) {
                        MediaSurfaceLayer(
                            imagePath = settings.heroBannerPath,
                            dynamicPath = settings.heroDynamicPath,
                            blurPercent = 0,
                            scrimPercent = settings.heroScrimPercent,
                            muted = true,
                            speedPercent = settings.dynamicBgSpeedPercent,
                            videoEngine = settings.videoEngine,
                            paused = false,
                            updatedAt = settings.bgUpdatedAt,
                            focusX = settings.heroFocusX,
                            focusY = settings.heroFocusY,
                            zoomPercent = settings.heroZoomPercent,
                            modifier = Modifier.matchParentSize(),
                        )
                    }

                    val previewPetDp = (68f * (settings.heroMascotSizePct.coerceIn(60, 160) / 100f))
                        .coerceIn(44f, 94f).dp
                    HeroCompanionMascot(
                        style = settings.heroMascotStyle,
                        mood = if (isLsposedActive) CompanionMood.HAPPY else CompanionMood.INACTIVE,
                        isDark = isDark,
                        hasHeroMedia = settings.hasHeroBackground,
                        size = previewPetDp,
                        interactive = false,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 8.dp, bottom = 4.dp),
                    )

                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .padding(start = 16.dp, end = 72.dp, top = 12.dp, bottom = 12.dp),
                    ) {
                        Text(
                            text = settings.customHomeTitle.ifBlank {
                                if (isLsposedActive) strings.homeModuleEnabledTitle else strings.homeModuleDisabledTitle
                            },
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = heroTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (!settings.hideHomeSubtitle) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = String.format(strings.homeFeaturesActiveFmt, enabledCount, totalCount),
                                style = MiuixTheme.textStyles.footnote1,
                                color = heroBodyColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    HomeCardStickerLayer(
                        stickers = settings.homeStickers,
                        editable = stickersEditable,
                        selectedStickerId = selectedStickerId,
                        onSelectSticker = onSelectSticker,
                        onUpdateSticker = onUpdateSticker,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                if (stickersEditable && settings.homeStickers.isNotEmpty()) {
                    Text(
                        text = strings.tsPreviewStickerHint,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }

                // Sample translucent glass Card + Accent button preview
                val previewCardColor = if (isMaterial) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MiuixTheme.colorScheme.surfaceContainer
                }
                val previewAccent = if (isMaterial) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.primary
                }
                val previewOnAccent = if (isMaterial) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MiuixTheme.colorScheme.onPrimary
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(if (isMaterial) 22.dp else 16.dp))
                        .background(previewCardColor),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.tsPreviewCardTitle,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = strings.tsPreviewCardSubtitle,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .background(previewAccent)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text(
                                text = strings.tsPreviewAccentBtn,
                                style = MiuixTheme.textStyles.footnote1,
                                fontWeight = FontWeight.SemiBold,
                                color = previewOnAccent,
                            )
                        }
                    }
                }

                // Mini Bottom Navigation Bar preview (Miuix vs Material 3 Expressive, Standard vs Floating Pill)
                val barIcons = listOf(AppIcons.Home, AppIcons.Extension, AppIcons.CubeBox, AppIcons.Settings)
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(
                        modifier = Modifier
                            .then(
                                if (settings.floatingBottomBar) {
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(previewCardColor)
                                        .border(
                                            1.dp,
                                            MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                                            RoundedCornerShape(999.dp),
                                        )
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                } else {
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(if (isMaterial) 18.dp else 12.dp))
                                        .background(previewCardColor)
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                },
                            ),
                        horizontalArrangement = Arrangement.spacedBy(if (settings.floatingBottomBar) 14.dp else 0.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        barIcons.forEachIndexed { idx, icon ->
                            Box(
                                modifier = if (settings.floatingBottomBar) Modifier else Modifier.weight(1f),
                                contentAlignment = Alignment.Center,
                            ) {
                                val isSel = idx == 0
                                Box(
                                    modifier = Modifier
                                        .then(
                                            if (isMaterial && isSel) {
                                                Modifier
                                                    .clip(RoundedCornerShape(999.dp))
                                                    .background(MaterialTheme.colorScheme.secondaryContainer)
                                                    .padding(horizontal = 10.dp, vertical = 3.dp)
                                            } else {
                                                Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            },
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = null,
                                        tint = if (isSel) {
                                            if (isMaterial) MaterialTheme.colorScheme.onSecondaryContainer else MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorsPanel(
    settings: AppUiSettings,
    extractedSwatches: List<Int>,
    hasWallpaper: Boolean,
    onUpdateSettings: (AppUiSettings) -> Unit,
    onOpenHsvPicker: () -> Unit,
    onOpenTextColorPicker: () -> Unit,
) {
    val strings = LocalAppStrings.current

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Mode + Monet + Pure Black
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = strings.themeModeTitle,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val modes = listOf(
                        ThemeMode.SYSTEM to strings.themeSystem,
                        ThemeMode.LIGHT to strings.themeLight,
                        ThemeMode.DARK to strings.themeDark,
                    )
                    modes.forEach { (mode, label) ->
                        val active = settings.themeMode == mode
                        StudioChoiceChip(
                            label = label,
                            selected = active,
                            onClick = { onUpdateSettings(settings.copy(themeMode = mode)) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = strings.monetTitle,
                summary = strings.monetDesc,
                checked = settings.useMonet,
                onCheckedChange = { checked ->
                    if (checked) {
                        onUpdateSettings(settings.copy(useMonet = true))
                    } else {
                        onUpdateSettings(
                            settings.copy(
                                useMonet = false,
                                keyColorHex = "",
                                extractColorFromBg = false,
                            ),
                        )
                    }
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = strings.tsPureBlackTitle,
                summary = strings.tsPureBlackDesc,
                checked = settings.pureBlack,
                onCheckedChange = { checked ->
                    onUpdateSettings(settings.copy(pureBlack = checked))
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = strings.tsExtractBgColorTitle,
                summary = strings.tsExtractBgColorDesc,
                checked = settings.extractColorFromBg,
                onCheckedChange = { checked ->
                    val autoHex = if (checked && extractedSwatches.isNotEmpty()) {
                        ThemeMediaStorage.argbToHex(extractedSwatches.first())
                    } else {
                        settings.keyColorHex
                    }
                    onUpdateSettings(
                        settings.copy(
                            extractColorFromBg = checked,
                            keyColorHex = autoHex,
                            useMonet = if (checked && autoHex.isNotBlank()) true else settings.useMonet,
                        ),
                    )
                },
            )
        }

        // Key Color Picker & Wallpaper Extracted Swatches
        SmallTitle(text = strings.tsKeyColorSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // 1-tap Pure Miuix chip
                    val isPureMiuix = !settings.useMonet &&
                        settings.keyColorHex.isBlank() &&
                        settings.customTextColorHex.isBlank() &&
                        !settings.pureBlack
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isPureMiuix) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.secondaryContainer
                                },
                            )
                            .clickable {
                                onUpdateSettings(
                                    settings.copy(
                                        useMonet = false,
                                        keyColorHex = "",
                                        customTextColorHex = "",
                                        pureBlack = false,
                                        extractColorFromBg = false,
                                        paletteStyle = ThemePaletteStyleOption.TONAL_SPOT,
                                        colorSpec = ThemeColorSpecOption.SPEC_2021,
                                    ),
                                )
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = strings.tsPureMiuixChip,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isPureMiuix) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                    }

                    // Auto Monet chip
                    val isAutoMonet = settings.useMonet && settings.keyColorHex.isBlank()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isAutoMonet) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.secondaryContainer
                                },
                            )
                            .clickable { onUpdateSettings(settings.copy(keyColorHex = "", useMonet = true)) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = strings.tsKeyColorAuto,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isAutoMonet) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                    }

                    // Curated presets
                    PRESET_KEY_COLORS.forEach { hex ->
                        val color = parseHexToComposeColor(hex) ?: Color(0xFF3482FF)
                        val selected = settings.keyColorHex.equals(hex, ignoreCase = true)
                        ColorSwatchCircle(
                            color = color,
                            selected = selected,
                            onClick = {
                                onUpdateSettings(settings.copy(keyColorHex = hex, useMonet = true))
                            },
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextButton(
                        text = strings.tsKeyColorCustomBtn,
                        onClick = onOpenHsvPicker,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                    if (hasWallpaper && extractedSwatches.isNotEmpty()) {
                        TextButton(
                            text = strings.tsExtractNowBtn,
                            onClick = {
                                val topHex = ThemeMediaStorage.argbToHex(extractedSwatches.first())
                                onUpdateSettings(settings.copy(keyColorHex = topHex, useMonet = true))
                            },
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (extractedSwatches.isNotEmpty()) {
                    HorizontalDivider()
                    Text(
                        text = strings.tsExtractedSwatchesLabel,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        extractedSwatches.forEach { argb ->
                            val hex = ThemeMediaStorage.argbToHex(argb)
                            ColorSwatchCircle(
                                color = Color(argb),
                                selected = settings.keyColorHex.equals(hex, ignoreCase = true),
                                onClick = {
                                    onUpdateSettings(settings.copy(keyColorHex = hex, useMonet = true))
                                },
                            )
                        }
                    }
                }
            }
        }

        // Custom Text Color (readability override over wallpapers)
        SmallTitle(text = strings.tsTextColorSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = strings.tsTextColorDesc,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val isAutoText = settings.customTextColorHex.isBlank()
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (isAutoText) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.secondaryContainer
                                },
                            )
                            .clickable { onUpdateSettings(settings.copy(customTextColorHex = "")) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = strings.tsKeyColorAuto,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isAutoText) {
                                MiuixTheme.colorScheme.onPrimary
                            } else {
                                MiuixTheme.colorScheme.onSurface
                            },
                        )
                    }

                    PRESET_TEXT_COLORS.forEach { hex ->
                        val color = parseHexToComposeColor(hex) ?: Color.White
                        val selected = settings.customTextColorHex.equals(hex, ignoreCase = true)
                        ColorSwatchCircle(
                            color = color,
                            selected = selected,
                            onClick = {
                                onUpdateSettings(settings.copy(customTextColorHex = hex))
                            },
                        )
                    }
                }
                TextButton(
                    text = strings.tsTextColorCustomBtn,
                    onClick = onOpenTextColorPicker,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // 10 Palette Styles + Color Spec 2025/2021
        SmallTitle(text = strings.tsPaletteStyleSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ThemePaletteStyleOption.entries.forEach { style ->
                        StudioChoiceChip(
                            label = style.displayName(),
                            selected = settings.paletteStyle == style,
                            onClick = {
                                onUpdateSettings(
                                    settings.copy(
                                        paletteStyle = style,
                                        useMonet = true,
                                    ),
                                )
                            },
                        )
                    }
                }

                HorizontalDivider()
                Text(
                    text = strings.tsColorSpecSection,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StudioChoiceChip(
                        label = strings.tsColorSpec2025,
                        selected = settings.colorSpec == ThemeColorSpecOption.SPEC_2025,
                        onClick = {
                            onUpdateSettings(settings.copy(colorSpec = ThemeColorSpecOption.SPEC_2025, useMonet = true))
                        },
                        modifier = Modifier.weight(1f),
                    )
                    StudioChoiceChip(
                        label = strings.tsColorSpec2021,
                        selected = settings.colorSpec == ThemeColorSpecOption.SPEC_2021,
                        onClick = {
                            onUpdateSettings(settings.copy(colorSpec = ThemeColorSpecOption.SPEC_2021, useMonet = true))
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun BackgroundPanel(
    settings: AppUiSettings,
    onUpdateSettings: (AppUiSettings) -> Unit,
    onPickStaticBg: () -> Unit,
    onPickDynamicBg: () -> Unit,
    onOpenBgCrop: () -> Unit,
    onClearGlobalBg: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val hasDynamicVideo = settings.dynamicBgPath.isNotBlank() && ThemeMediaStorage.isVideoFile(settings.dynamicBgPath)
    val statusText = when {
        settings.dynamicBgPath.isNotBlank() -> strings.tsBgActiveDynamic
        settings.bgImagePath.isNotBlank() -> strings.tsBgActivePhoto
        else -> strings.tsBgNone
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallTitle(text = strings.tsBgMediaSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = statusText,
                    style = MiuixTheme.textStyles.body2,
                    color = if (settings.hasGlobalBackground) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = strings.tsPickStaticBgBtn,
                        onClick = onPickStaticBg,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.tsPickDynamicBgBtn,
                        onClick = onPickDynamicBg,
                        colors = ButtonDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (settings.hasGlobalBackground) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = strings.tsBgCropBtn,
                            onClick = onOpenBgCrop,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1.3f),
                        )
                        TextButton(
                            text = strings.tsClearBgBtn,
                            onClick = onClearGlobalBg,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            if (hasDynamicVideo) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = strings.tsVideoEngineTitle,
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StudioChoiceChip(
                            label = strings.tsVideoEngineExo,
                            selected = settings.videoEngine == DynamicVideoEngine.AUTO_EXOPLAYER,
                            onClick = {
                                onUpdateSettings(settings.copy(videoEngine = DynamicVideoEngine.AUTO_EXOPLAYER))
                            },
                            modifier = Modifier.weight(1f),
                        )
                        StudioChoiceChip(
                            label = strings.tsVideoEngineNative,
                            selected = settings.videoEngine == DynamicVideoEngine.NATIVE_LOW_POWER,
                            onClick = {
                                onUpdateSettings(settings.copy(videoEngine = DynamicVideoEngine.NATIVE_LOW_POWER))
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                SwitchPreference(
                    title = strings.tsDynamicMuteTitle,
                    summary = strings.tsDynamicMuteDesc,
                    checked = settings.dynamicBgMuted,
                    onCheckedChange = { onUpdateSettings(settings.copy(dynamicBgMuted = it)) },
                )
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                StudioSliderRow(
                    label = strings.tsDynamicSpeedLabel,
                    valueText = String.format("%.2fx", settings.dynamicBgSpeedPercent / 100f),
                    value = settings.dynamicBgSpeedPercent.toFloat(),
                    valueRange = 50f..150f,
                    onValueChange = { raw ->
                        val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(50, 150)
                        if (snapped != settings.dynamicBgSpeedPercent) {
                            onUpdateSettings(settings.copy(dynamicBgSpeedPercent = snapped))
                        }
                    },
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            StudioSliderRow(
                label = strings.tsBgBlurLabel,
                valueText = "${settings.bgBlurPercent}%",
                value = settings.bgBlurPercent.toFloat(),
                valueRange = 0f..100f,
                onValueChange = { raw ->
                    val v = raw.roundToInt().coerceIn(0, 100)
                    if (v != settings.bgBlurPercent) {
                        onUpdateSettings(settings.copy(bgBlurPercent = v))
                    }
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            StudioSliderRow(
                label = strings.tsBgScrimLabel,
                valueText = "${if (settings.bgScrimPercent > 0) "+" else ""}${settings.bgScrimPercent}%",
                value = settings.bgScrimPercent.toFloat(),
                valueRange = -80f..80f,
                onValueChange = { raw ->
                    val v = raw.roundToInt().coerceIn(-80, 80)
                    if (v != settings.bgScrimPercent) {
                        onUpdateSettings(settings.copy(bgScrimPercent = v))
                    }
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            StudioSliderRow(
                label = strings.tsCardAlphaLabel,
                valueText = "${settings.cardAlphaPercent}%",
                value = settings.cardAlphaPercent.toFloat(),
                valueRange = 20f..100f,
                onValueChange = { raw ->
                    val v = raw.roundToInt().coerceIn(20, 100)
                    if (v != settings.cardAlphaPercent) {
                        onUpdateSettings(settings.copy(cardAlphaPercent = v))
                    }
                },
            )
        }
    }
}

@Composable
private fun HomeCardPanel(
    settings: AppUiSettings,
    selectedStickerId: String?,
    onSelectSticker: (String?) -> Unit,
    onUpdateSettings: (AppUiSettings) -> Unit,
    onPickHeroBanner: () -> Unit,
    onPickHeroDynamic: () -> Unit,
    onOpenHeroCrop: () -> Unit,
    onOpenStickerBgRemover: (String) -> Unit,
    onClearHeroBg: () -> Unit,
    onAddSticker: () -> Unit,
    onDeleteSticker: (String) -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val imageLoader = remember(context) { ThemeMediaStorage.imageLoader(context) }
    val selectedSticker = settings.homeStickers.firstOrNull { it.id == selectedStickerId }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SmallTitle(text = strings.tsHeroMediaSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = strings.tsPickHeroBannerBtn,
                        onClick = onPickHeroBanner,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.tsPickHeroDynamicBtn,
                        onClick = onPickHeroDynamic,
                        colors = ButtonDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                }
                if (settings.hasHeroBackground) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        TextButton(
                            text = strings.tsHeroCropBtn,
                            onClick = onOpenHeroCrop,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1.3f),
                        )
                        TextButton(
                            text = strings.tsClearHeroBtn,
                            onClick = onClearHeroBg,
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
            if (settings.hasHeroBackground) {
                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                StudioSliderRow(
                    label = strings.tsHeroScrimLabel,
                    valueText = "${if (settings.heroScrimPercent > 0) "+" else ""}${settings.heroScrimPercent}%",
                    value = settings.heroScrimPercent.toFloat(),
                    valueRange = -80f..80f,
                    onValueChange = { raw ->
                        val v = raw.roundToInt().coerceIn(-80, 80)
                        if (v != settings.heroScrimPercent) {
                            onUpdateSettings(settings.copy(heroScrimPercent = v))
                        }
                    },
                )
            }
        }

        SmallTitle(text = strings.tsHeroTextSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = strings.tsCustomHomeTitleLabel,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f))
                        .border(
                            1.dp,
                            MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                            RoundedCornerShape(12.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (settings.customHomeTitle.isEmpty()) {
                        Text(
                            text = strings.tsCustomHomeTitleHint,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                        )
                    }
                    BasicTextField(
                        value = settings.customHomeTitle,
                        onValueChange = { text ->
                            onUpdateSettings(settings.copy(customHomeTitle = text.take(48)))
                        },
                        singleLine = true,
                        textStyle = MiuixTheme.textStyles.body2.copy(
                            color = MiuixTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = strings.tsHideHomeSubtitleTitle,
                summary = strings.tsHideHomeSubtitleDesc,
                checked = settings.hideHomeSubtitle,
                onCheckedChange = { onUpdateSettings(settings.copy(hideHomeSubtitle = it)) },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = strings.tsHideHomeDecorTitle,
                summary = strings.tsHideHomeDecorDesc,
                checked = settings.hideHomeDecor,
                onCheckedChange = { onUpdateSettings(settings.copy(hideHomeDecor = it)) },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = strings.tsHeroMascotTitle,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = strings.tsHeroMascotDesc,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            StudioSliderRow(
                label = strings.tsHeroMascotSizeTitle,
                valueText = "${settings.heroMascotSizePct}%",
                value = settings.heroMascotSizePct.toFloat(),
                valueRange = 60f..160f,
                onValueChange = { raw ->
                    val v = ((raw / 5f).roundToInt() * 5).coerceIn(60, 160)
                    if (v != settings.heroMascotSizePct) {
                        onUpdateSettings(settings.copy(heroMascotSizePct = v))
                    }
                },
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            StudioSliderRow(
                label = strings.tsHeroMascotFlingTitle,
                valueText = "${settings.heroMascotFlingSensitivityPct}%",
                value = settings.heroMascotFlingSensitivityPct.toFloat(),
                valueRange = 50f..200f,
                onValueChange = { raw ->
                    val v = ((raw / 5f).roundToInt() * 5).coerceIn(50, 200)
                    if (v != settings.heroMascotFlingSensitivityPct) {
                        onUpdateSettings(settings.copy(heroMascotFlingSensitivityPct = v))
                    }
                },
            )
        }

        // Stickers Manager
        SmallTitle(text = strings.tsStickersSection)
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TextButton(
                    text = strings.tsAddStickerBtn,
                    onClick = onAddSticker,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (settings.homeStickers.isEmpty()) {
                    Text(
                        text = strings.tsStickersEmpty,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        settings.homeStickers.forEach { st ->
                            val isSelected = st.id == selectedStickerId
                            val file = remember(st.fileName) {
                                ThemeMediaStorage.resolveMediaFile(context, st.fileName)
                            }
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MiuixTheme.colorScheme.secondaryContainer)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                    )
                                    .clickable { onSelectSticker(st.id) }
                                    .padding(6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (file != null) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context).data(file).build(),
                                        imageLoader = imageLoader,
                                        contentDescription = null,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }

                    if (selectedSticker != null) {
                        HorizontalDivider()
                        fun updateSelected(transform: (HomeCardSticker) -> HomeCardSticker) {
                            onUpdateSettings(
                                settings.copy(
                                    homeStickers = settings.homeStickers.map {
                                        if (it.id == selectedSticker.id) transform(it) else it
                                    },
                                ),
                            )
                        }
                        StudioSliderRow(
                            label = strings.tsCropPosXLabel,
                            valueText = "${(selectedSticker.xPercent * 100f).roundToInt()}%",
                            value = selectedSticker.xPercent,
                            valueRange = 0.05f..0.95f,
                            horizontalPadding = 0.dp,
                            onValueChange = { v ->
                                updateSelected { it.copy(xPercent = v.coerceIn(0.05f, 0.95f)) }
                            },
                        )
                        StudioSliderRow(
                            label = strings.tsCropPosYLabel,
                            valueText = "${(selectedSticker.yPercent * 100f).roundToInt()}%",
                            value = selectedSticker.yPercent,
                            valueRange = 0.05f..0.95f,
                            horizontalPadding = 0.dp,
                            onValueChange = { v ->
                                updateSelected { it.copy(yPercent = v.coerceIn(0.05f, 0.95f)) }
                            },
                        )
                        StudioSliderRow(
                            label = strings.tsStickerSizeLabel,
                            valueText = "${(selectedSticker.scale * 100f).roundToInt()}%",
                            value = selectedSticker.scale,
                            valueRange = 0.3f..2.5f,
                            horizontalPadding = 0.dp,
                            onValueChange = { v ->
                                updateSelected { it.copy(scale = v.coerceIn(0.3f, 2.5f)) }
                            },
                        )
                        StudioSliderRow(
                            label = strings.tsStickerRotationLabel,
                            valueText = "${selectedSticker.rotation.roundToInt()}°",
                            value = selectedSticker.rotation,
                            valueRange = -180f..180f,
                            horizontalPadding = 0.dp,
                            onValueChange = { v ->
                                updateSelected { it.copy(rotation = v.coerceIn(-180f, 180f)) }
                            },
                        )
                        StudioSliderRow(
                            label = strings.tsStickerOpacityLabel,
                            valueText = "${(selectedSticker.alpha * 100f).roundToInt()}%",
                            value = selectedSticker.alpha,
                            valueRange = 0.2f..1.0f,
                            horizontalPadding = 0.dp,
                            onValueChange = { v ->
                                updateSelected { it.copy(alpha = v.coerceIn(0.2f, 1.0f)) }
                            },
                        )
                        TextButton(
                            text = if (selectedSticker.bgRemoved) {
                                "${strings.tsStickerRemoveBgBtn} ✓"
                            } else {
                                strings.tsStickerRemoveBgBtn
                            },
                            onClick = { onOpenStickerBgRemover(selectedSticker.id) },
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            TextButton(
                                text = strings.tsStickerCenterBtn,
                                onClick = {
                                    updateSelected {
                                        it.copy(xPercent = 0.72f, yPercent = 0.50f, rotation = 0f, scale = 1.0f)
                                    }
                                },
                                colors = ButtonDefaults.textButtonColors(),
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                text = strings.tsStickerDeleteBtn,
                                onClick = { onDeleteSticker(selectedSticker.id) },
                                colors = ButtonDefaults.textButtonColors(),
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutPanel(
    settings: AppUiSettings,
    onUpdateSettings: (AppUiSettings) -> Unit,
) {
    val strings = LocalAppStrings.current
    Card(modifier = Modifier.fillMaxWidth()) {
        SwitchPreference(
            title = strings.tsFloatingBarTitle,
            summary = strings.tsFloatingBarDesc,
            checked = settings.floatingBottomBar,
            onCheckedChange = { onUpdateSettings(settings.copy(floatingBottomBar = it)) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = strings.tsShowBadgesTitle,
            summary = strings.tsShowBadgesDesc,
            checked = settings.showNewFixBadges,
            onCheckedChange = { onUpdateSettings(settings.copy(showNewFixBadges = it)) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        SwitchPreference(
            title = strings.tsFeaturesGridTitle,
            summary = strings.tsFeaturesGridDesc,
            checked = settings.featuresGridLayout,
            onCheckedChange = { onUpdateSettings(settings.copy(featuresGridLayout = it)) },
        )
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = strings.uiScaleTitle,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${settings.uiScalePercent}%",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                    if (settings.uiScalePercent != 100) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = strings.uiScaleReset,
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.12f))
                                .clickable { onUpdateSettings(settings.copy(uiScalePercent = 100)) }
                                .padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = strings.uiScaleDesc,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(10.dp))
            Slider(
                value = settings.uiScalePercent.toFloat().coerceIn(75f, 125f),
                onValueChange = { raw ->
                    val snapped = ((raw / 5f).roundToInt() * 5).coerceIn(75, 125)
                    if (snapped != settings.uiScalePercent) {
                        onUpdateSettings(settings.copy(uiScalePercent = snapped))
                    }
                },
                valueRange = 75f..125f,
            )
        }
    }
}

@Composable
private fun PackagePanel(
    settings: AppUiSettings,
    includeVideo: Boolean,
    onToggleIncludeVideo: (Boolean) -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onRequestReset: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val context = LocalContext.current
    val videoBytes = remember(settings.dynamicBgPath, settings.heroDynamicPath, settings.bgUpdatedAt) {
        var sum = 0L
        if (ThemeMediaStorage.isVideoFile(settings.dynamicBgPath)) {
            sum += ThemeMediaStorage.fileSizeBytes(context, settings.dynamicBgPath)
        }
        if (ThemeMediaStorage.isVideoFile(settings.heroDynamicPath)) {
            sum += ThemeMediaStorage.fileSizeBytes(context, settings.heroDynamicPath)
        }
        sum
    }

    SmallTitle(text = strings.tsPackageSection)
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = strings.tsPackageDesc,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (videoBytes > 0L) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
            SwitchPreference(
                title = "${strings.tsIncludeVideoTitle} (${ThemeMediaStorage.formatSizeMb(videoBytes)})",
                summary = strings.tsIncludeVideoDesc,
                checked = includeVideo,
                onCheckedChange = onToggleIncludeVideo,
            )
        }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    text = strings.tsExportThemeBtn,
                    onClick = onExport,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = strings.tsImportThemeBtn,
                    onClick = onImport,
                    colors = ButtonDefaults.textButtonColors(),
                    modifier = Modifier.weight(1f),
                )
            }
            TextButton(
                text = strings.themeStudioResetBtn,
                onClick = onRequestReset,
                colors = ButtonDefaults.textButtonColors(),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ColorSwatchCircle(
    color: Color,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) {
                    MiuixTheme.colorScheme.onSurface
                } else {
                    MiuixTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
                shape = CircleShape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = if (color.luminanceCompat() > 0.55f) Color.Black else Color.White,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

private fun Color.luminanceCompat(): Float =
    (0.2126f * red + 0.7152f * green + 0.0722f * blue)

@Composable
private fun StudioChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) {
                    MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                } else {
                    MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                },
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)
                },
                shape = RoundedCornerShape(12.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun StudioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp = 16.dp,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
        )
    }
}

private fun ThemePaletteStyleOption.displayName(): String = when (this) {
    ThemePaletteStyleOption.TONAL_SPOT -> "TonalSpot"
    ThemePaletteStyleOption.NEUTRAL -> "Neutral"
    ThemePaletteStyleOption.VIBRANT -> "Vibrant"
    ThemePaletteStyleOption.EXPRESSIVE -> "Expressive"
    ThemePaletteStyleOption.RAINBOW -> "Rainbow"
    ThemePaletteStyleOption.FRUIT_SALAD -> "FruitSalad"
    ThemePaletteStyleOption.MONOCHROME -> "Monochrome"
    ThemePaletteStyleOption.FIDELITY -> "Fidelity"
    ThemePaletteStyleOption.CONTENT -> "Content"
    ThemePaletteStyleOption.CMF -> "Cmf"
}
