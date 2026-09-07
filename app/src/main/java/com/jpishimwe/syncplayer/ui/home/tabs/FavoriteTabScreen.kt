package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.matchesFilter

private val faveSortOptions =
    listOf(SortOrder.BY_TITLE, SortOrder.BY_ARTIST, SortOrder.BY_PLAY_COUNT)

/** State unwrapper: hands the favourites list off to [FavoriteTabScreenContent] (issue #77). */
@Composable
fun FavoriteTabScreen(
    metadataUiState: MetadataUiState.Loaded,
    currentSongId: Long?,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    FavoriteTabScreenContent(
        favorites = metadataUiState.favorites,
        currentSongId = currentSongId,
        sortOrder = sortOrder,
        onSortOrderChanged = onSortOrderChanged,
        query = query,
        onQueryChange = onQueryChange,
        onShufflePlay = onShufflePlay,
        onSongClick = onSongClick,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onAddToPlaylist = onAddToPlaylist,
        onNavigateToArtist = onNavigateToArtist,
        onNavigateToAlbum = onNavigateToAlbum,
        modifier = modifier,
    )
}

@Composable
fun FavoriteTabScreenContent(
    favorites: List<Song>,
    currentSongId: Long?,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
) {
    // MetadataViewModel already sorts `favorites` by this same sortOrder (task 32c) — re-sorting
    // here duplicated that work under a different, disagreeing rule (no `.lowercase()` on title),
    // which is why Faves used to order the same songs differently from Songs. Filtering is the
    // only thing left to do: nothing upstream filters this list, since LibraryViewModel's
    // searchSongs covers the Songs tab only and favourites arrive from MetadataUiState already
    // sorted but unfiltered. Filtering preserves the incoming order, so `visible` stays sorted.
    val visible =
        remember(favorites, query) {
            favorites.filter { it.matchesFilter(query) }
        }

    // The strip stays mounted whatever the list does — filtering to zero results must not take
    // away the only control able to clear the filter. Same rule as the Songs tab (task 16e).
    Column(modifier = modifier.fillMaxSize()) {
        LibraryStrip(
            query = query,
            onQueryChange = onQueryChange,
            filteredCount = visible.size,
            totalCount = favorites.size,
            selectedSort = sortOrder,
            onSortClick = onSortOrderChanged,
            // Ordered list — the player shuffles and the toggle reflects it (issue #67 part 2).
            onShuffle = { onShufflePlay(visible) },
            sortOptions = faveSortOptions,
            modifier = Modifier.fillMaxWidth(),
        )

        if (visible.isEmpty()) {
            // "No favourites yet" and "nothing matched your filter" are different situations, and
            // the first is instructional — it tells you how to make a favourite. Showing that to
            // someone who simply mistyped a filter would be misleading.
            LibraryEmptyState(
                stringResource(
                    if (favorites.isNotEmpty()) {
                        R.string.empty_favorites_filtered
                    } else {
                        R.string.empty_favorites
                    },
                ),
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                // currentSongId is null exactly when playerUiState.currentSong is (HomeScreen.kt),
                // which is the same condition NavGraph.kt gates the mini player's presence on.
                contentPadding =
                    PaddingValues(
                        bottom = rememberMiniPlayerInset(isPlayerVisible = currentSongId != null),
                    ),
            ) {
                itemsIndexed(visible, key = { _, song -> song.id }) { index, song ->
                    SongItem(
                        song = song,
                        onClick = { onSongClick(visible, index) },
                        // The row marks the current track; the mini player carries transport state.
                        isPlaying = song.id == currentSongId,
                        variant = SongItemVariant.Default,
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
                                SongMenuAction.AddToPlaylist -> onAddToPlaylist(listOf(song.id))
                                SongMenuAction.GoToArtist -> onNavigateToArtist(song.artist)
                                SongMenuAction.GoToAlbum ->
                                    onNavigateToAlbum(song.albumId, song.album)
                                else -> {}
                            }
                        },
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun FavoriteTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        FavoriteTabScreenContent(
            favorites =
                listOf(
                    Song(
                        id = 1,
                        title = "Imagine",
                        artist = "John Lennon",
                        albumArtist = "John Lennon",
                        album = "Imagine",
                        albumId = 1,
                        duration = 183000,
                        trackNumber = 1,
                        year = 1971,
                        dateAdded = 0,
                        contentUri = null,
                        albumArtUri = null,
                        rating = 5,
                    ),
                ),
            currentSongId = null,
            sortOrder = SortOrder.BY_TITLE,
            onSortOrderChanged = {},
            query = "",
            onQueryChange = {},
            onShufflePlay = {},
            onSongClick = { _, _ -> },
            onPlayNext = {},
            onAddToQueue = {},
            onAddToPlaylist = {},
            onNavigateToArtist = {},
            onNavigateToAlbum = { _, _ -> },
        )
    }
}
