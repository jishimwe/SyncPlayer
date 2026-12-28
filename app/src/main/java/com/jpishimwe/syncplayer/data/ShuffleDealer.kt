package com.jpishimwe.syncplayer.data

import androidx.media3.common.C
import androidx.media3.common.Player
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.random.Random

/**
 * Deals shuffle orders, and hands the app's dealt order to the service that applies it (#164).
 *
 * The app has to know the order *before* the service applies it. A `MediaController` answers a
 * queue replacement at once from a masking timeline in **identity** order, and the service's real
 * order reaches the controller ~300ms later (measured on device 2026-09-27: 1,330 items cross the
 * process boundary twice). Until then the NEXT band and count were computed from the placeholder:
 * 178 queued, then 1,329. So the repository deals the order here, shows it straight away, and
 * `ShuffleReshuffler` [take]s this same order when the player reports the change.
 *
 * This works because `PlaybackService` runs in the app's process -- it is an in-memory hand-off,
 * both sides on the main thread. A path the app did not start (a widget restore, Android Auto,
 * playback resumption) finds nothing prepared, or one that does not fit, and gets a fresh deal. If
 * an unused order happens to fit, it gets that one, which is as random as a fresh one.
 */
@Singleton
class ShuffleDealer(
    private val random: Random,
) {
    @Inject
    constructor() : this(Random.Default)

    private var prepared: IntArray? = null

    /** App side: deal the order for a run starting at [currentIndex]; kept for the service. */
    fun deal(
        count: Int,
        currentIndex: Int,
    ): IntArray = currentFirstOrder(count, currentIndex, random).also { prepared = it }

    /**
     * Service side: the prepared order if it fits this queue and track, else a fresh one. An order
     * that does not fit is kept, because its queue may still be on the way: a song tapped while the
     * app restores a shuffled queue is dealt for before the service has shuffled the restored one.
     */
    fun take(
        count: Int,
        currentIndex: Int,
    ): IntArray {
        val order = prepared
        if (order == null || order.size != count || order.firstOrNull() != currentIndex) {
            return currentFirstOrder(count, currentIndex, random)
        }
        prepared = null
        return order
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

/**
 * Navigates a dealt order the way `Timeline.getNextWindowIndex` / `getPreviousWindowIndex` navigate
 * a shuffled timeline: `REPEAT_MODE_ALL` wraps, anything else stops at the ends with
 * [C.INDEX_UNSET]. Callers map `REPEAT_MODE_ONE` to `OFF` first, as Media3's navigation does.
 */
internal class PlayOrder(
    private val order: IntArray,
) {
    /** `positions[index]` is where track `index` sits in [order]. */
    private val positions = IntArray(order.size)

    init {
        order.forEachIndexed { position, index -> positions[index] = position }
    }

    val size: Int get() = order.size

    /** The track the run starts at -- the current one, for every order [ShuffleDealer] deals. */
    val first: Int get() = order.firstOrNull() ?: C.INDEX_UNSET

    fun next(
        index: Int,
        repeatMode: Int,
    ): Int = step(index, repeatMode, +1)

    fun previous(
        index: Int,
        repeatMode: Int,
    ): Int = step(index, repeatMode, -1)

    private fun step(
        index: Int,
        repeatMode: Int,
        by: Int,
    ): Int {
        if (index !in positions.indices) return C.INDEX_UNSET
        val position = positions[index] + by
        return when {
            position in order.indices -> order[position]
            repeatMode == Player.REPEAT_MODE_ALL -> order[position.mod(order.size)]
            else -> C.INDEX_UNSET
        }
    }
}
