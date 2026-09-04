package com.jpishimwe.syncplayer.ui.shared

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class MetadataViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var repository: FakeSongRepository
    private lateinit var viewModel: MetadataViewModel

    @BeforeEach
    fun setup() {
        repository = FakeSongRepository()
        viewModel = MetadataViewModel(repository, UnconfinedTestDispatcher())
    }

    /**
     * The favorites sort now runs on `Dispatchers.Default` (issue #87), so a fresh subscriber
     * genuinely observes [MetadataUiState.Loading] before the first [MetadataUiState.Loaded]
     * arrives, instead of the two collapsing into one synchronous emission. Skip past it here.
     */
    private suspend fun ReceiveTurbine<MetadataUiState>.awaitLoaded(): MetadataUiState.Loaded {
        var item = awaitItem()
        while (item is MetadataUiState.Loading) {
            item = awaitItem()
        }
        return item as MetadataUiState.Loaded
    }

    @Test
    fun `uiState includes favorites when loaded`() =
        runTest {
            val favSong = testSong(10L)
            repository.favoritesFlow.value = listOf(favSong)

            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf(favSong), state.favorites)
            }
        }

    @Test
    fun `uiState includes mostPlayed when loaded`() =
        runTest {
            val topSong = testSong(20L)
            repository.mostPlayedFlow.value = listOf(topSong)

            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf(topSong), state.mostPlayed)
            }
        }

    @Test
    fun `uiState includes recentlyPlayed when loaded`() =
        runTest {
            val recentSong = testSong(30L)
            repository.recentlyPlayedFlow.value = listOf(recentSong)

            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf(recentSong), state.recentlyPlayed)
            }
        }

    // ── Favorite Sort ─────────────────────────────────────────────────────

    @Test
    fun `favoriteSortOrder defaults to BY_TITLE`() =
        runTest {
            assertEquals(SortOrder.BY_TITLE, viewModel.favoriteSortOrder.value)
        }

    @Test
    fun `favoriteSortOrder updates when changed`() =
        runTest {
            viewModel.onFavoriteSortOrder(SortOrder.BY_ARTIST)
            assertEquals(SortOrder.BY_ARTIST, viewModel.favoriteSortOrder.value)

            viewModel.onFavoriteSortOrder(SortOrder.BY_PLAY_COUNT)
            assertEquals(SortOrder.BY_PLAY_COUNT, viewModel.favoriteSortOrder.value)
        }

    private fun testSong(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 200_000,
            trackNumber = id.toInt(),
            year = 2024,
            dateAdded = 1000L,
            contentUri = "content://media/external/audio/media/$id",
            albumArtUri = null,
        )
}
