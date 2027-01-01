package com.originhooks.app.ui.games

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.originhooks.app.ui.LocalAppStrings
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private enum class SnakeDir(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0),
    ;

    fun isOpposite(other: SnakeDir): Boolean = dx + other.dx == 0 && dy + other.dy == 0
}

private const val SNAKE_COLS = 16
private const val SNAKE_ROWS = 16

private fun spawnFood(occupied: List<Int>): Int {
    val free = IntArray(SNAKE_COLS * SNAKE_ROWS)
    var count = 0
    for (cell in 0 until SNAKE_COLS * SNAKE_ROWS) {
        if (cell !in occupied) {
            free[count++] = cell
        }
    }
    return if (count > 0) free[Random.nextInt(count)] else -1
}

@Composable
fun SnakeGamePlayfield(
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

    val snake = remember(restartNonce) {
        mutableListOf(
            8 * SNAKE_COLS + 8,
            8 * SNAKE_COLS + 7,
            8 * SNAKE_COLS + 6,
        )
    }
    val prevSnake = remember(restartNonce) {
        mutableListOf(
            8 * SNAKE_COLS + 8,
            8 * SNAKE_COLS + 7,
            8 * SNAKE_COLS + 6,
        )
    }
    var curDir by remember(restartNonce) { mutableStateOf(SnakeDir.RIGHT) }
    val dirQueue = remember(restartNonce) { ArrayDeque<SnakeDir>(2) }
    var food by remember(restartNonce) { mutableIntStateOf(spawnFood(snake)) }
    var stepProgress by remember(restartNonce) { mutableFloatStateOf(1f) }
    var foodPulse by remember(restartNonce) { mutableFloatStateOf(0f) }

    fun resetGame() {
        snake.clear()
        snake.add(8 * SNAKE_COLS + 8)
        snake.add(8 * SNAKE_COLS + 7)
        snake.add(8 * SNAKE_COLS + 6)
        prevSnake.clear()
        prevSnake.addAll(snake)
        curDir = SnakeDir.RIGHT
        dirQueue.clear()
        food = spawnFood(snake)
        score = 0
        gameOver = false
        started = false
        stepProgress = 1f
        foodPulse = 0f
        onRunningChanged(false)
        onScoreChanged(0)
        tick++
    }

    fun queueDir(next: SnakeDir) {
        if (gameOver || paused) return
        if (!started) {
            started = true
            stepProgress = 1f
            onRunningChanged(true)
        }
        val ref = dirQueue.lastOrNull() ?: curDir
        if (next != ref && !next.isOpposite(ref) && dirQueue.size < 2) {
            dirQueue.addLast(next)
        }
    }

    fun advanceOneStep() {
        if (dirQueue.isNotEmpty()) {
            val cand = dirQueue.removeFirst()
            if (!cand.isOpposite(curDir)) curDir = cand
        }
        val head = snake[0]
        val hx = (head % SNAKE_COLS) + curDir.dx
        val hy = (head / SNAKE_COLS) + curDir.dy
        if (hx < 0 || hx >= SNAKE_COLS || hy < 0 || hy >= SNAKE_ROWS) {
            prevSnake.clear()
            prevSnake.addAll(snake)
            stepProgress = 1f
            gameOver = true
            onRunningChanged(false)
            onGameOver(score)
            return
        }
        val nextCell = hy * SNAKE_COLS + hx
        val ate = nextCell == food
        val checkLen = if (ate) snake.size else snake.size - 1
        var selfHit = false
        for (i in 0 until checkLen) {
            if (snake[i] == nextCell) {
                selfHit = true
                break
            }
        }
        if (selfHit) {
            prevSnake.clear()
            prevSnake.addAll(snake)
            stepProgress = 1f
            gameOver = true
            onRunningChanged(false)
            onGameOver(score)
            return
        }
        prevSnake.clear()
        if (ate) {
            prevSnake.add(snake[0])
            prevSnake.addAll(snake)
        } else {
            prevSnake.addAll(snake)
        }
        snake.add(0, nextCell)
        if (ate) {
            score += 1
            onScoreChanged(score)
            food = spawnFood(snake)
            if (food < 0) {
                stepProgress = 1f
                gameOver = true
                onRunningChanged(false)
                onGameOver(score)
            }
        } else {
            snake.removeAt(snake.size - 1)
        }
    }

    LaunchedEffect(restartNonce) {
        onRunningChanged(false)
        onScoreChanged(0)
    }

    // Smooth 60-120fps sub-cell interpolation loop
    LaunchedEffect(started, paused, gameOver, restartNonce) {
        if (!started || paused || gameOver) return@LaunchedEffect
        var lastNs = 0L
        val initStepSec = ((162L - score * 2L).coerceAtLeast(82L)) / 1000f
        var accumSec = if (stepProgress >= 1f) {
            advanceOneStep()
            stepProgress = 0f
            tick++
            0f
        } else {
            (stepProgress * initStepSec).coerceIn(0f, initStepSec)
        }
        while (!paused && !gameOver) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNs = now
                foodPulse += dt * 4.5f
                val stepSec = ((162L - score * 2L).coerceAtLeast(82L)) / 1000f
                accumSec += dt
                while (accumSec >= stepSec && !gameOver) {
                    accumSec -= stepSec
                    advanceOneStep()
                }
                stepProgress = if (gameOver) 1f else (accumSec / stepSec).coerceIn(0f, 1f)
                tick++
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(paused, gameOver, restartNonce) {
                var dragX = 0f
                var dragY = 0f
                var consumed = false
                detectDragGestures(
                    onDragStart = {
                        dragX = 0f
                        dragY = 0f
                        consumed = false
                    },
                    onDrag = { change, amount ->
                        change.consume()
                        if (consumed) return@detectDragGestures
                        dragX += amount.x
                        dragY += amount.y
                        val threshold = 30f
                        if (abs(dragX) > threshold || abs(dragY) > threshold) {
                            consumed = true
                            if (abs(dragX) > abs(dragY)) {
                                queueDir(if (dragX > 0f) SnakeDir.RIGHT else SnakeDir.LEFT)
                            } else {
                                queueDir(if (dragY > 0f) SnakeDir.DOWN else SnakeDir.UP)
                            }
                        }
                    },
                )
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF151C20))
                .border(1.dp, OriginMiniGame.SNAKE.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val frame = tick
                val cellW = size.width / SNAKE_COLS
                val cellH = size.height / SNAKE_ROWS
                val interp = stepProgress.coerceIn(0f, 1f)

                val altBg = Color.White.copy(alpha = 0.025f)
                for (r in 0 until SNAKE_ROWS) {
                    for (c in 0 until SNAKE_COLS) {
                        if ((r + c) % 2 == 0) {
                            drawRect(altBg, Offset(c * cellW, r * cellH), Size(cellW, cellH))
                        }
                    }
                }

                if (food >= 0) {
                    val fx = (food % SNAKE_COLS + 0.5f) * cellW
                    val fy = (food / SNAKE_COLS + 0.5f) * cellH
                    val pulse = 1f + sin(foodPulse) * 0.12f
                    drawCircle(Color(0xFFFF5A5F).copy(alpha = 0.24f), radius = cellW * 0.56f * pulse, center = Offset(fx, fy))
                    drawCircle(Color(0xFFFF5A5F), radius = cellW * 0.36f * (0.96f + 0.04f * pulse), center = Offset(fx, fy))
                    drawCircle(Color(0xFF8CE67A), radius = cellW * 0.11f, center = Offset(fx + cellW * 0.12f, fy - cellH * 0.30f))
                }

                val pad = cellW * 0.08f
                val corner = CornerRadius(cellW * 0.28f, cellW * 0.28f)
                val segW = cellW - pad * 2f
                val segH = cellH - pad * 2f

                // Fill corner joints so 90-degree bends remain seamless during sub-cell glide
                for (i in snake.size - 1 downTo 1) {
                    val cornerCell = if (i - 1 < prevSnake.size) prevSnake[i - 1] else snake[i]
                    val ccx = (cornerCell % SNAKE_COLS) * cellW
                    val ccy = (cornerCell / SNAKE_COLS) * cellH
                    val t = if (snake.size <= 1) 0f else i.toFloat() / (snake.size - 1)
                    val segColor = Color(
                        red = 0.16f + 0.06f * (1f - t),
                        green = 0.56f + 0.22f * (1f - t),
                        blue = 0.52f + 0.20f * (1f - t),
                        alpha = 1f,
                    )
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(ccx + pad, ccy + pad),
                        size = Size(segW, segH),
                        cornerRadius = corner,
                    )
                }

                for (i in snake.size - 1 downTo 0) {
                    val curCell = snake[i]
                    val prevCell = if (i < prevSnake.size) prevSnake[i] else curCell
                    val px = (prevCell % SNAKE_COLS).toFloat()
                    val py = (prevCell / SNAKE_COLS).toFloat()
                    val nx = (curCell % SNAKE_COLS).toFloat()
                    val ny = (curCell / SNAKE_COLS).toFloat()
                    val cx = (px + (nx - px) * interp) * cellW
                    val cy = (py + (ny - py) * interp) * cellH
                    val t = if (snake.size <= 1) 0f else i.toFloat() / (snake.size - 1)
                    val segColor = if (i == 0) {
                        Color(0xFF42D6C8)
                    } else {
                        Color(
                            red = 0.16f + 0.06f * (1f - t),
                            green = 0.56f + 0.22f * (1f - t),
                            blue = 0.52f + 0.20f * (1f - t),
                            alpha = 1f,
                        )
                    }
                    drawRoundRect(
                        color = segColor,
                        topLeft = Offset(cx + pad, cy + pad),
                        size = Size(segW, segH),
                        cornerRadius = corner,
                    )
                    if (i == 0) {
                        val eyeR = cellW * 0.095f
                        val e1 = when (curDir) {
                            SnakeDir.RIGHT -> Offset(cx + cellW * 0.68f, cy + cellH * 0.32f)
                            SnakeDir.LEFT -> Offset(cx + cellW * 0.32f, cy + cellH * 0.32f)
                            SnakeDir.UP -> Offset(cx + cellW * 0.32f, cy + cellH * 0.32f)
                            SnakeDir.DOWN -> Offset(cx + cellW * 0.32f, cy + cellH * 0.68f)
                        }
                        val e2 = when (curDir) {
                            SnakeDir.RIGHT -> Offset(cx + cellW * 0.68f, cy + cellH * 0.68f)
                            SnakeDir.LEFT -> Offset(cx + cellW * 0.32f, cy + cellH * 0.68f)
                            SnakeDir.UP -> Offset(cx + cellW * 0.68f, cy + cellH * 0.32f)
                            SnakeDir.DOWN -> Offset(cx + cellW * 0.68f, cy + cellH * 0.68f)
                        }
                        drawCircle(Color(0xFF0E1618), eyeR, e1)
                        drawCircle(Color(0xFF0E1618), eyeR, e2)
                    }
                }
            }

            if (!started && !gameOver) {
                FloatingStartHintPill(
                    text = strings.miniGameHintSwipeStart,
                    accent = OriginMiniGame.SNAKE.accent,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp),
                )
            } else if (paused && !gameOver) {
                GameOverlayBanner(
                    title = strings.miniGamePaused,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.SNAKE.accent,
                    actionLabel = strings.miniGameResume,
                    onAction = onResume,
                )
            } else if (gameOver) {
                GameOverlayBanner(
                    title = strings.miniGameGameOver,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.SNAKE.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = { resetGame() },
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Spacer(Modifier.weight(1f))
                GamePadButton(
                    glyph = PadGlyph.UP,
                    accent = OriginMiniGame.SNAKE.accent,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                ) { queueDir(SnakeDir.UP) }
                Spacer(Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GamePadButton(
                    glyph = PadGlyph.LEFT,
                    accent = OriginMiniGame.SNAKE.accent,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                ) { queueDir(SnakeDir.LEFT) }
                GamePadButton(
                    glyph = PadGlyph.DOWN,
                    accent = OriginMiniGame.SNAKE.accent,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                ) { queueDir(SnakeDir.DOWN) }
                GamePadButton(
                    glyph = PadGlyph.RIGHT,
                    accent = OriginMiniGame.SNAKE.accent,
                    modifier = Modifier
                        .weight(1f)
                        .height(60.dp),
                ) { queueDir(SnakeDir.RIGHT) }
            }
        }
    }
}

