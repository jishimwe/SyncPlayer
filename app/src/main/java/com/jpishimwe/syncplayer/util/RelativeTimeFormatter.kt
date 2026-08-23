package com.jpishimwe.syncplayer.util

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

/**
 * Compact relative time for the library status line, e.g. "now", "5m", "2h", "3d".
 * Returns "never" for a null or non-positive timestamp. Does not tick — callers recompute this
 * on every recomposition triggered by a state emission or navigation, which is cheap enough that
 * a live ticker would cost more (battery, recomposition) than it's worth for a cosmetic value.
 */
fun formatRelativeTime(
    timestampMillis: Long?,
    nowMillis: Long = System.currentTimeMillis(),
): String {
    if (timestampMillis == null || timestampMillis <= 0L) return "never"

    val elapsed = (nowMillis - timestampMillis).coerceAtLeast(0L)
    return when {
        elapsed < MINUTE_MS -> "now"
        elapsed < HOUR_MS -> "${elapsed / MINUTE_MS}m"
        elapsed < DAY_MS -> "${elapsed / HOUR_MS}h"
        else -> "${elapsed / DAY_MS}d"
    }
}
