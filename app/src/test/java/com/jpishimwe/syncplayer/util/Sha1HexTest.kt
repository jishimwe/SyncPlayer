package com.jpishimwe.syncplayer.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class Sha1HexTest {
    @Test
    fun `sha1Hex produces stable 40-character hex string`() {
        val result = sha1Hex("(여자)아이들")
        assertEquals(40, result.length)
        assertEquals(result, sha1Hex("(여자)아이들"))
    }

    @Test
    fun `sha1Hex handles special characters and paths`() {
        val result = sha1Hex("Artist/Name#1[Test]")
        assertEquals(40, result.length)
    }
}
