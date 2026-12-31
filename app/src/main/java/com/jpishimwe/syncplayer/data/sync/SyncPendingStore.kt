package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEditDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncChangeDao
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.logD
import java.util.UUID
import javax.inject.Inject

class SyncPendingStore
    @Inject
    constructor(
        private val changes: SyncChangeDao,
        private val playlistDao: PlaylistDao,
        private val notes: PlaylistEditDao,
        private val edits: PlaylistEditRecorder,
        private val songs: SongSyncDao,
        private val overrides: SongOverrideDao,
        private val aliases: ArtistAliasDao,
        private val history: ListeningHistoryDao,
        private val transactions: TransactionRunner,
        private val repository: SyncRepository,
        private val rollbackMembers: PlaylistRollbackMembers? = null,
        private val rollbackAliases: AliasRollbackFacts? = null,
    ) {
        suspend fun hasPending(lastSync: Long): Boolean =
            changes.hasPending() ||
                history.hasUnsentHistory() ||
                (
                    changes.get(SyncChange.LEGACY_BOOTSTRAP, BOOTSTRAP_KEY) == null &&
                        (
                            songs.hasPendingSongChanges(lastSync) ||
                                playlistDao.hasPendingPlaylistChanges(lastSync) ||
                                aliases.hasModifiedSince(lastSync) ||
                                overrides.hasModifiedSince(lastSync)
                        )
                )

        /** Runs with the pull transaction, before legacy rows can be overwritten by the pull. */
        suspend fun bootstrap(
            lastSync: Long,
            remote: RemoteSnapshot,
            account: String? = null,
        ) {
            if (changes.get(SyncChange.LEGACY_BOOTSTRAP, BOOTSTRAP_KEY) != null) return
            for (song in songs.getAllRowsForSync()) {
                val key = song.id.toString()
                val copy = remote.songs[song.fingerprint()]
                if (song.hasMetadataToPush(lastSync) && hasLegacyMetadataEdit(song, copy)) {
                    changes.seed(SyncChange.SONG_METADATA, key)
                    if (copy != null &&
                        song.lastModified > copy.lastModified &&
                        song.rating != copy.rating
                    ) {
                        changes.seed(SyncChange.SONG_RATING, key)
                    }
                }
                if (song.hiddenModifiedAt > maxOf(lastSync, copy?.hiddenModifiedAt ?: 0L)) {
                    changes.seed(SyncChange.SONG_HIDDEN, key)
                }
            }
            for (override in overrides.getModifiedSince(lastSync)) {
                changes.seed(SyncChange.SONG_OVERRIDE, override.songId.toString())
            }
            val eligibleAliases =
                if (account == null) {
                    aliases.getModifiedSince(lastSync)
                } else {
                    rollbackAliases?.authored(account)?.filter { it.lastModified > lastSync }
                        ?: aliases.getModifiedSince(lastSync)
                }
            for (alias in eligibleAliases) {
                changes.seed(SyncChange.ARTIST_ALIAS, alias.variant)
            }
            for (playlist in playlistDao.getAllPlaylistsList()) {
                if (playlist.accountHidden) continue
                val remoteId =
                    if (account != null && rollbackMembers != null) {
                        rollbackMembers.cloudId(playlist, account) ?: continue
                    } else {
                        playlist.remoteId
                    }
                val copy = remote.playlists[remoteId]
                if (copy == null) {
                    changes.seed(SyncChange.PLAYLIST, playlist.id.toString())
                } else if (playlist.lastModified > copy.lastModified) {
                    recoverPlaylistNotes(playlist, copy)
                }
            }
            changes.seed(SyncChange.LEGACY_BOOTSTRAP, BOOTSTRAP_KEY)
        }

        private fun hasLegacyMetadataEdit(
            song: Song,
            remote: FirestoreSongMetadata?,
        ): Boolean =
            remote == null ||
                song.playCount > remote.playCount ||
                song.lastPlayed > remote.lastPlayed ||
                (song.lastModified > remote.lastModified && song.rating != remote.rating)

        private suspend fun recoverPlaylistNotes(
            playlist: PlaylistEntity,
            remote: FirestorePlaylist,
        ) {
            val id = playlist.id
            val local = songs.getPlaylistNoteRows(id).map { it.fingerprint() }
            val remoteMembers = remote.songs.mapTo(mutableSetOf()) { it.fingerprint }
            val operations =
                buildList {
                    for (fingerprint in local.distinct()) {
                        if (fingerprint !in remoteMembers) add(PlaylistEdit("add", fingerprint))
                    }
                    add(PlaylistEdit("rename", playlist.name))
                    add(PlaylistEdit("order", local.joinToString(",")))
                    if (playlist.deletedAt != 0L) add(PlaylistEdit("delete"))
                }
            edits.record(id, operations, retainForJoin = true)
        }

        suspend fun recordNormalizedAliases(variants: List<String>) {
            variants.forEach { changes.record(SyncChange.ARTIST_ALIAS, it) }
        }

        suspend fun supersedePlaylist(playlistId: Long) {
            val key = playlistId.toString()
            val captured = changes.get(SyncChange.PLAYLIST, key) ?: return
            changes.acknowledge(SyncChange.PLAYLIST, key, captured.changed)
            notes.retainForJoin(playlistId, captured.changed)
        }

        suspend fun push(
            userId: String,
            remotePlaylists: Map<String, FirestorePlaylist>,
            lastSync: Long,
            remoteAliases: Map<String, FirestoreArtistAlias> = emptyMap(),
        ) {
            val snapshot =
                transactions.run {
                    val rows = songs.getAllRowsForSync()
                    val fingerprints = rows.associate { it.id to it.fingerprint() }
                    val pending = changes.pending().groupBy { it.kind }
                    val songChanges =
                        SONG_KINDS
                            .flatMap {
                                pending[it].orEmpty()
                            }.groupBy { it.itemKey }
                    val dirtySongs =
                        rows
                            .filter {
                                it.id.toString() in songChanges
                            }.map { fingerprints.getValue(it.id) }
                            .toSet()
                    val localOverrides = overrides.getAllRows().associateBy { it.songId }
                    val songWrites =
                        rows
                            .groupBy {
                                fingerprints.getValue(
                                    it.id,
                                )
                            }.filterKeys { it in dirtySongs }
                            .mapValues { (_, twins) ->
                                mergeSongUpload(twins, songChanges, localOverrides)
                            }.filterValues { it.fields.isNotEmpty() }
                    val aliasRevisions =
                        pending[SyncChange.ARTIST_ALIAS].orEmpty().associateBy {
                            it.itemKey
                        }
                    val eligibleAliases =
                        rollbackAliases?.authored(userId, remoteAliases) ?: aliases.getAllRows()
                    val aliasWrites =
                        eligibleAliases.mapNotNull { alias ->
                            aliasRevisions[alias.variant]?.let { alias to it }
                        }
                    val playlistRevisions =
                        pending[SyncChange.PLAYLIST].orEmpty().associateBy {
                            it.itemKey
                        }
                    val playlistWrites =
                        playlistDao.getAllPlaylistsList().mapNotNull { playlist ->
                            val revision =
                                playlistRevisions[playlist.id.toString()] ?: return@mapNotNull null
                            preparePlaylist(playlist, revision, remotePlaylists)
                        }
                    val plays = history.pendingForSync().filter { it.songId in fingerprints }
                    PushSnapshot(fingerprints, songWrites, aliasWrites, playlistWrites, plays)
                }

            logD("push(): ${snapshot.fingerprints.size} songs total, lastSync=$lastSync")
            if (snapshot.songs.isNotEmpty()) {
                repository.pushSongMetadataBatch(
                    userId,
                    snapshot.songs.mapValues { it.value.fields },
                )
                transactions.run {
                    snapshot.songs.values
                        .flatMap { it.revisions }
                        .forEach { acknowledge(it) }
                }
            }
            logD("push(): ${snapshot.songs.size} songs pushed")
            logD("push(): ${snapshot.aliases.size} artist aliases to push")
            for ((alias, revision) in snapshot.aliases) {
                repository.pushAlias(userId, alias)
                acknowledge(revision)
            }
            logD("push(): ${snapshot.playlists.size} playlists to push")
            for (upload in snapshot.playlists) {
                val complete = upload.complete
                if (complete != null) {
                    repository.pushPlaylistSnapshot(
                        userId,
                        checkNotNull(upload.playlist.remoteId),
                        complete,
                    )
                } else {
                    repository.pushPlaylist(userId, upload.playlist, upload.songs)
                }
                transactions.run {
                    acknowledge(upload.revision)
                    notes.acknowledge(upload.playlist.id, upload.revision.changed)
                }
            }
            logD("push(): ${snapshot.history.size} history events to push")
            for (batch in snapshot.history.chunked(HISTORY_BATCH_SIZE)) {
                repository.pushHistoryEvents(userId, batch, snapshot.fingerprints)
                history.acknowledgeSync(batch.map { it.id })
            }
        }

        private suspend fun preparePlaylist(
            playlist: PlaylistEntity,
            revision: SyncChange,
            remote: Map<String, FirestorePlaylist>,
        ): PlaylistUpload? {
            if (playlist.accountHidden ||
                rollbackMembers?.isLocalOnly(playlist.id) == true
            ) {
                return null
            }
            val rollback = rollbackMembers?.copy(playlist.id)
            val cloudCopy = remote[rollback?.first ?: playlist.remoteId]
            if (cloudCopy != null && playlist.lastModified < cloudCopy.lastModified) return null
            val members = songs.getPlaylistSongRows(playlist.id)
            val complete =
                rollback?.let {
                    playlist
                        .toFirestorePlaylist(
                            emptyList(),
                        ).copy(songs = it.second)
                }
            if (cloudCopy != null && playlist.lastModified == cloudCopy.lastModified) {
                if ((complete ?: playlist.toFirestorePlaylist(members)) ==
                    cloudCopy.copy(deletedAt = cloudCopy.deletedAt ?: 0L)
                ) {
                    acknowledge(revision)
                    notes.acknowledge(playlist.id, revision.changed)
                }
                return null
            }
            val remoteId =
                rollback?.first ?: playlist.remoteId ?: UUID.randomUUID().toString().also {
                    // Store legacy ids before upload so a retry always writes the same document.
                    playlistDao.setRemoteId(playlist.id, it)
                }
            return PlaylistUpload(
                playlist.copy(remoteId = remoteId),
                members,
                revision,
                complete,
            )
        }

        private suspend fun acknowledge(change: SyncChange) =
            changes.acknowledge(change.kind, change.itemKey, change.changed)

        private fun Song.fingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)

        private companion object {
            const val BOOTSTRAP_KEY = "local"
            const val HISTORY_BATCH_SIZE = 500
            val SONG_KINDS =
                listOf(
                    SyncChange.SONG_METADATA,
                    SyncChange.SONG_RATING,
                    SyncChange.SONG_HIDDEN,
                    SyncChange.SONG_OVERRIDE,
                )
        }
    }
