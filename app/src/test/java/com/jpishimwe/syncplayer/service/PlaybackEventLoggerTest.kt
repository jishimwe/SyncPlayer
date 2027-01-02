package com.jpishimwe.syncplayer.service

import androidx.media3.common.C
import androidx.media3.common.FlagSet
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import com.jpishimwe.syncplayer.util.ReleaseLog
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** The lines are written out in full, because they are what somebody reads after the fact. */
class PlaybackEventLoggerTest {
    private val log = ReleaseLog()
    private val player =
        mockk<Player> {
            every { currentMediaItem } returns item("1929")
            every { playerError } returns null
        }
    private val logger = PlaybackEventLogger(player)

    @AfterEach
    fun stopLog() = log.stop()

    private fun item(mediaId: String) =
        MediaItem
            .Builder()
            .setMediaId(mediaId)
            .setMediaMetadata(
                MediaMetadata
                    .Builder()
                    .setTitle("Secret Title")
                    .setArtist("Secret Artist")
                    .setAlbumTitle("Secret Album")
                    .build(),
            ).build()

    private fun error(code: Int) = PlaybackException("Source error", null, code)

    @Test
    fun `a play or a pause says why`() {
        val reasons =
            mapOf(
                Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST to "user request",
                Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS to "audio focus loss",
                Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY to "audio becoming noisy",
                Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE to "remote",
                Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM to "end of the song",
                Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG to "on hold for too long",
                99 to "reason 99",
            )

        reasons.keys.forEach { logger.onPlayWhenReadyChanged(false, it) }
        logger.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)

        assertEquals(
            reasons.values.map { "I PLAYBACK | pause: $it, song=1929" } +
                "I PLAYBACK | play: user request, song=1929",
            log.lines,
        )
    }

    @Test
    fun `a phone call is a hold, and its end`() {
        logger.onPlaybackSuppressionReasonChanged(
            Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS,
        )
        logger.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_NONE)

        assertEquals(
            listOf(
                "I PLAYBACK | on hold: short audio focus loss, song=1929",
                "I PLAYBACK | hold over, song=1929",
            ),
            log.lines,
        )
    }

    @Test
    fun `an error names its code and its song, and keeps the stack`() {
        val error = error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        every { player.playerError } returns error

        logger.onPlayerError(error)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)

        assertEquals(
            listOf("E PLAYBACK | error ERROR_CODE_IO_FILE_NOT_FOUND, song=1929"),
            log.lines,
        )
        assertSame(error, log.throwables.single())
    }

    @Test
    fun `the end of the queue and a stop are not pauses, and have their own lines`() {
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        every { player.currentMediaItem } returns null
        logger.onPlaybackStateChanged(Player.STATE_IDLE)

        assertEquals(
            listOf(
                "I PLAYBACK | end of the queue, song=1929",
                "I PLAYBACK | stopped, song=none",
            ),
            log.lines,
        )
    }

    @Test
    fun `a refused foreground service is one line per play`() {
        repeat(5) { logger.onForegroundServiceStartNotAllowedException() }

        val refusal = "W PLAYBACK | the system refused the foreground service, song=1929"
        assertEquals(listOf(refusal), log.lines)

        logger.onPlayWhenReadyChanged(true, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        repeat(5) { logger.onForegroundServiceStartNotAllowedException() }

        assertEquals(2, log.lines.count { it == refusal })
    }

    @Test
    fun `playing through a queue writes nothing`() {
        repeat(100) {
            logger.onMediaItemTransition(item("$it"), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
            logger.onTimelineChanged(Timeline.EMPTY, Player.TIMELINE_CHANGE_REASON_SOURCE_UPDATE)
            logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
            logger.onPlaybackStateChanged(Player.STATE_READY)
            logger.onIsPlayingChanged(true)
            logger.onIsLoadingChanged(false)
            val place =
                Player.PositionInfo(
                    null,
                    it,
                    null,
                    null,
                    it,
                    0L,
                    0L,
                    C.INDEX_UNSET,
                    C.INDEX_UNSET,
                )
            logger.onPositionDiscontinuity(
                place,
                place,
                Player.DISCONTINUITY_REASON_AUTO_TRANSITION,
            )
            logger.onEvents(player, Player.Events(FlagSet.Builder().build()))
        }

        assertEquals(emptyList<String>(), log.lines)
    }

    @Test
    fun `a media id that is not a number is not printed, and neither is a name`() {
        every { player.currentMediaItem } returns
            item(MediaBrowseTree.artistNodeId("Secret Artist"))

        logger.onPlayWhenReadyChanged(false, Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
        logger.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)
        logger.onPlayerError(error(PlaybackException.ERROR_CODE_UNSPECIFIED))
        logger.onForegroundServiceStartNotAllowedException()

        assertEquals(6, log.lines.size)
        assertTrue(log.lines.all { it.endsWith("song=unknown") }, log.lines.toString())
        assertTrue(log.lines.none { "Secret" in it }, log.lines.toString())
    }
}
