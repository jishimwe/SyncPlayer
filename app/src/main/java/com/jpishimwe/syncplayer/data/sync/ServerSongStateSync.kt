package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongFingerprintDao
import com.jpishimwe.syncplayer.data.local.SongStateAck
import com.jpishimwe.syncplayer.data.local.SongStateDao
import com.jpishimwe.syncplayer.data.local.SongStateProgress
import com.jpishimwe.syncplayer.data.local.SongStateRow
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import javax.inject.Inject

class ServerSongStateSync
    @Inject
    constructor(
        private val cloud: FirestoreSongStateCloud,
        private val legacy: SyncRepository,
        private val state: SongStateDao,
        private val fingerprints: SongFingerprintDao,
        private val projection: SongStateProjection,
        private val transactions: TransactionRunner,
        private val auth: AuthRepository,
    ) {
        suspend fun reset(account: String) {
            state.saveProgress(SongStateProgress(account))
        }

        suspend fun hasPending(
            account: String,
            deviceId: String,
        ): Boolean {
            val progress = state.progress(account)
            return progress?.joined != true ||
                !progress.legacyJoined ||
                progress.upper != null ||
                state.pending(account, deviceId).isNotEmpty() ||
                unsavedLinks().isNotEmpty()
        }

        suspend fun sync(
            account: String,
            deviceId: String,
            startedAt: Long,
        ) {
            val stored = state.progress(account) ?: SongStateProgress(account)
            val upper = stored.upper ?: startedAt
            var window = stored.copy(upper = upper)
            state.saveProgress(window)
            while (window.upper != null) {
                val after = window.pageId?.let { HistoryPageCursor(window.pageTime ?: 0, it) }
                val documents =
                    cloud.page(
                        account,
                        window.lower,
                        upper,
                        after,
                        joining = !window.joined,
                    )
                val more = documents.size == HistoryCloud.PAGE_SIZE
                window =
                    if (more) {
                        val last = documents.last()
                        window.copy(pageTime = last.updatedAt, pageId = last.id)
                    } else {
                        window.copy(
                            lower = maxOf(0, upper - SONG_OVERLAP_MICROS),
                            upper = null,
                            pageTime = null,
                            pageId = null,
                            joined = true,
                        )
                    }
                transactions.run {
                    requireAccount(account)
                    for (doc in documents) doc.state?.let { saveState(it) }
                    state.saveProgress(window)
                    projection.apply(account)
                }
            }
            if (!window.legacyJoined) {
                val legacyRows = legacy.pullAllSongMetadata(account)
                transactions.run {
                    requireAccount(account)
                    for ((fingerprint, song) in legacyRows) {
                        if (fingerprint.matches(
                                SONG_FINGERPRINT,
                            )
                        ) {
                            state.put(song.toState(account, fingerprint))
                        }
                    }
                    state.saveProgress(window.copy(legacyJoined = true))
                    projection.apply(account)
                }
            }
            transactions.run {
                requireAccount(account)
                for (row in unsavedLinks()) state.put(row)
            }
            for (row in state.pending(account, deviceId)) {
                requireAccount(account)
                val ack = state.acknowledgement(account, deviceId, row.fingerprint)
                val candidate = row.copy(account = account, deviceId = deviceId)
                val saved = cloud.save(candidate, ack?.localRevision ?: 0) ?: continue
                transactions.run {
                    requireAccount(account)
                    saveState(saved)
                    state.acknowledge(
                        SongStateAck(
                            account,
                            deviceId,
                            row.fingerprint,
                            row.revision,
                            saved.revision,
                        ),
                    )
                    projection.apply(account)
                }
            }
        }

        private suspend fun unsavedLinks(): List<SongStateRow> =
            fingerprints.links().groupBy { it.fingerprint }.mapNotNull { (fingerprint, edges) ->
                val row = state.local(fingerprint) ?: SongStateRow("", "", fingerprint)
                val encoded =
                    encodeSongLinks(edges.map { it.previousFingerprint to it.linkedThrough })
                row.takeIf { encoded != it.previousTags }?.copy(
                    previousTags = encoded,
                    revision =
                        row.revision + 1,
                )
            }

        private suspend fun saveState(row: SongStateRow) {
            state.put(row)
            for ((previous, through) in decodeSongLinks(row.previousTags)) {
                state.addLink(row.account, row.fingerprint, previous, through)
            }
        }

        private fun requireAccount(account: String) {
            check(auth.currentUserId == account) { "Sync account changed" }
        }
    }

private const val SONG_OVERLAP_MICROS = 10 * 60 * 1_000_000L

private fun FirestoreSongMetadata.toState(
    account: String,
    fingerprint: String,
): SongStateRow =
    SongStateRow(
        account = account,
        deviceId = LEGACY_WRITER,
        fingerprint = fingerprint,
        startingCount = playCount.coerceAtLeast(0),
        startingLastPlayed = lastPlayed.coerceAtLeast(0),
        rating = rating.coerceIn(0, 5),
        ratingTime = if (rating > 0) (lastModified / 1000).coerceAtLeast(1) else 0,
        hidden = hiddenAt > 0,
        hiddenTime = (hiddenModifiedAt / 1000).coerceAtLeast(0),
        title = overrideTitle,
        artist = overrideArtist,
        albumArtist = overrideAlbumArtist,
        album = overrideAlbum,
        tagsTime = (overrideModifiedAt / 1000).coerceAtLeast(0),
    )
