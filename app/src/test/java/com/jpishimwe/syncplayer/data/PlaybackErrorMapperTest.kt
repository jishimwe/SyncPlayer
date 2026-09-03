package com.jpishimwe.syncplayer.data

import androidx.media3.common.PlaybackException
import com.jpishimwe.syncplayer.ui.player.PlaybackError
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlaybackErrorMapperTest {
    @Test
    fun `a missing file maps to FILE_NOT_FOUND`() {
        assertEquals(
            PlaybackError.FILE_NOT_FOUND,
            playbackErrorFor(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND),
        )
    }

    @Test
    fun `a denied read maps to NO_PERMISSION`() {
        assertEquals(
            PlaybackError.NO_PERMISSION,
            playbackErrorFor(PlaybackException.ERROR_CODE_IO_NO_PERMISSION),
        )
    }

    @Test
    fun `an unsupported codec maps to UNSUPPORTED_FORMAT`() {
        assertEquals(
            PlaybackError.UNSUPPORTED_FORMAT,
            playbackErrorFor(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED),
        )
    }

    @Test
    fun `a malformed container maps to UNSUPPORTED_FORMAT`() {
        assertEquals(
            PlaybackError.UNSUPPORTED_FORMAT,
            playbackErrorFor(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED),
        )
    }

    @Test
    fun `a dropped connection maps to NETWORK`() {
        assertEquals(
            PlaybackError.NETWORK,
            playbackErrorFor(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED),
        )
    }

    @Test
    fun `an unrecognised code maps to UNKNOWN`() {
        assertEquals(
            PlaybackError.UNKNOWN,
            playbackErrorFor(PlaybackException.ERROR_CODE_UNSPECIFIED),
        )
        assertEquals(PlaybackError.UNKNOWN, playbackErrorFor(Int.MIN_VALUE))
    }
}
