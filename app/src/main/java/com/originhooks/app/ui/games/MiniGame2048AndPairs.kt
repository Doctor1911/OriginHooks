package com.originhooks.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private enum class Dir2048 { UP, DOWN, LEFT, RIGHT }

private const val TILE_BLOCKER = -1

private data class Config2048(
    val gridSize: Int,
    val fourChance: Float,
    val blockerCount: Int,
)

private fun configFor2048(difficulty: MiniGameDifficulty): Config2048 = when (difficulty) {
    MiniGameDifficulty.EASY -> Config2048(gridSize = 4, fourChance = 0.08f, blockerCount = 0)
    MiniGameDifficulty.NORMAL -> Config2048(gridSize = 5, fourChance = 0.12f, blockerCount = 0)
    MiniGameDifficulty.HARD -> Config2048(gridSize = 4, fourChance = 0.30f, blockerCount = 1)
    MiniGameDifficulty.EXTREME -> Config2048(gridSize = 5, fourChance = 0.35f, blockerCount = 2)
}

private val BLOCKER_PAIRS_5X5 = arrayOf(
    intArrayOf(6, 18),
    intArrayOf(8, 16),
    intArrayOf(6, 13),
    intArrayOf(8, 11),
    intArrayOf(7, 16),
    intArrayOf(7, 18),
    intArrayOf(11, 18),
    intArrayOf(13, 16),
)

private data class MovingTile2048(
    val value: Int,
    val fromRow: Int,
    val fromCol: Int,
    val toRow: Int,
    val toCol: Int,
)

private data class MoveTransition2048(
    val nonce: Int,
    val sliders: List<MovingTile2048>,
    val mergedCells: Set<Int>,
    val spawnedCell: Int,
)

private fun spawnTile2048(board: IntArray, fourChance: Float): Int {
    val empties = IntArray(board.size)
    var count = 0
    for (i in 0 until board.size) {
        if (board[i] == 0) {
            empties[count++] = i
        }
    }
    if (count == 0) return -1
    val pick = empties[Random.nextInt(count)]
    board[pick] = if (Random.nextFloat() < fourChance) 4 else 2
    return pick
}

private fun initBoard2048(cfg: Config2048): IntArray {
    val board = IntArray(cfg.gridSize * cfg.gridSize)
    if (cfg.blockerCount == 1 && cfg.gridSize == 4) {
        val centerCells = intArrayOf(5, 6, 9, 10)
        board[centerCells[Random.nextInt(centerCells.size)]] = TILE_BLOCKER
    } else if (cfg.blockerCount >= 2 && cfg.gridSize == 5) {
        val pick = BLOCKER_PAIRS_5X5[Random.nextInt(BLOCKER_PAIRS_5X5.size)]
        board[pick[0]] = TILE_BLOCKER
        board[pick[1]] = TILE_BLOCKER
    }
    spawnTile2048(board, cfg.fourChance)
    spawnTile2048(board, cfg.fourChance)
    return board
}

private fun canMove2048(board: IntArray, n: Int): Boolean {
    for (r in 0 until n) {
        for (c in 0 until n) {
            val v = board[r * n + c]
            if (v == TILE_BLOCKER) continue
            if (v == 0) return true
            if (c + 1 < n && v == board[r * n + c + 1]) return true
            if (r + 1 < n && v == board[(r + 1) * n + c]) return true
        }
    }
    return false
}

private data class LineMoveStep(
    val value: Int,
    val fromIdx: Int,
    val toIdx: Int,
    val isMergeResult: Boolean,
)

private data class LineSlideResult(
    val out: IntArray,
    val gained: Int,
    val steps: List<LineMoveStep>,
)

