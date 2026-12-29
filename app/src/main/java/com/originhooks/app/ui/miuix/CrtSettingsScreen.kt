package com.originhooks.app.ui.miuix

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.AppIcons
import com.originhooks.app.ui.LocalAppStrings
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.BasicComponent
import com.originhooks.app.ui.adaptive.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.originhooks.app.ui.adaptive.Scaffold
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.theme.originTopBarColor
import com.originhooks.app.ui.adaptive.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import com.originhooks.app.ui.adaptive.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CrtSettingsScreen(
    effectStyle: String,
    effectSpeedOff: Int,
    effectSpeedOn: Int,
    chromaStrength: Int,
    onChangeEffectStyle: (String) -> Unit,
    onChangeEffectSpeedOff: (Int) -> Unit,
    onChangeEffectSpeedOn: (Int) -> Unit,
    onChangeChromaStrength: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val strings = LocalAppStrings.current
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    val useLines = effectStyle == HookPreferences.CRT_EFFECT_LINES

    BackHandler(onBack = onBack)

    val styleOptions = listOf(
        strings.crtStyleBeamTitle,
        strings.crtStyleLinesTitle,
    )
    val selectedStyleIndex = if (useLines) 1 else 0
    val previewTitle = if (useLines) strings.crtStyleLinesTitle else strings.crtStyleBeamTitle
    val previewText = if (useLines) strings.crtStyleLinesDesc else strings.crtStyleBeamDesc

    Scaffold(
        topBar = {
            TopAppBar(
                color = originTopBarColor(),
                title = strings.featCrtScreenOffTitle,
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
                bottom = innerPadding.calculateBottomPadding() + 20.dp,
                start = 12.dp,
                end = 12.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SmallTitle(text = strings.crtStyleSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    OverlayDropdownPreference(
                        title = strings.crtStyleTitle,
                        items = styleOptions,
                        selectedIndex = selectedStyleIndex,
                        onSelectedIndexChange = { idx ->
                            onChangeEffectStyle(
                                if (idx == 1) {
                                    HookPreferences.CRT_EFFECT_LINES
                                } else {
                                    HookPreferences.CRT_EFFECT_BEAM
                                },
                            )
                        },
                    )
                }
            }

            item {
                SmallTitle(text = strings.crtSpeedSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column {
                        BasicComponent {
                            SpeedSlider(
                                title = strings.crtSpeedOffTitle,
                                description = strings.crtSpeedOffDesc,
                                value = effectSpeedOff,
                                onChange = onChangeEffectSpeedOff,
                                slowLabel = strings.crtSpeedSlow,
                                fastLabel = strings.crtSpeedFast,
                            )
                        }
                        BasicComponent {
                            SpeedSlider(
                                title = strings.crtSpeedOnTitle,
                                description = strings.crtSpeedOnDesc,
                                value = effectSpeedOn,
                                onChange = onChangeEffectSpeedOn,
                                slowLabel = strings.crtSpeedSlow,
                                fastLabel = strings.crtSpeedFast,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.crtChromaTitle)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = strings.crtChromaTitle,
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.Medium,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "$chromaStrength%",
                                    style = MiuixTheme.textStyles.body2,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MiuixTheme.colorScheme.primary,
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = strings.crtChromaDesc,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                            Spacer(Modifier.height(10.dp))
                            Slider(
                                value = chromaStrength.toFloat().coerceIn(
                                    HookPreferences.CRT_CHROMA_MIN.toFloat(),
                                    HookPreferences.CRT_CHROMA_MAX.toFloat(),
                                ),
                                onValueChange = { raw ->
                                    val snapped = ((raw / 5f).roundToInt() * 5)
                                        .coerceIn(
                                            HookPreferences.CRT_CHROMA_MIN,
                                            HookPreferences.CRT_CHROMA_MAX,
                                        )
                                    if (snapped != chromaStrength) {
                                        onChangeChromaStrength(snapped)
                                    }
                                },
                                valueRange = HookPreferences.CRT_CHROMA_MIN.toFloat()..
                                    HookPreferences.CRT_CHROMA_MAX.toFloat(),
                                steps = 39,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = strings.crtChromaLow,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                                Text(
                                    text = strings.crtChromaHigh,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                )
                            }
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.crtStylePreviewSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Column {
                            Text(
                                text = previewTitle,
                                style = MiuixTheme.textStyles.body2,
                                fontWeight = FontWeight.Medium,
                                color = MiuixTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = previewText,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                    }
                }
            }

            item {
                SmallTitle(text = strings.otaNoteSection)
                Card(modifier = Modifier.fillMaxWidth()) {
                    BasicComponent {
                        Text(
                            text = strings.crtStyleNote,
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
private fun SpeedSlider(
    title: String,
    description: String,
    value: Int,
    onChange: (Int) -> Unit,
    slowLabel: String,
    fastLabel: String,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body2,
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
        Spacer(Modifier.height(4.dp))
        Text(
            text = description,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.height(10.dp))
        Slider(
            value = value.toFloat().coerceIn(
                HookPreferences.CRT_SPEED_MIN.toFloat(),
                HookPreferences.CRT_SPEED_MAX.toFloat(),
            ),
            onValueChange = { raw ->
                val snapped = ((raw / 10f).roundToInt() * 10)
                    .coerceIn(
                        HookPreferences.CRT_SPEED_MIN,
                        HookPreferences.CRT_SPEED_MAX,
                    )
                if (snapped != value) {
                    onChange(snapped)
                }
            },
            valueRange = HookPreferences.CRT_SPEED_MIN.toFloat()..
                HookPreferences.CRT_SPEED_MAX.toFloat(),
            steps = 14,
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = slowLabel,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = fastLabel,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}
