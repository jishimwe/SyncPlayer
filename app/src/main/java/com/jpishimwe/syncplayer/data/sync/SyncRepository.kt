package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity

interface SyncRepository {
    /** Push one song's metadata (including hide flag and tag overrides). Upserts the Firestore document. */
    suspend fun pushSongMetadata(
        userId: String,
        fingerprint: String,
        song: Song,
        override: SongOverrideEntity? = null,
    )

    /** Pull all song metadata documents for the user. Returns fingerprint → metadata map. */
    suspend fun pullAllSongMetadata(userId: String): Map<String, FirestoreSongMetadata>

    /** Push one artist alias. Upserts the Firestore document at artistAliases/{sha1Hex(variant)}. */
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

    /** Pull all playlist documents. Returns remoteId → playlist map. */
    suspend fun pullAllPlaylists(userId: String): Map<String, FirestorePlaylist>

    /** Push listening history events. Each event is a new document (append-only). */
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
