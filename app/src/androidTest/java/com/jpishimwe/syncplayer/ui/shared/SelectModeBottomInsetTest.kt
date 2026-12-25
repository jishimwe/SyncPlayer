package com.jpishimwe.syncplayer.ui.shared

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.albumdetail.AlbumDetailScreenContent
import com.jpishimwe.syncplayer.ui.artistdetail.ArtistDetailScreenContent
import com.jpishimwe.syncplayer.ui.artistdetail.ArtistSubTab
import com.jpishimwe.syncplayer.ui.components.MiniPlayerHeight
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.components.selectionBarHeight
import com.jpishimwe.syncplayer.ui.playlists.PlaylistDetailScreenContent
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** With nothing playing, select mode's bar must not hide a detail list's last row (#234). */
class SelectModeBottomInsetTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // Enough rows to overflow any screen, so the last one rests on the list's bottom padding.
    private val songs = (1L..SONG_COUNT).map(::song)

    @Test
    fun album_lastRowClearsTheSelectBar() {
        setContent {
            AlbumDetailScreenContent(
                albumName = "Abbey Road",
                songs = songs,
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        assertLastRowClearsTheSelectBar()
    }

    @Test
    fun artistSongs_lastRowClearsTheSelectBar() {
        setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = songs,
                albums = emptyList(),
                currentSongId = null,
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = {},
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
                initialFacet = ArtistSubTab.Songs,
            )
        }

        assertLastRowClearsTheSelectBar()
    }

    @Test
    fun playlist_lastRowClearsTheSelectBar() {
        setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs = songs,
                allSongs = emptyList(),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = {},
            )
        }

        assertLastRowClearsTheSelectBar()
    }

    @Test
    fun inset_reservesTheBarOnlyWhilePlayingOrSelecting() {
        var navigationBar = 0.dp
        var bar = 0.dp
        var idle = 0.dp
        var selecting = 0.dp
        var playing = 0.dp
        var playingAndSelecting = 0.dp
        setContent {
            navigationBar =
                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            bar = maxOf(MiniPlayerHeight, selectionBarHeight())
            idle = rememberMiniPlayerInset(isPlayerVisible = false)
            selecting = rememberMiniPlayerInset(isPlayerVisible = false, isSelecting = true)
            playing = rememberMiniPlayerInset(isPlayerVisible = true)
            playingAndSelecting =
                rememberMiniPlayerInset(isPlayerVisible = true, isSelecting = true)
        }

        composeTestRule.runOnIdle {
            assertEquals(navigationBar, idle)
            assertEquals(navigationBar + bar, selecting)
            assertEquals(navigationBar + bar, playing)
            assertEquals(playing, playingAndSelecting)
        }
    }

    private fun setContent(content: @Composable () -> Unit) {
        composeTestRule.setContent { SyncPlayerTheme(darkTheme = true) { content() } }
    }

    private fun assertLastRowClearsTheSelectBar() {
        val list = composeTestRule.onNode(hasScrollToIndexAction())
        // Raises the panel first: on a small screen the list starts with barely a row in view.
        list.performTouchInput { swipeUp() }
        list.performScrollToIndex(0)
        composeTestRule.onNodeWithText("Song 1").performTouchInput { longClick() }
        composeTestRule.onNodeWithText("Select all").assertIsDisplayed()

        // Stops at the end of the list, bottom padding included: as far as a user can scroll.
        list.performScrollToIndex(songs.lastIndex)

        val rowBottom: Dp =
            composeTestRule.onNodeWithText("Song $SONG_COUNT").getUnclippedBoundsInRoot().bottom
        // Every verb fills the bar's height above the navigation bar, so its top is the bar's top.
        val barTop: Dp = composeTestRule.onNodeWithText("Play").getUnclippedBoundsInRoot().top
        assertTrue("last row ends at $rowBottom, bar starts at $barTop", rowBottom <= barTop)
    }

    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 200_000L,
            trackNumber = id.toInt(),
            year = 2024,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )

    private companion object {
        const val SONG_COUNT = 30L
    }
}
