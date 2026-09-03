package com.jpishimwe.syncplayer.ui.theme

import android.content.res.Configuration
import androidx.compose.ui.tooling.preview.Preview

/**
 * A multipreview for the type-heavy components -- the seam headers, [com.jpishimwe.syncplayer.ui
 * .components.SongItem], [com.jpishimwe.syncplayer.ui.components.PlaylistItem], the Now Playing
 * rating row and [com.jpishimwe.syncplayer.ui.components.LetterHeader].
 *
 * These render tracked mono labels, continuously-scaling display type and RTL-sensitive
 * punctuation, so the three cases that break type -- a 1.5x accessibility font scale, an Arabic
 * (right-to-left) locale, and the still-undesigned light theme -- are the ones worth keeping in
 * front of whoever next touches them. Apply alongside a plain `@Preview` for the normal dark view.
 */
@Preview(name = "Large font", fontScale = 1.5f, showBackground = true, backgroundColor = 0xFF111113)
@Preview(name = "RTL", locale = "ar", showBackground = true, backgroundColor = 0xFF111113)
@Preview(name = "Light mode", uiMode = Configuration.UI_MODE_NIGHT_NO, showBackground = true)
annotation class HardCasePreviews
