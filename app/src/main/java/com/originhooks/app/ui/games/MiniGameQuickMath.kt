package com.originhooks.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text as MiuixText
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

private data class MathQuestion(
    val expression: String,
    val answer: Int,
    val stage: Int,
)

internal fun quickMathTimeSeconds(difficulty: MiniGameDifficulty): Int = when (difficulty) {
    MiniGameDifficulty.EASY -> 15
    MiniGameDifficulty.NORMAL -> 10
    MiniGameDifficulty.HARD,
    MiniGameDifficulty.EXTREME,
    -> 5
}

private fun mathStageFor(solved: Int): Int = when {
    solved < 4 -> 1
    solved < 9 -> 2
    solved < 16 -> 3
    solved < 25 -> 4
    else -> 5
}

private fun generateMathQuestion(solved: Int, prevExpression: String = ""): MathQuestion {
    val stage = mathStageFor(solved)
    repeat(6) {
        val candidate = buildQuestionForStage(stage)
        if (candidate.expression != prevExpression) return candidate
    }
    return buildQuestionForStage(stage)
}

private fun buildQuestionForStage(stage: Int): MathQuestion {
    val roll = Random.nextInt(100)
    return when (stage) {
        1 -> {
            if (roll < 55) {
                val a = Random.nextInt(2, 10)
                val b = Random.nextInt(2, 10)
                MathQuestion("$a + $b", a + b, stage)
            } else {
                val b = Random.nextInt(1, 9)
                val ans = Random.nextInt(1, 10)
                MathQuestion("${b + ans} − $b", ans, stage)
            }
        }

        2 -> {
            when {
                roll < 38 -> {
                    val a = Random.nextInt(10, 29)
                    val b = Random.nextInt(3, 16)
                    MathQuestion("$a + $b", a + b, stage)
                }

                roll < 70 -> {
                    val b = Random.nextInt(3, 15)
                    val ans = Random.nextInt(3, 21)
                    MathQuestion("${b + ans} − $b", ans, stage)
                }

                else -> {
                    val a = Random.nextInt(2, 7)
                    val b = Random.nextInt(2, 10)
                    MathQuestion("$a × $b", a * b, stage)
                }
            }
        }

        3 -> {
            when {
                roll < 34 -> {
                    val a = Random.nextInt(15, 56)
                    val b = Random.nextInt(11, 39)
                    MathQuestion("$a + $b", a + b, stage)
                }

                roll < 67 -> {
                    val b = Random.nextInt(11, 35)
                    val ans = Random.nextInt(6, 43)
                    MathQuestion("${b + ans} − $b", ans, stage)
                }

                else -> {
                    val a = Random.nextInt(3, 10)
                    val b = Random.nextInt(3, 10)
                    MathQuestion("$a × $b", a * b, stage)
                }
            }
        }

        4 -> {
            when {
                roll < 34 -> {
                    val a = Random.nextInt(25, 89)
                    val b = Random.nextInt(18, 65)
                    MathQuestion("$a + $b", a + b, stage)
                }

                roll < 67 -> {
                    val b = Random.nextInt(15, 53)
                    val ans = Random.nextInt(12, 66)
                    MathQuestion("${b + ans} − $b", ans, stage)
                }

                else -> {
                    val a = Random.nextInt(4, 13)
                    val b = Random.nextInt(3, 10)
                    MathQuestion("$a × $b", a * b, stage)
                }
            }
        }

        else -> {
            when {
                roll < 34 -> {
                    val a = Random.nextInt(35, 146)
                    val b = Random.nextInt(25, 96)
                    MathQuestion("$a + $b", a + b, stage)
                }

                roll < 67 -> {
                    val b = Random.nextInt(22, 79)
                    val ans = Random.nextInt(15, 86)
                    MathQuestion("${b + ans} − $b", ans, stage)
                }

                else -> {
                    val a = Random.nextInt(6, 16)
                    val b = Random.nextInt(4, 10)
                    MathQuestion("$a × $b", a * b, stage)
                }
            }
        }
    }
}

