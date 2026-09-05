package com.jpishimwe.syncplayer.ui.components

// ── Pure helpers — unit-tested in MiniPlayerTest ──────────────────────────────
// Split out of MiniPlayer.kt (issue #37) along the seam the queue rebuild used:
// composable / sections / helpers.

/** `currentPosition / duration`, guarded against `duration == 0` (division by zero / NaN). */
internal fun progressFraction(
    currentPosition: Long,
    duration: Long,
): Float {
    val safeDuration = duration.coerceAtLeast(1L)
    return (currentPosition.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
}

/**
 * Songs remaining in the queue after the current one. `currentQueueIndex` defaults to -1
 * (nothing loaded yet), which must read as 0 — not `queueSize` — so the segment is omitted
 * rather than showing one too many.
 */
internal fun upNextCount(
    queueSize: Int,
    currentQueueIndex: Int,
): Int {
    if (currentQueueIndex < 0) return 0
    return (queueSize - currentQueueIndex - 1).coerceAtLeast(0)
}

/**
 * Combines the remaining time with the up-next count, omitting the segment entirely at 0.
 *
 * DF1 no longer calls this: the queue count moved out of the NOW meta and into the NEXT band's
 * own `N QUEUED`, leaving the meta as the bare remaining time. The helper and its tests are kept
 * deliberately -- the combined line is what the bar falls back to if the NEXT band is ever cut,
 * and the mini-player plan asks for it to survive the spike rather than be re-derived later.
 */
internal fun buildMiniPlayerSecondLine(
    remainingTime: String,
    upNextCount: Int,
    upNextText: String,
): String =
    if (upNextCount > 0) {
        "$remainingTime · $upNextText"
    } else {
        remainingTime
    }
