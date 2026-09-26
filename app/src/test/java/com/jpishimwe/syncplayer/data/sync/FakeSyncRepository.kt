package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity

class FakeSyncRepository : SyncRepository {
    // ── Captured calls ────────────────────────────────────────────────────────
    var pushSongCallCount = 0
    val pushedSongs = mutableListOf<Pair<String, Song>>() // fingerprint → song

    var pushPlaylistCallCount = 0
    val pushedPlaylists = mutableListOf<PlaylistEntity>()
    val pushedPlaylistSongs = mutableListOf<List<Song>>()
    var pushPlaylistRemoteId = "remote-id-1"

    var pushHistoryCallCount = 0
    val pushedHistoryEvents = mutableListOf<ListeningHistoryEntity>()

    // ── Stubbed return values ─────────────────────────────────────────────────
    var remoteSongs: Map<String, FirestoreSongMetadata> = emptyMap()
    var remotePlaylists: Map<String, FirestorePlaylist> = emptyMap()
    var remoteHistory: List<FirestoreHistoryEvent> = emptyList()

    var throwOnPush: Exception? = null
    var throwOnPull: Exception? = null

    // fingerprint → override, one per pushSongMetadata call
    val pushedOverrides = mutableListOf<Pair<String, SongOverrideEntity?>>()
    val pushedAliases = mutableListOf<ArtistAliasEntity>()
    var remoteAliases: Map<String, FirestoreArtistAlias> = emptyMap()

    // ── SyncRepository impl ───────────────────────────────────────────────────

    override suspend fun pushSongMetadata(
        userId: String,
        fingerprint: String,
        song: Song,
        override: SongOverrideEntity?,
    ) {
        throwOnPush?.let { throw it }
        pushSongCallCount++
        pushedSongs.add(fingerprint to song)
        pushedOverrides.add(fingerprint to override)
    }

    override suspend fun pushAlias(
        userId: String,
        alias: ArtistAliasEntity,
    ) {
        throwOnPush?.let { throw it }
        pushedAliases.add(alias)
    }

    override suspend fun pullAllAliases(userId: String): Map<String, FirestoreArtistAlias> {
        throwOnPull?.let { throw it }
        return remoteAliases
    }

    override suspend fun pullAllSongMetadata(userId: String): Map<String, FirestoreSongMetadata> {
        throwOnPull?.let { throw it }
        return remoteSongs
    }

    override suspend fun pushPlaylist(
        userId: String,
        playlist: PlaylistEntity,
        songs: List<Song>,
    ): String {
        throwOnPush?.let { throw it }
        pushPlaylistCallCount++
        pushedPlaylists.add(playlist)
        pushedPlaylistSongs.add(songs)
        return pushPlaylistRemoteId
    }

    override suspend fun pullAllPlaylists(userId: String): Map<String, FirestorePlaylist> {
        throwOnPull?.let { throw it }
        return remotePlaylists
    }

    override suspend fun pushHistoryEvents(
        userId: String,
        events: List<ListeningHistoryEntity>,
        fingerprintMap: Map<Long, String>,
    ) {
        throwOnPush?.let { throw it }
        pushHistoryCallCount++
        pushedHistoryEvents.addAll(events)
    }

    override suspend fun pullHistoryEvents(
        userId: String,
        since: Long,
    ): List<FirestoreHistoryEvent> {
        throwOnPull?.let { throw it }
        return remoteHistory
    }
}
