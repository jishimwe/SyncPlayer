package com.jpishimwe.syncplayer.service

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder

/**
 * Re-randomizes the play order every time shuffle is turned back on. See #163.
 *
 * `MediaController` has no `setShuffleOrder` -- Media3's `ShuffleOrder` is an `ExoPlayer`-only,
 * `@UnstableApi` type, so `PlayerRepositoryImpl` (which only ever holds a `MediaController`) has
 * no way to ask for a reshuffle. `ExoPlayer`'s `ShuffleOrder` is also a property of the
 * *timeline*, not of `shuffleModeEnabled`: it is only regenerated when the playlist itself is
 * mutated (`clearMediaItems()` + `addMediaItems()`, which `playSongs()` does), so flipping
 * `shuffleModeEnabled` off and back on for an unchanged queue reused the exact same order --
 * "shuffle" replayed the last "random" sequence verbatim.
 *
 * This attaches to the service's real `ExoPlayer` instead (mirroring [PlayCountTracker]'s
 * attach/detach shape) and, on every `false` -> `true` edge, hands it a freshly-seeded
 * [DefaultShuffleOrder] sized to the current playlist. `setShuffleOrder` only changes what
 * next/previous resolve to under shuffle -- never the current item or its position -- so
 * whatever is currently playing keeps playing, uninterrupted.
 */
class ShuffleReshuffler {
    private var player: ExoPlayer? = null

    private val listener =
        object : Player.Listener {
            @OptIn(UnstableApi::class)
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                if (shuffleModeEnabled) reshuffle()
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
        currentPlayer.setShuffleOrder(
            DefaultShuffleOrder(currentPlayer.mediaItemCount, System.currentTimeMillis()),
        )
    }
}
