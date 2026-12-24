package com.originhooks.app.ui.miuix

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.originhooks.app.data.HookPreferences
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun HsvColorPickerDialog(
    title: String,
    initialHex: String,
    opacityLabel: String,
    autoLabel: String,
    cancelLabel: String,
    confirmLabel: String,
    onSelectAuto: () -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val initialState = remember(initialHex) {
        val clean = HookPreferences.normalizeColorHex(initialHex)
        val parsed = if (clean.isNotEmpty()) {
            runCatching { AndroidColor.parseColor(clean) }.getOrDefault(AndroidColor.WHITE)
        } else {
            AndroidColor.WHITE
        }
        val hsv = FloatArray(3)
        AndroidColor.colorToHSV(parsed, hsv)
        val alpha = AndroidColor.alpha(parsed) / 255f
        floatArrayOf(hsv[0], hsv[1], hsv[2], alpha)
    }

    var hue by remember { mutableFloatStateOf(initialState[0].coerceIn(0f, 360f)) }
    var sat by remember { mutableFloatStateOf(initialState[1].coerceIn(0f, 1f)) }
    var value by remember { mutableFloatStateOf(initialState[2].coerceIn(0f, 1f)) }
    var alpha by remember { mutableFloatStateOf(initialState[3].coerceIn(0f, 1f)) }

    val alphaInt = (alpha * 255f).roundToInt().coerceIn(0, 255)
    val selectedArgb = AndroidColor.HSVToColor(alphaInt, floatArrayOf(hue, sat, value))
    val selectedRgb = AndroidColor.HSVToColor(255, floatArrayOf(hue, sat, value))
    val selectedComposeColor = Color(selectedArgb)
    val previewRgbColor = Color(selectedRgb)
    val rgbHex = String.format(Locale.US, "#%06X", selectedRgb and 0xFFFFFF)
    val fullHex = if (alphaInt == 255) {
        rgbHex
    } else {
        String.format(Locale.US, "#%02X%06X", alphaInt, selectedRgb and 0xFFFFFF)
    }
    val bannerTextColor = if (previewRgbColor.luminance() > 0.52f) Color(0xFF111827) else Color.White

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            cornerRadius = 22.dp,
            colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.background),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MiuixTheme.textStyles.title4,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    TextButton(
                        text = autoLabel,
                        onClick = onSelectAuto,
                    )
                }

                Spacer(Modifier.height(10.dp))

                // Live HEX + Alpha preview bar (mirrors reference picker)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(42.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(selectedComposeColor)
                        .border(
                            width = 1.dp,
                            color = MiuixTheme.colorScheme.outline.copy(alpha = 0.35f),
                            shape = RoundedCornerShape(10.dp),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$rgbHex  •  $alphaInt",
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.SemiBold,
                        color = if (alpha < 0.35f) MiuixTheme.colorScheme.onSurface else bannerTextColor,
                        textAlign = TextAlign.Center,
                    )
                }

                Spacer(Modifier.height(14.dp))

                // 2D Saturation-Value Square + Vertical Rainbow Hue Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(236.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Saturation / Value 2D Canvas
                    val pureHueColor = Color(AndroidColor.HSVToColor(floatArrayOf(hue, 1f, 1f)))
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(10.dp),
                            ),
                    ) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        sat = (offset.x / size.width).coerceIn(0f, 1f)
                                        value = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        sat = (change.position.x / size.width).coerceIn(0f, 1f)
                                        value = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                                    }
                                },
                        ) {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    colors = listOf(Color.White, pureHueColor),
                                ),
                            )
                            drawRect(
                                brush = Brush.verticalGradient(
                                    colors = listOf(Color.Transparent, Color.Black),
                                ),
                            )
                            val cx = (sat * size.width).coerceIn(0f, size.width)
                            val cy = ((1f - value) * size.height).coerceIn(0f, size.height)
                            drawCircle(
                                color = Color.Black,
                                radius = 10.dp.toPx(),
                                center = Offset(cx, cy),
                                style = Stroke(width = 3.dp.toPx()),
                            )
                            drawCircle(
                                color = Color.White,
                                radius = 8.dp.toPx(),
                                center = Offset(cx, cy),
                                style = Stroke(width = 2.dp.toPx()),
                            )
                        }
                    }

                    // Vertical Hue Rainbow Bar
                    Box(
                        modifier = Modifier
                            .width(34.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(10.dp))
                            .border(
                                width = 1.dp,
                                color = MiuixTheme.colorScheme.outline.copy(alpha = 0.3f),
                                shape = RoundedCornerShape(10.dp),
                            ),
                    ) {
                        val rainbow = remember {
                            listOf(
                                Color(0xFFFF0000),
                                Color(0xFFFF00FF),
                                Color(0xFF0000FF),
                                Color(0xFF00FFFF),
                                Color(0xFF00FF00),
                                Color(0xFFFFFF00),
                                Color(0xFFFF0000),
                            )
                        }
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(Unit) {
                                    detectTapGestures { offset ->
                                        val frac = (1f - offset.y / size.height).coerceIn(0f, 1f)
                                        hue = (frac * 360f).coerceIn(0f, 360f)
                                    }
                                }
                                .pointerInput(Unit) {
                                    detectDragGestures { change, _ ->
                                        change.consume()
                                        val frac = (1f - change.position.y / size.height).coerceIn(0f, 1f)
                                        hue = (frac * 360f).coerceIn(0f, 360f)
                                    }
                                },
                        ) {
                            drawRect(brush = Brush.verticalGradient(colors = rainbow))
                            val yPos = ((1f - (hue / 360f)) * size.height)
                                .coerceIn(4.dp.toPx(), size.height - 4.dp.toPx())
                            drawRoundRect(
                                color = Color.Black,
                                topLeft = Offset(2.dp.toPx(), yPos - 6.dp.toPx()),
                                size = Size(size.width - 4.dp.toPx(), 12.dp.toPx()),
                                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
                                style = Stroke(width = 2.5.dp.toPx()),
                            )
                            drawRoundRect(
                                color = Color.White,
                                topLeft = Offset(4.dp.toPx(), yPos - 4.5.dp.toPx()),
                                size = Size(size.width - 8.dp.toPx(), 9.dp.toPx()),
                                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                                style = Stroke(width = 1.5.dp.toPx()),
                            )
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                // Opacity / Alpha Slider
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = opacityLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${(alpha * 100f).roundToInt()}%",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Slider(
                    value = alpha,
                    onValueChange = { alpha = it.coerceIn(0.15f, 1f) },
                    valueRange = 0.15f..1f,
                )

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                ) {
                    TextButton(
                        text = cancelLabel,
                        onClick = onDismiss,
                    )
                    TextButton(
                        text = confirmLabel,
                        onClick = { onConfirm(fullHex) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}
