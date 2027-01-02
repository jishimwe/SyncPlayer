package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.unit.Dp
import androidx.core.net.toUri
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logW

// Pure/utility helpers for NowPlayingWidget.kt, split out along the composable / sections /
// helpers seam MiniPlayer.kt uses (issue #37).
//
// buildSubtitle (which joined album + artist into one line) is gone as of Direction E
// (screen-refinement/widget-plan.md): the album is dropped from the widget entirely and artist is
// its own unweighted field now, so there is no longer a "subtitle" to build.

/**
 * Joins [title] and [artist] into the single headline the STANDARD breakpoint draws.
 *
 * Decision 4 originally gave the title `defaultWeight()` and left the artist unweighted so the
 * artist "can never be pushed out". Glance compiles that to a LinearLayout whose unweighted child
 * is measured at `wrap_content` FIRST, up to the whole row, so a four-name credit took the entire
 * line and the title rendered as a bare ellipsis (widget-plan.md, W3). One string cannot do that
 * to itself: truncation is character-level from the end, so the title always leads and the artist
 * is what degrades. [format] is `R.string.widget_title_artist`; it is passed in rather than read
 * here so this stays pure and testable off-device.
 */
internal fun joinTitleAndArtist(
    format: String,
    title: String,
    artist: String?,
): String = if (artist.isNullOrBlank()) title else String.format(format, title, artist)

/** Converts a widget art [size] to the pixel size to decode/cache it at, on this device density. */
internal fun widgetArtTargetPx(
    context: Context,
    size: Dp,
): Int = (size.value * context.resources.displayMetrics.density).toInt()

/**
 * The `inSampleSize` BitmapFactory needs so a decode comes out no smaller than [reqWidth] x
 * [reqHeight] -- the standard power-of-two halving from the Android docs. Kept pure and
 * independent of `BitmapFactory.Options` itself so it is unit-testable without a device
 * (#128 / A9).
 */
internal fun calculateInSampleSize(
    rawWidth: Int,
    rawHeight: Int,
    reqWidth: Int,
    reqHeight: Int,
): Int {
    var inSampleSize = 1
    if (reqWidth <= 0 || reqHeight <= 0) return inSampleSize
    if (rawHeight > reqHeight || rawWidth > reqWidth) {
        val halfHeight = rawHeight / 2
        val halfWidth = rawWidth / 2
        while (halfHeight / inSampleSize >= reqHeight && halfWidth / inSampleSize >= reqWidth) {
            inSampleSize *= 2
        }
    }
    return inSampleSize
}

/**
 * Decodes [uriString] downsampled to roughly [reqWidth] x [reqHeight] pixels instead of at full
 * resolution (#128 / A9): a bounds-only pass first reads the source dimensions, then the real
 * decode uses [calculateInSampleSize] so a 56dp/80dp widget box never pulls in a multi-megapixel
 * bitmap just to shrink it -- which also keeps the result well under the RemoteViews Binder
 * transaction limit.
 */
internal fun decodeSampledAlbumArt(
    context: Context,
    uriString: String,
    reqWidth: Int,
    reqHeight: Int,
): Bitmap? =
    try {
        val uri = uriString.toUri()
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        val options =
            BitmapFactory.Options().apply {
                inSampleSize =
                    calculateInSampleSize(bounds.outWidth, bounds.outHeight, reqWidth, reqHeight)
            }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, options)
        }
    } catch (e: Exception) {
        // No stack: a track with no cover is not an error.
        logW(LogTag.WIDGET, "No album art: ${e.javaClass.simpleName}")
        null
    }
