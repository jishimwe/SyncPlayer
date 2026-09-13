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

            val fetched = songDao.getSongById(1L).first()
            assertNotNull(fetched)
            assertEquals("Original Title", fetched?.title)
            assertEquals("Original Artist", fetched?.artist)
        }

    @Test
    fun titleOverrideSet_viewPicksOverride() =
        runTest {
            val song = testSong(1, title = "MediaStore Title", artist = "MediaStore Artist")
            songDao.insertAll(listOf(song))

            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, title = "User Title", lastModified = t0),
            )

            val fetched = songDao.getSongById(1L).first()
            assertEquals("User Title", fetched?.title)
            assertEquals("MediaStore Artist", fetched?.artist)
        }

    @Test
    fun tombstonedOverride_ignoredByView() =
        runTest {
            val song = testSong(1, title = "MediaStore Title")
            songDao.insertAll(listOf(song))

            overrideDao.upsert(
                SongOverrideEntity(
                    songId = 1L,
                    title = "User Title",
                    lastModified = t0,
                    deletedAt =
                        t0 + 1,
                ),
            )

            val fetched = songDao.getSongById(1L).first()
            assertEquals("MediaStore Title", fetched?.title)
        }

    @Test
    fun artistAlias_remapsBothArtistAndAlbumArtist() =
        runTest {
            val song = testSong(1, artist = "VariantName", albumArtist = "VariantName")
            songDao.insertAll(listOf(song))

            aliasDao.upsert(
                ArtistAliasEntity(
                    variant = "VariantName",
                    canonical = "CanonicalName",
                    lastModified = t0,
                ),
            )

            val fetched = songDao.getSongById(1L).first()
            assertEquals("CanonicalName", fetched?.artist)
            assertEquals("CanonicalName", fetched?.albumArtist)
        }

    @Test
    fun nested_overrideToArtistX_andAliasXtoY_resolvesToY() =
        runTest {
            val song = testSong(1, artist = "BaseArtist")
            songDao.insertAll(listOf(song))

            // Override artist to 'Intermediate'
            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, artist = "Intermediate", lastModified = t0),
            )
            // Alias 'Intermediate' -> 'FinalCanonical'
            aliasDao.upsert(
                ArtistAliasEntity(
                    variant = "Intermediate",
                    canonical = "FinalCanonical",
                    lastModified = t0,
                ),
            )

            val fetched = songDao.getSongById(1L).first()
            assertEquals("FinalCanonical", fetched?.artist)
        }

    @Test
    fun hiddenSong_absentFromResolvedView() =
        runTest {
            val song1 = testSong(1, title = "Visible")
            val song2 = testSong(2, title = "Hidden")
            songDao.insertAll(listOf(song1, song2))
            songDao.setHidden(2L, at = t0, modifiedAt = t0)

            val all = songDao.getAllSongs().first()
            assertEquals(1, all.size)
            assertEquals(1L, all.first().id)
            assertNull(songDao.getSongById(2L).first())
        }

    @Test
    fun getAllArtists_aggregatesAcrossMergedAliases() =
        runTest {
            // 2 songs under Variant, 3 songs under Canonical
            val s1 =
                testSong(1, title = "T1", artist = "Variant", albumArtist = "Variant", albumId = 10)
            val s2 =
                testSong(2, title = "T2", artist = "Variant", albumArtist = "Variant", albumId = 11)
            val s3 =
                testSong(
                    3,
                    title = "T3",
                    artist = "Canonical",
                    albumArtist = "Canonical",
                    albumId = 10,
                )
            val s4 =
                testSong(
                    4,
                    title = "T4",
                    artist = "Canonical",
                    albumArtist = "Canonical",
                    albumId = 12,
                )
            songDao.insertAll(listOf(s1, s2, s3, s4))

            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            val artists = songDao.getAllArtists().first()
            assertEquals(1, artists.size)
            assertEquals("Canonical", artists.first().name)
            assertEquals(4, artists.first().songCount)
            assertEquals(3, artists.first().albumCount) // distinct albumIds 10, 11, 12
        }

    @Test
    fun getArtistByName_returnsMergedTile() =
        runTest {
            val s1 = testSong(1, title = "T1", artist = "Variant", albumArtist = "Variant")
            songDao.insertAll(listOf(s1))
            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )

            val artistTile = songDao.getArtistByName("Canonical").first()
            assertNotNull(artistTile)
            assertEquals("Canonical", artistTile?.name)
            assertEquals(1, artistTile?.songCount)

            assertNull(songDao.getArtistByName("Variant").first())
        }

    @Test
    fun getSongCountAndArtistCount_excludeHiddenAndMerged() =
        runTest {
            val s1 = testSong(1, artist = "Variant", albumArtist = "Variant")
            val s2 = testSong(2, artist = "Canonical", albumArtist = "Canonical")
            val s3 = testSong(3, artist = "Other", albumArtist = "Other")
            songDao.insertAll(listOf(s1, s2, s3))

            aliasDao.upsert(
                ArtistAliasEntity(variant = "Variant", canonical = "Canonical", lastModified = t0),
            )
            songDao.setHidden(3L, at = t0, modifiedAt = t0)

            assertEquals(2, songDao.getSongCount().first())
            assertEquals(1, songDao.getArtistCount().first()) // Only Canonical
        }

    private fun testSong(
        id: Long,
        title: String = "Title",
        artist: String = "Artist",
        albumArtist: String = artist,
        album: String = "Album",
        albumId: Long = 10,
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
    )
}
