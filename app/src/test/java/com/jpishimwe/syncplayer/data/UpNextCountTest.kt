package com.jpishimwe.syncplayer.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * The walk these exercise is `Timeline.getNextWindowIndex(index, repeatMode, shuffleModeEnabled)`,
 * stubbed here as a plain lambda so the counting is testable on the JVM without a player. -1 is
 * `C.INDEX_UNSET`: "no next item".
 */
class UpNextCountTest {
    /** Sequential play: 0 -> 1 -> 2 ... and off the end. */
    private fun inOrder(itemCount: Int): (Int) -> Int =
        { index -> if (index + 1 < itemCount) index + 1 else -1 }

    /** The same queue looping, which is what `REPEAT_MODE_ALL` does to the walk. */
    private fun looping(itemCount: Int): (Int) -> Int = { index -> (index + 1) % itemCount }

    @Test
    fun `counts the tracks after the current one in order`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 5,
                currentIndex = 2,
                nextIndexOf = inOrder(5),
            )
        assertEquals(2, count)
    }

    @Test
    fun `is 0 on the last track`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 5,
                currentIndex = 4,
                nextIndexOf = inOrder(5),
            )
        assertEquals(0, count)
    }

    @Test
    fun `is 0 with nothing loaded`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 10,
                currentIndex = -1,
                nextIndexOf = inOrder(10),
            )
        assertEquals(0, count)
    }

    @Test
    fun `is 0 on an empty queue`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 0,
                currentIndex = 0,
                nextIndexOf = inOrder(0),
            )
        assertEquals(0, count)
    }

    /**
     * The defect this function exists for. Shuffle puts the last TIMELINE item in the middle of the
     * play order, where timeline arithmetic reports 0 left and the NEXT band disappears mid-queue.
     * Play order here is 0 -> 4 -> 1 -> 3 -> 2, and the current item is timeline index 4.
     */
    @Test
    fun `counts play order, not timeline order, under shuffle`() {
        val shuffled = mapOf(0 to 4, 4 to 1, 1 to 3, 3 to 2, 2 to -1)
        val count =
            upNextCountInPlayOrder(
                itemCount = 5,
                currentIndex = 4,
                nextIndexOf = { shuffled.getValue(it) },
            )
        assertEquals(3, count)
    }

    /** Under repeat-all the walk never ends, so the count is everything but the current track. */
    @Test
    fun `is the queue minus the current track under repeat-all`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 12,
                currentIndex = 0,
                nextIndexOf = looping(12),
            )
        assertEquals(11, count)
    }

    @Test
    fun `reads the same under repeat-all from the last timeline index`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 12,
                currentIndex = 11,
                nextIndexOf = looping(12),
            )
        assertEquals(11, count)
    }

    /** A single-track queue loops onto itself: nothing follows it. */
    @Test
    fun `is 0 for a one-track queue under repeat-all`() {
        val count =
            upNextCountInPlayOrder(
                itemCount = 1,
                currentIndex = 0,
                nextIndexOf = looping(1),
            )
        assertEquals(0, count)
    }
}
