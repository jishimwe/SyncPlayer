package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.sync.FakePlaylistDao
import com.jpishimwe.syncplayer.data.sync.FakePlaylistEdits
import com.jpishimwe.syncplayer.data.sync.FakeSyncChanges
import com.jpishimwe.syncplayer.data.sync.FakeTransactionRunner
import com.jpishimwe.syncplayer.data.sync.PlaylistEditRecorder
import com.jpishimwe.syncplayer.model.Song
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** `PlaylistDaoTest` checks the SQL behind these on a device. */
class PlaylistRepositoryImplTest {
    private val dao = MembershipDao()
    private val changes = FakeSyncChanges()
    private val notes = FakePlaylistEdits()
    private val repository =
        PlaylistRepositoryImpl(
            dao,
            mockk {
                coEvery { getPlaylistNoteRows(any()) } coAnswers
                    { dao.getSongsForPlaylistList(firstArg()) }
            },
            FakeTransactionRunner(),
            PlaylistEditRecorder(changes, notes),
        )

    @Test
    fun `a song added after a removal goes last`() =
        runTest {
            dao.hold(1, 2, 3, 4)
            repository.removeSongFromPlaylist(PLAYLIST, 1)
            repository.removeSongFromPlaylist(PLAYLIST, 2)

            repository.addSongToPlaylist(PLAYLIST, 5)

            assertEquals(listOf(3L, 4L, 5L), dao.order())
            assertEquals(3, dao.positions().size, "two songs share a position")
        }

    @Test
    fun `songs added one after another keep their order`() =
        runTest {
            listOf(3L, 1L, 2L).forEach { repository.addSongToPlaylist(PLAYLIST, it) }

            assertEquals(listOf(3L, 1L, 2L), dao.order())
            assertEquals(setOf(0, 1, 2), dao.positions())
        }

    @Test
    fun `adding a song that is already there changes nothing`() =
        runTest {
            dao.hold(1, 2)

            repository.addSongToPlaylist(PLAYLIST, 1)
            repository.addSongToPlaylistAtPosition(PLAYLIST, 1, 1)

            assertEquals(listOf(1L, 2L), dao.order())
            assertEquals(0, dao.touches, "nothing changed, so there is nothing to sync")
        }

    @Test
    fun `a song put back at its position pushes the later ones down`() =
        runTest {
            dao.hold(1, 2, 3)

            repository.addSongToPlaylistAtPosition(PLAYLIST, 4, 1)

            assertEquals(listOf(1L, 4L, 2L, 3L), dao.order())
            assertEquals(setOf(0, 1, 2, 3), dao.positions())
        }

    @Test
    fun `a position past the end puts the song last`() =
        runTest {
            dao.hold(1, 2)

            repository.addSongToPlaylistAtPosition(PLAYLIST, 3, 99)

            assertEquals(listOf(1L, 2L, 3L), dao.order())
        }

    @Test
    fun `a reorder saves the order it is given`() =
        runTest {
            dao.hold(1, 2, 3)

            repository.reorderSongs(PLAYLIST, listOf(3, 1, 2))

            assertEquals(listOf(3L, 1L, 2L), dao.order())
        }

    @Test
    fun `every change to the songs marks the playlist for sync`() =
        runTest {
            dao.hold(1, 2)

            repository.addSongToPlaylist(PLAYLIST, 3)
            repository.addSongToPlaylistAtPosition(PLAYLIST, 4, 0)
            repository.removeSongFromPlaylist(PLAYLIST, 1)
            repository.reorderSongs(PLAYLIST, listOf(2, 3, 4))

            assertEquals(4, dao.touches)
        }

    @Test
    fun `an imported playlist gets a free name, and a deleted playlist does not hold one`() =
        runTest {
            dao.playlists =
                listOf(
                    PlaylistEntity(id = 1, name = "Mix", createdAt = 0),
                    PlaylistEntity(id = 2, name = "Mix (2)", createdAt = 0),
                    PlaylistEntity(id = 3, name = "Old", createdAt = 0, deletedAt = 1),
                )

            val id = repository.importM3uPlaylist("Mix", listOf(2, 1))
            repository.importM3uPlaylist("Old", emptyList())

            assertEquals(listOf("Mix (3)", "Old"), dao.insertedNames)
            assertEquals(listOf(2L, 1L), dao.order(id))
        }

    /** Holds `playlist_songs`, with every song visible. */
    private class MembershipDao : FakePlaylistDao() {
        private var rows = emptyList<PlaylistSongCrossRef>()
        val insertedNames = mutableListOf<String>()
        var touches = 0

        fun hold(vararg songIds: Long) {
            rows = songIds.mapIndexed { i, id -> PlaylistSongCrossRef(0, PLAYLIST, id, i) }
        }

        fun order(playlistId: Long = PLAYLIST): List<Long> = of(playlistId).map { it.songId }

        fun positions(): Set<Int> = of(PLAYLIST).map { it.position }.toSet()

        private fun of(playlistId: Long) =
            rows.filter { it.playlistId == playlistId }.sortedBy { it.position }

        override suspend fun insertPlaylist(playlist: PlaylistEntity): Long {
            insertedNames += playlist.name
            return super.insertPlaylist(playlist)
        }

        override suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef) {
            rows = rows + crossRef
        }

        override suspend fun removeSongFromPlaylist(
            playlistId: Long,
            songId: Long,
        ) {
            rows = rows.filterNot { it.playlistId == playlistId && it.songId == songId }
        }

        override suspend fun clearPlaylistSongs(playlistId: Long) {
            rows = rows.filterNot { it.playlistId == playlistId }
        }

        override suspend fun replacePlaylistSongs(songs: List<PlaylistSongCrossRef>) {
            rows = rows + songs
        }

        override fun getSongCountForPlaylist(playlistId: Long): Flow<Int> =
            flowOf(of(playlistId).size)

        override suspend fun getNextPosition(playlistId: Long): Int =
            of(playlistId).lastOrNull()?.let { it.position + 1 } ?: 0

        override suspend fun isSongInPlaylist(
            playlistId: Long,
            songId: Long,
        ): Boolean = songId in order(playlistId)

        override suspend fun getSongsForPlaylistList(playlistId: Long): List<Song> =
            order(playlistId).map(::song)

        override suspend fun touchPlaylist(
            playlistId: Long,
            modifiedAT: Long,
        ) {
            touches++
        }

        private fun song(id: Long) =
            Song(
                id = id,
                title = "Song $id",
                artist = "Artist",
                albumArtist = "Artist",
                album = "Album",
                albumId = 1,
                duration = 200_000,
                trackNumber = 1,
                year = 2024,
                dateAdded = 0,
                contentUri = null,
                albumArtUri = null,
            )
    }

    private companion object {
        const val PLAYLIST = 1L
    }
}
