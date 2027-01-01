package com.originhooks.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import kotlin.math.abs
import kotlin.random.Random

private const val TETRIS_COLS = 10
private const val TETRIS_ROWS = 18

private val TETRIS_SHAPES: Array<Array<IntArray>> = arrayOf(
    arrayOf(
        intArrayOf(0, 1, 1, 1, 2, 1, 3, 1),
        intArrayOf(2, 0, 2, 1, 2, 2, 2, 3),
        intArrayOf(0, 2, 1, 2, 2, 2, 3, 2),
        intArrayOf(1, 0, 1, 1, 1, 2, 1, 3),
    ),
    arrayOf(
        intArrayOf(1, 0, 2, 0, 1, 1, 2, 1),
        intArrayOf(1, 0, 2, 0, 1, 1, 2, 1),
        intArrayOf(1, 0, 2, 0, 1, 1, 2, 1),
        intArrayOf(1, 0, 2, 0, 1, 1, 2, 1),
    ),
    arrayOf(
        intArrayOf(1, 0, 0, 1, 1, 1, 2, 1),
        intArrayOf(1, 0, 1, 1, 2, 1, 1, 2),
        intArrayOf(0, 1, 1, 1, 2, 1, 1, 2),
        intArrayOf(1, 0, 0, 1, 1, 1, 1, 2),
    ),
    arrayOf(
        intArrayOf(1, 0, 2, 0, 0, 1, 1, 1),
        intArrayOf(1, 0, 1, 1, 2, 1, 2, 2),
        intArrayOf(1, 1, 2, 1, 0, 2, 1, 2),
        intArrayOf(0, 0, 0, 1, 1, 1, 1, 2),
    ),
    arrayOf(
        intArrayOf(0, 0, 1, 0, 1, 1, 2, 1),
        intArrayOf(2, 0, 1, 1, 2, 1, 1, 2),
        intArrayOf(0, 1, 1, 1, 1, 2, 2, 2),
        intArrayOf(1, 0, 0, 1, 1, 1, 0, 2),
    ),
    arrayOf(
        intArrayOf(0, 0, 0, 1, 1, 1, 2, 1),
        intArrayOf(1, 0, 2, 0, 1, 1, 1, 2),
        intArrayOf(0, 1, 1, 1, 2, 1, 2, 2),
        intArrayOf(1, 0, 1, 1, 0, 2, 1, 2),
    ),
    arrayOf(
        intArrayOf(2, 0, 0, 1, 1, 1, 2, 1),
        intArrayOf(1, 0, 1, 1, 1, 2, 2, 2),
        intArrayOf(0, 1, 1, 1, 2, 1, 0, 2),
        intArrayOf(0, 0, 1, 0, 1, 1, 1, 2),
    ),
)

private val TETRIS_COLORS = listOf(
    Color(0xFF26C6DA),
    Color(0xFFF6C445),
    Color(0xFFAB68FF),
    Color(0xFF66BB6A),
    Color(0xFFEF5350),
    Color(0xFF42A5F5),
    Color(0xFFFF8A47),
)

private data class DropTrail(
    val nonce: Int,
    val cols: IntArray,
    val fromY: Int,
    val toY: Int,
    val color: Color,
)

private fun fitsPiece(board: IntArray, type: Int, rot: Int, px: Int, py: Int): Boolean {
    val cells = TETRIS_SHAPES[type][rot]
    for (i in 0 until 4) {
        val x = px + cells[i * 2]
        val y = py + cells[i * 2 + 1]
        if (x < 0 || x >= TETRIS_COLS || y >= TETRIS_ROWS) return false
        if (y >= 0 && board[y * TETRIS_COLS + x] != 0) return false
    }
    return true
}

