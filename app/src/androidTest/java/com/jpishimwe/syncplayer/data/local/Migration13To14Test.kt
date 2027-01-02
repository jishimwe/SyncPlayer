package com.jpishimwe.syncplayer.data.local

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.data.NameSpellingUpdater
import com.jpishimwe.syncplayer.data.sync.SongFingerprint
import com.jpishimwe.syncplayer.data.sync.SongStateProjection
import com.jpishimwe.syncplayer.model.ALBUM_SUMMARIES_VIEW_NAME
import com.jpishimwe.syncplayer.model.ARTIST_SUMMARIES_VIEW_NAME
import com.jpishimwe.syncplayer.model.SONGS_RESOLVED_VIEW_NAME
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [MIGRATION_13_14] on a database that holds the pairs of #168, opened by Room itself, so its
 * schema validation runs on the migrated tables and views. The tables are built by hand from the
 * DDL Room generated at v13, because versions before 20 have no exported schema.
 */
@RunWith(AndroidJUnit4::class)
class Migration13To14Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "migration-13-14-test.db"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @After
    fun cleanup() {
        scope.cancel()
        context.deleteDatabase(dbName)
    }

    @Test
    fun aFilledV14LibraryKeepsHistoryAndStartsWithTheSameSyncStateAsANewLibrary() =
        runBlocking<Unit> {
            create(version = 14) { sqlite ->
                (V10_TABLES + V12_TABLES).forEach(sqlite::execSQL)
                sqlite.execSQL("ALTER TABLE songs ADD COLUMN hiddenAt INTEGER NOT NULL DEFAULT 0")
                sqlite.execSQL(
                    "ALTER TABLE songs ADD COLUMN hiddenModifiedAt INTEGER NOT NULL DEFAULT 0",
                )
                sqlite.execSQL(createViewSql(SONGS_RESOLVED_VIEW_NAME, SONGS_RESOLVED_V12_VIEW_SQL))
                sqlite.execSQL(
                    createViewSql(ALBUM_SUMMARIES_VIEW_NAME, ALBUM_SUMMARIES_V12_VIEW_SQL),
                )
                sqlite.execSQL(
                    createViewSql(ARTIST_SUMMARIES_VIEW_NAME, ARTIST_SUMMARIES_V12_VIEW_SQL),
                )
                insertPairs(sqlite)
                sqlite.execSQL(
                    "INSERT INTO artist_alias VALUES ('Tablet variant', 'Chosen name', 6000, 0)",
                )
                sqlite.execSQL("UPDATE playlist_songs SET songId = 2 WHERE playlistId = 1")
                sqlite.execSQL(
                    "UPDATE songs SET hiddenAt = 5000, hiddenModifiedAt = 5000 WHERE id = 1",
                )
                sqlite.execSQL(
                    "INSERT INTO song_override (songId, title, lastModified, deletedAt) VALUES (1, 'Local title', 6000, 0)",
                )
                MIGRATION_13_14.migrate(sqlite)
                sqlite.execSQL(
                    "INSERT INTO listening_history (id, songId, playedAt) VALUES (1, 1, 50)",
                )
            }
            val migrated = open()
            val fresh =
                Room
                    .inMemoryDatabaseBuilder(
                        context,
                        SyncPlayerDatabase::class.java,
                    ).build()
            try {
                val oldPlaylist = checkNotNull(migrated.playlistStateDao().identityForDisplay(1))
                val oldMerge = migrated.aliasStateDao().visible(null).single()
                assertEquals("Chosen name", oldMerge.canonical)
                assertEquals("", oldMerge.account)
                assertEquals("", oldPlaylist.account)
                assertEquals(true, oldPlaylist.localOnly)
                val oldPlay = migrated.listeningHistoryDao().pendingForSync().single()
                val oldSong = checkNotNull(migrated.songDao().getRawSongRow(1L))
                val expected =
                    SongFingerprint.compute(
                        oldSong.title,
                        oldSong.artist,
                        oldSong.album,
                        oldSong.duration,
                    )
                assertEquals(expected, migrated.songFingerprintDao().get(1L))
                assertEquals(expected, oldPlay.fingerprint)
                RoomTransactionRunner(migrated).run { SongStateProjection(migrated).apply(null) }
                assertEquals(5000L, migrated.songDao().getRawSongRow(1L)?.hiddenAt)
                assertEquals(0L, migrated.songDao().getRawSongRow(2L)?.hiddenAt)
                assertEquals("Local title", migrated.songOverrideDao().getRow(1L)?.title)
                assertEquals(null, migrated.songOverrideDao().getRow(2L))
                fresh.songDao().insertAll(listOf(oldSong))
                fresh.songFingerprintDao().put(listOf(SongFingerprintRow(1L, expected)))
                fresh.listeningHistoryDao().recordLocalPlay(1L, 50L)
                val freshPlay = fresh.listeningHistoryDao().pendingForSync().single()
                assertEquals(freshPlay.copy(localOnly = true), oldPlay)
                assertEquals(
                    emptyList<ListeningHistoryEntity>(),
                    migrated.historySyncDao().pendingLocal(),
                )
                assertEquals(
                    7,
                    migrated
                        .songDao()
                        .getAllSongRowsIncludingDeleted()
                        .first {
                            it.id ==
                                1L
                        }.playCount,
                )
                for (db in listOf(migrated, fresh)) {
                    val changes = db.syncChangeDao()
                    assertEquals(emptyList<SyncChange>(), changes.pending())
                    changes.record(SyncChange.PLAYLIST, "1")
                    changes.record(SyncChange.PLAYLIST, "1")
                    changes.acknowledge(SyncChange.PLAYLIST, "1", 1)
                    assertEquals(
                        SyncChange(SyncChange.PLAYLIST, "1", 2, 1),
                        changes.pending().single(),
                    )
                }
                assertDeviceOnlyPlaylistKeepsItsFile(migrated)
            } finally {
                migrated.close()
                fresh.close()
            }
        }

    @Test
    fun aV13LibraryValidates_keepsItsDataAndItsTiles_thenJoinsThePairs() =
        runBlocking<Unit> {
            create(version = 13) { db ->
                (V10_TABLES + V12_TABLES).forEach(db::execSQL)
                db.execSQL("ALTER TABLE songs ADD COLUMN hiddenAt INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "ALTER TABLE songs ADD COLUMN hiddenModifiedAt INTEGER NOT NULL DEFAULT 0",
                )
                db.execSQL(createViewSql(SONGS_RESOLVED_VIEW_NAME, SONGS_RESOLVED_V12_VIEW_SQL))
                db.execSQL(createViewSql(ALBUM_SUMMARIES_VIEW_NAME, ALBUM_SUMMARIES_V12_VIEW_SQL))
                db.execSQL(createViewSql(ARTIST_SUMMARIES_VIEW_NAME, ARTIST_SUMMARIES_V12_VIEW_SQL))
                insertPairs(db)
            }
            val database = open()
            try {
                // Before the first rebuild: exactly what v13 showed.
                val summaries = database.librarySummaryDao()
                assertEquals(6, summaries.getAllAlbums().first().size)
                assertEquals(5, summaries.getAllArtists().first().size)

                assertJoined(database)

                val first =
                    database.songDao().getAllSongRowsIncludingDeleted().first {
                        it.id == 1L
                    }
                assertEquals(7, first.playCount)
                assertEquals(5, first.rating)
                assertEquals(
                    1,
                    database
                        .playlistDao()
                        .getSongCountForPlaylist(1)
                        .first(),
                )
            } finally {
                database.close()
            }
        }

    /** The older migrations must not read a table that arrives with v14. */
    @Test
    fun aV10LibraryUpgradesThroughEveryStep() =
        runBlocking<Unit> {
            create(version = 10) { db ->
                V10_TABLES.forEach(db::execSQL)
                db.execSQL("DROP INDEX index_playlists_remoteId")
                insertPairs(db)
            }
            val database = open()
            try {
                assertJoined(database)
            } finally {
                database.close()
            }
        }

    private suspend fun assertJoined(database: SyncPlayerDatabase) {
        val job =
            NameSpellingUpdater(
                { database.nameSpellingDao() },
                { database.artistAliasDao() },
                scope,
            ).start()
        val expected =
            setOf(
                Triple("Le Chant des sirènes", "OrelSan", 3),
                Triple("Mach 6", "MC Solaar", 2),
                Triple("Modern Vampires Of The City", "Vampire Weekend", 3),
            )
        withTimeout(10_000) {
            database.librarySummaryDao().getAllAlbums().first { albums ->
                albums.map { Triple(it.name, it.artist, it.songCount) }.toSet() == expected
            }
        }
        assertEquals(
            listOf("MC Solaar", "OrelSan", "Vampire Weekend"),
            database
                .librarySummaryDao()
                .getAllArtists()
                .first()
                .map { it.name },
        )
        job.cancel()
        job.join()
    }

    private fun insertPairs(db: SupportSQLiteDatabase) {
        val songs =
            listOf(
                "OrelSan" to "Le Chant des sirènes",
                "OrelSan" to "Le Chant des sirènes",
                "Orelsan" to "Le Chant Des Sirènes",
                "Mc Solaar" to "Mach 6",
                "MC Solaar" to "Mach 6",
                "Vampire Weekend" to "Modern Vampires Of The City",
                "Vampire Weekend" to "Modern Vampires Of The City",
                "Vampire Weekend" to "Modern Vampires of the City",
            )
        songs.forEachIndexed { index, (artist, album) ->
            db.execSQL(
                "INSERT INTO songs (id, title, artist, albumArtist, album, albumId, duration, " +
                    "trackNumber, disc, year, dateAdded, displayName, playCount, rating, " +
                    "lastPlayed, lastModified, deletedAt, firstMissedAt) " +
                    "VALUES (?, 't', ?, ?, ?, ?, 1, 1, 1, 2020, 0, 'f', 7, 5, 0, 0, 0, 0)",
                arrayOf<Any?>(index + 1L, artist, artist, album, index + 1L),
            )
        }
        db.execSQL("INSERT INTO playlists VALUES (1, 'p', 0, NULL, 0, 0)")
        db.execSQL("INSERT INTO playlist_songs VALUES (1, 1, 3, 0)")
    }

    private fun open(): SyncPlayerDatabase =
        Room
            .databaseBuilder(context, SyncPlayerDatabase::class.java, dbName)
            .addMigrations(
                SyncPlayerDatabase.MIGRATION_10_11,
                SyncPlayerDatabase.MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17,
                MIGRATION_17_18,
                MIGRATION_18_19,
                MIGRATION_19_20,
                MIGRATION_20_21,
                MIGRATION_21_22,
            ).build()

    private fun create(
        version: Int,
        build: (SupportSQLiteDatabase) -> Unit,
    ) {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) = build(db)

                override fun onUpgrade(
                    db: SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int,
                ) = Unit
            }
        val configuration =
            SupportSQLiteOpenHelper.Configuration
                .builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        FrameworkSQLiteOpenHelperFactory().create(configuration).use { it.writableDatabase }
    }
}
