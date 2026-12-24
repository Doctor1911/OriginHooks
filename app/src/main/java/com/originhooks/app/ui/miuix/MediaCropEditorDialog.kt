package com.originhooks.app.ui.miuix

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.originhooks.app.model.DynamicVideoEngine
import com.originhooks.app.theme.ThemeMediaStorage
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.TextButton
import com.originhooks.app.ui.theme.MediaSurfaceLayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Interactive non-destructive wallpaper / hero banner crop & framing dialog.
 * Supports 1-finger pan, 2-finger pinch-to-zoom, quick alignment presets, and fine sliders
 * across static photos, animated GIF/WebP, and dynamic MP4/WebM videos.
 */
@Composable
fun MediaCropEditorDialog(
    title: String,
    isHeroBanner: Boolean,
    imagePath: String,
    dynamicPath: String,
    videoEngine: DynamicVideoEngine,
    updatedAt: Long,
    initialFocusX: Float,
    initialFocusY: Float,
    initialZoomPercent: Int,
    onDismiss: () -> Unit,
    onConfirm: (focusX: Float, focusY: Float, zoomPercent: Int) -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val config = LocalConfiguration.current

    var focusX by remember(initialFocusX) { mutableFloatStateOf(initialFocusX.coerceIn(-1f, 1f)) }
    var focusY by remember(initialFocusY) { mutableFloatStateOf(initialFocusY.coerceIn(-1f, 1f)) }
    var zoom by remember(initialZoomPercent) {
        mutableFloatStateOf(initialZoomPercent.coerceIn(100, 250) / 100f)
    }

    var mediaWidth by remember(imagePath, dynamicPath, updatedAt) { mutableIntStateOf(0) }
    var mediaHeight by remember(imagePath, dynamicPath, updatedAt) { mutableIntStateOf(0) }
    var frameSizePx by remember { mutableStateOf(IntSize.Zero) }

    LaunchedEffect(imagePath, dynamicPath, updatedAt) {
        val dims = withContext(Dispatchers.IO) {
            val file = ThemeMediaStorage.resolveMediaFile(context, dynamicPath)
                ?: ThemeMediaStorage.resolveMediaFile(context, imagePath)
                ?: return@withContext 0 to 0
            if (ThemeMediaStorage.isVideoFile(file.name)) {
                val retriever = MediaMetadataRetriever()
                try {
                    retriever.setDataSource(file.absolutePath)
                    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                    if (rot == 90 || rot == 270) h to w else w to h
                } catch (_: Throwable) {
                    0 to 0
                } finally {
                    runCatching { retriever.release() }
                }
            } else {
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching { BitmapFactory.decodeFile(file.absolutePath, opts) }
                opts.outWidth.coerceAtLeast(0) to opts.outHeight.coerceAtLeast(0)
            }
        }
        mediaWidth = dims.first
        mediaHeight = dims.second
    }

    val targetAspect = remember(isHeroBanner, config.screenWidthDp, config.screenHeightDp) {
        if (isHeroBanner) {
            2.35f
        } else {
            val w = config.screenWidthDp.coerceAtLeast(320).toFloat()
            val h = config.screenHeightDp.coerceAtLeast(600).toFloat()
            (w / h).coerceIn(0.42f, 0.65f)
        }
    }

    val zoomPercent = (zoom * 100f).roundToInt().coerceIn(100, 250)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(MiuixTheme.colorScheme.background)
                .border(
                    width = 1.dp,
                    color = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f),
                    shape = RoundedCornerShape(26.dp),
                ),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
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
                    Text(
                        text = String.format(Locale.US, "%.2fx", zoom),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                    )
                }

                Text(
                    text = strings.tsCropHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )

                // Interactive Aspect-Matched Crop & Pan Canvas
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val frameModifier = if (isHeroBanner) {
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(targetAspect)
                    } else {
                        Modifier
                            .heightIn(max = 300.dp)
                            .widthIn(max = 220.dp)
                            .aspectRatio(targetAspect)
                    }

                    Box(
                        modifier = frameModifier
                            .clip(RoundedCornerShape(if (isHeroBanner) 20.dp else 22.dp))
                            .background(Color(0xFF101116))
                            .border(
                                width = 1.5.dp,
                                color = MiuixTheme.colorScheme.primary.copy(alpha = 0.75f),
                                shape = RoundedCornerShape(if (isHeroBanner) 20.dp else 22.dp),
                            )
                            .onSizeChanged { frameSizePx = it }
                            .pointerInput(mediaWidth, mediaHeight, frameSizePx) {
                                detectTransformGestures { _, pan, zoomChange, _ ->
                                    val nextZoom = (zoom * zoomChange).coerceIn(1.0f, 2.5f)
                                    val vw = frameSizePx.width.toFloat().coerceAtLeast(1f)
                                    val vh = frameSizePx.height.toFloat().coerceAtLeast(1f)
                                    val viewRatio = vw / vh
                                    val mediaRatio = if (mediaWidth > 0 && mediaHeight > 0) {
                                        mediaWidth.toFloat() / mediaHeight.toFloat()
                                    } else {
                                        viewRatio
                                    }
                                    val baseScaleX = if (mediaRatio > viewRatio) mediaRatio / viewRatio else 1f
                                    val baseScaleY = if (mediaRatio > viewRatio) 1f else viewRatio / mediaRatio
                                    val overflowX = (baseScaleX * nextZoom - 1f) * vw
                                    val overflowY = (baseScaleY * nextZoom - 1f) * vh
                                    zoom = nextZoom
                                    if (overflowX > 4f) {
                                        focusX = (focusX - (pan.x * 2f) / overflowX).coerceIn(-1f, 1f)
                                    } else if (mediaWidth == 0) {
                                        focusX = (focusX - pan.x / (vw * 0.5f)).coerceIn(-1f, 1f)
                                    }
                                    if (overflowY > 4f) {
                                        focusY = (focusY - (pan.y * 2f) / overflowY).coerceIn(-1f, 1f)
                                    } else if (mediaHeight == 0) {
                                        focusY = (focusY - pan.y / (vh * 0.5f)).coerceIn(-1f, 1f)
                                    }
                                }
                            },
                    ) {
                        MediaSurfaceLayer(
                            imagePath = imagePath,
                            dynamicPath = dynamicPath,
                            blurPercent = 0,
                            scrimPercent = 0,
                            muted = true,
                            speedPercent = 100,
                            videoEngine = videoEngine,
                            paused = false,
                            updatedAt = updatedAt,
                            focusX = focusX,
                            focusY = focusY,
                            zoomPercent = zoomPercent,
                            modifier = Modifier.fillMaxSize(),
                        )

                        // Subtle Rule-of-Thirds Crop Grid Overlay
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val lineColor = Color.White.copy(alpha = 0.28f)
                            val strokePx = 1.dp.toPx()
                            val x1 = size.width / 3f
                            val x2 = size.width * 2f / 3f
                            val y1 = size.height / 3f
                            val y2 = size.height * 2f / 3f
                            drawLine(lineColor, Offset(x1, 0f), Offset(x1, size.height), strokeWidth = strokePx)
                            drawLine(lineColor, Offset(x2, 0f), Offset(x2, size.height), strokeWidth = strokePx)
                            drawLine(lineColor, Offset(0f, y1), Offset(size.width, y1), strokeWidth = strokePx)
                            drawLine(lineColor, Offset(0f, y2), Offset(size.width, y2), strokeWidth = strokePx)
                        }
                    }
                }

                // Quick 1-Tap Framing Presets
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CropPresetChip(
                        label = strings.tsCropPresetLeft,
                        selected = focusX <= -0.95f,
                        onClick = { focusX = -1f },
                    )
                    CropPresetChip(
                        label = strings.tsCropPresetCenter,
                        selected = focusX in -0.05f..0.05f && focusY in -0.05f..0.05f,
                        onClick = {
                            focusX = 0f
                            focusY = 0f
                        },
                    )
                    CropPresetChip(
                        label = strings.tsCropPresetRight,
                        selected = focusX >= 0.95f,
                        onClick = { focusX = 1f },
                    )
                    CropPresetChip(
                        label = strings.tsCropPresetTop,
                        selected = focusY <= -0.95f,
                        onClick = { focusY = -1f },
                    )
                    CropPresetChip(
                        label = strings.tsCropPresetBottom,
                        selected = focusY >= 0.95f,
                        onClick = { focusY = 1f },
                    )
                }

                // Zoom Slider (100% - 250%)
                CropSliderRow(
                    label = strings.tsCropZoomLabel,
                    valueText = "$zoomPercent%",
                    value = zoom,
                    valueRange = 1.0f..2.5f,
                    onValueChange = { zoom = it.coerceIn(1.0f, 2.5f) },
                )

                // Horizontal Position Slider (-100% .. +100%)
                CropSliderRow(
                    label = strings.tsCropPosXLabel,
                    valueText = "${(focusX * 100f).roundToInt()}%",
                    value = focusX,
                    valueRange = -1f..1f,
                    onValueChange = { focusX = it.coerceIn(-1f, 1f) },
                )

                // Vertical Position Slider (-100% .. +100%)
                CropSliderRow(
                    label = strings.tsCropPosYLabel,
                    valueText = "${(focusY * 100f).roundToInt()}%",
                    value = focusY,
                    valueRange = -1f..1f,
                    onValueChange = { focusY = it.coerceIn(-1f, 1f) },
                )

                Spacer(Modifier.height(2.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = strings.themeStudioResetBtn,
                        onClick = {
                            focusX = 0f
                            focusY = 0f
                            zoom = 1.0f
                        },
                        colors = ButtonDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.cancel,
                        onClick = onDismiss,
                        colors = ButtonDefaults.textButtonColors(),
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.applyNow,
                        onClick = { onConfirm(focusX, focusY, zoomPercent) },
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
        }
    }
}

@Composable
private fun CropPresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(
                if (selected) {
                    MiuixTheme.colorScheme.primary
                } else {
                    MiuixTheme.colorScheme.secondaryContainer
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = if (selected) {
                MiuixTheme.colorScheme.onPrimary
            } else {
                MiuixTheme.colorScheme.onSurface
            },
        )
    }
}

@Composable
private fun CropSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = valueText,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.primary,
            )
        }
        Spacer(Modifier.height(2.dp))
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
        )
    }
}
