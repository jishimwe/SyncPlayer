package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/** Default portrait diameter -- component geometry, not a spacing gap (task 27c). */
private val DefaultImageSize = 56.dp

/**
 * Circular artist image. Falls back to a Person icon on a surface-variant
 * background when [imageUri] is null or fails to load.
 *
 * [size] defaults to 56dp — callers can override for list vs. detail contexts.
 *
 * The playing ring and shadow this component used to draw itself (a
 * `gradientBorderStroke` plus `.shadow`) were the last in-scope
 * `gradientBorderStroke` call site in the library -- both a border and an
 * elevation, which §Visual specification removes. [ArtistItem] now marks the
 * playing tile the way `SongItem` and `AlbumGridItem` do: an accent name plus
 * a [NowPlayingGlyph] badge over the artwork (task 25d).
 */
@Composable
fun CircularArtistImage(
    imageUri: String?,
    artistName: String,
    modifier: Modifier = Modifier,
    size: Dp = DefaultImageSize,
) {
    SubcomposeAsyncImage(
        model = imageUri,
        contentDescription = "Artist image for $artistName",
        contentScale = ContentScale.Crop,
        modifier = modifier.size(size).clip(CircleShape),
        error = {
            Box(
                modifier =
                    Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(size * 0.55f),
                )
            }
        },
        loading = {
            Box(
                modifier =
                    Modifier
                        .size(size)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
            )
        },
    )
}

/** Preview-only override, larger than the default so detail-style usage is visible. */
private val PreviewImageSize = 96.dp

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun CircularArtistImagePreview() {
    SyncPlayerTheme(darkTheme = true) {
        CircularArtistImage(
            imageUri = "android.resource://com.jpishimwe.syncplayer/${R.drawable.artist_art}",
            artistName = "The Weeknd",
            size = PreviewImageSize,
            modifier = Modifier.padding(Spacing.lg),
        )
    }
}
