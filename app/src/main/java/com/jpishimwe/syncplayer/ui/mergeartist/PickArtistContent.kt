package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.ui.components.ListRow
import com.jpishimwe.syncplayer.ui.components.ListRowDefaults
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/** As drawn: the sheet leaves the top of the artist page in sight. Fixed, so a search that finds
 * little does not make it jump. */
private const val PICKER_HEIGHT_FRACTION = 0.84f

/**
 * Step 1. One list, so that a short screen or an open keyboard can scroll the title away; only the
 * search field stays.
 */
@Composable
internal fun PickArtistContent(
    uiState: MergeArtistUiState.Picking,
    query: String,
    onEvent: (MergeArtistEvent) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxWidth().fillMaxHeight(PICKER_HEIGHT_FRACTION).imePadding(),
    ) {
        item(key = "header", contentType = "header") {
            MergeSheetHeader(
                title = stringResource(R.string.merge_artist_pick_title, uiState.opened),
                help = stringResource(R.string.merge_artist_pick_help),
                onCancel = { onEvent(MergeArtistEvent.Cancel) },
            )
        }
        stickyHeader(key = "search", contentType = "search") {
            SearchField(query = query, onQueryChange = { onEvent(MergeArtistEvent.Search(it)) })
        }
        items(
            items = uiState.artists,
            key = { "artist_${it.name}" },
            contentType = { "artist" },
        ) { artist ->
            ArtistRow(artist, onClick = { onEvent(MergeArtistEvent.Pick(artist.name)) })
        }
        if (uiState.artists.isEmpty()) {
            item(key = "empty") {
                Text(
                    text =
                        stringResource(
                            if (uiState.isSearching) {
                                R.string.merge_artist_no_match
                            } else {
                                R.string.empty_artists
                            },
                        ),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xl),
                )
            }
        }
    }
}

@Composable
private fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val label = stringResource(R.string.merge_artist_search)
    val textStyle =
        MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface)
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        textStyle = textStyle,
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.onSurface),
        modifier =
            Modifier
                .fillMaxWidth()
                // The sheet's own ground: rows scroll underneath.
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.lg)
                .padding(bottom = Spacing.md)
                .semantics { contentDescription = label },
        decorationBox = { innerTextField ->
            Row(
                modifier =
                    Modifier
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .heightIn(min = TouchTarget)
                        .padding(horizontal = Spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(IconSize.sm),
                )
                Box(Modifier.weight(1f).padding(start = Spacing.md)) {
                    if (query.isEmpty()) {
                        Text(
                            text = label,
                            style = textStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    innerTextField()
                }
            }
        },
    )
}

@Composable
private fun ArtistRow(
    artist: Artist,
    onClick: () -> Unit,
) {
    ListRow(
        onClick = onClick,
        leading = { ArtistArt(artist.artUri, ListRowDefaults.LeadingSize) },
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = artist.name,
                style = MaterialTheme.typography.bodyLarge,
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
    }
}
