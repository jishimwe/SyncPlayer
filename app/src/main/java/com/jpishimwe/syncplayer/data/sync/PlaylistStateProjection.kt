package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntryRow
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.SongFingerprintRow
import com.jpishimwe.syncplayer.data.local.SongTagLink
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import java.util.UUID
import javax.inject.Inject

internal const val PLAYLIST_LOCAL_WRITER = "local"
internal const val PLAYLIST_LEGACY_WRITER = "legacy"

class PlaylistStateProjection
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
    ) {
        suspend fun refresh(account: String?) {
            val identities = db.playlistStateDao().identities()
            val active = account.orEmpty()
            for (identity in identities) {
                val id = identity.displayId ?: continue
                db.playlistStateDao().hideDisplay(
                    id,
                    identity.account.isNotEmpty() && identity.account != active,
                )
            }
            for (id in db.playlistStateDao().playlistIds(active)) refreshPlaylist(active, id)
            if (account != null) {
                for (id in db.playlistStateDao().playlistIds("")) {
                    refreshPlaylist("", id)
                }
            }
        }

        internal suspend fun refreshPlaylist(
            account: String,
            playlistId: String,
            rewriteDisplay: Boolean = false,
            addedFiles: Map<String, Long> = emptyMap(),
        ) {
            val store = db.playlistStateDao()
            val rows = store.forPlaylist(account, playlistId)
            if (rows.isEmpty()) return
            val operations = rows.decoded()
            val merged = mergePlaylist(operations)
            val identity = store.identity(account, playlistId)
            val display = identity?.displayId?.let { store.display(it) }
            val name = merged.name ?: display?.name ?: return
            val modifiedAt = merged.changedAt.toDisplayTime()
            val row =
                PlaylistEntity(
                    id = display?.id ?: 0,
                    name = name,
                    remoteId = display?.remoteId ?: displayRemoteId(playlistId),
                    createdAt = display?.createdAt ?: operations.minOf { it.time }.toDisplayTime(),
                    lastModified = modifiedAt,
                    deletedAt = if (merged.deleted) modifiedAt.coerceAtLeast(1) else 0,
                    accountHidden = display?.accountHidden ?: false,
                )
            val localId =
                if (display == null) {
                    db.playlistDao().insertPlaylist(row)
                } else {
                    if (row != display) db.playlistDao().updatePlaylist(row)
                    display.id
                }
            store.putIdentity(
                PlaylistSyncIdentity(
                    playlistId,
                    account,
                    true,
                    localId,
                    localOnly =
                        identity?.localOnly == true,
                ),
            )
            val resolver = resolver(account)
            val resolved = resolver.resolve(merged.entries)
            val previous = store.entries(account, playlistId)
            val preferredFiles =
                if (identity?.localOnly == true) {
                    previous
                        .mapNotNull { entry ->
                            entry.preferredSongId?.let { entry.entryId to it }
                        }.toMap() +
                        addedFiles
                } else {
                    emptyMap()
                }
            val live =
                if (preferredFiles.isEmpty()) {
                    emptySet()
                } else {
                    store.availableFiles().mapTo(
                        mutableSetOf(),
                    ) {
                        it.songId
                    }
                }
            val projected =
                merged.entries.mapIndexed { position, entry ->
                    PlaylistEntryRow(
                        account,
                        playlistId,
                        entry.id,
                        entry.fingerprint,
                        entry.key.toString(),
                        position,
                        preferredFiles[entry.id]?.takeIf { it in live } ?: resolved[entry.id],
                        preferredSongId = preferredFiles[entry.id],
                    )
                }
            if (!rewriteDisplay &&
                previous == projected &&
                display != null
            ) {
                return
            }
            store.clearEntries(account, playlistId)
            store.putEntries(projected)
            db.playlistDao().reorderPlaylistSongs(
                localId,
                projected.mapNotNull { entry ->
                    entry.songId?.let {
                        PlaylistSongCrossRef(
                            playlistId = localId,
                            songId = it,
                            position = entry.position,
                        )
                    }
                },
            )
        }

        private suspend fun displayRemoteId(playlistId: String): String =
            if (db.playlistStateDao().hasDisplayRemoteId(
                    playlistId,
                )
            ) {
                UUID.randomUUID().toString()
            } else {
                playlistId
            }

        internal suspend fun resolver(account: String): PlaylistFileResolver =
            PlaylistFileResolver(
                db.playlistStateDao().availableFiles(),
                db.songFingerprintDao().links() + db.songStateDao().links(account),
            )
    }

internal fun List<PlaylistStateRow>.decoded(): List<PlaylistOperation> =
    flatMap { checkNotNull(PlaylistOperationCodec.decode(it.operations)) }

private fun Long.toDisplayTime(): Long = if (this < 100_000_000_000L) this * 1000 else this

internal class PlaylistFileResolver(
    files: List<SongFingerprintRow>,
    links: List<SongTagLink>,
) {
    private val byFingerprint = files.groupBy { it.fingerprint }
    private val successors = links.groupBy { it.previousFingerprint }

    fun resolve(entries: List<PlaylistEntry>): Map<String, Long> {
        val matched = entries.mapNotNull { entry -> file(entry.fingerprint)?.let { entry to it } }
        val preferred =
            matched.groupBy { it.second.songId }.mapValues { (_, matches) ->
                matches
                    .firstOrNull { (entry, file) -> entry.fingerprint == file.fingerprint }
                    ?.first
                    ?.fingerprint ?: matches.first().first.fingerprint
            }
        return matched
            .filter { (entry, file) -> entry.fingerprint == preferred[file.songId] }
            .associate { (entry, file) -> entry.id to file.songId }
    }

    fun file(fingerprint: String): SongFingerprintRow? {
        val pending = ArrayDeque<String>()
        val visited = mutableSetOf<String>()
        pending.add(fingerprint)
        while (pending.isNotEmpty()) {
            val candidate = pending.removeFirst()
            if (!visited.add(candidate)) continue
            byFingerprint[candidate]?.minByOrNull { it.songId }?.let { return it }
            successors[candidate].orEmpty().sortedBy { it.fingerprint }.forEach {
                pending.add(
                    it.fingerprint,
                )
            }
        }
        return null
    }
}
