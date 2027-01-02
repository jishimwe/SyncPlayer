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
            every { playWhenReady } returns false
            every { playbackSuppressionReason } returns Player.PLAYBACK_SUPPRESSION_REASON_NONE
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
    ) = logger.onPlayWhenReadyChanged(value, reason)

    private fun hold(reason: Int = Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS) =
        logger.onPlaybackSuppressionReasonChanged(reason)

    private fun holdOver() = hold(Player.PLAYBACK_SUPPRESSION_REASON_NONE)

    /** A song that plays, without the line it wrote. */
    private fun playing() {
        setPlayWhenReady(true)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        logger.onPlaybackStateChanged(Player.STATE_READY)
        log.lines.clear()
        log.throwables.clear()
    }

    /** In the order of ExoPlayer: the error, then the state. */
    private fun fail(error: PlaybackException) {
        logger.onPlayerError(error)
        logger.onPlaybackStateChanged(Player.STATE_IDLE)
    }

    /** Every way in which the music stops, with the line it writes. playWhenReady stays true but for a pause. */
    private val stops =
        mapOf<String, () -> Unit>(
            "I PLAYBACK | pause: audio focus loss, song=1929" to
                { setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) },
            "I PLAYBACK | end of the queue, song=1929" to
                { logger.onPlaybackStateChanged(Player.STATE_ENDED) },
            "I PLAYBACK | stopped, song=1929" to
                { logger.onPlaybackStateChanged(Player.STATE_IDLE) },
            "E PLAYBACK | error ERROR_CODE_IO_FILE_NOT_FOUND, song=1929" to
                { fail(error(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)) },
        )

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

        playing()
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
    fun `once the music has stopped nothing replaces the reason`() {
        stops.forEach { (line, stop) ->
            playing()
            stop()

            // A call comes and goes, the headphones are unplugged, another app plays, the app is
            // swiped away, a late refusal.
            hold()
            holdOver()
            setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY)
            setPlayWhenReady(false, Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS)
            setPlayWhenReady(false)
            logger.onForegroundServiceStartNotAllowedException()
            logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
            logger.onPlaybackStateChanged(Player.STATE_READY)
            logger.onPlaybackStateChanged(Player.STATE_ENDED)
            logger.onPlaybackStateChanged(Player.STATE_IDLE)

            assertEquals(listOf(line), log.lines)
        }
    }

    @Test
    fun `an ordinary play after any stop is one play line, whatever comes first`() {
        stops.values.forEach { stop ->
            playing()
            stop()
            setPlayWhenReady(false)
            log.lines.clear()
            setPlayWhenReady(true)
            logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
            assertEquals(listOf("I PLAYBACK | play: user request, song=1929"), log.lines)

            playing()
            stop()
            setPlayWhenReady(false)
            log.lines.clear()
            logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
            setPlayWhenReady(true)
            assertEquals(listOf("I PLAYBACK | play: user request, song=1929"), log.lines)
        }
    }

    @Test
    fun `a play that playWhenReady does not show is a play again`() {
        // All but the pause, after which playWhenReady does change.
        stops.entries.drop(1).forEach { (line, stop) ->
            playing()
            stop()
            logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
            logger.onPlaybackStateChanged(Player.STATE_READY)

            assertEquals(listOf(line, "I PLAYBACK | play again, song=1929"), log.lines)
        }
    }

    @Test
    fun `a play during a call says that it is on hold`() {
        playing()
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        hold()
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        holdOver()

        assertEquals(
            listOf(
                "I PLAYBACK | end of the queue, song=1929",
                "I PLAYBACK | play again, song=1929",
                "I PLAYBACK | on hold: short audio focus loss, song=1929",
                "I PLAYBACK | hold over, song=1929",
            ),
            log.lines,
        )
    }

    @Test
    fun `a phone call is a hold, and its end`() {
        playing()
        hold()
        holdOver()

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
        playing()
        fail(error)

        assertEquals(
            listOf("E PLAYBACK | error ERROR_CODE_IO_FILE_NOT_FOUND, song=1929"),
            log.lines,
        )
        assertSame(error, log.throwables.single())
    }

    @Test
    fun `a play with nothing in the queue says so`() {
        every { player.currentMediaItem } returns null
        setPlayWhenReady(true)
        logger.onPlaybackStateChanged(Player.STATE_ENDED)

        assertEquals(
            listOf(
                "I PLAYBACK | play: user request, song=none",
                "I PLAYBACK | end of the queue, song=none",
            ),
            log.lines,
        )
    }

    @Test
    fun `a refused foreground service is one line per play`() {
        playing()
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
        playing()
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

        setPlayWhenReady(true)
        hold()
        logger.onForegroundServiceStartNotAllowedException()
        logger.onPlaybackStateChanged(Player.STATE_ENDED)
        logger.onPlaybackStateChanged(Player.STATE_BUFFERING)
        fail(error(PlaybackException.ERROR_CODE_UNSPECIFIED))

        assertEquals(7, log.lines.size)
        assertTrue(log.lines.all { it.endsWith("song=unknown") }, log.lines.toString())
        assertTrue(log.lines.none { "Secret" in it }, log.lines.toString())
    }
}
