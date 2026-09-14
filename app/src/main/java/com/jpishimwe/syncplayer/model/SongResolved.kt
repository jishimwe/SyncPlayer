package com.jpishimwe.syncplayer.model

import androidx.room.DatabaseView

/**
 * Read-only SQL view that resolves tag overrides and artist aliases on top of the base `songs`
 * table (#93). Every browse/search/count read query retargets to this view so overridden tags
 * and merged artists are reflected everywhere without Kotlin re-aggregation.
 *
 * Composition order: `song_override` first, then `artist_alias` over the coalesced result.
 * The view's own WHERE filters only `deletedAt = 0` (tombstones are never visible anywhere), so
 * retargeted queries drop their redundant `deletedAt = 0` clause.
 *
 * `hiddenAt` is deliberately **not** filtered here (#146/#147) — hiding a song is a browsing
 * concern, not an existence one, and the two live/sync read paths that must still see a hidden
 * row (`getSongById`/`getRating` for a currently-playing song, `getAllSongsList`/
 * `hasPendingSongChanges` for sync) share this same view. Every browse/search/count query must
 * add its own `hiddenAt = 0` filter explicitly.
 */
@DatabaseView(
    """
    SELECT
        s.id                                            AS id,
        COALESCE(o.title,       s.title)                AS title,
        COALESCE(a2.canonical,  o.artist,      s.artist)      AS artist,
        COALESCE(a1.canonical,  o.albumArtist, s.albumArtist) AS albumArtist,
        COALESCE(o.album,       s.album)                AS album,
        s.albumId       AS albumId,
        s.duration      AS duration,
        s.trackNumber   AS trackNumber,
        s.disc          AS disc,
        s.year          AS year,
        s.dateAdded     AS dateAdded,
        s.contentUri    AS contentUri,
        s.albumArtUri   AS albumArtUri,
        s.displayName   AS displayName,
        s.playCount     AS playCount,
        s.rating        AS rating,
        s.lastPlayed    AS lastPlayed,
        s.lastModified  AS lastModified,
        s.deletedAt     AS deletedAt,
        s.firstMissedAt AS firstMissedAt,
        s.hiddenAt      AS hiddenAt
    FROM songs s
    LEFT JOIN song_override o
        ON o.songId = s.id AND o.deletedAt = 0
    LEFT JOIN artist_alias a1
        ON a1.variant = COALESCE(o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
    LEFT JOIN artist_alias a2
        ON a2.variant = COALESCE(o.artist, s.artist) AND a2.deletedAt = 0
    WHERE s.deletedAt = 0
    """,
    viewName = "songs_resolved",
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
) {
    fun toSong(): Song =
        Song(
            id = id,
            title = title,
            artist = artist,
            albumArtist = albumArtist,
            album = album,
            albumId = albumId,
            duration = duration,
            trackNumber = trackNumber,
            disc = disc,
            year = year,
            dateAdded = dateAdded,
            contentUri = contentUri,
            albumArtUri = albumArtUri,
            displayName = displayName,
            playCount = playCount,
            rating = rating,
            lastPlayed = lastPlayed,
            lastModified = lastModified,
            deletedAt = deletedAt,
            firstMissedAt = firstMissedAt,
            hiddenAt = hiddenAt,
        )
}
