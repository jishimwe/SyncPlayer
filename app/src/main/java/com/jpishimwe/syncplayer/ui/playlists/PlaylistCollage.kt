package com.jpishimwe.syncplayer.ui.playlists

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.home.tabs.CELL_A_WIDTH_FRACTION
import com.jpishimwe.syncplayer.ui.home.tabs.CELL_B_HEIGHT_FRACTION

// The pure tiling layer for the Living Collage ground. No composables and no Random live here:
// same playlist, same tiling, same cover order, every time. That determinism is what makes a
// screenshot harness possible later, and it is why this is a set of functions rather than logic
// buried inside a composable. Follows MiniPlayer.kt's progressFraction / upNextCount precedent.

/** Front tiles never move -- the ground is fixed. Back tiles carry the seam-travel parallax (Wave E). */
internal enum class CollageDepth { Front, Back }

/**
 * One tile of the mosaic, positioned as fractions in `[0f, 1f]` of the ground box. The cells of
 * every layout tile the box exactly -- no gaps, no overlap, covering it completely -- a property
 * [PlaylistCollageTest] asserts rather than trusts.
 */
internal data class CollageCell(
    val id: Char,
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val depth: CollageDepth,
    /** true = holds one cover for the life of the screen; false = flips through the pool (Wave D). */
    val anchored: Boolean,
)

// The four-cell layout: cell A's height, and cell B's -- the two horizontal cuts. Everything else
// is derived so the subdivision stays a clean guillotine: A and (B over C) share the left/right
// split at A_H, and D spans the full width below it.
private const val A_H = 0.613f
private const val B_H = 0.34f

/**
 * Only the top [COLLAGE_SURVIVING_BAND_FRACTION] of the ground survives once the seam pins;
 * everything below is under the opaque panel at every scroll position. Mirrors
 * `GROUND_SURVIVING_BAND_FRACTION` in `ui/shared/DetailSeam.kt` (0.221 / 0.618); duplicated here
 * because prominence is defined by it and this file is meant to stand alone for testing.
 */
internal const val COLLAGE_SURVIVING_BAND_FRACTION = 0.221f / 0.618f

/**
 * The cells for a playlist with [coverCount] distinct covers. Four or more get the four unequal
 * cells of [fourCells]; fewer get one still cell per cover, so no cover repeats (#216):
 *  - three: A at full height, B over C on its right -- the split `HistoryHeroGround` uses;
 *  - two: A and B, both at full height;
 *  - one: A alone, filling the box.
 *
 * The still cells are all Front and anchored: with no spare covers there is nothing to flip in.
 * Every layout is declared in descending prominence order.
 */
internal fun collageCells(coverCount: Int): List<CollageCell> {
    val restWidth = 1f - CELL_A_WIDTH_FRACTION
    return when (coverCount) {
        1 -> {
            listOf(stillCell('A', x = 0f, y = 0f, w = 1f, h = 1f))
        }

        2 -> {
            listOf(
                stillCell('A', x = 0f, y = 0f, w = CELL_A_WIDTH_FRACTION, h = 1f),
                stillCell('B', x = CELL_A_WIDTH_FRACTION, y = 0f, w = restWidth, h = 1f),
            )
        }

        3 -> {
            listOf(
                stillCell('A', x = 0f, y = 0f, w = CELL_A_WIDTH_FRACTION, h = 1f),
                stillCell(
                    'B',
                    x = CELL_A_WIDTH_FRACTION,
                    y = 0f,
                    w = restWidth,
                    h = CELL_B_HEIGHT_FRACTION,
                ),
                stillCell(
                    'C',
                    x = CELL_A_WIDTH_FRACTION,
                    y = CELL_B_HEIGHT_FRACTION,
                    w = restWidth,
                    h = 1f - CELL_B_HEIGHT_FRACTION,
                ),
            )
        }

        else -> {
            fourCells()
        }
    }
}

