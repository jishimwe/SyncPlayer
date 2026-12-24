package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.jpishimwe.syncplayer.ui.player.PlayerSheetState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.selection.SelectionModeHost
import kotlinx.coroutines.flow.first

/**
 * Opens Now Playing for the widget body and the media notification, which MainActivity turns into a
 * bumped [signal].
 *
 * Waits for the session before deciding: with a song the sheet opens, with an empty queue the
 * request is dropped. If the song was not there yet the sheet snaps open, otherwise it springs.
 * Select mode is ended first, since it hides the sheet (#165).
 */
@Composable
internal fun NowPlayingIntentEffect(
    signal: Int,
    playerState: PlayerUiState,
    sheetState: PlayerSheetState,
    selectionMode: SelectionModeHost,
    onBeforeExpand: () -> Unit,
) {
    val latestState by rememberUpdatedState(playerState)
    val latestOnBeforeExpand by rememberUpdatedState(onBeforeExpand)
    CollapseEmptySheetEffect(playerState = playerState, sheetState = sheetState)
    LaunchedEffect(signal) {
        if (signal <= 0) return@LaunchedEffect
        val hadSong = latestState.currentSong != null
        val state =
            snapshotFlow {
                latestState
            }.first { it.isSessionReady || it.currentSong != null }
        if (state.currentSong == null) return@LaunchedEffect
        latestOnBeforeExpand()
        selectionMode.requestExit()
        if (hadSong) sheetState.expand() else sheetState.progress.snapTo(1f)
    }
}

/** "Expanded" only counts while the panel is really on screen (#165). */
internal fun PlayerSheetState.isShown(
    playerState: PlayerUiState,
    selectionMode: SelectionModeHost,
): Boolean = isExpanded && playerState.currentSong != null && !selectionMode.active

/** A queue emptied under an open sheet leaves no panel to show, so the sheet closes with it. */
@Composable
private fun CollapseEmptySheetEffect(
    playerState: PlayerUiState,
    sheetState: PlayerSheetState,
) {
    val isEmpty = playerState.isSessionReady && playerState.currentSong == null
    LaunchedEffect(isEmpty) {
        if (isEmpty) sheetState.progress.snapTo(0f)
    }
}
