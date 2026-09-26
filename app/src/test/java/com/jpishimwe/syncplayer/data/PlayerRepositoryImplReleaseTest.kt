package com.jpishimwe.syncplayer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * #134 / G4: PlayerRepositoryImpl used to release nothing -- repositoryScope was never
 * cancelled and the MediaController was never released, so the 500ms position tick (and the
 * play-count increment inside it) outlived the Activity that owned it for the life of the
 * process.
 *
 * These tests drive the private position-update loop and the internal repositoryScope field via
 * reflection (the same approach as PlayerRepositoryImplPositionPersistTest), since both are only
 * reachable from a live MediaController/Activity normally.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplReleaseTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildRepository(
        dataStore: DataStore<Preferences> = fakeDataStore(),
    ): PlayerRepositoryImpl {
        val context = mockk<Context>(relaxed = true)
        val queueDao = mockk<QueueDao>(relaxed = true)
        val songRepository = mockk<SongRepository>(relaxed = true)
        return PlayerRepositoryImpl(context, queueDao, songRepository, dataStore)
    }

    private fun fakeDataStore(): DataStore<Preferences> {
        val dataStore = mockk<DataStore<Preferences>>()
        coEvery { dataStore.updateData(any()) } coAnswers {
            val transform = firstArg<suspend (Preferences) -> Preferences>()
            transform(emptyPreferences())
        }
        return dataStore
    }

    private fun mockController(): MediaController {
        val controller = mockk<MediaController>(relaxed = true)
        every { controller.isPlaying } returns true
        every { controller.currentPosition } returns 1_000L
        every { controller.duration } returns 300_000L
        every { controller.mediaItemCount } returns 1
        every { controller.currentMediaItemIndex } returns 0
        every { controller.repeatMode } returns Player.REPEAT_MODE_OFF
        every { controller.shuffleModeEnabled } returns false
        every { controller.currentMediaItem } returns null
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

    private fun invokePrivate(
        repository: PlayerRepositoryImpl,
        methodName: String,
    ) {
        val method = PlayerRepositoryImpl::class.java.getDeclaredMethod(methodName)
        method.isAccessible = true
        method.invoke(repository)
    }

    private fun repositoryScopeJob(repository: PlayerRepositoryImpl): Job {
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("repositoryScope")
        field.isAccessible = true
        val scope = field.get(repository) as kotlinx.coroutines.CoroutineScope
        return scope.coroutineContext[Job]!!
    }

    @Test
    fun `release cancels the repository scope`() {
        val repository = buildRepository()

        repository.release()

        assertFalse(repositoryScopeJob(repository).isActive)
    }

    @Test
    fun `release is safe to call when initialize never ran`() {
        val repository = buildRepository()

        // No installController(), no initialize() -- mediaController is still null.
        repository.release()
    }

    @Test
    fun `release is safe to call twice`() {
        val repository = buildRepository()
        installController(repository, mockController())

        repository.release()
        repository.release()
    }

    @Test
    fun `release detaches the player listener from the controller`() {
        val repository = buildRepository()
        val controller = mockController()
        installController(repository, controller)

        repository.release()

        verify(exactly = 1) { controller.removeListener(any()) }
        verify(exactly = 1) { controller.release() }
    }

    @Test
    fun `release stops the tick -- repository never counts, even past the threshold`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val songRepository = mockk<SongRepository>(relaxed = true)
            val repository =
                PlayerRepositoryImpl(
                    mockk<Context>(relaxed = true),
                    mockk<QueueDao>(relaxed = true),
                    songRepository,
                    fakeDataStore(),
                )
            val controller = mockController()
            // #131 moved play counting to the service's PlayCountTracker, off this tick entirely
            // -- PlayerRepositoryImpl is no longer a writer at all, so a position past the
            // threshold (70% of duration) must never increment here, tick running or not. See
            // PlayCountPolicyTest / PlayCountTrackerTest for the counting logic itself.
            every { controller.currentPosition } returns 250_000L
            every { controller.duration } returns 300_000L
            installController(repository, controller)

            invokePrivate(repository, "startPositionUpdates")
            advanceTimeBy(1_000)
            runCurrent()

            repository.release()
            assertFalse(repositoryScopeJob(repository).isActive)

            // The loop's own `while (isActive ...)` condition is now false -- advancing time
            // further must not resume it or write to DataStore again.
            advanceTimeBy(10_000)
            runCurrent()

            coVerify(exactly = 0) { songRepository.incrementPlayCount(any()) }
        }
}
