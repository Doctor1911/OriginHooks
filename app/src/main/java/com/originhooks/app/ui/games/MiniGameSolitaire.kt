package com.originhooks.app.ui.games

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.originhooks.app.ui.AppStrings
import com.originhooks.app.ui.LocalAppStrings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Text as MiuixText

private const val MAX_SOLITAIRE_UNDO = 40
private const val SOLITAIRE_WIN_BONUS = 100
private const val SOLITAIRE_IDLE_HINT_DELAY_MS = 12_000L
private const val SOLITAIRE_STUCK_OVERLAY_DELAY_MS = 320L
private const val SOLITAIRE_BFS_MAX_DEPTH = 4
private const val SOLITAIRE_BFS_MAX_STATES = 420
private val SOLITAIRE_HINT_GOLD = Color(0xFFFFC145)
private val SOLITAIRE_HINT_CYAN = Color(0xFF38BDF8)
private val SOLITAIRE_STUCK_AMBER = Color(0xFFF59E0B)

internal data class SolitaireCard(
    val suit: Int, // 0=♠, 1=♥, 2=♦, 3=♣
    val rank: Int, // 1=A .. 13=K
    val faceUp: Boolean = false,
) {
    val id: Int get() = suit * 16 + rank
    val isRed: Boolean get() = suit == 1 || suit == 2
    val suitSymbol: String
        get() = when (suit) {
            0 -> "♠"
            1 -> "♥"
            2 -> "♦"
            else -> "♣"
        }
    val rankLabel: String
        get() = when (rank) {
            1 -> "A"
            11 -> "J"
            12 -> "Q"
            13 -> "K"
            else -> rank.toString()
        }
    val displayLabel: String get() = "$rankLabel$suitSymbol"
}

internal data class SolitaireState(
    val stock: List<SolitaireCard>,
    val waste: List<SolitaireCard>,
    val foundations: List<List<SolitaireCard>>,
    val tableau: List<List<SolitaireCard>>,
    val score: Int = 0,
    val moves: Int = 0,
    val lastMovedCardId: Int = -1,
) {
    val won: Boolean get() = foundations.sumOf { it.size } == 52
    val canAutoComplete: Boolean
        get() = !won && stock.isEmpty() && waste.isEmpty() && tableau.all { col -> col.all { it.faceUp } }
}

internal sealed interface SolitaireSelection {
    data object Waste : SolitaireSelection
    data class Tableau(val col: Int, val cardIndex: Int) : SolitaireSelection
    data class Foundation(val idx: Int) : SolitaireSelection
}

internal sealed interface SolitaireHintTarget {
    data object Stock : SolitaireHintTarget
    data object Waste : SolitaireHintTarget
    data class Tableau(val col: Int, val cardIndex: Int) : SolitaireHintTarget
    data class Foundation(val idx: Int) : SolitaireHintTarget
}

internal enum class SolitaireHintKind {
    TO_FOUNDATION,
    TO_TABLEAU,
    TO_EMPTY_COLUMN,
    DRAW_STOCK,
    RECYCLE_STOCK,
}

internal data class SolitaireHint(
    val source: SolitaireHintTarget,
    val destination: SolitaireHintTarget,
    val kind: SolitaireHintKind,
    val movingCard: SolitaireCard?,
    val destCard: SolitaireCard?,
    val priority: Int,
)

internal data class SolitaireBoardAnalysis(
    val hasMoves: Boolean,
    val bestHint: SolitaireHint?,
    val hasDirectPlayableMove: Boolean,
)

private enum class SolitaireHintRole {
    NONE,
    SOURCE,
    DESTINATION,
}

private sealed interface SolitaireAnalysisUiState {
    data object Analyzing : SolitaireAnalysisUiState
    data class Ready(val stateRef: SolitaireState, val result: SolitaireBoardAnalysis) : SolitaireAnalysisUiState
}

private data class SolitaireBfsNode(
    val state: SolitaireState,
    val firstHint: SolitaireHint?,
    val depth: Int,
)

private fun dealSolitaire(): SolitaireState {
    val deck = ArrayList<SolitaireCard>(52)
    for (s in 0..3) {
        for (r in 1..13) {
            deck.add(SolitaireCard(suit = s, rank = r, faceUp = false))
        }
    }
    deck.shuffle()
    var cursor = 0
    val tableau = List(7) { col ->
        List(col + 1) { row ->
            deck[cursor++].copy(faceUp = row == col)
        }
    }
    val stock = deck.subList(cursor, deck.size).toList()
    return SolitaireState(
        stock = stock,
        waste = emptyList(),
        foundations = List(4) { emptyList() },
        tableau = tableau,
    )
}

private fun canPlaceOnFoundation(card: SolitaireCard, pile: List<SolitaireCard>): Boolean {
    if (pile.isEmpty()) return card.rank == 1
    val top = pile.last()
    return top.suit == card.suit && card.rank == top.rank + 1
}

private fun canPlaceOnTableau(movingBottom: SolitaireCard, destCol: List<SolitaireCard>): Boolean {
    if (destCol.isEmpty()) return movingBottom.rank == 13
    val top = destCol.last()
    return top.faceUp && top.isRed != movingBottom.isRed && movingBottom.rank == top.rank - 1
}

private fun flipTopIfNeeded(col: List<SolitaireCard>): Pair<List<SolitaireCard>, Int> {
    if (col.isEmpty() || col.last().faceUp) return col to 0
    val updated = col.toMutableList()
    updated[updated.lastIndex] = updated.last().copy(faceUp = true)
    return updated to 5
}

private fun finalizeScore(state: SolitaireState): SolitaireState {
    return if (state.won) state.copy(score = state.score + SOLITAIRE_WIN_BONUS) else state
}

internal fun drawFromStock(state: SolitaireState): SolitaireState {
    if (state.stock.isNotEmpty()) {
        val drawn = state.stock.last().copy(faceUp = true)
        return state.copy(
            stock = state.stock.dropLast(1),
            waste = state.waste + drawn,
            moves = state.moves + 1,
            lastMovedCardId = drawn.id,
        )
    }
    if (state.waste.isNotEmpty()) {
        val recycled = state.waste.asReversed().map { it.copy(faceUp = false) }
        return state.copy(
            stock = recycled,
            waste = emptyList(),
            moves = state.moves + 1,
            lastMovedCardId = -1,
        )
    }
    return state
}

