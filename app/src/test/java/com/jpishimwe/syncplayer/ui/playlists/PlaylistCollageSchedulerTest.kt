package com.jpishimwe.syncplayer.ui.playlists

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The seeded flip scheduler. Determinism is the contract: the same `playlistId` must produce the
 * same flip sequence on every device and every run, so a screenshot harness is not flaky.
 */
class PlaylistCollageSchedulerTest {
    private val pool = listOf("c5", "c6", "c7", "c8")
    private val eligible = listOf(1, 3)

    @Test
    fun `same seed produces the same sequence`() {
        val a = CollageFlipScheduler(seed = 1234L)
        val b = CollageFlipScheduler(seed = 1234L)
        repeat(20) {
            assertEquals(a.next(eligible, pool), b.next(eligible, pool))
        }
    }

    @Test
    fun `different seeds diverge`() {
        val a = CollageFlipScheduler(seed = 1L)
        val b = CollageFlipScheduler(seed = 2L)
        val seqA = (1..20).map { a.next(eligible, pool) }
        val seqB = (1..20).map { b.next(eligible, pool) }
        assertTrue(seqA != seqB)
    }

    @Test
    fun `every plan picks an eligible cell and a pooled cover`() {
        val scheduler = CollageFlipScheduler(seed = 99L)
        repeat(200) {
            val plan = scheduler.next(eligible, pool)!!
            assertTrue(plan.cellIndex in eligible)
            assertTrue(plan.incomingCover in pool)
        }
    }

    @Test
    fun `the interval stays within 4 to 6 seconds`() {
        val scheduler = CollageFlipScheduler(seed = 7L)
        repeat(200) {
            val plan = scheduler.next(eligible, pool)!!
            assertTrue(plan.nextDelayMillis in 4_000L..6_000L, "got ${plan.nextDelayMillis}")
        }
    }

    @Test
    fun `no eligible cell stalls the loop`() {
        assertNull(CollageFlipScheduler(seed = 1L).next(eligible = emptyList(), pool = pool))
    }

    @Test
    fun `an empty pool stalls the loop`() {
        assertNull(CollageFlipScheduler(seed = 1L).next(eligible = eligible, pool = emptyList()))
    }
}
