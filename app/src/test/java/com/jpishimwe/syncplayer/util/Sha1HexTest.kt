package com.jpishimwe.syncplayer.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class Sha1HexTest {
    @Test
    fun `sha1Hex produces a stable 40-character hex string`() {
        val result = sha1Hex("(여자)아이들")
        assertEquals(40, result.length)
        assertEquals(result, sha1Hex("(여자)아이들"))
    }

    @Test
    fun `sha1Hex output is a legal document id whatever the input holds`() {
        assertTrue(sha1Hex("Artist/Name#1[Test].x").matches(Regex("[0-9a-f]{40}")))
    }
}
