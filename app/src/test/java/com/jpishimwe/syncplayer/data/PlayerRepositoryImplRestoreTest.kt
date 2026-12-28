package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.preferencesOf
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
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

    @Test
    fun `the place is saved again after a restore, also in the first song`() =
        runTest {
            val queue = saved(ids = "1,2,3,4", index = 0)

            coldStart(queue)
            queue.die()
            coldStart(queue)

            assertEquals("q1", queue.currentSlot)
            assertEquals(30_000L, queue.position)
        }

    @Test
    fun `a missing song stays saved, and comes back to its old slot`() =
        runTest {
            val queue = saved(ids = "1,2,3,4", index = 3)
            queue.missingSongs = setOf(2L)
            coldStart(queue)
            assertEquals(listOf("q1", "q2", "q3", "q4"), queue.dao.getQueue().map { it.id })

            queue.die()
            queue.missingSongs = emptySet()
            coldStart(queue)

            assertEquals(listOf("q1", "q2", "q3", "q4"), queue.slots)
            assertEquals("q4", queue.currentSlot)
            assertEquals(30_000L, queue.position)
        }

    @Test
    fun `an edit made during the restore is added to the queue that comes back`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            val queue = saved(ids = "1,2,3,4", index = 1).apply { readGate = gate }
            val repository = queueRepository(queue)
            launch { repository.connectWith { queue.controller } }
            runCurrent()

            launch { repository.playNext(queueSong(8)) }
            runCurrent()
            launch { repository.addToQueue(queueSong(9)) }
            runCurrent()
            gate.complete(Unit)
            runCurrent()

            val expected = listOf(1L, 2L, 8L, 3L, 4L, 9L)
            assertEquals(expected.map { "q$it" }, queue.slots)
            assertEquals(expected, queue.dao.getQueue().map { it.songId })
            repository.release()
        }

    @Test
    fun `play next before the app is connected waits for the queue`() =
        runTest {
            val connected = CompletableDeferred<Unit>()
            val queue = saved(ids = "1,2,3,4", index = 1)
            val repository = queueRepository(queue)
            repository.release() // no controller yet
            launch {
                repository.connectWith {
                    connected.await()
                    queue.controller
                }
            }
            launch { repository.playNext(queueSong(8)) }
            runCurrent()

            connected.complete(Unit)
            runCurrent()

            assertEquals(listOf("q1", "q2", "q8", "q3", "q4"), queue.slots)
            repository.release()
        }

    @Test
    fun `a song tapped before the app is connected plays, with its own queue`() =
        runTest {
            val connected = CompletableDeferred<Unit>()
            val queue = saved(ids = "1,2,3,4", index = 1)
            val repository = queueRepository(queue)
            repository.release() // no controller yet
            launch {
                repository.connectWith {
                    connected.await()
                    queue.controller
                }
            }
            launch { repository.playSongs(listOf(queueSong(9), queueSong(3), queueSong(2)), 1) }
            runCurrent()

            connected.complete(Unit)
            runCurrent()

            assertEquals(listOf("q9", "q3", "q2"), queue.slots)
            assertEquals("q3", queue.currentSlot)
            assertEquals(listOf(9L, 3L, 2L), queue.dao.getQueue().map { it.songId })
            verify { queue.controller.play() }
            repository.release()
        }

    @Test
    fun `an edit goes ahead when connecting failed`() =
        runTest {
            val repository = queueRepository(FakeQueue(size = 4, current = 0))
            runCatching { repository.connectWith { error("no service") } }

            repository.addToQueue(queueSong(9))
        }

    @Test
    fun `repeat and shuffle come back even when the place is not known`() =
        runTest {
            val queue = saved(ids = "77,88", index = 1)
            queue.preferences =
                queue.preferences.toMutablePreferences().apply {
                    set(PlaybackStateKeys.REPEAT_MODE, RepeatMode.ALL.ordinal)
                    set(PlaybackStateKeys.SHUFFLE, true)
                }

            coldStart(queue)

            assertEquals("q1", queue.currentSlot)
            assertEquals(Player.REPEAT_MODE_ALL, queue.repeat)
            assertEquals(true, queue.shuffled)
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
        repository.connectWith { queue.controller }
        runCurrent()
        repository.release()
    }
}
