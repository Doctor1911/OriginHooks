package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon as MaterialIcon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text as MaterialText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.OriginHooksActions
import com.originhooks.app.ui.OriginHooksUiState
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.Switch
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.games.OriginMiniGame
import com.originhooks.app.ui.theme.LocalCardAlpha
import com.originhooks.app.ui.theme.LocalIsDarkTheme
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

const val HOME_QUICK_FEATURES_ROUTE = "__home_quick_features__"
const val HOME_MINI_GAMES_ROUTE = "__home_mini_games__"

private data class QuickFeatureEntry(
    val featureId: String,
    val icon: ImageVector,
)

private val QUICK_FEATURE_ENTRIES = listOf(
    QuickFeatureEntry(FeatureRegistry.FEATURE_REFRESH_RATE_LOCK, AppIcons.Refresh),
    QuickFeatureEntry(FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE, AppIcons.Bolt),
    QuickFeatureEntry(FeatureRegistry.FEATURE_EXTINGUISH_SCREEN_OFF, AppIcons.PowerStop),
    QuickFeatureEntry(FeatureRegistry.FEATURE_ROG_REALTIME_HUD, AppIcons.Gamepad),
    QuickFeatureEntry(FeatureRegistry.FEATURE_PERF_BENCHMARK, AppIcons.Activity),
    QuickFeatureEntry(FeatureRegistry.FEATURE_NO_STORAGE_RESTRICT, AppIcons.LockOpen),
    QuickFeatureEntry(FeatureRegistry.FEATURE_LOW_BATTERY_UNLOCK, AppIcons.Flame),
    QuickFeatureEntry(FeatureRegistry.FEATURE_POWER_MENU_PLUS, AppIcons.Shield),
)

/**
 * FinaSU-inspired single 2-column compact tile row for the Home tab:
 * Left = Quick Features hub (includes Refresh Rate Lock + 6 curated quick toggles),
 * Right = Mini-games hub (8 built-in Jetpack Compose games).
 */
@Composable
fun HomeQuickFeaturesGrid(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    isMaterial: Boolean,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current

    val quickIds = remember { QUICK_FEATURE_ENTRIES.map { it.featureId }.toSet() }
    val activeQuickCount = state.features.count { it.feature.id in quickIds && it.isEnabled }
    val miniGamesCountLabel = String.format(strings.miniGamesCountFmt, OriginMiniGame.entries.size)

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        HomeQuickTile(
            icon = AppIcons.Bolt,
            title = strings.homeQuickFeaturesSection,
            subtitle = "$activeQuickCount / ${QUICK_FEATURE_ENTRIES.size}",
            active = activeQuickCount > 0,
            isMaterial = isMaterial,
            hasGlobalBg = state.settings.hasGlobalBackground,
            onClick = { actions.onOpenFeatureSettings(HOME_QUICK_FEATURES_ROUTE) },
            modifier = Modifier.weight(1f),
        )
        HomeQuickTile(
            icon = AppIcons.Gamepad,
            title = strings.miniGamesTitle,
            subtitle = miniGamesCountLabel,
            active = true,
            isMaterial = isMaterial,
            hasGlobalBg = state.settings.hasGlobalBackground,
            onClick = { actions.onOpenFeatureSettings(HOME_MINI_GAMES_ROUTE) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun HomeQuickFeaturesScreen(
    state: OriginHooksUiState,
    actions: OriginHooksActions,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val service = OriginHooksApplication.currentService
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val rrTargetHz = remember(state.features, state.openFeatureSettingsId) {
        HookPreferences.getRefreshRateTargetHz(context, service)
    }
    val bypassTargetPct = remember(state.features, state.openFeatureSettingsId) {
        HookPreferences.getBypassTargetPercent(context, service)
    }
    val featureById = remember(state.features) {
        state.features.associateBy { it.feature.id }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.homeQuickFeaturesSection,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        MiuixIcon(
                            imageVector = AppIcons.Back,
                            contentDescription = strings.back,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.homeQuickItemsSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    QUICK_FEATURE_ENTRIES.forEachIndexed { idx, entry ->
                        val fState = featureById[entry.featureId]
                        if (fState != null) {
                            val title = fState.feature.titleProvider(strings)
                            val subtitle = when {
                                entry.featureId == FeatureRegistry.FEATURE_REFRESH_RATE_LOCK && fState.isEnabled ->
                                    if (rrTargetHz > 0) "$rrTargetHz Hz" else strings.rrModeAutoLabel
                                entry.featureId == FeatureRegistry.FEATURE_AUTO_BYPASS_CHARGE && fState.isEnabled ->
                                    "${strings.ssStateOn} · $bypassTargetPct%"
                                fState.isEnabled -> strings.ssStateOn
                                else -> strings.ssStateOff
                            }
                            if (idx > 0) {
                                HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            }
                            QuickFeatureRow(
                                icon = entry.icon,
                                title = title,
                                subtitle = subtitle,
                                checked = fState.isEnabled,
                                onToggle = { checked -> actions.onToggleFeature(entry.featureId, checked) },
                                onOpenSettings = { actions.onOpenFeatureSettings(entry.featureId) },
                            )
                        }
                    }
                }
            }

            item {
                MiuixText(
                    text = strings.homeQuickScreenHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun QuickFeatureRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val accent = MiuixTheme.colorScheme.primary
    val muted = MiuixTheme.colorScheme.onSurfaceVariantSummary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenSettings)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background((if (checked) accent else muted).copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            MiuixIcon(
                imageVector = icon,
                contentDescription = null,
                tint = if (checked) accent else muted,
                modifier = Modifier.size(20.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            MiuixText(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            MiuixText(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = if (checked) accent else muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        MiuixIcon(
            imageVector = AppIcons.ChevronRight,
            contentDescription = null,
            tint = muted.copy(alpha = 0.65f),
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onToggle,
        )
    }
}

@Composable
private fun HomeQuickTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    active: Boolean,
    isMaterial: Boolean,
    hasGlobalBg: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalIsDarkTheme.current
    val cardAlpha = LocalCardAlpha.current
    val corner = if (isMaterial) 22.dp else 18.dp
    val shape = RoundedCornerShape(corner)

    val baseBg = if (isMaterial) {
        MaterialTheme.colorScheme.surfaceContainerLow
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val containerColor = if (hasGlobalBg) {
        baseBg.copy(alpha = cardAlpha.coerceIn(0.32f, 0.88f))
    } else {
        baseBg
    }

    val accentColor = if (isMaterial) {
        MaterialTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.primary
    }
    val titleColor = if (isMaterial) {
        MaterialTheme.colorScheme.onSurface
    } else {
        MiuixTheme.colorScheme.onSurface
    }
    val mutedColor = if (isMaterial) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val iconTint = if (active) accentColor else mutedColor
    val subColor = if (active) accentColor else mutedColor

    Row(
        modifier = modifier
            .clip(shape)
            .background(containerColor)
            .then(
                if (hasGlobalBg) {
                    Modifier.border(
                        width = 0.85.dp,
                        color = Color.White.copy(alpha = if (isDark) 0.14f else 0.55f),
                        shape = shape,
                    )
                } else {
                    Modifier
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isMaterial) {
            MaterialIcon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        } else {
            MiuixIcon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            if (isMaterial) {
                MaterialText(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                MaterialText(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                MiuixText(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                MiuixText(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = subColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
