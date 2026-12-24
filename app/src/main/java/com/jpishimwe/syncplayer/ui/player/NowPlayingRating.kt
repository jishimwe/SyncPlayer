package com.jpishimwe.syncplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.ui.components.RatingCellGap
import com.jpishimwe.syncplayer.ui.components.RatingCellWidth
import com.jpishimwe.syncplayer.ui.components.RatingStarColors
import com.jpishimwe.syncplayer.ui.components.RatingStars
import com.jpishimwe.syncplayer.ui.components.ratingText
import com.jpishimwe.syncplayer.ui.theme.MetaLabelDefault
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing

private val FavesTickWidth: Dp = 2.dp
private val FavesTickHeight: Dp = 8.dp
private val FavesLabelGap: Dp = 6.dp
private val FavesRowHeight: Dp = 14.dp

/**
 * Five tappable cells, always. Not a two-state control that collapses once set.
 *
 * The collapse was drawn on the 2A artboard and dropped on review: a rating you can only change by
 * first dismantling the display of it is a worse control than five cells that are always five
 * cells. What survives from the drawing is the second line -- the enum's own word, and the
 * threshold stated as a fact rather than hidden behind a heart. The tick sits in the gap before
 * [favesThreshold]'s cell -- the gap before the fourth cell at the default threshold, GREAT --
 * because that is where Faves begins.
 *
 * The cells are [RatingStars], shared with the details panel and the selection's star picker; this
 * row passes the skin's colours and adds the second line.
 *
 * The heart is gone from this screen. `Rating.EXCELLENT` is still reachable: it is the fifth star,
 * and Faves is every rating at or above [favesThreshold] (#97) -- a range, not a separate flag.
 */
@Composable
fun NowPlayingRatingRow(
    rating: Rating,
    skin: NowPlayingSkin,
    onSetRating: (Rating) -> Unit,
    favesThreshold: Rating = Rating.FAVES_THRESHOLD,
    modifier: Modifier = Modifier,
) {
    // Cells 1..3 plus their gaps -- the tick sits in the gap before the threshold's cell.
    val favesTickOffset =
        (RatingCellWidth + RatingCellGap) * (favesThreshold.value - 1) - RatingCellGap
    Column(modifier = modifier.fillMaxWidth().padding(start = Spacing.lg)) {
        RatingStars(
            rating = rating,
            onSetRating = onSetRating,
            colors = RatingStarColors(cell = skin.cell, set = skin.title, unset = skin.dim),
        )
        Spacer(Modifier.height(RatingCellGap))
        Box(modifier = Modifier.fillMaxWidth().height(FavesRowHeight)) {
            Text(
                text = ratingText(rating, favesThreshold),
                style = MetaLabelSmall,
                color = if (rating == Rating.NONE) skin.dim else skin.muted,
                maxLines = 1,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = favesTickOffset),
            ) {
                Box(
                    Modifier
                        .width(FavesTickWidth)
                        .height(FavesTickHeight)
                        .background(skin.muted),
                )
                Spacer(Modifier.width(FavesLabelGap))
                Text(
                    text = stringResource(R.string.np_faves_threshold),
                    // Was a 9sp copy of the meta label -- below the 11sp legibility floor, so
                    // raised to the label's default 11sp (VIS-11).
                    style = MetaLabelDefault,
                    color = skin.muted,
                    maxLines = 1,
                )
            }
        }
    }
}
