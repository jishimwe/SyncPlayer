package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.EmptyNameGround
import com.jpishimwe.syncplayer.ui.shared.GROUND_SURVIVING_BAND_FRACTION
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

// Sub-composables for ArtistDetailScreen.kt (issue #37 split): the ground, the catalog list, the
// corner blocks, the straddling play block, and the per-album row menu.

/**
 * Full width, square, fixed -- the artist photo. No disc, no circular crop, unlike the round
 * `CircularArtistImage` the library grid draws for the same artist: square is the standing
 * decision, and here it means the same hard crop the album cover gets on Album detail.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun ArtistGround(
    artistArtUri: String?,
    artistName: String,
    height: Dp,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val shared =
        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = "artist_art_$artistName"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> MotionTokens.SharedElementBoundsSpec },
                )
            }
        } else {
            Modifier
        }

    SubcomposeAsyncImage(
        model = artistArtUri,
        contentDescription = stringResource(R.string.cd_artist_photo, artistName),
        contentScale = ContentScale.Crop,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds()
                .then(shared),
        // No photo and no cover to coalesce to (the edge case `SongDao`'s query rarely hits): the
        // ground becomes the artist name as texture, inside the surviving band. See
        // `EmptyNameGround`.
        error = {
            EmptyNameGround(
                name = artistName,
                modifier = Modifier.fillMaxSize(),
                survivingBandFraction = GROUND_SURVIVING_BAND_FRACTION,
            )
        },
    )
}

// ArtistCatalogList and ArtistAlbumRowMenu live in ArtistCatalogList.kt (issue #37) -- it was
// the single largest piece of this file.