internal fun moveSelectionToFoundation(
    state: SolitaireState,
    sel: SolitaireSelection,
    fIdx: Int,
): SolitaireState? {
    val targetPile = state.foundations[fIdx]
    return when (sel) {
        SolitaireSelection.Waste -> {
            val card = state.waste.lastOrNull() ?: return null
            if (!canPlaceOnFoundation(card, targetPile)) return null
            val nextFoundations = state.foundations.toMutableList()
            nextFoundations[fIdx] = targetPile + card
            finalizeScore(
                state.copy(
                    waste = state.waste.dropLast(1),
                    foundations = nextFoundations,
                    score = state.score + 10,
                    moves = state.moves + 1,
                    lastMovedCardId = card.id,
                ),
            )
        }

        is SolitaireSelection.Tableau -> {
            val srcCol = state.tableau[sel.col]
            if (sel.cardIndex != srcCol.lastIndex) return null
            val card = srcCol.lastOrNull() ?: return null
            if (!card.faceUp || !canPlaceOnFoundation(card, targetPile)) return null
            val (remCol, flipBonus) = flipTopIfNeeded(srcCol.dropLast(1))
            val nextTableau = state.tableau.toMutableList()
            nextTableau[sel.col] = remCol
            val nextFoundations = state.foundations.toMutableList()
            nextFoundations[fIdx] = targetPile + card
            finalizeScore(
                state.copy(
                    tableau = nextTableau,
                    foundations = nextFoundations,
                    score = state.score + 10 + flipBonus,
                    moves = state.moves + 1,
                    lastMovedCardId = card.id,
                ),
            )
        }

        is SolitaireSelection.Foundation -> null
    }
}

internal fun moveSelectionToTableau(
    state: SolitaireState,
    sel: SolitaireSelection,
    destColIdx: Int,
): SolitaireState? {
    val destCol = state.tableau[destColIdx]
    return when (sel) {
        SolitaireSelection.Waste -> {
            val card = state.waste.lastOrNull() ?: return null
            if (!canPlaceOnTableau(card, destCol)) return null
            val nextTableau = state.tableau.toMutableList()
            nextTableau[destColIdx] = destCol + card
            state.copy(
                waste = state.waste.dropLast(1),
                tableau = nextTableau,
                score = state.score + 5,
                moves = state.moves + 1,
                lastMovedCardId = card.id,
            )
        }

        is SolitaireSelection.Tableau -> {
            if (sel.col == destColIdx) return null
            val srcCol = state.tableau[sel.col]
            if (sel.cardIndex !in srcCol.indices || !srcCol[sel.cardIndex].faceUp) return null
            val moving = srcCol.subList(sel.cardIndex, srcCol.size)
            if (!canPlaceOnTableau(moving.first(), destCol)) return null
            val (remCol, flipBonus) = flipTopIfNeeded(srcCol.subList(0, sel.cardIndex))
            val nextTableau = state.tableau.toMutableList()
            nextTableau[sel.col] = remCol
            nextTableau[destColIdx] = destCol + moving
            state.copy(
                tableau = nextTableau,
                score = state.score + flipBonus,
                moves = state.moves + 1,
                lastMovedCardId = moving.first().id,
            )
        }

        is SolitaireSelection.Foundation -> {
            val srcPile = state.foundations[sel.idx]
            val card = srcPile.lastOrNull() ?: return null
            if (!canPlaceOnTableau(card, destCol)) return null
            val nextFoundations = state.foundations.toMutableList()
            nextFoundations[sel.idx] = srcPile.dropLast(1)
            val nextTableau = state.tableau.toMutableList()
            nextTableau[destColIdx] = destCol + card
            state.copy(
                foundations = nextFoundations,
                tableau = nextTableau,
                score = (state.score - 15).coerceAtLeast(0),
                moves = state.moves + 1,
                lastMovedCardId = card.id,
            )
        }
    }
}

private fun trySmartAutoMove(state: SolitaireState, sel: SolitaireSelection): SolitaireState? {
    if (sel !is SolitaireSelection.Foundation) {
        val matchingSlot = state.foundations.indices.firstOrNull { fIdx ->
            state.foundations[fIdx].isNotEmpty() && moveSelectionToFoundation(state, sel, fIdx) != null
        } ?: state.foundations.indices.firstOrNull { fIdx ->
            state.foundations[fIdx].isEmpty() && moveSelectionToFoundation(state, sel, fIdx) != null
        }
        if (matchingSlot != null) {
            return moveSelectionToFoundation(state, sel, matchingSlot)
        }
    }
    for (dest in 0..6) {
        if (state.tableau[dest].isEmpty()) continue
        val next = moveSelectionToTableau(state, sel, dest)
        if (next != null) return next
    }
    val alreadyAtBase = sel is SolitaireSelection.Tableau && sel.cardIndex == 0
    if (!alreadyAtBase) {
        for (dest in 0..6) {
            if (state.tableau[dest].isNotEmpty()) continue
            val next = moveSelectionToTableau(state, sel, dest)
            if (next != null) return next
        }
    }
    return null
}

private fun stepAutoComplete(state: SolitaireState): SolitaireState? {
    var bestCol = -1
    var bestRank = Int.MAX_VALUE
    var bestFoundation = -1
    for (c in 0..6) {
        val card = state.tableau[c].lastOrNull() ?: continue
        val fIdx = state.foundations.indices.firstOrNull { canPlaceOnFoundation(card, state.foundations[it]) }
            ?: continue
        if (card.rank < bestRank) {
            bestRank = card.rank
            bestCol = c
            bestFoundation = fIdx
        }
    }
    if (bestCol < 0 || bestFoundation < 0) return null
    val sel = SolitaireSelection.Tableau(bestCol, state.tableau[bestCol].lastIndex)
    return moveSelectionToFoundation(state, sel, bestFoundation)
}

private fun SolitaireState.foundationMask(): Long {
    var mask = 0L
    for (pile in foundations) {
        for (card in pile) {
            mask = mask or (1L shl (card.suit * 13 + card.rank - 1))
        }
    }
    return mask
}

private fun SolitaireState.faceDownCount(): Int {
    var count = 0
    for (col in tableau) {
        for (card in col) {
            if (!card.faceUp) count++
        }
    }
    return count
}

private fun findFoundationIndexFor(card: SolitaireCard, foundations: List<List<SolitaireCard>>): Int? {
    for (i in foundations.indices) {
        if (foundations[i].isNotEmpty() && canPlaceOnFoundation(card, foundations[i])) return i
    }
    for (i in foundations.indices) {
        if (foundations[i].isEmpty() && canPlaceOnFoundation(card, foundations[i])) return i
    }
    return null
}

private fun isCardPlayableAnywhere(card: SolitaireCard, state: SolitaireState): Boolean {
    if (findFoundationIndexFor(card, state.foundations) != null) return true
    for (col in state.tableau) {
        if (canPlaceOnTableau(card, col)) return true
    }
    return false
}

private fun hasAnyPlayableStockOrWasteCard(state: SolitaireState): Boolean {
    for (card in state.stock) {
        if (isCardPlayableAnywhere(card, state)) return true
    }
    for (card in state.waste) {
        if (isCardPlayableAnywhere(card, state)) return true
    }
    return false
}

private fun hasPlayableBuriedStockOrWasteCard(state: SolitaireState): Boolean {
    for (card in state.stock) {
        if (isCardPlayableAnywhere(card, state)) return true
    }
    if (state.waste.size > 1) {
        for (i in 0 until state.waste.lastIndex) {
            if (isCardPlayableAnywhere(state.waste[i], state)) return true
        }
    }
    return false
}