/** Slides & merges a single row/column while recording source->destination moves for smooth animation. */
private fun slideLineWithTrace(line: IntArray): LineSlideResult {
    val n = line.size
    val out = IntArray(n)
    val srcVal = IntArray(n)
    val srcPos = IntArray(n)
    val steps = ArrayList<LineMoveStep>(n)
    var gained = 0
    var segStart = 0
    while (segStart < n) {
        if (line[segStart] == TILE_BLOCKER) {
            out[segStart] = TILE_BLOCKER
            segStart++
            continue
        }
        var segEnd = segStart
        while (segEnd < n && line[segEnd] != TILE_BLOCKER) {
            segEnd++
        }
        var count = 0
        for (i in segStart until segEnd) {
            if (line[i] > 0) {
                srcVal[count] = line[i]
                srcPos[count] = i
                count++
            }
        }
        var writePos = segStart
        var i = 0
        while (i < count) {
            if (i + 1 < count && srcVal[i] == srcVal[i + 1]) {
                val merged = srcVal[i] * 2
                out[writePos] = merged
                gained += merged
                steps.add(LineMoveStep(srcVal[i], srcPos[i], writePos, isMergeResult = true))
                steps.add(LineMoveStep(srcVal[i + 1], srcPos[i + 1], writePos, isMergeResult = false))
                writePos++
                i += 2
            } else {
                out[writePos] = srcVal[i]
                steps.add(LineMoveStep(srcVal[i], srcPos[i], writePos, isMergeResult = false))
                writePos++
                i += 1
            }
        }
        segStart = segEnd
    }
    return LineSlideResult(out = out, gained = gained, steps = steps)
}

private data class MoveResult2048(
    val board: IntArray,
    val gained: Int,
    val moved: Boolean,
    val sliders: List<MovingTile2048>,
    val mergedCells: Set<Int>,
    val spawnedCell: Int,
)

private fun cellIndexForLine(n: Int, dir: Dir2048, lineIdx: Int, pos: Int): Int = when (dir) {
    Dir2048.LEFT -> lineIdx * n + pos
    Dir2048.RIGHT -> lineIdx * n + (n - 1 - pos)
    Dir2048.UP -> pos * n + lineIdx
    Dir2048.DOWN -> (n - 1 - pos) * n + lineIdx
}

private fun applyMove2048(
    board: IntArray,
    cfg: Config2048,
    dir: Dir2048,
): MoveResult2048 {
    val n = cfg.gridSize
    val next = board.copyOf()
    var gainedTotal = 0
    var moved = false
    val line = IntArray(n)
    val sliders = ArrayList<MovingTile2048>(n * n)
    val mergedCells = HashSet<Int>()

    for (i in 0 until n) {
        for (j in 0 until n) {
            line[j] = next[cellIndexForLine(n, dir, i, j)]
        }
        val res = slideLineWithTrace(line)
        gainedTotal += res.gained
        for (j in 0 until n) {
            val dst = cellIndexForLine(n, dir, i, j)
            if (next[dst] != res.out[j]) moved = true
            next[dst] = res.out[j]
        }
        for (step in res.steps) {
            val fromCell = cellIndexForLine(n, dir, i, step.fromIdx)
            val toCell = cellIndexForLine(n, dir, i, step.toIdx)
            sliders.add(
                MovingTile2048(
                    value = step.value,
                    fromRow = fromCell / n,
                    fromCol = fromCell % n,
                    toRow = toCell / n,
                    toCol = toCell % n,
                ),
            )
            if (step.isMergeResult) {
                mergedCells.add(toCell)
            }
        }
    }
    val spawned = if (moved) spawnTile2048(next, cfg.fourChance) else -1
    return MoveResult2048(
        board = next,
        gained = gainedTotal,
        moved = moved,
        sliders = sliders,
        mergedCells = mergedCells,
        spawnedCell = spawned,
    )
}

private fun tileBg2048(value: Int): Color = when (value) {
    TILE_BLOCKER -> Color(0xFF14171E)
    0 -> Color(0xFF282C34)
    2 -> Color(0xFF423D37)
    4 -> Color(0xFF564B3E)
    8 -> Color(0xFFCC7844)
    16 -> Color(0xFFD9693A)
    32 -> Color(0xFFDC5442)
    64 -> Color(0xFFD93F35)
    128 -> Color(0xFFD4AE4A)
    256 -> Color(0xFFD8A635)
    512 -> Color(0xFFD99B24)
    1024 -> Color(0xFFDC8E18)
    2048 -> Color(0xFFE5A414)
    else -> Color(0xFF8C5CE6)
}

