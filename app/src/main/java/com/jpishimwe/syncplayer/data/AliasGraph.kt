package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.ArtistAliasEntity

/**
 * Keeps `artist_alias` single-hop and acyclic (#151). `songs_resolved` maps a variant through
 * one alias join, so a chain (A→B plus B→C) mis-resolves A to B, and a cycle (A→B plus B→A)
 * swaps two names. Each can form from two merges that are valid alone, made on two devices.
 *
 * Rejecting the offending row on pull would diverge -- each device would reject the other's --
 * so instead [normalize] is a **deterministic function of the whole row set**, run on every
 * device after a pull and after every local merge (blockers plan, open question 4, option a):
 *
 * 1. A self-alias (A→A) is tombstoned.
 * 2. A cycle loses its **oldest** edge -- lowest `lastModified`, then lowest `variant` -- so the
 *    most recent merge in it stands, as last-write-wins would have it.
 * 3. A chain is flattened: every variant points straight at its root (A→B, B→C ⇒ A→C, B→C).
 *
 * A rewritten row is stamped one past the newest `lastModified` among the rows that decided it:
 * deterministic, so every device computes identical rows from identical input, and strictly
 * newer than those inputs, so a later pull of the unnormalised originals loses to it.
 */
object AliasGraph {
    /** The rows that must change for [rows] to be normalised; empty when it already is. */
    fun normalize(rows: List<ArtistAliasEntity>): List<ArtistAliasEntity> {
        val changes = sortedMapOf<String, ArtistAliasEntity>()
        val edges = rows.filter { it.deletedAt == 0L }.associateBy { it.variant }.toMutableMap()

        for (self in edges.values.filter { it.variant == it.canonical }) {
            changes[self.variant] = self.tombstoned(self.lastModified + 1)
            edges.remove(self.variant)
        }

        for (cycle in cycles(edges)) {
            val oldest = cycle.minWith(compareBy({ it.lastModified }, { it.variant }))
            changes[oldest.variant] = oldest.tombstoned(cycle.maxOf { it.lastModified } + 1)
            edges.remove(oldest.variant)
        }

        for (edge in edges.values) {
            val path = pathToRoot(edge, edges)
            val root = path.last().canonical
            if (root != edge.canonical) {
                changes[edge.variant] =
                    edge.copy(canonical = root, lastModified = path.maxOf { it.lastModified } + 1)
            }
        }
        return changes.values.toList()
    }

    /** Every cycle in the variant→canonical function; each component holds at most one. */
    private fun cycles(edges: Map<String, ArtistAliasEntity>): List<List<ArtistAliasEntity>> {
        val done = mutableSetOf<String>()
        val found = mutableListOf<List<ArtistAliasEntity>>()
        for (start in edges.keys.sorted()) {
            val path = mutableListOf<String>()
            var node: String? = start
            while (node != null && node !in done && node !in path) {
                path += node
                node = edges[node]?.canonical
            }
            if (node != null && node in path) {
                found += path.subList(path.indexOf(node), path.size).map { edges.getValue(it) }
            }
            done += path
        }
        return found
    }

    /** The edges from [edge] to its root, in order; [edges] must be acyclic. */
    private fun pathToRoot(
        edge: ArtistAliasEntity,
        edges: Map<String, ArtistAliasEntity>,
    ): List<ArtistAliasEntity> = generateSequence(edge) { edges[it.canonical] }.toList()

    private fun ArtistAliasEntity.tombstoned(at: Long) = copy(deletedAt = at, lastModified = at)
}
