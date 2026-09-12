package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import com.jpishimwe.syncplayer.ui.player.allowsPlayPause
import com.jpishimwe.syncplayer.ui.player.allowsSkip
import com.jpishimwe.syncplayer.ui.player.rememberNowPlayingSkin
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

private val RowHeight: Dp = 56.dp
private val SmallButtonSize: Dp = TouchTarget
private val MediumButtonSize: Dp = 56.dp
private val SmallIconSize: Dp = 24.dp
private val MediumIconSize: Dp = 28.dp
private val PlayIconSize: Dp = 26.dp

/** The ON rule under repeat and shuffle: 24dp wide, 2dp thick, 6dp off the bottom of the target. */
private val ToggleRuleWidth: Dp = 24.dp
private val ToggleRuleThickness: Dp = 2.dp
private val ToggleRuleInset: Dp = 6.dp

/**
 * Five square controls on a flat ground: repeat, previous, play/pause, next, shuffle.
 *
 * Everything that used to hold this row together is gone -- the frosted pill, the inner shadows,
 * the 12dp/16dp/20dp rounded corners, the 1dp white borders, and the counter-rotating diamonds
 * behind play/pause. What separates the controls now is colour and space.
 *
 * Play/pause is the only filled block, and playing state is coded four ways so it survives
 * greyscale: the glyph changes, the block's tone changes, and `NowPlayingStateLabel` writes the
 * state in words and at a different weight.
 *
 * Repeat and shuffle mark ON with a hard rule under the glyph, the same underline the library uses
 * for an active pivot. `Icons.Default.ShuffleOn` and `Icons.Default.RepeatOn` are deliberately
 * unused: each ships its own filled rounded container, which put the one shape and the one accent
 * this screen does not have back into the transport row.
 *
 * One call site (Now Playing). The mini player draws its own transport, so this does not reach it.
 */
@Composable
fun PlayerControls(
    playbackState: PlaybackState,
    repeatMode: RepeatMode,
    isShuffleEnabled: Boolean,
    skin: NowPlayingSkin,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The two are not the same flag: an errored track keeps its queue, so the skips stay live
    // while play/pause goes dead. See allowsSkip / allowsPlayPause for why.
    val skipEnabled = playbackState.allowsSkip
    val playEnabled = playbackState.allowsPlayPause
    val isPlaying = playbackState == PlaybackState.PLAYING

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(RowHeight)
                .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ToggleControl(
            icon =
                if (repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
            contentDescriptionRes =
                when (repeatMode) {
                    RepeatMode.ALL -> R.string.cd_repeat_all
                    RepeatMode.ONE -> R.string.cd_repeat_one
                    RepeatMode.OFF -> R.string.cd_repeat_off
                },
            isOn = repeatMode != RepeatMode.OFF,
            skin = skin,
            onClick = onToggleRepeat,
        )

        FlatControl(
            size = MediumButtonSize,
            enabled = skipEnabled,
            onClick = onSkipToPrevious,
        ) {
            ControlIcon(
                Icons.Default.SkipPrevious,
                R.string.cd_skip_previous,
                skin.title.copy(alpha = if (skipEnabled) 1f else Opacity.disabled),
                MediumIconSize,
            )
        }

        PlayPauseBlock(
            isPlaying = isPlaying,
            enabled = playEnabled,
            skin = skin,
            onClick = onPlayPause,
        )

        FlatControl(size = MediumButtonSize, enabled = skipEnabled, onClick = onSkipToNext) {
            ControlIcon(
                Icons.Default.SkipNext,
                R.string.cd_skip_next,
                skin.title.copy(alpha = if (skipEnabled) 1f else Opacity.disabled),
                MediumIconSize,
            )
        }

        ToggleControl(
            icon = Icons.Default.Shuffle,
            contentDescriptionRes =
                if (isShuffleEnabled) R.string.cd_shuffle_on else R.string.cd_shuffle_off,
            isOn = isShuffleEnabled,
            skin = skin,
            onClick = onToggleShuffle,
        )
    }
}

