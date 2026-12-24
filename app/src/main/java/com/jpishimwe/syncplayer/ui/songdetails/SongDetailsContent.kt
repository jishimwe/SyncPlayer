package com.jpishimwe.syncplayer.ui.songdetails

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.RatingStars
import com.jpishimwe.syncplayer.ui.components.SongArtwork
import com.jpishimwe.syncplayer.ui.components.ratingText
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.util.formatDuration

/**
 * The inside of the details panel: cover and title, the stars, then what the library knows about
 * the song. Kept apart from the sheet so it can move to a page, and so editing can later replace a
 * [SongFactRow] by a field in the same place. Nothing is cut short -- long names wrap, and the
 * sheet scrolls.
 */
@Composable
fun SongDetailsContent(
    song: Song,
    onSetRating: (Rating) -> Unit,
    modifier: Modifier = Modifier,
) {
    val rating = Rating.fromInt(song.rating)
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(top = Spacing.sm, bottom = Spacing.xl),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            SongArtwork(song = song, isPlaying = false)
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
        }
        Spacer(Modifier.height(Spacing.lg))
        RatingStars(rating = rating, onSetRating = onSetRating)
        Spacer(Modifier.height(Spacing.sm))
        Text(
            text = ratingText(rating),
            style = MetaLabelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.xl))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            songFacts(song).forEach { SongFactRow(it) }
        }
    }
}

/** Label over value, read as one item by a screen reader. */
@Composable
private fun SongFactRow(fact: SongFact) {
    val (label, value) = factText(fact)
    Column(modifier = Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Text(
            text = label,
            style = MetaLabelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun factText(fact: SongFact): Pair<String, String> =
    when (fact) {
        is SongFact.Album -> stringResource(R.string.song_details_album) to fact.name
        is SongFact.Artist ->
            stringResource(R.string.song_details_artist) to
                (fact.name ?: stringResource(R.string.song_unknown_artist))
        is SongFact.Year -> stringResource(R.string.song_details_year) to fact.year.toString()
        is SongFact.TrackNumber ->
            stringResource(R.string.song_details_track_number) to fact.number.toString()
        is SongFact.Length ->
            stringResource(R.string.song_details_length) to formatDuration(fact.millis)
        is SongFact.PlayCount ->
            stringResource(R.string.song_details_play_count) to
                if (fact.count == 0) {
                    stringResource(R.string.song_details_never_played)
                } else {
                    fact.count.toString()
                }
        is SongFact.LastPlayed ->
            stringResource(R.string.song_details_last_played) to formatPlayedAt(fact.at)
        is SongFact.FileName -> stringResource(R.string.song_details_file_name) to fact.name
    }

/** Date and time in the device's own language and 12- or 24-hour setting. */
@Composable
private fun formatPlayedAt(at: Long): String =
    DateUtils.formatDateTime(
        LocalContext.current,
        at,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_SHOW_TIME,
    )

@Preview(showBackground = true, backgroundColor = 0xFF1C1B1B)
@Composable
private fun SongDetailsContentPreview() {
    SyncPlayerTheme(darkTheme = true) {
        SongDetailsContent(
            song =
                Song(
                    id = 1,
                    title = "Imagine",
                    artist = "John Lennon",
                    albumArtist = "John Lennon",
                    album = "Imagine",
                    albumId = 1,
                    duration = 183_000,
                    trackNumber = 1,
                    year = 1971,
                    dateAdded = 0,
                    contentUri = null,
                    albumArtUri = null,
                    displayName = "01 - Imagine.mp3",
                    playCount = 12,
                    rating = 4,
                    lastPlayed = 1_766_000_000_000,
                ),
            onSetRating = {},
        )
    }
}
