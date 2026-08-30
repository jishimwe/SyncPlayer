package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOn
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.ShuffleOn
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import com.jpishimwe.syncplayer.ui.player.rememberNowPlayingSkin
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

private val RowHeight: Dp = 56.dp
private val SmallButtonSize: Dp = 48.dp
private val MediumButtonSize: Dp = 56.dp
private val SmallIconSize: Dp = 24.dp
private val MediumIconSize: Dp = 28.dp
private val PlayIconSize: Dp = 26.dp

private const val DISABLED_ALPHA = 0.38f

/**
 * Five square controls on a flat ground: repeat, previous, play/pause, next, shuffle.
 *
 * Everything that used to hold this row together is gone -- the frosted pill behind it, the inner
 * shadows, the 12dp/16dp/20dp rounded corners, the 1dp white borders, and the pair of
 * counter-rotating diamonds behind play/pause. What separates the controls now is colour and
 * space, which is the same answer the library reached when its own bordered, rounded chrome came
 * off.
 *
 * Play/pause is the only filled block, and playing state is coded four ways so it survives
 * greyscale: the block inverts (light ground, dark glyph) when playing and sits dark when paused;
 * the glyph itself changes; and `NowPlayingStateLabel` writes the state in words beneath the row.
 *
 * This component has exactly one call site (Now Playing). The mini player draws its own transport,
 * so restyling here does not reach it.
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
    val controlsEnabled =
        playbackState != PlaybackState.IDLE && playbackState != PlaybackState.ERROR
    val isPlaying = playbackState == PlaybackState.PLAYING
    val accent = LocalExtendedColorScheme.current.accentColor.color

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(RowHeight)
                .padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlatControl(size = SmallButtonSize, onClick = onToggleRepeat) {
            when (repeatMode) {
                RepeatMode.ALL ->
                    ControlIcon(
                        Icons.Default.RepeatOn,
                        R.string.cd_repeat_all,
                        accent,
                        SmallIconSize,
                    )
                RepeatMode.ONE ->
                    ControlIcon(
                        Icons.Default.RepeatOne,
                        R.string.cd_repeat_one,
                        accent,
                        SmallIconSize,
                    )
                RepeatMode.OFF ->
                    ControlIcon(
                        Icons.Default.Repeat,
                        R.string.cd_repeat_off,
                        skin.muted,
                        SmallIconSize,
                    )
            }
        }

        FlatControl(
            size = MediumButtonSize,
            enabled = controlsEnabled,
            onClick = onSkipToPrevious,
        ) {
            ControlIcon(
                Icons.Default.SkipPrevious,
                R.string.cd_skip_previous,
                skin.title.copy(alpha = if (controlsEnabled) 1f else DISABLED_ALPHA),
                MediumIconSize,
            )
        }

        PlayPauseBlock(
            isPlaying = isPlaying,
            enabled = controlsEnabled,
            skin = skin,
            onClick = onPlayPause,
        )

        FlatControl(size = MediumButtonSize, enabled = controlsEnabled, onClick = onSkipToNext) {
            ControlIcon(
                Icons.Default.SkipNext,
                R.string.cd_skip_next,
                skin.title.copy(alpha = if (controlsEnabled) 1f else DISABLED_ALPHA),
                MediumIconSize,
            )
        }

        FlatControl(size = SmallButtonSize, onClick = onToggleShuffle) {
            if (isShuffleEnabled) {
                ControlIcon(
                    Icons.Default.ShuffleOn,
                    R.string.cd_shuffle_on,
                    accent,
                    SmallIconSize,
                )
            } else {
                ControlIcon(
                    Icons.Default.Shuffle,
                    R.string.cd_shuffle_off,
                    skin.muted,
                    SmallIconSize,
                )
            }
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
                .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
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

/** The one filled block. Inverts when playing; the glyph crossfades on the swap. */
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
                .background(if (isPlaying) skin.title else skin.cell)
                .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                fadeIn(tween(MotionTokens.DURATION_SHORT_4)) togetherWith
                    fadeOut(tween(MotionTokens.DURATION_SHORT_4))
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
                        .copy(alpha = if (enabled) 1f else DISABLED_ALPHA),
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
