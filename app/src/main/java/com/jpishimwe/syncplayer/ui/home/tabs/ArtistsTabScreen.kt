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
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.LibraryGrid
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.artistTileSubtitle
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.LetterRun
import com.jpishimwe.syncplayer.util.letterRuns
import com.jpishimwe.syncplayer.util.toLetterKey

/** State unwrapper: hands the plain lists off to [ArtistsTabScreenContent] (issue #77). */
@Composable
fun ArtistsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentArtistName: String?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    totalCount: Int,
    onArtistClick: (String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    ArtistsTabScreenContent(
        artists = libraryUiState.artists,
        allSongs = libraryUiState.songs,
        songsByArtist = libraryUiState.songsByArtist,
        currentArtistName = currentArtistName,
        isCurrentlyPlaying = isCurrentlyPlaying,
        sortOrder = sortOrder,
        onSortOrderChanged = onSortOrderChanged,
        query = query,
        onQueryChange = onQueryChange,
        onShufflePlay = onShufflePlay,
        totalCount = totalCount,
        onArtistClick = onArtistClick,
        onArtistPlayPause = onArtistPlayPause,
        onSongClick = onSongClick,
        onAddToPlaylist = onAddToPlaylist,
        modifier = modifier,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

@Composable
fun ArtistsTabScreenContent(
    artists: List<Artist>,
    allSongs: List<Song>,
    songsByArtist: Map<String, List<Song>>,
    currentArtistName: String?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    totalCount: Int,
    onArtistClick: (String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onSongClick: (List<Song>, Int) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val runs = rememberArtistLetterRuns(artists, sortOrder)

    Column(modifier = modifier.fillMaxSize()) {
        LibraryStrip(
            query = query,
            onQueryChange = onQueryChange,
            filteredCount = artists.size,
            totalCount = totalCount,
            selectedSort = sortOrder,
            onSortClick = onSortOrderChanged,
            // Ordered list — the player shuffles and the toggle reflects it (issue #67 part 2).
            onShuffle = { onShufflePlay(allSongs) },
            modifier = Modifier.fillMaxWidth(),
            sortOptions = listOf(SortOrder.BY_ARTIST, SortOrder.BY_PLAY_COUNT),
        )

        if (artists.isEmpty()) {
            val message =
                if (query.isNotEmpty()) R.string.empty_artists_filtered else R.string.empty_artists
            LibraryEmptyState(stringResource(message))
        } else {
            LibraryGrid(
                items = artists,
                itemKey = { it.name },
                letterRuns = runs,
                modifier = Modifier.weight(1f),
            ) { artist, tileModifier ->
                val playbackState =
                    when {
                        artist.name == currentArtistName && isCurrentlyPlaying ->
                            LibraryPlaybackState.Playing
                        artist.name == currentArtistName -> LibraryPlaybackState.Paused
                        else -> LibraryPlaybackState.None
                    }
                val artistSongs = songsByArtist[artist.name].orEmpty()

                LibraryTile(
                    name = artist.name,
                    subtitle = artistTileSubtitle(artist.songCount, artist.albumCount),
                    coverUri = artist.artUri,
                    playbackState = playbackState,
                    onPlayPause = { onArtistPlayPause(artist.name) },
                    onClick = { onArtistClick(artist.name) },
                    modifier = tileModifier,
                    sharedElementKey = "artist_art_${artist.name}",
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                    menuContent = { onDismiss ->
                        listOf(
                            R.string.artist_menu_play_all to { onSongClick(artistSongs, 0) },
                            R.string.artist_menu_shuffle to { onShufflePlay(artistSongs) },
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

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun ArtistsTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistsTabScreenContent(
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
            allSongs = emptyList(),
            songsByArtist = emptyMap(),
            currentArtistName = null,
            isCurrentlyPlaying = false,
            sortOrder = SortOrder.BY_ARTIST,
            onSortOrderChanged = {},
            query = "",
            onQueryChange = {},
            onShufflePlay = {},
            totalCount = 2,
            onArtistClick = {},
            onArtistPlayPause = {},
            onSongClick = { _, _ -> },
            onAddToPlaylist = {},
        )
    }
}
