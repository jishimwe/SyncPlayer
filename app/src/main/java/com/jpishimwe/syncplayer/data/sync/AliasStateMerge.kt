package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.AliasGraph
import com.jpishimwe.syncplayer.data.NameSpellings
import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.model.ArtistAliasEntity

internal const val ALIAS_LOCAL_WRITER = "local"
internal const val ALIAS_LEGACY_WRITER = "legacy"
internal const val ALIAS_DEVICE_BASELINE = "device-baseline"

internal fun aliasWinners(
    rows: List<AliasStateRow>,
    localDevice: String,
): Map<String, AliasStateRow> =
    rows.groupBy { it.variant }.mapValues { (_, variants) ->
        variants.maxWith(
            compareBy<AliasStateRow> { it.modifiedAt }
                .thenBy { it.legacyOrder }
                .thenBy {
                    when (it.writer) {
                        ALIAS_LOCAL_WRITER -> localDevice
                        ALIAS_DEVICE_BASELINE, ALIAS_LEGACY_WRITER -> ""
                        else -> it.writer
                    }
                }.thenBy { it.deleted }
                .thenBy { it.canonical },
        )
    }

/** The merges among the [winners] that move [name], whatever its spelling. */
internal fun liveMergesOf(
    name: String,
    winners: Collection<AliasStateRow>,
): List<AliasStateRow> {
    val folded = NameSpellings.fold(name)
    return winners.filter { !it.deleted && NameSpellings.fold(it.variant) == folded }
}

internal fun projectAliases(
    rows: List<AliasStateRow>,
    localDevice: String,
): List<ArtistAliasEntity> {
    val winners = aliasWinners(rows, localDevice).values.map { it.displayAlias() }
    val normalized = AliasGraph.normalize(winners).associateBy { it.variant }
    return winners.map { normalized[it.variant] ?: it }
}

internal fun AliasStateRow.displayAlias(): ArtistAliasEntity =
    ArtistAliasEntity(
        variant,
        canonical,
        modifiedAt,
        if (deleted) modifiedAt.coerceAtLeast(1) else 0,
    )

internal fun AliasStateRow.editIds(): Set<String> =
    (previousEdits.split(',') + editId).filter(String::isNotEmpty).toSet()

internal fun adoptUnsignedAlias(
    account: String,
    current: AliasStateRow?,
    unsigned: AliasStateRow,
): AliasStateRow {
    val winner =
        if (current == null ||
            unsigned.modifiedAt > current.modifiedAt
        ) {
            unsigned
        } else {
            current
        }
    val edits = current?.editIds().orEmpty() + unsigned.editIds()
    return winner.copy(
        account = account,
        revision = (current?.revision ?: 0) + 1,
        previousEdits = (edits - winner.editId).sorted().joinToString(","),
    )
}

internal fun mergeOwnAlias(
    old: AliasStateRow?,
    candidate: AliasStateRow,
    acknowledged: Long,
): AliasStateRow {
    if (old == null) return candidate.copy(revision = candidate.revision.coerceAtLeast(1))
    if (candidate.editId.isNotEmpty() && candidate.editId in old.editIds()) {
        if (candidate.editId != old.editId) return old
        val previous =
            ((old.editIds() + candidate.editIds()) - old.editId).sorted().joinToString(
                ",",
            )
        return if (previous ==
            old.previousEdits
        ) {
            old
        } else {
            old.copy(
                previousEdits = previous,
                revision =
                    old.revision + 1,
            )
        }
    }
    val different = old.canonical != candidate.canonical || old.deleted != candidate.deleted
    val unsent = candidate.revision > acknowledged
    val newer =
        candidate.modifiedAt > old.modifiedAt ||
            (candidate.modifiedAt == old.modifiedAt && candidate.legacyOrder > old.legacyOrder)
    if (!newer && (!unsent || !different)) return old
    val time =
        if (different && candidate.legacyOrder == 0L) {
            maxOf(
                candidate.modifiedAt,
                old.modifiedAt + 1,
            )
        } else {
            candidate.modifiedAt
        }
    return candidate.copy(
        modifiedAt = time,
        revision = maxOf(candidate.revision, old.revision + 1),
        previousEdits =
            ((old.editIds() + candidate.editIds()) - candidate.editId)
                .sorted()
                .joinToString(
                    ",",
                ),
    )
}
