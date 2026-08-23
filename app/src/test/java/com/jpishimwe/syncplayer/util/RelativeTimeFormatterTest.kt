package com.jpishimwe.syncplayer.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RelativeTimeFormatterTest {
    private val now = 1_700_000_000_000L

    @Test
    fun `null timestamp is never`() {
        assertEquals("never", formatRelativeTime(null, now))
    }

    @Test
    fun `zero timestamp is never`() {
        assertEquals("never", formatRelativeTime(0L, now))
    }

    @Test
    fun `under a minute is now`() {
        assertEquals("now", formatRelativeTime(now - 59_000L, now))
    }

    @Test
    fun `at the minute boundary is 1m`() {
        assertEquals("1m", formatRelativeTime(now - 60_000L, now))
    }

    @Test
    fun `five minutes ago is 5m`() {
        assertEquals("5m", formatRelativeTime(now - 5 * 60_000L, now))
    }

    @Test
    fun `at the hour boundary is 1h`() {
        assertEquals("1h", formatRelativeTime(now - 60 * 60_000L, now))
    }

    @Test
    fun `two hours ago is 2h`() {
        assertEquals("2h", formatRelativeTime(now - 2 * 60 * 60_000L, now))
    }

    @Test
    fun `at the day boundary is 1d`() {
        assertEquals("1d", formatRelativeTime(now - 24 * 60 * 60_000L, now))
    }

    @Test
    fun `three days ago is 3d`() {
        assertEquals("3d", formatRelativeTime(now - 3 * 24 * 60 * 60_000L, now))
    }
}
