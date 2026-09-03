package com.jpishimwe.syncplayer.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class DurationFormatterTest {
    // ── formatDuration — m:ss / h:mm:ss clock reading ─────────────────────────

    @Test
    fun `formatDuration formats seconds`() {
        assertEquals("0:32", formatDuration(32_000))
    }

    @Test
    fun `formatDuration formats minutes and seconds`() {
        assertEquals("3:45", formatDuration(225_000))
    }

    @Test
    fun `formatDuration pads the seconds`() {
        assertEquals("3:05", formatDuration(185_000))
    }

    @Test
    fun `formatDuration formats hours`() {
        assertEquals("1:02:15", formatDuration(3_735_000))
    }

    // ── formatRemainingTime — negative clock, guarded against duration 0 ──────

    @Test
    fun `formatRemainingTime formats minutes and seconds`() {
        assertEquals("-1:44", formatRemainingTime(currentPosition = 104_000L, duration = 208_000L))
    }

    @Test
    fun `formatRemainingTime does not crash when duration is 0`() {
        assertEquals("-0:00", formatRemainingTime(currentPosition = 0L, duration = 0L))
    }

    // ── formatTotalDuration — Xh Ym / Ym ─────────────────────────────────────

    @Test
    fun `formatTotalDuration formats a sub-hour total as minutes`() {
        assertEquals("49m", formatTotalDuration(2_940_000L))
    }

    @Test
    fun `formatTotalDuration formats an over-hour total as hours and minutes`() {
        assertEquals("1h 10m", formatTotalDuration(4_200_000L))
    }
}
