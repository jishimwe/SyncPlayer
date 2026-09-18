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
import androidx.glance.layout.RowScope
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
    nextTitle: String?,
    skin: WidgetSkin,
) {
    Row(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AlbumArt(context, albumArtUri, skin, describes = title)

        Column(modifier = GlanceModifier.defaultWeight().padding(horizontal = 16.dp)) {
            // ONE line, ONE Text -- title and artist joined (Decision 4 REVISED at the second
            // device COMPARE; see joinTitleAndArtist and widget-plan.md W3 for why two views on
            // one row cannot be made safe here). Both measured neighbours do exactly this at
            // this size: Samsung Music draws a single joined "Run For Roses - NMIXX" TextView,
            // YouTube Music sequences trackname/dot/byline left-packed on one 29.14dp line.
            //
            // One Text means ONE style, so the round-2 artboard's two-tone headline (the artist
            // dimmer and smaller than the title) is not reachable here. The drawing is
            // aspirational on that one line; everything else on it is buildable.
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
                        color = FixedColorProvider(skin.title),
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                    ),
                maxLines = 1,
                modifier = GlanceModifier.fillMaxWidth(),
            )
            Spacer(modifier = GlanceModifier.height(6.dp))
            if (hasContent) {
                StandardControls(isPlaying, nextTitle, skin)
            } else {
                StandardEmptyAction(skin)
            }
        }
    }
}

// Row 2 -- and the one rule that places it: TRANSPORTS CLUSTER WHEN THEY SHARE A ROW AND SPREAD
// WHEN THEY OWN ONE.
//
// With something queued the NEXT band takes the weight at the leading edge and the three transports
// cluster at the trailing one, which is MiniPlayerNowBand's own shape -- weighted text, then a
// cluster at the end of the Row. The first round-2 draft did the opposite and read lopsided for a
// structural reason: it put the heaviest object at 37% of the width and gave the column two text
// left edges, the headline at 0 and the band at 158dp.
//
// With NOTHING queued the band is not rendered at all, the transports own the row, and they go back
// to the weighted-Spacer spread. That fallback is load-bearing rather than tidiness: with the
// cluster anchored trailing, dropping the band alone would leave the LEFT third dead -- the same
// defect the first device COMPARE caught, mirrored.
//
// Targets are 48dp (COMPARE pass 3). The rating star Phase 3 adds (blocked on #97) is a fourth
// ControlButton in the cluster, not a restructure.
@Composable
private fun StandardControls(
    isPlaying: Boolean,
    nextTitle: String?,
    skin: WidgetSkin,
    context: Context = LocalContext.current,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (nextTitle != null) {
            NextBand(
                context = context,
                nextTitle = nextTitle,
                skin = skin,
                inline = false,
                modifier = GlanceModifier.defaultWeight(),
            )
            Transports(isPlaying, skin, spread = false)
        } else {
            Transports(isPlaying, skin, spread = true)
        }
    }
}

// The single Play the nothing-playing state offers, anchored to the trailing edge like the cluster
// it replaces -- so the empty state is the populated layout with elements removed rather than a
// second layout that can drift out of step with it.
//
// This used to be nothing at all: hasContent == false gated the controls out and left ~60% of the
// widget dead, with no way to start playback from it. It was gated on C14, C14 is W2, and W2 was
// fixed and measured on device on 2026-09-15 -- a cold play now resumes where you left off instead
// of restarting the queue at item 0 position 0, so the affordance is finally safe to offer.
@Composable
private fun StandardEmptyAction(
    skin: WidgetSkin,
    context: Context = LocalContext.current,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = context.getString(R.string.widget_resume_hint),
            style =
                TextStyle(
                    color = FixedColorProvider(skin.secondary),
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                ),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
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

// COMPARE pass 5 (2026-09-18, device, release build): the filled block is gone again, and this
// time the objection is measured rather than eyeballed. Against the sampled ground the 40dp slab
// ran 13.5:1 and was 13x brighter than the album art beside it -- the loudest object on the home
// screen, which is the SAME finding COMPARE pass 1 made against the accent version (see
// widget_play_btn_bg.xml, Decision 2 OVERTURNED). Round 2 brought it back in a quieter colour and
// the loudness came back with it, because the cause is lit AREA (1600dp2), not hue: warming the
// block toward the swatch the way Main.dc.html draws it moves contrast only 13.5 -> 12.7:1.
// Play/pause keeps its primacy with skin.title against previous/next's skin.secondary.
// The EMPTY state keeps its filled block: there it is the surface's single action, which is the
// case the detail screens sanction and the round-2 drawing argues on its own terms.
// Glance has no horizontalArrangement, so weighted Spacers carry the spread. Glyphs are a uniform
// 24dp now: with the filled block back on play/pause, primacy no longer needs a size difference as
// well, which is how the mini player has always done it.
// A RowScope receiver, because defaultWeight() is scoped: the spread has to be emitted into the
// caller's Row, not into one of its own.
@Composable
private fun RowScope.Transports(
    isPlaying: Boolean,
    skin: WidgetSkin,
    spread: Boolean,
    context: Context = LocalContext.current,
) {
    if (spread) Spacer(modifier = GlanceModifier.defaultWeight())
    ControlButton(
        iconRes = R.drawable.ic_widget_skip_previous,
        contentDescription = context.getString(R.string.cd_skip_previous),
        btnSize = 48.dp,
        iconSize = 24.dp,
        action = actionRunCallback<SkipPreviousCallback>(),
        backgroundRes = R.drawable.widget_control_bg,
        tintColor = skin.secondary,
    )
    if (spread) Spacer(modifier = GlanceModifier.defaultWeight())
    ControlButton(
        iconRes = if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
        contentDescription =
            if (isPlaying) {
                context.getString(R.string.cd_pause)
            } else {
                context.getString(R.string.cd_play)
            },
        btnSize = 48.dp,
        iconSize = 24.dp,
        action = actionRunCallback<PlayPauseCallback>(),
        backgroundRes = R.drawable.widget_play_btn_bg,
        tintColor = skin.title,
    )
    if (spread) Spacer(modifier = GlanceModifier.defaultWeight())
    ControlButton(
        iconRes = R.drawable.ic_widget_skip_next,
        contentDescription = context.getString(R.string.cd_skip_next),
        btnSize = 48.dp,
        iconSize = 24.dp,
        action = actionRunCallback<SkipNextCallback>(),
        backgroundRes = R.drawable.widget_control_bg,
        tintColor = skin.secondary,
    )
    if (spread) Spacer(modifier = GlanceModifier.defaultWeight())
}
