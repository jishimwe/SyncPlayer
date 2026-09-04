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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Test

/**
 * #90 / PERF-A7: the 500ms position-update loop used to call persistCurrentState() -- a full
 * queue-ids + index + position + repeat + shuffle DataStore write -- on every tick. That's a
 * `dataStore.edit` (full preferences-file serialize + fsync) twice a second for as long as
 * playback continues.
 *
 * These tests drive PlayerRepositoryImpl's private position-update loop directly (via
 * reflection, since it's only reachable from a live MediaController normally) on a virtual-time
 * dispatcher, and assert on how many times the DataStore was actually written to.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplPositionPersistTest {
    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun buildRepository(dataStore: DataStore<Preferences>): PlayerRepositoryImpl {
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

    /** Sets the private `mediaController` field so the loop has a controller to poll. */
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

    @Test
    fun `500ms tick does not write to DataStore on every tick`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val dataStore = fakeDataStore()
            val repository = buildRepository(dataStore)
            installController(repository, mockController())

            invokePrivate(repository, "startPositionUpdates")

            // 4.5s = 9 ticks of 500ms -- below the 5s (10-tick) persist cadence.
            advanceTimeBy(4_500)
            runCurrent()

            coVerify(exactly = 0) { dataStore.updateData(any()) }

            invokePrivate(repository, "stopPositionUpdates")
            runCurrent()
        }

    @Test
    fun `position is written once per ~5s of continuous playback, not twice per second`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val dataStore = fakeDataStore()
            val repository = buildRepository(dataStore)
            installController(repository, mockController())

            invokePrivate(repository, "startPositionUpdates")

            // 12s of continuous playback: at 2Hz (the old cadence) this would have been 24
            // writes. At the new ~5s cadence it should be 2 (at t=5s and t=10s).
            advanceTimeBy(12_000)
            runCurrent()

            coVerify(exactly = 2) { dataStore.updateData(any()) }

            invokePrivate(repository, "stopPositionUpdates")
            runCurrent()
        }
}
