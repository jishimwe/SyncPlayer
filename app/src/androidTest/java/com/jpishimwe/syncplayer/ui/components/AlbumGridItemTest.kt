package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Wave 4 restyled this tile top to bottom (task 24) with zero UI coverage of any kind, and the
 * inverted play/pause icon fixed in `5372bbe` survived in exactly that gap (task 30a).
 *
 * **Not covered, and not fakeable**: the accent name colour and [NowPlayingGlyph]'s badge, both
 * Playing-only signals. Neither is exposed to the semantics tree -- [NowPlayingGlyph] carries no
 * content description by design (the artwork it marks already announces the state) and `Text`
 * colour is not a semantics property. Task 30b proposes a screenshot harness for exactly this gap
 * rather than building one here; see its write-up for why. Asserting on the observable structure
 * below is what a semantics-tree test can honestly do.
 */
class AlbumGridItemTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val album =
        Album(
            id = 1L,
            name = "Fe3O4: FORWARD",
            artist = "NMIXX",
            songCount = 6,
            albumArtUri = null,
        )

    private fun setContent(
        album: Album = this.album,
        playbackState: AlbumPlaybackState = AlbumPlaybackState.Default,
        onClick: () -> Unit = {},
        onPlayClick: () -> Unit = {},
        onAddToQueue: () -> Unit = {},
        onAddToPlaylist: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                AlbumGridItem(
                    album = album,
                    onClick = onClick,
                    onPlayClick = onPlayClick,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    playbackState = playbackState,
                )
            }
        }
    }

    // ── playback state -> the overlay play/pause control (24e) ─────────────────

    @Test
    fun default_playControlOffersPlay() {
        setContent(playbackState = AlbumPlaybackState.Default)
        composeTestRule.onNodeWithContentDescription("Play Fe3O4: FORWARD").assertIsDisplayed()
    }

    @Test
    fun paused_playControlStillOffersPlay() {
        setContent(playbackState = AlbumPlaybackState.Paused)
        composeTestRule.onNodeWithContentDescription("Play Fe3O4: FORWARD").assertIsDisplayed()
    }

    @Test
    fun playing_playControlOffersPause() {
        setContent(playbackState = AlbumPlaybackState.Playing)
        composeTestRule.onNodeWithContentDescription("Pause Fe3O4: FORWARD").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Play Fe3O4: FORWARD").assertDoesNotExist()
    }

    @Test
    fun tappingPlayControl_invokesOnPlayClick() {
        var played = false
        setContent(onPlayClick = { played = true })

        composeTestRule.onNodeWithContentDescription("Play Fe3O4: FORWARD").performClick()

        assertTrue(played)
    }

    // ── tile click ───────────────────────────────────────────────────────────

    @Test
    fun tappingTile_invokesOnClick() {
        var clicked = false
        setContent(onClick = { clicked = true })

        composeTestRule.onNodeWithText("Fe3O4: FORWARD").performClick()

        assertTrue(clicked)
    }

    // ── subtitle: song count plurals (24d) ──────────────────────────────────────
    //
    // R.string.song_separator is " · " in strings.xml, but AAPT collapses its unquoted leading
    // and trailing space into U+00A0 (non-breaking space) at compile time -- the rendered
    // separator is NBSP-dot-NBSP, not space-dot-space. Match the compiled value, not the source.

    @Test
    fun subtitle_pluralisesMultipleSongs() {
        setContent(album = album.copy(songCount = 6))
        composeTestRule.onNodeWithText("NMIXX · 6 songs").assertIsDisplayed()
    }

    @Test
    fun subtitle_readsSingularAtOne() {
        setContent(album = album.copy(songCount = 1))
        composeTestRule.onNodeWithText("NMIXX · 1 song").assertIsDisplayed()
    }

    // ── overflow menu (24j) ──────────────────────────────────────────────────────

    @Test
    fun menuButton_hasOptionsContentDescription() {
        setContent()
        composeTestRule
            .onNodeWithContentDescription("Options for Fe3O4: FORWARD")
            .assertIsDisplayed()
    }

    @Test
    fun menu_hasNoPlayAllItem() {
        // 24j: the menu's own "Play all" duplicated the overlay play button byte-for-byte and
        // was dropped, not merely relabelled.
        setContent()
        composeTestRule.onNodeWithContentDescription("Options for Fe3O4: FORWARD").performClick()
        composeTestRule.onNodeWithText("Play all").assertDoesNotExist()
    }

    @Test
    fun tappingAddToQueue_invokesCallback() {
        var queued = false
        setContent(onAddToQueue = { queued = true })

        composeTestRule.onNodeWithContentDescription("Options for Fe3O4: FORWARD").performClick()
        composeTestRule.onNodeWithText("Add all to queue").performClick()

        assertTrue(queued)
    }

    @Test
    fun tappingAddToPlaylist_invokesCallback() {
        var added = false
        setContent(onAddToPlaylist = { added = true })

        composeTestRule.onNodeWithContentDescription("Options for Fe3O4: FORWARD").performClick()
        composeTestRule.onNodeWithText("Add all to playlist").performClick()

        assertTrue(added)
    }
}
