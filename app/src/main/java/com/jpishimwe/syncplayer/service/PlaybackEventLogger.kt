package com.jpishimwe.syncplayer.service

import androidx.annotation.OptIn
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSessionService
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import com.jpishimwe.syncplayer.util.logI
import com.jpishimwe.syncplayer.util.logW

/**
 * Writes the lines that answer "why did the music stop?" (#206). It sits on the service's player,
 * because the widget, the car and a phone in a pocket play without the app's UI.
 *
 * The last line must be the reason for the silence, so a player that is already paused writes nothing
 * but an error. It only reads the player. Nothing is logged per track or per position.
 */
@OptIn(UnstableApi::class)
internal class PlaybackEventLogger(
    private val player: Player,
) : Player.Listener,
    MediaSessionService.Listener {
    private var meantToPlay = player.playWhenReady

    // The queue ended, or the player stopped or failed. playWhenReady stays true through all three.
    private var finished = false
    private var refusalLogged = false

    // "User request" is every play() and pause() call: a tap here, but also the widget, a headset
    // button and the car. The player cannot tell them apart.
    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        // Media3 also calls this when only the reason changed, such as headphones that are unplugged
        // during a pause. That did not stop the music.
        if (playWhenReady == meantToPlay) return
        meantToPlay = playWhenReady
        if (playWhenReady) startPlay()
        val action = if (playWhenReady) "play" else "pause"
        logI(LogTag.PLAYBACK, "$action: ${playWhenReadyReason(reason)}, ${song()}")
    }

    // Silent although playWhenReady is still true: a phone call, for example.
    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        if (!player.playWhenReady) return
        val event =
            if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
                "hold over"
            } else {
                "on hold: ${suppressionReason(playbackSuppressionReason)}"
            }
        logI(LogTag.PLAYBACK, "$event, ${song()}")
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        val wasFinished = finished
        finished = playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE
        if (!player.playWhenReady) return
        when {
            playbackState == Player.STATE_ENDED ->
                logI(LogTag.PLAYBACK, "end of the queue, ${song()}")
            playbackState == Player.STATE_IDLE ->
                // An error also ends in IDLE, and has its own line.
                if (player.playerError == null) logI(LogTag.PLAYBACK, "stopped, ${song()}")
            wasFinished -> {
                startPlay()
                logI(LogTag.PLAYBACK, "play again, ${song()}")
            }
        }
    }

    private fun startPlay() {
        finished = false
        refusalLogged = false
    }

    override fun onPlayerError(error: PlaybackException) {
        logE(LogTag.PLAYBACK, "error ${error.errorCodeName}, ${song()}", error)
    }

    // Media3 drops the refusal when nobody listens, and the music plays on until the system stops
    // the app. It tries again at every notification update, so this is one line per play.
    override fun onForegroundServiceStartNotAllowedException() {
        if (refusalLogged) return
        refusalLogged = true
        logW(LogTag.PLAYBACK, "the system refused the foreground service, ${song()}")
    }

    // Our songs have a number as media id. Another app can send any text, and a browse id holds the
    // artist's or the album's name, so nothing but a number is printed.
    private fun song(): String {
        val item = player.currentMediaItem ?: return "song=none"
        return "song=${item.mediaId.toLongOrNull() ?: "unknown"}"
    }
}

private fun playWhenReadyReason(reason: Int): String =
    when (reason) {
        Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> "user request"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> "audio focus loss"
        Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> "audio becoming noisy"
        Player.PLAY_WHEN_READY_CHANGE_REASON_REMOTE -> "remote"
        Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM -> "end of the song"
        Player.PLAY_WHEN_READY_CHANGE_REASON_SUPPRESSED_TOO_LONG -> "on hold for too long"
        else -> "reason $reason"
    }

private fun suppressionReason(reason: Int): String =
    when (reason) {
        Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS -> "short audio focus loss"
        Player.PLAYBACK_SUPPRESSION_REASON_UNSUITABLE_AUDIO_OUTPUT -> "unsuitable audio output"
        Player.PLAYBACK_SUPPRESSION_REASON_SCRUBBING -> "scrubbing"
        else -> "reason $reason"
    }
