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
            every { playWhenReady } returns true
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

    private fun setPlayWhenReady(
        value: Boolean,
        reason: Int = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST,
    ) {
        every { player.playWhenReady } returns value
        logger.onPlayWhenReadyChanged(value, reason)
    }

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

        reasons.keys.forEach {
            setPlayWhenReady(false, it)
            setPlayWhenReady(true)
        }

        assertEquals(
            reasons.values.flatMap {
                listOf(
                    "I PLAYBACK | pause: $it, song=1929",
                    "I PLAYBACK | play: user request, song=1929",
                )
            },
            log.lines,
        )
    }

    @Test
    fun `what happens to a paused player does not replace the reason for the pause`() {
        setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)

        // The app is swiped away, the headphones are unplugged, a call ends, a scrub to the end.
        setPlayWhenReady(false)
        setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
        logger.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)

        assertEquals(listOf("I PLAYBACK | pause: audio focus loss, song=1929"), log.lines)
    }

    @Test
    fun `a play after the end of the queue is logged once, although playWhenReady stayed true`() {
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        logger.onPlaybackStateChanged(Player.STATE_READY)

        assertEquals(
            listOf(
                "I PLAYBACK | end of the queue, song=1929",
                "I PLAYBACK | play again, song=1929",
            ),
            log.lines,
        )
    }

    @Test
    fun `a play after an error is logged`() {
        val error = error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)
        every { player.playerError } returns error
        logger.onPlayerError(error)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)
        every { player.playerError } returns null
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)

        assertEquals("I PLAYBACK | play again, song=1929", log.lines.last())
        assertEquals(2, log.lines.size)
    }

    @Test
    fun `an ordinary play of a stopped player is not also a play again`() {
        setPlayWhenReady(false)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)
        setPlayWhenReady(true)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        // And the other order, where the player is prepared first.
        setPlayWhenReady(false)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        setPlayWhenReady(true)

        val pause = "I PLAYBACK | pause: user request, song=1929"
        val play = "I PLAYBACK | play: user request, song=1929"
        assertEquals(listOf(pause, play, pause, play), log.lines)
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

        setPlayWhenReady(false)
        setPlayWhenReady(true)
        repeat(5) { logger.onForegroundServiceStartNotAllowedException() }
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        repeat(5) { logger.onForegroundServiceStartNotAllowedException() }

        assertEquals(3, log.lines.count { it == refusal })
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

        logger.onPlaybackSuppressionReasonChanged(Player.PLAYBACK_SUPPRESSION_REASON_NONE)
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)
        setPlayWhenReady(false)
        logger.onPlayerError(error(PlaybackException.ERROR_CODE_UNSPECIFIED))
        logger.onForegroundServiceStartNotAllowedException()

        assertEquals(7, log.lines.size)
        assertTrue(log.lines.all { it.endsWith("song=unknown") }, log.lines.toString())
        assertTrue(log.lines.none { "Secret" in it }, log.lines.toString())
    }
}
