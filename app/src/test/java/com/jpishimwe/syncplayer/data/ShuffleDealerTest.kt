package com.jpishimwe.syncplayer.data

import androidx.media3.common.C
import androidx.media3.common.Player
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test
import kotlin.random.Random

class ShuffleDealerTest {
    @Test
    fun `currentFirstOrder is a permutation that leads with the current index`() {
        val order = currentFirstOrder(count = 100, currentIndex = 42, random = Random(7))

        assertEquals(42, order.first())
        assertEquals((0 until 100).toList(), order.sorted())
    }

    @Test
    fun `currentFirstOrder with nothing current is a plain permutation`() {
        val order = currentFirstOrder(count = 10, currentIndex = -1, random = Random(7))

        assertEquals((0 until 10).toList(), order.sorted())
    }

    @Test
    fun `take hands the service the order the app dealt`() {
        val dealer = ShuffleDealer(Random(1))
        val dealt = dealer.deal(count = 20, currentIndex = 4)

        assertArrayEquals(dealt, dealer.take(count = 20, currentIndex = 4))
    }

    @Test
    fun `take is one-shot -- a second take deals afresh`() {
        val dealer = ShuffleDealer(Random(1))
        val dealt = dealer.deal(count = 20, currentIndex = 4)
        dealer.take(count = 20, currentIndex = 4)

        val second = dealer.take(count = 20, currentIndex = 4)

        assertNotSame(dealt, second)
        assertEquals(4, second.first())
    }

    /**
     * A song tapped while the app restores a shuffled queue: both orders are dealt before the
     * service runs its first command, and it still turns shuffle on for the restored queue first.
     */
    @Test
    fun `an order that does not fit yet is kept for the queue it was dealt for`() {
        val dealer = ShuffleDealer(Random(1))
        dealer.deal(count = 20, currentIndex = 4)
        val shown = dealer.deal(count = 12, currentIndex = 5)

        dealer.take(count = 20, currentIndex = 4)

        assertArrayEquals(shown, dealer.take(count = 12, currentIndex = 5))
    }

    @Test
    fun `take deals afresh when the prepared order no longer fits`() {
        val dealer = ShuffleDealer(Random(1))
        dealer.deal(count = 20, currentIndex = 4)

        val order = dealer.take(count = 21, currentIndex = 7)

        assertEquals(21, order.size)
        assertEquals(7, order.first())
    }

    @Test
    fun `PlayOrder walks the dealt order and stops at its ends`() {
        val order = PlayOrder(intArrayOf(2, 0, 3, 1))

        assertEquals(0, order.next(2, Player.REPEAT_MODE_OFF))
        assertEquals(1, order.next(3, Player.REPEAT_MODE_OFF))
        assertEquals(C.INDEX_UNSET, order.next(1, Player.REPEAT_MODE_OFF))
        assertEquals(C.INDEX_UNSET, order.previous(2, Player.REPEAT_MODE_OFF))
        assertEquals(3, order.previous(1, Player.REPEAT_MODE_OFF))
    }

    @Test
    fun `PlayOrder wraps under repeat all`() {
        val order = PlayOrder(intArrayOf(2, 0, 3, 1))

        assertEquals(2, order.next(1, Player.REPEAT_MODE_ALL))
        assertEquals(1, order.previous(2, Player.REPEAT_MODE_ALL))
    }

    @Test
    fun `a current-first order counts every other track as up next`() {
        val order =
            PlayOrder(currentFirstOrder(count = 1330, currentIndex = 1151, random = Random(5)))

        val count =
            upNextCountInPlayOrder(1330, 1151) { order.next(it, Player.REPEAT_MODE_OFF) }

        assertEquals(1329, count)
    }
}
