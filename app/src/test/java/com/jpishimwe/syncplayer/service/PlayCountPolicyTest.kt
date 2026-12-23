package com.jpishimwe.syncplayer.service

import androidx.media3.common.C
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The pure threshold rule and per-tick state machine behind [PlayCountTracker] (#131). This is
 * the logic `PlayerRepositoryImplReleaseTest`'s stale "already covered by ..." comment claimed
 * existed elsewhere -- it did not, until this file.
 */
class PlayCountPolicyTest {
    private val threeMinuteSong = 180_000L
    private val tenMinuteSong = 600_000L

    @Test
    fun `threshold is 70 percent of a 3-minute song`() {
        assertEquals(126_000L, PlayCountPolicy.threshold(threeMinuteSong))
    }

    @Test
    fun `threshold caps at 150s for a 10-minute song`() {
        assertEquals(150_000L, PlayCountPolicy.threshold(tenMinuteSong))
    }

    @Test
    fun `a non-positive duration never counts`() {
        assertNull(PlayCountPolicy.threshold(0L))
        assertNull(PlayCountPolicy.threshold(-1L))
    }

    @Test
    fun `crossing from below the threshold counts once`() {
        var state = PlayCountPolicy.onTransition(position = 0L, durationMs = threeMinuteSong)

        val (afterBelow, countedBelow) =
            PlayCountPolicy.step(state, position = 100_000L, durationMs = threeMinuteSong)
        assertFalse(countedBelow)
        state = afterBelow

        val (afterCross, countedCross) =
            PlayCountPolicy.step(state, position = 126_000L, durationMs = threeMinuteSong)
        assertTrue(countedCross)
        assertTrue(afterCross.counted)
    }

    @Test
    fun `further ticks past the threshold do not count again`() {
        var state = PlayCountPolicy.onTransition(position = 0L, durationMs = threeMinuteSong)
        state = PlayCountPolicy.step(state, position = 100_000L, durationMs = threeMinuteSong).first
        state = PlayCountPolicy.step(state, position = 126_000L, durationMs = threeMinuteSong).first

        val (nextState, countedAgain) =
            PlayCountPolicy.step(state, position = 150_000L, durationMs = threeMinuteSong)
        assertFalse(countedAgain)
        assertTrue(nextState.counted)
    }

    @Test
    fun `starting at or past the threshold -- a restore -- does not count`() {
        // The item is observed for the first time already past the threshold: it was never seen
        // below it, so it is never armed, and never counts.
        val state = PlayCountPolicy.onTransition(position = 130_000L, durationMs = threeMinuteSong)
        assertFalse(state.armed)

        val (_, counted) =
            PlayCountPolicy.step(
                state,
                position = 140_000L,
                durationMs = threeMinuteSong,
            )
        assertFalse(counted)
    }

    @Test
    fun `a restore past the threshold does not count when the duration arrives late`() {
        // #207: a restored item transitions before the player has loaded it, so its duration is
        // still unset. Not knowing the threshold is not the same as being below it.
        val state = PlayCountPolicy.onTransition(position = 130_000L, durationMs = C.TIME_UNSET)
        assertFalse(state.armed)

        val (_, counted) =
            PlayCountPolicy.step(
                state,
                position = 130_500L,
                durationMs = threeMinuteSong,
            )
        assertFalse(counted)
    }

    @Test
    fun `an ordinary start still counts when the duration arrives late`() {
        var state = PlayCountPolicy.onTransition(position = 0L, durationMs = C.TIME_UNSET)
        state = PlayCountPolicy.step(state, position = 500L, durationMs = threeMinuteSong).first
        assertTrue(state.armed)

        val (_, counted) =
            PlayCountPolicy.step(
                state,
                position = 126_000L,
                durationMs = threeMinuteSong,
            )
        assertTrue(counted)
    }

    @Test
    fun `starting below the threshold, then crossing, counts`() {
        val state = PlayCountPolicy.onTransition(position = 10_000L, durationMs = threeMinuteSong)
        assertTrue(state.armed)

        val (nextState, counted) =
            PlayCountPolicy.step(state, position = 126_000L, durationMs = threeMinuteSong)
        assertTrue(counted)
        assertTrue(nextState.counted)
    }

    @Test
    fun `seeking forward from below to past the threshold counts`() {
        var state = PlayCountPolicy.onTransition(position = 0L, durationMs = threeMinuteSong)
        // Observed once below the threshold, arming it -- then a forward seek lands straight past
        // it, with no intermediate tick in between.
        state = PlayCountPolicy.step(state, position = 5_000L, durationMs = threeMinuteSong).first
        assertTrue(state.armed)

        val (_, counted) =
            PlayCountPolicy.step(
                state,
                position = 170_000L,
                durationMs = threeMinuteSong,
            )
        assertTrue(counted)
    }

    @Test
    fun `seeking back below the threshold after a count does not re-arm a second count`() {
        var state = PlayCountPolicy.onTransition(position = 0L, durationMs = threeMinuteSong)
        state = PlayCountPolicy.step(state, position = 130_000L, durationMs = threeMinuteSong).first
        assertTrue(state.counted)

        // A seek back below the threshold on the same item fires no onMediaItemTransition, so
        // there is no reset -- counted must survive it.
        state = PlayCountPolicy.step(state, position = 10_000L, durationMs = threeMinuteSong).first
        assertTrue(state.counted)

        val (_, countedAgain) =
            PlayCountPolicy.step(
                state,
                position = 130_000L,
                durationMs = threeMinuteSong,
            )
        assertFalse(countedAgain)
    }
}
