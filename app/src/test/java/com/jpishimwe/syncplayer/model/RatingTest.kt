package com.jpishimwe.syncplayer.model

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Faves is "rated at or above a threshold" (#97) -- there is no separate favourite flag, so
 * [Rating.isInFaves] is the whole rule. These cases pin the default threshold ([Rating.GREAT])
 * and confirm a caller can supply a different one without [Rating.isInFaves] changing shape.
 */
class RatingTest {
    @Test
    fun `below the default threshold is not in Faves`() {
        listOf(Rating.NONE, Rating.POOR, Rating.FAIR, Rating.GOOD).forEach { rating ->
            assertFalse(rating.isInFaves(), "$rating should not be in Faves by default")
        }
    }

    @Test
    fun `at or above the default threshold is in Faves`() {
        listOf(Rating.GREAT, Rating.EXCELLENT).forEach { rating ->
            assertTrue(rating.isInFaves(), "$rating should be in Faves by default")
        }
    }

    @Test
    fun `a non-default threshold only admits ratings at or above it`() {
        assertFalse(Rating.GREAT.isInFaves(threshold = Rating.EXCELLENT))
        assertTrue(Rating.EXCELLENT.isInFaves(threshold = Rating.EXCELLENT))
    }

    @Test
    fun `a threshold of POOR admits every rated song but never NONE`() {
        val rated = listOf(Rating.POOR, Rating.FAIR, Rating.GOOD, Rating.GREAT, Rating.EXCELLENT)
        rated.forEach { rating ->
            assertTrue(rating.isInFaves(threshold = Rating.POOR), "$rating should be in Faves")
        }
        assertFalse(Rating.NONE.isInFaves(threshold = Rating.POOR))
    }
}
