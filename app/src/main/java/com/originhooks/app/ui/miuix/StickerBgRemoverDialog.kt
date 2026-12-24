package com.originhooks.app.ui.miuix

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.originhooks.app.model.HomeCardSticker
import com.originhooks.app.theme.ThemeMediaStorage
import com.originhooks.app.touchdot.TouchDotBgRemover
import com.originhooks.app.ui.LocalAppStrings
import com.originhooks.app.ui.adaptive.Slider
import com.originhooks.app.ui.adaptive.TextButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Interactive background remover dialog for Home Card Stickers, reusing the exact
 * flood-fill + interior tap-seed + 1px anti-alias feathering engine from TouchDot.
 */
@Composable
fun StickerBgRemoverDialog(
    sticker: HomeCardSticker,
    onDismiss: () -> Unit,
    onApplyProcessed: (
        newPngPath: String,
        originalSourcePath: String,
        tolerance: Int,
        seeds: String,
    ) -> Unit,
    onRestoreOriginal: (originalSourcePath: String) -> Unit,
) {
    val context = LocalContext.current
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    val sourcePath = remember(sticker.id, sticker.fileName, sticker.originalFileName) {
        sticker.originalFileName.ifBlank { sticker.fileName }
    }
    var sourceBmp by remember(sourcePath) { mutableStateOf<Bitmap?>(null) }
    var previewBmp by remember(sourcePath) { mutableStateOf<Bitmap?>(null) }
    var tolerance by remember(sticker.id) { mutableIntStateOf(sticker.bgTolerance.coerceIn(5, 110)) }
    var seeds by remember(sticker.id) { mutableStateOf(sticker.bgExtraSeeds) }
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(sourcePath) {
        sourceBmp = withContext(Dispatchers.IO) {
            val file = ThemeMediaStorage.resolveMediaFile(context, sourcePath) ?: return@withContext null
            decodeStickerBitmapForRemoval(file, maxSide = 768)
        }
    }

    LaunchedEffect(sourceBmp, tolerance, seeds) {
        val src = sourceBmp ?: return@LaunchedEffect
        previewBmp = withContext(Dispatchers.Default) {
            TouchDotBgRemover.removeBackground(src, tolerance, seeds) ?: src
        }
    }

    val checkerColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.25f)
    val accent = MiuixTheme.colorScheme.primary

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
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
                Text(
                    text = strings.tsStickerRemoveBgBtn,
                    style = MiuixTheme.textStyles.title4,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )

                Text(
                    text = strings.tdBgSeedsDialogHint,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )

                // Checkerboard Interactive Cutout Preview (aspect-matched for exact tap coordinates)
                val displayBmp = previewBmp ?: sourceBmp
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmpAspect = if (displayBmp != null && displayBmp.width > 0 && displayBmp.height > 0) {
                        (displayBmp.width.toFloat() / displayBmp.height.toFloat()).coerceIn(0.45f, 2.2f)
                    } else {
                        1f
                    }
                    Box(
                        modifier = Modifier
                            .heightIn(max = 260.dp)
                            .aspectRatio(bmpAspect)
                            .clip(RoundedCornerShape(16.dp))
                            .border(
                                width = 1.5.dp,
                                color = accent.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(16.dp),
                            )
                            .pointerInput(seeds) {
                                detectTapGestures { offset ->
                                    if (size.width <= 0 || size.height <= 0) return@detectTapGestures
                                    val nx = (offset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val ny = (offset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    val entry = String.format(Locale.US, "%.3f,%.3f", nx, ny)
                                    seeds = if (seeds.isBlank()) entry else "$seeds;$entry"
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cell = 12.dp.toPx()
                            val cols = (size.width / cell).toInt() + 1
                            val rows = (size.height / cell).toInt() + 1
                            for (r in 0 until rows) {
                                for (c in 0 until cols) {
                                    if ((r + c) % 2 == 0) {
                                        drawRect(
                                            color = checkerColor,
                                            topLeft = Offset(c * cell, r * cell),
                                            size = Size(cell, cell),
                                        )
                                    }
                                }
                            }
                        }

                        if (displayBmp != null && !displayBmp.isRecycled) {
                            Image(
                                bitmap = displayBmp.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }

                        // Subtle markers for user-tapped interior seed points
                        val parsedSeeds = remember(seeds) { TouchDotBgRemover.parseSeeds(seeds) }
                        if (parsedSeeds.size >= 2) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                var i = 0
                                val radius = 4.dp.toPx()
                                while (i + 1 < parsedSeeds.size) {
                                    val cx = parsedSeeds[i] * size.width
                                    val cy = parsedSeeds[i + 1] * size.height
                                    drawCircle(Color.White, radius + 1.5.dp.toPx(), Offset(cx, cy))
                                    drawCircle(accent, radius, Offset(cx, cy))
                                    i += 2
                                }
                            }
                        }
                    }
                }

                // Tolerance Slider (5..110)
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = strings.tdBgToleranceLabel,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "$tolerance",
                            style = MiuixTheme.textStyles.body2,
                            fontWeight = FontWeight.SemiBold,
                            color = accent,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Slider(
                        value = tolerance.toFloat(),
                        onValueChange = { tolerance = it.roundToInt().coerceIn(5, 110) },
                        valueRange = 5f..110f,
                    )
                }

                // Undo / Clear tapped interior seed points
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = strings.tdBgUndoSeed,
                        onClick = {
                            val parts = seeds.split(';').filter { it.isNotBlank() }
                            seeds = if (parts.size <= 1) "" else parts.dropLast(1).joinToString(";")
                        },
                        enabled = seeds.isNotBlank() && !saving,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.tdBgClearSeeds,
                        onClick = { seeds = "" },
                        enabled = seeds.isNotBlank() && !saving,
                        modifier = Modifier.weight(1f),
                    )
                }

                // Optional restore original background button when sticker was previously cut out
                if (sticker.bgRemoved && sticker.originalFileName.isNotBlank()) {
                    TextButton(
                        text = strings.tsStickerRestoreBgBtn,
                        enabled = !saving,
                        onClick = { onRestoreOriginal(sticker.originalFileName) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                // Cancel / Apply buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TextButton(
                        text = strings.cancel,
                        enabled = !saving,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        text = strings.applyNow,
                        enabled = displayBmp != null && !saving,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                        onClick = {
                            val bmpToSave = previewBmp ?: sourceBmp ?: return@TextButton
                            saving = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    ThemeMediaStorage.saveProcessedStickerPng(
                                        context = context,
                                        bitmap = bmpToSave,
                                        replacePreviousPath = if (sticker.bgRemoved && sticker.fileName != sourcePath) {
                                            sticker.fileName
                                        } else {
                                            null
                                        },
                                    )
                                }
                                saving = false
                                res.onSuccess { newPath ->
                                    onApplyProcessed(newPath, sourcePath, tolerance, seeds)
                                }
                            }
                        },
                        modifier = Modifier.weight(1.2f),
                    )
                }
            }
        }
    }
}

private fun decodeStickerBitmapForRemoval(file: File, maxSide: Int): Bitmap? {
    return runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(file)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                decoder.isMutableRequired = true
                val w = info.size.width
                val h = info.size.height
                val longest = max(w, h)
                if (longest > maxSide && longest > 0) {
                    val scale = maxSide.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        (w * scale).roundToInt().coerceAtLeast(1),
                        (h * scale).roundToInt().coerceAtLeast(1),
                    )
                }
            }
        } else {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            var sample = 1
            while (max(opts.outWidth / sample, opts.outHeight / sample) > maxSide) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
                inMutable = true
            }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }
    }.getOrNull()
}
