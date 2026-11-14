package com.jpishimwe.syncplayer.ui.player

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class QueueMovePlanTest {
    /** Applies [moves] the way `moveMediaItem` does, to check where everything ends up. */
    private fun apply(
        queue: List<String>,
        moves: List<QueueMove>,
    ): List<String> {
        val result = queue.toMutableList()
        moves.forEach { move ->
            result.remove(move.queueItemId)
            result.add(move.toPosition, move.queueItemId)
        }
        return result
    }

    private val queue = listOf("a", "b", "c", "d", "e")

    @Test
    fun `history and up-next items both land after the current track, in queue order`() {
        // current = c (index 2); a is history, e is up next.
        val moves = planMoveAfterCurrent(queue, currentIndex = 2, selectedIds = setOf("a", "e"))

        assertEquals(listOf("b", "c", "a", "e", "d"), apply(queue, moves))
    }

    @Test
    fun `the selection keeps queue order, not the order it was ticked in`() {
        // Ticked e then d; they still follow the current track as d, e.
        val moves =
            planMoveAfterCurrent(queue, currentIndex = 0, selectedIds = linkedSetOf("e", "d"))

        assertEquals(listOf("a", "d", "e", "b", "c"), apply(queue, moves))
    }

    @Test
    fun `the current track is never moved, even when selected`() {
        val moves = planMoveAfterCurrent(queue, currentIndex = 2, selectedIds = setOf("c", "e"))

        assertEquals(listOf("a", "b", "c", "e", "d"), apply(queue, moves))
        assertEquals(false, moves.any { it.queueItemId == "c" })
    }

    @Test
    fun `items already in place produce no moves`() {
        // d is already right after c.
        assertEquals(emptyList<QueueMove>(), planMoveAfterCurrent(queue, 2, setOf("d")))
    }

    @Test
    fun `selecting only the current track plans nothing`() {
        assertEquals(emptyList<QueueMove>(), planMoveAfterCurrent(queue, 2, setOf("c")))
    }

    @Test
    fun `no current track plans nothing`() {
        assertEquals(emptyList<QueueMove>(), planMoveAfterCurrent(queue, -1, setOf("a")))
    }

    @Test
    fun `a whole history block moves forward past the current track`() {
        val moves = planMoveAfterCurrent(queue, currentIndex = 3, selectedIds = setOf("a", "b"))

        assertEquals(listOf("c", "d", "a", "b", "e"), apply(queue, moves))
    }
}
