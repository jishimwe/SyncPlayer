package com.jpishimwe.syncplayer.ui.shared

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** Artists sorted by "Plays" go by how often they were played, not by their song count (#325). */
@OptIn(ExperimentalCoroutinesApi::class)
class LibraryArtistPlaysTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val repository = FakeSongRepository()

    private val viewModel by lazy {
        LibraryViewModel(
            repository,
            object : ArtistImageRepository {
                override suspend fun getArtistImageUrl(artistName: String): String? = null
            },
            FakeDataStore(),
            LibraryScanGate(FakeDataStore()),
            UnconfinedTestDispatcher(),
        )
    }

    @Test
    fun `few songs with many plays come before many songs with few plays`() =
        runTest {
            setLibrary(
                song(1, "Many songs", plays = 1),
                song(2, "Many songs", plays = 1),
                song(3, "Many songs", plays = 1),
                song(4, "Few songs", plays = 50),
            )

            assertEquals(listOf("Few songs", "Many songs"), artistsByPlays())
        }

    @Test
    fun `plays are added up over an artist's songs`() =
        runTest {
            setLibrary(
                song(1, "One hit", plays = 6),
                song(2, "Steady", plays = 4),
                song(3, "Steady", plays = 4),
            )

            assertEquals(listOf("Steady", "One hit"), artistsByPlays())
        }

    @Test
    fun `plays of a guest song count for its album artist only`() =
        runTest {
            setLibrary(
                song(1, "Guest", plays = 2),
                song(2, "Host", plays = 1),
                song(3, "Host", plays = 9, trackArtist = "Guest"),
                song(4, "Middle", plays = 5),
            )

            assertEquals(listOf("Host", "Middle", "Guest"), artistsByPlays())
        }

    @Test
    fun `ties go by name, whatever the case and the song count`() =
        runTest {
            setLibrary(
                song(1, "ZZ Top", plays = 3),
                song(2, "deadmau5", plays = 3),
                song(3, "ABBA", plays = 3),
                song(4, "Never B", plays = 0),
                song(5, "Never B", plays = 0),
                song(6, "never a", plays = 0),
            )

            assertEquals(
                listOf("ABBA", "deadmau5", "ZZ Top", "never a", "Never B"),
                artistsByPlays(),
            )
        }

    @Test
    fun `a filter on Songs does not change the order`() =
        runTest {
            setLibrary(song(1, "Quiet", plays = 1), song(2, "Loud", plays = 9))
            repository.songMatches = repository.songsFlow.value.take(1)
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "quiet")

            assertEquals(listOf("Loud", "Quiet"), artistsByPlays())
        }

    @Test
    fun `the order holds while the Artists tab is filtered`() =
        runTest {
            setLibrary(
                song(1, "Quiet", plays = 1),
                song(2, "Quiet", plays = 1),
                song(3, "Loud", plays = 9),
            )
            viewModel.onSearchQueryChanged(LibraryTab.ARTISTS, "u")

            assertEquals(listOf("Loud", "Quiet"), artistsByPlays())
        }

    @Test
    fun `a new play moves the artist up`() =
        runTest {
            setLibrary(song(1, "First", plays = 2), song(2, "Second", plays = 1))
            assertEquals(listOf("First", "Second"), artistsByPlays())

            repository.songsFlow.value =
                listOf(song(1, "First", plays = 2), song(2, "Second", plays = 3))
            runCurrent()

            assertEquals(listOf("Second", "First"), shownArtists())
        }

    @Test
    fun `the library is read once, however many lists need it`() =
        runTest {
            setLibrary(song(1, "Only", plays = 1))
            artistsByPlays()

            listOf("o", "on", "onl").forEach {
                viewModel.onSearchQueryChanged(LibraryTab.SONGS, it)
                advanceUntilIdle()
            }

            assertEquals(1, repository.getAllSongsCallCount)
        }

    private fun TestScope.artistsByPlays(): List<String> {
        viewModel.onArtistSortOrder(SortOrder.BY_PLAY_COUNT)
        backgroundScope.launch { viewModel.uiState.collect() }
        runCurrent()
        return shownArtists()
    }

    private fun shownArtists() =
        (viewModel.uiState.value as LibraryUiState.Loaded).artists.map { it.name }

    /** The songs, and the artists as `artist_summaries` groups them: by album artist, by name. */
    private fun setLibrary(vararg songs: Song) {
        repository.songsFlow.value = songs.toList()
        repository.artistsFlow.value =
            songs
                .groupBy { it.albumArtist }
                .map { (name, own) -> Artist(name, own.size, albumCount = 1, artUri = null) }
                .sortedBy { it.name }
    }

    private fun song(
        id: Long,
        albumArtist: String,
        plays: Int,
        trackArtist: String = albumArtist,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = trackArtist,
        albumArtist = albumArtist,
        album = "Album",
        albumId = 1L,
        duration = 1000L,
        trackNumber = 1,
        year = 2008,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
        playCount = plays,
    )
}
