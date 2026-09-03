package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.ui.components.PlaylistItem
import com.jpishimwe.syncplayer.ui.components.PlaylistPlaybackState
import com.jpishimwe.syncplayer.ui.components.PlaylistsActionBar
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.playlists.M3uResult
import com.jpishimwe.syncplayer.ui.playlists.PlaylistEvent
import com.jpishimwe.syncplayer.ui.playlists.PlaylistUiState
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

private val M3U_IMPORT_MIME_TYPES =
    arrayOf(
        "audio/x-mpegurl",
        "audio/mpegurl",
        "application/x-mpegurl",
        "application/vnd.apple.mpegurl",
        "text/plain",
        "*/*",
    )

/**
 * Playlists tab — wraps [PlaylistViewModel] and renders each playlist as a
 * [PlaylistItem] row with collage thumbnail, play/pause control, and overflow menu.
 *
 * [currentPlaylistId] drives the playing/paused highlight. It defaults to
 * null (no highlight) until PlayerViewModel is wired through HomeScreen — at that
 * point, pass `playerUiState.currentPlaylistId` here. The [isPlaying] flag
 * differentiates Playing vs Paused so the correct icon is shown.
 */
@Composable
fun PlaylistsTabScreen(
    onPlaylistClick: (Long, String) -> Unit,
    onPlayPlaylist: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    currentPlaylistId: Long? = null, // null = no playlist active
    isPlaying: Boolean = false,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: PlaylistViewModel = activityViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val m3uResult by viewModel.m3uResult.collectAsStateWithLifecycle()

    val importLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            uri?.let { viewModel.onEvent(PlaylistEvent.ImportM3u(it)) }
        }

    when (uiState) {
        is PlaylistUiState.Loading -> {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }

        is PlaylistUiState.Loaded -> {
            val loaded = uiState as PlaylistUiState.Loaded
            PlaylistsTabScreenContent(
                playlists = loaded.playlists,
                playlistArtUris = loaded.playlistArtUris,
                currentPlaylistId = currentPlaylistId,
                isPlaying = isPlaying,
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                onPlaylistClick = onPlaylistClick,
                onPlayPlaylist = onPlayPlaylist,
                onCreatePlaylist = { name ->
                    viewModel.onEvent(PlaylistEvent.CreatePlaylist(name))
                },
                onRenamePlaylist = {
                    id,
                    name,
                    ->
                    viewModel.onEvent(PlaylistEvent.RenamePlaylist(id, name))
                },
                onDeletePlaylist = { viewModel.onEvent(PlaylistEvent.DeletePlaylist(it)) },
                onImportPlaylist = { importLauncher.launch(M3U_IMPORT_MIME_TYPES) },
                modifier = modifier,
            )
        }
    }

    // Show import result dialogs (export results are surfaced on the detail screen).
    when (val result = m3uResult) {
        is M3uResult.Imported -> {
            M3uImportResultDialog(
                result = result,
                onDismiss = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
            )
        }
        is M3uResult.Failed -> {
            M3uFailureDialog(
                message = result.message,
                onDismiss = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
            )
        }
        else -> Unit
    }
}

