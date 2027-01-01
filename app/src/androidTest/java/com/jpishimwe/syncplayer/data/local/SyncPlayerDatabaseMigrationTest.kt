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
 * Migration coverage for [SyncPlayerDatabase.MIGRATION_8_9] (#89 indices, #96 `disc` column),
 * [SyncPlayerDatabase.MIGRATION_9_10] (#91/#92 reconciliation columns) and
 * [SyncPlayerDatabase.MIGRATION_11_12] (#93 hygiene tables, hidden columns, `songs_resolved`).
 *
 * Versions before 20 have no exported schema JSON for Room's `MigrationTestHelper` to replay (a
 * later step uses it, see [Migration20To21Test]). Instead this builds the one table the migration
 * touches at its v8 shape, runs the migration SQL directly, and inspects the result with `PRAGMA`.
 * The index names asserted here are exactly the ones Room generates for `Song`'s `@Index` entries
 * (`index_<table>_<column>`); a mismatch would fail Room's schema validation at runtime.
 */
@RunWith(AndroidJUnit4::class)
class SyncPlayerDatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "migration-test.db"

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

    @Test
    fun migration9To10_addsThreeColumnsWithDefaults_andPreservesUserMetadata() {
        openV9Database().use { db ->
            db.execSQL(
                """
                INSERT INTO songs
                    (id, title, artist, albumArtist, album, albumId, duration, trackNumber,
                     year, dateAdded, contentUri, albumArtUri, playCount, rating, lastPlayed,
                     lastModified, disc)
                VALUES
                    (1, 'Track', 'Artist', 'Artist', 'Album', 7, 1000, 3, 2020, 0,
                     NULL, NULL, 12, 5, 999, 4242, 2)
                """.trimIndent(),
            )

            SyncPlayerDatabase.MIGRATION_9_10.migrate(db)

            db
                .query(
                    "SELECT deletedAt, firstMissedAt, displayName, playCount, rating, " +
                        "lastPlayed, lastModified, disc FROM songs WHERE id = 1",
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    // The three new columns backfill to their "live, never missed, unknown
                    // filename" defaults -- the state the reconciler expects of a pre-#91 row.
                    assertEquals(0L, c.getLong(0))
                    assertEquals(0L, c.getLong(1))
                    assertEquals("", c.getString(2))
                    // User-owned metadata is untouched: this is the whole point of ADD COLUMN
                    // over a table rebuild.
                    assertEquals(12, c.getInt(3))
                    assertEquals(5, c.getInt(4))
                    assertEquals(999L, c.getLong(5))
                    assertEquals(4242L, c.getLong(6))
                    assertEquals(2, c.getInt(7))
                }
        }
    }

    /**
     * #93: from a real v11 shape -- v10's `songs` plus `artist_images` and `main`'s two summary
     * views, built by running the shipped [SyncPlayerDatabase.MIGRATION_10_11] -- to v12. User
     * metadata survives, both hidden columns backfill to 0, the two tables exist, and the rebuilt
     * views read: `songs_resolved` keeps a hidden row and drops a tombstone.
     */
    @Test
    fun migration11To12_addsHiddenColumnsAndTables_andRebuildsTheViews() {
        openV10Database().use { db ->
            db.execSQL(ARTIST_IMAGES_DDL)
            db.execSQL(
                """
                INSERT INTO songs
                    (id, title, artist, albumArtist, album, albumId, duration, trackNumber,
                     year, dateAdded, contentUri, albumArtUri, playCount, rating, lastPlayed,
                     lastModified, disc, deletedAt, firstMissedAt, displayName)
                VALUES
                    (1, 'Visible', 'Artist', 'Artist', 'Album', 7, 1000, 3, 2020, 0,
                     NULL, NULL, 12, 5, 999, 4242, 2, 0, 0, 'visible.mp3'),
                    (2, 'Hidden', 'Artist', 'Artist', 'Album', 7, 1000, 4, 2020, 0,
                     NULL, NULL, 0, 0, 0, 0, 1, 0, 0, 'hidden.mp3'),
                    (3, 'Tombstoned', 'Artist', 'Artist', 'Album', 7, 1000, 5, 2020, 0,
                     NULL, NULL, 0, 0, 0, 0, 1, 777, 0, 'gone.mp3')
                """.trimIndent(),
            )
            SyncPlayerDatabase.MIGRATION_10_11.migrate(db)

            SyncPlayerDatabase.MIGRATION_11_12.migrate(db)

            db
                .query(
                    "SELECT hiddenAt, hiddenModifiedAt, playCount, rating, lastPlayed, " +
                        "lastModified, disc FROM songs WHERE id = 1",
                ).use { c ->
                    assertTrue(c.moveToFirst())
                    assertEquals(0L, c.getLong(0))
                    assertEquals(0L, c.getLong(1))
                    assertEquals(12, c.getInt(2))
                    assertEquals(5, c.getInt(3))
                    assertEquals(999L, c.getLong(4))
                    assertEquals(4242L, c.getLong(5))
                    assertEquals(2, c.getInt(6))
                }
            db.query("SELECT count(*) FROM artist_alias").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }
            db.query("SELECT count(*) FROM song_override").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(0, c.getInt(0))
            }

            db.execSQL("UPDATE songs SET hiddenAt = 50, hiddenModifiedAt = 50 WHERE id = 2")
            val resolvedIds =
                buildSet {
                    db.query("SELECT id FROM songs_resolved").use { c ->
                        while (c.moveToNext()) add(c.getLong(0))
                    }
                }
            assertEquals(setOf(1L, 2L), resolvedIds)
            db.query("SELECT count(*) FROM album_summaries").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals(1, c.getInt(0))
            }
            db.query("SELECT name FROM artist_summaries").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("Artist", c.getString(0))
            }
        }
    }

    /** Opens a database whose `songs` table is at its v8 (pre-#89/#96) shape. */
    private fun openV8Database(): SupportSQLiteDatabase =
        openDatabase(version = 8, ddl = V8_SONGS_DDL)

    /** Opens a database whose `songs` table is at its v9 (post-#96, pre-#91) shape. */
    private fun openV9Database(): SupportSQLiteDatabase =
        openDatabase(version = 9, ddl = V9_SONGS_DDL)

    /** Opens a database whose `songs` table is at its v10 (post-#91, pre-#158) shape. */
    private fun openV10Database(): SupportSQLiteDatabase =
        openDatabase(version = 10, ddl = V10_SONGS_DDL)

    private fun openDatabase(
        version: Int,
        ddl: String,
    ): SupportSQLiteDatabase {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(ddl)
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

        /** v9 is v8 plus the `disc` column MIGRATION_8_9 added (#96). */
        val V9_SONGS_DDL =
            V8_SONGS_DDL.replace(
                "lastModified INTEGER NOT NULL DEFAULT 0",
                "lastModified INTEGER NOT NULL DEFAULT 0, disc INTEGER NOT NULL DEFAULT 1",
            )

        /** v10 is v9 plus the three reconciliation columns MIGRATION_9_10 added (#91/#92). */
        val V10_SONGS_DDL =
            V9_SONGS_DDL.replace(
                "disc INTEGER NOT NULL DEFAULT 1",
                "disc INTEGER NOT NULL DEFAULT 1, deletedAt INTEGER NOT NULL DEFAULT 0, " +
                    "firstMissedAt INTEGER NOT NULL DEFAULT 0, displayName TEXT NOT NULL DEFAULT ''",
            )

        /** `artist_summaries` joins this table; it has existed since MIGRATION_7_8. */
        const val ARTIST_IMAGES_DDL =
            "CREATE TABLE IF NOT EXISTS artist_images " +
                "(artistName TEXT NOT NULL PRIMARY KEY, imageUrl TEXT, fetchedAt INTEGER NOT NULL)"
    }
}
