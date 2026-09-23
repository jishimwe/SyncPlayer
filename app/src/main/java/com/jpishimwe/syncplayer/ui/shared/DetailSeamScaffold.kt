package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * The Direction I+H scaffold -- fixed ground, travelling seam -- Album, Artist and Playlist detail
 * each hand-wrote as the same ~40-line chain (issue #159). Owns the `BoxWithConstraints` -> seam ->
 * panel -> seam-line chain and the corner / straddling-action block placement; takes the four things
 * that actually vary as slots.
 *
 * Read `AlbumDetailScreenContent`'s own kdoc for what the composition means -- this only extracts
 * its mechanics, unchanged in every dimension (fraction, modifier order, padding) from what the
 * three screens wrote by hand. [DetailSeamState] itself, and the geometry it reads, are still
 * `DetailSeam.kt`'s.
 *
 * @param lazyListState The scrolling list's state, shared with [list] -- it both gates
 * [DetailSeamState.canCollapseFurther] (so a list that already fits never travels the seam) and
 * backs whatever `LazyColumn` [list] renders. Owned by the caller, not this scaffold, because
 * Playlist detail needs the same instance to build its `ReorderableLazyListState` before this is
 * ever called.
 * @param ground Drawn first, full-bleed, at the arrival seam's height -- the caller's own ground
 * composable (`AlbumGround`, `ArtistGround`, `PlaylistDetailGround`), each bound to its own art
 * source via closure. `collapseFraction` is only read by Playlist's collage flip; Album and Artist's
 * grounds ignore it.
 * @param header The seam header (`AlbumSeamHeader`, `ArtistSeamHeader`, `PlaylistSeamHeader`),
 * placed directly under the accent seam line inside the panel column.
 * @param cornerBlocks The back / overflow row (`DetailCornerBlocks`, or Playlist's own
 * `PlaylistDetailCornerBlocks`), handed the `TopStart` alignment modifier to apply itself -- the
 * corner blocks call sites already take a `modifier` parameter, so this composes exactly as the
 * inlined `Modifier.align(Alignment.TopStart)` did.
 * @param actionBlocks The straddling shuffle/play pair (`DetailActionBlocks`). Takes the live
 * [DetailSeamState] (its top-edge offset and height both travel with the seam), the accent colour
 * pair this scaffold reads once for the seam line too, and the `TopEnd` alignment modifier to apply
 * -- guarding on "is there anything to play" is the caller's, exactly as the `if (songs.isNotEmpty())`
 * guard was inline before.
 * @param list The scrolling content below the header, inside the same `ColumnScope` the header sits
 * in -- Playlist's empty-state panel and reorderable list both need `ColumnScope.weight`, which is
 * why this is a `ColumnScope` receiver lambda rather than a bare one.
 */
@Composable
fun DetailSeamScaffold(
    lazyListState: LazyListState,
    ground: @Composable (arrivalSeamHeight: Dp, collapseFraction: () -> Float) -> Unit,
    header: @Composable (collapseFraction: () -> Float) -> Unit,
    cornerBlocks: @Composable (modifier: Modifier) -> Unit,
    actionBlocks: @Composable (
        seam: DetailSeamState,
        accent: Color,
        onAccentColor: Color,
        modifier: Modifier,
    ) -> Unit,
    modifier: Modifier = Modifier,
    list: @Composable ColumnScope.() -> Unit,
) {
    val extended = LocalExtendedColorScheme.current
    val accent = extended.accentColor.color

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val density = LocalDensity.current
        val arrivalSeam = maxHeight * ARRIVAL_SEAM_FRACTION
        val seam =
            rememberDetailSeamState(
                maxSeamPx = with(density) { arrivalSeam.toPx() },
                minSeamPx = with(density) { (maxHeight * PINNED_SEAM_FRACTION).toPx() },
                canCollapseFurther = { lazyListState.canScrollForward },
            )

        // -- The ground ------------------------------------------------------
        ground(arrivalSeam) { seam.collapseFraction }

        // -- The panel -------------------------------------------------------
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .panelBelowSeam { seam.seamPx }
                    .background(MaterialTheme.colorScheme.background)
                    .nestedScroll(seam.nestedScrollConnection),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(SeamThickness)
                    .background(accent, RectangleShape),
            )

            header { seam.collapseFraction }

            list()
        }

        // -- Corner blocks ---------------------------------------------------
        cornerBlocks(Modifier.align(Alignment.TopStart))

        // -- The straddling play block ---------------------------------------
        actionBlocks(
            seam,
            accent,
            extended.accentColor.onColor,
            Modifier.align(Alignment.TopEnd).padding(end = Spacing.lg),
        )
    }
}