private fun canonicalBoardKey(state: SolitaireState): String {
    val fRanks = IntArray(4)
    for (pile in state.foundations) {
        val top = pile.lastOrNull() ?: continue
        fRanks[top.suit] = top.rank
    }
    val colKeys = Array(7) { c ->
        val col = state.tableau[c]
        val sb = StringBuilder(col.size * 3 + 2)
        var down = 0
        for (card in col) {
            if (!card.faceUp) {
                down++
            } else {
                if (sb.isEmpty()) {
                    sb.append(down).append(':')
                } else {
                    sb.append(',')
                }
                sb.append(card.id)
            }
        }
        when {
            sb.isNotEmpty() -> sb.toString()
            down > 0 -> "D$down"
            else -> "E"
        }
    }
    colKeys.sort()
    return buildString(96) {
        append(fRanks[0]).append(',').append(fRanks[1]).append(',')
            .append(fRanks[2]).append(',').append(fRanks[3]).append('|')
        for (i in 0..6) {
            if (i > 0) append(';')
            append(colKeys[i])
        }
    }
}

private fun collectDirectProductiveHints(state: SolitaireState): List<SolitaireHint> {
    val hints = ArrayList<SolitaireHint>(8)

    // 1. Tableau top -> Foundation
    for (c in 0..6) {
        val col = state.tableau[c]
        val card = col.lastOrNull() ?: continue
        if (!card.faceUp) continue
        val fIdx = findFoundationIndexFor(card, state.foundations) ?: continue
        val revealsHidden = col.size >= 2 && !col[col.lastIndex - 1].faceUp
        val prio = when {
            card.rank <= 2 -> 100
            revealsHidden -> 96
            else -> 86
        }
        hints.add(
            SolitaireHint(
                source = SolitaireHintTarget.Tableau(c, col.lastIndex),
                destination = SolitaireHintTarget.Foundation(fIdx),
                kind = SolitaireHintKind.TO_FOUNDATION,
                movingCard = card,
                destCard = state.foundations[fIdx].lastOrNull(),
                priority = prio,
            ),
        )
    }

    // 2. Waste top -> Foundation
    val wasteTop = state.waste.lastOrNull()
    if (wasteTop != null) {
        val fIdx = findFoundationIndexFor(wasteTop, state.foundations)
        if (fIdx != null) {
            hints.add(
                SolitaireHint(
                    source = SolitaireHintTarget.Waste,
                    destination = SolitaireHintTarget.Foundation(fIdx),
                    kind = SolitaireHintKind.TO_FOUNDATION,
                    movingCard = wasteTop,
                    destCard = state.foundations[fIdx].lastOrNull(),
                    priority = if (wasteTop.rank <= 2) 100 else 88,
                ),
            )
        }
    }

    // 3. Tableau stack -> Tableau that reveals a face-down card
    for (c in 0..6) {
        val col = state.tableau[c]
        val firstUp = col.indexOfFirst { it.faceUp }
        if (firstUp <= 0) continue
        val moving = col[firstUp]
        for (dest in 0..6) {
            if (dest == c) continue
            val destCol = state.tableau[dest]
            if (!canPlaceOnTableau(moving, destCol)) continue
            val destTop = destCol.lastOrNull()
            hints.add(
                SolitaireHint(
                    source = SolitaireHintTarget.Tableau(c, firstUp),
                    destination = SolitaireHintTarget.Tableau(dest, if (destTop == null) -1 else destCol.lastIndex),
                    kind = if (destTop == null) SolitaireHintKind.TO_EMPTY_COLUMN else SolitaireHintKind.TO_TABLEAU,
                    movingCard = moving,
                    destCard = destTop,
                    priority = 92,
                ),
            )
        }
    }

    // 4. Waste top -> Tableau
    if (wasteTop != null) {
        for (dest in 0..6) {
            val destCol = state.tableau[dest]
            if (!canPlaceOnTableau(wasteTop, destCol)) continue
            val destTop = destCol.lastOrNull()
            hints.add(
                SolitaireHint(
                    source = SolitaireHintTarget.Waste,
                    destination = SolitaireHintTarget.Tableau(dest, if (destTop == null) -1 else destCol.lastIndex),
                    kind = if (destTop == null) SolitaireHintKind.TO_EMPTY_COLUMN else SolitaireHintKind.TO_TABLEAU,
                    movingCard = wasteTop,
                    destCard = destTop,
                    priority = 76,
                ),
            )
        }
    }

    return hints
}

