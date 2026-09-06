package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.util.LetterRun

/**
 * The two-column grid that the **Artists** and **Albums** library tabs and the **History** tab's
 * Albums/Artists facets share (GRID-6, issue #42; History migrated under #72).
 *
 * `LibraryTile` unified the *tile* (GRID-3, #29); this unifies the *grid around it* — the fixed
 * columns, the [LibraryGridGutter] gutters, the [rememberMiniPlayerInset] bottom pad, the sticky
 * [LetterHeader] runs with their empty-to-flat fallback, the per-column spine inset, and the
 * header content-type constant were ~60 near-identical lines in each tab screen. Each tab now
 * supplies only its [tile] body — playback-state mapping, subtitle, menu items, shared-element
 * key.
 *
 * Geometry is `docs/features/screen-refinement/library-grids-design.md` §1.
 *
 * @param items the backing list, already filtered and sorted by the caller.
 * @param itemKey a stable id per item (artist name, album id) for `LazyGrid` item keys.
 * @param letterRuns the A–Z runs from `util/LetterKey.kt`; empty ⇒ a flat grid with no headers
 *   (the caller returns `emptyList()` when the active sort has no letter to group by — History
 *   always passes `emptyList()`, it has no letter grouping).
 * @param state hoistable scroll state. The library tabs let it default; History passes one
 *   `rememberLazyGridState()` per facet so the travelling seam's `canScrollForward` gate and
 *   per-facet scroll-position retention keep working.
 * @param isPlayerVisible whether the mini player is on screen, for the bottom [rememberMiniPlayerInset].
 *   The two library tabs pass the `true` default (see TODO(#46) below); History passes the real
 *   `currentSongId != null`.
 * @param tile draws one item; [tile]'s `Modifier` argument carries that column's spine inset and
 *   must be passed straight to the tile's own `modifier`.
 */
@Composable
fun <T> LibraryGrid(
    items: List<T>,
    itemKey: (T) -> Any,
    letterRuns: List<LetterRun>,
    modifier: Modifier = Modifier,
    state: LazyGridState = rememberLazyGridState(),
    isPlayerVisible: Boolean = true,
    tile: @Composable (item: T, tileModifier: Modifier) -> Unit,
) {
    // TODO(#46): `AlbumsTabScreen.kt` and `ArtistsTabScreen.kt` still pass the `isPlayerVisible =
    // true` default -- worst-case inset (bar present) rather than the correct conditional one.
    // They know only `currentAlbumId`/`isCurrentlyPlaying`, neither of which tells us whether
    // `playerUiState.currentSong` is non-null -- that lives in `HomeScreen.kt`. Threading it down
    // from there closes the gap; until then those two over-pad by up to `MiniPlayerHeight` when
    // nothing is playing rather than under-pad, the safer of the two wrong answers. History
    // already passes the real value.
    val miniPlayerInset = rememberMiniPlayerInset(isPlayerVisible = isPlayerVisible)
    LazyVerticalGrid(
        columns = GridCells.Fixed(GRID_COLUMNS),
        modifier = modifier.fillMaxWidth(),
        state = state,
        contentPadding = PaddingValues(bottom = miniPlayerInset),
        verticalArrangement = Arrangement.spacedBy(LibraryGridGutter),
        horizontalArrangement = Arrangement.spacedBy(LibraryGridGutter),
    ) {
        letteredTiles(items, itemKey, letterRuns, tile)
    }
}

/**
 * The centered "nothing here" message both grid tabs drop in place of the grid when their list is
 * empty. `LibraryStrip` stays mounted above it, so a filter that matched nothing can still be
 * cleared. The caller resolves [message] — empty and filtered-empty wording differ per tab.
 */
@Composable
fun ColumnScope.LibraryEmptyState(message: String) {
    Box(
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            message,
            color = MaterialTheme.colorScheme.onBackground.copy(alpha = Opacity.emptyState),
            style = MaterialTheme.typography.titleLarge,
        )
    }
}

/**
 * `"42 songs · 5 albums"` — the Artists tile subtitle, shared by the Artists tab and the History
 * tab's Artists facet. One owner for the two plural lookups and the ` · ` join, so a locale that
 * needs a different join changes here, not in each call site.
 */
@Composable
@ReadOnlyComposable
fun artistTileSubtitle(
    songCount: Int,
    albumCount: Int,
): String =
    pluralStringResource(R.plurals.song_count_label, songCount, songCount) +
        stringResource(R.string.song_separator) +
        pluralStringResource(R.plurals.album_count_label, albumCount, albumCount)

/**
 * `"Red Velvet · 6 songs"` — the Albums tile subtitle, shared by the Albums tab and the History
 * tab's Albums facet.
 */
@Composable
@ReadOnlyComposable
fun albumTileSubtitle(
    artist: String,
    songCount: Int,
): String =
    artist + stringResource(R.string.song_separator) +
        pluralStringResource(R.plurals.song_count_label, songCount, songCount)

/**
 * The grid is a fixed two-column layout. The per-column spine inset and the `% GRID_COLUMNS`
 * that assigns each item its column both read this one value, so an adaptive-column change
 * cannot half-migrate (that "2" was hard-coded twice per tab screen).
 */
private const val GRID_COLUMNS = 2

/**
 * Screen margin carried on the **outer** edge of each column — `library-grids-design.md` §1
 * ("Per-column 16dp outer margin"). Applied per tile, not as grid `contentPadding`: that would
 * also inset the full-span letter headers (GRID-1, issue #27), which own their own spine.
 */
private val LibraryGridSpine = Spacing.lg // 16.dp

/** Inter-tile gutter on both axes — `library-grids-design.md` §1 ("Grid geometry"). */
private val LibraryGridGutter = Spacing.md // 12.dp

/** Keeps a sticky letter header out of a tile's reuse pool; without it both share the null type. */
private const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

/**
 * Emits the tiles, headed by sticky [LetterHeader]s when [letterRuns] is non-empty. Both branches
 * walk [list] in its own order, so the position handed to [tile] always addresses the item shown.
 * A full-span header resets the grid flow, so a run's first tile is always in column 0 — hence
 * `offset % GRID_COLUMNS` for the headed branch and `index % GRID_COLUMNS` for the flat one.
 */
private fun <T> LazyGridScope.letteredTiles(
    list: List<T>,
    itemKey: (T) -> Any,
    letterRuns: List<LetterRun>,
    tile: @Composable (item: T, tileModifier: Modifier) -> Unit,
) {
    val tileAt: @Composable (index: Int, column: Int) -> Unit = { index, column ->
        tile(list[index], columnSpineInset(column))
    }

    if (letterRuns.isEmpty()) {
        items(count = list.size, key = { itemKey(list[it]) }) { index ->
            tileAt(index, index % GRID_COLUMNS)
        }
        return
    }

    letterRuns.forEach { run ->
        stickyHeader(
            key = "letter_${run.startIndex}",
            contentType = LETTER_HEADER_CONTENT_TYPE,
        ) { LetterHeader(run.letter) }
        items(
            count = run.size,
            key = { itemKey(list[run.startIndex + it]) },
        ) { offset -> tileAt(run.startIndex + offset, offset % GRID_COLUMNS) }
    }
}

/** The outer-edge screen margin for [column]; interior columns (if any) get none. */
private fun columnSpineInset(column: Int): Modifier =
    when (column) {
        0 -> Modifier.padding(start = LibraryGridSpine)
        GRID_COLUMNS - 1 -> Modifier.padding(end = LibraryGridSpine)
        else -> Modifier
    }
