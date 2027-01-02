package com.jpishimwe.syncplayer.util

import android.util.Log
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

class LoggerTest {
    private val line = slot<String>()
    private val failure = IllegalStateException("boom")

    @BeforeEach
    fun setUp() {
        mockkStatic(Log::class)
        every { Log.i(any(), capture(line)) } returns 0
        every { Log.w(any(), capture(line), any()) } returns 0
        every { Log.e(any(), capture(line), any()) } returns 0
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(Log::class)
    }

    @Test
    fun `logI logs at info level with its subsystem`() {
        logI(LogTag.SYNC, "done")

        verify(exactly = 1) { Log.i("SyncPlayer", any()) }
        assertTrue(line.captured.endsWith("SYNC | done"), line.captured)
    }

    @Test
    fun `logW logs at warning level and passes the throwable on`() {
        val thrown = slot<Throwable>()
        every { Log.w(any(), capture(line), capture(thrown)) } returns 0

        logW(LogTag.LIBRARY, "skipped", failure)

        assertTrue(line.captured.endsWith("LIBRARY | skipped"), line.captured)
        assertSame(failure, thrown.captured)
    }

    @Test
    fun `logE logs at error level`() {
        logE(LogTag.AUTH, "sign-in failed", failure)

        verify(exactly = 1) { Log.e("SyncPlayer", any(), failure) }
        assertTrue(line.captured.endsWith("AUTH | sign-in failed"), line.captured)
    }

    @Test
    fun `a release line holds no caller`() {
        assertEquals("SYNC | done", formatLine("done", "SYNC", caller = null))
    }

    @Test
    fun `a debug line starts with the caller`() {
        assertEquals("a:B:c:1 | SYNC | done", formatLine("done", "SYNC", caller = "a:B:c:1"))
    }

    @Test
    fun `the account id in a Firestore path is masked`() {
        assertEquals(
            "Write failed at users/***/sync/2",
            redact("Write failed at users/AbC123xyz/sync/2"),
        )
    }

    @Test
    fun `an email address is masked`() {
        assertEquals("signed in as ***@***.", redact("signed in as some.one+x@example.co.uk."))
    }

    @Test
    fun `every message is redacted`() {
        logE(LogTag.SYNC, "refused users/AbC123xyz")

        assertTrue(line.captured.endsWith("refused users/***"), line.captured)
    }
}
