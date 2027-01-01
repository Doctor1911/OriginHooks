package com.originhooks.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.originhooks.app.ui.LocalAppStrings
import kotlin.math.PI
import kotlin.math.sin

private val HANOI_RING_COLORS = listOf(
    Color(0xFFEC4899),
    Color(0xFFF97316),
    Color(0xFFFACC15),
    Color(0xFF4ADE80),
    Color(0xFF38BDF8),
    Color(0xFF818CF8),
    Color(0xFFC084FC),
)

private fun initialHanoiPegs(ringCount: Int): Array<IntArray> {
    val first = IntArray(ringCount) { ringCount - it }
    return arrayOf(first, IntArray(0), IntArray(0))
}

private data class HanoiFlight(
    val nonce: Int,
    val diskVal: Int,
    val fromPeg: Int,
    val toPeg: Int,
    val toSlotIdx: Int,
)

private fun DrawScope.drawHanoiRing(
    cx: Float,
    topY: Float,
    diskW: Float,
    ringH: Float,
    color: Color,
    glowAlpha: Float,
) {
    if (glowAlpha > 0.01f) {
        drawRoundRect(
            color = color.copy(alpha = 0.28f * glowAlpha),
            topLeft = Offset(cx - diskW * 0.5f - 5f, topY - 5f),
            size = Size(diskW + 10f, ringH + 10f),
            cornerRadius = CornerRadius(ringH * 0.58f, ringH * 0.58f),
        )
    }
    drawRoundRect(
        color = color,
        topLeft = Offset(cx - diskW * 0.5f, topY),
        size = Size(diskW, ringH),
        cornerRadius = CornerRadius(ringH * 0.48f, ringH * 0.48f),
    )
    drawRoundRect(
        color = Color.White.copy(alpha = 0.22f),
        topLeft = Offset(cx - diskW * 0.40f, topY + ringH * 0.16f),
        size = Size(diskW * 0.80f, ringH * 0.22f),
        cornerRadius = CornerRadius(ringH * 0.2f, ringH * 0.2f),
    )
}

