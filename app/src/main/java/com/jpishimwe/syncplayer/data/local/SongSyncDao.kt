package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import com.jpishimwe.syncplayer.model.Song

/**
 * Every `songs` read and write sync needs, and nothing else (#93, #146, #148).
 *
 * Sync identity is `SongFingerprint.compute(title, artist, album, duration)` -- the Firestore
 * document key -- so it must come from the tags every device's scanner sees identically: the raw
 * `songs` row. `songs_resolved` applies this device's overrides and aliases, so a fingerprint over
 * it moves the moment the user edits a tag or merges an artist, orphaning the song's synced play
 * count and splitting it from every other device (#148, and N4 at the scale of a whole artist).
 * Hiding is a browse filter, not an existence one, so hidden rows are included too (#146).
 *
 * The rule is enforced by structure rather than convention: **every query here names only the
 * `songs` table**, and `SyncOrchestrator` depends on this DAO instead of [SongDao], so it cannot
 * reach a display read. The two writes duplicate [SongDao]'s on purpose, for the same reason.
 */
@Dao
interface SongSyncDao {
    /**
     * Live raw rows, hidden ones included. Tombstones stay out so sync cannot resurrect a row
     * behind the reconciler's back -- the scanner is the single source of truth for existence.
     */
    @Query("SELECT * FROM songs WHERE deletedAt = 0")
    suspend fun getLiveRows(): List<Song>

    @Query("SELECT * FROM songs")
    suspend fun getAllRowsForSync(): List<Song>

    /**
     * A playlist's members as raw rows for `pushPlaylist`'s fingerprints -- **hidden members
     * included** (N1). A hidden-filtered read would drop them from the remote copy on the next
     * push, and every other device's pull would then delete them.
     */
    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId AND s.deletedAt = 0
        ORDER BY ps.position ASC
        """,
    )
    suspend fun getPlaylistSongRows(playlistId: Long): List<Song>

    @Query(
        """
        SELECT s.* FROM songs s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position, ps.id
        """,
    )
    suspend fun getPlaylistNoteRows(playlistId: Long): List<Song>

    /**
     * Whether `SyncOrchestrator.push` would upload anything from `songs` for [lastSync] -- the
     * metadata group (with its first-sync special case for non-empty rows) or the hidden group, each on its own
     * clock (#150), mirroring `songSyncPayload` without loading every row (#94).
     */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM songs
            WHERE deletedAt = 0
            AND (lastModified > :lastSync
                 OR (:lastSync = 0 AND (playCount > 0 OR rating > 0 OR lastPlayed > 0))
                 OR hiddenModifiedAt > :lastSync)
        )
        """,
    )
    suspend fun hasPendingSongChanges(lastSync: Long): Boolean

    @Query(
        """
        UPDATE songs SET
            playCount = :playCount,
            rating = :rating,
            lastPlayed = :playedAt,
            lastModified = :modifiedAt
        WHERE id = :songId
        """,
    )
    suspend fun applySyncDelta(
        songId: Long,
        playCount: Int,
        rating: Int,
        playedAt: Long,
        modifiedAt: Long,
    )

    /** Writes a pulled hidden group: the flag and the remote clock that won. */
    @Query("UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt WHERE id = :id")
    suspend fun applyHidden(
        id: Long,
        at: Long,
        modifiedAt: Long,
    )
}
