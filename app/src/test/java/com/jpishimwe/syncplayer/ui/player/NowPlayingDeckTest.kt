package com.jpishimwe.syncplayer.ui.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class NowPlayingDeckTest {
    @Test
    fun `same index is not a move`() {
        assertEquals(
            DeckMove.NONE,
            deckMove(from = 3, to = 3, predictedNext = 4, predictedPrevious = 2),
        )
    }

    @Test
    fun `stepping to the predicted next slot deals`() {
        assertEquals(
            DeckMove.DEAL,
            deckMove(from = 3, to = 4, predictedNext = 4, predictedPrevious = 2),
        )
    }

    @Test
    fun `stepping to the predicted previous slot peels`() {
        assertEquals(
            DeckMove.PEEL,
            deckMove(from = 3, to = 2, predictedNext = 4, predictedPrevious = 2),
        )
    }

    // Shuffle: the queue is in timeline order, so the next slot is not from + 1 and its index can
    // sit anywhere -- including below the current one, where a sign comparison would peel.
    @Test
    fun `a shuffled next slot below the current index still deals`() {
        assertEquals(
            DeckMove.DEAL,
            deckMove(from = 7, to = 1, predictedNext = 1, predictedPrevious = 9),
        )
    }

    @Test
    fun `a shuffled previous slot above the current index still peels`() {
        assertEquals(
            DeckMove.PEEL,
            deckMove(from = 2, to = 8, predictedNext = 5, predictedPrevious = 8),
        )
    }

    // Repeat-all, last -> first. Forward, but the indices go down: the bug the old sign
    // comparison shipped, harmless while both directions looked alike.
    @Test
    fun `the repeat-all wrap forward deals`() {
        assertEquals(
            DeckMove.DEAL,
            deckMove(from = 9, to = 0, predictedNext = 0, predictedPrevious = 8),
        )
    }

    @Test
    fun `the repeat-all wrap backward peels`() {
        assertEquals(
            DeckMove.PEEL,
            deckMove(from = 0, to = 9, predictedNext = 1, predictedPrevious = 9),
        )
    }

    // A queue-sheet tap lands on neither prediction, so the sign comparison has to carry it.
    @Test
    fun `a forward jump from the queue sheet deals`() {
        assertEquals(
            DeckMove.DEAL,
            deckMove(from = 2, to = 11, predictedNext = 3, predictedPrevious = 1),
        )
    }

    @Test
    fun `a backward jump from the queue sheet peels`() {
        assertEquals(
            DeckMove.PEEL,
            deckMove(from = 11, to = 2, predictedNext = 12, predictedPrevious = 10),
        )
    }

    // Nothing was playing: there is no card to move off or cover, and the stage skips the
    // animation entirely, but the move still has to resolve to something.
    @Test
    fun `starting from an empty player deals`() {
        assertEquals(
            DeckMove.DEAL,
            deckMove(from = -1, to = 0, predictedNext = -1, predictedPrevious = -1),
        )
    }

    // A two-track queue on repeat-all makes next and previous the same slot. The data cannot say
    // which way the user went; DEAL is the documented resolution.
    @Test
    fun `an ambiguous two-track repeat-all queue resolves as a deal`() {
        assertEquals(
            DeckMove.DEAL,
            deckMove(from = 0, to = 1, predictedNext = 1, predictedPrevious = 1),
        )
    }
}
