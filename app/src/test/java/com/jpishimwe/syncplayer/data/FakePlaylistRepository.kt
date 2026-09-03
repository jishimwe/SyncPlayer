package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakePlaylistRepository : PlaylistRepository {
    val playlistsFlow = MutableStateFlow<List<Playlist>>(emptyList())
    val songsForPlaylistFlow = MutableStateFlow<List<Song>>(emptyList())

    var createCallCount = 0
    var lastCreatedName: String? = null
    var createWithSongsCallCount = 0
    var lastCreatedWithSongsName: String? = null
    var lastCreatedWithSongsIds: List<Long>? = null
    var renameCallCount = 0
    var lastRenamedId: Long? = null
    var lastRenamedName: String? = null
    var deleteCallCount = 0
    var lastDeletedId: Long? = null
    var addSongCallCount = 0
    var removeSongCallCount = 0
    var reorderCallCount = 0
    var lastReorderedIds: List<Long>? = null
    var lastRemovedSongId: Long = 0
    var addAtPositionCallCount = 0
    var lastAddedAtPosition: Int? = null
    var lastAddedAtSongId: Long? = null
    private var lastRemovedSongObj: Song? = null

    private var nextId = 1L

    override fun getAllPlaylists(): Flow<List<Playlist>> = playlistsFlow

    override fun getPlaylistById(playlistId: Long): Flow<Playlist?> =
        playlistsFlow.map { list ->
            list.find {
                it.id ==
                    playlistId
            }
        }

    override fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> = songsForPlaylistFlow

    val artUrisMap = MutableStateFlow<Map<Long, List<String>>>(emptyMap())

    override fun getArtUrisForPlaylist(playlistId: Long): Flow<List<String>> =
        artUrisMap.map { it[playlistId] ?: emptyList() }

    override suspend fun createPlaylist(name: String): Long {
        createCallCount++
        lastCreatedName = name
        val id = nextId++
        val playlist = Playlist(id = id, name = name, createdAt = System.currentTimeMillis())
        playlistsFlow.value += playlist
        return id
    }

    override suspend fun createPlaylistWithSongs(
        name: String,
        songIds: List<Long>,
    ): Long {
        createWithSongsCallCount++
        lastCreatedWithSongsName = name
        lastCreatedWithSongsIds = songIds
        val id = nextId++
        val playlist =
            Playlist(
                id = id,
                name = name,
                createdAt = System.currentTimeMillis(),
                songCount = songIds.size,
            )
        playlistsFlow.value += playlist
        return id
    }

    override suspend fun renamePlaylist(
        playlistId: Long,
        newName: String,
    ) {
        renameCallCount++
        lastRenamedId = playlistId
        lastRenamedName = newName
    }

    override suspend fun deletePlaylist(playlistId: Long) {
        deleteCallCount++
        lastDeletedId = playlistId
    }

    override suspend fun addSongToPlaylist(
        playlistId: Long,
        songId: Long,
    ) {
        addSongCallCount++
    }

    override suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    ) {
        removeSongCallCount++
        lastRemovedSongId = songId
        lastRemovedSongObj = songsForPlaylistFlow.value.find { it.id == songId }
        songsForPlaylistFlow.value = songsForPlaylistFlow.value.filterNot { it.id == songId }
    }

    override suspend fun addSongToPlaylistAtPosition(
        playlistId: Long,
        songId: Long,
        position: Int,
    ) {
        addAtPositionCallCount++
        lastAddedAtPosition = position
        lastAddedAtSongId = songId
        val song = lastRemovedSongObj?.takeIf { it.id == songId } ?: return
        val list = songsForPlaylistFlow.value.toMutableList()
        list.add(position.coerceIn(0, list.size), song)
        songsForPlaylistFlow.value = list
    }

    override suspend fun reorderSongs(
        playlistId: Long,
        orderedSongsId: List<Long>,
    ) {
        reorderCallCount++
        lastReorderedIds = orderedSongsId
    }

    var importCallCount = 0
    var lastImportName: String? = null
    var lastImportSongIds: List<Long>? = null
    val existingNames = mutableSetOf<String>()

    override suspend fun importM3uPlaylist(
        name: String,
        songIds: List<Long>,
    ): Long {
        importCallCount++
        lastImportName = name
        lastImportSongIds = songIds
        val unique =
            if (name !in existingNames) {
                name
            } else {
                var i = 2
                while ("$name ($i)" in existingNames) i++
                "$name ($i)"
            }
        existingNames += unique
        val id = nextId++
        val playlist = Playlist(id = id, name = unique, createdAt = System.currentTimeMillis())
        playlistsFlow.value += playlist
        return id
    }

    var songIdsForPlaylist: List<Long> = emptyList()

    override suspend fun getSongIdsForPlaylist(playlistId: Long): List<Long> = songIdsForPlaylist
}
