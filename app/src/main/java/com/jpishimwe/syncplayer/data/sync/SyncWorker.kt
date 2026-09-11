package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

/** [ListenableWorker.Result] has no usable `equals`, so retry/backoff logic is app-owned. */
internal sealed interface SyncWorkResult {
    data object Success : SyncWorkResult

    data object Retry : SyncWorkResult

    data object Failure : SyncWorkResult
}

/**
 * ~10-line WorkManager adapter over [SyncWorkRunner], which holds all the actual logic so it can
 * be JVM-tested (#94). The two `@Assisted` parameters must come first, in this order — the single
 * most common `@HiltWorker` constructor-shape mistake.
 */
@HiltWorker
class SyncWorker
    @AssistedInject
    constructor(
        @Assisted appContext: Context,
        @Assisted workerParams: WorkerParameters,
        private val runner: SyncWorkRunner,
    ) : CoroutineWorker(appContext, workerParams) {
        override suspend fun doWork(): Result =
            when (workResultFor(runner.run(specFrom(inputData)), runAttemptCount)) {
                SyncWorkResult.Success -> Result.success()
                SyncWorkResult.Retry -> Result.retry()
                SyncWorkResult.Failure -> Result.failure()
            }

        companion object {
            const val KEY_INCLUDE_SCAN = "include_scan"
            const val KEY_REQUIRE_PENDING_CHANGES = "require_pending_changes"
            const val KEY_MIN_INTERVAL_MS = "min_interval_ms"
        }
    }

/**
 * Retry cap is load-bearing only for the one-shot requests (`sync_now`, `sync_after_playback`):
 * for the periodic request both `Result.success()` and `Result.failure()` call
 * `WorkManager`'s `resetPeriodic()`, which resets `runAttemptCount` and re-arms the period, so
 * FAILURE is equivalent to SUCCESS there by design — this is not "periodic work gives up".
 */
private const val MAX_ATTEMPTS = 3

internal fun workResultFor(
    outcome: SyncOutcome,
    runAttemptCount: Int,
): SyncWorkResult =
    when (outcome) {
        SyncOutcome.FAILED ->
            if (runAttemptCount < MAX_ATTEMPTS) SyncWorkResult.Retry else SyncWorkResult.Failure
        SyncOutcome.SUCCESS, SyncOutcome.NOT_SIGNED_IN, SyncOutcome.SKIPPED_TOO_SOON ->
            SyncWorkResult.Success
    }

internal fun specFrom(inputData: Data): SyncWorkSpec =
    SyncWorkSpec(
        includeScan = inputData.getBoolean(SyncWorker.KEY_INCLUDE_SCAN, false),
        requirePendingChanges = inputData.getBoolean(SyncWorker.KEY_REQUIRE_PENDING_CHANGES, false),
        minIntervalMs = inputData.getLong(SyncWorker.KEY_MIN_INTERVAL_MS, 0L),
    )

internal fun SyncWorkSpec.toInputData(): Data =
    Data
        .Builder()
        .putBoolean(SyncWorker.KEY_INCLUDE_SCAN, includeScan)
        .putBoolean(SyncWorker.KEY_REQUIRE_PENDING_CHANGES, requirePendingChanges)
        .putLong(SyncWorker.KEY_MIN_INTERVAL_MS, minIntervalMs)
        .build()
