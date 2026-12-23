package com.jpishimwe.syncplayer.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.SongRepository
import io.mockk.CapturingSlot
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * [PlayCountTracker] drives [PlayCountPolicy] off a real [Player], via a 500ms poll while
 * [Player.isPlaying] and its own `Player.Listener` for transitions. The listener is captured off
 * the mock [Player] with a slot, so these tests can invoke the exact callbacks a real player would
 * -- while separately steering `currentPosition` / `duration` / `currentMediaItem`, which a mock
 * player never updates on its own.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayCountTrackerTest {
    private fun mediaItem(mediaId: String) = MediaItem.Builder().setMediaId(mediaId).build()

    private fun mockPlayer(
        mediaId: String = "1",
        durationMs: Long = 180_000L,
        positionMs: Long = 0L,
        isPlaying: Boolean = true,
    ): Player {
        val player = mockk<Player>(relaxed = true)
        every { player.currentMediaItem } returns mediaItem(mediaId)
        every { player.duration } returns durationMs
        every { player.currentPosition } returns positionMs
        every { player.isPlaying } returns isPlaying
        return player
    }

    /** Captures the listener [PlayCountTracker.attach] registers, so tests can drive it directly */
    private fun captureListener(player: Player): CapturingSlot<Player.Listener> {
        val captured = slot<Player.Listener>()
        every { player.addListener(capture(captured)) } returns Unit
        return captured
    }

    @Test
    fun `plays past the threshold counts exactly once`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            val player = mockPlayer(mediaId = "42", durationMs = 180_000L, positionMs = 0L)

            tracker.attach(player, backgroundScope)

            every { player.currentPosition } returns 100_000L // below threshold -- arms it
            advanceTimeBy(500)
            runCurrent()
            every { player.currentPosition } returns 130_000L // crosses 126s
            advanceTimeBy(500)
            runCurrent()
            every { player.currentPosition } returns 150_000L // still past it
            advanceTimeBy(500)
            runCurrent()

            coVerify(exactly = 1) { songRepository.incrementPlayCount(42L) }
            coVerify(exactly = 1) { songRepository.recordListeningEvent(42L) }
        }

    @Test
    fun `onMediaItemTransition REPEAT on the same mediaId, then crossing again, counts twice`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            val player = mockPlayer(mediaId = "7", durationMs = 180_000L, positionMs = 0L)
            val listener = captureListener(player)

            tracker.attach(player, backgroundScope)

            every { player.currentPosition } returns 130_000L
            advanceTimeBy(500)
            runCurrent()
            coVerify(exactly = 1) { songRepository.incrementPlayCount(7L) }

            // The loop restarts: Media3 fires REPEAT on every lap of repeat-one, and the position
            // resets with it.
            every { player.currentPosition } returns 0L
            listener.captured.onMediaItemTransition(
                mediaItem("7"),
                Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT,
            )

            every { player.currentPosition } returns 130_000L
            advanceTimeBy(500)
            runCurrent()

            coVerify(exactly = 2) { songRepository.incrementPlayCount(7L) }
        }

    @Test
    fun `a transition to a new item resets state -- each of two items counts once`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            val player = mockPlayer(mediaId = "1", durationMs = 180_000L, positionMs = 0L)
            val listener = captureListener(player)

            tracker.attach(player, backgroundScope)

            every { player.currentPosition } returns 130_000L
            advanceTimeBy(500)
            runCurrent()

            every { player.currentMediaItem } returns mediaItem("2")
            every { player.currentPosition } returns 0L
            listener.captured.onMediaItemTransition(
                mediaItem("2"),
                Player.MEDIA_ITEM_TRANSITION_REASON_AUTO,
            )

            every { player.currentPosition } returns 130_000L
            advanceTimeBy(500)
            runCurrent()

            coVerify(exactly = 1) { songRepository.incrementPlayCount(1L) }
            coVerify(exactly = 1) { songRepository.incrementPlayCount(2L) }
        }

    @Test
    fun `resuming a restored song past the threshold does not count it again`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            // A new process: the tracker attaches to an empty player, and the restored queue
            // transitions before the player knows the song's length (#207).
            val player = mockPlayer(durationMs = C.TIME_UNSET, positionMs = 0L, isPlaying = false)
            every { player.currentMediaItem } returns null
            val listener = captureListener(player)
            tracker.attach(player, backgroundScope)

            every { player.currentMediaItem } returns mediaItem("42")
            every { player.currentPosition } returns 328_000L
            listener.captured.onMediaItemTransition(
                mediaItem("42"),
                Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
            )

            every { player.duration } returns 723_000L
            every { player.isPlaying } returns true
            listener.captured.onIsPlayingChanged(true)
            advanceTimeBy(1_500)
            runCurrent()

            coVerify(exactly = 0) { songRepository.incrementPlayCount(any()) }
            coVerify(exactly = 0) { songRepository.recordListeningEvent(any()) }
        }

    @Test
    fun `paused player is never polled -- no reads, no writes`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            val player = mockPlayer(durationMs = 180_000L, positionMs = 0L, isPlaying = false)

            tracker.attach(player, backgroundScope)
            clearMocks(player, answers = false, recordedCalls = true)

            advanceTimeBy(10_000)
            runCurrent()

            verify(exactly = 0) { player.currentPosition }
            verify(exactly = 0) { player.duration }
            coVerify(exactly = 0) { songRepository.incrementPlayCount(any()) }
        }

    @Test
    fun `detach stops further counts, and is safe to call twice`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            val player = mockPlayer(mediaId = "9", durationMs = 180_000L, positionMs = 0L)

            tracker.attach(player, backgroundScope)

            // Below threshold -- armed, not counted.
            every { player.currentPosition } returns 10_000L
            advanceTimeBy(500)
            runCurrent()

            tracker.detach()
            tracker.detach() // must not throw

            every { player.currentPosition } returns 130_000L // would cross, if still polled
            advanceTimeBy(10_000)
            runCurrent()

            coVerify(exactly = 0) { songRepository.incrementPlayCount(any()) }
        }

    @Test
    fun `a non-numeric mediaId is skipped -- no write, no throw`() =
        runTest {
            val songRepository = mockk<SongRepository>(relaxed = true)
            val tracker = PlayCountTracker(songRepository, backgroundScope)
            val player =
                mockPlayer(mediaId = "not-a-song-id", durationMs = 180_000L, positionMs = 0L)

            tracker.attach(player, backgroundScope)

            every { player.currentPosition } returns 130_000L
            advanceTimeBy(500)
            runCurrent()

            coVerify(exactly = 0) { songRepository.incrementPlayCount(any()) }
            coVerify(exactly = 0) { songRepository.recordListeningEvent(any()) }
        }

    @Test
    fun `writeScope is independent -- cancelling the tick scope still lets the write finish`() =
        runTest {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val tickJob = Job()
            val tickScope = CoroutineScope(tickJob + dispatcher)
            val writeJob = Job()
            val writeScope = CoroutineScope(writeJob + dispatcher)

            val songRepository = mockk<SongRepository>(relaxed = true)
            val gate = CompletableDeferred<Unit>()
            coEvery { songRepository.incrementPlayCount(any()) } coAnswers { gate.await() }

            val tracker = PlayCountTracker(songRepository, writeScope)
            val player = mockPlayer(mediaId = "5", durationMs = 180_000L, positionMs = 0L)

            tracker.attach(player, tickScope)

            every { player.currentPosition } returns 130_000L
            advanceTimeBy(500)
            runCurrent() // the write is launched and now suspended on `gate`

            // Cancel the whole tick scope, as PlaybackService.onDestroy()'s serviceScope.cancel()
            // would -- the write must not be a child of it.
            tickJob.cancel()
            runCurrent()

            gate.complete(Unit)
            runCurrent()

            coVerify(exactly = 1) { songRepository.incrementPlayCount(5L) }
            coVerify(exactly = 1) { songRepository.recordListeningEvent(5L) }
            assertTrue(writeJob.isActive)
        }
}
