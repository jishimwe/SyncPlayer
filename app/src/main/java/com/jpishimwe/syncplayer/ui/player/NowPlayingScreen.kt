package com.jpishimwe.syncplayer.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.songdetails.rememberQueueSongActions
import com.jpishimwe.syncplayer.util.formatDuration

@Composable
fun NowPlayingScreen(
    onNavigateBack: () -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    onSheetDrag: (deltaY: Float) -> Unit = {},
    onSheetDragEnd: (velocityY: Float) -> Unit = {},
    isFullyExpanded: Boolean = false,
    viewModel: PlayerViewModel = activityViewModel(),
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle()
    val rating = viewModel.currentSongRating.collectAsStateWithLifecycle()
    val queueRemovalSignal = viewModel.queueRemovalSignal.collectAsStateWithLifecycle()

    NowPlayingScreenContent(
        uiState = uiState.value,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        onAddToPlaylist = onAddToPlaylist,
        modifier = modifier,
        formatTime = ::formatDuration,
        rating = rating.value,
        onSheetDrag = onSheetDrag,
        onSheetDragEnd = onSheetDragEnd,
        isFullyExpanded = isFullyExpanded,
        queueRemovalSignal = queueRemovalSignal.value,
        onUndoQueueRemoval = { viewModel.onEvent(PlayerEvent.UndoQueueRemoval) },
        onQueueRemovalSignalConsumed = viewModel::consumeQueueRemovalSignal,
        queueSongActions = rememberQueueSongActions(),
    )
}
