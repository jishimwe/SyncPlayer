package com.jpishimwe.syncplayer.ui.player

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaybackStateTest {
    // ── allowsSkip ────────────────────────────────────────────────────────────

    @Test
    fun `allowsSkip is false only when nothing is loaded`() {
        assertFalse(PlaybackState.IDLE.allowsSkip)
        PlaybackState.entries.filter { it != PlaybackState.IDLE }.forEach {
            assertTrue(it.allowsSkip, "$it should allow a skip")
        }
    }

    @Test
    fun `allowsSkip is true in ERROR so a failed track can be skipped past`() {
        // The regression this guards: ERROR used to share one disabled flag with IDLE, which left
        // a listener on a file that would not open with no live control but Back.
        assertTrue(PlaybackState.ERROR.allowsSkip)
    }

    // ── allowsPlayPause ───────────────────────────────────────────────────────

    @Test
    fun `allowsPlayPause is false when nothing is loaded and when the track failed`() {
        assertFalse(PlaybackState.IDLE.allowsPlayPause)
        assertFalse(PlaybackState.ERROR.allowsPlayPause)
    }

    @Test
    fun `allowsPlayPause is true in every state that has a playable track`() {
        listOf(
            PlaybackState.BUFFERING,
            PlaybackState.PLAYING,
            PlaybackState.PAUSED,
            PlaybackState.ENDED,
            PlaybackState.READY,
        ).forEach {
            assertTrue(it.allowsPlayPause, "$it should allow play/pause")
        }
    }

    @Test
    fun `ERROR is the only state where the two predicates disagree`() {
        val disagreeing = PlaybackState.entries.filter { it.allowsSkip != it.allowsPlayPause }
        assertTrue(disagreeing == listOf(PlaybackState.ERROR), "disagreed in $disagreeing")
    }
}
