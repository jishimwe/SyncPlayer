package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.model.ArtistAliasEntity

/**
 * Firestore document: users/{userId}/songs/{fingerprint}
 *
 * Firestore requires a no-arg constructor → all fields have default values.
 *
 * Three sync groups, each on its own clock (#93, #150): [lastModified] arbitrates only
 * `playCount` / `rating` / `lastPlayed`; [hiddenModifiedAt] the hidden flag; [overrideModifiedAt]
 * the four `override*` fields. A document written before #93, or by a device that never touched
 * a group, reads that group's clock as 0 and so never wins. `songSyncPayload` writes each group
 * only when it is dirty.
 *
 * No comments inside the constructor: `checkFirestoreKeepRules` parses it from source and
 * splits on commas.
 */
data class FirestoreSongMetadata(
    val playCount: Int = 0,
    val rating: Int = 0,
    val lastPlayed: Long = 0,
    val lastModified: Long = 0,
    val hiddenAt: Long = 0,
    val hiddenModifiedAt: Long = 0,
    val overrideTitle: String? = null,
    val overrideArtist: String? = null,
    val overrideAlbumArtist: String? = null,
    val overrideAlbum: String? = null,
    val overrideModifiedAt: Long = 0,
)

/**
 * Firestore document: users/{userId}/artistAliases/{sha1Hex(variant)} (#93). [variant] is
 * duplicated into the body because the document id is only its hash.
 */
data class FirestoreArtistAlias(
    val variant: String = "",
    val canonical: String = "",
    val lastModified: Long = 0,
    val deletedAt: Long = 0,
)

/** The document this alias is stored as. */
fun ArtistAliasEntity.toFirestore(): FirestoreArtistAlias =
    FirestoreArtistAlias(
        variant = variant,
        canonical = canonical,
        lastModified = lastModified,
        deletedAt = deletedAt,
    )

/**
 * Nested inside FirestorePlaylist.songs array.
 * Identifies a song in a playlist by fingerprint + position.
 */
data class FirestorePlaylistSong(
    val fingerprint: String = "",
    val position: Int = 0,
)

/**
 * Firestore document: users/{userId}/playlists/{remoteId}
 *
 * Write invariant: [deletedAt] is always written as a non-null `Long` (0 for live playlists,
 * a positive timestamp for tombstones). It stays nullable in the Kotlin model only for
 * deserialisation safety — historical documents written before this invariant was documented
 * may have a missing field, which Firestore's reflection-based deserialiser maps to `null`.
 *
 * All read sites must funnel through [isDeleted] rather than comparing [deletedAt] inline;
 * external providers (YTM, MusicBee) that write to `playlists/{remoteId}` are required to
 * honour the same write invariant.
 */
data class FirestorePlaylist(
    val name: String = "",
    val createdAt: Long = 0,
    val lastModified: Long = 0,
    val deletedAt: Long? = null,
    val songs: List<FirestorePlaylistSong> = emptyList(),
)

/** True iff the playlist is tombstoned. Tolerates legacy null/0 values as "not deleted". */
val FirestorePlaylist.isDeleted: Boolean get() = (deletedAt ?: 0L) > 0L

/**
 * Firestore document: users/{userId}/history/{autoId}
 */
data class FirestoreHistoryEvent(
    val fingerprint: String = "",
    val playedAt: Long = 0,
)
