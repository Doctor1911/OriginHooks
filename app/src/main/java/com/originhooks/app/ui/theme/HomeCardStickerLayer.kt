package com.originhooks.app.ui.theme

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.originhooks.app.model.HomeCardSticker
import com.originhooks.app.theme.ThemeMediaStorage
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Renders normalized-coordinate PNG/WebP/GIF stickers over the Home Hero Card.
 * When [editable] is true (inside Theme Studio), users can tap to select, drag to move,
 * and two-finger pinch/rotate stickers directly on the live preview stage.
 */
@Composable
fun HomeCardStickerLayer(
    stickers: List<HomeCardSticker>,
    editable: Boolean = false,
    selectedStickerId: String? = null,
    onSelectSticker: (String?) -> Unit = {},
    onUpdateSticker: (HomeCardSticker) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    if (stickers.isEmpty()) return
    val context = LocalContext.current
    val density = LocalDensity.current
    val imageLoader = remember(context) { ThemeMediaStorage.imageLoader(context) }
    val accent = MiuixTheme.colorScheme.primary

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (editable) {
                    Modifier.pointerInput(Unit) {
                        detectTapGestures { onSelectSticker(null) }
                    }
                } else {
                    Modifier
                },
            ),
    ) {
        val boxWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val boxHeightPx = constraints.maxHeight.toFloat().coerceAtLeast(1f)
        val baseSizeDp = with(density) {
            (min(boxWidthPx, boxHeightPx) * 0.48f).toDp().coerceIn(48.dp, 112.dp)
        }

        stickers.forEach { sticker ->
            val file = remember(sticker.fileName) {
                ThemeMediaStorage.resolveMediaFile(context, sticker.fileName)
            } ?: return@forEach

            val latestSticker by rememberUpdatedState(sticker)
            val isSelected = editable && selectedStickerId == sticker.id
            val displaySizeDp = baseSizeDp * sticker.scale.coerceIn(0.3f, 2.5f)
            val displaySizePx = with(density) { displaySizeDp.toPx() }
            val offsetX = (sticker.xPercent.coerceIn(0.05f, 0.95f) * boxWidthPx - displaySizePx / 2f).roundToInt()
            val offsetY = (sticker.yPercent.coerceIn(0.05f, 0.95f) * boxHeightPx - displaySizePx / 2f).roundToInt()

            val request = remember(file.absolutePath) {
                ImageRequest.Builder(context)
                    .data(file)
                    .build()
            }

            Box(
                modifier = Modifier
                    .offset { IntOffset(offsetX, offsetY) }
                    .size(displaySizeDp)
                    .then(
                        if (editable) {
                            Modifier
                                .pointerInput(sticker.id) {
                                    detectTapGestures {
                                        onSelectSticker(latestSticker.id)
                                    }
                                }
                                .pointerInput(sticker.id, boxWidthPx, boxHeightPx) {
                                    detectTransformGestures { _, pan, zoom, rotateChange ->
                                        val cur = latestSticker
                                        onSelectSticker(cur.id)
                                        val nextX = (cur.xPercent + pan.x / boxWidthPx).coerceIn(0.05f, 0.95f)
                                        val nextY = (cur.yPercent + pan.y / boxHeightPx).coerceIn(0.05f, 0.95f)
                                        val nextScale = (cur.scale * zoom).coerceIn(0.3f, 2.5f)
                                        var nextRot = cur.rotation + rotateChange
                                        while (nextRot > 180f) nextRot -= 360f
                                        while (nextRot < -180f) nextRot += 360f
                                        onUpdateSticker(
                                            cur.copy(
                                                xPercent = nextX,
                                                yPercent = nextY,
                                                scale = nextScale,
                                                rotation = nextRot,
                                            ),
                                        )
                                    }
                                }
                        } else {
                            Modifier
                        },
                    )
                    .graphicsLayer {
                        rotationZ = sticker.rotation
                        alpha = sticker.alpha.coerceIn(0.2f, 1f)
                    }
                    .then(
                        if (isSelected) {
                            Modifier.border(
                                width = 2.dp,
                                color = accent,
                                shape = RoundedCornerShape(10.dp),
                            )
                        } else if (editable) {
                            Modifier.border(
                                width = 1.dp,
                                color = Color.White.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(10.dp),
                            )
                        } else {
                            Modifier
                        },
                    ),
            ) {
                AsyncImage(
                    model = request,
                    imageLoader = imageLoader,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
