package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.core.net.toUri
import com.jpishimwe.syncplayer.util.logE

// Pure/utility helpers for NowPlayingWidget.kt, split out along the composable / sections /
// helpers seam MiniPlayer.kt uses (issue #37).

internal fun buildSubtitle(
    album: String?,
    artist: String?,
): String? {
    val parts =
        listOfNotNull(
            album?.takeIf { it.isNotBlank() },
            artist?.takeIf { it.isNotBlank() },
        )
    return parts.joinToString(" · ").takeIf { it.isNotEmpty() }
}

/**
 * Process-wide memo of decoded widget art, keyed by URI + target size.
 *
 * [NowPlayingWidgetUpdater] pre-decodes both sizes off the main thread before triggering
 * recomposition, so by the time [AlbumArt] runs this is normally a cache hit -- see A9 in
 * daily-driver-roadmap.md. The size is part of the key because [SizeMode.Responsive] composes
 * the compact and expanded layouts independently, each wanting a different target size from the
 * same source URI.
 */
private const val MAX_CACHED_ART = 8
private val widgetArtCache = LruCache<String, Bitmap>(MAX_CACHED_ART)

private fun cacheKey(
    uriString: String,
    targetSizePx: Int,
) = "$uriString@$targetSizePx"

/**
 * Decodes [uriString] downsampled to roughly [targetSizePx] on its longer side, caching the
 * result. Falls back to decoding synchronously (rather than returning null) on a cache miss, so
 * a cold cache still shows art -- just without the off-main-thread guarantee that a
 * [NowPlayingWidgetUpdater] pre-warm gives.
 */
internal fun loadAlbumArt(
    context: Context,
    uriString: String,
    targetSizePx: Int,
): Bitmap? {
    val key = cacheKey(uriString, targetSizePx)
    widgetArtCache.get(key)?.let { return it }
    return decodeSampledBitmap(
        context,
        uriString,
        targetSizePx,
    )?.also { widgetArtCache.put(key, it) }
}

private fun decodeSampledBitmap(
    context: Context,
    uriString: String,
    targetSizePx: Int,
): Bitmap? =
    try {
        val uri = uriString.toUri()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver
            .openInputStream(
                uri,
            )?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val options =
            BitmapFactory.Options().apply {
                inSampleSize =
                    sampleSizeFor(bounds, targetSizePx)
            }
        context.contentResolver
            .openInputStream(
                uri,
            )?.use { BitmapFactory.decodeStream(it, null, options) }
    } catch (e: Exception) {
        logE("Failed to load album art", e)
        null
    }

private fun sampleSizeFor(
    bounds: BitmapFactory.Options,
    targetSizePx: Int,
): Int {
    var sampleSize = 1
    var height = bounds.outHeight
    var width = bounds.outWidth
    while (height / 2 >= targetSizePx && width / 2 >= targetSizePx) {
        height /= 2
        width /= 2
        sampleSize *= 2
    }
    return sampleSize
}