private data class BricksConfig(
    val rows: Int,
    val cols: Int,
    val paddleW: Float,
    val baseSpeed: Float,
    val maxSpeed: Float,
    val maxLives: Int,
    val armoredTopRow: Boolean,
)

private fun configForBricks(difficulty: MiniGameDifficulty): BricksConfig = when (difficulty) {
    MiniGameDifficulty.EASY -> BricksConfig(
        rows = 4,
        cols = 7,
        paddleW = 0.30f,
        baseSpeed = 0.64f,
        maxSpeed = 1.08f,
        maxLives = 4,
        armoredTopRow = false,
    )

    MiniGameDifficulty.NORMAL -> BricksConfig(
        rows = 5,
        cols = 8,
        paddleW = 0.24f,
        baseSpeed = 0.76f,
        maxSpeed = 1.32f,
        maxLives = 3,
        armoredTopRow = false,
    )

    MiniGameDifficulty.HARD,
    MiniGameDifficulty.EXTREME,
    -> BricksConfig(
        rows = 6,
        cols = 9,
        paddleW = 0.18f,
        baseSpeed = 0.94f,
        maxSpeed = 1.52f,
        maxLives = 2,
        armoredTopRow = true,
    )
}

private val BRICK_ROW_COLORS = listOf(
    Color(0xFFEF5350),
    Color(0xFFFF8A47),
    Color(0xFFF6C445),
    Color(0xFF66BB6A),
    Color(0xFF42A5F5),
    Color(0xFFAB68FF),
)

