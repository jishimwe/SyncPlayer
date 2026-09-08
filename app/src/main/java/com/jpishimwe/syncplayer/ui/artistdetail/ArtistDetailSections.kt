package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.DetailGround

// Sub-composables for ArtistDetailScreen.kt (issue #37 split): the ground, the catalog list, the
// corner blocks, the straddling play block, and the per-album row menu.

/**
 * Full width, square, fixed -- the artist photo. No disc, no circular crop, unlike the round
 * `CircularArtistImage` the library grid draws for the same artist: square is the standing
 * decision, and here it means the same hard crop the album cover gets on Album detail. Delegates
 * to [DetailGround], shared with `AlbumGround` (issue #72).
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
    DetailGround(
        artUri = artistArtUri,
        contentDescription = stringResource(R.string.cd_artist_photo, artistName),
        name = artistName,
        height = height,
        sharedElementKey = "artist_art_$artistName",
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

// ArtistCatalogList and ArtistAlbumRowMenu live in ArtistCatalogList.kt (issue #37) -- it was
// the single largest piece of this file.
