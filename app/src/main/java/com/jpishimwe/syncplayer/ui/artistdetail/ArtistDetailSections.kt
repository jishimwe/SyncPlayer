package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.ActionBlock
import com.jpishimwe.syncplayer.ui.shared.BlockHeightArrival
import com.jpishimwe.syncplayer.ui.shared.BlockHeightPinned
import com.jpishimwe.syncplayer.ui.shared.BlockTopAboveSeam
import com.jpishimwe.syncplayer.ui.shared.CornerBlock
import com.jpishimwe.syncplayer.ui.shared.DetailSeamState
import com.jpishimwe.syncplayer.ui.shared.EmptyNameGround
import com.jpishimwe.syncplayer.ui.shared.GROUND_SURVIVING_BAND_FRACTION
import com.jpishimwe.syncplayer.ui.shared.seamHeight
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlin.math.roundToInt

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

/**
 * Hard-edged and anchored to the screen edge, Metro-style. CornerBlock is shared with Album and
 * Playlist detail -- see DetailSeam.kt.
 */
@Composable
internal fun ArtistDetailCornerBlocks(
    artistName: String,
    onNavigateBack: () -> Unit,
    menuExpanded: Boolean,
    onMenuExpandedChange: (Boolean) -> Unit,
    onAddAllToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().statusBarsPadding()) {
        CornerBlock(
            onClick = onNavigateBack,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
        )
        Box(Modifier.weight(1f))
        Box {
            CornerBlock(
                onClick = { onMenuExpandedChange(true) },
                icon = Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.cd_artist_options, artistName),
            )
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { onMenuExpandedChange(false) },
            ) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.menu_add_all_to_playlist)) },
                    onClick = {
                        onMenuExpandedChange(false)
                        onAddAllToPlaylist()
                    },
                )
            }
        }
    }
}

/**
 * Plays/shuffles ALL of the artist's songs regardless of which facet is showing, matching what
 * the pre-restyle ArtistSubTabHeader's shuffle/play-all already did.
 */
@Composable
internal fun ArtistDetailActionBlocks(
    artistName: String,
    accent: Color,
    onAccentColor: Color,
    seam: DetailSeamState,
    onShuffleClick: () -> Unit,
    onPlayClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val blockTopPx = with(density) { BlockTopAboveSeam.toPx() }
    val arrivalHeightPx = with(density) { BlockHeightArrival.toPx() }
    val pinnedHeightPx = with(density) { BlockHeightPinned.toPx() }
    Row(
        modifier =
            modifier
                .offset { IntOffset(0, (seam.seamPx - blockTopPx).roundToInt()) }
                .seamHeight {
                    arrivalHeightPx +
                        (pinnedHeightPx - arrivalHeightPx) * seam.collapseFraction
                },
    ) {
        ActionBlock(
            onClick = onShuffleClick,
            icon = Icons.Default.Shuffle,
            contentDescription = stringResource(R.string.cd_library_shuffle),
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        ActionBlock(
            onClick = onPlayClick,
            icon = Icons.Default.PlayArrow,
            contentDescription = stringResource(R.string.cd_play_artist, artistName),
            container = accent,
            tint = onAccentColor,
        )
    }
}
