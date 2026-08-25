package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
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
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryStrip
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.LetterRun
import com.jpishimwe.syncplayer.util.letterRuns
import com.jpishimwe.syncplayer.util.toLetterKey

@Composable
fun SongsTabScreen(
    libraryUiState: LibraryUiState.Loaded,
    currentSongId: Long?,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    totalCount: Int,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onPlayNow: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    SongsTabScreenContent(
        songs = libraryUiState.songs,
        currentSongId = currentSongId,
        sortOrder = sortOrder,
        onSortOrderChanged = onSortOrderChanged,
        query = query,
        onQueryChange = onQueryChange,
        totalCount = totalCount,
        onSongClick = onSongClick,
        onNavigateToArtist = onNavigateToArtist,
        onNavigateToAlbum = onNavigateToAlbum,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onPlayNow = onPlayNow,
        onAddToPlaylist = onAddToPlaylist,
        modifier = modifier,
    )
}

@Composable
fun SongsTabScreenContent(
    songs: List<Song>,
    currentSongId: Long?,
    sortOrder: SortOrder,
    query: String,
    onQueryChange: (String) -> Unit,
    totalCount: Int,
    modifier: Modifier = Modifier,
    onSortOrderChanged: (SortOrder) -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onPlayNow: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
) {
    val runs = rememberLetterRuns(songs, sortOrder)

    // The strip is a sibling above the list, not an overlay on top of it. Sticky headers pin to
    // the top of the LazyColumn viewport, which under an overlay is behind the opaque strip,
    // where nobody can see them. As a sibling it also needs no self-measured content padding.
    Column(modifier = modifier.fillMaxSize()) {
        LibraryStrip(
            query = query,
            onQueryChange = onQueryChange,
            filteredCount = songs.size,
            totalCount = totalCount,
            selectedSort = sortOrder,
            onSortClick = onSortOrderChanged,
            onShuffle = { onSongClick(songs.shuffled(), 0) },
            modifier = Modifier.fillMaxWidth(),
        )

        if (songs.isEmpty()) {
            // Filtering to zero results must not strand the user without a way to clear the
            // filter, so the strip above stays mounted — only the list area is replaced.
            EmptyState(isFiltered = query.isNotEmpty())
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
            ) {
                songRows(
                    songs = songs,
                    runs = runs,
                    currentSongId = currentSongId,
                    onSongClick = onSongClick,
                    onNavigateToArtist = onNavigateToArtist,
                    onNavigateToAlbum = onNavigateToAlbum,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onPlayNow = onPlayNow,
                    onAddToPlaylist = onAddToPlaylist,
                )
            }
        }
    }
}

/**
 * The letter runs the sticky headers are built from, or an empty list when the active sort has no
 * letter to group by.
 *
 * Duration, date added and play count are numeric sorts: a header reading "A" over a list in
 * play-count order would be a lie, so those stay flat. That is the rule the deleted alphabet rail
 * already used — it hid itself under exactly the same three sorts.
 */
@Composable
private fun rememberLetterRuns(
    songs: List<Song>,
    sortOrder: SortOrder,
): List<LetterRun> =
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
        if (keySelector == null) emptyList() else songs.letterRuns(keySelector)
    }

/** Keeps a header out of a row's reuse pool; without it both sides share the null content type. */
private const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

/**
 * Emits the rows, headed by sticky letter headers when [runs] is non-empty. Both branches walk
 * [songs] in its own order, so the index handed to onSongClick always addresses the row tapped.
 */
private fun LazyListScope.songRows(
    songs: List<Song>,
    runs: List<LetterRun>,
    currentSongId: Long?,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onPlayNow: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
) {
    // Both branches address songs by position, so the row itself is written once.
    val row: @Composable (Int) -> Unit = { index ->
        val song = songs[index]
        SongRow(
            song = song,
            isPlaying = song.id == currentSongId,
            onClick = { onSongClick(songs, index) },
            onNavigateToArtist = onNavigateToArtist,
            onNavigateToAlbum = onNavigateToAlbum,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onPlayNow = onPlayNow,
            onAddToPlaylist = onAddToPlaylist,
        )
    }

    if (runs.isEmpty()) {
        items(count = songs.size, key = { songs[it].id }) { index -> row(index) }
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
            key = { songs[run.startIndex + it].id },
        ) { offset -> row(run.startIndex + offset) }
    }
}

@Composable
private fun SongRow(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onNavigateToAlbum: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onPlayNow: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
) {
    SongItem(
        song = song,
        onClick = onClick,
        isPlaying = isPlaying,
        variant = SongItemVariant.Default,
        menuActions =
            listOf(
                SongMenuAction.PlayNext,
                SongMenuAction.PlayNow,
                SongMenuAction.AddToQueue,
                SongMenuAction.AddToPlaylist,
                SongMenuAction.GoToArtist,
                SongMenuAction.GoToAlbum,
            ),
        onMenuAction = { action ->
            when (action) {
                SongMenuAction.PlayNext -> onPlayNext(song)
                SongMenuAction.PlayNow -> onPlayNow(song)
                SongMenuAction.AddToQueue -> onAddToQueue(song)
                SongMenuAction.GoToArtist -> onNavigateToArtist(song.artist)
                SongMenuAction.AddToPlaylist -> onAddToPlaylist(listOf(song.id))
                SongMenuAction.GoToAlbum -> onNavigateToAlbum(song.albumId, song.album)
            }
        },
    )
}

/**
 * headlineSmall at weight 200, onSurface at [Opacity.inactivePivot], on the same 16dp spine the
 * rows use. The opaque fill is what stops rows showing through while it is pinned — surface and
 * background are the same colour in all six scheme variants, so it reads as a letter sitting on
 * the list ground rather than as a band across it.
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
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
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
            stringResource(if (isFiltered) R.string.empty_songs_filtered else R.string.empty_songs),
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
            style = MaterialTheme.typography.titleLarge,
        )
    }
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
            onNavigateToAlbum = { _, _ -> },
            onPlayNext = {},
            onAddToQueue = {},
            onPlayNow = {},
        )
    }
}
