package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

/** The `songs_resolved` view name -- shared with `MIGRATION_13_14`. */
const val SONGS_RESOLVED_VIEW_NAME = "songs_resolved"

/**
 * The `songs_resolved` view's `SELECT`, shared with `MIGRATION_13_14` for the same reason
 * as [ALBUM_SUMMARIES_VIEW_SQL]: Room validates a view's DDL verbatim, so the
 * migration must create it from this exact constant, never from a retyped copy (#158).
 *
 * The column list is exactly `songs`' columns, same names and order, so `SELECT * FROM
 * songs_resolved` maps straight onto [Song].
 */
const val SONGS_RESOLVED_VIEW_SQL =
    """
        SELECT
            s.id AS id,
            COALESCE(o.title, s.title) AS title,
            COALESCE(a2.canonical, n2.shown, o.artist, s.artist) AS artist,
            COALESCE(a1.canonical, n1.shown, o.albumArtist, s.albumArtist) AS albumArtist,
            COALESCE(n3.shown, o.album, s.album) AS album,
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
        LEFT JOIN artist_spelling n1
            ON n1.raw = COALESCE(o.albumArtist, s.albumArtist)
        LEFT JOIN artist_spelling n2
            ON n2.raw = COALESCE(o.artist, s.artist)
        LEFT JOIN artist_alias a1
            ON a1.variant = COALESCE(n1.shown, o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
        LEFT JOIN artist_alias a2
            ON a2.variant = COALESCE(n2.shown, o.artist, s.artist) AND a2.deletedAt = 0
        LEFT JOIN album_spelling n3
            ON n3.raw = COALESCE(o.album, s.album)
            AND n3.albumArtist = COALESCE(a1.canonical, n1.shown, o.albumArtist, s.albumArtist)
        WHERE s.deletedAt = 0
    """

/**
 * The display model (#93): every live song with its tag overrides, name spellings and artist
 * aliases applied. Overrides compose first, then the joined spelling (#168), then aliases over the
 * result, so a merge made by hand wins. A name without a spelling row shows as it is tagged.
 *
 * Tombstones are filtered here; **hidden rows are not** (#146, #147). Hiding is a browse filter,
 * not an existence one: a live lookup (Now Playing's `getSongById`) and the hygiene screen's
 * hidden list must still see a hidden row, so every browse / search / count query adds its own
 * `hiddenAt = 0`.
 *
 * This is **never** a sync source (#148): a fingerprint over resolved tags moves the moment the
 * user edits a tag or merges an artist. Sync reads raw rows through `SongSyncDao`.
 *
 * Queries select `*` from this view into [Song]; this class exists only to declare the view.
 */
@DatabaseView(
    viewName = SONGS_RESOLVED_VIEW_NAME,
    value = SONGS_RESOLVED_VIEW_SQL,
)
data class SongResolved(
    val id: Long,
    val title: String,
    val artist: String,
    val albumArtist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    val trackNumber: Int,
    val disc: Int,
    val year: Int,
    val dateAdded: Long,
    val contentUri: String?,
    val albumArtUri: String?,
    val displayName: String,
    val playCount: Int,
    val rating: Int,
    val lastPlayed: Long,
    val lastModified: Long,
    val deletedAt: Long,
    val firstMissedAt: Long,
    val hiddenAt: Long,
    val hiddenModifiedAt: Long,
)
