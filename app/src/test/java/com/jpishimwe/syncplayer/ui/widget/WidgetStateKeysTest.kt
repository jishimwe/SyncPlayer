package com.jpishimwe.syncplayer.ui.widget

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WidgetStateKeysTest {
    @Test
    fun `key names are stable and distinct`() {
        val keys =
            listOf(
                WidgetStateKeys.TITLE,
                WidgetStateKeys.ARTIST,
                WidgetStateKeys.ALBUM,
                WidgetStateKeys.ALBUM_ART_URI,
                WidgetStateKeys.IS_PLAYING,
            )
        val names = keys.map { it.name }
        assertEquals(names.size, names.toSet().size, "All widget state keys must have unique names")
    }
}
