package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import javax.inject.Inject

class AliasRollbackFacts
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
    ) {
        suspend fun authored(
            account: String,
            remote: Map<String, FirestoreArtistAlias> = emptyMap(),
        ): List<ArtistAliasEntity> {
            val remoteClocks =
                remote.values.groupBy { it.variant }.mapValues { (_, rows) ->
                    rows.maxOf { it.lastModified }
                }
            return db
                .aliasStateDao()
                .authoredBy(account, ALIAS_LOCAL_WRITER)
                .filter { it.editId.isNotEmpty() }
                .filter { it.modifiedAt > (remoteClocks[it.variant] ?: 0) }
                .map { it.displayAlias() }
        }
    }
