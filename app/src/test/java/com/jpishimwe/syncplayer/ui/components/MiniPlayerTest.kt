package com.jpishimwe.syncplayer.ui.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

class MiniPlayerTest {
    // ── progressFraction ──────────────────────────────────────────────────────

    @Test
    fun `progressFraction is 0 when duration is 0`() {
        assertEquals(0f, progressFraction(currentPosition = 0L, duration = 0L))
    }

    @Test
    fun `progressFraction never returns NaN when duration is 0`() {
        val result = progressFraction(currentPosition = 5_000L, duration = 0L)
        assertFalse(result.isNaN())
    }

    @Test
    fun `progressFraction is the position over duration ratio`() {
        assertEquals(0.5f, progressFraction(currentPosition = 100L, duration = 200L))
    }

    @Test
    fun `progressFraction clamps above 1`() {
        assertEquals(1f, progressFraction(currentPosition = 300L, duration = 200L))
    }

    // ── upNextCount ───────────────────────────────────────────────────────────

    @Test
    fun `upNextCount is 0 when currentQueueIndex is -1`() {
        assertEquals(0, upNextCount(queueSize = 10, currentQueueIndex = -1))
    }

    @Test
    fun `upNextCount is 0 for the last track`() {
        assertEquals(0, upNextCount(queueSize = 5, currentQueueIndex = 4))
    }

    @Test
    fun `upNextCount is the remaining tracks after the current one`() {
        assertEquals(2, upNextCount(queueSize = 5, currentQueueIndex = 2))
    }

    // ── buildMiniPlayerSecondLine ─────────────────────────────────────────────

    @Test
    fun `second line omits the up-next segment at 0`() {
        val result =
            buildMiniPlayerSecondLine(
                remainingTime = "-1:44",
                upNextCount = 0,
                upNextText = "UP NEXT 0",
            )
        assertEquals("-1:44", result)
    }

    @Test
    fun `second line includes the up-next segment when non-zero`() {
        val result =
            buildMiniPlayerSecondLine(
                remainingTime = "-1:44",
                upNextCount = 12,
                upNextText = "UP NEXT 12",
            )
        assertEquals("-1:44 · UP NEXT 12", result)
    }

    // ── formatRemainingTime ───────────────────────────────────────────────────

    @Test
    fun `formatRemainingTime formats minutes and seconds`() {
        assertEquals("-1:44", formatRemainingTime(currentPosition = 104_000L, duration = 208_000L))
    }

    @Test
    fun `formatRemainingTime does not crash when duration is 0`() {
        val result = formatRemainingTime(currentPosition = 0L, duration = 0L)
        assertEquals("-0:00", result)
    }
}
