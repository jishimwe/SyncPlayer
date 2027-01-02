package com.jpishimwe.syncplayer.ui.widget

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.appwidget.updateAll
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.jpishimwe.syncplayer.util.LogTag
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

            // TWO PHASES, and the split is the whole point of this function's shape.
            //
            // Measured on device 2026-09-16, one track change with a cold cover: art decode +
            // Palette 181ms, DataStore 51ms, updateAll 156ms -- and updateAll is expensive because
            // SizeMode.Responsive makes Glance compose EVERY declared size and serialise a bitmap
            // for each. Doing all of that before writing anything meant the title on the home
            // screen lagged the track by ~0.5s warm and ~1.2s cold, which reads as "the widget
            // didn't update" right up until it does.
            //
            // Phase 1 writes only what is already in hand and shows it immediately. Phase 2 does
            // the slow work and updates again.
            //
            // Phase 1 deliberately does NOT write the new ALBUM_ART_URI. The bitmap for it is not
            // decoded yet, and AlbumArt's cache lookup would miss and decode on Glance's
            // composition thread -- the exact path A9 (#128) exists to keep clear. So the old
            // cover stays up for one frame longer than the title, which is what every media widget
            // does anyway.
            val artChanged =
                writeTextState(
                    context,
                    glanceIds,
                    title,
                    artist,
                    album,
                    nextTitle,
                    isPlaying,
                    albumArtUri,
                )
            NowPlayingWidget().updateAll(context)

            // Phase 2 is SKIPPED ENTIRELY when the cover has not changed, which is most updates:
            // a pause, a resume, a queue edit and a shuffle toggle all leave it alone. Those now
            // cost one cheap pass instead of a decode they never needed.
            if (!artChanged) return

            val swatch = decodeSwatch(context, albumArtUri)
            writeArtState(context, glanceIds, albumArtUri, swatch)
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
            logE(LogTag.WIDGET, "Failed to update widget state", e)
        } catch (e: RuntimeException) {
            // The AppWidget binder path -- notably a widget removed between getGlanceIds and
            // updateAll. Deliberately non-fatal, because a widget update must never take down
            // playback, but logged apart from the IO case so a real bug reads as one.
            logE(LogTag.WIDGET, "Unexpected failure updating widget", e)
        }
    }

    /** Phase 1: writes the text and play state to every widget; returns whether the cover changed. */
    @Suppress("LongParameterList")
    private suspend fun writeTextState(
        context: Context,
        glanceIds: List<GlanceId>,
        title: String?,
        artist: String?,
        album: String?,
        nextTitle: String?,
        isPlaying: Boolean,
        albumArtUri: String?,
    ): Boolean {
        var artChanged = false
        for (glanceId in glanceIds) {
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                if (prefs[WidgetStateKeys.ALBUM_ART_URI] != albumArtUri) artChanged = true
                prefs.toMutablePreferences().apply {
                    setOrRemove(WidgetStateKeys.TITLE, title)
                    setOrRemove(WidgetStateKeys.ARTIST, artist)
                    setOrRemove(WidgetStateKeys.ALBUM, album)
                    setOrRemove(WidgetStateKeys.NEXT_TITLE, nextTitle)
                    this[WidgetStateKeys.IS_PLAYING] = isPlaying
                }
            }
        }
        return artChanged
    }

    /** Phase 2 decode: warms both declared art sizes off the main thread, returns the swatch. */
    private suspend fun decodeSwatch(
        context: Context,
        albumArtUri: String?,
    ): Int? {
        if (albumArtUri == null) return null
        return withContext(Dispatchers.IO) {
            // Both declared sizes are warmed here for the reason above: Glance composes
            // every one of them, so a size left cold decodes during composition.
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

    /** Phase 2 write: the new cover URI and its swatch, once the bitmap is decoded and cached. */
    private suspend fun writeArtState(
        context: Context,
        glanceIds: List<GlanceId>,
        albumArtUri: String?,
        swatch: Int?,
    ) {
        for (glanceId in glanceIds) {
            updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
                prefs.toMutablePreferences().apply {
                    setOrRemove(WidgetStateKeys.ALBUM_ART_URI, albumArtUri)
                    setOrRemove(WidgetStateKeys.SWATCH, swatch)
                }
            }
        }
    }

    private fun <T> MutablePreferences.setOrRemove(
        key: Preferences.Key<T>,
        value: T?,
    ) {
        if (value != null) this[key] = value else remove(key)
    }
}
