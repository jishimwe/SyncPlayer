package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity

/**
 * The fields one push writes to `users/{uid}/songs/{fingerprint}` -- **only the groups dirty
 * since [lastSync]** (#150). A song document carries three independent sync groups, each with its
 * own clock, and a merge-write of a clean group would overwrite another device's newer edit to it
 * with this device's stale copy:
 *
 * - **metadata** -- `playCount`, `rating`, `lastPlayed`, `lastModified`; clock `song.lastModified`,
 *   bumped by plays and ratings only. Keeps a first-sync special case (`lastSync == 0`, a
 *   pre-migration row that holds plays or a rating but never got a clock), but only for rows
 *   with something to say: an all-zero row pushed on a fresh device would overwrite the
 *   server's real counts with zeros.
 * - **hidden** -- `hiddenAt`, `hiddenModifiedAt`; clock `song.hiddenModifiedAt`.
 * - **override** -- the four `override*` fields, `overrideModifiedAt`; clock
 *   `song_override.lastModified`. A tombstoned row pushes four nulls: an explicit clear.
 *
 * A hygiene group is written only when its clock is past [lastSync], which also means non-zero:
 * a fresh device's first sync never writes a hide or override it does not have, so it cannot
 * wipe another device's (N2). An empty map means there is nothing to push for this song.
 *
 * Two devices editing the *same* group between syncs still resolve by the later *pusher*, not the
 * later editor -- dirty-group merge writes, decided over a server-side transaction for now
 * (blockers plan, open question 3), to revisit when S4 batches the push.
 */
fun songSyncPayload(
    song: Song,
    override: SongOverrideEntity?,
    lastSync: Long,
): Map<String, Any?> =
    buildMap {
        if (song.hasMetadataToPush(lastSync)) {
            put("playCount", song.playCount)
            put("rating", song.rating)
            put("lastPlayed", song.lastPlayed)
            put("lastModified", song.lastModified)
        }
        if (song.hiddenModifiedAt > lastSync) {
            put("hiddenAt", song.hiddenAt)
            put("hiddenModifiedAt", song.hiddenModifiedAt)
        }
        if (override != null && override.lastModified > lastSync) {
            // A cleared override is pushed as an explicit clear -- four nulls at the clear's
            // clock -- never as whatever values the tombstone row still holds (#149).
            val live = override.takeIf { it.deletedAt == 0L }
            put("overrideTitle", live?.title)
            put("overrideArtist", live?.artist)
            put("overrideAlbumArtist", live?.albumArtist)
            put("overrideAlbum", live?.album)
            put("overrideModifiedAt", override.lastModified)
        }
    }

/**
 * The rows that share one song document as one song: the highest play count and last play, the
 * newest rating, the newest hidden flag. On equal clocks the last row wins, because that is the
 * one a pull merges the cloud into.
 *
 * A play moves the same clock as a rating, so a row that was only played looks newer than a rated
 * one. Its zero must not erase that rating. Only the last row's zero counts, since there it can be
 * a rating that was cleared here or on another device.
 */
internal fun List<Song>.mergedForPush(): Song {
    if (size == 1) return single()
    val rated =
        (filter { it.rating > 0 }.asReversed() + last()).maxBy { it.lastModified }
    val newestHidden = asReversed().maxBy { it.hiddenModifiedAt }
    return last().copy(
        playCount = maxOf { it.playCount },
        rating = rated.rating,
        lastPlayed = maxOf { it.lastPlayed },
        lastModified = maxOf { it.lastModified },
        hiddenAt = newestHidden.hiddenAt,
        hiddenModifiedAt = newestHidden.hiddenModifiedAt,
    )
}

/** The fields of each sync group of a song document, its clock included. */
private val SYNC_GROUPS =
    listOf(
        setOf("playCount", "rating", "lastPlayed", "lastModified"),
        setOf("hiddenAt", "hiddenModifiedAt"),
        setOf(
            "overrideTitle",
            "overrideArtist",
            "overrideAlbumArtist",
            "overrideAlbum",
            "overrideModifiedAt",
        ),
    )

/**
 * This payload without the groups [cloud] already holds, clock and values alike (#233). Sending
 * such a group could only do harm: if another device changed it since this device's pull, the
 * copy would overwrite that edit, and the other device, having sent it, would not send it again.
 */
internal fun Map<String, Any?>.withoutGroupsIn(cloud: FirestoreSongMetadata?): Map<String, Any?> {
    if (cloud == null) return this
    val held =
        mapOf(
            "playCount" to cloud.playCount,
            "rating" to cloud.rating,
            "lastPlayed" to cloud.lastPlayed,
            "lastModified" to cloud.lastModified,
            "hiddenAt" to cloud.hiddenAt,
            "hiddenModifiedAt" to cloud.hiddenModifiedAt,
            "overrideTitle" to cloud.overrideTitle,
            "overrideArtist" to cloud.overrideArtist,
            "overrideAlbumArtist" to cloud.overrideAlbumArtist,
            "overrideAlbum" to cloud.overrideAlbum,
            "overrideModifiedAt" to cloud.overrideModifiedAt,
        )
    val unchanged = SYNC_GROUPS.filter { group -> group.all { it in this && this[it] == held[it] } }
    return this - unchanged.flatten().toSet()
}

/** True when the metadata group has something to push: dirty since [lastSync], or on a first sync, non-empty. */
internal fun Song.hasMetadataToPush(lastSync: Long): Boolean =
    lastModified > lastSync ||
        (lastSync == 0L && (playCount > 0 || rating > 0 || lastPlayed > 0L))
