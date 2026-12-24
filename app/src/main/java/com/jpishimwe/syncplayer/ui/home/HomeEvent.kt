package com.jpishimwe.syncplayer.ui.home

import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.shared.SortOrder

/**
 * Every user action the Home screen and its six library tabs can raise, as one type — the
 * style-guide "Single Event Handler" rule (`docs/style-guide.md`). Replaces the 18 individual
 * callbacks `HomeScreenContent` used to take; `handleHomeEvent` (`HomeEventHandler.kt`) is the
 * single `when` that routes each to the activity-scoped ViewModels.
 */
sealed interface HomeEvent {
    /** Retry after a library / metadata load error. */
    data object Retry : HomeEvent

    /** One event for all four per-tab sort menus; [tab] picks the ViewModel setter. */
    data class SortOrderChanged(
        val tab: LibraryTab,
        val order: SortOrder,
    ) : HomeEvent

    data class SearchQueryChanged(
        val tab: LibraryTab,
        val query: String,
    ) : HomeEvent

    // --- Song-level ---

    data class PlaySongs(
        val songs: List<Song>,
        val index: Int,
    ) : HomeEvent

    data class ShufflePlay(
        val songs: List<Song>,
    ) : HomeEvent

    data class PlayNext(
        val song: Song,
    ) : HomeEvent

    data class AddToQueue(
        val song: Song,
    ) : HomeEvent

    /** Select mode's "Play next": the block follows the current track, in the list's order. */
    data class PlayNextSongs(
        val songs: List<Song>,
    ) : HomeEvent

    data class AddSongsToQueue(
        val songs: List<Song>,
    ) : HomeEvent

    data class AddToPlaylist(
        val songIds: List<Long>,
    ) : HomeEvent

    data class ShowDetails(
        val songId: Long,
    ) : HomeEvent

    /** Select mode's "Rate": opens the star picker for these songs. */
    data class RateSongs(
        val songIds: List<Long>,
    ) : HomeEvent

    // --- Navigation ---

    data class OpenAlbum(
        val key: AlbumKey,
    ) : HomeEvent

    data class OpenArtist(
        val artistName: String,
    ) : HomeEvent

    data class OpenPlaylist(
        val playlistId: Long,
        val playlistName: String,
    ) : HomeEvent

    // --- Aggregate play/pause and queue actions ---

    data class PlayPlaylist(
        val playlistId: Long,
    ) : HomeEvent

    data class ArtistPlayPause(
        val artistName: String,
    ) : HomeEvent

    data class AlbumPlayPause(
        val key: AlbumKey,
    ) : HomeEvent

    data class AlbumAddToQueue(
        val key: AlbumKey,
    ) : HomeEvent

    data class AlbumAddToPlaylist(
        val key: AlbumKey,
    ) : HomeEvent
}
