package com.jpishimwe.syncplayer.ui.shared

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the seam geometry the three I+H detail screens (Album, Artist, Playlist) share.
 *
 * These were private copies in three files before DEBT-2 (issue #36) -- `DetailSeam.kt` had
 * extracted the seam machinery but left the numbers behind, and that sibling drift is exactly
 * what produced GRID-1 for `LetterHeader`. Now there is one definition; this test makes any
 * change to it a deliberate, test-breaking act rather than a silent divergence.
 */
class DetailSeamConstantsTest {
    @Test
    fun `seam fractions are the values taken off the artboards`() {
        assertEquals(0.618f, ARRIVAL_SEAM_FRACTION)
        assertEquals(0.221f, PINNED_SEAM_FRACTION)
    }

    @Test
    fun `surviving band is the pinned seam as a fraction of the arrival seam`() {
        assertEquals(PINNED_SEAM_FRACTION / ARRIVAL_SEAM_FRACTION, GROUND_SURVIVING_BAND_FRACTION)
    }

    @Test
    fun `the surviving band is a real sub-fraction of the ground`() {
        // Below 1f (a band, not the whole ground) and above 0f (it exists).
        assertTrue(GROUND_SURVIVING_BAND_FRACTION > 0f)
        assertTrue(GROUND_SURVIVING_BAND_FRACTION < 1f)
    }

    @Test
    fun `the straddling action block clears the 48dp touch minimum in every state`() {
        // DRIFT-4: pinned was 40dp, under the Material / accessibility-scanner minimum. It
        // animates arrival -> pinned, so both ends have to clear it.
        assertTrue(BlockHeightArrival.value >= 48f)
        assertTrue(BlockHeightPinned.value >= 48f)
    }

    @Test
    fun `the pinned block's bottom sits exactly on the seam`() {
        // Its top is locked BlockTopAboveSeam above the seam; equal pinned height means zero
        // overhang once collapsed, so it never covers the first track row. This equality is the
        // invariant that lets the pinned height grow safely.
        assertEquals(BlockTopAboveSeam.value, BlockHeightPinned.value)
    }
}
