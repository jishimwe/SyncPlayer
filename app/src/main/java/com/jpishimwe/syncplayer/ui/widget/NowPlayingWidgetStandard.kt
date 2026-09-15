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

// The STANDARD (4x1) layout, Direction E "the stack" (screen-refinement/widget-plan.md): art flush
// to the leading edge, a right column of one text line over a transport row. Split out of
// NowPlayingWidgetSections.kt alongside NowPlayingWidgetTall.kt (issue #37 seam) so neither file
// grows past the 300-line cap.
//
// The box here is 81.14dp, not the 86.29dp the plan budgeted against and dumpsys advertises --
// measured on device, COMPARE pass 3. The art is declared 86dp and therefore renders 86 x 81.14,
// full-bleed but not square; that is deliberate, since matching the box height exactly would mean
// guessing each host's padding.

@Composable
internal fun StandardContent(
    context: Context,
    title: String?,
    artist: String?,
    isPlaying: Boolean,
    hasContent: Boolean,
    albumArtUri: String?,
) {
    Row(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(context, albumArtUri, describes = title)

        Column(modifier = GlanceModifier.defaultWeight().padding(horizontal = 16.dp)) {
            // ONE line, ONE Text -- title and artist joined (Decision 4 REVISED at the second
            // device COMPARE; see joinTitleAndArtist and widget-plan.md W3 for why two views on
            // one row cannot be made safe here). Both measured neighbours do exactly this at
            // this size: Samsung Music draws a single joined "Run For Roses - NMIXX" TextView,
            // YouTube Music sequences trackname/dot/byline left-packed on one 29.14dp line.
            Text(
                text =
                    title?.let {
                        joinTitleAndArtist(
                            context.getString(R.string.widget_title_artist),
                            it,
                            artist,
                        )
                    } ?: context.getString(R.string.widget_not_playing),
                style =
                    TextStyle(
                        color = FixedColorProvider(WidgetOnSurface),
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                    ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            if (hasContent) {
                Spacer(modifier = GlanceModifier.height(6.dp))
                StandardControls(isPlaying)
            }
        }
    }
}

// Three bare glyphs. Play/pause carries its primacy by glyph size (32dp against 22dp), not by the
// filled accent block Decision 2 originally specified -- see widget_play_btn_bg.xml for why that
// was overturned at the first device COMPARE. The rating star Phase 3 adds (blocked on #97) is a fourth ControlButton call here,
// not a restructure.
//
// Targets are 48dp, up from 44dp: collapsing the text to one line (W3) freed the 5dp inter-row
// spacer and most of the trailing air, and the measured content box at 4x1 is 81.14dp, so
// 16.29 (text) + 6 (spacer) + 48 = 70.29dp still leaves ~5.4dp above and below. Both neighbours
// are already bigger than 44 in a comparable box -- YouTube Music 48.00dp, Samsung Music
// 49.43dp -- so this closes a measured gap rather than inventing a number. The backgrounds are
// transparent, so only the tap target grows; the 32/22dp glyph ratio that pass 1 settled is
// untouched.
//
// Spread edge to edge, not bunched at the leading edge. Glance has no horizontalArrangement, so
// weighted Spacers carry it: without them the three buttons wrap to 148dp inside a 276dp column and
// leave a third of the widget visibly dead, which is what the first device COMPARE caught. The
// spread now also has to carry the trailing edge on its own, since the joined headline is
// left-packed and no longer puts a label against the column's right edge.
@SuppressLint("RestrictedApi")
@Composable
private fun StandardControls(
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
            iconSize = 22.dp,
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
            btnSize = 48.dp,
            iconSize = 32.dp,
            action = actionRunCallback<PlayPauseCallback>(),
            backgroundRes = R.drawable.widget_play_btn_bg,
            tintColor = WidgetOnSurface,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        ControlButton(
            iconRes = R.drawable.ic_widget_skip_next,
            contentDescription = context.getString(R.string.cd_skip_next),
            btnSize = 48.dp,
            iconSize = 22.dp,
            action = actionRunCallback<SkipNextCallback>(),
            backgroundRes = R.drawable.widget_control_bg,
            tintColor = WidgetOnSurface,
        )
    }
}
