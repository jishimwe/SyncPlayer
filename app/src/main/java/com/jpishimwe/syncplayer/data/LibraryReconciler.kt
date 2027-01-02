package com.jpishimwe.syncplayer.data

import androidx.room.withTransaction
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongFingerprintRow
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.sync.PlaylistStateProjection
import com.jpishimwe.syncplayer.data.sync.SongFingerprint
import com.jpishimwe.syncplayer.data.sync.SongStateProjection
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.audioMetadataEquals
import com.jpishimwe.syncplayer.model.relinkKey
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logW
import javax.inject.Inject

/** The counts one reconcile pass produced. Returned so tests assert on data, not on log output. */
data class ReconcileSummary(
    val scanned: Int = 0,
    val stored: Int = 0,
    val inserted: Int = 0,
    val updated: Int = 0,
    val unchanged: Int = 0,
    val relinked: Int = 0,
    val missing: Int = 0,
    val softDeleted: Int = 0,
    val skippedByGuard: Boolean = false,
    val tookMs: Long = 0,
) {
    override fun toString(): String =
        "reconcile: scanned=$scanned stored=$stored inserted=$inserted updated=$updated " +
            "unchanged=$unchanged relinked=$relinked missing=$missing " +
            "softDeleted=$softDeleted skippedByGuard=$skippedByGuard tookMs=$tookMs"
}

/**
 * Diffs a MediaStore scan against the stored library and writes only the difference (#91, #92).
 *
 * Takes a `List<Song>` and a `now`, never a scanner or a `ContentResolver`: the algorithm is then
 * directly testable against a real Room database with no MediaStore anywhere in the picture, and
 * the 24-hour grace period is testable without a clock abstraction.
 *
 * The scan itself stays outside this class *and* outside the transaction. `withTransaction`
 * confines its block to Room's transaction dispatcher and deadlocks if the block suspends on
 * unrelated work needing the same thread, so nothing inside does I/O other than DAO calls (R5).
 */
