package com.jpishimwe.syncplayer.ui.selection

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SelectionStateTest {
    @Test
    fun `an empty selection is not select mode`() {
        val state = SelectionState<Long>()

        assertFalse(state.isActive)
        assertEquals(0, state.count)
    }

    @Test
    fun `ticking a row enters select mode and un-ticking the last one leaves it`() {
        val state = SelectionState<Long>()

        state.select(7L)
        assertTrue(state.isActive)

        state.toggle(7L)
        assertFalse(state.isActive)
    }

    @Test
    fun `toggle flips one key and leaves the others`() {
        val state = SelectionState(listOf(1L, 2L))

        state.toggle(2L)
        state.toggle(3L)

        assertEquals(setOf(1L, 3L), state.selected)
    }

    @Test
    fun `select all ticks exactly the keys given, including ones not visible`() {
        val state = SelectionState(listOf(99L))

        state.selectAll(listOf(1L, 2L, 3L))

        assertEquals(setOf(1L, 2L, 3L), state.selected)
        assertEquals(3, state.count)
    }

    @Test
    fun `clear leaves select mode`() {
        val state = SelectionState(listOf(1L, 2L))

        state.clear()

        assertFalse(state.isActive)
    }

    @Test
    fun `retainOnly drops the ticks of rows that are gone`() {
        val state = SelectionState(listOf(1L, 2L, 3L))

        state.retainOnly(listOf(2L, 3L, 4L))

        assertEquals(setOf(2L, 3L), state.selected)
    }

    @Test
    fun `queue items key on id so two copies of one song tick separately`() {
        val state = SelectionState<String>()

        state.select("queue-item-a")

        assertTrue(state.isSelected("queue-item-a"))
        assertFalse(state.isSelected("queue-item-b"))
    }
}
