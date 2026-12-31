package com.jpishimwe.syncplayer.data.sync

internal data class PlaylistEntry(
    val id: String,
    val fingerprint: String,
    val key: PlaylistOrderKey,
)

internal data class MergedPlaylist(
    val name: String?,
    val deleted: Boolean,
    val entries: List<PlaylistEntry>,
    val observed: Set<String>,
    val changedAt: Long,
)

/** The result depends only on the union of operations, regardless of arrival order or retries. */
internal fun mergePlaylist(operations: Collection<PlaylistOperation>): MergedPlaylist {
    val deletions = operations.filterIsInstance<PlaylistOperation.Delete>()
    val superseded = deletions.flatMapTo(mutableSetOf()) { it.observed }
    val coversLegacy = deletions.any { it.coversLegacy }
    val surviving =
        operations.filter {
            it !is PlaylistOperation.Delete &&
                it.id !in superseded &&
                (!coversLegacy || !it.id.startsWith(LEGACY_PLAYLIST_PREFIX))
        }
    val removed =
        operations.filterIsInstance<PlaylistOperation.Remove>().flatMapTo(
            mutableSetOf(),
        ) {
            it.entries
        }
    val moves = surviving.filterIsInstance<PlaylistOperation.Move>().groupBy { it.entry }
    val entries =
        surviving
            .filterIsInstance<PlaylistOperation.Add>()
            .groupBy { it.id }
            .values
            .mapNotNull { copies ->
                val add = copies.maxWithOrNull(playlistOperationOrder) ?: return@mapNotNull null
                if (add.id in removed) return@mapNotNull null
                val move = moves[add.id]?.maxWithOrNull(playlistOperationOrder)
                PlaylistEntry(add.id, add.fingerprint, move?.key ?: add.key)
            }.sortedWith { a, b -> compareRanks(a.key.rank(a.id), b.key.rank(b.id)) }
    val name =
        operations.filterIsInstance<PlaylistOperation.Name>().maxWithOrNull(
            playlistOperationOrder,
        )
    return MergedPlaylist(
        name = name?.name,
        deleted = deletions.isNotEmpty() && surviving.isEmpty(),
        entries = entries,
        observed = surviving.mapTo(mutableSetOf()) { it.id },
        changedAt = operations.maxOfOrNull { it.time } ?: 0,
    )
}

private val playlistOperationOrder =
    compareBy<PlaylistOperation> {
        it.time
    }.thenBy { it.writer }.thenBy { it.id }.thenBy { it.toString() }

internal fun canonicalPlaylistOperations(
    operations: Collection<PlaylistOperation>,
): List<PlaylistOperation> =
    operations.groupBy { it.id }.values.map {
        checkNotNull(
            it.maxWithOrNull(playlistOperationOrder),
        )
    }
