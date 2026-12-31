package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song

interface SyncRepository {
    /**
     * Merge-writes [fields] -- the dirty groups `songSyncPayload` chose -- into the song's
     * Firestore document. Fields absent from the map are left as they are on the server.
     */
    suspend fun pushSongMetadata(
        userId: String,
        fingerprint: String,
        fields: Map<String, Any?>,
    )

    /**
     * Merge-writes every entry of [docs] (fingerprint → dirty fields), as [pushSongMetadata] would
     * one by one. The default is that loop; [SyncRepositoryImpl] overrides it with batched writes,
     * because one awaited round trip per song took about 106s for 1,330 songs (SY-5).
     */
    suspend fun pushSongMetadataBatch(
        userId: String,
        docs: Map<String, Map<String, Any?>>,
    ) {
        for ((fingerprint, fields) in docs) pushSongMetadata(userId, fingerprint, fields)
    }

    /** Pull all song metadata documents for the user. Returns fingerprint → metadata map. */
    suspend fun pullAllSongMetadata(userId: String): Map<String, FirestoreSongMetadata>

    /** Push one artist alias to `artistAliases/{sha1Hex(variant)}`. */
    suspend fun pushAlias(
        userId: String,
        alias: ArtistAliasEntity,
    )

    /** Pull all artist alias documents. Returns docId → alias map. */
    suspend fun pullAllAliases(userId: String): Map<String, FirestoreArtistAlias>

    /**
     * Push a playlist. Creates the Firestore document if [remoteId] is null (returns new remoteId).
     * Updates the document if [remoteId] is non-null (returns the same remoteId).
     */
    suspend fun pushPlaylist(
        userId: String,
        playlist: PlaylistEntity,
        songs: List<Song>,
    ): String

    suspend fun pushPlaylistSnapshot(
        userId: String,
        remoteId: String,
        playlist: FirestorePlaylist,
    ) {
        error("Sending a complete playlist snapshot is unavailable")
    }

    /** Pull all playlist documents. Returns remoteId → playlist map. */
    suspend fun pullAllPlaylists(userId: String): Map<String, FirestorePlaylist>

    /**
     * Push listening history events. One document per play, keyed by `{fingerprint}-{playedAt}`,
     * so pushing the same play again is a no-op overwrite.
     */
    suspend fun pushHistoryEvents(
        userId: String,
        events: List<ListeningHistoryEntity>,
        fingerprintMap: Map<Long, String>,
    )

    /** Pull listening history events created after [since] (exclusive). */
    suspend fun pullHistoryEvents(
        userId: String,
        since: Long,
    ): List<FirestoreHistoryEvent>
}
