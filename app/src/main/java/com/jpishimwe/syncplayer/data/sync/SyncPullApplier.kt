package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.model.Song
import javax.inject.Inject

/** Everything one sync read from Firestore, fetched before any of it is applied (SY-3). */
data class RemoteSnapshot(
    val songs: Map<String, FirestoreSongMetadata>,
    val aliases: Map<String, FirestoreArtistAlias>,
    val playlists: Map<String, FirestorePlaylist>,
    val history: List<FirestoreHistoryEvent>,
)

/**
 * The local-write half of a pull. It makes no network call, so [SyncOrchestrator] can run it
 * inside one transaction and a failure part-way leaves the database as it was.
 */
class SyncPullApplier
    @Inject
    constructor(
        private val songSyncDao: SongSyncDao,
        private val playlistDao: PlaylistDao,
        private val listeningHistoryDao: ListeningHistoryDao,
        private val hygieneSync: HygieneSync,
        private val rollbackMembers: PlaylistRollbackMembers? = null,
    ) {
        suspend fun apply(
            snapshot: RemoteSnapshot,
            onPlaylistReplaced: suspend (Long) -> Unit = {},
            onAliasesNormalized: suspend (List<String>) -> Unit = {},
            account: String? = null,
        ) {
            // Raw rows, the same identity push uses -- a remote doc is matched on raw tags.
            val (present, missing) =
                songSyncDao.getAllRowsForSync().partition {
                    it.deletedAt == 0L
                }
            val fingerprintToSong = present.associateBy { it.fingerprint() }
            val fingerprintToMissingSong = missing.associateBy { it.fingerprint() }

            // Song metadata and conflict resolution
            val localOverrides = hygieneSync.localOverrides()
            for ((fingerprint, remote) in snapshot.songs) {
                val local =
                    fingerprintToSong[fingerprint] ?: fingerprintToMissingSong[fingerprint]
                        ?: continue
                ConflictResolver.resolveSongMetadata(local, remote)?.let { delta ->
                    songSyncDao.applySyncDelta(
                        local.id,
                        delta.playCount,
                        delta.rating,
                        delta.lastPlayed,
                        delta.lastModified,
                    )
                }
                hygieneSync.applyPulled(local, remote, localOverrides[local.id])
            }
            onAliasesNormalized(hygieneSync.applyAliases(snapshot.aliases))

            // Playlists
            val remoteIdToLocal =
                buildMap {
                    for (playlist in playlistDao.getAllPlaylistsList()) {
                        if (playlist.accountHidden) continue
                        val cloudId =
                            if (account != null && rollbackMembers != null) {
                                rollbackMembers.cloudId(playlist, account)
                            } else {
                                playlist.remoteId
                            }
                        if (cloudId != null) put(cloudId, playlist)
                    }
                }

            for ((remoteId, remote) in snapshot.playlists) {
                val local = remoteIdToLocal[remoteId]
                if (local == null && !remote.isDeleted) {
                    // New playlist from remote — create locally
                    val newId =
                        playlistDao.insertPlaylist(
                            PlaylistEntity(
                                name = remote.name,
                                createdAt = remote.createdAt,
                                remoteId =
                                    rollbackMembers?.availableDisplayId(
                                        remoteId,
                                    ) ?: remoteId,
                                lastModified = remote.lastModified,
                            ),
                        )

                    if (account != null) rollbackMembers?.rememberDisplay(account, remoteId, newId)
                    val crossRefs =
                        remote.songs.mapNotNull { s ->
                            fingerprintToSong[s.fingerprint]?.let {
                                PlaylistSongCrossRef(
                                    playlistId = newId,
                                    songId = it.id,
                                    position = s.position,
                                )
                            }
                        }

                    playlistDao.replacePlaylistSongs(crossRefs)
                } else if (local != null &&
                    ConflictResolver.remotePlaylistWins(local.lastModified, remote.lastModified)
                ) {
                    // Remote wins — overwrite local name and song list
                    val normalizedDeletedAt = remote.deletedAt ?: 0L
                    playlistDao.updatePlaylist(
                        local.copy(
                            name = remote.name,
                            lastModified = remote.lastModified,
                            deletedAt = normalizedDeletedAt,
                        ),
                    )
                    onPlaylistReplaced(local.id)

                    if (!remote.isDeleted) {
                        val crossRefs =
                            remote.songs.mapNotNull { s ->
                                fingerprintToSong[s.fingerprint]?.let {
                                    PlaylistSongCrossRef(
                                        playlistId = local.id,
                                        songId = it.id,
                                        position = s.position,
                                    )
                                }
                            }
                        playlistDao.clearPlaylistSongs(local.id)
                        playlistDao.replacePlaylistSongs(crossRefs)
                    }
                }
                // else: local wins — no change needed
            }

            // Listening history
            // A play is identified by (song, playedAt). Skip any event already stored, whether a
            // device's own push read back, a repeat pull, or an old duplicate document (SY-2).
            listeningHistoryDao.deleteDuplicateHistory()
            val seen =
                listeningHistoryDao
                    .getHistorySince(0L)
                    .mapTo(HashSet()) { it.songId to it.playedAt }
            for (event in snapshot.history) {
                val song = fingerprintToSong[event.fingerprint] ?: continue
                if (!seen.add(song.id to event.playedAt)) continue
                listeningHistoryDao.insertListeningHistory(
                    ListeningHistoryEntity(
                        songId = song.id,
                        playedAt = event.playedAt,
                        syncSent = true,
                        fingerprint = event.fingerprint,
                    ),
                )
            }
        }

        /** Sync identity: over this row's own tags, which must be the raw ones (#148). */
        private fun Song.fingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)
    }
