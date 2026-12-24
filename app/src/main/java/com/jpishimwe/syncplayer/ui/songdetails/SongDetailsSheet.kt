package com.jpishimwe.syncplayer.ui.songdetails

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.components.SquareModalSheet
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * The song details panel (#215), hosted once by `NavGraph` for every list and the queue. Hosted
 * there, and not beside a row, it stays open when the rating it changes removes that row.
 */
@Composable
fun SongDetailsSheet(viewModel: SongDetailsViewModel = activityViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    SongDetailsSheetContent(uiState = uiState, onEvent = viewModel::onEvent)
}

@Composable
fun SongDetailsSheetContent(
    uiState: SongDetailsUiState,
    onEvent: (SongDetailsEvent) -> Unit,
) {
    if (uiState == SongDetailsUiState.Hidden) return
    SquareModalSheet(onDismiss = { onEvent(SongDetailsEvent.Dismiss) }) {
        if (uiState is SongDetailsUiState.Loaded) {
            SongDetailsContent(
                song = uiState.song,
                onSetRating = { onEvent(SongDetailsEvent.SetRating(uiState.song.id, it)) },
            )
        } else {
            Text(
                text = stringResource(R.string.song_details_missing),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xl),
            )
        }
    }
}