private fun findMultiStepProgressHint(
    root: SolitaireState,
    initStockWastePlayable: Boolean,
): SolitaireHint? {
    val initFoundationMask = root.foundationMask()
    val initFaceDown = root.faceDownCount()
    val visited = HashSet<String>(SOLITAIRE_BFS_MAX_STATES)
    val queue = ArrayDeque<SolitaireBfsNode>(64)

    visited.add(canonicalBoardKey(root))
    queue.addLast(SolitaireBfsNode(root, firstHint = null, depth = 0))

    fun isProgress(next: SolitaireState): Boolean {
        if (next.faceDownCount() < initFaceDown) return true
        if ((next.foundationMask() and initFoundationMask.inv()) != 0L) return true
        if (!initStockWastePlayable && hasAnyPlayableStockOrWasteCard(next)) return true
        return false
    }

    while (queue.isNotEmpty() && visited.size < SOLITAIRE_BFS_MAX_STATES) {
        val node = queue.removeFirst()
        if (node.depth >= SOLITAIRE_BFS_MAX_DEPTH) continue
        val cur = node.state

        // A. Tableau top -> Foundation
        for (c in 0..6) {
            val col = cur.tableau[c]
            val card = col.lastOrNull() ?: continue
            if (!card.faceUp) continue
            val fIdx = findFoundationIndexFor(card, cur.foundations) ?: continue
            val sel = SolitaireSelection.Tableau(c, col.lastIndex)
            val next = moveSelectionToFoundation(cur, sel, fIdx) ?: continue
            val stepHint = node.firstHint ?: SolitaireHint(
                source = SolitaireHintTarget.Tableau(c, col.lastIndex),
                destination = SolitaireHintTarget.Foundation(fIdx),
                kind = SolitaireHintKind.TO_FOUNDATION,
                movingCard = card,
                destCard = cur.foundations[fIdx].lastOrNull(),
                priority = 68,
            )
            if (isProgress(next)) return stepHint
            if (node.depth + 1 < SOLITAIRE_BFS_MAX_DEPTH && visited.size < SOLITAIRE_BFS_MAX_STATES) {
                val key = canonicalBoardKey(next)
                if (visited.add(key)) {
                    queue.addLast(SolitaireBfsNode(next, stepHint, node.depth + 1))
                }
            }
        }

        // B. Tableau sub-stack -> Tableau
        for (c in 0..6) {
            val col = cur.tableau[c]
            for (idx in col.indices) {
                val moving = col[idx]
                if (!moving.faceUp) continue
                for (dest in 0..6) {
                    if (dest == c) continue
                    val destCol = cur.tableau[dest]
                    if (idx == 0 && moving.rank == 13 && destCol.isEmpty()) continue
                    if (!canPlaceOnTableau(moving, destCol)) continue
                    val sel = SolitaireSelection.Tableau(c, idx)
                    val next = moveSelectionToTableau(cur, sel, dest) ?: continue
                    val destTop = destCol.lastOrNull()
                    val stepHint = node.firstHint ?: SolitaireHint(
                        source = SolitaireHintTarget.Tableau(c, idx),
                        destination = SolitaireHintTarget.Tableau(dest, if (destTop == null) -1 else destCol.lastIndex),
                        kind = if (destTop == null) {
                            SolitaireHintKind.TO_EMPTY_COLUMN
                        } else {
                            SolitaireHintKind.TO_TABLEAU
                        },
                        movingCard = moving,
                        destCard = destTop,
                        priority = 66,
                    )
                    if (isProgress(next)) return stepHint
                    if (node.depth + 1 < SOLITAIRE_BFS_MAX_DEPTH && visited.size < SOLITAIRE_BFS_MAX_STATES) {
                        val key = canonicalBoardKey(next)
                        if (visited.add(key)) {
                            queue.addLast(SolitaireBfsNode(next, stepHint, node.depth + 1))
                        }
                    }
                }
            }
        }

        // C. Foundation -> Tableau (rank >= 3 only; depth < 2 so room remains to capitalize)
        if (node.depth < 2) {
            for (fIdx in 0..3) {
                val pile = cur.foundations[fIdx]
                val card = pile.lastOrNull() ?: continue
                if (card.rank < 3) continue
                for (dest in 0..6) {
                    val destCol = cur.tableau[dest]
                    if (!canPlaceOnTableau(card, destCol)) continue
                    val sel = SolitaireSelection.Foundation(fIdx)
                    val next = moveSelectionToTableau(cur, sel, dest) ?: continue
                    val destTop = destCol.lastOrNull()
                    val stepHint = node.firstHint ?: SolitaireHint(
                        source = SolitaireHintTarget.Foundation(fIdx),
                        destination = SolitaireHintTarget.Tableau(dest, if (destTop == null) -1 else destCol.lastIndex),
                        kind = if (destTop == null) {
                            SolitaireHintKind.TO_EMPTY_COLUMN
                        } else {
                            SolitaireHintKind.TO_TABLEAU
                        },
                        movingCard = card,
                        destCard = destTop,
                        priority = 48,
                    )
                    if (isProgress(next)) return stepHint
                    if (node.depth + 1 < SOLITAIRE_BFS_MAX_DEPTH && visited.size < SOLITAIRE_BFS_MAX_STATES) {
                        val key = canonicalBoardKey(next)
                        if (visited.add(key)) {
                            queue.addLast(SolitaireBfsNode(next, stepHint, node.depth + 1))
                        }
                    }
                }
            }
        }
    }

    return null
}

internal fun analyzeSolitaireBoard(state: SolitaireState): SolitaireBoardAnalysis {
    if (state.won) {
        return SolitaireBoardAnalysis(
            hasMoves = true,
            bestHint = null,
            hasDirectPlayableMove = false,
        )
    }

    if (state.canAutoComplete) {
        var bestCol = -1
        var bestRank = Int.MAX_VALUE
        var bestFoundation = -1
        for (c in 0..6) {
            val card = state.tableau[c].lastOrNull() ?: continue
            val fIdx = findFoundationIndexFor(card, state.foundations) ?: continue
            if (card.rank < bestRank) {
                bestRank = card.rank
                bestCol = c
                bestFoundation = fIdx
            }
        }
        if (bestCol >= 0 && bestFoundation >= 0) {
            val col = state.tableau[bestCol]
            val card = col.last()
            return SolitaireBoardAnalysis(
                hasMoves = true,
                bestHint = SolitaireHint(
                    source = SolitaireHintTarget.Tableau(bestCol, col.lastIndex),
                    destination = SolitaireHintTarget.Foundation(bestFoundation),
                    kind = SolitaireHintKind.TO_FOUNDATION,
                    movingCard = card,
                    destCard = state.foundations[bestFoundation].lastOrNull(),
                    priority = 100,
                ),
                hasDirectPlayableMove = true,
            )
        }
    }

    val directHints = collectDirectProductiveHints(state)
    if (directHints.isNotEmpty()) {
        val best = directHints.maxBy { it.priority }
        return SolitaireBoardAnalysis(
            hasMoves = true,
            bestHint = best,
            hasDirectPlayableMove = true,
        )
    }

    val buriedStockPlayable = hasPlayableBuriedStockOrWasteCard(state)
    val stockHint = if (buriedStockPlayable) {
        val kind = if (state.stock.isNotEmpty()) {
            SolitaireHintKind.DRAW_STOCK
        } else {
            SolitaireHintKind.RECYCLE_STOCK
        }
        SolitaireHint(
            source = SolitaireHintTarget.Stock,
            destination = SolitaireHintTarget.Stock,
            kind = kind,
            movingCard = null,
            destCard = null,
            priority = 55,
        )
    } else {
        null
    }

    val bfsHint = findMultiStepProgressHint(
        root = state,
        initStockWastePlayable = buriedStockPlayable,
    )

    val chosen = when {
        bfsHint != null && (stockHint == null || bfsHint.priority >= stockHint.priority) -> bfsHint
        stockHint != null -> stockHint
        else -> bfsHint
    }

    return SolitaireBoardAnalysis(
        hasMoves = chosen != null,
        bestHint = chosen,
        hasDirectPlayableMove = chosen != null &&
            chosen.kind != SolitaireHintKind.DRAW_STOCK &&
            chosen.kind != SolitaireHintKind.RECYCLE_STOCK,
    )
}

internal fun applySolitaireHint(state: SolitaireState, hint: SolitaireHint): SolitaireState? {
    if (hint.kind == SolitaireHintKind.DRAW_STOCK || hint.kind == SolitaireHintKind.RECYCLE_STOCK) {
        if (state.stock.isEmpty() && state.waste.isEmpty()) return null
        return drawFromStock(state)
    }
    val sel = when (val src = hint.source) {
        SolitaireHintTarget.Waste -> SolitaireSelection.Waste
        is SolitaireHintTarget.Tableau -> SolitaireSelection.Tableau(src.col, src.cardIndex)
        is SolitaireHintTarget.Foundation -> SolitaireSelection.Foundation(src.idx)
        SolitaireHintTarget.Stock -> return null
    }
    return when (val dst = hint.destination) {
        is SolitaireHintTarget.Foundation -> moveSelectionToFoundation(state, sel, dst.idx)
        is SolitaireHintTarget.Tableau -> moveSelectionToTableau(state, sel, dst.col)
        SolitaireHintTarget.Stock, SolitaireHintTarget.Waste -> null
    }
}

