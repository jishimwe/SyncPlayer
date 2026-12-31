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
        suspend fun edit(
            variant: String,
            canonical: String?,
        ) {
            if (variant == canonical) return
            val recordingAccount = auth.currentUserId
            transactions.run {
                val store = db.aliasStateDao()
                val scope = recordingAccount.orEmpty()
                val device =
                    db
                        .historySyncDao()
                        .device()
                        ?.deviceId
                        .orEmpty()
                val current = aliasWinners(store.visible(recordingAccount), device)[variant]
                val target = canonical ?: current?.canonical ?: return@run
                val local = store.authored(scope, ALIAS_LOCAL_WRITER, variant)
                store.put(
                    AliasStateRow(
                        account = scope,
                        writer = ALIAS_LOCAL_WRITER,
                        variant = variant,
                        canonical = target,
                        modifiedAt =
                            maxOf(
                                System.currentTimeMillis(),
                                (current?.modifiedAt ?: 0) + 1,
                            ),
                        deleted = canonical == null,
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
                db.syncChangeDao().record(SyncChange.ARTIST_ALIAS, variant)
                projection.refresh(auth.currentUserId)
            }
        }
    }
