package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

/** The `artist_summaries` view name -- shared with `SyncPlayerDatabase`'s migrations. */
const val ARTIST_SUMMARIES_VIEW_NAME = "artist_summaries"

/**
 * The `artist_summaries` view's `SELECT`, shared with `SyncPlayerDatabase.MIGRATION_11_12` so a
 * migration cannot hand-retype this and drift from what Room actually expects on the class
 * below. `@DatabaseView.value` requires a compile-time constant, and this is a `const val`
 * precisely so it can be that single shared source rather than two copies of the same string.
 */
const val ARTIST_SUMMARIES_VIEW_SQL =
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

/**
 * One artist, grouped by `songs.albumArtist` -- the same key every `SongDao` album/artist
 * query now agrees on (#158). `artUri` prefers a manually fetched
 * [ArtistImage][com.jpishimwe.syncplayer.model.ArtistImage] and otherwise falls back to the
 * most recently added album art among songs sharing this same `albumArtist` (correlated on
 * `albumArtist`, not the unrelated per-track `artist`, so the fallback cannot pick art from a
 * same-named track artist that isn't part of this group).
 *
 * [albumCount] counts distinct album names, which within one `albumArtist` group is exactly
 * the number of `album_summaries` tiles filed under it (B12, #129) -- not `albumId`s.
 *
 * Reads `songs_resolved` (#93), so a merged artist's variants group under the canonical name and
 * the art fallback and `artist_images` lookup both key on it; `hiddenAt = 0` is its own filter.
 *
 * `ai.imageUrl` is a bare column under `GROUP BY albumArtist` but not an instance of the
 * nondeterminism this view otherwise guards against: `artist_images.artistName` is that table's
 * primary key, so the `LEFT JOIN` can match at most one `artist_images` row per group -- there
 * is no other row for SQLite to have picked instead.
 */
@DatabaseView(
    viewName = ARTIST_SUMMARIES_VIEW_NAME,
    value = ARTIST_SUMMARIES_VIEW_SQL,
)
data class Artist(
    val name: String,
    val songCount: Int,
    val albumCount: Int,
    val artUri: String?,
)
