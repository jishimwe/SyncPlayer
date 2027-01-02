package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.data.local.PlaylistStateRetry
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncProgress
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject

class ServerPlaylistSync
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val cloud: FirestorePlaylistStateCloud,
        private val legacy: SyncRepository,
        private val joiner: PlaylistLegacyJoin,
        private val projection: PlaylistStateProjection,
        private val transactions: TransactionRunner,
        private val auth: AuthRepository,
        @ApplicationContext private val context: Context,
    ) {
        private val store get() = db.playlistStateDao()
        private val unreadable = UnreadableDocuments("playlists")

        suspend fun reset(account: String) = store.putProgress(PlaylistSyncProgress(account))

        suspend fun hasPending(
            account: String,
            device: String,
        ): Boolean {
            val progress = store.progress(account)
            return progress?.joined != true ||
                !progress.legacyJoined ||
                progress.upper != null ||
                store.retries(account).isNotEmpty() ||
                waiting(account, device).isNotEmpty() ||
                store.unassignedForUpload().isNotEmpty()
        }

        suspend fun sync(
            account: String,
            device: String,
            serverTime: Long,
        ) {
            try {
                pullAndPush(account, device, serverTime)
            } finally {
                unreadable.report()
            }
        }

        private suspend fun pullAndPush(
            account: String,
            device: String,
            serverTime: Long,
        ) {
            val progress = pull(account, serverTime)
            if (!progress.legacyJoined) {
                val old = legacy.pullAllPlaylists(account)
                transactions.run {
                    requireAccount(account)
                    joiner.join(account, old)
                    db.recoverLegacyPlaylistEdits(account, device, projection, old)
                    store.putProgress(progress.copy(legacyJoined = true))
                    projection.refresh(account)
                }
            }
            for ((_, documentId) in store.retries(account)) {
                val recovered = cloud.reread(account, documentId)
                transactions.run {
                    requireAccount(account)
                    save(account, recovered)
                    recovered.row?.let { projection.refreshPlaylist(account, it.playlistId) }
                }
            }
            adoptUnassigned(account)
            transactions.run {
                requireAccount(account)
                if (progress.legacyJoined) joiner.reconcileDisplayCopies(account)
                projection.refresh(account)
            }
            val oversized = mutableListOf<String>()
            for (row in waiting(account, device)) {
                requireAccount(account)
                when (val result = cloud.push(row.copy(writer = device))) {
                    is PlaylistStateWrite.Accepted ->
                        transactions.run {
                            requireAccount(account)
                            store.put(result.row)
                            val displayId = store.identity(account, row.playlistId)?.displayId
                            if (displayId != null) {
                                store.clearMigratedNotes(displayId, row.revision)
                                db.syncChangeDao().acknowledge(
                                    SyncChange.PLAYLIST,
                                    displayId.toString(),
                                    row.revision,
                                )
                            }
                            projection.refreshPlaylist(account, row.playlistId)
                        }
                    PlaylistStateWrite.Unreadable -> {
                        unreadable.add("${row.playlistId}_$device")
                        store.remember(PlaylistStateRetry(account, "${row.playlistId}_$device"))
                    }
                    PlaylistStateWrite.TooLarge -> {
                        val playlist =
                            mergePlaylist(store.forPlaylist(account, row.playlistId).decoded())
                        oversized += playlist.name ?: row.playlistId
                    }
                }
            }
            if (oversized.isNotEmpty()) {
                val names = oversized.joinToString(", ")
                throw PlaylistsTooLargeException(
                    context.getString(R.string.sync_playlists_too_large, names),
                    oversized.size,
                )
            }
        }

        private suspend fun pull(
            account: String,
            serverTime: Long,
        ): PlaylistSyncProgress {
            val progress = store.progress(account) ?: PlaylistSyncProgress(account)
            val upper = progress.upper ?: serverTime
            var window = progress.copy(upper = upper)
            store.putProgress(window)
            while (window.upper != null) {
                requireAccount(account)
                val cursor = window.pageId?.let { HistoryPageCursor(window.pageTime ?: 0, it) }
                val documents =
                    cloud.page(
                        account,
                        window.lower,
                        upper,
                        cursor,
                        joining = !window.joined,
                    )
                val last = documents.lastOrNull()
                window =
                    if (last != null && documents.size == HistoryCloud.PAGE_SIZE) {
                        window.copy(pageTime = last.updatedAt, pageId = last.id)
                    } else {
                        window.copy(
                            lower = maxOf(0, upper - OVERLAP_MICROS),
                            upper = null,
                            pageTime = null,
                            pageId = null,
                            joined = true,
                        )
                    }
                transactions.run {
                    requireAccount(account)
                    documents.forEach { save(account, it) }
                    store.putProgress(window)
                    if (window.legacyJoined) {
                        documents
                            .mapNotNull { it.row?.playlistId }
                            .distinct()
                            .forEach { projection.refreshPlaylist(account, it) }
                    }
                }
            }
            return window
        }

        private suspend fun save(
            account: String,
            document: PlaylistStateDocument,
        ) {
            if (document.row != null) {
                store.put(document.row)
                store.forget(account, document.id)
            } else if (document.exists) {
                unreadable.add(document.id)
                store.remember(PlaylistStateRetry(account, document.id))
            } else {
                store.forget(account, document.id)
            }
        }

        private suspend fun adoptUnassigned(account: String) =
            transactions.run {
                requireAccount(account)
                for (row in store.unassignedForUpload()) {
                    val identity = store.identity("", row.playlistId) ?: continue
                    store.put(row.copy(account = account))
                    store.removeState("", row.playlistId, PLAYLIST_LOCAL_WRITER)
                    store.removeIdentity("", row.playlistId)
                    store.clearEntries("", row.playlistId)
                    store.putIdentity(identity.copy(account = account))
                    projection.refreshPlaylist(account, row.playlistId)
                }
            }

        private suspend fun waiting(
            account: String,
            device: String,
        ): List<PlaylistStateRow> =
            store.authoredBy(account, PLAYLIST_LOCAL_WRITER).filter { row ->
                val confirmed = store.authored(account, row.playlistId, device)
                val identity = store.identity(account, row.playlistId)
                if (identity?.localOnly == true) return@filter false
                val displayId = identity?.displayId
                val sent =
                    displayId?.let {
                        db
                            .syncChangeDao()
                            .get(
                                SyncChange.PLAYLIST,
                                it.toString(),
                            )?.sent
                    }
                        ?: 0
                val acknowledged = confirmed?.let { listOf(it).decoded() }.orEmpty()
                val combined = canonicalPlaylistOperations(acknowledged + listOf(row).decoded())
                confirmed == null ||
                    confirmed.revision < row.revision ||
                    sent < row.revision ||
                    combined.toSet() != acknowledged.toSet()
            }

        private fun requireAccount(account: String) {
            check(auth.currentUserId == account) { "Sync account changed" }
        }

        private companion object {
            const val OVERLAP_MICROS = 10 * 60 * 1_000_000L
        }
    }
