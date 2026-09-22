package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

/**
 * One artist, grouped by `songs.albumArtist` -- the same key every `SongDao` album/artist
 * query now agrees on (#158). `artUri` prefers a manually fetched
 * [ArtistImage][com.jpishimwe.syncplayer.model.ArtistImage] and otherwise falls back to the
 * most recently added album art among songs sharing this same `albumArtist` (correlated on
 * `albumArtist`, not the unrelated per-track `artist`, so the fallback cannot pick art from a
 * same-named track artist that isn't part of this group).
 */
@DatabaseView(
    viewName = "artist_summaries",
    value = """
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
    """,
)
data class Artist(
    val name: String,
    val songCount: Int,
    val albumCount: Int,
    val artUri: String?,
)
