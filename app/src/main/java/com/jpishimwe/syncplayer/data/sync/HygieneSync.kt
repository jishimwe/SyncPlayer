package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.util.logD
import javax.inject.Inject

/**
 * The library-hygiene steps of a sync (#93), which [SyncOrchestrator] calls at fixed points of
 * its own push and pull: the artist-alias collection in both directions, and the song documents'
 * per-group writes and reads -- since #150 a song document is three groups on three clocks, the
 * hidden flag and tag override riding beside the play/rating metadata. Kept out of the
 * orchestrator so its playlist and history flow reads as before #93.
 *
 * Every rule here is on its own clock (#150): the hidden group on `songs.hiddenModifiedAt`, the
 * override bundle on `song_override.lastModified`, an alias on its row's `lastModified`.
 */
class HygieneSync
    @Inject
    constructor(
        private val syncRepository: SyncRepository,
        private val songSyncDao: SongSyncDao,
        private val artistAliasDao: ArtistAliasDao,
        private val songOverrideDao: SongOverrideDao,
    ) {
        /** Whether an alias or an override changed since [lastSync] -- EXISTS queries (#153). */
        suspend fun hasPendingChanges(lastSync: Long): Boolean =
            artistAliasDao.hasModifiedSince(lastSync) || songOverrideDao.hasModifiedSince(lastSync)

        /**
         * Pushes each song's groups dirty since [lastSync] and nothing else (#150, N2) -- see
         * [songSyncPayload] -- leaving out those [cloud], the pulled documents, already holds
         * (#233). Dirty overrides, tombstones included, are read once (#153).
         */
        suspend fun pushSongDocuments(
            userId: String,
            songs: List<Song>,
            fingerprints: Map<Long, String>,
            lastSync: Long,
            cloud: Map<String, FirestoreSongMetadata>,
        ) {
            val dirtyOverrides =
                songOverrideDao
                    .getModifiedSince(
                        lastSync,
                    ).associateBy { it.songId }
            // Files with the same tags share a document, so they are pushed as one song. A pull
            // merges the document into the last of them only: pushing them one by one could send
            // another's lower play count, or let the last one hide another's new rating (#233).
            val changed =
                songs
                    .groupBy { fingerprints.getValue(it.id) }
                    .mapValues { (fingerprint, rows) ->
                        val override =
                            rows
                                .mapNotNull { dirtyOverrides[it.id] }
                                .maxByOrNull { it.lastModified }
                        songSyncPayload(rows.mergedForPush(), override, lastSync)
                            .withoutGroupsIn(cloud[fingerprint])
                    }.filterValues { it.isNotEmpty() }
            if (changed.isNotEmpty()) syncRepository.pushSongMetadataBatch(userId, changed)
            logD("push(): ${changed.size} songs pushed")
        }

        /** Pushes each alias changed since [lastSync], except those [cloud] already holds (#233). */
        suspend fun pushAliases(
            userId: String,
            lastSync: Long,
            cloud: Collection<FirestoreArtistAlias>,
        ) {
            val held = cloud.toSet()
            val aliasesToSync =
                artistAliasDao.getModifiedSince(lastSync).filter { it.toFirestore() !in held }
            logD("push(): ${aliasesToSync.size} artist aliases to push")
            for (alias in aliasesToSync) {
                syncRepository.pushAlias(userId, alias)
            }
        }

        /**
         * Applies every pulled alias, last-write-wins per variant, then normalises the whole graph (#151):
         * two merges valid alone can form a chain or cycle once both devices' rows meet, and
         * normalising the same way everywhere converges instead of diverging. Rewritten rows carry
         * a newer clock and go out with the next push.
         */
        suspend fun applyAliases(remoteAliases: Map<String, FirestoreArtistAlias>) {
            for ((_, remote) in remoteAliases) {
                val local = artistAliasDao.getByVariant(remote.variant)
                if (ConflictResolver.remoteWins(local?.lastModified ?: 0L, remote.lastModified)) {
                    artistAliasDao.upsert(
                        ArtistAliasEntity(
                            variant = remote.variant,
                            canonical = remote.canonical,
                            lastModified = remote.lastModified,
                            deletedAt = remote.deletedAt,
                        ),
                    )
                }
            }
            val normalized = artistAliasDao.normalize()
            logD("pull(): alias graph normalised, ${normalized.size} rows rewritten")
        }

        /**
         * Every override row, tombstones included, keyed by song -- read once before the pull
         * loop instead of once per song on the ~1,300-song hot path (#153, S4). Tombstones are
         * needed so a newer local clear is not undone by an older remote value.
         */
        suspend fun localOverrides(): Map<Long, SongOverrideEntity> =
            songOverrideDao.getAllRows().associateBy { it.songId }

        /** Applies one pulled song document's two hygiene groups, each on its own clock (#150). */
        suspend fun applyPulled(
            local: Song,
            remote: FirestoreSongMetadata,
            localOverride: SongOverrideEntity?,
        ) {
            ConflictResolver.resolveHidden(local, remote)?.let {
                songSyncDao.applyHidden(local.id, it.hiddenAt, it.modifiedAt)
            }
            ConflictResolver.resolveOverride(localOverride, remote)?.let {
                applyOverrideDelta(local.id, localOverride, it)
            }
        }

        private suspend fun applyOverrideDelta(
            songId: Long,
            localOverride: SongOverrideEntity?,
            delta: OverrideDelta,
        ) {
            // Written at the remote clock, so this device neither re-pushes it nor loses to it again.
            if (!delta.isClear) {
                songOverrideDao.upsert(
                    SongOverrideEntity(
                        songId = songId,
                        title = delta.title,
                        artist = delta.artist,
                        albumArtist = delta.albumArtist,
                        album = delta.album,
                        lastModified = delta.modifiedAt,
                    ),
                )
            } else if (localOverride != null) {
                songOverrideDao.tombstone(songId, delta.modifiedAt)
            }
        }
    }
