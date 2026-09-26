package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.di.ApplicationScope
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SyncStatus {
    data object Idle : SyncStatus

    data object Syncing : SyncStatus

    data class Success(
        val syncedAt: Long,
    ) : SyncStatus

    data class Error(
        val message: String,
    ) : SyncStatus
}

/** Outcome of a sync attempt, reported instead of swallowed (#94). */
enum class SyncOutcome {
    SUCCESS,
    NOT_SIGNED_IN,
    SKIPPED_TOO_SOON,
    FAILED,
}

@Singleton
class SyncOrchestrator
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
        @param:ApplicationScope private val appScope: CoroutineScope,
        private val authRepository: AuthRepository,
        private val syncRepository: SyncRepository,
        private val songSyncDao: SongSyncDao,
        private val playlistDao: PlaylistDao,
        private val listeningHistoryDao: ListeningHistoryDao,
        private val artistAliasDao: ArtistAliasDao,
        private val songOverrideDao: SongOverrideDao,
    ) {
        private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)

        /**
         * Reflects the outcome of the last completed sync. Seeded (asynchronously, see [init])
         * from [lastSyncTime] below, so `Success` here means "the last sync succeeded at T" rather
         * than "a sync just finished" — a consumer that treats `Success` as a one-shot event (e.g.
         * a toast on completion) would fire spuriously at startup. No current consumer does.
         */
        val syncStatus = _syncStatus.asStateFlow()

        /**
         * Starts synchronously (`SharingStarted.Eagerly` with an immediate initial value) so
         * [com.jpishimwe.syncplayer.ui.navigation.LibraryStatusViewModel]'s `combine` is not gated
         * on the first DataStore read landing — without this a fresh subscriber would see a
         * "Never synced" flash that does not happen today.
         */
        val lastSyncTime: StateFlow<Long> =
            dataStore.data
                .map { it[KEY_LAST_SYNC_TIME] ?: 0L }
                .stateIn(appScope, SharingStarted.Eagerly, 0L)

        init {
            // Seeding synchronously off `lastSyncTime.value` (still 0L before the first real
            // DataStore emission lands) would race the first real sync triggered from
            // MainActivity.onResume: sync() sets Syncing -> Success(now), and this seed landing
            // after that would overwrite it with the stale 0L/old value. Guard against clobbering
            // anything but a still-Idle status.
            appScope.launch {
                val saved = dataStore.data.first()[KEY_LAST_SYNC_TIME] ?: 0L
                if (saved > 0L) {
                    _syncStatus.update {
                        if (it is SyncStatus.Idle) {
                            SyncStatus.Success(
                                saved,
                            )
                        } else {
                            it
                        }
                    }
                }
            }
        }

        /** Runs a full sync only if [minIntervalMs] has elapsed since the last one. */
        suspend fun syncIfDue(minIntervalMs: Long): SyncOutcome {
            if (authRepository.currentUserId == null) {
                logD("syncIfDue() aborted — not signed in")
                return SyncOutcome.NOT_SIGNED_IN
            }
            val elapsed = System.currentTimeMillis() - lastSyncTime.value
            if (elapsed < minIntervalMs) {
                logD(
                    "syncIfDue() skipped — last sync ${elapsed}ms ago, min interval ${minIntervalMs}ms",
                )
                return SyncOutcome.SKIPPED_TOO_SOON
            }
            return sync()
        }

        /**
         * Sets [syncStatus] to [SyncStatus.Syncing] immediately, ahead of the work that will
         * actually run it. A sync routed through a network-constrained WorkManager job (#94) can
         * sit pending for a while — offline, say — during which [syncStatus] would otherwise never
         * change and a user-triggered "Sync now" tap would visibly do nothing.
         */
        fun markSyncingOptimistically() {
            _syncStatus.value = SyncStatus.Syncing
        }

        /** True if push() would upload anything for the current [lastSyncTime], across all tables. */
        suspend fun hasPendingChanges(): Boolean {
            val lastSync = lastSyncTime.value
            return songSyncDao.hasPendingSongChanges(lastSync) ||
                playlistDao.hasPendingPlaylistChanges(lastSync) ||
                listeningHistoryDao.hasPendingHistoryChanges(lastSync) ||
                artistAliasDao.hasModifiedSince(lastSync) ||
                songOverrideDao.hasModifiedSince(lastSync)
        }

        /** Full bi-directional sync: push local changes, then pull remote changes. */
        suspend fun sync(): SyncOutcome {
            val userId = authRepository.currentUserId
            if (userId == null) {
                logD("sync() aborted — userId is null (not signed in)")
                return SyncOutcome.NOT_SIGNED_IN
            }
            val lastSync = lastSyncTime.value
            logD("sync() starting for userId=$userId, lastSyncTime=$lastSync")
            _syncStatus.value = SyncStatus.Syncing

            return try {
                push(userId, lastSync)
                pull(userId, lastSync)
                val now = System.currentTimeMillis()
                dataStore.edit { it[KEY_LAST_SYNC_TIME] = now }
                logD("sync() completed successfully at $now")
                _syncStatus.value = SyncStatus.Success(syncedAt = now)
                SyncOutcome.SUCCESS
            } catch (e: Exception) {
                logE("sync() failed", e)
                _syncStatus.value = SyncStatus.Error(e.message ?: "Sync failed")
                SyncOutcome.FAILED
            }
        }

        /** Whether a row modified at [lastModified] should be pushed relative to [lastSync]. */
        private fun isPending(
            lastModified: Long,
            lastSync: Long,
        ): Boolean = lastModified > lastSync || (lastSync == 0L && lastModified == 0L)

        // ── Push ─────────────────────────────────────────────────────────────────
        private suspend fun push(
            userId: String,
            lastSync: Long,
        ) {
            // Raw rows, never songs_resolved: the fingerprint is the document key (#148).
            val allSongs = songSyncDao.getLiveRows()
            logD("push(): ${allSongs.size} songs total, lastSync=$lastSync")
            val fingerprintMap: Map<Long, String> = allSongs.associate { it.id to it.fingerprint() }

            // Each song writes only its groups dirty since lastSync (#150, N2) -- see songSyncPayload.
            val dirtyOverrides =
                songOverrideDao
                    .getModifiedSince(
                        lastSync,
                    ).associateBy { it.songId }
            var pushedSongs = 0
            for (song in allSongs) {
                val fields = songSyncPayload(song, dirtyOverrides[song.id], lastSync)
                if (fields.isEmpty()) continue
                syncRepository.pushSongMetadata(userId, fingerprintMap.getValue(song.id), fields)
                pushedSongs++
            }
            logD("push(): $pushedSongs songs pushed")

            // Push artist aliases modified since last sync
            val aliasesToSync = artistAliasDao.getModifiedSince(lastSync)
            logD("push(): ${aliasesToSync.size} artist aliases to push")
            for (alias in aliasesToSync) {
                syncRepository.pushAlias(userId, alias)
            }

            // Push playlists modified since last sync
            val allPlaylists = playlistDao.getAllPlaylistsList()
            val playlistsToSync = allPlaylists.filter { isPending(it.lastModified, lastSync) }
            logD("push(): ${playlistsToSync.size} playlists to push")
            for (playlist in playlistsToSync) {
                val songs = songSyncDao.getPlaylistSongRows(playlist.id) // hidden members too (N1)
                val remoteId = syncRepository.pushPlaylist(userId, playlist, songs)
                if (playlist.remoteId == null) {
                    // Store the Firestore-assigned remoteId locally so future pushes update, not create
                    playlistDao.updatePlaylist(playlist.copy(remoteId = remoteId))
                }
            }
            // Push listening history events since last sync
            val newHistory = listeningHistoryDao.getHistorySince(lastSync)
            logD("push(): ${newHistory.size} history events to push")
            if (newHistory.isNotEmpty()) {
                syncRepository.pushHistoryEvents(userId, newHistory, fingerprintMap)
            }
        }

        // ── Pull ─────────────────────────────────────────────────────────────────
        private suspend fun pull(
            userId: String,
            lastSync: Long,
        ) {
            logD("pull(): starting for userId=$userId")
            // Raw rows, the same identity push uses -- a remote doc is matched on raw tags.
            val fingerprintToSong: Map<String, Song> =
                songSyncDao.getLiveRows().associateBy { it.fingerprint() }

            // Pull song metadata and apply conflict resolution. Overrides are read once, into a
            // map, not once per song on this ~1,300-song hot path (#153, S4).
            val localOverrides = songOverrideDao.getAllRows().associateBy { it.songId }
            val remoteSongs = syncRepository.pullAllSongMetadata(userId)
            for ((fingerprint, remote) in remoteSongs) {
                val local = fingerprintToSong[fingerprint] ?: continue // not on this device
                ConflictResolver.resolveSongMetadata(local, remote)?.let { delta ->
                    songSyncDao.applySyncDelta(
                        local.id,
                        delta.playCount,
                        delta.rating,
                        delta.lastPlayed,
                        delta.lastModified,
                    )
                }
                // The two hygiene groups resolve independently, each on its own clock (#150).
                ConflictResolver.resolveHidden(local, remote)?.let {
                    songSyncDao.applyHidden(local.id, it.hiddenAt, it.modifiedAt)
                }
                val localOverride = localOverrides[local.id]
                ConflictResolver.resolveOverride(localOverride, remote)?.let {
                    applyOverrideDelta(local.id, localOverride, it)
                }
            }

            // Pull artist aliases
            for ((_, remote) in syncRepository.pullAllAliases(userId)) {
                val local = artistAliasDao.getByVariant(remote.variant)
                if (ConflictResolver.remoteWins(local?.lastModified ?: 0L, remote.lastModified)) {
                    artistAliasDao.upsert(
                        ArtistAliasEntity(
                            variant = remote.variant,
                            canonical = remote.canonical,
                            lastModified = remote.lastModified,
                            deletedAt = remote.deletedAt,
                        ),
                    )
                }
            }
            // Two merges valid alone can form a chain or cycle once both devices' rows meet.
            // Normalising the whole set the same way everywhere converges instead of diverging;
            // rewritten rows carry a newer clock and go out with the next push (#151).
            val normalized = artistAliasDao.normalize()
            logD("pull(): alias graph normalised, ${normalized.size} rows rewritten")

            // Pull playlists
            val remotePlaylists = syncRepository.pullAllPlaylists(userId)
            val localPlaylists = playlistDao.getAllPlaylistsList()
            val remoteIdToLocal = localPlaylists.associateBy { it.remoteId }

            for ((remoteId, remote) in remotePlaylists) {
                val local = remoteIdToLocal[remoteId]
                if (local == null && !remote.isDeleted) {
                    // New playlist from remote — create locally
                    val newId =
                        playlistDao.insertPlaylist(
                            PlaylistEntity(
                                name = remote.name,
                                createdAt = remote.createdAt,
                                remoteId = remoteId,
                                lastModified = remote.lastModified,
                            ),
                        )

                    val crossRefs =
                        remote.songs.mapNotNull { s ->
                            fingerprintToSong[s.fingerprint]?.let {
                                PlaylistSongCrossRef(
                                    playlistId = newId,
                                    songId = it.id,
                                    position = s.position,
                                )
                            }
                        }

                    playlistDao.replacePlaylistSongs(crossRefs)
                } else if (local != null &&
                    ConflictResolver.remotePlaylistWins(local.lastModified, remote.lastModified)
                ) {
                    // Remote wins — overwrite local name and song list
                    val normalizedDeletedAt = remote.deletedAt ?: 0L
                    playlistDao.updatePlaylist(
                        local.copy(
                            name = remote.name,
                            lastModified = remote.lastModified,
                            deletedAt = normalizedDeletedAt,
                        ),
                    )

                    if (!remote.isDeleted) {
                        val crossRefs =
                            remote.songs.mapNotNull { s ->
                                fingerprintToSong[s.fingerprint]?.let {
                                    PlaylistSongCrossRef(
                                        playlistId = local.id,
                                        songId = it.id,
                                        position = s.position,
                                    )
                                }
                            }
                        playlistDao.clearPlaylistSongs(local.id)
                        playlistDao.replacePlaylistSongs(crossRefs)
                    }
                }
                // else: local wins — no change needed
            }

            // Pull and merge listening history events
            val remoteHistory = syncRepository.pullHistoryEvents(userId, lastSync)
            for (event in remoteHistory) {
                val song = fingerprintToSong[event.fingerprint] ?: continue
                listeningHistoryDao.insertListeningHistory(
                    ListeningHistoryEntity(songId = song.id, playedAt = event.playedAt),
                )
            }
        }

        private suspend fun applyOverrideDelta(
            songId: Long,
            localOverride: SongOverrideEntity?,
            delta: OverrideDelta,
        ) {
            // Written at the remote clock, so this device neither re-pushes it nor loses to it again.
            if (!delta.isClear) {
                songOverrideDao.upsert(
                    SongOverrideEntity(
                        songId = songId,
                        title = delta.title,
                        artist = delta.artist,
                        albumArtist = delta.albumArtist,
                        album = delta.album,
                        lastModified = delta.modifiedAt,
                    ),
                )
            } else if (localOverride != null) {
                songOverrideDao.tombstone(songId, delta.modifiedAt)
            }
        }

        /** Sync identity: over this row's own tags, which must be the raw ones (#148). */
        private fun Song.fingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)

        companion object {
            private val KEY_LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
        }
    }
