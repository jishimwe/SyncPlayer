package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.util.LruCache

/**
 * Process-wide memo of decoded widget album art, keyed by art URI + target pixel size (#128 / A9).
 *
 * [NowPlayingWidgetUpdater] pre-decodes both widget art sizes off the main thread before Glance
 * recomposes, so by the time [NowPlayingWidgetSections]'s `AlbumArt` runs its lookup is normally a
 * cache hit -- see A9 in daily-driver-roadmap.md. [getOrDecode] is also the composable's fallback
 * for a cold cache (e.g. the moment the widget is first placed): it still downsamples to the
 * requested size rather than decoding at full resolution, following the pattern `CoverSwatchCache`
 * (`NowPlayingSkin.kt`, #88) established for the same problem in Now Playing.
 */
internal object WidgetArtCache {
    private const val MAX_ENTRIES = 8
    private val cache = LruCache<String, Bitmap>(MAX_ENTRIES)

    fun getOrDecode(
        context: Context,
        uri: String,
        targetPx: Int,
    ): Bitmap? {
        val key = cacheKey(uri, targetPx)
        cache.get(key)?.let { return it }
        val decoded = decodeSampledAlbumArt(context, uri, targetPx, targetPx) ?: return null
        cache.put(key, decoded)
        return decoded
    }

    internal fun cacheKey(
        uri: String,
        targetPx: Int,
    ): String = "$uri@$targetPx"
}
