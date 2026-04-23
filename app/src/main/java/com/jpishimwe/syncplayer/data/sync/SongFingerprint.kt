package com.jpishimwe.syncplayer.data.sync

import java.security.MessageDigest

/**
 * Generates a stable, cross-device identifier for a song based on normalized metadata.
 *
 * Duration is bucketed into aligned 2-second windows: `(durationMs / 2000) * 2`.
 * Two songs match only when both durations fall in the same aligned bucket.
 * 181.9s and 180.0s match (bucket 180); 181.9s and 182.0s do not (buckets 180 and 182).
 *
 * Limitations:
 * - Songs with identical title + artist + album + duration-bucket will share a fingerprint.
 * - Songs where metadata differs across devices (different tagging conventions)
 *   produce different fingerprints and will not be matched.
 * - Durations straddling a bucket boundary (e.g., 181.9s vs 182.0s) will not match
 *   even though they are acoustically near-identical.
 */
object SongFingerprint {
    fun compute(
        title: String,
        artist: String,
        album: String,
        durationMs: Long,
    ): String {
        val durationBucket = (durationMs / 2000L) * 2L
        val input =
            "${title.trim().lowercase()}" +
                "|${artist.trim().lowercase()}" +
                "|${album.trim().lowercase()}" +
                "|$durationBucket"
        val bytes = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))

        return bytes.take(8).joinToString("") { "%02x".format(it) }
    }
}
