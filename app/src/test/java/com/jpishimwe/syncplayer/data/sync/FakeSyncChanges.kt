package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEditDao
import com.jpishimwe.syncplayer.data.local.PlaylistEditNote
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncChangeDao

class FakeSyncChanges : SyncChangeDao {
    private val rows = mutableMapOf<Pair<String, String>, SyncChange>()

    override suspend fun albumSongIds(
        album: String,
        albumArtist: String,
    ): List<Long> = emptyList()

    override suspend fun artistSongIds(artist: String): List<Long> = emptyList()

    override suspend fun record(
        kind: String,
        itemKey: String,
    ) {
        val key = kind to itemKey
        val row = rows[key]
        rows[key] = row?.copy(changed = row.changed + 1) ?: SyncChange(kind, itemKey, 1, 0)
    }

    override suspend fun recordSongs(
        kind: String,
        ids: List<Long>,
    ) = ids.forEach { record(kind, it.toString()) }

    override suspend fun recordAtLeast(
        kind: String,
        key: String,
        revision: Long,
    ) {
        val item = kind to key
        val existing = rows[item]
        rows[item] =
            existing?.copy(changed = maxOf(existing.changed, revision))
                ?: SyncChange(kind, key, revision, 0)
    }

    override suspend fun seed(
        kind: String,
        itemKey: String,
    ) {
        rows.putIfAbsent(kind to itemKey, SyncChange(kind, itemKey, 1, 0))
    }

    override suspend fun get(
        kind: String,
        itemKey: String,
    ): SyncChange? = rows[kind to itemKey]

    override suspend fun pending(): List<SyncChange> =
        rows.values.filter { it.changed > it.sent && it.kind != SyncChange.LEGACY_BOOTSTRAP }

    override suspend fun hasPending(): Boolean = pending().isNotEmpty()

    override suspend fun acknowledge(
        kind: String,
        itemKey: String,
        revision: Long,
    ) {
        val key = kind to itemKey
        val row = rows[key] ?: return
        if (row.changed >= revision) rows[key] = row.copy(sent = maxOf(row.sent, revision))
    }

    override suspend fun repointSong(
        oldKey: String,
        newKey: String,
    ) {
        rows.values.filter { it.kind.startsWith("song_") && it.itemKey == oldKey }.forEach {
            rows.remove(it.kind to oldKey)
            rows[it.kind to newKey] = it.copy(itemKey = newKey)
        }
    }
}

class FakePlaylistEdits : PlaylistEditDao {
    private val rows = mutableListOf<PlaylistEditNote>()

    override suspend fun insert(note: PlaylistEditNote) {
        rows += note
    }

    override suspend fun forPlaylist(playlistId: Long): List<PlaylistEditNote> =
        rows.filter { it.playlistId == playlistId }

    override suspend fun removeRecovered(
        playlistId: Long,
        ids: List<Long>,
    ) {
        rows.removeAll { it.playlistId == playlistId && it.id in ids }
    }

    override suspend fun acknowledge(
        playlistId: Long,
        revision: Long,
    ) {
        rows.removeAll {
            it.playlistId == playlistId &&
                it.revision <= revision &&
                !it.retainedForJoin
        }
    }

    override suspend fun retainForJoin(
        playlistId: Long,
        revision: Long,
    ) {
        for (index in rows.indices) {
            val note = rows[index]
            if (note.playlistId == playlistId && note.revision <= revision) {
                rows[index] = note.copy(retainedForJoin = true)
            }
        }
    }
}
