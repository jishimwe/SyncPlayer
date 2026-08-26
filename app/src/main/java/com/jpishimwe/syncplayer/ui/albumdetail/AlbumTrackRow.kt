package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.util.formatDuration

/**
 * A row on the album's own tracklist.
 *
 * No artwork: every song here shares the album whose cover is the screen's ground, so a 40dp copy
 * of it on each of eleven rows carries no information. The track NUMBER is what varies, so it
 * takes the leading slot -- and in Direction I it is promoted from a label to the row's graphic
 * element, set large and recessive with its baseline on the title's.
 *
 * That promotion is also what exposed a real data bug: with the numeral leading, a duplicated
 * album's tracklist reads 2, 3, 11 instead of 1, 2, 3. Eleven identical covers hid it completely.
 * The duplicate-album defect is tracked separately -- it is not this screen's to fix.
 *
 * Deliberately local to `albumdetail` rather than a variant of `SongItem`: the shared row has
 * seven callers and this spike must not destabilise them. If I+H is accepted, folding it in is a
 * separate decision.
 */
private val TrackRowHeight: Dp = 60.dp
private val TrackNumberWidth: Dp = 44.dp
private val NumeralToTitleGap: Dp = 14.dp

/**
 * The recessive numeral's colour.
 *
 * The artboard draws it at #3a3a3d, which measures 1.65:1 against the #141313 ground -- below the
 * 3:1 floor for large text, and a track number is information rather than decoration. α0.45 of
 * onSurfaceVariant lands at ~#646467, about 3.2:1, and still reads plainly recessive against the
 * #E5E2E1 title. Recorded as a deliberate deviation in the plan doc.
 */
private const val NUMERAL_ALPHA = 0.45f

/**
 * MediaStore's TRACK column is disc-encoded -- disc * 1000 + track -- so a two-disc album reads
 * 1001..1009, 2001..2009 straight out of the scanner. Rendering that raw makes the numeral
 * meaningless, and in this direction the numeral is the row's graphic element.
 *
 * Stripped at the display site on purpose. The scanner (MediaStoreScanner.kt:100) stores the raw
 * value, which is a data-layer defect wanting its own commit and a rescan -- and a real multi-disc
 * album wants a disc field and per-disc grouping, not just a modulo. Not this spike's to fix.
 */
private fun Song.displayTrackNumber(): Int = trackNumber % 1000

private val TrackNumeral: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        fontFeatureSettings = "tnum",
    )

private val TrackDuration: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        fontFeatureSettings = "tnum",
    )

/**
 * [showTrackNumber] is decided for the whole album, not per row. Untagged files (voice memos,
 * loose downloads) carry no track number at all, and leaving the 44dp slot empty on those rows
 * indents every title against nothing -- the row keeps the hole where its graphic element should
 * be. Whole albums are tagged or untagged together, so the slot goes away for all of them or none.
 */
@Composable
fun AlbumTrackRow(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showTrackNumber: Boolean = true,
    trailing: @Composable () -> Unit = {},
) {
    val accent = LocalExtendedColorScheme.current.accentColor.color
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(TrackRowHeight)
                .background(
                    if (isPlaying) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    } else {
                        Color.Transparent
                    },
                ).clickable(onClick = onClick)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Numeral and title share a baseline -- that is what makes the pair read as typography
        // rather than as a table. The inner Row carries the baseline; the outer one centres it.
        Row(modifier = Modifier.weight(1f)) {
            if (showTrackNumber) {
                Text(
                    text = song.displayTrackNumber().let { if (it > 0) "%02d".format(it) else "" },
                    style = TrackNumeral,
                    color = if (isPlaying) accent else muted.copy(alpha = NUMERAL_ALPHA),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier = Modifier.width(TrackNumberWidth).alignByBaseline(),
                )
                Spacer(Modifier.width(NumeralToTitleGap))
            }
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                color = if (isPlaying) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).alignByBaseline(),
            )
        }

        Spacer(Modifier.width(Spacing.sm))

        Text(
            text = formatDuration(song.duration),
            style = TrackDuration,
            color = muted,
        )

        trailing()
    }
}
