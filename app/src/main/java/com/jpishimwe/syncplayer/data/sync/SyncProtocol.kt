package com.jpishimwe.syncplayer.data.sync

interface SyncProtocol {
    suspend fun hasPending(
        account: String?,
        legacyLastSync: Long,
    ): Boolean

    suspend fun sync(
        account: String,
        legacyLastSync: Long,
    )
}
