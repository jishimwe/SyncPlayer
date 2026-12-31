package com.jpishimwe.syncplayer.ui.playlists

import android.net.Uri
import com.jpishimwe.syncplayer.model.PlaylistOccurrenceMove

sealed interface PlaylistEvent {
    data class CreatePlaylist(
        val name: String,
    ) : PlaylistEvent

    data class CreatePlaylistWithSongs(
        val name: String,
        val songIds: List<Long>,
    ) : PlaylistEvent

    data class RenamePlaylist(
        val playlistId: Long,
        val newName: String,
    ) : PlaylistEvent

    data class DeletePlaylist(
        val playlistId: Long,
    ) : PlaylistEvent

    data class AddSongsToPlaylist(
        val playlistId: Long,
        val songIds: List<Long>,
    ) : PlaylistEvent

    data class RemoveSongFromPlaylist(
        val playlistId: Long,
        val songId: Long,
    ) : PlaylistEvent

    /** Re-adds the most recently removed song at its original position (Undo). */
    data object UndoSongRemoval : PlaylistEvent

    data class RemoveSongsFromPlaylist(
        val playlistId: Long,
        val songIds: List<Long>,
    ) : PlaylistEvent

    data class ReorderSongs(
        val playlistId: Long,
        val orderedSongIds: List<Long>,
        val occurrenceMove: PlaylistOccurrenceMove? = null,
    ) : PlaylistEvent

    data class ImportM3u(
        val uri: Uri,
    ) : PlaylistEvent

    data class ExportM3u(
        val playlistId: Long,
        val uri: Uri,
    ) : PlaylistEvent

    data object DismissM3uResult : PlaylistEvent
}