class LibraryReconciler
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val songDao: SongDao,
        private val listeningHistoryDao: ListeningHistoryDao,
        private val playlistDao: PlaylistDao,
        private val songOverrideDao: SongOverrideDao,
    ) {
        suspend fun reconcile(
            scanned: List<Song>,
            now: Long = System.currentTimeMillis(),
        ): ReconcileSummary {
            val startNs = System.nanoTime()
            val stored = songDao.getAllSongRowsIncludingDeleted()
            val storedById = stored.associateBy { it.id }
            val liveCount = stored.count { it.deletedAt == 0L }

            // The cheap protection (decision 3a). A revoked permission, an unmounted SD card and a
            // MediaStore re-index in progress all present as a short scan, and none of them is
            // evidence the user deleted anything. Note the asymmetry: this suppresses deletions
            // only. A short scan can never be evidence against a file it did report, so inserts
            // and updates still run -- the blocked case is "stale rows persist", the status quo.
            val guardTripped = scanned.isEmpty() || scanned.size < liveCount * MIN_SCAN_RATIO

            val toInsert = mutableListOf<Song>()
            val toUpdate = mutableListOf<Song>()
            val toClearMiss = mutableListOf<Long>()
            var unchanged = 0

            for (song in scanned) {
                val existing = storedById[song.id]
                when {
                    existing == null -> toInsert += song
                    !existing.audioMetadataEquals(song) -> toUpdate += song
                    else -> unchanged++ // #92: on a settled library this branch takes every row.
                }
                // Seen again means alive again, whether or not anything else about it changed.
                // This is the only write an otherwise-unchanged row can attract.
                val wasMissing =
                    existing != null &&
                        (existing.firstMissedAt != 0L || existing.deletedAt != 0L)
                if (wasMissing) {
                    toClearMiss += song.id
                }
            }

            val scannedIds = scanned.mapTo(HashSet()) { it.id }
            val disappeared =
                if (guardTripped) {
                    emptyList()
                } else {
                    stored.filter { it.deletedAt == 0L && it.id !in scannedIds }
                }

            var relinkedCount = 0
            var firstMissCount = 0
            var expiredCount = 0

            db.withTransaction {
                songDao.insertAllIgnore(toInsert)
                storeScanFingerprints(toInsert, toUpdate, now)
                toUpdate.forEach { songDao.writeProviderColumns(it) }
                toClearMiss.chunked(ID_CHUNK).forEach { songDao.clearMissing(it) }

                val relinkedOldIds = relink(toInsert, disappeared)
                relinkedCount = relinkedOldIds.size
                relinkedOldIds.chunked(ID_CHUNK).forEach { songDao.deleteByIds(it) }

                val unmatched = disappeared.filter { it.id !in relinkedOldIds }
                // Never delete on first miss -- removable storage routinely drops out for a scan
                // or two. The stamp lands on miss #1, so any scan that later clears the elapsed
                // threshold is necessarily miss #2 or later: one column carries both halves of
                // "seen missing twice AND for at least the grace period" (decision 8).
                val firstMiss = unmatched.filter { it.firstMissedAt == 0L }.map { it.id }
                val expiredRows =
                    unmatched.filter {
                        it.firstMissedAt != 0L && now - it.firstMissedAt >= MISS_GRACE_MS
                    }
                val expired = expiredRows.map { it.id }
                firstMissCount = firstMiss.size
                expiredCount = expired.size
                firstMiss.chunked(ID_CHUNK).forEach { songDao.markMissing(it, now) }
                expired.chunked(ID_CHUNK).forEach { songDao.softDeleteSongs(it, now) }
                if (toInsert.isNotEmpty() ||
                    toUpdate.isNotEmpty() ||
                    toClearMiss.isNotEmpty() ||
                    expired.isNotEmpty()
                ) {
                    db.historySyncDao().projectActiveHistory()
                    val state = db.songStateDao()
                    if (state.hasProjectionFacts()) {
                        SongStateProjection(db).apply(state.displayedAccount())
                    }
                    PlaylistStateProjection(db).refresh(state.displayedAccount())
                }
            }

            return ReconcileSummary(
                scanned = scanned.size,
                stored = stored.size,
                inserted = toInsert.size,
                updated = toUpdate.size,
                unchanged = unchanged,
                relinked = relinkedCount,
                missing = firstMissCount,
                softDeleted = expiredCount,
                skippedByGuard = guardTripped,
                tookMs = (System.nanoTime() - startNs) / 1_000_000,
            ).also { summary ->
                if (guardTripped) {
                    logW(LogTag.LIBRARY, "$summary — guard tripped, missing branch skipped")
                } else {
                    logD(summary.toString())
                }
            }
        }

        private suspend fun storeScanFingerprints(
            inserted: List<Song>,
            updated: List<Song>,
            now: Long,
        ) {
            if (inserted.isEmpty() && updated.isEmpty()) return
            val fingerprints = db.songFingerprintDao()
            val rows =
                inserted
                    .distinctBy {
                        it.id
                    }.map { SongFingerprintRow(it.id, it.rawFingerprint()) }
                    .toMutableList()
            // Read the old identities and their clocks before changing any fingerprint in this scan.
            for (song in updated) {
                val old = songDao.getRawSongRow(song.id) ?: continue
                val previous = fingerprints.get(old.id) ?: old.rawFingerprint()
                val current = song.rawFingerprint()
                if (previous != current) {
                    val through =
                        maxOf(
                            now,
                            old.lastModified,
                            old.lastPlayed,
                            fingerprints.latestSongFact(previous) ?: 0L,
                            fingerprints.latestPlay(previous) ?: 0L,
                        )
                    fingerprints.recordLink(current, previous, through)
                }
                rows += SongFingerprintRow(song.id, current)
            }
            fingerprints.put(rows)
        }

        private fun Song.rawFingerprint(): String =
            SongFingerprint.compute(title, artist, album, duration)

        /**
         * Moves user data and child rows from each re-IDed song's old row to its new one, and
         * returns the old ids for hard deletion.
         *
         * Strict 1:1 (decision 5): a key must match exactly one disappeared row and exactly one
         * newly-inserted row. Any N:M on either side produces no re-link at all and those rows
         * fall through to the miss-streak path. So the failure mode is a *missed* re-link -- lost
         * play counts on a moved file -- never a wrong one, which is the correct way to fail (R1).
         */
        private suspend fun relink(
            inserted: List<Song>,
            disappeared: List<Song>,
        ): Set<Long> {
            if (inserted.isEmpty() || disappeared.isEmpty()) return emptySet()
            val newByKey = inserted.groupBy { it.relinkKey() }
            val goneByKey = disappeared.groupBy { it.relinkKey() }
            val relinkedOldIds = mutableSetOf<Long>()

            for ((key, gone) in goneByKey) {
                val candidates = newByKey[key] ?: continue
                if (gone.size != 1 || candidates.size != 1) continue
                val old = songDao.getRawSongRow(gone.single().id) ?: continue
                val new = candidates.single()

                // Preserve the clock and pending revisions together across the row id change.
                songDao.applySyncDelta(
                    new.id,
                    old.playCount,
                    old.rating,
                    old.lastPlayed,
                    old.lastModified,
                )
                db.syncChangeDao().repointSong(old.id.toString(), new.id.toString())
                // User-owned hygiene state (#93) travels with the song too. The hidden group
                // keeps its own clock rather than `now`: the fingerprint is unchanged, so the
                // remote document already holds this state, and an unsynced hide stays above
                // lastSyncTime either way.
                if (old.hiddenAt != 0L || old.hiddenModifiedAt != 0L) {
                    songDao.setHiddenAt(new.id, old.hiddenAt, old.hiddenModifiedAt)
                }
                // Before deleteByIds below, whose CASCADE would otherwise drop the override.
                songOverrideDao.repointSongId(old.id, new.id)
                db.songStateDao().moveFileExceptions(old.id, new.id)
                listeningHistoryDao.repointSongId(old.id, new.id)
                playlistDao.repointSongId(old.id, new.id)
                db.playlistStateDao().repointSong(old.id, new.id)
                relinkedOldIds += old.id
            }
            return relinkedOldIds
        }

        /** Writes the 13 provider-owned columns of [song] onto the stored row with its id. */
        private suspend fun SongDao.writeProviderColumns(song: Song) =
            updateAudioMetadata(
                id = song.id,
                title = song.title,
                artist = song.artist,
                albumArtist = song.albumArtist,
                album = song.album,
                albumId = song.albumId,
                duration = song.duration,
                trackNumber = song.trackNumber,
                disc = song.disc,
                year = song.year,
                dateAdded = song.dateAdded,
                contentUri = song.contentUri,
                albumArtUri = song.albumArtUri,
                displayName = song.displayName,
            )

        companion object {
            /**
             * A scan reporting fewer than this fraction of the live library suppresses the
             * missing/re-link/soft-delete branch entirely. Half is deliberately lax: it only ever
             * blocks deletions, and every trip logs at warn so a repeated trip is visible (R2).
             */
            const val MIN_SCAN_RATIO = 0.5

            /**
             * How long a file must stay missing before its row is tombstoned. 24 hours means
             * "missing across at least two launches spanning a day" at the app's real scan
             * cadence, and stays correct if #94 later adds a background scan.
             */
            const val MISS_GRACE_MS = 24L * 60 * 60 * 1000

            /**
             * Bound-variable chunk size for every `IN (:ids)` binding. SQLite caps parameters at
             * 32,766 on modern builds but 999 on older ones, and the guard-off path can hand
             * these a list of hundreds (R7).
             */
            const val ID_CHUNK = 500
        }
    }
