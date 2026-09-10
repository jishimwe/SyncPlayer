package com.jpishimwe.syncplayer.ui.albumdetail

import com.jpishimwe.syncplayer.model.Song

/** One unbroken stretch of an album's tracklist whose songs share a disc. */
data class DiscRun(
    val disc: Int,
    val startIndex: Int,
    val size: Int,
)

/**
 * Walks the tracklist once and records every stretch over which the disc holds steady.
 *
 * **Deliberately a scan and not a `groupBy`**, for the reason `util/LetterKey.kt`'s `letterRuns`
 * documents at length: a scan preserves the list exactly, so the rendered order always matches the
 * list the runs were built from and an index taken from a run addresses the song actually shown.
 * `AlbumTrackList` hands `onSongClick` an absolute index into `songs`, so that is not a stylistic
 * preference -- a run set that disagreed with the list would play the wrong track.
 *
 * Kept local to `albumdetail` rather than generalising `letterRuns` to an arbitrary key: no other
 * screen shows a track numeral (`ArtistCatalogRow` says so explicitly), so nothing else needs disc
 * runs, and the four library surfaces that ride on `letterRuns` stay out of this change's way.
 * Same precedent `AlbumTrackRow` set for itself against `SongItem`.
 *
 * **Returns an empty list for a single-disc album**, which is what selects `AlbumTrackList`'s flat
 * branch -- the one running today. A single-disc album therefore renders down a code path this
 * change does not touch, rather than down a headed path that happens to draw no headers.
 */
internal fun List<Song>.discRuns(): List<DiscRun> {
    // Bound to a local before buildList: inside that lambda `size` and `lastIndex` would resolve
    // to the builder, not to the tracklist. letterRuns takes the same precaution.
    val songs = this
    if (songs.isEmpty()) return emptyList()
    val runs =
        buildList {
            var disc = songs[0].disc
            var start = 0
            for (index in 1..songs.lastIndex) {
                val next = songs[index].disc
                if (next != disc) {
                    add(DiscRun(disc, start, index - start))
                    disc = next
                    start = index
                }
            }
            add(DiscRun(disc, start, songs.size - start))
        }
    return if (runs.size > 1) runs else emptyList()
}
