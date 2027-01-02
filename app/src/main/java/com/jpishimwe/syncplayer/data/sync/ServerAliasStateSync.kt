package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.data.local.AliasSyncAck
import com.jpishimwe.syncplayer.data.local.AliasSyncProgress
import com.jpishimwe.syncplayer.data.local.AliasSyncRetry
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import javax.inject.Inject

class ServerAliasStateSync
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val cloud: FirestoreAliasStateCloud,
        private val legacy: SyncRepository,
        private val projection: AliasStateProjection,
        private val transactions: TransactionRunner,
        private val auth: AuthRepository,
    ) {
        private val store get() = db.aliasStateDao()
        private val unreadable = UnreadableDocuments("aliases")

        suspend fun reset(account: String) = store.saveProgress(AliasSyncProgress(account))

        suspend fun hasPending(
            account: String,
            device: String,
        ): Boolean {
            val progress = store.progress(account)
            return progress?.joined != true ||
                !progress.legacyJoined ||
                progress.upper != null ||
                store.authoredBy("", ALIAS_LOCAL_WRITER).isNotEmpty() ||
                store.pending(account, device).isNotEmpty() ||
                store.retries(account).isNotEmpty()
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
            requireAccount(account)
            val retries = store.retries(account)
            val position = pull(account, serverTime)
            if (!position.legacyJoined) {
                val old = legacy.pullAllAliases(account)
                transactions.run {
                    requireAccount(account)
                    joinLegacy(account, device, old.values)
                    store.saveProgress(position.copy(legacyJoined = true))
                    projection.refresh(account)
                }
            }
            for ((_, documentId) in retries) {
                requireAccount(account)
                val recovered = cloud.reread(account, documentId)
                transactions.run {
                    requireAccount(account)
                    save(account, recovered)
                    projection.refresh(account)
                }
            }
            transactions.run {
                requireAccount(account)
                adoptUnsigned(account)
                projection.refresh(account)
            }
            for (row in store.pending(account, device)) {
                requireAccount(account)
                val ack = store.ack(account, device, row.variant)
                val candidate = row.copy(writer = device)
                val confirmed = cloud.push(candidate, ack?.localRevision ?: 0)
                transactions.run {
                    requireAccount(account)
                    if (confirmed == null) {
                        unreadable.add(candidate.documentId())
                        store.remember(AliasSyncRetry(account, candidate.documentId()))
                    } else {
                        store.put(confirmed)
                        val local = store.authored(account, ALIAS_LOCAL_WRITER, row.variant)
                        if (local == row &&
                            row.editId.isNotEmpty() &&
                            row.editId == confirmed.editId
                        ) {
                            store.put(
                                row.copy(
                                    modifiedAt = confirmed.modifiedAt,
                                    previousEdits = confirmed.previousEdits,
                                ),
                            )
                        }
                        store.acknowledge(
                            AliasSyncAck(
                                account,
                                device,
                                row.variant,
                                row.revision,
                                confirmed.revision,
                            ),
                        )
                        store.forget(account, candidate.documentId())
                        projection.refresh(account)
                    }
                }
            }
        }

        private suspend fun pull(
            account: String,
            serverTime: Long,
        ): AliasSyncProgress {
            val saved = store.progress(account) ?: AliasSyncProgress(account)
            val upper = saved.upper ?: serverTime
            var window = saved.copy(upper = upper)
            store.saveProgress(window)
            while (window.upper != null) {
                requireAccount(account)
                val after = window.pageId?.let { HistoryPageCursor(window.pageTime ?: 0, it) }
                val documents =
                    cloud.page(
                        account,
                        window.lower,
                        upper,
                        after,
                        joining = !window.joined,
                    )
                val last = documents.lastOrNull()
                window =
                    if (last != null && documents.size == HistoryCloud.PAGE_SIZE) {
                        window.copy(pageTime = last.stamp, pageId = last.id)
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
                    store.saveProgress(window)
                    projection.refresh(account)
                }
            }
            return window
        }

        private suspend fun save(
            account: String,
            document: AliasStateDocument,
        ) {
            if (document.row != null) store.put(document.row)
            if (document.row != null || !document.exists) {
                store.forget(account, document.id)
            } else {
                unreadable.add(document.id)
                store.remember(AliasSyncRetry(account, document.id))
            }
        }

        private suspend fun joinLegacy(
            account: String,
            device: String,
            old: Collection<FirestoreArtistAlias>,
        ) {
            val known =
                aliasWinners(
                    store.visible(account).filter {
                        it.account == account &&
                            it.writer != ALIAS_LEGACY_WRITER
                    },
                    device,
                )
            for (alias in old) {
                if (alias.variant.isBlank() || alias.canonical.isBlank()) continue
                val row =
                    AliasStateRow(
                        account,
                        ALIAS_LEGACY_WRITER,
                        alias.variant,
                        alias.canonical,
                        (alias.lastModified / 1000).coerceAtLeast(1),
                        alias.deletedAt > 0,
                        legacyOrder = alias.lastModified.coerceAtLeast(0),
                    )
                store.put(row)
                val previous = known[alias.variant]
                val laterLegacyEdit = previous?.let { row.legacyOrder > it.legacyOrder } == true
                if (previous == null ||
                    previous.modifiedAt < row.modifiedAt ||
                    (previous.modifiedAt == row.modifiedAt && laterLegacyEdit)
                ) {
                    val local = store.authored(account, ALIAS_LOCAL_WRITER, row.variant)
                    if (local == null || local.revision == 0L) {
                        store.put(row.copy(writer = ALIAS_LOCAL_WRITER))
                    }
                }
            }
        }

        private suspend fun adoptUnsigned(account: String) {
            for (row in store.authoredBy("", ALIAS_LOCAL_WRITER)) {
                val current = store.authored(account, ALIAS_LOCAL_WRITER, row.variant)
                store.put(adoptUnsignedAlias(account, current, row))
                store.remove("", ALIAS_LOCAL_WRITER, row.variant)
            }
        }

        private fun requireAccount(account: String) {
            check(auth.currentUserId == account) { "Sync account changed" }
        }

        private companion object {
            const val OVERLAP_MICROS = 10 * 60 * 1_000_000L
        }
    }
