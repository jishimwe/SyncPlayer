package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.IconSize

/**
 * A 48dp tap target holding a fixed [IconSize.lg] (32dp) [NowPlayingScrim] circle around a
 * fixed [IconSize.sm] (20dp) icon, centred.
 *
 * `AlbumGridItem` and `ArtistItem` each built this stack twice, and not quite identically --
 * task 24h found the icon sizes (20dp vs 16dp) were never a considered choice, just the smaller
 * of two values nobody had compared. Extracted with the 32dp scrim and 20dp icon both fixed, so
 * every overlay control on a grid tile now reads as one control, not several near-misses.
 *
 * Both icons are always [MaterialTheme.colorScheme.onSurfaceVariant] -- the accent is reserved
 * for the row/tile title alone (tasks 24g, 25f), so tint is not a parameter here.
 *
 * Clipped to a circle before its own default ripple is attached (task 29a/29b), so every
 * overlay control on both grids gets one bounded, circular tap indication instead of none --
 * this component was the reason all four former call sites carried no press feedback at all.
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
                .clip(CircleShape)
                .clickable(onClick = onClick)
                .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier =
                Modifier
                    .size(IconSize.lg)
                    .background(NowPlayingScrim, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(IconSize.sm),
            )
        }
    }
}
