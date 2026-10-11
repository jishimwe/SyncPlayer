package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

// SongMenuAction and SongItemVariant live in SongItemTypes.kt (issue #37).

/**
 * The shared library row. Four screens outside the library render it too — album, artist
 * and playlist detail, and the queue sheet — so changes here are felt well beyond the tabs.
 *
 * [isPlaying] means *this is the current track*, not *audio is advancing*; the mini player
 * carries transport state. Pass `song.id == currentSongId`.
 */
@Composable
fun SongItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    isDragging: Boolean = false,
    variant: SongItemVariant = SongItemVariant.Default,
    menu: SongMenu? = null,
    // The subtitle drops what the screen already says: no album inside an album, no artist
    // inside an artist (list-row plan section 1).
    showArtist: Boolean = true,
    showAlbum: Boolean = true,
    // The one figure this list carries (plan section 2); the caller picks it per list.
    figure: RowFigure = RowFigure.Duration(song.duration),
    // Select mode (plan section 7): the checkbox replaces the menu and the drag handle, and the
    // caller's onClick is expected to toggle. A long-press enters it.
    selectMode: Boolean = false,
    checked: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    // The playing row's title takes the semantic accent on every library surface -- the standing
    // decision sanctions it there. The queue redesign (Direction B) passes false to keep accent
    // off the player surface, matching Now Playing 2A and the mini-player DF1; the other three
    // playing codings (bold weight, the equaliser glyph, the "now playing" subtitle) still stand.
    playingTitleUsesAccent: Boolean = true,
) {
    // isSelected is swipe feedback on the queue sheet, not a selection — its only caller
    // passes isSwiping. It shares dragging's tint rather than carrying a border of its own.
    val bgColor =
        when {
            selectMode && checked -> selectedRowGround()
            isDragging || isSelected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            else -> Color.Unspecified
        }

    ListRow(
        onClick = onClick,
        modifier = if (selectMode) modifier.semantics { selected = checked } else modifier,
        // Swipe/drag feedback only; the press indicator is ListRow's ripple (task 29a/29b).
        background = bgColor,
        onLongClick = if (selectMode) null else onLongClick,
        leading = { SongArtwork(song = song, isPlaying = isPlaying) },
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = listRowTitleWeight(isPlaying),
                    ),
                color = listRowTitleColor(isPlaying, useAccent = playingTitleUsesAccent),
            )

            SongSubtitle(
                song = song,
                isPlaying = isPlaying,
                showArtist = showArtist,
                showAlbum = showAlbum,
            )
        }

        Spacer(Modifier.width(ListRowDefaults.TrailingGap))

        RowFigureText(figure = figure)

        // Trailing action based on variant
        if (selectMode) {
            SelectionCheckbox(checked = checked)
            return@ListRow
        }
        when (variant) {
            SongItemVariant.Default -> {
                if (menu != null) SongMenuOverflow(song = song, menu = menu)
            }

            is SongItemVariant.Reorderable -> {
                if (menu != null) SongMenuOverflow(song = song, menu = menu)
                Spacer(Modifier.width(Spacing.sm))
                // Drag handle — the scope it needs is carried by the variant.
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = stringResource(R.string.cd_reorder_song, song.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        with(variant.scope) {
                            // size -> draggableHandle -> padding, matching SongMenuOverflow's
                            // size -> clickable -> padding: the whole 48dp is the drag target and
                            // the padding only insets the drawn glyph (A11Y, #62).
                            Modifier
                                .size(TouchTarget)
                                .draggableHandle()
                                .padding(Spacing.md)
                        },
                )
            }
        }
    }
}

// SongArtwork and SongSubtitle live in SongItemSections.kt (issue #37); the figure in RowFigure.kt.
