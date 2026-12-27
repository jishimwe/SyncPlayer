package com.jpishimwe.syncplayer.data

import android.content.Context
import android.os.Bundle
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * #239: removing a selection from the queue went one song at a time -- a table read, a table
 * rewrite, a controller command and a queue rebuild each -- so a long queue took minutes and kept
 * whatever was left when the app closed.
 *
 * Slot `qN` holds song N.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplBatchRemovalTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A queue of [size] slots, and a controller that behaves like a list with a current item. */
    private class Queue(
        size: Int,
        var current: Int,
    ) {
        private val items = (1..size).map { mediaItem(it) }.toMutableList()

        /** The slots each controller call took out, in call order. */
        val removals = mutableListOf<List<String>>()

        val replacements = mutableListOf<List<QueueEntity>>()
        var preferences: Preferences = emptyPreferences()

        val dao =
            mockk<QueueDao>(relaxed = true).also { dao ->
                var rows = (1..size).map { QueueEntity("q$it", it.toLong(), it - 1) }
                coEvery { dao.getQueue() } answers { rows.map { it.copy() } }
                coEvery { dao.replaceQueue(any()) } answers {
                    rows = firstArg<List<QueueEntity>>().sortedBy { it.position }
                    replacements.add(rows)
                }
            }

        val controller =
            mockk<MediaController>(relaxed = true).also { controller ->
                every { controller.mediaItemCount } answers { items.size }
                every { controller.getMediaItemAt(any()) } answers { items[firstArg<Int>()] }
                every { controller.currentMediaItemIndex } answers { current }
                every { controller.removeMediaItem(any()) } answers {
                    remove(firstArg<Int>(), firstArg<Int>() + 1)
                }
                every { controller.removeMediaItems(any(), any()) } answers {
                    remove(firstArg<Int>(), secondArg<Int>())
                }
            }

        val slots get() = items.map { "q${it.mediaId}" }
        val currentSlot get() = slots.getOrNull(current)

        fun savedRows() = replacements.last().map { it.id to it.position }

        private fun remove(
            from: Int,
            to: Int,
        ) {
            val range = items.subList(from, to)
            removals.add(range.map { "q${it.mediaId}" })
            range.clear()
            current =
                when {
                    current >= to -> current - (to - from)
                    // The playing slot went: what followed it plays.
                    current >= from -> from.coerceAtMost((items.size - 1).coerceAtLeast(0))
                    else -> current
                }
        }

        private fun mediaItem(number: Int): MediaItem {
            val extras = mockk<Bundle>(relaxed = true)
            every { extras.getString(any()) } returns "q$number"
            val metadata =
                MediaMetadata
                    .Builder()
                    .setTitle("Song $number")
                    .setExtras(extras)
                    .build()
            return MediaItem
                .Builder()
                .setMediaId(number.toString())
                .setMediaMetadata(metadata)
                .build()
        }
    }

    private fun TestScope.repository(queue: Queue): PlayerRepositoryImpl {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val songRepository = mockk<SongRepository>(relaxed = true)
        every { songRepository.getSongById(any()) } returns flowOf(null)
        val dataStore = mockk<DataStore<Preferences>>()
        coEvery { dataStore.updateData(any()) } coAnswers {
            val transform = firstArg<suspend (Preferences) -> Preferences>()
            queue.preferences = transform(queue.preferences)
            queue.preferences
        }
        val repository =
            PlayerRepositoryImpl(
                mockk<Context>(relaxed = true),
                queue.dao,
                songRepository,
                dataStore,
            )
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(repository, queue.controller)
        return repository
    }

    private suspend fun PlayerRepositoryImpl.remove(vararg slots: String) =
        removeFromQueue(slots.toSet())

    @Test
    fun `a selection is read once, written once and removed one run at a time`() =
        runTest {
            val queue = Queue(size = 6, current = 0)
            val repository = repository(queue)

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
            val queue = Queue(size = 6, current = 2)
            val repository = repository(queue)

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
            val queue = Queue(size = 4, current = 1)
            val repository = repository(queue)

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
            val queue = Queue(size = 3, current = 0)
            val repository = repository(queue)

            repository.remove("gone")
            runCurrent()

            assertEquals(0, queue.replacements.size)
            assertEquals(0, queue.removals.size)
        }
}
