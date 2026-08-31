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
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.ArtistItem
import com.jpishimwe.syncplayer.ui.components.ArtistMenuAction
import com.jpishimwe.syncplayer.ui.components.ArtistPlaybackState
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
fun ArtistsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentArtistName: String?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    totalCount: Int,
    onArtistClick: (String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val artists = libraryUiState.artists
    val runs = rememberArtistLetterRuns(artists, sortOrder)

    // The strip is a sibling above the grid, not an overlay (task 16f) -- same arrangement as
    // Songs and Albums.
    Column(modifier = modifier.fillMaxSize()) {
        LibraryStrip(
            query = query,
            onQueryChange = onQueryChange,
            filteredCount = artists.size,
            totalCount = totalCount,
            selectedSort = sortOrder,
            onSortClick = onSortOrderChanged,
            onShuffle = { onSongClick(libraryUiState.songs.shuffled(), 0) },
            modifier = Modifier.fillMaxWidth(),
            sortOptions = listOf(SortOrder.BY_ARTIST, SortOrder.BY_PLAY_COUNT),
        )

        if (artists.isEmpty()) {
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
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                artistTiles(
                    artists = artists,
                    runs = runs,
                    currentArtistName = currentArtistName,
                    isCurrentlyPlaying = isCurrentlyPlaying,
                    songs = libraryUiState.songs,
                    onArtistClick = onArtistClick,
                    onArtistPlayPause = onArtistPlayPause,
                    onSongClick = onSongClick,
                    onAddToPlaylist = onAddToPlaylist,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        }
    }
}

/**
 * The letter runs the sticky headers are built from. Under [SortOrder.BY_PLAY_COUNT] this is
 * empty -- 16b's rule, that a numeric sort gets no headers, since a letter over a
 * play-count-ordered list would be a lie. The rail this replaces got this wrong: it built its
 * letters from the name regardless of sort order, so the Artists tab used to show an A-Z rail
 * over a list actually ordered by play count (task 25h).
 */
@Composable
private fun rememberArtistLetterRuns(
    artists: List<Artist>,
    sortOrder: SortOrder,
): List<LetterRun> =
    remember(artists, sortOrder) {
        if (sortOrder == SortOrder.BY_PLAY_COUNT) {
            emptyList()
        } else {
            artists.letterRuns { it.name.toLetterKey() }
        }
    }

/** Keeps a header out of a tile's reuse pool; without it both sides share the null content type. */
private const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

/**
 * Emits the tiles, headed by sticky letter headers when [runs] is non-empty. The grid addresses
 * artists by [Artist.name] rather than list position, so 16g's index hazard does not apply here
 * either (task 25h).
 */
private fun LazyGridScope.artistTiles(
    artists: List<Artist>,
    runs: List<LetterRun>,
    currentArtistName: String?,
    isCurrentlyPlaying: Boolean,
    songs: List<Song>,
    onArtistClick: (String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val tile: @Composable (Int) -> Unit = { index ->
        val artist = artists[index]
        val playbackState =
            when {
                artist.name == currentArtistName && isCurrentlyPlaying ->
                    ArtistPlaybackState.Playing
                artist.name == currentArtistName -> ArtistPlaybackState.Paused
                else -> ArtistPlaybackState.Playable
            }
        val artistSongs =
            remember(songs, artist.name) {
                songs.filter { it.artist == artist.name }
            }
        ArtistItem(
            artistName = artist.name,
            imageUri = artist.artUri,
            songCount = artist.songCount,
            albumCount = artist.albumCount,
            playbackState = playbackState,
            onClick = { onArtistClick(artist.name) },
            onPlayPause = { onArtistPlayPause(artist.name) },
            onMenuAction = { action ->
                when (action) {
                    ArtistMenuAction.PlayAll -> onSongClick(artistSongs, 0)
                    ArtistMenuAction.Shuffle -> onSongClick(artistSongs.shuffled(), 0)
                    ArtistMenuAction.AddToPlaylist ->
                        onAddToPlaylist(
                            artistSongs.map { it.id },
                        )
                    ArtistMenuAction.GoToArtist -> onArtistClick(artist.name)
                }
            },
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
    }

    if (runs.isEmpty()) {
        items(count = artists.size, key = { artists[it].name }) { index -> tile(index) }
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
            key = { artists[run.startIndex + it].name },
        ) { offset -> tile(run.startIndex + offset) }
    }
}

/**
 * Same type and colour as `SongsTabScreen`'s letter header (task 25h: headlineSmall/200 at 50%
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
                if (isFiltered) R.string.empty_artists_filtered else R.string.empty_artists,
            ),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun ArtistsTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistsTabScreen(
            libraryUiState =
                LibraryUiState.Loaded(
                    songs = emptyList(),
                    albums = emptyList(),
                    artists =
                        listOf(
                            Artist(
                                name = "The Beatles",
                                songCount = 30,
                                albumCount = 5,
                                artUri = null,
                            ),
                            Artist(
                                name = "Pink Floyd",
                                songCount = 20,
                                albumCount = 3,
                                artUri = null,
                            ),
                        ),
                ),
            currentArtistName = null,
            isCurrentlyPlaying = false,
            sortOrder = SortOrder.BY_ARTIST,
            onSortOrderChanged = {},
            query = "",
            onQueryChange = {},
            totalCount = 2,
            onArtistClick = {},
            onArtistPlayPause = {},
            onSongClick = { _, _ -> },
            onAddToPlaylist = {},
        )
    }
}
