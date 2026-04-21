package com.jpishimwe.syncplayer.data.m3u

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class M3uParserTest {
    private fun parse(text: String): List<M3uEntry> =
        M3uParser.parse(ByteArrayInputStream(text.toByteArray(Charsets.UTF_8)))

    @Test
    fun `parses plain path-only m3u`() {
        val content =
            """
            /storage/emulated/0/Music/one.mp3
            /storage/emulated/0/Music/two.mp3
            """.trimIndent()
        val entries = parse(content)
        assertEquals(2, entries.size)
        assertEquals("/storage/emulated/0/Music/one.mp3", entries[0].path)
        assertNull(entries[0].title)
        assertNull(entries[0].durationSecs)
    }

    @Test
    fun `parses extended m3u with EXTINF`() {
        val content =
            """
            #EXTM3U
            #EXTINF:200,The Weeknd - Blinding Lights
            /storage/emulated/0/Music/blinding.mp3
            #EXTINF:167,Harry Styles - As It Was
            /storage/emulated/0/Music/as-it-was.mp3
            """.trimIndent()
        val entries = parse(content)
        assertEquals(2, entries.size)
        assertEquals(200, entries[0].durationSecs)
        assertEquals("The Weeknd - Blinding Lights", entries[0].title)
        assertEquals(167, entries[1].durationSecs)
        assertEquals("Harry Styles - As It Was", entries[1].title)
    }

    @Test
    fun `ignores blank lines and non-EXTINF comments`() {
        val content =
            """
            #EXTM3U

            # This is a comment
            #EXTINF:120,Song A

            /music/a.mp3

            /music/b.mp3
            """.trimIndent()
        val entries = parse(content)
        assertEquals(2, entries.size)
        assertEquals("/music/a.mp3", entries[0].path)
        assertEquals("Song A", entries[0].title)
        assertEquals(120, entries[0].durationSecs)
        // Second path has no preceding EXTINF
        assertNull(entries[1].title)
        assertNull(entries[1].durationSecs)
    }

    @Test
    fun `EXTINF without title still captures duration`() {
        val content =
            """
            #EXTM3U
            #EXTINF:45
            /music/short.mp3
            """.trimIndent()
        val entries = parse(content)
        assertEquals(1, entries.size)
        assertEquals(45, entries[0].durationSecs)
        assertNull(entries[0].title)
    }

    @Test
    fun `malformed EXTINF duration falls back to null`() {
        val content =
            """
            #EXTM3U
            #EXTINF:notanumber,Some title
            /music/x.mp3
            """.trimIndent()
        val entries = parse(content)
        assertEquals(1, entries.size)
        assertNull(entries[0].durationSecs)
        assertEquals("Some title", entries[0].title)
    }

    @Test
    fun `strips BOM from first line`() {
        val content = "\uFEFF#EXTM3U\n/music/one.mp3"
        val entries = parse(content)
        assertEquals(1, entries.size)
        assertEquals("/music/one.mp3", entries[0].path)
    }

    @Test
    fun `empty input returns empty list`() {
        assertTrue(parse("").isEmpty())
        assertTrue(parse("\n\n\n").isEmpty())
        assertTrue(parse("#EXTM3U\n").isEmpty())
    }

    @Test
    fun `write produces extended m3u with header and EXTINF lines`() {
        val entries =
            listOf(
                M3uEntry("/music/a.mp3", title = "Artist - A", durationSecs = 200),
                M3uEntry("/music/b.mp3", title = "Artist - B", durationSecs = 180),
            )
        val out = ByteArrayOutputStream()
        M3uParser.write(out, entries)
        val text = out.toString(Charsets.UTF_8.name())
        val lines = text.lines().filter { it.isNotEmpty() }
        assertEquals("#EXTM3U", lines[0])
        assertEquals("#EXTINF:200,Artist - A", lines[1])
        assertEquals("/music/a.mp3", lines[2])
        assertEquals("#EXTINF:180,Artist - B", lines[3])
        assertEquals("/music/b.mp3", lines[4])
    }

    @Test
    fun `write with null title falls back to filename`() {
        val entries = listOf(M3uEntry("/music/x/y/song.mp3", title = null, durationSecs = null))
        val out = ByteArrayOutputStream()
        M3uParser.write(out, entries)
        val text = out.toString(Charsets.UTF_8.name())
        assertTrue(text.contains("#EXTINF:-1,song.mp3"))
        assertTrue(text.contains("/music/x/y/song.mp3"))
    }

    @Test
    fun `write then parse round-trips entries`() {
        val entries =
            listOf(
                M3uEntry("Music/one.mp3", title = "One", durationSecs = 100),
                M3uEntry("Music/two.mp3", title = "Two", durationSecs = 200),
            )
        val out = ByteArrayOutputStream()
        M3uParser.write(out, entries)
        val parsed = M3uParser.parse(ByteArrayInputStream(out.toByteArray()))
        assertEquals(entries, parsed)
    }
}