@Composable
fun Game2048Playfield(
    difficulty: MiniGameDifficulty,
    restartNonce: Int,
    onScoreChanged: (Int) -> Unit,
    onGameOver: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val cfg = remember(difficulty) { configFor2048(difficulty) }
    val n = cfg.gridSize

    var board by remember(difficulty, restartNonce) { mutableStateOf(initBoard2048(cfg)) }
    var score by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var gameOver by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var reached2048 by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var dismissedWinBanner by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var transition by remember(difficulty, restartNonce) { mutableStateOf<MoveTransition2048?>(null) }
    var moveCounter by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var animatedNonce by remember(difficulty, restartNonce) { mutableIntStateOf(0) }

    val slideProgress = remember(difficulty, restartNonce) { Animatable(1f) }
    val popProgress = remember(difficulty, restartNonce) { Animatable(1f) }

    LaunchedEffect(difficulty, restartNonce) {
        onScoreChanged(0)
        slideProgress.snapTo(1f)
        popProgress.snapTo(1f)
    }

    LaunchedEffect(transition?.nonce) {
        val active = transition ?: return@LaunchedEffect
        slideProgress.snapTo(0f)
        popProgress.snapTo(0f)
        animatedNonce = active.nonce
        slideProgress.animateTo(1f, tween(durationMillis = 105, easing = FastOutSlowInEasing))
        popProgress.animateTo(1f, tween(durationMillis = 120, easing = LinearOutSlowInEasing))
        if (transition?.nonce == active.nonce) {
            transition = null
        }
    }

    fun handleMove(dir: Dir2048) {
        if (gameOver) return
        val res = applyMove2048(board, cfg, dir)
        if (!res.moved) return
        board = res.board
        moveCounter++
        transition = MoveTransition2048(
            nonce = moveCounter,
            sliders = res.sliders,
            mergedCells = res.mergedCells,
            spawnedCell = res.spawnedCell,
        )
        if (res.gained > 0) {
            score += res.gained
            onScoreChanged(score)
        }
        if (!reached2048) {
            for (i in 0 until res.board.size) {
                if (res.board[i] >= 2048) {
                    reached2048 = true
                    break
                }
            }
        }
        if (!canMove2048(res.board, n)) {
            gameOver = true
            onGameOver(score)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(difficulty, restartNonce, gameOver) {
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
                        val threshold = 38f
                        if (abs(dragX) > threshold || abs(dragY) > threshold) {
                            consumed = true
                            if (abs(dragX) > abs(dragY)) {
                                handleMove(if (dragX > 0f) Dir2048.RIGHT else Dir2048.LEFT)
                            } else {
                                handleMove(if (dragY > 0f) Dir2048.DOWN else Dir2048.UP)
                            }
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val gap = if (n >= 5) 6.dp else 8.dp
        val tileCorner = if (n >= 5) 9.dp else 12.dp

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1A1D24))
                .border(1.dp, OriginMiniGame.GAME_2048.accent.copy(alpha = 0.42f), RoundedCornerShape(18.dp))
                .padding(10.dp),
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val cellSize = (maxWidth - gap * (n - 1)) / n.toFloat()
                val stepDp = cellSize + gap

                // Static background slot grid + stationary stone blockers
                for (r in 0 until n) {
                    for (c in 0 until n) {
                        val isBlocker = board[r * n + c] == TILE_BLOCKER
                        Box(
                            modifier = Modifier
                                .offset(x = stepDp * c, y = stepDp * r)
                                .size(cellSize)
                                .clip(RoundedCornerShape(tileCorner))
                                .background(tileBg2048(if (isBlocker) TILE_BLOCKER else 0))
                                .then(
                                    if (isBlocker) {
                                        Modifier.border(
                                            1.dp,
                                            Color.White.copy(alpha = 0.14f),
                                            RoundedCornerShape(tileCorner),
                                        )
                                    } else {
                                        Modifier
                                    },
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isBlocker) {
                                MiuixText(
                                    text = "✕",
                                    fontSize = if (n >= 5) 17.sp else 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White.copy(alpha = 0.30f),
                                )
                            }
                        }
                    }
                }

                val activeTrans = transition
                val synced = activeTrans != null && animatedNonce == activeTrans.nonce
                val slideT = if (activeTrans == null) 1f else if (synced) slideProgress.value else 0f
                val popT = if (activeTrans == null) 1f else if (synced) popProgress.value else 0f

                if (activeTrans != null && slideT < 0.995f) {
                    // Phase 1: Smooth sliding tiles from source -> destination
                    for (tile in activeTrans.sliders) {
                        val curCol = tile.fromCol + (tile.toCol - tile.fromCol) * slideT
                        val curRow = tile.fromRow + (tile.toRow - tile.fromRow) * slideT
                        Tile2048Visual(
                            value = tile.value,
                            gridSize = n,
                            cellSize = cellSize,
                            corner = tileCorner,
                            scale = 1f,
                            modifier = Modifier.offset(x = stepDp * curCol, y = stepDp * curRow),
                        )
                    }
                } else {
                    // Settled tiles with crisp merge pop & spawn scale-in
                    for (r in 0 until n) {
                        for (c in 0 until n) {
                            val idx = r * n + c
                            val value = board[idx]
                            if (value <= 0) continue
                            val tileScale = when {
                                activeTrans != null && idx == activeTrans.spawnedCell ->
                                    (0.25f + 0.75f * popT).coerceIn(0.25f, 1f)

                                activeTrans != null && idx in activeTrans.mergedCells ->
                                    1f + sin(popT * Math.PI).toFloat() * 0.15f

                                else -> 1f
                            }
                            Tile2048Visual(
                                value = value,
                                gridSize = n,
                                cellSize = cellSize,
                                corner = tileCorner,
                                scale = tileScale,
                                modifier = Modifier.offset(x = stepDp * c, y = stepDp * r),
                            )
                        }
                    }
                }
            }

            if (gameOver) {
                GameOverlayBanner(
                    title = strings.miniGameGameOver,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.GAME_2048.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = {
                        board = initBoard2048(cfg)
                        score = 0
                        gameOver = false
                        reached2048 = false
                        dismissedWinBanner = false
                        transition = null
                        onScoreChanged(0)
                    },
                )
            } else if (reached2048 && !dismissedWinBanner) {
                GameOverlayBanner(
                    title = strings.miniGameYouWin,
                    subtitle = String.format(strings.miniGameScoreFmt, score),
                    accent = OriginMiniGame.GAME_2048.accent,
                    actionLabel = strings.miniGameResume,
                    onAction = { dismissedWinBanner = true },
                )
            }
        }
    }
}

