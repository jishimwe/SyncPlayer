package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.graphics.Bitmap
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

/**
 * W6 (widget-plan.md, audit pass 2). Plenty of tracks carry an `artworkUri` whose MediaStore
 * albumart row does not resolve -- `java.io.FileNotFoundException: No album art found`, observed on
 * two of a handful of tracks in one run on device. [WidgetArtCache] only memoised *successes*, so
 * each of those re-ran a failing ContentResolver open on every widget update: once in
 * [NowPlayingWidgetUpdater]'s pre-warm and once more inside `AlbumArt`, the second on Glance's
 * composition thread -- the very path #128 / A9 moved decoding off.
 */
private const val HELPERS = "com.jpishimwe.syncplayer.ui.widget.NowPlayingWidgetHelpersKt"

class WidgetArtCacheMissTest {
    private val context = mockk<Context>(relaxed = true)

    @BeforeEach
    fun setUp() {
        // The cache is a process-wide object, so it outlives a single test.
        WidgetArtCache.clear()
        mockkStatic(HELPERS)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(HELPERS)
        WidgetArtCache.clear()
    }

    @Test
    fun `a failing decode is attempted once, not on every lookup`() {
        every { decodeSampledAlbumArt(any(), any(), any(), any()) } returns null

        repeat(5) {
            assertNull(WidgetArtCache.getOrDecode(context, "content://missing/art", 301))
        }

        verify(exactly = 1) { decodeSampledAlbumArt(any(), any(), any(), any()) }
    }

    @Test
    fun `a miss is remembered per uri, not for every uri`() {
        every { decodeSampledAlbumArt(any(), "content://missing/art", any(), any()) } returns null
        val bitmap = mockk<Bitmap>()
        every { decodeSampledAlbumArt(any(), "content://present/art", any(), any()) } returns bitmap

        assertNull(WidgetArtCache.getOrDecode(context, "content://missing/art", 301))
        assertSame(bitmap, WidgetArtCache.getOrDecode(context, "content://present/art", 301))
    }

    @Test
    fun `a successful decode is still memoised`() {
        val bitmap = mockk<Bitmap>()
        every { decodeSampledAlbumArt(any(), any(), any(), any()) } returns bitmap

        repeat(3) {
            assertSame(bitmap, WidgetArtCache.getOrDecode(context, "content://art", 301))
        }

        verify(exactly = 1) { decodeSampledAlbumArt(any(), any(), any(), any()) }
    }

    @Test
    fun `the same uri at a different target size is decoded again`() {
        val bitmap = mockk<Bitmap>()
        every { decodeSampledAlbumArt(any(), any(), any(), any()) } returns bitmap

        WidgetArtCache.getOrDecode(context, "content://art", 301)
        WidgetArtCache.getOrDecode(context, "content://art", 196)

        verify(exactly = 2) { decodeSampledAlbumArt(any(), any(), any(), any()) }
    }
}