private fun formatSolitaireHint(hint: SolitaireHint, strings: AppStrings): String {
    return when (hint.kind) {
        SolitaireHintKind.DRAW_STOCK -> strings.miniGameHintDrawStock
        SolitaireHintKind.RECYCLE_STOCK -> strings.miniGameHintRecycleStock
        SolitaireHintKind.TO_FOUNDATION -> String.format(
            strings.miniGameHintToFoundationFmt,
            hint.movingCard?.displayLabel ?: "",
        )
        SolitaireHintKind.TO_EMPTY_COLUMN -> String.format(
            strings.miniGameHintToEmptyColFmt,
            hint.movingCard?.displayLabel ?: "",
        )
        SolitaireHintKind.TO_TABLEAU -> String.format(
            strings.miniGameHintMoveFmt,
            hint.movingCard?.displayLabel ?: "",
            hint.destCard?.displayLabel ?: "",
        )
    }
}

@Composable
fun SolitaireGamePlayfield(
    restartNonce: Int,
    undoNonce: Int,
    hintNonce: Int,
    onStatsChanged: (score: Int, moves: Int, canUndo: Boolean, canHint: Boolean, hintActive: Boolean) -> Unit,
    onWin: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val strings = LocalAppStrings.current
    var state by remember(restartNonce) { mutableStateOf(dealSolitaire()) }
    var selection by remember(restartNonce) { mutableStateOf<SolitaireSelection?>(null) }
    var undoStack by remember(restartNonce) { mutableStateOf<List<SolitaireState>>(emptyList()) }
    var autoCompleting by remember(restartNonce) { mutableStateOf(false) }
    var landNonce by remember(restartNonce) { mutableIntStateOf(0) }
    var animatedLandNonce by remember(restartNonce) { mutableIntStateOf(0) }
    val landAnim = remember(restartNonce) { Animatable(1f) }
    var analysisUi by remember(restartNonce) {
        mutableStateOf<SolitaireAnalysisUiState>(SolitaireAnalysisUiState.Analyzing)
    }
    var activeHint by remember(restartNonce) { mutableStateOf<SolitaireHint?>(null) }
    var interactionNonce by remember(restartNonce) { mutableIntStateOf(0) }
    var consecutiveStockTaps by remember(restartNonce) { mutableIntStateOf(0) }
    var showStuckOverlay by remember(restartNonce) { mutableStateOf(false) }
    var dismissedStuckBanner by remember(restartNonce) { mutableStateOf(false) }

    val currentAnalysis = (analysisUi as? SolitaireAnalysisUiState.Ready)
        ?.takeIf { it.stateRef === state }
        ?.result
    val lastReadyHasHint = (analysisUi as? SolitaireAnalysisUiState.Ready)
        ?.result?.bestHint != null
    val isStuck = !state.won && !autoCompleting && currentAnalysis != null && !currentAnalysis.hasMoves
    val canHint = !state.won && !autoCompleting && (
        if (currentAnalysis != null) currentAnalysis.bestHint != null else lastReadyHasHint
        )

    fun resetBoard() {
        state = dealSolitaire()
        selection = null
        undoStack = emptyList()
        autoCompleting = false
        activeHint = null
        showStuckOverlay = false
        dismissedStuckBanner = false
        consecutiveStockTaps = 0
        interactionNonce++
        analysisUi = SolitaireAnalysisUiState.Analyzing
    }

    fun performUndo() {
        if (undoStack.isEmpty() || autoCompleting) return
        val prev = undoStack.last()
        val remaining = undoStack.dropLast(1)
        undoStack = remaining
        state = prev
        selection = null
        activeHint = null
        showStuckOverlay = false
        dismissedStuckBanner = false
        consecutiveStockTaps = 0
        interactionNonce++
    }

    fun pushAndApply(next: SolitaireState, fromStock: Boolean = false) {
        val nextHistory = if (undoStack.size >= MAX_SOLITAIRE_UNDO) {
            undoStack.drop(1) + state
        } else {
            undoStack + state
        }
        undoStack = nextHistory
        state = next
        selection = null
        activeHint = null
        showStuckOverlay = false
        dismissedStuckBanner = false
        if (fromStock) {
            consecutiveStockTaps++
        } else {
            consecutiveStockTaps = 0
        }
        interactionNonce++
        landNonce++
        if (next.won) {
            autoCompleting = false
            onWin(next.score)
        }
    }

    LaunchedEffect(restartNonce) {
        landAnim.snapTo(1f)
    }

    LaunchedEffect(state, undoStack.size, canHint, activeHint, restartNonce) {
        onStatsChanged(state.score, state.moves, undoStack.isNotEmpty(), canHint, activeHint != null)
    }

    LaunchedEffect(state, restartNonce) {
        if (state.won) {
            analysisUi = SolitaireAnalysisUiState.Ready(
                state,
                SolitaireBoardAnalysis(hasMoves = true, bestHint = null, hasDirectPlayableMove = false),
            )
            return@LaunchedEffect
        }
        val analyzed = withContext(Dispatchers.Default) { analyzeSolitaireBoard(state) }
        analysisUi = SolitaireAnalysisUiState.Ready(state, analyzed)
        val cycleThreshold = (state.stock.size + state.waste.size + 1).coerceAtLeast(4)
        if (!autoCompleting && consecutiveStockTaps >= cycleThreshold) {
            val h = analyzed.bestHint
            if (h != null &&
                h.kind != SolitaireHintKind.DRAW_STOCK &&
                h.kind != SolitaireHintKind.RECYCLE_STOCK
            ) {
                activeHint = h
                consecutiveStockTaps = 0
            }
        }
    }

    LaunchedEffect(state, interactionNonce, autoCompleting, currentAnalysis, activeHint, restartNonce) {
        if (state.won || autoCompleting || activeHint != null) return@LaunchedEffect
        val hint = currentAnalysis?.bestHint ?: return@LaunchedEffect
        delay(SOLITAIRE_IDLE_HINT_DELAY_MS)
        if (!state.won && !autoCompleting) {
            activeHint = hint
        }
    }

    LaunchedEffect(isStuck, state, restartNonce) {
        if (!isStuck) {
            showStuckOverlay = false
            return@LaunchedEffect
        }
        delay(SOLITAIRE_STUCK_OVERLAY_DELAY_MS)
        showStuckOverlay = true
        com.originhooks.app.ui.home.CompanionEventBus.emitMiniGame(
            OriginMiniGame.SOLITAIRE.id,
            com.originhooks.app.ui.home.MiniGameMoodEvent.STUCK,
            value = state.score,
        )
    }

    LaunchedEffect(landNonce) {
        if (landNonce <= 0) return@LaunchedEffect
        landAnim.snapTo(0.86f)
        animatedLandNonce = landNonce
        landAnim.animateTo(1f, tween(durationMillis = 150, easing = FastOutSlowInEasing))
    }

    LaunchedEffect(undoNonce) {
        if (undoNonce <= 0) return@LaunchedEffect
        performUndo()
    }

    LaunchedEffect(hintNonce) {
        if (hintNonce <= 0 || state.won || autoCompleting) return@LaunchedEffect
        if (activeHint != null) {
            activeHint = null
            interactionNonce++
        } else {
            val resolved = currentAnalysis ?: withContext(Dispatchers.Default) {
                analyzeSolitaireBoard(state)
            }
            val hint = resolved.bestHint
            if (hint != null) {
                activeHint = hint
                com.originhooks.app.ui.home.CompanionEventBus.emitMiniGame(
                    OriginMiniGame.SOLITAIRE.id,
                    com.originhooks.app.ui.home.MiniGameMoodEvent.HINT_USED,
                    value = state.score,
                )
            }
        }
    }

    LaunchedEffect(autoCompleting, state, restartNonce) {
        if (!autoCompleting || state.won) return@LaunchedEffect
        delay(65L)
        val stepped = stepAutoComplete(state)
        if (stepped != null) {
            state = stepped
            landNonce++
            if (stepped.won) {
                autoCompleting = false
                onWin(stepped.score)
            }
        } else {
            autoCompleting = false
        }
    }

    fun onTapStock() {
        if (state.won || autoCompleting) return
        if (state.stock.isEmpty() && state.waste.isEmpty()) return
        pushAndApply(drawFromStock(state), fromStock = true)
    }

    fun onTapWaste() {
        if (state.won || autoCompleting) return
        interactionNonce++
        if (state.waste.isEmpty()) {
            selection = null
            return
        }
        if (selection == SolitaireSelection.Waste) {
            val moved = trySmartAutoMove(state, SolitaireSelection.Waste)
            if (moved != null) pushAndApply(moved) else selection = null
        } else {
            selection = SolitaireSelection.Waste
        }
    }

    fun onTapFoundation(fIdx: Int) {
        if (state.won || autoCompleting) return
        interactionNonce++
        val cur = selection
        if (cur != null) {
            if (cur is SolitaireSelection.Foundation && cur.idx == fIdx) {
                val moved = trySmartAutoMove(state, cur)
                if (moved != null) pushAndApply(moved) else selection = null
                return
            }
            val moved = moveSelectionToFoundation(state, cur, fIdx)
            if (moved != null) {
                pushAndApply(moved)
                return
            }
        }
        selection = if (state.foundations[fIdx].isNotEmpty()) SolitaireSelection.Foundation(fIdx) else null
    }

    fun onTapTableau(col: Int, cardIndex: Int?) {
        if (state.won || autoCompleting) return
        interactionNonce++
        val cur = selection
        val columnCards = state.tableau[col]
        if (cur != null) {
            if (cur is SolitaireSelection.Tableau && cur.col == col && cur.cardIndex == cardIndex) {
                val moved = trySmartAutoMove(state, cur)
                if (moved != null) pushAndApply(moved) else selection = null
                return
            }
            val moved = moveSelectionToTableau(state, cur, col)
            if (moved != null) {
                pushAndApply(moved)
                return
            }
        }
        if (cardIndex != null && cardIndex in columnCards.indices && columnCards[cardIndex].faceUp) {
            selection = SolitaireSelection.Tableau(col, cardIndex)
        } else {
            selection = null
        }
    }

    val accent = OriginMiniGame.SOLITAIRE.accent
    val landScale = if (landNonce == 0) 1f else if (animatedLandNonce == landNonce) landAnim.value else 0.86f
    val landedId = state.lastMovedCardId
    val hintPulse = if (activeHint != null) {
        val transition = rememberInfiniteTransition(label = "sol_hint_pulse")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 720, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "sol_hint_glow",
        ).value
    } else {
        0f
    }
    val stockHinted = activeHint?.let {
        it.kind == SolitaireHintKind.DRAW_STOCK || it.kind == SolitaireHintKind.RECYCLE_STOCK
    } == true

    Box(
        modifier = modifier
            .fillMaxSize()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xF0111F1B))
            .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
            .padding(horizontal = 7.dp, vertical = 10.dp),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val slotGap = 4.dp
                val cardW = ((maxWidth - slotGap * 6) / 7f).coerceAtLeast(36.dp)
                val cardH = (cardW * 1.42f).coerceIn(58.dp, 84.dp)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(slotGap),
                ) {
                    SolitaireStockSlot(
                        count = state.stock.size,
                        canRecycle = state.waste.isNotEmpty(),
                        width = cardW,
                        height = cardH,
                        accent = accent,
                        hintHighlight = stockHinted,
                        hintPulse = hintPulse,
                        onClick = ::onTapStock,
                    )

                    val wasteTop = state.waste.lastOrNull()
                    if (wasteTop != null) {
                        SolitaireFaceUpCard(
                            card = wasteTop,
                            width = cardW,
                            height = cardH,
                            selected = selection == SolitaireSelection.Waste,
                            accent = accent,
                            showCenterPip = true,
                            arrivalScale = if (wasteTop.id == landedId) landScale else 1f,
                            hintRole = if (activeHint?.source == SolitaireHintTarget.Waste) {
                                SolitaireHintRole.SOURCE
                            } else {
                                SolitaireHintRole.NONE
                            },
                            hintPulse = hintPulse,
                            onClick = ::onTapWaste,
                        )
                    } else {
                        SolitaireEmptySlot(
                            label = "",
                            width = cardW,
                            height = cardH,
                            accent = accent,
                            hintHighlight = false,
                            hintPulse = 0f,
                            onClick = ::onTapWaste,
                        )
                    }

                    Spacer(Modifier.width(cardW))

                    for (fIdx in 0..3) {
                        val top = state.foundations[fIdx].lastOrNull()
                        val fRole = when {
                            activeHint?.source == SolitaireHintTarget.Foundation(fIdx) -> SolitaireHintRole.SOURCE
                            activeHint?.destination == SolitaireHintTarget.Foundation(fIdx) -> SolitaireHintRole.DESTINATION
                            else -> SolitaireHintRole.NONE
                        }
                        if (top != null) {
                            SolitaireFaceUpCard(
                                card = top,
                                width = cardW,
                                height = cardH,
                                selected = selection == SolitaireSelection.Foundation(fIdx),
                                accent = accent,
                                showCenterPip = true,
                                arrivalScale = if (top.id == landedId) landScale else 1f,
                                hintRole = fRole,
                                hintPulse = hintPulse,
                                onClick = { onTapFoundation(fIdx) },
                            )
                        } else {
                            SolitaireEmptySlot(
                                label = "A",
                                width = cardW,
                                height = cardH,
                                accent = accent,
                                hintHighlight = fRole == SolitaireHintRole.DESTINATION,
                                hintPulse = hintPulse,
                                onClick = { onTapFoundation(fIdx) },
                            )
                        }
                    }
                }
            }

            if (state.canAutoComplete && !autoCompleting) {
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent)
                        .clickable {
                            selection = null
                            undoStack = emptyList()
                            activeHint = null
                            autoCompleting = true
                        }
                        .padding(horizontal = 16.dp, vertical = 7.dp),
                ) {
                    MiuixText(
                        text = "✨ ${strings.miniGameAutoComplete}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                val slotGap = 4.dp
                val cardW = ((maxWidth - slotGap * 6) / 7f).coerceAtLeast(36.dp)
                val cardH = (cardW * 1.42f).coerceIn(58.dp, 84.dp)
                val availH = maxHeight

                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(slotGap),
                ) {
                    for (col in 0..6) {
                        val cards = state.tableau[col]
                        val faceDownCount = cards.count { !it.faceUp }
                        val faceUpCount = cards.size - faceDownCount
                        val rawDown = 9.dp
                        val rawUp = 23.dp
                        val rawTotal = rawDown * faceDownCount +
                            rawUp * (faceUpCount - 1).coerceAtLeast(0) +
                            cardH
                        val (downStep, upStep) = if (rawTotal <= availH - 4.dp || cards.size <= 1) {
                            rawDown to rawUp
                        } else {
                            val budget = (availH - cardH - 4.dp).coerceAtLeast(24.dp)
                            val weighted = faceDownCount * 0.42f + (faceUpCount - 1).coerceAtLeast(0)
                            val unit = if (weighted > 0f) budget / weighted else rawUp
                            (unit * 0.42f).coerceIn(5.dp, rawDown) to unit.coerceIn(14.dp, rawUp)
                        }

                        Box(
                            modifier = Modifier
                                .width(cardW)
                                .fillMaxSize()
                                .clickable { onTapTableau(col, null) },
                        ) {
                            if (cards.isEmpty()) {
                                val emptyColHinted =
                                    activeHint?.destination == SolitaireHintTarget.Tableau(col, -1)
                                SolitaireEmptySlot(
                                    label = "K",
                                    width = cardW,
                                    height = cardH,
                                    accent = accent,
                                    hintHighlight = emptyColHinted,
                                    hintPulse = hintPulse,
                                    onClick = { onTapTableau(col, null) },
                                )
                            } else {
                                var curY = 0.dp
                                val selTab = selection as? SolitaireSelection.Tableau
                                val hintSrcTab = activeHint?.source as? SolitaireHintTarget.Tableau
                                val hintDstTab = activeHint?.destination as? SolitaireHintTarget.Tableau
                                for (idx in cards.indices) {
                                    val card = cards[idx]
                                    val targetY = curY
                                    val isSelected = selTab != null && selTab.col == col && idx >= selTab.cardIndex
                                    val cardHintRole = when {
                                        hintSrcTab != null && hintSrcTab.col == col && idx >= hintSrcTab.cardIndex ->
                                            SolitaireHintRole.SOURCE
                                        hintDstTab != null && hintDstTab.col == col && idx == hintDstTab.cardIndex ->
                                            SolitaireHintRole.DESTINATION
                                        else -> SolitaireHintRole.NONE
                                    }
                                    val animY by animateDpAsState(
                                        targetValue = targetY,
                                        animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                                        label = "sol_y_${col}_$idx",
                                    )
                                    if (card.faceUp) {
                                        SolitaireFaceUpCard(
                                            card = card,
                                            width = cardW,
                                            height = cardH,
                                            selected = isSelected,
                                            accent = accent,
                                            showCenterPip = idx == cards.lastIndex,
                                            arrivalScale = if (card.id == landedId) landScale else 1f,
                                            hintRole = cardHintRole,
                                            hintPulse = hintPulse,
                                            onClick = { onTapTableau(col, idx) },
                                            modifier = Modifier.offset(y = animY),
                                        )
                                        curY += upStep
                                    } else {
                                        SolitaireCardBack(
                                            width = cardW,
                                            height = cardH,
                                            modifier = Modifier.offset(y = animY),
                                        )
                                        curY += downStep
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val visibleHint = activeHint
            if (visibleHint != null && !state.won && !autoCompleting) {
                Spacer(Modifier.height(6.dp))
                SolitaireHintPill(
                    text = String.format(
                        strings.miniGameHintPrefixFmt,
                        formatSolitaireHint(visibleHint, strings),
                    ),
                    applyLabel = strings.miniGameHintApply,
                    onApply = {
                        val next = applySolitaireHint(state, visibleHint)
                        if (next != null) {
                            val isStockStep = visibleHint.kind == SolitaireHintKind.DRAW_STOCK ||
                                visibleHint.kind == SolitaireHintKind.RECYCLE_STOCK
                            pushAndApply(next, fromStock = isStockStep)
                        } else {
                            activeHint = null
                        }
                    },
                    onDismiss = {
                        activeHint = null
                        interactionNonce++
                    },
                )
            } else if (isStuck && dismissedStuckBanner && !state.won && !autoCompleting) {
                Spacer(Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xEE2B1D12))
                        .border(1.dp, SOLITAIRE_STUCK_AMBER.copy(alpha = 0.72f), RoundedCornerShape(12.dp))
                        .clickable { dismissedStuckBanner = false }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    MiuixText(
                        text = "⚠ ${strings.miniGameNoMovesTitle}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = SOLITAIRE_STUCK_AMBER,
                    )
                }
            }
        }

        if (isStuck && showStuckOverlay && !dismissedStuckBanner && !state.won && !autoCompleting) {
            val hasStockOrWaste = state.stock.isNotEmpty() || state.waste.isNotEmpty()
            SolitaireNoMovesOverlay(
                title = strings.miniGameNoMovesTitle,
                subtitle = if (hasStockOrWaste) {
                    strings.miniGameNoMovesWithStockDesc
                } else {
                    strings.miniGameNoMovesDesc
                },
                canUndo = undoStack.isNotEmpty(),
                undoLabel = "↩ ${strings.miniGameUndo}",
                restartLabel = "↻ ${strings.miniGamePlayAgain}",
                inspectLabel = strings.miniGameInspectBoard,
                accent = accent,
                onUndo = ::performUndo,
                onRestart = ::resetBoard,
                onInspect = { dismissedStuckBanner = true },
            )
        }

        if (state.won) {
            GameOverlayBanner(
                title = strings.miniGameYouWin,
                subtitle = String.format(strings.miniGameScoreFmt, state.score),
                accent = accent,
                actionLabel = strings.miniGamePlayAgain,
                onAction = ::resetBoard,
            )
        }
    }
}

@Composable
private fun SolitaireHintPill(
    text: String,
    applyLabel: String,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xF2141E1C))
            .border(1.2.dp, SOLITAIRE_HINT_GOLD.copy(alpha = 0.78f), RoundedCornerShape(14.dp))
            .padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        MiuixText(
            text = "💡 $text",
            fontSize = 12.5.sp,
            fontWeight = FontWeight.SemiBold,
            color = Color(0xFFFFF4D2),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(SOLITAIRE_HINT_GOLD)
                .clickable(onClick = onApply)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            MiuixText(
                text = applyLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF1A1508),
            )
        }
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(9.dp))
                .background(Color.White.copy(alpha = 0.12f))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 8.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            MiuixText(
                text = "✕",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White.copy(alpha = 0.78f),
            )
        }
    }
}

