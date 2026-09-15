package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.graphics.Bitmap

/**
 * Process-wide memo of decoded widget album art, keyed by art URI + target pixel size (#128 / A9).
 *
 * [NowPlayingWidgetUpdater] pre-decodes the widget art size off the main thread before Glance
 * recomposes, so by the time [NowPlayingWidgetSections]'s `AlbumArt` runs its lookup is normally a
 * cache hit -- see A9 in daily-driver-roadmap.md. [getOrDecode] is also the composable's fallback
 * for a cold cache (e.g. the moment the widget is first placed): it still downsamples to the
 * requested size rather than decoding at full resolution, following the pattern `CoverSwatchCache`
 * (`NowPlayingSkin.kt`, #88) established for the same problem in Now Playing.
 *
 * **Misses are memoised too** (widget-plan.md, W6). Plenty of tracks carry an `artworkUri` whose
 * MediaStore albumart row does not resolve -- `java.io.FileNotFoundException: No album art found`,
 * two of a handful of tracks in one run on device. Only successes used to be remembered, so each of
 * those re-ran a failing ContentResolver open on *every* widget update: once in the updater's
 * pre-warm and once more inside `AlbumArt`, the second on Glance's composition thread, which is the
 * exact path A9 moved decoding off. A remembered miss costs one map entry and is forgotten on
 * process death -- which is also when art newly added to the library gets its next chance.
 */
internal object WidgetArtCache {
    private const val MAX_ENTRIES = 8

    // A plain LinkedHashMap in access order, not android.util.LruCache: this is the same eviction
    // LruCache implements internally, minus the Android dependency, so the cache's behaviour --
    // including the miss memo above -- is reachable from a JVM unit test. A9's fix needed the same
    // treatment for the same reason (27bf771). Synchronised because getOrDecode is called from the
    // updater's IO dispatcher and from Glance's composition thread, which is the thread safety
    // LruCache was providing.
    private class Lru<V : Any> : LinkedHashMap<String, V>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, V>?): Boolean =
            size > MAX_ENTRIES
    }

    private val cache = Lru<Bitmap>()
    private val misses = Lru<Boolean>()

    @Synchronized
    fun getOrDecode(
        context: Context,
        uri: String,
        targetPx: Int,
    ): Bitmap? {
        val key = cacheKey(uri, targetPx)
        cache[key]?.let { return it }
        if (misses.containsKey(key)) return null
        val decoded = decodeSampledAlbumArt(context, uri, targetPx, targetPx)
        if (decoded == null) {
            misses[key] = true
            return null
        }
        cache[key] = decoded
        return decoded
    }

    /** Test seam: the caches are process-wide, so a test that fills them must be able to reset. */
    @Synchronized
    internal fun clear() {
        cache.clear()
        misses.clear()
    }

    internal fun cacheKey(
        uri: String,
        targetPx: Int,
    ): String = "$uri@$targetPx"
}