@Composable
private fun Tile2048Visual(
    value: Int,
    gridSize: Int,
    cellSize: Dp,
    corner: Dp,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val baseSize = when {
        value >= 1024 -> 20
        value >= 128 -> 24
        else -> 28
    }
    val scaled = if (gridSize >= 5) (baseSize - 5).sp else baseSize.sp
    Box(
        modifier = modifier
            .size(cellSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(corner))
            .background(tileBg2048(value)),
        contentAlignment = Alignment.Center,
    ) {
        MiuixText(
            text = value.toString(),
            fontSize = scaled,
            fontWeight = FontWeight.Bold,
            color = if (value <= 4) Color(0xFFF3ECE4) else Color.White,
        )
    }
}

private data class PairsConfig(
    val rows: Int,
    val cols: Int,
    val revealMs: Long,
) {
    val totalPairs: Int get() = (rows * cols) / 2
}

private fun configForPairs(difficulty: MiniGameDifficulty): PairsConfig = when (difficulty) {
    MiniGameDifficulty.EASY -> PairsConfig(rows = 3, cols = 4, revealMs = 700L)
    MiniGameDifficulty.NORMAL -> PairsConfig(rows = 4, cols = 4, revealMs = 560L)
    MiniGameDifficulty.HARD,
    MiniGameDifficulty.EXTREME,
    -> PairsConfig(rows = 4, cols = 5, revealMs = 420L)
}

