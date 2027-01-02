package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.preferencesOf
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * #321: the open app's mark at the moment of a tap, while the disk is still busy. A row that is
 * marked pauses or resumes the player, and any other row starts its playlist, so the mark has to
 * change in the step in which the player's queue does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistMarkTimingTest {
    /** Playlist 7 is playing. */
    private val queue =
        FakeQueue(size = 2, current = 0).apply {
            preferences = preferencesOf(PlaybackStateKeys.PLAYLIST_ID to 7L)
        }
    private val disk = CompletableDeferred<Unit>()
    private val shown = mutableListOf<Long?>()
    private lateinit var repository: PlayerRepositoryImpl

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `a row tapped before a reopened app is connected starts its playlist`() =
        runTest {
            openApp()
            repository.release()
            val connected = CompletableDeferred<MediaController>()
            val reopened = openOn(repository) { connected.await() }
            assertNull(reopened.mark())

            tapRow(reopened, playlistId = 7L, 1, 2)
            connected.complete(queue.controller)
            runCurrent()

            verify(exactly = 1) { queue.controller.setMediaItems(any(), any(), any()) }
            assertEquals(7L, reopened.mark())
            repository.release()
        }

    @Test
    fun `going back to the first playlist at once starts it again`() =
        whileTheDiskIsBusy(marks = listOf(7L, 8L, 7L)) { app ->
            tapRow(app, playlistId = 8L, 3, 4)
            tapRow(app, playlistId = 7L, 1, 2)

            assertEquals(listOf("q1", "q2"), queue.slots)
        }

    @Test
    fun `a second tap on a row does not start its playlist again`() =
        whileTheDiskIsBusy(marks = listOf(7L, 8L)) { app ->
            tapRow(app, playlistId = 8L, 3, 4)
            tapRow(app, playlistId = 8L, 3, 4)

            verify(exactly = 1) { queue.controller.setMediaItems(any(), any(), any()) }
        }

    @Test
    fun `a shuffled playlist is marked at once`() =
        whileTheDiskIsBusy(marks = listOf(7L, 8L)) { app ->
            app.onEvent(PlayerEvent.ShuffleSongs(listOf(queueSong(3)), playlistId = 8L))
        }

    @Test
    fun `songs that are not a playlist take the mark away at once`() =
        whileTheDiskIsBusy(marks = listOf(7L, null)) { app ->
            app.onEvent(PlayerEvent.PlaySongs(listOf(queueSong(3))))
        }

    @Test
    fun `clearing the queue takes the mark away at once`() =
        whileTheDiskIsBusy(marks = listOf(7L, null)) { app ->
            app.onEvent(PlayerEvent.ClearQueue)
        }

    @Test
    fun `removing every song takes the mark away at once`() =
        whileTheDiskIsBusy(marks = listOf(7L, null)) { app ->
            app.onEvent(PlayerEvent.RemoveQueueItems(setOf("q1", "q2")))
        }

    @Test
    fun `a song tapped in Android Auto takes the mark away when it starts, not before`() =
        whileTheDiskIsBusy(marks = listOf(7L, null), atOnce = listOf(7L)) { app ->
            tapInAndroidAuto(queue, album = listOf(8, 9))

            assertEquals(listOf("q1", "q2"), queue.slots)
        }

    @Test
    fun `a playlist tapped while Android Auto's queue is on its way gives in to it`() =
        whileTheDiskIsBusy(marks = listOf(7L, 8L, null), atOnce = listOf(7L, 8L)) { app ->
            tapInAndroidAuto(queue, album = listOf(8, 9))
            tapRow(app, playlistId = 8L, 3, 4)
        }.also {
            assertEquals(listOf("q8", "q9"), queue.slots)
            assertEquals("8,9", queue.preferences[PlaybackStateKeys.QUEUE_IDS])
        }

    @Test
    fun `a playlist tapped after Android Auto's song started is marked`() =
        whileTheDiskIsBusy(marks = listOf(7L, null, 8L)) { app ->
            tapInAndroidAuto(queue, album = listOf(8, 9))
            disk.complete(Unit)
            runCurrent()
            tapRow(app, playlistId = 8L, 3, 4)
        }

    @Test
    fun `Android Auto takes the mark away also when the disk is full`() =
        runTest {
            val app = openApp()
            coEvery { queue.dataStore.updateData(any()) } throws IOException("disk full")
            coEvery { queue.dao.replaceQueue(any()) } throws IOException("disk full")
            repository.release() // the listener saves too, and would fail this test
            tapInAndroidAuto(queue, album = listOf(8, 9))

            assertNull(repository.playingPlaylistId.first())
            assertNull(app.mark())
        }

    @Test
    fun `a saved mark read late does not come back over Android Auto's queue`() =
        runTest {
            repository = queueRepository(queue)
            val old = queue.preferences
            val late =
                flow {
                    disk.await()
                    emit(old)
                }
            every { queue.dataStore.data } returns late andThenAnswer { flowOf(queue.preferences) }
            val app = openOn(repository) { queue.controller }
            tapInAndroidAuto(queue, album = listOf(8, 9))

            disk.complete(Unit)
            runCurrent()

            assertNull(app.mark())
            repository.release()
        }

    /**
     * Runs [taps] while nothing can be written, then lets the disk catch up. [marks] is every mark
     * the app shows from start to end, and the last is also the one on the disk. [atOnce] is the
     * part that it has shown before anything was written.
     */
    private fun whileTheDiskIsBusy(
        marks: List<Long?>,
        atOnce: List<Long?> = marks,
        taps: TestScope.(PlayerViewModel) -> Unit,
    ) = runTest {
        val app = openApp()
        queue.preferencesGate = disk

        taps(app)
        runCurrent()
        assertEquals(atOnce, shown)
        disk.complete(Unit)
        runCurrent()

        assertEquals(marks, shown)
        assertEquals(marks.last(), queue.preferences[PlaybackStateKeys.PLAYLIST_ID])
        assertEquals(
            queue.slots,
            queue.dao.getQueue().map { "q${it.songId}" },
        )
        repository.release()
    }

    private fun TestScope.openApp(): PlayerViewModel {
        repository = queueRepository(queue)
        val app = openOn(repository) { queue.controller }
        backgroundScope.launch {
            app.uiState
                .map { it.currentPlaylistId }
                .distinctUntilChanged()
                .collect(shown::add)
        }
        runCurrent()
        return app
    }

    /** What the play button of a playlist row does (HomeEventHandler). */
    private fun TestScope.tapRow(
        app: PlayerViewModel,
        playlistId: Long,
        vararg songs: Long,
    ) {
        app.onEvent(
            if (app.mark() == playlistId) {
                PlayerEvent.PlayPause
            } else {
                PlayerEvent.PlaySongs(songs.map(::queueSong), playlistId = playlistId)
            },
        )
        runCurrent()
    }
}
