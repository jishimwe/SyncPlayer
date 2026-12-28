package com.jpishimwe.syncplayer.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.SavedPlaybackSession
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The widget's three transports, which run session-side (see [WidgetPlaybackCommands] for why).
 *
 * Two defects from the 2026-09-15 audit live here:
 * - **W2**, a cold press resuming at item 0 / 0:00 instead of the track the widget is showing.
 * - **W5**, a skip calling `play()` unconditionally, so skipping while paused started playback.
 */
class WidgetPlaybackCommandHandlerTest {
    private val player = mockk<Player>(relaxed = true)
    private val savedSession = mockk<SavedPlaybackSessionReader>()
    private val handler = WidgetPlaybackCommandHandler(player, savedSession, mockk(relaxed = true))

    private fun saved(
        count: Int = 4,
        startIndex: Int = 2,
        startPositionMs: Long = 52_108L,
        repeatMode: Int = Player.REPEAT_MODE_OFF,
        shuffleEnabled: Boolean = false,
    ) = SavedPlaybackSession(
        mediaItems = (0 until count).map { MediaItem.Builder().setMediaId("song-$it").build() },
        startIndex = startIndex,
        startPositionMs = startPositionMs,
        repeatMode = repeatMode,
        shuffleEnabled = shuffleEnabled,
    )

    private fun playerIs(
        playing: Boolean,
        itemCount: Int,
    ) {
        every { player.isPlaying } returns playing
        every { player.mediaItemCount } returns itemCount
    }

    @Test
    fun `play pauses a playing player`() =
        runTest {
            playerIs(playing = true, itemCount = 10)

            handler.handle(WidgetPlaybackCommands.PLAY_PAUSE)

            verify { player.pause() }
            verify(exactly = 0) { player.setMediaItems(any(), any(), any()) }
        }

    @Test
    fun `play resumes a loaded but paused player without reloading the queue`() =
        runTest {
            playerIs(playing = false, itemCount = 10)

            handler.handle(WidgetPlaybackCommands.PLAY_PAUSE)

            verify { player.play() }
            verify(exactly = 0) { player.setMediaItems(any(), any(), any()) }
        }

    @Test
    fun `a cold play resumes the saved track at the saved position`() =
        runTest {
            playerIs(playing = false, itemCount = 0)
            coEvery { savedSession.read() } returns saved(startIndex = 2, startPositionMs = 52_108L)

            handler.handle(WidgetPlaybackCommands.PLAY_PAUSE)

            verifyOrder {
                player.setMediaItems(any(), 2, 52_108L)
                player.prepare()
                player.play()
            }
        }

    @Test
    fun `a cold play restores the saved repeat and shuffle modes`() =
        runTest {
            playerIs(playing = false, itemCount = 0)
            coEvery { savedSession.read() } returns
                saved(repeatMode = Player.REPEAT_MODE_ALL, shuffleEnabled = true)

            handler.handle(WidgetPlaybackCommands.PLAY_PAUSE)

            verify { player.repeatMode = Player.REPEAT_MODE_ALL }
            verify { player.shuffleModeEnabled = true }
        }

    @Test
    fun `a skip with a loaded queue does not start playback`() =
        runTest {
            // W5: the old service action called play() after every seek, so skipping while paused
            // started the music. Neither measured neighbour does that.
            playerIs(playing = false, itemCount = 10)

            handler.handle(WidgetPlaybackCommands.SKIP_NEXT)

            verify { player.seekToNext() }
            verify(exactly = 0) { player.play() }
        }

    @Test
    fun `skip previous with a loaded queue seeks back and does not start playback`() =
        runTest {
            playerIs(playing = false, itemCount = 10)

            handler.handle(WidgetPlaybackCommands.SKIP_PREVIOUS)

            verify { player.seekToPrevious() }
            verify(exactly = 0) { player.play() }
        }

    @Test
    fun `a cold skip-next resumes at the track after the saved one, from its start`() =
        runTest {
            playerIs(playing = false, itemCount = 0)
            coEvery { savedSession.read() } returns saved(count = 4, startIndex = 2)

            handler.handle(WidgetPlaybackCommands.SKIP_NEXT)

            verifyOrder {
                player.setMediaItems(any(), 3, 0L)
                player.prepare()
                player.play()
            }
        }

    @Test
    fun `a cold skip-previous resumes at the track before the saved one`() =
        runTest {
            playerIs(playing = false, itemCount = 0)
            coEvery { savedSession.read() } returns saved(count = 4, startIndex = 2)

            handler.handle(WidgetPlaybackCommands.SKIP_PREVIOUS)

            verify { player.setMediaItems(any(), 1, 0L) }
        }

    @Test
    fun `a cold skip clamps to the ends of the queue rather than wrapping`() =
        runTest {
            playerIs(playing = false, itemCount = 0)
            coEvery { savedSession.read() } returns saved(count = 4, startIndex = 3)

            handler.handle(WidgetPlaybackCommands.SKIP_NEXT)

            verify { player.setMediaItems(any(), 3, 0L) }
        }

    @Test
    fun `a cold press with nothing saved leaves the player alone`() =
        runTest {
            playerIs(playing = false, itemCount = 0)
            coEvery { savedSession.read() } returns null

            assertTrue(handler.handle(WidgetPlaybackCommands.PLAY_PAUSE))

            verify(exactly = 0) { player.prepare() }
            verify(exactly = 0) { player.play() }
        }

    @Test
    fun `an unknown action is refused`() =
        runTest {
            assertFalse(handler.handle("com.example.NOT_OURS"))
        }
}
