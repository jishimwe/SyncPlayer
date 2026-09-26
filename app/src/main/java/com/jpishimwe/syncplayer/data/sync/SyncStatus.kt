package com.jpishimwe.syncplayer.data.sync

sealed interface SyncStatus {
    data object Idle : SyncStatus

    data object Syncing : SyncStatus

    data class Success(
        val syncedAt: Long,
    ) : SyncStatus

    data class Error(
        val message: String,
    ) : SyncStatus
}

/** Outcome of a sync attempt, reported instead of swallowed (#94). */
enum class SyncOutcome {
    SUCCESS,
    NOT_SIGNED_IN,
    SKIPPED_TOO_SOON,
    FAILED,
}
