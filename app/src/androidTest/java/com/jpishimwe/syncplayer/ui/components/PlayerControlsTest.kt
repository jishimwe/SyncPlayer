package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import com.jpishimwe.syncplayer.ui.player.rememberNowPlayingSkin
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * #62: repeat and shuffle were stateful toggles that signalled ON/OFF only through a swapped
 * contentDescription -- no `ToggleableState` for TalkBack. They are now `Modifier.toggleable`
 * nodes. And the disabled transport controls already announce as disabled `Role.Button` nodes
 * (`clickable(enabled = ...)`), not absent ones -- this pins that too.
 *
 * The ON rule drawn under the glyph, and the greyscale tone shift on play/pause, stay invisible
 * to the semantics tree -- a device or scanner check still owns those.
 */
class PlayerControlsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun setControls(
        playbackState: PlaybackState = PlaybackState.PLAYING,
        repeatMode: RepeatMode = RepeatMode.OFF,
        isShuffleEnabled: Boolean = false,
        onToggleRepeat: () -> Unit = {},
        onToggleShuffle: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                PlayerControls(
                    playbackState = playbackState,
                    repeatMode = repeatMode,
                    isShuffleEnabled = isShuffleEnabled,
                    skin = rememberNowPlayingSkin(swatch = null),
                    onPlayPause = {},
                    onSkipToNext = {},
                    onSkipToPrevious = {},
                    onToggleRepeat = onToggleRepeat,
                    onToggleShuffle = onToggleShuffle,
                )
            }
        }
    }

    // ── toggle state is now exposed ────────────────────────────────────────────

    @Test
    fun shuffleOff_exposesToggleableStateOff() {
        setControls(isShuffleEnabled = false)

        composeTestRule
            .onNodeWithContentDescription("Shuffle off")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    ToggleableState.Off,
                ),
            )
    }

    @Test
    fun shuffleOn_exposesToggleableStateOn() {
        setControls(isShuffleEnabled = true)

        composeTestRule
            .onNodeWithContentDescription("Shuffle on")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    ToggleableState.On,
                ),
            )
    }

    @Test
    fun repeatOff_exposesToggleableStateOff() {
        setControls(repeatMode = RepeatMode.OFF)

        composeTestRule
            .onNodeWithContentDescription("Repeat off")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    ToggleableState.Off,
                ),
            )
    }

    @Test
    fun repeatAll_exposesToggleableStateOn() {
        setControls(repeatMode = RepeatMode.ALL)

        composeTestRule
            .onNodeWithContentDescription("Repeat all")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    ToggleableState.On,
                ),
            )
    }

    @Test
    fun repeatOne_exposesToggleableStateOn() {
        setControls(repeatMode = RepeatMode.ONE)

        composeTestRule
            .onNodeWithContentDescription("Repeat one")
            .assert(
                SemanticsMatcher.expectValue(
                    SemanticsProperties.ToggleableState,
                    ToggleableState.On,
                ),
            )
    }

    @Test
    fun togglingShuffle_firesItsCallback() {
        var fired = false
        setControls(isShuffleEnabled = false, onToggleShuffle = { fired = true })

        composeTestRule.onNodeWithContentDescription("Shuffle off").performClick()

        assertTrue(fired)
    }

    // ── disabled transport controls are still button nodes ─────────────────────

    @Test
    fun idlePlayback_disablesSkipNextButStillAnnouncesItAsAButton() {
        setControls(playbackState = PlaybackState.IDLE)

        composeTestRule
            .onNodeWithContentDescription("Skip next")
            .assertIsNotEnabled()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
    }

    @Test
    fun idlePlayback_disablesSkipPreviousButKeepsTheNode() {
        setControls(playbackState = PlaybackState.IDLE)

        composeTestRule
            .onNodeWithContentDescription("Skip previous")
            .assertIsNotEnabled()
    }

    @Test
    fun activePlayback_leavesTransportControlsEnabled() {
        setControls(playbackState = PlaybackState.PLAYING)

        composeTestRule.onNodeWithContentDescription("Skip next").assertIsEnabled()
        composeTestRule.onNodeWithContentDescription("Skip previous").assertIsEnabled()
    }
}
