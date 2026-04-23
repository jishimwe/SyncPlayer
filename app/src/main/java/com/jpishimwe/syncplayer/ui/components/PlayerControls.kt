package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.effect.frostedGlass2
import com.jpishimwe.syncplayer.ui.effect.innerShadow
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.myFrostedGlassSurface
import com.jpishimwe.syncplayer.ui.theme.tertiaryContainerDark

// --- Shape constants ---
private val PillShape = RoundedCornerShape(20.dp)
private val ButtonShape = RoundedCornerShape(12.dp)
private val PlayButtonShape = RoundedCornerShape(16.dp)

// --- Size constants ---
private val PillHeight = 56.dp
private val PillHeight2 = 72.dp + 24.dp
private val SmallButtonSize = 48.dp // repeat, shuffle
private val MediumButtonSize = 56.dp // prev, next — overflows pill
private val PlayButtonSize = 72.dp // play — largest, overflows pill

// --- Glass fills ---
private val GlassFill = myFrostedGlassSurface.copy(alpha = 0.95f)
private val GlassFillLight = tertiaryContainerDark.copy(alpha = 0.45f)
private val BorderColor = Color.White.copy(alpha = 0.12f)

@Composable
fun PlayerControls(
    playbackState: PlaybackState,
    repeatMode: RepeatMode,
    isShuffleEnabled: Boolean,
    onPlayPause: () -> Unit,
    onSkipToNext: () -> Unit,
    onSkipToPrevious: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val controlsEnabled =
        playbackState != PlaybackState.IDLE && playbackState != PlaybackState.ERROR
    val disabledAlpha = 0.38f

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        // Layer 0 — Background pill (shorter than the buttons)
//        val topShadowColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .4f)
//        val bottomShadowColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .8f)
        val topShadowColor = Color(0xFF2E292C).copy(alpha = 0.9f)
        val bottomShadowColor = Color(0xFF000000).copy(alpha = 0.75f)
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(PillHeight2)
                    .clip(PillShape)
                    .frostedGlass2(
                        tintColor = GlassFillLight,
                        blurRadius = 1.dp,
                        cornerRadius = 24.dp,
                        borderAlpha = .55f,
                    ).innerShadow(
                        shape = PillShape,
                        color = bottomShadowColor,
                        blur = 4.dp,
                        offsetX = (-2).dp,
                        offsetY = (-2).dp,
                        spread = 0.dp,
                    ).innerShadow(
                        shape = PillShape,
                        color = topShadowColor,
                        blur = 4.dp,
                        offsetX = (2).dp,
                        offsetY = (2).dp,
                        spread = 0.dp,
                    ),
//                    .background(GlassFillLight),
        )

        // Layer 1 — Buttons row (overflows the pill vertically)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Repeat — small, no border, glass bg
            GlassButton(
                size = SmallButtonSize,
                showBorder = false,
                onClick = onToggleRepeat,
            ) {
                when (repeatMode) {
                    RepeatMode.ALL -> {
                        Icon(
                            Icons.Default.RepeatOn,
                            contentDescription = "Repeat all",
                            tint = LocalExtendedColorScheme.current.accentColor.color,
                        )
                    }

                    RepeatMode.ONE -> {
                        Icon(
                            Icons.Default.RepeatOne,
                            contentDescription = "Repeat one",
                            tint = LocalExtendedColorScheme.current.accentColor.color,
                        )
                    }

                    RepeatMode.OFF -> {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = "Repeat off",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Skip previous — medium, bordered, glass bg
            GlassButton(
                size = MediumButtonSize,
                showBorder = true,
                enabled = controlsEnabled,
                onClick = onSkipToPrevious,
            ) {
                Icon(
                    imageVector = Icons.Default.SkipPrevious,
                    contentDescription = "Skip previous",
                    modifier = Modifier.size(48.dp),
                    tint =
                        MaterialTheme.colorScheme.onSurface.copy(
                            alpha = if (controlsEnabled) 1f else disabledAlpha,
                        ),
                )
            }

            // Play/Pause — diamond shape with shadow layers
            DiamondPlayButton(
                isPlaying = playbackState == PlaybackState.PLAYING,
                enabled = controlsEnabled,
                onClick = onPlayPause,
            )

            // Skip next — medium, bordered, glass bg
            GlassButton(
                size = MediumButtonSize,
                showBorder = true,
                enabled = controlsEnabled,
                onClick = onSkipToNext,
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = "Skip next",
                    modifier = Modifier.size(48.dp),
                    tint =
                        MaterialTheme.colorScheme.onSurface.copy(
                            alpha = if (controlsEnabled) 1f else disabledAlpha,
                        ),
                )
            }

            // Shuffle — small, no border, glass bg
            GlassButton(
                size = SmallButtonSize,
                showBorder = false,
                onClick = onToggleShuffle,
            ) {
                if (isShuffleEnabled) {
                    Icon(
                        Icons.Default.ShuffleOn,
                        contentDescription = "Shuffle on",
                        tint = LocalExtendedColorScheme.current.accentColor.color,
                    )
                } else {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = "Shuffle off",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/**
 * Rounded-square button with glass fill and optional border.
 * Used for repeat/shuffle (no border) and prev/next (with border).
 */
@Composable
private fun GlassButton(
    size: Dp,
    showBorder: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier =
            Modifier
                .size(size)
                .clip(ButtonShape)
                .background(GlassFill)
                .then(
                    if (enabled) {
                        Modifier.clickable(onClick = onClick)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(size)
                    .clip(ButtonShape)
                    .border(1.dp, BorderColor, ButtonShape),
//                    .frostedGlass2(
//                        tintColor = GlassFill,
//                        tintAlpha = 1f,
//                        blurRadius = 1.dp,
//                        cornerRadius = 12.dp,
//                        borderAlpha = 0.3f,
//                    ),
        )
        // Border as overlay so it draws on top of background, not under content
        if (showBorder) {
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .border(1.dp, BorderColor, ButtonShape),
            )
        }
        content()
    }
}

/**
 * Play/Pause button: two imbricated rounded squares rotated 45°.
 *
 * Back layer:  rotated 45°, slightly larger, lower opacity — ghost effect
 * Front layer: rotated 45°, drop shadow, higher opacity — main button
 * Icon:        NOT rotated (counter-rotated -45° to stay upright)
 */
@Composable
private fun DiamondPlayButton(
    isPlaying: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    // Counter-rotating diamonds: back sweeps CCW through negative angles,
    // front sweeps CW past 45°. End angles are visually equivalent to the
    // original 0°/45° pair (rounded square has 4-fold symmetry), so the
    // two layers never share the same orientation mid-animation.
    val backRotation by animateFloatAsState(
        targetValue = if (isPlaying) 0f else -45f,
        animationSpec = MotionTokens.PlayPauseToggle,
        label = "backDiamondRotation",
    )
    val frontRotation by animateFloatAsState(
        targetValue = if (isPlaying) 45f else 90f,
        animationSpec = MotionTokens.PlayPauseToggle,
        label = "frontDiamondRotation",
    )

    Box(
        modifier =
            Modifier
                .size(PlayButtonSize)
                .then(
                    if (enabled) {
                        Modifier.clickable(onClick = onClick)
                    } else {
                        Modifier
                    },
                ),
        contentAlignment = Alignment.Center,
    ) {
        // Back layer — ghost diamond (larger, lower alpha)
        Box(
            modifier =
                Modifier
                    .size(PlayButtonSize)
                    .rotate(backRotation)
                    .clip(PlayButtonShape)
                    .background(GlassFill.copy(alpha = 0.3f)),
        )

        // Front layer — main diamond with drop shadow
        Box(
            modifier =
                Modifier
                    .size(PlayButtonSize)
                    .rotate(frontRotation)
                    .shadow(
                        elevation = 8.dp,
                        shape = PlayButtonShape,
                        ambientColor = Color.Black.copy(alpha = 0.4f),
                        spotColor = Color.Black.copy(alpha = 0.4f),
                    ).clip(PlayButtonShape)
                    .background(GlassFill)
                    .frostedGlass2(
                        tintColor = GlassFill,
                        tintAlpha = .51f,
                        blurRadius = 1.dp,
                        cornerRadius = 16.dp,
                        borderAlpha = 0f,
                    ),
        )

        // Icon — stays upright (not rotated); crossfades on play/pause swap.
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
                contentDescription = if (playing) "Pause" else "Play",
                modifier = Modifier.size((80).dp),
                tint =
                    MaterialTheme.colorScheme.onSurface.copy(
                        alpha = if (enabled) 1f else 0.38f,
                    ),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun PlayerControlsIdlePreview() {
    SyncPlayerTheme(darkTheme = true) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(vertical = 24.dp),
        ) {
            PlayerControls(
                playbackState = PlaybackState.IDLE,
                repeatMode = RepeatMode.OFF,
                isShuffleEnabled = false,
                onPlayPause = {},
                onSkipToNext = {},
                onSkipToPrevious = {},
                onToggleRepeat = {},
                onToggleShuffle = {},
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun PlayerControlsPlayingPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(vertical = 24.dp),
        ) {
            PlayerControls(
                playbackState = PlaybackState.PLAYING,
                repeatMode = RepeatMode.ALL,
                isShuffleEnabled = true,
                onPlayPause = {},
                onSkipToNext = {},
                onSkipToPrevious = {},
                onToggleRepeat = {},
                onToggleShuffle = {},
            )
        }
    }
}
