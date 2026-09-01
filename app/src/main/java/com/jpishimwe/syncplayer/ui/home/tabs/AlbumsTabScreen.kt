package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LetterHeader
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.LetterRun
import com.jpishimwe.syncplayer.util.letterRuns
import com.jpishimwe.syncplayer.util.toLetterKey

@Composable
fun AlbumsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentAlbumId: Long?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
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
    val albums = libraryUiState.albums
    val runs = rememberAlbumLetterRuns(albums, sortOrder)

    Column(modifier = modifier.fillMaxSize()) {
        LibraryStrip(
            query = query,
            onQueryChange = onQueryChange,
            filteredCount = albums.size,
            totalCount = totalCount,
            selectedSort = sortOrder,
            onSortClick = onSortOrderChanged,
            onShuffle = { onPlaySongs(libraryUiState.songs.shuffled(), 0) },
            modifier = Modifier.fillMaxWidth(),
            sortOptions = listOf(SortOrder.BY_ALBUM, SortOrder.BY_ARTIST),
        )

        if (albums.isEmpty()) {
            EmptyState(isFiltered = query.isNotEmpty())
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                albumTiles(
                    albums = albums,
                    runs = runs,
                    currentAlbumId = currentAlbumId,
                    isCurrentlyPlaying = isCurrentlyPlaying,
                    onAlbumClick = onAlbumClick,
                    onAlbumPlayPause = onAlbumPlayPause,
                    onAlbumAddToQueue = onAlbumAddToQueue,
                    onAlbumAddToPlaylist = onAlbumAddToPlaylist,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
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

private const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

private fun LazyGridScope.albumTiles(
    albums: List<Album>,
    runs: List<LetterRun>,
    currentAlbumId: Long?,
    isCurrentlyPlaying: Boolean,
    onAlbumClick: (Long, String) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val tile: @Composable (index: Int, column: Int) -> Unit = { index, column ->
        val album = albums[index]
        val playbackState =
            when {
                album.id != currentAlbumId -> LibraryPlaybackState.None
                isCurrentlyPlaying -> LibraryPlaybackState.Playing
                else -> LibraryPlaybackState.Paused
            }

        val subtitle =
            album.artist + stringResource(R.string.song_separator) +
                pluralStringResource(
                    R.plurals.song_count_label,
                    album.songCount,
                    album.songCount,
                )

        LibraryTile(
            name = album.name,
            subtitle = subtitle,
            coverUri = album.albumArtUri,
            playbackState = playbackState,
            onPlayPause = { onAlbumPlayPause(album.id) },
            onClick = { onAlbumClick(album.id, album.name) },
            modifier =
                when (column) {
                    0 -> Modifier.padding(start = 16.dp)
                    else -> Modifier.padding(end = 16.dp)
                },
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

    if (runs.isEmpty()) {
        items(count = albums.size, key = { albums[it].id }) { index -> tile(index, index % 2) }
        return
    }

    runs.forEach { run ->
        stickyHeader(
            key = "letter_${run.startIndex}",
            contentType = LETTER_HEADER_CONTENT_TYPE,
        ) { LetterHeader(run.letter) }
        items(
            count = run.size,
            key = { albums[run.startIndex + it].id },
        ) { offset -> tile(run.startIndex + offset, offset % 2) }
    }
}

@Composable
private fun ColumnScope.EmptyState(isFiltered: Boolean) {
    Box(
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(
                if (isFiltered) R.string.empty_albums_filtered else R.string.empty_albums,
            ),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun AlbumsTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        AlbumsTabScreen(
            libraryUiState =
                LibraryUiState.Loaded(
                    songs = emptyList(),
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
                    artists = emptyList(),
                ),
            currentAlbumId = null,
            isCurrentlyPlaying = false,
            sortOrder = SortOrder.BY_ALBUM,
            onSortOrderChanged = {},
            query = "",
            onQueryChange = {},
            totalCount = 2,
            onAlbumClick = { _, _ -> },
            onPlaySongs = { _, _ -> },
            onAlbumPlayPause = {},
            onAlbumAddToQueue = {},
            onAlbumAddToPlaylist = {},
        )
    }
}
