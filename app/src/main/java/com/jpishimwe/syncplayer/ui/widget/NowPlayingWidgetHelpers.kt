package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.core.net.toUri
import com.jpishimwe.syncplayer.util.logE
import java.io.InputStream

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

internal fun loadAlbumArt(
    context: Context,
    uriString: String,
): Bitmap? =
    try {
        val uri = uriString.toUri()
        val inputStream: InputStream? = context.contentResolver.openInputStream(uri)
        inputStream?.use { BitmapFactory.decodeStream(it) }
    } catch (e: Exception) {
        logE("Failed to load album art", e)
        null
    }
