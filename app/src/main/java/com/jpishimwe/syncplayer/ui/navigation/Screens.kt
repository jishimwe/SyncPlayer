package com.jpishimwe.syncplayer.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey

sealed class Screen(
    val route: String,
) {
    data object Home : Screen("home")

    // NowPlaying removed — no longer a navigation route, now an AnimatedContent overlay

    /**
     * An album is its [AlbumKey], not an `albumId` (#129). Query arguments rather than path
     * segments, because an `albumArtist` can legitimately be empty and a path segment cannot.
     */
    data object AlbumDetail : Screen("album_detail?album={album}&artist={artist}") {
        const val ARG_ALBUM = "album"
        const val ARG_ARTIST = "artist"

        fun createRoute(key: AlbumKey) =
            "album_detail?$ARG_ALBUM=${Uri.encode(key.album)}" +
                "&$ARG_ARTIST=${Uri.encode(key.albumArtist)}"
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

    data object MergedArtists : Screen("merged_artists")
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
