package com.jpishimwe.syncplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.ui.theme.MetaLabelDefault
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing

private val RatingCellWidth: Dp = 56.dp
private val RatingCellHeight: Dp = 48.dp
private val RatingCellGap: Dp = 2.dp
private val RatingStarSize: Dp = 20.dp

/** The star at which a song enters Favourites. `Rating.GREAT` is 4. */
private val FavesThreshold = Rating.GREAT

/** Cells 1..3 plus their gaps -- the tick sits in the gap before the fourth. */
private val FavesTickOffset: Dp =
    (RatingCellWidth + RatingCellGap) * (FavesThreshold.value - 1) - RatingCellGap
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
 * the fourth cell because that is where Favourites begins.
 *
 * The heart is gone from this screen. `Rating.FAVORITE` is still reachable: it is the fifth star.
 * The data model underneath is knowingly wrong -- FAVORITE and five stars are the same value, so a
 * favourite cannot be rated anything else -- and fixing that is a separate change, not a restyle.
 */
@Composable
fun NowPlayingRatingRow(
    rating: Rating,
    skin: NowPlayingSkin,
    onSetRating: (Rating) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth().padding(start = Spacing.lg)) {
        Row(horizontalArrangement = Arrangement.spacedBy(RatingCellGap)) {
            Rating.entries.filter { it != Rating.NONE }.forEach { star ->
                val isSet = star.value <= rating.value
                Box(
                    modifier =
                        Modifier
                            .width(RatingCellWidth)
                            .height(RatingCellHeight)
                            .background(skin.cell)
                            .clickable {
                                onSetRating(if (rating == star) Rating.NONE else star)
                            },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isSet) Icons.Default.Star else Icons.Default.StarBorder,
                        contentDescription = stringResource(R.string.cd_set_rating, star.value),
                        modifier = Modifier.size(RatingStarSize),
                        tint = if (isSet) skin.title else skin.dim,
                    )
                }
            }
        }
        Spacer(Modifier.height(RatingCellGap))
        Box(modifier = Modifier.fillMaxWidth().height(FavesRowHeight)) {
            Text(
                text = stringResource(ratingWordRes(rating)),
                style = MetaLabelSmall,
                color = if (rating == Rating.NONE) skin.dim else skin.muted,
                maxLines = 1,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.align(Alignment.CenterStart).padding(start = FavesTickOffset),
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

private fun ratingWordRes(rating: Rating): Int =
    when (rating) {
        Rating.NONE -> R.string.np_rating_none
        Rating.POOR -> R.string.np_rating_poor
        Rating.FAIR -> R.string.np_rating_fair
        Rating.GOOD -> R.string.np_rating_good
        Rating.GREAT -> R.string.np_rating_great
        Rating.FAVORITE -> R.string.np_rating_favorite
    }
