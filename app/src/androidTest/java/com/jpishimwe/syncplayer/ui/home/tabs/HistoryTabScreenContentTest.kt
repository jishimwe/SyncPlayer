package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Behavioural coverage for the History tab's I+H synthesis (DRIFT-5, issue #33 -- the screen
 * shipped without one). Drives the stateless [HistoryTabScreenContent] the same way
 * `ArtistDetailScreenContentTest` drives `ArtistDetailScreenContent`.
 *
 * The hero mosaic's cell geometry (the 216:144 lead-cell ratio the audit re-measured) is pinned
 * in `HistoryHeroGroundTest` instead -- the cells carry `clearAndSetSemantics`, so a Compose test
 * cannot see them, and there is no screenshot harness (see `library-restyle-design.md`).
 */
class HistoryTabScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // All three facets empty is the one state whose title legitimately still reads "history".
    @Test
    fun emptyState_showsHistoryTitle() {
        setHistoryContent()

        composeTestRule.onNodeWithText("No listening history yet").assertIsDisplayed()
    }

    // Songs leads on open (HistoryFacet.Songs is the rememberSaveable default), so its rows are
    // what's below the seam without any interaction.
    @Test
    fun songsFacetLeadsByDefault_showsSongRows() {
        setHistoryContent(
            recentSongs = listOf(song(1, "Bohemian Rhapsody"), song(2, "Radio Ga Ga")),
            recentAlbums = listOf(album(10, "A Night at the Opera")),
            recentArtists = listOf(artist("Queen")),
        )

        composeTestRule.onNodeWithText("Bohemian Rhapsody").assertIsDisplayed()
        composeTestRule.onNodeWithText("Radio Ga Ga").assertIsDisplayed()
    }

    // The switch shows only the two non-active facets, each counted, in caps -- H2's register.
    // The active facet ("song") is named once, by the header title, and never counted here.
    @Test
    fun facetSwitch_countsTheOtherTwoFacetsInCaps() {
        setHistoryContent(
            recentSongs = listOf(song(1, "Bohemian Rhapsody"), song(2, "Radio Ga Ga")),
            recentAlbums = listOf(album(10, "A Night at the Opera")),
            recentArtists = listOf(artist("Queen")),
        )

        composeTestRule.onNodeWithText("song").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 ALBUM").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 ARTIST").assertIsDisplayed()
    }

    // Tapping a switch entry swaps the list below the seam and re-counts the switch around the
    // new active facet -- "album" leaves the switch, "song" joins it.
    @Test
    fun tappingAlbumEntry_switchesTheListAndRecountsTheSwitch() {
        setHistoryContent(
            recentSongs = listOf(song(1, "Bohemian Rhapsody"), song(2, "Radio Ga Ga")),
            recentAlbums = listOf(album(10, "A Night at the Opera")),
            recentArtists = listOf(artist("Queen")),
        )

        composeTestRule.onNodeWithText("1 ALBUM").performClick()

        composeTestRule.onNodeWithText("A Night at the Opera").assertIsDisplayed()
        composeTestRule.onNodeWithText("2 SONGS").assertIsDisplayed()
        composeTestRule.onNodeWithText("1 ARTIST").assertIsDisplayed()
    }

    // The index handed to onSongClick must address the row tapped, not its position in some other
    // ordering -- recentlyPlayed is already newest-first and the list walks it in that order.
    @Test
    fun clickingSong_passesItsRowIndex() {
        var clickedIndex: Int? = null
        setHistoryContent(
            recentSongs = listOf(song(1, "Bohemian Rhapsody"), song(2, "Radio Ga Ga")),
            onSongClick = { _, index -> clickedIndex = index },
        )

        composeTestRule.onNodeWithText("Radio Ga Ga").performClick()

        assertEquals(1, clickedIndex)
    }

    // Since #72 the Albums/Artists facets render through the shared `LibraryGrid`, not a
    // hand-rolled `chunked(2)` row list. A facet with more entries than one grid row must still
    // put every tile in the tree -- the first row on screen, later rows composed below the fold.
    @Test
    fun albumsFacet_rendersEveryTileAcrossGridRows() {
        setHistoryContent(
            recentSongs = listOf(song(1, "Bohemian Rhapsody"), song(2, "Radio Ga Ga")),
            recentAlbums =
                listOf(
                    album(10, "Album One"),
                    album(11, "Album Two"),
                    album(12, "Album Three"),
                ),
            recentArtists = listOf(artist("Queen")),
        )

        composeTestRule.onNodeWithText("3 ALBUMS").performClick()

        // Row 1 (columns 0 and 1) is on screen below the seam.
        composeTestRule.onNodeWithText("Album One").assertIsDisplayed()
        composeTestRule.onNodeWithText("Album Two").assertIsDisplayed()
        // Row 2's lone tile is still composed (grid flow, not a dropped item).
        composeTestRule.onNodeWithText("Album Three").assertExists()
    }

    private fun setHistoryContent(
        recentSongs: List<Song> = emptyList(),
        recentAlbums: List<Album> = emptyList(),
        recentArtists: List<Artist> = emptyList(),
        onSongClick: (List<Song>, Int) -> Unit = { _, _ -> },
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                HistoryTabScreenContent(
                    recentSongs = recentSongs,
                    recentAlbums = recentAlbums,
                    recentArtists = recentArtists,
                    currentSongId = null,
                    currentAlbumId = null,
                    currentArtistName = null,
                    isPlaying = false,
                    onSongClick = onSongClick,
                    onAlbumClick = { _, _ -> },
                    onAlbumPlayPause = {},
                    onAlbumAddToQueue = {},
                    onAlbumAddToPlaylist = {},
                    onArtistClick = {},
                    onArtistPlayPause = {},
                    onPlayNext = {},
                    onAddToQueue = {},
                    onAddToPlaylist = {},
                    // Gate the hero flip off: it animates only on the pager's settled page, and
                    // these tests are about the panel below the seam, not the mosaic.
                    isActivePage = false,
                )
            }
        }
    }

    private fun song(
        id: Long,
        title: String,
    ) = Song(
        id = id,
        title = title,
        artist = "Queen",
        albumArtist = "Queen",
        album = "A Night at the Opera",
        albumId = 10,
        duration = 200_000,
        trackNumber = id.toInt(),
        year = 1975,
        dateAdded = 1_000L,
        contentUri = null,
        albumArtUri = null,
    )

    private fun album(
        id: Long,
        name: String,
    ) = Album(
        id = id,
        name = name,
        artist = "Queen",
        songCount = 1,
        albumArtUri = null,
    )

    private fun artist(name: String) =
        Artist(
            name = name,
            songCount = 1,
            albumCount = 1,
            artUri = null,
        )
}
