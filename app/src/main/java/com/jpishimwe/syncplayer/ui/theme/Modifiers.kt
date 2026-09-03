package com.jpishimwe.syncplayer.ui.theme

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

/**
 * A click target with no ripple and no indication — used by the pivot header and the seam-header
 * facet labels, where the press feedback is the label's own weight/colour animation.
 *
 * Written as a `@Composable` `Modifier` factory rather than `composed {}` (the discouraged form):
 * `clickable` with `indication = null` and a `remember`ed [MutableInteractionSource] is the
 * standard replacement.
 */
@Composable
fun Modifier.noRippleClickable(onClick: () -> Unit): Modifier =
    this.clickable(
        interactionSource = remember { MutableInteractionSource() },
        indication = null,
        onClick = onClick,
    )
