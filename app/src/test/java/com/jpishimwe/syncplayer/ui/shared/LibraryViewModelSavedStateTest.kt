package com.jpishimwe.syncplayer.ui.shared

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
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
    private lateinit var libraryScanGate: LibraryScanGate

    @BeforeEach
    fun setup() {
        repository = FakeSongRepository()
        artistImageRepository =
            object : ArtistImageRepository {
                override suspend fun getArtistImageUrl(artistName: String): String? = null
            }
        dataStore = FakeDataStore()
        libraryScanGate = LibraryScanGate(FakeDataStore())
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
                    libraryScanGate,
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
                    libraryScanGate,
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
                    libraryScanGate,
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
                    libraryScanGate,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            viewModel.selectTab(LibraryTab.ARTISTS)
            advanceUntilIdle()
            val prefs = dataStore.data.first()
            assertEquals(LibraryTab.ARTISTS.ordinal, prefs[PREF_SELECTED_TAB])
        }

    // ── selectTab is idempotent ───────────────────────────────────────────────

    /**
     * NavGraph fires [LibraryViewModel.selectTab] from every pager settle, which includes simply
     * arriving on Home. Re-selecting the tab already showing must not reach the disk (#130).
     */
    @Test
    fun `selectTab on the tab already selected writes nothing`() =
        runTest {
            dataStore.edit { it[PREF_SELECTED_TAB] = LibraryTab.ALBUMS.ordinal }
            val viewModel =
                LibraryViewModel(
                    repository,
                    artistImageRepository,
                    dataStore,
                    libraryScanGate,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            val writesAfterRestore = dataStore.writeCount

            viewModel.selectTab(LibraryTab.ALBUMS)
            advanceUntilIdle()

            assertEquals(writesAfterRestore, dataStore.writeCount)
            assertEquals(LibraryTab.ALBUMS, viewModel.selectedTab.value)
        }

    // ── selectedTab is null until the read lands ──────────────────────────────

    /**
     * The contract NavGraph's tab pager depends on: until the persisted ordinal has actually been
     * read, [LibraryViewModel.selectedTab] reports `null` rather than a plausible-looking default.
     * A default here is what let the pager's placeholder page be persisted over the real tab before
     * the restore arrived, landing the user on Songs (#126).
     */
    @Test
    fun `selectedTab is null until the persisted tab has been read`() =
        runTest {
            val gatedStore = GatedDataStore()
            val viewModel =
                LibraryViewModel(
                    repository,
                    artistImageRepository,
                    gatedStore,
                    libraryScanGate,
                    UnconfinedTestDispatcher(),
                )
            advanceUntilIdle()
            assertNull(viewModel.selectedTab.value)

            gatedStore.release(LibraryTab.PLAYLISTS.ordinal)
            advanceUntilIdle()
            assertEquals(LibraryTab.PLAYLISTS, viewModel.selectedTab.value)
        }

    /** A [DataStore] whose first read stays suspended until [release] supplies the stored tab. */
    private class GatedDataStore : DataStore<Preferences> {
        private val _data = MutableSharedFlow<Preferences>(replay = 1)
        override val data: Flow<Preferences> = _data

        suspend fun release(tabOrdinal: Int) {
            _data.emit(
                mutablePreferencesOf(PREF_SELECTED_TAB to tabOrdinal),
            )
        }

        override suspend fun updateData(
            transform: suspend (Preferences) -> Preferences,
        ): Preferences = transform(emptyPreferences())
    }
}
