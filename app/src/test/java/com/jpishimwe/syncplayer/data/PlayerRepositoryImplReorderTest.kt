package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.QueueEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A reorder must save the order the player has. Moving a slot down used to save two slots on one
 * position, so the next cold start found that the saved queue and the saved ids disagreed, and
 * dropped the playing track, position, shuffle and repeat.
 *
 * Slot `qN` holds song N, see [FakeQueue].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplReorderTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `moving a slot down saves the order the player has`() =
        assertSavedOrder("q2", to = 3, expected = listOf("q1", "q3", "q4", "q2", "q5"))

    @Test
    fun `moving a slot down by one swaps it with its neighbour`() =
        assertSavedOrder("q2", to = 2, expected = listOf("q1", "q3", "q2", "q4", "q5"))

    @Test
    fun `moving a slot from first to last saves the order the player has`() =
        assertSavedOrder("q1", to = 4, expected = listOf("q2", "q3", "q4", "q5", "q1"))

    @Test
    fun `moving a slot up saves the order the player has`() =
        assertSavedOrder("q4", to = 1, expected = listOf("q1", "q4", "q2", "q3", "q5"))

    @Test
    fun `a reorder leaves out a saved song that the player does not have`() =
        runTest {
            val queue = FakeQueue(size = 3, current = 0)
            queue.saveRows("q1" to 0, "q9" to 1, "q2" to 2, "q3" to 3)
            val repository = queueRepository(queue)

            repository.reorderQueue("q1", 1)
            runCurrent()

            assertEquals(listOf("q2" to 0, "q1" to 1, "q3" to 2), queue.savedRows())
        }

    // The next four start from what an older version left behind: two slots on one position.

    @Test
    fun `a reorder numbers clashing slots again`() =
        runTest {
            val queue = clashingQueue()
            queueRepository(queue).reorderQueue("q4", 0)
            runCurrent()

            assertEquals(listOf("q4" to 0, "q1" to 1, "q2" to 2, "q3" to 3), queue.savedRows())
        }

    @Test
    fun `play next saves the player's order over clashing slots`() =
        runTest {
            val queue = clashingQueue()
            queueRepository(queue).playNext(queueSong(9))
            runCurrent()

            assertEquals(listOf(1L to 0, 2L to 1, 9L to 2, 3L to 3, 4L to 4), queue.savedSongs())
        }

    @Test
    fun `undoing a removal saves the player's order over clashing slots`() =
        runTest {
            val queue = clashingQueue()
            queueRepository(queue).insertIntoQueue(queueSong(9), 2)
            runCurrent()

            assertEquals(listOf(1L to 0, 2L to 1, 9L to 2, 3L to 3, 4L to 4), queue.savedSongs())
        }

    @Test
    fun `clearing the queue keeps the playing song despite clashing slots`() =
        runTest {
            val queue = clashingQueue()
            queueRepository(queue).clearQueue()
            runCurrent()

            assertEquals(
                listOf("q1" to 0, "q2" to 1),
                queue.dao.getQueue().map {
                    it.id to
                        it.position
                },
            )
        }

    private suspend fun clashingQueue() =
        FakeQueue(size = 4, current = 1)
            .also { it.saveRows("q1" to 0, "q2" to 2, "q3" to 2, "q4" to 3) }

    private suspend fun FakeQueue.saveRows(vararg rows: Pair<String, Int>) =
        dao.replaceQueue(
            rows.map { (id, position) -> QueueEntity(id, id.drop(1).toLong(), position) },
        )

    private fun assertSavedOrder(
        slot: String,
        to: Int,
        expected: List<String>,
    ) = runTest {
        val queue = FakeQueue(size = 5, current = 0)
        val repository = queueRepository(queue)

        repository.reorderQueue(slot, to)
        runCurrent()

        assertEquals(expected, queue.slots)
        assertEquals(expected.mapIndexed { i, id -> id to i }, queue.savedRows())
    }
}
