package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.jpishimwe.syncplayer.data.NameSpellings
import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * What an open page finds after a merge or its undo (#154), through the real write path, views and
 * queries. Each name below stands for a page that was opened with it.
 */
class ArtistMergeLookupTest {
    private lateinit var db: SyncPlayerDatabase
    private lateinit var edits: AliasStateEdits

    @Before
    fun setup() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db =
            Room
                .inMemoryDatabaseBuilder(context, SyncPlayerDatabase::class.java)
                .allowMainThreadQueries()
                .build()
        edits =
            AliasStateEdits(
                db,
                RoomTransactionRunner(db),
                AliasStateProjection(db),
                HistoryTestAuth(),
            )
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun aNameMergedAway_showsTheArtistItWentInto_andComesBackOnUndo() =
        runTest {
            insert("OrelSan", "OrelSan", "Orelsan", "X")

            merge("OrelSan", "X")
            for (page in listOf("OrelSan", "Orelsan", "X")) assertPage(page, "X", songs = 4)

            undo("OrelSan")
            assertPage("OrelSan", "OrelSan", songs = 3)
            assertPage("X", "X", songs = 1)
        }

    /** The spelling table is rebuilt a moment later; the page must not be empty until then. */
    @Test
    fun aNameMergedAway_isFoundBeforeTheSpellingsAreRebuilt() =
        runTest {
            insert("A", "B")
            edits.edit("A", "B")

            assertEquals(2, songs("A"))
        }

    @Test
    fun anAlbumPageOfANameMergedAway_keepsItsSongs() =
        runTest {
            insert("A", "B")
            merge("A", "B")

            assertEquals(
                1,
                db
                    .songDao()
                    .getSongsByAlbumKey("Album 1", "A")
                    .first()
                    .size,
            )
        }

    @Test
    fun aKeptName_isStillFoundOnceANewerMergeRespellsIt() =
        runTest {
            insert("A", "B")
            merge("A", "Jay-Z")
            assertPage("Jay-Z", "Jay-Z", songs = 1)

            merge("B", "JAY-Z")
            for (page in listOf("A", "B", "Jay-Z", "JAY-Z")) assertPage(page, "JAY-Z", songs = 2)

            undo("B")
            assertPage("JAY-Z", "Jay-Z", songs = 1)
        }

    @Test
    fun aNameOnlyAnUndoneMergeGave_isStillFound() =
        runTest {
            insert("A", "Jay-Z")
            merge("A", "JAY-Z")
            undo("A")

            assertPage("JAY-Z", "Jay-Z", songs = 1)
        }

    @Test
    fun undoingTheSecondOfTwoChainedMerges_bringsTheFirstBack() =
        runTest {
            insert("A", "B", "C")
            merge("A", "B")
            merge("B", "C")
            for (page in listOf("A", "B", "C")) assertPage(page, "C", songs = 3)

            undo("B")
            assertPage("A", "B", songs = 2)
            assertPage("B", "B", songs = 2)
            assertPage("C", "C", songs = 1)
        }

    @Test
    fun undoingTheFirstOfTwoChainedMerges_leavesTheSecond() =
        runTest {
            insert("A", "B", "C")
            merge("A", "B")
            merge("B", "C")

            undo("A")
            assertPage("A", "A", songs = 1)
            assertPage("B", "C", songs = 2)
        }

    /**
     * The older of two opposite merges is not in `artist_alias`, but its fact is still there. Left
     * alone, it would merge the names again once the newer one is undone.
     */
    @Test
    fun undoingBothOfTwoOppositeMerges_leavesTwoArtists() =
        runTest {
            insert("A", "B")
            merge("A", "B")
            pull("B", "A")
            assertPage("B", "A", songs = 2)

            undo("A")
            assertPage("B", "A", songs = 2)
            undo("B")
            assertPage("A", "A", songs = 1)
            assertPage("B", "B", songs = 1)
        }

    @Test
    fun undoingAName_takesBackEverySpellingOfIt() =
        runTest {
            insert("OrelSan", "Orelsan", "X")
            merge("OrelSan", "X")
            pull("Orelsan", "X")
            assertPage("X", "X", songs = 3)

            undo("OrelSan")

            assertPage("OrelSan", "OrelSan", songs = 2)
            assertPage("X", "X", songs = 1)
            val sent = db.syncChangeDao().pending().map { it.itemKey }
            assertEquals(setOf("OrelSan", "Orelsan"), sent.toSet())
        }

    @Test
    fun undoingANameWithNoLiveMerge_writesNothing() =
        runTest {
            insert("A", "B")
            merge("A", "B")
            undo("A")
            val facts = db.aliasStateDao().visible("a")
            val changes = db.syncChangeDao().pending()

            for (name in listOf("A", "B", "Never")) undo(name)

            assertEquals(facts, db.aliasStateDao().visible("a"))
            assertEquals(changes, db.syncChangeDao().pending())
        }

    /** A newer merge made on another device, as a pull stores it. */
    private suspend fun pull(
        variant: String,
        canonical: String,
    ) {
        val at = System.currentTimeMillis() + 60_000
        db.withTransaction {
            db.aliasStateDao().put(
                AliasStateRow("a", "other-device", variant, canonical, at, deleted = false),
            )
            AliasStateProjection(db).refresh("a")
        }
        rebuild()
    }

    private suspend fun merge(
        variant: String,
        canonical: String,
    ) {
        edits.edit(variant, canonical)
        rebuild()
    }

    private suspend fun undo(variant: String) {
        edits.undo(variant)
        rebuild()
    }

    /** As `NameSpellingUpdater` does it in the app. */
    private suspend fun rebuild() {
        val dao = db.nameSpellingDao()
        val aliases = db.artistAliasDao().observeAllRows().first()
        dao.replaceAll(NameSpellings.of(dao.getLibraryNames().first(), aliases))
    }

    private suspend fun songs(name: String) =
        db
            .songDao()
            .getSongsByArtist(name)
            .first()
            .size

    private suspend fun assertPage(
        openedAs: String,
        shownAs: String,
        songs: Int,
    ) {
        val summary = db.librarySummaryDao()
        assertEquals(openedAs, shownAs, summary.getArtistByName(openedAs).first()?.name)
        assertEquals(openedAs, songs, songs(openedAs))
        assertEquals(openedAs, songs, summary.getAlbumsByArtist(openedAs).first().size)
    }

    /** One song per artist given, each on its own album. */
    private suspend fun insert(vararg artists: String) {
        db.songDao().insertAll(
            artists.mapIndexed { index, artist ->
                val id = index + 1L
                Song(
                    id = id,
                    title = "Song $id",
                    artist = artist,
                    albumArtist = artist,
                    album = "Album $id",
                    albumId = id,
                    duration = 200_000,
                    trackNumber = 1,
                    year = 2024,
                    dateAdded = 1000L,
                    contentUri = "content://media/$id",
                    albumArtUri = null,
                )
            },
        )
        rebuild()
    }
}
