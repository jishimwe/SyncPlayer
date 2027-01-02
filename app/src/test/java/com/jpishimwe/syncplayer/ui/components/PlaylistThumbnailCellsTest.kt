package com.jpishimwe.syncplayer.ui.components

import com.jpishimwe.syncplayer.ui.playlists.assignCoversToCells
import com.jpishimwe.syncplayer.ui.playlists.collageCells
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlaylistThumbnailCellsTest {
    @Test
    fun `one to three covers take the same cells as the playlist page`() {
        (1..3).forEach { assertEquals(collageCells(it), thumbnailCells(it)) }
    }

    @Test
    fun `four covers are equal quarters, in reading order`() {
        val cells = thumbnailCells(4)

        assertEquals(
            listOf(0f to 0f, 0.5f to 0f, 0f to 0.5f, 0.5f to 0.5f),
            cells.map { it.x to it.y },
        )
        assertEquals(setOf(0.5f to 0.5f), cells.map { it.w to it.h }.toSet())
        val covers = listOf("a", "b", "c", "d")
        assertEquals(covers, assignCoversToCells(covers, cells))
    }
}
