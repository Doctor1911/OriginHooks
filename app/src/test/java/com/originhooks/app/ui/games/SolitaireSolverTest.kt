package com.originhooks.app.ui.games

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SolitaireSolverTest {
    // Suit helpers: 0=♠, 1=♥, 2=♦, 3=♣
    private fun sp(rank: Int, up: Boolean = true) = SolitaireCard(suit = 0, rank = rank, faceUp = up)
    private fun ht(rank: Int, up: Boolean = true) = SolitaireCard(suit = 1, rank = rank, faceUp = up)
    private fun dm(rank: Int, up: Boolean = true) = SolitaireCard(suit = 2, rank = rank, faceUp = up)
    private fun cl(rank: Int, up: Boolean = true) = SolitaireCard(suit = 3, rank = rank, faceUp = up)

    private fun foundationUpTo(suit: Int, topRank: Int): List<SolitaireCard> =
        (1..topRank).map { r -> SolitaireCard(suit = suit, rank = r, faceUp = true) }

    private fun makeState(
        stock: List<SolitaireCard> = emptyList(),
        waste: List<SolitaireCard> = emptyList(),
        foundations: List<List<SolitaireCard>> = List(4) { emptyList() },
        tableau: List<List<SolitaireCard>> = List(7) { emptyList() },
    ): SolitaireState = SolitaireState(
        stock = stock,
        waste = waste,
        foundations = foundations,
        tableau = tableau,
    )

    @Test
    fun deadlockedBoardWithEmptyStock_reportsNoMoves() {
        val state = makeState(
            tableau = listOf(
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(5)),
                listOf(ht(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertFalse(analysis.hasMoves)
        assertNull(analysis.bestHint)
    }

    @Test
    fun deadlockedBoardWithUnplayableStockCards_reportsNoMoves() {
        // Mirrors real board with hidden stock cards (K♥, K♦, 10♥) that cannot be placed anywhere.
        val state = makeState(
            stock = listOf(ht(13, up = false), dm(13, up = false), ht(10, up = false)),
            foundations = listOf(
                foundationUpTo(3, 4), // 4♣
                foundationUpTo(0, 3), // 3♠
                foundationUpTo(2, 1), // A♦
                foundationUpTo(1, 3), // 3♥
            ),
            tableau = listOf(
                listOf(sp(13), ht(12)),
                listOf(sp(6, up = false), cl(6), dm(5)),
                listOf(cl(8, up = false), dm(9)),
                listOf(ht(8, up = false), cl(13), dm(12), sp(11), dm(10), cl(9), ht(8), sp(7), ht(6)),
                listOf(sp(12), ht(11), sp(10), ht(9)),
                listOf(dm(7, up = false), dm(8)),
                listOf(cl(7, up = false), dm(11)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertFalse("Board with only unplayable stock cards must be detected as stuck", analysis.hasMoves)
        assertNull(analysis.bestHint)
    }

    @Test
    fun boardWithPlayableCardBuriedInStock_hintsDrawStock() {
        val state = makeState(
            stock = listOf(sp(10, up = false), dm(2, up = false)), // 2♦ fits on A♦ foundation
            foundations = listOf(
                foundationUpTo(3, 4),
                foundationUpTo(0, 3),
                foundationUpTo(2, 1),
                foundationUpTo(1, 3),
            ),
            tableau = listOf(
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(7)),
                listOf(ht(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        assertEquals(SolitaireHintKind.DRAW_STOCK, analysis.bestHint?.kind)
        val applied = applySolitaireHint(state, analysis.bestHint!!)
        assertNotNull(applied)
        assertEquals(1, applied!!.waste.size)
    }

    @Test
    fun boardWithPlayableCardEarlierInWaste_hintsRecycleStock() {
        val state = makeState(
            stock = emptyList(),
            waste = listOf(dm(2), sp(10)), // 2♦ buried under unplayable 10♠
            foundations = listOf(
                foundationUpTo(2, 1),
                emptyList(),
                emptyList(),
                emptyList(),
            ),
            tableau = listOf(
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(5)),
                listOf(ht(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        assertEquals(SolitaireHintKind.RECYCLE_STOCK, analysis.bestHint?.kind)
    }

    @Test
    fun singleUnplayableWasteCardWithEmptyStock_doesNotLoopRecycle() {
        val state = makeState(
            stock = emptyList(),
            waste = listOf(sp(10)),
            tableau = listOf(
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(5)),
                listOf(ht(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertFalse(analysis.hasMoves)
        assertNull(analysis.bestHint)
    }

    @Test
    fun pointlessPingPongBetweenEqualParents_reportsNoMoves() {
        // Q♥ can bounce endlessly between K♠ and K♣, making zero progress.
        val state = makeState(
            tableau = listOf(
                listOf(sp(13), ht(12)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(5)),
                listOf(ht(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertFalse("Pointless Q♥ ping-pong between K♠ and K♣ must not count as progress", analysis.hasMoves)
    }

    @Test
    fun partialStackSplitUncoveringFoundationCard_foundByBfs() {
        // Moving 4♣ off 5♥ onto 5♦ uncovers 5♥ for the Hearts foundation.
        val state = makeState(
            foundations = listOf(
                foundationUpTo(1, 4), // 4♥
                emptyList(),
                emptyList(),
                emptyList(),
            ),
            tableau = listOf(
                listOf(ht(5), cl(4)),
                listOf(dm(5)),
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        val hint = analysis.bestHint
        assertNotNull(hint)
        assertEquals(SolitaireHintTarget.Tableau(0, 1), hint!!.source)
        assertEquals(SolitaireHintTarget.Tableau(1, 0), hint.destination)

        val step1 = applySolitaireHint(state, hint)
        assertNotNull(step1)
        val step2Analysis = analyzeSolitaireBoard(step1!!)
        assertEquals(SolitaireHintKind.TO_FOUNDATION, step2Analysis.bestHint?.kind)
        assertEquals(ht(5), step2Analysis.bestHint?.movingCard)
    }

    @Test
    fun clearingColumnForWaitingKingOnHiddenCard_foundByBfs() {
        // Moving Q♥ onto K♠ clears col 1 so K♦ can move off a hidden card into empty col 1.
        val state = makeState(
            tableau = listOf(
                listOf(sp(13)),
                listOf(ht(12)),
                listOf(cl(3, up = false), dm(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(5)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        val hint = analysis.bestHint!!
        assertEquals(SolitaireHintTarget.Tableau(1, 0), hint.source)
        assertEquals(SolitaireHintTarget.Tableau(0, 0), hint.destination)

        val afterStep1 = applySolitaireHint(state, hint)!!
        val nextAnalysis = analyzeSolitaireBoard(afterStep1)
        assertTrue(nextAnalysis.hasMoves)
        assertEquals(SolitaireHintKind.TO_EMPTY_COLUMN, nextAnalysis.bestHint?.kind)
        assertEquals(dm(13), nextAnalysis.bestHint?.movingCard)
    }

    @Test
    fun clearingColumnForKingInStock_foundByBfs() {
        val state = makeState(
            stock = listOf(dm(13, up = false)),
            tableau = listOf(
                listOf(sp(13)),
                listOf(ht(12)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(5)),
                listOf(cl(5)),
                listOf(ht(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        assertEquals(SolitaireHintTarget.Tableau(1, 0), analysis.bestHint?.source)
        assertEquals(SolitaireHintTarget.Tableau(0, 0), analysis.bestHint?.destination)
    }

    @Test
    fun pullingCardFromFoundationToRevealHiddenCard_foundByBfs() {
        // Pulling 4♣ down onto 5♥ allows 3♦ (covering a face-down card) to move onto 4♣.
        val state = makeState(
            foundations = listOf(
                foundationUpTo(3, 4), // 4♣
                emptyList(),
                emptyList(),
                emptyList(),
            ),
            tableau = listOf(
                listOf(sp(9, up = false), dm(3)),
                listOf(ht(5)),
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        val hint = analysis.bestHint!!
        assertEquals(SolitaireHintTarget.Foundation(0), hint.source)
        assertEquals(SolitaireHintTarget.Tableau(1, 0), hint.destination)

        val afterPull = applySolitaireHint(state, hint)!!
        val nextHint = analyzeSolitaireBoard(afterPull).bestHint!!
        assertEquals(SolitaireHintTarget.Tableau(0, 1), nextHint.source)
        assertEquals(dm(3), nextHint.movingCard)
    }

    @Test
    fun pullingCardFromFoundationToUncoverAnotherFoundationCard_foundByBfs() {
        // 3-step sequence: pull 4♣ onto 5♦, move 3♦ off 5♥ onto 4♣, then send 5♥ to 4♥ foundation.
        val state = makeState(
            foundations = listOf(
                foundationUpTo(3, 4), // 4♣
                foundationUpTo(1, 4), // 4♥
                emptyList(),
                emptyList(),
            ),
            tableau = listOf(
                listOf(ht(5), dm(3)),
                listOf(dm(5)),
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(dm(9)),
                listOf(sp(7)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        val hint = analysis.bestHint!!
        assertEquals(SolitaireHintTarget.Foundation(0), hint.source)
        assertEquals(SolitaireHintTarget.Tableau(1, 0), hint.destination)
    }

    @Test
    fun directMovePriority_prefersFlippingAndFoundationsOverWasteTableau() {
        val state = makeState(
            waste = listOf(cl(8)), // playable on 9♦ (prio 76)
            foundations = listOf(
                foundationUpTo(1, 1), // A♥
                emptyList(),
                emptyList(),
                emptyList(),
            ),
            tableau = listOf(
                listOf(ht(2)), // 2♥ -> Foundation (prio 100)
                listOf(dm(9)),
                listOf(sp(13)),
                listOf(cl(13)),
                listOf(ht(9)),
                listOf(sp(5)),
                listOf(cl(5)),
            ),
        )
        val analysis = analyzeSolitaireBoard(state)
        assertTrue(analysis.hasMoves)
        assertEquals(SolitaireHintKind.TO_FOUNDATION, analysis.bestHint?.kind)
        assertEquals(ht(2), analysis.bestHint?.movingCard)
    }
}
