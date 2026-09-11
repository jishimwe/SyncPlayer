package com.jpishimwe.syncplayer.data.sync

/** Routes every sync trigger through WorkManager (#94), replacing direct [SyncOrchestrator] calls. */
interface SyncScheduler {
    /** Registers the 12h periodic scan-and-sync request. Idempotent — safe to call on every resume. */
    fun ensurePeriodicSyncScheduled()

    /** Sync-only one-shot. `force = true` bypasses the resume throttle and replaces any pending job. */
    suspend fun syncNow(force: Boolean)

    /** Expedited sync-only one-shot, gated on pending changes, for after playback stops. */
    fun syncAfterPlayback()
}