@Composable
private fun SolitaireNoMovesOverlay(
    title: String,
    subtitle: String,
    canUndo: Boolean,
    undoLabel: String,
    restartLabel: String,
    inspectLabel: String,
    accent: Color,
    onUndo: () -> Unit,
    onRestart: () -> Unit,
    onInspect: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.64f))
            .clickable(onClick = onInspect),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xF5151C24))
                .border(1.2.dp, SOLITAIRE_STUCK_AMBER.copy(alpha = 0.72f), RoundedCornerShape(20.dp))
                .clickable(enabled = false, onClick = {})
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            MiuixText(
                text = "⚠ $title",
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = SOLITAIRE_STUCK_AMBER,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            MiuixText(
                text = subtitle,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.82f),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (canUndo) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF233042))
                            .border(1.dp, Color.White.copy(alpha = 0.22f), RoundedCornerShape(12.dp))
                            .clickable(onClick = onUndo)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        MiuixText(
                            text = undoLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1,
                        )
                    }
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(accent)
                        .clickable(onClick = onRestart)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    MiuixText(
                        text = restartLabel,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            MiuixText(
                text = inspectLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White.copy(alpha = 0.62f),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onInspect)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
private fun SolitaireStockSlot(
    count: Int,
    canRecycle: Boolean,
    width: Dp,
    height: Dp,
    accent: Color,
    hintHighlight: Boolean,
    hintPulse: Float,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val pulseScale = if (hintHighlight) 1f + 0.04f * hintPulse else 1f
    val borderColor = if (hintHighlight) {
        SOLITAIRE_HINT_GOLD.copy(alpha = 0.72f + 0.28f * hintPulse)
    } else if (count > 0) {
        accent.copy(alpha = 0.65f)
    } else {
        accent.copy(alpha = if (canRecycle) 0.55f else 0.22f)
    }
    val borderWidth = if (hintHighlight) 2.4.dp else if (count > 0) 1.2.dp else 1.dp

    if (count > 0) {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                }
                .clip(shape)
                .background(if (hintHighlight) Color(0xFF2F3F5E) else Color(0xFF21314F))
                .border(borderWidth, borderColor, shape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .padding(4.dp)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(5.dp))
                    .border(
                        0.8.dp,
                        if (hintHighlight) SOLITAIRE_HINT_GOLD.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.22f),
                        RoundedCornerShape(5.dp),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                MiuixText(
                    text = count.toString(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hintHighlight) SOLITAIRE_HINT_GOLD else Color.White.copy(alpha = 0.90f),
                )
            }
        }
    } else {
        Box(
            modifier = Modifier
                .width(width)
                .height(height)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                }
                .clip(shape)
                .background(if (hintHighlight) SOLITAIRE_HINT_GOLD.copy(alpha = 0.16f) else Color(0x40182C26))
                .border(borderWidth, borderColor, shape)
                .clickable(enabled = canRecycle, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            MiuixText(
                text = if (canRecycle) "↻" else "",
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = if (hintHighlight) SOLITAIRE_HINT_GOLD else accent,
            )
        }
    }
}

