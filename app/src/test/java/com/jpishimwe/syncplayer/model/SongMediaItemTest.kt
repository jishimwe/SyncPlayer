package com.jpishimwe.syncplayer.model

import androidx.media3.common.MediaItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * Round-trip coverage for [Song.toMediaItem] / [MediaItem.toSong].
 *
 * Only the fields backed by first-class [androidx.media3.common.MediaMetadata]
 * slots are asserted here — `albumId`, `dateAdded` and `contentUri` ride in the
 * extras [android.os.Bundle], which is a framework stub under plain JVM tests.
 * Those are covered by the instrumented `SongMediaItemInstrumentedTest`.
 */
class SongMediaItemTest {
    private val sample =
        Song(
            id = 42L,
            title = "Test Title",
            artist = "Test Artist",
            albumArtist = "Test Album Artist",
            album = "Test Album",
            albumId = 7L,
            duration = 210_000L,
            trackNumber = 5,
            year = 1999,
            dateAdded = 1_600_000_000L,
            contentUri = "content://media/external/audio/media/42",
            albumArtUri = null,
        )

    @Test
    fun `round trip preserves the metadata-backed fields`() {
        val song = sample.toMediaItem().toSong()

        assertEquals(sample.id, song?.id)
        assertEquals(sample.title, song?.title)
        assertEquals(sample.artist, song?.artist)
        assertEquals(sample.albumArtist, song?.albumArtist)
        assertEquals(sample.album, song?.album)
        assertEquals(sample.duration, song?.duration)
        assertEquals(sample.trackNumber, song?.trackNumber)
        assertEquals(sample.year, song?.year)
    }

    @Test
    fun `zero track number and year are omitted rather than round tripped as zero`() {
        val song =
            sample
                .copy(trackNumber = 0, year = 0)
                .toMediaItem()
                .toSong()

        assertEquals(0, song?.trackNumber)
        assertEquals(0, song?.year)
    }

    @Test
    fun `toSong returns null when the media id is not a long`() {
        val item = MediaItem.Builder().setMediaId("not-a-number").build()

        assertNull(item.toSong())
    }
}
