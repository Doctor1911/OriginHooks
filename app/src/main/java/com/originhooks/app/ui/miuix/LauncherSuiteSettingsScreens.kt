package com.originhooks.app.ui.miuix

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val ACTIVE_GREEN = Color(0xFF2E9E5B)
private val WARN_AMBER = Color(0xFFD97706)

private val ACCENT_SWATCHES = listOf(
    0,
    0xFF3B82F6.toInt(),
    0xFF8B5CF6.toInt(),
    0xFFEC4899.toInt(),
    0xFFEF4444.toInt(),
    0xFFF97316.toInt(),
    0xFFEAB308.toInt(),
    0xFF22C55E.toInt(),
    0xFF06B6D4.toInt(),
)

@Composable
private fun LauncherSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    BasicComponent {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = valueText,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = range,
            )
        }
    }
}

@Composable
private fun ColorSwatchRow(
    title: String,
    defaultLabel: String,
    selectedColor: Int,
    onSelect: (Int) -> Unit,
) {
    BasicComponent {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body1,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = if (selectedColor == 0) defaultLabel else String.format("#%06X", selectedColor and 0xFFFFFF),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ACCENT_SWATCHES.forEach { swatch ->
                    val isSelected = selectedColor == swatch
                    val borderColor = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.outline.copy(alpha = 0.35f)
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                if (swatch == 0) MiuixTheme.colorScheme.surfaceVariant else Color(swatch),
                            )
                            .border(if (isSelected) 2.5.dp else 1.dp, borderColor, CircleShape)
                            .clickable { onSelect(swatch) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (isSelected) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = null,
                                tint = if (swatch == 0) MiuixTheme.colorScheme.onSurface else Color.White,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 1. Launcher Icon Size Settings
// =========================================================================
@Composable
fun LauncherIconSizeSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val hasLauncherScope = HookPreferences.getGrantedScopes(service).contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var sizePct by remember { mutableIntStateOf(HookPreferences.getLauncherIconSizePct(context, service)) }
    var labelSizePct by remember { mutableIntStateOf(HookPreferences.getLauncherIconLabelSizePct(context, service)) }
    var searchOffsetDp by remember { mutableIntStateOf(HookPreferences.getLauncherSearchOffsetDp(context, service)) }
    var searchScalePct by remember { mutableIntStateOf(HookPreferences.getLauncherSearchScalePct(context, service)) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLauncherIconSizeTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = strings.back, tint = MiuixTheme.colorScheme.onSurface)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.genieForceStopLauncher,
                    onClick = { onForceStop(listOf(FeatureRegistry.PKG_BBK_LAUNCHER)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLauncherIconSizeTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_BBK_LAUNCHER,
                        value = if (hasLauncherScope) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (hasLauncherScope) ACTIVE_GREEN else WARN_AMBER,
                    )
                }
            }

            item {
                SmallTitle(text = strings.launcherIconSizeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    LauncherSliderRow(
                        title = strings.launcherIconSizeSliderTitle,
                        valueText = "$sizePct%",
                        value = sizePct.toFloat(),
                        range = HookPreferences.LAUNCHER_ICON_SIZE_MIN.toFloat()..HookPreferences.LAUNCHER_ICON_SIZE_MAX.toFloat(),
                        onValueChange = { v ->
                            val snapped = ((v / 5f).roundToInt() * 5)
                                .coerceIn(HookPreferences.LAUNCHER_ICON_SIZE_MIN, HookPreferences.LAUNCHER_ICON_SIZE_MAX)
                            sizePct = snapped
                            HookPreferences.setLauncherIconSizePct(context, service, snapped)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    LauncherSliderRow(
                        title = strings.launcherIconLabelSizeSliderTitle,
                        valueText = "$labelSizePct%",
                        value = labelSizePct.toFloat(),
                        range = HookPreferences.LAUNCHER_ICON_LABEL_SIZE_MIN.toFloat()..HookPreferences.LAUNCHER_ICON_LABEL_SIZE_MAX.toFloat(),
                        onValueChange = { v ->
                            val snapped = ((v / 5f).roundToInt() * 5)
                                .coerceIn(HookPreferences.LAUNCHER_ICON_LABEL_SIZE_MIN, HookPreferences.LAUNCHER_ICON_LABEL_SIZE_MAX)
                            labelSizePct = snapped
                            HookPreferences.setLauncherIconLabelSizePct(context, service, snapped)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.launcherSearchPillSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    LauncherSliderRow(
                        title = strings.launcherSearchOffsetTitle,
                        valueText = if (searchOffsetDp > 0) "+${searchOffsetDp}dp" else "${searchOffsetDp}dp",
                        value = searchOffsetDp.toFloat(),
                        range = HookPreferences.LAUNCHER_SEARCH_OFFSET_MIN.toFloat()..HookPreferences.LAUNCHER_SEARCH_OFFSET_MAX.toFloat(),
                        onValueChange = { v ->
                            val snapped = ((v / 2f).roundToInt() * 2)
                                .coerceIn(HookPreferences.LAUNCHER_SEARCH_OFFSET_MIN, HookPreferences.LAUNCHER_SEARCH_OFFSET_MAX)
                            searchOffsetDp = snapped
                            HookPreferences.setLauncherSearchOffsetDp(context, service, snapped)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    LauncherSliderRow(
                        title = strings.launcherSearchScaleTitle,
                        valueText = "$searchScalePct%",
                        value = searchScalePct.toFloat(),
                        range = HookPreferences.LAUNCHER_SEARCH_SCALE_MIN.toFloat()..HookPreferences.LAUNCHER_SEARCH_SCALE_MAX.toFloat(),
                        onValueChange = { v ->
                            val snapped = ((v / 5f).roundToInt() * 5)
                                .coerceIn(HookPreferences.LAUNCHER_SEARCH_SCALE_MIN, HookPreferences.LAUNCHER_SEARCH_SCALE_MAX)
                            searchScalePct = snapped
                            HookPreferences.setLauncherSearchScalePct(context, service, snapped)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.launcherIconSizeNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 3. Hide Home Pill on Home Screen Settings
// =========================================================================
@Composable
fun LauncherHideHomePillSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scopes = HookPreferences.getGrantedScopes(service)
    val hasLauncher = scopes.contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    val hasUpslide = scopes.contains(FeatureRegistry.PKG_VIVO_UPSLIDE)
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLauncherHidePillTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = strings.back, tint = MiuixTheme.colorScheme.onSurface)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.launcherHidePillRestartBtn,
                    onClick = { onForceStop(listOf(FeatureRegistry.PKG_BBK_LAUNCHER, FeatureRegistry.PKG_VIVO_UPSLIDE)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLauncherHidePillTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_BBK_LAUNCHER,
                        value = if (hasLauncher) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (hasLauncher) ACTIVE_GREEN else WARN_AMBER,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_VIVO_UPSLIDE,
                        value = if (hasUpslide) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (hasUpslide) ACTIVE_GREEN else WARN_AMBER,
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.launcherHidePillNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

// =========================================================================
// 4. Shake Icon Physics Settings
// =========================================================================
@Composable
fun LauncherShakePhysicsSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val hasLauncherScope = HookPreferences.getGrantedScopes(service).contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var sens by remember { mutableIntStateOf(HookPreferences.getLauncherShakeSensitivity(context, service)) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLauncherShakeTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = strings.back, tint = MiuixTheme.colorScheme.onSurface)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.launcherShakeTestBtn,
                    onClick = {
                        HookPreferences.triggerLauncherShakeTest(context, service)
                        runCatching {
                            val home = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(home)
                        }
                    },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLauncherShakeTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_BBK_LAUNCHER,
                        value = if (hasLauncherScope) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (hasLauncherScope) ACTIVE_GREEN else WARN_AMBER,
                    )
                }
            }

            item {
                SmallTitle(text = strings.launcherShakeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    LauncherSliderRow(
                        title = strings.launcherShakeSensTitle,
                        valueText = String.format("%.1fG", sens / 10f),
                        value = sens.toFloat(),
                        range = HookPreferences.LAUNCHER_SHAKE_SENS_MIN.toFloat()..HookPreferences.LAUNCHER_SHAKE_SENS_MAX.toFloat(),
                        onValueChange = { v ->
                            val s = v.roundToInt().coerceIn(HookPreferences.LAUNCHER_SHAKE_SENS_MIN, HookPreferences.LAUNCHER_SHAKE_SENS_MAX)
                            sens = s
                            HookPreferences.setLauncherShakeSensitivity(context, service, s)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = strings.launcherShakeNote,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            TextButton(
                                text = strings.genieForceStopLauncher,
                                onClick = { onForceStop(listOf(FeatureRegistry.PKG_BBK_LAUNCHER)) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }
    }
}

// =========================================================================
// 6. Pixel Home Layout & Search Bar Settings
// =========================================================================
@Composable
fun LauncherPixelHomeSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val hasLauncherScope = HookPreferences.getGrantedScopes(service).contains(FeatureRegistry.PKG_BBK_LAUNCHER)
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var tint by remember { mutableIntStateOf(HookPreferences.getLauncherPixelSearchTint(context, service)) }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLauncherPixelHomeTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(AppIcons.Back, contentDescription = strings.back, tint = MiuixTheme.colorScheme.onSurface)
                    }
                },
                scrollBehavior = scrollBehavior,
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.genieForceStopLauncher,
                    onClick = { onForceStop(listOf(FeatureRegistry.PKG_BBK_LAUNCHER)) },
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = innerPadding.calculateTopPadding() + 12.dp,
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featLauncherPixelHomeTitle,
                        summary = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    SimpleStatusRow(
                        label = FeatureRegistry.PKG_BBK_LAUNCHER,
                        value = if (hasLauncherScope) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (hasLauncherScope) ACTIVE_GREEN else WARN_AMBER,
                    )
                }
            }

            item {
                SmallTitle(text = strings.launcherPixelHomeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    ColorSwatchRow(
                        title = strings.launcherPixelHomeTintTitle,
                        defaultLabel = strings.launcherColorDefault,
                        selectedColor = tint,
                        onSelect = { c ->
                            tint = c
                            HookPreferences.setLauncherPixelSearchTint(context, service, c)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.launcherPixelHomeNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}