@Composable
fun BlocksGamePlayfield(
    paused: Boolean,
    restartNonce: Int,
    onResume: () -> Unit,
    onRunningChanged: (Boolean) -> Unit,
    onStatsChanged: (score: Int, level: Int, lines: Int) -> Unit,
    onGameOver: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val board = remember(restartNonce) { IntArray(TETRIS_COLS * TETRIS_ROWS) }
    var started by remember(restartNonce) { mutableStateOf(false) }
    var pieceType by remember(restartNonce) { mutableIntStateOf(Random.nextInt(7)) }
    var nextType by remember(restartNonce) { mutableIntStateOf(Random.nextInt(7)) }
    var pieceRot by remember(restartNonce) { mutableIntStateOf(0) }
    var pieceX by remember(restartNonce) { mutableIntStateOf(3) }
    var pieceY by remember(restartNonce) { mutableIntStateOf(0) }
    var score by remember(restartNonce) { mutableIntStateOf(0) }
    var lines by remember(restartNonce) { mutableIntStateOf(0) }
    var gameOver by remember(restartNonce) { mutableStateOf(false) }
    var tick by remember(restartNonce) { mutableIntStateOf(0) }

    var clearedRowsFlash by remember(restartNonce) { mutableStateOf<List<Int>>(emptyList()) }
    var flashNonce by remember(restartNonce) { mutableIntStateOf(0) }
    val rowFlashAlpha = remember(restartNonce) { Animatable(0f) }

    var dropTrail by remember(restartNonce) { mutableStateOf<DropTrail?>(null) }
    var trailNonce by remember(restartNonce) { mutableIntStateOf(0) }
    val trailAlpha = remember(restartNonce) { Animatable(0f) }

    LaunchedEffect(flashNonce) {
        if (flashNonce <= 0) return@LaunchedEffect
        rowFlashAlpha.snapTo(1f)
        rowFlashAlpha.animateTo(0f, tween(durationMillis = 190, easing = LinearOutSlowInEasing))
        clearedRowsFlash = emptyList()
    }

    LaunchedEffect(trailNonce) {
        if (trailNonce <= 0) return@LaunchedEffect
        trailAlpha.snapTo(1f)
        trailAlpha.animateTo(0f, tween(durationMillis = 160, easing = LinearOutSlowInEasing))
        dropTrail = null
    }

    fun ensureStarted(): Boolean {
        if (paused || gameOver) return false
        if (!started) {
            started = true
            onRunningChanged(true)
        }
        return true
    }

    fun spawnNext() {
        pieceType = nextType
        nextType = Random.nextInt(7)
        pieceRot = 0
        pieceX = 3
        pieceY = 0
        if (!fitsPiece(board, pieceType, pieceRot, pieceX, pieceY)) {
            gameOver = true
            onRunningChanged(false)
            onGameOver(score)
        }
    }

    fun lockAndClear() {
        val cells = TETRIS_SHAPES[pieceType][pieceRot]
        for (i in 0 until 4) {
            val x = pieceX + cells[i * 2]
            val y = pieceY + cells[i * 2 + 1]
            if (y in 0 until TETRIS_ROWS && x in 0 until TETRIS_COLS) {
                board[y * TETRIS_COLS + x] = pieceType + 1
            }
        }
        val fullRows = ArrayList<Int>(4)
        var r = TETRIS_ROWS - 1
        while (r >= 0) {
            var full = true
            for (c in 0 until TETRIS_COLS) {
                if (board[r * TETRIS_COLS + c] == 0) {
                    full = false
                    break
                }
            }
            if (full) {
                fullRows.add(r - fullRows.size)
                for (yy in r downTo 1) {
                    for (c in 0 until TETRIS_COLS) {
                        board[yy * TETRIS_COLS + c] = board[(yy - 1) * TETRIS_COLS + c]
                    }
                }
                for (c in 0 until TETRIS_COLS) {
                    board[c] = 0
                }
            } else {
                r--
            }
        }
        val cleared = fullRows.size
        if (cleared > 0) {
            clearedRowsFlash = fullRows
            flashNonce++
            lines += cleared
            val level = 1 + lines / 10
            val pts = when (cleared) {
                1 -> 100
                2 -> 300
                3 -> 500
                else -> 800
            } * level
            score += pts
            onStatsChanged(score, level, lines)
        }
        spawnNext()
    }

    fun moveHoriz(dx: Int) {
        if (!ensureStarted()) return
        if (fitsPiece(board, pieceType, pieceRot, pieceX + dx, pieceY)) {
            pieceX += dx
            tick++
        }
    }

    fun rotatePiece() {
        if (!ensureStarted()) return
        val nextRot = (pieceRot + 1) % 4
        val kicks = intArrayOf(0, -1, 1, -2, 2)
        for (k in kicks) {
            if (fitsPiece(board, pieceType, nextRot, pieceX + k, pieceY)) {
                pieceRot = nextRot
                pieceX += k
                tick++
                return
            }
        }
    }

    fun stepDown(): Boolean {
        if (!ensureStarted()) return false
        return if (fitsPiece(board, pieceType, pieceRot, pieceX, pieceY + 1)) {
            pieceY += 1
            tick++
            true
        } else {
            lockAndClear()
            tick++
            false
        }
    }

    fun hardDrop() {
        if (!ensureStarted()) return
        val startY = pieceY
        var dropped = 0
        while (fitsPiece(board, pieceType, pieceRot, pieceX, pieceY + 1)) {
            pieceY += 1
            dropped++
        }
        if (dropped > 0) {
            val cells = TETRIS_SHAPES[pieceType][pieceRot]
            val xs = IntArray(4) { pieceX + cells[it * 2] }
            trailNonce++
            dropTrail = DropTrail(
                nonce = trailNonce,
                cols = xs,
                fromY = startY,
                toY = pieceY + 1,
                color = TETRIS_COLORS[pieceType % TETRIS_COLORS.size],
            )
            score += dropped * 2
            onStatsChanged(score, 1 + lines / 10, lines)
        }
        lockAndClear()
        tick++
    }

    fun resetGame() {
        for (i in 0 until board.size) board[i] = 0
        started = false
        score = 0
        lines = 0
        gameOver = false
        clearedRowsFlash = emptyList()
        dropTrail = null
        pieceType = Random.nextInt(7)
        nextType = Random.nextInt(7)
        pieceRot = 0
        pieceX = 3
        pieceY = 0
        onRunningChanged(false)
        onStatsChanged(0, 1, 0)
        tick++
    }

    LaunchedEffect(restartNonce) {
        onRunningChanged(false)
        onStatsChanged(0, 1, 0)
    }

    LaunchedEffect(started, paused, gameOver, restartNonce) {
        if (!started || paused || gameOver) return@LaunchedEffect
        while (!paused && !gameOver) {
            val level = 1 + lines / 10
            val dropMs = (560L - (level - 1) * 45L).coerceAtLeast(130L)
            delay(dropMs)
            if (!paused && !gameOver) {
                stepDown()
            }
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.Top,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .aspectRatio(TETRIS_COLS.toFloat() / TETRIS_ROWS.toFloat(), matchHeightConstraintsFirst = true)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF151822))
                    .border(1.dp, OriginMiniGame.BLOCKS.accent.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .pointerInput(paused, gameOver, restartNonce) {
                        detectTapGestures(onTap = {
                            if (!started) {
                                ensureStarted()
                            } else {
                                rotatePiece()
                            }
                        })
                    }
                    .pointerInput(paused, gameOver, restartNonce) {
                        var accumX = 0f
                        var accumY = 0f
                        detectDragGestures(
                            onDragStart = {
                                accumX = 0f
                                accumY = 0f
                            },
                            onDrag = { change, amount ->
                                change.consume()
                                accumX += amount.x
                                accumY += amount.y
                                val stepX = size.width / TETRIS_COLS.toFloat()
                                if (abs(accumX) >= stepX * 0.85f) {
                                    moveHoriz(if (accumX > 0f) 1 else -1)
                                    accumX = 0f
                                }
                                if (accumY >= stepX * 1.15f) {
                                    stepDown()
                                    accumY = 0f
                                }
                            },
                        )
                    },
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    @Suppress("UNUSED_VARIABLE")
                    val frame = tick
                    val cw = size.width / TETRIS_COLS
                    val ch = size.height / TETRIS_ROWS
                    val gridColor = Color.White.copy(alpha = 0.045f)

                    for (c in 1 until TETRIS_COLS) {
                        drawLine(gridColor, Offset(c * cw, 0f), Offset(c * cw, size.height), 1f)
                    }
                    for (r in 1 until TETRIS_ROWS) {
                        drawLine(gridColor, Offset(0f, r * ch), Offset(size.width, r * ch), 1f)
                    }

                    // Hard-drop motion trail
                    val activeTrail = dropTrail
                    val tAlpha = trailAlpha.value
                    if (activeTrail != null && tAlpha > 0.01f) {
                        val y0 = (activeTrail.fromY * ch).coerceAtLeast(0f)
                        val y1 = (activeTrail.toY * ch).coerceAtMost(size.height)
                        if (y1 > y0) {
                            val seenCols = HashSet<Int>(4)
                            for (col in activeTrail.cols) {
                                if (col in 0 until TETRIS_COLS && seenCols.add(col)) {
                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            listOf(
                                                Color.Transparent,
                                                activeTrail.color.copy(alpha = 0.34f * tAlpha),
                                            ),
                                            startY = y0,
                                            endY = y1,
                                        ),
                                        topLeft = Offset(col * cw + 2f, y0),
                                        size = Size(cw - 4f, y1 - y0),
                                    )
                                }
                            }
                        }
                    }

                    val pad = 2f
                    val cr = CornerRadius(5f, 5f)
                    for (r in 0 until TETRIS_ROWS) {
                        for (c in 0 until TETRIS_COLS) {
                            val v = board[r * TETRIS_COLS + c]
                            if (v > 0) {
                                drawRoundRect(
                                    color = TETRIS_COLORS[(v - 1) % TETRIS_COLORS.size],
                                    topLeft = Offset(c * cw + pad, r * ch + pad),
                                    size = Size(cw - pad * 2f, ch - pad * 2f),
                                    cornerRadius = cr,
                                )
                            }
                        }
                    }

                    if (started || gameOver) {
                        var ghostY = pieceY
                        while (fitsPiece(board, pieceType, pieceRot, pieceX, ghostY + 1)) {
                            ghostY++
                        }
                        val activeCells = TETRIS_SHAPES[pieceType][pieceRot]
                        val activeColor = TETRIS_COLORS[pieceType % TETRIS_COLORS.size]
                        if (ghostY > pieceY) {
                            for (i in 0 until 4) {
                                val gx = pieceX + activeCells[i * 2]
                                val gy = ghostY + activeCells[i * 2 + 1]
                                if (gy >= 0) {
                                    drawRoundRect(
                                        color = activeColor.copy(alpha = 0.34f),
                                        topLeft = Offset(gx * cw + pad, gy * ch + pad),
                                        size = Size(cw - pad * 2f, ch - pad * 2f),
                                        cornerRadius = cr,
                                        style = Stroke(width = 2f),
                                    )
                                }
                            }
                        }

                        for (i in 0 until 4) {
                            val px = pieceX + activeCells[i * 2]
                            val py = pieceY + activeCells[i * 2 + 1]
                            if (py >= 0) {
                                drawRoundRect(
                                    color = activeColor,
                                    topLeft = Offset(px * cw + pad, py * ch + pad),
                                    size = Size(cw - pad * 2f, ch - pad * 2f),
                                    cornerRadius = cr,
                                )
                            }
                        }
                    }

                    // Line-clear glow flash
                    val fAlpha = rowFlashAlpha.value
                    if (fAlpha > 0.01f && clearedRowsFlash.isNotEmpty()) {
                        for (rowIdx in clearedRowsFlash) {
                            drawRect(
                                color = Color.White.copy(alpha = 0.65f * fAlpha),
                                topLeft = Offset(0f, rowIdx * ch),
                                size = Size(size.width, ch),
                            )
                        }
                    }
                }

                if (!started && !gameOver) {
                    FloatingStartHintPill(
                        text = strings.miniGameHintBlocks,
                        accent = OriginMiniGame.BLOCKS.accent,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 12.dp),
                    )
                } else if (paused && !gameOver) {
                    GameOverlayBanner(
                        title = strings.miniGamePaused,
                        subtitle = String.format(strings.miniGameScoreFmt, score),
                        accent = OriginMiniGame.BLOCKS.accent,
                        actionLabel = strings.miniGameResume,
                        onAction = onResume,
                    )
                } else if (gameOver) {
                    GameOverlayBanner(
                        title = strings.miniGameGameOver,
                        subtitle = String.format(strings.miniGameScoreFmt, score),
                        accent = OriginMiniGame.BLOCKS.accent,
                        actionLabel = strings.miniGamePlayAgain,
                        onAction = { resetGame() },
                    )
                }
            }

            Spacer(Modifier.width(10.dp))

            Column(
                modifier = Modifier
                    .width(72.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEE181C26))
                    .border(1.dp, OriginMiniGame.BLOCKS.accent.copy(alpha = 0.42f), RoundedCornerShape(14.dp))
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                MiuixText(
                    text = "NEXT",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White.copy(alpha = 0.72f),
                )
                Spacer(Modifier.height(6.dp))
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f),
                ) {
                    val cells = TETRIS_SHAPES[nextType][0]
                    val col = TETRIS_COLORS[nextType % TETRIS_COLORS.size]
                    val cs = size.width / 4f
                    for (i in 0 until 4) {
                        val x = cells[i * 2]
                        val y = cells[i * 2 + 1]
                        drawRoundRect(
                            color = col,
                            topLeft = Offset(x * cs + 1.5f, y * cs + 1.5f),
                            size = Size(cs - 3f, cs - 3f),
                            cornerRadius = CornerRadius(4f, 4f),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GamePadButton(
                glyph = PadGlyph.LEFT,
                accent = OriginMiniGame.BLOCKS.accent,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) { moveHoriz(-1) }
            GamePadButton(
                glyph = PadGlyph.ROTATE,
                accent = OriginMiniGame.BLOCKS.accent,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) { rotatePiece() }
            GamePadButton(
                glyph = PadGlyph.DOWN,
                accent = OriginMiniGame.BLOCKS.accent,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) { stepDown() }
            GamePadButton(
                glyph = PadGlyph.HARD_DROP,
                accent = OriginMiniGame.BLOCKS.accent,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) { hardDrop() }
            GamePadButton(
                glyph = PadGlyph.RIGHT,
                accent = OriginMiniGame.BLOCKS.accent,
                modifier = Modifier
                    .weight(1f)
                    .height(58.dp),
            ) { moveHoriz(1) }
        }
    }
}

