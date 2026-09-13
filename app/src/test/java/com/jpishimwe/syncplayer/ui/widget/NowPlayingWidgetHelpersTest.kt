package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.content.res.Resources
import android.util.DisplayMetrics
import androidx.compose.ui.unit.dp
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Covers the pure downsampling math behind #128 / A9's widget album art fix -- the part of
 * [calculateInSampleSize] and [widgetArtTargetPx] that does not need a device to verify.
 */
class NowPlayingWidgetHelpersTest {
    @Test
    fun `no downsampling when source is already smaller than the target`() {
        assertEquals(
            1,
            calculateInSampleSize(rawWidth = 50, rawHeight = 50, reqWidth = 100, reqHeight = 100),
        )
    }

    @Test
    fun `no downsampling when source exactly matches the target`() {
        assertEquals(
            1,
            calculateInSampleSize(rawWidth = 100, rawHeight = 100, reqWidth = 100, reqHeight = 100),
        )
    }

    @Test
    fun `halves once when source is roughly double the target`() {
        assertEquals(
            2,
            calculateInSampleSize(rawWidth = 200, rawHeight = 200, reqWidth = 100, reqHeight = 100),
        )
    }

    @Test
    fun `halves repeatedly for a much larger source`() {
        // A typical full-resolution album art (2000x2000) decoded for an 80dp box at ~3x density
        // (~240px) should come out sampled, not full-res -- this is the #128 defect in miniature.
        assertEquals(
            8,
            calculateInSampleSize(
                rawWidth = 2000,
                rawHeight = 2000,
                reqWidth = 240,
                reqHeight = 240,
            ),
        )
    }

    @Test
    fun `uses the more constraining dimension for non-square sources`() {
        // Width is the tighter constraint: it only tolerates sampleSize 8 (800/8=100), while
        // height alone would tolerate 16 (1600/16=100).
        assertEquals(
            8,
            calculateInSampleSize(
                rawWidth = 800,
                rawHeight = 1600,
                reqWidth = 100,
                reqHeight = 100,
            ),
        )
    }

    @Test
    fun `does not downsample when the target size is invalid`() {
        assertEquals(
            1,
            calculateInSampleSize(rawWidth = 2000, rawHeight = 2000, reqWidth = 0, reqHeight = 0),
        )
    }

    @Test
    fun `widgetArtTargetPx scales dp by the device density`() {
        val context = mockk<Context>()
        val resources = mockk<Resources>()
        val metrics = DisplayMetrics().apply { density = 2.0f }
        every { context.resources } returns resources
        every { resources.displayMetrics } returns metrics

        assertEquals(112, widgetArtTargetPx(context, 56.dp))
    }

    @Test
    fun `widgetArtTargetPx at 1x density is a pass-through`() {
        val context = mockk<Context>()
        val resources = mockk<Resources>()
        val metrics = DisplayMetrics().apply { density = 1.0f }
        every { context.resources } returns resources
        every { resources.displayMetrics } returns metrics

        assertEquals(80, widgetArtTargetPx(context, 80.dp))
    }
}