@Composable
private fun SolitaireEmptySlot(
    label: String,
    width: Dp,
    height: Dp,
    accent: Color,
    hintHighlight: Boolean,
    hintPulse: Float,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(8.dp)
    val pulseScale = if (hintHighlight) 1f + 0.03f * hintPulse else 1f
    val borderColor = if (hintHighlight) {
        SOLITAIRE_HINT_CYAN.copy(alpha = 0.68f + 0.32f * hintPulse)
    } else {
        accent.copy(alpha = 0.28f)
    }
    val bgColor = if (hintHighlight) {
        SOLITAIRE_HINT_CYAN.copy(alpha = 0.14f + 0.10f * hintPulse)
    } else {
        Color(0x38192C26)
    }
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .graphicsLayer {
                scaleX = pulseScale
                scaleY = pulseScale
            }
            .clip(shape)
            .background(bgColor)
            .border(if (hintHighlight) 2.2.dp else 1.dp, borderColor, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (label.isNotEmpty()) {
            MiuixText(
                text = label,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = if (hintHighlight) SOLITAIRE_HINT_CYAN else Color.White.copy(alpha = 0.22f),
            )
        }
    }
}

@Composable
private fun SolitaireCardBack(
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = modifier
            .width(width)
            .height(height)
            .clip(shape)
            .background(Color(0xFF1E2D47))
            .border(1.dp, Color(0xFF476494), shape)
            .padding(3.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(5.dp))
                .background(Color(0xFF273A5C))
                .border(0.7.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(5.dp)),
        )
    }
}

