package com.jpishimwe.syncplayer.ui.home

import androidx.activity.ComponentActivity
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryCounts
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** With a filter on Songs, its shuffle plays the matches. Albums and Artists shuffle it all (#325). */
class HomeScreenPagerShuffleTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val match = song(1)
    private val notAMatch = song(2)

    @Test
    fun songs_shufflesTheMatches() = assertShuffles(LibraryTab.SONGS, listOf(match))

    @Test
    fun albums_shufflesTheWholeLibrary() =
        assertShuffles(LibraryTab.ALBUMS, listOf(match, notAMatch))

    @Test
    fun artists_shufflesTheWholeLibrary() =
        assertShuffles(LibraryTab.ARTISTS, listOf(match, notAMatch))

    private fun assertShuffles(
        tab: LibraryTab,
        expected: List<Song>,
    ) {
        val events = mutableListOf<HomeEvent>()
        composeTestRule.setContent {
            HomeScreenContent(
                pagerState =
                    rememberPagerState(
                        initialPage = tab.ordinal,
                        pageCount = { LibraryTab.entries.size },
                    ),
                uiState = uiState,
                onEvent = { events += it },
            )
        }

        val shuffle = composeTestRule.activity.getString(R.string.cd_library_shuffle)
        composeTestRule.onNodeWithContentDescription(shuffle).performClick()

        composeTestRule.runOnIdle {
            assertEquals(listOf(HomeEvent.ShufflePlay(expected)), events)
        }
    }

    private val uiState =
        HomeUiState(
            libraryUiState =
                LibraryUiState.Loaded(
                    songs = listOf(match),
                    albums = emptyList(),
                    artists = emptyList(),
                    allSongs = listOf(match, notAMatch),
                ),
            metadataUiState =
                MetadataUiState.Loaded(
                    favorites = emptyList(),
                    mostPlayed = emptyList(),
                    recentlyPlayed = emptyList(),
                    recentlyPlayedAlbums = emptyList(),
                    recentlyPlayedArtists = emptyList(),
                ),
            playerUiState = PlayerUiState(),
            sortOrders =
                HomeSortOrders(
                    songs = SortOrder.BY_TITLE,
                    albums = SortOrder.BY_ALBUM,
                    artists = SortOrder.BY_ARTIST,
                    favorites = SortOrder.BY_TITLE,
                ),
            searchQueries = mapOf(LibraryTab.SONGS to "1"),
            totalCounts = LibraryCounts(songCount = 2, albumCount = 1, artistCount = 1),
        )

    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 200_000,
            trackNumber = id.toInt(),
            year = 2024,
            dateAdded = 1000L,
            contentUri = null,
            albumArtUri = null,
        )
}
