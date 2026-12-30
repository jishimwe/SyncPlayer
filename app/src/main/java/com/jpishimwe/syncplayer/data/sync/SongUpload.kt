package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity

internal fun mergeSongUpload(
    twins: List<Song>,
    pending: Map<String, List<SyncChange>>,
    overrides: Map<Long, SongOverrideEntity>,
): SongUpload {
    val byKind = twins.flatMap { pending[it.id.toString()].orEmpty() }.groupBy { it.kind }
    val revisions = mutableListOf<SyncChange>()
    val newest = compareBy<Song> { it.lastModified }.thenBy { it.id }
    val fields =
        buildMap {
            val metadata = byKind[SyncChange.SONG_METADATA].orEmpty()
            val ratings = byKind[SyncChange.SONG_RATING].orEmpty()
            if (metadata.isNotEmpty() || ratings.isNotEmpty()) {
                val waitingRatings = ratings.mapTo(mutableSetOf()) { it.itemKey }
                val rating =
                    twins.filter { it.id.toString() in waitingRatings }.maxWithOrNull(
                        newest,
                    )
                        ?: twins.filter { it.rating != 0 }.maxWithOrNull(newest)
                put("playCount", twins.maxOf { it.playCount })
                put("rating", rating?.rating ?: 0)
                put("lastPlayed", twins.maxOf { it.lastPlayed })
                put("lastModified", twins.maxOf { it.lastModified })
                revisions += metadata
                revisions += ratings
            }
            val hidden = byKind[SyncChange.SONG_HIDDEN].orEmpty()
            if (hidden.isNotEmpty()) {
                val selected =
                    twins.maxWith(
                        compareBy<Song> { it.hiddenModifiedAt }.thenBy { it.id },
                    )
                put("hiddenAt", selected.hiddenAt)
                put("hiddenModifiedAt", selected.hiddenModifiedAt)
                revisions += hidden
            }
            val tags = byKind[SyncChange.SONG_OVERRIDE].orEmpty()
            val selected =
                twins
                    .mapNotNull { overrides[it.id] }
                    .maxWithOrNull(
                        compareBy<SongOverrideEntity> {
                            it.lastModified
                        }.thenBy { it.songId },
                    )
            if (tags.isNotEmpty() && selected != null) {
                val live = selected.takeIf { it.deletedAt == 0L }
                put("overrideTitle", live?.title)
                put("overrideArtist", live?.artist)
                put("overrideAlbumArtist", live?.albumArtist)
                put("overrideAlbum", live?.album)
                put("overrideModifiedAt", selected.lastModified)
                revisions += tags
            }
        }
    return SongUpload(fields, revisions)
}
