package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.ui.components.ListRow
import com.jpishimwe.syncplayer.ui.components.SelectionCheckbox
import com.jpishimwe.syncplayer.ui.components.selectedRowGround
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MetaLabelDefault
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.rememberDisplayLocale

private val NameRowHeight = 96.dp
private val NameArtSize = 72.dp
private val MergeButtonHeight = 56.dp

/** Step 2: both names side by side, so the wrong one cannot win by accident. */
@Composable
internal fun ChooseNameContent(
    uiState: MergeArtistUiState.Choosing,
    onEvent: (MergeArtistEvent) -> Unit,
) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = Spacing.xl)) {
        MergeSheetHeader(
            title = stringResource(R.string.merge_artist_keep_title),
            help = stringResource(R.string.merge_artist_keep_help),
            onCancel = { onEvent(MergeArtistEvent.Cancel) },
            modifier = Modifier.padding(bottom = Spacing.md),
        )
        uiState.names.forEach { artist ->
            NameRow(
                artist = artist,
                isKept = artist.name == uiState.kept,
                onClick = { onEvent(MergeArtistEvent.Keep(artist.name)) },
            )
        }
        Text(
            text =
                stringResource(
                    R.string.merge_artist_together,
                    artistFacts(uiState.albumCount, uiState.songCount),
                ).uppercase(rememberDisplayLocale()),
            style = MetaLabelDefault,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = Spacing.lg).padding(top = Spacing.lg),
        )
        MergeButton(keptName = uiState.kept, onClick = { onEvent(MergeArtistEvent.Merge) })
    }
}

@Composable
private fun NameRow(
    artist: Artist,
    isKept: Boolean,
    onClick: () -> Unit,
) {
    ListRow(
        onClick = onClick,
        // One of two, whatever the square mark looks like.
        modifier =
            Modifier.semantics {
                role = Role.RadioButton
                selected = isKept
            },
        minHeight = NameRowHeight,
        background = if (isKept) selectedRowGround() else Color.Unspecified,
        leading = { ArtistArt(artist.artUri, NameArtSize) },
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = if (isKept) FontWeight.Bold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artistFacts(artist.albumCount, artist.songCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SelectionCheckbox(checked = isKept)
    }
}

/** The sheet's single action, so it may carry the accent. */
@Composable
private fun MergeButton(
    keptName: String,
    onClick: () -> Unit,
) {
    val accent = LocalExtendedColorScheme.current.accentColor
    Box(
        modifier =
            Modifier
                .padding(horizontal = Spacing.lg)
                .padding(top = Spacing.lg)
                .fillMaxWidth()
                .heightIn(min = MergeButtonHeight)
                .background(accent.color)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = stringResource(R.string.merge_artist_confirm, keptName),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accent.onColor,
            textAlign = TextAlign.Center,
        )
    }
}
