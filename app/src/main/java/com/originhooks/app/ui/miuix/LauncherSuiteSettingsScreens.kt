package com.originhooks.app.ui.miuix

import android.content.Context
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

private data class InstalledIconPack(
    val packageName: String,
    val label: String,
)

private fun queryInstalledIconPacks(context: Context): List<InstalledIconPack> {
    val pm = context.packageManager
    val actions = listOf(
        "org.adw.launcher.THEMES",
        "com.novalauncher.THEME",
        "com.teslacoilsw.launcher.THEME",
        "com.anddoes.launcher.THEME",
        "com.gau.go.launcherex.theme",
        "com.fede.launcher.THEME_ICONPACK",
    )
    val seen = LinkedHashMap<String, InstalledIconPack>()
    for (action in actions) {
        val list = runCatching { pm.queryIntentActivities(Intent(action), 0) }.getOrDefault(emptyList())
        for (ri in list) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (seen.containsKey(pkg)) continue
            val label = runCatching { ri.loadLabel(pm).toString() }.getOrDefault(pkg)
            seen[pkg] = InstalledIconPack(pkg, label)
        }
    }
    return seen.values.sortedBy { it.label.lowercase() }
}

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
// 5. Third-Party Icon Packs & Material You Monet Icons Settings
// =========================================================================
@Composable
fun LauncherIconPackSettingsScreen(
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

    var installedPacks by remember { mutableStateOf<List<InstalledIconPack>>(emptyList()) }
    var selectedPack by remember { mutableStateOf(HookPreferences.getLauncherIconPackPkg(context, service)) }
    var packScale by remember { mutableIntStateOf(HookPreferences.getLauncherIconPackScale(context, service)) }
    var packMono by remember { mutableStateOf(HookPreferences.isLauncherIconPackMono(context, service)) }
    var packInvert by remember { mutableStateOf(HookPreferences.isLauncherIconPackInvert(context, service)) }
    var packRecolor by remember { mutableStateOf(HookPreferences.isLauncherIconPackRecolor(context, service)) }
    var packMask by remember { mutableStateOf(HookPreferences.isLauncherIconPackMask(context, service)) }
    var packTint by remember { mutableIntStateOf(HookPreferences.getLauncherIconPackTint(context, service)) }

    var monetEnabled by remember { mutableStateOf(HookPreferences.isLauncherMonetEnabled(context, service)) }
    var monetScale by remember { mutableIntStateOf(HookPreferences.getLauncherMonetScale(context, service)) }
    var monetInvert by remember { mutableStateOf(HookPreferences.isLauncherMonetInvert(context, service)) }
    var monetColor by remember { mutableIntStateOf(HookPreferences.getLauncherMonetColor(context, service)) }

    LaunchedEffect(Unit) {
        installedPacks = withContext(Dispatchers.IO) { queryInstalledIconPacks(context) }
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featLauncherIconPackTitle,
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
                        title = strings.featLauncherIconPackTitle,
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
                SmallTitle(text = strings.launcherIconPackSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    IconPackSelectRow(
                        title = strings.launcherIconPackNone,
                        subtitle = strings.launcherIconPackNoneDesc,
                        selected = selectedPack.isBlank(),
                        onClick = {
                            selectedPack = ""
                            HookPreferences.setLauncherIconPackPkg(context, service, "")
                        },
                    )
                    if (installedPacks.isEmpty()) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BasicComponent {
                            Text(
                                text = strings.launcherIconPackEmpty,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    } else {
                        installedPacks.forEach { pack ->
                            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                            IconPackSelectRow(
                                title = pack.label,
                                subtitle = pack.packageName,
                                selected = selectedPack == pack.packageName,
                                onClick = {
                                    selectedPack = pack.packageName
                                    HookPreferences.setLauncherIconPackPkg(context, service, pack.packageName)
                                },
                            )
                        }
                    }
                }
            }

            if (selectedPack.isNotBlank()) {
                item {
                    SmallTitle(text = strings.launcherIconPackOptionsSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        LauncherSliderRow(
                            title = strings.launcherIconPackScaleTitle,
                            valueText = "$packScale%",
                            value = packScale.toFloat(),
                            range = HookPreferences.LAUNCHER_ICON_PACK_SCALE_MIN.toFloat()..HookPreferences.LAUNCHER_ICON_PACK_SCALE_MAX.toFloat(),
                            onValueChange = { v ->
                                val s = ((v / 5f).roundToInt() * 5)
                                    .coerceIn(HookPreferences.LAUNCHER_ICON_PACK_SCALE_MIN, HookPreferences.LAUNCHER_ICON_PACK_SCALE_MAX)
                                packScale = s
                                HookPreferences.setLauncherIconPackScale(context, service, s)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.launcherIconPackMaskTitle,
                            summary = strings.launcherIconPackMaskDesc,
                            checked = packMask,
                            onCheckedChange = {
                                packMask = it
                                HookPreferences.setLauncherIconPackMask(context, service, it)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.launcherIconPackMonoTitle,
                            summary = strings.launcherIconPackMonoDesc,
                            checked = packMono,
                            onCheckedChange = {
                                packMono = it
                                HookPreferences.setLauncherIconPackMono(context, service, it)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.launcherIconPackInvertTitle,
                            checked = packInvert,
                            onCheckedChange = {
                                packInvert = it
                                HookPreferences.setLauncherIconPackInvert(context, service, it)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.launcherIconPackRecolorTitle,
                            summary = strings.launcherIconPackRecolorDesc,
                            checked = packRecolor,
                            onCheckedChange = {
                                packRecolor = it
                                HookPreferences.setLauncherIconPackRecolor(context, service, it)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ColorSwatchRow(
                            title = strings.launcherIconPackTintTitle,
                            defaultLabel = strings.launcherColorDefault,
                            selectedColor = packTint,
                            onSelect = { c ->
                                packTint = c
                                HookPreferences.setLauncherIconPackTint(context, service, c)
                            },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.launcherMonetSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.launcherMonetToggleTitle,
                        summary = strings.launcherMonetToggleDesc,
                        checked = monetEnabled,
                        onCheckedChange = {
                            monetEnabled = it
                            HookPreferences.setLauncherMonetEnabled(context, service, it)
                        },
                    )
                    if (monetEnabled) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        LauncherSliderRow(
                            title = strings.launcherMonetScaleTitle,
                            valueText = "$monetScale%",
                            value = monetScale.toFloat(),
                            range = HookPreferences.LAUNCHER_MONET_SCALE_MIN.toFloat()..HookPreferences.LAUNCHER_MONET_SCALE_MAX.toFloat(),
                            onValueChange = { v ->
                                val s = ((v / 2f).roundToInt() * 2)
                                    .coerceIn(HookPreferences.LAUNCHER_MONET_SCALE_MIN, HookPreferences.LAUNCHER_MONET_SCALE_MAX)
                                monetScale = s
                                HookPreferences.setLauncherMonetScale(context, service, s)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        SwitchPreference(
                            title = strings.launcherMonetInvertTitle,
                            checked = monetInvert,
                            onCheckedChange = {
                                monetInvert = it
                                HookPreferences.setLauncherMonetInvert(context, service, it)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        ColorSwatchRow(
                            title = strings.launcherMonetColorTitle,
                            defaultLabel = strings.launcherColorDynamic,
                            selectedColor = monetColor,
                            onSelect = { c ->
                                monetColor = c
                                HookPreferences.setLauncherMonetColor(context, service, c)
                            },
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.launcherIconPackNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IconPackSelectRow(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (selected) {
            Icon(
                imageVector = AppIcons.Check,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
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
