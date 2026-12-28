package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

/** The `album_summaries` view name -- shared with `SyncPlayerDatabase`'s migrations. */
const val ALBUM_SUMMARIES_VIEW_NAME = "album_summaries"

/**
 * The `album_summaries` view's `SELECT`, shared with `MIGRATION_13_14` so a migration
 * cannot hand-retype this and drift from what Room actually expects on the class
 * below. `@DatabaseView.value` requires a compile-time constant, and this is a `const val`
 * precisely so it can be that single shared source rather than two copies of the same string.
 */
const val ALBUM_SUMMARIES_VIEW_SQL =
    """
        SELECT MIN(albumId) AS id, album AS name, albumArtist AS artist,
               COUNT(*) AS songCount, MAX(art) AS albumArtUri
        FROM (
            SELECT album, albumArtist, albumId,
                   FIRST_VALUE(albumArtUri) OVER (
                       PARTITION BY album, albumArtist
                       ORDER BY albumArtUri IS NULL, disc, trackNumber, id
                   ) AS art
            FROM songs_resolved
            WHERE hiddenAt = 0
        )
        GROUP BY album, albumArtist
    """

/**
 * One album, grouped on the resolved `(album, albumArtist)`, not `albumId` (B12, #129).
 * MediaStore assigns several `albumId`s to one album -- measured on a real 1,330-song library,
 * 465 distinct `albumId` against 436 distinct `(album, albumArtist)`, including one album
 * carrying three ids with *overlapping* discs. [id] is therefore only the lowest member
 * `albumId`, and **not an identity**: one `albumId` can sit under two tiles, so two tiles can share
 * an [id]. An album is identified by its [AlbumKey] -- `(name, artist)`, this view's grouping key
 * -- everywhere above the DAO (#129).
 *
 * `SongDao` used to build this projection three times by copy-paste, and the copies had
 * drifted: two selected the raw per-track `artist`, one selected `albumArtist`, so the same
 * album read a different artist depending on which screen asked for it (#158). [artist] is
 * decided to mean `albumArtist`: [LibrarySummaryDao.getAllArtists] already groups artists by it and
 * artist detail already reads it, so this makes an album agree with the artist page it is
 * filed under -- for a "various artists" compilation or a guest-featured track, [artist] is
 * the album's own credited artist, not whichever track's performer SQLite happened to pick.
 *
 * Reads `songs_resolved` (#93), so an album shows its overridden and alias-mapped tags, and
 * carries its own `hiddenAt = 0` because the view keeps hidden rows for live lookups.
 *
 * No result depends on which row within the group SQLite chooses -- a bare column under
 * `GROUP BY` is otherwise unspecified: [name] and [artist] are the grouping key itself, [id] is
 * `MIN()`, and the art is picked by lowest `(disc, trackNumber)` among members that have art, so
 * it is stable across rescans and a member with no art cannot blank the tile. That art comes from
 * a window function, so the view reads the library once; a subquery per album read it once per
 * tile, which the joins of #168 made nearly three times slower.
 */
@DatabaseView(
    viewName = ALBUM_SUMMARIES_VIEW_NAME,
    value = ALBUM_SUMMARIES_VIEW_SQL,
)
data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val songCount: Int,
    val albumArtUri: String?,
)
