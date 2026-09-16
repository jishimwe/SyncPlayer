package com.jpishimwe.syncplayer.ui.widget

import android.annotation.SuppressLint
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontFamily
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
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

// Shared with NowPlayingWidgetUpdater, which pre-decodes at BOTH sizes off the main thread before
// composition runs -- the composable's cache lookup only hits if the key matches, and Glance
// composes every declared size, so a cold TALL decode would land on the composition thread.
//
// STANDARD stays 86dp inside an 81.14dp box, which is NOT square, and that is deliberate (COMPARE
// pass 3): matching the box height exactly would mean guessing each host's padding. The round-2
// canvas draws it square and records the disagreement rather than settling it here.
//
// TALL grows the cover to fill the band instead of leaving the void down the middle that W11
// caught the moment that breakpoint first rendered. 170dp is the declared TALL threshold, used as
// the width while the height fills -- so the cover tracks the box on any host, and the only thing
// guessed is a ~4% horizontal crop rather than a strip of dead ground.
internal val StandardArtSize = 86.dp
internal val TallArtSize = 170.dp
private val PlaceholderGlyphSize = 36.dp

/**
 * One transport control: a [btnSize] tap target wrapped around [iconSize] of glyph.
 *
 * [blockColor] fills a [blockSize] square behind the glyph -- the mini player's own pairing
 * (`ControlSize` 40dp of drawn control inside `ControlTouchSize` 48dp, `MiniPlayerSections.kt`).
 * Null leaves a bare glyph, which is what previous/next use.
 *
 * The filled block is NOT the treatment COMPARE pass 1 overturned: that was the ACCENT, under the
 * standing "accent never on player chrome" rule. This is onSurface, and the mini player ships it
 * today for a recorded reason -- a block that empties out reads as disabled. The weight question
 * pass 1 raised is still open, and this is a colour swap away from bare if COMPARE says so.
 */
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
    blockSize: Dp = 40.dp,
    blockColor: Color? = null,
) {
    Box(
        modifier =
            GlanceModifier
                .size(btnSize)
                .background(ImageProvider(backgroundRes))
                .clickable(action, rippleOverride = 0),
        contentAlignment = Alignment.Center,
    ) {
        if (blockColor == null) {
            ControlGlyph(iconRes, contentDescription, iconSize, tintColor)
        } else {
            Box(
                modifier = GlanceModifier.size(blockSize).background(blockColor),
                contentAlignment = Alignment.Center,
            ) {
                ControlGlyph(iconRes, contentDescription, iconSize, tintColor)
            }
        }
    }
}

@SuppressLint("RestrictedApi")
@Composable
private fun ControlGlyph(
    iconRes: Int,
    contentDescription: String,
    iconSize: Dp,
    tintColor: Color,
) {
    Image(
        provider = ImageProvider(iconRes),
        contentDescription = contentDescription,
        modifier = GlanceModifier.size(iconSize),
        colorFilter = ColorFilter.tint(FixedColorProvider(tintColor)),
    )
}

/**
 * The cover: full-bleed, flush to the widget's leading edge, no radius.
 *
 * [fillHeight] is the TALL case: the box takes [size] as its WIDTH and fills the band's height,
 * so the cover grows with the widget instead of leaving W11's void beneath it, without this code
 * having to know what the host padded the box down to.
 */
@SuppressLint("RestrictedApi")
@Composable
internal fun AlbumArt(
    context: Context,
    albumArtUri: String?,
    skin: WidgetSkin,
    size: Dp = StandardArtSize,
    fillHeight: Boolean = false,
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
            if (fillHeight) {
                GlanceModifier.fillMaxHeight().width(size).background(skin.artBox)
            } else {
                GlanceModifier.size(size).background(skin.artBox)
            },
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
                colorFilter = ColorFilter.tint(FixedColorProvider(skin.muted)),
            )
        }
    }
}

/**
 * What plays next -- the same band, the same words and the same type as the mini player
 * (`MiniPlayerNextBand`): a `MetaLabelSmall`-register label at 10sp monospace over or beside the
 * title at 13sp.
 *
 * [inline] puts the label beside the title, which is what the mini player does and what TALL has
 * room for at 194dp. STANDARD stacks instead: inline there leaves ~83dp for the title, about 13
 * characters, which is too narrow to be worth showing.
 *
 * Glance `TextStyle` has `fontFamily` but no letterSpacing, so `metaLabel`'s 0.13em tracking
 * cannot carry here. The monospace face does.
 */
@Composable
internal fun NextBand(
    context: Context,
    nextTitle: String,
    skin: WidgetSkin,
    inline: Boolean,
    modifier: GlanceModifier = GlanceModifier,
) {
    val label = context.getString(R.string.mini_player_next)
    val labelStyle =
        TextStyle(
            color = FixedColorProvider(skin.muted),
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            fontSize = 10.sp,
        )
    val titleStyle =
        TextStyle(
            color = FixedColorProvider(skin.secondary),
            fontWeight = FontWeight.Normal,
            fontSize = 13.sp,
        )
    if (inline) {
        Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
            Text(text = label, style = labelStyle, maxLines = 1)
            Text(
                text = nextTitle,
                style = titleStyle,
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight().padding(start = 8.dp),
            )
        }
    } else {
        Column(modifier = modifier) {
            Text(text = label, style = labelStyle, maxLines = 1)
            Text(text = nextTitle, style = titleStyle, maxLines = 1)
        }
    }
}
