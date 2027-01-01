package com.originhooks.app.ui.material

import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.BuildConfig
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.DevTestFilter
import com.originhooks.app.data.DevTestRecord
import com.originhooks.app.data.DevTestStore
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.data.ReleaseInfo
import com.originhooks.app.data.UpdateChecker
import com.originhooks.app.model.AppLanguage
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureBadge
import com.originhooks.app.model.FeatureCategory
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.model.FeatureRuntimeState
import com.originhooks.app.model.FeatureUnavailableReason
import com.originhooks.app.model.ThemeMode
import com.originhooks.app.model.UpdateChannel
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.DevTestItemActionStrip
import com.originhooks.app.ui.DevTestNoteDialog
import com.originhooks.app.ui.DevTestSummaryBar
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksActions
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.filterDevTestItems
import com.originhooks.app.ui.home.COMPANION_ALREADY_FULL_WINDOW_MS
import com.originhooks.app.ui.home.CompanionEventBus
import com.originhooks.app.ui.home.HomeLiveDashboardCard
import com.originhooks.app.ui.home.rememberImpactSnapshot
import com.originhooks.app.ui.home.rememberLiveDeviceTelemetry
import com.originhooks.app.ui.miuix.EXTRA_CATALOG_ITEMS
import com.originhooks.app.ui.miuix.EXTRA_HOOK_KSU_HIDE_JAILBREAK
import com.originhooks.app.ui.miuix.ExtraCatalogItem
import com.originhooks.app.ui.miuix.ExtraKind
import com.originhooks.app.ui.miuix.FeaturePreviewInline
import com.originhooks.app.ui.miuix.HomeQuickFeaturesGrid
import com.originhooks.app.ui.miuix.PendingApplyCard
import com.originhooks.app.ui.miuix.QuickForceStopDialog
import com.originhooks.app.ui.miuix.StrongAuthWarningDialog
import com.originhooks.app.ui.miuix.categoryAccent
import com.originhooks.app.ui.miuix.categoryIcon
import com.originhooks.app.ui.miuix.categoryTitle
import com.originhooks.app.ui.miuix.readOriginSystemProp
import com.originhooks.app.ui.theme.HomeCardStickerLayer
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalCustomTextColor
import com.originhooks.app.ui.theme.LocalHasCustomBackground
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.MediaSurfaceLayer
import com.originhooks.app.ui.theme.originTopBarGradientBrush

private val SegmentedOuterRadius = 24.dp
private val SegmentedInnerRadius = 6.dp

private fun segmentedItemShape(index: Int, count: Int): Shape {
    if (count <= 1) return RoundedCornerShape(SegmentedOuterRadius)
    return when (index) {
        0 -> RoundedCornerShape(
            topStart = SegmentedOuterRadius,
            topEnd = SegmentedOuterRadius,
            bottomStart = SegmentedInnerRadius,
            bottomEnd = SegmentedInnerRadius,
        )
        count - 1 -> RoundedCornerShape(
            topStart = SegmentedInnerRadius,
            topEnd = SegmentedInnerRadius,
            bottomStart = SegmentedOuterRadius,
            bottomEnd = SegmentedOuterRadius,
        )
        else -> RoundedCornerShape(SegmentedInnerRadius)
    }
}

@Composable
private fun NovaTonalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = contentColorFor(containerColor),
    shape: Shape = RoundedCornerShape(24.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val hasBackground = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val glassBorder = if (hasBackground) {
        BorderStroke(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.52f))
    } else {
        null
    }
    val colors = CardDefaults.cardColors(
        containerColor = containerColor,
        contentColor = contentColor,
    )
    if (onClick != null) {
        val interactionSource = remember { MutableInteractionSource() }
        val pressed by interactionSource.collectIsPressedAsState()
        val scale by animateFloatAsState(
            targetValue = if (pressed) 0.97f else 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMediumLow,
            ),
            label = "NovaTonalCardScale",
        )
        val haptic = LocalHapticFeedback.current
        LaunchedEffect(pressed) {
            if (pressed) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
        Card(
            onClick = onClick,
            modifier = modifier.scale(scale),
            shape = shape,
            colors = colors,
            border = glassBorder,
            interactionSource = interactionSource,
        ) { content() }
    } else {
        Card(
            modifier = modifier,
            shape = shape,
            colors = colors,
            border = glassBorder,
        ) { content() }
    }
}

@Composable
private fun NovaSegmentedSurface(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainer,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val shape = segmentedItemShape(index, count)
    val hasBackground = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val glassBorder = if (hasBackground) {
        BorderStroke(0.75.dp, Color.White.copy(alpha = if (isDark) 0.11f else 0.50f))
    } else {
        null
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = glassBorder,
            content = content,
        )
    } else {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = shape,
            color = containerColor,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = glassBorder,
            content = content,
        )
    }
}

@Composable
private fun NovaSectionHeader(
    text: String,
    modifier: Modifier = Modifier,
) {
    val customText = LocalCustomTextColor.current
    val hasBackground = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    if (hasBackground) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(
                alpha = (cardAlpha + 0.12f).coerceIn(0.62f, 0.88f),
            ),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.52f)),
            modifier = modifier.padding(start = 4.dp, top = 6.dp, bottom = 8.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = customText ?: MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = customText ?: MaterialTheme.colorScheme.primary,
            modifier = modifier.padding(start = 8.dp, top = 6.dp, bottom = 6.dp),
        )
    }
}

@Composable
private fun NovaFooterHint(
    text: String,
    modifier: Modifier = Modifier,
) {
    val hasBackground = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    val customText = LocalCustomTextColor.current
    if (hasBackground) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(
                alpha = (cardAlpha + 0.12f).coerceIn(0.62f, 0.88f),
            ),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.52f)),
            modifier = modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = customText ?: MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    } else {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun NovaExpressiveSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        thumbContent = if (checked) {
            {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(SwitchDefaults.IconSize),
                )
            }
        } else {
            null
        },
    )
}

