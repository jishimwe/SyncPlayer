package com.jpishimwe.syncplayer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.Song
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A10 review fix: PREF_QUEUE_IDS was only ever (re)written from onMediaItemTransition. Before
 * #128 / A10, that write ran on *every* transition, so a queue mutation that doesn't change the
 * currently-playing item (addSongsToQueue, playNext, insertIntoQueue, a non-current
 * removeFromQueue, reorderQueue, clearQueue) was persisted lazily -- healed by the next
 * transition, of any reason, typically an AUTO auto-advance. Gating that write on
 * `includeQueueIds` (queueChanged) removed that self-heal: an AUTO transition after such a
 * mutation now leaves PREF_QUEUE_IDS at its pre-mutation value, so a process kill right after
 * would restore the queue without the mutation.
 *
 * The fix makes each queue-mutating method persist the queue ids itself instead of relying on
 * the next transition. This test mutates the queue, then fires an ordinary (AUTO-reason)
 * transition -- exactly the sequence the review reported -- and asserts PREF_QUEUE_IDS reflects
 * the mutation, not the pre-mutation state. It fails without the persistCurrentState() calls added
 * to the queue-mutating methods and passes with them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplQueuePersistenceTest {
    private val queueIdsKey = stringPreferencesKey("player_queue_ids")

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /**
     * Unlike a single-shot fake that always transforms from emptyPreferences(), this carries the
     * written Preferences forward from one dataStore.edit call to the next -- the same chaining a
     * real DataStore gives every `edit {}` call -- since this test spans more than one write.
     */
    private fun statefulDataStore(
        seed: Preferences,
    ): Pair<DataStore<Preferences>, () -> Preferences> {
        var current = seed
        val dataStore = mockk<DataStore<Preferences>>()
        coEvery { dataStore.updateData(any()) } coAnswers {
            val transform = firstArg<suspend (Preferences) -> Preferences>()
            current = transform(current)
            current
        }
        return dataStore to { current }
    }

    private fun seedWithQueueIds(value: String): Preferences {
        val prefs = emptyPreferences().toMutablePreferences()
        prefs[queueIdsKey] = value
        return prefs
    }

    private fun testMediaItem(id: Long): MediaItem {
        val metadata = MediaMetadata.Builder().setTitle("Song $id").build()
        val builder = MediaItem.Builder()
        builder.setMediaId(id.toString())
        builder.setMediaMetadata(metadata)
        return builder.build()
    }

    private fun testSong(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 200_000,
            trackNumber = id.toInt(),
            year = 2024,
            dateAdded = 1000L,
            contentUri = null,
            albumArtUri = null,
        )

    /** A MediaController fake whose item list actually grows on addMediaItems(), so a
     *  post-mutation persistCurrentState()/onMediaItemTransition() call sees the new items. */
    private fun mockController(initialIds: List<Long>): MediaController {
        val items = initialIds.map { testMediaItem(it) }.toMutableList()
        val controller = mockk<MediaController>(relaxed = true)
        every { controller.mediaItemCount } answers { items.size }
        every { controller.getMediaItemAt(any()) } answers { items[firstArg<Int>()] }
        every { controller.addMediaItems(any()) } answers {
            @Suppress("UNCHECKED_CAST")
            items.addAll(firstArg<List<MediaItem>>())
        }
        every { controller.addMediaItem(any(), any()) } answers {
            items.add(firstArg(), secondArg())
        }
        every { controller.currentMediaItemIndex } returns 0
        every { controller.currentPosition } returns 0L
        every { controller.repeatMode } returns Player.REPEAT_MODE_OFF
        every { controller.shuffleModeEnabled } returns false
        every { controller.nextMediaItemIndex } returns 1
        every { controller.previousMediaItemIndex } returns -1
        return controller
    }

    private fun installController(
        repository: PlayerRepositoryImpl,
        controller: MediaController,
    ) {
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(repository, controller)
    }

    private fun playerListener(repository: PlayerRepositoryImpl): Player.Listener {
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(repository) as Player.Listener
    }

    @Test
    fun `addSongsToQueue survives a later AUTO transition instead of being healed away`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            every { songRepository.getSongById(any()) } returns flowOf(null)
            val queueDao = mockk<QueueDao>(relaxed = true)
            // Pre-addition queue: 3 rows, matching the controller's 3 pre-addition items.
            coEvery { queueDao.getQueue() } returns
                listOf(
                    QueueEntity("q1", 1L, 0),
                    QueueEntity("q2", 2L, 1),
                    QueueEntity("q3", 3L, 2),
                )
            val (dataStore, current) = statefulDataStore(seedWithQueueIds("1,2,3"))
            val repository =
                PlayerRepositoryImpl(
                    mockk<Context>(relaxed = true),
                    queueDao,
                    songRepository,
                    dataStore,
                )
            installController(repository, mockController(initialIds = listOf(1L, 2L, 3L)))

            // Mutate the queue without touching the currently-playing item.
            repository.addSongsToQueue(listOf(testSong(4L), testSong(5L)))
            runCurrent()

            // Then an ordinary track change -- the exact sequence the review reported.
            playerListener(repository).onMediaItemTransition(
                testMediaItem(1L),
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            )
            runCurrent()

            assertEquals("1,2,3,4,5", current()[queueIdsKey])
        }

    /**
     * #228: runs [mutate] on a three-song queue and returns the (songId, position) pairs it
     * persisted, checking they went through one replaceQueue() and no second write.
     */
    private fun persistedRowsAfter(
        mutate: suspend (PlayerRepositoryImpl) -> Unit,
    ): List<Pair<Long, Int>> {
        val replacements = mutableListOf<List<QueueEntity>>()
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            every { songRepository.getSongById(any()) } returns flowOf(null)
            val queueDao = mockk<QueueDao>(relaxed = true)
            coEvery { queueDao.getQueue() } returns
                listOf(
                    QueueEntity("q1", 1L, 0),
                    QueueEntity("q2", 2L, 1),
                    QueueEntity("q3", 3L, 2),
                )
            coEvery { queueDao.replaceQueue(capture(replacements)) } returns Unit
            val (dataStore, _) = statefulDataStore(seedWithQueueIds("1,2,3"))
            val repository =
                PlayerRepositoryImpl(
                    mockk<Context>(relaxed = true),
                    queueDao,
                    songRepository,
                    dataStore,
                )
            val controller = mockController(initialIds = listOf(1L, 2L, 3L))
            every { controller.currentMediaItem } returns testMediaItem(1L)
            installController(repository, controller)

            mutate(repository)
            runCurrent()

            coVerify(exactly = 0) {
                queueDao.clearQueue()
                queueDao.insertList(any())
                queueDao.addToQueue(any())
            }
        }
        return replacements.single().sortedBy { it.position }.map { it.songId to it.position }
    }

    @Test
    fun `playNext persists the shifted rows and the new one in a single replacement`() {
        val rows = persistedRowsAfter { it.playNext(testSong(9L)) }

        assertEquals(listOf(1L to 0, 9L to 1, 2L to 2, 3L to 3), rows)
    }

    @Test
    fun `insertIntoQueue persists the shifted rows and the new one in a single replacement`() {
        val rows = persistedRowsAfter { it.insertIntoQueue(testSong(9L), 2) }

        assertEquals(listOf(1L to 0, 2L to 1, 9L to 2, 3L to 3), rows)
    }
}
