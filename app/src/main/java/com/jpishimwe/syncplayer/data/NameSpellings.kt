package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.AlbumSpelling
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.ArtistSpelling
import com.jpishimwe.syncplayer.model.LibraryNames
import com.jpishimwe.syncplayer.model.SpellingMap
import java.util.Locale

/**
 * Decides which names are one name, and which spelling of it to show (#168).
 *
 * Two names are the same when they differ only in capitals or in the spaces around them. Accents
 * count. The spelling most visible songs use is shown; on a tie, the first in binary order, where
 * capitals sort first. Folding happens here and not in SQL, because SQLite's `lower()` and
 * `NOCASE` fold ASCII letters only and would leave `É` and `é` apart.
 *
 * A merge made by hand (`artist_alias`) wins: it moves every spelling of its variant, and its
 * canonical spelling is the one shown.
 *
 * A pure function of its input, so two devices with the same files and merges agree.
 */
object NameSpellings {
    fun fold(name: String): String = name.trim().lowercase(Locale.ROOT)

    fun of(
        names: List<LibraryNames>,
        aliases: List<ArtistAliasEntity>,
    ): SpellingMap {
        val shownArtist = shownArtists(names, aliases)
        // What songs_resolved shows without a spelling row; a row is needed only to change that.
        // The trimmed form gets one too: it may be on screen without being any file's exact tag, and
        // an open page or an undo must still find its songs once another spelling wins.
        // So do the names of merges, undone ones included, which may be no file's tag at all (#154).
        val byHand =
            aliases.filter { it.deletedAt == 0L }.associate { it.variant to it.canonical }
        val tagged = names.flatMap { listOf(it.artist, it.albumArtist) }
        val merged = aliases.flatMap { listOf(it.variant, it.canonical) }
        val artists =
            (tagged + merged)
                .flatMap { listOf(it, it.trim()) }
                .distinct()
                .map { ArtistSpelling(raw = it, shown = shownArtist(it)) }
                .filter { it.shown != (byHand[it.raw] ?: it.raw) }

        val votes = Votes<AlbumKey>()
        for (row in names) votes.add(albumGroup(row, shownArtist), row.album, row)
        val albums =
            names
                .flatMap { row ->
                    val group = albumGroup(row, shownArtist)
                    listOf(row.album, row.album.trim())
                        .map { AlbumSpelling(it, group.albumArtist, votes.winner(group) ?: it) }
                }.filter { it.shown != it.raw }
        return SpellingMap(artists.toSet(), albums.toSet())
    }

    /** An album is a folded title by one shown artist, so two artists never share a group. */
    private fun albumGroup(
        row: LibraryNames,
        shownArtist: (String) -> String,
    ) = AlbumKey(album = fold(row.album), albumArtist = shownArtist(row.albumArtist))

    /** The name to show for any artist name. One that no song and no live merge knows is kept. */
    fun shownArtists(
        names: List<LibraryNames>,
        aliases: List<ArtistAliasEntity>,
    ): (String) -> String {
        val live = aliases.filter { it.deletedAt == 0L }
        val votes = Votes<String>()
        for (row in names) {
            // A set: a song whose two columns agree has one vote for that spelling, not two.
            for (name in setOf(row.artist.trim(), row.albumArtist.trim())) {
                votes.add(fold(name), name, row)
            }
        }
        val merges = foldedMerges(live)
        val namedByHand =
            live
                .sortedWith(compareBy({ it.lastModified }, { it.canonical }))
                .associate { fold(it.canonical) to it.canonical }
        return { raw ->
            val group = fold(raw).let { merges[it] ?: it }
            namedByHand[group] ?: votes.winner(group) ?: raw
        }
    }

    /**
     * The merges by hand between folded names. Folding can turn merges that are fine as written
     * into a chain or a cycle (`A→b` with `B→C`), so [AliasGraph] settles them once more.
     */
    private fun foldedMerges(aliases: List<ArtistAliasEntity>): Map<String, String> {
        val folded =
            aliases
                .sortedWith(compareBy({ it.lastModified }, { it.variant }))
                .map { it.copy(variant = fold(it.variant), canonical = fold(it.canonical)) }
                .filter { it.variant != it.canonical }
                .associateBy { it.variant }
        val settled =
            folded + AliasGraph.normalize(folded.values.toList()).associateBy { it.variant }
        return settled.values.filter { it.deletedAt == 0L }.associate { it.variant to it.canonical }
    }

    private class Votes<K> {
        private val counts = mutableMapOf<K, MutableMap<String, Int>>()

        /** Hidden songs are listed with no votes: they need a spelling but do not choose it. */
        fun add(
            group: K,
            spelling: String,
            row: LibraryNames,
        ) {
            val votes = if (row.visible) row.songs else 0
            counts.getOrPut(group) { mutableMapOf() }.merge(spelling.trim(), votes, Int::plus)
        }

        /** Null for a group no song is in. */
        fun winner(group: K): String? =
            counts[group]
                ?.entries
                ?.minWith(compareBy({ -it.value }, { it.key }))
                ?.key
    }
}
