package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.preferencesOf
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** #165: a service that already holds a queue is adopted, never restored over. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplAdoptSessionTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val queueDao = mockk<QueueDao>(relaxed = true)

    private fun repository(saved: Preferences = emptyPreferences()): PlayerRepositoryImpl {
        val dataStore = mockk<DataStore<Preferences>>(relaxed = true)
        every { dataStore.data } returns flowOf(saved)
        val songRepository = mockk<SongRepository>(relaxed = true)
        every { songRepository.getSongById(any()) } returns flowOf(null)
        every { songRepository.getSongsByIds(any()) } answers {
            flowOf(firstArg<List<Long>>().map { queueSong(it) })
        }
        return PlayerRepositoryImpl(mockk(relaxed = true), queueDao, songRepository, dataStore)
    }

    private fun item(id: Int): MediaItem =
        MediaItem
            .Builder()
            .setMediaId(id.toString())
            .setMediaMetadata(MediaMetadata.Builder().setTitle("Song $id").build())
            .build()

    private fun controller(
        itemCount: Int,
        index: Int = 0,
        playing: Boolean = false,
        position: Long = 0L,
    ): MediaController {
        val controller = mockk<MediaController>(relaxed = true)
        every { controller.mediaItemCount } returns itemCount
        every { controller.currentMediaItemIndex } returns index
        every { controller.currentMediaItem } returns if (itemCount > 0) item(index) else null
        every { controller.getMediaItemAt(any()) } answers { item(firstArg()) }
        every { controller.isPlaying } returns playing
        every { controller.playbackState } returns Player.STATE_READY
        every { controller.playerError } returns null
        every { controller.currentPosition } returns position
        every { controller.duration } returns 200_000L
        every { controller.repeatMode } returns Player.REPEAT_MODE_OFF
        every { controller.shuffleModeEnabled } returns false
        every { controller.currentTimeline } returns Timeline.EMPTY
        every { controller.nextMediaItemIndex } returns index + 1
        every { controller.previousMediaItemIndex } returns index - 1
        return controller
    }

    private fun verifyUntouched(controller: MediaController) {
        verify(exactly = 0) { controller.seekTo(any<Int>(), any()) }
        verify(exactly = 0) { controller.clearMediaItems() }
        verify(exactly = 0) { controller.addMediaItems(any()) }
        verify(exactly = 0) { controller.setMediaItems(any(), any(), any()) }
    }

    @Test
    fun `a playing session is adopted without seeking`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = repository()
            val controller =
                controller(itemCount = 3, index = 1, playing = true, position = 57_000L)

            repository.connectWith { controller }
            val state = repository.playbackState.value
            repository.release()

            assertEquals(1L, state.currentSong?.id)
            assertEquals(3, state.queue.size)
            assertEquals(1, state.currentQueueIndex)
            assertEquals(2, state.nextQueueIndex)
            assertEquals(PlaybackState.PLAYING, state.playbackState)
            assertEquals(57_000L, state.currentPosition)
            assertEquals(200_000L, state.duration)
            assertTrue(state.isSessionReady)
            verifyUntouched(controller)
        }

    @Test
    fun `a paused session is adopted with its modes and position`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = repository()
            val controller = controller(itemCount = 2, position = 30_000L)
            every { controller.shuffleModeEnabled } returns true
            every { controller.repeatMode } returns Player.REPEAT_MODE_ALL

            repository.connectWith { controller }
            val state = repository.playbackState.value
            repository.release()

            assertEquals(PlaybackState.PAUSED, state.playbackState)
            assertEquals(30_000L, state.currentPosition)
            assertTrue(state.isShuffleEnabled)
            assertEquals(RepeatMode.ALL, state.repeatMode)
            verifyUntouched(controller)
        }

    @Test
    fun `a reused repository drops the previous session's song`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = repository()
            repository.connectWith { controller(itemCount = 3, index = 0) }
            repository.release()
            assertFalse(repository.playbackState.value.isSessionReady)

            repository.connectWith { controller(itemCount = 3, index = 2) }
            val state = repository.playbackState.value
            repository.release()

            assertEquals(2L, state.currentSong?.id)
        }

    @Test
    fun `an empty service is restored from disk and publishes the restored position`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val saved =
                preferencesOf(
                    PlaybackStateKeys.QUEUE_INDEX to 0,
                    PlaybackStateKeys.QUEUE_IDS to "7",
                    PlaybackStateKeys.POSITION to 30_000L,
                )
            coEvery { queueDao.getQueue() } returns listOf(QueueEntity("a", 7L, 0))
            val repository = repository(saved)
            val controller = controller(itemCount = 0, position = 30_000L)
            // Empty when connected, one item once the restore has added it.
            every { controller.mediaItemCount } returnsMany listOf(0, 0, 1)

            repository.connectWith { controller }
            val state = repository.playbackState.value
            repository.release()

            verify { controller.setMediaItems(any(), 0, 30_000L) }
            assertEquals(30_000L, state.currentPosition)
            assertTrue(state.isSessionReady)
        }
}
