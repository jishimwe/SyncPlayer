package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.jpishimwe.syncplayer.MainActivity

// StandardContent/TallControls live in NowPlayingWidgetStandard.kt, TallContent/TallControls in
// NowPlayingWidgetTall.kt, the shared ControlButton/AlbumArt in NowPlayingWidgetSections.kt, and
// the art decode helpers in NowPlayingWidgetHelpers.kt -- split along the composable / sections /
// helpers seam MiniPlayer.kt uses (issue #37), widened into a three-file layout split for
// Direction E (screen-refinement/widget-plan.md phases 1-2) once one file stopped fitting under
// the 300-line cap.

private fun openNowPlayingIntent(context: Context) =
    actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, true)
        },
    )

class NowPlayingWidget : GlanceAppWidget() {
    companion object {
        // These are SELECTION THRESHOLDS, not cell sizes, and that distinction is the whole of
        // W4 (widget-plan.md, COMPARE pass 3 -- measured on device 2026-09-15, not inferred).
        //
        // On API 31+ Glance composes one SizeBox per declared size (SizeBox.kt ForEachSize) and
        // packs them into a platform multi-size RemoteViews; the HOST then picks one, keeping
        // every entry where ceil(available) + 1 > declared and taking the largest by area, or
        // falling back to the SMALLEST entry when none fits. The "available" size is the
        // AppWidgetHostView's own laid-out content box -- NOT the appWidgetSizes figure dumpsys
        // prints. Measured here: 86.29dp advertised -> 81.14dp real at 4x1, 188.57 -> 177.71 at
        // 4x2 (a constant ~5.15dp of AppWidgetHostView padding, plus the launcher's own).
        //
        // So declaring the nominal cell height makes an entry permanently UNSELECTABLE. The old
        // TALL = 188dp never rendered once in a 177.71dp box, and the old STANDARD = 86dp only
        // ever drew because it was the smallest entry and the host fell back to it. Probe builds
        // confirmed the boundary exactly: at 4x1 a declared 81 was chosen and 84/86 rejected; at
        // 4x2 a declared 178 was chosen and 182/188 rejected.
        //
        // Declaring what each layout NEEDS instead of what the cell nominally measures leaves
        // both entries reachable with room to spare on any host: 72 sits ~9dp under the 4x1 box,
        // and 130 sits ~48dp clear of both the 4x1 box (81.14, so STANDARD wins there) and the
        // 4x2 box (177.71, so TALL wins there). It also makes a 4x2 LANDSCAPE placement
        // (84.57dp advertised) a genuine STANDARD fit for the first time, closing the dead zone
        // the old 86dp floor left open.
        val STANDARD = DpSize(250.dp, 72.dp)
        val TALL = DpSize(250.dp, 130.dp)
    }

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(STANDARD, TALL))

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent {
            val prefs = currentState<Preferences>()
            val title = prefs[WidgetStateKeys.TITLE]
            val artist = prefs[WidgetStateKeys.ARTIST]
            val albumArtUri = prefs[WidgetStateKeys.ALBUM_ART_URI]
            val isPlaying = prefs[WidgetStateKeys.IS_PLAYING] ?: false
            val hasContent = title != null
            val nextTitle = prefs[WidgetStateKeys.NEXT_TITLE]
            // Built from a stored int, never quantized here: Glance composes once per declared
            // size, so Palette in this tree would run twice on every update.
            val skin = widgetSkin(prefs[WidgetStateKeys.SWATCH])

            GlanceTheme {
                // Entire widget -- opaque, square, borderless (Decision 1). Separation from the
                // wallpaper is ground colour alone.
                //
                // That colour is now the COVER'S OWN, multiplied down by the same recipe
                // NowPlayingSkin.kt uses on Now Playing (round-2 canvas), rather than a fixed
                // surfaceContainerHigh drawable. With no swatch -- nothing playing, or a cover
                // Palette found nothing usable in -- widgetSkin falls back to the theme's
                // neutral surfaces, which is what the day-one artboard drew.
                Box(
                    modifier =
                        GlanceModifier
                            .fillMaxSize()
                            .background(skin.panel)
                            .clickable(openNowPlayingIntent(context)),
                ) {
                    val size = LocalSize.current
                    if (size.height >= TALL.height) {
                        TallContent(
                            context,
                            title,
                            artist,
                            isPlaying,
                            hasContent,
                            albumArtUri,
                            nextTitle,
                            skin,
                        )
                    } else {
                        StandardContent(
                            context,
                            title,
                            artist,
                            isPlaying,
                            hasContent,
                            albumArtUri,
                            nextTitle,
                            skin,
                        )
                    }
                }
            }
        }
    }
}
