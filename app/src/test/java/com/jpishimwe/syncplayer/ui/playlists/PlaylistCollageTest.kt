package com.jpishimwe.syncplayer.ui.playlists

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs

/**
 * The pure tiling layer for the Living Collage ground. The rendered mosaic is deliberately
 * invisible to the instrumented suite -- its ground is cleared from the semantics tree and its
 * motion is invisible by construction -- so the layer that decides *what the mosaic is* is tested
 * exhaustively here instead.
 */
class PlaylistCollageTest {
    private fun song(
        id: Long,
        albumArtUri: String?,
        playCount: Int = 0,
        albumId: Long = id,
    ) = Song(
        id = id,
        title = "t$id",
        artist = "a$id",
        albumArtist = "a$id",
        album = "al$id",
        albumId = albumId,
        duration = 1000L,
        trackNumber = 1,
        year = 2020,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = albumArtUri,
        playCount = playCount,
    )

    // ── collageCells: geometry ────────────────────────────────────────────────

    @Test
    fun `the four cells tile the ground box exactly`() {
        val cells = collageCells(4)
        // Total area is exactly 1.
        val area = cells.sumOf { (it.w * it.h).toDouble() }
        assertTrue(abs(area - 1.0) < 1e-4, "cells cover area $area, expected 1.0")
        // Every cell stays inside the unit box.
        cells.forEach {
            assertTrue(it.x >= 0f && it.y >= 0f)
            assertTrue(it.x + it.w <= 1f + 1e-4f)
            assertTrue(it.y + it.h <= 1f + 1e-4f)
        }
    }

    @Test
    fun `the cells meet with no gap along their shared seams`() {
        val cells = collageCells(4).associateBy { it.id }
        val a = cells.getValue('A')
        val b = cells.getValue('B')
        val c = cells.getValue('C')
        val d = cells.getValue('D')
        // A's right edge is B and C's left edge.
        assertEquals(b.x, a.x + a.w, 1e-4f)
        assertEquals(c.x, a.x + a.w, 1e-4f)
        // B stacks on C.
        assertEquals(c.y, b.y + b.h, 1e-4f)
        // A, and B-over-C, share the horizontal cut where D begins.
        assertEquals(d.y, a.y + a.h, 1e-4f)
        assertEquals(d.y, c.y + c.h, 1e-4f)
        // D spans the full width.
        assertEquals(1f, d.w, 1e-4f)
    }

    @Test
    fun `exactly two cells are anchored and two flip`() {
        val cells = collageCells(4)
        assertEquals(2, cells.count { it.anchored })
        assertEquals(2, cells.count { !it.anchored })
        // The flippers are B and D.
        assertEquals(setOf('B', 'D'), cells.filter { !it.anchored }.map { it.id }.toSet())
    }

    @Test
    fun `exactly one cell is on the Back depth layer`() {
        val cells = collageCells(4)
        val back = cells.filter { it.depth == CollageDepth.Back }
        assertEquals(1, back.size)
        assertEquals('D', back.single().id)
    }

    @Test
    fun `cells are declared in descending prominence order`() {
        val cells = collageCells(4)
        // Prominence: visible-at-pin area first, total area as tiebreak.
        val sorted =
            cells.sortedWith(
                compareByDescending<CollageCell> { visibleAtPinArea(it) }
                    .thenByDescending { it.w * it.h },
            )
        assertEquals(cells.map { it.id }, sorted.map { it.id })
        assertEquals(listOf('A', 'B', 'C', 'D'), cells.map { it.id })
    }

    @Test
    fun `cell D contributes nothing to the surviving band`() {
        val d = collageCells(4).single { it.id == 'D' }
        assertEquals(0f, visibleAtPinArea(d), 1e-6f)
    }

    // ── collageCells: one, two and three covers (#216) ───────────────────────