@Composable
fun HanoiGamePlayfield(
    ringCount: Int,
    restartNonce: Int,
    onMovesChanged: (Int) -> Unit,
    onWin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val safeRings = ringCount.coerceIn(3, 7)
    val optimalMoves = (1 shl safeRings) - 1

    var pegs by remember(safeRings, restartNonce) { mutableStateOf(initialHanoiPegs(safeRings)) }
    var selectedPeg by remember(safeRings, restartNonce) { mutableIntStateOf(-1) }
    var lastSelectedPeg by remember(safeRings, restartNonce) { mutableIntStateOf(-1) }
    var errorPeg by remember(safeRings, restartNonce) { mutableIntStateOf(-1) }
    var errorNonce by remember(safeRings, restartNonce) { mutableIntStateOf(0) }
    var moves by remember(safeRings, restartNonce) { mutableIntStateOf(0) }
    var won by remember(safeRings, restartNonce) { mutableStateOf(false) }
    var flight by remember(safeRings, restartNonce) { mutableStateOf<HanoiFlight?>(null) }
    var flightNonce by remember(safeRings, restartNonce) { mutableIntStateOf(0) }
    var animatedFlightNonce by remember(safeRings, restartNonce) { mutableIntStateOf(0) }
    var animatedLiftPeg by remember(safeRings, restartNonce) { mutableIntStateOf(-1) }

    val liftAnim = remember(safeRings, restartNonce) { Animatable(0f) }
    val flightAnim = remember(safeRings, restartNonce) { Animatable(1f) }
    val shakeAnim = remember(safeRings, restartNonce) { Animatable(0f) }

    LaunchedEffect(safeRings, restartNonce) {
        onMovesChanged(0)
        liftAnim.snapTo(0f)
        flightAnim.snapTo(1f)
        shakeAnim.snapTo(0f)
    }

    LaunchedEffect(selectedPeg) {
        if (selectedPeg >= 0) {
            lastSelectedPeg = selectedPeg
            liftAnim.snapTo(0f)
            animatedLiftPeg = selectedPeg
            liftAnim.animateTo(1f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
        } else {
            liftAnim.animateTo(0f, tween(durationMillis = 120, easing = FastOutSlowInEasing))
            if (selectedPeg < 0) {
                lastSelectedPeg = -1
                animatedLiftPeg = -1
            }
        }
    }

    LaunchedEffect(flight?.nonce) {
        val active = flight ?: return@LaunchedEffect
        flightAnim.snapTo(0f)
        animatedFlightNonce = active.nonce
        flightAnim.animateTo(1f, tween(durationMillis = 220, easing = FastOutSlowInEasing))
        if (flight?.nonce == active.nonce) {
            flight = null
        }
    }

    LaunchedEffect(errorNonce) {
        if (errorNonce <= 0) return@LaunchedEffect
        shakeAnim.snapTo(0f)
        shakeAnim.animateTo(1f, tween(durationMillis = 280, easing = LinearEasing))
        errorPeg = -1
        shakeAnim.snapTo(0f)
    }

    fun resetGame() {
        pegs = initialHanoiPegs(safeRings)
        selectedPeg = -1
        lastSelectedPeg = -1
        errorPeg = -1
        moves = 0
        won = false
        flight = null
        onMovesChanged(0)
    }

    fun onTapPeg(pegIdx: Int) {
        if (won) return
        if (selectedPeg < 0) {
            if (pegs[pegIdx].isNotEmpty()) {
                // Cancel any lingering flight so tapping feels instantaneous
                flight = null
                selectedPeg = pegIdx
            }
            return
        }
        if (selectedPeg == pegIdx) {
            selectedPeg = -1
            return
        }
        val src = pegs[selectedPeg]
        val dst = pegs[pegIdx]
        if (src.isEmpty()) {
            selectedPeg = -1
            return
        }
        val disk = src[src.size - 1]
        if (dst.isNotEmpty() && dst[dst.size - 1] < disk) {
            errorPeg = pegIdx
            errorNonce++
            return
        }
        val fromPeg = selectedPeg
        val nextPegs = Array(3) { i ->
            when (i) {
                fromPeg -> src.copyOf(src.size - 1)
                pegIdx -> IntArray(dst.size + 1) { k -> if (k < dst.size) dst[k] else disk }
                else -> pegs[i]
            }
        }
        pegs = nextPegs
        selectedPeg = -1
        lastSelectedPeg = -1
        flightNonce++
        flight = HanoiFlight(
            nonce = flightNonce,
            diskVal = disk,
            fromPeg = fromPeg,
            toPeg = pegIdx,
            toSlotIdx = dst.size,
        )
        moves += 1
        onMovesChanged(moves)
        if (nextPegs[2].size == safeRings) {
            won = true
            onWin(moves)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.06f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF161923))
                .border(1.dp, OriginMiniGame.HANOI.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val baseY = h * 0.86f
                val baseH = h * 0.045f
                val pegTopY = h * 0.25f
                val pegW = w * 0.022f
                val slotW = w / 3f

                drawRoundRect(
                    color = Color(0xFF2B3142),
                    topLeft = Offset(w * 0.05f, baseY),
                    size = Size(w * 0.90f, baseH),
                    cornerRadius = CornerRadius(baseH * 0.5f, baseH * 0.5f),
                )

                val maxRingH = ((baseY - pegTopY - h * 0.06f) / 7.5f).coerceAtMost(h * 0.088f)
                val ringGap = maxRingH * 0.14f
                val minDiskW = slotW * 0.30f
                val maxDiskW = slotW * 0.86f
                val hoverTopY = pegTopY - maxRingH * 1.45f

                val activeFlight = flight
                val flightT = when {
                    activeFlight == null -> 1f
                    animatedFlightNonce == activeFlight.nonce -> flightAnim.value
                    else -> 0f
                }
                val liftT = if (selectedPeg >= 0 && animatedLiftPeg != selectedPeg) 0f else liftAnim.value
                val shakePhase = shakeAnim.value
                val shakeOffset = if (errorPeg >= 0 && shakePhase > 0f) {
                    sin(shakePhase * 4f * PI).toFloat() * (1f - shakePhase) * 14f
                } else {
                    0f
                }

                for (p in 0 until 3) {
                    val cx = slotW * (p + 0.5f)
                    val isSelected = selectedPeg == p
                    val isError = errorPeg == p
                    val isTarget = p == 2

                    if (isSelected || isError) {
                        val tint = if (isError) Color(0xFFEF5350) else OriginMiniGame.HANOI.accent
                        drawRoundRect(
                            color = tint.copy(alpha = if (isError) 0.18f else 0.10f * liftT.coerceAtLeast(0.3f)),
                            topLeft = Offset(p * slotW + 8f, h * 0.05f),
                            size = Size(slotW - 16f, baseY - h * 0.05f),
                            cornerRadius = CornerRadius(14f, 14f),
                        )
                    }

                    val rodColor = when {
                        isError -> Color(0xFFEF5350)
                        isSelected -> OriginMiniGame.HANOI.accent
                        isTarget -> OriginMiniGame.HANOI.accent.copy(alpha = 0.55f)
                        else -> Color(0xFF434C63)
                    }
                    drawRoundRect(
                        color = rodColor,
                        topLeft = Offset(cx - pegW * 0.5f, pegTopY),
                        size = Size(pegW, baseY - pegTopY + 4f),
                        cornerRadius = CornerRadius(pegW * 0.5f, pegW * 0.5f),
                    )

                    if (isTarget) {
                        drawCircle(
                            color = OriginMiniGame.HANOI.accent,
                            radius = baseH * 0.28f,
                            center = Offset(cx, baseY + baseH * 0.5f),
                        )
                    }

                    val stack = pegs[p]
                    for (idx in 0 until stack.size) {
                        // Hide destination disk while it is still flying in
                        if (activeFlight != null &&
                            flightT < 0.995f &&
                            p == activeFlight.toPeg &&
                            idx == activeFlight.toSlotIdx
                        ) {
                            continue
                        }
                        val diskVal = stack[idx]
                        val frac = if (safeRings <= 1) 1f else (diskVal - 1f) / (safeRings - 1f)
                        val diskW = minDiskW + (maxDiskW - minDiskW) * frac
                        val color = HANOI_RING_COLORS[(diskVal - 1) % HANOI_RING_COLORS.size]
                        val restY = baseY - (idx + 1) * maxRingH - idx * ringGap

                        val isAnimatingLift = (p == selectedPeg || p == lastSelectedPeg) &&
                            idx == stack.size - 1 &&
                            liftT > 0.005f
                        val topY = if (isAnimatingLift) {
                            restY + (hoverTopY - restY) * liftT
                        } else {
                            restY
                        }
                        val drawCx = if (isSelected && idx == stack.size - 1) cx + shakeOffset else cx
                        drawHanoiRing(
                            cx = drawCx,
                            topY = topY,
                            diskW = diskW,
                            ringH = maxRingH,
                            color = color,
                            glowAlpha = if (isAnimatingLift) liftT else 0f,
                        )
                    }
                }

                // Smooth 2-phase arc flight: glide horizontally over pegs -> drop smoothly onto destination slot
                if (activeFlight != null && flightT < 0.995f) {
                    val frac = if (safeRings <= 1) 1f else (activeFlight.diskVal - 1f) / (safeRings - 1f)
                    val diskW = minDiskW + (maxDiskW - minDiskW) * frac
                    val color = HANOI_RING_COLORS[(activeFlight.diskVal - 1) % HANOI_RING_COLORS.size]
                    val startCx = slotW * (activeFlight.fromPeg + 0.5f)
                    val endCx = slotW * (activeFlight.toPeg + 0.5f)
                    val dstRestY = baseY - (activeFlight.toSlotIdx + 1) * maxRingH - activeFlight.toSlotIdx * ringGap

                    val (curCx, curY, glow) = if (flightT < 0.58f) {
                        val u = flightT / 0.58f
                        val arcLift = sin(u * PI).toFloat() * maxRingH * 0.55f
                        Triple(startCx + (endCx - startCx) * u, hoverTopY - arcLift, 1f)
                    } else {
                        val u = (flightT - 0.58f) / 0.42f
                        val eased = u * u * (3f - 2f * u)
                        Triple(endCx, hoverTopY + (dstRestY - hoverTopY) * eased, 1f - eased)
                    }
                    drawHanoiRing(
                        cx = curCx,
                        topY = curY,
                        diskW = diskW,
                        ringH = maxRingH,
                        color = color,
                        glowAlpha = glow,
                    )
                }
            }

            Row(modifier = Modifier.fillMaxSize()) {
                for (p in 0 until 3) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(enabled = !won) { onTapPeg(p) },
                    )
                }
            }

            if (won) {
                val sub = if (moves == optimalMoves) {
                    "${String.format(strings.miniGameMovesFmt, moves)} ★"
                } else {
                    "${String.format(strings.miniGameMovesFmt, moves)} / $optimalMoves"
                }
                GameOverlayBanner(
                    title = strings.miniGameYouWin,
                    subtitle = sub,
                    accent = OriginMiniGame.HANOI.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = { resetGame() },
                )
            }
        }
    }
}
