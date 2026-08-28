package com.jpishimwe.syncplayer.ui.playlists

import kotlin.random.Random

/**
 * One scheduled flip: which cell turns, what cover it turns to, and how long to wait before asking
 * for the next one.
 */
internal data class FlipPlan(
    val cellIndex: Int,
    val incomingCover: String,
    val nextDelayMillis: Long,
)

/**
 * Picks one cell, one incoming cover and one interval at a time for the Living Collage's flips.
 *
 * Seeded with `playlistId` -- a stable Room `autoGenerate` primary key -- so the same playlist
 * always produces the same flip sequence. That determinism is what keeps a screenshot harness from
 * being flaky and is why the randomness lives in this pure class rather than inside a composable.
 *
 * The drawing gives two tiles the same keyframe and calls it a stagger; its own annotation asks for
 * "one tile at a time, ~one every 4-6s". This follows the annotation: [next] returns a single
 * [FlipPlan], and the render loop runs exactly one flip at a time.
 */
internal class CollageFlipScheduler(
    seed: Long,
) {
    private val random = Random(seed)

    /**
     * The next flip, or `null` when there is nothing to schedule -- no [eligible] cell (the seam is
     * pinned and every flipper is behind the panel) or an empty [pool] (no off-screen cover to turn
     * to). The caller uses `null` to stall the loop rather than special-casing either condition.
     */
    fun next(
        eligible: List<Int>,
        pool: List<String>,
    ): FlipPlan? {
        if (eligible.isEmpty() || pool.isEmpty()) return null
        val cellIndex = eligible[random.nextInt(eligible.size)]
        val incomingCover = pool[random.nextInt(pool.size)]
        val nextDelay = random.nextLong(FLIP_INTERVAL_MIN_MS, FLIP_INTERVAL_MAX_MS + 1)
        return FlipPlan(cellIndex, incomingCover, nextDelay)
    }

    companion object {
        const val FLIP_INTERVAL_MIN_MS = 4_000L
        const val FLIP_INTERVAL_MAX_MS = 6_000L
    }
}
