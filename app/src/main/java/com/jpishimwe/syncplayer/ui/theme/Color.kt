package com.jpishimwe.syncplayer.ui.theme

import androidx.compose.ui.graphics.Color

// The Material Theme Utility-generated palette lives in GeneratedColors.kt (issue #37); this
// file keeps only the hand-written brand tokens, which carry real rationale.

// -| Brand tokens |---
// Single source of truth for call sites that cannot read LocalExtendedColorScheme (non-@Composable
// Modifier extensions, file-level vals) -- see ExtendedColorScheme.brandAccent / .frostedGlassSurface
// in Theme.kt, which are initialised from these same constants so there is one source of truth.
val BrandAccent = Color(0xFFFF1D58)
val FrostedGlassSurface = Color(0xFF1C1C1E)

/**
 * The one scrim an overlay glyph sits on when it is drawn over unpredictable artwork -- the grid
 * tile's overlay controls (`OverlayIconButton`) and the now-playing marker (`NowPlayingGlyph`).
 * Black at 0.55: dark enough that a white glyph clears bright art, which is the constraint that
 * used to be justified separately in two places at two different alphas.
 */
val OverlayScrim = Color.Black.copy(alpha = 0.55f)
