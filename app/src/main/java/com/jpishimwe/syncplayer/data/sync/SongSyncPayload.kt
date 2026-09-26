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
 *   bumped by plays and ratings only. Keeps its first-sync special case (`lastSync == 0`, an
 *   untouched pre-migration row), exactly as before #93.
 * - **hidden** -- `hiddenAt`, `hiddenModifiedAt`; clock `song.hiddenModifiedAt`.
 * - **override** -- the four `override*` fields, `overrideModifiedAt`; clock
 *   `song_override.lastModified`.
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
        if (song.lastModified > lastSync || (lastSync == 0L && song.lastModified == 0L)) {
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
            put("overrideTitle", override.title)
            put("overrideArtist", override.artist)
            put("overrideAlbumArtist", override.albumArtist)
            put("overrideAlbum", override.album)
            put("overrideModifiedAt", override.lastModified)
        }
    }
