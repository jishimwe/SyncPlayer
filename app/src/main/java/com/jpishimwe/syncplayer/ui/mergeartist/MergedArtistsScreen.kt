package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.MergedArtist
import com.jpishimwe.syncplayer.model.MergedName
import com.jpishimwe.syncplayer.ui.components.ListRowDefaults
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.Spacing

private val NameRowHeight = 52.dp

/** Lines the names up under the artist's own, past its cover. */
private val NameIndent = Spacing.lg + ListRowDefaults.LeadingSize + ListRowDefaults.LeadingGap

@Composable
fun MergedArtistsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: MergedArtistsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    MergedArtistsScreenContent(
        uiState = uiState,
        onUndo = { viewModel.onEvent(MergedArtistsEvent.Undo(it)) },
        onNavigateBack = onNavigateBack,
        modifier = modifier,
        isPlayerVisible = playerState.currentSong != null,
    )
}

/** The stock look of Settings, whose page this is, until #155 restyles both. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergedArtistsScreenContent(
    uiState: MergedArtistsUiState,
    onUndo: (MergedName) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    isPlayerVisible: Boolean = false,
) {
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.merged_artists_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        val top = padding.calculateTopPadding()
        val bottom = rememberMiniPlayerInset(isPlayerVisible)
        when {
            uiState !is MergedArtistsUiState.Loaded -> Unit
            uiState.artists.isEmpty() -> NoMergedArtists(top, bottom)
            else ->
                LazyColumn(contentPadding = PaddingValues(top = top, bottom = bottom)) {
                    item(key = "help") {
                        Text(
                            text = stringResource(R.string.merged_artists_help),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier =
                                Modifier
                                    .padding(horizontal = Spacing.lg)
                                    .padding(top = Spacing.xs, bottom = Spacing.lg),
                        )
                    }
                    uiState.artists.forEach { mergedArtist(it, onUndo) }
                }
        }
    }
}

private fun LazyListScope.mergedArtist(
    artist: MergedArtist,
    onUndo: (MergedName) -> Unit,
) {
    item(key = "artist_${artist.name}", contentType = "artist") { ArtistHeading(artist) }
    items(
        items = artist.names,
        key = { "name_${it.variants.first()}" },
        contentType = { "name" },
    ) { name ->
        // The gap below a group belongs to its last name.
        val isLast = name == artist.names.last()
        NameRow(
            name = name,
            onUndo = { onUndo(name) },
            modifier = if (isLast) Modifier.padding(bottom = Spacing.lg) else Modifier,
        )
    }
}

@Composable
private fun ArtistHeading(artist: MergedArtist) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = ListRowDefaults.Height)
                .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(ListRowDefaults.LeadingGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtistArt(artist.artUri, ListRowDefaults.LeadingSize)
        Text(
            text = artist.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.semantics { heading() },
        )
    }
}

@Composable
private fun NameRow(
    name: MergedName,
    onUndo: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = NameRowHeight)
                .padding(start = NameIndent, end = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = name.name,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = artistFacts(name.albumCount, name.songCount),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        UndoButton(
            onClick = onUndo,
            label = stringResource(R.string.cd_undo_merge, name.name),
        )
    }
}

@Composable
private fun NoMergedArtists(
    top: Dp,
    bottom: Dp,
) {
    Column(
        modifier =
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = top, bottom = bottom)
                .padding(horizontal = Spacing.xxl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(R.string.merged_artists_empty),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.merged_artists_empty_help),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
