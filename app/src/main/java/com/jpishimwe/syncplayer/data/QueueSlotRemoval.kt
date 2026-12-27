package com.jpishimwe.syncplayer.data

import androidx.media3.common.C
import androidx.media3.common.Player

/**
 * Removes the items at [indices], with one player call per run of neighbours: each call makes a new
 * timeline on both sides of the session.
 *
 * The playing item goes last, on its own, so that playback moves at most once, and never onto an
 * item that is about to go.
 *
 * Under Repeat One, playback is moved to the following item before the playing one is removed.
 * Media3 looks for a removed item's successor with the current repeat mode, which here is the
 * removed item itself, so it would end playback at the top of the queue (#274). Not once playback
 * has ended: a seek wakes an ended player, and the next song would start by itself.
 */
internal fun Player.removeSlots(indices: Set<Int>) {
    val current = currentMediaItemIndex
    // Before any removal: a MediaController answers one with a placeholder timeline that has lost
    // the shuffle order.
    val following =
        if (
            current in indices &&
            repeatMode == Player.REPEAT_MODE_ONE &&
            playbackState != Player.STATE_ENDED
        ) {
            followingSlotOutside(indices)
        } else {
            C.INDEX_UNSET
        }

    val runs = mutableListOf<IntRange>()
    indices.filter { it != current }.sorted().forEach { index ->
        val run = runs.lastOrNull()
        if (run != null && run.last == index - 1) {
            runs[runs.lastIndex] = run.first..index
        } else {
            runs.add(index..index)
        }
    }
    // From the end, so that the earlier runs keep their indices.
    runs.asReversed().forEach { removeMediaItems(it.first, it.last + 1) }

    if (current !in indices) return
    if (following != C.INDEX_UNSET) {
        // The playing item is still there, so it does not count as removed yet.
        seekToDefaultPosition(following - indices.count { it < following && it != current })
    }
    removeMediaItem(current - indices.count { it < current })
}

/**
 * The first item after the playing one, in play order, that is not in [indices], or
 * [C.INDEX_UNSET]. Repeat One is walked as off, the way a next-press treats it. For the ~300ms a
 * MediaController still holds a placeholder timeline after an earlier change, that is list order.
 */
private fun Player.followingSlotOutside(indices: Set<Int>): Int {
    val timeline = currentTimeline
    var index = currentMediaItemIndex
    do {
        index = timeline.getNextWindowIndex(index, Player.REPEAT_MODE_OFF, shuffleModeEnabled)
    } while (index != C.INDEX_UNSET && index in indices)
    return index
}
