package com.jpishimwe.syncplayer.util

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The in-memory half of the library filter. It has to agree with `SongDao.searchSongs`, or the
 * same query would mean different things on the Songs tab and on Faves.
 */
class SongFilterTest {
    private val song =
        Song(
            id = 1,
            title = "Bohemian Rhapsody",
            artist = "Queen",
            albumArtist = "Various Artists",
            album = "A Night at the Opera",
            albumId = 1,
            duration = 354000,
            trackNumber = 11,
            year = 1975,
            dateAdded = 0,
            contentUri = null,
            albumArtUri = null,
        )

    @Test
    fun `a blank query matches everything`() {
        assertTrue(song.matchesFilter(""))
        assertTrue(song.matchesFilter("   "))
    }

    @Test
    fun `matches on title, artist or album`() {
        assertTrue(song.matchesFilter("Bohemian"))
        assertTrue(song.matchesFilter("Queen"))
        assertTrue(song.matchesFilter("Opera"))
    }

    @Test
    fun `matches a substring anywhere, not just a prefix`() {
        // The SQL is LIKE '%q%' at both ends, so an interior match counts.
        assertTrue(song.matchesFilter("hemian"))
        assertTrue(song.matchesFilter("ight at"))
    }

    @Test
    fun `matching ignores case, as SQLite LIKE does for ASCII`() {
        assertTrue(song.matchesFilter("QUEEN"))
        assertTrue(song.matchesFilter("bohemian rhapsody"))
    }

    @Test
    fun `does not match on fields the SQL query leaves out`() {
        // searchSongs covers title, artist and album only. albumArtist is a separate column it
        // does not touch, so matching on it here would make Faves find rows Songs cannot.
        assertFalse(song.matchesFilter("Various"))
        assertFalse(song.matchesFilter("1975"))
    }

    @Test
    fun `percent, underscore and backslash are plain text, as in the escaped SQL`() {
        assertFalse(song.matchesFilter("%"))
        assertFalse(song.matchesFilter("Que_n"))
        assertTrue(song.copy(title = """100% a_b c\d""").matchesFilter("""% a_b c\"""))
    }

    @Test
    fun `no match is no match`() {
        assertFalse(song.matchesFilter("Beatles"))
    }
}
