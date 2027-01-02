package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.MergedArtist
import com.jpishimwe.syncplayer.model.MergedName
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

// The sheet's steps are drawn on its ground, without the sheet: a modal window does not preview.

private val korean = Artist("(여자)아이들", songCount = 6, albumCount = 1, artUri = null)
private val latin = Artist("(G)I-DLE", songCount = 26, albumCount = 10, artUri = null)
private val previewArtists =
    listOf(
        latin,
        Artist("Angèle", songCount = 25, albumCount = 2, artUri = null),
        Artist("Jay-Z", songCount = 61, albumCount = 5, artUri = null),
        Artist("K/DA", songCount = 5, albumCount = 1, artUri = null),
        Artist("OrelSan", songCount = 52, albumCount = 4, artUri = null),
        Artist("Stromae", songCount = 34, albumCount = 3, artUri = null),
    )

@Composable
private fun SheetGround(content: @Composable () -> Unit) {
    SyncPlayerTheme(darkTheme = true) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) { content() }
    }
}

@Preview(name = "Pick the other artist", widthDp = 411, heightDp = 882)
@Composable
private fun PickArtistPreview() {
    SheetGround {
        PickArtistContent(
            uiState = MergeArtistUiState.Picking(korean.name, previewArtists, isSearching = false),
            query = "",
            onEvent = {},
        )
    }
}

@Preview(name = "Nothing matches", widthDp = 411, heightDp = 400)
@Composable
private fun PickArtistNoMatchPreview() {
    SheetGround {
        PickArtistContent(
            uiState = MergeArtistUiState.Picking(korean.name, emptyList(), isSearching = true),
            query = "zzz",
            onEvent = {},
        )
    }
}

@Preview(name = "Choose which name stays", widthDp = 411)
@HardCasePreviews
@Composable
private fun ChooseNamePreview() {
    SheetGround {
        ChooseNameContent(
            uiState =
                MergeArtistUiState.Choosing(
                    names = listOf(latin, korean),
                    kept = latin.name,
                    albumCount = 11,
                    songCount = 32,
                ),
            onEvent = {},
        )
    }
}

@Preview(name = "Merged, with undo", widthDp = 411)
@Composable
private fun MergedMessagePreview() {
    SyncPlayerTheme(darkTheme = true) {
        Column { MergedMessage(message = "Merged into (G)I-DLE", onUndo = {}) }
    }
}

@Preview(name = "Merged artists", widthDp = 411, heightDp = 882)
@Composable
private fun MergedArtistsPreview() {
    MergedArtistsPreview(
        listOf(
            MergedArtist(
                latin.name,
                artUri = null,
                names = listOf(MergedName(korean.name, listOf(korean.name), 1, 6)),
            ),
            MergedArtist(
                "OrelSan",
                artUri = null,
                names =
                    listOf(MergedName("Orelsan & Friends", listOf("Orelsan & Friends"), 0, 3)),
            ),
        ),
    )
}

@Preview(name = "No merged artists", widthDp = 411, heightDp = 882)
@Composable
private fun NoMergedArtistsPreview() = MergedArtistsPreview(emptyList())

@Composable
private fun MergedArtistsPreview(artists: List<MergedArtist>) {
    SyncPlayerTheme(darkTheme = true) {
        MergedArtistsScreenContent(
            uiState = MergedArtistsUiState.Loaded(artists),
            onUndo = {},
            onNavigateBack = {},
        )
    }
}
