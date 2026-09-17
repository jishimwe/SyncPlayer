package com.jpishimwe.syncplayer.data

/**
 * How many tracks still play after the current one, in **play** order.
 *
 * Not `queueSize - currentIndex - 1`. The queue is built in timeline order while Media3's shuffle
 * reorders auto-advance without touching the timeline, so timeline arithmetic answers a different
 * question -- and answered it wrongly often enough to hide the mini player's NEXT band mid-queue,
 * whenever the playhead sat on the last *timeline* item while a next track really existed.
 *
 * [nextIndexOf] is `Timeline.getNextWindowIndex(index, repeatMode, shuffleModeEnabled)`: the same
 * walk Media3 itself uses for a next-press, returning a negative index (`C.INDEX_UNSET`) where
 * there is no next item. Under `REPEAT_MODE_ALL` that walk never ends, so the count is capped at
 * `itemCount - 1` -- with the queue looping, "what is left" can only mean "everything but the
 * track playing now".
 *
 * `currentIndex` is -1 with nothing loaded, which must read as 0 rather than as the whole queue.
 */
internal fun upNextCountInPlayOrder(
    itemCount: Int,
    currentIndex: Int,
    nextIndexOf: (Int) -> Int,
): Int {
    if (itemCount <= 0 || currentIndex < 0) return 0
    val ceiling = itemCount - 1
    var count = 0
    var index = nextIndexOf(currentIndex)
    while (index >= 0 && count < ceiling) {
        count++
        index = nextIndexOf(index)
    }
    return count
}
