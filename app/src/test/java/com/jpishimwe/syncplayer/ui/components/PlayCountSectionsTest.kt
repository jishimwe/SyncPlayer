package com.jpishimwe.syncplayer.ui.components

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PlayCountSectionsTest {
    private fun song(
        id: Long,
        plays: Int,
    ) = Song(
        id = id,
        title = "T$id",
        artist = "A",
        albumArtist = "A",
        album = "Al",
        albumId = 1L,
        duration = 1_000L * id,
        trackNumber = 1,
        year = 2020,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
        playCount = plays,
    )

    private fun sections(songs: List<Song>) = playCountSections(songs, "Played", "Never played")

    @Test
    fun `an empty list has no sections`() {
        assertEquals(emptyList<SongSection>(), sections(emptyList()))
    }

    @Test
    fun `a library with no plays is one Never played section, not an empty Played header`() {
        val result = sections(listOf(song(1, 0), song(2, 0), song(3, 0)))

        assertEquals(listOf(SongSection("plays_0", "Never played", 0, 3)), result)
    }

    @Test
    fun `a list sorted by plays splits into Played then Never played`() {
        val result = sections(listOf(song(1, 4), song(2, 2), song(3, 0), song(4, 0)))

        assertEquals(
            listOf(
                SongSection("plays_0", "Played", 0, 2),
                SongSection("plays_2", "Never played", 2, 2),
            ),
            result,
        )
    }

    @Test
    fun `every song played is one Played section`() {
        assertEquals(
            listOf(SongSection("plays_0", "Played", 0, 2)),
            sections(listOf(song(1, 3), song(2, 1))),
        )
    }

    @Test
    fun `sections tile the list`() {
        val songs = listOf(song(1, 9), song(2, 0), song(3, 5), song(4, 0))
        val result = sections(songs)

        assertEquals(songs.size, result.sumOf { it.size })
        assertEquals(0, result.first().startIndex)
    }

    @Test
    fun `the figure is the count when played and the duration when never played`() {
        assertEquals(RowFigure.Plays(4), playCountFigure(song(1, 4)))
        assertEquals(RowFigure.Duration(2_000L), playCountFigure(song(2, 0)))
    }
}
