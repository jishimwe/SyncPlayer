package com.jpishimwe.syncplayer.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.navigation.compose.rememberNavController
import com.jpishimwe.syncplayer.ui.navigation.NavGraph
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

@Composable
fun SyncPlayerApp(
    modifier: Modifier = Modifier,
    openNowPlayingSignal: Int = 0,
) {
    // Light theme is undesigned; see docs/status.md. Force dark until design is complete.
    SyncPlayerTheme(darkTheme = true) {
        val navController = rememberNavController()
        NavGraph(
            navController = navController,
            openNowPlayingSignal = openNowPlayingSignal,
            modifier = modifier,
        )
    }
}
