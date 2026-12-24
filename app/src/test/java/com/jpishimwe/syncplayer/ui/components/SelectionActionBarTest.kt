package com.jpishimwe.syncplayer.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SelectionActionBarTest {
    private val playlistBar =
        listOf(
            action("Play", SelectionPriority.PLAY),
            action("Play next", SelectionPriority.PLAY_NEXT),
            action("Add to queue", SelectionPriority.ADD_TO_QUEUE),
            action("Add to playlist", SelectionPriority.ADD_TO_PLAYLIST),
            action("Rate", SelectionPriority.RATE),
            action("Remove", SelectionPriority.REMOVE),
        )

    @Test
    fun `all six stay on the bar when each has its slot`() {
        assertEquals(playlistBar to emptyList<SelectionAction>(), split(600, 100))
    }

    @Test
    fun `one slot short, More takes a slot too and the two queue verbs move behind it`() {
        val (shown, hidden) = split(599, 100)

        assertEquals(listOf("Play", "Add to playlist", "Rate", "Remove"), shown.map { it.label })
        assertEquals(listOf("Play next", "Add to queue"), hidden.map { it.label })
    }

    @Test
    fun `Play and Rate are the last to give up their place`() {
        val (shown, hidden) = split(300, 100)

        assertEquals(listOf("Play", "Rate"), shown.map { it.label })
        assertEquals(4, hidden.size)
    }

    @Test
    fun `however narrow, one verb and More remain and nothing is lost`() {
        val (shown, hidden) = split(50, 100)

        assertEquals(listOf("Play"), shown.map { it.label })
        assertEquals(playlistBar.toSet(), (shown + hidden).toSet())
    }

    private fun split(
        barWidth: Int,
        minSlotWidth: Int,
    ) = splitForWidth(playlistBar, barWidth, minSlotWidth)

    private fun action(
        label: String,
        priority: Int,
    ) = SelectionAction(Icons.Default.Star, label, priority, onClick = {})
}
