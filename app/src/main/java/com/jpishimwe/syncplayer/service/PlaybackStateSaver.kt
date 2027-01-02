package com.jpishimwe.syncplayer.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Records where playback has reached, and in which modes.
 *
 * This used to belong to PlayerRepositoryImpl alone, which only exists while the app's UI does.
 * Playback driven from the widget has no UI, so a widget skip was never written down and the next
 * restore rewound to whatever the app last saw (widget-plan.md, W2 follow-on; measured on device
 * 2026-09-15). Writing from the service covers both cases.
 *
 * Every value it writes needs a callback here. When the app restores a queue, its commands arrive
 * one by one: the service saves the new item before repeat and shuffle are set, and after the app
 * has already saved the right values.
 */
internal class PlaybackStateSaver(
    private val player: Player,
    private val writer: SavedPlaybackSessionWriter,
    private val scope: CoroutineScope,
) : Player.Listener {
    // On pause especially: this is the position a later cold resume starts from.
    override fun onIsPlayingChanged(isPlaying: Boolean) = save()

    override fun onMediaItemTransition(
        mediaItem: MediaItem?,
        reason: Int,
    ) = save()

    // A queue resumed at its very end can end without ever having played.
    override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) saveIfLoaded()
    }

    override fun onRepeatModeChanged(repeatMode: Int) = saveIfLoaded()

    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = saveIfLoaded()

    // A restore without the app sets the modes before the queue. An empty player has no place, and
    // saving its index 0 would overwrite the one being restored.
    private fun saveIfLoaded() {
        if (player.mediaItemCount > 0) save()
    }

    private fun save() {
        val queueIndex = player.currentMediaItemIndex
        val positionMs = player.currentPosition
        val repeatMode = player.repeatMode
        val shuffleEnabled = player.shuffleModeEnabled
        val ended = player.playbackState == Player.STATE_ENDED
        scope.launch { writer.persist(queueIndex, positionMs, repeatMode, shuffleEnabled, ended) }
    }
}
