package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.AliasStateRow
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AliasStateMergeTest {
    @Test
    fun `adopting a newer signed-out edit keeps the older edit superseded`() {
        val first = alias("local", "A", "B", 100).copy(revision = 1, editId = "first")
        val next = first.copy(account = "", canonical = "C", modifiedAt = 200, editId = "second")
        val adopted = adoptUnsignedAlias("account", first, next)
        val confirmed = mergeOwnAlias(null, adopted.copy(writer = "device"), acknowledged = 0)

        assertEquals(setOf("first", "second"), confirmed.editIds())
        assertEquals(
            confirmed,
            mergeOwnAlias(confirmed, first.copy(writer = "device"), acknowledged = 0),
        )
    }

    @Test
    fun `a superseded edit from a restored backup cannot replace its own cloud successor`() {
        val restored = alias("device-a", "A", "B", 100).copy(revision = 1, editId = "first")
        val cloud =
            restored.copy(
                canonical = "C",
                modifiedAt = 200,
                revision = 2,
                editId = "second",
                previousEdits = "first",
            )
        assertEquals(cloud, mergeOwnAlias(cloud, restored, acknowledged = 0))

        val fresh = restored.copy(canonical = "D", editId = "fresh")
        val merged = mergeOwnAlias(cloud, fresh, acknowledged = 0)
        assertEquals("D", merged.canonical)
        assertEquals(setOf("first", "second", "fresh"), merged.editIds())
    }

    @Test
    fun `a pending unmerge survives a restored revision at the same document`() {
        val cloud = alias("device-a", "A", "B", 200).copy(revision = 2)
        val pending = cloud.copy(modifiedAt = 150, deleted = true)

        val merged = mergeOwnAlias(cloud, pending, acknowledged = 1)

        assertTrue(merged.deleted)
        assertEquals(201L, merged.modifiedAt)
        assertEquals(3L, merged.revision)
        assertEquals(merged, mergeOwnAlias(merged, pending, acknowledged = 1))
    }

    @Test
    fun `flattening a chain preserves both direct edits and unmerge reveals the original edge`() {
        val first = alias("device-a", "A", "B", 10)
        val next = alias("device-b", "B", "C", 20)
        val raw = listOf(first, next)

        assertEquals("C", projectAliases(raw, "device-a").single { it.variant == "A" }.canonical)
        assertEquals(first, aliasWinners(raw, "device-a").getValue("A"))
        assertEquals(
            "B",
            projectAliases(raw + next.copy(modifiedAt = 30, deleted = true), "device-a")
                .single { it.variant == "A" }
                .canonical,
        )
    }

    @Test
    fun `equal clocks use the device ID and removal stays a real edit`() {
        val onA = alias("device-a", "A", "B", 10)
        val onB = alias("device-b", "A", "B", 10).copy(deleted = true)

        assertEquals(onB, aliasWinners(listOf(onB, onA, onA), "device-a").getValue("A"))
        assertTrue(projectAliases(listOf(onA, onB), "device-b").single().deletedAt > 0)
    }

    @Test
    fun `cycle cleanup is deterministic without tombstoning authored records`() {
        val first = alias("device-a", "A", "B", 10)
        val next = alias("device-b", "B", "A", 20)
        val ordered = projectAliases(listOf(first, next), "device-a").associateBy { it.variant }
        val reversed =
            projectAliases(
                listOf(next, first, next),
                "device-b",
            ).associateBy { it.variant }

        assertEquals(ordered, reversed)
        assertTrue(ordered.getValue("A").deletedAt > 0)
        assertFalse(aliasWinners(listOf(first, next), "device-a").getValue("A").deleted)
    }

    private fun alias(
        writer: String,
        variant: String,
        canonical: String,
        time: Long,
    ) = AliasStateRow("account", writer, variant, canonical, time, deleted = false)
}
