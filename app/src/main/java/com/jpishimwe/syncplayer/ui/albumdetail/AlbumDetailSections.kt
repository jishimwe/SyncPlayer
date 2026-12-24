package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.artSharedElementKey
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.SongMenuOverflow
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.shared.DetailGround
import com.jpishimwe.syncplayer.ui.theme.MetaLabelDefault
import com.jpishimwe.syncplayer.ui.theme.Spacing

// Sub-composables for AlbumDetailScreen.kt (issue #37 split): the ground, the track list, the
// corner blocks, and the straddling play block.

/**
 * Full width, square, fixed. Nothing is written on it -- every glyph gets its own hard block.
 * Delegates to [DetailGround], shared with `ArtistGround` (issue #72): the shared-element key is
 * `null` (opting the transition out) when there is no [AlbumKey], the one thing that differs from Artist
 * beyond the content description and fallback name.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun AlbumGround(
    albumArtUri: String?,
    albumName: String,
    albumKey: AlbumKey?,
    height: Dp,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    DetailGround(
        artUri = albumArtUri,
        contentDescription = stringResource(R.string.cd_album_art, albumName),
        name = albumName,
        height = height,
        sharedElementKey = albumKey?.artSharedElementKey,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

/**
 * The track list. `currentSongId`/`isPlayerVisible` are null/false exactly when
 * `playerUiState.currentSong` is (AlbumDetailScreen), the same condition NavGraph.kt gates the
 * mini player's presence on.
 *
 * [discRuns] is empty for the single-disc album, which is the overwhelming majority and takes the
 * flat branch below -- the one that shipped before #123.
 */
@Composable
internal fun AlbumTrackList(
    songs: List<Song>,
    discRuns: List<DiscRun>,
    currentSongId: Long?,
    showTrackNumbers: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onShowDetails: (songId: Long) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    lazyListState: LazyListState,
    isPlayerVisible: Boolean,
    modifier: Modifier = Modifier,
    selection: SelectionState<Long>? = null,
) {
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        contentPadding =
            PaddingValues(
                bottom =
                    rememberMiniPlayerInset(
                        isPlayerVisible = isPlayerVisible,
                        isSelecting = selection?.isActive == true,
                    ),
            ),
    ) {
        trackRows(
            songs = songs,
            discRuns = discRuns,
            currentSongId = currentSongId,
            showTrackNumbers = showTrackNumbers,
            onSongClick = onSongClick,
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onNavigateToArtist = onNavigateToArtist,
            selection = selection,
        )
    }
}

/**
 * Emits the rows, headed by sticky [DiscHeader]s when [discRuns] is non-empty.
 *
 * Both branches walk [songs] in its own order, so the index handed to [onSongClick] always
 * addresses the row tapped -- the same invariant `SongsTabScreen.songRows` maintains for letter
 * runs, and here it is load-bearing rather than tidy: that index is what gets played.
 */
private fun LazyListScope.trackRows(
    songs: List<Song>,
    discRuns: List<DiscRun>,
    currentSongId: Long?,
    showTrackNumbers: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onShowDetails: (songId: Long) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    selection: SelectionState<Long>?,
) {
    // No go-to-album: this is the album.
    val menu =
        SongMenu(
            onPlayNext = onPlayNext,
            onAddToQueue = onAddToQueue,
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onGoToArtist = onNavigateToArtist,
        )
    // Both branches address songs by position, so the row itself is written once.
    val row: @Composable (Int) -> Unit = { index ->
        val song = songs[index]
        val selecting = selection?.isActive == true
        AlbumTrackRow(
            song = song,
            isPlaying = song.id == currentSongId,
            onClick = { if (selecting) selection.toggle(song.id) else onSongClick(songs, index) },
            selectMode = selecting,
            checked = selection?.isSelected(song.id) == true,
            onLongClick = selection?.let { { it.select(song.id) } },
            showTrackNumber = showTrackNumbers,
            trailing = {
                SongMenuOverflow(song = song, menu = menu)
            },
        )
    }

    if (discRuns.isEmpty()) {
        items(count = songs.size, key = { "song_" + songs[it].id }) { index -> row(index) }
        return
    }

    discRuns.forEach { run ->
        // Keyed on the start index rather than the disc number, following the letter runs: a
        // duplicate key is a crash rather than a cosmetic problem.
        stickyHeader(
            key = "disc_${run.startIndex}",
            contentType = DISC_HEADER_CONTENT_TYPE,
        ) { DiscHeader(run.disc) }
        items(
            count = run.size,
            key = { "song_" + songs[run.startIndex + it].id },
        ) { offset -> row(run.startIndex + offset) }
    }
}

/**
 * The break between discs -- Direction C, chosen 2026-09-10 (issue #123).
 *
 * A band of raised ground rather than a rule or a bare label. The standing decision is that
 * separation is carried by ground colour and space, never a border, and `surfaceContainer` is one
 * real step off the panel in every scheme variant. `LetterHeader` sits on `surface` precisely so
 * it does NOT read as a band -- `surface` and `background` are the same colour in all six
 * variants. This deliberately does the opposite, because a disc break has to survive being
 * glanced at: the defect it exists to fix is that a correct 09 -> 01 reads as a numbering bug.
 *
 * The cost, accepted at the decide step: a third ground on a screen whose whole composition is
 * two grounds meeting at one accent seam.
 */
@Composable
private fun DiscHeader(
    disc: Int,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(DiscHeaderHeight)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(horizontal = Spacing.lg),
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            text = stringResource(R.string.album_disc_header, disc),
            style = MetaLabelDefault,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** Drawn at 36dp on the artboard. An explicit height, so the COMPARE pass can measure it. */
private val DiscHeaderHeight: Dp = 36.dp

/**
 * Keeps the sticky header out of `AlbumTrackRow`'s reuse pool; without a distinct `contentType`
 * the header and the rows around it share the default `null` type. Same reason
 * `LETTER_HEADER_CONTENT_TYPE` exists.
 */
private const val DISC_HEADER_CONTENT_TYPE = "disc_header"