private fun stillCell(
    id: Char,
    x: Float,
    y: Float,
    w: Float,
    h: Float,
) = CollageCell(id, x, y, w, h, depth = CollageDepth.Front, anchored = true)

/**
 * The four fixed unequal cells. Prominence -- which cover goes where -- is **visible-at-pin area
 * first, total area as tiebreak**, not raw area: cell D is the largest tile but is entirely hidden
 * once the seam pins, so it is the least prominent. The ordering that falls out is A > B > C > D,
 * which puts the two best covers in the band that survives every scroll position.
 */
private fun fourCells(): List<CollageCell> =
    listOf(
        CollageCell(
            id = 'A',
            x = 0f,
            y = 0f,
            w = 0.6f,
            h = A_H,
            depth = CollageDepth.Front,
            anchored = true,
        ),
        CollageCell(
            id = 'B',
            x = 0.6f,
            y = 0f,
            w = 0.4f,
            h = B_H,
            depth = CollageDepth.Front,
            anchored = false,
        ),
        CollageCell(
            id = 'C',
            x = 0.6f,
            y = B_H,
            w = 0.4f,
            h = A_H - B_H,
            depth = CollageDepth.Front,
            anchored = true,
        ),
        CollageCell(
            id = 'D',
            x = 0f,
            y = A_H,
            w = 1f,
            h = 1f - A_H,
            depth = CollageDepth.Back,
            anchored = false,
        ),
    )

/** The fraction of the ground box a cell occupies inside the band that survives the seam pinning. */
internal fun visibleAtPinArea(
    cell: CollageCell,
    survivingBand: Float = COLLAGE_SURVIVING_BAND_FRACTION,
): Float {
    val visibleBottom = minOf(cell.y + cell.h, survivingBand)
    val visibleHeight = (visibleBottom - cell.y).coerceAtLeast(0f)
    return visibleHeight * cell.w
}

/**
 * Distinct non-null album-art URIs from the playlist's songs, ordered deterministically:
 *  1. the highest play count among songs sharing that cover, descending;
 *  2. the cover's first position in the playlist, ascending;
 *  3. `albumId`, ascending.
 *
 * So the most-played cover ranks first and ties break the same way on every device.
 */
internal fun rankCoversForCollage(songs: List<Song>): List<String> {
    data class CoverStat(
        val uri: String,
        val maxPlayCount: Int,
        val firstIndex: Int,
        val minAlbumId: Long,
    )

    val stats = LinkedHashMap<String, CoverStat>()
    songs.forEachIndexed { index, song ->
        val uri = song.albumArtUri ?: return@forEachIndexed
        val existing = stats[uri]
        stats[uri] =
            if (existing == null) {
                CoverStat(uri, song.playCount, index, song.albumId)
            } else {
                CoverStat(
                    uri,
                    maxOf(existing.maxPlayCount, song.playCount),
                    existing.firstIndex,
                    minOf(existing.minAlbumId, song.albumId),
                )
            }
    }

    return stats.values
        .sortedWith(
            compareByDescending<CoverStat> { it.maxPlayCount }
                .thenBy { it.firstIndex }
                .thenBy { it.minAlbumId },
        ).map { it.uri }
}

/**
 * Ranked covers into cells by descending cell prominence, so the most-played cover takes the most
 * prominent cell. Returns one entry per cell in the given cell order; `null` once the ranked list
 * is exhausted ([collageCells] never makes more cells than there are covers, but the function stays
 * total).
 */
internal fun assignCoversToCells(
    ranked: List<String>,
    cells: List<CollageCell>,
): List<String?> {
    val byProminence =
        cells.sortedWith(
            compareByDescending<CollageCell> { visibleAtPinArea(it) }
                .thenByDescending { it.w * it.h },
        )
    val assignment = HashMap<Char, String?>()
    byProminence.forEachIndexed { i, cell -> assignment[cell.id] = ranked.getOrNull(i) }
    return cells.map { assignment[it.id] }
}

