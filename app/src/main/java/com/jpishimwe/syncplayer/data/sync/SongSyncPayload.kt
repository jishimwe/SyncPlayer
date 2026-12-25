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
 * What to push for several files with the same tags, which share one song document (#233). Each
 * group comes from the last file with an unsent change to it, as before the full comparison
 * existed: a play moves the same clock as a rating, so an old zero cannot be told from a rating
 * that was cleared, and comparing old rows could erase a rating. The counts are the highest of
 * all files, because a pull merges the document into the last one only.
 */
internal fun sharedSongPayload(
    songs: List<Song>,
    overrides: Map<Long, SongOverrideEntity>,
    lastSync: Long,
    cloud: FirestoreSongMetadata?,
): Map<String, Any?> {
    val playCount = songs.maxOf { it.playCount }
    val lastPlayed = songs.maxOf { it.lastPlayed }
    return songs.fold(emptyMap()) { payload, song ->
        val merged = song.copy(playCount = playCount, lastPlayed = lastPlayed)
        payload + songSyncPayload(merged, overrides[song.id], lastSync).withoutGroupsIn(cloud)
    }
}

/** The fields of each sync group of a song document, its clock last. */
private val SYNC_GROUPS =
    listOf(
        listOf("playCount", "rating", "lastPlayed", "lastModified"),
        listOf("hiddenAt", "hiddenModifiedAt"),
        listOf(
            "overrideTitle",
            "overrideArtist",
            "overrideAlbumArtist",
            "overrideAlbum",
            "overrideModifiedAt",
        ),
    )

/**
 * This payload without the groups [cloud] already holds in the same or a newer version (#233).
 * Sending such a group could only do harm: if another device changed it since this device's pull,
 * the copy would overwrite that edit, and the other device would not send it again.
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
    val alreadyThere =
        SYNC_GROUPS.filter { group ->
            val clock = this[group.last()] as Long? ?: return@filter false
            clock < held.getValue(group.last()) as Long || group.all { this[it] == held[it] }
        }
    return this - alreadyThere.flatten().toSet()
}

/** True when the metadata group has something to push: dirty since [lastSync], or on a first sync, non-empty. */
internal fun Song.hasMetadataToPush(lastSync: Long): Boolean =
    lastModified > lastSync ||
        (lastSync == 0L && (playCount > 0 || rating > 0 || lastPlayed > 0L))