@Composable
private fun SolitaireFaceUpCard(
    card: SolitaireCard,
    width: Dp,
    height: Dp,
    selected: Boolean,
    accent: Color,
    showCenterPip: Boolean,
    arrivalScale: Float,
    hintRole: SolitaireHintRole,
    hintPulse: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    val ink = if (card.isRed) Color(0xFFD92E42) else Color(0xFF1A202C)
    val borderColor = when {
        selected -> accent
        hintRole == SolitaireHintRole.SOURCE -> SOLITAIRE_HINT_GOLD.copy(alpha = 0.72f + 0.28f * hintPulse)
        hintRole == SolitaireHintRole.DESTINATION -> SOLITAIRE_HINT_CYAN.copy(alpha = 0.68f + 0.32f * hintPulse)
        else -> Color(0xFFCBD2DF)
    }
    val borderWidth = when {
        selected -> 2.2.dp
        hintRole != SolitaireHintRole.NONE -> 2.4.dp
        else -> 1.dp
    }
    val bgColor = when {
        selected -> Color(0xFFE7FFF3)
        hintRole == SolitaireHintRole.SOURCE -> Color(0xFFFFF6D6)
        hintRole == SolitaireHintRole.DESTINATION -> Color(0xFFE8F7FF)
        else -> Color(0xFFF7F8FC)
    }

    val liftDp by animateDpAsState(
        targetValue = when {
            selected -> (-5).dp
            hintRole == SolitaireHintRole.SOURCE -> (-2.5f * hintPulse).dp
            else -> 0.dp
        },
        animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
        label = "sol_lift",
    )
    val selScale by animateFloatAsState(
        targetValue = if (selected) 1.03f else 1f,
        animationSpec = tween(durationMillis = 130, easing = FastOutSlowInEasing),
        label = "sol_scale",
    )
    val hintScale = when {
        selected -> 1f
        hintRole == SolitaireHintRole.SOURCE -> 1f + 0.025f * hintPulse
        hintRole == SolitaireHintRole.DESTINATION -> 1f + 0.02f * hintPulse
        else -> 1f
    }
    val finalScale = selScale * arrivalScale * hintScale

    Box(
        modifier = modifier
            .offset(y = liftDp)
            .width(width)
            .height(height)
            .graphicsLayer {
                scaleX = finalScale
                scaleY = finalScale
            }
            .clip(shape)
            .background(bgColor)
            .border(borderWidth, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 2.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MiuixText(
                text = card.rankLabel,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = ink,
                maxLines = 1,
            )
            MiuixText(
                text = card.suitSymbol,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = ink,
                maxLines = 1,
            )
        }
        if (showCenterPip) {
            MiuixText(
                text = card.suitSymbol,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold,
                color = ink.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
            )
        }
    }
}
