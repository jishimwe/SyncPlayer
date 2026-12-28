package com.jpishimwe.syncplayer.ui.shared

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.model.Artist
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelArtistImagesTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    /**
     * The wait between Deezer requests belongs to the repository. When it was here, it also ran
     * for stored pictures, so a new artist late in the alphabet waited minutes on every launch.
     */
    @Test
    fun `artists with a stored picture are passed without waiting`() =
        runTest {
            val asked = mutableListOf<String>()
            val names = (1..300).map { "Artist $it" }
            val songs = FakeSongRepository()
            songs.artistsFlow.value = names.map { Artist(it, 1, 1, null) }

            LibraryViewModel(
                songs,
                object : ArtistImageRepository {
                    override suspend fun getArtistImageUrl(artistName: String): String? {
                        asked += artistName
                        return "https://example.com/stored.jpg"
                    }
                },
                FakeDataStore(),
                LibraryScanGate(FakeDataStore()),
                UnconfinedTestDispatcher(),
            )
            runCurrent()

            assertEquals(names, asked)
        }
}
