package com.originhooks.app.ui.adaptive

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BasicAlertDialog
import androidx.compose.material3.Button as MaterialButton
import androidx.compose.material3.ButtonDefaults as MaterialButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider as MaterialHorizontalDivider
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold as MaterialScaffold
import androidx.compose.material3.Slider as MaterialSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch as MaterialSwitch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text as MaterialText
import androidx.compose.material3.TextButton as MaterialFlatTextButton
import androidx.compose.material3.TopAppBar as MaterialTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalCustomTextColor
import com.originhooks.app.ui.theme.LocalHasCustomBackground
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.LocalUiStyle
import com.originhooks.app.ui.theme.originTopBarGradientBrush
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Slider as MiuixSlider
import top.yukonga.miuix.kmp.basic.SmallTitle as MiuixSmallTitle
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextButtonColors
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.overlay.OverlayDialog as MiuixOverlayDialog
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference as MiuixOverlayDropdownPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference as MiuixSwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Drop-in adaptive UI primitives shared across all 33+ OriginHooks sub-screens.
 *
 * - Automatically switches between **Pure Miuix** (`AppUiStyle.MIUIX`) and
 *   **Material 3 Expressive** (`AppUiStyle.MATERIAL`, SukiSU Nova style).
 * - Automatically harmonizes custom wallpaper presentation across BOTH styles:
 *   silky top-bar gradient veil (no harsh solid cut-line), strict viewport clip below
 *   TopAppBar (zero scroll text overlap), frosted glass pill section headers, crisp
 *   0.75dp glass rim borders on cards, and solid opaque popups/dialogs.
 */

