package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.di.ApplicationScope
import com.jpishimwe.syncplayer.model.Song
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
        private val hygieneSync: HygieneSync,
        private val pullApplier: SyncPullApplier,
        private val transactions: TransactionRunner,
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

        /**
         * True if push() has anything to consider for the current [lastSyncTime], across all tables.
         * It may still send nothing, when the pull shows that the cloud already holds those rows.
         */
        suspend fun hasPendingChanges(): Boolean {
            val lastSync = lastSyncTime.value
            return songSyncDao.hasPendingSongChanges(lastSync) ||
                playlistDao.hasPendingPlaylistChanges(lastSync) ||
                listeningHistoryDao.hasPendingHistoryChanges(lastSync) ||
                hygieneSync.hasPendingChanges(lastSync)
        }

        /**
         * Full bi-directional sync: pull remote changes, then push local ones.
         *
         * Pull comes first so the push writes values this device has already merged with the
         * server's (`max` play count, latest rating). Pushing first let a fresh or stale device
         * overwrite the server's play counts and ratings with its own before ever reading them.
         *
         * [lastSyncTime] becomes the time this sync *started*, less [WRITE_OVERLAP_MS] (#233): a
         * change made while it runs is missing from this push, so it must count as newer for the
         * next one. Some rows go out twice as a result, which only repeats the same write.
         */
        suspend fun sync(): SyncOutcome {
            val userId = authRepository.currentUserId
            if (userId == null) {
                logD("sync() aborted — userId is null (not signed in)")
                return SyncOutcome.NOT_SIGNED_IN
            }
            val startedAt = System.currentTimeMillis()
            _syncStatus.value = SyncStatus.Syncing

            return try {
                // Read here, not from lastSyncTime: just after a cold start that still holds its
                // default, which would repeat the full comparison.
                val stored = dataStore.data.first()
                val fullCompareDone = stored[KEY_FULL_COMPARE_DONE] ?: false
                val storedTime = stored[KEY_LAST_SYNC_TIME] ?: 0L
                val lastSync = if (fullCompareDone) storedTime else 0L
                // Files with the same tags take no part in the full comparison or the overlap.
                val sharedLastSync =
                    if (fullCompareDone) storedTime + WRITE_OVERLAP_MS else storedTime
                logD("sync() starting for userId=$userId, lastSyncTime=$lastSync")
                // Snapshot before the pull: pulled events land locally with a playedAt past
                // lastSync, and pushing them straight back would be a pointless write (SY-2).
                val localHistory = listeningHistoryDao.getHistorySince(lastSync)
                val remote = pull(userId, lastSync)
                push(userId, lastSync, sharedLastSync, localHistory, remote)
                dataStore.edit {
                    it[KEY_LAST_SYNC_TIME] = startedAt - WRITE_OVERLAP_MS
                    it[KEY_FULL_COMPARE_DONE] = true
                }
                val now = System.currentTimeMillis()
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

        /**
         * False when the cloud already holds this version of [playlist]. Sending it back would be
         * worse than pointless: a pull drops the songs this device does not have, so the shorter
         * list would replace the full one, and delete those songs on the other devices (#233).
         */
        private fun isNewerThanCloud(
            playlist: PlaylistEntity,
            remote: FirestorePlaylist?,
        ): Boolean = remote == null || playlist.lastModified > remote.lastModified

        // ── Push ─────────────────────────────────────────────────────────────────
        private suspend fun push(
            userId: String,
            lastSync: Long,
            sharedLastSync: Long,
            newHistory: List<ListeningHistoryEntity>,
            remote: RemoteSnapshot,
        ) {
            // Raw rows, never songs_resolved: the fingerprint is the document key (#148).
            val allSongs = songSyncDao.getLiveRows()
            logD("push(): ${allSongs.size} songs total, lastSync=$lastSync")
            val fingerprintMap: Map<Long, String> = allSongs.associate { it.id to it.fingerprint() }

            hygieneSync.pushSongDocuments(
                userId,
                allSongs,
                fingerprintMap,
                lastSync,
                sharedLastSync,
                remote.songs,
            )

            hygieneSync.pushAliases(userId, lastSync, remote.aliases.values)

            // Push playlists modified since last sync
            val allPlaylists = playlistDao.getAllPlaylistsList()
            val playlistsToSync =
                allPlaylists.filter {
                    isPending(it.lastModified, lastSync) &&
                        isNewerThanCloud(it, remote.playlists[it.remoteId])
                }
            logD("push(): ${playlistsToSync.size} playlists to push")
            for (playlist in playlistsToSync) {
                val songs = songSyncDao.getPlaylistSongRows(playlist.id) // hidden members too (N1)
                val remoteId = syncRepository.pushPlaylist(userId, playlist, songs)
                if (playlist.remoteId == null) {
                    // Store the Firestore-assigned remoteId locally so future pushes update, not create
                    playlistDao.setRemoteId(playlist.id, remoteId)
                }
            }
            // Push listening history events since last sync
            logD("push(): ${newHistory.size} history events to push")
            if (newHistory.isNotEmpty()) {
                syncRepository.pushHistoryEvents(userId, newHistory, fingerprintMap)
            }
        }

        // ── Pull ─────────────────────────────────────────────────────────────────

        /**
         * Two phases, so a pull is all-or-nothing (SY-3). First every network read, with no local
         * write: a dropped connection or a malformed document here changes nothing. Then every
         * local write, in one transaction: a crash or cancellation inside rolls the whole pull
         * back, and observers see one invalidation instead of one per row.
         */
        private suspend fun pull(
            userId: String,
            lastSync: Long,
        ): RemoteSnapshot {
            logD("pull(): starting for userId=$userId")
            val snapshot =
                RemoteSnapshot(
                    songs = syncRepository.pullAllSongMetadata(userId),
                    aliases = syncRepository.pullAllAliases(userId),
                    playlists = syncRepository.pullAllPlaylists(userId),
                    history = syncRepository.pullHistoryEvents(userId, lastSync),
                )
            transactions.run { pullApplier.apply(snapshot) }
            return snapshot
        }

        /** Sync identity: over this row's own tags, which must be the raw ones (#148). */
        private fun Song.fingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)

        companion object {
            private val KEY_LAST_SYNC_TIME = longPreferencesKey("last_sync_time")

            /**
             * Set once this device has compared everything with the cloud. Before #233, a change
             * made while a sync ran was skipped for good, so the first sync after that fix looks
             * at every row instead of only those newer than the stored time.
             */
            private val KEY_FULL_COMPARE_DONE = booleanPreferencesKey("full_compare_done")

            /**
             * Some writers read the clock before they commit, such as a re-link in
             * `LibraryReconciler`, so a row that a sync missed can be a little older than its start.
             */
            private const val WRITE_OVERLAP_MS = 10_000L
        }
    }
