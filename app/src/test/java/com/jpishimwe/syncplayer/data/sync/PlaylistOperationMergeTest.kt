package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongFingerprintRow
import com.jpishimwe.syncplayer.data.local.SongTagLink
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PlaylistOperationMergeTest {
    @Test
    fun `positional undo restores the selected twin`() {
        val entries =
            listOf(
                PlaylistOperation.Add("middle", 1, "other", PlaylistOrderKey.initial(0)),
                PlaylistOperation.Add("second", 1, "same", PlaylistOrderKey.initial(1)),
                PlaylistOperation.Add("restored", 2, "same", PlaylistOrderKey.initial(2)),
            )
        val edits =
            PlaylistOperationEdits(entries, 100, PlaylistFileResolver(emptyList(), emptyList()))
        edits.reorderFiles(listOf(1, 2, 3), mapOf("restored" to 1L, "middle" to 2L, "second" to 3L))

        assertEquals(
            listOf("restored", "middle", "second"),
            mergePlaylist(entries + edits.added).entries.map { it.id },
        )
    }

    @Test
    fun `a saved add keeps its occurrence id when replayed after restore`() {
        val resolver = PlaylistFileResolver(emptyList(), emptyList())
        val first = PlaylistOperationEdits(emptyList(), 100, resolver)
        val restored = PlaylistOperationEdits(emptyList(), 100, resolver)
        val operation = PlaylistEdit("add", "0123456789abcdef")

        first.apply(operation, sourceId = "saved-note")
        restored.apply(operation, sourceId = "saved-note")

        assertEquals(first.added, restored.added)
        assertEquals(1, mergePlaylist(first.added + restored.added).entries.size)
    }

    @Test
    fun `one occurrence moves without changing its duplicate or dropping a missing song`() {
        val known = "0123456789abcdef"
        val absent = "1111111111111111"
        val entries =
            listOf(
                PlaylistOperation.Add("first", 10, known, PlaylistOrderKey.initial(0)),
                PlaylistOperation.Add("missing", 10, absent, PlaylistOrderKey.initial(1)),
                PlaylistOperation.Add("second", 10, known, PlaylistOrderKey.initial(2)),
            )
        val resolver = PlaylistFileResolver(listOf(SongFingerprintRow(1, known)), emptyList())
        val edits = PlaylistOperationEdits(entries, 100, resolver)

        edits.apply(PlaylistEdit("move", "second||first"))

        assertEquals("second", (edits.added.single() as PlaylistOperation.Move).entry)
        assertEquals(
            listOf(
                "second",
                "first",
                "missing",
            ),
            mergePlaylist(entries + edits.added).entries.map {
                it.id
            },
        )
    }

    @Test
    fun `a newer move does not advance the name clock`() {
        val entries =
            listOf(
                PlaylistOperation.Name("created", 10, "Old"),
                PlaylistOperation.Move(
                    "elsewhere",
                    900,
                    "some-entry",
                    PlaylistOrderKey.initial(0),
                ),
            )
        val edits =
            PlaylistOperationEdits(entries, 100, PlaylistFileResolver(emptyList(), emptyList()))
        edits.apply(PlaylistEdit("rename", "New"))

        assertEquals(100L, edits.added.single().time)
    }

    @Test
    fun `deletion suppresses a late legacy copy but leaves another edit visible`() {
        val first = PlaylistOperation.Add("old:first", 1, "song", PlaylistOrderKey.initial(0))
        val late = first.copy(id = "old:extra")
        val deleted = PlaylistOperation.Delete("removed", 10, setOf(first.id), coversLegacy = true)
        val added = first.copy(id = "new", time = 20)
        val independentOrders =
            listOf(listOf(first, deleted, late, added), listOf(added, first, late, deleted))

        for (operations in independentOrders) {
            assertEquals(listOf("new"), mergePlaylist(operations).entries.map { it.id })
        }
    }

    @Test
    fun `exact matches win and two tag routes do not show the same file twice`() {
        val old = "0123456789abcdef"
        val current = "1111111111111111"
        val resolver =
            PlaylistFileResolver(
                listOf(SongFingerprintRow(1, current)),
                listOf(SongTagLink(current, old, 100)),
            )
        val entries =
            listOf(
                PlaylistEntry("a", old, PlaylistOrderKey.initial(0)),
                PlaylistEntry("b", current, PlaylistOrderKey.initial(1)),
                PlaylistEntry("c", current, PlaylistOrderKey.initial(2)),
            )
        assertEquals(mapOf("b" to 1L, "c" to 1L), resolver.resolve(entries))
    }

    @Test
    fun `a removal does not affect a concurrent addition of the same fingerprint`() {
        val original = PlaylistOperation.Add("original", 1, "song", PlaylistOrderKey.initial(0))
        val added = original.copy(id = "new", time = 2)
        val remove = PlaylistOperation.Remove("remove", 2, setOf(original.id))
        val move = PlaylistOperation.Move("move", 3, original.id, PlaylistOrderKey.initial(1))

        assertEquals(
            listOf("new"),
            mergePlaylist(listOf(remove, added, original, move, added)).entries.map { it.id },
        )
    }

    @Test
    fun `an unobserved edit revives a deleted playlist without resurrecting its earlier members`() {
        val oldName = PlaylistOperation.Name("old:name", 10, "Playlist")
        val oldAdd = PlaylistOperation.Add("old:entry", 10, "old-song", PlaylistOrderKey.initial(0))
        val deleted =
            PlaylistOperation.Delete(
                "delete",
                20,
                setOf(oldAdd.id, oldName.id),
                coversLegacy = true,
            )
        val anotherOldCopy = oldAdd.copy(id = "old:second-entry")
        val renamed = PlaylistOperation.Name("rename", 20, "Renamed")

        assertTrue(mergePlaylist(listOf(oldName, oldAdd, deleted, anotherOldCopy)).deleted)
        val merged = mergePlaylist(listOf(renamed, anotherOldCopy, deleted, oldAdd, oldName))
        assertFalse(merged.deleted)
        assertEquals("Renamed", merged.name)
        assertTrue(merged.entries.isEmpty())
    }

    @Test
    fun `places remain distinct after repeated insertion between concurrently equal keys`() {
        val key = PlaylistOrderKey.initial(0)
        val lower = PlaylistEntry("a", "same-song", key)
        var upper = PlaylistEntry("b", "same-song", key)

        repeat(1_000) {
            val middle =
                PlaylistEntry("new-$it", "other-song", PlaylistOrderKey.between(lower, upper))
            assertTrue(compareRanks(lower.key.rank(lower.id), middle.key.rank(middle.id)) < 0)
            assertTrue(compareRanks(middle.key.rank(middle.id), upper.key.rank(upper.id)) < 0)
            upper = middle
        }
    }
}
