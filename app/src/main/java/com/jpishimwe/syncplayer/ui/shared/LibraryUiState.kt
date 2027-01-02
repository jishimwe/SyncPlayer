package com.jpishimwe.syncplayer.ui.shared

import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song

/**
 * Unfiltered library totals — the `N` in the library strip's `n of N`, from dedicated `COUNT(*)`
 * queries (task 14c): [LibraryUiState.Loaded] holds albums and artists only as filtered.
 */
data class LibraryCounts(
    val songCount: Int,
    val albumCount: Int,
    val artistCount: Int,
)

sealed interface LibraryUiState {
    data object Loading : LibraryUiState

    /**
     * [songs], [albums] and [artists] are what each tab shows, each narrowed by that tab's own filter.
     *
     * [allSongs] is the whole library, whatever is typed in a filter. Albums and Artists play,
     * shuffle and add from it, so a filter on Songs cannot change what they do (#325).
     *
     * [songsByArtist] is [allSongs] by artist name, each song under its track artist and its album
     * artist, as the artist page lists them. The ViewModel passes both in, grouped off the main
     * thread. The defaults are for an unfiltered library built by hand.
     */
    data class Loaded(
        val songs: List<Song>,
        val albums: List<Album>,
        val artists: List<Artist>,
        val allSongs: List<Song> = songs,
        val songsByArtist: Map<String, List<Song>> = allSongs.groupedByArtist(),
    ) : LibraryUiState

    data class Error(
        val message: String,
    ) : LibraryUiState
}

/** Every song under its track artist and its album artist, once when they are the same. */
internal fun List<Song>.groupedByArtist(): Map<String, List<Song>> =
    flatMap { song -> setOf(song.artist, song.albumArtist).map { it to song } }
        .groupBy({ it.first }, { it.second })
