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
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [LibrarySummaryDao]: the album and artist tiles over `album_summaries` / `artist_summaries`
 * (#158) and their counts. Moved out of `SongDaoTest` with the queries themselves.
 */
@RunWith(AndroidJUnit4::class)
class LibrarySummaryDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var dao: SongDao
    private lateinit var summaryDao: LibrarySummaryDao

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
        summaryDao = database.librarySummaryDao()
    }

    @After
    fun teardown() {
        database.close()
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

            val albums = summaryDao.getAllAlbums().first()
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

            val albums = summaryDao.getAllAlbums().first()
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

            val artists = summaryDao.getAllArtists().first()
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

            val names = summaryDao.getAllArtists().first().map { it.name }
            assertEquals(listOf("AAA Compilation", "ZZZ Solo"), names)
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

            val result = summaryDao.searchAlbums("Abbey").first()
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

            val result = summaryDao.searchArtists("Queen").first()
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

            val allArtists = summaryDao.getAllArtists().first()
            val searched = summaryDao.searchArtists("Various").first()

            // Under the old artist-grouped query this would have matched only song 2 (whose
            // `artist` column contains "Various"), giving songCount 1 -- not the 2 both queries
            // agree on once both group by albumArtist.
            assertEquals(1, searched.size)
            assertEquals(allArtists.single().name, searched[0].name)
            assertEquals(allArtists.single().songCount, searched[0].songCount)
            assertEquals(2, searched[0].songCount)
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

            assertEquals(listOf("Kept"), summaryDao.getAllAlbums().first().map { it.name })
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
            assertEquals(summaryDao.getAllAlbums().first().size, summaryDao.getAlbumCount().first())
            assertEquals(1, summaryDao.getAlbumCount().first())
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

            val fromGetAll = summaryDao.getAllAlbums().first().single()
            val fromSearch = summaryDao.searchAlbums("Now That").first().single()
            val fromByArtist = summaryDao.getAlbumsByArtist("Various Artists").first().single()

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
            val byGuest = summaryDao.searchAlbums("Guest B").first().single()
            assertEquals("Now That's What I Call Music", byGuest.name)
            // Still the album's credited artist, and still the album's real total.
            assertEquals("Various Artists", byGuest.artist)
            assertEquals(2, byGuest.songCount)

            // The album artist and the album name both still match.
            assertEquals(1, summaryDao.searchAlbums("Various").first().size)
            assertEquals(1, summaryDao.searchAlbums("Now That").first().size)
            assertEquals(0, summaryDao.searchAlbums("Nobody").first().size)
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

            val album = summaryDao.getAlbumsByArtist("Guest Feature").first().single()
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

            val allNames = summaryDao.getAllArtists().first().map { it.name }
            val filteredNames = summaryDao.searchArtists("Band").first().map { it.name }

            assertEquals(listOf("AAA Band", "ZZZ Band"), allNames)
            assertEquals(allNames, filteredNames)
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
                summaryDao
                    .searchAlbums("Zephyr")
                    .first()
                    .map { it.id }
                    .toSet(),
            )
        }

    // #182: `%`, `_` and `\` are ordinary characters, in the album name and in both artist columns.
    @Test
    fun searchAlbums_treatsWildcardsAndBackslashAsOrdinaryCharacters() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "A", album = """1%_\ Name""", albumId = 1),
                    testSong(
                        2,
                        "B",
                        artist = """2%_\""",
                        albumArtist = "V",
                        album = "Two",
                        albumId = 2,
                    ),
                    testSong(
                        3,
                        "C",
                        artist = "x",
                        albumArtist = """3%_\""",
                        album = "Three",
                        albumId = 3,
                    ),
                    testSong(4, "D", album = "Plain", albumId = 4),
                ),
            )

            suspend fun ids(typed: String) =
                summaryDao
                    .searchAlbums(typed.escapedForLike())
                    .first()
                    .map { it.id }
                    .toSet()

            for (typed in listOf("%", "_", """\""", """%_\""")) {
                assertEquals(typed, setOf(1L, 2L, 3L), ids(typed))
            }
            assertEquals(setOf(2L), ids("""2%_\"""))
        }

    @Test
    fun searchArtists_treatsWildcardsAndBackslashAsOrdinaryCharacters() =
        runTest {
            dao.insertAll(
                listOf(
                    testSong(1, "A", artist = """AC%_\DC"""),
                    testSong(2, "B", artist = "ACxxDC"),
                ),
            )

            for (typed in listOf("%", "_", """\""", """C%_\D""")) {
                val names = summaryDao.searchArtists(typed.escapedForLike()).first().map { it.name }
                assertEquals(typed, listOf("""AC%_\DC"""), names)
            }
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
                summaryDao
                    .getAlbumsByArtist("Nick")
                    .first()
                    .map { it.id }
                    .toSet(),
            )
        }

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
