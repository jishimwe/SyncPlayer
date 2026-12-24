package com.jpishimwe.syncplayer.data.local

import android.database.sqlite.SQLiteException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The batch rating write and its undo (#215), on a real database. */
@RunWith(AndroidJUnit4::class)
class SongRatingDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var songDao: SongDao
    private lateinit var ratingDao: SongRatingDao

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
        ratingDao = database.songRatingDao()
    }

    @After
    fun tearDown() = database.close()

    private suspend fun rows(): Map<Long, Song> =
        songDao.getAllSongRowsIncludingDeleted().associateBy { it.id }

    @Test
    fun rateAll_ratesOnlyTheGivenSongs_andReturnsWhatTheyHad() =
        runBlocking {
            songDao.insertAll(listOf(song(1, 0), song(2, 2), song(3, 5)))

            val previous = ratingDao.rateAll(listOf(1L, 3L, 3L, 99L), 4, modifiedAt = NOW)

            assertEquals(mapOf(1L to 0, 3L to 5), previous)
            val rows = rows()
            assertEquals(listOf(4, 2, 4), listOf(1L, 2L, 3L).map { rows.getValue(it).rating })
            assertEquals(
                listOf(NOW, BEFORE, NOW),
                listOf(1L, 2L, 3L).map { rows.getValue(it).lastModified },
            )
        }

    /** 33,000 ids: past the 32,766 parameters the newest SQLite takes, let alone the old 999. */
    @Test
    fun rateAllAndRestoreAll_workPastTheParameterLimit() =
        runBlocking {
            val ids = (1L..33_000L).toList()
            songDao.insertAll(ids.map { song(it, rating = (it % 6).toInt()) })

            val previous = ratingDao.rateAll(ids, 3, modifiedAt = NOW)

            assertEquals(ids.size, previous.size)
            assertTrue(rows().values.all { it.rating == 3 && it.lastModified == NOW })

            ratingDao.restoreAll(previous, batchRating = 3, modifiedAt = NOW + 1)

            assertTrue(
                rows().values.all {
                    it.rating == (it.id % 6).toInt() && it.lastModified == NOW + 1
                },
            )
        }

    @Test
    fun rateAll_thatFailsInALaterChunk_leavesEverySongAsItWas() {
        val ids = (1L..1_200L).toList()
        runBlocking { songDao.insertAll(ids.map { song(it, rating = 2) }) }
        failWhenUpdating(songId = 1_100)

        assertThrows(SQLiteException::class.java) {
            runBlocking { ratingDao.rateAll(ids, 5, modifiedAt = NOW) }
        }

        val rows = runBlocking { rows() }
        assertTrue(rows.values.all { it.rating == 2 && it.lastModified == BEFORE })
    }

    @Test
    fun restoreAll_thatFailsPartWay_leavesTheNewRatings() {
        runBlocking {
            songDao.insertAll(listOf(song(1, 1), song(2, 2), song(3, 3)))
        }
        val previous =
            runBlocking { ratingDao.rateAll(listOf(1L, 2L, 3L), 5, modifiedAt = NOW) }
        failWhenUpdating(songId = 3)

        assertThrows(SQLiteException::class.java) {
            runBlocking { ratingDao.restoreAll(previous, batchRating = 5, modifiedAt = NOW + 1) }
        }

        val rows = runBlocking { rows() }
        assertTrue(rows.values.all { it.rating == 5 && it.lastModified == NOW })
    }

    @Test
    fun restoreAll_keepsARatingGivenAfterTheBatch() =
        runBlocking {
            songDao.insertAll(listOf(song(1, 1), song(2, 2)))
            val previous = ratingDao.rateAll(listOf(1L, 2L), 5, modifiedAt = NOW)
            songDao.setRating(2L, 3, modifiedAt = NOW + 1)

            ratingDao.restoreAll(previous, batchRating = 5, modifiedAt = NOW + 2)

            val rows = rows()
            assertEquals(listOf(1, 3), listOf(1L, 2L).map { rows.getValue(it).rating })
            assertEquals(
                listOf(NOW + 2, NOW + 1),
                listOf(1L, 2L).map { rows.getValue(it).lastModified },
            )
        }

    private fun failWhenUpdating(songId: Long) {
        database.openHelper.writableDatabase.execSQL(
            "CREATE TRIGGER fail_update BEFORE UPDATE ON songs WHEN NEW.id = $songId " +
                "BEGIN SELECT RAISE(ABORT, 'forced failure'); END",
        )
    }

    private fun song(
        id: Long,
        rating: Int,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 1L,
        duration = 200_000L,
        trackNumber = 1,
        year = 2024,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
        rating = rating,
        lastModified = BEFORE,
    )

    private companion object {
        const val BEFORE = 1_000L
        const val NOW = 2_000L
    }
}
