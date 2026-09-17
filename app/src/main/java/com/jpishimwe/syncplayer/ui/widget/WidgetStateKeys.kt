package com.jpishimwe.syncplayer.ui.widget

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey

object WidgetStateKeys {
    val TITLE = stringPreferencesKey("widget_title")
    val ARTIST = stringPreferencesKey("widget_artist")
    val ALBUM = stringPreferencesKey("widget_album")
    val ALBUM_ART_URI = stringPreferencesKey("widget_album_art_uri")
    val IS_PLAYING = booleanPreferencesKey("widget_is_playing")

    /**
     * What plays next, for the NEXT band (round-2 canvas, F2).
     *
     * Absent rather than empty when there is nothing queued -- the band is not rendered at all in
     * that case and the transports take the row back, so "no key" and "no band" are the same
     * condition and there is no empty string to special-case.
     */
    val NEXT_TITLE = stringPreferencesKey("widget_next_title")

    /**
     * The cover's Palette swatch as an ARGB int, or absent when there is no cover or Palette found
     * nothing usable.
     *
     * Stored rather than derived in the composable on purpose: Glance composes once per declared
     * size, so running Palette there would quantize the same bitmap twice on every update -- the
     * exact shape of the A9 defect. [NowPlayingWidgetUpdater] computes it once, off the main
     * thread, on the bitmap it already decoded.
     */
    val SWATCH = intPreferencesKey("widget_swatch")
}
