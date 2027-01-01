package com.originhooks.app.ui.games

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.originhooks.app.ui.LocalAppStrings
import kotlin.math.sin
import kotlin.random.Random

private class PipeObstacle(
    var x: Float,
    var gapY: Float,
    var passed: Boolean = false,
)

@Composable
fun FlappyGamePlayfield(
    paused: Boolean,
    restartNonce: Int,
    onResume: () -> Unit,
    onRunningChanged: (Boolean) -> Unit,
    onScoreChanged: (Int) -> Unit,
    onGameOver: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var started by remember(restartNonce) { mutableStateOf(false) }
    var gameOver by remember(restartNonce) { mutableStateOf(false) }
    var score by remember(restartNonce) { mutableIntStateOf(0) }
    var tick by remember(restartNonce) { mutableIntStateOf(0) }

    var birdY by remember(restartNonce) { mutableFloatStateOf(0.45f) }
    var birdVel by remember(restartNonce) { mutableFloatStateOf(0f) }
    var scrollPhase by remember(restartNonce) { mutableFloatStateOf(0f) }
    var wingPhase by remember(restartNonce) { mutableFloatStateOf(0f) }
    var idlePhase by remember(restartNonce) { mutableFloatStateOf(0f) }
    val pipes = remember(restartNonce) { mutableListOf<PipeObstacle>() }

    val birdX = 0.28f
    val birdR = 0.036f
    val pipeW = 0.145f
    val gapH = 0.27f
    val groundY = 0.88f

    fun resetGame() {
        started = false
        gameOver = false
        score = 0
        birdY = 0.45f
        birdVel = 0f
        scrollPhase = 0f
        wingPhase = 0f
        idlePhase = 0f
        pipes.clear()
        onRunningChanged(false)
        onScoreChanged(0)
        tick++
    }

    fun flap() {
        if (paused || gameOver) return
        if (!started) {
            started = true
            onRunningChanged(true)
            pipes.clear()
            pipes.add(PipeObstacle(x = 1.15f, gapY = 0.30f + Random.nextFloat() * 0.34f))
            pipes.add(PipeObstacle(x = 1.72f, gapY = 0.30f + Random.nextFloat() * 0.34f))
        }
        birdVel = -0.62f
        wingPhase = 1f
    }

    LaunchedEffect(restartNonce) {
        onRunningChanged(false)
        onScoreChanged(0)
    }

    // Alive idle hover before first tap
    LaunchedEffect(started, paused, gameOver, restartNonce) {
        if (started || paused || gameOver) return@LaunchedEffect
        var lastNs = 0L
        while (!started && !paused && !gameOver) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = now
                idlePhase += dt * 4.2f
                scrollPhase = (scrollPhase + 0.12f * dt) % 1f
                birdY = 0.44f + sin(idlePhase) * 0.024f
                tick++
            }
        }
    }

    LaunchedEffect(started, paused, gameOver, restartNonce) {
        if (!started || paused || gameOver) return@LaunchedEffect
        var lastNs = 0L
        while (!paused && !gameOver) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.045f)
                lastNs = now

                val speed = (0.36f + score * 0.004f).coerceAtMost(0.56f)
                scrollPhase = (scrollPhase + speed * dt) % 1f
                wingPhase = (wingPhase - dt * 4.5f).coerceAtLeast(0f)
                birdVel += 1.72f * dt
                birdY += birdVel * dt

                if (birdY - birdR <= 0f) {
                    birdY = birdR
                    birdVel = 0f
                }
                if (birdY + birdR >= groundY) {
                    birdY = groundY - birdR
                    if (!gameOver) {
                        gameOver = true
                        onRunningChanged(false)
                        onGameOver(score)
                    }
                }

                var furthestX = 0f
                for (i in 0 until pipes.size) {
                    val p = pipes[i]
                    p.x -= speed * dt
                    if (p.x > furthestX) furthestX = p.x
                }

                if (!gameOver) {
                    for (i in 0 until pipes.size) {
                        val p = pipes[i]
                        if (!p.passed && p.x + pipeW * 0.5f < birdX) {
                            p.passed = true
                            score += 1
                            onScoreChanged(score)
                        }
                        val hitMargin = birdR * 0.80f
                        val inPipeX = birdX + hitMargin > p.x && birdX - hitMargin < p.x + pipeW
                        val topPipeBottom = p.gapY - gapH * 0.5f
                        val bottomPipeTop = p.gapY + gapH * 0.5f
                        if (inPipeX && (birdY - hitMargin < topPipeBottom || birdY + hitMargin > bottomPipeTop)) {
                            gameOver = true
                            onRunningChanged(false)
                            onGameOver(score)
                            break
                        }
                    }
                }

                for (i in 0 until pipes.size) {
                    val p = pipes[i]
                    if (p.x + pipeW < -0.05f) {
                        p.x = (furthestX + 0.58f).coerceAtLeast(1.12f)
                        p.gapY = 0.27f + Random.nextFloat() * 0.36f
                        p.passed = false
                        furthestX = p.x
                    }
                }
                tick++
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(paused, gameOver, restartNonce) {
                detectTapGestures(onPress = { flap() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.86f)
                .clip(RoundedCornerShape(18.dp))
                .border(1.dp, OriginMiniGame.FLAPPY.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val frame = tick
                val w = size.width
                val h = size.height

                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF10212E), Color(0xFF1A3A48), Color(0xFF234B54)),
                    ),
                )

                val cloudColor = Color.White.copy(alpha = 0.10f)
                for (c in 0 until 3) {
                    val cx = ((1.2f - ((scrollPhase * 0.35f + c * 0.38f) % 1.3f)) * w)
                    val cy = h * (0.16f + c * 0.11f)
                    drawRoundRect(cloudColor, Offset(cx, cy), Size(w * 0.22f, h * 0.055f), CornerRadius(24f, 24f))
                }

                val pipeBodyColor = Color(0xFF64B835)
                val pipeCapColor = Color(0xFF7FD14B)
                val pipeShade = Color(0xFF438720)
                for (i in 0 until pipes.size) {
                    val p = pipes[i]
                    val px = p.x * w
                    val pw = pipeW * w
                    val topH = (p.gapY - gapH * 0.5f) * h
                    val botY = (p.gapY + gapH * 0.5f) * h
                    val capH = h * 0.032f
                    val capPad = pw * 0.08f

                    if (topH > 0f) {
                        drawRect(pipeBodyColor, Offset(px, 0f), Size(pw, topH))
                        drawRect(pipeShade, Offset(px + pw * 0.72f, 0f), Size(pw * 0.28f, topH))
                        drawRoundRect(
                            pipeCapColor,
                            Offset(px - capPad, (topH - capH).coerceAtLeast(0f)),
                            Size(pw + capPad * 2f, capH),
                            CornerRadius(8f, 8f),
                        )
                    }
                    val botH = (groundY * h - botY).coerceAtLeast(0f)
                    if (botH > 0f) {
                        drawRect(pipeBodyColor, Offset(px, botY), Size(pw, botH))
                        drawRect(pipeShade, Offset(px + pw * 0.72f, botY), Size(pw * 0.28f, botH))
                        drawRoundRect(
                            pipeCapColor,
                            Offset(px - capPad, botY),
                            Size(pw + capPad * 2f, capH),
                            CornerRadius(8f, 8f),
                        )
                    }
                }

                val gy = groundY * h
                drawRect(Color(0xFF2E3B2B), Offset(0f, gy), Size(w, h - gy))
                drawRect(Color(0xFF5FA33B), Offset(0f, gy), Size(w, h * 0.018f))
                val stripeW = w * 0.12f
                val offsetX = (scrollPhase * stripeW * 2f) % stripeW
                var sx = -offsetX
                while (sx < w + stripeW) {
                    drawRect(Color(0xFF3A4C35), Offset(sx, gy + h * 0.018f), Size(stripeW * 0.45f, h * 0.035f))
                    sx += stripeW
                }

                val bx = birdX * w
                val by = birdY * h
                val r = birdR * h
                val angle = if (!started) {
                    sin(idlePhase) * 6f
                } else {
                    (birdVel * 48f).coerceIn(-26f, 68f)
                }
                val wingOffset = if (!started) {
                    sin(idlePhase * 2f) * r * 0.16f
                } else {
                    -wingPhase * r * 0.34f
                }
                rotate(angle, pivot = Offset(bx, by)) {
                    drawCircle(Color(0xFFF6C445), radius = r, center = Offset(bx, by))
                    drawOval(
                        Color(0xFFE09F24),
                        topLeft = Offset(bx - r * 0.65f, by - r * 0.05f + wingOffset),
                        size = Size(r * 0.9f, r * 0.58f),
                    )
                    drawCircle(Color.White, radius = r * 0.34f, center = Offset(bx + r * 0.38f, by - r * 0.24f))
                    drawCircle(Color(0xFF1A1D24), radius = r * 0.16f, center = Offset(bx + r * 0.48f, by - r * 0.24f))
                    val beak = Path().apply {
                        moveTo(bx + r * 0.80f, by - r * 0.08f)
                        lineTo(bx + r * 1.38f, by + r * 0.12f)
                        lineTo(bx + r * 0.80f, by + r * 0.32f)
                        close()
                    }
                    drawPath(beak, Color(0xFFFF6D3A))
                }
            }

            if (!started && !gameOver) {
                FloatingStartHintPill(
                    text = strings.miniGameHintTapFly,
                    accent = OriginMiniGame.FLAPPY.accent,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 56.dp),
                )
            } else if (paused && !gameOver) {
                GameOverlayBanner(
                    title = strings.miniGamePaused,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.FLAPPY.accent,
                    actionLabel = strings.miniGameResume,
                    onAction = onResume,
                )
            } else if (gameOver) {
                GameOverlayBanner(
                    title = strings.miniGameGameOver,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.FLAPPY.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = { resetGame() },
                )
            }
        }
    }
}

