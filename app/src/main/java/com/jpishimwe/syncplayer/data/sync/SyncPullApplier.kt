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
    ) {
        suspend fun apply(snapshot: RemoteSnapshot) {
            // Raw rows, the same identity push uses -- a remote doc is matched on raw tags.
            val fingerprints = songSyncDao.getLiveRows().associateWith { it.fingerprint() }
            val fingerprintToSong = fingerprints.entries.associate { (song, key) -> key to song }

            // Song metadata and conflict resolution
            val localOverrides = hygieneSync.localOverrides()
            for ((fingerprint, remote) in snapshot.songs) {
                val local = fingerprintToSong[fingerprint] ?: continue // not on this device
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
            hygieneSync.applyAliases(snapshot.aliases)

            // Playlists
            val localPlaylists = playlistDao.getAllPlaylistsList()
            val remoteIdToLocal = localPlaylists.associateBy { it.remoteId }

            for ((remoteId, remote) in snapshot.playlists) {
                val local = remoteIdToLocal[remoteId]
                if (local == null && !remote.isDeleted) {
                    // New playlist from remote — create locally
                    val newId =
                        playlistDao.insertPlaylist(
                            PlaylistEntity(
                                name = remote.name,
                                createdAt = remote.createdAt,
                                remoteId = remoteId,
                                lastModified = remote.lastModified,
                            ),
                        )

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
            // A play is identified by (fingerprint, playedAt). Skip any event already stored, whether
            // a device's own push read back, a repeat pull, or an old duplicate document (SY-2). By
            // song id, a play of one of two files with the same tags would be stored for the other
            // one as well (#233).
            listeningHistoryDao.deleteDuplicateHistory()
            val idToFingerprint = fingerprints.entries.associate { (song, key) -> song.id to key }
            val seen =
                listeningHistoryDao
                    .getHistorySince(0L)
                    .mapTo(HashSet()) { idToFingerprint[it.songId] to it.playedAt }
            for (event in snapshot.history) {
                val song = fingerprintToSong[event.fingerprint] ?: continue
                if (!seen.add(event.fingerprint to event.playedAt)) continue
                listeningHistoryDao.insertListeningHistory(
                    ListeningHistoryEntity(songId = song.id, playedAt = event.playedAt),
                )
            }
        }

        /** Sync identity: over this row's own tags, which must be the raw ones (#148). */
        private fun Song.fingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)
    }
