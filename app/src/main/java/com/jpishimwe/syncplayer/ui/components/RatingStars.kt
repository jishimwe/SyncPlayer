package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating

internal val RatingCellWidth: Dp = 56.dp
internal val RatingCellGap: Dp = 2.dp
private val RatingCellHeight: Dp = 48.dp
private val RatingStarSize: Dp = 20.dp

/**
 * What the star cells paint with. Now Playing passes its cover-sampled skin; everywhere else takes
 * the theme's [ratingStarColors].
 */
data class RatingStarColors(
    val cell: Color,
    val set: Color,
    val unset: Color,
)

@Composable
fun ratingStarColors(): RatingStarColors =
    RatingStarColors(
        cell = MaterialTheme.colorScheme.surfaceContainerHigh,
        set = MaterialTheme.colorScheme.onSurface,
        unset = MaterialTheme.colorScheme.onSurfaceVariant,
    )

/**
 * Five tappable star cells, always five. Tapping the star that is already set clears the rating,
 * so [onSetRating] gets [Rating.NONE] only when [rating] is not NONE to begin with.
 */
@Composable
fun RatingStars(
    rating: Rating,
    onSetRating: (Rating) -> Unit,
    modifier: Modifier = Modifier,
    colors: RatingStarColors = ratingStarColors(),
) {
    Row(modifier = modifier, horizontalArrangement = Arrangement.spacedBy(RatingCellGap)) {
        Rating.entries.filter { it != Rating.NONE }.forEach { star ->
            val isSet = star.value <= rating.value
            Box(
                modifier =
                    Modifier
                        .width(RatingCellWidth)
                        .height(RatingCellHeight)
                        .background(colors.cell)
                        .clickable {
                            onSetRating(if (rating == star) Rating.NONE else star)
                        },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (isSet) Icons.Default.Star else Icons.Default.StarBorder,
                    contentDescription = stringResource(R.string.cd_set_rating, star.value),
                    modifier = Modifier.size(RatingStarSize),
                    tint = if (isSet) colors.set else colors.unset,
                )
            }
        }
    }
}

/** The rating word, with the "· IN FAVES" suffix appended once [rating] clears [favesThreshold]. */
@Composable
internal fun ratingText(
    rating: Rating,
    favesThreshold: Rating = Rating.FAVES_THRESHOLD,
): String {
    val word = stringResource(ratingWordRes(rating))
    return if (rating.isInFaves(favesThreshold)) {
        stringResource(R.string.np_rating_in_faves, word)
    } else {
        word
    }
}

private fun ratingWordRes(rating: Rating): Int =
    when (rating) {
        Rating.NONE -> R.string.np_rating_none
        Rating.POOR -> R.string.np_rating_poor
        Rating.FAIR -> R.string.np_rating_fair
        Rating.GOOD -> R.string.np_rating_good
        Rating.GREAT -> R.string.np_rating_great
        Rating.EXCELLENT -> R.string.np_rating_excellent
    }
