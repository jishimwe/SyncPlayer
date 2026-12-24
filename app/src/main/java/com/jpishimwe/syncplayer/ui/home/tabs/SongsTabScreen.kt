package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.RowFigure
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.SongSection
import com.jpishimwe.syncplayer.ui.components.playCountFigure
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.components.rememberPlayCountSections
import com.jpishimwe.syncplayer.ui.components.songSections
import com.jpishimwe.syncplayer.ui.components.toSections
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.letterRuns
import com.jpishimwe.syncplayer.util.toLetterKey

@Composable
fun SongsTabScreenContent(
    songs: List<Song>,
    currentSongId: Long?,
    sortOrder: SortOrder,
    query: String,
    onQueryChange: (String) -> Unit,
    totalCount: Int,
    modifier: Modifier = Modifier,
    onShufflePlay: (songs: List<Song>) -> Unit = {},
    onSortOrderChanged: (SortOrder) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (AlbumKey) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
    selection: SelectionState<Long>? = null,
) {
    val sections = rememberSongSections(songs, sortOrder)
    val selecting = selection?.isActive == true

    // The strip is a sibling above the list, not an overlay on top of it. Sticky headers pin to
    // the top of the LazyColumn viewport, which under an overlay is behind the opaque strip,
    // where nobody can see them. As a sibling it also needs no self-measured content padding.
    Column(modifier = modifier.fillMaxSize()) {
        // Select mode replaces everything above the list, the filter field included (plan 7).
        if (!selecting) {
            LibraryStrip(
                query = query,
                onQueryChange = onQueryChange,
                filteredCount = songs.size,
                totalCount = totalCount,
                selectedSort = sortOrder,
                onSortClick = onSortOrderChanged,
                // Ordered list — the player shuffles and the toggle reflects it (issue #67 part 2).
                onShuffle = { onShufflePlay(songs) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (songs.isEmpty()) {
            // Filtering to zero results must not strand the user without a way to clear the
            // filter, so the strip above stays mounted — only the list area is replaced.
            // An empty library and a filter that matched nothing read as one another under a
            // single message, so each keeps its own wording.
            LibraryEmptyState(
                stringResource(
                    if (query.isNotEmpty()) R.string.empty_songs_filtered else R.string.empty_songs,
                ),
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
                songRows(
                    songs = songs,
                    sections = sections,
                    byPlayCount = sortOrder == SortOrder.BY_PLAY_COUNT,
                    currentSongId = currentSongId,
                    onSongClick = onSongClick,
                    onNavigateToArtist = onNavigateToArtist,
                    onNavigateToAlbum = onNavigateToAlbum,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    onShowDetails = onShowDetails,
                    selection = selection,
                )
            }
        }
    }
}

/**
 * The sections the sticky headers are built from: letters for the alphabetic sorts, "Played" /
 * "Never played" for play count, none for the other numeric sorts.
 *
 * Duration and date added are numeric sorts: a header reading "A" over a list in duration order
 * would be a lie, so those stay flat. Play count gets its own pair of headers instead, since that
 * is the one numeric sort with a natural break (list-row plan section 2).
 */
@Composable
private fun rememberSongSections(
    songs: List<Song>,
    sortOrder: SortOrder,
): List<SongSection> {
    val playCountSections = rememberPlayCountSections(songs)
    val letterSections =
        remember(songs, sortOrder) {
            val keySelector: ((Song) -> Char)? =
                when (sortOrder) {
                    SortOrder.BY_TITLE -> { song -> song.title.toLetterKey() }
                    SortOrder.BY_ARTIST -> { song -> song.artist.toLetterKey() }
                    SortOrder.BY_ALBUM -> { song -> song.album.toLetterKey() }
                    SortOrder.BY_DURATION,
                    SortOrder.BY_DATE_ADDED,
                    SortOrder.BY_PLAY_COUNT,
                    -> null
                }
            if (keySelector == null) emptyList() else songs.letterRuns(keySelector).toSections()
        }
    return if (sortOrder == SortOrder.BY_PLAY_COUNT) playCountSections else letterSections
}

/**
 * Emits the rows under [sections]' sticky headers. The index handed to onSongClick always
 * addresses the row tapped, since [songSections] walks [songs] in its own order.
 */
private fun LazyListScope.songRows(
    songs: List<Song>,
    sections: List<SongSection>,
    byPlayCount: Boolean,
    currentSongId: Long?,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (AlbumKey) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onShowDetails: (songId: Long) -> Unit,
    selection: SelectionState<Long>?,
) {
    val menu =
        SongMenu(
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onGoToArtist = onNavigateToArtist,
            onGoToAlbum = onNavigateToAlbum,
        )
    // Both branches address songs by position, so the row itself is written once.
    val row: @Composable (Int) -> Unit = { index ->
        val song = songs[index]
        val selecting = selection?.isActive == true
        SongItem(
            song = song,
            onClick = { if (selecting) selection.toggle(song.id) else onSongClick(songs, index) },
            selectMode = selecting,
            checked = selection?.isSelected(song.id) == true,
            onLongClick = selection?.let { { it.select(song.id) } },
            isPlaying = song.id == currentSongId,
            menu = menu,
            // Plays under "Played", duration under "Never played"; duration everywhere else.
            figure = if (byPlayCount) playCountFigure(song) else RowFigure.Duration(song.duration),
        )
    }

    songSections(songs, sections, row)
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun SongsTabScreenPreview() {
    SyncPlayerTheme(darkTheme = true) {
        SongsTabScreenContent(
            songs = emptyList(),
            currentSongId = null,
            sortOrder = SortOrder.BY_TITLE,
            query = "",
            onQueryChange = {},
            totalCount = 0,
            onSortOrderChanged = {},
            onSongClick = { _, _ -> },
            onNavigateToArtist = {},
            onNavigateToAlbum = {},
            onPlayNext = {},
            onAddToQueue = {},
        )
    }
}
