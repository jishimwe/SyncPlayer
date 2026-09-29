package com.jpishimwe.syncplayer.service

import com.jpishimwe.syncplayer.model.AlbumKey
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** An Android Auto album node id round-trips its [AlbumKey] whatever the tags hold (#129). */
class AlbumNodeTest {
    private fun roundTrip(key: AlbumKey) = AlbumNode.decode(AlbumNode.encode(key))

    @Test
    fun `a plain key round-trips`() {
        val key = AlbumKey("Thriller", "Michael Jackson")
        assertEquals(AlbumNode.Keyed(key), roundTrip(key))
    }

    @Test
    fun `a slash inside either half does not split the key`() {
        val key = AlbumKey("Back in Black / Live", "AC/DC")
        assertEquals(AlbumNode.Keyed(key), roundTrip(key))
    }

    @Test
    fun `non-Latin and reserved characters round-trip`() {
        val key = AlbumKey("I feel + 100% 여름", "(여자)아이들")
        assertEquals(AlbumNode.Keyed(key), roundTrip(key))
    }

    @Test
    fun `an empty album artist round-trips`() {
        val key = AlbumKey("Untitled", "")
        assertEquals(AlbumNode.Keyed(key), roundTrip(key))
    }

    @Test
    fun `a bare albumId decodes as a legacy node`() {
        assertEquals(AlbumNode.Legacy(123L), AlbumNode.decode("123"))
    }

    @Test
    fun `a body that is neither form is null`() {
        assertNull(AlbumNode.decode("not-a-key"))
    }
}
