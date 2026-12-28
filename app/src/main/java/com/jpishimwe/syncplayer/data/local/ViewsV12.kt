package com.jpishimwe.syncplayer.data.local

/*
 * The three views exactly as schema v12 shipped them (#93, #129), kept for
 * SyncPlayerDatabase.MIGRATION_11_12. The live constants read tables that do not exist until
 * MIGRATION_13_14, which drops these views and creates the live ones.
 * Frozen history; never edit them.
 */

internal const val SONGS_RESOLVED_V12_VIEW_SQL =
    """
        SELECT
            s.id AS id,
            COALESCE(o.title, s.title) AS title,
            COALESCE(a2.canonical, o.artist, s.artist) AS artist,
            COALESCE(a1.canonical, o.albumArtist, s.albumArtist) AS albumArtist,
            COALESCE(o.album, s.album) AS album,
            s.albumId AS albumId,
            s.duration AS duration,
            s.trackNumber AS trackNumber,
            s.disc AS disc,
            s.year AS year,
            s.dateAdded AS dateAdded,
            s.contentUri AS contentUri,
            s.albumArtUri AS albumArtUri,
            s.displayName AS displayName,
            s.playCount AS playCount,
            s.rating AS rating,
            s.lastPlayed AS lastPlayed,
            s.lastModified AS lastModified,
            s.deletedAt AS deletedAt,
            s.firstMissedAt AS firstMissedAt,
            s.hiddenAt AS hiddenAt,
            s.hiddenModifiedAt AS hiddenModifiedAt
        FROM songs s
        LEFT JOIN song_override o
            ON o.songId = s.id AND o.deletedAt = 0
        LEFT JOIN artist_alias a1
            ON a1.variant = COALESCE(o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
        LEFT JOIN artist_alias a2
            ON a2.variant = COALESCE(o.artist, s.artist) AND a2.deletedAt = 0
        WHERE s.deletedAt = 0
    """

internal const val ALBUM_SUMMARIES_V12_VIEW_SQL =
    """
        SELECT MIN(albumId) AS id, album AS name, albumArtist AS artist,
               COUNT(*) AS songCount,
               (SELECT s2.albumArtUri FROM songs_resolved s2
                WHERE s2.album = songs_resolved.album
                AND s2.albumArtist = songs_resolved.albumArtist
                AND s2.albumArtUri IS NOT NULL
                AND s2.hiddenAt = 0
                ORDER BY s2.disc ASC, s2.trackNumber ASC, s2.id ASC LIMIT 1) AS albumArtUri
        FROM songs_resolved
        WHERE hiddenAt = 0
        GROUP BY album, albumArtist
    """

internal const val ARTIST_SUMMARIES_V12_VIEW_SQL =
    """
        SELECT albumArtist AS name, COUNT(*) AS songCount,
               COUNT(DISTINCT album) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.albumArtist = songs_resolved.albumArtist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.hiddenAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        WHERE hiddenAt = 0
        GROUP BY albumArtist
    """
