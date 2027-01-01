package com.jpishimwe.syncplayer.data.local

import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [MIGRATION_20_21] from the exported v20 schema to the exported v21 one. Room validates the
 * tables, indices and views; this also checks that every row survives unchanged.
 */
@RunWith(AndroidJUnit4::class)
class Migration20To21Test {
    @get:Rule
    val helper =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            SyncPlayerDatabase::class.java,
        )

    @After
    fun cleanup() {
        InstrumentationRegistry.getInstrumentation().targetContext.deleteDatabase(DB_NAME)
    }

    @Test
    fun createsTheIndicesAndKeepsEveryRow() {
        val before =
            helper.createDatabase(DB_NAME, 20).use { db ->
                insertRows(db)
                dump(db)
            }
        assertEquals(2, before.getValue("songs").size)
        assertEquals(3, before.getValue("listening_history").size)
        assertEquals(3, before.getValue("playlist_songs").size)

        helper.runMigrationsAndValidate(DB_NAME, 21, true, MIGRATION_20_21).use { db ->
            assertEquals(before, dump(db))
            assertEquals(
                listOf("index_listening_history_fingerprint", "index_listening_history_songId"),
                indices(db, "listening_history"),
            )
            assertEquals(
                listOf("index_playlist_songs_playlistId_position"),
                indices(db, "playlist_songs"),
            )
        }
    }

    private fun insertRows(db: SupportSQLiteDatabase) {
        song(db, id = 1, deletedAt = 0)
        // A tombstone keeps the plays and the rating of a file that may come back.
        song(db, id = 2, deletedAt = 9000)
        // The same play may be stored once per account, so these two must both survive.
        play(db, songId = 1, playedAt = 500, account = "a")
        play(db, songId = 1, playedAt = 500, account = "b")
        play(db, songId = 2, playedAt = 600, account = null)
        db.execSQL(
            "INSERT INTO playlists (id, name, createdAt, remoteId, lastModified, deletedAt) " +
                "VALUES (1, 'kept', 1, 'r1', 1, 0), (2, 'deleted', 1, 'r2', 7000, 7000)",
        )
        // Playlist 2 is deleted here; its members may be their only copy.
        db.execSQL(
            "INSERT INTO playlist_songs (playlistId, songId, position) " +
                "VALUES (1, 1, 0), (2, 1, 0), (2, 2, 1)",
        )
    }

    private fun song(
        db: SupportSQLiteDatabase,
        id: Long,
        deletedAt: Long,
    ) = db.execSQL(
        "INSERT INTO songs (id, title, artist, albumArtist, album, albumId, duration, " +
            "trackNumber, disc, year, dateAdded, displayName, playCount, rating, lastPlayed, " +
            "lastModified, deletedAt, firstMissedAt, hiddenAt, hiddenModifiedAt) " +
            "VALUES (?, 't', 'a', 'a', 'b', 1, 1, 1, 1, 2020, 0, 'f', 7, 5, 500, 0, ?, 0, 0, 0)",
        arrayOf<Any?>(id, deletedAt),
    )

    private fun play(
        db: SupportSQLiteDatabase,
        songId: Long,
        playedAt: Long,
        account: String?,
    ) = db.execSQL(
        "INSERT INTO listening_history " +
            "(songId, playedAt, fingerprint, recordingAccount, counted) VALUES (?, ?, 'fp' || ?, ?, 1)",
        arrayOf<Any?>(songId, playedAt, songId, account),
    )

    /** Every row of every table, except Room's own (the schema's hash) and Android's (the locale). */
    private fun dump(db: SupportSQLiteDatabase): Map<String, List<List<String?>>> =
        strings(
            db,
            "SELECT name FROM sqlite_master WHERE type = 'table' " +
                "AND name NOT IN ('room_master_table', 'android_metadata')",
        ).associateWith { table ->
            db.query("SELECT * FROM `$table` ORDER BY 1, 2").use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        add(List(cursor.columnCount) { cursor.getString(it) })
                    }
                }
            }
        }

    private fun indices(
        db: SupportSQLiteDatabase,
        table: String,
    ) = strings(
        db,
        "SELECT name FROM sqlite_master WHERE type = 'index' AND tbl_name = '$table' ORDER BY name",
    )

    private fun strings(
        db: SupportSQLiteDatabase,
        sql: String,
    ): List<String> =
        db.query(sql).use { cursor ->
            buildList { while (cursor.moveToNext()) add(cursor.getString(0)) }
        }

    private companion object {
        const val DB_NAME = "migration-20-21-test.db"
    }
}
