package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

/** 40dp of artwork plus [Spacing.md] above and below it. */
private val SongItemHeight = 64.dp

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
    menuActions: List<SongMenuAction> = emptyList(),
    onMenuAction: (SongMenuAction) -> Unit = {},
    // Task 33's unrated-song fallback repeats the same album on every row of a screen that
    // already names it (album detail) -- off there, on everywhere else (task 40).
    showAlbumFallback: Boolean = true,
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
            isDragging || isSelected -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            else -> Color.Unspecified
        }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(SongItemHeight)
                .background(bgColor)
                // Ripple restored (task 29a/29b) -- the row drew no pressed state of its own;
                // isDragging/isSelected above is swipe/drag feedback, not a press indicator.
                .clickable { onClick() }
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SongArtwork(song = song, isPlaying = isPlaying)

        Spacer(Modifier.width(Spacing.md))

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style =
                    MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                    ),
                // The only element that takes the accent. Everything else stays muted, so a
                // playing row reads as one emphasised line rather than a block of pink.
                color =
                    if (isPlaying && playingTitleUsesAccent) {
                        LocalExtendedColorScheme.current.accentColor.color
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
            )

            SongSubtitle(song = song, isPlaying = isPlaying, showAlbumFallback = showAlbumFallback)
        }

        Spacer(Modifier.width(Spacing.sm))

        SongNumerals(song = song)

        // Trailing action based on variant
        when (variant) {
            SongItemVariant.Default -> {
                if (menuActions.isNotEmpty()) {
                    SongMenuOverflow(actions = menuActions, onAction = onMenuAction)
                }
            }

            is SongItemVariant.Reorderable -> {
                if (menuActions.isNotEmpty()) {
                    SongMenuOverflow(actions = menuActions, onAction = onMenuAction)
                }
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

// SongArtwork, SongSubtitle, and SongNumerals live in SongItemSections.kt (issue #37).
