package com.jpishimwe.syncplayer.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Test

/**
 * #158: Room's generated `onValidateSchema` compares a `@DatabaseView`'s live `sqlite_master`
 * text against `"CREATE VIEW \`<name>\` AS " + <annotation value>.trim()` *verbatim*, not
 * semantically -- confirmed by reading the KSP-generated `SyncPlayerDatabase_Impl.kt`. A
 * migration that creates the view with hand-retyped SQL (different whitespace, a stray
 * `IF NOT EXISTS`, a line break moved) throws on every existing install the moment that text
 * differs, and nothing else in the offline suite can see it: `assembleDebugAndroidTest` only
 * *compiles* `SongDaoTest`, and `SongDaoTest` itself runs against a fresh
 * `inMemoryDatabaseBuilder` database, which takes Room's `createAllTables` path and never
 * exercises a migration at all.
 *
 * `MIGRATION_10_11` can't derive this text from the annotation at runtime the way a first
 * attempt at this test did: `@DatabaseView` is `AnnotationRetention.BINARY` (Room's own
 * source), so `Class.getAnnotation()` returns `null` for it on every JVM, always -- that isn't
 * an environment quirk, it threw the exact same `NullPointerException` inside the real
 * `MIGRATION_10_11.migrate()` here as it did in this test. The actual single source of truth is
 * `ALBUM_SUMMARIES_VIEW_SQL` / `ARTIST_SUMMARIES_VIEW_SQL` (`model/Album.kt` /
 * `model/Artist.kt`): `const val`s the `@DatabaseView` annotations and the migration both
 * reference, so they cannot drift apart. This test pins the exact text Room's codegen expects
 * (copied from the generated `SyncPlayerDatabase_Impl.kt`) and drives the real migration against
 * a captured [SupportSQLiteDatabase] to check it, so a future edit that reintroduces a
 * hand-retyped literal -- or breaks [createViewSql]'s formula -- fails here instead of on an
 * upgrading device.
 */
class SyncPlayerDatabaseMigrationSqlTest {
    @Test
    fun `MIGRATION_10_11 creates album_summaries with Room's exact expected text`() {
        assertEquals(EXPECTED_ALBUM_SUMMARIES_CREATE_SQL, captureMigration10To11Sql()[1])
    }

    @Test
    fun `MIGRATION_10_11 creates artist_summaries with Room's exact expected text`() {
        assertEquals(EXPECTED_ARTIST_SUMMARIES_CREATE_SQL, captureMigration10To11Sql()[3])
    }

    @Test
    fun `MIGRATION_10_11 drops each view first and never adds IF NOT EXISTS to the create`() {
        val executed = captureMigration10To11Sql()

        assertEquals(4, executed.size)
        assertEquals("DROP VIEW IF EXISTS `album_summaries`", executed[0])
        assertEquals("DROP VIEW IF EXISTS `artist_summaries`", executed[2])
        executed
            .filter { it.startsWith("CREATE VIEW") }
            .forEach { assertFalse(it.contains("IF NOT EXISTS")) }
    }

    @Test
    fun `MIGRATION_11_12 creates songs_resolved with Room's exact expected text`() {
        val creates = captureMigration11To12Sql().filter { it.startsWith("CREATE VIEW") }
        assertEquals(EXPECTED_SONGS_RESOLVED_CREATE_SQL, creates[0])
    }

    @Test
    fun `MIGRATION_11_12 recreates both summary views with Room's exact expected text`() {
        val creates = captureMigration11To12Sql().filter { it.startsWith("CREATE VIEW") }
        assertEquals(EXPECTED_ALBUM_SUMMARIES_V12_CREATE_SQL, creates[1])
        assertEquals(EXPECTED_ARTIST_SUMMARIES_V12_CREATE_SQL, creates[2])
    }

    @Test
    fun `MIGRATION_11_12 drops every view before creating any, then creates in dependency order`() {
        val viewStatements = captureMigration11To12Sql().filter { "VIEW" in it }

        assertEquals(
            listOf(
                "DROP VIEW IF EXISTS `album_summaries`",
                "DROP VIEW IF EXISTS `artist_summaries`",
                "DROP VIEW IF EXISTS `songs_resolved`",
                "CREATE VIEW `songs_resolved`",
                "CREATE VIEW `album_summaries`",
                "CREATE VIEW `artist_summaries`",
            ),
            viewStatements.map { it.substringBefore(" AS ") },
        )
        viewStatements
            .filter { it.startsWith("CREATE VIEW") }
            .forEach { assertFalse(it.contains("IF NOT EXISTS")) }
    }

    @Test
    fun `MIGRATION_11_12 adds both hidden columns before any view reads them`() {
        val executed = captureMigration11To12Sql()

        assertEquals(
            "ALTER TABLE songs ADD COLUMN hiddenAt INTEGER NOT NULL DEFAULT 0",
            executed[0],
        )
        assertEquals(
            "ALTER TABLE songs ADD COLUMN hiddenModifiedAt INTEGER NOT NULL DEFAULT 0",
            executed[1],
        )
    }

    private fun captureMigration11To12Sql(): List<String> {
        val executed = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        every { db.execSQL(any()) } answers { executed.add(firstArg()) }

        SyncPlayerDatabase.MIGRATION_11_12.migrate(db)
        return executed
    }

