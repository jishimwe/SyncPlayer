package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** [ConflictResolver]'s library-hygiene arbitration (#93). */
class HygieneConflictResolverTest {
    @Test
    fun `a newer remote title override wins`() {
        val delta =
            ConflictResolver.resolveOverride(
                song(lastModified = 100L),
                localOverride = null,
                remote = FirestoreSongMetadata(lastModified = 200L, overrideTitle = "New Title"),
            )

        assertEquals("New Title", delta?.overrideTitle)
        assertEquals(200L, delta?.lastModified)
    }

    @Test
    fun `an older remote loses`() {
        val delta =
            ConflictResolver.resolveOverride(
                song(lastModified = 300L),
                localOverride = null,
                remote = FirestoreSongMetadata(lastModified = 200L, overrideTitle = "New Title"),
            )

        assertNull(delta)
    }

    @Test
    fun `a newer remote hide wins`() {
        val delta =
            ConflictResolver.resolveOverride(
                song(lastModified = 100L),
                localOverride = null,
                remote = FirestoreSongMetadata(lastModified = 200L, hiddenAt = 500L),
            )

        assertEquals(500L, delta?.hiddenAt)
    }

    private fun song(lastModified: Long) =
        Song(
            id = 1L,
            title = "Title",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 0L,
            duration = 200_000L,
            trackNumber = 1,
            year = 2020,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
            lastModified = lastModified,
        )
}
