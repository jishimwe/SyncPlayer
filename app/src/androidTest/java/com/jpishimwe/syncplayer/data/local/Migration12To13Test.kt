package com.jpishimwe.syncplayer.data.local

import android.content.Context
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

/**
 * [MIGRATION_12_13] against real SQLite: one row survives per `remoteId`, the newest, and its
 * members are the only ones left. Builds the two tables at their v12 shape by hand (the project
 * has `exportSchema = false`, so there is no schema JSON to replay) -- the same approach as
 * [SyncPlayerDatabaseMigrationTest].
 */
@RunWith(AndroidJUnit4::class)
class Migration12To13Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val dbName = "migration-12-13-test.db"

    @After
    fun cleanup() {
        context.deleteDatabase(dbName)
    }

    @Test
    fun keepsTheNewestRowPerRemoteIdAndDeletesTheLosersMembers() {
        openV12().use { db ->
            playlist(db, id = 1, remoteId = "a", lastModified = 100)
            playlist(db, id = 2, remoteId = "a", lastModified = 300) // newest
            playlist(db, id = 3, remoteId = "a", lastModified = 200)
            members(db, playlistId = 1, count = 4)
            members(db, playlistId = 2, count = 6)
            members(db, playlistId = 3, count = 5)

            MIGRATION_12_13.migrate(db)

            assertEquals(listOf(2L), ids(db))
            assertEquals(6, memberCount(db, playlistId = 2))
            assertEquals(6, totalMembers(db))
        }
    }

    @Test
    fun aTieGoesToTheLowestId() {
        openV12().use { db ->
            playlist(db, id = 5, remoteId = "a", lastModified = 100)
            playlist(db, id = 4, remoteId = "a", lastModified = 100)

            MIGRATION_12_13.migrate(db)

            assertEquals(listOf(4L), ids(db))
        }
    }

    @Test
    fun aNewestTombstoneWinsSoADeletedPlaylistStaysDeleted() {
        openV12().use { db ->
            playlist(db, id = 1, remoteId = "a", lastModified = 100)
            playlist(db, id = 2, remoteId = "a", lastModified = 500, deletedAt = 500)

            MIGRATION_12_13.migrate(db)

            assertEquals(listOf(2L), ids(db))
            db.query("SELECT deletedAt FROM playlists WHERE id = 2").use { c ->
                c.moveToFirst()
                assertEquals(500L, c.getLong(0))
            }
        }
    }

    @Test
    fun leavesDifferentRemoteIdsAndUnsyncedPlaylistsAlone() {
        openV12().use { db ->
            playlist(db, id = 1, remoteId = "a", lastModified = 100)
            playlist(db, id = 2, remoteId = "b", lastModified = 100)
            playlist(db, id = 3, remoteId = null, lastModified = 0)
            playlist(db, id = 4, remoteId = null, lastModified = 0)
            members(db, playlistId = 3, count = 2)

            MIGRATION_12_13.migrate(db)

            assertEquals(listOf(1L, 2L, 3L, 4L), ids(db))
            assertEquals(2, memberCount(db, playlistId = 3))
        }
    }

    @Test
    fun createsTheUniqueIndexRoomExpectsAndItRejectsADuplicate() {
        openV12().use { db ->
            playlist(db, id = 1, remoteId = "a", lastModified = 100)

            MIGRATION_12_13.migrate(db)

            db.query("PRAGMA index_list(playlists)").use { c ->
                val unique = mutableMapOf<String, Int>()
                while (c.moveToNext()) unique[c.getString(1)] = c.getInt(2)
                assertEquals(1, unique["index_playlists_remoteId"])
            }
            assertThrows(Exception::class.java) {
                playlist(db, id = 2, remoteId = "a", lastModified = 100)
            }
        }
    }

    @Test
    fun isSafeToRunOnACleanTable() {
        openV12().use { db ->
            playlist(db, id = 1, remoteId = "a", lastModified = 100)
            members(db, playlistId = 1, count = 3)

            MIGRATION_12_13.migrate(db)

            assertEquals(listOf(1L), ids(db))
            assertEquals(3, totalMembers(db))
        }
    }

    private fun playlist(
        db: SupportSQLiteDatabase,
        id: Long,
        remoteId: String?,
        lastModified: Long,
        deletedAt: Long = 0,
    ) {
        db.execSQL(
            "INSERT INTO playlists (id, name, createdAt, remoteId, lastModified, deletedAt) " +
                "VALUES (?, 'p', 0, ?, ?, ?)",
            arrayOf<Any?>(id, remoteId, lastModified, deletedAt),
        )
    }

    private fun members(
        db: SupportSQLiteDatabase,
        playlistId: Long,
        count: Int,
    ) {
        repeat(count) { position ->
            db.execSQL(
                "INSERT INTO playlist_songs (playlistId, songId, position) VALUES (?, ?, ?)",
                arrayOf<Any?>(playlistId, position.toLong() + 1, position),
            )
        }
    }

    private fun ids(db: SupportSQLiteDatabase): List<Long> =
        db.query("SELECT id FROM playlists ORDER BY id").use { c ->
            buildList { while (c.moveToNext()) add(c.getLong(0)) }
        }

    private fun memberCount(
        db: SupportSQLiteDatabase,
        playlistId: Long,
    ): Int =
        db.query("SELECT COUNT(*) FROM playlist_songs WHERE playlistId = $playlistId").use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private fun totalMembers(db: SupportSQLiteDatabase): Int =
        db.query("SELECT COUNT(*) FROM playlist_songs").use { c ->
            c.moveToFirst()
            c.getInt(0)
        }

    private fun openV12(): SupportSQLiteDatabase {
        val callback =
            object : SupportSQLiteOpenHelper.Callback(12) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "CREATE TABLE `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT " +
                            "NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                            "`remoteId` TEXT, `lastModified` INTEGER NOT NULL, " +
                            "`deletedAt` INTEGER NOT NULL)",
                    )
                    db.execSQL(
                        "CREATE TABLE `playlist_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT " +
                            "NOT NULL, `playlistId` INTEGER NOT NULL, `songId` INTEGER NOT NULL, " +
                            "`position` INTEGER NOT NULL)",
                    )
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
}
