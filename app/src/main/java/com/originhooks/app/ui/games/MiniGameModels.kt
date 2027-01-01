package com.originhooks.app.ui.games

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.originhooks.app.ui.AppStrings

enum class MiniGameDifficulty(val key: String) {
    EASY("easy"),
    NORMAL("normal"),
    HARD("hard"),
    EXTREME("extreme"),
    ;

    fun label(strings: AppStrings): String = when (this) {
        EASY -> strings.miniGameDiffEasy
        NORMAL -> strings.miniGameDiffNormal
        HARD -> strings.miniGameDiffHard
        EXTREME -> strings.miniGameDiffExtreme
    }
}

private val STANDARD_DIFFICULTIES = listOf(
    MiniGameDifficulty.EASY,
    MiniGameDifficulty.NORMAL,
    MiniGameDifficulty.HARD,
)

private val EXTENDED_2048_DIFFICULTIES = listOf(
    MiniGameDifficulty.EASY,
    MiniGameDifficulty.NORMAL,
    MiniGameDifficulty.HARD,
    MiniGameDifficulty.EXTREME,
)

enum class OriginMiniGame(
    val id: String,
    val accent: Color,
    val realTime: Boolean,
    val lowerScoreIsBetter: Boolean = false,
    val difficulties: List<MiniGameDifficulty> = emptyList(),
) {
    GAME_2048(
        id = "2048",
        accent = Color(0xFFE08B55),
        realTime = false,
        difficulties = EXTENDED_2048_DIFFICULTIES,
    ),
    FLAPPY(
        id = "flappy",
        accent = Color(0xFF77BC3B),
        realTime = true,
    ),
    SNAKE(
        id = "snake",
        accent = Color(0xFF2FA39A),
        realTime = true,
    ),
    DINO(
        id = "dino",
        accent = Color(0xFFD6AE48),
        realTime = true,
    ),
    BLOCKS(
        id = "blocks",
        accent = Color(0xFF8C63E6),
        realTime = true,
    ),
    BRICKS(
        id = "bricks",
        accent = Color(0xFFE05A5A),
        realTime = true,
        difficulties = STANDARD_DIFFICULTIES,
    ),
    MINER(
        id = "miner",
        accent = Color(0xFF4C95E8),
        realTime = false,
        lowerScoreIsBetter = true,
        difficulties = STANDARD_DIFFICULTIES,
    ),
    PAIRS(
        id = "pairs",
        accent = Color(0xFF5A7CEB),
        realTime = false,
        lowerScoreIsBetter = true,
        difficulties = STANDARD_DIFFICULTIES,
    ),
    HANOI(
        id = "hanoi",
        accent = Color(0xFFEC4899),
        realTime = false,
        lowerScoreIsBetter = true,
    ),
    SOLITAIRE(
        id = "solitaire",
        accent = Color(0xFF28A96E),
        realTime = false,
    ),
    QUICK_MATH(
        id = "quick_math",
        accent = Color(0xFF00B4D8),
        realTime = true,
        difficulties = STANDARD_DIFFICULTIES,
    ),
    ;

    val supportsDifficulty: Boolean get() = difficulties.isNotEmpty()

    fun title(strings: AppStrings): String = when (this) {
        GAME_2048 -> strings.miniGame2048Title
        FLAPPY -> strings.miniGameFlappyTitle
        SNAKE -> strings.miniGameSnakeTitle
        DINO -> strings.miniGameDinoTitle
        BLOCKS -> strings.miniGameBlocksTitle
        BRICKS -> strings.miniGameBricksTitle
        MINER -> strings.miniGameMinerTitle
        PAIRS -> strings.miniGamePairsTitle
        HANOI -> strings.miniGameHanoiTitle
        SOLITAIRE -> strings.miniGameSolitaireTitle
        QUICK_MATH -> strings.miniGameQuickMathTitle
    }

    fun subtitle(strings: AppStrings): String = when (this) {
        GAME_2048 -> strings.miniGame2048Desc
        FLAPPY -> strings.miniGameFlappyDesc
        SNAKE -> strings.miniGameSnakeDesc
        DINO -> strings.miniGameDinoDesc
        BLOCKS -> strings.miniGameBlocksDesc
        BRICKS -> strings.miniGameBricksDesc
        MINER -> strings.miniGameMinerDesc
        PAIRS -> strings.miniGamePairsDesc
        HANOI -> strings.miniGameHanoiDesc
        SOLITAIRE -> strings.miniGameSolitaireDesc
        QUICK_MATH -> strings.miniGameQuickMathDesc
    }
}

