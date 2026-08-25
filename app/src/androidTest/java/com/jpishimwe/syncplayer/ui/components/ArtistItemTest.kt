package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Wave 4 restyled this tile top to bottom (task 25) with zero UI coverage of any kind -- the
 * same gap [AlbumGridItemTest] closes for its sibling (task 30a).
 *
 * **Not covered, and not fakeable**: the accent name colour and [NowPlayingGlyph]'s badge, both
 * Playing-only signals not exposed to the semantics tree. See [AlbumGridItemTest]'s KDoc and
 * task 30b for why a screenshot harness, not a semantics assertion, is what closes this gap --
 * proposed there, not built.
 */
class ArtistItemTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun setContent(
        artistName: String = "NMIXX",
        songCount: Int = 30,
        albumCount: Int = 5,
        playbackState: ArtistPlaybackState = ArtistPlaybackState.Default,
        onClick: () -> Unit = {},
        onPlayPause: () -> Unit = {},
        onMenuAction: (ArtistMenuAction) -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                ArtistItem(
                    artistName = artistName,
                    imageUri = null,
                    songCount = songCount,
                    albumCount = albumCount,
                    playbackState = playbackState,
                    onClick = onClick,
                    onPlayPause = onPlayPause,
                    onMenuAction = onMenuAction,
                )
            }
        }
    }

    // ── playback state -> the overlay play/pause control ────────────────────────

    @Test
    fun default_hasNoPlayPauseControl() {
        // "Name + overflow menu only" -- the control is absent entirely, not merely disabled.
        setContent(playbackState = ArtistPlaybackState.Default)
        composeTestRule.onNodeWithContentDescription("Play NMIXX").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Pause NMIXX").assertDoesNotExist()
    }

    @Test
    fun playable_playControlOffersPlay() {
        setContent(playbackState = ArtistPlaybackState.Playable)
        composeTestRule.onNodeWithContentDescription("Play NMIXX").assertIsDisplayed()
    }

    @Test
    fun paused_playControlStillOffersPlay() {
        setContent(playbackState = ArtistPlaybackState.Paused)
        composeTestRule.onNodeWithContentDescription("Play NMIXX").assertIsDisplayed()
    }

    @Test
    fun playing_playControlOffersPause() {
        setContent(playbackState = ArtistPlaybackState.Playing)
        composeTestRule.onNodeWithContentDescription("Pause NMIXX").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Play NMIXX").assertDoesNotExist()
    }

    @Test
    fun tappingPlayControl_invokesOnPlayPause() {
        var played = false
        setContent(playbackState = ArtistPlaybackState.Playable, onPlayPause = { played = true })

        composeTestRule.onNodeWithContentDescription("Play NMIXX").performClick()

        assertTrue(played)
    }

    // ── tile click ───────────────────────────────────────────────────────────

    @Test
    fun tappingTile_invokesOnClick() {
        var clicked = false
        setContent(onClick = { clicked = true })

        composeTestRule.onNodeWithText("NMIXX").performClick()

        assertTrue(clicked)
    }

    // ── subtitle: song/album count plurals (25c) ────────────────────────────────
    //
    // R.string.song_separator is " · " in strings.xml, but AAPT collapses its unquoted leading
    // and trailing space into U+00A0 (non-breaking space) at compile time -- the rendered
    // separator is NBSP-dot-NBSP, not space-dot-space. Match the compiled value, not the source.

    @Test
    fun subtitle_pluralisesMultipleSongsAndAlbums() {
        setContent(songCount = 30, albumCount = 5)
        composeTestRule.onNodeWithText("30 songs · 5 albums").assertIsDisplayed()
    }

    @Test
    fun subtitle_readsSingularAtOne() {
        setContent(songCount = 1, albumCount = 1)
        composeTestRule.onNodeWithText("1 song · 1 album").assertIsDisplayed()
    }

    // ── overflow menu (25i) ──────────────────────────────────────────────────────

    @Test
    fun menuButton_hasOptionsContentDescription() {
        setContent()
        composeTestRule.onNodeWithContentDescription("Options for NMIXX").assertIsDisplayed()
    }

    @Test
    fun menu_listsAllFourActions() {
        setContent()
        composeTestRule.onNodeWithContentDescription("Options for NMIXX").performClick()

        composeTestRule.onNodeWithText("Play all").assertIsDisplayed()
        composeTestRule.onNodeWithText("Shuffle").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add to playlist").assertIsDisplayed()
        composeTestRule.onNodeWithText("Go to artist").assertIsDisplayed()
    }

    @Test
    fun tappingPlayAll_invokesCallbackWithPlayAll() {
        var action: ArtistMenuAction? = null
        setContent(onMenuAction = { action = it })

        composeTestRule.onNodeWithContentDescription("Options for NMIXX").performClick()
        composeTestRule.onNodeWithText("Play all").performClick()

        assertEquals(ArtistMenuAction.PlayAll, action)
    }

    @Test
    fun tappingShuffle_invokesCallbackWithShuffle() {
        var action: ArtistMenuAction? = null
        setContent(onMenuAction = { action = it })

        composeTestRule.onNodeWithContentDescription("Options for NMIXX").performClick()
        composeTestRule.onNodeWithText("Shuffle").performClick()

        assertEquals(ArtistMenuAction.Shuffle, action)
    }

    @Test
    fun tappingAddToPlaylist_invokesCallbackWithAddToPlaylist() {
        var action: ArtistMenuAction? = null
        setContent(onMenuAction = { action = it })

        composeTestRule.onNodeWithContentDescription("Options for NMIXX").performClick()
        composeTestRule.onNodeWithText("Add to playlist").performClick()

        assertEquals(ArtistMenuAction.AddToPlaylist, action)
    }

    @Test
    fun tappingGoToArtist_invokesCallbackWithGoToArtist() {
        var action: ArtistMenuAction? = null
        setContent(onMenuAction = { action = it })

        composeTestRule.onNodeWithContentDescription("Options for NMIXX").performClick()
        composeTestRule.onNodeWithText("Go to artist").performClick()

        assertEquals(ArtistMenuAction.GoToArtist, action)
    }
}
