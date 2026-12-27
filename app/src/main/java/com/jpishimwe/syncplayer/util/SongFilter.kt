package com.jpishimwe.syncplayer.util

import com.jpishimwe.syncplayer.model.Song

/**
 * Whether this song matches the library filter.
 *
 * **Deliberately mirrors `SongDao.searchSongs`** (`SongDao.kt:207-213`), which the Songs tab
 * filters through: `title LIKE %q% OR artist LIKE %q% OR album LIKE %q%`. SQLite's `LIKE` is
 * case-insensitive for ASCII, hence `ignoreCase`. Screens whose list never goes through that query
 * — Faves reads `MetadataUiState.favorites` — filter in memory with this instead, so that typing
 * into the strip on one tab and swiping to another does not silently change what "matches" means.
 * The query reaches the SQL through [escapedForLike], so `%`, `_` and `\` are plain text in both.
 *
 * A blank query matches everything, which is what makes it safe to apply unconditionally.
 */
fun Song.matchesFilter(query: String): Boolean {
    if (query.isBlank()) return true
    return title.contains(query, ignoreCase = true) ||
        artist.contains(query, ignoreCase = true) ||
        album.contains(query, ignoreCase = true)
}
