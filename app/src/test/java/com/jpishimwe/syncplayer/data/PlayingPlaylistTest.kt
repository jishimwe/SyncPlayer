package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.preferencesOf
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.service.PlaybackStateSaver
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * #321: the playlist marked as playing, from the tap to what the app shows after a restart. The
 * view model, the repository and the service's callback are real; [FakeQueue] is the player and the
 * disk.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayingPlaylistTest {
    private val queue = FakeQueue(size = 4, current = 0).apply { die() }
    private var open: PlayerRepository? = null

    @AfterEach
    fun tearDown() {
        open?.release()
        Dispatchers.resetMain()
    }

    @Test
    fun `the mark is there again after a restart`() =
        runTest {
            val app = openApp()
            play(app, 1, 2, 3, playlistId = 7L)
            assertEquals(7L, app.mark())

            assertEquals(7L, restart().mark())
        }

    @Test
    fun `it stays when some of the songs are missing`() =
        runTest {
            play(openApp(), 1, 2, 3, playlistId = 7L)
            queue.missingSongs = setOf(1L)

            assertEquals(7L, restart().mark())
        }

    @Test
    fun `a queue that cannot be restored has no mark, and lends it to no other song`() =
        runTest {
            play(openApp(), 1, 2, 3, playlistId = 7L)
            queue.missingSongs = setOf(1L, 2L, 3L)

            val app = restart()
            assertNull(app.mark())
            app.onEvent(PlayerEvent.AddToQueue(queueSong(9)))
            runCurrent()

            assertEquals(listOf("q9"), queue.slots)
            assertNull(app.mark())
        }

    @Test
    fun `a playlist that had played to its end is not resumed after a restart`() =
        runTest {
            play(openApp(), 1, 2, 3, playlistId = 7L)
            playedToItsEnd()

            val app = restart()
            assertEquals(3, queue.slots.size)
            assertNull(app.mark())
        }

    @Test
    fun `a playlist played again after its end is resumed after a restart`() =
        runTest {
            play(openApp(), 1, 2, 3, playlistId = 7L)
            playedToItsEnd()
            saverFor(Player.STATE_READY).onIsPlayingChanged(true)
            runCurrent()

            assertEquals(7L, restart().mark())
        }

    @Test
    fun `playing something else leaves no mark, also after a restart`() =
        runTest {
            val app = openApp()
            play(app, 1, 2, playlistId = 7L)
            play(app, 3, 4, playlistId = null)

            assertNull(app.mark())
            assertNull(restart().mark())
        }

    @Test
    fun `clearing the queue leaves no mark, also after a restart`() =
        runTest {
            val app = openApp()
            play(app, 1, 2, playlistId = 7L)
            app.onEvent(PlayerEvent.ClearQueue)
            runCurrent()

            assertEquals(listOf("q1"), queue.slots)
            assertNull(app.mark())
            assertNull(restart().mark())
        }

    @Test
    fun `removing every song leaves no mark for what is added next`() =
        runTest {
            val app = openApp(playing = FakeQueue(size = 2, current = 0))
            app.onEvent(PlayerEvent.RemoveFromQueue("q1"))
            runCurrent()
            assertEquals(7L, app.mark())

            app.onEvent(PlayerEvent.RemoveFromQueue("q2"))
            app.onEvent(PlayerEvent.AddToQueue(queueSong(9)))
            runCurrent()

            assertNull(app.mark())
        }

    @Test
    fun `an app opened onto a queue the widget resumed shows the mark`() =
        runTest {
            assertEquals(7L, openApp(playing = FakeQueue(size = 2, current = 0)).mark())
        }

    @Test
    fun `a song tapped in Android Auto takes the mark away from the open app`() =
        runTest {
            val app = openApp()
            play(app, 1, 2, 3, playlistId = 7L)

            tapInAndroidAuto(queue, album = listOf(8, 9))

            assertNull(app.mark())
            assertNull(restart().mark())
            assertEquals(listOf("q8", "q9"), queue.slots)
        }

    @Test
    fun `a song tapped in Android Auto with the app closed leaves no mark`() =
        runTest {
            play(openApp(), 1, 2, 3, playlistId = 7L)
            open?.release()

            tapInAndroidAuto(queue, album = listOf(8, 9))

            assertNull(restart().mark())
        }

    @Test
    fun `a song this app does not know takes the mark away too`() =
        runTest {
            val app = openApp()
            play(app, 1, 2, 3, playlistId = 7L)

            tapInAndroidAuto(queue, album = null)

            assertNull(app.mark())
            assertNull(restart().mark())
        }

    @Test
    fun `a death while the next playlist is saved leaves no mark on the old songs`() =
        runTest {
            val app = openApp()
            play(app, 1, 2, playlistId = 7L)
            coEvery { queue.dao.replaceQueue(any()) } coAnswers {
                CompletableDeferred<Unit>().await()
            }
            play(app, 3, 4, playlistId = 8L)

            assertEquals(listOf(1L, 2L), queue.dao.getQueue().map { it.songId })
            assertNull(restart().mark())
        }

    @Test
    fun `Android Auto replacing the queue while a playlist is being saved wins`() =
        runTest {
            val disk = CompletableDeferred<Unit>()
            var rows = emptyList<QueueEntity>()
            coEvery { queue.dao.getQueue() } answers { rows }
            coEvery { queue.dao.replaceQueue(any()) } coAnswers {
                disk.await()
                rows = firstArg()
            }
            val app = openApp()
            play(app, 1, 2, playlistId = 7L)
            tapInAndroidAuto(queue, album = listOf(8, 9))

            disk.complete(Unit)
            runCurrent()

            assertEquals(listOf(8L, 9L), rows.map { it.songId })
            assertNull(app.mark())
        }

    /** The app, connected to the player. [playing] is a live queue, started from playlist 7. */
    private fun TestScope.openApp(playing: FakeQueue? = null): PlayerViewModel {
        val player = playing ?: queue
        val repository = queueRepository(player)
        playing?.let { it.preferences = preferencesOf(PlaybackStateKeys.PLAYLIST_ID to 7L) }
        open = repository
        return openOn(repository) { player.controller }
    }

    /** The process dies and the app opens again, on an empty player. */
    private fun TestScope.restart(): PlayerViewModel {
        runCurrent()
        open?.release()
        queue.die()
        return openApp()
    }

    private fun TestScope.play(
        app: PlayerViewModel,
        vararg songs: Long,
        playlistId: Long?,
    ) {
        app.onEvent(PlayerEvent.PlaySongs(songs.map(::queueSong), playlistId = playlistId))
        runCurrent()
    }

    private fun TestScope.playedToItsEnd() {
        saverFor(Player.STATE_ENDED).onIsPlayingChanged(false)
        runCurrent()
    }

    /** What the service saves with its player in [state], on the last song. */
    private fun TestScope.saverFor(state: Int): PlaybackStateSaver {
        val player =
            mockk<Player>(relaxed = true) {
                every { currentMediaItemIndex } returns 2
                every { currentPosition } returns 200_000L
                every { playbackState } returns state
            }
        return PlaybackStateSaver(player, writer(), backgroundScope)
    }

    private fun writer() = SavedPlaybackSessionWriter(queue.savedQueue, queue.dataStore)
}
