package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import android.content.Intent
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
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
import com.jpishimwe.syncplayer.R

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
        // The two placements actually drawn on device (widget-plan.md "the measurement that set
        // the layout"): a 4x1 portrait cell (394x86.29dp) and a 4x2 cell (394x188.57dp). Width
        // stays a representative 250dp, matching how Glance's SizeMode.Responsive already picked
        // the closest declared size below the real 394dp rather than the literal pixel width.
        val STANDARD = DpSize(250.dp, 86.dp)
        val TALL = DpSize(250.dp, 188.dp)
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

            GlanceTheme {
                // Entire widget -- opaque surfaceContainerHigh ground, square, borderless
                // (Decision 1). Separation from the wallpaper is ground colour alone.
                Box(
                    modifier =
                        GlanceModifier
                            .fillMaxSize()
                            .background(ImageProvider(R.drawable.widget_background))
                            .clickable(openNowPlayingIntent(context)),
                ) {
                    val size = LocalSize.current
                    if (size.height >= TALL.height) {
                        TallContent(context, title, artist, isPlaying, hasContent, albumArtUri)
                    } else {
                        StandardContent(context, title, artist, isPlaying, hasContent, albumArtUri)
                    }
                }
            }
        }
    }
}
