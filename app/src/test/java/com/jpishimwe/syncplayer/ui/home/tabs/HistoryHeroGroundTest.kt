package com.jpishimwe.syncplayer.ui.home.tabs

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The pure "did a play land" signal the History hero's flip is driven by -- everything about
 * whether and how the mosaic animates lives in the composable, but this comparison is the one
 * piece worth testing in isolation, per the plan doc's "no new query, no new event bus" claim.
 */
class HistoryHeroGroundTest {
    private fun song(id: Long) =
        Song(
            id = id,
            title = "t$id",
            artist = "a$id",
            albumArtist = "a$id",
            album = "al$id",
            albumId = id,
            duration = 1000L,
            trackNumber = 1,
            year = 2020,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = "art$id",
        )

    @Test
    fun `a new leading song is a play landing`() {
        val previous = listOf(song(1), song(2))
        val current = listOf(song(3), song(1), song(2))
        assertTrue(newPlayLanded(previous, current))
    }

    @Test
    fun `the same leading song is not a play landing`() {
        val previous = listOf(song(1), song(2))
        val current = listOf(song(1), song(2), song(3))
        assertFalse(newPlayLanded(previous, current))
    }

    @Test
    fun `identical lists are not a play landing`() {
        val list = listOf(song(1), song(2))
        assertFalse(newPlayLanded(list, list))
    }

    @Test
    fun `an empty previous list with a non-empty current list is a play landing`() {
        assertTrue(newPlayLanded(emptyList(), listOf(song(1))))
    }

    @Test
    fun `an empty current list is never a play landing`() {
        assertFalse(newPlayLanded(listOf(song(1)), emptyList()))
    }

    @Test
    fun `two empty lists are not a play landing`() {
        assertFalse(newPlayLanded(emptyList(), emptyList()))
    }

    @Test
    fun `a reordering that keeps the same leader is not a play landing`() {
        // The rest of the list changing order (e.g. a re-ranked recency tail) must not itself
        // read as a new play -- only the leading id matters.
        val previous = listOf(song(1), song(2), song(3))
        val current = listOf(song(1), song(3), song(2))
        assertFalse(newPlayLanded(previous, current))
    }

    // -- Hero mosaic geometry (DRIFT-5, issue #33) ---------------------------------------------
    //
    // The three cell fractions are the drawn spec of Synthesis.dc.html (A 216x248, B 144x150,
    // C 144x98 in a 360x248 hero). The audit re-measured the build and found the lead-cell
    // divide at 864/1440px = 0.600 and the A:BC width ratio at 1.500; these pin both so a future
    // edit to the mosaic can't drift off the drawing silently. A screenshot test would be the
    // honest place for this, but none exists (see library-restyle-design.md), so the ratios are
    // pinned where they can be -- the constants themselves.

    @Test
    fun `the lead cell divides the hero width at 0_600`() {
        assertEquals(0.600f, CELL_A_WIDTH_FRACTION, 0.0005f)
    }

    @Test
    fun `the lead cell is 1_5x the width of the stacked column, not 2x`() {
        val stackedColumnWidthFraction = 1f - CELL_A_WIDTH_FRACTION
        assertEquals(1.500f, CELL_A_WIDTH_FRACTION / stackedColumnWidthFraction, 0.0005f)
    }

    @Test
    fun `the two stacked cells fill the hero height exactly`() {
        // 150/248 + 98/248. Because they sum to 1, the lead cell's 1.5x width advantage is also
        // its area advantage over B + C combined -- the drawing's real ratio, which the plan
        // doc's prose rounds to "twice the other two's combined area".
        assertEquals(1f, CELL_B_HEIGHT_FRACTION + CELL_C_HEIGHT_FRACTION, 0.0005f)
    }
}
