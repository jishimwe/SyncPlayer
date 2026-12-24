package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song

class FakeSyncRepository : SyncRepository {
    // ── Captured calls ────────────────────────────────────────────────────────
    var pushSongCallCount = 0
    val pushedSongs = mutableListOf<Pair<String, Map<String, Any?>>>() // fingerprint → fields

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

    /** Fails only the history read, the last of a pull's four network reads (SY-3). */
    var throwOnPullHistory: Exception? = null

    /**
     * Opt-in server behaviour: a push merge-writes into [remoteSongs] / [remoteAliases] as
     * Firestore's `SetOptions.merge()` would (named fields overwrite, absent ones are kept), so
     * two `HygieneSyncHarness` devices sharing this fake see each other's writes. Off by default,
     * so the older suites keep treating [remoteSongs] as a fixed stub.
     */
    var mergePushesIntoRemote = false

    /** Runs once, inside the next push of any kind: a user editing while a sync runs (#233). */
    var duringPush: (() -> Unit)? = null

    private fun runDuringPush() {
        val change = duringPush
        duringPush = null
        change?.invoke()
    }

    /** Runs once, after a pull's last read: another device writing before this one's push (#233). */
    var afterPull: (() -> Unit)? = null

    val pushedAliases = mutableListOf<ArtistAliasEntity>()
    var remoteAliases: Map<String, FirestoreArtistAlias> = emptyMap()

    // ── SyncRepository impl ───────────────────────────────────────────────────

    override suspend fun pushSongMetadata(
        userId: String,
        fingerprint: String,
        fields: Map<String, Any?>,
    ) {
        throwOnPush?.let { throw it }
        pushSongCallCount++
        pushedSongs.add(fingerprint to fields)
        runDuringPush()
        if (mergePushesIntoRemote) {
            val current = remoteSongs[fingerprint] ?: FirestoreSongMetadata()
            remoteSongs = remoteSongs + (fingerprint to current.mergedWith(fields))
        }
    }

    override suspend fun pushAlias(
        userId: String,
        alias: ArtistAliasEntity,
    ) {
        throwOnPush?.let { throw it }
        pushedAliases.add(alias)
        if (mergePushesIntoRemote) {
            val doc =
                FirestoreArtistAlias(
                    alias.variant,
                    alias.canonical,
                    alias.lastModified,
                    alias.deletedAt,
                )
            remoteAliases = remoteAliases + (alias.variant to doc)
        }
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
        runDuringPush()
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
        runDuringPush()
        if (mergePushesIntoRemote) {
            // One document per play, keyed as the real adapter keys it, so a repeat overwrites.
            val byKey = remoteHistory.associateBy { it.fingerprint to it.playedAt }.toMutableMap()
            for (event in events) {
                val fingerprint = fingerprintMap[event.songId] ?: continue
                byKey[fingerprint to event.playedAt] =
                    FirestoreHistoryEvent(fingerprint, event.playedAt)
            }
            remoteHistory = byKey.values.toList()
        }
    }

    override suspend fun pullHistoryEvents(
        userId: String,
        since: Long,
    ): List<FirestoreHistoryEvent> {
        throwOnPull?.let { throw it }
        throwOnPullHistory?.let { throw it }
        val events =
            if (mergePushesIntoRemote) {
                remoteHistory.filter { it.playedAt >= since }
            } else {
                remoteHistory
            }
        val change = afterPull
        afterPull = null
        change?.invoke()
        return events
    }
}

/** A merge-write as Firestore applies it: only the keys present in [fields] change. */
@Suppress("UNCHECKED_CAST")
private fun FirestoreSongMetadata.mergedWith(fields: Map<String, Any?>): FirestoreSongMetadata {
    fun <T> pick(
        key: String,
        current: T,
    ): T = if (key in fields) fields[key] as T else current
    return FirestoreSongMetadata(
        playCount = pick("playCount", playCount),
        rating = pick("rating", rating),
        lastPlayed = pick("lastPlayed", lastPlayed),
        lastModified = pick("lastModified", lastModified),
        hiddenAt = pick("hiddenAt", hiddenAt),
        hiddenModifiedAt = pick("hiddenModifiedAt", hiddenModifiedAt),
        overrideTitle = pick("overrideTitle", overrideTitle),
        overrideArtist = pick("overrideArtist", overrideArtist),
        overrideAlbumArtist = pick("overrideAlbumArtist", overrideAlbumArtist),
        overrideAlbum = pick("overrideAlbum", overrideAlbum),
        overrideModifiedAt = pick("overrideModifiedAt", overrideModifiedAt),
    )
}
