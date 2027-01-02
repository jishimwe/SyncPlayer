package com.jpishimwe.syncplayer.ui.playlists

import androidx.annotation.StringRes
import com.jpishimwe.syncplayer.model.Playlist

sealed interface PlaylistUiState {
    data object Loading : PlaylistUiState

    data class Loaded(
        val playlists: List<Playlist>,
        val playlistArtUris: Map<Long, List<String>> = emptyMap(),
    ) : PlaylistUiState
}

/**
 * One-shot marker that a playlist row was just deleted, carried to the NavGraph-level snackbar
 * host so it can offer Undo. [id] increments per removal so a repeat of the same title re-triggers.
 */
data class PlaylistSongRemovalSignal(
    val id: Long,
    val title: String,
)

sealed interface M3uResult {
    /** [playlistName] is the name it was saved under, which differs from the file's when taken. */
    data class Imported(
        val playlistName: String,
        val resolvedCount: Int,
        val unresolvedCount: Int,
    ) : M3uResult

    /** No song in the file is on this device, so no playlist was made. */
    data class NothingMatched(
        val fileName: String,
        val songCount: Int,
    ) : M3uResult

    data class Exported(
        val songCount: Int,
    ) : M3uResult

    data class Failed(
        @param:StringRes val messageRes: Int,
    ) : M3uResult
}
