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

// The STANDARD (4x1, 394x86.29dp) layout, Direction E "the stack"
// (screen-refinement/widget-plan.md): art flush to the leading edge, a right column of a text row
// over a transport row. Split out of NowPlayingWidgetSections.kt alongside NowPlayingWidgetTall.kt
// (issue #37 seam) so neither file grows past the 300-line cap.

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
            // Title takes the weight and absorbs truncation; artist has none, so it can never be
            // pushed out (Decision 4). The album is dropped.
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = title ?: context.getString(R.string.widget_not_playing),
                    style =
                        TextStyle(
                            color = FixedColorProvider(WidgetOnSurface),
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                        ),
                    maxLines = 1,
                    modifier = GlanceModifier.defaultWeight(),
                )
                if (artist != null) {
                    Text(
                        text = artist,
                        style =
                            TextStyle(
                                color = FixedColorProvider(WidgetOnSurfaceVariant),
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                            ),
                        maxLines = 1,
                        modifier = GlanceModifier.padding(start = 6.dp),
                    )
                }
            }
            if (hasContent) {
                Spacer(modifier = GlanceModifier.height(5.dp))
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
// Spread edge to edge, not bunched at the leading edge. Glance has no horizontalArrangement, so
// weighted Spacers carry it: without them the three buttons wrap to 148dp inside a 276dp column and
// leave a third of the widget visibly dead, which is what the first device COMPARE caught. Spreading
// also anchors the trailing edge under the artist, so the text row's right alignment reads as the
// column edge it is rather than as a stranded label.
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
            btnSize = 44.dp,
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
            btnSize = 44.dp,
            iconSize = 32.dp,
            action = actionRunCallback<PlayPauseCallback>(),
            backgroundRes = R.drawable.widget_play_btn_bg,
            tintColor = WidgetOnSurface,
        )
        Spacer(modifier = GlanceModifier.defaultWeight())
        ControlButton(
            iconRes = R.drawable.ic_widget_skip_next,
            contentDescription = context.getString(R.string.cd_skip_next),
            btnSize = 44.dp,
            iconSize = 22.dp,
            action = actionRunCallback<SkipNextCallback>(),
            backgroundRes = R.drawable.widget_control_bg,
            tintColor = WidgetOnSurface,
        )
    }
}
