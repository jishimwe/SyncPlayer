package com.jpishimwe.syncplayer.ui.shared

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelSavedStateTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()

        private val PREF_SELECTED_TAB = intPreferencesKey("library_selected_tab")
    }

    private lateinit var repository: FakeSongRepository
    private lateinit var artistImageRepository: ArtistImageRepository
    private lateinit var dataStore: FakeDataStore

    @BeforeEach
    fun setup() {
        repository = FakeSongRepository()
        artistImageRepository =
            object : ArtistImageRepository {
                override suspend fun getArtistImageUrl(artistName: String): String? = null
            }
        dataStore = FakeDataStore()
    }

    // ── restore: empty store → SONGS ─────────────────────────────────────────

    @Test
    fun `empty DataStore defaults to SONGS tab`() =
        runTest {
            val viewModel =
                LibraryViewModel(
                    repository,
                    artistImageRepository,
                    dataStore,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            assertEquals(LibraryTab.SONGS, viewModel.selectedTab.value)
        }

    // ── restore: valid saved ordinal → correct tab ────────────────────────────

    @Test
    fun `saved ordinal restores correct tab`() =
        runTest {
            dataStore.edit { it[PREF_SELECTED_TAB] = LibraryTab.ALBUMS.ordinal }
            val viewModel =
                LibraryViewModel(
                    repository,
                    artistImageRepository,
                    dataStore,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            assertEquals(LibraryTab.ALBUMS, viewModel.selectedTab.value)
        }

    // ── restore: out-of-range ordinal → SONGS fallback ────────────────────────

    @Test
    fun `out-of-range ordinal falls back to SONGS tab`() =
        runTest {
            dataStore.edit { it[PREF_SELECTED_TAB] = 999 }
            val viewModel =
                LibraryViewModel(
                    repository,
                    artistImageRepository,
                    dataStore,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            assertEquals(LibraryTab.SONGS, viewModel.selectedTab.value)
        }

    // ── selectTab writes ordinal ──────────────────────────────────────────────

    @Test
    fun `selectTab writes ordinal to DataStore`() =
        runTest {
            val viewModel =
                LibraryViewModel(
                    repository,
                    artistImageRepository,
                    dataStore,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            viewModel.selectTab(LibraryTab.ARTISTS)
            advanceUntilIdle()
            val prefs = dataStore.data.first()
            assertEquals(LibraryTab.ARTISTS.ordinal, prefs[PREF_SELECTED_TAB])
        }
}
