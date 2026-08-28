package com.jpishimwe.syncplayer.ui.playlists

import com.jpishimwe.syncplayer.model.Song
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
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
        val cells = collageCells()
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
        val cells = collageCells().associateBy { it.id }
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
        val cells = collageCells()
        assertEquals(2, cells.count { it.anchored })
        assertEquals(2, cells.count { !it.anchored })
        // The flippers are B and D.
        assertEquals(setOf('B', 'D'), cells.filter { !it.anchored }.map { it.id }.toSet())
    }

    @Test
    fun `exactly one cell is on the Back depth layer`() {
        val cells = collageCells()
        val back = cells.filter { it.depth == CollageDepth.Back }
        assertEquals(1, back.size)
        assertEquals('D', back.single().id)
    }

    @Test
    fun `cells are declared in descending prominence order`() {
        val cells = collageCells()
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
        val d = collageCells().single { it.id == 'D' }
        assertEquals(0f, visibleAtPinArea(d), 1e-6f)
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
        val cells = collageCells()
        val assigned = assignCoversToCells(listOf("best", "second", "third", "fourth"), cells)
        assertEquals(listOf("best", "second", "third", "fourth"), assigned)
        // Cell A is index 0 and is the most prominent.
        assertEquals("best", assigned[cells.indexOfFirst { it.id == 'A' }])
    }

    @Test
    fun `assignment is one entry per cell, null once covers run out`() {
        val cells = collageCells()
        val assigned = assignCoversToCells(listOf("only"), cells)
        assertEquals(cells.size, assigned.size)
        assertEquals(1, assigned.count { it != null })
        assertEquals("only", assigned.first())
    }

    // ── hasEnoughCoversForCollage ──────────────────────────────────────────

    @Test
    fun `four distinct covers is enough, three is not`() {
        val three = (1..3).map { song(it.toLong(), "cover_$it") }
        val four = (1..4).map { song(it.toLong(), "cover_$it") }
        assertFalse(hasEnoughCoversForCollage(three))
        assertTrue(hasEnoughCoversForCollage(four))
    }

    @Test
    fun `duplicate covers do not count toward the four`() {
        val songs = (1..6).map { song(it.toLong(), if (it <= 4) "same" else "cover_$it") }
        // covers: "same" x4, "cover_5", "cover_6" -> 3 distinct
        assertFalse(hasEnoughCoversForCollage(songs))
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
        assertEquals(listOf(1, 3), eligibleCells(collageCells(), collapseFraction = 0f))
    }

    @Test
    fun `only the top flipper stays eligible once pinned`() {
        // Cell B (index 1) sits entirely inside the surviving band; cell D (index 3) is gone.
        assertEquals(listOf(1), eligibleCells(collageCells(), collapseFraction = 1f))
    }

    @Test
    fun `anchored cells are never eligible`() {
        val everyFraction = (0..10).map { it / 10f }
        everyFraction.forEach { f ->
            val eligible = eligibleCells(collageCells(), f)
            assertTrue(eligible.none { collageCells()[it].id in setOf('A', 'C') })
        }
    }

    @Test
    fun `a low flipper drops out partway through the collapse, before the seam pins`() {
        // Cell D starts at y=0.613, so the visible band eats it well before collapseFraction 1.
        // Just visible enough at a shallow collapse...
        assertTrue(3 in eligibleCells(collageCells(), collapseFraction = 0.2f))
        // ...gone by a deeper one, even though the seam has not finished travelling.
        assertTrue(3 !in eligibleCells(collageCells(), collapseFraction = 0.8f))
        // The crossing sits strictly inside (0f, 1f).
        val crossing = (1..99).map { it / 100f }.first { 3 !in eligibleCells(collageCells(), it) }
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
