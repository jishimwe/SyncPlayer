package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

object NowPlayingWidgetUpdater {
    suspend fun update(
        context: Context,
        title: String?,
        artist: String?,
        album: String?,
        albumArtUri: String?,
        isPlaying: Boolean,
    ) {
        try {
            val manager = GlanceAppWidgetManager(context)
            val glanceIds = manager.getGlanceIds(NowPlayingWidget::class.java)
            if (glanceIds.isEmpty()) return

            for (glanceId in glanceIds) {
                updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                    prefs.toMutablePreferences().apply {
                        setOrRemove(WidgetStateKeys.TITLE, title)
                        setOrRemove(WidgetStateKeys.ARTIST, artist)
                        setOrRemove(WidgetStateKeys.ALBUM, album)
                        setOrRemove(WidgetStateKeys.ALBUM_ART_URI, albumArtUri)
                        this[WidgetStateKeys.IS_PLAYING] = isPlaying
                    }
                }
            }

            // Decode both sizes off Main before composition runs, so AlbumArt's cache lookup
            // during updateAll's recomposition is a hit rather than a blocking decode -- see A9
            // in daily-driver-roadmap.md. This is the caller's dispatcher (PlaybackService's
            // serviceScope is Dispatchers.Main), not Glance's own composition dispatcher.
            if (albumArtUri != null) {
                withContext(Dispatchers.IO) {
                    val density = context.resources.displayMetrics.density
                    loadAlbumArt(
                        context,
                        albumArtUri,
                        (CompactArtSize.value * density).roundToInt(),
                    )
                    loadAlbumArt(
                        context,
                        albumArtUri,
                        (ExpandedArtSize.value * density).roundToInt(),
                    )
                }
            }

            NowPlayingWidget().updateAll(context)
        } catch (e: Exception) {
            logE("Failed to update widget", e)
        }
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.setOrRemove(
        key: androidx.datastore.preferences.core.Preferences.Key<String>,
        value: String?,
    ) {
        if (value != null) this[key] = value else remove(key)
    }
}
