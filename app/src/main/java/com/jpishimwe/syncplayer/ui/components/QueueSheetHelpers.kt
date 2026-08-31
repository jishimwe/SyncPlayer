package com.jpishimwe.syncplayer.ui.components

import com.jpishimwe.syncplayer.model.QueueItem

// Pure helpers behind the queue header's "N UP NEXT - M MIN" line -- unit-tested in
// QueueSheetHelpersTest, so the sheet composable stays a thin renderer over them.

/** Summed track length of everything still ahead in the queue. A negative duration counts as 0. */
internal fun upNextTotalMillis(upNext: List<QueueItem>): Long =
    upNext.sumOf { it.song.duration.coerceAtLeast(0L) }

/** True when any up-next track reports no duration -- the total is then shown as `~M MIN`. */
internal fun upNextHasUnknownDuration(upNext: List<QueueItem>): Boolean =
    upNext.any { it.song.duration <= 0L }

/** Whole minutes, rounded to the nearest, never negative. */
internal fun queueMinutes(millis: Long): Int =
    ((millis.coerceAtLeast(0L) + 30_000L) / 60_000L).toInt()
