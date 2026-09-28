package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.albumKey
import com.jpishimwe.syncplayer.model.key
import com.jpishimwe.syncplayer.model.stableId
import com.jpishimwe.syncplayer.ui.components.LibraryGrid
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.albumTileSubtitle
import com.jpishimwe.syncplayer.ui.components.artistTileSubtitle

// The History facets for HistoryTabScreen.kt (issue #37 split). The Songs facet is a plain list,
// still a LazyListScope extension (the technique NavGraphDestinations.kt uses for NavGraphBuilder);
// the Albums/Artists facets are two-column grids and since #72 delegate to the shared LibraryGrid.

internal fun LazyListScope.historySongsItems(
    recentSongs: List<Song>,
    currentSongId: Long?,
    isPlaying: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onArtistClick: (artistName: String) -> Unit,
    onAlbumClick: (AlbumKey) -> Unit,
) {
    itemsIndexed(recentSongs, key = { _, song -> "song_" + song.id }) { index, song ->
        SongItem(
            song = song,
            onClick = { onSongClick(recentSongs, index) },
            isPlaying = song.id == currentSongId && isPlaying,
            menuActions =
                listOf(
                    SongMenuAction.PlayNext,
                    SongMenuAction.AddToQueue,
                    SongMenuAction.AddToPlaylist,
                    SongMenuAction.GoToArtist,
                    SongMenuAction.GoToAlbum,
                ),
            onMenuAction = { action ->
                when (action) {
                    SongMenuAction.PlayNext -> onPlayNext(song)
                    SongMenuAction.AddToQueue -> onAddToQueue(song)
                    SongMenuAction.AddToPlaylist ->
                        onAddToPlaylist(listOf(song.id))
                    SongMenuAction.GoToArtist -> onArtistClick(song.artist)
                    SongMenuAction.GoToAlbum ->
                        onAlbumClick(song.albumKey)
                    else -> {}
                }
            },
        )
    }
}

@Composable
internal fun HistoryAlbumsGrid(
    recentAlbums: List<Album>,
    state: LazyGridState,
    currentAlbumKey: AlbumKey?,
    isPlaying: Boolean,
    isPlayerVisible: Boolean,
    onAlbumClick: (AlbumKey) -> Unit,
    onAlbumPlayPause: (AlbumKey) -> Unit,
    onAlbumAddToQueue: (AlbumKey) -> Unit,
    onAlbumAddToPlaylist: (AlbumKey) -> Unit,
    modifier: Modifier = Modifier,
) {
    LibraryGrid(
        items = recentAlbums,
        itemKey = { it.key.stableId },
        letterRuns = emptyList(),
        modifier = modifier,
        state = state,
        isPlayerVisible = isPlayerVisible,
    ) { album, tileModifier ->
        val playbackState =
            when {
                album.key != currentAlbumKey -> LibraryPlaybackState.None
                isPlaying -> LibraryPlaybackState.Playing
                else -> LibraryPlaybackState.Paused
            }

        LibraryTile(
            name = album.name,
            subtitle = albumTileSubtitle(album.artist, album.songCount),
            coverUri = album.albumArtUri,
            playbackState = playbackState,
            onPlayPause = { onAlbumPlayPause(album.key) },
            onClick = { onAlbumClick(album.key) },
            modifier = tileModifier,
            menuContent = { onDismiss ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.album_menu_add_to_queue)) },
                    onClick = {
                        onDismiss()
                        onAlbumAddToQueue(album.key)
                    },
                )
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.album_menu_add_to_playlist)) },
                    onClick = {
                        onDismiss()
                        onAlbumAddToPlaylist(album.key)
                    },
                )
            },
        )
    }
}

@Composable
internal fun HistoryArtistsGrid(
    recentArtists: List<Artist>,
    artistSongs: List<Song>,
    state: LazyGridState,
    currentArtistName: String?,
    isPlaying: Boolean,
    isPlayerVisible: Boolean,
    onArtistClick: (artistName: String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    LibraryGrid(
        items = recentArtists,
        itemKey = { it.name },
        letterRuns = emptyList(),
        modifier = modifier,
        state = state,
        isPlayerVisible = isPlayerVisible,
    ) { artist, tileModifier ->
        val thisArtistSongs =
            remember(artistSongs, artist.name) {
                artistSongs.filter { it.artist == artist.name }
            }
        val playbackState =
            when {
                artist.name != currentArtistName -> LibraryPlaybackState.None
                isPlaying -> LibraryPlaybackState.Playing
                else -> LibraryPlaybackState.Paused
            }

        LibraryTile(
            name = artist.name,
            subtitle = artistTileSubtitle(artist.songCount, artist.albumCount),
            coverUri = artist.artUri,
            playbackState = playbackState,
            onPlayPause = { onArtistPlayPause(artist.name) },
            onClick = { onArtistClick(artist.name) },
            modifier = tileModifier,
            menuContent = { onDismiss ->
                listOf(
                    R.string.artist_menu_play_all to { onSongClick(thisArtistSongs, 0) },
                    R.string.artist_menu_shuffle to { onShufflePlay(thisArtistSongs) },
                    R.string.artist_menu_add_to_playlist to
                        { onAddToPlaylist(thisArtistSongs.map { it.id }) },
                    R.string.artist_menu_go_to_artist to { onArtistClick(artist.name) },
                ).forEach { (labelRes, action) ->
                    DropdownMenuItem(
                        text = { Text(stringResource(labelRes)) },
                        onClick = {
                            onDismiss()
                            action()
                        },
                    )
                }
            },
        )
    }
}
