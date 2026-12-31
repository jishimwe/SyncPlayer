package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.HistorySyncDao
import com.jpishimwe.syncplayer.data.local.HistorySyncDevice
import com.jpishimwe.syncplayer.data.local.HistorySyncPlay
import com.jpishimwe.syncplayer.data.local.HistorySyncProgress
import com.jpishimwe.syncplayer.data.local.HistorySyncRetry
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.util.logD
import java.util.UUID
import javax.inject.Inject

class ServerHistorySync
    @Inject
    constructor(
        private val cloud: HistoryCloud,
        private val stored: HistorySyncDao,
        private val history: ListeningHistoryDao,
        private val transactions: TransactionRunner,
        private val auth: AuthRepository,
        private val installation: HistoryInstallation,
        private val songStates: ServerSongStateSync? = null,
        private val songProjection: SongStateProjection? = null,
        private val playlistStates: ServerPlaylistSync? = null,
        private val aliasStates: ServerAliasStateSync? = null,
    ) : SyncProtocol {
        override suspend fun hasPending(
            account: String?,
            legacyLastSync: Long,
        ): Boolean {
            if (account == null) return false
            val device = stored.device()
            if (device?.projectedAccount != account || device.installation != installation.id()) {
                return true
            }
            val position = stored.progress(account)
            return position?.joined != true ||
                position.upper != null ||
                stored.hasPendingLocal(account) ||
                stored.hasPending(account) ||
                songStates?.hasPending(account, device.deviceId) == true ||
                playlistStates?.hasPending(account, device.deviceId) == true ||
                aliasStates?.hasPending(account, device.deviceId) == true
        }

        override suspend fun sync(
            account: String,
            legacyLastSync: Long,
        ) {
            requireAccount(account)
            val device = openAccount(account, legacyLastSync)
            val startedAt = cloud.heartbeat(account, device.deviceId)
            requireAccount(account)
            val position = checkNotNull(stored.progress(account))
            val upper = position.upper ?: startedAt
            val window = position.copy(upper = upper)
            stored.putProgress(window)
            val retries = stored.retries(account)
            logD("pull(): starting for userId=$account")
            val finished = pullWindow(account, window, upper)
            if (!finished.joined) joinLegacy(account, finished)
            retryDocuments(account, retries)
            requireAccount(account)
            transactions.run {
                stored.projectActiveHistory()
                songProjection?.apply(account)
            }
            push(account)
            songStates?.sync(account, device.deviceId, startedAt)
            aliasStates?.sync(account, device.deviceId, startedAt)
            playlistStates?.sync(account, device.deviceId, startedAt)
        }

        private suspend fun openAccount(
            account: String,
            legacyLastSync: Long,
        ): HistorySyncDevice =
            transactions.run {
                requireAccount(account)
                val current = stored.device()
                val deviceInstallation = installation.id()
                if (current?.account == account && current.installation == deviceInstallation) {
                    val active = current.copy(projectedAccount = account)
                    if (current != active) stored.putDevice(active)
                    return@run active
                }
                val device =
                    HistorySyncDevice(
                        installation = deviceInstallation,
                        deviceId =
                            current?.takeIf { it.installation == deviceInstallation }?.deviceId
                                ?: UUID.randomUUID().toString(),
                        account = account,
                        legacyLastSync = current?.legacyLastSync ?: legacyLastSync,
                        projectedAccount = account,
                    )
                if (current?.account != account) stored.hideOtherAccounts(account)
                stored.resetLocalHistory(account)
                stored.putDevice(device)
                stored.putProgress(HistorySyncProgress(account))
                songStates?.reset(account)
                playlistStates?.reset(account)
                aliasStates?.reset(account)
                device
            }

        private suspend fun pullWindow(
            account: String,
            starting: HistorySyncProgress,
            upper: Long,
        ): HistorySyncProgress {
            var progress = starting
            while (true) {
                requireAccount(account)
                val pageTime = progress.pageTime
                val pageId = progress.pageId
                val after =
                    if (pageTime != null && pageId != null) {
                        HistoryPageCursor(pageTime, pageId)
                    } else {
                        null
                    }
                // First join also sees broken documents without a server timestamp.
                val documents =
                    if (progress.modernJoined) {
                        cloud.plays(account, progress.lower, upper, after)
                    } else {
                        cloud.initialPlays(account, pageId)
                    }
                requireAccount(account)
                val last = documents.lastOrNull()
                val finished = documents.size < HistoryCloud.PAGE_SIZE
                val next =
                    if (finished) {
                        progress.copy(
                            lower = maxOf(progress.lower, upper - OVERLAP_MICROS),
                            upper = null,
                            pageTime = null,
                            pageId = null,
                            modernJoined = true,
                        )
                    } else {
                        checkNotNull(last)
                        val cursorTime =
                            if (progress.modernJoined) {
                                checkNotNull(
                                    last.updatedAt,
                                )
                            } else {
                                null
                            }
                        progress.copy(pageTime = cursorTime, pageId = last.id)
                    }
                transactions.run {
                    saveDocuments(account, documents, legacy = false)
                    stored.putProgress(next)
                }
                if (finished) return next
                progress = next
            }
        }

        private suspend fun joinLegacy(
            account: String,
            starting: HistorySyncProgress,
        ) {
            var progress = starting
            while (true) {
                requireAccount(account)
                val documents = cloud.legacy(account, progress.legacyId)
                requireAccount(account)
                val finished = documents.size < HistoryCloud.PAGE_SIZE
                val next =
                    progress.copy(
                        legacyId = if (finished) null else documents.last().id,
                        joined = finished,
                    )
                transactions.run {
                    saveDocuments(account, documents, legacy = true)
                    stored.putProgress(next)
                }
                if (finished) return
                progress = next
            }
        }

        private suspend fun retryDocuments(
            account: String,
            retries: List<HistorySyncRetry>,
        ) {
            for ((_, id, legacy) in retries) {
                requireAccount(account)
                val document = cloud.reread(account, id, legacy)
                requireAccount(account)
                transactions.run { saveDocuments(account, listOf(document), legacy) }
            }
        }

        private suspend fun saveDocuments(
            account: String,
            documents: List<HistoryCloudDocument>,
            legacy: Boolean,
        ) {
            val readable =
                documents.mapNotNull { document ->
                    val play =
                        document.play?.takeUnless { document.pending } ?: return@mapNotNull null
                    HistorySyncPlay(
                        account,
                        play.fingerprint,
                        play.playedAt,
                        sent = !legacy,
                        counted = play.counted,
                    )
                }
            if (legacy) stored.importLegacy(readable) else stored.confirm(readable)
            val unreadable = documents.filter { it.exists && (it.play == null || it.pending) }
            stored.remember(unreadable.map { HistorySyncRetry(account, it.id, legacy) })
            for (document in documents) {
                if ((!document.pending && document.play != null) || !document.exists) {
                    stored.forget(account, document.id, legacy)
                }
            }
        }

        private suspend fun push(account: String) {
            val (local, imported) =
                transactions.run {
                    stored.acknowledgeKnownLocal(account)
                    stored.pendingLocal(account) to stored.pending(account)
                }
            val localByPlay =
                local.groupBy {
                    HistoryPlay(
                        checkNotNull(it.fingerprint),
                        it.playedAt,
                        it.counted,
                    ).documentId
                }
            val candidates =
                (
                    local.map {
                        HistoryPlay(
                            checkNotNull(it.fingerprint),
                            it.playedAt,
                            it.counted,
                        )
                    } +
                        imported.map { HistoryPlay(it.fingerprint, it.playedAt) }
                ).sortedByDescending { it.counted }.distinctBy { it.documentId }
            logD("push(): ${candidates.size} history events to push")
            for (batch in candidates.chunked(WRITE_BATCH_SIZE)) {
                requireAccount(account)
                val confirmed = cloud.createPlays(account, batch)
                requireAccount(account)
                transactions.run {
                    stored.confirm(
                        confirmed.map {
                            HistorySyncPlay(
                                account,
                                it.fingerprint,
                                it.playedAt,
                                true,
                                counted = it.counted,
                            )
                        },
                    )
                    val confirmedIds = confirmed.mapTo(mutableSetOf()) { it.documentId }
                    val ids =
                        confirmedIds.flatMap {
                            localByPlay[it].orEmpty().map { row ->
                                row.id
                            }
                        }
                    ids.chunked(HistoryCloud.PAGE_SIZE).forEach { history.acknowledgeSync(it) }
                    stored.remember(
                        batch.filterNot { it.documentId in confirmedIds }.map {
                            HistorySyncRetry(account, it.documentId, legacy = false)
                        },
                    )
                    songProjection?.apply(account)
                }
            }
        }

        private fun requireAccount(account: String) {
            check(auth.currentUserId == account) { "Sync account changed" }
        }

        private companion object {
            const val OVERLAP_MICROS = 10 * 60 * 1_000_000L
            const val WRITE_BATCH_SIZE = 50
        }
    }
