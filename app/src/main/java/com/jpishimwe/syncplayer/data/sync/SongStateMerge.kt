package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongStateRow
import com.jpishimwe.syncplayer.data.local.SongTagLink

internal fun mergeOwnSongState(
    previous: SongStateRow,
    candidate: SongStateRow,
    acknowledged: Long,
): SongStateRow {
    val ratingTime =
        rebase(
            candidate.ratingTime,
            previous.ratingTime,
            candidate.ratingRevision > acknowledged && candidate.rating != previous.rating,
        )
    val hiddenTime =
        rebase(
            candidate.hiddenTime,
            previous.hiddenTime,
            candidate.hiddenRevision > acknowledged && candidate.hidden != previous.hidden,
        )
    val tagsTime =
        rebase(
            candidate.tagsTime,
            previous.tagsTime,
            candidate.tagsRevision > acknowledged && candidate.tagValues() != previous.tagValues(),
        )
    val rating =
        if (ratingTime >
            previous.ratingTime
        ) {
            candidate.copy(ratingTime = ratingTime)
        } else {
            previous
        }
    val hidden =
        if (hiddenTime >
            previous.hiddenTime
        ) {
            candidate.copy(hiddenTime = hiddenTime)
        } else {
            previous
        }
    val tags = if (tagsTime > previous.tagsTime) candidate.copy(tagsTime = tagsTime) else previous
    val merged =
        previous.copy(
            startingCount = maxOf(previous.startingCount, candidate.startingCount),
            startingLastPlayed = maxOf(previous.startingLastPlayed, candidate.startingLastPlayed),
            rating = rating.rating,
            ratingTime = rating.ratingTime,
            hidden = hidden.hidden,
            hiddenTime = hidden.hiddenTime,
            title = tags.title,
            artist = tags.artist,
            albumArtist = tags.albumArtist,
            album = tags.album,
            tagsTime = tags.tagsTime,
            previousTags =
                encodeSongLinks(
                    decodeSongLinks(
                        previous.previousTags,
                    ) + decodeSongLinks(candidate.previousTags),
                ),
        )
    if (merged == previous && candidate.revision <= previous.revision) return previous
    return merged.copy(revision = maxOf(previous.revision + 1, candidate.revision))
}

private fun SongStateRow.tagValues(): List<String?> = listOf(title, artist, albumArtist, album)

private fun rebase(
    time: Long,
    cloudTime: Long,
    pending: Boolean,
): Long = if (pending && time <= cloudTime) cloudTime + 1 else time

internal class SongStateMerge(
    rows: List<SongStateRow>,
    links: List<SongTagLink>,
    private val currentDevice: String,
) {
    private val byFingerprint = rows.groupBy { it.fingerprint }
    private val previousTags = links.groupBy { it.fingerprint }

    fun rating(fingerprint: String): SongStateRow? =
        inherited(fingerprint) { it.ratingTime }.maxWithOrNull(
            compareBy<SongStateRow> { it.ratingTime }
                .thenBy { if (it.ratingTime < LEGACY_TIME_LIMIT) it.rating else 0 }
                .thenBy { writer(it) },
        )

    fun hidden(fingerprint: String): SongStateRow? =
        inherited(fingerprint) { it.hiddenTime }.maxWithOrNull(
            compareBy<SongStateRow> { it.hiddenTime }.thenBy { writer(it) },
        )

    fun tags(fingerprint: String): SongStateRow? =
        inherited(fingerprint) { it.tagsTime }.maxWithOrNull(
            compareBy<SongStateRow> { it.tagsTime }.thenBy { writer(it) },
        )

    private fun writer(row: SongStateRow): String =
        if (row.deviceId.isEmpty()) {
            currentDevice
        } else {
            row.deviceId
                .takeUnless {
                    it == LEGACY_WRITER
                }.orEmpty()
        }

    private fun inherited(
        fingerprint: String,
        time: (SongStateRow) -> Long,
    ): Sequence<SongStateRow> =
        sequence {
            val known = mutableMapOf<String, Long>()
            val remaining = ArrayDeque<Pair<String, Long>>()
            remaining.add(fingerprint to Long.MAX_VALUE)
            while (remaining.isNotEmpty()) {
                val (current, through) = remaining.removeFirst()
                if (through <= known.getOrDefault(current, 0L)) continue
                known[current] = through
                for (edge in previousTags[current].orEmpty()) {
                    remaining.add(edge.previousFingerprint to minOf(through, edge.linkedThrough))
                }
            }
            for ((identity, through) in known) {
                yieldAll(byFingerprint[identity].orEmpty().filter { time(it) in 1..through })
            }
        }
}

internal const val LEGACY_WRITER = "legacy"
private const val LEGACY_TIME_LIMIT = 100_000_000_000L

internal fun decodeSongLinks(encoded: String): List<Pair<String, Long>> =
    encoded.split(',').mapNotNull { item ->
        val fingerprint = item.substringBefore(':')
        val through = item.substringAfter(':', "").toLongOrNull() ?: return@mapNotNull null
        if (through <= 0 || !fingerprint.matches(SONG_FINGERPRINT)) return@mapNotNull null
        fingerprint to through
    }

internal fun encodeSongLinks(links: List<Pair<String, Long>>): String =
    links.groupBy({ it.first }, { it.second }).toSortedMap().entries.joinToString(",") {
        "${it.key}:${it.value.max()}"
    }