private data class PairDeck(
    val symbols: IntArray,
    val matched: BooleanArray,
)

private fun newPairDeck(totalPairs: Int): PairDeck {
    val size = totalPairs * 2
    val list = ArrayList<Int>(size)
    for (s in 0 until totalPairs) {
        list.add(s)
        list.add(s)
    }
    list.shuffle()
    val arr = IntArray(size) { list[it] }
    return PairDeck(symbols = arr, matched = BooleanArray(size))
}

private val PAIR_COLORS = listOf(
    Color(0xFFEF5350),
    Color(0xFFFFA726),
    Color(0xFFFFEE58),
    Color(0xFF66BB6A),
    Color(0xFF26C6DA),
    Color(0xFF42A5F5),
    Color(0xFFAB47BC),
    Color(0xFFEC407A),
    Color(0xFFA3E635),
    Color(0xFFF472B6),
)

@Composable
fun PairsGamePlayfield(
    difficulty: MiniGameDifficulty,
    restartNonce: Int,
    onProgressChanged: (moves: Int, matchedPairs: Int, totalPairs: Int) -> Unit,
    onWin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val cfg = remember(difficulty) { configForPairs(difficulty) }
    val totalPairs = cfg.totalPairs

    var deck by remember(difficulty, restartNonce) { mutableStateOf(newPairDeck(totalPairs)) }
    var firstIdx by remember(difficulty, restartNonce) { mutableIntStateOf(-1) }
    var secondIdx by remember(difficulty, restartNonce) { mutableIntStateOf(-1) }
    var moves by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var matchedPairs by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var locked by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var won by remember(difficulty, restartNonce) { mutableStateOf(false) }

    LaunchedEffect(difficulty, restartNonce) {
        onProgressChanged(0, 0, totalPairs)
    }

    LaunchedEffect(firstIdx, secondIdx, difficulty, restartNonce) {
        if (firstIdx >= 0 && secondIdx >= 0) {
            locked = true
            delay(cfg.revealMs)
            if (deck.symbols[firstIdx] == deck.symbols[secondIdx]) {
                val updated = deck.matched.copyOf()
                updated[firstIdx] = true
                updated[secondIdx] = true
                deck = deck.copy(matched = updated)
                var countMatched = 0
                for (i in 0 until updated.size) {
                    if (updated[i]) countMatched++
                }
                matchedPairs = countMatched / 2
                onProgressChanged(moves, matchedPairs, totalPairs)
                if (matchedPairs >= totalPairs) {
                    won = true
                    onWin(moves)
                }
            }
            firstIdx = -1
            secondIdx = -1
            locked = false
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        val gap = if (cfg.cols >= 5) 6.dp else 8.dp
        val cardGlyphSize = if (cfg.cols >= 5) 26.dp else 34.dp

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1A1D24))
                .border(1.dp, OriginMiniGame.PAIRS.accent.copy(alpha = 0.42f), RoundedCornerShape(18.dp))
                .padding(12.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (totalPairs >= 10) 6.dp else 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (i in 0 until totalPairs) {
                        val lit = i < matchedPairs
                        val dotScale by animateFloatAsState(
                            targetValue = if (lit) 1.15f else 0.90f,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioMediumBouncy,
                                stiffness = Spring.StiffnessMedium,
                            ),
                            label = "pair_dot_$i",
                        )
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .graphicsLayer {
                                    scaleX = dotScale
                                    scaleY = dotScale
                                }
                                .clip(CircleShape)
                                .background(
                                    if (lit) Color(0xFF4AD6F5) else OriginMiniGame.PAIRS.accent.copy(alpha = 0.28f),
                                ),
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(cfg.cols.toFloat() / cfg.rows.toFloat()),
                    verticalArrangement = Arrangement.spacedBy(gap),
                ) {
                    for (r in 0 until cfg.rows) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(gap),
                        ) {
                            for (c in 0 until cfg.cols) {
                                val idx = r * cfg.cols + c
                                val isMatched = deck.matched[idx]
                                val isRevealed = isMatched || idx == firstIdx || idx == secondIdx
                                val sym = deck.symbols[idx]
                                val symColor = PAIR_COLORS[sym % PAIR_COLORS.size]
                                PairsFlipCard(
                                    symbol = sym,
                                    symColor = symColor,
                                    isRevealed = isRevealed,
                                    isMatched = isMatched,
                                    glyphSize = cardGlyphSize,
                                    enabled = !locked && !isRevealed && !won,
                                    onClick = {
                                        if (firstIdx < 0) {
                                            firstIdx = idx
                                        } else if (secondIdx < 0 && idx != firstIdx) {
                                            secondIdx = idx
                                            moves += 1
                                            onProgressChanged(moves, matchedPairs, totalPairs)
                                        }
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize(),
                                )
                            }
                        }
                    }
                }
            }

            if (won) {
                GameOverlayBanner(
                    title = strings.miniGameYouWin,
                    subtitle = String.format(strings.miniGameMovesFmt, moves),
                    accent = OriginMiniGame.PAIRS.accent,
                    actionLabel = strings.miniGamePlayAgain,
                    onAction = {
                        deck = newPairDeck(totalPairs)
                        firstIdx = -1
                        secondIdx = -1
                        moves = 0
                        matchedPairs = 0
                        locked = false
                        won = false
                        onProgressChanged(0, 0, totalPairs)
                    },
                )
            }
        }
    }
}

