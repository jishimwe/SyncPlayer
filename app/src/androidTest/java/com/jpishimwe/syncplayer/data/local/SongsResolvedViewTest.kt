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

            val artists = songDao.getAllArtists().first()
            assertEquals(listOf("Canonical"), artists.map { it.name })
            assertEquals(3, artists.first().songCount)
            assertEquals(3, artists.first().albumCount)
            assertEquals(1, songDao.getArtistCount().first())
        }

    @Test
    fun getArtistByName_returnsMergedTile() =
        runTest {
            songDao.insertAll(listOf(testSong(1, artist = "Variant")))
            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            val tile = songDao.getArtistByName("Canonical").first()
            assertEquals("Canonical", tile?.name)
            assertEquals(1, tile?.songCount)
            assertNull(songDao.getArtistByName("Variant").first())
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

            assertEquals(listOf("Kept"), songDao.getAllAlbums().first().map { it.name })
            assertEquals(listOf("Shown"), songDao.getAllArtists().first().map { it.name })
            assertEquals(1, songDao.getAlbumCount().first())
            assertEquals(1, songDao.getArtistCount().first())
        }

    private fun testSong(
        id: Long,
        title: String = "Title",
        artist: String = "Artist",
        albumArtist: String = artist,
        album: String = "Album",
        albumId: Long = 10,
        hiddenAt: Long = 0,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        albumId = albumId,
        duration = 180_000,
        trackNumber = 1,
        disc = 1,
        year = 2024,
        dateAdded = t0,
        contentUri = null,
        albumArtUri = null,
        displayName = "file_$id.mp3",
        hiddenAt = hiddenAt,
        hiddenModifiedAt = hiddenAt,
    )
}
