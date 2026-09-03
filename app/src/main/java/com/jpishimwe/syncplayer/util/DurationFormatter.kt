package com.jpishimwe.syncplayer.util

import java.util.Locale

// The single home for turning a millisecond duration into a label. Three shapes, one per job:
//
//  - formatDuration      — a clock reading, "m:ss" under an hour and "h:mm:ss" at or above one.
//                          Track durations, the current seek position, a running total.
//  - formatRemainingTime — the seek bar's right-hand label, a negative clock counting down to the
//                          end of the track, e.g. "-1:44".
//  - formatTotalDuration — a coarse "how long is this" figure, "Xh Ym" or "Ym", for a playlist
//                          whose total can run to hours and where seconds would be noise.

/** `m:ss` (< 1 h) or `h:mm:ss` (>= 1 h). Examples: 185_000 ms -> "3:05", 3_735_000 ms -> "1:02:15". */
fun formatDuration(ms: Long): String {
    val totalSeconds = ms / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60

    return if (hours > 0) {
        "$hours:${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}"
    } else {
        "$minutes:${seconds.toString().padStart(2, '0')}"
    }
}

/**
 * Time remaining until the track ends, e.g. "-1:44" (or "-1:02:03" past an hour). Guarded against
 * `duration == 0` the same way [progressFraction]-style helpers are, so a not-yet-loaded track
 * reads "-0:00" rather than crashing.
 */
fun formatRemainingTime(
    currentPosition: Long,
    duration: Long,
): String {
    val safeDuration = duration.coerceAtLeast(1L)
    val remainingMs = (safeDuration - currentPosition).coerceIn(0L, safeDuration)
    val totalSeconds = remainingMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "-%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "-%d:%02d", minutes, seconds)
    }
}

/**
 * A total duration as "Xh Ym" or, under an hour, "Ym". Used for playlist totals, where an album's
 * `%2$d min` tail is too fine — a playlist can run to hours.
 *
 * Examples: 2_940_000 ms -> "49m", 4_200_000 ms -> "1h 10m".
 */
fun formatTotalDuration(totalMs: Long): String {
    val totalSeconds = totalMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}
