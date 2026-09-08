package com.jpishimwe.syncplayer.model

import com.jpishimwe.syncplayer.data.sync.SongFingerprint
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/**
 * The re-link match key (#91). Its whole job is to be *more* discriminating than
 * [SongFingerprint], which by its own documentation collides on identical tags at the same
 * duration bucket -- exactly what tag-duplicates and re-rips look like.
 */
class SongRelinkKeyTest {
    @Test
    fun `key combines fingerprint and lowercased filename`() {
        val song = base(displayName = "Track01.MP3")
        val fingerprint = SongFingerprint.compute("Title", "Artist", "Album", 200_000)

        assertEquals("$fingerprint|track01.mp3", song.relinkKey())
    }

    @Test
    fun `identical tags with different filenames produce different keys`() {
        // The reason for the filename half: these two share a fingerprint exactly, so on
        // fingerprint alone every such pair would suppress a re-link as ambiguous.
        val a = base(displayName = "disc1-01.mp3")
        val b = base(displayName = "disc2-01.mp3")

        assertNotEquals(a.relinkKey(), b.relinkKey())
        assertEquals(
            SongFingerprint.compute("Title", "Artist", "Album", 200_000),
            SongFingerprint.compute("Title", "Artist", "Album", 200_000),
        )
    }

    @Test
    fun `identical tags and filenames produce the same key`() {
        // A move keeps the filename, which is what makes the re-link possible at all.
        assertEquals(base(id = 1).relinkKey(), base(id = 2).relinkKey())
    }

    @Test
    fun `blank displayName falls back to the fingerprint alone`() {
        // Rows stored before the v10 migration backfill to "". They can still re-link, and the
        // strict 1:1 rule keeps that safe: an ambiguity yields no re-link, not a wrong one.
        val preMigration = base(displayName = "")
        val fingerprint = SongFingerprint.compute("Title", "Artist", "Album", 200_000)

        assertEquals(fingerprint, preMigration.relinkKey())
    }

    @Test
    fun `different tags produce different keys even with the same filename`() {
        val a = base(displayName = "01.mp3")
        val b = base(displayName = "01.mp3").copy(title = "Different")

        assertNotEquals(a.relinkKey(), b.relinkKey())
    }

    private fun base(
        id: Long = 1,
        displayName: String = "track.mp3",
    ) = Song(
        id = id,
        title = "Title",
        artist = "Artist",
        albumArtist = "Album Artist",
        album = "Album",
        albumId = 7,
        duration = 200_000,
        trackNumber = 3,
        year = 2024,
        dateAdded = 1_000,
        contentUri = "content://media/external/audio/media/$id",
        albumArtUri = null,
        displayName = displayName,
    )
}
