package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.clip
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
import com.jpishimwe.syncplayer.ui.effect.gradientBorderStroke
import com.jpishimwe.syncplayer.ui.effect.noRippleClickable
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.accentColor
import sh.calvin.reorderable.ReorderableCollectionItemScope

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

@Composable
fun SongItem(
    song: Song,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isPlaying: Boolean = false,
    isSelected: Boolean = false,
    isDragging: Boolean = false,
    showRating: Boolean = false,
    variant: SongItemVariant = SongItemVariant.Default,
    menuActions: List<SongMenuAction> = emptyList(),
    onMenuAction: (SongMenuAction) -> Unit = {},
    onDelete: () -> Unit = {},
    reorderableScope: ReorderableCollectionItemScope? = null,
) {
    val artShape = RoundedCornerShape(4.dp)

    val bgColor =
        when {
            isDragging -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            else -> Color.Unspecified
        }

    val itemModifier =
        modifier
            .fillMaxWidth()
            .height(72.dp)
            .then(
                if (isSelected) {
                    Modifier.gradientBorderStroke(
                        listOf(
                            LocalExtendedColorScheme.current.accentColor.onColor.copy(
                                alpha = 0.56f,
                            ),
                            LocalExtendedColorScheme.current.accentColor.color
                                .copy(alpha = 0.75f),
                            LocalExtendedColorScheme.current.accentColor.onColor.copy(
                                alpha = 0.56f,
                            ),
                        ),
                        width = 2.dp,
                    )
                } else {
                    Modifier
                },
            ).background(bgColor)
            .noRippleClickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp)

    Row(modifier = itemModifier, verticalAlignment = Alignment.CenterVertically) {
        // Album art
        Box(
            modifier =
                if (isPlaying) {
                    Modifier.semantics { contentDescription = "" }
                } else {
                    Modifier
                },
        ) {
            val nowPlayingDesc = stringResource(R.string.cd_now_playing)
            AsyncImage(
                model = song.albumArtUri,
                contentDescription = if (isPlaying) nowPlayingDesc else null,
                contentScale = ContentScale.Crop,
                error = rememberVectorPainter(Icons.Default.Album),
                modifier =
                    Modifier
                        .size(56.dp)
                        .clip(artShape)
                        .then(
                            if (isPlaying) {
                                Modifier.border(
                                    1.5.dp,
                                    LocalExtendedColorScheme.current.accentColor.color,
                                    artShape,
                                )
                            } else {
                                Modifier
                            },
                        ),
            )
        }

        Spacer(Modifier.width(12.dp))

        // Title + artist & album
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                color = accentColor(isPlaying),
            )

            Text(
                text = "${song.artist} • ${song.album}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Light),
                color = accentColor(isPlaying),
            )
        }

        // Optional star rating display (non-interactive)
        if (showRating && song.rating > 0) {
            Spacer(Modifier.width(8.dp))
            val ratingDesc = stringResource(R.string.cd_rating, song.rating)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.semantics { contentDescription = ratingDesc },
            ) {
                repeat(song.rating) {
                    Icon(
                        imageVector = Icons.Default.Star,
                        contentDescription = null,
                        tint = accentColor(isPlaying),
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }

        Spacer(Modifier.width(4.dp))

        // Trailing action based on variant
        when (variant) {
            SongItemVariant.Default -> {
                if (menuActions.isNotEmpty()) {
                    SongMenuOverflow(
                        actions = menuActions,
                        onAction = onMenuAction,
                        isPlaying,
                    )
                }
            }

            SongItemVariant.Deletable -> {
                Row {
                    if (menuActions.isNotEmpty()) {
                        SongMenuOverflow(
                            actions = menuActions,
                            onAction = onMenuAction,
                            isPlaying,
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = stringResource(R.string.cd_remove_song, song.title),
                        tint = accentColor(isPlaying),
                        modifier =
                            Modifier
                                .size(48.dp)
                                .noRippleClickable { onDelete() }
                                .padding(12.dp),
                    )
                }
            }

            SongItemVariant.Reorderable -> {
                if (menuActions.isNotEmpty()) {
                    SongMenuOverflow(
                        actions = menuActions,
                        onAction = onMenuAction,
                        isPlaying,
                    )
                }
                Spacer(Modifier.width(8.dp))
                // Drag handle — scope must be provided by ReorderableLazyColumn caller
                Icon(
                    imageVector = Icons.Default.DragIndicator,
                    contentDescription = stringResource(R.string.cd_reorder_song, song.title),
                    tint = accentColor(isPlaying),
                    modifier =
                        Modifier
                            .size(48.dp)
                            .padding(12.dp)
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
