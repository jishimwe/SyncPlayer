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
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.LibraryGrid
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.albumTileSubtitle
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.LetterRun
import com.jpishimwe.syncplayer.util.letterRuns
import com.jpishimwe.syncplayer.util.toLetterKey

/** State unwrapper: hands the plain lists off to [AlbumsTabScreenContent] (issue #77). */
@Composable
fun AlbumsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentAlbumId: Long?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    totalCount: Int,
    onAlbumClick: (Long, String) -> Unit,
    onPlaySongs: (songs: List<Song>, startIndex: Int) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    AlbumsTabScreenContent(
        albums = libraryUiState.albums,
        allSongs = libraryUiState.songs,
        currentAlbumId = currentAlbumId,
        isCurrentlyPlaying = isCurrentlyPlaying,
        sortOrder = sortOrder,
        onSortOrderChanged = onSortOrderChanged,
        query = query,
        onQueryChange = onQueryChange,
        onShufflePlay = onShufflePlay,
        totalCount = totalCount,
        onAlbumClick = onAlbumClick,
        onPlaySongs = onPlaySongs,
        onAlbumPlayPause = onAlbumPlayPause,
        onAlbumAddToQueue = onAlbumAddToQueue,
        onAlbumAddToPlaylist = onAlbumAddToPlaylist,
        modifier = modifier,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

@Composable
fun AlbumsTabScreenContent(
    albums: List<Album>,
    allSongs: List<Song>,
    currentAlbumId: Long?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    totalCount: Int,
    onAlbumClick: (Long, String) -> Unit,
    onPlaySongs: (songs: List<Song>, startIndex: Int) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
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
                itemKey = { it.id },
                letterRuns = runs,
                modifier = Modifier.weight(1f),
            ) { album, tileModifier ->
                val playbackState =
                    when {
                        album.id != currentAlbumId -> LibraryPlaybackState.None
                        isCurrentlyPlaying -> LibraryPlaybackState.Playing
                        else -> LibraryPlaybackState.Paused
                    }

                LibraryTile(
                    name = album.name,
                    subtitle = albumTileSubtitle(album.artist, album.songCount),
                    coverUri = album.albumArtUri,
                    playbackState = playbackState,
                    onPlayPause = { onAlbumPlayPause(album.id) },
                    onClick = { onAlbumClick(album.id, album.name) },
                    modifier = tileModifier,
                    sharedElementKey = "album_art_${album.id}",
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    menuContent = { onDismiss ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.album_menu_add_to_queue)) },
                            onClick = {
                                onDismiss()
                                onAlbumAddToQueue(album.id)
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.album_menu_add_to_playlist)) },
                            onClick = {
                                onDismiss()
                                onAlbumAddToPlaylist(album.id)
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
            currentAlbumId = null,
            isCurrentlyPlaying = false,
            sortOrder = SortOrder.BY_ALBUM,
            onSortOrderChanged = {},
            query = "",
            onQueryChange = {},
            onShufflePlay = {},
            totalCount = 2,
            onAlbumClick = { _, _ -> },
            onPlaySongs = { _, _ -> },
            onAlbumPlayPause = {},
            onAlbumAddToQueue = {},
            onAlbumAddToPlaylist = {},
        )
    }
}
