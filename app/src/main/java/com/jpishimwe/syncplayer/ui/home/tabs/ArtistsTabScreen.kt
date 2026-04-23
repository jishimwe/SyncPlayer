package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.AlphabeticalIndexSidebar
import com.jpishimwe.syncplayer.ui.components.ArtistItem
import com.jpishimwe.syncplayer.ui.components.ArtistMenuAction
import com.jpishimwe.syncplayer.ui.components.ArtistPlaybackState
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.SortFilterBar
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import kotlinx.coroutines.launch
import java.text.Normalizer

private fun Char.toSidebarKey(): Char {
    val base =
        Normalizer
            .normalize(toString(), Normalizer.Form.NFD)
            .firstOrNull { it.category != CharCategory.NON_SPACING_MARK }
            ?.uppercaseChar() ?: '#'
    return if (base in 'A'..'Z') base else '#'
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentArtistName: String?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    onArtistClick: (String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val artists = libraryUiState.artists

    if (artists.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.empty_artists),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        return
    }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    var barHeightPx by remember { mutableIntStateOf(0) }
    val barHeightDp = with(LocalDensity.current) { barHeightPx.toDp() }

    var scrollBarWidthPx by remember { mutableIntStateOf(0) }
    val scrollBarWidthDp = with(LocalDensity.current) { scrollBarWidthPx.toDp() }

    var hintVisible by remember { mutableStateOf(false) }
    var hintLetter by remember { mutableStateOf('A') }

    // Data-driven: only show letters that actually appear in the list.
    // Non-letter first chars (digits, symbols) group under '#'.
    val letters =
        remember(artists) {
            artists
                .map { it.name.first().toSidebarKey() }
                .distinct()
                .sorted()
        }

    Box(modifier = modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(2),
            state = gridState,
            modifier = Modifier.fillMaxSize(),
            contentPadding =
                PaddingValues(
                    start = 8.dp,
                    end = scrollBarWidthDp + 8.dp,
                    top = barHeightDp + 8.dp,
                    bottom = MiniPlayerPeek,
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(artists, key = { it.name }) { artist ->
                val playbackState =
                    when {
                        artist.name == currentArtistName && isCurrentlyPlaying ->
                            ArtistPlaybackState.Playing
                        artist.name == currentArtistName -> ArtistPlaybackState.Paused
                        else -> ArtistPlaybackState.Playable
                    }
                val artistSongs =
                    remember(libraryUiState.songs) {
                        libraryUiState.songs.filter { it.artist == artist.name }
                    }
                ArtistItem(
                    artistName = artist.name,
                    imageUri = artist.artUri,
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
        }

        AlphabeticalIndexSidebar(
            letters = letters,
            onLetterSelected = { letter ->
                val targetIndex =
                    artists.indexOfFirst {
                        it.name.first().toSidebarKey() == letter
                    }
                if (targetIndex >= 0) {
                    scope.launch { gridState.scrollToItem(targetIndex) }
                }
            },
            onScrollStateChanged = { letter ->
                if (letter != null) {
                    hintLetter = letter
                    hintVisible = true
                } else {
                    hintVisible = false
                }
            },
            modifier =
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = barHeightDp + 8.dp, bottom = MiniPlayerPeek + 16.dp)
                    .onSizeChanged { scrollBarWidthPx = it.width },
        )

        // Large letter hint shown while finger is dragging the sidebar
        AnimatedVisibility(
            visible = hintVisible,
            modifier = Modifier.align(Alignment.Center),
            enter = EnterTransition.None,
            exit = fadeOut(tween(200)),
        ) {
            Box(
                modifier =
                    Modifier
                        .size(72.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = hintLetter.toString(),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            }
        }

        // Sticky sort bar spanning full width
        SortFilterBar(
            selectedSort = sortOrder,
            sortOptions = listOf(SortOrder.BY_ARTIST, SortOrder.BY_PLAY_COUNT),
            onSortClick = onSortOrderChanged,
            onShuffle = { onSongClick(libraryUiState.songs.shuffled(), 0) },
            onPlayAll = { onSongClick(libraryUiState.songs, 0) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { barHeightPx = it.height },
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
                            Artist(
                                name = "a The Beatles",
                                songCount = 30,
                                albumCount = 5,
                                artUri = null,
                            ),
                            Artist(
                                name = "b Pink Floyd",
                                songCount = 20,
                                albumCount = 3,
                                artUri = null,
                            ),
                            Artist(
                                name = "c The Beatles",
                                songCount = 30,
                                albumCount = 5,
                                artUri = null,
                            ),
                            Artist(
                                name = "d Pink Floyd",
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
            onArtistClick = {},
            onArtistPlayPause = {},
            onSongClick = { _, _ -> },
            onAddToPlaylist = {},
        )
    }
}
