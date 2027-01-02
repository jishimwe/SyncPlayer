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
 * The last line must be the reason for the silence. So once the music has stopped, for whatever
 * reason, only an error or a new start is written. It only reads the player. Nothing is logged per
 * track or per position.
 */
@OptIn(UnstableApi::class)
internal class PlaybackEventLogger(
    private val player: Player,
) : Player.Listener,
    MediaSessionService.Listener {
    // Started, and no reason for silence written since. Not the same as playWhenReady, which stays
    // true when the queue ends and when the player stops or fails.
    private var started = false

    // As the callbacks report them. The player itself can already be a step further.
    private var playWhenReady = player.playWhenReady
    private var suppression = player.playbackSuppressionReason
    private var refusalLogged = false

    // "User request" is every play() and pause() call: a tap here, but also the widget, a headset
    // button and the car. The player cannot tell them apart. Media3 also calls this when only the
    // reason changed, such as headphones that are unplugged during a pause.
    override fun onPlayWhenReadyChanged(
        playWhenReady: Boolean,
        reason: Int,
    ) {
        this.playWhenReady = playWhenReady
        if (playWhenReady) {
            start("play: ${playWhenReadyReason(reason)}")
        } else {
            silence("pause: ${playWhenReadyReason(reason)}")
        }
    }

    // On hold is silent although it still plays for Media3: a phone call, for example.
    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        suppression = playbackSuppressionReason
        if (!started) return
        if (suppression == Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            logI(LogTag.PLAYBACK, "hold over, ${song()}")
        } else {
            logHold()
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_ENDED -> silence("end of the queue")
            // An error also ends in IDLE, after its own line.
            Player.STATE_IDLE -> silence("stopped")
            else -> if (playWhenReady) start("play again")
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        started = false
        logE(LogTag.PLAYBACK, "error ${error.errorCodeName}, ${song()}", error)
    }

    // Media3 drops the refusal when nobody listens, and the music plays on until the system stops
    // the app. It tries again at every notification update, so this is one line per play.
    override fun onForegroundServiceStartNotAllowedException() {
        if (!started || refusalLogged) return
        refusalLogged = true
        logW(LogTag.PLAYBACK, "the system refused the foreground service, ${song()}")
    }

    private fun start(event: String) {
        if (started) return
        started = true
        refusalLogged = false
        logI(LogTag.PLAYBACK, "$event, ${song()}")
        if (suppression != Player.PLAYBACK_SUPPRESSION_REASON_NONE) logHold()
    }

    private fun silence(reason: String) {
        if (!started) return
        started = false
        logI(LogTag.PLAYBACK, "$reason, ${song()}")
    }

    private fun logHold() =
        logI(LogTag.PLAYBACK, "on hold: ${suppressionReason(suppression)}, ${song()}")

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