    private fun captureMigration10To11Sql(): List<String> {
        val executed = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        every { db.execSQL(any()) } answers { executed.add(firstArg()) }

        SyncPlayerDatabase.MIGRATION_10_11.migrate(db)
        return executed
    }

    private companion object {
        // v11, as MIGRATION_10_11 still creates it. Copied verbatim from `app/build/generated/ksp/*/SyncPlayerDatabase_Impl.kt`'s
        // `onValidateSchema` -- the text Room's own codegen expects `sqlite_master` to hold.
        val EXPECTED_ALBUM_SUMMARIES_CREATE_SQL =
            """
            |CREATE VIEW `album_summaries` AS SELECT albumId AS id, MAX(album) AS name, MAX(albumArtist) AS artist,
            |               COUNT(*) AS songCount, MAX(albumArtUri) AS albumArtUri
            |        FROM songs
            |        WHERE deletedAt = 0
            |        GROUP BY albumId
            """.trimMargin()

        val EXPECTED_ARTIST_SUMMARIES_CREATE_SQL =
            """
            |CREATE VIEW `artist_summaries` AS SELECT albumArtist AS name, COUNT(*) AS songCount,
            |               COUNT(DISTINCT albumId) AS albumCount,
            |               COALESCE(ai.imageUrl,
            |                   (SELECT albumArtUri FROM songs s2
            |                    WHERE s2.albumArtist = songs.albumArtist
            |                    AND s2.albumArtUri IS NOT NULL
            |                    AND s2.deletedAt = 0
            |                    ORDER BY s2.dateAdded DESC LIMIT 1)
            |               ) AS artUri
            |        FROM songs
            |        LEFT JOIN artist_images ai ON ai.artistName = songs.albumArtist
            |        WHERE deletedAt = 0
            |        GROUP BY albumArtist
            """.trimMargin()

        // v12 (#93): copied verbatim from the generated `SyncPlayerDatabase_Impl.kt` as above.
        val EXPECTED_SONGS_RESOLVED_CREATE_SQL =
            """
            |CREATE VIEW `songs_resolved` AS SELECT
            |            s.id AS id,
            |            COALESCE(o.title, s.title) AS title,
            |            COALESCE(a2.canonical, o.artist, s.artist) AS artist,
            |            COALESCE(a1.canonical, o.albumArtist, s.albumArtist) AS albumArtist,
            |            COALESCE(o.album, s.album) AS album,
            |            s.albumId AS albumId,
            |            s.duration AS duration,
            |            s.trackNumber AS trackNumber,
            |            s.disc AS disc,
            |            s.year AS year,
            |            s.dateAdded AS dateAdded,
            |            s.contentUri AS contentUri,
            |            s.albumArtUri AS albumArtUri,
            |            s.displayName AS displayName,
            |            s.playCount AS playCount,
            |            s.rating AS rating,
            |            s.lastPlayed AS lastPlayed,
            |            s.lastModified AS lastModified,
            |            s.deletedAt AS deletedAt,
            |            s.firstMissedAt AS firstMissedAt,
            |            s.hiddenAt AS hiddenAt,
            |            s.hiddenModifiedAt AS hiddenModifiedAt
            |        FROM songs s
            |        LEFT JOIN song_override o
            |            ON o.songId = s.id AND o.deletedAt = 0
            |        LEFT JOIN artist_alias a1
            |            ON a1.variant = COALESCE(o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
            |        LEFT JOIN artist_alias a2
            |            ON a2.variant = COALESCE(o.artist, s.artist) AND a2.deletedAt = 0
            |        WHERE s.deletedAt = 0
            """.trimMargin()

        val EXPECTED_ALBUM_SUMMARIES_V12_CREATE_SQL =
            """
            |CREATE VIEW `album_summaries` AS SELECT MIN(albumId) AS id, album AS name, albumArtist AS artist,
            |               COUNT(*) AS songCount,
            |               (SELECT s2.albumArtUri FROM songs_resolved s2
            |                WHERE s2.album = songs_resolved.album
            |                AND s2.albumArtist = songs_resolved.albumArtist
            |                AND s2.albumArtUri IS NOT NULL
            |                AND s2.hiddenAt = 0
            |                ORDER BY s2.disc ASC, s2.trackNumber ASC, s2.id ASC LIMIT 1) AS albumArtUri
            |        FROM songs_resolved
            |        WHERE hiddenAt = 0
            |        GROUP BY album, albumArtist
            """.trimMargin()

        val EXPECTED_ARTIST_SUMMARIES_V12_CREATE_SQL =
            """
            |CREATE VIEW `artist_summaries` AS SELECT albumArtist AS name, COUNT(*) AS songCount,
            |               COUNT(DISTINCT album) AS albumCount,
            |               COALESCE(ai.imageUrl,
            |                   (SELECT albumArtUri FROM songs_resolved s2
            |                    WHERE s2.albumArtist = songs_resolved.albumArtist
            |                    AND s2.albumArtUri IS NOT NULL
            |                    AND s2.hiddenAt = 0
            |                    ORDER BY s2.dateAdded DESC LIMIT 1)
            |               ) AS artUri
            |        FROM songs_resolved
            |        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
            |        WHERE hiddenAt = 0
            |        GROUP BY albumArtist
            """.trimMargin()
    }
}