@Composable
private fun PairsFlipCard(
    symbol: Int,
    symColor: Color,
    isRevealed: Boolean,
    isMatched: Boolean,
    glyphSize: Dp,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val flipDeg by animateFloatAsState(
        targetValue = if (isRevealed) 180f else 0f,
        animationSpec = tween(durationMillis = 230, easing = FastOutSlowInEasing),
        label = "pair_flip",
    )
    val matchScale by animateFloatAsState(
        targetValue = if (isMatched) 1f else if (isRevealed) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "pair_scale",
    )
    val showingFront = flipDeg > 90f

    Box(
        modifier = modifier
            .graphicsLayer {
                rotationY = flipDeg
                cameraDistance = 12f * density
                scaleX = matchScale
                scaleY = matchScale
            }
            .clip(RoundedCornerShape(11.dp))
            .background(
                when {
                    showingFront && isMatched -> symColor.copy(alpha = 0.24f)
                    showingFront -> Color(0xFF2B3140)
                    else -> Color(0xFF252D40)
                },
            )
            .border(
                width = 1.dp,
                color = when {
                    showingFront && isMatched -> symColor.copy(alpha = 0.72f)
                    showingFront -> Color.White.copy(alpha = 0.30f)
                    else -> OriginMiniGame.PAIRS.accent.copy(alpha = 0.32f)
                },
                shape = RoundedCornerShape(11.dp),
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (showingFront) {
            PairSymbolGlyph(
                symbol = symbol,
                color = symColor,
                modifier = Modifier
                    .size(glyphSize)
                    .graphicsLayer { rotationY = 180f },
            )
        } else {
            Canvas(modifier = Modifier.size(16.dp)) {
                drawCircle(
                    color = OriginMiniGame.PAIRS.accent.copy(alpha = 0.55f),
                    radius = size.minDimension * 0.22f,
                )
            }
        }
    }
}

@Composable
private fun PairSymbolGlyph(
    symbol: Int,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f
        val cy = h * 0.5f
        val r = size.minDimension * 0.36f
        val sw = (size.minDimension * 0.11f).coerceAtLeast(2.2f)
        val stroke = Stroke(sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (symbol % 10) {
            0 -> {
                val p = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy)
                    lineTo(cx, cy + r)
                    lineTo(cx - r, cy)
                    close()
                }
                drawPath(p, color)
            }

            1 -> {
                val p = Path()
                for (i in 0 until 10) {
                    val rad = if (i % 2 == 0) r * 1.1f else r * 0.46f
                    val ang = Math.toRadians(-90.0 + i * 36.0)
                    val x = cx + (rad * cos(ang)).toFloat()
                    val y = cy + (rad * sin(ang)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                drawPath(p, color)
            }

            2 -> {
                drawCircle(color, radius = r * 0.9f, center = Offset(cx, cy), style = stroke)
                drawCircle(color, radius = r * 0.28f, center = Offset(cx, cy))
            }

            3 -> {
                val p = Path().apply {
                    moveTo(cx, cy - r)
                    lineTo(cx + r, cy + r * 0.85f)
                    lineTo(cx - r, cy + r * 0.85f)
                    close()
                }
                drawPath(p, color)
            }

            4 -> {
                drawLine(color, Offset(cx, cy - r), Offset(cx, cy + r), sw * 1.4f, cap = StrokeCap.Round)
                drawLine(color, Offset(cx - r, cy), Offset(cx + r, cy), sw * 1.4f, cap = StrokeCap.Round)
            }

            5 -> {
                val p = Path().apply {
                    moveTo(cx + r * 0.15f, cy - r * 1.05f)
                    lineTo(cx - r * 0.65f, cy + r * 0.1f)
                    lineTo(cx + r * 0.05f, cy + r * 0.1f)
                    lineTo(cx - r * 0.20f, cy + r * 1.05f)
                    lineTo(cx + r * 0.65f, cy - r * 0.15f)
                    lineTo(cx - r * 0.05f, cy - r * 0.15f)
                    close()
                }
                drawPath(p, color)
            }

            6 -> {
                drawRoundRect(
                    color,
                    topLeft = Offset(cx - r * 0.85f, cy - r * 0.85f),
                    size = Size(r * 1.7f, r * 1.7f),
                    cornerRadius = CornerRadius(r * 0.35f, r * 0.35f),
                )
            }

            7 -> {
                val d = r * 0.52f
                val dr = r * 0.44f
                drawCircle(color, dr, Offset(cx - d, cy - d))
                drawCircle(color, dr, Offset(cx + d, cy - d))
                drawCircle(color, dr, Offset(cx - d, cy + d))
                drawCircle(color, dr, Offset(cx + d, cy + d))
            }

            8 -> {
                val p = Path()
                for (i in 0 until 6) {
                    val ang = Math.toRadians(-30.0 + i * 60.0)
                    val x = cx + (r * 1.02f * cos(ang)).toFloat()
                    val y = cy + (r * 1.02f * sin(ang)).toFloat()
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
                drawPath(p, color, style = stroke)
            }

            else -> {
                val p = Path().apply {
                    moveTo(cx - r * 0.95f, cy + r * 0.65f)
                    lineTo(cx - r * 0.95f, cy - r * 0.35f)
                    lineTo(cx - r * 0.38f, cy + r * 0.15f)
                    lineTo(cx, cy - r * 0.72f)
                    lineTo(cx + r * 0.38f, cy + r * 0.15f)
                    lineTo(cx + r * 0.95f, cy - r * 0.35f)
                    lineTo(cx + r * 0.95f, cy + r * 0.65f)
                    close()
                }
                drawPath(p, color)
            }
        }
    }
}

@Composable
internal fun FloatingStartHintPill(
    text: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xD9141821))
            .border(1.dp, accent.copy(alpha = 0.50f), RoundedCornerShape(14.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        MiuixText(
            text = text,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
internal fun GameOverlayBanner(
    title: String,
    subtitle: String,
    accent: Color,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF1D212B))
                .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(18.dp))
                .padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MiuixText(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            if (subtitle.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                MiuixText(
                    text = subtitle,
                    fontSize = 14.sp,
                    color = Color.White.copy(alpha = 0.78f),
                )
            }
            Spacer(Modifier.height(14.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                MiuixText(
                    text = actionLabel,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                )
            }
        }
    }
}