/** From this many covers up, the hero is the full four-cell mosaic. */
private const val FULL_COLLAGE_COVERS = 4

/**
 * The covers the hero is laid out for: [ranked] without those in [failed], in the same order. A
 * song's art address is set even when its album has no artwork, so only a load can tell (#216).
 *
 * [FULL_COLLAGE_COVERS] or more are returned untouched, whatever failed: the full mosaic never
 * drops into a smaller layout because of a load.
 */
internal fun usableCovers(
    ranked: List<String>,
    failed: Set<String>,
): List<String> = if (ranked.size >= FULL_COLLAGE_COVERS) ranked else ranked - failed

/** A flipper needs at least this much of its own height inside the visible band to keep flipping. */
internal const val MIN_VISIBLE_FRACTION = 0.15f

/**
 * The fraction of the ground box still visible at [collapseFraction]: `1f` at arrival, tapering to
 * [COLLAGE_SURVIVING_BAND_FRACTION] once the seam pins. Everything below this line is under the
 * opaque panel. Monotonic, identity at `0f`.
 */
internal fun visibleGroundFraction(collapseFraction: Float): Float =
    1f - collapseFraction.coerceIn(0f, 1f) * (1f - COLLAGE_SURVIVING_BAND_FRACTION)

/**
 * Indices of the cells that may flip right now: not [CollageCell.anchored], and with at least
 * [MIN_VISIBLE_FRACTION] of their own height still inside the band visible at [collapseFraction].
 *
 * With four cells, both flippers (B, D) qualify at arrival; once the seam pins, only cells inside
 * the surviving ~36% do -- so the band keeps moving and the bottom tile freezes. Returning an empty
 * list is how the scheduler stalls the flip loop instead of the call site special-casing it.
 * **Nothing behind the opaque panel ever animates.**
 */
internal fun eligibleCells(
    cells: List<CollageCell>,
    collapseFraction: Float,
): List<Int> {
    val visible = visibleGroundFraction(collapseFraction)
    return cells.indices.filter { i ->
        val cell = cells[i]
        if (cell.anchored) {
            false
        } else {
            val visibleHeight = (minOf(cell.y + cell.h, visible) - cell.y).coerceAtLeast(0f)
            visibleHeight / cell.h >= MIN_VISIBLE_FRACTION
        }
    }
}

/** The drift applied to a Back-depth cell over the full seam travel. See [collageParallax]. */
private const val PARALLAX_MAX_TRANSLATE_DP = 6f
private const val PARALLAX_MAX_SCALE_DELTA = 0.03f

/** A Back cell's drift: a small upward shift and scale-up. Front cells stay at identity. */
internal data class CollageParallax(
    val translateYDp: Float,
    val scale: Float,
)

/**
 * The parallax for a Back-depth cell, driven by seam travel rather than a scroll offset -- the
 * ground is fixed, which is the whole point of the direction. `pl-collage-mechanics` says "back
 * layer moves ~0.9x the front", but the front's travel here is zero, so that number is unusable;
 * the drawing's own drift values are the spec instead: `translateY(0 -> -6dp)` and
 * `scale(1.0 -> 1.03)` across the full collapse.
 *
 * Monotonic in [collapseFraction], identity at `0f`, at its caps at `1f`. Cell D is the only Back
 * cell and sits at the bottom, so this reads only during arrival and early travel and does nothing
 * once pinned -- built as drawn; moving a Back cell into the surviving band is the obvious
 * follow-up if it earns its keep.
 */
internal fun collageParallax(collapseFraction: Float): CollageParallax {
    val f = collapseFraction.coerceIn(0f, 1f)
    return CollageParallax(
        translateYDp = -PARALLAX_MAX_TRANSLATE_DP * f,
        scale = 1f + PARALLAX_MAX_SCALE_DELTA * f,
    )
}
