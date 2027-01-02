package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.Spacing

private val MessageHeight = 56.dp

/**
 * "Merged into X" with Undo (#154). It has its own host, not the app's shared one at the bottom
 * edge: the caller places it above the mini player, which it must not cover.
 */
@Composable
fun MergedSnackbar(
    modifier: Modifier = Modifier,
    viewModel: MergeArtistViewModel = activityViewModel(),
) {
    val signal by viewModel.mergedSignal.collectAsStateWithLifecycle()
    MergedSnackbarContent(
        signal = signal,
        onUndo = { viewModel.onEvent(MergeArtistEvent.Undo) },
        onMessageGone = { viewModel.onEvent(MergeArtistEvent.MessageGone) },
        modifier = modifier,
    )
}

@Composable
fun MergedSnackbarContent(
    signal: MergedSignal?,
    onUndo: () -> Unit,
    onMessageGone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hostState = remember { SnackbarHostState() }
    val resources = LocalResources.current
    LaunchedEffect(signal) {
        if (signal == null) return@LaunchedEffect
        val result =
            hostState.showSnackbar(
                message = resources.getString(R.string.merged_snackbar, signal.kept),
                actionLabel = resources.getString(R.string.snackbar_undo),
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) onUndo() else onMessageGone()
    }
    SnackbarHost(hostState = hostState, modifier = modifier) { data ->
        MergedMessage(message = data.visuals.message, onUndo = data::performAction)
    }
}

@Composable
internal fun MergedMessage(
    message: String,
    onUndo: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .heightIn(min = MessageHeight)
                .padding(start = Spacing.lg, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f).padding(vertical = Spacing.sm),
        )
        UndoButton(onClick = onUndo)
    }
}