private class BrickSpark(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val color: Color,
)

private fun fillBricksHp(cfg: BricksConfig, target: IntArray) {
    for (r in 0 until cfg.rows) {
        val hp = if (cfg.armoredTopRow && r == 0) 2 else 1
        for (c in 0 until cfg.cols) {
            target[r * cfg.cols + c] = hp
        }
    }
}

@Composable
fun BricksGamePlayfield(
    difficulty: MiniGameDifficulty,
    paused: Boolean,
    restartNonce: Int,
    onResume: () -> Unit,
    onRunningChanged: (Boolean) -> Unit,
    onStatsChanged: (score: Int, lives: Int, maxLives: Int) -> Unit,
    onGameOver: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val cfg = remember(difficulty) { configForBricks(difficulty) }
    var started by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var gameOver by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var score by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var lives by remember(difficulty, restartNonce) { mutableIntStateOf(cfg.maxLives) }
    var level by remember(difficulty, restartNonce) { mutableIntStateOf(1) }
    var tick by remember(difficulty, restartNonce) { mutableIntStateOf(0) }

    val paddleW = cfg.paddleW
    val paddleH = 0.026f
    val paddleY = 0.90f
    val ballR = 0.020f

    var paddleX by remember(difficulty, restartNonce) { mutableFloatStateOf(0.5f) }
    var paddleGlow by remember(difficulty, restartNonce) { mutableFloatStateOf(0f) }
    var ballX by remember(difficulty, restartNonce) { mutableFloatStateOf(0.5f) }
    var ballY by remember(difficulty, restartNonce) { mutableFloatStateOf(paddleY - paddleH * 0.5f - ballR - 0.004f) }
    var ballVx by remember(difficulty, restartNonce) { mutableFloatStateOf(cfg.baseSpeed * 0.55f) }
    var ballVy by remember(difficulty, restartNonce) { mutableFloatStateOf(-cfg.baseSpeed * 0.83f) }
    val trailX = remember(difficulty, restartNonce) { FloatArray(6) { 0.5f } }
    val trailY = remember(difficulty, restartNonce) { FloatArray(6) { paddleY - paddleH * 0.5f - ballR - 0.004f } }
    var trailCount by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    val sparks = remember(difficulty, restartNonce) { mutableListOf<BrickSpark>() }
    val bricks = remember(difficulty, restartNonce) {
        IntArray(cfg.rows * cfg.cols).also { fillBricksHp(cfg, it) }
    }

    fun resetBallOnPaddle(curLevel: Int) {
        val speed = (cfg.baseSpeed + (curLevel - 1) * 0.09f).coerceAtMost(cfg.maxSpeed)
        val angle = Math.toRadians((-115.0 + Random.nextDouble() * 50.0))
        ballX = paddleX
        ballY = paddleY - paddleH * 0.5f - ballR - 0.004f
        ballVx = (cos(angle) * speed).toFloat()
        ballVy = (sin(angle) * speed).toFloat()
        trailCount = 0
    }

    fun spawnSparks(cx: Float, cy: Float, color: Color) {
        for (k in 0 until 5) {
            if (sparks.size >= 28) sparks.removeAt(0)
            val ang = Random.nextFloat() * 6.283f
            val spd = 0.20f + Random.nextFloat() * 0.35f
            sparks.add(
                BrickSpark(
                    x = cx,
                    y = cy,
                    vx = cos(ang) * spd,
                    vy = sin(ang) * spd,
                    life = 1f,
                    color = color,
                ),
            )
        }
    }

    fun resetGame() {
        fillBricksHp(cfg, bricks)
        paddleX = 0.5f
        paddleGlow = 0f
        lives = cfg.maxLives
        level = 1
        score = 0
        started = false
        gameOver = false
        sparks.clear()
        resetBallOnPaddle(1)
        onRunningChanged(false)
        onStatsChanged(0, cfg.maxLives, cfg.maxLives)
        tick++
    }

    LaunchedEffect(difficulty, restartNonce) {
        onRunningChanged(false)
        onStatsChanged(0, cfg.maxLives, cfg.maxLives)
    }

    LaunchedEffect(started, paused, gameOver, difficulty, restartNonce) {
        if (!started || paused || gameOver) return@LaunchedEffect
        var lastNs = 0L
        while (!paused && !gameOver) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dt = ((now - lastNs) / 1_000_000_000f).coerceIn(0f, 0.04f)
                lastNs = now

                if (paddleGlow > 0f) {
                    paddleGlow = (paddleGlow - dt * 4.5f).coerceAtLeast(0f)
                }

                // Record ball trail before moving
                for (k in trailX.lastIndex downTo 1) {
                    trailX[k] = trailX[k - 1]
                    trailY[k] = trailY[k - 1]
                }
                trailX[0] = ballX
                trailY[0] = ballY
                if (trailCount < trailX.size) trailCount++

                ballX += ballVx * dt
                ballY += ballVy * dt

                if (ballX - ballR < 0f) {
                    ballX = ballR
                    ballVx = abs(ballVx)
                } else if (ballX + ballR > 1f) {
                    ballX = 1f - ballR
                    ballVx = -abs(ballVx)
                }
                if (ballY - ballR < 0f) {
                    ballY = ballR
                    ballVy = abs(ballVy)
                }

                val pLeft = paddleX - paddleW * 0.5f
                val pRight = paddleX + paddleW * 0.5f
                val pTop = paddleY - paddleH * 0.5f
                if (ballVy > 0f &&
                    ballY + ballR >= pTop &&
                    ballY - ballR <= paddleY + paddleH &&
                    ballX + ballR >= pLeft &&
                    ballX - ballR <= pRight
                ) {
                    val hitRatio = ((ballX - paddleX) / (paddleW * 0.5f)).coerceIn(-1f, 1f)
                    val speed = (hypot(ballVx.toDouble(), ballVy.toDouble()).toFloat() * 1.01f)
                        .coerceIn(cfg.baseSpeed, cfg.maxSpeed)
                    val bounceAngle = Math.toRadians(-90.0 + hitRatio * 56.0)
                    ballVx = (cos(bounceAngle) * speed).toFloat()
                    ballVy = (sin(bounceAngle) * speed).toFloat()
                    ballY = pTop - ballR - 0.002f
                    paddleGlow = 1f
                }

                val topOffset = 0.07f
                val brickAreaH = if (cfg.rows >= 6) 0.31f else 0.27f
                val bw = (1f - 0.06f) / cfg.cols
                val bh = brickAreaH / cfg.rows
                var remaining = 0
                var hitBrick = false
                for (r in 0 until cfg.rows) {
                    for (c in 0 until cfg.cols) {
                        val idx = r * cfg.cols + c
                        val hp = bricks[idx]
                        if (hp <= 0) continue
                        remaining++
                        if (hitBrick) continue
                        val bx0 = 0.03f + c * bw + 0.005f
                        val bx1 = 0.03f + (c + 1) * bw - 0.005f
                        val by0 = topOffset + r * bh + 0.005f
                        val by1 = topOffset + (r + 1) * bh - 0.005f
                        if (ballX + ballR >= bx0 && ballX - ballR <= bx1 && ballY + ballR >= by0 && ballY - ballR <= by1) {
                            bricks[idx] = hp - 1
                            if (hp - 1 <= 0) remaining--
                            hitBrick = true
                            val overlapX = min(ballX + ballR - bx0, bx1 - (ballX - ballR))
                            val overlapY = min(ballY + ballR - by0, by1 - (ballY - ballR))
                            if (overlapX < overlapY) {
                                ballVx = -ballVx
                            } else {
                                ballVy = -ballVy
                            }
                            // Guard against flat near-horizontal bounce loops
                            val spd = hypot(ballVx.toDouble(), ballVy.toDouble()).toFloat()
                            val minVy = spd * 0.24f
                            if (abs(ballVy) < minVy) {
                                val sy = if (ballVy >= 0f) 1f else -1f
                                val sx = if (ballVx >= 0f) 1f else -1f
                                ballVy = sy * minVy
                                ballVx = sx * sqrt((spd * spd - minVy * minVy).coerceAtLeast(0.01f))
                            }
                            spawnSparks((bx0 + bx1) * 0.5f, (by0 + by1) * 0.5f, BRICK_ROW_COLORS[r % BRICK_ROW_COLORS.size])
                            score += (cfg.rows - r) * 10
                            onStatsChanged(score, lives, cfg.maxLives)
                        }
                    }
                }

                var sIdx = sparks.size - 1
                while (sIdx >= 0) {
                    val sp = sparks[sIdx]
                    sp.x += sp.vx * dt
                    sp.y += sp.vy * dt
                    sp.vy += 0.65f * dt
                    sp.life -= dt * 3.2f
                    if (sp.life <= 0f) sparks.removeAt(sIdx)
                    sIdx--
                }

                if (remaining == 0) {
                    level += 1
                    fillBricksHp(cfg, bricks)
                    resetBallOnPaddle(level)
                }

                if (ballY - ballR > 1.03f) {
                    lives -= 1
                    onStatsChanged(score, lives, cfg.maxLives)
                    if (lives <= 0) {
                        gameOver = true
                        onRunningChanged(false)
                        onGameOver(score)
                    } else {
                        resetBallOnPaddle(level)
                        started = false
                        onRunningChanged(false)
                    }
                }
                tick++
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(paused, gameOver, difficulty, restartNonce) {
                detectTapGestures(onTap = {
                    if (!paused && !gameOver && !started) {
                        started = true
                        onRunningChanged(true)
                    }
                })
            }
            .pointerInput(paused, gameOver, difficulty, restartNonce) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    if (paused || gameOver) return@detectDragGestures
                    if (!started) {
                        started = true
                        onRunningChanged(true)
                    }
                    val dxNorm = dragAmount.x / size.width.coerceAtLeast(1)
                    paddleX = (paddleX + dxNorm).coerceIn(paddleW * 0.5f + 0.02f, 1f - paddleW * 0.5f - 0.02f)
                    tick++
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.86f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF161922))
                .border(1.dp, OriginMiniGame.BRICKS.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_VARIABLE")
                val frame = tick
                val w = size.width
                val h = size.height

                val topOffset = 0.07f * h
                val brickAreaH = (if (cfg.rows >= 6) 0.31f else 0.27f) * h
                val bw = (w * 0.94f) / cfg.cols
                val bh = brickAreaH / cfg.rows
                for (r in 0 until cfg.rows) {
                    val rowColor = BRICK_ROW_COLORS[r % BRICK_ROW_COLORS.size]
                    for (c in 0 until cfg.cols) {
                        val hp = bricks[r * cfg.cols + c]
                        if (hp <= 0) continue
                        val bx = w * 0.03f + c * bw + 3.5f
                        val by = topOffset + r * bh + 3.5f
                        val drawW = (bw - 7f).coerceAtLeast(4f)
                        val drawH = (bh - 7f).coerceAtLeast(4f)
                        drawRoundRect(
                            color = rowColor,
                            topLeft = Offset(bx, by),
                            size = Size(drawW, drawH),
                            cornerRadius = CornerRadius(6f, 6f),
                        )
                        if (hp >= 2) {
                            drawRoundRect(
                                color = Color.White.copy(alpha = 0.78f),
                                topLeft = Offset(bx + 1f, by + 1f),
                                size = Size((drawW - 2f).coerceAtLeast(2f), (drawH - 2f).coerceAtLeast(2f)),
                                cornerRadius = CornerRadius(5f, 5f),
                                style = Stroke(width = 2.2f),
                            )
                        }
                    }
                }

                // Brick shatter sparks
                for (i in 0 until sparks.size) {
                    val sp = sparks[i]
                    val a = sp.life.coerceIn(0f, 1f)
                    val sz = (4.5f + a * 4.5f)
                    drawRoundRect(
                        color = sp.color.copy(alpha = a * 0.9f),
                        topLeft = Offset(sp.x * w - sz * 0.5f, sp.y * h - sz * 0.5f),
                        size = Size(sz, sz),
                        cornerRadius = CornerRadius(2f, 2f),
                    )
                }

                val pw = paddleW * w
                val ph = paddleH * h
                if (paddleGlow > 0.02f) {
                    drawRoundRect(
                        color = OriginMiniGame.BRICKS.accent.copy(alpha = 0.35f * paddleGlow),
                        topLeft = Offset(paddleX * w - pw * 0.5f - 4f, paddleY * h - ph * 0.5f - 4f),
                        size = Size(pw + 8f, ph + 8f),
                        cornerRadius = CornerRadius(ph * 0.7f, ph * 0.7f),
                    )
                }
                drawRoundRect(
                    color = Color(0xFFF0F4FA),
                    topLeft = Offset(paddleX * w - pw * 0.5f, paddleY * h - ph * 0.5f),
                    size = Size(pw, ph),
                    cornerRadius = CornerRadius(ph * 0.5f, ph * 0.5f),
                )

                val br = ballR * w
                // Smooth fading ball motion trail
                for (k in trailCount - 1 downTo 0) {
                    val frac = 1f - (k + 1f) / (trailX.size + 1f)
                    drawCircle(
                        color = Color(0xFFFF8888).copy(alpha = 0.24f * frac),
                        radius = br * (0.45f + 0.50f * frac),
                        center = Offset(trailX[k] * w, trailY[k] * h),
                    )
                }
                drawCircle(
                    color = Color(0xFFFF7A7A).copy(alpha = 0.28f),
                    radius = br * 1.5f,
                    center = Offset(ballX * w, ballY * h),
                )
                drawCircle(
                    color = Color.White,
                    radius = br,
                    center = Offset(ballX * w, ballY * h),
                )
            }

            if (!started && !gameOver) {
                FloatingStartHintPill(
                    text = strings.miniGameHintDragBricks,
                    accent = OriginMiniGame.BRICKS.accent,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(top = 48.dp),
                )
            } else if (paused && !gameOver) {
                GameOverlayBanner(
                    title = strings.miniGamePaused,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.BRICKS.accent,
                    actionLabel = strings.miniGameResume,
                    onAction = onResume,
                )
            } else if (gameOver) {
                GameOverlayBanner(
                    title = strings.miniGameGameOver,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.BRICKS.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = { resetGame() },
                )
            }
        }
    }
}

