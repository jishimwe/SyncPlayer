package com.jpishimwe.syncplayer.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import com.jpishimwe.syncplayer.R

sealed class Screen(
    val route: String,
) {
    data object Home : Screen("home")

    // NowPlaying removed — no longer a navigation route, now an AnimatedContent overlay

    data object AlbumDetail : Screen("album_detail/{albumId}/{albumName}") {
        fun createRoute(
            albumId: Long,
            albumName: String,
        ) = "album_detail/$albumId/${Uri.encode(albumName)}"
    }

    data object ArtistDetail : Screen("artist_detail/{artistName}") {
        fun createRoute(artistName: String) = "artist_detail/${Uri.encode(artistName)}"
    }

    data object PlaylistDetail : Screen("playlist_detail/{playlistId}/{playlistName}") {
        fun createRoute(
            playlistId: Long,
            playlistName: String,
        ) = "playlist_detail/$playlistId/${Uri.encode(playlistName)}"
    }

    data object Settings : Screen("settings")
}

enum class LibraryTab(
    @StringRes val labelRes: Int,
) {
    HISTORY(R.string.library_tab_history),
    FAVORITES(R.string.library_tab_favorites),
    SONGS(R.string.library_tab_songs),
    ALBUMS(R.string.library_tab_albums),
    ARTISTS(R.string.library_tab_artists),
    PLAYLISTS(R.string.library_tab_playlists),
}

data class TabBounds(
    val x: Int,
    val width: Int,
)
