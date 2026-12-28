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
    fun `a reorder numbers the slots again when saved positions clash`() =
        runTest {
            val queue = FakeQueue(size = 4, current = 0)
            // What an older version left behind: q2 and q3 both on 2, nothing on 1.
            queue.dao.replaceQueue(
                listOf(
                    QueueEntity("q1", 1L, 0),
                    QueueEntity("q2", 2L, 2),
                    QueueEntity("q3", 3L, 2),
                    QueueEntity("q4", 4L, 3),
                ),
            )
            val repository = queueRepository(queue)

            repository.reorderQueue("q4", 0)
            runCurrent()

            assertEquals(listOf("q4" to 0, "q1" to 1, "q2" to 2, "q3" to 3), queue.savedRows())
        }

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
