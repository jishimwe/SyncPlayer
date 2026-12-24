package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Details and Rate from a library tab reach their panels and never the player (#215). */
class HomeEventHandlerRatingTest {
    private val player = mockk<PlayerViewModel>(relaxed = true)
    private val calls = mutableListOf<String>()

    @Test
    fun `details and rate go to their own handlers and leave the player alone`() {
        dispatch(HomeEvent.ShowDetails(7L))
        dispatch(HomeEvent.RateSongs(listOf(3L, 1L)))

        assertEquals(listOf("details:7", "rate:[3, 1]"), calls)
        verify(exactly = 0) { player.onEvent(any()) }
    }

    private fun dispatch(event: HomeEvent) =
        handleHomeEvent(
            event = event,
            scope = TestScope(),
            libraryUiState = LibraryUiState.Loading,
            playerUiState = PlayerUiState(),
            libraryViewModel = mockk(relaxed = true),
            metadataViewModel = mockk(relaxed = true),
            playerViewModel = player,
            playlistViewModel = mockk(relaxed = true),
            onNavigateToAlbumDetail = {},
            onNavigateToArtistDetail = {},
            onNavigateToPlaylistDetail = { _, _ -> },
            onAddToPlaylist = {},
            onShowDetails = { calls += "details:$it" },
            onRateSongs = { calls += "rate:$it" },
        )
}
