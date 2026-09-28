package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.artSharedElementKey
import com.jpishimwe.syncplayer.model.key
import com.jpishimwe.syncplayer.model.stableId
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.LibraryGrid
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.albumTileSubtitle
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.LetterRun
import com.jpishimwe.syncplayer.util.letterRuns
import com.jpishimwe.syncplayer.util.toLetterKey

@Composable
fun AlbumsTabScreenContent(
    albums: List<Album>,
    allSongs: List<Song>,
    currentAlbumKey: AlbumKey?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    totalCount: Int,
    onAlbumClick: (AlbumKey) -> Unit,
    onPlaySongs: (songs: List<Song>, startIndex: Int) -> Unit,
    onAlbumPlayPause: (AlbumKey) -> Unit,
    onAlbumAddToQueue: (AlbumKey) -> Unit,
    onAlbumAddToPlaylist: (AlbumKey) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val runs = rememberAlbumLetterRuns(albums, sortOrder)

    Column(modifier = modifier.fillMaxSize()) {
        LibraryStrip(
            query = query,
            onQueryChange = onQueryChange,
            filteredCount = albums.size,
            totalCount = totalCount,
            selectedSort = sortOrder,
            onSortClick = onSortOrderChanged,
            // Ordered list — the player shuffles and the toggle reflects it (issue #67 part 2).
            onShuffle = { onShufflePlay(allSongs) },
            modifier = Modifier.fillMaxWidth(),
            sortOptions = listOf(SortOrder.BY_ALBUM, SortOrder.BY_ARTIST),
        )

        if (albums.isEmpty()) {
            val message =
                if (query.isNotEmpty()) R.string.empty_albums_filtered else R.string.empty_albums
            LibraryEmptyState(stringResource(message))
        } else {
            LibraryGrid(
                items = albums,
                itemKey = { it.key.stableId },
                letterRuns = runs,
                modifier = Modifier.weight(1f),
            ) { album, tileModifier ->
                val playbackState =
                    when {
                        album.key != currentAlbumKey -> LibraryPlaybackState.None
                        isCurrentlyPlaying -> LibraryPlaybackState.Playing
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
                    sharedElementKey = album.key.artSharedElementKey,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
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
    }
}

@Composable
private fun rememberAlbumLetterRuns(
    albums: List<Album>,
    sortOrder: SortOrder,
): List<LetterRun> =
    remember(albums, sortOrder) {
        val keySelector: (Album) -> Char =
            when (sortOrder) {
                SortOrder.BY_ARTIST -> { album -> album.artist.toLetterKey() }
                else -> { album -> album.name.toLetterKey() }
            }
        albums.letterRuns(keySelector)
    }

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun AlbumsTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        AlbumsTabScreenContent(
            albums =
                listOf(
                    Album(
                        id = 1,
                        name = "Abbey Road",
                        artist = "The Beatles",
                        songCount = 17,
                        albumArtUri = null,
                    ),
                    Album(
                        id = 2,
                        name = "Dark Side of the Moon",
                        artist = "Pink Floyd",
                        songCount = 10,
                        albumArtUri = null,
                    ),
                ),
            allSongs = emptyList(),
            currentAlbumKey = null,
            isCurrentlyPlaying = false,
            sortOrder = SortOrder.BY_ALBUM,
            onSortOrderChanged = {},
            query = "",
            onQueryChange = {},
            onShufflePlay = {},
            totalCount = 2,
            onAlbumClick = {},
            onPlaySongs = { _, _ -> },
            onAlbumPlayPause = {},
            onAlbumAddToQueue = {},
            onAlbumAddToPlaylist = {},
        )
    }
}
