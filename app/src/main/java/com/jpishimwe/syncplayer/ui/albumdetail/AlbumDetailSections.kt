package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.SongMenuOverflow
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.shared.EmptyNameGround
import com.jpishimwe.syncplayer.ui.shared.GROUND_SURVIVING_BAND_FRACTION
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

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
