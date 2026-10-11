package com.jpishimwe.syncplayer.ui.playlists

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongBatchActions
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.SongSelectionScaffold
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.selection.rememberSelectionState
import com.jpishimwe.syncplayer.ui.shared.DetailActionBlocks
import com.jpishimwe.syncplayer.ui.shared.DetailSeamScaffold
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import sh.calvin.reorderable.rememberReorderableLazyListState

// -- Proportions -----------------------------------------------------------------
//
// The seam geometry (fractions, block and corner dimensions, scrim alpha) is shared with Album
// and Artist detail and lives in `DetailSeam.kt` beside the machinery it drives. The coverless
// ground is `EmptyNameGround`, also in `ui/shared`. The `BoxWithConstraints` -> seam -> panel ->
// seam-line chain itself is `DetailSeamScaffold` (issue #159), also `ui/shared` -- this file only
// supplies the four things that vary: the ground, the header, the list, and the corner blocks.
//
// The playlist total ("Xh Ym" / "Ym", the `%2$s` argument to the playlist_song_summary plural in
// PlaylistSeamHeader) is `util/DurationFormatter.formatTotalDuration`.

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistName: String,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToAlbum: (AlbumKey) -> Unit = {},
    onNavigateToArtist: (String) -> Unit = {},
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: PlaylistViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    val allSongs by viewModel.getAllSongs().collectAsStateWithLifecycle(emptyList())
    val playlistSongs by viewModel
        .getSongsForPlaylist(
            playlistId = playlistId,
        ).collectAsStateWithLifecycle(emptyList())
    val m3uResult by viewModel.m3uResult.collectAsStateWithLifecycle()
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentSongId = playerUiState.currentSong?.id

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
        ) { uri ->
            uri?.let { viewModel.onEvent(PlaylistEvent.ExportM3u(playlistId, it)) }
        }

    PlaylistDetailScreenContent(
        playlistId = playlistId,
        playlistName = playlistName,
        playlistSongs = playlistSongs,
        allSongs = allSongs,
        currentSongId = currentSongId,
        onSongClick = { index ->
            // Play in place and let the mini player report it — tapping a track while browsing
            // a playlist should not throw Now Playing over the screen (issue #67 part 1). The
            // explicit shuffle / play-all controls below still expand.
            playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs, index))
        },
        onShuffleClick = {
            if (playlistSongs.isNotEmpty()) {
                // Ordered list — the player shuffles and the toggle reflects it (issue #67 part 2).
                playerViewModel.onEvent(PlayerEvent.ShuffleSongs(playlistSongs))
                onNavigateToNowPlaying()
            }
        },
        onPlayAllClick = {
            if (playlistSongs.isNotEmpty()) {
                playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs, 0))
                onNavigateToNowPlaying()
            }
        },
        onRemoveSong = { songId ->
            viewModel.onEvent(PlaylistEvent.RemoveSongFromPlaylist(playlistId, songId))
        },
        batchActions =
            SongBatchActions(
                onPlay = { playerViewModel.onEvent(PlayerEvent.PlaySongs(it, 0)) },
                onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNextSongs(it)) },
                onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(it)) },
                onAddToPlaylist = onAddToPlaylist,
            ),
        onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNext(it)) },
        onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddToQueue(it)) },
        onNavigateToAlbum = onNavigateToAlbum,
        onNavigateToArtist = onNavigateToArtist,
        onRemoveSongs = { songIds ->
            viewModel.onEvent(PlaylistEvent.RemoveSongsFromPlaylist(playlistId, songIds))
        },
        onReorderSongs = { orderedSongsIds ->
            viewModel.onEvent(PlaylistEvent.ReorderSongs(playlistId, orderedSongsIds))
        },
        onAddSongs = { songIds ->
            viewModel.onEvent(PlaylistEvent.AddSongsToPlaylist(playlistId, songIds))
        },
        onExportPlaylist = { exportLauncher.launch("$playlistName.m3u8") },
        onNavigateBack = onNavigateBack,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = modifier,
    )

    when (val result = m3uResult) {
        is M3uResult.Exported -> {
            M3uExportResultDialog(
                songCount = result.songCount,
                onDismiss = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
            )
        }
        is M3uResult.Failed -> {
            AlertDialog(
                onDismissRequest = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
                title = { Text(stringResource(R.string.m3u_result_failed_title)) },
                text = { Text(result.message) },
                confirmButton = {
                    TextButton(
                        onClick = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
                    ) {
                        Text(stringResource(R.string.m3u_ok))
                    }
                },
            )
        }
        else -> Unit
    }
}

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
    onNavigateToAlbum: (AlbumKey) -> Unit = {},
    onNavigateToArtist: (String) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    var showSongPicker by rememberSaveable { mutableStateOf(false) }
    var overflowExpanded by rememberSaveable { mutableStateOf(false) }

    val lazyListState = rememberLazyListState()

    val reorderableLazyListState =
        rememberReorderableLazyListState(lazyListState) { from, to ->
            onReorderSongs(
                playlistSongs
                    .mapIndexed { _, song -> song.id }
                    .toMutableList()
                    .apply { add(to.index, removeAt(from.index)) },
            )
        }

    val totalDuration = remember(playlistSongs) { playlistSongs.sumOf { it.duration } }
    val selection = rememberSelectionState<Long>()
    // A removal changes the list under the selection; drop ticks whose row is gone.
    LaunchedEffect(playlistSongs) { selection.retainOnly(playlistSongs.map { it.id }) }
    val menu =
        remember(onPlayNext, onAddToQueue, onNavigateToAlbum, onNavigateToArtist, batchActions) {
            SongMenu(
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = batchActions.onAddToPlaylist,
                onGoToAlbum = onNavigateToAlbum,
                onGoToArtist = onNavigateToArtist,
                onRemove = { onRemoveSong(it.id) },
            )
        }
    val selectionActions =
        SongBatchActions(
            onPlay = batchActions.onPlay,
            onPlayNext = batchActions.onPlayNext,
            onAddToQueue = batchActions.onAddToQueue,
            onAddToPlaylist = batchActions.onAddToPlaylist,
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

// PlaylistDetailGround, PlaylistDetailSongList, PlaylistDetailCornerBlocks,
// PlaylistEmptyPanel, and M3uExportResultDialog all live in PlaylistDetailSections.kt
// (issue #37); the action block row is shared with Album and Artist detail in DetailBlocks.kt.
