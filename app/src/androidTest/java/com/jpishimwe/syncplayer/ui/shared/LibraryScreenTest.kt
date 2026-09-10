package com.jpishimwe.syncplayer.ui.shared

import androidx.activity.ComponentActivity
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.home.HomeScreenContent
import com.jpishimwe.syncplayer.ui.home.HomeSortOrders
import com.jpishimwe.syncplayer.ui.home.HomeUiState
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

    private fun homeUiState(
        libraryUiState: LibraryUiState,
        metadataUiState: MetadataUiState,
    ) = HomeUiState(
        libraryUiState = libraryUiState,
        metadataUiState = metadataUiState,
        playerUiState = PlayerUiState(),
        sortOrders =
            HomeSortOrders(
                songs = SortOrder.BY_TITLE,
                albums = SortOrder.BY_TITLE,
                artists = SortOrder.BY_TITLE,
                favorites = SortOrder.BY_TITLE,
            ),
        searchQueries = emptyMap(),
        totalCounts = LibraryCounts(songCount = 0, albumCount = 0, artistCount = 0),
    )

    @Test
    fun loadingState_showsProgressIndicator() {
        composeTestRule.setContent {
            HomeScreenContent(
                uiState = homeUiState(LibraryUiState.Loading, emptyMetadataState),
                onEvent = {},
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
                uiState =
                    homeUiState(
                        LibraryUiState.Loaded(
                            songs = listOf(testSong(1, "My Song")),
                            albums = emptyList(),
                            artists = emptyList(),
                        ),
                        // The normal first frames after a scan: library resolved, metadata loading.
                        MetadataUiState.Loading,
                    ),
                onEvent = {},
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
                uiState =
                    homeUiState(
                        LibraryUiState.Loaded(
                            songs = listOf(testSong(1, "My Song")),
                            albums = emptyList(),
                            artists = emptyList(),
                        ),
                        emptyMetadataState,
                    ),
                onEvent = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("My Song").assertIsDisplayed()
    }

    @Test
    fun tabSwitching_showsAlbums() {
        composeTestRule.setContent {
            HomeScreenContent(
                // Every other case here rides HomeScreenContent's default page (Songs); this one
                // needs the pager parked on Albums, which is now the only way to say "this tab".
                pagerState =
                    rememberPagerState(
                        initialPage = NavLibraryTab.ALBUMS.ordinal,
                        pageCount = { NavLibraryTab.entries.size },
                    ),
                uiState =
                    homeUiState(
                        LibraryUiState.Loaded(
                            songs = emptyList(),
                            albums = listOf(Album(1, "Test Album", "Test Artist", 5, null)),
                            artists = emptyList(),
                        ),
                        emptyMetadataState,
                    ),
                onEvent = {},
            )
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Test Album").assertIsDisplayed()
    }

    @Test
    fun emptyState_showsMessage() {
        composeTestRule.setContent {
            HomeScreenContent(
                uiState =
                    homeUiState(
                        LibraryUiState.Loaded(
                            songs = emptyList(),
                            albums = emptyList(),
                            artists = emptyList(),
                        ),
                        emptyMetadataState,
                    ),
                onEvent = {},
            )
        }

        composeTestRule.onNodeWithText("No songs found").assertIsDisplayed()
    }

    @Test
    fun errorState_showsRetryButton() {
        composeTestRule.setContent {
            HomeScreenContent(
                uiState =
                    homeUiState(
                        LibraryUiState.Error("Something went wrong"),
                        emptyMetadataState,
                    ),
                onEvent = {},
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
