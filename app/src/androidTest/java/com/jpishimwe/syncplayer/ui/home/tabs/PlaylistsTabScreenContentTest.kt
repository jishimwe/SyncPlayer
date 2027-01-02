package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.ui.playlists.M3uResult
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The Playlists tab asks before it deletes, and says what an import really did. */
class PlaylistsTabScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var playlists by mutableStateOf(
        listOf(
            Playlist(id = 1L, name = "Road Trip", createdAt = 0L, songCount = 12),
            Playlist(id = 2L, name = "Empty one", createdAt = 0L),
        ),
    )
    private val deleted = mutableListOf<Long>()
    private val opened = mutableListOf<Long>()
    private val played = mutableListOf<Long>()

    @Test
    fun delete_doesNothingUntilConfirmed() {
        setTab()
        chooseDelete("Road Trip")

        composeTestRule.onNodeWithText("Delete \"Road Trip\"?").assertIsDisplayed()
        composeTestRule.onNodeWithText("The 12 songs stay in your library.").assertIsDisplayed()
        assertEquals(emptyList<Long>(), deleted)

        composeTestRule.onNodeWithText(string(R.string.playlist_delete)).performClick()

        assertEquals(listOf(1L), deleted)
        composeTestRule.onNodeWithText("Delete \"Road Trip\"?").assertDoesNotExist()
    }

    @Test
    fun delete_cancelled_keepsThePlaylist() {
        setTab()
        chooseDelete("Road Trip")

        composeTestRule.onNodeWithText(string(R.string.cancel)).performClick()

        composeTestRule.onNodeWithText("Delete \"Road Trip\"?").assertDoesNotExist()
        assertEquals(emptyList<Long>(), deleted)
    }

    @Test
    fun delete_ofAnEmptyPlaylist_doesNotMentionSongs() {
        setTab()
        chooseDelete("Empty one")

        composeTestRule.onNodeWithText(string(R.string.playlist_delete_synced)).assertIsDisplayed()
        composeTestRule.onNodeWithText("in your library", substring = true).assertDoesNotExist()
    }

    @Test
    fun deleteQuestion_goesAwayWhenASyncRemovesThePlaylist() {
        setTab()
        chooseDelete("Road Trip")

        composeTestRule.runOnIdle { playlists = playlists.drop(1) }

        composeTestRule.onNodeWithText("Delete \"Road Trip\"?").assertDoesNotExist()
        assertEquals(emptyList<Long>(), deleted)
    }

    @Test
    fun plusOnAnEmptyPlaylist_opensItsPage() {
        setTab()
        composeTestRule.onNodeWithContentDescription("Add songs to Empty one").performClick()

        assertEquals(listOf(2L), opened)
        assertEquals(emptyList<Long>(), played)
    }

    @Test
    fun import_partlyMatched_namesThePlaylistAndCountsBoth() {
        setResult(M3uResult.Imported("Road Trip (2)", resolvedCount = 38, unresolvedCount = 4))

        composeTestRule.onNodeWithText("\"Road Trip (2)\" is ready").assertIsDisplayed()
        composeTestRule.onNodeWithText("38 of 42 songs were found.").assertIsDisplayed()
        composeTestRule.onNodeWithText("4 songs are not on this device.").assertIsDisplayed()
    }

    @Test
    fun import_fullyMatched_saysNothingIsMissing() {
        setResult(M3uResult.Imported("Road Trip", resolvedCount = 42, unresolvedCount = 0))

        composeTestRule.onNodeWithText("42 of 42 songs were found.").assertIsDisplayed()
        composeTestRule.onNodeWithText("not on this device", substring = true).assertDoesNotExist()
    }

    @Test
    fun import_nothingMatched_saysNoPlaylistWasMade() {
        setResult(M3uResult.NothingMatched("Old laptop", songCount = 42))

        composeTestRule.onNodeWithText("Nothing was imported").assertIsDisplayed()
        composeTestRule
            .onNodeWithText(
                "None of the 42 songs in \"Old laptop\" are on this device, so no playlist was made.",
            ).assertIsDisplayed()
    }

    @Test
    fun exportResult_isLeftToThePlaylistPage() {
        setResult(M3uResult.Exported(songCount = 3))
        composeTestRule.onNodeWithText(string(R.string.m3u_ok)).assertDoesNotExist()
        composeTestRule.onRoot().assertExists()
    }

    private fun chooseDelete(name: String) {
        composeTestRule.onNodeWithContentDescription("Options for $name").performClick()
        composeTestRule.onNodeWithText(string(R.string.playlist_delete)).performClick()
    }

    private fun setTab() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                PlaylistsTabScreenContent(
                    playlists = playlists,
                    playlistArtUris = emptyMap(),
                    currentPlaylistId = null,
                    isPlaying = false,
                    onPlaylistClick = { id, _ -> opened += id },
                    onPlayPlaylist = { id, _ -> played += id },
                    onCreatePlaylist = {},
                    onRenamePlaylist = { _, _ -> },
                    onDeletePlaylist = { deleted += it },
                )
            }
        }
    }

    private fun setResult(result: M3uResult) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) { M3uImportDialogs(result = result, onDismiss = {}) }
        }
    }

    private fun string(id: Int) = composeTestRule.activity.getString(id)
}
