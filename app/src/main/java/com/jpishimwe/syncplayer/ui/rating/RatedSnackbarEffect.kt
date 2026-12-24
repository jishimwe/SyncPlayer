package com.jpishimwe.syncplayer.ui.rating

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.activityViewModel

/**
 * "Rated N songs" with Undo in the app's own snackbar. It stands back while the queue sheet is
 * open, which covers that snackbar and shows the message itself; whichever is on top has it.
 */
@Composable
fun RatedSnackbarEffect(
    hostState: SnackbarHostState,
    viewModel: SelectionRatingViewModel = activityViewModel(),
) {
    val signal by viewModel.ratedSignal.collectAsStateWithLifecycle()
    val isQueueOpen by viewModel.isQueueOpen.collectAsStateWithLifecycle()
    RatedSnackbarEffect(
        signal = signal.takeUnless { isQueueOpen },
        hostState = hostState,
        onUndo = { viewModel.onEvent(SelectionRatingEvent.Undo) },
        onMessageGone = { viewModel.onEvent(SelectionRatingEvent.MessageGone) },
    )
}

/**
 * Shows [signal] in [hostState]. Leaving the composition early, on rotation or when the queue
 * closes, consumes nothing, so the message comes back in the host that takes over.
 */
@Composable
fun RatedSnackbarEffect(
    signal: RatedSignal?,
    hostState: SnackbarHostState,
    onUndo: () -> Unit,
    onMessageGone: () -> Unit,
) {
    val resources = LocalResources.current
    LaunchedEffect(signal) {
        if (signal == null) return@LaunchedEffect
        val result =
            hostState.showSnackbar(
                message =
                    resources.getQuantityString(
                        R.plurals.rated_snackbar,
                        signal.songCount,
                        signal.songCount,
                    ),
                actionLabel = resources.getString(R.string.snackbar_undo),
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) onUndo() else onMessageGone()
    }
}