internal enum class PadGlyph { LEFT, RIGHT, UP, DOWN, ROTATE, HARD_DROP }

@Composable
internal fun GamePadButton(
    glyph: PadGlyph,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = tween(durationMillis = 85),
        label = "pad_scale",
    )

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 58.dp, minHeight = 56.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(16.dp))
            .background(if (pressed) Color(0xFF232936) else Color(0xF0181C24))
            .border(1.2.dp, accent.copy(alpha = if (pressed) 0.90f else 0.60f), RoundedCornerShape(16.dp))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(26.dp)) {
            val w = size.width
            val h = size.height
            val sw = 3.dp.toPx()
            val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
            when (glyph) {
                PadGlyph.LEFT -> {
                    val p = Path().apply {
                        moveTo(w * 0.68f, h * 0.18f)
                        lineTo(w * 0.30f, h * 0.50f)
                        lineTo(w * 0.68f, h * 0.82f)
                    }
                    drawPath(p, Color.White, style = stroke)
                }

                PadGlyph.RIGHT -> {
                    val p = Path().apply {
                        moveTo(w * 0.32f, h * 0.18f)
                        lineTo(w * 0.70f, h * 0.50f)
                        lineTo(w * 0.32f, h * 0.82f)
                    }
                    drawPath(p, Color.White, style = stroke)
                }

                PadGlyph.UP -> {
                    val p = Path().apply {
                        moveTo(w * 0.18f, h * 0.66f)
                        lineTo(w * 0.50f, h * 0.28f)
                        lineTo(w * 0.82f, h * 0.66f)
                    }
                    drawPath(p, Color.White, style = stroke)
                }

                PadGlyph.DOWN -> {
                    val p = Path().apply {
                        moveTo(w * 0.18f, h * 0.34f)
                        lineTo(w * 0.50f, h * 0.72f)
                        lineTo(w * 0.82f, h * 0.34f)
                    }
                    drawPath(p, Color.White, style = stroke)
                }

                PadGlyph.ROTATE -> {
                    drawArc(
                        color = accent,
                        startAngle = -55f,
                        sweepAngle = 275f,
                        useCenter = false,
                        topLeft = Offset(w * 0.14f, h * 0.14f),
                        size = Size(w * 0.72f, h * 0.72f),
                        style = stroke,
                    )
                    val tip = Path().apply {
                        moveTo(w * 0.66f, h * 0.10f)
                        lineTo(w * 0.84f, h * 0.26f)
                        lineTo(w * 0.62f, h * 0.34f)
                    }
                    drawPath(tip, accent, style = stroke)
                }

                PadGlyph.HARD_DROP -> {
                    drawLine(accent, Offset(w * 0.50f, h * 0.14f), Offset(w * 0.50f, h * 0.66f), sw, cap = StrokeCap.Round)
                    val arrow = Path().apply {
                        moveTo(w * 0.24f, h * 0.44f)
                        lineTo(w * 0.50f, h * 0.70f)
                        lineTo(w * 0.76f, h * 0.44f)
                    }
                    drawPath(arrow, accent, style = stroke)
                    drawLine(accent, Offset(w * 0.22f, h * 0.86f), Offset(w * 0.78f, h * 0.86f), sw, cap = StrokeCap.Round)
                }
            }
        }
    }
}