private data class MinerConfig(
    val size: Int,
    val mineCount: Int,
)

private fun configForMiner(difficulty: MiniGameDifficulty): MinerConfig = when (difficulty) {
    MiniGameDifficulty.EASY -> MinerConfig(size = 7, mineCount = 6)
    MiniGameDifficulty.NORMAL -> MinerConfig(size = 9, mineCount = 10)
    MiniGameDifficulty.HARD,
    MiniGameDifficulty.EXTREME,
    -> MinerConfig(size = 11, mineCount = 22)
}

private fun placeMines(cfg: MinerConfig, safeCell: Int): BooleanArray {
    val n = cfg.size
    val mines = BooleanArray(n * n)
    val sr = safeCell / n
    val sc = safeCell % n
    val candidates = ArrayList<Int>(n * n)
    for (r in 0 until n) {
        for (c in 0 until n) {
            if (abs(r - sr) <= 1 && abs(c - sc) <= 1) continue
            candidates.add(r * n + c)
        }
    }
    candidates.shuffle()
    val limit = cfg.mineCount.coerceAtMost(candidates.size)
    for (i in 0 until limit) {
        mines[candidates[i]] = true
    }
    return mines
}

private fun countAdjMines(mines: BooleanArray, n: Int, idx: Int): Int {
    val r = idx / n
    val c = idx % n
    var sum = 0
    for (dr in -1..1) {
        for (dc in -1..1) {
            if (dr == 0 && dc == 0) continue
            val nr = r + dr
            val nc = c + dc
            if (nr in 0 until n && nc in 0 until n && mines[nr * n + nc]) {
                sum++
            }
        }
    }
    return sum
}

