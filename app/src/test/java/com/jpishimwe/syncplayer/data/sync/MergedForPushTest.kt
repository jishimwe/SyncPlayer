package com.jpishimwe.syncplayer.data.sync

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** #233: files with the same tags share a song document, so a push sends them as one song. */
class MergedForPushTest {
    private val first = hygieneSong(1)
    private val last = hygieneSong(2)

    @Test
    fun `plays, last play and clock are the highest of all rows`() {
        val merged =
            listOf(
                first.copy(playCount = 7, lastPlayed = 100L, lastModified = 100L),
                last.copy(playCount = 3, lastPlayed = 200L, lastModified = 200L),
            ).mergedForPush()

        assertEquals(7, merged.playCount)
        assertEquals(200L, merged.lastPlayed)
        assertEquals(200L, merged.lastModified)
    }

    @Test
    fun `the newest rating wins, whichever row holds it`() {
        val older = first.copy(rating = 2, lastModified = 100L)
        val newer = last.copy(rating = 5, lastModified = 200L)

        assertEquals(5, listOf(older, newer).mergedForPush().rating)
        assertEquals(5, listOf(newer, older).mergedForPush().rating)
    }

    @Test
    fun `an unrated row played later does not erase the rating`() {
        val played = first.copy(playCount = 1, lastModified = 200L)
        val rated = last.copy(rating = 5, lastModified = 100L)

        val merged = listOf(played, rated).mergedForPush()

        assertEquals(5, merged.rating)
        assertEquals(200L, merged.lastModified)
    }

    @Test
    fun `a rating without a clock is not lost to an unrated row`() {
        assertEquals(5, listOf(first.copy(rating = 5), last).mergedForPush().rating)
    }

    @Test
    fun `clearing the rating of the last row is kept`() {
        val rated = first.copy(rating = 5, lastModified = 100L)
        val cleared = last.copy(rating = 0, lastModified = 200L)

        assertEquals(0, listOf(rated, cleared).mergedForPush().rating)
    }

    @Test
    fun `the hidden flag follows its own clock`() {
        val hidden = first.copy(hiddenAt = 300L, hiddenModifiedAt = 300L)
        val shown = last.copy(hiddenAt = 0L, hiddenModifiedAt = 100L, lastModified = 900L)

        val merged = listOf(hidden, shown).mergedForPush()

        assertEquals(300L, merged.hiddenAt)
        assertEquals(300L, merged.hiddenModifiedAt)
    }
}
