package com.jpishimwe.syncplayer.ui.player

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.ui.shared.activityViewModel

@Composable
fun NowPlayingScreen(
    viewModel: PlayerViewModel = activityViewModel(),
    onNavigateBack: () -> Unit,
    onSheetDrag: (deltaY: Float) -> Unit = {},
    onSheetDragEnd: (velocityY: Float) -> Unit = {},
    isFullyExpanded: Boolean = false,
) {
    val uiState = viewModel.uiState.collectAsStateWithLifecycle()
    val rating = viewModel.currentSongRating.collectAsStateWithLifecycle()
    val queueRemovalSignal = viewModel.queueRemovalSignal.collectAsStateWithLifecycle()

    NowPlayingScreenContent(
        uiState = uiState.value,
        onEvent = viewModel::onEvent,
        onNavigateBack = onNavigateBack,
        formatTime = viewModel::formatTime,
        rating = rating.value,
        onSheetDrag = onSheetDrag,
        onSheetDragEnd = onSheetDragEnd,
        isFullyExpanded = isFullyExpanded,
        queueRemovalSignal = queueRemovalSignal.value,
        onUndoQueueRemoval = { viewModel.onEvent(PlayerEvent.UndoQueueRemoval) },
        onQueueRemovalSignalConsumed = viewModel::consumeQueueRemovalSignal,
    )
}
