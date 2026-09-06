package com.jpishimwe.syncplayer.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Migration coverage for [SyncPlayerDatabase.MIGRATION_8_9] (#89 indices, #96 `disc` column).
 *
 * The project sets `exportSchema = false`, so there are no schema JSON assets for Room's
 * `MigrationTestHelper` to replay. Instead this builds the one table the migration touches at
 * its v8 shape, runs the migration SQL directly, and inspects the result with `PRAGMA`. The
 * index names asserted here are exactly the ones Room generates for `Song`'s `@Index` entries
 * (`index_<table>_<column>`); a mismatch would fail Room's schema validation at runtime.
 */
@RunWith(AndroidJUnit4::class)
class SyncPlayerDatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "migration-8-9-test.db"

    @After
    fun cleanup() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun migration8To9_addsDiscColumnBackfilledToOneAndCreatesIndices() {
        openV8Database().use { db ->
            db.execSQL(
                """
                INSERT INTO songs
                    (id, title, artist, albumArtist, album, albumId, duration, trackNumber,
                     year, dateAdded, contentUri, albumArtUri, playCount, rating, lastPlayed,
                     lastModified)
                VALUES
                    (1, 'Track', 'Artist', 'Artist', 'Album', 7, 1000, 3, 2020, 0,
                     NULL, NULL, 5, 4, 0, 0)
                """.trimIndent(),
            )

            SyncPlayerDatabase.MIGRATION_8_9.migrate(db)

            // disc column exists, is NOT NULL DEFAULT 1, and the pre-existing row backfilled to 1.
            db.query("SELECT disc, playCount, rating FROM songs WHERE id = 1").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
                assertEquals(5, c.getInt(1))
                assertEquals(4, c.getInt(2))
            }

            val indexNames =
                buildSet {
                    db.query("PRAGMA index_list(songs)").use { c ->
                        val nameColumn = c.getColumnIndexOrThrow("name")
                        while (c.moveToNext()) add(c.getString(nameColumn))
                    }
                }
            assertTrue(
                "missing generated indices: $indexNames",
                indexNames.containsAll(
                    listOf(
                        "index_songs_albumId",
                        "index_songs_artist",
                        "index_songs_albumArtist",
                        "index_songs_rating",
                        "index_songs_playCount",
                    ),
                ),
            )
        }
    }

    /** Opens a database whose `songs` table is at its v8 (pre-#89/#96) shape. */
    private fun openV8Database(): SupportSQLiteDatabase {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(8) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(V8_SONGS_DDL)
                }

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
        return FrameworkSQLiteOpenHelperFactory().create(configuration).writableDatabase
    }

    private companion object {
        val V8_SONGS_DDL =
            """
            CREATE TABLE songs (
                id INTEGER NOT NULL PRIMARY KEY,
                title TEXT NOT NULL,
                artist TEXT NOT NULL,
                albumArtist TEXT NOT NULL,
                album TEXT NOT NULL,
                albumId INTEGER NOT NULL,
                duration INTEGER NOT NULL,
                trackNumber INTEGER NOT NULL,
                year INTEGER NOT NULL,
                dateAdded INTEGER NOT NULL,
                contentUri TEXT,
                albumArtUri TEXT,
                playCount INTEGER NOT NULL DEFAULT 0,
                rating INTEGER NOT NULL DEFAULT 0,
                lastPlayed INTEGER NOT NULL DEFAULT 0,
                lastModified INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
    }
}
