package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.test.TestScope
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * An album tile's actions act on the whole album, by its [AlbumKey] -- #129's shape, one album
 * MediaStore split across three `albumId`s with overlapping discs. Filtering on the tile's
 * representative id played two of its six songs; comparing ids told a playing tile it was idle.
 */
class HomeEventHandlerAlbumTest {
    private val ultimate = AlbumKey("Ultimate", "MJ")

    private val library =
        LibraryUiState.Loaded(
            songs =
                listOf(
                    song(1, "d3t2", albumId = 700, disc = 3, track = 2),
                    song(2, "d2t1", albumId = 400, disc = 2, track = 1),
                    song(3, "d4t1", albumId = 900, disc = 4, track = 1),
                    song(4, "d3t1", albumId = 400, disc = 3, track = 1),
                    song(5, "other", albumId = 400, album = "Different"),
                    song(6, "guest", albumId = 700, albumArtist = "Guest"),
                ),
            albums = emptyList(),
            artists = emptyList(),
        )

    @Test
    fun `albumSongs takes the whole keyed album across its ids, in disc then track order`() {
        val titles = albumSongs(library, ultimate).map { it.title }
        assertEquals(listOf("d2t1", "d3t1", "d3t2", "d4t1"), titles)
    }

    @Test
    fun `albumSongs is empty before the library loads`() {
        assertTrue(albumSongs(null, ultimate).isEmpty())
    }

    @Test
    fun `play-pause on a tile whose album is playing under a non-lowest id pauses`() {
        val player = mockk<PlayerViewModel>(relaxed = true)
        val playing = PlayerUiState(currentSong = library.songs.first { it.albumId == 900L })

        dispatch(HomeEvent.AlbumPlayPause(ultimate), playing, player)

        verify { player.onEvent(PlayerEvent.PlayPause) }
        verify(exactly = 0) { player.onEvent(ofType<PlayerEvent.PlaySongs>()) }
    }

    @Test
    fun `play-pause on an idle tile plays the whole album from its first disc`() {
        val player = mockk<PlayerViewModel>(relaxed = true)

        dispatch(HomeEvent.AlbumPlayPause(ultimate), PlayerUiState(), player)

        verify { player.onEvent(PlayerEvent.PlaySongs(albumSongs(library, ultimate), 0)) }
    }

    private fun dispatch(
        event: HomeEvent,
        playerUiState: PlayerUiState,
        player: PlayerViewModel,
    ) = handleHomeEvent(
        event = event,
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

    private fun song(
        id: Long,
        title: String,
        albumId: Long,
        disc: Int = 1,
        track: Int = 1,
        album: String = "Ultimate",
        albumArtist: String = "MJ",
    ) = Song(
        id = id,
        title = title,
        artist = "MJ",
        albumArtist = albumArtist,
        album = album,
        albumId = albumId,
        duration = 1000L,
        trackNumber = track,
        disc = disc,
        year = 2008,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
    )
}
