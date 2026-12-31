package com.jpishimwe.syncplayer.data.local

/**
 * The exact `CREATE VIEW ...` text Room's generated `onValidateSchema` expects for a
 * `@DatabaseView`-annotated class -- `ViewInfo.equals` is a verbatim text comparison against
 * what `sqlite_master` reports for the view, not a semantic one, so a migration that creates the
 * view with hand-retyped SQL throws on every existing install the moment that text differs from
 * the annotation by so much as a newline or an `IF NOT EXISTS`.
 *
 * This can't be read back off the annotation at runtime the way a validation-style helper
 * normally would: `@DatabaseView` is `AnnotationRetention.BINARY` (Room's own source), so it is
 * present in the `.class` file for KSP to read at compile time but invisible to
 * `Class.getAnnotation()` at runtime -- that returns `null` unconditionally, on every JVM,
 * always. The single source of truth is instead [SONGS_RESOLVED_VIEW_SQL],
 * [ALBUM_SUMMARIES_VIEW_SQL] and [ARTIST_SUMMARIES_VIEW_SQL] themselves: `const val`s the `@DatabaseView` annotations on
 * [Album] / [Artist] and this function both reference, so the annotation and the migration
 * literally cannot drift apart the way the six `SongDao` queries drifted from each other (#158).
 */
internal fun createViewSql(
    viewName: String,
    selectSql: String,
): String = "CREATE VIEW `$viewName` AS ${selectSql.trim()}"

/**
 * The two summary views exactly as schema v11 shipped them (#158), over the raw `songs` table.
 * [SyncPlayerDatabase.MIGRATION_10_11] must keep creating *this* shape: the live constants now
 * read `songs_resolved`, which does not exist until [SyncPlayerDatabase.MIGRATION_11_12]. Room
 * never validates a v11 schema in this build -- every upgrade runs straight on to v12, which drops
 * and recreates both views from its own frozen text -- so these only need to be valid SQL at v11.
 * Frozen history; never edit them.
 */
internal const val ALBUM_SUMMARIES_V11_VIEW_SQL =
    """
        SELECT albumId AS id, MAX(album) AS name, MAX(albumArtist) AS artist,
               COUNT(*) AS songCount, MAX(albumArtUri) AS albumArtUri
        FROM songs
        WHERE deletedAt = 0
        GROUP BY albumId
    """

internal const val ARTIST_SUMMARIES_V11_VIEW_SQL =
    """
        SELECT albumArtist AS name, COUNT(*) AS songCount,
               COUNT(DISTINCT albumId) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs s2
                    WHERE s2.albumArtist = songs.albumArtist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.deletedAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs
        LEFT JOIN artist_images ai ON ai.artistName = songs.albumArtist
        WHERE deletedAt = 0
        GROUP BY albumArtist
    """
