package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import org.junit.jupiter.api.Test

/** A playlist row's play button: it starts the playlist as itself, or pauses the one playing. */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeEventHandlerPlaylistTest {
    private val songs = listOf(song(1), song(2))
    private val player = mockk<PlayerViewModel>(relaxed = true)

    @Test
    fun `play on another playlist starts it, marked as that playlist`() {
        dispatch(PlayerUiState(currentPlaylistId = 3L))

        verify(exactly = 1) { player.onEvent(any()) }
        verify { player.onEvent(PlayerEvent.PlaySongs(songs, startIndex = 0, playlistId = 7L)) }
    }

    @Test
    fun `play on the current playlist pauses or resumes it`() {
        dispatch(PlayerUiState(currentPlaylistId = 7L))

        verify(exactly = 1) { player.onEvent(any()) }
        verify { player.onEvent(PlayerEvent.PlayPause) }
    }

    private fun dispatch(playerUiState: PlayerUiState) {
        val playlists =
            mockk<PlaylistViewModel>(relaxed = true) {
                every { getSongsForPlaylist(7L) } returns flowOf(songs)
            }
        handleHomeEvent(
            event = HomeEvent.PlayPlaylist(7L),
            scope = TestScope(UnconfinedTestDispatcher()),
            libraryUiState = LibraryUiState.Loading,
            playerUiState = playerUiState,
            libraryViewModel = mockk(relaxed = true),
            metadataViewModel = mockk(relaxed = true),
            playerViewModel = player,
            playlistViewModel = playlists,
            onNavigateToAlbumDetail = {},
            onNavigateToArtistDetail = {},
            onNavigateToPlaylistDetail = { _, _ -> },
            onAddToPlaylist = {},
            onShowDetails = {},
            onRateSongs = {},
        )
    }

    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 1000L,
            trackNumber = 1,
            year = 2008,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )
}
