package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.data.NameSpellings
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.ArtistImage
import com.jpishimwe.syncplayer.model.ArtistSpelling
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.model.albumKey
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Names joined by spelling (#168), read through the real views and DAO queries. */
@RunWith(AndroidJUnit4::class)
class NameSpellingsViewTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var songDao: SongDao
    private lateinit var summaryDao: LibrarySummaryDao
    private lateinit var spellingDao: NameSpellingDao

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
        summaryDao = database.librarySummaryDao()
        spellingDao = database.nameSpellingDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    /** One album over two spellings of its title and two of its artist. */
    private val sirenes =
        listOf(
            song(1, "OrelSan", "Le Chant des sirènes"),
            song(2, "OrelSan", "Le Chant des sirènes"),
            song(3, "OrelSan", "Le Chant Des Sirènes"),
            song(4, "Orelsan", "Le Chant des sirènes"),
            song(5, "Orelsan", "LE CHANT DES SIRÈNES"),
        )

    @Test
    fun tilesAreJoined_andTheirCountsAgreeWithTheirSongs() =
        runTest {
            songDao.insertAll(sirenes)
            assertEquals(4, summaryDao.getAllAlbums().first().size)

            rebuild()

            val album = summaryDao.getAllAlbums().first().single()
            assertEquals("Le Chant des sirènes", album.name)
            assertEquals("OrelSan", album.artist)
            assertEquals(5, album.songCount)
            assertEquals(1, summaryDao.getAlbumCount().first())
            assertEquals(5, songDao.getSongsByAlbumKey(album.name, album.artist).first().size)

            val artist = summaryDao.getAllArtists().first().single()
            assertEquals("OrelSan", artist.name)
            assertEquals(5, artist.songCount)
            assertEquals(1, artist.albumCount)
            assertEquals(1, summaryDao.getArtistCount().first())
            assertEquals(5, songDao.getSongsByArtist("OrelSan").first().size)
            assertEquals(1, summaryDao.getAlbumsByArtist("OrelSan").first().size)
            assertEquals(1, summaryDao.searchAlbums("orelsan").first().size)
        }

    @Test
    fun anOldSpellingStillOpensTheSameAlbumAndArtist() =
        runTest {
            songDao.insertAll(sirenes)
            rebuild()
            val byOldKey = songDao.getSongsByAlbumKey("Le Chant Des Sirènes", "Orelsan").first()
            assertEquals(5, byOldKey.size)
            assertEquals("OrelSan", summaryDao.getArtistByName("Orelsan").first()?.name)
            assertEquals(5, songDao.getSongsByArtist("Orelsan").first().size)
            assertEquals(1, summaryDao.getAlbumsByArtist("Orelsan").first().size)
        }

    /** Hiding everything takes away every vote, so the shown spelling can change in between. */
    @Test
    fun hidingAJoinedAlbumOrArtist_isUndoneByTheSameName() =
        runTest {
            songDao.insertAll(sirenes)
            rebuild()
            songDao.hideAllInAlbum("Le Chant des sirènes", "OrelSan", at = 9, modifiedAt = 9)
            rebuild()
            assertEquals(5, songDao.getHiddenSongs().first().size)
            songDao.hideAllInAlbum("Le Chant des sirènes", "OrelSan", at = 0, modifiedAt = 10)
            rebuild()
            assertEquals(5, songDao.getSongCount().first())

            songDao.hideAllForArtist("OrelSan", at = 11, modifiedAt = 11)
            rebuild()
            songDao.hideAllForArtist("OrelSan", at = 0, modifiedAt = 12)
            assertEquals(5, songDao.getSongCount().first())
        }

    @Test
    fun hiddenAndDeletedSongsDoNotVote() =
        runTest {
            songDao.insertAll(
                listOf(
                    song(1, "OrelSan", "A"),
                    song(2, "Orelsan", "A").copy(hiddenAt = 5),
                    song(3, "Orelsan", "A").copy(hiddenAt = 5),
                    song(4, "Orelsan", "A").copy(deletedAt = 5),
                    song(5, "Orelsan", "A").copy(deletedAt = 5),
                ),
            )
            rebuild()
            assertEquals("OrelSan", songDao.getSongById(2).first()?.artist)
        }

    @Test
    fun aMergeByHandWins_onTheShownAndOnTheRawSpelling() =
        runTest {
            songDao.insertAll(sirenes)
            rebuild()
            for (variant in listOf("OrelSan", "Orelsan")) {
                val alias = ArtistAliasEntity(variant, "Casseurs Flowters", lastModified = 1)
                database.artistAliasDao().upsert(alias)
                rebuild()

                val artist = summaryDao.getAllArtists().first().single()
                assertEquals("Casseurs Flowters", artist.name)
                assertEquals(1, summaryDao.getAllAlbums().first().size)

                database.artistAliasDao().tombstone(variant, at = 2)
                rebuild()
                assertEquals(
                    "OrelSan",
                    summaryDao
                        .getAllArtists()
                        .first()
                        .single()
                        .name,
                )
            }
        }

    /** The alias join comes after the spelling, so a merge of a tile needs no rebuild to show. */
    @Test
    fun aMergeOfAShownName_appliesBeforeTheNextRebuild() =
        runTest {
            songDao.insertAll(sirenes)
            rebuild()
            database.artistAliasDao().upsert(ArtistAliasEntity("OrelSan", "Aurélien", 1))

            assertEquals(
                "Aurélien",
                summaryDao
                    .getAllArtists()
                    .first()
                    .single()
                    .name,
            )
        }

    @Test
    fun anOverrideIsJoinedToo_andTheSameTitleByTwoArtistsIsNot() =
        runTest {
            songDao.insertAll(
                listOf(
                    song(1, "Queen", "Greatest Hits"),
                    song(2, "Queen", "Greatest Hits"),
                    song(3, "Wrong", "Greatest hits"),
                    song(4, "ABBA", "Greatest hits"),
                ),
            )
            database.songOverrideDao().upsert(
                SongOverrideEntity(songId = 3, artist = "queen", albumArtist = "queen"),
            )
            rebuild()
            assertEquals(
                setOf(Triple("Greatest Hits", "Queen", 3), Triple("Greatest hits", "ABBA", 1)),
                summaryDao
                    .getAllAlbums()
                    .first()
                    .map {
                        Triple(
                            it.name,
                            it.artist,
                            it.songCount,
                        )
                    }.toSet(),
            )
        }

    @Test
    fun recentTilesAreJoined_andTheShownSpellingFindsTheArtistImage() =
        runTest {
            songDao.insertAll(sirenes)
            database.artistImageDao().insertOrReplace(ArtistImage("OrelSan", "shown", 0))
            database.artistImageDao().insertOrReplace(ArtistImage("Orelsan", "other", 0))
            val history = database.listeningHistoryDao()
            sirenes.forEach {
                history.insertListeningHistory(
                    ListeningHistoryEntity(songId = it.id, playedAt = it.id),
                )
            }
            rebuild()

            val album = history.getRecentlyPlayedAlbums().first().single()
            assertEquals(5, album.songCount)
            assertEquals(
                summaryDao
                    .getAllAlbums()
                    .first()
                    .single()
                    .albumArtUri,
                album.albumArtUri,
            )
            assertEquals(
                "shown",
                history
                    .getRecentlyPlayedArtists()
                    .first()
                    .single()
                    .artUri,
            )
            assertEquals(
                "shown",
                summaryDao
                    .getAllArtists()
                    .first()
                    .single()
                    .artUri,
            )
        }

    /** A lost or outdated table may split a name again, but never hides a song. */
    @Test
    fun aStaleTable_neverHidesASong() =
        runTest {
            spellingDao.insertArtistSpellings(listOf(ArtistSpelling("Gone", "Elsewhere")))
            songDao.insertAll(sirenes)

            assertEquals(5, songDao.getSongCount().first())
            assertEquals(5, summaryDao.getAllAlbums().first().sumOf { it.songCount })
        }

    @Test
    fun rebuilding_writesOnlyWhenSomethingChanged_andLeavesTheSongsAlone() =
        runTest {
            songDao.insertAll(sirenes)
            assertTrue(rebuild())
            songDao.incrementPlayCount(1, playedAt = 5)
            assertFalse(rebuild())

            val raw = songDao.getAllSongRowsIncludingDeleted().sortedBy { it.id }
            assertEquals(sirenes.map { it.albumKey }, raw.map { it.albumKey })
        }

    private suspend fun rebuild(): Boolean =
        spellingDao.replaceAll(
            NameSpellings.of(
                spellingDao.getLibraryNames().first(),
                database.artistAliasDao().getAllRows(),
            ),
        )

    private fun song(
        id: Long,
        artist: String,
        album: String,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        albumArtist = artist,
        album = album,
        albumId = id,
        duration = 200_000,
        trackNumber = id.toInt(),
        disc = 1,
        year = 2024,
        dateAdded = 1000L,
        contentUri = "content://media/$id",
        albumArtUri = "content://albumart/$id",
        displayName = "$id.mp3",
    )
}
