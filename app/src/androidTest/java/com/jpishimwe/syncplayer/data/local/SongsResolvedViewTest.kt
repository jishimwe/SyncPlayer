package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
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

/**
 * `songs_resolved` (#93) against a real in-memory Room database: override-then-alias
 * composition, and the split between browse reads (hidden filtered) and live lookups (hidden
 * kept, #146/#147).
 */
@RunWith(AndroidJUnit4::class)
class SongsResolvedViewTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var songDao: SongDao
    private lateinit var overrideDao: SongOverrideDao
    private lateinit var aliasDao: ArtistAliasDao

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
        aliasDao = database.artistAliasDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun noAliasNoOverride_viewRowEqualsBaseRow() =
        runTest {
            val song = testSong(1, title = "Original Title", artist = "Original Artist")
            songDao.insertAll(listOf(song))

            assertEquals(song, songDao.getSongById(1L).first())
        }

    @Test
    fun titleOverrideSet_viewPicksOverride() =
        runTest {
            songDao.insertAll(listOf(testSong(1, title = "File Title", artist = "File Artist")))
            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, title = "User Title", lastModified = t0),
            )

            val fetched = songDao.getSongById(1L).first()
            assertEquals("User Title", fetched?.title)
            assertEquals("File Artist", fetched?.artist)
        }

    @Test
    fun tombstonedOverride_ignoredByView() =
        runTest {
            songDao.insertAll(listOf(testSong(1, title = "File Title")))
            overrideDao.upsert(
                SongOverrideEntity(
                    songId = 1L,
                    title = "User Title",
                    lastModified = t0,
                    deletedAt = t0 + 1,
                ),
            )

            assertEquals("File Title", songDao.getSongById(1L).first()?.title)
        }

    @Test
    fun artistAlias_remapsBothArtistAndAlbumArtist() =
        runTest {
            songDao.insertAll(listOf(testSong(1, artist = "Variant", albumArtist = "Variant")))
            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            val fetched = songDao.getSongById(1L).first()
            assertEquals("Canonical", fetched?.artist)
            assertEquals("Canonical", fetched?.albumArtist)
        }

    @Test
    fun nested_overrideToArtistX_andAliasXtoY_resolvesToY() =
        runTest {
            songDao.insertAll(listOf(testSong(1, artist = "BaseArtist")))
            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, artist = "Intermediate", lastModified = t0),
            )
            aliasDao.upsert(
                ArtistAliasEntity(
                    variant = "Intermediate",
                    canonical = "FinalCanonical",
                    lastModified = t0,
                ),
            )

            assertEquals("FinalCanonical", songDao.getSongById(1L).first()?.artist)
        }

    /**
     * #146/#147: the view keeps hidden rows. Browse reads (getAllSongs, the counts) filter them
     * themselves, while the live lookups behind Now Playing must still see the row, or hiding
     * the playing song blanks it mid-track.
     */
    @Test
    fun hiddenSong_absentFromBrowsingButVisibleToLiveLookup() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, title = "Visible"),
                    testSong(2, title = "Hidden", hiddenAt = t0),
                ),
            )

            assertEquals(listOf(1L), songDao.getAllSongs().first().map { it.id })
            assertEquals(1, songDao.getSongCount().first())

            val hidden = songDao.getSongById(2L).first()
            assertNotNull(hidden)
            assertEquals("Hidden", hidden?.title)
            assertEquals(t0, hidden?.hiddenAt)
            assertEquals(listOf(2L), songDao.getSongsByIds(listOf(2L)).first().map { it.id })
        }

    /** #147's other half: the rating shown for the playing song survives hiding it. */
    @Test
    fun hiddenSong_ratingStillReadable() =
        runTest {
            songDao.insertAll(listOf(testSong(1, hiddenAt = t0).copy(rating = 4)))

            assertEquals(4, songDao.getRating(1L).first())
        }

    @Test
    fun tombstonedSong_absentFromLiveLookupsToo() =
        runTest {
            songDao.insertAll(listOf(testSong(1).copy(deletedAt = t0)))

            assertNull(songDao.getSongById(1L).first())
            assertNull(songDao.getRating(1L).first())
        }

    @Test
    fun getAllArtists_aggregatesAcrossMergedAliases() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, artist = "Variant", album = "Album A", albumId = 10),
                    testSong(2, artist = "Variant", album = "Album B", albumId = 11),
                    testSong(3, artist = "Canonical", album = "Album C", albumId = 12),
                ),
            )
            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            val artists = database.librarySummaryDao().getAllArtists().first()
            assertEquals(listOf("Canonical"), artists.map { it.name })
            assertEquals(3, artists.first().songCount)
            assertEquals(3, artists.first().albumCount)
            assertEquals(1, database.librarySummaryDao().getArtistCount().first())
        }

    @Test
    fun getArtistByName_returnsMergedTile() =
        runTest {
            songDao.insertAll(listOf(testSong(1, artist = "Variant")))
            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            val tile = database.librarySummaryDao().getArtistByName("Canonical").first()
            assertEquals("Canonical", tile?.name)
            assertEquals(1, tile?.songCount)
            // A page opened before the merge asks for the old name, and must find the tile (#154).
            assertEquals(tile, database.librarySummaryDao().getArtistByName("Variant").first())
        }

    @Test
    fun summaryViews_excludeHiddenSongs() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, artist = "Shown", album = "Kept", albumId = 10),
                    testSong(2, artist = "Gone", album = "Dropped", albumId = 11, hiddenAt = t0),
                ),
            )

            assertEquals(
                listOf("Kept"),
                database
                    .librarySummaryDao()
                    .getAllAlbums()
                    .first()
                    .map { it.name },
            )
            assertEquals(
                listOf("Shown"),
                database
                    .librarySummaryDao()
                    .getAllArtists()
                    .first()
                    .map { it.name },
            )
            assertEquals(1, database.librarySummaryDao().getAlbumCount().first())
            assertEquals(1, database.librarySummaryDao().getArtistCount().first())
        }

    /**
     * B12 (#129). MediaStore assigns several `albumId`s to one album -- on a real library, one
     * carried three ids with *overlapping* discs, which rules out a per-disc-folder split.
     */
    @Test
    fun getAllAlbums_groupsOneAlbumSplitAcrossSeveralAlbumIds() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, title = "Bad", album = "Ultimate", albumId = 700),
                    testSong(2, title = "Beat It", album = "Ultimate", albumId = 400),
                    testSong(3, title = "Smooth Criminal", album = "Ultimate", albumId = 2800),
                ),
            )

            val albums = database.librarySummaryDao().getAllAlbums().first()
            assertEquals(1, albums.size)
            assertEquals(3, albums.first().songCount)
            // the lowest member id represents the group, so navigation is stable across rescans
            assertEquals(400L, albums.first().id)
            assertEquals(1, database.librarySummaryDao().getAlbumCount().first())
            assertEquals(
                1,
                database
                    .librarySummaryDao()
                    .getAllArtists()
                    .first()
                    .single()
                    .albumCount,
            )
        }

    @Test
    fun getSongsByAlbum_returnsEveryMemberOfASplitAlbum() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, title = "Bad", album = "Ultimate", albumId = 700),
                    testSong(2, title = "Beat It", album = "Ultimate", albumId = 400),
                    testSong(3, title = "Other", album = "Different", albumId = 900),
                ),
            )

            val songs = songDao.getSongsByAlbum(400L).first()
            assertEquals(setOf("Bad", "Beat It"), songs.map { it.title }.toSet())
        }

    /** #129's shape: one album under three ids with overlapping discs, returned whole, in order. */
    @Test
    fun getSongsByAlbumKey_returnsAThreeIdAlbumWhole_inDiscThenTrackOrder() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, "d3t2", album = "U", albumId = 700, disc = 3, trackNumber = 2),
                    testSong(2, "d2t1", album = "U", albumId = 400, disc = 2, trackNumber = 1),
                    testSong(3, "d4t1", album = "U", albumId = 900, disc = 4, trackNumber = 1),
                    testSong(4, "d3t1", album = "U", albumId = 400, disc = 3, trackNumber = 1),
                    testSong(5, title = "other", album = "Different", albumId = 400),
                ),
            )

            val songs = songDao.getSongsByAlbumKey("U", "Artist").first()
            assertEquals(listOf("d2t1", "d3t1", "d3t2", "d4t1"), songs.map { it.title })
        }

    /**
     * One `albumId` across two groups -- an untagged compilation, whose album artist falls back to
     * each track's artist. Two tiles, and each tile's songs are only its own: no union.
     */
    @Test
    fun getSongsByAlbumKey_oneAlbumIdAcrossTwoGroups_neverReturnsTheUnion() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, title = "A1", artist = "A", album = "Hits", albumId = 50),
                    testSong(2, title = "B1", artist = "B", album = "Hits", albumId = 50),
                ),
            )

            assertEquals(
                2,
                database
                    .librarySummaryDao()
                    .getAllAlbums()
                    .first()
                    .size,
            )
            val aSongs = songDao.getSongsByAlbumKey("Hits", "A").first()
            assertEquals(listOf("A1"), aSongs.map { it.title })
            val bSongs = songDao.getSongsByAlbumKey("Hits", "B").first()
            assertEquals(listOf("B1"), bSongs.map { it.title })
        }

    @Test
    fun hideAllInAlbum_byKey_leavesASharedAlbumIdsOtherGroupVisible() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, artist = "A", album = "Hits", albumId = 50),
                    testSong(2, artist = "B", album = "Hits", albumId = 50),
                ),
            )

            songDao.hideAllInAlbum("Hits", "A", at = t0, modifiedAt = t0)
            assertEquals(listOf(2L), songDao.getAllSongs().first().map { it.id })
        }

    /** A split album is found by a track under a non-representative id, not only by name. */
    @Test
    fun searchAlbumsAndGetAlbumsByArtist_matchAcrossTheWholeGroup() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, artist = "Guest", albumArtist = "Band", album = "U", albumId = 5),
                    testSong(2, artist = "Band", albumArtist = "Band", album = "U", albumId = 1),
                ),
            )

            assertEquals(
                listOf(1L),
                database
                    .librarySummaryDao()
                    .searchAlbums("Guest")
                    .first()
                    .map { it.id },
            )
            assertEquals(
                listOf(
                    1L,
                ),
                database.librarySummaryDao().getAlbumsByArtist("Guest").first().map {
                    it.id
                },
            )
            assertEquals(
                2,
                database
                    .librarySummaryDao()
                    .getAlbumsByArtist("Guest")
                    .first()
                    .single()
                    .songCount,
            )
        }

    /** An album override moves a song between tiles -- grouping is on resolved tags. */
    @Test
    fun albumOverride_regroupsTheSong() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, album = "Right", albumId = 1),
                    testSong(2, album = "Typo", albumId = 2),
                ),
            )
            overrideDao.upsert(SongOverrideEntity(songId = 2L, album = "Right", lastModified = t0))

            val album =
                database
                    .librarySummaryDao()
                    .getAllAlbums()
                    .first()
                    .single()
            assertEquals("Right", album.name)
            assertEquals(2, album.songCount)
        }

    @Test
    fun albumArt_isTheLowestDiscAndTrackWithArt() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, albumId = 1).copy(disc = 2, trackNumber = 1, albumArtUri = "d2"),
                    testSong(2, albumId = 2).copy(disc = 1, trackNumber = 3, albumArtUri = "d1t3"),
                    testSong(3, albumId = 3).copy(disc = 1, trackNumber = 1, albumArtUri = null),
                ),
            )

            assertEquals(
                "d1t3",
                database
                    .librarySummaryDao()
                    .getAllAlbums()
                    .first()
                    .single()
                    .albumArtUri,
            )
        }

    // ── #152 / N3: management and bulk hide act on resolved rows ────────────────────────────

    /** #152: the hidden list is resolved -- it shows the title the user gave the song. */
    @Test
    fun getHiddenSongs_listsAnOverriddenSongUnderItsOverrideTitle() =
        runTest {
            songDao.insertAll(listOf(testSong(1, title = "trk01"), testSong(2, title = "Shown")))
            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, title = "Real Name", lastModified = t0),
            )
            songDao.setHidden(1L, at = t0, modifiedAt = t0)

            assertEquals(listOf("Real Name"), songDao.getHiddenSongs().first().map { it.title })
        }

    /** N3: "hide all" on a merged artist's canonical name reaches its variant-tagged songs. */
    @Test
    fun hideAllForArtist_onTheCanonicalName_hidesVariantTaggedSongs() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, artist = "Variant"),
                    testSong(2, artist = "Canonical"),
                    testSong(3, artist = "Bystander"),
                ),
            )
            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            songDao.hideAllForArtist("Canonical", at = t0, modifiedAt = t0)

            assertEquals(listOf(3L), songDao.getAllSongs().first().map { it.id })
            val hidden = songDao.getSongById(1L).first()
            assertEquals(t0, hidden?.hiddenAt)
            assertEquals(t0, hidden?.hiddenModifiedAt)
        }

    /** N3: "hide all" on an album tile covers a member regrouped into it by an override. */
    @Test
    fun hideAllInAlbum_coversAnOverriddenMember_andUnhidesItAgain() =
        runTest {
            songDao.insertAll(
                listOf(
                    testSong(1, album = "Right", albumId = 1),
                    testSong(2, album = "Typo", albumId = 2),
                    testSong(3, album = "Elsewhere", albumId = 3),
                ),
            )
            overrideDao.upsert(SongOverrideEntity(songId = 2L, album = "Right", lastModified = t0))

            songDao.hideAllInAlbum("Right", "Artist", at = t0, modifiedAt = t0)
            assertEquals(listOf(3L), songDao.getAllSongs().first().map { it.id })

            songDao.hideAllInAlbum("Right", "Artist", at = 0L, modifiedAt = t0 + 1)
            assertEquals(
                setOf(1L, 2L, 3L),
                songDao
                    .getAllSongs()
                    .first()
                    .map { it.id }
                    .toSet(),
            )
            assertEquals(t0 + 1, songDao.getSongById(2L).first()?.hiddenModifiedAt)
        }

    private fun testSong(
        id: Long,
        title: String = "Title",
        artist: String = "Artist",
        albumArtist: String = artist,
        album: String = "Album",
        albumId: Long = 10,
        hiddenAt: Long = 0,
        disc: Int = 1,
        trackNumber: Int = 1,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        albumId = albumId,
        duration = 180_000,
        trackNumber = trackNumber,
        disc = disc,
        year = 2024,
        dateAdded = t0,
        contentUri = null,
        albumArtUri = null,
        displayName = "file_$id.mp3",
        hiddenAt = hiddenAt,
        hiddenModifiedAt = hiddenAt,
    )
}
