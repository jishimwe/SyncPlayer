package com.jpishimwe.syncplayer.ui.components

import androidx.compose.ui.graphics.Color
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The luminance / contrast primitives lifted out of `MiniPlayer.kt` so `LibraryTile` and the
 * mini-player seam can share them.
 */
class ContrastUtilsTest {
    @Test
    fun `relativeLuminance is 0 for black and 1 for white`() {
        assertEquals(0f, relativeLuminance(Color.Black), 1e-4f)
        assertEquals(1f, relativeLuminance(Color.White), 1e-4f)
    }

    @Test
    fun `relativeLuminance is monotonic in grey level`() {
        val lums =
            listOf(0.1f, 0.3f, 0.5f, 0.7f, 0.9f)
                .map { relativeLuminance(Color(red = it, green = it, blue = it)) }
        assertTrue(lums.zipWithNext().all { (lo, hi) -> hi > lo })
    }

    @Test
    fun `contrastRatio of black on white is the WCAG maximum 21`() {
        assertEquals(21f, contrastRatio(Color.Black, Color.White), 0.05f)
    }

    @Test
    fun `contrastRatio is symmetric and at least 1`() {
        val a = Color(0xFF3355AA)
        val b = Color(0xFFEEDDCC)
        assertEquals(contrastRatio(a, b), contrastRatio(b, a), 1e-4f)
        assertTrue(contrastRatio(a, a) >= 1f)
    }

    @Test
    fun `seamFillForContrast leaves a fill that already clears the ratio untouched`() {
        val track = Color(0xFF1A1A1A)
        val bright = Color.White
        assertEquals(bright, seamFillForContrast(bright, track, toward = Color.White))
    }

    @Test
    fun `seamFillForContrast lifts a low-contrast fill until it clears the ratio`() {
        val track = Color(0xFF2A2A2A)
        val faint = Color(0xFF333333)
        val lifted = seamFillForContrast(faint, track, toward = Color.White)
        assertTrue(contrastRatio(lifted, track) >= SEAM_MIN_CONTRAST - 0.05f)
    }
}
