package com.jpishimwe.syncplayer.ui.widget

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import com.jpishimwe.syncplayer.ui.player.CELL_SCALE
import com.jpishimwe.syncplayer.ui.player.MUTED_LIFT
import com.jpishimwe.syncplayer.ui.player.MUTED_WARMTH
import com.jpishimwe.syncplayer.ui.player.PANEL_SCALE
import com.jpishimwe.syncplayer.ui.player.SECONDARY_WARMTH
import com.jpishimwe.syncplayer.ui.player.scaled
import com.jpishimwe.syncplayer.ui.theme.onSurfaceDark
import com.jpishimwe.syncplayer.ui.theme.onSurfaceVariantDark
import com.jpishimwe.syncplayer.ui.theme.outlineDark
import com.jpishimwe.syncplayer.ui.theme.surfaceContainerDark
import com.jpishimwe.syncplayer.ui.theme.surfaceContainerHighestDark

// The widget's colour derivation, split out of NowPlayingWidgetSections.kt (issue #37 seam) when
// the round-2 sampled ground pushed that file against the 300-line cap. Pure data and one pure
// function: no composables, no Glance, so it is reachable from a JVM unit test.

/**
 * Every colour the widget paints, in the two modes `NowPlayingSkin` already defines for Now
 * Playing: derived from the cover's own swatch, or -- with no swatch -- the theme's neutral
 * surfaces.
 *
 * The recipe is not a copy. `PANEL_SCALE`, `CELL_SCALE`, `MUTED_LIFT`, `MUTED_WARMTH` and
 * `SECONDARY_WARMTH` are imported from `NowPlayingSkin.kt`, which is why they were promoted out of
 * `private` -- the widget and Now Playing must not drift apart for the same track.
 *
 * Plain data, not a `@Composable`: `rememberNowPlayingSkin` reads `MaterialTheme` and animates
 * between tracks, and neither is available or wanted here. A widget update is a discrete redraw,
 * and `GlanceTheme` does not wrap `SyncPlayerTheme` anyway (see the token comment above).
 */
internal data class WidgetSkin(
    val panel: Color,
    val title: Color,
    val secondary: Color,
    val muted: Color,
    val artBox: Color,
)

/**
 * Builds the skin from [swatchArgb] -- the int `WidgetArtCache.swatchOf` quantized off the main
 * thread and the updater stored, never quantized here.
 *
 * A null swatch is not an error state and not only the nothing-playing state: it also covers a
 * track that IS playing whose cover Palette found nothing usable in. All three land on the same
 * neutral surfaces, which is what the day-one artboard drew, to the byte.
 */
internal fun widgetSkin(swatchArgb: Int?): WidgetSkin {
    if (swatchArgb == null) {
        return WidgetSkin(
            panel = surfaceContainerDark,
            title = onSurfaceDark,
            secondary = onSurfaceVariantDark,
            muted = outlineDark,
            artBox = surfaceContainerHighestDark,
        )
    }
    val swatch = Color(swatchArgb)
    val panel = swatch.scaled(PANEL_SCALE)
    return WidgetSkin(
        panel = panel,
        title = onSurfaceDark,
        secondary = lerp(onSurfaceDark, swatch, SECONDARY_WARMTH),
        muted = lerp(lerp(panel, onSurfaceDark, MUTED_LIFT), swatch, MUTED_WARMTH),
        artBox = swatch.scaled(CELL_SCALE),
    )
}
