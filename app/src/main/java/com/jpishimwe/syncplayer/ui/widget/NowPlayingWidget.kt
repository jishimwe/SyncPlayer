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

// CompactContent/ExpandedContent/MediaControls/ControlButton/AlbumArt live in
// NowPlayingWidgetSections.kt, and buildSubtitle/loadAlbumArt in NowPlayingWidgetHelpers.kt --
// split out of this file along the composable / sections / helpers seam MiniPlayer.kt uses
// (issue #37).

private fun openNowPlayingIntent(context: Context) =
    actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_OPEN_NOW_PLAYING, true)
        },
    )

class NowPlayingWidget : GlanceAppWidget() {
    companion object {
        val COMPACT = DpSize(250.dp, 72.dp)
        val EXPANDED = DpSize(250.dp, 140.dp)
    }

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(setOf(COMPACT, EXPANDED))

    override suspend fun provideGlance(
        context: Context,
        id: GlanceId,
    ) {
        provideContent {
            val prefs = currentState<Preferences>()
            val title = prefs[WidgetStateKeys.TITLE]
            val artist = prefs[WidgetStateKeys.ARTIST]
            val album = prefs[WidgetStateKeys.ALBUM]
            val albumArtUri = prefs[WidgetStateKeys.ALBUM_ART_URI]
            val isPlaying = prefs[WidgetStateKeys.IS_PLAYING] ?: false
            val hasContent = title != null
            val subtitle = buildSubtitle(album, artist)

            GlanceTheme {
                // Entire widget — dark background with rounded corners
                Box(
                    modifier =
                        GlanceModifier
                            .fillMaxSize()
                            .background(ImageProvider(R.drawable.widget_background))
                            .clickable(openNowPlayingIntent(context)),
                ) {
                    val size = LocalSize.current
                    if (size.height >= EXPANDED.height) {
                        ExpandedContent(
                            context,
                            title,
                            subtitle,
                            albumArtUri,
                            isPlaying,
                            hasContent,
                        )
                    } else {
                        CompactContent(context, title, subtitle, albumArtUri, isPlaying, hasContent)
                    }
                }
            }
        }
    }
}
