package com.jpishimwe.syncplayer.ui.playlists

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.ui.components.SongBatchActions
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel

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
    onShowDetails: (songId: Long) -> Unit = {},
    onRateSongs: (songIds: List<Long>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: PlaylistViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    val allSongs by viewModel.getAllSongs().collectAsStateWithLifecycle(emptyList())
    val occurrences by viewModel
        .getPlaylistOccurrences(
            playlistId = playlistId,
        ).collectAsStateWithLifecycle(emptyList())
    val playlistSongs = occurrences.map { it.song }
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
        occurrenceIds = occurrences.map { it.occurrenceId },
        onReorderOccurrence = { move, songIds ->
            viewModel.onEvent(PlaylistEvent.ReorderSongs(playlistId, songIds, move))
        },
        allSongs = allSongs,
        currentSongId = currentSongId,
        onSongClick = { index ->
            // Play in place and let the mini player report it — tapping a track while browsing
            // a playlist should not throw Now Playing over the screen (issue #67 part 1). The
            // explicit shuffle / play-all controls below still expand.
            playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs, index, playlistId))
        },
        onShuffleClick = {
            if (playlistSongs.isNotEmpty()) {
                // Ordered list — the player shuffles and the toggle reflects it (issue #67 part 2).
                playerViewModel.onEvent(PlayerEvent.ShuffleSongs(playlistSongs, playlistId))
                onNavigateToNowPlaying()
            }
        },
        onPlayAllClick = {
            if (playlistSongs.isNotEmpty()) {
                playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs, 0, playlistId))
                onNavigateToNowPlaying()
            }
        },
        onRemoveSong = { songId ->
            viewModel.onEvent(PlaylistEvent.RemoveSongFromPlaylist(playlistId, songId))
        },
        batchActions =
            SongBatchActions(
                // A hand-picked selection is not the playlist, so it passes no id.
                onPlay = { playerViewModel.onEvent(PlayerEvent.PlaySongs(it, 0)) },
                onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNextSongs(it)) },
                onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(it)) },
                onAddToPlaylist = onAddToPlaylist,
                onRate = onRateSongs,
            ),
        onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNext(it)) },
        onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddToQueue(it)) },
        onShowDetails = onShowDetails,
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
                text = { Text(stringResource(result.messageRes)) },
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

// PlaylistDetailScreenContent lives in PlaylistDetailScreenContent.kt. PlaylistDetailGround,
// PlaylistDetailSongList, PlaylistDetailCornerBlocks, PlaylistEmptyPanel, and
// M3uExportResultDialog all live in PlaylistDetailSections.kt (issue #37); the action block row is
// shared with Album and Artist detail in DetailBlocks.kt.
