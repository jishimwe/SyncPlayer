package com.jpishimwe.syncplayer.util

import android.util.Log
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic

/**
 * Collects what a release build would print: `I`, `W` and `E` lines, without the debug-only caller.
 * Lines that a library writes under its own tag are left out. Call [stop] after the test.
 */
internal class ReleaseLog {
    val lines = mutableListOf<String>()
    val throwables = mutableListOf<Throwable?>()

    init {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
        every { Log.i("SyncPlayer", any()) } answers { add("I", secondArg(), null) }
        every { Log.w("SyncPlayer", any<String>(), any()) } answers
            { add("W", secondArg(), thirdArg()) }
        every { Log.e("SyncPlayer", any(), any()) } answers { add("E", secondArg(), thirdArg()) }
    }

    fun stop() = unmockkStatic(Log::class)

    private fun add(
        level: String,
        line: String,
        throwable: Throwable?,
    ): Int {
        lines += "$level ${line.substringAfter(" | ")}"
        throwables += throwable
        return 0
    }
}
