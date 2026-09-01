package com.jpishimwe.syncplayer.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ContrastUtilsTest {
    @Test
    fun `scrimAlphaForContrast returns 0 for black cover and white ink`() {
        val alpha = scrimAlphaForContrast(cover = Color.Black, ink = Color.White)
        assertEquals(0f, alpha)
    }

    @Test
    fun `scrimAlphaForContrast returns high alpha for white cover and white ink`() {
        val alpha = scrimAlphaForContrast(cover = Color.White, ink = Color.White)
        // println("ALPHA: $alpha")
        assertTrue(alpha > 0.4f)
        assertTrue(alpha <= 0.82f) // maxAlpha cap
    }

    @Test
    fun `scrimAlphaForContrast is monotonic`() {
        val darkGray = Color(0xFF222222)
        val lightGray = Color(0xFFCCCCCC)
        val alphaDark = scrimAlphaForContrast(cover = darkGray, ink = Color.White)
        val alphaLight = scrimAlphaForContrast(cover = lightGray, ink = Color.White)
        assertTrue(alphaLight >= alphaDark)
    }

    @Test
    fun `scrimAlphaForContrast clears target ratio`() {
        val lightGray = Color(0xFFDDDDDD)
        val ink = Color.White
        val target = 4.5f
        val alpha = scrimAlphaForContrast(cover = lightGray, ink = ink, minRatio = target)

        // Final contrast should be >= target (within some epsilon due to bisection)
        val backdrop = lerp(lightGray, Color.Black, alpha)
        assertTrue(contrastRatio(ink, backdrop) >= target - 0.1f)
    }

    // -- relativeLuminance / contrastRatio (moved here from MiniPlayer with the helpers) --------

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
