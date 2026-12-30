package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.di.ApplicationScope
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CancellationException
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
import kotlinx.coroutines.sync.Mutex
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
        private val pendingStore: SyncPendingStore,
        private val pullApplier: SyncPullApplier,
        private val transactions: TransactionRunner,
    ) {
        private val _syncStatus = MutableStateFlow<SyncStatus>(SyncStatus.Idle)
        private val syncLock = Mutex()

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

        /** True if there are local changes or legacy pending edits still need to be imported. */
        suspend fun hasPendingChanges(): Boolean = pendingStore.hasPending(lastSyncTime.value)

        /**
         * Full bi-directional sync: pull remote changes, then push local ones.
         *
         * Pull comes first so the push writes values this device has already merged with the
         * server's (`max` play count, latest rating). Pushing first let a fresh or stale device
         * overwrite the server's play counts and ratings with its own before ever reading them.
         */
        suspend fun sync(): SyncOutcome {
            if (!syncLock.tryLock()) return SyncOutcome.SKIPPED_TOO_SOON
            return try {
                syncOnce()
            } finally {
                syncLock.unlock()
            }
        }

        private suspend fun syncOnce(): SyncOutcome {
            val userId = authRepository.currentUserId
            if (userId == null) {
                logD("sync() aborted — userId is null (not signed in)")
                return SyncOutcome.NOT_SIGNED_IN
            }
            val lastSync = dataStore.data.first()[KEY_LAST_SYNC_TIME] ?: 0L
            logD("sync() starting for userId=$userId, lastSyncTime=$lastSync")
            _syncStatus.value = SyncStatus.Syncing

            return try {
                val remote = pull(userId, lastSync)
                pendingStore.push(userId, remote.playlists, lastSync)
                val now = System.currentTimeMillis()
                dataStore.edit { it[KEY_LAST_SYNC_TIME] = now }
                logD("sync() completed successfully at $now")
                _syncStatus.value = SyncStatus.Success(syncedAt = now)
                SyncOutcome.SUCCESS
            } catch (e: CancellationException) {
                _syncStatus.value =
                    if (lastSync == 0L) SyncStatus.Idle else SyncStatus.Success(lastSync)
                throw e
            } catch (e: Exception) {
                logE("sync() failed", e)
                _syncStatus.value = SyncStatus.Error(e.message ?: "Sync failed")
                SyncOutcome.FAILED
            }
        }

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
            transactions.run {
                pendingStore.bootstrap(lastSync, snapshot)
                pullApplier.apply(
                    snapshot,
                    onPlaylistReplaced = pendingStore::supersedePlaylist,
                    onAliasesNormalized = pendingStore::recordNormalizedAliases,
                )
            }
            return snapshot
        }

        companion object {
            private val KEY_LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
        }
    }
