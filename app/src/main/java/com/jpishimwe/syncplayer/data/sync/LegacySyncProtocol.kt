package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.util.logD

/** The Step 1 protocol, retained for the documented rollback release and compatibility tests. */
class LegacySyncProtocol(
    private val repository: SyncRepository,
    private val pendingStore: SyncPendingStore,
    private val pullApplier: SyncPullApplier,
    private val transactions: TransactionRunner,
) : SyncProtocol {
    override suspend fun hasPending(
        account: String?,
        legacyLastSync: Long,
    ): Boolean = pendingStore.hasPending(legacyLastSync)

    override suspend fun sync(
        account: String,
        legacyLastSync: Long,
    ) {
        logD("pull(): starting for userId=${account.takeLast(4)}")
        val snapshot =
            RemoteSnapshot(
                songs = repository.pullAllSongMetadata(account),
                aliases = repository.pullAllAliases(account),
                playlists = repository.pullAllPlaylists(account),
                history = repository.pullHistoryEvents(account, legacyLastSync),
            )
        transactions.run {
            pendingStore.bootstrap(legacyLastSync, snapshot, account)
            pullApplier.apply(
                snapshot,
                onPlaylistReplaced = pendingStore::supersedePlaylist,
                onAliasesNormalized = pendingStore::recordNormalizedAliases,
                account = account,
            )
        }
        pendingStore.push(account, snapshot.playlists, legacyLastSync, snapshot.aliases)
    }
}
