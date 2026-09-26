package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongOverrideDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var songDao: SongDao
    private lateinit var overrideDao: SongOverrideDao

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
        overrideDao = database.songOverrideDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun upsertAndGet_returnsLiveOverride() =
        runTest {
            val song = testSong(1)
            songDao.insertAll(listOf(song))

            val override = SongOverrideEntity(songId = 1L, title = "New Title", lastModified = t0)
            overrideDao.upsert(override)

            val fetched = overrideDao.get(1L).first()
            assertNotNull(fetched)
            assertEquals("New Title", fetched?.title)
            assertNull(fetched?.artist)
        }

    @Test
    fun tombstone_marksOverrideDeleted() =
        runTest {
            val song = testSong(1)
            songDao.insertAll(listOf(song))

            val override = SongOverrideEntity(songId = 1L, title = "New Title", lastModified = t0)
            overrideDao.upsert(override)

            overrideDao.tombstone(1L, t0 + 100)

            val fetched = overrideDao.get(1L).first()
            assertNull(fetched)
        }

    /** #149: a clear leaves no stale value behind for a push or a later read to resurface. */
    @Test
    fun tombstone_nullsEveryFieldAndStampsTheClearTime() =
        runTest {
            songDao.insertAll(listOf(testSong(1)))
            overrideDao.upsert(
                SongOverrideEntity(
                    songId = 1L,
                    title = "T",
                    artist = "A",
                    albumArtist = "AA",
                    album = "Al",
                    lastModified = t0,
                ),
            )

            overrideDao.tombstone(1L, t0 + 100)

            assertEquals(
                SongOverrideEntity(songId = 1L, lastModified = t0 + 100, deletedAt = t0 + 100),
                overrideDao.getRow(1L),
            )
        }

    @Test
    fun repointSongId_movesOverrideToNewSongId() =
        runTest {
            val song1 = testSong(1)
            val song2 = testSong(2)
            songDao.insertAll(listOf(song1, song2))

            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, title = "Override 1", lastModified = t0),
            )
            overrideDao.repointSongId(fromId = 1L, toId = 2L)

            assertNull(overrideDao.get(1L).first())
            val repointed = overrideDao.get(2L).first()
            assertNotNull(repointed)
            assertEquals("Override 1", repointed?.title)
        }

    @Test
    fun getModifiedSince_returnsOnlyRecentModifications() =
        runTest {
            val song1 = testSong(1)
            val song2 = testSong(2)
            songDao.insertAll(listOf(song1, song2))

            overrideDao.upsert(SongOverrideEntity(songId = 1L, title = "Old", lastModified = t0))
            overrideDao.upsert(
                SongOverrideEntity(
                    songId = 2L,
                    title = "New",
                    lastModified =
                        t0 + 500,
                ),
            )

            val modified = overrideDao.getModifiedSince(t0 + 100)
            assertEquals(1, modified.size)
            assertEquals(2L, modified.first().songId)
        }

    private fun testSong(id: Long) =
        Song(
            id = id,
            title = "Title $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 10,
            duration = 180_000,
            trackNumber = 1,
            disc = 1,
            year = 2024,
            dateAdded = t0,
            contentUri = null,
            albumArtUri = null,
            displayName = "file_$id.mp3",
        )
}
