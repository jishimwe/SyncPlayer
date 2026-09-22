package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.style.TextOverflow
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * The title block `AlbumSeamHeader`, `ArtistSeamHeader` and `PlaylistSeamHeader` each re-declared
 * (issue #159): the same `Column(fillMaxWidth + clipToBounds + padding(lg, lg, HeaderTopPadding,
 * HeaderBottomPadding))` and the same title `Text` -- `displaySmall`, `onSurface`, two lines,
 * ellipsised, scaled about its own top-left corner from the pivot's own size down to
 * [PINNED_TITLE_SCALE] as [collapseFraction] advances.
 *
 * What follows the title is deliberately NOT this layout's business: Album keeps its meta label at
 * full size forever, Artist collapses its meta to nothing while keeping a facet switch that never
 * collapses, and Playlist collapses its meta to nothing with nothing after it. Those are recorded
 * design decisions, not omissions, and folding them into flags here would read worse than the
 * duplication this replaces -- so [meta] is a `ColumnScope` slot the caller fills with whatever sits
 * under the title, including its own choice of gap. `ColumnScope` because it costs callers nothing
 * a plain lambda wouldn't (none of the three currently need `ColumnScope.weight` here), but keeps
 * this future-proof against one that does without changing the signature again.
 */
@Composable
fun SeamHeaderLayout(
    title: String,
    collapseFraction: () -> Float,
    modifier: Modifier = Modifier,
    meta: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clipToBounds()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = HeaderTopPadding,
                    bottom = HeaderBottomPadding,
                ),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.scaledFromTopStart {
                    1f + (PINNED_TITLE_SCALE - 1f) * collapseFraction()
                },
        )
        meta()
    }
}