object MiniGameScoreStore {
    private const val PREFS_NAME = "originhooks_mini_games"

    private fun keyFor(game: OriginMiniGame, variant: String = "normal"): String {
        val clean = variant.trim().lowercase()
        return if (clean.isEmpty() || clean == "normal") {
            "best_${game.id}"
        } else {
            "best_${game.id}_$clean"
        }
    }

    fun getBest(context: Context, game: OriginMiniGame, variant: String = "normal"): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getInt(keyFor(game, variant), 0)
    }

    /**
     * Records [score] if it beats the current stored best for [game] and [variant].
     * Returns the resulting best value.
     */
    fun recordScore(
        context: Context,
        game: OriginMiniGame,
        score: Int,
        variant: String = "normal",
    ): Int {
        if (score <= 0) return getBest(context, game, variant)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val key = keyFor(game, variant)
        val cur = prefs.getInt(key, 0)
        val isBetter = if (game.lowerScoreIsBetter) {
            cur <= 0 || score < cur
        } else {
            score > cur
        }
        if (isBetter) {
            prefs.edit().putInt(key, score).apply()
            return score
        }
        return cur
    }
}

@Composable
fun MiniGameCardIcon(
    game: OriginMiniGame,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = (w * 0.095f).coerceAtLeast(1.8f)
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (game) {
            OriginMiniGame.GAME_2048 -> {
                val p = w * 0.14f
                val step = (w - p * 2f) / 3f
                for (i in 0..3) {
                    val coord = p + step * i
                    drawLine(tint, Offset(coord, p), Offset(coord, h - p), sw)
                    drawLine(tint, Offset(p, coord), Offset(w - p, coord), sw)
                }
            }

            OriginMiniGame.FLAPPY -> {
                val p1 = Path().apply {
                    moveTo(w * 0.14f, h * 0.36f)
                    lineTo(w * 0.64f, h * 0.36f)
                    cubicTo(w * 0.82f, h * 0.36f, w * 0.82f, h * 0.18f, w * 0.66f, h * 0.18f)
                }
                val p2 = Path().apply {
                    moveTo(w * 0.14f, h * 0.56f)
                    lineTo(w * 0.78f, h * 0.56f)
                    cubicTo(w * 0.90f, h * 0.56f, w * 0.90f, h * 0.76f, w * 0.74f, h * 0.76f)
                }
                val p3 = Path().apply {
                    moveTo(w * 0.22f, h * 0.76f)
                    lineTo(w * 0.52f, h * 0.76f)
                }
                drawPath(p1, tint, style = stroke)
                drawPath(p2, tint, style = stroke)
                drawPath(p3, tint, style = stroke)
            }

            OriginMiniGame.SNAKE -> {
                val path = Path().apply {
                    moveTo(w * 0.20f, h * 0.34f)
                    cubicTo(w * 0.24f, h * 0.14f, w * 0.46f, h * 0.16f, w * 0.46f, h * 0.46f)
                    cubicTo(w * 0.46f, h * 0.80f, w * 0.68f, h * 0.84f, w * 0.74f, h * 0.56f)
                    cubicTo(w * 0.78f, h * 0.38f, w * 0.86f, h * 0.34f, w * 0.86f, h * 0.34f)
                }
                drawPath(path, tint, style = stroke)
                drawCircle(tint, radius = sw * 0.75f, center = Offset(w * 0.82f, h * 0.36f))
            }

            OriginMiniGame.DINO -> {
                drawCircle(tint, radius = w * 0.10f, center = Offset(w * 0.56f, h * 0.22f))
                val body = Path().apply {
                    moveTo(w * 0.54f, h * 0.34f)
                    lineTo(w * 0.48f, h * 0.60f)
                    lineTo(w * 0.34f, h * 0.84f)
                    moveTo(w * 0.48f, h * 0.60f)
                    lineTo(w * 0.66f, h * 0.70f)
                    lineTo(w * 0.62f, h * 0.86f)
                    moveTo(w * 0.30f, h * 0.46f)
                    lineTo(w * 0.52f, h * 0.42f)
                    lineTo(w * 0.72f, h * 0.50f)
                }
                drawPath(body, tint, style = stroke)
            }

            OriginMiniGame.BLOCKS -> {
                val r = CornerRadius(w * 0.08f, w * 0.08f)
                val box = w * 0.28f
                val gap = w * 0.10f
                val x0 = w * 0.17f
                val y0 = h * 0.17f
                drawRoundRect(tint, Offset(x0, y0), Size(box, box), r, style = stroke)
                drawRoundRect(tint, Offset(x0 + box + gap, y0), Size(box, box), r, style = stroke)
                drawRoundRect(tint, Offset(x0, y0 + box + gap), Size(box, box), r, style = stroke)
                drawRoundRect(
                    tint,
                    Offset(x0 + box + gap, y0 + box + gap),
                    Size(box, box),
                    r,
                    style = stroke,
                )
            }

            OriginMiniGame.BRICKS -> {
                drawCircle(tint, radius = w * 0.22f, center = Offset(w * 0.56f, h * 0.38f), style = stroke)
                drawLine(tint, Offset(w * 0.40f, h * 0.54f), Offset(w * 0.22f, h * 0.78f), sw * 1.15f, cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.085f, center = Offset(w * 0.74f, h * 0.72f))
            }

            OriginMiniGame.MINER -> {
                drawLine(tint, Offset(w * 0.30f, h * 0.18f), Offset(w * 0.30f, h * 0.84f), sw, cap = StrokeCap.Round)
                val flag = Path().apply {
                    moveTo(w * 0.30f, h * 0.22f)
                    lineTo(w * 0.76f, h * 0.22f)
                    lineTo(w * 0.76f, h * 0.54f)
                    lineTo(w * 0.30f, h * 0.54f)
                }
                drawPath(flag, tint, style = stroke)
            }

            OriginMiniGame.PAIRS -> {
                val cardW = w * 0.44f
                val cardH = h * 0.58f
                val r = CornerRadius(w * 0.09f, w * 0.09f)
                rotate(-12f, pivot = Offset(w * 0.42f, h * 0.54f)) {
                    drawRoundRect(tint.copy(alpha = 0.55f), Offset(w * 0.18f, h * 0.24f), Size(cardW, cardH), r, style = stroke)
                }
                rotate(10f, pivot = Offset(w * 0.58f, h * 0.48f)) {
                    drawRoundRect(tint, Offset(w * 0.38f, h * 0.20f), Size(cardW, cardH), r, style = stroke)
                }
            }

            OriginMiniGame.HANOI -> {
                // Vertical peg + 3 stacked rings + base
                drawLine(tint.copy(alpha = 0.65f), Offset(w * 0.50f, h * 0.16f), Offset(w * 0.50f, h * 0.82f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.34f, h * 0.34f), Offset(w * 0.66f, h * 0.34f), sw * 1.25f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.25f, h * 0.52f), Offset(w * 0.75f, h * 0.52f), sw * 1.25f, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.16f, h * 0.70f), Offset(w * 0.84f, h * 0.70f), sw * 1.25f, cap = StrokeCap.Round)
                drawLine(tint.copy(alpha = 0.65f), Offset(w * 0.12f, h * 0.84f), Offset(w * 0.88f, h * 0.84f), sw, cap = StrokeCap.Round)
            }

            OriginMiniGame.SOLITAIRE -> {
                // Playing card frame + diamond center pip
                val r = CornerRadius(w * 0.12f, w * 0.12f)
                drawRoundRect(
                    tint,
                    topLeft = Offset(w * 0.20f, h * 0.12f),
                    size = Size(w * 0.60f, h * 0.76f),
                    cornerRadius = r,
                    style = stroke,
                )
                val diamond = Path().apply {
                    moveTo(w * 0.50f, h * 0.32f)
                    lineTo(w * 0.64f, h * 0.50f)
                    lineTo(w * 0.50f, h * 0.68f)
                    lineTo(w * 0.36f, h * 0.50f)
                    close()
                }
                drawPath(diamond, tint)
            }

            OriginMiniGame.QUICK_MATH -> {
                // 2x2 operator quadrants: +  -  ×  =
                drawLine(tint, Offset(w * 0.26f, h * 0.18f), Offset(w * 0.26f, h * 0.42f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.14f, h * 0.30f), Offset(w * 0.38f, h * 0.30f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.30f), Offset(w * 0.86f, h * 0.30f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.18f, h * 0.60f), Offset(w * 0.36f, h * 0.78f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.36f, h * 0.60f), Offset(w * 0.18f, h * 0.78f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.64f), Offset(w * 0.86f, h * 0.64f), sw, cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.62f, h * 0.76f), Offset(w * 0.86f, h * 0.76f), sw, cap = StrokeCap.Round)
            }
        }
    }
}
