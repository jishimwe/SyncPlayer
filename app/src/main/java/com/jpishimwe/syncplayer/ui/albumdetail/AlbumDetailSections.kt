package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.SongMenuOverflow
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.shared.DetailGround

// Sub-composables for AlbumDetailScreen.kt (issue #37 split): the ground, the track list, the
// corner blocks, and the straddling play block.

/**
 * Full width, square, fixed. Nothing is written on it -- every glyph gets its own hard block.
 * Delegates to [DetailGround], shared with `ArtistGround` (issue #72): the shared-element key is
 * `null` (opting the transition out) when `albumId == 0L`, the one thing that differs from Artist
 * beyond the content description and fallback name.
 */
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
    DetailGround(
        artUri = albumArtUri,
        contentDescription = stringResource(R.string.cd_album_art, albumName),
        name = albumName,
        height = height,
        sharedElementKey = if (albumId != 0L) "album_art_$albumId" else null,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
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
