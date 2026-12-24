package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity

/** Resolved values to apply to the local Song row after a pull. */
data class SongMetadataDelta(
    val playCount: Int,
    val rating: Int,
    val lastPlayed: Long,
    val lastModified: Long,
)

/** A pulled hidden group to apply locally (#93): the flag and the clock that won. */
data class HiddenDelta(
    val hiddenAt: Long,
    val modifiedAt: Long,
)

/** A pulled override bundle to apply locally (#93); all four null means "cleared". */
data class OverrideDelta(
    val title: String?,
    val artist: String?,
    val albumArtist: String?,
    val album: String?,
    val modifiedAt: Long,
) {
    val isClear: Boolean get() =
        title == null &&
            artist == null &&
            albumArtist == null &&
            album == null
}

object ConflictResolver {
    /**
     * Merges local song metadata with a remote snapshot.
     * Returns null if the local record is already up-to-date (no write needed).
     *
     * Rules:
     *   - playCount: max-wins (can only grow)
     *   - rating: last-write-wins by lastModified
     *   - lastPlayed: max-wins (most recent play is ground truth)
     *   - lastModified: max of both (tracks the winning write time). A newer remote clock is taken
     *     even when every value is equal, so a later push cannot move the document's clock back and
     *     let an older rating win (#233)
     */
    fun resolveSongMetadata(
        local: Song,
        remote: FirestoreSongMetadata,
    ): SongMetadataDelta? {
        val resolvedPlayCount = maxOf(local.playCount, remote.playCount)
        val resolvedRating =
            if (local.lastModified < remote.lastModified) {
                remote.rating
            } else {
                local.rating
            }
        val resolvedLastPlayed = maxOf(local.lastPlayed, remote.lastPlayed)
        val resolvedLastModified = maxOf(local.lastModified, remote.lastModified)

        val unchanged =
            resolvedPlayCount == local.playCount &&
                resolvedRating == local.rating &&
                resolvedLastPlayed == local.lastPlayed &&
                resolvedLastModified == local.lastModified
        return if (unchanged) {
            null
        } else {
            SongMetadataDelta(
                resolvedPlayCount,
                resolvedRating,
                resolvedLastPlayed,
                resolvedLastModified,
            )
        }
    }

    /**
     * The hidden group, last-write-wins on its own clock (#150) -- never on `lastModified`, so a
     * play or a rating on either device cannot decide it. Null unless the remote clock is
     * strictly newer; an equal clock is the same write seen twice.
     */
    fun resolveHidden(
        local: Song,
        remote: FirestoreSongMetadata,
    ): HiddenDelta? =
        if (remote.hiddenModifiedAt > local.hiddenModifiedAt) {
            HiddenDelta(remote.hiddenAt, remote.hiddenModifiedAt)
        } else {
            null
        }

    /**
     * The override bundle, last-write-wins on its own clock (#150): `song_override.lastModified`
     * locally, `overrideModifiedAt` remotely. [localOverride] must include a tombstone, whose clock
     * is the time of the clear. Null unless the remote clock is strictly newer.
     */
    fun resolveOverride(
        localOverride: SongOverrideEntity?,
        remote: FirestoreSongMetadata,
    ): OverrideDelta? =
        if (remote.overrideModifiedAt > (localOverride?.lastModified ?: 0L)) {
            OverrideDelta(
                title = remote.overrideTitle,
                artist = remote.overrideArtist,
                albumArtist = remote.overrideAlbumArtist,
                album = remote.overrideAlbum,
                modifiedAt = remote.overrideModifiedAt,
            )
        } else {
            null
        }

    /**
     * Whether a remote row (playlist, alias) should overwrite the local one.
     * Last-write-wins by lastModified. Remote wins on tie (trusts server clock).
     */
    fun remoteWins(
        local: Long,
        remote: Long,
    ): Boolean = remote >= local

    fun remotePlaylistWins(
        local: Long,
        remote: Long,
    ): Boolean = remoteWins(local, remote)

    /**
     * Merges local listening history with remote history events.
     *
     * This function combines both sets of history, maps remote fingerprints to local song IDs,
     * and removes duplicates based on the combination of song ID and timestamp.
     *
     * @param local The list of listening history records currently stored locally.
     * @param remote The list of history events retrieved from the remote source.
     * @param fingerPrintToSongId A mapping used to resolve remote song fingerprints to local database IDs.
     * @return A consolidated list of unique [ListeningHistoryEntity] records.
     */
    fun mergeHistoryEvent(
        local: List<ListeningHistoryEntity>,
        remote: List<FirestoreHistoryEvent>,
        fingerPrintToSongId: Map<String, Long>,
    ): List<ListeningHistoryEntity> {
        val remoteHistoryEntity =
            remote.mapNotNull {
                ListeningHistoryEntity(
                    songId = fingerPrintToSongId[it.fingerprint] ?: return@mapNotNull null,
                    playedAt = it.playedAt,
                )
            }

        return (local + remoteHistoryEntity).distinctBy { Pair(it.songId, it.playedAt) }
    }
}