@Composable
fun Scaffold(
    modifier: Modifier = Modifier,
    topBar: @Composable () -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable (PaddingValues) -> Unit,
) {
    val uiStyle = LocalUiStyle.current
    val hasBg = LocalHasCustomBackground.current
    val layoutDir = LocalLayoutDirection.current

    val wrappedContent: @Composable (PaddingValues) -> Unit = { innerPadding ->
        if (hasBg) {
            val topPad = innerPadding.calculateTopPadding()
            val stripped = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDir),
                top = 0.dp,
                end = innerPadding.calculateEndPadding(layoutDir),
                bottom = innerPadding.calculateBottomPadding(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = topPad),
            ) {
                content(stripped)
            }
        } else {
            content(innerPadding)
        }
    }

    if (uiStyle == AppUiStyle.MATERIAL) {
        MaterialScaffold(
            modifier = modifier,
            containerColor = if (hasBg) Color.Transparent else MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            topBar = topBar,
            bottomBar = bottomBar,
            content = wrappedContent,
        )
    } else {
        MiuixScaffold(
            modifier = modifier,
            topBar = topBar,
            bottomBar = bottomBar,
            content = wrappedContent,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = MiuixTheme.colorScheme.surface,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: ScrollBehavior? = null,
) {
    val uiStyle = LocalUiStyle.current
    val hasBg = LocalHasCustomBackground.current
    val topBarGradient = if (hasBg) originTopBarGradientBrush() else null

    if (uiStyle == AppUiStyle.MATERIAL) {
        // MiuixScrollBehavior initializes heightOffsetLimit = -Float.MAX_VALUE and expects
        // MiuixTopAppBar to clamp it on layout. When MaterialTopAppBar is shown instead,
        // pin heightOffsetLimit = 0f so nestedScrollConnection passes 100% of scroll through
        // to the LazyColumn without swallowing upward drags.
        SideEffect {
            scrollBehavior?.state?.let { state ->
                if (state.heightOffsetLimit != 0f) state.heightOffsetLimit = 0f
                if (state.heightOffset != 0f) state.heightOffset = 0f
            }
        }
        val barColors = TopAppBarDefaults.topAppBarColors(
            containerColor = if (hasBg) Color.Transparent else MaterialTheme.colorScheme.surface,
            scrolledContainerColor = if (hasBg) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
            navigationIconContentColor = MaterialTheme.colorScheme.onSurface,
            actionIconContentColor = MaterialTheme.colorScheme.onSurface,
        )
        Box(
            modifier = if (topBarGradient != null) {
                Modifier.background(topBarGradient)
            } else {
                Modifier
            },
        ) {
            MaterialTopAppBar(
                title = {
                    MaterialText(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                modifier = modifier,
                navigationIcon = navigationIcon,
                actions = actions,
                colors = barColors,
            )
        }
    } else if (topBarGradient != null) {
        Box(modifier = Modifier.background(topBarGradient)) {
            MiuixTopAppBar(
                title = title,
                modifier = modifier,
                color = Color.Transparent,
                navigationIcon = navigationIcon,
                actions = actions,
                scrollBehavior = scrollBehavior,
            )
        }
    } else {
        MiuixTopAppBar(
            title = title,
            modifier = modifier,
            color = color,
            navigationIcon = navigationIcon,
            actions = actions,
            scrollBehavior = scrollBehavior,
        )
    }
}

@Composable
fun Card(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = CardDefaults.CornerRadius,
    content: @Composable ColumnScope.() -> Unit,
) {
    val uiStyle = LocalUiStyle.current
    val hasBg = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current

    if (uiStyle == AppUiStyle.MATERIAL) {
        val radius = if (cornerRadius == CardDefaults.CornerRadius) 24.dp else cornerRadius
        val glassBorder = if (hasBg) {
            BorderStroke(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.52f))
        } else {
            null
        }
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(radius),
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = glassBorder,
        ) {
            Column(content = content)
        }
    } else {
        MiuixCard(
            modifier = if (hasBg) {
                modifier.border(
                    width = 0.75.dp,
                    color = Color.White.copy(alpha = if (isDark) 0.11f else 0.50f),
                    shape = RoundedCornerShape(cornerRadius),
                )
            } else {
                modifier
            },
            cornerRadius = cornerRadius,
            content = content,
        )
    }
}

@Composable
fun SmallTitle(
    text: String,
    modifier: Modifier = Modifier,
) {
    val uiStyle = LocalUiStyle.current
    val hasBg = LocalHasCustomBackground.current
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    val customText = LocalCustomTextColor.current

    if (hasBg) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(
                alpha = (cardAlpha + 0.12f).coerceIn(0.62f, 0.88f),
            ),
            border = BorderStroke(0.75.dp, Color.White.copy(alpha = if (isDark) 0.12f else 0.52f)),
            modifier = modifier.padding(start = 4.dp, top = 4.dp, bottom = 8.dp),
        ) {
            MaterialText(
                text = text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = customText ?: MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    } else if (uiStyle == AppUiStyle.MATERIAL) {
        MaterialText(
            text = text,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = customText ?: MaterialTheme.colorScheme.primary,
            modifier = modifier.padding(start = 8.dp, top = 6.dp, bottom = 8.dp),
        )
    } else {
        MiuixSmallTitle(
            text = text,
            modifier = modifier,
        )
    }
}

@Composable
fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        MaterialSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            thumbContent = if (checked) {
                {
                    MaterialIcon(
                        imageVector = AppIcons.Check,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize),
                    )
                }
            } else {
                null
            },
        )
    } else {
        MiuixSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

@Composable
fun SwitchPreference(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
    insideMargin: PaddingValues? = null,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        val pad = insideMargin ?: PaddingValues(horizontal = 18.dp, vertical = 14.dp)
        val alpha = if (enabled) 1f else 0.45f
        Row(
            modifier = modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { onCheckedChange(!checked) }
                .padding(pad),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                MaterialText(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    MaterialText(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = checked,
                onCheckedChange = onCheckedChange,
                enabled = enabled,
            )
        }
    } else if (insideMargin != null) {
        MiuixSwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
            insideMargin = insideMargin,
        )
    } else {
        MiuixSwitchPreference(
            title = title,
            summary = summary,
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = modifier,
            enabled = enabled,
        )
    }
}

