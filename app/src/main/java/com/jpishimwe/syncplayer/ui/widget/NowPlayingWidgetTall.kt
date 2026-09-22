package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.FixedColorProvider
import com.jpishimwe.syncplayer.R

// The TALL (4x2) layout, Direction E "the stack" (screen-refinement/widget-plan.md phase 2): the
// same family rule as STANDARD -- the cover hugs the leading edge and the top -- but the transports
// get their own full-width band instead of sharing a row with the text. Split out alongside
// NowPlayingWidgetStandard.kt (issue #37 seam) so neither file grows past the 300-line cap.
//
// The real box is 177.71dp, not the 188.57dp dumpsys advertises (COMPARE pass 3). This layout had
// never rendered at any placement until that pass: it was declared at 188dp, which no host could
// ever select. See the size-set comment in NowPlayingWidget.kt.
//
// TALL is where title and artist STAY STACKED, in their own colours. STANDARD joins them into one
// line because 81.14dp cannot hold two text lines and a 48dp transport row; here there is room for
// both, so the responsive set earns its second entry rather than just redrawing the same anatomy
// bigger.

@Composable
internal fun TallContent(
    context: Context,
    title: String?,
    artist: String?,
    isPlaying: Boolean,
    hasContent: Boolean,
    albumArtUri: String?,
    nextTitle: String?,
    skin: WidgetSkin,
) {
    Row(modifier = GlanceModifier.fillMaxSize()) {
        // The cover GROWS with the widget -- full height, TallArtSize wide -- instead of staying at
        // the STANDARD size and leaving the void down the middle that W11 caught the moment this
        // breakpoint first rendered. It is a leading-edge column now rather than the top of a
        // stack, which is what lets the text and the transports share the height beside it.
        AlbumArt(
            context,
            albumArtUri,
            skin,
            size = TallArtSize,
            fillHeight = true,
            describes = title,
        )

        Column(
            modifier =
                GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // TALL is where title and artist STAY STACKED, in their own colours. STANDARD joins
            // them because 81.14dp cannot hold two text lines and a 48dp transport row; here there
            // is room. Stacking is safe at this breakpoint and is not a relapse into W3 -- that was
            // two Texts competing for width inside ONE row, and these are separate rows that each
            // ellipsize on their own.
            Text(
                text = title ?: context.getString(R.string.widget_not_playing),
                style =
                    TextStyle(
                        color = FixedColorProvider(skin.title),
                        fontWeight = FontWeight.Medium,
                        fontSize = 17.sp,
                    ),
                maxLines = 2,
            )
            if (artist != null) {
                Spacer(modifier = GlanceModifier.height(4.dp))
                Text(
                    text = artist,
                    style =
                        TextStyle(
                            color = FixedColorProvider(skin.secondary),
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                        ),
                    maxLines = 1,
                )
            }

            // INLINE here, stacked at STANDARD, for one reason: this column is ~194dp, which fits
            // the label beside the title the way MiniPlayerNextBand draws it. STANDARD's row leaves
            // ~121dp, where inline would give the title about 13 characters.
            // TWO weighted Spacers, not one -- MainTall.dc.html lays this column out with
            // justify-content: space-between over THREE children (title+artist, NEXT, transports),
            // which splits the slack evenly. A single trailing weight instead dumps all of it into
            // one gap: COMPARE pass 5 measured 7.4dp / 13.4dp / 48.3dp on device, so the band read
            // as a void with the transports pinned to the bottom edge. Even weights give ~24dp on
            // either side of the NEXT band, which is what the drawing shows.
            if (nextTitle != null) {
                Spacer(modifier = GlanceModifier.defaultWeight())
                NextBand(context, nextTitle, skin, inline = true)
            }

            Spacer(modifier = GlanceModifier.defaultWeight())

            if (hasContent) {
                TallTransports(isPlaying, skin)
            } else {
                TallEmptyAction(skin)
            }
        }
    }
}

// Call the shared Transports with TransportSpacing.Between: TALL's transports own their own
// full-width band and spread with weighted spacers between buttons only, flush to both edges.
@Composable
private fun TallTransports(
    isPlaying: Boolean,
    skin: WidgetSkin,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Transports(isPlaying, skin, spacing = TransportSpacing.Between)
    }
}

// One Play, CENTRED -- where play/pause sits in the spread band above. The empty state keeps the
// populated layout's positions and removes elements from it, rather than being a layout of its own:
// at STANDARD the three cluster trailing, so the lone Play is trailing; here they spread, so it
// stays in the middle. Same rule, different row.
@Composable
private fun TallEmptyAction(
    skin: WidgetSkin,
    context: Context = LocalContext.current,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(
            iconRes = R.drawable.ic_widget_play,
            contentDescription = context.getString(R.string.cd_play),
            btnSize = 48.dp,
            iconSize = 24.dp,
            action = actionRunCallback<PlayPauseCallback>(),
            backgroundRes = R.drawable.widget_play_btn_bg,
            tintColor = skin.panel,
            blockColor = skin.title,
        )
    }
}
