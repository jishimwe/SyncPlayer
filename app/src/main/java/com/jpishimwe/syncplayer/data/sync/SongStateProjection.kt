package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongFileException
import com.jpishimwe.syncplayer.data.local.SongStateRow
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import javax.inject.Inject

class SongStateProjection
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
    ) {
        /** A caller already holds a Room transaction. */
        suspend fun apply(account: String?) {
            val songs = db.songStateDao().files().groupBy { it.fingerprint }
            val merge = merger(account)
            val overrides = db.songOverrideDao().getAllRows().associateBy { it.songId }
            val rawSongs = db.songSyncDao().getAllRowsForSync().associateBy { it.id }
            for ((fingerprint, files) in songs) {
                val rating = merge.rating(fingerprint)
                val hidden = merge.hidden(fingerprint)
                val tags = merge.tags(fingerprint)
                for (file in files) {
                    val song = rawSongs[file.songId] ?: continue
                    if (song.rating != (rating?.rating ?: 0)) {
                        db.songDao().setRating(
                            song.id,
                            rating?.rating ?: 0,
                            rating?.ratingTime ?: 0,
                        )
                    }
                    if (!file.localHide) {
                        val at = if (hidden?.hidden == true) hidden.hiddenTime else 0
                        val time = hidden?.hiddenTime ?: 0
                        if (song.hiddenAt != at || song.hiddenModifiedAt != time) {
                            db.songSyncDao().applyHidden(song.id, at, time)
                        }
                    }
                    if (!file.localTags) {
                        val current = overrides[song.id]
                        val override = tags?.toOverride(song)
                        if (override != null &&
                            override != current
                        ) {
                            db.songOverrideDao().upsert(override)
                        }
                        if (override == null &&
                            current != null
                        ) {
                            db.songStateDao().clearProjectedTags(song.id)
                        }
                    }
                }
            }
            db.songCountDao().projectCounts(account)
        }

        internal suspend fun merger(account: String?): SongStateMerge =
            SongStateMerge(
                rows = db.songStateDao().visible(account),
                links = db.songFingerprintDao().links() + db.songStateDao().links(account),
                currentDevice =
                    db
                        .historySyncDao()
                        .device()
                        ?.deviceId
                        .orEmpty(),
            )
    }

class SongStateEdits
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
        private val projection: SongStateProjection,
    ) {
        /** Called inside the same transaction as the existing edit and its rollback journal. */
        suspend fun capture(
            kind: String,
            ids: Collection<Long>,
        ) {
            if (ids.isEmpty()) return
            val account = db.songStateDao().displayedAccount()
            val merge = projection.merger(account)
            val seen = mutableSetOf<String>()
            val state = db.songStateDao()
            for (id in ids) {
                val fingerprint = db.songFingerprintDao().get(id) ?: continue
                if (kind != SyncChange.SONG_RATING && state.fileCount(fingerprint) > 1) {
                    state.keepOnFile(SongFileException(id, kind))
                    continue
                }
                if (kind != SyncChange.SONG_RATING && state.hasFileException(id, kind)) continue
                if (!seen.add(fingerprint)) continue
                val song = db.songDao().getRawSongRow(id) ?: continue
                val row = state.local(fingerprint) ?: SongStateRow("", "", fingerprint)
                val now = System.currentTimeMillis()
                val updated =
                    when (kind) {
                        SyncChange.SONG_RATING ->
                            row.copy(
                                rating = song.rating,
                                ratingRevision = row.revision + 1,
                                ratingTime =
                                    maxOf(
                                        now,
                                        (merge.rating(fingerprint)?.ratingTime ?: 0) + 1,
                                    ),
                            )
                        SyncChange.SONG_HIDDEN ->
                            row.copy(
                                hidden = song.hiddenAt != 0L,
                                hiddenRevision = row.revision + 1,
                                hiddenTime =
                                    maxOf(
                                        now,
                                        (merge.hidden(fingerprint)?.hiddenTime ?: 0) + 1,
                                    ),
                            )
                        SyncChange.SONG_OVERRIDE -> {
                            val tags = db.songOverrideDao().getRow(id) ?: continue
                            row.copy(
                                title = tags.title,
                                artist = tags.artist,
                                albumArtist = tags.albumArtist,
                                album = tags.album,
                                tagsRevision = row.revision + 1,
                                tagsTime = maxOf(now, (merge.tags(fingerprint)?.tagsTime ?: 0) + 1),
                            )
                        }
                        else -> continue
                    }
                state.put(updated.copy(revision = row.revision + 1))
            }
            projection.apply(account)
        }
    }

private fun SongStateRow.toOverride(song: Song): SongOverrideEntity =
    SongOverrideEntity(
        songId = song.id,
        title = title,
        artist = artist,
        albumArtist = albumArtist,
        album = album,
        lastModified = tagsTime,
        deletedAt =
            if (title == null &&
                artist == null &&
                albumArtist == null &&
                album == null
            ) {
                tagsTime
            } else {
                0
            },
    )
