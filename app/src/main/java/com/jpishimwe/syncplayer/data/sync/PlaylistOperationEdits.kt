package com.jpishimwe.syncplayer.data.sync

import java.util.UUID

internal class PlaylistOperationEdits(
    initial: List<PlaylistOperation>,
    private val now: Long,
    private val resolver: PlaylistFileResolver,
    private val writer: String = "",
) {
    private var known = initial
    private var replayId: String? = null
    private var replayOrdinal = 0
    val added = mutableListOf<PlaylistOperation>()

    fun apply(
        edit: PlaylistEdit,
        sourceId: String? = null,
    ) {
        replayId = sourceId
        replayOrdinal = 0
        val value = edit.value
        when (edit.operation) {
            "create", "rename" ->
                if (value != null) {
                    val previous =
                        known.filterIsInstance<PlaylistOperation.Name>().maxOfOrNull {
                            it.time
                        }
                    append(PlaylistOperation.Name(id(), editTime(previous), value, writer))
                }
            "delete" -> {
                val observed = mergePlaylist(known).observed
                append(PlaylistOperation.Delete(id(), now, observed, coversLegacy = true))
            }
            "add" -> if (value != null) add(value)
            "remove" -> if (value != null) remove(value)
            "order" -> if (value != null) reorder(value.split(',').filter(String::isNotEmpty))
            "move" -> if (value != null) moveOccurrence(value)
        }
    }

    private fun moveOccurrence(value: String) {
        val (id, before, after) = value.split('|').takeIf { it.size == 3 } ?: return
        val entries = mergePlaylist(known).entries
        val moved = entries.firstOrNull { it.id == id } ?: return
        val rest = entries.filter { it.id != id }
        val previous = rest.indexOfFirst { it.id == before }
        val next = rest.indexOfFirst { it.id == after }
        if (previous < 0 && next < 0) return
        val at = if (previous >= 0) previous + 1 else next
        val key = PlaylistOrderKey.between(rest.getOrNull(at - 1), rest.getOrNull(at))
        append(PlaylistOperation.Move(id(), moveTime(moved.id), moved.id, key, writer))
    }

    private fun add(fingerprint: String) {
        val at = PlaylistOrderKey.between(mergePlaylist(known).entries.lastOrNull(), null)
        append(PlaylistOperation.Add(id(), now, fingerprint, at))
    }

    private fun remove(fingerprint: String) {
        val file = resolver.file(fingerprint)
        val matched =
            mergePlaylist(known)
                .entries
                .filter {
                    it.fingerprint == fingerprint ||
                        (file != null && resolver.file(it.fingerprint)?.songId == file.songId)
                }.mapTo(mutableSetOf()) { it.id }
        removeKnownEntries(matched)
    }

    fun removeKnownEntries(
        entries: Set<String>,
        sourceId: String? = null,
    ) {
        if (entries.isNotEmpty()) {
            val operationId = sourceId?.let { replayOperationId(it, 0) } ?: id()
            append(PlaylistOperation.Remove(operationId, now, entries))
        }
    }

    fun currentEntries(): List<PlaylistEntry> = mergePlaylist(known).entries

    private fun reorder(fingerprints: List<String>) {
        val playlist = mergePlaylist(known)
        val resolved = resolver.resolve(playlist.entries)
        val candidates =
            playlist.entries
                .filter { resolved.containsKey(it.id) }
                .groupBy { resolver.file(it.fingerprint)?.fingerprint ?: it.fingerprint }
                .mapValues { ArrayDeque(it.value) }
        val desired = fingerprints.mapNotNull { candidates[it]?.removeFirstOrNull() }
        reorderEntries(playlist.entries, desired)
    }

    fun reorderFiles(
        songIds: List<Long>,
        bindings: Map<String, Long>,
    ) {
        val entries = mergePlaylist(known).entries
        val candidates = entries.groupBy { bindings[it.id] }.mapValues { ArrayDeque(it.value) }
        val desired = songIds.mapNotNull { candidates[it]?.removeFirstOrNull() }
        reorderEntries(entries, desired)
    }

    private fun reorderEntries(
        entries: List<PlaylistEntry>,
        desired: List<PlaylistEntry>,
    ) {
        val positions = entries.mapIndexed { index, entry -> entry.id to index }.toMap()
        val anchors = longestOrderedSubsequence(desired.map { positions.getValue(it.id) })
        val ordered = entries.toMutableList()
        for ((target, entry) in desired.withIndex()) {
            if (target in anchors) continue
            ordered.removeAll { it.id == entry.id }
            val previous = desired.getOrNull(target - 1)
            val insert =
                if (previous != null) {
                    ordered.indexOfFirst { it.id == previous.id } + 1
                } else {
                    val nextAnchor = desired.indices.firstOrNull { it > target && it in anchors }
                    val next = nextAnchor?.let { desired[it].id }
                    ordered.indexOfFirst { it.id == next }.coerceAtLeast(0)
                }
            val key =
                PlaylistOrderKey.between(
                    ordered.getOrNull(insert - 1),
                    ordered.getOrNull(insert),
                )
            append(PlaylistOperation.Move(id(), moveTime(entry.id), entry.id, key, writer))
            ordered.add(insert, entry.copy(key = key))
        }
    }

    private fun append(operation: PlaylistOperation) {
        known = known + operation
        added += operation
    }

    fun contains(fingerprint: String): Boolean =
        mergePlaylist(known).entries.any {
            it.fingerprint ==
                fingerprint
        }

    private fun moveTime(entryId: String): Long =
        editTime(
            known
                .filter {
                    (it is PlaylistOperation.Add && it.id == entryId) ||
                        (it is PlaylistOperation.Move && it.entry == entryId)
                }.maxOfOrNull { it.time },
        )

    private fun editTime(previous: Long?): Long = maxOf(now, (previous ?: 0) + 1)

    private fun id(): String =
        replayId?.let {
            replayOperationId(it, replayOrdinal++)
        }
            ?: UUID.randomUUID().toString()
}

private fun replayOperationId(
    sourceId: String,
    ordinal: Int,
): String = UUID.nameUUIDFromBytes("$sourceId:$ordinal".toByteArray(Charsets.UTF_8)).toString()

/** Leave a longest already-ordered set alone, so a drag that moves one entry emits one move. */
private fun longestOrderedSubsequence(positions: List<Int>): Set<Int> {
    val ends = mutableListOf<Int>()
    val previous = IntArray(positions.size) { -1 }
    for ((index, position) in positions.withIndex()) {
        val found = ends.binarySearchBy(position) { positions[it] }
        val slot = if (found >= 0) found else -found - 1
        previous[index] = if (slot > 0) ends[slot - 1] else -1
        if (slot == ends.size) ends += index else ends[slot] = index
    }
    val anchors = mutableSetOf<Int>()
    var end = ends.lastOrNull() ?: -1
    while (end >= 0) {
        anchors += end
        end = previous[end]
    }
    return anchors
}
