package com.jpishimwe.syncplayer.ui.songdetails

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SongFactTest {
    private val full =
        Song(
            id = 1L,
            title = "Lyla",
            artist = "Oasis",
            albumArtist = "Oasis",
            album = "Hits",
            albumId = 1L,
            duration = 185_000L,
            trackNumber = 3,
            year = 2005,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
            displayName = "03 Lyla.mp3",
            playCount = 4,
            lastPlayed = 1_000L,
        )

    @Test
    fun `a complete song lists every fact in the decided order`() {
        assertEquals(
            listOf(
                SongFact.Album("Hits"),
                SongFact.Artist("Oasis"),
                SongFact.Year(2005),
                SongFact.TrackNumber(3),
                SongFact.Length(185_000L),
                SongFact.PlayCount(4),
                SongFact.LastPlayed(1_000L),
                SongFact.FileName("03 Lyla.mp3"),
            ),
            songFacts(full),
        )
    }

    @Test
    fun `missing values are left out, and artist and plays are kept to be worded`() {
        val bare =
            full.copy(
                artist = "<unknown>",
                album = " ",
                duration = 0L,
                trackNumber = 0,
                year = 0,
                displayName = "",
                playCount = 0,
                lastPlayed = 0L,
            )

        assertEquals(listOf(SongFact.Artist(null), SongFact.PlayCount(0)), songFacts(bare))
    }

    @Test
    fun `placeholder and blank tags never come through raw`() {
        assertEquals(SongFact.Artist(null), songFacts(full.copy(artist = ""))[1])
        assertEquals(SongFact.Artist("Oasis"), songFacts(full.copy(album = "<unknown>")).first())
    }

    @Test
    fun `a play count without a known date shows no date`() {
        val facts = songFacts(full.copy(lastPlayed = 0L))

        assertEquals(emptyList<SongFact>(), facts.filterIsInstance<SongFact.LastPlayed>())
    }
}
