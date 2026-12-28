package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.preferencesOf
import com.jpishimwe.syncplayer.data.local.QueueEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** A cold start: the player is empty, and the queue and the place in it come back from disk. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplRestoreTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a queue reordered downwards comes back as it was, at the same place`() =
        runTest {
            val queue = FakeQueue(size = 5, current = 2)
            queue.position = 30_000L
            queueRepository(queue).reorderQueue("q2", 3)
            runCurrent()
            assertEquals("q3", queue.currentSlot)

            queue.die()
            coldStart(queue)

            assertEquals(listOf("q1", "q3", "q4", "q2", "q5"), queue.slots)
            assertEquals("q3", queue.currentSlot)
            assertEquals(30_000L, queue.position)
        }

    @Test
    fun `a song that is gone does not cost the place`() =
        runTest {
            val queue = saved(ids = "1,2,3,4", index = 3)
            queue.missingSongs = setOf(2L)

            coldStart(queue)

            assertEquals(listOf("q1", "q3", "q4"), queue.slots)
            assertEquals("q4", queue.currentSlot)
            assertEquals(30_000L, queue.position)
        }

    @Test
    fun `nor does it on the start after that, when the saved ids leave it out`() =
        runTest {
            val queue = saved(ids = "1,3,4", index = 2)
            queue.missingSongs = setOf(2L)

            coldStart(queue)

            assertEquals("q4", queue.currentSlot)
            assertEquals(30_000L, queue.position)
        }

    @Test
    fun `when the playing song is gone, the next one starts from its beginning`() =
        runTest {
            val queue = saved(ids = "1,2,3,4", index = 1)
            queue.missingSongs = setOf(2L)

            coldStart(queue)

            assertEquals("q3", queue.currentSlot)
            assertEquals(0L, queue.position)
        }

    @Test
    fun `slots that an older version saved on one position are put back in order`() =
        runTest {
            // q2 was dragged down to 3: the rows clash, but the saved ids kept the true order.
            val queue = saved(ids = "1,3,4,2", index = 2)
            queue.dao.replaceQueue(
                listOf(
                    QueueEntity("q1", 1L, 0),
                    QueueEntity("q3", 3L, 1),
                    QueueEntity("q2", 2L, 3),
                    QueueEntity("q4", 4L, 3),
                ),
            )

            coldStart(queue)

            assertEquals(listOf("q1", "q3", "q4", "q2"), queue.slots)
            assertEquals("q4", queue.currentSlot)
            assertEquals(listOf("q1" to 0, "q3" to 1, "q4" to 2, "q2" to 3), queue.savedRows())
        }

    @Test
    fun `a library with none of the songs does not wipe the saved queue`() =
        runTest {
            val queue = saved(ids = "1,2,3,4", index = 1)
            queue.missingSongs = setOf(1L, 2L, 3L, 4L)

            coldStart(queue)

            assertEquals(4, queue.dao.getQueue().size)
        }

    /** Four saved songs, 30 seconds into the one at [index]. */
    private fun saved(
        ids: String,
        index: Int,
    ) = FakeQueue(size = 4, current = 0).apply {
        die()
        preferences =
            preferencesOf(
                PlaybackStateKeys.QUEUE_IDS to ids,
                PlaybackStateKeys.QUEUE_INDEX to index,
                PlaybackStateKeys.POSITION to 30_000L,
            )
    }

    private suspend fun TestScope.coldStart(queue: FakeQueue) {
        val repository = queueRepository(queue)
        repository.onControllerConnected(queue.controller)
        runCurrent()
        repository.release()
    }
}
