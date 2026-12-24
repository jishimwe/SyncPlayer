package com.jpishimwe.syncplayer

import android.content.Intent
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ShouldOpenNowPlayingTest {
    private fun intent(
        asks: Boolean,
        flags: Int = 0,
    ): Intent {
        val intent = mockk<Intent>()
        every { intent.flags } returns flags
        every { intent.getBooleanExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, false) } returns asks
        return intent
    }

    @Test
    fun `a fresh widget tap opens`() {
        assertTrue(shouldOpenNowPlaying(intent(asks = true), isRestoring = false))
    }

    @Test
    fun `a recreated activity does not open again`() {
        assertFalse(shouldOpenNowPlaying(intent(asks = true), isRestoring = true))
    }

    @Test
    fun `a relaunch from Recents does not open`() {
        val fromRecents = intent(asks = true, flags = Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

        assertFalse(shouldOpenNowPlaying(fromRecents, isRestoring = false))
    }

    @Test
    fun `a plain launch does not open`() {
        assertFalse(shouldOpenNowPlaying(intent(asks = false), isRestoring = false))
        assertFalse(shouldOpenNowPlaying(null, isRestoring = false))
    }
}
