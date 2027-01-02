package com.jpishimwe.syncplayer.ui.mergeartist

import app.cash.turbine.test
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.MergedArtistRepository
import com.jpishimwe.syncplayer.data.local.NameSpellingDao
import com.jpishimwe.syncplayer.model.LibraryNames
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class MergedArtistsViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val songs = FakeSongRepository()
    private val names =
        listOf("A", "B").map { LibraryNames(it, it, "Album $it", visible = true, songs = 1) }
    private val dao = mockk<NameSpellingDao> { every { getLibraryNames() } returns flowOf(names) }

    @Test
    fun `lists the merges, and undoing the last one leaves an empty page`() =
        runTest {
            songs.mergeArtist("A", "B")
            val viewModel =
                MergedArtistsViewModel(
                    MergedArtistRepository(songs, dao, Dispatchers.Unconfined),
                )

            viewModel.uiState.test {
                val artist = (awaitItem() as MergedArtistsUiState.Loaded).artists.single()
                assertEquals("B", artist.name)

                viewModel.onEvent(MergedArtistsEvent.Undo(artist.names.single()))

                assertEquals(MergedArtistsUiState.Loaded(emptyList()), awaitItem())
            }
        }
}
