package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [AliasGraph.normalize] (#151): single-hop, acyclic, deterministic over the whole row set. */
class AliasGraphTest {
    private fun alias(
        variant: String,
        canonical: String,
        at: Long,
        deletedAt: Long = 0L,
    ) = ArtistAliasEntity(variant, canonical, lastModified = at, deletedAt = deletedAt)

    /** Applies [AliasGraph.normalize]'s changes and returns the live variant → canonical map. */
    private fun normalized(rows: List<ArtistAliasEntity>): Map<String, String> =
        applied(rows).filter { it.deletedAt == 0L }.associate { it.variant to it.canonical }

    private fun applied(rows: List<ArtistAliasEntity>): List<ArtistAliasEntity> {
        val byVariant = rows.associateBy { it.variant }.toMutableMap()
        AliasGraph.normalize(rows).forEach { byVariant[it.variant] = it }
        return byVariant.values.sortedBy { it.variant }
    }

    @Test
    fun `a chain is flattened onto its root`() {
        val rows = listOf(alias("A", "B", 10), alias("B", "C", 20))

        assertEquals(mapOf("A" to "C", "B" to "C"), normalized(rows))
    }

    @Test
    fun `a long chain is flattened in one pass`() {
        val rows =
            listOf(alias("A", "B", 1), alias("B", "C", 2), alias("C", "D", 3), alias("D", "E", 4))

        assertEquals(mapOf("A" to "E", "B" to "E", "C" to "E", "D" to "E"), normalized(rows))
    }

    @Test
    fun `a two-cycle keeps the newer merge`() {
        val rows = listOf(alias("A", "B", 10), alias("B", "A", 20))

        assertEquals(mapOf("B" to "A"), normalized(rows))
    }

    @Test
    fun `a three-cycle drops its oldest edge and flattens the rest`() {
        val rows = listOf(alias("A", "B", 1), alias("B", "C", 2), alias("C", "A", 3))

        assertEquals(mapOf("B" to "A", "C" to "A"), normalized(rows))
    }

    @Test
    fun `a cycle tie on lastModified drops the lowest variant`() {
        val rows = listOf(alias("A", "B", 10), alias("B", "A", 10))

        assertEquals(mapOf("B" to "A"), normalized(rows))
    }

    @Test
    fun `a self-alias is tombstoned`() {
        assertEquals(emptyMap<String, String>(), normalized(listOf(alias("A", "A", 5))))
    }

    @Test
    fun `a tombstone takes no part in the graph`() {
        val rows = listOf(alias("A", "B", 10), alias("B", "C", 20, deletedAt = 20))

        assertTrue(AliasGraph.normalize(rows).isEmpty())
    }

    @Test
    fun `a rewritten row is stamped past every row that decided it`() {
        val rewritten =
            AliasGraph
                .normalize(
                    listOf(alias("A", "B", 10), alias("B", "C", 20)),
                ).single()

        assertEquals("A" to 21L, rewritten.variant to rewritten.lastModified)
    }

    @Test
    fun `normalising a normalised set changes nothing`() {
        val rows =
            listOf(alias("A", "B", 1), alias("B", "C", 2), alias("C", "A", 3), alias("X", "X", 4))

        assertTrue(AliasGraph.normalize(applied(rows)).isEmpty())
    }

    @Test
    fun `the result does not depend on row order`() {
        val rows =
            listOf(
                alias("A", "B", 1),
                alias("B", "C", 2),
                alias("C", "A", 3),
                alias("D", "C", 4),
                alias("E", "F", 5),
                alias("F", "G", 6),
            )
        val expected = applied(rows)

        repeat(20) { seed ->
            assertEquals(expected, applied(rows.shuffled(kotlin.random.Random(seed))))
        }
    }
}
