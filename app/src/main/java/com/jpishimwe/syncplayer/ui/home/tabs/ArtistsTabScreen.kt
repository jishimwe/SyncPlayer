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
import com.jpishimwe.syncplayer.model.Artist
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
            EmptyState(isFiltered = query.isNotEmpty())
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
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

private const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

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
    val tile: @Composable (index: Int, column: Int) -> Unit = { index, column ->
        val artist = artists[index]
        val playbackState =
            when {
                artist.name == currentArtistName && isCurrentlyPlaying ->
                    LibraryPlaybackState.Playing
                artist.name == currentArtistName -> LibraryPlaybackState.Paused
                else -> LibraryPlaybackState.None
            }
        val artistSongs =
            remember(songs, artist.name) {
                songs.filter { it.artist == artist.name }
            }

        val subtitle =
            pluralStringResource(R.plurals.song_count_label, artist.songCount, artist.songCount) +
                stringResource(R.string.song_separator) +
                pluralStringResource(
                    R.plurals.album_count_label,
                    artist.albumCount,
                    artist.albumCount,
                )

        LibraryTile(
            name = artist.name,
            subtitle = subtitle,
            coverUri = artist.artUri,
            playbackState = playbackState,
            onPlayPause = { onArtistPlayPause(artist.name) },
            onClick = { onArtistClick(artist.name) },
            modifier =
                when (column) {
                    0 -> Modifier.padding(start = 16.dp)
                    else -> Modifier.padding(end = 16.dp)
                },
            sharedElementKey = "artist_art_${artist.name}",
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            menuContent = { onDismiss ->
                listOf(
                    R.string.artist_menu_play_all to { onSongClick(artistSongs, 0) },
                    R.string.artist_menu_shuffle to { onSongClick(artistSongs.shuffled(), 0) },
                    R.string.artist_menu_add_to_playlist to
                        { onAddToPlaylist(artistSongs.map { it.id }) },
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

    if (runs.isEmpty()) {
        items(count = artists.size, key = { artists[it].name }) { index -> tile(index, index % 2) }
        return
    }

    runs.forEach { run ->
        stickyHeader(
            key = "letter_${run.startIndex}",
            contentType = LETTER_HEADER_CONTENT_TYPE,
        ) { LetterHeader(run.letter) }
        items(
            count = run.size,
            key = { artists[run.startIndex + it].name },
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
