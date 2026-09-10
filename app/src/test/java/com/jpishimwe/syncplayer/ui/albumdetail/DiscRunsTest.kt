package com.jpishimwe.syncplayer.ui.albumdetail

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

@DisplayName("discRuns")
class DiscRunsTest {
    @Test
    fun `empty tracklist yields no runs`() {
        assertEquals(emptyList<DiscRun>(), emptyList<Song>().discRuns())
    }

    // The overwhelming majority, and the case the whole change has to leave alone: an empty run
    // list is what selects AlbumTrackList's flat branch, so this assertion is what keeps a
    // single-disc album on the code path that shipped before #123.
    @Test
    fun `single disc yields no runs`() {
        assertEquals(emptyList<DiscRun>(), songsOn(1, 1, 1, 1).discRuns())
    }

    @Test
    fun `two discs yield one run each`() {
        assertEquals(
            listOf(DiscRun(1, 0, 3), DiscRun(2, 3, 2)),
            songsOn(1, 1, 1, 2, 2).discRuns(),
        )
    }

    // Mr. Morale, the album in issue #123: 9 + 9 + a one-track bonus disc.
    @Test
    fun `a single-track third disc still gets its own run`() {
        assertEquals(
            listOf(DiscRun(1, 0, 2), DiscRun(2, 2, 2), DiscRun(3, 4, 1)),
            songsOn(1, 1, 2, 2, 3).discRuns(),
        )
    }

    // The device carries an album whose MediaStore TRACK values reach 4001.
    @Test
    fun `four discs yield four runs that tile the list`() {
        val runs = songsOn(1, 1, 2, 2, 3, 3, 4, 4).discRuns()

        assertEquals(4, runs.size)
        assertEquals(0, runs.first().startIndex)
        assertEquals(8, runs.sumOf { it.size })
        runs.zipWithNext { a, b -> assertEquals(a.startIndex + a.size, b.startIndex) }
    }

    // getSongsByAlbum orders by (disc, trackNumber), so this should not arise. It is asserted
    // because a scan and a groupBy differ here and only the scan stays consistent with the list:
    // three runs preserve the order rows are drawn in, where grouping would stitch the two
    // disc-1 stretches together and every index after the seam would address the wrong song.
    @Test
    fun `a disc that recurs after another yields separate runs`() {
        assertEquals(
            listOf(DiscRun(1, 0, 1), DiscRun(2, 1, 1), DiscRun(1, 2, 1)),
            songsOn(1, 2, 1).discRuns(),
        )
    }

    @Test
    fun `runs address the songs actually at those positions`() {
        val songs = songsOn(1, 1, 2)
        val runs = songs.discRuns()

        val second = runs[1]
        assertEquals(2, songs[second.startIndex].disc)
    }

    private fun songsOn(vararg discs: Int): List<Song> =
        discs.mapIndexed { index, disc ->
            Song(
                id = index.toLong(),
                title = "Track $index",
                artist = "Artist",
                albumArtist = "Artist",
                album = "Album",
                albumId = 1,
                duration = 200_000,
                trackNumber = index + 1,
                disc = disc,
                year = 2024,
                dateAdded = 1000L,
                contentUri = null,
                albumArtUri = null,
            )
        }
}
