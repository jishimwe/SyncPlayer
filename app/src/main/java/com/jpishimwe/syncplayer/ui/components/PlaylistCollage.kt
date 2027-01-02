package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.ui.playlists.CollageCell
import com.jpishimwe.syncplayer.ui.playlists.CollageDepth
import com.jpishimwe.syncplayer.ui.playlists.assignCoversToCells
import com.jpishimwe.syncplayer.ui.playlists.collageCells
import kotlin.math.roundToInt

private const val MAX_COVERS = 4

/**
 * A playlist's covers in one square, sized entirely by the caller's [modifier]. One to three
 * covers take the same cells as the playlist's page ([collageCells]), four make a 2x2, so they
 * always fill the square. Decorative: the row names the playlist.
 *
 * A song's art address is set even when its album has no artwork, so only a load can tell. A cover
 * that fails is dropped and the cells are worked out again from those left, and a music note shows
 * when there are none.
 */
@Composable
fun PlaylistCollage(
    artUris: List<String?>,
    modifier: Modifier = Modifier,
) {
    // Only ever grows for one cover list, so the layout can step down but never flip back.
    var failed by remember(artUris) { mutableStateOf(emptySet<String>()) }
    val covers = artUris.filterNotNull().take(MAX_COVERS) - failed

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        if (covers.isEmpty()) {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(0.6f),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            CoverCells(covers = covers, onCoverFailed = { failed = failed + it })
        }
    }
}

@Composable
private fun CoverCells(
    covers: List<String>,
    onCoverFailed: (String) -> Unit,
) {
    val cells = remember(covers.size) { thumbnailCells(covers.size) }
    val placed = remember(covers) { assignCoversToCells(covers, cells) }
    Layout(
        modifier = Modifier.fillMaxSize(),
        content = {
            placed.forEach { uri ->
                // Keyed, so a cover that moves when another fails is not loaded again.
                key(uri) {
                    AsyncImage(
                        model = uri,
                        contentDescription = null,
                        onError = { uri?.let(onCoverFailed) },
                        contentScale = ContentScale.Crop,
                    )
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        // Each edge is rounded once, so neighbours meet on the same pixel with no gap.
        val placeables =
            measurables.zip(cells) { measurable, cell ->
                val left = (width * cell.x).roundToInt()
                val top = (height * cell.y).roundToInt()
                val right = (width * (cell.x + cell.w)).roundToInt()
                val bottom = (height * (cell.y + cell.h)).roundToInt()
                Triple(
                    measurable.measure(Constraints.fixed(right - left, bottom - top)),
                    left,
                    top,
                )
            }
        layout(width, height) {
            placeables.forEach { (placeable, left, top) -> placeable.place(left, top) }
        }
    }
}

/** The page's cells for one to three covers. Four stay quarters: its big-hero cells are too thin here. */
internal fun thumbnailCells(coverCount: Int): List<CollageCell> =
    if (coverCount < MAX_COVERS) {
        collageCells(coverCount)
    } else {
        listOf('A' to (0f to 0f), 'B' to (0.5f to 0f), 'C' to (0f to 0.5f), 'D' to (0.5f to 0.5f))
            .map { (id, at) ->
                CollageCell(
                    id = id,
                    x = at.first,
                    y = at.second,
                    w = 0.5f,
                    h = 0.5f,
                    depth = CollageDepth.Front,
                    anchored = true,
                )
            }
    }
