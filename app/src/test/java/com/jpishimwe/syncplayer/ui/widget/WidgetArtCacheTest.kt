package com.jpishimwe.syncplayer.ui.widget

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/**
 * Covers [WidgetArtCache.cacheKey], the part of the #128 / A9 art cache that does not need a
 * device or a real [android.graphics.Bitmap] to verify: distinct (uri, size) pairs must not
 * collide, since a play/pause toggle relying on a cache hit for the *same* track would otherwise
 * risk serving art decoded for the wrong widget size.
 */
class WidgetArtCacheTest {
    @Test
    fun `same uri and size produce the same key`() {
        assertEquals(
            WidgetArtCache.cacheKey("content://media/art/1", 112),
            WidgetArtCache.cacheKey("content://media/art/1", 112),
        )
    }

    @Test
    fun `same uri at different target sizes produce different keys`() {
        assertNotEquals(
            WidgetArtCache.cacheKey("content://media/art/1", 112),
            WidgetArtCache.cacheKey("content://media/art/1", 240),
        )
    }

    @Test
    fun `different uris at the same target size produce different keys`() {
        assertNotEquals(
            WidgetArtCache.cacheKey("content://media/art/1", 112),
            WidgetArtCache.cacheKey("content://media/art/2", 112),
        )
    }
}