private class DinoObstacle(
    var x: Float,
    val width: Float,
    val height: Float,
    val flying: Boolean,
    val altitude: Float,
)

private class DinoDustPuff(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
)

@Composable
fun DinoGamePlayfield(
    paused: Boolean,
    restartNonce: Int,
    onResume: () -> Unit,
    onRunningChanged: (Boolean) -> Unit,
    onScoreChanged: (Int) -> Unit,
    onGameOver: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var started by remember(restartNonce) { mutableStateOf(false) }
    var gameOver by remember(restartNonce) { mutableStateOf(false) }
    var score by remember(restartNonce) { mutableIntStateOf(0) }
    var distAccum by remember(restartNonce) { mutableFloatStateOf(0f) }
    var tick by remember(restartNonce) { mutableIntStateOf(0) }

    val groundY = 0.78f
    val dinoX = 0.16f
    val dinoW = 0.088f
    val dinoH = 0.135f

    var dinoBottomY by remember(restartNonce) { mutableFloatStateOf(groundY) }
    var velY by remember(restartNonce) { mutableFloatStateOf(0f) }
    var runPhase by remember(restartNonce) { mutableFloatStateOf(0f) }
    var spawnCooldown by remember(restartNonce) { mutableFloatStateOf(0.8f) }
    var jumpBufferSec by remember(restartNonce) { mutableFloatStateOf(0f) }
    var squashAnim by remember(restartNonce) { mutableFloatStateOf(0f) }
    val obstacles = remember(restartNonce) { mutableListOf<DinoObstacle>() }
    val dustPuffs = remember(restartNonce) { mutableListOf<DinoDustPuff>() }

    fun spawnDust(count: Int) {
        for (k in 0 until count) {
            if (dustPuffs.size >= 14) dustPuffs.removeAt(0)
            dustPuffs.add(
                DinoDustPuff(
                    x = dinoX + dinoW * 0.25f + Random.nextFloat() * 0.02f,
                    y = groundY - 0.008f,
                    vx = -(0.18f + Random.nextFloat() * 0.18f),
                    vy = -(0.04f + Random.nextFloat() * 0.07f),
                    life = 1f,
                ),
            )
        }
    }

    fun resetGame() {
        started = false
        gameOver = false
        score = 0
        distAccum = 0f
        dinoBottomY = groundY
        velY = 0f
        runPhase = 0f
        spawnCooldown = 0.8f
        jumpBufferSec = 0f
        squashAnim = 0f
        obstacles.clear()
        dustPuffs.clear()
        onRunningChanged(false)
        onScoreChanged(0)
        tick++
    }

    fun performJump() {
        velY = -0.98f
        jumpBufferSec = 0f
        squashAnim = 1f
        spawnDust(4)
    }

    fun jump() {
        if (paused || gameOver) return
        if (!started) {
            started = true
            onRunningChanged(true)
        }
        if (dinoBottomY >= groundY - 0.008f) {
            performJump()
        } else {
            // Buffer jump slightly before landing so rapid taps feel snappy
            jumpBufferSec = 0.11f
        }
    }

    LaunchedEffect(restartNonce) {
        onRunningChanged(false)
        onScoreChanged(0)
    }

    LaunchedEffect(started, paused, gameOver, restartNonce) {
        if (!started || paused || gameOver) return@LaunchedEffect
        var lastNs = 0L
        while (!paused && !gameOver) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.045f)
                lastNs = now

                val speed = (0.56f + score * 0.00055f).coerceAtMost(1.12f)
                runPhase += dt * (12f + speed * 8f)
                distAccum += speed * dt * 26f
                val newScore = distAccum.toInt()
                if (newScore != score) {
                    score = newScore
                    onScoreChanged(score)
                }

                if (jumpBufferSec > 0f) {
                    jumpBufferSec = (jumpBufferSec - dt).coerceAtLeast(0f)
                }
                if (squashAnim != 0f) {
                    val decay = dt * 6.5f
                    squashAnim = if (squashAnim > 0f) {
                        (squashAnim - decay).coerceAtLeast(0f)
                    } else {
                        (squashAnim + decay).coerceAtMost(0f)
                    }
                }

                val wasAirborne = dinoBottomY < groundY - 0.004f
                velY += 2.85f * dt
                dinoBottomY += velY * dt
                if (dinoBottomY >= groundY) {
                    dinoBottomY = groundY
                    velY = 0f
                    if (wasAirborne) {
                        if (jumpBufferSec > 0f) {
                            performJump()
                        } else {
                            squashAnim = -0.85f
                            spawnDust(3)
                        }
                    }
                }

                var dIdx = dustPuffs.size - 1
                while (dIdx >= 0) {
                    val p = dustPuffs[dIdx]
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.life -= dt * 3.0f
                    if (p.life <= 0f) dustPuffs.removeAt(dIdx)
                    dIdx--
                }

                spawnCooldown -= dt
                if (spawnCooldown <= 0f) {
                    val flying = score >= 180 && Random.nextFloat() < 0.28f
                    if (flying) {
                        obstacles.add(
                            DinoObstacle(
                                x = 1.08f,
                                width = 0.088f,
                                height = 0.065f,
                                flying = true,
                                altitude = 0.10f + Random.nextFloat() * 0.09f,
                            ),
                        )
                    } else {
                        val wide = Random.nextFloat() < 0.42f
                        obstacles.add(
                            DinoObstacle(
                                x = 1.08f,
                                width = if (wide) 0.075f else 0.046f,
                                height = 0.095f + Random.nextFloat() * 0.055f,
                                flying = false,
                                altitude = 0f,
                            ),
                        )
                    }
                    val minGap = (0.85f / speed).coerceIn(0.65f, 1.35f)
                    spawnCooldown = minGap + Random.nextFloat() * 0.65f
                }

                val dLeft = dinoX + dinoW * 0.16f
                val dRight = dinoX + dinoW * 0.84f
                val dTop = dinoBottomY - dinoH * 0.88f
                val dBot = dinoBottomY - 0.008f

                var i = obstacles.size - 1
                while (i >= 0) {
                    val ob = obstacles[i]
                    ob.x -= speed * dt
                    if (!gameOver) {
                        val oLeft = ob.x + ob.width * 0.12f
                        val oRight = ob.x + ob.width * 0.88f
                        val oBot = groundY - ob.altitude
                        val oTop = oBot - ob.height
                        if (dRight > oLeft && dLeft < oRight && dBot > oTop && dTop < oBot) {
                            gameOver = true
                            onRunningChanged(false)
                            onGameOver(score)
                        }
                    }
                    if (ob.x + ob.width < -0.1f) {
                        obstacles.removeAt(i)
                    }
                    i--
                }
                tick++
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(paused, gameOver, restartNonce) {
                detectTapGestures(onPress = { jump() })
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1.12f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF181B22))
                .border(1.dp, OriginMiniGame.DINO.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val frame = tick
                val w = size.width
                val h = size.height
                val gy = groundY * h

                for (s in 0 until 6) {
                    val sx = ((1.1f - ((runPhase * 0.012f + s * 0.19f) % 1.15f)) * w)
                    val sy = h * (0.14f + (s % 3) * 0.12f)
                    drawCircle(Color.White.copy(alpha = 0.16f), 2.5f, Offset(sx, sy))
                }

                drawLine(Color(0xFFD6AE48).copy(alpha = 0.55f), Offset(0f, gy), Offset(w, gy), strokeWidth = 3f)
                for (p in 0 until 8) {
                    val px = ((1.05f - ((runPhase * 0.045f + p * 0.14f) % 1.10f)) * w)
                    val py = gy + h * (0.04f + (p % 3) * 0.04f)
                    drawRect(Color(0xFFD6AE48).copy(alpha = 0.25f), Offset(px, py), Size(w * 0.035f, 3f))
                }

                for (i in 0 until dustPuffs.size) {
                    val p = dustPuffs[i]
                    drawCircle(
                        color = Color(0xFFD6AE48).copy(alpha = 0.40f * p.life.coerceIn(0f, 1f)),
                        radius = (2.5f + (1f - p.life) * 4f),
                        center = Offset(p.x * w, p.y * h),
                    )
                }

                for (i in 0 until obstacles.size) {
                    val ob = obstacles[i]
                    val ox = ob.x * w
                    val ow = ob.width * w
                    val oh = ob.height * h
                    val obot = (groundY - ob.altitude) * h
                    val otop = obot - oh
                    if (ob.flying) {
                        val wingLift = sin(runPhase * 1.4f) * oh * 0.45f
                        drawRoundRect(
                            Color(0xFFEF6C57),
                            Offset(ox, otop + oh * 0.30f),
                            Size(ow, oh * 0.42f),
                            CornerRadius(8f, 8f),
                        )
                        drawLine(
                            Color(0xFFFF9B85),
                            Offset(ox + ow * 0.35f, otop + oh * 0.45f),
                            Offset(ox + ow * 0.65f, otop + oh * 0.45f - wingLift),
                            strokeWidth = 6f,
                        )
                    } else {
                        val cactusColor = Color(0xFF5FB865)
                        val trunkW = ow * 0.46f
                        val trunkX = ox + (ow - trunkW) * 0.5f
                        drawRoundRect(cactusColor, Offset(trunkX, otop), Size(trunkW, oh), CornerRadius(6f, 6f))
                        drawRoundRect(
                            cactusColor,
                            Offset(ox, otop + oh * 0.26f),
                            Size(ow * 0.36f, oh * 0.28f),
                            CornerRadius(5f, 5f),
                        )
                        drawRoundRect(
                            cactusColor,
                            Offset(ox + ow * 0.64f, otop + oh * 0.36f),
                            Size(ow * 0.36f, oh * 0.26f),
                            CornerRadius(5f, 5f),
                        )
                    }
                }

                val scaleY = 1f + squashAnim * 0.11f
                val scaleX = 1f - squashAnim * 0.08f
                val baseDw = dinoW * w
                val baseDh = dinoH * h
                val dw = baseDw * scaleX
                val dh = baseDh * scaleY
                val dx = dinoX * w + (baseDw - dw) * 0.5f
                val dbot = dinoBottomY * h
                val dtop = dbot - dh
                val bodyColor = Color(0xFFE6BE53)

                drawRoundRect(bodyColor, Offset(dx + dw * 0.34f, dtop), Size(dw * 0.68f, dh * 0.36f), CornerRadius(8f, 8f))
                drawCircle(Color(0xFF181B22), radius = dw * 0.075f, center = Offset(dx + dw * 0.76f, dtop + dh * 0.13f))
                drawRoundRect(bodyColor, Offset(dx + dw * 0.12f, dtop + dh * 0.32f), Size(dw * 0.58f, dh * 0.44f), CornerRadius(8f, 8f))
                drawRoundRect(bodyColor, Offset(dx - dw * 0.10f, dtop + dh * 0.44f), Size(dw * 0.30f, dh * 0.22f), CornerRadius(6f, 6f))
                val onGround = dinoBottomY >= groundY - 0.01f
                val legSwing = if (onGround && started) sin(runPhase) * dh * 0.08f else 0f
                drawRoundRect(
                    bodyColor,
                    Offset(dx + dw * 0.18f, dtop + dh * 0.72f + legSwing.coerceAtMost(0f)),
                    Size(dw * 0.18f, dh * 0.28f),
                    CornerRadius(4f, 4f),
                )
                drawRoundRect(
                    bodyColor,
                    Offset(dx + dw * 0.46f, dtop + dh * 0.72f + (-legSwing).coerceAtMost(0f)),
                    Size(dw * 0.18f, dh * 0.28f),
                    CornerRadius(4f, 4f),
                )
            }

            if (!started && !gameOver) {
                FloatingStartHintPill(
                    text = strings.miniGameHintTapJump,
                    accent = OriginMiniGame.DINO.accent,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 34.dp),
                )
            } else if (paused && !gameOver) {
                GameOverlayBanner(
                    title = strings.miniGamePaused,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.DINO.accent,
                    actionLabel = strings.miniGameResume,
                    onAction = onResume,
                )
            } else if (gameOver) {
                GameOverlayBanner(
                    title = strings.miniGameGameOver,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.DINO.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = { resetGame() },
                )
            }
        }
    }
}
