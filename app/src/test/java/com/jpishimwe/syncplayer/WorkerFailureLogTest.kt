package com.jpishimwe.syncplayer

import androidx.work.Data
import androidx.work.WorkerExceptionInfo
import androidx.work.WorkerParameters
import com.jpishimwe.syncplayer.util.ReleaseLog
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Test

/** WorkManager only marks such a work as failed, so without these lines nobody hears of it (#206). */
class WorkerFailureLogTest {
    private val log = ReleaseLog()
    private val configuration =
        SyncPlayerApplication().apply { workerFactory = mockk() }.workManagerConfiguration
    private val failure = NoSuchMethodException("<init>")
    private val info =
        WorkerExceptionInfo(
            "com.jpishimwe.syncplayer.data.sync.SyncWorker",
            mockk<WorkerParameters> {
                every { runAttemptCount } returns 2
                every { inputData } returns Data.Builder().putString("key", "Secret").build()
            },
            failure,
        )

    @AfterEach
    fun stopLog() = log.stop()

    @Test
    fun `a worker that cannot be created is logged`() {
        configuration.workerInitializationExceptionHandler!!.accept(info)

        assertEquals(listOf("E APP | worker SyncWorker not created, attempt=2"), log.lines)
        assertSame(failure, log.throwables.single())
    }

    @Test
    fun `a worker that throws is logged`() {
        configuration.workerExecutionExceptionHandler!!.accept(info)

        assertEquals(listOf("E APP | worker SyncWorker threw, attempt=2"), log.lines)
        assertSame(failure, log.throwables.single())
    }
}