    @Test
    fun `one to three covers get one cell each and tile the box exactly`() {
        (1..3).forEach { count ->
            val cells = collageCells(count)
            assertEquals(count, cells.size)
            // Sampling the box: every point sits in exactly one cell, so no gap and no overlap.
            for (ix in 0 until 100) {
                for (iy in 0 until 100) {
                    val x = (ix + 0.5f) / 100
                    val y = (iy + 0.5f) / 100
                    val hits =
                        cells.count { x >= it.x && x < it.x + it.w && y >= it.y && y < it.y + it.h }
                    assertEquals(1, hits, "$count covers: $hits cells at ($x, $y)")
                }
            }
            val area = cells.sumOf { (it.w * it.h).toDouble() }
            assertEquals(1.0, area, 1e-4)
            cells.forEach {
                assertTrue(it.x >= 0f && it.y >= 0f)
                assertTrue(it.x + it.w <= 1f + 1e-4f && it.y + it.h <= 1f + 1e-4f)
            }
        }
    }

    @Test
    fun `one to three covers are laid out as drawn`() {
        val one = collageCells(1).single()
        assertEquals(1f, one.w, 1e-4f)
        assertEquals(1f, one.h, 1e-4f)

        val (wide, narrow) = collageCells(2)
        assertEquals(0.6f, wide.w, 1e-4f)
        assertEquals(1f, wide.h, 1e-4f)
        assertEquals(0.4f, narrow.w, 1e-4f)
        assertEquals(1f, narrow.h, 1e-4f)

        val (a, b, c) = collageCells(3)
        assertEquals(0.6f, a.w, 1e-4f)
        assertEquals(1f, a.h, 1e-4f)
        assertEquals(0.6f, b.x, 1e-4f)
        assertEquals(0.6f, c.x, 1e-4f)
        assertEquals(c.y, b.y + b.h, 1e-4f)
    }

    @Test
    fun `with one to three covers every cell is still at every collapse fraction`() {
        (1..3).forEach { count ->
            val cells = collageCells(count)
            assertTrue(cells.all { it.anchored && it.depth == CollageDepth.Front })
            (0..10).forEach { assertTrue(eligibleCells(cells, it / 10f).isEmpty()) }
        }
    }

    @Test
    fun `one to three covers each appear once, the most-played in the most prominent cell`() {
        val covers = listOf("best", "second", "third")
        (1..3).forEach { count ->
            val cells = collageCells(count)
            val ranked = covers.take(count)
            assertEquals(ranked, assignCoversToCells(ranked, cells))
            // Cell A holds "best", and it leads both at the pin and at arrival.
            val lead = cells.first()
            cells.drop(1).forEach {
                assertTrue(visibleAtPinArea(lead) > visibleAtPinArea(it))
                assertTrue(lead.w * lead.h > it.w * it.h)
            }
        }
    }

    @Test
    fun `four or more covers keep the original four cells`() {
        val expected =
            listOf(
                CollageCell('A', 0f, 0f, 0.6f, 0.613f, CollageDepth.Front, anchored = true),
                CollageCell('B', 0.6f, 0f, 0.4f, 0.34f, CollageDepth.Front, anchored = false),
                CollageCell('C', 0.6f, 0.34f, 0.4f, 0.273f, CollageDepth.Front, anchored = true),
                CollageCell('D', 0f, 0.613f, 1f, 0.387f, CollageDepth.Back, anchored = false),
            )
        listOf(4, 5, 40).forEach { count ->
            val cells = collageCells(count)
            assertEquals(expected.size, cells.size)
            expected.zip(cells).forEach { (want, got) ->
                assertEquals(want.id, got.id)
                assertEquals(want.x, got.x, 1e-4f)
                assertEquals(want.y, got.y, 1e-4f)
                assertEquals(want.w, got.w, 1e-4f)
                assertEquals(want.h, got.h, 1e-4f)
                assertEquals(want.depth, got.depth)
                assertEquals(want.anchored, got.anchored)
            }
        }
    }

