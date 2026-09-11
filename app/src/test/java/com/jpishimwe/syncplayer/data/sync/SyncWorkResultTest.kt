package com.jpishimwe.syncplayer.data.sync

import androidx.work.Data
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SyncWorkResultTest {
    // ── workResultFor ────────────────────────────────────────────────────────

    @Test
    fun `SUCCESS maps to Success`() {
        assertEquals(
            SyncWorkResult.Success,
            workResultFor(SyncOutcome.SUCCESS, runAttemptCount = 0),
        )
    }

    @Test
    fun `NOT_SIGNED_IN maps to Success — nothing to retry`() {
        assertEquals(
            SyncWorkResult.Success,
            workResultFor(SyncOutcome.NOT_SIGNED_IN, runAttemptCount = 0),
        )
    }

    @Test
    fun `SKIPPED_TOO_SOON maps to Success — nothing to retry`() {
        assertEquals(
            SyncWorkResult.Success,
            workResultFor(SyncOutcome.SKIPPED_TOO_SOON, runAttemptCount = 0),
        )
    }

    @Test
    fun `FAILED under the retry cap maps to Retry`() {
        assertEquals(SyncWorkResult.Retry, workResultFor(SyncOutcome.FAILED, runAttemptCount = 0))
        assertEquals(SyncWorkResult.Retry, workResultFor(SyncOutcome.FAILED, runAttemptCount = 1))
        assertEquals(SyncWorkResult.Retry, workResultFor(SyncOutcome.FAILED, runAttemptCount = 2))
    }

    @Test
    fun `FAILED at the retry cap maps to Failure`() {
        assertEquals(SyncWorkResult.Failure, workResultFor(SyncOutcome.FAILED, runAttemptCount = 3))
        assertEquals(SyncWorkResult.Failure, workResultFor(SyncOutcome.FAILED, runAttemptCount = 4))
    }

    // ── specFrom / toInputData round trip ───────────────────────────────────

    @Test
    fun `specFrom reads back what toInputData wrote`() {
        val spec =
            SyncWorkSpec(
                includeScan = true,
                requirePendingChanges = false,
                minIntervalMs = 1800_000L,
            )

        val roundTripped = specFrom(spec.toInputData())

        assertEquals(spec, roundTripped)
    }

    @Test
    fun `specFrom defaults an empty Data to the safest (no-op-leaning) spec`() {
        val spec = specFrom(Data.EMPTY)

        assertEquals(
            SyncWorkSpec(includeScan = false, requirePendingChanges = false, minIntervalMs = 0L),
            spec,
        )
    }
}