/** ON is a rule under the glyph, so the glyph stays put and nothing in the row moves on a tap. */
@Composable
private fun ToggleControl(
    icon: ImageVector,
    contentDescriptionRes: Int,
    isOn: Boolean,
    skin: NowPlayingSkin,
    onClick: () -> Unit,
) {
    Box(
        // A stateful toggle: TalkBack needs the ToggleableState, not just a swapped
        // contentDescription. The description still names which control it is (A11Y, #62).
        modifier =
            Modifier
                .size(SmallButtonSize)
                .toggleable(
                    value = isOn,
                    role = Role.Switch,
                    onValueChange = { onClick() },
                ),
        contentAlignment = Alignment.Center,
    ) {
        ControlIcon(
            icon,
            contentDescriptionRes,
            if (isOn) skin.title else skin.muted,
            SmallIconSize,
        )
        if (isOn) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = ToggleRuleInset)
                        .width(ToggleRuleWidth)
                        .height(ToggleRuleThickness)
                        .background(skin.title),
            )
        }
    }
}

/** A square tap target with no ground and no border. Separation is space, not chrome. */
@Composable
private fun FlatControl(
    size: Dp,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(size)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun ControlIcon(
    icon: ImageVector,
    contentDescriptionRes: Int,
    tint: Color,
    size: Dp,
) {
    Icon(
        imageVector = icon,
        contentDescription = stringResource(contentDescriptionRes),
        modifier = Modifier.size(size),
        tint = tint,
    )
}

/**
 * The one filled block. Inverts when playing; the glyph crossfades on the swap.
 *
 * Paused is [NowPlayingSkin.pausedBlock], not the rating cell's ground. `cell` sits one container
 * rung above the panel, which looked like a block in the mockup and read as a hole on the device.
 */
@Composable
private fun PlayPauseBlock(
    isPlaying: Boolean,
    enabled: Boolean,
    skin: NowPlayingSkin,
    onClick: () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(MediumButtonSize)
                .background(if (isPlaying) skin.title else skin.pausedBlock)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                fadeIn(MotionTokens.PlayPauseToggle) togetherWith
                    fadeOut(MotionTokens.PlayPauseToggle)
            },
            label = "playPauseIcon",
        ) { playing ->
            Icon(
                imageVector = if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription =
                    stringResource(if (playing) R.string.cd_pause else R.string.cd_play),
                modifier = Modifier.size(PlayIconSize),
                tint =
                    (if (playing) skin.panel else skin.title)
                        .copy(alpha = if (enabled) 1f else Opacity.disabled),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF241B14)
@Composable
private fun PlayerControlsPlayingPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlayerControls(
            playbackState = PlaybackState.PLAYING,
            repeatMode = RepeatMode.ALL,
            isShuffleEnabled = true,
            skin = rememberNowPlayingSkin(swatch = null),
            onPlayPause = {},
            onSkipToNext = {},
            onSkipToPrevious = {},
            onToggleRepeat = {},
            onToggleShuffle = {},
        )
    }
}

/** The skips stay live and only the play block greys out -- the exit off a broken file. */
@Preview(showBackground = true, backgroundColor = 0xFF1C1B1B)
@Composable
private fun PlayerControlsErrorPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlayerControls(
            playbackState = PlaybackState.ERROR,
            repeatMode = RepeatMode.OFF,
            isShuffleEnabled = false,
            skin = rememberNowPlayingSkin(swatch = null),
            onPlayPause = {},
            onSkipToNext = {},
            onSkipToPrevious = {},
            onToggleRepeat = {},
            onToggleShuffle = {},
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF1C1B1B)
@Composable
private fun PlayerControlsPausedPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlayerControls(
            playbackState = PlaybackState.PAUSED,
            repeatMode = RepeatMode.OFF,
            isShuffleEnabled = false,
            skin = rememberNowPlayingSkin(swatch = null),
            onPlayPause = {},
            onSkipToNext = {},
            onSkipToPrevious = {},
            onToggleRepeat = {},
            onToggleShuffle = {},
        )
    }
}
