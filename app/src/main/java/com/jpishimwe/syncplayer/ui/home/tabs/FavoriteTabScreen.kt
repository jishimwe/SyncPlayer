package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.RowFigure
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.playCountFigure
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.components.rememberPlayCountSections
import com.jpishimwe.syncplayer.ui.components.songSections
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.matchesFilter

private val faveSortOptions =
    listOf(SortOrder.BY_TITLE, SortOrder.BY_ARTIST, SortOrder.BY_PLAY_COUNT)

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
    onNavigateToAlbum: (AlbumKey) -> Unit,
    modifier: Modifier = Modifier,
    onShowDetails: (songId: Long) -> Unit = {},
    selection: SelectionState<Long>? = null,
) {
    val selecting = selection?.isActive == true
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

    val byPlayCount = sortOrder == SortOrder.BY_PLAY_COUNT
    val playCountSections = rememberPlayCountSections(visible)

    // The strip stays mounted whatever the list does — filtering to zero results must not take
    // away the only control able to clear the filter. Same rule as the Songs tab (task 16e).
    val menu =
        SongMenu(
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onGoToArtist = onNavigateToArtist,
            onGoToAlbum = onNavigateToAlbum,
        )
    Column(modifier = modifier.fillMaxSize()) {
        // Select mode replaces everything above the list, the filter field included (plan 7).
        if (!selecting) {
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
        }

        if (visible.isEmpty()) {
            // "No favourites yet" and "nothing matched your filter" are different situations, and
            // the first is instructional — it tells you how to make a favourite. Showing that to
            // someone who simply mistyped a filter would be misleading.
            LibraryEmptyState(
                if (favorites.isNotEmpty()) {
                    stringResource(R.string.empty_favorites_filtered)
                } else {
                    val threshold = Rating.FAVES_THRESHOLD.value
                    pluralStringResource(R.plurals.empty_favorites, threshold, threshold)
                },
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                // currentSongId is null exactly when playerUiState.currentSong is (HomeScreen.kt),
                // which is the same condition NavGraph.kt gates the mini player's presence on.
                contentPadding =
                    PaddingValues(
                        bottom =
                            rememberMiniPlayerInset(
                                isPlayerVisible = currentSongId != null && !selecting,
                            ),
                    ),
            ) {
                // Sorted by play count, Faves gets the same "Played" / "Never played" sections
                // and figure as Songs (list-row plan section 2); the other sorts stay flat.
                songSections(
                    visible,
                    if (byPlayCount) playCountSections else emptyList(),
                ) { index ->
                    val song = visible[index]
                    SongItem(
                        song = song,
                        onClick = {
                            if (selecting) {
                                selection.toggle(
                                    song.id,
                                )
                            } else {
                                onSongClick(visible, index)
                            }
                        },
                        selectMode = selecting,
                        checked = selection?.isSelected(song.id) == true,
                        onLongClick = selection?.let { { it.select(song.id) } },
                        // The row marks the current track; the mini player carries transport state.
                        isPlaying = song.id == currentSongId,
                        variant = SongItemVariant.Default,
                        menu = menu,
                        figure =
                            if (byPlayCount) {
                                playCountFigure(
                                    song,
                                )
                            } else {
                                RowFigure.Duration(song.duration)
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
            onNavigateToAlbum = {},
        )
    }
}
