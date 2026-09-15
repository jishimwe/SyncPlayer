package com.jpishimwe.syncplayer.ui.widget

import android.annotation.SuppressLint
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
) {
    Column(modifier = GlanceModifier.fillMaxSize()) {
        // Row 1: art + text, sized to the art's own height -- title over artist, up to two lines.
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArt(context, albumArtUri, describes = title)

            Column(modifier = GlanceModifier.defaultWeight().padding(horizontal = 16.dp)) {
                Text(
                    text = title ?: context.getString(R.string.widget_not_playing),
                    style =
                        TextStyle(
                            color = FixedColorProvider(WidgetOnSurface),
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
                                color = FixedColorProvider(WidgetOnSurfaceVariant),
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                            ),
                        maxLines = 1,
                    )
                }
            }
        }

        // Row 2: the transports' own full-width band, only when there is something to control --
        // no Play affordance here yet (Phase 4, blocked on C14), so an empty-state widget just
        // leaves this band blank rather than growing a redraw-only placeholder.
        if (hasContent) {
            Row(
                modifier =
                    GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TallControls(isPlaying)
            }
        }
    }
}

// Same three controls as STANDARD, at the bigger TALL targets (48dp bare / 56dp play), and spread
// across the band the same way -- weighted Spacers, since Glance has no horizontalArrangement. The
// artboard draws this band edge to edge; a centered cluster left the same dead margins the first
// device COMPARE caught at STANDARD. The rating star (Phase 3, blocked on #97) and the fifth slot
// drop into the existing gaps without restructuring the row.
@SuppressLint("RestrictedApi")
@Composable
private fun TallControls(
    isPlaying: Boolean,
    context: Context = LocalContext.current,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ControlButton(
            iconRes = R.drawable.ic_widget_skip_previous,
            contentDescription = context.getString(R.string.cd_skip_previous),
            btnSize = 48.dp,
            iconSize = 26.dp,
            action = actionRunCallback<SkipPreviousCallback>(),
            backgroundRes = R.drawable.widget_control_bg,
            tintColor = WidgetOnSurface,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        ControlButton(
            iconRes = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
            contentDescription =
                if (isPlaying) {
                    context.getString(R.string.cd_pause)
                } else {
                    context.getString(R.string.cd_play)
                },
            btnSize = 56.dp,
            iconSize = 40.dp,
            action = actionRunCallback<PlayPauseCallback>(),
            backgroundRes = R.drawable.widget_play_btn_bg,
            tintColor = WidgetOnSurface,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        ControlButton(
            iconRes = R.drawable.ic_widget_skip_next,
            contentDescription = context.getString(R.string.cd_skip_next),
            btnSize = 48.dp,
            iconSize = 26.dp,
            action = actionRunCallback<SkipNextCallback>(),
            backgroundRes = R.drawable.widget_control_bg,
            tintColor = WidgetOnSurface,
        )
    }
}
