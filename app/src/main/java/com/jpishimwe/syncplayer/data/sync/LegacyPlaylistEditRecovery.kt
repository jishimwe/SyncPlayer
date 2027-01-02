package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEditNote
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase

/** Call inside the same transaction that saves or projects account playlist state. */
internal suspend fun SyncPlayerDatabase.recoverLegacyPlaylistEdits(
    account: String,
    device: String,
    projection: PlaylistStateProjection,
    freshLegacy: Map<String, FirestorePlaylist>,
) {
    val store = playlistStateDao()
    val candidates = store.identities().filter { it.account.isEmpty() && it.localOnly }
    if (candidates.isEmpty()) return
    val files = projection.resolver(account)
    for (identity in candidates) {
        val localId = identity.displayId ?: continue
        val local = store.display(localId) ?: continue
        val playlistId = identity.playlistId
        if (local.remoteId != playlistId) continue
        val cloud = freshLegacy[playlistId] ?: continue
        val legacy = store.authored(account, playlistId, PLAYLIST_LEGACY_WRITER) ?: continue
        val allNotes = playlistEditDao().forPlaylist(localId)
        val notes = allNotes.filter { it.canReplay(identity.migratedNotes) }
        if (notes.isEmpty()) continue

        val initial = listOf(legacy).decoded()
        val before = mergePlaylist(initial)
        val membership = store.displaySongIds(localId)
        val fingerprints =
            if (identity.migratedNotes) {
                store.entries("", playlistId).map { it.fingerprint }
            } else {
                store.displayEntries(localId).map { it.fingerprint }
            }
        val matchesLegacy = before.matches(local, membership, files)
        val noteScope = "$device:$playlistId:legacy-note"
        val editedDuplicate = identity.migratedNotes && notes.any { it.operationId != null }
        if (editedDuplicate &&
            local.deletedAt != 0L &&
            notes.any {
                it.operation == "delete" && it.operationId != null
            }
        ) {
            // Deleting the v1.5.0 device-only row tidied the duplicate, not the account playlist.
            if (notes.size == allNotes.size) {
                claimLegacyPlaylistDisplay(account, playlistId, localId)
                removeRecoveredNotes(localId, notes)
            }
            continue
        }
        val legacyModifiedAt = maxOf(cloud.lastModified, cloud.deletedAt ?: 0)
        val newerRename =
            notes.any { it.operation == "rename" && it.value == local.name } &&
                local.deletedAt == 0L &&
                local.lastModified > legacyModifiedAt
        val revived = before.deleted && newerRename
        val localOperations =
            if (notes.any {
                    it.operationId != null &&
                        (it.operation == "add" || it.operation == "remove")
                }
            ) {
                val authored = store.authored("", playlistId, PLAYLIST_LOCAL_WRITER) ?: continue
                listOf(authored).decoded()
            } else {
                emptyList()
            }
        val recovered =
            if (revived) {
                val accountOperations = store.forPlaylist(account, playlistId).decoded()
                if (accountOperations.any {
                        it is PlaylistOperation.Delete &&
                            !it.id.startsWith(LEGACY_PLAYLIST_PREFIX) &&
                            it.time >= local.lastModified
                    }
                ) {
                    continue
                }
                val accountState = mergePlaylist(accountOperations)
                reviveLegacyPlaylist(
                    initial,
                    accountState,
                    local,
                    fingerprints,
                    files,
                    noteScope,
                    "$playlistId:restore:${cloud.deletedAt}",
                    device,
                )
            } else {
                replayPlaylistNotes(
                    initial,
                    notes,
                    localOperations,
                    local,
                    fingerprints,
                    before.name,
                    legacyModifiedAt,
                    matchesLegacy,
                    files,
                    noteScope,
                    device,
                )
            }
        val after = mergePlaylist(initial + recovered)
        if (notes.size == allNotes.size &&
            (editedDuplicate || revived || matchesLegacy || after.matches(local, membership, files))
        ) {
            claimLegacyPlaylistDisplay(account, playlistId, localId)
        }
        if (recovered.isNotEmpty()) {
            journalRecoveredPlaylistEdits(account, device, playlistId, recovered, projection)
        }
        removeRecoveredNotes(localId, notes)
    }
}

private suspend fun SyncPlayerDatabase.removeRecoveredNotes(
    localId: Long,
    notes: List<PlaylistEditNote>,
) {
    for (batch in notes.chunked(HistoryCloud.PAGE_SIZE)) {
        playlistEditDao().removeRecovered(localId, batch.map { it.id })
    }
}

private fun replayPlaylistNotes(
    initial: List<PlaylistOperation>,
    notes: List<PlaylistEditNote>,
    localOperations: List<PlaylistOperation>,
    local: PlaylistEntity,
    fingerprints: List<String>,
    legacyName: String?,
    legacyModifiedAt: Long,
    matchesLegacy: Boolean,
    files: PlaylistFileResolver,
    noteScope: String,
    device: String,
): List<PlaylistOperation> {
    val replay =
        PlaylistOperationEdits(initial, maxOf(1, local.lastModified), files, writer = device)
    var reorderOccurrences = false
    for (note in notes) {
        if (note.retainedForJoin && note.isOutdated(local, fingerprints)) continue
        val naming = note.operation == "rename" || note.operation == "create"
        if (naming && local.lastModified <= legacyModifiedAt && note.value != legacyName) continue
        if (note.operationId != null && (note.operation == "add" || note.operation == "remove")) {
            continue
        }
        if (note.operation == "move" || (note.operationId != null && note.operation == "order")) {
            reorderOccurrences = true
            continue
        }
        val alreadyInLegacy =
            note.operation == "add" &&
                (note.retainedForJoin || matchesLegacy) &&
                note.value?.let(replay::contains) == true
        if (alreadyInLegacy) continue
        replay.apply(
            PlaylistEdit(note.operation, note.value),
            "$noteScope:${note.operationId ?: note.id}:${note.revision}",
        )
    }
    if (localOperations.isNotEmpty()) replay.recoverV150Membership(localOperations, noteScope)
    if (reorderOccurrences) {
        // A v1.5.0 move names a local occurrence. Replay the order using account occurrences.
        replay.apply(PlaylistEdit("order", fingerprints.joinToString(",")), "$noteScope:order")
    }
    return replay.added
}

