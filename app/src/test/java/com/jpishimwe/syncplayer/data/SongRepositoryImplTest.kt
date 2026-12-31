package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.sync.FakeTransactionRunner
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Faves is a rating threshold, not a stored flag (#97) -- [SongRepositoryImpl.getFavoriteSongs]
 * is the one data-side reader, and this pins it to [Rating.FAVES_THRESHOLD] rather than a
 * hardcoded number now that `SongDao.getFavoriteSongs()` is gone.
 */
class SongRepositoryImplTest {
    @Test
    fun `getFavoriteSongs asks the DAO for the Faves threshold's value`() =
        runTest {
            val songDao = mockk<SongDao>(relaxed = true)
            val faves = listOf(testSong(id = 1L, rating = Rating.GREAT.value))
            every { songDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value) } returns
                MutableStateFlow(faves)

            val repository =
                SongRepositoryImpl(
                    songDao = songDao,
                    librarySummaryDao = mockk(relaxed = true),
                    mediaStoreScanner = mockk(relaxed = true),
                    listeningHistoryDao = mockk<ListeningHistoryDao>(relaxed = true),
                    reconciler = mockk(relaxed = true),
                    artistAliasDao = mockk(relaxed = true),
                    songOverrideDao = mockk(relaxed = true),
                    songRatingDao = mockk(relaxed = true),
                    transactions = FakeTransactionRunner(),
                    changes = mockk(relaxed = true),
                    stateEdits = mockk(relaxed = true),
                )

            assertEquals(faves, repository.getFavoriteSongs().first())
            verify { songDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value) }
        }

    private fun testSong(
        id: Long,
        rating: Int,
    ) = Song(
        id = id,
        title = "Title",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 1L,
        duration = 200_000,
        trackNumber = 1,
        year = 2024,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
        rating = rating,
    )
}
