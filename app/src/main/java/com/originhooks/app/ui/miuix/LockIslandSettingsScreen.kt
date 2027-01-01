package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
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
import com.originhooks.app.xposed.handlers.LockIslandView
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

@Composable
fun LockIslandSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    isSystemUiPluginScopeGranted: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var style by remember { mutableStateOf(HookPreferences.getIslandLockStyle(context, service)) }
    var showScanBar by remember { mutableStateOf(HookPreferences.isIslandLockShowScanBar(context, service)) }
    var expandMode by remember { mutableStateOf(HookPreferences.getIslandLockExpandMode(context, service)) }
    var autoHideUnlocked by remember { mutableStateOf(HookPreferences.isIslandLockAutoHideUnlocked(context, service)) }
    var autoHideSec by remember { mutableIntStateOf(HookPreferences.getIslandLockAutoHideSec(context, service)) }
    var autoHideIdle by remember { mutableStateOf(HookPreferences.isIslandLockAutoHideIdle(context, service)) }
    var autoHideIdleSec by remember { mutableIntStateOf(HookPreferences.getIslandLockAutoHideIdleSec(context, service)) }
    var unlockHoldSec by remember { mutableIntStateOf(HookPreferences.getIslandLockUnlockHoldSec(context, service)) }
    var offsetY by remember { mutableIntStateOf(HookPreferences.getIslandLockOffsetY(context, service)) }
    var previewMode by remember { mutableStateOf(LockIslandView.Mode.SCANNING) }
    var previewTick by remember { mutableIntStateOf(0) }
    var lastAppliedTick by remember { mutableIntStateOf(-1) }

    val viewConfig = remember(style, showScanBar, expandMode) {
        LockIslandView.Config(
            style = if (style == HookPreferences.ISLAND_LOCK_STYLE_COMPACT) {
                LockIslandView.Style.COMPACT
            } else {
                LockIslandView.Style.EXPANDED
            },
            showScanBar = showScanBar,
            expandMode = when (expandMode) {
                HookPreferences.ISLAND_LOCK_EXPAND_NEVER -> LockIslandView.ExpandMode.NEVER
                HookPreferences.ISLAND_LOCK_EXPAND_ALWAYS -> LockIslandView.ExpandMode.ALWAYS
                else -> LockIslandView.ExpandMode.ON_SCAN
            },
        )
    }

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featIslandLockTitle,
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
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 1. Live Interactive Preview (uses the exact real LockIslandView Canvas)
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = strings.lockIslandLivePreviewTitle,
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurface,
                        )

                        val density = LocalDensity.current.density
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.verticalGradient(
                                        listOf(
                                            Color(0xFF1A2538),
                                            Color(0xFF28394F),
                                            Color(0xFF1C2736),
                                        ),
                                    ),
                                ),
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    val anchor = LockIslandView.Anchor(
                                        cx = 0f,
                                        cy = 24f * density,
                                        hole = 20f * density,
                                        unit = density,
                                    )
                                    LockIslandView(ctx, anchor, viewConfig).apply {
                                        show(previewMode)
                                    }
                                },
                                update = { islandView ->
                                    islandView.applyConfig(viewConfig)
                                    val replay = previewTick != lastAppliedTick
                                    if (islandView.mode != previewMode || replay) {
                                        lastAppliedTick = previewTick
                                        islandView.show(previewMode, forceReplay = replay)
                                    }
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                            // Simulated camera punch-hole dot so users can verify zero overlap.
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 15.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF0A0A0D))
                                    .border(1.dp, Color(0x44FFFFFF), CircleShape),
                            )
                        }

                        // 4 Interactive state chips
                        val modes = listOf(
                            LockIslandView.Mode.LOCKED to strings.lockIslandStateLocked,
                            LockIslandView.Mode.SCANNING to strings.lockIslandStateScanning,
                            LockIslandView.Mode.FAILED to strings.lockIslandStateFailed,
                            LockIslandView.Mode.UNLOCKED to strings.lockIslandStateUnlocked,
                        )
                        // Two chips per row so long localized state names (RU/VI/UK)
                        // stay readable instead of being ellipsized in one tight row.
                        modes.chunked(2).forEach { rowModes ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                rowModes.forEach { (m, label) ->
                                    val selected = previewMode == m
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) {
                                                    MiuixTheme.colorScheme.primary
                                                } else {
                                                    MiuixTheme.colorScheme.surfaceContainerHigh
                                                },
                                            )
                                            .clickable {
                                                previewMode = m
                                                previewTick++
                                            }
                                            .padding(vertical = 8.dp, horizontal = 6.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = label,
                                            fontSize = 12.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (selected) {
                                                MiuixTheme.colorScheme.onPrimary
                                            } else {
                                                MiuixTheme.colorScheme.onSurface
                                            },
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

            // 2. Enable switch + Scope status
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        SwitchPreference(
                            title = strings.featIslandLockTitle,
                            summary = if (isSystemUiScopeGranted && isSystemUiPluginScopeGranted) {
                                strings.lockIslandScopesReady
                            } else {
                                strings.lockIslandScopesMissing
                            },
                            checked = isFeatureEnabled,
                            onCheckedChange = onToggleFeature,
                        )
                    }
                }
            }

            // 3. Display Style Picker
            item {
                SmallTitle(text = strings.lockIslandStyleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val options = listOf(
                            Triple(
                                HookPreferences.ISLAND_LOCK_STYLE_COMPACT,
                                strings.lockIslandStyleCompactTitle,
                                strings.lockIslandStyleCompactDesc,
                            ),
                            Triple(
                                HookPreferences.ISLAND_LOCK_STYLE_EXPANDED,
                                strings.lockIslandStyleExpandedTitle,
                                strings.lockIslandStyleExpandedDesc,
                            ),
                        )
                        options.forEach { (key, title, desc) ->
                            val selected = style == key
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(
                                        if (selected) {
                                            MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                                        } else {
                                            MiuixTheme.colorScheme.surfaceContainerHigh
                                        },
                                    )
                                    .border(
                                        width = if (selected) 1.5.dp else 0.6.dp,
                                        color = if (selected) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                    )
                                    .clickable {
                                        style = key
                                        HookPreferences.setIslandLockStyle(context, service, key)
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (selected) MiuixTheme.colorScheme.primary else Color.Transparent,
                                        )
                                        .border(
                                            width = 2.dp,
                                            color = if (selected) {
                                                MiuixTheme.colorScheme.primary
                                            } else {
                                                MiuixTheme.colorScheme.onSurfaceVariantSummary
                                            },
                                            shape = CircleShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (selected) {
                                        Icon(
                                            imageVector = AppIcons.Check,
                                            contentDescription = null,
                                            tint = MiuixTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(12.dp),
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = title,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = desc,
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 4. Preview-style Expansion & Scan Bar Options
            item {
                AnimatedVisibility(visible = style == HookPreferences.ISLAND_LOCK_STYLE_EXPANDED) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SmallTitle(text = strings.lockIslandExpandedOptionsSection)
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = strings.lockIslandExpandModeTitle,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.Medium,
                                        color = MiuixTheme.colorScheme.onSurface,
                                    )
                                    val expandOptions = listOf(
                                        HookPreferences.ISLAND_LOCK_EXPAND_NEVER to strings.lockIslandExpandNever,
                                        HookPreferences.ISLAND_LOCK_EXPAND_ON_SCAN to strings.lockIslandExpandOnScan,
                                        HookPreferences.ISLAND_LOCK_EXPAND_ALWAYS to strings.lockIslandExpandAlways,
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        expandOptions.forEach { (key, label) ->
                                            val selected = expandMode == key
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(
                                                        if (selected) {
                                                            MiuixTheme.colorScheme.primary
                                                        } else {
                                                            MiuixTheme.colorScheme.surfaceContainerHigh
                                                        },
                                                    )
                                                    .clickable {
                                                        expandMode = key
                                                        HookPreferences.setIslandLockExpandMode(context, service, key)
                                                    }
                                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontSize = 11.5.sp,
                                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                                    color = if (selected) {
                                                        MiuixTheme.colorScheme.onPrimary
                                                    } else {
                                                        MiuixTheme.colorScheme.onSurface
                                                    },
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = when (expandMode) {
                                            HookPreferences.ISLAND_LOCK_EXPAND_NEVER -> strings.lockIslandExpandNeverDesc
                                            HookPreferences.ISLAND_LOCK_EXPAND_ALWAYS -> strings.lockIslandAlwaysExpandDesc
                                            else -> strings.lockIslandExpandOnScanDesc
                                        },
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    )
                                }
                                AnimatedVisibility(visible = expandMode != HookPreferences.ISLAND_LOCK_EXPAND_NEVER) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                        SwitchPreference(
                                            title = strings.lockIslandShowScanBarTitle,
                                            summary = strings.lockIslandShowScanBarDesc,
                                            checked = showScanBar,
                                            onCheckedChange = { checked ->
                                                showScanBar = checked
                                                HookPreferences.setIslandLockShowScanBar(context, service, checked)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4.5 Post-unlock visibility & auto-hide on lockscreen
            item {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SmallTitle(text = strings.lockIslandUnlockBehaviorSection)
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                title = strings.lockIslandAutoHideIdleTitle,
                                summary = String.format(strings.lockIslandAutoHideIdleDescFmt, autoHideIdleSec),
                                checked = autoHideIdle,
                                onCheckedChange = { checked ->
                                    autoHideIdle = checked
                                    HookPreferences.setIslandLockAutoHideIdle(context, service, checked)
                                },
                            )
                            AnimatedVisibility(visible = autoHideIdle) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = strings.lockIslandAutoHideDelayTitle,
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                        val idlePresets = listOf(2, 3, 5, 8)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            idlePresets.forEach { sec ->
                                                val selected = autoHideIdleSec == sec
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (selected) {
                                                                MiuixTheme.colorScheme.primary
                                                            } else {
                                                                MiuixTheme.colorScheme.surfaceContainerHigh
                                                            },
                                                        )
                                                        .clickable {
                                                            autoHideIdleSec = sec
                                                            HookPreferences.setIslandLockAutoHideIdleSec(context, service, sec)
                                                        }
                                                        .padding(vertical = 8.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = "${sec}s",
                                                        fontSize = 12.sp,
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
                                    }
                                }
                            }
                        }
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = strings.lockIslandUnlockHoldTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = String.format(strings.lockIslandUnlockHoldDescFmt, unlockHoldSec),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            val holdPresets = listOf(0, 1, 2, 3, 5, 10)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                holdPresets.forEach { sec ->
                                    val selected = unlockHoldSec == sec
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(
                                                if (selected) {
                                                    MiuixTheme.colorScheme.primary
                                                } else {
                                                    MiuixTheme.colorScheme.surfaceContainerHigh
                                                },
                                            )
                                            .clickable {
                                                unlockHoldSec = sec
                                                HookPreferences.setIslandLockUnlockHoldSec(context, service, sec)
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "${sec}s",
                                            fontSize = 12.sp,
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
                        }
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            SwitchPreference(
                                title = strings.lockIslandAutoHideTitle,
                                summary = String.format(strings.lockIslandAutoHideDescFmt, autoHideSec),
                                checked = autoHideUnlocked,
                                onCheckedChange = { checked ->
                                    autoHideUnlocked = checked
                                    HookPreferences.setIslandLockAutoHideUnlocked(context, service, checked)
                                },
                            )
                            AnimatedVisibility(visible = autoHideUnlocked) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = strings.lockIslandAutoHideDelayTitle,
                                            style = MiuixTheme.textStyles.body1,
                                            fontWeight = FontWeight.Medium,
                                            color = MiuixTheme.colorScheme.onSurface,
                                        )
                                        val secPresets = listOf(1, 2, 3, 5)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            secPresets.forEach { sec ->
                                                val selected = autoHideSec == sec
                                                Box(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(
                                                            if (selected) {
                                                                MiuixTheme.colorScheme.primary
                                                            } else {
                                                                MiuixTheme.colorScheme.surfaceContainerHigh
                                                            },
                                                        )
                                                        .clickable {
                                                            autoHideSec = sec
                                                            HookPreferences.setIslandLockAutoHideSec(context, service, sec)
                                                        }
                                                        .padding(vertical = 8.dp),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Text(
                                                        text = "${sec}s",
                                                        fontSize = 12.sp,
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
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Vertical Position Offset
            item {
                SmallTitle(text = strings.lockIslandPositionSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = strings.lockIslandOffsetYTitle,
                                style = MiuixTheme.textStyles.body1,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${if (offsetY > 0) "+" else ""}$offsetY px",
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.SemiBold,
                                color = MiuixTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = offsetY.toFloat(),
                            onValueChange = { v ->
                                val next = v.roundToInt().coerceIn(-60, 120)
                                if (next != offsetY) {
                                    offsetY = next
                                    HookPreferences.setIslandLockOffsetY(context, service, next)
                                }
                            },
                            valueRange = -60f..120f,
                        )
                        if (offsetY != 0) {
                            TextButton(
                                text = strings.lockIslandResetOffsetBtn,
                                onClick = {
                                    offsetY = 0
                                    HookPreferences.setIslandLockOffsetY(context, service, 0)
                                },
                                colors = ButtonDefaults.textButtonColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            // 6. Compatibility Note
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = strings.lockIslandNote,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        }
    }
}
