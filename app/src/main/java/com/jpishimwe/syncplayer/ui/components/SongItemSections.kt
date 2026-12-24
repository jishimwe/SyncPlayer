package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.bodySmallLight

// Sub-composables for SongItem.kt (issue #37 split): the artwork and the subtitle. The figure
// column is RowFigure.kt.

/** MediaStore's placeholder for an untagged artist. */
private const val UNKNOWN_ARTIST = "<unknown>"

private const val UNKNOWN_ARTIST_ALPHA = 0.6f

/** True when the file names no artist, whether the tag is blank or MediaStore's placeholder. */
internal val Song.hasUnknownArtist: Boolean
    get() = artist.isBlank() || artist == UNKNOWN_ARTIST

/** Square artwork, overlaid with [NowPlayingGlyph] while this is the current track. */
@Composable
internal fun SongArtwork(
    song: Song,
    isPlaying: Boolean,
) {
    val nowPlayingDesc = stringResource(R.string.cd_now_playing)
    // No artwork: the note glyph on a flat ground square (list-row plan section 4).
    val placeholder = rememberVectorPainter(Icons.Default.MusicNote)

    Box(
        modifier =
            Modifier
                .size(ListRowDefaults.LeadingSize)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        AsyncImage(
            model = song.albumArtUri,
            contentDescription = if (isPlaying) nowPlayingDesc else null,
            contentScale = ContentScale.Crop,
            error = placeholder,
            fallback = placeholder,
            modifier = Modifier.fillMaxSize(),
        )
        if (isPlaying) {
            NowPlayingGlyph()
        }
    }
}

/**
 * `artist · album · now playing`, built as a Row rather than one formatted string.
 *
 * The leading segment is the Row's ONLY weighted child (task 33b): two weighted children would
 * each cap at half the remaining space. "now playing" stays fixed-width and never truncates -- a
 * single Text would ellipsise it off exactly the row where it matters.
 *
 * The subtitle drops what the screen already says (list-row plan section 1): [showAlbum] is false
 * inside an album, [showArtist] inside an artist. The rating is not shown -- it left the row. A
 * MediaStore `<unknown>` artist reads as an italic, dimmed "Unknown artist".
 */
@Composable
internal fun SongSubtitle(
    song: Song,
    isPlaying: Boolean,
    showArtist: Boolean = true,
    showAlbum: Boolean = true,
) {
    val style = bodySmallLight
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val separator = stringResource(R.string.song_separator)
    val unknown = song.hasUnknownArtist
    val artistText = if (unknown) stringResource(R.string.song_unknown_artist) else song.artist
    val leading =
        buildAnnotatedString {
            if (showArtist) {
                if (unknown) {
                    withStyle(
                        SpanStyle(
                            fontStyle = FontStyle.Italic,
                            color = color.copy(alpha = UNKNOWN_ARTIST_ALPHA),
                        ),
                    ) { append(artistText) }
                } else {
                    append(artistText)
                }
            }
            if (showAlbum && song.album.isNotBlank()) {
                if (showArtist) append(separator)
                append(song.album)
            }
        }

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (leading.isNotEmpty()) {
            Text(
                text = leading,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = style,
                color = color,
                modifier = Modifier.weight(1f, fill = false),
            )
        }

        if (isPlaying) {
            if (leading.isNotEmpty()) Text(text = separator, style = style, color = color)
            Text(
                text = stringResource(R.string.song_now_playing),
                maxLines = 1,
                style = style,
                color = color,
            )
        }
    }
}
