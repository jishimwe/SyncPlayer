package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.AppShapes
import com.jpishimwe.syncplayer.ui.theme.IconSize

/** Scrim behind an overlay glyph. Darker than [NowPlayingScrim] so a white glyph clears bright art. */
private val OverlayScrim = Color.Black.copy(alpha = 0.55f)

/**
 * A 48dp tap target holding a fixed [IconSize.lg] (32dp) [OverlayScrim] square around a
 * fixed [IconSize.sm] (20dp) icon, centred.
 *
 * `AlbumGridItem` and `ArtistItem` each built this stack twice, and not quite identically --
 * task 24h found the icon sizes (20dp vs 16dp) were never a considered choice, just the smaller
 * of two values nobody had compared. Extracted with the 32dp scrim and 20dp icon both fixed, so
 * every overlay control on a grid tile now reads as one control, not several near-misses.
 *
 * The glyph is white -- an overlay control sits on unpredictable artwork, so it does not borrow
 * a theme ink that only has contrast against a theme surface. The accent stays reserved for the
 * tile title (tasks 24g, 25f), so tint is not a parameter here.
 *
 * Clipped to a rectangle before its own default ripple is attached (task 29a/29b), so every
 * overlay control on both grids gets one bounded, square tap indication instead of none.
 */
@Composable
internal fun OverlayIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(48.dp)
                .clip(AppShapes.none)
                .clickable(onClick = onClick)
                .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(IconSize.lg)
                    .background(OverlayScrim, AppShapes.none),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(IconSize.sm),
            )
        }
    }
}
