package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import java.util.UUID
import javax.inject.Inject

class AliasStateProjection
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
    ) {
        /** The caller holds the transaction that changed the raw alias facts or the active account. */
        suspend fun refresh(account: String?) {
            val stored = db.aliasStateDao()
            val display = db.artistAliasDao()
            val device =
                db
                    .historySyncDao()
                    .device()
                    ?.deviceId
                    .orEmpty()
            val desired = projectAliases(stored.visible(account), device)
            if (display.getAllRows().associateBy { it.variant } ==
                desired.associateBy { it.variant }
            ) {
                return
            }
            stored.clearDisplay()
            display.upsertAll(desired)
        }
    }

class AliasStateEdits
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val transactions: TransactionRunner,
        private val projection: AliasStateProjection,
        private val auth: AuthRepository,
    ) {
        /** Merges [variant] into [canonical]. */
        suspend fun edit(
            variant: String,
            canonical: String,
        ) {
            if (variant == canonical) return
            change { winners ->
                listOf(AliasEdit(variant, canonical, deleted = false, current = winners[variant]))
            }
        }

        /**
         * Undoes every live merge of [name], in any spelling. It goes by the facts, not by
         * `artist_alias`: of two opposite merges that table shows only the newer, and the older would
         * come back once the newer is undone (#154).
         */
        suspend fun undo(name: String) =
            change { winners ->
                liveMergesOf(name, winners.values).map {
                    AliasEdit(it.variant, it.canonical, deleted = true, current = it)
                }
            }

        private class AliasEdit(
            val variant: String,
            val canonical: String,
            val deleted: Boolean,
            val current: AliasStateRow?,
        )

        /** Writes the edits chosen from the winning facts, in one transaction. */
        private suspend fun change(choose: (Map<String, AliasStateRow>) -> List<AliasEdit>) {
            val recordingAccount = auth.currentUserId
            transactions.run {
                val device =
                    db
                        .historySyncDao()
                        .device()
                        ?.deviceId
                        .orEmpty()
                val winners = aliasWinners(db.aliasStateDao().visible(recordingAccount), device)
                val edits = choose(winners)
                if (edits.isEmpty()) return@run
                for (edit in edits) write(edit, scope = recordingAccount.orEmpty())
                projection.refresh(auth.currentUserId)
            }
        }

        private suspend fun write(
            edit: AliasEdit,
            scope: String,
        ) {
            val store = db.aliasStateDao()
            val local = store.authored(scope, ALIAS_LOCAL_WRITER, edit.variant)
            store.put(
                AliasStateRow(
                    account = scope,
                    writer = ALIAS_LOCAL_WRITER,
                    variant = edit.variant,
                    canonical = edit.canonical,
                    modifiedAt =
                        maxOf(
                            System.currentTimeMillis(),
                            (edit.current?.modifiedAt ?: 0) + 1,
                        ),
                    deleted = edit.deleted,
                    revision = (local?.revision ?: 0) + 1,
                    editId = UUID.randomUUID().toString(),
                    previousEdits =
                        local
                            ?.editIds()
                            ?.sorted()
                            ?.joinToString(",")
                            .orEmpty(),
                ),
            )
            db.syncChangeDao().record(SyncChange.ARTIST_ALIAS, edit.variant)
        }
    }
