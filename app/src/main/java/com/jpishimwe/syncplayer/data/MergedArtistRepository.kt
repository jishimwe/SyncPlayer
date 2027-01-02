package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.NameSpellingDao
import com.jpishimwe.syncplayer.di.DefaultDispatcher
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.LibraryNames
import com.jpishimwe.syncplayer.model.MergedArtist
import com.jpishimwe.syncplayer.model.MergedName
import com.jpishimwe.syncplayer.util.sortedByLocale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject

/** The merges made by hand, as the Merged artists page lists them (#154), and their undo. */
class MergedArtistRepository
    @Inject
    constructor(
        private val songRepository: SongRepository,
        private val spellingDao: NameSpellingDao,
        @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) {
        fun getMergedArtists(): Flow<List<MergedArtist>> =
            combine(
                songRepository.getArtistAliases().distinctUntilChanged(),
                spellingDao.getLibraryNames().distinctUntilChanged(),
                songRepository.getAllArtists().distinctUntilChanged(),
                ::mergedArtists,
            ).distinctUntilChanged().flowOn(defaultDispatcher)

        suspend fun undo(name: MergedName) {
            for (variant in name.variants) songRepository.unmergeArtist(variant)
        }
    }

/** Groups the live [aliases] under the artist each name is shown as. */
internal fun mergedArtists(
    aliases: List<ArtistAliasEntity>,
    names: List<LibraryNames>,
    artists: List<Artist>,
): List<MergedArtist> {
    val live = aliases.filter { it.deletedAt == 0L }
    val shown = NameSpellings.shownArtists(names, live)
    val art = artists.associate { it.name to it.artUri }
    return live
        .groupBy { shown(it.variant) }
        .map { (artist, merges) ->
            val merged =
                merges
                    .map { it.variant }
                    .groupBy(NameSpellings::fold)
                    .map { (folded, variants) -> mergedName(folded, variants.sorted(), names) }
            MergedArtist(artist, art[artist], merged.sortedByLocale { it.name })
        }.sortedByLocale { it.name }
}

private fun mergedName(
    folded: String,
    variants: List<String>,
    names: List<LibraryNames>,
): MergedName {
    val visible = names.filter { it.visible }
    val own = visible.filter { NameSpellings.fold(it.albumArtist) == folded }
    val songs = own.ifEmpty { visible.filter { NameSpellings.fold(it.artist) == folded } }
    return MergedName(
        name = variants.first(),
        variants = variants,
        albumCount = own.distinctBy { NameSpellings.fold(it.album) }.size,
        songCount = songs.sumOf { it.songs },
    )
}
