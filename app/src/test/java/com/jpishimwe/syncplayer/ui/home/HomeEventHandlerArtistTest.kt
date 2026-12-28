package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * An artist tile is named after the album artist, so its actions must reach songs credited to that
 * name in either column, as the artist page does. Matching the track artist alone dropped every
 * "feat." track, and left a "Various Artists" tile with nothing to play.
 */
class HomeEventHandlerArtistTest {
    private val solo = song(1, artist = "MJ", albumArtist = "MJ")
    private val featuring = song(2, artist = "MJ feat. Guest", albumArtist = "MJ")
    private val onCompilation = song(3, artist = "MJ", albumArtist = "Various Artists")
    private val other = song(4, artist = "Other", albumArtist = "Various Artists")

    private val library =
        LibraryUiState.Loaded(
            songs = listOf(solo, featuring, onCompilation, other),
            albums = emptyList(),
            artists = emptyList(),
        )

    @Test
    fun `an artist's songs match the track artist or the album artist, once each`() {
        assertEquals(listOf(solo, featuring, onCompilation), library.songsByArtist["MJ"])
        assertEquals(listOf(onCompilation, other), library.songsByArtist["Various Artists"])
    }

    @Test
    fun `play on an idle artist tile plays the same songs`() {
        val player = playPause("Various Artists", PlayerUiState())

        verify { player.onEvent(PlayerEvent.PlaySongs(listOf(onCompilation, other), 0)) }
    }

    @Test
    fun `the button pauses a song that either of its artist tiles started`() {
        listOf("MJ" to featuring, "Various Artists" to other, "MJ" to onCompilation)
            .forEach { (tile, playing) ->
                val player = playPause(tile, PlayerUiState(currentSong = playing))

                verify { player.onEvent(PlayerEvent.PlayPause) }
                verify(exactly = 0) { player.onEvent(ofType<PlayerEvent.PlaySongs>()) }
            }
    }

    private fun playPause(
        artistName: String,
        playerUiState: PlayerUiState,
    ): PlayerViewModel {
        val player = mockk<PlayerViewModel>(relaxed = true)
        handleHomeEvent(
            event = HomeEvent.ArtistPlayPause(artistName),
            scope = TestScope(),
            libraryUiState = library,
            playerUiState = playerUiState,
            libraryViewModel = mockk(relaxed = true),
            metadataViewModel = mockk(relaxed = true),
            playerViewModel = player,
            playlistViewModel = mockk(relaxed = true),
            onNavigateToAlbumDetail = {},
            onNavigateToArtistDetail = {},
            onNavigateToPlaylistDetail = { _, _ -> },
            onAddToPlaylist = {},
            onShowDetails = {},
            onRateSongs = {},
        )
        return player
    }

    private fun song(
        id: Long,
        artist: String,
        albumArtist: String,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        albumArtist = albumArtist,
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
