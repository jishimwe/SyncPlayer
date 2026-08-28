package com.jpishimwe.syncplayer.ui.playlists

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.model.Song

/**
 * The static album-cover mosaic that is the Living Collage ground.
 *
 * Four covers, hard-cut with no gaps, positioned from [collageCells]' fractions against the ground
 * box. The most-played cover takes the most prominent cell ([assignCoversToCells]). The whole
 * ground is cleared from the semantics tree -- it is decorative, and every cover it shows is
 * already named by a row in the list below it.
 *
 * The caller gates this on [hasEnoughCoversForCollage]; fewer than four distinct covers falls back
 * to [PlaylistGroundFallback]. This wave is the mosaic at rest -- the flips (Wave D) and the
 * seam-travel parallax (Wave E) are layered on after. It costs no extra IO: every cover here
 * belongs to a song in the list below, so Coil has already decoded and cached that bitmap for the
 * row.
 */
@Composable
internal fun PlaylistCollageGround(
    songs: List<Song>,
    height: Dp,
    modifier: Modifier = Modifier,
) {
    val cells = remember { collageCells() }
    val covers = remember(songs) { assignCoversToCells(rankCoversForCollage(songs), cells) }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                // Decorative. Every cover is named by a row below, and the panel header already
                // carries the playlist name at full contrast.
                .clearAndSetSemantics {},
    ) {
        BoxWithConstraints {
            val boxWidth = maxWidth
            val boxHeight = maxHeight
            cells.forEachIndexed { index, cell ->
                Box(
                    modifier =
                        Modifier
                            .offset(x = boxWidth * cell.x, y = boxHeight * cell.y)
                            .size(width = boxWidth * cell.w, height = boxHeight * cell.h),
                ) {
                    AsyncImage(
                        model = covers[index],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}
