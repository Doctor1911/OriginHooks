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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.xposed.handlers.SystemUiBlurHook
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/**
 * Dedicated pure-Miuix settings screen for Feature #19:
 * SystemUI Realtime Blur Style & Atomic Island Capsule Blur (ported from Mooga).
 */
@Composable
fun BlurStyleSettingsScreen(
    isFeatureEnabled: Boolean,
    isSystemUiScopeGranted: Boolean,
    onForceStopSystemUi: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())

    var islandUnify by remember {
        mutableStateOf(HookPreferences.isBlurIslandUnify(context, service))
    }
    var globalRadius by remember {
        mutableIntStateOf(HookPreferences.getBlurRadiusScale(context, service))
    }
    var globalAlpha by remember {
        mutableIntStateOf(HookPreferences.getBlurAlphaScale(context, service))
    }
    var perScene by remember {
        mutableStateOf(HookPreferences.isBlurPerScene(context, service))
    }
    var shadeRadius by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneRadius(context, service, "shade", globalRadius))
    }
    var volumeRadius by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneRadius(context, service, "volume", globalRadius))
    }
    var volumeAlpha by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneAlpha(context, service, "volume", globalAlpha))
    }
    var keyguardRadius by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneRadius(context, service, "keyguard", globalRadius))
    }
    var popupAlpha by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneAlpha(context, service, "popup", globalAlpha))
    }
    var islandRadius by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneRadius(context, service, "island", globalRadius))
    }
    var islandAlpha by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneAlpha(context, service, "island", globalAlpha))
    }
    var otherRadius by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneRadius(context, service, "other", globalRadius))
    }
    var otherAlpha by remember {
        mutableIntStateOf(HookPreferences.getBlurSceneAlpha(context, service, "other", globalAlpha))
    }

    val activeGreen = Color(0xFF2E9E5B)
    val warnAmber = Color(0xFFD97706)

    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = strings.blurEditorTitle,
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
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MiuixTheme.colorScheme.surface)
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                TextButton(
                    text = strings.actionForceStopSystemUi,
                    onClick = onForceStopSystemUi,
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
                    BlurStatusRow(
                        label = strings.blurStateLabel,
                        value = if (isFeatureEnabled) strings.ssStateOn else strings.ssStateOff,
                        valueColor = if (isFeatureEnabled) activeGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BlurStatusRow(
                        label = strings.systemUiScopeLabel,
                        value = if (isSystemUiScopeGranted) strings.systemUiScopeReady else strings.bgNetScopeMissing,
                        valueColor = if (isSystemUiScopeGranted) activeGreen else warnAmber,
                    )
                }
            }

            item {
                SmallTitle(text = strings.blurGlobalSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.blurIslandUnifyTitle,
                        summary = strings.blurIslandUnifyDesc,
                        checked = islandUnify,
                        onCheckedChange = { checked ->
                            islandUnify = checked
                            HookPreferences.setBlurIslandUnify(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BlurPercentSliderRow(
                        title = strings.blurRadiusTitle,
                        subtitle = strings.blurRadiusDesc,
                        value = globalRadius,
                        onValueChange = { pct ->
                            globalRadius = pct
                            HookPreferences.setBlurRadiusScale(context, OriginHooksApplication.currentService, pct)
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    BlurPercentSliderRow(
                        title = strings.blurAlphaTitle,
                        subtitle = strings.blurAlphaDesc,
                        value = globalAlpha,
                        onValueChange = { pct ->
                            globalAlpha = pct
                            HookPreferences.setBlurAlphaScale(context, OriginHooksApplication.currentService, pct)
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.blurPerSceneSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    SwitchPreference(
                        title = strings.blurPerSceneTitle,
                        summary = strings.blurPerSceneDesc,
                        checked = perScene,
                        onCheckedChange = { checked ->
                            perScene = checked
                            HookPreferences.setBlurPerScene(context, OriginHooksApplication.currentService, checked)
                        },
                    )
                    if (perScene) {
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneShade} • ${strings.blurRadiusShort}",
                            value = shadeRadius,
                            onValueChange = { pct ->
                                shadeRadius = pct
                                HookPreferences.setBlurSceneRadius(context, OriginHooksApplication.currentService, "shade", pct)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneVolume} • ${strings.blurRadiusShort}",
                            value = volumeRadius,
                            onValueChange = { pct ->
                                volumeRadius = pct
                                HookPreferences.setBlurSceneRadius(context, OriginHooksApplication.currentService, "volume", pct)
                            },
                        )
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneVolume} • ${strings.blurAlphaShort}",
                            value = volumeAlpha,
                            onValueChange = { pct ->
                                volumeAlpha = pct
                                HookPreferences.setBlurSceneAlpha(context, OriginHooksApplication.currentService, "volume", pct)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneKeyguard} • ${strings.blurRadiusShort}",
                            value = keyguardRadius,
                            onValueChange = { pct ->
                                keyguardRadius = pct
                                HookPreferences.setBlurSceneRadius(context, OriginHooksApplication.currentService, "keyguard", pct)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BlurPercentSliderRow(
                            title = "${strings.blurScenePopup} • ${strings.blurAlphaShort}",
                            value = popupAlpha,
                            onValueChange = { pct ->
                                popupAlpha = pct
                                HookPreferences.setBlurSceneAlpha(context, OriginHooksApplication.currentService, "popup", pct)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneIsland} • ${strings.blurRadiusShort}",
                            value = islandRadius,
                            onValueChange = { pct ->
                                islandRadius = pct
                                HookPreferences.setBlurSceneRadius(context, OriginHooksApplication.currentService, "island", pct)
                            },
                        )
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneIsland} • ${strings.blurAlphaShort}",
                            value = islandAlpha,
                            onValueChange = { pct ->
                                islandAlpha = pct
                                HookPreferences.setBlurSceneAlpha(context, OriginHooksApplication.currentService, "island", pct)
                            },
                        )
                        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneOther} • ${strings.blurRadiusShort}",
                            value = otherRadius,
                            onValueChange = { pct ->
                                otherRadius = pct
                                HookPreferences.setBlurSceneRadius(context, OriginHooksApplication.currentService, "other", pct)
                            },
                        )
                        BlurPercentSliderRow(
                            title = "${strings.blurSceneOther} • ${strings.blurAlphaShort}",
                            value = otherAlpha,
                            onValueChange = { pct ->
                                otherAlpha = pct
                                HookPreferences.setBlurSceneAlpha(context, OriginHooksApplication.currentService, "other", pct)
                            },
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                    Box(modifier = Modifier.padding(14.dp)) {
                        TextButton(
                            text = strings.blurResetDefaultBtn,
                            onClick = {
                                val svc = OriginHooksApplication.currentService
                                globalRadius = 100
                                globalAlpha = 100
                                shadeRadius = 100
                                volumeRadius = 100
                                volumeAlpha = 100
                                keyguardRadius = 100
                                popupAlpha = 100
                                islandRadius = 100
                                islandAlpha = 100
                                otherRadius = 100
                                otherAlpha = 100
                                HookPreferences.setBlurRadiusScale(context, svc, 100)
                                HookPreferences.setBlurAlphaScale(context, svc, 100)
                                for (s in SystemUiBlurHook.BlurScene.entries) {
                                    HookPreferences.setBlurSceneRadius(context, svc, s.suffix, 100)
                                    HookPreferences.setBlurSceneAlpha(context, svc, s.suffix, 100)
                                }
                            },
                            colors = ButtonDefaults.textButtonColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.blurDetailNote,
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
private fun BlurStatusRow(label: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MiuixTheme.textStyles.body1, color = MiuixTheme.colorScheme.onSurface)
        Text(
            text = value,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = valueColor,
        )
    }
}

@Composable
private fun BlurPercentSliderRow(
    title: String,
    subtitle: String? = null,
    value: Int,
    onValueChange: (Int) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "$value%",
                style = MiuixTheme.textStyles.body2,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Slider(
            value = value.toFloat(),
            onValueChange = { raw ->
                val stepped = ((raw / 5f).roundToInt() * 5).coerceIn(0, 200)
                if (stepped != value) onValueChange(stepped)
            },
            valueRange = 0f..200f,
        )
    }
}
