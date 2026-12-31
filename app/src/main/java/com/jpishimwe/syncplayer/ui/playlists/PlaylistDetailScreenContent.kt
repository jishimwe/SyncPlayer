package com.jpishimwe.syncplayer.ui.playlists

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.PlaylistOccurrenceMove
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongBatchActions
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.SongSelectionScaffold
import com.jpishimwe.syncplayer.ui.selection.rememberSelectionState
import com.jpishimwe.syncplayer.ui.shared.DetailActionBlocks
import com.jpishimwe.syncplayer.ui.shared.DetailSeamScaffold
import sh.calvin.reorderable.rememberReorderableLazyListState

/**
 * Direction I+H -- fixed ground, travelling seam. Same vocabulary as `AlbumDetailScreenContent` and
 * `ArtistDetailScreenContent`, reused rather than re-derived: read Album detail's kdoc for the
 * shared mechanics (the seam, the straddling play block, the corner blocks). What differs here
 * follows from what a playlist is:
 *
 * - **It has no cover in the data.** `Playlist` is `(id, name, createdAt, songCount,
 *   totalDuration)` and `PlaylistEntity` adds only sync fields -- there is no art column anywhere.
 *   So the ground has to be invented; this first wave uses the name-as-ground field that Album and
 *   Artist detail fall back to when they have no cover, and later waves build the collage over it.
 * - **It carries one more action.** Add-songs joins the overflow at `TopEnd`; only the back block
 *   sits at `TopStart`.
 * - **It is the only detail screen you edit.** The list stays a reorderable `SongItem` list with
 *   its drag handle, exactly as before -- the seam rebuild is around it, not through it.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PlaylistDetailScreenContent(
    playlistId: Long,
    playlistName: String,
    playlistSongs: List<Song>,
    allSongs: List<Song>,
    onSongClick: (index: Int) -> Unit,
    onShuffleClick: () -> Unit,
    onPlayAllClick: () -> Unit,
    onRemoveSong: (songId: Long) -> Unit,
    onRemoveSongs: (songIds: List<Long>) -> Unit,
    onReorderSongs: (orderedSongsIds: List<Long>) -> Unit,
    onAddSongs: (songIds: List<Long>) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    currentSongId: Long? = null,
    onExportPlaylist: (() -> Unit)? = null,
    // Select mode's verbs, and the per-row menu's (list-row plan sections 6 and 7). Remove is
    // wired here, from [onRemoveSongs] -- the one list-specific verb.
    batchActions: SongBatchActions = SongBatchActions(),
    onPlayNext: (Song) -> Unit = {},
    onAddToQueue: (Song) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
    onNavigateToAlbum: (AlbumKey) -> Unit = {},
    onNavigateToArtist: (String) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    occurrenceIds: List<String> = emptyList(),
    onReorderOccurrence: ((PlaylistOccurrenceMove, List<Long>) -> Unit)? = null,
) {
    var showSongPicker by rememberSaveable { mutableStateOf(false) }
    var overflowExpanded by rememberSaveable { mutableStateOf(false) }

    val lazyListState = rememberLazyListState()

    val reorderableLazyListState =
        rememberReorderableLazyListState(lazyListState) { from, to ->
            if (from.index in playlistSongs.indices && to.index in playlistSongs.indices) {
                val songOrder = playlistSongs.map { it.id }.toMutableList()
                songOrder.add(to.index, songOrder.removeAt(from.index))
                if (onReorderOccurrence != null && occurrenceIds.size == songOrder.size) {
                    val order = occurrenceIds.toMutableList()
                    val moved = order.removeAt(from.index)
                    order.add(to.index, moved)
                    onReorderOccurrence(
                        PlaylistOccurrenceMove(
                            moved,
                            order.getOrNull(to.index - 1),
                            order.getOrNull(
                                to.index + 1,
                            ),
                        ),
                        songOrder,
                    )
                } else {
                    onReorderSongs(songOrder)
                }
            }
        }

    val totalDuration = remember(playlistSongs) { playlistSongs.sumOf { it.duration } }
    val selection = rememberSelectionState<Long>()
    // A removal changes the list under the selection; drop ticks whose row is gone.
    LaunchedEffect(playlistSongs) { selection.retainOnly(playlistSongs.map { it.id }) }
    val menu =
        remember(
            onPlayNext,
            onAddToQueue,
            onShowDetails,
            onNavigateToAlbum,
            onNavigateToArtist,
            batchActions,
        ) {
            SongMenu(
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = batchActions.onAddToPlaylist,
                onGoToAlbum = onNavigateToAlbum,
                onGoToArtist = onNavigateToArtist,
                onShowDetails = onShowDetails,
                onRemove = { onRemoveSong(it.id) },
            )
        }
    val selectionActions =
        SongBatchActions(
            onPlay = batchActions.onPlay,
            onPlayNext = batchActions.onPlayNext,
            onAddToQueue = batchActions.onAddToQueue,
            onAddToPlaylist = batchActions.onAddToPlaylist,
            onRate = batchActions.onRate,
            onRemove = { songs -> onRemoveSongs(songs.map { it.id }) },
        )

    SongSelectionScaffold(
        songs = playlistSongs,
        selection = selection,
        actions = selectionActions,
        modifier = modifier,
    ) {
        DetailSeamScaffold(
            lazyListState = lazyListState,
            modifier = Modifier.fillMaxSize(),
            ground = { height, collapseFraction ->
                PlaylistDetailGround(
                    playlistId = playlistId,
                    playlistName = playlistName,
                    playlistSongs = playlistSongs,
                    height = height,
                    collapseFraction = collapseFraction,
                    // The mosaic knows nothing about the list beyond this one predicate: flips run
                    // only while the user is not scrolling, dragging a row, or picking songs.
                    isAtRest = {
                        !lazyListState.isScrollInProgress &&
                            !reorderableLazyListState.isAnyItemDragging &&
                            !showSongPicker
                    },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            },
            header = { collapseFraction ->
                PlaylistSeamHeader(
                    playlistName = playlistName,
                    songCount = playlistSongs.size,
                    totalDurationMs = totalDuration,
                    collapseFraction = collapseFraction,
                )
            },
            cornerBlocks = { blockModifier ->
                PlaylistDetailCornerBlocks(
                    playlistName = playlistName,
                    onNavigateBack = onNavigateBack,
                    onAddSongsClick = { showSongPicker = true },
                    onExportPlaylist = onExportPlaylist,
                    overflowExpanded = overflowExpanded,
                    onOverflowExpandedChange = { overflowExpanded = it },
                    modifier = blockModifier,
                )
            },
            actionBlocks = { seam, accent, onAccentColor, blockModifier ->
                if (playlistSongs.isNotEmpty()) {
                    DetailActionBlocks(
                        playContentDescription =
                            stringResource(R.string.cd_play_playlist, playlistName),
                        accent = accent,
                        onAccentColor = onAccentColor,
                        seam = seam,
                        onShuffleClick = onShuffleClick,
                        onPlayClick = onPlayAllClick,
                        modifier = blockModifier,
                    )
                }
            },
        ) {
            if (playlistSongs.isEmpty()) {
                PlaylistEmptyPanel(
                    onAddSongs = { showSongPicker = true },
                    isPlayerVisible = currentSongId != null,
                )
            } else {
                PlaylistDetailSongList(
                    playlistSongs = playlistSongs,
                    occurrenceIds = occurrenceIds,
                    currentSongId = currentSongId,
                    lazyListState = lazyListState,
                    reorderableLazyListState = reorderableLazyListState,
                    onSongClick = onSongClick,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    menu = menu,
                    selection = selection,
                )
            }
        }
    }

    // Song picker outside the scaffold -- same position as before.
    if (showSongPicker) {
        SongPickerSheet(
            allSongs = allSongs,
            selectedSongs = playlistSongs,
            onDismiss = { showSongPicker = false },
            onAddSongs = onAddSongs,
            onRemoveSongs = onRemoveSongs,
        )
    }
}
