package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.model.FeatureRegistry
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.SmallTitle
import com.originhooks.app.ui.adaptive.SwitchPreference
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.TopAppBar
import com.originhooks.app.ui.theme.originTopBarColor
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val GC_SCOPE_GREEN = Color(0xFF2E9E5B)
private val GC_SCOPE_WARN = Color(0xFFD97706)
private val GC_THERMAL_WARN = Color(0xFFDC2626)

@Composable
fun GameCubeUnlockSettingsScreen(
    isFeatureEnabled: Boolean,
    onToggleFeature: (Boolean) -> Unit,
    onForceStop: (List<String>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val xposedService = OriginHooksApplication.currentService
    val topBarState = rememberTopAppBarState()
    val scrollBehavior = MiuixScrollBehavior(topBarState)

    val grantedScopes = remember(xposedService) {
        HookPreferences.getGrantedScopes(xposedService)
    }
    val hasGameCubeScope = grantedScopes.contains(FeatureRegistry.PKG_VIVO_GAMECUBE)
    val hasSystemScope = grantedScopes.contains(FeatureRegistry.PKG_SYSTEM) ||
        grantedScopes.contains("android")
    val hasGameWatchScope = grantedScopes.contains(FeatureRegistry.PKG_VIVO_GAMEWATCH)

    var gpuPanel by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockGpuPanel(context, xposedService))
    }
    var monsterPlus by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockMonsterPlus(context, xposedService))
    }
    var kplBadge by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockKplBadge(context, xposedService))
    }
    var vaa by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockVaa(context, xposedService))
    }
    var memcVsrCoexist by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockMemcVsrCoexist(context, xposedService))
    }
    var memcNoThermalCap by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockMemcNoThermalCap(context, xposedService))
    }
    var maxTouchRate by remember {
        mutableStateOf(HookPreferences.getGameCubeUnlockMaxTouchRate(context, xposedService))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.featGameCubeUnlockTitle,
                color = originTopBarColor(),
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = AppIcons.Back,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 28.dp,
                start = 12.dp,
                end = 12.dp,
            ),
        ) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.featGameCubeUnlockTitle,
                        summary = strings.featGameCubeUnlockDesc,
                        checked = isFeatureEnabled,
                        onCheckedChange = onToggleFeature,
                    )
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        ScopeStatusRow(
                            granted = hasGameCubeScope,
                            text = if (hasGameCubeScope) {
                                "${strings.gcUnlockScopeReady} • ${FeatureRegistry.PKG_VIVO_GAMECUBE}"
                            } else {
                                "${strings.gcUnlockScopeMissing} • ${FeatureRegistry.PKG_VIVO_GAMECUBE}"
                            },
                        )
                        ScopeStatusRow(
                            granted = hasSystemScope,
                            text = if (hasSystemScope) {
                                "${strings.gcUnlockScopeReady} • ${FeatureRegistry.PKG_SYSTEM} (${strings.gcUnlockScopeSystemNote})"
                            } else {
                                "${strings.gcUnlockScopeOptionalMissing} • ${FeatureRegistry.PKG_SYSTEM} (${strings.gcUnlockScopeSystemNote})"
                            },
                        )
                        ScopeStatusRow(
                            granted = hasGameWatchScope,
                            text = if (hasGameWatchScope) {
                                "${strings.gcUnlockScopeReady} • ${FeatureRegistry.PKG_VIVO_GAMEWATCH} (${strings.gcUnlockScopeGameWatchNote})"
                            } else {
                                "${strings.gcUnlockScopeOptionalMissing} • ${FeatureRegistry.PKG_VIVO_GAMEWATCH} (${strings.gcUnlockScopeGameWatchNote})"
                            },
                        )
                    }
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = strings.gcUnlockDisplayGpuSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.gcUnlockGpuPanelTitle,
                        summary = strings.gcUnlockGpuPanelDesc,
                        checked = gpuPanel,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            gpuPanel = checked
                            HookPreferences.setGameCubeUnlockGpuPanel(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.gcUnlockVaaTitle,
                        summary = strings.gcUnlockVaaDesc,
                        checked = vaa,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            vaa = checked
                            HookPreferences.setGameCubeUnlockVaa(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.gcUnlockMemcVsrCoexistTitle,
                        summary = strings.gcUnlockMemcVsrCoexistDesc,
                        checked = memcVsrCoexist,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            memcVsrCoexist = checked
                            HookPreferences.setGameCubeUnlockMemcVsrCoexist(context, xposedService, checked)
                        },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = strings.gcUnlockPerfTouchSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.gcUnlockMonsterPlusTitle,
                        summary = strings.gcUnlockMonsterPlusDesc,
                        checked = monsterPlus,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            monsterPlus = checked
                            HookPreferences.setGameCubeUnlockMonsterPlus(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.gcUnlockMaxTouchRateTitle,
                        summary = strings.gcUnlockMaxTouchRateDesc,
                        checked = maxTouchRate,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            maxTouchRate = checked
                            HookPreferences.setGameCubeUnlockMaxTouchRate(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    SwitchPreference(
                        title = strings.gcUnlockKplBadgeTitle,
                        summary = strings.gcUnlockKplBadgeDesc,
                        checked = kplBadge,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            kplBadge = checked
                            HookPreferences.setGameCubeUnlockKplBadge(context, xposedService, checked)
                        },
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                SmallTitle(text = strings.gcUnlockThermalSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.gcUnlockMemcNoThermalCapTitle,
                        summary = strings.gcUnlockMemcNoThermalCapDesc,
                        checked = memcNoThermalCap,
                        enabled = isFeatureEnabled,
                        onCheckedChange = { checked ->
                            memcNoThermalCap = checked
                            HookPreferences.setGameCubeUnlockMemcNoThermalCap(context, xposedService, checked)
                        },
                    )
                    HorizontalDivider()
                    Text(
                        text = strings.gcUnlockThermalWarning,
                        style = MiuixTheme.textStyles.body2,
                        color = GC_THERMAL_WARN,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            item {
                Spacer(modifier = Modifier.height(12.dp))
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = strings.gcUnlockNote,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                        TextButton(
                            text = strings.gcUnlockRestartAppsBtn,
                            onClick = {
                                onForceStop(
                                    listOf(
                                        FeatureRegistry.PKG_VIVO_GAMECUBE,
                                        FeatureRegistry.PKG_VIVO_GAMEWATCH,
                                    ),
                                )
                            },
                            colors = ButtonDefaults.textButtonColorsPrimary(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScopeStatusRow(
    granted: Boolean,
    text: String,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(if (granted) GC_SCOPE_GREEN else GC_SCOPE_WARN),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = if (granted) GC_SCOPE_GREEN else GC_SCOPE_WARN,
        )
    }
}
