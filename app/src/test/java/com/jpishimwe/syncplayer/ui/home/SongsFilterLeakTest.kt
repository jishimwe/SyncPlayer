package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * A filter typed on Songs changes the Songs tab only (#325). Each action is tried with a filter that
 * matches one of the songs it needs, and with one that matches none. The state comes from the real
 * ViewModel, so this covers the whole way from the filter to the player.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SongsFilterLeakTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val beatIt = song(1, "Beat It", "Thriller", track = 2)
    private val billieJean = song(2, "Billie Jean", "Thriller", track = 1)
    private val guestSong = song(3, "Duet", "Hits", albumArtist = "Various Artists")
    private val other = song(4, "Other", "Hits", artist = "X", albumArtist = "Various Artists")
    private val everySong = listOf(beatIt, billieJean, guestSong, other)

    private val thriller = AlbumKey("Thriller", "MJ")
    private val thrillerSongs = listOf(billieJean, beatIt)
    private val mjSongs = listOf(beatIt, billieJean, guestSong)

    private val matchesSome = listOf(beatIt)
    private val matchesNone = emptyList<Song>()

    private val repository = FakeSongRepository().apply { songsFlow.value = everySong }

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
    fun `playing an album, filter matching some`() = playsAlbum(matchesSome)

    @Test
    fun `playing an album, filter matching none`() = playsAlbum(matchesNone)

    @Test
    fun `adding an album to the queue, filter matching some`() = queuesAlbum(matchesSome)

    @Test
    fun `adding an album to the queue, filter matching none`() = queuesAlbum(matchesNone)

    @Test
    fun `adding an album to a playlist, filter matching some`() = addsAlbum(matchesSome)

    @Test
    fun `adding an album to a playlist, filter matching none`() = addsAlbum(matchesNone)

    @Test
    fun `playing an artist, guest songs too, filter matching some`() = playsArtist(matchesSome)

    @Test
    fun `playing an artist, guest songs too, filter matching none`() = playsArtist(matchesNone)

    /** What the tile's menu plays, shuffles and adds to a playlist. */
    @Test
    fun `an artist's menu, guest songs too, filter matching some`() =
        runTest { assertEquals(mjSongs, filtered(matchesSome).songsByArtist["MJ"]) }

    @Test
    fun `an artist's menu, guest songs too, filter matching none`() =
        runTest { assertEquals(mjSongs, filtered(matchesNone).songsByArtist["MJ"]) }

    /** What the shuffle button on both tabs plays. */
    @Test
    fun `shuffle on both tabs, filter matching some`() =
        runTest { assertEquals(everySong, filtered(matchesSome).allSongs) }

    @Test
    fun `shuffle on both tabs, filter matching none`() =
        runTest { assertEquals(everySong, filtered(matchesNone).allSongs) }

    @Test
    fun `the Songs tab still has its filtered list, and the whole one again when cleared`() =
        runTest {
            assertEquals(matchesSome, filtered(matchesSome).songs)

            viewModel.onSearchQueryChanged(LibraryTab.SONGS, "")
            runCurrent()

            assertEquals(everySong, loaded().songs)
        }

    @Test
    fun `a failed refresh keeps the library on screen when the filter matches nothing`() =
        runTest {
            filtered(matchesNone)
            repository.refreshError = RuntimeException("scan failed")

            viewModel.refreshLibrary()
            advanceUntilIdle()

            assertEquals(matchesNone, loaded().songs)
        }

    @Test
    fun `a failed refresh of an empty library is still an error, filter or not`() =
        runTest {
            repository.songsFlow.value = emptyList()
            filtered(matchesNone)
            repository.refreshError = RuntimeException("scan failed")

            viewModel.refreshLibrary()
            advanceUntilIdle()

            assertTrue(viewModel.uiState.value is LibraryUiState.Error)
        }

    private fun playsAlbum(matches: List<Song>) =
        runTest {
            val sent = dispatch(HomeEvent.AlbumPlayPause(thriller), filtered(matches))
            assertEquals(listOf(PlayerEvent.PlaySongs(thrillerSongs, 0)), sent.playerEvents)
        }

    private fun queuesAlbum(matches: List<Song>) =
        runTest {
            val sent = dispatch(HomeEvent.AlbumAddToQueue(thriller), filtered(matches))
            assertEquals(listOf(PlayerEvent.AddSongsToQueue(thrillerSongs)), sent.playerEvents)
        }

    private fun addsAlbum(matches: List<Song>) =
        runTest {
            val sent = dispatch(HomeEvent.AlbumAddToPlaylist(thriller), filtered(matches))
            assertEquals(listOf(thrillerSongs.map { it.id }), sent.playlistAdds)
        }

    private fun playsArtist(matches: List<Song>) =
        runTest {
            val sent = dispatch(HomeEvent.ArtistPlayPause("MJ"), filtered(matches))
            assertEquals(listOf(PlayerEvent.PlaySongs(mjSongs, 0)), sent.playerEvents)
        }

    /** The library state with a filter on Songs that finds [matches]. */
    private fun TestScope.filtered(matches: List<Song>): LibraryUiState.Loaded {
        repository.songMatches = matches
        viewModel.onSearchQueryChanged(LibraryTab.SONGS, "typed")
        backgroundScope.launch { viewModel.uiState.collect() }
        runCurrent()
        return loaded()
    }

    private fun loaded() = viewModel.uiState.value as LibraryUiState.Loaded

    private class Sent(
        val playerEvents: List<PlayerEvent>,
        val playlistAdds: List<List<Long>>,
    )

    private fun dispatch(
        event: HomeEvent,
        library: LibraryUiState.Loaded,
    ): Sent {
        val playerEvents = mutableListOf<PlayerEvent>()
        val playlistAdds = mutableListOf<List<Long>>()
        val player = mockk<PlayerViewModel>(relaxed = true)
        every { player.onEvent(capture(playerEvents)) } returns Unit
        handleHomeEvent(
            event = event,
            scope = TestScope(),
            libraryUiState = library,
            playerUiState = PlayerUiState(),
            libraryViewModel = viewModel,
            metadataViewModel = mockk(relaxed = true),
            playerViewModel = player,
            playlistViewModel = mockk(relaxed = true),
            onNavigateToAlbumDetail = {},
            onNavigateToArtistDetail = {},
            onNavigateToPlaylistDetail = { _, _ -> },
            onAddToPlaylist = { playlistAdds += it },
            onShowDetails = {},
            onRateSongs = {},
        )
        return Sent(playerEvents, playlistAdds)
    }

    private fun song(
        id: Long,
        title: String,
        album: String,
        artist: String = "MJ",
        albumArtist: String = "MJ",
        track: Int = 1,
    ) = Song(
        id = id,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        albumId = 1L,
        duration = 1000L,
        trackNumber = track,
        year = 2008,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
    )
}
