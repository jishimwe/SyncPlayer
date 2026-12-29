package com.jpishimwe.syncplayer.data.sync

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
     *   - lastModified: max of both (tracks the winning write time)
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
                resolvedLastPlayed == local.lastPlayed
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
}
