package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song

internal data class PushSnapshot(
    val fingerprints: Map<Long, String>,
    val songs: Map<String, SongUpload>,
    val aliases: List<Pair<ArtistAliasEntity, SyncChange>>,
    val playlists: List<PlaylistUpload>,
    val history: List<ListeningHistoryEntity>,
)

internal data class SongUpload(
    val fields: Map<String, Any?>,
    val revisions: List<SyncChange>,
)

internal data class PlaylistUpload(
    val playlist: PlaylistEntity,
    val songs: List<Song>,
    val revision: SyncChange,
    val complete: FirestorePlaylist? = null,
)
