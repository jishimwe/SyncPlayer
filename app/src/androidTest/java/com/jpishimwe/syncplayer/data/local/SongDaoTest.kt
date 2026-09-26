package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.Song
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

    // ── getAllAlbums ──────────────────────────────────────────────────────────

    @Test
    fun getAllAlbums_groupsByAlbumId() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "Song 1", albumId = 10, album = "Album A"),
                    testSong(2, "Song 2", albumId = 10, album = "Album A"),
                    testSong(3, "Song 3", albumId = 20, album = "Album B"),
                ),
            )

            val albums = dao.getAllAlbums().first()
            assertEquals(2, albums.size)
            val albumA = albums.find { it.name == "Album A" }!!
            assertEquals(2, albumA.songCount)
            assertEquals(10L, albumA.id)
        }

    @Test
    fun getAllAlbums_sortedByAlbumNameAsc() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "S1", albumId = 2, album = "Zebra"),
                    testSong(2, "S2", albumId = 1, album = "Apple"),
                ),
            )

            val albums = dao.getAllAlbums().first()
            assertEquals("Apple", albums[0].name)
            assertEquals("Zebra", albums[1].name)
        }

    // ── getAllArtists ─────────────────────────────────────────────────────────

    @Test
    fun getAllArtists_groupsByArtist() =
        runTest {
            dao.insertAll(
                listOf(
                    // Distinct album names: albums group on (album, albumArtist), not albumId (#129).
                    testSong(1, "S1", artist = "Artist X", album = "X1", albumId = 1),
                    testSong(2, "S2", artist = "Artist X", album = "X2", albumId = 2),
                    testSong(3, "S3", artist = "Artist Y", album = "Y1", albumId = 3),
                ),
            )

            val artists = dao.getAllArtists().first()
            assertEquals(2, artists.size)
            val artistX = artists.find { it.name == "Artist X" }!!
            assertEquals(2, artistX.songCount)
            assertEquals(2, artistX.albumCount)
        }

    // #89: the query GROUPs BY name (albumArtist) but used to ORDER BY artist, which is not
    // the grouping key -- the sort key came from an arbitrary row of each group and could
    // disagree with the name actually displayed. A compilation's track `artist` values are
    // deliberately alphabetically after the solo artist's own `artist`, so no matter which row
    // SQLite picks as that group's representative, ordering by `artist` puts the compilation
    // second while the displayed names ("AAA Compilation", "ZZZ Solo") sort it first.
    @Test
    fun getAllArtists_ordersByDisplayedNameNotTrackArtist() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(
                        1,
                        "S1",
                        artist = "Yankee",
                        albumArtist = "AAA Compilation",
                        albumId = 1,
                    ),
                    testSong(
                        2,
                        "S2",
                        artist = "Zulu",
                        albumArtist = "AAA Compilation",
                        albumId = 2,
                    ),
                    testSong(3, "S3", artist = "Alpha", albumArtist = "ZZZ Solo", albumId = 3),
                ),
            )

            val names = dao.getAllArtists().first().map { it.name }
            assertEquals(listOf("AAA Compilation", "ZZZ Solo"), names)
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

    // ── searchAlbums ──────────────────────────────────────────────────────────

    @Test
    fun searchAlbums_matchesByAlbumName() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "S1", albumId = 1, album = "Abbey Road"),
                    testSong(2, "S2", albumId = 2, album = "Thriller"),
                ),
            )

            val result = dao.searchAlbums("Abbey").first()
            assertEquals(1, result.size)
            assertEquals("Abbey Road", result[0].name)
        }

    // ── searchArtists ─────────────────────────────────────────────────────────

    @Test
    fun searchArtists_matchesByArtistName() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "S1", artist = "Queen"),
                    testSong(2, "S2", artist = "Queen"),
                    testSong(3, "S3", artist = "Beatles"),
                ),
            )

            val result = dao.searchArtists("Queen").first()
            assertEquals(1, result.size)
            assertEquals("Queen", result[0].name)
            assertEquals(2, result[0].songCount)
        }

    // Task 25b: searchArtists used to group and filter on `artist`, while getAllArtists groups
    // on `albumArtist` -- two different populations. A compilation/featured-artist song (track
    // artist differs from album artist) is what tells the two queries apart.
    @Test
    fun searchArtists_groupsByAlbumArtistLikeGetAllArtists() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(
                        1,
                        "S1",
                        artist = "Feat Artist",
                        albumArtist = "Various Artists",
                        albumId = 1,
                    ),
                    testSong(
                        2,
                        "S2",
                        artist = "Various Artists",
                        albumArtist = "Various Artists",
                        albumId = 2,
                    ),
                ),
            )

            val allArtists = dao.getAllArtists().first()
            val searched = dao.searchArtists("Various").first()

            // Under the old artist-grouped query this would have matched only song 2 (whose
            // `artist` column contains "Various"), giving songCount 1 -- not the 2 both queries
            // agree on once both group by albumArtist.
            assertEquals(1, searched.size)
            assertEquals(allArtists.single().name, searched[0].name)
            assertEquals(allArtists.single().songCount, searched[0].songCount)
            assertEquals(2, searched[0].songCount)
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
    fun getAllAlbums_excludesSoftDeletedRows() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "A", album = "Kept", albumId = 1),
                    testSong(2, "B", album = "Dropped", albumId = 2),
                ),
            )
            dao.softDeleteSongs(listOf(2L), at = 1L)

            assertEquals(listOf("Kept"), dao.getAllAlbums().first().map { it.name })
        }

    @Test
    fun getAlbumCount_agreesWithGetAllAlbumsAfterSoftDelete() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "A", albumId = 1),
                    testSong(2, "B", albumId = 2),
                    testSong(3, "C", albumId = 3),
                ),
            )
            dao.softDeleteSongs(listOf(2L, 3L), at = 1L)

            // The count is the library strip's denominator; if it drifts from the list the
            // user sees "1 of 3" over a one-tile grid.
            assertEquals(dao.getAllAlbums().first().size, dao.getAlbumCount().first())
            assertEquals(1, dao.getAlbumCount().first())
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
    fun searchAlbums_excludesSoftDeletedRows_andStillMatchesEitherField() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "A", artist = "Zephyr", album = "Live", albumId = 1),
                    testSong(2, "B", artist = "Other", album = "Zephyr Nights", albumId = 2),
                    testSong(3, "C", artist = "Zephyr", album = "Gone", albumId = 3),
                ),
            )
            dao.softDeleteSongs(listOf(3L), at = 1L)

            assertEquals(
                setOf(1L, 2L),
                dao
                    .searchAlbums("Zephyr")
                    .first()
                    .map { it.id }
                    .toSet(),
            )
        }

    @Test
    fun getAlbumsByArtist_excludesSoftDeleted_andStillMatchesEitherArtistColumn() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "A", artist = "Nick", albumArtist = "Various", albumId = 1),
                    testSong(2, "B", artist = "Someone", albumArtist = "Nick", albumId = 2),
                    testSong(3, "C", artist = "Nick", albumArtist = "Various", albumId = 3),
                ),
            )
            dao.softDeleteSongs(listOf(3L), at = 1L)

            assertEquals(
                setOf(1L, 2L),
                dao
                    .getAlbumsByArtist("Nick")
                    .first()
                    .map { it.id }
                    .toSet(),
            )
        }

    // ── #158: the album/artist projections, unified into `album_summaries` /
    // `artist_summaries` views, must no longer drift by call site ────────────────────────────

    // `getAllAlbums`/`searchAlbums` used to select the raw track `artist`, while
    // `getAlbumsByArtist` selected `albumArtist` -- so a compilation's Album.artist read
    // differently depending on which screen asked. All three now read the same view, so they
    // must agree, and that agreed value must be the album artist, not an arbitrary track's.
    @Test
    fun compilationAlbum_reportsSameArtistThroughAllThreeAlbumPaths() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(
                        1,
                        "Track 1",
                        artist = "Guest A",
                        albumArtist = "Various Artists",
                        album = "Now That's What I Call Music",
                        albumId = 1,
                    ),
                    testSong(
                        2,
                        "Track 2",
                        artist = "Guest B",
                        albumArtist = "Various Artists",
                        album = "Now That's What I Call Music",
                        albumId = 1,
                    ),
                ),
            )

            val fromGetAll = dao.getAllAlbums().first().single()
            val fromSearch = dao.searchAlbums("Now That").first().single()
            val fromByArtist = dao.getAlbumsByArtist("Various Artists").first().single()

            assertEquals("Various Artists", fromGetAll.artist)
            assertEquals(fromGetAll.artist, fromSearch.artist)
            assertEquals(fromGetAll.artist, fromByArtist.artist)
        }

    // Collapsing the album queries onto `album_summaries` (#158) briefly narrowed album search to
    // the album's credited artist, because post-`GROUP BY` the view carries no per-track `artist`.
    // That dropped a real affordance: a guest performer's name no longer found the compilation
    // they appear on. `searchAlbums` reaches back into `songs` through a subquery to keep it.
    @Test
    fun searchAlbums_stillMatchesAGuestTrackArtistNotJustTheAlbumArtist() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(
                        1,
                        "Track 1",
                        artist = "Guest A",
                        albumArtist = "Various Artists",
                        album = "Now That's What I Call Music",
                        albumId = 1,
                    ),
                    testSong(
                        2,
                        "Track 2",
                        artist = "Guest B",
                        albumArtist = "Various Artists",
                        album = "Now That's What I Call Music",
                        albumId = 1,
                    ),
                ),
            )

            // The guest is a track artist only -- never the album artist, never in the album name.
            val byGuest = dao.searchAlbums("Guest B").first().single()
            assertEquals("Now That's What I Call Music", byGuest.name)
            // Still the album's credited artist, and still the album's real total.
            assertEquals("Various Artists", byGuest.artist)
            assertEquals(2, byGuest.songCount)

            // The album artist and the album name both still match.
            assertEquals(1, dao.searchAlbums("Various").first().size)
            assertEquals(1, dao.searchAlbums("Now That").first().size)
            assertEquals(0, dao.searchAlbums("Nobody").first().size)
        }

    // `getAlbumsByArtist` used to `GROUP BY` only the rows matching the artist filter, so a
    // guest-featured track's album undercounted -- 1 song rather than the album's real total.
    // Filtering post-aggregation over `album_summaries` fixes that as a consequence of sharing
    // one projection.
    @Test
    fun getAlbumsByArtist_reportsTheFullAlbumSongCount_notJustTheMatchingTracks() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(
                        1,
                        "Track 1",
                        artist = "Guest Feature",
                        albumArtist = "Headliner",
                        albumId = 1,
                    ),
                    testSong(
                        2,
                        "Track 2",
                        artist = "Headliner",
                        albumArtist = "Headliner",
                        albumId = 1,
                    ),
                ),
            )

            val album = dao.getAlbumsByArtist("Guest Feature").first().single()
            assertEquals(2, album.songCount)
        }

    // `getAllArtists` ordered by the displayed `name` (the grouping key); `searchArtists`
    // ordered by the raw `artist` column, which was not even in its own projection. Filtering
    // the Artists tab must not silently reorder it.
    @Test
    fun searchArtists_keepsGetAllArtistsOrderUnderAFilter() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "T1", artist = "Zulu", albumArtist = "AAA Band", albumId = 1),
                    testSong(2, "T2", artist = "Alpha", albumArtist = "ZZZ Band", albumId = 2),
                ),
            )

            val allNames = dao.getAllArtists().first().map { it.name }
            val filteredNames = dao.searchArtists("Band").first().map { it.name }

            assertEquals(listOf("AAA Band", "ZZZ Band"), allNames)
            assertEquals(allNames, filteredNames)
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
