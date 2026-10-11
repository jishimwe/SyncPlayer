package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/**
 * The sticky letter header the Songs, Albums and Artists library tabs share.
 *
 * `headlineSmall` at weight 200, `onSurface` at [Opacity.inactivePivot], on the 16dp spine the
 * rows sit on. The opaque `surface` fill is what stops rows showing through while it is pinned --
 * `surface` and `background` are the same colour in all six scheme variants, so it reads as a
 * letter on the list ground rather than a band across it.
 *
 * **This composable owns its horizontal spine padding.** It was three private copies before;
 * two carried `horizontal = Spacing.lg` and one did not, so the two grids -- whose
 * `LazyVerticalGrid` `contentPadding` already insets full-span headers -- landed theirs at 32dp
 * (GRID-1, issue #27). One definition now; every host keeps its content edge-to-edge and lets
 * this header place the spine (DEBT-2, issue #36).
 */
@Composable
internal fun LetterHeader(
    letter: Char,
    modifier: Modifier = Modifier,
) = SectionHeader(title = letter.toString(), modifier = modifier)

/** A sticky header with any [title] -- a letter, or "Played" / "Never played" -- in one style. */
@Composable
internal fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraLight),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = Opacity.inactivePivot),
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = Spacing.lg, vertical = Spacing.sm),
    )
}

/**
 * Keeps a sticky [LetterHeader] out of a row/tile's reuse pool; without a distinct `contentType`
 * the header and the rows around it share the default `null` type. `SongsTabScreen` (a
 * `LazyListScope`) and `LibraryGrid` (a `LazyGridScope`) each passed this to their own
 * `stickyHeader` call as an identical private constant -- one definition now (issue #72).
 */
internal const val LETTER_HEADER_CONTENT_TYPE = "letter_header"

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun LetterHeaderPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Column {
            LetterHeader(letter = 'A')
            LetterHeader(letter = 'M')
            LetterHeader(letter = 'W')
        }
    }
}
