package com.jpishimwe.syncplayer.data.sync

/** Translate the v1.5.0 device-only membership journal onto the joined playlist. */
internal fun PlaylistOperationEdits.recoverV150Membership(
    localOperations: List<PlaylistOperation>,
    source: String,
) {
    val seeds =
        localOperations
            .filterIsInstance<PlaylistOperation.Add>()
            .filter { it.id.startsWith("display:") }
            .sortedWith { a, b -> compareRanks(a.key.rank(a.id), b.key.rank(b.id)) }
    val removed =
        localOperations
            .filterIsInstance<PlaylistOperation.Remove>()
            .flatMapTo(mutableSetOf()) { it.entries }
    val accountOccurrences =
        currentEntries()
            .groupBy {
                it.fingerprint
            }.mapValues { ArrayDeque(it.value) }
    val syncedRemovals = mutableSetOf<String>()
    for (seed in seeds) {
        // The local seed and the legacy snapshot identify equal fingerprints by occurrence order.
        val synced = accountOccurrences[seed.fingerprint]?.removeFirstOrNull()
        if (synced != null && seed.id in removed) syncedRemovals += synced.id
    }
    removeKnownEntries(syncedRemovals, "$source:membership-removals")

    // An addition removed again on the device is absent from the surviving local journal.
    for (entry in mergePlaylist(localOperations).entries) {
        if (!entry.id.startsWith("display:")) {
            apply(PlaylistEdit("add", entry.fingerprint), "$source:membership-add:${entry.id}")
        }
    }
}
