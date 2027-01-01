package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase

/** Reuse or retire an unchanged local snapshot only after the account's legacy copy is known. */
internal suspend fun SyncPlayerDatabase.reconcileLegacyPlaylistCopies(
    account: String,
    projection: PlaylistStateProjection,
) {
    val store = playlistStateDao()
    val candidates =
        store.identities().filter {
            it.account.isEmpty() && it.localOnly && !it.migratedNotes && it.displayId != null
        }
    if (candidates.isEmpty()) return
    val files = projection.resolver(account)
    for (identity in candidates) {
        val localId = checkNotNull(identity.displayId)
        val local = store.display(localId) ?: continue
        val playlistId = identity.playlistId
        if (local.remoteId != playlistId || local.accountHidden || local.deletedAt != 0L) continue
        val legacy = store.authored(account, playlistId, PLAYLIST_LEGACY_WRITER) ?: continue
        val snapshot = mergePlaylist(listOf(legacy).decoded())
        if (snapshot.deleted || local.name != snapshot.name) continue
        if (hasUnsentPlaylistEdits(localId)) continue
        val resolved = files.resolve(snapshot.entries)
        if (store.displaySongIds(localId) !=
            snapshot.entries.mapNotNull { resolved[it.id] }
        ) {
            continue
        }

        claimLegacyPlaylistDisplay(account, playlistId, localId)
    }
}

internal suspend fun SyncPlayerDatabase.claimLegacyPlaylistDisplay(
    account: String,
    playlistId: String,
    localId: Long,
) {
    val store = playlistStateDao()
    val syncedId = store.identity(account, playlistId)?.displayId
    store.removeState("", playlistId, PLAYLIST_LOCAL_WRITER)
    store.clearEntries("", playlistId)
    store.removeIdentity("", playlistId)
    if (syncedId == null) {
        store.putIdentity(PlaylistSyncIdentity(playlistId, account, true, localId))
    } else if (syncedId != localId) {
        // Keep the already-synced display ID and all of its account-scoped state.
        playlistDao().clearPlaylistSongs(localId)
        playlistDao().deletePlaylist(localId)
    }
}

private suspend fun SyncPlayerDatabase.hasUnsentPlaylistEdits(localId: Long): Boolean {
    val change = syncChangeDao().get(SyncChange.PLAYLIST, localId.toString())
    // Legacy sync could acknowledge a superseded revision while retaining its edits for join.
    return (change != null && change.changed > change.sent) ||
        playlistEditDao().forPlaylist(localId).isNotEmpty()
}
