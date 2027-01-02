package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.ui.playlists.M3uResult
import com.jpishimwe.syncplayer.ui.theme.Spacing

// The dialogs PlaylistsTabScreen.kt raises: import results, create, rename and delete. Split out of
// that file (issue #37).

/** What an import came to. Export results show on the playlist's own page, so they draw nothing. */
@Composable
internal fun M3uImportDialogs(
    result: M3uResult?,
    onDismiss: () -> Unit,
) {
    when (result) {
        is M3uResult.Imported -> {
            val found = result.resolvedCount
            val missing = result.unresolvedCount
            val total = found + missing
            M3uMessageDialog(
                title = stringResource(R.string.m3u_import_result_title, result.playlistName),
                message =
                    pluralStringResource(R.plurals.m3u_import_result_message, total, found, total),
                detail =
                    if (missing > 0) {
                        pluralStringResource(R.plurals.m3u_import_result_missing, missing, missing)
                    } else {
                        null
                    },
                onDismiss = onDismiss,
            )
        }

        is M3uResult.NothingMatched -> {
            M3uMessageDialog(
                title = stringResource(R.string.m3u_import_nothing_title),
                message =
                    pluralStringResource(
                        R.plurals.m3u_import_nothing_message,
                        result.songCount,
                        result.songCount,
                        result.fileName,
                    ),
                onDismiss = onDismiss,
            )
        }

        is M3uResult.Failed -> {
            M3uMessageDialog(
                title = stringResource(R.string.m3u_result_failed_title),
                message = stringResource(result.messageRes),
                onDismiss = onDismiss,
            )
        }

        is M3uResult.Exported, null -> Unit
    }
}

@Composable
private fun M3uMessageDialog(
    title: String,
    message: String,
    onDismiss: () -> Unit,
    detail: String? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                Text(message)
                if (detail != null) {
                    Spacer(Modifier.height(Spacing.sm))
                    Text(
                        detail,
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

/** Deleting has no Undo and reaches the other devices, so it asks first. */
@Composable
internal fun DeletePlaylistDialog(
    playlist: Playlist,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.playlist_delete_title, playlist.name)) },
        text = {
            Column {
                if (playlist.songCount > 0) {
                    Text(
                        pluralStringResource(
                            R.plurals.playlist_delete_songs_stay,
                            playlist.songCount,
                            playlist.songCount,
                        ),
                    )
                    Spacer(Modifier.height(Spacing.sm))
                }
                Text(stringResource(R.string.playlist_delete_synced))
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.playlist_delete))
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
internal fun CreatePlaylistDialog(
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
internal fun RenamePlaylistDialog(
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
