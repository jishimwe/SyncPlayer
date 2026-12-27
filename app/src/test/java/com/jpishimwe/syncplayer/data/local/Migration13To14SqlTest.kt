package com.jpishimwe.syncplayer.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Pins what [MIGRATION_13_14] sends to SQLite (#168): Room compares a view's text verbatim, so one
 * moved line break fails every upgrading install. The expected text is copied from the generated
 * `SyncPlayerDatabase_Impl.kt`. The behaviour is checked in the instrumented `Migration13To14Test`.
 * What the older migrations create is pinned in [SyncPlayerDatabaseMigrationSqlTest].
 */
class Migration13To14SqlTest {
    @Test
    fun `migrates from 13 to 14`() {
        assertEquals(13, MIGRATION_13_14.startVersion)
        assertEquals(14, MIGRATION_13_14.endVersion)
    }

    @Test
    fun `creates the tables first, then rebuilds the views in dependency order`() {
        assertEquals(
            listOf(
                "CREATE TABLE IF NOT EXISTS `artist_spelling`",
                "CREATE TABLE IF NOT EXISTS `album_spelling`",
                "DROP VIEW IF EXISTS `album_summaries`",
                "DROP VIEW IF EXISTS `artist_summaries`",
                "DROP VIEW IF EXISTS `songs_resolved`",
                "CREATE VIEW `songs_resolved`",
                "CREATE VIEW `album_summaries`",
                "CREATE VIEW `artist_summaries`",
            ),
            capture().map { it.substringBefore(" (").substringBefore(" AS ") },
        )
    }

    @Test
    fun `creates the tables with Room's exact DDL`() {
        assertEquals(
            listOf(
                "CREATE TABLE IF NOT EXISTS `artist_spelling` (`raw` TEXT NOT NULL, " +
                    "`shown` TEXT NOT NULL, PRIMARY KEY(`raw`))",
                "CREATE TABLE IF NOT EXISTS `album_spelling` (`raw` TEXT NOT NULL, " +
                    "`albumArtist` TEXT NOT NULL, `shown` TEXT NOT NULL, " +
                    "PRIMARY KEY(`raw`, `albumArtist`))",
            ),
            capture().take(2),
        )
    }

    @Test
    fun `creates every view with Room's exact expected text`() {
        assertEquals(
            listOf(SONGS_RESOLVED, ALBUM_SUMMARIES, ARTIST_SUMMARIES),
            capture().takeLast(3),
        )
    }

    private fun capture(): List<String> {
        val executed = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        every { db.execSQL(any()) } answers { executed.add(firstArg()) }

        MIGRATION_13_14.migrate(db)
        return executed
    }

    private companion object {
        val SONGS_RESOLVED =
            """
            |CREATE VIEW `songs_resolved` AS SELECT
            |            s.id AS id,
            |            COALESCE(o.title, s.title) AS title,
            |            COALESCE(a2.canonical, n2.shown, o.artist, s.artist) AS artist,
            |            COALESCE(a1.canonical, n1.shown, o.albumArtist, s.albumArtist) AS albumArtist,
            |            COALESCE(n3.shown, o.album, s.album) AS album,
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
            |        LEFT JOIN artist_spelling n1
            |            ON n1.raw = COALESCE(o.albumArtist, s.albumArtist)
            |        LEFT JOIN artist_spelling n2
            |            ON n2.raw = COALESCE(o.artist, s.artist)
            |        LEFT JOIN artist_alias a1
            |            ON a1.variant = COALESCE(n1.shown, o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
            |        LEFT JOIN artist_alias a2
            |            ON a2.variant = COALESCE(n2.shown, o.artist, s.artist) AND a2.deletedAt = 0
            |        LEFT JOIN album_spelling n3
            |            ON n3.raw = COALESCE(o.album, s.album)
            |            AND n3.albumArtist = COALESCE(a1.canonical, n1.shown, o.albumArtist, s.albumArtist)
            |        WHERE s.deletedAt = 0
            """.trimMargin()

        val ALBUM_SUMMARIES =
            """
            |CREATE VIEW `album_summaries` AS SELECT MIN(albumId) AS id, album AS name, albumArtist AS artist,
            |               COUNT(*) AS songCount, MAX(art) AS albumArtUri
            |        FROM (
            |            SELECT album, albumArtist, albumId,
            |                   FIRST_VALUE(albumArtUri) OVER (
            |                       PARTITION BY album, albumArtist
            |                       ORDER BY albumArtUri IS NULL, disc, trackNumber, id
            |                   ) AS art
            |            FROM songs_resolved
            |            WHERE hiddenAt = 0
            |        )
            |        GROUP BY album, albumArtist
            """.trimMargin()

        val ARTIST_SUMMARIES =
            """
            |CREATE VIEW `artist_summaries` AS SELECT r.albumArtist AS name, COUNT(*) AS songCount,
            |               COUNT(DISTINCT r.album) AS albumCount,
            |               COALESCE(ai.imageUrl, MAX(r.art)) AS artUri
            |        FROM (
            |            SELECT album, albumArtist,
            |                   FIRST_VALUE(albumArtUri) OVER (
            |                       PARTITION BY albumArtist
            |                       ORDER BY albumArtUri IS NULL, dateAdded DESC, id
            |                   ) AS art
            |            FROM songs_resolved
            |            WHERE hiddenAt = 0
            |        ) r
            |        LEFT JOIN artist_images ai ON ai.artistName = r.albumArtist
            |        GROUP BY r.albumArtist
            """.trimMargin()
    }
}