    // ── rankCoversForCollage ─────────────────────────────────────────────────

    @Test
    fun `ranking is distinct and drops nulls`() {
        val songs =
            listOf(
                song(1, "cover_a"),
                song(2, null),
                song(3, "cover_a"),
                song(4, "cover_b"),
            )
        assertEquals(listOf("cover_a", "cover_b"), rankCoversForCollage(songs))
    }

    @Test
    fun `ranking orders by the highest play count among songs sharing a cover`() {
        val songs =
            listOf(
                song(1, "low", playCount = 1),
                song(2, "high", playCount = 2),
                song(3, "high", playCount = 40),
                song(4, "mid", playCount = 10),
            )
        assertEquals(listOf("high", "mid", "low"), rankCoversForCollage(songs))
    }

    @Test
    fun `equal play counts break the tie by first position in the playlist`() {
        val songs =
            listOf(
                song(1, "earlier", playCount = 5),
                song(2, "later", playCount = 5),
            )
        assertEquals(listOf("earlier", "later"), rankCoversForCollage(songs))
        // ... and independent of the play count that broke nothing:
        assertEquals(
            listOf("earlier", "later"),
            rankCoversForCollage(listOf(song(1, "earlier", 0), song(2, "later", 0))),
        )
    }

    @Test
    fun `a cover seen on several albums keeps its first position and its lowest albumId`() {
        // albumId is the last-resort determinism guard; a cover shared across a compilation still
        // ranks by where it first appears, and its play count is the max across all its songs.
        val songs =
            listOf(
                song(1, "comp", playCount = 1, albumId = 50),
                song(2, "solo", playCount = 9, albumId = 3),
                song(3, "comp", playCount = 20, albumId = 8),
            )
        assertEquals(listOf("comp", "solo"), rankCoversForCollage(songs))
    }

    // ── assignCoversToCells ─────────────────────────────────────────────────

    @Test
    fun `the most-played cover lands in the most prominent cell`() {
        val cells = collageCells(4)
        val assigned = assignCoversToCells(listOf("best", "second", "third", "fourth"), cells)
        assertEquals(listOf("best", "second", "third", "fourth"), assigned)
        // Cell A is index 0 and is the most prominent.
        assertEquals("best", assigned[cells.indexOfFirst { it.id == 'A' }])
    }

    @Test
    fun `assignment is one entry per cell, null once covers run out`() {
        val cells = collageCells(4)
        val assigned = assignCoversToCells(listOf("only"), cells)
        assertEquals(cells.size, assigned.size)
        assertEquals(1, assigned.count { it != null })
        assertEquals("only", assigned.first())
    }

    // ── usableCovers ───────────────────────────────────────────────────────

    @Test
    fun `below four covers, the ones that failed are dropped and the order is kept`() {
        val three = listOf("a", "b", "c")
        assertEquals(three, usableCovers(three, emptySet()))
        assertEquals(listOf("b", "c"), usableCovers(three, setOf("a")))
        assertEquals(listOf("a", "c"), usableCovers(three, setOf("b")))
        assertEquals(listOf("c"), usableCovers(three, setOf("a", "b")))
        assertEquals(listOf("b"), usableCovers(listOf("a", "b"), setOf("a")))
    }

    @Test
    fun `no usable cover leaves nothing to lay out`() {
        assertEquals(emptyList<String>(), usableCovers(listOf("a", "b"), setOf("a", "b")))
        assertEquals(emptyList<String>(), usableCovers(emptyList(), emptySet()))
    }

    @Test
    fun `four or more covers are untouched however many failed`() {
        val four = listOf("a", "b", "c", "d")
        val five = four + "e"
        assertEquals(four, usableCovers(four, setOf("a")))
        assertEquals(four, usableCovers(four, four.toSet()))
        assertEquals(five, usableCovers(five, setOf("a", "e")))
    }

