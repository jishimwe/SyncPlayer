package com.jpishimwe.syncplayer.ui.components

import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class QueueSheetHelpersTest {
    // ── upNextTotalMillis ─────────────────────────────────────────────────────

    @Test
    fun `upNextTotalMillis is 0 for an empty list`() {
        assertEquals(0L, upNextTotalMillis(emptyList()))
    }

    @Test
    fun `upNextTotalMillis sums every track duration`() {
        val items = listOf(item(1, 120_000), item(2, 200_000), item(3, 60_000))
        assertEquals(380_000L, upNextTotalMillis(items))
    }

    @Test
    fun `upNextTotalMillis treats a negative duration as 0`() {
        val items = listOf(item(1, 120_000), item(2, -1))
        assertEquals(120_000L, upNextTotalMillis(items))
    }

    // ── upNextHasUnknownDuration ──────────────────────────────────────────────

    @Test
    fun `upNextHasUnknownDuration is false when every track has a length`() {
        assertFalse(upNextHasUnknownDuration(listOf(item(1, 1), item(2, 200_000))))
    }

    @Test
    fun `upNextHasUnknownDuration is true when a track reports zero`() {
        assertTrue(upNextHasUnknownDuration(listOf(item(1, 200_000), item(2, 0))))
    }

    @Test
    fun `upNextHasUnknownDuration is false for an empty list`() {
        assertFalse(upNextHasUnknownDuration(emptyList()))
    }

    // ── queueMinutes ─────────────────────────────────────────────────────────

    @Test
    fun `queueMinutes rounds to the nearest minute`() {
        assertEquals(2, queueMinutes(90_000)) // 1.5 min rounds up
        assertEquals(1, queueMinutes(89_000)) // just under 1.5 min rounds down
    }

    @Test
    fun `queueMinutes is 0 for no time`() {
        assertEquals(0, queueMinutes(0))
    }

    @Test
    fun `queueMinutes never returns a negative`() {
        assertEquals(0, queueMinutes(-5_000))
    }

    @Test
    fun `queueMinutes is 33 for a typical up-next slice`() {
        assertEquals(33, queueMinutes(33L * 60_000L + 12_000L))
    }

    private fun item(
        id: Long,
        durationMs: Long,
    ) = QueueItem(song = song(id, durationMs), index = id.toInt(), id = id.toString())

    private fun song(
        id: Long,
        durationMs: Long,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 1,
        duration = durationMs,
        trackNumber = id.toInt(),
        year = 2024,
        dateAdded = 1000L,
        contentUri = null,
        albumArtUri = null,
    )
}
