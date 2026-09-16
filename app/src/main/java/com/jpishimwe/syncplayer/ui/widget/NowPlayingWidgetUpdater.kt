package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

object NowPlayingWidgetUpdater {
    suspend fun update(
        context: Context,
        title: String?,
        artist: String?,
        album: String?,
        albumArtUri: String?,
        isPlaying: Boolean,
        nextTitle: String? = null,
    ) {
        try {
            val manager = GlanceAppWidgetManager(context)
            val glanceIds = manager.getGlanceIds(NowPlayingWidget::class.java)
            if (glanceIds.isEmpty()) return

            // Decode and quantize BEFORE the state write, so the swatch lands in the same
            // write as the metadata it belongs to. Both breakpoints are warmed here: the
            // responsive set declares two sizes and Glance composes every one of them, so a
            // cold TALL art size would otherwise decode on the composition thread -- which is
            // the path A9 (#128) exists to keep clear.
            // A val, not a captured var: the state lambda below smart-casts it, which a
            // closure-mutated variable would not allow.
            val swatch: Int? =
                if (albumArtUri == null) {
                    null
                } else {
                    withContext(Dispatchers.IO) {
                        val standard =
                            WidgetArtCache.getOrDecode(
                                context,
                                albumArtUri,
                                widgetArtTargetPx(context, StandardArtSize),
                            )
                        WidgetArtCache.getOrDecode(
                            context,
                            albumArtUri,
                            widgetArtTargetPx(context, TallArtSize),
                        )
                        standard?.let { WidgetArtCache.swatchOf(albumArtUri, it) }
                    }
                }

            for (glanceId in glanceIds) {
                updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                    prefs.toMutablePreferences().apply {
                        setOrRemove(WidgetStateKeys.TITLE, title)
                        setOrRemove(WidgetStateKeys.ARTIST, artist)
                        setOrRemove(WidgetStateKeys.ALBUM, album)
                        setOrRemove(WidgetStateKeys.ALBUM_ART_URI, albumArtUri)
                        setOrRemove(WidgetStateKeys.NEXT_TITLE, nextTitle)
                        this[WidgetStateKeys.IS_PLAYING] = isPlaying
                        if (swatch != null) {
                            this[WidgetStateKeys.SWATCH] = swatch
                        } else {
                            remove(WidgetStateKeys.SWATCH)
                        }
                    }
                }
            }

            NowPlayingWidget().updateAll(context)
        } catch (e: CancellationException) {
            // Rethrown explicitly, and first: java.util.concurrent.CancellationException is a
            // RuntimeException, so the net below would otherwise swallow it and make an ordinary
            // cancelled scope (PlaybackService's serviceScope on destroy) log as a widget failure
            // while leaving the coroutine "completed" rather than cancelled.
            throw e
        } catch (e: IOException) {
            // The DataStore read/write behind updateAppWidgetState and updateAll. Recoverable:
            // the host keeps its last frame until the next update.
            logE("Failed to update widget state", e)
        } catch (e: RuntimeException) {
            // The AppWidget binder path -- notably a widget removed between getGlanceIds and
            // updateAll. Deliberately non-fatal, because a widget update must never take down
            // playback, but logged apart from the IO case so a real bug reads as one.
            logE("Unexpected failure updating widget", e)
        }
    }

    private fun androidx.datastore.preferences.core.MutablePreferences.setOrRemove(
        key: androidx.datastore.preferences.core.Preferences.Key<String>,
        value: String?,
    ) {
        if (value != null) this[key] = value else remove(key)
    }
}
