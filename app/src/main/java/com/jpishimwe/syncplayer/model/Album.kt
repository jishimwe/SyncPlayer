package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

/** The `album_summaries` view name -- shared with `SyncPlayerDatabase`'s migrations. */
const val ALBUM_SUMMARIES_VIEW_NAME = "album_summaries"

/**
 * The `album_summaries` view's `SELECT`, shared with `SyncPlayerDatabase.MIGRATION_11_12` so a
 * migration cannot hand-retype this and drift from what Room actually expects on the class
 * below. `@DatabaseView.value` requires a compile-time constant, and this is a `const val`
 * precisely so it can be that single shared source rather than two copies of the same string.
 */
const val ALBUM_SUMMARIES_VIEW_SQL =
    """
        SELECT albumId AS id, MAX(album) AS name, MAX(albumArtist) AS artist,
               COUNT(*) AS songCount, MAX(albumArtUri) AS albumArtUri
        FROM songs_resolved
        WHERE hiddenAt = 0
        GROUP BY albumId
    """

/**
 * One album, grouped by `songs.albumId` (#129 is open on whether that's the right grouping
 * key -- unrelated to this view, which only fixes what gets *displayed* per group).
 *
 * `SongDao` used to build this projection three times by copy-paste, and the copies had
 * drifted: two selected the raw per-track `artist`, one selected `albumArtist`, so the same
 * album read a different artist depending on which screen asked for it (#158). [artist] is
 * decided to mean `albumArtist`: [SongDao.getAllArtists] already groups artists by it and
 * artist detail already reads it, so this makes an album agree with the artist page it is
 * filed under -- for a "various artists" compilation or a guest-featured track, [artist] is
 * the album's own credited artist, not whichever track's performer SQLite happened to pick.
 *
 * Reads `songs_resolved` (#93), so an album shows its overridden and alias-mapped tags, and
 * carries its own `hiddenAt = 0` because the view keeps hidden rows for live lookups.
 *
 * Every non-grouped column is wrapped in `MAX()` so no result depends on which row within the
 * group SQLite chooses -- a bare column under `GROUP BY` is otherwise unspecified.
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
