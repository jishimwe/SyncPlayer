package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [SongSyncDao] against a real database (#93): with a title override, an artist alias and a
 * hide all in place, sync still reads the raw tags and still sees the hidden row. The unit fakes
 * cannot see this bug class -- only the real SQL decides which table a query reads.
 */
@RunWith(AndroidJUnit4::class)
class SongSyncDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var songDao: SongDao
    private lateinit var syncDao: SongSyncDao
    private lateinit var playlistDao: PlaylistDao

    private val t0 = 1_000_000L

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        songDao = database.songDao()
        syncDao = database.songSyncDao()
        playlistDao = database.playlistDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    private suspend fun seedHygiene() {
        songDao.insertAll(listOf(song(1, "trk01", "Variant"), song(2, "Second", "Other")))
        database.songOverrideDao().upsert(
            SongOverrideEntity(songId = 1L, title = "Real Name", lastModified = t0),
        )
        database.artistAliasDao().upsert(
            ArtistAliasEntity("Variant", "Canonical", lastModified = t0),
        )
        songDao.setHidden(2L, at = t0, modifiedAt = t0)
    }

    @Test
    fun getLiveRows_returnsRawTags_andIncludesHiddenRows() =
        runTest {
            seedHygiene()

            val rows = syncDao.getLiveRows().associateBy { it.id }
            assertEquals(setOf(1L, 2L), rows.keys)
            assertEquals("trk01", rows.getValue(1L).title)
            assertEquals("Variant", rows.getValue(1L).artist)
            assertEquals(t0, rows.getValue(2L).hiddenAt)
        }

    @Test
    fun getLiveRows_excludesTombstones() =
        runTest {
            songDao.insertAll(listOf(song(1, "Gone", "A"), song(2, "Here", "A")))
            songDao.softDeleteSongs(listOf(1L), at = t0)

            assertEquals(listOf(2L), syncDao.getLiveRows().map { it.id })
        }

    @Test
    fun getPlaylistSongRows_keepsAHiddenMember_inPositionOrder_withRawTags() =
        runTest {
            seedHygiene()
            val playlistId =
                playlistDao.insertPlaylist(
                    PlaylistEntity(name = "Mix", createdAt = t0),
                )
            playlistDao.replacePlaylistSongs(
                listOf(
                    PlaylistSongCrossRef(playlistId = playlistId, songId = 2L, position = 0),
                    PlaylistSongCrossRef(playlistId = playlistId, songId = 1L, position = 1),
                ),
            )

            val rows = syncDao.getPlaylistSongRows(playlistId)
            assertEquals(listOf(2L, 1L), rows.map { it.id })
            assertEquals("trk01", rows[1].title)
        }

    @Test
    fun hasPendingSongChanges_seesAHiddenRow() =
        runTest {
            seedHygiene()

            assertTrue(syncDao.hasPendingSongChanges(lastSync = t0 - 1))
        }

    private fun song(
        id: Long,
        title: String,
        artist: String,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        albumArtist = artist,
        album = "Album",
        albumId = 1,
        duration = 200_000,
        trackNumber = 1,
        year = 2024,
        dateAdded = t0,
        contentUri = null,
        albumArtUri = null,
        displayName = "$title.mp3",
    )
}