    @Test
    fun `a failure that is not one of the covers changes nothing`() {
        assertEquals(listOf("a", "b"), usableCovers(listOf("a", "b"), setOf("z")))
    }

    // ── visibleGroundFraction / eligibleCells ─────────────────────────────

    @Test
    fun `visible ground is the whole box at arrival and the surviving band when pinned`() {
        assertEquals(1f, visibleGroundFraction(0f), 1e-6f)
        assertEquals(COLLAGE_SURVIVING_BAND_FRACTION, visibleGroundFraction(1f), 1e-6f)
        // Monotonically decreasing in between.
        assertTrue(visibleGroundFraction(0.25f) > visibleGroundFraction(0.75f))
    }

    @Test
    fun `both flippers are eligible at arrival`() {
        assertEquals(listOf(1, 3), eligibleCells(collageCells(4), collapseFraction = 0f))
    }

    @Test
    fun `only the top flipper stays eligible once pinned`() {
        // Cell B (index 1) sits entirely inside the surviving band; cell D (index 3) is gone.
        assertEquals(listOf(1), eligibleCells(collageCells(4), collapseFraction = 1f))
    }

    @Test
    fun `anchored cells are never eligible`() {
        val everyFraction = (0..10).map { it / 10f }
        everyFraction.forEach { f ->
            val eligible = eligibleCells(collageCells(4), f)
            assertTrue(eligible.none { collageCells(4)[it].id in setOf('A', 'C') })
        }
    }

    @Test
    fun `a low flipper drops out partway through the collapse, before the seam pins`() {
        // Cell D starts at y=0.613, so the visible band eats it well before collapseFraction 1.
        // Just visible enough at a shallow collapse...
        assertTrue(3 in eligibleCells(collageCells(4), collapseFraction = 0.2f))
        // ...gone by a deeper one, even though the seam has not finished travelling.
        assertTrue(3 !in eligibleCells(collageCells(4), collapseFraction = 0.8f))
        // The crossing sits strictly inside (0f, 1f).
        val crossing = (1..99).map { it / 100f }.first { 3 !in eligibleCells(collageCells(4), it) }
        assertTrue(crossing > 0f && crossing < 1f, "crossing at $crossing")
    }

    // ── rotationYFor ──────────────────────────────────────────────────────

    @Test
    fun `the flip is halved about the 90 degree crossing`() {
        assertEquals(0f, rotationYFor(0f), 1e-6f)
        assertEquals(90f, rotationYFor(90f), 1e-6f)
        // Just past the crossing the face snaps to -90 and turns back toward flat.
        assertEquals(-89f, rotationYFor(91f), 1e-6f)
        assertEquals(0f, rotationYFor(180f), 1e-6f)
        // The visible angle never exceeds a quarter turn either way.
        (0..180).forEach { assertTrue(kotlin.math.abs(rotationYFor(it.toFloat())) <= 90f) }
    }

    // ── collageParallax ──────────────────────────────────────────────────

    @Test
    fun `parallax is identity at arrival and at its caps when pinned`() {
        val atArrival = collageParallax(0f)
        assertEquals(0f, atArrival.translateYDp, 1e-6f)
        assertEquals(1f, atArrival.scale, 1e-6f)

        val pinned = collageParallax(1f)
        assertEquals(-6f, pinned.translateYDp, 1e-6f)
        assertEquals(1.03f, pinned.scale, 1e-6f)
    }

    @Test
    fun `parallax is monotonic in collapseFraction and clamps outside 0 to 1`() {
        val quarter = collageParallax(0.25f)
        val threeQuarter = collageParallax(0.75f)
        assertTrue(threeQuarter.translateYDp < quarter.translateYDp)
        assertTrue(threeQuarter.scale > quarter.scale)
        assertEquals(collageParallax(0f), collageParallax(-0.5f))
        assertEquals(collageParallax(1f), collageParallax(2f))
    }
}