@Composable
fun QuickMathPlayfield(
    difficulty: MiniGameDifficulty,
    paused: Boolean,
    restartNonce: Int,
    onResume: () -> Unit,
    onRunningChanged: (Boolean) -> Unit,
    onStatsChanged: (score: Int, stage: Int) -> Unit,
    onGameOver: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    val timeLimitMs = remember(difficulty) { quickMathTimeSeconds(difficulty) * 1000L }

    var started by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var gameOver by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var score by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var question by remember(difficulty, restartNonce) { mutableStateOf(generateMathQuestion(0)) }
    var questionNonce by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var animatedQuestionNonce by remember(difficulty, restartNonce) { mutableIntStateOf(0) }
    var input by remember(difficulty, restartNonce) { mutableStateOf("") }
    var remainingMs by remember(difficulty, restartNonce) { mutableLongStateOf(timeLimitMs) }
    var correctFlash by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var wrongFlash by remember(difficulty, restartNonce) { mutableStateOf(false) }
    var wrongNonce by remember(difficulty, restartNonce) { mutableIntStateOf(0) }

    val eqEnterAnim = remember(difficulty, restartNonce) { Animatable(1f) }
    val shakeAnim = remember(difficulty, restartNonce) { Animatable(0f) }

    fun resetGame() {
        started = false
        gameOver = false
        score = 0
        question = generateMathQuestion(0)
        questionNonce++
        input = ""
        remainingMs = timeLimitMs
        correctFlash = false
        wrongFlash = false
        onRunningChanged(false)
        onStatsChanged(0, 1)
    }

    fun startRound() {
        if (gameOver || started) return
        question = generateMathQuestion(0)
        questionNonce++
        input = ""
        remainingMs = timeLimitMs
        started = true
        onRunningChanged(true)
        onStatsChanged(0, 1)
    }

    fun acceptCorrect() {
        val nextScore = score + 1
        score = nextScore
        correctFlash = true
        wrongFlash = false
        onStatsChanged(nextScore, mathStageFor(nextScore))
    }

    fun onDigitPressed(digit: Char) {
        if (paused || gameOver || correctFlash) return
        if (!started) {
            startRound()
            return
        }
        wrongFlash = false
        if (input.length >= 5) return
        val next = if (input == "0") digit.toString() else input + digit
        input = next
        if (next == question.answer.toString()) {
            acceptCorrect()
        }
    }

    fun onBackspace(clearAll: Boolean = false) {
        if (paused || gameOver || !started || correctFlash) return
        wrongFlash = false
        input = if (clearAll || input.length <= 1) "" else input.dropLast(1)
    }

    fun onSubmit() {
        if (paused || gameOver || !started || correctFlash || input.isEmpty()) return
        if (input == question.answer.toString()) {
            acceptCorrect()
        } else {
            wrongFlash = true
            wrongNonce++
            input = ""
        }
    }

    LaunchedEffect(difficulty, restartNonce) {
        onRunningChanged(false)
        onStatsChanged(0, 1)
        eqEnterAnim.snapTo(1f)
        shakeAnim.snapTo(0f)
    }

    LaunchedEffect(questionNonce) {
        if (questionNonce <= 0) return@LaunchedEffect
        eqEnterAnim.snapTo(0f)
        animatedQuestionNonce = questionNonce
        eqEnterAnim.animateTo(1f, tween(durationMillis = 170, easing = FastOutSlowInEasing))
    }

    LaunchedEffect(wrongNonce) {
        if (wrongNonce <= 0) return@LaunchedEffect
        shakeAnim.snapTo(0f)
        shakeAnim.animateTo(1f, tween(durationMillis = 280, easing = LinearEasing))
        wrongFlash = false
        shakeAnim.snapTo(0f)
    }

    LaunchedEffect(correctFlash, difficulty, restartNonce) {
        if (!correctFlash) return@LaunchedEffect
        delay(170L)
        question = generateMathQuestion(score, question.expression)
        questionNonce++
        input = ""
        remainingMs = timeLimitMs
        correctFlash = false
    }

    LaunchedEffect(started, paused, gameOver, correctFlash, difficulty, restartNonce) {
        if (!started || paused || gameOver || correctFlash) return@LaunchedEffect
        var lastNs = 0L
        while (!paused && !gameOver && !correctFlash) {
            withFrameNanos { now ->
                if (lastNs == 0L) {
                    lastNs = now
                    return@withFrameNanos
                }
                val dtMs = ((now - lastNs) / 1_000_000L).coerceIn(0L, 60L)
                lastNs = now
                val nextMs = (remainingMs - dtMs).coerceAtLeast(0L)
                remainingMs = nextMs
                if (nextMs <= 0L) {
                    gameOver = true
                    onRunningChanged(false)
                    onGameOver(score)
                }
            }
        }
    }

    val accent = OriginMiniGame.QUICK_MATH.accent
    val progress = (remainingMs.toFloat() / timeLimitMs.toFloat()).coerceIn(0f, 1f)
    val timerColor = when {
        progress > 0.50f -> accent
        progress > 0.25f -> Color(0xFFF59E0B)
        else -> Color(0xFFEF4444)
    }
    val answerBorder = when {
        correctFlash -> Color(0xFF22C55E)
        wrongFlash -> Color(0xFFEF4444)
        input.isNotEmpty() -> accent.copy(alpha = 0.85f)
        else -> Color.White.copy(alpha = 0.20f)
    }
    val answerBg = when {
        correctFlash -> Color(0xFF143524)
        wrongFlash -> Color(0xFF3A181C)
        else -> Color(0xFF1D2330)
    }
    val answerScale by animateFloatAsState(
        targetValue = if (correctFlash) 1.07f else 1f,
        animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing),
        label = "math_ans_scale",
    )
    val shakePx = if (wrongFlash && shakeAnim.value > 0f) {
        sin(shakeAnim.value * 4f * PI).toFloat() * (1f - shakeAnim.value) * 26f
    } else {
        0f
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val compact = maxHeight < 430.dp
        val keyH = if (compact) 46.dp else 56.dp
        val keyGap = if (compact) 7.dp else 10.dp
        val eqFont = if (compact) 32.sp else 40.sp
        val ansH = if (compact) 46.dp else 54.dp

        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xF0151A24))
                    .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                    .clickable(enabled = !started && !gameOver) { startRound() }
                    .padding(horizontal = 18.dp, vertical = if (compact) 10.dp else 16.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            MiuixText(
                                text = String.format(strings.miniGameLevelFmt, question.stage),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.70f),
                            )
                            MiuixText(
                                text = String.format(Locale.US, "%.1fs", remainingMs / 1000f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = timerColor,
                            )
                        }
                        Spacer(Modifier.height(if (compact) 5.dp else 8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(Color(0xFF252C3B)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(progress)
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(timerColor),
                            )
                        }
                    }

                    val enterT = if (questionNonce == 0) {
                        1f
                    } else if (animatedQuestionNonce == questionNonce) {
                        eqEnterAnim.value
                    } else {
                        0f
                    }
                    MiuixText(
                        text = if (started && !paused) question.expression else "?  +  ?",
                        fontSize = eqFont,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (started && !paused) Color.White else Color.White.copy(alpha = 0.30f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.graphicsLayer {
                            val s = 0.86f + 0.14f * enterT
                            scaleX = s
                            scaleY = s
                            alpha = enterT.coerceIn(0.25f, 1f)
                            translationY = (1f - enterT) * 14f
                        },
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.76f)
                            .height(ansH)
                            .graphicsLayer {
                                scaleX = answerScale
                                scaleY = answerScale
                                translationX = shakePx
                            }
                            .clip(RoundedCornerShape(14.dp))
                            .background(answerBg)
                            .border(1.5.dp, answerBorder, RoundedCornerShape(14.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiuixText(
                            text = when {
                                !started || paused -> "="
                                input.isEmpty() -> "= ?"
                                else -> "= $input"
                            },
                            fontSize = if (compact) 22.sp else 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = when {
                                correctFlash -> Color(0xFF4ADE80)
                                wrongFlash -> Color(0xFFF87171)
                                input.isNotEmpty() -> Color.White
                                else -> Color.White.copy(alpha = 0.40f)
                            },
                        )
                    }
                }

                if (!started && !gameOver) {
                    FloatingStartHintPill(
                        text = strings.miniGameHintQuickMath,
                        accent = accent,
                        modifier = Modifier.align(Alignment.Center),
                    )
                } else if (paused && !gameOver) {
                    GameOverlayBanner(
                        title = strings.miniGamePaused,
                        subtitle = String.format(strings.miniGameScoreFmt, score),
                        accent = accent,
                        actionLabel = strings.miniGameResume,
                        onAction = onResume,
                    )
                } else if (gameOver) {
                    GameOverlayBanner(
                        title = strings.miniGameTimesUp,
                        subtitle = "${String.format(strings.miniGameScoreFmt, score)} · ${question.expression} = ${question.answer}",
                        accent = accent,
                        actionLabel = strings.miniGamePlayAgain,
                        onAction = { resetGame() },
                    )
                }
            }

            Spacer(Modifier.height(if (compact) 10.dp else 14.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(keyGap),
            ) {
                val rows = listOf(
                    listOf('1', '2', '3'),
                    listOf('4', '5', '6'),
                    listOf('7', '8', '9'),
                )
                for (row in rows) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(keyGap),
                    ) {
                        for (digit in row) {
                            MathKeypadKey(
                                label = digit.toString(),
                                accent = accent,
                                emphasized = false,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(keyH),
                                onClick = { onDigitPressed(digit) },
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(keyGap),
                ) {
                    MathKeypadKey(
                        label = "⌫",
                        accent = Color(0xFFEF5350),
                        emphasized = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(keyH),
                        onClick = { onBackspace(clearAll = false) },
                        onLongClick = { onBackspace(clearAll = true) },
                    )
                    MathKeypadKey(
                        label = "0",
                        accent = accent,
                        emphasized = false,
                        modifier = Modifier
                            .weight(1f)
                            .height(keyH),
                        onClick = { onDigitPressed('0') },
                    )
                    MathKeypadKey(
                        label = "✓",
                        accent = accent,
                        emphasized = true,
                        modifier = Modifier
                            .weight(1f)
                            .height(keyH),
                        onClick = { onSubmit() },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MathKeypadKey(
    label: String,
    accent: Color,
    emphasized: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = tween(durationMillis = 80),
        label = "math_key_scale",
    )
    val shape = RoundedCornerShape(16.dp)
    val bg = when {
        emphasized && pressed -> accent.copy(alpha = 0.82f)
        emphasized -> accent
        pressed -> Color(0xFF232A38)
        else -> Color(0xF0181C24)
    }
    val borderColor = if (emphasized) accent else accent.copy(alpha = if (pressed) 0.85f else 0.45f)

    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(bg)
            .border(1.2.dp, borderColor, shape)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        MiuixText(
            text = label,
            fontSize = 23.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}
