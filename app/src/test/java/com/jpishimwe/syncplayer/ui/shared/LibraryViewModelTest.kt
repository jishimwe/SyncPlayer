package com.jpishimwe.syncplayer.ui.shared

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var repository: FakeSongRepository
    private lateinit var artistImageRepository: ArtistImageRepository
    private lateinit var libraryScanGate: LibraryScanGate
    private lateinit var viewModel: LibraryViewModel

    /**
     * The sorting/filtering work in [LibraryViewModel] now runs on `Dispatchers.Default`
     * (issue #87), so a fresh subscriber genuinely observes the [LibraryUiState.Loading]
     * initial value before the first [LibraryUiState.Loaded] arrives, instead of the two
     * collapsing into one synchronous emission. Skip past it here.
     */
    private suspend fun ReceiveTurbine<LibraryUiState>.awaitLoaded(): LibraryUiState.Loaded {
        var item = awaitItem()
        while (item is LibraryUiState.Loading) {
            item = awaitItem()
        }
        return item as LibraryUiState.Loaded
    }

    @BeforeEach
    fun setup() {
        repository = FakeSongRepository()
        artistImageRepository =
            object : ArtistImageRepository {
                override suspend fun getArtistImageUrl(artistName: String): String? = null
            }
        libraryScanGate = LibraryScanGate(FakeDataStore())
        viewModel =
            LibraryViewModel(
                repository,
                artistImageRepository,
                FakeDataStore(),
                libraryScanGate,
                UnconfinedTestDispatcher(),
            )
    }

    @Test
    fun `state transitions to Loaded with songs`() =
        runTest {
            repository.songsFlow.value = listOf(testSong(1), testSong(2))
            repository.albumsFlow.value = listOf(testAlbum(1))
            repository.artistsFlow.value = listOf(testArtist("Artist"))

            viewModel.uiState.test {
                val loaded = awaitLoaded()
                assertEquals(2, loaded.songs.size)
                assertEquals(1, loaded.albums.size)
                assertEquals(1, loaded.artists.size)
            }
        }

    @Test
    fun `Loaded state with empty lists when no songs`() =
        runTest {
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertTrue(state.songs.isEmpty())
            }
        }

    @Test
    fun `selectTab changes selected tab`() =
        runTest {
            assertEquals(LibraryTab.SONGS, viewModel.selectedTab.value)

            viewModel.selectTab(LibraryTab.ALBUMS)
            assertEquals(LibraryTab.ALBUMS, viewModel.selectedTab.value)

            viewModel.selectTab(LibraryTab.ARTISTS)
            assertEquals(LibraryTab.ARTISTS, viewModel.selectedTab.value)
        }

    @Test
    fun `refreshLibrary calls repository`() =
        runTest {
            viewModel.refreshLibrary()
            advanceUntilIdle()
            assertEquals(1, repository.refreshCallCount)

//            val state = viewModel.uiState.value
//            assertTrue(state is LibraryUiState.Loaded)
        }

    @Test
    fun `refreshLibrary handles error gracefully`() =
        runTest {
            repository.refreshError = RuntimeException("scan failed")
            viewModel.uiState.test {
                awaitLoaded() // initial Loaded (empty lists)
                viewModel.refreshLibrary()
                advanceUntilIdle()
                assertEquals(1, repository.refreshCallCount)
                assertTrue(awaitItem() is LibraryUiState.Error)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `isRefreshing is true during refresh and false after`() =
        runTest {
            val gate = CompletableDeferred<Unit>()
            repository.refreshGate = gate

            viewModel.isRefreshing.test {
                assertEquals(false, awaitItem()) // initial state
                viewModel.refreshLibrary() // launch fires; sets true, then suspends on gate
                assertEquals(true, awaitItem()) // true while refresh is in-flight
                gate.complete(Unit) // unblock refresh
                assertEquals(false, awaitItem()) // false after completion
                cancelAndIgnoreRemainingEvents()
            }
        }

    // ── Search ────────────────────────────────────────────────────────────────

    @Test
    fun `blank search query uses getAllSongs`() =
        runTest {
            viewModel.uiState.test {
                awaitItem() // triggers subscription → getAllSongs called
                assertTrue(repository.getAllSongsCallCount > 0)
                assertEquals(0, repository.searchSongsCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `non-blank search query uses searchSongs`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "Beatles")
            viewModel.uiState.test {
                awaitItem() // non-blank query → searchSongs called
                assertTrue(repository.searchSongsCallCount > 0)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `search query is per tab - a Songs query does not filter Albums or Artists`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "beat")
            viewModel.uiState.test {
                awaitItem()
                assertTrue(repository.searchSongsCallCount > 0)
                assertEquals(0, repository.searchAlbumsCallCount)
                assertEquals(0, repository.searchArtistsCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `search query for the Albums tab drives searchAlbums, not searchSongs`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.ALBUMS, "road")
            viewModel.uiState.test {
                awaitItem()
                assertTrue(repository.searchAlbumsCallCount > 0)
                assertEquals(0, repository.searchSongsCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `search query for the Artists tab drives searchArtists only`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.ARTISTS, "abba")
            viewModel.uiState.test {
                awaitLoaded()
                assertTrue(repository.searchArtistsCallCount > 0)
                assertEquals(0, repository.searchSongsCallCount)
                assertEquals(0, repository.searchAlbumsCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `library queries start on subscription, not on construction`() =
        runTest {
            advanceUntilIdle()
            assertEquals(0, repository.getAllSongsCallCount)
            viewModel.uiState.test {
                awaitLoaded()
                assertEquals(1, repository.getAllSongsCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `typing on another tab does not restart the Songs query`() =
        runTest {
            viewModel.uiState.test {
                awaitLoaded()
                viewModel.onSearchQueryChanged(LibraryTab.ALBUMS, "road")
                advanceUntilIdle()
                assertEquals(1, repository.searchAlbumsCallCount)
                assertEquals(1, repository.getAllSongsCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `searchQueries exposes each tab's own query independently`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "abc")
            viewModel.onSearchQueryChanged(LibraryTab.ARTISTS, "xyz")

            assertEquals("abc", viewModel.searchQueries.value[LibraryTab.SONGS])
            assertEquals("xyz", viewModel.searchQueries.value[LibraryTab.ARTISTS])
            assertEquals(null, viewModel.searchQueries.value[LibraryTab.ALBUMS])
        }

    // ── Debounce (#182) ───────────────────────────────────────────────────────

    @Test
    fun `typing waits 200ms and searches once, for what was typed`() =
        runTest {
            backgroundScope.launch { viewModel.uiState.collect() }
            runCurrent()

            for (tab in listOf(LibraryTab.SONGS, LibraryTab.ALBUMS, LibraryTab.ARTISTS)) {
                repository.searchedQueries.clear()
                viewModel.onSearchQueryChanged(tab, "b")
                advanceTimeBy(150)
                viewModel.onSearchQueryChanged(tab, "be")
                advanceTimeBy(199)
                runCurrent()
                assertEquals(emptyList<String>(), repository.searchedQueries, "$tab, at 199ms")

                advanceTimeBy(1)
                runCurrent()
                assertEquals(listOf("be"), repository.searchedQueries, "$tab, at 200ms")
            }
        }

    @Test
    fun `a query already there on subscription is searched at once`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "beat")

            backgroundScope.launch { viewModel.uiState.collect() }
            runCurrent()

            assertEquals(listOf("beat"), repository.searchedQueries)
        }

    @Test
    fun `clearing the box is instant, and drops the search still waiting`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "beat")
            backgroundScope.launch { viewModel.uiState.collect() }
            runCurrent()

            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "beatl")
            advanceTimeBy(100)
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "")
            runCurrent()
            assertEquals(2, repository.getAllSongsCallCount + repository.searchSongsCallCount)
            assertEquals(1, repository.getAllSongsCallCount)

            advanceUntilIdle()
            assertEquals(listOf("beat"), repository.searchedQueries)
        }

    @Test
    fun `changing the sort is instant, with a query or without`() =
        runTest {
            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "beat")
            backgroundScope.launch { viewModel.uiState.collect() }
            runCurrent()

            viewModel.onSortOrder(SortOrder.BY_DURATION)
            runCurrent()
            assertEquals(listOf("beat", "beat"), repository.searchedQueries)

            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "")
            viewModel.onSortOrder(SortOrder.BY_TITLE)
            runCurrent()
            assertEquals(2, repository.getAllSongsCallCount)
        }

    // ── Sort ──────────────────────────────────────────────────────────────────

    @Test
    fun `sort by title orders songs alphabetically`() =
        runTest {
            repository.songsFlow.value =
                listOf(
                    testSong(1).copy(title = "Zebra"),
                    testSong(2).copy(title = "Apple"),
                    testSong(3).copy(title = "Mango"),
                )
            viewModel.onSortOrder(SortOrder.BY_TITLE)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf("Apple", "Mango", "Zebra"), state.songs.map { it.title })
            }
        }

    @Test
    fun `sort by artist orders songs by artist name`() =
        runTest {
            repository.songsFlow.value =
                listOf(
                    testSong(1).copy(artist = "ZZ Top"),
                    testSong(2).copy(artist = "ABBA"),
                    testSong(3).copy(artist = "Migos"),
                )
            viewModel.onSortOrder(SortOrder.BY_ARTIST)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf("ABBA", "Migos", "ZZ Top"), state.songs.map { it.artist })
            }
        }

    @Test
    fun `sort by album orders songs by album name`() =
        runTest {
            repository.songsFlow.value =
                listOf(
                    testSong(1).copy(album = "Thriller"),
                    testSong(2).copy(album = "Abbey Road"),
                    testSong(3).copy(album = "Kind of Blue"),
                )
            viewModel.onSortOrder(SortOrder.BY_ALBUM)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(
                    listOf("Abbey Road", "Kind of Blue", "Thriller"),
                    state.songs.map { it.album },
                )
            }
        }

    @Test
    fun `sort by duration orders songs ascending`() =
        runTest {
            repository.songsFlow.value =
                listOf(
                    testSong(1).copy(duration = 300_000L),
                    testSong(2).copy(duration = 100_000L),
                    testSong(3).copy(duration = 200_000L),
                )
            viewModel.onSortOrder(SortOrder.BY_DURATION)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf(100_000L, 200_000L, 300_000L), state.songs.map { it.duration })
            }
        }

    @Test
    fun `sort by play count orders songs descending`() =
        runTest {
            repository.songsFlow.value =
                listOf(
                    testSong(1).copy(playCount = 1),
                    testSong(2).copy(playCount = 5),
                    testSong(3).copy(playCount = 3),
                )
            viewModel.onSortOrder(SortOrder.BY_PLAY_COUNT)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf(5, 3, 1), state.songs.map { it.playCount })
            }
        }

    @Test
    fun `sort by date added orders songs descending`() =
        runTest {
            repository.songsFlow.value =
                listOf(
                    testSong(1).copy(dateAdded = 1000L),
                    testSong(2).copy(dateAdded = 3000L),
                    testSong(3).copy(dateAdded = 2000L),
                )
            viewModel.onSortOrder(SortOrder.BY_DATE_ADDED)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf(3000L, 2000L, 1000L), state.songs.map { it.dateAdded })
            }
        }

    // ── onAppResumed ──────────────────────────────────────────────────────────

    @Test
    fun `onAppResumed triggers refresh on fresh ViewModel`() =
        runTest {
            // The scan gate's absent-key default is 0L (A11) — a fresh install with no stored
            // library_last_scan key must scan, not silently skip until 24h have somehow elapsed.
            viewModel.onAppResumed()
            advanceUntilIdle()
            assertEquals(1, repository.refreshCallCount)
        }

    @Test
    fun `onAppResumed does not trigger refresh when recently scanned`() =
        runTest {
            viewModel.refreshLibrary()
            advanceUntilIdle()
            val countAfterFirstRefresh = repository.refreshCallCount

            viewModel.onAppResumed() // immediately after — window not elapsed
            advanceUntilIdle()
            assertEquals(countAfterFirstRefresh, repository.refreshCallCount)
        }

    // ── Album Sort ──────────────────────────────────────────────────────────

    @Test
    fun `album sort by name orders albums alphabetically`() =
        runTest {
            repository.albumsFlow.value =
                listOf(
                    testAlbum(1).copy(name = "Thriller"),
                    testAlbum(2).copy(name = "Abbey Road"),
                    testAlbum(3).copy(name = "Kind of Blue"),
                )
            viewModel.onAlbumSortOrder(SortOrder.BY_ALBUM)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(
                    listOf("Abbey Road", "Kind of Blue", "Thriller"),
                    state.albums.map { it.name },
                )
            }
        }

    @Test
    fun `album sort by artist orders albums by artist name`() =
        runTest {
            repository.albumsFlow.value =
                listOf(
                    testAlbum(1).copy(name = "Thriller", artist = "Michael Jackson"),
                    testAlbum(2).copy(name = "Abbey Road", artist = "The Beatles"),
                    testAlbum(3).copy(name = "Kind of Blue", artist = "Miles Davis"),
                )
            viewModel.onAlbumSortOrder(SortOrder.BY_ARTIST)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(
                    listOf("Michael Jackson", "Miles Davis", "The Beatles"),
                    state.albums.map { it.artist },
                )
            }
        }

    @Test
    fun `album sort by an order albums do not support keeps the repository order`() =
        runTest {
            repository.albumsFlow.value =
                listOf(
                    testAlbum(1).copy(name = "Thriller"),
                    testAlbum(2).copy(name = "Abbey Road"),
                    testAlbum(3).copy(name = "Kind of Blue"),
                )
            viewModel.onAlbumSortOrder(SortOrder.BY_DURATION)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(
                    listOf("Thriller", "Abbey Road", "Kind of Blue"),
                    state.albums.map { it.name },
                )
            }
        }

    @Test
    fun `albumSortOrder StateFlow updates when changed`() =
        runTest {
            assertEquals(SortOrder.BY_ALBUM, viewModel.albumSortOrder.value)
            viewModel.onAlbumSortOrder(SortOrder.BY_ARTIST)
            assertEquals(SortOrder.BY_ARTIST, viewModel.albumSortOrder.value)
        }

    // ── Artist Sort ─────────────────────────────────────────────────────────

    @Test
    fun `artist sort by name orders artists alphabetically`() =
        runTest {
            repository.artistsFlow.value =
                listOf(
                    testArtist("ZZ Top"),
                    testArtist("ABBA"),
                    testArtist("Migos"),
                )
            viewModel.onArtistSortOrder(SortOrder.BY_ARTIST)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf("ABBA", "Migos", "ZZ Top"), state.artists.map { it.name })
            }
        }

    @Test
    fun `artist sort by play count orders artists by songCount descending`() =
        runTest {
            repository.artistsFlow.value =
                listOf(
                    testArtist("Low").copy(songCount = 3),
                    testArtist("High").copy(songCount = 10),
                    testArtist("Mid").copy(songCount = 5),
                )
            viewModel.onArtistSortOrder(SortOrder.BY_PLAY_COUNT)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf("High", "Mid", "Low"), state.artists.map { it.name })
            }
        }

    @Test
    fun `artist sort by an order artists do not support keeps the repository order`() =
        runTest {
            repository.artistsFlow.value =
                listOf(
                    testArtist("ZZ Top"),
                    testArtist("ABBA"),
                    testArtist("Migos"),
                )
            viewModel.onArtistSortOrder(SortOrder.BY_DURATION)
            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(listOf("ZZ Top", "ABBA", "Migos"), state.artists.map { it.name })
            }
        }

    @Test
    fun `artistSortOrder StateFlow updates when changed`() =
        runTest {
            assertEquals(SortOrder.BY_ARTIST, viewModel.artistSortOrder.value)
            viewModel.onArtistSortOrder(SortOrder.BY_PLAY_COUNT)
            assertEquals(SortOrder.BY_PLAY_COUNT, viewModel.artistSortOrder.value)
        }

    // ── Total counts (14c) ──────────────────────────────────────────────────

    @Test
    fun `totalCounts reflects the unfiltered DAO counts`() =
        runTest {
            repository.songCountFlow.value = 1284
            repository.albumCountFlow.value = 120
            repository.artistCountFlow.value = 45

            viewModel.totalCounts.test {
                val counts = awaitItem()
                assertEquals(1284, counts.songCount)
                assertEquals(120, counts.albumCount)
                assertEquals(45, counts.artistCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `totalCounts diverges from the filtered song list when a query is set`() =
        runTest {
            // This is the behaviour the whole DAO change exists for: uiState.songs is already
            // filtered (n), while totalCounts stays the unfiltered total (N) — they must be able
            // to disagree. FakeSongRepository backs the two with independent flows on purpose.
            repository.songCountFlow.value = 1284
            repository.songsFlow.value = listOf(testSong(1), testSong(2))

            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "abc")

            viewModel.uiState.test {
                val state = awaitLoaded()
                assertEquals(2, state.songs.size) // n
                cancelAndIgnoreRemainingEvents()
            }
            viewModel.totalCounts.test {
                assertEquals(1284, awaitItem().songCount) // N
                cancelAndIgnoreRemainingEvents()
            }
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
            albumArtUri = "content://media/external/audio/albumart/1",
        )

    private fun testAlbum(id: Long) =
        Album(
            id = id,
            name = "Album $id",
            artist = "Artist",
            songCount = 2,
            albumArtUri = "content://media/external/audio/albumart/$id",
        )

    private fun testArtist(name: String) =
        Artist(
            name = name,
            songCount = 2,
            albumCount = 1,
            artUri = null,
        )
}
