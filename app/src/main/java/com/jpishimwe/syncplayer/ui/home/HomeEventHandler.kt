package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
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
    onShowDetails: (songId: Long) -> Unit,
    onRateSongs: (songIds: List<Long>) -> Unit,
) {
    val loaded = libraryUiState as? LibraryUiState.Loaded

    when (event) {
        HomeEvent.Retry -> libraryViewModel.refreshLibrary()

        is HomeEvent.SortOrderChanged ->
            changeSortOrder(event, libraryViewModel, metadataViewModel)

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

        is HomeEvent.ShowDetails -> onShowDetails(event.songId)

        is HomeEvent.RateSongs -> onRateSongs(event.songIds)

        is HomeEvent.OpenAlbum -> onNavigateToAlbumDetail(event.key)

        is HomeEvent.OpenArtist -> onNavigateToArtistDetail(event.artistName)

        is HomeEvent.OpenPlaylist ->
            onNavigateToPlaylistDetail(event.playlistId, event.playlistName)

        is HomeEvent.PlayPlaylist ->
            playPlaylist(event.playlistId, scope, playerUiState, playerViewModel, playlistViewModel)

        is HomeEvent.ArtistPlayPause ->
            playerViewModel.toggleOrPlay(
                isCurrent = event.artistName in playerUiState.currentSong.artistTiles(),
            ) {
                loaded?.songsByArtist?.get(event.artistName).orEmpty()
            }

        is HomeEvent.AlbumPlayPause ->
            playerViewModel.toggleOrPlay(playerUiState.currentSong?.albumKey == event.key) {
                albumSongs(loaded, event.key)
            }

        is HomeEvent.AlbumAddToQueue ->
            albumSongs(loaded, event.key)
                .takeIf { it.isNotEmpty() }
                ?.let { playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(it)) }

        is HomeEvent.AlbumAddToPlaylist ->
            albumSongs(loaded, event.key)
                .map { it.id }
                .takeIf { it.isNotEmpty() }
                ?.let(onAddToPlaylist)
    }
}

/**
 * One album tile's songs in disc-then-track order, or empty when the library is not loaded.
 * Matched on the [AlbumKey], so an album MediaStore split across several `albumId`s plays whole
 * (#129) -- filtering on the tile's representative id played only that id's share. Taken from the
 * whole library, so a filter typed on Songs does not shorten it (#325).
 */
internal fun albumSongs(
    loaded: LibraryUiState.Loaded?,
    key: AlbumKey,
) = loaded
    ?.allSongs
    ?.filter { it.albumKey == key }
    ?.inAlbumOrder()
    .orEmpty()

private fun changeSortOrder(
    event: HomeEvent.SortOrderChanged,
    libraryViewModel: LibraryViewModel,
    metadataViewModel: MetadataViewModel,
) {
    when (event.tab) {
        LibraryTab.ALBUMS -> libraryViewModel.onAlbumSortOrder(event.order)
        LibraryTab.ARTISTS -> libraryViewModel.onArtistSortOrder(event.order)
        LibraryTab.FAVORITES -> metadataViewModel.onFavoriteSortOrder(event.order)
        else -> libraryViewModel.onSortOrder(event.order)
    }
}

/** The playlist tile's play button: pause/resume when it is the playing playlist, else load it. */
private fun playPlaylist(
    playlistId: Long,
    scope: CoroutineScope,
    playerUiState: PlayerUiState,
    playerViewModel: PlayerViewModel,
    playlistViewModel: PlaylistViewModel,
) {
    if (playlistId == playerUiState.currentPlaylistId) {
        playerViewModel.onEvent(PlayerEvent.PlayPause)
        return
    }
    scope.launch {
        val songs = playlistViewModel.getSongsForPlaylist(playlistId).first()
        if (songs.isNotEmpty()) {
            playerViewModel.onEvent(PlayerEvent.PlaySongs(songs, playlistId = playlistId))
        }
    }
}

/**
 * The artist tiles this song belongs to: its track artist's and its album artist's, as
 * [LibraryUiState.Loaded.songsByArtist] lists it. Both show as playing.
 */
internal fun Song?.artistTiles(): Set<String> = setOfNotNull(this?.artist, this?.albumArtist)

/** Play/pause when [isCurrent], otherwise start [songs] from the top (nothing if it is empty). */
private inline fun PlayerViewModel.toggleOrPlay(
    isCurrent: Boolean,
    songs: () -> List<Song>,
) {
    if (isCurrent) {
        onEvent(PlayerEvent.PlayPause)
        return
    }
    val list = songs()
    if (list.isNotEmpty()) onEvent(PlayerEvent.PlaySongs(list, 0))
}
