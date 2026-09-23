package com.jpishimwe.syncplayer.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/**
 * The one locale a case transform (`.lowercase()` / `.uppercase()`) on user- or library-derived
 * text should read -- a song, album, artist or playlist name, a count, a plural. Before this the
 * app drew that locale from three different sources with no rule for which (I18N, #160):
 * `LocalConfiguration.current.locales[0]`, `Locale.getDefault()`, and `Locale.ROOT`, sometimes two
 * of them on the same screen.
 *
 * `LocalConfiguration.current.locales[0]`, not `Locale.getDefault()`: read inside a composable,
 * `Locale.getDefault()` is a plain static call -- Compose has no way to know it is state, so a
 * per-app language change (Android 13+) or a system locale change never invalidates the
 * composition that read it. Routing every case transform through `LocalConfiguration` instead
 * means all of them react the same way, not two out of three.
 *
 * Not a rule for every case transform in the app, though: a stable, locale-independent casing is a
 * legitimate choice for a fixed control label rather than a coin flip, and two call sites keep
 * `Locale.ROOT` on that stated basis (`CustomTabRow`'s tab labels, `LibraryStrip`'s sort chip --
 * both already documented at their string resources, I18N #70). This helper is for the sites where
 * the text itself varies by what's playing or what's in the library, not the chrome around it.
 */
@Composable
fun rememberDisplayLocale(): Locale {
    val locales = LocalConfiguration.current.locales
    return remember(locales) { locales[0] }
}
