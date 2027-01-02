package com.jpishimwe.syncplayer.data

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * #321: two changes to the queue, where the second comes while the first is still being saved. The
 * saved rows must end up as the queue the player has, whichever came first.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class QueueSaveOrderTest {
    private val queue = FakeQueue(size = 2, current = 0)
    private val disk = CompletableDeferred<Unit>()

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a song added while a new queue is being saved is saved with it`() =
        overlap(expected = listOf(3L, 4L, 9L)) { repository ->
            queue.preferencesGate = disk
            launch { repository.playSongs(songs(3, 4), playlistId = 8L) }
            runCurrent()
            launch { repository.addToQueue(queueSong(9)) }
        }

    @Test
    fun `so are several songs, in their order`() =
        overlap(expected = listOf(3L, 4L, 9L, 10L)) { repository ->
            queue.preferencesGate = disk
            launch { repository.playSongs(songs(3, 4), playlistId = 8L) }
            runCurrent()
            launch { repository.addSongsToQueue(songs(9, 10)) }
        }

    @Test
    fun `a song still being saved when a new queue replaces it is not saved on that queue`() =
        overlap(expected = listOf(3L, 4L)) { repository ->
            queue.readGate = disk
            launch { repository.addToQueue(queueSong(9)) }
            runCurrent()
            launch { repository.playSongs(songs(3, 4), playlistId = 8L) }
        }

    @Test
    fun `closing the app while the queue is being saved keeps its songs and its playlist`() =
        overlap(expected = listOf(3L, 4L)) { repository ->
            queue.preferencesGate = disk
            val save = launch { repository.playSongs(songs(3, 4), playlistId = 8L) }
            runCurrent()
            save.cancel()
        }

    /** Runs [changes] on a queue started from playlist 7, then lets the disk catch up. */
    private fun overlap(
        expected: List<Long>,
        changes: TestScope.(PlayerRepositoryImpl) -> Unit,
    ) = runTest {
        val repository = queueRepository(queue)
        queue.savedQueue.replace(queue.dao.getQueue(), playlistId = 7L)

        changes(repository)
        runCurrent()
        disk.complete(Unit)
        runCurrent()

        val rows = queue.dao.getQueue()
        assertEquals(expected, rows.map { it.songId })
        assertEquals(expected.indices.toList(), rows.map { it.position })
        assertEquals(expected.map { "q$it" }, queue.slots)
        assertEquals(8L, repository.playingPlaylistId.first())
        repository.release()
    }

    private fun songs(vararg ids: Long) = ids.map(::queueSong)
}
