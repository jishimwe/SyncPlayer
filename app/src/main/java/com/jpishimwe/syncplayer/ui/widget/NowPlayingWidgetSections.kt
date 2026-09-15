package com.jpishimwe.syncplayer.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.size
import androidx.glance.unit.FixedColorProvider
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.onSurfaceDark
import com.jpishimwe.syncplayer.ui.theme.onSurfaceVariantDark

// Primitives shared by the STANDARD (NowPlayingWidgetStandard.kt) and TALL
// (NowPlayingWidgetTall.kt) layouts: the transport button and the album art box. Split out of
// NowPlayingWidget.kt along the composable / sections / helpers seam MiniPlayer.kt uses (issue
// #37); widened into this three-file layout split for Direction E
// (screen-refinement/widget-plan.md) once the single-file version passed 300 lines.

// Semantic tokens, fixed to the dark variants: GlanceTheme's composition tree does not wrap
// SyncPlayerTheme, so LocalExtendedColorScheme can't be read from widget code -- the same
// constraint the comment on BrandAccent in ui/theme/Color.kt describes for non-@Composable call
// sites. The widget's ground is always the dark surfaceContainerHigh (Decision 1), so there is no
// light variant to fall back to.
internal val WidgetOnSurface: Color = onSurfaceDark
internal val WidgetOnSurfaceVariant: Color = onSurfaceVariantDark
internal val WidgetPlaceholderGlyph: Color = onSurfaceVariantDark

// Shared with NowPlayingWidgetUpdater, which pre-decodes art at this exact size off the main
// thread before composition runs -- the composable's cache lookup only hits if the key matches.
// One size for both breakpoints: the plan's TALL prose draws art at 88dp against STANDARD's 86dp
// (rows sized to slightly different artboard heights), but a single 86dp value keeps the
// responsive set to one decode per update rather than two -- see the worktree report for this
// divergence.
internal val WidgetArtSize = 86.dp
private val PlaceholderGlyphSize = 36.dp

/** One transport control: an icon on a square background, sized and tinted by the caller. */
@SuppressLint("RestrictedApi")
@Composable
internal fun ControlButton(
    iconRes: Int,
    contentDescription: String,
    btnSize: Dp,
    iconSize: Dp,
    action: Action,
    backgroundRes: Int,
    tintColor: Color,
) {
    Box(
        modifier =
            GlanceModifier
                .size(btnSize)
                .background(ImageProvider(backgroundRes))
                .clickable(action, rippleOverride = 0),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = contentDescription,
            modifier = GlanceModifier.size(iconSize),
            colorFilter = ColorFilter.tint(FixedColorProvider(tintColor)),
        )
    }
}

/** The cover: full-bleed, square, no radius (Decision 1) -- flush to the widget's leading edge. */
@SuppressLint("RestrictedApi")
@Composable
internal fun AlbumArt(
    context: Context,
    albumArtUri: String?,
    size: Dp = WidgetArtSize,
    describes: String? = null,
) {
    // Decoding is downsampled and cached by NowPlayingWidgetUpdater / WidgetArtCache (#128 / A9) --
    // this lookup is normally a cache hit rather than a fresh full-resolution decode.
    val bitmap =
        albumArtUri?.let {
            WidgetArtCache.getOrDecode(context, it, widgetArtTargetPx(context, size))
        }
    Box(
        modifier =
            GlanceModifier
                .size(size)
                .background(ImageProvider(R.drawable.widget_album_art_clip)),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                provider = ImageProvider(bitmap),
                // cd_album_art is a format string; every other call site passes the album or song
                // name and this one did not, so the widget's art node announced the literal
                // "Album art for %1$s" (widget-plan.md, W7).
                contentDescription = context.getString(R.string.cd_album_art, describes.orEmpty()),
                modifier = GlanceModifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Image(
                provider = ImageProvider(R.drawable.album_default_foreground),
                contentDescription = context.getString(R.string.cd_no_album_art),
                modifier = GlanceModifier.size(PlaceholderGlyphSize),
                colorFilter = ColorFilter.tint(FixedColorProvider(WidgetPlaceholderGlyph)),
            )
        }
    }
}