@Composable
fun PlaylistsTabScreenContent(
    playlists: List<Playlist>,
    playlistArtUris: Map<Long, List<String>>,
    currentPlaylistId: Long?,
    isPlaying: Boolean,
    onPlaylistClick: (Long, String) -> Unit,
    onPlayPlaylist: (Long, String) -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (Long, String) -> Unit,
    onDeletePlaylist: (Long) -> Unit,
    modifier: Modifier = Modifier,
    onImportPlaylist: (() -> Unit)? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    var renameTarget by remember { mutableStateOf<Pair<Long, String>?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    // The bar was a stickyHeader, like Faves' was (task 21g) -- moved to a Column above the
    // list per task 16f, for the same reason: a sticky header pins behind the lazy list's own
    // top content padding, hiding whatever sits under it for exactly as long as it is stuck.
    Column(modifier = modifier.fillMaxSize()) {
        PlaylistsActionBar(
            playlistCount = playlists.size,
            onCreatePlaylist = { showCreateDialog = true },
            onImportPlaylist = onImportPlaylist,
            modifier = Modifier.fillMaxWidth(),
        )

        if (playlists.isEmpty()) {
            EmptyPlaylistsState()
        } else {
            // TODO(#46): unconditional -- worst-case inset (bar present) rather than the correct
            // conditional one. This screen only receives `currentPlaylistId`/`isPlaying`, neither
            // of which tells us whether `playerUiState.currentSong` is non-null (a song can be
            // playing outside any playlist context) -- that lives in `HomeScreen.kt`, out of this
            // change's file list. Threading an `isPlayerVisible: Boolean` through
            // `PlaylistsTabScreen`/`PlaylistsTabScreenContent` (from `HomeScreen.kt`'s
            // `playerUiState.currentSong != null`) would close the gap; until then this over-pads
            // by up to `MiniPlayerHeight` when nothing is playing rather than under-pad, which is
            // the safer of the two wrong answers.
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding =
                    PaddingValues(bottom = rememberMiniPlayerInset(isPlayerVisible = true)),
            ) {
                items(playlists, key = { it.id }) { playlist ->
                    val playbackState =
                        when {
                            playlist.id == currentPlaylistId && isPlaying ->
                                PlaylistPlaybackState.Playing
                            playlist.id == currentPlaylistId -> PlaylistPlaybackState.Paused
                            else -> PlaylistPlaybackState.Default
                        }

                    PlaylistItem(
                        playlist = playlist,
                        playbackState = playbackState,
                        onClick = { onPlaylistClick(playlist.id, playlist.name) },
                        onPlayClick = { onPlayPlaylist(playlist.id, playlist.name) },
                        onRename = { renameTarget = playlist.id to playlist.name },
                        onDelete = { onDeletePlaylist(playlist.id) },
                        artUris = playlistArtUris[playlist.id] ?: emptyList(),
                        sharedElementKey = "playlist_collage_${playlist.id}",
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePlaylistDialog(
            onConfirm = { name ->
                onCreatePlaylist(name)
                showCreateDialog = false
            },
            onDismiss = { showCreateDialog = false },
        )
    }

    renameTarget?.let { (playlistId, currentName) ->
        RenamePlaylistDialog(
            currentName = currentName,
            onConfirm = { newName ->
                onRenamePlaylist(playlistId, newName)
                renameTarget = null
            },
            onDismiss = { renameTarget = null },
        )
    }
}

/** Empty-state illustration size -- component geometry, not IconSize (task 27c). */
private val EmptyStateIconSize = 64.dp

/**
 * Was a lazy `item` using `fillParentMaxHeight(0.7f)`, measured against the lazy viewport
 * (task 21g). Moving the bar out of the `LazyColumn` into a `Column` means this is no longer a
 * lazy item, so the fraction becomes a plain [ColumnScope] `weight`, matching how Faves'
 * `EmptyState` does the same thing after its own task-19a move.
 */
@Composable
private fun ColumnScope.EmptyPlaylistsState() {
    Column(
        modifier =
            Modifier
                .fillMaxWidth()
                .weight(1f),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
            contentDescription = null,
            modifier = Modifier.size(EmptyStateIconSize),
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        )
        Spacer(modifier = Modifier.height(Spacing.md))
        Text(
            text = stringResource(R.string.empty_playlists),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun M3uImportResultDialog(
    result: M3uResult.Imported,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.m3u_import_result_title)) },
        text = {
            Column {
                Text(
                    stringResource(
                        R.string.m3u_import_result_message,
                        result.resolvedCount,
                        result.resolvedCount + result.unresolvedCount,
                        result.playlistName,
                    ),
                )
                if (result.unresolvedCount > 0) {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        stringResource(
                            R.string.m3u_import_result_message_unresolved,
                            result.unresolvedCount,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.m3u_ok))
            }
        },
    )
}

@Composable
internal fun M3uFailureDialog(
    message: String,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.m3u_result_failed_title)) },
        text = { Text(message) },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.m3u_ok))
            }
        },
    )
}

@Composable
private fun CreatePlaylistDialog(
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.create_playlist_title)) },
        text = {
            Column {
                Spacer(Modifier.height(Spacing.sm))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) {
                Text(stringResource(R.string.create_playlist_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun RenamePlaylistDialog(
    currentName: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(currentName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.rename_playlist_title)) },
        text = {
            Column {
                Spacer(Modifier.height(Spacing.sm))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(text.trim()) },
                enabled = text.isNotBlank(),
            ) {
                Text(stringResource(R.string.rename_playlist_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun PlaylistsTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlaylistsTabScreenContent(
            playlists =
                listOf(
                    Playlist(id = 1, name = "Chill Vibes", createdAt = 0, songCount = 12),
                    Playlist(id = 2, name = "Workout Mix", createdAt = 0, songCount = 8),
                ),
            playlistArtUris = emptyMap(),
            currentPlaylistId = null,
            isPlaying = false,
            onPlaylistClick = { _, _ -> },
            onPlayPlaylist = { _, _ -> },
            onCreatePlaylist = {},
            onRenamePlaylist = { _, _ -> },
            onDeletePlaylist = {},
        )
    }
}
