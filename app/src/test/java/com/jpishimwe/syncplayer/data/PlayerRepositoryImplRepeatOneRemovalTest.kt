package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.intPreferencesKey
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * #274: with Repeat One on, removing the playing song ended playback at the top of the queue
 * instead of moving to the song that follows it.
 *
 * Slot `qN` holds song N, see [FakeQueue].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplRepeatOneRemovalTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun repeatOneQueue(
        size: Int,
        current: Int,
        shuffleOrder: List<Int>? = null,
    ) = FakeQueue(size, current, Player.REPEAT_MODE_ONE, shuffleOrder)

    @Test
    fun `removing the playing slot moves to the one that follows it`() =
        runTest {
            val queue = repeatOneQueue(size = 4, current = 1)
            val repository = queueRepository(queue)

            repository.remove("q2")
            runCurrent()

            assertEquals("q3", queue.currentSlot)
            assertFalse(queue.ended)
            assertEquals(listOf("q1", "q3", "q4"), queue.slots)
            assertEquals(1, repository.playbackState.value.currentQueueIndex)
        }

    @Test
    fun `with shuffle on, the shuffled order says what follows`() =
        runTest {
            val queue = repeatOneQueue(size = 4, current = 1, shuffleOrder = listOf(2, 1, 0, 3))
            val repository = queueRepository(queue)

            repository.remove("q2")
            runCurrent()

            assertEquals("q1", queue.currentSlot)
            assertFalse(queue.ended)
        }

    @Test
    fun `the rest of a selection goes first, and playback moves once, past all of it`() =
        runTest {
            val queue = repeatOneQueue(size = 6, current = 2)
            val repository = queueRepository(queue)

            repository.remove("q1", "q3", "q4", "q6")
            runCurrent()

            assertEquals(listOf("q6", "q4", "q1", "q3"), queue.removals.flatten())
            assertEquals(listOf("q5"), queue.seeks)
            assertEquals("q5", queue.currentSlot)
            assertEquals(listOf("q2" to 0, "q5" to 1), queue.savedRows())
        }

    @Test
    fun `a shuffled selection follows the order from before the removals`() =
        runTest {
            val order = listOf(4, 2, 5, 0, 3, 1)
            val queue = repeatOneQueue(size = 6, current = 2, shuffleOrder = order)
            val repository = queueRepository(queue)

            // In play order: q5, [q3], q6, q1, q4, q2.
            repository.remove("q3", "q6", "q2")
            runCurrent()

            assertEquals(listOf("q1"), queue.seeks)
            assertEquals("q1", queue.currentSlot)
            assertFalse(queue.ended)
        }

    @Test
    fun `nothing follows the last slot, so it ends as with repeat off`() =
        runTest {
            val queue = repeatOneQueue(size = 3, current = 2)
            val repeatOff = FakeQueue(size = 3, current = 2)

            for (each in listOf(queue, repeatOff)) {
                queueRepository(each).remove("q3")
                runCurrent()

                assertEquals(emptyList<String>(), each.seeks)
                assertTrue(each.ended)
                assertEquals("q1", each.currentSlot)
            }
        }

    @Test
    fun `once playback has ended, removing the current slot does not start the next one`() =
        runTest {
            val queue = repeatOneQueue(size = 4, current = 3)
            val repository = queueRepository(queue)
            repository.remove("q4")
            runCurrent()
            assertTrue(queue.ended)

            repository.remove("q1")
            runCurrent()

            assertEquals(emptyList<String>(), queue.seeks)
            assertTrue(queue.ended)
            assertEquals(listOf("q2", "q3"), queue.slots)
        }

    @Test
    fun `removing the only slot empties the queue`() =
        runTest {
            val queue = repeatOneQueue(size = 1, current = 0)
            val repository = queueRepository(queue)

            repository.remove("q1")
            runCurrent()

            assertEquals(emptyList<String>(), queue.slots)
            assertEquals(emptyList<String>(), queue.seeks)
            assertEquals(emptyList<Pair<String, Int>>(), queue.savedRows())
        }

    @Test
    fun `playback is neither started nor stopped, and Repeat One is kept and saved`() =
        runTest {
            val queue = repeatOneQueue(size = 3, current = 0)
            val repository = queueRepository(queue)

            repository.remove("q1")
            runCurrent()

            verify(exactly = 0) {
                queue.controller.play()
                queue.controller.pause()
                queue.controller.prepare()
                queue.controller.playWhenReady = any()
                queue.controller.repeatMode = any()
            }
            val savedMode = queue.preferences[intPreferencesKey("player_repeat_mode")]
            assertEquals(RepeatMode.ONE.ordinal, savedMode)
            assertEquals(0, queue.preferences[intPreferencesKey("player_queue_index")])
            assertEquals("q2", queue.currentSlot)
        }

    @Test
    fun `a slot that is not playing goes without moving playback`() =
        runTest {
            val queue = repeatOneQueue(size = 3, current = 0)
            val repository = queueRepository(queue)

            repository.remove("q2")
            runCurrent()

            assertEquals(emptyList<String>(), queue.seeks)
            assertEquals("q1", queue.currentSlot)
        }

    @Test
    fun `the other repeat modes keep their plain removal`() =
        runTest {
            for (mode in listOf(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ALL)) {
                val queue = FakeQueue(size = 3, current = 1, repeatMode = mode)

                queueRepository(queue).remove("q2")
                runCurrent()

                assertEquals(emptyList<String>(), queue.seeks)
                assertEquals("q3", queue.currentSlot)
            }
        }
}