private fun minerNumberColor(n: Int): Color = when (n) {
    1 -> Color(0xFF64B5F6)
    2 -> Color(0xFF81C784)
    3 -> Color(0xFFE57373)
    4 -> Color(0xFFBA68C8)
    5 -> Color(0xFFFFB74D)
    6 -> Color(0xFF4DD0E1)
    else -> Color.White
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MinerGamePlayfield(
    difficulty: MiniGameDifficulty,
    flagMode: Boolean,
    restartNonce: Int,
    onStatsChanged: (seconds: Int, minesLeft: Int) -> Unit,
    onWin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val cfg = remember(difficulty) { configForMiner(difficulty) }
    val n = cfg.size

    var initialized by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var mines by remember(difficulty, restartNonce) { mutableStateOf(BooleanArray(n * n)) }
    var revealed by remember(difficulty, restartNonce) { mutableStateOf(BooleanArray(n * n)) }
    var flagged by remember(difficulty, restartNonce) { mutableStateOf(BooleanArray(n * n)) }
    var elapsedSec by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var gameOver by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var won by remember(difficulty, restartNonce) { mutableStateOf(false) }

    // Lightweight single-Animatable wave pop for newly revealed / flagged cells
    var waveCells by remember(difficulty, restartNonce) { mutableStateOf<Set<Int>>(emptySet()) }
    var waveNonce by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var animatedWaveNonce by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    val waveAnim = remember(difficulty, restartNonce) { Animatable(1f) }

    val minesRemaining = remember(flagged, cfg) {
        (cfg.mineCount - flagged.count { it }).coerceAtLeast(0)
    }

    LaunchedEffect(difficulty, restartNonce) {
        onStatsChanged(0, cfg.mineCount)
        waveAnim.snapTo(1f)
    }

    LaunchedEffect(waveNonce) {
        if (waveNonce <= 0) return@LaunchedEffect
        waveAnim.snapTo(0.76f)
        animatedWaveNonce = waveNonce
        waveAnim.animateTo(1f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
        waveCells = emptySet()
    }

    LaunchedEffect(elapsedSec, minesRemaining, difficulty, restartNonce) {
        onStatsChanged(elapsedSec, minesRemaining)
    }

    LaunchedEffect(initialized, gameOver, won, difficulty, restartNonce) {
        if (!initialized || gameOver || won) return@LaunchedEffect
        while (!gameOver && !won) {
            delay(1000L)
            elapsedSec += 1
        }
    }

    fun resetGame() {
        initialized = false
        mines = BooleanArray(n * n)
        revealed = BooleanArray(n * n)
        flagged = BooleanArray(n * n)
        elapsedSec = 0
        gameOver = false
        won = false
        waveCells = emptySet()
        onStatsChanged(0, cfg.mineCount)
    }

    fun toggleFlag(idx: Int) {
        if (gameOver || won || revealed[idx]) return
        val next = flagged.copyOf()
        next[idx] = !next[idx]
        flagged = next
        waveCells = setOf(idx)
        waveNonce++
    }

    fun revealCell(startIdx: Int) {
        if (gameOver || won || revealed[startIdx] || flagged[startIdx]) return
        val curMines = if (!initialized) {
            initialized = true
            placeMines(cfg, startIdx).also { mines = it }
        } else {
            mines
        }
        val nextRev = revealed.copyOf()
        val freshlyRevealed = HashSet<Int>()
        if (curMines[startIdx]) {
            for (i in 0 until curMines.size) {
                if (curMines[i]) {
                    nextRev[i] = true
                    freshlyRevealed.add(i)
                }
            }
            revealed = nextRev
            waveCells = freshlyRevealed
            waveNonce++
            gameOver = true
            com.originhooks.app.ui.home.CompanionEventBus.emitMiniGame(
                OriginMiniGame.MINER.id,
                com.originhooks.app.ui.home.MiniGameMoodEvent.GAME_OVER,
                value = elapsedSec,
            )
            return
        }
        val queue = ArrayDeque<Int>()
        queue.addLast(startIdx)
        nextRev[startIdx] = true
        freshlyRevealed.add(startIdx)
        while (queue.isNotEmpty()) {
            val cur = queue.removeFirst()
            if (countAdjMines(curMines, n, cur) == 0) {
                val r = cur / n
                val c = cur % n
                for (dr in -1..1) {
                    for (dc in -1..1) {
                        if (dr == 0 && dc == 0) continue
                        val nr = r + dr
                        val nc = c + dc
                        if (nr in 0 until n && nc in 0 until n) {
                            val ni = nr * n + nc
                            if (!nextRev[ni] && !flagged[ni] && !curMines[ni]) {
                                nextRev[ni] = true
                                freshlyRevealed.add(ni)
                                queue.addLast(ni)
                            }
                        }
                    }
                }
            }
        }
        revealed = nextRev
        waveCells = freshlyRevealed
        waveNonce++
        var safeLeft = 0
        for (i in 0 until curMines.size) {
            if (!curMines[i] && !nextRev[i]) safeLeft++
        }
        if (safeLeft == 0) {
            won = true
            val finalSec = elapsedSec.coerceAtLeast(1)
            elapsedSec = finalSec
            onStatsChanged(finalSec, minesRemaining)
            onWin(finalSec)
        }
    }

    val cellGap = if (n >= 11) 2.dp else 3.dp
    val cellCorner = if (n >= 11) 4.dp else 6.dp
    val cellFont = when {
        n >= 11 -> 11.sp
        n <= 7 -> 16.sp
        else -> 14.sp
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF161A23))
                .border(1.dp, OriginMiniGame.MINER.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .padding(7.dp),
        ) {
            val activeWave = waveCells
            val curWaveScale = if (animatedWaveNonce == waveNonce) waveAnim.value else 0.76f

            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(cellGap),
            ) {
                for (r in 0 until n) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(cellGap),
                    ) {
                        for (c in 0 until n) {
                            val idx = r * n + c
                            val isRev = revealed[idx]
                            val isMine = mines[idx]
                            val isFlag = flagged[idx]
                            val adj = if (isRev && !isMine) countAdjMines(mines, n, idx) else 0
                            val cellScale = if (idx in activeWave) curWaveScale else 1f
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = cellScale
                                        scaleY = cellScale
                                    }
                                    .clip(RoundedCornerShape(cellCorner))
                                    .background(
                                        when {
                                            isRev && isMine -> Color(0xFFB93838)
                                            isRev -> Color(0xFF1F2430)
                                            isFlag -> Color(0xFF28354A)
                                            else -> Color(0xFF2F3646)
                                        },
                                    )
                                    .combinedClickable(
                                        onClick = {
                                            if (flagMode) toggleFlag(idx) else revealCell(idx)
                                        },
                                        onLongClick = { toggleFlag(idx) },
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                when {
                                    isRev && isMine -> MiuixText(
                                        text = "●",
                                        fontSize = cellFont,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                    )

                                    isRev && adj > 0 -> MiuixText(
                                        text = adj.toString(),
                                        fontSize = cellFont,
                                        fontWeight = FontWeight.Bold,
                                        color = minerNumberColor(adj),
                                    )

                                    !isRev && isFlag -> MiuixText(
                                        text = "⚑",
                                        fontSize = cellFont,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFFFF7A59),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (gameOver || won) {
                GameOverlayBanner(
                    title = if (won) strings.miniGameYouWin else strings.miniGameGameOver,
                    subtitle = "${elapsedSec}s",
                    accent = OriginMiniGame.MINER.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = { resetGame() },
                )
            }
        }
    }
}
