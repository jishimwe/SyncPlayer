package com.jpishimwe.syncplayer.service

import android.os.Bundle
import androidx.media3.common.Player
import androidx.media3.session.SessionCommand
import com.jpishimwe.syncplayer.data.SavedPlaybackSession
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import com.jpishimwe.syncplayer.util.logD

/**
 * The home-screen widget's three transports, as session commands.
 *
 * They are commands rather than plain `MediaController` calls because of *when* the widget's
 * controller goes away. A Glance action connects a controller, acts, and releases it; the
 * connection is a bind, so until playback has actually started the service has no other client and
 * Media3 tears the session down the moment it unbinds. `controller.play()` into an empty timeline
 * resolves `onPlaybackResumption` asynchronously, and on device the session was destroyed ~20ms
 * after connecting, before the restore ever landed. A command the caller can await closes that
 * window: the session has already called `play()` by the time the future completes.
 *
 * Doing the work here also means the widget holds no playback logic of its own -- it sends one
 * string and waits.
 */
internal object WidgetPlaybackCommands {
    const val PLAY_PAUSE = "com.jpishimwe.syncplayer.WIDGET_PLAY_PAUSE"
    const val SKIP_NEXT = "com.jpishimwe.syncplayer.WIDGET_SKIP_NEXT"
    const val SKIP_PREVIOUS = "com.jpishimwe.syncplayer.WIDGET_SKIP_PREVIOUS"

    /** The set to advertise from `onConnect`; a command not offered there is refused. */
    fun sessionCommands(): List<SessionCommand> =
        listOf(PLAY_PAUSE, SKIP_NEXT, SKIP_PREVIOUS).map { SessionCommand(it, Bundle.EMPTY) }
}

/**
 * Runs a [WidgetPlaybackCommands] action against the session's [player], restoring the saved queue
 * first when the player is empty -- which it is on every cold start, since the service does not
 * outlive the app's process.
 *
 * Main thread: every [Player] call here belongs on the session's application thread.
 */
internal class WidgetPlaybackCommandHandler(
    private val player: Player,
    private val savedSession: SavedPlaybackSessionReader,
    private val savedSessionWriter: SavedPlaybackSessionWriter,
) {
    /** Runs [action]; returns false if it is not one of ours, so the caller can refuse it. */
    suspend fun handle(action: String): Boolean {
        when (action) {
            WidgetPlaybackCommands.PLAY_PAUSE -> playPause()
            WidgetPlaybackCommands.SKIP_NEXT -> skip(1)
            WidgetPlaybackCommands.SKIP_PREVIOUS -> skip(-1)
            else -> return false
        }
        return true
    }

    private suspend fun playPause() {
        when {
            player.isPlaying -> {
                player.pause()
                logD("Widget: paused")
            }
            player.mediaItemCount > 0 -> {
                player.play()
                logD("Widget: resumed")
            }
            // Cold: the saved track at the saved position, not item 0 at 0:00 (widget-plan.md W2).
            else -> restore { saved -> saved.startIndex to saved.startPositionMs }
        }
    }

    private suspend fun skip(step: Int) {
        if (player.mediaItemCount > 0) {
            // No play() afterwards. A skip while paused stays paused -- what both measured
            // neighbours do, and what the old custom-action path got wrong (widget-plan.md W5).
            if (step > 0) player.seekToNext() else player.seekToPrevious()
            logD("Widget: skip ${if (step > 0) "next" else "previous"}")
        } else {
            // Cold: step off the *saved* position, so the user gets the neighbour of the track the
            // widget is showing, and land at the head of it.
            restore { saved -> (saved.startIndex + step).coerceIn(saved.mediaItems.indices) to 0L }
        }
    }

    private suspend fun restore(startAt: (SavedPlaybackSession) -> Pair<Int, Long>) {
        val saved = savedSession.read()
        if (saved == null) {
            logD("Widget: nothing saved to resume")
            return
        }
        savedSessionWriter.persistRestored(saved)
        val (index, positionMs) = startAt(saved)
        player.repeatMode = saved.repeatMode
        player.shuffleModeEnabled = saved.shuffleEnabled
        player.setMediaItems(saved.mediaItems, index, positionMs)
        player.prepare()
        player.play()
        logD("Widget: restored ${saved.mediaItems.size} items at $index / ${positionMs}ms")
    }
}
