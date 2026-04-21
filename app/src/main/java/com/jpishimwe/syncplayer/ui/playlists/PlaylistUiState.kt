package com.jpishimwe.syncplayer.ui.playlists

import com.jpishimwe.syncplayer.model.Playlist

sealed interface PlaylistUiState {
    data object Loading : PlaylistUiState

    data class Loaded(
        val playlists: List<Playlist>,
        val playlistArtUris: Map<Long, List<String>> = emptyMap(),
    ) : PlaylistUiState
}

sealed interface M3uResult {
    data class Imported(
        val playlistName: String,
        val resolvedCount: Int,
        val unresolvedCount: Int,
    ) : M3uResult

    data class Exported(
        val songCount: Int,
    ) : M3uResult

    data class Failed(
        val message: String,
    ) : M3uResult
}
