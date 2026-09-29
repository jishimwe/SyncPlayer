package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Covers the two things reconciliation (#91) needs of listening history: that a tombstoned song
 * leaves every history-derived view, and that a re-linked song takes its history with it.
 */
@RunWith(AndroidJUnit4::class)
class ListeningHistoryDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var dao: ListeningHistoryDao
    private lateinit var songDao: SongDao

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        dao = database.listeningHistoryDao()
        songDao = database.songDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun getRecentlyPlayed_excludesSoftDeletedSongs() =
        runTest {
            songDao.insertAll(listOf(testSong(1, "Kept"), testSong(2, "Gone")))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 100))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 2, playedAt = 200))

            songDao.softDeleteSongs(listOf(2L), at = 300L)

            assertEquals(listOf("Kept"), dao.getRecentlyPlayed().first().map { it.title })
        }

    @Test
    fun getRecentlyPlayedAlbums_excludesSoftDeletedSongs() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, "A", album = "Kept", albumId = 1),
                    testSong(2, "B", album = "Gone", albumId = 2),
                ),
            )
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 100))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 2, playedAt = 200))

            songDao.softDeleteSongs(listOf(2L), at = 300L)

            assertEquals(listOf("Kept"), dao.getRecentlyPlayedAlbums().first().map { it.name })
        }

    /**
     * B12 (#129): songs played from two of one album's MediaStore ids make one recent-album row,
     * credited to the album artist -- not one row per id, and not a track's guest performer.
     */
    @Test
    fun getRecentlyPlayedAlbums_groupsASplitAlbumOnce_underItsAlbumArtist() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, "Bad", artist = "MJ", album = "Ultimate", albumId = 700),
                    testSong(
                        2,
                        "Duet",
                        artist = "Guest",
                        album = "Ultimate",
                        albumId = 400,
                        albumArtist = "MJ",
                    ),
                ),
            )
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 100))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 2, playedAt = 200))

            val albums = dao.getRecentlyPlayedAlbums().first()
            assertEquals(1, albums.size)
            assertEquals("MJ", albums.single().artist)
            assertEquals(400L, albums.single().id)
            assertEquals(2, albums.single().songCount)
        }

    @Test
    fun getRecentlyPlayedArtists_excludesSoftDeletedSongs() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, "A", artist = "Kept"),
                    testSong(2, "B", artist = "Gone"),
                ),
            )
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 100))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 2, playedAt = 200))

            songDao.softDeleteSongs(listOf(2L), at = 300L)

            assertEquals(listOf("Kept"), dao.getRecentlyPlayedArtists().first().map { it.name })
        }

    @Test
    fun repointSongId_movesHistory() =
        runTest {
            songDao.insertAll(listOf(testSong(1, "Old"), testSong(2, "New")))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 100))
            dao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 200))

            dao.repointSongId(fromId = 1L, toId = 2L)

            // Both events follow the track to its new id -- a re-ID must not cost the user
            // their history, which is what the History tab is built from.
            val history = dao.getHistorySince(0L)
            assertEquals(2, history.size)
            assertTrue(history.all { it.songId == 2L })

            songDao.deleteByIds(listOf(1L))
            assertEquals(listOf("New"), dao.getRecentlyPlayed().first().map { it.title })
        }

    private fun testSong(
        id: Long,
        title: String,
        artist: String = "Artist",
        album: String = "Album",
        albumId: Long = 1,
        albumArtist: String = artist,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        albumId = albumId,
        duration = 200_000,
        trackNumber = 1,
        year = 2024,
        dateAdded = 1000L,
        contentUri = "content://media/external/audio/media/$id",
        albumArtUri = "content://media/external/audio/albumart/$albumId",
        displayName = "$title.mp3",
    )
}
