package com.jpishimwe.syncplayer.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import com.jpishimwe.syncplayer.data.SavedPlaybackSession
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [PlaybackLibrarySessionCallback.onPlaybackResumption] -- where Bluetooth, Android Auto, a
 * headset play and the system's resumption notification all end up. It returned `(items, 0, 0L)`,
 * so every one of them restarted the queue at track 1 from the top (widget-plan.md, W2).
 * The widget's own buttons are covered by [WidgetPlaybackCommandHandlerTest]; they go through
 * session commands rather than this callback, so that a cold start finishes restoring before the
 * widget's short-lived controller is released.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackResumptionTest {
    private val savedSession = mockk<SavedPlaybackSessionReader>()
    private val player = mockk<Player>(relaxed = true)
    private val session = mockk<MediaSession>(relaxed = true)
    private val controller = mockk<MediaSession.ControllerInfo>(relaxed = true)

    private fun callback(scope: CoroutineScope) =
        PlaybackLibrarySessionCallback(
            browseTree = mockk(relaxed = true),
            savedSession = savedSession,
            savedSessionWriter = mockk(relaxed = true),
            player = player,
            serviceScope = scope,
        )

    private fun items(count: Int) =
        (0 until count).map { MediaItem.Builder().setMediaId("song-$it").build() }

    private fun saved(
        count: Int = 4,
        startIndex: Int = 2,
        startPositionMs: Long = 52_108L,
        repeatMode: Int = Player.REPEAT_MODE_OFF,
        shuffleEnabled: Boolean = false,
    ) = SavedPlaybackSession(
        mediaItems = items(count),
        startIndex = startIndex,
        startPositionMs = startPositionMs,
        repeatMode = repeatMode,
        shuffleEnabled = shuffleEnabled,
    )

    @Test
    fun `resumption starts at the saved track and position, not at the top`() =
        runTest {
            coEvery { savedSession.read() } returns saved()

            val result =
                callback(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
                    .onPlaybackResumption(session, controller, isForPlayback = true)
                    .get()

            assertEquals(4, result.mediaItems.size)
            assertEquals(2, result.startIndex)
            assertEquals(52_108L, result.startPositionMs)
        }

    @Test
    fun `resumption restores the repeat and shuffle modes onto the player`() =
        runTest {
            coEvery { savedSession.read() } returns
                saved(repeatMode = Player.REPEAT_MODE_ALL, shuffleEnabled = true)

            callback(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
                .onPlaybackResumption(session, controller, isForPlayback = true)
                .get()

            verify { player.repeatMode = Player.REPEAT_MODE_ALL }
            verify { player.shuffleModeEnabled = true }
        }

    @Test
    fun `a metadata-only resumption returns just the item that would play`() =
        runTest {
            // isForPlayback == false is System UI asking what it would resume, typically at boot,
            // with no intention of starting. One item is all it needs, and the player is not ours
            // to touch yet.
            coEvery { savedSession.read() } returns saved(count = 4, startIndex = 2)

            val result =
                callback(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
                    .onPlaybackResumption(session, controller, isForPlayback = false)
                    .get()

            assertEquals(listOf("song-2"), result.mediaItems.map { it.mediaId })
            verify(exactly = 0) { player.repeatMode = any() }
        }

    @Test
    fun `resumption with nothing saved returns an empty playlist`() =
        runTest {
            coEvery { savedSession.read() } returns null

            val result =
                callback(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
                    .onPlaybackResumption(session, controller, isForPlayback = true)
                    .get()

            assertTrue(result.mediaItems.isEmpty())
        }
}
