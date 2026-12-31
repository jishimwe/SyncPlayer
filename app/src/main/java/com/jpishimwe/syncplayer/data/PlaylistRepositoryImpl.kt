package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.PlaylistStateDao
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.data.sync.PlaylistEdit
import com.jpishimwe.syncplayer.data.sync.PlaylistEditRecorder
import com.jpishimwe.syncplayer.data.sync.SongFingerprint
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.PlaylistOccurrenceMove
import com.jpishimwe.syncplayer.model.PlaylistSongOccurrence
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow
import java.util.UUID
import javax.inject.Inject

class PlaylistRepositoryImpl
    @Inject
    constructor(
        private val playlistDao: PlaylistDao,
        private val songSyncDao: SongSyncDao,
        private val transactions: TransactionRunner,
        private val edits: PlaylistEditRecorder,
        private val playlistStates: PlaylistStateDao? = null,
    ) : PlaylistRepository {
        override fun getAllPlaylists(): Flow<List<Playlist>> =
            playlistDao.getAllPlaylistsWithCount()

        override fun getPlaylistById(playlistId: Long): Flow<Playlist?> =
            playlistDao.getPlaylistByIdWithCount(playlistId)

        override fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> =
            playlistDao.getSongsForPlaylist(playlistId)

        override fun getPlaylistOccurrences(playlistId: Long): Flow<List<PlaylistSongOccurrence>> =
            playlistStates?.getPlaylistOccurrences(playlistId)
                ?: super.getPlaylistOccurrences(playlistId)

        override suspend fun movePlaylistOccurrence(
            playlistId: Long,
            move: PlaylistOccurrenceMove,
        ): Boolean = transactions.run { edits.moveOccurrence(playlistId, move) }

        override fun getArtUrisForPlaylist(playlistId: Long): Flow<List<String>> =
            playlistDao.getArtUrisForPlaylist(playlistId)

        override suspend fun createPlaylist(name: String): Long =
            createPlaylistWithSongs(name, emptyList())

        override suspend fun createPlaylistWithSongs(
            name: String,
            songIds: List<Long>,
        ): Long = transactions.run { insertPlaylist(name, songIds) }

        private suspend fun insertPlaylist(
            name: String,
            songIds: List<Long>,
        ): Long {
            val now = System.currentTimeMillis()
            val id =
                playlistDao.createPlaylistWithSongs(
                    PlaylistEntity(
                        name = name,
                        createdAt = now,
                        remoteId = UUID.randomUUID().toString(),
                        lastModified = now,
                    ),
                    songIds,
                )
            val members = songSyncDao.getPlaylistNoteRows(id).map { it.fingerprint() }
            edits.record(
                id,
                buildList {
                    add(PlaylistEdit("create", name))
                    members.forEach { add(PlaylistEdit("add", it)) }
                    if (members.isNotEmpty()) add(PlaylistEdit("order", members.joinToString(",")))
                },
            )
            return id
        }

        override suspend fun renamePlaylist(
            playlistId: Long,
            newName: String,
        ) {
            transactions.run {
                if (!edits.prepareEdit(playlistId)) return@run
                if (playlistDao.renamePlaylist(playlistId, newName, System.currentTimeMillis()) >
                    0
                ) {
                    edits.record(playlistId, "rename", newName)
                }
            }
        }

        override suspend fun deletePlaylist(playlistId: Long) {
            transactions.run {
                if (!edits.prepareEdit(playlistId)) return@run
                playlistDao.softDeletePlaylist(playlistId, System.currentTimeMillis())
                edits.record(playlistId, "delete")
            }
        }

        override suspend fun addSongToPlaylist(
            playlistId: Long,
            songId: Long,
        ): Unit =
            transactions.run {
                if (!edits.prepareEdit(playlistId)) return@run
                if (playlistDao.isSongInPlaylist(playlistId, songId)) return@run
                val position = playlistDao.getNextPosition(playlistId)
                playlistDao.addSongToPlaylist(
                    PlaylistSongCrossRef(
                        playlistId = playlistId,
                        songId = songId,
                        position = position,
                    ),
                )
                playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
                memberEdit(playlistId, songId, "add")?.let { edits.record(playlistId, listOf(it)) }
            }

        override suspend fun removeSongFromPlaylist(
            playlistId: Long,
            songId: Long,
        ) = transactions.run {
            if (!edits.prepareEdit(playlistId)) return@run
            val removal = memberEdit(playlistId, songId, "remove")
            playlistDao.removeSongFromPlaylist(playlistId, songId)
            playlistDao.touchPlaylist(playlistId, System.currentTimeMillis())
            if (removal != null) edits.record(playlistId, listOf(removal))
        }

        override suspend fun addSongToPlaylistAtPosition(
            playlistId: Long,
            songId: Long,
            position: Int,
        ) = transactions.run {
            if (!edits.prepareEdit(playlistId)) return@run
            if (playlistDao.isSongInPlaylist(playlistId, songId)) return@run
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
            val added = memberEdit(playlistId, songId, "add")
            val order = PlaylistEdit("order", orderedFingerprints(playlistId))
            edits.record(playlistId, listOfNotNull(added, order))
        }

        override suspend fun reorderSongs(
            playlistId: Long,
            orderedSongsId: List<Long>,
        ) = transactions.run {
            if (!edits.prepareEdit(playlistId)) return@run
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
            edits.record(playlistId, "order", orderedFingerprints(playlistId))
        }

        override suspend fun importM3uPlaylist(
            name: String,
            songIds: List<Long>,
        ): Long =
            transactions.run {
                val existingNames =
                    playlistDao
                        .getAllPlaylistsList()
                        .filter { it.deletedAt == 0L }
                        .map { it.name }
                        .toSet()
                val uniqueName = uniquePlaylistName(name, existingNames)
                insertPlaylist(uniqueName, songIds)
            }

        private suspend fun memberEdit(
            playlistId: Long,
            songId: Long,
            operation: String,
        ): PlaylistEdit? =
            songSyncDao
                .getPlaylistNoteRows(playlistId)
                .firstOrNull { it.id == songId }
                ?.let { PlaylistEdit(operation, it.fingerprint(), it.id) }

        private suspend fun orderedFingerprints(playlistId: Long): String =
            songSyncDao.getPlaylistNoteRows(playlistId).joinToString(",") { it.fingerprint() }

        private fun Song.fingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)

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
