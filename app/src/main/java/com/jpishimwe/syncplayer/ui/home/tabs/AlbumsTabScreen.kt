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
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.AlbumGridItem
import com.jpishimwe.syncplayer.ui.components.AlbumPlaybackState
import com.jpishimwe.syncplayer.ui.components.AlphabeticalIndexSidebar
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
fun AlbumsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentAlbumId: Long?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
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

    if (albums.isEmpty()) {
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.empty_albums),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        return
    }
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()

    var barHeightPx by remember { mutableIntStateOf(0) }
    var scrollBarWidthPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val barHeightDp = with(density) { barHeightPx.toDp() }
    val scrollBarWidthDp = with(density) { scrollBarWidthPx.toDp() }

    var hintVisible by remember { mutableStateOf(false) }
    var hintLetter by remember { mutableStateOf('A') }

    // Non-letter first chars (digits, symbols) are grouped under '#'.
    // Sort key follows the active sort field so the index matches the displayed order.
    val albumLetterIndexMap: Map<Char, Int> =
        remember(albums, sortOrder) {
            buildMap {
                albums.forEachIndexed { index, album ->
                    val letter =
                        when (sortOrder) {
                            SortOrder.BY_ARTIST -> album.artist.first().toSidebarKey()
                            else -> album.name.first().toSidebarKey()
                        }
                    if (!containsKey(letter)) put(letter, index)
                }
            }
        }
    val letters = remember(albumLetterIndexMap) { albumLetterIndexMap.keys.sorted() }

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
            items(albums, key = { it.id }) { album ->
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
                    onPlayAll = { onAlbumPlayPause(album.id) },
                    onAddToQueue = { onAlbumAddToQueue(album.id) },
                    onAddToPlaylist = { onAlbumAddToPlaylist(album.id) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }
        }

        // A–Z (+ #) sidebar sized to fill exactly the content area
        AlphabeticalIndexSidebar(
            letters = letters,
            onLetterSelected = { letter ->
                val targetIndex = albumLetterIndexMap[letter]
                if (targetIndex != null) {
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
                    .padding(top = barHeightDp + 8.dp, bottom = MiniPlayerPeek)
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
            sortOptions = listOf(SortOrder.BY_ALBUM, SortOrder.BY_ARTIST),
            onSortClick = onSortOrderChanged,
            onShuffle = { onPlaySongs(libraryUiState.songs.shuffled(), 0) },
            onPlayAll = { onPlaySongs(libraryUiState.songs, 0) },
            modifier =
                Modifier
                    .fillMaxWidth()
                    .onSizeChanged { barHeightPx = it.height },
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
            onAlbumClick = { _, _ -> },
            onPlaySongs = { _, _ -> },
            onAlbumPlayPause = {},
            onAlbumAddToQueue = {},
            onAlbumAddToPlaylist = {},
        )
    }
}
