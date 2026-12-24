package com.jpishimwe.syncplayer.ui.songdetails

import app.cash.turbine.test
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class SongDetailsViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val repository = FakeSongRepository()
    private lateinit var viewModel: SongDetailsViewModel

    // Not a field initializer: its scope is taken at construction, before the rule sets Main.
    @BeforeEach
    fun setup() {
        viewModel = SongDetailsViewModel(repository)
    }

    @Test
    fun `showing a song reads that song's row, and dismissing hides the panel`() =
        runTest {
            repository.songById.value = song(rating = 2)
            viewModel.uiState.test {
                assertEquals(SongDetailsUiState.Hidden, awaitItem())

                viewModel.onEvent(SongDetailsEvent.Show(7L))
                assertEquals(SongDetailsUiState.Loaded(song(rating = 2)), awaitItem())
                assertEquals(7L, repository.lastRequestedSongId)

                viewModel.onEvent(SongDetailsEvent.Dismiss)
                assertEquals(SongDetailsUiState.Hidden, awaitItem())
            }
        }

    @Test
    fun `the open panel follows the live row and stays open when the rating drops`() =
        runTest {
            repository.songById.value = song(rating = 5)
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(SongDetailsEvent.Show(7L))
                awaitItem()

                repository.songById.value = song(rating = 1)

                assertEquals(SongDetailsUiState.Loaded(song(rating = 1)), awaitItem())
            }
        }

    @Test
    fun `a song without a row is reported missing`() =
        runTest {
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(SongDetailsEvent.Show(7L))
                assertEquals(SongDetailsUiState.Missing, awaitItem())
            }
        }

    @Test
    fun `a rating is written to the song named in the event, once`() =
        runTest {
            viewModel.onEvent(SongDetailsEvent.SetRating(7L, Rating.GOOD))

            assertEquals(1, repository.setRatingCallCount)
            assertEquals(7L, repository.lastSetRatingSongId)
            assertEquals(Rating.GOOD, repository.lastSetRating)
        }

    private fun song(rating: Int) =
        Song(
            id = 7L,
            title = "Title",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 1_000L,
            trackNumber = 1,
            year = 2020,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
            rating = rating,
        )
}
