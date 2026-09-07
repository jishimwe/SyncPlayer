package com.jpishimwe.syncplayer.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The "unchanged" branch of the reconcile diff (#92) is only as correct as this comparison. A
 * provider column missing from [audioMetadataEquals] means that column's changes are silently
 * never persisted -- forever, since `insertAllIgnore` skips the row too. Hence a case per column
 * rather than a single happy-path assertion.
 */
class SongAudioMetadataEqualsTest {
    @Test
    fun `equal when all thirteen provider columns match`() {
        assertTrue(base().audioMetadataEquals(base()))
    }

    @Test
    fun `ignores playCount rating lastPlayed and lastModified`() {
        // A scanned Song always carries the data-class defaults for these, so comparing them
        // would make every row look changed and defeat the entire optimisation.
        val stored =
            base().copy(
                playCount = 42,
                rating = 5,
                lastPlayed = 999_999,
                lastModified = 123_456,
            )

        assertTrue(stored.audioMetadataEquals(base()))
    }

    @Test
    fun `ignores deletedAt and firstMissedAt`() {
        // Resurrection is clearMissing's job, not the diff's.
        val stored = base().copy(deletedAt = 5_000, firstMissedAt = 4_000)

        assertTrue(stored.audioMetadataEquals(base()))
    }

    @Test
    fun `detects a change in every provider-owned column`() {
        val mutations =
            listOf(
                "title" to base().copy(title = "Other"),
                "artist" to base().copy(artist = "Other"),
                "albumArtist" to base().copy(albumArtist = "Other"),
                "album" to base().copy(album = "Other"),
                "albumId" to base().copy(albumId = 8),
                "duration" to base().copy(duration = 200_001),
                "trackNumber" to base().copy(trackNumber = 4),
                // The column updateAudioMetadata used to omit entirely -- #96's leftover.
                "disc" to base().copy(disc = 2),
                "year" to base().copy(year = 2025),
                "dateAdded" to base().copy(dateAdded = 1_001),
                "contentUri" to base().copy(contentUri = "content://other"),
                "albumArtUri" to base().copy(albumArtUri = null),
                "displayName" to base().copy(displayName = "renamed.mp3"),
            )

        // Assert on the whole table at once so a failure names every column that is not
        // compared, rather than stopping at the first.
        val undetected = mutations.filter { (_, mutated) -> base().audioMetadataEquals(mutated) }
        assertTrue(
            undetected.isEmpty(),
            "columns not compared by audioMetadataEquals: ${undetected.map { it.first }}",
        )
        // Guards the table itself: 13 provider-owned columns, 13 mutations.
        assertEquals(13, mutations.size)
    }

    private fun base() =
        Song(
            id = 1,
            title = "Title",
            artist = "Artist",
            albumArtist = "Album Artist",
            album = "Album",
            albumId = 7,
            duration = 200_000,
            trackNumber = 3,
            disc = 1,
            year = 2024,
            dateAdded = 1_000,
            contentUri = "content://media/external/audio/media/1",
            albumArtUri = "content://media/external/audio/albumart/7",
            displayName = "track.mp3",
        )
}
