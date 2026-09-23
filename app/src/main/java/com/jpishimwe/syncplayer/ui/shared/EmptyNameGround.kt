package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.rememberDisplayLocale

/** The coverless / artless ground's type: a tonal shift in the field, not a second title. */
internal val EmptyGroundTypeSize = 96.sp
internal const val EMPTY_GROUND_TYPE_ALPHA = 0.17f

/**
 * The flat field a screen falls back to when it has no artwork for its ground.
 *
 * The answer Album, Artist and Playlist detail all arrived at independently, and then History too:
 * the ground stays a committed flat `surfaceVariant` (never a gradient, never a placeholder
 * glyph -- the same field the library's own no-art tiles use, so the two agree) and [name]
 * becomes the ground -- set at a scale nothing else in the app reaches, as texture rather than a
 * second heading, bleeding off the right edge the way the pivot's labels do. It is cleared from
 * the semantics tree: the same string is already a heading at full contrast on the panel, and
 * leaving this one in would give TalkBack -- and `onNodeWithText` -- two matches for one name.
 *
 * These were four provably-similar private composables (`AlbumGroundFallback`,
 * `ArtistGroundFallback`, `PlaylistGroundFallback`, `HistoryHeroFallback`), each with its own
 * copy of the two type constants (DEBT-2, issue #36).
 *
 * [survivingBandFraction] is the one thing that legitimately differs. The three detail screens
 * have a travelling seam over this ground: the box is drawn at the arrival seam's height but
 * everything below the pinned seam is covered by the panel at every scroll position, so they pass
 * [GROUND_SURVIVING_BAND_FRACTION] to keep the type inside the band that stays visible. History
 * has no seam over its hero, so it passes `null` and the type centres on the whole box.
 *
 * The caller sizes the field through [modifier] (`Modifier.fillMaxSize()` inside an image error
 * slot, or `Modifier.fillMaxWidth().height(h)`).
 */
@Composable
internal fun EmptyNameGround(
    name: String,
    modifier: Modifier = Modifier,
    survivingBandFraction: Float? = null,
) {
    Box(
        modifier =
            modifier
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .clipToBounds(),
    ) {
        Box(
            modifier =
                if (survivingBandFraction != null) {
                    Modifier.fillMaxWidth().fillMaxHeight(survivingBandFraction)
                } else {
                    Modifier.fillMaxSize()
                },
        ) {
            val locale = rememberDisplayLocale()
            Text(
                text = name.lowercase(locale),
                style = MaterialTheme.typography.displayLarge,
                fontSize = EmptyGroundTypeSize,
                fontWeight = FontWeight.ExtraLight,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = EMPTY_GROUND_TYPE_ALPHA),
                maxLines = 1,
                softWrap = false,
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = Spacing.lg)
                        .clearAndSetSemantics {},
            )
        }
    }
}
