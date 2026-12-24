package com.jpishimwe.syncplayer.ui.rating

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.ui.components.RatingStars
import com.jpishimwe.syncplayer.ui.components.SquareModalSheet
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.Spacing

/** The star picker behind select mode's Rate (#215), hosted once by `NavGraph`. */
@Composable
fun RateSongsSheet(viewModel: SelectionRatingViewModel = activityViewModel()) {
    val songIds by viewModel.pendingSongIds.collectAsStateWithLifecycle()
    val count = songIds?.size ?: return
    SquareModalSheet(onDismiss = { viewModel.onEvent(SelectionRatingEvent.DismissPicker) }) {
        RateSongsContent(
            songCount = count,
            onRate = { viewModel.onEvent(SelectionRatingEvent.Rate(it)) },
        )
    }
}

/**
 * One tap on a star rates every selected song. It opens with no stars set, whatever the songs have
 * now, so every tap is a rating and never a clear.
 */
@Composable
fun RateSongsContent(
    songCount: Int,
    onRate: (Rating) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(top = Spacing.sm, bottom = Spacing.xl),
    ) {
        Text(
            text = pluralStringResource(R.plurals.rate_songs_title, songCount, songCount),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.semantics { heading() },
        )
        Spacer(Modifier.height(Spacing.lg))
        RatingStars(rating = Rating.NONE, onSetRating = onRate)
    }
}
