package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import javax.inject.Inject

class PlaylistRepositoryImpl
    @Inject
    constructor(
        private val playlistDao: PlaylistDao,
    ) : PlaylistRepository {
        override fun getAllPlaylists(): Flow<List<Playlist>> =
            playlistDao.getAllPlaylistsWithCount()

        override fun getPlaylistById(playlistId: Long): Flow<Playlist?> =
            playlistDao.getPlaylistByIdWithCount(playlistId)

        override fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> =
            playlistDao.getSongsForPlaylist(playlistId)

        override fun getArtUrisForPlaylist(playlistId: Long): Flow<List<String>> =
            playlistDao.getArtUrisForPlaylist(playlistId)

        override suspend fun createPlaylist(name: String): Long {
            val now = System.currentTimeMillis()
            return playlistDao.insertPlaylist(
                PlaylistEntity(
                    name = name,
                    createdAt = now,
                    lastModified = now,
                ),
            )
        }

        override suspend fun createPlaylistWithSongs(
            name: String,
            songIds: List<Long>,
        ): Long {
            val now = System.currentTimeMillis()
            return playlistDao.createPlaylistWithSongs(
                PlaylistEntity(
                    name = name,
                    createdAt = now,
                    lastModified = now,
                ),
                songIds,
            )
        }

        override suspend fun renamePlaylist(
            playlistId: Long,
            newName: String,
        ) {
            val now = System.currentTimeMillis()
            val entity = playlistDao.getPlaylistById(playlistId).first()
            playlistDao.updatePlaylist(entity?.copy(name = newName, lastModified = now) ?: return)
        }

        override suspend fun deletePlaylist(playlistId: Long) {
            playlistDao.softDeletePlaylist(playlistId, System.currentTimeMillis())
        }

        override suspend fun addSongToPlaylist(
            playlistId: Long,
            songId: Long,
        ) {
            if (playlistDao.isSongInPlaylist(playlistId, songId)) return
            val position = playlistDao.getSongCountForPlaylist(playlistId).first()
            playlistDao.addSongToPlaylist(
                PlaylistSongCrossRef(
                    playlistId = playlistId,
                    songId = songId,
                    position = position,
                ),
            )
            playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
        }

        override suspend fun removeSongFromPlaylist(
            playlistId: Long,
            songId: Long,
        ) {
            playlistDao.removeSongFromPlaylist(playlistId, songId)
            playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
        }

        override suspend fun addSongToPlaylistAtPosition(
            playlistId: Long,
            songId: Long,
            position: Int,
        ) {
            if (playlistDao.isSongInPlaylist(playlistId, songId)) return
            val orderedIds =
                playlistDao
                    .getSongsForPlaylistList(playlistId)
                    .map { it.id }
                    .toMutableList()
            val target = position.coerceIn(0, orderedIds.size)
            orderedIds.add(target, songId)
            playlistDao.reorderPlaylistSongs(
                playlistId,
                orderedIds.mapIndexed { index, id ->
                    PlaylistSongCrossRef(
                        playlistId = playlistId,
                        songId = id,
                        position = index,
                    )
                },
            )
            playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
        }

        override suspend fun reorderSongs(
            playlistId: Long,
            orderedSongsId: List<Long>,
        ) {
            playlistDao.reorderPlaylistSongs(
                playlistId,
                orderedSongsId.mapIndexed { index, songId ->
                    PlaylistSongCrossRef(
                        playlistId = playlistId,
                        songId = songId,
                        position = index,
                    )
                },
            )
            playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
        }

        override suspend fun importM3uPlaylist(
            name: String,
            songIds: List<Long>,
        ): Long {
            val existingNames =
                playlistDao
                    .getAllPlaylistsList()
                    .filter { it.deletedAt == 0L }
                    .map { it.name }
                    .toSet()
            val uniqueName = uniquePlaylistName(name, existingNames)
            val now = System.currentTimeMillis()
            val playlistId =
                playlistDao.insertPlaylist(
                    PlaylistEntity(
                        name = uniqueName,
                        createdAt = now,
                        lastModified = now,
                    ),
                )
            songIds.forEachIndexed { index, songId ->
                playlistDao.addSongToPlaylist(
                    PlaylistSongCrossRef(
                        playlistId = playlistId,
                        songId = songId,
                        position = index,
                    ),
                )
            }
            return playlistId
        }

        override suspend fun getSongIdsForPlaylist(playlistId: Long): List<Long> =
            playlistDao.getSongsForPlaylistList(playlistId).map { it.id }

        private fun uniquePlaylistName(
            base: String,
            existing: Set<String>,
        ): String {
            if (base !in existing) return base
            var i = 2
            while ("$base ($i)" in existing) i++
            return "$base ($i)"
        }
    }
