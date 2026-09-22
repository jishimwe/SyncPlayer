package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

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
 * Every non-grouped column is wrapped in `MAX()` so no result depends on which row within the
 * group SQLite chooses -- a bare column under `GROUP BY` is otherwise unspecified.
 */
@DatabaseView(
    viewName = "album_summaries",
    value = """
        SELECT albumId AS id, MAX(album) AS name, MAX(albumArtist) AS artist,
               COUNT(*) AS songCount, MAX(albumArtUri) AS albumArtUri
        FROM songs
        WHERE deletedAt = 0
        GROUP BY albumId
    """,
)
data class Album(
    val id: Long,
    val name: String,
    val artist: String,
    val songCount: Int,
    val albumArtUri: String?,
)
