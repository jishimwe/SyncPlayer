package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.components.SquareModalSheet
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/** "Merge with another artist" (#154), hosted once by `NavGraph`. */
@Composable
fun MergeArtistSheet(viewModel: MergeArtistViewModel = activityViewModel()) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val query by viewModel.query.collectAsStateWithLifecycle()
    MergeArtistSheetContent(uiState = uiState, query = query, onEvent = viewModel::onEvent)
}

/** Both steps in one sheet: pick the other artist, then choose which of the two names stays. */
@Composable
fun MergeArtistSheetContent(
    uiState: MergeArtistUiState,
    query: String,
    onEvent: (MergeArtistEvent) -> Unit,
) {
    if (uiState == MergeArtistUiState.Closed) return
    // Each step scrolls itself: the first is a lazy list, which cannot sit in a scrolling column.
    SquareModalSheet(onDismiss = { onEvent(MergeArtistEvent.Cancel) }, scrollable = false) {
        when (uiState) {
            MergeArtistUiState.Closed -> Unit
            is MergeArtistUiState.Picking -> PickArtistContent(uiState, query, onEvent)
            is MergeArtistUiState.Choosing -> ChooseNameContent(uiState, onEvent)
        }
    }
}

/** A step's title and help line, with the cancel button beside them. */
@Composable
internal fun MergeSheetHeader(
    title: String,
    help: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().padding(start = Spacing.lg, end = Spacing.xs)) {
        HeaderText(title, help)
        IconButton(onClick = onCancel, modifier = Modifier.size(TouchTarget)) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = stringResource(R.string.cancel),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(IconSize.md),
            )
        }
    }
}

@Composable
private fun RowScope.HeaderText(
    title: String,
    help: String,
) {
    Column(
        modifier = Modifier.weight(1f).padding(top = Spacing.sm),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = help,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = Spacing.xs),
        )
    }
}

/** Decorative: the artist's name is always beside it. */
@Composable
internal fun ArtistArt(
    artUri: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(
                    size,
                ).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) {
        if (artUri == null) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSize.md),
            )
        } else {
            AsyncImage(
                model = artUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size),
            )
        }
    }
}

/** "1 album · 6 songs", or only the songs of a name that is no album's artist. */
@Composable
internal fun artistFacts(
    albumCount: Int,
    songCount: Int,
): String {
    val songs = pluralStringResource(R.plurals.song_count_label, songCount, songCount)
    if (albumCount == 0) return songs
    return pluralStringResource(R.plurals.album_count_label, albumCount, albumCount) +
        stringResource(R.string.song_separator) + songs
}
