package com.originhooks.app.ui.miuix

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.OriginHooksApplication
import com.originhooks.app.data.HookPreferences
import com.originhooks.app.ui.LocalAppStrings
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import com.originhooks.app.ui.adaptive.Card
import com.originhooks.app.ui.adaptive.HorizontalDivider
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.adaptive.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

private val MARQUEE_COLOR_PRESETS = listOf(
    "#FFFFFF",
    "#38BDF8",
    "#34D399",
    "#FBBF24",
    "#FB7185",
    "#A78BFA",
    "#F97316",
    "#22D3EE",
    "#000000",
)

private val MARQUEE_RAINBOW_PREVIEW = listOf(
    Color(0xFFFF3366),
    Color(0xFFFF9922),
    Color(0xFFFFEE33),
    Color(0xFF33EE66),
    Color(0xFF22DDFF),
    Color(0xFF5577FF),
    Color(0xFFCC44FF),
)

@Composable
internal fun StatusBarMarqueeSection() {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val service = OriginHooksApplication.currentService

    var enabled by remember { mutableStateOf(HookPreferences.isSbMarqueeEnabled(context, service)) }
    var savedText by remember { mutableStateOf(HookPreferences.getSbMarqueeText(context, service)) }
    var textInput by remember { mutableStateOf(savedText) }
    var direction by remember { mutableStateOf(HookPreferences.getSbMarqueeDirection(context, service)) }
    var speedDp by remember { mutableIntStateOf(HookPreferences.getSbMarqueeSpeedDp(context, service)) }
    var textSp by remember { mutableIntStateOf(HookPreferences.getSbMarqueeTextSp(context, service)) }
    var fontWeight by remember { mutableIntStateOf(HookPreferences.getSbMarqueeFontWeight(context, service)) }
    var offsetYDp by remember { mutableIntStateOf(HookPreferences.getSbMarqueeOffsetYDp(context, service)) }
    var alphaPct by remember { mutableIntStateOf(HookPreferences.getSbMarqueeAlphaPct(context, service)) }
    var colorHex by remember { mutableStateOf(HookPreferences.getSbMarqueeColorHex(context, service)) }
    var hexInput by remember { mutableStateOf(colorHex) }
    var rgbMode by remember { mutableStateOf(HookPreferences.getSbMarqueeRgbMode(context, service)) }
    var rgbSpeed by remember { mutableIntStateOf(HookPreferences.getSbMarqueeRgbSpeed(context, service)) }
    var showLandscape by remember { mutableStateOf(HookPreferences.isSbMarqueeShowLandscape(context, service)) }
    var showInGame by remember { mutableStateOf(HookPreferences.isSbMarqueeShowInGame(context, service)) }

    SmallTitle(text = strings.sbMarqueeSection)
    Card(modifier = Modifier.fillMaxWidth()) {
        SwitchPreference(
            title = strings.sbMarqueeEnableTitle,
            summary = strings.sbMarqueeEnableDesc,
            checked = enabled,
            onCheckedChange = { checked ->
                enabled = checked
                HookPreferences.setSbMarqueeEnabled(context, OriginHooksApplication.currentService, checked)
            },
        )

        if (enabled) {
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Mini Live Preview
            val previewPhrases = remember(textInput) {
                textInput.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
                    .ifEmpty { listOf("OriginHooks • iQOO / vivo") }
            }
            MarqueeMiniPreview(
                phrases = previewPhrases,
                direction = direction,
                speedDp = speedDp,
                textSp = textSp,
                fontWeight = fontWeight,
                alphaPct = alphaPct,
                colorHex = colorHex,
                rgbMode = rgbMode,
                rgbSpeed = rgbSpeed,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Multi-line Text Input
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = strings.sbMarqueeTextTitle,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = strings.sbMarqueeTextHint,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                        .border(
                            width = 1.dp,
                            color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    if (textInput.isEmpty()) {
                        Text(
                            text = strings.sbMarqueeTextPlaceholder,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    BasicTextField(
                        value = textInput,
                        onValueChange = { if (it.length <= 600) textInput = it },
                        minLines = 2,
                        maxLines = 5,
                        textStyle = MiuixTheme.textStyles.body2.copy(
                            color = MiuixTheme.colorScheme.onSurface,
                        ),
                        cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    TextButton(
                        text = strings.sbSaveBtn,
                        enabled = textInput != savedText,
                        onClick = {
                            savedText = textInput
                            HookPreferences.setSbMarqueeText(
                                context,
                                OriginHooksApplication.currentService,
                                textInput,
                            )
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Direction Picker
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Text(
                    text = strings.sbMarqueeDirectionTitle,
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MarqueeChoicePill(
                        label = strings.sbMarqueeDirRtl,
                        selected = direction == HookPreferences.SB_MARQUEE_DIR_RTL,
                        onClick = {
                            direction = HookPreferences.SB_MARQUEE_DIR_RTL
                            HookPreferences.setSbMarqueeDirection(
                                context,
                                OriginHooksApplication.currentService,
                                HookPreferences.SB_MARQUEE_DIR_RTL,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MarqueeChoicePill(
                        label = strings.sbMarqueeDirLtr,
                        selected = direction == HookPreferences.SB_MARQUEE_DIR_LTR,
                        onClick = {
                            direction = HookPreferences.SB_MARQUEE_DIR_LTR
                            HookPreferences.setSbMarqueeDirection(
                                context,
                                OriginHooksApplication.currentService,
                                HookPreferences.SB_MARQUEE_DIR_LTR,
                            )
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Speed Slider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.sbMarqueeSpeedTitle,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "$speedDp dp/s",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Slider(
                    value = speedDp.toFloat(),
                    onValueChange = { raw ->
                        val next = raw.roundToInt().coerceIn(5, 150)
                        if (next != speedDp) {
                            speedDp = next
                            HookPreferences.setSbMarqueeSpeedDp(
                                context,
                                OriginHooksApplication.currentService,
                                next,
                            )
                        }
                    },
                    valueRange = 5f..150f,
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Text Size & Font Weight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.sbSubSizeTitle,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "$textSp sp",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Slider(
                    value = textSp.toFloat(),
                    onValueChange = { raw ->
                        val next = raw.roundToInt().coerceIn(8, 18)
                        if (next != textSp) {
                            textSp = next
                            HookPreferences.setSbMarqueeTextSp(
                                context,
                                OriginHooksApplication.currentService,
                                next,
                            )
                        }
                    },
                    valueRange = 8f..18f,
                    steps = 9,
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.sbFontWeightTitle,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "$fontWeight",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight(fontWeight),
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Slider(
                    value = fontWeight.toFloat(),
                    onValueChange = { raw ->
                        val next = ((raw / 100f).roundToInt() * 100).coerceIn(200, 900)
                        if (next != fontWeight) {
                            fontWeight = next
                            HookPreferences.setSbMarqueeFontWeight(
                                context,
                                OriginHooksApplication.currentService,
                                next,
                            )
                        }
                    },
                    valueRange = 200f..900f,
                    steps = 6,
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Vertical Offset Y & Opacity
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.sbMarqueeOffsetYTitle,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${if (offsetYDp > 0) "+" else ""}$offsetYDp dp",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Slider(
                    value = offsetYDp.toFloat(),
                    onValueChange = { raw ->
                        val next = raw.roundToInt().coerceIn(-16, 40)
                        if (next != offsetYDp) {
                            offsetYDp = next
                            HookPreferences.setSbMarqueeOffsetYDp(
                                context,
                                OriginHooksApplication.currentService,
                                next,
                            )
                        }
                    },
                    valueRange = -16f..40f,
                )

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.sbColorOpacityLabel,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "$alphaPct%",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Slider(
                    value = alphaPct.toFloat(),
                    onValueChange = { raw ->
                        val next = ((raw / 5f).roundToInt() * 5).coerceIn(30, 100)
                        if (next != alphaPct) {
                            alphaPct = next
                            HookPreferences.setSbMarqueeAlphaPct(
                                context,
                                OriginHooksApplication.currentService,
                                next,
                            )
                        }
                    },
                    valueRange = 30f..100f,
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            SwitchPreference(
                title = strings.sbMarqueeShowLandscapeTitle,
                summary = strings.sbMarqueeShowLandscapeDesc,
                checked = showLandscape,
                onCheckedChange = { checked ->
                    showLandscape = checked
                    HookPreferences.setSbMarqueeShowLandscape(
                        context,
                        OriginHooksApplication.currentService,
                        checked,
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            SwitchPreference(
                title = strings.sbMarqueeShowInGameTitle,
                summary = strings.sbMarqueeShowInGameDesc,
                checked = showInGame,
                onCheckedChange = { checked ->
                    showInGame = checked
                    HookPreferences.setSbMarqueeShowInGame(
                        context,
                        OriginHooksApplication.currentService,
                        checked,
                    )
                },
            )

            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

            // Color & RGB Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = strings.sbColorTitle,
                        style = MiuixTheme.textStyles.body1,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = when {
                            rgbMode == HookPreferences.SB_RGB_AUTO -> strings.sbRgbAuto
                            colorHex.isEmpty() -> strings.sbColorAuto
                            else -> colorHex
                        },
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MarqueeChoicePill(
                        label = strings.sbColorAuto,
                        selected = rgbMode == HookPreferences.SB_RGB_OFF && colorHex.isEmpty(),
                        onClick = {
                            rgbMode = HookPreferences.SB_RGB_OFF
                            colorHex = ""
                            hexInput = ""
                            HookPreferences.setSbMarqueeRgbMode(context, OriginHooksApplication.currentService, HookPreferences.SB_RGB_OFF)
                            HookPreferences.setSbMarqueeColorHex(context, OriginHooksApplication.currentService, "")
                        },
                        modifier = Modifier.weight(1f),
                    )
                    MarqueeChoicePill(
                        label = strings.sbRgbAuto,
                        selected = rgbMode == HookPreferences.SB_RGB_AUTO,
                        onClick = {
                            rgbMode = HookPreferences.SB_RGB_AUTO
                            HookPreferences.setSbMarqueeRgbMode(context, OriginHooksApplication.currentService, HookPreferences.SB_RGB_AUTO)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                if (rgbMode == HookPreferences.SB_RGB_AUTO) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.sbRgbSpeedTitle,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "$rgbSpeed/10",
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.primary,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Slider(
                        value = rgbSpeed.toFloat(),
                        onValueChange = { raw ->
                            val next = raw.roundToInt().coerceIn(1, 10)
                            if (next != rgbSpeed) {
                                rgbSpeed = next
                                HookPreferences.setSbMarqueeRgbSpeed(
                                    context,
                                    OriginHooksApplication.currentService,
                                    next,
                                )
                            }
                        },
                        valueRange = 1f..10f,
                        steps = 8,
                    )
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MARQUEE_COLOR_PRESETS.forEach { preset ->
                        val c = parseMarqueeColorOrNull(preset) ?: Color.White
                        val selected = rgbMode == HookPreferences.SB_RGB_OFF &&
                            colorHex.equals(preset, ignoreCase = true)
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) MiuixTheme.colorScheme.primary
                                    else MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                                    shape = CircleShape,
                                )
                                .padding(3.dp)
                                .clip(CircleShape)
                                .background(c)
                                .clickable {
                                    rgbMode = HookPreferences.SB_RGB_OFF
                                    colorHex = preset
                                    hexInput = preset
                                    HookPreferences.setSbMarqueeRgbMode(context, OriginHooksApplication.currentService, HookPreferences.SB_RGB_OFF)
                                    HookPreferences.setSbMarqueeColorHex(context, OriginHooksApplication.currentService, preset)
                                },
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                val parsedHex = HookPreferences.normalizeColorHex(hexInput)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MiuixTheme.colorScheme.surfaceContainerHigh)
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                                shape = RoundedCornerShape(10.dp),
                            )
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    ) {
                        if (hexInput.isEmpty()) {
                            Text(
                                text = strings.sbColorHexHint,
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        BasicTextField(
                            value = hexInput,
                            onValueChange = { if (it.length <= 9) hexInput = it },
                            singleLine = true,
                            textStyle = MiuixTheme.textStyles.body2.copy(
                                color = MiuixTheme.colorScheme.onSurface,
                            ),
                            cursorBrush = SolidColor(MiuixTheme.colorScheme.primary),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    TextButton(
                        text = strings.sbSaveBtn,
                        enabled = parsedHex.isNotEmpty() && (parsedHex != colorHex || rgbMode != HookPreferences.SB_RGB_OFF),
                        onClick = {
                            rgbMode = HookPreferences.SB_RGB_OFF
                            colorHex = parsedHex
                            hexInput = parsedHex
                            HookPreferences.setSbMarqueeRgbMode(context, OriginHooksApplication.currentService, HookPreferences.SB_RGB_OFF)
                            HookPreferences.setSbMarqueeColorHex(context, OriginHooksApplication.currentService, parsedHex)
                        },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
private fun MarqueeChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.16f)
                else MiuixTheme.colorScheme.surfaceContainerHigh,
            )
            .border(
                width = 1.dp,
                color = if (selected) MiuixTheme.colorScheme.primary
                else MiuixTheme.colorScheme.outline.copy(alpha = 0.3f),
                shape = RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun MarqueeMiniPreview(
    phrases: List<String>,
    direction: String,
    speedDp: Int,
    textSp: Int,
    fontWeight: Int,
    alphaPct: Int,
    colorHex: String,
    rgbMode: String,
    rgbSpeed: Int,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    var boxWidthPx by remember { mutableFloatStateOf(0f) }
    var textWidthPx by remember { mutableFloatStateOf(0f) }
    var phraseIdx by remember { mutableIntStateOf(0) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var rgbShiftPx by remember { mutableFloatStateOf(0f) }

    val activePhrase = phrases[phraseIdx % phrases.size]
    val liveSpeedDp by rememberUpdatedState(speedDp)
    val liveRgbMode by rememberUpdatedState(rgbMode)
    val liveRgbSpeed by rememberUpdatedState(rgbSpeed)

    LaunchedEffect(phrases, direction, boxWidthPx, textWidthPx) {
        if (boxWidthPx <= 0f || textWidthPx <= 0f) return@LaunchedEffect
        offsetX = if (direction == HookPreferences.SB_MARQUEE_DIR_LTR) -textWidthPx else boxWidthPx
        val waveLen = (boxWidthPx * 0.85f).coerceAtLeast(180f)
        var lastNs = 0L
        while (true) {
            withFrameNanos { ns ->
                val dt = if (lastNs == 0L) 0.016f else ((ns - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = ns
                val step = liveSpeedDp * density * dt
                if (direction == HookPreferences.SB_MARQUEE_DIR_LTR) {
                    offsetX += step
                    if (offsetX > boxWidthPx) {
                        phraseIdx = (phraseIdx + 1) % phrases.size
                        offsetX = -textWidthPx
                    }
                } else {
                    offsetX -= step
                    if (offsetX + textWidthPx < 0f) {
                        phraseIdx = (phraseIdx + 1) % phrases.size
                        offsetX = boxWidthPx
                    }
                }
                if (liveRgbMode == HookPreferences.SB_RGB_AUTO) {
                    val rgbStep = (10f + liveRgbSpeed * 26f) * density * dt
                    rgbShiftPx = (rgbShiftPx + rgbStep) % waveLen
                }
            }
        }
    }

    val staticColor = remember(colorHex) {
        parseMarqueeColorOrNull(colorHex) ?: Color.White
    }
    val textAlpha = (alphaPct / 100f).coerceIn(0.3f, 1f)
    val waveLen = (boxWidthPx * 0.85f).coerceAtLeast(180f)

    Box(
        modifier = modifier
            .height((textSp * 1.9f + 10f).dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF141821))
            .clipToBounds()
            .onSizeChanged { boxWidthPx = it.width.toFloat() },
        contentAlignment = Alignment.CenterStart,
    ) {
        val textStyle = if (rgbMode == HookPreferences.SB_RGB_AUTO) {
            MiuixTheme.textStyles.body2.copy(
                fontSize = textSp.sp,
                fontWeight = FontWeight(fontWeight.coerceIn(200, 900)),
                brush = Brush.linearGradient(
                    colors = MARQUEE_RAINBOW_PREVIEW,
                    start = Offset(rgbShiftPx, 0f),
                    end = Offset(rgbShiftPx + waveLen, 0f),
                    tileMode = TileMode.Repeated,
                ),
                alpha = textAlpha,
            )
        } else {
            MiuixTheme.textStyles.body2.copy(
                fontSize = textSp.sp,
                fontWeight = FontWeight(fontWeight.coerceIn(200, 900)),
                color = staticColor.copy(alpha = textAlpha),
            )
        }
        Text(
            text = activePhrase,
            style = textStyle,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier
                .wrapContentWidth(unbounded = true, align = Alignment.Start)
                .onSizeChanged { textWidthPx = it.width.toFloat() }
                .graphicsLayer { translationX = offsetX },
        )
    }
}

private fun parseMarqueeColorOrNull(hex: String): Color? {
    val clean = HookPreferences.normalizeColorHex(hex)
    if (clean.isEmpty()) return null
    return runCatching { Color(android.graphics.Color.parseColor(clean)) }.getOrNull()
}
