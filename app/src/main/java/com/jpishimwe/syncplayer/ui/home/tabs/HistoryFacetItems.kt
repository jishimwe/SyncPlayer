package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.albumTileSubtitle
import com.jpishimwe.syncplayer.ui.components.artistTileSubtitle
import com.jpishimwe.syncplayer.ui.theme.Spacing

// The three facets' LazyListScope content for HistoryTabScreen.kt (issue #37 split), as
// LazyListScope extensions -- the same technique NavGraphDestinations.kt uses for NavGraphBuilder.

internal fun LazyListScope.historySongsItems(
    recentSongs: List<Song>,
    currentSongId: Long?,
    isPlaying: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onArtistClick: (artistName: String) -> Unit,
    onAlbumClick: (albumId: Long, albumName: String) -> Unit,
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
                        onAlbumClick(song.albumId, song.album)
                    else -> {}
                }
            },
        )
    }
}

internal fun LazyListScope.historyAlbumsItems(
    albumRows: List<List<Album>>,
    currentAlbumId: Long?,
    isPlaying: Boolean,
    onAlbumClick: (albumId: Long, albumName: String) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
) {
    items(albumRows.size, key = { "album_row_$it" }) { rowIndex ->
        val rowAlbums = albumRows[rowIndex]
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            rowAlbums.forEach { album ->
                val playbackState =
                    when {
                        album.id != currentAlbumId -> LibraryPlaybackState.None
                        isPlaying -> LibraryPlaybackState.Playing
                        else -> LibraryPlaybackState.Paused
                    }

                LibraryTile(
                    name = album.name,
                    subtitle = albumTileSubtitle(album.artist, album.songCount),
                    coverUri = album.albumArtUri,
                    playbackState = playbackState,
                    onPlayPause = { onAlbumPlayPause(album.id) },
                    onClick = { onAlbumClick(album.id, album.name) },
                    modifier = Modifier.weight(1f),
                    menuContent = { onDismiss ->
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.album_menu_add_to_queue))
                            },
                            onClick = {
                                onDismiss()
                                onAlbumAddToQueue(album.id)
                            },
                        )
                        DropdownMenuItem(
                            text = {
                                Text(stringResource(R.string.album_menu_add_to_playlist))
                            },
                            onClick = {
                                onDismiss()
                                onAlbumAddToPlaylist(album.id)
                            },
                        )
                    },
                )
            }
            if (rowAlbums.size < 2) Spacer(Modifier.weight(1f))
        }
    }
}

internal fun LazyListScope.historyArtistsItems(
    artistRows: List<List<Artist>>,
    artistSongs: List<Song>,
    currentArtistName: String?,
    isPlaying: Boolean,
    onArtistClick: (artistName: String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
) {
    items(artistRows.size, key = { "artist_row_$it" }) { rowIndex ->
        val rowArtists = artistRows[rowIndex]
        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            rowArtists.forEach { artist ->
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
                    modifier = Modifier.weight(1f),
                    menuContent = { onDismiss ->
                        listOf(
                            R.string.artist_menu_play_all to
                                { onSongClick(thisArtistSongs, 0) },
                            R.string.artist_menu_shuffle to
                                { onShufflePlay(thisArtistSongs) },
                            R.string.artist_menu_add_to_playlist to
                                {
                                    onAddToPlaylist(thisArtistSongs.map { it.id })
                                },
                            R.string.artist_menu_go_to_artist to
                                { onArtistClick(artist.name) },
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
            if (rowArtists.size < 2) Spacer(Modifier.weight(1f))
        }
    }
}
