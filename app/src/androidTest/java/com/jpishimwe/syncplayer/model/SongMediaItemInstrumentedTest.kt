package com.jpishimwe.syncplayer.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Full-fidelity round trip for [Song.toMediaItem] / [MediaItem.toSong], run on a
 * device so the extras [android.os.Bundle] carrying `albumId`, `dateAdded` and
 * `contentUri` behaves for real. Regression cover for DEF-2 (every queue row read
 * `0:00` because `toMediaItem()` never wrote the duration).
 */
@RunWith(AndroidJUnit4::class)
class SongMediaItemInstrumentedTest {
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
            albumArtUri = "content://media/external/audio/albumart/7",
        )

    @Test
    fun roundTrip_preservesEveryFieldToSongReads() {
        val song = sample.toMediaItem().toSong()

        assertEquals(sample.id, song?.id)
        assertEquals(sample.title, song?.title)
        assertEquals(sample.artist, song?.artist)
        assertEquals(sample.albumArtist, song?.albumArtist)
        assertEquals(sample.album, song?.album)
        assertEquals(sample.albumId, song?.albumId)
        assertEquals(sample.albumArtUri, song?.albumArtUri)
        assertEquals(sample.duration, song?.duration)
        assertEquals(sample.trackNumber, song?.trackNumber)
        assertEquals(sample.year, song?.year)
        assertEquals(sample.contentUri, song?.contentUri)
        assertEquals(sample.dateAdded, song?.dateAdded)
    }

    @Test
    fun roundTrip_nullContentUri_comesBackEmpty() {
        val song = sample.copy(contentUri = null).toMediaItem().toSong()

        assertEquals("", song?.contentUri)
    }
}
