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
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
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
        private val songDao: SongDao,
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
            return songDao.hasPendingSongChanges(lastSync) ||
                playlistDao.hasPendingPlaylistChanges(lastSync) ||
                listeningHistoryDao.hasPendingHistoryChanges(lastSync) ||
                artistAliasDao.getModifiedSince(lastSync).isNotEmpty() ||
                songOverrideDao.getModifiedSince(lastSync).isNotEmpty()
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
            val allSongs = songDao.getAllSongsList()
            logD("push(): ${allSongs.size} songs total, lastSync=$lastSync")

            // Build fingerprint lookup (songId → fingerprint) for history push
            val fingerprintMap: Map<Long, String> =
                allSongs.associate { song ->
                    song.id to
                        SongFingerprint.compute(song.title, song.artist, song.album, song.duration)
                }

            // Push song metadata (and overrides) modified since last sync
            val overridesToSync =
                songOverrideDao
                    .getModifiedSince(
                        lastSync,
                    ).associateBy { it.songId }
            val songsToSync =
                allSongs.filter {
                    isPending(it.lastModified, lastSync) ||
                        overridesToSync.containsKey(it.id)
                }
            logD("push(): ${songsToSync.size} songs to push")
            for (song in songsToSync) {
                val fingerprint = fingerprintMap[song.id] ?: continue
                val override = overridesToSync[song.id] ?: songOverrideDao.get(song.id).first()
                syncRepository.pushSongMetadata(userId, fingerprint, song, override)
            }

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
                val songs = playlistDao.getSongsForPlaylistList(playlist.id)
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
            val allSongs = songDao.getAllSongsList()
            val fingerprintToSong: Map<String, Song> =
                allSongs.associateBy { song ->
                    SongFingerprint.compute(song.title, song.artist, song.album, song.duration)
                }

            // Pull song metadata and apply conflict resolution for metadata, hide flag, and tag overrides
            val remoteSongs = syncRepository.pullAllSongMetadata(userId)
            for ((fingerprint, remote) in remoteSongs) {
                val local = fingerprintToSong[fingerprint] ?: continue // not on this device

                // 1. Resolve playCount / rating / lastPlayed
                val metadataDelta = ConflictResolver.resolveSongMetadata(local, remote)
                if (metadataDelta != null) {
                    songDao.applySyncDelta(
                        local.id,
                        metadataDelta.playCount,
                        metadataDelta.rating,
                        metadataDelta.lastPlayed,
                        metadataDelta.lastModified,
                    )
                }

                // 2. Resolve hide flag and tag overrides
                val localOverride = songOverrideDao.get(local.id).first()
                val overrideDelta = ConflictResolver.resolveOverride(local, localOverride, remote)
                if (overrideDelta != null) {
                    songDao.setHiddenAt(local.id, overrideDelta.hiddenAt)

                    val hasAnyOverride =
                        overrideDelta.overrideTitle != null ||
                            overrideDelta.overrideArtist != null ||
                            overrideDelta.overrideAlbumArtist != null ||
                            overrideDelta.overrideAlbum != null

                    if (hasAnyOverride) {
                        songOverrideDao.upsert(
                            SongOverrideEntity(
                                songId = local.id,
                                title = overrideDelta.overrideTitle,
                                artist = overrideDelta.overrideArtist,
                                albumArtist = overrideDelta.overrideAlbumArtist,
                                album = overrideDelta.overrideAlbum,
                                lastModified = overrideDelta.lastModified,
                                deletedAt = 0L,
                            ),
                        )
                    } else if (localOverride != null) {
                        songOverrideDao.tombstone(local.id, overrideDelta.lastModified)
                    }
                }
            }

            // Pull artist aliases
            val remoteAliases = syncRepository.pullAllAliases(userId)
            for ((_, remoteAlias) in remoteAliases) {
                val localAlias = artistAliasDao.getByVariant(remoteAlias.variant)
                if (ConflictResolver.remoteWins(
                        localAlias?.lastModified ?: 0L,
                        remoteAlias.lastModified,
                    )
                ) {
                    artistAliasDao.upsert(
                        ArtistAliasEntity(
                            variant = remoteAlias.variant,
                            canonical = remoteAlias.canonical,
                            lastModified = remoteAlias.lastModified,
                            deletedAt = remoteAlias.deletedAt,
                        ),
                    )
                }
            }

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

        companion object {
            private val KEY_LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
        }
    }
