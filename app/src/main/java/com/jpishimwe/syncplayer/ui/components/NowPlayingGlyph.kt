package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme

/** Scrim behind [NowPlayingGlyph]. Matches the overlay buttons in `AlbumItem`. */
internal val NowPlayingScrim = Color.Black.copy(alpha = 0.45f)

/**
 * Marks the artwork of the item that is currently playing.
 *
 * One of the four ways the playing state is coded — weight, colour, this glyph, and the
 * words "now playing" — so it has to survive greyscale and colour blindness on its own.
 * That is why it is a shape on a scrim rather than a tint of the artwork.
 *
 * Fills its parent, so give the parent the artwork's size. Carries no content
 * description: the artwork it covers already announces "Now playing".
 */
@Composable
internal fun NowPlayingGlyph(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.fillMaxSize().background(NowPlayingScrim),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.GraphicEq,
            contentDescription = null,
            tint = LocalExtendedColorScheme.current.accentColor.color,
            modifier = Modifier.size(IconSize.sm),
        )
    }
}
