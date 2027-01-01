package com.originhooks.app.ui.miuix

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.AppUiStyle
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.LocalUiStyle
import com.originhooks.app.ui.theme.originTopBarColor
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun RefreshRateLockSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val service = OriginHooksApplication.currentService
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    val supportedRates = remember(context) { detectSupportedRefreshRates(context) }

    var targetHz by remember {
        mutableIntStateOf(HookPreferences.getRefreshRateTargetHz(context, service))
    }
    var scopeMode by remember {
        mutableStateOf(HookPreferences.getRefreshRateScopeMode(context, service))
    }
    var blacklistPackages by remember {
        mutableStateOf(HookPreferences.getRefreshRateBlacklist(context, service))
    }
    var whitelistPackages by remember {
        mutableStateOf(HookPreferences.getRefreshRateWhitelist(context, service))
    }
    var showAppPicker by remember { mutableStateOf(false) }
    var currentLiveHz by remember { mutableIntStateOf(readCurrentDisplayHz(context)) }

    DisposableEffect(context) {
        val dm = context.getSystemService(DisplayManager::class.java)
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    currentLiveHz = readCurrentDisplayHz(context)
                }
            }
        }
        runCatching { dm?.registerDisplayListener(listener, null) }
        onDispose {
            runCatching { dm?.unregisterDisplayListener(listener) }
        }
    }

    LaunchedEffect(context, isFeatureEnabled, targetHz, scopeMode) {
        while (true) {
            currentLiveHz = readCurrentDisplayHz(context)
            delay(500L)
        }
    }

    if (showAppPicker && scopeMode != HookPreferences.RR_SCOPE_ALL) {
        val isWhitelist = scopeMode == HookPreferences.RR_SCOPE_WHITELIST
        val selectedPackages = if (isWhitelist) whitelistPackages else blacklistPackages
        MultiAppPickerSubScreen(
            title = if (isWhitelist) strings.rrScopeWhitelistEntryTitle else strings.rrScopeBlacklistEntryTitle,
            searchHint = strings.fcmSearchHint,
            selectedPackages = selectedPackages,
            loadApps = { ctx -> scanRefreshRateApps(ctx) },
            onTogglePackage = { pkg, checked ->
                val curService = OriginHooksApplication.currentService
                if (isWhitelist) {
                    val next = if (checked) whitelistPackages + pkg else whitelistPackages - pkg
                    whitelistPackages = next
                    HookPreferences.setRefreshRateWhitelist(context, curService, next)
                } else {
                    val next = if (checked) blacklistPackages + pkg else blacklistPackages - pkg
                    blacklistPackages = next
                    HookPreferences.setRefreshRateBlacklist(context, curService, next)
                }
            },
            onBack = { showAppPicker = false },
            filterToggleTitle = strings.headsUpShowSystemTitle,
            filterToggleSummary = strings.headsUpShowSystemDesc,
            filterToggleDefault = false,
            filterPredicate = { item, showSys, isSelected -> showSys || !item.isSystem || isSelected },
        )
        return
    }

    BackHandler(onBack = onBack)

    // Ensure saved non-zero target Hz is visible even if restored from another device's backup
    val selectableRates = remember(supportedRates, targetHz) {
        val base = linkedSetOf(0)
        base.addAll(supportedRates)
        if (targetHz > 0) base.add(targetHz)
        base.toList()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.rrEditorTitle,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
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
            // Live Status & Master Toggle
            item {
                SmallTitle(text = strings.bgNetStatusSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featRefreshRateLockTitle,
                        summary = if (isFeatureEnabled && targetHz > 0) {
                            String.format(strings.rrActiveTargetFmt, targetHz)
                        } else if (isFeatureEnabled) {
                            strings.rrModeAutoLabel
                        } else {
                            strings.ssStateOff
                        },
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    RefreshRateStatusRow(
                        label = FeatureRegistry.PKG_SYSTEM,
                        value = if (isSystemScopeGranted) strings.bgNetScopeReady else strings.bgNetScopeMissing,
                        color = if (isSystemScopeGranted) Color(0xFF2E9E5B) else Color(0xFFD97706),
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    RefreshRateStatusRow(
                        label = strings.rrLiveCurrentLabel,
                        value = if (currentLiveHz > 0) "${currentLiveHz} Hz" else "--",
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
            }

            // Target Refresh Rate Selector
            item {
                SmallTitle(text = strings.rrTargetSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.rrTargetTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = strings.rrTargetDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(12.dp))
                        val rows = selectableRates.chunked(3)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (rowItems in rows) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    for (hz in rowItems) {
                                        val label = if (hz == 0) strings.rrModeAutoLabel else "${hz} Hz"
                                        RefreshRateChip(
                                            label = label,
                                            selected = targetHz == hz,
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                if (targetHz != hz) {
                                                    targetHz = hz
                                                    HookPreferences.setRefreshRateTargetHz(
                                                        context,
                                                        OriginHooksApplication.currentService,
                                                        hz,
                                                    )
                                                }
                                            },
                                        )
                                    }
                                    repeat(3 - rowItems.size) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // App Scope Mode (All Apps / Blacklist / Whitelist)
            item {
                SmallTitle(text = strings.rrScopeSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    ) {
                        Text(
                            text = strings.rrScopeModeTitle,
                            style = MiuixTheme.textStyles.body1,
                            fontWeight = FontWeight.Medium,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(4.dp))
                        val modeDesc = when (scopeMode) {
                            HookPreferences.RR_SCOPE_BLACKLIST -> strings.rrScopeBlacklistDesc
                            HookPreferences.RR_SCOPE_WHITELIST -> strings.rrScopeWhitelistDesc
                            else -> strings.rrScopeAllDesc
                        }
                        Text(
                            text = modeDesc,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val modes = listOf(
                                HookPreferences.RR_SCOPE_ALL to strings.wbFilterModeAll,
                                HookPreferences.RR_SCOPE_BLACKLIST to strings.wbFilterModeBlacklist,
                                HookPreferences.RR_SCOPE_WHITELIST to strings.wbFilterModeWhitelist,
                            )
                            for ((mode, label) in modes) {
                                RefreshRateChip(
                                    label = label,
                                    selected = scopeMode == mode,
                                    modifier = Modifier.weight(1f),
                                    onClick = {
                                        if (scopeMode != mode) {
                                            scopeMode = mode
                                            HookPreferences.setRefreshRateScopeMode(
                                                context,
                                                OriginHooksApplication.currentService,
                                                mode,
                                            )
                                        }
                                    },
                                )
                            }
                        }
                    }

                    if (scopeMode != HookPreferences.RR_SCOPE_ALL) {
                        val isWhitelist = scopeMode == HookPreferences.RR_SCOPE_WHITELIST
                        val count = if (isWhitelist) whitelistPackages.size else blacklistPackages.size
                        val countBadge = if (count == 0) {
                            strings.wbFilterNoneSelected
                        } else {
                            String.format(strings.wbFilterSelectedCountFmt, count)
                        }
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        AppPickerEntryRow(
                            title = if (isWhitelist) {
                                strings.rrScopeWhitelistEntryTitle
                            } else {
                                strings.rrScopeBlacklistEntryTitle
                            },
                            summary = if (isWhitelist) {
                                strings.rrScopeWhitelistEntryDesc
                            } else {
                                strings.rrScopeBlacklistEntryDesc
                            },
                            valueText = countBadge,
                            onClick = { showAppPicker = true },
                        )
                    }
                }
            }

            // Technical Notes
            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.rrDetailNote,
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
private fun RefreshRateStatusRow(
    label: String,
    value: String,
    color: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = color,
        )
    }
}

@Composable
private fun RefreshRateChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val isMaterial = LocalUiStyle.current == AppUiStyle.MATERIAL
    val bgColor = when {
        selected && isMaterial -> MaterialTheme.colorScheme.primary
        selected -> MiuixTheme.colorScheme.primary
        isMaterial -> MaterialTheme.colorScheme.surfaceContainerHighest
        else -> MiuixTheme.colorScheme.surfaceVariant
    }
    val fgColor = when {
        selected && isMaterial -> MaterialTheme.colorScheme.onPrimary
        selected -> MiuixTheme.colorScheme.onPrimary
        isMaterial -> MaterialTheme.colorScheme.onSurface
        else -> MiuixTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

private fun resolvePrimaryDisplay(context: Context): Display? {
    val dm = context.getSystemService(DisplayManager::class.java)
    dm?.getDisplay(Display.DEFAULT_DISPLAY)?.let { return it }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        runCatching { context.display }.getOrNull()?.let { return it }
    }
    @Suppress("DEPRECATION")
    return runCatching {
        context.getSystemService(WindowManager::class.java)?.defaultDisplay
    }.getOrNull()
}

private fun readCurrentDisplayHz(context: Context): Int {
    val hz = runCatching { resolvePrimaryDisplay(context)?.refreshRate ?: 0f }.getOrDefault(0f)
    return hz.roundToInt().coerceAtLeast(0)
}

private fun detectSupportedRefreshRates(context: Context): List<Int> {
    val modes: List<Display.Mode> = runCatching {
        resolvePrimaryDisplay(context)?.supportedModes?.toList().orEmpty()
    }.getOrDefault(emptyList())
    val detected = modes
        .asSequence()
        .map { it.refreshRate.roundToInt() }
        .filter { it in 60..HookPreferences.REFRESH_RATE_MAX_HZ }
        .distinct()
        .sorted()
        .toList()
    if (detected.isEmpty()) {
        return listOf(60, 90, 120, 144)
    }
    val maxPanelHz = detected.max()
    val standardUpToMax = listOf(60, 90, 120, 144).filter { it <= maxPanelHz }
    return (detected + standardUpToMax).distinct().sorted()
}

private fun scanRefreshRateApps(context: Context): List<PickerAppItem> {
    val pm = context.packageManager
    val installed = runCatching {
        pm.getInstalledApplications(PackageManager.GET_META_DATA)
    }.getOrDefault(emptyList())
    return installed
        .asSequence()
        .map { ai ->
            val isSys = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 &&
                (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            val label = runCatching { pm.getApplicationLabel(ai).toString() }.getOrDefault(ai.packageName)
            PickerAppItem(
                packageName = ai.packageName,
                label = label.ifBlank { ai.packageName },
                isSystem = isSys,
            )
        }
        .sortedBy { it.label.lowercase() }
        .toList()
}
