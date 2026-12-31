package com.jpishimwe.syncplayer.data.sync

data class HistoryPlay(
    val fingerprint: String,
    val playedAt: Long,
    val counted: Boolean = false,
) {
    val documentId: String get() = "$fingerprint-$playedAt"
}

data class HistoryPageCursor(
    val updatedAt: Long,
    val documentId: String,
)

/** Timestamp values are Firestore epoch microseconds. */
data class HistoryCloudDocument(
    val id: String,
    val updatedAt: Long? = null,
    val play: HistoryPlay? = null,
    val exists: Boolean = true,
    val pending: Boolean = false,
)

interface HistoryCloud {
    suspend fun heartbeat(
        account: String,
        deviceId: String,
    ): Long

    suspend fun initialPlays(
        account: String,
        after: String?,
    ): List<HistoryCloudDocument>

    suspend fun plays(
        account: String,
        from: Long,
        through: Long,
        after: HistoryPageCursor?,
    ): List<HistoryCloudDocument>

    suspend fun legacy(
        account: String,
        after: String?,
    ): List<HistoryCloudDocument>

    suspend fun reread(
        account: String,
        id: String,
        legacy: Boolean,
    ): HistoryCloudDocument

    /** Returns the plays confirmed to exist with the expected identity. */
    suspend fun createPlays(
        account: String,
        plays: List<HistoryPlay>,
    ): Set<HistoryPlay>

    companion object {
        const val PAGE_SIZE = 500
    }
}
