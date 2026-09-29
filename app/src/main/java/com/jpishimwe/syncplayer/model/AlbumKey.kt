package com.jpishimwe.syncplayer.model

/**
 * An album's identity: the resolved `(album, albumArtist)` pair that `album_summaries` groups on
 * (B12, #129).
 *
 * Not `albumId`. MediaStore gives one album several `albumId`s (a box set measured at three),
 * and one `albumId` can land in two groups (an untagged compilation, an album override), so no
 * single id can stand for a tile -- [Album.id] is only its lowest member's. Anything that asks
 * "is this song on that album?" or "which songs are that album?" compares keys instead, so it
 * agrees with the grid by construction.
 *
 * Both halves come from `songs_resolved`, so a [Song] read from the database and the [Album]
 * tile it sits under compare on the same override- and alias-applied values. A queued song
 * carries the values it was resolved with when it was queued.
 */
data class AlbumKey(
    val album: String,
    val albumArtist: String,
)

/** The key this tile groups on -- `name` and `artist` are `album_summaries`' grouping columns. */
val Album.key: AlbumKey get() = AlbumKey(album = name, albumArtist = artist)

val Song.albumKey: AlbumKey get() = AlbumKey(album = album, albumArtist = albumArtist)

/**
 * The key as one `String`, for lazy-list and grid item keys -- which on Android must be storable in
 * a `Bundle`, so the data class itself cannot be one. `\u001F` (unit separator) does not occur in
 * a tag, so two different keys never map to the same string. Unlike `Album.id`, no two tiles share
 * it, which is what keeps a grid from throwing on a duplicate key (#129).
 */
val AlbumKey.stableId: String get() = "$album\u001F$albumArtist"

/** A shared-element key both ends of the album-art transition can build from the key alone. */
val AlbumKey.artSharedElementKey: String get() = "album_art_$stableId"

/** An album's songs in play order: disc, then track. The DAO already orders this way. */
fun List<Song>.inAlbumOrder(): List<Song> = sortedWith(compareBy({ it.disc }, { it.trackNumber }))
