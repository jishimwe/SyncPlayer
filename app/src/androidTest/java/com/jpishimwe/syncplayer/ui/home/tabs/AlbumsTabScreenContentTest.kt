package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Rule
import org.junit.Test

/**
 * The duplicate-key crash #129's regrouping made reachable. An album tile's `id` is only its lowest
 * member `albumId`, and one `albumId` can sit under two tiles -- an untagged compilation, whose
 * album artist falls back to each track's own artist, or an album override. The grid keyed its
 * items on that id, and a lazy grid throws on a repeated key.
 */
class AlbumsTabScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun twoTilesSharingAnAlbumId_bothRender() {
        val albums =
            listOf(
                Album(
                    id = 50,
                    name = "Hits",
                    artist = "Artist A",
                    songCount = 1,
                    albumArtUri = null,
                ),
                Album(
                    id = 50,
                    name = "Hits",
                    artist = "Artist B",
                    songCount = 1,
                    albumArtUri = null,
                ),
            )

        composeTestRule.setContent {
            SyncPlayerTheme {
                AlbumsTabScreenContent(
                    albums = albums,
                    allSongs = emptyList(),
                    currentAlbumKey = null,
                    isCurrentlyPlaying = false,
                    sortOrder = SortOrder.BY_ALBUM,
                    onSortOrderChanged = {},
                    query = "",
                    onQueryChange = {},
                    onShufflePlay = {},
                    totalCount = albums.size,
                    onAlbumClick = {},
                    onPlaySongs = { _, _ -> },
                    onAlbumPlayPause = {},
                    onAlbumAddToQueue = {},
                    onAlbumAddToPlaylist = {},
                )
            }
        }

        composeTestRule
            .onAllNodesWithText("Artist A", substring = true)
            .assertCountEquals(1)
        composeTestRule
            .onAllNodesWithText("Artist B", substring = true)
            .assertCountEquals(1)
    }
}
