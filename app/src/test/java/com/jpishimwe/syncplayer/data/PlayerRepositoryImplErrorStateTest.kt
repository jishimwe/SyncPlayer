package com.jpishimwe.syncplayer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.queueItemId
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.allowsSkip
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkAll
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * A failed track has to stay [PlaybackState.ERROR] so the skips stay enabled.
 *
 * `MediaController` delivers one player update as a batch of callbacks, and `onPlayerError` comes
 * *before* the `onPlaybackStateChanged(STATE_IDLE)` (and `onIsPlayingChanged(false)`) that the same
 * failure causes. Either of those used to overwrite ERROR, and IDLE greys out Skip.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplErrorStateTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
        unmockkAll()
    }

    private val error =
        PlaybackException(
            "Source error",
            null,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
        )

    private fun buildRepository(
        controller: MediaController,
        queueDao: QueueDao = mockk(relaxed = true),
    ): PlayerRepositoryImpl {
        val dataStore = mockk<DataStore<Preferences>>()
        coEvery { dataStore.updateData(any()) } returns emptyPreferences()
        val repository =
            PlayerRepositoryImpl(
                mockk<Context>(relaxed = true),
                queueDao,
                mockk<SongRepository>(relaxed = true),
                dataStore,
            )
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(repository, controller)
        return repository
    }

    private fun playerListener(repository: PlayerRepositoryImpl): Player.Listener {
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("playerListener")
        field.isAccessible = true
        return field.get(repository) as Player.Listener
    }

    private fun failedController(): MediaController {
        val controller = mockk<MediaController>(relaxed = true)
        every { controller.playerError } returns error
        return controller
    }

    @Test
    fun `the idle state that follows an error does not overwrite it`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = buildRepository(failedController())
            val listener = playerListener(repository)

            listener.onPlayerError(error)
            listener.onPlaybackStateChanged(Player.STATE_IDLE)

            assertEquals(PlaybackState.ERROR, repository.playbackState.value.playbackState)
            assertTrue(
                repository.playbackState.value.playbackState
                    .allowsSkip,
            )
        }

    @Test
    fun `playback stopping because of an error does not read as a pause`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val repository = buildRepository(failedController())
            val listener = playerListener(repository)

            listener.onPlayerError(error)
            listener.onPlaybackStateChanged(Player.STATE_IDLE)
            listener.onIsPlayingChanged(false)

            assertEquals(PlaybackState.ERROR, repository.playbackState.value.playbackState)
        }

    @Test
    fun `removing the failed track prepares the player again`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val controller = failedController()

            removeSlot(controller, "q1")

            verify { controller.prepare() }
        }

    @Test
    fun `removing another track leaves the failed one as it is`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val controller = failedController()

            removeSlot(controller, "q2")

            verify(exactly = 0) { controller.prepare() }
        }

    /** Removes one slot of a two-song queue whose first song is current. */
    private suspend fun removeSlot(
        controller: MediaController,
        queueItemId: String,
    ) {
        // The real one reads a Bundle, which is an empty stub on the JVM.
        mockkStatic("com.jpishimwe.syncplayer.model.SongKt")
        every { any<MediaItem>().queueItemId() } answers { "q" + firstArg<MediaItem>().mediaId }
        every { controller.mediaItemCount } returns 2
        every { controller.currentMediaItemIndex } returns 0
        every { controller.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId("${firstArg<Int>() + 1}").build()
        }
        val queueDao = mockk<QueueDao>(relaxed = true)
        coEvery { queueDao.getQueue() } returns
            listOf(QueueEntity("q1", 1L, 0), QueueEntity("q2", 2L, 1))

        buildRepository(controller, queueDao).removeFromQueue(queueItemId)
    }

    @Test
    fun `idle without an error is still idle`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val controller = mockk<MediaController>(relaxed = true)
            every { controller.playerError } returns null
            val repository = buildRepository(controller)

            playerListener(repository).onPlaybackStateChanged(Player.STATE_IDLE)

            assertEquals(PlaybackState.IDLE, repository.playbackState.value.playbackState)
        }
}
