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
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import io.mockk.coEvery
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
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * #128 / A10: onMediaItemTransition used to unconditionally rejoin every media id in the queue
 * (persistCurrentState) and rebuild the whole QueueItem list (syncQueueState) on every track
 * change, even though an ordinary transition (auto-advance, skip, seek, repeat) never touches the
 * queue's contents. Only a PLAYLIST_CHANGED transition -- the queue genuinely changed -- needs
 * either of those.
 *
 * Drives the private `playerListener` field directly, the same way
 * PlayerRepositoryImplPositionPersistTest reaches otherwise-unreachable internals.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplTransitionTest {
    private val queueIdsKey = stringPreferencesKey("player_queue_ids")

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildRepository(
        songRepository: SongRepository,
        capture: (Preferences) -> Unit,
    ): PlayerRepositoryImpl {
        val context = mockk<Context>(relaxed = true)
        val queueDao = mockk<QueueDao>(relaxed = true)
        val dataStore = mockk<DataStore<Preferences>>()
        coEvery { dataStore.updateData(any()) } coAnswers {
            val transform = firstArg<suspend (Preferences) -> Preferences>()
            val result = transform(emptyPreferences())
            capture(result)
            result
        }
        return PlayerRepositoryImpl(context, queueDao, songRepository, dataStore)
    }

    private fun mockController(itemCount: Int): MediaController {
        val controller = mockk<MediaController>(relaxed = true)
        // Relaxed would invent a PlaybackException; a healthy controller has none.
        every { controller.playerError } returns null
        every { controller.mediaItemCount } returns itemCount
        every { controller.currentMediaItemIndex } returns 0
        every { controller.currentPosition } returns 0L
        every { controller.repeatMode } returns Player.REPEAT_MODE_OFF
        every { controller.shuffleModeEnabled } returns false
        every { controller.nextMediaItemIndex } returns 1
        every { controller.previousMediaItemIndex } returns -1
        every { controller.getMediaItemAt(any()) } answers {
            testMediaItem(firstArg<Int>().toLong())
        }
        return controller
    }

    private fun testMediaItem(id: Long): MediaItem {
        val metadata = MediaMetadata.Builder().setTitle("Song $id").build()
        val builder = MediaItem.Builder()
        builder.setMediaId(id.toString())
        builder.setMediaMetadata(metadata)
        return builder.build()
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

    private fun queueSize(repository: PlayerRepositoryImpl): Int =
        repository.playbackState.value.queue.size

    @Test
    fun `a queue that played to its end stays ended when playing stops, a pause is a pause`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = buildRepository(mockk(relaxed = true)) {}
            val controller = mockController(itemCount = 1)
            installController(repository, controller)
            val listener = playerListener(repository)

            every { controller.playbackState } returns Player.STATE_READY
            listener.onIsPlayingChanged(false)
            assertEquals(PlaybackState.PAUSED, repository.playbackState.value.playbackState)

            every { controller.playbackState } returns Player.STATE_ENDED
            listener.onPlaybackStateChanged(Player.STATE_ENDED)
            listener.onIsPlayingChanged(false)
            assertEquals(PlaybackState.ENDED, repository.playbackState.value.playbackState)
        }

    @Test
    fun `an ordinary track change does not rewrite the persisted queue ids`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            every { songRepository.getSongById(any()) } returns flowOf(null)
            var captured: Preferences? = null
            val repository = buildRepository(songRepository) { captured = it }
            installController(repository, mockController(itemCount = 3))

            playerListener(repository).onMediaItemTransition(
                testMediaItem(1L),
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            )
            runCurrent()

            assertNull(captured?.get(queueIdsKey))
        }

    @Test
    fun `a playlist-changed transition still persists the queue ids`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            every { songRepository.getSongById(any()) } returns flowOf(null)
            var captured: Preferences? = null
            val repository = buildRepository(songRepository) { captured = it }
            installController(repository, mockController(itemCount = 3))

            playerListener(repository).onMediaItemTransition(
                testMediaItem(1L),
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
            )
            runCurrent()

            assertEquals("0,1,2", captured?.get(queueIdsKey))
        }

    @Test
    fun `an ordinary track change does not rebuild the whole queue list`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            every { songRepository.getSongById(any()) } returns flowOf(null)
            val repository = buildRepository(songRepository) {}
            installController(repository, mockController(itemCount = 3))

            playerListener(repository).onMediaItemTransition(
                testMediaItem(1L),
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            )
            runCurrent()

            // syncQueueState() was never called, so `queue` stays at its initial empty value --
            // only the neighbour indices (already asserted via the AUTO-reason behaviour above)
            // get refreshed on this path.
            assertEquals(0, queueSize(repository))
        }

    @Test
    fun `a playlist-changed transition rebuilds the whole queue list`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            every { songRepository.getSongById(any()) } returns flowOf(null)
            val repository = buildRepository(songRepository) {}
            installController(repository, mockController(itemCount = 3))

            playerListener(repository).onMediaItemTransition(
                testMediaItem(1L),
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
            )
            runCurrent()

            assertEquals(3, queueSize(repository))
        }
}
