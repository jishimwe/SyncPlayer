package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.ListRow
import com.jpishimwe.syncplayer.ui.components.ListRowDefaults
import com.jpishimwe.syncplayer.ui.components.RowFigure
import com.jpishimwe.syncplayer.ui.components.RowFigureText
import com.jpishimwe.syncplayer.ui.components.SelectionCheckbox
import com.jpishimwe.syncplayer.ui.components.SongSubtitle
import com.jpishimwe.syncplayer.ui.components.listRowTitleColor
import com.jpishimwe.syncplayer.ui.components.listRowTitleWeight
import com.jpishimwe.syncplayer.ui.components.selectedRowGround
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme

/**
 * The recessive numeral's colour.
 *
 * The artboard draws it at #3a3a3d, which measures 1.65:1 against the #141313 ground -- below the
 * 3:1 floor for large text, and a track number is information rather than decoration. α0.45 of
 * onSurfaceVariant lands at ~#646467, about 3.2:1, and still reads plainly recessive against the
 * #E5E2E1 title. Recorded as a deliberate deviation in the plan doc.
 */
private const val NUMERAL_ALPHA = 0.45f

/** The equaliser drawn in the numeral's place while this is the current track. */
private val EqualiserSize = 20.dp

private val TrackNumeral: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        fontFeatureSettings = "tnum",
    )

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
 * Its own composable rather than a variant of `SongItem`, but built on the shared [ListRow] frame
 * and [ListRowDefaults]' detail geometry, so the two row families differ only where they mean to.
 *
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
    // The album's own artist: a track artist that differs from it earns the subtitle line.
    albumArtist: String = song.albumArtist,
    selectMode: Boolean = false,
    checked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val accent = LocalExtendedColorScheme.current.accentColor.color
    val equaliser = rememberVectorPainter(Icons.Default.GraphicEq)
    val nowPlayingDesc = stringResource(R.string.cd_now_playing)

    // One line unless it has something to say (plan section 4): a track artist that differs from
    // the album artist, or "now playing". Then it is title over subtitle.
    val trackArtistDiffers = song.artist.isNotBlank() && song.artist != albumArtist
    val hasSubtitle = trackArtistDiffers || isPlaying

    // The numeral is laid out inside the content, not as ListRow's leading slot: it has to share
    // the title's baseline. The playing ground is gone -- a ground only ever means "selected".
    ListRow(
        onClick = onClick,
        modifier = if (selectMode) modifier.semantics { selected = checked } else modifier,
        background = if (selectMode && checked) selectedRowGround() else Color.Unspecified,
        onLongClick = if (selectMode) null else onLongClick,
    ) {
        // Numeral and title share a baseline -- that is what makes the pair read as typography
        // rather than as a table. The inner Row carries the baseline; the outer one centres it.
        Row(modifier = Modifier.weight(1f)) {
            if (showTrackNumber) {
                Text(
                    text = song.trackNumber.let { if (it > 0) "%02d".format(it) else "" },
                    style = TrackNumeral,
                    color = muted.copy(alpha = NUMERAL_ALPHA),
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    modifier =
                        Modifier
                            // A minimum: at a large font scale two digits need more than 44dp.
                            .widthIn(min = ListRowDefaults.LeadingSize)
                            .alignByBaseline()
                            // While playing the equaliser replaces the numeral.
                            .then(
                                if (isPlaying) {
                                    Modifier
                                        .semantics { contentDescription = nowPlayingDesc }
                                        .drawWithContent {
                                            val glyph = EqualiserSize.toPx()
                                            translate(
                                                left = size.width - glyph,
                                                top = (size.height - glyph) / 2f,
                                            ) {
                                                with(equaliser) {
                                                    draw(
                                                        size = Size(glyph, glyph),
                                                        colorFilter = ColorFilter.tint(accent),
                                                    )
                                                }
                                            }
                                        }
                                } else {
                                    Modifier
                                },
                            ),
                )
                Spacer(Modifier.width(ListRowDefaults.LeadingGap))
            }
            Column(modifier = Modifier.weight(1f).alignByBaseline()) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = listRowTitleWeight(isPlaying),
                    color = listRowTitleColor(isPlaying),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (hasSubtitle) {
                    SongSubtitle(
                        song = song,
                        isPlaying = isPlaying,
                        showArtist = trackArtistDiffers,
                        showAlbum = false,
                    )
                }
            }
        }

        Spacer(Modifier.width(ListRowDefaults.TrailingGap))

        RowFigureText(figure = RowFigure.Duration(song.duration))

        if (selectMode) SelectionCheckbox(checked = checked) else trailing()
    }
}
