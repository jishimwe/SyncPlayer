package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.compose.SubcomposeAsyncImage

/**
 * 2×2 grid of album art thumbnails, square, sized entirely by the caller's [modifier]
 * (task 21a — the size used to be hardcoded here, silently overriding whatever the caller
 * passed). [PlaylistItem] sizes it to match `SongItem`'s 40dp artwork, which leaves each
 * cell 20dp; if that proves illegible on a device the fix is a fallback here, not the row
 * height (task 21b).
 *
 * Accepts up to 4 album art URIs. Any missing slots show a grey background.
 * If [artUris] is empty the entire box shows a centred music note icon instead,
 * matching the single-image fallback used by SongItem.
 */
@Composable
fun PlaylistCollage(
    artUris: List<String?>,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        if (artUris.isEmpty()) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.6f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            // Pad to exactly 4 entries so index access is safe
            val cells = (artUris + listOf(null, null, null, null)).take(4)
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageCell(uri = cells[0], modifier = Modifier.weight(1f).fillMaxSize())
                    CollageCell(uri = cells[1], modifier = Modifier.weight(1f).fillMaxSize())
                }
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    CollageCell(uri = cells[2], modifier = Modifier.weight(1f).fillMaxSize())
                    CollageCell(uri = cells[3], modifier = Modifier.weight(1f).fillMaxSize())
                }
            }
        }
    }
}

@Composable
private fun CollageCell(
    uri: String?,
    modifier: Modifier = Modifier,
) {
    SubcomposeAsyncImage(
        model = uri,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        error = {
            Box(
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
}