@Composable
fun TextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: TextButtonColors = ButtonDefaults.textButtonColors(),
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        val isPrimary = colors.color == MiuixTheme.colorScheme.primary
        if (isPrimary) {
            MaterialButton(
                onClick = onClick,
                modifier = modifier.heightIn(min = 44.dp),
                enabled = enabled,
                shape = RoundedCornerShape(16.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                MaterialText(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            FilledTonalButton(
                onClick = onClick,
                modifier = modifier.heightIn(min = 44.dp),
                enabled = enabled,
                shape = RoundedCornerShape(16.dp),
                colors = MaterialButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            ) {
                MaterialText(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    } else {
        MiuixTextButton(
            text = text,
            onClick = onClick,
            modifier = modifier,
            enabled = enabled,
            colors = colors,
        )
    }
}

@Composable
fun Slider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        MaterialSlider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
        )
    } else {
        MiuixSlider(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            enabled = enabled,
            valueRange = valueRange,
            steps = steps,
        )
    }
}

@Composable
fun OverlayDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    summary: String? = null,
    enabled: Boolean = true,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        val strings = LocalAppStrings.current
        var showPicker by remember { mutableStateOf(false) }
        val currentLabel = items.getOrElse(selectedIndex) { items.firstOrNull().orEmpty() }
        val alpha = if (enabled) 1f else 0.45f

        Row(
            modifier = modifier
                .fillMaxWidth()
                .clickable(enabled = enabled) { showPicker = true }
                .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                MaterialText(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = alpha),
                )
                if (!summary.isNullOrBlank()) {
                    Spacer(Modifier.height(2.dp))
                    MaterialText(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            if (currentLabel.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    MaterialText(
                        text = currentLabel,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
            }
            MaterialIcon(
                imageVector = AppIcons.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }

        if (showPicker) {
            AlertDialog(
                onDismissRequest = { showPicker = false },
                containerColor = MaterialTheme.colorScheme.background.copy(alpha = 1f),
                title = {
                    MaterialText(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .selectableGroup(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items.forEachIndexed { idx, label ->
                            val selected = idx == selectedIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = selected,
                                        role = Role.RadioButton,
                                        onClick = {
                                            showPicker = false
                                            onSelectedIndexChange(idx)
                                        },
                                    )
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = null,
                                )
                                Spacer(Modifier.width(10.dp))
                                MaterialText(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    MaterialFlatTextButton(onClick = { showPicker = false }) {
                        MaterialText(strings.cancel)
                    }
                },
            )
        }
    } else {
        MiuixOverlayDropdownPreference(
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier,
            summary = summary,
            enabled = enabled,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverlayDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    summary: String? = null,
    content: @Composable () -> Unit,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        if (!show) return
        BasicAlertDialog(
            onDismissRequest = onDismissRequest,
            modifier = modifier,
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.background.copy(alpha = 1f),
                contentColor = MaterialTheme.colorScheme.onBackground,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                ) {
                    if (!title.isNullOrBlank()) {
                        MaterialText(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Spacer(Modifier.height(if (summary.isNullOrBlank()) 14.dp else 6.dp))
                    }
                    if (!summary.isNullOrBlank()) {
                        MaterialText(
                            text = summary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(14.dp))
                    }
                    content()
                }
            }
        }
    } else {
        MiuixOverlayDialog(
            show = show,
            onDismissRequest = onDismissRequest,
            modifier = modifier,
            title = title,
            summary = summary,
            content = content,
        )
    }
}

@Composable
fun TextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String = "",
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = if (label.isNotBlank()) {
                { MaterialText(label) }
            } else {
                null
            },
            singleLine = singleLine,
            maxLines = maxLines,
            shape = RoundedCornerShape(16.dp),
        )
    } else {
        MiuixTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = modifier,
            label = label,
            singleLine = singleLine,
            maxLines = maxLines,
        )
    }
}

@Composable
fun HorizontalDivider(
    modifier: Modifier = Modifier,
) {
    if (LocalUiStyle.current == AppUiStyle.MATERIAL) {
        MaterialHorizontalDivider(
            modifier = modifier,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f),
        )
    } else {
        MiuixHorizontalDivider(modifier = modifier)
    }
}
