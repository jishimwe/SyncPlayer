package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.ui.shared.DetailTopBar
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistDetailTopBar(
    artistName: String,
    albumCount: Int,
    songCount: Int,
    onNavigateBack: () -> Unit,
    onAddAllToPlaylist: () -> Unit = {},
    contentAlpha: Float,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    DetailTopBar(
        title = artistName,
        subtitle = "$albumCount albums · $songCount songs",
        onNavigateBack = onNavigateBack,
        onAddAllToPlaylist = onAddAllToPlaylist,
        contentAlpha = contentAlpha,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Visible")
@Composable
private fun ArtistDetailTopBarVisiblePreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistDetailTopBar(
            artistName = "The Weeknd",
            albumCount = 6,
            songCount = 84,
            onNavigateBack = {},
            contentAlpha = 1f,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Faded")
@Composable
private fun ArtistDetailTopBarFadedPreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistDetailTopBar(
            artistName = "The Weeknd",
            albumCount = 6,
            songCount = 84,
            onNavigateBack = {},
            contentAlpha = 0.3f,
        )
    }
}