@Composable
private fun NovaSegmentedChoices(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEachIndexed { idx, label ->
            val selected = idx == selectedIndex
            val bg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHighest
                },
                label = "NovaChoiceBg",
            )
            val fg by animateColorAsState(
                targetValue = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                label = "NovaChoiceFg",
            )
            Surface(
                onClick = { onSelect(idx) },
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(14.dp),
                color = bg,
                border = if (selected) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                } else {
                    null
                },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = null,
                            tint = fg,
                            modifier = Modifier.size(15.dp),
                        )
                        Spacer(Modifier.width(5.dp))
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaterialMainShell(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    homeListState: LazyListState,
    featuresListState: LazyListState,
    featuresGridState: LazyGridState,
    categoryListStates: MutableMap<FeatureCategory, LazyListState>,
    collapsedCategories: Set<FeatureCategory>,
    onToggleCategoryCollapse: (FeatureCategory) -> Unit,
    activeCategory: FeatureCategory?,
    onSelectCategory: (FeatureCategory) -> Unit,
    onExitCategory: () -> Unit,
    extrasListState: LazyListState,
    settingsListState: LazyListState,
    onOpenExtraItem: (String) -> Unit,
    onOpenDiagnostics: () -> Unit,
    onOpenThemeStudio: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val hasBackground = LocalHasCustomBackground.current
    val titles = listOf(strings.tabHome, strings.tabFeatures, strings.tabExtras, strings.tabSettings)
    val icons = listOf(AppIcons.Home, AppIcons.Extension, AppIcons.CubeBox, AppIcons.Settings)
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var showFeatureSearch by remember { mutableStateOf(false) }
    var showQuickForceStop by remember { mutableStateOf(false) }

    LaunchedEffect(state.selectedTab, activeCategory, state.settings.featuresGridLayout) {
        scrollBehavior.state.heightOffset = 0f
    }

    val topBarGradient = originTopBarGradientBrush()
    val topBarColors = TopAppBarDefaults.topAppBarColors(
        containerColor = if (hasBackground) Color.Transparent else MaterialTheme.colorScheme.surface,
        scrolledContainerColor = if (hasBackground) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
        actionIconContentColor = MaterialTheme.colorScheme.onSurface,
    )

    val topTitle = when {
        activeCategory != null -> categoryTitle(strings, activeCategory)
        state.selectedTab == 0 -> strings.appName
        else -> titles[state.selectedTab]
    }

    Scaffold(
        containerColor = if (hasBackground) Color.Transparent else MaterialTheme.colorScheme.background,
        topBar = {
            Box(
                modifier = if (hasBackground) {
                    Modifier.background(topBarGradient)
                } else {
                    Modifier
                },
            ) {
            TopAppBar(
                title = {
                    Text(
                        text = topTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    if (activeCategory != null) {
                        IconButton(onClick = onExitCategory) {
                            Icon(
                                imageVector = AppIcons.Back,
                                contentDescription = strings.back,
                            )
                        }
                    }
                },
                actions = {
                    if (state.selectedTab == 0 || state.selectedTab == 1) {
                        FilledTonalIconButton(
                            onClick = { showQuickForceStop = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Icon(
                                imageVector = AppIcons.PowerStop,
                                contentDescription = strings.qfsCardTitle,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    if (state.selectedTab == 1 && activeCategory == null) {
                        FilledTonalIconButton(
                            onClick = { showFeatureSearch = true },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Icon(
                                imageVector = AppIcons.Search,
                                contentDescription = strings.featureSearchBtnDesc,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                        val isGrid = state.settings.featuresGridLayout
                        FilledTonalIconButton(
                            onClick = {
                                onExitCategory()
                                actions.onUpdateUiSettings(
                                    state.settings.copy(featuresGridLayout = !isGrid),
                                )
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Icon(
                                imageVector = if (isGrid) AppIcons.ViewList else AppIcons.ViewGrid,
                                contentDescription = if (isGrid) {
                                    strings.featuresSwitchToListDesc
                                } else {
                                    strings.featuresSwitchToGridDesc
                                },
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(4.dp))
                    }
                    if (state.selectedTab == 0 || state.selectedTab == 1) {
                        FilledTonalIconButton(
                            onClick = actions.onRefresh,
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = strings.refresh,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                },
                colors = topBarColors,
                scrollBehavior = scrollBehavior,
            )
            }
        },
        bottomBar = {
            NovaMaterialBottomBar(
                titles = titles,
                icons = icons,
                selectedIndex = state.selectedTab,
                floating = state.settings.floatingBottomBar,
                hasBackground = hasBackground,
                onSelect = { index ->
                    if (index == 1 && state.selectedTab == 1) {
                        onExitCategory()
                    }
                    actions.onSelectTab(index)
                },
            )
        },
    ) { innerPadding ->
        val layoutDir = LocalLayoutDirection.current
        val effectivePadding = if (hasBackground) {
            PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDir),
                top = 0.dp,
                end = innerPadding.calculateEndPadding(layoutDir),
                bottom = innerPadding.calculateBottomPadding(),
            )
        } else {
            innerPadding
        }
        val baseModifier = Modifier
            .fillMaxSize()
            .then(
                if (hasBackground) {
                    Modifier.padding(top = innerPadding.calculateTopPadding())
                } else {
                    Modifier
                },
            )
        val listModifier = if (activeCategory == null) {
            baseModifier.nestedScroll(scrollBehavior.nestedScrollConnection)
        } else {
            baseModifier
        }

        when (state.selectedTab) {
            0 -> MaterialHomeTab(
                state = state,
                actions = actions,
                listState = homeListState,
                contentPadding = effectivePadding,
                modifier = listModifier,
            )
            1 -> MaterialFeaturesTab(
                state = state,
                actions = actions,
                listState = featuresListState,
                gridState = featuresGridState,
                categoryListStates = categoryListStates,
                collapsedCategories = collapsedCategories,
                onToggleCategoryCollapse = onToggleCategoryCollapse,
                selectedCategory = activeCategory,
                onSelectCategory = onSelectCategory,
                onBackToCategories = onExitCategory,
                contentPadding = effectivePadding,
                modifier = listModifier,
            )
            2 -> MaterialExtrasTab(
                listState = extrasListState,
                contentPadding = effectivePadding,
                onOpenItem = onOpenExtraItem,
                modifier = listModifier,
            )
            else -> MaterialSettingsTab(
                state = state,
                actions = actions,
                listState = settingsListState,
                contentPadding = effectivePadding,
                onOpenDiagnostics = onOpenDiagnostics,
                onOpenThemeStudio = onOpenThemeStudio,
                modifier = listModifier,
            )
        }
    }
    if (showFeatureSearch) {
        MaterialFeatureSearchDialog(
            features = state.features,
            onOpenSettings = { id ->
                showFeatureSearch = false
                actions.onOpenFeatureSettings(id)
            },
            onToggleFeature = actions.onToggleFeature,
            onDismiss = { showFeatureSearch = false },
        )
    }
    if (showQuickForceStop) {
        QuickForceStopDialog(
            state = state,
            onForceStop = actions.onForceStopPackages,
            onDismiss = { showQuickForceStop = false },
        )
    }
}

@Composable
private fun NovaMaterialBottomBar(
    titles: List<String>,
    icons: List<ImageVector>,
    selectedIndex: Int,
    floating: Boolean,
    hasBackground: Boolean,
    onSelect: (Int) -> Unit,
) {
    val cardAlpha = LocalCardAlpha.current
    val isDark = LocalIsDarkTheme.current
    if (floating) {
        // SukiSU Nova-style floating Material 3 Expressive capsule bar with animated expanding active pill
        val pillSurfaceAlpha = (cardAlpha + 0.18f).coerceIn(0.72f, 0.90f)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                shape = CircleShape,
                color = if (hasBackground) {
                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = pillSurfaceAlpha)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                tonalElevation = if (hasBackground) 0.dp else 6.dp,
                shadowElevation = if (hasBackground) 4.dp else 8.dp,
                border = BorderStroke(
                    width = 0.85.dp,
                    color = if (hasBackground) {
                        Color.White.copy(alpha = if (isDark) 0.15f else 0.60f)
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    },
                ),
            ) {
                Row(
                    modifier = Modifier
                        .selectableGroup()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    titles.forEachIndexed { idx, label ->
                        val selected = idx == selectedIndex
                        val pillBg by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                Color.Transparent
                            },
                            label = "FloatingPillBg",
                        )
                        val contentTint by animateColorAsState(
                            targetValue = if (selected) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            label = "FloatingPillFg",
                        )
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(pillBg)
                                .selectable(
                                    selected = selected,
                                    onClick = { onSelect(idx) },
                                    role = Role.Tab,
                                )
                                .animateContentSize()
                                .padding(horizontal = if (selected) 16.dp else 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                imageVector = icons[idx],
                                contentDescription = label,
                                tint = contentTint,
                                modifier = Modifier.size(22.dp),
                            )
                            AnimatedVisibility(
                                visible = selected,
                                enter = fadeIn() + expandHorizontally(),
                                exit = fadeOut() + shrinkHorizontally(),
                            ) {
                                Row {
                                    Spacer(Modifier.width(7.dp))
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = contentTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
        NavigationBar(
            containerColor = if (hasBackground) {
                MaterialTheme.colorScheme.surfaceContainer.copy(alpha = (cardAlpha + 0.16f).coerceIn(0.74f, 0.90f))
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            tonalElevation = 0.dp,
        ) {
            titles.forEachIndexed { idx, label ->
                NavigationBarItem(
                    selected = idx == selectedIndex,
                    onClick = { onSelect(idx) },
                    icon = {
                        Icon(
                            imageVector = icons[idx],
                            contentDescription = label,
                            modifier = Modifier.size(22.dp),
                        )
                    },
                    label = {
                        Text(
                            text = label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onSurface,
                        indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                        unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                )
            }
        }
    }
}

@Composable
private fun MaterialHomeTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val hookedCount = state.features.count { it.isHookConfirmed }
    val enabledCount = state.features.count { it.isEnabled }
    val totalCount = state.features.size
    val isHealthy = state.isLsposedActive && hookedCount > 0
    val hasHeroMedia = state.settings.hasHeroBackground
    val isBypassEnabled = remember(state.features) {
        state.features.firstOrNull { it.feature.id == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE }?.isEnabled == true
    }
    val liveTelemetry = rememberLiveDeviceTelemetry(isAutoBypassEnabled = isBypassEnabled)
    val impactSnapshot = rememberImpactSnapshot()
    val hasGlobalBg = state.settings.hasGlobalBackground
    val cardAlpha = LocalCardAlpha.current
    val isDark = LocalIsDarkTheme.current

    val rawHeroBg = if (isHealthy) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.tertiaryContainer
    }
    val heroBg = if (!hasHeroMedia && hasGlobalBg) {
        rawHeroBg.copy(alpha = (cardAlpha + 0.12f).coerceIn(0.48f, 0.90f))
    } else {
        rawHeroBg
    }
    val heroTitleColor = if (hasHeroMedia) {
        Color.White
    } else if (isHealthy) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val heroBodyColor = if (hasHeroMedia) {
        Color.White.copy(alpha = 0.88f)
    } else {
        heroTitleColor.copy(alpha = 0.82f)
    }
    val heroRingColor = if (hasHeroMedia) {
        Color.White.copy(alpha = 0.55f)
    } else {
        heroTitleColor.copy(alpha = 0.28f)
    }

    val originOsVersion = remember {
        readOriginSystemProp("ro.vivo.os.build.display.id")
            .ifBlank {
                val osName = readOriginSystemProp("ro.vivo.os.name")
                val osVer = readOriginSystemProp("ro.vivo.os.version")
                listOf(osName, osVer).filter { it.isNotBlank() }.joinToString(" ")
            }
            .ifBlank { "OriginOS" }
    }
    val systemBuild = remember {
        readOriginSystemProp("ro.build.display.id").ifBlank { Build.DISPLAY }
    }

    val infoRows = remember(originOsVersion, systemBuild, state.frameworkBanner, strings) {
        listOf(
            Triple(AppIcons.Hash, strings.appVersionLabel, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"),
            Triple(AppIcons.Smartphone, strings.deviceModelLabel, "${Build.MODEL} · ${Build.PRODUCT}"),
            Triple(AppIcons.AndroidRobot, strings.androidVersionLabel, "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"),
            Triple(AppIcons.OriginRing, strings.originOsVersionLabel, originOsVersion),
            Triple(AppIcons.CpuChip, strings.systemBuildLabel, systemBuild),
            Triple(AppIcons.CubeBox, strings.xposedFrameworkLabel, state.frameworkBanner.ifEmpty { strings.homeFrameworkDisconnected }),
            Triple(AppIcons.Extension, strings.packageNameLabel, BuildConfig.APPLICATION_ID),
        )
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Expressive Hero Status Banner (28dp rounded corners, banner/video/stickers)
        item(key = "m3_home_hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .background(heroBg)
                    .then(
                        if (hasGlobalBg) {
                            Modifier.border(
                                width = 0.85.dp,
                                color = Color.White.copy(alpha = if (isDark) 0.14f else 0.58f),
                                shape = RoundedCornerShape(28.dp),
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                if (hasHeroMedia) {
                    MediaSurfaceLayer(
                        imagePath = state.settings.heroBannerPath,
                        dynamicPath = state.settings.heroDynamicPath,
                        blurPercent = 0,
                        scrimPercent = state.settings.heroScrimPercent,
                        muted = true,
                        speedPercent = state.settings.dynamicBgSpeedPercent,
                        videoEngine = state.settings.videoEngine,
                        updatedAt = state.settings.bgUpdatedAt,
                        focusX = state.settings.heroFocusX,
                        focusY = state.settings.heroFocusY,
                        zoomPercent = state.settings.heroZoomPercent,
                        modifier = Modifier.matchParentSize(),
                    )
                }

                if (!state.settings.hideHomeDecor) {
                    Canvas(
                        modifier = Modifier
                            .size(120.dp)
                            .align(Alignment.BottomEnd)
                            .offset(x = 14.dp, y = 18.dp),
                    ) {
                        val strokeW = 9.dp.toPx()
                        val radius = (size.minDimension - strokeW) / 2f
                        val center = Offset(size.width / 2f, size.height / 2f)
                        drawCircle(
                            color = heroRingColor,
                            radius = radius,
                            center = center,
                            style = Stroke(width = strokeW),
                        )
                        if (isHealthy) {
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(center.x - radius * 0.38f, center.y + radius * 0.02f)
                                lineTo(center.x - radius * 0.08f, center.y + radius * 0.32f)
                                lineTo(center.x + radius * 0.42f, center.y - radius * 0.26f)
                            }
                            drawPath(
                                path = path,
                                color = heroRingColor,
                                style = Stroke(
                                    width = strokeW,
                                    cap = StrokeCap.Round,
                                    join = StrokeJoin.Round,
                                ),
                            )
                        } else {
                            drawLine(
                                color = heroRingColor,
                                start = Offset(center.x, center.y - radius * 0.42f),
                                end = Offset(center.x, center.y + radius * 0.14f),
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round,
                            )
                            drawCircle(
                                color = heroRingColor,
                                radius = strokeW * 0.56f,
                                center = Offset(center.x, center.y + radius * 0.42f),
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 22.dp,
                            end = if (state.settings.hideHomeDecor) 22.dp else 96.dp,
                            top = 22.dp,
                            bottom = 22.dp,
                        ),
                ) {
                    Text(
                        text = state.settings.customHomeTitle.ifBlank {
                            if (state.isLsposedActive) {
                                strings.homeModuleEnabledTitle
                            } else {
                                strings.homeModuleDisabledTitle
                            }
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = heroTitleColor,
                    )
                    if (!state.settings.hideHomeSubtitle) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = String.format(strings.homeFeaturesActiveFmt, enabledCount, totalCount),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = heroBodyColor,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (state.isLsposedActive) {
                                String.format(
                                    strings.homeHooksReadyFmt,
                                    hookedCount,
                                    totalCount,
                                    state.frameworkBanner.ifEmpty { "LSPosed" },
                                )
                            } else {
                                strings.statusLsposedInactiveDesc
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = heroBodyColor.copy(alpha = 0.90f),
                        )
                    }
                }

                HomeCardStickerLayer(
                    stickers = state.settings.homeStickers,
                    editable = false,
                    modifier = Modifier.matchParentSize(),
                )
            }
        }

        // 2. GitHub Update Banner
        val newRelease = state.updateAvailable
        if (newRelease != null) {
            item(key = "m3_home_update") {
                val dlPct = state.updateDownloadProgress
                NovaTonalCard(
                    modifier = Modifier.fillMaxWidth(),
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    onClick = {
                        if (dlPct == null) actions.onDownloadAndInstallUpdate(newRelease)
                    },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.Refresh,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${strings.updateAvailablePrefix} ${newRelease.tagName}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = when {
                                    dlPct != null -> "${strings.updateDownloadingPrefix}... $dlPct%"
                                    state.hasDownloadedUpdateApk -> strings.updateInstallNowBtn
                                    else -> strings.updateBannerTapHint
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                            )
                        }
                        Icon(
                            imageVector = AppIcons.ChevronRight,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }

        // 2b. Quick Features (FinaSU-style single 2-tile row: Refresh Rate + Quick Features)
        item(key = "m3_home_quick_features") {
            HomeQuickFeaturesGrid(
                state = state,
                actions = actions,
                isMaterial = true,
            )
        }

        // 2b-2. Pending feature changes waiting for a restart
        if (state.pendingApplyFeatureIds.isNotEmpty()) {
            item(key = "m3_home_pending_apply") {
                PendingApplyCard(
                    features = state.features,
                    pendingIds = state.pendingApplyFeatureIds,
                    grantedScopes = state.grantedScopes,
                    onForceStopPackages = actions.onApplyPendingPackages,
                    onDismiss = actions.onDismissPendingApply,
                )
            }
        }

        // 2c. Live Power/Thermal Monitor + Hook Impact Summary + Setup Card entry
        item(key = "m3_home_live_dashboard") {
            HomeLiveDashboardCard(
                state = state,
                actions = actions,
                telemetry = liveTelemetry,
                impact = impactSnapshot,
                isMaterial = true,
            )
        }

        // 3. Segmented Device & System Info Stack (24dp outer / 6dp inner)
        item(key = "m3_home_info") {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                infoRows.forEachIndexed { idx, (icon, label, value) ->
                    NovaSegmentedSurface(index = idx, count = infoRows.size) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = value,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4. Quick Guide Segmented Stack
        item(key = "m3_home_guide") {
            val steps = listOf(
                Triple("1", strings.guideStep1Title, strings.guideStep1Desc),
                Triple("2", strings.guideStep2Title, strings.guideStep2Desc),
                Triple("3", strings.guideStep3Title, strings.guideStep3Desc),
            )
            val totalItems = steps.size + 1
            Column {
                NovaSectionHeader(text = strings.quickGuideSection)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    steps.forEachIndexed { idx, (num, title, desc) ->
                        NovaSegmentedSurface(index = idx, count = totalItems) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primaryContainer),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = num,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    NovaSegmentedSurface(index = steps.size, count = totalItems) {
                        val warnAmber = Color(0xFFD97706)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(warnAmber.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = AppIcons.Info,
                                    contentDescription = null,
                                    tint = warnAmber,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = strings.guideCompatTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = strings.guideCompatDesc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialFeaturesTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    gridState: LazyGridState,
    categoryListStates: MutableMap<FeatureCategory, LazyListState>,
    collapsedCategories: Set<FeatureCategory>,
    onToggleCategoryCollapse: (FeatureCategory) -> Unit,
    selectedCategory: FeatureCategory?,
    onSelectCategory: (FeatureCategory) -> Unit,
    onBackToCategories: () -> Unit,
    contentPadding: PaddingValues,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    var infoDialogFeature by remember { mutableStateOf<FeatureRuntimeState?>(null) }
    var pendingStrongAuthEnable by remember { mutableStateOf(false) }
    var devTestRecords by remember { mutableStateOf(DevTestStore.loadAll(context)) }
    var devTestFilter by remember { mutableStateOf(DevTestFilter.ALL) }
    var noteDialogFeature by remember { mutableStateOf<FeatureRuntimeState?>(null) }

    val groupedFeatures = remember(state.features) {
        FeatureCategory.entries.mapNotNull { cat ->
            val items = state.features.filter { it.feature.category == cat }
            if (items.isEmpty()) null else cat to items
        }
    }

    if (!state.settings.featuresGridLayout) {
        // Classic collapsible category stacks in Material 3 Expressive segmented style
        LazyColumn(
            state = listState,
            modifier = modifier,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            groupedFeatures.forEach { (category, items) ->
                val isCollapsed = category in collapsedCategories
                val catEnabledCount = items.count { it.isEnabled }
                val hasUnseen = state.settings.showNewFixBadges && items.any {
                    (it.feature.badge == FeatureBadge.NEW || it.feature.badge == FeatureBadge.FIX) &&
                        it.feature.id !in state.seenBadgeFeatureIds
                }
                val accent = categoryAccent(category)
                item(key = "m3_cat_list_${category.name}") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        val headerShape = if (isCollapsed) {
                            RoundedCornerShape(SegmentedOuterRadius)
                        } else {
                            RoundedCornerShape(
                                topStart = SegmentedOuterRadius,
                                topEnd = SegmentedOuterRadius,
                                bottomStart = SegmentedInnerRadius,
                                bottomEnd = SegmentedInnerRadius,
                            )
                        }
                        Surface(
                            onClick = { onToggleCategoryCollapse(category) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = headerShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = categoryIcon(category),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                Spacer(Modifier.width(12.dp))
                                Text(
                                    text = categoryTitle(strings, category),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f),
                                )
                                if (hasUnseen && isCollapsed) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                    Spacer(Modifier.width(8.dp))
                                }
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = "$catEnabledCount/${items.size}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (isCollapsed) AppIcons.ChevronRight else AppIcons.ChevronDown,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }

                        if (!isCollapsed) {
                            val isDevTestCat = category == FeatureCategory.DEV_TEST
                            val visibleItems = if (isDevTestCat) {
                                filterDevTestItems(items, devTestRecords, devTestFilter)
                            } else {
                                items
                            }
                            if (isDevTestCat) {
                                val summaryShape = if (visibleItems.isEmpty()) {
                                    RoundedCornerShape(
                                        topStart = SegmentedInnerRadius,
                                        topEnd = SegmentedInnerRadius,
                                        bottomStart = SegmentedOuterRadius,
                                        bottomEnd = SegmentedOuterRadius,
                                    )
                                } else {
                                    RoundedCornerShape(SegmentedInnerRadius)
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = summaryShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Column {
                                        DevTestSummaryBar(
                                            allDevItems = items,
                                            records = devTestRecords,
                                            selectedFilter = devTestFilter,
                                            onSelectFilter = { devTestFilter = it },
                                            subTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            accentColor = accent,
                                        )
                                        if (visibleItems.isEmpty()) {
                                            Text(
                                                text = strings.featureNoMatch,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            visibleItems.forEachIndexed { idx, item ->
                                val rowShape = if (idx == visibleItems.lastIndex) {
                                    RoundedCornerShape(
                                        topStart = SegmentedInnerRadius,
                                        topEnd = SegmentedInnerRadius,
                                        bottomStart = SegmentedOuterRadius,
                                        bottomEnd = SegmentedOuterRadius,
                                    )
                                } else {
                                    RoundedCornerShape(SegmentedInnerRadius)
                                }
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = rowShape,
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                ) {
                                    Column {
                                        MaterialSplitFeatureRow(
                                            item = item,
                                            showBadge = item.feature.badge == FeatureBadge.UNSTABLE ||
                                                (state.settings.showNewFixBadges &&
                                                    item.feature.badge != FeatureBadge.NONE &&
                                                    item.feature.id !in state.seenBadgeFeatureIds),
                                            onOpenSettings = {
                                                if (item.feature.hasSettings && item.unavailableReason == null) {
                                                    actions.onOpenFeatureSettings(item.feature.id)
                                                }
                                            },
                                            onOpenInfo = { infoDialogFeature = item },
                                            onToggle = { checked ->
                                                if (checked && item.feature.id == FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT) {
                                                    pendingStrongAuthEnable = true
                                                } else {
                                                    actions.onToggleFeature(item.feature.id, checked)
                                                }
                                            },
                                        )
                                        if (isDevTestCat) {
                                            DevTestItemActionStrip(
                                                record = devTestRecords[item.feature.id] ?: DevTestRecord(),
                                                subTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                onSetStatus = { newStatus ->
                                                    devTestRecords = DevTestStore.updateStatus(
                                                        context,
                                                        devTestRecords,
                                                        item.feature.id,
                                                        newStatus,
                                                        strings,
                                                    )
                                                },
                                                onOpenNote = { noteDialogFeature = item },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item(key = "m3_feature_footer") {
                NovaFooterHint(text = strings.futureExtensibleNote)
            }
        }
    } else if (selectedCategory == null) {
        // 2-Column Material 3 Expressive Tonal Tile Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = modifier,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            groupedFeatures.forEach { (category, items) ->
                val catEnabledCount = items.count { it.isEnabled }
                val hasUnseen = state.settings.showNewFixBadges && items.any {
                    (it.feature.badge == FeatureBadge.NEW || it.feature.badge == FeatureBadge.FIX) &&
                        it.feature.id !in state.seenBadgeFeatureIds
                }
                val accent = categoryAccent(category)
                item(key = "m3_grid_${category.name}") {
                    val fontScale = LocalDensity.current.fontScale.coerceAtLeast(1f)
                    val tileHeight = (182f + (fontScale - 1f) * 68f).dp
                    NovaTonalCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(tileHeight),
                        shape = RoundedCornerShape(26.dp),
                        onClick = { onSelectCategory(category) },
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(14.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(15.dp))
                                        .background(accent.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = categoryIcon(category),
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                                if (hasUnseen) {
                                    Box(
                                        modifier = Modifier
                                            .size(9.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(top = 8.dp, bottom = 8.dp),
                                contentAlignment = Alignment.BottomStart,
                            ) {
                                Text(
                                    text = categoryTitle(strings, category),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 3,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
                            ) {
                                if (items.isNotEmpty() && catEnabledCount > 0) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(catEnabledCount.toFloat() / items.size.toFloat())
                                            .fillMaxHeight()
                                            .clip(CircleShape)
                                            .background(accent),
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "$catEnabledCount/${items.size}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(1f),
                                )
                                Icon(
                                    imageVector = AppIcons.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            item(key = "m3_grid_footer", span = { GridItemSpan(2) }) {
                NovaFooterHint(text = strings.futureExtensibleNote)
            }
        }
    } else {
        // Drill-down category feature list in Material 3 Expressive segmented stack
        val categoryItems = remember(state.features, selectedCategory) {
            state.features.filter { it.feature.category == selectedCategory }
        }
        val detailListState = remember(selectedCategory) {
            categoryListStates.getOrPut(selectedCategory) { LazyListState() }
        }
        BackHandler(
            enabled = infoDialogFeature == null && noteDialogFeature == null && !pendingStrongAuthEnable,
            onBack = onBackToCategories,
        )
        val isDevTestDetail = selectedCategory == FeatureCategory.DEV_TEST
        val detailVisibleItems = if (isDevTestDetail) {
            filterDevTestItems(categoryItems, devTestRecords, devTestFilter)
        } else {
            categoryItems
        }
        LazyColumn(
            state = detailListState,
            modifier = modifier,
            contentPadding = PaddingValues(
                top = contentPadding.calculateTopPadding() + 8.dp,
                bottom = contentPadding.calculateBottomPadding() + 24.dp,
                start = 16.dp,
                end = 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            if (isDevTestDetail) {
                item(key = "m3_dev_test_summary") {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        shape = RoundedCornerShape(SegmentedOuterRadius),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    ) {
                        Column {
                            DevTestSummaryBar(
                                allDevItems = categoryItems,
                                records = devTestRecords,
                                selectedFilter = devTestFilter,
                                onSelectFilter = { devTestFilter = it },
                                subTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                accentColor = categoryAccent(FeatureCategory.DEV_TEST),
                            )
                            if (detailVisibleItems.isEmpty()) {
                                Text(
                                    text = strings.featureNoMatch,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
            detailVisibleItems.forEachIndexed { idx, item ->
                item(key = "m3_cat_item_${item.feature.id}") {
                    NovaSegmentedSurface(index = idx, count = detailVisibleItems.size) {
                        Column {
                            MaterialSplitFeatureRow(
                                item = item,
                                showBadge = item.feature.badge == FeatureBadge.UNSTABLE ||
                                    (state.settings.showNewFixBadges &&
                                        item.feature.badge != FeatureBadge.NONE &&
                                        item.feature.id !in state.seenBadgeFeatureIds),
                                onOpenSettings = {
                                    if (item.feature.hasSettings && item.unavailableReason == null) {
                                        actions.onOpenFeatureSettings(item.feature.id)
                                    }
                                },
                                onOpenInfo = { infoDialogFeature = item },
                                onToggle = { checked ->
                                    if (checked && item.feature.id == FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT) {
                                        pendingStrongAuthEnable = true
                                    } else {
                                        actions.onToggleFeature(item.feature.id, checked)
                                    }
                                },
                            )
                            if (isDevTestDetail) {
                                DevTestItemActionStrip(
                                    record = devTestRecords[item.feature.id] ?: DevTestRecord(),
                                    subTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    onSetStatus = { newStatus ->
                                        devTestRecords = DevTestStore.updateStatus(
                                            context,
                                            devTestRecords,
                                            item.feature.id,
                                            newStatus,
                                            strings,
                                        )
                                    },
                                    onOpenNote = { noteDialogFeature = item },
                                )
                            }
                        }
                    }
                }
            }
            item(key = "m3_detail_footer") {
                Spacer(Modifier.height(10.dp))
                NovaFooterHint(text = strings.futureExtensibleNote)
            }
        }
    }

    val activeInfo = infoDialogFeature
    if (activeInfo != null) {
        val confirmedGreen = Color(0xFF2E9E5B)
        val warnAmber = Color(0xFFD97706)
        val targetLabel = if (activeInfo.feature.id == FeatureRegistry.FEATURE_ISLAND_AOD_MUSIC) {
            "${FeatureRegistry.PKG_VIVO_NIGHTPEARL} + ${FeatureRegistry.PKG_SYSTEMUI} + ${FeatureRegistry.PKG_VIVO_SPS}"
        } else {
            activeInfo.feature.targetPackage
        }
        val hookStatusLine = when {
            activeInfo.isHookConfirmed ->
                "${strings.hookStatusConfirmedPrefix} • $targetLabel"
            !state.isLsposedActive ->
                strings.hookStatusNeedLsposed
            else ->
                "${strings.hookStatusMissingScopePrefix} $targetLabel"
        }
        AlertDialog(
            onDismissRequest = { infoDialogFeature = null },
            shape = RoundedCornerShape(28.dp),
            containerColor = if (LocalCustomTextColor.current != null) {
                MaterialTheme.colorScheme.background.copy(alpha = 1f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
            },
            title = {
                Text(
                    text = activeInfo.feature.titleProvider(strings),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (activeInfo.feature.requiresLsposed && activeInfo.unavailableReason == null) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    (if (activeInfo.isHookConfirmed) confirmedGreen else warnAmber).copy(alpha = 0.14f),
                                )
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(if (activeInfo.isHookConfirmed) confirmedGreen else warnAmber),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = hookStatusLine,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = if (activeInfo.isHookConfirmed) confirmedGreen else warnAmber,
                            )
                        }
                    }
                    Text(
                        text = activeInfo.feature.descriptionProvider(strings),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (activeInfo.unavailableReason != null) {
                        Text(
                            text = when (activeInfo.unavailableReason) {
                                FeatureUnavailableReason.ORIGIN_OS6_PLUS -> strings.featWbOs6Restriction
                                FeatureUnavailableReason.ORIGIN_OS7_NATIVE -> strings.featOs7NativeRestriction
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = warnAmber,
                        )
                    }
                    if (activeInfo.feature.requiresLsposed) {
                        Text(
                            text = activeInfo.feature.lsposedInstructionProvider(strings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    FeaturePreviewInline(
                        featureId = activeInfo.feature.id,
                    )
                }
            },
            confirmButton = {
                Button(onClick = { infoDialogFeature = null }) {
                    Text(strings.done)
                }
            },
        )
    }

    val activeNoteFeature = noteDialogFeature
    if (activeNoteFeature != null) {
        DevTestNoteDialog(
            featureTitle = activeNoteFeature.feature.titleProvider(strings),
            initialNote = devTestRecords[activeNoteFeature.feature.id]?.note.orEmpty(),
            onSave = { noteText ->
                devTestRecords = DevTestStore.updateNote(
                    context,
                    devTestRecords,
                    activeNoteFeature.feature.id,
                    noteText,
                    strings,
                )
                noteDialogFeature = null
            },
            onDismiss = { noteDialogFeature = null },
        )
    }

    StrongAuthWarningDialog(
        show = pendingStrongAuthEnable,
        onDismiss = { pendingStrongAuthEnable = false },
        onConfirm = {
            pendingStrongAuthEnable = false
            actions.onToggleFeature(FeatureRegistry.FEATURE_STRONGAUTH_TIMEOUT, true)
        },
    )
}

@Composable
private fun MaterialSplitFeatureRow(
    item: FeatureRuntimeState,
    showBadge: Boolean,
    onOpenSettings: () -> Unit,
    onOpenInfo: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    val strings = LocalAppStrings.current
    val warnAmber = Color(0xFFD97706)
    val needsAttention = item.feature.requiresLsposed && !item.isHookConfirmed && item.unavailableReason == null

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier
                .weight(1f)
                .then(
                    if (item.feature.hasSettings) {
                        Modifier.clickable(onClick = onOpenSettings)
                    } else {
                        Modifier
                    },
                )
                .padding(start = 16.dp, end = 4.dp, top = 14.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = item.feature.titleProvider(strings),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showBadge) {
                        Spacer(Modifier.width(8.dp))
                        val (badgeLabel, badgeBg, badgeFg) = when (item.feature.badge) {
                            FeatureBadge.UNSTABLE -> Triple(
                                strings.badgeUnstable,
                                Color(0xFFEA580C).copy(alpha = 0.16f),
                                Color(0xFFEA580C),
                            )
                            FeatureBadge.NEW -> Triple(
                                strings.badgeNew,
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                            else -> Triple(strings.badgeFix, Color(0xFFD97706).copy(alpha = 0.16f), Color(0xFFD97706))
                        }
                        Surface(
                            shape = CircleShape,
                            color = badgeBg,
                        ) {
                            Text(
                                text = badgeLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                if (item.unavailableReason != null) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = when (item.unavailableReason) {
                            FeatureUnavailableReason.ORIGIN_OS6_PLUS -> strings.featWbOs6Restriction
                            FeatureUnavailableReason.ORIGIN_OS7_NATIVE -> strings.featOs7NativeRestriction
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = warnAmber,
                    )
                }
            }
        }

        IconButton(onClick = onOpenInfo) {
            Icon(
                imageVector = AppIcons.Info,
                contentDescription = strings.featureInfoBtnDesc,
                tint = if (needsAttention) warnAmber else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }

        Box(
            modifier = Modifier
                .padding(vertical = 14.dp)
                .width(1.dp)
                .fillMaxHeight()
                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        )

        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            NovaExpressiveSwitch(
                checked = item.isEnabled,
                onCheckedChange = { checked ->
                    if (item.isHookConfirmed && item.unavailableReason == null) onToggle(checked)
                },
                enabled = item.isHookConfirmed && item.unavailableReason == null,
            )
        }
    }
}

@Composable
private fun MaterialExtrasTab(
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenItem: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    var ksuHideEnabled by remember {
        mutableStateOf(HookPreferences.isExtraKsuHideJailbreakEnabled(context, service))
    }
    val apkItems = remember { EXTRA_CATALOG_ITEMS.filter { it.kind == ExtraKind.APK } }
    val moduleItems = remember { EXTRA_CATALOG_ITEMS.filter { it.kind == ExtraKind.MODULE } }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "m3_extras_hooks") {
            Column {
                NovaSectionHeader(text = strings.extrasHooksSection)
                NovaSegmentedSurface(
                    index = 0,
                    count = 1,
                    onClick = { onOpenItem(EXTRA_HOOK_KSU_HIDE_JAILBREAK) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0xFF4F46E5).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = AppIcons.Shield,
                                contentDescription = null,
                                tint = Color(0xFF4F46E5),
                                modifier = Modifier.size(24.dp),
                            )
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = strings.extrasKsuHideTitle,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                Surface(
                                    shape = CircleShape,
                                    color = Color(0xFF16A34A).copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        text = strings.badgeNew,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF16A34A),
                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = strings.extrasKsuHideSubtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        NovaExpressiveSwitch(
                            checked = ksuHideEnabled,
                            onCheckedChange = { checked ->
                                ksuHideEnabled = checked
                                HookPreferences.setExtraKsuHideJailbreakEnabled(
                                    context,
                                    OriginHooksApplication.currentService,
                                    checked,
                                )
                            },
                        )
                    }
                }
            }
        }

        if (apkItems.isNotEmpty()) {
            item(key = "m3_extras_apps") {
                Column {
                    NovaSectionHeader(text = strings.extrasAppsSection)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        apkItems.forEachIndexed { idx, item ->
                            MaterialExtraRow(
                                item = item,
                                index = idx,
                                count = apkItems.size,
                                onClick = { onOpenItem(item.id) },
                            )
                        }
                    }
                }
            }
        }

        if (moduleItems.isNotEmpty()) {
            item(key = "m3_extras_modules") {
                Column {
                    NovaSectionHeader(text = strings.extrasModulesSection)
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        moduleItems.forEachIndexed { idx, item ->
                            MaterialExtraRow(
                                item = item,
                                index = idx,
                                count = moduleItems.size,
                                onClick = { onOpenItem(item.id) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MaterialExtraRow(
    item: ExtraCatalogItem,
    index: Int,
    count: Int,
    onClick: () -> Unit,
) {
    val strings = LocalAppStrings.current
    NovaSegmentedSurface(index = index, count = count, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val drawableRes = item.drawableIconRes
            if (drawableRes != null) {
                Image(
                    painter = painterResource(id = drawableRes),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(item.iconTint.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = item.vectorIcon ?: AppIcons.CubeBox,
                        contentDescription = null,
                        tint = item.iconTint,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = item.titleProvider(strings),
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                        Text(
                            text = item.version,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = item.subtitleProvider(strings),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun MaterialSettingsTab(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    listState: LazyListState,
    contentPadding: PaddingValues,
    onOpenDiagnostics: () -> Unit,
    onOpenThemeStudio: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val strings = LocalAppStrings.current
    var showUpdateDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var authorTapCount by remember { mutableIntStateOf(0) }
    var authorLastTapMs by remember { mutableLongStateOf(0L) }
    var secretFeedUnlocked by remember { mutableStateOf(false) }
    var secretFeedCount by remember(context) { mutableIntStateOf(HookPreferences.getCompanionFeedCount(context)) }

    val themeOptions = listOf(strings.themeSystem, strings.themeLight, strings.themeDark)
    val languageEntries = listOf(
        AppLanguage.SYSTEM to strings.languageSystem,
        AppLanguage.VI to "Tiếng Việt",
        AppLanguage.EN to "English",
        AppLanguage.ZH to "简体中文",
        AppLanguage.ZH_TW to "繁體中文",
        AppLanguage.RU to "Русский",
        AppLanguage.UK to "Українська",
        AppLanguage.ID to "Bahasa Indonesia",
        AppLanguage.TH to "ภาษาไทย",
        AppLanguage.ES to "Español",
        AppLanguage.PT to "Português",
        AppLanguage.JA to "日本語",
        AppLanguage.KO to "한국어",
    )
    val currentLanguageName = languageEntries
        .firstOrNull { it.first == state.settings.language }?.second
        ?: strings.languageSystem

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding() + 8.dp,
            bottom = contentPadding.calculateBottomPadding() + 24.dp,
            start = 16.dp,
            end = 16.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 1. Appearance (Theme Studio, UI Style Miuix/Material, Theme Mode, Monet)
        item(key = "m3_set_appearance") {
            Column {
                NovaSectionHeader(text = strings.appearanceSection)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MaterialSettingsEntryRow(
                        index = 0,
                        count = 4,
                        title = strings.themeStudioTitle,
                        summary = strings.themeStudioDesc,
                        valueText = strings.themeStudioOpenBtn,
                        onClick = onOpenThemeStudio,
                    )
                    NovaSegmentedSurface(index = 1, count = 4) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.uiStyleTitle,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = strings.uiStyleDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            NovaSegmentedChoices(
                                options = listOf(strings.uiStyleMiuix, strings.uiStyleMaterial),
                                selectedIndex = if (state.settings.uiStyle == AppUiStyle.MATERIAL) 1 else 0,
                                onSelect = { idx ->
                                    val nextStyle = if (idx == 1) AppUiStyle.MATERIAL else AppUiStyle.MIUIX
                                    actions.onUpdateUiSettings(state.settings.copy(uiStyle = nextStyle))
                                },
                            )
                        }
                    }
                    NovaSegmentedSurface(index = 2, count = 4) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = strings.themeModeTitle,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            NovaSegmentedChoices(
                                options = themeOptions,
                                selectedIndex = when (state.settings.themeMode) {
                                    ThemeMode.SYSTEM -> 0
                                    ThemeMode.LIGHT -> 1
                                    ThemeMode.DARK -> 2
                                },
                                onSelect = { idx ->
                                    val mode = when (idx) {
                                        1 -> ThemeMode.LIGHT
                                        2 -> ThemeMode.DARK
                                        else -> ThemeMode.SYSTEM
                                    }
                                    actions.onChangeThemeMode(mode)
                                },
                            )
                        }
                    }
                    MaterialSettingsSwitchRow(
                        index = 3,
                        count = 4,
                        title = strings.monetTitle,
                        summary = strings.monetDesc,
                        checked = state.settings.useMonet,
                        onCheckedChange = actions.onChangeUseMonet,
                    )
                }
            }
        }

        // 2. Backup & Restore
        item(key = "m3_set_backup") {
            Column {
                NovaSectionHeader(text = strings.backupRestoreSection)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MaterialSettingsEntryRow(
                        index = 0,
                        count = 2,
                        title = strings.backupExportTitle,
                        summary = strings.backupExportDesc,
                        valueText = strings.backupExportBtn,
                        onClick = actions.onRequestBackupExport,
                    )
                    MaterialSettingsEntryRow(
                        index = 1,
                        count = 2,
                        title = strings.backupImportTitle,
                        summary = strings.backupImportDesc,
                        valueText = strings.backupImportBtn,
                        onClick = actions.onRequestBackupImport,
                    )
                }
            }
        }

        // 3. Diagnostics
        item(key = "m3_set_diag") {
            Column {
                NovaSectionHeader(text = strings.diagSectionTitle)
                MaterialSettingsEntryRow(
                    index = 0,
                    count = 1,
                    title = strings.diagEntryTitle,
                    summary = strings.diagEntryDesc,
                    valueText = strings.diagEntryBtn,
                    onClick = onOpenDiagnostics,
                )
            }
        }

        // 4. Language
        item(key = "m3_set_lang") {
            Column {
                NovaSectionHeader(text = strings.languageSection)
                MaterialSettingsEntryRow(
                    index = 0,
                    count = 1,
                    title = strings.languageTitle,
                    summary = currentLanguageName,
                    valueText = null,
                    onClick = { showLanguageDialog = true },
                )
            }
        }

        // 5. Author
        item(key = "m3_set_author") {
            val authorRowCount = if (secretFeedUnlocked) 4 else 3
            Column {
                NovaSectionHeader(text = strings.authorSection)
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MaterialSettingsInfoRow(
                        index = 0,
                        count = authorRowCount,
                        label = strings.authorLabel,
                        value = "Đoctor",
                        onClick = {
                            val now = SystemClock.elapsedRealtime()
                            val nextTaps = if (now - authorLastTapMs <= 2_500L) authorTapCount + 1 else 1
                            authorLastTapMs = now
                            authorTapCount = nextTaps
                            if (!secretFeedUnlocked) {
                                haptic.performHapticFeedback(
                                    if (nextTaps >= 5) HapticFeedbackType.LongPress else HapticFeedbackType.TextHandleMove,
                                )
                                if (nextTaps in 3..4) {
                                    CompanionEventBus.emitSecretKnock(nextTaps)
                                } else if (nextTaps >= 5) {
                                    secretFeedUnlocked = true
                                    CompanionEventBus.emitSecretKnock(5)
                                }
                            }
                        },
                    )
                    if (secretFeedUnlocked) {
                        val feedSummary = if (secretFeedCount > 0) {
                            "${strings.settingsSecretFeedDesc} · ${String.format(strings.settingsSecretFeedCountFmt, secretFeedCount)}"
                        } else {
                            strings.settingsSecretFeedDesc
                        }
                        MaterialSettingsEntryRow(
                            index = 1,
                            count = authorRowCount,
                            title = strings.settingsSecretFeedTitle,
                            summary = feedSummary,
                            valueText = strings.settingsSecretFeedBtn,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val nowWall = System.currentTimeMillis()
                                val prevFed = HookPreferences.getCompanionLastFedMs(context)
                                val alreadyFull = prevFed > 0L && (nowWall - prevFed) < COMPANION_ALREADY_FULL_WINDOW_MS
                                val newCount = HookPreferences.recordCompanionFed(context, nowWall)
                                secretFeedCount = newCount
                                CompanionEventBus.emitFed(feedCount = newCount, alreadyFull = alreadyFull)
                            },
                        )
                    }
                    MaterialSettingsInfoRow(
                        index = if (secretFeedUnlocked) 2 else 1,
                        count = authorRowCount,
                        label = strings.telegramLabel,
                        value = "@The_Doctor_N",
                    )
                    MaterialSettingsEntryRow(
                        index = if (secretFeedUnlocked) 3 else 2,
                        count = authorRowCount,
                        title = strings.githubRepoLabel,
                        summary = UpdateChecker.REPO_URL,
                        valueText = "GitHub",
                        onClick = { actions.onOpenUrl(UpdateChecker.REPO_URL) },
                    )
                }
            }
        }

        // 6. About & Updates
        item(key = "m3_set_about") {
            Column {
                NovaSectionHeader(text = strings.aboutSection)
                val versionDisplay = if (BuildConfig.IS_NIGHTLY_BUILD) {
                    "${BuildConfig.VERSION_NAME}-nightly · ${BuildConfig.GIT_SHA} (${BuildConfig.VERSION_CODE})"
                } else {
                    "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MaterialSettingsInfoRow(
                        index = 0,
                        count = 7,
                        label = strings.versionTitle,
                        value = versionDisplay,
                    )
                    MaterialSettingsSwitchRow(
                        index = 1,
                        count = 7,
                        title = strings.autoUpdateCheckTitle,
                        summary = strings.autoUpdateCheckDesc,
                        checked = state.settings.autoCheckUpdate,
                        onCheckedChange = actions.onChangeAutoCheckUpdate,
                    )
                    NovaSegmentedSurface(index = 2, count = 7) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.updateChannelTitle,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = strings.updateChannelDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            NovaSegmentedChoices(
                                options = listOf(strings.updateChannelStable, strings.updateChannelNightly),
                                selectedIndex = if (state.settings.updateChannel == UpdateChannel.NIGHTLY) 1 else 0,
                                onSelect = { idx ->
                                    val next = if (idx == 1) UpdateChannel.NIGHTLY else UpdateChannel.STABLE
                                    actions.onChangeUpdateChannel(next)
                                },
                            )
                        }
                    }
                    MaterialSettingsSwitchRow(
                        index = 3,
                        count = 7,
                        title = strings.updateGhProxyTitle,
                        summary = strings.updateGhProxyDesc,
                        checked = state.settings.useGhProxy,
                        onCheckedChange = actions.onChangeUseGhProxy,
                    )
                    MaterialSettingsEntryRow(
                        index = 4,
                        count = 7,
                        title = strings.updateCheckTitle,
                        summary = state.updateStatusMessage ?: strings.updateCheckDesc,
                        valueText = when {
                            state.isCheckingUpdate -> strings.updateCheckingShort
                            state.updateAvailable != null -> state.updateAvailable.tagName
                            else -> null
                        },
                        onClick = {
                            if (state.updateAvailable != null) {
                                showUpdateDialog = true
                            } else {
                                actions.onCheckUpdates()
                            }
                        },
                    )
                    MaterialSettingsEntryRow(
                        index = 5,
                        count = 7,
                        title = strings.welcomeReplayTitle,
                        summary = strings.welcomeReplayDesc,
                        valueText = strings.welcomeReplayBtn,
                        onClick = actions.onReplayWelcome,
                    )
                    NovaSegmentedSurface(index = 6, count = 7) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                        ) {
                            Text(
                                text = strings.modularTitle,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = strings.modularDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // 7. Credits
        item(key = "m3_set_credits") {
            Column {
                NovaSectionHeader(text = strings.creditsSection)
                NovaSegmentedSurface(index = 0, count = 1) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.creditsIntro,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = strings.creditsList,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = if (LocalCustomTextColor.current != null) {
                MaterialTheme.colorScheme.background.copy(alpha = 1f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
            },
            title = { Text(strings.languageTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                ) {
                    languageEntries.forEach { (lang, name) ->
                        val selected = lang == state.settings.language
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    showLanguageDialog = false
                                    actions.onChangeLanguage(lang)
                                }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = selected,
                                onClick = {
                                    showLanguageDialog = false
                                    actions.onChangeLanguage(lang)
                                },
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLanguageDialog = false }) {
                    Text(strings.cancel)
                }
            },
        )
    }

    val rel = state.updateAvailable
    if (showUpdateDialog && rel != null) {
        val dlPct = state.updateDownloadProgress
        val isDownloading = dlPct != null
        AlertDialog(
            onDismissRequest = { if (!isDownloading) showUpdateDialog = false },
            shape = RoundedCornerShape(28.dp),
            containerColor = if (LocalCustomTextColor.current != null) {
                MaterialTheme.colorScheme.background.copy(alpha = 1f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
            },
            title = {
                Text(
                    text = "${strings.updateAvailablePrefix} ${rel.tagName}",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = rel.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (rel.notes.isNotBlank()) {
                        Text(
                            text = rel.notes.take(420),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (dlPct != null) {
                        Text(
                            text = "${strings.updateDownloadingPrefix}... $dlPct%",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (dlPct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        if (isDownloading) {
                            showUpdateDialog = false
                            actions.onOpenUrl(rel.apkDownloadUrl ?: rel.htmlUrl)
                        } else {
                            showUpdateDialog = false
                        }
                    },
                ) {
                    Text(if (isDownloading) strings.updateOpenBrowserBtn else strings.cancel)
                }
            },
            confirmButton = {
                Button(
                    enabled = !isDownloading,
                    onClick = { actions.onDownloadAndInstallUpdate(rel) },
                ) {
                    Text(
                        when {
                            dlPct != null -> "$dlPct%"
                            state.hasDownloadedUpdateApk -> strings.updateInstallNowBtn
                            rel.viaProxy -> strings.updateDownloadProxyBtn
                            else -> strings.updateDownloadBtn
                        },
                    )
                }
            },
        )
    }

    val restorePreview = state.pendingRestorePreview
    if (restorePreview != null) {
        val dateText = remember(restorePreview.exportedAtMs) {
            if (restorePreview.exportedAtMs > 0L) {
                java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                    .format(java.util.Date(restorePreview.exportedAtMs))
            } else {
                "—"
            }
        }
        AlertDialog(
            onDismissRequest = actions.onDismissBackupRestore,
            shape = RoundedCornerShape(28.dp),
            containerColor = if (LocalCustomTextColor.current != null) {
                MaterialTheme.colorScheme.background.copy(alpha = 1f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 1f)
            },
            title = { Text(strings.backupConfirmTitle, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = strings.backupConfirmBodyPrefix,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        text = "• OriginHooks v${restorePreview.appVersionName}\n• $dateText\n• Hooks: ${restorePreview.hookCount}  •  UI: ${restorePreview.uiCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = actions.onDismissBackupRestore) {
                    Text(strings.cancel)
                }
            },
            confirmButton = {
                Button(onClick = actions.onConfirmBackupRestore) {
                    Text(strings.backupConfirmBtn)
                }
            },
        )
    }
}

@Composable
private fun MaterialSettingsEntryRow(
    index: Int,
    count: Int,
    title: String,
    summary: String,
    valueText: String?,
    onClick: () -> Unit,
) {
    NovaSegmentedSurface(index = index, count = count, onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (!valueText.isNullOrBlank()) {
                Spacer(Modifier.width(10.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = valueText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun MaterialSettingsSwitchRow(
    index: Int,
    count: Int,
    title: String,
    summary: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    NovaSegmentedSurface(
        index = index,
        count = count,
        onClick = { onCheckedChange(!checked) },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(12.dp))
            NovaExpressiveSwitch(
                checked = checked,
                onCheckedChange = onCheckedChange,
            )
        }
    }
}

@Composable
private fun MaterialSettingsInfoRow(
    index: Int,
    count: Int,
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
) {
    NovaSegmentedSurface(index = index, count = count) {
        val rowMod = if (onClick != null) {
            Modifier
                .fillMaxWidth()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp)
        } else {
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        }
        Row(
            modifier = rowMod,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
