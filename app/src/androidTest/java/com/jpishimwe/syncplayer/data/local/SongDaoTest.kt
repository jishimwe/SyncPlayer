package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.escapedForLike
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var dao: SongDao

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        dao = database.songDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    // ── getAllSongs ────────────────────────────────────────────────────────────

    @Test
    fun getAllSongs_returnsEmptyListWhenNothingInserted() =
        runTest {
            assertTrue(dao.getAllSongs().first().isEmpty())
        }

    @Test
    fun getAllSongs_returnsSortedByTitleAsc() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Zebra"), testSong(2, "Apple"), testSong(3, "Mango")))

            val result = dao.getAllSongs().first()
            assertEquals(listOf("Apple", "Mango", "Zebra"), result.map { it.title })
        }

    // ── getSongById ───────────────────────────────────────────────────────────

    @Test
    fun getSongById_returnsCorrectSong() =
        runTest {
            dao.insertAll(listOf(testSong(42, "My Song")))

            val song = dao.getSongById(42).first()
            assertEquals(42L, song?.id)
            assertEquals("My Song", song?.title)
        }

    @Test
    fun getSongById_returnsNullForMissingId() =
        runTest {
            assertNull(dao.getSongById(999).first())
        }

    // ── getSongsByIds ─────────────────────────────────────────────────────────

    @Test
    fun getSongsByIds_returnsOnlyRequestedIds() =
        runTest {
            dao.insertAll(listOf(testSong(1, "A"), testSong(2, "B"), testSong(3, "C")))

            val result = dao.getSongsByIds(listOf(1L, 3L)).first()
            assertEquals(2, result.size)
            assertTrue(result.map { it.id }.containsAll(listOf(1L, 3L)))
        }

    // ── getSongsByAlbum ───────────────────────────────────────────────────────

    @Test
    fun getSongsByAlbum_filtersCorrectlyAndSortsByTrackNumber() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "S1", albumId = 10, trackNumber = 2),
                    testSong(2, "S2", albumId = 10, trackNumber = 1),
                    // A different album, by name -- albums group on (album, albumArtist) (#129).
                    testSong(3, "S3", album = "Other", albumId = 20),
                ),
            )

            val result = dao.getSongsByAlbum(10).first()
            assertEquals(2, result.size)
            assertEquals(1, result[0].trackNumber)
        }

    // #96: a multi-disc album orders by (disc, trackNumber), so disc 1 track 2 precedes
    // disc 2 track 1 even though the raw track numerals would sort the other way.
    @Test
    fun getSongsByAlbum_ordersByDiscThenTrackNumber() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "D2T1", albumId = 10, disc = 2, trackNumber = 1),
                    testSong(2, "D1T2", albumId = 10, disc = 1, trackNumber = 2),
                    testSong(3, "D1T1", albumId = 10, disc = 1, trackNumber = 1),
                ),
            )

            val result = dao.getSongsByAlbum(10).first()
            assertEquals(listOf("D1T1", "D1T2", "D2T1"), result.map { it.title })
        }

    // ── getSongsByArtist ──────────────────────────────────────────────────────

    @Test
    fun getSongsByArtist_filtersCorrectly() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "S1", artist = "Beatles"),
                    testSong(2, "S2", artist = "Beatles"),
                    testSong(3, "S3", artist = "Rolling Stones"),
                ),
            )

            val result = dao.getSongsByArtist("Beatles").first()
            assertEquals(2, result.size)
            assertTrue(result.all { it.artist == "Beatles" })
        }

    // ── deleteAll ─────────────────────────────────────────────────────────────

    @Test
    fun deleteAll_removesAllSongs() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Song 1"), testSong(2, "Song 2")))
            dao.deleteAll()

            assertTrue(dao.getAllSongs().first().isEmpty())
        }

    // ── incrementPlayCount ────────────────────────────────────────────────────

    @Test
    fun incrementPlayCount_incrementsCorrectly() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Song")))
            val now = System.currentTimeMillis()
            dao.incrementPlayCount(1L, now)
            dao.incrementPlayCount(1L, now)

            val song = dao.getSongById(1L).first()!!
            assertEquals(2, song.playCount)
        }

    // ── setRating ─────────────────────────────────────────────────────────────

    @Test
    fun setRating_updatesCorrectly() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Song")))
            dao.setRating(1L, 5, System.currentTimeMillis())

            val song = dao.getSongById(1L).first()!!
            assertEquals(5, song.rating)
        }

    // ── getRating ─────────────────────────────────────────────────────────────

    @Test
    fun getRating_returnsCurrentRating() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Song")))
            dao.setRating(1L, 3, System.currentTimeMillis())

            assertEquals(3, dao.getRating(1L).first())
        }

    @Test
    fun getRating_returnsNullForUnknownSong() =
        runTest {
            assertNull(dao.getRating(999L).first())
        }

    // ── applySyncDelta ────────────────────────────────────────────────────────

    @Test
    fun applySyncDelta_overwritesPlayCountAndRating() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Song")))
            val now = System.currentTimeMillis()
            dao.applySyncDelta(
                songId = 1L,
                playCount = 42,
                rating = 5,
                playedAt = now,
                modifiedAt = now,
            )

            val song = dao.getSongById(1L).first()!!
            assertEquals(42, song.playCount)
            assertEquals(5, song.rating)
        }

    // ── getSongsByMinRating ───────────────────────────────────────────────────

    @Test
    fun getSongsByMinRating_returnsOnlySongsWithRatingAtLeast4() =
        runTest {
            dao.insertAll(listOf(testSong(1, "A"), testSong(2, "B"), testSong(3, "C")))
            val now = System.currentTimeMillis()
            dao.setRating(1L, 5, now)
            dao.setRating(2L, 4, now)
            dao.setRating(3L, 3, now)

            val favorites = dao.getSongsByMinRating(4).first()
            assertEquals(2, favorites.size)
            assertTrue(favorites.none { it.id == 3L })
        }

    // ── getMostPlayedSongs ────────────────────────────────────────────────────

    @Test
    fun getMostPlayedSongs_excludesSongsWithZeroPlayCount() =
        runTest {
            dao.insertAll(listOf(testSong(1, "A"), testSong(2, "B")))
            dao.incrementPlayCount(1L, System.currentTimeMillis())

            val result = dao.getMostPlayedSongs().first()
            assertEquals(1, result.size)
            assertEquals(1L, result[0].id)
        }

    @Test
    fun getMostPlayedSongs_orderedByPlayCountDesc() =
        runTest {
            dao.insertAll(listOf(testSong(1, "A"), testSong(2, "B"), testSong(3, "C")))
            val now = System.currentTimeMillis()
            dao.incrementPlayCount(1L, now)
            dao.incrementPlayCount(3L, now)
            dao.incrementPlayCount(3L, now)

            val result = dao.getMostPlayedSongs().first()
            assertEquals(3L, result[0].id) // play count 2
            assertEquals(1L, result[1].id) // play count 1
        }

    // ── searchSongs ───────────────────────────────────────────────────────────

    @Test
    fun searchSongs_matchesByTitle() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "Bohemian Rhapsody"),
                    testSong(2, "Stairway to Heaven"),
                ),
            )

            val result = dao.searchSongs("Bohemian").first()
            assertEquals(1, result.size)
            assertEquals(1L, result[0].id)
        }

    @Test
    fun searchSongs_matchesByArtist() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "Song A", artist = "Queen"),
                    testSong(2, "Song B", artist = "Led Zeppelin"),
                ),
            )

            val result = dao.searchSongs("Queen").first()
            assertEquals(1, result.size)
        }

    @Test
    fun searchSongs_isCaseInsensitive() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Bohemian Rhapsody")))

            val result = dao.searchSongs("bohemian").first()
            assertEquals(1, result.size)
        }

    @Test
    fun searchSongs_returnsEmptyForNoMatch() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Bohemian Rhapsody")))

            assertTrue(dao.searchSongs("xyz123").first().isEmpty())
        }

    // #182: `%`, `_` and `\` are ordinary characters. Each case puts one in each of the three columns
    // and keeps a row that only the unescaped wildcard would also find.
    @Test
    fun searchSongs_treatsWildcardsAndBackslashAsOrdinaryCharacters() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "100% Pure"),
                    testSong(2, "Two", artist = "100% Band"),
                    testSong(3, "Three", album = "100% Hits"),
                    testSong(4, "100 Miles"),
                    testSong(5, "a_b"),
                    testSong(6, "Six", artist = "a_b"),
                    testSong(7, "Seven", album = "a_b"),
                    testSong(8, "axb"),
                    testSong(9, """c\d"""),
                    testSong(10, "Ten", artist = """c\d"""),
                    testSong(11, "Eleven", album = """c\d"""),
                    testSong(12, "cd"),
                ),
            )

            suspend fun ids(typed: String) =
                dao
                    .searchSongs(typed.escapedForLike())
                    .first()
                    .map { it.id }
                    .toSet()

            assertEquals(setOf(1L, 2L, 3L), ids("100%"))
            assertEquals(setOf(1L, 2L, 3L), ids("%"))
            assertEquals(setOf(5L, 6L, 7L), ids("a_b"))
            assertEquals(setOf(5L, 6L, 7L), ids("_"))
            assertEquals(setOf(9L, 10L, 11L), ids("""c\d"""))
            assertEquals(setOf(9L, 10L, 11L), ids("""\"""))
        }

    // ── tombstones (#91) ──────────────────────────────────────────────────────

    @Test
    fun softDeleteSongs_setsDeletedAtAndLastModified() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Gone"), testSong(2, "Here")))

            dao.softDeleteSongs(listOf(1L), at = 5_000L)

            val rows = dao.getAllSongRowsIncludingDeleted().associateBy { it.id }
            assertEquals(5_000L, rows.getValue(1L).deletedAt)
            // lastModified moves too, or sync's last-write-wins would never see the change.
            assertEquals(5_000L, rows.getValue(1L).lastModified)
            assertEquals(0L, rows.getValue(2L).deletedAt)
        }

    @Test
    fun clearMissing_resurrectsATombstone() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Gone")))
            dao.setRating(1L, 5, System.currentTimeMillis())
            dao.markMissing(listOf(1L), at = 1_000L)
            dao.softDeleteSongs(listOf(1L), at = 2_000L)
            assertTrue(dao.getAllSongs().first().isEmpty())

            dao.clearMissing(listOf(1L))

            val song = dao.getAllSongs().first().single()
            assertEquals(0L, song.deletedAt)
            assertEquals(0L, song.firstMissedAt)
            // The whole point of a tombstone over a delete: user data survives the round trip.
            assertEquals(5, song.rating)
        }

    @Test
    fun markMissing_stampsOnlyRowsNotAlreadyMissing() =
        runTest {
            dao.insertAll(listOf(testSong(1, "A"), testSong(2, "B")))
            dao.markMissing(listOf(1L), at = 1_000L)

            // A continuing streak must keep measuring from the first miss, not restart.
            dao.markMissing(listOf(1L, 2L), at = 9_000L)

            val rows = dao.getAllSongRowsIncludingDeleted().associateBy { it.id }
            assertEquals(1_000L, rows.getValue(1L).firstMissedAt)
            assertEquals(9_000L, rows.getValue(2L).firstMissedAt)
        }

    @Test
    fun deleteByIds_removesOnlyTheGivenRows() =
        runTest {
            dao.insertAll(listOf(testSong(1, "A"), testSong(2, "B"), testSong(3, "C")))

            dao.deleteByIds(listOf(1L, 3L))

            assertEquals(listOf(2L), dao.getAllSongRowsIncludingDeleted().map { it.id })
        }

    @Test
    fun getAllSongs_excludesSoftDeletedRows() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Gone"), testSong(2, "Here")))
            dao.softDeleteSongs(listOf(1L), at = 1L)

            assertEquals(listOf("Here"), dao.getAllSongs().first().map { it.title })
        }

    @Test
    fun getSongsByAlbum_excludesSoftDeletedRows() =
        runTest {
            dao.insertAll(
                listOf(testSong(1, "A", albumId = 9), testSong(2, "B", albumId = 9)),
            )
            dao.softDeleteSongs(listOf(1L), at = 1L)

            assertEquals(listOf("B"), dao.getSongsByAlbum(9L).first().map { it.title })
        }

    @Test
    fun getSongsByArtist_excludesSoftDeleted_andStillMatchesEitherArtistColumn() =
        runTest {
            // R8's OR-precedence regression. Without brackets round the disjunction the
            // deletedAt predicate binds to `albumArtist` alone, so the tombstoned row keeps
            // showing through its `artist` match -- invisible unless a tombstoned row matches
            // on `artist` while a live row matches on `albumArtist`, as here.
            dao.insertAll(
                listOf(
                    testSong(1, "ByArtist", artist = "Nick", albumArtist = "Various"),
                    testSong(2, "ByAlbumArtist", artist = "Someone", albumArtist = "Nick"),
                    testSong(3, "Tombstoned", artist = "Nick", albumArtist = "Various"),
                ),
            )
            dao.softDeleteSongs(listOf(3L), at = 1L)

            val titles = dao.getSongsByArtist("Nick").first().map { it.title }
            assertEquals(setOf("ByArtist", "ByAlbumArtist"), titles.toSet())
        }

    @Test
    fun searchSongs_excludesSoftDeletedRows_andStillMatchesAnyField() =
        runTest {
            // Same hazard, three-way: the predicate must bracket all three LIKEs.
            dao.insertAll(
                listOf(
                    testSong(1, "Zephyr", artist = "A", album = "X"),
                    testSong(2, "Other", artist = "Zephyr Band", album = "X"),
                    testSong(3, "Other", artist = "A", album = "Zephyr Sessions"),
                    testSong(4, "Zephyr Dead", artist = "A", album = "X"),
                ),
            )
            dao.softDeleteSongs(listOf(4L), at = 1L)

            assertEquals(
                setOf(1L, 2L, 3L),
                dao
                    .searchSongs("Zephyr")
                    .first()
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test
    fun syncLiveRowsExcludeSoftDeleted_whileReconcileVariantIncludesThem() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Gone"), testSong(2, "Here")))
            dao.softDeleteSongs(listOf(1L), at = 1L)

            // SyncOrchestrator sees live rows only; the reconciler must still see the
            // tombstone, because it is a re-link candidate.
            assertEquals(listOf(2L), database.songSyncDao().getLiveRows().map { it.id })
            assertEquals(
                setOf(1L, 2L),
                dao.getAllSongRowsIncludingDeleted().map { it.id }.toSet(),
            )
        }

    @Test
    fun updateAudioMetadata_writesDiscAndDisplayName() =
        runTest {
            dao.insertAll(listOf(testSong(1, "Track", disc = 1, displayName = "old.mp3")))

            dao.updateAudioMetadata(
                id = 1L,
                title = "Track",
                artist = "Artist",
                albumArtist = "Artist",
                album = "Album",
                albumId = 1L,
                duration = 200_000,
                trackNumber = 3,
                disc = 2,
                year = 2024,
                dateAdded = 1000L,
                contentUri = "content://media/external/audio/media/1",
                albumArtUri = null,
                displayName = "new.mp3",
            )

            // Both columns were absent from the 11-column UPDATE; `disc` in particular meant a
            // multi-disc album could never be corrected on an existing install.
            val song = dao.getSongById(1L).first()!!
            assertEquals(2, song.disc)
            assertEquals("new.mp3", song.displayName)
        }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun testSong(
        id: Long,
        title: String,
        artist: String = "Artist",
        albumArtist: String = artist,
        album: String = "Album",
        albumId: Long = 1,
        trackNumber: Int = 1,
        disc: Int = 1,
        displayName: String = "$title.mp3",
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        albumId = albumId,
        duration = 200_000,
        trackNumber = trackNumber,
        disc = disc,
        year = 2024,
        dateAdded = 1000L,
        contentUri = "content://media/external/audio/media/$id",
        albumArtUri = "content://media/external/audio/albumart/$albumId",
        displayName = displayName,
    )
}
