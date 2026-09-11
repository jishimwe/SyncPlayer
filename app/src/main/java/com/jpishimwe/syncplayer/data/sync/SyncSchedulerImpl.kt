package com.jpishimwe.syncplayer.data.sync

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.jpishimwe.syncplayer.util.logD
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncSchedulerImpl
    @Inject
    constructor(
        private val workManager: WorkManager,
        private val syncOrchestrator: SyncOrchestrator,
    ) : SyncScheduler {
        private val networkConstraints =
            Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        override fun ensurePeriodicSyncScheduled() {
            val spec =
                SyncWorkSpec(includeScan = true, requirePendingChanges = false, minIntervalMs = 0L)
            val request =
                PeriodicWorkRequestBuilder<SyncWorker>(PERIODIC_INTERVAL_MS, TimeUnit.MILLISECONDS)
                    .setConstraints(networkConstraints)
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        BACKOFF_DELAY_S,
                        TimeUnit.SECONDS,
                    ).setInputData(spec.toInputData())
                    .build()
            // KEEP rather than UPDATE: UPDATE is a DB write plus a JobScheduler.schedule on every
            // resume, and doesn't reset the 12h period anyway — not worth paying for on every call.
            workManager.enqueueUniquePeriodicWork(
                WORK_NAME_PERIODIC,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        override suspend fun syncNow(force: Boolean) {
            // Throttle lives here, not just in the worker's spec: skipping the enqueue outright
            // avoids a scheduled job / process wake for a resume that is going to no-op anyway —
            // screen on/off/on must not cost three jobs against the same 30-minute window.
            if (!force) {
                val elapsed = System.currentTimeMillis() - syncOrchestrator.lastSyncTime.value
                if (elapsed < RESUME_MIN_INTERVAL_MS) {
                    logD("syncNow(force=false) skipped — last sync ${elapsed}ms ago")
                    return
                }
            }
            // A network-constrained job can sit pending for a while (offline, say) before it
            // actually runs — without this, a "Sync now" tap would visibly do nothing until then.
            //
            // Only for an explicit tap. On the resume path this would paint "Syncing" into the
            // library chrome on every app open and leave it there for as long as the job stays
            // pending, since nothing clears it until the worker actually runs. A background
            // resume is silent work the user did not ask for feedback on.
            if (force) syncOrchestrator.markSyncingOptimistically()
            val spec =
                SyncWorkSpec(
                    includeScan = false,
                    requirePendingChanges = false,
                    minIntervalMs = if (force) 0L else RESUME_MIN_INTERVAL_MS,
                )
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(networkConstraints)
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        BACKOFF_DELAY_S,
                        TimeUnit.SECONDS,
                    ).setInputData(spec.toInputData())
                    .build()
            // A distinct unique name from sync_after_playback — otherwise a forced tap can be
            // silently swallowed by a pending post-playback job carrying minInterval = 30 min.
            workManager.enqueueUniqueWork(
                WORK_NAME_NOW,
                if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }

        override fun syncAfterPlayback() {
            val spec =
                SyncWorkSpec(includeScan = false, requirePendingChanges = true, minIntervalMs = 0L)
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(networkConstraints)
                    .setBackoffCriteria(
                        BackoffPolicy.EXPONENTIAL,
                        BACKOFF_DELAY_S,
                        TimeUnit.SECONDS,
                    )
                    // minSdk 34 >= 31, so getForegroundInfo() is never called for an expedited
                    // request here — no notification is needed. A network constraint is
                    // compatible with expedited work (only content-URI triggers, requiresCharging,
                    // requiresBatteryNotLow, requiresDeviceIdle and a nonzero initial delay are not).
                    .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                    .setInputData(spec.toInputData())
                    .build()
            workManager.enqueueUniqueWork(
                WORK_NAME_AFTER_PLAYBACK,
                ExistingWorkPolicy.KEEP,
                request,
            )
        }

        companion object {
            private const val WORK_NAME_PERIODIC = "sync_periodic"
            private const val WORK_NAME_NOW = "sync_now"
            private const val WORK_NAME_AFTER_PLAYBACK = "sync_after_playback"
            private const val PERIODIC_INTERVAL_MS = 12 * 60 * 60 * 1000L
            private const val RESUME_MIN_INTERVAL_MS = 30 * 60 * 1000L
            private const val BACKOFF_DELAY_S = 30L
        }
    }
