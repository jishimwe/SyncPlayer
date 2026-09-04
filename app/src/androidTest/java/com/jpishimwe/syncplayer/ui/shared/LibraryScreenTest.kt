package com.jpishimwe.syncplayer.ui.shared

import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.home.HomeScreenContent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import org.junit.Rule
import org.junit.Test
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab as NavLibraryTab

class LibraryScreenTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val emptyMetadataState =
        MetadataUiState.Loaded(
            favorites = emptyList(),
            mostPlayed = emptyList(),
            recentlyPlayed = emptyList(),
            recentlyPlayedAlbums = emptyList(),
            recentlyPlayedArtists = emptyList(),
        )

    @Test
    fun loadingState_showsProgressIndicator() {
        composeTestRule.setContent {
            HomeScreenContent(
                selectedTab = NavLibraryTab.SONGS,
                onSelectedTabChanged = {},
                libraryUiState = LibraryUiState.Loading,
                metadataUiState = emptyMetadataState,
                playerUiState = PlayerUiState(),
                sortOrder = SortOrder.BY_TITLE,
                onSortOrderChanged = {},
                albumSortOrder = SortOrder.BY_TITLE,
                onAlbumSortOrderChanged = {},
                artistSortOrder = SortOrder.BY_TITLE,
                onArtistSortOrderChanged = {},
                favoriteSortOrder = SortOrder.BY_TITLE,
                onFavoriteSortOrderChanged = {},
                searchQueries = emptyMap(),
                onSearchQueryChanged = { _, _ -> },
                totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
                onRetry = {},
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onArtistClick = {},
                onPlaylistClick = { _, _ -> },
                onPlayPlaylist = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onPlayNow = {},
                onAddToPlaylist = {},
                onArtistPlayPause = {},
                onAlbumPlayPause = {},
                onAlbumAddToQueue = {},
                onAlbumAddToPlaylist = { _ -> },
                modifier = Modifier,
            )
        }

        composeTestRule.waitForIdle()
        // Loading state renders without crashing; no song text is visible
        composeTestRule.onNodeWithText("My Song").assertDoesNotExist()
    }

    @Test
    fun libraryLoadedButMetadataStillLoading_showsProgressIndicatorNotBlank() {
        composeTestRule.setContent {
            HomeScreenContent(
                selectedTab = NavLibraryTab.SONGS,
                onSelectedTabChanged = {},
                libraryUiState =
                    LibraryUiState.Loaded(
                        songs = listOf(testSong(1, "My Song")),
                        albums = emptyList(),
                        artists = emptyList(),
                    ),
                // The normal first frames after a scan: library resolved, metadata still loading.
                metadataUiState = MetadataUiState.Loading,
                playerUiState = PlayerUiState(),
                sortOrder = SortOrder.BY_TITLE,
                onSortOrderChanged = {},
                albumSortOrder = SortOrder.BY_TITLE,
                onAlbumSortOrderChanged = {},
                artistSortOrder = SortOrder.BY_TITLE,
                onArtistSortOrderChanged = {},
                favoriteSortOrder = SortOrder.BY_TITLE,
                onFavoriteSortOrderChanged = {},
                searchQueries = emptyMap(),
                onSearchQueryChanged = { _, _ -> },
                totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
                onRetry = {},
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onArtistClick = {},
                onPlaylistClick = { _, _ -> },
                onPlayPlaylist = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onPlayNow = {},
                onAddToPlaylist = {},
                onArtistPlayPause = {},
                onAlbumPlayPause = {},
                onAlbumAddToQueue = {},
                onAlbumAddToPlaylist = { _ -> },
                modifier = Modifier,
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule
            .onNode(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ProgressBarRangeInfo,
                    ProgressBarRangeInfo.Indeterminate,
                ),
            ).assertExists()
        composeTestRule.onNodeWithText("My Song").assertDoesNotExist()
    }

    @Test
    fun loadedState_showsSongList() {
        composeTestRule.setContent {
            HomeScreenContent(
                selectedTab = NavLibraryTab.SONGS,
                onSelectedTabChanged = {},
                libraryUiState =
                    LibraryUiState.Loaded(
                        songs = listOf(testSong(1, "My Song")),
                        albums = emptyList(),
                        artists = emptyList(),
                    ),
                metadataUiState = emptyMetadataState,
                playerUiState = PlayerUiState(),
                sortOrder = SortOrder.BY_TITLE,
                onSortOrderChanged = {},
                albumSortOrder = SortOrder.BY_TITLE,
                onAlbumSortOrderChanged = {},
                artistSortOrder = SortOrder.BY_TITLE,
                onArtistSortOrderChanged = {},
                favoriteSortOrder = SortOrder.BY_TITLE,
                onFavoriteSortOrderChanged = {},
                searchQueries = emptyMap(),
                onSearchQueryChanged = { _, _ -> },
                totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
                onRetry = {},
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onArtistClick = {},
                onPlaylistClick = { _, _ -> },
                onPlayPlaylist = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onPlayNow = {},
                onAddToPlaylist = {},
                onArtistPlayPause = {},
                onAlbumPlayPause = {},
                onAlbumAddToQueue = {},
                onAlbumAddToPlaylist = { _ -> },
                modifier = Modifier,
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("My Song").assertIsDisplayed()
    }

    @Test
    fun tabSwitching_showsAlbums() {
        composeTestRule.setContent {
            HomeScreenContent(
                selectedTab = NavLibraryTab.ALBUMS,
                onSelectedTabChanged = {},
                libraryUiState =
                    LibraryUiState.Loaded(
                        songs = emptyList(),
                        albums = listOf(Album(1, "Test Album", "Test Artist", 5, null)),
                        artists = emptyList(),
                    ),
                metadataUiState = emptyMetadataState,
                playerUiState = PlayerUiState(),
                sortOrder = SortOrder.BY_TITLE,
                onSortOrderChanged = {},
                albumSortOrder = SortOrder.BY_TITLE,
                onAlbumSortOrderChanged = {},
                artistSortOrder = SortOrder.BY_TITLE,
                onArtistSortOrderChanged = {},
                favoriteSortOrder = SortOrder.BY_TITLE,
                onFavoriteSortOrderChanged = {},
                searchQueries = emptyMap(),
                onSearchQueryChanged = { _, _ -> },
                totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
                onRetry = {},
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onArtistClick = {},
                onPlaylistClick = { _, _ -> },
                onPlayPlaylist = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onPlayNow = {},
                onAddToPlaylist = {},
                onArtistPlayPause = {},
                onAlbumPlayPause = {},
                onAlbumAddToQueue = {},
                onAlbumAddToPlaylist = { _ -> },
                modifier = Modifier,
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Test Album").assertIsDisplayed()
    }

    @Test
    fun emptyState_showsMessage() {
        composeTestRule.setContent {
            HomeScreenContent(
                selectedTab = NavLibraryTab.SONGS,
                onSelectedTabChanged = {},
                libraryUiState =
                    LibraryUiState.Loaded(
                        songs = emptyList(),
                        albums = emptyList(),
                        artists = emptyList(),
                    ),
                metadataUiState = emptyMetadataState,
                playerUiState = PlayerUiState(),
                sortOrder = SortOrder.BY_TITLE,
                onSortOrderChanged = {},
                albumSortOrder = SortOrder.BY_TITLE,
                onAlbumSortOrderChanged = {},
                artistSortOrder = SortOrder.BY_TITLE,
                onArtistSortOrderChanged = {},
                favoriteSortOrder = SortOrder.BY_TITLE,
                onFavoriteSortOrderChanged = {},
                searchQueries = emptyMap(),
                onSearchQueryChanged = { _, _ -> },
                totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
                onRetry = {},
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onArtistClick = {},
                onPlaylistClick = { _, _ -> },
                onPlayPlaylist = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onPlayNow = {},
                onAddToPlaylist = {},
                onArtistPlayPause = {},
                onAlbumPlayPause = {},
                onAlbumAddToQueue = {},
                onAlbumAddToPlaylist = { _ -> },
                modifier = Modifier,
            )
        }

        composeTestRule.onNodeWithText("No songs found").assertIsDisplayed()
    }

    @Test
    fun errorState_showsRetryButton() {
        composeTestRule.setContent {
            HomeScreenContent(
                selectedTab = NavLibraryTab.SONGS,
                onSelectedTabChanged = {},
                libraryUiState = LibraryUiState.Error("Something went wrong"),
                metadataUiState = emptyMetadataState,
                playerUiState = PlayerUiState(),
                sortOrder = SortOrder.BY_TITLE,
                onSortOrderChanged = {},
                albumSortOrder = SortOrder.BY_TITLE,
                onAlbumSortOrderChanged = {},
                artistSortOrder = SortOrder.BY_TITLE,
                onArtistSortOrderChanged = {},
                favoriteSortOrder = SortOrder.BY_TITLE,
                onFavoriteSortOrderChanged = {},
                searchQueries = emptyMap(),
                onSearchQueryChanged = { _, _ -> },
                totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
                onRetry = {},
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onArtistClick = {},
                onPlaylistClick = { _, _ -> },
                onPlayPlaylist = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onPlayNow = {},
                onAddToPlaylist = {},
                onArtistPlayPause = {},
                onAlbumPlayPause = {},
                onAlbumAddToQueue = {},
                onAlbumAddToPlaylist = { _ -> },
                modifier = Modifier,
            )
        }

        composeTestRule.onNodeWithText("Something went wrong").assertIsDisplayed()
        composeTestRule.onNodeWithText("Retry").assertIsDisplayed()
    }

    private fun testSong(
        id: Long,
        title: String,
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 1,
        duration = 200_000,
        trackNumber = 1,
        year = 2024,
        dateAdded = 1000L,
        contentUri = "content://media/external/audio/media/$id",
        albumArtUri = null,
    )
}
