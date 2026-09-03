package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget
import com.jpishimwe.syncplayer.ui.theme.bodySmallLight
import com.jpishimwe.syncplayer.util.formatDuration
import sh.calvin.reorderable.ReorderableCollectionItemScope

/** 40dp of artwork plus [Spacing.md] above and below it. */
private val SongItemHeight = 64.dp

/** Sized to sit on the subtitle's baseline rather than to be tapped — the rating is read-only here. */
private val RatingStarSizeInline = 12.dp

sealed interface SongMenuAction {
    // Place it next in queue
    data object PlayNext : SongMenuAction

    // Place it next in queue and immediately plays it
    data object PlayNow : SongMenuAction

    // Place it at the end of the queue
    data object AddToQueue : SongMenuAction

    data object AddToPlaylist : SongMenuAction

    data object GoToArtist : SongMenuAction

    data object GoToAlbum : SongMenuAction
}

sealed interface SongItemVariant {
    data object Default : SongItemVariant

    data object Reorderable : SongItemVariant

    // Deletable passes its action via onDelete rather than onMenuAction
    data object Deletable : SongItemVariant

    data object Checkable : SongItemVariant
}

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
    onDelete: () -> Unit = {},
    reorderableScope: ReorderableCollectionItemScope? = null,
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

            SongItemVariant.Deletable -> {
                Row {
                    if (menuActions.isNotEmpty()) {
                        SongMenuOverflow(actions = menuActions, onAction = onMenuAction)
                    }
                    Spacer(Modifier.width(Spacing.sm))
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.cd_remove_song, song.title),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier =
                            Modifier
                                .size(TouchTarget)
                                // Ripple restored (task 29a/29b).
                                .clickable { onDelete() }
                                .padding(Spacing.md),
                    )
                }
            }

            SongItemVariant.Reorderable -> {
                if (menuActions.isNotEmpty()) {
                    SongMenuOverflow(actions = menuActions, onAction = onMenuAction)
                }
                Spacer(Modifier.width(Spacing.sm))
                // Drag handle — scope must be provided by ReorderableLazyColumn caller
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = stringResource(R.string.cd_reorder_song, song.title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier =
                        Modifier
                            .size(TouchTarget)
                            .padding(Spacing.md)
                            .then(
                                if (reorderableScope != null) {
                                    with(reorderableScope) { Modifier.draggableHandle() }
                                } else {
                                    Modifier
                                },
                            ),
                )
            }

            else -> {} // TODO: Add the other variants
        }
    }
}

/** Square artwork, overlaid with [NowPlayingGlyph] while this is the current track. */
@Composable
private fun SongArtwork(
    song: Song,
    isPlaying: Boolean,
) {
    val nowPlayingDesc = stringResource(R.string.cd_now_playing)

    Box(modifier = Modifier.size(IconSize.xl)) {
        AsyncImage(
            model = song.albumArtUri,
            contentDescription = if (isPlaying) nowPlayingDesc else null,
            contentScale = ContentScale.Crop,
            error = rememberVectorPainter(Icons.Default.Album),
            modifier = Modifier.fillMaxSize(),
        )
        if (isPlaying) {
            NowPlayingGlyph()
        }
    }
}

/**
 * `artist · album · now playing` when unrated, `artist · ★4 · now playing` once rated — built
 * as a Row rather than one formatted string.
 *
 * The leading segment (artist alone, or `artist · album`) is the Row's ONLY weighted child
 * (task 33b). Two weighted children would each cap at half the remaining space, so a short
 * artist would waste its half instead of giving it to the album. The trailing segments — the
 * rating and "now playing" — stay fixed-width and never truncate. A single Text for the whole
 * subtitle would ellipsise from the right and cut those segments off exactly the row where
 * they matter — a 27-character artist alone is ~151dp of a ~191dp column on a 360dp phone.
 *
 * The album fills the slot the rating will occupy once the song is rated (task 33): a fresh,
 * unplayed library reads `artist · album` instead of the artist alone, and a used one reads
 * `artist · ★4` per Decision 2. `13e` is unaffected — the numeral column's blank-for-zero rule
 * stays as it is.
 *
 * [showAlbumFallback] suppresses the album half of that fallback for screens that already name
 * the album on-screen (album detail, task 40) — an unrated row there shows the artist alone,
 * exactly as it did before task 33. It never affects the rated case.
 */
@Composable
private fun SongSubtitle(
    song: Song,
    isPlaying: Boolean,
    showAlbumFallback: Boolean = true,
) {
    val style = bodySmallLight
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val separator = stringResource(R.string.song_separator)
    val ratingDesc = stringResource(R.string.cd_rating, song.rating)
    val leadingText =
        if (song.rating > 0) {
            song.artist
        } else if (showAlbumFallback) {
            stringResource(R.string.song_subtitle_artist_album, song.artist, song.album)
        } else {
            song.artist
        }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = leadingText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = style,
            color = color,
            modifier = Modifier.weight(1f, fill = false),
        )

        if (song.rating > 0) {
            Text(text = separator, style = style, color = color)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics { contentDescription = ratingDesc },
            ) {
                Icon(
                    imageVector = Icons.Default.Star,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(RatingStarSizeInline),
                )
                Text(text = song.rating.toString(), style = style, color = color)
            }
        }

        if (isPlaying) {
            Text(text = separator, style = style, color = color)
            Text(
                text = stringResource(R.string.song_now_playing),
                maxLines = 1,
                style = style,
                color = color,
            )
        }
    }
}

/**
 * Play count over duration, right-aligned. Tabular figures plus end alignment are what make
 * the column line up down the list without measuring anything.
 *
 * An unplayed song renders a blank first line rather than `0`, so a fresh library shows a
 * clean column of durations instead of a column of zeros. `minLines = 1` keeps that slot one
 * line tall whether or not a count sits in it, so the duration holds the same baseline in
 * every row (DEBT-4) — an empty `Text` was not a reliable two-line box on its own. The rating
 * and playing indicator are omitted the same way but live in the horizontal subtitle Row,
 * which is always one line, so they need no matching reservation: this is the row's single
 * vertical-omission rule, not a fourth special case.
 */
@Composable
private fun SongNumerals(song: Song) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val playCountDesc = stringResource(R.string.cd_play_count, song.playCount)

    Column(horizontalAlignment = Alignment.End) {
        Text(
            text = if (song.playCount > 0) song.playCount.toString() else "",
            minLines = 1,
            maxLines = 1,
            style = MonoTabularNumerals,
            color = color,
            modifier =
                if (song.playCount > 0) {
                    Modifier.semantics { contentDescription = playCountDesc }
                } else {
                    Modifier
                },
        )
        Text(
            text = formatDuration(song.duration),
            maxLines = 1,
            style = MonoTabularNumerals,
            color = color,
        )
    }
}
