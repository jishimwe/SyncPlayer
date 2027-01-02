package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.pager.PagerState
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.ui.albumdetail.AlbumDetailScreen
import com.jpishimwe.syncplayer.ui.artistdetail.ArtistDetailScreen
import com.jpishimwe.syncplayer.ui.home.HomeScreen
import com.jpishimwe.syncplayer.ui.mergeartist.MergedArtistsScreen
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.playlists.PlaylistDetailScreen
import com.jpishimwe.syncplayer.ui.settings.SettingsScreen
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel

/**
 * The top-level routes (Home, album/artist/playlist detail, Settings and its page), registered as one
 * NavGraphBuilder extension so [NavGraph]'s own composable stays focused on the sheet/overlay
 * scaffold around the NavHost. Split out of NavGraph.kt (issue #37).
 *
 * [sharedTransitionScope] is passed explicitly rather than captured via `this@SharedTransitionLayout`
 * -- that label only resolves inside the literal `SharedTransitionLayout { }` call, which stays in
 * NavGraph.kt. `this@composable` below still resolves fine: each `composable(...) { }` call is
 * written directly in this function's body, same as it was in NavGraph.kt.
 */
internal fun NavGraphBuilder.appDestinations(
    navController: NavHostController,
    sharedTransitionScope: SharedTransitionScope,
    tabPagerState: PagerState,
    onNavigateToNowPlaying: () -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onShowDetails: (songId: Long) -> Unit,
    onRateSongs: (songIds: List<Long>) -> Unit,
    onMergeArtist: (artistName: String) -> Unit,
    playerViewModel: PlayerViewModel,
    libraryViewModel: LibraryViewModel,
) {
    composable(Screen.Home.route) {
        HomeScreen(
            tabPagerState = tabPagerState,
            onNavigateToAlbumDetail = { key ->
                navController.navigate(Screen.AlbumDetail.createRoute(key))
            },
            onNavigateToArtistDetail = { name ->
                navController.navigate(Screen.ArtistDetail.createRoute(name))
            },
            onNavigateToPlaylistDetail = { id, name ->
                navController.navigate(Screen.PlaylistDetail.createRoute(id, name))
            },
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onRateSongs = onRateSongs,
            playerViewModel = playerViewModel,
            libraryViewModel = libraryViewModel,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = this@composable,
        )
    }

    composable(
        Screen.AlbumDetail.route,
        arguments =
            listOf(
                navArgument(Screen.AlbumDetail.ARG_ALBUM) {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument(Screen.AlbumDetail.ARG_ARTIST) {
                    type = NavType.StringType
                    defaultValue = ""
                },
            ),
    ) { backStackEntry ->
        val args = backStackEntry.arguments!!
        AlbumDetailScreen(
            albumKey =
                AlbumKey(
                    album = args.getString(Screen.AlbumDetail.ARG_ALBUM).orEmpty(),
                    albumArtist = args.getString(Screen.AlbumDetail.ARG_ARTIST).orEmpty(),
                ),
            onNavigateBack = { navController.navigateUp() },
            onNavigateToNowPlaying = onNavigateToNowPlaying,
            onNavigateToArtistDetail = { name ->
                navController.navigate(Screen.ArtistDetail.createRoute(name))
            },
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onRateSongs = onRateSongs,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = this@composable,
        )
    }

    composable(
        Screen.ArtistDetail.route,
        arguments =
            listOf(
                navArgument("artistName") { type = NavType.StringType },
            ),
    ) { backStackEntry ->
        ArtistDetailScreen(
            artistName = backStackEntry.arguments!!.getString("artistName")!!,
            onNavigateBack = { navController.navigateUp() },
            onNavigateToNowPlaying = onNavigateToNowPlaying,
            onNavigateToAlbumDetail = { key ->
                navController.navigate(Screen.AlbumDetail.createRoute(key))
            },
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onRateSongs = onRateSongs,
            onMergeArtist = onMergeArtist,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = this@composable,
        )
    }

    composable(
        Screen.PlaylistDetail.route,
        arguments =
            listOf(
                navArgument("playlistId") { type = NavType.LongType },
                navArgument("playlistName") { type = NavType.StringType },
            ),
    ) { backStackEntry ->
        val args = backStackEntry.arguments!!
        PlaylistDetailScreen(
            playlistId = args.getLong("playlistId"),
            playlistName = args.getString("playlistName")!!,
            onNavigateBack = { navController.navigateUp() },
            onNavigateToNowPlaying = onNavigateToNowPlaying,
            onNavigateToAlbum = { key ->
                navController.navigate(Screen.AlbumDetail.createRoute(key))
            },
            onNavigateToArtist = { name ->
                navController.navigate(Screen.ArtistDetail.createRoute(name))
            },
            onAddToPlaylist = onAddToPlaylist,
            onShowDetails = onShowDetails,
            onRateSongs = onRateSongs,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = this@composable,
        )
    }

    composable(Screen.Settings.route) {
        SettingsScreen(
            onNavigateBack = { navController.navigateUp() },
            onOpenMergedArtists = { navController.navigate(Screen.MergedArtists.route) },
        )
    }

    composable(Screen.MergedArtists.route) {
        MergedArtistsScreen(onNavigateBack = { navController.navigateUp() })
    }
}
