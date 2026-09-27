package com.jpishimwe.syncplayer.service

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import kotlin.random.Random

/**
 * Deals a fresh shuffle order, **starting at the track that is playing**, whenever shuffle play
 * begins. See #163 and #164.
 *
 * `MediaController` has no `setShuffleOrder` -- Media3's `ShuffleOrder` is an `ExoPlayer`-only,
 * `@UnstableApi` type, so `PlayerRepositoryImpl` (which only ever holds a `MediaController`) has
 * no way to ask for one. This attaches to the service's real `ExoPlayer` instead (mirroring
 * [PlayCountTracker]'s attach/detach shape).
 *
 * Two defects, one cause -- Media3's own order is random *including* where the current track sits
 * in it:
 * - **#163**: the order belongs to the timeline, not to `shuffleModeEnabled`, so toggling shuffle
 *   off and on for an unchanged queue replayed the last order verbatim.
 * - **#164**: the current track landed at a random position in the order, and with repeat off
 *   playback ends at the order's end -- so everything dealt *before* the current track never
 *   played. Measured on device 2026-09-27: 615 of 1,330 songs left after shuffle-playing the
 *   library, where 1,329 were owed.
 *
 * So the order is dealt with the current track first, on the two events that start a shuffle run:
 * shuffle turning on, and the queue being replaced while shuffle is already on
 * (`MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED` -- `playSongs()`, a restore, playback
 * resumption). Removing the playing track from the queue also reports that reason and reshuffles
 * what is left; accepted, since the alternative is the same truncated run #164 describes.
 *
 * `setShuffleOrder` only changes what next/previous resolve to -- never the current item or its
 * position -- so whatever is playing keeps playing, uninterrupted.
 */
class ShuffleReshuffler(
    private val random: Random = Random.Default,
) {
    private var player: ExoPlayer? = null

    private val listener =
        object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled) reshuffle()
            }

            override fun onMediaItemTransition(
                mediaItem: MediaItem?,
                reason: Int,
            ) {
                val queueReplaced = reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                if (queueReplaced && player?.shuffleModeEnabled == true) reshuffle()
            }
        }

    /** Idempotent: detaches from any previously attached player first. */
    fun attach(player: ExoPlayer) {
        detach()
        this.player = player
        player.addListener(listener)
    }

    /** Safe to call more than once. */
    fun detach() {
        player?.removeListener(listener)
        player = null
    }

    @OptIn(UnstableApi::class)
    private fun reshuffle() {
        val currentPlayer = player ?: return
        val count = currentPlayer.mediaItemCount
        if (count == 0) return
        currentPlayer.setShuffleOrder(
            DefaultShuffleOrder(
                currentFirstOrder(count, currentPlayer.currentMediaItemIndex, random),
                random.nextLong(),
            ),
        )
    }
}

/**
 * A random permutation of `0 until count` that begins with [currentIndex], so a shuffled run plays
 * every other track before it ends. An out-of-range [currentIndex] (nothing current yet) yields a
 * plain random permutation.
 */
internal fun currentFirstOrder(
    count: Int,
    currentIndex: Int,
    random: Random,
): IntArray {
    if (currentIndex !in 0 until count) return (0 until count).shuffled(random).toIntArray()
    val rest = (0 until count).filter { it != currentIndex }.shuffled(random)
    return (listOf(currentIndex) + rest).toIntArray()
}
