package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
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
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.SongMenuOverflow
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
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

// Sub-composables for AlbumDetailScreen.kt (issue #37 split): the ground, the track list, the
// corner blocks, and the straddling play block.

/** Full width, square, fixed. Nothing is written on it -- every glyph gets its own hard block. */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AlbumGround(
    albumArtUri: String?,
    albumName: String,
    albumId: Long,
    height: Dp,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val shared =
        if (sharedTransitionScope != null && animatedVisibilityScope != null && albumId != 0L) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = "album_art_" + albumId),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> MotionTokens.SharedElementBoundsSpec },
                )
            }
        } else {
            Modifier
        }

    SubcomposeAsyncImage(
        model = albumArtUri,
        contentDescription = stringResource(R.string.cd_album_art, albumName),
        contentScale = ContentScale.Crop,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .clipToBounds()
                .then(shared),
        // No cover: the ground becomes the album name as texture. Inside the surviving band so it
        // stays legible once the seam pins. See `EmptyNameGround`.
        error = {
            EmptyNameGround(
                name = albumName,
                modifier = Modifier.fillMaxSize(),
                survivingBandFraction = GROUND_SURVIVING_BAND_FRACTION,
            )
        },
    )
}

/**
 * The track list. `currentSongId`/`isPlayerVisible` are null/false exactly when
 * `playerUiState.currentSong` is (AlbumDetailScreen), the same condition NavGraph.kt gates the
 * mini player's presence on.
 */
@Composable
internal fun AlbumTrackList(
    songs: List<Song>,
    currentSongId: Long?,
    showTrackNumbers: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    lazyListState: LazyListState,
    isPlayerVisible: Boolean,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding =
            PaddingValues(
                bottom = rememberMiniPlayerInset(isPlayerVisible = isPlayerVisible),
            ),
    ) {
        itemsIndexed(songs, key = { _, s -> "song_" + s.id }) { index, song ->
            AlbumTrackRow(
                song = song,
                isPlaying = song.id == currentSongId,
                onClick = { onSongClick(songs, index) },
                showTrackNumber = showTrackNumbers,
                trailing = {
                    SongMenuOverflow(
                        actions =
                            listOf(
                                SongMenuAction.PlayNext,
                                SongMenuAction.AddToQueue,
                                SongMenuAction.AddToPlaylist,
                                SongMenuAction.GoToArtist,
                            ),
                        onAction = { action ->
                            when (action) {
                                SongMenuAction.PlayNext -> onPlayNext(song)
                                SongMenuAction.AddToQueue -> onAddToQueue(song)
                                SongMenuAction.GoToArtist -> onNavigateToArtist(song.artist)
                                SongMenuAction.AddToPlaylist ->
                                    onAddToPlaylist(listOf(song.id))
                                else -> {}
                            }
                        },
                    )
                },
            )
        }
    }
}

/**
 * Hard-edged and anchored to the screen edge, Metro-style. The block is 52dp wide with a
 * centred 20dp glyph, so the glyph's centre lands within 2dp of the 16dp spine's.
 */
@Composable
internal fun AlbumDetailCornerBlocks(
    albumName: String,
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
                contentDescription = stringResource(R.string.cd_album_options, albumName),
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
 * Its top edge is locked BlockTopAboveSeam above the seam, so only its height changes and its
 * overhang below the seam shrinks to zero as it pins -- which is what stops it covering the first
 * track row once collapsed.
 *
 * Opaque surfaceContainerHigh, not the corner blocks' near-black scrim. This block straddles the
 * seam, so it has to read against THREE grounds and it is the only element that does: arbitrary
 * artwork above, the near-black panel below, and -- on a coverless album -- the surfaceVariant
 * field. The scrim as drawn was the panel's own colour and vanished the moment it crossed;
 * surfaceVariant then vanished into the coverless field instead. This tone clears all three.
 */
@Composable
internal fun AlbumDetailActionBlocks(
    albumName: String,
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
            contentDescription = stringResource(R.string.cd_play_album, albumName),
            container = accent,
            tint = onAccentColor,
        )
    }
}
