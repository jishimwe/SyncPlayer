package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.stringPreferencesKey
import io.mockk.coVerify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * #239: removing a selection from the queue went one song at a time -- a table read, a table
 * rewrite, a controller command and a queue rebuild each -- so a long queue took minutes and kept
 * whatever was left when the app closed.
 *
 * Slot `qN` holds song N, see [FakeQueue].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplBatchRemovalTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a selection is read once, written once and removed one run at a time`() =
        runTest {
            val queue = FakeQueue(size = 6, current = 0)
            val repository = queueRepository(queue)

            repository.remove("q2", "q3", "q5")
            runCurrent()

            coVerify(exactly = 1) { queue.dao.getQueue() }
            assertEquals(1, queue.replacements.size)
            assertEquals(listOf("q1" to 0, "q4" to 1, "q6" to 2), queue.savedRows())
            assertEquals(listOf("q1", "q4", "q6"), queue.slots)
            assertEquals(listOf(listOf("q5"), listOf("q2", "q3")), queue.removals)
            assertEquals("1,4,6", queue.preferences[stringPreferencesKey("player_queue_ids")])
            val shown = repository.playbackState.value.queue
            assertEquals(listOf("q1", "q4", "q6"), shown.map { it.id })
        }

    @Test
    fun `the playing slot goes last, so playback moves once, to a slot that stays`() =
        runTest {
            val queue = FakeQueue(size = 6, current = 2)
            val repository = queueRepository(queue)

            repository.remove("q2", "q3", "q4", "q6")
            runCurrent()

            assertEquals(listOf("q3"), queue.removals.last())
            assertFalse(queue.removals.dropLast(1).any { "q3" in it })
            assertEquals("q5", queue.currentSlot)
            assertEquals(listOf("q1" to 0, "q5" to 1), queue.savedRows())
            assertEquals(1, repository.playbackState.value.currentQueueIndex)
        }

    @Test
    fun `selecting every slot empties the queue with one write`() =
        runTest {
            val queue = FakeQueue(size = 4, current = 1)
            val repository = queueRepository(queue)

            repository.remove("q1", "q2", "q3", "q4")
            runCurrent()

            assertEquals(1, queue.replacements.size)
            assertEquals(emptyList<Pair<String, Int>>(), queue.savedRows())
            assertEquals(emptyList<String>(), queue.slots)
            assertEquals(3, queue.removals.size)
        }

    @Test
    fun `ids that match no slot change nothing`() =
        runTest {
            val queue = FakeQueue(size = 3, current = 0)
            val repository = queueRepository(queue)

            repository.remove("gone")
            runCurrent()

            assertEquals(0, queue.replacements.size)
            assertEquals(0, queue.removals.size)
        }
}
