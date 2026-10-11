package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.albumKey
import com.jpishimwe.syncplayer.model.inAlbumOrder
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.MetadataViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * The single `when` that routes a [HomeEvent] to the four activity-scoped ViewModels and the
 * NavGraph-hoisted navigation lambdas. Lifted out of `HomeScreen` verbatim (issue #77) — the
 * album / artist "filter the library by id, order by track, play" bodies are unchanged, only
 * relocated from per-callback lambdas into branches.
 *
 * [libraryUiState] and [playerUiState] are the current composition snapshots; the caller passes
 * them fresh on every dispatch.
 */
@Suppress("LongParameterList")
internal fun handleHomeEvent(
    event: HomeEvent,
    scope: CoroutineScope,
    libraryUiState: LibraryUiState,
    playerUiState: PlayerUiState,
    libraryViewModel: LibraryViewModel,
    metadataViewModel: MetadataViewModel,
    playerViewModel: PlayerViewModel,
    playlistViewModel: PlaylistViewModel,
    onNavigateToAlbumDetail: (AlbumKey) -> Unit,
    onNavigateToArtistDetail: (String) -> Unit,
    onNavigateToPlaylistDetail: (Long, String) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
) {
    val loaded = libraryUiState as? LibraryUiState.Loaded

    when (event) {
        HomeEvent.Retry -> libraryViewModel.refreshLibrary()

        is HomeEvent.SortOrderChanged ->
            when (event.tab) {
                LibraryTab.ALBUMS -> libraryViewModel.onAlbumSortOrder(event.order)
                LibraryTab.ARTISTS -> libraryViewModel.onArtistSortOrder(event.order)
                LibraryTab.FAVORITES -> metadataViewModel.onFavoriteSortOrder(event.order)
                else -> libraryViewModel.onSortOrder(event.order)
            }

        is HomeEvent.SearchQueryChanged ->
            libraryViewModel.onSearchQueryChanged(event.tab, event.query)

        is HomeEvent.PlaySongs ->
            playerViewModel.onEvent(PlayerEvent.PlaySongs(event.songs, event.index))

        is HomeEvent.ShufflePlay ->
            playerViewModel.onEvent(PlayerEvent.ShuffleSongs(event.songs))

        is HomeEvent.PlayNext -> playerViewModel.onEvent(PlayerEvent.PlayNext(event.song))

        is HomeEvent.AddToQueue -> playerViewModel.onEvent(PlayerEvent.AddToQueue(event.song))

        is HomeEvent.PlayNextSongs ->
            playerViewModel.onEvent(
                PlayerEvent.PlayNextSongs(event.songs),
            )

        is HomeEvent.AddSongsToQueue ->
            playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(event.songs))

        is HomeEvent.AddToPlaylist -> onAddToPlaylist(event.songIds)

        is HomeEvent.OpenAlbum -> onNavigateToAlbumDetail(event.key)

        is HomeEvent.OpenArtist -> onNavigateToArtistDetail(event.artistName)

        is HomeEvent.OpenPlaylist ->
            onNavigateToPlaylistDetail(event.playlistId, event.playlistName)

        is HomeEvent.PlayPlaylist ->
            if (event.playlistId == playerUiState.currentPlaylistId) {
                playerViewModel.onEvent(PlayerEvent.PlayPause)
            } else {
                scope.launch {
                    val songs = playlistViewModel.getSongsForPlaylist(event.playlistId).first()
                    if (songs.isNotEmpty()) {
                        playerViewModel.onEvent(
                            PlayerEvent.PlayPlaylist(songs, event.playlistId),
                        )
                    }
                }
            }

        is HomeEvent.ArtistPlayPause ->
            if (playerUiState.currentSong?.artist == event.artistName) {
                playerViewModel.onEvent(PlayerEvent.PlayPause)
            } else {
                val songs = loaded?.songs?.filter { it.artist == event.artistName }.orEmpty()
                if (songs.isNotEmpty()) {
                    playerViewModel.onEvent(PlayerEvent.PlaySongs(songs, 0))
                }
            }

        is HomeEvent.AlbumPlayPause ->
            if (playerUiState.currentSong?.albumKey == event.key) {
                playerViewModel.onEvent(PlayerEvent.PlayPause)
            } else {
                val songs = albumSongs(loaded, event.key)
                if (songs.isNotEmpty()) {
                    playerViewModel.onEvent(PlayerEvent.PlaySongs(songs, 0))
                }
            }

        is HomeEvent.AlbumAddToQueue -> {
            val songs = albumSongs(loaded, event.key)
            if (songs.isNotEmpty()) {
                playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(songs))
            }
        }

        is HomeEvent.AlbumAddToPlaylist -> {
            val songIds = albumSongs(loaded, event.key).map { it.id }
            if (songIds.isNotEmpty()) onAddToPlaylist(songIds)
        }
    }
}

/**
 * One album tile's songs in disc-then-track order, or empty when the library is not loaded.
 * Matched on the [AlbumKey], so an album MediaStore split across several `albumId`s plays whole
 * (#129) -- filtering on the tile's representative id played only that id's share.
 */
internal fun albumSongs(
    loaded: LibraryUiState.Loaded?,
    key: AlbumKey,
) = loaded
    ?.songs
    ?.filter { it.albumKey == key }
    ?.inAlbumOrder()
    .orEmpty()