private fun reviveLegacyPlaylist(
    initial: List<PlaylistOperation>,
    accountState: MergedPlaylist,
    local: PlaylistEntity,
    fingerprints: List<String>,
    files: PlaylistFileResolver,
    noteScope: String,
    restoreScope: String,
    device: String,
): List<PlaylistOperation> {
    val ordered = fingerprints.toMutableList()
    // Keep cloud occurrences whose files the local copy could not have shown.
    val localCounts = fingerprints.groupingBy { it }.eachCount()
    val missing = mutableMapOf<String, Int>()
    val legacyAdds =
        initial.filterIsInstance<PlaylistOperation.Add>().sortedWith { a, b ->
            compareRanks(a.key.rank(a.id), b.key.rank(b.id))
        }
    for ((index, track) in legacyAdds.withIndex()) {
        if (files.file(track.fingerprint) != null) continue
        val occurrence = missing.getOrDefault(track.fingerprint, 0) + 1
        missing[track.fingerprint] = occurrence
        if (localCounts.getOrDefault(track.fingerprint, 0) < occurrence) {
            ordered.add(index.coerceAtMost(ordered.size), track.fingerprint)
        }
    }
    val legacyCounts = legacyAdds.groupingBy { it.fingerprint }.eachCount()
    val occurrences = mutableMapOf<String, Int>()
    val existing =
        accountState.entries
            .groupingBy { it.fingerprint }
            .eachCount()
            .toMutableMap()
    val replay = PlaylistOperationEdits(initial, local.lastModified, files, writer = device)
    for ((index, fingerprint) in ordered.withIndex()) {
        val occurrence = occurrences.getOrDefault(fingerprint, 0) + 1
        occurrences[fingerprint] = occurrence
        val remaining = existing.getOrDefault(fingerprint, 0)
        if (remaining > 0) {
            existing[fingerprint] = remaining - 1
        } else {
            // Two devices restoring the same old occurrence publish the same operation ID.
            val source =
                if (occurrence <= legacyCounts.getOrDefault(fingerprint, 0)) {
                    "$restoreScope:$fingerprint:$occurrence"
                } else {
                    "$noteScope:revive:add:$index"
                }
            replay.apply(PlaylistEdit("add", fingerprint), source)
        }
    }
    replay.apply(PlaylistEdit("rename", local.name), "$noteScope:revive:name")
    return replay.added
}

private suspend fun SyncPlayerDatabase.journalRecoveredPlaylistEdits(
    account: String,
    device: String,
    playlistId: String,
    recovered: List<PlaylistOperation>,
    projection: PlaylistStateProjection,
) {
    val store = playlistStateDao()
    val local = store.authored(account, playlistId, PLAYLIST_LOCAL_WRITER)
    val confirmed = store.authored(account, playlistId, device)
    val displayId = store.identity(account, playlistId)?.displayId
    val change = displayId?.let { syncChangeDao().get(SyncChange.PLAYLIST, it.toString()) }
    val revision = maxOf(local?.revision ?: 0, confirmed?.revision ?: 0, change?.changed ?: 0) + 1
    val operations = canonicalPlaylistOperations(listOfNotNull(local).decoded() + recovered)
    store.put(
        PlaylistStateRow(
            account,
            playlistId,
            PLAYLIST_LOCAL_WRITER,
            PlaylistOperationCodec.encode(operations),
            revision,
        ),
    )
    projection.refreshPlaylist(account, playlistId)
    val id = checkNotNull(store.identity(account, playlistId)?.displayId)
    syncChangeDao().recordAtLeast(SyncChange.PLAYLIST, id.toString(), revision)
}

private fun PlaylistEditNote.canReplay(migratedNotes: Boolean): Boolean =
    (operationId == null || migratedNotes) &&
        when (operation) {
            "create", "rename" -> !value.isNullOrEmpty()
            "add", "remove" -> value?.matches(SONG_FINGERPRINT) == true
            "order" ->
                value != null &&
                    (value.isEmpty() || value.split(',').all(SONG_FINGERPRINT::matches))
            "delete" -> value == null
            "move" -> operationId != null && !value.isNullOrEmpty()
            else -> false
        }

private fun PlaylistEditNote.isOutdated(
    display: PlaylistEntity,
    fingerprints: List<String>,
): Boolean =
    when (operation) {
        "create", "rename" -> value != display.name
        "delete" -> display.deletedAt == 0L
        "order" -> value != fingerprints.joinToString(",")
        else -> false
    }

private fun MergedPlaylist.matches(
    local: PlaylistEntity,
    membership: List<Long>,
    files: PlaylistFileResolver,
): Boolean {
    if (local.name != name || (local.deletedAt != 0L) != deleted) return false
    val resolved = files.resolve(entries)
    return membership == entries.mapNotNull { resolved[it.id] }
}
