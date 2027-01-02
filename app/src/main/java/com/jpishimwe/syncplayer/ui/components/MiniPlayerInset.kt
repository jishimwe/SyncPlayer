package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalLayoutDirection

/**
 * These insets of a `Scaffold`, with [rememberMiniPlayerInset] at the bottom. The sides are kept: in
 * landscape the navigation bar or a cutout can be there.
 */
@Composable
fun PaddingValues.clearOfMiniPlayer(isPlayerVisible: Boolean): PaddingValues {
    val direction = LocalLayoutDirection.current
    return PaddingValues(
        start = calculateStartPadding(direction),
        top = calculateTopPadding(),
        end = calculateEndPadding(direction),
        bottom = rememberMiniPlayerInset(isPlayerVisible),
    )
}
