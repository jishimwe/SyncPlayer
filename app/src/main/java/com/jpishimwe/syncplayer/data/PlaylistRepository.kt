package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.PlaylistOccurrenceMove
import com.jpishimwe.syncplayer.model.PlaylistSongOccurrence
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface PlaylistRepository {
    fun getAllPlaylists(): Flow<List<Playlist>>

    fun getPlaylistById(playlistId: Long): Flow<Playlist?>

    fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>>

    fun getPlaylistOccurrences(playlistId: Long): Flow<List<PlaylistSongOccurrence>> =
        getSongsForPlaylist(playlistId).map { songs ->
            songs.mapIndexed {
                index,
                song,
                ->
                PlaylistSongOccurrence(song, "display:${song.id}:$index")
            }
        }

    suspend fun movePlaylistOccurrence(
        playlistId: Long,
        move: PlaylistOccurrenceMove,
    ): Boolean = false

    fun getArtUrisForPlaylist(playlistId: Long): Flow<List<String>>

    suspend fun createPlaylist(name: String): Long

    suspend fun createPlaylistWithSongs(
        name: String,
        songIds: List<Long>,
    ): Long

    suspend fun renamePlaylist(
        playlistId: Long,
        newName: String,
    )

    suspend fun deletePlaylist(playlistId: Long)

    suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
    )

    suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    )

    /**
     * Re-inserts [songId] into the playlist at [position] (clamped to the current size). Used to
     * undo a removal; a no-op if the song is already in the playlist.
     */
    suspend fun addSongToPlaylistAtPosition(
        playlistId: Long,
        songId: Long,
        position: Int,
    )

    suspend fun reorderSongs(
        playlistId: Long,
        orderedSongsId: List<Long>,
    )

    suspend fun importM3uPlaylist(
        name: String,
        songIds: List<Long>,
    ): Long

    suspend fun getSongIdsForPlaylist(playlistId: Long): List<Long>
}
