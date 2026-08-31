package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.AlbumGridItem
import com.jpishimwe.syncplayer.ui.components.AlbumPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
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

    // The strip is a sibling above the grid, not an overlay on top of it. A sticky header pins
    // to the top of the viewport behind an overlay's own content padding, which would hide it
    // for as long as it is stuck (task 16f) -- Waves 3 and 4 both follow the arrangement task 16
    // corrected Songs to.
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
            // Filtering to zero results must not strand the user without a way to clear the
            // filter, so the strip above stays mounted -- only the grid area is replaced.
            EmptyState(isFiltered = query.isNotEmpty())
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding =
                    PaddingValues(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        bottom = MiniPlayerPeek,
                    ),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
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

/**
 * The letter runs the sticky headers are built from. Both of this screen's sort options
 * ([SortOrder.BY_ALBUM], [SortOrder.BY_ARTIST]) are alphabetic, so unlike Songs and Artists there
 * is no numeric sort to hide headers under -- they always render.
 */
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

/** Keeps a header out of a tile's reuse pool; without it both sides share the null content type. */
private const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

/**
 * Emits the tiles, headed by sticky letter headers when [runs] is non-empty.
 * `LazyGridScope.stickyHeader` is full-span (task 24k), so each letter starts a fresh row. The
 * grid addresses albums by [Album.id] rather than list position, so 16g's index hazard -- a
 * `groupBy` reordering rows out from under their own indices -- does not apply here.
 */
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
    val tile: @Composable (Int) -> Unit = { index ->
        val album = albums[index]
        val playbackState =
            when {
                album.id != currentAlbumId -> AlbumPlaybackState.Default
                isCurrentlyPlaying -> AlbumPlaybackState.Playing
                else -> AlbumPlaybackState.Paused
            }
        AlbumGridItem(
            album = album,
            onClick = { onAlbumClick(album.id, album.name) },
            playbackState = playbackState,
            onPlayClick = { onAlbumPlayPause(album.id) },
            onAddToQueue = { onAlbumAddToQueue(album.id) },
            onAddToPlaylist = { onAlbumAddToPlaylist(album.id) },
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
    }

    if (runs.isEmpty()) {
        items(count = albums.size, key = { albums[it].id }) { index -> tile(index) }
        return
    }

    runs.forEach { run ->
        // Keyed on the start index, not the letter: a letter can legitimately head two runs, and
        // duplicate keys are a crash rather than a cosmetic problem.
        stickyHeader(
            key = "letter_${run.startIndex}",
            contentType = LETTER_HEADER_CONTENT_TYPE,
        ) { LetterHeader(run.letter) }
        items(
            count = run.size,
            key = { albums[run.startIndex + it].id },
        ) { offset -> tile(run.startIndex + offset) }
    }
}

/**
 * Same type and colour as `SongsTabScreen`'s letter header (task 24k: headlineSmall/200 at 50%
 * onSurface), but without its own horizontal spine padding. This grid's `contentPadding` already
 * insets full-span items to the 16dp spine, so repeating it here put the header at 32dp
 * (GRID-1, issue #27).
 */
@Composable
private fun LetterHeader(letter: Char) {
    Text(
        text = letter.toString(),
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraLight),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = Opacity.inactivePivot),
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(vertical = Spacing.sm),
    )
}

/**
 * An empty library and a filter that matched nothing are different situations that read as one
 * another under a single message, so each gets its own wording.
 */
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
